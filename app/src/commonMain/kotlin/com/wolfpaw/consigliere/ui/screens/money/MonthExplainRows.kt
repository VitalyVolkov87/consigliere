package com.wolfpaw.consigliere.ui.screens.money

import com.wolfpaw.consigliere.core.Kop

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

/** Подписи статей по-русски: переводы, свои деньги, сверка и покупки внутри лимита (B-613). */
internal fun monthExtras(month: MonthBudget): List<MonthExtra> {
    month.row?.let { row ->
        return listOf(
            MonthExtra(if (row.savingsTransfer.v > 0L) "из накоплений" else "в накопления", row.savingsTransfer),
            MonthExtra("получено в долг", row.borrowed),
            MonthExtra("уточнение по сверке", row.correction),
            MonthExtra("покупки в долг", row.financed),
            MonthExtra("сверх лимита", -row.over),
            MonthExtra("покупки внутри лимита", month.obligationSum - row.payments),
        ).filter { it.amount.v != 0L }
    }
    val transfers = Kop(month.transfers.sumOf { it.free.v })
    val own = Kop(month.ownGains.sumOf { it.amount.v })
    val correction = month.moneyDelta
    // Покупка лежит в обязательствах, но тратит свободный лимит месяца (B-613): в сложении
    // она возвращается в лимит в пределах жизни, иначе месяцы с покупкой не сходятся.
    val covered = Kop(minOf(month.plannedSpendSum.v, month.level.v))
    return listOf(
        MonthExtra("переводы между счетами", transfers),
        MonthExtra("свои деньги карты", own),
        MonthExtra("уточнение по сверке", correction),
        MonthExtra("покупки внутри лимита", covered),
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
