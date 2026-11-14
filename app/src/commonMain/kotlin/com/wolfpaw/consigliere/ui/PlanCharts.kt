package com.wolfpaw.consigliere.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.wolfpaw.consigliere.core.*

/** Высота поля диаграммы: одинаковая у всех наборов, чтобы экран не прыгал при переключении. */
internal const val CHART_H = 176

internal val LOAN_COLORS = listOf(Color(0xFFFF8A8E), Color(0xFF8FA8FF), Color(0xFFFFC53D), Color(0xFF4CC38A), Color(0xFFB59BFF))
private val SAV_COLORS = listOf(C.violet, C.accent, C.green)

/** Подпись оси: тысячи рублей, минус для отрицательных. */
private fun ax(k: Kop) = (if (k < 0) "−" else "") + thou(kotlin.math.abs(k))

/** Рамка диаграммы: название, необязательная ссылка справа и кнопка свернуть/развернуть (одно состояние на все наборы). */
@Composable
internal fun ChartFrame(title: String, open: Boolean, onToggle: () -> Unit, hint: String = "", onHint: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    CardBox(gap = 4, padV = 8, padH = 12) {
        Row(Modifier.fillMaxWidth().height(28.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            T(title, 13, color = C.muted, modifier = Modifier.weight(1f), lines = 1)
            if (hint.isNotEmpty()) T(hint, 13, color = if (onHint != null) C.accent else C.muted, modifier = if (onHint != null) Modifier.clickable(onClick = onHint) else Modifier, lines = 1)
            Box(Modifier.size(28.dp).clip(RoundedCornerShape(14.dp)).background(C.raised).clickable(onClick = onToggle), contentAlignment = Alignment.Center) { Ic(if (open) "chevu" else "chevd", C.muted, 14) }
        }
        if (open) Column(Modifier.fillMaxWidth().height(CHART_H.dp), content = content)
    }
}

/** Пустая диаграмма: та же рамка, внутри короткая подсказка. */
@Composable
private fun ColumnScope.EmptyChart(msg: String) {
    Box(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(12.dp)).border(1.dp, C.line, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 8f))
            listOf(0.25f, 0.5f, 0.75f).forEach { drawLine(C.line, Offset(0f, size.height * it), Offset(size.width, size.height * it), 1f, pathEffect = dash) }
        }
        T(msg, 13, color = C.muted, align = TextAlign.Center, modifier = Modifier.padding(horizontal = 24.dp))
    }
}

class LegendCell(val color: Color, val name: String, val value: String = "")

/** Подписи рядов: по два в строке; значения под названием; лишнее сворачивается в «Ещё N». */
@Composable
internal fun LegendGrid(items: List<LegendCell>) {
    val shown = if (items.size > 4) items.take(3) + LegendCell(C.muted, "Ещё ${items.size - 3}") else items
    Column(Modifier.fillMaxWidth().padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        shown.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { c ->
                    Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        Box(Modifier.padding(top = 4.dp)) { Dot(c.color, 8) }
                        Column { T(c.name, 12, color = C.soft, lines = 1); if (c.value.isNotEmpty()) T(c.value, 11, color = C.muted, lines = 1) }
                    }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
internal fun Legend(items: List<Pair<Color, String>>) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { items.forEach { (c, t) -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) { Dot(c); T(t, 12, color = C.soft, lines = 1) } } }
}

/** Подписи по горизонтали: индексы точек и тексты. */
private fun ticksOf(labels: List<String>): List<Pair<Int, String>> {
    val n = labels.size
    if (n <= 5) return labels.indices.map { it to labels[it] }
    val idx = (0 until n step 3).toMutableList()
    if (n - 1 - idx.last() < 3) idx.removeAt(idx.lastIndex)
    idx += n - 1
    return idx.map { it to labels[it] }
}

/**
 * Поле диаграммы с осями: слева подписи (максимум, ноль или минимум), внизу подписи периодов.
 * [draw] рисует ряды; ему даны положение по горизонтали точки i и по вертикали значения v в пикселях.
 */
