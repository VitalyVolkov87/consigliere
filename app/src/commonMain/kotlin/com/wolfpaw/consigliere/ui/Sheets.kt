package com.wolfpaw.consigliere.ui

import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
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
fun AddSheet(now: Now, onClose: () -> Unit, onSave: (Kop, String, String, String, Boolean) -> Unit) {
    var text by remember { mutableStateOf("") }
    var income by remember { mutableStateOf(false) }
    val payable = now.accounts.filter { if (income) it.kind != Account.Kind.CARD else it.kind != Account.Kind.SAVINGS }
    var acc by remember { mutableStateOf(payable.firstOrNull()?.name ?: "") }
    if (payable.none { it.name == acc }) acc = payable.firstOrNull()?.name ?: ""
    var cat by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    val amount = parseRub(text) ?: 0
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    BottomSheet(onClose) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Chip("Трата", !income, Modifier.weight(1f)) { income = false }
            Chip("Доход", income, Modifier.weight(1f)) { income = true }
        }
        if (income) Muted("Доход вне расчёта: подарок, возврат, продажа. Зарплату и подработку из плана записывать не нужно — они уже учтены.", 12)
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
        Muted(if (income) "На какой счёт" else "С какого счёта")
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { payable.forEach { a -> Chip(a.name, acc == a.name, Modifier.weight(1f)) { acc = a.name } } }
        if (!income) {
            Muted("Категория · можно не выбирать")
            CATEGORIES.chunked(4).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { row.forEach { c -> Chip(c, cat == c, Modifier.weight(1f)) { cat = if (cat == c) "" else c } } }
            }
        }
        Muted("Подпись · можно не писать")
        BasicTextField(note, { note = it }, Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(C.bg).padding(12.dp),
            textStyle = TextStyle(color = C.text, fontSize = 15.sp), singleLine = true, cursorBrush = SolidColor(C.accent))
        val i = now.partIndex
        if (amount > 0 && i >= 0 && !income) Muted("После записи до ${dayMonth(now.parts[i].end)} останется ${fmtRub(now.partLeft(i) - amount)} ₽", 13, Modifier.align(Alignment.CenterHorizontally))
        BigButton(if (amount > 0) "Записать ${fmtRub(amount)} ₽" else "Записать", amount > 0 && acc.isNotEmpty()) { onSave(amount, acc, cat.ifEmpty { "Без категории" }, note, income) }
    }
}

/** «Мои данные»: пока — что внутри и возврат к учебному примеру. Полные редакторы — следующим шагом. */
@Composable
fun DataSheet(profile: Profile, onClose: () -> Unit, onSetup: () -> Unit, onEdit: () -> Unit, onReset: () -> Unit) {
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
        if (profile.demo) BigButton("Настроить мой план", true, onSetup)
        else {
            BigButton("Изменить доходы, платежи, кредиты", true, onEdit)
            var again by remember { mutableStateOf(false) }
            Text(if (again) "Записанные траты удалятся. Нажмите ещё раз" else "Настроить заново с сегодняшнего дня",
                color = if (again) C.red else C.muted, fontSize = 14.sp, modifier = Modifier.clickable { if (again) onSetup() else again = true }.padding(vertical = 6.dp))
        }
        if (!profile.demo) {
            var sure by remember { mutableStateOf(false) }
            Text(if (sure) "Точно? Ваши данные удалятся. Нажмите ещё раз" else "Открыть учебный пример вместо своих данных",
                color = if (sure) C.red else C.amber, fontSize = 14.sp, modifier = Modifier.clickable { if (sure) onReset() else sure = true }.padding(vertical = 6.dp))
        }
    }
}

