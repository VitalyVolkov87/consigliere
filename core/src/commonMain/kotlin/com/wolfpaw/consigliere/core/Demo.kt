package com.wolfpaw.consigliere.core

/** Деньги на счёте. Долг кредитки — отрицательный остаток с лимитом. */
data class Account(val name: String, val kind: Kind, val balance: Kop, val limit: Kop = 0) {
    enum class Kind { OWN, SAVINGS, CARD }
    val freeCredit: Kop get() = if (kind == Kind.CARD) limit + balance else 0
}

/** Плановая или прошедшая денежная операция. */
data class Flow(val date: Date, val title: String, val amount: Kop, val kind: Kind) {
    enum class Kind { INCOME, LOAN, PAYMENT, PREPAY, GOAL, SPEND }
}

/** Всё, что видит «Сейчас» на дату [today]. */
data class Now(
    val today: Date,
    val month: PlanMonth,
    val parts: List<Part>,
    val spent: List<Kop>,
    val accounts: List<Account>,
    val flows: List<Flow>,
) {
    val spentMonth: Kop get() = spent.sum()
    val monthLeft: Kop get() = month.life - spentMonth
    val partIndex: Int get() = parts.indexOfFirst { it.contains(today) }
    /** Осталось в части: выделено − потрачено, с переносом итога прошедших частей. */
    fun partLeft(i: Int): Kop = parts[i].allotted - spent[i] + if (i == partIndex) (0 until i).sumOf { parts[it].allotted - spent[it] } else 0L
    val ownMoney: Kop get() = accounts.filter { it.kind == Account.Kind.OWN }.sumOf { it.balance }
    val savings: Kop get() = accounts.filter { it.kind == Account.Kind.SAVINGS }.sumOf { it.balance }
    val freeCredit: Kop get() = accounts.sumOf { it.freeCredit }
    val cardDebt: Kop get() = -accounts.filter { it.kind == Account.Kind.CARD }.sumOf { it.balance }
    /** «Можно расплатиться сейчас» = свои деньги + свободный лимит кредиток. */
    val canPayNow: Kop get() = ownMoney + freeCredit
}

/**
 * Учебный пример: выдуманная семья, одна работа на Севере, подработка, два кредита, отпуск в ноябре.
 * Те же числа, что в макетах; тесты сверяют ядро с ними.
 */
object Demo {
    val cal = ProductionCalendar.russia()
    val terms = JobTerms(
        from = Date(2026, 3, 1), salary = rub(50_000), bonuses = listOf(Bonus("Ежемесячная", 2000)),
        districtBp = 2000, northBp = 1600, advanceDay = 25, salaryDay = 10,
    )
    val vacation = Vacation(Date(2026, 11, 23), Date(2026, 11, 29))
    val earnings12: Kop = rub(979_200)
    val side: Kop = rub(26_042)
    val loans = listOf(
        Loan("Кредитка", rub(118_400), 2790, rub(2_600)),
        Loan("Потребкредит", rub(266_900), 1490, rub(18_600)),
    )
    val prepay: Kop = rub(15_000)
    val bills = listOf(Triple(5, "Связь", rub(900)), Triple(10, "Коммуналка", rub(6_200)), Triple(24, "Интернет", rub(700)))
    val goal = Triple("Цель «Отпуск»", rub(7_000), YearMonth(2027, 6))
    val reserveStart: Kop = rub(10_700)
    val first = YearMonth(2026, 11)
    val today = Date(2026, 11, 18)

    val payroll = Payroll(cal, terms)

    fun months(n: Int = 24): List<YearMonth> = generateSequence(first) { it.next() }.take(n).toList()

    fun slip(ym: YearMonth) = payroll.month(ym, listOf(vacation))
    val vacationPay: VacationPay by lazy { payroll.vacationPay(vacation, earnings12) }

    /** Все поступления: аванс, зарплата за прошлый месяц, отпускные, подработка. */
    fun incomes(ym: YearMonth): List<Flow> {
        val out = ArrayList<Flow>()
        for (x in listOf(ym.prev().prev(), ym.prev(), ym)) {
            val p = slip(x)
            if (p.salaryDate.ym == ym) out += Flow(p.salaryDate, "Зарплата за ${monthName(x)}", p.salaryNet, Flow.Kind.INCOME)
            if (p.advanceDate.ym == ym) out += Flow(p.advanceDate, "Аванс за ${monthName(x)}", p.advanceNet, Flow.Kind.INCOME)
        }
        if (vacationPay.date.ym == ym) out += Flow(vacationPay.date, "Отпускные", vacationPay.net, Flow.Kind.INCOME)
        out += Flow(ym.day(27), "Подработка", side, Flow.Kind.INCOME)
        return out.sortedBy { it.date }
    }

    val loanMonths: List<LoanMonth> by lazy { payoff(loans, prepay, months()) }

    fun fixed(ym: YearMonth): List<Flow> {
        val lm = loanMonths.first { it.ym == ym }
        val out = ArrayList<Flow>()
        bills.forEach { (d, t, a) -> out += Flow(ym.day(d), t, a, Flow.Kind.PAYMENT) }
        out += Flow(NpdIncome(ym.prev().day(27), side).taxDate(cal), "Налог НПД", NpdIncome(ym.prev().day(27), side).tax, Flow.Kind.PAYMENT)
        if (lm.payments > 0) out += Flow(ym.day(26), "Кредиты по графику", lm.payments, Flow.Kind.LOAN)
        if (lm.prepay > 0) out += Flow(ym.day(20), "Досрочно", lm.prepay, Flow.Kind.PREPAY)
        if (ym <= goal.third) out += Flow(ym.day(10), goal.first, goal.second, Flow.Kind.GOAL)
        return out.sortedBy { it.date }
    }

    val plan: List<PlanMonth> by lazy {
        staircase(months().map { ym -> Triple(ym, incomes(ym).sumOf { it.amount }, fixed(ym).sumOf { it.amount }) }, reserveStart)
    }

    fun now(): Now {
        val ym = today.ym
        val month = plan.first { it.ym == ym }
        val paydays = incomes(ym).filter { it.title.startsWith("Зарплата") || it.title.startsWith("Аванс") }.map { it.date }
        val parts = splitMonth(ym, paydays, month.life)
        val spent = listOf(rub(13_500), rub(10_100), 0L)
        val accounts = listOf(
            Account("Карта", Account.Kind.OWN, rub(31_900)),
            Account("Наличные", Account.Kind.OWN, rub(3_000)),
            Account("Вклад", Account.Kind.SAVINGS, rub(40_120)),
            Account("Подушка", Account.Kind.SAVINGS, rub(25_000)),
            Account("Кредитка", Account.Kind.CARD, -rub(118_400), limit = rub(150_000)),
        )
        return Now(today, month, parts, spent, accounts, (incomes(ym) + fixed(ym)).sortedBy { it.date })
    }

    private val NAMES = listOf("январь", "февраль", "март", "апрель", "май", "июнь", "июль", "август", "сентябрь", "октябрь", "ноябрь", "декабрь")
    fun monthName(ym: YearMonth) = NAMES[ym.m - 1]
}
