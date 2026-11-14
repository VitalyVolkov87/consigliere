package com.wolfpaw.consigliere.core

/**
 * Кредитная карта с льготным периодом (задача №1).
 *
 * Покупки по карте — обычные записи на счёте карты: трата в части покупки, свои деньги не уменьшаются.
 * Погашение — перевод со своего счёта на карту: свои деньги и долг уменьшаются, жизнь не меняется.
 * Здесь считается только то, чего нет в обычных записях: группы покупок с одним сроком льготы, проценты,
 * минимальный платёж и плановые строки погашения.
 */

/** Как считается срок льготы покупки. */
enum class GraceMode {
    /** Календарные месяцы: покупки месяца гасятся до конца N-го месяца, считая месяц покупки (Сбер 120 дней — 4 месяца). */
    MONTHS,
    /** От выписки: ближайшая выписка после покупки плюс N дней. */
    STATEMENT,
    /** От покупки: дата покупки плюс N дней. */
    PURCHASE,
}

/**
 * Что бывает, если минимальный платёж не внесён (правило ждёт решения, поведение выбирается параметром карты).
 * [ALL_OPEN] — все открытые группы теряют льготу, проценты со дня покупки; [UNPAID_ONLY] — только группы, на которые пришёлся
 * невнесённый остаток (в порядке погашения: сначала проценты, потом основной долг по срокам); [KEEP_WITH_FINE] — льгота цела,
 * банк берёт штраф [CardTerms.missFine] плюс [CardTerms.missFineBp] от невнесённой суммы.
 */
enum class MissPolicy { ALL_OPEN, UNPAID_ONLY, KEEP_WITH_FINE }

/**
 * Порядок погашения частей долга карты, когда платёж меньше всего долга (FIN-CARD-CASH): как в договоре банка.
 * [PURCHASES_FIRST] — сначала покупки, снятие под своей ставкой гасится последним: проценты не занижены (по умолчанию, худший для плана случай);
 * [CASH_FIRST] — сначала снятие. Проценты в любом случае гасятся раньше основного долга. К сроку льготы план в обоих случаях вносит
 * всю оставшуюся сумму покупок этого срока, так что льгота не теряется.
 */
enum class RepayOrder { PURCHASES_FIRST, CASH_FIRST }

/**
 * Строка из банка. [min] = false: «без процентов: сумма, до даты» — группа с этим сроком;
 * [min] = true: «минимум: сумма, до даты» — минимальный платёж из банка.
 */
data class BankLine(val min: Boolean, val amount: Kop, val until: Date)

/**
 * Условия снятия наличных и переводов с карты (задача №14): своя годовая ставка [rateBp] (6000 = 60%), комиссия — [feePctBp] от суммы,
 * но не меньше [feeMin], и льгота [grace]: да — срок как у покупок ([CardTerms.mode], [CardTerms.grace]), нет — проценты со дня снятия.
 * Нет условий ([CardTerms.cash] = null) — снятие считается обычной покупкой (как было до задачи №14).
 */
data class CashTerms(val rateBp: Int = 0, val feePctBp: Int = 0, val feeMin: Kop = 0, val grace: Boolean = false) {
    init { require(rateBp >= 0 && feePctBp in 0..10_000 && feeMin >= 0) { "условия снятия: проценты" } }

    /** Комиссия за снятие или перевод [amount]: процент от суммы, но не меньше минимума; с нулевой суммы комиссии нет. */
    fun fee(amount: Kop): Kop = if (amount <= 0) 0 else maxOf(pct(amount, feePctBp), feeMin)
}

/**
 * Условия карты «с даты» (по образцу [LoanTerms]): запись действует с [from] до следующей. Ставка после льготы [rateBp],
 * минимальный платёж [minPctBp] и [minFixed]; [cashRateBp] — ставка снятия (null — не менялась). Прошлое не меняется.
 */
data class CardChange(val from: Date, val rateBp: Int, val minPctBp: Int, val minFixed: Kop, val cashRateBp: Int? = null)

/**
 * Условия карты. [grace] — месяцев для [GraceMode.MONTHS], дней для остальных; 0 — карта без льготы.
 * [rateBp] — годовая ставка после льготы, 2790 = 27,9%. Минимальный платёж — [minPctBp] от долга на дату выписки,
 * но не меньше [minFixed]; вносится до [minDay]-го числа после выписки.
 * Строки банка [lines] верны на дату [linesAt]: из них складываются группы только из долга на дату остатков,
 * остальной такой долг — без льготы; покупки, записанные после даты остатков, остаются своими группами.
 * [onMiss], [missFine], [missFineBp] — что бывает при пропуске минимального платежа.
 * [penaltyBp] — годовая неустойка на просроченный платёж с дня после даты платежа (3600 = 36%; 0 — не считать).
 * Обязательный платёж = [minPctBp] от основного долга (не меньше [minFixed]; если долга меньше — весь долг) плюс начисленные проценты и неустойка.
 * [cash] — условия снятия наличных и переводов (null — как покупка); [changes] — смена условий с даты (ставка, минимум, ставка снятия).
 * [repayOrder] — порядок погашения частей долга (покупки и снятие).
 */
