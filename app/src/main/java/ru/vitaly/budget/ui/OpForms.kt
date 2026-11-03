@file:OptIn(ExperimentalLayoutApi::class)

package ru.vitaly.budget.ui

import androidx.compose.foundation.layout.*
import androidx.compose.ui.unit.sp
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ru.vitaly.budget.data.*
import ru.vitaly.budget.engine.Result
import java.time.LocalDate
import java.time.YearMonth

/*
 * Единая механика операций: трата, доход, перевод.
 * Нет деления на «было» и «планирую»: у операции дата (прошлая или будущая) и сумма.
 * Режимы: «Разово» (на дату) и «Регулярно» (число месяца, как часто, с/по).
 */

private val modeNames = listOf("Разово", "Регулярно")

/** Когда: дата для разовой операции, правило — для регулярной. */
class WhenState(today: LocalDate) {
    var dateT by mutableStateOf(fmtDmy(today.toString()))
    var day by mutableIntStateOf(today.dayOfMonth)
    /** 0 — каждый месяц, 1 — раз в квартал, 2 — раз в год */
    var freq by mutableIntStateOf(0)
    var fromT by mutableStateOf("")
    var toT by mutableStateOf("")

    fun date(): LocalDate? = parseDmy(dateT)
    fun months(today: LocalDate): List<Int> = when (freq) {
        1 -> (0..3).map { ((today.monthValue - 1 + it * 3) % 12) + 1 }.sorted()
        2 -> listOf(today.monthValue)
        else -> emptyList()
    }
    fun from(): String? = parseMy(fromT)?.toString()
    fun to(): String? = parseMy(toT)?.toString()
}

@Composable
fun WhenBlock(mode: Int, w: WhenState, today: LocalDate) {
    Muted("Когда", Modifier.padding(top = 6.dp, bottom = 4.dp))
    if (mode == 0) {
        FlowRow {
            listOf("вчера" to -1L, "сегодня" to 0L, "завтра" to 1L, "через неделю" to 7L).forEach { (t, dd) ->
                val v = fmtDmy(today.plusDays(dd).toString()); ChipSel(t, w.dateT == v) { w.dateT = v }
            }
        }
        FieldRow("Дата") { DateText(w.dateT, { w.dateT = it }, Modifier.width(144.dp), align = TextAlign.Center) }
    } else {
        FlowRow { listOf("каждый месяц", "раз в квартал", "раз в год").forEachIndexed { i, t -> ChipSel(t, w.freq == i) { w.freq = i } } }
        FieldRow("Число месяца") { IntField(w.day, { w.day = it.coerceIn(1, 31) }) }
        FieldRow("С месяца") { DateText(w.fromT, { w.fromT = it }, Modifier.width(118.dp), "сразу", TextAlign.Center, month = true) }
        FieldRow("По месяц") { DateText(w.toT, { w.toT = it }, Modifier.width(118.dp), "без конца", TextAlign.Center, month = true) }
        if (w.freq > 0) Muted(if (w.freq == 1) "в ${w.months(today).joinToString { monthAbbr(YearMonth.of(2000, it)) }}" else "каждый ${java.time.Month.of(today.monthValue).getDisplayName(java.time.format.TextStyle.FULL_STANDALONE, java.util.Locale("ru"))}")
    }
}

@Composable
private fun AmountBlock(label: String, amount: Long?, onChange: (Long?) -> Unit) {
    Muted(label, Modifier.fillMaxWidth().wrapContentWidth(Alignment.CenterHorizontally))
    MoneyField(amount, onChange, Modifier.fillMaxWidth().wrapContentWidth(Alignment.CenterHorizontally), width = 200.dp, placeholder = "0")
}

@Composable
fun QuickAdd(vm: AppVM, s: AppState, r: Result, start: Sheet) {
    var tab by remember { mutableIntStateOf(when (start) { Sheet.PURCHASE -> 0; Sheet.INCOME -> 1; Sheet.BALANCES -> 4 }) }
    var mode by remember { mutableIntStateOf(0) }
    val w = remember { WhenState(r.today) }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
        OpTabs(tab) { tab = it }
        if (tab < 3) Segmented(modeNames, mode) { mode = it }
        when (tab) {
            0 -> SpendForm(vm, s, r, mode, w)
            1 -> IncomeOpForm(vm, s, r, mode, w)
            2 -> TransferOpForm(vm, s, r, mode, w)
            3 -> PrepayOpForm(vm, s, r, w)
            else -> BalancesForm(vm, s, r)
        }
    }
}

