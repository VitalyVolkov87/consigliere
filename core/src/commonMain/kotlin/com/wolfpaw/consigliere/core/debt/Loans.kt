package com.wolfpaw.consigliere.core.debt

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.ceilDiv
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.divRound
import com.wolfpaw.consigliere.core.model.AccountId
import com.wolfpaw.consigliere.core.model.Bp
import com.wolfpaw.consigliere.core.model.Loan
import com.wolfpaw.consigliere.core.model.LoanId
import com.wolfpaw.consigliere.core.model.LoanTerms
import com.wolfpaw.consigliere.core.model.PaymentKind
import com.wolfpaw.consigliere.core.model.PrepayEffect

// ---------------------------------------------------------------------------------------------
// Время
// ---------------------------------------------------------------------------------------------

/** [count] месяцев подряд, начиная с [from]. */
fun monthsFrom(from: YearMonth, count: Int): List<YearMonth> {
    require(count >= 0) { "месяцев не может быть меньше нуля: $count" }
    val out = ArrayList<YearMonth>(count)
    var m = from
    repeat(count) { out += m; m = m.next() }
    return out
}

/** Месяцы с [from] по [last] включительно; [last] раньше [from] - пусто. */
fun monthsThrough(from: YearMonth, last: YearMonth): List<YearMonth> =
    if (last < from) emptyList() else monthsFrom(from, monthsBetween(from, last) + 1)

/** Сколько месяцев от [a] до [b]: 2026-11 → 2027-02 это 3. */
fun monthsBetween(a: YearMonth, b: YearMonth): Int = (b.y - a.y) * 12 + (b.m - a.m)

/** Месяц через [n] месяцев: 2026-11 плюс 3 это 2027-02. */
fun YearMonth.plusMonths(n: Int): YearMonth = YearMonth((y * 12 + (m - 1) + n) / 12, (y * 12 + (m - 1) + n) % 12 + 1)

/** Дата через [n] месяцев: день тот же, в коротком месяце - его последний день. */
fun Date.plusMonths(n: Int): Date {
    val ym = this.ym.plusMonths(n)
    return Date(ym.y, ym.m, minOf(d, ym.days))
}

// ---------------------------------------------------------------------------------------------
// Условия кредита
// ---------------------------------------------------------------------------------------------

/** Запись условий, действующая в день [d]: последняя с датой не позже. null - только основная ставка кредита. */
fun Loan.termAt(d: Date): LoanTerms? = terms.filter { it.from <= d }.maxByOrNull { it.from }

/**
 * Годовая ставка на день [d] по истории условий. Не зависит от порядка записей в списке,
 * поэтому «ставка с даты», добавленная задним числом, всё равно берётся последней.
 */
fun Loan.rateAt(d: Date): Bp = termAt(d)?.rateBp ?: rateBp

/** Обязательный платёж, действующий в день [d]. */
fun Loan.paymentAt(d: Date): Kop = termAt(d)?.payment ?: payment

/**
 * Новые условия с даты [from]. Что не задано, берётся из условий на эту дату. Запись с той же датой заменяется,
 * более поздние записи не трогаются: каждая хранит свои значения (прошлое не переписывается).
 */
fun Loan.changedFrom(from: Date, rateBp: Bp? = null, payment: Kop? = null): Loan {
    val next = LoanTerms(from, rateBp ?: rateAt(from), payment ?: paymentAt(from))
    return copy(terms = (terms.filter { it.from != from } + next).sortedBy { it.from })
}

/** Убрать запись условий с даты [from]: будущую ставку, которую банк не ввёл. */
fun Loan.withoutChangeFrom(from: Date): Loan = copy(terms = terms.filter { it.from != from })

/**
 * Отсрочка платежа на месяц [ym]: платежа в нём нет, проценты уходят в долг (решение владельца 28.11, `B-36`).
 * Один месяц это одна запись: второй раз тот же месяц ничего не меняет, а не удваивает отсрочку.
 */
fun Loan.skipping(ym: YearMonth): Loan =
    if (skips(ym)) this else copy(skipMonths = (skipMonths + ym).sorted())

/** Снять отсрочку с месяца [ym]: платёж этого месяца возвращается в график. */
fun Loan.notSkipping(ym: YearMonth): Loan = copy(skipMonths = skipMonths.filter { it != ym })

/** Сколько месяцев отсрочки у кредита осталось с месяца [from] включительно: прошлые не считаются. */
fun Loan.skipsFrom(from: YearMonth): List<YearMonth> = skipMonths.filter { it >= from }.sorted()

/** Записать льготный период: с месяца [from] на [months] месяцев (решение владельца 28.11, `B-38`). */
fun Loan.withGrace(from: YearMonth, months: Int): Loan = copy(graceFrom = from, graceMonths = months)

/** Снять льготный период целиком. Месяцы, которые уже прожиты, экран трогать не даёт. */
fun Loan.withoutGrace(): Loan = copy(graceFrom = null, graceMonths = 0)

/** Последний месяц льготного периода или null, если периода нет. */
fun Loan.graceLast(): YearMonth? {
    val from = graceFrom ?: return null
    return if (graceMonths < 1) null else from.plusMonths(graceMonths - 1)
}

/**
 * Что случилось с платежом месяца: ничего, отсрочка одного месяца (`B-36`) или льготный период (`B-38`).
 *
 * Льгота главнее отсрочки: экран не даёт записать одно на другое, а если такой файл всё же пришёл,
 * месяц всё равно не платится дважды, и пометка у него одна.
 */
enum class PauseKind { SKIP, GRACE }

/** Чем месяц без платежа объясняется; null значит обычный месяц с платежом. */
fun Loan.pauseOf(ym: YearMonth): PauseKind? = when {
    inGrace(ym) -> PauseKind.GRACE
    skips(ym) -> PauseKind.SKIP
    else -> null
}

/**
 * Тело дифференцированного платежа: остаток, поделённый на срок, в большую сторону.
 *
 * Вверх, а не вниз: при округлении вниз последний месяц остался бы нетронутым и появился бы лишний
 * платёж в копейку. При округлении вверх кредит закрывается ровно за [termMonths] платежей,
 * а последний бывает меньше остальных, потому что его ограничивает остаток.
 */
fun differentiatedBody(balance: Kop, termMonths: Int): Kop {
    require(termMonths >= 1) { "срок меньше месяца: $termMonths" }
    if (balance.v <= 0L) return Kop(0)
    return Kop(ceilDiv(balance.v, termMonths.toLong()))
}

/** Тело, при котором кредит закроется в месяц [by]: остаток делится на месяцы с [from] по [by]. */
fun bodyToCloseBy(balance: Kop, from: YearMonth, by: YearMonth): Kop {
    if (balance.v <= 0L || by < from) return Kop(0)
    return differentiatedBody(balance, monthsBetween(from, by) + 1)
}

/**
 * Платёж дифференцированного кредита в ближайший месяц: тело из остатка и срока плюс проценты на остаток.
 * Считается тем же правилом, что и график, поэтому карточка и план не расходятся.
 */
fun differentiatedPayment(loan: Loan, d: Date): Kop = differentiatedBody(loan.balance, loan.termMonths) +
    Kop(divRound(loan.balance.v * loan.rateOn(d).v, 120_000L))

