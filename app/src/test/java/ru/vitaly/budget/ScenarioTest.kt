package ru.vitaly.budget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.vitaly.budget.data.*
import ru.vitaly.budget.engine.Capital
import ru.vitaly.budget.engine.Engine
import ru.vitaly.budget.engine.ItemKind
import ru.vitaly.budget.engine.Salary
import ru.vitaly.budget.engine.WorkCal
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.abs
import kotlin.math.pow

/** Сценарии на синтетических данных: кредиты, досрочка, зарплата, налоги, вклады, траты, разбор уведомлений. */
class ScenarioTest {
    private val jan = YearMonth.of(2027, 1)
    private fun near(exp: Double, act: Double, tol: Double, msg: String = "") =
        assertTrue("$msg ожидалось ≈$exp, получено $act", abs(exp - act) <= tol)

    private fun loan(id: String = "l", bal: Long = 100_000, rate: Double = 12.0, pay: Long = 8885, day: Int = 15, daily: Boolean = false, f: (Loan) -> Loan = { it }) =
        f(Loan(id, id, LoanKind.CREDIT, bal, rate, pay, day, "c", dailyInterest = daily))

    private fun sim(loans: List<Loan>, strategies: List<Strategy> = emptyList(), start: YearMonth = jan, prepay: (Int, Strategy, Long) -> Long = { _, _, c -> c }) =
        Engine.simulate(loans, strategies, start, Engine.LOAN_MONTHS, 0, prepay = prepay)

    private fun state(today: String = "2027-03-15", f: (AppState) -> AppState = { it }) = f(AppState(
        startMonth = "2027-01", fakeToday = today, onboarded = true, horizonMonths = 36,
        accounts = listOf(Account("c", "Карта"), Account("c2", "Вторая карта")),
        snapshots = listOf(Snapshot("2027-01-01", mapOf("c" to 100_000, "c2" to 0))),
        holidays = Defaults.HOLIDAYS, workSaturdays = Defaults.WORK_SATURDAYS,
    ))

    /* ---------------- кредиты ---------------- */

    @Test fun annuityClosesOnSchedule() {
        val pay = Engine.annuity(100_000.0, 12.0, 12)
        near(8884.88, pay, 0.01, "аннуитет")
        val t = sim(listOf(loan(pay = 8885))).tracks[0]
        assertEquals(11, t.closeMonth)
        near(12 * 8884.88 - 100_000, t.months.sumOf { it.interest }, 15.0, "переплата")
        assertTrue(t.months.all { it.b2 >= 0 })
    }

    @Test fun zeroRateLoan() {
        val t = sim(listOf(loan(rate = 0.0, pay = 10_000))).tracks[0]
        assertEquals(9, t.closeMonth)
        assertEquals(0.0, t.months.sumOf { it.interest }, 0.001)
    }

    @Test fun dailyInterestCountsDays() {
        // ставка 36,5% — ровно 0,1% в день
        val t = sim(listOf(loan(bal = 100_000, rate = 36.5, pay = 5_000, daily = true)), start = YearMonth.of(2027, 2)).tracks[0]
        near(3100.0, t.months[0].interest, 0.01, "15.01→15.02 = 31 день")
        near(t.months[1].bo * 0.001 * 28, t.months[1].interest, 0.01, "15.02→15.03 = 28 дней")
        // високосный год: делим на 366
        val t2 = sim(listOf(loan(bal = 100_000, rate = 36.6, pay = 5_000, daily = true)), start = YearMonth.of(2028, 3)).tracks[0]
        near(100_000 * 0.366 * 29 / 366, t2.months[0].interest, 0.01, "февраль 2028 — 29 дней")
    }

    @Test fun differentiatedPayments() {
        val t = sim(listOf(loan(bal = 120_000, rate = 12.0, pay = 10_000) { it.copy(payType = PayType.DIFF) })).tracks[0]
        assertEquals(11, t.closeMonth)
        near(11_200.0, t.months[0].pmt, 0.01, "первый платёж")
        near(10_100.0, t.months[11].pmt, 0.01, "последний платёж")
        near(7_800.0, t.months.sumOf { it.interest }, 0.01, "переплата")
        assertTrue("платежи убывают", t.months.take(12).zipWithNext().all { (a, b) -> b.pmt < a.pmt })
    }

    @Test fun underpaidLoanIsCappedAndFlagged() {
        val out = sim(listOf(loan(bal = 1_000_000, rate = 24.0, pay = 10_000)))
        assertTrue(out.underpaid.contains("l"))
        val c = out.tracks[0].closeMonth
        assertNotNull(c)
        assertTrue("закрыт за ~10 лет, а не за 400 мес.: $c", c!! in 115..125)
        assertTrue("нет миллиардов", out.totalInterest < 2_000_000)
    }

    @Test fun rateChangeRecalculatesPayment() {
        val p24 = Engine.annuity(100_000.0, 12.0, 24).toLong() + 1
        val l = loan(pay = p24) { it.copy(changes = listOf(RateChange("2028-01", 24.0))) }
        val t = sim(listOf(l)).tracks[0]
        val bal12 = t.months[11].b2
        near(Engine.annuity(bal12, 24.0, 12), t.months[12].pmt, 1.0, "новый платёж на оставшийся срок")
        assertTrue("срок прежний: ${t.closeMonth}", t.closeMonth in 22..24)
        // с явным платежом
        val t2 = sim(listOf(loan(pay = p24) { it.copy(changes = listOf(RateChange("2028-01", 24.0, 3_000))) })).tracks[0]
        near(3_000.0, t2.months[12].pmt, 0.01)
        assertTrue((t2.closeMonth ?: 999) > 24)
    }

    @Test fun skippedPaymentExtendsTerm() {
        val base = sim(listOf(loan())).tracks[0]
        val t = sim(listOf(loan { it.copy(skips = listOf("2027-03")) })).tracks[0]
        assertEquals(0.0, t.months[2].pmt, 0.001)
        assertTrue("долг вырос на проценты", t.months[2].b2 > t.months[2].bo)
        // платёж прежний, а проценты за пропущенный месяц добавились — срок длиннее на 1–2 месяца
        assertTrue("${base.closeMonth} → ${t.closeMonth}", t.closeMonth!! in base.closeMonth!! + 1..base.closeMonth!! + 2)
    }

    @Test fun futureLoanAppearsOnDate() {
        val l = loan(bal = 300_000, rate = 24.0, pay = 8_631) { it.copy(startDate = "2027-04-10") }
        val t = sim(listOf(l)).tracks[0]
        for (m in 0..2) { assertEquals(0.0, t.months[m].b2, 0.001); assertEquals(0.0, t.months[m].pmt, 0.001) }
        near(300_000.0, t.months[3].b2, 0.01, "получен в апреле, платежа нет")
        near(8_631.0, t.months[4].pmt, 0.01, "первый платёж в мае")
        assertTrue(t.months[4].b2 < 300_000)
    }

