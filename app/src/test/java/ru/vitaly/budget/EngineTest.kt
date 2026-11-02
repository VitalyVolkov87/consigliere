package ru.vitaly.budget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.vitaly.budget.data.Defaults
import ru.vitaly.budget.engine.Engine
import java.time.YearMonth

class EngineTest {
    private val st = VitalyData.state().copy(fakeToday = "2026-11-01")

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

    @Test fun salaryMatchesTable() {
        val calc = Engine.compute(st)
        val sb = StringBuilder()
        var bad = 0
        for (m in 0 until 24) for (q in 0..2) {
            val a = calc.periods[m * 3 + q].income; val b = VitalyData.INCOME[m][q]
            if (kotlin.math.abs(a - b) > 2) { bad++; sb.append("m=$m q=$q calc=$a table=$b\n") }
        }
        println("SALARY DIFFS ($bad):\n$sb")
        for (q in 0..2) for (m in 0..1) assertTrue("m=$m q=$q", kotlin.math.abs(calc.periods[m * 3 + q].income - VitalyData.INCOME[m][q]) <= 2)
    }

    @Test fun capitalProjection() {
        val r = Engine.compute(st)
        val c = ru.vitaly.budget.engine.Capital.project(st, r)
        println("CAPITAL phase=${c.phase} expense=${c.monthlyExpense} save=${r.months.map { it.save }.take(60)}")
        c.milestones.forEach { println("MS ${it.title} ${it.ym}") }
        println("CAP 10y=${c.points[120].capital} net0=${c.points[0].net}")
    }

    @Test fun creditCard() {
        val r = Engine.compute(st)
        println("CARD pays=${r.cardPays.take(4)} interest=${r.cardInterest} now=${r.cardNow}")
        assertEquals(0L, r.cardInterest["card"])
        val noPayoff = st.copy(plans = st.plans.filter { it.payoffLoanId == null })
        val r2 = Engine.compute(noPayoff)
        println("CARD no payoff pays=${r2.cardPays.take(6)} interest=${r2.cardInterest}")
        assertTrue((r2.cardInterest["card"] ?: 0) > 0)
    }

    @Test fun fundsAndAccounts() {
        val f = ru.vitaly.budget.data.Fund("f", "Подушка", target = 100000, monthly = 20000, accountId = "ss",
            ops = listOf(ru.vitaly.budget.data.FundOp("2026-11-01", 30000)))
        val st2 = st.copy(funds = listOf(f), purchases = listOf(ru.vitaly.budget.data.Purchase("p", "2026-11-01", "", "", 500, "sc")))
        val a = Engine.compute(st); val b = Engine.compute(st2)
        println("FUND now=${b.fundNow} done=${b.fundDone} liveNov ${a.months[0].live} -> ${b.months[0].live} acc=${b.accountNow}")
        assertEquals(30000L, b.fundNow["f"])
        assertEquals(6652L, b.accountNow["sc"])
    }

    @Test fun wizardBalanceFix() {
        val base = VitalyData.state()
        val broken = base.copy(version = 7, onboarded = true, fakeToday = "2026-11-02",
            snapshots = base.snapshots.map { it.copy(balances = it.balances + ("sc" to 2152L)) })
        val fixed = Defaults.migrate(broken)
        println("SNAPS ${fixed.snapshots}")
        val r = Engine.compute(fixed)
        val p = r.now.period
        println("NOW spent=${r.now.spent} left=${r.now.left} live=${p.live} start=${p.startMoney} snap=${p.snapshotDate} items=${p.items.filter { !it.date.isAfter(java.time.LocalDate.parse("2026-11-02")) }}")
        assertEquals(5000L, r.now.spent)
    }

    @Test fun rateChangeVitaly() {
        val st = VitalyData.vitaly().copy(fakeToday = "2026-11-02", onboarded = true)
        val r = Engine.compute(st)
        val v29 = r.sim.tracks.first { it.loan.id == "v29" }
        val octIdx = 9 // октябрь 2026 от января
        println("V29 oct end=${v29.months[octIdx].b2} nov pmt=${v29.months[10].pmt} jun=${v29.months[5].b2}")
        val s30 = r.sim.tracks.first { it.loan.id == "s30" }
        println("S30 oct end=${s30.months[octIdx].b2}")
        r.sim.tracks.forEach { t -> println("NOVSTART ${t.loan.id} ${t.months[octIdx].b2}") }
        assertTrue(v29.months[octIdx].b2 in 280_000.0..300_000.0)
        assertTrue(s30.months[octIdx].b2 in 95_000.0..100_000.0)
    }

    @Test fun vitalyNoPrepayDiag() {
        val st = VitalyData.vitaly().copy(fakeToday = "2026-11-02", onboarded = true)
        val r0 = Engine.compute(st.copy(strategies = st.strategies.map { it.copy(monthly = 0, snowball = false) }))
        println("R0 overpay=${r0.overpay} card=${r0.cardInterest} simInt=${r0.sim.totalInterest}")
        r0.sim.tracks.forEach { t -> println("R0 ${t.loan.id} close=${t.closeMonth} b60=${t.balanceAfter(60)} b120=${t.balanceAfter(120)} int=${t.months.sumOf { it.interest }} pay0=${t.months.getOrNull(12)?.pmt}") }
        val r = Engine.compute(st)
        println("R overpay=${r.overpay} card=${r.cardInterest}")
        r.sim.tracks.forEach { t -> println("R ${t.loan.id} close=${t.closeMonth} int=${t.months.sumOf { it.interest }}") }
    }
}
