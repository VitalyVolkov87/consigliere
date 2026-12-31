package com.wolfpaw.consigliere.core.finance

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.pct
import com.wolfpaw.consigliere.core.roundMulDiv
import com.wolfpaw.consigliere.core.model.Account
import com.wolfpaw.consigliere.core.model.AccountId
import com.wolfpaw.consigliere.core.model.accountsInDisplayOrder
import com.wolfpaw.consigliere.core.model.CardTerms
import com.wolfpaw.consigliere.core.model.GraceMode
import com.wolfpaw.consigliere.core.model.OpKind
import com.wolfpaw.consigliere.core.model.OneOffKind
import com.wolfpaw.consigliere.core.model.Profile
import com.wolfpaw.consigliere.core.model.observationOrder

/**
 * Итог чистого генератора кредитных карт: gap'ы, платежи календаря и книги, сводки и график.
 */
internal data class FinanceProfileCards(
    val gaps: List<FinanceGap> = emptyList(),
    val entries: List<FinanceCalendarEntry> = emptyList(),
    val operations: List<FinanceOperation> = emptyList(),
    val bankEvents: List<FinanceOperation> = emptyList(),
    val cards: List<FinanceCardSummary> = emptyList(),
    val schedule: List<FinanceCardScheduleRow> = emptyList(),
    val graceDue: List<FinanceCardGraceDue> = emptyList(),
    /** Все ближайшие сроки льготы карт с остатком тела, без окна 14 дней. */
    val graceDeadlines: List<FinanceCardGraceDue> = emptyList(),
    /** Платежи по картам из календаря: дата, карта, сумма и признак полного погашения. */
    val payments: List<FinanceCardPayment> = emptyList(),
    val cashback: List<FinanceCardCashback> = emptyList(),
    /** Занятая часть свободного бюджета: покупки картой, оплаченные своими деньгами (переплатой). */
    val spent: Map<YearMonth, Kop> = emptyMap(),
    /** Полная стоимость покупок, включая заёмную часть. Погашение не повторяет расход. */
    val spentByDate: Map<Date, Kop> = emptyMap(),
    val financedByDate: Map<Date, Kop> = emptyMap(),
    val reserved: List<FinancePlannedSpend> = emptyList(),
    val routed: Map<YearMonth, Kop> = emptyMap(),
    val cashReserves: List<FinanceMove> = emptyList(),
    /** Долг карты перед плановым платежом цели по месяцам: нужда ступени `card:<id>` в дороге. */
    val goalNeed: Map<YearMonth, Map<String, Kop>> = emptyMap(),
)

private enum class FinanceCardEventKind { PURCHASE, PAYMENT, CASH, CASHBACK }

/**
 * Источник списания минимального платежа карты по решению владельца 25.12.2026 (B-761):
 * сначала зарплатная карта основной работы (`profile.jobs.firstOrNull()?.account`, как уже принято
 * для накоплений по умолчанию), затем свободные счета в порядке приоритета (`displayOrder`).
 * Накопления, кредитные карты и счета в чужой валюте источником не выбираются.
 */
internal fun financeCardMinimumSource(profile: Profile, cardId: AccountId): AccountId? {
    fun eligible(a: Account): Boolean =
        a.id != cardId && a.kind != Account.Kind.CREDIT_CARD && !a.savings && a.currency == "RUB"
    val salaryId = profile.jobs.firstOrNull()?.account
    val salary = salaryId?.let { id -> profile.accounts.firstOrNull { it.id == id } }
    if (salary != null && eligible(salary)) return salary.id
    return profile.accountsInDisplayOrder().firstOrNull(::eligible)?.id
}

// День платежа может быть раньше числа выписки, тогда берём выписку прошлого месяца.
private fun statementFor(card: CardTerms, due: Date): Date {
    val day = card.statementDayOn(due)
    val d = due.ym.day(day)
    return if (d < due) d else due.ym.prev().day(day)
}

/** Операция карты до проведения через FinanceCredit: дата, вид, сумма и стабильный ключ. */
private data class FinanceCardEvent(
    val date: Date,
    val kind: FinanceCardEventKind,
    val amount: Kop,
    val source: String?,
    val ref: String,
    val title: String,
    val sequence: Int,
    /** Полное погашение: сумма не задана, платится весь долг на дату события. */
    val full: Boolean = false,
    /** Счёт получателя наличных со снятия или перевода с карты; null значит наличные никуда не пришли. */
    val receiver: String? = null,
    /** Сколько наличных пришло на счёт получателя; долг вырос на сумму и комиссию. */
    val credited: Kop = Kop(0),
    /** Платёж цели погашения долга карты из общей суммы на цели. */
    val goal: Boolean = false,
)

/**
 * Чистый генератор кредитных карт из [Profile]: Profile -> [FinanceCreditTerms] ->
 * [FinanceCreditState] -> график и сводка [FinanceCardSummary].
 *
 * Поддержан узкий срез: рублёвая кредитная карта без накоплений, без ставки на свои деньги,
 * ставки на свои деньги; условия известны -- лимит, ставка, процент и фиксированная часть
 * минимума, дни выписки и минимума. История условий карты поддерживается для ставки, процента
 * и фиксированной части минимума, дня выписки и дня минимума: на каждую дату смены
 * строится своя версия [FinanceCreditTerms], проценты и формула минимума берут условия даты.
 * История счёта поддерживается для лимита и кэшбэка: смена лимита с даты входит версией условий,
 * доступный лимит на дату считается по лимиту этой даты; смена кэшбэка в истории счёта или условий
 * карты действует на месяц покупок по дате последнего дня месяца. Смена ставки на свои деньги,
 * накоплений и валюты в истории счёта даёт blocking gap.
 * Кэшбэк карты ([Account.cashback] и его история) поддержан: за календарный месяц записанных
 * покупок этой карты считается процент по категориям (повышенный категории или базовый), лимит
 * месяца режет итог; выплата приходит в день кэшбэка следующего месяца и гасит долг карты,
 * а излишек становится её своими деньгами.
 * Смена льготы и режима в истории карты действует на покупки своих дат. Ставка снятия в истории
 * действует с даты; комиссия снятия берётся
 * из записи операции [com.wolfpaw.consigliere.core.model.Op.fee], поэтому её история на расчёт не влияет.
 * Льгота (`grace > 0`) поддержана: срок возврата покупки и известного долга на начало считается
 * по правилам [CardTerms] от даты покупки (или начала расчёта для начального долга). Пока срок
 * не наступил, процентов нет; после срока проценты идут с этой даты по явному правилу
 * [FinanceCreditGraceLoss.FROM_DUE_DATE]. Автоматические плановые платежи в минимальный день
 * и оплата тела к сроку льготы в этом срезе не проводятся: их задаёт профиль операциями.
 * Снятие наличных ([OpKind.CARD_CASH]) и перевод с карты считаются получением наличных:
 * долг растёт на сумму и комиссию записи [com.wolfpaw.consigliere.core.model.Op.fee], проценты
 * идут по ставке снятия [CardTerms.cashRateBp] (ноль значит обычную ставку), сумма приходит
 * на счёт получателя, если он выбран. Льгота на снятие (`cashGrace`) откладывает проценты
 * до конца льготы карты, отсчитанной от начала расчёта.
 * Строк банка, выписок и неустойки в срезе нет: они дают blocking gap
 * [FinanceGapCode.CREDIT_CARD_OUT_OF_SLICE]. Карта без условий (`card == null`) остаётся
 * прежним gap [FinanceGapCode.ACCOUNT_OUT_OF_SLICE], чтобы не менять старые числа.
 *
 * Известный долг [Account.debt] на первое число месяца [Profile.startDate] -- одна группа:
 * без льготы [FinanceCreditDebtKind.OTHER], а с льготой покупка со сроком от начала расчёта.
 * Свои деньги карты на начало: [Profile.startMoney] у единственного счёта (он обязан совпадать
 * с [Account.balance]) или [Account.balance] при нескольких счетах. Дальше проценты и остаток
 * считает только FinanceCredit: база дня 365, ставка из условий даты.
 *
 * Ручные операции (только USER): SPEND по карте -- покупка (в льготу, если она есть), TRANSFER на карту
 * с другого счёта -- взнос; порядок операций одного дня как в профиле. Взнос сначала гасит
 * долг, излишек становится своей переплатой, покупка тратит переплату, остаток пишет в долг.
 * Возврат, доход, комиссия по карте -- gap. Разовая операция [OneOffKind.CARD_PAY]
 * с суммой -- плановый взнос со счёта-источника, а полное погашение (`full`) платит весь долг
 * даты вместе с процентами; при нулевом долге полное погашение не двигает деньги.
 *
 * Проценты начисляются только в границах календарных месяцев и на дату снимка: [FinanceCredit.accrue]
 * зовётся на первое число каждого месяца, на даты операций и на [asOf].plusDays(1); так
 * проценты каждого месяца считаются его отрезками, без скрытого пересчёта прошлого.
 * Состояние снимка -- на конец дня [asOf], его граница [FinanceCreditState.asOf] равна
 * [asOf].plusDays(1). Наблюдение карты это срез на начало своего дня D (ТЗ 2.0, 4.2): оно
 * задаёт свои деньги и долг с начала дня D, до операций этого дня. Свои деньги берутся из
 * наблюдения, а расхождение долга проводится [FinanceCredit.reconcile] группой правки;
 * прошлые месяцы не переписываются, состав долга по выписке не выдумывается.
 *
 * В книгу идут свои деньги: покупка картой уменьшает переплату только в той части, что
 * оплачена своими деньгами (она же занимает бюджет месяца), взнос уменьшает счёт-источник,
 * а переплата возвращается на карту; в календарь попадает чистый уход своих денег по взносу.
 * Долг и проценты меняют только [FinanceCardSummary] и график. Минимум по выписке не
 * считается (нужен её долг) и остаётся [FinanceCreditUnknown.STATEMENT_UNKNOWN], а не нулём.
 */
