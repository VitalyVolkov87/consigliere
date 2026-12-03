package com.wolfpaw.consigliere3.core.debt

import com.wolfpaw.consigliere3.core.Date
import com.wolfpaw.consigliere3.core.Kop
import com.wolfpaw.consigliere3.core.YearMonth
import com.wolfpaw.consigliere3.core.divRound
import com.wolfpaw.consigliere3.core.model.AccountId
import com.wolfpaw.consigliere3.core.model.Bp
import com.wolfpaw.consigliere3.core.model.CardTerms
import com.wolfpaw.consigliere3.core.model.GraceMode
import com.wolfpaw.consigliere3.core.model.cashCommission
import com.wolfpaw.consigliere3.core.model.of

/**
 * Условия снятия наличных и переводов с карты (FIN-CARD-CASH): своя годовая ставка, комиссия - доля суммы,
 * но не меньше минимума, и льгота: да - срок как у покупок, нет - проценты со дня снятия.
 * Нет условий снятия - снятие считается обычной покупкой.
 */
data class CardCashTerms(
    val rateBp: Bp = Bp(0),
    val feeBp: Bp = Bp(0),
    val feeMin: Kop = Kop(0),
    val grace: Boolean = false,
) {
    init {
        require(feeBp.v <= 10_000) { "комиссия не больше 100%: $feeBp" }
        require(feeMin.v >= 0) { "минимальная комиссия не может быть отрицательной" }
    }

    /** Комиссия за снятие или перевод [amount]: процент от суммы, но не меньше минимума (одно правило с моделью). */
    fun fee(amount: Kop): Kop = cashCommission(amount, feeBp, feeMin)
}

/** Условия карты с даты, по образцу условий кредита: запись действует до следующей. Прошлое не переписывается. */
data class CardChange(
    val from: Date,
    val rateBp: Bp,
    val minPctBp: Bp,
    val minFixed: Kop,
    /** Ставка снятия; null - не менялась. */
    val cashRateBp: Bp? = null,
)

/**
 * Условия карты целиком: то, что лежит в модели ([CardTerms]), плюс то, что модель не хранит -
 * условия снятия и смены условий с даты. Долг карты здесь не живёт: он один и приходит из [com.wolfpaw.consigliere3.core.model.Account.debt].
 */
data class CardPlan(
    val terms: CardTerms,
    val cash: CardCashTerms? = null,
    val changes: List<CardChange> = emptyList(),
) {
    private fun changeAt(d: Date): CardChange? = changes.filter { it.from <= d }.maxByOrNull { it.from }

    /** Годовая ставка после льготы на день [d]. */
    fun rateOn(d: Date): Bp = changeAt(d)?.rateBp ?: terms.rateBp

    /** Доля минимального платежа от основного долга на день [d]. */
    fun minPctOn(d: Date): Bp = changeAt(d)?.minPctBp ?: terms.minPctBp

    /** Фиксированная часть минимального платежа на день [d]. */
    fun minFixedOn(d: Date): Kop = changeAt(d)?.minFixed ?: terms.minFixed

    /** Ставка снятия на день [d]; без условий снятия - обычная ставка. */
    fun cashRateOn(d: Date): Bp = changes.filter { it.from <= d && it.cashRateBp != null }.maxByOrNull { it.from }?.cashRateBp
        ?: cash?.rateBp
        ?: rateOn(d)

    /** Выписка, в которую попадает покупка [d]: ближайшая не раньше этой даты. Покупка в день выписки идёт в эту же выписку. */
    fun statementOf(d: Date): Date {
        val s = d.ym.day(terms.statementDay)
        return if (s >= d) s else d.ym.next().day(terms.statementDay)
    }

    /**
     * Срок льготы покупки от даты [purchase]; null - льготы нет.
     * По календарным месяцам: месяц покупки считается первым, срок - конец N-го месяца.
     * От выписки: ближайшая выписка плюс дни. От покупки: дата покупки плюс дни.
     */
    fun deadline(purchase: Date): Date? = when {
        terms.grace <= 0 -> null
        terms.mode == GraceMode.MONTHS -> {
            var ym = purchase.ym
            repeat(terms.grace - 1) { ym = ym.next() }
            ym.last
        }
        terms.mode == GraceMode.STATEMENT -> statementOf(purchase).plusDays(terms.grace.toLong())
        else -> purchase.plusDays(terms.grace.toLong())
    }

    /** Новые условия с даты [from]; что не задано, берётся из условий на эту дату. */
    fun changedFrom(from: Date, rateBp: Bp? = null, minPctBp: Bp? = null, minFixed: Kop? = null, cashRateBp: Bp? = null): CardPlan {
        val carried = changes.filter { it.from <= from && it.from != from && it.cashRateBp != null }.maxByOrNull { it.from }?.cashRateBp
        val next = CardChange(from, rateBp ?: rateOn(from), minPctBp ?: minPctOn(from), minFixed ?: minFixedOn(from), cashRateBp ?: carried)
        return copy(changes = (changes.filter { it.from != from } + next).sortedBy { it.from })
    }

    /** Убрать запись условий с даты [from]: будущую смену, которую банк не подтвердил. */
    fun withoutChangeFrom(from: Date): CardPlan = copy(changes = changes.filter { it.from != from })

    /** Сумма строк банка без минимумов: столько долга банк распределяет по срокам. */
    val linesTotal: Kop get() = Kop(terms.lines.filter { !it.min }.sumOf { it.amount.v })

    /** Сумма строк-минимумов: столько банк требует внести к своим датам. */
    val minLinesTotal: Kop get() = Kop(terms.lines.filter { it.min }.sumOf { it.amount.v })

    /**
     * Минимум по основному долгу меньше процентов за месяц по снятию без льготы: платя только минимум,
     * долг снятия не уменьшается. Без минимума или без снятия - false.
     */
    fun minBelowCashInterest(principal: Kop, cashBearing: Kop, d: Date): Boolean {
        if (cashBearing.v <= 0 || (minPctOn(d).v == 0 && minFixedOn(d).v == 0L)) return false
        val min = minOf(principal.v, maxOf(principal.of(minPctOn(d)).v, minFixedOn(d).v))
        return min < divRound(cashBearing.v * cashRateOn(d).v, 120_000L)
    }
}

