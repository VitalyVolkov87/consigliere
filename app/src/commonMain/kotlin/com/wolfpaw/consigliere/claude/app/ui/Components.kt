package com.wolfpaw.consigliere.claude.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wolfpaw.consigliere.claude.app.LocalPalette
import com.wolfpaw.consigliere.claude.app.Palette
import com.wolfpaw.consigliere.claude.app.dmy
import com.wolfpaw.consigliere.claude.app.parseDmy
import com.wolfpaw.consigliere.claude.core.Date

val pal: Palette @Composable get() = LocalPalette.current

/* ───────── текст ───────── */

@Composable
fun Title(text: String, modifier: Modifier = Modifier, size: Int = 15) =
    Text(text, modifier, fontSize = size.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)

@Composable
fun Muted(text: String, modifier: Modifier = Modifier, size: Int = 13, color: Color = Color.Unspecified) =
    Text(text, modifier, fontSize = size.sp, lineHeight = (size + 5).sp, color = if (color == Color.Unspecified) pal.muted else color)

@Composable
fun Big(text: String, size: Int = 30, color: Color = Color.Unspecified, modifier: Modifier = Modifier) =
    Text(text, modifier, fontSize = size.sp, lineHeight = (size + 6).sp, fontWeight = FontWeight.Bold,
        color = if (color == Color.Unspecified) MaterialTheme.colorScheme.onSurface else color)

/** Строка «подпись — значение». */
@Composable
fun Line(label: String, value: String, bold: Boolean = false, valueColor: Color = Color.Unspecified, sub: String? = null, onClick: (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).heightIn(min = 26.dp).padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, fontSize = 14.sp, color = if (bold) MaterialTheme.colorScheme.onSurface else pal.muted,
                fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal)
            if (sub != null) Text(sub, fontSize = 12.sp, color = pal.muted)
        }
        Text(value, fontSize = 14.sp, fontWeight = if (bold) FontWeight.Bold else FontWeight.SemiBold, textAlign = TextAlign.End,
            color = if (valueColor == Color.Unspecified) MaterialTheme.colorScheme.onSurface else valueColor)
    }
}

/** Заголовок группы с действием справа. */
@Composable
fun SectionLabel(text: String, action: String? = null, onAction: () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(top = 10.dp, start = 4.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = pal.muted)
        if (action != null) Text(action, Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onAction).padding(horizontal = 6.dp, vertical = 4.dp),
            fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
    }
}

/* ───────── контейнеры ───────── */

@Composable
fun CardBox(
    modifier: Modifier = Modifier,
    padding: Int = 16,
    bg: Color = Color.Unspecified,
    border: Color? = null,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        shape = RoundedCornerShape(18.dp),
        color = if (bg == Color.Unspecified) MaterialTheme.colorScheme.surface else bg,
        border = border?.let { BorderStroke(1.5.dp, it) },
    ) {
        Column(Modifier.padding(padding.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

/** Экран с прокруткой и полями по краям. */
@Composable
fun ScreenColumn(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp).padding(top = 4.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        content = content,
    )
}

/** Шапка вложенного экрана: назад и заголовок. */
@Composable
fun SubHeader(title: String, subtitle: String? = null, onBack: () -> Unit, actions: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 8.dp, top = 4.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) { Icon(Icons.Back, "Назад", tint = MaterialTheme.colorScheme.onBackground) }
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 19.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) Muted(subtitle, size = 12)
        }
        actions()
    }
}

/** Вложенный экран: шапка, прокрутка, кнопка внизу над клавиатурой. */
@Composable
fun FormScreen(
    title: String,
    onBack: () -> Unit,
    subtitle: String? = null,
    action: String? = null,
    enabled: Boolean = true,
    onAction: () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        SubHeader(title, subtitle, onBack)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp).padding(bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = content,
        )
        if (action != null) BottomAction(action, enabled, onAction)
    }
}

/** Нижняя кнопка экрана ввода: над клавиатурой. */
@Composable
fun BottomAction(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    Box(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).imePadding().padding(horizontal = 12.dp, vertical = 10.dp)) {
        PrimaryButton(text, Modifier.fillMaxWidth(), enabled = enabled, onClick = onClick)
    }
}

