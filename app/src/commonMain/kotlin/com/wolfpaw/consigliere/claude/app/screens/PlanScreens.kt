package com.wolfpaw.consigliere.claude.app.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wolfpaw.consigliere.claude.app.AppModel
import com.wolfpaw.consigliere.claude.app.LocalLandscape
import com.wolfpaw.consigliere.claude.app.Route
import com.wolfpaw.consigliere.claude.app.amount
import com.wolfpaw.consigliere.claude.app.color
import com.wolfpaw.consigliere.claude.app.dayMonth
import com.wolfpaw.consigliere.claude.app.dayShort
import com.wolfpaw.consigliere.claude.app.full
import com.wolfpaw.consigliere.claude.app.isIncoming
import com.wolfpaw.consigliere.claude.app.monthShort
import com.wolfpaw.consigliere.claude.app.rub
import com.wolfpaw.consigliere.claude.app.shortName
import com.wolfpaw.consigliere.claude.app.signed
import com.wolfpaw.consigliere.claude.app.signedRub
import com.wolfpaw.consigliere.claude.app.subtitle
import com.wolfpaw.consigliere.claude.app.thousands
import com.wolfpaw.consigliere.claude.app.title
import com.wolfpaw.consigliere.claude.app.titleLower
import com.wolfpaw.consigliere.claude.app.ui.CardBox
import com.wolfpaw.consigliere.claude.app.ui.DateBadge
import com.wolfpaw.consigliere.claude.app.ui.Dot
import com.wolfpaw.consigliere.claude.app.ui.Flow
import com.wolfpaw.consigliere.claude.app.ui.Icons
import com.wolfpaw.consigliere.claude.app.ui.Legend
import com.wolfpaw.consigliere.claude.app.ui.Line
import com.wolfpaw.consigliere.claude.app.ui.LineChart
import com.wolfpaw.consigliere.claude.app.ui.Muted
import com.wolfpaw.consigliere.claude.app.ui.Notice
import com.wolfpaw.consigliere.claude.app.ui.OperationRow
import com.wolfpaw.consigliere.claude.app.ui.Pill
import com.wolfpaw.consigliere.claude.app.ui.SectionLabel
import com.wolfpaw.consigliere.claude.app.ui.Segmented
import com.wolfpaw.consigliere.claude.app.ui.Separator
import com.wolfpaw.consigliere.claude.app.ui.StackedBars
import com.wolfpaw.consigliere.claude.app.ui.SubHeader
import com.wolfpaw.consigliere.claude.app.ui.Title
import com.wolfpaw.consigliere.claude.app.ui.Tone
import com.wolfpaw.consigliere.claude.app.ui.Waterfall
import com.wolfpaw.consigliere.claude.app.ui.chartAmount
import com.wolfpaw.consigliere.claude.app.ui.pal
import com.wolfpaw.consigliere.claude.core.Date
import com.wolfpaw.consigliere.claude.core.EventKind
import com.wolfpaw.consigliere.claude.core.Highlight
import com.wolfpaw.consigliere.claude.core.HighlightKind
import com.wolfpaw.consigliere.claude.core.Money
import com.wolfpaw.consigliere.claude.core.Overview
import com.wolfpaw.consigliere.claude.core.PlanRow
import com.wolfpaw.consigliere.claude.core.PlanView
import com.wolfpaw.consigliere.claude.core.RowLevel
import com.wolfpaw.consigliere.claude.core.YearMonth

/**
 * «План»: таблица по месяцам (как «Месяцы» в «Деньгах»: резерв, только непустые колонки, раскрытие периодов,
 * закреплённая сводка с водопадом), события (что меняется и почему) и графики.
 */
@Composable
fun PlanScreen(model: AppModel, o: Overview) {
    val nav = model.nav
    val landscape = LocalLandscape.current
    if (landscape) return PlanTable(model, o, compact = true)
    Column(Modifier.fillMaxSize()) {
        Segmented(listOf("Таблица", "События", "Графики"), nav.planMode, { nav.planMode = it }, Modifier.padding(horizontal = 12.dp, vertical = 4.dp), compact = true)
        when (nav.planMode) {
            0 -> PlanTable(model, o, compact = false)
            1 -> PlanEvents(model, o)
            else -> PlanCharts(model, o)
        }
    }
}

/* ───────── таблица ───────── */