/** Группа покупок с одним сроком на конец дня. [deadline] = null - срока нет. [planned] - группа из строк банка. [cash] - снятие и переводы. */
data class CardGroup(
    val deadline: Date?,
    val principal: Kop,
    val interest: Kop,
    val lost: Boolean,
    val planned: Boolean,
    val cash: Boolean = false,
)

/** Состояние карты на конец дня. [accrued] - всего начислено процентов с начала расчёта, вместе с уже погашенными. */
data class CardState(val date: Date, val groups: List<CardGroup>, val accrued: Kop) {
    val principal: Kop get() = Kop(groups.sumOf { it.principal.v })
    val interest: Kop get() = Kop(groups.sumOf { it.interest.v })
    val debt: Kop get() = principal + interest

    /** Часть основного долга, на которую идут проценты. */
    val bearing: Kop get() = Kop(groups.filter { it.lost }.sumOf { it.principal.v })

    /** Льгота действует, если проценты не идут ни на какую часть долга. */
    val graceActive: Boolean get() = bearing.v == 0L
}

/** Минимальный платёж к дате [due]: сколько требовалось, сколько внесено и пропущен ли он. */
data class CardMin(val due: Date, val required: Kop, val paid: Kop, val missed: Boolean)

/** Платёж по карте целиком: сколько ушло со счетов, включая часть, которая гасит покупки жизни и в план не входит. */
data class CardEvent(val date: Date, val amount: Kop, val minimum: Boolean)

/** Вид строки плана по карте. */
enum class CardFlowKind { DEADLINE, MINIMUM, PREPAY }

/**
 * Строка плана по карте. [inPlan] = true - проценты, группы из строк банка и досрочка в снятие без льготы:
 * это входит в обязательное месяца. false - основной долг записанных покупок: покупка уже уменьшила деньги
 * на жизнь в свой день, второй раз план её не тратит.
 */
data class CardFlow(val date: Date, val amount: Kop, val kind: CardFlowKind, val title: String, val inPlan: Boolean)

/** Покупка по карте. [cash] - снятие наличных или перевод с карты: своя ставка и комиссия. */
data class CardPurchase(val date: Date, val amount: Kop, val cash: Boolean = false) {
    init { require(amount.v > 0) { "покупка должна быть положительной: $amount" } }
}

