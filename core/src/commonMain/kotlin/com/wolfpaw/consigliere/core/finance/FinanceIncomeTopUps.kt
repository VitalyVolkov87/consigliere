package com.wolfpaw.consigliere.core.finance

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.model.Account
import com.wolfpaw.consigliere.core.model.AccountId
import com.wolfpaw.consigliere.core.model.OpKind
import com.wolfpaw.consigliere.core.model.Profile
import com.wolfpaw.consigliere.core.rubEquivalent

/** Один платёж в агрегированном предложении перевода. */
data class FinanceIncomeTopUpLine(
    val date: Date,
    val title: String,
    val amount: Kop,
)

/**
 * Агрегированное предложение перевода с одного прихода денег на счёт, откуда списываются платежи.
 *
 * Приход [incomeDate] на счёт [incomeAccount] открывает период до [periodEnd] (день перед
 * следующим приходом). Все платежи получателя [recipient] за этот период сводятся в одну сумму
 * [amount]: из платежей вычитается остаток на счёте получателя на начало периода. Если остаток
 * покрывает платежи, предложения нет. [payments] хранит составляющие суммы, [paymentsTotal] их
 * общую сумму до вычета остатка.
 */
data class FinanceIncomeTopUp(
    val incomeDate: Date,
    val incomeTitle: String,
    val incomeRef: String,
    val incomeAccount: AccountId,
    val recipient: AccountId,
    val recipientName: String,
    val amount: Kop,
    val payments: List<FinanceIncomeTopUpLine>,
    val periodEnd: Date,
) {
    /** Сумма платежей периода до вычета остатка на счёте получателя. */
    val paymentsTotal: Kop get() = Kop(payments.sumOf { it.amount.v })
}

/**
 * Агрегированные предложения переводов по каждому приходу денег (ТЗ 9.1, решение владельца 25.12).
 *
 * Считаются только свои рублёвые счета без накоплений и кредиток. Приходы это положительные строки
 * календаря после [FinanceSnapshot.asOf] (зарплата, аванс, прочие доходы) на проверяемые счета.
 * Период прихода длится до следующего прихода; на границе периода остатки всех счетов
 * обновляются событиями календаря, а нехватка на счёте получателя закрывается одним предложением
 * с донора [incomeAccount] и обнуляет его остаток (перевод считается выполненным). Второго
 * расчёта денег нет: суммы идут из того же календаря [snapshot].
 */
