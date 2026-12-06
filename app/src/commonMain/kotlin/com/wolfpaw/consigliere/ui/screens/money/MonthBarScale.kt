package com.wolfpaw.consigliere.ui.screens.money

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.engine.MonthPart

/**
 * Шкала полосы месяца. Считается от начала первой части, а не от первого числа календаря:
 * профиль, начатый 6 декабря, не показывает пустые дни 1-5 и не ставит подпись «1» там,
 * где денег ещё не было.
 */
internal data class MonthBarScale(
    val first: Date,
    val last: Date,
    val totalDays: Int,
    /** Дни под границами частей: начало первой части, начала следующих и конец последней. */
    val marks: List<Int>,
)

internal fun monthBarScale(parts: List<MonthPart>): MonthBarScale? {
    val first = parts.firstOrNull()?.start ?: return null
    val last = parts.last().end
    val marks = buildList {
        add(first.d)
        parts.drop(1).forEach { add(it.start.d) }
        add(last.d)
    }
    return MonthBarScale(first, last, (last.epochDay - first.epochDay + 1).toInt(), marks)
}

/** Доля прожитого внутри шкалы: 1 день из 26 это 1/26, а не 1/31. */
internal fun monthBarFraction(day: Date, scale: MonthBarScale): Float =
    ((day.epochDay - scale.first.epochDay + 1).toFloat() / scale.totalDays).coerceIn(0f, 1f)
