package ru.vitaly.budget.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val liveFrac = if (p.live > 0) (n.left.toFloat() / p.live) else 0f
                    Ring(listOf(liveFrac to C.live), size = 118.dp, stroke = 11.dp,
                        inner = listOf((n.dayOfPeriod.toFloat() / p.days) to C.acc)) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Muted(toWhat)
                            Text("$daysToIncome ${dayWord(daysToIncome)}", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Muted("Осталось на жизнь до ${d(p.end)}")
                        Big(rub(n.left), 28, if (n.left < 0) C.pay else androidx.compose.ui.graphics.Color.Unspecified)
                        Muted("потрачено ${money(n.spent)} из ${money(p.live)}")
                        Text("${money(n.perDayLeft)} ₽/день · ${n.daysLeft} ${dayWord(n.daysLeft)}", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        if (n.perDayLeft < n.perDayPlan) Muted("план был ${money(n.perDayPlan)} ₽/день — тратишь быстрее", color = C.pay)
                        else Muted("план ${money(n.perDayPlan)} ₽/день — укладываешься", color = C.live)
                        Muted("идёт ${n.dayOfPeriod}-й день из ${p.days} (${d(p.start)}–${d(p.end)})")
                        if (n.nextIncomeDate != null) Muted("${d(n.nextIncomeDate)} придёт +${money(n.nextIncome)}", color = C.live)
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
        // Деньги периода
        item { Section("Деньги периода ${d(p.start)}–${d(p.end)}", rub(p.startMoney + p.income), onRight = { vm.go(Route.PeriodR(p.idx)) }) }
        item {
            Card(onClick = { vm.go(Route.PeriodR(p.idx)) }) {
                KV("Было ${money(p.startMoney)}, пришло", signed(p.income), bold = true, vColor = C.live)
                Spacer(Modifier.height(6.dp))
                StackBar(listOf(p.loanPay to C.pay, p.bills to C.bill, p.prepay to C.pre, p.plans to C.big, p.save to C.tiles[6], p.fund.coerceAtLeast(0) to C.tiles[4], p.live to C.live, p.endMoney.coerceAtLeast(0) to C.res))
                Spacer(Modifier.height(8.dp))
                Legend(listOf(
                    Triple(C.pay, "Платежи по кредитам", p.loanPay), Triple(C.bill, "Обязательные", p.bills),
                    Triple(C.pre, "Досрочно", p.prepay), Triple(C.big, "Покупки по плану", p.plans),
                    Triple(C.tiles[6], "В накопления", p.save), Triple(C.tiles[4], "Отложено", p.fund),
                    Triple(C.live, "На жизнь", p.live), Triple(C.res, "Резерв", p.endMoney),
                ))
                Spacer(Modifier.height(6.dp))
                val why = r.periods.drop(p.idx + 1).take(6).firstOrNull { it.income < it.loanPay + it.bills + it.live }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Muted(if (why != null) "Резерв — на платежи и период ${d(why.start)}–${d(why.end)}, где доход меньше расходов" else "Резерв — запас на следующие периоды",
                        modifier = Modifier.weight(1f))
                    Pill("почему? ›", C.acc) { vm.go(Route.IncomeReserve) }
                }
            }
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
