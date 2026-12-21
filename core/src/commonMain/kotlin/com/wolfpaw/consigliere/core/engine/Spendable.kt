package com.wolfpaw.consigliere.core.engine

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.divRound
import com.wolfpaw.consigliere.core.model.Account
import com.wolfpaw.consigliere.core.model.AccountId
import com.wolfpaw.consigliere.core.model.OpKind
import com.wolfpaw.consigliere.core.rubEquivalent

/** До какого события считается сумма «можно потратить». */
enum class SpendableHorizon { PAYDAY, INCOME, PERIOD_END }

/**
 * Сколько действительно можно потратить с сегодняшнего дня до ближайшего прихода.
 *
 * Кредитный лимит сюда не входит: чужие деньги не свободные траты. [available] это свои деньги
 * плюс приходы до цели, минус обязательные платежи до дня цели. Платежи дня прихода покрываются
 * приходом этого дня; если прихода не хватает, разница всё равно резервируется. [amount] ограничен
 * остатком текущего периода по плану.
 *
 * Если после обязательных платежей на жизнь не остаётся, разрешён перехват с кредитки до зарплаты:
 * [borrow], дата возврата [repayBy] ставится на ближайший жирный период, где план оставляет
 * достаточно после платежей и жизни. Это долг, а не свободные деньги; экран обязан предупредить.
 */
data class Spendable(
    val today: Date,
    val until: Date,
    val horizon: SpendableHorizon,
    /** Свои деньги на счетах и в наличных по последним остаткам. */
    val own: Kop,
    /** Доступный лимит кредитных карт. В свободные траты не входит, только для перехвата. */
    val cards: Kop,
    /** Приходы до цели, не считая приход в день цели. */
    val incomesBefore: Kop,
    /** Обязательные платежи до цели; разница дня цели, не покрытая приходом, уже включена. */
    val payments: Kop,
    /** Приход в день цели: им покрываются платежи этого дня, до прихода он не тратится. */
    val dayIncome: Kop = Kop(0),
    /** Обязательные платежи в день цели. */
    val dayPayments: Kop = Kop(0),
    /** Свои + приходы до цели − платежи; может быть отрицательной. */
    val available: Kop,
    /** Остаток текущего периода по плану, не меньше нуля. */
    val planLeft: Kop,
    /** Верхняя граница своих трат: остаток периода по плану. */
    val budgetLeft: Kop,
    /** Можно потратить своих: min(available, budgetLeft), не меньше нуля. */
    val amount: Kop,
    /** Сколько не хватает на обязательные платежи, если своих денег не хватает. */
    val shortfall: Kop,
    /** Можно перехватить с кредитки, только когда после обязательных платежей не осталось своих. */
    val borrow: Kop = Kop(0),
    /** До какого дня вернуть перехват: конец первого жирного периода, где хватает остатка. */
    val repayBy: Date? = null,
    /** Сколько ещё нужно на жизнь до прихода по плановой доле периода, за вычетом потраченного. */
    val lifeNeed: Kop = Kop(0),
    /** Деньги до конца текущего месяца: свои, приходы месяца минус его платежи. */
    val monthAvailable: Kop,
    /** Остаток месяца по плану (до ограничения деньгами). */
    val monthPlanLeft: Kop,
    /** Можно потратить до конца месяца: min(остаток плана, деньги месяца). */
    val monthSafe: Kop,
    /** Свободно на счетах после их собственных будущих платежей и приходов. */
    val freeOwn: Kop = Kop(0),
    /** Сколько своих денег занято на счетах: остаток минус свободный остаток счёта. */
    val reserved: Kop = Kop(0),
    /** Счета, чьи деньги заняты: по ним видно, почему свободных меньше, чем своих. */
    val reservedNames: List<String> = emptyList(),
    /** Нехватки на счетах, из-за которых их остаток не свободен. */
    val shortAccounts: List<AccountShort> = emptyList(),
) {
    val isShort: Boolean get() = shortfall.v > 0L
    val isBorrowing: Boolean get() = borrow.v > 0L

    /** Главное число экрана: свои траты, а в исключении - перехват с кредитки. */
    val headline: Kop get() = if (borrow.v > 0L) borrow else amount
}