@Composable
private fun ColumnScope.PlotArea(n: Int, lo: Long, hi0: Long, ticks: List<Pair<Int, String>>, bars: Boolean = false, draw: DrawScope.((Int) -> Float, (Long) -> Float) -> Unit) {
    val hi = maxOf(hi0, lo + 1)
    Row(Modifier.weight(1f).fillMaxWidth()) {
        BoxWithConstraints(Modifier.width(36.dp).fillMaxHeight()) {
            val top = 6.dp; val bot = maxHeight - 6.dp
            fun yDp(v: Long) = bot - (bot - top) * ((v - lo).toFloat() / (hi - lo))
            val marks = buildList { add(hi); add(lo); if (lo < 0 && hi > 0) add(0L) }
            marks.forEach { v -> T(ax(v), 10, color = C.muted, align = TextAlign.End, lines = 1, modifier = Modifier.fillMaxWidth().padding(end = 4.dp).offset(y = yDp(v) - 6.dp)) }
        }
        Canvas(Modifier.weight(1f).fillMaxHeight()) {
            val padX = 4.dp.toPx(); val top = 6.dp.toPx(); val bot = size.height - 6.dp.toPx()
            val fx: (Int) -> Float = { i -> if (bars) (i + 0.5f) * size.width / n else if (n <= 1) size.width / 2 else padX + i * (size.width - 2 * padX) / (n - 1) }
            val fy: (Long) -> Float = { v -> bot - (v - lo).toFloat() / (hi - lo) * (bot - top) }
            drawLine(C.line, Offset(0f, top), Offset(size.width, top), 1f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)))
            drawLine(C.line2, Offset(0f, fy(lo)), Offset(size.width, fy(lo)), 1f)
            if (lo < 0 && hi > 0) drawLine(C.line2, Offset(0f, fy(0)), Offset(size.width, fy(0)), 1f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 4f)))
            draw(this, fx, fy)
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth().height(14.dp).padding(start = 36.dp)) {
        val w = maxWidth
        ticks.forEach { (i, t) ->
            val cx = if (bars) w * ((i + 0.5f) / n) else if (n <= 1) w / 2 else 4.dp + (w - 8.dp) * (i.toFloat() / (n - 1))
            val x = (cx - 22.dp).coerceIn(0.dp, w - 44.dp)
            T(t, 10, color = C.muted, align = TextAlign.Center, lines = 1, modifier = Modifier.width(44.dp).offset(x = x))
        }
    }
}

/** Линии: [Ser.v] с null после обрыва (долг закрыт) не рисуются. */
class Ser(val color: Color, val v: List<Long?>)

@Composable
private fun ColumnScope.LinesPlot(series: List<Ser>, labels: List<String>) {
    val all = series.flatMap { it.v }.filterNotNull()
    val lo = minOf(0L, all.minOrNull() ?: 0L); val hi = maxOf(1L, all.maxOrNull() ?: 1L)
    PlotArea(labels.size, lo, hi, ticksOf(labels)) { fx, fy ->
        series.forEach { s ->
            val p = Path(); var started = false; var lastI = -1
            s.v.forEachIndexed { i, v -> if (v != null) { if (!started) { p.moveTo(fx(i), fy(v)); started = true } else p.lineTo(fx(i), fy(v)); lastI = i } }
            if (started) drawPath(p, s.color, style = Stroke(2.5.dp.toPx()))
            if (lastI >= 0) drawCircle(s.color, 4.dp.toPx(), Offset(fx(lastI), fy(s.v[lastI] ?: 0L)))
        }
    }
}

/** Точки для остатков: «Месяцы» — 12 месяцев; «Годы» — сейчас и концы лет плана. */
private fun stockPts(d: PlanData, years: Boolean): List<PlanMonth> =
    if (!years) d.months.take(12)
    else (listOf(d.months.first()) + d.months.groupBy { it.ym.y }.map { it.value.last() }).distinctBy { it.ym }

private fun lastLabel(pts: List<PlanMonth>) = monthShort(pts.last().ym)

// ---------- Диаграммы наборов ----------

