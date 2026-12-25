package com.wolfpaw.consigliere.ui.screens.data

import com.wolfpaw.consigliere.ui.kit.KitType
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
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.finance.FinanceMonth
import com.wolfpaw.consigliere.core.finance.FinanceSnapshot
import com.wolfpaw.consigliere.core.imports.OpsCsv
import com.wolfpaw.consigliere.core.rubEquivalent
import com.wolfpaw.consigliere.core.model.Op
import com.wolfpaw.consigliere.core.model.OpKind
import com.wolfpaw.consigliere.ui.AppState
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitButton
import com.wolfpaw.consigliere.ui.kit.KitCard
import com.wolfpaw.consigliere.ui.kit.KitLabel
import com.wolfpaw.consigliere.ui.kit.KitTitle
import com.wolfpaw.consigliere.ui.kit.rubText
import com.wolfpaw.consigliere.ui.screens.money.ExplainSheet
import com.wolfpaw.consigliere.ui.screens.money.monthTitle

/**
 * Отчёт за год: доходы, обязательные платежи, жизнь и крупные траты по месяцам и итогом.
 *
 * Считает тот же план, что и экраны «Деньги» и «План»: второго расчёта нет. Категории показываются
 * отдельным блоком по записям человека: сколько записано и сколько осталось «Без категории».
 * Никаких советов и оценок «хорошо или плохо»: только числа и подписи.
 */
