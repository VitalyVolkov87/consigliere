package com.wolfpaw.consigliere.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.zIndex
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.wolfpaw.consigliere.core.*

private fun pctText(bp: Int) = "${bp / 100}," + (bp % 100).toString().padStart(2, '0').trimEnd('0').ifEmpty { "0" } + "%"
private fun ymLong(ym: YearMonth) = "${GEN[ym.m - 1]} ${ym.y}"
private fun ymShortDate(ym: YearMonth) = "${SHORT[ym.m - 1]}\n${ym.y}"

/** Что известно о целях для экрана и листов. */
class GoalsData(val engine: Engine, val now: Now) {
    val p = engine.profile
    val plan = PlanData(engine, now)
    val debtNow: Kop = p.loans.filter { it.openOn(now.today) }.sumOf { it.balance } + now.accounts.filter { a -> a.kind == Account.Kind.CARD && p.loans.none { it.name == a.name } }.sumOf { -it.balance }
    val moneyNow: Kop = now.ownMoney + now.savings
    val allClosed: YearMonth? = engine.allLoansClosed
    val capitalPlus: YearMonth? = plan.months.firstOrNull { m -> capital(plan, m).third >= 0 }?.ym
    fun balanceOf(acc: String?) = now.accounts.firstOrNull { it.name == acc }?.balance ?: 0L
    fun goalHave(g: Goal) = if (g.account != null) balanceOf(g.account) else g.have
    /** Подушка: цель, начало (месяц после закрытия кредитов), взнос (освободившиеся платежи), когда наберётся. */
    data class Cushion(val target: Kop, val have: Kop, val start: YearMonth, val monthly: Kop, val done: YearMonth)
    val cushion: Cushion? = if (p.cushionMonths <= 0 && p.cushionTarget <= 0) null else if (GoalKey.CUSHION in engine.goalKeys) {
        val done = engine.goalCloses(GoalKey.CUSHION) ?: plan.months.last().ym
        Cushion(engine.cushionTargetSum, balanceOf(p.cushionAccount), p.cushionFrom ?: now.month.ym, engine.allocOf(now.month.ym)?.of(GoalKey.CUSHION) ?: 0L, done)
    } else {
        val start = (allClosed ?: now.month.ym).next()
        // Расходы месяца: деньги на жизнь и все обязательные платежи (кредиты, карты, регулярные).
        val target = if (p.cushionTarget > 0) p.cushionTarget else ((now.month.life + engine.mandatory(now.month.ym)) * p.cushionMonths + 9_999) / 10_000 * 10_000
        val have = balanceOf(p.cushionAccount)
        val monthly = maxOf(rub(1_000), p.loans.filter { it.closedOn == null }.sumOf { it.paymentOn(now.today) } + p.prepay)
        var ym = start; var acc = have; while (acc < target) { acc += monthly; if (acc < target) ym = ym.next() }
        Cushion(target, have, start, monthly, ym)
    }
}

@Composable
fun GoalsScreen(model: AppModel, engine: Engine, now: Now, open: (SheetReq) -> Unit) {
    val d = remember(engine, now) { GoalsData(engine, now) }
    var loansOpen by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        Hdr("Цели") { DataBtn { open(SheetReq("data")) } }
        Body(gap = 10) {
            CardBox(onClick = { open(SheetReq("capital")) }) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Ic("chart", C.green, 22)
                    Column(Modifier.weight(1f)) {
                        T("Капитал сейчас, ${dayMonth(now.today)}: ${money(d.moneyNow - d.debtNow)} ₽", 15, 700)
                        Sub("деньги ${money(d.moneyNow)} минус долги ${money(d.debtNow)}" + (d.capitalPlus?.takeIf { d.moneyNow < d.debtNow }?.let { " · впервые в плюсе в ${PREP[it.m - 1]} ${it.y}" } ?: ""))
                    }
                    Ic("chev", C.faint, 18)
                }
            }
            AllocBlock(model, engine, d, open)
            CapitalForecast(d)
            Lbl("ПО ПОРЯДКУ ДАТ")
            data class Item(val date: YearMonth, val dateLabel: String, val content: @Composable () -> Unit)
            val items = buildList {
                d.p.goals.filter { GoalKey.goal(it.id) !in d.engine.goalKeys }.forEach { g ->
                    val have = d.goalHave(g); val target = if (g.target > 0) g.target else have + g.monthly * (d.plan.months.count { it.ym <= g.until })
                    add(Item(g.until, "${SHORT[g.until.m - 1]}\n${g.until.y}") {
                        TimelineCard(g.icon, C.amber, g.name, money(target), (g.account?.let { "на «$it» " } ?: "") + "${money(have)} из ${money(target)} · по ${money(g.monthly)} в месяц",
                            have.toFloat() / maxOf(1L, target), C.amber) { open(SheetReq("goal", id = g.id)) }
                    })
                }
                if (d.p.loans.isNotEmpty() && GoalKey.PREPAY !in d.engine.goalKeys) add(Item(d.allClosed ?: d.plan.months.last().ym, d.allClosed?.let { ymShortDate(it) } ?: "позже") {
                    LoansCard(d, loansOpen, { loansOpen = !loansOpen }, open)
                })
                d.cushion?.takeIf { GoalKey.CUSHION !in d.engine.goalKeys }?.let { c ->
                    add(Item(c.done, ymShortDate(c.done)) {
                        TimelineCard("shield", C.violet, cushionTitle(d.p), money(c.target),
                            "есть ${money(c.have)} · копить начнём в ${PREP[c.start.m - 1]} ${c.start.y}", c.have.toFloat() / maxOf(1L, c.target), C.violet) { open(SheetReq("cushion")) }
                    })
                }
            }.sortedBy { it.date }
            Column {
                items.forEachIndexed { k, it ->
                    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                        Column(Modifier.width(52.dp).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                            T(it.dateLabel, 12, 700, align = TextAlign.Center)
                            Box(Modifier.width(2.dp).weight(1f).padding(top = 4.dp).background(C.line))
                        }
                        Box(Modifier.weight(1f).padding(start = 8.dp, bottom = 10.dp)) { it.content() }
                    }
                }
            }
            val graceCards = d.p.accounts.filter { it.kind == Account.Kind.CARD && it.card != null }
            if (graceCards.isNotEmpty()) {
                Lbl("КРЕДИТНЫЕ КАРТЫ")
                graceCards.forEach { a -> CardGoalRow(engine, now, a) { open(SheetReq("card", account = a.name)) } }
            }
            Lbl("ЕЩЁ НЕ НАСТРОЕНО")
            Todo("chart", "Вложения", "что вам доступно и какой риск готовы нести") { open(SheetReq("invest")) }
            if (d.p.cushionMonths == 0 && d.p.cushionTarget == 0L) Todo("shield", "Подушка", "запас на несколько месяцев жизни") { open(SheetReq("cushion")) }
            Todo("plus", "Своя цель", "машина, ремонт, учёба или что угодно") { open(SheetReq("goal")) }
        }
    }
}

