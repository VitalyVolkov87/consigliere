package com.wolfpaw.consigliere.claude.app

import com.wolfpaw.consigliere.claude.core.Account
import com.wolfpaw.consigliere.claude.core.FlowKind
import com.wolfpaw.consigliere.claude.core.Loan
import com.wolfpaw.consigliere.claude.core.Moment
import com.wolfpaw.consigliere.claude.core.Money
import com.wolfpaw.consigliere.claude.core.Profile
import com.wolfpaw.consigliere.claude.core.Recurring
import com.wolfpaw.consigliere.claude.core.Strategy
import com.wolfpaw.consigliere.claude.core.store.Budget

/** Пример с выдуманными числами — те же, что в макетах. Чтобы посмотреть приложение до ввода своих данных. */
object Demo {
    private fun rub(units: Long) = Money.rubles(units)

    fun budget(now: Moment) = Budget(
        id = "demo",
        name = "Пример",
        profile = Profile(
            accounts = listOf(Account("card", "Карта"), Account("piggy", "Копилка"), Account("deposit", "Вклад", inBudget = false)),
            recurring = listOf(
                Recurring("salary10", "Зарплата", FlowKind.INCOME, rub(38_000), 10, "card"),
                Recurring("salary25", "Зарплата", FlowKind.INCOME, rub(72_000), 25, "card"),
                Recurring("net", "Интернет и связь", FlowKind.BILL, rub(1_200), 22, "card"),
                Recurring("insurance", "Страховка", FlowKind.BILL, rub(2_335), 15, "card", months = setOf(12)),
            ),
            loans = listOf(
                Loan("l279", "Кредит 27,9%", rub(118_400), 2790, rub(3_900), 26, "piggy", strategyOrder = 1),
                Loan("l235", "Кредит 23,5%", rub(352_000), 2350, rub(11_400), 20, "card", strategyOrder = 2),
                Loan("auto", "Автокредит 18,9%", Money(4_161_404), 1890, rub(21_300), 28, "piggy"),
                Loan("mortgage", "Ипотека 11,2%", rub(1_860_000), 1120, rub(24_200), 5, "piggy"),
            ),
            strategy = Strategy(monthly = rub(20_000), prepayDay = 26, account = "piggy", savingsAccount = "deposit"),
        ),
        opening = now,
        openingBalances = mapOf("card" to rub(13_400), "piggy" to rub(51_200), "deposit" to rub(150_000)),
    )
}
