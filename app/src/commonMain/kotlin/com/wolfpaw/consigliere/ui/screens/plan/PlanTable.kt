package com.wolfpaw.consigliere.ui.screens.plan

import com.wolfpaw.consigliere.ui.kit.KitType
import com.wolfpaw.consigliere.ui.kit.Months
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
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
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.accessibleClick
import com.wolfpaw.consigliere.ui.kit.rubRoundText
import com.wolfpaw.consigliere.ui.kit.rubRoundValue
import com.wolfpaw.consigliere.ui.kit.rublesText
import com.wolfpaw.consigliere.ui.screens.money.monthTitle

/**
 * Колонка таблицы: имя для человека и устойчивый ключ для testTag.
 *
 * Колонка это данные, а не место на экране: набор задаёт список колонок, а ширина и порядок
 * считаются из самого плана (п. 3 и 4 `docs/spec/plan-goals.md`).
 */
/** Отступ с боков шапки и строк: одно число на всю таблицу, иначе колонки разъедутся. */
private val TablePad = 6.dp

/** Просвет между числами соседних колонок. */
private val CellGap = 4.dp

/** Просвет между закреплённым месяцем и лентой чисел. */
private val MonthGap = 6.dp

/** Просвет между подписью месяца и значком раскрытия. */
private val ArrowGap = 4.dp

/** Запас при подгонке ширины: округление шрифта не должно срезать последний знак. */
private const val FitMargin = 1.02f

/**
 * Прочерк на месте, где числа нет. Сейчас так бывает только у месяца: у него подпись, а не сумма.
 * Накопления, долг и капитал число имеют всегда, даже если оно ноль, поэтому прочерка там больше нет.
 * Короткое тире, не длинное.
 */
private const val NoData = "\u2013"

/**
 * Год одной строкой: суммы месяцев, остатки и долг на конец года (3.11).
 * Части месяца к году не относятся, поэтому раскрывать её незачем.
 */
private fun yearRows(rows: List<PlanRow>): List<PlanRow> = rows.groupBy { it.month.ym.y }.toSortedMap().map { (year, months) ->
    val first = months.first().month
    val last = months.last()
    val income = Kop(months.sumOf { it.income.v })
    val budget = MonthBudget(
        ym = YearMonth(year, 1),
        income = listOf(com.wolfpaw.consigliere.core.payroll.Income(YearMonth(year, 12).last, "За год", income, "year")),
        obligations = emptyList(),
        plan = com.wolfpaw.consigliere.core.plan.PlanMonth(
            moneyStart = first.moneyStart,
            remainder = Kop(months.sumOf { it.month.remainder.v }),
            life = Kop(months.sumOf { it.life.v }),
        ),
        parts = emptyList(),
    )
    PlanRow(
        month = budget,
        loans = Kop(months.sumOf { it.loans.v }),
        bills = Kop(months.sumOf { it.bills.v }),
        prepay = Kop(months.sumOf { it.prepay.v }),
        goals = Kop(months.sumOf { it.goals.v }),
        // Остатки и капитал к году не складываются: год показывает, с чем человек его закончил.
        debt = last.debt,
        savings = last.savings,
        capital = last.capital,
    )
}

/**
 * Строка таблицы: всё, что нужно колонкам, посчитано один раз из [MonthBudget] и строки капитала.
 *
 * Формулы п. 11.2 в копейках: Резерв± остаток месяца, Резерв деньги на конец, Долг остатки кредитов и карт,
 * Накопления деньги на счетах с галочкой, Капитал это свободные деньги плюс накопления минус долг (п. 11.3).
 * «Обязат.» это только кредиты и обязательные платежи по счетам, а «Всего» все обязательства месяца вместе
 * с досрочкой и целями: так решил владелец 29.11 (`B-121`).
 * Второго расчёта в интерфейсе нет: долг, накопления и капитал считает движок ([CapitalMonth]).
 */
internal class PlanRow(
    val month: MonthBudget,
    val loans: Kop,
    val bills: Kop,
    val prepay: Kop,
    val goals: Kop,
    /** Непогашенное тело долгов на конец месяца: остатки кредитов и долг карт. */
    val debt: Kop,
    /** Деньги на счетах с галочкой накоплений на конец месяца, а не взносы в цели. */
    val savings: Kop,
    /** Капитал месяца: свободные деньги плюс накопления минус долг. */
    val capital: Kop,
) {
    val income: Kop get() = month.incomeSum

    /** Жизнь месяца это сумма лимитов частей (`B-498`), а без частей уровень месяца. */
    val life: Kop get() = month.lifeLimit

    /** Обязательные платежи: кредиты и платежи по счетам. Досрочка и цели сюда не входят (`B-121`). */
    val setAside: Kop get() = Kop(loans.v + bills.v)

    /** Все обязательства месяца: кредиты, платежи по счетам, досрочка и взносы в цели. */
    val allObligations: Kop get() = Kop(loans.v + bills.v + prepay.v + goals.v)

    /**
     * Резерв±: на столько месяц меняет резерв, то есть остаток минус жизнь (п. 11.2 спеки).
     * Именно так сходится Резерв(m) = Резерв(m−1) + Резерв±(m): остаток месяца жизнь ещё не вычитает.
     */
    val delta: Kop get() = Kop(month.remainder.v - month.level.v)
    val reserve: Kop get() = month.moneyEnd

    /** Значение колонки; null значит «данных нет», и в ячейке стоит прочерк. */
    fun value(column: PlanColumn): Kop? = when (column) {
        PlanColumn.MONTH -> null
        PlanColumn.INCOME -> income
        PlanColumn.LOANS -> loans
        PlanColumn.BILLS -> bills
        PlanColumn.PREPAY -> prepay
        PlanColumn.GOALS -> goals
        PlanColumn.LIFE -> life
        PlanColumn.SETASIDE -> setAside
        PlanColumn.PAY -> allObligations
        PlanColumn.DELTA -> delta
        PlanColumn.RESERVE -> reserve
        PlanColumn.DEBT -> debt
        PlanColumn.CAPITAL -> capital
        PlanColumn.SAVINGS -> savings
    }
}