    @Test fun strategyOrderAndSnowball() {
        val a = loan("a", 50_000, 20.0, 2_500) { it.copy(strategyId = "s", priority = 1) }
        val b = loan("b", 50_000, 10.0, 2_500) { it.copy(strategyId = "s", priority = 2) }
        val st = Strategy("s", "s", monthly = 10_000, snowball = true)
        val with = sim(listOf(a, b), listOf(st))
        val without = sim(listOf(a, b), listOf(st)) { _, _, _ -> 0L }
        val ca = with.tracks[0].closeMonth!!; val cb = with.tracks[1].closeMonth!!
        assertTrue("первым закрывается кредит с приоритетом 1", ca < cb)
        // до закрытия A досрочка в B не идёт
        assertTrue((0 until ca).all { with.tracks[1].months[it].prepay == 0.0 })
        assertTrue(cb < without.tracks[1].closeMonth!!)
        assertTrue(with.totalInterest < without.totalInterest)
        // снежный ком: после закрытия A её платёж добавляется к досрочке B
        val m = ca + 2
        assertTrue("лимит после закрытия вырос: ${with.caps[m]["s"]}", (with.caps[m]["s"] ?: 0) >= 10_000 + 2_500 - 1)
    }

    @Test fun minimumPrepayAccumulates() {
        val l = loan(bal = 500_000, rate = 12.0, pay = 11_200) { it.copy(strategyId = "s", priority = 1, minPrepay = 20_000) }
        val st = Strategy("s", "s", monthly = 5_000, snowball = false)
        val t = sim(listOf(l), listOf(st)).tracks[0]
        val pre = t.months.take(12).map { it.prepay }
        assertTrue("каждая досрочка ≥ минимума: $pre", pre.filter { it > 0 }.all { it >= 20_000 - 0.01 })
        near(60_000.0, pre.sum(), 0.01, "за год 3 взноса по 20 000")
        assertEquals(0.0, pre[0], 0.001)
        near(20_000.0, pre[3], 0.01)
    }

    @Test fun reducePaymentVsTerm() {
        fun run(mode: ReduceMode) = sim(listOf(loan(bal = 200_000, rate = 15.0, pay = 9_700) { it.copy(strategyId = "s", priority = 1, reduce = mode) }),
            listOf(Strategy("s", "s", monthly = 0))) { m, _, _ -> if (m == 2) 50_000L else 0L }.tracks[0]
        val p = run(ReduceMode.PAYMENT); val t = run(ReduceMode.TERM)
        assertTrue("платёж уменьшился", p.months[3].pmt < 9_700 - 100)
        near(9_700.0, t.months[3].pmt, 0.01, "при сокращении срока платёж прежний")
        assertTrue("срок короче: ${t.closeMonth} < ${p.closeMonth}", t.closeMonth!! < p.closeMonth!!)
        assertTrue("сокращать срок выгоднее", t.months.sumOf { it.interest } < p.months.sumOf { it.interest })
    }

    @Test fun earlyStopKeepsHorizon() {
        val out = Engine.simulate(listOf(loan()), emptyList(), jan, Engine.LOAN_MONTHS, 36) { _, _, _ -> 0L }
        assertTrue(out.tracks[0].months.size >= 36)
        assertTrue("дальше закрытия не считаем", out.tracks[0].months.size < 100)
    }

    /* ---------------- весь план ---------------- */

    private fun portfolio() = state { s ->
        s.copy(
            loans = listOf(
                loan("m", 2_000_000, 9.0, 20_000, 5) { it.copy(kind = LoanKind.MORTGAGE) },
                loan("a", 300_000, 25.0, 12_000, 10, daily = true) { it.copy(strategyId = "s", priority = 1) },
                loan("b", 150_000, 18.0, 7_000, 20) { it.copy(strategyId = "s", priority = 2, payType = PayType.DIFF, payment = 5_000) },
                loan("f", 200_000, 22.0, 7_500, 25) { it.copy(startDate = "2027-06-25", strategyId = "s", priority = 3) },
            ),
            strategies = listOf(Strategy("s", "Снежный ком", monthly = 15_000)),
            otherIncomes = listOf(OtherIncome("i", "Зарплата", amount = 120_000, day = 10, accountId = "c")),
            bills = listOf(Bill("k", "Квартплата", amount = 8_000, day = 20, accountId = "c")),
        )
    }

    @Test fun wholePlanIsConsistent() {
        val s = portfolio()
        val r = Engine.compute(s)
        assertTrue("с досрочкой переплата меньше", r.overpay <= r.overpayNoPrepay)
        r.sim.tracks.forEach { t -> t.months.forEach { m -> assertFalse(m.b2.isNaN()); assertTrue("${t.loan.id} ${m.b2}", m.b2 >= 0) } }
        r.periods.forEach { p -> assertTrue("live ≥ 0", p.live >= 0) }
        assertTrue(r.sim.underpaid.isEmpty())
        // будущий кредит: деньги пришли доходом в день получения
        assertTrue(r.periods.flatMap { it.items }.any { it.kind == ItemKind.INCOME && it.date == LocalDate.of(2027, 6, 25) && it.amount == 200_000L })
        // месяц: доход − расходы − на жизнь = изменение остатка (резерв)
        r.months.drop(3).take(12).forEach { m ->
            val reserve = m.endMoney - m.startMoney
            val calc = m.income - m.loanPay - m.bills - m.plans - m.prepay - m.save - m.fund - m.live
            assertTrue("${m.ym}: резерв $reserve, по статьям $calc", abs(reserve - calc) <= 3)
        }
    }

    @Test fun periodBoundsFromSettings() {
        val r = Engine.compute(state { it.copy(periodDays = listOf(5, 20)) })
        assertEquals(4, r.periods[0].end.dayOfMonth)
        assertEquals(5, r.periods[1].start.dayOfMonth)
        assertEquals(19, r.periods[1].end.dayOfMonth)
        assertEquals(20, r.periods[2].start.dayOfMonth)
    }

    /* ---------------- траты и остатки ---------------- */

    @Test fun purchaseVsBalanceSnapshot() {
        val snap = Snapshot("2027-03-10", mapOf("c" to 50_000, "c2" to 0))
        fun acc(vararg p: Purchase) = Engine.compute(state { it.copy(snapshots = it.snapshots + snap, purchases = p.toList()) }).accountNow["c"]
        assertEquals(50_000L, acc())
        // до ввода остатков — уже в них, не списывается повторно
        assertEquals(50_000L, acc(Purchase("p1", "2027-03-08", "", "", 1_000, "c")))
        // в день ввода остатков — уже в них
        assertEquals(50_000L, acc(Purchase("p2", "2027-03-10", "", "", 1_000, "c")))
        // после ввода остатков — списывается
        assertEquals(48_500L, acc(Purchase("p4", "2027-03-12", "", "", 1_500, "c")))
    }

