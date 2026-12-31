package com.wolfpaw.consigliere.ui.tour

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.wolfpaw.consigliere.ui.AppState
import com.wolfpaw.consigliere.ui.Tab
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitButton
import com.wolfpaw.consigliere.ui.kit.KitText
import com.wolfpaw.consigliere.ui.kit.KitTitle
import com.wolfpaw.consigliere.ui.kit.KitType

/**
 * Учебный обзор главного экрана: подсветка одного элемента и объяснение к нему.
 *
 * Слова владельца 04.12: «Всего две подсказки, как-то жидковато. Я ожидал, что будут выделяться
 * отдельные элементы интерфейса и это будет сопровождаться объяснениями». Поэтому вместо карточки
 * в ленте теперь затемнение всего экрана, окно на нужном элементе и карточка с текстом.
 *
 * Шаги не считают денег и ничего не записывают: только показывают, где что лежит.
 * Отметка «прочитано» ставится на последнем шаге и живёт в профиле. Выйти из примера можно
 * жёлтой полосой «Учебные данные»: она лежит выше обзора и всегда живая.
 */
internal data class TourStep(
    val key: String,
    val title: String,
    val text: String,
    /**
     * Предел высоты окна в dp. Ноль значит «во всю цель». Лента записей занимает весь экран,
     * и окно во всю неё не подсвечивало бы ничего: для неё окно это верхняя полоса с днями.
     */
    val capHeightDp: Int = 0,
    /** Брать полосу от нижнего края цели: лента записей живёт внизу списка, а не сверху. */
    val capFromBottom: Boolean = false,
)

/** Восемь шагов: шесть по «Деньгам», два по «Плану», в конце нижние вкладки. */
internal val TOUR_STEPS: List<TourStep> = listOf(
    TourStep(
        key = "money-header",
        title = "Месяц и стрелки",
        text = "Стрелки листают месяцы. Двойное касание по названию возвращает к текущему месяцу.",
    ),
    TourStep(
        key = "now-life-card",
        title = "Свободные деньги",
        text = "Сверху виден остаток бюджета после покупок и планов на выбранный месяц или период. В текущем месяце отдельно показано, сколько можно потратить сегодня. Нажмите на сумму, чтобы увидеть расчёт.",
    ),
    TourStep(
        key = "now-month-bar",
        title = "Периоды месяца",
        text = "Если месяц разделён на периоды, нажмите на даты для разбора. Кнопка «Месяц» возвращает весь бюджет. Точка отмечает сегодняшний период.",
    ),
    TourStep(
        key = "money-operation",
        title = "Новая запись",
        text = "«Операция» записывает трату. Обязательно только число, остальное можно оставить пустым.",
    ),
    TourStep(
        key = "money-feed-head",
        title = "Лента записей",
        text = "Каждая строка это трата или доход. Нажмите на строку, чтобы поправить сумму, категорию или счёт.",
    ),
    TourStep(
        key = "plan-chart",
        title = "План на месяцы",
        text = "План считает месяцы вперёд: сколько останется после кредитов, платежей, целей и жизни. Нажмите на месяц, чтобы открыть его.",
    ),
    TourStep(
        key = "plan-table",
        title = "Таблица месяцев",
        text = "Каждая строка это месяц. Кредиты, платежи, досрочка, цели и жизнь стоят отдельными столбцами.",
        capHeightDp = 190,
    ),
    TourStep(
        key = "bottom-bar",
        title = "Четыре раздела",
        text = "«План» считает месяцы вперёд, «Цели» показывает капитал и долги, «Данные» хранит счета и правила.",
    ),
)

/**
 * На какую вкладку встаёт обзор на этом шаге.
 *
 * Деньги идут первыми, потом обзор сам открывает План и показывает его диаграмму и таблицу.
 */
internal fun tourTabFor(step: Int): Tab? {
    val key = TOUR_STEPS.getOrNull(step)?.key ?: return null
    return when {
        key.startsWith("plan-") -> Tab.PLAN
        step == 0 -> Tab.MONEY
        else -> null
    }
}

/**
 * Где стоят элементы экрана, в координатах корня композиции.
 *
 * Карта не состояние: запись идёт на каждом замере, а перерисовку двигает [version], и только когда
 * прямоугольник правда изменился. Иначе замер и перерисовка завели бы друг друга.
 */
