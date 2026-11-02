@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package ru.vitaly.budget.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ru.vitaly.budget.data.*
import ru.vitaly.budget.engine.Result
import ru.vitaly.budget.engine.ItemKind as K
import java.time.LocalDate

@Composable
fun App(vm: AppVM) {
    val s by vm.state.collectAsStateWithLifecycle()
    val r by vm.result.collectAsStateWithLifecycle()
    val cap by vm.capital.collectAsStateWithLifecycle()
    val route = vm.stack.last()
    if (!s.onboarded) { Wizard(vm, s); return }
    BackHandler(enabled = vm.stack.size > 1) { vm.back() }

    val title = when (route) {
        is Route.Tab -> listOf("Сегодня", "Месяцы", "Расходы", "Капитал", "Долги")[route.i]
        is Route.PeriodR -> r.periods.getOrNull(route.idx)?.let { "${d(it.start)} – ${d(it.end)}" } ?: "Период"
        is Route.PlanR -> if (route.id == null) "Новая покупка" else s.plans.firstOrNull { it.id == route.id }?.name ?: "Покупка"
        is Route.LoanR -> if (route.id == null) "Новый долг" else s.loans.firstOrNull { it.id == route.id }?.title ?: "Долг"
        is Route.PlannerR -> s.strategies.firstOrNull { it.id == route.strategyId }?.let { "${it.emoji} ${it.name}" } ?: "Планировщик"
        is Route.BillR -> if (route.id == null) "Новый расход" else "Обязательный расход"
        Route.IncomeReserve -> "Доходы и резерв"
        Route.Bills -> "Обязательные расходы"
        Route.Plans -> "Запланированные покупки"
        Route.Purchases -> "Расходы"
        Route.Accounts -> "Счета и остатки"
        Route.Settings -> "Настройки"
        Route.More -> "Ещё"
        Route.Categories -> "Категории трат"
        Route.Income -> "Доходы"
        is Route.SalaryR -> if (route.id == null) "Новая работа" else "Зарплата"
        is Route.EventR -> if (route.id == null) "Отпуск / отгул" else "Отпуск / отгул"
        is Route.OtherIncomeR -> if (route.id == null) "Новый доход" else "Доход"
        Route.Taxes -> "Налог с зарплаты"
        Route.WorkCalendar -> "Рабочий календарь"
        Route.Currencies -> "Валюты и курсы"
        is Route.PurchaseR -> "Трата"
        is Route.LoanHistR -> s.loans.firstOrNull { it.id == route.id }?.let { "График: ${it.title}" } ?: "График"
        is Route.FundR -> if (route.id == null) "Отложить на цель" else s.funds.firstOrNull { it.id == route.id }?.let { "${it.emoji} ${it.name}" } ?: "Цель"
        is Route.AccountR -> if (route.id == null) "Новый счёт" else s.accounts.firstOrNull { it.id == route.id }?.name ?: "Счёт"
        is Route.CompareR -> "Сравнение профилей"
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title, fontWeight = FontWeight.Bold) },
                navigationIcon = { if (route !is Route.Tab) IconButton(onClick = { vm.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад") } },
                actions = {
                    if (route is Route.Tab && route.i == 0) Text(dy(r.today), modifier = Modifier.padding(end = 4.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                    if (route is Route.Tab) IconButton(onClick = { vm.go(Route.More) }) { Icon(Icons.Filled.Menu, "Ещё: доходы, счета, настройки") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        bottomBar = {
            if (route is Route.Tab) NavigationBar {
                val items = listOf(Icons.Filled.Schedule to "Сегодня", Icons.Filled.BarChart to "Месяцы", Icons.Filled.ShoppingCart to "Расходы", Icons.Filled.Savings to "Капитал", Icons.Filled.Home to "Долги")
                items.forEachIndexed { i, (ic, t) ->
                    NavigationBarItem(selected = route.i == i, onClick = { vm.tab(i) }, icon = { Icon(ic, t) }, label = { Text(t, fontSize = 11.sp, maxLines = 1) })
                }
            }
        },
        floatingActionButton = {
            if (route is Route.Tab && route.i <= 2) FloatingActionButton(onClick = { vm.sheet.value = Sheet.PURCHASE }, shape = RoundedCornerShape(18.dp), containerColor = C.acc) {
                Icon(Icons.Filled.Add, "Добавить", tint = androidx.compose.ui.graphics.Color.White)
            }
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            when (route) {
                is Route.Tab -> when (route.i) {
                    0 -> NowScreen(vm, s, r)
                    1 -> MonthsScreen(vm, s, r)
                    2 -> PurchasesScreen(vm, s, r)
                    3 -> CapitalScreen(vm, s, r, cap)
                    else -> DebtsScreen(vm, s, r)
                }
                is Route.PeriodR -> key(route.idx) { PeriodScreen(vm, s, r, route.idx) }
                is Route.PlanR -> key(route.id) { PlanEditScreen(vm, s, route.id) }
                is Route.LoanR -> key(route.id) { LoanEditScreen(vm, s, r, route.id) }
                is Route.PlannerR -> PlannerScreen(vm, s, r, route.strategyId)
                is Route.BillR -> key(route.id) { BillEditScreen(vm, s, route.id) }
                Route.IncomeReserve -> IncomeReserveScreen(vm, s, r)
                Route.Bills -> BillsScreen(vm, s, r)
                Route.Plans -> PlansScreen(vm, s)
                Route.Purchases -> PurchasesScreen(vm, s, r)
                Route.Accounts -> AccountsScreen(vm, s, r)
                Route.Settings -> SettingsScreen(vm, s)
                Route.More -> MoreScreen(vm, s, r)
                Route.Categories -> CategoriesScreen(vm, s)
                Route.Income -> IncomeScreen(vm, s, r)
                is Route.SalaryR -> key(route.id) { SalaryEditScreen(vm, s, r, route.id) }
                is Route.EventR -> key(route.id) { EventEditScreen(vm, s, r, route.id) }
                is Route.OtherIncomeR -> key(route.id) { OtherIncomeEditScreen(vm, s, r, route.id) }
                Route.Taxes -> TaxScreen(vm, s)
                Route.WorkCalendar -> WorkCalendarScreen(vm, s, r)
                Route.Currencies -> CurrencyScreen(vm, s)
                is Route.PurchaseR -> key(route.id) { PurchaseEditScreen(vm, s, route.id) }
                is Route.LoanHistR -> key(route.id) { LoanHistoryScreen(vm, s, r, route.id) }
                is Route.FundR -> key(route.id) { FundEditScreen(vm, s, r, route.id) }
                is Route.AccountR -> key(route.id) { AccountEditScreen(vm, s, r, route.id) }
                is Route.CompareR -> key(route.id) { CompareScreen(vm, s, r, route.id) }
            }
            val u = vm.undo.value
            if (u != null) {
                LaunchedEffect(u) { kotlinx.coroutines.delay(6000); if (vm.undo.value === u) vm.undo.value = null }
                Surface(Modifier.align(Alignment.BottomCenter).padding(12.dp).fillMaxWidth(), shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.inverseSurface, shadowElevation = 6.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 16.dp, end = 6.dp, top = 4.dp, bottom = 4.dp)) {
                        Text(u.first, Modifier.weight(1f), color = MaterialTheme.colorScheme.inverseOnSurface)
                        androidx.compose.material3.TextButton(onClick = { vm.undoNow() }) { Text("Вернуть", color = MaterialTheme.colorScheme.inversePrimary, fontWeight = FontWeight.Bold) }
                    }
                }
            }
        }
    }
    val ci = vm.confirm.value
    if (ci != null) {
        ModalBottomSheet(onDismissRequest = { vm.confirm.value = null }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            ConfirmSheet(vm, ci)
        }
    }
    val sheet = vm.sheet.value
    if (sheet != null) {
        ModalBottomSheet(onDismissRequest = { vm.sheet.value = null }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            QuickAdd(vm, s, r, sheet)
        }
    }
}

@Composable
fun QuickAdd(vm: AppVM, s: AppState, r: Result, start: Sheet) {
    var tab by remember { mutableIntStateOf(when (start) { Sheet.PURCHASE -> 0; Sheet.INCOME -> 1; Sheet.BALANCES -> 3 }) }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
        Segmented(listOf("🛒 Трата", "💰 Доход", "🔁 Перевод", "💳 Остатки"), tab) { tab = it }
        when (tab) { 0 -> PurchaseForm(vm, s, r); 1 -> IncomeForm(vm, s, r); 2 -> TransferForm(vm, s, r); else -> BalancesForm(vm, s, r) }
    }
}

@Composable
fun PurchaseForm(vm: AppVM, s: AppState, r: Result) {
    val bt = vm.bankTx.value
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var amount by remember { mutableStateOf<Long?>(bt?.amount) }
    var name by remember { mutableStateOf(bt?.merchant ?: "") }
    var cat by remember { mutableStateOf(bt?.let { b -> s.purchases.lastOrNull { it.name == b.merchant && b.merchant.isNotBlank() }?.category } ?: "") }
    var acc by remember { mutableStateOf(bt?.let { s.bankAccounts[it.pkg] } ?: s.purchases.lastOrNull()?.accountId ?: s.accounts.firstOrNull { it.inBudget }?.id ?: "") }
    var back by remember { mutableIntStateOf(bt?.let { runCatching { java.time.temporal.ChronoUnit.DAYS.between(LocalDate.parse(it.date), r.today).toInt().coerceIn(0, 60) }.getOrNull() } ?: 0) }
    DisposableEffect(Unit) { onDispose { vm.bankTx.value = null } }
    var deduct by remember { mutableStateOf<Boolean?>(null) }
    var plan by remember { mutableIntStateOf(0) }
    var billDay by remember { mutableIntStateOf(r.today.dayOfMonth) }
    var planDate by remember { mutableStateOf(fmtDmy(r.today.plusDays(7).toString())) }
    Column {
        Segmented(listOf("Потратил", "Планирую", "Каждый месяц"), plan) { plan = it }
        Muted("Сумма", Modifier.align(Alignment.CenterHorizontally))
        MoneyField(amount, { amount = it }, Modifier.align(Alignment.CenterHorizontally), width = 200.dp, placeholder = "0")
        Spacer(Modifier.height(10.dp))
        TextFieldY(name, { name = it }, Modifier.fillMaxWidth(), placeholder = "Что купил (не обязательно)")
        val sugg = s.purchases.map { it.name }.filter { it.isNotEmpty() && (name.isEmpty() || it.contains(name, true)) && it != name }
            .groupingBy { it }.eachCount().toList().sortedByDescending { it.second }.take(5).map { it.first }
        if (sugg.isNotEmpty()) FlowRow(Modifier.padding(top = 6.dp)) { sugg.forEach { n -> ChipSel(n, false) {
            name = n; s.purchases.lastOrNull { it.name == n }?.let { p -> cat = p.category; acc = p.accountId } } } }
        Muted("Категория (не обязательно)", Modifier.padding(top = 8.dp, bottom = 4.dp))
        FlowRow { s.categories.forEach { c -> ChipSel(c, c == cat) { cat = if (cat == c) "" else c } } }
        Muted("Со счёта", Modifier.padding(top = 4.dp, bottom = 4.dp))
        FlowRow {
            s.accounts.filter { it.inBudget }.forEach { a -> ChipSel(a.name, a.id == acc) { acc = a.id } }
            s.loans.filter { it.kind == LoanKind.CARD }.forEach { c -> ChipSel("💳 ${c.name}", c.id == acc) { acc = c.id } }
        }
        if (s.loans.any { it.id == acc && it.kind == LoanKind.CARD }) Muted("С кредитки: долг по карте вырастет, обязательный платёж пересчитается.")
        Muted("Когда", Modifier.padding(top = 4.dp, bottom = 4.dp))
        if (plan == 0) {
            DatePick(r.today, back) { back = it }
            val pDate = r.today.minusDays(back.toLong())
            val snapD = s.snapshots.mapNotNull { runCatching { LocalDate.parse(it.date) }.getOrNull() }.maxOrNull()
            val inSnap = snapD != null && !snapD.isBefore(pDate)
            if (inSnap) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) {
                    androidx.compose.material3.Checkbox(deduct ?: false, { deduct = it })
                    Column(Modifier.weight(1f)) {
                        Text("Уменьшить остаток на счёте")
                        Muted("Остатки введены ${d(snapD!!)}. Если трата уже видна в них — не ставь галочку, иначе сумма спишется дважды.")
                    }
                }
            }
            Muted("Без категории трата уменьшает «на жизнь» и попадает в «Другое».")
        } else if (plan == 2) {
            FieldRow("Число месяца") { IntField(billDay, { billDay = it.coerceIn(1, 31) }) }
            Muted("Постоянный платёж (квартплата, интернет, подписка) — будет заранее учитываться в каждом месяце. Изменить или удалить — «Расходы → Обязательные».")
        } else {
            FlowRow {
                listOf("через неделю" to 7L, "через месяц" to 30L).forEach { (t, dd) -> ChipSel(t, planDate == fmtDmy(r.today.plusDays(dd).toString())) { planDate = fmtDmy(r.today.plusDays(dd).toString()) } }
            }
            FieldRow("Дата (дд.мм.гггг)") { TextFieldY(planDate, { planDate = it }, Modifier.width(130.dp), align = androidx.compose.ui.text.style.TextAlign.Center) }
            Muted("Запланированная покупка заранее уменьшит «на жизнь» так, чтобы к дате на неё хватило денег.")
        }
        PrimaryButton(when (plan) { 0 -> "Записать трату"; 1 -> "Запланировать"; else -> "Добавить постоянный платёж" }) {
            val a = amount ?: return@PrimaryButton
            if (a <= 0) return@PrimaryButton
            if (plan == 0 && bt != null) {
                ru.vitaly.budget.data.BankQueue.remove(ctx, bt.id)
                vm.update { st -> st.copy(bankAccounts = st.bankAccounts + (bt.pkg to acc)) }
            }
            if (plan == 0) vm.update { st -> st.copy(purchases = st.purchases + Purchase(newId(), r.today.minusDays(back.toLong()).toString(), name.trim(), cat, a, acc,
                fromBalance = run {
                    val pd = r.today.minusDays(back.toLong())
                    val sd = st.snapshots.mapNotNull { runCatching { LocalDate.parse(it.date) }.getOrNull() }.maxOrNull()
                    if (sd != null && !sd.isBefore(pd)) (deduct ?: false) else null
                })) }
            else if (plan == 2) vm.update { st -> st.copy(bills = st.bills + Bill(newId(), name.trim().ifEmpty { cat.ifEmpty { "Платёж" } }, "🧾", a, billDay, acc)) }
            else {
                val dt = parseDmy(planDate) ?: return@PrimaryButton
                vm.update { st -> st.copy(plans = st.plans + PlannedItem(newId(), name.trim().ifEmpty { cat.ifEmpty { "Покупка" } }, "🛍", a, dt.toString(), accountId = acc, category = cat)) }
            }
            vm.sheet.value = null
        }
    }
}

