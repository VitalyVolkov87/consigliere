package com.wolfpaw.consigliere.ui.screens.data

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.model.Account
import com.wolfpaw.consigliere.core.model.Bill
import com.wolfpaw.consigliere.core.model.BillId
import com.wolfpaw.consigliere.core.model.BillTerms
import com.wolfpaw.consigliere.core.model.NewIds
import com.wolfpaw.consigliere.core.model.accountsInDisplayOrder
import com.wolfpaw.consigliere.data.SaveOutcome
import com.wolfpaw.consigliere.ui.AppState
import com.wolfpaw.consigliere.ui.canPayBills
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitButton
import com.wolfpaw.consigliere.ui.kit.KitChip
import com.wolfpaw.consigliere.ui.kit.KitChipFlow
import com.wolfpaw.consigliere.ui.kit.KitConfirm
import com.wolfpaw.consigliere.ui.kit.KitField
import com.wolfpaw.consigliere.ui.kit.KitLabel
import com.wolfpaw.consigliere.ui.kit.rubText
import com.wolfpaw.consigliere.ui.screens.money.ExplainSheet
import com.wolfpaw.consigliere.ui.screens.money.dateText
import com.wolfpaw.consigliere.ui.screens.money.parseDateText
import com.wolfpaw.consigliere.ui.screens.money.parseRubText

internal fun Bill.withPaymentAmount(on: Date, value: Kop): Bill =
    if (value == amountOn(on)) this else copy(
        terms = (terms.filterNot { it.from == on } + BillTerms(on, value)).sortedBy { it.from },
    )

internal fun paymentProblem(
    name: String, amount: String, day: Int?, every: Int?, first: YearMonth?, last: YearMonth?,
): String? = when {
    name.isBlank() -> "Введите название платежа."
    amount.any { !it.isDigit() && !it.isWhitespace() && it !in ",." } ||
        amount.count { it == ',' || it == '.' } > 1 || (parseRubText(amount)?.v ?: 0L) <= 0L ->
        "Укажите сумму больше нуля."
    day !in 1..31 -> "День платежа от 1 до 31."
    every == null || every < 1 -> "Интервал в месяцах должен быть больше нуля."
    first != null && last != null && last < first -> "Последний месяц раньше первого."
    else -> null
}

private fun YearMonth.paymentMonth() = m.toString().padStart(2, '0') + "." + y

