package com.wolfpaw.consigliere.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.wolfpaw.consigliere.res.Res
import com.wolfpaw.consigliere.res.inter_400
import com.wolfpaw.consigliere.res.inter_500
import com.wolfpaw.consigliere.res.inter_600
import com.wolfpaw.consigliere.res.inter_700
import com.wolfpaw.consigliere.res.inter_800
import org.jetbrains.compose.resources.Font

/**
 * Набор элементов по CSS макетов (scratchpad gen/lib.py): размеры в dp = px макета, шрифт Inter, цифры моноширинные.
 * Имена повторяют классы макетов: pill, ibtn, nav, sheet, chip, seg, btn, btn2, card, well, info, warn, ok, op, day…
 */
object C {
    val page = Color(0xFF06080B); val bg = Color(0xFF0D1117); val surface = Color(0xFF161B23); val raised = Color(0xFF1F2530)
    val raised2 = Color(0xFF2A313D); val line = Color(0xFF262D38); val line2 = Color(0xFF353D4A)
    val text = Color(0xFFE6EAF1); val muted = Color(0xFF9AA3B2); val faint = Color(0xFF5A6474); val soft = Color(0xFFC9D2E3)
    val primary = Color(0xFF2A4FC2); val accent = Color(0xFF8FA8FF); val selected = Color(0xFF1C2742)
    val green = Color(0xFF4CC38A); val red = Color(0xFFFF8A8E); val violet = Color(0xFFB59BFF); val spent = Color(0xFF7C93F0)
    val amber = Color(0xFFFFC53D); val orange = Color(0xFFF2913F)
    val bannerBg = Color(0xFF3A2F14); val bannerText = Color(0xFFFFE3A3)
    val warnBg = Color(0xFF2A2216); val warnText = Color(0xFFF5D9A8); val okBg = Color(0xFF14261C); val okText = Color(0xFFBDE8CF)
    val redBg = Color(0xFF2A1C1E); val redBtn = Color(0xFF3A2628); val redText = Color(0xFFE6CFD0)
}

val LocalInter = staticCompositionLocalOf<FontFamily> { FontFamily.Default }

@Composable
fun interFamily(): FontFamily = FontFamily(
    Font(Res.font.inter_400, FontWeight.Normal), Font(Res.font.inter_500, FontWeight.Medium),
    Font(Res.font.inter_600, FontWeight.SemiBold), Font(Res.font.inter_700, FontWeight.Bold),
    Font(Res.font.inter_800, FontWeight.ExtraBold),
)

/** Текст макета: размер в px макета, вес 400…800, цифры одной ширины. */
@Composable
fun T(
    s: String, size: Int = 15, weight: Int = 400, color: Color = C.text, modifier: Modifier = Modifier,
    align: TextAlign? = null, lines: Int = Int.MAX_VALUE, spacing: TextUnit = TextUnit.Unspecified, lineHeight: TextUnit = TextUnit.Unspecified,
) = BasicText(
    s, modifier, maxLines = lines, overflow = if (lines == Int.MAX_VALUE) TextOverflow.Clip else TextOverflow.Ellipsis,
    style = TextStyle(color = color, fontSize = size.sp, fontWeight = FontWeight(weight), fontFamily = LocalInter.current,
        fontFeatureSettings = "tnum", textAlign = align ?: TextAlign.Unspecified, letterSpacing = spacing, lineHeight = lineHeight),
)

@Composable fun Sub(s: String, modifier: Modifier = Modifier, size: Int = 13, color: Color = C.muted) = T(s, size, color = color, modifier = modifier)
@Composable fun Lbl(s: String, modifier: Modifier = Modifier) = T(s, 13, color = C.muted, modifier = modifier)
@Composable fun H1(s: String, modifier: Modifier = Modifier) = T(s, 20, 800, modifier = modifier)
@Composable fun H2(s: String, modifier: Modifier = Modifier) = T(s, 17, 700, modifier = modifier)

// ---------- Иконки ----------

private val iconCache = HashMap<String, androidx.compose.ui.graphics.Path>()

