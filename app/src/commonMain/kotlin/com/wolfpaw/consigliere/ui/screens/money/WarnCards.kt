package com.wolfpaw.consigliere.ui.screens.money

import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.finance.FinanceUnbound
import com.wolfpaw.consigliere.core.model.AccountId
import com.wolfpaw.consigliere.ui.kit.rubText
import com.wolfpaw.consigliere.ui.screens.data.UNBOUND_TITLE
import com.wolfpaw.consigliere.ui.screens.data.unboundCountLine

/**
 * Дело месяца для ленты предупреждений (решение владельца 02.12, пункт 6, «сделай лентой»).
 *
 * Одна карточка это одно дело: у него есть причина, число и одно действие. Порядок карточек
 * по дате, ближайшая первой; у дел без даты (отложенное, записи без счёта, доход без привязки)
 * даты нет, и они идут после счетов.
 *
 * Правило «А» (ответ владельца 02.12): счёт, которому не хватает, но к которому не привязан доход,
 * не кричит о минусе. Минус там получается из половины данных: карта платит всё, а получает ничего.
 * Такой счёт просит привязать доход, и это одно действие.
 */
internal sealed interface WarnCard {
    val title: String
    val value: String
    val talk: String

    /** Не хватает на счёте, и доход к нему привязан: минус честный. */
    data class Short(val short: AccountShort) : WarnCard {
        override val title: String get() = "Не хватает на «" + short.name + "»"
        override val value: String get() = "−" + rubText(short.missing) + "\u00A0₽ к " + shortDay(short.date)
        override val talk: String get() = accountShortTitle(short)
    }

    /**
     * Платежи к счёту привязаны, а денег на него не приходит: ни дохода, ни переводов.
     *
     * Слова владельца 05.12 (`B-313`): «Почему именно доход не привязан. Может, на эту карту я не
     * получаю доход, но регулярно перевожу с других карт, чтобы вносить платежи». Поэтому дело
     * называется «платежи без прихода», а действие это перевод: счёт, на который регулярно
     * переводят, получает честную нехватку ([Short]), а не эту карточку.
     */
    data class NoIncome(val parts: List<Pair<AccountShort, Kop>>) : WarnCard {
        /** Имена счетов, на которые не приходит ни доход, ни перевод. */
        val names: List<String> get() = parts.map { it.first.name }
        val monthly: Kop get() = Kop(parts.sumOf { it.second.v })
        override val title: String
            get() = if (names.size == 1) "«" + names[0] + "»: платежи без прихода" else "Платежи без прихода"
        override val value: String
            get() = if (monthly.v > 0L) {
                (if (names.size == 1) "с него уходит " else "с них уходит ") + rubText(monthly) + " ₽ в месяц"
            } else {
                "на этот счёт не приходит ни доход, ни перевод"
            }
        override val talk: String
            get() = title + ". " + value + ". " + (if (parts.size == 1) "Настроить перевод" else "Настроить перевод по каждому счёту")
    }

    /** Отложенное в минусе: обязательные платежи и желаемое отложить больше, чем есть. */
    data class SetAside(val need: Kop) : WarnCard {
        override val title: String get() = "Отложить в минусе"
        override val value: String get() = "нужно отложить " + rubText(Kop(-need.v)) + "\u00A0₽"
        override val talk: String get() = "Отложенное в минусе. Показать расчёт"
    }

    /** Свободные траты месяца ниже минимального остатка на жизнь (решение владельца 18.12, B-614). */
    data class BelowMin(val item: BelowMinFree) : WarnCard {
        override val title: String get() = "Ниже минимума на жизнь"
        override val value: String
            get() = monthTitle(item.ym.m).lowercase() + ": " + rubText(item.life) + " ₽ при минимуме " +
                rubText(item.min) + " ₽"
        override val talk: String get() = title + ". " + value + ". Открыть"
    }

