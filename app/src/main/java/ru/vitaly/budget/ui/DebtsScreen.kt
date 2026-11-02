package ru.vitaly.budget.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.vitaly.budget.data.*
import ru.vitaly.budget.engine.Engine
import ru.vitaly.budget.engine.Result
import java.time.YearMonth
import kotlin.math.roundToLong

private fun kindEmoji(k: LoanKind) = when (k) { LoanKind.CREDIT -> "🏦"; LoanKind.MORTGAGE -> "🏠"; LoanKind.CARD -> "💳"; LoanKind.FRIEND -> "🤝" }

@Composable
fun DebtsScreen(vm: AppVM, s: AppState, r: Result) {
    val m0 = r.now.period.m
    val cur = r.months.getOrNull(m0)
    val dS = cur?.debtStrategy ?: 0; val dA = cur?.debtAll ?: 0
    val curYm = java.time.YearMonth.from(r.today)
    fun closed(l: Loan): Boolean = l.kind != LoanKind.CARD && r.sim.tracks.firstOrNull { it.loan.id == l.id }?.closeMonth?.let { !r.start.plusMonths(it.toLong()).isAfter(curYm.minusMonths(1)) } == true
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp), contentPadding = PaddingValues(bottom = 96.dp)) {
        item {
            Card {
                Muted("Все долги сейчас")
                Big(rub(dA), 28)
                Spacer(Modifier.height(6.dp))
                StackBar(listOf(dS to C.pre, (dA - dS) to C.pay.copy(alpha = .55f)), 14.dp)
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) { Dot(C.pre); Spacer(Modifier.width(6.dp)); KV("Гашу досрочно", money(dS), bold = true) }
                Row(verticalAlignment = Alignment.CenterVertically) { Dot(C.pay.copy(alpha = .55f)); Spacer(Modifier.width(6.dp)); KV("Плачу по графику", money(dA - dS)) }
            }
        }
        if (s.strategies.any { it.monthly > 0 } && s.loans.any { it.strategyId != null }) item {
            val r0 = remember(s) { Engine.compute(s.copy(strategies = s.strategies.map { it.copy(monthly = 0, snowball = false) }, prepayOverride = emptyMap())) }
            val fA = r.strategyFinish.values.filterNotNull().maxOrNull(); val fB = r0.strategyFinish.values.filterNotNull().maxOrNull()
            Card {
                Text("С досрочкой и без", fontWeight = FontWeight.Bold)
                Row(Modifier.padding(top = 6.dp)) {
                    Spacer(Modifier.weight(1.2f))
                    Muted("с досрочкой", Modifier.weight(1f)); Muted("без", Modifier.weight(1f))
                }
                @Composable fun row(t: String, a: String, b: String) = Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(t, Modifier.weight(1.2f), fontSize = 13.sp)
                    Text(a, Modifier.weight(1f), fontWeight = FontWeight.SemiBold, color = C.live, fontSize = 14.sp)
                    Text(b, Modifier.weight(1f), fontSize = 14.sp)
                }
                row("Переплата процентами", thousands(r.overpay), thousands(r.overpayNoPrepay))
                row("Кредиты из досрочки закроются", fA?.let { monthShort(it) } ?: "—", fB?.let { monthShort(it) } ?: "—")
                row("Все долги закроются", r.allFinish?.let { monthShort(it) } ?: "—", r0.allFinish?.let { monthShort(it) } ?: "—")
                Text("Экономия ${rub(r.overpayNoPrepay - r.overpay)}" + if (fA != null && fB != null) " · на ${(fB.year * 12 + fB.monthValue) - (fA.year * 12 + fA.monthValue)} мес. раньше" else "",
                    color = C.live, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
                val end = ((fB ?: fA ?: r.start.plusMonths(36)).let { (it.year - r.start.year) * 12 + it.monthValue - r.start.monthValue } + 3).coerceIn(m0 + 6, minOf(r.months.size, r0.months.size))
                val xs = (m0 until end).map { r.start.plusMonths(it.toLong()) }
                if (xs.size >= 2) {
                    Spacer(Modifier.height(8.dp))
                    ProChart(listOf(
                        ChartSeries("С досрочкой", (m0 until end).map { r.months[it].debtStrategy.toDouble() }, C.pre, area = true),
                        ChartSeries("Без досрочки", (m0 until end).map { r0.months[it].debtStrategy.toDouble() }, C.pay, dashed = true),
                    ), xs, 170.dp)
                    Muted("Долг по кредитам из досрочки")
                }
            }
        }
        s.loans.filter { it.id in r.sim.underpaid }.takeIf { it.isNotEmpty() }?.let { bad ->
            item { Card { Text("Платёж меньше процентов", fontWeight = FontWeight.Bold, color = C.pay); Muted("${bad.joinToString { "«${it.name}»" }}: такой платёж не гасит долг. Для расчёта взят платёж на 10 лет — открой кредит и поправь сумму.") } }
        }
        item {
            var yrs by remember { mutableIntStateOf(0) }
            val n = listOf(12, 36, 60)[yrs]
            val win = r.months.drop(m0).take(n)
            Card {
                Segmented(listOf("1 год", "3 года", "5 лет"), yrs) { yrs = it }
                Text("Долг на конец месяца", fontWeight = FontWeight.Bold)
                Muted("над столбиком — весь долг, внутри — по частям; тысячи ₽ (м — миллионы)")
                StackedBars(win.map { listOf((it.debtAll - it.debtStrategy).coerceAtLeast(0) to C.pay.copy(alpha = .55f), it.debtStrategy to C.pre) }, height = 160.dp, labelEvery = if (n <= 12) 1 else 6, segLabels = n <= 12)
                MonthAxis(win.map { it.ym })
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) { Dot(C.pre, 8.dp); Spacer(Modifier.width(4.dp)); Muted("гашу досрочно") }
                    Row(verticalAlignment = Alignment.CenterVertically) { Dot(C.pay.copy(alpha = .55f), 8.dp); Spacer(Modifier.width(4.dp)); Muted("остальные") }
                }
                Spacer(Modifier.height(10.dp))
                Text("Из чего состоит платёж", fontWeight = FontWeight.Bold)
                val comp = win.map { mo ->
                    val i = mo.m
                    val intr = r.sim.tracks.sumOf { it.months.getOrNull(i)?.interest ?: 0.0 }.roundToLong()
                    val pmt = r.sim.tracks.sumOf { it.months.getOrNull(i)?.pmt ?: 0.0 }.roundToLong()
                    Triple(intr.coerceAtMost(pmt), (pmt - intr).coerceAtLeast(0), mo.prepay)
                }
                StackedBars(comp.map { (i, b, p) -> listOf(i to C.pay, b to C.live, p to C.pre) }, height = 150.dp, labelEvery = if (n <= 12) 1 else 6,
                    topLabels = comp.map { (i, b, p) -> val t = i + b + p; if (t > 0) "${i * 100 / t}%" else "" })
                MonthAxis(win.map { it.ym })
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) { Dot(C.pay, 8.dp); Spacer(Modifier.width(4.dp)); Muted("проценты") }
                    Row(verticalAlignment = Alignment.CenterVertically) { Dot(C.live, 8.dp); Spacer(Modifier.width(4.dp)); Muted("гасит долг") }
                    Row(verticalAlignment = Alignment.CenterVertically) { Dot(C.pre, 8.dp); Spacer(Modifier.width(4.dp)); Muted("досрочка") }
                }
                comp.firstOrNull()?.let { (i, b, p) -> Muted("Сейчас в месяц: проценты ${money(i)}, тело долга ${money(b)}, досрочка ${money(p)}. Над столбиком — доля процентов.") }
            }
        }
        s.strategies.forEach { st ->
            val ls = s.loans.filter { it.strategyId == st.id && it.priority > 0 && !closed(it) }.sortedBy { it.priority }
            item { Section("${st.emoji} ${st.name} · ${money((r.sim.caps.getOrNull(r.now.period.m)?.get(st.id) ?: 0L).takeIf { it > 0 } ?: st.monthly)}/мес" + (st.startMonth?.let { " с ${monthShort(YearMonth.parse(it))}" } ?: ""), "планировщик ›", onRight = { vm.go(Route.PlannerR(st.id)) }) }
            item {
                Card(onClick = { vm.go(Route.PlannerR(st.id)) }) {
                    Gantt(ls.map { l -> l.title to (r.sim.tracks.firstOrNull { it.loan.id == l.id }?.closeMonth ?: Engine.LOAN_MONTHS) }, r.start)
                }
            }
            item {
                Card {
                    ls.forEachIndexed { i, l -> LoanRow(vm, r, l, i + 1) }
                }
            }
        }
        val others = s.loans.filter { (it.strategyId == null || it.priority <= 0) && !closed(it) }
        if (others.isNotEmpty()) {
            item { Section("Только по графику") }
            item { Card { others.forEach { l -> LoanRow(vm, r, l) } } }
        }
        val done = s.loans.filter { closed(it) }
        if (done.isNotEmpty()) {
            item { Section("Погашенные") }
            item {
                Card {
                    done.forEach { l ->
                        val t = r.sim.tracks.first { it.loan.id == l.id }
                        KV("✓ ${l.title}", "закрыт ${monthShort(r.start.plusMonths(t.closeMonth!!.toLong()))}", vColor = C.live,
                            sub = "выплачено ${money(t.months.sumOf { it.pmt + it.prepay }.roundToLong())} · проценты ${money(t.months.sumOf { it.interest }.roundToLong())}",
                            onClick = { vm.go(Route.LoanHistR(l.id)) })
                    }
                }
            }
        }
        item {
            PrimaryButton("+ Добавить долг") { vm.go(Route.LoanR(null)) }
            if (s.loans.any { it.kind != LoanKind.CARD }) SecondaryButton(if (s.strategies.isEmpty()) "⚡ Настроить досрочку" else "⚡ Досрочка: кредиты, порядок, сумма") { vm.go(Route.PrepaySetup) }
            Spacer(Modifier.height(4.dp))
            KV("Переплата с досрочками", rub(r.overpay)); KV("Переплата без досрочек", rub(r.overpayNoPrepay))
        }
    }
}

