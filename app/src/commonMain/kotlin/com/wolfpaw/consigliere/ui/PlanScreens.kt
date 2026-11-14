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
import com.wolfpaw.consigliere.core.*

/** Наборы плана (макеты PlanLife, PlanAll, PlanLoans, PlanSave, PlanCapital, PlanIncome). */
val PLAN_SETS = listOf("На жизнь", "Все", "Кредиты", "Накопления", "Капитал", "Доходы")

/** Порядок наборов на экране: «Все» первым. Номера наборов в [PLAN_SETS] не меняются. */
val PLAN_ORDER = listOf(1, 0, 2, 3, 4, 5)
const val PLAN_DEFAULT = 1

/** Тысячи для узких столбцов: «104», «6,9», «0». */
fun thou(k: Kop): String { val r = k / 100; return when { r >= 10_000 -> "${(r + 500) / 1000}"; r > 0 -> "${r / 1000},${(r % 1000 + 50) / 100 % 10}"; else -> "0" } }

/** Данные плана по месяцам для всех наборов. */
class PlanData(val engine: Engine, val now: Now) {
    val plan = engine.plan
    val cur = now.month.ym
    val months = plan.filter { it.ym >= cur }
    val past = plan.filter { it.ym < cur }
    fun fixedOf(ym: YearMonth) = engine.fixed(ym)
    fun loans(ym: YearMonth) = fixedOf(ym).filter { it.kind == Flow.Kind.LOAN }.sumOf { it.amount }
    fun prepay(ym: YearMonth) = fixedOf(ym).filter { it.kind == Flow.Kind.PREPAY }.sumOf { it.amount }
    fun bills(ym: YearMonth) = fixedOf(ym).filter { it.kind == Flow.Kind.PAYMENT }.sumOf { it.amount }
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

@Composable
fun PlanScreen(engine: Engine, now: Now, set: Int, onSet: (Int) -> Unit, onMonth: (YearMonth) -> Unit, onStrategy: () -> Unit) {
    val d = remember(engine, now) { PlanData(engine, now) }
    var years by remember { mutableStateOf(false) }
    var open by remember { mutableStateOf<YearMonth?>(null) }
    var showPast by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        Hdr("План") {
            Row(Modifier.width(150.dp).clip(RoundedCornerShape(12.dp)).background(C.raised).padding(2.dp)) {
                listOf("Месяцы", "Годы").forEachIndexed { i, t ->
                    val on = (i == 1) == years
                    Box(Modifier.weight(1f).height(32.dp).clip(RoundedCornerShape(10.dp)).background(if (on) C.primary else Color.Transparent).clickable { years = i == 1 },
                        contentAlignment = Alignment.Center) { T(t, 13, if (on) 700 else 400, if (on) Color.White else C.muted) }
                }
            }
        }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // «Все» — первый набор и открывается по умолчанию (замечание 3.02); выбранный набор всегда виден целиком (3.10).
            val chips = rememberScrollState()
            val chipX = remember { mutableStateMapOf<Int, Int>() }
            LaunchedEffect(set, chipX[set]) { chipX[set]?.let { chips.scrollTo(maxOf(0, it - 40)) } }
            Row(Modifier.horizontalScroll(chips), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PLAN_ORDER.forEach { i -> val s = PLAN_SETS[i]
                    Box(Modifier.height(36.dp).onGloballyPositioned { chipX[i] = it.positionInParent().x.toInt() }.clip(RoundedCornerShape(18.dp))
                        .background(if (i == set) C.primary else C.raised).clickable { onSet(i) }.padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
                    T(s, 14, if (i == set) 700 else 400, if (i == set) Color.White else C.text) } }
            }
            if (years) { Staircase(d) { onMonth(it) }; YearsTable(d); return@Column }
            when (set) {
                1 -> AllTable(d, onMonth)
                else -> {
                    when (set) {
                        0 -> Staircase(d) { onMonth(it) }
                        2 -> LoansChart(d, onStrategy)
                        3 -> SavingsChart(d)
                        4 -> CapitalChart(d)
                        else -> IncomeChart(d)
                    }
                    MonthTable(d, set, open, { open = if (open == it) null else it }, showPast, { showPast = !showPast }, onMonth)
                }
            }
        }
    }
}

// ---------- Графики ----------

