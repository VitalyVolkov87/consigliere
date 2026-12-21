package com.wolfpaw.consigliere.core.debt

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.divRound
import com.wolfpaw.consigliere.core.model.Bp
import com.wolfpaw.consigliere.core.model.CardTerms
import com.wolfpaw.consigliere.core.model.GraceMode
import com.wolfpaw.consigliere.core.model.of

/**
 * Строка графика по карте: платёж в день [date], сколько в нём процентов и основного долга,
 * и долг после платежа.
 *
 * [payment] = [interest] + [principal], [debtAfter] - остаток основного долга после строки.
 * Проценты в модель долга не капитализируются: они начисляются за период и гасятся этой же строкой,
 * поэтому сумма [principal] за весь график плюс разовые погашения равна исходному долгу до копейки.
 *
 * [cashInterest] это часть [interest], начисленная на снятие наличных по ставке снятия. Человек видит её
 * отдельной строкой обязательств `card-cash:`, чтобы не путать с процентами за покупки.
 * [cashBody] это долг снятия, на который уже идут проценты, после строки: по нему считается долг между
 * строками. Комиссия входит и в него, и в базу процентов.
 *
 * [uncovered]: сколько начисленных процентов строка не покрыла: платёж меньше процентов (например,
 * строка банка меньше начисленного за месяц). Такие проценты не уходят в тело и не делают погашение
 * отрицательным: они стоят отдельным компонентом и переносятся на следующую строку, где гасятся первыми.
 *
 * [overpaid]: сколько погашения ушло сверх долга в эту дату. Это не платёж и не долг: излишек становится
 * своими деньгами на карте ([CardMoney.own]), поэтому в [payment] и [debtAfter] его нет.
 */
/** Покупка по карте. [cash] - снятие наличных или перевод с карты: своя ставка и комиссия. */
data class CardPurchase(val date: Date, val amount: Kop, val cash: Boolean = false) {
    init { require(amount.v > 0) { "покупка должна быть положительной: $amount" } }
}

data class CardRow(
    val date: Date,
    val payment: Kop,
    val interest: Kop,
    val principal: Kop,
    val debtAfter: Kop,
    val uncovered: Kop = Kop(0),
    val cashInterest: Kop = Kop(0),
    val cashBody: Kop = Kop(0),
    val overpaid: Kop = Kop(0),
    /**
     * Основной долг записанных покупок, погашенный в этой строке. Эти деньги ушли на жизнь в день покупки,
     * поэтому в план они второй раз не входят (решение владельца 28.11, `B-63`): в обязательство месяца
     * из строки идёт [payment] минус это число. Ноль у карты без записанных покупок.
     */
    val purchasePaid: Kop = Kop(0),
)

/**
 * Снятие наличных для графика: [date] это день записи, [body] это сумма на руки, [fee] это комиссия банка.
 * Долг карты растёт на [rise], и весь этот рост приносит проценты по ставке снятия (решение владельца
 * 28.11, B-02): комиссия тоже занятые у банка деньги. Так же считает график покупок, поэтому два
 * расчёта карты дают одно число.
 */
data class CashDraw(val date: Date, val body: Kop, val fee: Kop = Kop(0)) {
    init {
        require(body.v > 0L) { "снятие должно быть положительным: $body" }
        require(fee.v >= 0L) { "комиссия снятия не может быть отрицательной: $fee" }
    }

    /** Насколько вырос долг карты в день снятия. */
    val rise: Kop get() = body + fee
}