/**
 * Границы привязки ленты чисел: начало таблицы и концы столбцов.
 *
 * Ноль входит всегда: без него начало таблицы считалось ближайшим к концу первого столбца,
 * и при открытии «Доход» уезжал под закреплённый «Месяц».
 */
internal fun planSnapBoundaries(widthsPx: List<Int>): List<Int> = buildList {
    add(0)
    var left = 0
    widthsPx.forEach { width ->
        left += width
        add(left)
    }
}

/**
 * Куда встаёт лента чисел после прокрутки: на ближайшую границу столбца.
 *
 * Без привязки лента останавливается посередине столбца: крайнее число читается под чужим
 * заголовком, а столбец справа срезан посередине слова (B-71). Границы это начала столбцов
 * в точках, [maxPx] это предел прокрутки: за конец ленты лента не уходит.
 * При равном расстоянии лента идёт вперёд, а не назад: она не отыгрывает назад уже сделанный шаг.
 */
internal fun planSnapOffset(offsetPx: Int, boundariesPx: List<Int>, maxPx: Int): Int {
    if (boundariesPx.isEmpty()) return offsetPx
    var best = boundariesPx.first()
    boundariesPx.forEach { boundary ->
        val far = kotlin.math.abs(boundary - offsetPx)
        val bestFar = kotlin.math.abs(best - offsetPx)
        // При равном расстоянии идём вперёд: граница правее уже сделанного шага.
        if (far < bestFar || (far == bestFar && boundary > best)) best = boundary
    }
    return best.coerceIn(0, maxPx)
}

/**
 * Виден ли месяц в таблице: прошлые месяцы и годы скрыты, пока их не покажут.
 *
 * Правило вынесено из самого экрана, чтобы «Прошлые» в настройке вида оставались тем же
 * переключателем, что стоял в полоске над таблицей (`B-184`). В масштабе «Годы» строка это год,
 * поэтому прошлое считается по году.
 */
internal fun planRowVisible(ym: YearMonth, byYears: Boolean, showPast: Boolean, today: Date): Boolean =
    showPast || if (byYears) ym.y >= today.y else ym >= today.ym

/**
 * Ширины и размер шрифта таблицы, посчитанные по настоящим числам выбранного набора.
 *
 * Колонка получает ширину самого длинного своего числа, месяц ширина закреплённой ячейки.
 * Текст не уменьшается и не обрезается: если числа не влезают, лента чисел прокручивается вбок,
 * а месяц остаётся на месте (п. 4 спеки, решение 75).
 */
private class PlanLayout(
    val numberSize: TextUnit,
    val headSize: TextUnit,
    val columns: List<PlanColumn>,
    val monthCell: Dp,
    val numbersViewport: Dp,
    val numbersContent: Dp,
    val widths: List<Dp>,
    val hidden: Int,
)

/**
 * Таблица плана: наборы колонок, закреплённая шапка, закреплённый месяц и прокрутка вбок.
 *
 * Чипы над таблицей переключают набор. Вбок едет только лента чисел, месяц слева стоит на месте,
 * поэтому подпись месяца видна при любой прокрутке. Шапка и строки делят один [ScrollState]:
 * колонки не разъезжаются.
 *
 * Нажатие на строку раскрывает месяц прямо под ней: части месяца, доходы и обязательства по датам,
 * из чего складывается сумма на жизнь и причина изменения уровня. Раскрытие живёт шириной экрана
 * и вбок не едет: разбор читается без прокрутки.
 */