    @Test fun purchaseReducesLeftOnce() {
        val s = state { it.copy(otherIncomes = listOf(OtherIncome("i", "Доход", amount = 60_000, day = 10, accountId = "c"))) }
        val a = Engine.compute(s).now.left
        val b = Engine.compute(s.copy(purchases = listOf(Purchase("p", "2027-03-14", "", "", 2_000, "c")))).now.left
        assertEquals(2_000L, a - b)
    }

    @Test fun transferBetweenBudgetAccounts() {
        val r0 = Engine.compute(state())
        val r = Engine.compute(state { it.copy(transfers = listOf(Transfer("t", "2027-02-01", "c", "c2", 5_000))) })
        assertEquals((r0.accountNow["c"] ?: 0) - 5_000, r.accountNow["c"])
        assertEquals((r0.accountNow["c2"] ?: 0) + 5_000, r.accountNow["c2"])
        assertEquals(r0.now.left, r.now.left)
    }

    @Test fun creditCardPurchaseRaisesDebt() {
        val card = Loan("cc", "Кредитка", LoanKind.CARD, 0, 30.0, 0, 25, "c", limit = 100_000)
        val s = state { it.copy(loans = listOf(card)) }
        val r = Engine.compute(s.copy(purchases = listOf(Purchase("p", "2027-03-01", "", "", 7_000, "cc"))))
        assertEquals(7_000L, r.cardNow["cc"])
        assertEquals(0L, Engine.compute(s).cardNow["cc"])
    }

    /* ---------------- доходы ---------------- */

    @Test fun floatingIncomeUsesChosenAmount() {
        fun inc(use: Int) = Engine.compute(state { it.copy(otherIncomes = listOf(OtherIncome("i", "Подработка", amount = 25_000, day = 5, minAmount = 10_000, maxAmount = 30_000, use = use, accountId = "c"))) }).months[3].income
        assertEquals(10_000L, inc(0)); assertEquals(20_000L, inc(1)); assertEquals(30_000L, inc(2)); assertEquals(25_000L, inc(3))
        // постоянная сумма
        assertEquals(25_000L, Engine.compute(state { it.copy(otherIncomes = listOf(OtherIncome("i", "Аренда", amount = 25_000, day = 5, accountId = "c"))) }).months[3].income)
    }

    @Test fun sameDayPurchaseAfterBalanceEntryCounts() {
        // остатки введены сегодня в 12:00; трата сегодня в 15:00 — в них ещё не вошла
        val noon = java.time.LocalDate.of(2027, 3, 10).atTime(12, 0).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        val snap = Snapshot("2027-03-10", mapOf("c" to 50_000, "c2" to 0), created = noon)
        fun acc(p: Purchase) = Engine.compute(state("2027-03-10") { it.copy(snapshots = it.snapshots + snap, purchases = listOf(p)) }).accountNow["c"]
        assertEquals(49_000L, acc(Purchase("p", "2027-03-10", "", "", 1_000, "c", created = noon + 3 * 3_600_000)))
        assertEquals(50_000L, acc(Purchase("p", "2027-03-10", "", "", 1_000, "c", created = noon - 3_600_000)))
    }

    @Test fun firstEntryMidPeriodGivesRemainingDaysOnly() {
        // первый ввод остатков 05.03 (вечером, в тот же день): период 1–9 марта — на жизнь только за 6–9 марта
        val r = Engine.compute(state("2027-03-05") { it.copy(startMonth = "2027-03",
            snapshots = listOf(Snapshot("2027-03-05", mapOf("c" to 100_000, "c2" to 0), created = 0)),
            otherIncomes = listOf(OtherIncome("i", "Доход", amount = 90_000, day = 10, accountId = "c")), live = it.live.copy(fixedMonthly = 31_000)) })
        assertEquals(4_000L, r.periods[0].live)     // 4 дня × 1 000
        assertEquals(15_000L, r.periods[1].live)    // 10–24 марта
    }

    @Test fun reconciliationShowsExpectedVsEntered() {
        val r = Engine.compute(state("2027-03-12") { it.copy(
            snapshots = it.snapshots + Snapshot("2027-03-12", mapOf("c" to 90_000, "c2" to 0)),
            purchases = listOf(Purchase("p", "2027-03-11", "", "", 3_000, "c"))) })
        val rc = r.now.period.recon!!
        // по расчёту = деньги на начало периода − записанная трата
        assertEquals(r.now.period.startMoney - 3_000, rc.expected)
        assertEquals(90_000L, rc.actual)
        assertEquals(rc.expected - 90_000, rc.unrecorded)
    }

    @Test fun billsGrowWithInflation() {
        val r = Engine.compute(state("2027-01-15") { it.copy(bills = listOf(Bill("b", "Квартплата", amount = 10_000, day = 20)), capital = it.capital.copy(inflationPct = 10.0)) })
        fun bill(ym: String) = r.months.first { it.ym == YearMonth.parse(ym) }.bills
        assertEquals(10_000L, bill("2027-12"))
        assertEquals(11_000L, bill("2028-01"))
        assertEquals(12_100L, bill("2029-01"))
    }

    @Test fun taxBrackets() {
        near(28_000.0, Salary.taxOn(2_300_000.0, 200_000.0, TaxSettings.RF_MAIN), 0.01, "13% → 15% на 2,4 млн")
        near(28_000.0, Salary.taxOn(4_900_000.0, 200_000.0, TaxSettings.RF_NORTH), 0.01, "северные: 13% → 15% на 5 млн")
        near(13_000.0, Salary.taxOn(0.0, 100_000.0, TaxSettings.RF_MAIN), 0.01)
        near(0.0, Salary.taxOn(0.0, 0.0, TaxSettings.RF_MAIN), 0.0)
    }

    private val cal = WorkCal(Defaults.HOLIDAYS, Defaults.WORK_SATURDAYS)
    private fun prof(f: (SalaryProfile) -> SalaryProfile = { it }) = f(SalaryProfile("p", "Работа", listOf(OkladStep("2025-01", 100_000)), rkPct = 50.0, snPct = 50.0))

    @Test fun vacationAverageByMonths() {
        val d = LocalDate.of(2027, 7, 1)
        near(200_000.0 / 29.3, Salary.avgDailyVacation(prof(), emptyList(), cal, d), 0.01, "постоянная зарплата")
        val raised = prof { it.copy(oklad = it.oklad + OkladStep("2027-01", 150_000)) }
        val a12 = Salary.avgDailyVacation(raised.copy(avgMonths = 12), emptyList(), cal, d)
        val a6 = Salary.avgDailyVacation(raised.copy(avgMonths = 6), emptyList(), cal, d)
        near((6 * 200_000.0 + 6 * 300_000.0) / (12 * 29.3), a12, 0.01, "12 мес.")
        near(300_000.0 / 29.3, a6, 0.01, "6 мес.")
        // вручную заданный средний главнее
        assertEquals(5_000.0, Salary.avgDailyVacation(raised.copy(avgDaily = 5_000.0), emptyList(), cal, d), 0.001)
        // отпускные: оплачиваемые дни × средний
        val e = WorkEvent("v", EventKind.VACATION, "2027-07-05", "2027-07-18")
        val v = Salary.vacation(prof(), e, cal, 0.13, listOf(e))
        assertEquals(14, v.paidDays)
        near(14 * 200_000.0 / 29.3, v.gross, 0.5)
    }