private fun cushionTitle(p: Profile) = if (p.cushionTarget == 0L && p.cushionMonths > 0) "Подушка на ${p.cushionMonths} ${plural(p.cushionMonths, "месяц", "месяца", "месяцев")}" else "Подушка"

private fun goalTitle(p: Profile, key: String) = when (key) {
    GoalKey.CUSHION -> cushionTitle(p)
    GoalKey.PREPAY -> "Досрочка кредитов"
    else -> p.goals.firstOrNull { GoalKey.goal(it.id) == key }?.name ?: key
}

private fun monthYear(ym: YearMonth) = "${MONTHS[ym.m - 1].lowercase()} ${ym.y}"

/** Режим распределения и цели по порядку (задача №40): сумма режима, список со стрелками, когда закроется каждая. */
@Composable
private fun AllocBlock(model: AppModel, engine: Engine, d: GoalsData, open: (SheetReq) -> Unit) {
    val p = d.p
    if (p.goalOrder.isEmpty()) {
        Todo("goal", "Цели по порядку", "подушка, досрочка и накопления: деньги идут в первую по списку") { model.setAllocMode(AllocMode.GOALS) }
        return
    }
    val life = p.allocMode == AllocMode.LIFE
    val shown = if (life) p.lifeTarget else p.goalsBudget
    var amount by remember(p.allocMode, shown) { mutableStateOf(amountText(shown)) }
    CardBox(gap = 8) {
        Seg(listOf("Держать на жизнь", "На цели в месяц"), if (life) 0 else 1) { model.setAllocMode(if (it == 0) AllocMode.LIFE else AllocMode.GOALS) }
        TextIn(amount, { amount = it }, if (life) "на жизнь" else "на цели", number = true, suffix = if (life) "₽ на жизнь в месяц" else "₽ на цели в месяц")
        Sub(if (life) "Всё, что остаётся сверх этой суммы, идёт в цели по порядку. Не хватает: на жизнь меньше, целям 0."
            else "Эта сумма делится по целям по порядку, остальное на жизнь.", size = 12)
        Row { Btn2("Сохранить", height = 42, size = 14) { model.setAllocAmount(parseRub(amount.replace(" ", "")) ?: shown) } }
    }
    Lbl("ЦЕЛИ ПО ПОРЯДКУ")
    // Порядок меняется стрелками или долгим нажатием и перетаскиванием строки; во время перетаскивания список локальный, по отпусканию уходит в данные.
    val keys = engine.goalKeys
    var local by remember(keys) { mutableStateOf(keys) }
    var dragKey by remember { mutableStateOf<String?>(null) }
    var dragDy by remember { mutableStateOf(0f) }
    val density = LocalDensity.current
    var rowPx by remember { mutableStateOf(with(density) { 65.dp.toPx() }) }
    CardBox(gap = 0, padV = 2, padH = 12) {
        local.forEachIndexed { k, gk ->
            key(gk) {
                val closes = engine.goalCloses(gk)
                val icon = when (gk) { GoalKey.CUSHION -> "shield"; GoalKey.PREPAY -> "bolt"; else -> p.goals.firstOrNull { GoalKey.goal(it.id) == gk }?.icon ?: "flag" }
                val target = engine.goalTarget(gk)
                val dragging = dragKey == gk
                Box(Modifier.zIndex(if (dragging) 1f else 0f).offset { IntOffset(0, if (dragging) dragDy.toInt() else 0) }
                    .background(if (dragging) C.raised2 else Color.Transparent)
                    .onSizeChanged { rowPx = it.height.toFloat() }
                    .pointerInput(gk) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = { dragKey = gk; dragDy = 0f },
                            onDrag = { change, delta ->
                                change.consume()
                                dragDy += delta.y
                                val at = local.indexOf(gk)
                                if (dragDy > rowPx / 2 && at < local.lastIndex) { dragDy -= rowPx; local = moveItem(local, at, at + 1) }
                                else if (dragDy < -rowPx / 2 && at > 0) { dragDy += rowPx; local = moveItem(local, at, at - 1) }
                            },
                            onDragEnd = { dragKey = null; dragDy = 0f; model.setGoalOrder(local) },
                            onDragCancel = { dragKey = null; dragDy = 0f; model.setGoalOrder(local) },
                        )
                    }) {
                    Li(64, divider = k < local.size - 1, onClick = {
                        when (gk) { GoalKey.CUSHION -> open(SheetReq("cushion")); GoalKey.PREPAY -> open(SheetReq("strategy")); else -> open(SheetReq("goal", id = GoalKey.goalId(gk))) }
                    }) {
                        Box(Modifier.size(28.dp).clip(CircleShape).background(C.raised), contentAlignment = Alignment.Center) { T("${k + 1}", 13, 700, C.accent) }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            T(goalTitle(p, gk), 15, 700, lines = 1)
                            Sub((if (closes != null) "закроется в ${monthYear(closes)}" else "позже плана") + if (target > 0) " · ${money(target)} ₽" else "", size = 12)
                        }
                        Ic(icon, C.muted, 18)
                        if (k > 0) IBtn("up", 32, 14) { model.moveGoal(gk, -1) } else Spacer(Modifier.size(32.dp))
                        if (k < local.size - 1) IBtn("down", 32, 14) { model.moveGoal(gk, 1) } else Spacer(Modifier.size(32.dp))
                    }
                }
            }
        }
    }
    Sub("Порядок меняется стрелками или долгим нажатием на строку и перетаскиванием.", size = 12)
}