class TourRects {
    private val byKey = mutableMapOf<String, Rect>()

    /** Растёт при изменении любого прямоугольника: оверлей читает его и перерисовывается. */
    var version: Int by mutableStateOf(0)
        private set

    fun put(key: String, rect: Rect) {
        if (byKey[key] == rect) return
        byKey[key] = rect
        version += 1
    }

    fun get(key: String): Rect? = byKey[key]
}

/** Карта прямоугольников одна на всё окно: её даёт `App`, а читают шаги. */
val LocalTourRects = staticCompositionLocalOf { TourRects() }

/**
 * Пометить элемент как цель обзора. Прямоугольник пишется при каждой раскладке: экран листается,
 * и подсветка должна ехать вместе с элементом.
 */
@Composable
fun Modifier.tourTarget(key: String): Modifier {
    val rects = LocalTourRects.current
    return onGloballyPositioned { rects.put(key, it.boundsInRoot()) }
}

/**
 * Подпись под или над окном подсветки.
 *
 * Выше окна подпись ставится, когда снизу места меньше её высоты. Если не хватает места ни сверху,
 * ни снизу (высокая карточка), подпись встаёт у нижнего края поверх затемнения: текст важнее окна.
 */
internal enum class TourCaptionPlace { BELOW, ABOVE, BOTTOM }

internal fun tourCaptionPlace(
    holeTop: Float,
    holeBottom: Float,
    screenHeight: Float,
    gap: Float,
): TourCaptionPlace = when {
    // Цель в верхней половине: карточка встаёт под ней и растёт вниз.
    holeBottom <= screenHeight / 2f -> TourCaptionPlace.BELOW
    // Цель в нижней половине: карточка встаёт над ней и растёт вверх.
    holeTop >= screenHeight / 2f -> TourCaptionPlace.ABOVE
    // Цель во весь экран: карточка у нижнего края, поверх затемнения.
    else -> TourCaptionPlace.BOTTOM
}

/** Сколько шагов пройдено: нужно для подписи «Шаг 2 из 6» и для кнопки «Понятно» на последнем. */
internal fun tourIsLast(step: Int): Boolean = step >= TOUR_STEPS.lastIndex

/**
 * Слой обзора: затемнение с окном, рамка вокруг окна и карточка с объяснением.
 *
 * Затемнение перекрывает весь экран вместе с нижней полосой, поэтому вкладки не нажимаются,
 * пока человек читает. Работает только «Дальше» на карточке.
 */
