package com.wolfpaw.consigliere.ui.screens.data

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.finance.FinanceSalaryPaymentKind
import com.wolfpaw.consigliere.core.finance.FinanceSnapshot
import com.wolfpaw.consigliere.core.model.LoanId
import com.wolfpaw.consigliere.core.model.Profile
import com.wolfpaw.consigliere.core.time.ProductionCalendar

/**
 * Производственный календарь профиля с его правками рабочих и нерабочих дней.
 *
 * Тот же календарь, по которому считает чистое ядро: поставленный календарь России плюс
 * [Profile.calendarEdits]. Экран календаря только показывает и правит дни, деньги он не считает.
 */
fun profileWorkCalendar(profile: Profile): ProductionCalendar =
    profile.calendarEdits.fold(ProductionCalendar.russia()) { cal, edit ->
        cal.withEdit(edit.date, edit.working)
    }

/** Строка периода месяца для листа «Периоды»: границы и назначенная сумма. */
data class PeriodSheetRow(val start: Date, val end: Date, val allotted: Kop)

/**
 * Части месяца из снимка и дни выплат этого месяца. [paydays] это числа месяца, в которые
 * приходят аванс или зарплата: по ним лист помечает дни выплат точкой.
 */
data class PeriodsSheetModel(val ym: YearMonth, val parts: List<PeriodSheetRow>, val paydays: Set<Int>)

/**
 * Лист «Периоды месяца» из одного снимка. null значит: снимок заблокирован или этого месяца
 * в расчётном горизонте нет. Тогда лист говорит об этом словами, а не показывает старые числа.
 */
fun periodsSheetModel(snapshot: FinanceSnapshot, month: YearMonth): PeriodsSheetModel? {
    if (snapshot.blocked) return null
    val m = snapshot.months.firstOrNull { it.ym == month } ?: return null
    val paydays = snapshot.salaryPayments
        .filter {
            it.date.ym == month &&
                (it.kind == FinanceSalaryPaymentKind.ADVANCE || it.kind == FinanceSalaryPaymentKind.SALARY)
        }
        .mapTo(HashSet()) { it.date.d }
    return PeriodsSheetModel(
        ym = month,
        parts = m.parts.map { PeriodSheetRow(it.start, it.end, it.allotted) },
        paydays = paydays,
    )
}

/** Числа кредита из снимка: остаток тела на дату расчёта и действующий договорный платёж. */
data class LoanSheetNumbers(
    val balanceOn: Kop, val payment: Kop, val closedOn: YearMonth? = null,
    val dates: List<Date> = emptyList(), val early: Kop = Kop(0),
)

/**
 * Список кредитов из снимка: сколько кредитов ещё открыто, их общий платёж в месяц и числа
 * каждого кредита. Открытым считается кредит с остатком больше нуля на дату расчёта:
 * полностью погашенный кредит платёж в месяц не добавляет.
 */
data class LoansSheetModel(
    val openCount: Int,
    val monthly: Kop,
    val numbers: Map<LoanId, LoanSheetNumbers>,
    val paidInMonth: Kop = monthly,
) {
    fun numbersOf(id: LoanId): LoanSheetNumbers? = numbers[id]
}

/**
 * Лист «Кредиты» из одного снимка. null значит: снимок заблокирован, и числа не показываются.
 */
fun loansSheetModel(snapshot: FinanceSnapshot): LoansSheetModel? {
    if (snapshot.blocked) return null
    val open = snapshot.loans.filter { it.balanceOn.v > 0L }
    return LoansSheetModel(
        openCount = open.size,
        monthly = Kop(open.sumOf { loanMonthlyPayment(snapshot, it).v }),
        paidInMonth = snapshot.months.firstOrNull()?.row?.flows?.loans ?: Kop(0),
        numbers = snapshot.loans.associate { loan ->
            val item = snapshot.months.firstOrNull()?.journal?.loans?.firstOrNull { it.id == loan.id }
            loan.id to LoanSheetNumbers(loan.balanceOn, item?.payment ?: Kop(0), loan.closedOn,
                item?.debits.orEmpty().filter { !it.early && it.amount.v > 0 }.map { it.date },
                item?.early ?: Kop(0))
        },
    )
}
