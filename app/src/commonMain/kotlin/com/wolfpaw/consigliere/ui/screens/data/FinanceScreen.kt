package com.wolfpaw.consigliere.ui.screens.data

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.ui.AppState
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitCard
import com.wolfpaw.consigliere.ui.kit.KitLabel
import com.wolfpaw.consigliere.ui.kit.KitRow
import com.wolfpaw.consigliere.ui.kit.KitTitle
import com.wolfpaw.consigliere.ui.kit.rubText
import com.wolfpaw.consigliere.ui.screens.money.ExplainSheet
import com.wolfpaw.consigliere.ui.screens.money.dateText
import com.wolfpaw.consigliere.ui.screens.money.monthTitle
import com.wolfpaw.consigliere.ui.screens.money.titleCase

/** Знак и рубли с копейками для строк этого экрана: rubText уже ставит минус типографским знаком. */
private fun rub(k: Kop): String = rubText(k) + " ₽"

private fun monthLabel(ym: YearMonth): String = "${titleCase(monthTitle(ym.m))} ${ym.y}"

/**
 * Экран «Расчёт месяца»: подробный разбор того же числа, которое показывают «Деньги».
 *
 * Читает единственный [com.wolfpaw.consigliere.core.finance.FinanceSnapshot] из [AppState]:
 * предел месяца, расход по сверкам, покупки, занятое, остаток, конец месяца, сверки и цепочку
 * месяцев. Ничего не пересчитывает и в профиль не пишет. Заблокированный снимок показывает
 * причину и не показывает чисел.
 */
@Composable
fun FinanceScreen(state: AppState, onClose: () -> Unit) {
    val snapshot = state.financeSnapshot
    val model = remember(snapshot) { snapshot?.let(::financeScreenModel) }
    ExplainSheet("Расчёт месяца", onClose) {
        // ExplainSheet уже даёт прокрутку KitScreen. Вложенная verticalScroll падала на устройстве:
        // «Vertically scrollable component was measured with an infinity maximum height constraints».
        Column(
            Modifier.fillMaxWidth().testTag("finance-screen"),
            verticalArrangement = Arrangement.spacedBy(Kit.BlockGap),
        ) {
            KitLabel(
                "Расчёт по ТЗ 2.0 от 21 декабря 2026: предел месяца, расход по сверкам, доли и конец " +
                    "месяца. Экран читает один снимок расчёта на дату и ничего не пересчитывает.",
            )
            if (snapshot == null || model == null) {
                KitCard {
                    KitTitle("Расчёт месяца")
                    KitLabel(
                        "Расчёт неполный: в профиле есть данные, которых чистый расчёт пока не знает, " +
                            "или не хватает среза. Числа не показываются, пока причина не устранена.",
                    )
                    snapshot?.gaps?.forEach { gap ->
                        KitLabel(if (gap.detail.isNotBlank()) gap.detail else gap.code.name)
                    }
                }
                return@Column
            }
            KitCard {
                KitTitle(monthLabel(model.month))
                KitRow("Лимит свободных трат", Modifier.testTag("finance-cap"), value = rub(model.cap))
                KitRow("Учтено по сверкам", Modifier.testTag("finance-spent"), value = rub(model.spentByChecks))
                KitRow("Покупки в плане", Modifier.testTag("finance-buy"), value = rub(model.purchases))
                KitRow("Занято всего", Modifier.testTag("finance-used"), value = rub(model.used))
                if (model.over.v > 0L) {
                    KitRow("Превышение", Modifier.testTag("finance-over"), value = rub(model.over), valueColor = Kit.Danger)
                } else {
                    KitRow("Осталось", Modifier.testTag("finance-left"), value = rub(model.left))
                }
                KitRow("Конец месяца по плану", Modifier.testTag("finance-closing"), value = rub(model.closing))
                model.nextCap?.let { next ->
                    KitRow("Лимит следующего месяца", Modifier.testTag("finance-next-cap"), value = rub(next))
                }
                KitLabel(
                    "На начало месяца: ${rub(model.opening)}. Траты без плановых покупок: ${rub(model.spentOther)}. " +
                        "Расход без категории относится к месяцу среза, который его нашёл: он уже в сверках. " +
                        "Разницы прошлых месяцев уже сидят в остатке на начало.",
                )
            }
            KitCard {
                KitTitle("Сверки в календаре")
                if (model.checks.isEmpty()) {
                    KitLabel("Срезов, между которыми есть интервал, пока мало: расчёт идёт по календарю без поправок.")
                } else {
                    for (row in model.checks) {
                        KitRow(
                            "${dateText(row.date)}: движение ${rub(row.moves)}",
                            value = rub(row.diff),
                            valueColor = if (row.diff.v < 0L) Kit.Danger else Kit.Text,
                        )
                    }
                }
                KitLabel("Всего срезов: ${model.checks.size}. Это все интервалы, которые покрывает календарь расчёта.")
            }
            KitCard {
                KitTitle("Цепочка месяцев")
                for (row in model.chain) {
                    KitRow(
                        "${row.ym.m.toString().padStart(2, '0')}.${row.ym.y}",
                        value = "лимит ${rub(row.cap)}, конец ${rub(row.closing)}",
                    )
                }
                KitLabel(
                    "В следующих месяцах предполагается расходование всего предела месяца. " +
                        "Покупка занимает лимит своего месяца сразу, а деньги уходят по её дате.",
                )
            }
            KitLabel("Экран только читает снимок профиля и ничего не пересчитывает.")
        }
    }
}
