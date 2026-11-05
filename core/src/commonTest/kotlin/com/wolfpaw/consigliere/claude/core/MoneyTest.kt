package com.wolfpaw.consigliere.claude.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class MoneyTest {
    @Test
    fun parsesWhatPeopleType() {
        assertEquals(123_450L, Money.parse("1 234,50").minor)
        assertEquals(123_450L, Money.parse("1234.5").minor)
        assertEquals(150_000L, Money.parse("1500").minor)
        assertEquals(-30_000L, Money.parse("-300").minor)
        assertEquals(1_500L, Money.parse("+15").minor)
        assertEquals(1L, Money.parse("0,01").minor)
        assertEquals(1_000_000L, Money.parse("10 000").minor)
    }

    @Test
    fun kopecksAreOptionalButLimited() {
        assertFailsWith<IllegalArgumentException> { Money.parse("1,005") }
        assertFailsWith<IllegalArgumentException> { Money.parse("") }
        assertFailsWith<IllegalArgumentException> { Money.parse("12a") }
        assertFailsWith<IllegalArgumentException> { Money.parse(",5") }
    }

    @Test
    fun printsExactly() {
        assertEquals("1234.50", Money(123_450).toPlainString())
        assertEquals("-0.01", Money(-1).toPlainString())
        assertEquals("0.00", Money.zero().toPlainString())
        val yen = Currency("JPY", 0)
        assertEquals("1500", Money(1_500, yen).toPlainString())
    }

    @Test
    fun arithmeticIsExact() {
        assertEquals(Money.rubles(1_000), Money.rubles(1_500) - Money.rubles(500))
        assertEquals(Money.parse("0,03"), Money.parse("0,01") + Money.parse("0,02"))
        assertTrue(Money.rubles(-1).isNegative)
    }

    @Test
    fun overflowIsAnErrorNotTruncation() {
        assertFailsWith<ArithmeticException> { Money(Long.MAX_VALUE) + Money(1) }
        assertFailsWith<ArithmeticException> { Money(Long.MIN_VALUE) - Money(1) }
        assertFailsWith<ArithmeticException> { -Money(Long.MIN_VALUE) }
        assertFailsWith<ArithmeticException> { Money.parse("99999999999999999999") }
    }

    @Test
    fun differentCurrenciesDoNotMix() {
        val usd = Currency("USD", 2)
        assertFailsWith<IllegalArgumentException> { Money(100) + Money(100, usd) }
    }
}
