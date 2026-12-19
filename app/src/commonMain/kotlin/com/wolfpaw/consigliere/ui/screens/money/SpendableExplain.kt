package com.wolfpaw.consigliere.ui.screens.money

import androidx.compose.runtime.Composable
import com.wolfpaw.consigliere.core.engine.Spendable
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitText
import com.wolfpaw.consigliere.ui.kit.KitType
import com.wolfpaw.consigliere.ui.kit.rubText

/**
 * Состав главного числа: свои, карты, приходы и платежи до ближайшего прихода. Это тот же
 * расчёт, что показывает карточка; второй формулы здесь нет.
 */
@Composable
internal fun SpendableExplain(s: Spendable) {
    val until = dayMonth(s.until)
    MoneyRow("свои деньги", rubText(s.own) + "\u00A0₽", tag = "explain-now-own")
    if (s.cards.v > 0L) {
        MoneyRow("доступно по картам", rubText(s.cards) + "\u00A0₽", tag = "explain-now-cards")
    }
    if (s.incomesBefore.v > 0L) {
        MoneyRow("придёт до $until", "+" + rubText(s.incomesBefore) + "\u00A0₽", tag = "explain-now-in", valueColor = Kit.Green)
    }
    if (s.payments.v > 0L) {
        MoneyRow("платежи до $until", "−" + rubText(s.payments) + "\u00A0₽", tag = "explain-now-out", valueColor = Kit.Warn)
    }
    if (s.isShort) {
        MoneyRow("не хватает до $until", rubText(s.shortfall) + "\u00A0₽", tag = "explain-now-short", valueColor = Kit.Danger)
    }
    MoneyRow(
        "можно потратить до $until",
        rubText(s.amount) + "\u00A0₽",
        tag = "explain-now-amount",
        valueColor = if (s.amount.v > 0L) Kit.Text else Kit.Muted,
    )
    MoneyRow(
        "остаток периода по плану",
        rubText(s.planLeft) + "\u00A0₽",
        tag = "explain-now-plan-left",
    )
    MoneyRow(
        "доступно по плану и картам",
        rubText(s.budgetLeft) + "\u00A0₽",
        tag = "explain-now-budget",
    )
    KitText(
        "Платёж в день прихода входит в расходы, а сам приход в этот день ещё не считается: " +
            "до него деньги должны покрывать этот платёж. Плановая жизнь не вычитается, " +
            "но остаток периода ограничивает сумму сверху.",
        color = Kit.Muted,
        size = KitType.Small,
    )
}
