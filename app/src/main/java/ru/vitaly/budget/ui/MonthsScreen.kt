@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package ru.vitaly.budget.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.Icons
import kotlin.math.roundToLong
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.vitaly.budget.data.AppState
import ru.vitaly.budget.engine.MonthSum
import ru.vitaly.budget.engine.Result
import java.time.YearMonth

/** Главный экран: все месяцы — прошлые, текущий, будущие. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun MonthsScreen(vm: AppVM, s: AppState, r: Result) {
    val cur = r.now.period.m.coerceIn(0, (r.months.size - 1).coerceAtLeast(0))
    var selM by remember { mutableIntStateOf(cur) }
    var openM by remember { mutableStateOf<Int?>(cur) }
    // показываем только колонки, в которых есть данные
    val vis = remember(r) {
        val allPrepaid = r.months.all { it.debtStrategy == it.debtAll }
        cols.indices.filter { c -> (c == 0 || c == 6 || c == 7 || c == 8 || r.months.any { monthRow(it).vals[c] != 0L }) && !(c == 10 && allPrepaid) }
    }
    var selP by remember { mutableStateOf<Int?>(null) }
    var showPast by remember { mutableStateOf(false) }
    val list = rememberLazyListState(initialFirstVisibleItemIndex = 0)
    val hs = rememberScrollState()
    Column(Modifier.fillMaxSize()) {
    r.months.getOrNull(selM)?.let { m -> DetailPane(vm, s, r, m, selP?.let { idx -> r.periods.getOrNull(idx) }) }
    LazyColumn(Modifier.weight(1f).padding(horizontal = 12.dp), state = list, contentPadding = PaddingValues(bottom = 96.dp)) {
        item {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Таблица по месяцам", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Muted("листай вбок →")
            }
        }
        stickyHeader { TableRowView(hs, vis, true, null, null, header = true) }
        if (cur > 0) item {
            Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh).clickable { showPast = !showPast }.padding(horizontal = 6.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text((if (showPast) "▾ " else "▸ ") + "Прошлые периоды (${cur} мес.)", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Muted(if (showPast) "скрыть" else "показать")
            }
        }
        itemsIndexed(r.months.filterIndexed { i, _ -> showPast || i >= cur }, key = { _, m -> m.m }) { _, m -> val i = m.m
            Column {
                TableRowView(hs, vis, i == cur, i < cur, monthRow(m, r).let { if (openM == i) it.copy(label = "▾ " + it.label) else it.copy(label = "▸ " + it.label) }, selected = i == selM && selP == null,
                    onClick = { if (selM == i && selP == null) openM = if (openM == i) null else i else { selM = i; selP = null; openM = i } })
                if (i == openM) m.periods.forEach { p ->
                    TableRowView(hs, vis, p.idx == r.now.period.idx, false, periodRow(p).let { pr -> if (p.prepay > 0) preInfo(r, p.m).let { (a, b) -> pr.copy(pre = a, closes = b) } else pr }, sub = true, selected = selP == p.idx, onClick = { selM = i; selP = if (selP == p.idx) null else p.idx })
                }
            }
        }
        item { Muted("Нажми на месяц — вверху появятся его подробности, а в таблице раскроются периоды между выплатами (1–9, 10–24, 25–конец). Повторное нажатие сворачивает. Нажми на период — вверху будут его данные. Колонки без данных (например, «Долг», если кредитов нет) скрыты.", Modifier.padding(6.dp)) }
        item { Muted("Учёт ведётся с ${monthName(r.start).lowercase()}: раньше данных нет. Прожитые месяцы остаются здесь.", Modifier.padding(8.dp)) }
    }
    }
    
}

/** Куда уходит доход месяца. */
fun spendParts(m: MonthSum): List<Triple<Color, String, Long>> = listOf(
    Triple(C.pay, "Платежи по кредитам", m.loanPay), Triple(C.bill, "Постоянные платежи", m.bills),
    Triple(C.big, "Траты по плану", m.plans), Triple(C.pre, "Досрочное погашение", m.prepay),
    Triple(C.tiles[6], "В накопления", m.save), Triple(C.tiles[4], "Отложено на цели", m.fund),
    Triple(C.live, "Свободно на жизнь", m.live),
)

