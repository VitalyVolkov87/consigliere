package com.wolfpaw.consigliere.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.wolfpaw.consigliere.core.*

/** Что открыть с экрана «Сейчас». */
interface NowActions {
    fun add(kind: String = "spend", date: Date? = null, account: String? = null)
    fun op(id: String)
    fun flow(f: Flow)
    fun accounts()
    fun data()
    fun howCalc(part: Int?)
    fun choice(partStart: Date, mode: String?)
    fun startOwn()
}

/**
 * «Сейчас» (макеты Main, MainPeriod, MainOverspend, MainOverspendBig, MainPast, Demo).
 * [part] — выбранная часть месяца или null (весь месяц); [monthShift] — просмотр соседних месяцев стрелками.
 */
@Composable
fun NowScreen(model: AppModel, part: Int?, onPart: (Int?) -> Unit, monthShift: Int, onMonth: (Int) -> Unit, act: NowActions) {
    val profile = model.profile
    val engine = remember(profile) { model.engine }
    val today = model.today
    val view = remember(monthShift, today) { var ym = today.ym; repeat(kotlin.math.abs(monthShift)) { ym = if (monthShift > 0) ym.next() else ym.prev() }; ym }
    val now = remember(profile, view) { engine.now(today, view) }
    val canPrev = engine.plan.first().ym < view
    val canNext = engine.plan.last().ym > view
    Column(Modifier.fillMaxSize()) {
        if (profile.demo) DemoBanner(act::startOwn)
        Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(start = 16.dp, end = 12.dp, top = 14.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            IBtn("back", color = if (canPrev) C.text else C.faint, onClick = { if (canPrev) { onPart(null); onMonth(monthShift - 1) } })
            T(monthTitle(view), 17, 800, modifier = Modifier.weight(1f), align = TextAlign.Center, lines = 1)
            IBtn("chev", color = if (canNext) C.text else C.faint, onClick = { if (canNext) { onPart(null); onMonth(monthShift + 1) } })
            DataBtn(act::data)
        }
        Body(gap = 8) {
            PeriodStrip(now, engine, part, onPart)
            val p = part?.takeIf { it in now.parts.indices }
            if (p == null) {
                MonthTop(now) { act.howCalc(null) }
                OverspendCard(now, engine, act)
                Fresh(now, profile, "все платежи ${GEN[now.month.ym.m - 1]} уже вычтены")
                FeedHead("${MONTHS[now.month.ym.m - 1]} по периодам") { act.add() }
                PartsCard(now, onPart)
                Upcoming(now, profile, act)
            } else {
                PartTop(now, p) { act.howCalc(p) }
                if (p == now.partIndex) OverspendCard(now, engine, act)
                val fixedNames = now.flows.filter { it.kind != Flow.Kind.INCOME && now.parts[p].contains(it.date) && it.date > now.today }.map { it.title.lowercase() }.distinct()
                Fresh(now, profile, if (fixedNames.isEmpty()) "все платежи ${GEN[now.month.ym.m - 1]} уже вычтены" else fixedNames.take(2).joinToString(" и ") + " уже вычтены")
                FeedHead("${partLong(now.parts[p])} по дням") { act.add() }
                PartFeed(now, profile, p, act)
            }
        }
        AccountsStrip(now, act::accounts)
    }
}

