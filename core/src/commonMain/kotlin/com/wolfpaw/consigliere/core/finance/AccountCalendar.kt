package com.wolfpaw.consigliere.core.finance

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop

data class AccountDay(val date: Date, val incoming: Kop, val outgoing: Kop, val closing: Kop, val low: Kop)

data class AccountCalendar(
    val account: FinanceAccount, val days: List<AccountDay>, val floor: Kop,
    val earmarked: Kop, val removable: Kop?, val firstGap: FinanceRisk?,
)

/** Не полагаемся на ещё не выполненные пополнения. Резервируем предлагаемые исходящие
 * переводы сразу. Лимиты снятия по разным счетам нельзя складывать. */
fun accountCalendar(
    plan: FinanceDispatchPlan, tips: List<FinanceIncomeTopUp>, availableOwn: Kop?, complete: Boolean,
): List<AccountCalendar> {
    val rows = plan.accounts.filter { it.kind == FinanceAccountKind.PAYMENT }.map { a ->
        var balance = a.opening.v
        var floor = balance
        var gap = if (balance < a.reserve.v) FinanceRisk(a.id, plan.asOf, Kop(a.reserve.v - balance)) else null
        val days = FinanceDispatcher.movesFor(a, plan, plan.transfers)
            .filter { it.date in plan.asOf..plan.horizon }
            .groupBy { it.date }.entries.sortedBy { it.key }.map { (date, moves) ->
                var low = balance
                // При неизвестном порядке берём консервативную оценку для снятия.
                for (move in moves.sortedWith(compareBy({ it.rank }, { it.amount.v }))) {
                    balance += move.amount.v
                    low = minOf(low, balance)
                }
                floor = minOf(floor, low)
                if (gap == null && low < a.reserve.v) gap = FinanceRisk(a.id, date, Kop(a.reserve.v - low))
                AccountDay(date, Kop(moves.sumOf { it.amount.v.coerceAtLeast(0L) }),
                    Kop(-moves.sumOf { it.amount.v.coerceAtMost(0L) }), Kop(balance), Kop(low))
            }
        val pending = tips.filter { !it.unfunded && it.incomeAccount.v == a.id.value &&
            it.incomeDate in plan.asOf..plan.horizon }.sumOf { it.amount.v }
        val free = if (!complete || availableOwn == null) null else
            Kop(minOf(availableOwn.v, floor - a.reserve.v - pending).coerceAtLeast(0L))
        AccountCalendar(a, days, Kop(floor), Kop(pending), free, gap)
    }
    return rows.sortedBy { it.firstGap?.date ?: plan.horizon.plusDays(1) }
}
