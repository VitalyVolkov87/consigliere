package com.wolfpaw.consigliere.claude.core

import com.wolfpaw.consigliere.claude.core.store.Budget

/**
 * Прошедшие периоды — из учёта, в том же виде, что строки плана: на начало, доход, кредиты, платежи, досрочка,
 * траты по плану, накопления, на жизнь (записанное и выведенное сверкой), на конец, долг.
 *
 * Остатки на границах — свободные деньги бюджета по учёту (без отложенного на цели). Если движения не сходятся
 * с остатками (сверка отнесла разницу к другому периоду, неразобранный доход по 9В), расхождение показывается
 * в доходе (больше денег) или в тратах на жизнь (меньше денег) — строка всегда сходится: начало + движения = конец.
 */
object History {
    fun periods(budget: Budget, now: Moment, state: LedgerState, current: Period): List<PlanPeriod> {
        val profile = budget.profile
        val policy = profile.periodPolicy
        val first = Periods.containing(budget.opening.date, policy)
        if (first >= current) return emptyList()
        val budgetIds = profile.accounts.filter { it.inBudget }.map { it.id }.toSet()
        val ledger = Ledger(profile, budget.opening, budget.openingBalances, budget.facts)
        val goalStart = profile.goals.associate { g -> g.id to g.ops.filter { it.date <= budget.opening.date }.sumOf { it.amount.minor } }
        val lastPast = current.start.minusDays(1)
        val sim = if (lastPast > budget.opening.date) Schedule(profile).run(budget.opening.date.plusDays(1), lastPast, goalStart = goalStart) else null
        val debtAtOpening = profile.loans.filter { it.issue == null || it.issue <= budget.opening.date }.sumOf { it.balance.minor }

        val result = mutableListOf<PlanPeriod>()
        var p = first
        var startCash = ledger.stateAt(budget.opening).budgetCash(profile).minor
        while (p < current) {
            val end = Moment(p.end, 24 * 60 - 1)
            val endCash = ledger.stateAt(end).budgetCash(profile).minor
            val from = if (p == first) budget.opening.date.plusDays(1) else p.start
            val events = state.scheduled.filter { it.date >= from && it.date <= p.end }
            fun sum(vararg kinds: EventKind) = events.filter { it.kind in kinds }.sumOf { -it.delta(budgetIds) }
            val facts = budget.facts.filter { it.at > budget.opening && it.at <= end && it.at.date >= p.start }
            val receipts = facts.filterIsInstance<Receipt>().filter { it.account in budgetIds }.sumOf { it.amount.minor }
            val planned = facts.filterIsInstance<Spending>().filter { it.planned && it.account in budgetIds }.sumOf { it.amount.minor }
            val toSavings = facts.filterIsInstance<Transfer>().sumOf { t ->
                (if (t.from in budgetIds) t.amount.minor else 0L) - (if (t.to in budgetIds) t.amount.minor else 0L)
            }
            var income = events.filter { it.kind == EventKind.INCOME || it.kind == EventKind.LOAN_RECEIVED }.sumOf { it.delta(budgetIds) } + receipts
            val loans = sum(EventKind.LOAN_PAYMENT)
            val bills = sum(EventKind.BILL)
            val prepay = sum(EventKind.PREPAY)
            val plannedTotal = sum(EventKind.PLANNED) + planned
            val savings = sum(EventKind.SAVING, EventKind.GOAL, EventKind.TRANSFER) + toSavings
            var living = state.consumptionIn(p).total.minor
            val residual = endCash - (startCash + income - loans - bills - prepay - plannedTotal - savings - living)
            if (residual > 0) income += residual else living -= residual
            result += PlanPeriod(
                period = p, start = Money(startCash), income = Money(income), loanPayments = Money(loans), bills = Money(bills),
                prepay = Money(prepay), planned = Money(plannedTotal), savings = Money(savings), living = Money(living), end = Money(endCash),
                minimum = Money(minOf(startCash, endCash)), minimumDate = p.end,
                debtEnd = Money(sim?.debtAt(p.end) ?: debtAtOpening),
                isCurrent = false, isBindingPoint = false, livingManual = false, events = events, isPast = true,
            )
            startCash = endCash
            p = Periods.containing(p.end.plusDays(1), policy)
        }
        return result
    }
}
