package com.wolfpaw.consigliere.claude.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Синтетический мир макетов: сегодня 18 ноября 2026, зарплата 10-го и 25-го, четыре кредита,
 * снежный ком 20 000 ₽ 26-го. Ожидаемые числа получены независимым расчётом на Python (scratchpad/sim/plan.py).
 */
object SyntheticWorld {
    fun rub(units: Long) = Money.rubles(units)
    val today: Date = Date.of(2026, 11, 18)

    val profile = Profile(
        accounts = listOf(Account("card", "Карта"), Account("piggy", "Копилка"), Account("deposit", "Вклад", inBudget = false)),
        recurring = listOf(
            Recurring("salary10", "Зарплата", FlowKind.INCOME, rub(38_000), 10, "card"),
            Recurring("salary25", "Зарплата", FlowKind.INCOME, rub(72_000), 25, "card"),
            Recurring("net", "Интернет и связь", FlowKind.BILL, rub(1_200), 22, "card"),
            Recurring("insurance", "Страховка", FlowKind.BILL, rub(2_335), 15, "card", months = setOf(12)),
        ),
        oneOffs = listOf(OneOff("save1", "Накопления", FlowKind.SAVING, rub(5_000), Date.of(2026, 11, 25), "card")),
        loans = listOf(
            // Проценты помесячно (ставка / 12): так посчитан независимый расчёт макетов.
            Loan("l279", "Кредит 27,9%", rub(118_400), 2790, rub(3_900), 26, "piggy", strategyOrder = 1, dailyInterest = false),
            Loan("l235", "Кредит 23,5%", rub(352_000), 2350, rub(11_400), 20, "card", strategyOrder = 2, dailyInterest = false),
            Loan("auto", "Автокредит 18,9%", Money(4_161_404), 1890, rub(21_300), 28, "piggy", dailyInterest = false),
            Loan("mortgage", "Ипотека 11,2%", rub(1_860_000), 1120, rub(24_200), 5, "piggy", dailyInterest = false),
        ),
        strategy = Strategy(monthly = rub(20_000), prepayDay = 26, account = "piggy"),
    )

    val situation = Situation(
        today = today,
        balances = mapOf("card" to rub(13_400), "piggy" to rub(51_200), "deposit" to rub(150_000)),
        currentPeriodAllocated = rub(22_500),
        currentPeriodRemaining = rub(8_200),
    )

    fun plan() = Planner(profile).plan(situation, YearMonth(2038, 12))
}

class PlannerTest {
    private val plan = SyntheticWorld.plan()

    @Test
    fun livingLevelsAndBindingPoints() {
        val first = plan.segments.take(3)
        assertEquals(listOf(4_500_050L, 4_767_618L, 4_911_231L), first.map { it.monthlyLiving.minor })
        assertEquals(
            listOf(Date.of(2027, 1, 9), Date.of(2027, 2, 24), Date.of(2038, 2, 9)),
            first.map { it.to.end },
        )
    }

    @Test
    fun loansCloseOnSchedule() {
        assertEquals(Date.of(2027, 4, 26), plan.loanClosings["l279"])
        assertEquals(Date.of(2028, 2, 26), plan.loanClosings["l235"])
        assertEquals(Date.of(2026, 12, 28), plan.loanClosings["auto"])
        assertEquals(Date.of(2038, 4, 5), plan.loanClosings["mortgage"])
    }

    @Test
    fun periodRowsMatchIndependentCalculation() {
        val expected = listOf(
            820_000L to 4_380_000L, 900_010L to 5_659_990L, 1_306_466L to 1_933_524L, 2_177_443L to 2_062_581L,
            1_016_141L to 3_726_467L, 1_306_466L to 1L, 2_306_912L to 233_089L, 1_076_558L to 3_966_531L,
            1_532_448L to 14_083L, 2_554_081L to 2L,
        )
        assertEquals(expected, plan.periods.take(10).map { it.living.minor to it.end.minor })
    }

