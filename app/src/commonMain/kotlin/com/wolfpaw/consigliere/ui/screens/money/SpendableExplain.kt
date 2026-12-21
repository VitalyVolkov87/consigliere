package com.wolfpaw.consigliere.ui.screens.money

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.engine.Spendable
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitQuietButton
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
    if (s.reserved.v > 0L) {
        MoneyRow(
            "занято на счетах",
            rubText(s.reserved) + "\u00A0₽",
            tag = "explain-now-reserved",
            caption = reservedCaption(s),
            valueColor = Kit.Warn,
        )
        MoneyRow(
            "свободно на счетах",
            rubText(s.freeOwn) + "\u00A0₽",
            tag = "explain-now-free-own",
        )
    }
    if (s.cards.v > 0L) {
        MoneyRow(
            "доступно по картам",
            rubText(s.cards) + "\u00A0₽",
            tag = "explain-now-cards",
            caption = "в свободные траты не входит, только для перехвата",
        )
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
        "Занято на счетах: деньги, которые нужны на платежи самого счёта впереди. Если счёту " +
            "не хватает, его остаток свободным не считается. Платёж в день прихода покрывается " +
            "приходом этого дня. Кредитный лимит в свободные траты не входит. Перехват с карты " +
            "разрешён только когда после обязательных платежей не осталось своих, с возвратом " +
            "в жирный период.",
        color = Kit.Muted,
        size = KitType.Small,
    )
}

/** «Сбер · копилка: 21 декабря 29 334 ₽, ...; не хватает 8 022,47 ₽ к 12 января». */
private fun reservedCaption(s: Spendable): String {
    val short = s.shortAccounts.firstOrNull() ?: return s.reservedNames.joinToString(", ")
    val steps = short.steps
        .filter { it.amount.v < 0L }
        .joinToString(", ") { dayMonth(it.date) + " " + rubText(Kop(-it.amount.v)) + "\u00A0₽" }
    return short.name + ": " + steps + "; не хватает " + rubText(short.missing) +
        "\u00A0₽ к " + dayMonth(short.date)
}

/** Предупреждение о перехвате или нехватке: показывается только в исключительном случае. */
@Composable
internal fun SpendableWarning(s: Spendable, onPlanRepay: (() -> Unit)? = null) {
    val message = spendableWarningText(s) ?: return
    Column(
        Modifier
            .fillMaxWidth()
            .background(Kit.Warn.copy(alpha = 0.13f), RoundedCornerShape(Kit.RadiusSmall))
            .padding(10.dp)
            .testTag("now-borrow-warning"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        KitText(
            message,
            color = Kit.Warn,
            size = KitType.Label,
            lineHeight = KitType.NoteLine,
        )
        val repay = s.repayBy
        if (s.isBorrowing && repay != null && onPlanRepay != null) {
            KitQuietButton(
                text = "Погасить долг карты на " + dayMonth(repay),
                modifier = Modifier.fillMaxWidth().testTag("now-plan-repay"),
                description = "Погасить долг карты на " + dayMonth(repay) + ". Откроется подтверждение",
                onClick = onPlanRepay,
            )
        }
    }
}
