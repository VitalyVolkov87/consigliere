@file:OptIn(ExperimentalLayoutApi::class)

package ru.vitaly.budget.ui

import androidx.compose.foundation.layout.*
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
 * У каждой три режима — «Было» (факт), «Планирую» (на дату в будущем), «Регулярно» (число месяца, как часто, с/по),
 * и одинаковые блоки: сумма → что → счёт → когда.
 */

private val modeNames = listOf("Было", "Планирую", "Регулярно")

/** Когда: общий для всех операций выбор даты по режиму. */
class WhenState(today: LocalDate) {
    var back by mutableIntStateOf(0)
    var planT by mutableStateOf(fmtDmy(today.plusDays(7).toString()))
    var day by mutableIntStateOf(today.dayOfMonth)
    /** 0 — каждый месяц, 1 — раз в квартал, 2 — раз в год */
    var freq by mutableIntStateOf(0)
    var fromT by mutableStateOf("")
    var toT by mutableStateOf("")

    fun factDate(today: LocalDate): LocalDate = today.minusDays(back.toLong())
    fun planDate(): LocalDate? = parseDmy(planT)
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
    when (mode) {
        0 -> DatePick(today, w.back) { w.back = it }
        1 -> {
            FlowRow {
                listOf("через неделю" to 7L, "через 2 недели" to 14L, "через месяц" to 30L).forEach { (t, dd) ->
                    val v = fmtDmy(today.plusDays(dd).toString()); ChipSel(t, w.planT == v) { w.planT = v }
                }
            }
            FieldRow("Дата (дд.мм.гггг)") { DateText(w.planT, { w.planT = it }, Modifier.width(144.dp), align = TextAlign.Center) }
        }
        else -> {
            FlowRow { listOf("каждый месяц", "раз в квартал", "раз в год").forEachIndexed { i, t -> ChipSel(t, w.freq == i) { w.freq = i } } }
            FieldRow("Число месяца") { IntField(w.day, { w.day = it.coerceIn(1, 31) }) }
            FieldRow("С месяца (мм.гггг)") { DateText(w.fromT, { w.fromT = it }, Modifier.width(118.dp), "сразу", TextAlign.Center, month = true) }
            FieldRow("По месяц") { TextFieldY(w.toT, { w.toT = it }, Modifier.width(118.dp), "без конца", TextAlign.Center) }
            if (w.freq > 0) Muted(if (w.freq == 1) "в ${w.months(today).joinToString { monthAbbr(YearMonth.of(2000, it)) }}" else "каждый ${java.time.Month.of(today.monthValue).getDisplayName(java.time.format.TextStyle.FULL_STANDALONE, java.util.Locale("ru"))}")
        }
    }
}

@Composable
private fun AmountBlock(label: String, amount: Long?, onChange: (Long?) -> Unit) {
    Muted(label, Modifier.fillMaxWidth().wrapContentWidth(Alignment.CenterHorizontally))
    MoneyField(amount, onChange, Modifier.fillMaxWidth().wrapContentWidth(Alignment.CenterHorizontally), width = 200.dp, placeholder = "0")
}

