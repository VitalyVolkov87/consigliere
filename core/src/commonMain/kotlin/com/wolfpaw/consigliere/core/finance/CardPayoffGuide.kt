package com.wolfpaw.consigliere.core.finance

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.model.AccountId

data class PayoffDebt(
    val id: AccountId, val name: String, val debt: Kop, val rateBp: Int,
    val grace: List<FinanceCardGraceDue>, val scheduled: List<FinanceCardPayment>,
    val minimum: CardMinimumPlan?, val known: Boolean,
)

data class PayoffStep(val card: PayoffDebt, val source: FinanceAccountId, val date: Date,
    val amount: Kop, val graceUntil: Date?)

data class PayoffGuide(val steps: List<PayoffStep>, val warnings: List<String>)

fun FinanceSnapshot.payoffDebts() = cards.filter { it.debt.v > 0L }.map { c ->
    PayoffDebt(c.id, c.name, c.debt, c.rateBp, cardGraceDeadlines.filter { it.id == c.id },
        cardPayments.filter { it.cardId == c.id && it.date > asOf }, c.nextMinimum,
        c.state.groupsKnown && (c.minimum.calculated || c.nextMinimum != null))
}

/** Дополнительные платежи сверх уже запланированных. Сначала ближайшие сроки льготы,
 * затем процентный долг по убыванию ставки. Источник можно использовать в день поступления
 * только после всех движений дня. Бюджет один на все карты. */
fun payoffGuide(plan: FinanceDispatchPlan, rows: List<AccountCalendar>, debts: List<PayoffDebt>,
    budget: Kop, complete: Boolean): PayoffGuide {
    val warnings = mutableListOf<String>()
    val steps = mutableListOf<PayoffStep>()
    if (!complete) warnings += "Сначала укажите счета и закройте нехватку по обязательным платежам."
    for (card in debts) {
        val minimum = card.minimum
        if (!card.known) warnings += card.name + " · уточните выписку и условия льготы."
        if (minimum != null && minimum.left.v > 0 && minimum.date <= plan.horizon)
            warnings += card.name + " · сначала обеспечьте минимум к " + minimum.date + "."
        if (card.scheduled.any { it.date <= plan.horizon && it.needsConsent })
            warnings += card.name + " · есть неподтверждённое погашение."
    }
    if (warnings.isNotEmpty()) return PayoffGuide(emptyList(), warnings)
    var left = budget.v.coerceAtLeast(0L)
    val reserved = mutableMapOf<FinanceAccountId, Long>()
    data class Source(val row: AccountCalendar, val date: Date, val room: Long)
    val sources = rows.flatMap { row ->
        val a = row.account
        val dates = listOf(plan.asOf) + a.incomes.map { it.date }.filter { it > plan.asOf && it <= plan.horizon }
        dates.distinct().map { date ->
            val start = row.days.lastOrNull { it.date <= date }?.closing ?: a.opening
            val minimum = row.days.filter { it.date > date }.minOfOrNull { it.low.v } ?: start.v
            Source(row, date, minOf(start.v, minimum) - a.reserve.v - row.earmarked.v)
        }
    }.sortedWith(compareBy({ it.date }, { -it.room }, { it.row.account.id.value }))
    val capacity = debts.associate { card ->
        card.id to (card.debt.v - card.scheduled.filter { !it.needsConsent && it.date <= plan.horizon }
            .sumOf { it.amount.v }).coerceAtLeast(0L)
    }.toMutableMap()
    fun allocate(card: PayoffDebt, amount: Long, deadline: Date?): Long {
        var outstanding = amount
        for (src in sources) {
            if (left <= 0 || outstanding <= 0 || src.date > (deadline ?: plan.horizon)) break
            val id = src.row.account.id
            val used = reserved[id] ?: 0L
            val value = minOf(src.room - used, left, outstanding, capacity.getValue(card.id))
            if (value <= 0L) continue
            steps += PayoffStep(card, id, src.date, Kop(value), deadline)
            reserved[id] = used + value
            left -= value
            outstanding -= value
            capacity[card.id] = capacity.getValue(card.id) - value
        }
        return outstanding
    }
    val cumulative = mutableMapOf<AccountId, Long>()
    val added = mutableMapOf<AccountId, Long>()
    val byRate = debts.sortedWith(compareByDescending<PayoffDebt> { it.rateBp }.thenBy { it.id.v })
    val deadlines = byRate.flatMap { card -> card.grace.map { card to it } }.sortedBy { it.second.date }
    for ((card, due) in deadlines) {
        if (due.date > plan.horizon) continue
        val needed = (cumulative[card.id] ?: 0L) + due.amount.v
        cumulative[card.id] = needed
        val scheduled = card.scheduled.filter { !it.needsConsent && it.date <= due.date }.sumOf { it.amount.v }
        val prior = added[card.id] ?: 0L
        val extra = (needed - scheduled - prior).coerceAtLeast(0L)
        val missing = allocate(card, extra, due.date)
        added[card.id] = prior + extra - missing
        if (missing > 0L) warnings += card.name + " · льгота до " + due.date +
            " под риском. Проверьте сумму по выписке и перенесите более поздние погашения."
    }
    for (card in byRate) {
        if (card.rateBp <= 0) continue
        val outsideGrace = card.debt.v - card.grace.sumOf { it.amount.v } -
            card.scheduled.filter { !it.needsConsent && it.date <= plan.horizon }.sumOf { it.amount.v }
        if (outsideGrace > 0L) allocate(card, outsideGrace, null)
    }
    return PayoffGuide(steps.sortedBy { it.date }, warnings)
}
