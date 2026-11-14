package com.wolfpaw.consigliere.core

/** Деньги на счёте. Долг кредитки — отрицательный остаток с лимитом. */
/** [card] — условия льготного периода кредитки (задача №1); null — обычный счёт или карта без расчёта льготы. */
data class Account(val name: String, val kind: Kind, val balance: Kop, val limit: Kop = 0, val card: CardTerms? = null) {
    enum class Kind { OWN, SAVINGS, CARD }
    val freeCredit: Kop get() = if (kind == Kind.CARD) limit + balance else 0
}

/** Плановая или прошедшая денежная операция. */
/** [ref] — откуда строка: bill:id, side:id, goal:id, loan:i, prepay:i, salary:job, advance:job, vacation:job:начало, sick:job:дата[:sfr], npd:id. */
/** [planDate] — дата по плану: она задаёт части месяца и ключи правок; [date] может отличаться, если доход пришёл в другой день (задача №26). */
data class Flow(val date: Date, val title: String, val amount: Kop, val kind: Kind, val ref: String = "", val planDate: Date = date) {
    /** TRANSFER — повторяющийся перевод между своими счетами: двигает остатки, деньги на жизнь не меняет. */
    enum class Kind { INCOME, LOAN, PAYMENT, PREPAY, GOAL, SPEND, TRANSFER }
}

/** Всё, что видит «Сейчас» на дату [today]. */
data class Now(
    val today: Date,
    val month: PlanMonth,
    val parts: List<Part>,
    val spent: List<Kop>,
    val accounts: List<Account>,
    val flows: List<Flow>,
    val ops: List<Op> = emptyList(),
    /** Переносы из закрытых частей этого месяца (FIN-OVERSPEND). */
    val moved: List<Shift> = emptyList(),
    /** Пришло в этот месяц из прошлых: минус — перерасход, плюс — экономия. */
    val incoming: Kop = 0,
    /** Поправки денег на жизнь будущих месяцев. */
    val lifeAdj: Map<YearMonth, Kop> = emptyMap(),
    /** Экономия закрытых частей этого месяца, которая ждёт сверки и пока никуда не перенесена. */
    val waiting: Kop = 0,
) {
    val spentMonth: Kop get() = spent.sum()
    val partIndex: Int get() = parts.indexOfFirst { it.contains(today) }.let { if (it >= 0) it else if (today < parts.first().start) 0 else parts.lastIndex }
    /** Месяц уже прошёл / ещё не начался (просмотр стрелками). */
    val isPast: Boolean get() = today > month.ym.last
    val isFuture: Boolean get() = today < parts.first().start
    /** Часть закрыта: её остаток или перерасход уже перенесён. */
    fun closed(i: Int): Boolean = parts[i].end < today
    /** Осталось в части: выделено (с переносами) − потрачено. */
    fun partLeft(i: Int): Kop = parts[i].allotted - spent[i]
    /** Осталось на жизнь до конца месяца: открытые части. */
    val monthLeft: Kop get() = parts.indices.filterNot { closed(it) }.sumOf { partLeft(it) } + waiting
    /** Деньги на жизнь месяца с учётом пришедшего из прошлых. */
    val monthLife: Kop get() = month.life + incoming
    val ownMoney: Kop get() = accounts.filter { it.kind == Account.Kind.OWN }.sumOf { it.balance }
    val savings: Kop get() = accounts.filter { it.kind == Account.Kind.SAVINGS }.sumOf { it.balance }
    val freeCredit: Kop get() = accounts.sumOf { it.freeCredit }
    val cardDebt: Kop get() = -accounts.filter { it.kind == Account.Kind.CARD }.sumOf { it.balance }
    /** «Можно расплатиться сейчас» (FIN-PAY-NOW) = свои деньги + свободный лимит кредиток. */
    val canPayNow: Kop get() = ownMoney + freeCredit
}

/**
 * Учебный пример: выдуманная семья, одна работа на Севере, подработка, два кредита, отпуск в ноябре.
 * Те же числа, что в макетах; тесты сверяют ядро с ними.
 */
