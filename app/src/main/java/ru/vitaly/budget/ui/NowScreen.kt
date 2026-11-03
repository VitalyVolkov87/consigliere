@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package ru.vitaly.budget.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import kotlin.math.roundToInt
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lock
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
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.vitaly.budget.data.AppState
import ru.vitaly.budget.data.Transfer
import ru.vitaly.budget.data.LoanKind
import ru.vitaly.budget.engine.ItemKind
import ru.vitaly.budget.engine.Result
import java.time.LocalDate
import java.time.temporal.ChronoUnit

@Composable
fun NowScreen(vm: AppVM, s: AppState, r: Result) {
    val n = r.now
    val cur = n.period
    var sel by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(cur.idx) }
    if (sel !in r.periods.indices) sel = cur.idx
    val p = r.periods[sel]
    val isCur = sel == cur.idx
    val past = p.end.isBefore(n.today)
    val spent = if (isCur) n.spent else if (past) (if (p.snapshotDate != null) p.spentKnown else p.purchases) else p.purchases
    val left = p.live - spent
    var editLive by remember { mutableStateOf(false) }
    val toWhat = when {
        n.nextIncomeDate == null -> "до конца"
        n.nextIncomeDate.dayOfMonth >= 25 -> "до аванса"
        else -> "до зарплаты"
    }
    val daysToIncome = n.nextIncomeDate?.let { ChronoUnit.DAYS.between(n.today, it).toInt() } ?: n.daysLeft
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val bank by ru.vitaly.budget.data.BankQueue.items.collectAsState()
    var showAll by remember { mutableStateOf(false) }
    var dateX by remember { mutableFloatStateOf(-1f) }
    var rowX by remember { mutableFloatStateOf(-1f) }
    Column(Modifier.fillMaxSize()) {
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    // после записи новой операции — показать список операций
    LaunchedEffect(vm.opsTick.value) { if (vm.opsTick.value > 0) { sel = cur.idx; listState.animateScrollToItem(1) } }
    LazyColumn(Modifier.weight(1f).padding(horizontal = 12.dp), state = listState, contentPadding = PaddingValues(bottom = 16.dp)) {
        item {
            Card(Modifier.swipe({ if (sel > 0) sel-- }, { if (sel < r.periods.lastIndex) sel++ })) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("‹", fontSize = 22.sp, modifier = Modifier.clickable { if (sel > 0) sel-- }.padding(horizontal = 8.dp))
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("${d(p.start)} – ${d(p.end)}", fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.onGloballyPositioned { dateX = it.boundsInRoot().left })
                        Muted(if (isCur) "текущий период" else if (past) "прошлый период" else "будущий период", color = if (isCur) null else C.big)
                    }
                    Text("›", fontSize = 22.sp, modifier = Modifier.clickable { if (sel < r.periods.lastIndex) sel++ }.padding(horizontal = 8.dp))
                }
                if (!isCur) Text("вернуться к сегодня", Modifier.fillMaxWidth().clickable { sel = cur.idx }.padding(bottom = 4.dp), fontSize = 12.sp, color = C.acc, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                Spacer(Modifier.height(6.dp))
                Row(Modifier.onGloballyPositioned { rowX = it.boundsInRoot().left }, verticalAlignment = Alignment.CenterVertically) {
                    // кольцо: зелёное — сколько осталось; трата открывает серое сверху по часовой;
                    // перерасход — светло-красное поверх серого, больше 100% — тёмно-красный второй круг
                    val ratio = if (p.live > 0) spent.toFloat() / p.live else if (spent > 0) 2f else 0f
                    Box(Modifier.size(104.dp), contentAlignment = Alignment.Center) {
                        val track = MaterialTheme.colorScheme.surfaceContainerHighest
                        val light = C.pay.copy(alpha = .45f)
                        androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                            val st = 12.dp.toPx(); val sz = androidx.compose.ui.geometry.Size(size.width - st, size.height - st)
                            val tl = androidx.compose.ui.geometry.Offset(st / 2, st / 2)
                            val stroke = androidx.compose.ui.graphics.drawscope.Stroke(st)
                            drawArc(track, 0f, 360f, false, tl, sz, style = stroke)
                            if (ratio <= 1f) {
                                if (p.live > 0) drawArc(C.live, -90f + 360f * ratio, 360f * (1f - ratio), false, tl, sz, style = stroke)
                            } else {
                                val over = ratio - 1f
                                drawArc(light, -90f, 360f * over.coerceAtMost(1f), false, tl, sz, style = stroke)
                                if (over > 1f) drawArc(C.pay, -90f, 360f * (over - 1f).coerceAtMost(1f), false, tl, sz, style = stroke)
                            }
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            if (ratio <= 1f) {
                                Text("${((1f - ratio) * 100).roundToInt()}%", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                                Text("осталось", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            } else {
                                Text(if (p.live > 0) "+${((ratio - 1f) * 100).roundToInt()}%" else "+", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = C.pay)
                                Text("выше плана", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    // левый край текста — под левым краем дат периода
                    val dens = androidx.compose.ui.platform.LocalDensity.current
                    val gap = with(dens) { (dateX - rowX - 104.dp.toPx()).toDp() }.let { if (dateX < 0 || rowX < 0 || it < 10.dp) 14.dp else it }
                    Spacer(Modifier.width(gap))
                    Column {
                        Muted(if (past) "Осталось на жизнь (итог периода)" else "Осталось на жизнь до ${d(p.end)}")
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Big(rub(left), 28, if (left < 0) C.pay else C.live)
                            Spacer(Modifier.width(8.dp))
                            if (p.liveIsManual) { RoundIcon(androidx.compose.material.icons.Icons.Filled.Lock, "Сумма задана вручную") { editLive = true }; Spacer(Modifier.width(6.dp)) }
                            RoundIcon(androidx.compose.material.icons.Icons.Filled.Edit, "Изменить сумму на жизнь") { editLive = true }
                        }
                        Muted("потрачено ${money(spent)} из ${money(p.live)}")
                        if (isCur) Muted(n.nextIncomeDate?.let { "$daysToIncome ${dayWord(daysToIncome)} $toWhat" } ?: "${n.daysLeft} ${dayWord(n.daysLeft)} до конца периода")
                        else Muted("${p.days} ${dayWord(p.days)}")
                    }
                }
                if (left < 0) Muted("Потрачено больше, чем было на этот период, на ${money(-left)} ₽ — следующие периоды пересчитаны с учётом этого.", Modifier.padding(top = 6.dp), color = C.pay)
            }
        }
        // на конкретной карте не хватит на платёж — предложить перевод
        // напоминание: сколько и на какой кредит внести досрочно в этом периоде
        val pres = p.items.filter { it.kind == ItemKind.PREPAY && it.amount > 0 && !it.date.isBefore(n.today) }
        if (pres.isNotEmpty()) item {
            Card(bg = C.live.copy(alpha = .14f)) {
                pres.forEach { e ->
                    Row(Modifier.fillMaxWidth().clickable { vm.openItem(e) }.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Внести досрочно ${money(e.amount)} ₽", fontWeight = FontWeight.Bold, color = C.live)
                            Muted(e.title.removePrefix("Досрочно → ") + " · до ${d(e.date)}" + if (e.account.isNotEmpty()) " · со «${e.account}»" else "")
                            r.prepayCut[e.key.removePrefix("pre|")]?.let { (was, now) -> Muted("Снижено с ${money(was)} до ${money(now)}: в этом периоде денег не хватает на всё, остальное перенесено в следующие.", color = C.bill) }
                        }
                        Text("›", color = C.acc)
                    }
                }
            }
        }
        // только нехватки этого периода (текущий и два следующих — листай периоды)
        val shorts = r.accountShort.filter { it.period == p.idx }
        if (shorts.isNotEmpty()) item {
            Card(bg = C.bill.copy(alpha = .14f)) {
                shorts.forEach { sh ->
                    val accName = s.acc(sh.accountId)?.name ?: "счёт"
                    val amt = ((sh.missing + 99) / 100) * 100
                    // откуда перевести: где свободно больше всего и не понадобится на свои платежи
                    val from = sh.spare.filter { (k, v) -> k != sh.accountId && v >= amt }.maxByOrNull { it.value }?.key?.let { s.acc(it) }
                    var open by remember(sh.accountId, sh.period) { mutableStateOf(false) }
                    Text("На «$accName» не хватит ${money(sh.missing)} ₽ к ${d(sh.date)}", fontWeight = FontWeight.Bold)
                    Muted("на " + sh.titles.joinToString(", ") { "«$it»" } + ". Траты на жизнь не учтены — с какой карты они будут, приложение не знает. Проверь и счёт, с которого платится каждый кредит.")
                    Text(if (open) "скрыть расчёт ▴" else "как посчитано ▾", color = C.acc, fontSize = 13.sp, modifier = Modifier.clickable { open = !open }.padding(vertical = 4.dp))
                    if (open) Column(Modifier.padding(bottom = 4.dp)) {
                        KV("на счёте сейчас", money(sh.start))
                        sh.steps.forEach { (dd, t, v) -> KV("${d(dd)} $t", (if (v > 0) "+" else "−") + money(kotlin.math.abs(v))) }
                        KV("= к ${d(sh.date)}", "−" + money(sh.missing), bold = true, vColor = C.pay)
                        Muted("Сумма на счёте — по последнему вводу остатков и операциям после него. Неверна — поправь остатки или операцию.")
                    }
                    if (from != null) Pill("перевести ${money(amt)} с «${from.name}»", C.acc) {
                        val td = sh.date.minusDays(1).let { if (it.isBefore(n.today)) n.today else it }
                        vm.update { st -> st.copy(transfers = st.transfers + Transfer(ru.vitaly.budget.data.newId(), td.toString(), from.id, sh.accountId, amt)) }
                    } else Muted("Ни на одном другом счёте не хватает свободных денег: на них самих впереди платежи.")
                    Spacer(Modifier.height(8.dp))
                }
            }
        }
        // денег не хватит на платежи и траты впереди
        r.deficit?.let { (dd, a) -> if (isCur) item {
            Card(bg = C.pay.copy(alpha = .14f), onClick = { vm.tab(1) }) {
                Text("Не хватит денег к ${d(dd)}", fontWeight = FontWeight.Bold, color = C.pay)
                Muted("Платежи и траты, которые уже стоят на эти даты, больше денег, что будут на счетах: не хватает ${money(a)} ₽. На жизнь до этой даты уже ноль. Перенеси или уменьши трату на дату, сократи досрочку или добавь доход.")
            }
        } }
        // траты и платежи с начала периода по сегодня
        item {
            val ops = ArrayList<Triple<LocalDate, String, Long>>() // дата, название, сумма со знаком
            val opItems = ArrayList<ru.vitaly.budget.engine.PeriodItem?>()
            val until = if (isCur) n.today else p.end
            val ps = s.purchases.filter { pu -> runCatching { LocalDate.parse(pu.date) }.getOrNull()?.let { !it.isBefore(p.start) && !it.isAfter(until) } == true }
            p.items.filter { !it.date.isAfter(until) && it.kind != ItemKind.FUND && it.amount != 0L }.forEach { e ->
                ops.add(Triple(e.date, "${e.emoji} ${e.title}", if (e.kind == ItemKind.INCOME) e.amount else -e.amount)); opItems.add(e)
            }
            val purchIdx = ops.size
            ps.forEach { pu -> ops.add(Triple(LocalDate.parse(pu.date), "🛒 " + pu.name.ifEmpty { pu.category.ifEmpty { "Трата" } } + (pu.category.takeIf { it.isNotEmpty() && pu.name.isNotEmpty() }?.let { " · $it" } ?: ""), -pu.amount)); opItems.add(null) }
            val rc = p.recon
            val unrec = rc?.unrecorded ?: 0L
            Section(if (isCur) "С ${d(p.start)} по сегодня" else "Операции ${d(p.start)} – ${d(p.end)}", "все ›", onRight = { vm.tab(2) })
            Card {
                val order = ops.indices.sortedWith(compareByDescending<Int> { ops[it].first }.thenBy { it })
                if (order.isEmpty() && rc == null) Muted("Пока ничего. Нажми «+», чтобы записать трату, или внеси остатки — незаписанные траты посчитаются сами.")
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
                if (rc != null && unrec != 0L) Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(d(rc.date), Modifier.width(44.dp), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Column(Modifier.weight(1f)) {
                        Text(if (unrec > 0) "Не записано" else "Осталось больше — разложено на следующие периоды")
                        Muted("на счетах по расчёту ${money(rc.expected)}, введено ${money(rc.actual)}" +
                            if (rc.cardActual != rc.cardExpected) "\nдолг по кредиткам по расчёту ${money(rc.cardExpected)}, введено ${money(rc.cardActual)}" else "")
                    }
                    Text((if (unrec > 0) "−" else "+") + money(kotlin.math.abs(unrec)), fontWeight = FontWeight.SemiBold)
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
                                vm.update { st -> st.copy(purchases = st.purchases + ru.vitaly.budget.data.Purchase(ru.vitaly.budget.data.newId(), t.date, t.merchant, "", t.amount, accId, created = System.currentTimeMillis())) }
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
        val upcoming = if (!isCur) emptyList() else r.periods.drop(p.idx).take(4).flatMap { it.items }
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
    }
    // закреплённый снизу блок: деньги на счетах и кредитках
    PinnedMoney(vm, s, r, showAll) { showAll = !showAll }
    if (editLive) LiveEditDialog(vm, p) { editLive = false }
    }
}

@Composable
private fun LiveEditDialog(vm: AppVM, p: ru.vitaly.budget.engine.Period, close: () -> Unit) {
    var v by remember { mutableStateOf<Long?>(p.live) }
    val key = "${p.m}|${p.q}"
    fun save() { val x = v; if (x != null && x >= 0) vm.update { st -> st.copy(liveOverride = st.liveOverride + (key to x)) }; close() }
    androidx.compose.material3.ModalBottomSheet(onDismissRequest = close) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            Text("На жизнь ${d(p.start)} – ${d(p.end)}", fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                MoneyField(v, { v = it }, Modifier.weight(1f), width = 200.dp)
                Spacer(Modifier.width(10.dp))
                androidx.compose.material3.Button(onClick = { save() }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Сохранить") }
            }
            Spacer(Modifier.height(12.dp))
            // расчётная сумма: нажатие возвращает её вместо своей
            Row(Modifier.fillMaxWidth().clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                .clickable { vm.update { st -> st.copy(liveOverride = st.liveOverride - key) }; close() }
                .padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Muted("Расчёт приложения")
                    Text(rub(p.liveRecommended), fontWeight = FontWeight.Bold, fontSize = 17.sp, color = C.live)
                }
                Text(if (p.liveIsManual) "вернуть" else "сейчас", color = if (p.liveIsManual) C.acc else MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.SemiBold)
            }
            Muted("Своя сумма действует только в этом периоде и помечается замочком. Разница уходит в следующие периоды по правилу из «Настройки → На жизнь».", Modifier.padding(top = 10.dp))
        }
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
    val dens = androidx.compose.ui.platform.LocalDensity.current
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, shadowElevation = 6.dp,
        modifier = Modifier.onGloballyPositioned { c -> vm.pinnedHeight.value = with(dens) { c.size.height.toDp() } }) {
        Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 8.dp)) {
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
            if (tiles.size > 2) Text(if (showAll) "свернуть ▴" else "ещё ${tiles.size - 2} ▾", Modifier.fillMaxWidth().clickable { toggle() }.padding(top = 0.dp, bottom = 6.dp),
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

