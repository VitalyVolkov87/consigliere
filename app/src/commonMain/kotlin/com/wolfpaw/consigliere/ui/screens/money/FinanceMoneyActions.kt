package com.wolfpaw.consigliere.ui.screens.money

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.finance.FinanceCreditUnknown
import com.wolfpaw.consigliere.core.finance.FinanceDispatchResult
import com.wolfpaw.consigliere.core.finance.FinanceOptionStatus
import com.wolfpaw.consigliere.core.finance.FinanceTransferOption

/** Устойчивый ключ карточки пополнения: один счёт и один день дают одну карточку. */
internal fun financeTopUpId(short: AccountShort): String =
    "topup:" + short.account.v + ":" + short.date.epochDay

/**
 * Карточки «Что сделать» для нехватки на счёте по текущему плану.
 *
 * Деньги и дата уже посчитаны движком в [AccountShort]: экран не складывает и не округляет.
 * Если перевод возможен, [AccountShort.from] и [AccountShort.fromName] называют донора; если
 * запаса нет, карточка предупреждает и показывает, сколько свободно на других счетах.
 */
internal fun financeShortActionCards(shorts: List<AccountShort>): List<FinanceActionCard> =
    shorts.filter { it.missing.v > 0L }.map { short ->
        val donor = short.fromName
        FinanceActionCard(
            id = financeTopUpId(short),
            kind = FinanceActionKind.TOP_UP,
            title = short.name,
            amountText = rubAmount(short.missing),
            dateText = "к " + dateText(short.date),
            detailText = if (donor != null) {
                "Перевести с «" + donor + "»"
            } else {
                "Свободно на других счетах: " + rubAmount(short.fromSpare)
            },
            tone = if (donor != null) FinanceActionTone.ATTENTION else FinanceActionTone.DANGER,
        )
    }

/** Ключ карточки нового перевода диспетчера: он же ключ варианта, а не номер строки в списке. */
internal fun financeDispatchCardId(option: FinanceTransferOption): String =
    "dispatch:" + (option.transferId?.value ?: (option.recipientId.value + ":" + option.date.epochDay))

/**
 * Карточки пополнения из результата [FinanceDispatchResult]. Показывает только новые переводы
 * (SCHEDULE): уже запланированный перенос это не новая карточка, а предложение изменить старую.
 * Сумма, даты, донор и причина уже посчитаны диспетчером; экран их не пересчитывает.
 */
internal fun financeDispatchTopUpCards(
    result: FinanceDispatchResult,
    accountNames: Map<String, String>,
): List<FinanceActionCard> = result.options
    .filter {
        it.status == FinanceOptionStatus.SCHEDULE && it.donorId != null &&
            it.donorId != it.recipientId && it.amountNow.v > 0L
    }
    .map { option ->
        val recipient = accountNames[option.recipientId.value] ?: option.recipientId.value
        val donor = option.donorId?.value?.let { accountNames[it] ?: it }.orEmpty()
        FinanceActionCard(
            id = financeDispatchCardId(option),
            kind = FinanceActionKind.TOP_UP,
            title = recipient,
            amountText = rubAmount(option.amountNow),
            dateText = "к " + dateText(option.deadline),
            detailText = "Перевести с «" + donor + "». " + option.reason,
            tone = FinanceActionTone.ATTENTION,
        )
    }

/** Найти вариант диспетчера, из которого построена карточка: только он открывает лист. */
internal fun financeDispatchOptionFor(result: FinanceDispatchResult, card: FinanceActionCard): FinanceTransferOption? =
    result.options.firstOrNull {
        it.status == FinanceOptionStatus.SCHEDULE && it.donorId != null && financeDispatchCardId(it) == card.id
    }

/**
 * Строка календарной доступности 0.9 для карточки «Свободные деньги» (ТЗ 2.0, 7.4 п.5).
 *
 * Числа, дата и признак «после поступления» уже посчитаны движком в [MoneyView]. Текст только
 * печатает их: ничего не складывает, не вычитает и не округляет. null значит, что доступность
 * для этого месяца не считается (прошлый или будущий месяц, старый расчёт, нет данных):
 * строку на экране тогда не показываем, чтобы не выдавать ноль за ответ.
 */
internal fun financeAvailabilityText(view: MoneyView): String? {
    if (!view.financeAvailabilityKnown) return null
    return financeAvailabilityText(
        now = view.financeAvailableNow,
        later = view.financeAvailableLater,
        firstDate = view.financeFirstAvailableDate,
        afterIncome = view.financeFirstAvailableAfterIncome,
        shortfall = view.financeGuideShortfall,
    )
}

/** Та же строка из готовых полей MoneyView: одна формулировка для всех состояний доступности. */
internal fun financeAvailabilityText(
    now: Kop,
    later: Kop,
    firstDate: Date?,
    afterIncome: Boolean,
    shortfall: Kop,
): String {
    val head = "Дополнительно доступно сейчас: " + rubAmount(now)
    val tail = if (later.v > 0L && firstDate != null) {
        if (afterIncome) {
            ". После поступления " + dateText(firstDate) + " станет доступно ещё " + rubAmount(later)
        } else {
            ". " + dateText(firstDate) + " станет доступно ещё " + rubAmount(later)
        }
    } else {
        ""
    }
    val lack = if (shortfall.v > 0L) ". Ориентиру не хватает " + rubAmount(shortfall) else ""
    return head + tail + lack
}

/**
 * Строка книги 0.9 про доступное по картам для блока сумм «Денег» (волна 397).
 *
 * Печатает только готовые поля MoneyView: сама ничего не складывает и не пересчитывает.
 * null значит, что снимка FinanceCredit в этом месяце нет (старый расчёт, прошлый или будущий месяц,
 * нет кредитных карт): строку тогда не показываем. Известная сумма называется суммой. Unknown
 * остаётся предупреждением: ноль не показывается вместо неизвестного и льгота не обещается.
 */
internal fun financeCreditText(view: MoneyView): String? {
    if (!view.financeCreditChecked) return null
    if (view.financeCreditCards.isEmpty()) return null
    val available = view.financeCreditAvailable ?: return null
    val amount = available.amount
    if (amount != null) return CARD_AVAILABLE_LABEL + " с учётом состава долга: " + rubAmount(amount)
    return CARD_AVAILABLE_LABEL + " не рассчитано: " + financeCreditUnknownText(available.unknown) +
        ". Сумма выше: прежняя оценка по лимиту и долгу."
}

/** Причина unknown словами человека: одна для всех экранов, без обещаний сроков и сумм. */
internal fun financeCreditUnknownText(unknown: FinanceCreditUnknown?): String = when (unknown) {
    FinanceCreditUnknown.NO_TERMS -> "не заполнены условия карты"
    FinanceCreditUnknown.GROUPS_UNKNOWN -> "неизвестен состав долга карты"
    FinanceCreditUnknown.GRACE_DUE_UNKNOWN -> "неизвестен срок льготы"
    FinanceCreditUnknown.GRACE_RULE_UNKNOWN -> "неизвестно правило процентов после срока льготы"
    FinanceCreditUnknown.GRACE_LOST -> "срок льготы уже прошёл"
    FinanceCreditUnknown.STATEMENT_UNKNOWN -> "нужна выписка по карте"
    null -> "причина не названа"
}
