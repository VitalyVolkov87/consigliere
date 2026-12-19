package com.wolfpaw.consigliere.ui.screens.money

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.engine.MoneyView
import com.wolfpaw.consigliere.core.model.AccountId
import com.wolfpaw.consigliere.core.model.Op
import com.wolfpaw.consigliere.core.model.OpKind
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitButton
import com.wolfpaw.consigliere.ui.kit.KitLabel
import com.wolfpaw.consigliere.ui.kit.KitText
import com.wolfpaw.consigliere.ui.kit.KitType
import com.wolfpaw.consigliere.ui.kit.rubText

/** Закрытый месяц: итог, топ категорий и перевод остатка (решение владельца 17.12, `B-608`). */
internal data class MonthCategory(val name: String, val amount: Kop)

/** Что перевести на цель или в подушку: счёт-источник, счёт-получатель и сумма остатка. */
internal data class RestTransfer(val from: AccountId?, val to: AccountId, val amount: Kop)

/** Топ категорий трат закрытого месяца: сумма трат по категории, по убыванию. */
internal fun topMonthCategories(ops: List<Op>, ym: YearMonth, limit: Int = 3): List<MonthCategory> {
    if (limit <= 0) return emptyList()
    val totals = LinkedHashMap<String, Long>()
    ops.forEach { op ->
        if (op.kind != OpKind.SPEND || op.amount.v >= 0L || op.date.ym != ym) return@forEach
        val name = op.category.trim().ifBlank { "Без категории" }
        totals[name] = (totals[name] ?: 0L) + (-op.amount.v)
    }
    return totals.entries
        .sortedWith(compareByDescending<Map.Entry<String, Long>> { it.value }.thenBy { it.key })
        .take(limit)
        .map { MonthCategory(it.key, Kop(it.value)) }
}

internal fun monthSpentLine(now: MoneyView): String =
    "Потрачено " + rubText(now.spentMonth) + " из " + rubText(now.monthLife) + "\u00A0₽"

internal fun monthLeftLine(now: MoneyView): String =
    if (now.monthLeft.v < 0L) {
        "Перерасход " + rubText(Kop(-now.monthLeft.v)) + "\u00A0₽"
    } else {
        "Остаток " + rubText(now.monthLeft) + "\u00A0₽"
    }

/**
 * Правая карточка закрытого месяца вместо периода: итог «потрачено из», остаток или перерасход.
 * Нажатие разворачивает топ категорий и кнопку перевода остатка на цель или в подушку.
 */
@Composable
internal fun PastMonthSummary(
    now: MoneyView,
    canMoveRest: Boolean,
    onMoveRest: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var open by remember(now.ym) { mutableStateOf(false) }
    val cats = remember(now.ops, now.ym) { topMonthCategories(now.ops, now.ym) }
    Column(
        modifier
            .fillMaxWidth()
            .testTag("month-summary")
            .clickable { open = !open }
            .padding(start = 12.dp, top = 8.dp, bottom = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        KitText("Итог " + monthTitle(now.ym.m).lowercase(), color = Kit.Muted, size = KitType.Caption)
        KitText(monthSpentLine(now), color = Kit.Text, size = KitType.Label)
        KitText(
            monthLeftLine(now),
            color = if (now.monthLeft.v < 0L) Kit.Danger else Kit.Text,
            size = KitType.Label,
        )
        KitLabel(if (open) "Свернуть" else "Подробнее", Modifier.testTag("month-summary-toggle"))
        if (open) {
            cats.forEachIndexed { i, cat ->
                KitLabel(
                    cat.name + ": " + rubText(cat.amount) + "\u00A0₽",
                    Modifier.testTag("month-summary-cat-$i"),
                )
            }
            if (cats.isEmpty()) KitLabel("Трат с категориями нет.")
            if (canMoveRest && now.monthLeft.v > 0L) {
                KitButton(
                    "Перевести остаток",
                    Modifier.testTag("month-move-rest"),
                    description = "Перевести остаток месяца на цель или в подушку",
                    secondary = true,
                    fullWidth = true,
                ) { onMoveRest() }
            }
        }
    }
}