@Composable
private fun ChartCard(left: String, right: String = "", onRight: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    CardBox(gap = 4, padV = 12, padH = 12) {
        Row { Sub(left, Modifier.weight(1f)); if (right.isNotEmpty()) T(right, 13, color = if (onRight != null) C.accent else C.muted, modifier = if (onRight != null) Modifier.clickable(onClick = onRight) else Modifier) }
        content()
    }
}

/** Лесенка денег на жизнь: 12 месяцев, узкий месяц оранжевой точкой, ступеньки — синими. */
@Composable
fun Staircase(d: PlanData, onMonth: (YearMonth) -> Unit) {
    val ms = d.months.take(12)
    if (ms.isEmpty()) return
    val lifes = ms.map { d.life(it) }
    val min = (lifes.minOrNull() ?: 0L) * 85 / 100; val max = maxOf((lifes.maxOrNull() ?: 1L), min + 1)
    val firstNarrow = ms.indexOfFirst { it.ym in d.narrow }
    val closed = d.engine.profile.loans.indices.mapNotNull { i -> d.closes(i)?.let { ym -> ms.indexOfFirst { it.ym == ym }.takeIf { it >= 0 }?.let { it to d.engine.profile.loans[i].name } } }
    ChartCard("На жизнь в месяц", "нажмите на ступеньку") {
        BoxWithConstraints(Modifier.fillMaxWidth().height(118.dp)) {
            val w = maxWidth
            Canvas(Modifier.fillMaxSize().clickable { onMonth(ms.first().ym) }) {
                val W = size.width; val base = 100.dp.toPx()
                fun x(i: Int) = 4f + i * (W - 8f) / ms.size
                fun y(v: Long) = base - (v - min).toFloat() / (max - min) * 88.dp.toPx()
                drawLine(C.line, Offset(0f, base), Offset(W, base), 1f)
                val p = Path(); p.moveTo(x(0), y(lifes[0]))
                lifes.forEachIndexed { i, v -> if (i > 0) { p.lineTo(x(i), y(lifes[i - 1])); p.lineTo(x(i), y(v)) } }
                p.lineTo(x(ms.size), y(lifes.last()))
                val area = Path().apply { addPath(p); lineTo(x(ms.size), base); lineTo(x(0), base); close() }
                drawPath(area, C.green.copy(alpha = .12f))
                drawPath(p, C.green, style = Stroke(3.dp.toPx()))
                if (firstNarrow >= 0) drawCircle(C.orange, 5.dp.toPx(), Offset(x(firstNarrow) + (x(1) - x(0)) / 2, y(lifes[firstNarrow])))
                lifes.indices.drop(1).filter { lifes[it] != lifes[it - 1] }.forEach { drawCircle(Color(0xFF8AA2FF), 4.dp.toPx(), Offset(x(it), y(lifes[it]))) }
            }
            fun xd(i: Int) = w * ((i + 0.5f) / ms.size)
            T("${money(lifes[0])}" + (if (firstNarrow >= 0) " до ${GEN[ms[firstNarrow].ym.m - 1]}" else ""), 11, modifier = Modifier.offset(y = 100.dp * (1f - (lifes[0] - min).toFloat() / (max - min) * 0.88f) - 22.dp))
            if (firstNarrow >= 0) T("узко: ${monthLow(ms[firstNarrow].ym)}", 10, color = C.orange, modifier = Modifier.offset(x = xd(firstNarrow) - 18.dp, y = 100.dp * (1f - (lifes[firstNarrow] - min).toFloat() / (max - min) * 0.88f) + 6.dp))
            closed.firstOrNull()?.let { (i, n) -> T("закрыт: $n", 10, color = C.muted, modifier = Modifier.offset(x = (w * (i.toFloat() / ms.size) - 104.dp).coerceAtLeast(0.dp), y = 100.dp * (1f - (lifes[i] - min).toFloat() / (max - min) * 0.88f) - 4.dp)) }
            if (lifes.last() != lifes.first()) T("${money(lifes.last())} · ${monthShort(ms.last().ym)}", 11, modifier = Modifier.offset(x = (w - 150.dp), y = 100.dp * (1f - (lifes.last() - min).toFloat() / (max - min) * 0.88f) - 18.dp))
            T(monthShort(ms.first().ym), 10, color = C.muted, modifier = Modifier.offset(y = 104.dp))
            Box(Modifier.fillMaxWidth().offset(y = 104.dp)) { T(monthShort(ms.last().ym), 10, color = C.muted, modifier = Modifier.align(Alignment.TopEnd)) }
        }
    }
}

