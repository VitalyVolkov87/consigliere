package com.wolfpaw.consigliere.core.debt

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.model.Bp
import com.wolfpaw.consigliere.core.model.Bill
import com.wolfpaw.consigliere.core.model.BillId
import com.wolfpaw.consigliere.core.model.Loan
import com.wolfpaw.consigliere.core.model.LoanId
import com.wolfpaw.consigliere.core.model.OneOffKind
import com.wolfpaw.consigliere.core.model.Profile

/**
 * Предложение банка о рефинансировании: с даты [date] новый кредит под [rateBp] на [months] платежей
 * гасит старый целиком. [fee] - комиссия; [insurance] - страховка: разовая (входит в долг нового кредита
 * вместе с комиссией) или, если [insuranceMonthly], каждый месяц срока отдельным платежом.
 */
data class RefiOffer(
    val date: Date,
    val rateBp: Bp,
    val months: Int,
    val fee: Kop = Kop(0),
    val insurance: Kop = Kop(0),
    val insuranceMonthly: Boolean = false,
) {
    init {
        require(months >= 1) { "срок меньше месяца: $months" }
        require(fee.v >= 0 && insurance.v >= 0) { "комиссия и страховка не могут быть отрицательными" }
    }
}

/**
 * Сравнение «как есть / после рефинансирования».
 *
 * [debt] - старый долг на дату, [newDebt] - он же плюс комиссия и разовая страховка. [old] и [new] - кредиты
 * по одному, без досрочки, с даты: платёж, проценты за весь остаток срока, месяц закрытия.
 * Проценты старого кредита, уже начисленные до даты ([LoanDebt.accrued]), уходят в тело нового,
 * поэтому из процентов старого они вычитаются: иначе они посчитались бы дважды.
 * Выгода = проценты старого после даты − проценты нового − комиссия − вся страховая часть.
 */
data class RefiCompare(
    val offer: RefiOffer,
    val debt: LoanDebt,
    val newDebt: Kop,
    val old: LoanRun,
    val new: LoanRun,
) {
    /** Разовые платежи сверх долга: комиссия и разовая страховка. */
    val fees: Kop get() = offer.fee + (if (offer.insuranceMonthly) Kop(0) else offer.insurance)

    /** Вся страховая часть за срок, если она платится каждый месяц. */
    val insuranceMonthlyTotal: Kop get() = if (offer.insuranceMonthly) Kop(offer.insurance.v * offer.months) else Kop(0)

    /** Всё, что дороже нового кредита помимо его процентов. */
    val cost: Kop get() = fees + insuranceMonthlyTotal

    /** Проценты старого кредита после даты. */
    val oldInterest: Kop get() = old.interest - debt.accrued

    val interestSaved: Kop get() = oldInterest - new.interest

    /** null - старый кредит по своим условиям не закрывается, сравнивать не с чем. */
    val benefit: Kop? get() = if (old.end == null) null else interestSaved - cost
}

/** Рефинансировать можно действующий кредит: не закрытый и уже открытый. */
fun canRefinance(loan: Loan): Boolean = loan.closedOn == null

/**
 * Сравнение для кредита [id] из списка [loans]. Старый долг - по графику на дату (остаток после последнего
 * платежа и проценты по дням). Новый кредит открывается датой: платёж по нему - в день платежей старого
 * кредита, строго после даты.
 */
fun compareRefinance(
    loans: List<Loan>,
    planStart: YearMonth,
    id: LoanId,
    offer: RefiOffer,
    prepay: PrepayPlan = PrepayPlan(),
): RefiCompare {
    val l = loans.firstOrNull { it.id == id } ?: throw IllegalArgumentException("нет кредита $id")
    require(l.openOn(offer.date)) { "кредит «${l.name}» на эту дату не действует" }
    val upTo = maxOf(offer.date.ym, planStart)
    // Досрочки после даты при «Принять» отменяются, поэтому в долге их нет; до даты, включая её, долг уменьшают.
    val kept = prepay.copy(once = prepay.once.filterNot { it.loan == id && it.date > offer.date })
    val sched = loanSchedule(loans, monthsThrough(planStart, upTo), kept)
    val debt = loanDebtAt(l, sched, offer.date, kept)
    // Как есть: тот же кредит со своими условиями, платежи строго после даты.
    val rest = l.copy(balance = debt.principal, payment = l.paymentAt(offer.date))
    val payAfter = offer.date.ym.day(l.day) > offer.date
    val old = runAlone(rest, if (payAfter) offer.date.ym else offer.date.ym.next(), l.paymentAt(offer.date))
    val newDebt = debt.total + offer.fee + (if (offer.insuranceMonthly) Kop(0) else offer.insurance)
    val shell = Loan(id, l.name, newDebt, offer.rateBp, Kop(0), l.day, startsOn = offer.date)
    val pay = paymentForTerm(shell, offer.months)
    return RefiCompare(offer, debt, newDebt, old, runAlone(shell.copy(payment = pay), offer.date.ym, pay))
}

