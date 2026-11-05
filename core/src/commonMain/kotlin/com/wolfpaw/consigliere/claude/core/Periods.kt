package com.wolfpaw.consigliere.claude.core

/**
 * Календарный день без времени и часового пояса.
 * Своя реализация, чтобы ядро не зависело от библиотек: хранится номер дня от 1970-01-01.
 */
class Date private constructor(val epochDay: Int) : Comparable<Date> {
    val year: Int
    val month: Int
    val day: Int

    init {
        // Перевод номера дня в год, месяц, число (алгоритм Г. Хиннанта).
        val z = epochDay + 719468
        val era = (if (z >= 0) z else z - 146096) / 146097
        val doe = z - era * 146097
        val yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365
        val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
        val mp = (5 * doy + 2) / 153
        day = doy - (153 * mp + 2) / 5 + 1
        month = if (mp < 10) mp + 3 else mp - 9
        year = yoe + era * 400 + if (month <= 2) 1 else 0
    }

    val yearMonth: YearMonth get() = YearMonth(year, month)

    /** День недели: 1 — понедельник … 7 — воскресенье. */
    val dayOfWeek: Int get() = (epochDay + 3).mod(7) + 1

    fun plusDays(n: Int): Date = Date(epochDay + n)
    fun minusDays(n: Int): Date = Date(epochDay - n)
    operator fun minus(other: Date): Int = epochDay - other.epochDay
    operator fun rangeTo(other: Date): DateRange = DateRange(this, other)

    override fun compareTo(other: Date): Int = epochDay.compareTo(other.epochDay)
    override fun equals(other: Any?): Boolean = other is Date && other.epochDay == epochDay
    override fun hashCode(): Int = epochDay
    override fun toString(): String =
        "$year-${month.toString().padStart(2, '0')}-${day.toString().padStart(2, '0')}"

    companion object {
        fun ofEpochDay(epochDay: Int) = Date(epochDay)

        fun of(year: Int, month: Int, day: Int): Date {
            require(month in 1..12) { "Месяц — от 1 до 12: $month" }
            require(day in 1..YearMonth(year, month).length) { "Нет дня $day в $year-$month" }
            val y = if (month <= 2) year - 1 else year
            val era = (if (y >= 0) y else y - 399) / 400
            val yoe = y - era * 400
            val mp = if (month > 2) month - 3 else month + 9
            val doy = (153 * mp + 2) / 5 + day - 1
            val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
            return Date(era * 146097 + doe - 719468)
        }

        /** Разбор «2026-11-18». */
        fun parse(text: String): Date {
            val p = text.split('-')
            require(p.size == 3) { "Дата в виде ГГГГ-ММ-ДД: $text" }
            return of(p[0].toInt(), p[1].toInt(), p[2].toInt())
        }
    }
}

/** Отрезок дней включительно, можно перебирать. */
data class DateRange(val start: Date, val endInclusive: Date) : Iterable<Date> {
    operator fun contains(d: Date) = d >= start && d <= endInclusive
    val days: Int get() = (endInclusive - start + 1).coerceAtLeast(0)
    override fun iterator(): Iterator<Date> = object : Iterator<Date> {
        private var cursor = start
        override fun hasNext() = cursor <= endInclusive
        override fun next(): Date = cursor.also { cursor = it.plusDays(1) }
    }
}

/** Календарный месяц. */
data class YearMonth(val year: Int, val month: Int) : Comparable<YearMonth> {
    init {
        require(month in 1..12) { "Месяц — от 1 до 12: $month" }
    }

    val length: Int
        get() = when (month) {
            2 -> if ((year % 4 == 0 && year % 100 != 0) || year % 400 == 0) 29 else 28
            4, 6, 9, 11 -> 30
            else -> 31
        }

    fun atDay(day: Int): Date = Date.of(year, month, day)

