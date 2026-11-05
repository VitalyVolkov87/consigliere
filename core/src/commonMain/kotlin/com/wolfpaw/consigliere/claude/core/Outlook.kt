package com.wolfpaw.consigliere.claude.core

/** Кредит на сегодня и когда он закроется — с досрочкой и без неё. null — не закроется до конца горизонта. */
data class LoanOutlook(val loan: Loan, val closes: Date?, val closesWithout: Date?)

/** Долги целиком: сколько, когда закроются, что даёт досрочка. */
data class DebtOutlook(
    val total: Money,
    val loans: List<LoanOutlook>,
    /** Когда закроется последний кредит стратегии — по плану и без досрочки. */
    val strategyDone: Date?,
    val strategyDoneWithout: Date?,
    /** Сколько процентов досрочка сбережёт до конца горизонта. */
    val interestSaved: Money,
    val nextPrepay: PlanEvent?,
) {
    val hasStrategy: Boolean get() = loans.any { it.loan.strategyOrder != null }
}

object DebtOutlooks {
    /**
     * Сравнение плана с досрочкой и того же профиля без неё.
     * Сбережённые проценты = (выплачено без досрочки + долг в конце) − (выплачено по плану + долг в конце):
     * исходный долг одинаков, разница — только проценты.
     */
    fun build(profile: Profile, plan: Plan): DebtOutlook {
        val horizon = plan.periods.lastOrNull()?.period?.end ?: plan.today
        val without = Schedule(profile.copy(strategy = null)).run(plan.today.plusDays(1), horizon)

        val loanEvents = plan.periods.flatMap { it.events }
            .filter { it.loanId != null && (it.kind == EventKind.LOAN_PAYMENT || it.kind == EventKind.PREPAY) }
        val paidWith = loanEvents.sumOf { it.amount.minor } + (plan.periods.lastOrNull()?.debtEnd?.minor ?: 0L)
        val paidWithout = without.events.filter { it.kind == EventKind.LOAN_PAYMENT }.sumOf { it.amount.minor } +
            without.loanBalances.values.sum()

        val active = profile.loans.filter { !it.balance.isZero }
        val strategy = active.filter { it.strategyOrder != null }
        fun lastOf(closings: Map<String, Date>): Date? =
            if (strategy.isEmpty() || strategy.any { it.id !in closings }) null else strategy.maxOf { closings.getValue(it.id) }

        return DebtOutlook(
            total = Money(active.sumOf { it.balance.minor }),
            loans = active
                .sortedWith(compareBy<Loan>({ it.strategyOrder ?: Int.MAX_VALUE }, { -it.annualRateBp }))
                .map { LoanOutlook(it, plan.loanClosings[it.id], without.closings[it.id]) },
            strategyDone = lastOf(plan.loanClosings),
            strategyDoneWithout = lastOf(without.closings),
            interestSaved = Money(maxOf(paidWithout - paidWith, 0L)),
            nextPrepay = plan.periods.asSequence().flatMap { it.events }.firstOrNull { it.kind == EventKind.PREPAY },
        )
    }
}
