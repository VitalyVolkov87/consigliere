package com.wolfpaw.consigliere3.ui.screens.plan

import com.wolfpaw.consigliere3.ui.kit.KitType
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wolfpaw.consigliere3.core.Kop
import com.wolfpaw.consigliere3.core.YearMonth
import com.wolfpaw.consigliere3.core.engine.MonthBudget
import com.wolfpaw.consigliere3.core.fmtRub
import com.wolfpaw.consigliere3.ui.kit.Kit
import com.wolfpaw.consigliere3.ui.kit.KitCard
import com.wolfpaw.consigliere3.ui.screens.money.monthName
import com.wolfpaw.consigliere3.ui.screens.money.monthTitle
import kotlin.math.abs
import kotlin.math.ceil

/** Сколько ступенек видно на экране сразу: больше двенадцати не читается (п. 2 спеки). */
private const val LadderVisibleSteps = 12

/** Поле лесенки в единицах макета: пол на 100, полоса значений 24..85, всего 118 (п. 2 спеки). */
private const val LadderFieldUnits = 118f

/** Ноль на лесенке не показывается: низшая ступень на 85, высшая на 24, шаг 61 единица. */
private const val LadderLowY = 85f
private const val LadderHighSpan = 61f

/** Ровная ступень, когда все уровни одинаковы: линия посередине полосы значений. */
private const val LadderFlatY = 55f

/** Отступ первого месяца от края: четыре единицы, как в макете. */
private val LadderEdge = 4.dp

/** Полоса подписи значения над полем: одна строка 11 sp. */
private val LadderValueBand = 18.dp

/** Само поле лесенки: 118 единиц макета. */
private val LadderFieldHeight = 118.dp

private val LadderHeight = LadderFieldHeight + LadderValueBand

/** Толщина линии ступеньки и пола. */
private val LadderStroke = 1.8.dp

/** Размер точки отметки: в макете пять единиц у узкого месяца и четыре у закрытия. */
private val LadderDot = 2.6.dp

/** Просвет между подписями месяцев на оси: ближе этого подписи сливаются. */
private val LadderAxisGap = 46.dp

/**
 * Лесенка «На жизнь в месяц» (состояния 3.01 и 3.11).
 *
 * Ступень это месяц горизонта: высота равна уровню жизни, площадка тянется до начала следующей
 * ступени, переход на новую высоту рисуется подъёмом. Ноль на лесенке не показывается, иначе
 * разница 45 000 и 65 900 в полной шкале была бы неразличима (п. 2 спеки):
 *
 *   y = 85 − 61 × (v − v_min) / (v_max − v_min)
 *
 * Подпись значения стоит над первой ступенькой, то есть над текущим месяцем: это та сумма, которую
 * человек видит на экране. Если уровень меняется, к числу добавляется месяц смены. У последней
 * ступеньки стоит её собственное значение с месяцем.
 *
 * Отметки: оранжевая точка у узкого месяца (наименьшие деньги на конец, при равенстве ближайший) и синяя
 * точка в месяце закрытия кредита, то есть в последнем месяце горизонта с обязательством по нему.
 * Нажатие на ступеньку отдаёт её месяц в [onPick].
 *
 * Месяцев на экране не больше двенадцати, дальше лесенка прокручивается вбок. Рисуется Canvas-ом:
 * библиотека графиков потянула бы зависимость ради одной картинки.
 */
@Composable
fun PlanLadder(
    plan: List<MonthBudget>,
    onPick: (YearMonth) -> Unit,
    modifier: Modifier = Modifier,
) {
    KitCard(modifier) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("На жизнь в месяц", color = Kit.Text, fontSize = KitType.Body.sp, fontWeight = FontWeight.Medium)
            Text("нажмите на ступеньку", color = Kit.Muted, fontSize = KitType.Caption.sp)
        }
        if (plan.isEmpty()) {
            Text("Месяцев плана пока нет", color = Kit.Muted, fontSize = KitType.Label.sp)
        } else {
            LadderPlot(plan, onPick)
        }
    }
}