@Composable
fun PlanTable(
    plan: List<MonthBudget>,
    capital: Map<YearMonth, CapitalMonth>,
    setId: String,
    hidden: List<String>,
    /**
     * Поля набора из профиля: ключ набора, ключи столбцов по порядку (решение 02.12, пункт 9).
     * Пусто значит «как задумано»: весь набор в своём порядке без глобально скрытых.
     */
    fields: Map<String, List<String>> = emptyMap(),
    today: Date,
    selected: YearMonth,
    selectedPart: Int?,
    onSelect: (YearMonth, Int?) -> Unit,
    openKey: String?,
    onOpen: (String?) -> Unit,
    showPast: Boolean,
    onPast: (Boolean) -> Unit,
    wide: Boolean = false,
    onClose: (() -> Unit)? = null,
    onFullScreen: (() -> Unit)? = null,
    pastInSheet: Boolean = false,
) {
    if (plan.isEmpty()) return
    val rows = remember(plan, capital) { planRows(plan, capital) }
    // Масштаб «Месяцы / Годы» (3.11): год это сумма месяцев, остатки на конец года.
    var byYears by remember { mutableStateOf(false) }
    // Прошлые месяцы по умолчанию скрыты: переключатель стоит в полоске над таблицей,
    // а когда там ему тесно, тот же переключатель ждёт в настройке вида (`B-184`).
    val set = PlanSets.firstOrNull { it.id == setId } ?: PlanSets.first()
    val columns = remember(set, hidden, fields) { fieldsFor(set, fields, hidden) }
    val shown = remember(rows, byYears, showPast, today) {
        val all = if (byYears) yearRows(rows) else rows
        all.filter { planRowVisible(it.month.ym, byYears, showPast, today) }
    }
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(Kit.Radius))
            .background(Kit.Surface),
    ) {
        val layout = rememberPlanLayout(columns, shown, maxWidth, wide)
        // Один ScrollState на шапку и все строки: они едут вбок вместе.
        // Позиция не переживает уход с экрана и смену набора: таблица открывается с «Месяца»
        // и «Дохода», а не там, где её оставили в наборе «Кредиты» (слова владельца 10.12).
        val scroll = remember { ScrollState(0) }
        LaunchedEffect(set.id) { scroll.scrollTo(0) }
        // Лента чисел встаёт на границу столбца: без этого после прокрутки крайний столбец
        // остаётся разрезанным и число читается под чужим заголовком (B-71).
        val density = LocalDensity.current
        LaunchedEffect(layout) {
            // Следим за концом прокрутки отдельным потоком: анимация сама взводит флаг
            // и не должна отменять себя своим же ключом.
            snapshotFlow { scroll.isScrollInProgress }.collect { moving ->
                if (moving) return@collect
                val boundaries = planSnapBoundaries(layout.widths.map { with(density) { it.roundToPx() } })
                val target = planSnapOffset(scroll.value, boundaries, scroll.maxValue)
                if (target != scroll.value) scroll.animateScrollTo(target)
            }
        }
        Column(Modifier.fillMaxSize()) {
            PlanCaption(
                onClose = onClose,
                onFullScreen = onFullScreen,
                byYears = byYears,
                onScale = { byYears = it },
                showPast = showPast,
                onPast = { onPast(!showPast) },
                pastInSheet = pastInSheet,
            )
            // Прокрутка вбок была и раньше, но её не было видно: справа число просто обрезалось.
            // Подсказка видна, пока таблицу не пролистали (ревью 20.12, B-696).
            if (scroll.maxValue > 0 && scroll.value == 0) {
                Text(
                    "Таблицу можно листать вбок",
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, top = 2.dp, bottom = 2.dp)
                        .testTag("plan-scroll-hint"),
                    color = Kit.Muted,
                    fontSize = KitType.Caption.sp,
                )
            }
            PlanHead(layout, scroll)
            Box(Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 10.dp),
            ) {
                itemsIndexed(shown, key = { _, row -> monthKey(row.month.ym) }) { index, row ->
                    val key = monthKey(row.month.ym)
                    val expanded = key == openKey
                    // Строка и раскрытие лежат в одном элементе списка: у элемента одно место
                    // в разметке, поэтому оба ребёнка складываются в столбец.
                    Column {
                        PlanMonthRow(
                            row = row,
                            columns = columns,
                            layout = layout,
                            scroll = scroll,
                            first = index == 0,
                            current = row.month.ym == today.ym,
                            chosen = row.month.ym == selected,
                            expanded = expanded,
                            onClick = {
                                onSelect(row.month.ym, null)
                                onOpen(if (expanded) null else key)
                            },
                        )
                        // У года раскрывать нечего: части месяца к нему не относятся.
                        if (expanded && row.month.parts.isNotEmpty()) {
                            val parts = partLines(row, today)
                            parts.forEachIndexed { partIndex, part ->
                                PlanPartRow(
                                    part = part,
                                    layout = layout,
                                    scroll = scroll,
                                    chosen = row.month.ym == selected && selectedPart == partIndex,
                                    onClick = { onSelect(row.month.ym, partIndex) },
                                )
                            }
                        }
                    }
                }
            }
                // Мягкий край справа: обрезанный столбец тает, а не режется по букве.
                Box(
                    Modifier
                        .align(Alignment.CenterEnd)
                        .width(18.dp)
                        .fillMaxHeight()
                        .background(
                            androidx.compose.ui.graphics.Brush.horizontalGradient(
                                listOf(Color.Transparent, Kit.Surface),
                            ),
                        ),
                )
            }
        }
    }
}

/** Как встают фильтры и команда в полоске над таблицей. */
internal data class PlanCaptionFit(val pastInline: Boolean, val stacked: Boolean)

/**
 * Что влезает в полоску над таблицей, в пикселях.
 *
 * Полоска больше не листается вбок: прокрутка резала слово краем области, и «Прошлые» показывались
 * обломком (`B-180`). Поэтому ширина считается до разметки, а не после: если фильтры с «Прошлыми»
 * и командой не влезают, «Прошлые» уходят в настройку вида, а если не влезает и команда, она встаёт
 * второй строкой целиком. Когда настройки вида рядом нет (полная таблица), «Прошлые» остаются
 * в полоске второй строкой: иначе фильтр пропал бы совсем.
 */
internal fun planCaptionFit(
    availablePx: Int,
    filtersPx: Int,
    pastPx: Int,
    actionPx: Int,
    gapPx: Int,
    pastInSheet: Boolean,
): PlanCaptionFit {
    // Всё одной строкой: фильтры, «Прошлые» и команда.
    if (filtersPx + gapPx + pastPx + gapPx + actionPx <= availablePx) {
        return PlanCaptionFit(pastInline = true, stacked = false)
    }
    // «Прошлые» есть где показать: в полоске остаются фильтры и команда.
    if (pastInSheet) {
        return if (filtersPx + gapPx + actionPx <= availablePx) {
            PlanCaptionFit(pastInline = false, stacked = false)
        } else {
            PlanCaptionFit(pastInline = false, stacked = true)
        }
    }
    // Настройки вида рядом нет (полная таблица): «Прошлые» встают второй строкой с командой.
    return if (pastPx + gapPx + actionPx <= availablePx) {
        PlanCaptionFit(pastInline = true, stacked = true)
    } else {
        PlanCaptionFit(pastInline = false, stacked = true)
    }
}

