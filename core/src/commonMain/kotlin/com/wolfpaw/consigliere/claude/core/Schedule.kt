package com.wolfpaw.consigliere.claude.core

/** Результат прогона расписания. */
class Simulation internal constructor(
    val events: List<PlanEvent>,
    /** Дата закрытия каждого кредита, закрытого в прогоне. */
    val closings: Map<String, Date>,
    /** Остатки долгов после прогона. */
    val loanBalances: Map<String, Long>,
    /** Полная досрочка по стратегии в каждом месяце — до уменьшения из-за нехватки. */
    val plannedPrepay: Map<YearMonth, Long>,
    private val debtLog: List<Pair<Date, Long>>,
    private val initialDebt: Long,
) {
    /** Общий долг на конец дня [date]. */
    fun debtAt(date: Date): Long = debtLog.lastOrNull { it.first <= date }?.second ?: initialDebt
}

/**
 * Расписание: регулярные доходы и платежи, кредиты по графику, досрочка снежным комом.
 * Плановая операция в свою дату считается исполненной (решение Виталия). Используется и планом, и учётом прошлого.
 *
 * Порядок внутри дня: доходы и платежи, затем платежи по кредитам, затем досрочка.
 */
class Schedule(private val profile: Profile) {

    /** События и графики кредитов день за днём с [from] по [to] включительно. [cuts] — уменьшение досрочки по месяцам. */
    fun run(from: Date, to: Date, cuts: Map<YearMonth, Long> = emptyMap()): Simulation {
        val events = mutableListOf<PlanEvent>()
        val balances = profile.loans.associate { it.id to it.balance.minor }.toMutableMap()
        val closings = mutableMapOf<String, Date>()
        val debtLog = mutableListOf<Pair<Date, Long>>()
        val planned = mutableMapOf<YearMonth, Long>()
        val strategyLoans = profile.loans.filter { it.strategyOrder != null }.sortedBy { it.strategyOrder }
        var strategyDone = false
        val initialDebt = balances.values.sum()

        for (day in from..to) {
            val ym = day.yearMonth
            for (r in profile.recurring) if (r.dateIn(ym) == day) events += PlanEvent(day, r.kind.event(), r.amount, r.account, r.name)
            for (o in profile.oneOffs) if (o.date == day) events += PlanEvent(day, o.kind.event(), o.amount, o.account, o.name)
            var debtChanged = false
            for (loan in profile.loans) {
                val bal = balances.getValue(loan.id)
                if (bal == 0L || !loan.activeOn(day) || ym.atDayClamped(loan.paymentDay) != day) continue
                val due = bal + interest(bal, loan.annualRateBp)
                val pay = minOf(loan.payment.minor, due)
                balances[loan.id] = due - pay
                events += PlanEvent(day, EventKind.LOAN_PAYMENT, Money(pay), loan.account, loan.name, loan.id)
                if (due == pay) closings[loan.id] = day
                debtChanged = true
            }
            val s = profile.strategyOn(day)
            val active = strategyLoans.filter { it.activeOn(day) }
            if (s != null && active.isNotEmpty() && ym.atDayClamped(s.prepayDay) == day) {
                if (!strategyDone) {
                    val freed = active.filter { balances.getValue(it.id) == 0L }.sumOf { it.payment.minor }
                    val full = profile.prepayOverrides[ym]?.minor ?: (s.monthly.minor + freed)
                    planned[ym] = full
                    var budget = maxOf(full - (cuts[ym] ?: 0L), 0L)
                    for (loan in active) {
                        val bal = balances.getValue(loan.id)
                        if (bal == 0L || budget <= 0L) continue
                        val p = minOf(budget, bal)
                        balances[loan.id] = bal - p
                        budget -= p
                        events += PlanEvent(day, EventKind.PREPAY, Money(p), s.account, loan.name, loan.id)
                        if (bal == p) closings[loan.id] = day
                        debtChanged = true
                    }
                    if (active.all { balances.getValue(it.id) == 0L }) {
                        strategyDone = true
                        if (budget > 0 && s.afterDone == AfterStrategy.SAVE) events += saving(day, budget, s)
                    }
                } else if (s.afterDone == AfterStrategy.SAVE) {
                    events += saving(day, s.monthly.minor + active.sumOf { it.payment.minor }, s)
                }
            }
            if (debtChanged) debtLog += day to balances.values.sum()
        }
        return Simulation(events, closings, balances.toMap(), planned, debtLog, initialDebt)
    }

    private fun saving(day: Date, amount: Long, s: Strategy) =
        PlanEvent(day, EventKind.SAVING, Money(amount), s.account, "Накопления", toAccount = s.savingsAccount)

    private fun FlowKind.event(): EventKind = when (this) {
        FlowKind.INCOME -> EventKind.INCOME
        FlowKind.BILL -> EventKind.BILL
        FlowKind.SAVING -> EventKind.SAVING
    }

    companion object {
        /** Проценты за месяц: остаток × ставка / 12, с округлением до копейки по правилам арифметики. */
        fun interest(balance: Long, annualRateBp: Int): Long {
            val den = 120_000L
            return (balance * annualRateBp + den / 2) / den
        }
    }
}
