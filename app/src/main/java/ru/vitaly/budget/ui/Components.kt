package ru.vitaly.budget.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.filled.Close
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun Card(modifier: Modifier = Modifier, border: Color? = null, bg: Color? = null, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    var m = modifier.fillMaxWidth().padding(bottom = 10.dp).clip(shape)
        .background(bg ?: MaterialTheme.colorScheme.surfaceContainer)
    if (border != null) m = m.border(1.5.dp, border, shape)
    if (onClick != null) m = m.clickable { onClick() }
    Column(m.padding(12.dp), content = content)
}

@Composable
fun SideCard(color: Color, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    Card(onClick = onClick) {
        Row(Modifier.height(IntrinsicSize.Min)) {
            Box(Modifier.width(4.dp).fillMaxHeight().clip(RoundedCornerShape(2.dp)).background(color))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f), content = content)
        }
    }
}

@Composable
fun Section(title: String, right: String = "", onRight: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 12.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        if (right.isNotEmpty()) Text(right, style = MaterialTheme.typography.labelLarge,
            color = if (onRight != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = if (onRight != null) Modifier.clickable { onRight() } else Modifier)
    }
}

@Composable
fun Muted(text: String, modifier: Modifier = Modifier, color: Color? = null) {
    val c = color ?: MaterialTheme.colorScheme.onSurfaceVariant
    // длинные пояснения скрыты за кнопкой «Пояснение»
    if (text.length <= 180) { Text(text, style = MaterialTheme.typography.bodySmall, color = c, modifier = modifier); return }
    Explain(text, modifier, color)
}