@Composable
private fun DemoBanner(onStart: () -> Unit) {
    Row(Modifier.fillMaxWidth().background(C.bannerBg).padding(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Ic("book", C.amber, 18)
        Row(Modifier.weight(1f)) {
            androidx.compose.foundation.text.BasicText(
                androidx.compose.ui.text.buildAnnotatedString {
                    pushStyle(androidx.compose.ui.text.SpanStyle(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)); append("Учебный пример."); pop()
                    append(" Нажимайте что угодно — это выдуманная семья.")
                },
                style = androidx.compose.ui.text.TextStyle(color = C.bannerText, fontSize = androidx.compose.ui.unit.TextUnit(13f, androidx.compose.ui.unit.TextUnitType.Sp), fontFamily = LocalInter.current),
            )
        }
        Pill("Начать своё", bg = C.amber, fg = Color(0xFF1A1405), onClick = onStart)
    }
}

/** Слева — весь месяц, справа — части между выплатами и линия месяца с выплатами и сегодняшним днём. */
@Composable
private fun PeriodStrip(now: Now, engine: Engine, sel: Int?, onPick: (Int?) -> Unit) {
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        val monOn = sel == null
        Column(Modifier.width(104.dp).fillMaxHeight().clip(RoundedCornerShape(14.dp)).background(if (monOn) C.primary else C.selected)
            .clickable { onPick(null) }.padding(horizontal = 10.dp, vertical = 6.dp), verticalArrangement = Arrangement.Center) {
            val fg = if (monOn) Color.White else C.soft
            T("весь ${monthLow(now.month.ym)}", 11, color = fg.copy(alpha = .85f), lines = 1)
            T(money(if (now.isPast) now.monthLife - now.spentMonth else now.monthLeft), 17, 700, fg, lines = 1)
            T(if (now.isFuture) "на жизнь" else "осталось", 10, color = fg.copy(alpha = .75f))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                now.parts.forEachIndexed { i, p ->
                    val on = sel == i
                    val past = now.closed(i)
                    val left = now.partLeft(i)
                    val col = when { past -> C.muted; left < 0 -> C.red; else -> C.text }
                    Column(Modifier.weight(p.days.toFloat()).clip(RoundedCornerShape(12.dp)).background(if (on) C.selected else C.surface)
                        .border(2.dp, if (on) C.accent else C.line, RoundedCornerShape(12.dp)).clickable { onPick(i) }.padding(horizontal = 7.dp, vertical = 4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                            T(partShort(p), 11, color = C.muted, lines = 1)
                            if (past) Ic("check", C.green, 11, 3f)
                        }
                        T(money(if (past) maxOf(0L, left) else left), 14, 700, col, lines = 1)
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
    val pays = now.parts.drop(1).map { p ->
        val f = now.flows.firstOrNull { it.date == p.start && it.kind == Flow.Kind.INCOME && (it.title.startsWith("Зарплата") || it.title.startsWith("Аванс")) }
        p.start.d to (if (f?.title?.startsWith("Аванс") == true) "аванс" else "зарплата")
    }
    BoxWithConstraints(Modifier.fillMaxWidth().height(36.dp)) {
        val w = maxWidth
        fun x(d: Int) = w * ((d - 1f) / ym.days)
        val td = when { now.isPast -> ym.days; now.isFuture -> 1; else -> now.today.d }
        Canvas(Modifier.fillMaxSize()) {
            val px = size.width; fun xp(d: Int) = px * (d - 1f) / ym.days
            val y = 19.dp.toPx()
            drawRoundRect(C.line, Offset(0f, y - 2.dp.toPx()), Size(px, 4.dp.toPx()), CornerRadius(2.dp.toPx()))
            if (!now.isFuture) drawRoundRect(C.faint, Offset(0f, y - 2.dp.toPx()), Size(xp(td), 4.dp.toPx()), CornerRadius(2.dp.toPx()))
            pays.forEach { (d, _) -> drawCircle(C.bg, 7.dp.toPx(), Offset(xp(d), y)); drawCircle(C.green, 5.dp.toPx(), Offset(xp(d), y)) }
            if (!now.isPast && !now.isFuture) drawRoundRect(C.accent, Offset(xp(td) - 1.5.dp.toPx(), 13.dp.toPx()), Size(3.dp.toPx(), 12.dp.toPx()), CornerRadius(1.5.dp.toPx()))
        }
        pays.forEach { (d, t) -> Box(Modifier.offset(x = x(d) - 40.dp, y = (-1).dp).width(80.dp)) { T("$t $d", 10, 600, C.green, Modifier.fillMaxWidth(), TextAlign.Center, 1) } }
        if (!now.isPast && !now.isFuture) Box(Modifier.offset(x = x(td) - 30.dp, y = 23.dp).width(60.dp)) { T("сегодня", 10, 600, C.accent, Modifier.fillMaxWidth(), TextAlign.Center, 1) }
    }
}

@Composable
private fun BigSum(text: String, color: Color = C.text, onClick: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.clickable(onClick = onClick)) {
        T(text, 40, 800, color, spacing = (-0.0125).em, lines = 1)
        Ic("info", C.accent, 18)
    }
}

@Composable
private fun SpentBar(fraction: Float, left: String, right: String, over: Boolean = false) {
    Column(Modifier.padding(top = 8.dp)) {
        Bar(fraction, if (over) C.red else C.spent, 10)
        Row(Modifier.fillMaxWidth().padding(top = 4.dp)) { Sub(left, Modifier.weight(1f)); Sub(right) }
    }
}

@Composable
private fun MonthTop(now: Now, onClick: () -> Unit) {
    Column(Modifier.padding(horizontal = 4.dp).clickable(onClick = onClick)) {
        val m = now.month.ym
        when {
            now.isFuture -> {
                BigSum("${money(now.monthLife)} ₽", onClick = onClick)
                Sub("будет на жизнь в ${PREP[m.m - 1]}", size = 14)
                SpentBar(0f, "ещё не начался", now.parts.joinToString(" · ") { "${partShort(it)} — ${money(it.allotted)}" })
            }
            now.isPast -> {
                val left = now.monthLife - now.spentMonth
                BigSum("${money(left)} ₽", if (left < 0) C.red else C.text, onClick)
                Sub(if (left >= 0) "осталось от ${money(now.monthLife)} на жизнь в ${PREP[m.m - 1]}" else "перерасход в ${PREP[m.m - 1]}", size = 14)
                SpentBar(now.spentMonth.toFloat() / maxOf(1L, now.monthLife), "потрачено ${money(now.spentMonth)}", "месяц прошёл", left < 0)
            }
            else -> {
                BigSum("${money(now.monthLeft)} ₽", if (now.monthLeft < 0) C.red else C.text, onClick)
                Sub("осталось на жизнь в ${PREP[m.m - 1]} из ${money(now.monthLife)}", size = 14)
                val right = now.parts.indices.filter { !now.closed(it) }.mapIndexed { k, i ->
                    val p = now.parts[i]; (if (k == 0) "до ${p.end.d}-го — " else "с ${p.start.d}-го — ") + money(now.partLeft(i))
                }.joinToString(" · ")
                SpentBar(now.spentMonth.toFloat() / maxOf(1L, now.monthLife), "потрачено ${money(now.spentMonth)}", right, now.monthLeft < 0)
            }
        }
    }
}

@Composable
private fun PartTop(now: Now, i: Int, onClick: () -> Unit) {
    val p = now.parts[i]; val left = now.partLeft(i)
    Column(Modifier.padding(horizontal = 4.dp).clickable(onClick = onClick)) {
        BigSum("${money(left)} ₽", if (left < 0) C.red else C.text, onClick)
        Sub(when {
            now.closed(i) -> if (left >= 0) "сэкономлено с ${partLong(p)} — перенесено вперёд" else "перерасход ${partLong(p)} — перенесён"
            left < 0 -> "перерасход до ${dayMonth(p.end)}"
            else -> "можно потратить до ${dayMonth(p.end)}"
        }, size = 14)
        SpentBar(now.spent[i].toFloat() / maxOf(1L, p.allotted), "потрачено ${money(now.spent[i])}", "выделено ${money(p.allotted)}", left < 0)
    }
}

@Composable
private fun Fresh(now: Now, profile: Profile, tail: String) {
    val r = profile.reconciledAt
    val head = if (r == null) "Остатки ещё не сверялись" else "Остатки сверены ${relDay(r, now.today)}"
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Ic(if (r == null) "info" else "check", if (r == null) C.muted else C.green, 14, 2.6f)
        T("$head · $tail", 12, color = C.muted, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun FeedHead(title: String, onAdd: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        H2(title, Modifier.weight(1f))
        Pill("Операция", "plus", C.primary, Color.White, onClick = onAdd)
    }
}

private fun incomesIn(now: Now, p: Part) = now.flows.filter { it.kind == Flow.Kind.INCOME && p.contains(it.date) }

@Composable
private fun PartsCard(now: Now, onPick: (Int?) -> Unit) {
    CardBox(gap = 0, padV = 2, padH = 12) {
        now.parts.forEachIndexed { i, p ->
            val past = now.closed(i); val cur = !past && i == now.partIndex && !now.isFuture
            val left = now.partLeft(i)
            val nOps = now.ops.count { p.contains(it.date) && it.amount < 0 }
            Li(52, divider = i < now.parts.lastIndex, onClick = { onPick(i) }) {
                Dot(if (past) C.faint else if (cur) C.accent else C.green)
                Column(Modifier.weight(1f)) {
                    T("${partLong(p)} · " + if (past) "прошёл" else if (cur) "сейчас" else "впереди", 15, if (cur) 700 else 400)
                    when {
                        past -> Sub(if (left >= 0) "уложились: ${money(now.spent[i])} из ${money(p.allotted)} · ${ops(nOps)}" else "перерасход ${money(-left)} · ${ops(nOps)}")
                        cur -> androidx.compose.foundation.text.BasicText(androidx.compose.ui.text.buildAnnotatedString {
                            append("потрачено ${money(now.spent[i])} из ${money(p.allotted)} · " + if (left >= 0) "можно ещё " else "перерасход ")
                            pushStyle(androidx.compose.ui.text.SpanStyle(color = if (left >= 0) C.text else C.red, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold))
                            append(money(kotlin.math.abs(left))); pop()
                        }, style = androidx.compose.ui.text.TextStyle(color = C.muted, fontSize = androidx.compose.ui.unit.TextUnit(13f, androidx.compose.ui.unit.TextUnitType.Sp), fontFamily = LocalInter.current, fontFeatureSettings = "tnum"))
                        else -> {
                            val inc = incomesIn(now, p).joinToString(", ") { f -> (if (f.title.startsWith("Аванс")) "аванс" else if (f.title.startsWith("Зарплата")) "зарплата" else if (f.title.startsWith("Отпускные")) "отпускные" else f.title.lowercase()) + " +" + money(f.amount) }
                            Sub("${money(p.allotted)} на жизнь" + if (inc.isNotEmpty()) " · $inc" else "")
                        }
                    }
                }
                Ic("chev", if (cur) C.accent else C.faint, 18)
            }
        }
    }
}

@Composable
private fun Upcoming(now: Now, profile: Profile, act: NowActions) {
    val next = now.flows.filter { it.date > now.today }.take(2)
    if (next.isEmpty()) return
    Lbl("БЛИЖАЙШЕЕ", Modifier.padding(top = 2.dp))
    Column(Modifier.offset(y = (-6).dp)) { next.forEach { f -> FlowOp(f, profile, planned = true, withDate = true) { act.flow(f) } } }
}

/** Плановая строка: доход, платёж, досрочка, цель. */
@Composable
fun FlowOp(f: Flow, profile: Profile, planned: Boolean, withDate: Boolean = false, onClick: (() -> Unit)? = null) {
    val cat = flowCat(f)
    val main = profile.accounts.firstOrNull { it.kind == Account.Kind.OWN }?.name ?: "Карта"
    val income = f.kind == Flow.Kind.INCOME
    val sub = when (f.kind) {
        Flow.Kind.INCOME -> "по расчёту · $main"
        Flow.Kind.PREPAY -> "по плану · уже вычтено"
        Flow.Kind.LOAN -> "по графику" + if (planned) " · уже вычтено" else ""
        Flow.Kind.GOAL -> profile.goals.firstOrNull { it.name == f.title }?.account?.let { "перевод на $it" } ?: "отложить"
        else -> "каждый месяц" + if (planned) " · уже вычтено" else ""
    }
    val title = (if (f.kind == Flow.Kind.GOAL) "В цель «${f.title.removePrefix("Цель «").removeSuffix("»")}»" else f.title) + if (withDate) " · ${dayMonth(f.date)}" else ""
    OpRow(cat.icon, cat.color, tint(cat.color), title, (if (income) "+" else "−") + money(f.amount), sub, if (income) C.green else C.text, planned, onClick)
}

@Composable
fun OpLine(op: Op, profile: Profile, onClick: () -> Unit) {
    val cat = catOf(op.category)
    val main = profile.accounts.firstOrNull { it.kind == Account.Kind.OWN }?.name
    val sub = listOfNotNull(op.category.takeIf { it != op.note }, op.account.takeIf { it != main }).joinToString(" · ")
    OpRow(cat.icon, cat.color, tint(cat.color), op.note.ifBlank { op.category }, (if (op.amount > 0) "+" else "−") + money(kotlin.math.abs(op.amount)), sub,
        if (op.amount > 0 && op.category != "Перевод") C.green else C.text, onClick = onClick)
}

/** Часть по дням: прошлые дни (до вчерашнего) свёрнуты, сегодня — синей чертой, будущие — бледнее. */
@Composable
private fun PartFeed(now: Now, profile: Profile, i: Int, act: NowActions) {
    val p = now.parts[i]
    var open by remember(p.start) { mutableStateOf(false) }
    val opsIn = now.ops.filter { p.contains(it.date) }
    val flowsIn = now.flows.filter { p.contains(it.date) }
    val days = (opsIn.map { it.date } + flowsIn.map { it.date } + listOfNotNull(now.today.takeIf { p.contains(it) })).distinct().sorted()
    val fold = if (p.contains(now.today)) days.filter { it.epochDay < now.today.epochDay - 1 } else emptyList()
    if (fold.isNotEmpty()) {
        val n = opsIn.count { it.date in fold } + flowsIn.count { it.date in fold }
        val sum = opsIn.filter { it.date in fold && it.category != "Перевод" }.sumOf { it.amount }
        Row(Modifier.fillMaxWidth().height(40.dp).clip(RoundedCornerShape(12.dp)).background(C.surface).clickable { open = !open }.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Ic(if (open) "chevu" else "chevd", C.muted, 16)
            val range = "${fold.first().d}–${dayMonth(fold.last())}"
            T(if (open) "Свернуть $range" else "$range · ${ops(n)}", 14, color = C.soft, modifier = Modifier.weight(1f), lines = 1)
            if (!open) T(money(sum, true), 14, 700)
        }
    }
    Column {
        days.filter { open || it !in fold }.forEach { d ->
            val future = d > now.today
            if (d == now.today) TodayLine("СЕГОДНЯ, ${d.d} ${GEN[d.m - 1].uppercase()}")
            else DayHeader(dayHeader(d), onPlus = { act.add(date = d) })
            Column(Modifier.then(if (future) Modifier else Modifier)) {
                flowsIn.filter { it.date == d && it.kind == Flow.Kind.INCOME }.forEach { f -> FlowOp(f, profile, future) { act.flow(f) } }
                opsIn.filter { it.date == d }.forEach { op -> OpLine(op, profile) { act.op(op.id) } }
                flowsIn.filter { it.date == d && it.kind != Flow.Kind.INCOME }.forEach { f -> FlowOp(f, profile, future) { act.flow(f) } }
            }
        }
    }
}

/**
 * Карточка перерасхода текущей части (FIN-OVERSPEND): небольшой — из следующей части, крупный — по дням до узкого месяца.
 * После выбора — короткая строка, нажатие возвращает выбор.
 */
@Composable
private fun OverspendCard(now: Now, engine: Engine, act: NowActions) {
    if (now.isPast || now.isFuture) return
    val i = now.partIndex
    val left = now.partLeft(i)
    if (left >= 0) return
    val over = -left
    val p = now.parts[i]
    val next = now.parts.getOrNull(i + 1)
    val chosen = engine.profile.choices[p.start]
    val shifts = engine.preview(now)
    val small = shifts.size == 1 && shifts[0].label == "part"
    if (chosen != null) {
        val where = when (chosen) { "next" -> "из ${next?.let { partLong(it) } ?: "следующей части"}"; "reserve" -> "из резерва — по всем месяцам плана"; else -> "по дням до ${GEN[shifts.last().start.m - 1]}" }
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(C.redBg).clickable { act.choice(p.start, null) }.padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Ic("info", C.red, 16); T("Перерасход ${money(over)} возьмётся $where", 13, color = C.redText, modifier = Modifier.weight(1f)); T("изменить", 13, 600, C.accent)
        }
        return
    }
    CardBox(bg = C.redBg, gap = 6) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Ic("info", C.red, 18)
            T(if (small) "Перерасход небольшой — из следующей части" else "Перерасход крупный — разойдётся до ${GEN[shifts.lastOrNull()?.start?.m?.minus(1) ?: 0]}", 15, 700, modifier = Modifier.weight(1f))
        }
        if (small && next != null) {
            T("Платежи не пострадают. ${money(over)} — меньше четверти следующей части, поэтому на ${partLong(next)} останется ${money(next.allotted - over)} вместо ${money(next.allotted)}.", 14, color = C.redText)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 2.dp)) {
                Btn2("Так и оставить", bg = C.redBtn, height = 42, size = 14) { act.choice(p.start, "next") }
                Btn2("Взять из резерва", bg = C.redBtn, height = 42, size = 14) { act.choice(p.start, "reserve") }
            }
        } else {
            val lead = if (next != null) "Если вычесть всё из ${partLong(next)}, останется ${money(next.allotted - over)} на ${days(next.days)}. Поэтому ${money(over)} делятся по дням до узкого месяца:"
                else "Это последняя часть месяца, поэтому ${money(over)} делятся по дням до узкого месяца:"
            T(lead, 14, color = C.redText)
            Kv(shifts.map { s ->
                val label = if (s.label == "part") partLong(now.parts.first { it.start == s.start }) else MONTHS[s.start.m - 1]
                val before = if (s.label == "part") now.parts.first { it.start == s.start }.allotted else engine.plan.first { it.ym == s.start.ym }.life + (now.lifeAdj[s.start.ym] ?: 0)
                label to "${money(before)} → ${money(before + s.delta)}"
            })
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 2.dp)) {
                Btn2("Так и сделать", bg = C.redBtn, height = 42, size = 14) { act.choice(p.start, "spread") }
                if (next != null) Btn2("Всё из ${partShort(next)}", bg = C.redBtn, height = 42, size = 14) { act.choice(p.start, "next") }
                else Btn2("Взять из резерва", bg = C.redBtn, height = 42, size = 14) { act.choice(p.start, "reserve") }
            }
        }
    }
}

/** Нижняя строка счетов: можно расплатиться сейчас = свои + свободно на кредитке. */
@Composable
fun AccountsStrip(now: Now, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().background(C.surface)) {
        Divider()
        Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 9.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Sub("Можно расплатиться сейчас", Modifier.padding(bottom = 2.dp)); T("${money(now.canPayNow)} ₽", 17, 700)
                }
                val hasCard = now.accounts.any { it.kind == Account.Kind.CARD }
                Row(Modifier.padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Kvs("свои", money(now.ownMoney), C.text)
                    if (hasCard) { T("+", 12, color = C.muted); Kvs("свободно на кредитке", money(now.freeCredit), C.text) }
                }
                Row(Modifier.padding(top = 1.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (now.savings != 0L) Kvs("накопления", money(now.savings), C.violet)
                    if (hasCard) Kvs("долг по кредитке", money(now.cardDebt), C.red)
                }
            }
            Ic("chevu", C.muted, 20)
        }
    }
}

@Composable
private fun Kvs(k: String, v: String, c: Color) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { T(k, 12, color = C.muted, lines = 1); T(v, 12, 700, c, lines = 1) }
}