data class CardTerms(
    val id: String,
    val mode: GraceMode = GraceMode.MONTHS,
    val grace: Int = 0,
    val statementDay: Int = 1,
    val rateBp: Int = 0,
    val minPctBp: Int = 0,
    val minFixed: Kop = 0,
    val minDay: Int = 25,
    val linesAt: Date? = null,
    val lines: List<BankLine> = emptyList(),
    val onMiss: MissPolicy = MissPolicy.ALL_OPEN,
    val missFine: Kop = 0,
    val missFineBp: Int = 0,
    val penaltyBp: Int = 0,
    val cash: CashTerms? = null,
    val changes: List<CardChange> = emptyList(),
    val repayOrder: RepayOrder = RepayOrder.PURCHASES_FIRST,
) {
    init {
        require(grace >= 0 && statementDay in 1..31 && minDay in 1..31) { "условия карты: дни" }
        require(rateBp >= 0 && minPctBp in 0..10_000 && minFixed >= 0) { "условия карты: проценты" }
        require(missFine >= 0 && missFineBp in 0..10_000) { "условия карты: штраф" }
    }

    /** Выписка, в которую попадает покупка [d]: ближайшая не раньше этой даты. Покупка в день выписки идёт в эту же выписку. */
    fun statementOf(d: Date): Date {
        val s = d.ym.day(statementDay)
        return if (s >= d) s else d.ym.next().day(statementDay)
    }

    private fun last(d: Date): CardChange? = changes.filter { it.from <= d }.maxByOrNull { it.from }

    /** Годовая ставка после льготы (bp) на день [d]. */
    fun rateOn(d: Date): Int = last(d)?.rateBp ?: rateBp

    /** Минимальный платёж на день [d]: процент от долга и не меньше суммы. */
    fun minPctOn(d: Date): Int = last(d)?.minPctBp ?: minPctBp
    fun minFixedOn(d: Date): Kop = last(d)?.minFixed ?: minFixed

    /** Ставка снятия (bp) на день [d]; без условий снятия — обычная ставка. */
    fun cashRateOn(d: Date): Int = changes.filter { it.from <= d && it.cashRateBp != null }.maxByOrNull { it.from }?.cashRateBp ?: cash?.rateBp ?: rateOn(d)

    /**
     * Минимум по основному долгу [principal] (процент, не меньше суммы, но не больше долга) меньше процентов за месяц (1/12 годовых)
     * по снятию без льготы [cashBearing]: платя только минимум, долг снятия не уменьшается. Без минимума или без снятия — false.
     */
    fun minBelowCashInterest(principal: Kop, cashBearing: Kop, d: Date): Boolean {
        if (cashBearing <= 0 || (minPctOn(d) == 0 && minFixedOn(d) == 0L)) return false
        val min = minOf(principal, maxOf(pct(principal, minPctOn(d)), minFixedOn(d)))
        return min < divRound(cashBearing * cashRateOn(d), 120_000L)
    }

    /**
     * Новые условия с даты [from]; что не задано, берётся из условий на эту дату. Запись с той же датой заменяется,
     * записи после [from] не трогаются.
     */
    fun changedFrom(from: Date, rateBp: Int? = null, minPctBp: Int? = null, minFixed: Kop? = null, cashRateBp: Int? = null): CardTerms {
        val next = CardChange(from, rateBp ?: rateOn(from), minPctBp ?: minPctOn(from), minFixed ?: minFixedOn(from),
            cashRateBp ?: changes.filter { it.from <= from && it.from != from && it.cashRateBp != null }.maxByOrNull { it.from }?.cashRateBp)
        return copy(changes = (changes.filter { it.from != from } + next).sortedBy { it.from })
    }

    /** Убрать запись условий с даты [from] (будущую смену, которую банк не подтвердил). */
    fun withoutChangeFrom(from: Date): CardTerms = copy(changes = changes.filter { it.from != from })

    /** Срок льготы покупки от даты [purchase]; null — льготы нет. */
    fun deadline(purchase: Date): Date? = when {
        grace <= 0 -> null
        mode == GraceMode.MONTHS -> { var ym = purchase.ym; repeat(grace - 1) { ym = ym.next() }; ym.last }
        mode == GraceMode.STATEMENT -> statementOf(purchase).plusDays(grace.toLong())
        else -> purchase.plusDays(grace.toLong())
    }
}

/** Шаблон банка: только заполняет режим и срок, остальное правится вручную. */
data class CardTemplate(val name: String, val mode: GraceMode, val grace: Int, val minPctBp: Int? = null, val minFixed: Kop? = null, val penaltyBp: Int? = null)

object CardTemplates {
    val all = listOf(
        // Сбер: обязательный платёж 3% от основного долга, не меньше 150 ₽ (ИУ п. 6.1); неустойка 36% годовых (в общих условиях ставка
        // не заполнена, 36% взято из статьи Т—Ж о карте Сбера со 120 днями); срок 120 дней = 4 месяца, считая месяц покупки.
        CardTemplate("Сбер, 120 дней", GraceMode.MONTHS, 4, 300, rub(150), 3600),
        CardTemplate("55 дней от выписки", GraceMode.STATEMENT, 55),
        CardTemplate("50 дней от покупки", GraceMode.PURCHASE, 50),
    )
    fun apply(t: CardTerms, tpl: CardTemplate) = t.copy(mode = tpl.mode, grace = tpl.grace, minPctBp = tpl.minPctBp ?: t.minPctBp,
        minFixed = tpl.minFixed ?: t.minFixed, penaltyBp = tpl.penaltyBp ?: t.penaltyBp)
}

