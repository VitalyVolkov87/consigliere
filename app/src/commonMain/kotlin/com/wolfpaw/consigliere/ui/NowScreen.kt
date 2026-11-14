package com.wolfpaw.consigliere.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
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
    fun radar()
    fun whatIf()
}

/**
 * «Сейчас» (макеты Main, MainPeriod, MainOverspend, MainOverspendBig, MainPast, Demo).
 * [part] — выбранная часть месяца или null (весь месяц); [monthShift] — просмотр соседних месяцев стрелками.
 */
@Composable
fun NowScreen(model: AppModel, part: Int?, onPart: (Int?) -> Unit, monthShift: Int, onMonth: (Int) -> Unit, act: NowActions, topOpen: Boolean = false) {
    val profile = model.profile
    val engine = remember(profile) { model.engine }
    val today = model.today
    val view = remember(monthShift, today) { var ym = today.ym; repeat(kotlin.math.abs(monthShift)) { ym = if (monthShift > 0) ym.next() else ym.prev() }; ym }
    val now = remember(profile, view) { engine.now(today, view) }
    val canPrev = engine.plan.first().ym < view
    val canNext = engine.plan.last().ym > view
    Column(Modifier.fillMaxSize()) {
        if (profile.demo) DemoBanner(act::startOwn)
        model.change?.let { ChangeBanner(it, model::dismissChange) }
        // Направление последнего перехода: от него зависит, откуда въезжает новый месяц.
        var dir by remember { mutableStateOf(0) }
        val go: (Int) -> Unit = { d -> if ((d < 0 && canPrev) || (d > 0 && canNext)) { dir = d; onPart(null); onMonth(monthShift + d) } }
        val goNow by rememberUpdatedState(go)
        Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(start = 16.dp, end = 12.dp, top = 14.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            IBtn("back", color = if (canPrev) C.text else C.faint, onClick = { go(-1) })
            T(monthTitle(view), 17, 800, modifier = Modifier.weight(1f), align = TextAlign.Center, lines = 1)
            IBtn("chev", color = if (canNext) C.text else C.faint, onClick = { go(1) })
            // Скрыть суммы на людях одним нажатием.
            IBtn(if (Privacy.hidden) "eyeoff" else "eye", color = if (Privacy.hidden) C.accent else C.text, onClick = { Privacy.hidden = !Privacy.hidden })
            DataBtn(act::data)
        }
        // Месяцы листаются и стрелками, и сдвигом пальца влево-вправо.
        AnimatedContent(view, Modifier.weight(1f).pointerInput(Unit) {
            var dx = 0f
            detectHorizontalDragGestures(onDragStart = { dx = 0f }, onDragEnd = {
                val limit = 72.dp.toPx()
                if (dx > limit) goNow(-1) else if (dx < -limit) goNow(1)
            }) { _, d -> dx += d }
        }, transitionSpec = {
            if (dir >= 0) slideInHorizontally { it } togetherWith slideOutHorizontally { -it }
            else slideInHorizontally { -it } togetherWith slideOutHorizontally { it }
        }, label = "month") { v ->
            val now = remember(profile, v) { engine.now(today, v) }
            Column(Modifier.fillMaxSize()) {
                Body(gap = 8) {
                    val p = part?.takeIf { it in now.parts.indices }
                    if (p == null) {
                        TopCard(now, null, onPart, topOpen) { act.howCalc(null) }
                        OverspendCard(now, engine, act)
                        if (!now.isPast && !now.isFuture) {
                            val risks = remember(profile) { Radar.risks(engine, today, profile.reconciledAt, profile.backupAt) }
                            // На «Сейчас» — только риски по деньгам; про сверку и копию — в листе радара.
                            RadarCard(risks.filter { it.kind == "short" || it.kind == "move" || it.kind == "minus" }) { act.radar() }
                        }
                        Fresh(now, profile, "все платежи ${GEN[now.month.ym.m - 1]} уже вычтены")
                        Upcoming(now, profile, act)
                        if (!now.isPast) Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(C.surface).clickable { act.whatIf() }
                            .padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Ic("bolt", C.accent, 18)
                            Column(Modifier.weight(1f)) { T("Что будет, если…", 15, 700); Sub("купить или погасить досрочно: проверить до записи") }
                            Ic("chev", C.faint, 16)
                        }
                        // Месяц по дням: прошедшие части свёрнуты строкой, текущая и будущие — по дням.
                        FeedHead("${MONTHS[now.month.ym.m - 1]} по дням") { act.add() }
                        now.parts.indices.forEach { i -> PartFeed(now, profile, i, act, foldAll = now.closed(i)) }
                    } else {
                        TopCard(now, p, onPart, topOpen) { act.howCalc(p) }
                        if (p == now.partIndex) OverspendCard(now, engine, act)
                        val fixedNames = now.flows.filter { it.kind != Flow.Kind.INCOME && it.kind != Flow.Kind.TRANSFER && now.parts[p].contains(it.date) && it.date > now.today }.map { it.title.lowercase() }.distinct()
                        Fresh(now, profile, if (fixedNames.isEmpty()) "все платежи ${GEN[now.month.ym.m - 1]} уже вычтены" else fixedNames.take(2).joinToString(" и ") + " уже вычтены")
                        FeedHead("${partLong(now.parts[p])} по дням") { act.add() }
                        PartFeed(now, profile, p, act)
                    }
                }
            }
        }
        PayStrip(now, act::accounts)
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
                    append(" Нажимайте что угодно, все данные выдуманные.")
                },
                style = androidx.compose.ui.text.TextStyle(color = C.bannerText, fontSize = androidx.compose.ui.unit.TextUnit(13f, androidx.compose.ui.unit.TextUnitType.Sp), fontFamily = LocalInter.current),
            )
        }
        Pill("Начать своё", bg = C.amber, fg = Color(0xFF1A1405), onClick = onStart)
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
private fun Upcoming(now: Now, profile: Profile, act: NowActions) {
    val next = now.flows.filter { it.date > now.today }.take(2)
    if (next.isEmpty()) return
    Lbl("БЛИЖАЙШЕЕ", Modifier.padding(top = 2.dp))
    Column(Modifier.offset(y = (-6).dp)) { next.forEach { f -> FlowOp(f, profile, planned = true, withDate = true) { act.flow(f) } } }
}