@Composable
fun BalancesForm(vm: AppVM, s: AppState, r: Result) {
    val last = s.snapshots.maxByOrNull { it.date }
    val vals = remember { mutableStateMapOf<String, Long?>().apply { s.accounts.forEach { put(it.id, if (it.inBudget) r.accountNow[it.id] ?: last?.balances?.get(it.id) else last?.balances?.get(it.id)) } } }
    val cards = s.loans.filter { it.kind == LoanKind.CARD }
    val debts = remember { mutableStateMapOf<String, Long?>().apply { cards.forEach { put(it.id, r.cardNow[it.id] ?: last?.cardDebts?.get(it.id)) } } }
    Column {
        Muted("Остатки на ${dy(r.today)} (конец дня). Подставлено, сколько должно быть по расчёту — исправь на то, что видишь в банке.")
        Spacer(Modifier.height(6.dp))
        Text("В бюджете", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 4.dp))
        s.accounts.filter { it.inBudget }.forEach { a -> FieldRow(a.name + if (a.currency != "RUB") ", ${Rates.sign(a.currency)}" else "") { MoneyField(vals[a.id], { vals[a.id] = it }, width = 140.dp) } }
        cards.forEach { c ->
            if (c.limit > 0) FieldRow("${c.title} — доступно") { MoneyField(debts[c.id]?.let { (c.limit - it).coerceAtLeast(0) }, { v -> debts[c.id] = v?.let { (c.limit - it).coerceAtLeast(0) } }, width = 140.dp) }
            else FieldRow("${c.title} — долг") { MoneyField(debts[c.id], { debts[c.id] = it }, width = 140.dp) }
        }
        val sav = s.accounts.filter { !it.inBudget }
        if (sav.isNotEmpty()) {
            Text("Накопления", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
            sav.forEach { a -> FieldRow(a.name + if (a.currency != "RUB") ", ${Rates.sign(a.currency)}" else "") { MoneyField(vals[a.id], { vals[a.id] = it }, width = 140.dp) } }
        }
        val cur = vals.mapValues { it.value ?: 0L }
        KV("В бюджете всего", rub(s.rub(cur) { it.inBudget }), bold = true)
        if (sav.isNotEmpty()) KV("Накопления всего", rub(s.rub(cur) { !it.inBudget }))
        PrimaryButton("Сохранить") {
            val snap = Snapshot(r.today.toString(), vals.mapValues { it.value ?: 0L }, debts.mapValues { it.value ?: 0L })
            vm.update { st -> st.copy(snapshots = st.snapshots.filter { it.date != snap.date } + snap) }
            vm.sheet.value = null
        }
        val p = r.now.period
        Muted("После сохранения приложение сравнит остатки с планом периода ${d(p.start)}–${d(p.end)} и покажет, сколько потрачено.")
    }
}

