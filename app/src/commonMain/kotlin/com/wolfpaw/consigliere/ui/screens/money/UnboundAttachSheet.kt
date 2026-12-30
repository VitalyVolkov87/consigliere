package com.wolfpaw.consigliere.ui.screens.money

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Currencies
import com.wolfpaw.consigliere.core.model.Account
import com.wolfpaw.consigliere.data.SaveOutcome
import com.wolfpaw.consigliere.ui.billProblem
import com.wolfpaw.consigliere.ui.canPayBills
import com.wolfpaw.consigliere.ui.canReceiveIncome
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.finance.bindAccount
import com.wolfpaw.consigliere.core.finance.linkedAccount
import com.wolfpaw.consigliere.core.finance.financeUnboundIncomes
import com.wolfpaw.consigliere.core.finance.financeUnboundOneOffs
import com.wolfpaw.consigliere.core.model.AccountId
import com.wolfpaw.consigliere.core.model.accountsInDisplayOrder
import com.wolfpaw.consigliere.core.model.OneOffKind
import com.wolfpaw.consigliere.core.model.Profile
import com.wolfpaw.consigliere.ui.AppState
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitLabel
import com.wolfpaw.consigliere.ui.kit.KitText
import com.wolfpaw.consigliere.ui.kit.KitType
import com.wolfpaw.consigliere.ui.kit.accessibleClick
import com.wolfpaw.consigliere.ui.kit.rubText

/**
 * Запись без счёта и то, как её привязать (решение владельца 02.12, пункт 6).
 *
 * До волны 128 кнопка «Счета» вела в настройки счетов: человек ждал привязки, а попадал в список
 * счётов, и владелец это назвал ошибкой. Здесь список самих записей и выбор счёта для каждой:
 * привязка это правка профиля, второго места для неё нет.
 *
 * Экран общий для всех видов: работа, доход, пенсия, платёж, кредит, цель, разовая и вычет.
 * Сумма показывается там, где она есть: у работы её нет, у неё есть условия выплат.
 */
internal class UnboundItem(
    val title: String,
    /** Вид записи словами: «Работа», «Платёж», «Цель». */
    val kind: String,
    /** Сумма, если она есть у записи: у работы своя в условиях выплат. */
    val amount: String?,
    val account: AccountId?,
    val accepts: (Account, Date) -> Boolean = { a, _ -> a.canPayBills() },
    /** Чем привязка станет для профиля. */
    val assign: (Profile, AccountId) -> Profile,
)

/**
 * Что в профиле не привязано к счёту, по порядку разделов «Данных».
 *
 * Правило сводки то же, что у `financeUnboundOf`: работа, доходы, пенсии, платежи, кредиты, цели,
 * разовые и включённый вычет. Выключенный вычет ничего не приносит, и привязывать его нечего.
 */
