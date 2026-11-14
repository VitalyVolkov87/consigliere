package com.wolfpaw.consigliere.core

/**
 * Три способа ввести кредит (задача №33, FIN-PAYOFF):
 *  - [LoanMode.BALANCE] — действующий, известен остаток сейчас;
 *  - [LoanMode.ISSUED] — действующий, известны сумма, дата выдачи, ставка и срок: платежи от выдачи считаются по графику,
 *    остаток на начало плана тоже;
 *  - [LoanMode.PLANNED] — кредит, который человек только планирует взять в будущую дату.
 */
enum class LoanMode { BALANCE, ISSUED, PLANNED }

object LoanEntry {
    /** Деньги нового кредита уходят на покупку: приход и такая же трата в одну дату, деньги на жизнь не меняются. */
    const val BUY = "buy"
    /** Деньги нового кредита приходят на руки: плановый доход, деньги на жизнь растут. */
    const val CASH = "cash"
}

/** Как введён кредит: с датой выдачи, новый (с суммой и датой получения) или просто остатком. */
val Loan.mode: LoanMode get() = when {
    issuedOn != null -> LoanMode.ISSUED
    startsOn != null && amount > 0 && termMonths > 0 -> LoanMode.PLANNED
    else -> LoanMode.BALANCE
}

/** Новый кредит приносит деньги в день получения [Loan.startsOn] (на покупку или на руки). */
val Loan.paysOut: Boolean get() = mode == LoanMode.PLANNED && (purpose == LoanEntry.BUY || purpose == LoanEntry.CASH)

/**
 * Платёж аннуитета: сумма [amount] под [rateBp] за [months] платежей, кредит выдан [on], платёж [day]-го. Первый платёж — в первый
 * день платежа строго после выдачи ([Loan.firstPayMonth]), проценты считаются так же, как в плане ([payoff]); платёж — наименьший
 * (до копейки), при котором кредит закрывается за срок.
 */
fun annuityFor(amount: Kop, rateBp: Int, months: Int, on: Date, day: Int): Kop =
    paymentForTerm(Loan("", amount, rateBp, 0, day, startsOn = on), months)

/** Кредит, выданный [issuedOn], как кредит с открытием в эту дату: сумма — долг на день выдачи. */
private fun Loan.sinceIssue(): Loan? =
    issuedOn?.let { copy(balance = amount, startsOn = it, issuedOn = null, closedOn = null, closedByUser = false, account = null, purpose = "") }

/**
 * Платежи от выдачи до начала плана [planStart] (месяцы строго до него): платёж, проценты и остаток по месяцам, тем же расчётом
 * [payoff], что и сам план, с историей условий [Loan.terms]. Пусто, если выдан не раньше начала плана или даты выдачи нет.
 * Досрочки в прошлом не учитываются: их условия задаёт «Изменить с даты».
 */
fun Loan.history(planStart: YearMonth): List<LoanMonth> {
    val l = sinceIssue() ?: return emptyList()
    val from = issuedOn?.ym ?: return emptyList()
    if (from >= planStart) return emptyList()
    return payoff(listOf(l), 0, generateSequence(from) { it.next() }.takeWhile { it < planStart }.toList())
}

/** Остаток на начало плана по графику от выдачи: после последнего платежа до [planStart]; платежей ещё не было — вся сумма. */
fun Loan.balanceAtPlanStart(planStart: YearMonth): Kop = history(planStart).lastOrNull()?.balances?.firstOrNull() ?: amount

/**
 * Данные кредита с датой выдачи, согласованные с планом: остаток на начало плана [planStart] считается по графику.
 * Выдан в первом месяце плана или позже — открывается датой выдачи с долгом [Loan.amount] (как рефинансирование).
 * У кредита без даты выдачи ничего не меняется. Вызывать после любой смены условий: остаток зависит от истории условий.
 */
fun Loan.settled(planStart: YearMonth): Loan {
    val d = issuedOn ?: return this
    return if (d.ym >= planStart) copy(balance = amount, startsOn = d) else copy(balance = balanceAtPlanStart(planStart), startsOn = null)
}

/**
 * Новый действующий кредит «с даты выдачи»: [amount] выдана [issuedOn] под [rateBp] на [termMonths] платежей, платёж [day]-го.
 * [payment] null — аннуитет ([annuityFor]); можно задать свой. Остаток на начало плана [planStart] считается по графику.
 */
fun issuedLoan(name: String, amount: Kop, issuedOn: Date, rateBp: Int, termMonths: Int, day: Int, planStart: YearMonth,
               payment: Kop? = null, account: String? = null): Loan =
    Loan(name, amount, rateBp, payment ?: annuityFor(amount, rateBp, termMonths, issuedOn, day), day,
        account = account, issuedOn = issuedOn, amount = amount, termMonths = termMonths).settled(planStart)

/**
 * Кредит, который человек планирует взять [receivedOn] (в будущем): до этой даты долга нет, в дату получения деньги приходят
 * на [account] (null — основной свой счёт). [purpose]: [LoanEntry.BUY] — «на покупку» с категорией [category], [LoanEntry.CASH] — «деньги на руки».
 * Первый платёж — в первый день платежа строго после получения ([Loan.firstPayMonth]).
 */
fun plannedLoan(name: String, amount: Kop, receivedOn: Date, rateBp: Int, termMonths: Int, day: Int, purpose: String, category: String = "",
                payment: Kop? = null, account: String? = null): Loan =
    Loan(name, amount, rateBp, payment ?: annuityFor(amount, rateBp, termMonths, receivedOn, day), day, startsOn = receivedOn,
        account = account, amount = amount, termMonths = termMonths, purpose = purpose, purposeCategory = category.takeIf { purpose == LoanEntry.BUY } ?: "")