@Composable
fun TutorialOverlay(state: AppState) {
    val step = state.tourStep
    val words = TOUR_STEPS.getOrNull(step) ?: return
    val rects = state.tourRects
    // Читаем версию карты: когда элемент переехал, окно перерисовывается.
    @Suppress("UNUSED_VARIABLE")
    val version = rects.version
    var origin by remember { mutableStateOf(Offset.Zero) }
    var screen by remember { mutableStateOf(IntSize.Zero) }
    val density = LocalDensity.current
    val gapPx = with(density) { 12.dp.toPx() }
    val radiusPx = with(density) { 14.dp.toPx() }

    Box(
        Modifier
            .fillMaxSize()
            .onGloballyPositioned {
                origin = it.boundsInRoot().topLeft
                screen = it.size
            }
            // Затемнение не пропускает касания к экрану под ним.
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        // Чужие касания гасим, а нажатие на «Дальше» не трогаем: его уже
                        // обработала кнопка под этим слоем.
                        event.changes.forEach { if (!it.isConsumed) it.consume() }
                    }
                }
            },
    ) {
        val raw = rects.get(words.key)
        val capPx = with(density) { words.capHeightDp.dp.toPx() }
        val hole = raw?.translate(-origin.x, -origin.y)
            ?.inflate(with(density) { 6.dp.toPx() })
            // Высокая цель (лента на весь экран) подсвечивается верхней полосой: окно во весь экран
            // ничего не выделяло бы.
            ?.let { r ->
                if (capPx > 0f && r.height > capPx) {
                    if (words.capFromBottom) Rect(r.left, r.bottom - capPx, r.right, r.bottom)
                    else Rect(r.left, r.top, r.right, r.top + capPx)
                } else {
                    r
                }
            }
            ?.let { r ->
                // Окно не выходит за экран: элемент у края подсвечивается той частью, что видна.
                val left = r.left.coerceIn(0f, screen.width.toFloat())
                val top = r.top.coerceIn(0f, screen.height.toFloat())
                val right = r.right.coerceIn(0f, screen.width.toFloat())
                val bottom = r.bottom.coerceIn(0f, screen.height.toFloat())
                if (right - left < 1f || bottom - top < 1f) null else Rect(left, top, right, bottom)
            }
        Canvas(Modifier.fillMaxSize()) {
            val path = Path().apply {
                fillType = PathFillType.EvenOdd
                addRect(Rect(0f, 0f, size.width, size.height))
                if (hole != null) addRoundRect(RoundRect(hole, CornerRadius(radiusPx)))
            }
            drawPath(path, Kit.Scrim)
            if (hole != null) {
                drawRoundRect(
                    color = Kit.Accent,
                    topLeft = hole.topLeft,
                    size = hole.size,
                    cornerRadius = CornerRadius(radiusPx),
                    style = Stroke(width = with(density) { 2.dp.toPx() }),
                )
            }
        }

        val place = if (hole == null) TourCaptionPlace.BOTTOM else tourCaptionPlace(
            holeTop = hole.top,
            holeBottom = hole.bottom,
            screenHeight = screen.height.toFloat(),
            gap = gapPx,
        )
        // Карточка прижимается к окну своим краем: под окном растёт вниз, над окном вверх.
        // Так она не может наехать на подсвеченный элемент, даже если её высота изменилась.
        val below = place == TourCaptionPlace.BELOW
        val padTop = if (below) with(density) { (hole!!.bottom + gapPx).toDp() } else 0.dp
        val padBottom = when (place) {
            TourCaptionPlace.ABOVE -> with(density) { (screen.height - hole!!.top + gapPx).toDp() }
            TourCaptionPlace.BOTTOM -> 24.dp
            TourCaptionPlace.BELOW -> 0.dp
        }
        Box(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            Column(
                Modifier
                    .align(if (below) Alignment.TopCenter else Alignment.BottomCenter)
                    .padding(top = padTop, bottom = padBottom)
                    .fillMaxWidth()
                    .background(Kit.SurfaceHigh, RoundedCornerShape(Kit.Radius))
                    .padding(16.dp)
                    .testTag("tour-card"),
            ) {
                // Слова владельца 04.12: «Дальше» справа от текста, а не криво под ним.
                // На обычном шрифте текст и кнопка стоят в одной строке; при крупном шрифте
                // кнопка уходит вправо под текст, иначе объяснение сжимается в столбик.
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val sideBySide = maxWidth >= 320.dp && !com.wolfpaw.consigliere.ui.kit.fontStepOf(
                        LocalDensity.current.fontScale,
                    ).isBig
                    val textBlock: @Composable () -> Unit = {
                        KitText(
                            "Шаг " + (step + 1) + " из " + TOUR_STEPS.size,
                            color = Kit.Accent,
                            size = KitType.Caption,
                            weight = FontWeight.Bold,
                        )
                        KitTitle(words.title)
                        KitText(
                            words.text,
                            Modifier.testTag("tour-text"),
                            color = Kit.Text,
                            size = KitType.Body,
                            lineHeight = 20f,
                        )
                    }
                    val action: @Composable () -> Unit = {
                        Column(
                            horizontalAlignment = Alignment.End,
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            KitButton(
                                if (tourIsLast(step)) "Понятно" else "Дальше",
                                Modifier.widthIn(min = 120.dp).testTag("tour-next"),
                            ) { state.tourNext() }
                            // Пропустить только подсказки: учебный пример остаётся открытым.
                            // Выйти из него целиком по-прежнему можно жёлтой полосой «Выйти».
                            if (!tourIsLast(step)) {
                                KitButton(
                                    "Пропустить",
                                    Modifier.testTag("tour-skip"),
                                    secondary = true,
                                    small = true,
                                ) { state.markTipsSeen() }
                            }
                        }
                    }
                    if (sideBySide) {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Column(
                                Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) { textBlock() }
                            action()
                        }
                    } else {
                        Column(
                            Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            textBlock()
                            Box(
                                Modifier.fillMaxWidth().padding(top = 4.dp),
                                contentAlignment = Alignment.CenterEnd,
                            ) { action() }
                        }
                    }
                }
            }
        }
    }
}
