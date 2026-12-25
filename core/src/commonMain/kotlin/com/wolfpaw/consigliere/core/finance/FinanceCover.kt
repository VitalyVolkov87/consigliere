package com.wolfpaw.consigliere.core.finance

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.model.Profile
import com.wolfpaw.consigliere.core.model.SeriesAmountMode
import com.wolfpaw.consigliere.core.model.observationOrder

/**
 * Переводы по расписанию с режимом «покрыть нехватку» (решение владельца 02.12, пункт 17, ответ «2В»).
 *
 * Сумма считается по остаткам и датам: окно от дня перевода до конца месяца, самый низкий остаток
 * получателя внутри окна, нехватка это `max(0, -самый низкий остаток)`. Больше свободного остатка
 * источника в день перевода не переводим: иначе перевод создавал бы деньги. Два поручения делят
 * этот остаток по очереди, а не берут каждое полную сумму. Переводы этой же серии в остаток не
 * входят: сумма не может зависеть от себя. Остальные движения уже собраны в [ops] (доходы, платежи,
 * фиксированные переводы, кредиты, карты, цели), поэтому второй расчёт денег не заводится.
 *
 * Остаток счёта ведётся от последнего наблюдения не позже дня перевода, а без наблюдения от
 * начального остатка счёта. Внутри дня сначала приходят деньги, потом уходят.
 */
internal fun financeCoverTransfers(
    profile: Profile,
    entries: List<FinanceSeriesEntry>,
    ops: List<FinanceOperation>,
): List<FinanceOperation> {
    val cover = entries
        .filter {
            it.kind == FinanceSeriesKind.TRANSFER && it.mode == SeriesAmountMode.COVER_SHORTFALL &&
                it.to != null && it.to != it.account
        }
        .sortedWith(compareBy({ it.date }, { it.ref }))
    if (cover.isEmpty()) return emptyList()
    val ledger = CoverLedger(profile, ops)
    val assigned = ArrayList<CoverMove>(cover.size)
    val out = ArrayList<FinanceOperation>(cover.size)
    for (e in cover) {
        val to = e.to ?: continue
        val monthEnd = e.date.ym.last
        val low = ledger.lowest(to.v, e.date, monthEnd, assigned) ?: continue
        val deficit = maxOf(0L, -low)
        if (deficit == 0L) continue
        val free = ledger.freeOn(e.account.v, e.date, assigned) ?: continue
        val amount = minOf(deficit, maxOf(0L, free))
        if (amount <= 0L) continue
        assigned += CoverMove(e.date, e.account.v, to.v, amount)
        out += FinanceOperations.transfer(
            id = "cover:${e.ref}",
            date = e.date,
            from = e.account.v,
            to = to.v,
            amount = Kop(amount),
            purpose = e.title.ifBlank { "Перевод по расписанию" },
        )
    }
    return out
}

private data class CoverMove(val date: Date, val from: String, val to: String, val amount: Long) {
    fun balanceMove(id: String): Long = when (id) {
        from -> -amount
        to -> amount
        else -> 0L
    }
}

/** Остатки по датам без сборки плана: наблюдения, начальные остатки и движения операций. */
private class CoverLedger(private val profile: Profile, ops: List<FinanceOperation>) {
    private data class Event(val date: Date, val delta: Long)
    private data class Anchor(val money: Long, val date: Date, val includesDay: Boolean)

    private val accounts = profile.accounts.associateBy { it.id.v }
    private val observations = profile.observations.groupBy { it.account.v }
    private val flows = HashMap<String, MutableList<Event>>()

    init {
        for (op in ops) {
            if (op.kind == FinanceOperationKind.MONEY_CHECK || op.kind == FinanceOperationKind.DEBT_CHECK) continue
            for (posting in op.postings) {
                if (posting.own.v == 0L) continue
                flows.getOrPut(posting.account) { ArrayList() } += Event(op.date, posting.own.v)
            }
        }
    }

    /**
     * Самый низкий остаток счёта внутри окна [from, to]. null значит «счёта нет, считать нечем».
     * Остаток до окна только накапливается: нехватка это то, что нужно перевести в день перевода,
     * а не история до него. Уже назначенные переводы [extra] входят в остаток.
     */
    fun lowest(id: String, from: Date, to: Date, extra: List<CoverMove>): Long? {
        val start = startOf(id, from) ?: return null
        var balance = start.money
        var low = 0L
        var inside = false
        val events = ArrayList<Event>()
        flows[id].orEmpty().forEach { e ->
            if (afterAnchor(e.date, start) && e.date <= to) events += e
        }
        extra.forEach { t ->
            val delta = t.balanceMove(id)
            if (delta != 0L && afterAnchor(t.date, start) && t.date <= to) events += Event(t.date, delta)
        }
        events.sortWith(compareBy({ it.date }, { -it.delta }))
        events.forEach { e ->
            if (!inside && e.date >= from) {
                inside = true
                low = balance
            }
            balance += e.delta
            if (inside && balance < low) low = balance
        }
        if (!inside) low = balance
        return low
    }

    /** Свободный остаток счёта к концу дня [day] с учётом уже назначенных переводов. */
    fun freeOn(id: String, day: Date, extra: List<CoverMove>): Long? {
        val start = startOf(id, day) ?: return null
        var balance = start.money
        flows[id].orEmpty().forEach { e ->
            if (afterAnchor(e.date, start) && e.date <= day) balance += e.delta
        }
        extra.forEach { t ->
            val delta = t.balanceMove(id)
            if (delta != 0L && afterAnchor(t.date, start) && t.date <= day) balance += delta
        }
        return balance
    }

    /** Движение этой даты уже в опорном остатке или ещё впереди. */
    private fun afterAnchor(date: Date, start: Anchor): Boolean =
        date > start.date || (start.includesDay && date == start.date)

    /**
     * Остаток на начало дня [from]: последнее наблюдение не позже дня, а без него начальный
     * остаток счёта. У наблюдения день уже входит в остаток (это срез на конец дня), у начального
     * остатка нет: движения первого дня ещё впереди.
     */
    private fun startOf(id: String, from: Date): Anchor? {
        val account = accounts[id] ?: return null
        val obs = observations[id].orEmpty().sortedWith(observationOrder).lastOrNull { it.date <= from }
        val anchor = obs?.date ?: profile.startDate
        val money = obs?.balance ?: account.balance
        return Anchor(money.v, anchor, includesDay = obs == null)
    }
}
