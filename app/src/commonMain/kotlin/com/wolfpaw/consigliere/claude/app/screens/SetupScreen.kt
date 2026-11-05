package com.wolfpaw.consigliere.claude.app.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.wolfpaw.consigliere.claude.app.AppModel
import com.wolfpaw.consigliere.claude.app.dayMonth
import com.wolfpaw.consigliere.claude.app.parseMoney
import com.wolfpaw.consigliere.claude.app.ui.CardBox
import com.wolfpaw.consigliere.claude.app.ui.Choice
import com.wolfpaw.consigliere.claude.app.ui.Field
import com.wolfpaw.consigliere.claude.app.ui.LinkText
import com.wolfpaw.consigliere.claude.app.ui.Muted
import com.wolfpaw.consigliere.claude.app.ui.PrimaryButton
import com.wolfpaw.consigliere.claude.app.ui.SecondaryButton
import com.wolfpaw.consigliere.claude.app.ui.SectionLabel
import com.wolfpaw.consigliere.claude.app.ui.SubHeader
import com.wolfpaw.consigliere.claude.app.ui.SwitchRow
import com.wolfpaw.consigliere.claude.app.ui.Title
import com.wolfpaw.consigliere.claude.core.AfterStrategy
import com.wolfpaw.consigliere.claude.core.FlowKind
import com.wolfpaw.consigliere.claude.core.Money
import com.wolfpaw.consigliere.claude.core.PeriodPolicy
import com.wolfpaw.consigliere.claude.core.Periods
import com.wolfpaw.consigliere.claude.core.Profile
import com.wolfpaw.consigliere.claude.core.Strategy
import com.wolfpaw.consigliere.claude.core.store.Budget
import com.wolfpaw.consigliere.claude.core.store.Commands

/** Элемент списка в черновике: ID выдаётся сразу, чтобы операции могли ссылаться на счёт. */
class Keyed<T>(val id: String, val form: T)

/** Черновик первой настройки. Живёт в модели: поворот экрана и выход назад его не теряют. */
class SetupDraft(private val newId: (String) -> String) {
    var step by mutableStateOf(0)
    var name by mutableStateOf("Мой бюджет")
    val accounts = mutableStateListOf(Keyed(newId("a"), AccountForm(null, null).apply { name = "Карта" }))
    val incomes = mutableStateListOf<Keyed<RecurringForm>>()
    val bills = mutableStateListOf<Keyed<RecurringForm>>()
    val loans = mutableStateListOf<Keyed<LoanForm>>()
    var prepay by mutableStateOf(false)
    var prepayAmount by mutableStateOf("")
    var prepayDay by mutableStateOf("26")
    var prepayAccount by mutableStateOf<String?>(null)
    var periods by mutableStateOf("10, 25")
    var spent by mutableStateOf("")

    fun newAccount() = Keyed(newId("a"), AccountForm(null, null))
    fun newRecurring(kind: FlowKind) = Keyed(newId("r"), RecurringForm(null, kind, firstBudgetAccount()))
    fun newLoan() = Keyed(newId("l"), LoanForm(null, firstBudgetAccount()))

    fun firstBudgetAccount(): String = accounts.firstOrNull { it.form.inBudget }?.id ?: accounts.first().id
    fun policy(): PeriodPolicy? = runCatching {
        PeriodPolicy(periods.split(',', ' ', ';').filter { it.isNotBlank() }.map { it.toInt() }.sorted().distinct())
    }.getOrNull()

    /** Счета, на которые ссылаются операции, должны существовать: удалённый счёт заменяется первым счётом бюджета. */
    private fun fix(account: String) = if (accounts.any { it.id == account }) account else firstBudgetAccount()