/**
 * Платёж, который человек платит по кредиту в этот месяц: у аннуитета платёж по договору,
 * у дифференцированного ближайший месяц, он же самый большой из оставшихся.
 * Одно место для числа, иначе список кредитов, карточка и выгрузка показали бы разные суммы.
 */
fun Loan.monthlyPaymentAt(d: Date): Kop = when (kind) {
    PaymentKind.ANNUITY -> paymentOn(d)
    PaymentKind.DIFFERENTIATED -> differentiatedPayment(this, d)
}

/**
 * Первый месяц с платежом у кредита, открытого [Loan.startsOn]: платёж строго после даты открытия.
 * null - кредит был с начала плана.
 */
fun Loan.firstPayMonth(): YearMonth? = startsOn?.let { if (it.ym.day(day) > it) it.ym else it.ym.next() }

/** Кредит действует в день [d]: уже открыт и ещё не закрыт рефинансированием. */
fun Loan.openOn(d: Date): Boolean =
    (startsOn == null || d >= startsOn) && (closedOn == null || d < closedOn)

/** Месяц первого платежа по условиям с даты [from]: платёж в саму дату уже действует по новым условиям. */
fun Loan.payMonthFrom(from: Date): YearMonth = if (from.ym.day(day) >= from) from.ym else from.ym.next()

// ---------------------------------------------------------------------------------------------
// График
// ---------------------------------------------------------------------------------------------

/** Строка месяца по одному кредиту. */
data class LoanRow(
    val loan: LoanId,
    /** Остаток на конец месяца: после процентов, платежа и досрочки. */
    val balance: Kop,
    /** Обязательный платёж по графику. */
    val pay: Kop,
    /** Досрочка: разовая и по порядку стратегии. */
    val prepay: Kop,
    /** Проценты месяца: начислены на остаток на начало месяца. */
    val interest: Kop,
    /** Разовые досрочки месяца по своим датам: из них строятся строки обязательств. */
    val once: List<OncePayment> = emptyList(),
    /**
     * Месяц без платежа: отсрочка (`B-36`) или льготный период (`B-38`). В обоих случаях платежа
     * нет, а проценты ушли в долг. Нужен экрану: строка с нулём платежа без пометки выглядела бы
     * поломкой графика.
     */
    val pause: PauseKind? = null,
)

/** Месяц погашения: по каждому кредиту и итогами. Строки ищутся по [LoanId], а не по номеру в списке. */
data class LoanMonth(
    val ym: YearMonth,
    val rows: List<LoanRow>,
    val policy: Kop = Kop(0),
    /** Платежи закрытых кредитов месяца: при выключенном снежном коме идут в накопления. */
    val freed: Kop = Kop(0),
    /**
     * Деньги очереди, которые банк не принял в этом месяце: меньше его минимума.
     * Они ждут тот же кредит, а не уходят другому, и экран говорит об этом словами.
     */
    val queueLeft: Map<LoanId, Kop> = emptyMap(),
    /**
     * Разовая досрочка, которую банк не принял в этом месяце и перенёс на следующий (`B-478`):
     * меньше своего минимума. Экран называет это слово «Перенесено».
     */
    val onceLeft: Map<LoanId, Kop> = emptyMap(),
    /** Регулярная досрочка, не добравшая до минимума и перешедшая в бюджет следующего месяца (`B-478`). */
    val carryOver: Kop = Kop(0),
) {
    val payments: Kop get() = Kop(rows.sumOf { it.pay.v })
    val prepay: Kop get() = Kop(rows.sumOf { it.prepay.v })
    val interest: Kop get() = Kop(rows.sumOf { it.interest.v })

    fun row(id: LoanId): LoanRow? = rows.firstOrNull { it.loan == id }
    fun balanceOf(id: LoanId): Kop = row(id)?.balance ?: Kop(0)
    fun payOf(id: LoanId): Kop = row(id)?.pay ?: Kop(0)
    fun prepayOf(id: LoanId): Kop = row(id)?.prepay ?: Kop(0)
    fun interestOf(id: LoanId): Kop = row(id)?.interest ?: Kop(0)
}

/**
 * Разовая досрочка, доведённая до своей даты: сколько денег ушло именно в этот день.
 * Сумма может быть меньше записанной: больше остатка не платят.
 */
data class OncePayment(val date: Date, val amount: Kop, val account: AccountId? = null) {
    init { require(amount.v > 0) { "движение досрочки должно быть положительным: $amount" } }
}

/**
 * Сколько разовая досрочка хочет внести: «погасить полностью» значит весь остаток с процентами,
 * иначе записанную сумму. [cap] это то, что вообще есть к погашению на эту дату.
 */
private fun want(o: OncePrepay, cap: Long): Long = if (o.full) cap else o.amount.v

/**
 * Погашение кредитов по месяцам (FIN-PAYOFF).
 *
 * Каждый месяц: проценты от остатка на начало, обязательный платёж (не больше остатка с процентами),
 * затем досрочка - разовая по датам и ежемесячная сумма вместе с платежами уже закрытых кредитов
 * (снежный ком), по порядку стратегии. В месяцы без досрочки ([PrepayPlan.noPrepay]) ни сумма, ни
 * платежи закрытых кредитов никуда не идут и остаются на жизнь; разовые досрочки идут всегда.
 *
 * Проценты обычного месяца - 1/12 годовых от остатка на начало периода (день после прошлого платежа).
 * По дням считаются два случая: первый платёж кредита, открытого не в день платежа, и смена ставки
 * внутри периода. Это те же правила, что в первой версии, с теми же проверочными числами.
 *
 * Полное погашение долга считает проценты по фактическим дням (`B-449`, слова владельца «по дням
 * конечно»): тело × сумма дневных ставок от прошлого дня платежа (или от открытия) до дня погашения,
 * делитель 365 или 366 по году. Месячные проценты 1/12 в сумму закрытия не входят; в сам день платежа остаются
 * месячные, потому что это тот же день, что обычный платёж. Частичная досрочка живёт по своему
 * правилу (`B-105`): месячные проценты и поправка на дни до дня досрочки. Сумма закрытия платится
 * целиком, поэтому после неё не остаётся ни долга, ни потерянного излишка.
 *
 * Платёж закрытого кредита освобождается каждый месяц после закрытия (`B-448`): человек его больше
 * не платит, и эти деньги доступны ему каждый месяц. Кредит, у которого долга не было никогда,
 * не освобождает ничего: платёж по нему не платился.
 */
