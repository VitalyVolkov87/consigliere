@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package ru.vitaly.budget.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.YearMonth
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToLong

data class ChartSeries(val name: String, val values: List<Double>, val color: Color, val area: Boolean = false, val dashed: Boolean = false)

/** Короткая подпись суммы: 1,2 млн / 450 тыс / 900. */
fun shortMoney(v: Double): String {
    val a = abs(v); val sign = if (v < 0) "−" else ""
    return sign + when {
        a >= 1_000_000 -> String.format(java.util.Locale("ru"), if (a >= 10_000_000) "%.0f млн" else "%.1f млн", a / 1_000_000).replace(",0 ", " ")
        a >= 1_000 -> "${(a / 1000).roundToLong()} тыс"
        else -> a.roundToLong().toString()
    }
}

private fun niceStep(range: Double, ticks: Int): Double {
    if (range <= 0) return 1.0
    val raw = range / ticks
    val mag = 10.0.pow(floor(log10(raw)))
    val n = raw / mag
    return mag * when { n <= 1 -> 1.0; n <= 2 -> 2.0; n <= 5 -> 5.0; else -> 10.0 }
}

/** График по месяцам: оси с подписями, области/линии, нажатие или проведение пальцем — подсказка со значениями. */
@Composable
fun ProChart(series: List<ChartSeries>, x: List<YearMonth>, height: Dp = 210.dp, fmt: (Double) -> String = ::shortMoney) {
    val n = x.size
    if (n < 2 || series.isEmpty()) return
    var sel by remember(n, series.size) { mutableStateOf<Int?>(null) }
    val ink = MaterialTheme.colorScheme.onSurface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val grid = MaterialTheme.colorScheme.outlineVariant
    val leftDp = 46.dp; val bottomDp = 20.dp
    val all = series.flatMap { it.values }
    val lo0 = minOf(0.0, all.minOrNull() ?: 0.0); val hi0 = maxOf(0.0, all.maxOrNull() ?: 1.0)
    val step = niceStep(hi0 - lo0, 4)
    val lo = floor(lo0 / step) * step; val hi = ceil(hi0 / step) * step + if (hi0 == lo0) step else 0.0
    Box(Modifier.fillMaxWidth()) {
        Canvas(Modifier.fillMaxWidth().height(height)
            .pointerInput(n) {
                val l = leftDp.toPx()
                detectTapGestures { o -> val i = ((o.x - l) / ((size.width - l) / (n - 1))).let { Math.round(it) }.coerceIn(0, n - 1); sel = if (sel == i) null else i }
            }
            .pointerInput(n) {
                val l = leftDp.toPx()
                detectHorizontalDragGestures { ch, _ -> sel = ((ch.position.x - l) / ((size.width - l) / (n - 1))).let { Math.round(it) }.coerceIn(0, n - 1) }
            }) {
            val l = leftDp.toPx(); val b = bottomDp.toPx()
            val w = size.width - l; val h = size.height - b
            fun xp(i: Int) = l + w * i / (n - 1)
            fun yp(v: Double) = (h * (1 - (v - lo) / (hi - lo))).toFloat()
            val paint = android.graphics.Paint().apply { isAntiAlias = true; textSize = 10.sp.toPx(); color = muted.toArgb() }
            // сетка и подписи Y
            var t = lo
            while (t <= hi + step / 2) {
                val y = yp(t)
                drawLine(if (abs(t) < step / 2) ink.copy(alpha = .5f) else grid, Offset(l, y), Offset(size.width, y), if (abs(t) < step / 2) 1.5.dp.toPx() else 1.dp.toPx())
                paint.textAlign = android.graphics.Paint.Align.RIGHT
                drawContext.canvas.nativeCanvas.drawText(fmt(t), l - 4.dp.toPx(), y + 3.dp.toPx(), paint)
                t += step
            }
            // подписи X: январь каждого года или каждые несколько месяцев
            paint.textAlign = android.graphics.Paint.Align.CENTER
            // шаг подписей — чтобы не налезали друг на друга при любой ширине
            val pxPerMonth = w / (n - 1)
            val gap = 8.dp.toPx()
            val every = listOf(1, 2, 3, 6, 12, 24, 36, 60, 120).first { e ->
                val sample = if (e >= 12) "2046" else "фев 46"
                paint.measureText(sample) + gap <= pxPerMonth * e
            }
            for (i in 0 until n) {
                val ym = x[i]
                val show = if (every >= 12) ym.monthValue == 1 && (ym.year % (every / 12) == 0) else (i % every == 0)
                if (!show) continue
                val lab = if (every >= 12) ym.year.toString() else if (ym.monthValue == 1 || i == 0) "${monthAbbr(ym)} ${ym.year % 100}" else monthAbbr(ym)
                drawContext.canvas.nativeCanvas.drawText(lab, xp(i), size.height - 4.dp.toPx(), paint)
                drawLine(grid, Offset(xp(i), h), Offset(xp(i), h + 3.dp.toPx()), 1.dp.toPx())
            }
            // ряды
            for (sr in series) {
                if (sr.values.size < 2) continue
                if (sr.area) {
                    val p = Path(); p.moveTo(xp(0), yp(0.0))
                    sr.values.forEachIndexed { i, v -> p.lineTo(xp(i), yp(v)) }
                    p.lineTo(xp(sr.values.size - 1), yp(0.0)); p.close()
                    drawPath(p, sr.color.copy(alpha = 0.18f))
                }
                val line = Path()
                sr.values.forEachIndexed { i, v -> if (i == 0) line.moveTo(xp(i), yp(v)) else line.lineTo(xp(i), yp(v)) }
                drawPath(line, sr.color, style = Stroke(2.2.dp.toPx(), pathEffect = if (sr.dashed) PathEffect.dashPathEffect(floatArrayOf(10f, 7f)) else null))
            }
            sel?.let { i ->
                drawLine(ink.copy(alpha = .6f), Offset(xp(i), 0f), Offset(xp(i), h), 1.dp.toPx())
                for (sr in series) sr.values.getOrNull(i)?.let { drawCircle(sr.color, 4.dp.toPx(), Offset(xp(i), yp(it))) }
            }
        }
        sel?.let { i ->
            val right = i < n / 2
            Column(Modifier.align(if (right) Alignment.TopEnd else Alignment.TopStart).padding(start = if (right) 0.dp else leftDp + 4.dp, end = 4.dp, top = 2.dp)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = .95f), RoundedCornerShape(10.dp)).padding(horizontal = 10.dp, vertical = 6.dp)) {
                Text(monthName(x[i]), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                for (sr in series) sr.values.getOrNull(i)?.let { v ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Dot(sr.color, 7.dp); Spacer(Modifier.width(4.dp))
                        Text("${sr.name}: ${money(v.roundToLong())}", fontSize = 12.sp)
                    }
                }
            }
        }
    }
    FlowRow(Modifier.padding(top = 4.dp)) {
        series.forEach { sr ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(end = 12.dp)) {
                Dot(sr.color, 8.dp); Spacer(Modifier.width(4.dp))
                Text(sr.name + if (sr.dashed) " (пунктир)" else "", fontSize = 11.sp, color = muted)
            }
        }
    }
    Text("нажми или проведи пальцем по графику — увидишь значения", fontSize = 10.sp, color = muted)
}

private val abbr = listOf("янв", "фев", "мар", "апр", "май", "июн", "июл", "авг", "сен", "окт", "ноя", "дек")
fun monthAbbr(ym: YearMonth) = abbr[ym.monthValue - 1]
