package com.wolfpaw.consigliere.ui

// Временный перенос старых экранов «План», «Цели», «Мои данные» на новый набор элементов.
// Заменяются экранами по макетам по очереди.

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wolfpaw.consigliere.core.*

@Composable
internal fun Muted(s: String, size: Int = 13, modifier: Modifier = Modifier) = T(s, size, color = C.muted, modifier = modifier)

@Composable
private fun Money(k: Kop, size: Int = 15, color: Color = C.text, bold: Boolean = false) = T(fmtRub(k), size, if (bold) 800 else 600, color, lines = 1)

@Composable
fun BigButton(text: String, enabled: Boolean = true, onClick: () -> Unit) = Btn(text, enabled, onClick = onClick)

@Composable
fun BottomSheet(onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) = Sheet(onClose, content = content)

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

@Composable
fun DataSheet(model: AppModel, profile: Profile, onClose: () -> Unit, onSetup: () -> Unit, onEdit: () -> Unit, onReset: () -> Unit) {
    BottomSheet(onClose) {
        Text("Мои данные", color = C.text, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
        Muted(if (profile.demo) "Сейчас открыт учебный пример с выдуманными данными." else "Ваши данные.")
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
        BackupBlock(model)
        if (!profile.demo) {
            var sure by remember { mutableStateOf(false) }
            Text(if (sure) "Точно? Ваши данные удалятся. Нажмите ещё раз" else "Открыть учебный пример вместо своих данных",
                color = if (sure) C.red else C.amber, fontSize = 14.sp, modifier = Modifier.clickable { if (sure) onReset() else sure = true }.padding(vertical = 6.dp))
        }
    }
}

/** Цель: сколько откладывать в месяц, до какого месяца, на какой счёт. [g] == null — новая. */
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
        Muted("Резерв приходит на начало месяца и вместе с доходами идёт на платежи и жизнь. Что осталось: резерв следующего месяца.", 13)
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
        if (adj != 0L) Muted("По плану на жизнь ${fmtRub(life)}; с переносом ${if (adj < 0) "перерасхода" else "экономии"} прошлых частей: ${fmtRub(life + adj)}.", 12)
        Muted("ДОХОДЫ", 12)
        incomes.forEach { f -> Row(Modifier.fillMaxWidth()) { Text("${f.date.d} · ${f.title}", color = C.text, fontSize = 14.sp, modifier = Modifier.weight(1f)); Text("+" + fmtRub(f.amount), color = C.green, fontSize = 14.sp) } }
        Muted("ОБЯЗАТЕЛЬНОЕ И ЦЕЛИ", 12)
        fixed.forEach { f -> Row(Modifier.fillMaxWidth()) { Text("${f.date.d} · ${f.title}", color = C.text, fontSize = 14.sp, modifier = Modifier.weight(1f)); Text("−" + fmtRub(f.amount), color = C.text, fontSize = 14.sp) } }
        Spacer(Modifier.height(8.dp))
    }
}


/**
 * Резервная копия (экран 4.22, «надёжность копии»): файл сохраняет и хранит сам человек, например в «Загрузках» или у себя в облаке.
 * Восстановление показывает, что внутри копии, и заменяет данные только после второго нажатия.
 */
@Composable
fun BackupBlock(model: AppModel) {
    val p = model.profile
    var msg by remember { mutableStateOf<String?>(null) }
    var found by remember { mutableStateOf<Profile?>(null) }
    CardBox(gap = 8) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Ic("lock", C.accent, 20)
            Column(Modifier.weight(1f)) {
                T("Резервная копия", 16, 700)
                val at = p.backupAt
                val old = at == null || model.realToday.epochDay - at.epochDay > 30
                Sub(if (at == null) "ещё не сохранялась" else "последняя: ${dayMonth(at)} ${at.y}", color = if (old) C.amber else C.muted)
            }
        }
        Sub("Все данные одним файлом. Сохраните его туда, где не потеряется: в «Загрузки», на компьютер или в своё облако. По нему можно вернуть всё на новом телефоне.", size = 13)
        if (model.backup == null) Note("На этом устройстве сохранение в файл пока недоступно.", "info")
        else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Btn2("Сохранить копию", height = 42, size = 14) { model.exportBackup { ok -> msg = if (ok) "Копия сохранена" else null } }
                Btn2("Восстановить", height = 42, size = 14) {
                    model.readBackup { r -> when (r) {
                        is BackupRead.Ok -> { found = r.profile; msg = null }
                        is BackupRead.Fail -> { found = null; msg = r.reason }
                        BackupRead.Cancel -> {}
                    } }
                }
            }
        }
        msg?.let { Sub(it, color = if (it == "Копия сохранена") C.green else C.red) }
        found?.let { f ->
            InfoBox {
                T("В копии" + (f.backupAt?.let { " от ${dayMonth(it)} ${it.y}" } ?: "") + ":", 14, 700)
                Sub(listOf("работ: ${f.jobs.size}", "платежей: ${f.bills.size}", "кредитов: ${f.loans.size}", "счетов: ${f.accounts.size}", "операций: ${f.ops.size}").joinToString(" · "))
                Sub("Текущие данные заменятся данными из копии.", color = C.amber)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Btn2("Заменить", height = 42, size = 14) { model.restore(f); found = null; msg = "Данные восстановлены из копии" }
                Btn2("Отмена", height = 42, size = 14) { found = null }
            }
        }
    }
}