internal fun unboundItems(profile: Profile, ym: YearMonth = profile.startDate.ym): List<UnboundItem> = buildList {
    profile.jobs.filter { it.account == null }.forEach { job ->
        add(
            UnboundItem(
                title = job.name.ifBlank { "Работа" },
                kind = "Работа",
                amount = null,
                account = job.account,
                assign = { p, a -> p.copy(jobs = p.jobs.map { if (it.id == job.id) it.copy(account = a) else it }) },
            ),
        )
    }
    financeUnboundIncomes(profile, ym).forEach { income ->
        add(
            UnboundItem(
                title = income.name.ifBlank { "Доход" },
                kind = "Доход",
                amount = rubText(income.plannedOn(ym)) + "\u00A0₽",
                account = income.account,
                accepts = { a, _ -> a.canReceiveIncome() },
                assign = { p, a -> p.copy(incomes = p.incomes.map { if (it.id == income.id) it.copy(account = a) else it }) },
            ),
        )
    }
    profile.pensions.filter { it.account == null }.forEach { pension ->
        add(
            UnboundItem(
                title = "Пенсия",
                kind = "Пенсия",
                amount = rubText(pension.amount) + "\u00A0₽",
                account = pension.account,
                accepts = { a, _ -> a.canReceiveIncome() },
                assign = { p, a -> p.copy(pensions = p.pensions.map { if (it.id == pension.id) it.copy(account = a) else it }) },
            ),
        )
    }
    profile.bills.filter { it.account == null }.forEach { bill ->
        add(
            UnboundItem(
                title = bill.name.ifBlank { "Платёж" },
                kind = "Платёж",
                amount = rubText(bill.amount) + "\u00A0₽",
                account = bill.account,
                accepts = { a, today -> a.canPayBills() && a.billProblem(bill, today) == null },
                assign = { p, a -> p.copy(bills = p.bills.map { if (it.id == bill.id) it.copy(account = a) else it }) },
            ),
        )
    }
    profile.loans.filter { it.account == null }.forEach { loan ->
        add(
            UnboundItem(
                title = loan.name.ifBlank { "Кредит" },
                kind = "Кредит",
                amount = null,
                account = loan.account,
                assign = { p, a -> p.copy(loans = p.loans.map { if (it.id == loan.id) it.copy(account = a) else it }) },
            ),
        )
    }
    profile.goals.filter { it.account == null }.forEach { goal ->
        add(
            UnboundItem(
                title = goal.name.ifBlank { "Цель" },
                kind = "Цель",
                amount = null,
                account = goal.account,
                assign = { p, a -> p.copy(goals = p.goals.map { if (it.id == goal.id) it.copy(account = a) else it }) },
            ),
        )
    }
    financeUnboundOneOffs(profile).forEach { one ->
        add(
            UnboundItem(
                title = one.title.ifBlank {
                    if (one.kind == OneOffKind.INCOME) "Разовый доход" else "Разовая"
                },
                kind = "Разовая",
                amount = rubText(one.amount) + "\u00A0₽",
                account = one.linkedAccount(profile),
                accepts = { a, _ ->
                    a.kind != Account.Kind.CREDIT_CARD && a.openedOn?.let { it > one.date } != true &&
                        Currencies.code(a.currencyOn(one.date)) == "RUB" &&
                        (one.kind == OneOffKind.INCOME || !a.savingsOn(one.date))
                },
                assign = { p, a ->
                    p.copy(oneOffs = p.oneOffs.map { if (it.id == one.id) it.bindAccount(a) else it })
                },
            ),
        )
    }
    val deduction = profile.deduction
    if (deduction.enabled && deduction.account == null) {
        add(
            UnboundItem(
                title = "Вычет по ипотеке",
                kind = "Вычет",
                amount = null,
                account = null,
                assign = { p, a -> p.copy(deduction = p.deduction.copy(account = a)) },
            ),
        )
    }
}

/**
 * Экран привязки: строка записи и счета под ней. Нажали счёт, запись привязалась и ушла из списка.
 *
 * Пустой список это не ошибка: человек всё привязал, и экран говорит это словами.
 */
@Composable
@OptIn(ExperimentalLayoutApi::class)
internal fun UnboundAttachSheet(state: AppState, onClose: () -> Unit) {
    val profile = state.profile ?: return
    val items = unboundItems(profile, state.asOf.ym)
    val accounts = profile.accountsInDisplayOrder()
    ExplainSheet("Привязать к счёту", onClose) {
        if (items.isEmpty()) {
            KitLabel("Всё привязано: у каждой записи есть свой счёт.")
            return@ExplainSheet
        }
        KitLabel("Выберите счёт для записи: остатки и проверка нехватки сразу его увидят.")
        items.forEach { item ->
            val suitable = accounts.filter { item.accepts(it, state.asOf) }
            var problem by remember(item.title, item.kind, item.amount, profile) { mutableStateOf<String?>(null) }
            Column(Modifier.fillMaxWidth().testTag("unbound-" + item.kind)) {
                KitText(item.title, color = Kit.Text, size = KitType.Body)
                KitLabel(listOfNotNull(item.kind, item.amount).joinToString(" · "))
                if (suitable.isEmpty()) KitLabel("Нет подходящего счёта. Проверьте дату открытия и добавьте обычный рублёвый счёт в разделе «Счета».")
                problem?.let { KitText(it, color = Kit.Danger, size = KitType.Label) }
                FlowRow(
                    Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    suitable.forEach { acc ->
                        val on = item.account == acc.id
                        val mark = Modifier
                            .heightIn(min = Kit.Touch)
                            .background(
                                if (on) Kit.Selected else Kit.SurfaceHigh,
                                androidx.compose.foundation.shape.RoundedCornerShape(Kit.RadiusChip),
                            )
                            .accessibleClick(
                                onClick = {
                                    val result = state.edit { p ->
                                        val target = p.accounts.firstOrNull { it.id == acc.id }
                                        require(target != null && item.accepts(target, state.asOf)) {
                                            "Счёт изменился. Выберите доступный счёт."
                                        }
                                        item.assign(p, acc.id)
                                    }
                                    problem = (result as? SaveOutcome.Failed)?.message
                                },
                                description = item.title + ": счёт " + acc.name + if (on) ", выбран" else "",
                            )
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                        KitText(
                            acc.name,
                            mark,
                            color = if (on) Kit.Accent else Kit.Text,
                            size = KitType.Label,
                        )
                    }
                }
            }
        }
    }
}
