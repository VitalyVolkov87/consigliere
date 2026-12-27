package com.wolfpaw.consigliere.core.finance

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.ceilDiv
import com.wolfpaw.consigliere.core.divRound
import com.wolfpaw.consigliere.core.roundMulDiv

/*
 * Кредитный срез единого календаря 0.9 (ТЗ 2.0, §6.2).
 *
 * Здесь: история ставок, проценты по участкам (месячная 1/12 или дневная база года),
 * аннуитет и дифференцированный платёж, разложение платежа на проценты и тело, непокрытые
 * проценты, досрочка со сроком или платежом, поправка процентов на день досрочки, снежный ком,
 * освобождённый платёж, минимум банка и перенос недобранной ежемесячной и разовой досрочки.
 * Чего ещё нет: каникул, отсрочек, комиссий и смены вида кредита. Это остаётся старому debt.
 */

enum class FinanceCalendarLoanKind { ANNUITY, DIFFERENTIATED }
enum class FinanceCalendarRateModel { MONTHLY, DAILY }

/** Что делает досрочка: сохраняет платёж и сокращает срок или сохраняет срок и снижает платёж. */
enum class FinanceCalendarPrepayEffect { TERM, PAYMENT }

/** Порядок досрочки: по действующей ставке (потом очередь, потом ID) или по заданной очереди. */
enum class FinanceCalendarDebtStrategy { RATE, QUEUE }

/** Ставка в базисных пунктах годовых, действующая с даты [from]. */
data class FinanceCalendarRateTerm(val from: Date, val rateBp: Int)

/** Договорный платёж аннуитета, действующий с даты [from]: история смены платежа банком. */
data class FinanceCalendarPaymentTerm(val from: Date, val payment: Kop) {
    init {
        require(payment.v >= 0L) { "платёж не может быть отрицательным: $payment" }
    }
}

/** Минимум частичной досрочки в копейках, действующий с даты [from]. */
data class FinanceCalendarPrepayMinimumTerm(val from: Date, val minimum: Kop) {
    init {
        require(minimum.v >= 0L) { "минимум досрочки не может быть отрицательным: $minimum" }
    }
}

/** Свой день досрочки, действующий с даты [from]; ноль значит общий день плана. */
data class FinanceCalendarPrepayDayTerm(val from: Date, val day: Int) {
    init {
        require(day in 0..31) { "свой день досрочки вне месяца: $day" }
    }
}

/**
 * Договор кредита. [balance] - остаток тела на начало расчёта, [payment] - договорный платёж
 * аннуитета, [rateBp] - ставка по умолчанию до первой записи [rates]. Для дифференцированного
 * нужен [termMonths]: тело делится равными долями, остаток последнего платежа меньше. Частичная
 * ежемесячная и разовая досрочка меньше [prepayMinimum] не платится и переносится; остаток долга
 * меньше минимума закрывается целиком. [account] - счёт кредита по умолчанию для разовой досрочки.
 * Минимум может меняться с даты: [prepayMinimums] хранит историю, действует последняя запись
 * с датой не позже первого числа месяца; без записей действует [prepayMinimum].
 * Свой день ежемесячной досрочки [prepayDay] сильнее общего дня плана; ноль значит общий день.
 * День тоже может меняться с даты: [prepayDays] хранит историю, в месяце действует последняя запись
 * с датой не позже первого числа месяца; без записей действует [prepayDay].
 * Своя схема досрочки [prepayEffect] сильнее общей схемы плана; null значит общая схема.
 * История платежа [payments]: договорный платёж аннуитета берётся на дату платежа
 * ([paymentOn]), как [Loan.paymentOn] в модели; более поздняя запись с даты не позже дня
 * платежа уже действует в этом платеже. Пересчёт платежа досрочкой сильнее истории, пока после
 * месяца пересчёта не появится новая запись условий.
 */
