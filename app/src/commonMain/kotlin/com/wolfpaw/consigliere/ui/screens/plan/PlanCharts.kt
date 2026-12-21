package com.wolfpaw.consigliere.ui.screens.plan

import androidx.compose.foundation.Canvas
import com.wolfpaw.consigliere.ui.kit.Months
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick as semanticsOnClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.engine.CapitalMonth
import com.wolfpaw.consigliere.core.engine.MonthBudget
import com.wolfpaw.consigliere.core.engine.isBillLike
import com.wolfpaw.consigliere.core.engine.MonthPart
import com.wolfpaw.consigliere.core.fmtRub
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitEmpty
import com.wolfpaw.consigliere.ui.kit.rubText
import com.wolfpaw.consigliere.ui.kit.KitIcon
import com.wolfpaw.consigliere.ui.kit.KitIconButton
import com.wolfpaw.consigliere.ui.kit.KitIconView
import com.wolfpaw.consigliere.ui.kit.KitType
import com.wolfpaw.consigliere.ui.kit.accessibleClick
import com.wolfpaw.consigliere.ui.kit.cappedTextSp
import com.wolfpaw.consigliere.ui.screens.money.monthIn
import com.wolfpaw.consigliere.ui.screens.money.monthTitle
import com.wolfpaw.consigliere.ui.screens.money.rubAmount
import com.wolfpaw.consigliere.ui.screens.money.titleCase
import kotlin.math.abs

/** Диаграмма набора плана: у каждого набора своя. */
enum class PlanChartKind { LIFE, WATERFALL, DEBT, CAPITAL, INCOME }

/**
 * Какая диаграмма у набора. Набор «Все» показывает водопад месяца (начало, доходы, обязательства,
 * жизнь, поправки, конец), набор «На жизнь» показывает уровень жизни месячными столбиками, «Кредиты»
 * остаток долга или проценты месяца по выбору, «Капитал» три линии с нулём и минусом, «Доходы»
 * столбики по видам выплат.
 */
internal fun chartOfSet(setId: String): PlanChartKind = when (setId) {
    "all" -> PlanChartKind.WATERFALL
    "life" -> PlanChartKind.LIFE
    "loans" -> PlanChartKind.DEBT
    "capital" -> PlanChartKind.CAPITAL
    "income" -> PlanChartKind.INCOME
    else -> PlanChartKind.LIFE
}

/**
 * Цвета линий: различимые на своей подложке. Список собирается при каждом обращении, а не один раз
 * при загрузке: иначе график запомнил бы палитру, с которой приложение запустилось, и в светлой теме
 * остался бы светло-пастельным на белом (`B-45`).
 */
private val ChartPalette: List<Color>
    get() = listOf(Kit.Green, Kit.Danger, Kit.Accent, Kit.Warn, Kit.Violet)

/** Верхняя граница окна диаграммы: три года. */
private const val MaxWindowMonths = 36

/** Меньше года окно не бывает: на трёх точках линию не читают. */
private const val MinWindowMonths = 12

/** Окно столбиков: от шести месяцев. Столбик шире линии, месяцу нужно место под подпись. */
private const val MinBarWindowMonths = 6

/** Окно столбиков: не больше года. Дальше столбик становится тоньше подписи под ним. */
private const val MaxBarWindowMonths = 12

/** Поле диаграммы по высоте. Даты стоят вне его, денежная ось подписана слева. */
private val PlotField = 116.dp

/** Просвет между шкалой рублей и полем. */
private val ScaleGap = 6.dp

/** Кегль подписей осей. Мельче 11 sp не бывает, число подписей уменьшается (задание ревью). */
private const val AxisSp = 11f

/** Кегль подписи столбика: 9 sp, но не крупнее 9 dp по высоте экрана. */
private const val BarLabelSp = 9f

/**
 * Кегль подписи столбика. На масштабе шрифта 2,0 подпись не растёт: иначе «−130» становится шире
 * своего столбика и налезает на соседа. Точная сумма месяца и так стоит над полем.
 */
private fun barLabelSp(fontScale: Float): Float = BarLabelSp / fontScale.coerceAtLeast(1f)

/** Высота блока легенды: три строки. */

/** Высота объяснения вместо пустого поля диаграммы. */
private val EmptyHeight = 116.dp

/** Доля поля сверху и снизу: столбик не упирается в край и в подпись. */
private const val FieldPad = 0.05f

/** Подписи месяцев под полем: три буквы, чтобы влезало по четыре штуки в окно. */
/**
 * Один ряд диаграммы: значения по точкам, цвет, подпись и значение для легенды.
 * null значит «точки нет»: линия рвётся, а не тянется нулём.
 */
internal class Series(
    val values: List<Long?>,
    val color: Color,
    val name: String,
    val value: String = "",
    /**
     * Залить область под линией (решение владельца 02.12, пункт 12: «посмотри, как в „Деньгах"»).
     * В приложении «Деньги» накопления залиты зелёным вверх от нуля, долги красным вниз.
     */
    val fill: Boolean = false,
    /** Пунктир: так в «Деньгах» показан капитал и вариант «без досрочки». */
    val dashed: Boolean = false,
)

/** Данные набора: ряды по месяцам или водопад периода. */
internal class ChartContent(
    val series: List<Series> = emptyList(),
    val bars: Boolean = false,
    val waterfall: Waterfall? = null,
    /**
     * Итог выбранного месяца для чтения над полем: у столбиков с накоплением три числа подряд
     * не читаются, а верх столбика и есть доход месяца. Разбор по видам стоит в легенде.
     */
    val total: String? = null,
)

/**
 * Что читается на наборе «Кредиты»: остаток долга по месяцам.
 *
 * Раньше над полем стояли кнопки «Долг» и «Проценты». Решение владельца 03.12: «Убери эти
 * идиотские кнопки над графиком, у других графиков нет кнопок». Переключателя больше нет:
 * набор «Кредиты» показывает долг, проценты видны в таблице столбцом платежей.
 */
/**
 * Слова вместо пустого поля диаграммы: null значит «есть что рисовать».
 *
 * Пустое поле с подписями «Начало · Жизнь · Конец» человек читает как поломку: числа есть,
 * а рисунка нет. Поэтому у пустоты есть слова, и они называют причину (B-71).
 */
internal fun ChartContent.emptyWords(kind: PlanChartKind, selected: YearMonth): String? {
    val nothing = if (waterfall != null) {
        waterfall.start == 0L && waterfall.end == 0L && waterfall.life == 0L && waterfall.steps.all { it.delta == 0L }
    } else {
        series.all { row -> row.values.all { it == null || it == 0L } }
    }
    if (!nothing) return null
    return when (kind) {
        PlanChartKind.WATERFALL -> "В " + monthIn(selected.m) + " нет ни доходов, ни платежей, ни жизни"
        PlanChartKind.LIFE -> "Сумма на жизнь ещё не вписана: все месяцы плана нулевые"
        // Нулевой долг и отсутствие расчёта это разные вещи: закрытый кредит это ноль,
        // а ряд без единой точки значит, что капитал месяца не посчитан.
        PlanChartKind.DEBT -> if (series.all { row -> row.values.all { it == null } }) {
            "Данных о долге нет: капитал месяца не рассчитан"
        } else {
            "Долгов в плане нет: платить нечего"
        }
        PlanChartKind.CAPITAL -> "Накоплений и долгов в плане нет: капитал нулевой"
        PlanChartKind.INCOME -> "Доходов в плане нет: все месяцы нулевые"
    }
}

/**
 * Шаг водопада: имя, изменение уровня в копейках со своим знаком и цвет.
 *
 * Знак это не украшение. Платёж и жизнь уменьшают деньги, возврат перевода и поправка сверки
 * могут их увеличить. Раньше разметка вычитала величину каждого шага, а конец считался по формуле
 * со своим знаком у переводов и поправок, и промежуточный уровень расходился с концом.
 */
internal class WaterfallStep(val name: String, val delta: Long, val color: Color)

/** Начало с доходами: первый столбик водопада. */
internal const val WATERFALL_START = "Начало с доходами"

/** Жизнь месяца: единственный расход, у которого нет статьи обязательств. */
internal const val WATERFALL_LIFE = "Жизнь"

/** Конец месяца: последний столбик водопада. */
internal const val WATERFALL_END = "Конец месяца"

/** Конец периода месяца: последний столбик водопада выбранной части (`B-503`). */
internal const val WATERFALL_PERIOD_END = "Конец периода"

/**
 * Водопад периода: начало с доходами, шаги, жизнь и конец.
 *
 * Конец не хранится, а выводится из начала, шагов и жизни: сумма шагов и жизнь всегда дают ровно
 * то число, которое нарисовано последним столбиком. Расхождение промежуточного уровня с итогом
 * поэтому невозможно, а тест сверяет конец с деньгами месяца из плана.
 */
internal class Waterfall(
    val start: Long,
    val steps: List<WaterfallStep>,
    val life: Long,
    /**
     * Резерв конца месяца: отложенное месяца, то есть остаток минус ровная жизнь (решение владельца
     * 02.12, пункт 15). Это сглаживание с жирного месяца на тонкий, а не платежи следующего месяца.
     */
    val reserve: Long = 0L,
    /** Имя последнего столбика: «Конец месяца» для месяца, «Конец периода» для части (`B-503`). */
    val endName: String = WATERFALL_END,
) {
    /** Деньги на конец периода: начало плюс шаги минус жизнь. */
    val end: Long get() = start + steps.sumOf { it.delta } - life
}

