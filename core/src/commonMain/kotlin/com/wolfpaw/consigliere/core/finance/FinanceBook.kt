package com.wolfpaw.consigliere.core.finance

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.model.Profile

/** Одна проекция на версию профиля и дату. Первые 13 месяцев разделяют строки,
 * части, долги и сверки с длинным журналом. Окно отображения не влияет на графики. */
class FinanceBook private constructor(val full: FinanceSnapshot) {
    val overview: FinanceSnapshot by lazy {
        val window = FinanceWindow()
        val end = full.asOf.ym.shiftBy(window.calculationMonths - 1)
        val months = full.months.take(window.months)
        val last = months.lastOrNull()?.ym ?: full.asOf.ym
        full.copy(
            window = window,
            months = months,
            calendar = FinanceCalendar(full.calendar.entries.filter { it.date.ym <= end }),
            capital = full.capital.take(window.months),
            remainder = full.remainder?.let { it.copy(free = it.free.filterKeys { ym -> ym <= last }) },
        )
    }

    companion object {
        fun calculate(profile: Profile, asOf: Date): FinanceBook =
            FinanceBook(FinanceEngine(FinanceWindow(240, 12)).calculate(profile, asOf))
    }
}

/** Лимит периода и ликвидность до прихода. Утром даты выплаты первыми идут списания. */
enum class JournalHorizon { PAYDAY, INCOME, PERIOD_END }

data class JournalAvailability(
    val until: Date, val horizon: JournalHorizon, val amount: Kop, val plan: Kop,
    val floor: Kop, val opening: Kop, val before: Kop, val payments: Kop,
    val dayIncome: Kop, val dayPayments: Kop, val monthAvailable: Kop,
) {
    val shortfall: Kop get() = Kop((-floor.v).coerceAtLeast(0L))
}

fun FinanceSnapshot.spendingOn(day: Date = asOf): JournalAvailability? {
    if (blocked) return null
    val month = months.firstOrNull { it.ym == day.ym } ?: return null
    val part = month.parts.firstOrNull { day in it.start..it.end } ?: return null
    val cash = availability ?: return null
    val point = if (day > asOf) cash.points.firstOrNull { it.date == day } else null
    val opening = if (point == null) cash.onAccounts else point.reserve + point.guideShare
    val end = asOf.ym.shiftBy(FinanceWindow().calculationMonths - 1)
    val events = calendar.entries.filter { it.date > day && it.date.ym <= end && !it.ref.startsWith("financecheck:") }
    val payday = events.firstOrNull { it.isIncome && (it.ref.startsWith("advance:") || it.ref.startsWith("salary:")) }
    val next = payday ?: events.firstOrNull { it.isIncome }
    val until = next?.date ?: part.end
    val horizon = when {
        payday != null -> JournalHorizon.PAYDAY
        next != null -> JournalHorizon.INCOME
        else -> JournalHorizon.PERIOD_END
    }
    var running = opening.v
    var floor = running
    var dayIncome = 0L
    var dayPayments = 0L
    var incomes = 0L
    var payments = 0L
    var monthAvailable = running
    for ((date, group) in events.filter { it.date <= until || it.date.ym == day.ym }
        .groupBy { it.date }.entries.sortedBy { it.key }) {
        if (date.ym == day.ym) monthAvailable += group.sumOf { it.amount.v }
        if (date > until) continue
        running += group.sumOf { minOf(it.amount.v, 0L) }
        floor = minOf(floor, running)
        running += group.sumOf { maxOf(it.amount.v, 0L) }
        val pay = -group.sumOf { if (it.isPayment) it.amount.v else 0L }
        val income = group.sumOf { if (it.isIncome) it.amount.v else 0L }
        payments += pay
        if (date == until && next != null) {
            dayPayments = pay
            dayIncome = income
        } else incomes += income
    }
    val plan = minOf(part.working.working.v, month.row.left.v).coerceAtLeast(0L)
    return JournalAvailability(until, horizon, Kop(minOf(plan, floor.coerceAtLeast(0L))), Kop(plan),
        Kop(floor), opening, Kop(incomes), Kop(payments), Kop(dayIncome), Kop(dayPayments), Kop(monthAvailable))
}

val FinanceSnapshot.availableFromOwn: Kop get() = spendingOn()?.amount ?: Kop(0)
val FinanceSnapshot.cardBudgetLeft: Kop get() = Kop(cardAllowances().values.sumOf { it.v })
val FinanceSnapshot.availableForPurchases: Kop get() = availableFromOwn + cardBudgetLeft
val FinanceSnapshot.monthForPurchases: Kop? get() = remaining?.plus(cardBudgetLeft)