/** Платёж по карте: перевод со своего счёта. */
data class CardPayment(val date: Date, val amount: Kop) {
    init { require(amount.v > 0) { "платёж должен быть положительным: $amount" } }
}

/**
 * Что подаётся в расчёт карты. Долг - одно поле [debt] (из `Account.debt`); строки банка в условиях
 * задают только сроки и минимумы и долг не создают и не отменяют (главное исправление третьей версии).
 * [payDeadlines] - план вносит остаток группы в её срок; [payMinimum] - вносит минимальный платёж.
 * [overrides] - суммы, которые план вносит вместо расчётных: ключи `pay:гггг-мм-дд` и `min:гггг-мм-дд`.
 */
data class CardInput(
    val plan: CardPlan,
    val name: String = "карта",
    val debt: Kop = Kop(0),
    /** Начало расчёта: дата, на которую долг [debt] верен. */
    val from: Date,
    val to: Date,
    val purchases: List<CardPurchase> = emptyList(),
    val payments: List<CardPayment> = emptyList(),
    val payDeadlines: Boolean = true,
    val payMinimum: Boolean = true,
    val overrides: Map<String, Kop> = emptyMap(),
) {
    init {
        require(to >= from) { "конец расчёта раньше начала" }
        require(debt.v >= 0) { "долг карты не может быть отрицательным" }
    }
}

/** Расчёт карты: состояния по дням, строки плана, минимальные платежи и события. */
class CardRun(
    val plan: CardPlan,
    val name: String,
    val from: Date,
    val states: List<CardState>,
    val flows: List<CardFlow>,
    val mins: List<CardMin>,
    val events: List<CardEvent>,
) {
    fun at(d: Date): CardState =
        states[(d.epochDay - from.epochDay).coerceIn(0L, (states.size - 1).toLong()).toInt()]

    /** Долг на конец последнего посчитанного дня. */
    val debtEnd: Kop get() = states.last().debt

    /** Строки плана, которые входят в обязательное месяца. */
    val inPlan: List<CardFlow> get() = flows.filter { it.inPlan }

    /**
     * День, с которого долга на карте больше нет: первый день после последнего дня с долгом.
     * null - долг остаётся до конца расчёта.
     */
    fun closedOn(after: Date): Date? {
        val k = states.indexOfLast { it.debt.v > 0L }
        if (k >= 0 && k == states.lastIndex) return null
        val d = if (k < 0) from else states[k].date.plusDays(1)
        return maxOf(d, after)
    }

    /** Сколько долга на день [d] по расчёту: основной долг и проценты отдельно. */
    fun debtAt(d: Date): Kop = at(d).debt
}

/** Что стоит снять или перевести: комиссия и проценты. [graceUntil] - срок льготы снятия, null - льготы нет. */
data class CashQuote(val amount: Kop, val fee: Kop, val rateBp: Bp, val graceUntil: Date?, val monthInterest: Kop) {
    /** Комиссия плюс проценты за первый месяц, если льготы нет. */
    val firstMonth: Kop get() = fee + (if (graceUntil == null) monthInterest else Kop(0))
}

/**
 * Сколько стоит снять или перевести [amount] на дату [date]; null - у карты нет условий снятия.
 *
 * Проценты считаются на весь долг снятия, то есть на сумму вместе с комиссией (решение владельца 28.11,
 * B-02): комиссия тоже занятые у банка деньги. Поэтому первый месяц это комиссия плюс проценты
 * от суммы и комиссии.
 */
fun cashQuote(plan: CardPlan, amount: Kop, date: Date): CashQuote? {
    val c = plan.cash ?: return null
    val rate = plan.cashRateOn(date)
    val fee = c.fee(amount)
    return CashQuote(amount, fee, rate, if (c.grace) plan.deadline(date) else null, plan.monthInterest(amount + fee, rate))
}

private fun CardPlan.monthInterest(amount: Kop, rate: Bp): Kop = Kop(divRound(amount.v * rate.v, 120_000L))

// ---------------------------------------------------------------------------------------------
// Расчёт по дням
// ---------------------------------------------------------------------------------------------

