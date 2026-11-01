package ru.vitaly.budget.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.vitaly.budget.data.*
import ru.vitaly.budget.engine.Result
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private val dmyF = DateTimeFormatter.ofPattern("dd.MM.yyyy")
fun parseDmy(t: String): LocalDate? = runCatching { LocalDate.parse(t.trim(), dmyF) }.getOrNull()

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AccountChips(s: AppState, selected: String, onSelect: (String) -> Unit) {
    FlowRow { s.accounts.forEach { a -> ChipSel(a.name, a.id == selected) { onSelect(a.id) } } }
}

/* ---------------- карточка запланированной покупки ---------------- */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlanEditScreen(vm: AppVM, s: AppState, id: String?) {
    val orig = s.plans.firstOrNull { it.id == id }
    var name by remember { mutableStateOf(orig?.name ?: "") }
    var emoji by remember { mutableStateOf(orig?.emoji ?: "🛍") }
    var amount by remember { mutableStateOf(orig?.let { it.fact ?: it.amount }) }
    var date by remember { mutableStateOf(orig?.date?.let { LocalDate.parse(it).format(dmyF) } ?: Engine0.today(s).format(dmyF)) }
    var acc by remember { mutableStateOf(orig?.accountId ?: s.accounts.firstOrNull()?.id ?: "") }
    var cat by remember { mutableStateOf(orig?.category ?: "") }
    var note by remember { mutableStateOf(orig?.note ?: "") }
    fun build(status: PlanStatus? = null): PlannedItem? {
        val dt = parseDmy(date) ?: return null
        val a = amount ?: return null
        val base = orig ?: PlannedItem(newId(), name, emoji, a, dt.toString())
        return when (status ?: base.status) {
            PlanStatus.DONE -> base.copy(name = name, emoji = emoji, date = dt.toString(), status = PlanStatus.DONE, fact = a, accountId = acc, category = cat, note = note)
            else -> base.copy(name = name, emoji = emoji, amount = a, date = dt.toString(), status = status ?: base.status, fact = null, accountId = acc, category = cat, note = note)
        }
    }
    fun save(p: PlannedItem) = vm.update { st -> st.copy(plans = st.plans.filter { it.id != p.id } + p) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
        Card {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextFieldY(emoji, { emoji = it.take(2) }, Modifier.width(52.dp), align = TextAlign.Center)
                Spacer(Modifier.width(8.dp))
                TextFieldY(name, { name = it }, Modifier.weight(1f), placeholder = "Что купить")
            }
            if (orig != null) Muted(when (orig.status) { PlanStatus.DONE -> "✓ куплено"; PlanStatus.CANCELLED -> "отменено"; else -> "запланировано" }, Modifier.padding(top = 6.dp))
        }
        Card {
            FieldRow("Цена") { MoneyField(amount, { amount = it }, width = 140.dp) }
            if (orig != null && orig.status == PlanStatus.PLANNED && amount != null && amount != orig.amount)
                Muted("было в плане ${money(orig.amount)} · ${if (amount!! < orig.amount) "дешевле на ${money(orig.amount - amount!!)} — вернётся в «на жизнь»" else "дороже на ${money(amount!! - orig.amount)}"}")
            FieldRow("Дата (дд.мм.гггг)") { TextFieldY(date, { date = it }, Modifier.width(130.dp), align = TextAlign.End) }
            Muted("Со счёта", Modifier.padding(top = 6.dp, bottom = 4.dp)); AccountChips(s, acc) { acc = it }
            Muted("Категория", Modifier.padding(top = 6.dp, bottom = 4.dp))
            FlowRow { s.categories.forEach { c -> ChipSel(c, c == cat) { cat = if (cat == c) "" else c } } }
            FieldRow("Заметка") { TextFieldY(note, { note = it }, Modifier.width(200.dp)) }
        }
        if (orig == null) {
            PrimaryButton("Запланировать") { build(PlanStatus.PLANNED)?.let { save(it); vm.back() } }
        } else {
            if (orig.status != PlanStatus.DONE) PrimaryButton("✓ Куплено", C.live) { build(PlanStatus.DONE)?.let { save(it); vm.back() } }
            else PrimaryButton("Сохранить") { build()?.let { save(it); vm.back() } }
            if (orig.status == PlanStatus.PLANNED) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryButton("Сохранить план", Modifier.weight(1f)) { build()?.let { save(it); vm.back() } }
                SecondaryButton("Перенести +1 мес", Modifier.weight(1f)) {
                    parseDmy(date)?.plusMonths(1)?.let { nd -> date = nd.format(dmyF); build()?.let { save(it) } }
                }
            }
            if (orig.status == PlanStatus.DONE) SecondaryButton("Вернуть в план") { build(PlanStatus.PLANNED)?.let { save(it) } }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryButton(if (orig.status == PlanStatus.CANCELLED) "Восстановить" else "Отменить", Modifier.weight(1f)) {
                    build(if (orig.status == PlanStatus.CANCELLED) PlanStatus.PLANNED else PlanStatus.CANCELLED)?.let { save(it); vm.back() }
                }
                SecondaryButton("Удалить", Modifier.weight(1f)) { vm.update { st -> st.copy(plans = st.plans.filter { it.id != orig.id }) }; vm.back() }
            }
        }
    }
}

