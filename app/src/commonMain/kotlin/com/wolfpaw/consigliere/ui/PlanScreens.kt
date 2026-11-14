package com.wolfpaw.consigliere.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.zIndex
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.ui.input.pointer.pointerInput
import com.wolfpaw.consigliere.core.*

/** Наборы плана (макеты PlanLife, PlanAll, PlanLoans, PlanSave, PlanCapital, PlanIncome). */
val PLAN_SETS = listOf("На жизнь", "Все", "Кредиты", "Накопления", "Капитал", "Доходы")

/** Порядок наборов на экране: «Все» первым. Номера наборов в [PLAN_SETS] не меняются. */
val PLAN_ORDER = listOf(1, 0, 2, 3, 4, 5)
const val PLAN_DEFAULT = 1
/** Ключи наборов для файла данных; порядок как в [PLAN_SETS]. */
val PLAN_KEYS = listOf("life", "all", "loans", "savings", "capital", "income")

/** Порядок наборов на экране: сохранённый, недостающие — в обычном порядке. */
fun planOrder(saved: List<String>): List<Int> {
    val known = saved.mapNotNull { k -> PLAN_KEYS.indexOf(k).takeIf { it >= 0 } }.distinct()
    return known + PLAN_ORDER.filter { it !in known }
}

/** Переставить набор с места [from] на место [to]. */
fun <T> moveItem(list: List<T>, from: Int, to: Int): List<T> {
    if (from !in list.indices || to !in list.indices || from == to) return list
    val m = list.toMutableList(); val x = m.removeAt(from); m.add(to, x); return m
}

/** Тысячи для узких столбцов: «104», «6,9», «0». */
fun thou(k: Kop): String { val r = k / 100; return when { r >= 10_000 -> "${(r + 500) / 1000}"; r > 0 -> "${r / 1000},${(r % 1000 + 50) / 100 % 10}"; else -> "0" } }

/** Данные плана по месяцам для всех наборов. */
/** Период таблицы и диаграммы: месяц или год из месяцев плана. */
class Per(val label: String, val months: List<PlanMonth>) {
    val first get() = months.first()
    val last get() = months.last()
    val income: Kop get() = months.sumOf { it.income }
    val fixed: Kop get() = months.sumOf { it.fixed }
    val delta: Kop get() = months.sumOf { it.reserveDelta }
}
fun per(pm: PlanMonth) = Per(monthShort(pm.ym), listOf(pm))