/**
 * График платежей по кредитке, когда известен только долг и условия, а истории покупок нет.
 * Нужен, чтобы долг карты входил в обязательства месяца (FIN-CARD-DEBT) одним числом.
 *
 * Правила:
 * - платёж раз в месяц в день [CardTerms.minDay]; первый платёж - первый такой день после начала расчёта
 *   и после льготы, поэтому платежей внутри льготы нет: платить нечего, банк ждёт;
 * - обязательный платёж = `max(долг × minPct, minFixed) + проценты`, но не больше остатка долга
 *   (`min(owed, …)`) - долг закрывается и тогда, когда минимум больше остатка;
 * - проценты по дням: `остаток × rateBp / 10000 × дни / дни года`, 365 или 366, округление половины от нуля до копейки
 *   (`divRound`) один раз на отрезок; дни считаются от прошлого платежа, для первого - от начала начисления.
 *   Ставка отрезка - `rateOn` дня платежа, то есть смена ставки с даты видна со следующего платежа;
 * - строка банка с `min = true` задаёт сумму платежа: она применяется к последнему дню [CardTerms.minDay]
 *   не позже своего срока [com.wolfpaw.consigliere.core.model.BankLine.until] и не больше остатка долга.
 *   Проценты при этом начисляются как обычно: строка задаёт платёж, а не отменяет проценты;
 * - льгота: пока она идёт, проценты не начисляются (0). Режимы: [GraceMode.MONTHS] - `grace` календарных
 *   месяцев от [from]; [GraceMode.MONTH_FIRST] - месяц покупки первый, до конца N-го месяца;
 *   [GraceMode.STATEMENT] - от дня выписки первого месяца плюс `grace` дней;
 *   [GraceMode.PURCHASE] - от [from] плюс `grace` дней;
 * - разовые погашения [extras] гасят основной долг в свою дату: процент за отрезок считается до этой даты,
 *   с этой даты - на уменьшенный остаток. Сама разовая сумма в [CardRow.principal] не попадает
 *   (иначе она посчиталась бы дважды), поэтому в строке закрытия разовым погашением
 *   [CardRow.principal] = 0, а [CardRow.payment] - только начисленные проценты. Сумма, которая больше долга,
 *   гасит долг до нуля, а остаток становится своими деньгами на карте: он виден в [CardRow.overpaid]
 *   и не теряется (решение владельца 25.11);
 * - платёж меньше начисленных процентов (строка банка или минимум ниже процентов) не растит тело:
 *   [CardRow.principal] = 0, а непокрытые проценты видны в [CardRow.uncovered] и переходят на следующую строку;
 * - график заканчивается, когда долг стал 0 (последняя строка с [CardRow.debtAfter] = 0), или на [until];
 * - снятие наличных [cash] это часть долга со своей ставкой: весь рост долга от снятия
 *   [CashDraw.rise], то есть сумма на руки и комиссия, приносит проценты по `cashRateBp` со дня снятия
 *   до погашения. Признак снятия [CardTerms.cashGrace] отодвигает начало на конец льготы карты:
 *   в льготу процентов по снятию нет. Снятие гасится последним: платежи сначала закрывают
 *   остальной долг, потом долг снятия. Проценты по снятию копятся в числителе «долг × ставка × дни»
 *   и округляются до копейки один раз на строку. Ставка снятия ноль значит прежнее поведение:
 *   долга снятия нет, лишних процентов и строк тоже.
 *
 * Допущения графика без истории покупок (старый движок с покупками удалён, `B-464`):
 * - льгота отсчитывается от [from], а не от дня покупки: другого дня у нас нет;
 * - льгота это отсрочка и процентов, и платежа: пока она идёт, обязательного платежа в графике нет,
 *   поэтому первая строка - первый день [CardTerms.minDay] после конца льготы. Долг за это время не меняется;
 * - проценты внутри льготы не начисляются и после неё не досчитываются задним числом: долг на [from]
 *   считается уже без них.
 *
 * @param card условия карты: день платежа, ставка, минимальный платёж, строки банка, смены условий.
 * @param debt долг на дату [from]; ноль или отрицательный долг даёт пустой график, если нет будущих снятий.
 * @param from дата, на которую [debt] верен: с неё начинается льгота и счёт дней.
 * @param until конец расчёта включительно: позже этой даты строк нет.
 * @param extras разовые погашения основного долга парами «дата - сумма»; суммы до [from] не учитываются.
 * @param graceFrom с какого дня считается льгота; по умолчанию [from]. Отдельный день нужен, когда
 *   долг пересчитан сверкой: счёт дней начинается с наблюдения, а льгота так и идёт от начала расчёта.
 * @param cash снятия наличных: в [debt] их ещё нет, график сам растит долг на сумму и комиссию,
 *   и весь этот рост приносит проценты по ставке снятия.
 * @param cashOpen долг снятия, уже сидящий в [debt] до первого снятия отрезка: перенос через сверку.
 * @param purchases записанные покупки с карты: в [debt] их ещё нет, график растит долг на каждую в её день
 *   по обычной ставке (решение владельца 28.11, `B-05`). Признак [CardPurchase.cash] здесь не читается:
 *   снятие приходит отдельным списком [cash], у него своя ставка и комиссия.
 * @param purchaseOpen основной долг записанных покупок, уже сидящий в [debt] до первого дня отрезка:
 *   перенос через сверку, как [cashOpen]. По нему видно, какую часть платежа в план не ставить.
 */