    @Test fun sickLeave() {
        val e = WorkEvent("s", EventKind.SICK, "2027-03-01", "2027-03-10")
        val daily = 24 * 200_000.0 / 730
        val v100 = Salary.vacation(prof { it.copy(sickMaxDaily = 100_000) }, e, cal, 0.13, listOf(e))
        assertEquals(10, v100.paidDays)
        near(daily * 10, v100.gross, 0.5, "100%")
        val v60 = Salary.vacation(prof { it.copy(sickPct = 60, sickMaxDaily = 100_000) }, e, cal, 0.13, listOf(e))
        near(daily * 10 * 0.6, v60.gross, 0.5, "60%")
        val cap = Salary.vacation(prof { it.copy(sickMaxDaily = 5_000) }, e, cal, 0.13, listOf(e))
        near(50_000.0, cap.gross, 0.5, "не больше максимума в день")
        assertEquals(LocalDate.of(2027, 3, 20), cap.payDate)
        near(cap.gross * 0.87, cap.net.toDouble(), 1.0)
    }

    @Test fun sickLeaveReducesSalaryAndPaysBenefit() {
        val p = prof { it.copy(accountId = "c", sickMaxDaily = 100_000) }
        val e = WorkEvent("s", EventKind.SICK, "2027-03-01", "2027-03-10", profileId = "p")
        val (ms, pays) = Salary.calc(p, listOf(e), cal, jan, YearMonth.of(2027, 6), true)
        val (ms0, _) = Salary.calc(p, emptyList(), cal, jan, YearMonth.of(2027, 6), true)
        val mar = ms.first { it.ym == YearMonth.of(2027, 3) }; val mar0 = ms0.first { it.ym == YearMonth.of(2027, 3) }
        assertTrue("за больничные дни оклад не начисляется", mar.earned < mar0.earned)
        assertTrue(pays.any { it.title.startsWith("Больничный") && it.date == LocalDate.of(2027, 3, 20) })
    }

    @Test fun salaryIndexation() {
        val p = prof { it.copy(indexPct = 10.0, indexMonth = 1) }
        val now = YearMonth.now()
        val j = generateSequence(now.plusMonths(1)) { it.plusMonths(1) }.first { it.monthValue == 1 }
        assertEquals(100_000L, Salary.okladAt(p, j.minusMonths(1)))
        assertEquals(110_000L, Salary.okladAt(p, j))
        assertEquals(121_000L, Salary.okladAt(p, j.plusMonths(12)))
        assertEquals(100_000L, Salary.okladAt(prof(), j.plusMonths(12)))
    }

    /* ---------------- вклады и налог на проценты ---------------- */

    private fun deposit(start: String = "2027-01", bal: Long = 2_000_000, rate: Double = 20.0) = state("2027-03-15") { s ->
        s.copy(startMonth = start, horizonMonths = 36,
            accounts = s.accounts + Account("d", "Вклад", kind = AccountKind.DEPOSIT, inBudget = false, ratePct = rate),
            snapshots = listOf(Snapshot("$start-01", mapOf("c" to 500_000, "d" to bal))))
    }

    @Test fun depositTaxIsBilledNextDecember() {
        val r = Engine.compute(deposit())
        val items = r.periods.flatMap { it.items }.filter { it.key.startsWith("deptax|") }
        val t2027 = items.single { it.key == "deptax|2027" }
        assertEquals(LocalDate.of(2028, 12, 1), t2027.date)
        assertEquals(ItemKind.BILL, t2027.kind)
        val interest = 2_000_000 * ((1 + 0.2 / 12).pow(12) - 1)
        near((interest - 210_000) * 0.13, t2027.amount.toDouble(), 50.0, "13% сверх необлагаемой суммы")
        assertTrue("за 2026 (до начала плана) налога нет", items.none { it.key == "deptax|2026" })
        // в декабре 2028 налог стоит в обязательных и уменьшает «на жизнь» заранее
        val dec = r.months.first { it.ym == YearMonth.of(2028, 12) }
        assertTrue(dec.bills >= t2027.amount)
    }

    @Test fun depositTaxEstimatesMonthsBeforeStart() {
        val r = Engine.compute(deposit(start = "2027-06"))
        val t = r.periods.flatMap { it.items }.single { it.key == "deptax|2027" }
        // 5 мес. до начала оценены по стартовому остатку + 7 мес. с капитализацией
        val est = 2_000_000 * 0.2 / 12 * 5 + 2_000_000 * ((1 + 0.2 / 12).pow(7) - 1)
        near((est - 210_000) * 0.13, t.amount.toDouble(), 50.0)
    }

    @Test fun smallDepositNoTax() {
        val r = Engine.compute(deposit(bal = 500_000, rate = 15.0))
        assertTrue(r.periods.flatMap { it.items }.none { it.key.startsWith("deptax|") })
    }

    @Test fun depositTaxCanBeConfirmed() {
        val s = deposit().let { it.copy(billPaid = mapOf("deptax|2027" to 30_000L)) }
        val t = Engine.compute(s).periods.flatMap { it.items }.single { it.key == "deptax|2027" }
        assertEquals(30_000L, t.amount); assertTrue(t.done)
    }

    @Test fun capitalUsesAccountRateAndRealMoney() {
        val s = deposit()
        val r = Engine.compute(s)
        val c = Capital.project(s, r)
        assertEquals(20.0, c.returnPct, 0.001)
        val real = Capital.project(s.copy(capital = s.capital.copy(inflationPct = 10.0, realMoney = true)), r)
        val i = c.points.indexOfFirst { it.ym == YearMonth.of(2029, 3) }
        near(c.points[i].capital / 1.1.pow(2.0), real.points[i].capital, 1.0, "в сегодняшних деньгах")
    }

    /* ---------------- уведомления банка ---------------- */

    @Test fun bankNotifications() {
        fun p(t: String) = BankParser.parse(t)
        assertEquals(350L to "PYATEROCHKA", p("СЧЁТ1234 12:30 Покупка 350р PYATEROCHKA Баланс: 10 000р"))
        assertEquals(1_235L to "MAGNIT", p("Покупка, карта *1234. 1 234,56 RUB. MAGNIT. Доступно 10 000 RUB"))
        assertEquals(2_500L, p("Оплата 2 500 ₽ Яндекс Такси, остаток 15 300 ₽")?.first)
        assertEquals(990L, p("Списание 990 руб. Подписка")?.first)
        assertNull("зачисление — не трата", p("Зачисление 50 000р от ООО НЕДРА Баланс: 60 000р"))
        assertNull("перевод от — не трата", p("Перевод от Иван И. 1 000 ₽"))
        assertNull("код подтверждения", p("Код для оплаты 1 500 ₽: 1234. Никому не сообщайте"))
        assertNull("отказ", p("Отказ в покупке 3 000р: недостаточно средств"))
        assertNull("без суммы", p("Покупка в магазине"))
        assertEquals(500L, p("Перевод 500 ₽ Ивану И. Баланс 1 000 ₽")?.first)
        assertTrue(BankParser.relevant("ru.sberbankmobile")); assertFalse(BankParser.relevant("org.telegram.messenger"))
    }

