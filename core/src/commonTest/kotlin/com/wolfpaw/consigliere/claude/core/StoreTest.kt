package com.wolfpaw.consigliere.claude.core

import com.wolfpaw.consigliere.claude.core.store.Budget
import com.wolfpaw.consigliere.claude.core.store.Codec
import com.wolfpaw.consigliere.claude.core.store.Commands
import com.wolfpaw.consigliere.claude.core.store.Document
import com.wolfpaw.consigliere.claude.core.store.Edits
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

class EditsTest {
    private val w = SyntheticWorld
    private val budget = Budget(
        id = "main", name = "Личный", profile = w.profile, opening = Moment(w.today, 18 * 60),
        openingBalances = w.situation.balances,
    )
    private val doc = Document(listOf(budget), "main")

    private fun Budget.cardOn(date: Date) = Ledger(profile, opening, openingBalances, facts).stateAt(Moment(date, 23 * 60)).balances.getValue("card")

    @Test
    fun changedSalaryKeepsThePast() {
        val old = w.profile.recurring.first { it.id == "salary25" }
        val cmd = Edits.saveRecurring(budget, old, old.copy(amount = w.rub(80_000)), Date.of(2026, 12, 15), "salary25b")
        val edited = cmd.apply(doc).active!!
        assertEquals(2, edited.profile.recurring.count { it.name == "Зарплата" && it.day == 25 })
        // 25 ноября пришло 72 000 по старым условиям, 25 декабря — 80 000 по новым.
        assertEquals(budget.cardOn(Date.of(2026, 11, 30)), edited.cardOn(Date.of(2026, 11, 30)))
        assertEquals(budget.cardOn(Date.of(2026, 12, 26)) + w.rub(8_000), edited.cardOn(Date.of(2026, 12, 26)))
    }

    @Test
    fun renameIsInPlace() {
        val old = w.profile.recurring.first { it.id == "net" }
        val edited = Edits.saveRecurring(budget, old, old.copy(name = "Связь"), Date.of(2026, 12, 15), "x").apply(doc).active!!
        assertEquals(listOf("Связь"), edited.profile.recurring.filter { it.id == "net" }.map { it.name })
        assertEquals(w.profile.recurring.size, edited.profile.recurring.size)
    }

    @Test
    fun removedBillStopsFromToday() {
        val old = w.profile.recurring.first { it.id == "net" }
        val edited = Edits.removeRecurring(budget, old, Date.of(2026, 12, 15)).apply(doc).active!!
        // 22 ноября связь списалась, 22 декабря — уже нет.
        assertEquals(budget.cardOn(Date.of(2026, 11, 30)), edited.cardOn(Date.of(2026, 11, 30)))
        assertEquals(budget.cardOn(Date.of(2026, 12, 23)) + w.rub(1_200), edited.cardOn(Date.of(2026, 12, 23)))
    }

    @Test
    fun changedLoanTermsStartTomorrow() {
        val today = Date.of(2026, 12, 10)
        val current = Engine(budget).rolledTo(today).loans
        val now = current.first { it.id == "l235" }
        val stored = w.profile.loans.first { it.id == "l235" }
        val edited = Edits.saveLoan(budget, stored, current, now.copy(payment = w.rub(15_000)), today).apply(doc).active!!
        // 20 ноября — по прежним условиям, 20 декабря — уже 15 000.
        assertEquals(budget.cardOn(Date.of(2026, 12, 10)), edited.cardOn(Date.of(2026, 12, 10)))
        assertEquals(budget.cardOn(Date.of(2026, 12, 20)) - w.rub(3_600), edited.cardOn(Date.of(2026, 12, 20)))
        // Тот же кредит, тот же долг на сегодня; дальше — по новому платежу.
        val rolled = Engine(edited).rolledTo(today).loans.first { it.id == "l235" }
        assertEquals(now.balance, rolled.balance)
        assertEquals(listOf(Date.of(2026, 12, 11)), rolled.terms.map { it.from })
        val after = Engine(edited).rolledTo(Date.of(2026, 12, 21)).loans.first { it.id == "l235" }
        assertEquals(w.rub(15_000), after.payment)
        assertEquals(now.balance.minor + Schedule.interest(now.balance.minor, 2350) - 1_500_000, after.balance.minor)
        // Другие кредиты не изменились: их долги закреплены на сегодня.
        assertEquals(current.first { it.id == "l279" }.balance, Engine(edited).rolledTo(today).loans.first { it.id == "l279" }.balance)
    }