/** Пояснение, всегда скрытое за кнопкой «ⓘ Пояснение». */
@Composable
fun Explain(text: String, modifier: Modifier = Modifier, color: Color? = null) {
    val c = color ?: MaterialTheme.colorScheme.onSurfaceVariant
    var open by androidx.compose.runtime.saveable.rememberSaveable(text.take(60)) { androidx.compose.runtime.mutableStateOf(false) }
    androidx.compose.foundation.layout.Column(modifier) {
        Row(Modifier.padding(vertical = 2.dp).clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.surfaceContainerHighest).clickable { open = !open }.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Icon(androidx.compose.material.icons.Icons.Outlined.Info, null, Modifier.size(15.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(5.dp))
            Text(if (open) "Скрыть пояснение" else "Пояснение", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (open) Text(text, style = MaterialTheme.typography.bodySmall, color = c, modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
fun Big(text: String, size: Int = 30, color: Color = Color.Unspecified) =
    Text(text, fontSize = size.sp, fontWeight = FontWeight.Bold, color = color, lineHeight = (size + 4).sp)

@Composable
fun KV(k: String, v: String, bold: Boolean = false, vColor: Color = Color.Unspecified, sub: String? = null, onClick: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().let { if (onClick != null) it.clickable { onClick() } else it }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(k, style = MaterialTheme.typography.bodyMedium)
            if (sub != null) Muted(sub)
        }
        Text(v, style = MaterialTheme.typography.bodyMedium, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal, color = vColor)
    }
}

@Composable
fun Dot(c: Color, size: Dp = 9.dp) = Box(Modifier.size(size).clip(CircleShape).background(c))

@Composable
fun Legend(items: List<Triple<Color, String, Long>>) {
    Column {
        items.filter { it.third != 0L }.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                row.forEach { (c, t, v) ->
                    Row(Modifier.weight(1f).padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Dot(c); Spacer(Modifier.width(6.dp))
                        Text(t, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f), maxLines = 1)
                        Text(money(v), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                    }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
fun yellowBg(): Color = if (LocalDark.current) C.yellowDark else C.yellow

/** Жёлтое поле ввода суммы. */
@Composable
fun MoneyField(value: Long?, onChange: (Long?) -> Unit, modifier: Modifier = Modifier, width: Dp = 110.dp, bold: Boolean = true, placeholder: String = "0") {
    fun fmt(v: Long?) = v?.takeIf { it != 0L }?.let { money(it) } ?: ""
    // текст поля живёт своей жизнью, пока его набирают: иначе форматирование (пробелы) сдвигает курсор и цифры переставляются
    var text by remember { mutableStateOf(fmt(value)) }
    var focused by remember { mutableStateOf(false) }
    LaunchedEffect(value) { if (parseMoney(text) != value && !(value == 0L && text.isEmpty())) text = fmt(value) }
    BasicTextField(
        value = text,
        onValueChange = { t -> text = t; onChange(parseMoney(t)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        textStyle = TextStyle(fontSize = 15.sp, fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal, textAlign = TextAlign.End, color = MaterialTheme.colorScheme.onSurface),
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        modifier = modifier.width(width).clip(RoundedCornerShape(9.dp)).background(yellowBg()).onFocusChanged { f -> if (focused && !f.isFocused) text = fmt(parseMoney(text)); focused = f.isFocused }.padding(horizontal = 9.dp, vertical = 6.dp),
        decorationBox = { inner -> ClearBox(focused && text.isNotEmpty(), { text = ""; onChange(null) }) { Box(contentAlignment = Alignment.CenterEnd) { if (text.isEmpty()) Muted(placeholder); inner() } } },
    )
}

@Composable
fun TextFieldY(value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier, placeholder: String = "", align: TextAlign = TextAlign.Start, keyboard: KeyboardType = KeyboardType.Text) {
    var focused by remember { mutableStateOf(false) }
    BasicTextField(
        value = value, onValueChange = onChange, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard),
        textStyle = TextStyle(fontSize = 15.sp, textAlign = align, color = MaterialTheme.colorScheme.onSurface),
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        modifier = modifier.clip(RoundedCornerShape(9.dp)).background(yellowBg()).onFocusChanged { focused = it.isFocused }.padding(horizontal = 9.dp, vertical = 7.dp),
        decorationBox = { inner -> ClearBox(focused && value.isNotEmpty(), { onChange("") }) { Box { if (value.isEmpty()) Muted(placeholder); inner() } } },
    )
}

/** Поле ввода с крестиком справа: очищает поле одним нажатием (виден, пока в поле курсор и оно не пустое). */
@Composable
private fun ClearBox(show: Boolean, onClear: () -> Unit, content: @Composable () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { content() }
        if (show) Box(Modifier.padding(start = 4.dp).size(18.dp).clip(CircleShape).background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .25f)).clickable { onClear() },
            contentAlignment = Alignment.Center) {
            Icon(androidx.compose.material.icons.Icons.Filled.Close, "Очистить", Modifier.size(12.dp), tint = MaterialTheme.colorScheme.onSurface)
        }
    }
}

@Composable
fun FieldRow(label: String, content: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        content()
    }
}

@Composable
fun ChipSel(text: String, selected: Boolean, onClick: () -> Unit) {
    Text(text, style = MaterialTheme.typography.bodySmall,
        color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.padding(end = 6.dp, bottom = 6.dp).clip(RoundedCornerShape(50))
            .background(if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant)
            .clickable { onClick() }.padding(horizontal = 10.dp, vertical = 5.dp))
}

@Composable
fun Tile(name: String, value: String, color: Color, modifier: Modifier = Modifier, sub: String? = null, icon: androidx.compose.ui.graphics.vector.ImageVector? = null, onClick: (() -> Unit)? = null) {
    Column(modifier.clip(RoundedCornerShape(16.dp))
        .background(Brush.linearGradient(listOf(color, color.copy(alpha = 0.78f))))
        .let { if (onClick != null) it.clickable { onClick() } else it }
        .padding(10.dp).heightIn(min = 60.dp), verticalArrangement = Arrangement.SpaceBetween) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) { Icon(icon, null, Modifier.size(16.dp), tint = Color.White.copy(alpha = 0.92f)); Spacer(Modifier.width(6.dp)) }
            Text(name, color = Color.White.copy(alpha = 0.92f), fontSize = 12.sp, maxLines = 1)
        }
        Text(value, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        if (sub != null) Text(sub, color = Color.White.copy(alpha = 0.85f), fontSize = 11.sp)
    }
}

@Composable
fun Pill(text: String, color: Color, filled: Boolean = false, onClick: () -> Unit) {
    Text(text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
        color = if (filled) Color.White else color,
        modifier = Modifier.clip(RoundedCornerShape(10.dp))
            .then(if (filled) Modifier.background(color) else Modifier.border(1.5.dp, color, RoundedCornerShape(10.dp)))
            .clickable { onClick() }.padding(horizontal = 10.dp, vertical = 5.dp))
}

@Composable
fun Segmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(bottom = 10.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.outlineVariant).padding(3.dp)) {
        options.forEachIndexed { i, o ->
            Text(o, textAlign = TextAlign.Center, fontSize = 13.sp,
                fontWeight = if (i == selected) FontWeight.SemiBold else FontWeight.Normal,
                color = if (i == selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f).clip(RoundedCornerShape(9.dp))
                    .background(if (i == selected) MaterialTheme.colorScheme.surfaceContainer else Color.Transparent)
                    .clickable { onSelect(i) }.padding(vertical = 7.dp))
        }
    }
}