/** Сколько ширины занимает группа «Месяцы / Годы», кроме самого текста: поля и просветы. */
private val ScaleGroupFix = 50.dp

/** Поля кнопки-таблетки по бокам: ширина таблетки это подпись и два эти поля. */
private val PillPad = 10.dp

/**
 * Полоска над таблицей: переключатель «Месяцы / Годы» как сегменты, рядом действия.
 *
 * Ширины считаются до разметки: готовые тексты измеряются тем же кеглем, что и на экране,
 * поэтому решение [planCaptionFit] принимается по настоящим числам, а не по порогу в dp.
 * Полоска не листается вбок: слово у правого края больше не режется.
 */
@Composable
private fun PlanCaption(
    onClose: (() -> Unit)?,
    onFullScreen: (() -> Unit)?,
    byYears: Boolean,
    onScale: (Boolean) -> Unit,
    showPast: Boolean,
    onPast: () -> Unit,
    pastInSheet: Boolean,
) {
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val style = LocalTextStyle.current.copy(fontSize = KitType.Small.sp)
    val actionTitle = if (onClose != null) "Свернуть" else "Развернуть"
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = TablePad, vertical = 5.dp)) {
        val gap = Kit.Space8
        val touchPx = with(density) { Kit.Touch.roundToPx() }
        val pillPadPx = with(density) { PillPad.roundToPx() } * 2
        fun widthOf(title: String): Int = measurer.measure(title, style, softWrap = false, maxLines = 1).size.width
        val filtersPx = widthOf("Месяцы") + widthOf("Годы") + with(density) { ScaleGroupFix.roundToPx() }
        val pastPx = maxOf(widthOf("Прошлые") + pillPadPx, touchPx)
        val actionPx = maxOf(widthOf(actionTitle) + pillPadPx, touchPx)
        // Запас на округление шрифта: замер не должен ошибиться на волос в сторону «влезет».
        val slack = with(density) { Kit.Space4.roundToPx() }
        val fit = planCaptionFit(
            availablePx = constraints.maxWidth,
            filtersPx = filtersPx + slack,
            pastPx = pastPx + slack,
            actionPx = actionPx + slack,
            gapPx = with(density) { gap.roundToPx() },
            pastInSheet = pastInSheet,
        )
        val past: @Composable () -> Unit = {
            ActionPill(
                "Прошлые",
                active = showPast,
                tag = "plan-past",
                description = "Показать прошлые месяцы",
                onClick = onPast,
            )
        }
        val action: @Composable () -> Unit = {
            when {
                onClose != null -> ActionPill("Свернуть", active = false, tag = "plan-close", description = "Свернуть таблицу", onClick = onClose)
                onFullScreen != null -> ActionPill(
                    actionTitle,
                    active = false,
                    tag = "plan-fullscreen",
                    description = "Развернуть таблицу на весь экран",
                    onClick = onFullScreen,
                )
            }
        }
        if (fit.stacked) {
            // Тесно: фильтры своей строкой, «Прошлые» и команда ниже. Каждый элемент целый.
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Kit.Space4)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    ScaleGroup(byYears, onScale)
                }
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(gap),
                ) {
                    if (fit.pastInline) past()
                    Spacer(Modifier.weight(1f))
                    action()
                }
            }
        } else {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(gap),
            ) {
                ScaleGroup(byYears, onScale)
                if (fit.pastInline) past()
                Spacer(Modifier.weight(1f))
                action()
            }
        }
    }
}

/** Масштаб таблицы одной группой: «Месяцы» и «Годы» стоят в общей подложке и не расходятся. */
@Composable
private fun ScaleGroup(byYears: Boolean, onScale: (Boolean) -> Unit) {
    Row(
        Modifier.background(Kit.Surface, RoundedCornerShape(Kit.RadiusSmall)).padding(2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        listOf(false to "Месяцы", true to "Годы").forEach { (years, title) ->
            val on = byYears == years
            Box(
                Modifier
                    // Высота касания 48 dp: подпись 12 sp при крупном шрифте остаётся читаемой,
                    // а промахнуться по половине строки фильтра нельзя.
                    .heightIn(min = Kit.Touch)
                    .background(if (on) Kit.Cobalt else Color.Transparent, RoundedCornerShape(10.dp))
                    .accessibleClick({ onScale(years) }, "Масштаб " + title)
                    .padding(horizontal = 11.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(title, color = if (on) Kit.OnCobalt else Kit.Muted, fontSize = KitType.Small.sp, maxLines = 1)
            }
        }
    }
}

/** Кнопка-таблетка в полоске: спокойная, с цветом при включённом состоянии.
 *
 * Высота и ширина не меньше 48 dp и зарезервированы до того, как остальное занимает место:
 * на 320 dp со шрифтом 2,0 команда была 41,5 dp, а после диаграмм волны 68 сжалась до 19 dp (`B-180`).
 */
@Composable
private fun ActionPill(text: String, active: Boolean, tag: String, description: String, onClick: () -> Unit) {
    Box(
        Modifier
            .heightIn(min = Kit.Touch)
            .widthIn(min = Kit.Touch)
            .background(if (active) Kit.Selected else Kit.Surface, RoundedCornerShape(Kit.RadiusSmall))
            .accessibleClick(onClick, description)
            .testTag(tag)
            .padding(horizontal = PillPad),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = if (active) Kit.Accent else Kit.Muted, fontSize = KitType.Small.sp, maxLines = 1)
    }
}

/** Шапка колонок. Стоит вне списка, поэтому при прокрутке не уезжает; вбок едет вместе со строками. */
@Composable
private fun PlanHead(layout: PlanLayout, scroll: ScrollState) {
    Row(
        Modifier.fillMaxWidth().background(Kit.SurfaceHigh),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.width(layout.monthCell).padding(start = TablePad, end = MonthGap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                PlanColumn.MONTH.title,
                modifier = Modifier.testTag(PlanColumn.MONTH.tag),
                color = Kit.Muted,
                fontSize = layout.headSize,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                softWrap = false,
            )
        }
        Row(Modifier.width(layout.numbersViewport).planDivider().horizontalScroll(scroll)) {
            Row(Modifier.width(layout.numbersContent).padding(end = TablePad)) {
                layout.columns.forEachIndexed { index, column ->
                    HeadCell(column.title, layout.widths[index], layout.headSize, column.tag, column.talk)
                }
            }
        }
    }
}

