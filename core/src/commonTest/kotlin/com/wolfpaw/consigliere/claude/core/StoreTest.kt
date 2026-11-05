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
