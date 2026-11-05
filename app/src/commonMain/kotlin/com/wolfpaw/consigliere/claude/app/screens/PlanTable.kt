package com.wolfpaw.consigliere.claude.app.screens

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wolfpaw.consigliere.claude.app.AppModel
import com.wolfpaw.consigliere.claude.app.Route
import com.wolfpaw.consigliere.claude.app.amount
import com.wolfpaw.consigliere.claude.app.dayShort
import com.wolfpaw.consigliere.claude.app.shortName
import com.wolfpaw.consigliere.claude.app.title
import com.wolfpaw.consigliere.claude.app.ui.Chip
import com.wolfpaw.consigliere.claude.app.ui.Separator
import com.wolfpaw.consigliere.claude.app.ui.extra
import com.wolfpaw.consigliere.claude.core.Overview
import com.wolfpaw.consigliere.claude.core.PlanRow
import com.wolfpaw.consigliere.claude.core.PlanView
import com.wolfpaw.consigliere.claude.core.RowLevel

private val LabelWidth = 116.dp
private val CellWidth = 96.dp

/** Столбцы таблицы. Минимум — меньше всего денег внутри строки: «на конец» его не показывает. */
private val columns = listOf("На жизнь", "Минимум", "На конец", "Доход", "Платежи", "Досрочка", "Накопления", "Долг")

private data class TableLine(val row: PlanRow, val depth: Int)

/**
 * Таблица плана, как в Excel: первый столбец закреплён, остальные листаются вбок все вместе.
 * По месяцам — месяц раскрывается в периоды; по годам — год в месяцы, месяц в периоды.
 */
@Composable
internal fun PlanTable(model: AppModel, o: Overview) {
    val nav = model.nav
    val view = remember(o.plan) { PlanView(o.plan, o.profile) }
    val years = remember(view) { view.years() }
    val months = remember(view) { view.months() }
    val byYears = nav.tableByYears
    val expanded = nav.expanded.toSet()

    val lines = buildList {
        fun addMonth(m: PlanRow, depth: Int) {
            add(TableLine(m, depth))
            if (m.key in expanded) view.periods(m.from.yearMonth).forEach { add(TableLine(it, depth + 1)) }
        }
        if (byYears) {
            for (y in years) {
                add(TableLine(y, 0))
                if (y.key in expanded) months.filter { it.from.year == y.from.year }.forEach { addMonth(it, 1) }
            }
        } else {
            months.forEach { addMonth(it, 0) }
        }
    }
    val scroll = rememberScrollState()

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("По месяцам", !byYears) { nav.tableByYears = false }
            Chip("По годам", byYears) { nav.tableByYears = true }
        }
        HeaderRow(if (byYears) "Год" else "Месяц", scroll)
        Separator()
        LazyColumn(Modifier.fillMaxSize()) {
            items(lines, key = { "${it.row.level}:${it.row.key}" }) { line ->
                TableRow(line, scroll) {
                    val r = line.row
                    when (r.level) {
                        RowLevel.PERIOD -> nav.push(Route.PeriodDetail(r.from))
                        else -> if (r.key in nav.expanded) nav.expanded.remove(r.key) else nav.expanded.add(r.key)
                    }
                }
            }
            item(key = "legend") {
                Text(
                    "Строка раскрывается нажатием. Минимум — меньше всего денег за строку и в какой день: «на конец» его не показывает.",
                    Modifier.padding(16.dp), fontSize = 12.sp, lineHeight = 17.sp, color = extra.muted,
                )
            }
        }
    }
}

@Composable
private fun HeaderRow(first: String, scroll: ScrollState) {
    Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background), verticalAlignment = Alignment.CenterVertically) {
        Text(first, Modifier.width(LabelWidth).padding(start = 16.dp, top = 8.dp, bottom = 8.dp), fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold, color = extra.muted)
        Row(Modifier.horizontalScroll(scroll)) {
            columns.forEach { c ->
                Text(c, Modifier.width(CellWidth).padding(end = 12.dp), fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                    color = extra.muted, textAlign = TextAlign.End)
            }
        }
    }
}