fun cardSchedule(
    card: CardTerms,
    debt: Kop,
    from: Date,
    until: Date,
    extras: List<Pair<Date, Kop>> = emptyList(),
    graceFrom: Date = from,
    cash: List<CashDraw> = emptyList(),
    cashOpen: Kop = Kop(0),
    purchases: List<CardPurchase> = emptyList(),
    purchaseOpen: Kop = Kop(0),
    /**
     * Дни полного погашения: в такой день платится весь долг, какой к нему накопился, и долг становится
     * нулём. Сумма не задаётся заранее: она и есть долг этого дня вместе с процентами, поэтому новая
     * трата до дня платежа меняет её сама (`B-260`).
     */
    closings: List<Date> = emptyList(),
): List<CardRow> {
    if (until < from) return emptyList()

    val prepays = extras
        .filter { it.second.v > 0L && it.first >= from && it.first <= until }
        .groupBy({ it.first }, { it.second.v })
        .map { (d, vs) -> d to vs.sum() }
        .sortedBy { it.first }
    // Полные погашения это такие же события дня, как разовые суммы, только размер известен в самом дне.
    val closes = closings.filter { it >= from && it <= until }.distinct().sorted()

    // Снятия: долг растёт на сумму и комиссию, и весь этот рост идёт под ставку снятия.
    // Ставка ноль значит прежнее поведение: долг снятия живёт в общем долге по обычной ставке.
    val draws = cash
        .filter { it.date >= from && it.date <= until }
        .sortedBy { it.date }
        .map {
            CashMove(
                date = it.date,
                rise = it.rise.v,
                bearing = if (card.cashRateOn(it.date).v > 0) it.rise.v else 0L,
                start = cashAccrualFrom(card, graceFrom, it.date),
            )
        }
    // Покупки: долг растёт в свой день по обычной ставке карты. Порядок погашения ниже: сначала долг
    // из выписки банка, потом записанные покупки, последним снятие.
    val buys = purchases
        .filter { !it.cash && it.date >= from && it.date <= until }
        .sortedBy { it.date }
    // Покупки, у которых есть срок льготы, идут группами по этому сроку: к нему их тело платится целиком,
    // иначе льгота потеряна и банк начислит проценты за весь срок (решение владельца 13.12, `B-535`).
    val slots = LinkedHashMap<Date?, BuySlot>()
    buys.forEach { p -> slots.getOrPut(purchaseDeadline(card, p.date)) { BuySlot(purchaseDeadline(card, p.date), 0L) } }
    val graceAt = draws.firstOrNull { it.start > it.date }?.start

    if (debt.v <= 0L && draws.isEmpty() && prepays.isEmpty() && buys.isEmpty()) return emptyList()

    // Льгота карты от точки отсчёта: начало начисления не раньше её конца. Дней льготы в процентах нет вовсе.
    val baseAccrual = maxOf(from, graceCut(card, graceFrom) ?: graceFrom)
    // Покупка со своим сроком льготы не приносит ни процентов, ни платежа до этого срока (`B-718`):
    // тело такой покупки не входит в процентный долг до её срока. Первый день, когда вообще что-то
    // должно платиться, это срок покупки или конец льготы остального долга карты.
    val hasOtherDebt = debt.v > purchaseOpen.v || draws.isNotEmpty()
    val dueStarts = ArrayList<Date>()
    if (hasOtherDebt) dueStarts += baseAccrual
    buys.forEach { buy -> dueStarts += purchaseDeadline(card, buy.date) ?: baseAccrual }
    val dueFrom = dueStarts.minOrNull() ?: baseAccrual
    if (baseAccrual > until && dueFrom > until) return emptyList()

    val lines = minLines(card)
    val rows = ArrayList<CardRow>()
    var owed = debt.v
    // Долг снятия в долге и его часть, на которую уже идут проценты: в льготу снятия вторая меньше.
    var open = if (card.cashRateOn(from).v > 0) minOf(cashOpen.v, owed) else 0L
    var accruing = open
    var since = baseAccrual
    var cashSince = from
    var interest = 0L
    var cashUnpaid = 0L
    val cashNum = HashMap<Int, Long>()
    var draw = 0
    var prepay = 0
    var buy = 0
    // Основной долг записанных покупок внутри [owed]: погашается после долга из выписки и до снятия.
    var bought = minOf(purchaseOpen.v, (owed - open).coerceAtLeast(0L))
    var graceDone = graceAt == null
    // Переплата этого дня: погашение больше долга не сгорает, а становится своими деньгами на карте.
    var over = 0L
    var closeIdx = 0
    // Тело, закрытое полным погашением: оно входит в платёж строки, но не в проценты.
    var closedBody = 0L
    var next = nextPayDay(card, after = dueFrom)

    /**
     * Погасить [x] основного долга: сначала долг из выписки, потом записанные покупки, потом тело снятия,
     * в нём сначала то, что в льготе.
     *
     * Возвращает остаток, который ушёл сверх долга (столько станет своими деньгами на карте), и сколько
     * из [x] ушло в записанные покупки: по второму числу план понимает, какую часть платежа не тратить второй раз.
     */
    fun reduce(x: Long): Pair<Long, Long> {
        val take = minOf(x, owed)
        var left = take
        val toOther = minOf(left, (owed - open - bought).coerceAtLeast(0L))
        left -= toOther
        val toBought = minOf(left, bought)
        bought -= toBought
        left -= toBought
        val toCash = left
        owed -= take
        if (toCash > 0L) {
            val free = open - accruing
            val fromFree = minOf(toCash, free)
            open -= toCash
            accruing -= (toCash - fromFree)
        }
        return (x - take) to toBought
    }

    /**
     * Погасить [x] тела записанных покупок: сначала покупки со сроком льготы, раньше срок - раньше платёж.
     * Возвращает, сколько ушло в покупки. Нужно, чтобы срок льготы платил тело, а не минимум.
     */
    fun reduceBought(x: Long): Long {
        var left = x
        slots.values
            .filter { it.left > 0L }
            .sortedWith(compareBy({ it.deadline == null }, { it.deadline?.epochDay ?: 0L }))
            .forEach { slot ->
                val take = minOf(left, slot.left)
                if (take > 0L) {
                    slot.left -= take
                    bought -= take
                    owed -= take
                    left -= take
                }
            }
        return x - left
    }

    /** Тело покупок, у которых срок льготы наступил к дню [day] включительно. */
    fun dueBought(day: Date): Long = slots.values
        .filter { it.left > 0L }
        .filter { slot -> val dl = slot.deadline; dl != null && dl <= day }
        .sumOf { it.left }

    /** Ближайший срок льготы раньше дня [day]: такой день платит тело сам, до дня платежа. */
    fun soonestDeadline(day: Date): Date? = slots.values
        .filter { it.left > 0L }
        .mapNotNull { slot -> slot.deadline?.takeIf { it < day } }
        .minOrNull()

    /** Тело покупок, которые ещё в льготе: процентов на него до срока нет (`B-718`). */
    fun graceBought(): Long =
        minOf(bought.coerceAtLeast(0L), slots.values.filter { it.deadline != null && it.left > 0L }.sumOf { it.left })

    /** Начислить проценты до дня [t]: обычные с дня [since], по снятию с дня [cashSince]. */
    fun accrueTo(t: Date) {
        if (t > since) {
            interest += interestOf(Kop((owed - open - graceBought()).coerceAtLeast(0L)), card.rateOn(next), since, t)
            since = t
        }
        if (t > cashSince) {
            if (accruing > 0L) {
                val rate = card.cashRateOn(next).v
                byYearLength(cashSince, t) { length, d ->
                    cashNum[length] = (cashNum[length] ?: 0L) + accruing * rate * d.toLong()
                }
            }
            cashSince = t
        }
    }

    /** Ближайшее событие до дня [limit] или в сам этот день, когда [inclusive]: снятие, покупка, конец льготы, погашение. */
    fun eventAt(limit: Date, inclusive: Boolean): Date? {
        fun fit(d: Date?): Date? = if (d != null && (if (inclusive) d <= limit else d < limit)) d else null
        return listOfNotNull(
            fit(draws.getOrNull(draw)?.date),
            fit(buys.getOrNull(buy)?.date),
            fit(prepays.getOrNull(prepay)?.first),
            fit(closes.getOrNull(closeIdx)),
            fit(if (graceDone) null else graceAt),
        ).minOrNull()
    }

    /**
     * Событие дня: снятия и покупки растят долг, конец льготы открывает счёт дней, погашения уменьшают долг.
     *
     * Покупка растит долг целиком. Свои деньги карты график не ведёт: переплата из погашений
     * уходит в строку закрытия долга, а трата после неё видна только в долге на день (`Engine.cardDebtOn`),
     * поэтому нетто сходится (B-67).
     */
    fun processAt(at: Date) {
        accrueTo(at)
        while (draw < draws.size && draws[draw].date == at) {
            val m = draws[draw]
            owed += m.rise
            open += m.bearing
            if (m.start <= at) accruing += m.bearing
            draw++
        }
        while (buy < buys.size && buys[buy].date == at) {
            val grow = buys[buy].amount.v
            owed += grow
            bought += grow
            slots[purchaseDeadline(card, buys[buy].date)]?.let { it.left += grow }
            buy++
        }
        if (!graceDone && graceAt == at) {
            accruing = open
            graceDone = true
        }
        while (prepay < prepays.size && prepays[prepay].first == at) {
            over += reduce(prepays[prepay].second).first
            prepay++
        }
        // Полное погашение: сначала считаются проценты этого дня (они уже начислены выше), потом
        // платится весь долг. Покупка или снятие в тот же день в долг уже вошли: человек платит после них.
        if (closeIdx < closes.size && closes[closeIdx] == at) {
            val cashPart = cashInterestOf(cashNum).v
            cashNum.clear()
            if (cashPart > 0L) {
                interest += cashPart
                cashUnpaid += cashPart
            }
            closedBody += owed
            owed = 0L
            open = 0L
            bought = 0L
            accruing = 0L
            closeIdx++
        }
    }

    /** Долг закрыт: строка в день [at] платит только начисленные к этому дню проценты и помнит излишек. */
    fun close(at: Date): CardRow {
        val row = CardRow(
            at, Kop(interest + closedBody), Kop(interest), Kop(closedBody), Kop(0),
            cashInterest = Kop(cashUnpaid), overpaid = Kop(over),
        )
        interest = 0
        cashUnpaid = 0
        over = 0
        closedBody = 0
        return row
    }

    /**
     * Погашения, случившиеся после закрытия долга: гасить нечего, поэтому вся их сумма становится
     * своими деньгами на карте. Строка на каждую дату, чтобы свои деньги на карте были видны по дням.
     */
    fun leftovers(): List<CardRow> = prepays.drop(prepay).map { (d, x) ->
        CardRow(d, Kop(0), Kop(0), Kop(0), Kop(0), overpaid = Kop(x))
    }

    // События до первого планового платежа: в льготу платежей нет, но долг растёт от снятия
    // и гасится в свою дату. Без этого экран показывал бы старый долг до конца льготы, хотя человек уже заплатил.
    while (true) {
        val at = eventAt(next, inclusive = false) ?: break
        processAt(at)
        if (owed == 0L) {
            rows += close(at)
            // Долг закрыт, но после этой даты может быть новая покупка: график не заканчивается,
            // иначе трата после погашения осталась бы без платежа (B-446).
            if (draw >= draws.size && buy >= buys.size && prepay >= prepays.size) {
                rows += leftovers()
                return rows
            }
        }
    }

    /**
     * Строка платежа в день [at]: проценты к этому дню и тело, которого требует день.
     * [bodyDue] это тело покупок со сроком льготы: оно платится первым, до общего порядка погашения.
     */
    fun payRow(at: Date, bodyDue: Long) {
        accrueTo(at)
        val cashPart = cashInterestOf(cashNum).v
        cashNum.clear()
        interest += cashPart
        cashUnpaid += cashPart
        val total = owed + interest
        val line = lines[at]
        // Строка банка задаёт платёж как есть: она бывает и меньше процентов, тогда проценты не покрыты.
        val minimum = if (line != null) {
            line
        } else {
            maxOf(Kop(owed).of(card.minPctOn(at)).v, card.minFixedOn(at).v) + interest
        }
        // Срок льготы сильнее минимума: покупку надо закрыть в срок, иначе проценты за весь срок.
        val due = minOf(total, maxOf(minimum, if (bodyDue > 0L) interest + bodyDue else 0L))
        // Погашение тела не бывает отрицательным: платёж меньше процентов сначала гасит проценты,
        // а непокрытый остаток процентов остаётся отдельным компонентом и переходит на следующую строку.
        val interestPaid = minOf(due, interest)
        var principal = due - interestPaid
        // Сначала покрываются проценты за покупки, потом за снятие: снятие гасится последним.
        val otherUnpaid = interest - cashUnpaid
        val cashPaid = minOf(cashUnpaid, (interestPaid - otherUnpaid).coerceAtLeast(0L))
        val paidBought = if (bodyDue > 0L) reduceBought(minOf(principal, bodyDue)) else 0L
        principal -= paidBought
        val tail = if (principal > 0L) reduce(principal).second else 0L
        rows += CardRow(
            date = at,
            payment = Kop(due),
            interest = Kop(interestPaid),
            principal = Kop(due - interestPaid),
            debtAfter = Kop(owed),
            uncovered = Kop(interest - interestPaid),
            cashInterest = Kop(cashPaid),
            cashBody = Kop(accruing),
            purchasePaid = Kop(paidBought + tail),
        )
        cashUnpaid -= cashPaid
        interest -= interestPaid
    }


    while (owed > 0L || draw < draws.size || prepay < prepays.size || buy < buys.size || !graceDone) {
        if (next > until || rows.size >= MAX_ROWS) break
        // Снятия, покупки и разовые погашения не позже дня платежа: процент за отрезок считается до их дня.
        while (true) {
            val at = eventAt(next, inclusive = true) ?: break
            processAt(at)
            if (owed == 0L) {
                // Долг закрыт разовым погашением: платёж в эту дату - только начисленные проценты.
                // Если позже есть покупка, график продолжается: у нового долга будет свой платёж.
                rows += close(at)
                if (draw >= draws.size && buy >= buys.size && prepay >= prepays.size) {
                    rows += leftovers()
                    return rows
                }
            }
        }

        // Срок льготы раньше дня платежа: тело покупки платится в свой срок, иначе льгота потеряна.
        val deadline = soonestDeadline(next)
        if (deadline != null) {
            while (true) {
                val at = eventAt(deadline, inclusive = true) ?: break
                processAt(at)
                if (owed == 0L) {
                    rows += close(at)
                    if (draw >= draws.size && buy >= buys.size && prepay >= prepays.size) {
                        rows += leftovers()
                        return rows
                    }
                }
            }
            if (owed > 0L) payRow(deadline, dueBought(deadline))
            // Что не влезло в платёж срока, теряет льготу и дальше гасится как обычный долг:
            // иначе срок в прошлом остался бы в очереди навсегда.
            slots.values.filter { slot -> val dl = slot.deadline; dl != null && dl <= deadline && slot.left > 0L }
                .forEach { it.deadline = null }
            continue
        }

        accrueTo(next)
        val cashPart = cashInterestOf(cashNum).v
        cashNum.clear()
        interest += cashPart
        cashUnpaid += cashPart
        // Долга пока нет: платить нечего, строку не пишем, ждём снятия или платежа.
        if (owed == 0L) {
            next = nextPayDay(card, after = next)
            continue
        }

        payRow(next, dueBought(next))
        next = nextPayDay(card, after = next)
    }
    // Долг закрыт, а погашения после этого дня ещё есть: они тоже становятся своими деньгами на карте.
    if (owed == 0L) rows += leftovers()
    return rows
}