@Composable
private fun PlanMonthRow(
    row: PlanRow,
    columns: List<PlanColumn>,
    layout: PlanLayout,
    scroll: ScrollState,
    first: Boolean,
    current: Boolean,
    chosen: Boolean,
    expanded: Boolean,
    onClick: () -> Unit,
) {
    val background = when {
        chosen -> Kit.Selected
        expanded -> Kit.SurfaceHigh
        current -> Kit.SurfaceHigh
        first -> Kit.Surface
        else -> Kit.Surface.copy(alpha = 0.4f)
    }
    Row(
        Modifier
            .fillMaxWidth()
            .background(background)
            .accessibleClick(onClick, rowDescription(row, columns, current, expanded))
            .testTag(monthKey(row.month.ym)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.width(layout.monthCell).padding(start = TablePad, end = MonthGap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                // У года подпись это сам год: «2026», а не «янв 26».
                if (row.month.parts.isEmpty()) row.month.ym.y.toString() else monthShort(row.month.ym),
                color = if (current) Kit.Accent else Kit.Text,
                fontSize = layout.numberSize,
                fontWeight = if (current || first) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Visible,
            )
            Text(
                if (expanded) "\u25B2" else "\u25BC",
                color = Kit.Muted,
                fontSize = layout.headSize,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.padding(start = ArrowGap),
            )
        }
        Row(Modifier.width(layout.numbersViewport).planDivider().horizontalScroll(scroll)) {
            Row(Modifier.width(layout.numbersContent).padding(end = TablePad)) {
                layout.columns.forEachIndexed { index, column ->
                    NumberCell(
                        text = columnText(row, column),
                        width = layout.widths[index],
                        size = layout.numberSize,
                        color = cellColor(row, column),
                        bold = column == PlanColumn.LIFE || column == PlanColumn.DELTA,
                    )
                }
            }
        }
    }
}

/** Часть месяца в таблице: подпись периода и значения по колонкам. */
private class PartLine(
    val label: String,
    val cells: Map<PlanColumn, String>,
    val delta: Kop,
    val current: Boolean,
)

/** Копейки части месяца: из них печатаются ячейки. */
internal class PartSums(
    val income: Long,
    val loans: Long,
    val bills: Long,
    val prepay: Long,
    val goals: Long,
    val life: Long,
    val delta: Long,
    val balance: Long,
)

/**
 * Части месяца теми же числами, что в плане: доход и обязательства своего отрезка, жизнь части
 * и резерв после неё. Это и есть раскрытие строки месяца вместо текстового описания.
 *
 * Складываемые колонки печатаются с подгонкой ([fitPartsText]): сумма ячеек частей равна числу месяца.
 * Считаются они в копейках, подгонка живёт только в печати.
 */
/**
 * Суммы по частям месяца: доход и обязательства своего отрезка, жизнь части, её изменение и резерв.
 *
 * Считается один раз и для таблицы, и для проверки: конец последней части обязан совпасть
 * с деньгами на конец месяца (`B-499`).
 */
internal fun partSums(month: MonthBudget): List<PartSums> {
    if (month.parts.isEmpty()) return emptyList()
    var balance = month.moneyStart.v
    // Доход сверки сверх возврата недостач: он меняет деньги месяца, но не расход части.
    // Стоит в последней части, как и в водопаде, иначе конец последней части не сойдётся с месяцем.
    val correctionSum = month.correctionByPart.values.sumOf { it.v }
    val surplus = month.moneyDelta.v - correctionSum
    val lastStart = month.parts.last().start
    return month.parts.map { part ->
        val income = month.income.filter { part.contains(it.date) }.sumOf { it.amount.v }
        val obligations = month.obligations.filter { part.contains(it.date) }
        fun sum(prefix: String) = obligations.filter { it.ref.startsWith(prefix) }.sumOf { it.amount.v }
        val loans = sum("loan:")
        val bills = obligations.filter { it.isBillLike() }.sumOf { it.amount.v }
        val prepay = sum("prepay:")
        val goals = sum("goal:")
        val life = part.allotted.v
        // Те же три статьи, что у месяца (`B-501`): переводы, свои деньги карты и поправка сверки.
        // Без них конец части не сходился с месяцем: 14 000 и 24 000 при месяце 15 000 (`B-499`).
        val transfers = month.transfers.filter { part.contains(it.date) }.sumOf { it.free.v }
        val own = month.ownGains.filter { part.contains(it.date) }.sumOf { it.amount.v }
        val correction = (month.correctionByPart[part.start]?.v ?: 0L) +
            if (part.start == lastStart) surplus else 0L
        // Покупка лежит в обязательствах своей части, но тратит общий лимит месяца (B-613):
        // в части, где она есть, возвращаем в лимит её долю, иначе конец части не сойдётся с месяцем.
        val plannedCovered = if (month.plannedSpendSum.v <= month.lifeLimit.v) {
            month.plannedSpendIn(part).v
        } else if (month.plannedSpends.firstOrNull()?.let { part.contains(it.date) } == true) {
            month.lifeLimit.v
        } else {
            0L
        }
        val delta = income - obligations.sumOf { it.amount.v } - life + transfers + own + correction + plannedCovered
        balance += delta
        PartSums(income, loans, bills, prepay, goals, life, delta, balance)
    }
}