private enum class Col(val title: String) {
    INCOME("Доход"), LOANS("Кредиты"), BILLS("Постоянные"), PREPAY("Досрочка"), PLANNED("Траты по плану"),
    SAVINGS("Накопления, цели"), LIVING("На жизнь"), RESERVE("Резерв ±"), END("Остаток на счетах"), DEBT("Долг, тыс. ₽"),
}

private fun PlanRow.value(c: Col): Money = when (c) {
    Col.INCOME -> income
    Col.LOANS -> loanPayments
    Col.BILLS -> bills
    Col.PREPAY -> prepay
    Col.PLANNED -> planned
    Col.SAVINGS -> savings
    Col.LIVING -> living
    Col.RESERVE -> reserve
    Col.END -> end
    Col.DEBT -> debtEnd
}

private val YearMonth.rowLabel: String get() = "${shortName()} ${year % 100}"

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PlanTable(model: AppModel, o: Overview, compact: Boolean) {
    val nav = model.nav
    val view = remember(o) { PlanView(o.plan, o.profile, o.history) }
    val byYears = nav.tableByYears
    val months = remember(o) { view.months() }
    val years = remember(o) { view.years() }
    val visible = remember(o) {
        val always = setOf(Col.LIVING, Col.RESERVE, Col.END)
        Col.entries.filter { c -> c in always || months.any { !it.value(c).isZero } }
    }
    val hs = rememberScrollState()
    val currentMonth = o.current.month
    val selectedMonth = nav.selectedMonth ?: currentMonth
    val selectedRow: PlanRow? = nav.selectedPeriod?.let { start -> view.periods(start.yearMonth).firstOrNull { it.from == start } }
        ?: months.firstOrNull { it.from.yearMonth == selectedMonth }
    var info by remember { mutableStateOf<PlanRow?>(null) }

    Column(Modifier.fillMaxSize()) {
        if (!compact && selectedRow != null) DetailPane(model, o, selectedRow)
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = if (compact) 8.dp else 88.dp)) {
            if (!compact) item {
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Segmented(listOf("Месяцы", "Годы"), if (byYears) 1 else 0, { nav.tableByYears = it == 1 }, Modifier.width(170.dp), compact = true)
                    Spacer(Modifier.weight(1f))
                    Muted("листайте вбок →", size = 12)
                }
            }
            stickyHeader { TableRow(hs, visible, null, compact, header = true) }
            if (!byYears) {
                val past = months.filter { it.isPast }
                if (past.isNotEmpty()) item("past") {
                    Text(
                        if (nav.showPast) "▾ Скрыть прошлые месяцы" else "▸ Прошлые месяцы (${past.size})",
                        Modifier.fillMaxWidth().clickable { nav.showPast = !nav.showPast }.padding(horizontal = 8.dp, vertical = if (compact) 4.dp else 8.dp),
                        fontSize = 13.sp, color = MaterialTheme.colorScheme.primary,
                    )
                }
                for (m in (if (nav.showPast) past else emptyList()) + months.filter { !it.isPast }) {
                    val ym = m.from.yearMonth
                    val key = ym.toString()
                    val open = key in nav.expanded
                    item(key) {
                        TableRow(hs, visible, m, compact, label = (if (open) "▾ " else "▸ ") + ym.rowLabel,
                            current = m.isCurrent, selected = nav.selectedPeriod == null && ym == selectedMonth, onInfo = { info = m }) {
                            if (nav.selectedPeriod == null && ym == selectedMonth) {
                                if (open) nav.expanded.remove(key) else nav.expanded.add(key)
                            } else {
                                nav.selectedMonth = ym
                                nav.selectedPeriod = null
                                if (!open) nav.expanded.add(key)
                            }
                        }
                    }
                    if (open) for (p in view.periods(ym)) item(p.key) {
                        TableRow(hs, visible, p, compact, label = "${p.from.day}–${p.to.day}", sub = true, current = p.isCurrent,
                            selected = nav.selectedPeriod == p.from, onInfo = { info = p }) {
                            nav.selectedMonth = ym
                            nav.selectedPeriod = if (nav.selectedPeriod == p.from) null else p.from
                        }
                    }
                }
            } else {
                for (y in years) {
                    val open = y.key in nav.expanded
                    item("y" + y.key) {
                        TableRow(hs, visible, y, compact, label = (if (open) "▾ " else "▸ ") + y.key, current = y.isCurrent, onInfo = { info = y }) {
                            if (open) nav.expanded.remove(y.key) else nav.expanded.add(y.key)
                        }
                    }
                    if (open) for (m in view.months(y.key.toInt())) item("ym" + m.key) {
                        val ym = m.from.yearMonth
                        TableRow(hs, visible, m, compact, label = ym.rowLabel, sub = true, current = m.isCurrent,
                            selected = ym == selectedMonth, onInfo = { info = m }) { nav.openMonth(ym) }
                    }
                }
            }
            if (!compact) item {
                Muted(
                    "Нажмите на месяц — вверху его сводка, в таблице раскроются периоды между выплатами. Нажмите на период — сводка периода и кнопка «Операции». " +
                        "Резерв ± — сколько откладываем из толстого месяца (+) или берём из отложенного в тонкий (−). Пустые колонки скрыты. " +
                        "Прошлые месяцы — по учёту: записям и вводу остатков. Положите телефон боком — останется только таблица.",
                    Modifier.padding(12.dp), size = 12,
                )
            }
        }
    }
    info?.let { r -> PrepayInfoDialog(r) { info = null } }
}