fun loanSchedule(
    loans: List<Loan>,
    months: List<YearMonth>,
    prepay: PrepayPlan = PrepayPlan(),
    debts: List<QueueDebt> = emptyList(),
): List<LoanMonth> {
    require(loans.map { it.id }.toSet().size == loans.size) { "кредиты с одинаковым идентификатором" }
    val first = months.firstOrNull()
    val ids = loans.map { it.id }
    val order = prepayOrder(loans, prepay, debts, first)
    // Кредит, который откроется позже начала расчёта, до своего месяца долга не имеет.
    val bal = LongArray(loans.size) { i ->
        val l = loans[i]
        if (l.startsOn != null && first != null && l.startsOn.ym > first) 0L else l.balance.v
    }
    // Режим «уменьшить платёж» ставит сюда пересчитанный платёж: дальше он идёт до конца срока.
    val payOverride = arrayOfNulls<Long>(loans.size)
    val payOverrideFrom = arrayOfNulls<YearMonth>(loans.size)
    // Поздняя досрочка: платёж следующего месяца пересчитывается по остатку (`B-336`).
    val pendingRecalc = BooleanArray(loans.size)
    // Тело дифференцированного платежа: считается из остатка и срока, а потом уменьшает остаток
    // равными долями. Смена вида или срока в истории пересчитывает его с месяца смены (`B-709`).
    val body = LongArray(loans.size)
    val bodyKind = arrayOfNulls<PaymentKind>(loans.size)
    val bodyTerm = IntArray(loans.size) { -1 }
    // Последний уплаченный платёж: у дифференцированного только по нему видно, сколько освободилось.
    val lastPay = LongArray(loans.size)
    // Прежняя дата окончания для этого режима: считается один раз на кредит, без всякой досрочки.
    val naturalEnd = HashMap<Int, YearMonth?>()
    val naturalDone = HashSet<Int>()
    fun naturalEndOf(i: Int): YearMonth? {
        if (i !in naturalDone) {
            naturalDone += i
            naturalEnd[i] = loanEndMonth(loanSchedule(listOf(loans[i]), months), loans[i])
        }
        return naturalEnd[i]
    }
    // Накопление недобранного до минимума досрочки (решение владельца 29.11, `B-104`, «как в первой версии»):
    // часть меньше минимума банк не принимает, но и не теряет: она переходит на следующий месяц и вносится,
    // когда вместе с новой месячной суммой дошла до минимума. Это необранная часть плана, а не новые деньги.
    var carry = 0L
    // Недобранное до банковского минимума по деньгам очереди: ждёт своего кредита, а не уходит
    // следующему по общему порядку стратегии. Иначе сумма чужой очереди достаётся постороннему долгу.
    val queueCarry = HashMap<LoanId, Long>()
    // Разовая досрочка меньше банковского минимума: банк её не принимает, и она ждёт своего кредита
    // в следующем месяце, пока не наберётся вместе со следующей (`B-478`). Суммы хранятся по счетам:
    // у перенесённых досрочек может быть разный источник, и при оплате его нельзя терять.
    val onceCarry = HashMap<LoanId, LinkedHashMap<AccountId?, Long>>()
    // Был ли у кредита долг хоть в каком-то месяце (`B-448`). По этому признаку решается, освобождать ли
    // платёж после закрытия: кредит, который был нулевым с самого начала, ничего не освобождает,
    // а закрытый кредит освобождает свой платёж каждый месяц: платить его больше не нужно.
    val hadDebt = BooleanArray(loans.size)
    return months.map { ym ->
        var pays = 0L
        var freed = 0L
        var interest = 0L
        val closing = ArrayList<Int>()
        val each = LongArray(loans.size)
        val eachPre = LongArray(loans.size)
        val eachInt = LongArray(loans.size)
        val eachSkipped = arrayOfNulls<PauseKind>(loans.size)
        val oncePaid = List(loans.size) { ArrayList<OncePayment>() }
        // Что ушло досрочкой в этом месяце: нужно для процентов по дням до дня досрочки (`B-105`).
        val prepaidHere = LongArray(loans.size)
        // Месяц, в котором долг закрыт досрочкой: проценты уже посчитаны по день закрытия (`B-449`).
        val closedHere = BooleanArray(loans.size)
        loans.forEachIndexed { i, l ->
            val payDate = ym.day(l.dayOn(ym.first))
            val opens = l.startsOn?.ym
            if (opens != null) {
                if (ym < opens) return@forEachIndexed
                if (ym == opens && first != null && opens > first) bal[i] = l.balance.v
            }
            // Долг был: кредит открыт и ещё не закрыт. Признак не снимается до конца плана (`B-448`).
            if (bal[i] > 0L) hadDebt[i] = true
            // Вид платежа и срок читаются из истории на этот месяц (`B-709`): смена на дифференцированный
            // или новый срок делит остаток заново. Без смены вида и срока тело остаётся прежним.
            val kindNow = l.kindOn(ym.first)
            if (kindNow != bodyKind[i]) {
                payOverride[i] = null
                payOverrideFrom[i] = null
                bodyKind[i] = kindNow
            }
            if (kindNow == PaymentKind.DIFFERENTIATED) {
                val termNow = l.termMonthsOn(ym.first)
                if (bodyTerm[i] != termNow) {
                    body[i] = if (bal[i] > 0L && termNow >= 1) differentiatedBody(Kop(bal[i]), termNow).v else 0L
                    bodyTerm[i] = termNow
                }
            }
            // Разовые досрочки этого кредита в этом месяце: у каждой своя дата из записи.
            val mine = prepay.once.filter { it.loan == l.id && it.date.ym == ym }.sortedBy { it.date }
            // Досрочки после платежа: каждая гасит то, что осталось на её день.
            var latePaid = false
            fun payOnce(opened: Date? = null) {
                // Накопленная прошлыми месяцами разовая досрочка этого кредита: вносится, когда доросла
                // до минимума банка или закрывает долг целиком (`B-478`).
                val waitingParts = onceCarry[l.id]
                val waiting = waitingParts?.values?.sum() ?: 0L
                if (waiting > 0L && bal[i] > 0L) {
                    val x = minOf(waiting, bal[i])
                    if (x >= l.prepayMinimumOn(ym.first).v || x >= bal[i]) {
                        var left = x
                        waitingParts!!.forEach { (account, amount) ->
                            if (left <= 0L) return@forEach
                            val pay = minOf(amount, left)
                            oncePaid[i] += OncePayment(prepay.dayIn(l, ym), Kop(pay), account)
                            left -= pay
                        }
                        bal[i] -= x
                        eachPre[i] += x
                        onceCarry.remove(l.id)
                    }
                }
                mine.forEach { o ->
                    if (bal[i] == 0L) return@forEach
                    val closesHere = o.full || o.amount.v >= bal[i]
                    if (closesHere) {
                        // Погашение закрывает долг целиком: тело и проценты по фактическим дням (`B-449`).
                        // Проценты считаются один раз и входят в сумму закрытия, излишек записанной суммы
                        // не тратится. Месячных процентов у кредита до первого платежа ещё нет, поэтому
                        // дни идут от открытия. После дня платежа месячные уже заплатил обычный платёж,
                        // и сверх них идут чистые дни на остаток.
                        val extra = when {
                            opened != null -> daysInterest(l, bal[i], opened, o.date)
                            o.date > payDate -> daysInterest(l, bal[i], payDate, o.date)
                            else -> 0L
                        }
                        val total = bal[i] + extra
                        var left = total
                        onceCarry.remove(l.id)?.forEach { (account, amount) ->
                            if (left <= 0L) return@forEach
                            val pay = minOf(amount, left)
                            oncePaid[i] += OncePayment(o.date, Kop(pay), account)
                            left -= pay
                        }
                        if (left > 0L) oncePaid[i] += OncePayment(o.date, Kop(left), o.account ?: l.account)
                        bal[i] = 0L
                        closedHere[i] = true
                        eachInt[i] += extra
                        interest += extra
                        eachPre[i] += total
                        if (o.date > payDate && o.effect == PrepayEffect.PAYMENT) latePaid = true
                        return@forEach
                    }
                    // Накопленное прошлыми месяцами идёт в один платёж с новой досрочкой (`B-478`).
                    val carried = onceCarry[l.id]
                    val carriedTotal = carried?.values?.sum() ?: 0L
                    val x = minOf(o.amount.v + carriedTotal, bal[i])
                    // Меньше минимума банк частичную досрочку не принимает: сумма ждёт следующего
                    // месяца и вносится вместе с ним. Остаток долга меньше минимума проходит
                    // всегда: это полное закрытие.
                    if (x > 0L && x < l.prepayMinimumOn(ym.first).v && x < bal[i]) {
                        val parts = carried ?: LinkedHashMap<AccountId?, Long>().also { onceCarry[l.id] = it }
                        val account = o.account ?: l.account
                        parts[account] = (parts[account] ?: 0L) + o.amount.v
                        return@forEach
                    }
                    if (x > 0L) {
                        var left = x
                        carried?.forEach { (account, amount) ->
                            if (left <= 0L) return@forEach
                            val pay = minOf(amount, left)
                            oncePaid[i] += OncePayment(o.date, Kop(pay), account)
                            left -= pay
                        }
                        if (left > 0L) oncePaid[i] += OncePayment(o.date, Kop(left), o.account ?: l.account)
                        onceCarry.remove(l.id)
                        bal[i] -= x
                        eachPre[i] += x
                        if (o.date > payDate && o.effect == PrepayEffect.PAYMENT) latePaid = true
                    }
                }
            }
            // Поздняя досрочка не переписывает платёж этого месяца (`B-336`): новый платёж
            // считается в первом месяце с обычным платежом после неё.
            fun markLate() {
                if (latePaid) {
                    if (bal[i] == 0L) pendingRecalc[i] = false else pendingRecalc[i] = true
                }
            }
            // Открыт, но первый платёж позже: долг есть, процентов и платежа нет. Полное погашение
            // в этом месяце платит проценты по дням от дня открытия: дня платежа ещё не было.
            val firstPay = l.firstPayMonth()
            if (firstPay != null && ym < firstPay) { payOnce(l.startsOn); markLate(); return@forEachIndexed }
            val closed = l.closedOn
            if (closed != null && ym > closed.ym) { bal[i] = 0L; return@forEachIndexed }
            if (closed != null && ym == closed.ym) closing += i
            // Закрыт рефинансированием раньше дня платежа: платежа и процентов нет, но досрочка в свою дату идёт.
            if (closed != null && ym == closed.ym && payDate > closed) { payOnce(); return@forEachIndexed }
            if (bal[i] == 0L) {
                pendingRecalc[i] = false
                // Освободившийся платёж идёт на досрочку (снежный ком) каждый месяц после закрытия:
                // человек этот платёж больше не платит, и деньги остаются у него. Кредит, у которого
                // долга не было никогда, не освобождает ничего: платёж по нему не платился.
                // У аннуитета это платёж по договору, у дифференцированного последний уплаченный.
                if (closed == null && hadDebt[i]) {
                    // Аннуитет после пересчёта «уменьшить платёж» освобождает новый действующий платёж,
                    // а не договорный (`B-721`): именно его человек перестаёт платить.
                    val active = payOverride[i]
                    freed += when {
                        active != null -> active
                        l.kindOn(ym.first) == PaymentKind.DIFFERENTIATED -> lastPay[i]
                        else -> l.paymentAt(payDate).v
                    }
                }
                return@forEachIndexed
            }
            val int = periodInterest(l, ym, Kop(bal[i]))
            interest += int.v
            eachInt[i] = int.v
            // Отсрочка (решение владельца 28.11, B-36) и льготный период (B-38): обязательного платежа
            // в этом месяце нет, тело не гасится, а проценты не теряются - они прибавляются к остатку
            // и уходят в долг. Досрочки в свои даты идут как обычно: это отдельное решение человека,
            // а не платёж по графику. График один: льгота не заводит второй расчёт.
            val pause = l.pauseOf(ym)
            if (pause != null) {
                bal[i] += int.v
                payOnce()
                markLate()
                eachSkipped[i] = pause
                return@forEachIndexed
            }
            val need = bal[i] + int.v
            val early = mine.filter { it.date <= payDate }
            // День закрытия долга: первое полное погашение или день, когда досрочки добирают долг
            // с процентами. Погашение в свою дату закрывает весь долг: обязательного платежа тогда нет.
            var acc = 0L
            var closeAt: Date? = null
            early.forEach { o ->
                acc += want(o, need)
                if (closeAt == null && acc >= need) closeAt = o.date
            }
            val day = closeAt
            if (day != null) {
                // Проценты закрытия по фактическим дням (`B-449`): погашение раньше дня платежа платит
                // тело × дневные ставки от прошлого дня платежа до дня закрытия, месячные 1/12 сюда
                // не входят. В сам день платежа остаются месячные: это тот же день, что обычный платёж.
                val closeInt = if (day < payDate) closingInterest(l, ym, bal[i], day) else int.v
                val owed = bal[i] + closeInt
                var left = owed
                early.forEach { o ->
                    val x = minOf(want(o, owed), left)
                    if (x > 0L) {
                        oncePaid[i] += OncePayment(o.date, Kop(x), o.account ?: l.account)
                        left -= x
                    }
                }
                bal[i] = 0L
                pendingRecalc[i] = false
                closedHere[i] = true
                eachPre[i] += owed
                eachInt[i] = closeInt
                interest += closeInt - int.v
            } else {
                // Режим «уменьшить платёж»: платёж пересчитывается так, чтобы кредит закрылся в прежний месяц.
                // Остаток берётся после досрочек этого месяца: срок остаётся, а платёж становится меньше.
                val recalc = early.any { it.effect == PrepayEffect.PAYMENT }
                val payNow = when {
                    // Дифференцированный: тело равными долями и проценты на остаток. Досрочка «уменьшать
                    // платёж» пересчитывает тело так, чтобы кредит закрылся в прежний месяц, и срок остаётся.
                    l.kindOn(ym.first) == PaymentKind.DIFFERENTIATED -> {
                        if (recalc || pendingRecalc[i]) {
                            val afterPrepay = maxOf(0L, bal[i] - early.sumOf { minOf(want(it, bal[i]), bal[i]) })
                            val by = naturalEndOf(i)
                            body[i] = if (by == null || by < ym || afterPrepay == 0L) {
                                body[i]
                            } else {
                                bodyToCloseBy(Kop(afterPrepay), ym, by).v
                            }
                            pendingRecalc[i] = false
                        }
                        body[i] + int.v
                    }
                    recalc -> {
                        val afterPrepay = maxOf(0L, bal[i] - early.sumOf { minOf(want(it, bal[i]), bal[i]) })
                        val by = naturalEndOf(i)
                        val fresh = if (by == null || by < ym || afterPrepay == 0L) {
                            l.paymentAt(payDate).v
                        } else {
                            paymentToCloseBy(l, Kop(afterPrepay), ym, by, int).v
                        }
                        payOverride[i] = fresh
                        payOverrideFrom[i] = ym
                        pendingRecalc[i] = false
                        fresh
                    }
                    else -> {
                        // Досрочка была после дня платежа: платёж этого месяца не переписываем,
                        // новый считаем здесь, в первом месяце с обычным платежом (`B-336`).
                        if (pendingRecalc[i]) {
                            pendingRecalc[i] = false
                            val by = naturalEndOf(i)
                            val fresh = if (by == null || by < ym || bal[i] == 0L) {
                                l.paymentAt(payDate).v
                            } else {
                                paymentToCloseBy(l, Kop(bal[i]), ym, by, int).v
                            }
                            payOverride[i] = fresh
                            payOverrideFrom[i] = ym
                        }
                        // Новая запись условий после пересчёта главнее: банк назначил свой платёж,
                        // и план идёт по нему, а не по нашему пересчёту.
                        val since = payOverrideFrom[i]
                        val termsWin = since != null && l.terms.any { it.from > since.day(l.day) && it.from <= payDate }
                        if (payOverride[i] != null && termsWin) {
                            payOverride[i] = null
                            payOverrideFrom[i] = null
                        }
                        payOverride[i] ?: l.paymentAt(payDate).v
                    }
                }
                val pay = minOf(payNow, need)
                bal[i] = need - pay
                pays += pay
                each[i] = pay
                lastPay[i] = pay
                // Досрочки встают в свои даты и гасят то, что осталось после платежа.
                payOnce()
                markLate()
            }
        }
        // Кредит, закрытый рефинансированием в этот месяц и не раньше дня регулярной досрочки, ещё принимает
        // ежемесячную досрочку: она идёт в свой день из настроек.
        val takesExtra = closing.filter { i -> loans[i].closedOn?.let { it >= prepay.dayIn(loans[i], ym) } == true }
        closing.filter { it !in takesExtra }.forEach { bal[it] = 0L }
        var budget = if (prepay.noPrepay(ym)) 0L else {
            val want = prepay.monthly.v + (if (prepay.snowball) freed else 0L) + carry
            minOf(want, prepay.cap[ym]?.v ?: Long.MAX_VALUE)
        }
        // Остаток месяца (FIN-REMAINDER) идёт своим бюджетом поверх ежемесячной досрочки: пропуск месяца
        // в расписании и политика нехватки на него не действуют, потому что это уже свободные деньги.
        val wanted = prepay.remainder[ym]?.v ?: 0L
        // Раскладка бюджета по порядку долгов: и ежемесячная досрочка, и остаток идут одним правилом.
        // [minimum] это наименьшая частичная досрочка, которую принимает банк: меньшая сумма не платится
        // и остаётся в бюджете месяца. Остаток долга меньше минимума проходит всегда: это полное закрытие.
        // [regular] помечает бюджет регулярной досрочки: только он участвует в пересчёте платежа.
        val regularPaid = LongArray(loans.size)
        fun distribute(start: Long, regular: Boolean): Long {
            var left = start
            for (ref in order) {
                if (left <= 0L) break
                when (ref) {
                    is DebtRef.OfLoan -> {
                        val i = ids.indexOf(ref.id)
                        if (i < 0) continue
                        // Кредит, открытый рефинансированием, принимает досрочку только с месяца первого платежа.
                        if (loans[i].firstPayMonth()?.let { ym < it } == true) continue
                        val x = minOf(left, bal[i])
                        if (x <= 0L) continue
                        val minimum = loans[i].prepayMinimumOn(ym.first)
                        if (x < minimum.v && x < bal[i]) continue
                        bal[i] -= x
                        left -= x
                        eachPre[i] += x
                        prepaidHere[i] += x
                        if (regular) regularPaid[i] += x
                    }
                    is DebtRef.OfCard -> {
                        val d = debts.firstOrNull { it.ref == ref } ?: continue
                        val room = d.room(ym).v
                        if (room <= 0L) continue
                        val x = minOf(left, room)
                        left -= d.repay(ym, Kop(x)).v
                    }
                }
            }
            return left
        }
        // Сумма стратегии «Цели»: адресат назван очередью, а не общим порядком.
        // Банковский минимум тот же: меньшая частичная досрочка не платится и ждёт своего кредита.
        prepay.assigned[ym].orEmpty().forEach { (id, amount) ->
            val i = ids.indexOf(id)
            if (i < 0) return@forEach
            if (loans[i].firstPayMonth()?.let { ym < it } == true) return@forEach
            val queued = amount.v + (queueCarry[id] ?: 0L)
            if (queued <= 0L) return@forEach
            val x = minOf(queued, bal[i])
            val minimum = loans[i].prepayMinimumOn(ym.first).v
            if (x <= 0L || (x < minimum && x < bal[i])) {
                queueCarry[id] = queued
                return@forEach
            }
            bal[i] -= x
            eachPre[i] += x
            prepaidHere[i] += x
            // Кредит закрылся: ждать больше нечего, недобранное остаётся на счёте.
            if (bal[i] == 0L) queueCarry.remove(id)
            else if (queued > x) queueCarry[id] = queued - x else queueCarry.remove(id)
        }
        val leftRegular = distribute(budget, true)
        // Остаток бюджета не теряется: он копится до следующего месяца. В пропущенном месяце накопление
        // не тратится и не сбрасывается, а без единого долга копить некуда.
        carry = when {
            prepay.noPrepay(ym) -> carry
            leftRegular > 0L && (loans.indices.any { bal[it] > 0L } || debts.isNotEmpty()) -> leftRegular
            else -> 0L
        }
        // Пересчёт платежа (решение владельца 28.11, `B-44`): регулярная досрочка уменьшает платёж, а не срок.
        // Она встаёт после платежа месяца, поэтому новый платёж действует со следующего месяца, а срок
        // остаётся прежним: кредит закрывается в тот же месяц, что без досрочки.
        val recalcPayment = prepay.effect == PrepayEffect.PAYMENT ||
            loans.any { it.prepayEffect == PrepayEffect.PAYMENT }
        if (recalcPayment) {
            loans.indices.forEach { i ->
                // Своя схема у кредита сильнее общей (`B-362`): банк может уменьшать платёж
                // по одному кредиту и сокращать срок по другому.
                val effect = loans[i].prepayEffect ?: prepay.effect
                if (effect != PrepayEffect.PAYMENT) return@forEach
                if (regularPaid[i] <= 0L || bal[i] <= 0L) return@forEach
                val by = naturalEndOf(i)
                if (by == null || by <= ym) return@forEach
                when (loans[i].kindOn(ym.first)) {
                    PaymentKind.DIFFERENTIATED -> body[i] = bodyToCloseBy(Kop(bal[i]), ym.next(), by).v
                    PaymentKind.ANNUITY -> {
                        payOverride[i] = paymentToCloseBy(loans[i], Kop(bal[i]), ym.next(), by).v
                        payOverrideFrom[i] = ym
                    }
                }
            }
        }
        val policyApplied = wanted - distribute(wanted, false)
        // Проценты по дням до дня досрочки (решение владельца 29.11, `B-105`): банк берёт проценты за дни,
        // когда деньги были должны. Тело, погашенное раньше дня платежа, после своего дня процентов не несёт,
        // погашенное позже - несёт их ещё несколько дней. Поправка та же, что в первой версии:
        // сумма × ставка × дни / дни года, знак даёт разница дня досрочки и дня платежа.
        // В месяце закрытия долга поправки нет: проценты закрытия уже посчитаны по день закрытия (`B-449`).
        loans.indices.forEach { i ->
            if (closedHere[i]) return@forEach
            val payDate = ym.day(loans[i].dayOn(ym.first))
            var corr = interestCorrection(loans[i], payDate, prepaidHere[i], prepay.dayIn(loans[i], ym))
            oncePaid[i].forEach { corr += interestCorrection(loans[i], payDate, it.amount.v, it.date) }
            if (corr != 0L) {
                eachInt[i] += corr
                bal[i] = maxOf(0L, bal[i] + corr)
            }
        }
        takesExtra.forEach { bal[it] = 0L }
        LoanMonth(
            ym,
            loans.indices.map { i ->
                LoanRow(
                    ids[i],
                    Kop(bal[i]),
                    Kop(each[i]),
                    Kop(eachPre[i]),
                    Kop(eachInt[i]),
                    oncePaid[i],
                    eachSkipped[i],
                )
            },
            Kop(policyApplied),
            Kop(freed),
            queueLeft = queueCarry.mapValues { (_, v) -> Kop(v) },
            onceLeft = onceCarry.mapValues { (_, parts) -> Kop(parts.values.sum()) },
            carryOver = Kop(carry),
        )
    }
}