/**
 * Срок льготы покупки [purchase] по условиям карты [card]; null значит, что льготы нет.
 *
 * Режим [GraceMode.MONTHS] сохраняет день покупки: 25.12 плюс три месяца это 25.03. Режим
 * [GraceMode.MONTH_FIRST] считает месяц покупки первым (решение владельца, `B-495`): покупка 05.12
 * при льготе три месяца закрывается 28 февраля. От выписки: ближайшая выписка плюс дни.
 * От покупки: дата покупки плюс дни. Одна функция на график карты и на симулятор: второго правила
 * срока быть не должно.
 */
fun purchaseDeadline(card: CardTerms, purchase: Date): Date? {
    val grace = card.graceOn(purchase)
    val mode = card.modeOn(purchase)
    return when {
        grace <= 0 -> null
        // От даты покупки день сохраняется: три месяца от 25 декабря это 25 марта.
        mode == GraceMode.MONTHS -> purchase.plusMonths(grace)
        // Месяц покупки первый: льгота кончается последним днём N-го месяца (`B-495`).
        mode == GraceMode.MONTH_FIRST -> {
            var ym = purchase.ym
            repeat(grace - 1) { ym = ym.next() }
            ym.last
        }
        mode == GraceMode.STATEMENT -> {
            val stmtDay = card.statementDayOn(purchase)
            val onStatement = purchase.ym.day(stmtDay)
            val statement = if (onStatement >= purchase) onStatement else purchase.ym.next().day(stmtDay)
            statement.plusDays(grace.toLong())
        }
        else -> purchase.plusDays(grace.toLong())
    }
}