/** Группа внутри расчёта: изменяемые остатки, проценты по годам и ставкам, история изменений долга. */
private class G(
    var deadline: Date?,
    val planned: Boolean,
    var lost: Boolean,
    val cash: Boolean = false,
    val credit: Boolean = false,
) {
    var principal = 0L
    var paid = 0L
    var extra = 0L

    /** Сумма «остаток × дни» по паре год и ставка: проценты = сумма × ставка / (365 или 366), округление один раз. */
    val bd = HashMap<Long, Long>()

    /** Изменения основного долга по датам: нужны, когда льгота теряется задним числом. */
    val ev = ArrayList<Pair<Date, Kop>>()
}

/** Как платёж разошёлся: проценты, основной долг групп из плана, основной долг записанных покупок. */
private class Paid(var interest: Kop = Kop(0), var plan: Kop = Kop(0), var cash: Kop = Kop(0)) {
    val total: Kop get() = interest + plan + cash

    /** Часть, которая входит в план: проценты и группы из строк банка. */
    val inPlan: Kop get() = interest + plan
}

private fun bdKey(year: Int, rateBp: Int): Long = year.toLong() * 1_000_000L + rateBp

private class Due(val due: Date, val required: Kop, val from: Date)

/** Событие дня: покупка или платёж. */
private sealed interface DayEvent {
    data class Buy(val purchase: CardPurchase) : DayEvent
    data class Pay(val amount: Kop) : DayEvent
}

/**
 * Расчёт карты по дням от даты [CardInput.from] до [CardInput.to].
 *
 * Покупка - рост долга; в льготу попадает группа с одним сроком. Проценты идут по дням на остаток группы,
 * потерявшей льготу: ставка каждого дня своя, поэтому смена ставки с даты учтена точно; делитель - 365 или 366.
 * Погашение: сначала проценты, потом основной долг по срокам (раньше срок - раньше платёж).
 * Пропущенный минимальный платёж снимает льготу со всех открытых групп со дня покупки.
 * Снятие и перевод с условиями снятия - отдельная группа со своей ставкой и комиссией.
 */
private class Sim(private val input: CardInput) {
    private val t = input.plan
    private val terms = t.terms
    private val s = input.from
    private val end = input.to
    private val at = maxOf(terms.linesAt ?: s, s)
    private var groups = ArrayList<G>()
    private val payments = ArrayList<Pair<Date, Kop>>()
    private val flows = ArrayList<CardFlow>()
    private val events = ArrayList<CardEvent>()
    private val mins = ArrayList<CardMin>()
    private val states = ArrayList<CardState>()
    private val dues = ArrayList<Due>()
    private var overdue = 0L
    private val pen = G(null, true, false)
    private val byDay = HashMap<Date, MutableList<DayEvent>>()
    private var next: Date = s
    private val prepaid = HashMap<Date, Kop>()
    private val prepaidDone = HashMap<Date, Kop>()

    init {
        input.purchases.forEach { byDay.getOrPut(maxOf(it.date, s)) { ArrayList() }.add(DayEvent.Buy(it)) }
        input.payments.forEach { byDay.getOrPut(maxOf(it.date, s)) { ArrayList() }.add(DayEvent.Pay(it.amount)) }
        // Долг на дату начала без срока - старый: проценты идут со следующего дня.
        val old = G(null, true, true)
        old.principal = input.debt.v
        if (old.principal > 0L) old.ev.add(s.plusDays(1) to input.debt)
        groups.add(old)
        groups.add(pen)
        terms.lines.filter { it.min && it.until > at }.forEach { dues.add(Due(it.until, it.amount, at)) }
    }

    /** День, с которого можно вносить досрочку. */
    val start: Date get() = s

    /** Посчитать дни до [to] включительно, но не дальше конца расчёта. */
    fun advance(to: Date) {
        while (next <= to && next <= end) {
            step(next, byDay[next] ?: emptyList())
            next = next.plusDays(1)
        }
    }

    fun run(): CardRun {
        advance(end)
        return CardRun(t, input.name, s, states, flows, mins, events)
    }

    /** Долг снятия без льготы на конец последнего посчитанного дня: столько можно погасить досрочно. */
    fun creditDebt(): Kop = Kop(groups.filter { it.credit }.sumOf { it.principal + owedInterest(it).v })

    /** Внести досрочку [x] в снятие без льготы в день [d]: возвращает внесённое на самом деле. */
    fun prepay(d: Date, x: Kop): Kop {
        prepaid[d] = Kop((prepaid[d]?.v ?: 0L) + x.v)
        advance(d)
        return prepaidDone[d] ?: Kop(0)
    }