data class FinanceCalendarLoan(
    val id: String,
    val balance: Kop,
    val rateBp: Int,
    val payment: Kop,
    val day: Int = 25,
    val termMonths: Int = 0,
    val kind: FinanceCalendarLoanKind = FinanceCalendarLoanKind.ANNUITY,
    val startsOn: Date? = null,
    val rates: List<FinanceCalendarRateTerm> = emptyList(),
    val payments: List<FinanceCalendarPaymentTerm> = emptyList(),
    val rateModel: FinanceCalendarRateModel = FinanceCalendarRateModel.MONTHLY,
    val prepayMinimum: Kop = Kop(0),
    val account: String? = null,
    val prepayDay: Int = 0,
    val prepayEffect: FinanceCalendarPrepayEffect? = null,
    val prepayMinimums: List<FinanceCalendarPrepayMinimumTerm> = emptyList(),
    val prepayDays: List<FinanceCalendarPrepayDayTerm> = emptyList(),
    val actualPayments: Map<YearMonth, Kop> = emptyMap(),
    val actualEarly: Map<YearMonth, Kop> = emptyMap(),
    val contract: com.wolfpaw.consigliere.core.model.Loan? = null,
) {
    init {
        require(id.isNotBlank()) { "у кредита нет идентификатора" }
        require(day in 1..31) { "день платежа вне месяца: $day" }
        require(rateBp >= 0) { "ставка не может быть отрицательной: $rateBp" }
        require(balance.v >= 0L) { "остаток не может быть отрицательным: $balance" }
        require(payment.v >= 0L) { "платёж не может быть отрицательным: $payment" }
        require(prepayMinimum.v >= 0L) { "минимум досрочки не может быть отрицательным: $prepayMinimum" }
        require(prepayDay in 0..31) { "свой день досрочки вне месяца: $prepayDay" }
        require(kind == FinanceCalendarLoanKind.ANNUITY || termMonths >= 1) {
            "дифференцированному платежу нужен срок в месяцах: $termMonths"
        }
    }

    fun rateOn(date: Date): Int = rates.filter { it.from <= date }.maxByOrNull { it.from }?.rateBp ?: rateBp

    /** Договорный платёж на дату [date]: последняя запись истории не позже даты, иначе [payment]. */
    fun paymentOn(date: Date): Kop =
        payments.filter { it.from <= date }.maxByOrNull { it.from }?.payment ?: payment

    /** Минимум досрочки на дату [date]: последняя запись истории с датой не позже, иначе [prepayMinimum]. */
    fun prepayMinimumOn(date: Date): Kop {
        var result = prepayMinimum
        var activeFrom: Date? = null
        for (term in prepayMinimums) {
            if (term.from <= date && (activeFrom == null || term.from >= activeFrom)) {
                activeFrom = term.from
                result = term.minimum
            }
        }
        return result
    }

    /** Свой день досрочки на дату [date]: последняя запись истории с датой не позже, иначе [prepayDay]. */
    fun prepayDayOn(date: Date): Int {
        var result = prepayDay
        var activeFrom: Date? = null
        for (term in prepayDays) {
            if (term.from <= date && (activeFrom == null || term.from >= activeFrom)) {
                activeFrom = term.from
                result = term.day
            }
        }
        return result
    }

    /** Первый месяц с платежом по договору, открытому датой [startsOn]; null - с начала расчёта. */
    fun paymentDate(ym: YearMonth): Date {
        val oldDay = contract?.dayOn(ym.first) ?: day
        val changed = contract?.dayOn(ym.day(oldDay)) ?: oldDay
        val proposed = ym.day(changed)
        // Изменение не создаёт платёж задним числом.
        return if ((contract?.dayOn(proposed) ?: day) == changed) proposed else ym.day(oldDay)
    }
    fun suspended(ym: YearMonth) = contract?.let { it.skips(ym) || it.inGrace(ym) } == true

    fun firstPayMonth(): YearMonth? = startsOn?.let { s -> if (paymentDate(s.ym) > s) s.ym else s.ym.next() }
}

/**
 * Разовая досрочка в свою дату: фиксированная сумма или полное погашение. [effect] сохраняет платёж
 * и сокращает срок или сохраняет срок и уменьшает платёж. Полное погашение считает фактические дни
 * долга. [account] - свой счёт, null значит счёт кредита; счета нужны для восстановления переноса.
 */
data class FinanceCalendarOncePrepay(
    val id: String,
    val date: Date,
    val loanId: String,
    val amount: Kop = Kop(0),
    val full: Boolean = false,
    val effect: FinanceCalendarPrepayEffect = FinanceCalendarPrepayEffect.TERM,
    val account: String? = null,
) {
    init {
        require(id.isNotBlank()) { "у разовой досрочки нет идентификатора" }
        require(loanId.isNotBlank()) { "разовая досрочка не указывает кредит" }
        require(full || amount.v > 0L) { "разовая досрочка должна быть положительной: $amount" }
    }
}

/** Сколько разовая досрочка действительно внесла: полное погашение включает проценты закрытия. */
data class FinanceCalendarOncePaid(
    val id: String,
    val date: Date,
    val amount: Kop,
    val account: String? = null,
)

/**
 * План досрочки. [monthly] идёт с месяца [from] по [until] включительно. [snowball] добавляет
 * в бюджет месяца освобождённые регулярные платежи закрытых кредитов, начиная с первого месяца,
 * когда такого платежа в базовом графике уже нет; до месяца [from] снежный ком не идёт, как и
 * в старом расчёте. [prepayDay], если задан, это день досрочки: проценты за дни между ним и днём
 * платежа [FinanceCalendarLoan.day] поправляются по дневной ставке, как в старом расчёте. [queue] читается только при [strategy] QUEUE
 * и как второй ключ при RATE. [once] это разовые досрочки по своим датам: они идут после платежа
 * месяца и до общей суммы [monthly], даже если [from] или [until] этот месяц не покрывают.
 * Если до дня платежа ранние разовые досрочки вместе достигают долга с процентами месяца,
 * кредит закрывается в день первой такой досрочки без обязательного платежа.
 * В месяце из [skip] нет ни ежемесячной досрочки, ни снежного кома; разовые досрочки идут.
 * [cap] ограничивает общую ежемесячную досрочку этого месяца вместе со снежным комом.
 * Частичная разовая досрочка меньше минимума кредита на первое число месяца копится по счетам и вносится
 * вместе со следующими суммами, когда набралось достаточно; долг меньше суммы закрывается целиком.
 * [remainder] это отдельный бюджет остатка месяца: он раскладывается как ежемесячная досрочка,
 * но не участвует в пересчёте платежа и не копится. [assigned] адресные суммы месяца: они идут
 * только названному кредиту, при недоборе до его минимума ждут следующий месяц для него же.
 * Свой день и своя схема досрочки кредита сильнее общих полей плана: [FinanceCalendarLoan.prepayDay]
 * (и его история [FinanceCalendarLoan.prepayDays]) и [FinanceCalendarLoan.prepayEffect] действуют в поправке
 * процентов, дне внесения накопленной разовой досрочки и пересчёте платежа.
 */