/* ───────── кнопки и выбор ───────── */

@Composable
fun PrimaryButton(text: String, modifier: Modifier = Modifier, icon: ImageVector? = null, enabled: Boolean = true, color: Color = Color.Unspecified, onClick: () -> Unit) {
    val bg = if (!enabled) MaterialTheme.colorScheme.surfaceVariant else if (color == Color.Unspecified) MaterialTheme.colorScheme.primary else color
    Surface(
        modifier.heightIn(min = 50.dp).clip(RoundedCornerShape(14.dp)).clickable(enabled = enabled, onClick = onClick),
        color = bg, shape = RoundedCornerShape(14.dp),
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 13.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) { Icon(icon, null, Modifier.size(18.dp), tint = Color.White); Spacer(Modifier.width(8.dp)) }
            Text(text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = if (enabled) Color.White else pal.muted, textAlign = TextAlign.Center)
        }
    }
}

@Composable
fun SecondaryButton(text: String, modifier: Modifier = Modifier, icon: ImageVector? = null, color: Color = Color.Unspecified, onClick: () -> Unit) {
    val ink = if (color == Color.Unspecified) MaterialTheme.colorScheme.onSurface else color
    Surface(
        modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick),
        color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) { Icon(icon, null, Modifier.size(18.dp), tint = ink); Spacer(Modifier.width(8.dp)) }
            Text(text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = ink, textAlign = TextAlign.Center)
        }
    }
}

/** Маленькая кнопка-пилюля. */
@Composable
fun Pill(text: String, color: Color = Color.Unspecified, filled: Boolean = false, onClick: () -> Unit) {
    val c = if (color == Color.Unspecified) MaterialTheme.colorScheme.primary else color
    Box(
        Modifier.heightIn(min = 34.dp).clip(RoundedCornerShape(17.dp)).background(if (filled) c else c.copy(alpha = 0.12f)).clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = if (filled) Color.White else c, maxLines = 1)
    }
}

@Composable
fun LinkText(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(modifier.heightIn(min = 40.dp).clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick).padding(end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
        Icon(Icons.Forward, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
    }
}

/** Переключатель из нескольких вариантов. */
@Composable
fun Segmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier, compact: Boolean = false) {
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant).padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        options.forEachIndexed { i, label ->
            val on = i == selected
            Box(
                Modifier.weight(1f).heightIn(min = if (compact) 34.dp else 40.dp).clip(RoundedCornerShape(10.dp))
                    .background(if (on) MaterialTheme.colorScheme.surface else Color.Transparent)
                    .clickable { onSelect(i) },
                contentAlignment = Alignment.Center,
            ) {
                Text(label, fontSize = if (compact) 13.sp else 14.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1,
                    color = if (on) MaterialTheme.colorScheme.onSurface else pal.muted, textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
fun Chip(text: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        Modifier.heightIn(min = 36.dp).clip(RoundedCornerShape(18.dp)).clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
        border = if (selected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Box(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
            Text(text, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1,
                color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface)
        }
    }
}

/** Выбор одного варианта: чипы в строку с прокруткой. */
@Composable
fun <T> Choice(options: List<Pair<T, String>>, selected: T?, onSelect: (T) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (value, label) -> Chip(label, value == selected) { onSelect(value) } }
    }
}

/* ───────── поля ввода ───────── */

@Composable
fun Field(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    keyboard: KeyboardType = KeyboardType.Text,
    suffix: String? = null,
    error: String? = null,
    hint: String? = null,
    big: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        modifier = modifier.fillMaxWidth(),
        label = { Text(label) },
        singleLine = true,
        isError = error != null,
        suffix = if (suffix != null) {
            { Text(suffix, fontSize = if (big) 26.sp else 16.sp) }
        } else null,
        supportingText = if (error != null || hint != null) {
            { Text(error ?: hint ?: "") }
        } else null,
        trailingIcon = trailing,
        keyboardOptions = KeyboardOptions(
            keyboardType = keyboard,
            capitalization = if (keyboard == KeyboardType.Text) KeyboardCapitalization.Sentences else KeyboardCapitalization.None,
        ),
        textStyle = LocalTextStyle.current.copy(fontSize = if (big) 28.sp else 16.sp, fontWeight = if (big) FontWeight.Bold else FontWeight.Normal),
        shape = RoundedCornerShape(12.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surface,
            unfocusedContainerColor = MaterialTheme.colorScheme.surface,
        ),
    )
}

