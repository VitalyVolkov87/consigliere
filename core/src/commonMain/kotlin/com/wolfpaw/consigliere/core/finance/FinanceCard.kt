package com.wolfpaw.consigliere.core.finance

import com.wolfpaw.consigliere.core.Kop

/** Состояние карты после взноса и покупки: долг, своя переплата, доступный кредит, свободный бюджет. */
data class FinanceCardState(val debt: Kop, val own: Kop, val available: Kop, val freeBudget: Kop)

/**
 * Карта по ТЗ 10.4 без комиссий, процентов и блокировок: взнос сначала гасит долг,
 * излишек становится своей переплатой; покупка сначала тратит переплату, остаток идёт в долг.
 * Свободный бюджет уменьшает только покупка: взнос на карту его не увеличивает и не уменьшает.
 */
object FinanceCard {
    fun roll(
        oldDebt: Kop,
        payment: Kop,
        buy: Kop,
        freeBudget: Kop,
        limit: Kop = Kop(10_000_000),
    ): FinanceCardState {
        var debt = maxOf(0L, oldDebt.v - payment.v)
        var own = maxOf(0L, payment.v - oldDebt.v)
        debt += maxOf(0L, buy.v - own)
        own = maxOf(0L, own - buy.v)
        return FinanceCardState(
            debt = Kop(debt),
            own = Kop(own),
            available = Kop(limit.v - debt + own),
            freeBudget = Kop(freeBudget.v - buy.v),
        )
    }
}