/** Столбик водопада: от какого уровня к какому, цвет и итоговый ли он. */
internal class WaterfallBar(
    val name: String,
    val from: Long,
    val to: Long,
    val color: Color,
    val total: Boolean,
    /** У конца месяца: сколько из этого столбика уже обещано следующему месяцу. */
    val reserve: Long = 0L,
) {
    /** Изменение уровня этим столбиком: у платежа минус, у возврата перевода плюс. */
    val delta: Long get() = to - from
}

/**
 * Столбики водопада по порядку. Уровень идёт от начала через шаги и жизнь к концу, поэтому высота
 * каждого столбика это ровно его сумма, а последний столбик стоит на конце.
 */
internal fun waterfallBars(w: Waterfall): List<WaterfallBar> {
    var level = w.start
    val out = ArrayList<WaterfallBar>(w.steps.size + 3)
    out += WaterfallBar(WATERFALL_START, 0L, w.start, Kit.Violet, true)
    w.steps.forEach { step ->
        out += WaterfallBar(step.name, level, level + step.delta, step.color, false)
        level += step.delta
    }
    out += WaterfallBar(WATERFALL_LIFE, level, level - w.life, Kit.Green, false)
    level -= w.life
    // Конец месяца делится на «можно тратить» и «резерв»: человек не должен решить, что весь
    // столбик это свободные деньги (решение владельца 02.12, пункт 15). Резерв не больше остатка.
    out += WaterfallBar(w.endName, 0L, level, Kit.Violet, true, reserve = w.reserve.coerceIn(0L, maxOf(0L, level)))
    return out
}

/**
 * Состояние месяца словами (решение владельца 03.12, пункт 4А): «сверено», «оценка по движениям»
 * или «план». Одно место для правила, чтобы таблица, лист и озвучивание называли одно.
 */
enum class MonthState { RECONCILED, ESTIMATE, PLAN }

internal fun monthState(ym: YearMonth, asOf: YearMonth, observed: Set<YearMonth>): MonthState = when {
    ym in observed -> MonthState.RECONCILED
    ym <= asOf -> MonthState.ESTIMATE
    else -> MonthState.PLAN
}

internal fun monthStateWords(state: MonthState): String = when (state) {
    MonthState.RECONCILED -> "сверено"
    MonthState.ESTIMATE -> "оценка по движениям"
    MonthState.PLAN -> "план"
}

/** Шкала поля: низ, верх, шаг и подписи. Низ всегда нулевой или отрицательный. */
internal class PlotScale(val lo: Long, val hi: Long, val step: Long, val ticks: List<Long>)

/** Минимальный шаг шкалы это рубль: копейки человек читает в суммах, а не на сетке. */
private const val MinAxisStep = 100L

/**
 * Круглый шаг шкалы: 1, 2 или 5 на десятку. Шаг подбирается так, чтобы промежутков было не больше
 * [count] минус один: круглые отметки читаются, а лишних линий на поле нет.
 */
internal fun axisStep(span: Long, count: Int): Long {
    val slots = (count - 1).coerceAtLeast(1)
    val rough = (span + slots - 1) / slots
    var base = MinAxisStep
    while (base <= rough / 10) base *= 10
    // Два с половиной тоже круглый шаг: 250, 2 500, 25 000. Без него размах в 90 000 прыгает
    // через 20 000 сразу к 50 000 и теряет промежутки. Последний шаг заведомо не меньше размаха:
    // цикл выше остановился на base, для которого base × 10 больше rough.
    val steps = longArrayOf(base, base * 2, base * 5 / 2, base * 5, base * 10)
    return steps.first { it >= rough }
}

private fun floorTo(value: Long, step: Long): Long {
    val whole = value / step
    return if (value < 0L && value % step != 0L) (whole - 1) * step else whole * step
}

private fun ceilTo(value: Long, step: Long): Long {
    val whole = value / step
    return if (value > 0L && value % step != 0L) (whole + 1) * step else whole * step
}

/**
 * Шкала по крайним значениям. Ноль всегда внутри: при отрицательных значениях видна нулевая отметка,
 * а подписи ниже нуля получают минус. Верх и низ округляются до шага наружу, поэтому верхняя подпись
 * круглая, а самый высокий столбик не упирается в край поля.
 */
internal fun plotScale(minValue: Long, maxValue: Long, count: Int): PlotScale {
    val lo0 = minOf(0L, minValue)
    val hi0 = maxOf(0L, maxValue)
    val step = axisStep((hi0 - lo0).coerceAtLeast(1L), count)
    val lo = floorTo(lo0, step)
    val hi = maxOf(ceilTo(hi0, step), lo + step)
    val spans = ((hi - lo) / step).toInt()
    val ticks = (0..spans).map { lo + it * step }
    return PlotScale(lo, hi, step, ticks)
}

/**
 * Верх столбиков: ряды лежат друг на друге, поэтому берётся сумма месяца, а не самый большой ряд.
 * По этому числу выбирается и шкала поля, и единица подписей столбиков.
 */
internal fun barsPeak(series: List<Series>): Long {
    val points = series.maxOfOrNull { it.values.size } ?: 0
    var peak = 0L
    for (i in 0 until points) {
        var stack = 0L
        series.forEach { row -> row.values.getOrNull(i)?.let { if (it > 0L) stack += it } }
        if (stack > peak) peak = stack
    }
    return peak
}

/** Шкала рядов: столбики складываются, линия читается по крайним точкам. */
internal fun seriesScale(series: List<Series>, bars: Boolean, count: Int): PlotScale {
    if (series.isEmpty()) return plotScale(0L, 0L, count)
    var minValue = 0L
    var maxValue = 0L
    if (bars) {
        maxValue = barsPeak(series)
    } else {
        series.forEach { row ->
            row.values.forEach { v ->
                if (v != null) {
                    if (v < minValue) minValue = v
                    if (v > maxValue) maxValue = v
                }
            }
        }
    }
    return plotScale(minValue, maxValue, count)
}

/** Шкала водопада: по крайним уровням столбиков. */
internal fun waterfallScale(bars: List<WaterfallBar>, count: Int): PlotScale {
    var minValue = 0L
    var maxValue = 0L
    bars.forEach { bar ->
        minValue = minOf(minValue, bar.from, bar.to)
        maxValue = maxOf(maxValue, bar.from, bar.to)
    }
    return plotScale(minValue, maxValue, count)
}

/** Самое крупное значение водопада по модулю: по нему выбирается единица подписей. */
internal fun waterfallPeak(bars: List<WaterfallBar>): Long {
    var peak = 0L
    bars.forEach { bar -> peak = maxOf(peak, abs(bar.from), abs(bar.to)) }
    return peak
}

/**
 * Самое крупное число графика: по нему выбирается единица шкалы, одна на ось, подписи и заголовок.
 *
 * Водопад, столбики и линии считают пик по-разному, а единица должна быть одна: иначе ось была бы
 * в тысячах, а подписи столбиков в миллионах.
 */
internal fun chartPeak(content: ChartContent): Long =
    content.waterfall?.let { waterfallPeak(waterfallBars(it)) } ?: seriesPeak(content.series, content.bars)

/**
 * Самое крупное значение ряда: по нему выбирается единица шкалы.
 *
 * Столбики складываются, поэтому у них берётся сумма положительных частей месяца. Линии не
 * складываются: у капитала одна уходит в минус (−5 380 058,26), другая в плюс (долг 5 541 933,69).
 * Сумма положительных частей двух линий по 700 000 дала бы 1 400 000 и перевела бы поле в миллионы
 * там, где все подписи ещё в тысячах. Поэтому у линии пик это самое крупное значение по модулю:
 * тогда ряд только из минуса тоже получает тысячи и миллионы.
 */
internal fun seriesPeak(series: List<Series>, bars: Boolean): Long {
    if (bars) return barsPeak(series)
    var peak = 0L
    series.forEach { row ->
        row.values.forEach { v ->
            if (v != null && abs(v) > peak) peak = abs(v)
        }
    }
    return peak
}

/** Число с разрядами через узкий неразрывный пробел и типографским минусом. */
private fun grouped(value: Long): String {
    val digits = abs(value).toString().reversed().chunked(3).joinToString("\u202F").reversed()
    return if (value < 0L) "−$digits" else digits
}

/** Миллион рублей в копейках: с этой величины подписи столбиков идут миллионами. */
private const val MillionKop = 100_000_000L

/** Десять тысяч рублей в копейках: с этой величины подписи столбиков идут тысячами рублей. */
private const val ThousandKop = 1_000_000L

/**
 * Делитель подписи столбика: сколько копеек стоит единица подписи. Рубли у мелких полей, тысячи
 * рублей от десяти тысяч, миллионы от миллиона. Решает самое крупное значение данных, а не шаг
 * сетки: иначе 950 000 ₽ при верхе шкалы 1 000 000 подписались бы миллионом и стали бы «1».
 *
 * Слова владельца 12.12 (`B-513`): миллионы, когда самая мелкая подпись не меньше 100 тыс. ₽,
 * а самая крупная больше миллиона. При пяти отметках это одно и то же: шаг оси у миллиона
 * не меньше 250 тыс., а верх шкалы больше миллиона только у поля, у которого и данные больше.
 */
