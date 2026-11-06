package com.wolfpaw.consigliere.claude.app

import com.wolfpaw.consigliere.claude.core.Date
import com.wolfpaw.consigliere.claude.core.Moment
import com.wolfpaw.consigliere.claude.core.Money
import com.wolfpaw.consigliere.claude.core.Period
import com.wolfpaw.consigliere.claude.core.YearMonth

private const val NBSP = ' '

/** Рубли с округлением и пробелами между разрядами: «45 000». Копейки — только если [kopecks]. */
fun Money.amount(kopecks: Boolean = false): String {
    if (kopecks) {
        val rub = minor / 100
        val kop = kotlin.math.abs(minor % 100)
        return groups(rub) + "," + kop.toString().padStart(2, '0')
    }
    val rounded = if (minor >= 0) (minor + 50) / 100 else -((-minor + 50) / 100)
    return groups(rounded)
}

fun Money.rub(): String = amount() + NBSP + "₽"

/** Со знаком: «+72 000 ₽», «−1 200 ₽». */
fun Money.signedRub(): String = (if (minor > 0) "+" else if (minor < 0) "−" else "") + Money(kotlin.math.abs(minor)).rub()

/** Тысячи: «2 326». */
fun Money.thousands(): String = groups((minor + 50_000) / 100_000)

private fun groups(value: Long): String {
    val neg = value < 0
    val digits = kotlin.math.abs(value).toString()
    val sb = StringBuilder()
    digits.forEachIndexed { i, c ->
        if (i > 0 && (digits.length - i) % 3 == 0) sb.append(NBSP)
        sb.append(c)
    }
    return (if (neg) "−" else "") + sb
}

private val genitive = listOf("января", "февраля", "марта", "апреля", "мая", "июня", "июля", "августа", "сентября", "октября", "ноября", "декабря")
private val nominative = listOf("Январь", "Февраль", "Март", "Апрель", "Май", "Июнь", "Июль", "Август", "Сентябрь", "Октябрь", "Ноябрь", "Декабрь")
private val short = listOf("янв", "фев", "мар", "апр", "мая", "июн", "июл", "авг", "сен", "окт", "ноя", "дек")
private val shortNom = listOf("янв", "фев", "мар", "апр", "май", "июн", "июл", "авг", "сен", "окт", "ноя", "дек")
private val weekdays = listOf("понедельник", "вторник", "среда", "четверг", "пятница", "суббота", "воскресенье")

fun Date.dayMonth(): String = "$day ${genitive[month - 1]}"
fun Date.dayShort(): String = "$day ${short[month - 1]}"
fun Date.weekday(): String = weekdays[dayOfWeek - 1]
fun Date.monthShort(): String = short[month - 1]
fun YearMonth.title(): String = "${nominative[month - 1]} $year"
fun YearMonth.shortName(): String = shortNom[month - 1]

/** «10–24 ноября», через месяц — «25 ноября – 9 января». */
fun Period.title(): String = "${start.day}–${end.day} ${genitive[month.month - 1]}"

private val monthPrepositional = listOf("январе", "феврале", "марте", "апреле", "мае", "июне", "июле", "августе", "сентябре", "октябре", "ноябре", "декабре")

/** «в феврале 2028». */
fun YearMonth.inMonth(): String = "в ${monthPrepositional[month - 1]} $year"

/** «18:05». */
fun Moment.hm(): String = "${minute / 60}:${(minute % 60).toString().padStart(2, '0')}"

/** «сегодня», «вчера», «16 ноября», для другого года — «16 ноября 2025». */
fun Date.relative(today: Date): String = when (today - this) {
    0 -> "сегодня"
    1 -> "вчера"
    -1 -> "завтра"
    else -> if (year == today.year) dayMonth() else "${dayMonth()} $year"
}

/** «18 ноября 2026». */
fun Date.full(): String = "${dayMonth()} $year"