/** Группа покупок с одним сроком льготы: сколько тела осталось погасить к этому сроку. */
private class BuySlot(var deadline: Date?, var left: Long)

/** Снятие внутри графика: день записи, рост долга, доля под ставку снятия и день начала её счёта. */
private class CashMove(val date: Date, val rise: Long, val bearing: Long, val start: Date)


/** Предел графика: 2400 платежей это 200 лет. Дальше расчёт не нужен, а вечный цикл недопустим. */
private const val MAX_ROWS = 2400

/** Длина года в днях: 365 или 366. */
private fun yearLength(year: Int): Int = if (Date.isLeap(year)) 366 else 365

/**
 * Разбить отрезок [from, to) на куски с одной длиной года: соседние годы одной длины идут одним куском,
 * чтобы округление было одно (2026 и 2027 дают 365, 2028 даёт 366, решение владельца 12.12, `B-487`).
 */
private inline fun byYearLength(from: Date, to: Date, block: (length: Int, days: Int) -> Unit) {
    var d = from
    while (d < to) {
        val length = yearLength(d.y)
        var next = minOf(to, Date(d.y + 1, 1, 1))
        while (next < to && yearLength(next.y) == length) {
            next = minOf(to, Date(next.y + 1, 1, 1))
        }
        block(length, days(d, next))
        d = next
    }
}

