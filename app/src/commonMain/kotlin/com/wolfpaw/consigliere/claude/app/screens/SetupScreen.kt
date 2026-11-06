package com.wolfpaw.consigliere.claude.app.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wolfpaw.consigliere.claude.app.AppModel
import com.wolfpaw.consigliere.claude.app.Demo
import com.wolfpaw.consigliere.claude.app.Route
import com.wolfpaw.consigliere.claude.app.dayMonth
import com.wolfpaw.consigliere.claude.app.parseMoney
import com.wolfpaw.consigliere.claude.app.parseRate
import com.wolfpaw.consigliere.claude.app.ui.CardBox
import com.wolfpaw.consigliere.claude.app.ui.Field
import com.wolfpaw.consigliere.claude.app.ui.Icons
import com.wolfpaw.consigliere.claude.app.ui.LinkText
import com.wolfpaw.consigliere.claude.app.ui.Muted
import com.wolfpaw.consigliere.claude.app.ui.PrimaryButton
import com.wolfpaw.consigliere.claude.app.ui.SecondaryButton
import com.wolfpaw.consigliere.claude.app.ui.SubHeader
import com.wolfpaw.consigliere.claude.app.ui.SwitchRow
import com.wolfpaw.consigliere.claude.app.ui.Title
import com.wolfpaw.consigliere.claude.app.ui.pal
import com.wolfpaw.consigliere.claude.core.Account
import com.wolfpaw.consigliere.claude.core.AccountKind
import com.wolfpaw.consigliere.claude.core.AfterStrategy
import com.wolfpaw.consigliere.claude.core.FlowKind
import com.wolfpaw.consigliere.claude.core.Loan
import com.wolfpaw.consigliere.claude.core.Moment
import com.wolfpaw.consigliere.claude.core.Money
import com.wolfpaw.consigliere.claude.core.PeriodPolicy
import com.wolfpaw.consigliere.claude.core.Periods
import com.wolfpaw.consigliere.claude.core.Profile
import com.wolfpaw.consigliere.claude.core.Recurring
import com.wolfpaw.consigliere.claude.core.SaveMode
import com.wolfpaw.consigliere.claude.core.SavingsPlan
import com.wolfpaw.consigliere.claude.core.Strategy
import com.wolfpaw.consigliere.claude.core.YearMonth
import com.wolfpaw.consigliere.claude.core.income.OkladStep
import com.wolfpaw.consigliere.claude.core.income.SalaryProfile
import com.wolfpaw.consigliere.claude.core.store.Budget
import com.wolfpaw.consigliere.claude.core.store.Commands

/* ───────── первый экран ───────── */

@Composable
fun WelcomeScreen(model: AppModel) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Spacer(Modifier.height(24.dp))
        Box(Modifier.size(64.dp).clip(RoundedCornerShape(18.dp)).background(Color(0xFF1B3B6F)), contentAlignment = Alignment.Center) {
            Icon(Icons.Wallet, null, Modifier.size(34.dp), tint = Color.White)
        }
        Text("Консильери", fontSize = 32.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground)
        Text("Сколько можно тратить сегодня — чтобы хватило на всё: платежи, кредиты, цели и накопления.", fontSize = 17.sp, lineHeight = 23.sp,
            color = MaterialTheme.colorScheme.onBackground)
        listOf(
            Icons.Today to "Сумма на жизнь до следующей выплаты — с запасом на тонкие месяцы впереди",
            Icons.Work to "Зарплата по окладу: аванс, районный и северные, НДФЛ по шкале, отпускные",
            Icons.Bolt to "Кредиты и досрочка снежным комом: когда закроются и сколько сбережёте",
            Icons.Chart to "Подушка, цели, стратегии вложений и прогноз капитала",
        ).forEach { (icon, text) ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(icon, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary)
                Text(text, fontSize = 15.sp, lineHeight = 20.sp, color = MaterialTheme.colorScheme.onBackground)
            }
        }
        Spacer(Modifier.height(8.dp))
        PrimaryButton("Настроить свой бюджет", Modifier.fillMaxWidth()) { model.nav.push(Route.Setup) }
        SecondaryButton("Посмотреть на примере", Modifier.fillMaxWidth()) {
            model.execute(Commands.CreateBudget(Demo.budget(model.now())), announce = false)
            model.nav.reset()
        }
        Muted("Данные хранятся только на телефоне. Пример можно удалить в «Ещё → Профили».", size = 12)
    }
}

