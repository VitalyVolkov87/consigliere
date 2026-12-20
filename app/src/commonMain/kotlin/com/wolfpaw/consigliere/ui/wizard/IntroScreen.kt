package com.wolfpaw.consigliere.ui.wizard

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.wolfpaw.consigliere.ui.FileTransfer
import com.wolfpaw.consigliere.ui.kit.BrandMark
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.accessibleClick
import com.wolfpaw.consigliere.ui.kit.KitButton
import com.wolfpaw.consigliere.ui.kit.KitCard
import com.wolfpaw.consigliere.ui.kit.KitIcon
import com.wolfpaw.consigliere.ui.kit.KitIconView
import com.wolfpaw.consigliere.ui.kit.KitQuietButton
import com.wolfpaw.consigliere.ui.kit.KitText
import com.wolfpaw.consigliere.ui.kit.KitType

/**
 * Знакомство 1.01-1.05 по макету владельца (`s1-p01` и страницы 2-5, решение 28.11, `B-77`).
 *
 * Первая страница: знак приложения в круге, четыре чипа одной строкой, обещание и три действия.
 * Дальше четыре объяснения, у каждого свой рисунок: листок зарплаты, ровные месяцы, досрочка
 * по кредитам, дорога целей. Все числа рисунков выдуманы и подписаны словом «Учебный пример».
 *
 * Экран ничего не знает о профиле и о состоянии приложения: на входе только решения.
 * [onDemo] открывает учебный пример, [onStart] уводит к своим данным и в мастер. Поэтому знакомство
 * можно показать на любом профиле и в тесте, не собирая состояние целиком. Содержание и подписи
 * лежат в `IntroContent.kt`, здесь только вид: кегль, цвет и отступы берутся из кита.
 *
 * [hasDraft] значит, что мастер уже начинали и черновик прочитан из файла: тогда главная кнопка
 * это «Продолжить», и она открывает тот же шаг с теми же значениями.
 *
 * Всё содержимое выше кнопок прокручивается: при системном шрифте 2,0 длинный текст и рисунок
 * не обрезаются, а листаются. На узком или низком экране и при крупном шрифте
 * ([introOneScroll]) одной прокруткой идёт весь экран в порядке [introCompactOrder]: сначала
 * заголовок и обещание, потом две строки смысла, потом компактный знак, в конце действия (`B-185`).
 * На обычном экране остаётся раскладка макета: знак и чипы сверху, текст над кнопками.
 */
