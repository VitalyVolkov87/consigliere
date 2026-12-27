package com.wolfpaw.consigliere.ui.screens.data

import androidx.compose.runtime.*
import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.finance.FinanceSnapshot
import com.wolfpaw.consigliere.core.model.Account
import com.wolfpaw.consigliere.core.model.CardStatement
import com.wolfpaw.consigliere.core.model.Profile
import com.wolfpaw.consigliere.ui.kit.*
import com.wolfpaw.consigliere.ui.screens.money.OpCalendar
import com.wolfpaw.consigliere.ui.screens.money.dateText
import com.wolfpaw.consigliere.ui.screens.money.parseRubText

internal class StatementEditor(val today: Date, account: Account?, private val snapshot: FinanceSnapshot?) {
    private val saved = account?.card?.statements.orEmpty()
    val current = saved.filter { it.due >= today }.minByOrNull { it.due }
    private val plan = snapshot?.cards?.find { it.id == account?.id }?.nextMinimum
    private val initial = current?.let {
        if (plan?.bank == true && plan.date == it.due) rubText(com.wolfpaw.consigliere.core.Kop((plan.requested.v - plan.credited.v).coerceAtLeast(0L)))
        else rubText(it.remaining)
    }.orEmpty()
    var amount by mutableStateOf(initial)
    var due by mutableStateOf(current?.due ?: plan?.date)
    var submitted by mutableStateOf(false)
    var calendar by mutableStateOf(false)
    var touched by mutableStateOf(false)
    val changed get() = touched || amount != initial || due != (current?.due ?: plan?.date)
    val error: String? get() = when {
        submitted && current == null && amount.isBlank() -> "Введите сумму или 0."
        !changed -> null
        amount.isBlank() && current == null && due != plan?.date -> "Введите сумму из банка или выберите 0."
        amount.isBlank() -> null
        amount.contains('-') || parseRubText(amount) == null -> "Введите сумму от нуля, с копейками через запятую."
        due == null || requireNotNull(due) < today -> "Выберите срок платежа, начиная с сегодняшнего дня."
        saved.any { it != current && it.due.ym == due?.ym } -> "На этот месяц уже есть выписка."
        else -> null
    }
    fun entries(account: Account?): List<CardStatement> {
        if (!changed) return saved
        val rest = saved.filterNot { it == current }
        if (amount.isBlank()) return rest
        val included = snapshot?.cardPayments.orEmpty()
            .filter { it.cardId == account?.id && !it.automatic && it.date == today }.map { it.ref }
        return rest + CardStatement(today, requireNotNull(due), requireNotNull(parseRubText(amount)), included)
    }
    fun update(p: Profile, a: Account): Profile {
        if (!changed) return p
        val changedMonths = listOfNotNull(current?.due?.ym, due?.ym)
        return p.copy(accounts = p.accounts.map { if (it.id == a.id) a else it },
            facts = p.facts.filterNot { it.ref.startsWith("cardmin:" + a.id.v + ":") &&
                it.date.ym in changedMonths && (it.movedTo ?: it.date) >= today })
    }
}

@Composable
internal fun StatementFields(edit: StatementEditor) {
    KitField("Осталось внести по данным банка", edit.amount, { edit.amount = it; edit.touched = true },
        numeric = true, unit = "₽", placeholder = "Сумма из банка", tag = "statement-amount")
    KitRow("Внести до", value = edit.due?.let { dateText(it) } ?: "Выбрать дату", onClick = { edit.calendar = true })
    KitLabel("Укажите обязательный минимум с учётом уже внесённых денег. Если банк ничего не требует, введите 0. Для сохранения льготы может понадобиться больше.")
    if (edit.current != null) {
        KitRow("Убрать выписку", onClick = { edit.amount = ""; edit.touched = true })
        if (edit.amount.isBlank()) KitLabel("После сохранения снова действуют условия прогноза.", color = Kit.Warn)
    }
    if (edit.changed && edit.amount.isNotBlank()) KitLabel("Выписка заменит прогноз и правку планового минимума за этот месяц. Переводы сохранятся.")
    edit.error?.let { KitLabel(it, color = Kit.Danger) }
}

@Composable
internal fun StatementCalendar(edit: StatementEditor) {
    OpCalendar(asOf = edit.today, selected = edit.due ?: edit.today, ops = emptyList(),
        onPick = { edit.due = it; edit.calendar = false }, onClose = { edit.calendar = false },
        title = "Срок платежа", futureHint = "Выберите последний день для пополнения по выписке.")
}
