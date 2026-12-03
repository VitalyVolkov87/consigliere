package com.wolfpaw.consigliere3.ui.screens.goals

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.wolfpaw.consigliere3.core.Kop
import com.wolfpaw.consigliere3.core.YearMonth
import com.wolfpaw.consigliere3.core.engine.CapitalMonth
import com.wolfpaw.consigliere3.core.engine.RoadPoint
import com.wolfpaw.consigliere3.core.engine.RoadStep
import com.wolfpaw.consigliere3.ui.kit.Kit
import com.wolfpaw.consigliere3.ui.kit.KitCard
import com.wolfpaw.consigliere3.ui.kit.KitLabel
import com.wolfpaw.consigliere3.ui.kit.KitRow
import com.wolfpaw.consigliere3.ui.kit.KitText
import com.wolfpaw.consigliere3.ui.kit.KitTitle
import com.wolfpaw.consigliere3.ui.kit.KitType
import com.wolfpaw.consigliere3.ui.kit.cappedTextSp
import com.wolfpaw.consigliere3.ui.kit.rubRoundText
import com.wolfpaw.consigliere3.ui.screens.money.monthTitle

/**
 * Прогноз капитала линией (решение владельца 03.12, `B-285`): линия вместо строк 5/10/20 лет.
 *
 * Своего расчёта здесь нет: точки приходят из серии капитала `Engine.capital`, той же, что стоит
 * на карточке «Капитал». Горизонт выбирает только длину линии и число на ней; ничего не пересчитывается.
 *
 * `[СЛОВА]` ««Цели»: прогноз линией с горизонтами 5/10/20.»
 */

/** Горизонты прогноза: три кнопки под линией. */
internal val FORECAST_HORIZONS: List<Int> = listOf(5, 10, 20)

/** Первый вход показывает пять лет, как в выбранном макете. */
internal const val FORECAST_DEFAULT_YEARS: Int = 5

/**
 * Отрезок серии капитала на выбранный срок: от первого месяца до конца горизонта включительно.
 *
 * План может быть короче горизонта: тогда возвращается весь план, а не выдуманные месяцы.
 * Пустая серия даёт пустую линию, и карточка не рисует ложный ноль.
 */
internal fun forecastLine(capital: List<CapitalMonth>, years: Int): List<CapitalMonth> {
    if (capital.isEmpty() || years <= 0) return emptyList()
    val last = minOf(years * 12, capital.lastIndex)
    return capital.subList(0, last + 1)
}

/** План короче выбранного горизонта: линия кончается раньше срока. */
internal fun forecastEnded(line: List<CapitalMonth>, years: Int): Boolean =
    line.isNotEmpty() && line.size < years * 12 + 1

/** Сумма на конце линии: рубли без копеек, как на карточке «Капитал». */
internal fun forecastValue(end: CapitalMonth): String = rubRoundText(end.capital) + "\u00A0₽"

/**
 * Подпись под числом: «на конец декабря 2031 года», а когда план короче срока,
 * «план кончается на октябрь 2046»: обещать месяц, которого в плане нет, нельзя.
 */
internal fun forecastCaption(end: CapitalMonth, ended: Boolean): String =
    if (ended) {
        "план кончается на " + monthTitle(end.ym.m) + " " + end.ym.y
    } else {
        "на конец " + monthGenitive(end.ym.m) + " " + end.ym.y + " года"
    }

/** Карточка прогноза: число, линия капитала до выбранного срока и три кнопки горизонта. */
@Composable
internal fun ForecastCard(capital: List<CapitalMonth>) {
    if (capital.isEmpty()) return
    var years by remember { mutableStateOf(FORECAST_DEFAULT_YEARS) }
    val line = remember(capital, years) { forecastLine(capital, years) }
    val end = line.lastOrNull() ?: return
    val scale = LocalDensity.current.fontScale
    KitCard(Modifier.testTag("goals-forecast")) {
        KitTitle("Прогноз капитала")
        KitLabel("сколько будет денег по плану: все деньги минус долги")
        KitText(
            forecastValue(end),
            Modifier.testTag("goals-forecast-value"),
            color = if (end.capital.v >= 0L) Kit.Text else Kit.Danger,
            size = cappedTextSp(KitType.Number, scale, 20f),
            weight = FontWeight.ExtraBold,
            maxLines = 2,
        )
        KitLabel(
            forecastCaption(end, forecastEnded(line, years)),
            Modifier.testTag("goals-forecast-caption"),
        )
        ForecastLineChart(line)
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FORECAST_HORIZONS.forEach { horizon ->
                val on = horizon == years
                KitText(
                    horizon.toString() + " лет",
                    Modifier
                        .heightIn(min = Kit.Touch)
                        .background(if (on) Kit.Selected else Kit.SurfaceHigh, androidx.compose.foundation.shape.RoundedCornerShape(Kit.RadiusSmall))
                        .clickable { years = horizon }
                        .padding(horizontal = 14.dp)
                        .testTag("goals-forecast-" + horizon),
                    color = if (on) Kit.Accent else Kit.Muted,
                    size = KitType.Emphasis,
                    weight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                    align = androidx.compose.ui.text.style.TextAlign.Center,
                )
            }
        }
    }
}

