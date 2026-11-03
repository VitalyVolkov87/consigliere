package ru.vitaly.budget.engine

import ru.vitaly.budget.data.*
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToLong

/* ---------------- результаты ---------------- */

data class LoanMonth(
    val bo: Double, val interest: Double, val pmt: Double,
    val b1: Double, val prepay: Double, val b2: Double, val nextPay: Double,
)

data class LoanTrack(val loan: Loan, val months: List<LoanMonth>, val closeMonth: Int?) {
    fun balanceAfter(m: Int): Double = if (m < 0) (if (loan.isFuture) 0.0 else loan.balance.toDouble()) else months.getOrNull(m)?.b2 ?: 0.0
}

enum class ItemKind { INCOME, LOAN, BILL, PLAN, PREPAY, SAVE, FUND }

data class PeriodItem(
    val kind: ItemKind,
    val title: String,
    val amount: Long,
    val date: LocalDate,
    val refId: String? = null,
    val done: Boolean = false,
    val emoji: String = "",
    val account: String = "",
    val accountId: String = "",
    /** ключ для подтверждения (state.confirmed) */
    val key: String = "",
    /** сумма по плану, если подтверждена другая */
    val planned: Long? = null,
)

data class Period(
    val idx: Int, val m: Int, val q: Int,
    val start: LocalDate, val end: LocalDate,
    val income: Long, val loanPay: Long, val bills: Long, val plans: Long,
    val prepay: Long,
    val save: Long,
    val fund: Long,
    val prepayByStrategy: Map<String, Long>,
    val prepayCanByStrategy: Map<String, Long>,
    val live: Long, val liveRecommended: Long, val liveIsManual: Boolean,
    val startMoney: Long, val endMoney: Long,
    val purchases: Long, val spentKnown: Long,
    val snapshotDate: LocalDate?,
    val cardDebtEnd: Long,
    val debtStrategyEnd: Long, val debtAllEnd: Long,
    val items: List<PeriodItem>,
    /** конец периода, который ограничивает сумму на жизнь (там деньги почти на нуле) */
    val liveBind: LocalDate? = null,
    /** ступенька упёрлась в край горизонта (а не в «узкое место») */
    val liveEdge: Boolean = false,
    /** сверка с введёнными остатками в этом периоде */
    val recon: Recon? = null,
) {
    val days: Int get() = (ChronoUnit.DAYS.between(start, end) + 1).toInt()
    val label: String get() = listOf("начало", "середина", "конец")[q]
    val surplus: Long get() = income - loanPay - bills - plans - prepay - save - fund
}

/** Сверка: сколько должно быть по расчёту на дату ввода и сколько введено. */
data class Recon(val date: LocalDate, val expected: Long, val actual: Long, val cardExpected: Long, val cardActual: Long) {
    /** незаписанные траты: деньги меньше расчёта + долг по картам больше расчёта (минус — денег больше расчёта) */
    val unrecorded: Long get() = (expected - actual) + (cardActual - cardExpected)
}

data class MonthSum(
    val m: Int, val ym: YearMonth, val periods: List<Period>,
    val income: Long, val loanPay: Long, val bills: Long, val plans: Long, val prepay: Long, val save: Long, val fund: Long,
    val live: Long, val startMoney: Long, val endMoney: Long,
    val debtStrategy: Long, val debtAll: Long, val mandatory: Long,
    val closed: List<String>,
)

data class NowInfo(
    val period: Period,
    val today: LocalDate,
    val dayOfPeriod: Int,
    val daysLeft: Int,
    val spent: Long,
    val left: Long,
    val perDayLeft: Long,
    val perDayPlan: Long,
    val nextIncomeDate: LocalDate?,
    val nextIncome: Long,
)

data class SimOut(
    val tracks: List<LoanTrack>,
    /** [m][strategyId] -> сколько можно внести (лимит месяца) */
    val caps: List<Map<String, Long>>,
    val totalInterest: Double,
    /** кредиты, где платёж не покрывает проценты (для расчёта платёж поднят до аннуитета на 10 лет) */
    val underpaid: Set<String> = emptySet(),
    /** [m][strategyId] -> освободилось платежей (закрытые и уменьшенные кредиты) */
    val freed: List<Map<String, Long>> = emptyList(),
)

data class Result(
    val start: YearMonth,
    val periods: List<Period>,
    val months: List<MonthSum>,
    val sim: SimOut,
    val overpay: Long,
    val overpayNoPrepay: Long,
    val strategyFinish: Map<String, YearMonth?>,
    val allFinish: YearMonth?,
    val today: LocalDate,
    val now: NowInfo,
    val baseMoney: Long,
    val baseDate: LocalDate?,
    val payments: List<Payment>,
    val strategyCloseIdx: Map<String, Int?>,
    /** оценка остатков счетов на сегодня: последний ввод ± операции после него */
    val accountNow: Map<String, Long>,
    val accountNowFrom: LocalDate?,
    /** отложено по целям на сегодня и месяц, когда цель наберётся */
    val fundNow: Map<String, Long>,
    val fundDone: Map<String, YearMonth?>,
    /** ближайший плановый взнос по цели */
    val fundNext: Map<String, Long>,
    /** кредитки: обязательные платежи (дата, сумма, id), переплата процентами, долг сейчас */
    val cardPays: List<Triple<LocalDate, Long, String>>,
    val cardInterest: Map<String, Long>,
    val cardNow: Map<String, Long>,
    /** сумма плановой траты/перевода по расчёту (для «весь долг на дату» — с процентами и после обязательных платежей) */
    val planAmount: Map<String, Long> = emptyMap(),
    /** не хватит денег: первый период впереди, где остаток уходит в минус (конец периода, сколько не хватает) */
    val deficit: Pair<LocalDate, Long>? = null,
    /** досрочка уменьшена, потому что денег не хватает: "strategyId|m|q" -> (была, стала) */
    val prepayCut: Map<String, Pair<Long, Long>> = emptyMap(),
    /** на конкретной карте не хватит на платёж (без учёта трат на жизнь) */
    val accountShort: List<AccShort> = emptyList(),
)

/** Нехватка на счёте: start — остаток сейчас, steps — операции до даты нехватки (дата, что, ±сумма), spare — сколько на других счетах свободно без ущерба их платежам. */
data class AccShort(val date: LocalDate, val accountId: String, val missing: Long, val title: String,
    val start: Long = 0, val steps: List<Triple<LocalDate, String, Long>> = emptyList(), val spare: Map<String, Long> = emptyMap(),
    /** период, к которому относится нехватка; все платежи периода, на которые не хватает */
    val period: Int = 0, val titles: List<String> = emptyList())

/* ---------------- расчёт ---------------- */

object Engine {
    const val LOAN_MONTHS = 400

    /** Границы периодов месяца: [1, d1−1], [d1, d2−1], [d2, конец]. По умолчанию — по дням выплат зарплаты. */
    fun bounds(state: AppState): Pair<Int, Int> {
        val pd = state.periodDays.takeIf { it.size == 2 }?.sorted()
            ?: state.salaries.firstOrNull()?.let { listOf(it.salaryDay, it.advanceDay).sorted() }
            ?: listOf(10, 25)
        val d1 = pd[0].coerceIn(2, 26); val d2 = pd[1].coerceIn(d1 + 1, 28)
        return d1 to d2
    }

    fun periodRange(ym: YearMonth, q: Int, d1: Int = 10, d2: Int = 25): Pair<LocalDate, LocalDate> = when (q) {
        0 -> ym.atDay(1) to ym.atDay(d1 - 1)
        1 -> ym.atDay(d1) to ym.atDay(d2 - 1)
        else -> ym.atDay(d2) to ym.atEndOfMonth()
    }

    fun qOfDay(day: Int, d1: Int = 10, d2: Int = 25): Int = if (day < d1) 0 else if (day < d2) 1 else 2

    fun nper(bal: Double, ratePct: Double, pay: Double): Int {
        if (bal <= 0.5) return 0
        if (pay <= 0) return 600
        val i = ratePct / 1200.0
        if (i == 0.0) return ceil(bal / pay).toInt()
        if (pay <= bal * i) return 600
        return ceil(-ln(1 - i * bal / pay) / ln(1 + i)).toInt().coerceAtMost(600)
    }

    fun nperDiff(bal: Double, principal: Double): Int = if (bal <= 0.5) 0 else if (principal <= 0) 600 else ceil(bal / principal - 1e-9).toInt().coerceAtMost(600)

    fun annuity(bal: Double, ratePct: Double, n: Int): Double {
        val i = ratePct / 1200.0
        if (n <= 1) return bal * (1 + i)
        if (i == 0.0) return bal / n
        return bal * i / (1 - (1 + i).pow(-n))
    }

