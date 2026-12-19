package com.wolfpaw.consigliere.core.engine

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.model.Account
import com.wolfpaw.consigliere.core.model.OpKind
import com.wolfpaw.consigliere.core.rubEquivalent

/** До какого события считается сумма «можно потратить». */
enum class SpendableHorizon { PAYDAY, INCOME, PERIOD_END }

/**
 * Сколько действительно можно потратить с сегодняшнего дня до ближайшего прихода.
 *
 * Это не остаток бюджета и не прогноз жизни. [available] это свои деньги и доступный лимит карт
 * плюс приходы до цели, минус обязательные платежи по день цели включительно. Платёж в день
 * зарплаты входит в расходы, а сама зарплата в этом дне ещё не считается: до неё деньги должны
 * покрывать и этот платёж. [amount] дополнительно ограничен остатком текущего периода по плану:
 * человек не может потратить больше, чем план разрешил на период.
 */
data class Spendable(
    val today: Date,
    val until: Date,
    val horizon: SpendableHorizon,
    /** Свои деньги на счетах и в наличных по последним остаткам. */
    val own: Kop,
    /** Доступный лимит кредитных карт: лимит минус долг. */
    val cards: Kop,
    /** Приходи до цели, не считая сам приход в день цели. */
    val incomesBefore: Kop,
    /** Обязательные платежи по день цели включительно. */
    val payments: Kop,
    /** Свои + карты + приходы − платежи; может быть отрицательной. */
    val available: Kop,
    /** Остаток текущего периода по плану, не меньше нуля. */
    val planLeft: Kop,
    /** Остаток периода плюс доступный лимит карт: верхняя граница суммы. */
    val budgetLeft: Kop,
    /** Можно потратить: min(available, budgetLeft), не меньше нуля. */
    val amount: Kop,
    /** Сколько не хватает до цели, если денег на платежи не хватает. */
    val shortfall: Kop,
    /** Деньги до конца текущего месяца: свои, карты, приходы месяца минус его платежи. */
    val monthAvailable: Kop,
    /** Остаток месяца по плану (до ограничения деньгами). */
    val monthPlanLeft: Kop,
    /** Можно потратить до конца месяца: min(остаток плана, деньги месяца). */
    val monthSafe: Kop,
) {
    val isShort: Boolean get() = shortfall.v > 0L
}

/**
 * Расчёт «можно потратить» на дату [today]. Второго движка нет: все суммы из того же плана,
 * остатков и записей, что и главный экран.
 */