@Composable
fun MonthCard(vm: AppVM, r: Result, m: MonthSum, current: Boolean, past: Boolean, expanded: Boolean, onToggle: () -> Unit) {
    val spent = m.periods.sumOf { if (it.snapshotDate != null) it.spentKnown else it.purchases }
    Card(border = if (current) C.acc else null, onClick = onToggle) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(monthName(m.ym), fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.weight(1f))
            if (current) Pill("сейчас", C.acc, filled = true) { vm.tab(0) }
            else if (past) Muted("прошёл")
        }
        Spacer(Modifier.height(6.dp))
        val out = m.loanPay + m.bills + m.plans + m.prepay + m.save + m.fund
        StackBar(spendParts(m).map { it.third.coerceAtLeast(0) to it.first } + ((m.endMoney - m.startMoney).coerceAtLeast(0) to C.res), 10.dp)
        Spacer(Modifier.height(6.dp))
        Ledger("На счетах на начало месяца", money(m.startMoney))
        Ledger("+ доход", money(m.income), C.live)
        Ledger("− платежи, покупки, досрочка", money(out))
        Ledger("− на жизнь", money(m.live))
        Ledger("= останется к концу месяца", money(m.endMoney), if (m.endMoney < m.startMoney) C.bill else MaterialTheme.colorScheme.onSurface, bold = true)
        Muted(if (m.endMoney >= m.startMoney) "остаток вырастет на ${money(m.endMoney - m.startMoney)} и перейдёт в следующий месяц"
            else "расходы больше дохода на ${money(m.startMoney - m.endMoney)} — они покрываются деньгами, оставшимися с прошлых месяцев")
        if (past || current) Muted(if (spent > 0) "потрачено на жизнь: ${money(spent)} из ${money(m.live)}" else "трат не записано", Modifier.padding(top = 4.dp))
        if (m.closed.isNotEmpty()) Muted("🎉 закрываются: ${m.closed.joinToString()}", Modifier.padding(top = 4.dp), color = C.live)
        if (expanded) {
            Spacer(Modifier.height(8.dp))
            Text("Подробно", fontWeight = FontWeight.SemiBold)
            spendParts(m).filter { it.third != 0L }.forEach { (c, t, v) ->
                Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Dot(c); Spacer(Modifier.width(8.dp))
                    Text(t, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Text(money(v), fontWeight = FontWeight.SemiBold)
                }
            }

        }
    }
}

@Composable
private fun RowScope.MonthCell(label: String, v: String, c: Color, end: Boolean = false) {
    Column(Modifier.weight(1f), horizontalAlignment = if (end) Alignment.End else Alignment.Start) {
        Muted(label); Text(v, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = c)
    }
}

@Composable
private fun Ledger(label: String, v: String, c: Color = Color.Unspecified, bold: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(vertical = 1.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 13.sp, modifier = Modifier.weight(1f), fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal)
        Text(v, fontSize = 14.sp, fontWeight = if (bold) FontWeight.Bold else FontWeight.SemiBold, color = c)
    }
}

/** Колонки таблицы месяцев — как в исходной таблице. */
private val cols = listOf("Доход", "Кредиты", "Постоянные", "Досрочка", "Траты по плану", "Накопления, цели", "На жизнь", "Резерв ±", "Остаток на счетах", "Долг всего", "Гашу досрочно")

private data class TRow(val label: String, val vals: List<Long>, val endDrop: Boolean, val manualLive: Boolean = false,
    /** на какие кредиты досрочка в этом месяце и какие кредиты в нём закрываются */
    val pre: List<Pair<String, Long>> = emptyList(), val closes: List<String> = emptyList())

/** досрочка месяца по кредитам и закрытия */
private fun preInfo(r: Result, m: Int): Pair<List<Pair<String, Long>>, List<String>> =
    r.sim.tracks.filter { (it.months.getOrNull(m)?.prepay ?: 0.0) > 0.5 }.sortedByDescending { it.months[m].prepay }.map { it.loan.title to it.months[m].prepay.roundToLong() } to
        r.sim.tracks.filter { it.closeMonth == m }.map { it.loan.title }

