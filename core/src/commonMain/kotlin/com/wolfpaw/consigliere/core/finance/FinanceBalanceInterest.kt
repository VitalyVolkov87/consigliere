package com.wolfpaw.consigliere.core.finance

import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.model.Profile

internal data class FinanceBalanceInterest(
    val operations: List<FinanceOperation>,
    val entries: List<FinanceCalendarEntry>,
)

/**
 * Проценты на остаток счёта и налог с них (ТЗ 6.3, решение владельца 28.11, B-35).
 *
 * База это последняя сверка до первого числа месяца или остаток счёта из профиля; движения плана
 * базу не меняют. Проценты приходят на свой счёт последним днём месяца и видны его остатку.
 * Налог 13 процентов с превышения накопленных за год процентов над 1 000 000 рублей × ключевая
 * ставка года приходит расходом месяца, в котором получены проценты.
 */
internal fun financeBalanceInterest(
    profile: Profile,
    planStart: YearMonth,
    walkStart: YearMonth,
    calcLast: YearMonth,
): FinanceBalanceInterest {
    val operations = ArrayList<FinanceOperation>()
    val entries = ArrayList<FinanceCalendarEntry>()
    var currentYear = 0
    var cumulativeInterest = 0L
    var previousTax = Kop(0)
    var month = planStart
    while (month <= calcLast) {
        var monthInterest = 0L
        for (account in profile.accounts) {
            val rate = account.rateOn(month.first)
            if (rate.v <= 0 || month < profile.startMonth) continue
            val from = maxOf(month.first, profile.startDate, account.openedOn ?: profile.startDate)
            if (from.ym != month) continue
            val days = month.last.d - from.d + 1
            if (days <= 0) continue
            val base = if (month == profile.startMonth) {
                account.balance
            } else {
                profile.observationsOf(account.id)
                    .lastOrNull { it.date >= profile.startDate && it.date < month.first }
                    ?.balance ?: account.balance
            }
            if (base.v <= 0L) continue
            val amount = interestFor(base, rate, days, month.y)
            if (amount.v <= 0L) continue
            monthInterest += amount.v
            val ref = "interest:${account.id.v}:$month"
            operations += FinanceOperation(
                id = ref,
                kind = FinanceOperationKind.INCOME,
                date = month.last,
                postings = listOf(FinancePosting(account.id.v, own = amount)),
                purpose = "Проценты: ${account.name}",
            )
            if (month >= walkStart) {
                entries += FinanceCalendarEntry(month.last, amount, ref, month, "Проценты: ${account.name}")
            }
        }
        if (month.y != currentYear) {
            currentYear = month.y
            cumulativeInterest = 0L
            previousTax = Kop(0)
        }
        cumulativeInterest += monthInterest
        val allowance = interestAllowance(profile.keyRateOfYear(month.y))
        val taxNow = interestTax(Kop(cumulativeInterest), allowance)
        val monthTax = Kop((taxNow.v - previousTax.v).coerceAtLeast(0L))
        previousTax = taxNow
        if (monthTax.v > 0L && month >= walkStart) {
            entries += FinanceCalendarEntry(
                month.last,
                Kop(-monthTax.v),
                "tax-interest:$month",
                month,
                "Налог с процентов",
            )
        }
        month = month.next()
    }
    return FinanceBalanceInterest(operations, entries)
}
