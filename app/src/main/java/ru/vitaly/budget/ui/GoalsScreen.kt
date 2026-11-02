@file:OptIn(ExperimentalLayoutApi::class)

package ru.vitaly.budget.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.foundation.background
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.vitaly.budget.data.*
import ru.vitaly.budget.engine.Result
import java.time.LocalDate
import java.time.YearMonth

private val goalColors = listOf(Color(0xFF2FA36B), Color(0xFFF2A516), Color(0xFF8A63D2), Color(0xFF3E63DD), Color(0xFF0E7C86), Color(0xFFD0592F))
private fun goalColor(s: AppState, f: Fund) = goalColors[s.funds.indexOf(f).coerceAtLeast(0) % goalColors.size]

@Composable
fun ProgressRing(frac: Float, color: Color, size: Dp = 64.dp, label: String = "${(frac * 100).toInt()}%") {
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val st = 8.dp.toPx(); val sz = Size(this.size.width - st, this.size.height - st); val tl = Offset(st / 2, st / 2)
            drawArc(track, 0f, 360f, false, tl, sz, style = Stroke(st))
            drawArc(color, -90f, 360f * frac.coerceIn(0f, 1f), false, tl, sz, style = Stroke(st, cap = StrokeCap.Round))
        }
        Text(label, fontWeight = FontWeight.Bold, fontSize = 13.sp)
    }
}

/** Где лежат деньги цели: по счетам. */
fun goalByAccount(s: AppState, r: Result, f: Fund): List<Pair<String, Long>> {
    val today = r.today
    val m = LinkedHashMap<String, Long>()
    for (o in f.ops) if (runCatching { !LocalDate.parse(o.date).isAfter(today) }.getOrDefault(false)) {
        val a = o.accountId.ifEmpty { f.accountId }; m[a] = (m[a] ?: 0L) + o.amount
    }
    val planned = (r.fundNow[f.id] ?: 0L) - m.values.sum()
    if (planned != 0L) m[f.accountId] = (m[f.accountId] ?: 0L) + planned
    return m.filterValues { it != 0L }.map { (k, v) -> k to v }
}

@Composable
fun GoalsList(vm: AppVM, s: AppState, r: Result) {
    val total = s.funds.sumOf { r.fundNow[it.id] ?: 0L }
    val target = s.funds.sumOf { it.target }
    Column {
        if (s.funds.isNotEmpty()) Card {
            Muted("Отложено на все цели")
            Row(verticalAlignment = Alignment.Bottom) {
                Text(rub(total), fontWeight = FontWeight.Bold, fontSize = 24.sp)
                if (target > 0) Muted("  из ${money(target)}", Modifier.padding(bottom = 3.dp))
            }
            if (target > 0) StackBar(s.funds.map { (r.fundNow[it.id] ?: 0L) to goalColor(s, it) } + ((target - total).coerceAtLeast(0) to MaterialTheme.colorScheme.surfaceContainerHighest), 10.dp)
            val monthly = s.funds.sumOf { r.fundNext[it.id] ?: 0L }
            if (monthly > 0) Muted("в месяц на цели уходит ${money(monthly)} ₽", Modifier.padding(top = 4.dp))
        }
        if (s.funds.isEmpty()) Card { Muted("Накопить на отпуск, ремонт, машину или подушку к нужной дате. Укажи сумму и срок — приложение посчитает взнос в месяц, учтёт его в бюджете и покажет, когда наберётся.") }
        s.funds.forEach { f ->
            val now = r.fundNow[f.id] ?: 0L
            val c = goalColor(s, f)
            Card(onClick = { vm.go(Route.GoalR(f.id)) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ProgressRing(if (f.target > 0) now.toFloat() / f.target else 0f, c, label = if (f.target > 0) "${(now * 100 / f.target).coerceAtMost(999)}%" else f.emoji)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Row { Text("${f.emoji} ${f.name}", fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f)); Text("›", color = C.acc) }
                        Text(money(now) + if (f.target > 0) " из ${money(f.target)}" else "", fontSize = 14.sp)
                        val dl = f.deadline?.let { runCatching { YearMonth.parse(it) }.getOrNull() }
                        val done = r.fundDone[f.id]
                        val (txt, col) = when {
                            f.target > 0 && now >= f.target -> "собрано ✓" to C.live
                            done == null -> "в горизонте плана не наберётся" to C.pay
                            dl != null && done.isAfter(dl) -> "не успеваешь к ${monthShort(dl)}: наберётся к ${monthShort(done)}" to C.pay
                            dl != null && done == dl -> "успеваешь впритык — к ${monthShort(done)}" to C.big
                            else -> "наберётся к ${monthShort(done)}" to C.live
                        }
                        Muted(txt + ((r.fundNext[f.id] ?: 0L).takeIf { it > 0 }?.let { " · ${money(it)}/мес" } ?: ""), color = col)
                        val by = goalByAccount(s, r, f)
                        if (by.isNotEmpty()) FlowRow(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            by.forEach { (a, v) -> Text("${s.acc(a)?.name ?: "счёт"} ${shortK(v)}т".replace("мт", "м"), fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(bottom = 4.dp).background(MaterialTheme.colorScheme.surfaceContainerHighest, androidx.compose.foundation.shape.RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp)) }
                        }
                    }
                }
            }
        }
        PrimaryButton("+ Новая цель") { vm.go(Route.FundR(null)) }
    }
}