    @Test
    fun correctedDebtAppliesFromToday() {
        val today = Date.of(2026, 12, 10)
        val current = Engine(budget).rolledTo(today).loans
        val now = current.first { it.id == "auto" }
        val stored = w.profile.loans.first { it.id == "auto" }
        val edited = Edits.saveLoan(budget, stored, current, now.copy(balance = w.rub(20_000)), today).apply(doc).active!!
        assertEquals(w.rub(20_000), Engine(edited).rolledTo(today).loans.first { it.id == "auto" }.balance)
        // Деньги прошлого не изменились.
        assertEquals(budget.piggyOn(today), edited.piggyOn(today))
    }

    @Test
    fun reorderKeepsTodaysBalances() {
        val today = Date.of(2027, 1, 10)
        val current = Engine(budget).rolledTo(today).loans
        val edited = Edits.reorderLoans(budget, current, mapOf("l279" to 2, "l235" to 1), today).apply(doc).active!!
        val after = Engine(edited).rolledTo(today).loans
        assertEquals(current.map { it.balance }, after.map { it.balance })
        // 26 января досрочка идёт уже на 23,5%.
        val jan27 = Engine(edited).rolledTo(Date.of(2027, 1, 27)).loans
        assertTrue(jan27.first { it.id == "l235" }.balance < current.first { it.id == "l235" }.balance - w.rub(15_000))
    }

    @Test
    fun newLoanDoesNotRewriteThePast() {
        val today = Date.of(2026, 12, 10)
        val loan = Loan("new", "Рассрочка", w.rub(30_000), 0, w.rub(5_000), 1, "card")
        val edited = Edits.saveLoan(budget, null, emptyList(), loan, today).apply(doc).active!!
        assertEquals(budget.cardOn(today), edited.cardOn(today))
        assertEquals(budget.cardOn(Date.of(2027, 1, 1)) - w.rub(5_000), edited.cardOn(Date.of(2027, 1, 1)))
    }

    @Test
    fun newAccountBringsItsBalance() {
        val edited = Commands.UpsertAccount(Account("cash", "Наличные"), w.rub(3_000)).apply(doc).active!!
        val state = Ledger(edited.profile, edited.opening, edited.openingBalances, edited.facts).stateAt(Moment(Date.of(2026, 12, 1)))
        assertEquals(w.rub(3_000), state.balances["cash"])
    }

    private fun Budget.piggyOn(date: Date) = Ledger(profile, opening, openingBalances, facts).stateAt(Moment(date, 23 * 60)).balances.getValue("piggy")

    @Test
    fun changedPrepayKeepsThePast() {
        val today = Date.of(2026, 12, 10)
        val s = w.profile.strategy!!
        val edited = Edits.saveStrategy(budget, s.copy(monthly = w.rub(25_000)), today).apply(doc)
        val b = edited.active!!
        assertEquals(budget.piggyOn(Date.of(2026, 11, 30)), b.piggyOn(Date.of(2026, 11, 30)))
        assertEquals(budget.piggyOn(Date.of(2026, 12, 27)) - w.rub(5_000), b.piggyOn(Date.of(2026, 12, 27)))
        // Вторая правка в тот же день не теряет условия, действовавшие до сегодня.
        val twice = Edits.saveStrategy(b, s.copy(monthly = w.rub(30_000)), today).apply(edited).active!!
        assertEquals(listOf(StrategyPeriod(today, s)), twice.profile.strategyHistory)
        assertEquals(edited, Codec.decode(Codec.encode(edited)))
        // Выключенная досрочка тоже сохраняется в истории.
        val off = Edits.saveStrategy(budget, null, today).apply(doc)
        assertEquals(off, Codec.decode(Codec.encode(off)))
        assertEquals(budget.piggyOn(Date.of(2026, 12, 27)) + w.rub(20_000), off.active!!.piggyOn(Date.of(2026, 12, 27)))
    }