    fun build(id: String, opening: com.wolfpaw.consigliere.claude.core.Moment): Budget {
        val accs = accounts.map { it.form.build(it.id) }
        val rateOrder = loans.filter { it.form.inStrategy }.sortedByDescending { it.form.build(it.id, 0).annualRateBp }.map { it.id }
        val loanList = loans.map { k ->
            k.form.account = fix(k.form.account)
            k.form.build(k.id, rateOrder.indexOf(k.id).takeIf { it >= 0 }?.plus(1))
        }
        val recurring = (incomes + bills).map { k -> k.form.account = fix(k.form.account); k.form.build(k.id) }
        val monthly = parseMoney(prepayAmount)?.takeIf { it.minor > 0 }
        val strategy = if (prepay && monthly != null && loanList.any { it.strategyOrder != null }) {
            Strategy(monthly, prepayDay.toIntOrNull()?.coerceIn(1, 31) ?: 26, fix(prepayAccount ?: firstBudgetAccount()),
                AfterStrategy.SAVE, accs.firstOrNull { !it.inBudget }?.id)
        } else null
        val profile = Profile(accs, recurring, emptyList(), loanList, strategy, policy() ?: PeriodPolicy())
        return Budget(
            id = id, name = name.trim().ifEmpty { "Мой бюджет" }, profile = profile, opening = opening,
            openingBalances = accounts.associate { it.id to it.form.balanceValue() },
            openingSpent = parseMoney(spent)?.takeIf { !it.isNegative } ?: Money.zero(),
        )
    }
}

private val stepTitles = listOf("Профиль", "Счета", "Доходы", "Обязательные платежи", "Кредиты", "Досрочка", "Текущий период")