/**
 * Проценты на тело [bal] с дня [from] по день [to], день [to] не входит, по ставке каждого дня.
 * Нужны там, где месячных процентов ещё нет: первый платёж кредита, открытого не в день платежа,
 * и полное погашение до дня платежа (`B-449`). Отрезок делится по годам: високосный год даёт 366 (`B-487`).
 */
private fun daysInterest(l: Loan, bal: Long, from: Date, to: Date): Long {
    if (bal <= 0L || to <= from) return 0L
    val byLength = HashMap<Int, Long>()
    var d = from
    while (d < to) {
        val length = if (Date.isLeap(d.y)) 366 else 365
        byLength[length] = (byLength[length] ?: 0L) + l.rateAt(d).v
        d = d.plusDays(1)
    }
    return byLength.entries.sumOf { (length, sum) -> divRound(bal * sum, 10_000L * length) }
}

/**
 * Проценты закрытия долга [bal] в день [day]: чистые дни от прошлого дня платежа (день платежа этого
 * месяца, если погашение позже него, иначе день платежа прошлого месяца) или от открытия кредита, если
 * первого платежа ещё не было. День платежа входит, день закрытия нет. Месячные проценты 1/12 здесь
 * не участвуют: полное погашение считается по фактическим дням (`B-449`).
 */
