package com.wolfpaw.consigliere.claude.core

import com.wolfpaw.consigliere.claude.core.income.Salary
import kotlin.math.ceil
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToLong

/** Состояние кредита на конец расчёта: для «докрутки» профиля к сегодняшнему дню. */
data class LoanState(val balance: Long, val payment: Long, val base: Long, val issued: Boolean)

/** Результат расчёта по расписанию: события, закрытия кредитов, долг по дням. */
class Simulation internal constructor(
    val events: List<PlanEvent>,
    /** Дата последнего платежа или досрочки, закрывшей кредит. */
    val closings: Map<String, Date>,
    /** Остатки кредитов на конец расчёта. */
    val loanBalances: Map<String, Long>,
    val loanStates: Map<String, LoanState>,
    /** Досрочка месяца по стратегии до уменьшения из-за нехватки. */
    val plannedPrepay: Map<YearMonth, Long>,
    /** Кредиты, где платёж не покрывает проценты. */
    val underpaid: Set<String>,
    /** Проценты за весь расчёт по кредитам. */
    val interest: Map<String, Long>,
    private val debtLog: List<Pair<Date, Long>>,
    private val initialDebt: Long,
    /** Накоплено на цели на конец расчёта. */
    val goalTotals: Map<String, Long>,
) {
    fun debtAt(date: Date): Long = debtLog.lastOrNull { it.first <= date }?.second ?: initialDebt
}

/**
 * Всё, что произойдёт по расписанию: зарплата, регулярные доходы и платежи, кредиты, досрочка, цели, накопления.
 * Плановое в свою дату считается исполненным. Проценты по кредиту — по дням, если так задано (как в банках).
 */
class Schedule(private val profile: Profile) {

    private class LoanRun(val loan: Loan) {
        var bal = 0L
        var payment = 0L
        var base = 0L
        var accrued = 0.0
        var issued = false
        var interestTotal = 0L
    }