/* ---------------- трата ---------------- */
@Composable
private fun SpendForm(vm: AppVM, s: AppState, r: Result, mode: Int, w: WhenState) {
    val bt = vm.bankTx.value
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var amount by remember { mutableStateOf<Long?>(bt?.amount) }
    var name by remember { mutableStateOf(bt?.merchant ?: "") }
    var cat by remember { mutableStateOf(bt?.let { b -> s.purchases.lastOrNull { it.name == b.merchant && b.merchant.isNotBlank() }?.category } ?: "") }
    var acc by remember { mutableStateOf(bt?.let { s.bankAccounts[it.pkg] } ?: s.purchases.lastOrNull()?.accountId ?: s.accounts.firstOrNull { it.inBudget }?.id ?: "") }
    LaunchedEffect(bt) { if (bt != null) w.dateT = fmtDmy(bt.date) }
    DisposableEffect(Unit) { onDispose { vm.bankTx.value = null } }
    val dt = w.date()
    val future = mode == 1 || (dt != null && dt.isAfter(r.today))
    Column {
        AmountBlock("Сумма", amount) { amount = it }
        Spacer(Modifier.height(10.dp))
        TextFieldY(name, { name = it }, Modifier.fillMaxWidth(), placeholder = if (mode == 1) "Что (квартплата, интернет, подписка…)" else "Что (не обязательно)")
        val sugg = (if (mode == 1) s.bills.map { it.name } else s.purchases.map { it.name } + s.plans.map { it.name })
            .filter { it.isNotEmpty() && (name.isEmpty() || it.contains(name, true)) && it != name }
            .groupingBy { it }.eachCount().toList().sortedByDescending { it.second }.take(5).map { it.first }
        if (sugg.isNotEmpty()) FlowRow(Modifier.padding(top = 6.dp)) { sugg.forEach { n -> ChipSel(n, false) {
            name = n; s.purchases.lastOrNull { it.name == n }?.let { p -> cat = p.category; acc = p.accountId } } } }
        Muted("Категория", Modifier.padding(top = 8.dp, bottom = 4.dp))
        FlowRow { s.categories.forEach { c -> ChipSel(c, c == cat) { cat = if (cat == c) "" else c } } }
        WhenBlock(mode, w, r.today)
        Muted("Со счёта", Modifier.padding(top = 4.dp, bottom = 4.dp))
        FlowRow {
            if (future) ChipSel("Пока не знаю", acc.isEmpty()) { acc = "" }
            s.accounts.filter { it.inBudget }.forEach { a -> ChipSel(a.name, a.id == acc) { acc = a.id } }
            if (!future) s.loans.filter { it.kind == LoanKind.CARD }.forEach { c -> ChipSel("💳 ${c.name}", c.id == acc) { acc = c.id } }
        }
        if (!future && acc.isEmpty()) LaunchedEffect(Unit) { acc = s.accounts.firstOrNull { it.inBudget }?.id ?: "" }
        if (!future && s.loans.any { it.id == acc && it.kind == LoanKind.CARD }) Muted("С кредитки: долг по карте вырастет, обязательный платёж пересчитается.")
        Muted(when {
            mode == 1 -> "Регулярный платёж каждый раз учитывается сам. Сумму конкретного месяца можно поправить, нажав на него в «Месяцах»."
            future -> "Трата на будущую дату: деньги на неё заранее отложатся из «на жизнь», чтобы к дате хватило."
            else -> "Трата уменьшит «на жизнь» этого периода. Без категории попадёт в «Другое»."
        }, Modifier.padding(top = 6.dp))
        PrimaryButton(if (mode == 1) "Добавить регулярный платёж" else "Записать") {
            val a = amount ?: return@PrimaryButton
            if (a <= 0) return@PrimaryButton
            val title = name.trim().ifEmpty { cat.ifEmpty { if (mode == 1) "Платёж" else "Покупка" } }
            if (mode == 1) vm.update { st -> st.copy(bills = st.bills + Bill(newId(), title, "🧾", a, w.day, acc, months = w.months(r.today), from = w.from(), to = w.to())) }
            else {
                val d0 = dt ?: return@PrimaryButton
                if (d0.isAfter(r.today)) vm.update { st -> st.copy(plans = st.plans + PlannedItem(newId(), title, "🛍", a, d0.toString(), accountId = acc, category = cat)) }
                else {
                    if (bt != null) { BankQueue.remove(ctx, bt.id); vm.update { st -> st.copy(bankAccounts = st.bankAccounts + (bt.pkg to acc)) } }
                    vm.update { st -> st.copy(purchases = st.purchases + Purchase(newId(), d0.toString(), name.trim(), cat, a, acc, created = System.currentTimeMillis())) }
                    vm.opsTick.intValue++
                }
            }
            vm.sheet.value = null
        }
    }
}