/** Плановая строка: доход, платёж, досрочка, цель. */
@Composable
fun FlowOp(f: Flow, profile: Profile, planned: Boolean, withDate: Boolean = false, onClick: (() -> Unit)? = null) {
    val rule = Recurring.idOf(f.ref)?.let { id -> profile.recurring.firstOrNull { it.id == id } }
    // Покупка на деньги нового кредита (задача №33): категория хранится в кредите.
    val buyCat = if (f.ref.startsWith("loanbuy:")) f.ref.removePrefix("loanbuy:").toIntOrNull()?.let { profile.loans.getOrNull(it) }?.purposeCategory?.takeIf { it.isNotEmpty() } else null
    val cat = when {
        buyCat != null -> catOf(buyCat, profile.cats)
        rule != null && rule.kind == RecKind.SPEND && rule.category.isNotEmpty() -> catOf(rule.category, profile.cats)
        rule != null && rule.kind == RecKind.TRANSFER -> catOf("Перевод", profile.cats)
        else -> flowCat(f)
    }
    val main = profile.accounts.firstOrNull { it.kind == Account.Kind.OWN }?.name ?: "Карта"
    val income = f.kind == Flow.Kind.INCOME
    // Приход и покупка нового кредита (задача №33): подпись про кредит, счёт — со счёта кредита.
    val newLoan = if (f.ref.startsWith("loanin:")) f.ref.removePrefix("loanin:").toIntOrNull() else if (f.ref.startsWith("loanbuy:")) f.ref.removePrefix("loanbuy:").toIntOrNull() else null
    val loanAcc = newLoan?.let { profile.loans.getOrNull(it) }?.account?.takeIf { a -> profile.accounts.any { it.name == a } } ?: main
    val sub = if (newLoan != null) ("новый кредит · $loanAcc" + (if (f.kind == Flow.Kind.PAYMENT && planned) " · уже вычтено" else "")) else if (rule != null) recSub(rule, planned) else when (f.kind) {
        Flow.Kind.INCOME -> "по расчёту · $main"
        Flow.Kind.PREPAY -> "по плану · уже вычтено"
        Flow.Kind.LOAN -> "по графику" + if (planned) " · уже вычтено" else ""
        Flow.Kind.GOAL -> profile.goals.firstOrNull { it.name == f.title }?.account?.let { "перевод на $it" } ?: "отложить"
        else -> "каждый месяц" + if (planned) " · уже вычтено" else ""
    }
    val title = (if (f.kind == Flow.Kind.GOAL && rule == null) "В цель «${f.title.removePrefix("Цель «").removeSuffix("»")}»" else f.title) + if (withDate) " · ${dayMonth(f.date)}" else ""
    OpRow(cat.icon, cat.color, tint(cat.color), title, (if (income) "+" else if (f.kind == Flow.Kind.TRANSFER) "" else "−") + money(f.amount), sub, if (income) C.green else C.text, planned, onClick)
}

