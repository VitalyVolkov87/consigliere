package ru.vitaly.budget.ui

import androidx.compose.foundation.clickable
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.vitaly.budget.data.AppState
import ru.vitaly.budget.engine.MonthSum
import ru.vitaly.budget.engine.Result
import java.time.YearMonth

/** Главный экран: все месяцы — прошлые, текущий, будущие. */
@Composable
fun MonthsScreen(vm: AppVM, s: AppState, r: Result) {
    val cur = r.now.period.m.coerceIn(0, (r.months.size - 1).coerceAtLeast(0))
    var open by remember { mutableStateOf(setOf(cur)) }
    var window by remember { mutableIntStateOf((cur - 1).coerceAtLeast(0)) }
    val list = rememberLazyListState(initialFirstVisibleItemIndex = 0)
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp), state = list, contentPadding = PaddingValues(bottom = 96.dp)) {
        item {
            Card(Modifier.swipe({ window = (window - 6).coerceAtLeast(0) }, { window = (window + 6).coerceAtMost((r.months.size - 12).coerceAtLeast(0)) })) {
                val ms = r.months.drop(window).take(12)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("‹", fontSize = 22.sp, modifier = Modifier.clickable { window = (window - 6).coerceAtLeast(0) }.padding(horizontal = 10.dp))
                    Text(if (ms.isNotEmpty()) "${monthShort(ms.first().ym)} – ${monthShort(ms.last().ym)}" else "", Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelLarge)
                    Text("›", fontSize = 22.sp, modifier = Modifier.clickable { window = (window + 6).coerceAtMost((r.months.size - 12).coerceAtLeast(0)) }.padding(horizontal = 10.dp))
                }
                StackedBars(
                    ms.map { m -> spendParts(m).map { it.third.coerceAtLeast(0) to it.first } },
                    lines = listOf(ms.map { it.income } to MaterialTheme.colorScheme.onSurface),
                    selected = cur - window,
                )
                Row { ms.forEach { Text(it.ym.month.getDisplayName(java.time.format.TextStyle.NARROW_STANDALONE, java.util.Locale("ru")), fontSize = 10.sp, modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center) } }
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    listOf(C.pay to "обязательное", C.big to "покупки", C.pre to "досрочка, накопления", C.live to "на жизнь").forEach { (c, t) ->
                        Row(verticalAlignment = Alignment.CenterVertically) { Dot(c, 8.dp); Spacer(Modifier.width(4.dp)); Text(t, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
                Muted("Линия — доход месяца. Столбик — куда он уходит.")
            }
        }
        item {
            Card(bg = C.res.copy(alpha = .12f)) {
                Text("🏦 Запас", fontWeight = FontWeight.Bold)
                Muted("Деньги, которые переходят из месяца в месяц. В месяцы с большим доходом (или без крупных трат) он пополняется, в трудные — из него берётся недостающее. " +
                    "Сейчас: ${money(r.months.getOrNull(cur)?.startMoney ?: 0)} ₽ на начало месяца. У каждого месяца ниже — запас на начало месяца → на конец месяца.")
            }
        }
        itemsIndexed(r.months, key = { _, m -> m.m }) { i, m ->
            MonthCard(vm, r, m, i == cur, i < cur, i in open) { open = if (i in open) open - i else open + i }
        }
        item { Muted("Учёт ведётся с ${monthName(r.start).lowercase()}: раньше данных нет. Прожитые месяцы остаются здесь.", Modifier.padding(8.dp)) }
    }
    LaunchedEffect(Unit) { if (cur > 0) list.scrollToItem(cur + 2) }
}

/** Куда уходит доход месяца. */
fun spendParts(m: MonthSum): List<Triple<Color, String, Long>> = listOf(
    Triple(C.pay, "Платежи по кредитам", m.loanPay), Triple(C.bill, "Постоянные платежи", m.bills),
    Triple(C.big, "Покупки по плану", m.plans), Triple(C.pre, "Досрочное погашение", m.prepay),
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
        Row {
            MonthCell("доход", "+" + money(m.income), C.live)
            MonthCell("платежи, покупки", "−" + money(m.loanPay + m.bills + m.plans + m.prepay + m.save + m.fund), MaterialTheme.colorScheme.onSurface)
            MonthCell("на жизнь", money(m.live), C.live)
            val dr = m.endMoney - m.startMoney
            MonthCell(if (dr >= 0) "в запас" else "из запаса", (if (dr >= 0) "+" else "−") + money(kotlin.math.abs(dr)), if (dr >= 0) C.res else C.bill, end = true)
        }
        Spacer(Modifier.height(6.dp))
        StackBar(spendParts(m).map { it.third.coerceAtLeast(0) to it.first } + ((m.endMoney - m.startMoney).coerceAtLeast(0) to C.res), 10.dp)
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("🏦 Запас: на начало → на конец месяца", fontSize = 13.sp, modifier = Modifier.weight(1f))
            Text("${money(m.startMoney)}  →  ${money(m.endMoney)}", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = if (m.endMoney < m.startMoney) C.bill else MaterialTheme.colorScheme.onSurface)
        }
        if (past || current) Muted(if (spent > 0) "потрачено на жизнь: ${money(spent)} из ${money(m.live)}" else "трат не записано", Modifier.padding(top = 4.dp))
        if (m.closed.isNotEmpty()) Muted("🎉 закрываются: ${m.closed.joinToString()}", Modifier.padding(top = 4.dp), color = C.live)
        if (expanded) {
            Spacer(Modifier.height(8.dp))
            KV("+ Доход", money(m.income), vColor = C.live)
            spendParts(m).filter { it.third != 0L }.forEach { (c, t, v) ->
                Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Dot(c); Spacer(Modifier.width(8.dp))
                    Text(t, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Text(money(v), fontWeight = FontWeight.SemiBold)
                }
            }
            val dr = m.endMoney - m.startMoney
            if (dr >= 0) KV("Отложено в запас", money(dr), vColor = C.res) else KV("Взято из запаса", money(-dr), vColor = C.bill)
            KV("Запас: на начало → на конец месяца", "${money(m.startMoney)} → ${money(m.endMoney)}", bold = true)
            Muted(if (dr >= 0) "Доход месяца больше расходов — остаток переходит в запас и пригодится в месяцы, где доход меньше (например, после крупных покупок или месяца без аванса)."
                else "В этом месяце расходы больше дохода — недостающее берётся из запаса, накопленного раньше.")
            Spacer(Modifier.height(6.dp))
            Text("Периоды между выплатами", fontWeight = FontWeight.SemiBold)
            m.periods.forEach { p ->
                Row(Modifier.fillMaxWidth().clickable { vm.go(Route.PeriodR(p.idx)) }.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${d(p.start)}–${d(p.end)}", fontWeight = if (p.idx == r.now.period.idx) FontWeight.Bold else FontWeight.Normal, modifier = Modifier.weight(1f))
                    if (p.income > 0) Text("+${money(p.income)}  ", color = C.live, fontSize = 13.sp)
                    Text("на жизнь ${money(p.live)}", fontSize = 13.sp)
                    Text("  ›", color = C.acc)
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