/**
 * Первый день, когда льгота уже не действует: льгота занимает `[from, конец)`.
 * Режимы: месяцы от [from]; от дня выписки первого месяца плюс дни; от [from] плюс дни.
 */
private fun graceCut(card: CardTerms, from: Date): Date? {
    val grace = card.graceOn(from)
    if (grace <= 0) return null
    return when (card.modeOn(from)) {
        GraceMode.MONTHS -> from.plusMonths(grace)
        // Месяц покупки первый: льгота кончается последним днём N-го месяца (`B-495`).
        GraceMode.MONTH_FIRST -> {
            var ym = from.ym
            repeat(grace - 1) { ym = ym.next() }
            ym.last
        }
        GraceMode.STATEMENT -> {
            val stmtDay = card.statementDayOn(from)
            val statement = if (stmtDay >= from.d) from.ym.day(stmtDay) else from.ym.next().day(stmtDay)
            statement.plusDays(grace.toLong())
        }
        GraceMode.PURCHASE -> from.plusDays(grace.toLong())
    }
}

/**
 * Конец льготы карты, отсчитанной от дня [from]: с этого дня обычный долг приносит проценты,
 * до него процентов нет (`B-446`). null значит, что льготы нет.
 */
internal fun cardGraceEnd(card: CardTerms, from: Date): Date? = graceCut(card, from)