/** Сумма дохода: постоянная или плавающая (минимум, максимум и что брать в расчёт). Одна форма для быстрого ввода и карточки дохода. */
@Composable
fun IncomeAmount(o: OtherIncome, set: (OtherIncome) -> Unit) {
    Segmented(listOf("Сумма постоянная", "Сумма плавает"), if (o.floating) 1 else 0) { i ->
        set(if (i == 0) o.copy(minAmount = null, maxAmount = null) else o.copy(minAmount = o.amount, maxAmount = o.amount, use = 1))
    }
    if (!o.floating) FieldRow("Сумма") { MoneyField(o.amount, { set(o.copy(amount = it ?: 0)) }, width = 150.dp) }
    else {
        FieldRow("Минимум") { MoneyField(o.minAmount, { set(o.copy(minAmount = it ?: 0)) }, width = 150.dp) }
        FieldRow("Максимум") { MoneyField(o.maxAmount, { set(o.copy(maxAmount = it ?: 0)) }, width = 150.dp) }
        Muted("Считать в плане", Modifier.padding(top = 4.dp, bottom = 4.dp))
        FlowRow { listOf("минимум", "среднее", "максимум", "своя сумма").forEachIndexed { i, t -> ChipSel(t, o.use == i) { set(o.copy(use = i, amount = if (i == 3 && o.amount == 0L) o.effective else o.amount)) } } }
        if (o.use == 3) FieldRow("Своя сумма") { MoneyField(o.amount, { set(o.copy(amount = it ?: 0)) }, width = 150.dp) }
        else Muted("в расчёт идёт ${money(o.effective)} ₽")
    }
}