internal fun barDivisor(peak: Long): Long = when {
    abs(peak) >= MillionKop -> 100_000_000L
    abs(peak) >= ThousandKop -> 100_000L
    else -> 100L
}

/**
 * Единица подписей графика: словами, рядом с кнопкой сворачивания (решение владельца 12.12, `B-513`).
 * «₽» у мелкого поля, «тыс. руб.» от десяти тысяч, «млн руб.» от миллиона рублей.
 */
internal fun barUnit(peak: Long): String = when (barDivisor(peak)) {
    100_000_000L -> "млн\u00A0руб."
    100_000L -> "тыс.\u00A0руб."
    else -> "₽"
}

/**
 * Подписи денежной оси: числа в той же единице, что и подписи столбиков, без единицы.
 *
 * Единицу решает [barDivisor], а не шаг сетки: иначе столбик «440» стоял бы рядом с осью
 * «200 000», и человек читал бы две разные шкалы на одном рисунке. Сама единица вынесена
 * из оси к заголовку (решение владельца 03.12: «Вынеси подпись оси тыс. или млн., чтобы график
 * не сдвигался так сильно вправо»): колонка оси сузилась до ширины числа, поле стало шире.
 */
internal fun axisLabels(scale: PlotScale, peak: Long): List<String> {
    val divisor = barDivisor(peak)
    return scale.ticks.map { grouped(it / divisor) }
}

/** Единица подписей графика для кнопки сворачивания: «₽», «тыс. руб.» или «млн руб.». */
internal fun chartUnit(peak: Long): String = barUnit(peak)

/**
 * Подпись столбика без единицы: 4 411 444 копейки при тысячной единице это «44,1», 37 359 841
 * это «373». Десятая доля остаётся только у двузначных чисел: «44,1» в столбике читается,
 * а «373,6» уже нет. Округление до целого допустимо: подпись это ориентир, точная сумма
 * выбранного месяца стоит над полем.
 */
internal fun barValue(value: Long, divisor: Long): String {
    val d = divisor.coerceAtLeast(1L)
    val tenths = if (value >= 0L) (value * 10 + d / 2) / d else (value * 10 - d / 2) / d
    val whole = tenths / 10
    val part = abs(tenths % 10)
    return if (part == 0L || abs(whole) >= 100L) grouped(whole) else grouped(whole) + "," + part
}

/**
 * Подпись столбца водопада без единицы: у начала и конца стоит их уровень, у шага изменение
 * со знаком. Плюс это возврат перевода или поправка в сторону денег, минус это уход денег.
 */
internal fun waterfallBarValue(bar: WaterfallBar, divisor: Long): String =
    if (bar.total) barValue(bar.to, divisor)
    else if (bar.delta > 0L) "+" + barValue(bar.delta, divisor)
    else barValue(bar.delta, divisor)

/**
 * Сколько месяцев в окне. Три года, если кварталы под полем читаются; иначе окно сужается кратно
 * кварталу, но не меньше года: на узком экране число подписей уменьшается, а кегль остаётся.
 */
internal fun windowMonths(plotWidthDp: Float, labelWidthDp: Float): Int {
    val quarter = labelWidthDp * 1.35f
    if (quarter <= 0f) return MaxWindowMonths
    val fits = (plotWidthDp / quarter).toInt() * 3
    return fits.coerceIn(MinWindowMonths, MaxWindowMonths)
}

/**
 * Сколько месяцев в окне столбиков. Столбик шире линии: месяцу нужно место и под столбик, и под
 * подпись под ним, поэтому окно короче, чем у линий, и на узком экране доходит до шести месяцев.
 */
internal fun barWindowMonths(plotWidthDp: Float, labelWidthDp: Float): Int {
    val month = labelWidthDp * 1.35f
    if (month <= 0f) return MaxBarWindowMonths
    return (plotWidthDp / month).toInt().coerceIn(MinBarWindowMonths, MaxBarWindowMonths)
}

/** Что подписано под полем: месяцы, кварталы или годы. */
internal enum class DateGroup { MONTH, QUARTER, YEAR }

/** Группа дат по ширине месяца: подпись должна влезать в свою группу, а не обрезаться. */
internal fun dateGroupOf(monthWidthDp: Float, labelWidthDp: Float): DateGroup = when {
    monthWidthDp >= labelWidthDp * 1.35f -> DateGroup.MONTH
    monthWidthDp * 3f >= labelWidthDp * 1.35f -> DateGroup.QUARTER
    else -> DateGroup.YEAR
}

/**
 * Что стоит над полем: месяц с годом и точные суммы выбранного месяца. Один ряд называть не надо:
 * сумма и так одна, а имя ряда у набора одно. [total] заменяет ряды итогом: он нужен там, где
 * ряды лежат друг на друге в одном столбике и три числа подряд не читаются.
 */
internal fun chartReadout(series: List<Series>, selected: YearMonth, total: String? = null): String {
    val head = titleCase(monthTitle(selected.m)) + " " + selected.y
    if (total != null) return head + " · " + total
    val values = series.filter { it.value.isNotEmpty() }
    if (values.isEmpty()) return head
    val body = if (values.size == 1) {
        values[0].value
    } else {
        values.joinToString(" · ") { it.name + " " + it.value }
    }
    return head + " · " + body
}

/**
 * Диаграмма набора. Верхняя строка одна: название, единица шкалы и две команды.
 *
 * Раньше над полем шли три строки (название, состояние месяца, подпись величины). Решение
 * владельца 03.12: «В одно строку надо было свернуть верхнюю информацию в окне сверки»,
 * «Убери над всеми графиками эти идиотские подписи».
 */