@Composable
fun IncomeForm(vm: AppVM, s: AppState, r: Result) {
    var amount by remember { mutableStateOf<Long?>(null) }
    var name by remember { mutableStateOf("") }
    var acc by remember { mutableStateOf(s.salaries.firstOrNull()?.accountId?.takeIf { it.isNotEmpty() } ?: s.accounts.firstOrNull { it.inBudget }?.id ?: "") }
    var back by remember { mutableIntStateOf(0) }
    Column {
        Muted("Сколько пришло", Modifier.align(Alignment.CenterHorizontally))
        MoneyField(amount, { amount = it }, Modifier.align(Alignment.CenterHorizontally), width = 200.dp, placeholder = "0")
        Spacer(Modifier.height(10.dp))
        TextFieldY(name, { name = it }, Modifier.fillMaxWidth(), placeholder = "Откуда (премия, подработка, возврат…)")
        val sugg = (s.otherIncomes.filter { it.date != null }.map { it.name } + listOf("Премия", "Подработка", "Возврат долга", "Кешбэк", "Продажа", "Подарок"))
            .distinct().filter { it != name && (name.isEmpty() || it.contains(name, true)) }.take(6)
        FlowRow(Modifier.padding(top = 6.dp)) { sugg.forEach { n -> ChipSel(n, false) { name = n } } }
        Muted("На счёт", Modifier.padding(top = 4.dp, bottom = 4.dp))
        FlowRow { s.accounts.forEach { a -> ChipSel(a.name, a.id == acc) { acc = a.id } } }
        Muted("Когда", Modifier.padding(top = 4.dp, bottom = 4.dp))
        DatePick(r.today, back) { back = it }
        Muted("Разовый доход прибавится к деньгам периода и увеличит «на жизнь». Зарплата считается сама — её сюда вносить не нужно.")
        PrimaryButton("Записать доход", C.live) {
            val a = amount ?: return@PrimaryButton
            if (a <= 0) return@PrimaryButton
            val inc = OtherIncome(newId(), name.trim().ifEmpty { "Доход" }, "💵", a, date = r.today.minusDays(back.toLong()).toString(), accountId = acc)
            vm.update { st -> st.copy(otherIncomes = st.otherIncomes + inc) }
            vm.sheet.value = null
        }
    }
}