    private fun accrued(g: G): Kop = Kop(g.extra + g.bd.entries.sumOf { e ->
        val year = (e.key / 1_000_000L).toInt()
        val rate = (e.key % 1_000_000L).toInt()
        divRound(e.value * rate, 10_000L * (if (Date.isLeap(year)) 366L else 365L))
    })

    /** Ставка группы на день [day]: снятие и переводы - своя, остальное - после льготы по истории условий. */
    private fun rateOf(g: G, day: Date): Int = if (g.cash) t.cashRateOn(day).v else t.rateOn(day).v

    private fun addBd(g: G, day: Date, bal: Kop) {
        val k = bdKey(day.y, rateOf(g, day))
        g.bd[k] = (g.bd[k] ?: 0L) + bal.v
    }

    private fun owedInterest(g: G): Kop = Kop(maxOf(0L, accrued(g).v - g.paid))
    private fun totalOwed(): Kop = Kop(groups.sumOf { it.principal + owedInterest(it).v })

    private fun step(d: Date, day: List<DayEvent>) {
        day.filterIsInstance<DayEvent.Buy>().forEach { purchase(it.purchase, d) }
        day.filterIsInstance<DayEvent.Pay>().forEach { pay(it.amount, d) }
        prepaid[d]?.let { prepayCredit(it, d) }
        var hit: List<G> = emptyList()
        if (d > s) {
            repayDeadlines(d)
            var short = 0L
            dues.filter { it.due == d }.forEach { short += handleDue(it, d).v }
            if (short > 0L) hit = missed(Kop(short))
            // Проценты за день на остаток в конце дня: день покупки входит, день погашения нет.
            groups.filter { it.lost && it.principal > 0L }.forEach { g -> addBd(g, d, Kop(g.principal)) }
            // Льготу теряет группа, не погашенная в срок; при пропущенном минимуме - группы по правилу карты.
            groups.filter { !it.lost && it.principal > 0L && (it.deadline == d || it in hit) }.forEach { lose(it, d) }
        }
        if (d == at && terms.lines.isNotEmpty()) reset(d)
        if (d > s && d == d.ym.day(terms.statementDay)) statement(d)
        states.add(snapshot(d))
    }

    private fun purchase(p: CardPurchase, d: Date) {
        val cash = t.cash != null && p.cash
        val noGrace = terms.grace <= 0 || (cash && t.cash?.grace != true)
        val dl = if (noGrace) null else t.deadline(p.date)
        val g = groups.firstOrNull { !it.planned && it.deadline == dl && it.lost == noGrace && it.cash == cash }
            ?: G(dl, false, noGrace, cash, credit = cash && noGrace).also { groups.add(it) }
        g.principal += p.amount.v
        g.ev.add(d to p.amount)
    }

    /**
     * Порядок погашения основного долга: сначала покупки или сначала снятие (как в договоре банка),
     * внутри - по срокам (раньше срок, раньше погашение), группы без срока последние.
     * По умолчанию сначала покупки: снятие под своей ставкой гасится последним, проценты не занижены.
     */
    private fun order(): List<G> = groups.sortedWith(
        compareBy<G>({ it.cash }, { it.deadline == null }, { it.deadline?.epochDay ?: 0L }, { !it.planned }),
    )

    /** Разнести [amount] по группам [gs]: сначала проценты, потом основной долг (353-ФЗ, ст. 5, п. 20). */
    private fun alloc(amount: Kop, gs: List<G>, d: Date): Paid {
        val r = Paid()
        var left = amount.v
        for (g in gs) {
            val x = minOf(left, owedInterest(g).v)
            if (x > 0L) {
                g.paid += x
                r.interest += Kop(x)
                left -= x
            }
        }
        for (g in gs) {
            val x = minOf(left, g.principal)
            if (x > 0L) {
                g.principal -= x
                g.ev.add(d to Kop(-x))
                left -= x
                if (g.planned || g.credit) r.plan += Kop(x) else r.cash += Kop(x)
            }
        }
        return r
    }

    /** Платёж по карте: сначала проценты, потом основной долг. */
    private fun pay(amount: Kop, d: Date): Paid {
        val r = alloc(amount, order(), d)
        if (r.total.v > 0L) payments.add(d to r.total)
        overdue = maxOf(0L, overdue - r.total.v)
        return r
    }