@Composable
fun IntroScreen(
    onDemo: () -> Unit,
    onStart: () -> Unit,
    hasDraft: Boolean = false,
    onContinue: () -> Unit = onStart,
    /** Загрузка готового профиля из файла до мастера; null значит платформа не умеет выбирать файл. */
    onImport: (() -> Unit)? = null,
) {
    var page by remember { mutableStateOf(0) }
    val copyScroll = rememberScrollState()

    // Новая страница всегда начинается сверху, иначе человек попадает в середину чужого текста.
    LaunchedEffect(page) {
        copyScroll.scrollTo(0)
    }

    val go: (IntroGo) -> Unit = { target ->
        when (target) {
            IntroGo.NEXT -> page = (page + 1).coerceAtMost(INTRO_PAGES - 1)
            IntroGo.HELP -> page = 1
            IntroGo.DEMO -> onDemo()
            IntroGo.OWN -> onStart()
            IntroGo.CONTINUE -> onContinue()
        }
    }

    var dragX by remember { mutableStateOf(0f) }
    val swipeThreshold = with(LocalDensity.current) { 64.dp.toPx() }
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(Kit.Bg)
            // Свайп влево и вправо листает страницы. Точки остаются вторым способом.
            .pointerInput(page) {
                detectHorizontalDragGestures(
                    onDragStart = { dragX = 0f },
                    onHorizontalDrag = { change, amount ->
                        dragX += amount
                        change.consume()
                    },
                    onDragEnd = {
                        if (dragX <= -swipeThreshold) {
                            page = (page + 1).coerceAtMost(INTRO_PAGES - 1)
                        } else if (dragX >= swipeThreshold) {
                            page = (page - 1).coerceAtLeast(0)
                        }
                        dragX = 0f
                    },
                    onDragCancel = { dragX = 0f },
                )
            },
    ) {
        // Узкий или низкий экран и крупный шрифт идут одной прокруткой: на 320 dp свободного места
        // на раскладку макета нет, и знак вместе с чипами не встаёт рядом с текстом.
        val oneScroll = introOneScroll(
            maxWidth.value.toInt(),
            maxHeight.value.toInt(),
            LocalDensity.current.fontScale,
        )
        Column(Modifier.fillMaxSize()) {
            if (oneScroll) {
                // Заголовок и обещание стоят первыми: их читают в первом кадре. Дальше смысл, знак
                // и действия идут в том же потоке и достаются прокруткой.
                Column(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(copyScroll),
                    verticalArrangement = Arrangement.spacedBy(Kit.BlockGap),
                ) {
                    introCompactOrder(page).forEach { block ->
                        when (block) {
                            IntroBlock.COPY -> Column(
                                Modifier.padding(
                                    start = Kit.ScreenPad,
                                    top = Kit.ScreenPad,
                                    end = Kit.ScreenPad,
                                ),
                            ) {
                                IntroCopyBlock(introPageCopy(page))
                            }

                            IntroBlock.MEANING -> IntroChips(Modifier.padding(horizontal = Kit.ScreenPad))

                            IntroBlock.MARK -> IntroMark(
                                INTRO_MARK_COMPACT_DP.dp,
                                Modifier.padding(horizontal = Kit.ScreenPad),
                            )

                            IntroBlock.PICTURE -> Column(Modifier.padding(horizontal = Kit.ScreenPad)) {
                                IntroPicture(page)
                            }

                            IntroBlock.ACTIONS -> IntroFooter(page, hasDraft, { page = it }, go, onImport = onImport)
                        }
                    }
                }
            } else {
                // Рисунок получает одно место на всех страницах, поэтому при свайпе не прыгает
                // ни он, ни текст. Текст стоит по центру между низом рисунка и точками.
                val fontScale = LocalDensity.current.fontScale.coerceIn(1f, 1.25f)
                val artHeight = (INTRO_ART_HEIGHT_DP * fontScale).dp
                val copyMinHeight = (INTRO_COPY_MIN_HEIGHT_DP * fontScale).dp
                Column(Modifier.weight(1f).fillMaxWidth()) {
                    Spacer(Modifier.weight(0.55f))
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(artHeight)
                            .padding(horizontal = Kit.ScreenPad),
                        contentAlignment = Alignment.Center,
                    ) {
                        IntroPicture(page, Modifier.fillMaxSize())
                    }
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        // Низ текста доходит до центра точек, а не до верха их касания:
                        // только тогда текст стоит посередине между рисунком и точками.
                        Box(
                            Modifier
                                .fillMaxSize()
                                .padding(horizontal = Kit.ScreenPad)
                                .padding(bottom = Kit.Touch / 2),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = copyMinHeight)
                                    .verticalScroll(copyScroll),
                            ) {
                                IntroCopyBlock(introPageCopy(page))
                            }
                        }
                        IntroDots(
                            page,
                            { page = it },
                            Modifier.align(Alignment.BottomCenter).padding(horizontal = Kit.ScreenPad),
                        )
                    }
                }
            }

            // Действия стоят внизу экрана, а не сразу под текстом: на большом экране между ними
            // была пустая полоса в половину экрана. На низком экране они в общем потоке.
            if (!oneScroll) IntroFooter(page, hasDraft, { page = it }, go, withDots = false, onImport = onImport)
        }
    }
}

/** Рисунок страницы: знак с чипами или мини-карточка. На низком экране знак и чипы стоят отдельно. */
@Composable
private fun IntroPicture(page: Int, modifier: Modifier = Modifier) {
    Box(modifier, contentAlignment = Alignment.Center) {
        if (page == 0) {
            IntroMarkAndChips(INTRO_MARK_FULL_DP.dp)
        } else {
            introArt(page)?.let { art -> IntroArtCard(art, Modifier.fillMaxSize()) }
        }
    }
}

