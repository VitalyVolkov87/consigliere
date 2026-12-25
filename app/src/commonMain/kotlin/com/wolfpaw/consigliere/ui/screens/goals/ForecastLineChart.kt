package com.wolfpaw.consigliere.ui.screens.goals

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.wolfpaw.consigliere.core.finance.FinanceCapitalMonth
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitText
import com.wolfpaw.consigliere.ui.kit.KitType
import com.wolfpaw.consigliere.ui.kit.cappedTextSp
import com.wolfpaw.consigliere.ui.screens.money.monthTitle
import com.wolfpaw.consigliere.ui.screens.money.rubAmount

/**
 * Линия капитала (решение владельца 03.12, `B-285`, слова 09.12).
 *
 * Заливка идёт от линии до нулевой отметки: ниже нуля красная, выше зелёная. Раньше заливка
 * шла до низа графика, и минус читался как рост. Годы подписаны двумя последними цифрами,
 * каждый год своей ячейкой по числу месяцев, поэтому подпись стоит под первым месяцем года.
 * Нажатие ставит вертикальную полосу и показывает точную сумму и месяц.
 */
@Composable
internal fun ForecastLineChart(line: List<FinanceCapitalMonth>) {
    if (line.size < 2) return
    val values = remember(line) { line.map { it.capital.v.toFloat() } }
    val lo = remember(values) { minOf(0f, values.min()) }
    val hi = remember(values) { maxOf(0f, values.max()) }
    val span = remember(lo, hi) { (hi - lo).takeIf { it > 0f } ?: 1f }
    val scale = remember(lo, hi) { axisScale(lo.toLong(), hi.toLong()) }
    val fontScale = LocalDensity.current.fontScale
    val labelSize = cappedTextSp(KitType.Small, fontScale, 10f)
    // Строка подписи растёт вместе со шрифтом: колонка и высота считаются от неё, а не от 44 dp.
    val labelH = 16.dp * fontScale
    val chartH = maxOf(96.dp, labelH * 3)
    var picked by remember(line) { mutableStateOf<Int?>(null) }
    val leftInset = 56.dp
    Column(Modifier.fillMaxWidth().testTag("goals-forecast-line")) {
        KitText(
            "капитал, " + scale.unit,
            Modifier.testTag("goals-forecast-axis"),
            color = Kit.Muted,
            size = labelSize,
        )
        // Ноль у самой верхней или нижней подписи не рисуем: две подписи в одной строке не читаются.
        val zeroVisible = lo < 0f && hi > 0f
        val zeroRaw = if (zeroVisible) chartH * (1f - (0f - lo) / span) else 0.dp
        val zeroY = (zeroRaw - labelH / 2).coerceIn(0.dp, (chartH - labelH).coerceAtLeast(0.dp))
        val zeroLabelFits = zeroVisible && zeroY > labelH + 2.dp && zeroY < chartH - labelH - 2.dp
        Box(Modifier.fillMaxWidth().height(chartH)) {
            Canvas(
                Modifier
                    .fillMaxWidth()
                    .height(chartH)
                    .testTag("goals-forecast-touch")
                    .pointerInput(values.size) {
                        detectTapGestures { off ->
                            picked = forecastIndexAt(off.x, leftInset.toPx(), size.width.toFloat(), values.size)
                        }
                    },
            ) {
                val w = size.width
                val h = size.height
                val left = leftInset.toPx()
                val plotW = (w - left).coerceAtLeast(1f)
                fun xAt(i: Int): Float = left + if (values.size == 1) 0f else plotW * i / (values.size - 1)
                fun yAt(v: Float): Float = h - (v - lo) / span * h
                val stroke = Path()
                values.forEachIndexed { i, v ->
                    if (i == 0) stroke.moveTo(xAt(i), yAt(v)) else stroke.lineTo(xAt(i), yAt(v))
                }
                // Полоса между линией и нулём: ниже нуля красная, выше зелёная.
                val band = Path().apply {
                    addPath(stroke)
                    lineTo(xAt(values.lastIndex), yAt(0f))
                    lineTo(xAt(0), yAt(0f))
                    close()
                }
                val zero = yAt(0f)
                clipRect(0f, zero, w, h) { drawPath(band, Kit.Danger.copy(alpha = 0.18f)) }
                clipRect(0f, 0f, w, zero) { drawPath(band, Kit.Green.copy(alpha = 0.18f)) }
                if (zeroVisible) {
                    drawLine(Kit.Line, Offset(0f, zero), Offset(w, zero), 1.dp.toPx(), StrokeCap.Round)
                }
                val lineColor = if (values.last() >= 0f) Kit.Green else Kit.Danger
                drawPath(
                    stroke,
                    lineColor,
                    style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
                picked?.let { raw ->
                    val i = raw.coerceIn(0, values.lastIndex)
                    val x = xAt(i)
                    drawLine(Kit.Accent, Offset(x, 0f), Offset(x, h), 1.dp.toPx(), StrokeCap.Round)
                    drawCircle(Kit.Accent, 3.dp.toPx(), Offset(x, yAt(values[i])))
                }
            }
            KitText(
                axisLabel(hi.toLong(), scale),
                Modifier.align(Alignment.TopStart).testTag("goals-forecast-hi"),
                color = Kit.Muted,
                size = labelSize,
            )
            if (zeroLabelFits) {
                KitText(
                    "0",
                    Modifier.align(Alignment.TopStart).offset(y = zeroY).testTag("goals-forecast-zero"),
                    color = Kit.Muted,
                    size = labelSize,
                )
            }
            KitText(
                axisLabel(lo.toLong(), scale),
                Modifier.align(Alignment.BottomStart).testTag("goals-forecast-lo"),
                color = Kit.Muted,
                size = labelSize,
            )
            picked?.let { raw ->
                val i = raw.coerceIn(0, line.lastIndex)
                val month = line[i]
                ForecastTip(
                    text = rubAmount(month.capital),
                    caption = monthTitle(month.ym.m) + " " + month.ym.y,
                    modifier = Modifier
                        .align(if (i <= values.lastIndex / 2) Alignment.TopEnd else Alignment.TopStart)
                        .padding(top = 2.dp, start = leftInset),
                )
            }
        }
        // Годы под линией: подпись стоит под первым месяцем года, две последние цифры.
        // Если два года стоят слишком близко, второй пропускается: наложение хуже пропуска.
        BoxWithConstraints(Modifier.fillMaxWidth().height(labelH).padding(top = 4.dp)) {
            val plotStart = leftInset
            val plotW = (maxWidth - plotStart).coerceAtLeast(1.dp)
            val years = line.map { it.ym.y }.distinct()
            var lastX = -100.dp
            years.forEachIndexed { index, year ->
                val first = line.indexOfFirst { it.ym.y == year }
                val x = plotStart + plotW * (first.toFloat() / (line.size - 1).coerceAtLeast(1))
                val isLast = index == years.lastIndex
                if (isLast || x - lastX >= 28.dp) {
                    val spot = if (isLast) (x - 16.dp).coerceIn(plotStart, maxWidth - 16.dp) else x
                    KitText(
                        (year % 100).toString().padStart(2, '0'),
                        Modifier.offset(x = spot),
                        color = Kit.Muted,
                        size = labelSize,
                        maxLines = 1,
                    )
                    lastX = x
                }
            }
        }
    }
}

/**
 * Месяц под пальцем: доля ширины графика переводится в номер месяца.
 * [left] это отступ подписи оси, [width] полная ширина холста.
 */
internal fun forecastIndexAt(x: Float, left: Float, width: Float, count: Int): Int {
    if (count <= 1) return 0
    val plot = (width - left).coerceAtLeast(1f)
    val t = ((x - left) / plot).coerceIn(0f, 1f)
    return kotlin.math.round(t * (count - 1)).toInt().coerceIn(0, count - 1)
}

/** Подсказка нажатия: точная сумма и месяц в углу графика. */
@Composable
private fun ForecastTip(text: String, caption: String, modifier: Modifier) {
    Column(
        modifier
            .background(Kit.SurfaceHigh, RoundedCornerShape(Kit.RadiusSmall))
            .padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
        KitText(text, color = Kit.Text, size = KitType.Label, weight = FontWeight.SemiBold)
        KitText(caption, color = Kit.Muted, size = KitType.Small)
    }
}
