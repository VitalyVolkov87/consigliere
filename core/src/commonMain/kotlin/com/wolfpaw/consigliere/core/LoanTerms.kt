package com.wolfpaw.consigliere.core

/**
 * История условий кредита (задача №5), по образцу [JobTerms]: запись действует с даты [from] до следующей записи.
 * Прошлое не меняется: «изменить с даты» добавляет запись, а месяцы до неё считаются по прежним условиям.
 * Плавающая ставка — та же история: каждая «ставка с даты» это запись с новой ставкой.
 */
data class LoanTerms(val from: Date, val rateBp: Int, val payment: Kop)

private fun Loan.lastTerm(d: Date): LoanTerms? = terms.filter { it.from <= d }.maxByOrNull { it.from }

/** Годовая ставка (bp) на день [d]. */
fun Loan.rateOn(d: Date): Int = lastTerm(d)?.rateBp ?: rateBp

/** Обязательный платёж, действующий в день [d]. */
fun Loan.paymentOn(d: Date): Kop = lastTerm(d)?.payment ?: payment

/** Первый месяц с платежом у кредита, открытого [Loan.startsOn]: платёж строго после даты открытия. null — кредит с начала плана. */
fun Loan.firstPayMonth(): YearMonth? = startsOn?.let { if (it.ym.day(day) > it) it.ym else it.ym.next() }

/** Кредит действует в день [d]: уже открыт и ещё не закрыт рефинансированием. */
fun Loan.openOn(d: Date): Boolean = (startsOn == null || d >= startsOn) && (closedOn == null || d < closedOn)

/**
 * Новые условия с даты [from]. Что не задано, берётся из условий на эту дату. Запись с той же датой заменяется,
 * записи после [from] не трогаются: каждая хранит свои значения.
 */
fun Loan.changedFrom(from: Date, rateBp: Int? = null, payment: Kop? = null): Loan {
    val next = LoanTerms(from, rateBp ?: rateOn(from), payment ?: paymentOn(from))
    return copy(terms = (terms.filter { it.from != from } + next).sortedBy { it.from })
}

/** Убрать запись условий с даты [from] (будущую ставку, которую банк не ввёл). */
fun Loan.withoutChangeFrom(from: Date): Loan = copy(terms = terms.filter { it.from != from })

private fun YearMonth.plus(n: Int): YearMonth { var r = this; repeat(n) { r = r.next() }; return r }
private fun monthsBetween(a: YearMonth, b: YearMonth) = (b.y - a.y) * 12 + b.m - a.m

/** Расчёт погашения по профилю на месяцы [months]: то же, что [Engine.loanMonths]. [ext] — снятие кредиток без льготы в очереди досрочки. */
fun Profile.loanSchedule(months: List<YearMonth>, ext: List<ExtDebt> = emptyList(), feed: PrepayFeed? = null): List<LoanMonth> =
    // Цели по порядку (задача №40): сумма досрочки зависит от доходов и целей, её считает Engine; без ленты берём его расчёт.
    if (goalOrder.isNotEmpty() && feed == null) Engine(this, horizon = months.size).loanMonths
    else payoff(loans, prepay, months, prepayOnce.groupBy { it.date.ym }.mapValues { (_, v) -> v.map { it.loan to it.amount } }, payoffOrder(loans, strategy, ext), ext, { noPrepayIn(it) }, feed)

/** Месяц без досрочки (задача №32): раньше [Profile.prepayFrom] или среди [Profile.prepaySkip]. */
fun Profile.noPrepayIn(ym: YearMonth): Boolean = (prepayFrom?.let { ym < it } == true) || ym in prepaySkip

private fun Profile.monthsThrough(last: YearMonth): List<YearMonth> = generateSequence(startMonth) { it.next() }.takeWhile { it <= last }.toList()

/** Долг на дату: остаток после последнего платежа и проценты за прошедшие дни (по дням, по ставке каждого дня). */
data class LoanDebt(val principal: Kop, val accrued: Kop, val days: Int, val since: Date) {
    val total: Kop get() = principal + accrued
}