@Composable
fun QuickAdd(vm: AppVM, s: AppState, r: Result, start: Sheet) {
    var tab by remember { mutableIntStateOf(when (start) { Sheet.PURCHASE -> 0; Sheet.INCOME -> 1; Sheet.BALANCES -> 3 }) }
    var mode by remember { mutableIntStateOf(0) }
    val w = remember { WhenState(r.today) }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
        Segmented(listOf("🛒 Трата", "💰 Доход", "🔁 Перевод", "💳 Остатки"), tab) { tab = it }
        if (tab < 3) Segmented(modeNames, mode) { mode = it }
        when (tab) {
            0 -> SpendForm(vm, s, r, mode, w)
            1 -> IncomeOpForm(vm, s, r, mode, w)
            2 -> TransferOpForm(vm, s, r, mode, w)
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
    var deduct by remember { mutableStateOf<Boolean?>(null) }
    // запланировать можно, не решив, с какого счёта; для факта счёт нужен
    LaunchedEffect(mode) { if (mode == 1 && bt == null) acc = "" else if (mode == 0 && acc.isEmpty()) acc = s.purchases.lastOrNull()?.accountId ?: s.accounts.firstOrNull { it.inBudget }?.id ?: "" }
    LaunchedEffect(bt) { if (bt != null) w.back = runCatching { java.time.temporal.ChronoUnit.DAYS.between(LocalDate.parse(bt.date), r.today).toInt().coerceIn(0, 60) }.getOrDefault(0) }
    DisposableEffect(Unit) { onDispose { vm.bankTx.value = null } }
    Column {
        AmountBlock("Сумма", amount) { amount = it }
        Spacer(Modifier.height(10.dp))
        TextFieldY(name, { name = it }, Modifier.fillMaxWidth(), placeholder = if (mode == 2) "Что (квартплата, интернет, подписка…)" else "Что (не обязательно)")
        val sugg = (if (mode == 2) s.bills.map { it.name } else s.purchases.map { it.name } + s.plans.map { it.name })
            .filter { it.isNotEmpty() && (name.isEmpty() || it.contains(name, true)) && it != name }
            .groupingBy { it }.eachCount().toList().sortedByDescending { it.second }.take(5).map { it.first }
        if (sugg.isNotEmpty()) FlowRow(Modifier.padding(top = 6.dp)) { sugg.forEach { n -> ChipSel(n, false) {
            name = n; s.purchases.lastOrNull { it.name == n }?.let { p -> cat = p.category; acc = p.accountId } } } }
        Muted("Категория", Modifier.padding(top = 8.dp, bottom = 4.dp))
        FlowRow { s.categories.forEach { c -> ChipSel(c, c == cat) { cat = if (cat == c) "" else c } } }
        Muted("Со счёта", Modifier.padding(top = 4.dp, bottom = 4.dp))
        FlowRow {
            if (mode > 0) ChipSel("Пока не знаю", acc.isEmpty()) { acc = "" }
            s.accounts.filter { it.inBudget }.forEach { a -> ChipSel(a.name, a.id == acc) { acc = a.id } }
            if (mode == 0) s.loans.filter { it.kind == LoanKind.CARD }.forEach { c -> ChipSel("💳 ${c.name}", c.id == acc) { acc = c.id } }
        }
        if (mode == 0 && s.loans.any { it.id == acc && it.kind == LoanKind.CARD }) Muted("С кредитки: долг по карте вырастет, обязательный платёж пересчитается.")
        if (mode > 0 && acc.isEmpty()) Muted("Деньги отложатся из общего бюджета, счёт выберешь, когда отметишь оплату.")
        WhenBlock(mode, w, r.today)
        if (mode == 0) {
            val pDate = w.factDate(r.today)
            val snapD = s.snapshots.mapNotNull { runCatching { LocalDate.parse(it.date) }.getOrNull() }.maxOrNull()
            if (snapD != null && !snapD.isBefore(pDate)) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) {
                androidx.compose.material3.Checkbox(deduct ?: false, { deduct = it })
                Column(Modifier.weight(1f)) {
                    Text("Уменьшить остаток на счёте")
                    Muted("Остатки введены ${d(snapD)}. Если трата уже видна в них — не ставь галочку, иначе сумма спишется дважды.")
                }
            }
        }
        Muted(when (mode) {
            0 -> "Трата уменьшит «на жизнь» этого периода. Без категории попадёт в «Другое»."
            1 -> "Запланированная покупка заранее уменьшит «на жизнь», чтобы к дате на неё хватило денег."
            else -> "Регулярный платёж будет заранее учитываться в каждом месяце. Изменить или удалить — «Расходы → Обязательные»."
        }, Modifier.padding(top = 6.dp))
        PrimaryButton(listOf("Записать трату", "Запланировать", "Добавить регулярный платёж")[mode]) {
            val a = amount ?: return@PrimaryButton
            if (a <= 0) return@PrimaryButton
            val title = name.trim().ifEmpty { cat.ifEmpty { if (mode == 2) "Платёж" else "Покупка" } }
            when (mode) {
                0 -> {
                    val pd = w.factDate(r.today)
                    if (bt != null) { BankQueue.remove(ctx, bt.id); vm.update { st -> st.copy(bankAccounts = st.bankAccounts + (bt.pkg to acc)) } }
                    vm.update { st ->
                        val sd = st.snapshots.mapNotNull { runCatching { LocalDate.parse(it.date) }.getOrNull() }.maxOrNull()
                        st.copy(purchases = st.purchases + Purchase(newId(), pd.toString(), name.trim(), cat, a, acc,
                            fromBalance = if (sd != null && !sd.isBefore(pd)) (deduct ?: false) else null))
                    }
                }
                1 -> { val dt = w.planDate() ?: return@PrimaryButton
                    vm.update { st -> st.copy(plans = st.plans + PlannedItem(newId(), title, "🛍", a, dt.toString(), accountId = acc, category = cat)) } }
                else -> vm.update { st -> st.copy(bills = st.bills + Bill(newId(), title, "🧾", a, w.day, acc, months = w.months(r.today), from = w.from(), to = w.to())) }
            }
            if (mode == 0) vm.opsTick.intValue++
            vm.sheet.value = null
        }
    }
}

