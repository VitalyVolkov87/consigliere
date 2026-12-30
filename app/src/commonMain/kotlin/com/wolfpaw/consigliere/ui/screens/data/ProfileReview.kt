package com.wolfpaw.consigliere.ui.screens.data

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.finance.*
import com.wolfpaw.consigliere.core.model.Profile
import com.wolfpaw.consigliere.core.model.observationOrder
import com.wolfpaw.consigliere.ui.AppState
import com.wolfpaw.consigliere.ui.Tab
import com.wolfpaw.consigliere.ui.kit.*
import com.wolfpaw.consigliere.ui.screens.money.dateText

internal data class ReviewLink(val label: String, val hint: String, val page: Section)

internal fun issueLink(p: Profile, issue: FinanceGap): ReviewLink {
    val text = issue.detail
    if ("курс на дату" in text || "нет курса" in text.lowercase()) {
        return ReviewLink("Валюты и курсы", "Проверьте валюту счёта и курс на дату расчёта.", Section.CURRENCIES)
    }
    if (issue.code == FinanceGapCode.ON_ACCOUNTS_NEGATIVE) {
        return ReviewLink("Недостаточно денег", "Проверьте сумму списания и остатки своих денег на сегодня.", Section.ACCOUNTS)
    }
    fun mentions(id: String) = id.isNotBlank() && (" " + id + ":" in text || " " + id + " " in text ||
        text.endsWith(" " + id) || ":" + id + ":" in text)
    if (issue.code == FinanceGapCode.BILL_OUT_OF_SLICE) {
        p.bills.firstOrNull { mentions(it.id.v) }?.let {
            return ReviewLink(it.name, "Проверьте сумму, даты и счёт платежа.", Section.Payment(it.id.v))
        }
    }
    if (issue.code == FinanceGapCode.INCOME_OUT_OF_SLICE) {
        p.incomes.firstOrNull { mentions(it.id.v) }?.let {
            return ReviewLink(it.name, "Проверьте даты и счёт зачисления.", Section.Income(it.id.v))
        }
    }
    p.loans.firstOrNull { mentions(it.id.v) }?.let {
        return ReviewLink(it.name, "Проверьте счёт списания, сумму и даты договора.", Section.Loan(it.id.v))
    }
    p.jobs.firstOrNull { mentions(it.id.v) }?.let {
        return ReviewLink(it.name, "Проверьте даты выплат и условия работы.", Section.Job(it.id.v))
    }
    val observation = p.observations.find { mentions(it.id.v) }
    p.accounts.firstOrNull { mentions(it.id.v) || it.id == observation?.account }?.let {
        val hint = when {
            observation != null -> "Проверьте сверку за " + dateText(observation.date) + "."
            "валюта" in text -> "Для расчёта в рублях проверьте валюту и курс."
            issue.code == FinanceGapCode.CREDIT_CARD_OUT_OF_SLICE -> "Проверьте долг, лимит и условия карты."
            else -> "Проверьте остаток и дату открытия счёта."
        }
        return ReviewLink(it.name,hint, Section.Account(it.id.v))
    }
    return when (issue.code) {
        FinanceGapCode.OPENING_UNKNOWN, FinanceGapCode.OBSERVATION_OUT_OF_SLICE,
        FinanceGapCode.ACCOUNT_OUT_OF_SLICE ->
            ReviewLink("Остатки на счетах","Для расчёта нужны остатки на начало периода.",Section.ACCOUNTS)
        FinanceGapCode.CREDIT_CARD_OUT_OF_SLICE -> ReviewLink("Кредитные карты","Проверьте долг и лимиты.",Section.CARDS)
        FinanceGapCode.JOB_OUT_OF_SLICE, FinanceGapCode.PAYSLIP_FACT_OUT_OF_SLICE ->
            ReviewLink("Зарплата","Проверьте выплаты и расчётные листки.",Section.JOBS)
        FinanceGapCode.LOAN_OUT_OF_SLICE -> ReviewLink("Кредиты","Проверьте условия и счета списания.",Section.LOANS)
        FinanceGapCode.INCOME_OUT_OF_SLICE -> ReviewLink("Доходы","Проверьте даты и счета зачисления.",Section.INCOMES)
        FinanceGapCode.BILL_OUT_OF_SLICE, FinanceGapCode.SERIES_OUT_OF_SLICE ->
            ReviewLink("Платежи","Проверьте суммы и счета списания.",Section.SCHEDULE)
        FinanceGapCode.OPERATION_OUT_OF_SLICE, FinanceGapCode.ONEOFF_OUT_OF_SLICE ->
            ReviewLink("Операции", "Проверьте сумму, дату и счета операции.", Section.ACCOUNTS)
        else -> ReviewLink("Настройки расчёта",
            if ("startDate" in text) "Начало плана позже сегодняшнего дня. Измените дату начала."
            else "Проверьте даты и параметры плана.",Section.SETTINGS)
    }
}