internal fun profileCreditCards(
    profile: Profile,
    planStart: YearMonth,
    walkStart: YearMonth,
    asOf: Date,
    calcLast: YearMonth,
    /** Идентификаторы карт, у которых есть активная цель погашения долга. */
    cardGoalIds: Set<String> = emptySet(),
    /** Платежи целей погашения карты по месяцам: месяц, идентификатор карты и сумма. */
    cardAssigned: Map<YearMonth, Map<String, Kop>> = emptyMap(),
    scheduled: List<FinanceSeriesEntry> = emptyList(),
): FinanceProfileCards {
    val cardAccounts = profile.accounts.filter { it.kind == Account.Kind.CREDIT_CARD }
    if (cardAccounts.isEmpty()) return FinanceProfileCards()
    val gaps = ArrayList<FinanceGap>()

    fun gap(code: FinanceGapCode, detail: String) {
        gaps += FinanceGap(code = code, blocking = true, detail = detail)
    }

    val singleAccount = profile.accounts.size == 1
    val valid = LinkedHashMap<String, Account>()
    for (a in cardAccounts) {
        val key = a.id.v
        var ok = true

        fun bad(detail: String) {
            gap(FinanceGapCode.CREDIT_CARD_OUT_OF_SLICE, "карта $key: $detail")
            ok = false
        }

        val card = a.card
        if (card == null) {
            gap(FinanceGapCode.ACCOUNT_OUT_OF_SLICE, "Карта «${a.name}» без условий карты. Откройте Данные, затем Счета и укажите условия банка.")
            continue
        }
        if (a.currency != "RUB") bad("валюта ${a.currency} вне среза")
        if (a.savings) bad("накопления вне среза")
        if (a.rateBp.v != 0) bad("ставка на свои деньги ${a.rateBp.v} вне среза")
        for (change in a.changes) {
            if (change.rateBp != null || change.savings != null || change.currency != null) {
                bad("история изменений счёта: смена не лимита и кэшбэка с ${change.from} вне среза")
            }
            if (change.limit != null && change.limit.v < 0L) bad("история изменений счёта: отрицательный лимит с ${change.from}")
        }
        for (change in card.changes) {
            if (change.grace != null && change.grace < 0) bad("отрицательная льгота с ${change.from}")
            if (change.cashRateBp != null && change.cashRateBp.v < 0) bad("отрицательная ставка снятия с ${change.from}")
        }
        if (card.statements.any { it.remaining.v < 0L || it.checked > it.due } ||
            card.statements.distinctBy { it.due.ym }.size != card.statements.size) bad("проверьте сроки и суммы выписок")
        val at = card.linesAt ?: profile.startDate
        if (card.lines.any { it.amount.v < 0 || it.until < at } ||
            card.lines.filter { it.min }.groupBy { it.until.ym }.any { (_, lines) ->
                lines.distinctBy { it.until }.size > 1
            }) bad("строки банка: проверьте остаток, дату и срок обязательного платежа")
        if (card.cashRateBp.v < 0 || card.cashCommissionBp.v < 0 || card.cashCommissionMin.v < 0L) {
            bad("отрицательные условия снятия")
        }
        if (card.missFine.v != 0L || card.missFineBp.v != 0 || card.penaltyBp.v != 0 || card.onMiss != "all") {
            bad("просрочка и неустойка вне среза")
        }
        if (card.rateBp.v < 0 || card.minPctBp.v < 0 || card.minFixed.v < 0L) bad("отрицательные условия карты")
        if (singleAccount && profile.startMoney != a.balance) {
            bad("startMoney ${profile.startMoney.v} не равен своим деньгам карты ${a.balance.v}")
        }
        if (ok) valid[key] = a
    }
    if (gaps.isNotEmpty()) return FinanceProfileCards(gaps = gaps.toList())

    val cardIds = cardAccounts.mapTo(HashSet()) { it.id.v }
    val ordinaryIds = profile.accounts.filter { it.kind != Account.Kind.CREDIT_CARD }.mapTo(HashSet()) { it.id.v }
    val events = HashMap<String, MutableList<FinanceCardEvent>>()
    var sequence = 0
    for (pay in scheduled) {
        val target = pay.to?.v
        val card = target?.let { valid[it] }
        if (target == null || card == null) {
            gap(FinanceGapCode.CREDIT_CARD_OUT_OF_SLICE, "Проверьте карту для платежа " + pay.ref)
            continue
        }
        events.getOrPut(target) { ArrayList() } += FinanceCardEvent(
            date = pay.date, kind = FinanceCardEventKind.PAYMENT, amount = pay.amount,
            source = pay.account.v, ref = pay.ref, sequence = sequence++,
            title = pay.title.ifBlank { "Погашение карты «" + card.name + "»" },
        )
    }
    for (op in profile.ops) {
        val accountKey = op.account.v
        val toKey = op.to?.v
        val accountIsCard = accountKey in cardIds
        val toIsCard = toKey != null && toKey in cardIds
        if (!accountIsCard && !toIsCard) continue
        val isPurchase = accountIsCard && op.kind == OpKind.SPEND && op.to == null &&
            op.amount.v < 0L && op.fee.v == 0L && accountKey in valid
        val isPayment = !accountIsCard && toIsCard && toKey != null && op.kind == OpKind.TRANSFER &&
            op.amount.v < 0L && op.fee.v == 0L && accountKey in ordinaryIds && toKey in valid
        val isCardCash = accountIsCard && op.kind == OpKind.CARD_CASH && op.amount.v > 0L &&
            op.fee.v >= 0L && accountKey in valid &&
            (toKey == null || (toKey !in cardIds && toKey in ordinaryIds))
        val isCashTransfer = accountIsCard && op.kind == OpKind.TRANSFER && op.to != null && toKey != null &&
            toKey !in cardIds && toKey in ordinaryIds && op.amount.v < 0L && op.fee.v >= 0L &&
            accountKey in valid
        if (isPurchase) {
            val amount = Kop(-op.amount.v)
            events.getOrPut(accountKey) { ArrayList() } += FinanceCardEvent(
                date = op.date,
                kind = FinanceCardEventKind.PURCHASE,
                amount = amount,
                source = null,
                ref = "cardbuy:${op.id.v}",
                title = op.note.ifBlank { "Покупка: ${valid.getValue(accountKey).name}" },
                sequence = sequence++,
            )
        } else if (isPayment && toKey != null) {
            val amount = Kop(-op.amount.v)
            events.getOrPut(toKey) { ArrayList() } += FinanceCardEvent(
                date = op.date,
                kind = FinanceCardEventKind.PAYMENT,
                amount = amount,
                source = accountKey,
                ref = "cardpay:${op.id.v}",
                title = "Платёж по карте: ${valid.getValue(toKey).name}",
                sequence = sequence++,
            )
        } else if ((isCardCash || isCashTransfer) && accountKey in valid) {
            val cash = if (isCardCash) op.amount else Kop(-op.amount.v)
            val receiver = toKey?.takeIf { it in ordinaryIds }
            events.getOrPut(accountKey) { ArrayList() } += FinanceCardEvent(
                date = op.date,
                kind = FinanceCardEventKind.CASH,
                amount = cash + op.fee,
                source = null,
                ref = "cardcash:${op.id.v}",
                title = op.note.ifBlank { "Снятие наличных: ${valid.getValue(accountKey).name}" },
                sequence = sequence++,
                receiver = receiver,
                credited = if (receiver != null) cash else Kop(0),
            )
        } else {
            gap(FinanceGapCode.CREDIT_CARD_OUT_OF_SLICE, "op ${op.id.v}: ${op.kind} с картой вне среза")
        }
    }
    for (o in profile.oneOffs) {
        val cardKey = o.card?.v
        val sourceKey = (o.account ?: o.card?.let { financeCardMinimumSource(profile, it) })?.v
        if (o.kind == OneOffKind.CARD_PAY) {
            val fits = cardKey != null && cardKey in valid && sourceKey != null && sourceKey !in cardIds &&
                o.to == null && o.loan == null && (if (o.full) o.amount.v >= 0L else o.amount.v > 0L)
            if (!fits) {
                gap(
                    FinanceGapCode.CREDIT_CARD_OUT_OF_SLICE,
                    "oneoff ${o.id.v}: погашение карты вне среза",
                )
            } else if (cardKey != null && sourceKey != null) {
                events.getOrPut(cardKey) { ArrayList() } += FinanceCardEvent(
                    date = o.date,
                    kind = FinanceCardEventKind.PAYMENT,
                    amount = if (o.full) Kop(0) else o.amount,
                    source = sourceKey,
                    ref = "financecardpay:${o.id.v}",
                    title = o.title.ifBlank { "Платёж по карте: ${valid.getValue(cardKey).name}" },
                    sequence = sequence++,
                    full = o.full,
                )
            }
        } else if (o.kind == OneOffKind.SPEND) {
            val touchesCard = (sourceKey != null && sourceKey in cardIds) ||
                (cardKey != null && cardKey in cardIds) || (o.to?.v?.let { it in cardIds } == true)
            if (touchesCard) {
                gap(FinanceGapCode.CREDIT_CARD_OUT_OF_SLICE, "oneoff ${o.id.v}: покупка с кредитной карты вне среза")
            }
        }
    }
    if (gaps.isNotEmpty()) return FinanceProfileCards(gaps = gaps.toList())

    // Цель погашения долга карты: платёж месяца со счёта-источника минимума в день досрочки.
    // Даты не раньше завтрашнего дня: прошлое сверкой уже зафиксировано.
    for ((ym, byCard) in cardAssigned) {
        for ((cardKey, amount) in byCard) {
            if (amount.v <= 0L) continue
            if (cardKey !in valid) {
                gap(FinanceGapCode.CREDIT_CARD_OUT_OF_SLICE, "цель card:$cardKey: карта вне среза")
                continue
            }
            val date = ym.day(profile.prepayDay)
            if (date <= asOf) continue
            val source = financeCardMinimumSource(profile, AccountId(cardKey))
            if (source == null) {
                gap(FinanceGapCode.CREDIT_CARD_OUT_OF_SLICE, "цель card:$cardKey: нет счёта для платежа")
                continue
            }
            events.getOrPut(cardKey) { ArrayList() } += FinanceCardEvent(
                date = date,
                kind = FinanceCardEventKind.PAYMENT,
                amount = amount,
                source = source.v,
                ref = "cardgoal:$cardKey:$ym",
                title = "Погашение долга: ${valid.getValue(cardKey).name}",
                sequence = sequence++,
                goal = true,
            )
        }
    }
    if (gaps.isNotEmpty()) return FinanceProfileCards(gaps = gaps.toList())

    val entries = ArrayList<FinanceCalendarEntry>()
    val operations = ArrayList<FinanceOperation>()
    val bankEvents = ArrayList<FinanceOperation>()
    val summaries = ArrayList<FinanceCardSummary>()
    val schedule = ArrayList<FinanceCardScheduleRow>()
    val payments = ArrayList<FinanceCardPayment>()
    val cashbackRows = ArrayList<FinanceCardCashback>()
    val spent = HashMap<YearMonth, Long>()
    val spentDate = HashMap<Date, Long>()
    val financedDate = HashMap<Date, Long>()
    val reserved = ArrayList<FinancePlannedSpend>()
    val routed = HashMap<YearMonth, Long>()
    val cashReserves = ArrayList<FinanceMove>()
    val goalNeed = LinkedHashMap<YearMonth, MutableMap<String, Kop>>()
    val savingsIds = profile.accounts.filter { it.savings }.mapTo(HashSet()) { it.id.v }

    for (a in cardAccounts) {
        if (a.id.v !in valid) continue
        val terms = a.card ?: continue
        val checked = terms.linesAt ?: profile.startDate
        val bills = terms.lines.filter { it.min && it.until >= profile.startDate }
            .groupBy { it.until }.map { (date, lines) ->
                com.wolfpaw.consigliere.core.model.CardStatement(checked, date, Kop(lines.sumOf { it.amount.v }))
            }.filterNot { bill -> terms.statements.any { it.due.ym == bill.due.ym } }
        val card = terms.copy(statements = terms.statements + bills)
        val deadlines = card.lines.filter { !it.min && it.until >= profile.startDate && it.amount.v > 0L }
            .sortedBy { it.until }
        val lineDate = maxOf(checked, profile.startDate, planStart.first)
        // Сохранённая разбивка банка задаёт точку перехода. До неё воспроизводим
        // прежнюю историю этой карты, чтобы не менять уже прошедшие платежи.
        val graceAnchor = lineDate.takeIf { deadlines.isNotEmpty() }
        val key = a.id.v
        val termsVersions = cardTermsVersions(a, card, planStart.first)
        val initialOwn = if (singleAccount) profile.startMoney else a.balance
        val graceActive = card.graceOn(planStart.first) > 0
        var state = FinanceCreditState(
            terms = termsVersions,
            asOf = planStart.first,
            groups = if (a.debt.v > 0L) {
                listOf(
                    FinanceCreditGroup(
                        id = 0L,
                        formedOn = planStart.first,
                        kind = if (graceActive) FinanceCreditDebtKind.PURCHASE else FinanceCreditDebtKind.OTHER,
                        principal = a.debt,
                        dueOn = if (graceActive) cardPurchaseDeadline(card, planStart.first) else null,
                        graceEligible = graceActive,
                    ),
                )
            } else {
                emptyList()
            },
            own = initialOwn,
            groupsKnown = true,
        )
        val cashbackEvents = ArrayList<FinanceCardEvent>()
        if (a.cashback != null || a.changes.any { it.cashback != null } || card.changes.any { it.cashback != null }) {
            val purchasesByMonth = profile.ops
                .filter {
                    it.account == a.id && it.kind == OpKind.SPEND && it.to == null &&
                        it.amount.v < 0L && it.fee.v == 0L && it.date >= profile.startDate
                }
                .groupBy { it.date.ym }
            for (bought in purchasesByMonth.keys.sortedWith(compareBy({ it.y }, { it.m }))) {
                val payoutMonth = bought.next()
                if (payoutMonth > calcLast) continue
                val cardCashback = a.cashbackOn(bought.last)?.takeIf { it.on } ?: continue
                val spentByCategory = HashMap<String, Long>()
                for (op in purchasesByMonth.getValue(bought)) {
                    val category = op.categoryId
                    spentByCategory[category] = (spentByCategory[category] ?: 0L) - op.amount.v
                }
                var accrued = 0L
                for ((category, sum) in spentByCategory) {
                    if (sum <= 0L) continue
                    val bp = cardCashback.bpOf(category).v
                    if (bp <= 0) continue
                    accrued += pct(Kop(sum), bp).v
                }
                val total = if (cardCashback.limit.v > 0L) minOf(accrued, cardCashback.limit.v) else accrued
                if (total <= 0L) continue
                val date = payoutMonth.day(cardCashback.day)
                val ref = "cashback:${key}:$payoutMonth"
                val title = "Кэшбэк: ${a.name}"
                cashbackEvents += FinanceCardEvent(
                    date = date,
                    kind = FinanceCardEventKind.CASHBACK,
                    amount = Kop(total),
                    source = null,
                    ref = ref,
                    title = title,
                    sequence = sequence++,
                )
                cashbackRows += FinanceCardCashback(
                    id = a.id,
                    name = a.name,
                    purchaseMonth = bought,
                    date = date,
                    amount = Kop(total),
                )
            }
        }
        // Взнос под покупки задаёт способ оплаты части бюджета. Траты до взноса в тот
        // же день идут первыми. Новые покупки уменьшают незанятый остаток назначения.
        val plans = profile.oneOffs.filter { it.card == a.id && it.cardBudget != null }.sortedBy { it.date }
        val payPlan = plans.associateBy { "financecardpay:" + it.id.v }
        val estimates = plans.associateBy { "cardplan:" + it.id.v }
        val remaining = plans.associate { it.id to (it.cardBudget?.limit ?: it.amount).v }.toMutableMap()
        val routedById = plans.associate { it.id to 0L }.toMutableMap()
        val scheduled = estimates.map { (ref, item) ->
            FinanceCardEvent(requireNotNull(item.cardBudget).through, FinanceCardEventKind.PURCHASE,
                item.amount, null, ref, "Покупки по плану · " + a.name, sequence++)
        }
        fun phase(e: FinanceCardEvent): Int = when {
            e.ref in estimates -> 3
            e.ref in payPlan -> 1
            (e.kind == FinanceCardEventKind.PURCHASE || e.kind == FinanceCardEventKind.CASH) &&
                plans.any { item ->
                    item.date == e.date && e.ref.substringAfter(':') !in requireNotNull(item.cardBudget).earlierPurchases
                } -> 2
            else -> 0
        }
        // Платёж и кэшбэк того же дня идут раньше покупок и снятий: итог дня не должен
        // зависеть от того, какую из двух записей человек ввёл первой.
        fun kindOrder(e: FinanceCardEvent): Int = when (e.kind) {
            FinanceCardEventKind.PAYMENT, FinanceCardEventKind.CASHBACK -> 0
            FinanceCardEventKind.PURCHASE, FinanceCardEventKind.CASH -> 1
        }
        val evs = (events[key].orEmpty() + cashbackEvents + scheduled)
            .sortedWith(compareBy({ it.date }, { phase(it) }, { kindOrder(it) }, { it.sequence }))
        var beforeEstimate: FinanceCreditState? = null
        // Один и тот же расход нельзя отнести к нескольким взносам.
        fun consume(day: Date, amount: Long, own: Long, ref: String? = null): Long {
            var left = amount
            var ownLeft = own
            for (item in plans) {
                val plan = requireNotNull(item.cardBudget)
                if (day < item.date || day > plan.through || left <= 0L) continue
                if (ref != null && ref.removePrefix("cardbuy:") in plan.earlierPurchases) continue
                val matched = minOf(left, remaining.getValue(item.id))
                val fromOwn = minOf(matched, ownLeft)
                routedById[item.id] = routedById.getValue(item.id) + matched - fromOwn
                remaining[item.id] = remaining.getValue(item.id) - matched
                left -= matched
                ownLeft -= fromOwn
            }
            return amount - left
        }
        val latestObservations = profile.observations
            .filter { it.account == a.id }
            .map { it.forLedger(card = true) }
            .sortedWith(observationOrder)
            .associateBy { it.date }
            .values
            .sortedBy { it.date }
        val boundarySet = HashSet<Date>()
        boundarySet += planStart.first
        if (deadlines.isNotEmpty()) boundarySet += lineDate
        // Дата просмотра не является движением. Если её добавить в расчёт графика,
        // ставка округлится дважды и одно открытие приложения изменит будущий платёж.
        val viewAt = asOf.plusDays(1L)
        for (ev in evs) boundarySet += ev.date
        val minimumDates = HashSet<Date>()
        var month = planStart
        while (month <= calcLast.next()) {
            boundarySet += month.first
            month = month.next()
        }
        val statements = card.statements.associateBy { it.due.ym }
        var minMonth = planStart
        while (minMonth <= calcLast) {
            val bank = statements[minMonth]
            val minDate = bank?.due ?: minMonth.day(card.minDayOn(minMonth.first))
            val covered = bank == null && card.statements.any { minDate in it.checked..it.due }
            if (!covered && minDate >= profile.startDate &&
                (bank != null || card.minPctOn(minDate).v > 0 || card.minFixedOn(minDate).v > 0L)
            ) {
                if (bank == null) boundarySet += statementFor(card, minDate)
                minimumDates += minDate
                boundarySet += minDate
            }
            minMonth = minMonth.next()
        }
        // Факты по строке cardmin: нулевой факт отменяет платёж этого месяца, movedTo переносит
        // его на выбранный день. Минимальный платёж больше не заперт: его можно снять или сдвинуть.
        val cardMinFacts = profile.facts.filter { it.ref.startsWith("cardmin:$key:") }
        for (f in cardMinFacts) {
            val target = f.movedTo
            if (target != null && target >= planStart.first) boundarySet += target
        }
        // Дни платежа цели погашения долга: нужда ступени это долг карты перед этим платежом.
        val goalDateByYm = LinkedHashMap<YearMonth, Date>()
        if (key in cardGoalIds) {
            var goalMonth = planStart
            while (goalMonth <= calcLast) {
                val goalDate = goalMonth.day(profile.prepayDay)
                if (goalDate > asOf) {
                    boundarySet += goalDate
                    goalDateByYm[goalMonth] = goalDate
                }
                goalMonth = goalMonth.next()
            }
        }
        data class CardMinDue(val planDate: Date, val amount: Kop?, val fact: Boolean)
        val dueAt = HashMap<Date, MutableList<CardMinDue>>()
        for (d in minimumDates) {
            val ref = "cardmin:$key:$d"
            val fact = cardMinFacts.firstOrNull { it.ref == ref && it.date == d }
            if (fact != null) {
                if (fact.amount.v == 0L) continue
                val target = fact.movedTo ?: d
                if (target < planStart.first) continue
                dueAt.getOrPut(target) { ArrayList() } += CardMinDue(d, Kop(kotlin.math.abs(fact.amount.v)), true)
            } else {
                dueAt.getOrPut(d) { ArrayList() } += CardMinDue(d, null, false)
            }
        }
        val closeIds = profile.observations.filter { it.afterPayments }.mapTo(mutableSetOf()) { it.id }
        val unchanged = mutableSetOf<Date>()
        val regularDates = boundarySet.toSet()
        for (o in latestObservations) boundarySet += o.date
        val boundaries = boundarySet.filter { it >= planStart.first }.sorted()
        val eventsAt = evs.groupBy { it.date }
        val observationsAtStart = latestObservations.associateBy { it.date }
        val stateAt = HashMap<Date, FinanceCreditState>()
        val monthInterest = HashMap<YearMonth, Long>()
        val monthPurchases = HashMap<YearMonth, Long>()
        val monthPayments = HashMap<YearMonth, Long>()
        val paymentAmount = HashMap<String, Long>()
        val ownDelta = HashMap<String, Long>()
        // Резервируем только зачисленную на платёжный счёт часть долга, без комиссии.
        // Остаток каждой выдачи уменьшается в том же порядке, что и долг в FinanceCredit.
        val outstanding = HashMap<Long, Long>()
        fun trackCash(date: Date, ref: String, received: Long = 0L) {
            if (outstanding.isEmpty() && received <= 0L) return
            val previous = outstanding.values.sum()
            val cash = state.groups.filter { it.kind == FinanceCreditDebtKind.CASH_WITHDRAWAL }
            if (received > 0L) cash.lastOrNull()?.let { outstanding[it.id] = received }
            for (id in outstanding.keys.toList()) {
                val left = cash.firstOrNull { it.id == id }?.principal?.v ?: 0L
                if (left == 0L) outstanding.remove(id)
                else outstanding[id] = minOf(left, outstanding.getValue(id))
            }
            val change = outstanding.values.sum() - previous
            if (change != 0L) cashReserves += FinanceMove(date, Kop(change), ref)
        }
        var nextMinimum: CardMinimumPlan? = null
        var lastMinimum: Date? = null
        var failed = false

        for (boundary in boundaries) {
            if (boundary < state.asOf) continue
            if (viewAt < boundary && viewAt >= state.asOf && viewAt !in stateAt) {
                val view = FinanceCredit.accrue(state, viewAt)
                if (view.unknown == null) stateAt[viewAt] = view.state
            }
            // Подтверждение уже показанных цифр не разбивает начисление процентов
            // на два отрезка и не подменяет сумму выписки новым телом долга.
            val closing = observationsAtStart[boundary]
            if (closing != null && closing.id in closeIds) {
                val preview = FinanceCredit.accrue(state, boundary)
                if (preview.unknown == null && closing.balance == preview.state.own &&
                    closing.debt == FinanceCredit.totalDebt(preview.state)) {
                    unchanged += boundary
                    if (boundary !in regularDates) {
                        stateAt[boundary] = preview.state
                        continue
                    }
                }
            }
            if (boundary > state.asOf) {
                val before = state
                val accrued = FinanceCredit.accrue(state, boundary)
                if (accrued.unknown != null) {
                    gap(
                        FinanceGapCode.CREDIT_CARD_OUT_OF_SLICE,
                        "карта $key: проценты до $boundary не рассчитаны: ${accrued.unknown}",
                    )
                    failed = true
                    break
                }
                state = accrued.state
                val added = FinanceCredit.totalDebt(state).v - FinanceCredit.totalDebt(before).v
                if (added > 0L) {
                    val ym = before.asOf.ym
                    monthInterest[ym] = (monthInterest[ym] ?: 0L) + added
                }
            }
            if (failed) break
            val observed = observationsAtStart[boundary]?.takeUnless { boundary in unchanged }
            if (observed != null) {
                if (observed.balance.v < 0L) {
                    gap(
                        FinanceGapCode.CREDIT_CARD_OUT_OF_SLICE,
                        "карта $key: наблюдение ${observed.id.v} на ${observed.date}: свои деньги отрицательные",
                    )
                    failed = true
                    break
                }
                // В сверке уже учтены записанные покупки и проценты. Прирост долга
                // сверх расчёта замещает оценку внутри назначения, не добавляется к ней.
                val diff = observed.debt.v - FinanceCredit.totalDebt(state).v
                val previous = boundary.plusDays(-1L)
                if (diff > 0L && plans.isNotEmpty()) {
                    val inferred = consume(previous, diff, 0L)
                    if (inferred > 0L) {
                        monthPurchases[previous.ym] = (monthPurchases[previous.ym] ?: 0L) + inferred
                        spentDate[previous] = (spentDate[previous] ?: 0L) + inferred
                    }
                }
                if (state.own != observed.balance) {
                    state = state.copy(own = observed.balance)
                }
                if (FinanceCredit.totalDebt(state) != observed.debt) {
                    val reconciled = FinanceCredit.reconcile(state, boundary, observed.debt)
                    if (!reconciled.accepted) {
                        gap(
                            FinanceGapCode.CREDIT_CARD_OUT_OF_SLICE,
                            "карта $key: сверка долга на ${observed.date} не проведена: " +
                                "${reconciled.unknown ?: reconciled.declined}",
                        )
                        failed = true
                        break
                    }
                    state = reconciled.state
                    // Только новый необъяснённый прирост. Повторная сверка не двигает
                    // срок прежних покупок и не меняет снятия, комиссии и проценты.
                    val deadline = cardPurchaseDeadline(card, boundary)
                    if (diff > 0L && deadline != null && (graceAnchor == null || boundary >= graceAnchor)) {
                        val added = state.groups.last()
                        if (added.kind == FinanceCreditDebtKind.ADJUSTMENT) {
                            state = state.copy(groups = state.groups.dropLast(1) + added.copy(
                                kind = FinanceCreditDebtKind.PURCHASE, dueOn = deadline,
                                graceEligible = true, estimatedGrace = true,
                            ))
                        }
                    }
                }
                // Срез долга задаёт новую точку отсчёта: начисленные до него проценты
                // входят в названный долг и больше не считаются отдельным процентом периода.
                if (state.groups.any { it.kind == FinanceCreditDebtKind.INTEREST }) {
                    state = state.copy(
                        groups = state.groups.map { group ->
                            if (group.kind == FinanceCreditDebtKind.INTEREST) {
                                group.copy(kind = FinanceCreditDebtKind.ADJUSTMENT)
                            } else {
                                group
                            }
                        },
                    )
                }
            }
            // Банк уточняет срок уже учтённого долга. Не создаём долг по строкам повторно.
            if (boundary == lineDate && deadlines.isNotEmpty()) {
                val eligible = state.groups.filter { it.kind == FinanceCreditDebtKind.PURCHASE ||
                    it.kind == FinanceCreditDebtKind.OTHER || it.kind == FinanceCreditDebtKind.ADJUSTMENT }
                val rebuilt = state.groups.filterNot { it in eligible }.toMutableList()
                var next = (state.groups.maxOfOrNull { it.id } ?: 0L) + 1
                var index = 0
                var rest = deadlines.first().amount.v
                for (group in eligible.sortedBy { it.formedOn }) {
                    var left = group.principal.v
                    while (left > 0 && index < deadlines.size) {
                        val take = minOf(left, rest)
                        rebuilt += group.copy(id = next++, principal = Kop(take),
                            kind = FinanceCreditDebtKind.PURCHASE, graceEligible = true,
                            estimatedGrace = false, dueOn = deadlines[index].until)
                        left -= take
                        rest -= take
                        if (rest == 0L) rest = deadlines.getOrNull(++index)?.amount?.v ?: 0L
                    }
                    if (left > 0L) {
                        // В старой выписке известна лишь ближайшая льготная сумма.
                        // Для остатка без дат покупок оцениваем срок на дату выписки.
                        // Даты реальных покупок не переписываем.
                        val fallback = cardPurchaseDeadline(card, checked)
                        val unknown = group.estimatedGrace || group.kind == FinanceCreditDebtKind.ADJUSTMENT
                        rebuilt += if (unknown && fallback != null) group.copy(
                            principal = Kop(left), kind = FinanceCreditDebtKind.PURCHASE,
                            graceEligible = true, estimatedGrace = true, dueOn = maxOf(fallback, deadlines.last().until)
                        ) else group.copy(principal = Kop(left))
                    }
                }
                state = state.copy(groups = rebuilt)
            }
            // Граница это конец предыдущего дня / начало этого дня: состояние на границу
            // запоминается до операций этого дня. Операции дня применяются сразу после
            // и видны уже на следующей границе, то есть в конце своего дня.
            trackCash(boundary, "cardbalance:$key:$boundary")
            stateAt[boundary] = state
            for (due in dueAt[boundary].orEmpty()) {
                val bank = statements[due.planDate.ym]
                val from = bank?.checked ?: maxOf(planStart.first, statementFor(card, due.planDate))
                // И тело, и проценты фиксируются на начало выписки. Пополнения
                // после неё уменьшают остаток, новые начисления попадут в следующую.
                val historical = graceAnchor != null && boundary < graceAnchor
                val baseDay = if (historical && bank == null && evs.none {
                        it.kind == FinanceCardEventKind.PAYMENT && it.date in from..boundary
                    }) latestObservations.lastOrNull { it.date !in unchanged && it.date in from..boundary }?.date ?: from
                    else from
                val opening = stateAt[baseDay] ?: state
                val principal = opening.groups.filter { it.kind != FinanceCreditDebtKind.INTEREST }.sumOf { it.principal.v }
                val interest = (if (historical) state else opening).groups.filter { it.kind == FinanceCreditDebtKind.INTEREST }.sumOf { it.principal.v }
                val debt = FinanceCredit.totalDebt(state).v
                val termsDay = if (historical) boundary else baseDay
                val estimate = if (principal == 0L) interest else
                    minOf(principal, maxOf(card.minFixedOn(termsDay).v,
                        roundMulDiv(principal, card.minPctOn(termsDay).v.toLong(), 10_000L))) + interest
                val requested = due.amount ?: bank?.remaining ?: Kop(estimate)
                var credited = 0L
                var planned = 0L
                // Перевод до выписки не оплачивает следующую. В день срока резервируем
                // только разницу, сами переводы ниже проводятся единожды.
                if (!due.fact) for (pay in evs) {
                    if (pay.goal || pay.kind != FinanceCardEventKind.PAYMENT || pay.date !in from..boundary ||
                        (lastMinimum?.let { pay.date <= it } == true) ||
                        (bank != null && pay.date == from && pay.ref in bank.included)) continue
                    val value = if (pay.date == boundary) {
                        if (pay.full) debt else pay.amount.v
                    } else paymentAmount[pay.ref] ?: 0L
                    if (pay.date <= asOf) credited += value else planned += value
                }
                lastMinimum = boundary
                val rest = (requested.v - credited - planned).coerceAtLeast(0L)
                // Цель идёт сверх минимума. После досрочного взноса не списываем больше остатка долга.
                val goalPaidSinceStatement = bank != null && evs.any { it.goal && it.date >= from && it.date < boundary }
                val minimum = due.amount ?: Kop(if (bank == null || goalPaidSinceStatement) minOf(rest, debt) else rest)
                if (boundary >= asOf && nextMinimum == null && (bank != null || requested.v > 0L)) {
                    nextMinimum = CardMinimumPlan(boundary, baseDay, bank != null && !due.fact, requested,
                        Kop(credited), Kop(planned), minimum,
                        if (bank == null && !due.fact) Kop(principal) else null, Kop(interest))
                }
                if (minimum.v > 0L) {
                    val result = FinanceCredit.apply(
                        state,
                        FinanceCreditOperation(
                            date = boundary,
                            type = FinanceCreditOpType.PAYMENT,
                            amount = minimum,
                        ),
                    )
                    if (!result.accepted) {
                        gap(
                            FinanceGapCode.CREDIT_CARD_OUT_OF_SLICE,
                            "карта $key: минимальный платёж $boundary не проведён: ${result.unknown ?: result.declined}",
                        )
                        failed = true
                        break
                    }
                    val excess = result.state.own.v - state.own.v
                    state = result.state
                    val ref = "cardmin:$key:${due.planDate}"
                    trackCash(boundary, ref)
                    val title = "Минимальный платёж: ${a.name}"
                    monthPayments[boundary.ym] = (monthPayments[boundary.ym] ?: 0L) + minimum.v
                    val source = financeCardMinimumSource(profile, a.id)
                    payments += FinanceCardPayment(
                        cardId = a.id,
                        date = boundary,
                        amount = minimum,
                        full = false,
                        ref = ref,
                        source = source,
                        automatic = true,
                        needsConsent = !due.fact && bank == null,
                    )
                    if (source != null) {
                        operations += FinanceOperation(
                            id = ref,
                            kind = FinanceOperationKind.PAYMENT,
                            date = due.planDate,
                            postings = buildList {
                                add(FinancePosting(source.v, own = Kop(-minimum.v)))
                                if (excess > 0L) add(FinancePosting(key, own = Kop(excess)))
                            },
                            purpose = title,
                        )
                    }
                    if (due.planDate.ym >= walkStart) {
                        entries += FinanceCalendarEntry(
                            date = due.planDate,
                            amount = Kop(-minimum.v),
                            ref = ref,
                            ym = due.planDate.ym,
                            title = title,
                        )
                    }
                }
            }
            if (failed) break
            val goalYm = goalDateByYm.entries.firstOrNull { it.value == boundary }?.key
            if (goalYm != null && eventsAt[boundary].orEmpty().none { it.goal }) {
                goalNeed.getOrPut(goalYm) { LinkedHashMap() }[key] = FinanceCredit.totalDebt(state)
            }
            for (original in eventsAt[boundary].orEmpty()) {
                val estimate = estimates[original.ref]
                val ev = if (estimate == null) original else {
                    val amount = minOf(remaining.getValue(estimate.id), cardAvailableOn(state, boundary)?.v ?: 0L)
                    if (amount <= 0L) continue
                    if (boundary == asOf && beforeEstimate == null) beforeEstimate = state
                    original.copy(amount = Kop(amount))
                }
                val before = state
                val usedAmount: Kop
                val operation = when (ev.kind) {
                    FinanceCardEventKind.PURCHASE -> {
                        val purchaseGrace = card.graceOn(ev.date) > 0
                        usedAmount = ev.amount
                        FinanceCreditOperation(
                            date = ev.date,
                            type = FinanceCreditOpType.PURCHASE,
                            amount = ev.amount,
                            dueOn = if (purchaseGrace) cardPurchaseDeadline(card, ev.date) else null,
                            grace = purchaseGrace,
                        )
                    }
                    FinanceCardEventKind.PAYMENT -> {
                        usedAmount = if (ev.full) FinanceCredit.totalDebt(state) else ev.amount
                        if (usedAmount.v <= 0L) continue
                        FinanceCreditOperation(
                            date = ev.date,
                            type = FinanceCreditOpType.PAYMENT,
                            amount = usedAmount,
                        )
                    }
                    FinanceCardEventKind.CASH -> {
                        usedAmount = ev.amount
                        FinanceCreditOperation(
                            date = ev.date,
                            type = FinanceCreditOpType.CASH_WITHDRAWAL,
                            amount = ev.amount,
                        )
                    }
                    FinanceCardEventKind.CASHBACK -> {
                        usedAmount = ev.amount
                        FinanceCreditOperation(
                            date = ev.date,
                            type = FinanceCreditOpType.PAYMENT,
                            amount = ev.amount,
                        )
                    }
                }
                if (ev.goal) goalNeed.getOrPut(ev.date.ym) { LinkedHashMap() }[key] = FinanceCredit.totalDebt(state)
                val result = FinanceCredit.apply(state, operation, allowOverLimit = true)
                if (!result.accepted) {
                    gap(
                        FinanceGapCode.CREDIT_CARD_OUT_OF_SLICE,
                        "карта $key: ${ev.ref} не проведена: ${result.unknown ?: result.declined}",
                    )
                    failed = true
                    break
                }
                state = result.state
                ownDelta[ev.ref] = state.own.v - before.own.v
                // На карте сверяют доступный остаток. Покупка за счёт лимита тоже меняет его.
                if (estimate == null && ev.date <= asOf) {
                    val change = state.own - before.own - (FinanceCredit.totalDebt(state) - FinanceCredit.totalDebt(before))
                    val postings = buildList {
                        if (change.v != 0L) add(FinancePosting(key, own = change))
                        if (ev.kind == FinanceCardEventKind.PAYMENT && ev.source != null) {
                            val paid = usedAmount.v
                            if (paid > 0) add(FinancePosting(ev.source, own = Kop(-paid)))
                        }
                        if (ev.kind == FinanceCardEventKind.CASH && ev.receiver != null && ev.credited.v > 0) {
                            add(FinancePosting(ev.receiver, own = ev.credited))
                        }
                    }
                    val kind = when (ev.kind) {
                        FinanceCardEventKind.PAYMENT -> FinanceOperationKind.PAYMENT
                        FinanceCardEventKind.PURCHASE -> FinanceOperationKind.PURCHASE
                        else -> FinanceOperationKind.OTHER
                    }
                    if (postings.isNotEmpty()) bankEvents += FinanceOperation(ev.ref, kind, ev.date, postings = postings, purpose = ev.title)
                }
                val received = if (ev.kind == FinanceCardEventKind.CASH && ev.receiver !in savingsIds) {
                    (ev.credited.v + ownDelta.getValue(ev.ref)).coerceAtLeast(0L)
                } else 0L
                trackCash(ev.date, ev.ref, received)
                when (ev.kind) {
                    FinanceCardEventKind.PURCHASE -> {
                        monthPurchases[ev.date.ym] = (monthPurchases[ev.date.ym] ?: 0L) + ev.amount.v
                        val usedOwn = before.own.v - state.own.v
                        financedDate[ev.date] = (financedDate[ev.date] ?: 0L) + ev.amount.v - usedOwn
                        if (usedOwn > 0L) spent[ev.date.ym] = (spent[ev.date.ym] ?: 0L) + usedOwn
                        if (estimate == null) consume(ev.date, ev.amount.v, usedOwn, ev.ref)
                        else routedById[estimate.id] = routedById.getValue(estimate.id) + ev.amount.v - usedOwn
                        if (estimate != null && ev.date >= asOf) {
                            reserved += FinancePlannedSpend(ev.date, ev.amount, ev.ref, ev.title)
                        } else {
                            spentDate[ev.date] = (spentDate[ev.date] ?: 0L) + ev.amount.v
                        }
                    }
                    FinanceCardEventKind.PAYMENT -> {
                        paymentAmount[ev.ref] = usedAmount.v
                        monthPayments[ev.date.ym] = (monthPayments[ev.date.ym] ?: 0L) + usedAmount.v
                    }
                    FinanceCardEventKind.CASHBACK -> {
                        paymentAmount[ev.ref] = usedAmount.v
                        monthPayments[ev.date.ym] = (monthPayments[ev.date.ym] ?: 0L) + usedAmount.v
                    }
                    FinanceCardEventKind.CASH -> Unit
                }
            }
            if (failed) break
        }
        if (failed) continue

        for ((ref, item) in payPlan) {
            val paid = (paymentAmount[ref] ?: 0L) - (ownDelta[ref] ?: 0L)
            // Возврат снятого уже уменьшил резерв в budgetMoves. Одна и та же часть
            // погашения не может ещё раз увеличить бюджет как взнос для покупок.
            val released = cashReserves.firstOrNull { it.ref == ref }?.amount?.v?.let { -it } ?: 0L
            val actual = minOf(paid - released, routedById.getValue(item.id)).coerceAtLeast(0L)
            routed[item.date.ym] = (routed[item.date.ym] ?: 0L) + actual
        }
        val at = if (viewAt in observationsAtStart) stateAt[viewAt] else
            beforeEstimate?.let { FinanceCredit.accrue(it, viewAt).state } ?: stateAt[viewAt]
        if (at == null) {
            gap(FinanceGapCode.CREDIT_CARD_OUT_OF_SLICE, "карта $key: нет состояния на конец дня $asOf")
            continue
        }
        val available = cardAvailableOn(at, asOf)
        if (available == null) {
            gap(FinanceGapCode.CREDIT_CARD_OUT_OF_SLICE, "карта $key: доступный лимит не рассчитан")
            continue
        }
        val rate = FinanceCredit.termsOn(at, asOf)?.annualRateBp
        if (rate == null) {
            gap(FinanceGapCode.CREDIT_CARD_OUT_OF_SLICE, "карта $key: условия на $asOf не найдены")
            continue
        }
        summaries += FinanceCardSummary(
            id = a.id,
            name = a.name,
            asOf = asOf,
            state = at,
            limit = a.limitOn(asOf),
            debt = FinanceCredit.totalDebt(at),
            own = at.own,
            available = available,
            rateBp = rate,
            nextMinimum = nextMinimum,
            minimum = nextMinimum?.takeIf { it.bank }?.let { FinanceCreditAmount(it.left, it.date) }
                ?: FinanceCreditAmount(unknown = FinanceCreditUnknown.STATEMENT_UNKNOWN),
            graceAmount = FinanceCredit.graceAmount(at, asOf),
            graceShortfall = FinanceCredit.firstGraceShortfall(at, emptyList()),
            budget = plans.firstOrNull { asOf in it.date..requireNotNull(it.cardBudget).through }?.let { item ->
                val through = requireNotNull(item.cardBudget).through
                val left = reserved.firstOrNull { it.id == "cardplan:" + item.id.v }?.amount ?: Kop(0)
                FinanceCardBudget(item.date, through, item.cardBudget?.limit ?: item.amount, left,
                    cardPurchaseDeadline(card, asOf), Kop(minOf(left.v, available.v)))
            },
        )

        var m = walkStart
        while (m <= calcLast) {
            val open = stateAt[m.first]
            val close = stateAt[m.next().first]
            if (open == null || close == null) {
                gap(FinanceGapCode.CREDIT_CARD_OUT_OF_SLICE, "карта $key: нет состояния графика на $m")
                failed = true
                break
            }
            val endAvailable = cardAvailableOn(close, m.last)
            if (endAvailable == null) {
                gap(FinanceGapCode.CREDIT_CARD_OUT_OF_SLICE, "карта $key: доступный лимит графика на $m не рассчитан")
                failed = true
                break
            }
            schedule += FinanceCardScheduleRow(
                ym = m,
                cardId = a.id,
                date = m.last,
                opening = FinanceCredit.totalDebt(open),
                interest = Kop(monthInterest[m] ?: 0L),
                purchases = Kop(monthPurchases[m] ?: 0L),
                payment = Kop(monthPayments[m] ?: 0L),
                closing = FinanceCredit.totalDebt(close),
                own = close.own,
                available = endAvailable,
            )
            m = m.next()
        }
        if (failed) continue

        for (ev in evs) {
            val delta = ownDelta[ev.ref] ?: continue
            when (ev.kind) {
                FinanceCardEventKind.PURCHASE -> if (delta != 0L) {
                    operations += FinanceOperation(
                        id = ev.ref,
                        kind = FinanceOperationKind.PURCHASE,
                        date = ev.date,
                        postings = listOf(FinancePosting(a.id.v, own = Kop(delta))),
                        purpose = ev.title,
                    )
                }
                FinanceCardEventKind.PAYMENT -> {
                    val source = ev.source ?: continue
                    val paid = paymentAmount[ev.ref] ?: ev.amount.v
                    payments += FinanceCardPayment(
                        cardId = a.id,
                        date = ev.date,
                        amount = Kop(paid),
                        full = ev.full,
                        ref = ev.ref,
                        source = AccountId(source),
                    )
                    val postings = ArrayList<FinancePosting>(2)
                    postings += FinancePosting(source, own = Kop(-paid))
                    if (delta != 0L) postings += FinancePosting(a.id.v, own = Kop(delta))
                    operations += FinanceOperation(
                        id = ev.ref,
                        kind = FinanceOperationKind.PAYMENT,
                        date = ev.date,
                        postings = postings,
                        purpose = ev.title,
                    )
                    val net = -paid + delta
                    if (net != 0L && ev.date.ym >= walkStart) {
                        entries += FinanceCalendarEntry(
                            date = ev.date,
                            amount = Kop(net),
                            ref = ev.ref,
                            ym = ev.date.ym,
                            title = ev.title,
                        )
                    }
                }
                FinanceCardEventKind.CASH -> {
                    val receiver = ev.receiver ?: continue
                    if (ev.credited.v <= 0L) continue
                    operations += FinanceOperation(
                        id = ev.ref,
                        kind = FinanceOperationKind.OTHER,
                        date = ev.date,
                        postings = buildList {
                            add(FinancePosting(receiver, own = ev.credited))
                            if (delta != 0L) add(FinancePosting(key, own = Kop(delta)))
                        },
                        purpose = ev.title,
                    )
                    val net = (if (receiver in savingsIds) 0L else ev.credited.v) + delta
                    if (ev.date.ym >= walkStart && net != 0L) {
                        entries += FinanceCalendarEntry(
                            date = ev.date,
                            amount = Kop(net),
                            ref = ev.ref,
                            ym = ev.date.ym,
                            title = ev.title,
                        )
                    }
                }
                FinanceCardEventKind.CASHBACK -> {
                    if (delta <= 0L) continue
                    operations += FinanceOperation(
                        id = ev.ref,
                        kind = FinanceOperationKind.OTHER,
                        date = ev.date,
                        postings = listOf(FinancePosting(a.id.v, own = Kop(delta))),
                        purpose = ev.title,
                    )
                    if (ev.date.ym >= walkStart) {
                        entries += FinanceCalendarEntry(
                            date = ev.date,
                            amount = Kop(delta),
                            ref = ev.ref,
                            ym = ev.date.ym,
                            title = ev.title,
                        )
                    }
                }
            }
        }
    }

    if (gaps.isNotEmpty()) return FinanceProfileCards(gaps = gaps.toList())
    payments.sortWith(compareBy({ it.date }, { it.ref }))
    entries.sortWith(compareBy({ it.date }, { it.ref }))
    val graceDeadlines = ArrayList<FinanceCardGraceDue>()
    for (s in summaries) {
        val byDue = s.state.groups
            .filter { it.graceEligible && it.dueOn != null && it.dueOn >= asOf }
            .groupBy { it.dueOn!! }
        for ((due, groups) in byDue) {
            val amount = groups.sumOf { it.principal.v }
            if (amount <= 0L) continue
            graceDeadlines += FinanceCardGraceDue(
                id = s.id,
                name = s.name,
                date = due,
                amount = Kop(amount),
                daysLeft = due.epochDay - asOf.epochDay,
            )
        }
    }
    graceDeadlines.sortWith(compareBy({ it.date }, { it.id.v }))
    val graceDue = graceDeadlines.filter { it.daysLeft in 0L..14L }
    payments.sortWith(compareBy({ it.date }, { it.ref }))
    cashbackRows.sortWith(compareBy({ it.date }, { it.id.v }, { it.purchaseMonth.y }, { it.purchaseMonth.m }))
    return FinanceProfileCards(
        entries = entries,
        operations = operations,
        bankEvents = bankEvents,
        cards = summaries,
        schedule = schedule,
        graceDue = graceDue,
        graceDeadlines = graceDeadlines,
        payments = payments,
        cashback = cashbackRows,
        spent = spent.mapValues { Kop(it.value) },
        spentByDate = spentDate.mapValues { Kop(it.value) },
        financedByDate = financedDate.mapValues { Kop(it.value) },
        reserved = reserved,
        routed = routed.mapValues { Kop(it.value) },
        cashReserves = cashReserves,
        goalNeed = goalNeed.mapValues { (_, byCard) -> byCard.toMap() },
    )
}