@Composable
private fun TableRow(
    hs: ScrollState,
    visible: List<Col>,
    row: PlanRow?,
    compact: Boolean,
    label: String = "",
    header: Boolean = false,
    sub: Boolean = false,
    current: Boolean = false,
    selected: Boolean = false,
    onInfo: () -> Unit = {},
    past: Boolean = row?.isPast == true,
    onClick: (() -> Unit)? = null,
) {
    val primary = MaterialTheme.colorScheme.primary
    val bg = when {
        header -> MaterialTheme.colorScheme.background
        selected -> primary.copy(alpha = 0.22f)
        current -> primary.copy(alpha = 0.10f)
        sub -> MaterialTheme.colorScheme.surfaceVariant
        else -> MaterialTheme.colorScheme.surface
    }
    val textSize = if (compact) 12.sp else 13.sp
    val cellWidth = if (compact) 78.dp else 84.dp
    Column(if (past) Modifier.alpha(0.6f) else Modifier) {
        Row(
            Modifier.fillMaxWidth().background(bg).then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
                .padding(vertical = if (header) 4.dp else if (compact) 5.dp else 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                if (header) "" else label, Modifier.width(if (compact) 66.dp else 72.dp).padding(start = if (sub) 16.dp else 8.dp),
                fontSize = textSize, fontWeight = if (sub) FontWeight.Normal else FontWeight.Bold, maxLines = 1,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Row(Modifier.horizontalScroll(hs), verticalAlignment = Alignment.CenterVertically) {
                for (c in visible) {
                    val width = if (c == Col.END || c == Col.RESERVE) cellWidth + 8.dp else cellWidth
                    if (header) {
                        Text(c.title, Modifier.width(width).padding(end = 8.dp), fontSize = 10.sp, lineHeight = 11.sp, color = pal.muted,
                            textAlign = TextAlign.End, maxLines = 2)
                        if (c == Col.PREPAY) Spacer(Modifier.width(24.dp))
                        continue
                    }
                    val r = row ?: continue
                    val v = r.value(c)
                    val color = when (c) {
                        Col.INCOME, Col.LIVING -> pal.live
                        Col.LOANS, Col.DEBT -> pal.loan
                        Col.BILLS -> pal.bill
                        Col.PREPAY -> pal.prepay
                        Col.PLANNED -> pal.planned
                        Col.SAVINGS -> pal.savings
                        Col.RESERVE -> if (v.isNegative) pal.bill else pal.prepay
                        Col.END -> if (r.end < r.start) pal.bill else MaterialTheme.colorScheme.onSurface
                    }
                    Row(Modifier.width(width).padding(end = 8.dp), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                        if (c == Col.LIVING && r.livingManual) {
                            Icon(Icons.Lock, "Своя сумма", Modifier.size(12.dp), tint = pal.muted)
                            Spacer(Modifier.width(3.dp))
                        }
                        Text(
                            when {
                                v.isZero -> "—"
                                c == Col.DEBT -> v.thousands()
                                c == Col.RESERVE -> (if (v.minor > 0) "+" else "") + v.amount()
                                else -> v.amount()
                            },
                            fontSize = if (sub) textSize * 0.95f else textSize, color = color, maxLines = 1, textAlign = TextAlign.End,
                            fontWeight = if (c == Col.LIVING || c == Col.RESERVE || c == Col.END) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    }
                    if (c == Col.PREPAY) PrepayInfoCell(r, onInfo)
                }
            }
        }
        if (!header && !sub) Separator()
    }
}

/** Узкая ячейка после «Досрочки»: ⓘ — на какие кредиты; флажок — в этом месяце кредит закрывается. */
@Composable
private fun PrepayInfoCell(row: PlanRow, onClick: () -> Unit) {
    Box(Modifier.width(24.dp), contentAlignment = Alignment.Center) {
        if (row.prepayTo.isEmpty() && row.closings.isEmpty()) return@Box
        val closes = row.closings.isNotEmpty()
        Box(
            Modifier.size(22.dp).clip(CircleShape).background(if (closes) pal.live else Color.Transparent).clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(if (closes) Icons.Flag else Icons.Info, "Досрочка", Modifier.size(if (closes) 13.dp else 16.dp), tint = if (closes) Color.White else pal.prepay)
        }
    }
}

@Composable
private fun PrepayInfoDialog(row: PlanRow, close: () -> Unit) {
    AlertDialog(
        onDismissRequest = close,
        confirmButton = { TextButton(onClick = close) { Text("Понятно") } },
        title = { Text(rowTitle(row)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (row.prepayTo.isEmpty()) Muted("Досрочки нет.")
                else {
                    Title("Досрочка")
                    row.prepayTo.forEach { (name, amount) -> Line(name, amount.rub(), valueColor = pal.prepay) }
                }
                if (row.closings.isNotEmpty()) {
                    Title("Закрываются")
                    row.closings.forEach { (name, date) -> Line(name, date.full(), valueColor = pal.live) }
                    Muted("Со следующего месяца их платежи добавятся к досрочке следующего по очереди кредита.")
                }
            }
        },
    )
}

private fun rowTitle(r: PlanRow): String = when (r.level) {
    RowLevel.YEAR -> "${r.key} год"
    RowLevel.MONTH -> r.from.yearMonth.title()
    RowLevel.PERIOD -> "${r.from.day}–${r.to.dayMonth()}"
}

/** Части водопада строки: те же цвета, что в таблице. */
@Composable
private fun flowsOf(r: PlanRow): List<Flow> = listOf(
    Flow("доход", r.income.minor, pal.live),
    Flow("кредиты", -r.loanPayments.minor, pal.loan),
    Flow("постоян.", -r.bills.minor, pal.bill),
    Flow("досрочка", -r.prepay.minor, pal.prepay),
    Flow("по плану", -r.planned.minor, pal.planned),
    Flow("накопл.", -r.savings.minor, pal.savings),
    Flow("на жизнь", -r.living.minor, pal.live.copy(alpha = 0.6f)),
)

/** Закреплённая сводка выбранного месяца или периода: водопад, резерв, ступенька, нехватка. */
@Composable
private fun DetailPane(model: AppModel, o: Overview, r: PlanRow) {
    val nav = model.nav
    val open = nav.detailOpen
    var why by remember(r.key) { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(bottom = 6.dp).clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surface).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(rowTitle(r), Modifier.weight(1f), fontWeight = FontWeight.Bold, fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurface)
            if (r.level == RowLevel.PERIOD) {
                Pill("Операции", MaterialTheme.colorScheme.primary) {
                    if (r.isPast) {
                        nav.todayPeriod = r.from
                        nav.tab = com.wolfpaw.consigliere.claude.app.Tab.TODAY
                    } else nav.push(Route.PeriodDetail(r.from))
                }
                Spacer(Modifier.width(4.dp))
            }
            Icon(if (open) Icons.Up else Icons.Down, if (open) "Свернуть" else "Развернуть",
                Modifier.size(32.dp).clip(CircleShape).clickable { nav.detailOpen = !open }.padding(6.dp), tint = pal.muted)
        }
        if (open) Waterfall(r.start.minor, flowsOf(r), r.end.minor)
        else Row {
            Column(Modifier.weight(1f)) {
                Line("На начало", r.start.rub())
                Line("Доход", r.income.signedRub(), valueColor = pal.live)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Line("На жизнь", r.living.rub(), valueColor = pal.live)
                Line("На конец", r.end.rub(), bold = true)
            }
        }
        val reserve = r.reserve
        if (!reserve.isZero) Row(Modifier.fillMaxWidth().clickable { why = !why }, verticalAlignment = Alignment.CenterVertically) {
            Dot(if (reserve.isNegative) pal.bill else pal.prepay, 8.dp)
            Spacer(Modifier.width(6.dp))
            Text(if (reserve.isNegative) "Взять из резерва ${(-reserve).rub()}" else "Отложить в резерв ${reserve.rub()}", fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
            Icon(Icons.Info, "Пояснение", Modifier.size(16.dp), tint = pal.muted)
        }
        if (why) Muted(
            if (reserve.isNegative) "Расходы больше поступлений на ${(-reserve).rub()}: разница покрывается деньгами, отложенными в прошлые месяцы. Поэтому их и откладывали."
            else "Поступлений больше, чем уходит: ${reserve.rub()} остаются на счетах — это резерв для тонких месяцев впереди, тратить их не нужно.",
            size = 12,
        )
        val from = r.levelFrom
        val to = r.levelTo
        if (from != null && to != null && from != to) Muted("С этого времени на жизнь ${to.rub()} в месяц (было ${from.rub()}).", color = pal.live, size = 12)
        if (!r.isPast && r.minimum.minor < -100) Notice("Не хватит ${(-r.minimum).rub()} к ${r.minimumDate.dayMonth()}: платежи этих дней больше денег на счетах.", Tone.DANGER)
    }
}

/* ───────── события ───────── */

private enum class EventsFilter(val title: String) { ALL("Всё"), LIVING("На жизнь"), DEBTS("Кредиты"), MONEY("Доходы и траты") }

private fun Highlight.group(): EventsFilter = when (kind) {
    HighlightKind.LEVEL, HighlightKind.BINDING, HighlightKind.THIN, HighlightKind.THICK, HighlightKind.DEFICIT -> EventsFilter.LIVING
    HighlightKind.LOAN_CLOSED, HighlightKind.STRATEGY_DONE, HighlightKind.PREPAY_CUT -> EventsFilter.DEBTS
    HighlightKind.INCOME, HighlightKind.BIG_SPEND, HighlightKind.GOAL -> EventsFilter.MONEY
}

@Composable
private fun Highlight.color(): Color = when (kind) {
    HighlightKind.LEVEL, HighlightKind.INCOME, HighlightKind.GOAL -> pal.live
    HighlightKind.BINDING -> pal.planned
    HighlightKind.LOAN_CLOSED, HighlightKind.STRATEGY_DONE -> pal.prepay
    HighlightKind.THIN, HighlightKind.PREPAY_CUT -> pal.bill
    HighlightKind.THICK -> pal.prepay
    HighlightKind.BIG_SPEND -> pal.planned
    HighlightKind.DEFICIT -> pal.overspend
}

private fun Highlight.icon() = when (kind) {
    HighlightKind.LEVEL -> Icons.Up
    HighlightKind.BINDING -> Icons.Warning
    HighlightKind.LOAN_CLOSED, HighlightKind.STRATEGY_DONE -> Icons.Flag
    HighlightKind.THIN -> Icons.Down
    HighlightKind.THICK -> Icons.Piggy
    HighlightKind.INCOME -> Icons.Wallet
    HighlightKind.BIG_SPEND -> Icons.Spend
    HighlightKind.DEFICIT -> Icons.Warning
    HighlightKind.PREPAY_CUT -> Icons.Bolt
    HighlightKind.GOAL -> Icons.Target
}

/**
 * События: не все периоды подряд, а только то, что меняет картину, — с причиной и числами.
 * Нажатие открывает месяц в таблице.
 */
@Composable
private fun PlanEvents(model: AppModel, o: Overview) {
    var filter by remember { mutableStateOf(EventsFilter.ALL) }
    val list = o.highlights.filter { filter == EventsFilter.ALL || it.group() == filter }
    val byMonth = list.groupBy { it.date.yearMonth }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp), contentPadding = PaddingValues(bottom = 88.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { NowSummary(o) }
        item {
            FlowChips(EventsFilter.entries.map { it to it.title }, filter) { filter = it }
        }
        if (list.isEmpty()) item { Muted("Ничего особенного: суммы ровные, кредитов и крупных трат впереди нет.", Modifier.padding(8.dp)) }
        for ((ym, group) in byMonth) {
            item("h$ym") { SectionLabel(ym.title(), "в таблице") { model.nav.openMonth(ym) } }
            item("c$ym") {
                CardBox(padding = 12) {
                    group.forEachIndexed { i, h ->
                        if (i > 0) Separator()
                        HighlightRow(h) { model.nav.openMonth(h.month) }
                    }
                }
            }
        }
    }
}

