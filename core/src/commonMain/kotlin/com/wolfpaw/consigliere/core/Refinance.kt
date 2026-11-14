package com.wolfpaw.consigliere.core

/**
 * Предложение банка о рефинансировании (задача №5, макет 3.20): с даты [date] новый кредит под [rateBp] на [months] платежей
 * гасит старый целиком. [fee] — комиссия; [insurance] — страховка: разовая (приходит в долг нового кредита вместе с комиссией)
 * или, если [insuranceMonthly], каждый месяц срока отдельным платежом.
 */
data class RefiOffer(val date: Date, val rateBp: Int, val months: Int, val fee: Kop = 0, val insurance: Kop = 0, val insuranceMonthly: Boolean = false)

/**
 * Сравнение «как есть / после рефинансирования». [debt] — старый долг на дату; [newDebt] — он же плюс комиссия и разовая страховка.
 * [old] и [new] — кредиты по одному, без досрочки, с даты: платёж, проценты за весь остаток срока, месяц закрытия.
 * Проценты старого кредита до даты ([LoanDebt.accrued]) уходят в тело нового, поэтому из процентов старого они вычитаются.
 * Выгода = проценты старого после даты − проценты нового − комиссия − вся страховка (проценты нового уже включают проценты на комиссию в долге).
 */
data class RefiCompare(val offer: RefiOffer, val debt: LoanDebt, val newDebt: Kop, val old: LoanRun, val new: LoanRun) {
    val fees: Kop get() = offer.fee + (if (offer.insuranceMonthly) 0 else offer.insurance)
    val insuranceMonthlyTotal: Kop get() = if (offer.insuranceMonthly) offer.insurance * offer.months else 0
    val cost: Kop get() = fees + insuranceMonthlyTotal
    /** Проценты старого кредита после даты: всё до конца срока без уже начисленных до даты. */
    val oldInterest: Kop get() = old.interest - debt.accrued
    val interestSaved: Kop get() = oldInterest - new.interest
    /** null — старый кредит по своим условиям не закрывается, сравнивать не с чем. */
    val benefit: Kop? get() = if (old.end == null) null else interestSaved - cost
}

/** Рефинансировать можно действующий кредит, который не связан с кредиткой (кредитка в кредитах — это сама карта). */
fun canRefinance(p: Profile, i: Int): Boolean {
    val l = p.loans.getOrNull(i) ?: return false
    return l.closedOn == null && p.accounts.none { it.kind == Account.Kind.CARD && it.name == l.name }
}

/**
 * Сравнение для кредита [i]. Старый долг — по плану на дату (остаток после последнего платежа и проценты по дням).
 * Новый кредит открывается датой: платёж по нему — в день платежей старого кредита, строго после даты.
 */
fun compareRefinance(p: Profile, i: Int, o: RefiOffer): RefiCompare {
    val l = p.loans[i]
    require(l.openOn(o.date)) { "кредит «${l.name}» на эту дату не действует" }
    require(o.months >= 1) { "срок меньше месяца" }
    val upTo = maxOf(o.date.ym, p.startMonth)
    // Досрочки после даты отменяются при «Принять», поэтому в долге их нет; до даты (включая её) долг уменьшают.
    val kept = p.prepayOnce.filterNot { it.loan == i && it.date > o.date }
    val sched = p.copy(prepayOnce = kept).loanSchedule(generateSequence(p.startMonth) { it.next() }.takeWhile { it <= upTo }.toList())
    val debt = loanDebtAt(l, i, sched, o.date, kept)
    // Как есть: тот же кредит со своими условиями, платежи строго после даты.
    // Все условия: смена ставки внутри текущего периода, но до даты, делит его проценты по дням.
    val rest = Loan(l.name, debt.principal, l.rateBp, l.payment, l.day, terms = l.terms)
    val old = runAlone(rest, if (l.payAfter(o.date)) o.date.ym else o.date.ym.next(), l.paymentOn(o.date))
    val newDebt = debt.total + o.fee + (if (o.insuranceMonthly) 0 else o.insurance)
    val shell = Loan(l.name, newDebt, o.rateBp, 0, l.day, startsOn = o.date)
    val pay = paymentForTerm(shell, o.months)
    return RefiCompare(o, debt, newDebt, old, runAlone(shell.copy(payment = pay), o.date.ym, pay))
}

/** Платёж старого кредита в месяце даты ещё впереди (строго после даты). */
private fun Loan.payAfter(d: Date): Boolean = d.ym.day(day) > d

/** Имя нового кредита: «Потребкредит · новый», при повторе «· новый 2». */
fun refinancedName(p: Profile, old: String): String {
    val base = "$old · новый"
    if (p.loans.none { it.name == base }) return base
    var n = 2
    while (p.loans.any { it.name == "$base $n" }) n++
    return "$base $n"
}

/**
 * «Принять»: старый кредит [i] закрывается датой предложения, открывается новый (долг, ставка, платёж по сроку).
 * Ежемесячная страховка становится обязательным платежом [billId] на срок кредита. Разовые досрочки старого кредита после даты
 * отменяются: гасить уже нечего; досрочки до даты и в саму дату гасят старый кредит, новый долг считается после них. Прошлое не меняется. Кредиты остаются в списке на своих местах, номера не сдвигаются.
 */
fun acceptRefinance(p: Profile, i: Int, o: RefiOffer, billId: String): Profile {
    require(canRefinance(p, i)) { "этот кредит нельзя рефинансировать" }
    val c = compareRefinance(p, i, o)
    val old = p.loans[i]
    val name = refinancedName(p, old.name)
    val fresh = Loan(name, c.newDebt, o.rateBp, c.new.payment, old.day, startsOn = o.date, account = old.account)
    val loans = p.loans.mapIndexed { k, x -> if (k == i) x.copy(closedOn = o.date) else x } + fresh
    val first = fresh.firstPayMonth() ?: o.date.ym
    var last = first; repeat(o.months - 1) { last = last.next() }
    val bills = if (o.insuranceMonthly && o.insurance > 0)
        p.bills + Bill(billId, "Страховка: $name", o.insurance, old.day, from = first, until = last) else p.bills
    return p.copy(loans = loans, bills = bills, prepayOnce = p.prepayOnce.filterNot { it.loan == i && it.date > o.date })
}
