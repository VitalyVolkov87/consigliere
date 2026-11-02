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
fun AccountChips(s: AppState, selected: String, unknown: Boolean = false, onSelect: (String) -> Unit) {
    FlowRow {
        if (unknown) ChipSel("Пока не знаю", selected.isEmpty()) { onSelect("") }
        s.accounts.forEach { a -> ChipSel(a.name, a.id == selected) { onSelect(a.id) } }
    }
    if (unknown && selected.isEmpty()) Muted("Деньги учтутся из общего бюджета, счёт можно выбрать потом — например, когда отметишь оплату.")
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
    var acc by remember { mutableStateOf(orig?.accountId ?: "") }
    var cat by remember { mutableStateOf(orig?.category ?: "") }
    var note by remember { mutableStateOf(orig?.note ?: "") }
    val payoff = orig?.payoffLoanId
    var full by remember { mutableStateOf(orig?.payoffFull ?: false) }
    fun build(status: PlanStatus? = null): PlannedItem? {
        val dt = parseDmy(date) ?: return null
        val a = amount ?: return null
        val base = orig ?: PlannedItem(newId(), name, emoji, a, dt.toString())
        return when (status ?: base.status) {
            PlanStatus.DONE -> base.copy(name = name, emoji = emoji, date = dt.toString(), status = PlanStatus.DONE, fact = a, accountId = acc, category = cat, note = note, payoffLoanId = payoff, payoffFull = false)
            else -> base.copy(name = name, emoji = emoji, amount = a, date = dt.toString(), status = status ?: base.status, fact = null, accountId = acc, category = cat, note = note, payoffLoanId = payoff, payoffFull = payoff != null && full)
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
            if (orig != null) Muted(when (orig.status) { PlanStatus.DONE -> if (payoff != null) "✓ переведено" else "✓ куплено"; PlanStatus.CANCELLED -> "отменено"; else -> "запланировано" }, Modifier.padding(top = 6.dp))
        }
        Card {
            if (payoff == null || !full || orig?.status == PlanStatus.DONE) FieldRow(if (payoff != null) "Сумма" else "Цена") { MoneyField(amount, { amount = it }, width = 140.dp) }
            else orig?.let { o -> vm.result.value.planAmount[o.id] }?.let { a -> KV("Весь долг на эту дату", money(a)); Muted(payoffBreakdown(s, vm.result.value, orig!!) ?: "по расчёту: долг после обязательных платежей плюс проценты к этой дате") }
            if (orig != null && orig.status == PlanStatus.PLANNED && amount != null && amount != orig.amount)
                Muted("было в плане ${money(orig.amount)} · ${if (amount!! < orig.amount) "дешевле на ${money(orig.amount - amount!!)} — вернётся в «на жизнь»" else "дороже на ${money(amount!! - orig.amount)}"}")
            FieldRow("Дата (дд.мм.гггг)") { DateText(date, { date = it }, Modifier.width(144.dp), align = TextAlign.End) }
            Muted("Со счёта", Modifier.padding(top = 6.dp, bottom = 4.dp)); AccountChips(s, acc, unknown = true) { acc = it }
            if (payoff == null) {
                Muted("Категория", Modifier.padding(top = 6.dp, bottom = 4.dp))
                FlowRow { s.categories.forEach { c -> ChipSel(c, c == cat) { cat = if (cat == c) "" else c } } }
            }
            FieldRow("Заметка") { TextFieldY(note, { note = it }, Modifier.width(200.dp)) }
            s.loans.firstOrNull { it.id == payoff }?.let { c ->
                Muted("Перевод на кредитку «${c.name}»: уменьшит долг по карте и засчитается в обязательный платёж.", Modifier.padding(top = 6.dp))
                if (orig?.status != PlanStatus.DONE) Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Text("Весь долг на дату"); Muted("сумма посчитается сама, с процентами") }
                    androidx.compose.material3.Switch(full, { full = it })
                }
            }
        }
        if (orig == null) {
            PrimaryButton("Запланировать") { build(PlanStatus.PLANNED)?.let { save(it); vm.back() } }
        } else {
            val today = Engine0.today(s)
            val early = parseDmy(date)?.isAfter(today) == true
            // отметить можно и заранее — тогда дата операции становится сегодняшней (деньги ушли сегодня)
            if (orig.status != PlanStatus.DONE) PrimaryButton((if (payoff != null) "✓ Переведено" else "✓ Куплено") + if (early) " сегодня" else "", C.live) {
                if (early) date = today.format(dmyF)
                build(PlanStatus.DONE)?.let { save(it); vm.back() }
            }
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
                SecondaryButton("Удалить", Modifier.weight(1f)) { vm.remove("Удалено") { st -> st.copy(plans = st.plans.filter { it.id != orig.id }) }; vm.back() }
            }
        }
    }
}