internal val LOAN_COLORS = listOf(Color(0xFFFF8A8E), Color(0xFF8FA8FF), Color(0xFFFFC53D), Color(0xFF4CC38A), Color(0xFFB59BFF))

@Composable
private fun LinesChart(series: List<Pair<Color, List<Long>>>, labels: List<String>, height: Int = 110) {
    val max = maxOf(1L, series.flatMap { it.second }.maxOrNull() ?: 1L)
    Canvas(Modifier.fillMaxWidth().height(height.dp)) {
        val W = size.width; val H = size.height - 16.dp.toPx()
        drawLine(C.line, Offset(0f, H), Offset(W, H), 1f)
        series.forEach { (c, v) ->
            if (v.size < 2) return@forEach
            val p = Path(); v.forEachIndexed { i, x -> val px = i * W / (v.size - 1); val py = H - x.toFloat() / max * (H - 8.dp.toPx()); if (i == 0) p.moveTo(px, py) else p.lineTo(px, py) }
            drawPath(p, c, style = Stroke(2.5.dp.toPx()))
            val z = v.indexOfFirst { it == 0L }
            if (z > 0) drawCircle(c, 4.dp.toPx(), Offset(z * W / (v.size - 1), H))
        }
    }
    Row(Modifier.fillMaxWidth().offset(y = (-14).dp)) { T(labels.first(), 10, color = C.muted, modifier = Modifier.weight(1f)); T(labels.last(), 10, color = C.muted) }
}

@Composable
private fun Legend(items: List<Pair<Color, String>>) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { items.forEach { (c, t) -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) { Dot(c); T(t, 12, color = C.soft, lines = 1) } } }
}

@Composable
private fun LoansChart(d: PlanData, onStrategy: () -> Unit) {
    val loans = d.engine.profile.loans
    val ms = d.months.take(12)
    ChartCard("Долг на конец месяца, ₽", "стратегия ›", onStrategy) {
        if (d.debtNames.isEmpty()) { Sub("Кредитов нет."); return@ChartCard }
        LinesChart(d.debtNames.indices.map { i -> LOAN_COLORS[i % LOAN_COLORS.size] to ms.map { d.debt(it.ym)[i] } }, ms.map { monthShort(it.ym) })
        Legend(loans.mapIndexed { i, l -> LOAN_COLORS[i % LOAN_COLORS.size] to "${l.name} ${l.rateBp / 100},${(l.rateBp % 100 / 10)}%" } +
            d.cardNames.mapIndexed { k, n -> LOAN_COLORS[(loans.size + k) % LOAN_COLORS.size] to "$n ${d.engine.cards.getValue(n).terms.rateOn(d.now.today).let { "${it / 100},${it % 100 / 10}%" }}" })
    }
}

@Composable
private fun SavingsChart(d: PlanData) {
    val ms = d.months.take(12)
    val acc = d.now.accounts.filter { it.kind == Account.Kind.SAVINGS }
    ChartCard("Накопления на конец месяца, ₽") {
        if (acc.isEmpty()) { Sub("Счетов накоплений нет, добавьте в «Моих данных»."); return@ChartCard }
        LinesChart(acc.mapIndexed { i, a -> listOf(C.violet, C.accent, C.green)[i % 3] to ms.map { d.savings(it.ym)[a.name] ?: 0 } }, ms.map { monthShort(it.ym) })
        Legend(acc.mapIndexed { i, a -> listOf(C.violet, C.accent, C.green)[i % 3] to a.name })
    }
}

internal fun capital(d: PlanData, pm: PlanMonth): Triple<Kop, Kop, Kop> {
    val money = pm.reserveEnd + d.savings(pm.ym).values.sum() + d.borrowed(pm.ym)
    val debt = d.debt(pm.ym).sum()
    return Triple(money, debt, money - debt)
}