    @Test
    fun moneyIsConservedInEveryPeriod() {
        for (p in plan.periods) {
            val flow = p.income.minor - p.payments.minor - p.prepay.minor - p.savings.minor - p.living.minor
            assertEquals(p.end.minor, p.start.minor + flow, "период ${p.period}")
            assertTrue(p.end.minor >= 0, "минус в конце периода ${p.period}")
        }
    }

    @Test
    fun monthlyAmountIsPreservedInFullMonths() {
        // Март 2027 целиком в одной ступеньке: три периода в сумме — ровно месячная сумма с точностью до копейки вниз.
        val march = plan.periods.filter { it.period.month == YearMonth(2027, 3) }
        assertEquals(4_911_231L, march.sumOf { it.living.minor })
    }

    @Test
    fun bindingPointIsTheMinimum() {
        val jan = plan.periods.first { it.period.start == Date.of(2027, 1, 1) }
        assertTrue(jan.isBindingPoint)
        assertEquals(1L, jan.end.minor)
        assertEquals(Date.of(2027, 1, 5), jan.minimumDate) // ипотека 5-го
    }

    @Test
    fun noPrepayCutWhenMoneySuffices() {
        assertTrue(plan.prepayCuts.isEmpty())
    }

    @Test
    fun flexiblePrepayShrinksWhenEvenZeroLivingIsShort() {
        // Денег на 60 000 меньше: без досрочки до зарплаты 25-го не дожить.
        val poor = SyntheticWorld.situation.copy(
            balances = mapOf("card" to Money.rubles(13_400), "piggy" to Money.rubles(0), "deposit" to Money.rubles(150_000)),
        )
        val p = Planner(SyntheticWorld.profile).plan(poor, YearMonth(2028, 12))
        assertTrue(p.prepayCuts.isNotEmpty(), "досрочка должна уменьшиться")
        val firstThree = p.periods.drop(1).take(3)
        assertTrue(firstThree.all { it.end.minor >= -100 })
    }
}

class LiquidityTest {
    @Test
    fun suggestsTransfersSoThatEveryAccountPays() {
        val w = SyntheticWorld
        val plan = w.plan()
        val l = LiquidityPlanner.build(w.profile, plan, w.situation.balances, "card", Date.of(2026, 12, 9))
        assertEquals(
            listOf(
                Triple(Date.of(2026, 11, 18), "piggy" to "card", 740_000L),
                Triple(Date.of(2026, 11, 25), "card" to "piggy", 2_560_000L),
            ),
            l.advice.map { Triple(it.date, it.from to it.to, it.amount.minor) },
        )
        val nov30 = l.days.first { it.date == Date.of(2026, 11, 30) }
        assertEquals(Money(3_239_990), nov30.balances["card"]) // на жизнь 9 000,10
        assertEquals(Money.rubles(24_200), nov30.balances["piggy"])
        assertTrue(l.days.all { d -> d.balances.values.all { !it.isNegative } })
    }
}

class DebtOutlookTest {
    private val outlook = DebtOutlooks.build(SyntheticWorld.profile, SyntheticWorld.plan())

    @Test
    fun strategyClosesEarlierThanWithoutPrepay() {
        assertEquals(Date.of(2028, 2, 26), outlook.strategyDone)
        // Без досрочки: 27,9% — апрель 2031, 23,5% — октябрь 2030 (независимый расчёт, loans.py).
        assertEquals(YearMonth(2031, 4), outlook.strategyDoneWithout?.yearMonth)
        assertEquals(YearMonth(2030, 10), outlook.loans.first { it.loan.id == "l235" }.closesWithout?.yearMonth)
    }

    @Test
    fun orderAndTotals() {
        assertEquals(listOf("l279", "l235", "auto", "mortgage"), outlook.loans.map { it.loan.id })
        assertEquals(237_201_404L, outlook.total.minor)
        assertEquals(Date.of(2026, 11, 26), outlook.nextPrepay?.date)
        assertEquals(Money.rubles(20_000), outlook.nextPrepay?.amount)
    }