/** Диаграмма набора [set]; у каждого набора своя. Свёрнутая показывает только заголовок. */
@Composable
fun PlanChart(d: PlanData, set: Int, st: PlanState, open: Boolean, onOpen: (Boolean) -> Unit, onStrategy: () -> Unit) {
    val years = st.years
    val toggle = { onOpen(!open) }
    if (d.months.isEmpty()) return
    when (set) {
        0 -> { val ms = if (years) d.months else d.months.take(12)
            ChartFrame("На жизнь в месяц, тыс. ₽", open, toggle) { LifeChart(d, ms, years) } }
        1 -> { val sel = st.month ?: d.cur
            val per = if (years) Per("${sel.y}", d.plan.filter { it.ym.y == sel.y }) else per(d.plan.firstOrNull { it.ym == sel } ?: d.months.first())
            ChartFrame(if (years) "Деньги ${sel.y} года, тыс. ₽" else "Деньги ${GEN[sel.m - 1]}, тыс. ₽", open, toggle) { WaterfallChart(d, per) } }
        2 -> ChartFrame(if (years) "Долг на конец года, тыс. ₽" else "Долг на конец месяца, тыс. ₽", open, toggle, "стратегия ›", onStrategy) { LoansChart(d, years) }
        3 -> ChartFrame(if (years) "Накопления на конец года, тыс. ₽" else "Накопления на конец месяца, тыс. ₽", open, toggle) { SavingsChart(d, years) }
        4 -> ChartFrame(if (years) "Капитал и долги на конец года, тыс. ₽" else "Капитал: деньги минус долги, тыс. ₽", open, toggle) { CapitalChart(d, years) }
        else -> ChartFrame(if (years) "Доходы на руки по годам, тыс. ₽" else "Доходы на руки по месяцам, тыс. ₽", open, toggle) { IncomeChart(d, years) }
    }
}

/** Лесенка денег на жизнь: узкий месяц оранжевой точкой, ступеньки — синими. */
@Composable
private fun ColumnScope.LifeChart(d: PlanData, ms: List<PlanMonth>, years: Boolean) {
    val lifes = ms.map { d.life(it) }
    val mx = lifes.max(); val mn = lifes.min()
    val spread = mx - mn
    val lo = if (spread == 0L) mx * 8 / 10 else maxOf(0L, mn - spread / 2)
    val hi = mx + maxOf(spread / 5, mx / 20)
    val firstNarrow = ms.indexOfFirst { it.ym in d.narrow }
    val labels = ms.map { monthShort(it.ym) }
    val ticks = if (years) ms.indices.filter { it == 0 || ms[it].ym.m == 1 }.map { it to labels[it] } else ticksOf(labels)
    PlotArea(ms.size, lo, hi, ticks) { fx, fy ->
        val p = Path(); p.moveTo(fx(0), fy(lifes[0]))
        lifes.forEachIndexed { i, v -> if (i > 0) { p.lineTo(fx(i), fy(lifes[i - 1])); p.lineTo(fx(i), fy(v)) } }
        val area = Path().apply { addPath(p); lineTo(fx(ms.size - 1), fy(lo)); lineTo(fx(0), fy(lo)); close() }
        drawPath(area, C.green.copy(alpha = .12f))
        drawPath(p, C.green, style = Stroke(3.dp.toPx()))
        lifes.indices.drop(1).filter { lifes[it] != lifes[it - 1] }.forEach { drawCircle(Color(0xFF8AA2FF), 4.dp.toPx(), Offset(fx(it), fy(lifes[it]))) }
        if (firstNarrow >= 0) drawCircle(C.orange, 5.dp.toPx(), Offset(fx(firstNarrow), fy(lifes[firstNarrow])))
    }
    LegendGrid(buildList {
        add(LegendCell(C.green, "Сейчас", "${money(lifes[0])} ₽"))
        if (firstNarrow >= 0) add(LegendCell(C.orange, "Узкий месяц", "${monthShort(ms[firstNarrow].ym)} · ${money(lifes[firstNarrow])} ₽"))
        if (lifes.last() != lifes.first()) add(LegendCell(Color(0xFF8AA2FF), "К ${monthShort(ms.last().ym)}", "${money(lifes.last())} ₽"))
    })
}

