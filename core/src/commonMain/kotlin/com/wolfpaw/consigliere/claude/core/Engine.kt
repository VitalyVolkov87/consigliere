package com.wolfpaw.consigliere.claude.core

import com.wolfpaw.consigliere.claude.core.store.Budget

/** Всё, что показывают экраны, — одним расчётом на момент [now]. */
data class Overview(
    val now: Moment,
    val profile: Profile,
    val ledger: LedgerState,
    val current: Period,
    val allocated: Money,
    val consumed: Consumption,
    val plan: Plan,
    val liquidity: Liquidity,
    val debts: DebtOutlook,
    /** Сумму текущего периода ещё не закрепили: приложение закрепляет её командой. */
    val toLock: Pair<Date, Money>?,
) {
    /** Осталось на жизнь в текущем периоде; отрицательное — перерасход. */
    val remaining: Money get() = allocated - consumed.total
    val budgetCash: Money get() = ledger.budgetCash(profile)
}

/**
 * Точка входа для интерфейса: учёт, план и счета одного профиля.
 * Профиль хранится на дату начала учёта; к сегодняшнему дню кредиты «докручиваются» по расписанию.
 */
class Engine(private val budget: Budget) {

    fun compute(now: Moment, years: Int = 15, livingAccount: String? = null): Overview {
        val today = now.date
        val ledger = Ledger(budget.profile, budget.opening, budget.openingBalances, budget.facts).stateAt(now)
        val profile = rolledTo(today)
        val current = Periods.containing(today, profile.periodPolicy)
        val consumed = ledger.consumptionIn(current).let {
            if (budget.opening.date in current) it.copy(recorded = it.recorded + budget.openingSpent) else it
        }
        val horizon = today.yearMonth.plusMonths(years * 12)
        val locked = budget.locked[current.start]
        val allocated = locked ?: openingAllocation(current, horizon)
        val situation = Situation(
            today = today,
            balances = ledger.balances,
            currentPeriodAllocated = allocated,
            currentPeriodRemaining = allocated - consumed.total,
        )
        val plan = Planner(profile).plan(situation, horizon)
        val spendFrom = livingAccount ?: profile.accounts.first { it.inBudget }.id
        val liquidity = LiquidityPlanner.build(profile, plan, ledger.balances, spendFrom,
            plan.periods.drop(1).take(2).lastOrNull()?.period?.end ?: current.end)
        return Overview(now, profile, ledger, current, allocated, consumed, plan, liquidity,
            debts = DebtOutlooks.build(profile, plan),
            toLock = if (locked == null) current.start to allocated else null)
    }

    /**
     * Профиль с остатками кредитов на конец дня [date]: платежи и досрочка по расписанию считаются исполненными.
     * Закончившиеся версии кредитов убираются, будущие (начнутся завтра) остаются как есть.
     */
    fun rolledTo(date: Date): Profile {
        if (date <= budget.opening.date) return budget.profile
        val sim = Schedule(budget.profile).run(budget.opening.date.plusDays(1), date)
        return budget.profile.copy(loans = budget.profile.loans
            .filter { it.until == null || it.until > date }
            .map { loan ->
                val started = loan.from == null || loan.from <= date
                if (started) loan.copy(balance = Money(sim.loanBalances.getValue(loan.id)), from = null) else loan
            })
    }

    /**
     * Сумма на жизнь периода, который ещё не закреплён: план накануне его начала, по деньгам на тот момент.
     * Если учёт начался внутри периода, берётся доля периода по первой ступеньке плана на начало учёта.
     */
    private fun openingAllocation(period: Period, horizon: YearMonth): Money {
        if (budget.opening.date < period.start) {
            val at = Moment(period.start.minusDays(1), 24 * 60 - 1)
            val ledger = Ledger(budget.profile, budget.opening, budget.openingBalances, budget.facts).stateAt(at)
            val plan = Planner(rolledTo(at.date)).plan(Situation(at.date, ledger.balances, Money.zero(), Money.zero()), horizon)
            return plan.periods.first { it.period == period }.living
        }
        val ledger = Ledger(budget.profile, budget.opening, budget.openingBalances, budget.facts).stateAt(budget.opening)
        val plan = Planner(budget.profile).plan(Situation(budget.opening.date, ledger.balances, Money.zero(), Money.zero()), horizon)
        val level = plan.segments.firstOrNull()?.monthlyLiving ?: Money.zero()
        return Money(floorDiv(level.minor * period.weight, Weights.DENOMINATOR))
    }
}