@Composable
fun LoanRow(vm: AppVM, r: Result, l: Loan, num: Int? = null) {
    val t = r.sim.tracks.firstOrNull { it.loan.id == l.id }
    val curM = r.now.period.m
    val bal = if (l.kind == LoanKind.CARD) r.cardNow[l.id] ?: l.balance else (t?.balanceAfter(curM - 1)?.roundToLong() ?: l.balance)
    val close = t?.closeMonth?.let { r.start.plusMonths(it.toLong()) }
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        KV("${kindEmoji(l.kind)} ${if (num != null) "$num · " else ""}${l.title}", money(bal), bold = true,
            sub = if (l.kind == LoanKind.CARD) cardSub(r, l) else listOfNotNull(if (l.payment > 0) "платёж ${money(l.payment)} · ${l.day}-го" else null, close?.let { "→ ${monthShort(it)}" }, l.note.ifEmpty { null }).joinToString(" · "),
            onClick = { vm.go(Route.LoanR(l.id)) })
        val frac = if (l.balance > 0) (1f - bal.toFloat() / l.balance) else 1f
        ProgressBar(frac, if (l.strategyId != null) C.pre else C.pay.copy(alpha = .55f), height = 6.dp)
    }
}

@Composable
fun Gantt(rows: List<Pair<String, Int>>, start: YearMonth) {
    val maxM = (rows.maxOfOrNull { it.second } ?: 12).coerceAtMost(Engine.LOAN_MONTHS).coerceAtLeast(12) + 2
    val grid = MaterialTheme.colorScheme.outlineVariant
    Column {
        Row { Spacer(Modifier.width(96.dp)); Box(Modifier.weight(1f)) {
            Row { val years = (0..maxM step 12).map { start.plusMonths(it.toLong()).year }; years.forEach { Text("$it", fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f)) } }
        } }
        rows.forEach { (name, close) ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 3.dp)) {
                Text(name, fontSize = 11.sp, modifier = Modifier.width(96.dp), maxLines = 1)
                Canvas(Modifier.weight(1f).height(10.dp)) {
                    drawRect(grid, Offset(0f, size.height / 2 - 1), Size(size.width, 2f))
                    val w = size.width * (close + 1).coerceAtMost(maxM) / maxM
                    drawRoundRect(C.pre, Offset.Zero, Size(w, size.height), CornerRadius(size.height / 2))
                }
            }
        }
        Muted("полоса — до месяца закрытия")
    }
}