@Composable
fun OpLine(op: Op, profile: Profile, onClick: () -> Unit) {
    val cat = catOf(op.category, profile.cats)
    val main = profile.accounts.firstOrNull { it.kind == Account.Kind.OWN }?.name
    val sub = listOfNotNull(op.category.takeIf { it != op.note }, op.account.takeIf { it != main }, "возврат".takeIf { op.refundOf.isNotEmpty() }, "чек из ${op.split.size}".takeIf { op.split.isNotEmpty() }).joinToString(" · ")
    OpRow(cat.icon, cat.color, tint(cat.color), op.note.ifBlank { op.category }, (if (op.amount > 0) "+" else "−") + money(kotlin.math.abs(op.amount)), sub,
        if (op.amount > 0 && op.category != "Перевод") C.green else C.text, onClick = onClick)
}

/** Часть по дням: прошлые дни (до вчерашнего) свёрнуты, сегодня — синей чертой, будущие — бледнее. */
@Composable
private fun PartFeed(now: Now, profile: Profile, i: Int, act: NowActions, foldAll: Boolean = false) {
    val p = now.parts[i]
    var open by remember(p.start) { mutableStateOf(false) }
    val opsIn = now.ops.filter { p.contains(it.date) }
    val flowsIn = now.flows.filter { p.contains(it.date) }
    val days = (opsIn.map { it.date } + flowsIn.map { it.date } + listOfNotNull(now.today.takeIf { p.contains(it) })).distinct().sorted()
    val fold = if (foldAll) days else if (p.contains(now.today)) days.filter { it.epochDay < now.today.epochDay - 1 } else emptyList()
    if (fold.isNotEmpty()) {
        val n = opsIn.count { it.date in fold } + flowsIn.count { it.date in fold }
        val sum = opsIn.filter { it.date in fold && it.category != "Перевод" }.sumOf { it.amount }
        Row(Modifier.fillMaxWidth().height(40.dp).clip(RoundedCornerShape(12.dp)).background(C.surface).clickable { open = !open }.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Ic(if (open) "chevu" else "chevd", C.muted, 16)
            val range = if (foldAll) partLong(p) else if (fold.first() == fold.last()) dayMonth(fold.first()) else "${fold.first().d}–${dayMonth(fold.last())}"
            T(if (open) "Свернуть $range" else "$range · ${ops(n)}", 14, color = C.soft, modifier = Modifier.weight(1f), lines = 1)
            if (!open) T(money(sum, true), 14, 700)
        }
    }
    Column {
        days.filter { open || it !in fold }.forEach { d ->
            val future = d > now.today
            if (d == now.today) TodayLine("СЕГОДНЯ, ${d.d} ${GEN[d.m - 1].uppercase()}")
            else DayHeader(dayHeader(d), plus = false)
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
        val where = when (chosen) { "next" -> "из ${next?.let { partLong(it) } ?: "следующей части"}"; "reserve" -> "из резерва: по всем месяцам плана"; else -> "по дням до ${GEN[shifts.last().start.m - 1]}" }
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(C.redBg).clickable { act.choice(p.start, null) }.padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Ic("info", C.red, 16); T("Перерасход ${money(over)} возьмётся $where", 13, color = C.redText, modifier = Modifier.weight(1f)); T("изменить", 13, 600, C.accent)
        }
        return
    }
    CardBox(bg = C.redBg, gap = 6) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Ic("info", C.red, 18)
            T(if (small) "Перерасход небольшой: из следующей части" else "Перерасход крупный: разойдётся до ${GEN[shifts.lastOrNull()?.start?.m?.minus(1) ?: 0]}", 15, 700, modifier = Modifier.weight(1f))
        }
        if (small && next != null) {
            T("Платежи не пострадают. ${money(over)} меньше четверти следующей части, поэтому на ${partLong(next)} останется ${money(next.allotted - over)} вместо ${money(next.allotted)}.", 14, color = C.redText)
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

@Composable
private fun Kvs(k: String, v: String, c: Color) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { T(k, 12, color = C.muted, lines = 1); T(v, 12, 700, c, lines = 1) }
}

/** «Что изменилось»: после правки — в каких месяцах и как поменялись деньги на жизнь. Закрывается крестиком. */
@Composable
private fun ChangeBanner(c: PlanChange, onClose: () -> Unit) {
    var open by remember(c) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().background(C.selected).clickable { open = !open }.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Ic("history", C.accent, 16)
            val first = c.rows.first()
            T("План изменился: ${monthLow(first.first)} ${money(first.second)} → ${money(first.third)}" + if (c.rows.size > 1) " и ещё ${c.rows.size - 1} мес." else "",
                13, 600, C.soft, Modifier.weight(1f), lines = 1)
            IBtn("x", 32, 14, C.muted, C.selected, onClick = onClose)
        }
        if (open) c.rows.take(12).forEach { (ym, a, b) ->
            Row(Modifier.padding(start = 24.dp, top = 2.dp)) { T(monthShort(ym), 12, color = C.muted, modifier = Modifier.width(70.dp)); T("${money(a)} → ${money(b)}", 12, 600, if (b >= a) C.green else C.red) }
        }
    }
}