private fun partLines(row: PlanRow, today: Date): List<PartLine> {
    val month = row.month
    if (month.parts.isEmpty()) return emptyList()
    val sums = partSums(month)
    // Печать по колонкам: целое берётся из строки месяца, иначе подгонять не к чему.
    fun fit(values: List<Kop>, column: PlanColumn): List<String> =
        row.value(column)?.let { fitPartsText(values, it) } ?: values.map { rubRoundText(it) }
    val income = fit(sums.map { Kop(it.income) }, PlanColumn.INCOME)
    val loans = fit(sums.map { Kop(it.loans) }, PlanColumn.LOANS)
    val bills = fit(sums.map { Kop(it.bills) }, PlanColumn.BILLS)
    val prepay = fit(sums.map { Kop(it.prepay) }, PlanColumn.PREPAY)
    val goals = fit(sums.map { Kop(it.goals) }, PlanColumn.GOALS)
    val setAside = fit(sums.map { Kop(it.loans + it.bills) }, PlanColumn.SETASIDE)
    val life = fit(sums.map { Kop(it.life) }, PlanColumn.LIFE)

    return month.parts.mapIndexed { i, part ->
        val s = sums[i]
        val cells = mapOf(
            PlanColumn.INCOME to income[i],
            PlanColumn.LOANS to loans[i],
            PlanColumn.BILLS to bills[i],
            PlanColumn.PREPAY to prepay[i],
            PlanColumn.GOALS to goals[i],
            PlanColumn.SETASIDE to setAside[i],
            PlanColumn.LIFE to life[i],
            PlanColumn.DELTA to signed(Kop(s.delta)),
            PlanColumn.RESERVE to rubRoundText(Kop(s.balance)),
        )
        PartLine(partLabel(part.start, part.end), cells, Kop(s.delta), part.contains(today))
    }
}

/** Подпись периода в узкой колонке: «1-9», а через границу месяца «28.2-3.3». */
private fun partLabel(start: Date, end: Date): String =
    if (start.m == end.m) start.d.toString() + "-" + end.d
    else start.d.toString() + "." + start.m + "-" + end.d + "." + end.m

/**
 * Напечатанные ячейки частей месяца так, чтобы их сумма равнялась напечатанному целому.
 *
 * Решение владельца 28.11 (B-32): округлённые части могут дать на рубль больше или меньше своего целого,
 * и человек, складывая числа, видит расхождение. Расчёт остаётся в копейках, подгонка это только печать:
 * одна ячейка получает рубль, чтобы сумма сошлась. Выбор ячейки детерминированный, с первой по порядку,
 * поэтому при одном и том же входе подгоняется всегда одна и та же ячейка. Одного прохода хватает:
 * каждая часть округляется не больше чем на полрубля, значит разница меньше числа частей.
 */
internal fun fitPartsText(values: List<Kop>, whole: Kop): List<String> {
    val rubles = values.map { rubRoundValue(it) }.toMutableList()
    val rest = rubRoundValue(whole) - rubles.sum()
    // Рубль подгонки идёт в самую крупную часть, а не в первую по порядку: часть с нулём
    // печаталась как «1 ₽», и человек видел деньги там, где их не было (`B-500`).
    if (rest != 0L && rubles.isNotEmpty()) {
        val biggest = values.indices.maxByOrNull { kotlin.math.abs(values[it].v) } ?: 0
        rubles[biggest] += rest
    }
    return rubles.map { rublesText(it) }
}

/** Число со знаком плюс у прибыли: в строке периода видно, куда ушёл резерв. */
private fun signed(k: Kop): String = if (k.v > 0L) "+" + rubRoundText(k) else rubRoundText(k)

/** Строка периода под месяцем: та же сетка колонок и та же прокрутка, что у месяца. */
@Composable
private fun PlanPartRow(part: PartLine, layout: PlanLayout, scroll: ScrollState, chosen: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(if (chosen) Kit.Selected else Kit.Surface.copy(alpha = 0.55f))
            .accessibleClick(onClick, "Период " + part.label)
            .testTag("plan-part-" + part.label),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.width(layout.monthCell).padding(start = TablePad + ArrowGap + 8.dp, end = MonthGap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                part.label,
                color = if (part.current) Kit.Accent else Kit.Muted,
                fontSize = layout.headSize,
                maxLines = 1,
                softWrap = false,
            )
        }
        Row(Modifier.width(layout.numbersViewport).planDivider().horizontalScroll(scroll)) {
            Row(Modifier.width(layout.numbersContent).padding(end = TablePad)) {
                layout.columns.forEachIndexed { index, column ->
                    NumberCell(
                        text = part.cells[column] ?: "",
                        width = layout.widths[index],
                        size = layout.headSize,
                        color = partColor(column, part.delta),
                    )
                }
            }
        }
    }
}

