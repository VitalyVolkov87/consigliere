package com.wolfpaw.consigliere.ui.screens.data

import com.wolfpaw.consigliere.core.finance.FinanceCardGraceDue
import com.wolfpaw.consigliere.core.model.AccountId
import com.wolfpaw.consigliere.ui.kit.rubText
import com.wolfpaw.consigliere.ui.screens.money.monthTitleGenitive

/**
 * Ближайший срок льготы по карте: до какого дня и сколько погасить, чтобы не платить проценты.
 *
 * Числа даёт снимок: [FinanceCardGraceDue] это срок, остаток тела льготных покупок и сколько
 * дней до него осталось. Срок льготы в обязательства месяца не входит: трата была в день
 * покупки, второй раз план её не тратит (решение владельца 13.12, `B-535`). Поэтому срок
 * льготы не виден в обязательствах и его надо назвать отдельной строкой карточки.
 *
 * Список снимка [com.wolfpaw.consigliere.core.finance.FinanceSnapshot.cardGraceDeadlines] хранит
 * все будущие сроки с остатком тела, а не только окно предупреждения в 14 дней. [cardId] сужает
 * выборку до одной карты; null значит, что погашать к сроку нечего.
 */
internal fun graceDeadlineLine(dues: List<FinanceCardGraceDue>, cardId: AccountId? = null): String? {
    val next = dues
        .filter { cardId == null || it.id == cardId }
        .minByOrNull { it.date } ?: return null
    return "до " + next.date.d + " " + monthTitleGenitive(next.date.m) + " · " +
        rubText(next.amount) + "\u00A0₽"
}