    /** Симуляция кредитов (без кредиток). prepay(m, strategy, cap) -> сумма досрочки стратегии в месяце. */
    fun simulate(
        loans: List<Loan>, strategies: List<Strategy>, start: YearMonth, nMonths: Int,
        minMonths: Int = 0,
        /** фактически внесённые платежи: "loan|id|дата" -> сумма. Больше графика — излишек идёт в досрочку, меньше — долг растёт */
        paid: Map<String, Long> = emptyMap(),
        /** куда в этом месяце пойдёт досрочка стратегии (первый по очереди непогашенный кредит) */
        onTarget: ((Int, Strategy, Loan?) -> Unit)? = null,
        /** "strategyId|m" -> id кредита: в этом месяце досрочка сначала на него */
        targetOverride: Map<String, String> = emptyMap(),
        /** разовые досрочки на кредит и что они уменьшают; extraEff — сколько из каждой реально внесено (долг мог закончиться) */
        extras: List<ExtraPrepay> = emptyList(),
        modeOverride: Map<String, ReduceMode> = emptyMap(),
        extraEff: MutableMap<String, Long>? = null,
        prepay: (Int, Strategy, Long) -> Long,
    ): SimOut {
        val ls = loans.filter { it.kind != LoanKind.CARD }.map { if (it.balanceDate != null) it.copy(balance = it.balanceAt(start)) else it }
        // будущие кредиты: месяц получения (индекс от начала плана)
        val off = IntArray(ls.size) { k ->
            ls[k].startDate?.let { runCatching { YearMonth.from(LocalDate.parse(it)) }.getOrNull() }?.let { sm ->
                ((sm.year - start.year) * 12 + sm.monthValue - start.monthValue).coerceAtLeast(0)
            } ?: -1
        }
        val bal = DoubleArray(ls.size) { if (off[it] >= 0) 0.0 else ls[it].balance.toDouble() }
        val skipped = IntArray(ls.size)
        val pay = DoubleArray(ls.size) { ls[it].payment.toDouble() }
        val basePay = DoubleArray(ls.size) { ls[it].payment.toDouble() }
        val rate = DoubleArray(ls.size) { ls[it].ratePct }
        val diff = BooleanArray(ls.size) { ls[it].payType == PayType.DIFF }
        val n0 = IntArray(ls.size) { if (diff[it]) nperDiff(ls[it].balance.toDouble(), ls[it].payment.toDouble()) else nper(ls[it].balance.toDouble(), ls[it].ratePct, ls[it].payment.toDouble()) }
        val carry = HashMap<String, Double>()
        val rows = Array(ls.size) { ArrayList<LoanMonth>(nMonths) }
        val close = arrayOfNulls<Int>(ls.size)
        val caps = ArrayList<Map<String, Long>>(nMonths)
        val freedL = ArrayList<Map<String, Long>>(nMonths)
        val freedM = HashMap<String, Long>()
        var totalInt = 0.0
        val under = HashSet<String>()
        val lastOff = off.maxOrNull() ?: -1
        for (m in 0 until nMonths) {
            // всё закрыто и будущих кредитов нет — дальше считать нечего (минимум — горизонт плана)
            if (m >= minMonths && m > lastOff && bal.all { it <= 0.5 }) break
            val ym = start.plusMonths(m.toLong())
            val bo = DoubleArray(ls.size); val it_ = DoubleArray(ls.size); val pm = DoubleArray(ls.size); val b1 = DoubleArray(ls.size)
            val extra = DoubleArray(ls.size)
            for (k in ls.indices) {
                if (off[k] >= 0 && m == off[k]) { bal[k] = ls[k].balance.toDouble(); bo[k] = 0.0; b1[k] = bal[k]; continue }
                bo[k] = bal[k]
                // изменение ставки / платежа с этого месяца
                ls[k].changes.firstOrNull { it.from == ym.toString() }?.let { c ->
                    val e = m - off[k] - 1
                    // «уменьшать срок»: досрочки уже сократили срок — платёж пересчитываем на оставшийся фактический срок
                    val remaining = (if (ls[k].reduce == ReduceMode.TERM && !diff[k] && bal[k] > 0.5) nper(bal[k], rate[k], pay[k]).coerceAtMost(n0[k] - e + skipped[k])
                        else n0[k] - e + skipped[k]).coerceAtLeast(1)
                    rate[k] = c.ratePct
                    if (c.payment > 0) { pay[k] = c.payment.toDouble(); basePay[k] = pay[k] }
                    else if (bal[k] > 0.5 && !diff[k]) { pay[k] = annuity(bal[k], rate[k], remaining); basePay[k] = pay[k] }
                    if (bal[k] > 0.5) n0[k] = e - skipped[k] + (if (diff[k]) nperDiff(bal[k], pay[k]) else nper(bal[k], rate[k], pay[k]))
                }
                if (bal[k] > 0.5) {
                    it_[k] = if (ls[k].dailyInterest) {
                        val pd = ym.atDay(ls[k].day.coerceIn(1, ym.lengthOfMonth()))
                        val prev = ym.minusMonths(1).let { it.atDay(ls[k].day.coerceIn(1, it.lengthOfMonth())) }
                        bal[k] * rate[k] / 100.0 * ChronoUnit.DAYS.between(prev, pd) / pd.lengthOfYear()
                    } else bal[k] * rate[k] / 1200.0
                    if (diff[k]) {
                        // дифференцированный: основной долг фиксирован, проценты сверху
                        basePay[k] = pay[k] + it_[k]
                    } else if (pay[k] < it_[k] + 1 && ym.toString() !in ls[k].skips) {
                        // платёж не гасит даже проценты — долг рос бы бесконечно
                        under += ls[k].id
                        pay[k] = annuity(bal[k], rate[k], 120); basePay[k] = max(basePay[k], pay[k])
                    }
                    pm[k] = if (ym.toString() in ls[k].skips) { skipped[k]++; 0.0 } else min(if (diff[k]) pay[k] + it_[k] else pay[k], bal[k] + it_[k])
                    b1[k] = max(0.0, bal[k] + it_[k] - pm[k])
                    // факт платежа отличается от графика
                    paid["loan|${ls[k].id}|${ym.atDay(ls[k].day.coerceAtMost(ym.lengthOfMonth()))}"]?.let { fact ->
                        val d = fact - pm[k]
                        if (d > 0.5) extra[k] = min(d, b1[k])
                        else if (d < -0.5) { pm[k] = fact.toDouble().coerceAtLeast(0.0); b1[k] = max(0.0, bal[k] + it_[k] - pm[k]) }
                    }
                }
                totalInt += it_[k]
            }
            val pre = extra.copyOf()
            // разовые досрочки этого месяца — до стратегии: она видит уже уменьшенный долг
            val xOwn = DoubleArray(ls.size); val xCorr = DoubleArray(ls.size); val xMode = arrayOfNulls<ReduceMode>(ls.size)
            for (e in extras) {
                val ed = runCatching { LocalDate.parse(e.date) }.getOrNull() ?: continue
                if (YearMonth.from(ed) != ym) continue
                val k = ls.indexOfFirst { it.id == e.loanId }; if (k < 0) continue
                val take = min(e.amount.toDouble(), b1[k] - pre[k]).coerceAtLeast(0.0)
                pre[k] += take; xOwn[k] += take; xMode[k] = e.reduce
                xCorr[k] += take * rate[k] / 100 * (ed.dayOfMonth - ls[k].day.coerceIn(1, ym.lengthOfMonth())) / ym.atDay(1).lengthOfYear()
                extraEff?.put(e.id, take.roundToLong())
            }
            val capM = HashMap<String, Long>()
            for (s in strategies) {
                val idx = ls.indices.filter { ls[it].strategyId == s.id && ls[it].priority > 0 }
                val active = s.startMonth == null || !ym.isBefore(YearMonth.parse(s.startMonth))
                val freed = idx.sumOf { if ((off[it] >= 0 && m <= off[it]) || ym.toString() in ls[it].skips || extra[it] > 0) 0.0 else (basePay[it] - pm[it]).coerceAtLeast(0.0) }
                val debt = idx.sumOf { b1[it] - pre[it] }
                freedM[s.id] = freed.roundToLong()
                val cap = if (active) min(debt, s.monthly + if (s.snowball) (freed - s.snowBase).coerceAtLeast(0.0) else 0.0).roundToLong() else 0L
                capM[s.id] = cap
                val order = idx.sortedBy { ls[it].priority }.let { o -> targetOverride["${s.id}|$m"]?.let { tid -> o.firstOrNull { ls[it].id == tid }?.let { f -> listOf(f) + (o - f) } } ?: o }
                onTarget?.invoke(m, s, order.firstOrNull { b1[it] - pre[it] > 0.5 }?.let { ls[it] })
                var rem = min(prepay(m, s, cap).toDouble() + (carry[s.id] ?: 0.0), debt)
                for (k in order) {
                    if (rem <= 0) break
                    val take = min(b1[k] - pre[k], rem)
                    if (take <= 0) continue
                    // банк не примет досрочку меньше минимума (кроме полного закрытия) — сумма копится
                    if (take < ls[k].minPrepay && take < b1[k] - pre[k] - 0.5) continue
                    pre[k] += take; rem -= take
                }
                carry[s.id] = if (idx.sumOf { b1[it] - pre[it] } > 0.5) rem.coerceAtLeast(0.0) else 0.0
            }
            caps.add(capM); freedL.add(HashMap(freedM))
            for (k in ls.indices) {
                // досрочка не в день платежа: проценты за дни между платежом и досрочкой (позже — больше, раньше — меньше)
                var corr = 0.0
                val own = pre[k] - extra[k] - xOwn[k]
                if (b1[k] - pre[k] > 0.5) {
                    if (own > 0.5) {
                        val dd = prepayDate(ls[k], ym).dayOfMonth - ls[k].day.coerceIn(1, ym.lengthOfMonth())
                        corr = own * rate[k] / 100 * dd / ym.atDay(1).lengthOfYear()
                    }
                    corr += xCorr[k]
                    it_[k] += corr; totalInt += corr
                }
                // что уменьшает досрочка этого месяца: разовая — как в ней; по стратегии — как выбрано на месяц или как в кредите
                val modeK = xMode[k] ?: ls[k].strategyId?.let { modeOverride["$it|$m"] } ?: ls[k].reduce
                val b2 = (b1[k] - pre[k] + corr).let { if (it <= 0.5) 0.0 else it }
                var np = pay[k]
                if (off[k] >= 0 && m < off[k]) { rows[k].add(LoanMonth(0.0, 0.0, 0.0, 0.0, 0.0, 0.0, np)); continue } // кредит ещё не выдан
                if (b2 <= 0.5) np = 0.0
                else if (pre[k] > 0 && modeK == ReduceMode.PAYMENT) {
                    val n = n0[k] - (m - off[k]) + skipped[k]
                    np = if (diff[k]) b2 / n.coerceAtLeast(1) else annuity(b2, rate[k], n)
                } else if (diff[k] && pre[k] > 0) {
                    // срок сокращается — основной долг прежний
                }
                if (bo[k] > 0.5 && b2 <= 0.5 && close[k] == null) close[k] = m
                rows[k].add(LoanMonth(bo[k], it_[k], pm[k], b1[k], pre[k], b2, np))
                bal[k] = b2; pay[k] = np
            }
        }
        return SimOut(ls.indices.map { LoanTrack(ls[it], rows[it], close[it]) }, caps, totalInt, under, freedL)
    }