/** Цвет числа в строке периода: расходы спокойные, резерв ± по знаку. */
private fun partColor(column: PlanColumn, delta: Kop): Color = when (column) {
    PlanColumn.INCOME -> Kit.Green
    PlanColumn.DELTA -> if (delta.v < 0L) Kit.Danger else Kit.Green
    PlanColumn.LIFE -> Kit.Soft
    PlanColumn.RESERVE, PlanColumn.SETASIDE -> Kit.Muted
    else -> Kit.Soft
}

/** Тонкая черта между закреплённым месяцем и лентой чисел: видно, где кончается закреплённая часть. */
private fun Modifier.planDivider(): Modifier = drawWithContent {
    drawContent()
    drawRect(color = Kit.Line, size = Size(1.dp.toPx(), size.height))
}

/**
 * Заголовок колонки: на экране сокращение ради ширины, диктору полное слово (`B-491`).
 * «Обязат.» без точек читается как обрубок, поэтому подпись для озвучки приходит отдельно.
 */
@Composable
private fun HeadCell(text: String, width: Dp, size: TextUnit, tag: String, talk: String = text) {
    Text(
        text,
        modifier = Modifier
            .width(width)
            .padding(end = CellGap)
            .testTag(tag)
            .semantics { if (talk != text) contentDescription = talk },
        color = Kit.Muted,
        fontSize = size,
        fontWeight = FontWeight.Medium,
        textAlign = TextAlign.End,
        maxLines = 1,
        softWrap = false,
        // Ширина посчитана по самой подписи, но если шрифт окажется шире замера,
        // лучше показать подпись целиком, чем срезать последнюю букву.
        overflow = TextOverflow.Visible,
    )
}

@Composable
private fun NumberCell(text: String, width: Dp, size: TextUnit, color: Color, bold: Boolean = false) {
    Text(
        text,
        modifier = Modifier.width(width).padding(end = CellGap),
        color = color,
        fontSize = size,
        fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal,
        textAlign = TextAlign.End,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Visible,
    )
}

@Composable
private fun QuietAction(text: String, tag: String, description: String, onClick: () -> Unit) {
    Text(
        text,
        color = Kit.Accent,
        fontSize = KitType.Label.sp,
        maxLines = 1,
        modifier = Modifier
            .accessibleClick(onClick = onClick, description = description)
            .padding(horizontal = 4.dp, vertical = 3.dp),
    )
}

/** Размер шрифта чисел: на широком экране на шаг крупнее, от системного масштаба растёт сам (sp). */
@Composable
private fun numberSp(wide: Boolean): Float = if (wide) 14f else 13f

/** Размеры таблицы по данным. Считаются заново только когда меняются набор, числа, шрифт или ширина. */
@Composable
private fun rememberPlanLayout(
    columns: List<PlanColumn>,
    rows: List<PlanRow>,
    viewport: Dp,
    wide: Boolean,
): PlanLayout {
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val size = numberSp(wide)
    return remember(columns, rows, viewport, density, measurer, size) {
        planLayout(columns, rows, viewport, size, measurer, density)
    }
}

/**
 * Подбор ширин колонок по настоящим числам.
 *
 * Ширина считается замером: заголовок и самое длинное число колонки, плюс просвет. Размер шрифта
 * не уменьшается никогда: при системном масштабе 2,0 строки просто становятся шире и таблица
 * прокручивается вбок (п. 4 спеки). Сколько столбцов не влезло, считается по накоплению ширин:
 * это и есть число в подсказке.
 */
private fun planLayout(
    columns: List<PlanColumn>,
    rows: List<PlanRow>,
    viewport: Dp,
    sizeDp: Float,
    measurer: TextMeasurer,
    density: Density,
): PlanLayout {
    val cellStyle = TextStyle(fontSize = sizeDp.sp, fontWeight = FontWeight.SemiBold)
    val headStyle = TextStyle(fontSize = (sizeDp - 1.5f).sp, fontWeight = FontWeight.Medium)

    fun width(text: String, style: TextStyle): Float {
        if (text.isEmpty()) return 0f
        val px = measurer.measure(
            text = AnnotatedString(text),
            style = style,
            softWrap = false,
            maxLines = 1,
        ).size.width
        return px / density.density
    }

    // Месяц закреплён слева: его ячейка это подпись «ноя 26», треугольник и просветы.
    val monthFactor = maxOf(
        width(PlanColumn.MONTH.title, headStyle),
        rows.maxOfOrNull { width(monthShort(it.month.ym), cellStyle) } ?: 0f,
    ) + width("\u25BC", headStyle) + ArrowGap.value + TablePad.value + MonthGap.value

    val dataColumns = columns.filter { it != PlanColumn.MONTH }
    val measured = dataColumns.map { column ->
        val head = width(column.title, headStyle)
        val widest = rows.maxOfOrNull { width(columnText(it, column), cellStyle) } ?: 0f
        maxOf(head, widest) * FitMargin + CellGap.value
    }

    val needed = measured.sum() + TablePad.value
    val numbersViewport = (viewport.value - monthFactor).coerceAtLeast(0f)
    val content = maxOf(needed, numbersViewport)
    // Лишнюю ширину делим между числами: строки остаются ровными, ничего не прижато к краю.
    val extra = if (measured.isEmpty()) 0f else (content - needed) / measured.size
    val widths = measured.map { it + extra }

    var left = numbersViewport
    var fits = 0
    for (w in measured) {
        if (left + 0.5f >= w) {
            left -= w
            fits += 1
        } else {
            break
        }
    }

    return PlanLayout(
        numberSize = sizeDp.sp,
        headSize = (sizeDp - 1.5f).sp,
        columns = dataColumns,
        monthCell = monthFactor.dp,
        numbersViewport = numbersViewport.dp,
        numbersContent = content.dp,
        widths = widths.map { it.dp },
        hidden = dataColumns.size - fits,
    )
}