@Composable
fun Ic(name: String, color: Color = C.muted, size: Int = 20, stroke: Float = 2f, modifier: Modifier = Modifier) {
    val path = remember(name) { iconCache.getOrPut(name) { PathParser().parsePathString(ICON_PATHS[name] ?: "").toPath() } }
    Canvas(modifier.size(size.dp)) {
        val k = this.size.width / 24f
        scale(k, k, pivot = Offset.Zero) { drawPath(path, color, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round)) }
    }
}

// ---------- Кнопки ----------

private fun Modifier.tap(onClick: (() -> Unit)?) = if (onClick != null) clickable(onClick = onClick) else this

@Composable
fun Pill(text: String, icon: String? = null, bg: Color = C.raised, fg: Color = C.text, height: Int = 36, iconColor: Color = fg, onClick: (() -> Unit)? = null) {
    Row(Modifier.height(height.dp).clip(RoundedCornerShape((height / 2).dp)).background(bg).tap(onClick).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (icon != null) Ic(icon, iconColor, 16, if (bg == C.primary) 2.6f else 2f)
        T(text, 13, 600, fg, lines = 1)
    }
}

@Composable
fun IBtn(icon: String, size: Int = 40, iconSize: Int = 18, color: Color = C.text, bg: Color = C.raised, stroke: Float = 2f, onClick: (() -> Unit)? = null) {
    Box(Modifier.size(size.dp).clip(CircleShape).background(bg).tap(onClick), contentAlignment = Alignment.Center) { Ic(icon, color, iconSize, stroke) }
}

@Composable
fun PlusBtn(onClick: (() -> Unit)? = null) = IBtn("plus", 30, 16, C.accent, stroke = 2.4f, onClick = onClick)

@Composable
fun Btn(text: String, enabled: Boolean = true, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(16.dp)).background(if (enabled) C.primary else C.raised)
        .clickable(enabled = enabled, onClick = onClick), contentAlignment = Alignment.Center) {
        T(text, 17, 700, if (enabled) Color.White else C.faint)
    }
}

@Composable
fun RowScope.Btn2(text: String, icon: String? = null, red: Boolean = false, bg: Color = C.raised, height: Int = 48, size: Int = 15, onClick: (() -> Unit)? = null) {
    Row(Modifier.weight(1f).height(height.dp).clip(RoundedCornerShape(14.dp)).background(bg).tap(onClick),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) Ic(icon, C.accent, 18)
        T(text, size, 600, if (red) C.red else C.text, lines = 1)
    }
}

@Composable
fun Chip(text: String, on: Boolean, modifier: Modifier = Modifier, icon: String? = null, iconColor: Color = C.muted, pad: Int = 14, onClick: () -> Unit) {
    Row(modifier.height(40.dp).clip(RoundedCornerShape(20.dp)).background(if (on) C.primary else C.raised).clickable(onClick = onClick).padding(horizontal = pad.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)) {
        if (icon != null) Ic(icon, if (on) Color.White else iconColor, 16)
        T(text, 14, if (on) 700 else 400, if (on) Color.White else C.text, lines = 1)
    }
}

@Composable
fun Seg(options: List<String>, sel: Int, onPick: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(C.raised).padding(3.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        options.forEachIndexed { i, o ->
            Box(Modifier.weight(1f).height(38.dp).clip(RoundedCornerShape(10.dp)).background(if (i == sel) C.primary else Color.Transparent).clickable { onPick(i) },
                contentAlignment = Alignment.Center) { T(o, 14, if (i == sel) 700 else 400, if (i == sel) Color.White else C.muted, lines = 1) }
        }
    }
}

@Composable
fun Toggle(on: Boolean, onClick: () -> Unit) {
    Box(Modifier.size(46.dp, 28.dp).clip(RoundedCornerShape(14.dp)).background(if (on) C.primary else C.line2).clickable(onClick = onClick).padding(3.dp),
        contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart) {
        Box(Modifier.size(22.dp).clip(CircleShape).background(if (on) Color.White else C.muted))
    }
}

@Composable
fun Tag(text: String, color: Color, bg: Color) = T(text, 11, 700, color, Modifier.clip(RoundedCornerShape(8.dp)).background(bg).padding(horizontal = 8.dp, vertical = 2.dp), lines = 1)

// ---------- Блоки ----------

