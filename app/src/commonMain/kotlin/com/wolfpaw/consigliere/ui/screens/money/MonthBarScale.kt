package com.wolfpaw.consigliere.ui.screens.money

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.engine.MonthPart

/**
 * Шкала полосы месяца. Всегда календарный месяц целиком: с 1-го по последнее число.
 *
 * Слова владельца 10.12: профиль, начатый 6 декабря, должен показывать весь декабрь,
 * а не обрезать полосу до дня старта. Дни до начала первой части остаются пустыми:
 * денег в них ещё не было, и пустое место это и показывает.
 *
 * [leadDays] это дни месяца до первой части, [trailDays] после последней. Части месяца
 * по-прежнему начинаются с дня старта профиля: расчёт денег не меняется, меняется только
 * ширина полосы, на которой эти части нарисованы.
 */
internal data class MonthBarScale(
    /** Первое число месяца. */
    val first: Date,
    /** Последнее число месяца. */
    val last: Date,
    /** Дней в месяце: по ним считается вес любого отрезка. */
    val totalDays: Int,
    /** Дни до первой части: у профиля, начатого 6-го числа, это 1-5. */
    val leadDays: Int,
    /** Дни после последней части; у обычного месяца ноль. */
    val trailDays: Int,
    /** Дни под границами: 1-е, начало каждой следующей части и последнее число. */
    val marks: List<Int>,
)

internal fun monthBarScale(parts: List<MonthPart>): MonthBarScale? {
    val start = parts.firstOrNull() ?: return null
    val ym = start.start.ym
    val first = ym.first
    val last = ym.last
    val totalDays = ym.days
    val partFirst = parts.first().start
    val partLast = parts.last().end
    val leadDays = (partFirst.epochDay - first.epochDay).toInt().coerceIn(0, totalDays)
    val trailDays = (last.epochDay - partLast.epochDay).toInt().coerceIn(0, totalDays - leadDays)
    val marks = buildList {
        add(first.d)
        parts.forEach { p -> if (p.start > first && p.start <= last) add(p.start.d) }
        if (last.d !in this) add(last.d)
    }.distinct().sorted()
    return MonthBarScale(first, last, totalDays, leadDays, trailDays, marks)
}

/**
 * Доля полосы, на которой стоит день: середина дня, а не его начало.
 *
 * Точка «Сегодня» должна попадать внутрь отрезка, в котором лежит день. Начало дня 21-го
 * при границе части 21-го стояло бы ровно на стыке двух отрезков и читалось как чужой.
 * 1-е число даёт 1/62 ширины, последнее остаётся внутри полосы.
 */
internal fun monthBarFraction(day: Date, scale: MonthBarScale): Float =
    (((day.epochDay - scale.first.epochDay).toFloat() + 0.5f) / scale.totalDays).coerceIn(0f, 1f)