@Composable
fun GoalScreen(vm: AppVM, s: AppState, r: Result, id: String) {
    val f = s.funds.firstOrNull { it.id == id } ?: run { Muted("Цель удалена", Modifier.padding(16.dp)); return }
    val now = r.fundNow[f.id] ?: 0L
    val c = goalColor(s, f)
    var opAmount by remember { mutableStateOf<Long?>(null) }
    var opAcc by remember { mutableStateOf(f.accountId) }
    var mode by remember { mutableIntStateOf(0) }
    fun save(x: Fund) = vm.update { st -> st.copy(funds = st.funds.map { if (it.id == x.id) x else it }) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
        Card {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(rub(now), fontWeight = FontWeight.Bold, fontSize = 26.sp, modifier = Modifier.weight(1f))
                if (f.target > 0) Muted("цель ${money(f.target)}")
            }
            val done = r.fundDone[f.id]
            if (f.target > 0) Muted(if (now >= f.target) "собрано ✓" else "осталось ${money(f.target - now)}" + (done?.let { " · наберётся к ${monthName(it).lowercase()}" } ?: " · в горизонте не наберётся"), color = c)
            GoalChart(s, r, f, c)
        }
        val by = goalByAccount(s, r, f)
        if (by.isNotEmpty()) Card {
            Text("Где лежат деньги цели", fontWeight = FontWeight.Bold)
            StackBar(by.mapIndexed { i, (_, v) -> v.coerceAtLeast(0) to C.tiles[i % C.tiles.size] }, 12.dp)
            Spacer(Modifier.height(4.dp))
            by.forEachIndexed { i, (a, v) -> Row(verticalAlignment = Alignment.CenterVertically) { Dot(C.tiles[i % C.tiles.size]); Spacer(Modifier.width(6.dp)); KV(s.acc(a)?.let { it.name + if (it.ratePct > 0) ", ${pct(it.ratePct)}%" else "" } ?: "счёт", money(v)) } }
        }
        Card {
            Segmented(listOf("Пополнить", "Взять"), mode) { mode = it }
            FieldRow("Сумма") { MoneyField(opAmount, { opAmount = it }, width = 140.dp) }
            Muted(if (mode == 0) "На какой счёт" else "С какого счёта", Modifier.padding(top = 4.dp, bottom = 4.dp))
            FlowRow { s.accounts.forEach { a -> ChipSel(a.name, a.id == opAcc) { opAcc = a.id } } }
            PrimaryButton(if (mode == 0) "Пополнить цель" else "Взять из цели", if (mode == 0) C.live else C.big) {
                val a = opAmount ?: return@PrimaryButton
                if (a <= 0) return@PrimaryButton
                save(f.copy(ops = f.ops + FundOp(r.today.toString(), if (mode == 0) a else -a, accountId = opAcc)))
                opAmount = null
            }
            Muted(if (mode == 0) "Деньги остаются на выбранном счёте, но больше не считаются «на жизнь»." else "Взятые деньги вернутся в «на жизнь» (например, подушка ушла на ремонт машины).")
        }
        if (f.ops.isNotEmpty()) Card {
            Text("История", fontWeight = FontWeight.Bold)
            f.ops.sortedByDescending { it.date }.forEach { o ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
                    Text(fmtDmy(o.date).take(5), Modifier.width(48.dp), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text((if (o.amount > 0) "Пополнение" else "Взял") + (s.acc(o.accountId.ifEmpty { f.accountId })?.let { " · ${it.name}" } ?: "") + if (o.note.isNotEmpty()) " · ${o.note}" else "", Modifier.weight(1f), maxLines = 1)
                    Text((if (o.amount > 0) "+" else "−") + money(kotlin.math.abs(o.amount)), fontWeight = FontWeight.SemiBold, color = if (o.amount > 0) C.live else C.big)
                    Spacer(Modifier.width(6.dp)); Pill("✕", C.res) { save(f.copy(ops = f.ops - o)) }
                }
            }
            (r.fundNext[f.id] ?: 0L).takeIf { it > 0 }?.let { Muted("Плановый взнос ${money(it)} ₽ — каждый месяц 26-го, автоматически.") }
        }
        SecondaryButton("Настройки цели ›") { vm.go(Route.FundR(f.id)) }
    }
}