data class FinanceCalendarPrepayPlan(
    val monthly: Kop = Kop(0),
    val from: YearMonth? = null,
    val until: YearMonth? = null,
    val effect: FinanceCalendarPrepayEffect = FinanceCalendarPrepayEffect.TERM,
    val snowball: Boolean = true,
    val strategy: FinanceCalendarDebtStrategy = FinanceCalendarDebtStrategy.RATE,
    val queue: List<String> = emptyList(),
    val prepayDay: Int? = null,
    val once: List<FinanceCalendarOncePrepay> = emptyList(),
    val skip: Set<YearMonth> = emptySet(),
    val cap: Map<YearMonth, Kop> = emptyMap(),
    val remainder: Map<YearMonth, Kop> = emptyMap(),
    val assigned: Map<YearMonth, Map<String, Kop>> = emptyMap(),
) {
    init {
        require(prepayDay == null || prepayDay in 1..31) { "день досрочки вне месяца: $prepayDay" }
        require(once.map { it.id }.distinct().size == once.size) { "разовые досрочки с одинаковым идентификатором" }
        require(cap.values.all { it.v >= 0L }) { "потолок досрочки не может быть отрицательным" }
        require(remainder.values.all { it.v >= 0L }) { "остаток месяца не может быть отрицательным" }
        require(assigned.values.all { month -> month.values.all { it.v >= 0L } }) {
            "назначение досрочки не может быть отрицательным"
        }
    }
}

/** Строка кредита за месяц: остаток до, проценты, платёж, тело, непокрытые проценты, досрочка, остаток после. */
data class FinanceCalendarLoanMonth(
    val ym: YearMonth,
    val loanId: String,
    val date: Date,
    val opening: Kop,
    val interest: Kop,
    val payment: Kop,
    val principal: Kop,
    val uncovered: Kop,
    val prepay: Kop,
    val closing: Kop,
    val closed: Boolean = false,
    val once: List<FinanceCalendarOncePaid> = emptyList(),
    val onceLeft: Kop = Kop(0),
    val policy: Kop = Kop(0),
    val queueLeft: Map<String, Kop> = emptyMap(),
)

/** Освобождённый регулярный платёж: с месяца [from] он больше не обязателен и входит в снежный ком. */
data class FinanceCalendarFreed(val from: YearMonth, val loanId: String, val amount: Kop)

data class FinanceCalendarDebtRun(
    val rows: List<FinanceCalendarLoanMonth>,
    val freed: List<FinanceCalendarFreed> = emptyList(),
    val carryOver: Map<YearMonth, Kop> = emptyMap(),
) {
    val interest: Kop get() = Kop(rows.sumOf { it.interest.v })
    fun rowsOf(id: String): List<FinanceCalendarLoanMonth> = rows.filter { it.loanId == id }
    fun endOf(id: String): YearMonth? = rows.firstOrNull { it.loanId == id && it.closed }?.ym
    fun closingOf(id: String): Kop = rows.lastOrNull { it.loanId == id }?.closing ?: Kop(0)
}

object FinanceCalendarDebt {
    /**
     * Стандартный аннуитет с равными периодами: минимальный целый платёж, закрывающий [balance]
     * за [months] месяцев при месячной ставке [rateBp]/12. При нулевой ставке это balance/months
     * с округлением вверх. Дробей нет: платёж найден двоичным поиском по целым копейкам.
     */
    fun annuityPayment(balance: Kop, rateBp: Int, months: Int): Kop {
        require(months >= 1) { "срок аннуитета должен быть не меньше месяца: $months" }
        require(rateBp >= 0) { "ставка не может быть отрицательной: $rateBp" }
        if (balance.v <= 0L) return Kop(0)
        if (rateBp == 0) return Kop(ceilDiv(balance.v, months.toLong()))
        var lo = 0L
        var hi = balance.v + roundMulDiv(balance.v, rateBp.toLong(), 120_000L) + 1L
        while (lo < hi) {
            val mid = lo + (hi - lo) / 2L
            if (closesWithin(balance.v, rateBp, mid, months)) hi = mid else lo = mid + 1L
        }
        return Kop(lo)
    }

