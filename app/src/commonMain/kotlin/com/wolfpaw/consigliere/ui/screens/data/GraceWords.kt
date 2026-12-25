package com.wolfpaw.consigliere.ui.screens.data

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.ui.screens.money.monthTitleGenitive

/** Месяц через [n] месяцев: 2026-12 плюс 2 это 2027-02. */
private fun graceShiftMonths(ym: YearMonth, n: Int): YearMonth {
    val z = ym.y * 12 + (ym.m - 1) + n
    val y = if (z >= 0) z / 12 else -((-z + 11) / 12)
    return YearMonth(y, z - y * 12 + 1)
}

/** Сколько месяцев от [a] до [b]: от 2026-12 до 2027-02 это 2. */
private fun graceMonthsBetween(a: YearMonth, b: YearMonth): Int =
    (b.y - a.y) * 12 + (b.m - a.m)

// ---------------------------------------------------------------------------------------------
// Льготный период кредита, он же кредитные каникулы (решение владельца 28.11, B-38)
//
// Слова и границы ввода живут здесь, а не в экране: их проверяет тест числами, а экран только
// показывает. Денег здесь не считается: проценты в долг и сдвиг срока даёт ядро, экран печатает.
// ---------------------------------------------------------------------------------------------

/** «6 месяцев», «1 месяц», «3 месяца»: число с правильным словом. */
internal fun graceMonthsWord(n: Int): String = when {
    n % 10 == 1 && n % 100 != 11 -> "месяц"
    n % 10 in 2..4 && n % 100 !in 12..14 -> "месяца"
    else -> "месяцев"
}

/** Период словами: «с марта 2027, 6 месяцев». */
internal fun graceTitle(from: YearMonth, months: Int): String =
    "с " + monthTitleGenitive(from.m) + " " + from.y + ", " + months + " " + graceMonthsWord(months)

/**
 * Что человек получит от периода, словами. Это ответ на «что происходит с процентами и телом»:
 * платежа нет, тело не гасится, проценты уходят в долг, срок сдвигается.
 */
internal fun graceRule(): String =
    "Платить в эти месяцы не нужно: тело кредита не гасится, проценты уходят в долг, срок сдвигается."

/** Строка карточки кредита: «льготный период: с марта 2027, 6 месяцев». Без периода пустая строка. */
internal fun graceLine(from: YearMonth?, months: Int): String =
    if (from == null || months < 1) "" else "льготный период: " + graceTitle(from, months)

/** Сколько месяцев: только целое число, пусто и мусор дают null. */
internal fun parseGraceMonths(text: String): Int? {
    val cleaned = text.trim()
    if (cleaned.isEmpty() || cleaned.any { !it.isDigit() }) return null
    return cleaned.toIntOrNull()
}

/** Последний месяц периода, записанного с [from] на [months] месяцев. */
internal fun graceLastOf(from: YearMonth, months: Int): YearMonth = graceShiftMonths(from, months - 1)

/**
 * Почему период не берётся, или null, если берётся.
 *
 * Границы взяты из правила «прошлое не пересчитывается»: начало не ставится в прожитом месяце,
 * а у начавшегося периода начало не меняется. Срок можно менять только так, чтобы последний месяц
 * был не раньше текущего: этим человек заканчивает период, не переписывая прожитое.
 *
 * [saved] и [savedMonths] это уже записанный период, null значит его нет.
 */
internal fun graceProblem(
    from: YearMonth,
    months: Int,
    today: Date,
    skipMonths: List<YearMonth>,
    saved: YearMonth? = null,
    savedMonths: Int = 0,
    closedAt: Date? = null,
): String? {
    if (months !in 1..36) return "Срок льготного периода: от 1 до 36 месяцев."
    val started = saved != null && savedMonths >= 1 && saved < today.ym
    if (started && from != saved) return "Льготный период уже начался: начало не меняется."
    if (!started && from < today.ym) {
        return "Льготный период не начинается в прошлом. Прошлые месяцы не пересчитываются."
    }
    if (closedAt != null && from > closedAt.ym) return "Кредит закрыт раньше. Льготный период не нужен."
    if (graceLastOf(from, months) < today.ym) {
        return "Этот льготный период уже прошёл. Прошлые месяцы не пересчитываются."
    }
    val busy = (0 until months).map { graceShiftMonths(from, it) }.firstOrNull { it in skipMonths }
    if (busy != null) {
        return "Месяц " + skipMonthTitle(busy) + " уже в отсрочке: один месяц не может быть и отсрочкой, и льготой."
    }
    return null
}

/**
 * Сколько месяцев останется, если закончить период текущим месяцем. Меньше одного значит,
 * что период ещё не начался: тогда человек его просто снимает.
 */
internal fun graceMonthsThroughToday(from: YearMonth, today: Date): Int = graceMonthsBetween(from, today.ym) + 1

/** Период записан: что человек прочитает. */
internal fun graceSetMessage(from: YearMonth, months: Int): String =
    "Льготный период записан: " + graceTitle(from, months) + ". Платежа в этих месяцах нет."

/** Период закончен текущим месяцем. */
internal fun graceEndMessage(last: YearMonth): String =
    "Льготный период закончен: последний месяц " + skipMonthTitle(last) + ". Дальше платёж по графику."

/** Период снят целиком, платежи вернулись. */
internal fun graceRemoveMessage(): String = "Льготный период снят: платежи вернулись в график."
