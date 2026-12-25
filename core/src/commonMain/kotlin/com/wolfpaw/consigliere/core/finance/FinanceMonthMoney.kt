package com.wolfpaw.consigliere.core.finance

import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth

/**
 * Деньги месяца для карточки «Деньги месяца»: доходы, постоянные обязательные платежи,
 * свободные деньги, жизнь месяца и сумма на цели по дороге снимка.
 *
 * [income] это плановые доходы месяца: зарплата, аванс, премии, отпускные, больничные, доходы,
 * пенсии, кэшбэк, проценты, вычет, доходы серий и разовые доходы. Разница сверки и ручные
 * операции сюда не входят: это не плановый доход, а факт.
 * [mustPay] это постоянные обязательные платежи: счета и серии (`bill:`, `series:`), кредиты
 * (`loan:`), платежи карт (`cardpay:`, `financecardpay:`). Досрочка и цели, налоги, удержания,
 * разовые покупки и покупки карт в него не входят: без дохода человек их не платит.
 * [free] это доходы минус обязательные: из них распределяются жизнь и цели.
 * [level] это жизнь месяца из снимка (`row.cap`). [planned] это сумма на цели месяца из
 * `goalRoad`: null до месяца начала стратегии и без дороги.
 */
data class FinanceMonthMoney(
    val ym: YearMonth,
    val income: Kop,
    val mustPay: Kop,
    val free: Kop,
    val level: Kop,
    val planned: Kop?,
)

/**
 * Ссылка планового дохода месяца. Разница сверки (`financecheck:`), налог, удержание, досрочка
 * и ручная операция доходом не считаются: у них нет вида дохода, и в «Доходы» они не входят.
 */
internal fun financeMonthIncomeRef(ref: String): Boolean =
    ref.startsWith("advance:") || ref.startsWith("salary:") || ref.startsWith("bonus:") ||
        ref.startsWith("vacation:") || ref.startsWith("sick:") || ref.startsWith("income:") ||
        ref.startsWith("pension:") || ref.startsWith("cashback:") || ref.startsWith("interest:") ||
        ref.startsWith("deduction:") || ref.startsWith("series:") ||
        (ref.startsWith("oneoff:") && !ref.startsWith("oneoff:op:"))

/**
 * Ссылка постоянного обязательного платежа месяца. Досрочка (`loanprepay:`, `prepay:`), взносы
 * целей, налоги (`tax:`), удержания (`withhold:`), разовые покупки (`oneoff:`, `financebuy:`),
 * покупки и снятия карт (`cardbuy:`, `cardcash:`, `card-cash:`) и разница сверки сюда не входят:
 * это не постоянный платёж, его не платят без дохода.
 */
internal fun financeMonthMustPayRef(ref: String): Boolean =
    ref.startsWith("bill:") || ref.startsWith("series:") || ref.startsWith("loan:") ||
        ref.startsWith("cardpay:") || ref.startsWith("financecardpay:") || ref.startsWith("cardmin:")

/**
 * Деньги месяца [ym] по снимку. У заблокированного снимка и для месяца вне его окна null:
 * числа не выдумываются, экран показывает причину из gaps или не показывает карточку.
 */
fun financeMonthMoney(snapshot: FinanceSnapshot, ym: YearMonth): FinanceMonthMoney? {
    if (snapshot.blocked) return null
    val month = snapshot.months.firstOrNull { it.ym == ym } ?: return null
    val entries = snapshot.calendar.ofMonth(ym)
    val income = entries.sumOf { if (it.amount.v > 0L && financeMonthIncomeRef(it.ref)) it.amount.v else 0L }
    val mustPay = entries.sumOf { if (it.amount.v < 0L && financeMonthMustPayRef(it.ref)) -it.amount.v else 0L }
    return FinanceMonthMoney(
        ym = ym,
        income = Kop(income),
        mustPay = Kop(mustPay),
        free = Kop(income - mustPay),
        level = month.row.cap,
        planned = snapshot.goalRoad.month(ym)?.budget,
    )
}