    /**
     * События с [from] по [to] включительно. Остатки кредитов и цели — на день перед [from].
     * [cuts] — уменьшение досрочки по месяцам. [goalStart] — накоплено на цели к началу расчёта.
     */
    fun run(from: Date, to: Date, cuts: Map<YearMonth, Long> = emptyMap(), goalStart: Map<String, Long> = emptyMap()): Simulation {
        val events = mutableListOf<PlanEvent>()
        val closings = mutableMapOf<String, Date>()
        val debtLog = mutableListOf<Pair<Date, Long>>()
        val planned = mutableMapOf<YearMonth, Long>()
        val underpaid = mutableSetOf<String>()
        val budget = profile.budgetIds

        val runs = profile.loans.map { l ->
            LoanRun(l).apply {
                issued = l.issue == null || l.issue < from
                bal = if (issued) l.balance.minor else 0L
                payment = l.payment.minor
                base = l.basePayment?.minor ?: l.payment.minor
                // Проценты с прошлого дня платежа до начала расчёта — по тому же долгу.
                if (issued && l.dailyInterest && bal > 0) {
                    val prev = previousPayday(l, from.minusDays(1))
                    var d = prev.plusDays(1)
                    while (d < from) { accrued += dailyInterest(bal, l.rateOn(d), d); d = d.plusDays(1) }
                }
            }
        }
        val byId = runs.associateBy { it.loan.id }
        fun totalDebt() = runs.sumOf { it.bal }
        val initialDebt = totalDebt()
        val strategyLoans = runs.filter { it.loan.strategyOrder != null }.sortedBy { it.loan.strategyOrder }
        var strategyDone = false
        val carry = mutableMapOf<String, Long>()

        val salaryPays = salaryPayments(from, to)
        val goals = GoalPlanner(profile, goalStart)
        val savingsMonthly = mutableMapOf<YearMonth, MutableList<PlanEvent>>()

        for (day in from..to) {
            val ym = day.yearMonth
            var debtChanged = false

            salaryPays[day]?.forEach { p ->
                events += PlanEvent(day, EventKind.INCOME, p.amount, p.account, p.title, refId = p.profileId, salary = p.kind)
            }
            for (r in profile.recurring) if (r.dateIn(ym) == day) events += r.event(day)
            for (o in profile.oneOffs) if (o.date == day) events += PlanEvent(day, o.kind.event(), o.amount, o.account, o.name, refId = o.id)

            // Кредиты: выдача, начисление процентов, платёж, поправка долга.
            for (lr in runs) {
                val l = lr.loan
                if (!lr.issued && l.issue != null && day >= l.issue) {
                    lr.issued = true
                    lr.bal = l.balance.minor
                    debtChanged = true
                    if (l.receiveTo != null) events += PlanEvent(day, EventKind.LOAN_RECEIVED, l.balance, l.receiveTo, "Получен кредит: ${l.name}", loanId = l.id)
                }
                if (!lr.issued || (l.closedAt != null && day > l.closedAt)) continue
                val rate = l.rateOn(day)
                // Новые условия с этого дня: ставка меняется — аннуитет пересчитывается на оставшийся срок.
                l.terms.firstOrNull { it.from == day }?.let { t ->
                    val prevRate = l.rateOn(day.minusDays(1))
                    when {
                        t.payment != null -> { lr.payment = t.payment.minor; lr.base = t.payment.minor }
                        t.rateBp != null && t.rateBp != prevRate && l.payType == PaymentType.ANNUITY && lr.bal > 0 -> {
                            val n = nper(lr.bal, prevRate, lr.payment)
                            lr.payment = annuity(lr.bal, t.rateBp, n)
                            lr.base = lr.payment
                        }
                    }
                }
                if (lr.bal > 0 && l.dailyInterest) lr.accrued += dailyInterest(lr.bal, rate, day)
                val payDay = ym.atDayClamped(l.dayOn(day))
                if (lr.bal > 0 && payDay == day) {
                    val interest = if (l.dailyInterest) lr.accrued.roundToLong() else interest(lr.bal, rate)
                    lr.accrued = 0.0
                    lr.interestTotal += interest
                    val due = lr.bal + interest
                    val pay = when {
                        ym in l.skips -> 0L
                        l.payType == PaymentType.DIFF -> minOf(lr.payment + interest, due)
                        else -> minOf(lr.payment, due)
                    }
                    if (pay in 1 until interest && ym !in l.skips) underpaid += l.id
                    lr.bal = due - pay
                    if (pay > 0) events += PlanEvent(day, EventKind.LOAN_PAYMENT, Money(pay), l.accountOn(day), l.name, loanId = l.id)
                    if (lr.bal == 0L) closings[l.id] = day
                    debtChanged = true
                }
                l.corrections.firstOrNull { it.date == day }?.let { c ->
                    lr.bal = c.balance.minor
                    if (lr.bal == 0L) closings[l.id] = day
                    debtChanged = true
                }
            }

            // Разовые досрочки.
            for (x in profile.extraPrepays) {
                if (x.date != day) continue
                val lr = byId[x.loanId] ?: continue
                if (!lr.issued || lr.bal == 0L) continue
                val take = minOf(x.amount.minor, lr.bal)
                prepay(lr, take, x.reduce, day)
                events += PlanEvent(day, EventKind.PREPAY, Money(take), x.account, lr.loan.name, loanId = lr.loan.id, refId = x.id)
                if (lr.bal == 0L) closings[lr.loan.id] = day
                debtChanged = true
            }

            // Снежный ком: в день досрочки — сумма стратегии плюс освободившиеся платежи.
            val s = profile.strategyOn(day)
            val active = strategyLoans.filter { it.issued && it.loan.activeOn(day) }
            val started = s != null && (s.startMonth == null || ym >= s.startMonth)
            if (s != null && started && active.isNotEmpty() && ym.atDayClamped(s.prepayDay) == day) {
                val freed = active.sumOf { (it.base - (if (it.bal == 0L) 0L else it.payment)).coerceAtLeast(0L) }
                if (!strategyDone) {
                    val full = profile.prepayOverrides[ym]?.minor ?: (s.monthly.minor + freed)
                    planned[ym] = full
                    var budgetLeft = maxOf(full - (cuts[ym] ?: 0L), 0L)
                    for (lr in active) {
                        if (lr.bal == 0L || budgetLeft <= 0L) continue
                        val avail = budgetLeft + (carry[lr.loan.id] ?: 0L)
                        val p = minOf(avail, lr.bal)
                        if (p < lr.loan.minPrepay.minor && p < lr.bal) {
                            carry[lr.loan.id] = avail
                            budgetLeft = 0L
                            continue
                        }
                        carry.remove(lr.loan.id)
                        prepay(lr, p, lr.loan.reduce, day)
                        budgetLeft = avail - p
                        events += PlanEvent(day, EventKind.PREPAY, Money(p), s.account, lr.loan.name, loanId = lr.loan.id)
                        if (lr.bal == 0L) closings[lr.loan.id] = day
                        debtChanged = true
                    }
                    if (active.all { it.bal == 0L }) {
                        strategyDone = true
                        if (budgetLeft > 0 && s.afterDone == AfterStrategy.SAVE) events += saving(day, budgetLeft, s)
                    }
                } else if (s.afterDone == AfterStrategy.SAVE) {
                    events += saving(day, s.monthly.minor + active.sumOf { it.base }, s)
                }
            }

            goals.contributions(day)?.let { events += it }
            if (debtChanged) debtLog += day to totalDebt()

            // Накопления: в конце месяца — когда известны доход и расходы месяца.
            if (day == ym.last || day == to) {
                profile.savingsEvent(ym, events, budget)?.let { e -> if (e.date in from..to) savingsMonthly.getOrPut(ym) { mutableListOf() } += e }
            }
        }
        savingsMonthly.values.forEach { events += it }
        events.sortWith(compareBy({ it.date }, { it.kind.order }))
        return Simulation(
            events, closings, runs.associate { it.loan.id to it.bal },
            runs.associate { it.loan.id to LoanState(it.bal, it.payment, it.base, it.issued) },
            planned, underpaid, runs.associate { it.loan.id to it.interestTotal }, debtLog, initialDebt, goals.totals(),
        )
    }