@Composable
fun PrimaryButton(text: String, color: Color = MaterialTheme.colorScheme.primary, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Button(onClick = onClick, modifier = modifier.fillMaxWidth().padding(top = 6.dp), shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(containerColor = color)) { Text(text, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(vertical = 4.dp)) }
}

@Composable
fun SecondaryButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, modifier = modifier.fillMaxWidth().padding(top = 6.dp), shape = RoundedCornerShape(14.dp)) {
        Text(text, fontWeight = FontWeight.SemiBold)
    }
}


/** Маленькая круглая серая кнопка-пиктограмма (по высоте строки текста). onClick = null — просто значок. */
@Composable
fun RoundIcon(icon: androidx.compose.ui.graphics.vector.ImageVector, desc: String, size: Dp = 26.dp, onClick: (() -> Unit)? = null) {
    Box(Modifier.size(size).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest)
        .let { if (onClick != null) it.clickable { onClick() } else it }, contentAlignment = Alignment.Center) {
        Icon(icon, desc, Modifier.size(size * 0.55f), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Из чего сложилась сумма «весь долг на дату»: долг сейчас − обязательные платежи и другие переводы до даты + проценты. */
fun payoffBreakdown(s: ru.vitaly.budget.data.AppState, r: ru.vitaly.budget.engine.Result, p: ru.vitaly.budget.data.PlannedItem): String? {
    val cardId = p.payoffLoanId ?: return null
    if (!p.payoffFull) return null
    val total = r.planAmount[p.id] ?: return null
    val d = runCatching { java.time.LocalDate.parse(p.date) }.getOrNull() ?: return null
    if (!d.isAfter(r.today)) return null
    val now = r.cardNow[cardId] ?: return null
    val pays = r.cardPays.filter { it.third == cardId && it.first.isAfter(r.today) && !it.first.isAfter(d) }
    val other = r.periods.flatMap { it.items }.filter { it.kind == ru.vitaly.budget.engine.ItemKind.PLAN && it.refId != p.id && it.date.isAfter(r.today) && !it.date.isAfter(d) &&
        s.plans.any { pl -> pl.id == it.refId && pl.payoffLoanId == cardId } }
    val interest = total - (now - pays.sumOf { it.second } - other.sumOf { it.amount })
    fun dd(x: java.time.LocalDate) = "%02d.%02d".format(x.dayOfMonth, x.monthValue)
    return buildString {
        append("Долг сейчас ${money(now)}")
        pays.forEach { append("\n− обязательный платёж ${dd(it.first)}: ${money(it.second)}") }
        other.forEach { append("\n− перевод ${dd(it.date)}: ${money(it.amount)}") }
        append("\n+ проценты до ${dd(d)}: ${money(interest.coerceAtLeast(0))}")
        append("\n= ${money(total)} ₽ к ${dd(d)}")
    }
}
