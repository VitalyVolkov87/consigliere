package com.wolfpaw.consigliere.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wolfpaw.consigliere.core.*

/** Нижний лист поверх экрана: затемнение закрывает его по нажатию. */
@Composable
fun BottomSheet(onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().background(Color(0xA0030508)).clickable(remember { MutableInteractionSource() }, null) { onClose() })
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().heightIn(max = 760.dp)
                .clip(RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)).background(C.surface)
                .clickable(remember { MutableInteractionSource() }, null) {}
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                .imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(Modifier.align(Alignment.CenterHorizontally).size(40.dp, 5.dp).clip(RoundedCornerShape(3.dp)).background(C.line))
            content()
        }
    }
}

@Composable
fun Chip(text: String, on: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(modifier.clip(RoundedCornerShape(20.dp)).background(if (on) C.primary else C.raised).clickable { onClick() }.padding(horizontal = 14.dp, vertical = 10.dp), contentAlignment = Alignment.Center) {
        Text(text, color = if (on) Color.White else C.text, fontSize = 14.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal, maxLines = 1)
    }
}

@Composable
fun BigButton(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    Box(Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(16.dp)).background(if (enabled) C.primary else C.raised)
        .clickable(enabled = enabled) { onClick() }, contentAlignment = Alignment.Center) {
        Text(text, color = if (enabled) Color.White else C.faint, fontSize = 17.sp, fontWeight = FontWeight.Bold)
    }
}

val CATEGORIES = listOf("Продукты", "Кафе", "Транспорт", "Дом", "Здоровье", "Дети", "Одежда", "Подписки", "Связь", "Развлечения", "Подарки", "Другое")

/** Рубли из ввода: «1 250,50» → копейки. */
fun parseRub(s: String): Kop? {
    val t = s.replace(" ", "").replace(" ", "").replace(',', '.')
    if (t.isEmpty()) return null
    val parts = t.split('.')
    if (parts.size > 2 || parts.any { p -> p.any { !it.isDigit() } }) return null
    val r = parts[0].ifEmpty { "0" }.toLongOrNull() ?: return null
    val k = parts.getOrNull(1)?.take(2)?.padEnd(2, '0')?.toLongOrNull() ?: 0
    return r * 100 + k
}

/** Трата: минимум — сумма и счёт; категория и подпись по желанию. */
@Composable
fun AddSheet(now: Now, onClose: () -> Unit, onSave: (Kop, String, String, String) -> Unit) {
    var text by remember { mutableStateOf("") }
    val payable = now.accounts.filter { it.kind != Account.Kind.SAVINGS }
    var acc by remember { mutableStateOf(payable.firstOrNull()?.name ?: "") }
    var cat by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    val amount = parseRub(text) ?: 0
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    BottomSheet(onClose) {
        Text("Трата", color = C.text, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
        Muted("Сумма")
        Row(Modifier.fillMaxWidth().border(0.dp, Color.Transparent), verticalAlignment = Alignment.CenterVertically) {
            BasicTextField(
                text, { text = it.filter { c -> c.isDigit() || c == ',' || c == '.' || c == ' ' } },
                Modifier.weight(1f).focusRequester(focus),
                textStyle = TextStyle(color = C.text, fontSize = 38.sp, fontWeight = FontWeight.ExtraBold),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, cursorBrush = SolidColor(C.accent),
            )
            Text("₽", color = C.muted, fontSize = 26.sp)
        }
        Box(Modifier.fillMaxWidth().height(2.dp).background(C.accent))
        Muted("С какого счёта")
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { payable.forEach { a -> Chip(a.name, acc == a.name, Modifier.weight(1f)) { acc = a.name } } }
        Muted("Категория · можно не выбирать")
        CATEGORIES.chunked(4).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { row.forEach { c -> Chip(c, cat == c, Modifier.weight(1f)) { cat = if (cat == c) "" else c } } }
        }
        Muted("Подпись · можно не писать")
        BasicTextField(note, { note = it }, Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(C.bg).padding(12.dp),
            textStyle = TextStyle(color = C.text, fontSize = 15.sp), singleLine = true, cursorBrush = SolidColor(C.accent))
        val i = now.partIndex
        if (amount > 0 && i >= 0) Muted("После записи до ${dayMonth(now.parts[i].end)} останется ${fmtRub(now.partLeft(i) - amount)} ₽", 13, Modifier.align(Alignment.CenterHorizontally))
        BigButton(if (amount > 0) "Записать ${fmtRub(amount)} ₽" else "Записать", amount > 0 && acc.isNotEmpty()) { onSave(amount, acc, cat.ifEmpty { "Без категории" }, note) }
    }
}

/** «Мои данные»: пока — что внутри и возврат к учебному примеру. Полные редакторы — следующим шагом. */
@Composable
fun DataSheet(profile: Profile, onClose: () -> Unit, onSetup: () -> Unit, onReset: () -> Unit) {
    BottomSheet(onClose) {
        Text("Мои данные", color = C.text, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
        Muted(if (profile.demo) "Сейчас открыт учебный пример — выдуманная семья." else "Ваши данные.")
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(C.bg).padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            profile.jobs.forEach { j -> val t = j.terms.maxBy { it.from }; Text("${j.name}: оклад ${fmtRub(t.salary)}, аванс ${t.advanceDay}-го, зарплата ${t.salaryDay}-го", color = C.text, fontSize = 14.sp) }
            profile.side.forEach { Text("${it.name}: ${fmtRub(it.amount)}, ${it.day}-го, налог ${it.rateBp / 100}%", color = C.text, fontSize = 14.sp) }
            Text("Обязательные платежи: ${fmtRub(profile.bills.sumOf { it.amount })} в месяц", color = C.text, fontSize = 14.sp)
            Text("Кредиты: ${profile.loans.joinToString { it.name }}", color = C.text, fontSize = 14.sp)
            Text("Счета: ${profile.accounts.joinToString { it.name }}", color = C.text, fontSize = 14.sp)
            Text("Записано операций: ${profile.ops.size}", color = C.text, fontSize = 14.sp)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            HatIcon(C.green, 20); Spacer(Modifier.width(8.dp))
            Text("Омерта. Приложение не передаёт данные с телефона", color = C.green, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
        BigButton(if (profile.demo) "Настроить мой план" else "Настроить заново", true, onSetup)
        if (!profile.demo) {
            var sure by remember { mutableStateOf(false) }
            Text(if (sure) "Точно? Ваши данные удалятся. Нажмите ещё раз" else "Открыть учебный пример вместо своих данных",
                color = if (sure) C.red else C.amber, fontSize = 14.sp, modifier = Modifier.clickable { if (sure) onReset() else sure = true }.padding(vertical = 6.dp))
        }
    }
}
