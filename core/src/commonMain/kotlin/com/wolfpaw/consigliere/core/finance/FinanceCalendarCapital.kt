package com.wolfpaw.consigliere.core.finance

import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.toRub

/*
 * Валютный и капитальный срез единого календаря 0.9 (ТЗ 2.0, §6.3, G05).
 *
 * Сумма в валюте хранит свой курс операции: новый курс её не переписывает. Оценка капитала идёт
 * по курсу на дату. Покупка переводит деньги в актив, комиссия уменьшает капитал, переоценка
 * не становится доходом, продажа отделяет возвращённое тело от прибыли. Вкладные проценты,
 * доступность по дате и учёт валютных остатков без курса ещё не здесь.
 */

/** Сумма в валюте [minor] мелких единиц и курс операции [ppm]. Историческая запись неизменна. */
data class FinanceCalendarCurrency(val minor: Long, val currency: String, val ppm: Long) {
    val rub: Kop? get() = toRub(minor, currency, ppm)

    /** Оценка той же суммы по другому курсу: это переоценка, а не новый доход. */
    fun rubAt(ratePpm: Long): Kop? = toRub(minor, currency, ratePpm)
}

/** Актив: количество в мелких единицах валюты, курс оценки и учётная стоимость [book]. */
data class FinanceCalendarAsset(
    val id: String,
    val unitsMinor: Long,
    val currency: String,
    val ratePpm: Long,
    val book: Kop,
) {
    val label: String get() = id
    fun value(): Kop? = toRub(unitsMinor, currency, ratePpm)
}

/**
 * Деньги, активы и накопленные доход с расходом. Чистый капитал это деньги плюс активы:
 * вложение и счёт хранения не считаются дважды. [incomplete] значит, что хотя бы одну оценку
 * не удалось получить и общий итог неполон.
 */
data class FinanceCalendarPortfolio(
    val cash: Kop,
    val assets: List<FinanceCalendarAsset> = emptyList(),
    val income: Kop = Kop(0),
    val expenses: Kop = Kop(0),
) {
    val assetsValue: Kop get() = Kop(assets.sumOf { (it.value() ?: Kop(0)).v })
    val incomplete: Boolean get() = assets.any { it.value() == null }
    val net: Kop get() = cash + assetsValue
}

/** Что операция сделала с капиталом: деньги, активы, доход, расход и возвращённое тело. */
data class FinanceCalendarTrade(
    val portfolio: FinanceCalendarPortfolio,
    val cashDelta: Kop,
    val assetDelta: Kop,
    val income: Kop = Kop(0),
    val expense: Kop = Kop(0),
    val returned: Kop = Kop(0),
    val gain: Kop = Kop(0),
    val loss: Kop = Kop(0),
)

object FinanceCalendarCapital {
    /** Покупка актива: деньги уходят в актив, комиссия уменьшает капитал, дохода нет. */
    fun buy(portfolio: FinanceCalendarPortfolio, asset: FinanceCalendarAsset, price: Kop, fee: Kop = Kop(0)): FinanceCalendarTrade {
        require(price.v >= 0L && fee.v >= 0L) { "цена и комиссия не могут быть отрицательными" }
        require(price.v + fee.v <= portfolio.cash.v) { "покупка больше доступных денег" }
        val bought = asset.copy(book = price)
        val next = portfolio.copy(
            cash = portfolio.cash - price - fee,
            assets = portfolio.assets + bought,
            expenses = portfolio.expenses + fee,
        )
        return FinanceCalendarTrade(
            portfolio = next,
            cashDelta = -(price + fee),
            assetDelta = price,
            expense = fee,
        )
    }

    /** Переоценка по новому курсу: меняется стоимость актива и капитал, но не доход и не расход. */
    fun revalue(portfolio: FinanceCalendarPortfolio, assetId: String, ratePpm: Long): FinanceCalendarTrade {
        val asset = portfolio.assets.firstOrNull { it.id == assetId } ?: error("нет актива $assetId")
        val before = asset.value() ?: error("оценка актива $assetId не помещается")
        val changed = asset.copy(ratePpm = ratePpm)
        val after = changed.value() ?: error("оценка актива $assetId не помещается")
        val next = portfolio.copy(assets = portfolio.assets.map { if (it.id == assetId) changed else it })
        return FinanceCalendarTrade(
            portfolio = next,
            cashDelta = Kop(0),
            assetDelta = after - before,
        )
    }

    /**
     * Продажа актива: деньги возвращаются на счёт, тело возвращается отдельно от прибыли
     * ([returned], [gain], [loss]). Капитал меняется на proceeds минус учётную стоимость.
     */
    fun sell(portfolio: FinanceCalendarPortfolio, assetId: String, proceeds: Kop): FinanceCalendarTrade {
        require(proceeds.v >= 0L) { "выручка не может быть отрицательной" }
        val asset = portfolio.assets.firstOrNull { it.id == assetId } ?: error("нет актива $assetId")
        val book = asset.book.v
        val returned = minOf(proceeds.v, book)
        val gain = maxOf(0L, proceeds.v - book)
        val loss = maxOf(0L, book - proceeds.v)
        val next = portfolio.copy(
            cash = portfolio.cash + proceeds,
            assets = portfolio.assets.filter { it.id != assetId },
            income = portfolio.income + Kop(gain),
            expenses = portfolio.expenses + Kop(loss),
        )
        return FinanceCalendarTrade(
            portfolio = next,
            cashDelta = proceeds,
            assetDelta = -asset.book,
            income = Kop(gain),
            expense = Kop(loss),
            returned = Kop(returned),
            gain = Kop(gain),
            loss = Kop(loss),
        )
    }
}
