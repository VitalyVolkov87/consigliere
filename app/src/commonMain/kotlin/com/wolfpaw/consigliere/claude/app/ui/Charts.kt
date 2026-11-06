@file:OptIn(ExperimentalLayoutApi::class)

package com.wolfpaw.consigliere.claude.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs

/** Короткая подпись суммы на графике: «4,5к», «45к», «1,2 м». [minor] — в копейках. */
fun chartAmount(minor: Long): String {
    val rub = abs(minor) / 100
    val sign = if (minor < 0) "−" else ""
    return sign + when {
        rub >= 1_000_000 -> (rub / 100_000).let { "${it / 10}" + if (it % 10 != 0L) ",${it % 10} м" else " м" }
        rub >= 10_000 -> "${rub / 1000}к"
        rub >= 1_000 -> (rub / 100).let { "${it / 10}" + if (it % 10 != 0L) ",${it % 10}к" else "к" }
        else -> "$rub"
    }
}

private fun DrawScope.label(tm: TextMeasurer, text: String, cx: Float, y: Float, color: Color, size: Float = 10f, bold: Boolean = false, above: Boolean = true) {
    val r = tm.measure(text, TextStyle(color = color, fontSize = size.sp, fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal))
    val x = (cx - r.size.width / 2f).coerceIn(0f, (this.size.width - r.size.width).coerceAtLeast(0f))
    drawText(r, topLeft = Offset(x, if (above) y - r.size.height else y))
}

/** Цветные точки с подписями. */
@Composable
fun Legend(items: List<Pair<Color, String>>) {
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        items.forEach { (c, t) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Dot(c, 8.dp)
                Spacer(Modifier.width(5.dp))
                Text(t, fontSize = 11.sp, color = pal.muted, maxLines = 1)
            }
        }
    }
}

/** Шаг водопада: подпись, изменение (минус — расход), цвет. */
data class Flow(val label: String, val delta: Long, val color: Color)

/**
 * Водопад: начало → поступления и расходы → конец, без разрывов.
 * Резерв — у крайних столбиков: берём — сверху на «начале» часть, которая уйдёт; откладываем — сверху на «конце» прибавка.
 */
@Composable
fun Waterfall(start: Long, flows: List<Flow>, end: Long, height: Dp = 150.dp) {
    val tm = rememberTextMeasurer()
    val ink = MaterialTheme.colorScheme.onSurface
    val muted = pal.muted
    val reserveColor = pal.reserve
    val takeColor = pal.bill
    val putColor = pal.prepay
    val shown = flows.filter { abs(it.delta) >= 50_000 }
    Canvas(Modifier.fillMaxWidth().height(height)) {
        val n = shown.size + 2
        val top = 16.dp.toPx()
        val bottom = 16.dp.toPx()
        val h = size.height - top - bottom
        var run = start
        val steps = shown.map { f -> val from = run; run += f.delta; Triple(f, from, run) }
        val all = listOf(0L, start, end) + steps.flatMap { listOf(it.second, it.third) }
        val mx = all.max().coerceAtLeast(1)
        val mn = all.min()
        fun y(v: Long) = top + h * (mx - v).toFloat() / (mx - mn).coerceAtLeast(1)
        val slot = size.width / n
        val bw = slot * 0.66f
        fun cx(i: Int) = i * slot + slot / 2
        fun bar(i: Int, a: Long, b: Long, c: Color) {
            val x = i * slot + (slot - bw) / 2
            val y1 = y(maxOf(a, b))
            val y2 = y(minOf(a, b))
            drawRoundRect(c, Offset(x, y1), Size(bw, (y2 - y1).coerceAtLeast(2f)), CornerRadius(3.dp.toPx()))
        }
        val reserve = end - start
        if (reserve < 0) { bar(0, 0, end, reserveColor); bar(0, end, start, takeColor) } else bar(0, 0, start, reserveColor)
        label(tm, chartAmount(start), cx(0), y(maxOf(start, 0)) - 2.dp.toPx(), ink, bold = true)
        label(tm, "начало", cx(0), size.height - bottom + 3.dp.toPx(), muted, above = false)
        steps.forEachIndexed { k, (f, from, to) ->
            val i = k + 1
            bar(i, from, to, f.color)
            label(tm, (if (f.delta > 0) "+" else "") + chartAmount(f.delta), cx(i), y(maxOf(from, to)) - 2.dp.toPx(), ink)
            label(tm, f.label, cx(i), size.height - bottom + 3.dp.toPx(), muted, 9f, above = false)
        }
        val last = n - 1
        if (reserve > 0) { bar(last, 0, start, reserveColor); bar(last, start, end, putColor) } else bar(last, 0, end, reserveColor)
        label(tm, chartAmount(end), cx(last), y(maxOf(end, 0)) - 2.dp.toPx(), ink, bold = true)
        label(tm, "конец", cx(last), size.height - bottom + 3.dp.toPx(), muted, above = false)
    }
}