class PlanData(val engine: Engine, val now: Now) {
    val plan = engine.plan
    val cur = now.month.ym
    val months = plan.filter { it.ym >= cur }
    val past = plan.filter { it.ym < cur }
    private val fixedCache = HashMap<YearMonth, List<Flow>>()
    fun fixedOf(ym: YearMonth): List<Flow> = fixedCache.getOrPut(ym) { engine.fixed(ym) }
    fun loans(ym: YearMonth) = fixedOf(ym).filter { it.kind == Flow.Kind.LOAN }.sumOf { it.amount }
    fun prepay(ym: YearMonth) = fixedOf(ym).filter { it.kind == Flow.Kind.PREPAY }.sumOf { it.amount }
    /** Покупка: своя плановая трата (повторяющаяся, например подарки) или покупка в кредит. Остальные платежи — обязательные. */
    fun isBuy(f: Flow) = f.kind == Flow.Kind.PAYMENT && (f.ref.startsWith(Recurring.REF) || f.ref.startsWith("loanbuy:"))
    /** Покупки по плану жизни: повторяющиеся траты и покупка в кредит (они уже в «обязательном»). */
    fun purchasesFixed(ym: YearMonth) = fixedOf(ym).filter { isBuy(it) }.sumOf { it.amount }
    /** Записи-покупки с будущей датой (FIN-PLANNED-SPEND): деньги своей части уже отложены, здесь они только показываются. */
    fun futureBuys(ym: YearMonth): List<Flow> = engine.profile.ops.filter { it.date > now.today && it.date.ym == ym && it.amount < 0 && it.refundOf.isEmpty() }
        .map { Flow(it.date, it.note.ifEmpty { it.category }.ifEmpty { "Покупка" }, -it.amount, Flow.Kind.PAYMENT, "op:${it.id}") }
    /** Столбец «Покупки»: свои плановые траты, покупка в кредит и будущие записи-покупки. */
    fun purchases(ym: YearMonth) = purchasesFixed(ym) + futureBuys(ym).sumOf { it.amount }
    /** Строки столбца [key] месяца [ym] для перечня «Как посчитано». */
    fun itemsOf(key: String, ym: YearMonth): List<Flow> = (fixedOf(ym).filter { matches(key, it) } + (if (key == "purchases") futureBuys(ym) else emptyList())).sortedBy { it.date }
    fun bills(ym: YearMonth) = fixedOf(ym).filter { it.kind == Flow.Kind.PAYMENT && !isBuy(it) }.sumOf { it.amount }
    /** Строка плана относится к столбцу [key] (кредиты, досрочно, покупки, платежи, цели). */
    fun matches(key: String, f: Flow) = when (key) {
        "loans" -> f.kind == Flow.Kind.LOAN
        "prepay" -> f.kind == Flow.Kind.PREPAY
        "purchases" -> isBuy(f)
        "bills" -> f.kind == Flow.Kind.PAYMENT && !isBuy(f)
        else -> f.kind == Flow.Kind.GOAL
    }
    /** Сумма по месяцам периода. */
    fun sum(per: Per, f: (YearMonth) -> Kop): Kop = per.months.sumOf { f(it.ym) }
    fun lifeOf(per: Per): Kop = per.months.sumOf { life(it) }
    /** Доход периода: 0 — зарплата, 1 — аванс, 2 — другое. */
    fun inc(per: Per, k: Int): Kop = per.months.sumOf { incomeSplit(it.ym)[k] }
    fun goals(ym: YearMonth) = fixedOf(ym).filter { it.kind == Flow.Kind.GOAL }.sumOf { it.amount }
    fun life(pm: PlanMonth) = pm.life + (now.lifeAdj[pm.ym] ?: 0)
    /** Узкие месяцы — где резерв ниже всего на ступеньке (конец ступеньки). */
    val narrow: Set<YearMonth> = plan.indices.filter { i -> i + 1 >= plan.size || plan[i + 1].life != plan[i].life }.map { plan[it].ym }.toSet()
    /** Кредитки с льготным периодом: их долг идёт в графиках долга после кредитов (задача №14). */
    val cardNames: List<String> = engine.cards.keys.toList()
    /** Названия всего, что в графиках долга: сначала кредиты, потом кредитки. */
    val debtNames: List<String> = engine.profile.loans.map { it.name } + cardNames
    /** Долг каждого кредита, потом каждой кредитки с льготой на конец месяца. */
    fun debt(ym: YearMonth): List<Kop> =
        (engine.loanMonths.firstOrNull { it.ym == ym }?.balances ?: engine.profile.loans.map { it.balance }) + engine.cardDebts(ym)
    /** Долг только кредитов (без кредиток). */
    fun loanDebt(ym: YearMonth): List<Kop> = debt(ym).take(engine.profile.loans.size)
    /** Взятое по кредиткам и лежащее на своих счетах на конец месяца: в капитале это деньги, долг карты вычитается целиком. */
    fun borrowed(ym: YearMonth): Kop = engine.cardBorrowed(ym)
    /** Месяц, когда долг кредитки [name] закрыт; null — позже плана или долга нет. */
    fun cardCloses(name: String): YearMonth? = engine.cards[name]?.takeIf { it.at(now.today).debt > 0 }?.closedOn(now.today)?.ym
    /** Месяц закрытия кредита [i]. */
    fun closes(i: Int): YearMonth? = engine.loanEnd(i)
    /** Накопления на конец месяца (без процентов): цели и повторяющиеся переводы на накопления и с них, считает [Engine.savings]. */
    fun savings(ym: YearMonth): Map<String, Kop> = engine.savings(now.accounts, now.today, cur, ym)
    fun incomeSplit(ym: YearMonth): List<Kop> {
        val inc = engine.incomes(ym)
        val sal = inc.filter { it.ref.startsWith("salary") || it.ref.startsWith("vacation") }.sumOf { it.amount }
        val adv = inc.filter { it.ref.startsWith("advance") }.sumOf { it.amount }
        return listOf(sal, adv, inc.sumOf { it.amount } - sal - adv)
    }
}

