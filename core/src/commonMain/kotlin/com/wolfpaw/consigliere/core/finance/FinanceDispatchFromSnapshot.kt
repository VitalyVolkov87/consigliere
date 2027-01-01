package com.wolfpaw.consigliere.core.finance

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.model.Account
import com.wolfpaw.consigliere.core.model.AccountId
import com.wolfpaw.consigliere.core.model.OpKind
import com.wolfpaw.consigliere.core.model.Profile

/**
 * Вход диспетчера переводов из готового снимка (ТЗ 9.1): проверяемые счета это свои рубли без
 * накоплений и кредиток, остаток из [FinanceSnapshot.accounts], будущие платежи и доходы из
 * календаря снимка, будущие переводы из записей профиля. Второго расчёта денег нет.
 *
 * Платёж без счёта и строки кредиток донорами и плательщиками не становятся. Сегодняшние
 * движения уже входят в остаток снимка и второй раз не добавляются. null значит, что снимок
 * заблокирован или проверяемых счетов с остатком нет.
 */
fun financeDispatchPlanFromSnapshot(
    profile: Profile,
    snapshot: FinanceSnapshot,
    on: Date = snapshot.asOf,
): FinanceDispatchPlan? {
    if (snapshot.blocked || snapshot.asOf != on) return null
    val checked = profile.accounts.filter {
        it.currencyOn(on) == "RUB" && !it.savingsOn(on) && it.kind != Account.Kind.CREDIT_CARD
    }
    val checkedIds = checked.mapTo(HashSet()) { it.id.v }
    val opening = snapshot.accounts.filter { it.id.v in checkedIds }.associate { it.id.v to it.own }
    if (opening.isEmpty()) return null
    val payments = LinkedHashMap<String, MutableList<FinancePayment>>()
    val incomes = LinkedHashMap<String, MutableList<FinanceIncome>>()
    val sources = snapshot.dispatchSources()
    val ranks = snapshot.dispatchRanks(profile)
    for (entry in snapshot.calendar.entries) {
        if (entry.date <= on || (!entry.isIncome && !entry.isPayment)) continue
        val account = sources[entry.ref] ?: dispatchAccountOf(profile, entry.ref)
        val rank = ranks[entry.date]?.get(orderKey(entry.ref)) ?: 0
        val key = account?.v ?: continue
        if (key !in checkedIds) continue
        if (entry.amount.v < 0L) {
            payments.getOrPut(key) { ArrayList() } += FinancePayment(
                id = FinancePaymentId("pay:$key:${entry.ref}@${entry.date}"),
                amount = Kop(-entry.amount.v),
                due = entry.date,
                mode = FinanceExecutionMode.MANUAL,
                title = entry.title.ifBlank { entry.ref },
                checkBeforePayment = false,
                rank = rank,
            )
        } else {
            incomes.getOrPut(key) { ArrayList() } += FinanceIncome(entry.date, entry.amount, rank)
        }
    }
    val transfers = ArrayList<FinanceTransfer>()
    val transferIds = HashSet<String>()
    for (op in profile.ops) {
        if (op.kind != OpKind.TRANSFER || op.date <= on || op.amount.v >= 0L) continue
        val to = op.to?.v ?: continue
        val from = op.account.v
        if (from !in checkedIds || to !in checkedIds || from == to) continue
        if (op.fee.v != 0L) continue
        val id = "planned:" + op.id.v
        if (!transferIds.add(id)) continue
        transfers += FinanceTransfer(
            id = FinanceTransferId(id),
            from = FinanceAccountId(from),
            to = FinanceAccountId(to),
            amount = Kop(-op.amount.v),
            sendDate = op.date,
            arrivalDate = op.date,
            fee = Kop(0),
            state = FinanceTransferState.PLANNED,
            rank = ranks[op.date]?.get("op:" + op.id.v) ?: 0,
        )
    }
    for (entry in snapshot.seriesEntries) {
        if (entry.kind != FinanceSeriesKind.TRANSFER || entry.date <= on || entry.paid.v <= 0L) continue
        val to = entry.to?.v ?: continue
        if (entry.account.v !in checkedIds || to !in checkedIds || to == entry.account.v) continue
        transfers += FinanceTransfer(
            id = FinanceTransferId(entry.ref), from = FinanceAccountId(entry.account.v), to = FinanceAccountId(to),
            amount = entry.paid, sendDate = entry.date, rank = ranks[entry.date]?.get(entry.ref) ?: 0,
        )
    }
    val accounts = checked.map { a ->
        FinanceAccount(
            id = FinanceAccountId(a.id.v),
            opening = opening.getValue(a.id.v),
            reserve = a.reserve,
            payments = payments[a.id.v].orEmpty(),
            incomes = incomes[a.id.v].orEmpty(),
        )
    }
    return FinanceDispatchPlan(
        asOf = on,
        horizon = on.ym.next().next().last,
        accounts = accounts,
        transfers = transfers,
        transitDays = 0,
        transferFee = Kop(0),
        dismissedReminders = emptySet(),
        usedTransferIds = profile.ops.filter { it.kind == OpKind.TRANSFER }.mapTo(HashSet()) { it.id.v },
    )
}