    /** Досрочка уменьшает долг; «уменьшить платёж» — аннуитет на тот же оставшийся срок. */
    private fun prepay(lr: LoanRun, amount: Long, mode: ReduceMode, day: Date) {
        val before = lr.bal
        lr.bal -= amount
        if (lr.bal <= 0L) { lr.bal = 0L; return }
        if (mode == ReduceMode.PAYMENT) {
            val rate = lr.loan.rateOn(day)
            if (lr.loan.payType == PaymentType.DIFF) {
                val n = ceil(before.toDouble() / lr.payment.coerceAtLeast(1)).toInt().coerceAtLeast(1)
                lr.payment = ceil(lr.bal.toDouble() / n).toLong()
            } else {
                lr.payment = annuity(lr.bal, rate, nper(before, rate, lr.payment))
            }
        }
    }

    private fun saving(day: Date, amount: Long, s: Strategy) =
        PlanEvent(day, EventKind.SAVING, Money(amount), s.account, "В накопления", toAccount = s.savingsAccount)

    /** Выплаты зарплаты по дням: расчёт с начала налогового года, чтобы шкала налога была верной. */
    private fun salaryPayments(from: Date, to: Date): Map<Date, List<com.wolfpaw.consigliere.claude.core.income.SalaryPayment>> {
        if (profile.salaries.isEmpty()) return emptyMap()
        val single = profile.salaries.size == 1
        return profile.salaries.flatMap { p ->
            Salary.calc(p, profile.absences, profile.calendar, from.yearMonth, to.yearMonth, single, profile.tax).second
        }.filter { it.date >= from && it.date <= to }.groupBy { it.date }
    }

    companion object {
        /** Проценты за месяц: остаток × ставка / 12, с округлением до копейки. */
        fun interest(balance: Long, annualRateBp: Int): Long {
            val den = 120_000L
            return (balance * annualRateBp + den / 2) / den
        }

        /** Проценты за день: остаток × ставка / дней в году. */
        fun dailyInterest(balance: Long, annualRateBp: Int, day: Date): Double =
            balance.toDouble() * annualRateBp / 10_000.0 / (if (isLeap(day.year)) 366 else 365)

        fun isLeap(y: Int) = (y % 4 == 0 && y % 100 != 0) || y % 400 == 0

        /** Последний день платежа не позже [d]. */
        fun previousPayday(l: Loan, d: Date): Date {
            val ym = d.yearMonth
            val thisMonth = ym.atDayClamped(l.dayOn(d))
            return if (thisMonth <= d) thisMonth else ym.plusMonths(-1).atDayClamped(l.dayOn(d))
        }

        /** Сколько месяцев платить аннуитетом [payment] при долге [balance]. */
        fun nper(balance: Long, rateBp: Int, payment: Long): Int {
            if (balance <= 0) return 0
            if (payment <= 0) return 600
            val i = rateBp / 120_000.0
            if (i == 0.0) return ceil(balance.toDouble() / payment).toInt()
            if (payment <= balance * i) return 600
            return ceil(-ln(1 - i * balance / payment) / ln(1 + i) - 1e-9).toInt().coerceIn(1, 600)
        }

        /** Аннуитетный платёж на [n] месяцев. */
        fun annuity(balance: Long, rateBp: Int, n: Int): Long {
            val i = rateBp / 120_000.0
            if (n <= 1) return (balance * (1 + i)).roundToLong()
            if (i == 0.0) return ceil(balance.toDouble() / n).toLong()
            return ceil(balance * i / (1 - (1 + i).pow(-n))).toLong()
        }
    }
}