/** График накопления: факт (сплошная) и прогноз до цели (пунктир). */
@Composable
private fun GoalChart(s: AppState, r: Result, f: Fund, c: Color) {
    val today = YearMonth.from(r.today)
    val opsM = f.ops.mapNotNull { o -> runCatching { YearMonth.from(LocalDate.parse(o.date)) to o.amount }.getOrNull() }
    val first = (opsM.minOfOrNull { it.first } ?: today).let { if (it.isAfter(today.minusMonths(2))) today.minusMonths(2) else it }
    val end = (r.fundDone[f.id] ?: today.plusMonths(12)).let { if (it.isBefore(today.plusMonths(2))) today.plusMonths(2) else it }.let { if (it.isAfter(today.plusMonths(60))) today.plusMonths(60) else it }
    val xs = generateSequence(first) { it.plusMonths(1) }.takeWhile { !it.isAfter(end) }.toList()
    if (xs.size < 2) return
    val fact = xs.map { ym -> if (ym.isAfter(today)) null else opsM.filter { !it.first.isAfter(ym) }.sumOf { it.second }.toDouble() }
    val now = (r.fundNow[f.id] ?: 0L).toDouble()
    val nowIdx = xs.indexOf(today).coerceAtLeast(0)
    val monthly = (r.fundNext[f.id] ?: 0L).toDouble()
    val plan = xs.mapIndexed { i, _ -> if (i < nowIdx) null else (now + monthly * (i - nowIdx)).let { if (f.target > 0) it.coerceAtMost(f.target.toDouble()) else it } }
    val mx = maxOf(f.target.toDouble(), plan.filterNotNull().maxOrNull() ?: 0.0, fact.filterNotNull().maxOrNull() ?: 0.0).coerceAtLeast(1.0)
    val grid = MaterialTheme.colorScheme.outlineVariant
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Canvas(Modifier.fillMaxWidth().height(170.dp).padding(top = 8.dp)) {
        val b = 16.dp.toPx(); val h = size.height - b; val w = size.width
        fun x(i: Int) = w * i / (xs.size - 1)
        fun y(v: Double) = (h * (1 - v / mx)).toFloat().coerceIn(2f, h)
        if (f.target > 0) drawLine(c.copy(alpha = .6f), Offset(0f, y(f.target.toDouble())), Offset(w, y(f.target.toDouble())), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f)))
        drawLine(grid, Offset(0f, h), Offset(w, h), 1.dp.toPx())
        val pf = Path(); var started = false
        fact.forEachIndexed { i, v -> if (v != null) { if (!started) { pf.moveTo(x(i), y(v)); started = true } else pf.lineTo(x(i), y(v)) } }
        drawPath(pf, c, style = Stroke(2.5.dp.toPx()))
        val pp = Path(); started = false
        plan.forEachIndexed { i, v -> if (v != null) { if (!started) { pp.moveTo(x(i), y(v)); started = true } else pp.lineTo(x(i), y(v)) } }
        drawPath(pp, c, style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))))
        drawCircle(Color.White, 4.dp.toPx(), Offset(x(nowIdx), y(now)))
        val paint = android.graphics.Paint().apply { isAntiAlias = true; textSize = 10.sp.toPx(); color = android.graphics.Color.argb(255, (muted.red * 255).toInt(), (muted.green * 255).toInt(), (muted.blue * 255).toInt()) }
        val step = maxOf(1, xs.size / 5)
        xs.forEachIndexed { i, ym -> if (i % step == 0) drawContext.canvas.nativeCanvas.drawText(monthShort(ym), (x(i) - 14.dp.toPx()).coerceIn(0f, w - 40.dp.toPx()), size.height - 2.dp.toPx(), paint) }
    }
    Muted("сплошная — накоплено, пунктир — прогноз по плановым взносам" + if (f.target > 0) ", линия сверху — цель" else "")
}