/**
 * С какого дня снятие [date] приносит проценты по ставке снятия: с самого дня снятия, а с признаком льготы
 * снятия с конца льготного периода карты. Льгота отсчитывается от [graceFrom], как у всего графика.
 */
internal fun cashAccrualFrom(card: CardTerms, graceFrom: Date, date: Date): Date =
    if (!card.cashGrace) date else maxOf(date, graceCut(card, graceFrom) ?: date)

/** Ближайший день платежа строго после [after]: платёж в самый день остатка смысла не имеет, дней процентов в нём нет. */
private fun paymentDay(minDay: Int, after: Date): Date {
    val same = after.ym.day(minDay)
    return if (same > after) same else after.ym.next().day(minDay)
}

/**
 * Следующий день платежа с учётом истории дня платежа (волна 329): если с какой-то даты день
 * меняется, платёж этого месяца встаёт на новый день. Двадцать пятое при смене на двадцатое
 * с 01.02 даёт 25.12, 25.01 и 20.02.
 */
private fun nextPayDay(card: CardTerms, after: Date): Date {
    var candidate = paymentDay(card.minDayOn(after), after)
    var guard = 0
    while (guard++ < 6) {
        val revised = paymentDay(card.minDayOn(candidate), after)
        if (revised == candidate) break
        candidate = revised
    }
    return candidate
}