/**
 * Долг кредита [i] на день [d] по расчёту погашения [lm]. Проценты со дня последнего платежа: остаток × ставка дня / 365,
 * ставка берётся по каждому дню отдельно, поэтому смена ставки в середине периода учтена по дням.
 * Расчёт [lm] ставит досрочки месяца после платежа, поэтому до дня платежа они в остатке последнего платежа не видны.
 * Если платёж этого месяца ещё впереди, досрочки месяца с датой не позже [d] уменьшают остаток со своего дня: разовые из [once]
 * и ежемесячная (датирована 20-м числом, её доля — из [lm] за вычетом разовых месяца).
 */
fun loanDebtAt(l: Loan, i: Int, lm: List<LoanMonth>, d: Date, once: List<OncePrepay> = emptyList()): LoanDebt {
    // Платежи до открытия кредита (рефинансированием) не в счёт: тогда долга ещё нет, его задаёт Loan.balance.
    val last = lm.lastOrNull { it.ym.day(l.day) <= d && (l.startsOn?.let { s -> it.ym.day(l.day) >= s } ?: true) }
    val start = last?.balances?.getOrNull(i) ?: l.balance
    // Кредит, открытый рефинансированием, начисляет проценты со дня открытия, а не с воображаемого платежа до него.
    val since = (last?.ym?.day(l.day) ?: d.ym.prev().day(l.day)).let { s0 -> l.startsOn?.let { maxOf(s0, it) } ?: s0 }
    val dd = maxOf(0, (d.epochDay - since.epochDay).toInt())
    val inMonth = once.filter { it.loan == i && it.date.ym == d.ym }
    val early = ArrayList<Pair<Date, Kop>>()
    if (last == null || last.ym < d.ym) {
        inMonth.filter { it.date <= d }.forEach { early += it.date to it.amount }
        val monthly = (lm.firstOrNull { it.ym == d.ym }?.prepays?.getOrNull(i) ?: 0L) - inMonth.sumOf { it.amount }
        if (monthly > 0 && d.ym.day(20) <= d) early += d.ym.day(20) to monthly
    }
    var num = 0L
    for (k in 0 until dd) {
        val day = since.plusDays(k.toLong())
        num += (start - minOf(start, early.filter { it.first <= day }.sumOf { it.second })) * l.rateOn(day)
    }
    return LoanDebt(start - minOf(start, early.sumOf { it.second }), divRound(num, 3_650_000), dd, since)
}

/** Кредит один, без досрочки: месяц закрытия (null — не закроется за 50 лет) и все проценты с месяца [from]. */
data class LoanRun(val end: YearMonth?, val interest: Kop, val payment: Kop)

fun runAlone(loan: Loan, from: YearMonth, payment: Kop = loan.payment, limit: Int = 600): LoanRun {
    val months = generateSequence(from) { it.next() }.take(limit).toList()
    val lm = payoff(listOf(loan), 0, months)
    val firstOpen = loan.startsOn?.ym ?: from
    return LoanRun(lm.firstOrNull { it.ym >= firstOpen && it.balances[0] == 0L }?.ym, lm.sumOf { it.interest }, payment)
}

/**
 * Наименьший платёж (до копейки), при котором кредит [make] закрывается не позже месяца [by]. Платёж ищется делением
 * пополам по самому расчёту [payoff], поэтому округление процентов то же, что в плане.
 */
fun minPaymentToClose(make: (Kop) -> Loan, from: YearMonth, by: YearMonth): Kop {
    val months = generateSequence(from) { it.next() }.take(monthsBetween(from, by) + 1).toList()
    fun closes(p: Kop) = payoff(listOf(make(p)), 0, months).last().balances[0] == 0L
    var lo = 0L; var hi = make(0).balance * 2 + 100
    while (lo < hi) { val mid = (lo + hi) / 2; if (closes(mid)) hi = mid else lo = mid + 1 }
    return lo
}

