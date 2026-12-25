package com.wolfpaw.consigliere.ui.kit

/**
 * Формат ввода: в поле попадает только то, из чего складывается число.
 *
 * Разряды разделяются узким неразрывным пробелом, тем же, что в `fmtRub`: человек видит
 * «100 000», а разбор (`parseKop`, `parseRubText`) выбрасывает пробел и получает 100 000 рублей.
 * Один разделитель копеек: запятая или точка, оба читаются как запятая. Третий знак после
 * запятой отбрасывается: копеек две.
 *
 * Отдельный файл, потому что это правило одно на весь интерфейс, а не свойство одного поля.
 */

/** Узкий неразрывный пробел между разрядами. */
private const val Group = "\u202F"

/** Цифры, запятая и точка: всё остальное в число не входит. */
private fun numericPart(text: String): String = text.filter { it.isDigit() || it == ',' || it == '.' }

/** Целая часть по три разряда с конца. Ведущие нули не растут, но ноль остаётся нулём. */
internal fun groupedDigits(digits: String): String {
    if (digits.isEmpty()) return ""
    val body = digits.trimStart('0')
    if (body.isEmpty()) return "0"
    val out = StringBuilder()
    var taken = 0
    var i = body.lastIndex
    while (i >= 0) {
        if (taken == 3) {
            out.append(Group)
            taken = 0
        }
        out.append(body[i])
        taken++
        i--
    }
    return out.reverse().toString()
}

/**
 * Деньги: разряды, копейки, не больше двух знаков после запятой.
 * «50000» даёт «50 000», «12345,678» даёт «12 345,67», «,5» даёт «0,5».
 */
fun moneyTyping(text: String): String {
    val cleaned = numericPart(text).replace('.', ',')
    if (cleaned.isEmpty()) return ""
    val cut = cleaned.indexOf(',')
    if (cut < 0) return groupedDigits(cleaned)
    val whole = groupedDigits(cleaned.substring(0, cut)).ifEmpty { "0" }
    val tail = cleaned.substring(cut + 1).takeWhile { it.isDigit() }.take(2)
    return whole + "," + tail
}

/**
 * То же для сумм со знаком: минус впереди сохраняется, пока есть цифры.
 * «−78392» даёт «−78 392», «78-392» остаётся «78 392»: минус бывает только первым знаком.
 */
fun signedMoneyTyping(text: String): String {
    val trimmed = text.trimStart()
    val negative = trimmed.startsWith("-") || trimmed.startsWith("\u2212")
    val body = moneyTyping(text)
    return if (negative && body.isNotEmpty()) "\u2212" + body else body
}

/**
 * Проценты и доли: один разделитель, до трёх знаков до запятой и двух после.
 * «14,9» остаётся «14,9», «36.5» становится «36,5», второй разделитель отбрасывается.
 */
fun percentTyping(text: String): String {
    val cleaned = numericPart(text).replace('.', ',')
    if (cleaned.isEmpty()) return ""
    val cut = cleaned.indexOf(',')
    if (cut < 0) return cleaned.take(3)
    val whole = cleaned.substring(0, cut).take(3)
    val tail = cleaned.substring(cut + 1).takeWhile { it.isDigit() }.take(2)
    return whole + "," + tail
}

/** День месяца: две цифры, без разделителей. */
fun dayTyping(text: String): String = text.filter { it.isDigit() }.take(2)

/** Счётное поле: дни цикла, месяцы льготы. Четырёх цифр хватает с запасом. */
fun countTyping(text: String): String = text.filter { it.isDigit() }.take(4)