/** Знак приложения по центру своей полосы. Личных сумм здесь нет. */
@Composable
private fun IntroMark(size: Dp, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        BrandMark(size = size)
    }
}

/** Знак приложения в круге и четыре чипа одной строкой. Личных сумм здесь нет. */
@Composable
private fun IntroMarkAndChips(markSize: Dp) {
    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Kit.BlockGap),
    ) {
        BrandMark(size = markSize)
        IntroChips()
    }
}

/** Четыре чипа «что попадает в один план»: две строки при крупном шрифте, а не обрезка. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun IntroChips(modifier: Modifier = Modifier) {
    FlowRow(
        modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        introChips.forEach { chip ->
            Row(
                Modifier
                    .background(Kit.Surface, RoundedCornerShape(Kit.RadiusChip))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                KitIconView(chip.icon, tintColor(chip.tint), 14.dp)
                KitText(chip.title, size = KitType.Small, color = Kit.Text)
            }
        }
    }
}

/** Надстрочная строка, заголовок, текст и тихое пояснение. */
@Composable
private fun IntroCopyBlock(copy: IntroCopy) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        KitText(copy.kicker, color = Kit.Accent, size = KitType.Caption, weight = FontWeight.Bold)
        KitText(copy.title, size = KitType.Big, weight = FontWeight.Bold, lineHeight = 28f)
        KitText(copy.text, color = Kit.Soft, size = KitType.Emphasis, lineHeight = 21f)
        if (copy.note != null) {
            KitText(copy.note, color = Kit.Muted, size = KitType.Label, lineHeight = KitType.NoteLine)
        }
    }
}

/** Мини-карточка страницы: рисунок, оговорка и слово «Учебный пример» под ним. */
@Composable
private fun IntroArtCard(art: IntroArt, modifier: Modifier = Modifier) {
    KitCard(
        modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
    ) {
        when (art.kind) {
            IntroArtKind.SHEET -> SheetArt(art)
            IntroArtKind.BARS -> BarsArt(art)
            IntroArtKind.PREPAY -> PrepayArt(art)
            IntroArtKind.ROAD -> RoadArt(art)
            IntroArtKind.POINTS -> PointsArt(art)
        }
        if (art.note != null) {
            KitText(
                art.note,
                color = if (art.noteWarn) Kit.Warn else Kit.Muted,
                size = KitType.Small,
                lineHeight = 17f,
            )
        }
        // Цифры примера не деньги профиля: подпись стоит на каждой странице с рисунком.
        if (art.showExample) KitText(INTRO_EXAMPLE, color = Kit.Faint, size = KitType.Caption)
    }
}

/** Листок зарплаты: шапка со сроком, строки расчёта, черта и итог. */
@Composable
private fun SheetArt(art: IntroArt) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        KitText(art.head, Modifier.weight(1f), size = KitType.Label, lineHeight = 17f)
        if (art.badge != null) {
            KitText(
                art.badge,
                Modifier
                    .background(Kit.TipsBg, RoundedCornerShape(Kit.RadiusChip))
                    .padding(horizontal = 7.dp, vertical = 3.dp),
                color = Kit.TipsText,
                size = KitType.Small,
                weight = FontWeight.Medium,
            )
        }
    }
    art.lines.forEach { line ->
        if (line.rule) Box(Modifier.fillMaxWidth().height(1.dp).background(Kit.Line))
        ArtRow(line)
    }
}

