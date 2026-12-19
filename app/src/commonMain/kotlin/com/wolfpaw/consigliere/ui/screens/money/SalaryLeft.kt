package com.wolfpaw.consigliere.ui.screens.money

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.engine.Engine
import com.wolfpaw.consigliere.core.engine.MonthBudget
import com.wolfpaw.consigliere.ui.kit.rubText

/**
 * Строка «Останется к зарплате» (решение владельца 18.12): показывается всегда под остатком периода.
 * Сумма это свободные деньги на день перед ближайшим приходом: движок уже вычел обязательства
 * и жизнь по плану до этого дня. Проверка траты до сохранения показывает то же число после траты.
 */
internal data class SalaryLeft(val date: Date?, val amount: Kop)

/** Ближайший приход не раньше сегодняшнего дня по плану. */
internal fun nextIncomeDate(plan: List<MonthBudget>, today: Date): Date? =
    plan.asSequence()
        .flatMap { it.income.asSequence() }
        .filter { it.amount.v > 0L && it.date >= today }
        .map { it.date }
        .minOrNull()

/** Свободные деньги к ближайшему приходу: на день перед ним включительно. */
internal fun salaryLeftNow(engine: Engine?, plan: List<MonthBudget>, today: Date): SalaryLeft {
    val date = nextIncomeDate(plan, today) ?: return SalaryLeft(null, Kop(0))
    val on = if (date > today) date.plusDays(-1) else date
    return SalaryLeft(date, engine?.freeMoneyOn(on) ?: Kop(0))
}

internal fun salaryLeftLine(left: SalaryLeft): String =
    if (left.date == null) {
        "Останется к зарплате: приходов не запланировано"
    } else {
        "Останется к зарплате " + dayMonth(left.date) + ": " + rubText(left.amount) + "\u00A0₽"
    }

/** Проверка траты до сохранения: сколько останется к зарплате после этой суммы. */
internal fun spendAfterLine(left: SalaryLeft, spend: Kop): String =
    "Останется к зарплате: " + rubText(Kop(left.amount.v - spend.v)) + "\u00A0₽"

/**
 * Предупреждение при вводе траты, которая забирает из отложенного (решение владельца 17.12, `B-607`).
 * Если трата больше остатка к зарплате, она берёт деньги из платежей, тонкого месяца или целей.
 * Для цели показывается, на сколько дней она сдвинется при текущей сумме на цели в месяц.
 */
internal fun spendFromDeferredWarning(
    profile: com.wolfpaw.consigliere.core.model.Profile?,
    left: SalaryLeft,
    spend: Kop,
): String? {
    if (spend.v <= 0L) return null
    val over = spend.v - left.amount.v
    if (over <= 0L) return null
    val monthly = profile?.goalMonthly?.v ?: 0L
    val base = "Трата забирает " + rubText(Kop(over)) + "\u00A0₽ из отложенного на платежи и жизнь до зарплаты."
    if (monthly <= 0L) return base
    val days = goalShiftDays(over, monthly)
    return base + " Цель сдвинется на " + days + " дн."
}

/** На сколько дней сдвинется цель при нехватке [over] и сумме на цели [monthly] в месяц. */
internal fun goalShiftDays(over: Long, monthly: Long): Long =
    if (monthly <= 0L || over <= 0L) 0L else ((over * 30L + monthly - 1L) / monthly).coerceAtLeast(1L)