/** Прогноз капитала по месяцам плана: свои деньги и накопления минус долги, с подписями осей и значений (задача №40). */
@Composable
private fun CapitalForecast(d: GoalsData) {
    val ms = d.plan.months
    if (ms.size < 2) return
    val v = ms.map { capital(d.plan, it).third }
    val lo = minOf(v.min(), 0L); val hi = maxOf(v.max(), 0L).coerceAtLeast(lo + 1)
    CardBox(gap = 4, padV = 12, padH = 12) {
        Sub("Капитал по месяцам, тыс. ₽: свои + накопления − долги", size = 12)
        Row(Modifier.fillMaxWidth().height(120.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Column(Modifier.width(40.dp).fillMaxHeight(), verticalArrangement = Arrangement.SpaceBetween, horizontalAlignment = Alignment.End) {
                T(thou(hi), 10, color = C.muted); if (lo < 0) T("0", 10, color = C.muted); T(if (lo < 0) "−" + thou(-lo) else "0", 10, color = C.muted)
            }
            Canvas(Modifier.weight(1f).fillMaxHeight()) {
                val W = size.width; val H = size.height
                fun y(x: Long) = H - (x - lo).toFloat() / (hi - lo) * H
                drawLine(C.line, Offset(0f, y(0)), Offset(W, y(0)), 1f)
                val path = Path(); v.forEachIndexed { i, x -> val px = i * W / (v.size - 1); if (i == 0) path.moveTo(px, y(x)) else path.lineTo(px, y(x)) }
                drawPath(path, C.green, style = Stroke(2.5.dp.toPx()))
                drawCircle(C.green, 4.dp.toPx(), Offset(W, y(v.last())))
                val z = v.indexOfFirst { it >= 0 }; if (z > 0) drawCircle(C.amber, 4.dp.toPx(), Offset(z * W / (v.size - 1), y(v[z])))
            }
        }
        Row(Modifier.fillMaxWidth().padding(start = 46.dp)) {
            T(monthShort(ms.first().ym), 10, color = C.muted, modifier = Modifier.weight(1f))
            T(monthShort(ms[ms.size / 2].ym), 10, color = C.muted, modifier = Modifier.weight(1f), align = TextAlign.Center)
            T(monthShort(ms.last().ym), 10, color = C.muted, modifier = Modifier.weight(1f), align = TextAlign.End)
        }
        Sub("сейчас ${money(v.first())} ₽ → в ${monthShort(ms.last().ym)} ${money(v.last())} ₽" + (d.capitalPlus?.takeIf { v.first() < 0 }?.let { " · в плюсе с ${monthShort(it)}" } ?: ""), size = 12, color = C.text)
    }
}

@Composable
private fun TimelineCard(icon: String, color: Color, title: String, amount: String, sub: String, progress: Float, barColor: Color, onClick: () -> Unit) {
    CardBox(onClick = onClick, gap = 6) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(40.dp).clip(CircleShape).background(C.raised), contentAlignment = Alignment.Center) { Ic(icon, color, 20) }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row { T(title, 16, 700, modifier = Modifier.weight(1f)); T(amount, 14, 700) }
                Sub(sub)
                Bar(progress, barColor, 6, Modifier.padding(top = 4.dp))
            }
            Ic("chev", C.faint, 18)
        }
    }
}

@Composable
private fun LoansCard(d: GoalsData, expanded: Boolean, onToggle: () -> Unit, open: (SheetReq) -> Unit) {
    val p = d.p; val total = p.loans.filter { it.closedOn == null && it.openOn(d.now.today) }.sumOf { it.balance }
    val paid = total - d.plan.loanDebt(d.now.month.ym).sum()
    val order = payoffOrder(p.loans, p.strategy).filter { k -> p.loans[k].closedOn?.let { c -> c > d.now.today } ?: true }
    CardBox(gap = 6) {
        Row(Modifier.clickable { open(SheetReq("strategy")) }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(40.dp).clip(CircleShape).background(C.raised), contentAlignment = Alignment.Center) { Ic("bolt", C.accent, 20) }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                T("Погасить кредиты", 16, 700)
                Sub("${money(total)} · досрочно ${money(p.prepay)} в месяц · " + when (p.strategy) { "rate" -> "сначала дорогие"; "small" -> "сначала маленькие"; "free" -> "освободить платёж"; else -> "свой порядок" })
                Bar(paid.toFloat() / maxOf(1L, total), C.accent, 6, Modifier.padding(top = 4.dp))
            }
            Ic("chev", C.faint, 18)
        }
        if (!expanded) {
            Row(Modifier.fillMaxWidth().clickable(onClick = onToggle), verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f).padding(start = 52.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    order.forEachIndexed { k, i ->
                        val l = p.loans[i]; val c = LOANC[i % LOANC.size]
                        Tag("${k + 1} · ${l.name} → ${d.plan.closes(i)?.let { monthShort(it) } ?: "позже"}", c, c.copy(alpha = .16f))
                    }
                }
                Ic("chevd", C.muted, 18)
            }
        } else {
            order.forEachIndexed { k, i ->
                val l = p.loans[i]; val c = LOANC[i % LOANC.size]
                Li(56, divider = true, onClick = { open(SheetReq("loan", id = "$i")) }) {
                    Box(Modifier.size(24.dp).clip(CircleShape).background(C.raised), contentAlignment = Alignment.Center) { T("${k + 1}", 12, 700, c) }
                    Column(Modifier.weight(1f)) { T(l.name, 15, 700); Sub("${pctText(l.rateBp)} · закроется в ${d.plan.closes(i)?.let { PREP[it.m - 1] + " " + it.y } ?: "срок дольше плана"}") }
                    T(money(d.plan.debt(d.now.month.ym.prev()).getOrNull(i) ?: l.balance), 15, 700, c); Ic("chev", C.faint, 16)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Btn2("Стратегия", size = 14) { open(SheetReq("strategy")) }
                Btn2("Погасить сейчас", size = 14) { open(SheetReq("add:payoff")) }
            }
            Row(Modifier.fillMaxWidth().clickable(onClick = onToggle), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) { Sub("свернуть"); Ic("chevu", C.muted, 14) }
        }
    }
}

private val LOANC = listOf(Color(0xFFFF8A8E), Color(0xFF8FA8FF), Color(0xFFFFC53D), Color(0xFF4CC38A), Color(0xFFB59BFF))

@Composable
private fun Todo(icon: String, title: String, sub: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).drawBehind {
        drawRoundRect(C.line2, style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f))), cornerRadius = CornerRadius(20.dp.toPx()))
    }.clickable(onClick = onClick).padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(C.raised), contentAlignment = Alignment.Center) { Ic(icon, C.accent, 20) }
        Column(Modifier.weight(1f)) { T(title, 16, 700); Sub(sub) }
        Pill("Настроить", fg = C.accent, height = 40, onClick = onClick)
    }
}

// ---------- Стратегия ----------

