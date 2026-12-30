package com.wolfpaw.consigliere.ui.screens.data

import com.wolfpaw.consigliere.ui.kit.KitType
import com.wolfpaw.consigliere.ui.kit.KitText
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.platform.LocalDensity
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
import com.wolfpaw.consigliere.core.finance.FinanceSnapshot
import com.wolfpaw.consigliere.core.imports.OpsCsv
import com.wolfpaw.consigliere.core.rubEquivalent
import com.wolfpaw.consigliere.core.model.Op
import com.wolfpaw.consigliere.core.model.OpKind
import com.wolfpaw.consigliere.ui.AppState
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitButton
import com.wolfpaw.consigliere.ui.kit.KitCard
import com.wolfpaw.consigliere.ui.kit.RevealSection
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
                    Modifier.testTag("report-prev"), enabled = year > snapshot.months.first().ym.y,
                ) { year -= 1 }
                Text(year.toString(), color = Kit.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                com.wolfpaw.consigliere.ui.kit.KitIconButton(
                    com.wolfpaw.consigliere.ui.kit.KitIcon.RIGHT,
                    "Следующий год",
                    Modifier.testTag("report-next"), enabled = year < snapshot.months.last().ym.y,
                ) { year += 1 }
            }

            val months = snapshot.months.filter { it.ym.y == year }
            if (months.isEmpty()) {
                KitLabel("За этот год плана нет")
                return@ExplainSheet
            }

            KitCard {
                val first = monthTitle(months.first().ym.m)
                val last = monthTitle(months.last().ym.m)
                KitTitle(if (months.size == 12) "Итог за " + year
                    else (if (months.size == 1) first else first + " – " + last).replaceFirstChar { it.uppercase() } + " " + year)
                if (months.size < 12) KitLabel("Показана часть года по доступным месяцам плана.")
                for ((period, group) in months.groupBy { reportPeriod(it.ym, state.asOf.ym) }) {
                    val t = annualTotals(snapshot, group)
                    val from = monthTitle(group.first().ym.m)
                    val to = monthTitle(group.last().ym.m)
                    val tag = "report-" + group.first().ym.m + "-"
                    val periodTag = when (period) {
                        "план" -> "report-plan-period"
                        "текущий" -> "report-current-period"
                        else -> "report-fact-period"
                    }
                    val periodTitle = when (period) {
                        "текущий" -> "Прогноз до конца месяца"
                        "план" -> "Прогноз"
                        else -> "Прошедшие месяцы"
                    }
                    KitText(periodTitle + " · " + from + if (to == from) "" else " – " + to,
                        Modifier.testTag(periodTag).padding(top = Kit.Space4),
                        color = Kit.Accent, weight = FontWeight.SemiBold)
                    Line("На начало", money(t.opening), tag + "start")
                    Line("Доходы", money(t.income), tag + "income")
                    if (t.correction.v != 0L) Line("Разница сверки", money(t.correction), tag + "check")
                    if (t.transfers.v != 0L) Line(if (t.transfers.v > 0L) "Из накоплений" else "В накопления",
                        money(t.transfers), tag + "savings")
                    if (t.borrowed.v != 0L) Line("Получено в долг", money(t.borrowed), tag + "borrowed")
                    Line("Платежи", money(-t.payments), tag + "obligations")
                    Line("На жизнь со счетов", money(-t.cashForLife), tag + "life")
                    KitCard(Modifier.testTag(tag + "end"), tint = Kit.SurfaceHigh) {
                        KitLabel("На конец периода")
                        KitText(money(t.closing), size = KitType.Title, weight = FontWeight.Bold,
                            color = if (t.closing.v < 0L) Kit.Danger else Kit.Text)
                    }
                    if (t.big.v > 0L || t.financed.v > 0L) KitLabel("Справочно · повторно не вычитать")
                    if (t.big.v > 0L) Line("Крупные траты и досрочки", money(t.big), tag + "big")
                    if (t.financed.v > 0L) Line("Покупки в долг", money(t.financed), tag + "credit")
                }
            }

            RevealSection("По месяцам", "report-months-expand") {
                months.forEach { m ->
                    // Месяц и его строки на разных строках: на узком экране они иначе слипаются.
                    Column(Modifier.fillMaxWidth().padding(vertical = 3.dp).testTag("report-month-" + m.ym.m)) {
                        Text(
                            monthTitle(m.ym.m) + " · " + reportPeriod(m.ym, state.asOf.ym),
                            color = Kit.Muted,
                            fontSize = KitType.Small.sp,
                        )
                        val prefix = "report-month-" + m.ym.m + "-"
                        Line("Доходы", money(m.row.income), prefix + "income")
                        if (m.row.otherCash.v != 0L) Line("Прочие движения", money(m.row.otherCash), prefix + "other")
                        Line("Со счетов", money(m.row.payments + m.row.cashForLife), prefix + "payments")
                        Line("Остаток", money(m.row.closing), prefix + "closing")
                    }
                }
            }

            val ops = profile.ops.filter { it.date.y == year && it.date <= state.asOf && it.kind == OpKind.SPEND }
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
            RevealSection("Выписка и выгрузка", "report-export-expand") {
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


        }
    }

    if (statement) StatementSheet(state) { statement = false }
}

@Composable
private fun Line(label: String, value: String, tag: String) {
    BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical = Kit.Space4).testTag(tag)) {
        val scale = LocalDensity.current.fontScale
        if (maxWidth.value < (label.length * 7 + value.length * 9 + 20) * scale) {
            Column(verticalArrangement = Arrangement.spacedBy(Kit.Space4)) {
                KitLabel(label)
                KitText(value, weight = FontWeight.SemiBold)
            }
        } else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Kit.Space8)) {
                KitLabel(label, Modifier.weight(1f))
                KitText(value, weight = FontWeight.SemiBold)
            }
        }
    }
}

private fun money(k: Kop): String = rubText(k) + " ₽"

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
