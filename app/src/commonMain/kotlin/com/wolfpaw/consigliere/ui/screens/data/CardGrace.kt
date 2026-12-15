package com.wolfpaw.consigliere.ui.screens.data

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.debt.CardRow
import com.wolfpaw.consigliere.ui.kit.rubText
import com.wolfpaw.consigliere.ui.screens.money.monthTitleGenitive

/**
 * Ближайший срок льготы по карте: до какого дня и сколько погасить, чтобы не платить проценты.
 *
 * Числа даёт график карты: в строке срока [CardRow.purchasePaid] это основной долг покупок,
 * погашенный в этот день. Именно он закрывает покупку внутри льготы, а в обязательства месяца
 * не входит: трата была в день покупки, второй раз план её не тратит (решение владельца 13.12, `B-535`).
 * Поэтому срок льготы не виден в обязательствах и его надо назвать отдельной строкой карточки.
 *
 * null значит, что погашать к сроку нечего: покупок под льготой впереди нет.
 */
internal fun graceDeadlineLine(rows: List<CardRow>, asOf: Date): String? {
    val next = rows
        .filter { it.date >= asOf && it.purchasePaid.v > 0L }
        .minByOrNull { it.date } ?: return null
    return "до " + next.date.d + " " + monthTitleGenitive(next.date.m) + " · " +
        rubText(next.purchasePaid) + "\u00A0₽"
}
