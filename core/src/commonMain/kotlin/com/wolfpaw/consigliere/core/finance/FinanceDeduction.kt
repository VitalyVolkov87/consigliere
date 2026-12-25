package com.wolfpaw.consigliere.core.finance

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.divRound
import com.wolfpaw.consigliere.core.model.Account
import com.wolfpaw.consigliere.core.model.Profile
import com.wolfpaw.consigliere.core.model.cashAccountId
import com.wolfpaw.consigliere.core.rub

/**
 * Налоговый вычет по ипотеке (решение владельца 28.11, `B-41`).
 *
 * Правило перенесено из проверенного `MortgageDeductionTest` без старого движка: возврат за год
 * это 13 процентов от процентов, уплаченных по отмеченным ипотекам за этот год, но:
 * - проценты сверх 3 000 000 ₽ за год в расчёт не идут;
 * - весь возврат за всё время не больше 390 000 ₽, уже полученное (`used`) вычитается из предела;
 * - и не больше НДФЛ, удержанного за тот год.
 *
 * Возврат за год приходит один раз в выбранном месяце следующего года, 15-го числа, отдельной
 * строкой календаря `deduction:<год>`. Год считается только полный: первый год плана должен
 * начинаться с января, иначе его проценты неизвестны и он пропускается.
 *
 * Все числа целые копейки, `Double` не участвует, округление одно ([divRound]).
 */
object FinanceDeductionRule {
    /** Ставка возврата: 13 процентов (1300 базисных пунктов). */
    const val RATE_BP: Int = 1300

    /** Предел процентов, с которых считается возврат: 3 000 000 ₽ за год. */
    val INTEREST_CAP: Kop = rub(3_000_000)

    /** Предел возврата за всё время: 390 000 ₽. */
    val RETURN_CAP: Kop = rub(390_000)

    /** День месяца, в который приходит возврат: пятнадцатое, как в первой версии. */
    const val DAY: Int = 15
}

/** Чем ограничен возврат за год: проценты, предел за всё время или удержанный НДФЛ. */
enum class FinanceDeductionLimit {
    /** Ничем: возврат это ровно 13 процентов от процентов года. */
    INTEREST,

    /** Пределом 390 000 ₽ за всё время. */
    RETURN_CAP,

    /** Удержанным за год НДФЛ. */
    NDFL,

    /** Возврата нет: процентов или налога не было, либо предел уже выбран. */
    NOTHING,
}

/**
 * Год вычета: сколько процентов уплачено, сколько НДФЛ удержано, сколько вернётся и что
 * ограничило сумму. Это результат расчёта для экрана, а не новый вход: он не меняет деньги.
 */
data class FinanceDeductionYear(
    val year: Int,
    val interest: Kop,
    val ndfl: Kop,
    val refund: Kop,
    val limit: FinanceDeductionLimit,
)

/** 13 процентов от процентов года без учёта пределов: база не больше [FinanceDeductionRule.INTEREST_CAP]. */
fun financeDeductionRaw(interest: Kop): Kop {
    if (interest.v <= 0L) return Kop(0)
    val base = minOf(interest.v, FinanceDeductionRule.INTEREST_CAP.v)
    return Kop(divRound(base * FinanceDeductionRule.RATE_BP, 10_000L))
}

/**
 * Возврат за год: 13 процентов от процентов, не больше остатка предела [left] и не больше НДФЛ
 * года [ndfl]. Ноль хотя бы в одном месте значит ноль возврата.
 */
fun financeDeductionRefund(interest: Kop, ndfl: Kop, left: Kop): Kop {
    val raw = financeDeductionRaw(interest)
    if (raw.v <= 0L || ndfl.v <= 0L || left.v <= 0L) return Kop(0)
    return Kop(minOf(raw.v, ndfl.v, left.v))
}

/** Чем ограничен возврат при тех же числах: для строки на экране. */
fun financeDeductionLimit(interest: Kop, ndfl: Kop, left: Kop): FinanceDeductionLimit {
    val raw = financeDeductionRaw(interest)
    return when {
        raw.v <= 0L || left.v <= 0L -> FinanceDeductionLimit.NOTHING
        ndfl.v <= 0L -> FinanceDeductionLimit.NDFL
        ndfl.v < raw.v && ndfl.v <= left.v -> FinanceDeductionLimit.NDFL
        left.v < raw.v -> FinanceDeductionLimit.RETURN_CAP
        else -> FinanceDeductionLimit.INTEREST
    }
}