    /** День месяца, а если такого нет (31 в апреле), — последний день. */
    fun atDayClamped(day: Int): Date = Date.of(year, month, day.coerceIn(1, length))

    val first: Date get() = atDay(1)
    val last: Date get() = atDay(length)

    fun plusMonths(n: Int): YearMonth {
        val index = year * 12 + (month - 1) + n
        return YearMonth(index.floorDiv(12), index.mod(12) + 1)
    }

    override fun compareTo(other: YearMonth): Int = compareValuesBy(this, other, { it.year }, { it.month })

    override fun toString(): String = "$year-${month.toString().padStart(2, '0')}"

    companion object {
        fun of(date: Date) = YearMonth(date.year, date.month)
    }
}

/**
 * Границы периодов внутри месяца — дни, с которых начинаются второй, третий и следующие периоды.
 * По умолчанию 10 и 25: три периода 1–9, 10–24, 25–конец месяца.
 * Границы стабильны: перенос выплаты на другой день меняет дату денег, но не период.
 */
data class PeriodPolicy(val startDays: List<Int> = listOf(10, 25)) {
    init {
        require(startDays.isNotEmpty()) { "Нужна хотя бы одна граница" }
        require(startDays.zipWithNext().all { (a, b) -> a < b }) { "Дни границ — строго по возрастанию: $startDays" }
        require(startDays.all { it in 2..28 }) { "День границы — от 2 до 28, чтобы период был в каждом месяце: $startDays" }
    }
}

/**
 * Период бюджета: с [start] по [end] включительно, всегда внутри одного месяца.
 * Сумма на жизнь одинакова для каждого месяца и делится между его периодами пропорционально дням:
 * доля периода — [days] / [monthDays] (решение Виталия от 5 ноября 2026).
 */
data class Period(val start: Date, val end: Date) : Comparable<Period> {
    init {
        require(start.yearMonth == end.yearMonth) { "Период внутри одного месяца: $start – $end" }
        require(start <= end) { "Начало периода не позже конца: $start – $end" }
    }

    val month: YearMonth get() = start.yearMonth
    val days: Int get() = end - start + 1
    val monthDays: Int get() = month.length

    /** Доля месяца в единицах [Weights.DENOMINATOR]: точная, без округления. */
    val weight: Long get() = days.toLong() * (Weights.DENOMINATOR / monthDays)

    operator fun contains(date: Date): Boolean = date >= start && date <= end
    override fun compareTo(other: Period): Int = start.compareTo(other.start)
    override fun toString(): String = "$start..$end"
}

/**
 * Доли месяца — дроби с знаменателями 28–31. Общий знаменатель 377 580 (НОК 28, 29, 30, 31)
 * делает их целыми числами: суммы долей и отношения к ним считаются точно, без Double.
 */
object Weights {
    const val DENOMINATOR: Long = 377_580L
}

object Periods {
    /** Периоды одного месяца по границам [policy]. */
    fun inMonth(month: YearMonth, policy: PeriodPolicy = PeriodPolicy()): List<Period> {
        val starts = listOf(1) + policy.startDays
        return starts.mapIndexed { i, first ->
            val last = if (i + 1 < starts.size) starts[i + 1] - 1 else month.length
            Period(month.atDay(first), month.atDay(last))
        }
    }

    /** Период, в который попадает [date]. */
    fun containing(date: Date, policy: PeriodPolicy = PeriodPolicy()): Period =
        inMonth(date.yearMonth, policy).first { date in it }

    /** Все периоды месяцев с [from] по [to] включительно, по порядку. */
    fun between(from: YearMonth, to: YearMonth, policy: PeriodPolicy = PeriodPolicy()): List<Period> {
        require(from <= to) { "Начало не позже конца: $from – $to" }
        val result = mutableListOf<Period>()
        var m = from
        while (m <= to) {
            result += inMonth(m, policy)
            m = m.plusMonths(1)
        }
        return result
    }
}