/** «Как гасить кредиты» (макеты PayoffStrategy, PayoffStrategy2). */
@Composable
fun StrategySheet(model: AppModel, engine: Engine, onClose: () -> Unit) {
    val p = model.profile
    val months = engine.months
    fun run(s: String, extra: Kop = p.prepay) = payoff(p.loans, extra, months, emptyMap(), payoffOrder(p.loans, s), noExtra = { p.noPrepayIn(it) })
    val res = listOf("rate", "small", "free", "custom").associateWith { s -> run(s).let { lm -> (lm.firstOrNull { m -> m.balances.all { it == 0L } }?.ym) to lm.sumOf { it.interest } } }
    val best = res.minByOrNull { it.value.second }?.key
    var prepay by remember { mutableStateOf(amountText(p.prepay)) }
    var from by remember { mutableStateOf(p.prepayFrom) }
    var skip by remember { mutableStateOf(p.prepaySkip) }
    Sheet(onClose, gap = 10) {
        Column { H1("Как гасить кредиты"); Sub("в каком порядке направлять деньги сверх обычных платежей") }
        listOf(Triple("rate", "Сначала дорогие", "досрочка идёт в кредит с самой высокой ставкой"), Triple("small", "Сначала маленькие", "закрываем самый маленький долг, быстрая победа"),
            Triple("free", "Освободить платёж", "сначала тот, что быстрее снимет ежемесячный платёж"), Triple("custom", "Свой порядок", "вы сами расставляете кредиты")).forEachIndexed { k, (s, t, sub) ->
            val on = p.strategy == s
            val (end, int) = res[s]!!
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (on) C.selected else C.surface).border(if (on) 2.dp else 0.dp, if (on) C.accent else Color.Transparent, RoundedCornerShape(16.dp))
                .clickable { model.setStrategy(s) }.padding(14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(22.dp).clip(CircleShape).border(2.dp, if (on) C.accent else C.muted, CircleShape), contentAlignment = Alignment.Center) { if (on) Box(Modifier.size(10.dp).clip(CircleShape).background(C.accent)) }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) { Box(Modifier.size(12.dp, 3.dp).background(listOf(C.accent, C.green, C.amber, C.muted)[k])); T(t, 16, 700) }
                    Sub(sub, size = 14)
                    if (s == "custom") Sub(p.loans.joinToString(" → ") { it.name }, size = 14, color = C.text)
                    else Sub("всё закрыто ${end?.let { "в ${monthShort(it)}" } ?: "позже плана"} · проценты ${money(int)}", size = 14, color = C.text)
                    if (s == best && p.loans.size > 1) Tag("выгоднее всего", C.green, C.okBg)
                }
            }
        }
        CardBox(gap = 4, padH = 12) {
            val none = run(p.strategy, 0)
            val cur = run(p.strategy)
            Row { Sub("Долг всего, тыс. ₽", Modifier.weight(1f)); Sub("${monthShort(months.first())} → ${monthShort(months.last())}") }
            Canvas(Modifier.fillMaxWidth().height(110.dp)) {
                val max = maxOf(1L, p.loans.sumOf { it.balance }); val W = size.width; val H = size.height - 8.dp.toPx()
                fun path(lm: List<LoanMonth>) = Path().apply { lm.forEachIndexed { i, m -> val x = i * W / (lm.size - 1); val y = H - m.balances.sum().toFloat() / max * (H - 8.dp.toPx()); if (i == 0) moveTo(x, y) else lineTo(x, y) } }
                drawLine(C.line, Offset(0f, H), Offset(W, H), 1f)
                drawPath(path(none), C.muted, style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 5f))))
                drawPath(path(cur), C.accent, style = Stroke(3.dp.toPx()))
            }
            Sub("пунктир показывает график без досрочки, всё закрыто ${none.firstOrNull { m -> m.balances.all { it == 0L } }?.ym?.let { monthShort(it) } ?: "позже плана"}, проценты ${money(none.sumOf { it.interest })}", size = 12)
        }
        CardBox(gap = 8, padH = 12) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) { Ic("gear", C.accent, 18); T("Сколько направлять досрочно", 15, 700) }
            TextIn(prepay, { prepay = it }, "в месяц", number = true, suffix = "₽ в месяц")
            Sub("Платёж закрытого кредита идёт в следующий, срок сокращается.", size = 12)
            Lbl("Начать с и месяцы без досрочки")
            PrepayMonths(model.today.ym, from, skip, { from = it }, { m -> skip = if (m in skip) skip - m else skip + m })
            Sub("В этих месяцах и до начала в досрочку не идёт ничего, и платежи закрытых кредитов тоже. Деньги остаются на жизнь.", size = 12)
            Row { Btn2("Сохранить", height = 42, size = 14) { model.setPrepayPlan(parseRub(prepay.replace(" ", "")) ?: 0, from, skip) } }
        }
    }
}

/** Строка поля досрочки: «Сразу», «С февраля 2027», «С февраля 2027 · без июля 2027». */
fun prepaySummary(from: YearMonth?, skip: Set<YearMonth>): String {
    val head = from?.let { "С ${GEN[it.m - 1]} ${it.y}" } ?: "Сразу"
    val sk = skip.sorted()
    val tail = when {
        sk.isEmpty() -> ""
        sk.size == 1 -> " · без ${GEN[sk[0].m - 1]} ${sk[0].y}"
        else -> " · без ${sk.size} ${"месяцев"}"
    }
    return head + tail
}

/**
 * Календарь месяцев для досрочки (задача №41): свёрнут в одну строку, по нажатию раскрывается сеткой года «‹ 2027 ›».
 * Режим «Начать с»: нажатие задаёт начальный месяц, повторное — снимает («Сразу»). Режим «Без досрочки»: нажатие исключает месяц и возвращает его.
 * [onSkip] = null — исключать месяцы нельзя (мастер).
 */
@Composable
fun PrepayMonths(today: YearMonth, from: YearMonth?, skip: Set<YearMonth>, onFrom: (YearMonth?) -> Unit, onSkip: ((YearMonth) -> Unit)? = null) {
    val open0 = LocalPickersOpen.current
    var open by remember { mutableStateOf(open0) }
    var year by remember { mutableStateOf((from ?: today).y) }
    var skipMode by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth().height(46.dp).clip(RoundedCornerShape(12.dp)).background(C.raised)
            .border(if (open) 2.dp else 0.dp, if (open) C.accent else Color.Transparent, RoundedCornerShape(12.dp)).clickable { open = !open }.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Ic("cal", C.accent, 18)
            T(prepaySummary(from, skip), 15, modifier = Modifier.weight(1f), lines = 1)
            Ic(if (open) "chevu" else "chevd", C.muted, 16)
        }
        if (open) Well(gap = 6) {
            if (onSkip != null) Seg(listOf("Начать с", "Без досрочки"), if (skipMode) 1 else 0) { skipMode = it == 1 }
            Row(Modifier.fillMaxWidth().height(40.dp), verticalAlignment = Alignment.CenterVertically) {
                EdgeArrow("back", year > today.y) { year-- }
                T("$year", 16, 700, modifier = Modifier.weight(1f), align = TextAlign.Center)
                EdgeArrow("chev", year < today.y + 30) { year++ }
            }
            (1..12).chunked(4).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.forEach { m ->
                        val ym = YearMonth(year, m)
                        val past = ym < today
                        val isFrom = ym == from
                        val skipped = ym in skip
                        val before = from != null && ym < from
                        val tappable = !past || isFrom || skipped
                        val bg = if (isFrom) C.primary else C.raised
                        Box(Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(12.dp)).background(bg)
                            .border(if (skipped) 1.dp else 0.dp, if (skipped) C.red else Color.Transparent, RoundedCornerShape(12.dp))
                            .then(if (tappable) Modifier.clickable { if (skipMode && onSkip != null) onSkip(ym) else onFrom(if (isFrom) null else ym) } else Modifier),
                            contentAlignment = Alignment.Center) {
                            T(SHORT[m - 1], 14, if (isFrom) 700 else 400, if (isFrom) Color.White else if (skipped) C.red else if (past || before) C.faint else C.text, lines = 1)
                        }
                    }
                }
            }
            Sub(if (skipMode) "Красная рамка: в этот месяц досрочки нет." else "Месяцы до выбранного идут без досрочки.", size = 12)
        }
    }
}