    /**
     * Прогнать кредиты на [months] месяцев с месяца [from].
     *
     * В месяце сначала начисляются проценты и идёт регулярный платёж, затем досрочка. Платёж
     * меньше процентов не уменьшает тело: непокрытая часть видна в [FinanceCalendarLoanMonth.uncovered]
     * и увеличивает остаток. Досрочка не уводит тело ниже нуля. Закрытый кредит больше строк
     * не даёт, а его регулярный платёж с первого месяца без него попадает в [FinanceCalendarDebtRun.freed]
     * и, при снежном коме, в бюджет следующего месяца.
     */
    fun run(
        loans: List<FinanceCalendarLoan>,
        from: YearMonth,
        months: Int,
        prepay: FinanceCalendarPrepayPlan = FinanceCalendarPrepayPlan(),
    ): FinanceCalendarDebtRun {
        require(months >= 1) { "горизонт должен быть не меньше месяца: $months" }
        require(loans.map { it.id }.distinct().size == loans.size) { "кредиты с одинаковым идентификатором" }
        val n = loans.size
        val balance = LongArray(n) { loans[it].balance.v }
        val payment = LongArray(n) { loans[it].payment.v }
        val termLeft = IntArray(n) { loans[it].termMonths }
        val closed = BooleanArray(n) { loans[it].balance.v <= 0L }
        val rows = ArrayList<FinanceCalendarLoanMonth>()
        val freed = ArrayList<FinanceCalendarFreed>()
        val carryOver = LinkedHashMap<YearMonth, Kop>()
        var carry = 0L
        val onceCarry = LinkedHashMap<Int, LinkedHashMap<String?, Long>>()
        val queueCarry = LinkedHashMap<String, Long>()

        val naturalEnd = arrayOfNulls<YearMonth>(n)
        val naturalDone = BooleanArray(n)
        fun naturalEndOf(j: Int): YearMonth? {
            if (!naturalDone[j]) {
                naturalDone[j] = true
                naturalEnd[j] = run(listOf(loans[j]), from, maxOf(600, months)).endOf(loans[j].id)
            }
            return naturalEnd[j]
        }
        val pendingPayment = BooleanArray(n)
        // Тело дифференцированного платежа фиксируется на весь срок: остаток на начало,
        // поделённый на срок в большую сторону. Если пересчитывать долю каждый месяц от
        // остатка, округление вверх сдвигает последний платёж на копейки (419 000 под 10%
        // на 60 месяцев: 7 041,52 вместо 7 041,13). Доля меняется только досрочкой
        // «уменьшать платёж»: тогда её пересчитывает тело месяца.
        val principal = LongArray(n) { j ->
            val loan = loans[j]
            if (loan.kind == FinanceCalendarLoanKind.DIFFERENTIATED &&
                loan.balance.v > 0L && loan.termMonths >= 1
            ) {
                ceilDiv(loan.balance.v, loan.termMonths.toLong())
            } else {
                0L
            }
        }
        val lastPayment = LongArray(n)
        // Пересчёт платежа аннуитета досрочкой: действует, пока новая запись истории платежа
        // после месяца пересчёта не вернёт договорный платёж.
        val paymentOverridden = BooleanArray(n)
        val paymentOverrideFrom = arrayOfNulls<YearMonth>(n)

        for (i in 0 until months) {
            val ym = monthShift(from, i)
            val openIdx = ArrayList<Int>()
            val openings = LongArray(n)
            val interests = LongArray(n)
            val regular = LongArray(n)
            val principals = LongArray(n)
            val uncovered = LongArray(n)
            val closedNow = BooleanArray(n)
            val oncePaid = LongArray(n)
            val onceDetails = Array(n) { ArrayList<FinanceCalendarOncePaid>() }
            val closedByOnce = BooleanArray(n)
            for (j in 0 until n) {
                val loan = loans[j]
                if (closed[j]) continue
                val first = loan.firstPayMonth()
                val mine = prepay.once.filter { it.loanId == loan.id && it.date.ym == ym }.sortedBy { it.date }
                if (first != null && ym < first) {
                    // До первого платежа полное погашение платит проценты от даты открытия.
                    val opened = loan.startsOn
                    if (opened != null && ym < opened.ym) continue
                    val full = mine.firstOrNull { it.full } ?: continue
                    if (opened == null || full.date < opened) continue
                    val extra = dailyInterest(loan, balance[j], opened, full.date)
                    val total = balance[j] + extra
                    openings[j] = balance[j]
                    interests[j] = extra
                    balance[j] = 0L
                    oncePaid[j] += total
                    onceDetails[j] += FinanceCalendarOncePaid(full.id, full.date, Kop(total), full.account ?: loan.account)
                    closedNow[j] = true
                    closedByOnce[j] = true
                    openIdx += j
                    continue
                }
                if (balance[j] <= 0L) {
                    closed[j] = true
                    continue
                }
                val opening = balance[j]
                val int = monthInterest(loan, opening, ym).v
                val payDate = loan.paymentDate(ym)
                val need = opening + int
                val early = mine.filter { it.date <= payDate }
                var wanted = 0L
                var closeAt: Date? = null
                for (o in early) {
                    wanted += if (o.full) need else o.amount.v
                    if (wanted >= need) {
                        closeAt = o.date
                        break
                    }
                }
                if (closeAt != null) {
                    // Ранняя разовая досрочка не даёт обязательному платежу пройти в этом месяце.
                    val closeInt = if (closeAt < payDate) {
                        closingInterestBeforePayment(loan, opening, ym, closeAt)
                    } else {
                        int
                    }
                    val owed = opening + closeInt
                    var left = owed
                    for (o in early) {
                        if (left <= 0L) break
                        val x = minOf(if (o.full) owed else o.amount.v, left)
                        if (x > 0L) {
                            oncePaid[j] += x
                            onceDetails[j] += FinanceCalendarOncePaid(o.id, o.date, Kop(x), o.account ?: loan.account)
                            left -= x
                        }
                    }
                    openings[j] = opening
                    interests[j] = closeInt
                    balance[j] = 0L
                    closedNow[j] = true
                    closedByOnce[j] = true
                    openIdx += j
                    continue
                }
                val recalcEarly = early.any { it.effect == FinanceCalendarPrepayEffect.PAYMENT }
                val contractPayment = loan.paymentOn(payDate).v
                if (loan.kind == FinanceCalendarLoanKind.ANNUITY) {
                    if (paymentOverridden[j]) {
                        val since = paymentOverrideFrom[j]
                        val termsWin = since != null &&
                            loan.payments.any { it.from > loan.paymentDate(since) && it.from <= payDate }
                        if (termsWin) {
                            paymentOverridden[j] = false
                            paymentOverrideFrom[j] = null
                        }
                    }
                    if (!paymentOverridden[j]) payment[j] = contractPayment
                }
                when (loan.kind) {
                    FinanceCalendarLoanKind.ANNUITY -> {
                        if (recalcEarly) {
                            val paidEarly = early.sumOf { minOf(if (it.full) opening else it.amount.v, opening) }
                            val afterPrepay = maxOf(0L, opening - paidEarly)
                            val by = naturalEndOf(j)
                            payment[j] = if (by == null || by < ym || afterPrepay == 0L) {
                                contractPayment
                            } else {
                                paymentToCloseBy(loan, afterPrepay, ym, by, int)
                            }
                            paymentOverridden[j] = true
                            paymentOverrideFrom[j] = ym
                            pendingPayment[j] = false
                        } else if (pendingPayment[j]) {
                            pendingPayment[j] = false
                            val by = naturalEndOf(j)
                            payment[j] = if (by == null || by < ym) {
                                contractPayment
                            } else {
                                paymentToCloseBy(loan, opening, ym, by, int)
                            }
                            paymentOverridden[j] = true
                            paymentOverrideFrom[j] = ym
                        }
                    }
                    FinanceCalendarLoanKind.DIFFERENTIATED -> {
                        if (recalcEarly || pendingPayment[j]) {
                            val paidEarly = early.sumOf { minOf(if (it.full) opening else it.amount.v, opening) }
                            val afterPrepay = maxOf(0L, opening - paidEarly)
                            val by = naturalEndOf(j)
                            if (by != null && by >= ym && afterPrepay > 0L) {
                                val left = (by.y - ym.y) * 12 + (by.m - ym.m) + 1
                                principal[j] = ceilDiv(afterPrepay, left.toLong())
                            }
                            pendingPayment[j] = false
                        }
                    }
                }
                val suspended = loan.suspended(ym)
                val payNow = loan.actualPayments[ym]?.let { minOf(it.v, need) } ?: if (suspended) 0L else when (loan.kind) {
                    FinanceCalendarLoanKind.ANNUITY -> minOf(payment[j], opening + int)
                    FinanceCalendarLoanKind.DIFFERENTIATED -> {
                        val share = when {
                            principal[j] > 0L -> principal[j]
                            termLeft[j] > 0 -> ceilDiv(opening, termLeft[j].toLong())
                            else -> opening
                        }
                        minOf(opening + int, share + int)
                    }
                }
                val interestPaid = minOf(int, payNow)
                val principalPaid = if (payNow > int) minOf(opening, payNow - int) else 0L
                val unpaid = int - interestPaid
                var after = opening + int - payNow
                if (after < 0L) after = 0L
                openings[j] = opening
                interests[j] = int
                regular[j] = payNow
                principals[j] = principalPaid
                uncovered[j] = unpaid
                balance[j] = after
                if (payNow > 0L && loan.kind == FinanceCalendarLoanKind.DIFFERENTIATED && termLeft[j] > 0) termLeft[j] -= 1
                closedNow[j] = after == 0L
                if (payNow > 0L) lastPayment[j] = payNow
                openIdx += j
            }
            for (j in openIdx) if (closedNow[j]) closeLoan(loans[j], payment[j], lastPayment[j], ym, freed, closed, j)

            // Остальные разовые досрочки идут после регулярного платежа. Досрочка на весь
            // остаток закрывает долг: после платежа она платит проценты за дни до своей даты.
            for (j in openIdx) {
                if (closedByOnce[j] || closedNow[j] || balance[j] <= 0L) continue
                val payDate = loans[j].paymentDate(ym)
                val mine = prepay.once.filter { it.loanId == loans[j].id && it.date.ym == ym }.sortedBy { it.date }
                var paidLatePayment = false
                fun addOnce(id: String, date: Date, amount: Long, account: String?) {
                    if (amount <= 0L) return
                    oncePaid[j] += amount
                    onceDetails[j] += FinanceCalendarOncePaid(id, date, Kop(amount), account)
                }
                // Накопленное прошлыми месяцами вносится в день регулярной досрочки, если банк
                // уже принимает сумму или она закрывает долг целиком.
                val waiting = onceCarry[j]
                val waitingTotal = waiting?.values?.sum() ?: 0L
                if (waiting != null && waitingTotal > 0L) {
                    val x = minOf(waitingTotal, balance[j])
                    if (x >= loans[j].prepayMinimumOn(ym.first).v || x >= balance[j]) {
                        var left = x
                        val day = ym.day(prepayDayOf(loans[j], prepay, ym.first) ?: loans[j].paymentDate(ym).d)
                        for ((account, amount) in waiting) {
                            if (left <= 0L) break
                            val pay = minOf(amount, left)
                            addOnce("carry", day, pay, account)
                            left -= pay
                        }
                        balance[j] -= x
                        onceCarry.remove(j)
                        if (balance[j] == 0L) {
                            closedNow[j] = true
                            closeLoan(loans[j], payment[j], lastPayment[j], ym, freed, closed, j)
                            continue
                        }
                    }
                }
                for (o in mine) {
                    if (balance[j] <= 0L) break
                    if (o.full || o.amount.v >= balance[j]) {
                        val extra = if (o.date > payDate) dailyInterest(loans[j], balance[j], payDate, o.date) else 0L
                        val total = balance[j] + extra
                        var left = total
                        onceCarry.remove(j)?.forEach { (account, amount) ->
                            if (left > 0L) {
                                val pay = minOf(amount, left)
                                addOnce(o.id, o.date, pay, account)
                                left -= pay
                            }
                        }
                        if (left > 0L) addOnce(o.id, o.date, left, o.account ?: loans[j].account)
                        interests[j] += extra
                        balance[j] = 0L
                        closedNow[j] = true
                        closedByOnce[j] = true
                        closeLoan(loans[j], payment[j], lastPayment[j], ym, freed, closed, j)
                        break
                    }
                    val carried = onceCarry[j]
                    val carriedTotal = carried?.values?.sum() ?: 0L
                    val x = minOf(o.amount.v + carriedTotal, balance[j])
                    if (x > 0L && x < loans[j].prepayMinimumOn(ym.first).v && x < balance[j]) {
                        val parts = carried ?: LinkedHashMap<String?, Long>().also { onceCarry[j] = it }
                        val account = o.account ?: loans[j].account
                        parts[account] = (parts[account] ?: 0L) + o.amount.v
                        continue
                    }
                    if (x > 0L) {
                        var left = x
                        carried?.forEach { (account, amount) ->
                            if (left > 0L) {
                                val pay = minOf(amount, left)
                                addOnce(o.id, o.date, pay, account)
                                left -= pay
                            }
                        }
                        if (left > 0L) addOnce(o.id, o.date, left, o.account ?: loans[j].account)
                        onceCarry.remove(j)
                        balance[j] -= x
                        if (balance[j] == 0L) {
                            closedNow[j] = true
                            closeLoan(loans[j], payment[j], lastPayment[j], ym, freed, closed, j)
                        }
                        if (o.date > payDate && o.effect == FinanceCalendarPrepayEffect.PAYMENT) paidLatePayment = true
                    }
                }
                if (paidLatePayment && balance[j] > 0L) pendingPayment[j] = true
            }

            val prepaid = LongArray(n)
            // Замена конкретной досрочки действует до распределения автоматического бюджета.
            var assignedByOwner = 0L
            for (j in openIdx) {
                val amount = loans[j].actualEarly[ym] ?: continue
                if (closedNow[j]) continue
                val paid = minOf(amount.v, balance[j])
                prepaid[j] = paid
                balance[j] -= paid
                assignedByOwner += paid
                queueCarry.remove(loans[j].id)
                if (balance[j] == 0L) {
                    closedNow[j] = true
                    closeLoan(loans[j], payment[j], lastPayment[j], ym, freed, closed, j)
                } else if (paid > 0L && prepayEffectOf(loans[j], prepay) == FinanceCalendarPrepayEffect.PAYMENT) {
                    pendingPayment[j] = true
                }
            }
            // Назначения идут только своему кредиту и ждут его минимум отдельно от общего бюджета.
            prepay.assigned[ym].orEmpty().forEach { (id, amount) ->
                val j = loans.indexOfFirst { it.id == id }
                if (j < 0 || loans[j].suspended(ym) || ym in loans[j].actualEarly) return@forEach
                val first = loans[j].firstPayMonth()
                if (first != null && ym < first) return@forEach
                val queued = amount.v + (queueCarry[id] ?: 0L)
                if (queued <= 0L) return@forEach
                val x = minOf(queued, balance[j])
                val minimum = loans[j].prepayMinimumOn(ym.first).v
                if (x <= 0L || (x < minimum && x < balance[j])) {
                    queueCarry[id] = queued
                    return@forEach
                }
                balance[j] -= x
                prepaid[j] += x
                if (balance[j] == 0L) {
                    queueCarry.remove(id)
                    if (!closed[j]) {
                        closedNow[j] = true
                        closeLoan(loans[j], payment[j], lastPayment[j], ym, freed, closed, j)
                    }
                } else if (queued > x) {
                    queueCarry[id] = queued - x
                } else {
                    queueCarry.remove(id)
                }
            }

            var budget = 0L
            val skipped = ym in prepay.skip
            if (!skipped && prepay.monthly.v > 0L &&
                (prepay.from == null || ym >= prepay.from) &&
                (prepay.until == null || ym <= prepay.until)
            ) {
                budget += prepay.monthly.v
            }
            if (!skipped && prepay.snowball && (prepay.from == null || ym >= prepay.from)) {
                budget += freed.filter { it.from <= ym }.sumOf { it.amount.v }
            }
            if (!skipped) budget += carry
            prepay.cap[ym]?.let { budget = minOf(budget, it.v) }

            budget = (budget - assignedByOwner).coerceAtLeast(0L)
            if (budget > 0L) {
                val order = openIdx.filter { !closedNow[it] && balance[it] > 0L && !loans[it].suspended(ym) && ym !in loans[it].actualEarly }
                    .sortedWith(debtOrder(loans, prepay, ym))
                for (j in order) {
                    if (budget <= 0L) break
                    val give = minOf(budget, balance[j])
                    if (give <= 0L) continue
                    val minimum = loans[j].prepayMinimumOn(ym.first).v
                    if (give < minimum && give < balance[j]) continue
                    balance[j] -= give
                    prepaid[j] += give
                    budget -= give
                    if (balance[j] == 0L) {
                        closedNow[j] = true
                        closeLoan(loans[j], payment[j], lastPayment[j], ym, freed, closed, j)
                    } else if (prepayEffectOf(loans[j], prepay) == FinanceCalendarPrepayEffect.PAYMENT) {
                        when (loans[j].kind) {
                            FinanceCalendarLoanKind.ANNUITY -> {
                                val end = naturalEndOf(j)
                                if (end != null && end > ym) {
                                    // С явным днём повторяем старый paymentToCloseBy до копейки:
                                    // мост всегда передаёт день, чтобы не изменить деньги профиля.
                                    if (prepayDayOf(loans[j], prepay, ym.first) == null) {
                                        val left = (end.y - ym.y) * 12 + (end.m - ym.m)
                                        payment[j] = annuityPayment(
                                            Kop(balance[j]),
                                            loans[j].rateOn(loans[j].paymentDate(ym)),
                                            left,
                                        ).v
                                    } else {
                                        payment[j] = paymentToCloseBy(loans[j], balance[j], monthShift(ym, 1), end, 0L)
                                    }
                                    paymentOverridden[j] = true
                                    paymentOverrideFrom[j] = ym
                                }
                            }
                            FinanceCalendarLoanKind.DIFFERENTIATED -> {
                                val end = naturalEndOf(j)
                                if (end != null && end > ym) {
                                    val left = (end.y - ym.y) * 12 + (end.m - ym.m)
                                    principal[j] = ceilDiv(balance[j], left.toLong())
                                }
                            }
                        }
                    }
                }
            }
            carry = when {
                skipped -> carry
                budget > 0L && balance.any { it > 0L } && openIdx.none { ym in loans[it].actualEarly } && openIdx.any { !loans[it].suspended(ym) } -> budget
                else -> 0L
            }
            carryOver[ym] = Kop(carry)
            // Остаток месяца это отдельный бюджет поверх ежемесячной досрочки. Он не участвует
            // в пересчёте платежа и в переносе обычного бюджета, а строка показывает применённую часть.
            val wanted = prepay.remainder[ym]?.v ?: 0L
            var remainderLeft = wanted
            if (wanted > 0L) {
                val order = openIdx.filter { !closedNow[it] && balance[it] > 0L && !loans[it].suspended(ym) && ym !in loans[it].actualEarly }
                    .sortedWith(debtOrder(loans, prepay, ym))
                for (j in order) {
                    if (remainderLeft <= 0L) break
                    val give = minOf(remainderLeft, balance[j])
                    if (give <= 0L) continue
                    val minimum = loans[j].prepayMinimumOn(ym.first).v
                    if (give < minimum && give < balance[j]) continue
                    balance[j] -= give
                    prepaid[j] += give
                    remainderLeft -= give
                    if (balance[j] == 0L) {
                        closedNow[j] = true
                        closeLoan(loans[j], payment[j], lastPayment[j], ym, freed, closed, j)
                    }
                }
            }
            val policy = Kop(wanted - remainderLeft)
            for (j in openIdx) {
                if (closedByOnce[j]) continue
                val payDate = loans[j].paymentDate(ym)
                var correction = 0L
                val prepayDay = prepayDayOf(loans[j], prepay, ym.first)
                if (prepaid[j] != 0L && prepayDay != null) {
                    correction += prepayInterestCorrection(
                        loans[j],
                        payDate = payDate,
                        amount = prepaid[j],
                        day = ym.day(prepayDay),
                    )
                }
                for (paid in onceDetails[j]) {
                    correction += prepayInterestCorrection(loans[j], payDate, paid.amount.v, paid.date)
                }
                if (correction != 0L) {
                    interests[j] += correction
                    var corrected = balance[j] + correction
                    if (corrected > 0L && closedNow[j] && budget > 0L && ym !in loans[j].actualEarly) {
                        val extra = minOf(budget, corrected)
                        budget -= extra
                        carry = minOf(carry, budget)
                        carryOver[ym] = Kop(carry)
                        prepaid[j] += extra
                        corrected -= extra
                    }
                    if (corrected < 0L) {
                        // При досрочке до даты платежа экономия процентов уменьшает
                        // сам последний взнос. Нельзя списывать больше суммы к закрытию.
                        var refund = -corrected
                        // Сначала проходит досрочка. Экономия уменьшает следующий
                        // договорный платёж, заданный вручную факт сохраняем.
                        if (ym !in loans[j].actualPayments && (loans[j].id in prepay.assigned[ym].orEmpty() || ym in loans[j].actualEarly)) {
                            val cut = minOf(refund, regular[j])
                            regular[j] -= cut
                            refund -= cut
                            principals[j] = (regular[j] - interests[j]).coerceAtLeast(0L)
                            uncovered[j] = (interests[j] - regular[j]).coerceAtLeast(0L)
                        }
                        val fromPlan = minOf(refund, prepaid[j])
                        prepaid[j] -= fromPlan
                        refund -= fromPlan
                        for (k in onceDetails[j].indices.reversed()) {
                            if (refund == 0L) break
                            val event = onceDetails[j][k]
                            val cut = minOf(refund, event.amount.v)
                            if (cut == event.amount.v) onceDetails[j].removeAt(k)
                            else onceDetails[j][k] = event.copy(amount = Kop(event.amount.v - cut))
                            oncePaid[j] -= cut
                            refund -= cut
                        }
                    }
                    balance[j] = maxOf(0L, corrected)
                    if (balance[j] > 0L && closedNow[j]) {
                        // Между регулярным списанием и досрочкой успели начислиться
                        // проценты. Остаток переходит в график, взнос ещё не освободился.
                        closed[j] = false
                        closedNow[j] = false
                        freed.removeAll { it.loanId == loans[j].id && it.from == ym.next() }
                    }
                    if (balance[j] == 0L && !closedNow[j]) {
                        closedNow[j] = true
                        closeLoan(loans[j], payment[j], lastPayment[j], ym, freed, closed, j)
                    }
                }
            }
            for (j in openIdx) {
                rows += FinanceCalendarLoanMonth(
                    ym = ym,
                    loanId = loans[j].id,
                    date = loans[j].paymentDate(ym),
                    opening = Kop(openings[j]),
                    interest = Kop(interests[j]),
                    payment = Kop(regular[j]),
                    principal = Kop(principals[j]),
                    uncovered = Kop(uncovered[j]),
                    prepay = Kop(prepaid[j] + oncePaid[j]),
                    closing = Kop(balance[j]),
                    closed = closedNow[j],
                    once = onceDetails[j].toList(),
                    onceLeft = Kop(onceCarry[j]?.values?.sum() ?: 0L),
                    policy = policy,
                    queueLeft = queueCarry.mapValues { (_, value) -> Kop(value) },
                )
            }
        }
        return FinanceCalendarDebtRun(rows, freed, carryOver)
    }
}