/** Первая настройка по шагам: счета, доходы, платежи, кредиты, досрочка, период. */
@Composable
fun SetupScreen(model: AppModel) {
    val draft = model.setupDraft ?: SetupDraft(model::newId).also { model.setupDraft = it }
    val today = model.now().date
    val budgetAccounts = draft.accounts.filter { it.form.inBudget }.map { com.wolfpaw.consigliere.claude.core.Account(it.id, it.form.name.ifBlank { "Счёт" }) }
    val step = draft.step
    val last = stepTitles.lastIndex

    val stepValid = when (step) {
        1 -> draft.accounts.all { it.form.valid } && draft.accounts.any { it.form.inBudget }
        2 -> draft.incomes.all { it.form.valid }
        3 -> draft.bills.all { it.form.valid }
        4 -> draft.loans.all { it.form.valid }
        5 -> !draft.prepay || (parseMoney(draft.prepayAmount)?.minor ?: 0) > 0
        6 -> draft.policy() != null && (draft.spent.isBlank() || parseMoney(draft.spent)?.isNegative == false)
        else -> true
    }

    Column(Modifier.fillMaxSize()) {
        SubHeader("Настройка", "Шаг ${step + 1} из ${last + 1}: ${stepTitles[step].lowercase()}", onBack = {
            if (step > 0) draft.step = step - 1 else model.nav.pop()
        })
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            when (step) {
                0 -> {
                    Muted("Несколько шагов: счета, доходы, обязательные платежи и кредиты. Всё можно поменять потом в «Ещё». Копейки — по желанию.")
                    Field(draft.name, { draft.name = it }, "Название профиля", hint = "Например: Мой бюджет, Семья")
                }
                1 -> {
                    Muted("Карты, копилки, наличные — деньги на жизнь. Вклады и накопления отметьте: они не тратятся.")
                    draft.accounts.forEachIndexed { i, k ->
                        CardBox {
                            AccountFields(k.form, budgetToggle = true, showBalance = true)
                            if (draft.accounts.size > 1) LinkText("Убрать счёт") { draft.accounts.removeAt(i) }
                        }
                    }
                    SecondaryButton("Ещё счёт", Modifier.fillMaxWidth()) { draft.accounts += draft.newAccount() }
                    if (draft.accounts.none { it.form.inBudget }) Muted("Нужен хотя бы один счёт с деньгами на жизнь.")
                }
                2 -> ListStep(
                    "Зарплата, аванс, пенсия — всё, что приходит каждый месяц.",
                    draft.incomes, "Добавить доход", { draft.newRecurring(FlowKind.INCOME) },
                ) { RecurringFields(it, budgetAccounts) }
                3 -> ListStep(
                    "Связь, коммунальные, аренда, страховки — то, что платится каждый месяц. Кредиты — на следующем шаге.",
                    draft.bills, "Добавить платёж", { draft.newRecurring(FlowKind.BILL) },
                ) { RecurringFields(it, budgetAccounts, listOf(FlowKind.BILL to "Платёж", FlowKind.SAVING to "В накопления")) }
                4 -> ListStep(
                    "Кредиты, ипотека, рассрочки. Долг и платёж видны в приложении банка.",
                    draft.loans, "Добавить кредит", { draft.newLoan() },
                ) { it.Fields(budgetAccounts) }
                5 -> {
                    if (draft.loans.none { it.form.inStrategy }) {
                        Muted("Досрочка гасит кредиты из очереди. Отметьте «В очереди досрочки» у кредитов на прошлом шаге — или пропустите этот шаг.")
                    } else {
                        CardBox {
                            SwitchRow("Гасить досрочно", "Снежный ком: каждый месяц одна сумма на кредит с самой высокой ставкой", draft.prepay) { draft.prepay = it }
                        }
                        if (draft.prepay) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Field(draft.prepayAmount, { draft.prepayAmount = it }, "Сумма в месяц", Modifier.weight(1.4f), keyboard = KeyboardType.Decimal, suffix = "₽")
                                Field(draft.prepayDay, { draft.prepayDay = it.filter(Char::isDigit).take(2) }, "День", Modifier.weight(1f), keyboard = KeyboardType.Number)
                            }
                            SectionLabel("Со счёта")
                            Choice(budgetAccounts.map { it.id to it.name }, draft.prepayAccount ?: draft.firstBudgetAccount()) { draft.prepayAccount = it }
                            Muted("Если денег не хватит, досрочка уменьшится сама. Сумму можно менять в любой момент.")
                        }
                    }
                }
                else -> {
                    Field(draft.periods, { draft.periods = it }, "Периоды начинаются", keyboard = KeyboardType.Number,
                        hint = "Дни через запятую, обычно — дни зарплаты", error = if (draft.policy() == null) "Дни от 2 до 28 через запятую" else null)
                    val current = draft.policy()?.let { Periods.containing(today, it) }
                    if (current != null) {
                        Title("Сейчас идёт период ${current.start.day}–${current.end.dayMonth()}")
                        Field(draft.spent, { draft.spent = it }, "Сколько уже потрачено на жизнь с ${current.start.dayMonth()}", keyboard = KeyboardType.Decimal,
                            suffix = "₽", hint = "Примерно. Без обязательных платежей и кредитов — только на жизнь")
                    }
                    Muted("Остатки счетов — те, что вы ввели на втором шаге. Дальше их можно сверять с банком в любой момент.")
                }
            }
            Spacer(Modifier.height(8.dp))
        }
        Row(
            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).imePadding().padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (step > 0) SecondaryButton("Назад", Modifier.weight(1f)) { draft.step = step - 1 }
            PrimaryButton(if (step == last) "Готово" else "Далее", Modifier.weight(1f), enabled = stepValid) {
                if (step < last) {
                    draft.step = step + 1
                } else {
                    val budget = draft.build(model.newId("b"), model.now())
                    if (model.execute(Commands.CreateBudget(budget), announce = false)) {
                        model.setupDraft = null
                        model.nav.reset()
                        model.say("Готово! Вот сколько можно тратить")
                    }
                }
            }
        }
    }
}

@Composable
private fun <T> ListStep(
    intro: String,
    items: MutableList<Keyed<T>>,
    addLabel: String,
    create: () -> Keyed<T>,
    fields: @Composable (T) -> Unit,
) {
    Muted(intro)
    items.forEachIndexed { i, k ->
        CardBox {
            fields(k.form)
            LinkText("Убрать") { items.removeAt(i) }
        }
    }
    SecondaryButton(addLabel, Modifier.fillMaxWidth()) { items += create() }
    if (items.isEmpty()) Muted("Можно пропустить и добавить потом.")
}
