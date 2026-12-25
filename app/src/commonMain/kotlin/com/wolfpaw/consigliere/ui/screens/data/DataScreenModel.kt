package com.wolfpaw.consigliere.ui.screens.data

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.finance.FinanceCalendarLoanKind
import com.wolfpaw.consigliere.core.finance.FinanceLoanSummary
import com.wolfpaw.consigliere.core.finance.FinanceSnapshot
import com.wolfpaw.consigliere.core.finance.FinanceWithholdingLine
import com.wolfpaw.consigliere.core.model.AccountId
import com.wolfpaw.consigliere.core.model.Job
import com.wolfpaw.consigliere.core.model.LoanId

/** Числа строки кредитной карты: долг на дату снимка и доступный остаток лимита. */
data class DataCardNumbers(val debt: Kop, val available: Kop)

/**
 * Готовые числа карточек «Данных» из одного [FinanceSnapshot]: остатки кредитов, долг и
 * доступный лимит карт, свои деньги счетов, удержания и горизонт серий. Экран не создаёт
 * второй расчёт и не читает старый движок.
 *
 * [withholdings] это все строки снимка: месяц выбирает карточка по дате выплаты.
 * [horizon] это последний день расчётного горизонта снимка, null у пустого снимка.
 */
data class DataScreenModel(
    val loans: Map<LoanId, Kop> = emptyMap(),
    val loanPayments: Map<LoanId, Kop> = emptyMap(),
    val cards: Map<AccountId, DataCardNumbers> = emptyMap(),
    val accounts: Map<AccountId, Kop> = emptyMap(),
    val withholdings: List<FinanceWithholdingLine> = emptyList(),
    val horizon: Date? = null,
) {
    fun loanBalance(id: LoanId): Kop? = loans[id]
    fun loanPayment(id: LoanId): Kop? = loanPayments[id]
    fun cardNumbers(id: AccountId): DataCardNumbers? = cards[id]
    fun accountOwn(id: AccountId): Kop? = accounts[id]
}

/**
 * Платёж кредита в месяц из снимка. У аннуитета это договорный платёж на дату расчёта
 * (`FinanceLoanSummary.payment`); у дифференцированного договорного платежа нет, поэтому
 * берётся первая строка его графика в снимке (ближайший месяц, он же самый большой из
 * оставшихся), а после закрытия кредита платить нечего: 0.
 *
 * Раньше карточка «Кредиты» считала это число старым `monthlyPaymentAt` по полю баланса
 * из профиля, и оно могло разойтись с графиком снимка.
 */
internal fun loanMonthlyPayment(snapshot: FinanceSnapshot, summary: FinanceLoanSummary): Kop {
    if (summary.kind != FinanceCalendarLoanKind.DIFFERENTIATED) return summary.payment
    val first = snapshot.loanSchedule.firstOrNull { it.loanId == summary.id } ?: return Kop(0)
    return first.payment
}

/**
 * Почасовая ли работа на дату: последняя запись графика не позже даты, до первой действует
 * первая, а без истории график из полей работы. Правило то же, что у `Job.scheduleOn`,
 * но без старого `core.payroll`: «Данные» читают модель профиля напрямую.
 */
fun jobHourlyOn(job: Job, date: Date): Boolean {
    val log = job.scheduleHistory
    val schedule = log.lastOrNull { it.from <= date } ?: log.firstOrNull()
    return schedule?.hourly ?: job.hourly
}

/**
 * Собрать числа карточек из снимка. null значит, что снимок заблокирован: тогда карточки
 * показывают причину и не подставляют ни старые числа, ни ноль.
 */
fun dataScreenModel(snapshot: FinanceSnapshot): DataScreenModel? {
    if (snapshot.blocked) return null
    return DataScreenModel(
        loans = snapshot.loans.associate { it.id to it.balanceOn },
        loanPayments = snapshot.loans.associate { it.id to loanMonthlyPayment(snapshot, it) },
        cards = snapshot.cards.associate { it.id to DataCardNumbers(it.debt, it.available) },
        accounts = snapshot.accounts.associate { it.id to it.own },
        withholdings = snapshot.withholdings,
        horizon = snapshot.months.lastOrNull()?.ym?.last,
    )
}