/** небольшой доступ к «сегодня» без Result */
object Engine0 { fun today(s: AppState): LocalDate = ru.vitaly.budget.engine.Engine.today(s) }

/* ---------------- редактирование долга ---------------- */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LoanEditScreen(vm: AppVM, s: AppState, id: String?) {
    val orig = s.loans.firstOrNull { it.id == id }
    var l by remember { mutableStateOf(orig ?: Loan(newId(), "", LoanKind.CREDIT, 0, 0.0, 0, 1, s.accounts.firstOrNull()?.id ?: "")) }
    var rateText by remember { mutableStateOf(if (l.ratePct == 0.0) "" else l.ratePct.toString().replace(".", ",")) }
    var dayText by remember { mutableStateOf(l.day.toString()) }
    var prioText by remember { mutableStateOf(if (l.priority > 0) l.priority.toString() else "") }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
        Segmented(listOf("🏦 Кредит", "🏠 Ипотека", "💳 Кредитка", "🤝 Другу"), l.kind.ordinal) { l = l.copy(kind = LoanKind.entries[it]) }
        Card {
            FieldRow(if (l.kind == LoanKind.FRIEND) "Кому" else "Название") { TextFieldY(l.name, { l = l.copy(name = it) }, Modifier.width(190.dp)) }
            FieldRow("Остаток долга") { MoneyField(l.balance, { l = l.copy(balance = it ?: 0) }, width = 140.dp) }
            if (l.kind != LoanKind.FRIEND) FieldRow("Ставка, % годовых") { TextFieldY(rateText, { rateText = it; it.replace(",", ".").toDoubleOrNull()?.let { r -> l = l.copy(ratePct = r) } }, Modifier.width(90.dp), align = TextAlign.End) }
            if (l.kind != LoanKind.CARD) {
                FieldRow(if (l.kind == LoanKind.FRIEND) "Отдаю в месяц" else "Платёж в месяц") { MoneyField(l.payment, { l = l.copy(payment = it ?: 0) }) }
                FieldRow("День платежа") { TextFieldY(dayText, { dayText = it; it.toIntOrNull()?.let { d -> l = l.copy(day = d.coerceIn(1, 31)) } }, Modifier.width(60.dp), align = TextAlign.End) }
            }
            Muted("Платится со счёта", Modifier.padding(top = 6.dp, bottom = 4.dp)); AccountChips(s, l.accountId) { l = l.copy(accountId = it) }
            FieldRow("Заметка") { TextFieldY(l.note, { l = l.copy(note = it) }, Modifier.width(190.dp)) }
        }
        if (l.kind != LoanKind.CARD) Card {
            Text("Досрочное погашение", fontWeight = FontWeight.Bold)
            Muted("Гашу досрочно в стратегии:", Modifier.padding(top = 6.dp, bottom = 4.dp))
            FlowRow {
                ChipSel("нет, только по графику", l.strategyId == null) { l = l.copy(strategyId = null) }
                s.strategies.forEach { st -> ChipSel("${st.emoji} ${st.name}", l.strategyId == st.id) { l = l.copy(strategyId = st.id, priority = if (l.priority > 0) l.priority else (s.loans.filter { it.strategyId == st.id }.maxOfOrNull { it.priority } ?: 0) + 1); prioText = l.priority.toString() } }
            }
            if (l.strategyId != null) {
                FieldRow("Очередь в стратегии (1 — первым)") { TextFieldY(prioText, { prioText = it; it.toIntOrNull()?.let { p -> l = l.copy(priority = p) } }, Modifier.width(60.dp), align = TextAlign.End) }
                Muted("При досрочке:", Modifier.padding(top = 6.dp, bottom = 4.dp))
                Segmented(listOf("уменьшать платёж", "уменьшать срок"), l.reduce.ordinal) { l = l.copy(reduce = ReduceMode.entries[it]) }
            }
        }
        PrimaryButton("Сохранить") { vm.update { st -> st.copy(loans = if (orig == null) st.loans + l else st.loans.map { if (it.id == l.id) l else it }) }; vm.back() }
        if (orig != null) SecondaryButton("Удалить долг") { vm.update { st -> st.copy(loans = st.loans.filter { it.id != orig.id }) }; vm.back() }
        Muted("Остаток — на начало плана (${s.startMonth}). Если изменилась ставка или платёж — поменяй здесь, план пересчитается.", Modifier.padding(top = 10.dp))
    }
}