/** Имя нового кредита: «Потребкредит · новый», при повторе «· новый 2». */
fun refinancedName(loans: List<Loan>, old: Loan): String {
    val base = "${old.name} · новый"
    if (loans.none { it.name == base }) return base
    var n = 2
    while (loans.any { it.name == "$base $n" }) n++
    return "$base $n"
}

/** Что получилось из «Принять»: новые условия кредитов и отдельный платёж за ежемесячную страховку, если она есть. */
data class RefiAccept(val loans: List<Loan>, val insuranceBill: Bill?)

/**
 * «Принять»: старый кредит закрывается датой предложения, открывается новый - с долгом, ставкой и платежом по сроку.
 * Ежемесячная страховка становится обязательным платежом [billId] на срок кредита. Разовые досрочки старого
 * после даты отменяются: гасить уже нечего; досрочки до даты и в саму дату гасят старый кредит, и новый долг
 * считается после них. Прошлое не меняется. Кредиты остаются на своих местах, идентификаторы не сдвигаются.
 */
fun acceptRefinance(
    loans: List<Loan>,
    planStart: YearMonth,
    id: LoanId,
    offer: RefiOffer,
    newId: LoanId,
    billId: BillId = BillId("insurance"),
    prepay: PrepayPlan = PrepayPlan(),
): RefiAccept {
    val old = loans.firstOrNull { it.id == id } ?: throw IllegalArgumentException("нет кредита $id")
    require(canRefinance(old)) { "этот кредит нельзя рефинансировать" }
    require(loans.none { it.id == newId }) { "идентификатор нового кредита уже занят: $newId" }
    val c = compareRefinance(loans, planStart, id, offer, prepay)
    val name = refinancedName(loans, old)
    // Новый кредит всегда аннуитет: предложение задано платежом на срок (`paymentForTerm`), и сравнение
    // считает тот же равный платёж. Другой вид платежа дал бы не тот кредит, который человек сравнивал.
    val fresh = Loan(newId, name, c.newDebt, offer.rateBp, c.new.payment, old.day, account = old.account, startsOn = offer.date)
    val next = loans.map { if (it.id == id) it.copy(closedOn = offer.date) else it } + fresh
    val first = fresh.firstPayMonth() ?: offer.date.ym
    var last = first
    repeat(offer.months - 1) { last = last.next() }
    val bill = if (offer.insuranceMonthly && offer.insurance.v > 0) {
        Bill(billId, "Страховка: $name", offer.insurance, old.day, from = first, until = last)
    } else {
        null
    }
    return RefiAccept(next, bill)
}

/** Тот же профиль досрочки, но без разовых погашений старого кредита после даты рефинансирования. */
fun PrepayPlan.withoutOnceAfter(id: LoanId, date: Date): PrepayPlan =
    copy(once = once.filterNot { it.loan == id && it.date > date })

/**
 * Профиль после принятия рефинансирования: новые кредиты, страховка и без разовых досрочек
 * старого кредита после даты. Досрочка в дату и раньше остаётся: она гасит старый долг,
 * и новый долг считается после неё (`B-450`).
 */
fun Profile.withRefinance(oldId: LoanId, date: Date, accepted: RefiAccept): Profile = copy(
    loans = accepted.loans,
    oneOffs = oneOffs.filterNot { it.kind == OneOffKind.PREPAY && it.loan == oldId && it.date > date },
    bills = accepted.insuranceBill?.let { bills + it } ?: bills,
)