// ---------- Кредит ----------

/** Кредит (макеты Loan, LoanCard): долг на сегодня, когда закроется, график. */
@Composable
fun LoanSheet(model: AppModel, engine: Engine, now: Now, i: Int, onClose: () -> Unit, onPay: () -> Unit, onTerms: () -> Unit = {}, onRates: () -> Unit = {}, edit0: Boolean = false) {
    val p = model.profile
    val l = p.loans.getOrNull(i) ?: return
    val lm = engine.loanMonths
    val noPre = remember(p) { payoff(p.loans, 0, engine.months, emptyMap(), payoffOrder(p.loans, p.strategy)) }
    var tab by remember { mutableStateOf(0) }
    var edit by remember { mutableStateOf(edit0) }
    val today = now.today
    // Долг сейчас: остаток после последнего платежа + проценты за прошедшие дни (по ставке каждого дня).
    val debt = engine.loanDebt(i, today)
    val principal = debt.principal; val accrued = debt.accrued; val dd = debt.days
    val end = engine.loanEnd(i); val endNo = loanEndMonth(p.loans, noPre, i)
    val closed = l.closedOn?.takeIf { it <= today }
    Sheet(onClose, gap = 10) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { T(l.name, 20, 800); Sub("${pctText(l.rateOn(today))} · платёж ${money(l.paymentOn(today))} ₽ ${l.day}-го") }
            if (l.closedOn == null) Pill("Условия") { edit = !edit } // закрытый рефинансированием кредит не правится: его долг уже перешёл в новый
        }
        if (edit) LoanEdit(model, i, l) { edit = false }
        if (closed != null) Note(if (l.closedByUser) "Закрыт ${dayMonth(closed)} ${closed.y}. Лежит в архиве." else "Закрыт ${dayMonth(closed)}: остаток погасил новый кредит.", "info")
        LoanFacts(l)
        // Новый кредит до даты получения: долга нет, платить и закрывать нечего (задача №33).
        val notOpen = l.closedOn == null && l.startsOn?.let { it > today } == true
        if (notOpen) Well(gap = 4) {
            Sub("Кредит ещё не получен", size = 14)
            l.startsOn?.let { T("Долг появится ${dayMonth(it)} ${it.y}", 18, 700) }
        } else Well(gap = 4) {
            Row(verticalAlignment = Alignment.CenterVertically) { Sub("Долг на", Modifier.weight(1f), 14); Pill("сегодня, ${dayMonth(today)}", "cal", iconColor = C.accent) }
            T("${money(principal + accrued)} ₽", 30, 800)
            Sub("основной долг ${money(principal)} + проценты за ${days(dd)} ${money(accrued)}", size = 12)
        }
        Well(gap = 6) {
            Row { Sub("Когда\nзакроется", Modifier.width(72.dp)); Sub("с досрочкой ${end?.let { monthShort(it) } ?: "позже плана"} · по графику ${endNo?.let { monthShort(it) } ?: "позже плана"}") }
            Canvas(Modifier.fillMaxWidth().height(70.dp)) {
                val W = size.width; val H = size.height - 6.dp.toPx(); val max = maxOf(1L, l.balance)
                fun path(x: List<LoanMonth>) = Path().apply { x.forEachIndexed { k, m -> val px = k * W / (x.size - 1); val py = H - m.balances[i].toFloat() / max * (H - 6.dp.toPx()); if (k == 0) moveTo(px, py) else lineTo(px, py) } }
                drawLine(C.line, Offset(0f, H), Offset(W, H), 1f)
                drawPath(path(noPre), C.muted, style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 5f))))
                drawPath(path(lm), C.accent, style = Stroke(2.5.dp.toPx()))
                val z = lm.indexOfFirst { it.balances[i] == 0L }; if (z > 0) drawCircle(C.green, 5.dp.toPx(), Offset(z * W / (lm.size - 1), H))
            }
            if (end != null && endNo != null && endNo > end) {
                val mm = (endNo.y - end.y) * 12 + endNo.m - end.m
                Sub("На ${mm} ${plural(mm, "месяц", "месяца", "месяцев")} раньше графика · сбережёте ${money(noPre.sumOf { it.ints.getOrNull(i) ?: 0 } - lm.sumOf { it.ints.getOrNull(i) ?: 0 })} ₽", size = 13, color = C.text)
            }
        }
        Seg(listOf("График", "Изменения условий"), tab) { tab = it }
        if (tab == 0) Column {
            Row(Modifier.fillMaxWidth().height(30.dp), verticalAlignment = Alignment.CenterVertically) {
                listOf("Дата", "Платёж", "Проценты", "Долг").forEachIndexed { k, t -> T(t, 11, 600, C.muted, Modifier.weight(if (k == 0) 1.5f else 1f), if (k == 0) TextAlign.Start else TextAlign.End) }
            }
            // Кредит с датой выдачи: платежи от выдачи до начала плана, посчитанные по графику (задача №33).
            l.history(p.startMonth).filter { (it.pays.firstOrNull() ?: 0) > 0 }.forEach { m ->
                Row(Modifier.fillMaxWidth().height(40.dp), verticalAlignment = Alignment.CenterVertically) {
                    T("${l.day} ${SHORT[m.ym.m - 1]} ${m.ym.y}", 14, color = C.muted, modifier = Modifier.weight(1.5f).padding(start = 4.dp), lines = 1)
                    T(money(m.pays.firstOrNull() ?: 0), 14, color = C.muted, modifier = Modifier.weight(1f), align = TextAlign.End)
                    T(money(m.ints.firstOrNull() ?: 0), 14, color = C.muted, modifier = Modifier.weight(1f), align = TextAlign.End)
                    T(money(m.balances.firstOrNull() ?: 0), 14, color = C.muted, modifier = Modifier.weight(1f).padding(end = 4.dp), align = TextAlign.End)
                }
            }
            lm.filter { it.ym >= now.month.ym && (it.balances[i] > 0 || it.pays.getOrNull(i) ?: 0 > 0) }.take(8).forEach { m ->
                val cur = m.ym == now.month.ym
                Row(Modifier.fillMaxWidth().height(40.dp).background(if (cur) C.selected else Color.Transparent), verticalAlignment = Alignment.CenterVertically) {
                    T("${l.day} ${SHORT[m.ym.m - 1]}", 14, modifier = Modifier.weight(1.5f).padding(start = 4.dp))
                    T(money((m.pays.getOrNull(i) ?: 0) + (m.prepays.getOrNull(i) ?: 0)), 14, modifier = Modifier.weight(1f), align = TextAlign.End)
                    T(money(m.ints.getOrNull(i) ?: 0), 14, color = C.muted, modifier = Modifier.weight(1f), align = TextAlign.End)
                    T(money(m.balances[i]), 14, 600, modifier = Modifier.weight(1f).padding(end = 4.dp), align = TextAlign.End)
                }
            }
            Sub("Платёж включает досрочку этого месяца, если она идёт в этот кредит.", size = 12)
        } else Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            var prevRate = l.rateBp; var prevPay = l.payment
            when (l.mode) {
                LoanMode.ISSUED -> l.issuedOn?.let { Sub("Выдан ${dayMonth(it)} ${it.y}: ${money(l.amount)} ₽ на ${l.termMonths} ${plural(l.termMonths, "месяц", "месяца", "месяцев")}", size = 13) }
                LoanMode.PLANNED -> l.startsOn?.let { Sub("Получу ${dayMonth(it)} ${it.y}: ${money(l.amount)} ₽ на ${l.termMonths} ${plural(l.termMonths, "месяц", "месяца", "месяцев")}", size = 13) }
                LoanMode.BALANCE -> l.startsOn?.let { Sub("Открыт ${dayMonth(it)} ${it.y} рефинансированием", size = 13) }
            }
            l.terms.sortedBy { it.from }.forEach { t ->
                val parts = listOfNotNull(
                    if (t.rateBp != prevRate) "ставка ${pctText(prevRate)} → ${pctText(t.rateBp)}" else null,
                    if (t.payment != prevPay) "платёж ${money(prevPay)} → ${money(t.payment)}" else null)
                Row { T("С ${dayMonth(t.from)} ${t.from.y}", 14, modifier = Modifier.weight(1f)); T(parts.joinToString(", ").ifEmpty { "без изменений" }, 13, color = C.muted) }
                prevRate = t.rateBp; prevPay = t.payment
            }
            if (l.terms.isEmpty()) Sub("Условия не менялись. Ставку, платёж или срок меняет кнопка «Изменить с даты».", size = 13)
            l.closedOn?.let { Sub("Закрыт ${dayMonth(it)} ${it.y}", size = 13) }
            p.prepayOnce.filter { it.loan == i }.forEach { o -> Row { T("${dayMonth(o.date)} · разовая досрочка", 14, modifier = Modifier.weight(1f)); T(money(o.amount), 14, 700) } }
        }
        if (closed == null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Btn2("Изменить с даты", onClick = onTerms); Btn2("Удалить кредит", red = true) { model.deleteLoan(i); onClose() } }
        else Row { Btn2("Удалить кредит", red = true) { model.deleteLoan(i); onClose() } }
        if (closed == null && !notOpen) Btn("Погасить досрочно", onClick = onPay)
        if (closed == null && !notOpen && canRefinance(p, i)) LoanCloseBlock(model, i, onClose)
        if (closed != null && ArchiveEdits.loanReturnable(p, i)) LoanReturnBlock(model, i, l, onClose)
    }
}

