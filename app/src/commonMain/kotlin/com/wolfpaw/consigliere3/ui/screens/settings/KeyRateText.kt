package com.wolfpaw.consigliere3.ui.screens.settings

import com.wolfpaw.consigliere3.core.Date
import com.wolfpaw.consigliere3.core.engine.interestAllowance
import com.wolfpaw.consigliere3.core.model.Bp
import com.wolfpaw.consigliere3.core.model.KeyRateTerm
import com.wolfpaw.consigliere3.ui.kit.rubText
import com.wolfpaw.consigliere3.ui.screens.money.bpText

/**
 * Слова про ключевую ставку для настроек: само число, его происхождение и во что оно превращается.
 *
 * Необлагаемые проценты за год это 1 000 000 ₽ × ключевая ставка. Сумму считает ядро
 * ([interestAllowance]), а не экран: второго расчёта денег нет.
 *
 * Решение владельца 28.11 (`B-35`): значение по умолчанию приходит с обновлением, а ручная правка
 * человека сохраняется. Поэтому строка говорит, чьё число сейчас работает.
 */

/**
 * Слово после числа процентов: 16 процентов, 16,5 процента, 4 процента, 1 процент.
 * Дробное число всегда берёт «процента», целое смотрит на последнюю цифру и на 11…14.
 */
internal fun percentWord(bp: Bp): String {
    if (bp.v % 100 != 0) return "процента"
    val whole = bp.v / 100
    val last = whole % 10
    val teen = whole % 100 in 11..14
    return when {
        teen -> "процентов"
        last == 1 -> "процент"
        last in 2..4 -> "процента"
        else -> "процентов"
    }
}

fun keyRateLine(bp: Bp, own: Boolean): String {
    val source = if (own) "Ваше значение" else "Значение версии"
    val allowance = rubText(interestAllowance(bp))
    return "$source: ${bpText(bp)} ${percentWord(bp)} годовых. Необлагаемые проценты за год: $allowance\u00A0₽."
}

/** Ставка записи словами: «18 процентов годовых», «16,5 процента годовых». */
fun keyRateValueWords(bp: Bp): String = "${bpText(bp)} ${percentWord(bp)} годовых"

/** День словами и числом: «1 марта 2026». Год нужен, потому что история живёт годами. */
fun keyRateDateWords(d: Date): String {
    val months = listOf(
        "января", "февраля", "марта", "апреля", "мая", "июня",
        "июля", "августа", "сентября", "октября", "ноября", "декабря",
    )
    return "${d.d} " + months[(d.m - 1).coerceIn(0, 11)] + " ${d.y}"
}

/**
 * Строка об истории: сколько записей и с какого дня последняя. Пустая история это одна ставка
 * на весь план, и так и говорится: человек не должен думать, что настройка сломалась.
 */
fun keyRateHistoryLine(terms: List<KeyRateTerm>): String {
    val last = terms.maxByOrNull { it.from } ?: return "Записей в истории ставки нет: на весь план работает одна ставка."
    return "Записей в истории ставки: ${terms.size}, последняя с ${keyRateDateWords(last.from)}."
}

/**
 * Строка о необлагаемой сумме года: год берёт максимальную ставку на 1-е число месяцев
 * (ст. 214.2 НК), поэтому сумма года может быть больше, чем ставка последней записи.
 */
fun keyRateYearLine(bp: Bp, year: Int): String {
    val allowance = rubText(interestAllowance(bp))
    return "Необлагаемые проценты $year года: $allowance\u00A0₽. " +
        "Год берёт максимальную ставку на 1-е число месяцев: ${keyRateValueWords(bp)}."
}
