package com.wolfpaw.consigliere.core.finance

import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth

/**
 * Строка капитала месяца (ТЗ 6.3, 11.4): свободные деньги плюс накопления минус тело долгов.
 *
 * [free] это свободные деньги плана на конец месяца после жизни и покупок (closing месяца),
 * [savings] остатки счетов с галочкой накоплений, [debt] непогашенное тело кредитов и карт
 * на конец месяца. [investments] часть свободных денег на брокерских счетах: в капитал второй
 * раз не прибавляется.
 */
data class FinanceCapitalMonth(
    val ym: YearMonth,
    val free: Kop,
    val savings: Kop,
    val debt: Kop,
    val investments: Kop = Kop(0),
) {
    val money: Kop get() = Kop(free.v + savings.v)
    val capital: Kop get() = Kop(free.v + savings.v - debt.v)
}
