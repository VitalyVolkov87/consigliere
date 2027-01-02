package com.wolfpaw.consigliere.ui.wizard

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.model.Account
import com.wolfpaw.consigliere.core.model.PaymentKind
import com.wolfpaw.consigliere.data.draft.DraftJobKind
import com.wolfpaw.consigliere.data.draft.DraftLoanMode
import com.wolfpaw.consigliere.data.draft.WizardDraft
import com.wolfpaw.consigliere.ui.screens.money.parseBpText
import com.wolfpaw.consigliere.ui.screens.money.parseRubSumText

/** Проверяем исходный текст до подстановки значений по умолчанию в предварительном расчёте. */
internal fun WizardDraft.inputProblem(today: Date, step: WizardStep = WizardStep.RESULT, branch: Int? = null): String? {
    val all = step == WizardStep.RESULT
    fun number(text: String, range: IntRange): Boolean =
        text.isNotBlank() && (text.trim().any { !it.isDigit() } || text.trim().toIntOrNull()?.let { it in range } != true)
    fun day(text: String) = number(text, 1..31)
    fun money(text: String, minimum: Long = 0L) =
        text.isNotBlank() && parseRubSumText(text)?.let { it.v >= minimum } != true
    fun rate(text: String, max: Int = 100_000) =
        text.isNotBlank() && parseBpText(text)?.let { it.v <= max } != true
    fun date(text: String) = text.isNotBlank() && parseDateOrNull(text) == null
    if (all || step == WizardStep.ACCOUNTS) {
        if (date(startDate) || startOn(today) > today) return "Проверьте месяц начала плана. Выберите текущий или более ранний."
        accounts.forEachIndexed { index, a ->
            val label = a.name.ifBlank { "Счёт " + (index + 1) } + ". "
            if (money(a.balance, Long.MIN_VALUE)) return label + "Проверьте остаток. После запятой до двух цифр."
            a.history.firstOrNull { money(it.amount, Long.MIN_VALUE) }?.let { return label + "Проверьте остаток за " + it.ym + "." }
            if (a.kind.acceptsBalanceInterest() && rate(a.interest)) return label + "Проверьте ставку на остаток."
            if (a.kind == Account.Kind.CREDIT_CARD) {
                if (money(a.debt) || money(a.limit) || money(a.minFixed)) return label + "Проверьте долг, лимит и минимальный платёж."
                if (rate(a.rate) || rate(a.minPct, 10_000)) return label + "Проверьте ставку и процент минимального платежа."
                if (day(a.statementDay) || day(a.minDay)) return label + "День выписки и платежа от 1 до 31."
                if (number(a.grace, 0..600)) return label + "Льготный период от 0 до 600."
            }
        }
    }
    if (all || step == WizardStep.LOANS) {
        bills.forEachIndexed { index, b ->
            val label = b.name.ifBlank { "Платёж " + (index + 1) } + ". "
            if ((b.amount.isBlank() && (b.name.isNotBlank() || b.day.isNotBlank())) || money(b.amount, 1)) return label + "Введите сумму больше нуля с точностью до копейки."
            if (day(b.day)) return label + "День платежа от 1 до 31."
        }
        loans.forEachIndexed { index, l ->
            val label = l.name.ifBlank { "Кредит " + (index + 1) } + ". "
            val term = l.mode == DraftLoanMode.TERM
            val byMonths = term || l.kind == PaymentKind.DIFFERENTIATED
            if (day(l.day)) return label + "День платежа от 1 до 31."
            if (rate(l.rate)) return label + "Проверьте процентную ставку."
            if (money(if (term) l.amount else l.balance) || (!byMonths && money(l.payment, 1))) return label + "Проверьте сумму кредита и платёж."
            val principal = if (term) l.amount else l.balance
            val schedule = if (byMonths) l.termMonths else l.payment
            if (principal.isNotBlank() && schedule.isBlank()) return label + if (byMonths) "Укажите срок кредита." else "Укажите ежемесячный платёж."
            if (principal.isBlank() && schedule.isNotBlank()) return label + "Укажите сумму долга."
            if (term && date(l.issuedOn)) return label + "Проверьте дату выдачи."
            if (byMonths && number(l.termMonths, 1..600)) return label + "Срок от 1 до 600 месяцев."
        }
    }
    val sources = all || step == WizardStep.INCOMES
    if (sources || step.isBranchStep()) jobs.forEachIndexed { index, j ->
        if (!sources && branch != index) return@forEachIndexed
        val label = j.name.ifBlank { "Источник " + (index + 1) } + ". "
        if (j.kind.hasTable) {
            if (sources || step == WizardStep.SALARY || step == WizardStep.RATE) {
                if (money(if (j.kind == DraftJobKind.HOURLY) j.hourlyRate else j.salary, 1)) return label + "Проверьте оклад или ставку."
                if (date(j.startFrom)) return label + "Проверьте дату начала работы."
                if (rate(j.district) || rate(j.north)) return label + "Проверьте надбавки."
            }
            if ((sources || step == WizardStep.PAYDAYS) && (day(j.advanceDay) || day(j.salaryDay))) return label + "Дни аванса и зарплаты от 1 до 31."
        } else {
            if (sources || step == WizardStep.INCOME || step == WizardStep.PENSION) {
                if (money(j.amount, 1)) return label + "Проверьте сумму дохода."
                if (day(j.payDay)) return label + "День выплаты от 1 до 31."
            }
            if ((sources || step == WizardStep.TAX) && j.kind.incomeKind != null && rate(j.tax, 10_000)) return label + "Налог от 0 до 100%."
        }
    }
    if (sources) incomes.forEach {
        if (money(it.amount, 1) || rate(it.tax, 10_000)) return "Проверьте сумму и налог дохода «" + it.name + "»."
        it.problem()?.let { reason -> return reason }
    }
    if (sources || step == WizardStep.WITHHOLDINGS) withholdings.forEach {
        if (money(it.amount) || rate(it.share, 10_000)) return "Проверьте сумму и долю удержания."
        if (date(it.from) || date(it.until)) return "Проверьте даты удержания."
        it.problem(startOn(today))?.let { reason -> return reason }
    }
    return null
}