fun financeIncomeTopUps(profile: Profile, snapshot: FinanceSnapshot): List<FinanceIncomeTopUp> {
    if (snapshot.blocked) return emptyList()
    val on = snapshot.asOf
    val checked = profile.accounts.filter {
        it.currencyOn(on) == "RUB" && !it.savingsOn(on) && it.kind != Account.Kind.CREDIT_CARD
    }
    val checkedIds = checked.mapTo(HashSet()) { it.id.v }
    val balances = HashMap<String, Long>()
    for (a in checked) balances[a.id.v] = snapshot.accounts.firstOrNull { it.id.v == a.id.v }?.own?.v ?: 0L
    val cardMinSource = snapshot.cardPayments.filter { it.automatic }
        .mapNotNull { p -> p.source?.let { p.ref to it } }.toMap()
    fun accountOf(entry: FinanceCalendarEntry): AccountId? =
        if (entry.ref.startsWith("cardmin:")) cardMinSource[entry.ref]
        else dispatchAccountOf(profile, entry.ref)

    data class Event(
        val date: Date,
        val amount: Long,
        val title: String,
        val ref: String,
        val account: String,
    )

    val events = snapshot.calendar.entries
        .filter { it.amount.v != 0L && it.date > on }
        .mapNotNull { e ->
            val acc = accountOf(e)?.v ?: return@mapNotNull null
            if (acc !in checkedIds) return@mapNotNull null
            Event(e.date, e.amount.v, e.title, e.ref, acc)
        }
        .sortedWith(compareBy({ it.date }, { -it.amount }))
    // Уже назначенные переводы двигают остатки так же, как платежи: иначе подсказка
    // просит перевести второй раз то, что уже закрыто серией или записью.
    val transferEvents = ArrayList<Event>()
    for (entry in snapshot.seriesEntries) {
        if (entry.kind != FinanceSeriesKind.TRANSFER || entry.paid.v <= 0L || entry.date <= on) continue
        val to = entry.to?.v ?: continue
        if (entry.account.v in checkedIds) {
            transferEvents += Event(entry.date, -entry.paid.v, entry.title, entry.ref, entry.account.v)
        }
        if (to in checkedIds) {
            transferEvents += Event(entry.date, entry.paid.v, entry.title, "cover:" + entry.ref, to)
        }
    }
    for (op in profile.ops) {
        if (op.kind != OpKind.TRANSFER || op.date <= on) continue
        val to = op.to?.v ?: continue
        val amount = kotlin.math.abs(op.rubEquivalent(profile.accounts).v)
        if (amount <= 0L) continue
        val title = op.note.ifBlank { "Перевод" }
        if (op.account.v in checkedIds) {
            transferEvents += Event(op.date, -amount, title, "op:" + op.id.v, op.account.v)
        }
        if (to in checkedIds) {
            transferEvents += Event(op.date, amount, title, "op:" + op.id.v + ":to", to)
        }
    }
    val allEvents = (events + transferEvents).sortedWith(compareBy({ it.date }, { -it.amount }))
    val anchors = snapshot.calendar.entries
        .filter { it.amount.v > 0L && it.date >= on }
        .mapNotNull { e ->
            val acc = accountOf(e)?.v ?: return@mapNotNull null
            if (acc !in checkedIds) return@mapNotNull null
            Event(e.date, e.amount.v, e.title, e.ref, acc)
        }
        .sortedWith(compareBy({ it.date }, { it.account }, { it.ref }))
    if (anchors.isEmpty()) return emptyList()
    val lastDate = snapshot.calendar.entries.maxOfOrNull { it.date } ?: on
    val anchorDates = anchors.map { it.date }.distinct().sorted()
    // События до первого прихода попадают в остаток на начало его периода.
    val firstAnchor = anchorDates.first()
    for (e in allEvents) {
        if (e.date < firstAnchor) balances[e.account] = (balances[e.account] ?: 0L) + e.amount
    }
    val out = ArrayList<FinanceIncomeTopUp>()
    for (i in anchorDates.indices) {
        val d = anchorDates[i]
        val next = if (i + 1 < anchorDates.size) anchorDates[i + 1] else lastDate.plusDays(1)
        val periodStart = maxOf(d, on.plusDays(1))
        val periodEnd = next.plusDays(-1)
        val periodEvents = allEvents.filter { it.date >= periodStart && it.date <= periodEnd }
        val anchorsAt = anchors.filter { it.date == d }
        val byAccount = periodEvents.groupBy { it.account }
        for (a in checked) {
            val id = a.id.v
            val delta = byAccount[id].orEmpty().sumOf { it.amount }
            balances[id] = (balances[id] ?: 0L) + delta
        }
        val incomeAccounts = anchorsAt.mapTo(HashSet()) { it.account }
        val donor = anchorsAt.first()
        for (a in checked) {
            val id = a.id.v
            if (id in incomeAccounts) continue
            val balance = balances[id] ?: 0L
            if (balance >= 0L) continue
            val pays = byAccount[id].orEmpty().filter { it.amount < 0L }.sortedBy { it.date }
            if (pays.isEmpty()) continue
            out += FinanceIncomeTopUp(
                incomeDate = d,
                incomeTitle = donor.title,
                incomeRef = donor.ref,
                incomeAccount = AccountId(donor.account),
                recipient = a.id,
                recipientName = a.name,
                amount = Kop(-balance),
                payments = pays.map { FinanceIncomeTopUpLine(it.date, it.title, Kop(-it.amount)) },
                periodEnd = periodEnd,
            )
            balances[id] = 0L
        }
    }
    return out
}
