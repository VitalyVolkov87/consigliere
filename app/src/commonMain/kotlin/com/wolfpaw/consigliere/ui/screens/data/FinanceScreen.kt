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
            if (snapshot == null || model == null) {
                KitCard {
                    KitTitle("Расчёт месяца")
                    KitLabel("Не удалось определить остаток. На вкладке «Деньги» можно проверить данные и открыть нужный счёт.")
                }
                return@Column
            }
            com.wolfpaw.consigliere.ui.kit.OverviewPanel(
                (if (model.over.v > 0) "Перерасход" else "Осталось на жизнь") + " · " + monthLabel(model.month),
                rub(if (model.over.v > 0) model.over else model.left),
                "Бюджет " + rub(model.cap) + " · учтено " + rub(model.used),
                negative = model.over.v > 0,
            )
            KitCard {
                KitTitle("Как получился остаток")
                KitRow("Выделено на месяц", Modifier.testTag("finance-cap"), value = rub(model.cap))
                KitRow("Учтено", Modifier.testTag("finance-used"), value = rub(model.used))
                if (model.over.v > 0L) {
                    KitRow("Сверх бюджета", Modifier.testTag("finance-over"), value = rub(model.over), valueColor = Kit.Danger)
                } else {
                    KitRow("Осталось", Modifier.testTag("finance-left"), value = rub(model.left))
                }
                if (model.spentByChecks.v > 0) KitRow("Расходы по сверкам", Modifier.testTag("finance-spent"),
                    value = rub(model.spentByChecks))
                if (model.purchases.v > 0) KitRow("Покупки в плане", Modifier.testTag("finance-buy"),
                    value = rub(model.purchases))
                KitLabel("Покупки и расходы по сверкам уже учтены в бюджете. Повторно вычитать их не нужно.")
            }
            KitCard {
                KitTitle("Остаток на счетах")
                KitRow("На начало месяца", value = rub(model.opening))
                KitRow("На конец по плану", Modifier.testTag("finance-closing"), value = rub(model.closing))
                model.nextCap?.let { next ->
                    KitRow("Бюджет следующего месяца", Modifier.testTag("finance-next-cap"), value = rub(next))
                }
                KitLabel("Остаток перейдёт в следующий месяц. Часть этих денег нужна для будущих платежей.")
            }
            com.wolfpaw.consigliere.ui.kit.RevealSection("Последние сверки", "finance-checks") {
                if (model.checks.isEmpty()) KitLabel("Когда появятся две сверки, здесь будет разница между планом и фактом.")
                else {
                    KitLabel("Минус означает, что фактический остаток меньше расчётного. Плюс означает, что денег больше.")
                    for (row in model.checks.sortedByDescending { it.date }.take(12)) {
                        KitRow(dateText(row.date),
                            value = (if (row.diff.v > 0) "+" else "") + rub(row.diff),
                            valueColor = if (row.diff.v < 0L) Kit.Warn else Kit.Text)
                    }
                }
            }
            com.wolfpaw.consigliere.ui.kit.RevealSection("Прогноз по месяцам", "finance-months") {
                for (row in model.chain) {
                    KitRow(monthLabel(row.ym),
                        value = "На жизнь " + rub(row.cap) + " · на конец " + rub(row.closing), wide = true)
                }
            }
        }
    }
}