@Composable
private fun CapitalChart(d: PlanData) {
    val ms = d.months.take(12)
    ChartCard("Капитал: деньги минус долги, ₽") {
        val cap = ms.map { capital(d, it) }
        val shift = -(cap.minOf { it.third }).coerceAtMost(0)
        LinesChart(listOf(C.green to cap.map { it.third + shift }, C.red to cap.map { it.second }), ms.map { monthShort(it.ym) })
        Legend(listOf(C.green to "капитал", C.red to "долги"))
    }
}

@Composable
private fun IncomeChart(d: PlanData) {
    val ms = d.months.take(12)
    ChartCard("Доходы на руки по месяцам, ₽") {
        val v = ms.map { d.incomeSplit(it.ym) }
        val max = maxOf(1L, v.maxOf { it.sum() })
        Row(Modifier.fillMaxWidth().height(100.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            v.forEach { s ->
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.Bottom) {
                    listOf(C.green.copy(alpha = .5f) to s[2], C.accent to s[1], C.green to s[0]).forEach { (c, x) -> if (x > 0) Box(Modifier.fillMaxWidth().height((96f * x / max).dp).background(c)) }
                }
            }
        }
        Legend(listOf(C.green to "зарплата", C.accent to "аванс", C.green.copy(alpha = .5f) to "другое"))
    }
}

// ---------- Таблицы ----------

@Composable
private fun RowScope.Th(t: String, w: Float, first: Boolean = false) = T(t, 11, 600, C.muted, Modifier.weight(w), if (first) TextAlign.Start else TextAlign.End, lineHeight = androidx.compose.ui.unit.TextUnit(13f, androidx.compose.ui.unit.TextUnitType.Sp))
@Composable
private fun RowScope.Td(t: String, w: Float, c: Color = C.text, weight: Int = 400, size: Int = 14, first: Boolean = false) = T(t, size, weight, c, Modifier.weight(w), if (first) TextAlign.Start else TextAlign.End, 1)

internal fun resColor(v: Kop) = if (v >= 0) Color(0xFF8AA2FF) else C.orange

@Composable
private fun ColumnScope.MonthTable(d: PlanData, set: Int, open: YearMonth?, onOpen: (YearMonth) -> Unit, showPast: Boolean, onPast: () -> Unit, onMonth: (YearMonth) -> Unit) {
    val loans = d.engine.profile.loans
    val savAcc = d.now.accounts.filter { it.kind == Account.Kind.SAVINGS }
    val cols: List<String> = when (set) {
        2 -> listOf("Месяц", "Платежи, ₽", "Досрочно, ₽") + d.debtNames.take(2).map { "${it.take(8)},\nтыс. ₽" }
        3 -> listOf("Месяц") + savAcc.take(2).map { it.name } + "Всего"
        4 -> listOf("Месяц", "Деньги,\nтыс. ₽", "Долги,\nтыс. ₽", "Капитал,\nтыс. ₽")
        5 -> listOf("Месяц", "Зарплата", "Аванс", "Другое", "Всего, ₽")
        else -> listOf("Месяц", "Доход, ₽", "Обязат.\nи цели, ₽", "Резерв ±", "Жизнь, ₽")
    }
    val ws = cols.mapIndexed { i, _ -> if (i == 0) 1.05f else 1f }
    Column(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(C.surface)) {
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) { cols.forEachIndexed { i, c -> Th(c, ws[i], i == 0) } }
        Column(Modifier.verticalScroll(rememberScrollState())) {
            if (d.past.isNotEmpty() || true) Row(Modifier.fillMaxWidth().height(40.dp).clickable(onClick = onPast).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Ic(if (showPast) "chevd" else "chev", C.accent, 14)
                T(if (d.past.isEmpty()) "Прошлые месяцы · план начат в ${PREP[d.plan.first().ym.m - 1]}" else "Прошлые месяцы · ${monthLow(d.past.last().ym)} по учёту", 13, color = C.accent)
            }
            val rows = (if (showPast) d.past else emptyList()) + d.months
            rows.forEach { pm ->
                val cur = pm.ym == d.cur
                val bg = if (cur || open == pm.ym) C.selected else Color.Transparent
                Row(Modifier.fillMaxWidth().height(40.dp).background(bg).clickable { if (set == 0) onOpen(pm.ym) else onMonth(pm.ym) }.padding(start = 12.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(ws[0]), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        T(monthShort(pm.ym), 14, 700, lines = 1)
                        if (set == 0 && pm.ym == d.months.firstOrNull { it.ym in d.narrow }?.ym) Ic("flag", C.orange, 12)
                        if (set == 2 && (loans.indices.any { d.closes(it) == pm.ym } || d.cardNames.any { d.cardCloses(it) == pm.ym })) Ic("flag", C.green, 12)
                    }
                    when (set) {
                        2 -> { Td(money(d.loans(pm.ym)), 1f); Td(money(d.prepay(pm.ym)), 1f, C.accent); d.debtNames.take(2).forEachIndexed { i, _ -> Td(thou(d.debt(pm.ym)[i]), 1f, LOAN_COLORS[i]) } }
                        3 -> { val s = d.savings(pm.ym); savAcc.take(2).forEach { Td(thou(s[it.name] ?: 0), 1f, C.violet) }; Td(thou(s.values.sum()), 1f, weight = 700) }
                        4 -> { val (m, dbt, cap) = capital(d, pm); Td(thou(m), 1f, C.green); Td(thou(dbt), 1f, C.red); Td((if (cap < 0) "−" else "") + thou(kotlin.math.abs(cap)), 1f, weight = 700) }
                        5 -> { val s = d.incomeSplit(pm.ym); Td(money(s[0]), 1f, C.green); Td(money(s[1]), 1f, C.green); Td(money(s[2]), 1f, C.green); Td(money(s.sum()), 1f, weight = 700) }
                        else -> {
                            Td(money(pm.income), 1f, C.green); Td(money(pm.fixed), 1f)
                            Td(money(pm.reserveDelta, true), 1f, resColor(pm.reserveDelta), 600); Td(money(d.life(pm)), 1f, C.green, 700)
                        }
                    }
                }
                if (set == 0 && open == pm.ym) PartRows(d, pm) { onMonth(pm.ym) }
            }
        }
    }
}