    @Test fun loanPayDiag() {
        val r = Engine.compute(VitalyData.vitaly().copy(fakeToday = "2026-11-02"))
        listOf("2029-04", "2029-05", "2029-06", "2029-07").forEach { ym ->
            val m = r.months.first { it.ym == YearMonth.parse(ym) }
            println("PAYS $ym " + m.periods.flatMap { it.items }.filter { it.kind == ItemKind.LOAN }.joinToString { "${it.title}=${it.amount}" })
        }
    }

    @Test fun liveBindDiag() {
        val s = VitalyData.vitaly().copy(fakeToday = "2026-11-02")
        val r = Engine.compute(s)
        r.months.drop(3).take(16).forEach { m ->
            println("LIVE ${m.ym} live=${m.live} end=${m.endMoney} inc=${m.income} loan=${m.loanPay} pre=${m.prepay} bind=${m.periods.map { it.liveBind }}")
        }
        assertTrue(r.periods.drop(r.now.period.idx).take(30).all { it.liveBind != null })
    }

    /* ---------------- «на жизнь»: ступеньки ---------------- */

    private fun liveState(today: String = "2027-01-02", f: (AppState) -> AppState = { it }) = f(AppState(
        startMonth = "2027-01", fakeToday = today, onboarded = true, horizonMonths = 48,
        accounts = listOf(Account("c", "Карта")),
        snapshots = listOf(Snapshot("2026-12-31", mapOf("c" to 100_000))),
        otherIncomes = listOf(OtherIncome("i", "Доход", amount = 100_000, day = 10, accountId = "c")),
        holidays = Defaults.HOLIDAYS, workSaturdays = Defaults.WORK_SATURDAYS,
    ))
    private fun liveOf(r: ru.vitaly.budget.engine.Result, ym: String) = r.months.first { it.ym == YearMonth.parse(ym) }.live

    @Test fun staircaseHoldsUntilTightPoint() {
        val r = Engine.compute(liveState { it.copy(plans = listOf(PlannedItem("big", "Ремонт", amount = 300_000, date = "2027-07-15")), live = it.live.copy(horizonMonths = 12)) })
        val first = (1..6).map { liveOf(r, "2027-%02d".format(it)) }
        println("STAIR ${r.months.take(14).map { it.live }} bind=${r.periods[0].liveBind}")
        assertTrue("до покупки сумма ровная: $first", first.max() - first.min() <= 3)
        // узкое место — день перед ближайшим доходом после покупки
        assertEquals(LocalDate.of(2027, 8, 9), r.periods[0].liveBind)
        assertTrue("после покупки ступенька вверх", liveOf(r, "2027-09") > first[0] + 15_000)
        assertTrue("остаток не уходит в минус", r.periods.take(40).all { it.endMoney >= -2 })
    }

    @Test fun noDriftWhenNothingChanges() {
        val f: (AppState) -> AppState = { it.copy(plans = listOf(PlannedItem("big", "Ремонт", amount = 300_000, date = "2027-07-15")), live = it.live.copy(horizonMonths = 12)) }
        val a = Engine.compute(liveState("2027-01-02", f)); val b = Engine.compute(liveState("2027-01-27", f))
        for (i in 4 until 60) assertTrue("период $i: ${a.periods[i].live} vs ${b.periods[i].live}", abs(a.periods[i].live - b.periods[i].live) <= 2)
    }

    private fun overspend(mode: Int, buy: Long) = Engine.compute(liveState("2027-01-12") { it.copy(
        purchases = if (buy > 0) listOf(Purchase("p", "2027-01-11", "", "", buy, "c")) else emptyList()) })

    @Test fun overspendSpreadOverStep() {
        val base = overspend(0, 0); val r = overspend(0, 60_000)
        val c = r.now.period.idx
        val over = 60_000 - r.periods[c].live
        assertTrue(over > 0)
        val cut = (c + 1 until r.periods.size).sumOf { base.periods[it].live - r.periods[it].live }
        near(over.toDouble(), cut.toDouble(), 200.0, "перерасход разложен на следующие периоды (до узкой точки)")
        assertTrue("разложен, а не вычтен разом", r.periods[c + 1].live > 0)
    }



    @Test fun fixedMonthlyAndGrowth() {
        val fx = Engine.compute(liveState { it.copy(live = it.live.copy(fixedMonthly = 50_000)) })
        (0 until 24).forEach { assertTrue("${fx.months[it].live}", abs(fx.months[it].live - 50_000) <= 2) }
        val g = Engine.compute(liveState { it.copy(live = it.live.copy(growthPct = 10.0, horizonMonths = 0)) })
        near(liveOf(g, "2027-03") * 1.1, liveOf(g, "2028-03").toDouble(), 5.0, "рост 10% с января")
    }

    @Test fun horizonDecidesHowEarlyToSave() {
        val f: (AppState) -> AppState = { it.copy(plans = listOf(PlannedItem("car", "Машина", amount = 600_000, date = "2028-09-15"))) }
        val h12 = Engine.compute(liveState { f(it).copy(live = it.live.copy(horizonMonths = 12)) })
        val h24 = Engine.compute(liveState { f(it).copy(live = it.live.copy(horizonMonths = 24)) })
        println("H12 ${h12.months.take(24).map { it.live }}\nH24 ${h24.months.take(24).map { it.live }}")
        assertTrue("с горизонтом 24 откладывать начинаем сразу", liveOf(h12, "2027-02") > liveOf(h24, "2027-02") + 10_000)
        assertTrue(h24.periods.take(70).all { it.endMoney >= -2 })
        // весь план: ступеньки только растут
        val all = Engine.compute(liveState(f = f))
        val ls = all.months.take(36).map { it.live }
        assertTrue("без провалов: $ls", ls.zipWithNext().all { (x, y) -> y >= x - 3 })
    }

