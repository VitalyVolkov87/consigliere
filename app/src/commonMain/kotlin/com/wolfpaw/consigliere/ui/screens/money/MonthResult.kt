package com.wolfpaw.consigliere.ui.screens.money

import com.wolfpaw.consigliere.ui.kit.KitRow
import com.wolfpaw.consigliere.core.finance.FinancePeriodSpend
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
import com.wolfpaw.consigliere.core.model.AccountId
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitButton
import com.wolfpaw.consigliere.ui.kit.KitLabel
import com.wolfpaw.consigliere.ui.kit.KitText
import com.wolfpaw.consigliere.ui.kit.KitType
import com.wolfpaw.consigliere.ui.kit.rubText

/** Что перевести на накопления: счёт-источник, счёт-получатель и сумма остатка. */
internal data class RestTransfer(val from: AccountId?, val to: AccountId, val amount: Kop)

/** Одинаковые курсы, возвраты и порядок категорий в сводке и в подробном отчёте. */
internal fun topMonthCategories(report: FinancePeriodSpend, limit: Int = 3) =
    report.rows.filter { it.amount.v > 0L }.take(limit.coerceAtLeast(0))

@Composable
internal fun PastMonthSummary(
    now: MoneyView,
    canMoveRest: Boolean,
    onMoveRest: () -> Unit,
    report: FinancePeriodSpend,
    modifier: Modifier = Modifier,
) {
    var open by remember(now.ym) { mutableStateOf(false) }
    val cats = remember(report) { topMonthCategories(report) }
    Column(
        modifier
            .fillMaxWidth()
            .testTag("month-summary")
            .padding(horizontal = Kit.Space16, vertical = Kit.Space8),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        val returns = report.total.v < 0L
        KitRow(if (returns) "Возвраты сверх покупок за месяц" else "Покупки за месяц",
            Modifier.testTag("month-summary-toggle"), value = rubAmount(if (returns) -report.total else report.total),
            expanded = open, onClick = { open = !open })
        if (open) {
            if (report.refunded.v > 0L) {
                KitRow("До возвратов", value = rubAmount(report.spent))
                KitRow("Возвраты", value = rubAmount(report.refunded))
            }
            if (cats.isNotEmpty()) KitLabel("Крупнейшие категории за месяц")
            cats.forEachIndexed { i, cat ->
                KitLabel(
                    cat.name + ": " + rubText(cat.amount) + "\u00A0₽",
                    Modifier.testTag("month-summary-cat-$i"),
                )
            }
            if (report.spent.v == 0L) KitLabel("За месяц покупок нет.")
            if (canMoveRest && now.monthLeft.v > 0L) {
                KitButton(
                    "На накопления",
                    Modifier.testTag("month-move-rest"),
                    description = "Перевести остаток месяца на счёт накоплений",
                    secondary = true,
                    fullWidth = true,
                ) { onMoveRest() }
            }
        }
    }
}