    /** Трата уменьшает остатки, введённые на дату d (не входит в них). */
    /** дата досрочки по кредиту в месяце: свой день или день платежа */
    fun prepayDate(l: Loan, ym: YearMonth): LocalDate = ym.atDay((if (l.prepayDay in 1..31) l.prepayDay else l.day).coerceIn(1, ym.lengthOfMonth()))

    fun posted(pu: Purchase, sn: Snapshot): Boolean {
        pu.fromBalance?.let { return it }
        val pd = runCatching { LocalDate.parse(pu.date) }.getOrNull() ?: return false
        val sd = runCatching { LocalDate.parse(sn.date) }.getOrNull() ?: return false
        if (pd != sd) return pd.isAfter(sd)
        // тот же день: остатки введены «сейчас» — траты, записанные после ввода, в них ещё не вошли
        val entered = if (sn.created > 0) java.time.Instant.ofEpochMilli(sn.created).atZone(java.time.ZoneId.systemDefault()).toLocalDate() else null
        return entered == sd && pu.created > sn.created
    }

    fun ckey(p: Payment) = "inc|${p.sourceId}|${p.date}|${p.title}"

    fun today(state: AppState): LocalDate =
        state.fakeToday?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: LocalDate.now()

    /**
     * Расчёт. Если в ближайших трёх периодах денег не хватает даже при нуле на жизнь — досрочка этих периодов
     * сама уменьшается на нехватку (начиная с ближайшей к ней), и расчёт повторяется.
     */
    fun compute(state: AppState): Result {
        var st = state
        var r = computeOnce(st)
        val cuts = HashMap<String, Pair<Long, Long>>()
        for (iter in 0 until 4) {
            val cur = r.now.period.idx
            val bad = r.periods.drop(cur).take(3).firstOrNull { it.endMoney < -100 } ?: break
            var need = -bad.endMoney
            val add = HashMap<String, Long>()
            for (pi in bad.idx downTo cur) {
                val p = r.periods[pi]
                for (it in p.items.filter { it.kind == ItemKind.PREPAY && it.key.startsWith("pre|") && !it.date.isBefore(r.today) && it.amount > 0 }) {
                    if (need <= 0) break
                    val key = it.key.removePrefix("pre|")
                    val cut = min(it.amount, need)
                    add[key] = it.amount - cut; need -= cut
                    cuts[key] = (cuts[key]?.first ?: it.amount) to (it.amount - cut)
                }
            }
            if (add.isEmpty()) break
            st = st.copy(prepayOverride = st.prepayOverride + add)
            r = computeOnce(st)
        }
        return if (cuts.isEmpty()) r else r.copy(prepayCut = cuts)
    }