    @Test fun transferToCardFullDebt() {
        val card = Loan("cc", "Кредитка", LoanKind.CARD, 0, 36.5, 0, 25, "c", limit = 100_000, graceStart = "2027-03-01", graceDays = 30, retroInterest = false)
        val buy = Purchase("p", "2027-03-01", "", "", 10_000, "cc")
        // в льготный период — ровно долг, без процентов
        val inGrace = Engine.compute(state { it.copy(loans = listOf(card), purchases = listOf(buy),
            plans = listOf(PlannedItem("t", "Перевод", amount = 1, date = "2027-03-20", accountId = "c", payoffLoanId = "cc", payoffFull = true))) })
        assertEquals(10_000L, inGrace.periods.flatMap { it.items }.single { it.refId == "t" }.amount)
        assertEquals(0L, inGrace.cardInterest["cc"])
        // после льготного — долг + проценты за дни после его конца (0,1% в день)
        val late = Engine.compute(state { it.copy(loans = listOf(card), purchases = listOf(buy),
            plans = listOf(PlannedItem("t", "Перевод", amount = 1, date = "2027-04-10", accountId = "c", payoffLoanId = "cc", payoffFull = true))) })
        val paid = late.periods.flatMap { it.items }.single { it.refId == "t" }.amount
        val mins = late.cardPays.filter { it.third == "cc" && it.first.isBefore(LocalDate.of(2027, 4, 10)) }.sumOf { it.second }
        assertTrue("долг с процентами: перевод $paid + обязательный $mins", paid + mins > 10_000)
        assertTrue("после перевода долга нет — обязательных платежей тоже", late.cardPays.none { it.third == "cc" && it.first.isAfter(LocalDate.of(2027, 4, 10)) })
    }

    @Test fun cardDebtFromLaterSnapshot() {
        // в начале долг 10 000, потом пользователь ввёл фактический долг 97 837 — дальше считаем от него
        val card = Loan("cc", "Кредитка", LoanKind.CARD, 10_000, 0.0, 0, 25, "c", limit = 100_000)
        val r = Engine.compute(state { it.copy(loans = listOf(card), fakeToday = "2027-03-05",
            snapshots = it.snapshots + Snapshot("2027-03-02", mapOf("c" to 100_000, "c2" to 0), cardDebts = mapOf("cc" to 97_837)),
            plans = listOf(PlannedItem("t", "Перевод", amount = 1, date = "2027-03-20", accountId = "c", payoffLoanId = "cc", payoffFull = true))) })
        assertEquals(97_837L, r.cardNow["cc"])
        assertEquals(97_837L, r.periods.flatMap { it.items }.single { it.refId == "t" }.amount)
    }

    @Test fun loanBalanceOnDate() {
        val l = Loan("l", "Кредит", LoanKind.CREDIT, 100_000, 12.0, 8885, 15, "c")
        // до платежа ноября — как на начало ноября
        assertEquals(100_000L, l.copy(balanceDate = "2026-11-10").balanceAt(YearMonth.of(2026, 11)))
        // после платежа ноября: остаток до платежа = (после + платёж) / (1 + 1%)
        assertEquals(Math.round((100_000 + 8885) / 1.01), l.copy(balanceDate = "2026-11-20").balanceAt(YearMonth.of(2026, 11)))
        // дата раньше начала учёта — катим вперёд по графику
        assertEquals(Math.round(100_000 * 1.01 - 8885), l.copy(balanceDate = "2026-10-01").balanceAt(YearMonth.of(2026, 11)))
    }

    /* ---------------- аудит движка ---------------- */

    @Test fun planAmountMatchesTable() {
        val card = Loan("cc", "Кредитка", LoanKind.CARD, 50_000, 36.5, 0, 25, "c", limit = 100_000)
        val r = Engine.compute(state { it.copy(loans = listOf(card),
            plans = listOf(PlannedItem("t", "Перевод", amount = 50_000, date = "2027-04-30", accountId = "c", payoffLoanId = "cc", payoffFull = true))) })
        val inTable = r.periods.flatMap { it.items }.single { it.refId == "t" }.amount
        assertEquals(inTable, r.planAmount["t"])
        assertTrue("после обязательных платежей долг меньше 50 000: $inTable", inTable < 50_000)
    }

    @Test fun cardInterestAccruesBeforePartialPayoff() {
        // 0,1% в день, без льготного периода; 10 января гасим половину
        val card = Loan("cc", "Кредитка", LoanKind.CARD, 100_000, 36.5, 0, 25, "c", limit = 200_000, minPct = 1.0)
        val r = Engine.compute(state { it.copy(loans = listOf(card), snapshots = listOf(Snapshot("2026-12-31", mapOf("c" to 100_000, "c2" to 0))),
            plans = listOf(PlannedItem("t", "Перевод", amount = 50_000, date = "2027-01-10", accountId = "c", payoffLoanId = "cc"))) })
        // 100 000 × 0,1% × 10 дней + 50 000 × 0,1% × 15 дней = 1 750
        assertEquals(50_000L + 1_750L, r.periods[2].cardDebtEnd)
    }

    @Test fun cardPurchaseNotCountedTwice() {
        val card = Loan("cc", "Кредитка", LoanKind.CARD, 0, 0.0, 0, 25, "c", limit = 100_000)
        fun run(buy: Boolean) = Engine.compute(state("2027-03-15") { it.copy(loans = listOf(card), live = it.live.copy(fixedMonthly = 30_000),
            purchases = if (buy) listOf(Purchase("p", "2027-01-12", "", "", 10_000, "cc")) else emptyList(),
            plans = listOf(PlannedItem("t", "Перевод", amount = 1, date = "2027-02-20", accountId = "c", payoffLoanId = "cc", payoffFull = true))) })
        val a = run(false); val b = run(true)
        val feb = { r: ru.vitaly.budget.engine.Result -> r.months.first { it.ym == YearMonth.of(2027, 2) }.endMoney }
        // трата в пределах «на жизнь»: деньги со счёта ушли один раз — платежами по карте
        assertEquals(feb(a), feb(b))
        assertEquals(0L, b.cardNow["cc"])
    }

    @Test fun monthlyFundCountsManualTopUp() {
        val fd = Fund("f", "Подушка", monthly = 5_000, ops = listOf(FundOp("2027-02-05", 5_000)))
        val r = Engine.compute(state("2027-02-10") { it.copy(funds = listOf(fd)) })
        val feb = r.months.first { it.ym == YearMonth.of(2027, 2) }
        assertEquals(5_000L, feb.fund)
    }

    @Test fun confirmedLoanPaymentChangesBalance() {
        val l = Loan("l", "Кредит", LoanKind.CREDIT, 100_000, 12.0, 8885, 15, "c", dailyInterest = false)
        fun feb(paid: Long?) = Engine.compute(state { it.copy(loans = listOf(l),
            confirmed = if (paid == null) emptyMap() else mapOf("loan|l|2027-02-15" to paid)) }).sim.tracks[0].months[1]
        val base = feb(null); val more = feb(20_000); val less = feb(5_000)
        near(base.b2 - 11_115, more.b2, 1.0, "излишек ушёл в досрочку")
        assertTrue("при досрочке с уменьшением платежа следующий платёж меньше", more.nextPay < base.nextPay)
        near(base.b2 + 3_885, less.b2, 1.0, "недоплата осталась в долге")
    }