private fun closingInterest(l: Loan, ym: YearMonth, bal: Long, day: Date): Long {
    val payDay = ym.day(l.dayOn(day))
    val prev = if (day > payDay) payDay else ym.prev().day(l.dayOn(day))
    val open = l.startsOn
    val from = if (open != null && open > prev) open else prev
    return daysInterest(l, bal, from, day)
}

/**
 * Поправка процентов на дни между днём платежа [payDate] и днём движения денег [day]: банк берёт проценты
 * за дни, когда деньги были должны, а не за целый месяц (`B-105`). Сумма × ставка × дни, знак даёт
 * разница дня движения и дня платежа; отрезок делится по годам, високосный год даёт 366 (`B-487`).
 * Так считается частичная досрочка; полное погашение живёт по своему правилу фактических дней ([closingInterest]).
 */
private fun interestCorrection(l: Loan, payDate: Date, amount: Long, day: Date): Long {
    val days = day.epochDay - payDate.epochDay
    if (amount <= 0L || days == 0L) return 0L
    val rate = l.rateAt(day).v
    val from = if (days > 0L) payDate else day
    val to = if (days > 0L) day else payDate
    val byLength = HashMap<Int, Long>()
    var d = from
    while (d < to) {
        val length = if (Date.isLeap(d.y)) 366 else 365
        byLength[length] = (byLength[length] ?: 0L) + 1L
        d = d.plusDays(1)
    }
    val sum = byLength.entries.sumOf { (length, count) -> divRound(amount * rate * count, 10_000L * length) }
    return if (days > 0L) sum else -sum
}

