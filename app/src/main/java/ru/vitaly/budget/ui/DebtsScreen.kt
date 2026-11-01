package ru.vitaly.budget.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.vitaly.budget.data.*
import ru.vitaly.budget.engine.Engine
import ru.vitaly.budget.engine.Result
import java.time.YearMonth
import kotlin.math.roundToLong

private fun kindEmoji(k: LoanKind) = when (k) { LoanKind.CREDIT -> "🏦"; LoanKind.MORTGAGE -> "🏠"; LoanKind.CARD -> "💳"; LoanKind.FRIEND -> "🤝" }

@Composable
fun DebtsScreen(vm: AppVM, s: AppState, r: Result) {
    val m0 = r.now.period.m
    val cur = r.months.getOrNull(m0)
    val dS = cur?.debtStrategy ?: 0; val dA = cur?.debtAll ?: 0
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp), contentPadding = PaddingValues(bottom = 96.dp)) {
        item {
            Card {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val tot = dA.coerceAtLeast(1).toFloat()
                    Ring(listOf(dS / tot to C.pre, (dA - dS) / tot to C.pay.copy(alpha = .55f)), size = 120.dp, stroke = 14.dp) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) { Muted("все долги"); Text(mln(dA), fontWeight = FontWeight.Bold, fontSize = 16.sp) }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) { Dot(C.pre); Spacer(Modifier.width(6.dp)); KV("Досрочно", mln(dS), bold = true) }
                        Row(verticalAlignment = Alignment.CenterVertically) { Dot(C.pay.copy(alpha = .55f)); Spacer(Modifier.width(6.dp)); KV("По графику", mln(dA - dS)) }
                        r.strategyFinish.values.firstOrNull()?.let { Muted("Свободен от досрочных"); Text(monthName(it), fontWeight = FontWeight.Bold, fontSize = 18.sp) }
                        Muted("экономия ${money(r.overpayNoPrepay - r.overpay)} ₽", color = C.live)
                    }
                }
            }
        }
        s.strategies.forEach { st ->
            val ls = s.loans.filter { it.strategyId == st.id && it.priority > 0 }.sortedBy { it.priority }
            item { Section("${st.emoji} ${st.name} · ${money(st.monthly)}/мес" + (st.startMonth?.let { " с ${monthShort(YearMonth.parse(it))}" } ?: ""), "планировщик ›", onRight = { vm.go(Route.PlannerR(st.id)) }) }
            item {
                Card(onClick = { vm.go(Route.PlannerR(st.id)) }) {
                    Gantt(ls.map { l -> l.title to (r.sim.tracks.firstOrNull { it.loan.id == l.id }?.closeMonth ?: Engine.LOAN_MONTHS) }, r.start)
                }
            }
            item {
                Card {
                    ls.forEach { l -> LoanRow(vm, r, l) }
                }
            }
        }
        val others = s.loans.filter { it.strategyId == null || it.priority <= 0 }
        if (others.isNotEmpty()) {
            item { Section("Только по графику") }
            item { Card { others.forEach { l -> LoanRow(vm, r, l) } } }
        }
        item {
            PrimaryButton("+ Добавить долг") { vm.go(Route.LoanR(null)) }
            Spacer(Modifier.height(4.dp))
            KV("Переплата с досрочками", rub(r.overpay)); KV("Переплата без досрочек", rub(r.overpayNoPrepay))
        }
    }
}

