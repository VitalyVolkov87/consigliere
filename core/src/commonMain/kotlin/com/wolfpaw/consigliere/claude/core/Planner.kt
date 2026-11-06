package com.wolfpaw.consigliere.claude.core

import com.wolfpaw.consigliere.claude.core.income.PayKind
import kotlin.math.pow
import kotlin.math.roundToLong

/** Вид события в плане. [order] — порядок внутри дня: сначала поступления, потом платежи. */
enum class EventKind(val order: Int) {
    INCOME(0), LOAN_RECEIVED(0), TRANSFER(1), BILL(2), LOAN_PAYMENT(2), PLANNED(3), PREPAY(4), GOAL(5), SAVING(6),
}

/**
 * Движение денег в плане. [amount] всегда положительна; направление задаёт [kind].
 * Перевод, накопления и цель — с [account] на [toAccount]; цель без [toAccount] — деньги «отложены» на том же счёте.
 */
data class PlanEvent(
    val date: Date,
    val kind: EventKind,
    val amount: Money,
    val account: String,
    val title: String,
    val loanId: String? = null,
    val toAccount: String? = null,
    /** Источник: регулярная операция, работа, цель, запись. */
    val refId: String? = null,
    val salary: PayKind? = null,
) {
    private val incoming get() = kind == EventKind.INCOME || kind == EventKind.LOAN_RECEIVED

    /** Изменение свободных денег бюджета: поступления на счета бюджета — плюс, расходы с них — минус. */
    fun delta(budget: Set<String>): Long {
        val a = amount.minor
        val src = if (account in budget) (if (incoming) a else -a) else 0L
        val dst = if (!incoming && toAccount != null && toAccount in budget) a else 0L
        return src + dst
    }

    /** Движение денег по счетам: цель на том же счёте деньги не двигает. */
    fun moves(): List<Pair<String, Long>> {
        val a = amount.minor
        return when {
            incoming -> listOf(account to a)
            kind == EventKind.GOAL && toAccount == null -> emptyList()
            toAccount != null -> listOf(account to -a, toAccount to a)
            else -> listOf(account to -a)
        }
    }
}

/** Отрезок плана с одинаковой суммой на жизнь в месяц: от периода [from] до узкого места [to]. */
data class Segment(val from: Period, val to: Period, val monthlyLiving: Money)

/**
 * Строка плана по одному периоду. Все суммы — свободные деньги на счетах бюджета (без отложенного на цели).
 * [end] − [start] — резерв: «+» — откладываем из толстого периода, «−» — берём в тонкий.
 */
data class PlanPeriod(
    val period: Period,
    val start: Money,
    val income: Money,
    val loanPayments: Money,
    val bills: Money,
    val prepay: Money,
    val planned: Money,
    /** В накопления и на цели (минус возвращённое из накоплений в бюджет). */
    val savings: Money,
    val living: Money,
    val end: Money,
    /** Наименьшая сумма свободных денег за период: остаток минус ещё не потраченное на жизнь. */
    val minimum: Money,
    val minimumDate: Date,
    val debtEnd: Money,
    val isCurrent: Boolean,
    val isBindingPoint: Boolean,
    /** Сумма на жизнь задана вручную. */
    val livingManual: Boolean,
    val events: List<PlanEvent>,
    /** Прошедший период: строка собрана из учёта ([History]), а не из плана. */
    val isPast: Boolean = false,
) {
    val payments: Money get() = loanPayments + bills
    val reserve: Money get() = end - start
}

data class Plan(
    val today: Date,
    val periods: List<PlanPeriod>,
    val segments: List<Segment>,
    val loanClosings: Map<String, Date>,
    /** Месяцы, где досрочка уменьшена из-за нехватки денег: месяц → (было, стало). */
    val prepayCuts: Map<YearMonth, Pair<Money, Money>>,
    /** Расчётная сумма на жизнь периода (без ручной), по дате начала периода. */
    val recommended: Map<Date, Money> = emptyMap(),
    val underpaid: Set<String> = emptySet(),
    /** Проценты по кредитам с сегодняшнего дня до конца плана. */
    val interest: Map<String, Long> = emptyMap(),
) {
    /** Сумма на жизнь в месяц, действующая в период [p]. */
    fun levelAt(p: Period): Money? = segments.firstOrNull { p >= it.from && p <= it.to }?.monthlyLiving

    /** Первый период, где денег не хватает даже на обязательное. */
    val deficit: PlanPeriod? get() = periods.drop(1).firstOrNull { it.minimum.minor < -100 }
}