/** Группа покупок с одним сроком на конец дня. [deadline] = null — срока нет. [planned] — погашение входит в план. [cash] — снятие и переводы со своей ставкой. */
data class CardGroup(val deadline: Date?, val principal: Kop, val interest: Kop, val lost: Boolean, val planned: Boolean, val cash: Boolean = false)

/** Состояние карты на конец дня. [accrued] — всего начислено процентов с даты остатков (с уже погашенными). */
data class CardState(val date: Date, val groups: List<CardGroup>, val accrued: Kop) {
    val principal: Kop get() = groups.sumOf { it.principal }
    val interest: Kop get() = groups.sumOf { it.interest }
    val debt: Kop get() = principal + interest
    /** Часть основного долга, на которую идут проценты. */
    val bearing: Kop get() = groups.filter { it.lost }.sumOf { it.principal }
    /** Льгота действует, если проценты не идут ни на какую часть долга. */
    val graceActive: Boolean get() = bearing == 0L
}

/** Минимальный платёж к дате [due]: сколько требовалось, сколько внесено и пропущен ли он. */
data class CardMin(val due: Date, val required: Kop, val paid: Kop, val missed: Boolean)

/**
 * Платёж по карте целиком: [ref] — ключ для правок и отметок (`cardpay:`/`cardmin:`), [amount] — вся сумма,
 * включая ту часть, что гасит покупки жизни и в план не входит.
 */
data class CardEvent(val ref: String, val date: Date, val amount: Kop, val min: Boolean)

/**
 * Расчёт карты по дням от даты остатков до конца плана. [flows] — плановые строки: в плане проценты и группы из строк банка,
 * вне плана (только деньги) основной долг записанных покупок. [events] — те же платежи, собранные целиком.
 */
class CardRun(val terms: CardTerms, val account: String, val from: Date, val states: List<CardState>, val flows: List<Flow>, val mins: List<CardMin>,
              val events: List<CardEvent> = emptyList()) {
    fun at(d: Date): CardState = states[(d.epochDay - from.epochDay).coerceIn(0L, (states.size - 1).toLong()).toInt()]

    /**
     * День, с которого долга на карте больше нет (и не будет до конца расчёта): первый день после последнего дня с долгом.
     * null — долг остаётся до конца расчёта; [after] — не раньше этого дня (долга нет уже сейчас — сам [after]).
     */
    fun closedOn(after: Date): Date? {
        val k = states.indexOfLast { it.debt > 0 }
        val d = if (k < 0) from else states[k].date.plusDays(1)
        return if (k >= 0 && k == states.lastIndex) null else maxOf(d, after)
    }
}

object CardLedger {
    /** Запись сверки, у которой нет покупок: рост долга карты «Без категории» (решение 9В). */
    const val UNRECORDED = "Без категории"
    const val RECONCILE_NOTE = "Разница при сверке"

    /**
     * Ссылка плановой строки: cardpay и cardmin — проценты и группы из строк банка (входят в план), cardcash и cardmincash —
     * основной долг записанных покупок (покупка уже потратила жизнь, в план не входит), cardmin — минимальный платёж,
     * cardpre — досрочка в снятие без льготы из очереди FIN-PAYOFF (входит в план). Снятие без льготы гасится как кредит:
     * его основной долг в минимальном платеже тоже входит в план (строка cardmin).
     */
    fun inPlan(f: Flow) = f.ref.startsWith("cardpay:") || f.ref.startsWith("cardmin:") || f.ref.startsWith("cardpre:")
    fun isCard(f: Flow) = inPlan(f) || f.ref.startsWith("cardcash:") || f.ref.startsWith("cardmincash:")
    /** Ключ платежа целиком: обе части платежа отмечаются и правятся вместе. */
    fun eventRef(ref: String) = when {
        ref.startsWith("cardcash:") -> "cardpay:" + ref.removePrefix("cardcash:")
        ref.startsWith("cardmincash:") -> "cardmin:" + ref.removePrefix("cardmincash:")
        else -> ref
    }

    fun run(p: Profile, acc: Account, end: Date): CardRun {
        val t = acc.card ?: error("У счёта «${acc.name}» нет условий льготы")
        return Sim(p, acc, t, end).run()
    }
}

/** Во что обходится снятие или перевод [amount] с карты: комиссия и проценты (задача №14). [graceUntil] — срок льготы снятия, null — льготы нет. */
data class CashQuote(val amount: Kop, val fee: Kop, val rateBp: Int, val graceUntil: Date?, val monthInterest: Kop) {
    /** Комиссия плюс проценты за первый месяц, если льготы нет (1/12 годовых). */
    val firstMonth: Kop get() = fee + (if (graceUntil == null) monthInterest else 0L)
}

/**
 * Снятие наличных и переводы с кредитки (задача №14). Перевод с карты на счёт — заём, а не доход: долг карты растёт на сумму,
 * деньги на счёте назначения растут на ту же сумму, деньги на жизнь не меняются (обе записи с категорией «Перевод»).
 * Расходом на жизнь становится только комиссия ([OpCat.FEE]) и проценты по плану; сами деньги тратятся с того счёта, куда пришли.
 */
