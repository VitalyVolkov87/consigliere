package com.wolfpaw.consigliere.ui.screens.money

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.engine.Engine
import com.wolfpaw.consigliere.core.engine.MonthBudget
import com.wolfpaw.consigliere.core.model.OpKind
import com.wolfpaw.consigliere.core.model.observationOrder
import com.wolfpaw.consigliere.core.rubEquivalent
import com.wolfpaw.consigliere.ui.kit.rubText

/**
 * Строка «Останется к следующему приходу» (решение владельца 18.12): показывается всегда под
 * остатком периода. Сумма это свободные деньги на день перед ближайшим приходом, минус уже
 * записанные траты: движок вычел обязательства и жизнь по плану до этого дня, а трата это факт,
 * которого прогноз не видит. Проверка траты до сохранения показывает то же число после траты.
 *
 * Строка называется «к следующему приходу», а не «к зарплате»: ближайший приход может быть
 * процентами, кэшбэком или пенсией, и называть его зарплатой неправильно (B-640).
 */
internal data class SalaryLeft(val date: Date?, val amount: Kop)

/** Ближайший приход не раньше сегодняшнего дня по плану. */
internal fun nextIncomeDate(plan: List<MonthBudget>, today: Date): Date? =
    plan.asSequence()
        .flatMap { it.income.asSequence() }
        .filter { it.amount.v > 0L && it.date >= today }
        .map { it.date }
        .minOrNull()

/** Свободные деньги к ближайшему приходу: на день перед ним включительно, минус записанные траты. */
internal fun salaryLeftNow(engine: Engine?, plan: List<MonthBudget>, today: Date): SalaryLeft {
    val date = nextIncomeDate(plan, today) ?: return SalaryLeft(null, Kop(0))
    val on = if (date > today) date.plusDays(-1) else date
    val forecast = engine?.freeMoneyOn(on) ?: Kop(0)
    val spent = recordedSpendRub(engine, on)
    return SalaryLeft(date, Kop(forecast.v - spent.v))
}

internal fun salaryLeftLine(left: SalaryLeft): String =
    if (left.date == null) {
        "Останется к следующему приходу: приходов не запланировано"
    } else {
        "Останется к следующему приходу " + dayMonth(left.date) + ": " + rubText(left.amount) + "\u00A0₽"
    }

/** Проверка траты до сохранения: сколько останется к следующему приходу после этой суммы. */
internal fun spendAfterLine(left: SalaryLeft, spend: Kop): String =
    "Останется к следующему приходу: " + rubText(Kop(left.amount.v - spend.v)) + "\u00A0₽"

/**
 * Записанные траты до дня [on] включительно в рублях. Прогноз свободных денег траты не видит,
 * поэтому их вычитаем здесь (B-628). Сверка уже отражает траты до дня последней сверки, поэтому
 * вычитаются только траты после неё.
 */
private fun recordedSpendRub(engine: Engine?, on: Date): Kop {
    val p = engine?.profile ?: return Kop(0)
    val lastObs = p.observations.filter { it.date <= on }.maxWithOrNull(observationOrder)?.date
    val since = lastObs ?: p.startDate
    return Kop(
        p.ops.asSequence()
            .filter { it.kind == OpKind.SPEND && it.amount.v < 0L && it.date > since && it.date <= on }
            .sumOf { -it.rubEquivalent(p.accounts).v },
    )
}

/**
 * Предупреждение при вводе траты, которая забирает из отложенного (решение владельца 17.12, `B-607`).
 * Если трата больше остатка к следующему приходу, она берёт деньги из платежей, тонкого месяца
 * или целей. Без запланированного прихода предупреждения нет: не от чего отталкиваться (B-652).
 * Для цели показывается, на сколько дней она сдвинется при текущей сумме на цели в месяц.
 */
internal fun spendFromDeferredWarning(
    profile: com.wolfpaw.consigliere.core.model.Profile?,
    left: SalaryLeft,
    spend: Kop,
): String? {
    if (left.date == null || spend.v <= 0L) return null
    val over = spend.v - left.amount.v
    if (over <= 0L) return null
    val monthly = profile?.goalMonthly?.v ?: 0L
    val base = "Трата забирает " + rubText(Kop(over)) + "\u00A0₽ из отложенного на платежи и жизнь до следующего прихода."
    if (monthly <= 0L) return base
    val days = goalShiftDays(over, monthly)
    return base + " Цель сдвинется на " + days + " дн."
}

/** На сколько дней сдвинется цель при нехватке [over] и сумме на цели [monthly] в месяц. */
internal fun goalShiftDays(over: Long, monthly: Long): Long =
    if (monthly <= 0L || over <= 0L) 0L else ((over * 30L + monthly - 1L) / monthly).coerceAtLeast(1L)