/** Дата: вводом «дд.мм.гггг» или в календаре. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateField(date: Date?, onChange: (Date?) -> Unit, label: String, today: Date, modifier: Modifier = Modifier, hint: String? = null, optional: Boolean = false) {
    var text by remember(date) { mutableStateOf(date?.dmy() ?: "") }
    var open by remember { mutableStateOf(false) }
    val bad = text.isNotBlank() && parseDmy(text) == null
    Field(
        text, { t ->
            text = t.filter { it.isDigit() || it == '.' }.take(10)
            val d = parseDmy(text)
            if (d != null) onChange(d) else if (optional && text.isBlank()) onChange(null)
        },
        label, modifier, KeyboardType.Number, error = if (bad) "Дата вида 25.12.2026" else null, hint = hint,
        trailing = { IconButton(onClick = { open = true }) { Icon(Icons.Calendar, "Календарь", tint = MaterialTheme.colorScheme.primary) } },
    )
    if (open) {
        val state = rememberDatePickerState(initialSelectedDateMillis = (date ?: today).epochDay.toLong() * 86_400_000L)
        DatePickerDialog(
            onDismissRequest = { open = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { onChange(Date.ofEpochDay((it / 86_400_000L).toInt())) }
                    open = false
                }) { Text("Выбрать") }
            },
            dismissButton = { TextButton(onClick = { open = false }) { Text("Отмена") } },
        ) { DatePicker(state) }
    }
}

/** Переключатель с подписью. */
@Composable
fun SwitchRow(title: String, subtitle: String? = null, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface)
            if (subtitle != null) Muted(subtitle, size = 12)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

/* ───────── графические элементы ───────── */

@Composable
fun Dot(color: Color, size: Dp = 10.dp) = Box(Modifier.size(size).clip(CircleShape).background(color))

/** Полоса из частей: доли значений, каждая своим цветом. */
@Composable
fun StackBar(parts: List<Pair<Long, Color>>, height: Dp = 12.dp, modifier: Modifier = Modifier) {
    val track = MaterialTheme.colorScheme.surfaceVariant
    Canvas(modifier.fillMaxWidth().height(height)) {
        val total = parts.sumOf { it.first.coerceAtLeast(0) }.toFloat()
        drawRoundRect(track, Offset.Zero, size, CornerRadius(size.height / 2))
        if (total <= 0f) return@Canvas
        var x = 0f
        val gap = 2.dp.toPx()
        parts.filter { it.first > 0 }.forEachIndexed { i, (v, c) ->
            val w = size.width * v / total
            drawRoundRect(c, Offset(x, 0f), Size((w - if (i > 0) gap else 0f).coerceAtLeast(1f), size.height), CornerRadius(size.height / 2))
            x += w
        }
    }
}

/** Прогресс от 0 до 1. */
@Composable
fun Progress(fraction: Float, color: Color, height: Dp = 6.dp) = StackBar(
    listOf((fraction.coerceIn(0f, 1f) * 1000).toLong() to color, ((1 - fraction.coerceIn(0f, 1f)) * 1000).toLong() to Color.Transparent), height,
)

/** Кольцо: доля [fraction] от 0 до 1. */
@Composable
fun Ring(fraction: Float, color: Color, modifier: Modifier = Modifier, stroke: Dp = 12.dp) {
    val track = MaterialTheme.colorScheme.surfaceVariant
    Canvas(modifier) {
        val w = stroke.toPx()
        val inset = w / 2
        val arcSize = Size(size.width - w, size.height - w)
        drawArc(track, 0f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(w))
        val sweep = 360f * fraction.coerceIn(0f, 1f)
        if (sweep > 0f) drawArc(color, -90f, sweep, false, Offset(inset, inset), arcSize, style = Stroke(w, cap = StrokeCap.Round))
    }
}

