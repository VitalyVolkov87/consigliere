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
    /** из чего сложились расходы: на жизнь и обязательные (среднее за 12 мес.); true — задано вручную */
    val expenseLive: Long,
    val expenseBills: Long,
    val expenseManual: Boolean,
    val debtsAt: YearMonth?,
    val allDebtsAt: YearMonth?,
    val cushionAt: YearMonth?,
    val fiAt: YearMonth?,
    /** капитал, проценты с которого покрывают расходы */
    val fiCapital: Long,
    /** сколько сейчас уходит в накопления в месяц (взносы + цели) */
    val savingNow: Long,
)

object Capital {
    fun project(s: AppState, r: Result, years: Int = 25): CapitalOut {
        val snap = s.snapshots.maxByOrNull { it.date }
        val startCap = (snap?.let { s.rub(it.balances) { a -> !a.inBudget } } ?: 0L) +
            s.funds.filter { f -> s.acc(f.accountId)?.inBudget ?: true }.sumOf { r.fundNow[it.id] ?: 0L }
        // доходность: ставка накопительных счетов (средневзвешенная по остаткам), если указана; иначе — из настроек
        val savAcc = s.accounts.filter { !it.inBudget && it.ratePct > 0 }
        val w = savAcc.sumOf { (snap?.balances?.get(it.id) ?: 0L).toDouble() }
        val accRate = if (savAcc.isEmpty()) null else if (w > 0) savAcc.sumOf { it.ratePct * (snap?.balances?.get(it.id) ?: 0L) } / w else savAcc.map { it.ratePct }.average()
        val retPct = accRate ?: s.capital.returnPct
        val ret = retPct / 1200.0
        val infl = s.capital.inflationPct / 100
        val H = r.months.size
        val n = years * 12
        // расходы на жизнь без кредитов: средний месяц следующего года
        val ms = r.months.drop(r.now.period.m).take(12)
        val eLive = if (ms.isEmpty()) 0L else ms.sumOf { it.live } / ms.size
        val eBills = if (ms.isEmpty()) 0L else ms.sumOf { it.bills } / ms.size
        val expense = if (s.capital.expense > 0) s.capital.expense else eLive + eBills
        val cushion = expense * s.capital.cushionMonths
        val lastSave = r.months.lastOrNull()?.save ?: 0L
        val pts = ArrayList<CapPoint>(n + 1)
        var cap = startCap.toDouble(); var contrib = startCap.toDouble()
        val cur = YearMonth.from(r.today)
        val snapYm = snap?.date?.let { runCatching { YearMonth.from(java.time.LocalDate.parse(it)) }.getOrNull() }
        var yearInt = 0.0; var prevYearInt = 0.0
        for (m in 0..n) {
            val ym = r.start.plusMonths(m.toLong())
            val debt = if (m < H) r.months[m].debtAll.toDouble() else r.sim.tracks.sumOf { it.balanceAfter(m) }
            val budget = if (m < H) r.months[m].endMoney.toDouble() else (r.months.lastOrNull()?.endMoney ?: 0L).toDouble()
            // в сегодняшних деньгах — делим на накопленную инфляцию
            val k = if (s.capital.realMoney && infl > 0 && ym.isAfter(cur)) Math.pow(1 + infl, ((ym.year - cur.year) * 12 + ym.monthValue - cur.monthValue) / 12.0) else 1.0
            pts.add(CapPoint(ym, cap / k, contrib / k, debt / k, budget / k))
            // капитал взят из последнего ввода остатков: взносы и проценты до него уже в нём
            val counted = snapYm == null || ym.isAfter(snapYm)
            val add = if (!counted) 0.0 else if (m < H) (r.months[m].save + r.months[m].fund).toDouble() else lastSave.toDouble()
            val inc = if (counted) cap * ret else 0.0
            // НДФЛ с процентов банк не удерживает: платится по уведомлению до 1 декабря следующего года.
            // В пределах плана он стоит в «Обязательных» (из бюджета); дальше — вычитаем из накоплений в декабре.
            if (m >= H && ym.monthValue == 12) cap -= (prevYearInt - s.capital.taxFreeInterest).coerceAtLeast(0.0) * 0.13
            if (ym.monthValue == 12) { prevYearInt = yearInt + inc; yearInt = -inc }
            yearInt += inc
            cap += inc + add; contrib += add
        }
        val strat = r.strategyFinish.values.filterNotNull().maxOrNull()
        val today = YearMonth.from(r.today)
        fun first(pred: (CapPoint) -> Boolean) = pts.firstOrNull(pred)?.ym
        val cushionAt = if (cushion > 0) first { it.capital >= cushion } else null
        // расходы растут с инфляцией: в номинале сравниваем с выросшими расходами
        fun expAt(p: CapPoint): Double = if (infl > 0 && !s.capital.realMoney && p.ym.isAfter(today)) expense * Math.pow(1 + infl, ((p.ym.year - today.year) * 12 + p.ym.monthValue - today.monthValue) / 12.0) else expense.toDouble()
        // платежи по кредитам, которые ещё идут в этом месяце (ипотека и т.п.) — их тоже надо покрывать процентами
        fun loanPayAt(p: CapPoint): Double {
            val m = (p.ym.year - r.start.year) * 12 + p.ym.monthValue - r.start.monthValue
            return if (m < H) r.months[m].loanPay.toDouble() else r.sim.tracks.sumOf { it.months.getOrNull(m)?.pmt ?: 0.0 }
        }
        val fiAt = if (expense > 0 && ret > 0) first { it.capital * ret * 0.87 >= expAt(it) + loanPayAt(it) } else null // 0.87 — после НДФЛ
        val ms2 = buildList {
            if (strat != null) add(Milestone("❄", "Погашены кредиты из плана досрочки", strat, "дальше эти деньги идут в накопления", !strat.isAfter(today)))
            r.allFinish?.let { add(Milestone("🏁", "Все долги погашены", it, "включая те, что платятся только по графику", !it.isAfter(today))) }
            add(Milestone("🛟", "Подушка безопасности", cushionAt, "${s.capital.cushionMonths} × ${expense / 1000} тыс ₽ расходов в месяц = ${cushion / 1000} тыс ₽", cushionAt?.let { !it.isAfter(today) } ?: false))
            for (goal in listOf(1_000_000L, 5_000_000L, 10_000_000L)) {
                val at = first { it.capital - it.debt >= goal }
                if (at != null) add(Milestone("🌱", "Капитал ${goal / 1_000_000} млн ₽ за вычетом долгов", at, "", !at.isAfter(today)))
            }
            add(Milestone("🏝", "Можно жить на проценты", fiAt, "доход от накоплений ≥ ${expense / 1000} тыс ₽ в месяц (твои расходы)", fiAt?.let { !it.isAfter(today) } ?: false))
        }.sortedBy { it.ym ?: YearMonth.of(9999, 1) }
        val phase = when {
            strat != null && strat.isAfter(today) -> 0
            cushionAt == null || cushionAt.isAfter(today) -> 1
            else -> 2
        }
        val afterDebts = s.strategies.sumOf { st -> st.monthly + s.loans.filter { it.strategyId == st.id && it.priority > 0 }.sumOf { it.payment } }
        return CapitalOut(pts, ms2, startCap, expense, cushion, phase, retPct, afterDebts, eLive, eBills, s.capital.expense > 0,
            strat, r.allFinish, cushionAt, fiAt, if (ret > 0) (expense / ret).toLong() else 0L,
            r.months.getOrNull(r.now.period.m)?.let { it.save + it.fund } ?: 0L)
    }
}