/** Столбики дохода по месяцам и линия «на жизнь ровно». Ширина столбиков одна и та же. */
@Composable
private fun BarsArt(art: IntroArt) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        KitText(art.head, color = Kit.Muted, size = KitType.Caption)
        if (art.badge != null) {
            KitText(art.badge, color = Kit.Text, size = KitType.Caption, weight = FontWeight.Medium)
        }
    }
    Box(Modifier.fillMaxWidth().height(72.dp)) {
        Row(
            Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            art.bars.forEachIndexed { i, h ->
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight(h)
                        .background(
                            if (i == art.barLabelIndex) Kit.Warn else Kit.Green.copy(alpha = 0.55f),
                            RoundedCornerShape(Kit.RadiusTick),
                        ),
                )
            }
        }
        // Линия идёт по столбикам: видно, что сумма на жизнь в узком месяце не проседает.
        Box(
            Modifier
                .fillMaxWidth()
                .height(2.dp)
                .align(Alignment.CenterStart)
                .background(Kit.Text.copy(alpha = 0.85f)),
        )
    }
    if (art.barLabel != null) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            art.bars.indices.forEach { i ->
                // Подпись месяца шире своего столбика: она выходит за него по центру,
                // иначе «январь» рвётся на «янва» и «рь». Столбики при этом одной ширины.
                Box(
                    Modifier
                        .weight(1f)
                        .wrapContentWidth(unbounded = true, align = Alignment.CenterHorizontally),
                ) {
                    if (i == art.barLabelIndex) {
                        KitText(art.barLabel, color = Kit.Warn, size = KitType.Caption)
                    }
                }
            }
        }
    }
}

/** Полосы «без досрочки» и «с досрочкой» и числа под ними. */
@Composable
private fun PrepayArt(art: IntroArt) {
    art.barNames.forEachIndexed { i, name ->
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            KitText(name, color = Kit.Muted, size = KitType.Small)
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(10.dp)
                    .background(Kit.SurfaceHigh, RoundedCornerShape(Kit.RadiusTick)),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(art.bars[i])
                        .fillMaxHeight()
                        .background(
                            if (i == 0) Kit.Faint else Kit.Green,
                            RoundedCornerShape(Kit.RadiusTick),
                        ),
                )
            }
        }
    }
    art.lines.forEach { line ->
        if (line.rule) Box(Modifier.fillMaxWidth().height(1.dp).background(Kit.Line))
        ArtRow(line)
    }
}

/** Дорога целей: значок, что случится, когда. */
@Composable
private fun RoadArt(art: IntroArt) {
    art.lines.forEach { line ->
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            KitIconView(line.icon ?: KitIcon.DOT, tintColor(line.tint), 18.dp)
            KitText(line.label, Modifier.weight(1f), size = KitType.Body, lineHeight = 19f)
            KitText(
                introLineText(line),
                color = Kit.Text,
                size = KitType.Body,
                weight = FontWeight.Medium,
                align = TextAlign.End,
                maxLines = 2,
            )
        }
    }
}

/** Три утверждения со значком: страница «Минимум ручного ввода». Сумм здесь нет. */
@Composable
private fun PointsArt(art: IntroArt) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Kit.BlockGap)) {
        art.points.forEach { point ->
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top,
            ) {
                KitIconView(point.icon, tintColor(point.tint), 20.dp)
                KitText(point.text, Modifier.weight(1f), size = KitType.Label, lineHeight = 20f)
            }
        }
    }
}

/** Строка рисунка: подпись слева, значение справа. Значение переносится, подпись занимает остаток. */
@Composable
private fun ArtRow(line: IntroLine) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        KitText(line.label, Modifier.weight(1f), color = Kit.Muted, size = KitType.Label, lineHeight = 17f)
        KitText(
            introLineText(line),
            color = tintColor(line.tint),
            size = if (line.strong) KitType.Title else KitType.Body,
            weight = if (line.strong) FontWeight.Bold else FontWeight.Medium,
            align = TextAlign.End,
            maxLines = 2,
        )
    }
}

