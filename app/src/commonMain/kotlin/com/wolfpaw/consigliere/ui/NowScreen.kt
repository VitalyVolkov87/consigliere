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
                    PeriodStrip(now, part, onPart)
                    val p = part?.takeIf { it in now.parts.indices }
                    if (p == null) {
                        MonthTop(now) { act.howCalc(null) }
                        OverspendCard(now, engine, act)
                        if (!now.isPast && !now.isFuture) {
                            val risks = remember(profile) { Radar.risks(engine, today, profile.reconciledAt, profile.backupAt) }
                            RadarCard(risks) { act.radar() }
                        }
                        Fresh(now, profile, "все платежи ${GEN[now.month.ym.m - 1]} уже вычтены")
                        FeedHead("${MONTHS[now.month.ym.m - 1]} по периодам") { act.add() }
                        PartsCard(now, onPart)
                        Upcoming(now, profile, act)
                        if (!now.isPast) Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(C.surface).clickable { act.whatIf() }
                            .padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Ic("bolt", C.accent, 18)
                            Column(Modifier.weight(1f)) { T("Что будет, если…", 15, 700); Sub("купить или погасить досрочно: проверить до записи") }
                            Ic("chev", C.faint, 16)
                        }
                    } else {
                        PartTop(now, p) { act.howCalc(p) }
                        if (p == now.partIndex) OverspendCard(now, engine, act)
                        val fixedNames = now.flows.filter { it.kind != Flow.Kind.INCOME && now.parts[p].contains(it.date) && it.date > now.today }.map { it.title.lowercase() }.distinct()
                        Fresh(now, profile, if (fixedNames.isEmpty()) "все платежи ${GEN[now.month.ym.m - 1]} уже вычтены" else fixedNames.take(2).joinToString(" и ") + " уже вычтены")
                        FeedHead("${partLong(now.parts[p])} по дням") { act.add() }
                        PartFeed(now, profile, p, act)
                    }
                }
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
                    append(" Нажимайте что угодно, все данные выдуманные.")
                },
                style = androidx.compose.ui.text.TextStyle(color = C.bannerText, fontSize = androidx.compose.ui.unit.TextUnit(13f, androidx.compose.ui.unit.TextUnitType.Sp), fontFamily = LocalInter.current),
            )
        }
        Pill("Начать своё", bg = C.amber, fg = Color(0xFF1A1405), onClick = onStart)
    }
}

/**
 * Переключатель «Месяц / части месяца» (замечания 1.07, 2.01).
 * Сверху — кнопки частей по содержимому: каждая читается целиком при любой длине части, при пяти и более
 * частях ряд листается вбок, выбранная часть прокручивается в видимую область.
 * Снизу — шкала месяца в настоящем масштабе: части, точки выплат, черта «сегодня»; нажатие на шкалу выбирает часть
 * этого дня. Подписи выплат — одной строкой под шкалой, поэтому близкие выплаты (25 и 28) не налезают друг на друга.
 */
@Composable
private fun PeriodStrip(now: Now, sel: Int?, onPick: (Int?) -> Unit) {
    val live = !now.isPast && !now.isFuture
    val chips = rememberScrollState()
    val chipX = remember(now.month.ym) { mutableStateMapOf<Int, Int>() }
    LaunchedEffect(sel, chipX[sel ?: -1]) { chipX[sel ?: -1]?.let { chips.scrollTo(maxOf(0, it - 60)) } }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth().horizontalScroll(chips), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            PartChip("Месяц", sel == null, month = true, modifier = Modifier.onGloballyPositioned { chipX[-1] = it.positionInParent().x.toInt() }) { onPick(null) }
            now.parts.forEachIndexed { i, p ->
                PartChip(if (p.days == 1) "${p.start.d}" else partShort(p), sel == i, past = now.closed(i), over = !now.closed(i) && now.partLeft(i) < 0,
                    cur = live && i == now.partIndex, modifier = Modifier.onGloballyPositioned { chipX[i] = it.positionInParent().x.toInt() }) { onPick(i) }
            }
        }
        MonthScale(now, sel, live, onPick)
    }
}

@Composable
private fun PartChip(text: String, on: Boolean, month: Boolean = false, past: Boolean = false, over: Boolean = false, cur: Boolean = false, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val bg = when { on && month -> C.primary; on -> C.selected; else -> C.surface }
    Row(modifier.height(36.dp).clip(RoundedCornerShape(18.dp)).background(bg)
        .border(if (on && !month) 2.dp else 1.dp, if (on) (if (month) C.primary else C.accent) else C.line, RoundedCornerShape(18.dp))
        .clickable(onClick = onClick).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        if (past) Ic("check", C.green, 12, 3f)
        if (cur) Dot(C.accent, 7)
        T(text, 14, if (on) 700 else 500, when { on && month -> Color.White; over -> C.red; past -> C.muted; else -> C.text }, lines = 1)
    }
}

