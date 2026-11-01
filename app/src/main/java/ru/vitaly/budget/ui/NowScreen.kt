package ru.vitaly.budget.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.vitaly.budget.data.AppState
import ru.vitaly.budget.data.LoanKind
import ru.vitaly.budget.data.PlanStatus
import ru.vitaly.budget.engine.ItemKind
import ru.vitaly.budget.engine.Result
import java.time.LocalDate
import java.time.temporal.ChronoUnit

@Composable
fun NowScreen(vm: AppVM, s: AppState, r: Result) {
    val n = r.now
    val p = n.period
    val nextQ = r.periods.getOrNull(p.idx + 1)?.q
    val toWhat = when {
        n.nextIncomeDate == null -> "до конца"
        n.nextIncomeDate.dayOfMonth >= 25 -> "до аванса"
        else -> "до зарплаты"
    }
    val daysToIncome = n.nextIncomeDate?.let { ChronoUnit.DAYS.between(n.today, it).toInt() } ?: n.daysLeft
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp), contentPadding = PaddingValues(bottom = 96.dp)) {
        item {
            Card {
                Muted("Осталось на жизнь до ${d(p.end)} включительно")
                Row(verticalAlignment = Alignment.Bottom) {
                    Big(rub(n.left), 30, if (n.left < 0) C.pay else androidx.compose.ui.graphics.Color.Unspecified)
                    Spacer(Modifier.weight(1f))
                    Column(horizontalAlignment = Alignment.End) {
                        Text("${money(n.perDayLeft)} ₽", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = if (n.perDayLeft >= n.perDayPlan) C.live else C.pay)
                        Muted("в день · ${n.daysLeft} ${dayWord(n.daysLeft)}")
                    }
                }
                val expected = if (p.days > 0) p.live * n.daysLeft / p.days else 0L
                PaceBar(if (p.live > 0) n.left.toFloat() / p.live else 0f, if (p.live > 0) expected.toFloat() / p.live else 0f)
                Row {
                    Muted("потрачено ${money(n.spent)} из ${money(p.live)}", Modifier.weight(1f))
                    val diff = n.left - expected
                    if (diff >= 0) Muted("на ${money(diff)} ₽ лучше плана", color = C.live) else Muted("на ${money(-diff)} ₽ больше плана", color = C.pay)
                }
            }
        }
        // Ближайшие события
        val upcoming = r.periods.drop(p.idx).take(4).flatMap { it.items }
            .filter { it.date.isAfter(n.today) && it.kind != ItemKind.FUND && it.kind != ItemKind.SAVE }.take(6)
        if (upcoming.isNotEmpty()) {
            item { Section("Ближайшие события") }
            item {
                Card {
                    upcoming.forEach { e ->
                        val inc = e.kind == ItemKind.INCOME
                        val col = when (e.kind) { ItemKind.INCOME -> C.live; ItemKind.LOAN -> C.pay; ItemKind.BILL -> C.bill; ItemKind.PLAN -> C.big; else -> C.pre }
                        Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.width(46.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(10.dp)).background(col.copy(alpha = .14f)).padding(vertical = 4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(e.date.dayOfMonth.toString(), fontWeight = FontWeight.Bold, fontSize = 16.sp, color = col)
                                Text(e.date.month.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale("ru")).take(3), fontSize = 10.sp, color = col)
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text("${e.emoji} ${e.title}", maxLines = 1)
                                val dd = ChronoUnit.DAYS.between(n.today, e.date).toInt()
                                Muted((if (dd == 1) "завтра" else "через $dd ${dayWord(dd)}") + if (e.account.isNotEmpty()) " · ${e.account}" else "")
                            }
                            Text((if (inc) "+" else "−") + money(e.amount), fontWeight = FontWeight.Bold, color = if (inc) C.live else MaterialTheme.colorScheme.onSurface)
                        }
                    }
                }
            }
        }
        // Требует действия
        val actions = buildList {
            s.plans.filter { it.status == PlanStatus.PLANNED }.forEach { pl ->
                val dt = runCatching { LocalDate.parse(pl.date) }.getOrNull() ?: return@forEach
                if (!dt.isAfter(p.end)) add(Triple(0, pl.id, dt))
            }
            p.items.filter { it.kind == ItemKind.BILL && !it.done }.forEach { add(Triple(1, it.refId ?: "", it.date)) }
            p.items.filter { it.kind == ItemKind.LOAN }.forEach { add(Triple(2, it.refId ?: "", it.date)) }
        }.sortedBy { it.third }
        if (actions.isNotEmpty()) {
            item { Section("Требует действия", actions.size.toString()) }
            item {
                Card {
                    actions.forEach { (kind, id, dt) ->
                        when (kind) {
                            0 -> { val pl = s.plans.first { it.id == id }
                                ActionRow(pl.emoji, "${pl.name} · ${d(dt)}", "план ${money(pl.amount)}") { Pill("Открыть ›", C.acc) { vm.go(Route.PlanR(id)) } } }
                            1 -> { val it = p.items.first { x -> x.kind == ItemKind.BILL && x.refId == id }
                                ActionRow(it.emoji, "${it.title} · ${d(dt)}", "${money(it.amount)} · ${it.account}") {
                                    Pill("Оплачено?", C.acc) { vm.update { st -> st.copy(billPaid = st.billPaid + ("$id|${java.time.YearMonth.from(dt)}" to it.amount)) } } } }
                            else -> { val it = p.items.first { x -> x.kind == ItemKind.LOAN && x.refId == id }
                                ActionRow("🏦", "${it.title} · ${d(dt)}", "${money(it.amount)} · ${it.account}") {
                                    if (!dt.isAfter(n.today)) Pill("✓ списано", C.live, filled = true) {} else Muted(d(dt)) } }
                        }
                    }
                }
            }
        }
        // Бюджет месяца — листается влево/вправо
        if (r.months.isNotEmpty()) {
            item { Section("Бюджет месяца", "листай ← →") }
            item { MonthPager(vm, r) }
        }
        // Мои деньги
        val snap = s.snapshots.maxByOrNull { it.date }
        item { Section("Мои деньги", "сверить ›", onRight = { vm.sheet.value = Sheet.BALANCES }) }
        item {
            val accs = s.accounts.filter { it.inBudget }
            accs.chunked(2).forEach { row ->
                Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { a -> Tile(a.name, money(r.accountNow[a.id] ?: snap?.balances?.get(a.id) ?: 0) + if (a.currency != "RUB") " " + ru.vitaly.budget.data.Rates.sign(a.currency) else "", C.tiles[a.color % C.tiles.size], Modifier.weight(1f)) { vm.sheet.value = Sheet.BALANCES } }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
            r.accountNowFrom?.let { Muted("Остатки: введены ${d(it)}, дальше пересчитаны по покупкам, платежам и поступлениям. Сверить — нажми на плитку.", Modifier.padding(bottom = 8.dp)) }
            val fundSum = r.fundNow.values.sum()
            if (s.funds.isNotEmpty()) Muted("Из них отложено на цели: ${money(fundSum)} ₽ — в «на жизнь» не входит.", Modifier.padding(bottom = 8.dp))
            val savSum = snap?.let { st -> s.rub(st.balances) { !it.inBudget } } ?: 0L
            if (s.accounts.any { !it.inBudget }) Row(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                Tile("🌱 Накопления (вне бюджета)", rub(savSum), C.tiles[6], Modifier.weight(1f)) { vm.tab(3) }
            }
            val cards = s.loans.filter { it.kind == LoanKind.CARD }
            if (cards.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                cards.take(2).forEach { c -> Tile("${c.title}, долг", "−" + money(r.cardNow[c.id] ?: c.balance), C.tiles[5], Modifier.weight(1f)) { vm.sheet.value = Sheet.BALANCES } }
                if (cards.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        // Долги
        item { Section("Долги", r.strategyFinish.values.firstOrNull()?.let { "досрочные — до ${monthName(it).lowercase()}" } ?: "", onRight = { vm.tab(2) }) }
        item {
            Card(onClick = { vm.tab(2) }) {
                val m = r.months.getOrNull(p.m)
                val dS = m?.debtStrategy ?: 0; val dA = m?.debtAll ?: 0
                Row(verticalAlignment = Alignment.CenterVertically) { Dot(C.pre); Spacer(Modifier.width(6.dp)); KV("Гашу досрочно", mln(dS), bold = true) }
                Row(verticalAlignment = Alignment.CenterVertically) { Dot(C.pay.copy(alpha = .55f)); Spacer(Modifier.width(6.dp)); KV("Все долги", mln(dA)) }
                StackBar(listOf(dS to C.pre, (dA - dS) to C.pay.copy(alpha = .55f)), 12.dp)
            }
        }
    }
}

@Composable
fun ActionRow(emoji: String, title: String, sub: String, right: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(emoji, fontSize = 20.sp); Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) { Text(title, style = MaterialTheme.typography.bodyMedium); Muted(sub) }
        right()
    }
}