@Composable
fun CardBox(modifier: Modifier = Modifier, bg: Color = C.surface, gap: Int = 8, padV: Int = 12, padH: Int = 14, radius: Int = 20, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) =
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(radius.dp)).background(bg).tap(onClick).padding(horizontal = padH.dp, vertical = padV.dp),
        verticalArrangement = Arrangement.spacedBy(gap.dp), content = content)

@Composable
fun Well(modifier: Modifier = Modifier, gap: Int = 8, content: @Composable ColumnScope.() -> Unit) = CardBox(modifier, C.bg, gap, radius = 16, content = content)

@Composable
fun InfoBox(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) = CardBox(modifier, C.selected, 6, radius = 16, content = content)

@Composable
fun Note(text: String, kind: String = "warn", icon: String = if (kind == "ok") "check" else if (kind == "warn") "warn" else "info") {
    val (bg, fg, ic) = when (kind) { "ok" -> Triple(C.okBg, C.okText, C.green); "info" -> Triple(C.selected, C.soft, C.accent); else -> Triple(C.warnBg, C.warnText, C.amber) }
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(bg).padding(horizontal = 12.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Ic(icon, ic, 16); T(text, 13, color = fg, modifier = Modifier.weight(1f))
    }
}

/** Строка операции: круглая иконка, название, подпись, сумма. */
@Composable
fun OpRow(icon: String, color: Color, bg: Color, title: String, amount: String, sub: String = "", amtColor: Color = C.text, planned: Boolean = false, onClick: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().heightIn(min = 46.dp).tap(onClick).then(if (planned) Modifier.alpha75() else Modifier),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(32.dp).clip(CircleShape).background(bg), contentAlignment = Alignment.Center) { Ic(icon, color, 16) }
        Column(Modifier.weight(1f)) {
            T(title, 15, lines = 1)
            if (sub.isNotEmpty()) T(sub, 12, color = C.muted, lines = 1)
        }
        T(amount, 15, 600, amtColor, lines = 1)
    }
}

private fun Modifier.alpha75() = this.alpha(0.75f)

@Composable
fun DayHeader(label: String, plus: Boolean = true, onPlus: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(top = 4.dp).height(30.dp), verticalAlignment = Alignment.CenterVertically) {
        T(label, 12, 700, C.muted, Modifier.weight(1f), spacing = 0.04.em)
        if (plus) PlusBtn(onPlus)
    }
}

@Composable
fun TodayLine(label: String) {
    Row(Modifier.fillMaxWidth().height(30.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        T(label, 12, 800, C.accent, spacing = 0.06.em)
        Box(Modifier.weight(1f).height(2.dp).clip(RoundedCornerShape(1.dp)).background(C.accent))
    }
}

/** Таблица «название — сумма»; [total] — последняя строка итогом с чертой. */
@Composable
fun Kv(rows: List<Pair<String, String>>, total: Boolean = false, colors: Map<Int, Color> = emptyMap()) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        rows.forEachIndexed { i, (k, v) ->
            val tot = total && i == rows.lastIndex
            if (tot) Box(Modifier.fillMaxWidth().height(1.dp).background(C.line))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                T(k, if (tot) 15 else 14, if (tot) 800 else 400, modifier = Modifier.weight(1f))
                T(v, if (tot) 15 else 14, if (tot) 800 else 700, colors[i] ?: C.text)
            }
        }
    }
}

@Composable
fun Dot(color: Color, size: Int = 10) = Box(Modifier.size(size.dp).clip(CircleShape).background(color))

@Composable
fun Bar(fraction: Float, color: Color = C.spent, height: Int = 8, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(height.dp).clip(RoundedCornerShape((height / 2).dp)).background(C.line)) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).fillMaxHeight().background(color))
    }
}

/** Пункт списка с разделителем (класс li). */
@Composable
fun Li(minHeight: Int = 56, divider: Boolean = true, onClick: (() -> Unit)? = null, content: @Composable RowScope.() -> Unit) {
    Column {
        Row(Modifier.fillMaxWidth().heightIn(min = minHeight.dp).tap(onClick).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp), content = content)
        if (divider) Box(Modifier.fillMaxWidth().height(1.dp).background(C.line))
    }
}

@Composable
fun Prog(n: Int, done: Int) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        repeat(n) { Box(Modifier.weight(1f).height(6.dp).clip(RoundedCornerShape(3.dp)).background(if (it < done) C.accent else C.line)) }
    }
}