/** небольшой доступ к «сегодня» без Result */
object Engine0 { fun today(s: AppState): LocalDate = ru.vitaly.budget.engine.Engine.today(s) }

/* ---------------- редактирование долга ---------------- */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LoanEditScreen(vm: AppVM, s: AppState, r: Result, id: String?) {
    val orig = s.loans.firstOrNull { it.id == id }
    var l by remember { mutableStateOf(orig ?: Loan(newId(), "", LoanKind.CREDIT, 0, 0.0, 0, 1, s.accounts.firstOrNull()?.id ?: "")) }
    var rateText by remember { mutableStateOf(if (l.ratePct == 0.0) "" else l.ratePct.toString().replace(".", ",")) }
    var dayText by remember { mutableStateOf(l.day.toString()) }
    var prioText by remember { mutableStateOf(if (l.priority > 0) l.priority.toString() else "") }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
        Segmented(listOf("🏦 Кредит", "🏠 Ипотека", "💳 Кредитка", "🤝 Другу"), l.kind.ordinal) { l = l.copy(kind = LoanKind.entries[it]) }
        Card {
            FieldRow(if (l.kind == LoanKind.FRIEND) "Кому" else "Название (без %)") { TextFieldY(l.name, { l = l.copy(name = it) }, Modifier.width(190.dp)) }
            if (l.kind == LoanKind.CREDIT || l.kind == LoanKind.MORTGAGE) {
                Segmented(listOf("Уже есть", "Возьму в будущем"), if (l.isFuture) 1 else 0) { i ->
                    l = if (i == 1) l.copy(startDate = l.startDate ?: Engine0.today(s).plusMonths(1).toString()) else l.copy(startDate = null)
                }
                if (l.isFuture) {
                    var sdT by remember { mutableStateOf(fmtDmy(l.startDate)) }
                    FieldRow("Дата получения (дд.мм.гггг)") { DateText(sdT, { t -> sdT = t; parseDmy(t)?.let { l = l.copy(startDate = it.toString()) } }, Modifier.width(144.dp), align = TextAlign.Center) }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) { Text("Деньги поступят на счёт"); Muted("тогда сумма кредита придёт доходом в этот день") }
                        androidx.compose.material3.Switch(l.receiveToAccount, { l = l.copy(receiveToAccount = it) })
                    }
                }
            }
            FieldRow(if (l.kind == LoanKind.CARD) "Долг по карте" else if (l.isFuture) "Сумма кредита" else "Остаток долга") { MoneyField(l.balance, { l = l.copy(balance = it ?: 0) }, width = 140.dp) }
            if (l.kind != LoanKind.CARD && !l.isFuture) {
                FieldRow("Остаток на дату") { DateText(l.balanceDate ?: "${s.startMonth}-01", { l = l.copy(balanceDate = it.ifBlank { null }) }, Modifier.width(140.dp)) }
                if (l.balanceDate != null) l.balanceAt(java.time.YearMonth.parse(s.startMonth)).let { b0 -> if (b0 != l.balance) Muted("на начало учёта (${monthName(java.time.YearMonth.parse(s.startMonth)).lowercase()}, до платежа) ≈ ${money(b0)} ₽") }
            }
            if (l.kind != LoanKind.FRIEND) FieldRow("Ставка, % годовых") { TextFieldY(rateText, { rateText = it; it.replace(",", ".").toDoubleOrNull()?.let { r -> l = l.copy(ratePct = r) } }, Modifier.width(90.dp), align = TextAlign.End) }
            if (l.kind == LoanKind.CARD) FieldRow("Обязательный платёж списывается, число") { TextFieldY(dayText, { dayText = it; it.toIntOrNull()?.let { d -> l = l.copy(day = d.coerceIn(1, 31)) } }, Modifier.width(60.dp), align = TextAlign.End) }
            if (l.kind != LoanKind.CARD) {
                val dif = l.payType == PayType.DIFF
                if (l.kind != LoanKind.FRIEND) Segmented(listOf("Аннуитет (платёж равный)", "Дифференцированный"), l.payType.ordinal) { l = l.copy(payType = PayType.entries[it]) }
                FieldRow(if (l.kind == LoanKind.FRIEND) "Отдаю в месяц" else if (dif) "Основной долг в месяц" else "Платёж в месяц") { MoneyField(l.payment, { l = l.copy(payment = it ?: 0) }) }
                if (dif && l.payment > 0) Muted("Первый платёж ≈ ${money(l.payment + Math.round(l.balance * l.ratePct / 1200))} ₽ (основной долг + проценты на остаток), дальше уменьшается.")
                FieldRow("День платежа") { TextFieldY(dayText, { dayText = it; it.toIntOrNull()?.let { d -> l = l.copy(day = d.coerceIn(1, 31)) } }, Modifier.width(60.dp), align = TextAlign.End) }
                val st0 = if (l.isFuture) java.time.YearMonth.from(LocalDate.parse(l.startDate)).plusMonths(1) else java.time.YearMonth.parse(s.startMonth)
                fun nOf(x: Loan) = if (x.payType == PayType.DIFF) ru.vitaly.budget.engine.Engine.nperDiff(x.balance.toDouble(), x.payment.toDouble()) else ru.vitaly.budget.engine.Engine.nper(x.balance.toDouble(), x.ratePct, x.payment.toDouble())
                fun payFor(k: Int) = if (l.payType == PayType.DIFF) kotlin.math.ceil(l.balance.toDouble() / k).toLong() else kotlin.math.ceil(ru.vitaly.budget.engine.Engine.annuity(l.balance.toDouble(), l.ratePct, k)).toLong()
                val n = nOf(l)
                var endT by remember { mutableStateOf(if (n in 1..599) fmtMy(st0.plusMonths(n - 1L).toString()) else "") }
                FieldRow("Последний платёж (мм.гггг)") {
                    DateText(endT, { t -> endT = t
                        parseMy(t)?.let { ym ->
                            val k = (ym.year - st0.year) * 12 + ym.monthValue - st0.monthValue + 1
                            if (k > 0 && l.balance > 0) l = l.copy(payment = payFor(k))
                        } }, Modifier.width(118.dp), "мм.гггг", TextAlign.Center, month = true)
                }
                FieldRow("или срок, месяцев") {
                    IntField(if (n in 1..599) n else 0, { k -> if (k > 0 && l.balance > 0) l = l.copy(payment = payFor(k)) })
                }
                Muted(when {
                    l.balance <= 0 || l.payment <= 0 -> "Укажи платёж, дату последнего платежа или срок — остальное посчитается само."
                    n >= 600 -> "Платёж меньше начисляемых процентов (≈ ${money(Math.round(l.balance * l.ratePct / 1200))} ₽ в месяц) — долг не уменьшается. Минимум для срока 30 лет — ${money(payFor(360))} ₽."
                    dif -> "По графику: $n мес., последний платёж ${monthName(st0.plusMonths(n - 1L)).lowercase()}, переплата ≈ ${money(Math.round(l.balance * l.ratePct / 1200 * (n + 1) / 2))} ₽. " +
                        "Платёж и дата связаны: меняешь одно — пересчитывается другое."
                    else -> "По графику: $n мес., последний платёж ${monthName(st0.plusMonths(n - 1L)).lowercase()}, переплата ≈ ${money((n * l.payment - l.balance).coerceAtLeast(0))} ₽. " +
                        "Платёж и дата связаны: меняешь одно — пересчитывается другое."
                }, color = if (n >= 600 && l.payment > 0) C.pay else null)
                LaunchedEffect(l.payment, l.balance, l.ratePct, l.payType) {
                    val nn = nOf(l)
                    val cur = parseMy(endT)?.let { (it.year - st0.year) * 12 + it.monthValue - st0.monthValue + 1 }
                    if (nn in 1..599 && cur != nn) endT = fmtMy(st0.plusMonths(nn - 1L).toString())
                }
            }
            if (l.kind == LoanKind.CREDIT || l.kind == LoanKind.MORTGAGE) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                Column(Modifier.weight(1f)) { Text("Проценты по дням"); Muted("как в графике банка: остаток × ставка × дней между платежами / 365. Выключи, если банк считает ставка/12.") }
                androidx.compose.material3.Switch(l.dailyInterest, { l = l.copy(dailyInterest = it) })
            }
            Muted("Платится со счёта", Modifier.padding(top = 6.dp, bottom = 4.dp)); AccountChips(s, l.accountId) { l = l.copy(accountId = it) }
            FieldRow("Заметка") { TextFieldY(l.note, { l = l.copy(note = it) }, Modifier.width(190.dp)) }
        }
        if (l.kind == LoanKind.CREDIT || l.kind == LoanKind.MORTGAGE) Card {
            Text("Изменения ставки и платежа", fontWeight = FontWeight.Bold)
            Muted("Банк поднял или снизил ставку, рефинансирование, сняли страховку — укажи, с какого месяца. Платёж можно не вписывать: он пересчитается на оставшийся срок.")
            l.changes.forEachIndexed { i, c ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 3.dp)) {
                    var fT by remember(i, l.changes.size) { mutableStateOf(fmtMy(c.from)) }
                    DateText(fT, { t -> fT = t; parseMy(t)?.let { ym -> l = l.copy(changes = l.changes.mapIndexed { j, x -> if (j == i) x.copy(from = ym.toString()) else x }) } }, Modifier.width(118.dp), "мм.гггг", TextAlign.Center, month = true)
                    Spacer(Modifier.width(6.dp))
                    key(i, l.changes.size) { NumField(c.ratePct, { v -> l = l.copy(changes = l.changes.mapIndexed { j, x -> if (j == i) x.copy(ratePct = v) else x }) }, 64.dp) }
                    Text(" %", fontSize = 13.sp)
                    Spacer(Modifier.width(6.dp))
                    key(i, l.changes.size) { MoneyField(c.payment.takeIf { it > 0 }, { v -> l = l.copy(changes = l.changes.mapIndexed { j, x -> if (j == i) x.copy(payment = v ?: 0) else x }) }, Modifier.weight(1f), width = 100.dp, placeholder = "платёж") }
                    Spacer(Modifier.width(6.dp))
                    Pill("✕", C.res) { l = l.copy(changes = l.changes.filterIndexed { j, _ -> j != i }) }
                }
            }
            Pill("+ изменение", C.acc) { l = l.copy(changes = l.changes + RateChange(Engine0.today(s).withDayOfMonth(1).plusMonths(1).let { java.time.YearMonth.from(it).toString() }, l.ratePct)) }
            Muted("Ставка и платёж в полях выше — начальные (на начало учёта или на дату получения).")
        }
        if (l.kind == LoanKind.CARD) Card {
            FieldRow("Кредитный лимит") { MoneyField(l.limit, { l = l.copy(limit = it ?: 0) }, width = 130.dp) }
            if (l.limit > 0) Muted("доступно сейчас ≈ ${money((l.limit - (r.cardNow[l.id] ?: l.balance)).coerceAtLeast(0))} ₽")
            Text("Льготный период", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
            var gsT by remember { mutableStateOf(fmtDmy(l.graceStart)) }
            FieldRow("Начало (дд.мм.гггг)") { DateText(gsT, { t -> gsT = t; l = l.copy(graceStart = parseDmy(t)?.toString()) }, Modifier.width(144.dp), align = TextAlign.Center) }
            FieldRow("Продолжительность, дней (0 — нет)") { IntField(l.graceDays, { l = l.copy(graceDays = it.coerceIn(0, 400)) }) }
            graceEnd(l)?.let { Muted("без процентов до ${dy(it)} включительно", color = C.live) }
            FieldRow("Обязательный платёж, % от долга") { NumField(l.minPct, { l = l.copy(minPct = it) }, 70.dp) }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                Column(Modifier.weight(1f)) {
                    Text("Не успел погасить — проценты за весь льготный срок")
                    Muted("так считает большинство банков (Сбер, ВТБ, Альфа): с даты покупки")
                }
                androidx.compose.material3.Switch(l.retroInterest, { l = l.copy(retroInterest = it) })
            }
            Muted("Обязательный платёж = ${pct(l.minPct)}% долга + начисленные проценты. Погасить кредитку — «+ → Перевод», в «Куда» выбрать карту (можно на будущую дату, «весь долг на дату»): " +
                "оно засчитывается в обязательный платёж. Если долг останется после льготного срока, начнут идти проценты по ставке.", Modifier.padding(top = 6.dp))
            if (orig != null) {
                SecondaryButton("Запланировать перевод всего долга") {
                    val id = newId()
                    val dt = (graceEnd(orig)?.takeIf { it.isAfter(r.today) } ?: r.today.plusDays(7))
                    vm.update { st -> st.copy(plans = st.plans + PlannedItem(id, "Перевод на ${orig.name}", "🔁", r.cardNow[orig.id] ?: orig.balance, dt.toString(),
                        accountId = st.accounts.firstOrNull { it.inBudget }?.id ?: "", payoffLoanId = orig.id, payoffFull = true)) }
                    vm.go(Route.PlanR(id))
                }
                Muted("Перевод всего долга с процентами ${graceEnd(orig)?.takeIf { it.isAfter(r.today) }?.let { "в последний день льготного периода" } ?: "через неделю"}; дату можно поменять. Частичные переводы — «+ → Перевод» с картой в «Куда».")
                val pays = r.cardPays.filter { it.third == orig.id && !it.first.isBefore(r.today) }.take(6)
                Text("Платежи по плану", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
                if (pays.isEmpty()) Muted("обязательных платежей нет — долг закрывается погашениями")
                pays.forEach { (d0, a, _) -> KV(dy(d0), money(a)) }
                KV("Проценты за весь план", money(r.cardInterest[orig.id] ?: 0), bold = true, vColor = if ((r.cardInterest[orig.id] ?: 0) > 0) C.pay else C.live)
                Muted("Расчёт — по сохранённым данным; после изменения нажми «Сохранить».")
            }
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
                FieldRow("Минимальная досрочка у банка") { MoneyField(l.minPrepay.takeIf { it > 0 }, { l = l.copy(minPrepay = it ?: 0) }, width = 120.dp, placeholder = "нет") }
                if (l.minPrepay > 0) Muted("Меньшие суммы будут копиться и вноситься, когда наберётся ${money(l.minPrepay)} ₽ (или хватит на полное закрытие).")
            }
        }
        val underpay = (l.kind == LoanKind.CREDIT || l.kind == LoanKind.MORTGAGE) && l.payType == PayType.ANNUITY && l.balance > 0 && l.ratePct > 0 &&
            ru.vitaly.budget.engine.Engine.nper(l.balance.toDouble(), l.ratePct, l.payment.toDouble()) >= 600
        if (underpay) Muted("Нельзя сохранить: платёж не гасит долг. Укажи платёж, срок или дату последнего платежа.", color = C.pay)
        PrimaryButton("Сохранить") { if (underpay) return@PrimaryButton; vm.update { st -> st.copy(loans = if (orig == null) st.loans + l else st.loans.map { if (it.id == l.id) l else it }) }; vm.back() }
        if (orig != null) SecondaryButton("График и история платежей ›") { vm.go(Route.LoanHistR(orig.id)) }
        if (orig != null) SecondaryButton("Удалить долг") { vm.remove("Удалено") { st -> st.copy(loans = st.loans.filter { it.id != orig.id }) }; vm.back() }
        Muted(if (l.isFuture) "Будущий кредит: до даты получения его нет в долгах, первый платёж — через месяц после получения." else "Остаток — на выбранную дату (конец дня), например из приложения банка. Если изменилась ставка или платёж — поменяй здесь, план пересчитается.", Modifier.padding(top = 10.dp))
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
            Muted("Со счёта", Modifier.padding(top = 6.dp, bottom = 4.dp)); AccountChips(s, b.accountId, unknown = true) { b = b.copy(accountId = it) }
            Muted("Как часто", Modifier.padding(top = 6.dp, bottom = 4.dp))
            FlowRow {
                val cm = Engine0.today(s).monthValue
                ChipSel("каждый месяц", b.months.isEmpty()) { b = b.copy(months = emptyList()) }
                ChipSel("раз в квартал", b.months.size == 4) { b = b.copy(months = (0..3).map { ((cm - 1 + it * 3) % 12) + 1 }.sorted()) }
                ChipSel("раз в год", b.months.size == 1) { b = b.copy(months = listOf(cm)) }
            }
            Muted("Месяцы платежа (для годовых: страховка, налог на имущество, ОСАГО)", Modifier.padding(top = 6.dp, bottom = 4.dp))
            FlowRow { (1..12).forEach { mo -> ChipSel(java.time.Month.of(mo).getDisplayName(java.time.format.TextStyle.SHORT_STANDALONE, java.util.Locale("ru")), mo in b.months) {
                b = b.copy(months = if (mo in b.months) b.months - mo else (b.months + mo).sorted()) } } }
            var fT by remember { mutableStateOf(b.from?.let { fmtMy(it) } ?: "") }
            var tT by remember { mutableStateOf(b.to?.let { fmtMy(it) } ?: "") }
            FieldRow("С месяца (мм.гггг)") { DateText(fT, { x -> fT = x; b = b.copy(from = parseMy(x)?.toString()) }, Modifier.width(118.dp), "сразу", TextAlign.Center, month = true) }
            FieldRow("По месяц") { TextFieldY(tT, { x -> tT = x; b = b.copy(to = parseMy(x)?.toString()) }, Modifier.width(118.dp), "без конца", TextAlign.Center) }
            if (b.toId != null) {
                Muted("Перевод куда", Modifier.padding(top = 6.dp, bottom = 4.dp))
                FlowRow {
                    s.accounts.filter { it.id != b.accountId }.forEach { a -> ChipSel(a.name, a.id == b.toId) { b = b.copy(toId = a.id, full = false) } }
                    s.loans.filter { it.kind == LoanKind.CARD }.forEach { c -> ChipSel("💳 ${c.name}", c.id == b.toId) { b = b.copy(toId = c.id) } }
                }
                if (s.loans.any { it.id == b.toId && it.kind == LoanKind.CARD }) Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Text("Весь долг на дату"); Muted("сумма посчитается сама, с процентами") }
                    androidx.compose.material3.Switch(b.full, { b = b.copy(full = it) })
                }
            }
        }
        PrimaryButton("Сохранить") { vm.update { st -> st.copy(bills = if (orig == null) st.bills + b else st.bills.map { if (it.id == b.id) b else it }) }; vm.back() }
        if (orig != null) SecondaryButton("Удалить") { vm.remove("Удалено") { st -> st.copy(bills = st.bills.filter { it.id != orig.id }) }; vm.back() }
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