/* ---------------- доход ---------------- */
@Composable
private fun IncomeOpForm(vm: AppVM, s: AppState, r: Result, mode: Int, w: WhenState) {
    var inc by remember { mutableStateOf(OtherIncome("", "", "💵", 0, accountId = s.salaries.firstOrNull()?.accountId?.takeIf { it.isNotEmpty() } ?: s.accounts.firstOrNull { it.inBudget }?.id ?: "")) }
    // премия по работе хранится в настройках зарплаты (одно место), а добавить её можно и отсюда
    val prof = s.salaries.firstOrNull()
    var bonus by remember { mutableStateOf(false) }
    var withAllow by remember { mutableStateOf(true) }
    var bonusMonthT by remember { mutableStateOf(fmtMy(YearMonth.from(r.today).toString())) }
    val isBonus = bonus && prof != null
    Column {
        if (prof != null) Segmented(listOf("Доход", "Премия на работе"), if (bonus) 1 else 0) { bonus = it == 1 }
        if (isBonus) {
            AmountBlock("Премия до налога", inc.amount.takeIf { it > 0 }) { inc = inc.copy(amount = it ?: 0) }
            val k = (prof!!.rkPct + prof.snPct) / 100
            if (k > 0) Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text("Начислять районный и северные") }
                androidx.compose.material3.Switch(withAllow, { withAllow = it })
            }
            if (mode == 0) FieldRow("За какой месяц") { DateText(bonusMonthT, { bonusMonthT = it }, Modifier.width(144.dp), month = true) }
            else FlowRow { listOf("каждый месяц", "раз в квартал", "раз в год").forEachIndexed { i, t -> ChipSel(t, w.freq == i) { w.freq = i } } }
            if (inc.amount > 0) Muted("на руки ≈ ${money(Math.round(inc.amount * (1 + if (withAllow) k else 0.0) * 0.87))} ₽ — придёт вместе с зарплатой за этот месяц, налог посчитается по шкале", color = C.live)
            Muted("Премия сохранится в настройках зарплаты («Доходы → зарплата → Премии») — там её можно изменить или удалить.", Modifier.padding(top = 6.dp))
        } else {
            if (mode == 1) IncomeAmount(inc) { inc = it }
            else AmountBlock("Сумма", inc.amount.takeIf { it > 0 }) { inc = inc.copy(amount = it ?: 0) }
            Spacer(Modifier.height(10.dp))
            TextFieldY(inc.name, { inc = inc.copy(name = it) }, Modifier.fillMaxWidth(), placeholder = "Откуда (подработка, аренда, возврат долга…)")
            val sugg = (s.otherIncomes.map { it.name } + listOf("Подработка", "Аренда", "Возврат долга", "Кешбэк", "Продажа", "Подарок"))
                .distinct().filter { it != inc.name && (inc.name.isEmpty() || it.contains(inc.name, true)) }.take(6)
            FlowRow(Modifier.padding(top = 6.dp)) { sugg.forEach { n -> ChipSel(n, false) { inc = inc.copy(name = n) } } }
            WhenBlock(mode, w, r.today)
            Muted("На счёт", Modifier.padding(top = 4.dp, bottom = 4.dp))
            FlowRow { s.accounts.forEach { a -> ChipSel(a.name, a.id == inc.accountId) { inc = inc.copy(accountId = a.id) } } }
            Muted(if (mode == 0) "Доход прибавится к деньгам на эту дату. Зарплату и премии вносить не нужно — они считаются сами."
                else "Регулярный доход (аренда, подработка, пенсия) учитывается каждый раз сам. Изменить — «Доходы → Другие доходы».", Modifier.padding(top = 6.dp))
        }
        PrimaryButton(if (isBonus) "Добавить премию" else if (mode == 1) "Добавить регулярный доход" else "Записать доход", C.live) {
            if (inc.amount <= 0 && !inc.floating) return@PrimaryButton
            if (isBonus) {
                val a = inc.amount
                val b = if (mode == 0) Bonus(newId(), "Премия", BonusPeriod.ONCE, amount = a, once = (parseMy(bonusMonthT) ?: YearMonth.from(r.today)).toString(), withAllowances = withAllow)
                    else Bonus(newId(), "Премия", listOf(BonusPeriod.MONTHLY, BonusPeriod.QUARTERLY, BonusPeriod.YEARLY)[w.freq], amount = a, month = r.today.monthValue, withAllowances = withAllow)
                vm.update { st -> st.copy(salaries = st.salaries.mapIndexed { i, p -> if (i == 0) p.copy(bonuses = p.bonuses + b) else p }) }
                vm.sheet.value = null
                return@PrimaryButton
            }
            val nm = inc.name.trim().ifEmpty { "Доход" }
            val x = if (mode == 0) inc.copy(id = newId(), name = nm, date = (w.date() ?: return@PrimaryButton).toString(), minAmount = null, maxAmount = null)
                else inc.copy(id = newId(), name = nm, day = w.day, from = w.from(), to = w.to(), months = w.months(r.today))
            vm.update { st -> st.copy(otherIncomes = st.otherIncomes + x) }
            if (mode == 0) vm.opsTick.intValue++
            vm.sheet.value = null
        }
    }
}

