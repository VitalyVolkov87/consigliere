package com.wolfpaw.consigliere.ui.screens.money

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.finance.FinancePayslip
import com.wolfpaw.consigliere.core.finance.FinanceSalaryPaymentKind

/** Какая выплата листка: вторая (зарплата) или первая (аванс). */
internal enum class PayslipPayKind { SALARY, ADVANCE }

/** Выплата листка: вид, дата и сумма на руки. */
internal data class PayslipPay(val kind: PayslipPayKind, val date: Date, val amount: Kop)

/**
 * Выплаты листка в порядке дат (слова владельца 05.12, `B-317`).
 *
 * Владелец увидел листок за декабрь, где «Аванс 25.12» стоял раньше «Зарплата 10.12», и прочитал
 * это как «листок сформирован на 25 декабря». Порядок строк это порядок денег: сначала то, что
 * приходит раньше. Аванс 5-го и зарплата 10-го стоят наоборот, и это тоже верно: сортировка по дате,
 * а не по названию выплаты.
 *
 * Выплаты приходят из того же [FinancePayslip], который ядро собрало из расчётного листка:
 * даты, начисления и суммы на руки не пересчитываются на экране.
 */
internal fun payslipPaysOf(slip: FinancePayslip): List<PayslipPay> = slip.pays.map { pay ->
    val kind = if (pay.kind == FinanceSalaryPaymentKind.SALARY) PayslipPayKind.SALARY else PayslipPayKind.ADVANCE
    PayslipPay(kind, pay.date, pay.amount)
}.sortedBy { it.date }

/** Подпись выплаты для экрана: «Зарплата 10.12» или «Аванс 25.12». */
internal fun PayslipPay.title(salaryWord: String = "Зарплата"): String =
    (if (kind == PayslipPayKind.SALARY) salaryWord else "Аванс") + " " + payDayText(date)

/** День выплаты без года: «10.12». Год лишний, листок всегда про свой месяц. */
internal fun payDayText(d: Date): String =
    d.d.toString().padStart(2, '0') + "." + d.m.toString().padStart(2, '0')