/**
 * Расчёт «можно потратить» на дату [today]. Второго движка нет: все суммы из того же плана,
 * остатков и записей, что и главный экран.
 */
fun Engine.spendableOn(today: Date = asOf): Spendable {
    val view = money(today.ym, today)
    val accounts = profile.accounts
    val byId = accounts.associateBy { it.id }
    // Записанные заранее траты уже входят в обязательства плана навсегда. При предпросмотре
    // на другую дату не вычитаем их ещё раз как невидимые траты: иначе покупка считалась бы дважды.
    val plannedOpIds: Set<String> = plan.asSequence()
        .flatMap { it.obligations.asSequence() }
        .map { it.ref }
        .filter { it.startsWith(OP_SPEND_REF_PREFIX) }
        .mapTo(HashSet()) { it.removePrefix(OP_SPEND_REF_PREFIX) }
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
    val allIncomes = plan.flatMap { it.income }
    val allObligations = plan.flatMap { it.obligations }
    val allTransfers = plan.filter { it.ym >= today.ym }.flatMap { it.transfers }
    val allGains = plan.filter { it.ym >= today.ym }.flatMap { it.ownGains }

    // До прихода считаем только то, что происходит строго до дня прихода. Платежи дня прихода
    // покрываются приходом этого дня; если приход меньше платежей, разницу всё равно резервируем.
    val strictlyBefore: (Date) -> Boolean = if (horizon == SpendableHorizon.PERIOD_END) {
        { d -> d > today && d <= until }
    } else {
        { d -> d > today && d < until }
    }
    val dayIncome = if (horizon == SpendableHorizon.PERIOD_END) 0L else allIncomes
        .filter { it.date == until }.sumOf { it.amount.v }
    val dayPayments = if (horizon == SpendableHorizon.PERIOD_END) 0L else allObligations
        .filter { it.date == until }.sumOf { it.amount.v }
    val dayMoves = if (horizon == SpendableHorizon.PERIOD_END) 0L else allTransfers
        .filter { it.date == until }.sumOf { it.free.v }
    val dayGains = if (horizon == SpendableHorizon.PERIOD_END) 0L else allGains
        .filter { it.date == until }.sumOf { it.amount.v }
    val targetShort = (-(dayIncome + dayMoves + dayGains - dayPayments)).coerceAtLeast(0L)

    val incomes = allIncomes.filter { strictlyBefore(it.date) }.sumOf { it.amount.v }
    val moves = allTransfers.filter { strictlyBefore(it.date) }.sumOf { it.free.v }
    val gains = allGains.filter { strictlyBefore(it.date) }.sumOf { it.amount.v }
    val payments = todayObligations + allObligations
        .filter { strictlyBefore(it.date) }.sumOf { it.amount.v } + targetShort

    val monthEnd = today.ym.last
    val monthObligations = todayObligations + allObligations
        .filter { it.date > today && it.date <= monthEnd }
        .sumOf { it.amount.v }
    val monthIncomes = allIncomes
        .filter { it.date > today && it.date <= monthEnd }
        .sumOf { it.amount.v }
    val monthMoves = allTransfers
        .filter { it.date > today && it.date <= monthEnd }
        .sumOf { it.free.v }
    val monthGains = allGains
        .filter { it.date > today && it.date <= monthEnd }
        .sumOf { it.amount.v }

    // Записанные траты по обычным счетам не меняют последний сверенный остаток, пока не было
    // новой сверки. Их вычитаем здесь. По кредитной карте покупка уже выросла в долгу и уменьшила
    // доступный лимит, второй раз её вычитать нельзя. Снятие наличных с карты тоже уже учтено.
    val lastObs = profile.observations.groupBy { it.account }.mapValues { (_, list) -> list.maxOf { it.date } }
    val spare = accountSpareOn(today)
    val freeOwn = Kop(spare.values.sumOf { it.v })
    var unseenSpends = 0L
    val unseenByAccount = HashMap<AccountId, Long>()
    profile.ops.forEach { op ->
        if (op.amount.v >= 0L || op.date > today) return@forEach
        // Записанная заранее трата уже входит в обязательства плана: до своей даты её держит
        // `payments`, после даты её видит `freeOwn`. Второй раз как невидимая трата её не берём.
        if (op.id.v in plannedOpIds) return@forEach
        val acc = byId[op.account] ?: return@forEach
        if (acc.kind == Account.Kind.CREDIT_CARD || acc.savings) return@forEach
        if (op.kind != OpKind.SPEND && op.kind != OpKind.FEE) return@forEach
        val since = lastObs[op.account] ?: profile.startDate.plusDays(-1)
        // Трата в день последней сверки тоже может быть записана уже после неё: без времени
        // в записях считаем её новой и уменьшаем остаток. Лучше показать меньше, чем обещать лишнее.
        if (op.date >= since) {
            val loss = -op.rubEquivalent(accounts).v
            unseenSpends += loss
            unseenByAccount[op.account] = (unseenByAccount[op.account] ?: 0L) + loss
        }
    }

    val own = view.ownMoney
    val cards = view.freeCredit
    // Свободные деньги - только незанятый остаток счетов. Кредитный лимит сюда не входит.
    // Счёт, которому впереди не хватает (например, «Сбер · копилка» с платежами 26-го и 12-го),
    // свободных денег не даёт: его остаток уже нужен на его собственные платежи.
    val reserved = Kop((own.v - freeOwn.v).coerceAtLeast(0L))
    val reservedNames = view.estimates
        .filter {
            !it.protectedMoney && it.kind != Account.Kind.CREDIT_CARD &&
                it.rub.v > (spare[it.account]?.v ?: 0L) && it.rub.v > 0L
        }
        .map { it.name }
    val shortAccounts = accountShortsFactOn(
        today, unseenByAccount.mapValues { (_, v) -> Kop(v) },
    ).filter { it.start.v > (spare[it.account]?.v ?: 0L) }
    // Свои траты ограничены и незанятым остатком счетов, и всеми своими деньгами до прихода.
    // targetShort уже входит в beforeTarget; второй раз из freeOwn его не вычитаем (B-687).
    // Доход, пришедший после последней сверки, уже на счёте: freeOwn его видит, а факт own ещё нет.
    // Поэтому деньги на сегодня по плану считаются от последней сверки до вчера (B-705). Сегодняшние
    // строки без сверки дня учитывает payments и день прихода; сверка сегодня уже дала факт в own.
    val seenBefore = profile.observations.filter { it.date <= today }
    val plannedOwn = if (seenBefore.isEmpty() || seenBefore.any { it.date == today }) {
        own.v
    } else {
        accountEstimatesOn(today.plusDays(-1), allocateToPlan = false, factOnly = false)
            .filter { !it.protectedMoney && !it.rateMissing }
            .sumOf { it.rub.v }
    }
    val beforeTarget = plannedOwn + incomes + moves + gains - payments - unseenSpends
    val freeAfterSpends = Kop(freeOwn.v - unseenSpends)
    val available = Kop(minOf(freeAfterSpends.v, beforeTarget))
    val monthAvailable = Kop(plannedOwn + monthIncomes + monthMoves + monthGains - monthObligations - unseenSpends)
    val monthPlanLeft = view.monthLeft
    val monthSafe = Kop(minOf(monthPlanLeft.v.coerceAtLeast(0L), monthAvailable.v.coerceAtLeast(0L)))
    val planLeft = Kop(view.left(view.partIndex).v.coerceAtLeast(0L))
    val budgetLeft = planLeft
    val amount = Kop(minOf(available.v.coerceAtLeast(0L), budgetLeft.v))
    // Нехватка до прихода по всем своим деньгам: отдельный вопрос «хватит ли на обязательные платежи».
    val shortfall = Kop((-beforeTarget).coerceAtLeast(0L))
    val month = view.month
    val periodLife = if (part != null) {
        divRound(month.level.v * part.days.toLong(), today.ym.last.d.toLong())
    } else {
        0L
    }
    val lifeNeed = Kop((periodLife - view.spent(view.partIndex).v).coerceAtLeast(0L))

    // Исключение владельца 20.12: своих денег на жизнь после обязательных платежей не осталось.
    // Перехватываем только столько, сколько нужно на обязательные платежи и остаток периода,
    // не больше доступного лимита карт и не больше будущих жирных периодов, из которых вернём.
    var borrow = 0L
    var repayBy: Date? = null
    if (available.v <= 0L && cards.v > 0L) {
        // Перехватываем не только обязательные платежи, но и жизнь до прихода по плановой доле
        // периода. Иначе при нуле своих перехват был бы нулевым и жить было бы не на что.
        val wanted = (shortfall.v + lifeNeed.v).coerceAtLeast(0L)
        if (wanted > 0L) {
            val take = minOf(cards.v, wanted)
            // Весь путь до возврата: плюсы и минусы подряд. Отрицательный период не пропускаем,
            // иначе тот же приход посчитан и на жизнь, и на возврат (ревью 20.12, B-684).
            var acc = 0L
            for ((end, surplus) in fatPeriods(plan, until)) {
                acc += surplus
                if (acc < 0L) break
                if (acc >= take) {
                    repayBy = end
                    break
                }
            }
            if (repayBy != null) borrow = take
        }
    }

    return Spendable(
        today = today,
        until = until,
        horizon = horizon,
        own = own,
        cards = cards,
        incomesBefore = Kop(incomes),
        payments = Kop(payments),
        dayIncome = Kop(dayIncome),
        dayPayments = Kop(dayPayments),
        available = available,
        planLeft = planLeft,
        budgetLeft = budgetLeft,
        amount = amount,
        shortfall = shortfall,
        borrow = Kop(borrow),
        repayBy = repayBy,
        lifeNeed = lifeNeed,
        monthAvailable = monthAvailable,
        monthPlanLeft = monthPlanLeft,
        monthSafe = monthSafe,
        freeOwn = freeOwn,
        reserved = reserved,
        reservedNames = reservedNames,
        shortAccounts = shortAccounts,
    )
}

