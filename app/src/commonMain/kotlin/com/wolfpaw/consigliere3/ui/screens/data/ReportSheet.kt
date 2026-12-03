package com.wolfpaw.consigliere3.ui.screens.data

import com.wolfpaw.consigliere3.ui.kit.KitType
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wolfpaw.consigliere3.core.Kop
import com.wolfpaw.consigliere3.core.imports.OpsCsv
import com.wolfpaw.consigliere3.core.rubEquivalent
import com.wolfpaw.consigliere3.core.model.Op
import com.wolfpaw.consigliere3.core.model.OpKind
import com.wolfpaw.consigliere3.ui.AppState
import com.wolfpaw.consigliere3.ui.kit.Kit
import com.wolfpaw.consigliere3.ui.kit.KitButton
import com.wolfpaw.consigliere3.ui.kit.KitCard
import com.wolfpaw.consigliere3.ui.kit.KitLabel
import com.wolfpaw.consigliere3.ui.kit.KitTitle
import com.wolfpaw.consigliere3.ui.kit.rubText
import com.wolfpaw.consigliere3.ui.screens.money.ExplainSheet
import com.wolfpaw.consigliere3.ui.screens.money.monthTitle

/**
 * Отчёт за год: доходы, обязательные платежи, жизнь и крупные траты по месяцам и итогом.
 *
 * Считает тот же план, что и экраны «Деньги» и «План»: второго расчёта нет. Категории показываются
 * отдельным блоком по записям человека: сколько записано и сколько осталось «Без категории».
 * Никаких советов и оценок «хорошо или плохо»: только числа и подписи.
 */