@Composable
private fun MonthScale(now: Now, sel: Int?, live: Boolean, onPick: (Int?) -> Unit) {
    val ym = now.month.ym
    val n = ym.days
    // Выплаты, с которых начинаются части: зарплата, аванс, отпускные.
    val pays = now.parts.drop(1).mapNotNull { p ->
        val f = now.flows.firstOrNull { it.date == p.start && it.kind == Flow.Kind.INCOME && (it.title.startsWith("Зарплата") || it.title.startsWith("Аванс") || it.title.startsWith("Отпускные")) }
        val kind = when { f == null -> "выплата"; f.title.startsWith("Аванс") -> "аванс"; f.title.startsWith("Отпускные") -> "отпускные"; else -> "зарплата" }
        p.start.d to kind
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Canvas(Modifier.fillMaxWidth().height(22.dp).pointerInput(now.parts) {
            detectTapGestures { o ->
                val day = (o.x / size.width * n).toInt().coerceIn(0, n - 1) + 1
                val i = now.parts.indexOfFirst { it.start.d <= day && it.end.d >= day }
                if (i >= 0) onPick(if (sel == i) null else i)
            }
        }) {
            val w = size.width; val y = size.height / 2; val h = 8.dp.toPx(); val gap = 2.dp.toPx()
            fun x(day0: Float) = w * day0 / n
            now.parts.forEachIndexed { i, p ->
                val x0 = x(p.start.d - 1f) + if (i > 0) gap / 2 else 0f
                val x1 = x(p.end.d.toFloat()) - if (i < now.parts.lastIndex) gap / 2 else 0f
                val c = when {
                    sel == i -> C.accent
                    now.closed(i) -> C.line2
                    !now.closed(i) && now.partLeft(i) < 0 -> C.red.copy(alpha = .55f)
                    live && i == now.partIndex -> C.spent.copy(alpha = .6f)
                    else -> C.raised2
                }
                drawRoundRect(c, Offset(x0, y - h / 2), Size(maxOf(2f, x1 - x0), h), CornerRadius(h / 2))
            }
            pays.forEach { (d, _) ->
                drawCircle(C.bg, 5.5.dp.toPx(), Offset(x(d - 1f), y)); drawCircle(C.green, 3.5.dp.toPx(), Offset(x(d - 1f), y))
            }
            if (live) {
                val tx = x(now.today.d - 0.5f)
                drawRoundRect(C.text, Offset(tx - 1.5.dp.toPx(), 0f), Size(3.dp.toPx(), size.height), CornerRadius(1.5.dp.toPx()))
            }
        }
        // Подписи одной строкой: выплаты по порядку, «сегодня» — в конце; ничего не налезает.
        // Одинаковые выплаты вместе: «зарплата 10, 11, 30 · аванс 25, 28».
        val parts = pays.groupBy { it.second }.map { (k, v) -> "$k " + v.joinToString(", ") { it.first.toString() } }
        androidx.compose.foundation.text.BasicText(androidx.compose.ui.text.buildAnnotatedString {
            parts.forEachIndexed { k, s ->
                if (k > 0) append(" · ")
                pushStyle(androidx.compose.ui.text.SpanStyle(color = C.green)); append(s); pop()
            }
            if (live) {
                if (parts.isNotEmpty()) append(" · ")
                pushStyle(androidx.compose.ui.text.SpanStyle(color = C.text, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)); append("сегодня ${now.today.d}"); pop()
            }
        }, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            style = androidx.compose.ui.text.TextStyle(color = C.muted, fontSize = androidx.compose.ui.unit.TextUnit(12f, androidx.compose.ui.unit.TextUnitType.Sp), fontFamily = LocalInter.current, fontFeatureSettings = "tnum"))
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
        // Левая подпись короткая и не сжимается; правая переносится и не выдавливает левую.
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            T(left, 13, color = C.muted, lines = 1)
            T(right, 13, color = C.muted, modifier = Modifier.weight(1f), align = TextAlign.End, lines = 2)
        }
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
                SpentBar(0f, "ещё не начался", if (now.parts.size > 3) "${now.parts.size} частей, суммы ниже" else now.parts.joinToString(" · ") { "${partShort(it)}: ${money(it.allotted)}" })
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
                    val p = now.parts[i]; (if (k == 0) "до ${p.end.d}-го: " else "с ${p.start.d}-го: ") + money(now.partLeft(i))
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
            now.closed(i) -> if (left >= 0) "сэкономлено с ${partLong(p)}, перенесено вперёд" else "перерасход ${partLong(p)}, перенесён"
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
