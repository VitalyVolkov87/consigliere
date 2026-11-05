package com.wolfpaw.consigliere.claude.app.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.wolfpaw.consigliere.claude.app.input
import com.wolfpaw.consigliere.claude.app.parseMoney
import com.wolfpaw.consigliere.claude.app.parseRate
import com.wolfpaw.consigliere.claude.app.rateInput
import com.wolfpaw.consigliere.claude.app.ui.Choice
import com.wolfpaw.consigliere.claude.app.ui.Field
import com.wolfpaw.consigliere.claude.app.ui.Muted
import com.wolfpaw.consigliere.claude.app.ui.SectionLabel
import com.wolfpaw.consigliere.claude.app.ui.SwitchRow
import com.wolfpaw.consigliere.claude.core.Account
import com.wolfpaw.consigliere.claude.core.Date
import com.wolfpaw.consigliere.claude.core.FlowKind
import com.wolfpaw.consigliere.claude.core.Loan
import com.wolfpaw.consigliere.claude.core.Money
import com.wolfpaw.consigliere.claude.core.OneOff
import com.wolfpaw.consigliere.claude.core.Recurring

/*
 * Формы ввода: состояние полей и проверка. Одни и те же формы — в первой настройке и в правке профиля.
 * Пока поле не заполнено, ошибку не показываем: человек ещё печатает.
 */

private const val MONEY_HINT = "Сумма вида 1250 или 1250,50"

private fun moneyError(text: String, required: Boolean = true, positive: Boolean = true): String? = when {
    text.isBlank() -> if (required) "" else null
    parseMoney(text) == null -> MONEY_HINT
    positive && parseMoney(text)!!.minor <= 0 -> "Больше нуля"
    else -> null
}

private fun dayError(text: String): String? = when {
    text.isBlank() -> ""
    text.toIntOrNull()?.let { it in 1..31 } != true -> "День месяца от 1 до 31"
    else -> null
}

/** Ошибка для показа: пустая строка — «не заполнено», её не показываем, но сохранять нельзя. */
private fun shown(error: String?) = error?.ifEmpty { null }

class AccountForm(account: Account?, balance: Money?) {
    var name by mutableStateOf(account?.name ?: "")
    var inBudget by mutableStateOf(account?.inBudget ?: true)
    var balance by mutableStateOf(balance?.input() ?: "")

    val valid get() = name.isNotBlank() && moneyError(balance, required = false, positive = false) == null

    fun build(id: String) = Account(id, name.trim(), inBudget)
    fun balanceValue(): Money = parseMoney(balance) ?: Money.zero()
}

@Composable
fun AccountFields(f: AccountForm, budgetToggle: Boolean, showBalance: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Field(f.name, { f.name = it }, "Название", hint = "Например: Карта, Копилка, Наличные, Вклад")
        if (showBalance) {
            Field(f.balance, { f.balance = it }, "Сколько на нём сейчас", keyboard = KeyboardType.Decimal, suffix = "₽",
                error = shown(moneyError(f.balance, required = false, positive = false)))
        }
        if (budgetToggle) {
            SwitchRow(
                "Деньги на жизнь",
                if (f.inBudget) "Счёт участвует в бюджете: с него платят и тратят" else "Накопления: в деньги на жизнь не входят",
                f.inBudget,
            ) { f.inBudget = it }
        } else {
            Muted(
                (if (f.inBudget) "Счёт бюджета." else "Счёт накоплений.") +
                    " Чтобы переложить деньги между бюджетом и накоплениями, запишите перевод.",
            )
        }
    }
}

class RecurringForm(item: Recurring?, kind: FlowKind, account: String) {
    val original = item
    var name by mutableStateOf(item?.name ?: "")
    var kind by mutableStateOf(item?.kind ?: kind)
    var amount by mutableStateOf(item?.amount?.input() ?: "")
    var day by mutableStateOf(item?.day?.toString() ?: "")
    var account by mutableStateOf(item?.account ?: account)

    val valid get() = name.isNotBlank() && moneyError(amount) == null && dayError(day) == null

    fun build(id: String) = Recurring(
        id = id, name = name.trim(), kind = kind, amount = parseMoney(amount)!!, day = day.toInt(), account = account,
        months = original?.months ?: emptySet(), from = original?.from, until = original?.until,
    )
}

@Composable
fun RecurringFields(f: RecurringForm, accounts: List<Account>, kinds: List<Pair<FlowKind, String>>? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (kinds != null) Choice(kinds, f.kind) { f.kind = it }
        Field(f.name, { f.name = it }, "Название",
            hint = when (f.kind) {
                FlowKind.INCOME -> "Например: Зарплата, Аванс"
                FlowKind.BILL -> "Например: Связь, Коммунальные, Аренда"
                FlowKind.SAVING -> "Например: В копилку на отпуск"
            })
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Field(f.amount, { f.amount = it }, "Сумма", Modifier.weight(1.4f), keyboard = KeyboardType.Decimal, suffix = "₽", error = shown(moneyError(f.amount)))
            Field(f.day, { f.day = it.filter(Char::isDigit).take(2) }, "День", Modifier.weight(1f), keyboard = KeyboardType.Number, error = shown(dayError(f.day)))
        }
        val months = f.original?.months.orEmpty()
        if (months.isNotEmpty()) Muted("Бывает не каждый месяц: ${months.sorted().joinToString()}.")
        SectionLabel(if (f.kind == FlowKind.INCOME) "На счёт" else "Со счёта")
        Choice(accounts.map { it.id to it.name }, f.account) { f.account = it }
        Muted("Если в месяце нет такого дня, операция будет в последний день месяца.")
    }
}