    /** Досрочка из очереди FIN-PAYOFF: [x] идёт в снятие без льготы, сначала в проценты, остаток в основной долг. */
    private fun prepayCredit(x: Kop, d: Date): Kop {
        val paid = alloc(x, groups.filter { it.credit }, d).total
        prepaidDone[d] = paid
        if (paid.v > 0L) flows.add(CardFlow(d, paid, CardFlowKind.PREPAY, "${input.name}: досрочно, снятие", true))
        return paid
    }

    /** Платёж одной суммой: в план идут проценты и группы из строк банка, покупки жизни - отдельной строкой. */
    private fun emit(d: Date, kind: CardFlowKind, title: String, r: Paid) {
        if (r.total.v <= 0L) return
        events.add(CardEvent(d, r.total, kind == CardFlowKind.MINIMUM))
        if (r.inPlan.v > 0L) flows.add(CardFlow(d, r.inPlan, kind, "${input.name}: $title", true))
        if (r.cash.v > 0L) flows.add(CardFlow(d, r.cash, kind, "${input.name}: $title покупок", false))
    }

    /** Плановое погашение групп, у которых срок сегодня: остаток группы и её проценты, если строку не правили. */
    private fun repayDeadlines(d: Date) {
        if (!input.payDeadlines) return
        val gs = order().filter { it.deadline == d && it.principal > 0L }
        if (gs.isEmpty()) return
        val need = Kop(gs.sumOf { it.principal + (if (it.lost) owedInterest(it).v else 0L) })
        val key = "pay:$d"
        val amt = minOf(need, input.overrides[key] ?: need)
        if (amt.v <= 0L) return
        val r = alloc(amt, gs, d)
        payments.add(d to r.total)
        emit(d, CardFlowKind.DEADLINE, "погашение", r)
    }

    /** Срок минимального платежа: недостающее по плану вносится в свою дату. Возвращает, сколько минимума не внесено. */
    private fun handleDue(due: Due, d: Date): Kop {
        val paid = Kop(payments.filter { it.first > due.from && it.first <= d }.sumOf { it.second.v })
        val need = due.required - paid
        var all = paid
        if (need.v > 0L && input.payMinimum) {
            val key = "min:$d"
            val want = input.overrides[key] ?: need
            val r = pay(want, d)
            emit(d, CardFlowKind.MINIMUM, "минимум", r)
            all += r.total
        }
        val short = due.required - all
        val missed = short.v > 0L && totalOwed().v > 0L
        mins.add(CardMin(d, due.required, all, missed))
        if (!missed) return Kop(0)
        val x = minOf(short, totalOwed())
        overdue += x.v
        return x
    }

    /**
     * Минимум не внесён: льготу теряют все открытые группы (правило «все открытые»), проценты начисляются задним
     * числом со дня покупки. Штраф за пропуск не считается: в модели данных его нет.
     */
    private fun missed(short: Kop): List<G> = groups.filter { it.principal > 0L }

    /** Льгота потеряна: проценты на остаток группы за каждый день с покупки по [d] включительно. */
    private fun lose(g: G, d: Date) {
        g.lost = true
        val first = g.ev.firstOrNull()?.first ?: return
        var x = maxOf(first, s.plusDays(1))
        var bal = 0L
        var k = 0
        while (k < g.ev.size && g.ev[k].first < x) { bal += g.ev[k].second.v; k++ }
        while (x <= d) {
            while (k < g.ev.size && g.ev[k].first <= x) { bal += g.ev[k].second.v; k++ }
            if (bal > 0L) addBd(g, x, Kop(bal))
            x = x.plusDays(1)
        }
    }

    /**
     * Строки банка на дату [d]: распределяют долг, который уже есть, по срокам строк - и только его.
     * Остаток сверх строк становится старым долгом без льготы (он дороже). Группы записанных покупок не трогаются.
     */
    private fun reset(d: Date) {
        val base = groups.filter { it.planned && it !== pen }
        var left = base.sumOf { it.principal }
        val carry = base.sumOf { accrued(it).v }
        val carryPaid = base.sumOf { it.paid }
        val next = ArrayList<G>()
        for (l in terms.lines.filter { !it.min && it.until > d }.sortedBy { it.until }) {
            val take = minOf(l.amount.v, left)
            if (take <= 0L) continue
            val g = G(l.until, true, false)
            g.principal = take
            g.ev.add(d.plusDays(1) to Kop(take))
            next.add(g)
            left -= take
        }
        val old = G(null, true, true)
        old.principal = left
        old.extra = carry
        old.paid = carryPaid
        if (left > 0L) old.ev.add(d.plusDays(1) to Kop(left))
        next.add(old)
        groups = ArrayList(groups.filter { !it.planned } + pen + next)
    }

