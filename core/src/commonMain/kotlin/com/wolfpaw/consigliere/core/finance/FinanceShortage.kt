package com.wolfpaw.consigliere.core.finance

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.model.Profile

/**
 * Политика нехватки FIN-SHORTAGE: сколько регулярной досрочки исполняется в каждом месяце.
 *
 * Проверочный проход считается с полной досрочкой [Profile.prepay] и даёт [rows] (помесячная
 * цепочка) и строки графика кредитов. Потолок досрочки бывает только там, где полная досрочка
 * не проходит; пустая карта значит «досрочка исполняется целиком», как до срезов.
 *
 * - `CUT_LIFE` (по умолчанию): жизнь уже обрезана нулём в строках месяца, поэтому нехватка это
 *   отрицательный предел месяца [FinanceMonthRow.bound] (`-limit`). Досрочка месяца уменьшается
 *   на эту нехватку и не ниже нуля. Режется только то, что ещё впереди: месяц позже [asOf] или
 *   текущий месяц, в котором день общей досрочки [Profile.prepayDay] ещё не прошёл. Прошедшая
 *   досрочка задним числом не отменяется, а нехватка месяца остаётся видна как отрицательный предел.
 * - `CUT_PREPAY`: жизнь защищена, досрочка получает только то, что осталось от стартовых денег
 *   [Profile.startMoney] и дохода месяца после обязательных платежей. Обязательные платежи здесь
 *   это все списания месяца, кроме самой регулярной досрочки (её сумма в пробном графике есть
 *   [FinanceLoanScheduleRow.prepaid]).
 *
 * Потолки считаются за один проход по пробному расчёту, без повторной раскладки: так же считал
 * старый расчёт, чьи проверочные числа перенесены в FinanceShortagePolicyTest.
 */
internal fun financeShortageCaps(
    profile: Profile,
    asOf: Date,
    rows: List<FinanceMonthRow>,
    probeSchedule: List<FinanceLoanScheduleRow>,
): Map<YearMonth, Kop> {
    val monthly = profile.prepay.v
    if (monthly <= 0L) return emptyMap()
    val monthlyPrepaid = probeSchedule.groupBy { it.ym }.mapValues { (_, list) -> list.sumOf { it.prepaid.v } }
    val caps = LinkedHashMap<YearMonth, Kop>()
    when (profile.shortagePolicy.name) {
        "CUT_LIFE" -> {
            for (row in rows) {
                val shortage = maxOf(0L, -row.bound.limit.v)
                if (shortage <= 0L) continue
                val ym = row.ym
                val ahead = ym > asOf.ym || (ym == asOf.ym && ym.day(profile.prepayDay) >= asOf)
                if (!ahead) continue
                caps[ym] = Kop(maxOf(0L, monthly - shortage))
            }
        }
        "CUT_PREPAY" -> {
            for (row in rows) {
                val mandatory = row.payments.v - (monthlyPrepaid[row.ym] ?: 0L)
                val cap = maxOf(0L, profile.startMoney.v + row.income.v - mandatory)
                if (cap < monthly) caps[row.ym] = Kop(cap)
            }
        }
        else -> return emptyMap()
    }
    return caps.filterValues { it.v < monthly }
}