/**
 * Текст ячейки плана целыми рублями: таблица на годы вперёд, копейки в ней только мешают читать.
 *
 * Точность до копейки остаётся в расчёте и в книге владельца. Побочное следствие: если сложить
 * округлённые ячейки строки, сумма может отличаться от округлённого целого на рубль. Решение
 * владельца 28.11: круглые числа важнее копеечной сходимости на экране плана.
 */
internal fun columnText(row: PlanRow, column: PlanColumn): String {
    val value = row.value(column) ?: return NoData
    return rubRoundText(value)
}

/** Цвет числа: расход тревожный, приход и плюс спокойные, минус красный. */
private fun cellColor(row: PlanRow, column: PlanColumn): Color = when (column) {
    PlanColumn.MONTH -> Kit.Text
    PlanColumn.INCOME -> Kit.Accent
    PlanColumn.LOANS, PlanColumn.BILLS -> Kit.Text
    PlanColumn.PREPAY -> Kit.Warn
    PlanColumn.GOALS -> Kit.Warn
    PlanColumn.PAY -> Kit.Text
    PlanColumn.LIFE -> if (row.month.short) Kit.Danger else Kit.Text
    PlanColumn.SETASIDE -> Kit.Muted
    PlanColumn.DELTA -> if (row.delta.v < 0L) Kit.Danger else Kit.Green
    PlanColumn.RESERVE -> if (row.reserve.v < 0L) Kit.Danger else Kit.Text
    PlanColumn.DEBT -> Kit.Muted
    PlanColumn.CAPITAL -> if (row.capital.v < 0L) Kit.Danger else Kit.Accent
    PlanColumn.SAVINGS -> Kit.Green
}

/**
 * Строки таблицы: суммы месяца и готовые числа капитала.
 *
 * Накопления это остатки счетов с галочкой на конец месяца, а не накопленный итог взносов в цели:
 * взносы остаются в колонке «Цели». Счетов с галочкой нет: в колонке честный ноль, а не прочерк.
 */
internal fun planRows(plan: List<MonthBudget>, capital: Map<YearMonth, CapitalMonth>): List<PlanRow> = plan.map { month ->
    val row = capital[month.ym]
    PlanRow(
        month = month,
        loans = sumByRef(month, "loan:"),
        bills = sumByRef(month, "bill:", "series:"),
        prepay = sumByRef(month, "prepay:"),
        goals = sumByRef(month, "goal:"),
        debt = row?.debt ?: Kop(0),
        savings = row?.savings ?: Kop(0),
        capital = row?.capital ?: month.moneyEnd,
    )
}

/**
 * Сумма обязательств месяца по видам ссылок: `loan:`, `bill:`, `prepay:`, `goal:`.
 * У «Платежей» два вида: счёт (`bill:`) и повторяющаяся трата (`series:`), иначе коммуналка
 * серией пропадает из столбца (слова владельца 17.12).
 */
private fun sumByRef(month: MonthBudget, vararg prefixes: String): Kop =
    Kop(month.obligations.filter { o -> prefixes.any { o.ref.startsWith(it) } }.sumOf { it.amount.v })

/** Ключ месяца для раскрытия и для testTag: «2026-11». */
internal fun monthKey(ym: YearMonth): String = "plan-month-" + ym.y + "-" + ym.m

/** Подпись месяца в строке: «ноя 26». Год двумя цифрами, столбец остаётся узким, числам шире. */
private fun monthShort(ym: YearMonth): String =
    shortMonthName(ym.m) + " " + (ym.y % 100).toString().padStart(2, '0')

/** Три буквы месяца: подпись остаётся узнаваемой, а числам достаётся ширина. */
private fun shortMonthName(m: Int): String = Months.short(m)

/**
 * Как озвучка называет строку: месяц с годом или только год (`B-482`).
 *
 * У года части месяца к нему не относятся, и «Январь 2026» звучало как январь, а не как весь год.
 */
internal fun talkTitle(ym: YearMonth, isYear: Boolean): String =
    if (isYear) ym.y.toString() else monthTitle(ym.m) + " " + ym.y

/**
 * Что озвучка обещает по нажатию. У года раскрывать нечего: он только называет год словами,
 * а не зовёт нажать (`B-482`).
 */
internal fun talkTail(isYear: Boolean, expanded: Boolean): String = when {
    isYear -> "Год: суммы месяцев и остатки на конец года."
    expanded -> "Нажмите, чтобы свернуть периоды месяца."
    else -> "Нажмите, чтобы раскрыть периоды месяца."
}

/** Что прочитает человек и озвучка: вся строка таблицы словами выбранного набора. */
private fun rowDescription(row: PlanRow, columns: List<PlanColumn>, current: Boolean, expanded: Boolean): String {
    val head = if (current) "Текущий месяц " else ""
    // У года нет частей месяца: это и есть признак строки года.
    val isYear = row.month.parts.isEmpty()
    val tail = talkTail(isYear, expanded)
    val values = columns
        .filter { it != PlanColumn.MONTH }
        .joinToString(", ") { column ->
            val value = row.value(column)
            column.talk + " " + if (value == null) "нет данных" else rubRoundText(value) + " рублей"
        }
    return head + talkTitle(row.month.ym, isYear) + ": " + values + ". " + tail
}