/** На счетах: свои, накопления, кредитки; кнопка «Сверить остатки». */
@Composable
fun AccountsSheet(now: Now, onClose: () -> Unit, onReconcile: (Map<String, Kop>) -> Unit) {
    val values = remember { mutableStateMapOf<String, String>() }
    BottomSheet(onClose) {
        Text("На счетах", color = C.text, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
        Muted("Можно расплатиться сейчас: ${fmtRub(now.canPayNow)} = свои ${fmtRub(now.ownMoney)} + свободно на кредитке ${fmtRub(now.freeCredit)}. Накопления сюда не входят.", 13)
        Muted("СВЕРИТЬ ОСТАТКИ: введите, сколько сейчас на счёте. Серым — расчёт.", 12)
        now.accounts.forEach { a ->
            val shown = if (a.kind == Account.Kind.CARD) -a.balance else a.balance
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(C.bg).padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(a.name, color = C.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Muted(when (a.kind) { Account.Kind.OWN -> "свои деньги"; Account.Kind.SAVINGS -> "накопления"; Account.Kind.CARD -> "долг · лимит ${fmtRub(a.limit)}" } + " · расчёт ${fmtRub(shown)}", 12)
                }
                BasicTextField(values[a.name] ?: "", { values[a.name] = it }, Modifier.width(110.dp), singleLine = true, cursorBrush = SolidColor(C.accent),
                    textStyle = TextStyle(color = C.text, fontSize = 20.sp, fontWeight = FontWeight.Bold, textAlign = androidx.compose.ui.text.style.TextAlign.End),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    decorationBox = { inner -> Box(contentAlignment = Alignment.CenterEnd) { if ((values[a.name] ?: "").isEmpty()) Text(fmtRub(shown), color = C.faint, fontSize = 20.sp, fontWeight = FontWeight.Bold); inner() } })
            }
        }
        val parsed = values.mapNotNull { (k, v) -> parseRub(v)?.let { val a = now.accounts.first { it.name == k }; k to (if (a.kind == Account.Kind.CARD) -it else it) } }.toMap()
        Muted("Разница по своим счетам запишется тратой «Без категории» в текущей части или доходом. Каждую строку потом можно поправить.", 12)
        BigButton("Сохранить остатки", parsed.isNotEmpty()) { onReconcile(parsed) }
    }
}

/** Запись операции: что, когда, откуда; удаление — двумя нажатиями. */
@Composable
fun OpSheet(op: Op, onClose: () -> Unit, onDelete: () -> Unit) {
    var armed by remember { mutableStateOf(false) }
    BottomSheet(onClose) {
        Text(if (op.amount < 0) "Трата" else "Доход", color = C.text, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
        Text((if (op.amount < 0) "−" else "+") + fmtRub(kotlin.math.abs(op.amount)) + " ₽", color = if (op.amount < 0) C.text else C.green, fontSize = 34.sp, fontWeight = FontWeight.ExtraBold)
        Muted("${dayMonth(op.date)} · ${op.account} · ${op.category}", 14)
        if (op.note.isNotBlank() && op.note != op.category) Muted(op.note, 14)
        if (op.inBalance) Muted("Эта запись уже была учтена в остатках счетов, которые вы ввели.", 12)
        BigButton(if (armed) "Нажмите ещё раз — удалить" else "Удалить запись", true) { if (armed) onDelete() else armed = true }
    }
}

/** Цель: сколько откладывать в месяц, до какого месяца, на какой счёт. [g] == null — новая. */
@Composable
fun GoalSheet(g: Goal?, now: Now, onClose: () -> Unit, onDelete: (String) -> Unit, onSave: (Goal) -> Unit) {
    var name by remember { mutableStateOf(g?.name ?: "") }
    var monthly by remember { mutableStateOf(g?.monthly?.let { (it / 100).toString() } ?: "") }
    var until by remember { mutableStateOf(g?.until?.let { "${it.m.toString().padStart(2, '0')}.${it.y}" } ?: "") }
    val savingsAcc = now.accounts.filter { it.kind == Account.Kind.SAVINGS }.map { it.name }
    var acc by remember { mutableStateOf(g?.account ?: savingsAcc.firstOrNull()) }
    var armed by remember { mutableStateOf(false) }
    val untilYm = until.trim().split('.', '/').let { p ->
        val m = p.getOrNull(0)?.toIntOrNull(); val y = p.getOrNull(1)?.toIntOrNull()?.let { if (it < 100) 2000 + it else it }
        if (m != null && y != null && m in 1..12) YearMonth(y, m) else null
    }
    val amount = parseRub(monthly) ?: 0
    BottomSheet(onClose) {
        Text(if (g == null) "Новая цель" else "Цель", color = C.text, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
        Field("Название", name, number = false) { name = it }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Field("Откладывать в месяц", monthly, suffix = "₽", modifier = Modifier.weight(1f)) { monthly = it }
            Field("До (мм.гггг)", until, modifier = Modifier.weight(1f)) { until = it }
        }
        if (savingsAcc.isNotEmpty()) {
            Muted("Куда откладывать")
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Chip("никуда", acc == null, Modifier.weight(1f)) { acc = null }
                savingsAcc.forEach { a -> Chip(a, acc == a, Modifier.weight(1f)) { acc = a } }
            }
        }
        if (amount > 0 && untilYm != null) {
            val months = generateSequence(now.month.ym) { it.next() }.takeWhile { it <= untilYm }.count()
            Muted("К ${monthTitle(untilYm).lowercase()} наберётся ${fmtRub(amount * months)} ₽ — $months мес. по ${fmtRub(amount)}", 13)
        }
        BigButton(if (g == null) "Добавить цель" else "Сохранить", amount > 0 && untilYm != null) {
            onSave(Goal(g?.id ?: "g${now.today.epochDay}-${kotlin.random.Random.nextInt(100000)}", name.ifBlank { "Цель" }, amount, untilYm!!, g?.day ?: 10, acc))
        }
        if (g != null) Text(if (armed) "Нажмите ещё раз — удалить цель" else "Удалить цель", color = if (armed) C.red else C.muted, fontSize = 14.sp,
            modifier = Modifier.clickable { if (armed) onDelete(g.id) else armed = true }.padding(vertical = 6.dp))
    }
}