@Composable
fun PlannerScreen(vm: AppVM, s: AppState, r: Result, sid: String) {
    val st = s.strategies.firstOrNull { it.id == sid } ?: return
    val ls = s.loans.filter { it.strategyId == sid && it.priority > 0 }.sortedBy { it.priority }
    val tracks = ls.mapNotNull { l -> r.sim.tracks.firstOrNull { it.loan.id == l.id } }
    val finish = tracks.maxOfOrNull { it.closeMonth ?: Engine.LOAN_MONTHS } ?: 0
    val horizon = (finish + 3).coerceAtMost(r.months.size).coerceAtLeast(6)
    var slider by remember(st.monthly) { mutableFloatStateOf(st.monthly.toFloat()) }
    val scen = remember(slider, s) { Engine.scenario(s, sid, slider.roundToLong()) }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp), contentPadding = PaddingValues(bottom = 40.dp)) {
        item {
            Card {
                FieldRow("Досрочка в месяц") { MoneyField(st.monthly, { v -> if (v != null) vm.update { a -> a.copy(strategies = a.strategies.map { if (it.id == sid) it.copy(monthly = v, snowBase = if (it.snowball) (r.sim.freed.getOrNull(r.now.period.m)?.get(sid) ?: 0L) else 0L) else it }) } }) }
                var startText by remember(st.startMonth) { mutableStateOf(st.startMonth?.let { fmtMy(it) } ?: "") }
                FieldRow("Начать с месяца") {
                    DateText(startText, { t -> startText = t
                        vm.update { a -> a.copy(strategies = a.strategies.map { if (it.id == sid) it.copy(startMonth = parseMy(t)?.toString()) else it }) } }, Modifier.width(144.dp), "сразу", month = true)
                }
                FieldRow("+ освободившиеся платежи") {
                    Pill(if (st.snowball) "вкл" else "выкл", C.live, filled = st.snowball) { vm.update { a -> a.copy(strategies = a.strategies.map { if (it.id == sid) it.copy(snowball = !it.snowball) else it }) } }
                }
                Muted("День досрочки задаётся в карточке каждого кредита (по умолчанию — день его платежа).")
                Text("При досрочке банк", fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp, bottom = 4.dp))
                val modes = ls.map { it.reduce }.distinct()
                Segmented(listOf("уменьшает платёж", "уменьшает срок"), if (modes.size == 1) modes[0].ordinal else -1) { i ->
                    vm.update { a -> a.copy(loans = a.loans.map { if (it.strategyId == sid && it.priority > 0) it.copy(reduce = ReduceMode.entries[i]) else it }) }
                }
                if (modes.size > 1) Muted("у кредитов стратегии сейчас разные режимы — выбери один, чтобы задать всем")
                val cmp = remember(s) {
                    ReduceMode.entries.map { md -> Engine.scenario(s.copy(loans = s.loans.map { if (it.strategyId == sid && it.priority > 0) it.copy(reduce = md) else it }), sid, st.monthly) }
                }
                Row(Modifier.padding(top = 6.dp)) {
                    listOf("Уменьшать платёж", "Уменьшать срок").forEachIndexed { i, t ->
                        Column(Modifier.weight(1f)) {
                            Muted(t); Text("переплата ${money(cmp[i].first)}", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            Muted(cmp[i].second?.let { "свободен ${monthShort(it)}" } ?: "")
                        }
                    }
                }
                Muted("«Платёж» — после каждой досрочки обязательный платёж меньше, и при снежном коме эта разница тоже идёт в досрочку. «Срок» — платёж прежний, кредит закрывается раньше. Режим должен совпадать с тем, что ты выбираешь в банке при досрочке.")
                val manual = s.prepayOverride.keys.count { it.startsWith("$sid|") }
                if (manual > 0) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                    Muted("Ручные правки досрочки в отдельных периодах: $manual", Modifier.weight(1f))
                    Pill("сбросить", C.res) { vm.update { a -> a.copy(prepayOverride = a.prepayOverride.filterKeys { !it.startsWith("$sid|") }) } }
                }
            }
        }
        item { Section("Порядок досрочного погашения") }
        item {
            Card {
                Muted("Вся досрочка идёт в первый кредит списка, пока он не закроется, потом во второй и так далее.")
                ls.forEachIndexed { i, l ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 3.dp)) {
                        Text("${i + 1}.", fontWeight = FontWeight.Bold, modifier = Modifier.width(24.dp))
                        Column(Modifier.weight(1f)) { Text(l.title); Muted("${money(l.balance)} ₽ · платёж ${money(l.payment)}") }
                        if (i > 0) Pill("↑", C.acc) { setOrder(vm, sid, ls.map { it.id }.toMutableList().apply { add(i - 1, removeAt(i)) }) }
                        Spacer(Modifier.width(4.dp))
                        if (i < ls.lastIndex) Pill("↓", C.acc) { setOrder(vm, sid, ls.map { it.id }.toMutableList().apply { add(i + 1, removeAt(i)) }) }
                    }
                }
            }
        }
        item {
            val variants = remember(s) {
                listOf(
                    "Сначала самые дорогие" to "ставка выше — гасится первым; обычно минимальная переплата" to ls.sortedByDescending { it.ratePct },
                    "Сначала самые маленькие" to "быстрее закрываются кредиты и освобождаются платежи" to ls.sortedBy { it.balance },
                    "Больше платёж на рубль долга" to "каждый закрытый кредит освобождает максимум денег" to ls.sortedByDescending { if (it.balance > 0) it.payment.toDouble() / it.balance else 0.0 },
                ).map { (nd, o) -> Triple(nd, o.map { it.id }, Engine.orderScenario(s, sid, o.map { it.id })) }
            }
            val curRes = remember(s) { Engine.orderScenario(s, sid, ls.map { it.id }) }
            val best = variants.minByOrNull { it.third.first }
            Card {
                Text("Сравнение стратегий", fontWeight = FontWeight.Bold)
                Muted("Расчёт при досрочке ${money(st.monthly)} ₽/мес. Переплата — проценты по кредитам этого плана.")
                KV("Сейчас: твой порядок", money(curRes.first), bold = true, sub = curRes.second?.let { "закрытие ${monthShort(it)}" } ?: "")
                variants.forEach { (nd, ids, res) ->
                    val (name, desc) = nd
                    val same = ids == ls.map { it.id }
                    Column(Modifier.padding(top = 8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(name + if (res == best?.third) " ★" else "", fontWeight = FontWeight.SemiBold, color = if (res == best?.third) C.live else MaterialTheme.colorScheme.onSurface)
                                Muted(desc)
                                Muted("переплата ${money(res.first)}" + (res.second?.let { " · закрытие ${monthShort(it)}" } ?: "") +
                                    (curRes.first - res.first).let { if (it > 0) " · экономия ${money(it)}" else if (it < 0) " · дороже на ${money(-it)}" else "" })
                            }
                            if (same) Muted("✓ сейчас") else Pill("применить", C.acc) { setOrder(vm, sid, ids) }
                        }
                    }
                }
                best?.let { if (it.second != ls.map { l -> l.id }) Muted("★ — минимальная переплата. Можно выбрать другой порядок, если важнее быстрее закрыть отдельные кредиты.", Modifier.padding(top = 8.dp)) }
            }
        }
        item { Section("Долг по кредитам стратегии") }
        item {
            Card {
                StackedArea(tracks.mapIndexed { i, t -> (0 until horizon).map { m -> t.balanceAfter(m) } to C.loanShades[i % C.loanShades.size] },
                    markers = tracks.mapNotNull { it.closeMonth })
                Row { Muted(monthShort(r.start), Modifier.weight(1f)); Muted(monthShort(r.start.plusMonths(horizon - 1L))) }
                tracks.forEachIndexed { i, t ->
                    Row(verticalAlignment = Alignment.CenterVertically) { Dot(C.loanShades[i % C.loanShades.size]); Spacer(Modifier.width(6.dp))
                        KV(t.loan.title, t.closeMonth?.let { "закрыт ${monthShort(r.start.plusMonths(it.toLong()))}" } ?: "—") }
                }
            }
        }
        item { Section("Обязательные платежи по кредитам в месяц") }
        item {
            Card {
                val vals = r.months.take(horizon).map { it.loanPay.toDouble() }
                LineChart(listOf(vals to C.pay), height = 90.dp)
                Row { Muted("${money(r.months.first().loanPay)} ₽", Modifier.weight(1f)); Muted("${money(r.months.getOrNull(horizon - 1)?.loanPay ?: 0)} ₽") }
                // почему платёж растёт: новые кредиты, смена ставки, кредитка
                val ev = buildList {
                    s.loans.filter { it.isFuture }.forEach { l -> runCatching { java.time.YearMonth.from(java.time.LocalDate.parse(l.startDate)).plusMonths(1) }.getOrNull()?.let { add(it to "начинаются платежи по ${l.title} (+${money(l.payment)})") } }
                    s.loans.forEach { l -> l.changes.forEach { c -> runCatching { java.time.YearMonth.parse(c.from) }.getOrNull()?.let { add(it to "${l.name}: ставка ${fmtRate(c.ratePct)}%" + if (c.payment > 0) ", платёж ${money(c.payment)}" else "") } } }
                }.filter { (ym, _) -> !ym.isBefore(r.start) && ym.isBefore(r.start.plusMonths(horizon.toLong())) }.sortedBy { it.first }
                ev.forEach { (ym, t) -> Muted("${monthShort(ym)}: $t") }
                if (s.loans.any { it.kind == LoanKind.CARD }) Muted("В сумму входят и обязательные платежи по кредитке — они меняются вместе с её долгом.")
            }
        }
        item { Section("Что если вносить другую сумму") }
        item {
            Card {
                Row(verticalAlignment = Alignment.Bottom) { Big(rub(slider.roundToLong() / 1000 * 1000), 24); Spacer(Modifier.width(8.dp)); Muted("в месяц") }
                Slider(slider, { slider = (it / 5000f).roundToLong() * 5000f }, valueRange = 0f..100000f)
                KV("Переплата по стратегии", rub(scen.first), bold = true)
                KV("Свободен", scen.second?.let { monthName(it) } ?: "—", bold = true)
                PrimaryButton("Применить к плану") { vm.update { a -> a.copy(strategies = a.strategies.map { if (it.id == sid) it.copy(monthly = slider.roundToLong()) else it }) } }
            }
        }
    }
}


