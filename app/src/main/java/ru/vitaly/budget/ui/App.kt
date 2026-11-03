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
        Route.Plans -> "Траты на дату"
        Route.BackupText -> "Текстовая версия копии"
        Route.PrepaySetup -> "Досрочка"
        is Route.SnapshotR -> "Ввод остатков"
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
        is Route.TransferR -> "Перевод"
        is Route.GoalR -> s.funds.firstOrNull { it.id == route.id }?.let { "${it.emoji} ${it.name}" } ?: "Цель"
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
            if (route is Route.Tab && route.i <= 2) {
                // на «Сегодня» кнопка стоит над закреплённым блоком счетов — поднимаем на его высоту
                val lift = if (route.i == 0) (vm.pinnedHeight.value - 8.dp).coerceAtLeast(0.dp) else 0.dp
                SmallFloatingActionButton(onClick = { vm.sheet.value = Sheet.PURCHASE }, shape = RoundedCornerShape(14.dp), containerColor = C.acc,
                    modifier = Modifier.padding(bottom = lift).size(48.dp)) {
                    Icon(Icons.Filled.Add, "Добавить", tint = androidx.compose.ui.graphics.Color.White)
                }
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
                Route.BackupText -> BackupTextScreen(vm)
                is Route.SnapshotR -> key(route.id) { SnapshotEditScreen(vm, s, route.id) }
                Route.PrepaySetup -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
                    WPrepay(s) { x -> vm.update { x } }
                    if (s.strategies.isNotEmpty()) WLive(s) { x -> vm.update { x } }
                    Spacer(Modifier.height(24.dp))
                }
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
                is Route.TransferR -> key(route.id) { TransferEditScreen(vm, s, route.id) }
                is Route.GoalR -> key(route.id) { GoalScreen(vm, s, r, route.id) }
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
fun BalancesForm(vm: AppVM, s: AppState, r: Result) {
    val last = s.snapshots.maxByOrNull { it.date }
    val vals = remember { mutableStateMapOf<String, Long?>().apply { s.accounts.forEach { put(it.id, if (it.inBudget) r.accountNow[it.id] ?: last?.balances?.get(it.id) else last?.balances?.get(it.id)) } } }
    val cards = s.loans.filter { it.kind == LoanKind.CARD }
    val debts = remember { mutableStateMapOf<String, Long?>().apply { cards.forEach { put(it.id, r.cardNow[it.id] ?: last?.cardDebts?.get(it.id)) } } }
    var dT by remember { mutableStateOf(fmtDmy(r.today.toString())) }
    val date = parseDmy(dT)?.takeIf { !it.isAfter(r.today) }
    Column {
        FieldRow("Остатки на дату") { DateText(dT, { dT = it }, Modifier.width(144.dp), align = androidx.compose.ui.text.style.TextAlign.Center) }
        if (date == null) Muted("Дата не может быть позже сегодняшней.", color = C.pay)
        Muted("Конец выбранного дня. Подставлено, сколько должно быть по расчёту на сегодня, — исправь на то, что видишь в банке (в выписке на эту дату).")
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
            val dd = date ?: return@PrimaryButton
            // каждый ввод сохраняется отдельно; за один день действует последний
            val snap = Snapshot(dd.toString(), vals.mapValues { it.value ?: 0L }, debts.mapValues { it.value ?: 0L }, System.currentTimeMillis(), newId())
            vm.update { st -> st.copy(snapshots = st.snapshots + snap) }
            vm.sheet.value = null
        }
        val p = r.now.period
        Muted("После сохранения в операциях периода ${d(p.start)}–${d(p.end)} появится сверка: сколько было бы по расчёту и сколько введено. Разница — незаписанные траты.")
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
            K.BILL, K.SAVE, K.PLAN -> if (a == null) st.copy(billPaid = st.billPaid - it.key) else st.copy(billPaid = st.billPaid + (it.key to a))
            K.PREPAY -> { val p = it.key.split("|"); val pk = "${p[1]}|${p[2]}|${p[3]}"
                if (a == null) st.copy(prepayOverride = st.prepayOverride - pk, confirmed = st.confirmed - it.key) else st.copy(prepayOverride = st.prepayOverride + (pk to a), confirmed = st.confirmed + (it.key to a)) }
            else -> if (a == null) st.copy(confirmed = st.confirmed - it.key) else st.copy(confirmed = st.confirmed + (it.key to a))
        }
    }
    if (it.key.startsWith("xpre|")) { st0.extraPrepays.firstOrNull { e -> e.id == it.key.removePrefix("xpre|") }?.let { e -> ExtraPrepaySheet(vm, e) }; return }
    val plan = if (it.kind == K.PLAN) st0.plans.firstOrNull { p -> p.id == it.refId } else null
    if (plan != null) { PlanQuick(vm, plan); return }
    val regular = it.planned != null
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
        Text("${it.emoji} ${it.title}", fontWeight = FontWeight.Bold, fontSize = 18.sp)
        Muted("${dy(it.date)}${if (it.account.isNotEmpty()) " · ${it.account}" else ""}")
        Spacer(Modifier.height(10.dp))
        if (!skipped) {
            if (regular && it.done) KV("По расчёту", money(it.planned!!))
            FieldRow(if (regular) "Сумма в этот раз" else "Сумма") { MoneyField(v, { x -> v = x }, width = 150.dp) }
            if (it.kind == K.PREPAY) {
                // на какой кредит в этом месяце
                val pp = it.key.split("|"); val sid = pp.getOrNull(1) ?: ""; val m = pp.getOrNull(2)?.toIntOrNull() ?: 0
                val rr = vm.result.value
                val open = rr.sim.tracks.filter { t -> t.loan.strategyId == sid && t.loan.priority > 0 && (t.months.getOrNull(m)?.b1 ?: 0.0) > 0.5 }.sortedBy { t -> t.loan.priority }
                val cur = st0.prepayTarget["$sid|$m"] ?: open.firstOrNull()?.loan?.id
                Muted("На какой кредит", Modifier.padding(top = 4.dp, bottom = 4.dp))
                FlowRow { open.forEach { t -> ChipSel(t.loan.title, t.loan.id == cur) {
                    vm.update { st -> st.copy(prepayTarget = if (t.loan.id == open.first().loan.id) st.prepayTarget - "$sid|$m" else st.prepayTarget + ("$sid|$m" to t.loan.id)) }
                } } }
                Muted("По умолчанию — по очереди стратегии. Если сумма больше долга, остаток уйдёт на следующий по очереди.")
                val mode = st0.prepayMode["$sid|$m"] ?: st0.loans.firstOrNull { l -> l.id == cur }?.reduce ?: ReduceMode.PAYMENT
                Muted("Досрочка уменьшает", Modifier.padding(top = 6.dp, bottom = 4.dp))
                Segmented(listOf("платёж", "срок"), mode.ordinal) { i -> vm.update { st -> st.copy(prepayMode = st.prepayMode + ("$sid|$m" to ReduceMode.entries[i])) } }
            }
            PrimaryButton("Сохранить") { setAmount(v ?: it.amount); vm.confirm.value = null }
            if (it.done) SecondaryButton("Как по расчёту (${money(it.planned ?: it.amount)})") { setAmount(null); vm.confirm.value = null }
            when (it.kind) {
                K.INCOME -> SecondaryButton("В этот раз не будет") { setAmount(0); vm.confirm.value = null }
                K.BILL, K.SAVE, K.PLAN -> SecondaryButton("В этом месяце не плачу") { setAmount(0); vm.confirm.value = null }
                K.PREPAY -> SecondaryButton("В этом периоде не вношу") { setAmount(0); vm.confirm.value = null }
                else -> {}
            }
            Muted("Остальные месяцы не меняются. Изменить сумму насовсем — в настройке этого платежа или дохода.", Modifier.padding(top = 6.dp))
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

@Composable
fun PurchaseEditScreen(vm: AppVM, s: AppState, id: String) {
    val orig = s.purchases.firstOrNull { it.id == id } ?: return
    var p by remember { mutableStateOf(orig) }
    var dT by remember { mutableStateOf(fmtDmy(orig.date)) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
        Card {
            FieldRow("Сумма") { MoneyField(p.amount, { p = p.copy(amount = it ?: 0) }, width = 140.dp) }
            FieldRow("Что") { TextFieldY(p.name, { p = p.copy(name = it) }, Modifier.width(200.dp)) }
            FieldRow("Дата (дд.мм.гггг)") { DateText(dT, { t -> dT = t; parseDmy(t)?.let { p = p.copy(date = it.toString()) } }, Modifier.width(144.dp), align = androidx.compose.ui.text.style.TextAlign.Center) }
            Muted("Категория", Modifier.padding(top = 6.dp, bottom = 4.dp))
            FlowRow { s.categories.forEach { c -> ChipSel(c, c == p.category) { p = p.copy(category = if (p.category == c) "" else c) } } }
            Muted("Со счёта", Modifier.padding(top = 6.dp, bottom = 4.dp))
            FlowRow {
                s.accounts.forEach { a -> ChipSel(a.name, a.id == p.accountId) { p = p.copy(accountId = a.id) } }
                s.loans.filter { it.kind == LoanKind.CARD }.forEach { c -> ChipSel("💳 ${c.name}", c.id == p.accountId) { p = p.copy(accountId = c.id) } }
            }
        }
        PrimaryButton("Сохранить") { vm.update { st -> st.copy(purchases = st.purchases.map { if (it.id == p.id) p else it }) }; vm.back() }
        SecondaryButton("Удалить") { vm.remove("Трата удалена") { st -> st.copy(purchases = st.purchases.filter { it.id != p.id }) }; vm.back() }
    }
}


/** Разовая трата или перевод на дату: сумма, дата, удалить. */
@Composable
private fun PlanQuick(vm: AppVM, p: PlannedItem) {
    val r = vm.result.value
    var v by remember { mutableStateOf<Long?>(r.planAmount[p.id] ?: p.amount) }
    var dT by remember { mutableStateOf(fmtDmy(p.date)) }
    var full by remember { mutableStateOf(p.payoffFull) }
    fun upd(f: (PlannedItem) -> PlannedItem) { vm.update { st -> st.copy(plans = st.plans.map { x -> if (x.id == p.id) f(x) else x }) }; vm.confirm.value = null }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
        Text("${p.emoji} ${p.name}", fontWeight = FontWeight.Bold, fontSize = 18.sp)
        Spacer(Modifier.height(10.dp))
        if (p.payoffLoanId != null) Segmented(listOf("Весь долг на дату", "Своя сумма"), if (full) 0 else 1) { full = it == 0 }
        if (full) {
            KV("Весь долг на эту дату", money(r.planAmount[p.id] ?: p.amount))
            payoffBreakdown(vm.state.value, r, p)?.let { Muted(it, Modifier.padding(bottom = 4.dp)) }
        } else FieldRow("Сумма") { MoneyField(v, { x -> v = x }, width = 150.dp) }
        FieldRow("Дата") { DateText(dT, { dT = it }, Modifier.width(144.dp), align = androidx.compose.ui.text.style.TextAlign.Center) }
        PrimaryButton("Сохранить") { upd { x -> x.copy(amount = if (full) x.amount else (v ?: x.amount), payoffFull = full, date = parseDmy(dT)?.toString() ?: x.date) } }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SecondaryButton("Удалить", Modifier.weight(1f)) { vm.remove("Удалено") { st -> st.copy(plans = st.plans.filter { x -> x.id != p.id }) }; vm.confirm.value = null }
            SecondaryButton("Подробнее ›", Modifier.weight(1f)) { vm.confirm.value = null; vm.go(Route.PlanR(p.id)) }
        }
    }
}