/**
 * Месяц водопадом (как в «Деньгах»): резерв приходит на начало месяца, к нему — доходы,
 * из этого — обязательное и жизнь; что осталось — резерв на конец, он уходит в следующий месяц.
 */
@Composable
fun MonthSheet(pm: PlanMonth, incomes: List<Flow>, fixed: List<Flow>, adj: Kop, onClose: () -> Unit) {
    val life = pm.life
    val end = pm.reserveEnd
    val steps = listOf(
        Triple("Резерв\nна начало", pm.reserveStart, 0),
        Triple("Доходы", pm.income, 1),
        Triple("Обязат.\nи цели", -pm.fixed, 1),
        Triple("Жизнь", -life, 1),
        Triple("Резерв\nна конец", end, 0),
    )
    BottomSheet(onClose) {
        Text(monthTitle(pm.ym), color = C.text, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
        Muted("Резерв приходит на начало месяца и вместе с доходами идёт на платежи и жизнь. Что осталось — резерв следующего месяца.", 13)
        val top = maxOf(pm.reserveStart + pm.income, pm.reserveStart, 1L)
        Canvas(Modifier.fillMaxWidth().height(170.dp)) {
            val n = steps.size; val gap = 14.dp.toPx(); val w = (size.width - gap * (n - 1)) / n
            fun y(v: Long) = size.height * (1f - v.toFloat() / top)
            var level = 0L
            steps.forEachIndexed { i, (_, v, kind) ->
                val x = i * (w + gap)
                val (a, b) = if (kind == 0) 0L to v else level to level + v
                val color = when { i == 0 || i == n - 1 -> C.accent; v >= 0 -> C.green; i == 3 -> C.spent; else -> C.amber }
                drawRect(color, Offset(x, y(maxOf(a, b))), Size(w, maxOf(2f, y(minOf(a, b)) - y(maxOf(a, b)))))
                if (i < n - 1) {
                    val next = if (kind == 0) v else level + v
                    drawLine(C.faint, Offset(x + w, y(next)), Offset(x + w + gap, y(next)), 2f)
                }
                level = if (kind == 0) v else level + v
            }
        }
        Row(Modifier.fillMaxWidth()) {
            steps.forEach { (t, v, _) ->
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(fmtRub(v), color = C.text, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    Text(t, color = C.muted, fontSize = 10.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
        }
        if (adj != 0L) Muted("По плану на жизнь ${fmtRub(life)}; с переносом ${if (adj < 0) "перерасхода" else "экономии"} прошлых частей — ${fmtRub(life + adj)}.", 12)
        Muted("ДОХОДЫ", 12)
        incomes.forEach { f -> Row(Modifier.fillMaxWidth()) { Text("${f.date.d} · ${f.title}", color = C.text, fontSize = 14.sp, modifier = Modifier.weight(1f)); Text("+" + fmtRub(f.amount), color = C.green, fontSize = 14.sp) } }
        Muted("ОБЯЗАТЕЛЬНОЕ И ЦЕЛИ", 12)
        fixed.forEach { f -> Row(Modifier.fillMaxWidth()) { Text("${f.date.d} · ${f.title}", color = C.text, fontSize = 14.sp, modifier = Modifier.weight(1f)); Text("−" + fmtRub(f.amount), color = C.text, fontSize = 14.sp) } }
        Spacer(Modifier.height(8.dp))
    }
}
