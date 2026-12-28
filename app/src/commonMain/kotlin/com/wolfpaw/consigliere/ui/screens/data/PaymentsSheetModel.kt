package com.wolfpaw.consigliere.ui.screens.data

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.finance.FinanceReceiptKind
import com.wolfpaw.consigliere.core.finance.FinanceSalaryPaymentKind
import com.wolfpaw.consigliere.core.finance.FinanceSeriesKind
import com.wolfpaw.consigliere.core.finance.FinanceSnapshot

/** Сколько месяцев истории выплат показывает лист: последние 12 календарных месяцев до месяца расчёта. */
private const val PAYMENTS_MONTHS = 12

/**
 * Одна выплата в истории: дата, название, сумма на руки и работа, если выплата зарплатная.
 * [ym] это расчётный месяц выплаты: по нему открывается листок, даже когда зарплата за ноябрь
 * пришла десятого декабря.
 */
data class PaymentSheetRow(
    val ref: String,
    val title: String,
    val date: Date,
    val amount: Kop,
    val jobId: String? = null,
    val ym: YearMonth,
)

/** Месяц истории выплат: строки по датам и итог на руки. */
data class PaymentSheetMonth(val ym: YearMonth, val rows: List<PaymentSheetRow>, val total: Kop)

/**
 * Отпускные работы: начало отпуска, оплачиваемые дни, средний дневной заработок, начислено,
 * НДФЛ и дата выплаты. Числа те же, что в листке и календаре снимка.
 */
data class PaymentSheetVacation(
    val jobId: String,
    val jobName: String,
    val start: Date,
    val days: Int,
    val averageDaily: Kop,
    val gross: Kop,
    val ndfl: Kop,
    val date: Date,
)

/** История выплат из одного снимка: месяцы на руки и отпускные отдельными карточками. */
data class PaymentsSheetModel(
    val months: List<PaymentSheetMonth>,
    val vacations: List<PaymentSheetVacation>,
)

/**
 * Собрать «Историю выплат» из [FinanceSnapshot]: денежные поступления работ (аванс, зарплата,
 * премия, отпускные, больничные), доходы сверх работы, пенсии, разовые доходы, кэшбэк, вычет и
 * доходные серии. Налоги и траты сюда не входят: это не выплаты человеку.
 *
 * Месяцы идут от месяца расчёта назад, не больше двенадцати. Строки внутри месяца по датам.
 * Зарплатные выплаты, доходы сверх работы, пенсии, разовые доходы, кэшбэк и доходные серии
 * снимок хранит с начала плана, поэтому история не теряет прошлые месяцы; вычет по ипотеке
 * лежит в снимке с месяца расчёта. У заблокированного снимка истории нет: null значит
 * «показывать нечего», а не нули.
 */
fun paymentsSheetModel(snapshot: FinanceSnapshot, selected: YearMonth? = null): PaymentsSheetModel? {
    if (snapshot.blocked) return null
    val rows = ArrayList<PaymentSheetRow>()
    for (p in snapshot.salaryPayments) {
        if (p.amount.v <= 0L) continue
        val title = snapshot.calendar.entries
            .firstOrNull { it.ref == p.ref && it.date == p.date }?.title
            ?.ifBlank { p.jobName }
            ?: p.jobName.ifBlank { "Выплата" }
        rows += PaymentSheetRow(p.ref, title, p.date, p.amount, p.jobId, p.ym)
    }
    for (r in snapshot.receipts) {
        if (r.kind == FinanceReceiptKind.TAX || r.amount.v <= 0L) continue
        rows += PaymentSheetRow(r.ref, r.title, r.date, r.amount, null, r.date.ym)
    }
    for (s in snapshot.seriesEntries) {
        if (s.kind != FinanceSeriesKind.INCOME || s.amount.v <= 0L) continue
        rows += PaymentSheetRow(
            s.ref,
            s.title.ifBlank { "Доход по расписанию" },
            s.date,
            s.amount,
            null,
            s.date.ym,
        )
    }

    val wanted = LinkedHashSet<YearMonth>()
    if (selected != null) wanted += selected
    var month = snapshot.asOf.ym
    repeat(PAYMENTS_MONTHS) {
        wanted += month
        month = month.prev()
    }
    val months = rows.filter { it.date.ym in wanted }
        .groupBy { it.date.ym }
        .map { (ym, list) ->
            val ordered = list.sortedWith(compareBy({ it.date }, { it.ref }))
            PaymentSheetMonth(ym, ordered, Kop(ordered.sumOf { it.amount.v }))
        }
        .sortedByDescending { it.ym }

    val vacations = snapshot.salaryPayments
        .filter { it.kind == FinanceSalaryPaymentKind.VACATION && it.amount.v > 0L }
        .mapNotNull { p ->
            p.vacation?.let { v ->
                PaymentSheetVacation(p.jobId, p.jobName, v.start, v.days, v.averageDaily, p.gross, p.ndfl, p.date)
            }
        }
        .sortedWith(compareBy({ it.start }, { it.jobId }, { it.date }))

    return PaymentsSheetModel(months, vacations)
}