/** Деньги месяца (года) водопадом: начало, платежи по статьям, жизнь, конец. */
@Composable
private fun ColumnScope.WaterfallChart(d: PlanData, per: Per) {
    val start = per.first.reserveStart + per.income
    val life = d.lifeOf(per); val end = per.last.reserveEnd
    val left = if (per.months.size == 1 && per.first.ym == d.cur) d.now.monthLeft else null
    val steps = listOf(
        Triple("Кредиты", d.sum(per) { d.loans(it) }, C.red), Triple("Платежи", d.sum(per) { d.bills(it) }, C.muted),
        Triple("Покупки", d.sum(per) { d.purchasesFixed(it) }, C.orange), Triple("Досроч.", d.sum(per) { d.prepay(it) }, C.accent),
        Triple("Цели", d.sum(per) { d.goals(it) }, C.violet),
    ).filter { it.second > 0 }
    val n = steps.size + 3
    val top = maxOf(1L, start)
    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
        val colW = maxWidth / n
        Canvas(Modifier.fillMaxSize()) {
            val H = size.height - 18.dp.toPx(); val cw = size.width / n; val bw = cw * 0.72f
            fun y(v: Long) = H - v.toFloat() / top * (H - 16.dp.toPx())
            drawLine(C.line2, Offset(0f, H), Offset(size.width, H), 1f)
            drawRect(C.violet, Offset(cw * 0.14f, y(per.first.reserveStart)), Size(bw, H - y(per.first.reserveStart)))
            drawRect(C.green, Offset(cw * 0.14f, y(start)), Size(bw, y(per.first.reserveStart) - y(start)))
            var level = start
            steps.forEachIndexed { k, (_, v, c) ->
                drawRect(c, Offset(cw * (k + 1) + cw * 0.14f, y(level)), Size(bw, maxOf(3f, y(level - v) - y(level))))
                level -= v
            }
            val xl = cw * (steps.size + 1) + cw * 0.14f
            drawRect(C.green.copy(alpha = .45f), Offset(xl, y(level)), Size(bw, y(level - life) - y(level)))
            drawRect(C.green, Offset(xl, y(level)), Size(bw, y(level - life) - y(level)), style = Stroke(1.5.dp.toPx()))
            level -= life
            val xe = cw * (steps.size + 2) + cw * 0.14f
            drawRect(C.violet, Offset(xe, y(level)), Size(bw, H - y(level)))
            if (left != null && left > 0) drawRect(C.green, Offset(xe, y(level + left)), Size(bw, y(level) - y(level + left)), style = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 4f))))
        }
        val labels = listOf("Начало" to start) + steps.map { it.first to it.second } + listOf("Жизнь" to life, "Конец" to end)
        Row(Modifier.fillMaxWidth().align(Alignment.BottomStart)) { labels.forEach { (t, _) -> T(t, 9, color = C.muted, modifier = Modifier.width(colW), align = TextAlign.Center, lines = 1) } }
        Row(Modifier.fillMaxWidth()) { labels.forEach { (_, v) -> T(ax(v), 11, 700, modifier = Modifier.width(colW), align = TextAlign.Center, lines = 1) } }
    }
    Box(Modifier.padding(top = 4.dp)) { Legend(listOf(C.violet to "резерв", C.green to "доход") + (if (left != null) listOf(C.green.copy(alpha = .45f) to "сэкономленное") else emptyList())) }
}

