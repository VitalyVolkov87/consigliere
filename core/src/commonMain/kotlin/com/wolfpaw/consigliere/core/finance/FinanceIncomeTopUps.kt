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
    val ref: String = "",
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
    /** Остаток, для которого нет свободного источника. По нему нельзя создавать перевод. */
    val unfunded: Boolean = false,
    val sourceName: String = "",
    val immediate: Boolean = false,
    /** Первый день нехватки, даже если деньги предложено отложить раньше. */
    val shortageDate: Date = payments.firstOrNull()?.date ?: incomeDate,
    val beforeIncome: Boolean = false,
    /** Общая нехватка получателя до разделения между несколькими источниками. */
    val totalNeed: Kop = amount,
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
 * обновляются событиями календаря. Для нехватки проверяется минимум каждого источника. Второго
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
    val sources = snapshot.dispatchSources()
    val ranks = snapshot.dispatchRanks(profile)
    fun accountOf(entry: FinanceCalendarEntry): AccountId? =
        sources[entry.ref] ?: dispatchAccountOf(profile, entry.ref)

    data class Event(
        val date: Date,
        val amount: Long,
        val title: String,
        val ref: String,
        val account: String,
    )

    val events = snapshot.calendar.entries
        .filter { (it.isIncome || it.isPayment) && it.date > on }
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
    val incomingTransfers = transferEvents.filter { it.amount > 0L }.mapTo(HashSet()) { it.ref }
    val allEvents = (events + transferEvents).sortedWith(compareBy({ it.date }, { -it.amount }))
    val anchors = snapshot.calendar.entries
        .filter { it.isIncome && it.date >= on }
        .mapNotNull { e ->
            val acc = accountOf(e)?.v ?: return@mapNotNull null
            if (acc !in checkedIds) return@mapNotNull null
            Event(e.date, e.amount.v, e.title, e.ref, acc)
        }
        .sortedWith(compareBy({ it.date }, { it.account }, { it.ref }))
    val out = ArrayList<FinanceIncomeTopUp>()
    val through = snapshot.months.lastOrNull()?.ym?.last ?: on.ym.last
    val paidDates = anchors.map { it.date }.filter { it <= through }
    // После последнего поступления (в том числе в плане без доходов) не пропускаем
    // дальнейшие месяцы и не требуем переводить деньги сразу за весь горизонт.
    val lastIncomeMonth = (paidDates.maxOrNull() ?: on).ym
    val following = snapshot.months.map { it.ym }.filter { it > lastIncomeMonth }.map { it.day(1) }
    val incomes = anchors.groupBy { it.date }
    // Между двумя поступлениями одного дня может стоять платёж. В таком случае
    // каждое поступление открывает свой период, деньги второго ещё недоступны.
    val dates = ArrayList<Date>()
    val lastPeriod = HashMap<Date, Int>()
    val periodIncome = HashMap<Int, List<Event>>()
    for (date in (listOf(on) + paidDates + following).distinct().sorted()) {
        val rank = ranks[date].orEmpty()
        val receipts = incomes[date].orEmpty()
        if (rank.isNotEmpty() && receipts.size > 1) {
            for (receipt in receipts.sortedBy { rank[orderKey(it.ref)] ?: Int.MAX_VALUE }) {
                periodIncome[dates.size] = listOf(receipt)
                dates += date
            }
        } else {
            periodIncome[dates.size] = receipts
            dates += date
        }
        lastPeriod[date] = dates.lastIndex
    }
    val names = checked.associate { it.id.v to it.name }
    // Без правила до поступления резервируем утренние платежи. Зарплата и аванс на самом
    // счёте списания доступны в этот день. Явный порядок пользователя имеет приоритет.
    fun external(e: Event) = e.amount > 0L && e.ref !in incomingTransfers
    val buckets = mutableMapOf<Int, MutableList<Event>>()
    for ((date, dayEvents) in allEvents.filter { it.date <= through }.groupBy { it.date }) {
        val index = lastPeriod[date] ?: dates.binarySearch(date)
        fun key(e: Event) = orderKey(if (e.ref in incomingTransfers) e.ref.removeSuffix(":to") else e.ref)
        val rank = ranks[date].orEmpty()
        val ordered = if (rank.isEmpty()) dayEvents else dayEvents.sortedBy { rank[key(it)] ?: Int.MAX_VALUE }
        val salaries = dayEvents.filter { external(it) && it.ref.substringBefore(':') in listOf("salary", "advance", "income") }
            .mapTo(hashSetOf()) { it.account }
        var period = index - incomes[date].orEmpty().size
        for (event in ordered) {
            if (external(event)) period++
            val bucket = when {
                index < 0 -> -index - 2
                rank.isNotEmpty() && date in incomes -> maxOf(0, period)
                external(event) -> index
                rank.isNotEmpty() -> maxOf(0, index - 1)
                rank.isEmpty() && event.account in salaries -> index
                else -> maxOf(0, index - 1)
            }
            buckets.getOrPut(bucket) { ArrayList() }.add(event)
        }
    }
    for ((i, d) in dates.withIndex()) {
        val next = dates.getOrNull(i + 1)
        val periodEnd = if (next == d) d else next?.plusDays(-1) ?: minOf(through, d.ym.last)
        val eventsByAccount = buckets[i].orEmpty()
            .filter { it.date <= (next ?: periodEnd) }
            .groupBy { it.account }
        val todayIncome = periodIncome[i].orEmpty()
        val lows = HashMap<String, Long>()
        val needs = ArrayList<Triple<String, Date, Long>>()
        for (a in checked) {
            val id = a.id.v
            var balance = balances.getValue(id)
            var low = balance
            // Уже показанный минус остаётся реальным долгом. Ближайшие поступления
            // сначала закрывают его, а свободным источником становится только остаток.
            var carried = if (i == 0) 0L else (-balance).coerceAtLeast(0L)
            var need = (-balance - carried).coerceAtLeast(0L)
            var first = if (need > 0L) d else null
            var openingIncome = true
            for (event in eventsByAccount[id].orEmpty()) {
                balance += event.amount
                if (openingIncome && event.date == d && external(event)) low = balance
                else low = minOf(low, balance)
                if (event.amount < 0L) openingIncome = false
                if (event.amount > 0L) carried = (carried - event.amount).coerceAtLeast(0L)
                if (-balance - carried > need) {
                    need = -balance - carried
                    if (first == null) first = event.date
                }
            }
            balances[id] = balance
            lows[id] = (low.coerceAtLeast(0L) - a.reserve.v).coerceAtLeast(0L)
            if (need > 0L) needs += Triple(id, first ?: d, need)
        }
        // Резервируем деньги источника только один раз. Платёж с более ранней датой важнее.
        for ((id, first, need) in needs.sortedWith(compareBy({ it.second }, { it.first }))) {
            val lines = eventsByAccount[id].orEmpty().filter { it.amount < 0L }
                .map { FinanceIncomeTopUpLine(it.date, it.title, Kop(-it.amount), it.ref) }
            var missing = need
            val donors = checked.map { it.id.v }.filter { it != id && lows.getValue(it) > 0L }
                .sortedWith(compareByDescending<String> { source -> todayIncome.any { it.account == source } }
                    .thenByDescending { lows.getValue(it) })
            fun propose(source: String, amount: Long, unfunded: Boolean) {
                val income = todayIncome.firstOrNull { it.account == source }
                out += FinanceIncomeTopUp(
                    incomeDate = d, incomeTitle = income?.title ?: "Остаток на счёте",
                    incomeRef = if (unfunded) "short:" + id else income?.ref ?: "balance:" + source,
                    incomeAccount = AccountId(source), recipient = AccountId(id),
                    recipientName = names.getValue(id), amount = Kop(amount),
                    payments = lines.ifEmpty { listOf(FinanceIncomeTopUpLine(first, "Нехватка на счёте", Kop(need))) },
                    periodEnd = periodEnd, unfunded = unfunded, sourceName = names.getValue(source), immediate = d == on,
                    shortageDate = first, beforeIncome = first == next && incomes.containsKey(first),
                    totalNeed = Kop(need),
                )
            }
            for (source in donors) {
                val amount = minOf(missing, lows.getValue(source))
                if (amount <= 0L) continue
                propose(source, amount, false)
                lows[source] = lows.getValue(source) - amount
                balances[source] = balances.getValue(source) - amount
                balances[id] = balances.getValue(id) + amount
                missing -= amount
                if (missing == 0L) break
            }
            if (missing > 0L) propose(id, missing, true)
        }
    }
    return out
}
