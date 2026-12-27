package com.wolfpaw.consigliere.core.finance

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.time.ProductionCalendar
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.model.Loan
import com.wolfpaw.consigliere.core.model.LoanId
import com.wolfpaw.consigliere.core.model.PaymentKind
import com.wolfpaw.consigliere.core.model.PrepayEffect
import com.wolfpaw.consigliere.core.model.Profile

/**
 * Итог чистого кредитного генератора: строки календаря и книги, график и сводка по кредитам.
 */
internal data class FinanceProfileLoans(
    val gaps: List<FinanceGap> = emptyList(),
    val entries: List<FinanceCalendarEntry> = emptyList(),
    val operations: List<FinanceOperation> = emptyList(),
    val loans: List<FinanceLoanSummary> = emptyList(),
    val schedule: List<FinanceLoanScheduleRow> = emptyList(),
    /** Весь график от начала плана: нужен вычету, который считает проценты полного года. */
    val allSchedule: List<FinanceLoanScheduleRow> = emptyList(),
    /** Освободившиеся платежи закрытых кредитов: с месяца from платёж больше не платится. */
    val freed: List<FinanceCalendarFreed> = emptyList(),
)

/**
 * Какой план досрочки получает кредитный генератор.
 *
 * [NORMAL] обычный расчёт: ежемесячная досрочка профиля и снежный ком как записано.
 * [QUEUE] дорога очередей: только адресные суммы месяца, снежный ком и общая сумма выключены,
 * иначе одни и те же деньги ушли бы дважды. [GROWTH_BASE] базовый график без адресной досрочки:
 * по нему считается прирост суммы на цели (`FREED` и `AFTER_CLOSE`).
 */
internal enum class FinanceLoanMode { NORMAL, QUEUE, GROWTH_BASE }

/** Сколько месяцев от [from] до [to] включительно. */
private fun monthSpan(from: YearMonth, to: YearMonth): Int =
    (to.y - from.y) * 12 + (to.m - from.m) + 1

private val bankCalendar by lazy { ProductionCalendar.russia() }
private val rollingBanks = setOf("сбер", "сбербанк", "сбера", "сбербанка", "sber", "sberbank", "втб", "втб24", "vtb", "vtb24")
private val bankWords = Regex("[^а-яёa-z0-9]+")

/** Для других банков правило задаёт сам владелец, без догадок по платёжному счёту. */
fun loanWorkdayDefault(name: String): Boolean = name.lowercase().split(bankWords).any { it in rollingBanks }

/** Федеральный календарь банка не зависит от личного рабочего графика. */
fun loanDebitDate(contract: Date, shift: Boolean, calendar: ProductionCalendar = ProductionCalendar.russia()): Date {
    if (!shift) return contract
    var date = contract
    while (!calendar.isWorkday(date)) date = date.plusDays(1L)
    return date
}

/** Остаток тела кредита на конец дня [date] по строкам графика из [FinanceCalendarDebt]. */
private fun loanBalanceOn(loan: Loan, rows: List<FinanceCalendarLoanMonth>, date: Date): Kop {
    val opened = loan.startsOn
    if (opened != null && date < opened) return Kop(0)
    val last = rows.lastOrNull { it.date <= date }
    if (last != null) return last.closing
    if (rows.isEmpty()) return loan.balance
    return rows.first().opening
}

