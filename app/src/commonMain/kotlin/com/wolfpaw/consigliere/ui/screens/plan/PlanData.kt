package com.wolfpaw.consigliere.ui.screens.plan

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
) {
    /** Сколько уже занято сверх лимита: та же формула, что у строки бюджета снимка. */
    val left: Kop get() = Kop(maxOf(0L, cap.v - used.v))
    val over: Kop get() = Kop(maxOf(0L, used.v - cap.v))

    /** Жизнь месяца: сумма лимитов частей, а без частей предел строки. */
    val life: Kop get() = if (parts.isEmpty()) cap else Kop(parts.sumOf { it.allotted.v })

    /** Изменение денег месяца: конец минус начало. */
    val delta: Kop get() = Kop(closing.v - opening.v)

    /** Нехватка: предел месяца нулевой, а обязательства больше входа с доходом. */
    val short: Boolean get() = cap.v == 0L && opening.v + income.v - payments.v +
        entries.filterNot { it.isIncome || it.isPayment }.sumOf { it.amount.v } < 0L

    val salaryIncome: Kop
        get() = Kop(
            entries.filter { it.isIncome }.filter {
                it.ref.startsWith("salary:") || it.ref.startsWith("vacation:")
            }.sumOf { it.amount.v },
        )

    val advanceIncome: Kop
        get() = Kop(
            entries.filter { it.isIncome && it.ref.startsWith("advance:") }
                .sumOf { it.amount.v },
        )

    val otherIncome: Kop
        get() = Kop(income.v - salaryIncome.v - advanceIncome.v)
}

/** Месяц снимка в строку экрана плана: календарь и сверки берутся из того же снимка. */
internal fun planMonthOf(
    month: FinanceMonth,
    entries: List<FinanceCalendarEntry>,
    checks: List<FinanceCheckRow>,
): PlanMonthData = PlanMonthData(
    ym = month.ym,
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
internal fun PlanMonthData.negativeSum(vararg prefixes: String): Kop = Kop(
    entries.filter { entry ->
        entry.amount.v < 0L && prefixes.any { prefix -> entry.ref.startsWith(prefix) }
    }.sumOf { -it.amount.v },
)

internal fun PlanMonthData.loansSum(): Kop = negativeSum("loan:")
internal fun PlanMonthData.billsSum(): Kop = negativeSum("bill:", "series:")
internal fun PlanMonthData.prepaySum(): Kop = negativeSum("prepay:", "loanprepay:")
internal fun PlanMonthData.goalsSum(): Kop = negativeSum("goal:")

/** Полный снимок плана: капитал месяца по месяцам. */
internal fun planCapitalOf(snapshot: FinanceSnapshot): Map<YearMonth, FinanceCapitalMonth> =
    snapshot.capital.associateBy { it.ym }