/** Что известно о кредите, если есть: счёт списания, дата выдачи или получения, исходная сумма (задача №33). */
@Composable
private fun LoanFacts(l: Loan) {
    val rows = buildList {
        l.account?.let { add("Счёт списания" to it) }
        when (l.mode) {
            LoanMode.ISSUED -> { l.issuedOn?.let { add("Дата выдачи" to "${dayMonth(it)} ${it.y}") }; add("Сумма кредита" to "${money(l.amount)} ₽") }
            LoanMode.PLANNED -> {
                l.startsOn?.let { add("Дата получения" to "${dayMonth(it)} ${it.y}") }; add("Сумма кредита" to "${money(l.amount)} ₽")
                add("Деньги" to if (l.purpose == LoanEntry.BUY) "на покупку" + (l.purposeCategory.takeIf { it.isNotEmpty() }?.let { ": $it" } ?: "") else if (l.purpose == LoanEntry.CASH) "на руки" else "не приходят")
            }
            LoanMode.BALANCE -> {}
        }
    }
    if (rows.isEmpty()) return
    Well(gap = 6) { rows.forEach { (k, v) -> Row(verticalAlignment = Alignment.CenterVertically) { Sub(k, Modifier.weight(1f), 14); T(v, 14, 600, lines = 1) } } }
}

/** Правка данных кредита. Ставка и платёж: исправление ошибки ввода, только пока нет истории условий; дальше «Изменить с даты». */
@Composable
private fun LoanEdit(model: AppModel, i: Int, l: Loan, onDone: () -> Unit) {
    val fixable = l.terms.isEmpty()
    // Остаток кредита с датой выдачи считается по графику, у нового кредита он равен сумме: руками не правится.
    val derived = l.mode != LoanMode.BALANCE
    var bal by remember { mutableStateOf(amountText(l.balance)) }
    var rate by remember { mutableStateOf(pctText(l.rateBp).removeSuffix("%")) }
    var pay by remember { mutableStateOf(amountText(l.payment)) }
    var day by remember { mutableStateOf("${l.day}") }
    var acc by remember { mutableStateOf(l.account) }
    Well(gap = 8) {
        T("Данные кредита", 15, 700)
        Sub(if (fixable) "Исправление ошибки ввода. Если банк изменил условия, нажмите «Изменить с даты»: прошлое не изменится."
            else "Ставку и платёж меняйте кнопкой «Изменить с даты»: прошлое не изменится.", size = 12)
        if (derived) Sub(if (l.mode == LoanMode.ISSUED) "Остаток считается по графику от даты выдачи" else "Долг равен сумме кредита", size = 12)
        if (fixable) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!derived) Column(Modifier.weight(1f)) { Lbl("Остаток сейчас"); TextIn(bal, { bal = it }, number = true, suffix = "₽") }
                Column(Modifier.weight(0.7f)) { Lbl("Ставка"); TextIn(rate, { rate = it }, number = true, suffix = "%") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) { Lbl("Платёж"); TextIn(pay, { pay = it }, number = true, suffix = "₽") }
                Column(Modifier.weight(0.7f)) { Lbl("Число"); TextIn(day, { day = it }, number = true) }
            }
        } else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!derived) Column(Modifier.weight(1f)) { Lbl("Остаток сейчас"); TextIn(bal, { bal = it }, number = true, suffix = "₽") }
            Column(Modifier.weight(0.7f)) { Lbl("Число"); TextIn(day, { day = it }, number = true) }
        }
        val own = model.profile.accounts.filter { it.kind == Account.Kind.OWN }
        if (own.isNotEmpty()) AccChips("Счёт списания · можно не выбирать", own, acc) { acc = if (acc == it) null else it }
        Row { Btn2("Сохранить", height = 42, size = 14) {
            model.fixLoan(i, if (derived) l.balance else parseRub(bal.replace(" ", "")) ?: l.balance, parseRub(rate)?.takeIf { it in 0..100_000 }?.toInt() ?: l.rateBp,
                parseRub(pay.replace(" ", "")) ?: l.payment, day.toIntOrNull()?.coerceIn(1, 31) ?: l.day, acc); onDone() } }
    }
}