private fun monthRow(m: MonthSum, r: Result? = null) = TRow(monthShort(m.ym), listOf(m.income, m.loanPay, m.bills, m.prepay, m.plans, m.save + m.fund, m.live, m.endMoney - m.startMoney, m.endMoney, m.debtAll, m.debtStrategy), m.endMoney < m.startMoney, m.periods.any { it.liveIsManual },
    r?.let { preInfo(it, m.m).first } ?: emptyList(), r?.let { preInfo(it, m.m).second } ?: emptyList())

private fun periodRow(p: ru.vitaly.budget.engine.Period) = TRow("${p.start.dayOfMonth}–${p.end.dayOfMonth}", listOf(p.income, p.loanPay, p.bills, p.prepay, p.plans, p.save + p.fund, p.live, p.endMoney - p.startMoney, p.endMoney, p.debtAllEnd, p.debtStrategyEnd), p.endMoney < p.startMoney, p.liveIsManual)

@Composable
private fun TableRowView(hs: ScrollState, vis: List<Int>, current: Boolean, past: Boolean?, row: TRow?, header: Boolean = false, sub: Boolean = false, selected: Boolean = false, onClick: (() -> Unit)? = null) {
    val bg = when {
        header -> MaterialTheme.colorScheme.background
        selected -> C.acc.copy(alpha = .32f)
        current -> C.acc.copy(alpha = .16f)
        sub -> MaterialTheme.colorScheme.surfaceContainerHigh
        else -> MaterialTheme.colorScheme.surfaceContainer
    }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(Modifier.fillMaxWidth().background(bg).then(if (onClick != null) Modifier.clickable { onClick() } else Modifier).padding(vertical = if (header) 4.dp else 7.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(if (header) "Месяц" else row!!.label, Modifier.width(74.dp).padding(start = if (sub) 18.dp else 6.dp), fontSize = if (header) 10.sp else 13.sp,
            fontWeight = if (header || sub) FontWeight.Normal else FontWeight.Bold, color = if (header || past == true) muted else MaterialTheme.colorScheme.onSurface, maxLines = 1)
        Row(Modifier.horizontalScroll(hs), verticalAlignment = Alignment.CenterVertically) {
            vis.forEach { i -> val c = cols[i]
                val w = if (i == 7 || i == 8) 92.dp else 84.dp
                if (i == 3) PrepayInfoCell(header, row)
                if (header) Text(c, Modifier.width(w).padding(end = 6.dp), fontSize = 10.sp, color = muted, textAlign = TextAlign.End, maxLines = 2, lineHeight = 11.sp)
                else {
                    val v = row!!.vals[i]
                    val color = when (i) {
                        0 -> C.live
                        5 -> C.tiles[6]
                        6 -> C.live
                        7 -> if (v < 0) C.bill else C.pre
                        8 -> if (row.endDrop) C.bill else MaterialTheme.colorScheme.onSurface
                        9, 10 -> C.pay
                        else -> MaterialTheme.colorScheme.onSurface
                    }
                    Row(Modifier.width(w).padding(end = 6.dp), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                        if (i == 6 && row.manualLive) { Icon(Icons.Filled.Lock, "задано вручную", Modifier.size(12.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant); Spacer(Modifier.width(3.dp)) }
                        Text(if (v == 0L) "—" else if (i >= 9) thousands(v) else if (i == 7) signed(v) else money(v), fontSize = if (sub) 12.sp else 13.sp,
                            textAlign = TextAlign.End, color = if (past == true) color.copy(alpha = .6f) else color, fontWeight = if (i in 6..8) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1)
                    }
                }
            }
        }
    }
}

/** Закреплённая сводка по месяцу или периоду. */
@Composable
private fun DetailPane(vm: AppVM, s: AppState, r: Result, m: MonthSum, p: ru.vitaly.budget.engine.Period?) {
    val title = if (p != null) "${d(p.start)} – ${d(p.end)} · ${p.label}" else monthName(m.ym)
    val start = p?.startMoney ?: m.startMoney
    val inc = p?.income ?: m.income
    val loans = p?.loanPay ?: m.loanPay
    val bills = p?.bills ?: m.bills
    val pre = p?.prepay ?: m.prepay
    val other = p?.let { it.plans + it.save + it.fund } ?: (m.plans + m.save + m.fund)
    val live = p?.live ?: m.live
    val end = p?.endMoney ?: m.endMoney
    val debt = p?.debtAllEnd ?: m.debtAll
    val debtS = p?.debtStrategyEnd ?: m.debtStrategy
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(bottom = 6.dp)
        .background(MaterialTheme.colorScheme.surfaceContainer, androidx.compose.foundation.shape.RoundedCornerShape(14.dp)).padding(12.dp)) {
        var wf by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(true) }
        val hint = if (end >= start) "К концу ${if (p != null) "периода" else "месяца"} остаток на счетах вырастет на ${money(end - start)}: доход больше расходов, разница откладывается в резерв."
            else "Расходы больше дохода на ${money(start - end)} — они покрываются остатком на счетах, оставшимся с прошлых месяцев (берём из резерва)."
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.weight(1f))
            if (p != null) { Pill("операции ›", C.acc) { vm.go(Route.PeriodR(p.idx)) }; Spacer(Modifier.width(4.dp)) }
            Icon(if (wf) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, if (wf) "Свернуть график" else "Показать график",
                Modifier.size(32.dp).clip(CircleShape).clickable { wf = !wf }.padding(4.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (wf) Waterfall(start, inc, loans, bills, pre, other, end, hint)
        else {
            Row(Modifier.padding(top = 2.dp)) {
                Column(Modifier.weight(1f).padding(end = 8.dp)) { Cell2("На начало", money(start)); Cell2("+ Доход", money(inc), C.live) }
                Column(Modifier.weight(1f).padding(start = 8.dp)) { Cell2("− На жизнь", money(live), C.live); Cell2("= На конец", money(end), if (end < start) C.bill else MaterialTheme.colorScheme.onSurface, true) }
            }
            Explain(hint, Modifier.padding(top = 2.dp))
        }
    }
}

@Composable
private fun Cell2(label: String, v: String, c: Color = Color.Unspecified, bold: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(vertical = 1.dp)) {
        Text(label, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f), maxLines = 1)
        Text(v, fontSize = 13.sp, fontWeight = if (bold) FontWeight.Bold else FontWeight.SemiBold, color = c, maxLines = 1)
    }
}