/** Счёт строки календаря по ссылке: те же правила, что у модели экрана. */
fun dispatchAccountOf(profile: Profile, ref: String): AccountId? {
    if (ref.startsWith("series:") || ref.startsWith("cardpay:series:")) {
        val key = ref.removePrefix("cardpay:").removePrefix("series:")
        val day = runCatching { Date.parse(key.substringAfterLast(':')) }.getOrNull()
        val series = key.substringBeforeLast(':')
        return profile.seriesVersions.filter { it.seriesId.v == series }
            .filter { day == null || (it.validFrom <= day && (it.untilExclusive == null || day < it.untilExclusive)) }
            .maxByOrNull { it.validFrom }?.accountId
    }
    val parts = ref.split(':')
    val head = parts.firstOrNull().orEmpty()
    val id = parts.getOrNull(1).orEmpty()
    return when {
        head == "bill" -> profile.bills.firstOrNull { it.id.v == id }?.account
        head == "loanprepay" && parts.getOrNull(3) == "once" ->
            profile.oneOffs.firstOrNull { it.id.v == parts.getOrNull(4) }?.account
                ?: profile.loans.firstOrNull { it.id.v == id }?.account
        head == "loan" || head == "loanprepay" || head == "prepay" ->
            profile.loans.firstOrNull { it.id.v == id }?.account
        head == "salary" || head == "advance" || head == "bonus" || head == "vacation" || head == "sick" ->
            profile.jobs.firstOrNull { it.id.v == id }?.account
        head == "oneoff" || head == "financecardpay" || head == "financebuy" -> {
            val raw = if (head == "oneoff" && id == "op") parts.getOrNull(2).orEmpty() else id
            if (head == "oneoff" && id == "op") {
                profile.ops.firstOrNull { it.id.v == raw }?.account
            } else {
                profile.oneOffs.firstOrNull { it.id.v == raw }?.let { it.account ?: it.to }
            }
        }
        head == "income" -> profile.incomes.firstOrNull { it.id.v == id }?.let { source ->
            val month = runCatching { Date.parse(ref.substringAfterLast(':') + "-01").ym }.getOrNull()
            if (month == null) source.account else source.accountOn(month)
        }
        head == "pension" -> profile.pensions.firstOrNull { it.id.v == id }?.account
        head == "goal" -> profile.goals.firstOrNull { it.id.v == id }?.account
        else -> null
    }
}

/** В первую очередь берём источник фактической проводки, включая переносы и смену условий. */
internal fun FinanceSnapshot.dispatchSources(): Map<String, AccountId> = buildMap {
    for (e in seriesEntries) put(e.ref, e.account)
    for (e in receipts) put(e.ref, e.account)
    for (e in cardPayments) {
        if (e.automatic || e.ref.startsWith("cardpay:series:") || e.ref.startsWith("cardgoal:")) {
            e.source?.let { put(e.ref, it) }
        }
    }
}

internal fun FinanceSnapshot.dispatchRanks(profile: Profile): Map<Date, Map<String, Int>> {
    if (profile.dayOrders.isEmpty()) return emptyMap()
    val events = calendar.entries.filter { it.date > asOf && (it.isIncome || it.isPayment) }
        .map { Triple(it.date, it.ref, it.amount.v) } +
        seriesEntries.filter { it.kind == FinanceSeriesKind.TRANSFER && it.paid.v > 0L }
            .map { Triple(it.date, it.ref, it.paid.v) } +
        profile.ops.filter { it.kind == OpKind.TRANSFER && it.date > asOf }
            .map { Triple(it.date, "op:" + it.id.v, -it.amount.v) }
    return events.groupBy { it.first }.mapValues { (date, rows) ->
        profile.dayRanks(date, rows.sortedByDescending { it.third }.map { it.second })
            // Свободная позиция перед списанием для предлагаемого перевода.
            .mapValues { (_, index) -> (index + 1) * 2 }
    }
}
