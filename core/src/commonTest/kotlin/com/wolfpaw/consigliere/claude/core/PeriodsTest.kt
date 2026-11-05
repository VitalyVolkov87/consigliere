package com.wolfpaw.consigliere.claude.core

import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class PeriodsTest {
    @Test
    fun threePeriodsByPaydays() {
        val nov = Periods.inMonth(YearMonth(2026, 11))
        assertEquals(
            listOf(
                Period(LocalDate(2026, 11, 1), LocalDate(2026, 11, 9)),
                Period(LocalDate(2026, 11, 10), LocalDate(2026, 11, 24)),
                Period(LocalDate(2026, 11, 25), LocalDate(2026, 11, 30)),
            ),
            nov,
        )
        assertEquals(listOf(9, 15, 6), nov.map { it.days })
    }

    @Test
    fun monthlyAmountIsTheSameInEveryMonth() {
        // Доли периодов в каждом месяце в сумме дают целый месяц, независимо от его длины.
        for (m in listOf(YearMonth(2027, 2), YearMonth(2028, 2), YearMonth(2026, 12), YearMonth(2027, 4))) {
            val periods = Periods.inMonth(m)
            assertEquals(m.length, periods.sumOf { it.days })
            periods.forEach { assertEquals(m.length, it.monthDays) }
        }
        assertEquals(listOf(9, 15, 4), Periods.inMonth(YearMonth(2027, 2)).map { it.days })
        assertEquals(listOf(9, 15, 5), Periods.inMonth(YearMonth(2028, 2)).map { it.days })
    }

    @Test
    fun findsCurrentPeriod() {
        assertEquals(LocalDate(2026, 11, 1), Periods.containing(LocalDate(2026, 11, 5)).start)
        assertEquals(LocalDate(2026, 11, 10), Periods.containing(LocalDate(2026, 11, 10)).start)
        assertEquals(LocalDate(2026, 12, 31), Periods.containing(LocalDate(2026, 12, 31)).end)
    }

    @Test
    fun customBoundaries() {
        val two = Periods.inMonth(YearMonth(2026, 11), PeriodPolicy(listOf(15)))
        assertEquals(listOf(14, 16), two.map { it.days })
        assertFailsWith<IllegalArgumentException> { PeriodPolicy(listOf(29)) }
        assertFailsWith<IllegalArgumentException> { PeriodPolicy(listOf(25, 10)) }
        assertFailsWith<IllegalArgumentException> { PeriodPolicy(emptyList()) }
    }

    @Test
    fun periodsAcrossYearEnd() {
        val all = Periods.between(YearMonth(2026, 11), YearMonth(2027, 1))
        assertEquals(9, all.size)
        assertEquals(LocalDate(2027, 1, 25), all.last().start)
        assertEquals(YearMonth(2027, 1), YearMonth(2026, 12).plusMonths(1))
        assertEquals(YearMonth(2025, 12), YearMonth(2026, 1).plusMonths(-1))
    }
}