@Composable
fun LoanRow(vm: AppVM, r: Result, l: Loan) {
    val t = r.sim.tracks.firstOrNull { it.loan.id == l.id }
    val curM = r.now.period.m
    val bal = if (l.kind == LoanKind.CARD) r.cardNow[l.id] ?: l.balance else (t?.balanceAfter(curM - 1)?.roundToLong() ?: l.balance)
    val close = t?.closeMonth?.let { r.start.plusMonths(it.toLong()) }
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        KV("${kindEmoji(l.kind)} ${if (l.priority > 0 && l.strategyId != null) "${l.priority} · " else ""}${l.title}", money(bal), bold = true,
            sub = if (l.kind == LoanKind.CARD) cardSub(r, l) else listOfNotNull(if (l.payment > 0) "платёж ${money(l.payment)} · ${l.day}-го" else null, close?.let { "→ ${monthShort(it)}" }, l.note.ifEmpty { null }).joinToString(" · "),
            onClick = { vm.go(Route.LoanR(l.id)) })
        val frac = if (l.balance > 0) (1f - bal.toFloat() / l.balance) else 1f
        ProgressBar(frac, if (l.strategyId != null) C.pre else C.pay.copy(alpha = .55f), height = 6.dp)
    }
}

@Composable
fun Gantt(rows: List<Pair<String, Int>>, start: YearMonth) {
    val maxM = (rows.maxOfOrNull { it.second } ?: 12).coerceAtMost(Engine.LOAN_MONTHS).coerceAtLeast(12) + 2
    val grid = MaterialTheme.colorScheme.outlineVariant
    Column {
        Row { Spacer(Modifier.width(96.dp)); Box(Modifier.weight(1f)) {
            Row { val years = (0..maxM step 12).map { start.plusMonths(it.toLong()).year }; years.forEach { Text("$it", fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f)) } }
        } }
        rows.forEach { (name, close) ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 3.dp)) {
                Text(name, fontSize = 11.sp, modifier = Modifier.width(96.dp), maxLines = 1)
                Canvas(Modifier.weight(1f).height(10.dp)) {
                    drawRect(grid, Offset(0f, size.height / 2 - 1), Size(size.width, 2f))
                    val w = size.width * (close + 1).coerceAtMost(maxM) / maxM
                    drawRoundRect(C.pre, Offset.Zero, Size(w, size.height), CornerRadius(size.height / 2))
                }
            }
        }
        Muted("полоса — до месяца закрытия")
    }
}