    @Test fun prepayDayChangesInterest() {
        fun run(day: Int) = Engine.compute(state { it.copy(
            loans = listOf(Loan("l", "Кредит", LoanKind.CREDIT, 300_000, 20.0, 10_000, 5, "c", "s", 1, prepayDay = day)),
            strategies = listOf(Strategy("s", "Досрочка", "⚡", 20_000, null, false)),
            otherIncomes = listOf(OtherIncome("i", "Доход", amount = 100_000, day = 1, accountId = "c"))) })
        val same = run(0); val later = run(25)
        assertTrue("досрочка позже платежа — проценты больше: ${same.overpay} vs ${later.overpay}", later.overpay > same.overpay)
        // деньги на досрочку уходят в период её дня
        val item = later.periods.flatMap { it.items }.first { it.kind == ru.vitaly.budget.engine.ItemKind.PREPAY }
        assertEquals(25, item.date.dayOfMonth)
    }

    @Test fun accountShortfallWarns() {
        val r = Engine.compute(state("2027-03-02") { it.copy(
            snapshots = it.snapshots + Snapshot("2027-03-01", mapOf("c" to 1_000, "c2" to 100_000)),
            loans = listOf(Loan("l", "Кредит", LoanKind.CREDIT, 100_000, 12.0, 8_885, 15, "c", dailyInterest = false))) })
        val sh = r.accountShort.single()
        assertEquals("c", sh.accountId); assertEquals(LocalDate.of(2027, 3, 15), sh.date); assertEquals(7_885L, sh.missing)
    }

    @Test fun moreMoneyThanExpectedSpreadsForward() {
        val f: (AppState) -> AppState = { it }
        val base = Engine.compute(liveState("2027-02-12", f))
        val rich = Engine.compute(liveState("2027-02-12") { it.copy(snapshots = it.snapshots + Snapshot("2027-02-12", mapOf("c" to 400_000))) })
        val c = rich.now.period.idx
        val extra = -rich.now.period.recon!!.unrecorded
        val spread = (c + 1 until rich.periods.size).sumOf { rich.periods[it].live - base.periods[it].live }
        assertTrue("излишек $extra разложен на следующие периоды: $spread", extra > 0 && spread > extra * 0.95)
        assertTrue("в текущем периоде не тратим его разом", rich.now.left <= base.now.left + 1)
    }

    @Test fun cardDebtEnteredMidMonthIgnoresEarlierPayment() {
        // учёт с ноября, остатки и долг по карте впервые введены 03.11; платёж по карте 1-го уже в этом долге
        val card = Loan("cc", "Кредитка", LoanKind.CARD, 97_837, 25.4, 0, 1, "c", limit = 100_000)
        val r = Engine.compute(state("2027-03-03") { it.copy(startMonth = "2027-03", loans = listOf(card),
            snapshots = listOf(Snapshot("2027-03-03", mapOf("c" to 50_000, "c2" to 0), mapOf("cc" to 97_837)))) })
        assertEquals(97_837L, r.cardNow["cc"])
        assertTrue(r.cardPays.none { it.first.isBefore(LocalDate.of(2027, 3, 4)) })
    }

    /** Реальные данные пользователя 03.11.2026: нехватка на «Сбер Копилке» — из-за ипотеки, которая платится с неё. */
    @Test fun realDataShortfallExplained() {
        val text = javaClass.classLoader!!.getResource("vitaly-2026-11-03.json")!!.readText()
        val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
        val st0 = Defaults.migrate(json.decodeFromString<ru.vitaly.budget.data.FullBackup>(text).profiles.first().state).copy(fakeToday = "2026-11-03")
        // дата остатка кредита в старом формате переведена
        assertEquals("2026-11-03", st0.loans.first { it.id == "68805d21" }.balanceDate)
        val r = Engine.compute(st0)
        val sh = r.accountShort.first { it.accountId == "4823debb" }
        assertEquals(13_271L, sh.missing)
        assertTrue("в предупреждении все платежи: ${sh.titles}", sh.titles.any { it.startsWith("Ипотека") } || sh.steps.any { it.second.startsWith("Ипотека") })
        assertTrue("предупреждения — только в текущем и двух следующих периодах", r.accountShort.all { it.period in r.now.period.idx..r.now.period.idx + 2 })
        // ипотеку платить с ВТБ Карты — на копилке хватает
        val fixed = Engine.compute(st0.copy(loans = st0.loans.map { if (it.id == "aafae4c7") it.copy(accountId = "30393f17") else it }))
        assertTrue(fixed.accountShort.none { it.accountId == "4823debb" && it.period == fixed.now.period.idx + 1 })
        // долг по кредитке — как введён 03.11, платёж 1-го уже в нём
        assertEquals(97_837L, r.cardNow["72e01d0a"])
    }

    @Test fun sameDaySnapshotsInOrder() {
        // два ввода в один день: второй — новое состояние (не замена); в остатках на сейчас — последний
        val a = Snapshot("2027-03-10", mapOf("c" to 10_000, "c2" to 0), created = 1000, id = "a")
        val b = Snapshot("2027-03-10", mapOf("c" to 50_000, "c2" to 0), created = 2000, id = "b")
        val r = Engine.compute(state("2027-03-10") { it.copy(snapshots = it.snapshots + a + b) })
        assertEquals(50_000L, r.accountNow["c"])
    }

    @Test fun sameDayCardSpendCounts() {
        // учёт с марта, первые остатки 05.03 утром, вечером того же дня по кредитке на 500 больше долга
        val card = Loan("cc", "Кредитка", LoanKind.CARD, 0, 25.0, 0, 1, "c", limit = 100_000)
        val a = Snapshot("2027-03-05", mapOf("c" to 50_000, "c2" to 0), mapOf("cc" to 10_000), created = 1000, id = "a")
        val b = Snapshot("2027-03-05", mapOf("c" to 50_000, "c2" to 0), mapOf("cc" to 10_500), created = 2000, id = "b")
        val r = Engine.compute(state("2027-03-05") { it.copy(startMonth = "2027-03", loans = listOf(card), snapshots = listOf(a, b), liveOverride = mapOf("0|0" to 2_500L)) })
        assertEquals(500L, r.now.spent)
        assertEquals(10_500L, r.cardNow["cc"])
    }

    @Test fun prepayReducedWhenMoneyShort() {
        // денег мало, досрочка 50 000 в марте — уменьшается так, чтобы хватило на всё
        val r = Engine.compute(state("2027-03-02") { it.copy(snapshots = listOf(Snapshot("2027-03-01", mapOf("c" to 20_000, "c2" to 0))), startMonth = "2027-03",
            loans = listOf(Loan("l", "Кредит", LoanKind.CREDIT, 300_000, 20.0, 10_000, 5, "c", "s", 1)),
            strategies = listOf(Strategy("s", "Досрочка", "⚡", 50_000, null, false)),
            otherIncomes = listOf(OtherIncome("i", "Доход", amount = 30_000, day = 10, accountId = "c"))) })
        assertTrue("досрочка снижена: ${r.prepayCut}", r.prepayCut.isNotEmpty())
        assertTrue(r.periods.drop(r.now.period.idx).take(3).all { it.endMoney >= -100 })
    }

