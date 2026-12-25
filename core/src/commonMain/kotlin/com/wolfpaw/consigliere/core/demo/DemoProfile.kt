package com.wolfpaw.consigliere.core.demo

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.model.Account
import com.wolfpaw.consigliere.core.model.AccountId
import com.wolfpaw.consigliere.core.model.Bill
import com.wolfpaw.consigliere.core.model.BillId
import com.wolfpaw.consigliere.core.model.Bonus
import com.wolfpaw.consigliere.core.model.Bp
import com.wolfpaw.consigliere.core.model.CardTerms
import com.wolfpaw.consigliere.core.model.Goal
import com.wolfpaw.consigliere.core.model.GoalId
import com.wolfpaw.consigliere.core.model.GraceMode
import com.wolfpaw.consigliere.core.model.Job
import com.wolfpaw.consigliere.core.model.JobId
import com.wolfpaw.consigliere.core.model.JobTerms
import com.wolfpaw.consigliere.core.model.Loan
import com.wolfpaw.consigliere.core.model.LoanId
import com.wolfpaw.consigliere.core.model.MinFreeTerm
import com.wolfpaw.consigliere.core.model.Op
import com.wolfpaw.consigliere.core.model.OpId
import com.wolfpaw.consigliere.core.model.OpKind
import com.wolfpaw.consigliere.core.model.Profile
import com.wolfpaw.consigliere.core.model.Vacation
import com.wolfpaw.consigliere.core.rub

/**
 * Учебный пример: выдуманный человек, чтобы посмотреть приложение до ввода своих данных.
 *
 * Условия из спецификации, раздел 17: оклад 50 000, премия 20 процентов за отработанные дни,
 * районный коэффициент 1,2, северная надбавка 16 процентов, аванс 25-го, зарплата 10-го следующего месяца,
 * отпуск в третьей неделе текущего месяца, кредитка 118 400 под 27,9 с платежом 2 600, потребкредит
 * 266 900 под 14,9 с платежом 18 600, досрочка 15 000 в месяц, обязательные платежи 7 800, цель
 * «Отпуск» 7 000 на восемь месяцев вперёд, резерв на первый день месяца 10 700.
 *
 * Подработка 26 042 с налогом 4 процента в примере есть. Листка с удержаниями нет: это отмечено
 * в `docs/spec/wizard.md`. Записи ленты стоят в первый день месяца установки, поэтому лента
 * не пустая в любом месяце.
 *
 * Пример не смешивается с настоящим профилем: [Profile.demo] помечает его, а выход один - «Начать своё».
 */
fun trainingProfile(on: Date = Date(2026, 11, 1)): Profile {
    // Новая модель B-593: точка начала всегда первое число выбранного месяца.
    val start = on.ym.first
    return Profile(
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
        com.wolfpaw.consigliere.core.model.IncomeSource(
            id = com.wolfpaw.consigliere.core.model.IncomeId("demo-side"),
            kind = com.wolfpaw.consigliere.core.model.IncomeKind.SELF_EMPLOYED,
            name = "Подработка", from = start, amount = rub(26_042), day = 27, taxBp = Bp(400),
            account = AccountId("demo-card"),
        ),
    ),
    goals = listOf(
        Goal(
            GoalId("demo-vacation"), "Отпуск", monthly = rub(7_000),
            until = YearMonth(start.y + (start.m + 7) / 12, (start.m + 7) % 12 + 1), day = 10,
            // Схема 59: цель в ленте задана суммой 56 000 (восемь месяцев по 7 000),
            // сама цель добавлена в ленту, а не появляется в ней сама.
            target = rub(56_000),
        ),
    ),
    goalOrder = listOf("goal:demo-vacation"),
    // Новая модель B-614: минимальный остаток на жизнь с историей с даты.
    minFreeTerms = listOf(MinFreeTerm(start.ym.first, rub(5_000))),
    // Лента учебного примера живёт в текущем месяце, а не в ноябре 2026: человек ставит
    // приложение в любой день и должен сразу увидеть записи, а не пустой экран.
    ops = listOf(
        Op(
            OpId("demo-op-food"), start, Kop(-12_000), AccountId("demo-card"),
            OpKind.SPEND, start, category = "Продукты", categoryId = "Продукты", note = "Магнит",
        ),
        Op(
            OpId("demo-op-transport"), start, Kop(-9_000), AccountId("demo-card"),
            OpKind.SPEND, start, category = "Общественный", categoryId = "Общественный", note = "Метро",
        ),
        Op(
            OpId("demo-op-cafe"), start, Kop(-8_000), AccountId("demo-card"),
            OpKind.SPEND, start, category = "Кафе", categoryId = "Кафе", note = "Обед",
        ),
        Op(
            OpId("demo-op-pharmacy"), start, Kop(-6_000), AccountId("demo-card"),
            OpKind.SPEND, start, category = "Аптека", categoryId = "Аптека", note = "Лекарства",
        ),
        Op(
            OpId("demo-op-home"), start, Kop(-10_000), AccountId("demo-card"),
            OpKind.SPEND, start, category = "Бытовое", categoryId = "Бытовое", note = "Хозяйственное",
        ),
    ),
    prepay = rub(15_000),
    prepayFrom = start.ym,
    strategy = "rate",
    )
}

/**
 * Учебный пример для приложения 1.0: те же условия, но счёт работы и счёт цели привязаны к карте.
 *
 * Старый файл мог не иметь счетов у работы и цели: доход тогда оставался общей суммой, а взнос
 * цели не двигал ни один счёт. В приложении 1.0 доход без счёта не сохраняется, а счета снимка
 * считаются по своим движениям: без привязки к карте обязательства месяца уводили счета в минус
 * (`ON_ACCOUNTS_NEGATIVE`). Привязка карты числа старого плана не меняет: доход, взносы,
 * досрочка и уровень те же, только теперь эти движения видны на счёте карты.
 */
fun trainingProfileBound(on: Date = Date(2026, 11, 1)): Profile {
    val base = trainingProfile(on)
    return base.copy(
        jobs = base.jobs.map { it.copy(account = AccountId("demo-card")) },
        goals = base.goals.map { it.copy(account = AccountId("demo-card")) },
    )
}