/**
 * Остатки периодов после [from]: приход минус обязательные платежи и его жизнь.
 * Возвращает и положительные, и отрицательные разницы: для возврата перехвата нужен весь путь.
 */
private fun fatPeriods(plan: List<MonthBudget>, from: Date): List<Pair<Date, Long>> {
    val out = ArrayList<Pair<Date, Long>>()
    plan.forEach { month ->
        if (month.ym < from.ym) return@forEach
        month.parts.forEach { p ->
            if (p.end < from) return@forEach
            val income = month.income.filter { it.date in p.start..p.end }.sumOf { it.amount.v }
            val obligations = month.obligations.filter { it.date in p.start..p.end }.sumOf { it.amount.v }
            val moves = month.transfers.filter { it.date in p.start..p.end }.sumOf { it.free.v }
            val gains = month.ownGains.filter { it.date in p.start..p.end }.sumOf { it.amount.v }
            // Плановая покупка сидит и в обязательствах, и внутри лимита периода. Возвращаем
            // покрытую лимитом часть: иначе будущий излишек занижен, а возврат перехвата позже.
            val coveredSpend = minOf(month.plannedSpendIn(p).v, p.allotted.v)
            val surplus = income - obligations - p.allotted.v + moves + gains + coveredSpend
            out += p.end to surplus
        }
    }
    return out
}