@Composable
internal fun BillEditor(state: AppState, old: Bill?, close: () -> Unit) {
    val profile = state.profile ?: return
    val today = state.asOf
    val accounts = profile.accountsInDisplayOrder().filter {
        it.canPayBills()
    }
    var name by remember { mutableStateOf(old?.name.orEmpty()) }
    var amount by remember { mutableStateOf(old?.amountOn(today)?.let { rubText(it) }.orEmpty()) }
    var effective by remember { mutableStateOf(dateText(today)) }
    var day by remember { mutableStateOf((old?.day ?: today.d).toString()) }
    var every by remember { mutableStateOf((old?.every ?: 1).toString()) }
    var first by remember { mutableStateOf(if (old == null) today.ym.paymentMonth() else old.from?.paymentMonth().orEmpty()) }
    var last by remember { mutableStateOf(old?.until?.paymentMonth().orEmpty()) }
    var account by remember { mutableStateOf(old?.account) }
    var error by remember { mutableStateOf<String?>(null) }
    var remove by remember { mutableStateOf(false) }

    fun save() {
        val start = parseIndexMonth(first)
        val end = parseIndexMonth(last)
        val number = day.trim().toIntOrNull()
        val interval = every.trim().toIntOrNull()
        val problem = paymentProblem(name, amount, number, interval, start, end)
        if (problem != null) { error = problem; return }
        if ((first.isNotBlank() && start == null) || (last.isNotBlank() && end == null) ||
            (start == null && (old == null || old.from != null || interval != old.every))) {
            error = "Проверьте месяцы. Используйте формат 12.2026."
            return
        }
        if (account != null && accounts.none { it.id == account }) {
            error = "Выберите рублёвый счёт для расходов или общий бюджет."
            return
        }
        val source = accounts.firstOrNull { it.id == account }
        val opened = source?.openedOn
        if (opened != null && start != null && start.day(requireNotNull(number).coerceAtMost(start.days)) < opened &&
            (old == null || account != old.account || start != old.from || number != old.day)) {
            error = "Первый платёж раньше открытия счёта. Выберите другой счёт или измените дату платежа."
            return
        }
        val sum = parseRubText(amount) ?: return
        val changed = old != null && sum != old.amountOn(today)
        val on = if (changed) parseDateText(effective) else today
        if (on == null || (changed && ((end != null && on.ym > end) || (start != null && on.ym < start)))) {
            error = "Укажите дату изменения суммы в пределах расписания."
            return
        }
        val result = state.edit { p ->
            val base = old ?: Bill(BillId(NewIds.next("bill")), name.trim(), sum, requireNotNull(number))
            val bill = base.copy(name = name.trim(), day = requireNotNull(number), every = requireNotNull(interval),
                from = start, until = end, account = account)
            if (old == null) p.copy(bills = p.bills + bill)
            else p.copy(bills = p.bills.map {
                if (it.id != old.id) it else if (changed) bill.withPaymentAmount(on, sum) else bill
            })
        }
        if (result is SaveOutcome.Failed) error = result.message else close()
    }

    ExplainSheet(if (old == null) "Новый платёж" else "Изменить платёж", close) {
        KitField("Название", name, { name = it }, tag = "bill-name")
        KitField("Сумма, ₽", amount, { amount = it }, numeric = true, tag = "bill-amount")
        if (old != null && parseRubText(amount) != old.amountOn(today)) {
            KitField("Новая сумма с даты", effective, { effective = it }, tag = "bill-effective")
        }
        old?.terms?.sortedBy { it.from }?.forEach { KitLabel(dateText(it.from) + " · " + rubText(it.amount) + " ₽") }
        KitField("День месяца", day, { day = it }, numeric = true, tag = "bill-day")
        if ((day.toIntOrNull() ?: 0) > 28) KitLabel("В коротком месяце платёж пройдёт в последний день.")
        KitField("Раз в сколько месяцев", every, { every = it }, numeric = true, tag = "bill-every")
        KitField("Первый месяц", first, { first = it }, placeholder = "ММ.ГГГГ", tag = "bill-from")
        KitField("Последний месяц", last, { last = it }, placeholder = "Бессрочно", tag = "bill-until")
        KitLabel("Откуда списывать")
        if (accounts.size < profile.accounts.size) KitLabel("Для платежей подходят рублёвые счета без кредитного лимита и отметки «Накопления».")
        KitChipFlow {
            KitChip("Общий бюджет", account == null, tag = "bill-unbound") { account = null }
            accounts.forEach { a -> KitChip(a.name, account == a.id, tag = "bill-" + a.id.v) { account = a.id } }
        }
        if (old != null) KitLabel("День и счёт меняются для всего расписания. Чтобы завершить платежи, укажите последний месяц.")
        error?.let { KitLabel(it, color = Kit.Danger) }
        KitButton("Сохранить", Modifier.fillMaxWidth().testTag("bill-save"), fullWidth = true) { save() }
        if (old != null) KitButton("Удалить платёж", danger = true) { remove = true }
    }
    if (remove && old != null) KitConfirm(
        tag = "bill-remove", title = "Удалить платёж?",
        sub = "«" + old.name + "» исчезнет из плана за все месяцы, включая прошлые.",
        confirmTag = "bill-delete-confirm", cancelTag = "bill-delete-cancel",
        onCancel = { remove = false },
        onConfirm = {
            remove = false
            val result = state.edit { p -> p.copy(bills = p.bills.filterNot { it.id == old.id }) }
            if (result is SaveOutcome.Failed) error = result.message else close()
        },
    )
}