internal fun capital(d: PlanData, pm: PlanMonth): Triple<Kop, Kop, Kop> {
    val money = pm.reserveEnd + d.savings(pm.ym).values.sum() + d.borrowed(pm.ym)
    val debt = d.debt(pm.ym).sum()
    return Triple(money, debt, money - debt)
}

/** Состояние экрана «План»: живёт в [UiState], снимки задают его напрямую. */
class PlanState {
    var years by mutableStateOf(false)
    /** Месяцы, раскрытые на части (наборы «Все» и «На жизнь»). */
    var open by mutableStateOf(emptySet<YearMonth>())
    var showPast by mutableStateOf(false)
    /** Месяц (в «Годах» — его год), для которого рисуется диаграмма набора «Все». null — текущий. */
    var month by mutableStateOf<YearMonth?>(null)
    /** Перетаскивание кнопки набора: номер набора и сдвиг в пикселях; -1 — не тянем. */
    var dragSet by mutableStateOf(-1)
    var dragDx by mutableStateOf(0f)
}

@Composable
fun PlanScreen(
    engine: Engine, now: Now, set: Int, onSet: (Int) -> Unit, onMonth: (YearMonth) -> Unit, onStrategy: () -> Unit,
    st: PlanState = remember { PlanState() }, chartOpen: Boolean = true, onChartOpen: (Boolean) -> Unit = {},
    order: List<Int> = PLAN_ORDER, onOrder: (List<Int>) -> Unit = {}, hidden: List<String> = emptyList(),
    onCell: (YearMonth, String) -> Unit = { _, _ -> }, onCols: () -> Unit = {},
) {
    val d = remember(engine, now) { PlanData(engine, now) }
    Column(Modifier.fillMaxSize()) {
        Hdr("План") {
            Row(Modifier.width(150.dp).clip(RoundedCornerShape(12.dp)).background(C.raised).padding(2.dp)) {
                listOf("Месяцы", "Годы").forEachIndexed { i, t ->
                    val on = (i == 1) == st.years
                    Box(Modifier.weight(1f).height(32.dp).clip(RoundedCornerShape(10.dp)).background(if (on) C.primary else Color.Transparent).clickable { st.years = i == 1 },
                        contentAlignment = Alignment.Center) { T(t, 13, if (on) 700 else 400, if (on) Color.White else C.muted) }
                }
            }
        }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SetChips(order, set, onSet, onOrder, st, onCols)
            PlanChart(d, set, st, chartOpen, onChartOpen, onStrategy)
            PlanGrid(d, set, st, hidden, onMonth, onCell, onCols)
        }
    }
}

// ---------- Кнопки наборов ----------

/** Кнопки наборов: долгое нажатие и перетаскивание меняют порядок; справа значок настройки столбцов. */
@Composable
private fun SetChips(order: List<Int>, set: Int, onSet: (Int) -> Unit, onOrder: (List<Int>) -> Unit, st: PlanState, onCols: () -> Unit) {
    val chips = rememberScrollState()
    val chipX = remember { mutableStateMapOf<Int, Int>() }
    val widths = remember { mutableStateMapOf<Int, Int>() }
    var local by remember(order) { mutableStateOf(order) }
    val gap = with(androidx.compose.ui.platform.LocalDensity.current) { 6.dp.toPx() }
    LaunchedEffect(set, chipX[set]) { if (st.dragSet < 0) chipX[set]?.let { chips.scrollTo(maxOf(0, it - 40)) } }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.weight(1f).horizontalScroll(chips), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            local.forEach { i ->
                key(i) {
                    val dragging = st.dragSet == i
                    Box(Modifier.height(36.dp).zIndex(if (dragging) 1f else 0f).offset { IntOffset(if (dragging) st.dragDx.toInt() else 0, 0) }
                        .onGloballyPositioned { chipX[i] = it.positionInParent().x.toInt(); widths[i] = it.size.width }
                        .clip(RoundedCornerShape(18.dp)).background(if (i == set) C.primary else if (dragging) C.raised2 else C.raised)
                        .pointerInput(Unit) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = { st.dragSet = i; st.dragDx = 0f },
                                onDrag = { change, delta ->
                                    change.consume()
                                    st.dragDx += delta.x
                                    val at = local.indexOf(i)
                                    val next = local.getOrNull(at + 1); val prev = local.getOrNull(at - 1)
                                    if (next != null && st.dragDx > (widths[next] ?: 0) / 2f + gap) { st.dragDx -= (widths[next] ?: 0) + gap; local = moveItem(local, at, at + 1) }
                                    else if (prev != null && st.dragDx < -((widths[prev] ?: 0) / 2f + gap)) { st.dragDx += (widths[prev] ?: 0) + gap; local = moveItem(local, at, at - 1) }
                                },
                                onDragEnd = { st.dragSet = -1; st.dragDx = 0f; onOrder(local) },
                                onDragCancel = { st.dragSet = -1; st.dragDx = 0f; onOrder(local) },
                            )
                        }
                        .clickable { onSet(i) }.padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
                        T(PLAN_SETS[i], 14, if (i == set) 700 else 400, if (i == set) Color.White else C.text, lines = 1)
                    }
                }
            }
        }
        IBtn("gear", 36, 16, C.muted, onClick = onCols)
    }
}