/**
 * Проценты месяца [ym] по кредиту [l] с остатком [bal] на начало периода (до платежа [Loan.day]).
 *
 * Обычно месячные: остаток × ставка периода / 12, ставка - на первый день периода (день после прошлого платежа).
 * По дням - в двух случаях: первый платёж кредита, открытого [Loan.startsOn] не в день платежа (дни от открытия
 * до платежа), и смена ставки внутри периода. Смена ставки в первый день периода или раньше действует на весь
 * период. Так же считает первая версия, числа совпадают до копейки.
 */
/**
 * Проценты месяца [ym] по кредиту [loan] с остатком [balance] на начало месяца: тот же расчёт, что в плане.
 * Первый платёж кредита, открытого не в день платежа, считается по дням от даты открытия (`B-487`);
 * в остальных случаях месячные 1/12. Лист кредита берёт это число у ядра, а не считает своё (`B-485`).
 */
fun loanMonthInterest(loan: Loan, balance: Kop, ym: YearMonth): Kop =
    if (balance.v <= 0L) Kop(0) else periodInterest(loan.copy(balance = balance), ym, balance)

private fun periodInterest(l: Loan, ym: YearMonth, bal: Kop): Kop {
    val prev = ym.prev().day(l.dayOn(ym.first))
    val pay = ym.day(l.dayOn(ym.first))
    val open = l.startsOn
    if (open != null && open > prev && ym == l.firstPayMonth()) {
        return Kop(daysInterest(l, bal.v, open, pay))
    }
    if (l.terms.any { it.from > prev && it.from < pay }) {
        var sum = 0L
        var days = 0L
        var d = prev
        while (d < pay) { sum += l.rateAt(d).v; days++; d = d.plusDays(1) }
        return Kop(divRound(bal.v * sum, 120_000L * days))
    }
    return Kop(divRound(bal.v * l.rateAt(prev).v, 120_000L))
}

/**
 * Остаток на начало месяца [month] по графику: остаток предыдущего месяца. Для первого месяца графика
 * начало задаёт [first] - остаток из карточки кредита. Месяц вне графика даёт [first], если он раньше первого.
 */
fun List<LoanMonth>.balanceBefore(month: YearMonth, id: LoanId, first: Kop): Kop {
    val prev = firstOrNull { it.ym >= month }?.ym?.prev() ?: lastOrNull()?.ym ?: return first
    return firstOrNull { it.ym == prev }?.balanceOf(id) ?: first
}

/** Накопленные проценты по кредиту на конец месяца [month]: сумма процентов всех месяцев графика до него включительно. */
fun List<LoanMonth>.interestThrough(month: YearMonth, id: LoanId): Kop =
    Kop(filter { it.ym <= month }.sumOf { it.interestOf(id).v })

/** Месяц закрытия кредита в графике: первый месяц с нулевым остатком после открытия. null - не закрылся в графике. */
fun loanEndMonth(months: List<LoanMonth>, loan: Loan): YearMonth? {
    val open = loan.startsOn?.ym
    return months.firstOrNull { (open == null || it.ym >= open) && it.balanceOf(loan.id).v == 0L }?.ym
}

