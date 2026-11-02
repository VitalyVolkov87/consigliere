package ru.vitaly.budget.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.nativeCanvas

/** Кольцо из сегментов (доли 0..1). */
@Composable
fun Ring(
    segments: List<Pair<Float, Color>>,
    size: Dp = 112.dp,
    stroke: Dp = 12.dp,
    inner: List<Pair<Float, Color>> = emptyList(),
    center: @Composable BoxScope.() -> Unit = {},
) {
    val track = MaterialTheme.colorScheme.outlineVariant
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val sw = stroke.toPx()
            val r = (this.size.minDimension - sw) / 2
            val tl = Offset(this.center.x - r, this.center.y - r)
            drawArc(track, 0f, 360f, false, tl, Size(r * 2, r * 2), style = Stroke(sw))
            var a = -90f
            for ((f, c) in segments) {
                val sweep = 360f * f.coerceIn(0f, 1f)
                if (sweep > 0.5f) drawArc(c, a, sweep, false, tl, Size(r * 2, r * 2), style = Stroke(sw, cap = StrokeCap.Butt))
                a += sweep
            }
            if (inner.isNotEmpty()) {
                val sw2 = sw * 0.5f
                val r2 = r - sw - sw2
                val tl2 = Offset(this.center.x - r2, this.center.y - r2)
                drawArc(track, 0f, 360f, false, tl2, Size(r2 * 2, r2 * 2), style = Stroke(sw2))
                var a2 = -90f
                for ((f, c) in inner) {
                    val sweep = 360f * f.coerceIn(0f, 1f)
                    if (sweep > 0.5f) drawArc(c, a2, sweep, false, tl2, Size(r2 * 2, r2 * 2), style = Stroke(sw2, cap = StrokeCap.Round))
                    a2 += sweep
                }
            }
        }
        center()
    }
}

/** Горизонтальная полоса из долей. */
@Composable
fun StackBar(parts: List<Pair<Long, Color>>, height: Dp = 14.dp, modifier: Modifier = Modifier) {
    val total = parts.sumOf { it.first.coerceAtLeast(0) }.coerceAtLeast(1)
    val track = MaterialTheme.colorScheme.outlineVariant
    Canvas(modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(height / 2))) {
        drawRect(track)
        var x = 0f
        for ((v, c) in parts) {
            val w = size.width * v.coerceAtLeast(0) / total
            if (w > 0) drawRect(c, Offset(x, 0f), Size(w, size.height))
            x += w
        }
    }
}

@Composable
fun ProgressBar(fraction: Float, color: Color, modifier: Modifier = Modifier, height: Dp = 8.dp) =
    StackBar(listOf((fraction.coerceIn(0f, 1f) * 1000).toLong() to color, ((1 - fraction.coerceIn(0f, 1f)) * 1000).toLong() to Color.Transparent), height, modifier)

/** Столбики по месяцам из стопок + линии поверх (линии в своих масштабах 0..max). */
@Composable
fun StackedBars(
    stacks: List<List<Pair<Long, Color>>>,
    lines: List<Pair<List<Long>, Color>> = emptyList(),
    selected: Int = -1,
    height: Dp = 140.dp,
    /** подписывать сумму столбика: 0 — нет, 1 — каждый, k — каждый k-й */
    labelEvery: Int = 0,
    /** подписывать каждый слой внутри столбика (если помещается) */
    segLabels: Boolean = false,
    /** свои подписи над столбиками (вместо суммы) */
    topLabels: List<String>? = null,
) {
    val maxV = maxOf(stacks.maxOfOrNull { s -> s.sumOf { it.first.coerceAtLeast(0) } } ?: 1L, lines.maxOfOrNull { l -> l.first.maxOrNull() ?: 0L } ?: 0L).coerceAtLeast(1)
    val ink = MaterialTheme.colorScheme.onSurface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Canvas(Modifier.fillMaxWidth().height(height)) {
        val top = if (labelEvery > 0) 14.dp.toPx() else 0f
        val hh = size.height - top
        val n = stacks.size.coerceAtLeast(1)
        val slot = size.width / n
        val bw = slot * 0.66f
        val paint = android.graphics.Paint().apply { isAntiAlias = true; textSize = 9.sp.toPx(); color = muted.toArgb(); textAlign = android.graphics.Paint.Align.CENTER }
        stacks.forEachIndexed { i, s ->
            var y = size.height
            val x = i * slot + (slot - bw) / 2
            for ((v, c) in s) {
                val h = hh * v.coerceAtLeast(0) / maxV
                drawRect(c, Offset(x, y - h), Size(bw, h))
                if (segLabels && v > 0 && h >= 12.dp.toPx() && i % labelEvery.coerceAtLeast(1) == 0) {
                    val sp = android.graphics.Paint(paint).apply { color = android.graphics.Color.WHITE }
                    drawContext.canvas.nativeCanvas.drawText(shortK(v), x + bw / 2, y - h / 2 + 3.dp.toPx(), sp)
                }
                y -= h
            }
            if (labelEvery > 0 && i % labelEvery == 0) {
                val tot = s.sumOf { it.first.coerceAtLeast(0) }
                if (tot > 0) drawContext.canvas.nativeCanvas.drawText(topLabels?.getOrNull(i) ?: shortK(tot), x + bw / 2, y - 3.dp.toPx(), paint)
            }
            if (i == selected) drawRect(ink, Offset(x - 2, top), Size(bw + 4, hh), style = Stroke(2.dp.toPx()))
        }
        lines.forEachIndexed { li, (vals, c) ->
            val p = Path()
            vals.forEachIndexed { i, v ->
                val x = i * slot + slot / 2; val y = top + hh * (1 - v.toFloat() / maxV)
                if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
            }
            drawPath(p, c, style = Stroke(2.dp.toPx(), pathEffect = if (li == 1) PathEffect.dashPathEffect(floatArrayOf(10f, 8f)) else null))
        }
    }
}