    @Test
    fun interestSavedIsAboutTwoHundredThousand() {
        println("interestSaved = ${outlook.interestSaved.minor}")
        assertTrue(outlook.interestSaved.minor in 19_000_000L..21_000_000L)
    }
}

class PriorityTest {
    private val w = SyntheticWorld
    private val overspent = w.situation.copy(
        balances = w.situation.balances + ("card" to w.rub(13_400 - 11_200)),
        currentPeriodRemaining = w.rub(-3_000),
    )
    // Тот же мир без перерасхода: те же деньги, но на жизнь в периоде ничего не осталось и не перерасходовано.
    private val exact = overspent.copy(balances = overspent.balances + ("card" to w.rub(13_400 - 8_200)), currentPeriodRemaining = Money.zero())

    private fun level(priority: PrepayPriority, s: Situation) =
        Planner(w.profile.copy(priority = priority)).plan(s, YearMonth(2030, 12)).segments.first().monthlyLiving

    @Test
    fun keepPrepaySpreadsOverspendIntoLiving() {
        assertTrue(level(PrepayPriority.KEEP_PREPAY, overspent) < level(PrepayPriority.KEEP_PREPAY, exact))
    }

    @Test
    fun keepLivingTakesOverspendFromNearestPrepay() {
        val plan = Planner(w.profile.copy(priority = PrepayPriority.KEEP_LIVING)).plan(overspent, YearMonth(2030, 12))
        assertEquals(level(PrepayPriority.KEEP_PREPAY, exact), plan.segments.first().monthlyLiving)
        assertEquals(w.rub(20_000) to w.rub(17_000), plan.prepayCuts[YearMonth(2026, 11)])
    }

    @Test
    fun keepLivingChangesNothingWithoutOverspend() {
        assertEquals(level(PrepayPriority.KEEP_PREPAY, exact), level(PrepayPriority.KEEP_LIVING, exact))
    }
}

class PlanViewTest {
    private val plan = SyntheticWorld.plan()
    private val view = PlanView(plan, SyntheticWorld.profile)

    @Test
    fun fullMonthsGetTheMonthlyLevel() {
        val months = view.months()
        assertEquals("2026-11", months.first().key)
        assertTrue(months.first().isCurrent)
        // Декабрь 2026 целиком на первой ступеньке.
        assertEquals(Money(4_500_050), months.first { it.key == "2026-12" }.living)
        assertEquals(Money(4_911_231), months.first { it.key == "2027-06" }.living)
    }

    @Test
    fun rowsAddUp() {
        val years = view.years()
        assertEquals(plan.periods.sumOf { it.living.minor }, years.sumOf { it.living.minor })
        assertEquals(plan.periods.last().end, years.last().end)
        for (y in years) {
            val months = view.months(y.key.toInt())
            assertEquals(y.income, Money(months.sumOf { it.income.minor }))
            assertEquals(y.minimum, months.minOf { it.minimum })
            assertEquals(y.debtEnd, months.last().debtEnd)
        }
        // Узкое место 9 января 2027: денег почти ноль.
        val jan = view.months().first { it.key == "2027-01" }
        assertTrue(jan.hasBinding)
        // С ипотеки 5 января и до зарплаты 10-го свободных денег почти нет.
        assertEquals(Date.of(2027, 1, 5), jan.minimumDate)
        assertTrue(jan.minimum.minor in 0L..100L)
    }

    @Test
    fun closingsAndMilestones() {
        val y2026 = view.years().first()
        assertEquals(listOf("Автокредит 18,9%" to Date.of(2026, 12, 28)), y2026.closings)
        val m = view.milestones()
        assertEquals(Date.of(2026, 12, 28), m.first().date)
        assertEquals(Money(4_767_618), m.first { it.level != null }.level)
        assertEquals(3, view.periods(YearMonth(2026, 12)).size)
    }

    @Test
    fun noPeriodShowsFalseShortage() {
        // Зарплата в первый день периода приходит раньше, чем откладывается жизнь, — минус не показывается.
        assertEquals(null, plan.periods.firstOrNull { it.minimum.minor < -100 })
    }