private fun Recurring.event(day: Date): PlanEvent = when (kind) {
    FlowKind.INCOME -> PlanEvent(day, EventKind.INCOME, effective, account, name, refId = id)
    FlowKind.BILL -> PlanEvent(day, EventKind.BILL, effective, account, name, refId = id)
    FlowKind.SAVING -> PlanEvent(day, EventKind.SAVING, effective, account, name, toAccount = toAccount, refId = id)
    FlowKind.TRANSFER -> PlanEvent(day, EventKind.TRANSFER, effective, account, name, toAccount = toAccount, refId = id)
}

private fun FlowKind.event(): EventKind = when (this) {
    FlowKind.INCOME -> EventKind.INCOME
    FlowKind.BILL -> EventKind.BILL
    FlowKind.SAVING -> EventKind.SAVING
    FlowKind.TRANSFER -> EventKind.TRANSFER
}

/**
 * Взнос в накопления за месяц по выбранному способу. Считается в конце месяца по его событиям:
 * доход — поступления на счета бюджета, свободные деньги — доход минус все обязательные расходы месяца.
 */
private fun Profile.savingsEvent(ym: YearMonth, events: List<PlanEvent>, budget: Set<String>): PlanEvent? {
    val s = savings
    if (s.mode == SaveMode.NONE || s.mode == SaveMode.AFTER_DEBTS) return null
    if (s.from != null && ym < s.from) return null
    val month = events.filter { it.date.yearMonth == ym }
    val income = month.filter { it.kind == EventKind.INCOME && it.account in budget }.sumOf { it.amount.minor }
    val amount = when (s.mode) {
        SaveMode.FIXED -> s.fixed.minor
        SaveMode.PCT_INCOME -> income * s.pctBp / 10_000
        SaveMode.PCT_FREE -> (month.sumOf { it.delta(budget) }).coerceAtLeast(0L) * s.pctBp / 10_000
        else -> 0L
    }
    if (amount <= 0) return null
    val to = s.account?.takeIf { it !in budget }
    return PlanEvent(ym.atDayClamped(s.day), EventKind.SAVING, Money(amount), budget.first(), "В накопления", toAccount = to)
}

/**
 * Взносы на цели: каждый месяц [Goal.monthly] или столько, чтобы успеть к сроку, пока цель не набрана.
 * Деньги цели на счёте бюджета «отложены»: остаются на счёте, но в «на жизнь» не входят.
 */
internal class GoalPlanner(private val profile: Profile, start: Map<String, Long>) {
    private val acc = profile.goals.associate { g -> g.id to (start[g.id] ?: 0L) }.toMutableMap()

    fun totals(): Map<String, Long> = acc.toMap()

    fun contributions(day: Date): List<PlanEvent>? {
        var out: MutableList<PlanEvent>? = null
        for (g in profile.goals) {
            if (g.closed) continue
            for (op in g.ops) if (op.date == day) acc[g.id] = (acc[g.id] ?: 0L) + op.amount.minor
            val ym = day.yearMonth
            val payDay = ym.atDayClamped(if (g.day > 0) g.day else profile.strategy?.prepayDay ?: 26)
            if (payDay != day) continue
            if (g.from != null && ym < g.from) continue
            val have = acc[g.id] ?: 0L
            if (g.target.minor > 0 && have >= g.target.minor) continue
            val need = if (g.deadline != null && g.target.minor > 0) {
                if (ym > g.deadline) 0L
                else {
                    val left = (g.deadline.year * 12 + g.deadline.month) - (ym.year * 12 + ym.month) + 1
                    ceil((g.target.minor - have).toDouble() / left).toLong()
                }
            } else g.monthly.minor - g.ops.filter { it.date.yearMonth == ym && it.amount.minor > 0 }.sumOf { it.amount.minor }
            if (need <= 0) continue
            val add = if (g.target.minor > 0) minOf(need, g.target.minor - have) else need
            if (add <= 0) continue
            acc[g.id] = have + add
            val to = g.account.takeIf { !profile.isBudget(it) }
            (out ?: mutableListOf<PlanEvent>().also { out = it }) +=
                PlanEvent(day, EventKind.GOAL, Money(add), if (to != null) profile.budgetIds.first() else g.account, "Цель: ${g.name}", toAccount = to, refId = g.id)
        }
        return out
    }
}
