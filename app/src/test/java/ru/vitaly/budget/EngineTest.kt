package ru.vitaly.budget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.vitaly.budget.data.Defaults
import ru.vitaly.budget.engine.Engine
import java.time.YearMonth

class EngineTest {
    private val st = Defaults.state().copy(fakeToday = "2026-11-01")

    @Test fun computesWithoutErrors() {
        val r = Engine.compute(st)
        assertEquals(180, r.periods.size)
        assertEquals(192898L, r.periods[0].startMoney)
        println("Nov live=${r.months[0].live} Dec=${r.months[1].live} Jan=${r.months[2].live} Mar27=${r.months[4].live}")
        println("finish=${r.strategyFinish} overpay=${r.overpay} noPre=${r.overpayNoPrepay}")
        assertTrue(r.months[0].live > 30000)
    }

    @Test fun noNegativeMoneyInFirstYear() {
        val r = Engine.compute(st)
        r.periods.take(36).forEach { assertTrue("period ${it.idx} end=${it.endMoney}", it.endMoney >= -1) }
    }

    @Test fun snowballFinishesBefore2030() {
        val r = Engine.compute(st)
        val f = r.strategyFinish["snow"]!!
        assertTrue(f.isBefore(YearMonth.of(2030, 1)))
    }

    @Test fun purchaseReducesLeft() {
        val st2 = st.copy(purchases = listOf(ru.vitaly.budget.data.Purchase("x", "2026-11-01", "Хлеб", "", 1000, "sc")))
        val a = Engine.compute(st).now.left; val b = Engine.compute(st2).now.left
        assertEquals(1000L, a - b)
    }
}
