package com.wolfpaw.consigliere.ui

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Part
import com.wolfpaw.consigliere.core.YearMonth

internal val MONTHS = listOf("Январь", "Февраль", "Март", "Апрель", "Май", "Июнь", "Июль", "Август", "Сентябрь", "Октябрь", "Ноябрь", "Декабрь")
internal val SHORT = listOf("янв", "фев", "мар", "апр", "май", "июн", "июл", "авг", "сен", "окт", "ноя", "дек")
internal val PREP = listOf("январе", "феврале", "марте", "апреле", "мае", "июне", "июле", "августе", "сентябре", "октябре", "ноябре", "декабре")
internal val GEN = listOf("января", "февраля", "марта", "апреля", "мая", "июня", "июля", "августа", "сентября", "октября", "ноября", "декабря")
internal val WD = listOf("ПН", "ВТ", "СР", "ЧТ", "ПТ", "СБ", "ВС")
internal val WD_LOW = listOf("пн", "вт", "ср", "чт", "пт", "сб", "вс")

fun monthTitle(ym: YearMonth) = "${MONTHS[ym.m - 1]} ${ym.y}"
fun monthShort(ym: YearMonth) = "${SHORT[ym.m - 1]} ${ym.y % 100}"
fun monthLow(ym: YearMonth) = MONTHS[ym.m - 1].lowercase()
fun dayMonth(d: Date) = "${d.d} ${GEN[d.m - 1]}"
/** «17 НОЯБРЯ, ВТ». */
fun dayHeader(d: Date) = "${d.d} ${GEN[d.m - 1].uppercase()}, ${WD[d.dayOfWeek - 1]}"
/** «1–9», «10–24». */
fun partShort(p: Part) = if (p.start == p.end) "${p.start.d}" else "${p.start.d}–${p.end.d}"
/** «10–24 ноября». */
fun partLong(p: Part) = if (p.start == p.end) dayMonth(p.start) else if (p.start.m == p.end.m) "${p.start.d}–${p.end.d} ${GEN[p.end.m - 1]}" else "${dayMonth(p.start)} – ${dayMonth(p.end)}"
/** «сегодня», «вчера», «2 ноября». */
fun relDay(d: Date, today: Date) = when (today.epochDay - d.epochDay) { 0L -> "сегодня"; 1L -> "вчера"; else -> dayMonth(d) }
/** «операция», «операции», «операций». */
fun plural(n: Int, one: String, few: String, many: String): String {
    val a = n % 100; val b = n % 10
    return if (a in 11..14) many else when (b) { 1 -> one; 2, 3, 4 -> few; else -> many }
}
fun ops(n: Int) = "$n ${plural(n, "операция", "операции", "операций")}"
fun days(n: Int) = "$n ${plural(n, "день", "дня", "дней")}"