object CardCash {
    /** Начало названия записи-комиссии, которую пишет [transfer]. Расчёт узнаёт комиссию по [Op.pair] и категории, название нужно только старым записям без связи. */
    const val FEE_NOTE = "Комиссия за снятие"

    /**
     * Запись-комиссия за снятие или перевод: категория «Комиссии банков» и связь с переводом ([Op.pair]).
     * В старых файлах связи нет, там комиссия узнаётся по началу названия, как раньше.
     */
    fun isFee(op: Op): Boolean = op.amount < 0 && op.category == OpCat.FEE && (op.pair.isNotEmpty() || op.note.startsWith(FEE_NOTE))

    /** Запись по карте — снятие или перевод с неё (и комиссия за них): расчёт ведёт их отдельной группой со своей ставкой. */
    fun isCash(op: Op): Boolean = op.amount < 0 && (op.category == OpCat.TRANSFER || isFee(op))

    /** Сколько стоит снять или перевести [amount] [date]; null — у карты нет условий снятия. */
    fun quote(t: CardTerms, amount: Kop, date: Date): CashQuote? {
        val c = t.cash ?: return null
        val rate = t.cashRateOn(date)
        return CashQuote(amount, c.fee(amount), rate, if (c.grace) t.deadline(date) else null, divRound(amount * rate, 120_000L))
    }

    /**
     * Перевод [amount] со счёта [from] на счёт [to]: две записи «Перевод» и, если [from] — карта с условиями снятия и комиссия не нулевая,
     * третья — комиссия с карты расходом («Комиссии банков»). Комиссия берётся с карты и увеличивает её долг.
     * Все записи связаны ([Op.pair] — номер записи списания): удаляются и правятся вместе ([Purchases.delete], [replace]).
     */
    fun transfer(p: Profile, from: String, to: String, amount: Kop, date: Date, note: String, newId: () -> String): Profile {
        if (amount <= 0 || from == to) return p
        val fee = p.accounts.firstOrNull { it.name == from && it.kind == Account.Kind.CARD }?.card?.cash?.fee(amount) ?: 0L
        val pair = newId()
        val ops = arrayListOf(Op(pair, date, -amount, from, OpCat.TRANSFER, note, pair = pair), Op(newId(), date, amount, to, OpCat.TRANSFER, note, pair = pair))
        if (fee > 0) ops += Op(newId(), date, -fee, from, OpCat.FEE, "$FEE_NOTE: $note", pair = pair)
        return p.copy(ops = p.ops + ops)
    }

    /** Запись, с которой связана [op] (та же [Op.pair], не она сама): для перевода — вторая сторона, для списания — зачисление. */
    fun receiver(p: Profile, op: Op): Op? {
        if (op.pair.isEmpty()) {
            // Старая запись без связи: вторая сторона — «Перевод» на другой счёт в тот же день на ту же сумму с тем же названием.
            return p.ops.firstOrNull { x -> x.id != op.id && x.account != op.account && x.category == OpCat.TRANSFER && x.date == op.date && x.amount == -op.amount && x.note == op.note }
        }
        return p.ops.firstOrNull { x -> x.pair == op.pair && x.id != op.id && x.category == OpCat.TRANSFER && x.amount > 0 }
    }

    /**
     * Правка записи [op] из связанных ([Op.pair]): сумма, день и название переходят на все три записи, комиссия пересчитывается
     * по условиям карты (нет условий, комиссия остаётся как была). Если правится сама комиссия, меняется только она, а день общий у всех.
     * Категория и счёт у связанных записей не правятся.
     */
    fun replace(p: Profile, op: Op): Profile {
        val old = p.ops.firstOrNull { it.id == op.id } ?: return p
        if (old.pair.isEmpty()) return p.copy(ops = p.ops.map { if (it.id == op.id) op else it })
        if (isFee(old)) return p.copy(ops = p.ops.map { if (it.id == op.id) old.copy(amount = op.amount, note = op.note, date = op.date) else if (it.pair == old.pair) it.copy(date = op.date) else it })
        val amount = kotlin.math.abs(op.amount)
        val debit = p.ops.firstOrNull { it.pair == old.pair && it.category == OpCat.TRANSFER && it.amount < 0 }
        val fee = p.accounts.firstOrNull { a -> a.name == debit?.account && a.kind == Account.Kind.CARD }?.card?.cash?.fee(amount)
        val out = ArrayList<Op>()
        for (o in p.ops) {
            if (o.pair != old.pair) { out.add(o); continue }
            if (isFee(o)) {
                // Нет условий снятия: комиссия остаётся как была; комиссия 0 — записи комиссии больше нет.
                if (fee == null) out.add(o.copy(date = op.date, note = "$FEE_NOTE: ${op.note}"))
                else if (fee > 0) out.add(o.copy(amount = -fee, date = op.date, note = "$FEE_NOTE: ${op.note}"))
            } else out.add(o.copy(amount = if (o.amount < 0) -amount else amount, date = op.date, note = op.note))
        }
        return p.copy(ops = out)
    }
}