// ---------- Цель ----------

private val GOAL_KINDS = listOf(Triple("car", "Машина", C.accent), Triple("home", "Ремонт", C.violet), Triple("plane", "Поездка", C.amber),
    Triple("book", "Учёба", C.green), Triple("gift", "Подарок", C.red), Triple("more", "Другое", C.muted))

/** Цель (макеты GoalEdit, GoalNew): сколько нужно, к какой дате, где копится, по сколько в месяц. */
@Composable
fun GoalSheet2(model: AppModel, now: Now, g: Goal?, onClose: () -> Unit) {
    var icon by remember { mutableStateOf(g?.icon ?: "") }
    var name by remember { mutableStateOf(g?.name ?: "") }
    var target by remember { mutableStateOf(g?.target?.takeIf { it > 0 }?.let { amountText(it) } ?: "") }
    var until by remember { mutableStateOf(g?.until?.let { it.day(1) }) }
    var cal by remember { mutableStateOf(false) }
    val savings = now.accounts.filter { it.kind == Account.Kind.SAVINGS }
    var acc by remember { mutableStateOf(g?.account ?: savings.firstOrNull()?.name) }
    var haveT by remember { mutableStateOf(g?.have?.takeIf { it > 0 }?.let { amountText(it) } ?: "") }
    var ask by remember { mutableStateOf(false) }
    val tgt = parseRub(target.replace(" ", "")) ?: 0L
    // Счёт делят с другой целью или подушкой: сколько денег на нём относится к этой цели, задаёт человек, иначе делится по порядку целей.
    val shared = acc != null && (model.profile.goals.any { it.account == acc && it.id != g?.id } || model.profile.cushionAccount == acc)
    val own = parseRub(haveT.replace(" ", "")) ?: 0L
    val accBal = now.accounts.firstOrNull { it.name == acc }?.balance ?: 0L
    // Цель уже в порядке целей на этом счёте: её доля счёта, как считает расчёт (подушка и другие цели забирают своё первыми).
    val share = remember(g?.id, acc, shared) { if (shared && g != null && g.account == acc && GoalKey.goal(g.id) in model.profile.goalOrder) model.engine.goalHaveStart(GoalKey.goal(g.id)) else null }
    val have = if (acc == null) own else if (shared && own > 0) minOf(own, accBal) else if (shared && share != null) share else accBal
    val start = now.month.ym.let { if (now.today.d > 10) it.next() else it }
    val untilYm = until?.ym
    val n = if (untilYm == null) 0 else maxOf(0, (untilYm.y - start.y) * 12 + untilYm.m - start.m + 1)
    val monthly = if (n > 0 && tgt > have) ((tgt - have + n - 1) / n + 9_999) / 10_000 * 10_000 else 0L
    Sheet(onClose, gap = 10) {
        if (g == null) {
            H1("Новая цель")
            GOAL_KINDS.chunked(3).forEach { row -> Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { row.forEach { (ic, t, c) -> Chip(t, icon == ic, icon = ic, iconColor = c) { icon = ic; if (name.isBlank() || GOAL_KINDS.any { it.second == name }) name = t } } } }
            TextIn(name, { name = it }, "Название")
        } else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(40.dp).clip(CircleShape).background(C.warnBg), contentAlignment = Alignment.Center) { Ic(icon.ifEmpty { "flag" }, C.amber, 20) }
            Box(Modifier.weight(1f)) { TextIn(name, { name = it }) }
        }
        AmountInput(target, { target = it }, label = "Сколько нужно", focus = g == null)
        DateField(until ?: now.today, now.today, cal, { cal = !cal }, "К какой дате") { until = it; cal = false }
        if (savings.isNotEmpty()) {
            Lbl("Где копится")
            CardBox(gap = 0, padV = 2, padH = 12) {
                (savings.map { it.name } + listOf<String?>(null)).forEachIndexed { k, a ->
                    val on = acc == a
                    Li(52, divider = k < savings.size, onClick = { acc = a }) {
                        Ic(if (a == null) "cash" else accIcon(savings.first { it.name == a }).first, if (on) C.accent else C.muted, 18)
                        Column(Modifier.weight(1f)) {
                            T(a ?: "Не на отдельном счёте", 15, if (on) 700 else 400)
                            val busy = model.profile.goals.firstOrNull { it.account == a && it.id != g?.id }
                            Sub(if (a == null) "деньги лежат вместе со своими" else "${money(now.accounts.first { it.name == a }.balance)}" + (busy?.let { " · здесь же копится «${it.name}»" } ?: if (a == model.profile.cushionAccount) " · здесь же подушка" else ""), size = 12)
                        }
                        if (on) Ic("check", C.accent, 18)
                    }
                }
            }
        }
        if (acc == null) Column { Lbl("Уже есть"); TextIn(haveT, { haveT = it }, "0", number = true, suffix = "₽") }
        else if (shared) Column { Lbl("Из денег счёта на эту цель · можно не указывать"); TextIn(haveT, { haveT = it }, "0", number = true, suffix = "₽") }
        if (tgt > 0 && untilYm != null) Well(gap = 6) {
            Kv(listOf((if (acc != null) "Уже есть на «$acc»" else "Уже есть") to money(have), "Осталось отложить" to money(maxOf(0, tgt - have)),
                "По ${money(monthly)} · $n ${plural(n, "раз", "раза", "раз")}, с ${GEN[start.m - 1]}" to "${g?.day ?: 10}-го числа"), total = true)
        } else Sub("Укажите сумму и дату, и я посчитаю, сколько откладывать в месяц.", size = 13)
        Sub("Деньги цели не входят в сумму на жизнь: они вычитаются заранее, как платёж.", size = 13)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (g != null) Btn2("Удалить", "trash", red = true) { ask = true }
            Box(Modifier.weight(1f)) {
                Btn(if (g == null) "Добавить цель" else "Сохранить", tgt > 0 && untilYm != null && name.isNotBlank()) {
                    model.saveGoal(Goal(g?.id ?: model.newKey("g"), name.trim(), monthly, untilYm!!, g?.day ?: 10, acc, tgt, if (acc == null || shared) own else 0, icon.ifEmpty { "flag" })); onClose()
                }
            }
        }
    }
    if (ask && g != null) Dialog({ ask = false }) {
        T("Удалить цель «${g.name}»?", 18, 700)
        Sub("Отложенные деньги останутся на счёте.", size = 14)
        Row { Btn2("Удалить", red = true, bg = C.raised2) { model.deleteGoal(g.id); onClose() } }
        Row(Modifier.fillMaxWidth().height(44.dp).clickable { ask = false }, horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) { T("Отмена", 15, 600) }
    }
}