@Composable
fun ConfirmSheet(vm: AppVM, it: ru.vitaly.budget.engine.PeriodItem) {
    var v by remember { mutableStateOf<Long?>(it.amount) }
    val inc = it.kind == K.INCOME
    val st0 = vm.state.value
    val loan = if (it.kind == K.LOAN) st0.loans.firstOrNull { l -> l.id == it.refId && l.kind != LoanKind.CARD } else null
    val ym = java.time.YearMonth.from(it.date).toString()
    val skipped = loan != null && ym in loan.skips
    fun setAmount(a: Long?) = vm.update { st ->
        when (it.kind) {
            K.BILL -> if (a == null) st.copy(billPaid = st.billPaid - it.key) else st.copy(billPaid = st.billPaid + (it.key to a))
            K.PREPAY -> { val p = it.key.split("|"); val pk = "${p[1]}|${p[2]}|${p[3]}"
                if (a == null) st.copy(prepayOverride = st.prepayOverride - pk, confirmed = st.confirmed - it.key) else st.copy(prepayOverride = st.prepayOverride + (pk to a), confirmed = st.confirmed + (it.key to a)) }
            else -> if (a == null) st.copy(confirmed = st.confirmed - it.key) else st.copy(confirmed = st.confirmed + (it.key to a))
        }
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
        Text("${it.emoji} ${it.title}", fontWeight = FontWeight.Bold, fontSize = 18.sp)
        Muted("${dy(it.date)}${if (it.account.isNotEmpty()) " · ${it.account}" else ""}")
        Muted("Уже учтено в расчёте — менять нужно, только если что-то пошло не по плану.", Modifier.padding(top = 4.dp))
        Spacer(Modifier.height(10.dp))
        if (!skipped) {
            it.planned?.let { p -> KV("По расчёту", money(p)) }
            FieldRow(if (inc) "Пришло на самом деле" else "Заплачено на самом деле") { MoneyField(v, { x -> v = x }, width = 150.dp) }
            PrimaryButton("Сохранить сумму") { setAmount(v ?: it.amount); vm.confirm.value = null }
            if (it.done) SecondaryButton("Вернуть расчётную сумму") { setAmount(null); vm.confirm.value = null }
            when (it.kind) {
                K.INCOME -> SecondaryButton("Не пришло") { setAmount(0); vm.confirm.value = null }
                K.BILL -> SecondaryButton("В этом месяце не плачу") { setAmount(0); vm.confirm.value = null }
                K.PREPAY -> SecondaryButton("В этом периоде не вношу") { setAmount(0); vm.confirm.value = null }
                else -> {}
            }
        }
        if (loan != null) {
            Spacer(Modifier.height(10.dp))
            Text(if (skipped) "Платёж перенесён" else "Отсрочка платежа", fontWeight = FontWeight.Bold)
            Muted(if (skipped) "В этом месяце платежа нет: проценты за месяц добавлены к долгу, срок кредита увеличен на месяц."
                else "Кредитные каникулы или банк разрешил пропустить месяц: платежа не будет, проценты за месяц добавятся к долгу, срок увеличится на месяц. Кредит пересчитается.")
            if (skipped) PrimaryButton("Вернуть платёж") { vm.update { st -> st.copy(loans = st.loans.map { l -> if (l.id == loan.id) l.copy(skips = l.skips - ym) else l }) }; vm.confirm.value = null }
            else SecondaryButton("⏸ Перенести платёж на месяц") { vm.update { st -> st.copy(loans = st.loans.map { l -> if (l.id == loan.id) l.copy(skips = (l.skips + ym).distinct()) else l }) }; vm.confirm.value = null }
        }
    }
}