@Composable
private fun HighlightRow(h: Highlight, onClick: () -> Unit) {
    val c = h.color()
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(34.dp).clip(CircleShape).background(c.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
            Icon(h.icon(), null, Modifier.size(18.dp), tint = c)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(h.title, Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                h.amount?.let { Text(it.rub(), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = c) }
            }
            Text("${h.date.dayShort()} · ${h.text}", fontSize = 13.sp, lineHeight = 18.sp, color = pal.muted)
        }
    }
}

/** Что сейчас: сумма на жизнь, до какого дня она держится и что дальше. */
@Composable
private fun NowSummary(o: Overview) {
    val segments = o.plan.segments
    val first = segments.firstOrNull() ?: return
    val next = segments.getOrNull(1)
    CardBox {
        Muted("Сейчас на жизнь в месяц")
        Text(first.monthlyLiving.rub(), fontSize = 28.sp, fontWeight = FontWeight.Bold, color = pal.live)
        Muted(
            "Держится до ${first.to.end.full()} — это узкое место: в тот день денег меньше всего." +
                (next?.let { " Дальше — ${it.monthlyLiving.rub()} в месяц." } ?: ""),
        )
        o.debts.strategyDone?.let { Line("Кредиты очереди закроются", it.full(), valueColor = pal.prepay) }
    }
}