    private fun computeOnce(state: AppState): Result {
        val start = YearMonth.parse(state.startMonth)
        val H = state.horizonMonths.coerceIn(12, 240)
        val (bd1, bd2) = bounds(state)
        val NP = H * 3
        val today = today(state)
        val curYm = YearMonth.from(today)
        fun billActive(b: Bill, ym: YearMonth): Boolean =
            (b.months.isEmpty() || ym.monthValue in b.months) &&
                (b.from == null || !ym.isBefore(runCatching { YearMonth.parse(b.from) }.getOrDefault(ym))) &&
                (b.to == null || !ym.isAfter(runCatching { YearMonth.parse(b.to) }.getOrDefault(ym)))
        val cardIdsAll = state.loans.filter { it.kind == LoanKind.CARD }.map { it.id }.toSet()
        // регулярные переводы на кредитку — как плановые переводы каждый месяц
        val allPlans = state.plans + state.bills.filter { it.toId in cardIdsAll }.flatMap { b ->
            (0 until H).mapNotNull { m ->
                val ym = start.plusMonths(m.toLong())
                if (!billActive(b, ym)) null
                else state.billPaid["${b.id}|$ym"].let { ov ->
                    // своя сумма в этом месяце заменяет «весь долг»
                    PlannedItem("bill|${b.id}|$ym", b.name, "🔁", ov ?: b.amount, ym.atDay(b.day.coerceIn(1, ym.lengthOfMonth())).toString(),
                        accountId = b.accountId, payoffLoanId = b.toId, payoffFull = b.full && ov == null)
                }
            }
        }
        val infl = state.capital.inflationPct / 100
        val strategies = state.strategies

        // досрочка по периодам: overrides + остаток лимита в последнем периоде
        val prepayP = HashMap<String, Long>() // "sid|m|q"
        val canP = HashMap<String, Long>()
        // досрочка идёт в период, где день досрочки текущего по очереди кредита
        val preTarget = HashMap<String, Loan?>()
        val extraEff = HashMap<String, Long>()
        val sim = simulate(state.loans, strategies, start, Engine.LOAN_MONTHS, H, state.confirmed,
            onTarget = { m, s, l -> preTarget["${s.id}|$m"] = l }, targetOverride = state.prepayTarget,
            extras = state.extraPrepays, modeOverride = state.prepayMode, extraEff = extraEff) { m, s, cap ->
            if (m >= H) cap else {
                val ym = start.plusMonths(m.toLong())
                val qT = preTarget["${s.id}|$m"]?.let { qOfDay(prepayDate(it, ym).dayOfMonth, bd1, bd2) } ?: 2
                val fixedOther = (0..2).filter { it != qT }.sumOf { state.prepayOverride["${s.id}|$m|$it"] ?: 0L }
                var used = 0L
                for (q in 0..2) {
                    val key = "${s.id}|$m|$q"
                    canP[key] = if (q == qT) (cap - fixedOther).coerceAtLeast(0) else 0L
                    val v = state.prepayOverride[key] ?: if (q == qT) (cap - fixedOther).coerceAtLeast(0) else 0L
                    prepayP[key] = v; used += v
                }
                used
            }
        }
        val noPre = simulate(state.loans, strategies, start, Engine.LOAN_MONTHS, H, state.confirmed) { _, _, _ -> 0L }
        val closeIdx: Map<String, Int?> = strategies.associate { s ->
            val ts = sim.tracks.filter { it.loan.strategyId == s.id && it.loan.priority > 0 }
            s.id to (if (ts.isEmpty() || ts.any { it.closeMonth == null }) null else ts.maxOf { it.closeMonth!! })
        }
        val payments = Salary.payments(state, start, start.plusMonths((H - 1).toLong()))
        val capFrom = state.capital.from?.let { runCatching { YearMonth.parse(it) }.getOrNull() }
        // доход месяца — для «% от дохода» и «% от свободных денег»
        val incomeM = LongArray(H) { m ->
            val ym = start.plusMonths(m.toLong())
            payments.filter { YearMonth.from(it.date) == ym }.sumOf { state.confirmed[ckey(it)] ?: it.amount }
        }
        // заполняются ниже (кредитки); freeFor вызывается уже после этого
        val cardAuto = ArrayList<Triple<LocalDate, Long, Loan>>()
        val payoffEff = HashMap<String, Long>()
        fun freeFor(m: Int): Long {
            val ym = start.plusMonths(m.toLong())
            val loansM = sim.tracks.sumOf { it.months.getOrNull(m)?.pmt ?: 0.0 }.roundToLong() +
                cardAuto.filter { YearMonth.from(it.first) == ym }.sumOf { it.second }
            val billsM = state.bills.filter { billActive(it, ym) && it.toId == null }.sumOf { it.amount }
            val preM = strategies.sumOf { st -> (0..2).sumOf { q -> prepayP["${st.id}|$m|$q"] ?: 0L } }
            val plansM = allPlans.filter { runCatching { YearMonth.from(LocalDate.parse(it.date)) == ym }.getOrDefault(false) }
                .sumOf { payoffEff[it.id] ?: it.amount }
            return (incomeM.getOrElse(m) { 0L } - loansM - billsM - preM - plansM).coerceAtLeast(0)
        }
        fun saveFor(m: Int): Long {
            val ym = start.plusMonths(m.toLong())
            val on = capFrom == null || !ym.isBefore(capFrom)
            val cp = state.capital
            val mode = state.saveModeNow
            var v = if (!on) 0L else when (mode) {
                1 -> cp.monthly
                2 -> Math.round(incomeM.getOrElse(m) { 0L } * cp.pctIncome / 100)
                3 -> Math.round(freeFor(m) * cp.pctFree / 100)
                else -> 0L
            }
            if (mode == 4 || (cp.saveMode < 0 && cp.afterDebts)) for (s in strategies) {
                val f = closeIdx[s.id] ?: continue
                if (m > f) v += s.monthly + state.loans.filter { it.strategyId == s.id && it.priority > 0 }.sumOf { it.payment }
            }
            return v
        }

        val accName = state.accounts.associate { it.id to it.name }
        val cardLoans = state.loans.filter { it.kind == LoanKind.CARD }
        val strategyLoanIds = state.loans.filter { it.strategyId != null && it.priority > 0 }.map { it.id }.toSet()

        // стартовые деньги
        val firstStart = start.atDay(1)
        // несколько вводов за один день — действует последний (исправление), остальные остаются в истории
        // вводы остатков по порядку: по дате, в один день — по времени ввода (каждый — новое состояние счетов)
        val snaps = state.snapshots.mapNotNull { s -> runCatching { LocalDate.parse(s.date) to s }.getOrNull() }
            .sortedWith(compareBy({ it.first }, { it.second.created }))
        fun snKey(sn: Snapshot) = sn.id.ifEmpty { "${sn.date}#${sn.created}" }
        // база — последний ввод остатков до начала плана; если его нет — первый ввод внутри плана (новый пользователь)
        val base = snaps.lastOrNull { it.first.isBefore(firstStart) } ?: snaps.firstOrNull()
        val cut: LocalDate? = base?.first?.takeIf { !it.isBefore(firstStart) }
        val baseIdx = if (base == null) -1 else snaps.indexOf(base)
        fun afterBase(i: Int) = i > baseIdx
        var money = base?.second?.let { state.rub(it.balances) { a -> a.inBudget } } ?: 0L
        val cardDebt = HashMap<String, Long>()
        cardLoans.forEach { cardDebt[it.id] = base?.second?.cardDebts?.get(it.id) ?: it.balance }

        // ---- кредитные карты: обязательные платежи, проценты после льготного периода, погашения
        data class CardEv(val date: LocalDate, val delta: Long)
        val cardTimeline = HashMap<String, MutableList<CardEv>>()
        val cardInterest = HashMap<String, Long>()
        val snapCorr = HashMap<String, Long>()
        for (c in cardLoans) {
            var debt = (cardDebt[c.id] ?: 0L).toDouble()
            val tl = ArrayList<CardEv>(); cardTimeline[c.id] = tl
            val gs = c.graceStart?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            val ge = if (gs != null && c.graceDays > 0) gs.plusDays(c.graceDays.toLong()) else null
            val pays = (0 until H).map { m -> val ym = start.plusMonths(m.toLong()); ym.atDay(c.day.coerceIn(1, ym.lengthOfMonth())) }
            val offs = allPlans.filter { it.payoffLoanId == c.id }
                .mapNotNull { p -> runCatching { LocalDate.parse(p.date) }.getOrNull()?.let { it to p } }
                .filter { !it.first.isBefore(firstStart) && (cut == null || it.first.isAfter(cut)) }.sortedBy { it.first }
            // остатки впервые введены внутри плана: долг на эту дату уже учитывает всё, что было до неё
            var last = cut ?: firstStart.minusDays(1); var paidSince = 0.0; var total = 0.0
            var retroDone = ge == null || !ge.isAfter(firstStart)
            var oi = 0
            // покупки с кредитки увеличивают долг
            val cbuys = state.purchases.filter { it.accountId == c.id && (base == null || posted(it, base.second)) }
                .mapNotNull { pu -> runCatching { LocalDate.parse(pu.date) }.getOrNull()?.let { it to pu.amount } }.sortedBy { it.first }
            var bi = 0
            var pending = 0.0
            // ввод фактического долга по карте: с этой даты считаем от него (проценты, обязательный платёж, «весь долг»)
            val csnaps = snaps.withIndex().filter { (i, p) -> c.id in p.second.cardDebts && !p.first.isBefore(firstStart) && afterBase(i) }.map { it.value }
            var si = 0
            var prevSnap: LocalDate? = base?.first
            fun applySnap(d: LocalDate, sn: Snapshot) {
                if (debt > 0.5 && (ge == null || d.isAfter(ge))) {
                    val accFrom = if (ge != null && ge.isAfter(last)) ge else last
                    pending += debt * c.ratePct / 100 / 365 * ChronoUnit.DAYS.between(accFrom, d).coerceAtLeast(0)
                    last = maxOf(last, d)
                }
                // траты с отметкой «ещё не списана» в введённый долг не вошли
                val notIn = state.purchases.filter { pu -> pu.accountId == c.id && runCatching { LocalDate.parse(pu.date) }.getOrNull()?.let { !it.isAfter(d) && (prevSnap == null || it.isAfter(prevSnap)) } == true && posted(pu, sn) }.sumOf { it.amount }
                val fact = (sn.cardDebts[c.id] ?: 0L) + notIn
                val corr = fact - debt.roundToLong()
                debt = fact.toDouble()
                if (debt <= 0.5) { pending = 0.0; paidSince = 0.0 }
                if (corr != 0L) { tl.add(CardEv(d, corr)); snapCorr["${c.id}|${snKey(sn)}"] = corr }
                prevSnap = d
            }
            for (pd in pays) {
                if (cut != null && !pd.isAfter(cut)) continue
                while (true) {
                    val tb = if (bi < cbuys.size && !cbuys[bi].first.isAfter(pd)) cbuys[bi].first else null
                    val to = if (oi < offs.size && !offs[oi].first.isAfter(pd)) offs[oi].first else null
                    val ts = if (si < csnaps.size && csnaps[si].first.isBefore(pd)) csnaps[si].first else null
                    if (tb != null && (to == null || !tb.isAfter(to)) && (ts == null || !tb.isAfter(ts))) {
                        val (bd, ba) = cbuys[bi]; bi++
                        // проценты на прежний долг — до даты покупки, дальше на новый
                        if (debt > 0.5 && (ge == null || bd.isAfter(ge))) {
                            val accFrom = if (ge != null && ge.isAfter(last)) ge else last
                            pending += debt * c.ratePct / 100 / 365 * ChronoUnit.DAYS.between(accFrom, bd).coerceAtLeast(0)
                        }
                        if (debt <= 0.5 || ge == null || bd.isAfter(ge)) last = maxOf(last, bd)
                        debt += ba; tl.add(CardEv(bd, ba))
                    } else if (to != null && (ts == null || !to.isAfter(ts))) {
                        val (d, p) = offs[oi]; oi++
                        // проценты на прежний долг — до даты погашения, дальше на уменьшенный
                        if (debt > 0.5 && (ge == null || d.isAfter(ge))) {
                            val accFrom = if (ge != null && ge.isAfter(last)) ge else last
                            pending += debt * c.ratePct / 100 / 365 * ChronoUnit.DAYS.between(accFrom, d).coerceAtLeast(0)
                            last = maxOf(last, d)
                        }
                        if (p.payoffFull && debt > 0.5 && (ge == null || d.isAfter(ge))) {
                            // весь долг: банк начислит проценты на дату погашения
                            var acc = pending
                            pending = 0.0
                            if (!retroDone && c.retroInterest) { acc += debt * c.ratePct / 100 / 365 * c.graceDays; retroDone = true }
                            debt += acc; total += acc; if (acc >= 0.5) tl.add(CardEv(d, acc.roundToLong()))
                        }
                        val want = if (p.payoffFull) Math.round(debt) else p.amount
                        val eff = min(want.toDouble(), debt).roundToLong().coerceAtLeast(0)
                        payoffEff[p.id] = eff; debt -= eff; paidSince += eff; tl.add(CardEv(d, -eff))
                    } else if (ts != null) { applySnap(ts, csnaps[si].second); si++ }
                    else break
                }
                if (debt <= 0.5) { paidSince = 0.0; last = pd; pending = 0.0; continue }
                var interest = pending; pending = 0.0
                if (ge == null || pd.isAfter(ge)) {
                    val accFrom = if (ge != null && ge.isAfter(last)) ge else last
                    interest += debt * c.ratePct / 100 / 365 * ChronoUnit.DAYS.between(accFrom, pd).coerceAtLeast(0)
                    if (!retroDone && c.retroInterest) interest += debt * c.ratePct / 100 / 365 * c.graceDays
                    retroDone = true
                }
                debt += interest; total += interest
                if (interest >= 0.5) tl.add(CardEv(pd, interest.roundToLong()))
                val req = min(debt, ceil((debt - interest) * c.minPct / 100) + interest)
                val auto = (req - paidSince).coerceAtLeast(0.0).roundToLong()
                if (auto > 0) { cardAuto.add(Triple(pd, auto, c)); debt -= auto; tl.add(CardEv(pd, -auto)) }
                paidSince = 0.0; last = pd
            }
            while (oi < offs.size) { val p = offs[oi].second; oi++; payoffEff[p.id] = 0L }
            cardInterest[c.id] = total.roundToLong()
        }
        fun cardDebtAt(id: String, d: LocalDate): Long =
            ((cardDebt[id] ?: 0L) + (cardTimeline[id]?.filter { !it.date.isAfter(d) }?.sumOf { it.delta } ?: 0L)).coerceAtLeast(0)

        // ---- отложено на цели (деньги лежат на бюджетных счетах)
        val fundPlanned = ArrayList<Triple<LocalDate, Long, Fund>>()
        val fundDone = HashMap<String, YearMonth?>()
        for (fd in state.funds) {
            val from = fd.from?.let { runCatching { YearMonth.parse(it) }.getOrNull() } ?: start
            val opsD = fd.ops.mapNotNull { o -> runCatching { LocalDate.parse(o.date) to o.amount }.getOrNull() }
            var planned = 0L
            var done: YearMonth? = null
            for (m in 0 until H) {
                val ym = start.plusMonths(m.toLong()); val d = ym.atDay((bd2 + 1).coerceAtMost(ym.lengthOfMonth()))
                val cur = opsD.filter { !it.first.isAfter(d) }.sumOf { it.second } + planned
                if (fd.target > 0 && cur >= fd.target) { if (done == null) done = ym; continue }
                val dl = fd.deadline?.let { runCatching { YearMonth.parse(it) }.getOrNull() }
                if (ym.isBefore(from)) continue
                val need = if (dl != null && fd.target > 0) {
                    if (ym.isAfter(dl)) 0L else { val left = (dl.year * 12 + dl.monthValue) - (ym.year * 12 + ym.monthValue) + 1; ceil((fd.target - cur).toDouble() / left).toLong() }
                } else fd.monthly - opsD.filter { YearMonth.from(it.first) == ym && it.second > 0 }.sumOf { it.second }
                if (need <= 0) continue
                val add = if (fd.target > 0) min(need, fd.target - cur) else need
                if (add > 0) { fundPlanned.add(Triple(d, add, fd)); planned += add }
                if (fd.target > 0 && cur + add >= fd.target && done == null) done = ym
            }
            fundDone[fd.id] = done
        }
        fun fundInBudget(fd: Fund) = state.acc(fd.accountId)?.inBudget ?: true
        fun fundAt(fd: Fund, d: LocalDate): Long =
            fd.ops.sumOf { o -> if (runCatching { !LocalDate.parse(o.date).isAfter(d) }.getOrDefault(false)) o.amount else 0L } +
                fundPlanned.filter { it.third.id == fd.id && !it.first.isAfter(d) }.sumOf { it.second }
        fun earmarked(d: LocalDate): Long = state.funds.filter { fundInBudget(it) }.sumOf { fundAt(it, d) }
        base?.let { money -= earmarked(it.first) }

        // предварительно: потоки периодов (без жизни)
        data class Flow(val start: LocalDate, val end: LocalDate, val items: List<PeriodItem>, val income: Long, val loanPay: Long, val bills: Long, val plans: Long, val prepay: Long, val save: Long, val fund: Long, val preBy: Map<String, Long>, val canBy: Map<String, Long>, val cash: Long? = null)
        val flows = ArrayList<Flow>(NP)
        // вклады и накопительные счета со ставкой: проценты по годам → НДФЛ платится сам по уведомлению до 1 декабря следующего года
        val rateAcc = state.accounts.filter { !it.inBudget && it.ratePct > 0 }
        val rateIds = rateAcc.map { it.id }.toSet()
        val depStart = base?.second?.balances?.let { b -> rateAcc.sumOf { a -> (b[a.id] ?: 0L) * state.rate(a.currency) } } ?: 0.0
        val depRate = if (rateAcc.isEmpty()) 0.0 else {
            val w = base?.second?.balances?.let { b -> rateAcc.sumOf { (b[it.id] ?: 0L).toDouble() } } ?: 0.0
            if (w > 0) rateAcc.sumOf { it.ratePct * (base!!.second.balances[it.id] ?: 0L) } / w else rateAcc.map { it.ratePct }.average()
        }
        var depBal = depStart
        val depInt = HashMap<Int, Double>()
        // месяцы года начала плана до старта — оценка по стартовому остатку
        if (depStart > 0 && start.monthValue > 1) depInt[start.year] = depStart * depRate / 1200 * (start.monthValue - 1)
        for (m in 0 until H) {
            val ym = start.plusMonths(m.toLong())
            for (q in 0..2) {
                val (ps, pe) = periodRange(ym, q, bd1, bd2)
                val items = ArrayList<PeriodItem>()
                val ps_ = payments.filter { !it.date.isBefore(ps) && !it.date.isAfter(pe) }
                val inc = ps_.sumOf { state.confirmed[ckey(it)] ?: it.amount }
                ps_.forEach { items.add(PeriodItem(ItemKind.INCOME, it.title, state.confirmed[ckey(it)] ?: it.amount, it.date, it.sourceId, state.confirmed.containsKey(ckey(it)), it.emoji, accName[it.accountId] ?: "", it.accountId, ckey(it), it.amount)) }
                var lp = 0L; var loanIn = 0L
                for (t in sim.tracks) {
                    val r = t.months.getOrNull(m) ?: continue
                    val skippedM = ym.toString() in t.loan.skips && r.bo > 0.5
                    if (r.pmt <= 0.5 && !skippedM) continue
                    val day = t.loan.day.coerceAtMost(ym.lengthOfMonth())
                    if (qOfDay(day, bd1, bd2) != q) continue
                    val k = "loan|${t.loan.id}|${ym.atDay(day)}"
                    val a = state.confirmed[k] ?: r.pmt.roundToLong(); lp += a
                    items.add(PeriodItem(ItemKind.LOAN, if (skippedM) "${t.loan.title} — платёж перенесён" else t.loan.title, a, ym.atDay(day), t.loan.id, state.confirmed.containsKey(k), if (skippedM) "⏸" else "🏦", accName[t.loan.accountId] ?: "", t.loan.accountId, k, r.pmt.roundToLong()))
                }
                for (fl in state.loans) {
                    if (!fl.isFuture || !fl.receiveToAccount) continue
                    val sd = runCatching { LocalDate.parse(fl.startDate) }.getOrNull() ?: continue
                    if (sd.isBefore(ps) || sd.isAfter(pe) || (cut != null && !sd.isAfter(cut))) continue
                    loanIn += fl.balance
                    items.add(PeriodItem(ItemKind.INCOME, "Получен кредит: ${fl.title}", fl.balance, sd, fl.id, false, "🏦", accName[fl.accountId] ?: "", fl.accountId))
                }
                for ((cd, ca, c) in cardAuto) {
                    if (cd.isBefore(ps) || cd.isAfter(pe)) continue
                    val k = "card|${c.id}|$cd"
                    val a = state.confirmed[k] ?: ca
                    lp += a
                    items.add(PeriodItem(ItemKind.LOAN, "${c.title}: обязательный платёж", a, cd, c.id, state.confirmed.containsKey(k), "💳", accName[c.accountId] ?: "", c.accountId, k, ca))
                }
                var bl = 0L
                if (ym.monthValue == 12 && q == qOfDay(1, bd1, bd2)) {
                    val y = ym.year - 1
                    val tax = depInt[y]?.let { i -> (i - state.capital.taxFreeInterest).coerceAtLeast(0.0) * 0.13 }?.roundToLong() ?: 0L
                    if (tax > 0) {
                        val key = "deptax|$y"
                        val a = state.billPaid[key] ?: tax; bl += a
                        items.add(PeriodItem(ItemKind.BILL, "НДФЛ с процентов по вкладам за $y", a, ym.atDay(1), "deptax", state.billPaid.containsKey(key), "🧾", "", "", key, tax))
                    }
                }
                var billSave = 0L
                for (b in state.bills) {
                    if (!billActive(b, ym)) continue
                    if (b.toId in cardIdsAll) continue // идёт через перевод на кредитку
                    val toAcc = b.toId?.let { state.acc(it) }
                    if (toAcc != null && toAcc.inBudget) continue // между своими бюджетными счетами — на бюджет не влияет
                    val day = b.day.coerceIn(1, ym.lengthOfMonth())
                    if (qOfDay(day, bd1, bd2) != q) continue
                    val key = "${b.id}|$ym"
                    val planned = if (infl == 0.0 || !ym.isAfter(curYm)) b.amount else Math.round(b.amount * Math.pow(1 + infl, (((ym.year - curYm.year) * 12 + ym.monthValue - curYm.monthValue) / 12).toDouble()))
                    val a = state.billPaid[key] ?: planned
                    if (toAcc != null) { billSave += a; items.add(PeriodItem(ItemKind.SAVE, b.name, a, ym.atDay(day), b.id, state.billPaid.containsKey(key), "🔁", accName[b.accountId] ?: "", b.accountId, key, planned)) }
                    else { bl += a; items.add(PeriodItem(ItemKind.BILL, b.name, a, ym.atDay(day), b.id, state.billPaid.containsKey(key), b.emoji, accName[b.accountId] ?: "", b.accountId, key, planned)) }
                }
                var pl = 0L
                for (p in allPlans) {
                    val d = runCatching { LocalDate.parse(p.date) }.getOrNull() ?: continue
                    if (d.isBefore(ps) || d.isAfter(pe)) continue
                    val a = payoffEff[p.id] ?: p.amount
                    if (a <= 0L) continue
                    pl += a
                    val bk = if (p.id.startsWith("bill|")) p.id.removePrefix("bill|") else ""
                    items.add(PeriodItem(ItemKind.PLAN, p.name, a, d, p.id, bk.isNotEmpty() && state.billPaid.containsKey(bk), p.emoji, accName[p.accountId] ?: "", p.accountId,
                        bk, if (bk.isNotEmpty()) state.bills.firstOrNull { it.id == bk.substringBefore("|") }?.amount else null))
                }
                var pr = 0L
                val preBy = HashMap<String, Long>(); val canBy = HashMap<String, Long>()
                for (s in strategies) {
                    val v = prepayP["${s.id}|$m|$q"] ?: 0L
                    preBy[s.id] = v; canBy[s.id] = canP["${s.id}|$m|$q"] ?: 0L; pr += v
                    val preAcc = preTarget["${s.id}|$m"]?.accountId ?: ""
                    // на какие кредиты идёт досрочка этого месяца
                    val preNames = sim.tracks.filter { it.loan.strategyId == s.id && (it.months.getOrNull(m)?.prepay ?: 0.0) > 0.5 }
                        .sortedByDescending { it.months[m].prepay }.map { it.loan.title }
                        .ifEmpty { listOfNotNull(preTarget["${s.id}|$m"]?.title) }
                    val pk = "pre|${s.id}|$m|$q"
                    val preDay = preTarget["${s.id}|$m"]?.let { prepayDate(it, ym) }?.takeIf { !it.isBefore(ps) && !it.isAfter(pe) } ?: ps
                    if (v > 0) items.add(PeriodItem(ItemKind.PREPAY, "Досрочно → " + preNames.joinToString(", ").ifEmpty { s.name }, v, preDay, s.id, state.confirmed.containsKey(pk), "⚡", accName[preAcc] ?: "", preAcc, pk, canP["${s.id}|$m|$q"]))
                }
                // разовые досрочки на кредит
                for (e in state.extraPrepays) {
                    val ed = runCatching { LocalDate.parse(e.date) }.getOrNull() ?: continue
                    if (ed.isBefore(ps) || ed.isAfter(pe) || (cut != null && !ed.isAfter(cut))) continue
                    val a = extraEff[e.id] ?: 0L
                    if (a <= 0) continue
                    pr += a
                    val ln = state.loans.firstOrNull { it.id == e.loanId }
                    items.add(PeriodItem(ItemKind.PREPAY, "Досрочно → ${ln?.title ?: "кредит"}", a, ed, e.id, false, "⚡", accName[e.accountId] ?: "", e.accountId, "xpre|${e.id}"))
                }
                var sv = (if (q == 2) saveFor(m) else 0L) + billSave
                if (sv - billSave > 0) items.add(PeriodItem(ItemKind.SAVE, "В накопления", sv - billSave, ym.atDay((bd2 + 1).coerceAtMost(ym.lengthOfMonth())), null, false, "🌱"))
                // переводы между бюджетом и накоплениями меняют деньги бюджета
                var trIn = 0L
                for (t in state.transfers) {
                    val td = runCatching { LocalDate.parse(t.date) }.getOrNull() ?: continue
                    if (td.isBefore(ps) || td.isAfter(pe)) continue
                    val fb = state.acc(t.from)?.inBudget ?: true; val tb = state.acc(t.to)?.inBudget ?: true
                    if (fb && !tb) { sv += t.amount; items.add(PeriodItem(ItemKind.SAVE, "Перевод в накопления: ${accName[t.to] ?: ""}", t.amount, td, t.id, true, "🔁", accName[t.from] ?: "", t.from)) }
                    else if (!fb && tb) { trIn += t.amount; items.add(PeriodItem(ItemKind.INCOME, "Из накоплений: ${accName[t.from] ?: ""}", t.amount, td, t.id, true, "🔁", accName[t.to] ?: "", t.to)) }
                }
                var fdSum = 0L
                for ((fdD, fdA, fd) in fundPlanned) if (!fdD.isBefore(ps) && !fdD.isAfter(pe) && fundInBudget(fd)) {
                    fdSum += fdA; items.add(PeriodItem(ItemKind.FUND, "Отложить: ${fd.name}", fdA, fdD, fd.id, false, fd.emoji, accName[fd.accountId] ?: "", fd.accountId))
                }
                for (fd in state.funds) if (fundInBudget(fd)) for (o in fd.ops) {
                    val od = runCatching { LocalDate.parse(o.date) }.getOrNull() ?: continue
                    if (od.isBefore(ps) || od.isAfter(pe) || (base != null && !od.isAfter(base.first))) continue
                    fdSum += o.amount
                    items.add(PeriodItem(ItemKind.FUND, (if (o.amount >= 0) "Отложил: " else "Взял из «") + fd.name + (if (o.amount < 0) "»" else ""), o.amount, od, fd.id, true, fd.emoji, accName[fd.accountId] ?: "", fd.accountId))
                }
                items.sortBy { it.date }
                if (rateAcc.isNotEmpty()) {
                    // пополнения вкладов: план накоплений и переводы на счета со ставкой; снятия — переводы с них
                    depBal += items.filter { it.kind == ItemKind.SAVE && (it.refId == null || state.transfers.any { t -> t.id == it.refId && t.to in rateIds } || state.bills.any { b -> b.id == it.refId && b.toId in rateIds }) }.sumOf { it.amount }
                    depBal -= state.transfers.filter { t -> t.from in rateIds && runCatching { LocalDate.parse(t.date) }.getOrNull()?.let { !it.isBefore(ps) && !it.isAfter(pe) } == true }.sumOf { it.amount }
                    if (q == 2) {
                        val i = depBal.coerceAtLeast(0.0) * depRate / 1200
                        depBal += i
                        depInt[ym.year] = (depInt[ym.year] ?: 0.0) + i
                    }
                }
                if (cut != null && !ps.isAfter(cut)) {
                    // всё, что было до первого ввода остатков, уже учтено в них: показываем, но в движение денег не берём
                    val after = items.filter { it.date.isAfter(cut) }
                    fun sumK(l: List<PeriodItem>, k: ItemKind) = l.filter { it.kind == k }.sumOf { it.amount }
                    val cash = sumK(after, ItemKind.INCOME) - sumK(after, ItemKind.LOAN) - sumK(after, ItemKind.BILL) - sumK(after, ItemKind.PLAN) - sumK(after, ItemKind.PREPAY) - sumK(after, ItemKind.SAVE) - sumK(after, ItemKind.FUND)
                    flows.add(Flow(ps, pe, items, sumK(items, ItemKind.INCOME), sumK(items, ItemKind.LOAN), sumK(items, ItemKind.BILL), sumK(items, ItemKind.PLAN), sumK(items, ItemKind.PREPAY), sumK(items, ItemKind.SAVE), sumK(items, ItemKind.FUND), preBy, canBy, cash))
                } else flows.add(Flow(ps, pe, items, inc + loanIn + trIn, lp, bl, pl, pr, sv, fdSum, preBy, canBy))
            }
        }

        // префиксы для ровной суммы на жизнь
        val surplus = LongArray(NP) { flows[it].cash ?: (flows[it].income - flows[it].loanPay - flows[it].bills - flows[it].plans - flows[it].prepay - flows[it].save - flows[it].fund) }
        // периоды целиком до первого ввода остатков — история: на жизнь в них не распределяем
        // период, где впервые введены остатки, — только оставшиеся дни: что было до ввода, неизвестно
        val cutFrom: LocalDate? = cut?.let { c ->
            val entered = base!!.second.created.takeIf { it > 0 }?.let { java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneId.systemDefault()).toLocalDate() }
            if (entered == c) c else c.plusDays(1)
        }
        val weight = DoubleArray(NP) { val f = flows[it]
            val from = if (cutFrom != null && cutFrom.isAfter(f.start)) cutFrom else f.start
            if (from.isAfter(f.end)) 0.0 else (ChronoUnit.DAYS.between(from, f.end) + 1).toDouble() / f.start.lengthOfMonth() }
        // ---- «на жизнь»: ступеньки от фиксированной точки ----
        // Ровная сумма держится до самой «узкой» точки впереди (там денег впритык), после неё — следующая ступенька.
        // Ступеньки считаются от начала плана, поэтому не «плывут» с каждым новым периодом; меняются только от фактов.
        val lset = state.live
        val hz = if (lset.horizonMonths <= 0) NP else lset.horizonMonths * 3
        val manualL = LongArray(NP) { p -> state.liveOverride["${p / 3}|${p % 3}"] ?: -1L }
        val growth = lset.growthPct / 100
        fun gf(p: Int): Double = if (growth == 0.0) 1.0 else Math.pow(1 + growth, (flows[p].start.year - today.year).coerceAtLeast(0).toDouble())
        val wgt = DoubleArray(NP) { p -> if (manualL[p] >= 0) 0.0 else weight[p] * gf(p) }
        val S = DoubleArray(NP + 1); val W = DoubleArray(NP + 1)
        for (p in 0 until NP) { S[p + 1] = S[p] + surplus[p] - manualL[p].coerceAtLeast(0); W[p + 1] = W[p] + wgt[p] }
        class Stair(val rate: DoubleArray, val bind: IntArray, val win: IntArray)
        fun stair(from: Int, m0: Double, firstEnd: Int?): Stair {
            val rate = DoubleArray(NP); val bind = IntArray(NP) { -1 }; val win = IntArray(NP)
            var st = from; var M = m0; var wEnd = firstEnd ?: (from + hz)
            while (st < NP) {
                val end = min(NP, max(wEnd, st + 1))
                var best = Double.MAX_VALUE; var bk = -1
                for (k in st until end) {
                    val wd = W[k + 1] - W[st]
                    if (wd <= 1e-9) continue
                    val r = (M + S[k + 1] - S[st]) / wd
                    if (r <= best) { best = r; bk = k }   // при равенстве — дальняя точка: ступенька длиннее
                }
                if (bk < 0) { for (i in st until end) win[i] = end; M += S[end] - S[st]; st = end; wEnd = st + hz; continue }
                val rr = max(0.0, best)
                for (i in st..bk) { rate[i] = rr; bind[i] = bk; win[i] = end }
                M += S[bk + 1] - S[st] - rr * (W[bk + 1] - W[st])
                st = bk + 1; wEnd = st + hz
            }
            return Stair(rate, bind, win)
        }
        val anchor = (0 until NP).firstOrNull { weight[it] > 0 } ?: 0
        val plan = stair(anchor, money + S[anchor] - S[0], null)
        val cIdx = flows.indexOfFirst { !today.isBefore(it.start) && !today.isAfter(it.end) }.let { if (it < 0) (if (today.isBefore(firstStart)) 0 else NP) else it }
        var cur: Stair = plan
        var expectedNext = money

