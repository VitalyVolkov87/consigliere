package com.wolfpaw.consigliere.claude.app.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.wolfpaw.consigliere.claude.app.AppModel
import com.wolfpaw.consigliere.claude.app.Route
import com.wolfpaw.consigliere.claude.app.Section
import com.wolfpaw.consigliere.claude.app.full
import com.wolfpaw.consigliere.claude.app.inMonth
import com.wolfpaw.consigliere.claude.app.quoted
import com.wolfpaw.consigliere.claude.app.rateText
import com.wolfpaw.consigliere.claude.app.rub
import com.wolfpaw.consigliere.claude.app.signedRub
import com.wolfpaw.consigliere.claude.app.ui.BottomAction
import com.wolfpaw.consigliere.claude.app.ui.CardBox
import com.wolfpaw.consigliere.claude.app.ui.Muted
import com.wolfpaw.consigliere.claude.app.ui.NavRow
import com.wolfpaw.consigliere.claude.app.ui.SecondaryButton
import com.wolfpaw.consigliere.claude.app.ui.Separator
import com.wolfpaw.consigliere.claude.app.ui.SubHeader
import com.wolfpaw.consigliere.claude.core.FlowKind
import com.wolfpaw.consigliere.claude.core.Money
import com.wolfpaw.consigliere.claude.core.Overview
import com.wolfpaw.consigliere.claude.core.store.Budget
import com.wolfpaw.consigliere.claude.core.store.Commands
import com.wolfpaw.consigliere.claude.core.store.Edits

/** Раздел профиля: список с добавлением или отдельный редактор. */
@Composable
fun SectionScreen(model: AppModel, section: Section) {
    val budget = model.document.active
    if (budget == null) {
        LaunchedEffect(Unit) { model.nav.reset() }
        return
    }
    when (section) {
        Section.STRATEGY -> StrategyScreen(model, budget)
        Section.PERIODS -> PeriodsScreen(model, budget)
        Section.PROFILES -> ProfilesScreen(model)
        Section.BACKUP -> BackupScreen(model)
        else -> ListScreen(model, budget, section)
    }
}

@Composable
private fun ListScreen(model: AppModel, budget: Budget, section: Section) {
    val o = model.overview
    val today = model.now().date
    val p = budget.profile
    Column(Modifier.fillMaxSize()) {
        SubHeader(section.title, onBack = { model.nav.pop() })
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val rows: List<Triple<String, String, String>> = when (section) {
                Section.ACCOUNTS -> p.accounts.map { a ->
                    val balance = o?.ledger?.balances?.get(a.id) ?: Money.zero()
                    Triple(a.id, a.name, (if (a.inBudget) "Бюджет" else "Накопления") + " · " + balance.rub())
                }
                Section.INCOMES, Section.BILLS -> p.recurring
                    .filter { (it.kind == FlowKind.INCOME) == (section == Section.INCOMES) && (it.until == null || it.until!! >= today) }
                    .sortedBy { it.day }
                    .map { r ->
                        val kind = if (r.kind == FlowKind.SAVING) "в накопления · " else ""
                        Triple(r.id, r.name, "$kind${r.amount.rub()} · ${r.day}-го · ${p.quoted(r.account)}" + (r.from?.takeIf { it > today }?.let { " · с ${it.full()}" } ?: ""))
                    }
                Section.ONE_OFFS -> p.oneOffs.sortedBy { it.date }.map { x ->
                    val sign = if (x.kind == FlowKind.INCOME) x.amount.signedRub() else (-x.amount).signedRub()
                    Triple(x.id, x.name, "$sign · ${x.date.full()}" + if (x.date < today) " · прошла" else "")
                }
                Section.LOANS -> p.loans.filter { it.until == null || it.until!! > today }.map { l ->
                    val now = o?.profile?.loans?.firstOrNull { it.id == l.id } ?: l
                    Triple(l.id, l.name, "${now.balance.rub()} · ${rateText(l.annualRateBp)} · ${l.payment.rub()} ${l.paymentDay}-го")
                }
                else -> emptyList()
            }
            if (rows.isEmpty()) Muted("Пока пусто.")
            if (rows.isNotEmpty()) CardBox(padding = 12) {
                rows.forEachIndexed { i, (id, title, sub) ->
                    if (i > 0) Separator()
                    NavRow(title, sub) { model.nav.push(Route.Item(section, id)) }
                }
            }
            val add = when (section) {
                Section.ACCOUNTS -> "Добавить счёт"
                Section.INCOMES -> "Добавить доход"
                Section.BILLS -> "Добавить платёж"
                Section.ONE_OFFS -> "Добавить разовую операцию"
                Section.LOANS -> "Добавить кредит"
                else -> null
            }
            if (add != null) SecondaryButton(add, Modifier.fillMaxWidth()) { model.nav.push(Route.Item(section, null)) }
            Muted(
                when (section) {
                    Section.INCOMES, Section.BILLS -> "Новые суммы и дни действуют с сегодняшнего дня: прошлые операции в учёте остаются как были."
                    Section.LOANS -> "Новые условия кредита действуют с завтрашнего дня: прошлые платежи в учёте остаются как были."
                    Section.ONE_OFFS -> "Будущие крупные траты и доходы: отпуск, ремонт, премия. План заранее отложит на них деньги."
                    else -> ""
                },
            )
        }
    }
}

