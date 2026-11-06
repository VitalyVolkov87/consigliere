package com.wolfpaw.consigliere.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wolfpaw.consigliere.core.*

/** Цвета — как в макетах (тёмная тема). */
object C {
    val bg = Color(0xFF0D1117); val surface = Color(0xFF161B23); val raised = Color(0xFF1F2530); val line = Color(0xFF262D38)
    val text = Color(0xFFE6EAF1); val muted = Color(0xFF9AA3B2); val faint = Color(0xFF5A6474)
    val accent = Color(0xFF8FA8FF); val primary = Color(0xFF2A4FC2); val selected = Color(0xFF1C2742)
    val green = Color(0xFF4CC38A); val red = Color(0xFFFF8A8E); val violet = Color(0xFFB59BFF); val spent = Color(0xFF7C93F0)
    val amber = Color(0xFFFFC53D); val bannerBg = Color(0xFF3A2F14)
}

private val MONTHS = listOf("Январь", "Февраль", "Март", "Апрель", "Май", "Июнь", "Июль", "Август", "Сентябрь", "Октябрь", "Ноябрь", "Декабрь")
private val SHORT = listOf("янв", "фев", "мар", "апр", "май", "июн", "июл", "авг", "сен", "окт", "ноя", "дек")
private val PREP = listOf("январе", "феврале", "марте", "апреле", "мае", "июне", "июле", "августе", "сентябре", "октябре", "ноябре", "декабре")
private val GEN = listOf("января", "февраля", "марта", "апреля", "мая", "июня", "июля", "августа", "сентября", "октября", "ноября", "декабря")
fun monthTitle(ym: YearMonth) = "${MONTHS[ym.m - 1]} ${ym.y}"
fun monthShort(ym: YearMonth) = "${SHORT[ym.m - 1]} ${ym.y % 100}"
fun dayMonth(d: Date) = "${d.d} ${GEN[d.m - 1]}"

enum class Tab(val title: String) { NOW("Сейчас"), PLAN("План"), GOALS("Цели") }

@Composable
fun App(model: AppModel) {
    var tab by remember { mutableStateOf(Tab.NOW) }
    var sheet by remember { mutableStateOf<String?>(null) }
    val profile = model.profile
    val engine = remember(profile) { model.engine }
    val now = remember(profile) { model.now() }
    if (sheet == "setup") {
        SetupScreen(model.realToday, onCancel = { sheet = null }) { model.startOwn(it); sheet = null; tab = Tab.NOW }
        return
    }
    if (sheet == "edit") {
        SetupScreen(model.today, edit = profile, onCancel = { sheet = null }) { model.startOwn(it); sheet = null }
        return
    }
    Box(Modifier.fillMaxSize().background(C.bg)) {
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        if (profile.demo) DemoBanner { sheet = "setup" }
        Box(Modifier.weight(1f)) {
            when (tab) {
                Tab.NOW -> NowScreen(now, tip = TIPS.firstOrNull { it.first !in profile.tipsSeen }, onTip = { model.tipSeen(it) }, onAdd = { sheet = "add" }, onData = { sheet = "data" }, onAccounts = { sheet = "accounts" }, onOp = { sheet = "op:$it" })
                Tab.PLAN -> PlanScreen(engine.plan, now.lifeAdj) { sheet = "month:$it" }
                Tab.GOALS -> GoalsScreen(now, profile, engine) { sheet = "goal:" + (it ?: "") }
            }
        }
        Row(Modifier.fillMaxWidth().height(64.dp).background(C.surface)) {
            Tab.entries.forEach { t ->
                Box(Modifier.weight(1f).fillMaxHeight().clickable { tab = t }, contentAlignment = Alignment.Center) {
                    Text(t.title, color = if (t == tab) C.accent else C.muted, fontWeight = if (t == tab) FontWeight.Bold else FontWeight.Normal, fontSize = 14.sp)
                }
            }
        }
    }
        when (sheet) {
            "accounts" -> AccountsSheet(now, onClose = { sheet = null }) { model.reconcile(it, now); sheet = null }
            "add" -> AddSheet(now, onClose = { sheet = null }) { amount, acc, cat, note, income ->
                if (income) model.addIncome(amount, acc, note) else model.addSpend(amount, acc, cat, note); sheet = null }
            "data" -> DataSheet(profile, onClose = { sheet = null }, onSetup = { sheet = "setup" }, onEdit = { sheet = "edit" }, onReset = { model.resetToDemo(); sheet = null })
            else -> if (sheet?.startsWith("month:") == true) {
                val k = sheet!!.removePrefix("month:").toInt()
                engine.plan.getOrNull(k)?.let { pm -> MonthSheet(pm, engine.incomes(pm.ym), engine.fixed(pm.ym), now.lifeAdj[pm.ym] ?: 0L) { sheet = null } }
            } else if (sheet?.startsWith("goal:") == true) {
                val g = profile.goals.firstOrNull { it.id == sheet!!.removePrefix("goal:") }
                GoalSheet(g, now, onClose = { sheet = null }, onDelete = { model.deleteGoal(it); sheet = null }) { model.saveGoal(it); sheet = null }
            } else {
                val opId = sheet?.takeIf { it.startsWith("op:") }?.removePrefix("op:")
                val op = profile.ops.firstOrNull { it.id == opId }
                if (op != null) OpSheet(op, onClose = { sheet = null }) { model.deleteOp(op.id); sheet = null }
            }
        }
    }
}