/** Выпадающий выбор (класс drop) с подписью. */
@Composable
fun Drop(label: String?, value: String, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    Column(modifier) {
        if (label != null) { Lbl(label); Spacer(Modifier.height(6.dp)) }
        Row(Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(12.dp)).background(C.raised).tap(onClick).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            T(value, 14, modifier = Modifier.weight(1f), lines = 1); Ic("chevd", C.muted, 16)
        }
    }
}

/** Только для снимков: все выпадающие списки и календарь месяцев сразу раскрыты. */
val LocalPickersOpen = compositionLocalOf { false }

/**
 * Выпадающий список: поле с текущим значением, по нажатию под ним раскрывается список вариантов (без отдельного листа).
 * [sel] = -1 — ничего не выбрано.
 */
@Composable
fun Dropdown(label: String?, options: List<String>, sel: Int, modifier: Modifier = Modifier, placeholder: String = "Выбрать", onPick: (Int) -> Unit) {
    val open0 = LocalPickersOpen.current
    var open by remember { mutableStateOf(open0) }
    Column(modifier) {
        if (label != null) { Lbl(label); Spacer(Modifier.height(6.dp)) }
        Row(Modifier.fillMaxWidth().height(46.dp).clip(RoundedCornerShape(12.dp)).background(C.raised)
            .border(if (open) 2.dp else 0.dp, if (open) C.accent else Color.Transparent, RoundedCornerShape(12.dp)).clickable { open = !open }.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            T(options.getOrNull(sel) ?: placeholder, 15, modifier = Modifier.weight(1f), color = if (sel in options.indices) C.text else C.muted, lines = 1)
            Ic(if (open) "chevu" else "chevd", C.muted, 16)
        }
        if (open) {
            Spacer(Modifier.height(4.dp))
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(C.raised)) {
                options.forEachIndexed { i, o ->
                    Row(Modifier.fillMaxWidth().height(42.dp).clickable { open = false; onPick(i) }.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        T(o, 15, if (i == sel) 700 else 400, if (i == sel) C.accent else C.text, Modifier.weight(1f), lines = 1)
                        if (i == sel) Ic("check", C.accent, 16)
                    }
                }
            }
        }
    }
}

/** Сдвиг пальца влево-вправо листает месяцы: вправо — назад, влево — вперёд. */
@Composable
fun Modifier.swipeMonths(onPrev: () -> Unit, onNext: () -> Unit): Modifier {
    val prev by rememberUpdatedState(onPrev)
    val next by rememberUpdatedState(onNext)
    return pointerInput(Unit) {
        var dx = 0f
        detectHorizontalDragGestures(onDragStart = { dx = 0f }, onDragEnd = {
            val limit = 72.dp.toPx()
            if (dx > limit) prev() else if (dx < -limit) next()
        }) { _, d -> dx += d }
    }
}

/** Тонкая стрелка «‹» или «›» у края блока; нажимается как кнопка. */
@Composable
fun EdgeArrow(icon: String, enabled: Boolean, onClick: () -> Unit) {
    Box(Modifier.size(40.dp, 48.dp).then(if (enabled) Modifier.clickable(onClick = onClick) else Modifier), contentAlignment = Alignment.Center) {
        Ic(icon, if (enabled) C.muted else C.line2, 20, stroke = 1.5f)
    }
}

/** Блок выбора месяца: по краям тонкие «‹ ›», посередине название; листается и нажатием, и свайпом. */
@Composable
fun MonthBlock(canPrev: Boolean, canNext: Boolean, onPrev: () -> Unit, onNext: () -> Unit, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Row(modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(16.dp)).background(C.surface)
        .swipeMonths({ if (canPrev) onPrev() }, { if (canNext) onNext() }), verticalAlignment = Alignment.CenterVertically) {
        EdgeArrow("back", canPrev, onPrev)
        Column(Modifier.weight(1f).padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally, content = content)
        EdgeArrow("chev", canNext, onNext)
    }
}

/** Заголовок экрана (класс hdr). */
@Composable
fun Hdr(title: String, back: (() -> Unit)? = null, right: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(start = if (back != null) 12.dp else 16.dp, end = 12.dp, top = 14.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (back != null) IBtn("back", onClick = back)
        T(title, 22, 800, modifier = Modifier.weight(1f), lines = 1)
        right()
    }
}