/* ───────── графики ───────── */

@Composable
private fun PlanCharts(model: AppModel, o: Overview) {
    val view = remember(o) { PlanView(o.plan, o.profile) }
    val months = remember(o) { view.months().filter { !it.isPast } }
    var window by remember { mutableStateOf(0) }
    val shown = months.drop(window).take(12)
    val selected = model.nav.selectedMonth
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp), contentPadding = PaddingValues(bottom = 88.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            CardBox {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Back, "Раньше", Modifier.size(32.dp).clip(CircleShape).clickable { window = (window - 6).coerceAtLeast(0) }.padding(6.dp))
                    Text(if (shown.isEmpty()) "" else "${shown.first().from.yearMonth.titleLower()} – ${shown.last().from.yearMonth.titleLower()}",
                        Modifier.weight(1f), textAlign = TextAlign.Center, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurface)
                    Icon(Icons.Forward, "Дальше", Modifier.size(32.dp).clip(CircleShape)
                        .clickable { window = (window + 6).coerceAtMost((months.size - 12).coerceAtLeast(0)) }.padding(6.dp))
                }
                StackedBars(
                    shown.map { m ->
                        listOf(m.loanPayments.minor + m.bills.minor to pal.loan, m.planned.minor to pal.planned,
                            m.prepay.minor + m.savings.minor to pal.prepay, m.living.minor to pal.live)
                    },
                    lines = listOf(shown.map { it.income.minor } to MaterialTheme.colorScheme.onSurface, shown.map { it.end.minor.coerceAtLeast(0) } to MaterialTheme.colorScheme.primary),
                    selected = shown.indexOfFirst { it.from.yearMonth == selected },
                ) { i -> shown.getOrNull(i)?.let { model.nav.openMonth(it.from.yearMonth) } }
                Row { shown.forEach { m -> Text(m.from.yearMonth.shortName(), Modifier.weight(1f), fontSize = 10.sp, color = pal.muted, textAlign = TextAlign.Center) } }
                Legend(listOf(pal.loan to "кредиты и обязательное", pal.planned to "траты по плану", pal.prepay to "досрочка, накопления", pal.live to "на жизнь"))
                Muted("Сплошная линия — доход месяца, пунктир — деньги на счетах к концу месяца. Нажмите на месяц — откроется в таблице.", size = 12)
            }
        }
        item { DebtChartCard(o) }
    }
}