@Composable
fun ReportSheet(
state: AppState, onClose: () -> Unit) {
    // Сообщение переноса файла живёт до ухода с экрана: на чужом экране оно не всплывает (`B-493`).
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose { com.wolfpaw.consigliere.ui.FileTransfer.message = null }
    }

    val profile = state.profile ?: return
    val snapshot = state.financePlanSnapshot ?: return
    var year by remember { mutableStateOf(state.asOf.y) }
    var statement by remember { mutableStateOf(false) }

    ExplainSheet("Отчёт за год", onClose) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Kit.BlockGap)) {
            if (snapshot.blocked) {
                KitLabel("Отчёт недоступен: " + blockedReason(snapshot))
                return@ExplainSheet
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                com.wolfpaw.consigliere.ui.kit.KitIconButton(
                    com.wolfpaw.consigliere.ui.kit.KitIcon.LEFT,
                    "Прошлый год",
                    Modifier.testTag("report-prev"),
                ) { year -= 1 }
                Text(year.toString(), color = Kit.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                com.wolfpaw.consigliere.ui.kit.KitIconButton(
                    com.wolfpaw.consigliere.ui.kit.KitIcon.RIGHT,
                    "Следующий год",
                    Modifier.testTag("report-next"),
                ) { year += 1 }
            }

            val months = snapshot.months.filter { it.ym.y == year }
            if (months.isEmpty()) {
                KitLabel("За этот год плана нет")
                return@ExplainSheet
            }

            // Факт и план разведены: до сегодняшнего месяца это записанное и прожитое,
            // после него прогноз. Сумма двух частей равна прежнему итогу года.
            fun totals(list: List<FinanceMonth>): List<Kop> {
                var income = 0L
                var obligations = 0L
                var life = 0L
                var big = 0L
                list.forEach { m ->
                    income += m.row.income.v
                    obligations += m.row.payments.v
                    life += m.row.cap.v
                    // Крупные траты и досрочки уже входят в обязательства месяца: отдельно только показываем.
                    big += bigOf(snapshot, m.ym)
                }
                return listOf(Kop(income), Kop(obligations), Kop(big), Kop(life))
            }

            val factMonths = months.filter { it.ym <= state.asOf.ym }
            val planMonths = months.filter { it.ym > state.asOf.ym }
            val fact = totals(factMonths)
            val plan = totals(planMonths)

            KitCard {
                KitTitle("Итог за " + year)
                if (factMonths.isNotEmpty()) {
                    KitLabel(
                        "Факт: месяцы с начала года по " + monthTitle(state.asOf.m) + " " + state.asOf.y,
                        Modifier.testTag("report-fact-period"),
                    )
                    Line("Доходы", money(fact[0]), "report-fact-income")
                    Line("Обязательные платежи и кредиты", money(fact[1]), "report-fact-obligations")
                    Line("Крупные траты и досрочки", money(fact[2]), "report-fact-big")
                    Line("Жизнь", money(fact[3]), "report-fact-life")
                }
                if (planMonths.isNotEmpty()) {
                    KitLabel(
                        "План: с " + monthTitle(planMonths.first().ym.m) + " " + planMonths.first().ym.y +
                            " по " + monthTitle(planMonths.last().ym.m) + " " + planMonths.last().ym.y,
                        Modifier.testTag("report-plan-period"),
                    )
                    Line("Доходы", money(plan[0]), "report-plan-income")
                    Line("Обязательные платежи и кредиты", money(plan[1]), "report-plan-obligations")
                    Line("Крупные траты и досрочки", money(plan[2]), "report-plan-big")
                    Line("Жизнь", money(plan[3]), "report-plan-life")
                }
            }

            KitCard {
                KitTitle("По месяцам")
                months.forEach { m ->
                    // Месяц и его строки на разных строках: на узком экране они иначе слипаются.
                    Column(Modifier.fillMaxWidth().padding(vertical = 3.dp).testTag("report-month-" + m.ym.m)) {
                        Text(
                            (if (m.ym <= state.asOf.ym) "факт · " else "план · ") + monthTitle(m.ym.m),
                            color = Kit.Muted,
                            fontSize = KitType.Small.sp,
                        )
                        Text(
                            "пришло " + rubText(m.row.income) + ", ушло " + rubText(Kop(m.row.payments.v + m.row.cap.v)) +
                                ", остаток " + rubText(m.row.closing),
                            color = Kit.Text,
                            fontSize = KitType.Label.sp,
                        )
                    }
                }
            }

            val ops = profile.ops.filter { it.date.y == year && it.kind == OpKind.SPEND }
            if (ops.isNotEmpty()) {
                KitCard {
                    KitTitle("Записи по категориям")
                    val byCategory = ops.groupBy {
                        com.wolfpaw.consigliere.core.model.categoryNameFor(profile, it).ifBlank { "Без категории" }
                    }
                        .mapValues { (_, list) -> Kop(list.sumOf { -it.rubEquivalent(profile.accounts).v }) }
                        .toList().sortedByDescending { it.second.v }
                    byCategory.forEach { (name, sum) ->
                        Line(name, money(sum), "report-cat-" + name)
                    }
                }
            }

            val export = com.wolfpaw.consigliere.ui.FileTransfer.exportCsv
            val exportOps = com.wolfpaw.consigliere.ui.FileTransfer.exportOps
            val exportHtml = com.wolfpaw.consigliere.ui.FileTransfer.exportHtml
            KitCard {
                KitTitle("Файл")
                KitButton(
                    text = "Выгрузить CSV",
                    modifier = Modifier.fillMaxWidth().testTag("report-csv"), fullWidth = true,
                ) {
                    if (export == null) {
                        com.wolfpaw.consigliere.ui.FileTransfer.message = "Выгрузка недоступна на этом экране"
                    } else {
                        export(ReportCsv.text(state, year), "consigliere-" + year + ".csv")
                    }
                }
                KitButton(
                    text = "Выгрузить операции",
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp).testTag("report-ops"),
                    secondary = true, fullWidth = true,
                ) {
                    when {
                        exportOps == null ->
                            com.wolfpaw.consigliere.ui.FileTransfer.message = "Выгрузка недоступна на этом экране"
                        OpsCsv.count(profile) == 0 ->
                            com.wolfpaw.consigliere.ui.FileTransfer.message = "Записей для выгрузки нет"
                        else -> exportOps(OpsCsv.bytes(profile), "consigliere-operacii-" + state.asOf + ".csv")
                    }
                }
                // Подпись короткая (`B-85`): полное название стоит подписью над кнопкой.
                KitLabel("Отчёт для печати: одна страница, открывается в браузере для печати или PDF.")
                KitButton(
                    text = "Печать",
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp).testTag("report-html"),
                    secondary = true, fullWidth = true,
                ) {
                    // Одна страница HTML: открывается в браузере, оттуда печать или сохранение в PDF.
                    if (exportHtml == null) {
                        com.wolfpaw.consigliere.ui.FileTransfer.message = "Печать недоступна на этом экране"
                    } else {
                        exportHtml(
                            annualReportHtml(profile, snapshot, year, state.asOf),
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
                com.wolfpaw.consigliere.ui.FileTransfer.message?.let {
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

/** Причина, по которой снимок заблокирован: словами из его gap, а не пустая строка. */
internal fun blockedReason(snapshot: FinanceSnapshot): String =
    snapshot.gaps.firstOrNull { it.blocking }?.let { gap -> gap.detail.ifBlank { gap.code.name } }
        ?: "причина не названа"

/** Крупные траты и досрочки месяца: строки `oneoff:`, `financebuy:` и досрочки. В сумму месяца они уже входят. */
internal fun bigOf(snapshot: FinanceSnapshot, ym: YearMonth): Long =
    snapshot.calendar.ofMonth(ym)
        .filter { entry ->
            entry.amount.v < 0L && (
                entry.ref.startsWith("oneoff:") || entry.ref.startsWith("financebuy:") ||
                    entry.ref.startsWith("prepay:") || entry.ref.startsWith("loanprepay:")
                )
        }
        .sumOf { -it.amount.v }