/**
 * Столбики из частей по месяцам и линии поверх (доход, остаток). [selected] — выделенный столбик.
 * Нажатие на столбик — [onPick] с его номером.
 */
@Composable
fun StackedBars(
    bars: List<List<Pair<Long, Color>>>,
    lines: List<Pair<List<Long>, Color>> = emptyList(),
    selected: Int = -1,
    height: Dp = 180.dp,
    onPick: (Int) -> Unit = {},
) {
    val grid = pal.line
    val highlight = MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)
    Canvas(Modifier.fillMaxWidth().height(height).pointerInput(bars.size) {
        detectTapGestures { pos -> if (bars.isNotEmpty()) onPick((pos.x / (size.width.toFloat() / bars.size)).toInt().coerceIn(0, bars.size - 1)) }
    }) {
        if (bars.isEmpty()) return@Canvas
        val n = bars.size
        val mx = maxOf(bars.maxOf { b -> b.sumOf { it.first.coerceAtLeast(0) } }, lines.maxOfOrNull { l -> l.first.maxOrNull() ?: 0L } ?: 0L, 1L)
        val top = 4.dp.toPx()
        val h = size.height - top
        fun y(v: Long) = top + h * (1 - v.coerceAtLeast(0).toFloat() / mx)
        val slot = size.width / n
        val bw = slot * 0.62f
        for (g in 1..3) drawLine(grid, Offset(0f, top + h * g / 4f), Offset(size.width, top + h * g / 4f), 1f)
        bars.forEachIndexed { i, parts ->
            if (i == selected) drawRect(highlight, Offset(i * slot, 0f), Size(slot, size.height))
            var acc = 0L
            val x = i * slot + (slot - bw) / 2
            parts.filter { it.first > 0 }.forEach { (v, c) ->
                val y1 = y(acc + v)
                val y2 = y(acc)
                drawRect(c, Offset(x, y1), Size(bw, (y2 - y1).coerceAtLeast(1f)))
                acc += v
            }
        }
        lines.forEachIndexed { k, (values, c) ->
            val path = Path()
            values.forEachIndexed { i, v ->
                val px = i * slot + slot / 2
                if (i == 0) path.moveTo(px, y(v)) else path.lineTo(px, y(v))
            }
            drawPath(path, c, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round,
                pathEffect = if (k % 2 == 1) PathEffect.dashPathEffect(floatArrayOf(8f, 6f)) else null))
        }
    }
}

/** Линия значений (например, долг по месяцам) с отметками в точках [marks] и заливкой под ней. */
@Composable
fun LineChart(
    series: List<Pair<List<Long>, Color>>,
    marks: List<Int> = emptyList(),
    height: Dp = 140.dp,
    fill: Boolean = true,
) {
    val markColor = pal.live
    val grid = pal.line
    Canvas(Modifier.fillMaxWidth().height(height)) {
        val n = series.maxOfOrNull { it.first.size } ?: 0
        if (n < 2) return@Canvas
        val mx = series.maxOf { s -> s.first.maxOrNull() ?: 0L }.coerceAtLeast(1)
        val top = 6.dp.toPx()
        val h = size.height - top - 2.dp.toPx()
        fun x(i: Int) = size.width * i / (n - 1).toFloat()
        fun y(v: Long) = top + h * (1 - v.coerceAtLeast(0).toFloat() / mx)
        for (g in 1..3) drawLine(grid, Offset(0f, top + h * g / 4f), Offset(size.width, top + h * g / 4f), 1f)
        series.forEachIndexed { k, (values, c) ->
            val path = Path()
            values.forEachIndexed { i, v -> if (i == 0) path.moveTo(x(i), y(v)) else path.lineTo(x(i), y(v)) }
            if (fill && k == 0) {
                val area = Path().apply {
                    addPath(path)
                    lineTo(x(values.size - 1), y(0))
                    lineTo(x(0), y(0))
                    close()
                }
                drawPath(area, c.copy(alpha = 0.12f))
            }
            drawPath(path, c, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round,
                pathEffect = if (k > 0) PathEffect.dashPathEffect(floatArrayOf(8f, 6f)) else null))
        }
        val first = series.first().first
        marks.filter { it in first.indices }.forEach { i -> drawCircle(markColor, 4.dp.toPx(), Offset(x(i), y(first[i]))) }
    }
}