fun graceEnd(l: Loan): java.time.LocalDate? = l.graceStart?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() }?.takeIf { l.graceDays > 0 }?.plusDays(l.graceDays.toLong())

fun cardSub(r: Result, l: Loan): String {
    val next = r.cardPays.firstOrNull { it.third == l.id && !it.first.isBefore(r.today) }
    val ge = graceEnd(l)
    return listOfNotNull(
        ge?.let { if (it.isBefore(r.today)) "льготный период закончился" else "без % до ${dy(it)}" },
        next?.let { "обязательный ${money(it.second)} · ${d(it.first)}" },
        (r.cardInterest[l.id] ?: 0L).takeIf { it > 0 }?.let { "проценты по плану ${money(it)}" } ?: "без процентов по плану",
    ).joinToString(" · ")
}

/** График и история платежей по кредиту. */
@Composable
fun LoanHistoryScreen(vm: AppVM, s: AppState, r: Result, id: String) {
    val l = s.loans.firstOrNull { it.id == id } ?: return
    val curM = (java.time.YearMonth.from(r.today).let { (it.year - r.start.year) * 12 + it.monthValue - r.start.monthValue })
    if (l.kind == LoanKind.CARD) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
            Card {
                KV("Долг сейчас", rub(r.cardNow[l.id] ?: 0), bold = true)
                KV("Проценты по плану", rub(r.cardInterest[l.id] ?: 0))
                Muted(cardSub(r, l))
            }
            Section("Обязательные платежи · ${l.day}-го", "изменить", onRight = { vm.go(Route.LoanR(l.id)) })
            Card { r.cardPays.filter { it.third == l.id }.forEach { (d0, a, _) -> KV(dy(d0), money(a), vColor = if (d0.isBefore(r.today)) C.res else androidx.compose.ui.graphics.Color.Unspecified) } }
        }
        return
    }
    val t = r.sim.tracks.firstOrNull { it.loan.id == id } ?: return
    val last = t.closeMonth ?: (t.months.size - 1)
    val rows = t.months.take(last + 1)
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp), contentPadding = PaddingValues(bottom = 40.dp)) {
        item {
            Card {
                KV("Остаток на начало плана (${monthShort(r.start)})", rub(l.balance))
                KV("Всего выплачено", rub(rows.sumOf { it.pmt + it.prepay }.roundToLong()), bold = true)
                KV("из них проценты", rub(rows.sumOf { it.interest }.roundToLong()), vColor = C.pay)
                KV("из них досрочно", rub(rows.sumOf { it.prepay }.roundToLong()), vColor = C.pre)
                KV(if (t.closeMonth != null && t.closeMonth < curM) "Закрыт" else "Закроется", t.closeMonth?.let { monthName(r.start.plusMonths(it.toLong())) } ?: "—", bold = true)
                Muted("Прошлые месяцы — как платилось по плану; ${if (l.strategyId != null) "досрочка — по плану или по тому, что ты вписал в периоды" else "платежи по графику"}.")
            }
        }
        item {
            Row(Modifier.padding(horizontal = 4.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                listOf("месяц", "платёж", "проценты", "досрочно", "остаток").forEachIndexed { i, h ->
                    Text(h, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(if (i == 0) 1.1f else 1f), textAlign = if (i == 0) androidx.compose.ui.text.style.TextAlign.Start else androidx.compose.ui.text.style.TextAlign.End)
                }
            }
        }
        items(rows.size) { m ->
            val x = rows[m]
            val past = m < curM; val cur = m == curM
            val col = if (past) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
            Row(Modifier.fillMaxWidth().background(if (cur) C.acc.copy(alpha = .1f) else androidx.compose.ui.graphics.Color.Transparent).padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                val cells = listOf(monthShort(r.start.plusMonths(m.toLong())), money(x.pmt.roundToLong()), money(x.interest.roundToLong()), if (x.prepay > 0.5) money(x.prepay.roundToLong()) else "", money(x.b2.roundToLong()))
                cells.forEachIndexed { i, c -> Text(c, fontSize = 12.sp, color = if (i == 3) C.pre else col, fontWeight = if (cur) FontWeight.Bold else FontWeight.Normal,
                    modifier = Modifier.weight(if (i == 0) 1.1f else 1f), textAlign = if (i == 0) androidx.compose.ui.text.style.TextAlign.Start else androidx.compose.ui.text.style.TextAlign.End) }
            }
        }
    }
}

fun setOrder(vm: AppVM, sid: String, ids: List<String>) = vm.update { st ->
    st.copy(loans = st.loans.map { l -> val i = ids.indexOf(l.id); if (l.strategyId == sid && i >= 0) l.copy(priority = i + 1) else l })
}

/** Подписи месяцев под столбиками: буквы для года, годы для длинного периода. */
@Composable
fun MonthAxis(yms: List<YearMonth>) {
    if (yms.size <= 12) Row { yms.forEach { Text(it.month.getDisplayName(java.time.format.TextStyle.NARROW_STANDALONE, java.util.Locale("ru")), fontSize = 10.sp, modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center) } }
    else Row {
        yms.forEachIndexed { i, ym -> Text(if (ym.monthValue == 1 || i == 0) ym.year.toString().takeLast(2).let { "’$it" } else "", fontSize = 10.sp, maxLines = 1, softWrap = false, modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}
