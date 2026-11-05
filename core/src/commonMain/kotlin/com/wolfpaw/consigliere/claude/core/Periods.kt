package com.wolfpaw.consigliere.claude.core

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.plus

/** Календарный месяц. */
data class YearMonth(val year: Int, val month: Int) : Comparable<YearMonth> {
    init {
        require(month in 1..12) { "Месяц — от 1 до 12: $month" }
    }

    /** Число дней в месяце. */
    val length: Int
        get() = LocalDate(year, month, 1).plus(1, DateTimeUnit.MONTH).minus(1, DateTimeUnit.DAY).dayOfMonth

    fun atDay(day: Int): LocalDate = LocalDate(year, month, day)

    fun plusMonths(n: Int): YearMonth {
        val index = year * 12 + (month - 1) + n
        return YearMonth(index.floorDiv(12), index.mod(12) + 1)
    }

    override fun compareTo(other: YearMonth): Int = compareValuesBy(this, other, { it.year }, { it.month })

    override fun toString(): String = "$year-${month.toString().padStart(2, '0')}"

    companion object {
        fun of(date: LocalDate) = YearMonth(date.year, date.monthNumber)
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
data class Period(val start: LocalDate, val end: LocalDate) {
    init {
        require(YearMonth.of(start) == YearMonth.of(end)) { "Период внутри одного месяца: $start – $end" }
        require(start <= end) { "Начало периода не позже конца: $start – $end" }
    }

    val month: YearMonth get() = YearMonth.of(start)

    val days: Int get() = end.toEpochDays() - start.toEpochDays() + 1

    /** Знаменатель доли месяца: дней в месяце. */
    val monthDays: Int get() = month.length

    operator fun contains(date: LocalDate): Boolean = date in start..end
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
    fun containing(date: LocalDate, policy: PeriodPolicy = PeriodPolicy()): Period =
        inMonth(YearMonth.of(date), policy).first { date in it }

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