// ---------- Таблицы ----------

@Composable
private fun RowScope.Th(t: String, w: Float, first: Boolean = false) = T(t, 11, 600, C.muted, Modifier.weight(w), if (first) TextAlign.Start else TextAlign.End, lineHeight = androidx.compose.ui.unit.TextUnit(13f, androidx.compose.ui.unit.TextUnitType.Sp))
@Composable
private fun RowScope.Td(t: String, w: Float, c: Color = C.text, weight: Int = 400, size: Int = 14, first: Boolean = false) = T(t, size, weight, c, Modifier.weight(w), if (first) TextAlign.Start else TextAlign.End, 1)

internal fun resColor(v: Kop) = if (v >= 0) Color(0xFF8AA2FF) else C.orange

/** Часть месяца в таблице: подпись, значения по ключам столбцов и сдвиг резерва. */
private class PartLine(val label: String, val cells: Map<String, String>, val delta: Kop)

/** Части месяца с теми же числами, что в плане: доход и платежи части, деньги на жизнь части, резерв после неё. */
private fun partLines(d: PlanData, pm: PlanMonth): List<PartLine> {
    val parts = splitMonth(pm.ym, d.engine.paydays(pm.ym), d.life(pm))
    val inc = d.engine.incomes(pm.ym); val fix = d.fixedOf(pm.ym)
    var bal = pm.reserveStart
    return parts.map { p ->
        val i = inc.filter { p.contains(it.date) }.sumOf { it.amount }
        val inP = fix.filter { p.contains(it.date) }
        val fut = d.futureBuys(pm.ym).filter { p.contains(it.date) }.sumOf { it.amount }
        fun sumKey(k: String) = money(inP.filter { d.matches(k, it) }.sumOf { it.amount } + (if (k == "purchases") fut else 0L))
        val f = inP.sumOf { it.amount }
        val r = i - f - p.allotted
        bal += r
        PartLine(partShort(p), mapOf("life" to money(p.allotted), "delta" to money(r, true), "reserve" to money(bal), "income" to money(i), "fixed" to money(f),
            "loans" to sumKey("loans"), "prepay" to sumKey("prepay"), "purchases" to sumKey("purchases"), "bills" to sumKey("bills"), "goals" to sumKey("goals")), r)
    }
}

/** Узкий столбец: длинное название счёта или кредита в первой строке сокращается, а не рвётся посередине. */
private fun shortTitle(t: String): String {
    val a = t.substringBefore('\n'); val b = t.substringAfter('\n', "")
    val a2 = if (a.length > 9) a.take(7) + "…" + (if (a.endsWith(",")) "," else "") else a
    return if (b.isEmpty()) a2 else "$a2\n$b"
}

@Composable
private fun SmallBtn(text: String, onClick: () -> Unit) =
    Box(Modifier.height(26.dp).clip(RoundedCornerShape(13.dp)).background(C.raised).clickable(onClick = onClick).padding(horizontal = 10.dp), contentAlignment = Alignment.Center) {
        T(text, 11, 600, C.accent, lines = 1)
    }