/** Итог генератора вычета: строки календаря и книги, поступления и годы для экрана. */
internal data class FinanceProfileDeduction(
    val gaps: List<FinanceGap> = emptyList(),
    val entries: List<FinanceCalendarEntry> = emptyList(),
    val operations: List<FinanceOperation> = emptyList(),
    val receipts: List<FinanceReceipt> = emptyList(),
    val years: List<FinanceDeductionYear> = emptyList(),
)

/**
 * Чистый генератор вычета из [Profile]: годы считаются по графику ипотек [schedule] и НДФЛ
 * выплат работы [salaryPayments] за тот же год. Возврат за год приходит в выбранный месяц
 * следующего года на счёт вычета ([Profile.deduction.account]) или на «Наличные», если счёт
 * не указан; неизвестный счёт или счёт кредитной карты даёт blocking [FinanceGapCode.INCOME_OUT_OF_SLICE].
 *
 * [walkLast] это последний показанный месяц окна: за его годами вычет не считается. [calcLast]
 * ограничивает строки календаря: возврат попадает в расчётный хвост, если его месяц в него входит.
 */
internal fun profileDeduction(
    profile: Profile,
    planStart: YearMonth,
    walkStart: YearMonth,
    walkLast: YearMonth,
    calcLast: YearMonth,
    schedule: List<FinanceLoanScheduleRow>,
    salaryPayments: List<FinanceSalaryPayment>,
): FinanceProfileDeduction {
    val deduction = profile.deduction
    if (!deduction.enabled) return FinanceProfileDeduction()
    val mortgages = profile.loans.filter { it.mortgage }.mapTo(HashSet()) { it.id.v }
    if (mortgages.isEmpty()) return FinanceProfileDeduction()

    val firstYear = if (planStart.m == 1) planStart.y else planStart.y + 1
    val lastYear = walkLast.y
    if (firstYear > lastYear) return FinanceProfileDeduction()

    var left = Kop((FinanceDeductionRule.RETURN_CAP.v - deduction.used.v).coerceAtLeast(0L))
    val years = ArrayList<FinanceDeductionYear>()
    var year = firstYear
    while (year <= lastYear) {
        val interest = Kop(
            schedule.filter { it.ym.y == year && it.loanId.v in mortgages }.sumOf { it.interest.v },
        )
        val ndfl = Kop(salaryPayments.filter { it.ym.y == year }.sumOf { it.ndfl.v })
        val refund = financeDeductionRefund(interest, ndfl, left)
        // После закрытия ипотеки ни процентов, ни возврата нет: годы за ней не считаем.
        if (interest.v == 0L && refund.v == 0L) break
        years += FinanceDeductionYear(year, interest, ndfl, refund, financeDeductionLimit(interest, ndfl, left))
        left = Kop((left.v - refund.v).coerceAtLeast(0L))
        year++
    }
    if (years.none { it.refund.v > 0L }) return FinanceProfileDeduction(years = years)

    val gaps = ArrayList<FinanceGap>()
    val plainAccounts = profile.accounts
        .filter { it.kind != Account.Kind.CREDIT_CARD }
        .mapTo(HashSet()) { it.id.v }
    val account = deduction.account ?: profile.cashAccountId()
    if (account.v !in plainAccounts) {
        gaps += FinanceGap(
            code = FinanceGapCode.INCOME_OUT_OF_SLICE,
            blocking = true,
            detail = "вычет: счёт ${account.v} не входит в срез или является кредитной картой",
        )
        return FinanceProfileDeduction(gaps = gaps, years = years)
    }

    val entries = ArrayList<FinanceCalendarEntry>()
    val operations = ArrayList<FinanceOperation>()
    val receipts = ArrayList<FinanceReceipt>()
    for (row in years) {
        if (row.refund.v <= 0L) continue
        val ym = YearMonth(row.year + 1, deduction.month)
        if (ym > calcLast) continue
        val date = ym.day(FinanceDeductionRule.DAY)
        if (date < profile.startDate || date.ym < walkStart) continue
        val ref = "deduction:${row.year}"
        val title = "Вычет по ипотеке за ${row.year} год"
        operations += FinanceOperation(
            id = ref,
            kind = FinanceOperationKind.INCOME,
            date = date,
            postings = listOf(FinancePosting(account.v, own = row.refund)),
            purpose = title,
        )
        entries += FinanceCalendarEntry(date, row.refund, ref, date.ym, title)
        receipts += FinanceReceipt(ref, title, FinanceReceiptKind.DEDUCTION, date, row.refund, account)
    }
    return FinanceProfileDeduction(
        gaps = gaps,
        entries = entries,
        operations = operations,
        receipts = receipts,
        years = years,
    )
}
