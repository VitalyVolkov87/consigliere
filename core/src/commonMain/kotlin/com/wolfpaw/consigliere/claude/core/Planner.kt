package com.wolfpaw.consigliere.claude.core

/** Вид события в плане. */
enum class EventKind { INCOME, BILL, SAVING, LOAN_PAYMENT, PREPAY }

/** Движение денег в плане. [amount] всегда положительна; направление задаёт [kind]. */
data class PlanEvent(
    val date: Date,
    val kind: EventKind,
    val amount: Money,
    val account: String,
    val title: String,
    val loanId: String? = null,
) {
    /** Изменение денег бюджета: доход — плюс, остальное — минус. */
    val budgetDelta: Long get() = if (kind == EventKind.INCOME) amount.minor else -amount.minor
}

/** Отрезок плана с одинаковой суммой на жизнь в месяц: от периода [from] до узкого места [to]. */
data class Segment(val from: Period, val to: Period, val monthlyLiving: Money)

/** Строка плана по одному периоду. Все суммы — деньги на счетах бюджета. */
data class PlanPeriod(
    val period: Period,
    val start: Money,
    val income: Money,
    val payments: Money,
    val prepay: Money,
    val savings: Money,
    val living: Money,
    val end: Money,
    /** Наименьшая сумма свободных денег за период: остаток минус ещё не потраченное на жизнь. */
    val minimum: Money,
    val minimumDate: Date,
    val debtEnd: Money,
    val isCurrent: Boolean,
    val isBindingPoint: Boolean,
    val events: List<PlanEvent>,
)

data class Plan(
    val today: Date,
    val periods: List<PlanPeriod>,
    val segments: List<Segment>,
    val loanClosings: Map<String, Date>,
    /** Месяцы, где досрочка уменьшена из-за нехватки денег: месяц → (было, стало). */
    val prepayCuts: Map<YearMonth, Pair<Money, Money>>,
) {
    /** Сумма на жизнь в месяц, действующая в период [p]. */
    fun levelAt(p: Period): Money? = segments.firstOrNull { p >= it.from && p <= it.to }?.monthlyLiving
}

/**
 * Планировщик: строит денежный план от сегодняшнего дня до [horizon].
 *
 * Сумма на жизнь — наибольшая одинаковая в месяц, при которой деньги бюджета ни в одном периоде не уходят в минус.
 * Период, где деньги кончаются, — узкое место; после него сумма считается заново (ступенька).
 * Внутри месяца сумма делится между периодами по числу дней, копейки — накопленными долями с округлением вниз,
 * поэтому месячная сумма сохраняется точно.
 */
class Planner(private val profile: Profile) {

    fun plan(situation: Situation, horizon: YearMonth): Plan {
        val budgetIds = profile.accounts.filter { it.inBudget }.map { it.id }.toSet()
        val cash = situation.balances.filterKeys { it in budgetIds }.values.sumOf { it.minor }
        var cuts = emptyMap<YearMonth, Long>()
        var built = build(situation, horizon, cash, cuts)
        // Гибкая досрочка: если даже без трат на жизнь деньги уходят в минус в ближайших трёх периодах,
        // досрочка этих периодов уменьшается на нехватку, начиная с ближайшей к ней.
        repeat(4) {
            val shortage = built.zeroLivingShortage(3) ?: return built.plan
            val (deficit, upTo) = shortage
            val reduced = cuts.toMutableMap()
            var need = deficit
            for (e in built.events.filter { it.kind == EventKind.PREPAY && it.date <= upTo }.sortedByDescending { it.date }) {
                if (need <= 0) break
                val ym = e.date.yearMonth
                val take = minOf(need, e.amount.minor)
                reduced[ym] = (reduced[ym] ?: 0L) + take
                need -= take
            }
            if (reduced == cuts) return built.plan
            cuts = reduced
            built = build(situation, horizon, cash, cuts)
        }
        return built.plan
    }

    private class Built(val plan: Plan, val events: List<PlanEvent>, val e0: Long, val nets: List<Long>, val periods: List<Period>) {
        /** Нехватка при нуле на жизнь в ближайших [n] будущих периодах: (сколько, до какой даты). */
        fun zeroLivingShortage(n: Int): Pair<Long, Date>? {
            var money = e0
            for (i in 0 until minOf(n, nets.size)) {
                money += nets[i]
                if (money < -100) return -money to periods[i].end
            }
            return null
        }
    }

