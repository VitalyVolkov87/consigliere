package com.wolfpaw.consigliere.claude.core

import com.wolfpaw.consigliere.claude.core.income.OkladStep
import com.wolfpaw.consigliere.claude.core.income.PayKind
import com.wolfpaw.consigliere.claude.core.income.SalaryProfile
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Кредиты как в банке, зарплата в плане, цели, траты по плану, своя сумма на жизнь, рост, накопления. */
class LoanEngineTest {
    private fun rub(v: Long) = Money.rubles(v)
    private val card = Account("card", "Карта")
    private fun profile(vararg loans: Loan, extra: List<ExtraPrepay> = emptyList()) =
        Profile(listOf(card), loans = loans.toList(), extraPrepays = extra)

    @Test
    fun dailyInterestCountsActualDays() {
        val loan = Loan("l", "Кредит", rub(100_000), 1200, rub(10_000), 15, "card")
        val sim = Schedule(profile(loan)).run(Date.of(2027, 1, 16), Date.of(2027, 2, 15))
        val pay = sim.events.single { it.kind == EventKind.LOAN_PAYMENT }
        // 31 день × 100 000 × 12% / 365 = 1 019,18 ₽ процентов; платёж 10 000.
        assertEquals(rub(10_000), pay.amount)
        assertEquals(100_000_00L + 101_918L - 1_000_000L, sim.loanBalances.getValue("l"))
    }

    @Test
    fun prepayReducingPaymentKeepsTheTerm() {
        val loan = Loan("l", "Кредит", rub(300_000), 1800, rub(15_000), 10, "card", reduce = ReduceMode.PAYMENT, dailyInterest = false)
        val x = ExtraPrepay("x", "l", Date.of(2027, 3, 12), rub(100_000), ReduceMode.PAYMENT, "card")
        val sim = Schedule(profile(loan, extra = listOf(x))).run(Date.of(2027, 1, 1), Date.of(2027, 5, 31))
        val pays = sim.events.filter { it.kind == EventKind.LOAN_PAYMENT }.map { it.amount.minor }
        assertEquals(listOf(1_500_000L, 1_500_000L, 1_500_000L), pays.take(3))
        assertTrue(pays[3] < 1_100_000L, "платёж после досрочки меньше: ${pays[3]}")
        assertEquals("x", sim.events.single { it.kind == EventKind.PREPAY }.refId)
        // Срок прежний: после досрочки платёж — аннуитет на те же оставшиеся месяцы.
        val n = Schedule.nper(sim.loanBalances.getValue("l"), 1800, pays.last())
        val n0 = Schedule.nper(300_000_00L, 1800, 1_500_000L)
        assertTrue(abs(n + 5 - n0) <= 1, "срок $n + 5 ≈ $n0")
    }

    @Test
    fun differentiatedPaymentFallsOverTime() {
        val loan = Loan("l", "Ипотека", rub(1_200_000), 1200, rub(10_000), 5, "card", payType = PaymentType.DIFF, dailyInterest = false)
        val sim = Schedule(profile(loan)).run(Date.of(2027, 1, 1), Date.of(2027, 3, 31))
        val pays = sim.events.filter { it.kind == EventKind.LOAN_PAYMENT }.map { it.amount.minor }
        // Долг 10 000 в месяц плюс 1% процентов от остатка.
        assertEquals(listOf(2_200_000L, 2_190_000L, 2_180_000L), pays)
    }

    @Test
    fun futureLoanArrivesAndStartsPaying() {
        val loan = Loan("car", "Автокредит", rub(800_000), 1500, rub(20_000), 20, "card", issue = Date.of(2027, 4, 1), receiveTo = "card")
        val sim = Schedule(profile(loan)).run(Date.of(2027, 1, 1), Date.of(2027, 5, 31))
        assertEquals(listOf(Date.of(2027, 4, 1)), sim.events.filter { it.kind == EventKind.LOAN_RECEIVED }.map { it.date })
        assertEquals(listOf(Date.of(2027, 4, 20), Date.of(2027, 5, 20)), sim.events.filter { it.kind == EventKind.LOAN_PAYMENT }.map { it.date })
        assertEquals(0L, sim.debtAt(Date.of(2027, 3, 31)))
    }