/** Месяц раскрыт по частям (макет PlanLifeOpen). */
@Composable
private fun PartRows(d: PlanData, pm: PlanMonth, onMonth: () -> Unit) {
    val parts = splitMonth(pm.ym, d.engine.paydays(pm.ym), d.life(pm))
    val inc = d.engine.incomes(pm.ym); val fix = d.engine.fixed(pm.ym)
    Column(Modifier.background(C.selected)) {
        var thin: Pair<Part, Kop>? = null
        parts.forEach { p ->
            val i = inc.filter { p.contains(it.date) }.sumOf { it.amount }; val f = fix.filter { p.contains(it.date) }.sumOf { it.amount }
            val r = i - f - p.allotted
            if (r < 0 && (thin == null || r < thin!!.second)) thin = p to r
            Row(Modifier.fillMaxWidth().height(34.dp).padding(start = 22.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Td(partShort(p), 1.05f, C.soft, size = 13, first = true); Td(money(i), 1f, C.green, size = 13); Td(money(f), 1f, C.soft, size = 13)
                Td(money(r, true), 1f, resColor(r), size = 13); Td(money(p.allotted), 1f, C.green, size = 13)
            }
        }
        val note = (thin?.let { (p, _) -> "${partLong(p)} живём из резерва: доход придёт ${parts.getOrNull(parts.indexOf(p) + 1)?.start?.d ?: "позже"}-го. " } ?: "") + "Резерв за месяц ${money(pm.reserveDelta, true)}."
        Row(Modifier.fillMaxWidth().clickable(onClick = onMonth).padding(start = 22.dp, end = 12.dp, bottom = 6.dp)) { T("$note Подробнее ›", 12, color = C.muted) }
    }
}

@Composable
private fun ColumnScope.AllTable(d: PlanData, onMonth: (YearMonth) -> Unit) {
    val cols = listOf("Жизнь", "Резерв ±", "Резерв", "Доход", "Кредиты", "Досрочно", "Платежи", "Цели", "Долг", "Накопл.", "Капитал")
    Column(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(C.surface)) {
        Row(Modifier.fillMaxWidth().background(C.selected).padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Ic("swap", C.accent, 16); T("Таблица листается вбок: ещё ${cols.size - 3} столбцов. Или поверните телефон.", 13, color = C.soft, modifier = Modifier.weight(1f)); Ic("rotate", C.accent, 16)
        }
        val h = rememberScrollState()
        Row(Modifier.fillMaxWidth()) {
            Column(Modifier.width(72.dp)) {
                T("Месяц", 11, 600, C.muted, Modifier.height(34.dp).padding(start = 12.dp, top = 10.dp))
                d.months.forEach { pm -> Box(Modifier.height(40.dp).fillMaxWidth().background(if (pm.ym == d.cur) C.selected else Color.Transparent).padding(start = 12.dp), contentAlignment = Alignment.CenterStart) { T(monthShort(pm.ym), 14, 700, lines = 1) } }
            }
            Column(Modifier.weight(1f).horizontalScroll(h)) {
                Row(Modifier.height(34.dp), verticalAlignment = Alignment.CenterVertically) { cols.forEach { T(it, 11, 600, C.muted, Modifier.width(76.dp), TextAlign.End) } }
                d.months.forEach { pm ->
                    val (mon, debt, cap) = capital(d, pm)
                    Row(Modifier.height(40.dp).background(if (pm.ym == d.cur) C.selected else Color.Transparent).clickable { onMonth(pm.ym) }, verticalAlignment = Alignment.CenterVertically) {
                        listOf(money(d.life(pm)) to C.green, money(pm.reserveDelta, true) to resColor(pm.reserveDelta), money(pm.reserveEnd) to C.text, money(pm.income) to C.green,
                            money(d.loans(pm.ym)) to C.text, money(d.prepay(pm.ym)) to C.accent, money(d.bills(pm.ym)) to C.text, money(d.goals(pm.ym)) to C.violet,
                            money(debt) to C.red, money(mon - pm.reserveEnd) to C.violet, money(cap) to C.text).forEach { (t, c) -> T(t, 14, 400, c, Modifier.width(76.dp), TextAlign.End, 1) }
                        Spacer(Modifier.width(8.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun YearsTable(d: PlanData) {
    val years = d.plan.groupBy { it.ym.y }
    CardBox(gap = 0, padV = 4, padH = 12) {
        Row(Modifier.fillMaxWidth().height(30.dp), verticalAlignment = Alignment.CenterVertically) { Th("Год", 0.8f, true); Th("Доход, ₽", 1.2f); Th("Обязат., ₽", 1.2f); Th("Жизнь, ₽", 1.1f); Th("Резерв\nна конец", 1f) }
        years.forEach { (y, ms) ->
            Row(Modifier.fillMaxWidth().height(40.dp), verticalAlignment = Alignment.CenterVertically) {
                Td("$y", 0.8f, weight = 700, first = true); Td(money(ms.sumOf { it.income }), 1.2f, C.green); Td(money(ms.sumOf { it.fixed }), 1.2f)
                Td(money(ms.sumOf { d.life(it) }), 1.1f, C.green, 700); Td(money(ms.last().reserveEnd), 1f, C.violet)
            }
            Sub("${monthShort(ms.first().ym)} – ${monthShort(ms.last().ym)} · на жизнь ${ms.map { d.life(it) }.distinct().joinToString(" → ") { money(it) }}", size = 12, modifier = Modifier.padding(bottom = 6.dp))
        }
    }
}

// ---------- Месяц ----------

/** Месяц водопадом (макет Month): начало, кредиты, платежи, досрочка, цели, жизнь, конец; периоды; доходы и платежи. */
@Composable
fun MonthPlanSheet(engine: Engine, now: Now, ym0: YearMonth, onClose: () -> Unit, onFlow: (Flow) -> Unit) {
    var ym by remember { mutableStateOf(ym0) }
    val d = remember(engine, now) { PlanData(engine, now) }
    val pm = d.plan.firstOrNull { it.ym == ym } ?: return
    val life = d.life(pm)
    val inc = engine.incomes(ym); val fix = engine.fixed(ym)
    val nowM = if (ym == now.month.ym) now else null
    Sheet(onClose, gap = 10) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IBtn("back", color = if (d.plan.first().ym < ym) C.text else C.faint) { if (d.plan.first().ym < ym) ym = ym.prev() }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                T(monthTitle(ym), 22, 800)
                Sub("на жизнь ${money(life)}" + (nowM?.let { " · осталось ${money(it.monthLeft)}" } ?: ""))
            }
            IBtn("chev", color = if (d.plan.last().ym > ym) C.text else C.faint) { if (d.plan.last().ym > ym) ym = ym.next() }
        }
        Waterfall(pm, life, d.loans(ym), d.bills(ym), d.prepay(ym), d.goals(ym), nowM?.monthLeft)
        Lbl("ПО ПЕРИОДАМ, ₽")
        val parts = splitMonth(ym, engine.paydays(ym), life)
        Column {
            Row(Modifier.fillMaxWidth().height(34.dp), verticalAlignment = Alignment.CenterVertically) { Th("Период", 1f, true); Th("Доход", 1f); Th("Обязат.\nи цели", 1f); Th("Жизнь", 1f); Th("Резерв ±", 1f) }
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
        Lbl("ОБЯЗАТЕЛЬНОЕ И ЦЕЛИ")
        Column { fix.forEach { f -> FlowOp(f, engine.profile, planned = false, withDate = true) { onFlow(f) } } }
    }
}

@Composable
private fun Waterfall(pm: PlanMonth, life: Kop, loans: Kop, bills: Kop, prepay: Kop, goals: Kop, left: Kop?) {
    val start = pm.reserveStart + pm.income
    val steps = listOf("Кредиты" to loans, "Платежи" to bills, "Досроч." to prepay, "Цели" to goals).filter { it.second > 0 }
    CardBox(gap = 6, padV = 12, padH = 12, bg = C.bg) {
        Sub("Деньги ${GEN[pm.ym.m - 1]} · тыс. ₽", size = 12)
        val n = steps.size + 3
        val top = maxOf(1L, start)
        BoxWithConstraints(Modifier.fillMaxWidth().height(140.dp)) {
            val colW = maxWidth / n
            Canvas(Modifier.fillMaxSize()) {
                val H = size.height - 20.dp.toPx(); val cw = size.width / n; val bw = cw * 0.72f
                fun y(v: Long) = H - v.toFloat() / top * (H - 14.dp.toPx())
                // Начало: резерв (фиолетовый) + доход (зелёный)
                drawRect(C.violet, Offset(cw * 0.14f, y(pm.reserveStart)), Size(bw, H - y(pm.reserveStart)))
                drawRect(C.green, Offset(cw * 0.14f, y(start)), Size(bw, y(pm.reserveStart) - y(start)))
                var level = start
                steps.forEachIndexed { k, (_, v) ->
                    val x = cw * (k + 1) + cw * 0.14f
                    drawRect(if (k == steps.lastIndex && goals > 0) C.amber else C.muted, Offset(x, y(level)), Size(bw, maxOf(3f, y(level - v) - y(level))))
                    level -= v
                }
                val xl = cw * (steps.size + 1) + cw * 0.14f
                drawRect(C.green.copy(alpha = .45f), Offset(xl, y(level)), Size(bw, y(level - life) - y(level)))
                drawRect(C.green, Offset(xl, y(level)), Size(bw, y(level - life) - y(level)), style = Stroke(1.5.dp.toPx()))
                level -= life
                val xe = cw * (steps.size + 2) + cw * 0.14f
                drawRect(C.violet, Offset(xe, y(level)), Size(bw, H - y(level)))
                if (left != null && left > 0) drawRect(C.green, Offset(xe, y(level + left)), Size(bw, y(level) - y(level + left)), style = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 4f))))
            }
            val labels = listOf("Начало" to start) + steps + listOf("Жизнь" to life, "Конец" to pm.reserveEnd)
            Row(Modifier.fillMaxWidth().align(Alignment.BottomStart)) { labels.forEach { (t, _) -> T(t, 10, color = C.muted, modifier = Modifier.width(colW), align = TextAlign.Center, lines = 1) } }
            Row(Modifier.fillMaxWidth()) { labels.forEach { (_, v) -> T(thou(v), 11, 700, modifier = Modifier.width(colW), align = TextAlign.Center, lines = 1) } }
        }
        Legend(listOf(C.violet to "резерв", C.green to "доход") + (if (left != null) listOf(C.green.copy(alpha = .45f) to "сэкономленное") else emptyList()))
        Sub("Начало: резерв ${money(pm.reserveStart)} + доход ${money(pm.income)}. Конец: резерв ${money(pm.reserveEnd)}, его не трогать" + (if (left != null) "; сверху ляжет всё, что останется из ${money(left)} на жизнь." else "."), size = 12)
    }
}