/** Низ страницы: точки, полная формулировка над кнопкой, главная кнопка и вторичные в ряд. */
@Composable
private fun IntroFooter(
    page: Int,
    hasDraft: Boolean,
    onPage: (Int) -> Unit,
    onPrimary: (IntroGo) -> Unit,
    withDots: Boolean = true,
    /** Загрузка готового профиля до мастера: человеку с файлом не нужно проходить знакомство заново. */
    onImport: (() -> Unit)? = null,
) {
    val actions = introActions(page, hasDraft)
    Column(
        Modifier.padding(horizontal = Kit.ScreenPad, vertical = Kit.ScreenPad),
        verticalArrangement = Arrangement.spacedBy(Kit.BlockGap),
    ) {
        if (withDots) IntroDots(page, onPage)
        KitButton(
            actions.primary.label,
            fullWidth = true,
            icon = actions.primary.icon,
            description = actions.primary.talk,
        ) { onPrimary(actions.primary.go) }
        // Вторичные стоят строкой по своей ширине: там, где слова не влезают (узкий экран,
        // шрифт 1,5 и выше), вторая кнопка переходит на следующую строку, а не теряет слово.
        if (actions.secondary.size == 1) {
            val action = actions.secondary.first()
            KitButton(
                action.label,
                fullWidth = true,
                secondary = true,
                icon = action.icon,
                description = action.talk,
            ) { onPrimary(action.go) }
        } else {
            // Две нижние кнопки делят ширину поровну и вместе дают ширину верхней
            // (слова владельца 04.12: «кнопки не выровнены друг с другом по ширине»).
            Row(
                Modifier.fillMaxWidth().height(IntrinsicSize.Max),
                horizontalArrangement = Arrangement.spacedBy(Kit.BlockGap),
            ) {
                actions.secondary.forEach { action ->
                    // Ячейка задаёт ширину, кнопка внутри заполняет её целиком:
                    // иначе фон кнопки сжимался по тексту, и «Учебный пример» был шире «К своим».
                    Box(Modifier.weight(1f).fillMaxHeight()) {
                        KitButton(
                            action.label,
                            modifier = Modifier.fillMaxHeight(),
                            secondary = true,
                            fullWidth = true,
                            icon = action.icon,
                            description = action.talk,
                            fillHeight = true,
                        ) { onPrimary(action.go) }
                    }
                }
            }
        }
        if (onImport != null) {
            KitQuietButton(
                "У меня уже есть файл профиля",
                Modifier.fillMaxWidth().testTag("intro-import"),
                description = "Загрузить готовый профиль из файла, не проходя мастер",
            ) { onImport() }
            // Сообщение забирается и очищается: иначе оно всплывало здесь после чужого действия (`B-493`).
            remember { FileTransfer.takeMessage() }?.takeIf { it.isNotBlank() }?.let { message ->
                KitText(message, color = Kit.Muted, size = KitType.Label)
            }
        }
        IntroPrivacyLine()
    }
}

/**
 * Точки страниц: текущая длинная. Каждая точка это кнопка перехода на свою страницу,
 * поэтому объяснения можно листать в обе стороны, а не только вперёд.
 */
@Composable
private fun IntroDots(page: Int, onPage: (Int) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .semantics { contentDescription = "Страница ${page + 1} из $INTRO_PAGES" },
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(INTRO_PAGES) { i ->
            val on = i == page
            Box(
                Modifier
                    .size(Kit.Touch)
                    .accessibleClick({ onPage(i) }, "Страница ${i + 1} из $INTRO_PAGES")
                    .testTag("intro-page-" + (i + 1)),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .width(if (on) 22.dp else 6.dp)
                        .height(6.dp)
                        .background(if (on) Kit.Accent else Kit.Faint, CircleShape),
                )
            }
        }
    }
}

/** Приватность одной строкой: показана на экране один раз, внизу (требования, п.7). */
@Composable
private fun IntroPrivacyLine() {
    Row(
        Modifier
            .fillMaxWidth()
            .testTag("intro-privacy"),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        KitIconView(KitIcon.EYE_OFF, Kit.Muted, 14.dp, modifier = Modifier.padding(end = 6.dp))
        KitText(
            "Работает без интернета, данные лежат на телефоне",
            color = Kit.Muted,
            size = KitType.Small,
            lineHeight = 16f,
            align = TextAlign.Center,
        )
    }
}

/** Цвет плитки и строки по смыслу: кит держит числа, экран только называет смысл. */
private fun tintColor(tint: IntroTint): Color = when (tint) {
    IntroTint.PLAIN -> Kit.Text
    IntroTint.GREEN -> Kit.Green
    IntroTint.ACCENT -> Kit.Accent
    IntroTint.WARN -> Kit.Warn
    IntroTint.VIOLET -> Kit.Violet
}