object Demo {
    val cal = ProductionCalendar.russia()
    val today = Date(2026, 11, 18)
    val vacation = Vacation(Date(2026, 11, 23), Date(2026, 11, 29))
    val job = Job(
        "job", "Основная работа",
        listOf(JobTerms(from = Date(2026, 3, 1), salary = rub(50_000), bonuses = listOf(Bonus("Ежемесячная", 2000)), districtBp = 2000, northBp = 1600)),
        listOf(vacation), earnings12 = rub(979_200),
    )
    val loans = listOf(Loan("Кредитка", rub(118_400), 2790, rub(2_600)), Loan("Потребкредит", rub(266_900), 1490, rub(18_600)))
    val goal = Goal("vac", "Отпуск", rub(7_000), YearMonth(2027, 6), account = "Вклад", target = rub(94_000), icon = "plane")

    private fun op(n: Int, d: Int, a: Long, cat: String, note: String, acc: String = "Карта") = Op("d$n", Date(2026, 11, d), -rub(a), acc, cat, note, inBalance = true)

    val profile = Profile(
        demo = true,
        startMonth = YearMonth(2026, 11),
        reserveStart = rub(10_700),
        jobs = listOf(job),
        side = listOf(SideIncome("side", "Подработка", rub(26_042), 27)),
        bills = listOf(Bill("b1", "Связь", rub(900), 5), Bill("b2", "Коммуналка", rub(6_200), 10), Bill("b3", "Интернет", rub(700), 24)),
        loans = loans,
        prepay = rub(15_000),
        goals = listOf(goal), cushionMonths = 3, cushionAccount = "Подушка", strategy = "rate", reconciledAt = today,
        reconciledOn = mapOf("Карта" to today, "Наличные" to today, "Вклад" to today, "Подушка" to today, "Кредитка" to today),
        accounts = listOf(
            Account("Карта", Account.Kind.OWN, rub(31_900)),
            Account("Наличные", Account.Kind.OWN, rub(3_000)),
            Account("Вклад", Account.Kind.SAVINGS, rub(40_120)),
            Account("Подушка", Account.Kind.SAVINGS, rub(25_000)),
            Account("Кредитка", Account.Kind.CARD, -rub(118_400), limit = rub(150_000)),
        ),
        balancesAt = today,
        ops = listOf(
            op(1, 2, 4_200, "Продукты", "Продукты"), op(2, 3, 1_300, "Кафе", "Кафе"), op(3, 5, 2_000, "Транспорт", "Транспорт"),
            op(4, 7, 3_800, "Продукты", "Продукты"), op(5, 8, 1_200, "Аптека", "Аптека"), op(6, 9, 1_000, "Одежда", "Носки и шапка"),
            op(7, 12, 1_980, "Продукты", "Продукты"), op(8, 13, 600, "Такси", "Такси"), op(9, 14, 2_100, "Продукты", "Продукты"),
            op(10, 15, 980, "Кафе", "Кафе"), op(11, 16, 600, "Бытовое", "Бытовое"), op(12, 17, 640, "Аптека", "Аптека"),
            op(13, 18, 860, "Кафе", "Обед"), op(14, 18, 2_340, "Продукты", "Продукты", "Наличные"),
        ),
    )

    val engine = Engine(profile, cal)

    // Те же точки входа, что проверяют тесты.
    val payroll = Payroll(cal, job.terms.first())
    fun slip(ym: YearMonth) = engine.slip(job, ym)
    val vacationPay: VacationPay get() = engine.vacationPays(job).first()
    val loanMonths: List<LoanMonth> get() = engine.loanMonths
    val plan: List<PlanMonth> get() = engine.plan
    val prepay: Kop get() = profile.prepay
    fun incomes(ym: YearMonth) = engine.incomes(ym)
    fun fixed(ym: YearMonth) = engine.fixed(ym)
    fun now(): Now = engine.now(today)
}