/* ---------------- обязательный расход ---------------- */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BillEditScreen(vm: AppVM, s: AppState, id: String?) {
    val orig = s.bills.firstOrNull { it.id == id }
    var b by remember { mutableStateOf(orig ?: Bill(newId(), "", "🧾", 0, 1, s.accounts.firstOrNull()?.id ?: "")) }
    var dayText by remember { mutableStateOf(b.day.toString()) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
        Card {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextFieldY(b.emoji, { b = b.copy(emoji = it.take(2)) }, Modifier.width(52.dp), align = TextAlign.Center)
                Spacer(Modifier.width(8.dp))
                TextFieldY(b.name, { b = b.copy(name = it) }, Modifier.weight(1f), placeholder = "Квартплата, связь, садик…")
            }
            FieldRow("Сумма (примерно)") { MoneyField(b.amount, { b = b.copy(amount = it ?: 0) }) }
            FieldRow("День месяца") { TextFieldY(dayText, { dayText = it; it.toIntOrNull()?.let { d -> b = b.copy(day = d.coerceIn(1, 31)) } }, Modifier.width(60.dp), align = TextAlign.End) }
            Muted("Со счёта", Modifier.padding(top = 6.dp, bottom = 4.dp)); AccountChips(s, b.accountId) { b = b.copy(accountId = it) }
            Muted("Месяцы (пусто — каждый месяц)", Modifier.padding(top = 6.dp, bottom = 4.dp))
            FlowRow { (1..12).forEach { mo -> ChipSel(java.time.Month.of(mo).getDisplayName(java.time.format.TextStyle.SHORT_STANDALONE, java.util.Locale("ru")), mo in b.months) {
                b = b.copy(months = if (mo in b.months) b.months - mo else (b.months + mo).sorted()) } } }
        }
        PrimaryButton("Сохранить") { vm.update { st -> st.copy(bills = if (orig == null) st.bills + b else st.bills.map { if (it.id == b.id) b else it }) }; vm.back() }
        if (orig != null) SecondaryButton("Удалить") { vm.update { st -> st.copy(bills = st.bills.filter { it.id != orig.id }) }; vm.back() }
    }
}

/* ---------------- списки ---------------- */
@Composable
fun BillsScreen(vm: AppVM, s: AppState, r: Result) {
    val ym = r.months.getOrNull(r.now.period.m)?.ym
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp), contentPadding = PaddingValues(bottom = 40.dp)) {
        item {
            val monthly = s.bills.filter { it.months.isEmpty() }.sumOf { it.amount }
            val paid = s.bills.sumOf { b -> s.billPaid["${b.id}|$ym"] ?: 0 }
            Card {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Ring(listOf((if (monthly > 0) paid.toFloat() / monthly else 0f) to C.bill), size = 96.dp, stroke = 12.dp) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) { Muted("в месяц"); Text(money(monthly), fontWeight = FontWeight.Bold) }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column { Muted("Оплачено в этом месяце"); Text("${money(paid)} из ${money(monthly)}", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        Muted("Учитываются в плане раньше, чем «на жизнь»") }
                }
            }
        }
        item { Section("Регулярные расходы", "+ добавить", onRight = { vm.go(Route.BillR(null)) }) }
        item {
            Card {
                if (s.bills.isEmpty()) Muted("Пока пусто. Добавь квартплату, связь, садик, страховку…")
                s.bills.sortedBy { it.day }.forEach { b ->
                    val key = "${b.id}|$ym"; val paid = s.billPaid[key]
                    ActionRow(b.emoji, b.name, "${b.day}-го · ${money(b.amount)}" + (if (b.months.isNotEmpty()) " · мес: ${b.months.joinToString(",")}" else "") +
                        " · ${s.accounts.firstOrNull { it.id == b.accountId }?.name ?: ""}") {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (paid != null) Pill("✓ ${money(paid)}", C.live, filled = true) { vm.update { st -> st.copy(billPaid = st.billPaid - key) } }
                            else Pill("Оплачено?", C.acc) { vm.update { st -> st.copy(billPaid = st.billPaid + (key to b.amount)) } }
                            Spacer(Modifier.width(6.dp)); Pill("›", C.acc) { vm.go(Route.BillR(b.id)) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PlansScreen(vm: AppVM, s: AppState) {
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp), contentPadding = PaddingValues(bottom = 40.dp)) {
        item { PrimaryButton("+ Запланировать покупку") { vm.go(Route.PlanR(null)) } }
        listOf(PlanStatus.PLANNED to "Запланировано", PlanStatus.DONE to "Куплено", PlanStatus.CANCELLED to "Отменено").forEach { (st, title) ->
            val list = s.plans.filter { it.status == st }.sortedBy { it.date }
            if (list.isNotEmpty()) {
                item { Section(title, money(list.sumOf { it.fact ?: it.amount })) }
                item {
                    Card {
                        list.forEach { p ->
                            ActionRow(p.emoji, p.name, "${d(LocalDate.parse(p.date))} · ${money(p.fact ?: p.amount)}" + (if (p.fact != null && p.fact != p.amount) " (план ${money(p.amount)})" else "")) {
                                Pill("›", C.acc) { vm.go(Route.PlanR(p.id)) }
                            }
                        }
                    }
                }
            }
        }
    }
}