/** Ставка из сотых долей процента: 2790 → «27,9%». */
fun rateText(bp: Int): String {
    val whole = bp / 100
    val frac = (bp % 100).toString().padStart(2, '0').trimEnd('0')
    return if (frac.isEmpty()) "$whole%" else "$whole,$frac%"
}

/** Число с правильным словом: 1 день, 2 дня, 5 дней. */
fun plural(n: Int, one: String, few: String, many: String): String {
    val m10 = n % 10
    val m100 = n % 100
    val word = when {
        m10 == 1 && m100 != 11 -> one
        m10 in 2..4 && m100 !in 12..14 -> few
        else -> many
    }
    return "$n $word"
}

/** Ввод суммы: «1 250», «1250,5». Пусто или ошибка — null. */
fun parseMoney(text: String): Money? = try {
    if (text.isBlank()) null else Money.parse(text.replace('−', '-'))
} catch (e: RuntimeException) {
    null
}

/** Сумма для поля ввода: без пробелов, копейки — только если есть. */
fun Money.input(): String {
    val rub = minor / 100
    val kop = kotlin.math.abs(minor % 100)
    return if (kop == 0L) rub.toString() else "$rub,${kop.toString().padStart(2, '0')}"
}

/** Ставка для поля ввода: 2790 → «27,9». */
fun rateInput(bp: Int): String = rateText(bp).removeSuffix("%")

/** Ставка из ввода: «27,9» → 2790. */
fun parseRate(text: String): Int? {
    val t = text.trim().replace(',', '.').removeSuffix("%")
    if (t.isEmpty()) return null
    val parts = t.split('.')
    if (parts.size > 2 || parts.any { p -> p.any { !it.isDigit() } }) return null
    val whole = parts[0].ifEmpty { "0" }.toIntOrNull() ?: return null
    val frac = parts.getOrElse(1) { "" }
    if (frac.length > 2) return null
    return whole * 100 + frac.padEnd(2, '0').toInt()
}

/** «25.12.2026». */
fun Date.dmy(): String = "${day.toString().padStart(2, '0')}.${month.toString().padStart(2, '0')}.$year"

/** «25.12.2026» или «25.12.26» → дата; ошибка — null. */
fun parseDmy(text: String): Date? {
    val p = text.trim().split('.')
    if (p.size != 3) return null
    val d = p[0].toIntOrNull() ?: return null
    val m = p[1].toIntOrNull() ?: return null
    val y = p[2].toIntOrNull()?.let { if (p[2].length == 2) 2000 + it else it } ?: return null
    if (p[2].length != 2 && p[2].length != 4) return null
    return runCatching { Date.of(y, m, d) }.getOrNull()
}

/** «12.2026». */
fun YearMonth.my(): String = "${month.toString().padStart(2, '0')}.$year"

fun parseMy(text: String): YearMonth? {
    val p = text.trim().split('.')
    if (p.size != 2) return null
    val m = p[0].toIntOrNull()?.takeIf { it in 1..12 } ?: return null
    val y = p[1].toIntOrNull()?.takeIf { it in 2000..2100 } ?: return null
    return YearMonth(y, m)
}

/** Короткие тысячи для графиков: «45», «1,2 м». */
fun Money.short(): String {
    val rub = minor / 100
    return when {
        kotlin.math.abs(rub) >= 1_000_000 -> {
            val m = rub / 100_000
            "${m / 10}${if (m % 10 != 0L) "," + kotlin.math.abs(m % 10) else ""} м"
        }
        else -> "${rub / 1000}"
    }
}

/** Процент из сотых долей: 1500 → «15». */
fun pct(bp: Int): String = rateText(bp).removeSuffix("%")

/** «3 месяца», «1 год 2 мес.» */
fun monthsText(n: Int): String = when {
    n < 12 -> plural(n, "месяц", "месяца", "месяцев")
    n % 12 == 0 -> plural(n / 12, "год", "года", "лет")
    else -> plural(n / 12, "год", "года", "лет") + " ${n % 12} мес."
}

/** «Ноябрь 2026» → «ноябрь 2026». */
fun YearMonth.titleLower(): String = title().replaceFirstChar { it.lowercase() }