    @Test fun prepayTargetOverride() {
        val loans = listOf(Loan("a", "A", LoanKind.CREDIT, 100_000, 20.0, 5_000, 5, "c", "s", 1), Loan("b", "B", LoanKind.CREDIT, 100_000, 10.0, 5_000, 5, "c", "s", 2))
        val r = Engine.compute(state { it.copy(loans = loans, strategies = listOf(Strategy("s", "Досрочка", "⚡", 10_000, null, false)),
            prepayTarget = mapOf("s|3" to "b"), otherIncomes = listOf(OtherIncome("i", "Доход", amount = 100_000, day = 1, accountId = "c"))) })
        val tb = r.sim.tracks.first { it.loan.id == "b" }; val ta = r.sim.tracks.first { it.loan.id == "a" }
        assertTrue(tb.months[3].prepay > 9_000); assertEquals(0.0, ta.months[3].prepay, 0.5)
        assertTrue(ta.months[4].prepay > 9_000)
    }

    @Test fun manualPrepayAmountIsExact() {
        // кредит A закрыт, его платёж прибавился к досрочке; пользователь сам ставит 20 000 — с этого месяца ровно 20 000
        val loans = listOf(Loan("a", "A", LoanKind.CREDIT, 10_000, 20.0, 5_000, 5, "c", "s", 1), Loan("b", "B", LoanKind.CREDIT, 500_000, 10.0, 10_000, 5, "c", "s", 2))
        val st = Strategy("s", "Досрочка", "⚡", 30_000, null, true)
        val r0 = Engine.compute(state { it.copy(loans = loans, strategies = listOf(st)) })
        val m = 4
        val freed = r0.sim.freed[m]["s"]!!
        assertTrue(freed >= 5_000)
        val r1 = Engine.compute(state { it.copy(loans = loans, strategies = listOf(st.copy(monthly = 20_000, snowBase = freed))) })
        assertEquals(20_000L, r1.sim.caps[m]["s"])
    }

    @Test fun cardSpendAfterManualLiveCounts() {
        // реальные данные: 03.11 введены остатки, на текущий период своя сумма 2 500; 04.11 по кредитке доступно на 500 меньше
        val text = javaClass.classLoader!!.getResource("vitaly-2026-11-03.json")!!.readText()
        val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
        val st0 = Defaults.migrate(json.decodeFromString<ru.vitaly.budget.data.FullBackup>(text).profiles.first().state)
        val base = st0.snapshots.first()
        val s1 = st0.copy(fakeToday = "2026-11-04", liveOverride = mapOf("0|0" to 2_500L),
            snapshots = st0.snapshots + base.copy(date = "2026-11-04", cardDebts = mapOf("72e01d0a" to 98_337L), created = base.created + 86_400_000, id = "s2"))
        val r = Engine.compute(s1)
        println("CARDSPEND spent=${r.now.spent} live=${r.now.period.live} recon=${r.now.period.recon} card=${r.cardNow}")
        assertEquals(2_500L, r.now.period.live)
        assertEquals(500L, r.now.spent)
    }

    @Test fun regularTransfers() {
        // регулярно в накопления — как взнос, не как расход
        val sav = Engine.compute(state { it.copy(accounts = it.accounts + Account("s", "Копилка", kind = AccountKind.SAVINGS, inBudget = false),
            bills = listOf(Bill("t", "Перевод на Копилка", "🔁", 10_000, 26, "c", toId = "s", from = "2027-04"))) })
        val apr = sav.months.first { it.ym == YearMonth.of(2027, 4) }; val mar = sav.months.first { it.ym == YearMonth.of(2027, 3) }
        assertEquals(10_000L, apr.save); assertEquals(0L, apr.bills); assertEquals(0L, mar.save)
        // регулярно между бюджетными картами — на бюджет не влияет
        val b2 = Engine.compute(state { it.copy(bills = listOf(Bill("t", "Перевод", "🔁", 10_000, 26, "c", toId = "c2"))) })
        assertEquals(Engine.compute(state()).months[5].live, b2.months[5].live)
        // регулярно весь долг на кредитку — долг гасится каждый месяц, обязательных платежей нет
        val card = Loan("cc", "Кредитка", LoanKind.CARD, 0, 30.0, 0, 25, "c", limit = 100_000)
        val r = Engine.compute(state { it.copy(loans = listOf(card), purchases = listOf(Purchase("p", "2027-03-16", "", "", 5_000, "cc")),
            bills = listOf(Bill("t", "Перевод на Кредитка", "🔁", 0, 20, "c", toId = "cc", full = true))) })
        assertTrue("обязательные после автопогашения: ${r.cardPays}", r.cardPays.none { it.third == "cc" && it.first.isAfter(LocalDate.of(2027, 4, 1)) })
        val mItem = r.periods.flatMap { it.items }.firstOrNull { it.refId == "bill|t|2027-03" }
        // 5 000 + проценты 30% за 4 дня (16→20 марта) ≈ 16
        assertTrue("перевод 20 марта — долг с процентами: ${mItem?.amount}", mItem != null && mItem.amount in 5_010L..5_025L)
        assertTrue("в апреле долга уже нет", r.periods.flatMap { it.items }.none { it.refId == "bill|t|2027-04" })
        // регулярный доход раз в квартал
        val q = Engine.compute(state { it.copy(otherIncomes = listOf(OtherIncome("i", "Аренда", amount = 30_000, day = 5, months = listOf(3, 6, 9, 12), accountId = "c"))) })
        assertEquals(listOf(0L, 0L, 30_000L, 0L, 0L, 30_000L), q.months.take(6).map { it.income })
    }

    @Test fun savingRules() {
        val base = liveState { it.copy(accounts = it.accounts + Account("s", "Копилка", kind = AccountKind.SAVINGS, inBudget = false)) }
        val inc = Engine.compute(base.copy(capital = base.capital.copy(pctIncome = 10.0)))
        assertEquals(10_000L, inc.months[2].save)
        // способ один: выбран «% от дохода» — фиксированная сумма не добавляется
        val one = Engine.compute(base.copy(capital = base.capital.copy(monthly = 5_000, pctIncome = 10.0, saveMode = 2)))
        assertEquals(10_000L, one.months[2].save)
        val fixed = Engine.compute(base.copy(capital = base.capital.copy(monthly = 5_000, pctIncome = 10.0, saveMode = 1)))
        assertEquals(5_000L, fixed.months[2].save)
        val free = Engine.compute(base.copy(bills = listOf(Bill("b", "Квартплата", amount = 20_000, day = 15)), capital = base.capital.copy(pctFree = 50.0)))
        assertEquals(40_000L, free.months[2].save)
    }
}
