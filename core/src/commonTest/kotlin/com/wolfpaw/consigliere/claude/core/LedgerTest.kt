package com.wolfpaw.consigliere.claude.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LedgerTest {
    private fun r(units: Long) = Money.rubles(units)
    private val profile = Profile(
        accounts = listOf(Account("card", "Карта"), Account("piggy", "Копилка"), Account("deposit", "Вклад", inBudget = false)),
    )
    private val jan2 = Date.of(2026, 1, 2)
    private val opening = Moment(Date.of(2026, 1, 1), 0)
    private val openingBalances = mapOf("card" to r(300), "piggy" to r(0), "deposit" to r(100))
    private val janPeriod = Periods.containing(jan2)

    private fun state(vararg facts: Fact, profile: Profile = this.profile, at: Moment = Moment(jan2, 23 * 60)) =
        Ledger(profile, opening, openingBalances, facts.toList()).stateAt(at)

    @Test
    fun ownTransferIsNotSpending() {
        val s = state(Snapshot("s", Moment(jan2, 18 * 60), mapOf("card" to r(275), "piggy" to r(25))))
        assertEquals(Money.zero(), s.consumptionIn(janPeriod).total)
        assertEquals(r(25), s.balances["piggy"])
    }

    @Test
    fun budgetDifferenceBecomesUncategorized() {
        val s = state(Snapshot("s", Moment(jan2, 18 * 60), mapOf("card" to r(295))))
        assertEquals(Consumption(Money.zero(), r(5)), s.consumptionIn(janPeriod))
    }

    @Test
    fun lateEntryAlreadyIncludedIsNotDebitedTwice() {
        val s = state(
            Snapshot("s", Moment(jan2, 18 * 60), mapOf("card" to r(295))),
            Spending("lunch", Moment(jan2, 21 * 60), r(2), "card", includedIn = "s"),
        )
        assertEquals(r(295), s.balances["card"])
        assertEquals(Consumption(r(2), r(3)), s.consumptionIn(janPeriod))
    }

    @Test
    fun purchaseAfterSnapshotIsNew() {
        val s = state(
            Snapshot("s", Moment(jan2, 18 * 60), mapOf("card" to r(295))),
            Spending("evening", Moment(jan2, 21 * 60), r(2), "card"),
        )
        assertEquals(r(293), s.balances["card"])
        assertEquals(Consumption(r(2), r(5)), s.consumptionIn(janPeriod))
    }

    @Test
    fun outsideBudgetDecreaseChangesSavingsNotLiving() {
        val s = state(Snapshot("s", Moment(jan2, 18 * 60), mapOf("deposit" to r(95))))
        assertEquals(Money.zero(), s.consumptionIn(janPeriod).total)
        assertEquals(r(-5), s.capitalChange)
    }

    @Test
    fun increaseFirstCancelsUncategorizedThenCountsAsIncome() {
        val first = Snapshot("a", Moment(jan2, 10 * 60), mapOf("card" to r(277)))
        val more = state(first, Snapshot("b", Moment(jan2, 20 * 60), mapOf("card" to r(307))))
        assertEquals(Money.zero(), more.consumptionIn(janPeriod).estimated)
        assertEquals(r(7), more.unexplainedIncrease)
        val less = state(first, Snapshot("b", Moment(jan2, 20 * 60), mapOf("card" to r(287))))
        assertEquals(r(13), less.consumptionIn(janPeriod).estimated)
        assertEquals(Money.zero(), less.unexplainedIncrease)
    }

    @Test
    fun differenceAfterPeriodChangeGoesWhereMostTimePassed() {
        val nov18 = Moment(Date.of(2026, 11, 18), 18 * 60)
        val nov25 = Moment(Date.of(2026, 11, 25), 9 * 60 + 30)
        val past = Periods.containing(Date.of(2026, 11, 18))
        assertEquals(past, Ledger.suggestPeriod(nov18, nov25, PeriodPolicy()))
        val l = Ledger(profile, Moment(Date.of(2026, 11, 18), 0), openingBalances, listOf(
            Snapshot("a", nov18, mapOf("card" to r(300))),
            Snapshot("b", nov25, mapOf("card" to r(297))),
        )).stateAt(nov25)
        val rec = l.reconciliations.last()
        assertTrue(rec.askPeriod)
        assertEquals(past, rec.attributedTo)
        assertEquals(r(3), l.consumptionIn(past).estimated)
        // человек выбрал текущий период
        val chosen = Periods.containing(nov25.date)
        val l2 = Ledger(profile, Moment(Date.of(2026, 11, 18), 0), openingBalances, listOf(
            Snapshot("a", nov18, mapOf("card" to r(300))),
            Snapshot("b", nov25, mapOf("card" to r(297)), attributeTo = chosen),
        )).stateAt(nov25)
        assertEquals(r(3), l2.consumptionIn(chosen).estimated)
    }

    @Test
    fun sameDayDifferenceDoesNotAsk() {
        val s = Ledger(profile, opening, openingBalances, listOf(Snapshot("s", Moment(Date.of(2026, 1, 5), 18 * 60), mapOf("card" to r(290)))))
            .stateAt(Moment(Date.of(2026, 1, 5), 20 * 60))
        assertFalse(s.reconciliations.single().askPeriod)
    }

    @Test
    fun missingSalaryIsRecognized() {
        val withSalary = profile.copy(recurring = listOf(Recurring("sal", "Зарплата", FlowKind.INCOME, r(72_000), 25, "card")))
        val day = Date.of(2026, 1, 25)
        val s = Ledger(withSalary, opening, openingBalances, listOf(Snapshot("s", Moment(day, 9 * 60), mapOf("card" to r(300)))))
            .stateAt(Moment(day, 10 * 60))
        val f = s.reconciliations.single().findings.single()
        assertEquals(FindingCode.SCHEDULED_NOT_OBSERVED, f.code)
        assertEquals(r(72_000), f.amount)
        assertEquals("Зарплата" to day, f.title to f.date)
    }

    @Test
    fun partialSnapshotWithMoreMoneyWarns() {
        val s = state(Snapshot("s", Moment(jan2, 18 * 60), mapOf("card" to r(325))))
        assertEquals(FindingCode.PARTIAL_BUDGET_SNAPSHOT, s.reconciliations.single().findings.single().code)
    }

    @Test
    fun refundReducesConsumption() {
        val s = state(Spending("back", Moment(jan2, 12 * 60), r(-5), "card"))
        assertEquals(r(-5), s.consumptionIn(janPeriod).recorded)
        assertEquals(r(305), s.balances["card"])
    }
}
