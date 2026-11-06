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
fun PlanScreen(plan: List<PlanMonth>, adj: Map<YearMonth, Kop> = emptyMap(), onMonth: (Int) -> Unit = {}) {
    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        Text("План", color = C.text, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(vertical = 12.dp))
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(C.surface).padding(12.dp)) {
            Muted("На жизнь в месяц")
            Staircase(plan.take(12))
        }
        Spacer(Modifier.height(10.dp))
        Column(Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(18.dp)).background(C.surface)) {
            val cols = listOf("Месяц", "Доход", "Обязат. и цели", "Резерв ±", "Жизнь")
            Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) { cols.forEachIndexed { i, c -> Text(c, color = C.muted, fontSize = 11.sp, modifier = Modifier.weight(if (i == 0) 0.8f else 1f), textAlign = if (i == 0) TextAlign.Start else TextAlign.End) } }
            Column(Modifier.verticalScroll(rememberScrollState())) {
                plan.forEachIndexed { k, m ->
                    Row(Modifier.fillMaxWidth().background(if (k == 0) C.selected else Color.Transparent).clickable { onMonth(k) }.padding(horizontal = 12.dp, vertical = 10.dp)) {
                        Text(monthShort(m.ym), color = C.text, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.weight(0.8f))
                        Cell(fmtRub(m.income), C.green); Cell(fmtRub(m.fixed), C.text)
                        Cell((if (m.reserveDelta > 0) "+" else "") + fmtRub(m.reserveDelta), if (m.reserveDelta >= 0) C.accent else Color(0xFFF2913F))
                        val a = adj[m.ym] ?: 0L
                        Cell(fmtRub(m.life + a) + if (a != 0L) "*" else "", if (a < 0) Color(0xFFF2913F) else C.green, true)
                    }
                }
            }
        }
        if (adj.isNotEmpty()) Muted("* с переносом перерасхода или экономии прошлых частей: " + adj.entries.sortedBy { it.key }.joinToString { "${monthShort(it.key)} ${if (it.value > 0) "+" else ""}${fmtRub(it.value)}" }, 12, Modifier.padding(top = 6.dp))
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun RowScope.Cell(s: String, c: Color, bold: Boolean = false) =
    Text(s, color = c, fontSize = 14.sp, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal, modifier = Modifier.weight(1f), textAlign = TextAlign.End, maxLines = 1)

@Composable
private fun Staircase(plan: List<PlanMonth>) {
    val max = plan.maxOf { it.life }.toFloat(); val min = plan.minOf { it.life }.toFloat() * 0.85f
    Canvas(Modifier.fillMaxWidth().height(110.dp).padding(vertical = 8.dp)) {
        val w = size.width / plan.size
        fun y(v: Long) = size.height - (v - min) / (max - min) * size.height
        plan.forEachIndexed { i, m ->
            drawLine(C.green, Offset(i * w, y(m.life)), Offset((i + 1) * w, y(m.life)), 6f)
            if (i > 0 && plan[i - 1].life != m.life) drawLine(C.green, Offset(i * w, y(plan[i - 1].life)), Offset(i * w, y(m.life)), 6f)
        }
    }
    Row { Muted(monthShort(plan.first().ym), 11, Modifier.weight(1f)); Muted(monthShort(plan.last().ym), 11) }
}

@Composable
fun GoalsScreen(now: Now, profile: Profile, engine: Engine, onGoal: (String?) -> Unit = {}) {
    val lm = engine.loanMonths
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
        Text("Цели", color = C.text, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(vertical = 12.dp))
        val debt = -now.accounts.filter { it.kind == Account.Kind.CARD }.sumOf { it.balance } + profile.loans.filter { l -> now.accounts.none { it.name == l.name } }.sumOf { it.balance }
        val money = now.ownMoney + now.savings
        Card {
            Text("Капитал сейчас, ${dayMonth(now.today)}: ${fmtRub(money - debt)} ₽", color = C.text, fontWeight = FontWeight.Bold)
            Muted("деньги ${fmtRub(money)} минус долги ${fmtRub(debt)}")
        }
        if (profile.loans.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Card {
                Text("Погасить кредиты", color = C.text, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Muted("досрочно ${fmtRub(profile.prepay)} в месяц · в порядке списка")
                profile.loans.forEachIndexed { i, l ->
                    val closed = lm.firstOrNull { it.balances[i] == 0L }?.ym
                    Row(Modifier.fillMaxWidth().padding(top = 10.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text("${i + 1}. ${l.name} · ${l.rateBp / 100},${(l.rateBp % 100).toString().padStart(2, '0')}%", color = C.text)
                            Muted(if (closed != null) "закроется: ${monthShort(closed)}" else "дольше горизонта плана")
                        }
                        Money(l.balance, 15, if (i == 0) C.red else C.accent)
                    }
                }
            }
        }
        profile.goals.forEach { g ->
            Spacer(Modifier.height(10.dp))
            Box(Modifier.clickable { onGoal(g.id) }) {
                Card {
                    Text(g.name, color = C.text, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Muted("по ${fmtRub(g.monthly)} в месяц до ${monthShort(g.until)}" + (g.account?.let { " · $it" } ?: ""))
                }
            }
        }
        Text("+ Цель", color = C.accent, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, modifier = Modifier.clickable { onGoal(null) }.padding(vertical = 14.dp))
        Muted("Цель — это отложить определённую сумму каждый месяц. Она вычитается из денег на жизнь, как обязательный платёж.", 12)
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun Card(content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(C.surface).padding(14.dp), content = content)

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