@Composable
internal fun ProfileReview(state: AppState, snapshot: FinanceSnapshot?, month: YearMonth = state.asOf.ym) {
    val p = state.profile
    var details by remember { mutableStateOf(false) }
    fun open(page: Section) { state.dataSection = page; state.tab = Tab.DATA }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(Kit.ScreenPad)
        .testTag("profile-review"), verticalArrangement = Arrangement.spacedBy(Kit.BlockGap)) {
        if (p == null) {
            KitTitle("Начало работы")
            KitLabel("Укажите остаток, доходы и ближайшие платежи. Ежедневные покупки можно не записывать.")
            KitButton("Настроить", fullWidth = true) { state.openWizard() }
            return@Column
        }
        val issues = snapshot?.gaps.orEmpty().filter { it.blocking }
        if (issues.isEmpty()) {
            KitTitle("Месяц вне плана")
            KitLabel("Для " + month.m + "." + month.y + " нет прогноза.")
            KitButton("Сегодня", fullWidth = true) { state.monthShift = 0; state.moneyPart = null; state.tab = Tab.MONEY }
        } else {
            KitTitle("Проверить данные")
            KitLabel("Профиль «" + state.profileName + "» открыт. Пока не удаётся определить свободную сумму.")
            val conflicts = remember(p.facts) { p.loanCorrectionConflicts() }
            val remaining = issues.filterNot { gap -> conflicts.any { gap.detail.startsWith(it.description(p) + ".") } }
            for (conflict in conflicts) {
                var choice by remember(conflict) { mutableStateOf<com.wolfpaw.consigliere.core.model.Fact?>(null) }
                var error by remember(conflict) { mutableStateOf<String?>(null) }
                KitCard {
                    KitTitle(conflict.description(p))
                    KitLabel("У одного взноса разные поправки. Сравните с выпиской и выберите, какую оставить. Второго списания не будет.")
                    for (item in conflict.choices) {
                        val whenPaid = dateText(item.movedTo ?: item.date)
                        val value = com.wolfpaw.consigliere.ui.screens.money.rubAmount(
                            com.wolfpaw.consigliere.core.Kop(kotlin.math.abs(item.amount.v)))
                        KitRow((if (choice == item) "✓ " else "") + whenPaid + " · " + value,
                            value = "Записано " + dateText(item.recordedAt) + if (item.note.isBlank()) "" else " · " + item.note,
                            wide = true, onClick = { choice = item })
                    }
                    choice?.let { selected ->
                        KitButton("Оставить выбранную", fullWidth = true) {
                            val result = state.edit { current ->
                                current.changePayment(conflict.ref, selected.date, selected.copy(ref = conflict.ref))
                            }
                            if (result is com.wolfpaw.consigliere.data.SaveOutcome.Failed) error = result.message
                        }
                    }
                    error?.let { KitLabel(it, color = Kit.Danger) }
                }
            }
            if (remaining.isNotEmpty()) KitCard {
                for (link in remaining.map { issueLink(p,it) }.distinct()) {
                    KitRow(link.label, value = link.hint, wide = true, onClick = { open(link.page) })
                }
                KitRow("Подробности", expanded = details, onClick = { details = !details })
                if (details) remaining.map { it.detail }.distinct().forEach { KitLabel(it) }
            }
        }
        KitCard {
            KitTitle("Последние остатки")
            KitLabel("Сохранённые значения без прогноза. Нажмите на счёт для правки.")
            for (a in p.accounts) {
                val last = p.observations.filter { it.account == a.id && it.date <= state.asOf }.maxWithOrNull(observationOrder)
                val value = last?.balance ?: a.balance
                val debt = last?.debt ?: a.debt
                val dated = last?.let { dateText(it.date) } ?: "из профиля"
                KitRow(a.name + " · " + dated, value = if (debt.v > 0) "долг " + amountInCurrency(debt, a.currency)
                    else amountInCurrency(value, a.currency), wide = true, onClick = { open(Section.Account(a.id.v)) })
            }
        }
        KitCard {
            KitRow("Кредиты", onClick = { open(Section.LOANS) })
            KitRow("Копии и импорт", onClick = { open(Section.PROFILES) })
            KitRow("Все данные", onClick = { open(Section.SETTINGS) })
        }
    }
}