@Composable
fun PlannerScreen(vm: AppVM, s: AppState, r: Result, sid: String) {
    val st = s.strategies.firstOrNull { it.id == sid } ?: return
    val ls = s.loans.filter { it.strategyId == sid && it.priority > 0 }.sortedBy { it.priority }
    val tracks = ls.mapNotNull { l -> r.sim.tracks.firstOrNull { it.loan.id == l.id } }
    val finish = tracks.maxOfOrNull { it.closeMonth ?: Engine.LOAN_MONTHS } ?: 0
    val horizon = (finish + 3).coerceAtMost(r.months.size).coerceAtLeast(6)
    var slider by remember(st.monthly) { mutableFloatStateOf(st.monthly.toFloat()) }
    val scen = remember(slider, s) { Engine.scenario(s, sid, slider.roundToLong()) }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp), contentPadding = PaddingValues(bottom = 40.dp)) {
        item {
            Card {
                FieldRow("Досрочка в месяц") { MoneyField(st.monthly, { v -> if (v != null) vm.update { a -> a.copy(strategies = a.strategies.map { if (it.id == sid) it.copy(monthly = v) else it }) } }) }
                var startText by remember(st.startMonth) { mutableStateOf(st.startMonth ?: "") }
                FieldRow("С месяца (гггг-мм)") {
                    TextFieldY(startText, { t -> startText = t
                        val ok = runCatching { YearMonth.parse(t) }.isSuccess
                        if (ok || t.isEmpty()) vm.update { a -> a.copy(strategies = a.strategies.map { if (it.id == sid) it.copy(startMonth = t.ifEmpty { null }) else it }) } }, Modifier.width(110.dp))
                }
                FieldRow("+ освободившиеся платежи") {
                    Pill(if (st.snowball) "вкл" else "выкл", C.live, filled = st.snowball) { vm.update { a -> a.copy(strategies = a.strategies.map { if (it.id == sid) it.copy(snowball = !it.snowball) else it }) } }
                }
            }
        }
        item { Section("Долг по кредитам стратегии") }
        item {
            Card {
                StackedArea(tracks.mapIndexed { i, t -> (0 until horizon).map { m -> t.balanceAfter(m) } to C.loanShades[i % C.loanShades.size] },
                    markers = tracks.mapNotNull { it.closeMonth })
                Row { Muted(monthShort(r.start), Modifier.weight(1f)); Muted(monthShort(r.start.plusMonths(horizon - 1L))) }
                tracks.forEachIndexed { i, t ->
                    Row(verticalAlignment = Alignment.CenterVertically) { Dot(C.loanShades[i % C.loanShades.size]); Spacer(Modifier.width(6.dp))
                        KV(t.loan.title, t.closeMonth?.let { "закрыт ${monthShort(r.start.plusMonths(it.toLong()))}" } ?: "—") }
                }
            }
        }
        item { Section("Обязательные платежи по кредитам в месяц") }
        item {
            Card {
                val vals = r.months.take(horizon).map { it.loanPay.toDouble() }
                LineChart(listOf(vals to C.pay), height = 90.dp)
                Row { Muted("${money(r.months.first().loanPay)} ₽", Modifier.weight(1f)); Muted("${money(r.months.getOrNull(horizon - 1)?.loanPay ?: 0)} ₽") }
            }
        }
        item { Section("Что если вносить другую сумму") }
        item {
            Card {
                Row(verticalAlignment = Alignment.Bottom) { Big(rub(slider.roundToLong() / 1000 * 1000), 24); Spacer(Modifier.width(8.dp)); Muted("в месяц") }
                Slider(slider, { slider = (it / 5000f).roundToLong() * 5000f }, valueRange = 0f..100000f)
                KV("Переплата по стратегии", rub(scen.first), bold = true)
                KV("Свободен", scen.second?.let { monthName(it) } ?: "—", bold = true)
                PrimaryButton("Применить к плану") { vm.update { a -> a.copy(strategies = a.strategies.map { if (it.id == sid) it.copy(monthly = slider.roundToLong()) else it }) } }
            }
        }
        item { Section("По месяцам (досрочку можно менять)") }
        items(horizon) { m ->
            val ms = r.months[m]
            val pre = ms.periods.sumOf { it.prepayByStrategy[sid] ?: 0 }
            val debt = tracks.sumOf { it.balanceAfter(m) }.roundToLong()
            val closed = tracks.filter { it.closeMonth == m }.map { it.loan.title }
            Card {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(monthShort(ms.ym), fontWeight = FontWeight.SemiBold, modifier = Modifier.width(64.dp))
                    Column(Modifier.weight(1f)) { Muted("платежи ${money(ms.loanPay)}"); Muted("долг ${thousands(debt)}") }
                    val k = "$sid|$m|2"
                    MoneyField(pre, { v -> vm.update { a -> a.copy(prepayOverride = if (v == null) a.prepayOverride - k else a.prepayOverride + (k to v)) } }, width = 96.dp)
                }
                if (closed.isNotEmpty()) Muted("✓ закрыт: ${closed.joinToString()}", color = C.live)
                if (s.prepayOverride.containsKey("$sid|$m|2")) Pill("по рекомендации", C.acc) { vm.update { a -> a.copy(prepayOverride = a.prepayOverride - "$sid|$m|2") } }
            }
        }
    }
}


fun graceEnd(l: Loan): java.time.LocalDate? = l.graceStart?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() }?.takeIf { l.graceDays > 0 }?.plusDays(l.graceDays.toLong())

fun cardSub(r: Result, l: Loan): String {
    val next = r.cardPays.firstOrNull { it.third == l.id && !it.first.isBefore(r.today) }
    val ge = graceEnd(l)
    return listOfNotNull(
        ge?.let { if (it.isBefore(r.today)) "льготный период закончился" else "без % до ${dy(it)}" },
        next?.let { "обязательный ${money(it.second)} · ${d(it.first)}" },
        (r.cardInterest[l.id] ?: 0L).takeIf { it > 0 }?.let { "проценты по плану ${money(it)}" } ?: "без процентов по плану",
    ).joinToString(" · ")
}