/**
 * Наименьший равный платёж, который закрывает аннуитет к месяцу [by]. Первый месяц платит
 * проценты [firstInterest], начисленные до досрочки, остаток после него идёт обычным графиком.
 * Двоичный поиск повторяет старый `paymentToCloseBy` по тому же месячному срезу Finance.
 */
private fun paymentToCloseBy(
    loan: FinanceCalendarLoan,
    balance: Long,
    from: YearMonth,
    by: YearMonth,
    firstInterest: Long,
): Long {
    if (balance + firstInterest <= 0L || by < from) return 0L
    val tail = (by.y - from.y) * 12 + (by.m - from.m)
    fun closes(p: Long): Boolean {
        val rest = balance + firstInterest - p
        if (rest <= 0L) return true
        if (tail <= 0) return false
        val probe = loan.copy(balance = Kop(rest), payment = Kop(p), startsOn = null)
        return FinanceCalendarDebt.run(listOf(probe), monthShift(from, 1), tail).closingOf(loan.id).v == 0L
    }
    var lo = 0L
    var hi = (balance + firstInterest) * 2L + 100L
    while (lo < hi) {
        val mid = lo + (hi - lo) / 2L
        if (closes(mid)) hi = mid else lo = mid + 1L
    }
    return lo
}

/** Поправка процентов за дни между днём платежа и днём досрочки: тот же расчёт, что в старом debt. */
private fun prepayInterestCorrection(loan: FinanceCalendarLoan, payDate: Date, amount: Long, day: Date): Long {
    val days = day.epochDay - payDate.epochDay
    if (amount <= 0L || days == 0L) return 0L
    val rate = loan.rateOn(day)
    val from = if (days > 0L) payDate else day
    val to = if (days > 0L) day else payDate
    val byLength = HashMap<Int, Long>()
    var d = from
    while (d < to) {
        val length = if (Date.isLeap(d.y)) 366 else 365
        byLength[length] = (byLength[length] ?: 0L) + 1L
        d = d.plusDays(1)
    }
    val sum = byLength.entries.sumOf { (length, count) ->
        divRound(amount * rate * count, 10_000L * length)
    }
    return if (days > 0L) sum else -sum
}

