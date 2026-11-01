package ru.vitaly.budget.engine

import ru.vitaly.budget.data.AppState
import java.time.YearMonth

data class CapPoint(
    val ym: YearMonth,
    val capital: Double,
    val contributed: Double,
    val debt: Double,
    val budget: Double,
) { val net: Double get() = capital + budget - debt }

data class Milestone(val emoji: String, val title: String, val ym: YearMonth?, val sub: String = "", val done: Boolean = false)

data class CapitalOut(
    val points: List<CapPoint>,
    val milestones: List<Milestone>,
    val startCapital: Long,
    val monthlyExpense: Long,
    val cushionTarget: Long,
    /** 0 — гашу долги, 1 — подушка, 2 — инвестирую */
    val phase: Int,
    val returnPct: Double,
    val savePerMonthAfterDebts: Long,
)

object Capital {
    fun project(s: AppState, r: Result, years: Int = 25): CapitalOut {
        val snap = s.snapshots.maxByOrNull { it.date }
        val startCap = (snap?.let { s.rub(it.balances) { a -> !a.inBudget } } ?: 0L) +
            s.funds.filter { f -> s.acc(f.accountId)?.inBudget ?: true }.sumOf { r.fundNow[it.id] ?: 0L }
        val ret = s.capital.returnPct / 1200.0
        val H = r.months.size
        val n = years * 12
        // расходы на жизнь без кредитов: средний месяц следующего года
        val ms = r.months.drop(r.now.period.m).take(12)
        val expense = if (ms.isEmpty()) 0L else ms.sumOf { it.live + it.bills } / ms.size
        val cushion = expense * s.capital.cushionMonths
        val lastSave = r.months.lastOrNull()?.save ?: 0L
        val pts = ArrayList<CapPoint>(n + 1)
        var cap = startCap.toDouble(); var contrib = startCap.toDouble()
        for (m in 0..n) {
            val ym = r.start.plusMonths(m.toLong())
            val debt = if (m < H) r.months[m].debtAll.toDouble() else r.sim.tracks.sumOf { it.balanceAfter(m) }
            val budget = if (m < H) r.months[m].endMoney.toDouble() else (r.months.lastOrNull()?.endMoney ?: 0L).toDouble()
            pts.add(CapPoint(ym, cap, contrib, debt, budget))
            val add = if (m < H) (r.months[m].save + r.months[m].fund).toDouble() else lastSave.toDouble()
            cap = cap * (1 + ret) + add; contrib += add
        }
        val strat = r.strategyFinish.values.filterNotNull().maxOrNull()
        val today = YearMonth.from(r.today)
        fun first(pred: (CapPoint) -> Boolean) = pts.firstOrNull(pred)?.ym
        val cushionAt = if (cushion > 0) first { it.capital >= cushion } else null
        val fiAt = if (expense > 0 && ret > 0) first { it.capital * ret >= expense } else null
        val ms2 = buildList {
            if (strat != null) add(Milestone("❄", "Закрыты кредиты под досрочку", strat, "дальше их деньги идут в накопления", !strat.isAfter(today)))
            r.allFinish?.let { add(Milestone("🏠", "Нет ни одного долга (с ипотекой)", it, "", !it.isAfter(today))) }
            add(Milestone("🛟", "Подушка на ${s.capital.cushionMonths} мес.", cushionAt, "${(cushion / 1000)} тыс ₽ — расходы на жизнь и обязательные", cushionAt?.let { !it.isAfter(today) } ?: false))
            for (goal in listOf(1_000_000L, 5_000_000L, 10_000_000L)) {
                val at = first { it.capital >= goal }
                if (at != null) add(Milestone("🌱", "Капитал ${goal / 1_000_000} млн ₽", at, "", !at.isAfter(today)))
            }
            add(Milestone("🏝", "Проценты покрывают расходы", fiAt, "${expense / 1000} тыс ₽ в месяц при ${s.capital.returnPct.toString().removeSuffix(".0")}% годовых", fiAt?.let { !it.isAfter(today) } ?: false))
        }.sortedBy { it.ym ?: YearMonth.of(9999, 1) }
        val phase = when {
            strat != null && strat.isAfter(today) -> 0
            cushionAt == null || cushionAt.isAfter(today) -> 1
            else -> 2
        }
        val afterDebts = s.strategies.sumOf { st -> st.monthly + s.loans.filter { it.strategyId == st.id && it.priority > 0 }.sumOf { it.payment } }
        return CapitalOut(pts, ms2, startCap, expense, cushion, phase, s.capital.returnPct, afterDebts)
    }
}