/** [credit] — снятие без льготы: гасится как кредит, его основной долг входит в план и в очередь досрочки (FIN-CARD-CASH). */
private class G(var deadline: Date?, val planned: Boolean, var lost: Boolean, val cash: Boolean = false, val credit: Boolean = false) {
    var principal = 0L
    var paid = 0L
    var extra = 0L
    /**
     * Сумма «остаток × дни» по годам и ставкам (ключ — год и ставка, см. [bdKey]): проценты = сумма × ставка / (365 или 366),
     * округление один раз на год и ставку. Пока ставка не менялась, ставка в году одна.
     */
    val bd = HashMap<Long, Long>()
    /** Изменения основного долга по датам (для процентов задним числом). */
    val ev = ArrayList<Pair<Date, Kop>>()
}

/** Как платёж разошёлся: проценты, основной долг групп из плана, основной долг записанных покупок. */
private class Paid(var interest: Kop = 0, var plan: Kop = 0, var cash: Kop = 0) {
    val total: Kop get() = interest + plan + cash
    /** Часть, которая входит в план: проценты и группы из строк банка. */
    val inPlan: Kop get() = interest + plan
}

private fun bdKey(year: Int, rateBp: Int): Long = year.toLong() * 1_000_000L + rateBp

private class Sim(val p: Profile, val acc: Account, val t: CardTerms, val end: Date) {
    private class Due(val due: Date, val required: Kop, val from: Date)

    private val s = p.balancesAt
    private val at = maxOf(t.linesAt ?: s, s)
    private var groups = ArrayList<G>()
    private val payments = ArrayList<Pair<Date, Kop>>()
    private val flows = ArrayList<Flow>()
    private val events = ArrayList<CardEvent>()
    private val mins = ArrayList<CardMin>()
    private val states = ArrayList<CardState>()
    private val dues = ArrayList<Due>()
    /** Просроченный обязательный платёж и неустойка на него: сумма «просрочка × дни» по годам. */
    private var overdue = 0L
    private val penBd = HashMap<Int, Long>()
    private val pen = G(null, true, false)
    private val byDay = HashMap<Date, MutableList<Op>>()
    /** Следующий день, который ещё не посчитан: расчёт идёт по дням и может остановиться, чтобы очередь досрочки дала деньги (см. [CashQueue]). */
    private var next: Date = s
    /** Досрочка в снятие без льготы по дням: сумма вносится в этот день после записей (день погашения проценты не копит). */
    private val prepaid = HashMap<Date, Kop>()
    /** Сколько досрочки в этот день внесено на самом деле (см. [prepayCredit]). */
    private val prepaidDone = HashMap<Date, Kop>()

    init {
        p.ops.filter { it.account == acc.name && !it.inBalance }.forEach { byDay.getOrPut(maxOf(it.date, s)) { ArrayList() }.add(it) }
        // Долг на дату остатков без сроков — старый: проценты идут со следующего дня.
        val old = G(null, true, true)
        old.principal = maxOf(0L, -acc.balance)
        if (old.principal > 0) old.ev.add(s.plusDays(1) to old.principal)
        groups.add(old)
        groups.add(pen)
        t.lines.filter { it.min && it.until > at }.forEach { dues.add(Due(it.until, it.amount, at)) }
    }

    /** День остатков: раньше этого дня досрочку внести нельзя. */
    val start: Date get() = s

    /** Посчитать дни до [to] включительно (но не дальше конца расчёта). */
    fun advance(to: Date) {
        while (next <= to && next <= end) {
            step(next, byDay[next] ?: emptyList())
            next = next.plusDays(1)
        }
    }

    fun run(): CardRun {
        advance(end)
        return CardRun(t, acc.name, s, states, flows, mins, events)
    }

    /** Долг снятия без льготы на конец последнего посчитанного дня (основной долг и начисленные проценты): столько можно погасить досрочно. */
    fun creditDebt(): Kop = groups.filter { it.credit }.sumOf { it.principal + owedInterest(it) }

    /** Внести досрочку [x] в снятие без льготы в день [d] (день ещё не посчитан); возвращает внесённое на самом деле, меньше [x], если долга уже нет. */
    fun prepay(d: Date, x: Kop): Kop {
        prepaid[d] = (prepaid[d] ?: 0L) + x
        advance(d)
        return prepaidDone[d] ?: 0L
    }

    private fun accrued(g: G): Kop = g.extra + g.bd.entries.sumOf { e ->
        val year = (e.key / 1_000_000L).toInt()
        val rate = (e.key % 1_000_000L).toInt()
        divRound(e.value * rate, 10_000L * (if (Date.isLeap(year)) 366L else 365L))
    }

    /** Ставка группы на день [day]: снятие и переводы — своя, остальное — после льготы (по истории условий карты). */
    private fun rateOf(g: G, day: Date): Int = if (g.cash) t.cashRateOn(day) else t.rateOn(day)

    private fun addBd(g: G, day: Date, bal: Kop) {
        val k = bdKey(day.y, rateOf(g, day))
        g.bd[k] = (g.bd[k] ?: 0L) + bal
    }

    private fun owedInterest(g: G): Kop = maxOf(0L, accrued(g) - g.paid)
    private fun totalOwed(): Kop = groups.sumOf { it.principal + owedInterest(it) }