/** Проценты закрытия до дня платежа: фактические дни от прошлого платежа или даты открытия. */
private fun closingInterestBeforePayment(
    loan: FinanceCalendarLoan,
    balance: Long,
    ym: YearMonth,
    day: Date,
): Long {
    val prev = loan.paymentDate(ym.prev())
    val opened = loan.startsOn
    val from = if (opened != null && opened > prev) opened else prev
    return dailyInterest(loan, balance, from, day)
}

private fun closeLoan(
    loan: FinanceCalendarLoan,
    contractPayment: Long,
    monthPayment: Long,
    ym: YearMonth,
    freed: MutableList<FinanceCalendarFreed>,
    closed: BooleanArray,
    index: Int,
) {
    if (closed[index]) return
    closed[index] = true
    val amount = if (loan.kind == FinanceCalendarLoanKind.ANNUITY) contractPayment else monthPayment
    if (amount > 0L) freed += FinanceCalendarFreed(monthShift(ym, 1), loan.id, Kop(amount))
}

private fun closesWithin(balance: Long, rateBp: Int, payment: Long, months: Int): Boolean {
    var bal = balance
    if (bal <= 0L) return true
    if (payment <= 0L) return false
    for (i in 0 until months) {
        val interest = roundMulDiv(bal, rateBp.toLong(), 120_000L)
        if (payment >= bal + interest) return true
        if (payment <= interest) return false
        bal = bal + interest - payment
    }
    return bal <= 0L
}