/** Диаграмма по месяцам: куда уходят деньги, доход и остаток на счетах. */
@Composable
fun MonthsChart(r: Result, sel: YearMonth?, onPick: (YearMonth) -> Unit) {
    val cur = r.now.period.m.coerceIn(0, (r.months.size - 1).coerceAtLeast(0))
    var window by remember { mutableIntStateOf((cur - 1).coerceAtLeast(0)) }
    fun spentOf(m: MonthSum) = m.periods.sumOf { if (it.snapshotDate != null) it.spentKnown else it.purchases }
    Card(Modifier.swipe({ window = (window - 6).coerceAtLeast(0) }, { window = (window + 6).coerceAtMost((r.months.size - 12).coerceAtLeast(0)) })) {
        val ms = r.months.drop(window).take(12)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("‹", fontSize = 22.sp, modifier = Modifier.clickable { window = (window - 6).coerceAtLeast(0) }.padding(horizontal = 10.dp))
            Text(if (ms.isNotEmpty()) "${monthShort(ms.first().ym)} – ${monthShort(ms.last().ym)}" else "", Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelLarge)
            Text("›", fontSize = 22.sp, modifier = Modifier.clickable { window = (window + 6).coerceAtMost((r.months.size - 12).coerceAtLeast(0)) }.padding(horizontal = 10.dp))
        }
        StackedBars(
            ms.map { m -> listOf((m.loanPay + m.bills) to C.pay, m.plans to C.big, (m.prepay + m.save + m.fund) to C.pre,
                (if (m.m < cur) spentOf(m) else m.live) to C.live) },
            lines = listOf(ms.map { it.income } to MaterialTheme.colorScheme.onSurface, ms.map { it.endMoney.coerceAtLeast(0) } to C.acc),
            selected = ms.indexOfFirst { it.ym == sel },
        )
        Row { ms.forEach { m -> Text(m.ym.month.getDisplayName(java.time.format.TextStyle.NARROW_STANDALONE, java.util.Locale("ru")), fontSize = 10.sp,
            modifier = Modifier.weight(1f).clickable { onPick(m.ym) }, color = if (m.ym == sel) C.acc else MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center) } }
        Spacer(Modifier.height(4.dp))
        FlowRow {
            listOf(C.pay to "обязательное", C.big to "траты по плану", C.pre to "досрочка, накопления", C.live to "на жизнь").forEach { (c, t) ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(end = 10.dp, bottom = 2.dp)) { Dot(c, 8.dp); Spacer(Modifier.width(4.dp)); Text(t, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1) }
            }
        }
        Muted("Сплошная линия — доход, пунктир — остаток на счетах к концу месяца. В прошлых месяцах зелёное — фактические траты. Нажми на месяц или листай вбок.")
    }
}