/** «Советы консильери»: по одному, пока не нажали «Понятно». */
val TIPS = listOf(
    "parts" to "Месяц поделён по дням выплат. Нажмите на часть — увидите траты по дням и сколько можно тратить до следующей выплаты.",
    "add" to "Записывайте траты кнопкой «+ Операция». Зарплату и платежи из плана записывать не нужно — они учтены сами.",
    "accounts" to "Раз в неделю нажмите на строку счетов внизу и сверьте остатки с банком — так план не разойдётся с жизнью.",
    "plan" to "Во вкладке «План» — деньги на жизнь по месяцам. Узкий месяц с самой маленькой суммой задаёт ступеньку.",
)

@Composable
fun Advice(text: String, onOk: () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(C.surface).border(1.dp, C.line, RoundedCornerShape(16.dp)).padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            HatIcon(C.amber, 18); Spacer(Modifier.width(8.dp))
            Text("Совет консильери", color = C.amber, fontWeight = FontWeight.Bold, fontSize = 13.sp)
        }
        Spacer(Modifier.height(6.dp))
        Text(text, color = C.text, fontSize = 14.sp)
        Text("Понятно", color = C.accent, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, modifier = Modifier.align(Alignment.End).clickable { onOk() }.padding(top = 6.dp))
    }
}

@Composable
private fun DemoBanner(onStart: () -> Unit) {
    Row(Modifier.fillMaxWidth().background(C.bannerBg).padding(start = 16.dp, end = 10.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Учебный пример", color = Color(0xFFFFE3A3), fontWeight = FontWeight.Bold, fontSize = 13.sp)
            Text("Выдуманная семья — нажимайте что угодно", color = Color(0xFFFFE3A3), fontSize = 12.sp)
        }
        Box(Modifier.clip(RoundedCornerShape(18.dp)).background(C.amber).clickable { onStart() }.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Text("Настроить мой план", color = Color(0xFF1A1405), fontWeight = FontWeight.Bold, fontSize = 13.sp)
        }
    }
}

@Composable
private fun Money(k: Kop, size: Int = 15, color: Color = C.text, bold: Boolean = false) =
    Text(fmtRub(k), color = color, fontSize = size.sp, fontWeight = if (bold) FontWeight.ExtraBold else FontWeight.SemiBold, maxLines = 1)

@Composable
internal fun Muted(s: String, size: Int = 13, modifier: Modifier = Modifier) = Text(s, color = C.muted, fontSize = size.sp, modifier = modifier)

// ---------- Сейчас ----------

@Composable
fun NowScreen(now: Now, tip: Pair<String, String>? = null, onTip: (String) -> Unit = {}, onAdd: () -> Unit, onData: () -> Unit, onAccounts: () -> Unit, onOp: (String) -> Unit) {
    var part by remember { mutableStateOf<Int?>(null) }   // null — весь месяц
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
            Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(monthTitle(now.month.ym), color = C.text, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f), textAlign = TextAlign.Center)
                Box(Modifier.clip(RoundedCornerShape(20.dp)).background(C.raised).clickable { onData() }.padding(horizontal = 14.dp, vertical = 9.dp)) { Text("Мои данные", color = C.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
            }
            if (tip != null) { Advice(tip.second) { onTip(tip.first) }; Spacer(Modifier.height(10.dp)) }
            MonthStrip(now, part) { part = it }
            Spacer(Modifier.height(12.dp))
            if (part == null) MonthTop(now) else PartTop(now, part!!)
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(if (part == null) "${MONTHS[now.month.ym.m - 1]} по периодам" else now.parts[part!!].let { "${it.start.d}–${dayMonth(it.end)} по дням" },
                    color = C.text, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Box(Modifier.clip(RoundedCornerShape(18.dp)).background(C.primary).clickable { onAdd() }.padding(horizontal = 14.dp, vertical = 8.dp)) {
                    Text("+ Операция", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                }
            }
            Spacer(Modifier.height(8.dp))
            if (part == null) PartsList(now) { part = it } else PartFeed(now, part!!, onOp)
            Spacer(Modifier.height(12.dp))
        }
        AccountsStrip(now, onAccounts)
    }
}

