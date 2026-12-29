package com.wolfpaw.consigliere.core.finance

import com.wolfpaw.consigliere.core.*
import com.wolfpaw.consigliere.core.model.*

/** Расчёт ведётся в копейках. В файле суммы остаются в валюте счёта.
 * Переоцениваем остаток на дату окна, не меняя рублёвый эквивалент проведённых операций.
 * Неизвестный курс, смена валюты и валютный кредит требуют уточнения условий.
 */
internal fun Profile.rubleWindow(on: Date): Profile? {
    val foreign = accounts.filter { it.currency != "RUB" }.associateBy { it.id }
    if (foreign.isEmpty()) return this
    if (foreign.values.any { it.kind == Account.Kind.CREDIT_CARD || it.changes.any { c -> c.currency != null } ||
        !Currencies.known(it.currency) || rateFor(rates, it.currency, on).missing }) return null
    val diff = mutableMapOf<AccountId, Long>()
    val last = observations.filter { it.date <= on }.groupBy { it.account }.mapValues { (_, rows) -> rows.maxOf { it.date } }
    fun value(id: AccountId, amount: Kop, date: Date, ppm: Long = 0): Kop? {
        val currency = foreign[id]?.currency ?: return amount
        if (ppm > 0) return toRub(amount.v, currency, ppm)
        val fx = rateFor(rates, currency, date)
        return if (fx.missing) null else fx.toRub(amount.v)
    }
    fun adjust(id: AccountId, date: Date, native: Kop, posted: Kop): Boolean {
        if (id !in foreign || date > on || date < (last[id] ?: startDate)) return true
        val now = value(id, native, on) ?: return false
        diff[id] = (diff[id] ?: 0L) + now.v - posted.v
        return true
    }
    val transactions = ops.map { op ->
        if (op.account !in foreign && op.to !in foreign) return@map op
        val posted = value(op.account, op.amount, op.date, op.ratePpm) ?: return null
        if (!adjust(op.account, op.date, op.amount, posted)) return null
        val target = op.to
        if (target != null && target in foreign && op.kind == OpKind.TRANSFER) {
            val rate = rateFor(rates, foreign.getValue(target).currency, op.date)
            val native = if (foreign[op.account]?.currency == rate.currency) -op.amount
                else Kop(toMinorFloor(-posted, rate.currency, rate.ppm) ?: return null)
            if (!adjust(target, op.date, native, -posted)) return null
        }
        op.copy(amount = posted, fee = value(op.account, op.fee, op.date, op.ratePpm) ?: return null, ratePpm = 0)
    }
    val converted = accounts.map { a ->
        if (a.id !in foreign) return@map a
        val opening = value(a.id, a.balance, on) ?: return null
        val delta = if (a.id in last) 0L else diff[a.id] ?: 0L
        a.copy(currency = "RUB", balance = Kop(opening.v + delta))
    }
    val seen = observations.map { obs ->
        if (obs.account !in foreign) return@map obs
        val amount = value(obs.account, obs.balance, on) ?: return null
        val delta = if (obs.date == last[obs.account]) diff[obs.account] ?: 0L else 0L
        obs.copy(balance = Kop(amount.v + delta))
    }
    return copy(accounts = converted, observations = seen, ops = transactions,
        startMoney = Kop(converted.filterNot { it.savings }.sumOf { it.balance.v }))
}