@Composable
private fun ColumnScope.LoansChart(d: PlanData, years: Boolean) {
    val loans = d.engine.profile.loans
    if (d.debtNames.isEmpty()) { EmptyChart("Кредитов нет. Добавьте кредит, и здесь появится долг по месяцам."); return }
    val pts = stockPts(d, years)
    val labels = pts.map { monthShort(it.ym) }
    // Линия обрывается на первом нуле: дальше долга нет.
    val series = d.debtNames.indices.map { i ->
        val raw = pts.map { d.debt(it.ym)[i] }
        val z = raw.indexOfFirst { it == 0L }
        Ser(LOAN_COLORS[i % LOAN_COLORS.size], raw.mapIndexed { k, v -> if (z in 0 until k) null else v })
    }
    LinesPlot(series, labels)
    LegendGrid(d.debtNames.mapIndexed { i, n ->
        val rate = if (i < loans.size) "${loans[i].rateBp / 100},${loans[i].rateBp % 100 / 10}%"
            else d.engine.cards.getValue(n).terms.rateOn(d.now.today).let { "${it / 100},${it % 100 / 10}%" }
        val zero = if (i < loans.size) d.closes(i) else d.cardCloses(n)
        val last = series[i].v.filterNotNull().last()
        LegendCell(LOAN_COLORS[i % LOAN_COLORS.size], "$n $rate", if (last == 0L && zero != null && zero <= pts.last().ym) "0 в ${monthShort(zero)}" else if (last == 0L) "0 к ${lastLabel(pts)}" else "${thou(last)} тыс. к ${lastLabel(pts)}")
    })
}

@Composable
private fun ColumnScope.SavingsChart(d: PlanData, years: Boolean) {
    val acc = d.now.accounts.filter { it.kind == Account.Kind.SAVINGS }
    if (acc.isEmpty()) { EmptyChart("Счетов накоплений нет. Добавьте счёт в «Моих данных»."); return }
    val pts = stockPts(d, years)
    val series = acc.mapIndexed { i, a -> Ser(SAV_COLORS[i % 3], pts.map { d.savings(it.ym)[a.name] ?: 0L }) }
    LinesPlot(series, pts.map { monthShort(it.ym) })
    LegendGrid(acc.mapIndexed { i, a -> LegendCell(SAV_COLORS[i % 3], a.name, "${thou(series[i].v.last() ?: 0L)} тыс. к ${lastLabel(pts)}") })
}

@Composable
private fun ColumnScope.CapitalChart(d: PlanData, years: Boolean) {
    val pts = stockPts(d, years)
    val cap = pts.map { capital(d, it) }
    val series = listOf(Ser(C.green, cap.map { it.third }), Ser(C.red, cap.map { it.second }))
    LinesPlot(series, pts.map { monthShort(it.ym) })
    LegendGrid(listOf(LegendCell(C.green, "Капитал", "${ax(cap.last().third)} тыс. к ${lastLabel(pts)}"), LegendCell(C.red, "Долги", "${ax(cap.last().second)} тыс. к ${lastLabel(pts)}")))
}

@Composable
private fun ColumnScope.IncomeChart(d: PlanData, years: Boolean) {
    val pers = if (years) d.plan.groupBy { it.ym.y }.map { (y, ms) -> Per("$y", ms) } else d.months.take(12).map { per(it) }
    val v = pers.map { p -> listOf(d.inc(p, 0), d.inc(p, 1), d.inc(p, 2)) }
    val hi = maxOf(1L, v.maxOf { it.sum() })
    val labels = pers.map { it.label }
    PlotArea(pers.size, 0L, hi, if (years) labels.indices.map { it to labels[it] } else ticksOf(labels), bars = true) { fx, fy ->
        val bw = size.width / pers.size * 0.7f
        v.forEachIndexed { i, s ->
            var level = 0L
            listOf(C.green to s[0], C.accent to s[1], C.green.copy(alpha = .5f) to s[2]).forEach { (c, x) ->
                if (x > 0) { drawRect(c, Offset(fx(i) - bw / 2, fy(level + x)), Size(bw, fy(level) - fy(level + x))); level += x }
            }
        }
    }
    val l = v.last()
    LegendGrid(listOf(LegendCell(C.green, "Зарплата", "${thou(l[0])} тыс. · ${labels.last()}"), LegendCell(C.accent, "Аванс", "${thou(l[1])} тыс. · ${labels.last()}"), LegendCell(C.green.copy(alpha = .5f), "Другое", "${thou(l[2])} тыс. · ${labels.last()}")))
}