    @Test
    fun creditHolidayCapitalizesInterest() {
        val loan = Loan("l", "Кредит", rub(100_000), 1200, rub(10_000), 10, "card", dailyInterest = false, skips = setOf(YearMonth(2027, 2)))
        val sim = Schedule(profile(loan)).run(Date.of(2027, 1, 11), Date.of(2027, 2, 28))
        assertTrue(sim.events.none { it.kind == EventKind.LOAN_PAYMENT })
        assertEquals(101_000_00L, sim.loanBalances.getValue("l"))
    }

    @Test
    fun rateChangeRecalculatesAnnuity() {
        val loan = Loan("l", "Кредит", rub(500_000), 2000, rub(25_000), 10, "card", dailyInterest = false,
            terms = listOf(LoanTerms(Date.of(2027, 3, 1), rateBp = 1000)))
        val pays = Schedule(profile(loan)).run(Date.of(2027, 1, 1), Date.of(2027, 4, 30)).events
            .filter { it.kind == EventKind.LOAN_PAYMENT }.map { it.amount.minor }
        assertEquals(2_500_000L, pays[0])
        assertTrue(pays[2] < 2_500_000L, "после снижения ставки платёж меньше: ${pays[2]}")
    }
}

class PlanFeaturesTest {
    private fun rub(v: Long) = Money.rubles(v)
    private val today = Date.of(2027, 3, 15)
    private val base = Profile(
        accounts = listOf(Account("card", "Карта"), Account("dep", "Вклад", inBudget = false, kind = AccountKind.DEPOSIT, rateBp = 1500)),
        recurring = listOf(
            Recurring("s1", "Зарплата", FlowKind.INCOME, rub(50_000), 10, "card"),
            Recurring("s2", "Зарплата", FlowKind.INCOME, rub(50_000), 25, "card"),
            Recurring("rent", "Аренда", FlowKind.BILL, rub(30_000), 1, "card"),
        ),
    )
    private fun situation(cash: Long = 40_000, planned: List<Fact> = emptyList(), goals: Map<String, Money> = emptyMap()) =
        Situation(today, mapOf("card" to rub(cash), "dep" to rub(100_000)), rub(30_000), rub(10_000), planned, goals)

    private fun level(p: Profile, s: Situation = situation()) = Planner(p).plan(s, YearMonth(2028, 12)).segments.first().monthlyLiving

    @Test
    fun salaryFromOkladEntersThePlan() {
        val job = SalaryProfile("job", "Работа", "card", listOf(OkladStep(YearMonth(2027, 1), rub(100_000))))
        val p = base.copy(recurring = base.recurring.filter { it.kind != FlowKind.INCOME }, salaries = listOf(job))
        val plan = Planner(p).plan(situation(), YearMonth(2027, 12))
        val incomes = plan.periods.flatMap { it.events }.filter { it.kind == EventKind.INCOME }
        assertTrue(incomes.any { it.salary == PayKind.ADVANCE } && incomes.any { it.salary == PayKind.SALARY })
        // С апреля по декабрь: 9 авансов и 9,5 остатков (за декабрь — до Нового года) по 87 000 на руки в месяц.
        val year = incomes.filter { it.date.year == 2027 && it.date >= Date.of(2027, 4, 1) }.sumOf { it.amount.minor }
        assertTrue(year in 78_000_000L..88_000_000L, "за 9 месяцев на руки: $year")
    }