    private fun build(situation: Situation, horizon: YearMonth, cash: Long, cuts: Map<YearMonth, Long>): Built {
        val today = situation.today
        val policy = profile.periodPolicy
        val current = Periods.containing(today, policy)
        val periods = Periods.between(today.yearMonth, horizon, policy).filter { it >= current }
        val sim = simulate(today.plusDays(1), horizon.last, cuts)
        val byPeriod = periods.map { p -> sim.events.filter { it.date in p } }
        val nets = byPeriod.map { evs -> evs.sumOf { it.budgetDelta } }

        val reserve = maxOf(situation.currentPeriodRemaining.minor, 0L)
        val e0 = cash + nets[0] - reserve
        val future = periods.drop(1)
        val futureNets = nets.drop(1)

        // Ступеньки: точная арифметика в долях с общим знаменателем.
        val d = Weights.DENOMINATOR
        val levels = LongArray(future.size)
        val segments = mutableListOf<Segment>()
        var eScaled = e0 * d
        var start = 0
        val bindingEnds = mutableSetOf<Int>()
        while (start < future.size) {
            var accNet = 0L
            var accW = 0L
            var found = false
            var bestNum = 0L
            var bestDen = 1L
            var arg = start
            for (t in start until future.size) {
                accNet += futureNets[t]
                accW += future[t].weight
                val num = eScaled + accNet * d
                // сравнение дробей num/accW без деления
                if (!found || compareFractions(num, accW, bestNum, bestDen) < 0) {
                    found = true; bestNum = num; bestDen = accW; arg = t
                }
            }
            // На жизнь не бывает меньше нуля: если денег нет даже так, это нехватка, а не отрицательная сумма.
            val level = maxOf(0L, floorDiv(bestNum, bestDen))
            for (t in start..arg) levels[t] = level
            var acc = 0L
            for (t in start..arg) acc += futureNets[t] * d - level * future[t].weight
            eScaled += acc
            segments += Segment(future[start], future[arg], Money(level))
            bindingEnds += arg
            start = arg + 1
        }

        // Деление по периодам: накопленные доли внутри месяца, округление вниз.
        val living = LongArray(future.size)
        val cumByMonth = mutableMapOf<YearMonth, Long>()
        for (t in future.indices) {
            val m = future[t].month
            val before = cumByMonth[m] ?: 0L
            val after = before + levels[t] * future[t].weight
            cumByMonth[m] = after
            living[t] = floorDiv(after, d) - floorDiv(before, d)
        }

        val rows = mutableListOf<PlanPeriod>()
        var money = cash
        for ((i, p) in periods.withIndex()) {
            val evs = byPeriod[i]
            val live = if (i == 0) reserve else living[i - 1]
            val startMoney = money
            // Минимум свободных денег: жизнь периода считается отложенной с его начала.
            var free = startMoney - live
            var minFree = free
            var minDate = if (i == 0) today else p.start
            for ((date, dayEvents) in evs.groupBy { it.date }.toSortedMap(compareBy { it })) {
                free += dayEvents.sumOf { it.budgetDelta }
                if (free < minFree) { minFree = free; minDate = date }
            }
            money = startMoney + nets[i] - live
            rows += PlanPeriod(
                period = p,
                start = Money(startMoney),
                income = Money(evs.filter { it.kind == EventKind.INCOME }.sumOf { it.amount.minor }),
                payments = Money(evs.filter { it.kind == EventKind.LOAN_PAYMENT || it.kind == EventKind.BILL }.sumOf { it.amount.minor }),
                prepay = Money(evs.filter { it.kind == EventKind.PREPAY }.sumOf { it.amount.minor }),
                savings = Money(evs.filter { it.kind == EventKind.SAVING }.sumOf { it.amount.minor }),
                living = Money(live),
                end = Money(money),
                minimum = Money(minFree),
                minimumDate = minDate,
                debtEnd = Money(sim.debtAt(p.end)),
                isCurrent = i == 0,
                isBindingPoint = i > 0 && (i - 1) in bindingEnds && i - 1 != future.lastIndex,
                events = evs,
            )
        }
        val plan = Plan(
            today = today,
            periods = rows,
            segments = segments,
            loanClosings = sim.closings,
            prepayCuts = cuts.mapValues { (ym, cut) ->
                val planned = sim.plannedPrepay[ym] ?: 0L
                Money(planned) to Money(maxOf(planned - cut, 0L))
            },
        )
        return Built(plan, sim.events, e0, futureNets, future)
    }

    private class Simulation(
        val events: List<PlanEvent>,
        val closings: Map<String, Date>,
        val debtLog: List<Pair<Date, Long>>,
        val plannedPrepay: Map<YearMonth, Long>,
        val initialDebt: Long,
    ) {
        fun debtAt(date: Date): Long = debtLog.lastOrNull { it.first <= date }?.second ?: initialDebt
    }

