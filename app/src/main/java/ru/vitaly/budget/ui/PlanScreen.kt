package ru.vitaly.budget.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.vitaly.budget.data.AppState
import ru.vitaly.budget.engine.ItemKind
import ru.vitaly.budget.engine.Period
import ru.vitaly.budget.engine.Result

@Composable
fun PlanScreen(vm: AppVM, s: AppState, r: Result) {
    var expanded by remember { mutableStateOf(setOf(r.now.period.m)) }
    var window by remember { mutableIntStateOf((r.now.period.m / 12) * 12) }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp), contentPadding = PaddingValues(bottom = 96.dp)) {
        item {
            Card {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("‹", fontSize = 22.sp, modifier = Modifier.clickable { window = (window - 12).coerceAtLeast(0) }.padding(horizontal = 8.dp))
                    val ms = r.months.drop(window).take(12)
                    Text(if (ms.isNotEmpty()) "${monthShort(ms.first().ym)} – ${monthShort(ms.last().ym)}" else "", modifier = Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                    Text("›", fontSize = 22.sp, modifier = Modifier.clickable { window = (window + 12).coerceAtMost(r.months.size - 12) }.padding(horizontal = 8.dp))
                }
                val ms = r.months.drop(window).take(12)
                StackedBars(
                    ms.map { m -> listOf(m.loanPay to C.pay, m.bills to C.bill, m.prepay to C.pre, m.plans to C.big, m.save to C.tiles[6], m.live to C.live) },
                    lines = listOf(ms.map { it.debtStrategy } to MaterialTheme.colorScheme.onSurface, ms.map { it.debtAll } to MaterialTheme.colorScheme.onSurface),
                    selected = r.now.period.m - window,
                )
                Row { ms.forEach { Text(it.ym.month.getDisplayName(java.time.format.TextStyle.NARROW_STANDALONE, java.util.Locale("ru")), fontSize = 10.sp, modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center) } }
                Muted("столбик — куда уходит доход месяца · линии — долг досрочный и общий (пунктир)")
            }
        }
        items(r.months, key = { it.m }) { m ->
            val open = m.m in expanded
            Card(border = if (m.m == r.now.period.m) C.acc else null, onClick = { expanded = if (open) expanded - m.m else expanded + m.m }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(monthName(m.ym), fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Text("на жизнь ", style = MaterialTheme.typography.bodySmall); Text(money(m.live), fontWeight = FontWeight.Bold, color = C.live)
                }
                Spacer(Modifier.height(6.dp))
                StackBar(listOf(m.loanPay to C.pay, m.bills to C.bill, m.prepay to C.pre, m.plans to C.big, m.save to C.tiles[6], m.live to C.live,
                    (m.endMoney - m.startMoney).coerceAtLeast(0) to C.res), 10.dp)
                Spacer(Modifier.height(4.dp))
                val notes = buildList {
                    add("доход ${money(m.income)}")
                    if (m.prepay > 0) add("⚡ досрочно ${money(m.prepay)}")
                    if (m.save > 0) add("🌱 в накопления ${money(m.save)}")
                    m.periods.flatMap { it.items }.filter { it.kind == ItemKind.PLAN }.forEach { add("${it.emoji} ${it.title} ${money(it.amount)}") }
                    add("долг ${thousands(m.debtStrategy)} / ${thousands(m.debtAll)}")
                }
                Muted(notes.joinToString(" · "))
                if (m.closed.isNotEmpty()) Muted("✓ закрыт: " + m.closed.joinToString(", "), color = C.live)
                if (m.periods.any { it.endMoney < 0 }) Muted("⚠ в одном из периодов деньги уходят в минус", color = C.pay)
                if (open) {
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        m.periods.forEach { p -> MiniPeriod(p, Modifier.weight(1f)) { vm.go(Route.PeriodR(p.idx)) } }
                    }
                }
            }
        }
    }
}

@Composable
fun MiniPeriod(p: Period, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.outlineVariant).clickable { onClick() }.padding(8.dp)) {
        Muted("${p.start.dayOfMonth}–${p.end.dayOfMonth}" + if (p.items.any { it.kind == ItemKind.PLAN }) " 🛍" else "")
        Text(money(p.live), fontWeight = FontWeight.Bold)
        Muted(p.label)
        Muted("резерв ${money(p.endMoney)}", color = if (p.endMoney < 0) C.pay else null)
    }
}