/**
 * Линия капитала: заполнение под ней и две подписи года по краям. Масштаб по своим числам,
 * ноль входит в шкалу, если капитал уходит в минус.
 */
@Composable
private fun ForecastLineChart(line: List<CapitalMonth>) {
    if (line.size < 2) return
    val values = remember(line) { line.map { it.capital.v.toFloat() } }
    val lo = remember(values) { minOf(0f, values.min()) }
    val hi = remember(values) { maxOf(0f, values.max()) }
    val span = remember(lo, hi) { (hi - lo).takeIf { it > 0f } ?: 1f }
    Column(Modifier.fillMaxWidth().testTag("goals-forecast-line")) {
        Canvas(Modifier.fillMaxWidth().height(96.dp)) {
            val w = size.width
            val h = size.height
            fun xAt(i: Int): Float = if (values.size == 1) 0f else w * i / (values.size - 1)
            fun yAt(v: Float): Float = h - (v - lo) / span * h
            val stroke = Path()
            values.forEachIndexed { i, v ->
                if (i == 0) stroke.moveTo(xAt(i), yAt(v)) else stroke.lineTo(xAt(i), yAt(v))
            }
            val area = Path().apply {
                addPath(stroke)
                lineTo(w, h)
                lineTo(0f, h)
                close()
            }
            drawPath(area, Kit.Green.copy(alpha = 0.12f))
            // Ноль пунктиром: видно, когда капитал уходит в минус и возвращается.
            if (lo < 0f && hi > 0f) {
                val zero = yAt(0f)
                drawLine(Kit.Line, Offset(0f, zero), Offset(w, zero), 1.dp.toPx(), StrokeCap.Round)
            }
            drawPath(
                stroke,
                Kit.Green,
                style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            KitText(line.first().ym.y.toString(), Modifier.weight(1f), color = Kit.Muted, size = KitType.Small)
            KitText(
                line.last().ym.y.toString(),
                color = Kit.Muted,
                size = KitType.Small,
                align = androidx.compose.ui.text.style.TextAlign.End,
            )
        }
    }
}

/** Месяц в родительном падеже: «декабря». */
private fun monthGenitive(m: Int): String =
    com.wolfpaw.consigliere3.ui.screens.money.monthTitleGenitive(m)

/**
 * Название шага и его сумма: «Долги, 5 699 998 ₽». Суммы нет, когда шаг не посчитать.
 */
internal fun roadLabel(point: RoadPoint): String {
    val title = when (point.step) {
        RoadStep.DEBTS -> "Долги"
        RoadStep.CUSHION -> "Подушка на 3 месяца"
        RoadStep.MILLION -> "Первый миллион"
        RoadStep.INTEREST -> "Жить на проценты"
    }
    val need = point.need?.takeIf { it.v > 0L }?.let { ", " + rubRoundText(it) + "\u00A0₽" }.orEmpty()
    return title + need
}

/**
 * Дата шага или причина, почему её нет: «к августу 2030», «набрана», «не посчитать: ставки нет».
 *
 * Даты долгов стоят с «к»: месяц долга это первый месяц без долга, то есть долг закрыт к его началу.
 * Остальные шаги называют месяц, когда сумма уже набрана.
 */
internal fun roadValue(point: RoadPoint): String {
    val at = point.at
    return when {
        point.done -> when (point.step) {
            RoadStep.DEBTS -> "долгов нет"
            RoadStep.CUSHION -> "набрана"
            RoadStep.MILLION -> "есть"
            RoadStep.INTEREST -> "можно"
        }
        point.need == null -> when (point.step) {
            RoadStep.INTEREST -> "не посчитать: ставки нет"
            else -> "не посчитать: расходов нет"
        }
        at == null -> when (point.step) {
            // Подушка не набирается не из-за конца плана, а потому что копить некуда: накопительного счёта нет.
            RoadStep.CUSHION -> "по плану не наберётся"
            else -> "за планом"
        }
        point.step == RoadStep.DEBTS -> "к " + monthTo(at)
        else -> "в " + monthIn(at)
    }
}

/**
 * Карточка пути: четыре шага первой версии продукта по порядку, у каждого дата или причина её отсутствия.
 *
 * [now] нужен только для подписи под шагами: ставка берётся у накопительного счёта, а не задаётся здесь.
 */
@Composable
internal fun RoadCard(road: List<RoadPoint>, now: YearMonth) {
    if (road.isEmpty()) return
    KitCard(Modifier.testTag("goals-path")) {
        KitTitle("Путь к свободе")
        KitLabel("четыре шага по плану: долги, подушка, первый миллион, проценты")
        road.forEach { point ->
            KitRow(
                label = roadLabel(point),
                modifier = Modifier.testTag("goals-path-" + point.step.name.lowercase()),
                value = roadValue(point),
                valueColor = if (point.done) Kit.Green else Kit.Text,
            )
        }
        KitLabel("проценты считаются по ставке накопительного счёта, а подушка по расходам " + monthGen(now) + ".")
    }
}