/**
 * Версии условий карты [card] с лимитом [limit] на даты смен. Первая версия всегда на начало
 * расчёта [planStart]: в неё входят изменения с датой не позже начала. Дальше по одной версии
 * на каждую дату смены, действующей на неё. Все версии несут базис 365 дней; льготы нет.
 */
private fun cardTermsVersions(
    account: Account,
    card: CardTerms,
    planStart: Date,
): List<FinanceCreditTerms> {
    val cashGraceEnd = if (card.cashGrace) cardPurchaseDeadline(card, planStart) else null
    fun version(from: Date): FinanceCreditTerms = FinanceCreditTerms(
        from = from,
        limit = account.limitOn(from),
        annualRateBp = card.rateOn(from).v,
        dayBasis = 365,
        minPercentBp = card.minPctOn(from).v,
        minFixed = card.minFixedOn(from),
        statementDay = card.statementDayOn(from),
        minimumDay = card.minDayOn(from),
        graceMonths = if (card.graceOn(from) > 0 && card.modeOn(from) == GraceMode.MONTHS) card.graceOn(from) else null,
        graceLoss = if (card.grace > 0 || card.changes.any { it.grace != null }) {
            FinanceCreditGraceLoss.FROM_DUE_DATE
        } else {
            null
        },
        cashAnnualRateBp = card.cashRateOn(from).v.takeIf { it > 0 },
        cashGraceUntil = cashGraceEnd,
    )
    val dates = (
        card.changes.map { it.from } + account.changes.map { it.from } + planStart
        ).filter { it > planStart }.plus(planStart).distinct().sorted()
    val result = ArrayList<FinanceCreditTerms>()
    for (v in dates.map { version(it) }) {
        val prev = result.lastOrNull()
        if (prev == null || prev.copy(from = v.from) != v) result += v
    }
    return result
}