/**
 * Таблица набора: месяцы (или годы) слева закреплены, столбцы листаются вбок.
 * В «Все» и «На жизнь» нажатие на месяц раскрывает его на части прямо в таблице; в «Все» нажатие на кредиты, покупки, цели и платежи показывает перечень.
 * В остальных наборах месяц открывает страницу месяца. Долгое нажатие на заголовок столбца — выбор столбцов.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ColumnScope.PlanGrid(d: PlanData, set: Int, st: PlanState, hidden: List<String>, onMonth: (YearMonth) -> Unit, onCell: (YearMonth, String) -> Unit, onCols: () -> Unit) {
    val cols = planColsShown(d, set, hidden)
    val years = st.years
    val expandable = !years && (set == 0 || set == 1)
    val rows: List<Per> = if (years) d.plan.groupBy { it.ym.y }.map { (y, ms) -> Per("$y", ms) }
        else ((if (st.showPast) d.past else emptyList()) + d.months).map { per(it) }
    val sel = st.month ?: d.cur
    val leftW = if (expandable) 84 else 64
    val h = rememberScrollState()
    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(C.surface)) {
        val avail = maxWidth - leftW.dp
        val fit = cols.size * 64 <= avail.value
        val colW: (PlanCol) -> Dp = { c -> if (fit) avail / cols.size else c.width.dp }
        val seen = (avail.value / 88).toInt()
        Column(Modifier.fillMaxSize()) {
            if (!fit) Row(Modifier.fillMaxWidth().background(C.selected).padding(horizontal = 12.dp, vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Ic("swap", C.accent, 14); T("Таблица листается вбок: ещё ${maxOf(1, cols.size - seen)} стб.", 12, color = C.soft, modifier = Modifier.weight(1f), lines = 1); Ic("rotate", C.accent, 14)
            }
            Row(Modifier.fillMaxWidth().height(34.dp), verticalAlignment = Alignment.CenterVertically) {
                T(if (years) "Год" else "Месяц", 11, 600, C.muted, Modifier.width(leftW.dp).padding(start = 12.dp))
                Row(Modifier.weight(1f).horizontalScroll(h)) {
                    cols.forEach { c -> T(if (fit) shortTitle(c.title) else c.title, 11, 600, C.muted, Modifier.width(colW(c)).combinedClickable(onClick = {}, onLongClick = onCols).padding(end = 8.dp), TextAlign.End, 2) }
                }
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                if (!years) Row(Modifier.fillMaxWidth().height(36.dp).padding(start = 12.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.weight(1f).clickable { st.showPast = !st.showPast }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Ic(if (st.showPast) "chevd" else "chev", C.accent, 14)
                        T(if (d.past.isEmpty()) "План с ${GEN[d.plan.first().ym.m - 1]}" else "Прошлые месяцы", 13, color = C.accent, lines = 1)
                    }
                    if (expandable) { SmallBtn("Раскрыть все") { st.open = rows.map { it.last.ym }.toSet() }; SmallBtn("Свернуть все") { st.open = emptySet() } }
                }
                Row(Modifier.fillMaxWidth()) {
                    Column(Modifier.width(leftW.dp)) {
                        rows.forEach { r ->
                            val ym = r.last.ym
                            val on = if (years) r.months.any { it.ym == sel } else ym == sel
                            val opened = expandable && ym in st.open
                            Row(Modifier.height(40.dp).fillMaxWidth().background(if (on) C.selected else Color.Transparent).clickable {
                                st.month = ym
                                if (expandable) st.open = if (ym in st.open) st.open - ym else st.open + ym else if (!years) onMonth(ym)
                            }.padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                if (expandable) Ic(if (opened) "chevd" else "chev", C.muted, 12)
                                T(r.label, 14, 700, lines = 1)
                                if (!years && set == 0 && ym == d.months.firstOrNull { it.ym in d.narrow }?.ym) Ic("flag", C.orange, 12)
                                if (!years && set == 2 && (d.engine.profile.loans.indices.any { d.closes(it) == ym } || d.cardNames.any { d.cardCloses(it) == ym })) Ic("flag", C.green, 12)
                            }
                            if (opened) partLines(d, r.first).forEach { p -> Box(Modifier.height(34.dp).fillMaxWidth().background(C.bg).padding(start = 30.dp), contentAlignment = Alignment.CenterStart) { T(p.label, 13, color = C.soft, lines = 1) } }
                        }
                    }
                    Column(Modifier.weight(1f).horizontalScroll(h)) {
                        rows.forEach { r ->
                            val ym = r.last.ym
                            val on = if (years) r.months.any { it.ym == sel } else ym == sel
                            val opened = expandable && ym in st.open
                            Row(Modifier.height(40.dp).background(if (on) C.selected else Color.Transparent)) {
                                cols.forEach { c ->
                                    Box(Modifier.width(colW(c)).fillMaxHeight().clickable {
                                        st.month = ym
                                        if (set == 1 && !years && c.key in LIST_KEYS) onCell(ym, c.key)
                                        else if (expandable) st.open = if (ym in st.open) st.open - ym else st.open + ym
                                        else if (!years) onMonth(ym)
                                    }.padding(end = 8.dp), contentAlignment = Alignment.CenterEnd) {
                                        val txt = c.text(r)
                                        T(txt, 14, if (c.bold) 700 else 400, if (c.key in LIST_KEYS && txt == money(0)) C.faint else c.color(r), align = TextAlign.End, lines = 1)
                                    }
                                }
                            }
                            if (opened) partLines(d, r.first).forEach { p ->
                                Row(Modifier.height(34.dp).background(C.bg)) {
                                    cols.forEach { c ->
                                        Box(Modifier.width(colW(c)).fillMaxHeight().padding(end = 8.dp), contentAlignment = Alignment.CenterEnd) {
                                            T(p.cells[c.key].orEmpty().let { if (c.key in LIST_KEYS && it == money(0)) "–" else it }, 13, 400, if (c.key == "delta") resColor(p.delta) else if (c.key == "life" || c.key == "income") C.green else C.soft, align = TextAlign.End, lines = 1)
                                        }
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                    }
                }
            }
        }
    }
}

// ---------- Выбор столбцов ----------

/** Лист «Столбцы набора»: галочки показывают и скрывают столбцы таблицы этого набора. Хотя бы один столбец остаётся. */
@Composable
fun PlanColsSheet(engine: Engine, now: Now, set: Int, hidden: List<String>, onChange: (List<String>) -> Unit, onClose: () -> Unit) {
    val d = remember(engine, now) { PlanData(engine, now) }
    val cols = planCols(d, set)
    val shown = planColsShown(d, set, hidden).map { it.key }.toSet()
    Sheet(onClose) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) { H1("Столбцы набора «${PLAN_SETS[set]}»"); Sub("Отметьте, что показывать в таблице этого набора.") }
        Column {
            cols.forEach { c ->
                val on = c.key in shown
                val last = on && shown.size == 1
                Row(Modifier.fillMaxWidth().height(48.dp).clickable(enabled = !last) {
                    val off = cols.map { it.key }.filter { it !in shown }
                    onChange(if (on) off + c.key else off - c.key)
                }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(22.dp).clip(RoundedCornerShape(6.dp)).background(if (on) C.primary else Color.Transparent).border(1.5.dp, if (on) C.primary else C.line2, RoundedCornerShape(6.dp)), contentAlignment = Alignment.Center) {
                        if (on) Ic("check", Color.White, 14, 2.6f)
                    }
                    T(c.title.replace('\n', ' '), 15, color = if (last) C.muted else C.text, modifier = Modifier.weight(1f), lines = 1)
                }
                Divider()
            }
        }
        if (shown.size == 1) Sub("Последний столбец скрыть нельзя.", size = 12)
        if (hidden.isNotEmpty()) Row { Btn2("Показать все") { onChange(emptyList()) } }
    }
}