@Composable
private fun MonthStrip(now: Now, sel: Int?, onPick: (Int?) -> Unit) {
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Column(Modifier.width(104.dp).fillMaxHeight().clip(RoundedCornerShape(14.dp)).background(if (sel == null) C.primary else C.selected)
            .clickable { onPick(null) }.padding(horizontal = 10.dp, vertical = 6.dp), verticalArrangement = Arrangement.Center) {
            Text("весь месяц", color = C.text.copy(alpha = .85f), fontSize = 11.sp)
            Money(now.monthLeft, 17, Color.White, true)
            Text("осталось", color = C.text.copy(alpha = .75f), fontSize = 10.sp)
        }
        Column(Modifier.weight(1f)) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                now.parts.forEachIndexed { i, p ->
                    val past = i < now.partIndex
                    val left = now.partLeft(i)
                    Column(Modifier.weight(p.days.toFloat()).clip(RoundedCornerShape(12.dp))
                        .background(if (sel == i) C.selected else C.surface)
                        .border(2.dp, if (sel == i) C.accent else C.line, RoundedCornerShape(12.dp))
                        .clickable { onPick(i) }.padding(horizontal = 7.dp, vertical = 4.dp)) {
                        Text("${p.start.d}–${p.end.d}", color = C.muted, fontSize = 11.sp, maxLines = 1)
                        Money(left, 14, if (past) C.muted else if (left < 0) C.red else C.text)
                    }
                }
            }
            Timeline(now)
        }
    }
}

@Composable
private fun Timeline(now: Now) {
    val ym = now.month.ym
    val pays = now.parts.drop(1).map { it.start.d }
    Box(Modifier.fillMaxWidth().height(34.dp)) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width; fun x(d: Int) = (d - 1f) / ym.days * w
            val y = size.height / 2
            drawRoundRect(C.line, Offset(0f, y - 2), Size(w, 4f), CornerRadius(2f))
            drawRoundRect(C.faint, Offset(0f, y - 2), Size(x(now.today.d), 4f), CornerRadius(2f))
            pays.forEach { drawCircle(C.bg, 7.dp.toPx(), Offset(x(it), y)); drawCircle(C.green, 5.dp.toPx(), Offset(x(it), y)) }
            drawRoundRect(C.accent, Offset(x(now.today.d) - 1.5f, y - 6.dp.toPx()), Size(3f, 12.dp.toPx()), CornerRadius(1.5f))
        }
    }
}

@Composable
private fun Bar(fraction: Float, over: Boolean = false) {
    Box(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)).background(C.line)) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).fillMaxHeight().background(if (over) C.red else C.spent))
    }
}

@Composable
private fun MonthTop(now: Now) {
    val m = now.month
    Money(now.monthLeft, 40, C.text, true)
    Muted("осталось на жизнь в ${PREP[m.ym.m - 1]} из ${fmtRub(now.monthLife)}", 14)
    Spacer(Modifier.height(8.dp))
    Bar(now.spentMonth.toFloat() / maxOf(1L, now.monthLife))
    Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
        Muted("потрачено ${fmtRub(now.spentMonth)}", modifier = Modifier.weight(1f))
        Muted(now.parts.drop(now.partIndex).mapIndexed { k, p -> (if (k == 0) "до ${p.end.d}-го — " else "с ${p.start.d}-го — ") + fmtRub(now.partLeft(now.partIndex + k)) }.joinToString(" · "))
    }
    Spacer(Modifier.height(6.dp))
    MovedNote(now)
    Muted("✓ Все платежи месяца уже вычтены · резерв на следующие месяцы — ${fmtRub(m.reserveEnd)}", 12)
}

/** Что перенесено: из прошлых месяцев и из закрытых частей этого месяца (FIN-OVERSPEND). */
@Composable
private fun MovedNote(now: Now) {
    if (now.incoming != 0L) Muted((if (now.incoming < 0) "Учтён перерасход прошлого месяца: " else "Добавлена экономия прошлого месяца: ") + fmtRub(now.incoming), 12)
    now.moved.groupBy { it.label == "part" }.forEach { (inMonth, list) ->
        val total = list.sumOf { it.delta }
        val word = if (total < 0) "перерасход" else "сэкономленное"
        val where = if (inMonth) "из части ${list.joinToString { "${it.start.d}–${dayMonth(it.end)}" }}"
            else "по месяцам до ${monthTitle(list.last().start.ym).lowercase()}"
        Muted("Закрытые части: $word ${fmtRub(kotlin.math.abs(total))} ₽ — $where", 12)
    }
}

