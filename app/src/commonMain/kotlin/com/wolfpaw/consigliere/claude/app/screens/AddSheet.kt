package com.wolfpaw.consigliere.claude.app.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wolfpaw.consigliere.claude.app.AddKind
import com.wolfpaw.consigliere.claude.app.AppModel
import com.wolfpaw.consigliere.claude.app.Route
import com.wolfpaw.consigliere.claude.app.dayMonth
import com.wolfpaw.consigliere.claude.app.full
import com.wolfpaw.consigliere.claude.app.input
import com.wolfpaw.consigliere.claude.app.my
import com.wolfpaw.consigliere.claude.app.nameOf
import com.wolfpaw.consigliere.claude.app.parseMoney
import com.wolfpaw.consigliere.claude.app.parseMy
import com.wolfpaw.consigliere.claude.app.quoted
import com.wolfpaw.consigliere.claude.app.rateText
import com.wolfpaw.consigliere.claude.app.relative
import com.wolfpaw.consigliere.claude.app.removedLabel
import com.wolfpaw.consigliere.claude.app.rub
import com.wolfpaw.consigliere.claude.app.ui.CardBox
import com.wolfpaw.consigliere.claude.app.ui.Field
import com.wolfpaw.consigliere.claude.app.ui.FormScreen
import com.wolfpaw.consigliere.claude.app.ui.Icons
import com.wolfpaw.consigliere.claude.app.ui.Line
import com.wolfpaw.consigliere.claude.app.ui.Muted
import com.wolfpaw.consigliere.claude.app.ui.Notice
import com.wolfpaw.consigliere.claude.app.ui.Pill
import com.wolfpaw.consigliere.claude.app.ui.PrimaryButton
import com.wolfpaw.consigliere.claude.app.ui.SecondaryButton
import com.wolfpaw.consigliere.claude.app.ui.Segmented
import com.wolfpaw.consigliere.claude.app.ui.SwitchRow
import com.wolfpaw.consigliere.claude.app.ui.Tone
import com.wolfpaw.consigliere.claude.app.ui.pal
import com.wolfpaw.consigliere.claude.core.Date
import com.wolfpaw.consigliere.claude.core.ExtraPrepay
import com.wolfpaw.consigliere.claude.core.Fact
import com.wolfpaw.consigliere.claude.core.FlowKind
import com.wolfpaw.consigliere.claude.core.Moment
import com.wolfpaw.consigliere.claude.core.Money
import com.wolfpaw.consigliere.claude.core.Overview
import com.wolfpaw.consigliere.claude.core.Receipt
import com.wolfpaw.consigliere.claude.core.Recurring
import com.wolfpaw.consigliere.claude.core.ReduceMode
import com.wolfpaw.consigliere.claude.core.Snapshot
import com.wolfpaw.consigliere.claude.core.Spending
import com.wolfpaw.consigliere.claude.core.Transfer
import com.wolfpaw.consigliere.claude.core.YearMonth
import com.wolfpaw.consigliere.claude.core.income.Bonus
import com.wolfpaw.consigliere.claude.core.income.BonusPeriod
import com.wolfpaw.consigliere.claude.core.store.Budget
import com.wolfpaw.consigliere.claude.core.store.Commands
import com.wolfpaw.consigliere.claude.core.store.Edits

/*
 * Окно «+»: одна механика для всех операций. Трата, доход, перевод — разово (любая дата: прошлая записывается,
 * будущая планируется) или регулярно. Досрочка — на выбранный кредит, любую сумму и дату. Остатки — сверка.
 */

@Composable
fun AddSheet(model: AppModel, o: Overview, start: AddKind) {
    val today = o.now.date
    var kind by remember { mutableStateOf(start) }
    var regular by remember { mutableStateOf(false) }
    val w = remember { WhenState(today) }
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).imePadding().padding(horizontal = 16.dp).padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        KindTabs(kind) { kind = it }
        if (kind == AddKind.SPENDING || kind == AddKind.INCOME || kind == AddKind.TRANSFER) {
            Segmented(listOf("Разово", "Регулярно"), if (regular) 1 else 0, { regular = it == 1 }, compact = true)
        }
        when (kind) {
            AddKind.SPENDING -> SpendingForm(model, o, regular, w)
            AddKind.INCOME -> IncomeForm(model, o, regular, w)
            AddKind.TRANSFER -> TransferForm(model, o, regular, w)
            AddKind.PREPAY -> PrepayForm(model, o, w)
            AddKind.BALANCES -> BalancesForm(model, o)
        }
    }
}

