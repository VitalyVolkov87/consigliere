package com.wolfpaw.consigliere3.core.demo

import com.wolfpaw.consigliere3.core.Date
import com.wolfpaw.consigliere3.core.Kop
import com.wolfpaw.consigliere3.core.YearMonth
import com.wolfpaw.consigliere3.core.model.Account
import com.wolfpaw.consigliere3.core.model.AccountId
import com.wolfpaw.consigliere3.core.model.Bill
import com.wolfpaw.consigliere3.core.model.BillId
import com.wolfpaw.consigliere3.core.model.Bonus
import com.wolfpaw.consigliere3.core.model.Bp
import com.wolfpaw.consigliere3.core.model.CardTerms
import com.wolfpaw.consigliere3.core.model.Goal
import com.wolfpaw.consigliere3.core.model.GoalId
import com.wolfpaw.consigliere3.core.model.GraceMode
import com.wolfpaw.consigliere3.core.model.Job
import com.wolfpaw.consigliere3.core.model.JobId
import com.wolfpaw.consigliere3.core.model.JobTerms
import com.wolfpaw.consigliere3.core.model.Loan
import com.wolfpaw.consigliere3.core.model.LoanId
import com.wolfpaw.consigliere3.core.model.Profile
import com.wolfpaw.consigliere3.core.model.Vacation
import com.wolfpaw.consigliere3.core.rub

/**
 * Учебный пример: выдуманный человек, чтобы посмотреть приложение до ввода своих данных.
 *
 * Условия из спецификации, раздел 17: оклад 50 000, премия 20 процентов за отработанные дни,
 * районный коэффициент 1,2, северная надбавка 16 процентов, аванс 25-го, зарплата 10-го следующего месяца,
 * отпуск 23–29 ноября, кредитка 118 400 под 27,9 с платежом 2 600, потребкредит 266 900 под 14,9
 * с платежом 18 600, досрочка 15 000 в месяц, обязательные платежи 7 800, цель «Отпуск» 7 000 до июня 2027,
 * резерв на 1 ноября 2026 - 10 700.
 *
 * Чего в примере нет: подработки 26 042 (в модели пока нет источников дохода кроме работы) и листка
 * с удержаниями. Это отмечено в `docs/spec/wizard.md`; числа примера пересчитает тот, кто добавит источники.
 *
 * Пример не смешивается с настоящим профилем: [Profile.demo] помечает его, а выход один - «Начать своё».
 */
fun trainingProfile(start: Date = Date(2026, 11, 1)): Profile = Profile(
    demo = true,
    startDate = start,
    startMoney = rub(10_700),
    accounts = listOf(
        Account(AccountId("demo-card"), "Карта", Account.Kind.DEBIT_CARD, rub(10_700)),
        Account(AccountId("demo-save"), "Накопления", Account.Kind.ACCOUNT, rub(0), savings = true),
        Account(
            AccountId("demo-credit"), "Кредитка", Account.Kind.CREDIT_CARD, Kop(0),
            debt = rub(118_400), limit = rub(150_000),
            card = CardTerms(
                mode = GraceMode.MONTHS, grace = 0, statementDay = 1, minDay = 25,
                rateBp = Bp(2790), minPctBp = Bp(0), minFixed = rub(2_600),
            ),
        ),
    ),
    jobs = listOf(
        Job(
            id = JobId("demo-job"),
            name = "Работа",
            terms = listOf(
                JobTerms(
                    from = Date(2026, 1, 1),
                    salary = rub(50_000),
                    districtBp = Bp(2000),
                    northBp = Bp(1600),
                    advanceDay = 25,
                    salaryDay = 10,
                    shiftPayday = true,
                    bonuses = listOf(
                        Bonus(name = "Премия", bp = Bp(2000), onWorked = true, withCoefficients = false),
                    ),
                ),
            ),
            vacations = listOf(Vacation(Date(2026, 11, 23), Date(2026, 11, 29))),
            startedAt = Date(2025, 1, 1),
            earnings12 = rub(979_200),
        ),
    ),
    bills = listOf(
        Bill(BillId("demo-kom"), "Коммуналка", rub(6_200), 10, "Жильё", account = AccountId("demo-card")),
        Bill(BillId("demo-net"), "Интернет", rub(700), 24, "Связь", account = AccountId("demo-card")),
        Bill(BillId("demo-phone"), "Связь", rub(900), 5, "Связь", account = AccountId("demo-card")),
    ),
    loans = listOf(
        Loan(
            id = LoanId("demo-loan"), name = "Потребкредит", balance = rub(266_900),
            rateBp = Bp(1490), payment = rub(18_600), day = 25,
            account = AccountId("demo-card"), amount = rub(300_000),
        ),
    ),
    incomes = listOf(
        com.wolfpaw.consigliere3.core.model.IncomeSource(
            id = com.wolfpaw.consigliere3.core.model.IncomeId("demo-side"),
            kind = com.wolfpaw.consigliere3.core.model.IncomeKind.SELF_EMPLOYED,
            name = "Подработка", from = start, amount = rub(26_042), day = 27, taxBp = Bp(400),
            account = AccountId("demo-card"),
        ),
    ),
    goals = listOf(
        Goal(GoalId("demo-vacation"), "Отпуск", monthly = rub(7_000), until = YearMonth(2027, 6), day = 10),
    ),
    prepay = rub(15_000),
    prepayFrom = start.ym,
    strategy = "rate",
)