/** Дата плиткой: «20 / ноя». */
@Composable
fun DateBadge(day: Int, month: String, color: Color = Color.Unspecified) {
    val c = if (color == Color.Unspecified) MaterialTheme.colorScheme.onSurface else color
    Column(
        Modifier.width(44.dp).clip(RoundedCornerShape(10.dp)).background(if (color == Color.Unspecified) MaterialTheme.colorScheme.surfaceVariant else c.copy(alpha = 0.13f))
            .padding(vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(day.toString(), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = c, lineHeight = 18.sp)
        Text(month, fontSize = 11.sp, color = if (color == Color.Unspecified) pal.muted else c, lineHeight = 13.sp)
    }
}

/** Строка операции: значок или дата, название, пояснение, сумма. */
@Composable
fun OperationRow(
    badge: (@Composable () -> Unit)?,
    title: String,
    subtitle: String?,
    amount: String,
    amountColor: Color = Color.Unspecified,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        badge?.invoke()
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) Text(subtitle, fontSize = 12.sp, color = pal.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(amount, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
            color = if (amountColor == Color.Unspecified) MaterialTheme.colorScheme.onSurface else amountColor)
        trailing?.invoke()
    }
}

@Composable
fun Separator() = Box(Modifier.fillMaxWidth().height(1.dp).background(pal.line))

/** Пункт списка: значок, название, пояснение, стрелка. */
@Composable
fun NavRow(title: String, subtitle: String? = null, icon: ImageVector? = null, value: String? = null, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(onClick = onClick).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary)
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface)
            if (subtitle != null) Muted(subtitle, size = 12)
        }
        if (value != null) Text(value, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
        Icon(Icons.Forward, null, Modifier.size(16.dp), tint = pal.muted)
    }
}

enum class Tone { INFO, WARN, DANGER, GOOD }

/** Карточка-сообщение: предупреждение, нехватка, совет, хорошая новость. */
@Composable
fun Notice(text: String, tone: Tone = Tone.WARN, title: String? = null, action: String? = null, onAction: () -> Unit = {}, onClick: (() -> Unit)? = null) {
    val (bg, ink) = when (tone) {
        Tone.WARN -> pal.warningBg to pal.warningInk
        Tone.DANGER -> pal.dangerBg to pal.overspend
        Tone.GOOD -> pal.goodBg to pal.live
        Tone.INFO -> pal.nowBg to MaterialTheme.colorScheme.primary
    }
    CardBox(bg = bg, padding = 14, onClick = onClick) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(if (tone == Tone.GOOD) Icons.Check else if (tone == Tone.INFO) Icons.Info else Icons.Warning, null, Modifier.size(20.dp), tint = ink)
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (title != null) Text(title, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = ink)
                Text(text, fontSize = 14.sp, lineHeight = 19.sp, color = MaterialTheme.colorScheme.onSurface)
            }
        }
        if (action != null) Pill(action, ink, onClick = onAction)
    }
}

/** Плитка счёта. */
@Composable
fun Tile(name: String, value: String, color: Color, modifier: Modifier = Modifier, sub: String? = null, icon: ImageVector? = null, onClick: (() -> Unit)? = null) {
    Column(
        modifier.clip(RoundedCornerShape(14.dp)).background(color).then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (icon != null) Icon(icon, null, Modifier.size(16.dp), tint = Color.White.copy(alpha = 0.85f))
            Text(name, fontSize = 13.sp, color = Color.White.copy(alpha = 0.85f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(value, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1)
        if (sub != null) Text(sub, fontSize = 11.sp, color = Color.White.copy(alpha = 0.8f), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Иконка-кнопка в кружке. */
@Composable
fun RoundIcon(icon: ImageVector, description: String, tint: Color = Color.Unspecified, onClick: () -> Unit) {
    Box(
        Modifier.size(36.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, description, Modifier.size(18.dp), tint = if (tint == Color.Unspecified) MaterialTheme.colorScheme.primary else tint)
    }
}