/** Выбор даты: сегодня / вчера / позавчера / другая (дд.мм.гггг). back — сколько дней назад. */
@Composable
fun DatePick(today: java.time.LocalDate, back: Int, onBack: (Int) -> Unit) {
    var other by remember { mutableStateOf(back > 2) }
    var t by remember { mutableStateOf(fmtDmy(today.minusDays(back.toLong()).toString())) }
    FlowRow {
        listOf("Сегодня", "Вчера", "Позавчера").forEachIndexed { i, x -> ChipSel(x, !other && back == i) { other = false; onBack(i) } }
        ChipSel("Другая дата", other) { other = true }
    }
    if (other) FieldRow("Дата (дд.мм.гггг)") {
        TextFieldY(t, { x -> t = x; parseDmy(x)?.let { d0 -> onBack(java.time.temporal.ChronoUnit.DAYS.between(d0, today).toInt()) } }, Modifier.width(130.dp), align = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

@Composable
fun TransferForm(vm: AppVM, s: AppState, r: Result) {
    var amount by remember { mutableStateOf<Long?>(null) }
    var from by remember { mutableStateOf(s.accounts.firstOrNull { it.inBudget }?.id ?: s.accounts.firstOrNull()?.id ?: "") }
    var to by remember { mutableStateOf(s.accounts.getOrNull(1)?.id ?: "") }
    var dateT by remember { mutableStateOf(fmtDmy(r.today.toString())) }
    var full by remember { mutableStateOf(true) }
    val cards = s.loans.filter { it.kind == LoanKind.CARD }
    val card = cards.firstOrNull { it.id == to }
    val date = parseDmy(dateT)
    val future = date != null && date.isAfter(r.today)
    Column {
        Muted("Откуда", Modifier.padding(top = 4.dp, bottom = 4.dp))
        FlowRow { s.accounts.forEach { a -> ChipSel(a.name, a.id == from) { from = a.id } } }
        Muted("Куда", Modifier.padding(top = 4.dp, bottom = 4.dp))
        FlowRow {
            s.accounts.filter { it.id != from }.forEach { a -> ChipSel(a.name, a.id == to) { to = a.id } }
            cards.forEach { c -> ChipSel("💳 ${c.name}", c.id == to) { to = c.id } }
        }
        Muted("Когда", Modifier.padding(top = 4.dp, bottom = 4.dp))
        FlowRow {
            listOf("сегодня" to 0L, "вчера" to -1L, "через неделю" to 7L, "через месяц" to 30L).forEach { (t, dd) ->
                val v = fmtDmy(r.today.plusDays(dd).toString()); ChipSel(t, dateT == v) { dateT = v }
            }
        }
        FieldRow("Дата (дд.мм.гггг)") { TextFieldY(dateT, { dateT = it }, Modifier.width(130.dp), align = androidx.compose.ui.text.style.TextAlign.Center) }
        if (card != null && future) {
            Segmented(listOf("Весь долг на дату", "Своя сумма"), if (full) 0 else 1) { full = it == 0 }
        }
        if (card == null || !future || !full) {
            Muted("Сколько", Modifier.align(Alignment.CenterHorizontally).padding(top = 6.dp))
            MoneyField(amount, { amount = it }, Modifier.align(Alignment.CenterHorizontally), width = 200.dp)
        }
        val fb = s.acc(from)?.inBudget ?: true; val tb = s.acc(to)?.inBudget ?: true
        Muted(when {
            card != null && future && full -> "Сумма посчитается сама: долг по карте на эту дату плюс проценты, если льготный период к тому времени закончится. Сейчас долг ${money(r.cardNow[card.id] ?: 0)} ₽. Перевод заранее уменьшит «на жизнь», чтобы к дате хватило денег."
            card != null && future -> "Плановый перевод на кредитку: уменьшит долг и засчитается в обязательный платёж. Если долг к дате меньше — переведётся только остаток."
            card != null -> "Перевод на кредитку: долг по карте уменьшится на эту сумму."
            future && fb && !tb -> "Плановый перевод в накопления: к этой дате «на жизнь» оставит на него деньги."
            fb && !tb -> "Перевод в накопления: деньги уйдут из бюджета, «на жизнь» станет меньше."
            !fb && tb -> "Из накоплений в бюджет: «на жизнь» станет больше."
            else -> "Перевод между своими счетами: общая сумма не меняется, пересчитаются остатки карт."
        })
        PrimaryButton(if (future) "Запланировать перевод" else "Перевести") {
            val d0 = date ?: return@PrimaryButton
            if (from == to || to.isEmpty()) return@PrimaryButton
            if (card != null) {
                val isFull = future && full
                val a = if (isFull) (r.cardNow[card.id] ?: card.balance) else (amount ?: return@PrimaryButton)
                if (a <= 0 && !isFull) return@PrimaryButton
                vm.update { st -> st.copy(plans = st.plans + PlannedItem(newId(), "Перевод на ${card.name}", "🔁", a, d0.toString(),
                    status = if (future) PlanStatus.PLANNED else PlanStatus.DONE, fact = if (future) null else a, accountId = from, payoffLoanId = card.id, payoffFull = isFull)) }
            } else {
                val a = amount ?: return@PrimaryButton
                if (a <= 0) return@PrimaryButton
                vm.update { st -> st.copy(transfers = st.transfers + Transfer(newId(), d0.toString(), from, to, a)) }
            }
            vm.sheet.value = null
        }
    }
}

@Composable
fun PurchaseEditScreen(vm: AppVM, s: AppState, id: String) {
    val orig = s.purchases.firstOrNull { it.id == id } ?: return
    var p by remember { mutableStateOf(orig) }
    var dT by remember { mutableStateOf(fmtDmy(orig.date)) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
        Card {
            FieldRow("Сумма") { MoneyField(p.amount, { p = p.copy(amount = it ?: 0) }, width = 140.dp) }
            FieldRow("Что") { TextFieldY(p.name, { p = p.copy(name = it) }, Modifier.width(200.dp)) }
            FieldRow("Дата (дд.мм.гггг)") { TextFieldY(dT, { t -> dT = t; parseDmy(t)?.let { p = p.copy(date = it.toString()) } }, Modifier.width(130.dp), align = androidx.compose.ui.text.style.TextAlign.Center) }
            Muted("Категория", Modifier.padding(top = 6.dp, bottom = 4.dp))
            FlowRow { s.categories.forEach { c -> ChipSel(c, c == p.category) { p = p.copy(category = if (p.category == c) "" else c) } } }
            Muted("Со счёта", Modifier.padding(top = 6.dp, bottom = 4.dp))
            FlowRow {
                s.accounts.forEach { a -> ChipSel(a.name, a.id == p.accountId) { p = p.copy(accountId = a.id) } }
                s.loans.filter { it.kind == LoanKind.CARD }.forEach { c -> ChipSel("💳 ${c.name}", c.id == p.accountId) { p = p.copy(accountId = c.id) } }
            }
            val pd = runCatching { LocalDate.parse(p.date) }.getOrNull()
            val sd = s.snapshots.mapNotNull { runCatching { LocalDate.parse(it.date) }.getOrNull() }.maxOrNull()
            if (pd != null && sd != null && !sd.isBefore(pd)) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) {
                androidx.compose.material3.Checkbox(p.fromBalance ?: false, { p = p.copy(fromBalance = it) })
                Column(Modifier.weight(1f)) { Text("Уменьшить остаток на счёте"); Muted("Остатки введены ${d(sd)} — если трата уже видна в них, галочка не нужна.") }
            }
        }
        PrimaryButton("Сохранить") { vm.update { st -> st.copy(purchases = st.purchases.map { if (it.id == p.id) p else it }) }; vm.back() }
        SecondaryButton("Удалить") { vm.remove("Трата удалена") { st -> st.copy(purchases = st.purchases.filter { it.id != p.id }) }; vm.back() }
    }
}
