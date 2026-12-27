package com.wolfpaw.consigliere.core.finance

import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.model.AlignTerm

/** B–M. Каждое движение имеет одну роль. Внутри группы сохраняются даты и ссылки.
 * У платежей в ленте знак минус, у итоговых сумм расходов знак плюс. */
data class JournalFlows(
    val salaryEvents: List<FinanceMove> = emptyList(),
    val requiredEvents: List<FinanceMove> = emptyList(),
    val otherEvents: List<FinanceMove> = emptyList(),
    val reservedEvents: List<FinanceMove> = emptyList(),
    val cardEvents: List<FinanceMove> = emptyList(),
    val earlyEvents: List<FinanceMove> = emptyList(),
    val goalEvents: List<FinanceMove> = emptyList(),
    val transfer: Kop = Kop(0),
    val borrowing: Kop = Kop(0),
    val correction: Kop = Kop(0),
) {
    val salary = Kop(salaryEvents.sumOf { it.amount.v })
    val advance = Kop(salaryEvents.sumOf { if (it.ref.startsWith("advance:")) it.amount.v else 0L })
    val salaryWithoutAdvance = salary - advance
    val loans = Kop(-requiredEvents.sumOf { if (it.ref.startsWith("loan:")) it.amount.v else 0L })
    val other = Kop(otherEvents.sumOf { it.amount.v })
    val required = Kop(-requiredEvents.sumOf { it.amount.v })
    val bills = required - loans
    val reserved = Kop(-reservedEvents.sumOf { it.amount.v })
    val cards = Kop(-cardEvents.sumOf { it.amount.v })
    val early = Kop(-earlyEvents.sumOf { it.amount.v })
    val goals = Kop(-goalEvents.sumOf { it.amount.v })
    val income = salary + other
    val payments = required + reserved + cards + early + goals
    val net = income - payments
    val otherCash = transfer + borrowing + correction
    val plannedIncome = salary + Kop(otherEvents.sumOf { if (financeMonthIncomeRef(it.ref)) it.amount.v else 0L })
    val recurring = required + cards
}

internal fun journalNet(accounts: List<Kop?>, cards: Kop?): Kop? =
    if (cards == null && accounts.all { it == null }) null
    else Kop(accounts.sumOf { it?.v ?: 0L } - (cards?.v ?: 0L))

internal fun classifyJournal(events: List<FinanceMove>): JournalFlows {
    val salary = mutableListOf<FinanceMove>()
    val required = mutableListOf<FinanceMove>()
    val other = mutableListOf<FinanceMove>()
    val reserved = mutableListOf<FinanceMove>()
    val cards = mutableListOf<FinanceMove>()
    val early = mutableListOf<FinanceMove>()
    val goals = mutableListOf<FinanceMove>()
    var transfer = 0L
    var borrowing = 0L
    var correction = 0L
    for (event in events) {
        val key = event.ref.substringBefore(':')
        when (financeFlowOf(event.ref, event.amount)) {
            FinanceCalendarFlow.INCOME -> when (key) {
                "salary", "advance", "vacation", "sick", "bonus" -> salary += event
                else -> other += event
            }
            FinanceCalendarFlow.PAYMENT -> when (key) {
                "cardpay", "financecardpay", "cardmin" -> cards += event
                "loanprepay", "prepay" -> early += event
                "goal", "remainder", "snowball" -> goals += event
                "loan", "bill", "series" -> required += event
                else -> reserved += event
            }
            FinanceCalendarFlow.TRANSFER -> transfer += event.amount.v
            FinanceCalendarFlow.BORROWING -> borrowing += event.amount.v
            FinanceCalendarFlow.CORRECTION -> correction += event.amount.v
            FinanceCalendarFlow.EMPTY -> if (key == "loanprepay") early += event
        }
    }
    return JournalFlows(salary, required, other, reserved, cards, early, goals,
        Kop(transfer), Kop(borrowing), Kop(correction))
}

/** Индекс строится один раз на проекцию, включая хвост за последним показанным месяцем.
 * Внутри дня списания раньше поступлений. Проверяем каждый префикс, чтобы при
 * одинаковом целом пределе сохранить самую раннюю дату ограничения. */
internal class JournalIndex(moves: List<FinanceMove>) {
    private val byMonth = moves.asSequence()
        .filterNot { it.ref.startsWith("oneoff:op:") || it.ref.startsWith("financebuy:") }
        .sortedWith(compareBy({ it.date }, { it.amount.v })).groupBy { it.date.ym }
    fun entries(month: YearMonth) = byMonth[month].orEmpty()
    private val totals = byMonth.mapValues { (_, rows) -> rows.sumOf { it.amount.v } }

    fun bound(month: YearMonth, opening: Kop, span: Int, dated: Boolean = true): FinanceBound {
        var balance = opening.v
        var best: FinanceBound? = null
        fun consider(months: Int, kind: FinanceBoundKind, key: String) {
            val limit = Kop(FinanceBalance.floorDiv(balance, months.toLong()))
            if (best?.let { it.limit < limit } == true) return
            val candidate = FinanceBound(limit, key, kind, months, Kop(balance))
            if (best?.let { it <= candidate } != true) best = candidate
        }
        var ym = month
        repeat(span) { j ->
            val total = requireNotNull(totals[ym]) { "Календарь неполон: $ym" }
            if (dated && j > 0) {
                for (event in entries(ym)) {
                    balance += event.amount.v
                    consider(j, FinanceBoundKind.BEFORE_LIFE, event.date.toString())
                }
            } else balance += total
            consider(j + 1, FinanceBoundKind.END, ym.toString())
            ym = ym.next()
        }
        return best ?: error("Пустое окно выравнивания")
    }