@Composable
private fun PartTop(now: Now, i: Int) {
    val p = now.parts[i]; val left = now.partLeft(i)
    Money(left, 40, if (left < 0) C.red else C.text, true)
    Muted(if (left < 0) "перерасход до ${dayMonth(p.end)}" else "можно потратить до ${dayMonth(p.end)}", 14)
    Spacer(Modifier.height(8.dp))
    Bar(now.spent[i].toFloat() / maxOf(1L, p.allotted), left < 0)
    Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
        Muted("потрачено ${fmtRub(now.spent[i])}", modifier = Modifier.weight(1f)); Muted("выделено ${fmtRub(p.allotted)}")
    }
}

@Composable
private fun PartsList(now: Now, onPick: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(C.surface).padding(horizontal = 12.dp)) {
        now.parts.forEachIndexed { i, p ->
            val state = when { i < now.partIndex -> "прошёл"; i == now.partIndex -> "сейчас"; else -> "впереди" }
            Row(Modifier.fillMaxWidth().clickable { onPick(i) }.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(if (i == now.partIndex) C.accent else if (i < now.partIndex) C.faint else C.green))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("${p.start.d}–${dayMonth(p.end)} · $state", color = C.text, fontWeight = if (i == now.partIndex) FontWeight.Bold else FontWeight.Normal, fontSize = 15.sp)
                    Muted("потрачено ${fmtRub(now.spent[i])} из ${fmtRub(p.allotted)}")
                }
                Text("›", color = C.faint, fontSize = 20.sp)
            }
        }
    }
    Spacer(Modifier.height(14.dp))
    Muted("БЛИЖАЙШЕЕ", 12)
    now.flows.filter { it.date > now.today }.take(4).forEach { FlowRow(it) }
}

@Composable
private fun PartFeed(now: Now, i: Int, onOp: (String) -> Unit) {
    val p = now.parts[i]
    val items = now.flows.filter { p.contains(it.date) }.map { Triple(it.date, it, null as String?) } +
        now.ops.filter { p.contains(it.date) }.map { Triple(it.date, Flow(it.date, it.note.ifBlank { it.category }, it.amount, if (it.amount < 0) Flow.Kind.SPEND else Flow.Kind.INCOME), it.id) }
    var day: Date? = null
    items.sortedBy { it.first }.forEach { (d, f, id) ->
        if (d != day) { day = d; Text(dayMonth(d).uppercase() + if (d == now.today) " · СЕГОДНЯ" else "", color = if (d == now.today) C.accent else C.muted, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp)) }
        Box(if (id != null) Modifier.clickable { onOp(id) } else Modifier) { FlowRow(f, planned = d > now.today && id == null) }
    }
}

@Composable
private fun FlowRow(f: Flow, planned: Boolean = false) {
    val income = f.kind == Flow.Kind.INCOME
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp).then(if (planned) Modifier.background(Color.Transparent) else Modifier), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(f.title, color = C.text, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Muted(when (f.kind) { Flow.Kind.SPEND -> "трата"; Flow.Kind.PREPAY, Flow.Kind.GOAL -> "по плану · уже вычтено"; Flow.Kind.INCOME -> if (planned) "по расчёту" else "доход"; else -> if (planned) "по плану · уже вычтено" else "платёж" }, 12)
        }
        Text((if (income) "+" else "−") + fmtRub(kotlin.math.abs(f.amount)), color = if (income) C.green else C.text.copy(alpha = if (planned) .7f else 1f), fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
    }
}

@Composable
private fun AccountsStrip(now: Now, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().background(C.surface).clickable { onClick() }.padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.Bottom) {
            Muted("Можно расплатиться сейчас ", 13); Money(now.canPayNow, 17, C.text, true)
        }
        Muted("свои ${fmtRub(now.ownMoney)} + свободно на кредитке ${fmtRub(now.freeCredit)}", 12)
        Row { Muted("накопления ", 12); Text(fmtRub(now.savings), color = C.violet, fontSize = 12.sp); Muted("   долг по кредитке ", 12); Text(fmtRub(now.cardDebt), color = C.red, fontSize = 12.sp) }
    }
}

// ---------- План ----------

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

// ---------- Цели ----------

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
