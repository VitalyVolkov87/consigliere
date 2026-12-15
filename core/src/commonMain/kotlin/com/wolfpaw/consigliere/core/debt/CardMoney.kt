package com.wolfpaw.consigliere.core.debt

import com.wolfpaw.consigliere.core.Kop

/**
 * Деньги кредитной карты: долг, свои деньги и лимит (решение владельца 25.11).
 *
 * «Если положить на кредитную карту больше долга, деньги не сгорят, их можно потратить, но перевод
 * с этой карты будет с комиссией. Условно твой доступный лимит временно вырастет на эту переплату,
 * и при тратах долга не будет до момента, пока не потратишь больше переплаты.»
 *
 * Поэтому здесь две разные величины:
 * - [freeLimit] это собственно кредит: сколько банк даёт в долг. Переплата в него не входит;
 * - [available] это сколько человек может потратить с карты: кредит плюс свои деньги на карте.
 *
 * Перевод с карты считается получением наличных (FIN-CARD-CASH): комиссия и проценты по ставке снятия
 * идут даже тогда, когда на карте лежит своя переплата.
 */
data class CardMoney(val debt: Kop, val own: Kop, val limit: Kop) {
    /** Сколько банк даёт в долг, лимит минус долг. На экране это «Доступно по картам» (`B-496`).
     * Переплата это не кредит, поэтому её здесь нет. */
    val freeLimit: Kop get() = Kop((limit.v - debt.v).coerceAtLeast(0L))

    /** Доступно к трате с карты: кредит плюс свои деньги. */
    val available: Kop get() = freeLimit + own

    /** Из доступного кредит: своя переплата кредитом не считается. */
    val credit: Kop get() = Kop(maxOf(0L, minOf(available.v, freeLimit.v)))

    /**
     * Долг и свои деньги в одном состоянии гасят друг друга: банк не держит одновременно долг и переплату.
     * Трата после переплаты сначала уменьшает свои деньги, а не создаёт долг (B-446).
     */
    fun netted(): CardMoney {
        val paid = minOf(own.v.coerceAtLeast(0L), debt.v)
        return CardMoney(debt = Kop(debt.v - paid), own = Kop(own.v - paid), limit = limit)
    }

    /**
     * Трата [amount] с карты: сначала уходят свои деньги, и только когда их не хватило, появляется долг.
     * Переплата не сгорает: она просто расходуется раньше кредита.
     */
    fun spend(amount: Kop): CardMoney {
        require(amount.v >= 0L) { "трата не бывает отрицательной: $amount" }
        val fromOwn = minOf(own.v.coerceAtLeast(0L), amount.v)
        return CardMoney(debt = Kop(debt.v + (amount.v - fromOwn)), own = Kop(own.v - fromOwn), limit = limit)
    }

    /**
     * Погашение [amount]: тело гасит долг до нуля, остаток становится своими деньгами на карте.
     * Излишек не теряется и не становится отрицательным долгом.
     */
    fun payoff(amount: Kop): CardMoney {
        require(amount.v >= 0L) { "погашение не бывает отрицательным: $amount" }
        val toDebt = minOf(debt.v, amount.v)
        return CardMoney(debt = Kop(debt.v - toDebt), own = Kop(own.v + (amount.v - toDebt)), limit = limit)
    }
}
