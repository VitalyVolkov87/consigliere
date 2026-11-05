package com.wolfpaw.consigliere.claude.core

import com.wolfpaw.consigliere.claude.core.store.Budget
import com.wolfpaw.consigliere.claude.core.store.Codec
import com.wolfpaw.consigliere.claude.core.store.Commands
import com.wolfpaw.consigliere.claude.core.store.Document
import com.wolfpaw.consigliere.claude.core.store.Json
import com.wolfpaw.consigliere.claude.core.store.JsonException
import com.wolfpaw.consigliere.claude.core.store.Repository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StoreTest {
    private val w = SyntheticWorld
    private val budget = Budget(
        id = "main", name = "Личный «бюджет»\n2026",
        profile = w.profile.copy(strategy = w.profile.strategy!!.copy(savingsAccount = "deposit")),
        opening = Moment(w.today, 18 * 60),
        openingBalances = w.situation.balances,
        facts = listOf(
            Spending("s1", Moment(w.today, 21 * 60), Money(125_050), "card", "Продукты", includedIn = "snap"),
            Snapshot("snap", Moment(w.today, 18 * 60), mapOf("card" to Money.rubles(13_400)), Periods.containing(w.today)),
            Transfer("t1", Moment(w.today, 19 * 60), Money.rubles(7_400), "piggy", "card"),
            Receipt("r1", Moment(w.today, 20 * 60), Money.rubles(500), "card", "Возврат долга"),
        ),
        locked = mapOf(Date.of(2026, 11, 10) to Money.rubles(22_500)),
    )

    @Test
    fun documentSurvivesRoundTrip() {
        val doc = Document(listOf(budget), "main")
        val text = Codec.encode(doc)
        assertEquals(doc, Codec.decode(text))
        assertEquals(text, Codec.encode(Codec.decode(text)))
    }

    @Test
    fun rejectsForeignAndNewerFiles() {
        assertFailsWith<JsonException> { Codec.decode("""{"format":"other","version":1,"active":"","budgets":[]}""") }
        assertFailsWith<JsonException> { Codec.decode("""{"format":"consigliere-c","version":99,"active":"","budgets":[]}""") }
        assertFailsWith<JsonException> { Json.parse("""{"a":1,"a":2}""") }
        assertFailsWith<JsonException> { Json.parse("""{"a":1.5}""") }
    }

    @Test
    fun jsonEscapes() {
        val text = Json.write(com.wolfpaw.consigliere.claude.core.store.obj("k" to "кавычка \" слэш \\ таб\t\u0001"))
        assertEquals(text, Json.write(Json.parse(text)))
    }

    @Test
    fun commandsChangeOnlyTheirEntityAndUndo() {
        var saved = ""
        val repo = Repository(Document(listOf(budget), "main")) { saved = it }
        repo.execute(Commands.RemoveLoan("auto"))
        assertEquals(3, repo.document.active!!.profile.loans.size)
        assertEquals(repo.document, Codec.decode(saved))
        repo.execute(Commands.AddFact(Spending("s2", Moment(w.today, 22 * 60), Money.rubles(300), "card"), "Трата 300 ₽"))
        assertEquals("Трата 300 ₽", repo.lastLabel)
        repo.undo()
        repo.undo()
        assertEquals(4, repo.document.active!!.profile.loans.size)
        assertEquals(4, repo.document.active!!.facts.size)
        assertNull(repo.undo())
        assertEquals(repo.document, Codec.decode(saved))
    }
}

class EngineTest {
    private val w = SyntheticWorld
    private val budget = Budget(
        id = "main", name = "Личный", profile = w.profile, opening = Moment(w.today, 18 * 60),
        openingBalances = w.situation.balances, locked = mapOf(Date.of(2026, 11, 10) to Money.rubles(22_500)),
        openingSpent = Money.rubles(14_300),
    )

    @Test
    fun overviewOnOpeningDayMatchesThePlan() {
        val o = Engine(budget).compute(Moment(w.today, 20 * 60))
        assertEquals(Money.rubles(8_200), o.remaining)
        assertEquals(4_500_050L, o.plan.segments.first().monthlyLiving.minor)
        assertEquals(null, o.toLock)
        assertEquals(2, o.liquidity.advice.size)
    }

    @Test
    fun loansRollForwardWithTime() {
        val later = Engine(budget).rolledTo(Date.of(2026, 12, 31))
        assertEquals(Money.zero(), later.loans.first { it.id == "auto" }.balance)
    }

    @Test
    fun newPeriodGetsAllocationFromPlanAndAsksToLock() {
        // Остаток периода потрачен, как в макетах: план на 24 ноября 23:59 даёт 9 000,10 ₽ на 25–30 ноября.
        val spent = budget.copy(facts = listOf(Spending("rest", Moment(Date.of(2026, 11, 24), 12 * 60), Money.rubles(8_200), "card")))
        val o = Engine(spent).compute(Moment(Date.of(2026, 11, 26), 12 * 60))
        assertEquals(Date.of(2026, 11, 25), o.toLock?.first)
        assertEquals(900_010L, o.allocated.minor)
        // Не потратили — остаток уходит в будущие периоды, и сумма больше.
        val saved = Engine(budget).compute(Moment(Date.of(2026, 11, 26), 12 * 60))
        assertTrue(saved.allocated.minor > 900_010L)
    }
}
