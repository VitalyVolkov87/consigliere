package com.wolfpaw.consigliere3.core

import com.wolfpaw.consigliere3.core.ser.DateTextSerializer
import com.wolfpaw.consigliere3.core.ser.YearMonthTextSerializer
import kotlinx.serialization.Serializable

/**
 * Календарная дата без часового пояса и без системных часов: «сегодня» приходит снаружи,
 * поэтому расчёт воспроизводим в тестах и одинаков на Android и iOS.
 */
@Serializable(with = DateTextSerializer::class)
data class Date(val y: Int, val m: Int, val d: Int) : Comparable<Date> {
    init { require(m in 1..12) { "месяц $m" }; require(d in 1..daysIn(y, m)) { "нет дня $d в $y-$m" } }

    val epochDay: Long get() = toEpochDay(y, m, d)
    /** 1 - понедельник, 7 - воскресенье. */
    val dayOfWeek: Int get() = (((epochDay + 3) % 7 + 7) % 7 + 1).toInt()
    val isWeekend: Boolean get() = dayOfWeek >= 6
    val ym: YearMonth get() = YearMonth(y, m)

    fun plusDays(n: Long): Date = fromEpochDay(epochDay + n)
    override fun compareTo(other: Date) = epochDay.compareTo(other.epochDay)
    override fun toString() = "$y-${m.pad()}-${d.pad()}"
    private fun Int.pad() = toString().padStart(2, '0')

    companion object {
        fun parse(s: String): Date {
            val p = s.split('-')
            require(p.size == 3) { "дата не в формате гггг-мм-дд: $s" }
            return Date(p[0].toInt(), p[1].toInt(), p[2].toInt())
        }
        fun isLeap(y: Int) = (y % 4 == 0 && y % 100 != 0) || y % 400 == 0
        fun daysIn(y: Int, m: Int) = when (m) { 2 -> if (isLeap(y)) 29 else 28; 4, 6, 9, 11 -> 30; else -> 31 }

        /** Алгоритм Хиннанта: дни от 1970-01-01 без часовых поясов и без java.time. */
        fun toEpochDay(y0: Int, m: Int, d: Int): Long {
            val y = (if (m <= 2) y0 - 1 else y0).toLong()
            val era = (if (y >= 0) y else y - 399) / 400
            val yoe = y - era * 400
            val doy = (153 * (if (m > 2) m - 3 else m + 9) + 2) / 5 + d - 1
            return era * 146097 + yoe * 365 + yoe / 4 - yoe / 100 + doy - 719468
        }
        fun fromEpochDay(z0: Long): Date {
            val z = z0 + 719468
            val era = (if (z >= 0) z else z - 146096) / 146097
            val doe = z - era * 146097
            val yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365
            val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
            val mp = (5 * doy + 2) / 153
            val d = (doy - (153 * mp + 2) / 5 + 1).toInt()
            val m = (if (mp < 10) mp + 3 else mp - 9).toInt()
            return Date((yoe + era * 400 + if (m <= 2) 1 else 0).toInt(), m, d)
        }
    }
}

@Serializable(with = YearMonthTextSerializer::class)

data class YearMonth(val y: Int, val m: Int) : Comparable<YearMonth> {
    init { require(m in 1..12) { "месяц $m" } }
    val days: Int get() = Date.daysIn(y, m)
    val first: Date get() = Date(y, m, 1)
    val last: Date get() = Date(y, m, days)
    fun next() = if (m == 12) YearMonth(y + 1, 1) else YearMonth(y, m + 1)
    fun prev() = if (m == 1) YearMonth(y - 1, 12) else YearMonth(y, m - 1)
    fun day(d: Int) = Date(y, m, minOf(d, days))
    fun dates(): List<Date> = (1..days).map { Date(y, m, it) }
    override fun compareTo(other: YearMonth) = compareValuesBy(this, other, { it.y }, { it.m })
    override fun toString() = "$y-${m.toString().padStart(2, '0')}"
}