/* ───────── черновик настройки ───────── */

class SetupAccount(val id: String, name: String, kind: AccountKind, balance: String = "") {
    var name by mutableStateOf(name)
    var kind by mutableStateOf(kind)
    var inBudget by mutableStateOf(kind == AccountKind.CARD || kind == AccountKind.CASH)
    var balance by mutableStateOf(balance)
    var rate by mutableStateOf("")
}

class SetupFlow(val id: String, kind: FlowKind, account: String) {
    var kind by mutableStateOf(kind)
    var name by mutableStateOf("")
    var amount by mutableStateOf("")
    var day by mutableStateOf("")
    var account by mutableStateOf(account)
    val valid get() = (parseMoney(amount)?.minor ?: 0) > 0 && day.toIntOrNull() in 1..31
}

class SetupLoan(val id: String, account: String) {
    var name by mutableStateOf("")
    var balance by mutableStateOf("")
    var rate by mutableStateOf("")
    var payment by mutableStateOf("")
    var day by mutableStateOf("")
    var account by mutableStateOf(account)
    var inStrategy by mutableStateOf(true)
    val valid get() = parseMoney(balance) != null && parseRate(rate) != null && parseMoney(payment) != null && day.toIntOrNull() in 1..31
}

/** Черновик первой настройки. Живёт в модели: поворот экрана и шаг назад его не теряют. */
class SetupDraft(private val newId: (String) -> String) {
    var step by mutableStateOf(0)
    var name by mutableStateOf("Мой бюджет")
    val accounts = mutableStateListOf(SetupAccount(newId("a"), "Карта", AccountKind.CARD))
    var hasSalary by mutableStateOf(true)
    var oklad by mutableStateOf("")
    var rk by mutableStateOf("")
    var sn by mutableStateOf("")
    var advanceDay by mutableStateOf("25")
    var salaryDay by mutableStateOf("10")
    var salaryAccount by mutableStateOf<String?>(null)
    val incomes = mutableStateListOf<SetupFlow>()
    val bills = mutableStateListOf<SetupFlow>()
    val loans = mutableStateListOf<SetupLoan>()
    var prepay by mutableStateOf(false)
    var prepayAmount by mutableStateOf("")
    var prepayDay by mutableStateOf("26")
    var saveMode by mutableStateOf(SaveMode.AFTER_DEBTS)
    var periods by mutableStateOf("10, 25")
    var spent by mutableStateOf("")

    fun firstBudget(): String = accounts.firstOrNull { it.inBudget }?.id ?: accounts.first().id
    fun newAccount() = SetupAccount(newId("a"), "", AccountKind.SAVINGS)
    fun newFlow(kind: FlowKind) = SetupFlow(newId("r"), kind, firstBudget())
    fun newLoan() = SetupLoan(newId("l"), firstBudget())

    fun policy(): PeriodPolicy? = runCatching {
        PeriodPolicy(periods.split(',', ' ', ';').filter { it.isNotBlank() }.map { it.toInt() }.sorted().distinct())
    }.getOrNull()

    private fun fix(account: String?) = if (accounts.any { it.id == account }) account!! else firstBudget()