/** Месяц, когда закрыты все кредиты списка (null - до конца графика есть долг). */
fun allLoansClosed(months: List<LoanMonth>): YearMonth? =
    months.firstOrNull { it.rows.all { r -> r.balance.v == 0L } }?.ym

// ---------------------------------------------------------------------------------------------
// Долг на дату
// ---------------------------------------------------------------------------------------------

/**
 * Долг на день: остаток после последнего платежа и проценты за прошедшие дни по ставке каждого дня.
 * [since] - день последнего платежа (проценты идут со следующего).
 */
data class LoanDebt(val principal: Kop, val accrued: Kop, val days: Int, val since: Date) {
    val total: Kop get() = principal + accrued
}

/**
 * Долг кредита на день [d] по графику [months]. Проценты идут со дня последнего платежа по ставке каждого дня
 * (остаток × сумма ставок по дням / дни года), поэтому смена ставки в середине периода учтена точно.
 *
 * Разовая досрочка датируется своим днём, а не днём регулярной. График ставит досрочки месяца после
 * платежа, поэтому до дня платежа они в остатке не видны. Если платёж этого месяца ещё впереди,
 * досрочки месяца с датой не позже [d] уменьшают остаток со своего дня: разовые из [prepay] и регулярная
 * (её день из настроек, доля - из графика за вычетом разовых этого месяца).
 */
fun loanDebtAt(loan: Loan, months: List<LoanMonth>, d: Date, prepay: PrepayPlan = PrepayPlan()): LoanDebt {
    val last = months.lastOrNull { it.ym.day(loan.dayOn(d)) <= d && (loan.startsOn?.let { s -> it.ym.day(loan.dayOn(d)) >= s } ?: true) }
    val start = last?.balanceOf(loan.id) ?: loan.balance
    // Кредит, открытый рефинансированием, начисляет проценты со дня открытия, а не с воображаемого платежа до него.
    val since = (last?.ym?.day(loan.dayOn(d)) ?: d.ym.prev().day(loan.dayOn(d))).let { s0 ->
        loan.startsOn?.let { maxOf(s0, it) } ?: s0
    }
    val days = maxOf(0, (d.epochDay - since.epochDay).toInt())
    val inMonth = prepay.once.filter { it.loan == loan.id && it.date.ym == d.ym }
    val early = ArrayList<Pair<Date, Kop>>()
    if (last == null || last.ym < d.ym) {
        inMonth.filter { it.date <= d }.forEach { early += it.date to it.amount }
        val monthly = (months.firstOrNull { it.ym == d.ym }?.prepayOf(loan.id)?.v ?: 0L) - inMonth.sumOf { it.amount.v }
        val on = prepay.dayIn(loan, d.ym)
        if (monthly > 0L && on <= d) early += on to Kop(monthly)
    }
    val byLength = HashMap<Int, Long>()
    for (k in 0 until days) {
        val day = since.plusDays(k.toLong())
        val paid = early.filter { it.first <= day }.sumOf { it.second.v }
        val length = if (Date.isLeap(day.y)) 366 else 365
        byLength[length] = (byLength[length] ?: 0L) + (start.v - minOf(start.v, paid)) * loan.rateAt(day).v
    }
    val paid = early.sumOf { it.second.v }
    val accrued = byLength.entries.sumOf { (length, sum) -> divRound(sum, 10_000L * length) }
    return LoanDebt(Kop(start.v - minOf(start.v, paid)), Kop(accrued), days, since)
}

// ---------------------------------------------------------------------------------------------
// Кредит в одиночку: срок, проценты, платёж по сроку
// ---------------------------------------------------------------------------------------------

/** Итог расчёта одного кредита: месяц закрытия (null - не закрывается за [limit] месяцев), проценты, платёж. */
data class LoanRun(
    val end: YearMonth?,
    val interest: Kop,
    val payment: Kop,
    /** Первый платёж графика: у дифференцированного он больше всех остальных. */
    val first: Kop = payment,
    /** Последний платёж графика: у дифференцированного он меньше всех остальных. */
    val last: Kop = payment,
)

/**
 * Кредит один, без досрочки: месяц закрытия и все проценты с месяца [from].
 * [limit] - предел расчёта: 600 месяцев это 50 лет, ипотека на 20 лет в него входит целиком.
 */
fun runAlone(loan: Loan, from: YearMonth, payment: Kop = loan.payment, limit: Int = 600): LoanRun {
    val months = monthsFrom(from, limit)
    val lm = loanSchedule(listOf(loan), months)
    val firstOpen = loan.startsOn?.ym ?: from
    val end = lm.firstOrNull { it.ym >= firstOpen && it.balanceOf(loan.id).v == 0L }?.ym
    val paid = lm.mapNotNull { it.row(loan.id)?.pay?.takeIf { p -> p.v > 0L } }
    return LoanRun(
        end = end,
        interest = Kop(lm.sumOf { it.interest.v }),
        payment = payment,
        first = paid.firstOrNull() ?: payment,
        last = paid.lastOrNull() ?: payment,
    )
}

/**
 * Наименьший платёж (до копейки), при котором кредит [make] закрывается не позже месяца [by].
 * Ищется делением пополам по самому графику, поэтому округление процентов то же, что в плане.
 */
fun minPaymentToClose(make: (Kop) -> Loan, from: YearMonth, by: YearMonth): Kop {
    val months = monthsFrom(from, monthsBetween(from, by) + 1)
    val id = make(Kop(0)).id
    fun closes(p: Kop) = loanSchedule(listOf(make(p)), months).last().balanceOf(id).v == 0L
    var lo = 0L
    var hi = make(Kop(0)).balance.v * 2 + 100
    while (lo < hi) {
        val mid = (lo + hi) / 2
        if (closes(Kop(mid))) hi = mid else lo = mid + 1
    }
    return Kop(lo)
}

/**
 * Наименьший равный платёж (до копейки), при котором кредит [loan] закроется не позже месяца [by].
 * Это режим «уменьшить платёж» ([com.wolfpaw.consigliere.core.model.PrepayEffect.PAYMENT]):
 * срок остаётся прежним, а платёж становится меньше.
 *
 * [balance] это остаток тела после досрочки в месяце [from]. [firstInterest] это проценты этого месяца:
 * они начислены на остаток до досрочки и уже известны, поэтому первый месяц считается отдельно,
 * а дальше работает обычный график. Последний платёж ограничен остатком с процентами,
 * это делает сам график (`minOf(платёж, остаток с процентами)`).
 *
 * Считается делением пополам по тому же графику, поэтому проценты и округление в копейку те же, что в плане.
 * Условия кредита сохраняются: история ставок и смены платежа с даты работают как в плане, а сам платёж
 * подставляется во все записи условий: иначе график взял бы старый платёж.
 * Ноль или минус остатка дают ноль: гасить нечего.
 */