@Composable
private fun KindTabs(selected: AddKind, onSelect: (AddKind) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        AddKind.entries.forEach { k ->
            val on = k == selected
            val icon = when (k) {
                AddKind.SPENDING -> Icons.Spend
                AddKind.INCOME -> Icons.Wallet
                AddKind.TRANSFER -> Icons.Swap
                AddKind.PREPAY -> Icons.Bolt
                AddKind.BALANCES -> Icons.Bank
            }
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                    .background(if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
                    .clickable { onSelect(k) }.padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(icon, null, Modifier.size(20.dp), tint = if (on) Color.White else MaterialTheme.colorScheme.primary)
                Text(k.title, fontSize = 11.sp, maxLines = 1, softWrap = false, color = if (on) Color.White else MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}

/** Момент записи на выбранную дату: сегодня — сейчас, другой день — полдень. */
private fun momentOf(model: AppModel, date: Date, today: Date): Moment = if (date == today) model.now() else Moment(date, 12 * 60)

/** Последний ввод остатков в этот день или позже: трата задним числом уже вошла в него (решение 5А). */
private fun coveringSnapshot(budget: Budget, date: Date, today: Date): Snapshot? =
    if (date >= today) null else budget.facts.filterIsInstance<Snapshot>().filter { it.at.date >= date }.maxByOrNull { it.at }

private fun close(model: AppModel) {
    model.nav.sheet = null
}

/** Выполнить и закрыть окно; ошибка проверки (например, сумма ноль) показывается сообщением. */
private fun saveAndClose(model: AppModel, block: () -> Boolean) {
    val ok = try {
        block()
    } catch (e: IllegalArgumentException) {
        model.say(e.message ?: "Проверьте поля")
        false
    }
    if (ok) close(model)
}

/* ───────── трата ───────── */

@Composable
private fun SpendingForm(model: AppModel, o: Overview, regular: Boolean, w: WhenState) {
    val budget = model.document.active ?: return
    val p = o.profile
    val today = o.now.date
    var amount by remember { mutableStateOf("") }
    val amounts = remember { AmountState() }
    var note by remember { mutableStateOf("") }
    var category by remember { mutableStateOf<String?>(null) }
    val lastAccount = budget.facts.filterIsInstance<Spending>().lastOrNull()?.account?.takeIf { id -> p.accounts.any { it.id == id } }
    var account by remember { mutableStateOf(lastAccount ?: p.firstBudget().id) }
    var included by remember { mutableStateOf(true) }
    val date = w.date
    val covering = date?.let { coveringSnapshot(budget, it, today) }

    if (!regular) MoneyField(amount, { amount = it }, "Сумма", big = true) else AmountBlock(amounts)
    Field(note, { note = it }, if (regular) "Что (квартплата, интернет, подписка…)" else "Что (не обязательно)")
    val pastNotes = if (regular) p.recurring.filter { it.kind == FlowKind.BILL }.map { it.name }
    else budget.facts.filterIsInstance<Spending>().mapNotNull { it.note }
    val suggestions = pastNotes.filter { it.isNotBlank() && it != note && (note.isBlank() || it.contains(note, ignoreCase = true)) }
        .groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.take(5).map { it.key }
    if (suggestions.isNotEmpty()) FlowChips(suggestions.map { it to it }, null) { n ->
        note = n
        budget.facts.filterIsInstance<Spending>().lastOrNull { it.note == n }?.let { s -> category = s.category; account = s.account }
    }
    FormLabel("Категория")
    FlowChips(p.categories.map { it to it }, category) { category = if (category == it) null else it }
    WhenBlock(regular, w, today)
    FormLabel("Со счёта")
    AccountChips(p, account, { account = it })
    if (!regular && covering != null) {
        SwitchRow("Уже учтено в остатках ${covering.at.date.dayMonth()}", "Трата была до ввода остатков: второй раз не спишется, а уменьшит «без категории»",
            included) { included = it }
    }
    FormHint(
        when {
            regular -> "Регулярный платёж учитывается сам в своё число. Изменить или удалить — «Ещё → Обязательные платежи»."
            date != null && date > today -> "Трата по плану на ${date.full()}: деньги на неё отложатся заранее из «на жизнь», чтобы к дате хватило."
            else -> "Трата уменьшит «на жизнь» своего периода. Без категории попадёт в «Другое»."
        },
    )
    PrimaryButton(if (regular) "Добавить регулярный платёж" else if (date != null && date > today) "Запланировать" else "Записать", Modifier.fillMaxWidth()) {
        saveAndClose(model) {
            if (regular) {
                val a = amounts.stored() ?: return@saveAndClose false.also { model.say("Введите сумму") }
                if (!w.valid()) return@saveAndClose false.also { model.say("Проверьте число и месяцы") }
                val r = Recurring(model.newId("r"), note.trim().ifEmpty { category ?: "Платёж" }, FlowKind.BILL, a, w.dayValue()!!, account,
                    w.months(), w.fromDate(), w.untilDate(), range = amounts.range())
                model.execute(Edits.saveRecurring(budget, null, r, today, model.newId("r")))
            } else {
                val a = parseMoney(amount)?.takeIf { !it.isZero } ?: return@saveAndClose false.also { model.say("Введите сумму") }
                val d = date ?: return@saveAndClose false.also { model.say("Выберите дату") }
                if (d < budget.opening.date) return@saveAndClose false.also { model.say("Учёт ведётся с ${budget.opening.date.full()}: раньше записать нельзя") }
                val s = Spending(model.newId("s"), momentOf(model, d, today), a, account, category,
                    includedIn = if (included) covering?.id else null, planned = d > today, note = note.trim().ifEmpty { null })
                model.execute(Commands.AddFact(s, if (d > today) "Запланирована трата ${a.rub()} на ${d.dayMonth()}" else "Записана трата ${a.rub()}"))
            }
        }
    }
}

/* ───────── доход ───────── */

@Composable
private fun IncomeForm(model: AppModel, o: Overview, regular: Boolean, w: WhenState) {
    val budget = model.document.active ?: return
    val p = o.profile
    val today = o.now.date
    val jobs = p.salaries
    var bonus by remember { mutableStateOf(false) }
    if (jobs.isNotEmpty()) Segmented(listOf("Доход", "Премия на работе"), if (bonus) 1 else 0, { bonus = it == 1 }, compact = true)
    if (bonus && jobs.isNotEmpty()) return BonusForm(model, o, regular)

    var amount by remember { mutableStateOf("") }
    val amounts = remember { AmountState() }
    var name by remember { mutableStateOf("") }
    var account by remember { mutableStateOf(jobs.firstOrNull()?.account ?: p.firstBudget().id) }
    if (!regular) MoneyField(amount, { amount = it }, "Сумма", big = true) else AmountBlock(amounts)
    Field(name, { name = it }, "Откуда (подработка, аренда, возврат долга…)")
    val known = (p.recurring.filter { it.kind == FlowKind.INCOME }.map { it.name } + budget.facts.filterIsInstance<Receipt>().map { it.title } +
        listOf("Подработка", "Аренда", "Возврат долга", "Кешбэк", "Продажа", "Подарок")).distinct()
        .filter { it != name && (name.isBlank() || it.contains(name, ignoreCase = true)) }.take(6)
    if (known.isNotEmpty()) FlowChips(known.map { it to it }, null) { name = it }
    WhenBlock(regular, w, today)
    FormLabel("На счёт")
    AccountChips(p, account, { account = it })
    FormHint(
        if (regular) "Регулярный доход (аренда, подработка, пенсия) учитывается сам. Если сумма плавает — укажите минимум и максимум и что брать в расчёт."
        else "Доход прибавится к деньгам в свою дату. Зарплату вносить не нужно — она считается сама по окладу.",
    )
    PrimaryButton(if (regular) "Добавить регулярный доход" else "Записать доход", Modifier.fillMaxWidth(), color = pal.live) {
        saveAndClose(model) {
            val title = name.trim().ifEmpty { "Доход" }
            if (regular) {
                val a = amounts.stored() ?: return@saveAndClose false.also { model.say("Введите сумму") }
                if (!w.valid()) return@saveAndClose false.also { model.say("Проверьте число и месяцы") }
                val r = Recurring(model.newId("r"), title, FlowKind.INCOME, a, w.dayValue()!!, account, w.months(), w.fromDate(), w.untilDate(), range = amounts.range())
                model.execute(Edits.saveRecurring(budget, null, r, today, model.newId("r")))
            } else {
                val a = parseMoney(amount)?.takeIf { it.minor > 0 } ?: return@saveAndClose false.also { model.say("Введите сумму") }
                val d = w.date ?: return@saveAndClose false.also { model.say("Выберите дату") }
                if (d < budget.opening.date) return@saveAndClose false.also { model.say("Учёт ведётся с ${budget.opening.date.full()}") }
                model.execute(Commands.AddFact(Receipt(model.newId("i"), momentOf(model, d, today), a, account, title),
                    if (d > today) "Ожидается доход ${a.rub()} ${d.dayMonth()}" else "Записан доход ${a.rub()}"))
            }
        }
    }
}

/** Премия хранится в настройках работы (одно место): приходит с зарплатой за свой месяц, налог — по шкале. */
@Composable
private fun BonusForm(model: AppModel, o: Overview, regular: Boolean) {
    val p = o.profile
    val today = o.now.date
    var job by remember { mutableStateOf(p.salaries.first().id) }
    val profile = p.salaries.firstOrNull { it.id == job } ?: p.salaries.first()
    var amount by remember { mutableStateOf("") }
    var month by remember { mutableStateOf(today.yearMonth.my()) }
    var freq by remember { mutableStateOf(BonusPeriod.QUARTERLY) }
    var yearMonth by remember { mutableStateOf(today.month.toString()) }
    var withAllowances by remember { mutableStateOf(true) }
    MoneyField(amount, { amount = it }, "Премия до налога", big = true)
    if (p.salaries.size > 1) {
        FormLabel("Работа")
        FlowChips(p.salaries.map { it.id to it.name }, job) { job = it }
    }
    if (!regular) MonthField(month, { month = it }, "За какой месяц")
    else {
        FlowChips(listOf(BonusPeriod.MONTHLY, BonusPeriod.QUARTERLY, BonusPeriod.YEARLY).map { it to it.title }, freq) { freq = it }
        if (freq == BonusPeriod.YEARLY) IntField(yearMonth, { yearMonth = it }, "Месяц начисления (1–12)", 1..12)
    }
    val k = profile.allowanceBp / 10_000.0
    if (k > 0) SwitchRow("Начислять районный и северные", "×${1 + k} к сумме премии", withAllowances) { withAllowances = it }
    parseMoney(amount)?.takeIf { it.minor > 0 }?.let { a ->
        val net = Money((a.minor * (1 + if (withAllowances) k else 0.0) * 0.87).toLong())
        Muted("На руки ≈ ${net.rub()} — придёт с зарплатой за этот месяц; точный налог посчитается по шкале с начала года.", color = pal.live, size = 13)
    }
    FormHint("Премия сохранится в настройках работы («Ещё → Доходы»): там её можно изменить или удалить.")
    PrimaryButton("Добавить премию", Modifier.fillMaxWidth(), color = pal.live) {
        saveAndClose(model) {
            val a = parseMoney(amount)?.takeIf { it.minor > 0 } ?: return@saveAndClose false.also { model.say("Введите сумму") }
            val b = if (!regular) {
                val ym = parseMy(month) ?: return@saveAndClose false.also { model.say("Месяц вида 03.2027") }
                Bonus(model.newId("b"), "Премия", BonusPeriod.ONCE, amount = a, once = ym, withAllowances = withAllowances)
            } else Bonus(model.newId("b"), "Премия", freq, amount = a, month = yearMonth.toIntOrNull()?.coerceIn(1, 12) ?: today.month, withAllowances = withAllowances)
            model.execute(Commands.EditProfile("Добавлена премия ${a.rub()}") { pr ->
                pr.copy(salaries = pr.salaries.map { if (it.id == job) it.copy(bonuses = it.bonuses + b) else it })
            })
        }
    }
}

/* ───────── перевод ───────── */

@Composable
private fun TransferForm(model: AppModel, o: Overview, regular: Boolean, w: WhenState) {
    val budget = model.document.active ?: return
    val p = o.profile
    val today = o.now.date
    var amount by remember { mutableStateOf("") }
    var from by remember { mutableStateOf(p.firstBudget().id) }
    var to by remember { mutableStateOf(p.accounts.firstOrNull { it.id != p.firstBudget().id }?.id) }
    if (p.accounts.size < 2) {
        Notice("Нужен второй счёт. Добавьте его в «Ещё → Счета».", Tone.INFO)
        return
    }
    MoneyField(amount, { amount = it }, "Сколько", big = true)
    WhenBlock(regular, w, today)
    FormLabel("Откуда")
    AccountChips(p, from, { from = it; if (to == it) to = null })
    FormLabel("Куда")
    AccountChips(p, to, { to = it }, exclude = from)
    val fb = p.isBudget(from)
    val tb = p.isBudget(to)
    FormHint(
        when {
            to == null -> "Выберите счёт, куда перевести."
            fb && !tb -> "В накопления: деньги уйдут из бюджета, «на жизнь» станет меньше." + if (regular || (w.date?.let { it > today } == true)) " Деньги отложатся заранее." else ""
            !fb && tb -> "Из накоплений в бюджет: «на жизнь» станет больше."
            else -> "Между своими счетами: общая сумма не меняется, пересчитаются остатки счетов."
        },
    )
    PrimaryButton(if (regular) "Добавить регулярный перевод" else "Записать перевод", Modifier.fillMaxWidth()) {
        saveAndClose(model) {
            val target = to ?: return@saveAndClose false.also { model.say("Выберите, куда перевести") }
            val a = parseMoney(amount)?.takeIf { it.minor > 0 } ?: return@saveAndClose false.also { model.say("Введите сумму") }
            if (regular) {
                if (!w.valid()) return@saveAndClose false.also { model.say("Проверьте число и месяцы") }
                val kind = if (fb && !tb) FlowKind.SAVING else FlowKind.TRANSFER
                val r = Recurring(model.newId("r"), "Перевод на ${p.nameOf(target)}", kind, a, w.dayValue()!!, from, w.months(), w.fromDate(), w.untilDate(), toAccount = target)
                model.execute(Edits.saveRecurring(budget, null, r, today, model.newId("r")))
            } else {
                val d = w.date ?: return@saveAndClose false.also { model.say("Выберите дату") }
                if (d < budget.opening.date) return@saveAndClose false.also { model.say("Учёт ведётся с ${budget.opening.date.full()}") }
                model.execute(Commands.AddFact(Transfer(model.newId("t"), momentOf(model, d, today), a, from, target),
                    if (d > today) "Запланирован перевод ${a.rub()}" else "Записан перевод ${a.rub()}"))
            }
        }
    }
}

/* ───────── досрочка ───────── */

/** Разовая досрочка: какой кредит, сколько (или весь долг), когда (прошлое, сегодня, будущее), что уменьшить, с какого счёта. */
@Composable
private fun PrepayForm(model: AppModel, o: Overview, w: WhenState) {
    val p = o.profile
    val today = o.now.date
    val loans = p.loans.filter { !it.balance.isZero || it.issue != null }
    if (loans.isEmpty()) {
        Notice("Кредитов нет. Добавьте их во вкладке «Долги».", Tone.INFO)
        PrimaryButton("Добавить кредит", Modifier.fillMaxWidth()) { model.nav.push(Route.LoanEdit(null)) }
        return
    }
    var loanId by remember { mutableStateOf(loans.first().id) }
    val loan = loans.firstOrNull { it.id == loanId } ?: loans.first()
    var amount by remember { mutableStateOf("") }
    var reduce by remember(loanId) { mutableStateOf(loan.reduce) }
    var account by remember(loanId) { mutableStateOf(loan.account.takeIf { p.isBudget(it) } ?: p.firstBudget().id) }
    FormLabel("Какой кредит")
    FlowChips(loans.map { it.id to it.name }, loanId) { loanId = it }
    CardBox(padding = 12) {
        Line("Долг сейчас", loan.balance.rub())
        Line("Ставка · платёж", "${rateText(loan.annualRateBp)} · ${loan.payment.rub()} ${loan.paymentDay}-го")
        o.plan.loanClosings[loan.id]?.let { Line("Закроется по плану", it.full()) }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        MoneyField(amount, { amount = it }, "Сколько", Modifier.weight(1f), big = true)
        Pill("Весь долг", pal.prepay) { amount = loan.balance.input() }
    }
    WhenBlock(false, w, today)
    FormLabel("Досрочка уменьшает")
    Segmented(listOf("Срок", "Платёж"), if (reduce == ReduceMode.TERM) 0 else 1, { reduce = if (it == 0) ReduceMode.TERM else ReduceMode.PAYMENT }, compact = true)
    Muted(if (reduce == ReduceMode.TERM) "Платёж прежний, кредит закроется раньше — переплата меньше." else "Срок прежний, ежемесячный платёж станет меньше.", size = 12)
    FormLabel("Со счёта")
    AccountChips(p, account, { account = it }, onlyBudget = true)
    FormHint(
        "Разовая досрочка сверх стратегии. Проценты считаются по дням с учётом её даты; если сумма больше долга — спишется ровно долг. " +
            (if (w.date?.let { it > today } == true) "Деньги на неё отложатся заранее из «на жизнь»." else "Прошедшая досрочка уменьшит долг с её даты."),
    )
    PrimaryButton("Записать досрочку", Modifier.fillMaxWidth(), color = pal.prepay) {
        saveAndClose(model) {
            val a = parseMoney(amount)?.takeIf { it.minor > 0 } ?: return@saveAndClose false.also { model.say("Введите сумму") }
            val d = w.date ?: return@saveAndClose false.also { model.say("Выберите дату") }
            val budget = model.document.active ?: return@saveAndClose false
            if (d <= budget.opening.date) return@saveAndClose false.also { model.say("Учёт ведётся с ${budget.opening.date.full()}: досрочку до этого дня учтите в долге") }
            val x = ExtraPrepay(model.newId("x"), loan.id, d, a, reduce, account)
            model.execute(Commands.EditProfile("Досрочка ${a.rub()} на «${loan.name}» ${d.relative(today)}") { it.copy(extraPrepays = it.extraPrepays + x) })
        }
    }
}

/* ───────── остатки ───────── */

@Composable
private fun BalancesForm(model: AppModel, o: Overview) {
    val p = o.profile
    val balances = o.ledger.balances
    val texts = remember { p.accounts.associate { it.id to mutableStateOf((balances[it.id] ?: Money.zero()).input()) } }
    Muted("Сколько сейчас на счетах. Разница с расчётом — траты, которые не записали: они попадут в «без категории».", size = 13)
    p.accounts.forEach { a ->
        val state = texts[a.id] ?: return@forEach
        MoneyField(state.value, { state.value = it }, a.name + if (a.inBudget) "" else " · накопления",
            hint = "по расчёту ${(balances[a.id] ?: Money.zero()).rub()}", allowMinus = true)
    }
    PrimaryButton("Сохранить остатки", Modifier.fillMaxWidth()) {
        val entered = texts.mapNotNull { (id, s) -> parseMoney(s.value)?.let { id to it } }.toMap()
        if (entered.isEmpty()) {
            model.say("Введите хотя бы один остаток")
            return@PrimaryButton
        }
        val id = model.newId("snap")
        if (model.execute(Commands.AddFact(Snapshot(id, model.now(), entered), "Введены остатки"))) model.nav.push(Route.Recon(id))
    }
}

/* ───────── правка записи ───────── */

/** Правка записи: трата, доход, перевод. Ввод остатков правится на экране сверки. */
@Composable
fun FactEditScreen(model: AppModel, o: Overview, id: String) {
    val budget = model.document.active ?: return
    val fact = budget.facts.firstOrNull { it.id == id }
    if (fact == null || fact is Snapshot) {
        FormScreen("Запись", onBack = { model.nav.pop() }) { Muted("Запись удалена.") }
        return
    }
    val p = o.profile
    val today = o.now.date
    var amount by remember { mutableStateOf(amountOf(fact).input()) }
    var date by remember { mutableStateOf<Date?>(fact.at.date) }
    var note by remember { mutableStateOf(when (fact) { is Spending -> fact.note ?: ""; is Receipt -> fact.title; else -> "" }) }
    var category by remember { mutableStateOf((fact as? Spending)?.category) }
    var account by remember { mutableStateOf(when (fact) { is Spending -> fact.account; is Receipt -> fact.account; is Transfer -> fact.from; else -> p.firstBudget().id }) }
    var to by remember { mutableStateOf((fact as? Transfer)?.to) }
    var included by remember { mutableStateOf((fact as? Spending)?.includedIn != null) }
    val title = when (fact) { is Spending -> if (fact.planned) "Трата по плану" else "Трата"; is Receipt -> "Доход"; is Transfer -> "Перевод"; else -> "Запись" }
    FormScreen(title, onBack = { model.nav.pop() }, subtitle = "записано ${fact.at.date.full()}", action = "Сохранить", onAction = {
        val a = parseMoney(amount) ?: return@FormScreen model.say("Введите сумму")
        val d = date ?: return@FormScreen model.say("Выберите дату")
        if (d < budget.opening.date) return@FormScreen model.say("Учёт ведётся с ${budget.opening.date.full()}")
        val at = if (d == fact.at.date) fact.at else Moment(d, 12 * 60)
        val updated: Fact = when (fact) {
            is Spending -> {
                val covering = coveringSnapshot(budget, d, today)
                fact.copy(at = at, amount = a, account = account, category = category, note = note.trim().ifEmpty { null },
                    planned = fact.planned || d > today, includedIn = if (included) covering?.id else null)
            }
            is Receipt -> fact.copy(at = at, amount = a, account = account, title = note.trim().ifEmpty { "Доход" })
            is Transfer -> fact.copy(at = at, amount = a, from = account, to = to ?: fact.to)
            else -> fact
        }
        if (model.execute(Commands.UpdateFact(updated, "Запись изменена"))) model.nav.pop()
    }) {
        MoneyField(amount, { amount = it }, "Сумма", big = true, allowMinus = fact is Spending)
        if (fact is Spending) Muted("Минус — возврат: уменьшит траты своего периода.", size = 12)
        if (fact !is Transfer) Field(note, { note = it }, if (fact is Receipt) "Откуда" else "Что")
        if (fact is Spending) {
            FormLabel("Категория")
            FlowChips(p.categories.map { it to it }, category) { category = if (category == it) null else it }
        }
        com.wolfpaw.consigliere.claude.app.ui.DateField(date, { date = it }, "Дата", today)
        FormLabel(if (fact is Transfer) "Откуда" else if (fact is Receipt) "На счёт" else "Со счёта")
        AccountChips(p, account, { account = it })
        if (fact is Transfer) {
            FormLabel("Куда")
            AccountChips(p, to, { to = it }, exclude = account)
        }
        val covering = date?.let { coveringSnapshot(budget, it, today) }
        if (fact is Spending && covering != null) {
            SwitchRow("Уже учтено в остатках ${covering.at.date.dayMonth()}", "второй раз не спишется, а уменьшит «без категории»", included) { included = it }
        }
        SecondaryButton("Удалить", Modifier.fillMaxWidth(), Icons.Trash, color = pal.overspend) {
            if (model.execute(Commands.RemoveFact(fact.id, fact.removedLabel()))) model.nav.pop()
        }
    }
}

private fun amountOf(f: Fact): Money = when (f) {
    is Spending -> f.amount
    is Receipt -> f.amount
    is Transfer -> f.amount
    is Snapshot -> Money.zero()
}