/** Платёж кредита, открытого [Loan.startsOn] (с долгом [Loan.balance]): закроется за [months] платежей, первый — [Loan.firstPayMonth]. */
fun paymentForTerm(loan: Loan, months: Int): Kop {
    require(months >= 1) { "срок меньше месяца" }
    val first = requireNotNull(loan.firstPayMonth()) { "у кредита нет даты открытия" }
    return minPaymentToClose({ p -> loan.copy(payment = p) }, loan.startsOn?.ym ?: first, first.plus(months - 1))
}

/** Платёж аннуитета: долг [balance] под [rateBp] за [months] платежей. */
fun annuityPayment(balance: Kop, rateBp: Int, months: Int): Kop =
    paymentForTerm(Loan("", balance, rateBp, 0, 25, startsOn = Date(2000, 1, 25)), months)

/**
 * Исправление данных кредита, введённых с ошибкой (лист «Условия» кредита): остаток и число меняются всегда,
 * ставка и платёж только пока нет истории условий [Loan.terms]. С историей прошлое не трогаем: условия меняет «Изменить с даты».
 */
fun Loan.corrected(balance: Kop, rateBp: Int, payment: Kop, day: Int): Loan =
    if (terms.isEmpty()) copy(balance = balance, rateBp = rateBp, payment = payment, day = day) else copy(balance = balance, day = day)

/** Месяц первого платежа по условиям с даты [from]: платёж в саму дату уже действует по новым условиям. */
private fun Loan.payMonthFrom(from: Date): YearMonth = if (from.ym.day(day) >= from) from.ym else from.ym.next()

/** Долг кредита [i] на начало месяца [m] (после платежа прошлого месяца), по плану с досрочкой. */
private fun Profile.principalBefore(i: Int, m: YearMonth): Kop =
    if (m <= startMonth) loans[i].balance else loanSchedule(monthsThrough(m.prev())).last().balances[i]

/**
 * Платёж кредита [i], если с даты [from] ставка [rateBp] и кредит закрывается за [months] платежей, считая с первого платежа
 * на эту дату или позже. Долг берётся из плана на начало этого месяца.
 */
fun Profile.paymentForTermFrom(i: Int, from: Date, rateBp: Int, months: Int): Kop {
    val l = loans[i]
    val first = l.payMonthFrom(from)
    val start = l.copy(balance = principalBefore(i, first), startsOn = null, closedOn = null)
    return minPaymentToClose({ p -> start.changedFrom(from, rateBp, p) }, first, first.plus(months - 1))
}

/** Сколько платежей осталось с даты [from] до закрытия кредита [i] по нынешним условиям, без досрочки; null — не закроется. */
fun Profile.paymentsLeftFrom(i: Int, from: Date): Int? {
    val l = loans[i]
    val first = l.payMonthFrom(from)
    val run = runAlone(l.copy(balance = principalBefore(i, first), startsOn = null, closedOn = null), first)
    return run.end?.let { monthsBetween(first, it) + 1 }
}

/** Месяц закрытия кредита [i] в расчёте [lm] (первый месяц с нулевым долгом после открытия); null — позже плана. */
fun loanEndMonth(loans: List<Loan>, lm: List<LoanMonth>, i: Int): YearMonth? {
    val open = loans.getOrNull(i)?.startsOn?.ym
    return lm.firstOrNull { (open == null || it.ym >= open) && it.balances.getOrNull(i) == 0L }?.ym
}

/** Что даёт смена условий: закрытие и проценты кредита по одному («без досрочки») до и после. */
data class TermsPreview(val before: LoanRun, val after: LoanRun) {
    val saved: Kop get() = before.interest - after.interest
}

/** Предпросмотр смены условий кредита [i]: тот же кредит в одиночку, со старыми и с новыми условиями, весь срок с начала плана. */
fun Profile.termsPreview(i: Int, changed: Loan): TermsPreview =
    TermsPreview(runAlone(loans[i], startMonth), runAlone(changed, startMonth))