private fun monthShift(ym: YearMonth, n: Int): YearMonth {
    val z = ym.y * 12 + (ym.m - 1) + n
    return YearMonth(z / 12, z % 12 + 1)
}

/** День ежемесячной досрочки кредита на первое число месяца: свой день сильнее общего, ноль значит общий. */
private fun prepayDayOf(loan: FinanceCalendarLoan, plan: FinanceCalendarPrepayPlan, date: Date): Int? {
    val own = loan.prepayDayOn(date)
    return if (own in 1..31) own else plan.prepayDay
}

/** Схема ежемесячной досрочки кредита: своя схема сильнее общей схемы плана. */
private fun prepayEffectOf(loan: FinanceCalendarLoan, plan: FinanceCalendarPrepayPlan): FinanceCalendarPrepayEffect =
    loan.prepayEffect ?: plan.effect

private fun debtOrder(loans: List<FinanceCalendarLoan>, plan: FinanceCalendarPrepayPlan, ym: YearMonth): Comparator<Int> {
    val queuePos = HashMap<String, Int>()
    plan.queue.forEachIndexed { index, id -> queuePos[id] = index }
    return if (plan.strategy == FinanceCalendarDebtStrategy.RATE) {
        compareByDescending<Int> { loans[it].rateOn(ym.first) }
            .thenBy { queuePos[loans[it].id] ?: Int.MAX_VALUE }
            .thenBy { loans[it].id }
    } else {
        compareBy<Int> { queuePos[loans[it].id] ?: Int.MAX_VALUE }.thenBy { loans[it].id }
    }
}