    private fun step(d: Date, ops: List<Op>) {
        ops.filter { it.amount < 0 }.forEach { purchase(it, d) }
        ops.filter { it.amount > 0 }.forEach { pay(it.amount, d) }
        prepaid[d]?.let { prepayCredit(it, d) }
        var hit: List<G> = emptyList()
        if (d > s) {
            repayDeadlines(d)
            // Неустойка со дня после даты платежа на просроченное; день внесения не считается.
            if (overdue > 0 && t.penaltyBp > 0) {
                penBd[d.y] = (penBd[d.y] ?: 0L) + overdue
                pen.extra = penBd.entries.sumOf { e -> divRound(e.value * t.penaltyBp, 10_000L * (if (Date.isLeap(e.key)) 366L else 365L)) }
            }
            var short = 0L
            dues.filter { it.due == d }.forEach { short += handleDue(it, d) }
            if (short > 0) hit = missed(d, short)
            // Проценты за день на остаток в конце дня: день покупки входит, день погашения нет.
            groups.filter { it.lost && it.principal > 0 }.forEach { g -> addBd(g, d, g.principal) }
            // Льготу теряет группа, не погашенная в срок; при пропущенном минимуме — группы по правилу карты, со дня покупок.
            groups.filter { !it.lost && it.principal > 0 && (it.deadline == d || it in hit) }.forEach { lose(it, d) }
        }
        if (d == at && t.lines.isNotEmpty()) reset(d)
        if (d > s && d == d.ym.day(t.statementDay)) statement(d)
        states.add(snapshot(d))
    }

    private fun purchase(op: Op, d: Date) {
        val a = -op.amount
        val unrecorded = op.category == CardLedger.UNRECORDED && op.note == CardLedger.RECONCILE_NOTE
        // Снятие и перевод с карты (и комиссия за них): свои условия, если они заданы; без льготы — проценты со дня снятия.
        val cash = t.cash != null && CardCash.isCash(op)
        val noGrace = t.grace <= 0 || (cash && t.cash?.grace != true)
        // Рост долга без записей: в режиме месяцев срок от месяца части, в остальных срока нет, пока нет строк банка.
        val unknown = !noGrace && unrecorded && t.mode != GraceMode.MONTHS
        val dl = if (noGrace || unknown) null else t.deadline(op.date)
        val g = groups.firstOrNull { !it.planned && it.deadline == dl && it.lost == noGrace && it.cash == cash }
            ?: G(dl, false, noGrace, cash, credit = cash && noGrace).also { groups.add(it) }
        g.principal += a
        g.ev.add(d to a)
    }

    /**
     * Порядок погашения основного долга: по настройке карты ([CardTerms.repayOrder]) сначала покупки или сначала снятие,
     * внутри — по срокам (раньше срок, раньше погашение), группы без срока последние. Без снятия все группы «покупки»: порядок по срокам, как раньше.
     */
    private fun order(): List<G> = groups.sortedWith(compareBy<G>(
        { if (t.repayOrder == RepayOrder.CASH_FIRST) !it.cash else it.cash },
        { it.deadline == null }, { it.deadline?.epochDay ?: 0L }, { !it.planned }))

    /**
     * Разнести [amount] по группам [gs] в порядке 353-ФЗ (ст. 5, п. 20): сначала проценты, потом основной долг;
     * основной долг — в порядке сроков (раньше срок — раньше).
     */
    private fun alloc(amount: Kop, gs: List<G>, d: Date): Paid {
        val r = Paid()
        var left = amount
        for (g in gs) {
            val x = minOf(left, owedInterest(g))
            if (x > 0) { g.paid += x; r.interest += x; left -= x }
        }
        for (g in gs) {
            val x = minOf(left, g.principal)
            if (x > 0) {
                g.principal -= x; g.ev.add(d to -x); left -= x
                if (g.planned || g.credit) r.plan += x else r.cash += x
            }
        }
        return r
    }

    /** Платёж по карте: сначала проценты, потом основной долг. */
    private fun pay(amount: Kop, d: Date): Paid {
        val r = alloc(amount, order(), d)
        if (r.total > 0) payments.add(d to r.total)
        overdue = maxOf(0L, overdue - r.total)
        return r
    }

    /**
     * Досрочка из очереди FIN-PAYOFF: [x] идёт в снятие без льготы, сначала в начисленные проценты, остаток в основной долг
     * (353-ФЗ, ст. 5, п. 20, как [alloc]). Возвращает, сколько внесено на самом деле: меньше [x], если долга к этому дню стало меньше.
     * Строка плана `cardpre`. Досрочка идёт сверх минимального платежа и в него не засчитывается: минимум платится всегда, как у кредитов.
     */
    private fun prepayCredit(x: Kop, d: Date): Kop {
        val paid = alloc(x, groups.filter { it.credit }, d).total
        prepaidDone[d] = paid
        if (paid > 0) flows.add(Flow(d, "${acc.name}: досрочно, снятие", paid, Flow.Kind.PREPAY, "cardpre:${t.id}:$d"))
        return paid
    }