/* ---------------- доход ---------------- */
@Composable
private fun IncomeOpForm(vm: AppVM, s: AppState, r: Result, mode: Int, w: WhenState) {
    var amount by remember { mutableStateOf<Long?>(null) }
    var name by remember { mutableStateOf("") }
    var acc by remember { mutableStateOf(s.salaries.firstOrNull()?.accountId?.takeIf { it.isNotEmpty() } ?: s.accounts.firstOrNull { it.inBudget }?.id ?: "") }
    var floats by remember { mutableStateOf(false) }
    var minA by remember { mutableStateOf<Long?>(null) }
    // премия по работе хранится в настройках зарплаты (одно место), а добавить её можно и отсюда
    val prof = s.salaries.firstOrNull()
    var bonus by remember { mutableStateOf(false) }
    var withAllow by remember { mutableStateOf(true) }
    var bonusMonthT by remember { mutableStateOf(fmtMy(YearMonth.from(r.today).toString())) }
    val isBonus = bonus && prof != null && mode > 0
    Column {
        if (prof != null && mode > 0) Segmented(listOf("Доход", "Премия на работе"), if (bonus) 1 else 0) { bonus = it == 1 }
        AmountBlock(if (isBonus) "Премия до налога" else if (mode == 0) "Сколько пришло" else "Сколько придёт", amount) { amount = it }
        Spacer(Modifier.height(10.dp))
        if (isBonus) {
            val k = (prof!!.rkPct + prof.snPct) / 100
            if (k > 0) Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text("Начислять районный и северные") }
                androidx.compose.material3.Switch(withAllow, { withAllow = it })
            }
            if (mode == 1) FieldRow("За какой месяц") { DateText(bonusMonthT, { bonusMonthT = it }, Modifier.width(144.dp), month = true) }
            else FlowRow { listOf("каждый месяц", "раз в квартал", "раз в год").forEachIndexed { i, t -> ChipSel(t, w.freq == i) { w.freq = i } } }
            amount?.let { a -> val gross = a * (1 + if (withAllow) k else 0.0); Muted("на руки ≈ ${money(Math.round(gross * 0.87))} ₽ — придёт вместе с зарплатой за этот месяц, налог посчитается по шкале", color = C.live) }
            Muted("Премия сохранится в настройках зарплаты («Доходы → зарплата → Премии») — там её можно изменить или удалить.", Modifier.padding(top = 6.dp))
        } else {
            TextFieldY(name, { name = it }, Modifier.fillMaxWidth(), placeholder = "Откуда (подработка, аренда, возврат долга…)")
            val sugg = (s.otherIncomes.map { it.name } + listOf("Подработка", "Аренда", "Возврат долга", "Кешбэк", "Продажа", "Подарок"))
                .distinct().filter { it != name && (name.isEmpty() || it.contains(name, true)) }.take(6)
            FlowRow(Modifier.padding(top = 6.dp)) { sugg.forEach { n -> ChipSel(n, false) { name = n } } }
            Muted("На счёт", Modifier.padding(top = 4.dp, bottom = 4.dp))
            FlowRow { s.accounts.forEach { a -> ChipSel(a.name, a.id == acc) { acc = a.id } } }
            WhenBlock(mode, w, r.today)
            if (mode == 2) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                    Column(Modifier.weight(1f)) { Text("Сумма плавает"); Muted("в план — осторожная сумма, факт подтвердишь") }
                    androidx.compose.material3.Switch(floats, { floats = it; if (it && minA == null) minA = amount?.div(2) })
                }
                if (floats) FieldRow("Закладывать в план") { MoneyField(minA, { minA = it }, width = 130.dp) }
            }
            Muted(when (mode) {
                0 -> "Доход прибавится к деньгам периода и увеличит «на жизнь». Зарплату и премии вносить не нужно — они считаются сами; пришло другое — подтверди сумму в операциях."
                1 -> "Ожидаемый доход: учтётся в плане на эту дату. Когда придёт — подтверди сумму."
                else -> "Регулярный доход (аренда, подработка, пенсия): будет в плане каждый раз. Изменить — «Доходы → Другие доходы»."
            }, Modifier.padding(top = 6.dp))
        }
        PrimaryButton(if (isBonus) "Добавить премию" else listOf("Записать доход", "Запланировать доход", "Добавить регулярный доход")[mode], C.live) {
            val a = amount ?: return@PrimaryButton
            if (a <= 0) return@PrimaryButton
            if (isBonus) {
                val b = if (mode == 1) Bonus(newId(), "Премия", BonusPeriod.ONCE, amount = a, once = (parseMy(bonusMonthT) ?: YearMonth.from(r.today)).toString(), withAllowances = withAllow)
                    else Bonus(newId(), "Премия", listOf(BonusPeriod.MONTHLY, BonusPeriod.QUARTERLY, BonusPeriod.YEARLY)[w.freq], amount = a, month = r.today.monthValue, withAllowances = withAllow)
                vm.update { st -> st.copy(salaries = st.salaries.mapIndexed { i, p -> if (i == 0) p.copy(bonuses = p.bonuses + b) else p }) }
                vm.sheet.value = null
                return@PrimaryButton
            }
            val nm = name.trim().ifEmpty { "Доход" }
            val inc = when (mode) {
                0 -> OtherIncome(newId(), nm, "💵", a, date = w.factDate(r.today).toString(), accountId = acc)
                1 -> OtherIncome(newId(), nm, "💵", a, date = (w.planDate() ?: return@PrimaryButton).toString(), accountId = acc)
                else -> OtherIncome(newId(), nm, "💵", a, day = w.day, from = w.from(), to = w.to(), accountId = acc, months = w.months(r.today), minAmount = if (floats) minA else null)
            }
            vm.update { st -> st.copy(otherIncomes = st.otherIncomes + inc) }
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
    val canFull = card != null && mode > 0
    Column {
        if (canFull) Segmented(listOf("Весь долг на дату", "Своя сумма"), if (full) 0 else 1) { full = it == 0 }
        if (!canFull || !full) AmountBlock("Сколько", amount) { amount = it }
        Muted("Откуда", Modifier.padding(top = 8.dp, bottom = 4.dp))
        FlowRow {
            if (mode > 0) ChipSel("Пока не знаю", from.isEmpty()) { from = "" }
            s.accounts.forEach { a -> ChipSel(a.name, a.id == from) { from = a.id } }
        }
        LaunchedEffect(mode) { if (mode == 0 && from.isEmpty()) from = s.accounts.firstOrNull { it.inBudget }?.id ?: "" }
        if (mode > 0 && from.isEmpty()) Muted("Откуда — решишь потом: деньги отложатся из общего бюджета.")
        Muted("Куда", Modifier.padding(top = 4.dp, bottom = 4.dp))
        FlowRow {
            s.accounts.filter { it.id != from }.forEach { a -> ChipSel(a.name, a.id == to) { to = a.id } }
            cards.forEach { c -> ChipSel("💳 ${c.name}", c.id == to) { to = c.id } }
        }
        WhenBlock(mode, w, r.today)
        val fb = s.acc(from)?.inBudget ?: true; val tb = s.acc(to)?.inBudget ?: true
        Muted(when {
            canFull && full -> "Сумма посчитается сама: долг по карте на дату плюс проценты, если льготный период к тому времени закончится. Сейчас долг ${money(r.cardNow[card!!.id] ?: 0)} ₽."
            card != null -> "Перевод на кредитку уменьшит долг и засчитается в обязательный платёж. Если долг меньше — переведётся только остаток."
            fb && !tb -> "Перевод в накопления: деньги уйдут из бюджета, «на жизнь» станет меньше."
            !fb && tb -> "Из накоплений в бюджет: «на жизнь» станет больше."
            else -> "Между своими счетами: общая сумма не меняется, пересчитаются остатки карт."
        } + if (mode > 0 && (card != null || (fb && !tb))) " Деньги на перевод заранее отложатся из «на жизнь»." else "", Modifier.padding(top = 6.dp))
        PrimaryButton(listOf("Перевести", "Запланировать перевод", "Добавить регулярный перевод")[mode]) {
            if (from == to || to.isEmpty()) return@PrimaryButton
            val isFull = canFull && full
            val a = if (isFull) (r.cardNow[card!!.id] ?: card.balance) else (amount ?: return@PrimaryButton)
            if (!isFull && a <= 0) return@PrimaryButton
            val title = "Перевод на ${card?.name ?: s.acc(to)?.name ?: ""}"
            when (mode) {
                0, 1 -> {
                    val d0 = if (mode == 0) w.factDate(r.today) else (w.planDate() ?: return@PrimaryButton)
                    if (card != null) vm.update { st -> st.copy(plans = st.plans + PlannedItem(newId(), title, "🔁", a, d0.toString(),
                        status = if (mode == 0) PlanStatus.DONE else PlanStatus.PLANNED, fact = if (mode == 0) a else null, accountId = from, payoffLoanId = card.id, payoffFull = isFull)) }
                    else vm.update { st -> st.copy(transfers = st.transfers + Transfer(newId(), d0.toString(), from, to, a)) }
                }
                else -> vm.update { st -> st.copy(bills = st.bills + Bill(newId(), title, "🔁", a, w.day, from, months = w.months(r.today), from = w.from(), to = w.to(), toId = to, full = isFull)) }
            }
            if (mode == 0) vm.opsTick.intValue++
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