fun paymentToCloseBy(
    loan: Loan,
    balance: Kop,
    from: YearMonth,
    by: YearMonth,
    firstInterest: Kop = Kop(0),
): Kop {
    if (balance.v + firstInterest.v <= 0L || by < from) return Kop(0)
    val tail = monthsThrough(from.next(), by)
    fun closes(p: Long): Boolean {
        // Первый месяц: долг с процентами минус платёж. Ноль или минус значит, что долг закрыт сразу.
        val rest = balance.v + firstInterest.v - p
        if (rest <= 0L) return true
        if (tail.isEmpty()) return false
        val probe = loan.copy(
            balance = Kop(rest),
            payment = Kop(p),
            terms = loan.terms.map { it.copy(payment = Kop(p)) },
            startsOn = null,
            closedOn = null,
        )
        return loanSchedule(listOf(probe), tail).last().balanceOf(loan.id).v == 0L
    }
    // Верхняя граница с запасом: платёж вдвое больше остатка закрывает долг первым же платежом.
    var lo = 0L
    var hi = (balance.v + firstInterest.v) * 2 + 100
    while (lo < hi) {
        val mid = (lo + hi) / 2
        if (closes(mid)) hi = mid else lo = mid + 1
    }
    return Kop(lo)
}

/** Платёж кредита, открытого [Loan.startsOn], при котором он закроется за [months] платежей. */
fun paymentForTerm(loan: Loan, months: Int): Kop {
    require(months >= 1) { "срок меньше месяца: $months" }
    val first = requireNotNull(loan.firstPayMonth()) { "у кредита нет даты открытия" }
    return minPaymentToClose({ p -> loan.copy(payment = p) }, loan.startsOn?.ym ?: first, first.plusMonths(months - 1))
}

/** Платёж аннуитета: долг [balance] под [rateBp] за [months] платежей, платёж 25-го. */
fun annuityPayment(balance: Kop, rateBp: Bp, months: Int): Kop = paymentForTerm(
    Loan(LoanId("annuity"), "аннуитет", balance, rateBp, Kop(0), 25, startsOn = Date(2000, 1, 25)),
    months,
)

/** Кредит в виде «выдан [issuedOn] на сумму [amount]»: долг равен сумме, отсчёт процентов от даты выдачи. */
fun Loan.asIssued(amount: Kop, issuedOn: Date): Loan = copy(balance = amount, startsOn = issuedOn, closedOn = null)

/**
 * Платежи от выдачи до начала плана: месяцы строго до [planStart], тем же расчётом, что и сам план,
 * с историей условий кредита. Пусто, если кредит выдан не раньше начала плана или даты выдачи нет.
 */
fun loanHistory(issued: Loan, planStart: YearMonth): List<LoanMonth> {
    val open = issued.startsOn ?: return emptyList()
    if (open.ym >= planStart) return emptyList()
    return loanSchedule(listOf(issued), monthsThrough(open.ym, planStart.prev()))
}

/** Остаток на начало плана по графику от выдачи: после последнего платежа до [planStart]; платежей не было - вся сумма. */
fun balanceAtPlanStart(issued: Loan, planStart: YearMonth): Kop =
    loanHistory(issued, planStart).lastOrNull()?.balanceOf(issued.id) ?: issued.balance

/**
 * Данные кредита, согласованные с планом: остаток на начало плана [planStart] считается по графику от даты выдачи,
 * а не вводится руками. Выдан в первом месяце плана или позже - открывается датой выдачи с долгом [Loan.balance],
 * платежи начинаются со следующего дня платежа. У кредита без даты выдачи ничего не меняется.
 */
fun Loan.settled(issuedOn: Date, planStart: YearMonth): Loan {
    val asIssued = asIssued(balance, issuedOn)
    return if (issuedOn.ym >= planStart) asIssued
    else asIssued.copy(balance = balanceAtPlanStart(asIssued, planStart), startsOn = null)
}

/**
 * Новый действующий кредит «с даты выдачи»: [amount] выдана [issuedOn] под [rateBp], платёж [day]-го.
 * Остаток на начало плана [planStart] считается по графику от выдачи.
 */
fun issuedLoan(
    id: LoanId,
    name: String,
    amount: Kop,
    issuedOn: Date,
    rateBp: Bp,
    day: Int,
    payment: Kop,
    planStart: YearMonth,
    account: AccountId? = null,
): Loan = Loan(id, name, amount, rateBp, payment, day, account = account).settled(issuedOn, planStart)

// ---------------------------------------------------------------------------------------------
// Платёж по сроку и остаток платежей
// ---------------------------------------------------------------------------------------------

/** Остаток кредита [id] на начало месяца [m] по графику с [planStart]: после платежа прошлого месяца, с досрочкой. */
fun principalBefore(
    loans: List<Loan>,
    planStart: YearMonth,
    id: LoanId,
    m: YearMonth,
    prepay: PrepayPlan = PrepayPlan(),
): Kop {
    val l = loans.firstOrNull { it.id == id } ?: return Kop(0)
    if (m <= planStart) return l.balance
    return loanSchedule(loans, monthsThrough(planStart, m.prev()), prepay).last().balanceOf(id)
}

/**
 * Платёж кредита [id], если с даты [from] ставка [rateBp] и кредит закрывается за [months] платежей,
 * считая с первого платежа на эту дату или позже. Долг берётся из графика на начало этого месяца.
 */
fun paymentForTermFrom(
    loans: List<Loan>,
    planStart: YearMonth,
    id: LoanId,
    from: Date,
    rateBp: Bp,
    months: Int,
    prepay: PrepayPlan = PrepayPlan(),
): Kop {
    val l = loans.firstOrNull { it.id == id } ?: throw IllegalArgumentException("нет кредита $id")
    val first = l.payMonthFrom(from)
    val start = l.copy(balance = principalBefore(loans, planStart, id, first, prepay), startsOn = null, closedOn = null)
    return minPaymentToClose({ p -> start.changedFrom(from, rateBp, p) }, first, first.plusMonths(months - 1))
}

/** Сколько платежей осталось с даты [from] до закрытия кредита [id] по нынешним условиям, без досрочки; null - не закроется. */
fun paymentsLeftFrom(
    loans: List<Loan>,
    planStart: YearMonth,
    id: LoanId,
    from: Date,
    prepay: PrepayPlan = PrepayPlan(),
): Int? {
    val l = loans.firstOrNull { it.id == id } ?: return null
    val first = l.payMonthFrom(from)
    val start = l.copy(balance = principalBefore(loans, planStart, id, first, prepay), startsOn = null, closedOn = null)
    val run = runAlone(start, first)
    return run.end?.let { monthsBetween(first, it) + 1 }
}

/** Что даёт смена условий: закрытие и проценты кредита по одному, без досрочки, до и после. */
data class TermsPreview(val before: LoanRun, val after: LoanRun) {
    /** Экономия процентов: может быть отрицательной, если условия стали хуже. */
    val saved: Kop get() = before.interest - after.interest
}

/** Предпросмотр смены условий: тот же кредит в одиночку, со старыми и с новыми условиями, весь срок с начала плана. */
fun termsPreview(loan: Loan, planStart: YearMonth, changed: Loan): TermsPreview =
    TermsPreview(runAlone(loan, planStart), runAlone(changed, planStart))

/**
 * Исправление данных кредита, введённых с ошибкой: остаток и день платежа меняются всегда,
 * ставка и платёж только пока нет истории условий. С историей прошлое не трогаем: условия меняет «Изменить с даты».
 */
fun Loan.corrected(balance: Kop, rateBp: Bp, payment: Kop, day: Int): Loan =
    if (terms.isEmpty()) copy(balance = balance, rateBp = rateBp, payment = payment, day = day) else copy(balance = balance, day = day)