    fun build(id: String, opening: Moment): Budget {
        val accs = accounts.map { Account(it.id, it.name.trim().ifEmpty { it.kind.title }, it.inBudget, it.kind, parseRate(it.rate) ?: 0) }
        val byRate = loans.filter { it.inStrategy && it.valid }.sortedByDescending { parseRate(it.rate) ?: 0 }.map { it.id }
        val loanList = loans.filter { it.valid }.map { l ->
            Loan(l.id, l.name.trim().ifEmpty { "Кредит" }, parseMoney(l.balance)!!, parseRate(l.rate)!!, parseMoney(l.payment)!!, l.day.toInt(), fix(l.account),
                strategyOrder = byRate.indexOf(l.id).takeIf { it >= 0 }?.plus(1))
        }
        val recurring = (incomes + bills).filter { it.valid }.map { f ->
            Recurring(f.id, f.name.trim().ifEmpty { if (f.kind == FlowKind.INCOME) "Доход" else "Платёж" }, f.kind, parseMoney(f.amount)!!, f.day.toInt(), fix(f.account))
        }
        val salary = parseMoney(oklad)?.takeIf { hasSalary && it.minor > 0 }?.let { o ->
            SalaryProfile(newId("job"), "Работа", fix(salaryAccount), listOf(OkladStep(YearMonth(2000, 1), o)),
                rkBp = parseRate(rk) ?: 0, snBp = parseRate(sn) ?: 0,
                advanceDay = advanceDay.toIntOrNull()?.coerceIn(1, 31) ?: 25, salaryDay = salaryDay.toIntOrNull()?.coerceIn(1, 31) ?: 10)
        }
        val monthly = parseMoney(prepayAmount)?.takeIf { it.minor > 0 }
        val savingsAccount = accs.firstOrNull { !it.inBudget }?.id
        val strategy = if (prepay && monthly != null && loanList.any { it.strategyOrder != null }) {
            Strategy(monthly, prepayDay.toIntOrNull()?.coerceIn(1, 31) ?: 26, firstBudget(), AfterStrategy.SAVE, savingsAccount)
        } else null
        val profile = Profile(
            accounts = accs, recurring = recurring, loans = loanList, strategy = strategy, periodPolicy = policy() ?: PeriodPolicy(),
            salaries = listOfNotNull(salary), savings = SavingsPlan(mode = saveMode, account = savingsAccount, pctBp = if (saveMode == SaveMode.PCT_FREE) 2000 else 0),
        )
        return Budget(
            id = id, name = name.trim().ifEmpty { "Мой бюджет" }, profile = profile, opening = opening,
            openingBalances = accounts.associate { it.id to (parseMoney(it.balance) ?: Money.zero()) },
            openingSpent = parseMoney(spent)?.takeIf { !it.isNegative } ?: Money.zero(),
        )
    }
}

private val stepTitles = listOf("Профиль", "Счета", "Доходы", "Обязательные платежи", "Кредиты", "Досрочка и накопления", "Текущий период")

