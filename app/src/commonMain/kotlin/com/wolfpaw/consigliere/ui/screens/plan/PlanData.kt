package com.wolfpaw.consigliere.ui.screens.plan

import com.wolfpaw.consigliere.core.finance.*
import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.finance.FinanceCalendarEntry
import com.wolfpaw.consigliere.core.finance.FinanceCapitalMonth
import com.wolfpaw.consigliere.core.finance.FinanceCheckRow
import com.wolfpaw.consigliere.core.finance.FinanceMonth
import com.wolfpaw.consigliere.core.finance.FinanceSnapshot

/**
 * Часть месяца плана для таблицы и диаграмм: границы и доля лимита из снимка.
 */
data class PlanPart(
    val start: Date,
    val end: Date,
    val allotted: Kop,
    val spent: Kop = Kop(0),
    val purchase: Kop = Kop(0),
    val cash: Kop? = null,
) {
    val days: Int get() = (end.epochDay - start.epochDay + 1).toInt()
    fun contains(d: Date): Boolean = d >= start && d <= end
}

/** Строка сверки месяца: дата и поправка денег. */
data class PlanCheck(val date: Date, val diff: Kop)

/**
 * Месяц плана для экрана: строка [FinanceMonth] и календарь месяца из того же снимка.
 *
 * Все числа берутся из чистого снимка [FinanceSnapshot]: второго расчёта нет, старый Engine
 * не вызывается. Суммы по видам платежей считаются из строк календаря месяца.
 */
data class PlanMonthData(
    val ym: YearMonth,
    val opening: Kop,
    val income: Kop,
    val payments: Kop,
    val cap: Kop,
    val closing: Kop,
    val ordinary: Kop = cap,
    val used: Kop = ordinary,
    val parts: List<PlanPart> = emptyList(),
    val entries: List<FinanceCalendarEntry> = emptyList(),
    val checks: List<PlanCheck> = emptyList(),
    val source: FinanceMonthRow? = null,
) {
    val left: Kop get() = source?.left ?: Kop(maxOf(0L, cap.v - used.v))
    val over: Kop get() = source?.over ?: Kop(maxOf(0L, used.v - cap.v))
    val life: Kop get() = source?.cap ?: if (parts.isEmpty()) cap else Kop(parts.sumOf { it.allotted.v })
    val delta: Kop get() = source?.delta ?: closing - opening
    val flows: JournalFlows by lazy { source?.flows ?: journalFlowsOf(entries) }
    val short: Boolean get() = cap.v == 0L && (source?.beforeLife ?: (opening + income - payments + flows.otherCash)).v < 0L
    val salaryIncome: Kop get() = flows.salaryWithoutAdvance
    val advanceIncome: Kop get() = flows.advance
    val otherIncome: Kop get() = income - flows.salary
    val movement by lazy { journalMovement(opening, closing, flows, life, source?.cashForLife, checks.map { it.date to it.diff }) }
    val periods by lazy {
        journalPeriods(opening, closing, entries, parts.map { JournalSegment(it.start, it.end, it.allotted, it.cash) },
            checks.map { it.date to it.diff })
    }

}

/** Месяц снимка в строку экрана плана: календарь и сверки берутся из того же снимка. */
internal fun planMonthOf(
    month: FinanceMonth,
    entries: List<FinanceCalendarEntry>,
    checks: List<FinanceCheckRow>,
): PlanMonthData = PlanMonthData(
    ym = month.ym,
    source = month.row,
    opening = month.row.opening,
    income = month.row.income,
    payments = month.row.payments,
    cap = month.row.cap,
    closing = month.row.closing,
    ordinary = month.row.ordinary,
    used = month.row.used,
    parts = month.parts.map { part ->
        PlanPart(
            start = part.start,
            end = part.end,
            allotted = part.allotted,
            spent = part.spent,
            purchase = part.purchase,
            cash = part.cashForLife,
        )
    },
    entries = entries,
    checks = checks.map { PlanCheck(it.date, it.diff) },
)

/** Все месяцы плана из полного снимка. У заблокированного снимка месяцев нет. */
internal fun planMonthsOf(snapshot: FinanceSnapshot): List<PlanMonthData> {
    if (snapshot.blocked) return emptyList()
    return snapshot.months.map { month ->
        planMonthOf(
            month = month,
            entries = snapshot.calendar.ofMonth(month.ym),
            checks = snapshot.checks.filter { it.date.ym == month.ym },
        )
    }
}

/** Сумма отрицательных строк месяца по началу ссылки. */
internal fun PlanMonthData.loansSum(): Kop = flows.loans
internal val JournalFlows.cardMinimum: Kop
    get() = Kop(-cardEvents.filter { it.ref.startsWith("cardmin:") }.sumOf { it.amount.v })

internal fun PlanMonthData.billsSum(): Kop = flows.bills + flows.cardMinimum
internal fun PlanMonthData.prepaySum(): Kop = flows.early
internal fun PlanMonthData.goalsSum(): Kop = flows.goals

internal fun planCapitalOf(snapshot: FinanceSnapshot): Map<YearMonth, FinanceCapitalMonth> =
    snapshot.capital.associateBy { it.ym }

/** Нулевой сдвиг всегда относится к текущему месяцу, даже когда перед ним добавлена история. */
internal fun planShift(origin: YearMonth, month: YearMonth) =
    (month.y - origin.y) * 12 + month.m - origin.m

internal data class PlanHistoryRow(val month: PlanMonthData, val capital: FinanceCapitalMonth?)

internal fun historyRow(profile: com.wolfpaw.consigliere.core.model.Profile, month: YearMonth): PlanHistoryRow? {
    val past = com.wolfpaw.consigliere.ui.screens.money.historicalFeedSnapshot(profile, month)
    if (past.blocked) return null
    val entry = past.months.firstOrNull { it.ym == month } ?: return null
    return PlanHistoryRow(planMonthOf(entry, past.calendar.ofMonth(month),
        past.checks.filter { it.date.ym == month }), past.capital.firstOrNull { it.ym == month })
}