/** Доступный лимит карты на дату [on] по версии условий этой даты, а не по будущей смене. */
private fun cardAvailableOn(state: FinanceCreditState, on: Date): Kop? {
    if (!state.groupsKnown) return state.bankAvailable
    val terms = FinanceCredit.termsOn(state, on) ?: return null
    val raw = terms.limit.v - FinanceCredit.totalDebt(state).v + state.own.v - state.holds.v
    return Kop(maxOf(0L, raw))
}

/**
 * Срок льготы покупки [purchase] по условиям [card], без старого расчёта.
 * MONTHS: дата покупки плюс месяцы с сохранением дня. MONTH_FIRST: последний день N-го месяца,
 * где месяц покупки первый. STATEMENT: ближайшая выписка в день statementDay плюс дни.
 * PURCHASE: дата покупки плюс дни. null значит, что льготы на эту дату нет.
 */
private fun cardPurchaseDeadline(card: CardTerms, purchase: Date): Date? {
    val grace = card.graceOn(purchase)
    if (grace <= 0) return null
    return when (card.modeOn(purchase)) {
        GraceMode.MONTHS -> datePlusMonths(purchase, grace)
        GraceMode.MONTH_FIRST -> {
            var ym = purchase.ym
            repeat(grace - 1) { ym = ym.next() }
            ym.last
        }
        GraceMode.STATEMENT -> {
            val statementDay = card.statementDayOn(purchase)
            val onStatement = purchase.ym.day(statementDay)
            val statement = if (onStatement >= purchase) onStatement else purchase.ym.next().day(statementDay)
            statement.plusDays(grace.toLong())
        }
        GraceMode.PURCHASE -> purchase.plusDays(grace.toLong())
    }
}

/** Дата через [months] месяцев: день тот же, в коротком месяце его последний день. */
private fun datePlusMonths(date: Date, months: Int): Date {
    val index = date.y * 12 + (date.m - 1) + months
    val ym = YearMonth(index / 12, index % 12 + 1)
    return Date(ym.y, ym.m, minOf(date.d, ym.days))
}