    /**
     * Выписка: обязательный платёж - доля основного долга, не меньше фиксированной суммы, плюс начисленные
     * проценты, если банк не дал свою строку-минимум.
     */
    private fun statement(d: Date) {
        val minPct = t.minPctOn(d)
        val minFixed = t.minFixedOn(d)
        if (totalOwed().v <= 0L || (minPct.v == 0 && minFixed.v == 0L)) return
        val nextStatement = d.ym.next().day(terms.statementDay)
        if (terms.lines.any { it.min && it.until > at && it.until > d && it.until <= nextStatement }) return
        val principal = Kop(groups.sumOf { it.principal })
        val interest = Kop(groups.sumOf { owedInterest(it).v })
        val base = minOf(principal.v, maxOf(principal.of(minPct).v, minFixed.v))
        val req = minOf(totalOwed().v, base + interest.v + overdue)
        if (req <= 0L) return
        var due = d.ym.day(terms.minDay)
        if (due <= d) due = d.ym.next().day(terms.minDay)
        dues.add(Due(due, Kop(req), d))
    }

    private fun snapshot(d: Date): CardState {
        val gs = groups.filter { it.principal > 0L || owedInterest(it).v > 0L }
            .map { CardGroup(it.deadline, Kop(it.principal), owedInterest(it), it.lost, it.planned, it.cash) }
            .sortedWith(compareBy<CardGroup>({ it.deadline == null }, { it.deadline?.epochDay ?: 0L }))
        return CardState(d, gs, Kop(groups.sumOf { accrued(it).v }))
    }
}

/** Считать карту: долг один, строки банка только сроки (FIN-CARD-CASH, требование 29). */
fun cardRun(input: CardInput): CardRun = Sim(input).run()

/**
 * Очередь досрочки для карты (FIN-CARD-CASH): снятие и перевод без льготы гасится как кредит,
 * досрочка плана идёт в него по стратегии наравне с кредитами. Расчёт карты идёт по дням и по ходу очереди.
 * Один объект - один расчёт: сначала график кредитов, потом [finish].
 */
class CardQueue(private val input: CardInput, private val account: AccountId) : QueueDebt {
    private val sim = Sim(input)
    private val plans: CardPlan = input.plan

    /** Есть ли у карты снятие без льготы: только такой долг встаёт в очередь. */
    val active: Boolean = plans.cash.let { c -> c != null && (plans.terms.grace <= 0 || !c.grace) }

    override val ref: DebtRef = DebtRef.OfCard(account)
    override val rateBp: Bp = plans.cashRateOn(input.from)
    override val size: Kop = Kop(input.purchases.filter { it.cash }.sumOf { it.amount.v })

    override fun room(ym: YearMonth): Kop {
        if (!active) return Kop(0)
        val d = ym.day(20)
        if (d <= sim.start) return Kop(0)
        sim.advance(d.plusDays(-1))
        return sim.creditDebt()
    }

    override fun repay(ym: YearMonth, x: Kop): Kop = sim.prepay(ym.day(20), x)

    /** Досчитать карту до конца и вернуть расчёт. */
    fun finish(): CardRun = sim.run()
}

/**
 * Снятие или перевод [amount] с карты на дату [date]: сумма и комиссия двумя покупками-снятиями.
 * Комиссия увеличивает долг карты и считается по тем же условиям снятия (FIN-CARD-CASH). Расходом на жизнь
 * она не становится здесь: это дело операций и сверки, расчёт карты ведёт только долг.
 */
fun cashTake(plan: CardPlan, date: Date, amount: Kop): List<CardPurchase> {
    val fee = plan.cash?.fee(amount) ?: Kop(0)
    val main = CardPurchase(date, amount, cash = true)
    return if (fee.v > 0L) listOf(main, CardPurchase(date, fee, cash = true)) else listOf(main)
}