/**
 * Чистый генератор кредитов из [Profile]: Profile -> FinanceCalendarLoan -> FinanceCalendarDebt.
 *
 * Старый расчёт не вызывается. [FinanceCalendarDebt.run] получает договоры с первого месяца плана
 * [planStart] (остаток [Loan.balance] задан на его начало) и строит график до последнего месяца
 * горизонта [calcLast]: так же устроены зарплата и книга. Поэтому прошлые платежи входят в книгу
 * и сверки, а остаток на [asOf] это закрытие последнего платежа не позже этой даты (до первого
 * платежа - начальный остаток, до даты открытия [Loan.startsOn] - ноль).
 *
 * Поддержаны один или несколько простых кредитов: аннуитет или дифференцированный платёж
 * ([Loan.kind], [Loan.termMonths]), ставка и история ставок, а также история платежа [Loan.terms]:
 * договорный платёж аннуитета берётся на дату платежа по последней записи не позже неё
 * ([Loan.paymentOn]); день платежа, [Loan.startsOn]. Проценты, тело и
 * остаток считает FinanceCalendarDebt: месячная ставка 1/12, дневная база года у первого платежа
 * открытого не в день платежа кредита. Платёж месяца уменьшает счёт кредита [Loan.account]
 * в календаре, книге, сверках и доступности; проценты и тело видны в строках снимка.
 *
 * Снежный ком действует как в профиле по умолчанию: пока [Profile.snowball] включён, а
 * ежемесячная досрочка равна нулю, освободившийся платёж закрытого кредита идёт в досрочку
 * следующего в порядке списка [Profile.loans] ([Profile.strategy] = custom и пустой
 * [Profile.prepayOrder]), на день [Profile.prepayDay] и с [Profile.prepayEffect]. Строка досрочки
 * тоже попадает в календарь и книгу отдельной ссылкой.
 * Свой день досрочки [Loan.prepayDay] и минимальная частичная досрочка [Loan.prepayMinimum]
 * поддержаны: день переносит досрочку и поправку процентов, а сумма меньше минимума не платится
 * и переносится на следующий месяц (как в FinanceCalendarDebt).
 * Общий план досрочки из профиля тоже поддержан: день [Profile.prepayDay] 1..31 и стратегия
 * [Profile.strategy] `custom` (сначала [Profile.prepayOrder], дальше порядок кредитов в профиле),
 * `rate` (сначала самый дорогой долг), `small` (сначала меньший остаток) или `free` (сначала
 * меньший остаток, делённый на платёж). Регулярная сумма [Profile.prepay] идёт с месяца
 * [Profile.prepayFrom], а [Profile.prepayEffect] выбирает, что уменьшает досрочка: срок или
 * платёж. Свой день, минимум и схема у кредита по-прежнему сильнее общих.
 * История [Loan.changes] поддержана для этих двух полей: смена дня или минимума с даты
 * действует с первого числа следующего месяца (первое число месяца должно быть не раньше даты).
 * Своя схема досрочки [Loan.prepayEffect] поддержана: сохраняет платёж и срок или пересчитывает
 * платёж при сохранении срока.
 *
 * Всё остальное не молчит: отсрочка месяца, кредитные каникулы, закрытие рефинансированием,
 * история изменений [Loan.changes] дают blocking gap
 * [FinanceGapCode.LOAN_OUT_OF_SLICE].
 * Разовые досрочки и очереди по-прежнему отсекают общие проверки профиля в projectFinance.
 */
