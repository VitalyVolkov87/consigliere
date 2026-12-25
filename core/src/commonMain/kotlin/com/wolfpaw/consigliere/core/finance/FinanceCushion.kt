package com.wolfpaw.consigliere.core.finance

import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth

/**
 * Подушка на ближайшие месяцы жизни (решение владельца 29.11, `B-152`).
 *
 * Месяцы это ближайшие от даты расчёта месяцы снимка, а не первые месяцы плана. В каждом месяце
 * только постоянные платежи ([mustPay]) и жизнь ([life]); разовые траты, досрочка, цели, налоги и
 * удержания в подушку не входят. Своё число жизни из профиля заменяет жизнь плана во всех месяцах.
 * Своя сумма человека сильнее расчёта по сроку.
 *
 * Числа берутся из того же снимка: [mustPay] по календарю снимка тем же правилом, что
 * `FinanceMonthMoney.mustPay`, [life] это предел месяца `row.cap`. Второго расчёта денег нет.
 */
data class FinanceCushionMonth(val ym: YearMonth, val mustPay: Kop, val life: Kop) {
    val total: Kop get() = mustPay + life
}

/** Подушка снимка: [months] по порядку, своё число жизни и своя сумма, если заданы. */
data class FinanceCushion(
    val months: List<FinanceCushionMonth>,
    val ownLife: Kop? = null,
    val ownSum: Kop? = null,
) {
    /** Своя сумма задана и заменяет расчёт по сроку. */
    val custom: Boolean get() = ownSum != null && ownSum.v > 0L

    /** Расчёт по сроку без своей суммы: виден рядом, чтобы человек сравнивал. */
    val calculated: Kop get() = Kop(months.sumOf { it.total.v })

    /** Сколько нужно: своя сумма сильнее расчёта по сроку. */
    val need: Kop get() = if (custom) ownSum!! else calculated
}

/**
 * Собрать подушку по месяцам снимка и календарю.
 *
 * [from] это месяц даты расчёта: подушка это [cushionMonths] ближайших месяцев от него. Своё
 * число жизни и своя сумма действуют только положительные: ноль и отрицательное значение значат
 * «по расчёту», как в старом правиле. [cushionMonths] не меньше нуля.
 */
fun financeCushion(
    months: List<FinanceMonth>,
    calendar: FinanceCalendar,
    from: YearMonth,
    cushionLife: Kop?,
    cushionOwn: Kop?,
    cushionMonths: Int,
): FinanceCushion {
    val ownLife = cushionLife?.takeIf { it.v > 0L }
    val count = cushionMonths.coerceAtLeast(0)
    val all = financeCushionTimeline(months.map { it.row }, calendar, from, cushionLife)
    return FinanceCushion(months = all.take(count), ownLife = ownLife, ownSum = cushionOwn)
}

/**
 * Лента месяцев подушки от [from] до конца окна: из неё считаются нужда подушки на сегодня и
 * карточка подушки. Постоянные платежи берутся из календаря тем же правилом, что
 * `FinanceMonthMoney.mustPay`, жизнь это предел месяца `row.cap`, своя жизнь [cushionLife] сильнее.
 */
fun financeCushionTimeline(
    rows: List<FinanceMonthRow>,
    calendar: FinanceCalendar,
    from: YearMonth,
    cushionLife: Kop?,
): List<FinanceCushionMonth> {
    val ownLife = cushionLife?.takeIf { it.v > 0L }
    return rows.filter { it.ym >= from }.map { row ->
        val mustPay = calendar.ofMonth(row.ym).sumOf { entry ->
            if (entry.amount.v < 0L && financeMonthMustPayRef(entry.ref)) -entry.amount.v else 0L
        }
        FinanceCushionMonth(row.ym, Kop(mustPay), ownLife ?: row.cap)
    }
}

/**
 * Нужда подушки в месяце [ym]: сумма окна [count] месяцев от него, а своя сумма [ownSum] сильнее
 * расчёта. Окно режется концом ленты: месяцев за горизонтом нет, и число не выдумывается.
 */
fun financeCushionNeedAt(
    timeline: List<FinanceCushionMonth>,
    ym: YearMonth,
    count: Int,
    ownSum: Kop?,
): Kop {
    ownSum?.takeIf { it.v > 0L }?.let { return it }
    val n = count.coerceAtLeast(0)
    if (n == 0) return Kop(0)
    val end = YearMonth(ym.y + (ym.m - 1 + n) / 12, (ym.m - 1 + n) % 12 + 1)
    return Kop(timeline.filter { it.ym >= ym && it.ym < end }.sumOf { it.total.v })
}

/** Название срока словами: 1 месяц, 3 месяца, 6 месяцев. */
fun financeMonthsWord(n: Int): String {
    val ten = n % 100
    val one = n % 10
    return when {
        ten in 11..14 -> "месяцев"
        one == 1 -> "месяц"
        one in 2..4 -> "месяца"
        else -> "месяцев"
    }
}

/**
 * Свободно в месяц для карточки подушки: доходы минус все платежи месяца минус жизнь, а покрытая
 * жизнью часть плановой покупки не вычитается дважды.
 *
 * Считается по строке месяца снимка: [FinanceMonthRow.income] минус [FinanceMonthRow.payments]
 * минус плановые покупки `plannedSpends` минус `row.cap`, плюс покрытая пределом часть покупки.
 * Месяц вне окна и заблокированный снимок дают null: число не выдумывается.
 */
fun financeCushionFree(snapshot: FinanceSnapshot, ym: YearMonth): Kop? {
    if (snapshot.blocked) return null
    val month = snapshot.months.firstOrNull { it.ym == ym } ?: return null
    val purchase = month.plannedSpends.sumOf { it.amount.v }
    val covered = minOf(purchase, month.row.cap.v)
    return Kop(month.row.income.v - month.row.payments.v - purchase - month.row.cap.v + covered)
}
