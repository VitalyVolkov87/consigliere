package com.wolfpaw.consigliere.core.finance

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.model.Loan
import com.wolfpaw.consigliere.core.model.PaymentKind
import com.wolfpaw.consigliere.core.model.PrepayEffect

/**
 * Предпросмотр одного кредита по чистому графику [FinanceCalendarDebt], без старого `core.debt`.
 *
 * Нужен мастеру и карточке кредита: там кредит ещё не записан в профиль, но его остаток и платежи
 * надо показать теми же числами, что потом даст план. Правила берутся те же, что у [profileLoans]:
 * вид платежа, день, срок, история ставок и платежа и свой день/схема досрочки. Досрочек и
 * счетов у такого кредита нет, поэтому в график идёт только регулярный платёж.
 */
private fun financeLoanRule(loan: Loan): FinanceCalendarLoan = FinanceCalendarLoan(
    id = loan.id.v,
    balance = loan.balance,
    rateBp = loan.rateBp.v,
    payment = loan.payment,
    day = loan.day,
    termMonths = loan.termMonths,
    kind = when (loan.kind) {
        PaymentKind.ANNUITY -> FinanceCalendarLoanKind.ANNUITY
        PaymentKind.DIFFERENTIATED -> FinanceCalendarLoanKind.DIFFERENTIATED
    },
    startsOn = loan.startsOn,
    rates = loan.terms.sortedBy { it.from }.map { FinanceCalendarRateTerm(it.from, it.rateBp.v) },
    payments = loan.terms.sortedBy { it.from }.map { FinanceCalendarPaymentTerm(it.from, it.payment) },
    prepayMinimum = loan.prepayMinimum,
    prepayDay = loan.prepayDay,
    prepayEffect = when (loan.prepayEffect) {
        null -> null
        PrepayEffect.TERM -> FinanceCalendarPrepayEffect.TERM
        PrepayEffect.PAYMENT -> FinanceCalendarPrepayEffect.PAYMENT
    },
)

/**
 * Кредит, согласованный с началом плана [planStart]: если он выдан раньше первого месяца плана,
 * остаток на начало плана считается по чистому графику от даты выдачи [issuedOn], а сам кредит
 * начинает действовать с начала плана (без [Loan.startsOn]). Выдан в месяце плана или позже
 * открывается датой выдачи: платежи идут строго после неё, как у [Loan.startsOn].
 */
fun financeLoanSettled(loan: Loan, issuedOn: Date, planStart: YearMonth): Loan {
    val asIssued = loan.copy(startsOn = issuedOn, closedOn = null)
    if (issuedOn.ym >= planStart) return asIssued
    val months = (planStart.y - issuedOn.y) * 12 + (planStart.m - issuedOn.m)
    val run = FinanceCalendarDebt.run(listOf(financeLoanRule(asIssued)), issuedOn.ym, months)
    val closing = run.rows.lastOrNull()?.closing ?: loan.balance
    return asIssued.copy(balance = closing, startsOn = null)
}

/**
 * Помесячные платежи одного кредита с месяца [from] на [months] месяцев по чистому графику,
 * без досрочки. В списке ровно [months] значений: месяц без платежа даёт ноль. Это тот же
 * график, что у плана, поэтому первый и последний платёж дифференцированного кредита считаются здесь.
 */
fun financeLoanPayments(loan: Loan, from: YearMonth, months: Int): List<Kop> {
    require(months >= 1) { "горизонт должен быть не меньше месяца: $months" }
    val run = FinanceCalendarDebt.run(listOf(financeLoanRule(loan)), from, months)
    val byMonth = run.rows.associate { it.ym to it.payment }
    val out = ArrayList<Kop>(months)
    var ym = from
    repeat(months) {
        out += byMonth[ym] ?: Kop(0)
        ym = ym.next()
    }
    return out
}