    /** Платёж одной суммой: в плане проценты и группы из строк банка, деньги на покупки жизни идут отдельной строкой вне плана. */
    private fun emit(d: Date, planRef: String, cashRef: String, title: String, cashTitle: String, r: Paid, min: Boolean) {
        if (r.total <= 0) return
        events.add(CardEvent(planRef, d, r.total, min))
        if (r.inPlan > 0) flows.add(Flow(d, "${acc.name}: $title", r.inPlan, Flow.Kind.LOAN, planRef))
        if (r.cash > 0) flows.add(Flow(d, "${acc.name}: $cashTitle", r.cash, Flow.Kind.LOAN, cashRef))
    }

    /**
     * Плановое погашение групп, у которых срок сегодня: остаток группы (у группы, уже потерявшей льготу, и её проценты),
     * если плановую строку не правили.
     */
    private fun repayDeadlines(d: Date) {
        val gs = order().filter { it.deadline == d && it.principal > 0 }
        if (gs.isEmpty()) return
        val need = gs.sumOf { it.principal + (if (it.lost) owedInterest(it) else 0L) }
        val id = "${t.id}:$d"
        val amt = minOf(need, p.overrides["cardpay:$id@${d.ym}"] ?: need)
        if (amt <= 0) return
        val r = alloc(amt, gs, d)
        payments.add(d to r.total)
        emit(d, "cardpay:$id", "cardcash:$id", "погашение", "погашение покупок", r, false)
    }

    /** Срок минимального платежа. Недостающее по плану вносится в свою дату; результат — сколько минимума не внесено. */
    private fun handleDue(due: Due, d: Date): Kop {
        val paid = payments.filter { it.first > due.from && it.first <= d }.sumOf { it.second }
        var all = paid
        val need = due.required - paid
        if (need > 0) {
            val id = "${t.id}:$d"
            val r = pay(p.overrides["cardmin:$id@${d.ym}"] ?: need, d)
            emit(d, "cardmin:$id", "cardmincash:$id", "минимум", "минимум по покупкам", r, true)
            all += r.total
        }
        val short = due.required - all
        val missed = short > 0 && totalOwed() > 0
        mins.add(CardMin(d, due.required, all, missed))
        if (!missed) return 0L
        val x = minOf(short, totalOwed())
        overdue += x
        return x
    }

    /**
     * Минимум не внесён на [short]: по правилу карты определяет группы, которые теряют льготу, и начисляет штраф.
     * Невнесённый остаток ложится на долг в порядке погашения: сначала проценты, потом основной долг по срокам.
     */
    private fun missed(d: Date, short: Kop): List<G> {
        when (t.onMiss) {
            MissPolicy.ALL_OPEN -> return groups.filter { it.principal > 0 }
            MissPolicy.UNPAID_ONLY -> {
                var left = short - groups.sumOf { owedInterest(it) }
                val hit = ArrayList<G>()
                for (g in order()) {
                    if (left <= 0) break
                    if (g.principal <= 0) continue
                    hit.add(g)
                    left -= g.principal
                }
                return hit
            }
            MissPolicy.KEEP_WITH_FINE -> {
                val fine = t.missFine + pct(short, t.missFineBp)
                if (fine > 0) groups.add(G(null, true, false).also { it.extra = fine })
                return emptyList()
            }
        }
    }

    /** Льгота потеряна: проценты на остаток группы за каждый день с покупки по [d] включительно. */
    private fun lose(g: G, d: Date) {
        g.lost = true
        val first = g.ev.firstOrNull()?.first ?: return
        var x = maxOf(first, s.plusDays(1))
        var bal = 0L
        var k = 0
        while (k < g.ev.size && g.ev[k].first < x) { bal += g.ev[k].second; k++ }
        while (x <= d) {
            while (k < g.ev.size && g.ev[k].first <= x) { bal += g.ev[k].second; k++ }
            if (bal > 0) addBd(g, x, bal)
            x = x.plusDays(1)
        }
    }

    /**
     * Строки банка на дату [d]: распределяют только долг на дату остатков (группы из плана) — по срокам строк,
     * остальное — старый долг без льготы (с набежавшими процентами). Группы записанных покупок остаются как есть.
     */
    private fun reset(d: Date) {
        val base = groups.filter { it.planned && it !== pen }
        var left = base.sumOf { it.principal }
        val carry = base.sumOf { accrued(it) }
        val carryPaid = base.sumOf { it.paid }
        val next = ArrayList<G>()
        for (l in t.lines.filter { !it.min && it.until > d }.sortedBy { it.until }) {
            val take = minOf(l.amount, left)
            if (take <= 0) continue
            val g = G(l.until, true, false)
            g.principal = take
            g.ev.add(d.plusDays(1) to take)
            next.add(g)
            left -= take
        }
        val old = G(null, true, true)
        old.principal = left
        old.extra = carry
        old.paid = carryPaid
        if (left > 0) old.ev.add(d.plusDays(1) to left)
        next.add(old)
        groups = ArrayList(groups.filter { !it.planned } + pen + next)
    }