/** Дни между датами; отрицательных не бывает: разовое погашение раньше начала начисления считается на начале. */
private fun days(from: Date, to: Date): Int = maxOf(0, (to.epochDay - from.epochDay).toInt())

/** Проценты за отрезок [from, to) на остаток [bal]: остаток × ставка / 10000 × дни / дни года, округление по длине года. */
private fun interestOf(bal: Kop, rateBp: Bp, from: Date, to: Date): Long {
    if (bal.v <= 0L || rateBp.v <= 0 || to <= from) return 0L
    var sum = 0L
    byYearLength(from, to) { length, d -> sum += divRound(bal.v * rateBp.v * d.toLong(), 10_000L * length) }
    return sum
}

/**
 * Проценты по снятию из копилки «тело × ставка × дни»: числитель накоплен по длине года, каждый кусок
 * делится на свои дни, округление одно на кусок.
 */
internal fun cashInterestOf(parts: Map<Int, Long>): Kop =
    Kop(parts.entries.sumOf { (length, numerator) -> divRound(numerator, 10_000L * length) })

/**
 * Строки банка с `min = true` по дню платежа: сумма строки применяется к последнему дню
 * [CardTerms.minDay] не позже её срока. Несколько строк на один день складываются.
 */
private fun minLines(card: CardTerms): Map<Date, Long> = card.lines
    .filter { it.min && it.amount.v > 0L }
    .groupBy { onOrBefore(it.until, card.minDayOn(it.until)) }
    .mapValues { (_, ls) -> ls.sumOf { it.amount.v } }

/** Последний день [minDay] не позже [d]: тот платёж, которым закрывается срок строки банка. */
private fun onOrBefore(d: Date, minDay: Int): Date = if (d.d >= minDay) d.ym.day(minDay) else d.ym.prev().day(minDay)