/** Полоса остатка на жизнь с отметкой «где должен быть сегодня». */
@Composable
fun PaceBar(left: Float, plan: Float) {
    val ink = MaterialTheme.colorScheme.onSurface
    val track = C.live.copy(alpha = 0.16f)
    Column(Modifier.padding(top = 10.dp, bottom = 4.dp)) {
        androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(18.dp)) {
            val h = 14.dp.toPx(); val y = (size.height - h) / 2
            drawRoundRect(track, androidx.compose.ui.geometry.Offset(0f, y), androidx.compose.ui.geometry.Size(size.width, h), androidx.compose.ui.geometry.CornerRadius(h / 2))
            val w = size.width * left.coerceIn(0f, 1f)
            if (w > 0) drawRoundRect(if (left >= plan) C.live else C.pay, androidx.compose.ui.geometry.Offset(0f, y), androidx.compose.ui.geometry.Size(w, h), androidx.compose.ui.geometry.CornerRadius(h / 2))
            val x = size.width * plan.coerceIn(0f, 1f)
            drawLine(ink, androidx.compose.ui.geometry.Offset(x, 0f), androidx.compose.ui.geometry.Offset(x, size.height), 2.5.dp.toPx())
        }
        Box(Modifier.fillMaxWidth()) {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val off = (maxWidth * plan.coerceIn(0f, 1f) - 45.dp).coerceIn(0.dp, maxWidth - 90.dp)
                Text("план на сегодня", fontSize = 10.sp, modifier = Modifier.padding(start = off).width(90.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun MonthPager(vm: AppVM, r: Result) {
    val cur = r.now.period.m.coerceIn(0, r.months.lastIndex)
    val state = androidx.compose.foundation.pager.rememberPagerState(initialPage = cur) { r.months.size }
    val scope = rememberCoroutineScope()
    androidx.compose.foundation.pager.HorizontalPager(state, pageSpacing = 12.dp, verticalAlignment = Alignment.Top) { page ->
        val mo = r.months[page]
        Card {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (page > 0) "‹" else "", fontSize = 22.sp, modifier = Modifier.clickable(enabled = page > 0) { scope.launch { state.animateScrollToPage(page - 1) } }.padding(horizontal = 8.dp))
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(monthName(mo.ym), fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    if (page != cur) Text("к текущему", fontSize = 12.sp, color = C.acc, modifier = Modifier.clickable { scope.launch { state.animateScrollToPage(cur) } })
                    else Muted(if (page == 0) "текущий · план начинается с этого месяца" else "текущий месяц")
                }
                Text(if (page < r.months.lastIndex) "›" else "", fontSize = 22.sp, modifier = Modifier.clickable(enabled = page < r.months.lastIndex) { scope.launch { state.animateScrollToPage(page + 1) } }.padding(horizontal = 8.dp))
            }
            Spacer(Modifier.height(8.dp))
            Row {
                Column(Modifier.weight(1f)) { Muted("было на 1-е"); Text(money(mo.startMoney), fontWeight = FontWeight.Bold) }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) { Muted("доход"); Text(signed(mo.income), fontWeight = FontWeight.Bold, color = C.live) }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) { Muted("останется"); Text(money(mo.endMoney), fontWeight = FontWeight.Bold) }
            }
            Spacer(Modifier.height(8.dp))
            val parts = listOf(
                Triple(C.pay, "Платежи по кредитам", mo.loanPay), Triple(C.bill, "Обязательные расходы", mo.bills),
                Triple(C.pre, "Досрочное погашение", mo.prepay), Triple(C.big, "Покупки по плану", mo.plans),
                Triple(C.tiles[6], "В накопления", mo.save), Triple(C.tiles[4], "Отложено на цели", mo.fund),
                Triple(C.live, "На жизнь", mo.live),
            )
            StackBar(parts.map { it.third.coerceAtLeast(0) to it.first } + (mo.endMoney.coerceAtLeast(0) to C.res), 16.dp)
            Spacer(Modifier.height(8.dp))
            val total = mo.startMoney + mo.income
            parts.filter { it.third != 0L }.forEach { (c, t, v) ->
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                    Dot(c); Spacer(Modifier.width(8.dp))
                    Text(t, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Muted(if (total > 0) "${v * 100 / total}%" else "", Modifier.padding(end = 10.dp))
                    Text(money(v), fontWeight = FontWeight.SemiBold)
                }
            }
            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                Dot(C.res); Spacer(Modifier.width(8.dp))
                Text("Резерв на следующий месяц", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Text(money(mo.endMoney), fontWeight = FontWeight.SemiBold)
            }
            if (mo.closed.isNotEmpty()) Muted("🎉 закрываются: ${mo.closed.joinToString()}", color = C.live)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                mo.periods.forEach { pp -> Pill("${d(pp.start)}–${d(pp.end)}", if (pp.idx == r.now.period.idx) C.live else C.acc, filled = pp.idx == r.now.period.idx) { vm.go(Route.PeriodR(pp.idx)) } }
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                Muted("Резерв — деньги на платежи следующих месяцев, где доход меньше расходов", Modifier.weight(1f))
                Pill("почему? ›", C.acc) { vm.go(Route.IncomeReserve) }
            }
        }
    }
}