private fun dailyInterest(loan: FinanceCalendarLoan, balance: Long, from: Date, to: Date): Long {
    if (balance <= 0L || to <= from) return 0L
    val byLength = HashMap<Int, Long>()
    var d = from
    while (d < to) {
        val length = if (Date.isLeap(d.y)) 366 else 365
        byLength[length] = (byLength[length] ?: 0L) + loan.rateOn(d).toLong()
        d = d.plusDays(1)
    }
    return byLength.entries.sumOf { (length, sum) -> roundMulDiv(balance, sum, 10_000L * length) }
}

/**
 * Проценты месяца. Месячная модель повторяет договорную 1/12 (первый платёж открытого не в день
 * платежа и смена ставки внутри периода считаются по дням). Дневная модель всегда считает
 * тело × ставка × дни / база года, отдельно по годам (365 или 366) и участкам ставки.
 */
private fun monthInterest(loan: FinanceCalendarLoan, balance: Long, ym: YearMonth): Kop {
    if (balance <= 0L) return Kop(0)
    val prev = loan.paymentDate(ym.prev())
    val pay = loan.paymentDate(ym)
    val open = loan.startsOn
    if (loan.rateModel == FinanceCalendarRateModel.DAILY || (loan.contract?.dayOn(prev) != loan.contract?.dayOn(pay) && loan.contract?.changes?.any { it.day != null && it.from.ym == ym } == true)) {
        val from = if (open != null && open > prev) open else prev
        return Kop(dailyInterest(loan, balance, from, pay))
    }
    if (open != null && ym == loan.firstPayMonth() && open > prev) {
        return Kop(dailyInterest(loan, balance, open, pay))
    }
    if (loan.rates.any { it.from > prev && it.from < pay }) {
        var sum = 0L
        var days = 0L
        var d = prev
        while (d < pay) {
            sum += loan.rateOn(d).toLong()
            days++
            d = d.plusDays(1)
        }
        return Kop(if (days == 0L) 0L else roundMulDiv(balance, sum, 120_000L * days))
    }
    return Kop(roundMulDiv(balance, loan.rateOn(prev).toLong(), 120_000L))
}
