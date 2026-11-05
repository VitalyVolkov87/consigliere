package com.wolfpaw.consigliere.claude.core

/** Совет перевести деньги между счетами бюджета, чтобы платёж прошёл. */
data class TransferAdvice(
    val date: Date,
    val from: String,
    val to: String,
    val amount: Money,
    /** Ради каких платежей перевод: даты и названия. */
    val reasons: List<PlanEvent>,
)

/** Один день по счетам: события и остатки после них. Деньги на жизнь периода отложены с его начала. */
data class AccountDay(val date: Date, val events: List<PlanEvent>, val transfers: List<TransferAdvice>, val balances: Map<String, Money>)

data class Liquidity(val days: List<AccountDay>, val advice: List<TransferAdvice>, val minimum: Map<String, Pair<Money, Date>>)

/**
 * Остатки каждого счёта по дням и советы о переводах.
 * Общая сумма может сходиться, а отдельный счёт — уходить в минус в день платежа.
 * Тогда предлагается перевод с другого счёта бюджета — в день последнего поступления перед платежом или сегодня.
 *
 * Траты на жизнь ведутся со счёта [livingAccount]; деньги периода считаются отложенными с его начала.
 */
object LiquidityPlanner {
    fun build(profile: Profile, plan: Plan, balancesToday: Map<String, Money>, livingAccount: String, until: Date): Liquidity {
        val budget = profile.accounts.filter { it.inBudget }.map { it.id }
        val bal = budget.associateWith { balancesToday[it]?.minor ?: 0L }.toMutableMap()
        val periods = plan.periods.filter { it.period.start <= until }
        val events = periods.flatMap { it.events }.filter { it.date <= until }
        val incomeDates = events.filter { it.kind == EventKind.INCOME }.map { it.date }.distinct().sorted()

        // Первый проход: остатки без переводов; при минусе — перевод, и проход повторяется.
        val advice = mutableListOf<TransferAdvice>()
        repeat(32) {
            val result = walk(plan.today, periods, events, bal, budget, livingAccount, advice, until)
            val shortage = result.second ?: return finish(result.first, advice, budget)
            val (date, account, deficit, event) = shortage
            val transferDay = incomeDates.lastOrNull { it <= date && it > plan.today } ?: plan.today
            val dayBalances = balancesOn(result.first, transferDay, bal)
            val source = budget.filter { it != account }.maxByOrNull { dayBalances[it] ?: 0L } ?: return finish(result.first, advice, budget)
            val existing = advice.indexOfFirst { it.date == transferDay && it.from == source && it.to == account }
            if (existing >= 0) {
                val a = advice[existing]
                advice[existing] = a.copy(amount = a.amount + Money(deficit), reasons = a.reasons + listOfNotNull(event))
            } else {
                advice += TransferAdvice(transferDay, source, account, Money(deficit), listOfNotNull(event))
            }
        }
        return finish(walk(plan.today, periods, events, bal, budget, livingAccount, advice, until).first, advice, budget)
    }

    private data class Shortage(val date: Date, val account: String, val deficit: Long, val event: PlanEvent?)

    private fun walk(
        today: Date, periods: List<PlanPeriod>, events: List<PlanEvent>, start: Map<String, Long>, budget: List<String>,
        livingAccount: String, advice: List<TransferAdvice>, until: Date,
    ): Pair<List<AccountDay>, Shortage?> {
        val b = start.toMutableMap()
        val days = mutableListOf<AccountDay>()
        val byDate = events.groupBy { it.date }
        for (day in today..until) {
            val todays = byDate[day].orEmpty()
            val transfers = advice.filter { it.date == day }
            // Начало периода: его деньги на жизнь откладываются на счёте трат.
            periods.firstOrNull { it.period.start == day || (it.isCurrent && day == today) }?.let {
                b[livingAccount] = (b[livingAccount] ?: 0L) - it.living.minor
            }
            for (t in transfers) { b[t.from] = b.getValue(t.from) - t.amount.minor; b[t.to] = b.getValue(t.to) + t.amount.minor }
            for (e in todays) for ((acc, v) in e.moves()) if (acc in b) b[acc] = b.getValue(acc) + v
            days += AccountDay(day, todays, transfers, b.mapValues { Money(it.value) })
            val bad = budget.firstOrNull { (b[it] ?: 0L) < 0 }
            if (bad != null) {
                val cause = todays.lastOrNull { it.account == bad && it.kind != EventKind.INCOME && it.kind != EventKind.LOAN_RECEIVED }
                return days to Shortage(day, bad, -b.getValue(bad), cause)
            }
        }
        return days to null
    }

    private fun balancesOn(days: List<AccountDay>, date: Date, fallback: Map<String, Long>): Map<String, Long> =
        days.lastOrNull { it.date <= date }?.balances?.mapValues { it.value.minor } ?: fallback

    private fun finish(days: List<AccountDay>, advice: List<TransferAdvice>, budget: List<String>): Liquidity {
        val minimum = budget.associateWith { acc ->
            val d = days.minByOrNull { it.balances[acc]?.minor ?: 0L }
            (d?.balances?.get(acc) ?: Money.zero()) to (d?.date ?: days.firstOrNull()?.date ?: Date.ofEpochDay(0))
        }
        return Liquidity(days, advice.toList(), minimum)
    }
}