        val periods = ArrayList<Period>(NP)
        for (p in 0 until NP) {
            val f = flows[p]; val m = p / 3; val q = p % 3
            val startMoney = money
            // факт расходится с планом (перерасход, другой доход) — по выбранному правилу
            val dev = startMoney - expectedNext
            // перерасход или экономия — факт: ступенька пересчитывается от фактических денег
            if (p >= cIdx && p > anchor) {
                if (p == cIdx) cur = stair(p, startMoney.toDouble(), plan.win[p])
                else if (abs(dev) > 1) cur = stair(p, startMoney.toDouble(), cur.win[p])
            }
            val stp = if (p >= cIdx) cur else plan
            val bindK = stp.bind[p]
            val rec = if (wgt[p] == 0.0) 0L else max(0L, floor(stp.rate[p] * wgt[p]).toLong()) // вниз: округление не уводит остаток в минус
            val manual = state.liveOverride["$m|$q"]
            val fixed = if (lset.fixedMonthly > 0 && weight[p] > 0) (lset.fixedMonthly * weight[p] * gf(p)).roundToLong() else null
            val live = manual ?: fixed ?: rec

            val purchases = state.purchases.filter { pu -> runCatching { LocalDate.parse(pu.date) }.getOrNull()?.let { !it.isBefore(f.start) && !it.isAfter(f.end) } == true && (cut == null || posted(pu, base!!.second)) }
            val snapIx = snaps.indices.lastOrNull { i -> val sd = snaps[i].first; !sd.isBefore(f.start) && !sd.isAfter(f.end) && (base == null || afterBase(i)) }
            val snap = snapIx?.let { snaps[it] }
            // поправки долга по кредиткам по вводам этого периода до выбранного
            fun corrIn(): Long = if (snapIx == null) 0L else (0..snapIx).filter { i -> !snaps[i].first.isBefore(f.start) && afterBase(i) }
                .sumOf { i -> cardLoans.sumOf { c -> snapCorr["${c.id}|${snKey(snaps[i].second)}"] ?: 0L } }
            var spentKnown: Long
            var recon: Recon? = null
            // денег больше расчёта (раньше потратили меньше, чем выделялось) — не «траты наоборот», а излишек: он уходит на следующие периоды
            var extra = 0L
            if (snap != null) {
                val d = snap.first
                val live_ = f.items.filter { cut == null || it.date.isAfter(cut) }
                val outTo = live_.filter { it.kind != ItemKind.INCOME && !it.date.isAfter(d) }.sumOf { it.amount }
                val inTo = live_.filter { it.kind == ItemKind.INCOME && !it.date.isAfter(d) }.sumOf { it.amount }
                val moneyS = state.rub(snap.second.balances) { a -> a.inBudget } - earmarked(d)
                var cardDelta = 0L
                // расхождение введённого долга по картам с расчётом — неучтённые траты с карт
                cardDelta += corrIn()
                val cardIds = cardLoans.map { it.id }.toSet()
                val cardBuys = purchases.filter { it.accountId in cardIds && !LocalDate.parse(it.date).isAfter(d) && !posted(it, snap.second) }.sumOf { it.amount }
                val spentFact = startMoney + inTo - outTo - moneyS + cardDelta + cardBuys
                val recCash = purchases.filter { it.accountId !in cardIds && !LocalDate.parse(it.date).isAfter(d) && !posted(it, snap.second) }.sumOf { it.amount }
                val earm = earmarked(d)
                val cAct = cardLoans.sumOf { c -> snap.second.cardDebts[c.id] ?: cardDebtAt(c.id, d) }
                recon = Recon(d, startMoney + inTo - outTo - recCash + earm, moneyS + earm, cAct - cardDelta, cAct)
                val after = purchases.filter { posted(it, snap.second) }.sumOf { it.amount }
                extra = (-recon.unrecorded).coerceAtLeast(0)
                spentKnown = spentFact + after + extra
            } else {
                spentKnown = purchases.sumOf { it.amount }
            }
            // траты с кредитки — это траты на жизнь, но деньги со счетов уходят позже, платежами по карте (они уже в расходах)
            val cardIdsP = cardLoans.map { it.id }.toSet()
            var cardCons = purchases.filter { it.accountId in cardIdsP }.sumOf { it.amount }
            if (snap != null) cardCons += corrIn()
            val past = f.end.isBefore(today)
            val endMoney = if (past && snap != null) startMoney + surplus[p] - spentKnown + cardCons + extra
            else startMoney + surplus[p] - max(live, spentKnown) + cardCons + extra
            money = endMoney
            expectedNext = startMoney + surplus[p] - live + cardCons

            // долг на конец периода
            val hi = f.end.dayOfMonth
            var dS = 0.0; var dA = 0.0
            for (t in sim.tracks) {
                val r = t.months.getOrNull(m) ?: continue
                val b = if (q == 2) r.b2 else if (t.loan.day.coerceAtMost(f.end.lengthOfMonth()) <= hi) r.b1 else r.bo
                dA += b; if (t.loan.id in strategyLoanIds) dS += b
            }
            val cd = cardLoans.sumOf { cardDebtAt(it.id, f.end) }
            periods.add(Period(p, m, q, f.start, f.end, f.income, f.loanPay, f.bills, f.plans, f.prepay, f.save, f.fund, f.preBy, f.canBy,
                live, rec, manual != null, startMoney, endMoney, purchases.sumOf { it.amount }, spentKnown,
                snap?.first, cd, dS.roundToLong(), (dA + cd).roundToLong(), f.items, if (bindK >= 0 && weight[p] > 0) flows[bindK].end else null, bindK >= 0 && bindK == stp.win[p] - 1 && stp.win[p] < NP, recon))
        }

