package com.wolfpaw.consigliere.claude.app

import com.wolfpaw.consigliere.claude.core.Account
import com.wolfpaw.consigliere.claude.core.AccountKind
import com.wolfpaw.consigliere.claude.core.AfterStrategy
import com.wolfpaw.consigliere.claude.core.AmountChoice
import com.wolfpaw.consigliere.claude.core.AmountRange
import com.wolfpaw.consigliere.claude.core.ExtraPrepay
import com.wolfpaw.consigliere.claude.core.FlowKind
import com.wolfpaw.consigliere.claude.core.Goal
import com.wolfpaw.consigliere.claude.core.Loan
import com.wolfpaw.consigliere.claude.core.LoanKind
import com.wolfpaw.consigliere.claude.core.Moment
import com.wolfpaw.consigliere.claude.core.Money
import com.wolfpaw.consigliere.claude.core.Profile
import com.wolfpaw.consigliere.claude.core.Recurring
import com.wolfpaw.consigliere.claude.core.SaveMode
import com.wolfpaw.consigliere.claude.core.SavingsPlan
import com.wolfpaw.consigliere.claude.core.Spending
import com.wolfpaw.consigliere.claude.core.Strategy
import com.wolfpaw.consigliere.claude.core.YearMonth
import com.wolfpaw.consigliere.claude.core.income.Absence
import com.wolfpaw.consigliere.claude.core.income.AbsenceKind
import com.wolfpaw.consigliere.claude.core.income.Bonus
import com.wolfpaw.consigliere.claude.core.income.BonusPeriod
import com.wolfpaw.consigliere.claude.core.income.OkladStep
import com.wolfpaw.consigliere.claude.core.income.SalaryProfile
import com.wolfpaw.consigliere.claude.core.store.Budget

/**
 * Пример с выдуманными числами: северная зарплата с премиями, кредитка, потребкредит и ипотека,
 * досрочка снежным комом, плавающие платежи, цель на отпуск, вклад и брокерский счёт, покупка по плану.
 * Чтобы посмотреть приложение до ввода своих данных.
 */
object Demo {
    private fun rub(units: Long) = Money.rubles(units)

    fun budget(now: Moment): Budget {
        val today = now.date
        val start = today.minusDays(6)
        val ym = today.yearMonth
        val profile = Profile(
            accounts = listOf(
                Account("card", "Карта"),
                Account("cash", "Наличные", kind = AccountKind.CASH),
                Account("deposit", "Вклад", inBudget = false, kind = AccountKind.DEPOSIT, rateBp = 1600),
                Account("broker", "Брокерский счёт", inBudget = false, kind = AccountKind.BROKER),
            ),
            salaries = listOf(
                SalaryProfile(
                    "job", "Работа", "card", listOf(OkladStep(YearMonth(2000, 1), rub(95_000)), OkladStep(ym.plusMonths(5), rub(104_000))),
                    rkBp = 5000, snBp = 5000,
                    bonuses = listOf(Bonus("q", "Квартальная премия", BonusPeriod.QUARTERLY, pctBp = 2500)),
                ),
            ),
            absences = listOf(Absence("vac", AbsenceKind.VACATION, ym.plusMonths(4).atDayClamped(3), ym.plusMonths(4).atDayClamped(16), profileId = "job")),
            recurring = listOf(
                Recurring("side", "Подработка", FlowKind.INCOME, rub(5_000), 5, "card", range = AmountRange(rub(5_000), rub(15_000), AmountChoice.MIN)),
                Recurring("net", "Связь и интернет", FlowKind.BILL, rub(1_200), 22, "card"),
                Recurring("utility", "Коммунальные", FlowKind.BILL, rub(6_500), 12, "card", range = AmountRange(rub(5_000), rub(8_500), AmountChoice.AVERAGE)),
                Recurring("insurance", "Страховка квартиры", FlowKind.BILL, rub(9_800), 15, "card", months = setOf(3)),
            ),
            loans = listOf(
                Loan("cc", "Кредитка 27,9%", rub(118_400), 2790, rub(6_000), 26, "card", strategyOrder = 1),
                Loan("cons", "Потребкредит 23,5%", rub(352_000), 2350, rub(11_400), 20, "card", strategyOrder = 2),
                Loan("mort", "Ипотека", rub(2_450_000), 960, rub(24_300), 15, "card", kind = LoanKind.MORTGAGE),
            ),
            strategy = Strategy(rub(15_000), 26, "card", AfterStrategy.SAVE, "deposit"),
            extraPrepays = listOf(ExtraPrepay("x1", "cc", ym.plusMonths(2).atDayClamped(12), rub(30_000), account = "card")),
            goals = listOf(Goal("trip", "Отпуск", target = rub(120_000), deadline = ym.plusMonths(8), account = "deposit")),
            savings = SavingsPlan(mode = SaveMode.AFTER_DEBTS, account = "deposit", strategyId = "balanced"),
            categoryLimits = mapOf("Продукты" to rub(30_000), "Кафе" to rub(6_000)),
        )
        val facts = listOf(
            Spending("d1", Moment(start.plusDays(1), 19 * 60), rub(2_340), "card", "Продукты"),
            Spending("d2", Moment(start.plusDays(2), 13 * 60), rub(860), "card", "Кафе", note = "Обед"),
            Spending("d3", Moment(start.plusDays(3), 9 * 60), rub(450), "cash", "Транспорт"),
            Spending("d4", Moment(start.plusDays(5), 18 * 60), rub(1_780), "card", "Продукты"),
            Spending("d5", Moment(today.plusDays(45), 12 * 60), rub(32_000), "card", "Транспорт", planned = true, note = "Зимние шины"),
        )
        return Budget(
            id = "demo",
            name = "Пример",
            profile = profile,
            opening = Moment(start, 9 * 60),
            openingBalances = mapOf("card" to rub(64_500), "cash" to rub(3_000), "deposit" to rub(40_000), "broker" to rub(25_000)),
            facts = facts,
        )
    }
}