/** Экран со скроллом (класс body): отступ 12, промежуток [gap]. */
@Composable
fun ColumnScope.Body(gap: Int = 10, content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp).padding(bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(gap.dp), content = content)

// ---------- Листы и диалоги ----------

/**
 * Системная кнопка «Назад» (Android): закрывает верхний открытый лист, диалог или экран, а не всё приложение.
 * Последний зарегистрированный обработчик — верхний.
 */
object BackStack { val handlers = mutableStateListOf<() -> Unit>() }

@Composable
fun OnBack(enabled: Boolean = true, onBack: () -> Unit) {
    val cur by rememberUpdatedState(onBack)
    DisposableEffect(enabled) {
        val h: () -> Unit = { cur() }
        if (enabled) BackStack.handlers.add(h)
        onDispose { BackStack.handlers.remove(h) }
    }
}

/**
 * Лист — отдельная страница на весь экран со стрелкой «назад» (отзыв Виталия 13 ноября: окна поверх экрана
 * некрасивы). Содержимое прокручивается; Spacer(weight) в содержимом прижимает кнопку к низу экрана.
 * [height] оставлен для совместимости вызовов и больше не влияет на вид.
 */
@Composable
fun Sheet(onClose: () -> Unit, gap: Int = 12, height: Int? = null, content: @Composable ColumnScope.() -> Unit) {
    OnBack(onBack = onClose)
    Column(Modifier.fillMaxSize().background(C.bg).clickable(remember { MutableInteractionSource() }, null) {}
        .windowInsetsPadding(WindowInsets.safeDrawing).imePadding()) {
        Row(Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IBtn("back", 44, 20, C.text, onClick = onClose)
        }
        BoxWithConstraints(Modifier.weight(1f)) {
            val h = maxHeight
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                Column(Modifier.fillMaxWidth().heightIn(min = h).padding(start = 16.dp, end = 16.dp, top = 0.dp, bottom = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(gap.dp), content = content)
            }
        }
    }
}

@Composable
fun Dialog(onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    OnBack(onBack = onClose)
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().background(Color(0xB8030508)).clickable(remember { MutableInteractionSource() }, null, onClick = onClose))
        Column(Modifier.align(Alignment.Center).padding(horizontal = 24.dp).fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(C.raised)
            .clickable(remember { MutableInteractionSource() }, null) {}.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
    }
}

/** Нижняя навигация (класс nav). */
@Composable
fun NavBar(active: Int, onPick: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth().background(C.surface)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(C.line))
        Row(Modifier.fillMaxWidth().height(67.dp)) {
            listOf("now" to "Сейчас", "plan" to "План", "goal" to "Цели").forEachIndexed { i, (ic, t) ->
                val col = if (i == active) C.accent else C.muted
                Column(Modifier.weight(1f).fillMaxHeight().clickable { onPick(i) }, horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically)) {
                    Ic(ic, col, 24); T(t, 12, if (i == active) 700 else 400, col)
                }
            }
        }
    }
}

/** «Мои данные» в шапке. */
@Composable
/** «Мои данные» — круглая кнопка с человеком в заголовке (замечание 1.07: вместо плашки с текстом). */
fun DataBtn(onClick: () -> Unit) = IBtn("user", 40, 20, C.text, onClick = onClick)

/**
 * Скрытые суммы (режим «на людях»): все суммы на экране заменяются точками. Включается значком глаза в заголовке
 * «Сейчас»; если в настройках включено «Скрывать суммы при открытии», приложение открывается со скрытыми суммами.
 */
object Privacy { var hidden by mutableStateOf(false) }

/** Деньги: «12 400», «−1 300», «+16 961»; в режиме скрытых сумм — «•••». */
fun money(k: Long, sign: Boolean = false): String =
    if (Privacy.hidden) "•••" else (if (sign && k > 0) "+" else "") + com.wolfpaw.consigliere.core.fmtRub(k)

@Composable
fun Divider() = Box(Modifier.fillMaxWidth().height(1.dp).background(C.line))

fun Modifier.borderRound(width: Dp, color: Color, radius: Int) = this.border(width, color, RoundedCornerShape(radius.dp))
