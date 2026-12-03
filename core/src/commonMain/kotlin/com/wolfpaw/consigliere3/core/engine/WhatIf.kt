package com.wolfpaw.consigliere3.core.engine

import com.wolfpaw.consigliere3.core.Date
import com.wolfpaw.consigliere3.core.Kop
import com.wolfpaw.consigliere3.core.YearMonth
import com.wolfpaw.consigliere3.core.model.Account
import com.wolfpaw.consigliere3.core.model.OneOff
import com.wolfpaw.consigliere3.core.model.OneOffId
import com.wolfpaw.consigliere3.core.model.OneOffKind
import com.wolfpaw.consigliere3.core.model.Profile

/**
 * Что покажет проверка «что будет, если потратить [amount] [date]».
 *
 * Здесь нет второй математики: это сравнение двух расчётов одного и того же [Engine], как есть и с
 * добавленной разовой тратой ([OneOffKind.SPEND]). Поэтому числа совпадают с экраном.
 *
 * [inPlan] равно false, когда дата вне горизонта плана: тогда покупка в план не попадает, суммы остаются
 * нулевыми и сравнивать нечего. [becomesTight] говорит, что до покупки в конце месяца деньги оставались,
 * а после не остаётся: такой месяц держит ровную сумму, и жизнь в нём больше не растёт (FIN-SMOOTHING).
 *
 * [whatIf] ничего не записывает: профиль не меняется, сценарий живёт в копии.
 */
data class WhatIf(
    val amount: Kop,
    val date: Date,
    /** Месяц, в котором считается покупка. */
    val month: YearMonth,
    /** Дата попадает в горизонт плана. */
    val inPlan: Boolean,
    /** Сумма на жизнь в месяце покупки: до и после. */
    val lifeBefore: Kop,
    val lifeAfter: Kop,
    /** Остаток части месяца, в которой лежит дата, на саму дату: до и после. */
    val partBefore: Kop,
    val partAfter: Kop,
    /** Деньги на конец месяца покупки: до и после. Минус значит, что денег не хватает. */
    val endBefore: Kop,
    val endAfter: Kop,
    /** Свои деньги на дату покупки: без накоплений и без кредитного лимита. */
    val ownMoney: Kop,
    /** Свои деньги взяты по счетам; false - счетов в профиле нет, взяты деньги на начало плана. */
    val ownFromAccounts: Boolean,
    /** Сколько своих денег не хватает на покупку; ноль - хватает. */
    val missing: Kop,
    /** Месяц станет узким: к его концу денег не останется. */
    val becomesTight: Boolean,
) {
    /** Своих денег хватает на покупку. */
    val enoughOwn: Boolean get() = missing.v == 0L

    /** На сколько уменьшится сумма на жизнь в месяце покупки. */
    val lifeDrop: Kop get() = lifeBefore - lifeAfter

    /** На сколько уменьшится остаток части месяца. */
    val partDrop: Kop get() = partBefore - partAfter
}

/**
 * Проверка покупки до записи: профиль считается дважды, как есть и с добавленной разовой тратой.
 *
 * Профиль не меняется: сценарий добавляется в копию списка разовых операций. Разовой трате не задан счёт,
 * поэтому сверка остатков считается одинаково в обоих расчётах и разница не попадает в план дважды.
 */
fun whatIf(profile: Profile, amount: Kop, date: Date): WhatIf {
    require(amount.v > 0L) { "проверять нечего: сумма покупки должна быть положительной" }
    val probe = OneOff(
        id = freeProbeId(profile),
        date = date,
        amount = amount,
        kind = OneOffKind.SPEND,
        title = "Проверка покупки",
    )
    // Свои деньги это то, что лежит на счетах по последним наблюдениям, а не прогноз с вычтенной жизнью:
    // человек проверяет покупку против того, что у него есть.
    val probeEngine = Engine(profile, asOf = date)
    val fromAccounts = profile.accounts.isNotEmpty()
    val own = if (fromAccounts) {
        Kop(probeEngine.accountEstimatesOn(date, allocateToPlan = false).filter { !it.protectedMoney }.sumOf { it.rub.v })
    } else {
        probeEngine.freeMoneyOn(date)
    }
    val missing = if (own.v < amount.v) amount - own else Kop(0)
    // asOf на план не влияет: он нужен только экрану, а здесь читается лишь plan.
    val before = Engine(profile, asOf = date)
    val after = Engine(profile.copy(oneOffs = profile.oneOffs + probe), asOf = date)
    val monthBefore = before.plan.firstOrNull { it.ym == date.ym }
    val monthAfter = after.plan.firstOrNull { it.ym == date.ym }
    if (monthBefore == null || monthAfter == null) {
        // Дата вне горизонта плана: разовая трата в план не попадает, сравнивать нечего.
        return WhatIf(
            amount = amount,
            date = date,
            month = date.ym,
            inPlan = false,
            lifeBefore = Kop(0),
            lifeAfter = Kop(0),
            partBefore = Kop(0),
            partAfter = Kop(0),
            endBefore = Kop(0),
            endAfter = Kop(0),
            ownMoney = own,
            ownFromAccounts = fromAccounts,
            missing = missing,
            becomesTight = false,
        )
    }
    return WhatIf(
        amount = amount,
        date = date,
        month = date.ym,
        inPlan = true,
        lifeBefore = monthBefore.level,
        lifeAfter = monthAfter.level,
        partBefore = leftInPart(before, monthBefore, date),
        partAfter = leftInPart(after, monthAfter, date),
        endBefore = monthBefore.moneyEnd,
        endAfter = monthAfter.moneyEnd,
        ownMoney = own,
        ownFromAccounts = fromAccounts,
        missing = missing,
        becomesTight = monthBefore.moneyEnd.v > 0L && monthAfter.moneyEnd.v <= 0L,
    )
}

/** Остаток периода, в котором лежит дата: лимит минус траты, записанные до этой даты. */
private fun leftInPart(engine: Engine, month: MonthBudget, date: Date): Kop {
    val i = month.parts.indexOfFirst { it.contains(date) }
    if (i < 0) return Kop(0)
    return engine.money(month.ym, date).left(i)
}

/** Идентификатор пробы, которого нет в профиле: сценарий не сталкивается с настоящей записью. */
private fun freeProbeId(profile: Profile): OneOffId {
    val taken = profile.oneOffs.map { it.id.v }.toSet()
    var n = 1
    while ("what-if-$n" in taken) n++
    return OneOffId("what-if-$n")
}