fun Engine.spendableOn(today: Date = asOf): Spendable {
    val view = money(today.ym, today)
    val accounts = profile.accounts
    val byId = accounts.associateBy { it.id }
    val part = view.parts.getOrNull(view.partIndex)
    val partEnd = part?.end ?: today

    // Следующая зарплата или аванс; если их нет, любой будущий приход; если нет и его, конец периода.
    val futureIncome = plan.flatMap { it.income }.filter { it.date > today }
    val payday = futureIncome
        .filter { it.ref.startsWith("salary:") || it.ref.startsWith("advance:") }
        .minOfOrNull { it.date }
    val anyIncome = futureIncome.minOfOrNull { it.date }
    val until = payday ?: anyIncome ?: partEnd
    val horizon = when (until) {
        payday -> SpendableHorizon.PAYDAY
        anyIncome -> SpendableHorizon.INCOME
        else -> SpendableHorizon.PERIOD_END
    }

    val observedToday = profile.observations.any { it.date == today }
    val pendingToday = pendingOn(today).filter { it.kind != FlowKind.INCOME }.sumOf { it.amount.v }
    val todayObligations = if (observedToday) {
        pendingToday
    } else {
        plan.flatMap { it.obligations }.filter { it.date == today }.sumOf { it.amount.v }
    }
    val payments = todayObligations + plan.flatMap { it.obligations }
        .filter { it.date > today && it.date <= until }
        .sumOf { it.amount.v }
    val incomes = plan.flatMap { it.income }
        .filter { it.date > today && it.date < until }
        .sumOf { it.amount.v }
    val moves = plan.filter { it.ym >= today.ym }.flatMap { it.transfers }
        .filter { it.date > today && it.date <= until }
        .sumOf { it.free.v }
    val gains = plan.filter { it.ym >= today.ym }.flatMap { it.ownGains }
        .filter { it.date > today && it.date <= until }
        .sumOf { it.amount.v }

    val monthEnd = today.ym.last
    val monthObligations = todayObligations + plan.flatMap { it.obligations }
        .filter { it.date > today && it.date <= monthEnd }
        .sumOf { it.amount.v }
    val monthIncomes = plan.flatMap { it.income }
        .filter { it.date > today && it.date <= monthEnd }
        .sumOf { it.amount.v }
    val monthMoves = plan.filter { it.ym == today.ym }.flatMap { it.transfers }
        .filter { it.date > today && it.date <= monthEnd }
        .sumOf { it.free.v }
    val monthGains = plan.filter { it.ym == today.ym }.flatMap { it.ownGains }
        .filter { it.date > today && it.date <= monthEnd }
        .sumOf { it.amount.v }

    // Записанные траты по обычным счетам не меняют последний сверенный остаток, пока не было
    // новой сверки. Их вычитаем здесь. По кредитной карте покупка уже выросла в долгу и уменьшила
    // доступный лимит, второй раз её вычитать нельзя. Снятие наличных с карты тоже уже учтено.
    val lastObs = profile.observations.groupBy { it.account }.mapValues { (_, list) -> list.maxOf { it.date } }
    var unseenSpends = 0L
    profile.ops.forEach { op ->
        if (op.amount.v >= 0L || op.date > today) return@forEach
        val acc = byId[op.account] ?: return@forEach
        if (acc.kind == Account.Kind.CREDIT_CARD || acc.savings) return@forEach
        if (op.kind != OpKind.SPEND && op.kind != OpKind.FEE) return@forEach
        val since = lastObs[op.account] ?: profile.startDate.plusDays(-1)
        // Трата в день последней сверки тоже может быть записана уже после неё: без времени
        // в записях считаем её новой и уменьшаем остаток. Лучше показать меньше, чем обещать лишнее.
        if (op.date >= since) unseenSpends += -op.rubEquivalent(accounts).v
    }

    val own = view.ownMoney
    val cards = view.freeCredit
    val available = Kop(own.v + cards.v + incomes + moves + gains - payments - unseenSpends)
    val monthAvailable = Kop(own.v + cards.v + monthIncomes + monthMoves + monthGains - monthObligations - unseenSpends)
    val monthPlanLeft = view.monthLeft
    val monthSafe = Kop(minOf(monthPlanLeft.v.coerceAtLeast(0L), monthAvailable.v.coerceAtLeast(0L)))
    // Плановая жизнь не вычитается: именно её человек и решает, сколько потратить. Но лимит периода
    // остаётся границей сверху, иначе «можно потратить» обещало бы больше, чем разрешил план.
    // Доступный лимит карт тоже можно потратить: он входит в верхнюю границу рядом с остатком
    // плана. Без карт это прежний остаток периода, с картой - он же плюс доступный лимит.
    val planLeft = Kop(view.left(view.partIndex).v.coerceAtLeast(0L))
    val budgetLeft = Kop((planLeft.v + cards.v).coerceAtLeast(0L))
    val amount = Kop(minOf(available.v.coerceAtLeast(0L), budgetLeft.v))
    return Spendable(
        today = today,
        until = until,
        horizon = horizon,
        own = own,
        cards = cards,
        incomesBefore = Kop(incomes),
        payments = Kop(payments),
        available = available,
        planLeft = planLeft,
        budgetLeft = budgetLeft,
        amount = amount,
        shortfall = Kop((-available.v).coerceAtLeast(0L)),
        monthAvailable = monthAvailable,
        monthPlanLeft = monthPlanLeft,
        monthSafe = monthSafe,
    )
}
