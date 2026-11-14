package com.wolfpaw.consigliere.ui

import com.wolfpaw.consigliere.core.*

/** Подписи премии (FIN-BONUS) для формы, листа работы и «Как посчитано». */

private val QUARTER_MONTHS = listOf(listOf(1, 4, 7, 10), listOf(2, 5, 8, 11), listOf(3, 6, 9, 12))

/** Месяцы квартальной премии по номеру месяца в квартале (1–3). */
internal fun quarterMonths(q: Int): List<Int> = QUARTER_MONTHS[(q - 1).coerceIn(0, 2)]

/** Номер месяца в квартале (1–3), если [months] — квартальный набор; иначе null. */
internal fun quarterOf(months: List<Int>): Int? = QUARTER_MONTHS.indexOfFirst { it == months.sorted() }.takeIf { it >= 0 }?.plus(1)

/** «март, июнь, сентябрь, декабрь». */
internal fun monthList(months: List<Int>) = months.sorted().joinToString(", ") { MONTHS[it - 1].lowercase() }

/** Когда премия: «Каждый месяц», «Раз в квартал: март, июнь, сентябрь, декабрь», «Раз в год: декабрь», «Один раз: 1 апреля 2027». */
fun bonusWhen(b: Bonus): String = b.payDate.let { pd -> when {
    pd != null -> "Один раз: ${dayMonth(pd)} ${pd.y}"
    b.months.isEmpty() -> "Каждый месяц"
    quarterOf(b.months) != null -> "Раз в квартал: ${monthList(b.months)}"
    b.months.size == 1 -> "Раз в год: ${monthList(b.months)}"
    else -> "В месяцы: ${monthList(b.months)}"
} }

/** От чего процент: пусто для суммы. */
fun bonusBase(b: Bonus): String = when {
    b.fixed > 0 -> ""
    b.onWorked -> "от оклада за отработанные дни"
    else -> "от полного оклада"
}

/** Размер и база: «20% от оклада за отработанные дни», «15 000 ₽». */
fun bonusSizeFull(b: Bonus): String = if (b.fixed > 0) b.sizeText() else "${b.sizeText()} ${bonusBase(b)}"

/**
 * Формула строки премии в расчётном листке: «20% от оклада за отработанные дни 40 000», «сумма 15 000».
 * [base] — оклад, от которого посчитан процент (для суммы не нужен). Если на премию не начисляются районный и северная — об этом в конце.
 */
fun bonusFormula(b: Bonus, base: Kop, hasCoefficients: Boolean): String {
    val size = if (b.fixed > 0) "сумма ${money(b.fixed)}" else "${b.sizeText()} ${bonusBase(b)} ${money(base)}"
    return if (!hasCoefficients || b.withCoefficients) size else "$size, без районного и северной"
}

/** Оклад, от которого посчитан процент строки премии: за отработанные дни — оклад листка, полный — по сумме премии. Для суммы 0. */
fun bonusBaseOf(line: BonusLine, s: Payslip): Kop = when {
    line.bonus.fixed > 0 -> 0L
    line.bonus.onWorked -> s.base
    else -> divRound(line.amount * 10_000, maxOf(1, line.bonus.bp).toLong())
}

/** Строки премий листка для таблицы: «Премия «Квартальная»» и сумма. */
fun bonusRows(s: Payslip): List<Pair<String, String>> = s.bonusLines.filter { it.amount > 0 }.map { "Премия «${it.bonus.name}»" to money(it.amount) }
