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
    val cardMinSource = snapshot.cardPayments.filter { it.automatic }
        .mapNotNull { p -> p.source?.let { p.ref to it } }.toMap()
    for (entry in snapshot.calendar.entries) {
        if (entry.date <= on || (!entry.isIncome && !entry.isPayment)) continue
        val account = if (entry.ref.startsWith("cardmin:")) {
            cardMinSource[entry.ref]
        } else {
            dispatchAccountOf(profile, entry.ref)
        }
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
            )
        } else {
            incomes.getOrPut(key) { ArrayList() } += FinanceIncome(entry.date, entry.amount)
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
        head == "series" -> profile.seriesVersions.firstOrNull { it.seriesId.v == id }?.accountId
        head == "income" -> profile.incomes.firstOrNull { it.id.v == id }?.account
        head == "pension" -> profile.pensions.firstOrNull { it.id.v == id }?.account
        head == "goal" -> profile.goals.firstOrNull { it.id.v == id }?.account
        else -> null
    }
}