@Composable
fun PlanChart(
    kind: PlanChartKind,
    plan: List<MonthBudget>,
    capital: Map<YearMonth, CapitalMonth>,
    selected: YearMonth,
    selectedPart: Int?,
    open: Boolean,
    onToggle: () -> Unit,
    onPickMonth: (YearMonth) -> Unit,
    modifier: Modifier = Modifier,
    /** Состояние выбранного месяца словами: «сверено», «оценка по движениям» или «план». */
    monthState: MonthState = MonthState.PLAN,
    /** Долг по месяцам без регулярной досрочки: пунктир сравнения на «Кредитах». */
    debtWithout: List<Kop> = emptyList(),
    /** Строка экономии под графиком: «экономия 578 003 ₽ · на 34 мес. раньше». */
    debtNote: String = "",
) {
    if (plan.isEmpty()) return
    // Период месяца "B-192": заголовок водопада называет день начала и конца, а не только месяц.
    val part = plan.firstOrNull { it.ym == selected }?.parts?.let { parts -> selectedPart?.let { parts.getOrNull(it) } }
    val content = remember(kind, plan, capital, selected, selectedPart, debtWithout) {
        chartContent(kind, plan, capital, selected, selectedPart, debtWithout)
    }
    if (!open) {
        Row(
            modifier
                .fillMaxWidth()
                .height(64.dp)
                .background(Kit.Surface, RoundedCornerShape(Kit.Radius))
                .padding(start = 16.dp, end = 8.dp)
                .accessibleClick(onClick = onToggle, description = "Диаграмма свёрнута. Развернуть"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(chartTitle(kind, selected, part), color = Kit.Text, fontSize = KitType.Body.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                Text(summaryOf(kind, plan, capital, selected), color = Kit.Muted, fontSize = KitType.Small.sp, maxLines = 1)
            }
            KitIconButton(KitIcon.DOWN, "Развернуть диаграмму", Modifier.testTag("plan-chart-toggle"), onClick = onToggle)
        }
        return
    }
    Column(
        modifier
            .fillMaxWidth()
            .background(Kit.Surface, RoundedCornerShape(Kit.Radius))
            .padding(16.dp)
            .testTag("plan-chart-" + kind.name.lowercase()),
    ) {
        // Заголовок и единица шкалы стоят одной строкой с командами. На крупном шрифте
        // заголовок не обрезается, а переносится: место строки задаёт высота подписи.
        Row(Modifier.fillMaxWidth().heightIn(min = 30.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                chartTitle(kind, selected, part),
                Modifier.weight(1f),
                color = Kit.Text,
                fontSize = cappedTextSp(KitType.Body, LocalDensity.current.fontScale, 12f).sp,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
            )
            Text(
                chartUnit(chartPeak(content)),
                Modifier.padding(start = 6.dp, end = 6.dp).testTag("plan-chart-unit"),
                color = Kit.Muted,
                fontSize = cappedTextSp(KitType.Small, LocalDensity.current.fontScale, 10f).sp,
                maxLines = 1,
            )
            ChartActions(onToggle = onToggle)
        }
        Spacer(Modifier.height(6.dp))
        val words = content.emptyWords(kind, selected)
        val waterfall = content.waterfall
        when {
            // Пустое поле объясняется словами: подписи «Начало · Жизнь · Конец» без рисунка
            // человек читает как поломку (B-71).
            words != null -> Box(Modifier.fillMaxWidth().height(EmptyHeight)) {
                KitEmpty(words, Modifier.align(Alignment.Center))
            }
            waterfall != null -> WaterfallView(waterfall, monthStateWords(monthState))
            else -> TimeView(plan, content, selected, onPickMonth, monthStateWords(monthState))
        }
        // Экономия досрочки словами: на «Долгах» в «Деньгах» она стоит строкой под графиком.
        if (debtNote.isNotEmpty() && kind == PlanChartKind.DEBT) {
            Spacer(Modifier.height(6.dp))
            Text(
                debtNote,
                Modifier.fillMaxWidth().testTag("plan-debt-saving"),
                color = Kit.Green,
                fontSize = KitType.Small.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

/**
 * Одна команда диаграммы: свернуть. Кнопки легенды больше нет (решение владельца 03.12, `B-285`):
 * имена и суммы на столбиках и строка конца месяца объясняют рисунок без второго списка.
 */
@Composable
private fun ChartActions(onToggle: () -> Unit) {
    // В развёрнутом виде та же круглая кнопка, что и в свёрнутом: раньше здесь стоял
    // квадрат 48 dp и он спорил с круглой кнопкой соседнего состояния.
    KitIconButton(
        KitIcon.UP,
        "Свернуть диаграмму",
        Modifier.testTag("plan-chart-toggle"),
        onClick = onToggle,
    )
}

internal fun chartTitle(kind: PlanChartKind, selected: YearMonth, part: MonthPart? = null): String = when (kind) {
    PlanChartKind.LIFE -> "На жизнь в месяц"
    // Период месяца называется словами (B-192): раньше заголовок говорил «Деньги декабря 2026»,
    // и человек не видел, что поле, столбики и конец относятся к 10 - 24 декабря, а не к целому месяцу.
    PlanChartKind.WATERFALL -> if (part == null) {
        "Деньги " + monthGenitive(selected.m) + " " + selected.y
    } else {
        "Деньги " + periodWords(part.start, part.end)
    }
    PlanChartKind.DEBT -> "Долг"
    PlanChartKind.CAPITAL -> "Накопления, долги и капитал"
    PlanChartKind.INCOME -> "Доходы на руки"
}

/** Период месяца словами: «с 10 по 24 декабря», а через границу месяца «с 28 февраля по 3 марта». */
internal fun periodWords(start: Date, end: Date): String = if (start.m == end.m) {
    "с " + start.d + " по " + end.d + " " + monthGenitive(start.m)
} else {
    "с " + start.d + " " + monthGenitive(start.m) + " по " + end.d + " " + monthGenitive(end.m)
}

/** Короткая строка свёрнутой карточки: что видно, если развернуть. */
private fun summaryOf(
    kind: PlanChartKind,
    plan: List<MonthBudget>,
    capital: Map<YearMonth, CapitalMonth>,
    selected: YearMonth,
): String {
    val m = plan.firstOrNull { it.ym == selected } ?: plan.first()
    val row = capital[m.ym]
    return when (kind) {
        PlanChartKind.LIFE -> "сейчас " + rub(m.level.v) + " по месяцам"
        PlanChartKind.WATERFALL -> "доход " + rub(m.incomeSum.v) + " · жизнь " + rub(m.lifeLimit.v)
        PlanChartKind.DEBT -> row?.let { "долг " + rub(it.debt.v) } ?: "нет данных о долге"
        PlanChartKind.CAPITAL -> row?.let { "капитал " + rub(it.capital.v) } ?: "нет данных о капитале"
        PlanChartKind.INCOME -> "за месяц " + rub(m.incomeSum.v)
    }
}

private fun monthGenitive(m: Int): String = Months.genitive(m)

/** Целые рубли для короткой строки свёрнутой карточки: там место дороже копеек. */
private fun rub(v: Long): String = fmtRub(Kop(v)) + "\u00A0₽"

/** Сумма до копейки: график показывает точные числа, копейка в нём не срезается. */
private fun money(v: Long): String = rubAmount(Kop(v))

/** Сумма со знаком: у платежа минус, у возврата перевода и поправки плюс. */
private fun signedMoney(v: Long): String = when {
    v > 0L -> "+" + money(v)
    v < 0L -> "−" + money(-v)
    else -> money(0L)
}

/** Слово вместо числа, когда строки капитала за месяц нет: пустота это не ноль. */
private const val NO_DATA = "нет данных"

/** Значение долга выбранного месяца: ноль это «закрыт», отсутствие строки это «нет данных». */
private fun debtValue(v: Long?): String = when {
    v == null -> NO_DATA
    v == 0L -> "закрыт"
    else -> money(v)
}

/** Значение ряда выбранного месяца: отсутствие строки названо словами, а не нулём. */
private fun monthValue(v: Long?): String = if (v == null) NO_DATA else money(v)

/** Данные набора за выбранный месяц или период. */
internal fun chartContent(
    kind: PlanChartKind,
    plan: List<MonthBudget>,
    capital: Map<YearMonth, CapitalMonth>,
    selected: YearMonth,
    selectedPart: Int?,
    debtWithout: List<Kop> = emptyList(),
): ChartContent {
    val at = plan.indexOfFirst { it.ym == selected }.coerceAtLeast(0)
    return when (kind) {
        // Столбик это уровень своего месяца: между датами значение не тянется линией и не сглаживается.
        PlanChartKind.LIFE -> ChartContent(
            series = listOf(Series(plan.map { it.lifeLimit.v }, Kit.Green, "Жизнь", money(plan[at].lifeLimit.v))),
            bars = true,
        )
        PlanChartKind.WATERFALL -> {
            val w = waterfallOf(plan, selected, selectedPart)
            ChartContent(
                waterfall = w,
                series = if (w == null) emptyList() else listOf(
                    Series(emptyList(), Kit.Violet, "Начало с доходами", money(w.start)),
                    Series(emptyList(), Kit.Green, "Жизнь", signedMoney(-w.life)),
                    Series(emptyList(), Kit.Violet, w.endName, money(w.end)),
                ),
            )
        }
        // Ноль значит «долг закрыт», отсутствие строки значит «нет данных»: это разные вещи
        // и подписаны они тоже по-разному.
        PlanChartKind.DEBT -> {
            val values = plan.map { capital[it.ym]?.debt?.v }
            // Вторая линия пунктиром: долг без регулярной досрочки, как на вкладке «Долги»
            // в приложении «Деньги» (решение владельца 02.12, пункт 12).
            val without = debtWithout.take(plan.size).map { it.v }
            ChartContent(
                series = buildList {
                    add(Series(values, Kit.Danger, "Сумма долга", debtValue(values[at]), fill = true))
                    if (without.any { it > 0L }) {
                        add(
                            Series(
                                without,
                                Kit.Muted,
                                "Без досрочки",
                                debtValue(without.getOrNull(at) ?: 0L),
                                dashed = true,
                            ),
                        )
                    }
                },
            )
        }
        PlanChartKind.CAPITAL -> {
            // Накопления это деньги на счетах с галочкой, а не накопленный итог взносов в цели.
            // Своей второй формулы капитала здесь нет: значения берутся из расчёта движка.
            val savings = plan.map { capital[it.ym]?.savings?.v }
            val debtValues = plan.map { capital[it.ym]?.debt?.v }
            val capitalValues = plan.map { capital[it.ym]?.capital?.v }
            ChartContent(
                // Капитал идёт пунктиром поверх заливок, как в приложении «Деньги»: он складывается
                // из накоплений и денег на счетах минус долги. Долг залит вниз, накопления вверх.
                series = listOf(
                    Series(capitalValues, Kit.Green, "Капитал", monthValue(capitalValues[at]), dashed = true),
                    Series(debtValues, Kit.Danger, "Долг", monthValue(debtValues[at]), fill = true),
                    Series(savings, Kit.Accent, "Накопления", monthValue(savings[at]), fill = true),
                ),
            )
        }
        PlanChartKind.INCOME -> {
            fun salary(m: MonthBudget) =
                m.income.filter { it.ref.startsWith("salary:") || it.ref.startsWith("vacation:") }.sumOf { it.amount.v }
            fun advance(m: MonthBudget) = m.income.filter { it.ref.startsWith("advance:") }.sumOf { it.amount.v }
            fun other(m: MonthBudget) = m.incomeSum.v - salary(m) - advance(m)
            ChartContent(
                series = listOf(
                    Series(plan.map { salary(it) }, Kit.Green, "Зарплата", money(salary(plan[at]))),
                    Series(plan.map { advance(it) }, Kit.Accent, "Аванс", money(advance(plan[at]))),
                    Series(plan.map { other(it) }, Kit.Green.copy(alpha = 0.5f), "Прочее", money(other(plan[at]))),
                ),
                bars = true,
                // Верх столбика это доход месяца, он и стоит над полем: три числа подряд там не читаются.
                total = "доход " + money(plan[at].incomeSum.v),
            )
        }
    }
}

/**
 * Водопад выбранного месяца или периода: начало, доходы, обязательства по статьям, жизнь, переводы,
 * поправки сверки и конец.
 *
 * Конец всегда совпадает с деньгами плана: разница между планом и суммой статей это переводы между
 * своими счетами и поправки сверки, и в водопаде у них свои столбики. Поправка берётся из самого
 * месяца ([MonthBudget.remainder] минус доходы плюс обязательства), а не из текста.
 */
internal fun waterfallOf(plan: List<MonthBudget>, selected: YearMonth, partIndex: Int?): Waterfall? {
    val month = plan.firstOrNull { it.ym == selected } ?: return null
    val part = partIndex?.let { month.parts.getOrNull(it) }
    val before = if (part == null) emptyList() else month.parts.takeWhile { it.start < part.start }
    // Свои деньги карты (`B-01`) имеют свою дату: до погашения их нет, после есть. Поправка месяца
    // без даты раньше прибавлялась к каждой части, и в четырёх частях декабря появлялись
    // одни и те же 5 471 ₽, а сумма частей не сходилась с месяцем.
    val gainsBefore = month.ownGains.filter { part != null && it.date < part.start }.sumOf { it.amount.v }
    val gainsIn = if (part == null) {
        month.ownGains.sumOf { it.amount.v }
    } else {
        month.ownGains.filter { part.contains(it.date) }.sumOf { it.amount.v }
    }
    // Деньги к началу периода: всё, что было в месяце до него.
    val moneyBefore = month.moneyStart.v +
        month.income.filter { i -> before.any { it.contains(i.date) } }.sumOf { it.amount.v } -
        month.obligations.filter { o -> before.any { it.contains(o.date) } }.sumOf { it.amount.v } +
        month.transfers.filter { t -> before.any { it.contains(t.date) } }.sumOf { it.free.v } -
        before.sumOf { it.allotted.v } +
        gainsBefore +
        // Поправка сверки прошлой части уже изменила деньги: без неё вторая часть начиналась бы
        // с прогноза, а не с того, что человек сверил (`B-274`).
        month.correctionByPart.filterKeys { d -> before.any { it.contains(d) } }.values.sumOf { it.v }
    val incomes = if (part == null) month.income else month.income.filter { part.contains(it.date) }
    val obligations = if (part == null) month.obligations else month.obligations.filter { part.contains(it.date) }
    val life = if (part == null) month.lifeLimit.v else part.allotted.v
    val transferMove = if (part == null) {
        month.transferDelta.v
    } else {
        month.transfers.filter { part.contains(it.date) }.sumOf { it.free.v }
    }
    // Поправки сверки: месяц меняет деньги на эту величину сверх доходов, обязательств и переводов.
    // Свои деньги карты уже входят в неё, но у них есть своя дата, поэтому в части месяца идёт
    // только то, что случилось в этой части, а остаток поправки сверки стоит один раз в конце месяца.
    val adjustments = month.remainder.v - month.incomeSum.v + month.obligationSum.v - month.transferDelta.v
    val monthCorrection = adjustments - month.ownGains.sumOf { it.amount.v }
    // Поправки сверки стоят в тех частях, где случились (`B-274`). Раньше остаток месяца
    // прибавлялся целиком к последней части, и две сверки в разных частях давали одну кучу.
    val explained = if (part == null) 0L else month.correctionByPart
        .filterKeys { part.contains(it) }
        .values.sumOf { it.v }
    val unexplained = monthCorrection - month.correctionByPart.values.sumOf { it.v }
    val corrections = if (part == null) {
        adjustments
    } else {
        // В последней части остаётся только то, что план не разложил по частям: доход сверки.
        gainsIn + explained + if (part === month.parts.last()) unexplained else 0L
    }
    fun sum(prefix: String) = obligations.filter { it.ref.startsWith(prefix) }.sumOf { it.amount.v }
    // Платежи это счёт и повторяющаяся трата: коммуналка серией не прячется в «Прочее».
    val bills = obligations.filter { it.isBillLike() }.sumOf { it.amount.v }
    val named = sum("loan:") + bills + sum("prepay:") + sum("goal:")
    // Покупка внутри свободного лимита месяца (B-613): в обязательствах она есть, но лимит
    // тратит, а не вычитается сверх него. Из «Прочего» её покрытая лимитом часть убирается.
    val plannedCovered = if (part == null) {
        if (month.plannedSpendSum.v <= month.lifeLimit.v) month.plannedSpendSum.v else month.lifeLimit.v
    } else if (month.plannedSpendSum.v <= month.lifeLimit.v) {
        month.plannedSpendIn(part).v
    } else if (month.plannedSpends.firstOrNull()?.let { part.contains(it.date) } == true) {
        month.lifeLimit.v
    } else {
        0L
    }
    val steps = listOfNotNull(
        step("Кредиты", -sum("loan:"), Kit.Danger),
        step("Платежи", -bills, Kit.Muted),
        step("Досроч.", -sum("prepay:"), Kit.Accent),
        step("Цели", -sum("goal:"), Kit.Violet),
        step("Прочее", -(obligations.sumOf { it.amount.v } - named - plannedCovered), Kit.Warn),
        // Перевод между своими счетами и поправка сверки идут со своим знаком: минус у ухода
        // в накопления и у списания, плюс у возврата и у поправки в сторону денег.
        step("Переводы", transferMove, Kit.Muted),
        step("Сверка", corrections, Kit.Accent),
    )
    val start = moneyBefore + incomes.sumOf { it.amount.v }
    // Резерв это отложенное месяца: остаток минус ровная жизнь, то есть деньги, которые сглаживание
    // переносит с жирного месяца на тонкий (та же величина, что в колонке «Отложено ±» таблицы).
    // Раньше сюда шли обязательные платежи следующего месяца, и с таблицей это расходилось.
    // Отрицательное отложенное не рисуется: это не резерв, а заём из будущих месяцев.
    val monthPlannedCovered = if (month.plannedSpendSum.v <= month.lifeLimit.v) month.plannedSpendSum.v else month.lifeLimit.v
    val reserve = if (part == null) (month.remainder.v + monthPlannedCovered - month.level.v).coerceAtLeast(0L) else 0L
    return Waterfall(
        start, steps, life, reserve,
        endName = if (part == null) WATERFALL_END else WATERFALL_PERIOD_END,
    )
}

private fun step(name: String, delta: Long, color: Color): WaterfallStep? =
    if (delta == 0L) null else WaterfallStep(name, delta, color)

/** Чтение выбранного месяца над полем: период и точные суммы. */
@Composable
private fun TimeView(
    plan: List<MonthBudget>,
    content: ChartContent,
    selected: YearMonth,
    onPickMonth: (YearMonth) -> Unit,
    stateWords: String,
) {
    val small = cappedTextSp(12f, LocalDensity.current.fontScale, 10f).sp
    Column(Modifier.fillMaxWidth()) {
        // Числа выбранного месяца видны всегда: легенды по кнопке больше нет (решение 03.12),
        // а точные суммы выбранного месяца это не легенда, а чтение рисунка.
        Text(
            chartReadout(content.series, selected, content.total),
            Modifier.fillMaxWidth().testTag("plan-chart-readout"),
            color = Kit.Text,
            fontSize = small,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(4.dp))
        TimePlot(plan, content.series, content.bars, selected, onPickMonth, stateWords)
    }
}

/**
 * Сколько подписей шкалы влезает по высоте поля. На крупном системном шрифте подпись выше,
 * поэтому подписей меньше, а кегль остаётся 11 sp.
 */
internal fun axisTicksCount(fieldDp: Dp, fontScale: Float): Int {
    val line = AxisSp * fontScale * 1.3f
    return (fieldDp.value / (line * 1.2f)).toInt().coerceIn(2, 5)
}

/** Низ шкалы: если минуса нет, ноль стоит на нижнем краю, а не над пустой полосой. */
private fun bottomPad(scale: PlotScale, fieldH: Float): Float =
    if (scale.lo < 0L) fieldH * FieldPad else 0f

/** Одна формула Y для шкалы, сетки и рядов: иначе ноль сетки и ноль столбика расходятся. */
private fun moneyY(value: Long, scale: PlotScale, fieldH: Float): Float {
    val top = fieldH * FieldPad
    val bottom = bottomPad(scale, fieldH)
    val span = (scale.hi - scale.lo).coerceAtLeast(1L).toFloat()
    return fieldH - bottom - (value - scale.lo).toFloat() / span * (fieldH - top - bottom)
}

/** Подписи денежной оси слева от поля: по одной на каждую отметку сетки. */
private fun DrawScope.drawMoneyScale(
    measurer: TextMeasurer,
    style: TextStyle,
    scale: PlotScale,
    labels: List<String>,
) {
    val fieldH = size.height
    // Подпись прижата к правому краю своей колонки, поэтому низ и верх не вылезают за поле.
    scale.ticks.forEachIndexed { i, value ->
        val text = measurer.measure(AnnotatedString(labels[i]), style = style, maxLines = 1, softWrap = false)
        val y = moneyY(value, scale, fieldH)
        val top = (y - text.size.height / 2f).coerceIn(0f, (fieldH - text.size.height).coerceAtLeast(0f))
        drawText(text, topLeft = Offset(size.width - text.size.width, top))
    }
}

/** Сетка поля: ноль сплошной, остальные пунктиром. Отметок на ней больше нет, она только помогает
 * глазу держать уровень, а числа стоят на столбиках. */
private fun DrawScope.drawGrid(scale: PlotScale, fieldH: Float) {
    val dash = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 4.dp.toPx()))
    scale.ticks.forEach { value ->
        val y = moneyY(value, scale, fieldH)
        drawLine(
            Kit.Line,
            Offset(0f, y),
            Offset(size.width, y),
            strokeWidth = 1.dp.toPx(),
            pathEffect = if (value == 0L) null else dash,
        )
    }
}

/**
 * Диаграмма по времени: поле прокручивается вбок, даты под полем. Денежная ось слева подписана
 * сокращённо, а единица названа один раз рядом с кнопкой сворачивания: каждая часть столбика тоже
 * подписана своим числом. Окно три года, на узком экране меньше: тогда подписи дат читаются,
 * а кегль не мельчает.
 */
@Composable
private fun TimePlot(
    plan: List<MonthBudget>,
    series: List<Series>,
    bars: Boolean,
    selected: YearMonth,
    onPickMonth: (YearMonth) -> Unit,
    stateWords: String,
) {
    val labels = plan.map { it.ym }
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val axisStyle = TextStyle(color = Kit.Muted, fontSize = AxisSp.sp)
    val yearStyle = TextStyle(color = Kit.Faint, fontSize = AxisSp.sp)
    val scale = remember(series, bars, density.fontScale) {
        seriesScale(series, bars, axisTicksCount(PlotField, density.fontScale))
    }
    val peak = seriesPeak(series, bars)
    val divisor = barDivisor(peak)
    val labelStyle = TextStyle(fontSize = barLabelSp(density.fontScale).sp)
    val tickTexts = remember(scale, peak) { axisLabels(scale, peak) }
    Column(Modifier.fillMaxWidth()) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val labelW = with(density) { measurer.measure(AnnotatedString("янв"), style = axisStyle).size.width.toDp().value }
            // Ширина колонки оси по самой длинной подписи: числа не обрезаются и не наезжают на поле.
            val scaleW = with(density) {
                val widest = tickTexts.maxOf {
                    measurer.measure(AnnotatedString(it), style = axisStyle, maxLines = 1, softWrap = false).size.width
                }
                (widest + ScaleGap.toPx()).toDp()
            }
            val plotW = (maxWidth - scaleW).coerceAtLeast(1.dp)
            val window = if (bars) barWindowMonths(plotW.value, labelW) else windowMonths(plotW.value, labelW)
            val monthW = plotW / window
            val group = dateGroupOf(monthW.value, labelW)
            val lineH = AxisSp * density.fontScale * 1.3f
            val bandH = (lineH * 2f + 2f).dp
            val scroll = rememberScrollState()
            val monthPx = with(density) { monthW.toPx() }
            val viewportPx = with(density) { plotW.toPx() }
            // Поле показывает выбранный месяц: касание по графику и выбор в таблице ведут к одному
            // состоянию, и точка не остаётся за краем окна. Видимый месяц поле не двигает.
            LaunchedEffect(selected, monthW, window, labels.size) {
                val index = labels.indexOf(selected).coerceAtLeast(0)
                val x = index * monthPx
                if (x < scroll.value || x + monthPx > scroll.value + viewportPx) {
                    scroll.scrollTo((x - monthPx).coerceAtLeast(0f).toInt())
                }
            }
            Row(Modifier.fillMaxWidth()) {
                // Подписи оси стоят вне прокрутки: они общие для всего поля, а не для окна.
                Canvas(Modifier.width(scaleW).height(PlotField)) {
                    drawMoneyScale(measurer, axisStyle, scale, tickTexts)
                }
                Spacer(Modifier.width(ScaleGap))
                Box(Modifier.weight(1f).horizontalScroll(scroll)) {
                Canvas(
                    Modifier
                        .width(monthW * labels.size)
                        .height(PlotField + bandH)
                        .pointerInput(labels, monthW) {
                            detectTapGestures { offset ->
                                val index = (offset.x / monthPx).toInt().coerceIn(0, labels.lastIndex)
                                onPickMonth(labels[index])
                            }
                        }
                        .semantics {
                            contentDescription = "График по месяцам, выбран " +
                                titleCase(monthTitle(selected.m)) + " " + selected.y + ", " + stateWords
                        }
                        .testTag("plan-plot"),
                ) {
                    val fieldPx = PlotField.toPx()
                    val bandPx = bandH.toPx()
                    drawGrid(scale, fieldPx)
                    clipRect(bottom = fieldPx) {
                        drawSeries(series, bars, scale, fieldPx, selected, labels, measurer, labelStyle, divisor)
                    }
                    drawDates(
                        measurer = measurer,
                        style = axisStyle,
                        yearStyle = yearStyle,
                        labels = labels,
                        group = group,
                        monthW = size.width / labels.size,
                        top = fieldPx,
                        lineH = lineH * density.density,
                        viewLeft = scroll.value.toFloat(),
                        viewRight = scroll.value + viewportPx,
                        fieldH = fieldPx,
                        bandH = bandPx,
                    )
                }
                }
            }
        }
    }
}

/** Поле времени: начала годов, ряды, выбранный месяц и подписи частей столбиков. */
private fun DrawScope.drawSeries(
    series: List<Series>,
    bars: Boolean,
    scale: PlotScale,
    fieldH: Float,
    selected: YearMonth,
    labels: List<YearMonth>,
    measurer: TextMeasurer,
    labelStyle: TextStyle,
    divisor: Long,
) {
    if (labels.isEmpty()) return
    val monthW = size.width / labels.size
    fun fx(i: Int) = i * monthW + monthW / 2f
    fun fy(v: Long) = moneyY(v, scale, fieldH)
    if (bars) {
        val bw = (monthW * 0.66f).coerceAtLeast(1.5.dp.toPx())
        labels.forEachIndexed { i, _ ->
            stackParts(series, i).forEach { part ->
                drawRect(
                    part.color,
                    Offset(fx(i) - bw / 2f, fy(part.to)),
                    Size(bw, (fy(part.from) - fy(part.to)).coerceAtLeast(1f)),
                )
            }
        }
        drawBarLabels(series, labels, selected, scale, fieldH, monthW, bw, measurer, labelStyle, divisor)
    } else {
        // Ноль: граница между «в плюсе» и «в минусе», без неё заливки читаются как одно пятно.
        val zeroY = fy(0L)
        drawLine(Kit.Line, Offset(0f, zeroY), Offset(size.width, zeroY), strokeWidth = 1.dp.toPx())
        // Сначала заливки, потом линии: линия должна лежать поверх своей области.
        series.filter { it.fill }.forEach { s ->
            val area = Path()
            var started = false
            s.values.forEachIndexed { i, v ->
                if (v == null) {
                    started = false
                    return@forEachIndexed
                }
                if (started) area.lineTo(fx(i), fy(v)) else area.moveTo(fx(i), fy(v))
                started = true
            }
            val last = s.values.indexOfLast { it != null }
            val first = s.values.indexOfFirst { it != null }
            if (first >= 0 && last > first) {
                area.lineTo(fx(last), zeroY)
                area.lineTo(fx(first), zeroY)
                area.close()
                drawPath(area, s.color.copy(alpha = 0.16f))
            }
        }
        series.forEach { s ->
            val path = Path()
            var started = false
            s.values.forEachIndexed { i, v ->
                if (v == null) {
                    started = false
                    return@forEachIndexed
                }
                if (started) path.lineTo(fx(i), fy(v)) else path.moveTo(fx(i), fy(v))
                started = true
            }
            if (s.dashed) {
                // Пунктир капитала: шаг 4 dp и просвет 3 dp, толщина та же, что у остальных линий.
                val stroke = 2.2.dp.toPx()
                drawPath(
                    path,
                    s.color,
                    style = Stroke(
                        width = stroke,
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                        pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(
                            floatArrayOf(4.dp.toPx(), 3.dp.toPx()),
                        ),
                    ),
                )
            } else {
                drawPath(path, s.color, style = Stroke(2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
    }
    val selIndex = labels.indexOf(selected)
    if (selIndex >= 0 && !bars) {
        // Точка выбранного месяца: выбор в таблице виден на линии. Полосу на весь месяц
        // владелец убрал 30.11: она закрывала столбики и читалась как чужой элемент.
        series.forEach { s ->
            s.values.getOrNull(selIndex)?.let { v ->
                drawCircle(s.color, 3.dp.toPx(), Offset(fx(selIndex), fy(v)))
                drawCircle(Kit.Surface, 1.2.dp.toPx(), Offset(fx(selIndex), fy(v)))
            }
        }
    }
}

/** Часть составного столбика: от уровня [from] до уровня [to] цветом своего ряда. */
private class StackPart(val from: Long, val to: Long, val color: Color)

/** Части столбика месяца снизу вверх: только положительные ряды, как они и рисуются. */
private fun stackParts(series: List<Series>, index: Int): List<StackPart> {
    var level = 0L
    val out = ArrayList<StackPart>(series.size)
    series.forEach { row ->
        val v = row.values.getOrNull(index) ?: 0L
        if (v > 0L) {
            out += StackPart(level, level + v, row.color)
            level += v
        }
    }
    return out
}

/**
 * Цвет подписи внутри части. Столбики тёмной темы светлые, а светлой тёмные, поэтому цвет берётся
 * по теме, а не по цвету части: белое на зелёном столбике тёмной темы даёт 2,2 к одному и не читается.
 */
private fun barLabelOnFill(): Color = if (Kit.dark) Kit.Bg else Kit.OnCobalt

/**
 * Подписи частей столбиков: у одного ряда это подпись всего столбика, у составного каждая часть.
 *
 * Подпись стоит внутри части, если часть выше строки, иначе над её верхом: в тонкой части текст
 * не читается. Если подпись шире столбика, подписан только выбранный месяц, иначе цифры соседних
 * месяцев налезают друг на друга. Подпись, которая не влезает в поле или налезает на уже
 * нарисованную, не рисуется: числа без наложений важнее числа всех подписей.
 */
private fun DrawScope.drawBarLabels(
    series: List<Series>,
    labels: List<YearMonth>,
    selected: YearMonth,
    scale: PlotScale,
    fieldH: Float,
    monthW: Float,
    barW: Float,
    measurer: TextMeasurer,
    style: TextStyle,
    divisor: Long,
) {
    val gap = 1.dp.toPx()
    val parts0 = labels.indices.map { stackParts(series, it) }
    val widest = parts0.flatten().maxOfOrNull { part ->
        measurer.measure(
            AnnotatedString(barValue(part.to - part.from, divisor)),
            style = style,
            maxLines = 1,
            softWrap = false,
        ).size.width
    } ?: return
    val onlySelected = widest > barW - gap * 2f
    val selIndex = labels.indexOf(selected)
    val taken = ArrayList<Rect>(labels.size)
    labels.forEachIndexed { i, _ ->
        if (onlySelected && i != selIndex) return@forEachIndexed
        // Сверху вниз: подпись верхней части не отодвигается подписью нижней.
        for (part in parts0[i].asReversed()) {
            val m = measurer.measure(
                AnnotatedString(barValue(part.to - part.from, divisor)),
                style = style,
                maxLines = 1,
                softWrap = false,
            )
            val w = m.size.width.toFloat()
            val h = m.size.height.toFloat()
            val top = moneyY(part.to, scale, fieldH)
            val bottom = moneyY(part.from, scale, fieldH)
            val inside = bottom - top >= h + gap
            val left = (i * monthW + monthW / 2f - w / 2f).coerceIn(0f, (size.width - w).coerceAtLeast(0f))
            val y = if (inside) top + (bottom - top - h) / 2f else top - h - gap
            if (y < 0f) continue
            val rect = Rect(left - gap, y - gap / 2f, left + w + gap, y + h + gap / 2f)
            if (taken.any { it.overlaps(rect) }) continue
            taken += rect
            drawText(m, topLeft = Offset(left, y), color = if (inside) barLabelOnFill() else Kit.Muted)
        }
    }
}

/**
 * Даты под полем: месяцы или кварталы, граница года линией и год первой видимой группы.
 * Подпись, которая не влезает в видимую часть, не рисуется; год рисуется по видимой части года,
 * поэтому он не уезжает за край вместе с прокруткой.
 */
private fun DrawScope.drawDates(
    measurer: TextMeasurer,
    style: TextStyle,
    yearStyle: TextStyle,
    labels: List<YearMonth>,
    group: DateGroup,
    monthW: Float,
    top: Float,
    lineH: Float,
    viewLeft: Float,
    viewRight: Float,
    fieldH: Float,
    bandH: Float,
) {
    if (labels.isEmpty()) return
    // Граница года идёт через всё поле и полосу дат: по ней видно, где кончается год.
    labels.forEachIndexed { i, ym ->
        if (ym.m == 1) {
            val x = i * monthW
            drawLine(Kit.Line, Offset(x, 0f), Offset(x, fieldH + bandH), strokeWidth = 1.5.dp.toPx())
        }
    }
    val step = when (group) {
        DateGroup.MONTH -> 1
        DateGroup.QUARTER -> 3
        DateGroup.YEAR -> 12
    }
    val pad = 2.dp.toPx()
    var i = ((viewLeft / monthW).toInt() / step) * step
    while (i < labels.size) {
        val ym = labels[i]
        if (i * monthW > viewRight) break
        val text = if (group == DateGroup.YEAR) ym.y.toString() else Months.short(ym.m)
        val m = measurer.measure(AnnotatedString(text), style = style, maxLines = 1, softWrap = false)
        val center = i * monthW + monthW * step / 2f
        val x = center - m.size.width / 2f
        if (x >= viewLeft - pad && x + m.size.width <= viewRight + pad) {
            drawText(m, topLeft = Offset(x, top + pad))
        }
        i += step
    }
    if (group == DateGroup.YEAR) return
    // Год первой видимой группы: подпись стоит по видимой части года, а не по его началу.
    // Узкий край года (план начинается в ноябре, до января два месяца) подписан у своего начала:
    // иначе год первой видимой группы не прочитать, и «ноя» висит без года.
    var start = 0
    var lastRight = -1f
    while (start < labels.size) {
        val year = labels[start].y
        var end = start
        while (end < labels.size && labels[end].y == year) end++
        val left = maxOf(start * monthW, viewLeft)
        val right = minOf(end * monthW, viewRight)
        if (right > left) {
            val m = measurer.measure(AnnotatedString(year.toString()), style = yearStyle, maxLines = 1, softWrap = false)
            val x = if (right - left >= m.size.width + pad * 2) {
                (left + right) / 2f - m.size.width / 2f
            } else {
                left + pad
            }
            if (x > lastRight + pad && x + m.size.width <= viewRight + pad) {
                drawText(m, topLeft = Offset(x, top + lineH + pad))
                lastRight = x + m.size.width
            }
        }
        start = end
    }
}

/** Водопад: столбики начала, шагов и конца, под ними шаги с подписанными суммами. */
@Composable
private fun WaterfallView(data: Waterfall, stateWords: String) {
    val bars = remember(data) { waterfallBars(data) }
    var picked by remember(data) { mutableIntStateOf(-1) }
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    // Подпись под столбиком 10 sp: «Поправки» и «Платежи» влезают в свою долю ширины целым словом.
    val nameSp = cappedTextSp(10f, LocalDensity.current.fontScale, 9f)
    val nameStyle = TextStyle(color = Kit.Muted, fontSize = nameSp.sp)
    val rowSize = cappedTextSp(12f, density.fontScale, 10f).sp
    val scale = remember(bars, density.fontScale) {
        waterfallScale(bars, axisTicksCount(PlotField, density.fontScale))
    }
    val peak = waterfallPeak(bars)
    val divisor = barDivisor(peak)
    val labelStyle = TextStyle(fontSize = barLabelSp(density.fontScale).sp)
    val axisStyle = TextStyle(color = Kit.Muted, fontSize = AxisSp.sp)
    val tickTexts = remember(scale, peak) { axisLabels(scale, peak) }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val lineH = AxisSp * density.fontScale * 1.3f
        // Колонка оси по самой длинной подписи: столбики получают остальную ширину.
        val scaleW = with(density) {
            val widest = tickTexts.maxOf {
                measurer.measure(AnnotatedString(it), style = axisStyle, maxLines = 1, softWrap = false).size.width
            }
            (widest + ScaleGap.toPx()).toDp()
        }
        val fieldW = (maxWidth - scaleW).coerceAtLeast(1.dp)
        val perBar = with(density) { fieldW.toPx() / bars.size }
        // Имя под столбиком есть всегда (решение владельца 03.12, `B-285`): две строки под полем,
        // длинное имя переносится по словам. Раньше при плотной ширине имена пропадали, и рисунок
        // читался только по легенде, которой больше нет.
        val namesH = (lineH * 2f + 2f).dp
        // Касание по всему полю, а не по столбику: доля ширины на узком экране меньше 48 dp,
        // а зона касания меньше не бывает. Номер столбика считается по доле ширины.
        Column(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().height(PlotField + namesH)) {
                Canvas(Modifier.width(scaleW).height(PlotField)) {
                    drawMoneyScale(measurer, axisStyle, scale, tickTexts)
                }
                Spacer(Modifier.width(ScaleGap))
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .pointerInput(bars) {
                            detectTapGestures { offset ->
                                val step = size.width.toFloat() / bars.size
                                val index = (offset.x / step).toInt().coerceIn(0, bars.lastIndex)
                                // Касание любого столбика (и итогового тоже) показывает полное имя
                                // и сумму строкой под диаграммой (ревью 20.12, B-696).
                                picked = if (picked == index) -1 else index
                            }
                        }
                        // Тот же выбор шага без сырого касания: диктор и клавиатура водят по шагам
                        // действием, фокусом и стрелками, а полные имена и суммы слышны из описания.
                        .focusable()
                        .onKeyEvent { event ->
                            if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                            when (event.key) {
                                Key.DirectionRight, Key.DirectionDown, Key.Enter, Key.Spacebar -> {
                                    picked = nextWaterfallStep(bars.size, picked)
                                    true
                                }
                                Key.DirectionLeft, Key.DirectionUp -> {
                                    picked = previousWaterfallStep(bars.size, picked)
                                    true
                                }
                                else -> false
                            }
                        }
                        .semantics {
                            contentDescription = waterfallTalk(bars, picked, stateWords)
                            role = Role.Button
                            semanticsOnClick(label = "Следующий шаг") {
                                picked = nextWaterfallStep(bars.size, picked)
                                true
                            }
                            customActions = listOf(
                                CustomAccessibilityAction("Следующий шаг") {
                                    picked = nextWaterfallStep(bars.size, picked)
                                    true
                                },
                                CustomAccessibilityAction("Предыдущий шаг") {
                                    picked = previousWaterfallStep(bars.size, picked)
                                    true
                                },
                            )
                        }
                        .testTag("plan-waterfall"),
                ) {
                    Canvas(Modifier.fillMaxWidth().height(PlotField)) {
                        drawGrid(scale, size.height)
                    }
                    Row(Modifier.fillMaxHeight()) {
                        bars.forEach { bar ->
                            Column(Modifier.weight(1f).fillMaxHeight()) {
                                // Высота поля одна и та же у сетки и у столбиков: иначе ноль сетки
                                // не совпадает с низом столбика.
                                Box(Modifier.fillMaxWidth().height(PlotField).padding(horizontal = 2.dp)) {
                                    Bar(bar, scale, measurer, labelStyle, divisor, Modifier.fillMaxWidth())
                                }
                                Text(
                                        shortBarName(bar),
                                        Modifier.fillMaxWidth().padding(top = 2.dp),
                                        color = if (bar.total) Kit.Text else Kit.Muted,
                                        fontSize = nameSp.sp,
                                        // Одна строка с многоточием: при семи столбцах «Кредиты» и
                                        // «Платежи» переносились на вторую строку и наезжали на соседей.
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.Center,
                                    )
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            // Выбранный шаг читается словом: касание по столбику подсвечивает его сумму.
            // Списка всех шагов больше нет: легенды в плане нет (решение 03.12, `B-285`).
            bars.getOrNull(picked)?.let { StepRow(it, rowSize, true) }
            // Конец месяца и резерв стоят всегда, как в макете: это итог водопада, а не легенда.
            Text(
                waterfallEndText(bars.last().to, bars.last().reserve, bars.last().name),
                Modifier.fillMaxWidth().padding(top = 4.dp).testTag("plan-waterfall-end"),
                color = Kit.Text,
                fontSize = rowSize,
                maxLines = 2,
            )
        }
    }
}

/** Строка шага: имя слева, подписанная сумма справа. */
@Composable
private fun StepRow(bar: WaterfallBar, size: TextUnit, picked: Boolean) {
    val tint = if (picked) Modifier.background(Kit.Accent.copy(alpha = 0.10f), RoundedCornerShape(6.dp)) else Modifier
    Row(
        Modifier.fillMaxWidth().then(tint).padding(vertical = 3.dp, horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).background(bar.color, CircleShape))
        Text(
            bar.name,
            Modifier.padding(start = 6.dp).weight(1f),
            color = Kit.Soft,
            fontSize = size,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(valueOf(bar), color = Kit.Text, fontSize = size, maxLines = 1)
    }
}

/** Подпись столбика: у начала и конца короткая, полное имя с суммой стоит в строке под полем. */
private fun shortBarName(bar: WaterfallBar): String = when (bar.name) {
    // Единый словарь коротких подписей под узкими столбиками. Полное имя и сумма видны
    // по касанию, поэтому здесь не многоточие на месте слова (ревью 20.12, B-696).
    WATERFALL_START -> "Нач."
    WATERFALL_END, WATERFALL_PERIOD_END -> "Конец"
    "Кредиты" -> "Кред."
    "Платежи" -> "Плат."
    "Досроч." -> "Доср."
    "Прочее" -> "Проч."
    "Переводы" -> "Перев."
    "Сверка" -> "Свер."
    else -> bar.name
}

/** Сумма столбика: у начала и конца это уровень, у шага изменение со знаком. */
private fun valueOf(bar: WaterfallBar): String = when {
    // Конец месяца с резервом подписан двумя числами сразу: сколько всего и сколько из этого
    // уже обещано следующему месяцу (решение владельца 02.12, пункт 15).
    bar.reserve > 0L -> money(bar.to) + " · резерв " + money(bar.reserve)
    bar.total -> money(bar.to)
    else -> signedMoney(bar.delta)
}

/** Следующий шаг водопада для доступности и клавиатуры: по кругу. */
internal fun nextWaterfallStep(count: Int, picked: Int): Int =
    if (count <= 0) -1 else if (picked + 1 >= count) 0 else picked + 1

/** Предыдущий шаг водопада: с невыбранного попадает на последний. */
internal fun previousWaterfallStep(count: Int, picked: Int): Int =
    if (count <= 0) -1 else if (picked <= 0) count - 1 else picked - 1

/**
 * Что диктор говорит о водопаде: полное имя и сумма каждого шага перечислены словами,
 * чтобы их можно было услышать без касания по столбику.
 */
internal fun waterfallTalk(bars: List<WaterfallBar>, picked: Int, stateWords: String): String {
    if (bars.isEmpty()) return "Водопад пуст, $stateWords"
    val place = if (bars.last().name == WATERFALL_END) "Водопад месяца" else "Водопад периода"
    val steps = bars.joinToString("; ") { it.name + " " + valueOf(it) }
    val chosen = bars.getOrNull(picked)?.let { ", выбран шаг " + it.name + ", " + valueOf(it) }.orEmpty()
    return place + ". Шаги: " + steps + chosen + ". " + stateWords + ". Двойное нажатие выбирает следующий шаг."
}

/** Столбик водопада: высота и подпись считаются по одной шкале [moneyY]. */
@Composable
private fun Bar(
    bar: WaterfallBar,
    scale: PlotScale,
    measurer: TextMeasurer,
    style: TextStyle,
    divisor: Long,
    modifier: Modifier,
) {
    Canvas(modifier.fillMaxHeight()) {
        val fieldH = size.height
        // У шага вниз верхний край это больший уровень, а у шага вверх наоборот: край берётся по Y,
        // а не по порядку аргументов, иначе высота шага выходит отрицательной.
        val a = moneyY(bar.from, scale, fieldH)
        val b = moneyY(bar.to, scale, fieldH)
        val top = minOf(a, b)
        val bottom = maxOf(a, b)
        if (bar.reserve > 0L) {
            // Низ столбика зелёный «можно тратить», верх фиолетовый «резерв». Граница считается
            // тем же moneyY, что и края: доли не разъезжаются с сеткой.
            val cut = moneyY(bar.to - bar.reserve, scale, fieldH)
            drawRect(Kit.Green.copy(alpha = 0.85f), topLeft = Offset(0f, cut), size = Size(size.width, (bottom - cut).coerceAtLeast(1f)))
            drawRect(Kit.Violet.copy(alpha = 0.85f), topLeft = Offset(0f, top), size = Size(size.width, (cut - top).coerceAtLeast(1f)))
        } else {
            drawRoundRect(
                bar.color.copy(alpha = 0.85f),
                topLeft = Offset(0f, top),
                size = Size(size.width, (bottom - top).coerceAtLeast(1.dp.toPx())),
                cornerRadius = CornerRadius(3.dp.toPx()),
            )
        }
        // Подпись внутри столбика, если он выше строки, иначе над его верхом. Тот же moneyY, что
        // у самого столбика, поэтому подпись стоит там, где кончается её часть.
        val gap = 1.dp.toPx()
        val m = measurer.measure(
            AnnotatedString(waterfallBarValue(bar, divisor)),
            style = style,
            maxLines = 1,
            softWrap = false,
        )
        val w = m.size.width.toFloat()
        val h = m.size.height.toFloat()
        val inside = bottom - top >= h + gap
        val left = ((size.width - w) / 2f).coerceIn(0f, (size.width - w).coerceAtLeast(0f))
        val y = if (inside) top + (bottom - top - h) / 2f else top - h - gap
        if (y >= 0f) {
            drawText(m, topLeft = Offset(left, y), color = if (inside) barLabelOnFill() else Kit.Muted)
        }
    }
}

/**
 * Итог водопада словами: «Конец месяца 85 000 ₽ · в том числе резерв 34 000 ₽».
 *
 * Числа приходят из тех же столбиков, что нарисованы: второй раз ничего не считается.
 * Резерв показывается только когда он есть: ноль не сообщение.
 */
internal fun waterfallEndText(end: Long, reserve: Long, name: String = WATERFALL_END): String =
    name + " " + money(end) + if (reserve > 0L) " · в том числе резерв " + money(reserve) else ""

/**
 * Строка экономии под графиком долгов: «экономия 578 003 ₽ · на 34 мес. раньше».
 *
 * Null значит «говорить нечего»: досрочки нет, экономии нет или даты закрытия нет.
 * Числа приходят из движка, экран их только складывает в слова.
 */
internal fun debtSavingText(saving: Kop?, monthsEarlier: Int?): String? {
    if (saving == null || saving.v <= 0L) return null
    val money = rubText(saving) + " ₽"
    if (monthsEarlier == null || monthsEarlier <= 0) return "экономия " + money
    return "экономия " + money + " · на " + monthsEarlier + " мес. раньше"
}