    @Test
    fun plannedPurchaseIsSetAsideInAdvance() {
        val buy = Spending("tv", Moment(Date.of(2027, 8, 20), 720), rub(60_000), "card", "Телевизор", planned = true)
        val without = level(base)
        val with = level(base, situation(planned = listOf(buy)))
        assertTrue(with < without, "с покупкой на жизнь меньше: $with < $without")
        val plan = Planner(base).plan(situation(planned = listOf(buy)), YearMonth(2028, 12))
        assertEquals(rub(60_000), plan.periods.first { Date.of(2027, 8, 20) in it.period }.planned)
    }

    @Test
    fun manualLivingIsKeptAndTheRestRecomputed() {
        val p = Periods.containing(Date.of(2027, 4, 5), base.periodPolicy)
        val manual = base.copy(liveOverrides = mapOf(p.start to rub(5_000)))
        val plan = Planner(manual).plan(situation(), YearMonth(2028, 12))
        val row = plan.periods.first { it.period == p }
        assertEquals(rub(5_000), row.living)
        assertTrue(row.livingManual)
        assertTrue(plan.recommended.getValue(p.start) > rub(5_000))
        // Деньги сходятся: начало + поток − жизнь = конец.
        for (r in plan.periods) assertEquals(r.start + r.income - r.payments - r.prepay - r.planned - r.savings - r.living, r.end)
    }

    @Test
    fun livingGrowsEveryJanuary() {
        val grown = Planner(base.copy(live = LiveSettings(growthBp = 1000))).plan(situation(), YearMonth(2029, 12))
        fun month(ym: YearMonth) = grown.periods.filter { it.period.month == ym }.sumOf { it.living.minor }
        val ratio = month(YearMonth(2028, 6)).toDouble() / month(YearMonth(2027, 6))
        assertTrue(abs(ratio - 1.1) < 0.002, "рост 10%: $ratio")
    }

    @Test
    fun reserveIsEndMinusStart() {
        val plan = Planner(base).plan(situation(), YearMonth(2027, 12))
        for (r in plan.periods) assertEquals(r.end - r.start, r.reserve)
    }

    @Test
    fun goalSetsMoneyAsideOnTheSameCard() {
        val goal = Goal("trip", "Отпуск", target = rub(60_000), deadline = YearMonth(2027, 8), account = "card", day = 26)
        val p = base.copy(goals = listOf(goal))
        val plan = Planner(p).plan(situation(goals = mapOf("trip" to rub(10_000))), YearMonth(2028, 12))
        val contributions = plan.periods.flatMap { it.events }.filter { it.kind == EventKind.GOAL }
        // Осталось 50 000 за 6 месяцев (март–август) — по 8 334 ₽.
        assertEquals(6, contributions.size)
        assertEquals(rub(50_000), Money(contributions.sumOf { it.amount.minor }))
        // Деньги цели остаются на карте: отложенное не тратится на жизнь.
        assertTrue(contributions.all { it.moves().isEmpty() })
        assertTrue(level(p, situation(goals = mapOf("trip" to rub(10_000)))) < level(base))
    }

    @Test
    fun savingPercentOfIncome() {
        val p = base.copy(savings = SavingsPlan(mode = SaveMode.PCT_INCOME, pctBp = 1000, account = "dep"))
        val plan = Planner(p).plan(situation(), YearMonth(2027, 12))
        val may = plan.periods.flatMap { it.events }.filter { it.kind == EventKind.SAVING && it.date.yearMonth == YearMonth(2027, 5) }
        assertEquals(listOf(rub(10_000)), may.map { it.amount })
        assertEquals("dep", may.single().toAccount)
    }

    @Test
    fun plannedSpendingDoesNotEatLiving() {
        val ledger = Ledger(base, Moment(Date.of(2027, 3, 1)), mapOf("card" to rub(40_000)), listOf(
            Spending("a", Moment(Date.of(2027, 3, 12), 600), rub(2_000), "card"),
            Spending("b", Moment(Date.of(2027, 3, 13), 600), rub(50_000), "card", planned = true),
        )).stateAt(Moment(today, 1200))
        assertEquals(rub(2_000), ledger.consumptionIn(Periods.containing(today, base.periodPolicy)).recorded)
    }
}