internal fun profileLoans(
    profile: Profile,
    planStart: YearMonth,
    walkStart: YearMonth,
    asOf: Date,
    calcLast: YearMonth,
    mode: FinanceLoanMode = FinanceLoanMode.NORMAL,
    assigned: Map<YearMonth, Map<String, Kop>> = emptyMap(),
    /** Потолок регулярной досрочки по месяцам от политики нехватки (FinanceShortage). */
    prepayCap: Map<YearMonth, Kop> = emptyMap(),
    /** Остаток месяца политики PREPAY: отдельный бюджет досрочки месяца (FinanceRemainder). */
    remainder: Map<YearMonth, Kop> = emptyMap(),
): FinanceProfileLoans {
    if (profile.loans.isEmpty()) return FinanceProfileLoans()
    val gaps = ArrayList<FinanceGap>()

    fun gap(detail: String) {
        gaps += FinanceGap(code = FinanceGapCode.LOAN_OUT_OF_SLICE, blocking = true, detail = detail)
    }

    if (profile.strategy !in FINANCE_PREPAY_STRATEGIES) {
        gap("стратегия досрочки ${profile.strategy} не входит в срез")
    }
    if (profile.prepay.v < 0L) gap("ежемесячная досрочка отрицательная: ${profile.prepay.v}")

    val accountIds = profile.accounts.mapTo(HashSet()) { it.id.v }
    val seen = HashSet<String>()
    val rules = ArrayList<FinanceCalendarLoan>()
    val accountsByLoan = HashMap<String, String>()
    val sourceByLoan = HashMap<String, Loan>()
    for (loan in profile.loans) {
        val key = loan.id.v
        if (key.isBlank()) {
            gap("кредит: пустой идентификатор")
            continue
        }
        if (!seen.add(key)) {
            gap("кредит $key: повтор идентификатора")
            continue
        }
        var ok = true
        fun bad(detail: String) {
            gap("кредит $key: $detail")
            ok = false
        }
        if (loan.balance.v < 0L) bad("остаток отрицательный")
        if (loan.rateBp.v < 0) bad("ставка отрицательная")
        if (loan.payment.v < 0L) bad("платёж отрицательный")
        val account = loan.account
        if (account == null) {
            bad("счёт не задан")
        } else if (account.v !in accountIds) {
            bad("счёт ${account.v} не входит в срез")
        }
        if (loan.terms.any { it.payment.v < 0L }) bad("отрицательный платёж в истории")
        if (loan.terms.any { it.rateBp.v < 0 }) bad("отрицательная ставка в истории")
        if (loan.skipMonths.isNotEmpty()) bad("отсрочка платежа не входит в срез")
        if (loan.graceFrom != null || loan.graceMonths != 0) bad("кредитные каникулы не входят в срез")
        if (loan.closedOn != null) bad("закрытие рефинансированием не входит в срез")
        for (change in loan.changes) {
            val other = change.day != null || change.kind != null || change.termMonths != null ||
                change.graceFrom != null || change.graceMonths != null || change.prepayEffect != null ||
                change.mortgage != null || change.view != null || change.skipMonths != null
            if (other) bad("история изменений условий не входит в срез")
            if (change.prepayDay != null && change.prepayDay !in 0..31) {
                bad("история изменений: свой день досрочки вне месяца")
            }
            if (change.prepayMinimum != null && change.prepayMinimum.v < 0L) {
                bad("история изменений: минимальная досрочка отрицательная")
            }
        }
        if (loan.prepayMinimum.v < 0L) bad("минимальная досрочка отрицательная")
        if (loan.prepayDay !in 0..31) bad("свой день досрочки вне месяца")
        if (!ok || account == null) continue
        val kind = when (loan.kind) {
            PaymentKind.ANNUITY -> FinanceCalendarLoanKind.ANNUITY
            PaymentKind.DIFFERENTIATED -> FinanceCalendarLoanKind.DIFFERENTIATED
        }
        rules += FinanceCalendarLoan(
            id = key,
            balance = loan.balance,
            rateBp = loan.rateBp.v,
            payment = loan.payment,
            day = loan.day,
            termMonths = loan.termMonths,
            kind = kind,
            startsOn = loan.startsOn,
            rates = loan.terms.sortedBy { it.from }.map { FinanceCalendarRateTerm(it.from, it.rateBp.v) },
            payments = loan.terms.sortedBy { it.from }.map { FinanceCalendarPaymentTerm(it.from, it.payment) },
            prepayMinimum = loan.prepayMinimum,
            prepayDay = loan.prepayDay,
            prepayEffect = when (loan.prepayEffect) {
                null -> null
                PrepayEffect.TERM -> FinanceCalendarPrepayEffect.TERM
                PrepayEffect.PAYMENT -> FinanceCalendarPrepayEffect.PAYMENT
            },
            prepayMinimums = loan.changes
                .mapNotNull { change -> change.prepayMinimum?.let { FinanceCalendarPrepayMinimumTerm(change.from, it) } }
                .sortedBy { it.from },
            prepayDays = loan.changes
                .mapNotNull { change -> change.prepayDay?.let { FinanceCalendarPrepayDayTerm(change.from, it) } }
                .sortedBy { it.from },
        )
        accountsByLoan[key] = account.v
        sourceByLoan[key] = loan
    }
    if (gaps.isNotEmpty()) return FinanceProfileLoans(gaps = gaps.toList())

    val horizon = monthSpan(planStart, calcLast)
    require(horizon >= 1) { "кредитный горизонт пуст: $planStart..$calcLast" }
    // Порядок долгов по стратегии профиля для ежемесячной досрочки и снежного кома. Суммы
    // считаются по исходным условиям, как старый prepayOrder: small по остатку, free по числу
    // месяцев до закрытия (остаток * 1000 / платёж), custom по prepayOrder и дальше по профилю.
    val prepayQueue: List<String> = when (profile.strategy) {
        "small" -> profile.loans.sortedBy { it.balance.v }.map { it.id.v }
        "free" -> profile.loans.sortedBy { l ->
            val p = l.payment.v
            if (p > 0L) l.balance.v * 1000L / p else Long.MAX_VALUE
        }.map { it.id.v }
        "custom" -> {
            val ids = profile.loans.map { it.id.v }
            val named = profile.prepayOrder.map { it.v }.filter { it in ids }.distinct()
            named + ids.filter { it !in named }
        }
        else -> profile.loans.map { it.id.v }
    }
    val monthlyEffect = when (profile.prepayEffect) {
        PrepayEffect.TERM -> FinanceCalendarPrepayEffect.TERM
        PrepayEffect.PAYMENT -> FinanceCalendarPrepayEffect.PAYMENT
    }
    // custom без своего порядка: кредиты идут как записаны в профиле; rate: по ставке на месяц.
    val strategy = if (profile.strategy == "rate") FinanceCalendarDebtStrategy.RATE
    else FinanceCalendarDebtStrategy.QUEUE
    val plan = when (mode) {
        FinanceLoanMode.NORMAL -> FinanceCalendarPrepayPlan(
            monthly = profile.prepay,
            from = profile.prepayFrom,
            effect = monthlyEffect,
            snowball = profile.snowball,
            strategy = strategy,
            queue = prepayQueue,
            prepayDay = profile.prepayDay,
            cap = prepayCap,
            remainder = remainder,
        )
        // Дорога целей: только адресные суммы, без снежного кома и общей досрочки.
        FinanceLoanMode.QUEUE -> FinanceCalendarPrepayPlan(
            monthly = Kop(0),
            effect = monthlyEffect,
            snowball = false,
            strategy = strategy,
            queue = prepayQueue,
            prepayDay = profile.prepayDay,
            assigned = assigned,
        )
        // Базовый график для прироста: без адресной досрочки, снежный ком как в профиле.
        FinanceLoanMode.GROWTH_BASE -> FinanceCalendarPrepayPlan(
            monthly = Kop(0),
            effect = FinanceCalendarPrepayEffect.TERM,
            snowball = profile.snowball,
            strategy = strategy,
            queue = rules.map { it.id },
            prepayDay = profile.prepayDay,
        )
    }
    val run = FinanceCalendarDebt.run(rules, planStart, horizon, plan)
    // Проценты и разбивку платежа оставляем на договорном графике. Меняется только
    // исполнение платежа. Ключ и месяц договора сохраняются и после перехода года.
    val calendar = bankCalendar
    val rolling = profile.loans.filter { it.nextWorkday ?: loanWorkdayDefault(it.name) }
        .mapTo(HashSet()) { it.id.v }
    val facts = FinanceFacts.resolve(profile, planStart, calcLast).filter { it.ref.startsWith("loan:") }
        .associateBy { it.ref }
    val paymentRows = run.rows.map { row ->
        if (row.payment.v <= 0L) return@map row
        val fact = facts["loan:${row.loanId}:${row.ym}"]
        val debit = fact?.newDate ?: loanDebitDate(row.date, row.loanId in rolling, calendar)
        if (debit == row.date) row else row.copy(date = debit)
    }

    val entries = ArrayList<FinanceCalendarEntry>()
    val operations = ArrayList<FinanceOperation>()
    for ((index, row) in paymentRows.withIndex()) {
        val account = accountsByLoan[row.loanId] ?: continue
        val loan = sourceByLoan[row.loanId] ?: continue
        if (row.payment.v > 0L) {
            val ref = "loan:${row.loanId}:${row.ym}"
            val contract = run.rows[index].date
            val title = "Платёж: ${loan.name}" + if (contract == row.date) "" else
                " (по графику " + contract.d.toString().padStart(2, '0') + "." +
                    contract.m.toString().padStart(2, '0') + ")"
            operations += FinanceOperation(
                id = ref,
                kind = FinanceOperationKind.EXPENSE,
                date = row.date,
                postings = listOf(FinancePosting(account, own = Kop(-row.payment.v))),
                purpose = title,
            )
            if (row.date.ym in walkStart..calcLast) {
                entries += FinanceCalendarEntry(row.date, Kop(-row.payment.v), ref, row.ym, title)
            }
        }
        if (row.prepay.v > 0L) {
            // Разовых досрочек в срезе нет: остаток строки это досрочка снежного кома в общий день.
            val ownDay = rules.first { it.id == row.loanId }.prepayDayOn(row.ym.first)
            val day = if (ownDay in 1..31) ownDay else profile.prepayDay
            val date = row.ym.day(day)
            val ref = "loanprepay:${row.loanId}:${row.ym}"
            val title = "Досрочно: ${loan.name}"
            operations += FinanceOperation(
                id = ref,
                kind = FinanceOperationKind.EXPENSE,
                date = date,
                postings = listOf(FinancePosting(account, own = Kop(-row.prepay.v))),
                purpose = title,
            )
            if (row.ym >= walkStart) {
                entries += FinanceCalendarEntry(date, Kop(-row.prepay.v), ref, row.ym, title)
            }
        }
    }
    entries.sortWith(compareBy({ it.date }, { it.ref }))

    fun scheduleRow(row: FinanceCalendarLoanMonth): FinanceLoanScheduleRow =
        FinanceLoanScheduleRow(
            ym = row.ym,
            loanId = LoanId(row.loanId),
            date = row.date,
            opening = row.opening,
            interest = row.interest,
            payment = row.payment,
            principal = row.principal,
            prepaid = row.prepay,
            closing = row.closing,
            closed = row.closed,
            uncovered = row.uncovered,
            queueLeft = row.queueLeft,
            policy = row.policy,
        )
    val allSchedule = paymentRows.map { scheduleRow(it) }
    // Для повторного расчёта очереди нужны и предыдущие месяцы, иначе уже назначенная
    // досрочка исчезает из остатка тела долга на границе месяца.
    val queueStart = profile.goalsFrom?.let { maxOf(profile.startMonth, it) } ?: walkStart
    val schedule = allSchedule.filter { maxOf(it.ym, it.date.ym) >= minOf(walkStart, queueStart) }
    val scheduleByLoan = schedule.groupBy { it.loanId.v }
    val summaries = rules.map { rule ->
        val loan = sourceByLoan.getValue(rule.id)
        val rows = scheduleByLoan[rule.id].orEmpty()
        val totals = if (rows.isEmpty()) {
            FinanceLoanTotals()
        } else {
            FinanceLoanTotals(
                opening = rows.first().opening,
                closing = rows.last().closing,
                payment = Kop(rows.sumOf { it.payment.v }),
                principal = Kop(rows.sumOf { it.principal.v }),
                interest = Kop(rows.sumOf { it.interest.v }),
                prepaid = Kop(rows.sumOf { it.prepaid.v }),
                uncovered = Kop(rows.sumOf { it.uncovered.v }),
            )
        }
        FinanceLoanSummary(
            id = loan.id,
            name = loan.name,
            balanceOn = loanBalanceOn(loan, paymentRows.filter { it.loanId == rule.id }, asOf),
            rateBp = rule.rateOn(asOf),
            payment = rule.paymentOn(asOf),
            day = loan.day,
            kind = rule.kind,
            closedOn = paymentRows.firstOrNull { it.loanId == rule.id && it.closed }?.let { maxOf(it.ym, it.date.ym) },
            totals = totals,
        )
    }

    return FinanceProfileLoans(
        entries = entries,
        operations = operations,
        loans = summaries,
        schedule = schedule,
        allSchedule = allSchedule,
        freed = run.freed,
    )
}

/** Стратегии досрочки профиля, которые понимает чистый кредитный генератор. */
private val FINANCE_PREPAY_STRATEGIES = setOf("custom", "rate", "small", "free")
