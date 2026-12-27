package com.wolfpaw.consigliere.core.finance

import com.wolfpaw.consigliere.core.*
import com.wolfpaw.consigliere.core.model.LoanId

/** Одна дата исполнения. Сумма списания и погашение тела различаются на проценты. */
data class LoanDebit(val date: Date, val amount: Kop, val reduction: Kop, val early: Boolean)

internal fun loanBalanceAt(rows: List<FinanceLoanScheduleRow>, day: Date): Kop? {
    val first = rows.firstOrNull() ?: return null
    var balance = first.opening.v
    for (r in rows) {
        if (r.debits.isEmpty()) {
            if (r.date <= day) balance += r.closing.v - r.opening.v
        } else for (d in r.debits) if (d.date <= day) balance -= d.reduction.v
    }
    return Kop(balance.coerceAtLeast(0L))
}

fun FinanceSnapshot.loanBalanceAt(id: LoanId, day: Date): Kop? {
    if (blocked) return null
    val summary = loans.firstOrNull { it.id == id } ?: return null
    if (day == asOf) return summary.balanceOn
    if (summary.startsOn?.let { it > day } == true) return Kop(0)
    if (day.ym < asOf.ym || day.ym > (months.lastOrNull()?.ym ?: return null)) return null
    return loanBalanceAt(loanSchedule.filter { it.loanId == id }, day) ?: summary.balanceOn
}

/** Договорный месяц нужен для ставок. Для денег и долга важна дата исполнения.
 * В одном месяце возможны два списания по одному кредиту, а в другом ни одного. */
internal fun journalLoans(projection: FinanceProfileProjection, start: YearMonth): Map<YearMonth, List<JournalLoan>> {
    val result = mutableMapOf<YearMonth, MutableList<JournalLoan>>()
    val schedule = projection.loanSchedule.groupBy { it.loanId }
    for (loan in projection.loans) {
        val rows = schedule[loan.id].orEmpty()
        if (rows.isEmpty()) continue
        val debits = rows.flatMap { it.debits }.groupBy { it.date.ym }
        val end = rows.maxOf { it.lastMonth }
        var balance = rows.first().opening
        var ym = minOf(rows.first().ym, debits.keys.minOrNull() ?: rows.first().ym, loan.startsOn?.ym ?: rows.first().ym)
        while (ym <= end) {
            val events = debits[ym].orEmpty()
            val regular = Kop(events.sumOf { if (!it.early) it.amount.v else 0L })
            val early = Kop(events.sumOf { if (it.early) it.amount.v else 0L })
            val principal = Kop(events.sumOf { it.reduction.v })
            val closing = balance - principal
            if (ym >= start && (balance.v > 0L || events.isNotEmpty())) {
                result.getOrPut(ym) { mutableListOf() } += JournalLoan(loan.id, loan.name, regular,
                    regular + early - principal, early, closing, balance.v > 0 && closing.v == 0L, events.sortedBy { it.date })
            }
            balance = closing
            ym = ym.next()
        }
    }
    return result
}

/** Платёж в листке относится к месяцу начисления. Журнал относит те же деньги к дате выплаты.
 * Документ работодателя и расчёт начислений сохраняются отдельно от правки поступления. */
internal fun journalPayslips(work: FinanceProfileWork, payments: List<FinanceSalaryPayment>): List<FinancePayslip> {
    if (payments === work.payments) return work.payslips
    val original = work.payments.mapTo(hashSetOf()) { it.ref }
    val adjusted = payments.associateBy { it.ref }
    return work.payslips.map { slip ->
        slip.copy(pays = slip.pays.mapNotNull { pay ->
            val ref = if (pay.kind == FinanceSalaryPaymentKind.ADVANCE)
                FinanceCalendarPay.advanceRef(slip.jobId, slip.ym)
            else FinanceCalendarPay.salaryRef(slip.jobId, slip.ym)
            if (ref !in original) pay else adjusted[ref]?.let { pay.copy(date = it.date, amount = it.amount) }
        })
    }
}

/** График исполнения для таблиц и диаграмм. Не меняет договорный график в loanSchedule. */
fun FinanceSnapshot.loanExecution(): List<FinanceLoanScheduleRow> {
    val contracts = loanSchedule.associateBy { it.loanId to it.ym }
    return months.flatMap { month ->
        month.journal.loans.map { loan ->
            val original = contracts[loan.id to month.ym]
            val adjustment = loan.payment + loan.early - loan.interest
            val regular = loan.debits.filterNot { it.early }
            FinanceLoanScheduleRow(ym = month.ym, loanId = loan.id,
                date = regular.lastOrNull()?.date ?: loan.debits.lastOrNull()?.date ?: month.ym.last,
                opening = loan.closing + adjustment, interest = loan.interest, payment = loan.payment,
                principal = Kop(regular.sumOf { it.reduction.v }.coerceAtLeast(0L)), prepaid = loan.early,
                closing = loan.closing, closed = loan.closed, uncovered = original?.uncovered ?: Kop(0),
                queueLeft = original?.queueLeft.orEmpty(), debits = loan.debits)
        }
    }
}