/* ---------------- перевод ---------------- */
@Composable
private fun TransferOpForm(vm: AppVM, s: AppState, r: Result, mode: Int, w: WhenState) {
    var amount by remember { mutableStateOf<Long?>(null) }
    var from by remember { mutableStateOf(s.accounts.firstOrNull { it.inBudget }?.id ?: s.accounts.firstOrNull()?.id ?: "") }
    var to by remember { mutableStateOf(s.accounts.getOrNull(1)?.id ?: "") }
    var full by remember { mutableStateOf(true) }
    val cards = s.loans.filter { it.kind == LoanKind.CARD }
    val card = cards.firstOrNull { it.id == to }
    val dt = w.date()
    val future = mode == 1 || (dt != null && dt.isAfter(r.today))
    val canFull = card != null && future
    Column {
        if (canFull) Segmented(listOf("Весь долг на дату", "Своя сумма"), if (full) 0 else 1) { full = it == 0 }
        if (!canFull || !full) AmountBlock("Сколько", amount) { amount = it }
        WhenBlock(mode, w, r.today)
        Muted("Откуда", Modifier.padding(top = 8.dp, bottom = 4.dp))
        FlowRow {
            if (future) ChipSel("Пока не знаю", from.isEmpty()) { from = "" }
            s.accounts.forEach { a -> ChipSel(a.name, a.id == from) { from = a.id } }
        }
        if (!future && from.isEmpty()) LaunchedEffect(Unit) { from = s.accounts.firstOrNull { it.inBudget }?.id ?: "" }
        Muted("Куда", Modifier.padding(top = 4.dp, bottom = 4.dp))
        FlowRow {
            s.accounts.filter { it.id != from }.forEach { a -> ChipSel(a.name, a.id == to) { to = a.id } }
            cards.forEach { c -> ChipSel("💳 ${c.name}", c.id == to) { to = c.id } }
        }
        val fb = s.acc(from)?.inBudget ?: true; val tb = s.acc(to)?.inBudget ?: true
        Muted(when {
            canFull && full -> "Сумма посчитается сама: долг по карте на дату плюс проценты, если льготный период к тому времени закончится. Сейчас долг ${money(r.cardNow[card!!.id] ?: 0)} ₽."
            card != null -> "Перевод на кредитку уменьшит долг и засчитается в обязательный платёж."
            fb && !tb -> "Перевод в накопления: деньги уйдут из бюджета, «на жизнь» станет меньше."
            !fb && tb -> "Из накоплений в бюджет: «на жизнь» станет больше."
            else -> "Между своими счетами: общая сумма не меняется, пересчитаются остатки карт."
        } + if (future && (card != null || (fb && !tb))) " Деньги на перевод заранее отложатся из «на жизнь»." else "", Modifier.padding(top = 6.dp))
        PrimaryButton(if (mode == 1) "Добавить регулярный перевод" else "Записать перевод") {
            if (from == to || to.isEmpty()) return@PrimaryButton
            val isFull = canFull && full
            val a = if (isFull) (r.cardNow[card!!.id] ?: card.balance) else (amount ?: return@PrimaryButton)
            if (!isFull && a <= 0) return@PrimaryButton
            val title = "Перевод на ${card?.name ?: s.acc(to)?.name ?: ""}"
            if (mode == 0) {
                val d0 = dt ?: return@PrimaryButton
                if (card != null) vm.update { st -> st.copy(plans = st.plans + PlannedItem(newId(), title, "🔁", a, d0.toString(), accountId = from, payoffLoanId = card.id, payoffFull = isFull)) }
                else vm.update { st -> st.copy(transfers = st.transfers + Transfer(newId(), d0.toString(), from, to, a)) }
                if (!d0.isAfter(r.today)) vm.opsTick.intValue++
            } else vm.update { st -> st.copy(bills = st.bills + Bill(newId(), title, "🔁", a, w.day, from, months = w.months(r.today), from = w.from(), to = w.to(), toId = to, full = isFull)) }
            vm.sheet.value = null
        }
    }
}