    /** События и графики кредитов день за днём с [from] по [to]. */
    private fun simulate(from: Date, to: Date, cuts: Map<YearMonth, Long>): Simulation {
        val events = mutableListOf<PlanEvent>()
        val balances = profile.loans.associate { it.id to it.balance.minor }.toMutableMap()
        val closings = mutableMapOf<String, Date>()
        val debtLog = mutableListOf<Pair<Date, Long>>()
        val planned = mutableMapOf<YearMonth, Long>()
        val strategyLoans = profile.loans.filter { it.strategyOrder != null }.sortedBy { it.strategyOrder }
        var strategyDone = strategyLoans.isNotEmpty() && strategyLoans.all { balances.getValue(it.id) == 0L }
        val initialDebt = balances.values.sum()

        for (day in from..to) {
            val ym = day.yearMonth
            for (r in profile.recurring) if (r.dateIn(ym) == day) events += PlanEvent(day, r.kind.event(), r.amount, r.account, r.name)
            for (o in profile.oneOffs) if (o.date == day) events += PlanEvent(day, o.kind.event(), o.amount, o.account, o.name)
            var debtChanged = false
            for (loan in profile.loans) {
                val bal = balances.getValue(loan.id)
                if (bal == 0L || ym.atDayClamped(loan.paymentDay) != day) continue
                val due = bal + interest(bal, loan.annualRateBp)
                val pay = minOf(loan.payment.minor, due)
                balances[loan.id] = due - pay
                events += PlanEvent(day, EventKind.LOAN_PAYMENT, Money(pay), loan.account, loan.name, loan.id)
                if (due - pay == 0L) closings[loan.id] = day
                debtChanged = true
            }
            val s = profile.strategy
            if (s != null && strategyLoans.isNotEmpty() && ym.atDayClamped(s.prepayDay) == day) {
                val freed = strategyLoans.filter { balances.getValue(it.id) == 0L }.sumOf { it.payment.minor }
                if (!strategyDone) {
                    val full = s.monthly.minor + freed
                    planned[ym] = full
                    var budget = maxOf(full - (cuts[ym] ?: 0L), 0L)
                    for (loan in strategyLoans) {
                        val bal = balances.getValue(loan.id)
                        if (bal == 0L || budget <= 0L) continue
                        val p = minOf(budget, bal)
                        balances[loan.id] = bal - p
                        budget -= p
                        events += PlanEvent(day, EventKind.PREPAY, Money(p), s.account, loan.name, loan.id)
                        if (bal - p == 0L) closings[loan.id] = day
                        debtChanged = true
                    }
                    if (strategyLoans.all { balances.getValue(it.id) == 0L }) {
                        strategyDone = true
                        if (budget > 0 && s.afterDone == AfterStrategy.SAVE) {
                            events += PlanEvent(day, EventKind.SAVING, Money(budget), s.account, "Накопления")
                        }
                    }
                } else if (s.afterDone == AfterStrategy.SAVE) {
                    val amount = s.monthly.minor + strategyLoans.sumOf { it.payment.minor }
                    events += PlanEvent(day, EventKind.SAVING, Money(amount), s.account, "Накопления")
                }
            }
            if (debtChanged) debtLog += day to balances.values.sum()
        }
        return Simulation(events, closings, debtLog, planned, initialDebt)
    }

    private fun FlowKind.event(): EventKind = when (this) {
        FlowKind.INCOME -> EventKind.INCOME
        FlowKind.BILL -> EventKind.BILL
        FlowKind.SAVING -> EventKind.SAVING
    }

    companion object {
        /** Проценты за месяц: остаток × ставка / 12, округление до копейки по правилам арифметики. */
        fun interest(balance: Long, annualRateBp: Int): Long {
            val num = balance * annualRateBp
            val den = 120_000L
            return (num + den / 2) / den
        }
    }
}

internal fun floorDiv(a: Long, b: Long): Long = a.floorDiv(b)

/** Сравнение дробей a/b и c/d при положительных знаменателях без переполнения: через 128-битные произведения. */
internal fun compareFractions(a: Long, b: Long, c: Long, d: Long): Int = compare128(mul128(a, d), mul128(c, b))

internal fun mul128(x: Long, y: Long): Pair<Long, Long> {
    // Знаковое 128-битное произведение: (старшие, младшие).
    val neg = (x < 0) != (y < 0)
    val a = if (x < 0) -x else x
    val b = if (y < 0) -y else y
    val aLo = a and 0xFFFFFFFFL; val aHi = a ushr 32
    val bLo = b and 0xFFFFFFFFL; val bHi = b ushr 32
    val lolo = aLo * bLo
    val hilo = aHi * bLo
    val lohi = aLo * bHi
    val hihi = aHi * bHi
    val mid = (lolo ushr 32) + (hilo and 0xFFFFFFFFL) + (lohi and 0xFFFFFFFFL)
    var lo = (lolo and 0xFFFFFFFFL) or (mid shl 32)
    var hi = hihi + (hilo ushr 32) + (lohi ushr 32) + (mid ushr 32)
    if (neg) {
        lo = lo.inv() + 1
        hi = hi.inv() + if (lo == 0L) 1 else 0
    }
    return hi to lo
}

internal fun compare128(a: Pair<Long, Long>, b: Pair<Long, Long>): Int {
    if (a.first != b.first) return a.first.compareTo(b.first)
    return (a.second xor Long.MIN_VALUE).compareTo(b.second xor Long.MIN_VALUE)
}