        val months = (0 until H).map { m ->
            val ps = periods.subList(m * 3, m * 3 + 3)
            val closed = sim.tracks.filter { it.closeMonth == m }.map { it.loan.title }
            MonthSum(m, start.plusMonths(m.toLong()), ps,
                ps.sumOf { it.income }, ps.sumOf { it.loanPay }, ps.sumOf { it.bills }, ps.sumOf { it.plans }, ps.sumOf { it.prepay }, ps.sumOf { it.save }, ps.sumOf { it.fund },
                ps.sumOf { it.live }, ps[0].startMoney, ps[2].endMoney, ps[2].debtStrategyEnd, ps[2].debtAllEnd,
                ps.sumOf { it.loanPay + it.bills }, closed)
        }

        val stratFinish = strategies.associate { s -> s.id to closeIdx[s.id]?.let { start.plusMonths(it.toLong()) } }
        val allFinish = if (sim.tracks.any { it.closeMonth == null }) null else sim.tracks.maxOfOrNull { it.closeMonth!! }?.let { start.plusMonths(it.toLong()) }

        val curIdx = periods.indexOfFirst { !today.isBefore(it.start) && !today.isAfter(it.end) }.let { if (it < 0) (if (today.isBefore(firstStart)) 0 else periods.lastIndex) else it }
        val cp = periods[curIdx]
        val spentNow = if (cp.snapshotDate != null) cp.spentKnown else state.purchases.filter { pu ->
            runCatching { LocalDate.parse(pu.date) }.getOrNull()?.let { !it.isBefore(cp.start) && !it.isAfter(today) } == true && (cut == null || posted(pu, base!!.second))
        }.sumOf { it.amount }
        val dayOf = (ChronoUnit.DAYS.between(cp.start, today) + 1).toInt().coerceIn(1, cp.days)
        val daysLeft = (cp.days - dayOf + 1).coerceAtLeast(1)
        val left = cp.live - spentNow
        val nextPay = payments.firstOrNull { it.date.isAfter(today) }
        val nextDate = nextPay?.date
        val nextSum = payments.filter { it.date == nextPay?.date }.sumOf { it.amount }
        val now = NowInfo(cp, today, dayOf, daysLeft, spentNow, left, left / daysLeft, if (cp.days > 0) cp.live / cp.days else 0,
            nextDate, nextSum)