    /** Автоматический минимальный платёж карты ждёт согласия человека перед списанием. */
    data class CardMin(val item: CardMinConsent) : WarnCard {
        override val title: String get() = "Минимальный платёж «" + item.cardName + "»"
        override val value: String
            get() = "спишется автоматически " + rubText(item.payment.amount) + "\u00A0₽ " +
                dayMonth(item.payment.date) + ". Нужно согласие"
        override val talk: String get() = title + ". " + value + ". Открыть"
    }

    /** Кредитка: льготный период кончается, нужно внести долг к дате (B-610). */
    data class Grace(val due: CardGraceDue) : WarnCard {
        override val title: String get() = "Льготный период «" + due.name + "» кончается"
        override val value: String
            get() = "внести " + rubText(due.amount) + " ₽ к " + dayMonth(due.date) +
                ", чтобы не начислили проценты"
        override val talk: String get() = title + ". " + value
    }

    /** Записи без счёта: они не входят в остатки счетов. */
    data class Unbound(val info: FinanceUnbound) : WarnCard {
        override val title: String get() = UNBOUND_TITLE
        override val value: String get() = unboundCountLine(info.count)
        override val talk: String get() = UNBOUND_TITLE + ". " + value + ". Привязать"
    }
}

/**
 * Дела месяца в порядке ленты: счета с нехваткой по дате, затем счета без привязанного дохода,
 * затем отложенное, затем записи без счёта.
 *
 * [fundedAccounts] это счета, которым план приносит деньги: доход или перевод ([Engine.fundedAccounts]).
 * Счёт вне этого множества получает карточку «платежи без прихода» вместо минуса.
 * [payByAccount] это обязательные платежи месяца по счетам: число для такой карточки.
 * [ownMoney] это свои деньги на сегодня ([MoneyView.ownMoney]): ими решается, попадёт ли
 * отложенное в ленту. Минус, который они покрывают, делом не считается (`B-527`).
 */
internal fun warnCards(
    setAside: Kop,
    ownMoney: Kop,
    shorts: List<AccountShort>,
    fundedAccounts: Set<AccountId>,
    payByAccount: Map<AccountId, Kop>,
    unbound: FinanceUnbound,
    belowMin: List<BelowMinFree> = emptyList(),
    grace: List<CardGraceDue> = emptyList(),
    cardConsents: List<CardMinConsent> = emptyList(),
): List<WarnCard> = buildList {
    shorts.filter { it.account in fundedAccounts }
        .sortedBy { it.date.y * 10000 + it.date.m * 100 + it.date.d }
        .forEach { add(WarnCard.Short(it)) }
    belowMin.firstOrNull()?.let { add(WarnCard.BelowMin(it)) }
    // Каждая кредитка с кончающейся льготой получает свою карточку, а не только первая (B-641).
    grace.forEach { add(WarnCard.Grace(it)) }
    // Согласие на автоматический минимальный платёж: карточка стоит в том же блоке предупреждений.
    cardConsents.forEach { add(WarnCard.CardMin(it)) }
    if (setAsideWarns(setAside, ownMoney)) add(WarnCard.SetAside(setAside))
    if (!unbound.empty) add(WarnCard.Unbound(unbound))
    // Ответ владельца 05.12, пункт 6В: платежи без прихода стоят в ленте предупреждений последними,
    // а не первой карточкой главного. Срочное дело месяца важнее напоминания о переводе.
    val unfunded = shorts.filter { it.account !in fundedAccounts }
    if (unfunded.isNotEmpty()) {
        add(
            WarnCard.NoIncome(
                // Каждый счёт со своим месячным платежом и своей кнопкой: одно действие
                // не может настроить перевод сразу на несколько счетов (слова владельца 10.12).
                parts = unfunded.map { it to (payByAccount[it.account] ?: Kop(0)) },
            ),
        )
    }
}

/** Предупреждение о льготе относится к сегодняшнему дню и показывается только в текущем месяце (B-646). */
internal fun graceShownFor(viewYm: YearMonth, todayYm: YearMonth): Boolean = viewYm == todayYm