/** Перевод: правка и удаление — как у трат и доходов. */
@Composable
fun TransferEditScreen(vm: AppVM, s: AppState, id: String) {
    val orig = s.transfers.firstOrNull { it.id == id } ?: run { Muted("Перевод удалён", Modifier.padding(16.dp)); return }
    var t by remember { mutableStateOf(orig) }
    var dT by remember { mutableStateOf(fmtDmy(orig.date)) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
        Card {
            FieldRow("Сумма") { MoneyField(t.amount, { t = t.copy(amount = it ?: 0) }, width = 140.dp) }
            FieldRow("Дата (дд.мм.гггг)") { DateText(dT, { x -> dT = x; parseDmy(x)?.let { t = t.copy(date = it.toString()) } }, Modifier.width(144.dp), align = TextAlign.Center) }
            Muted("Откуда", Modifier.padding(top = 6.dp, bottom = 4.dp))
            FlowRow {
                if (t.from.isEmpty() || runCatching { LocalDate.parse(t.date).isAfter(Engine0.today(s)) }.getOrDefault(false)) ChipSel("Пока не знаю", t.from.isEmpty()) { t = t.copy(from = "") }
                s.accounts.forEach { a -> ChipSel(a.name, a.id == t.from) { t = t.copy(from = a.id) } }
            }
            Muted("Куда", Modifier.padding(top = 4.dp, bottom = 4.dp))
            FlowRow { s.accounts.filter { it.id != t.from }.forEach { a -> ChipSel(a.name, a.id == t.to) { t = t.copy(to = a.id) } } }
            FieldRow("Заметка") { TextFieldY(t.note, { t = t.copy(note = it) }, Modifier.width(200.dp)) }
        }
        PrimaryButton("Сохранить") { vm.update { st -> st.copy(transfers = st.transfers.map { if (it.id == t.id) t else it }) }; vm.back() }
        SecondaryButton("Удалить") { vm.remove("Перевод удалён") { st -> st.copy(transfers = st.transfers.filter { it.id != t.id }) }; vm.back() }
    }
}