        // оценка остатков на сегодня
        val lastSnap = snaps.lastOrNull { !it.first.isAfter(today) }
        val accNow = HashMap<String, Long>()
        if (lastSnap != null) {
            accNow.putAll(lastSnap.second.balances)
            val from = lastSnap.first
            fun add(acc: String, v: Long) {
                val a = state.acc(acc) ?: return
                val r = state.rate(a.currency); if (r <= 0) return
                accNow[acc] = (accNow[acc] ?: 0L) + Math.round(v / r)
            }
            for (p in periods) {
                if (p.end.isBefore(from) || p.start.isAfter(today)) continue
                for (it in p.items) {
                    if (!it.date.isAfter(from) || it.date.isAfter(today) || it.accountId.isEmpty()) continue
                    when (it.kind) {
                        ItemKind.INCOME -> add(it.accountId, it.amount)
                        ItemKind.FUND -> {}
                        ItemKind.SAVE -> if (it.accountId.isNotEmpty()) add(it.accountId, -it.amount)
                        ItemKind.PLAN -> add(it.accountId, -it.amount)
                        else -> add(it.accountId, -it.amount)
                    }
                }
            }
            for (pu in state.purchases) {
                val d = runCatching { LocalDate.parse(pu.date) }.getOrNull() ?: continue
                if (posted(pu, lastSnap.second) && !d.isAfter(today)) add(pu.accountId, -pu.amount)
            }
            for (t in state.transfers) {
                val d = runCatching { LocalDate.parse(t.date) }.getOrNull() ?: continue
                if (d.isAfter(from) && !d.isAfter(today)) {
                    val fb = state.acc(t.from)?.inBudget ?: true; val tb = state.acc(t.to)?.inBudget ?: true
                    if (fb && tb) { if (t.from.isNotEmpty()) add(t.from, -t.amount); if (t.to.isNotEmpty()) add(t.to, t.amount) }
                    else if (fb && !tb) add(t.to, t.amount)      // бюджетная сторона — в строках выше
                    else if (!fb && tb) add(t.from, -t.amount)
                    else { add(t.from, -t.amount); add(t.to, t.amount) }
                }
            }
        }
        // ---- хватит ли на каждой карте на её платежи в ближайшие 45 дней (траты на жизнь не известно с какой карты — не учитываем)
        val accShort = ArrayList<AccShort>()
        run {
            val budgetAcc = state.accounts.filter { it.inBudget && it.currency == "RUB" }.map { it.id }.toSet()
            if (budgetAcc.isEmpty()) return@run
            // только текущий период и два следующих
            val lastP = (curIdx + 2).coerceAtMost(periods.lastIndex)
            if (curIdx > lastP) return@run
            val horizon = periods[lastP].end
            fun pIdx(d: LocalDate) = (curIdx..lastP).firstOrNull { !d.isBefore(periods[it].start) && !d.isAfter(periods[it].end) } ?: lastP
            val bal = HashMap<String, Long>().apply { budgetAcc.forEach { put(it, accNow[it] ?: 0L) } }
            data class Ev(val date: LocalDate, val acc: String, val delta: Long, val title: String)
            val evs = ArrayList<Ev>()
            for (p in periods.subList(curIdx, lastP + 1)) for (it in p.items) {
                if (!it.date.isAfter(today) || it.date.isAfter(horizon) || it.accountId !in budgetAcc || it.kind == ItemKind.FUND) continue
                evs.add(Ev(it.date, it.accountId, if (it.kind == ItemKind.INCOME) it.amount else -it.amount, it.title))
            }
            for (t in state.transfers) {
                val d = runCatching { LocalDate.parse(t.date) }.getOrNull() ?: continue
                if (!d.isAfter(today) || d.isAfter(horizon)) continue
                if (t.from in budgetAcc && t.to in budgetAcc) { evs.add(Ev(d, t.from, -t.amount, "перевод")); evs.add(Ev(d, t.to, t.amount, "перевод")) }
            }
            val start0 = HashMap(bal)
            val minBal = HashMap(bal)
            val sorted = evs.sortedWith(compareBy<Ev>({ it.date }, { -it.delta }))
            // по счёту и периоду: первая дата нехватки, самая большая нехватка, все платежи, на которые не хватило
            data class Acc(var first: LocalDate, var worst: Long, var last: Ev, val titles: LinkedHashSet<String>)
            val found = LinkedHashMap<Pair<String, Int>, Acc>()
            for (e in sorted) {
                val b = (bal[e.acc] ?: 0L) + e.delta; bal[e.acc] = b
                if (b < (minBal[e.acc] ?: 0L)) minBal[e.acc] = b
                if (e.delta < 0 && b < 0) {
                    val k = e.acc to pIdx(e.date)
                    val a = found.getOrPut(k) { Acc(e.date, 0, e, LinkedHashSet()) }
                    a.worst = maxOf(a.worst, -b); a.last = e; a.titles += e.title
                }
            }
            val spare = minBal.mapValues { (k, v) -> minOf(v, start0[k] ?: 0L).coerceAtLeast(0) } +
                state.accounts.filter { !it.inBudget && it.currency == "RUB" }.associate { it.id to (accNow[it.id] ?: 0L).coerceAtLeast(0) }
            for ((k, a) in found) {
                val steps = sorted.filter { it.acc == k.first && !it.date.isAfter(a.last.date) }.let { l -> l.take(l.indexOf(a.last) + 1) }.map { Triple(it.date, it.title, it.delta) }
                accShort.add(AccShort(a.first, k.first, a.worst, a.titles.first(), start0[k.first] ?: 0L, steps, spare, k.second, a.titles.toList()))
            }
        }
        val fundNow = state.funds.associate { it.id to fundAt(it, today) }
        val cardNow = cardLoans.associate { it.id to cardDebtAt(it.id, today) }