/** Первая настройка по шагам. Всё потом меняется в «Ещё», «Долгах» и «Капитале». */
@Composable
fun SetupScreen(model: AppModel) {
    val draft = model.setupDraft ?: SetupDraft(model::newId).also { model.setupDraft = it }
    val today = model.now().date
    val step = draft.step
    val last = stepTitles.lastIndex
    val budgetAccounts = draft.accounts.filter { it.inBudget }.map { it.id to it.name.ifBlank { "Счёт" } }
    val valid = when (step) {
        1 -> draft.accounts.any { it.inBudget } && draft.accounts.all { it.balance.isBlank() || parseMoney(it.balance) != null }
        2 -> draft.incomes.all { it.valid } && (!draft.hasSalary || draft.oklad.isBlank() || parseMoney(draft.oklad) != null)
        3 -> draft.bills.all { it.valid }
        4 -> draft.loans.all { it.valid }
        5 -> !draft.prepay || (parseMoney(draft.prepayAmount)?.minor ?: 0) > 0
        6 -> draft.policy() != null && (draft.spent.isBlank() || parseMoney(draft.spent)?.isNegative == false)
        else -> true
    }
    Column(Modifier.fillMaxSize()) {
        SubHeader("Настройка", "Шаг ${step + 1} из ${last + 1}: ${stepTitles[step].lowercase()}", onBack = { if (step > 0) draft.step = step - 1 else model.nav.pop() })
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            when (step) {
                0 -> {
                    Muted("Шесть коротких шагов. Подходит и тем, кто гасит кредиты, и тем, кто копит и инвестирует. Всё можно поменять потом. Копейки — по желанию.")
                    Field(draft.name, { draft.name = it }, "Название профиля", hint = "Например: Мой бюджет, Семья")
                }
                1 -> {
                    Muted("Карты и наличные — деньги на жизнь. Вклады, накопительные, брокерские — накопления: в «на жизнь» не входят, но растут в «Капитале».")
                    draft.accounts.forEachIndexed { i, a ->
                        CardBox {
                            Field(a.name, { a.name = it }, "Название")
                            FlowChips(AccountKind.entries.map { it to it.title }, a.kind) { k -> a.kind = k; a.inBudget = k == AccountKind.CARD || k == AccountKind.CASH }
                            SwitchRow("Деньги бюджета", "из них живём и платим", a.inBudget) { a.inBudget = it }
                            MoneyField(a.balance, { a.balance = it }, "Сколько сейчас", allowMinus = true)
                            if (!a.inBudget) RateField(a.rate, { a.rate = it }, "Доходность, % годовых")
                            if (draft.accounts.size > 1) LinkText("Убрать счёт") { draft.accounts.removeAt(i) }
                        }
                    }
                    SecondaryButton("Ещё счёт", Modifier.fillMaxWidth(), Icons.Plus) { draft.accounts += draft.newAccount() }
                }
                2 -> {
                    CardBox {
                        SwitchRow("Зарплата по окладу", "Аванс и вторая часть посчитаются сами: рабочие дни, надбавки, НДФЛ", draft.hasSalary) { draft.hasSalary = it }
                        if (draft.hasSalary) {
                            MoneyField(draft.oklad, { draft.oklad = it }, "Оклад до налога")
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                RateField(draft.rk, { draft.rk = it }, "Районный, %", Modifier.weight(1f))
                                RateField(draft.sn, { draft.sn = it }, "Северные, %", Modifier.weight(1f))
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                IntField(draft.advanceDay, { draft.advanceDay = it }, "Аванс, число", 1..31, Modifier.weight(1f))
                                IntField(draft.salaryDay, { draft.salaryDay = it }, "Зарплата, число", 1..31, Modifier.weight(1f))
                            }
                            FlowChips(budgetAccounts, draft.salaryAccount ?: draft.firstBudget()) { draft.salaryAccount = it }
                            Muted("Премии, отпуска, сменный график, повышения — потом в «Ещё → Доходы».", size = 12)
                        }
                    }
                    FlowList("Другие доходы: подработка, аренда, пенсия. Если зарплата фиксированная — добавьте её сюда суммой.", draft.incomes, "Добавить доход",
                        { draft.newFlow(FlowKind.INCOME) }) { FlowFields(it, budgetAccounts) }
                }
                3 -> FlowList("Связь, коммунальные, аренда, страховки, подписки. Кредиты — на следующем шаге.", draft.bills, "Добавить платёж",
                    { draft.newFlow(FlowKind.BILL) }) { FlowFields(it, budgetAccounts) }
                4 -> {
                    Muted("Кредиты, ипотека, рассрочки, кредитки. Долг и платёж — в приложении банка. Нет долгов — пропустите.")
                    draft.loans.forEachIndexed { i, l ->
                        CardBox {
                            Field(l.name, { l.name = it }, "Название")
                            MoneyField(l.balance, { l.balance = it }, "Долг сейчас")
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                RateField(l.rate, { l.rate = it }, "Ставка", Modifier.weight(1f))
                                IntField(l.day, { l.day = it }, "День платежа", 1..31, Modifier.weight(1f))
                            }
                            MoneyField(l.payment, { l.payment = it }, "Платёж в месяц")
                            FlowChips(budgetAccounts, l.account) { l.account = it }
                            SwitchRow("В очереди досрочки", "Гасить досрочно; очередь — по ставке, сверху самая дорогая", l.inStrategy) { l.inStrategy = it }
                            LinkText("Убрать") { draft.loans.removeAt(i) }
                        }
                    }
                    SecondaryButton("Добавить кредит", Modifier.fillMaxWidth(), Icons.Plus) { draft.loans += draft.newLoan() }
                }
                5 -> {
                    if (draft.loans.any { it.inStrategy }) CardBox {
                        SwitchRow("Гасить досрочно", "Снежный ком: каждый месяц сумма на первый кредит очереди, закрытые платежи добавляются", draft.prepay) { draft.prepay = it }
                        if (draft.prepay) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            MoneyField(draft.prepayAmount, { draft.prepayAmount = it }, "Сумма в месяц", Modifier.weight(1.4f))
                            IntField(draft.prepayDay, { draft.prepayDay = it }, "День", 1..31, Modifier.weight(1f))
                        }
                    }
                    CardBox {
                        Title("Накопления")
                        FlowChips(SaveMode.entries.map { it to it.title }, draft.saveMode) { draft.saveMode = it }
                        Muted(
                            when (draft.saveMode) {
                                SaveMode.AFTER_DEBTS -> "Пока есть кредиты — всё на них; закрылись — их платежи идут в накопления."
                                SaveMode.PCT_FREE -> "20% свободных денег — в накопления; процент меняется в «Капитале»."
                                SaveMode.PCT_INCOME -> "Процент дохода — задайте в «Капитале → Как откладывать»."
                                SaveMode.FIXED -> "Сумма в месяц — задайте в «Капитале → Как откладывать»."
                                SaveMode.NONE -> "Всё свободное — на жизнь."
                            },
                            size = 12,
                        )
                    }
                }
                else -> {
                    Field(draft.periods, { draft.periods = it }, "Периоды начинаются", hint = "Дни через запятую, обычно — дни выплат",
                        error = if (draft.policy() == null) "Дни от 2 до 28 через запятую" else null)
                    val current = draft.policy()?.let { Periods.containing(today, it) }
                    if (current != null) {
                        Title("Сейчас идёт период ${current.start.day}–${current.end.dayMonth()}")
                        MoneyField(draft.spent, { draft.spent = it }, "Уже потрачено на жизнь с ${current.start.dayMonth()}",
                            hint = "Примерно. Без обязательных платежей и кредитов")
                    }
                    Muted("Дальше остатки можно сверять с банком в любой момент: «+» → Остатки.", size = 12)
                }
            }
            Spacer(Modifier.height(8.dp))
        }
        Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).imePadding().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (step > 0) SecondaryButton("Назад", Modifier.weight(1f)) { draft.step = step - 1 }
            PrimaryButton(if (step == last) "Готово" else "Далее", Modifier.weight(1f), enabled = valid) {
                if (step < last) draft.step = step + 1
                else {
                    val budget = try {
                        draft.build(model.newId("b"), model.now())
                    } catch (e: IllegalArgumentException) {
                        model.say(e.message ?: "Проверьте поля")
                        null
                    }
                    if (budget != null && model.execute(Commands.CreateBudget(budget), announce = false)) {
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
private fun <T> FlowList(intro: String, items: MutableList<T>, addLabel: String, create: () -> T, fields: @Composable (T) -> Unit) {
    Muted(intro)
    items.forEachIndexed { i, item ->
        CardBox {
            fields(item)
            LinkText("Убрать") { items.removeAt(i) }
        }
    }
    SecondaryButton(addLabel, Modifier.fillMaxWidth(), Icons.Plus) { items += create() }
}

@Composable
private fun FlowFields(f: SetupFlow, accounts: List<Pair<String, String>>) {
    Field(f.name, { f.name = it }, "Название")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        MoneyField(f.amount, { f.amount = it }, "Сумма", Modifier.weight(1.4f))
        IntField(f.day, { f.day = it }, "Число", 1..31, Modifier.weight(1f))
    }
    FlowChips(accounts, f.account) { f.account = it }
    if (f.kind == FlowKind.INCOME) Muted("Сумма плавает? Потом задайте минимум и максимум в «Ещё → Доходы».", size = 12, color = pal.muted)
}