class LoanForm(loan: Loan?, account: String) {
    val original = loan
    var name by mutableStateOf(loan?.name ?: "")
    var balance by mutableStateOf(loan?.balance?.input() ?: "")
    var rate by mutableStateOf(loan?.annualRateBp?.let(::rateInput) ?: "")
    var payment by mutableStateOf(loan?.payment?.input() ?: "")
    var day by mutableStateOf(loan?.paymentDay?.toString() ?: "")
    var account by mutableStateOf(loan?.account ?: account)
    var inStrategy by mutableStateOf(loan?.strategyOrder != null)

    private val rateError get() = when {
        rate.isBlank() -> ""
        parseRate(rate)?.let { it in 0..100_000 } != true -> "Ставка вида 27,9"
        else -> null
    }

    val valid get() = name.isNotBlank() && moneyError(balance, positive = false) == null && rateError == null &&
        moneyError(payment) == null && dayError(day) == null

    fun build(id: String, order: Int?) = Loan(
        id = id, name = name.trim(), balance = parseMoney(balance)!!, annualRateBp = parseRate(rate)!!, payment = parseMoney(payment)!!,
        paymentDay = day.toInt(), account = account, strategyOrder = if (inStrategy) order else null,
        reduce = original?.reduce ?: com.wolfpaw.consigliere.claude.core.ReduceMode.TERM,
        from = original?.from, until = original?.until,
    )

    @Composable
    fun Fields(accounts: List<Account>) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Field(name, { name = it }, "Название", hint = "Например: Ипотека, Кредит 27,9%, Рассрочка")
            Field(balance, { balance = it }, "Долг сейчас", keyboard = KeyboardType.Decimal, suffix = "₽",
                error = shown(moneyError(balance, positive = false)), hint = "Сколько осталось вернуть — видно в приложении банка")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Field(rate, { rate = it }, "Ставка", Modifier.weight(1f), keyboard = KeyboardType.Decimal, suffix = "%", error = shown(rateError))
                Field(day, { day = it.filter(Char::isDigit).take(2) }, "День платежа", Modifier.weight(1f), keyboard = KeyboardType.Number, error = shown(dayError(day)))
            }
            Field(payment, { payment = it }, "Платёж в месяц", keyboard = KeyboardType.Decimal, suffix = "₽", error = shown(moneyError(payment)))
            SectionLabel("Со счёта")
            Choice(accounts.map { it.id to it.name }, account) { account = it }
            SwitchRow("В очереди досрочки", "Снежный ком гасит такие кредиты по очереди, начиная с самой высокой ставки", inStrategy) { inStrategy = it }
        }
    }
}

class OneOffForm(item: OneOff?, account: String, private val today: Date) {
    var name by mutableStateOf(item?.name ?: "")
    var kind by mutableStateOf(item?.kind ?: FlowKind.BILL)
    var amount by mutableStateOf(item?.amount?.input() ?: "")
    var date by mutableStateOf(item?.date?.let { "${it.day.pad()}.${it.month.pad()}.${it.year}" } ?: "")
    var account by mutableStateOf(item?.account ?: account)

    fun parsedDate(): Date? {
        val p = date.trim().split('.')
        if (p.size != 3) return null
        val (d, m, y) = p.map { it.toIntOrNull() ?: return null }
        return runCatching { Date.of(if (y < 100) 2000 + y else y, m, d) }.getOrNull()?.takeIf { it.day == d && it.month == m }
    }

    private val dateError get() = when {
        date.isBlank() -> ""
        parsedDate() == null -> "Дата вида 25.12.2026"
        else -> null
    }

    val valid get() = name.isNotBlank() && moneyError(amount) == null && dateError == null

    fun build(id: String) = OneOff(id, name.trim(), kind, parseMoney(amount)!!, parsedDate()!!, account)

    @Composable
    fun Fields(accounts: List<Account>) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Choice(listOf(FlowKind.BILL to "Расход", FlowKind.INCOME to "Доход", FlowKind.SAVING to "В накопления"), kind) { kind = it }
            Field(name, { name = it }, "Название", hint = if (kind == FlowKind.INCOME) "Например: Премия, Отпускные" else "Например: Отпуск, Ремонт, Подарки")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Field(amount, { amount = it }, "Сумма", Modifier.weight(1.2f), keyboard = KeyboardType.Decimal, suffix = "₽", error = shown(moneyError(amount)))
                Field(date, { date = it.filter { c -> c.isDigit() || c == '.' }.take(10) }, "Дата", Modifier.weight(1f),
                    keyboard = KeyboardType.Number, error = shown(dateError))
            }
            parsedDate()?.takeIf { it < today }?.let { Muted("Дата в прошлом: операция будет учтена как уже прошедшая.") }
            SectionLabel(if (kind == FlowKind.INCOME) "На счёт" else "Со счёта")
            Choice(accounts.map { it.id to it.name }, account) { account = it }
        }
    }
}

private fun Int.pad() = toString().padStart(2, '0')
