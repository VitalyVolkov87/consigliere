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
import androidx.compose.material.icons.filled.Schedule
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
import java.time.LocalDate

@Composable
fun App(vm: AppVM) {
    val s by vm.state.collectAsStateWithLifecycle()
    val r by vm.result.collectAsStateWithLifecycle()
    val route = vm.stack.last()
    BackHandler(enabled = vm.stack.size > 1) { vm.back() }

    val title = when (route) {
        is Route.Tab -> listOf("Сейчас", "План", "Долги", "Ещё")[route.i]
        is Route.PeriodR -> r.periods.getOrNull(route.idx)?.let { "${d(it.start)} – ${d(it.end)}" } ?: "Период"
        is Route.PlanR -> if (route.id == null) "Новая покупка" else s.plans.firstOrNull { it.id == route.id }?.name ?: "Покупка"
        is Route.LoanR -> if (route.id == null) "Новый долг" else s.loans.firstOrNull { it.id == route.id }?.name ?: "Долг"
        is Route.PlannerR -> s.strategies.firstOrNull { it.id == route.strategyId }?.let { "${it.emoji} ${it.name}" } ?: "Планировщик"
        is Route.BillR -> if (route.id == null) "Новый расход" else "Обязательный расход"
        Route.IncomeReserve -> "Доходы и резерв"
        Route.Bills -> "Обязательные расходы"
        Route.Plans -> "Запланированные покупки"
        Route.Purchases -> "Покупки"
        Route.Accounts -> "Счета и остатки"
        Route.Settings -> "Настройки"
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title, fontWeight = FontWeight.Bold) },
                navigationIcon = { if (route !is Route.Tab) IconButton(onClick = { vm.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад") } },
                actions = { if (route is Route.Tab && route.i == 0) Text(dy(r.today), modifier = Modifier.padding(end = 16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        bottomBar = {
            if (route is Route.Tab) NavigationBar {
                val items = listOf(Icons.Filled.Schedule to "Сейчас", Icons.Filled.BarChart to "План", Icons.Filled.Home to "Долги", Icons.Filled.MoreHoriz to "Ещё")
                items.forEachIndexed { i, (ic, t) ->
                    NavigationBarItem(selected = route.i == i, onClick = { vm.tab(i) }, icon = { Icon(ic, t) }, label = { Text(t) })
                }
            }
        },
        floatingActionButton = {
            if (route is Route.Tab && route.i <= 1) FloatingActionButton(onClick = { vm.sheet.value = Sheet.PURCHASE }, shape = RoundedCornerShape(18.dp), containerColor = C.acc) {
                Icon(Icons.Filled.Add, "Добавить", tint = androidx.compose.ui.graphics.Color.White)
            }
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            when (route) {
                is Route.Tab -> when (route.i) {
                    0 -> NowScreen(vm, s, r)
                    1 -> PlanScreen(vm, s, r)
                    2 -> DebtsScreen(vm, s, r)
                    else -> MoreScreen(vm, s, r)
                }
                is Route.PeriodR -> PeriodScreen(vm, s, r, route.idx)
                is Route.PlanR -> key(route.id) { PlanEditScreen(vm, s, route.id) }
                is Route.LoanR -> key(route.id) { LoanEditScreen(vm, s, route.id) }
                is Route.PlannerR -> PlannerScreen(vm, s, r, route.strategyId)
                is Route.BillR -> key(route.id) { BillEditScreen(vm, s, route.id) }
                Route.IncomeReserve -> IncomeReserveScreen(vm, s, r)
                Route.Bills -> BillsScreen(vm, s, r)
                Route.Plans -> PlansScreen(vm, s)
                Route.Purchases -> PurchasesScreen(vm, s, r)
                Route.Accounts -> AccountsScreen(vm, s)
                Route.Settings -> SettingsScreen(vm, s)
            }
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
    var tab by remember { mutableIntStateOf(if (start == Sheet.BALANCES) 1 else 0) }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
        Segmented(listOf("🛒 Покупка", "💳 Остатки"), tab) { tab = it }
        if (tab == 0) PurchaseForm(vm, s, r) else BalancesForm(vm, s, r)
    }
}

@Composable
fun PurchaseForm(vm: AppVM, s: AppState, r: Result) {
    var amount by remember { mutableStateOf<Long?>(null) }
    var name by remember { mutableStateOf("") }
    var cat by remember { mutableStateOf("") }
    var acc by remember { mutableStateOf(s.purchases.lastOrNull()?.accountId ?: s.accounts.firstOrNull()?.id ?: "") }
    Column {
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
        AccountChips(s, acc) { acc = it }
        Muted("Без категории покупка просто уменьшает «на жизнь». Категории меняются в «Ещё → Покупки».")
        PrimaryButton("Записать") {
            val a = amount ?: return@PrimaryButton
            if (a <= 0) return@PrimaryButton
            vm.update { st -> st.copy(purchases = st.purchases + Purchase(newId(), r.today.toString(), name.trim(), cat, a, acc)) }
            vm.sheet.value = null
        }
    }
}

@Composable
fun BalancesForm(vm: AppVM, s: AppState, r: Result) {
    val last = s.snapshots.maxByOrNull { it.date }
    val vals = remember { mutableStateMapOf<String, Long?>().apply { s.accounts.forEach { put(it.id, last?.balances?.get(it.id)) } } }
    val cards = s.loans.filter { it.kind == LoanKind.CARD }
    val debts = remember { mutableStateMapOf<String, Long?>().apply { cards.forEach { put(it.id, last?.cardDebts?.get(it.id)) } } }
    Column {
        Muted("Остатки на ${dy(r.today)} (конец дня). Подставлены прошлые значения — перепиши на текущие.")
        Spacer(Modifier.height(6.dp))
        s.accounts.forEach { a -> FieldRow(a.name) { MoneyField(vals[a.id], { vals[a.id] = it }, width = 140.dp) } }
        cards.forEach { c -> FieldRow("${c.name} — долг") { MoneyField(debts[c.id], { debts[c.id] = it }, width = 140.dp) } }
        val total = vals.values.sumOf { it ?: 0 }
        KV("Всего на счетах", rub(total), bold = true)
        PrimaryButton("Сохранить") {
            val snap = Snapshot(r.today.toString(), vals.mapValues { it.value ?: 0L }, debts.mapValues { it.value ?: 0L })
            vm.update { st -> st.copy(snapshots = st.snapshots.filter { it.date != snap.date } + snap) }
            vm.sheet.value = null
        }
        val p = r.now.period
        Muted("После сохранения приложение сравнит остатки с планом периода ${d(p.start)}–${d(p.end)} и покажет, сколько потрачено.")
    }
}
