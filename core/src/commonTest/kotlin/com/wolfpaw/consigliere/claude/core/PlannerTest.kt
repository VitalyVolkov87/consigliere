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
            Loan("l279", "Кредит 27,9%", rub(118_400), 2790, rub(3_900), 26, "piggy", strategyOrder = 1),
            Loan("l235", "Кредит 23,5%", rub(352_000), 2350, rub(11_400), 20, "card", strategyOrder = 2),
            Loan("auto", "Автокредит 18,9%", Money(4_161_404), 1890, rub(21_300), 28, "piggy"),
            Loan("mortgage", "Ипотека 11,2%", rub(1_860_000), 1120, rub(24_200), 5, "piggy"),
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