// ---------- Месяц ----------

/** Страница месяца: периоды, доходы и платежи. Диаграмма месяца теперь наверху набора «Все». */
@Composable
fun MonthPlanSheet(engine: Engine, now: Now, ym0: YearMonth, onClose: () -> Unit, onFlow: (Flow) -> Unit) {
    var ym by remember { mutableStateOf(ym0) }
    val d = remember(engine, now) { PlanData(engine, now) }
    val pm = d.plan.firstOrNull { it.ym == ym } ?: return
    val life = d.life(pm)
    val inc = engine.incomes(ym); val fix = engine.fixed(ym)
    val nowM = if (ym == now.month.ym) now else null
    Sheet(onClose, gap = 10) {
        val canPrev = d.plan.first().ym < ym; val canNext = d.plan.last().ym > ym
        MonthBlock(canPrev, canNext, { ym = ym.prev() }, { ym = ym.next() }, Modifier.fillMaxWidth()) {
            T(monthTitle(ym), 22, 800)
            Sub("на жизнь ${money(life)}" + (nowM?.let { " · осталось ${money(it.monthLeft)}" } ?: ""))
        }
        Lbl("ПО ПЕРИОДАМ, ₽")
        val parts = splitMonth(ym, engine.paydays(ym), life)
        Column {
            Row(Modifier.fillMaxWidth().height(34.dp), verticalAlignment = Alignment.CenterVertically) { Th("Период", 1f, true); Th("Доход", 1f); Th("Расходы\nпо плану", 1f); Th("Жизнь", 1f); Th("Резерв ±", 1f) }
            var bal = pm.reserveStart; var thin: Pair<Date, Kop>? = null
            // Текущий месяц — от свободных денег сегодня: свои деньги минус то, что ещё отложено на жизнь.
            if (nowM != null) {
                var b = now.ownMoney; var day = now.today.plusDays(1)
                val perDay = now.parts.indices.filter { !now.closed(it) }.associate { now.parts[it] to maxOf(0L, now.partLeft(it)) / maxOf(1, (now.parts[it].end.epochDay - maxOf(now.today.epochDay, now.parts[it].start.epochDay - 1)).toInt()) }
                while (day <= ym.last) {
                    b += inc.filter { it.date == day }.sumOf { it.amount } - fix.filter { it.date == day }.sumOf { it.amount } - (perDay.entries.firstOrNull { it.key.contains(day) }?.value ?: 0)
                    if (thin == null || b < thin!!.second) thin = day to b
                    day = day.plusDays(1)
                }
            }
            parts.forEach { p ->
                val i = inc.filter { p.contains(it.date) }.sumOf { it.amount }; val f = fix.filter { p.contains(it.date) }.sumOf { it.amount }; val r = i - f - p.allotted
                // Самый тонкий день: остаток резерва по дням с жизнью поровну.
                var day = p.start; var b = bal
                while (nowM == null && day <= p.end) { b += inc.filter { it.date == day }.sumOf { it.amount } - fix.filter { it.date == day }.sumOf { it.amount } - p.allotted / p.days; if (thin == null || b < thin!!.second) thin = day to b; day = day.plusDays(1) }
                bal += r
                val cur = nowM != null && p.contains(now.today)
                Row(Modifier.fillMaxWidth().height(40.dp).background(if (cur) C.selected else Color.Transparent), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { T(partShort(p), 14, lines = 1); if (cur) T("сейчас", 11, color = C.accent) }
                    Td(money(i), 1f, C.green); Td(money(f), 1f); Td(money(p.allotted), 1f); Td(money(r, true), 1f, resColor(r))
                }
            }
            Row(Modifier.fillMaxWidth().height(40.dp), verticalAlignment = Alignment.CenterVertically) {
                Td(MONTHS[ym.m - 1], 1f, weight = 700, first = true); Td(money(pm.income), 1f, C.green, 700); Td(money(pm.fixed), 1f, weight = 700); Td(money(life), 1f, weight = 700); Td(money(pm.reserveDelta, true), 1f, resColor(pm.reserveDelta), 700)
            }
            thin?.let { (day, b) ->
                val next = inc.firstOrNull { it.date > day }
                Note("Тоньше всего ${dayMonth(day)}: " + (if (nowM != null) "на своих счетах останется ${money(b)} ₽." else "свободных денег останется ${money(b)} ₽.") + (next?.let { " ${it.title.substringBefore(" за")} придёт ${it.date.d}-го." } ?: ""), if (b < 0) "warn" else "warn")
            }
        }
        Lbl("ДОХОДЫ ${GEN[ym.m - 1].uppercase()}")
        Column { inc.forEach { f -> FlowOp(f, engine.profile, planned = false, withDate = true) { onFlow(f) } } }
        Lbl("ПЛАТЕЖИ, ПОКУПКИ И ЦЕЛИ")
        Column { fix.forEach { f -> FlowOp(f, engine.profile, planned = false, withDate = true) { onFlow(f) } } }
    }
}