/** подпись столбика: тысячи или «1,2м» */
fun shortK(v: Long): String = if (v >= 1_000_000) String.format(java.util.Locale("ru"), "%.1fм", v / 1e6) else "${(v + 500) / 1000}"

/** Площадь со слоями (каждый слой — значения по месяцам), маркеры закрытия. */
@Composable
fun StackedArea(layers: List<Pair<List<Double>, Color>>, markers: List<Int> = emptyList(), height: Dp = 150.dp) {
    val live = C.live
    Canvas(Modifier.fillMaxWidth().height(height)) {
        val n = layers.firstOrNull()?.first?.size ?: 0
        if (n < 2) return@Canvas
        val tot = DoubleArray(n) { i -> layers.sumOf { it.first[i] } }
        val mx = (tot.maxOrNull() ?: 1.0).coerceAtLeast(1.0)
        val step = size.width / (n - 1)
        val base = DoubleArray(n)
        // рисуем снизу вверх: последний слой — сверху
        for ((vals, c) in layers.reversed()) {
            val p = Path()
            for (i in 0 until n) {
                val y = size.height * (1 - (base[i] + vals[i]) / mx).toFloat()
                if (i == 0) p.moveTo(0f, y) else p.lineTo(i * step, y)
            }
            for (i in n - 1 downTo 0) p.lineTo(i * step, size.height * (1 - base[i] / mx).toFloat())
            p.close(); drawPath(p, c)
            for (i in 0 until n) base[i] += vals[i]
        }
        for (mk in markers) if (mk in 0 until n) drawCircle(live, 4.dp.toPx(), Offset(mk * step, size.height - 3))
    }
}

/** Простой линейный график с точкой выделения. */
@Composable
fun LineChart(series: List<Pair<List<Double>, Color>>, mark: Int = -1, height: Dp = 120.dp, dashedSecond: Boolean = true) {
    val ink = MaterialTheme.colorScheme.onSurface
    val grid = MaterialTheme.colorScheme.outlineVariant
    Canvas(Modifier.fillMaxWidth().height(height)) {
        drawLine(grid, Offset(0f, size.height - 1), Offset(size.width, size.height - 1), 1.dp.toPx())
        series.forEachIndexed { si, (vals, c) ->
            if (vals.size < 2) return@forEachIndexed
            val mx = series.maxOf { sr -> sr.first.maxOrNull() ?: 0.0 }.coerceAtLeast(1e-9); val mn = 0.0
            val step = size.width / (vals.size - 1)
            val p = Path()
            vals.forEachIndexed { i, v ->
                val y = size.height * (1 - ((v - mn) / (mx - mn)).toFloat()) * 0.92f + size.height * 0.04f
                if (i == 0) p.moveTo(0f, y) else p.lineTo(i * step, y)
            }
            drawPath(p, c, style = Stroke(2.5.dp.toPx(), pathEffect = if (dashedSecond && si == 1) PathEffect.dashPathEffect(floatArrayOf(12f, 8f)) else null))
            if (si == 0 && mark in vals.indices) {
                val v = vals[mark]
                val y = size.height * (1 - ((v - mn) / (mx - mn)).toFloat()) * 0.92f + size.height * 0.04f
                drawLine(ink, Offset(mark * step, 0f), Offset(mark * step, size.height), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)))
                drawCircle(ink, 5.dp.toPx(), Offset(mark * step, y))
            }
        }
    }
}


/** Кольцо долей с подписью в центре. */
@Composable
fun Donut(slices: List<Pair<Long, Color>>, center: String, sub: String, size: Dp = 140.dp) {
    val tot = slices.sumOf { it.first.coerceAtLeast(0) }.coerceAtLeast(1)
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val st = 20.dp.toPx(); val sz = Size(this.size.width - st, this.size.height - st); val tl = Offset(st / 2, st / 2)
            drawArc(track, 0f, 360f, false, tl, sz, style = Stroke(st))
            var a = -90f
            slices.forEach { (v, c) -> if (v > 0) { val sw = 360f * v / tot; drawArc(c, a, (sw - 1.5f).coerceAtLeast(0.5f), false, tl, sz, style = Stroke(st)); a += sw } }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(center, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            Text(sub, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