        return Result(start, periods, months, sim, sim.totalInterest.roundToLong() + cardInterest.values.sum(), noPre.totalInterest.roundToLong(),
            stratFinish, allFinish, today, now, periods.firstOrNull()?.startMoney ?: 0, base?.first, payments, closeIdx,
            accNow, lastSnap?.first, fundNow, fundDone, state.funds.associate { f -> f.id to (fundPlanned.firstOrNull { it.third.id == f.id && !it.first.isBefore(today) }?.second ?: 0L) }, cardAuto.map { Triple(it.first, it.second, it.third.id) }, cardInterest, cardNow,
            payoffEff.toMap(),
            periods.drop(curIdx).take(36).firstOrNull { it.endMoney < -100 }?.let { it.end to -it.endMoney }, accountShort = accShort)
    }

    /** Сценарий: другой порядок погашения в стратегии. Возвращает переплату по её кредитам и месяц закрытия. */
    fun orderScenario(state: AppState, strategyId: String, order: List<String>): Pair<Long, YearMonth?> {
        val start = YearMonth.parse(state.startMonth)
        val loans = state.loans.map { l -> val i = order.indexOf(l.id); if (l.strategyId == strategyId && i >= 0) l.copy(priority = i + 1) else l }
        val out = simulate(loans, state.strategies, start, LOAN_MONTHS) { _, _, cap -> cap }
        val ts = out.tracks.filter { it.loan.strategyId == strategyId && it.loan.priority > 0 }
        val interest = ts.sumOf { t -> t.months.sumOf { it.interest } }.roundToLong()
        val fin = if (ts.isEmpty() || ts.any { it.closeMonth == null }) null else start.plusMonths(ts.maxOf { it.closeMonth!! }.toLong())
        return interest to fin
    }

    /** Сценарий: переплата и дата закрытия стратегии при другой сумме досрочки. */
    fun scenario(state: AppState, strategyId: String, monthly: Long): Pair<Long, YearMonth?> {
        val start = YearMonth.parse(state.startMonth)
        val strategies = state.strategies.map { if (it.id == strategyId) it.copy(monthly = monthly) else it }
        val out = simulate(state.loans, strategies, start, LOAN_MONTHS) { _, _, cap -> cap }
        val ts = out.tracks.filter { it.loan.strategyId == strategyId && it.loan.priority > 0 }
        val interest = ts.sumOf { t -> t.months.sumOf { it.interest } }.roundToLong()
        val fin = if (ts.isEmpty() || ts.any { it.closeMonth == null }) null else start.plusMonths(ts.maxOf { it.closeMonth!! }.toLong())
        return interest to fin
    }
}
