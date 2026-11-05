package com.wolfpaw.consigliere.claude.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class PeriodsTest {
    @Test
    fun threePeriodsByPaydays() {
        val nov = Periods.inMonth(YearMonth(2026, 11))
        assertEquals(
            listOf(
                Period(Date.of(2026, 11, 1), Date.of(2026, 11, 9)),
                Period(Date.of(2026, 11, 10), Date.of(2026, 11, 24)),
                Period(Date.of(2026, 11, 25), Date.of(2026, 11, 30)),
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
        assertEquals(Date.of(2026, 11, 1), Periods.containing(Date.of(2026, 11, 5)).start)
        assertEquals(Date.of(2026, 11, 10), Periods.containing(Date.of(2026, 11, 10)).start)
        assertEquals(Date.of(2026, 12, 31), Periods.containing(Date.of(2026, 12, 31)).end)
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
        assertEquals(Date.of(2027, 1, 25), all.last().start)
        assertEquals(YearMonth(2027, 1), YearMonth(2026, 12).plusMonths(1))
        assertEquals(YearMonth(2025, 12), YearMonth(2026, 1).plusMonths(-1))
    }
}

class DateTest {
    @Test
    fun roundTripsThroughEpochDays() {
        assertEquals(0, Date.of(1970, 1, 1).epochDay)
        assertEquals(Date.of(2000, 2, 29), Date.ofEpochDay(Date.of(2000, 2, 29).epochDay))
        var d = Date.of(1999, 12, 25)
        repeat(20_000) {
            val back = Date.of(d.year, d.month, d.day)
            assertEquals(d, back)
            d = d.plusDays(1)
        }
        assertEquals(Date.of(2026, 11, 18), Date.parse("2026-11-18"))
        assertEquals("2028-02-29", Date.of(2028, 2, 29).toString())
    }

    @Test
    fun knowsWeekdaysAndLeapYears() {
        assertEquals(3, Date.of(2026, 11, 18).dayOfWeek) // среда
        assertEquals(7, Date.of(2026, 11, 22).dayOfWeek) // воскресенье
        assertEquals(29, YearMonth(2028, 2).length)
        assertEquals(28, YearMonth(2100, 2).length)
        assertEquals(29, YearMonth(2000, 2).length)
        assertFailsWith<IllegalArgumentException> { Date.of(2027, 2, 29) }
        assertEquals(Date.of(2027, 2, 28), YearMonth(2027, 2).atDayClamped(31))
    }

    @Test
    fun weightsAreExactFractionsOfMonth() {
        for (m in listOf(YearMonth(2027, 2), YearMonth(2028, 2), YearMonth(2026, 11), YearMonth(2026, 12))) {
            assertEquals(Weights.DENOMINATOR, Periods.inMonth(m).sumOf { it.weight })
        }
    }
}