/** Водопад месяца: начало → доход → расходы → конец, без разрывов.
 *  Резерв — двухцветный крайний столбик: берём — у «начала» сверху оранжевая часть, которая уйдёт в этот месяц
 *  (снизу — то, что останется к концу); откладываем — у «конца» сверху синяя прибавка к тому, что было в начале. */
@Composable
fun Waterfall(start: Long, inc: Long, loans: Long, bills: Long, pre: Long, other: Long, end: Long, hint: String = "") {
    data class B(val label: String, val from: Long, val to: Long, val color: Color, val text: String)
    val reserve = end - start
    val flows = ArrayList<B>()
    var run = start
    if (inc >= 500) { flows.add(B("доход", run, run + inc, C.live, "+" + shortK(inc))); run += inc }
    val live = start + inc - loans - bills - pre - other - end
    listOf(Triple("кредиты", loans, C.pay), Triple("постоян.", bills, C.bill), Triple("досрочка", pre, C.pre), Triple("по плану", other, C.tiles[4]), Triple("на жизнь", live, C.live.copy(alpha = .6f)))
        .forEach { (l, v, c) -> if (kotlin.math.abs(v) >= 500) { flows.add(B(l, run - v, run, c, "−" + shortK(v))); run -= v } }
    val all = listOf(0L, start, end) + flows.flatMap { listOf(it.from, it.to) }
    val mx = all.max().coerceAtLeast(1); val mn = all.min()
    val ink = MaterialTheme.colorScheme.onSurface.toArgb()
    val muted = MaterialTheme.colorScheme.onSurfaceVariant.toArgb()
    val n = flows.size + 2
    androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(140.dp).padding(top = 2.dp)) {
        val top = 14.dp.toPx(); val bottom = 16.dp.toPx()
        val h = size.height - top - bottom
        fun y(v: Long) = top + h * (mx - v).toFloat() / (mx - mn)
        val slot = size.width / n; val bw = slot * .68f
        val pv = android.graphics.Paint().apply { isAntiAlias = true; textSize = 9.sp.toPx(); color = ink; textAlign = android.graphics.Paint.Align.CENTER }
        val pw = android.graphics.Paint(pv).apply { color = android.graphics.Color.WHITE }
        val pl = android.graphics.Paint(pv).apply { color = muted }
        fun cx(i: Int) = i * slot + slot / 2
        fun bar(i: Int, a: Long, b: Long, c: Color) {
            val x = i * slot + (slot - bw) / 2
            val y1 = y(maxOf(a, b)); val y2 = y(minOf(a, b))
            drawRoundRect(c, androidx.compose.ui.geometry.Offset(x, y1), androidx.compose.ui.geometry.Size(bw, (y2 - y1).coerceAtLeast(2f)), androidx.compose.ui.geometry.CornerRadius(3.dp.toPx()))
        }
        fun txt(t: String, i: Int, yy: Float, p: android.graphics.Paint) = drawContext.canvas.nativeCanvas.drawText(t, cx(i), yy, p)
        // начало
        if (reserve < 0) {
            bar(0, 0, end, C.res); bar(0, end, start, C.big)
            if (y(end) - y(start) > 12.dp.toPx()) txt("−" + shortK(-reserve), 0, (y(start) + y(end)) / 2 + 3.dp.toPx(), pw)
        } else bar(0, 0, start, C.res)
        txt(shortK(start), 0, y(start) - 3.dp.toPx(), pv); txt("начало", 0, size.height - 3.dp.toPx(), pl)
        // движение денег
        flows.forEachIndexed { k, b ->
            val i = k + 1
            bar(i, b.from, b.to, b.color)
            txt(b.text, i, y(maxOf(b.from, b.to)) - 3.dp.toPx(), pv); txt(b.label, i, size.height - 3.dp.toPx(), pl)
        }
        // конец
        val last = n - 1
        if (reserve > 0) {
            bar(last, 0, start, C.res); bar(last, start, end, C.acc)
            if (y(start) - y(end) > 12.dp.toPx()) txt("+" + shortK(reserve), last, (y(start) + y(end)) / 2 + 3.dp.toPx(), pw)
        } else bar(last, 0, end, C.res)
        txt(shortK(end), last, y(end) - 3.dp.toPx(), pv); txt("конец", last, size.height - 3.dp.toPx(), pl)
    }
    var open by remember { mutableStateOf(false) }
    if (reserve != 0L) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable { open = !open }.padding(top = 2.dp)) {
        Dot(if (reserve < 0) C.big else C.acc, 8.dp); Spacer(Modifier.width(6.dp))
        Text(if (reserve < 0) "взять из резерва ${money(-reserve)}" else "отложить в резерв ${money(reserve)}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(6.dp))
        Icon(Icons.Outlined.Info, "Пояснение", Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (open && hint.isNotEmpty()) Muted(hint, Modifier.padding(top = 2.dp))
}


/** Узкая колонка после «Досрочки»: ⓘ — на какие кредиты досрочка; флажок — в этом месяце кредит закрывается. */
@Composable
private fun PrepayInfoCell(header: Boolean, row: TRow?) {
    var open by remember { mutableStateOf(false) }
    Box(Modifier.width(26.dp), contentAlignment = Alignment.Center) {
        if (!header && row != null && (row.pre.isNotEmpty() || row.closes.isNotEmpty())) {
            val closes = row.closes.isNotEmpty()
            Box(Modifier.size(22.dp).clip(androidx.compose.foundation.shape.CircleShape)
                .background(if (closes) C.live else androidx.compose.ui.graphics.Color.Transparent).clickable { open = true }, contentAlignment = Alignment.Center) {
                Icon(if (closes) Icons.Filled.Flag else Icons.Outlined.Info, "досрочка", Modifier.size(if (closes) 14.dp else 16.dp),
                    tint = if (closes) androidx.compose.ui.graphics.Color.White else C.pre)
            }
            if (open) androidx.compose.material3.AlertDialog(onDismissRequest = { open = false },
                confirmButton = { androidx.compose.material3.TextButton(onClick = { open = false }) { Text("Понятно") } },
                title = { Text("Досрочка · ${row.label.removePrefix("▾ ").removePrefix("▸ ")}") },
                text = {
                    Column {
                        if (row.pre.isEmpty()) Muted("Досрочки нет.")
                        row.pre.forEach { (t, a) -> KV(t, money(a) + " ₽") }
                        if (closes) Text("🏁 Закрывается: " + row.closes.joinToString(", "), fontWeight = FontWeight.Bold, color = C.live, modifier = Modifier.padding(top = 8.dp))
                        if (closes) Muted("Со следующего месяца его платёж добавится к досрочке следующего по очереди кредита.")
                    }
                })
        }
    }
}
