package com.wolfpaw.consigliere3.core.debt

import com.wolfpaw.consigliere3.core.Date
import com.wolfpaw.consigliere3.core.Kop
import com.wolfpaw.consigliere3.core.rateFor
import com.wolfpaw.consigliere3.core.model.Rate

/**
 * Погашение карты больше долга (решение владельца 25.11): деньги не сгорают. Тело гасит долг до нуля,
 * а остаток становится своими деньгами на карте ([CardMoney.own]), и потратить их можно с этой же карты.
 *
 * Долг берётся на дату платежа, а не на сегодня: платёж в будущем гасит то, что останется к тому дню,
 * а не то, что накопилось сейчас. Предел считается по расчётному графику карты
 * ([com.wolfpaw.consigliere3.core.engine.Engine.cardDebtOn]), второго расчёта здесь нет.
 *
 * Раньше сумма больше долга не принималась вовсе. Правило отменено: записывать можно, а лист карты
 * предупреждает, сколько останется своими деньгами.
 */

/** Подпись излишка: столько погашения ушло сверх долга и осталось на карте своими деньгами. */
const val CARD_PAY_SURPLUS_HINT = "Излишек останется своими деньгами на карте"

/**
 * Итог проверки суммы погашения: [debt] это расчётный долг на дату платежа, [surplus] это излишек
 * сверх долга, который станет своими деньгами карты. [over] значит «сумма больше долга».
 */
data class CardPayLimit(val debt: Kop, val over: Boolean, val surplus: Kop = Kop(0)) {
    /** Что подставить в поле ввода по кнопке «Закрыть весь долг»: ровно долг, без излишка. */
    val suggestion: Kop get() = debt
}

/**
 * Проверка суммы погашения карты. [debt] и [amount] в одной валюте: сумму вводят в валюте счёта,
 * с которого платят, поэтому долг сначала пересчитывают в неё ([cardDebtInCurrency]).
 * Сумма больше долга проходит, излишек показывает [surplus].
 */
fun cardPayLimit(debt: Kop, amount: Kop): CardPayLimit {
    val after = CardMoney(debt = debt, own = Kop(0), limit = Kop(0)).payoff(amount)
    return CardPayLimit(debt, over = after.own.v > 0L, surplus = after.own)
}

/**
 * Долг карты в валюте записи: долг живёт в валюте карты, а ввод идёт в валюте счёта-источника.
 * Курс берётся на день платежа. null значит, что у одной из валют курса нет: пересчитать нечем, и выдумывать
 * один к одному нельзя (FIN-RATE), поэтому проверка просто не срабатывает.
 */
fun cardDebtInCurrency(
    debt: Kop,
    cardCurrency: String,
    entryCurrency: String,
    rates: List<Rate>,
    on: Date,
): Kop? {
    val card = rateFor(rates, cardCurrency, on)
    val entry = rateFor(rates, entryCurrency, on)
    if (card.missing || entry.missing) return null
    return entry.minor(card.rub(debt.v))
}