/** Долг по месяцам до нуля; точки — закрытия кредитов. */
@Composable
fun DebtChartCard(o: Overview) {
    val byMonth = o.plan.periods.groupBy { it.period.month }.map { (m, rows) -> m to rows.last().debtEnd.minor }
    val lastNonZero = byMonth.indexOfLast { it.second > 0 }
    if (lastNonZero < 0) return
    val shown = byMonth.take((lastNonZero + 2).coerceAtMost(byMonth.size))
    val closingMonths = o.plan.loanClosings.values.map { it.yearMonth }.toSet()
    val marks = shown.indices.filter { shown[it].first in closingMonths }
    CardBox {
        Title("Долг по кредитам")
        LineChart(listOf(shown.map { it.second } to pal.loan), marks)
        Row {
            Text(shown.first().first.title(), fontSize = 11.sp, color = pal.muted)
            Spacer(Modifier.weight(1f))
            Text(shown.last().first.title(), fontSize = 11.sp, color = pal.muted)
        }
        Muted("Сейчас ${o.debts.total.rub()}. Точки — закрытие кредита: его платёж уходит в досрочку следующего.", size = 12)
    }
}

/* ───────── период подробно ───────── */

/** Период подробно: все движения денег по дням, итоги и самый тонкий день. */
@Composable
fun PeriodDetailScreen(model: AppModel, o: Overview, start: Date) {
    val row = o.plan.periods.firstOrNull { it.period.start == start }
    Column(Modifier.fillMaxSize()) {
        SubHeader(row?.period?.let { "${it.start.day}–${it.end.dayMonth()}" } ?: "Период", onBack = { model.nav.pop() })
        if (row == null) {
            Muted("Период уже прошёл — его операции на «Сегодня» и в «Расходах».", Modifier.padding(16.dp))
            return@Column
        }
        var edit by remember { mutableStateOf(false) }
        LazyColumn(Modifier.weight(1f).padding(horizontal = 12.dp), contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                CardBox {
                    Line("На начало", row.start.rub())
                    if (!row.income.isZero) Line("Доход", row.income.signedRub(), valueColor = pal.live)
                    if (!row.loanPayments.isZero) Line("Кредиты", (-row.loanPayments).signedRub())
                    if (!row.bills.isZero) Line("Постоянные платежи", (-row.bills).signedRub())
                    if (!row.prepay.isZero) Line("Досрочка", (-row.prepay).signedRub())
                    if (!row.planned.isZero) Line("Траты по плану", (-row.planned).signedRub())
                    if (!row.savings.isZero) Line("Накопления и цели", (-row.savings).signedRub())
                    Line("На жизнь" + if (row.livingManual) " · своя сумма" else "", (-row.living).signedRub(), valueColor = pal.live) { edit = true }
                    Separator()
                    Line("На конец", row.end.rub(), bold = true)
                    Line("Резерв", row.reserve.signedRub(), valueColor = if (row.reserve.isNegative) pal.bill else pal.prepay)
                    Line("Меньше всего денег", "${row.minimum.rub()} · ${row.minimumDate.dayShort()}",
                        valueColor = if (row.minimum.isNegative) pal.overspend else MaterialTheme.colorScheme.onSurface)
                    Muted("Самый тонкий день периода: после платежей этого дня и с учётом ещё не потраченного на жизнь. Нажмите «На жизнь», чтобы задать свою сумму.", size = 12)
                }
            }
            item { SectionLabel("Движение денег") }
            item {
                CardBox(padding = 12) {
                    if (row.events.isEmpty()) Muted("Плановых операций нет — только траты на жизнь.")
                    row.events.forEachIndexed { i, e ->
                        if (i > 0) Separator()
                        val c = e.kind.color(pal)
                        OperationRow(
                            badge = { DateBadge(e.date.day, e.date.monthShort(), c) },
                            title = e.title(), subtitle = e.subtitle(o.profile), amount = e.signed(),
                            amountColor = if (e.isIncoming) pal.live else MaterialTheme.colorScheme.onSurface,
                            onClick = when {
                                e.kind == EventKind.PREPAY && e.refId != null && o.profile.extraPrepays.any { it.id == e.refId } -> { { model.nav.push(Route.ExtraPrepayEdit(e.refId!!)) } }
                                e.kind == EventKind.PLANNED && e.refId != null -> { { model.nav.push(Route.FactEdit(e.refId!!)) } }
                                else -> null
                            },
                        )
                    }
                }
            }
        }
        if (edit) LivingDialog(model, o, row.period) { edit = false }
    }
}

/** Подпись суммы для графиков в других экранах. */
internal fun Money.chart(): String = chartAmount(minor)
