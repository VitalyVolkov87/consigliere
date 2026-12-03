package com.wolfpaw.consigliere3.ui.screens.money

import com.wolfpaw.consigliere3.core.Kop
import com.wolfpaw.consigliere3.core.engine.AccountShort
import com.wolfpaw.consigliere3.core.engine.Unbound as EngineUnbound
import com.wolfpaw.consigliere3.core.model.AccountId
import com.wolfpaw.consigliere3.ui.kit.rubText
import com.wolfpaw.consigliere3.ui.screens.data.UNBOUND_TITLE
import com.wolfpaw.consigliere3.ui.screens.data.unboundCountLine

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

    /** Платежи к счёту привязаны, а доход нет: сравнение не с чем, просим привязать доход. */
    data class NoIncome(val parts: List<Pair<String, Kop>>) : WarnCard {
        /** Имена счетов, к которым не привязан доход. */
        val names: List<String> get() = parts.map { it.first }
        val monthly: Kop get() = Kop(parts.sumOf { it.second.v })
        override val title: String
            get() = if (names.size == 1) "«" + names[0] + "»: доход не привязан" else "Доход не привязан к счетам"
        override val value: String
            get() = if (monthly.v > 0L) {
                (if (names.size == 1) "с него уходит " else "с них уходит ") + rubText(monthly) + " ₽ в месяц"
            } else {
                "доход не привязан ни к какому счёту"
            }
        override val talk: String get() = title + ". " + value + ". Привязать доход"
    }

    /** Отложенное в минусе: обязательные платежи и желаемое отложить больше, чем есть. */
    data class SetAside(val need: Kop) : WarnCard {
        override val title: String get() = "Отложить в минусе"
        override val value: String get() = "нужно отложить " + rubText(Kop(-need.v)) + "\u00A0₽"
        override val talk: String get() = "Отложенное в минусе. Показать расчёт"
    }

    /** Записи без счёта: они не входят в остатки счетов. */
    data class Unbound(val info: EngineUnbound) : WarnCard {
        override val title: String get() = UNBOUND_TITLE
        override val value: String get() = unboundCountLine(info.count)
        override val talk: String get() = UNBOUND_TITLE + ". " + value + ". Привязать"
    }
}

/**
 * Дела месяца в порядке ленты: счета с нехваткой по дате, затем счета без привязанного дохода,
 * затем отложенное, затем записи без счёта.
 *
 * [incomeAccounts] это счета, которым план приносит доход ([Engine.incomeAccounts]). Счёт вне этого
 * множества получает карточку «доход не привязан» вместо минуса.
 * [payByAccount] это обязательные платежи месяца по счетам: число для такой карточки.
 */
internal fun warnCards(
    setAside: Kop,
    shorts: List<AccountShort>,
    incomeAccounts: Set<AccountId>,
    payByAccount: Map<AccountId, Kop>,
    unbound: EngineUnbound,
): List<WarnCard> = buildList {
    shorts.filter { it.account in incomeAccounts }
        .sortedBy { it.date.y * 10000 + it.date.m * 100 + it.date.d }
        .forEach { add(WarnCard.Short(it)) }
    val withoutIncome = shorts.filter { it.account !in incomeAccounts }
    if (withoutIncome.isNotEmpty()) {
        add(
            WarnCard.NoIncome(
                withoutIncome.map { it.name to (payByAccount[it.account] ?: Kop(0)) },
            ),
        )
    }
    if (setAsideWarns(setAside)) add(WarnCard.SetAside(setAside))
    if (!unbound.empty) add(WarnCard.Unbound(unbound))
}
