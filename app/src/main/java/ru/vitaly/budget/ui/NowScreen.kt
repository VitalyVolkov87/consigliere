package ru.vitaly.budget.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.CreditScore
import ru.vitaly.budget.data.Bill
import androidx.compose.material3.Surface
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
    var showAll by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
    LazyColumn(Modifier.weight(1f).padding(horizontal = 12.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
        item {
            Card {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val frac = if (p.live > 0) (n.spent.toFloat() / p.live).coerceIn(0f, 1f) else 0f
                    Box(Modifier.size(104.dp), contentAlignment = Alignment.Center) {
                        val track = MaterialTheme.colorScheme.surfaceContainerHighest
                        val col = if (n.left < 0) C.pay else C.live
                        androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                            val st = 12.dp.toPx(); val sz = androidx.compose.ui.geometry.Size(size.width - st, size.height - st)
                            val tl = androidx.compose.ui.geometry.Offset(st / 2, st / 2)
                            drawArc(track, 0f, 360f, false, tl, sz, style = androidx.compose.ui.graphics.drawscope.Stroke(st))
                            drawArc(col, -90f, 360f * frac, false, tl, sz, style = androidx.compose.ui.graphics.drawscope.Stroke(st, cap = androidx.compose.ui.graphics.StrokeCap.Round))
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("${(frac * 100).toInt()}%", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                            Text("потрачено", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Muted("Осталось на жизнь до ${d(p.end)}")
                        Big(rub(n.left), 28, if (n.left < 0) C.pay else C.live)
                        Muted("потрачено ${money(n.spent)} из ${money(p.live)}")
                        Muted(n.nextIncomeDate?.let { "$daysToIncome ${dayWord(daysToIncome)} $toWhat" } ?: "${n.daysLeft} ${dayWord(n.daysLeft)} до конца периода")
                    }
                }
                if (n.left < 0) Muted("Потрачено больше, чем было на этот период, на ${money(-n.left)} ₽.", Modifier.padding(top = 6.dp), color = C.pay)
            }
        }
        // траты и платежи с начала периода по сегодня
        item {
            val ops = ArrayList<Triple<LocalDate, String, Long>>() // дата, название, сумма со знаком
            val opItems = ArrayList<ru.vitaly.budget.engine.PeriodItem?>()
            val ps = s.purchases.filter { pu -> runCatching { LocalDate.parse(pu.date) }.getOrNull()?.let { !it.isBefore(p.start) && !it.isAfter(n.today) } == true }
            p.items.filter { !it.date.isAfter(n.today) && it.kind != ItemKind.FUND && it.amount != 0L }.forEach { e ->
                ops.add(Triple(e.date, "${e.emoji} ${e.title}", if (e.kind == ItemKind.INCOME) e.amount else -e.amount)); opItems.add(e)
            }
            val purchIdx = ops.size
            ps.forEach { pu -> ops.add(Triple(LocalDate.parse(pu.date), "🛒 " + pu.name.ifEmpty { pu.category.ifEmpty { "Трата" } } + (pu.category.takeIf { it.isNotEmpty() && pu.name.isNotEmpty() }?.let { " · $it" } ?: ""), -pu.amount)); opItems.add(null) }
            val unrec = (n.spent - ps.sumOf { it.amount }).coerceAtLeast(0)
            Section("С ${d(p.start)} по сегодня", "все ›", onRight = { vm.tab(2) })
            Card {
                val order = ops.indices.sortedWith(compareByDescending<Int> { ops[it].first }.thenBy { it })
                if (order.isEmpty() && unrec == 0L) Muted("Пока ничего. Нажми «+», чтобы записать трату, или внеси остатки — траты посчитаются сами.")
                order.forEach { i ->
                    val (dt, t, v) = ops[i]
                    val item = opItems[i]
                    val pu = if (i >= purchIdx) ps[i - purchIdx] else null
                    Row(Modifier.fillMaxWidth().clickable { if (item != null) vm.openItem(item) else if (pu != null) vm.go(Route.PurchaseR(pu.id)) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(d(dt), Modifier.width(44.dp), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(t, Modifier.weight(1f), maxLines = 1)
                        Text((if (v > 0) "+" else "−") + money(kotlin.math.abs(v)), fontWeight = FontWeight.SemiBold, color = if (v > 0) C.live else if (item?.kind == ItemKind.LOAN) C.pay else MaterialTheme.colorScheme.onSurface)
                    }
                }
                if (unrec > 0) Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("", Modifier.width(44.dp))
                    Column(Modifier.weight(1f)) { Text("Не записано"); Muted("по остаткам на счетах") }
                    Text("−" + money(unrec), fontWeight = FontWeight.SemiBold)
                }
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
    }
    // закреплённый снизу блок: деньги на счетах и кредитках
    PinnedMoney(vm, s, r, showAll) { showAll = !showAll }
    }
}

@Composable
private fun PinnedMoney(vm: AppVM, s: AppState, r: Result, showAll: Boolean, toggle: () -> Unit) {
    val snap = s.snapshots.maxByOrNull { it.date }
    val accs = s.accounts.filter { it.inBudget }
    val cards = s.loans.filter { it.kind == LoanKind.CARD }
    fun accVal(id: String) = r.accountNow[id] ?: snap?.balances?.get(id) ?: 0L
    val onAccounts = accs.sumOf { a -> Math.round(accVal(a.id) * s.rate(a.currency)) }
    val cardAvail = cards.filter { it.limit > 0 }.sumOf { c -> (c.limit - (r.cardNow[c.id] ?: c.balance)).coerceAtLeast(0) }
    data class T(val name: String, val value: String, val color: androidx.compose.ui.graphics.Color, val sub: String?, val icon: androidx.compose.ui.graphics.vector.ImageVector)
    fun iconOf(a: ru.vitaly.budget.data.Account) = when (a.kind) {
        ru.vitaly.budget.data.AccountKind.CARD -> androidx.compose.material.icons.Icons.Filled.CreditCard
        ru.vitaly.budget.data.AccountKind.SAVINGS -> androidx.compose.material.icons.Icons.Filled.Savings
        ru.vitaly.budget.data.AccountKind.DEPOSIT -> androidx.compose.material.icons.Icons.Filled.AccountBalance
        ru.vitaly.budget.data.AccountKind.CASH -> androidx.compose.material.icons.Icons.Filled.Payments
        ru.vitaly.budget.data.AccountKind.INVEST -> androidx.compose.material.icons.Icons.AutoMirrored.Filled.TrendingUp
    }
    val tiles = accs.map { a -> T(a.name, money(accVal(a.id)) + if (a.currency != "RUB") " " + ru.vitaly.budget.data.Rates.sign(a.currency) else " ₽", C.tiles[a.color % C.tiles.size],
        s.funds.filter { f -> f.accountId == a.id }.sumOf { f -> r.fundNow[f.id] ?: 0L }.takeIf { it > 0 }?.let { "из них на цели ${money(it)} ₽" }, iconOf(a)) } +
        cards.map { c -> val debtC = r.cardNow[c.id] ?: c.balance
            T(c.name, if (c.limit > 0) money((c.limit - debtC).coerceAtLeast(0)) + " ₽" else "−" + money(debtC) + " ₽", C.tiles[5],
                if (c.limit > 0) "доступно · долг ${money(debtC)}" else "долг по карте", androidx.compose.material.icons.Icons.Filled.CreditScore) } +
        s.accounts.filter { !it.inBudget }.map { a -> T(a.name, money(snap?.balances?.get(a.id) ?: 0L) + " ₽", C.tiles[6], "накопления, не в бюджете", iconOf(a)) }
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, shadowElevation = 6.dp) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f)) { Muted("Остаток на картах и счетах"); Text(rub(onAccounts), fontWeight = FontWeight.Bold, fontSize = 17.sp) }
                if (cards.any { it.limit > 0 }) Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) { Muted("Доступно по кредиткам"); Text(rub(cardAvail), fontWeight = FontWeight.Bold, fontSize = 17.sp, color = C.tiles[5]) }
            }
            val shown = if (showAll) tiles else tiles.take(2)
            shown.chunked(2).forEach { row ->
                Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { t -> Tile(t.name, t.value, t.color, Modifier.weight(1f).height(92.dp), sub = t.sub ?: " ", icon = t.icon) { vm.sheet.value = Sheet.BALANCES } }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
            if (tiles.size > 2) Text(if (showAll) "свернуть ▴" else "ещё ${tiles.size - 2} ▾", Modifier.fillMaxWidth().clickable { toggle() }.padding(vertical = 4.dp),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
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