    @Test
    fun capitalGrowsBySavings() {
        val c = view.capital(SyntheticWorld.situation.balances)
        assertEquals(Money.rubles(150_000), c.first().second)
        assertEquals(Money.rubles(155_000), c[1].second)
    }
}

class PrepayVariantsTest {
    @Test
    fun moreMoneyClosesSoonerAndSavesMore() {
        val w = SyntheticWorld
        val outlook = DebtOutlooks.build(w.profile, w.plan())
        val v = PrepayVariants.compare(w.profile, w.today.plusDays(1), Date.of(2038, 12, 31),
            listOf(w.rub(15_000), w.rub(20_000), w.rub(25_000)))
        assertEquals(outlook.interestSaved, v[1].interestSaved)
        assertEquals(outlook.strategyDone, v[1].done)
        assertTrue(v[0].done!! > v[1].done!! && v[1].done!! > v[2].done!!)
        assertTrue(v[0].interestSaved < v[1].interestSaved && v[1].interestSaved < v[2].interestSaved)
        println("variants: " + v.joinToString { "${it.monthly.minor / 100}: ${it.done} ${it.interestSaved.minor / 100}" })
    }
}

class CapitalTest {
    private val w = SyntheticWorld
    private val profile = w.profile.copy(strategy = w.profile.strategy!!.copy(savingsAccount = "deposit"))
    private val plan = Planner(profile).plan(w.situation, YearMonth(2041, 12))
    private fun fc(s: InvestStrategy?) = CapitalPlanner.forecast(profile, plan, w.situation.balances, emptyMap(), Money.rubles(13_400), s)

    @Test
    fun higherReturnGrowsFaster() {
        val cons = fc(InvestCatalog.CONSERVATIVE)
        val growth = fc(InvestCatalog.GROWTH)
        assertEquals(Money.rubles(150_000), cons.now.savings)
        assertTrue(growth.at(20).savings > cons.at(20).savings)
        assertTrue(cons.at(20).savings > cons.at(10).savings)
        // Своих денег внесено одинаково — разница только в доходе от вложений.
        assertEquals(cons.at(20).contributed, growth.at(20).contributed)
    }

    @Test
    fun cushionIsMonthsOfExpenses() {
        val f = fc(null)
        assertEquals(Money(f.monthlyExpense.minor * 6), f.cushionTarget)
        assertEquals(Money(f.monthlyExpense.minor * 300), f.freedomCapital)
        assertEquals(CapitalPhase.DEBTS, f.phase)
    }

    @Test
    fun expensiveDebtsComeFirst() {
        val f = fc(InvestCatalog.BALANCED)
        val advice = CapitalPlanner.advice(profile, plan, f, DebtOutlooks.build(profile, plan))
        assertEquals("Сначала — дорогие кредиты", advice.first().title)
        assertTrue(advice.first().text.contains("27,9%"))
    }
}

class HighlightsTest {
    private val plan = SyntheticWorld.plan()
    private val h = Highlights.build(SyntheticWorld.profile, plan)

    @Test
    fun keyMomentsAreThere() {
        val closed = h.filter { it.kind == HighlightKind.LOAN_CLOSED }
        assertEquals(Date.of(2026, 12, 28), closed.first().date)
        assertTrue(closed.first().text.contains("на жизнь станет больше"))
        val levels = h.filter { it.kind == HighlightKind.LEVEL }
        assertEquals(Money(4_767_618), levels.first().amount)
        assertTrue(h.any { it.kind == HighlightKind.BINDING && it.date == Date.of(2027, 1, 5) })
        assertTrue(h.any { it.kind == HighlightKind.STRATEGY_DONE })
        // Страховка в декабре — нерегулярный платёж.
        assertTrue(h.any { it.kind == HighlightKind.BIG_SPEND && it.title == "Страховка" })
        assertEquals(h.sortedBy { it.date }.map { it.date }, h.map { it.date })
    }
}
