package com.wolfpaw.consigliere.ui.screens.money

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.wolfpaw.consigliere.core.engine.Spendable
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitText
import com.wolfpaw.consigliere.ui.kit.KitType
import com.wolfpaw.consigliere.ui.kit.rubText

/**
 * Состав главного числа: свои, приходы и платежи до ближайшего прихода, карты отдельно.
 * Кредитный лимит в свободные траты не входит; перехват показывается только в исключении.
 */
@Composable
internal fun SpendableExplain(s: Spendable) {
    val until = dayMonth(s.until)
    MoneyRow("свои деньги", rubText(s.own) + "\u00A0₽", tag = "explain-now-own")
    if (s.cards.v > 0L) {
        MoneyRow(
            "доступно по картам",
            rubText(s.cards) + "\u00A0₽",
            tag = "explain-now-cards",
            caption = "в свободные траты не входит, только для перехвата",
        )
    }
    if (s.incomesBefore.v > 0L) {
        MoneyRow("придёт до $until", "+" + rubText(s.incomesBefore) + "\u00A0₽", tag = "explain-now-in", valueColor = Kit.Green)
    }
    if (s.payments.v > 0L) {
        MoneyRow("платежи до $until", "−" + rubText(s.payments) + "\u00A0₽", tag = "explain-now-out", valueColor = Kit.Warn)
    }
    if (s.dayIncome.v > 0L) {
        MoneyRow(
            "придёт $until",
            "+" + rubText(s.dayIncome) + "\u00A0₽",
            tag = "explain-now-day-in",
            valueColor = Kit.Green,
        )
    }
    if (s.dayPayments.v > 0L) {
        MoneyRow(
            "платежи $until",
            "−" + rubText(s.dayPayments) + "\u00A0₽",
            tag = "explain-now-day-out",
            caption = "покрываются приходом этого дня",
            valueColor = Kit.Warn,
        )
    }
    if (s.isShort) {
        MoneyRow("не хватает до $until", rubText(s.shortfall) + "\u00A0₽", tag = "explain-now-short", valueColor = Kit.Danger)
    }
    if ((s.isBorrowing || s.isShort) && s.lifeNeed.v > 0L) {
        MoneyRow(
            "на жизнь до $until по плану",
            rubText(s.lifeNeed) + "\u00A0₽",
            tag = "explain-now-life-need",
            valueColor = Kit.Warn,
        )
    }
    if (s.isBorrowing) {
        MoneyRow(
            "можно перехватить до $until",
            rubText(s.borrow) + "\u00A0₽",
            tag = "explain-now-borrow",
            valueColor = Kit.Warn,
        )
        s.repayBy?.let { repay ->
            MoneyRow("вернуть до " + dayMonth(repay), "из жирного периода", tag = "explain-now-repay", valueColor = Kit.Warn)
        }
    } else {
        MoneyRow(
            "можно потратить до $until",
            rubText(s.amount) + "\u00A0₽",
            tag = "explain-now-amount",
            valueColor = if (s.amount.v > 0L) Kit.Text else Kit.Muted,
        )
    }
    MoneyRow(
        "остаток периода по плану",
        rubText(s.planLeft) + "\u00A0₽",
        tag = "explain-now-plan-left",
    )
    KitText(
        "Платёж в день прихода покрывается приходом этого дня; если прихода меньше, разница уже " +
            "в платежах до прихода. Кредитный лимит в свободные траты не входит. Перехват с карты " +
            "разрешён только когда после обязательных платежей не осталось своих, с возвратом " +
            "в жирный период.",
        color = Kit.Muted,
        size = KitType.Small,
    )
}

/** Предупреждение о перехвате или нехватке: показывается только в исключительном случае. */
@Composable
internal fun SpendableWarning(s: Spendable) {
    val message = spendableWarningText(s) ?: return
    KitText(
        message,
        Modifier
            .fillMaxWidth()
            .background(Kit.Warn.copy(alpha = 0.13f), RoundedCornerShape(Kit.RadiusSmall))
            .padding(10.dp)
            .testTag("now-borrow-warning"),
        color = Kit.Warn,
        size = KitType.Label,
        lineHeight = KitType.NoteLine,
    )
}