    @Test
    fun prepaySliderChangesOnlyItsMonth() {
        val nov = YearMonth(2026, 11)
        val edited = Commands.SetPrepayOverride(nov, w.rub(30_000)).apply(doc)
        val b = edited.active!!
        assertEquals(budget.piggyOn(Date.of(2026, 11, 27)) - w.rub(10_000), b.piggyOn(Date.of(2026, 11, 27)))
        // В декабре ползунок снова на расчётной сумме: разница та же, новых отличий нет.
        assertEquals(budget.piggyOn(Date.of(2026, 12, 27)) - w.rub(10_000), b.piggyOn(Date.of(2026, 12, 27)))
        assertEquals(edited, Codec.decode(Codec.encode(edited)))
        val back = Commands.SetPrepayOverride(nov, null).apply(edited)
        assertEquals(doc, back)
    }

    @Test
    fun loanVersionsSurviveStorage() {
        val loan = w.profile.loans.first().copy(issue = Date.of(2026, 12, 11), closedAt = Date.of(2027, 1, 5), kind = LoanKind.MORTGAGE,
            payType = PaymentType.DIFF, terms = listOf(LoanTerms(Date.of(2027, 1, 1), rateBp = 1990)), corrections = listOf(BalancePoint(Date.of(2026, 12, 20), w.rub(1))),
            skips = setOf(YearMonth(2027, 2)), receiveTo = "card", minPrepay = w.rub(10_000), basePayment = w.rub(5_000))
        val withLoan = Commands.UpsertLoan(loan).apply(doc)
        assertEquals(withLoan, Codec.decode(Codec.encode(withLoan)))
    }
}

class HistoryTest {
    private val w = SyntheticWorld
    private val opening = Moment(w.today, 18 * 60)
    private val budget = Budget(
        id = "main", name = "Личный", profile = w.profile, opening = opening, openingBalances = w.situation.balances,
        facts = listOf(
            Spending("s1", Moment(Date.of(2026, 11, 20), 12 * 60), w.rub(3_000), "card", "Продукты"),
            Receipt("r1", Moment(Date.of(2026, 12, 3), 10 * 60), w.rub(7_000), "card", "Подработка"),
            Transfer("t1", Moment(Date.of(2026, 12, 12), 9 * 60), w.rub(4_000), "card", "deposit"),
            Spending("s2", Moment(Date.of(2026, 12, 14), 19 * 60), w.rub(2_500), "card", "Кафе"),
            Snapshot("snap", Moment(Date.of(2026, 12, 27), 20 * 60), mapOf("card" to w.rub(9_000), "piggy" to w.rub(40_000))),
        ),
    )
    private val now = Moment(Date.of(2027, 1, 15), 12 * 60)
    private val o = Engine(budget).compute(now)

    @Test
    fun pastPeriodsChainFromOpeningToToday() {
        val h = o.history
        assertEquals(Periods.containing(w.today, w.profile.periodPolicy), h.first().period)
        assertEquals(o.current.start.minusDays(1), h.last().period.end)
        assertTrue(h.all { it.isPast })
        val ledger = Ledger(w.profile, opening, w.situation.balances, budget.facts)
        assertEquals(ledger.stateAt(opening).budgetCash(w.profile), h.first().start)
        assertEquals(ledger.stateAt(Moment(h.last().period.end, 24 * 60 - 1)).budgetCash(w.profile), h.last().end)
        h.zipWithNext().forEach { (a, b) -> assertEquals(a.end, b.start) }
    }

    @Test
    fun everyPastRowAddsUp() {
        for (r in o.history) {
            val flows = r.income - r.loanPayments - r.bills - r.prepay - r.planned - r.savings - r.living
            assertEquals(r.end, r.start + flows, "период ${r.period}")
        }
        // Перевод на вклад 12 декабря — в накоплениях своего периода; траты — в «на жизнь».
        val dec10 = o.history.first { Date.of(2026, 12, 12) in it.period }
        assertTrue(dec10.savings >= w.rub(4_000))
        assertTrue(dec10.living >= w.rub(2_500))
    }

    @Test
    fun tableShowsPastAndFutureInOneLine() {
        val view = PlanView(o.plan, o.profile, o.history)
        val months = view.months()
        assertEquals(YearMonth(2026, 11), months.first().from.yearMonth)
        assertTrue(months.first().isPast)
        val current = months.first { it.isCurrent }
        assertTrue(!current.isPast)
        // Текущий месяц начинается с прошедшего периода этого месяца.
        assertEquals(o.history.first { it.period.month == o.current.month }.start, current.start)
    }
}