/** Подушка (макет Cushion, задача №40): месяцы расходов или сумма, где лежит, «копить с», «накопить к». */
@Composable
fun CushionSheet(model: AppModel, engine: Engine, now: Now, onClose: () -> Unit, onNewAccount: () -> Unit = {}) {
    val d = remember(engine, now) { GoalsData(engine, now) }
    val p = model.profile
    var bySum by remember { mutableStateOf(p.cushionTarget > 0) }
    var months by remember { mutableStateOf(p.cushionMonths.takeIf { it > 0 } ?: 3) }
    var sum by remember { mutableStateOf(p.cushionTarget.takeIf { it > 0 }?.let { amountText(it) } ?: "") }
    val savings = now.accounts.filter { it.kind == Account.Kind.SAVINGS }
    var acc by remember { mutableStateOf(p.cushionAccount?.takeIf { n -> savings.any { it.name == n } } ?: savings.firstOrNull()?.name) }
    var fromM by remember { mutableStateOf(p.cushionFrom) }
    var byM by remember { mutableStateOf(p.cushionBy) }
    var fromOpen by remember { mutableStateOf(false) }
    var byOpen by remember { mutableStateOf(false) }
    Sheet(onClose, gap = 10) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) { Ic("shield", C.violet, 22); H1("Подушка") }
        Sub("Запас на случай, если доход пропадёт. Деньги идут в неё по порядку целей.")
        Seg(listOf("Месяцы расходов", "Сумма"), if (bySum) 1 else 0) { bySum = it == 1 }
        if (bySum) TextIn(sum, { sum = it }, "сколько нужно", number = true, suffix = "₽")
        else Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { listOf(3, 6, 12).forEach { m -> Chip("$m ${plural(m, "месяц", "месяца", "месяцев")}", months == m, Modifier.weight(1f)) { months = m } } }
        // Подушки без накопительного счёта нет: деньги должны где-то лежать отдельно от своих. Выберите счёт или заведите новый.
        Lbl("Где лежит")
        if (savings.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { savings.forEach { a -> Chip(a.name, acc == a.name, Modifier.weight(1f), "shield", C.violet) { acc = a.name } } }
        else Note("Подушке нужен накопительный счёт: заведите его, и вернитесь сюда.", "warn")
        Row { Btn2(if (savings.isEmpty()) "Завести накопительный счёт" else "Ещё один счёт", "plus", height = 40, size = 13) { onNewAccount() } }
        DateField((fromM ?: now.month.ym).day(1), now.today, fromOpen, { fromOpen = !fromOpen }, "Копить с", year = true) { fromM = it.ym; fromOpen = false }
        if (fromM != null) Row { Btn2("Копить сразу", height = 40, size = 13) { fromM = null } }
        DateField((byM ?: now.month.ym.next()).day(1), now.today, byOpen, { byOpen = !byOpen }, "Накопить к", year = true) { byM = it.ym; byOpen = false }
        if (byM != null) Row { Btn2("Без срока", height = 40, size = 13) { byM = null } }
        d.cushion?.let { c ->
            val late = byM?.let { b -> c.done > b } == true
            Well(gap = 6) { Kv(listOf("Нужно" to money(c.target), "Уже есть" to money(c.have), "Копить с" to monthTitle(c.start).lowercase(), "Наберётся" to monthTitle(c.done).lowercase())) }
            if (late) Note("К сроку не успеть: наберётся позже ${monthTitle(byM!!).lowercase()}. Поставьте подушку выше в списке целей.", "warn")
        }
        val sumOk = !bySum || (parseRub(sum.replace(" ", "")) ?: 0L) > 0L
        Btn("Сохранить", acc != null && sumOk) { model.setCushionPlan(if (bySum) 0 else months, if (bySum) parseRub(sum.replace(" ", "")) ?: 0 else 0, acc, fromM, byM); onClose() }
    }
}

/** Капитал (по нажатию на карточку): деньги и долги сейчас и по месяцам. */
@Composable
fun CapitalSheet(engine: Engine, now: Now, onClose: () -> Unit) {
    val d = remember(engine, now) { GoalsData(engine, now) }
    Sheet(onClose, gap = 10) {
        H1("Капитал")
        Sub("все деньги минус все долги", size = 14)
        Well { Kv(listOf("Свои деньги" to money(now.ownMoney), "Накопления" to money(now.savings), "Кредиты" to money(-d.p.loans.filter { it.openOn(now.today) }.sumOf { it.balance }),
            "Кредитки вне кредитов" to money(-(d.debtNow - d.p.loans.filter { it.openOn(now.today) }.sumOf { it.balance })), "Капитал" to money(d.moneyNow - d.debtNow)), total = true) }
        d.capitalPlus?.let { Note("По плану капитал станет положительным в ${PREP[it.m - 1]} ${it.y}.", "ok") }
        Sub("По месяцам: «План» → «Капитал».", size = 13)
        Btn("Закрыть", onClick = onClose)
    }
}

/** Вложения (макеты Invest1–4): с чего начать. */
@Composable
fun InvestSheet(onClose: () -> Unit) {
    Sheet(onClose, gap = 10) {
        H1("Вложения")
        Sub("Что вам доступно и какой риск готовы нести. Сначала закрыть дорогие кредиты и собрать подушку: доходность вложений редко выше 20–28% по кредиткам.", size = 14)
        listOf(Triple("safe", "Вклады и накопительные счета", "без риска, ставка известна заранее"), Triple("bank", "ОФЗ", "облигации государства: купон, низкий риск"),
            Triple("chart", "Фонды", "акции и облигации корзиной; риск выше, срок от 3 лет"), Triple("shield", "ИИС", "вычет до 52 000 ₽ в год при взносах")).forEach { (ic, t, s) ->
            Li(56) { Box(Modifier.size(36.dp).clip(CircleShape).background(C.raised), contentAlignment = Alignment.Center) { Ic(ic, C.accent, 18) }; Column(Modifier.weight(1f)) { T(t, 15, 600); Sub(s) } }
        }
        Note("Подробная настройка вложений появится следующим шагом. Приложение не даёт инвестиционных рекомендаций.", "info")
        Btn("Понятно", onClick = onClose)
    }
}