@Composable
fun ReportSheet(state: AppState, onClose: () -> Unit) {
    val engine = state.engine ?: return
    val profile = state.profile ?: return
    var year by remember { mutableStateOf(state.asOf.y) }
    var statement by remember { mutableStateOf(false) }

    ExplainSheet("Отчёт за год", onClose) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Kit.BlockGap)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "‹",
                    Modifier.clickable { year -= 1 }.padding(8.dp).testTag("report-prev"),
                    color = Kit.Accent,
                    fontSize = 20.sp,
                )
                Text(year.toString(), color = Kit.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    "›",
                    Modifier.clickable { year += 1 }.padding(8.dp).testTag("report-next"),
                    color = Kit.Accent,
                    fontSize = 20.sp,
                )
            }

            val months = engine.plan.filter { it.ym.y == year }
            if (months.isEmpty()) {
                KitLabel("За этот год плана нет")
                return@ExplainSheet
            }

            var totalIncome = 0L
            var totalObligations = 0L
            var totalLife = 0L
            var totalBig = 0L
            months.forEach { m ->
                totalIncome += m.incomeSum.v
                totalObligations += m.obligationSum.v
                totalLife += m.level.v
                // Крупные траты и досрочки уже входят в обязательства месяца: отдельно только показываем.
                totalBig += bigOf(engine, m.ym)
            }

            KitCard {
                KitTitle("Итог за " + year)
                Line("Доходы", money(Kop(totalIncome)), "report-income")
                Line("Обязательные платежи и кредиты", money(Kop(totalObligations)), "report-obligations")
                Line("Крупные траты и досрочки", money(Kop(totalBig)), "report-big")
                Line("Жизнь", money(Kop(totalLife)), "report-life")
            }

            KitCard {
                KitTitle("По месяцам")
                months.forEach { m ->
                    // Месяц и его строки на разных строках: на узком экране они иначе слипаются.
                    Column(Modifier.fillMaxWidth().padding(vertical = 3.dp).testTag("report-month-" + m.ym.m)) {
                        Text(monthTitle(m.ym.m), color = Kit.Muted, fontSize = KitType.Small.sp)
                        Text(
                            "пришло " + rubText(m.incomeSum) + ", ушло " + rubText(Kop(m.obligationSum.v + m.level.v)) +
                                ", остаток " + rubText(m.moneyEnd),
                            color = Kit.Text,
                            fontSize = KitType.Label.sp,
                        )
                    }
                }
            }

            val ops = state.profile?.ops.orEmpty().filter { it.date.y == year && it.kind == OpKind.SPEND }
            if (ops.isNotEmpty()) {
                KitCard {
                    KitTitle("Записи по категориям")
                    val byCategory = ops.groupBy {
                        com.wolfpaw.consigliere3.core.model.categoryNameFor(profile, it).ifBlank { "Без категории" }
                    }
                        .mapValues { (_, list) -> Kop(list.sumOf { -it.rubEquivalent(profile.accounts).v }) }
                        .toList().sortedByDescending { it.second.v }
                    byCategory.forEach { (name, sum) ->
                        Line(name, money(sum), "report-cat-" + name)
                    }
                }
            }

            val export = com.wolfpaw.consigliere3.ui.FileTransfer.exportCsv
            val exportOps = com.wolfpaw.consigliere3.ui.FileTransfer.exportOps
            val exportHtml = com.wolfpaw.consigliere3.ui.FileTransfer.exportHtml
            KitCard {
                KitTitle("Файл")
                KitButton(
                    text = "Выгрузить CSV",
                    modifier = Modifier.fillMaxWidth().testTag("report-csv"), fullWidth = true,
                ) {
                    if (export == null) {
                        com.wolfpaw.consigliere3.ui.FileTransfer.message = "Выгрузка недоступна на этом экране"
                    } else {
                        export(ReportCsv.text(state, year), "consigliere-" + year + ".csv")
                    }
                }
                KitButton(
                    text = "Выгрузить операции",
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp).testTag("report-ops"), fullWidth = true,
                ) {
                    when {
                        exportOps == null ->
                            com.wolfpaw.consigliere3.ui.FileTransfer.message = "Выгрузка недоступна на этом экране"
                        OpsCsv.count(profile) == 0 ->
                            com.wolfpaw.consigliere3.ui.FileTransfer.message = "Записей для выгрузки нет"
                        else -> exportOps(OpsCsv.bytes(profile), "consigliere-operacii-" + state.asOf + ".csv")
                    }
                }
                // Подпись короткая (`B-85`): полное название стоит подписью над кнопкой.
                KitLabel("Отчёт для печати: одна страница, открывается в браузере для печати или PDF.")
                KitButton(
                    text = "Печать",
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp).testTag("report-html"), fullWidth = true,
                ) {
                    // Одна страница HTML: открывается в браузере, оттуда печать или сохранение в PDF.
                    if (exportHtml == null) {
                        com.wolfpaw.consigliere3.ui.FileTransfer.message = "Печать недоступна на этом экране"
                    } else {
                        exportHtml(
                            annualReportHtml(profile, engine.plan, year, state.asOf),
                            "consigliere-report-" + year + ".html",
                        )
                    }
                }
                Text(
                    "Импорт выписки банка",
                    Modifier
                        .clickable { statement = true }
                        .padding(top = 10.dp)
                        .testTag("report-statement"),
                    color = Kit.Accent,
                    fontSize = KitType.Body.sp,
                )
                com.wolfpaw.consigliere3.ui.FileTransfer.message?.let {
                    Text(it, Modifier.padding(top = 6.dp), color = Kit.Muted, fontSize = KitType.Small.sp)
                }
            }

            KitLabel(
                "Выгрузка операций идёт в формате импорта: дата;сумма;описание;категория. " +
                    "В файл входят траты и доходы в рублях, переводы и сверки не входят. " +
                    "Отчёт для печати это одна страница HTML: открывается в браузере, там печать или PDF.",
            )

            KitLabel("Отчёт считает тот же план: суммы совпадают с «Деньгами» и «Планом» до копейки.")
        }
    }

    if (statement) StatementSheet(state) { statement = false }
}

@Composable
private fun Line(label: String, value: String, tag: String) {
    Row(Modifier.fillMaxWidth().testTag(tag), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = Kit.Muted, fontSize = KitType.Label.sp)
        Text(value, color = Kit.Text, fontSize = KitType.Body.sp)
    }
}

private fun money(k: Kop): String = rubText(k) + " руб"

/** Крупные траты и досрочки месяца: строки `oneoff:` и `prepay:`. В сумму месяца они уже входят. */
internal fun bigOf(engine: com.wolfpaw.consigliere3.core.engine.Engine, ym: com.wolfpaw.consigliere3.core.YearMonth): Long =
    engine.obligations(ym)
        .filter { it.ref.startsWith("oneoff:") || it.ref.startsWith("prepay:") }
        .sumOf { it.amount.v }