/**
 * Планировщик: строит денежный план от сегодняшнего дня до [horizon].
 *
 * Сумма на жизнь — наибольшая одинаковая в месяц, при которой деньги бюджета ни в одном периоде не уходят в минус.
 * Период, где деньги кончаются, — узкое место; после него сумма считается заново (ступенька).
 * Внутри месяца сумма делится между периодами по числу дней, копейки — накопленными долями с округлением вниз,
 * поэтому месячная сумма сохраняется точно. Своя сумма периода (ручная) вычитается как обязательная.
 */
class Planner(private val profile: Profile) {
    private val budget = profile.budgetIds

    fun plan(situation: Situation, horizon: YearMonth): Plan {
        val earmarked = profile.goals.filter { profile.isBudget(it.account) }.sumOf { situation.goalTotals[it.id]?.minor ?: 0L }
        val cash = situation.balances.filterKeys { it in budget }.values.sumOf { it.minor } - earmarked
        var cuts = if (profile.priority == PrepayPriority.KEEP_LIVING) livingFirstCuts(situation, horizon) else emptyMap()
        var built = build(situation, horizon, cash, cuts)
        // Гибкая досрочка: если даже без трат на жизнь деньги уходят в минус в ближайших трёх периодах,
        // досрочка этих периодов уменьшается на нехватку, начиная с ближайшей к ней.
        repeat(4) {
            val shortage = built.zeroLivingShortage(3) ?: return built.plan
            val (deficit, upTo) = shortage
            val reduced = cuts.toMutableMap()
            var need = deficit
            for (e in built.events.filter { it.kind == EventKind.PREPAY && it.refId == null && it.date <= upTo }.sortedByDescending { it.date }) {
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

    private fun goalStart(situation: Situation) = situation.goalTotals.mapValues { it.value.minor }

    /**
     * Приоритет «жизнь»: перерасход текущего периода покрывается из ближайшей досрочки, а не из будущих денег на жизнь.
     * Денежный поток после уменьшенной досрочки тот же, что без перерасхода, поэтому сумма на жизнь не падает.
     */
    private fun livingFirstCuts(situation: Situation, horizon: YearMonth): Map<YearMonth, Long> {
        var need = -situation.currentPeriodRemaining.minor
        if (need <= 0) return emptyMap()
        val planned = Schedule(profile).run(situation.today.plusDays(1), horizon.last, goalStart = goalStart(situation)).plannedPrepay
        val cuts = mutableMapOf<YearMonth, Long>()
        for ((ym, amount) in planned.entries.sortedBy { it.key }) {
            if (need <= 0) break
            val take = minOf(need, amount)
            if (take > 0) cuts[ym] = take
            need -= take
        }
        return cuts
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

    /** Записи с будущей датой — как события плана. */
    private fun plannedEvents(facts: List<Fact>, today: Date): List<PlanEvent> = facts.mapNotNull { f ->
        if (f.at.date <= today) return@mapNotNull null
        when (f) {
            is Spending -> PlanEvent(f.at.date, EventKind.PLANNED, f.amount, f.account, f.note?.takeIf { it.isNotBlank() } ?: f.category ?: "Трата по плану", refId = f.id)
            is Receipt -> PlanEvent(f.at.date, EventKind.INCOME, f.amount, f.account, f.title, refId = f.id)
            is Transfer -> PlanEvent(f.at.date, if (profile.isBudget(f.to)) EventKind.TRANSFER else EventKind.SAVING, f.amount, f.from,
                "Перевод", toAccount = f.to, refId = f.id)
            is Snapshot -> null
        }
    }

    private fun build(situation: Situation, horizon: YearMonth, cash: Long, cuts: Map<YearMonth, Long>): Built {
        val today = situation.today
        val policy = profile.periodPolicy
        val current = Periods.containing(today, policy)
        val periods = Periods.between(today.yearMonth, horizon, policy).filter { it >= current }
        val sim = Schedule(profile).run(today.plusDays(1), horizon.last, cuts, goalStart(situation))
        val all = (sim.events + plannedEvents(situation.planned, today)).sortedWith(compareBy({ it.date }, { it.kind.order }))
        val byPeriod = periods.map { p -> all.filter { it.date in p } }
        val nets = byPeriod.map { evs -> evs.sumOf { it.delta(budget) } }

        val reserve = maxOf(situation.currentPeriodRemaining.minor, 0L)
        val e0 = cash + nets[0] - reserve
        val future = periods.drop(1)
        val manual = future.map { profile.liveOverrides[it.start]?.minor }
        val futureNets = nets.drop(1).mapIndexed { t, n -> n - (manual[t] ?: 0L) }

        // Веса периодов: доля месяца по дням; с ростом суммы на жизнь — умноженная на рост года. Ручные периоды — без веса.
        val growth = profile.live.growthBp
        val scale = if (growth == 0) 1L else 100L
        val d = Weights.DENOMINATOR * scale
        val w = LongArray(future.size) { t ->
            if (manual[t] != null) 0L
            else if (growth == 0) future[t].weight
            else (future[t].weight * scale * (1 + growth / 10_000.0).pow((future[t].start.year - today.year).coerceAtLeast(0))).roundToLong()
        }

        // Ступеньки: точная арифметика в долях с общим знаменателем.
        val levels = LongArray(future.size)
        val segments = mutableListOf<Segment>()
        val bindingEnds = mutableSetOf<Int>()
        val fixed = profile.live.fixedMonthly
        if (fixed != null) {
            levels.fill(fixed.minor)
            val weighted = future.indices.filter { w[it] > 0 }
            if (weighted.isNotEmpty()) segments += Segment(future[weighted.first()], future[weighted.last()], fixed)
        } else {
            var eScaled = e0 * d
            var start = 0
            while (start < future.size) {
                var accNet = 0L
                var accW = 0L
                var found = false
                var bestNum = 0L
                var bestDen = 1L
                var arg = start
                for (t in start until future.size) {
                    accNet += futureNets[t]
                    accW += w[t]
                    if (accW == 0L) continue
                    val num = eScaled + accNet * d
                    // сравнение дробей num/accW без деления
                    if (!found || compareFractions(num, accW, bestNum, bestDen) < 0) {
                        found = true; bestNum = num; bestDen = accW; arg = t
                    }
                }
                if (!found) break
                // На жизнь не бывает меньше нуля: если денег нет даже так, это нехватка, а не отрицательная сумма.
                val level = maxOf(0L, floorDiv(bestNum, bestDen))
                for (t in start..arg) levels[t] = level
                var acc = 0L
                for (t in start..arg) acc += futureNets[t] * d - level * w[t]
                eScaled += acc
                val first = (start..arg).first { w[it] > 0 }
                segments += Segment(future[first], future[arg], Money(level))
                bindingEnds += arg
                start = arg + 1
            }
        }

        // Деление по периодам: накопленные доли внутри месяца, округление вниз.
        val living = LongArray(future.size)
        val recommended = mutableMapOf<Date, Money>()
        val cumByMonth = mutableMapOf<YearMonth, Long>()
        for (t in future.indices) {
            val m = future[t].month
            val before = cumByMonth[m] ?: 0L
            val after = before + levels[t] * w[t]
            cumByMonth[m] = after
            living[t] = manual[t] ?: (floorDiv(after, d) - floorDiv(before, d))
            if (manual[t] != null) recommended[future[t].start] = Money(levels[t] * future[t].weight / Weights.DENOMINATOR)
            else recommended[future[t].start] = Money(living[t])
        }

        val rows = mutableListOf<PlanPeriod>()
        var money = cash
        for ((i, p) in periods.withIndex()) {
            val evs = byPeriod[i]
            val live = if (i == 0) reserve else living[i - 1]
            val startMoney = money
            // Минимум свободных денег: жизнь периода отложена с его первого дня,
            // а плановые операции первого дня проходят в его начале (зарплата в день начала периода уже пришла).
            val byDay = evs.groupBy { it.date }
            val firstDay = if (i == 0) today else p.start
            var free = startMoney - live + (byDay[firstDay]?.sumOf { it.delta(budget) } ?: 0L)
            var minFree = free
            var minDate = firstDay
            for ((date, dayEvents) in byDay.entries.sortedBy { it.key }) {
                if (date == firstDay) continue
                free += dayEvents.sumOf { it.delta(budget) }
                if (free < minFree) { minFree = free; minDate = date }
            }
            money = startMoney + nets[i] - live
            fun sum(vararg kinds: EventKind) = Money(evs.filter { it.kind in kinds }.sumOf { -it.delta(budget) })
            rows += PlanPeriod(
                period = p,
                start = Money(startMoney),
                income = Money(evs.filter { it.kind == EventKind.INCOME || it.kind == EventKind.LOAN_RECEIVED }.sumOf { it.delta(budget) }),
                loanPayments = sum(EventKind.LOAN_PAYMENT),
                bills = sum(EventKind.BILL),
                prepay = sum(EventKind.PREPAY),
                planned = sum(EventKind.PLANNED),
                savings = sum(EventKind.SAVING, EventKind.GOAL, EventKind.TRANSFER),
                living = Money(live),
                end = Money(money),
                minimum = Money(minFree),
                minimumDate = minDate,
                debtEnd = Money(sim.debtAt(p.end)),
                isCurrent = i == 0,
                isBindingPoint = i > 0 && (i - 1) in bindingEnds && i - 1 != future.lastIndex,
                livingManual = i > 0 && manual[i - 1] != null,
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
            recommended = recommended,
            underpaid = sim.underpaid,
            interest = sim.interest,
        )
        return Built(plan, all, e0, futureNets, future)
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
