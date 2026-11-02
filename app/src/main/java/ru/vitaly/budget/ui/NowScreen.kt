package ru.vitaly.budget.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val bank by ru.vitaly.budget.data.BankQueue.items.collectAsState()
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp), contentPadding = PaddingValues(bottom = 96.dp)) {
        item {
            Card {
                Muted("Осталось на жизнь до ${d(p.end)} включительно")
                Big(rub(n.left), 30, if (n.left < 0) C.pay else androidx.compose.ui.graphics.Color.Unspecified)
                Spacer(Modifier.height(8.dp))
                val frac = if (p.live > 0) (n.spent.toFloat() / p.live).coerceIn(0f, 1f) else 0f
                ProgressBar(frac, if (n.left < 0) C.pay else C.live, height = 12.dp)
                Spacer(Modifier.height(6.dp))
                Row {
                    Muted("потрачено ${money(n.spent)} из ${money(p.live)}", Modifier.weight(1f))
                    Muted("${n.daysLeft} ${dayWord(n.daysLeft)} до ${n.nextIncomeDate?.let { "поступления" } ?: "конца периода"}")
                }
                if (n.left < 0) Muted("Потрачено больше, чем было на этот период, на ${money(-n.left)} ₽ — разница уменьшит «на жизнь» в следующих периодах.", Modifier.padding(top = 4.dp), color = C.pay)
            }
        }
        // траты из уведомлений банка — ждут подтверждения
        if (bank.isNotEmpty()) {
            item { Section("Из уведомлений банка") }
            item {
                Card {
                    Muted("Нажми «записать» — трата добавится. Нажми на строку — поправить сумму, категорию, счёт.")
                    bank.sortedByDescending { it.date }.take(8).forEach { t ->
                        val accId = s.bankAccounts[t.pkg] ?: s.purchases.lastOrNull()?.accountId ?: s.accounts.firstOrNull { it.inBudget }?.id ?: ""
                        Row(Modifier.fillMaxWidth().clickable { vm.bankTx.value = t; vm.sheet.value = Sheet.PURCHASE }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("${money(t.amount)} ₽" + if (t.merchant.isNotBlank()) " · ${t.merchant}" else "", fontWeight = FontWeight.SemiBold, maxLines = 1)
                                Muted("${t.app} · ${runCatching { d(LocalDate.parse(t.date)) }.getOrDefault(t.date)} → ${s.acc(accId)?.name ?: s.loans.firstOrNull { it.id == accId }?.name ?: "счёт"}")
                            }
                            Pill("записать", C.live) {
                                vm.update { st -> st.copy(purchases = st.purchases + ru.vitaly.budget.data.Purchase(ru.vitaly.budget.data.newId(), t.date, t.merchant, "", t.amount, accId)) }
                                ru.vitaly.budget.data.BankQueue.remove(ctx, t.id)
                            }
                            Spacer(Modifier.width(6.dp))
                            Pill("✕", C.res) { ru.vitaly.budget.data.BankQueue.remove(ctx, t.id) }
                        }
                    }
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
                        Row(Modifier.fillMaxWidth().clickable { vm.openItem(e) }.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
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
        // Запланированные покупки, дата которых подошла
        val pending = r.periods.subList((p.idx - 3).coerceAtLeast(0), p.idx + 1).flatMap { it.items }
            .filter { it.kind == ItemKind.PLAN && !it.done }.sortedBy { it.date }
        if (pending.isNotEmpty()) {
            item { Section("Покупки по плану") }
            item {
                Card {
                    pending.forEach { e ->
                        ActionRow(e.emoji, "${e.title} · ${d(e.date)}", "−" + money(e.amount) + if (e.account.isNotEmpty()) " · ${e.account}" else "") {
                            Pill(if (e.date.isAfter(n.today)) "›" else "Купил?", C.acc) { vm.openItem(e) }
                        }
                    }
                    Muted("Купил — отметь и впиши фактическую цену; передумал — перенеси или отмени.")
                }
            }
        }
        // Траты периода
        item { Section("Траты с ${d(p.start)}", "история ›", onRight = { vm.tab(2) }) }
        item {
            Card(onClick = { vm.tab(2) }) {
                val ps = s.purchases.filter { pu -> runCatching { java.time.LocalDate.parse(pu.date) }.getOrNull()?.let { !it.isBefore(p.start) && !it.isAfter(p.end) } == true }
                val byCat = ps.groupBy { it.category.ifEmpty { "Без категории" } }.mapValues { e -> e.value.sumOf { it.amount } }.toList().sortedByDescending { it.second }
                val other = (n.spent - ps.sumOf { it.amount }).coerceAtLeast(0)
                if (byCat.isEmpty() && other == 0L) Muted("Пока ничего. Нажми «+», чтобы записать трату, или сверь остатки — приложение посчитает траты само.")
                StackBar(byCat.mapIndexed { i, (_, v) -> v to C.catColors[i % (C.catColors.size - 1)] } + (other to C.res), 10.dp)
                Spacer(Modifier.height(6.dp))
                byCat.take(5).forEachIndexed { i, (c, v) -> Row(verticalAlignment = Alignment.CenterVertically) { Dot(C.catColors[i % (C.catColors.size - 1)]); Spacer(Modifier.width(6.dp)); KV(c, money(v)) } }
                if (other > 0) Row(verticalAlignment = Alignment.CenterVertically) { Dot(C.res); Spacer(Modifier.width(6.dp)); KV("Другое (не записано)", money(other)) }
            }
        }
        item {
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryButton("📜 Все расходы", Modifier.weight(1f)) { vm.tab(2) }
                SecondaryButton("🧾 Постоянные", Modifier.weight(1f)) { vm.go(Route.Bills) }
            }
        }
        // Мои деньги
        val snap = s.snapshots.maxByOrNull { it.date }
        item { Section("Мои деньги", "сверить ›", onRight = { vm.sheet.value = Sheet.BALANCES }) }
        item {
            val accs = s.accounts.filter { it.inBudget }
            accs.chunked(2).forEach { row ->
                Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { a -> Tile(a.name + (s.funds.filter { f -> f.accountId == a.id }.sumOf { f -> r.fundNow[f.id] ?: 0L }.takeIf { it > 0 }?.let { " · не трогать ${money(it)}" } ?: ""), money(r.accountNow[a.id] ?: snap?.balances?.get(a.id) ?: 0) + if (a.currency != "RUB") " " + ru.vitaly.budget.data.Rates.sign(a.currency) else "", C.tiles[a.color % C.tiles.size], Modifier.weight(1f)) { vm.sheet.value = Sheet.BALANCES } }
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
                cards.take(2).forEach { c -> val debtC = r.cardNow[c.id] ?: c.balance
                    if (c.limit > 0) Tile("${c.name} · доступно", money((c.limit - debtC).coerceAtLeast(0)), C.tiles[5], Modifier.weight(1f), sub = "долг ${money(debtC)} из ${money(c.limit)}") { vm.sheet.value = Sheet.BALANCES }
                    else Tile("${c.name} · долг", "−" + money(debtC), C.tiles[5], Modifier.weight(1f)) { vm.sheet.value = Sheet.BALANCES } }
                if (cards.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        // Долги
        item { Section("Долги", r.strategyFinish.values.firstOrNull()?.let { "досрочные — до ${monthName(it).lowercase()}" } ?: "", onRight = { vm.tab(4) }) }
        item {
            Card(onClick = { vm.tab(4) }) {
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
                Text("должно остаться", fontSize = 10.sp, modifier = Modifier.padding(start = off).width(90.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
        }
    }
}