    /** Выписка: обязательный платёж (процент от основного долга, не меньше фиксированной суммы, плюс проценты, неустойка и весь просроченный остаток), если банк не дал свою строку. */
    private fun statement(d: Date) {
        val minPct = t.minPctOn(d)
        val minFixed = t.minFixedOn(d)
        if (totalOwed() <= 0 || (minPct == 0 && minFixed == 0L)) return
        val next = d.ym.next().day(t.statementDay)
        if (t.lines.any { it.min && it.until > at && it.until > d && it.until <= next }) return
        // Обязательный платёж: процент от основного долга, не меньше фиксированной суммы (долга меньше — весь долг), плюс проценты и неустойка.
        val principal = groups.sumOf { it.principal }
        // Просроченный остаток прошлых платежей входит в следующий платёж целиком (но не больше всего долга).
        val req = minOf(totalOwed(), minOf(principal, maxOf(pct(principal, minPct), minFixed)) + groups.sumOf { owedInterest(it) } + overdue)
        if (req <= 0) return
        var due = d.ym.day(t.minDay)
        if (due <= d) due = d.ym.next().day(t.minDay)
        dues.add(Due(due, req, d))
    }

    private fun snapshot(d: Date): CardState {
        val gs = groups.filter { it.principal > 0 || owedInterest(it) > 0 }
            .map { CardGroup(it.deadline, it.principal, owedInterest(it), it.lost, it.planned, it.cash) }
            .sortedWith(compareBy<CardGroup>({ it.deadline == null }, { it.deadline?.epochDay ?: 0L }))
        return CardState(d, gs, groups.sumOf { accrued(it) })
    }
}

/**
 * Расчёт карты вместе с очередью досрочки (FIN-CARD-CASH, задача №14): снятие без льготы гасится как кредит, и досрочка плана
 * ([Profile.prepay] и платежи закрытых кредитов) идёт в него по стратегии наравне с кредитами ([payoff] зовёт [room] и [repay]
 * по порядку [payoffOrder]). Расчёт карты идёт по дням и по ходу очереди; [run] досчитывает до конца плана.
 * Один объект — один расчёт: [Engine] строит его один раз, сначала график кредитов, потом [run].
 */
class CashQueue internal constructor(p: Profile, acc: Account, end: Date) : ExtDebt {
    private val t: CardTerms = acc.card ?: error("У счёта «${acc.name}» нет условий льготы")
    private val sim = Sim(p, acc, t, end)

    /** Есть ли у карты снятие без льготы (без условий снятия или с льготой снятие в очередь не встаёт). */
    val active: Boolean = t.cash.let { c -> c != null && (t.grace <= 0 || !c.grace) }

    override val rateBp: Int = t.cashRateOn(p.balancesAt)
    override val size: Kop = p.ops.filter { it.account == acc.name && !it.inBalance && CardCash.isCash(it) }.sumOf { -it.amount }

    override fun room(ym: YearMonth): Kop {
        if (!active) return 0L
        val d = ym.day(20)
        if (d <= sim.start) return 0L
        sim.advance(d.plusDays(-1))
        return sim.creditDebt()
    }

    override fun repay(ym: YearMonth, x: Kop): Kop = sim.prepay(ym.day(20), x)

    fun run(): CardRun = sim.run()
}

/** Вопрос после сверки: плановое погашение карты «прошло?». [today] — день сверки. */
data class CardQuestion(val account: String, val ref: String, val date: Date, val planned: Kop, val shortfall: Kop, val today: Date)

object CardQuestions {
    /**
     * Если сверка показала долг карты больше расчётного, а в плане с прошлой сверки было погашение,
     * спрашиваем про самое позднее такое погашение. Уже отвеченные (есть правка в `overrides`) не спрашиваем.
     */
    fun pending(e: Engine, today: Date): CardQuestion? {
        val p = e.profile
        for ((name, run) in e.cards) {
            val recon = p.ops.filter { it.account == name && it.note == CardLedger.RECONCILE_NOTE }
            val shortfall = -recon.filter { it.date == today && it.amount < 0 }.sumOf { it.amount }
            if (shortfall <= 0) continue
            val since = recon.filter { it.date < today }.maxOfOrNull { it.date } ?: p.balancesAt
            val f = run.events.filter { it.date > since && it.date <= today && p.overrides["${it.ref}@${it.date.ym}"] == null }
                .maxByOrNull { it.date } ?: continue
            return CardQuestion(name, f.ref, f.date, f.amount, shortfall, today)
        }
        return null
    }

    /**
     * Ответ «да / частично / нет»: сумма платежа правится одной строкой в `overrides`, проценты пересчитываются.
     * Рост долга, записанный сверкой, подгоняется так, чтобы долг карты остался равен введённому при сверке.
     */
    fun answer(p: Profile, q: CardQuestion, paid: Kop): Profile {
        require(paid in 0..q.planned)
        val entered = -Engine(p).balances(q.today).first { it.name == q.account }.balance
        val growth = p.ops.filter { it.account == q.account && it.note == CardLedger.RECONCILE_NOTE && it.date == q.today && it.amount < 0 }
        val rest = p.ops.filterNot { it in growth }
        val p1 = p.copy(overrides = p.overrides + ("${q.ref}@${q.date.ym}" to paid), ops = rest)
        val debt = -Engine(p1).balances(q.today).first { it.name == q.account }.balance
        val extra = entered - debt
        if (extra <= 0 || growth.isEmpty()) return p1
        return p1.copy(ops = rest + growth.first().copy(amount = -extra))
    }
}