/** Один элемент профиля: счёт, регулярная операция, разовая операция или кредит. */
@Composable
fun ItemScreen(model: AppModel, o: Overview, section: Section, id: String?) {
    val budget = model.document.active ?: return
    val today = o.now.date
    val started = budget.opening.date < today
    val p = budget.profile
    val budgetAccounts = p.accounts.filter { it.inBudget }
    val back = { model.nav.pop() }

    when (section) {
        Section.ACCOUNTS -> {
            val stored = p.accounts.firstOrNull { it.id == id }
            val form = remember(id) { AccountForm(stored, null) }
            ItemLayout(if (stored == null) "Новый счёт" else stored.name, back, "Сохранить", form.valid, {
                val account = form.build(stored?.id ?: model.newId("a"))
                if (model.execute(Commands.UpsertAccount(account, if (stored == null) form.balanceValue() else null))) back()
            }) {
                AccountFields(form, budgetToggle = stored == null || !started, showBalance = stored == null)
                if (stored != null) {
                    Muted("По расчёту сейчас ${(o.ledger.balances[stored.id] ?: Money.zero()).rub()}. Поправить остаток — «Ввести остатки» на главном экране.")
                    SecondaryButton("Удалить счёт", Modifier.fillMaxWidth()) { if (model.execute(Commands.RemoveAccount(stored.id))) back() }
                }
            }
        }
        Section.INCOMES, Section.BILLS -> {
            val stored = p.recurring.firstOrNull { it.id == id }
            val kind = if (section == Section.INCOMES) FlowKind.INCOME else FlowKind.BILL
            val form = remember(id) { RecurringForm(stored, kind, budgetAccounts.first().id) }
            val title = stored?.name ?: if (kind == FlowKind.INCOME) "Новый доход" else "Новый платёж"
            ItemLayout(title, back, "Сохранить", form.valid, {
                val cmd = Edits.saveRecurring(budget, stored, form.build(stored?.id ?: model.newId("r")), today, model.newId("r"))
                if (model.execute(cmd)) back()
            }) {
                RecurringFields(form, budgetAccounts, if (kind == FlowKind.INCOME) null else listOf(FlowKind.BILL to "Платёж", FlowKind.SAVING to "В накопления"))
                if (stored != null && started && stored.from?.let { it < today } != false) {
                    Muted("Изменения начнут действовать сегодня. Переименование меняет запись на месте.")
                }
                if (stored != null) SecondaryButton("Удалить", Modifier.fillMaxWidth()) {
                    if (model.execute(Edits.removeRecurring(budget, stored, today))) back()
                }
            }
        }
        Section.ONE_OFFS -> {
            val stored = p.oneOffs.firstOrNull { it.id == id }
            val form = remember(id) { OneOffForm(stored, budgetAccounts.first().id, today) }
            ItemLayout(stored?.name ?: "Разовая операция", back, "Сохранить", form.valid, {
                if (model.execute(Commands.UpsertOneOff(form.build(stored?.id ?: model.newId("o"))))) back()
            }) {
                form.Fields(budgetAccounts)
                if (stored != null) SecondaryButton("Удалить", Modifier.fillMaxWidth()) {
                    if (model.execute(Commands.RemoveOneOff(stored.id))) back()
                }
            }
        }
        Section.LOANS -> {
            val stored = p.loans.firstOrNull { it.id == id }
            val current = o.profile.loans.firstOrNull { it.id == id }
            val form = remember(id) { LoanForm(current ?: stored, budgetAccounts.first().id) }
            ItemLayout(stored?.name ?: "Новый кредит", back, "Сохранить", form.valid, {
                val order = stored?.strategyOrder ?: ((p.loans.mapNotNull { it.strategyOrder }.maxOrNull() ?: 0) + 1)
                val built = form.build(stored?.id ?: model.newId("l"), order)
                if (model.execute(Edits.saveLoan(budget, stored, current, built, today, model.newId("l")))) back()
            }) {
                form.Fields(budgetAccounts)
                val closes = id?.let { o.plan.loanClosings[it] }
                if (closes != null) Muted("По плану закроется ${closes.yearMonth.inMonth()}.")
                if (stored != null && started) Muted("Новые условия начнут действовать завтра; сегодняшний платёж — по прежним.")
                if (stored != null) SecondaryButton("Удалить кредит", Modifier.fillMaxWidth()) {
                    if (model.execute(Edits.removeLoan(budget, stored, today))) back()
                }
            }
        }
        else -> Unit
    }
}

@Composable
private fun ItemLayout(
    title: String,
    onBack: () -> Unit,
    action: String,
    enabled: Boolean,
    onAction: () -> Unit,
    content: @Composable () -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        SubHeader(title, onBack = onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            content()
            Spacer(Modifier.height(8.dp))
        }
        BottomAction(action, enabled, onAction)
    }
}
