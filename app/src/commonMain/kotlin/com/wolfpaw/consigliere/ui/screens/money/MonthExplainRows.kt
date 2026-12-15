package com.wolfpaw.consigliere.ui.screens.money

import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.engine.MonthBudget

/**
 * Статьи, которые меняют остаток месяца кроме дохода и обязательств (`B-501`).
 *
 * Остаток месяца считается так: доходы минус обязательства плюс переводы, свои деньги карты
 * и поправка сверки. В листе «из чего состоит сумма» стояли только первые два числа, поэтому
 * сложение не сходилось: у владельца расхождение было 5 471 ₽.
 *
 * Нулевые статьи не показываются: строка с нулём только мешает складывать.
 */
internal data class MonthExtra(val label: String, val amount: Kop)

/** Подписи трёх статей по-русски, в порядке остатка месяца: переводы, свои деньги, сверка. */
internal fun monthExtras(month: MonthBudget): List<MonthExtra> {
    val transfers = Kop(month.transfers.sumOf { it.free.v })
    val own = Kop(month.ownGains.sumOf { it.amount.v })
    val correction = month.moneyDelta
    return listOf(
        MonthExtra("переводы между счетами", transfers),
        MonthExtra("свои деньги карты", own),
        MonthExtra("поправка сверки", correction),
    ).filter { it.amount.v != 0L }
}

/**
 * Сходится ли лист: доходы плюс статьи минус обязательства и жизнь дают деньги на конец месяца.
 * Нужна тесту и человеку: если не сходится, где-то забыта статья, и это ошибка, а не округление.
 */
internal fun monthAddsUp(month: MonthBudget): Boolean {
    val sum = month.moneyStart.v + month.incomeSum.v + monthExtras(month).sumOf { it.amount.v } -
        month.obligationSum.v - month.level.v
    return sum == month.moneyEnd.v
}