    fun withoutAlignment(month: YearMonth, opening: Kop, span: Int): Kop {
        val x = opening.v + (totals[month] ?: 0L)
        var balance = 0L
        var lowest = 0L
        for (j in 1 until span) {
            for (event in entries(month.shiftBy(j))) {
                balance += event.amount.v
                lowest = minOf(lowest, balance)
            }
        }
        return Kop(maxOf(0L, x + lowest))
    }
}

/** Единая цепочка N–Q. Если известен только месяц, проверяем границы месяцев.
 * В приложении всегда есть даты, поэтому действуют ещё и ограничения до поступлений. */
internal object FinanceJournal {
    fun walkMonths(
        moves: List<FinanceMove>,
        startMonth: YearMonth,
        opening: Kop,
        spentByMonth: Map<YearMonth, Kop>,
        buysByMonth: Map<YearMonth, Kop>,
        span: Int = 12,
        months: Int = 13,
        capFloorByMonth: Map<YearMonth, Kop> = emptyMap(),
        alignment: List<AlignTerm> = emptyList(),
        levelByMonth: Map<YearMonth, Kop> = emptyMap(),
        financedByMonth: Map<YearMonth, Kop> = emptyMap(),
        routedByMonth: Map<YearMonth, Kop> = emptyMap(),
        cashReserves: List<FinanceMove> = emptyList(),
        through: YearMonth? = null,
        dated: Boolean = true,
    ): List<FinanceMonthRow> {
        val out = ArrayList<FinanceMonthRow>(months)
        var balance = opening.v
        // Деньги на счёте увеличиваются при снятии и уменьшаются при погашении.
        // Бюджет исключает непогашенное тело в обе стороны. Комиссии и проценты остаются.
        val changes = cashReserves.filter { it.date.ym >= startMonth }.associateBy { it.ref }.toMutableMap()
        val budgetMoves = if (changes.isEmpty()) moves else buildList {
            for (move in moves) {
                val reserve = changes.remove(move.ref)
                add(if (reserve == null) move else move.copy(amount = move.amount - reserve.amount))
            }
            // Погашение по сверке или кешбэком может не иметь строки платёжного счёта.
            for (reserve in changes.values) add(reserve.copy(amount = -reserve.amount))
        }
        val index = JournalIndex(moves)
        val limits = if (budgetMoves === moves) index else JournalIndex(budgetMoves)
        val reserveChanges = cashReserves.groupBy { it.date.ym }
        var cashAdvance = cashReserves.filter { it.date.ym < startMonth }.sumOf { it.amount.v }
        for (i in 0 until months) {
            val ym = startMonth.shiftBy(i)
            val length = if (through == null) span else minOf(span, (through.y - ym.y) * 12 + through.m - ym.m + 1)
            require(length > 0)
            val aligned = alignment.lastOrNull { it.from <= ym }?.align != false
            val top: FinanceBound
            val cap: Long
            val floor = capFloorByMonth[ym]?.v ?: 0L
            val recorded = levelByMonth[ym]?.v
            // Взнос под покупки уже попал в платежи. Для лимита нейтрализуем только
            // его часть, заменившую расход со своего счёта. Деньги и долг идут как есть.
            val capacity = Kop(balance - cashAdvance + (routedByMonth[ym]?.v ?: 0L))
            if (aligned) {
                top = limits.bound(ym, capacity, length, dated)
                cap = capWithLevel(base = maxOf(0L, top.limit.v), floor = floor, recorded = recorded)
            } else {
                val limit = limits.withoutAlignment(ym, capacity, length)
                cap = capWithLevel(base = maxOf(0L, limit.v), floor = floor, recorded = recorded)
                top = FinanceBound(
                    limit = limit,
                    dateKey = ym.toString(),
                    kind = FinanceBoundKind.UNALIGNED,
                    months = 0,
                    balance = Kop(balance),
                )
            }
            val fixed = index.entries(ym)
            val flows = classifyJournal(fixed)
            cashAdvance += reserveChanges[ym].orEmpty().sumOf { it.amount.v }
            val used = (spentByMonth[ym]?.v ?: 0L) + (buysByMonth[ym]?.v ?: 0L)
            val ordinary = maxOf(used, cap)
            val financed = financedByMonth[ym]?.v ?: 0L
            val end = balance + flows.net.v + flows.otherCash.v - ordinary + financed
            var walk = balance
            var lowest = balance
            if (i == 0) {
                for (event in fixed) {
                    walk += event.amount.v
                    if (walk < lowest) lowest = walk
                }
            }
            out += FinanceMonthRow(
                ym = ym,
                flows = flows,
                opening = Kop(balance),
                income = flows.income,
                payments = flows.payments,
                cap = Kop(cap),
                ordinary = Kop(ordinary),
                financed = Kop(financed),
                savingsTransfer = flows.transfer,
                borrowed = flows.borrowing,
                correction = flows.correction,
                closing = Kop(end),
                bound = top,
                used = Kop(used),
                firstGap = if (i == 0) Kop(maxOf(0L, -lowest)) else Kop(0),
            )
            balance = end
        }
        return out
    }

}

/**
 * Предел месяца с записанным человеком уровнем жизни.
 *
 * Без записи это прежняя жизнь по расчёту: ёмкость, но не ниже закрытых частей.
 * С записью уровень сильнее ёмкости и держится, как в старом правиле FIN-LEVEL: записанная сумма
 * не поднимается ёмкостью. Месяц нехватки (ёмкость ноль и ниже) жизнь обнуляет, но закрытые части
 * остаются нижней границей: прошлое не переписывается.
 */
private fun capWithLevel(base: Long, floor: Long, recorded: Long?): Long = when {
    recorded == null -> maxOf(base, floor)
    base <= 0L -> floor
    else -> maxOf(recorded, floor)
}
