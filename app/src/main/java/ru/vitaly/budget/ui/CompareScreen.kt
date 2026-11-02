package ru.vitaly.budget.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.vitaly.budget.data.AppState
import ru.vitaly.budget.engine.Engine
import ru.vitaly.budget.engine.Result
import java.time.YearMonth

/** Текущий профиль рядом с другим: долги, переплата, когда свободен, сколько на жизнь. */
@Composable
fun CompareScreen(vm: AppVM, s: AppState, r: Result, otherId: String) {
    val pr by vm.repo.profiles.collectAsState()
    val nameA = pr.list.firstOrNull { it.id == pr.active }?.name ?: "Текущий"
    val nameB = pr.list.firstOrNull { it.id == otherId }?.name ?: "Другой"
    var rb by remember(otherId) { mutableStateOf<Result?>(null) }
    LaunchedEffect(otherId) { rb = withContext(Dispatchers.Default) { runCatching { Engine.compute(vm.repo.peek(otherId)) }.getOrNull() } }
    val b = rb
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
        if (b == null) { Muted("Считаю…"); return@Column }
        val cur = YearMonth.from(r.today)
        fun at(x: Result, ym: YearMonth) = x.months.firstOrNull { it.ym == ym }
        val endA = r.allFinish ?: r.months.last().ym
        val endB = b.allFinish ?: b.months.last().ym
        val last = maxOf(endA, endB).plusMonths(2)
        val xs = generateSequence(cur) { it.plusMonths(1) }.takeWhile { !it.isAfter(last) }.toList()
            .filter { at(r, it) != null || at(b, it) != null }
        Card {
            Text("Все долги", fontWeight = FontWeight.Bold)
            if (xs.size >= 2) ProChart(listOf(
                ChartSeries(nameA, xs.map { (at(r, it)?.debtAll ?: 0L).toDouble() }, C.pre, area = true),
                ChartSeries(nameB, xs.map { (at(b, it)?.debtAll ?: 0L).toDouble() }, C.big, dashed = true),
            ), xs, 200.dp)
        }
        Card {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.weight(1.3f))
                Text(nameA, Modifier.weight(1f), fontWeight = FontWeight.Bold, textAlign = TextAlign.End, maxLines = 2, fontSize = 13.sp)
                Text(nameB, Modifier.weight(1f), fontWeight = FontWeight.Bold, textAlign = TextAlign.End, maxLines = 2, fontSize = 13.sp)
            }
            @Composable fun row(t: String, a: String, bb: String, better: Int = 0) = Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(t, Modifier.weight(1.3f), fontSize = 13.sp)
                Text(a, Modifier.weight(1f), textAlign = TextAlign.End, fontWeight = if (better < 0) FontWeight.Bold else FontWeight.Normal, color = if (better < 0) C.live else androidx.compose.ui.graphics.Color.Unspecified)
                Text(bb, Modifier.weight(1f), textAlign = TextAlign.End, fontWeight = if (better > 0) FontWeight.Bold else FontWeight.Normal, color = if (better > 0) C.live else androidx.compose.ui.graphics.Color.Unspecified)
            }
            fun cmp(a: Long, bb: Long, lowerBetter: Boolean) = if (a == bb) 0 else if ((a < bb) == lowerBetter) -1 else 1
            val dA = at(r, cur)?.debtAll ?: 0; val dB = at(b, cur)?.debtAll ?: 0
            row("Долги сейчас", money(dA), money(dB), cmp(dA, dB, true))
            row("Переплата процентами", money(r.overpay), money(b.overpay), cmp(r.overpay, b.overpay, true))
            fun fin(x: Result) = x.allFinish?.let { monthShort(it) } ?: "—"
            val fa = r.allFinish?.let { it.year * 12 + it.monthValue }?.toLong() ?: Long.MAX_VALUE
            val fb = b.allFinish?.let { it.year * 12 + it.monthValue }?.toLong() ?: Long.MAX_VALUE
            row("Все долги закрыты", fin(r), fin(b), cmp(fa, fb, true))
            fun avg(x: Result, f: (ru.vitaly.budget.engine.MonthSum) -> Long): Long {
                val ms = x.months.filter { !it.ym.isBefore(cur) }.take(12); return if (ms.isEmpty()) 0 else ms.sumOf(f) / ms.size
            }
            val lA = avg(r) { it.live }; val lB = avg(b) { it.live }
            row("На жизнь в месяц (12 мес.)", money(lA), money(lB), cmp(lA, lB, false))
            val pA = avg(r) { it.prepay }; val pB = avg(b) { it.prepay }
            row("Досрочка в месяц", money(pA), money(pB))
            val iA = avg(r) { it.income }; val iB = avg(b) { it.income }
            row("Доход в месяц", money(iA), money(iB), cmp(iA, iB, false))
            Muted("Зелёным — что лучше. Средние — за ближайшие 12 месяцев.", Modifier.padding(top = 6.dp))
        }
    }
}