/** Полотно лесенки: ширина по числу месяцев, прокрутка вбок, нажатие по ступеньке. */
@Composable
private fun LadderPlot(plan: List<MonthBudget>, onPick: (YearMonth) -> Unit) {
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val scroll = rememberScrollState()
    val steps = plan.size
    val marks = remember(plan) { loanMarks(plan) }
    // Узкий месяц: где денег на конец меньше всего. Именно он держит ровную сумму, а не самый
    // бедный по доходу: в книге владельца так помечается январь, хотя доход минимален в декабре.
    val narrow = remember(plan) { (0 until steps).minByOrNull { plan[it].moneyEnd.v } }
    val description = remember(plan) { ladderDescription(plan) }
    val pick by rememberUpdatedState(onPick)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val viewportPx = with(density) { maxWidth.toPx() }
        val edgePx = with(density) { LadderEdge.toPx() }
        // Двенадцать ступенек на экран: при большем числе месяцев полотно едет вбок, шаг ровно двенадцатая часть экрана.
        val contentPx = if (steps <= LadderVisibleSteps) {
            viewportPx
        } else {
            viewportPx * steps / LadderVisibleSteps + edgePx
        }
        val stepPx = (contentPx - edgePx) / steps
        Box(Modifier.fillMaxWidth().horizontalScroll(scroll)) {
            Canvas(
                Modifier
                    .width(with(density) { contentPx.toDp() })
                    .height(LadderHeight)
                    .testTag("plan-ladder")
                    .semantics { contentDescription = description }
                    .pointerInput(plan, stepPx) {
                        detectTapGestures { point ->
                            if (steps > 0 && stepPx > 0f) {
                                val i = ((point.x - edgePx) / stepPx).toInt().coerceIn(0, steps - 1)
                                pick(plan[i].ym)
                            }
                        }
                    },
            ) {
                drawLadder(plan, edgePx, stepPx, marks, narrow, measurer)
            }
        }
    }
}

/** Отметка на лесенке: месяц, центр ступеньки, подпись и цвет точки. */
private class LadderMark(val index: Int, val text: String, val color: Color)

/** Отрисовка лесенки: пол, ступеньки, точки отметок, подписи. */
private fun DrawScope.drawLadder(
    plan: List<MonthBudget>,
    edge: Float,
    step: Float,
    marks: List<LadderMark>,
    narrow: Int?,
    measurer: TextMeasurer,
) {
    val steps = plan.size
    if (steps <= 0 || step <= 0f || size.width <= 0f) return
    val width = size.width
    val band = LadderValueBand.toPx()
    val unit = (size.height - band) / LadderFieldUnits
    fun py(design: Float): Float = band + design * unit

    val levels = FloatArray(steps) { plan[it].level.v.toFloat() }
    val vmin = levels.minOrNull() ?: 0f
    val vmax = levels.maxOrNull() ?: 0f
    val flat = vmax - vmin < 1f
    fun levelY(i: Int): Float =
        if (flat) LadderFlatY else LadderLowY - LadderHighSpan * (levels[i] - vmin) / (vmax - vmin)

    // Пол: линия, от которой считаются ступеньки. Нулевого уровня тут нет, это только подложка.
    drawLine(Kit.Line, Offset(0f, py(100f)), Offset(width, py(100f)), strokeWidth = 1.dp.toPx())

    // Ступеньки: подъём на новую высоту и площадка до начала следующего месяца.
    val stroke = LadderStroke.toPx()
    var prev = 100f
    for (i in 0 until steps) {
        val x0 = edge + i * step
        val x1 = (x0 + step).coerceAtMost(width)
        val y = levelY(i)
        if (abs(prev - y) > 0.4f) {
            drawLine(Kit.Accent, Offset(x0, py(prev)), Offset(x0, py(y)), strokeWidth = stroke, cap = StrokeCap.Round)
        }
        drawLine(Kit.Accent, Offset(x0, py(y)), Offset(x1, py(y)), strokeWidth = stroke, cap = StrokeCap.Round)
        prev = y
    }

    val valueStyle = TextStyle(color = Kit.Text, fontSize = KitType.Caption.sp, fontWeight = FontWeight.Medium)
    val axisStyle = TextStyle(color = Kit.Muted, fontSize = 10.sp)
    val markStyle = TextStyle(color = Kit.Muted, fontSize = 10.sp)

    fun measure(text: String, style: TextStyle): TextLayoutResult = measurer.measure(
        text = AnnotatedString(text),
        style = style,
        overflow = TextOverflow.Clip,
        softWrap = false,
        maxLines = 1,
    )

    // Что уже подписано: две подписи не должны наехать друг на друга.
    val used = mutableListOf<Rect>()

    fun put(layout: TextLayoutResult, left: Float, top: Float, color: Color = Color.Unspecified) {
        val tw = layout.size.width.toFloat()
        val th = layout.size.height.toFloat()
        if (tw <= 0f) return
        val x = left.coerceIn(0f, maxOf(0f, width - tw))
        val y = top.coerceIn(0f, maxOf(0f, size.height - th))
        val rect = Rect(Offset(x, y), Size(tw, th))
        if (used.any { it.overlaps(rect) }) return
        used += rect
        drawText(layout, color = color, topLeft = Offset(x, y))
    }

    // Точки отметок: сначала узкий месяц, потом месяцы закрытия кредитов.
    val order = buildList {
        if (narrow != null) add(LadderMark(narrow, "узко: " + monthTitle(plan[narrow].ym.m), Kit.Warn))
        addAll(marks)
    }
    for (mark in order) {
        val i = mark.index.coerceIn(0, steps - 1)
        val cx = edge + (i + 0.5f) * step
        drawCircle(mark.color, radius = LadderDot.toPx(), center = Offset(cx, py(levelY(i))))
    }

    // Подписи отметок: под точкой, в пустой полосе между ступенькой и полом.
    for (mark in order) {
        val i = mark.index.coerceIn(0, steps - 1)
        val cx = edge + (i + 0.5f) * step
        val layout = measure(mark.text, markStyle)
        // Ниже пола подпись не уходит: там уже стоят месяцы оси.
        val top = py(levelY(i) + 3f).coerceAtMost(py(100f) - layout.size.height)
        put(layout, cx - layout.size.width / 2f, top, mark.color)
    }

    // Подписи месяцев: края обязательны, промежуточные ставятся с просветом и без наезда.
    val firstLabel = measure(ladderMonthLabel(plan[0].ym), axisStyle)
    put(firstLabel, edge, py(102f))
    val lastLabel = measure(ladderMonthLabel(plan[steps - 1].ym), axisStyle)
    put(lastLabel, width - lastLabel.size.width, py(102f))
    if (steps > 2) {
        val stride = maxOf(1, ceil(LadderAxisGap.toPx() / step).toInt())
        var i = stride
        while (i < steps - 1) {
            val cx = edge + (i + 0.5f) * step
            val layout = measure(ladderMonthLabel(plan[i].ym), axisStyle)
            put(layout, cx - layout.size.width / 2f, py(102f))
            i += stride
        }
    }

    // Значение над первой ступенькой: это сумма текущего месяца, с месяцем смены уровня.
    val current = buildString {
        append(fmtRub(plan[0].level))
        val change = (1 until steps).firstOrNull { abs(levels[it] - levels[0]) > 0.5f }
        if (change != null) {
            append(" до ")
            append(monthName(plan[change].ym.m))
        }
    }
    val currentLayout = measure(current, valueStyle)
    put(currentLayout, edge, band - currentLayout.size.height - 1.dp.toPx())
    if (steps > 1) {
        val tail = measure(fmtRub(plan[steps - 1].level) + " · " + ladderMonthLabel(plan[steps - 1].ym), valueStyle)
        put(tail, width - tail.size.width, band - tail.size.height - 1.dp.toPx())
    }
}