/** Пять вкладок «+»: значок сверху, короткая подпись в одну строку. */
@Composable
private fun OpTabs(sel: Int, onSel: (Int) -> Unit) {
    val tabs = listOf("🛒" to "Трата", "💰" to "Доход", "🔁" to "Перевод", "⚡" to "Досрочно", "💳" to "На счетах")
    Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        tabs.forEachIndexed { i, (ic, t) ->
            val on = i == sel
            Column(Modifier.weight(1f).clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                .background(if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest)
                .clickable { onSel(i) }.padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(ic, fontSize = 16.sp)
                Text(t, fontSize = 11.sp, maxLines = 1, softWrap = false, color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}

/* ---------------- досрочное погашение ---------------- */
@Composable
private fun PrepayOpForm(vm: AppVM, s: AppState, r: Result, w: WhenState) {
    val credits = s.loans.filter { l -> l.kind != LoanKind.CARD && r.sim.tracks.firstOrNull { it.loan.id == l.id }?.closeMonth?.let { cm -> !r.start.plusMonths(cm.toLong()).isBefore(java.time.YearMonth.from(r.today)) } != false }
    val cards = s.loans.filter { it.kind == LoanKind.CARD }
    var loanId by remember { mutableStateOf(credits.firstOrNull()?.id ?: cards.firstOrNull()?.id ?: "") }
    val loan = s.loans.firstOrNull { it.id == loanId }
    val isCard = loan?.kind == LoanKind.CARD
    var amount by remember { mutableStateOf<Long?>(null) }
    var reduce by remember(loanId) { mutableStateOf(loan?.reduce ?: ReduceMode.PAYMENT) }
    var acc by remember(loanId) { mutableStateOf(loan?.accountId?.takeIf { it.isNotEmpty() } ?: s.accounts.firstOrNull { it.inBudget }?.id ?: "") }
    var full by remember { mutableStateOf(true) }
    Column {
        if (credits.isEmpty() && cards.isEmpty()) { Muted("Нет кредитов. Добавь их в «Долгах»."); return@Column }
        Muted("Какой кредит", Modifier.padding(bottom = 4.dp))
        FlowRow { (credits + cards).forEach { l -> ChipSel((if (l.kind == LoanKind.CARD) "💳 " else "") + l.title, l.id == loanId) { loanId = l.id } } }
        val dt = w.date()
        val future = dt != null && dt.isAfter(r.today)
        if (isCard && future) Segmented(listOf("Весь долг на дату", "Своя сумма"), if (full) 0 else 1) { full = it == 0 }
        if (!isCard || !future || !full) AmountBlock("Сколько", amount) { amount = it }
        WhenBlock(0, w, r.today)
        if (!isCard) {
            Muted("Досрочка уменьшает", Modifier.padding(top = 6.dp, bottom = 4.dp))
            Segmented(listOf("платёж", "срок"), reduce.ordinal) { reduce = ReduceMode.entries[it] }
            Muted(if (reduce == ReduceMode.PAYMENT) "Срок прежний, ежемесячный платёж станет меньше." else "Платёж прежний, кредит закроется раньше — переплата меньше.")
        }
        Muted("Со счёта", Modifier.padding(top = 6.dp, bottom = 4.dp))
        FlowRow { s.accounts.filter { it.inBudget }.forEach { a -> ChipSel(a.name, a.id == acc) { acc = a.id } } }
        Muted(if (isCard) "Сумма уменьшит долг по карте и засчитается в обязательный платёж." + if (future && full) " Сейчас долг ${money(r.cardNow[loanId] ?: 0)} ₽, к дате посчитается с процентами." else ""
            else "Разовая досрочка сверх стратегии. Проценты считаются с учётом её дня. Деньги на неё заранее отложатся из «на жизнь».", Modifier.padding(top = 6.dp))
        PrimaryButton("Записать досрочку") {
            val d0 = dt ?: return@PrimaryButton
            val l = loan ?: return@PrimaryButton
            if (isCard) {
                val isFull = future && full
                val a = if (isFull) (r.cardNow[l.id] ?: 0L) else (amount ?: return@PrimaryButton)
                vm.update { st -> st.copy(plans = st.plans + PlannedItem(newId(), "Погашение: ${l.name}", "💳", a, d0.toString(), accountId = acc, payoffLoanId = l.id, payoffFull = isFull)) }
            } else {
                val a = amount ?: return@PrimaryButton
                if (a <= 0) return@PrimaryButton
                vm.update { st -> st.copy(extraPrepays = st.extraPrepays + ExtraPrepay(newId(), l.id, d0.toString(), a, reduce, acc)) }
            }
            if (!d0.isAfter(r.today)) vm.opsTick.intValue++
            vm.sheet.value = null
        }
    }
}

/** Правка разовой досрочки: кредит, сумма, дата, что уменьшает, счёт, удалить. */
@Composable
fun ExtraPrepaySheet(vm: AppVM, e: ExtraPrepay) {
    val s = vm.state.value
    var x by remember { mutableStateOf(e) }
    var dT by remember { mutableStateOf(fmtDmy(e.date)) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
        Text("⚡ Досрочное погашение", fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, fontSize = 18.sp)
        Muted("Какой кредит", Modifier.padding(top = 8.dp, bottom = 4.dp))
        FlowRow { s.loans.filter { it.kind != LoanKind.CARD }.forEach { l -> ChipSel(l.title, l.id == x.loanId) { x = x.copy(loanId = l.id) } } }
        FieldRow("Сумма") { MoneyField(x.amount, { x = x.copy(amount = it ?: 0) }, width = 150.dp) }
        FieldRow("Дата") { DateText(dT, { dT = it }, Modifier.width(144.dp), align = TextAlign.Center) }
        Muted("Уменьшает", Modifier.padding(top = 4.dp, bottom = 4.dp))
        Segmented(listOf("платёж", "срок"), x.reduce.ordinal) { x = x.copy(reduce = ReduceMode.entries[it]) }
        Muted("Со счёта", Modifier.padding(top = 6.dp, bottom = 4.dp))
        FlowRow { s.accounts.filter { it.inBudget }.forEach { a -> ChipSel(a.name, a.id == x.accountId) { x = x.copy(accountId = a.id) } } }
        PrimaryButton("Сохранить") { val y = x.copy(date = parseDmy(dT)?.toString() ?: x.date); vm.update { st -> st.copy(extraPrepays = st.extraPrepays.map { if (it.id == e.id) y else it }) }; vm.confirm.value = null }
        SecondaryButton("Удалить") { vm.remove("Досрочка удалена") { st -> st.copy(extraPrepays = st.extraPrepays.filter { it.id != e.id }) }; vm.confirm.value = null }
    }
}