private fun PlanRow.label(): String = when (level) {
    RowLevel.YEAR -> key
    RowLevel.MONTH -> from.yearMonth.title()
    RowLevel.PERIOD -> "${from.day}–${to.day} ${from.yearMonth.shortName()}"
}

@Composable
private fun TableRow(line: TableLine, scroll: ScrollState, onClick: () -> Unit) {
    val r = line.row
    val bg = when {
        r.isCurrent && r.level != RowLevel.YEAR -> extra.nowBg
        r.hasBinding && r.level == RowLevel.PERIOD -> extra.warningBg
        line.depth > 0 -> MaterialTheme.colorScheme.surface
        else -> Color.Transparent
    }
    val weight = if (line.depth == 0) FontWeight.SemiBold else FontWeight.Normal
    val ink = MaterialTheme.colorScheme.onSurface
    Column(Modifier.fillMaxWidth().background(bg).clickable(onClick = onClick)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.width(LabelWidth).padding(start = 16.dp + 12.dp * line.depth, end = 4.dp, top = 6.dp, bottom = 6.dp)) {
                Text(r.label(), fontSize = 14.sp, fontWeight = weight, color = ink, maxLines = 1)
                val note = when {
                    r.level == RowLevel.YEAR && r.levelTo != null -> "${r.levelTo!!.amount()} в мес."
                    r.isCurrent && r.level != RowLevel.YEAR -> "сейчас"
                    r.hasBinding -> "узкое место"
                    r.closings.isNotEmpty() -> "закрытие"
                    else -> null
                }
                if (note != null) Text(note, fontSize = 11.sp, color = if (r.hasBinding && r.level != RowLevel.YEAR) extra.warningInk else extra.muted, maxLines = 1)
            }
            Row(Modifier.horizontalScroll(scroll), verticalAlignment = Alignment.CenterVertically) {
                Cell(r.living.amount(), weight = weight)
                Cell(r.minimum.amount(), r.minimumDate.dayShort(), weight = if (r.hasBinding) FontWeight.Bold else FontWeight.Normal,
                    color = if (r.minimum.isNegative) extra.overspend else if (r.hasBinding) extra.warningInk else ink)
                Cell(r.end.amount())
                Cell(if (r.income.isZero) "—" else r.income.amount(), color = if (r.income.isZero) extra.muted else MaterialTheme.colorScheme.primary)
                Cell(if (r.payments.isZero) "—" else r.payments.amount())
                Cell(if (r.prepay.isZero) "—" else r.prepay.amount())
                Cell(if (r.savings.isZero) "—" else r.savings.amount(), color = if (r.savings.isZero) extra.muted else extra.savings)
                Cell(r.debtEnd.amount(), color = extra.muted)
            }
        }
        if (r.closings.isNotEmpty() && r.level != RowLevel.PERIOD) {
            Text(
                r.closings.joinToString(" · ") { (name, d) -> "${d.dayShort()} закроется $name" },
                Modifier.padding(start = 16.dp + 12.dp * line.depth, end = 16.dp, bottom = 8.dp),
                fontSize = 12.sp, color = MaterialTheme.colorScheme.primary,
            )
        }
        Separator()
    }
}

@Composable
private fun Cell(value: String, sub: String? = null, weight: FontWeight = FontWeight.Normal, color: Color = Color.Unspecified) {
    Box(Modifier.width(CellWidth).padding(end = 12.dp), contentAlignment = Alignment.CenterEnd) {
        Column(horizontalAlignment = Alignment.End) {
            Text(value, fontSize = 14.sp, fontWeight = weight, maxLines = 1, textAlign = TextAlign.End,
                color = if (color == Color.Unspecified) MaterialTheme.colorScheme.onSurface else color)
            if (sub != null) Text(sub, fontSize = 11.sp, color = extra.muted, maxLines = 1)
        }
    }
}