/**
 * Месяцы закрытия кредитов по самому плану: последний месяц, в котором по кредиту есть обязательство.
 * Кредит, который тянется до конца горизонта, закрытым не считается и отметки не получает.
 */
private fun loanMarks(plan: List<MonthBudget>): List<LadderMark> {
    if (plan.size < 2) return emptyList()
    val lastMonth = LinkedHashMap<String, Pair<String, Int>>()
    plan.forEachIndexed { index, month ->
        for (o in month.obligations) {
            val id = when {
                o.ref.startsWith("loan:") -> o.ref.removePrefix("loan:")
                o.ref.startsWith("prepay:") -> o.ref.removePrefix("prepay:")
                else -> null
            } ?: continue
            // Название берём первое встреченное: «Платёж: Кредитка», а не «Досрочно: Кредитка».
            val name = o.title.substringAfter(": ", o.title).trim()
            val seen = lastMonth[id]
            lastMonth[id] = (seen?.first ?: name) to index
        }
    }
    return lastMonth.entries
        .filter { it.value.second < plan.lastIndex }
        .map { LadderMark(it.value.second, "закрыт " + it.value.first, Kit.Accent) }
        .sortedBy { it.index }
}

/** Подпись месяца на оси: «ноя 26». */
private fun ladderMonthLabel(ym: YearMonth): String {
    val names = listOf("янв", "фев", "мар", "апр", "май", "июн", "июл", "авг", "сен", "окт", "ноя", "дек")
    return names[(ym.m - 1).coerceIn(0, 11)] + " " + (ym.y % 100).toString().padStart(2, '0')
}

/** Что прочитает озвучка: вся лесенка словами. */
private fun ladderDescription(plan: List<MonthBudget>): String {
    if (plan.isEmpty()) return "Лесенка на жизнь: плана пока нет"
    val min = plan.minOfOrNull { it.level.v } ?: 0L
    val max = plan.maxOfOrNull { it.level.v } ?: 0L
    val range = if (min == max) fmtRub(Kop(min)) else "от ${fmtRub(Kop(min))} до ${fmtRub(Kop(max))}"
    return "Лесенка на жизнь: ${plan.size} мес., $range. Нажмите на ступеньку, чтобы открыть месяц."
}
