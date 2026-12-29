package com.wolfpaw.consigliere.core.finance

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.fmtRub
import com.wolfpaw.consigliere.core.roundMulDiv

/** Тип операции по карте. Льгота есть только у покупки, остальные виды её не получают. */
enum class FinanceCreditOpType { PURCHASE, PAYMENT, REFUND, CASH_WITHDRAWAL, FEE }

/** Вид долга. Порядок значений задаёт очередность погашения по умолчанию. */
enum class FinanceCreditDebtKind { INTEREST, FEE, CASH_WITHDRAWAL, PURCHASE, ADJUSTMENT, OTHER }

/**
 * Правило процентов после пропуска срока льготы. Сейчас задано только явное правило:
 * проценты идут с интервала, начинающегося в дату срока [FinanceCreditGroup.dueOn].
 * null в условиях означает, что правило договора неизвестно и проценты не выдумываются.
 */
enum class FinanceCreditGraceLoss { FROM_DUE_DATE }

/**
 * Версия условий карты, действующая с даты [from].
 *
 * Сроки выписок и покупок из [statementDay], [minimumDay] и [graceMonths] не выводятся:
 * дата возврата задаётся у группы и операции явно, чтобы не придумывать календарь банка.
 * [dayBasis] - база дней в году для ставки; 365 по умолчанию является предпосылкой теста.
 * [repaymentOrder] - договорная очередность видов долга, первое место гасится первым.
 * [cashAnnualRateBp] - отдельная ставка для наличных, комиссии и перевода с карты; null значит
 * та же ставка [annualRateBp]. Обнуление ставки снятия -- это явный ноль, а не «как обычные».
 * [cashGraceUntil] - последний день льготы на снятие: с этой даты снятие приносит проценты;
 * null значит льгота на снятие не задана или уже не действует.
 */
data class FinanceCreditTerms(
    val from: Date,
    val limit: Kop,
    val annualRateBp: Int = 0,
    val dayBasis: Int = 365,
    val minPercentBp: Int = 0,
    val minFixed: Kop = Kop(0),
    val statementDay: Int? = null,
    val minimumDay: Int? = null,
    val graceMonths: Int? = null,
    val graceLoss: FinanceCreditGraceLoss? = null,
    val repaymentOrder: List<FinanceCreditDebtKind> = FinanceCreditDebtKind.values().toList(),
    val cashAnnualRateBp: Int? = null,
    val cashGraceUntil: Date? = null,
) {
    init {
        require(limit.v >= 0L) { "лимит не может быть отрицательным" }
        require(annualRateBp >= 0) { "ставка не может быть отрицательной" }
        require(dayBasis > 0) { "база дней должна быть положительной" }
        require(minPercentBp >= 0) { "процент минимума не может быть отрицательным" }
        require(minFixed.v >= 0L) { "фиксированный минимум не может быть отрицательным" }
        require(statementDay == null || statementDay in 1..31) { "день выписки вне месяца" }
        require(minimumDay == null || minimumDay in 1..31) { "день минимума вне месяца" }
        require(graceMonths == null || graceMonths >= 0) { "срок льготы не может быть отрицательным" }
        require(cashAnnualRateBp == null || cashAnnualRateBp >= 0) { "ставка снятия не может быть отрицательной" }
    }

    companion object {
        /**
         * Условия карты из выписки ТЗ 10.1: лимит 100 000, ставка 29,90%, режим три месяца,
         * день выписки 1, день минимума 25, параметры 5% и 3 000. Сроки льготы и правило
         * процентов при её потере не заданы: их надо брать из договора или выписки.
         */
        fun exported(from: Date): FinanceCreditTerms = FinanceCreditTerms(
            from = from,
            limit = Kop(10_000_000),
            annualRateBp = 2_990,
            dayBasis = 365,
            minPercentBp = 500,
            minFixed = Kop(300_000),
            statementDay = 1,
            minimumDay = 25,
            graceMonths = 3,
        )
    }
}

/**
 * Операция на дату [date]. Для покупки [dueOn] - срок возврата по льготе.
 * [grace] null означает участие покупки в льготе по умолчанию; для наличных, комиссии,
 * возврата и взноса льгота не бывает и явное true запрещено.
 * [priority] - явный номер погашения группы; null означает место её вида в [FinanceCreditTerms.repaymentOrder].
 */
data class FinanceCreditOperation(
    val date: Date,
    val type: FinanceCreditOpType,
    val amount: Kop,
    val dueOn: Date? = null,
    val grace: Boolean? = null,
    val priority: Int? = null,
) {
    init {
        require(amount.v > 0L) { "сумма операции должна быть положительной" }
        require(!(grace == true && type != FinanceCreditOpType.PURCHASE)) { "льгота не применима к операции $type" }
        require(dueOn == null || type == FinanceCreditOpType.PURCHASE) { "срок льготы задаётся только покупке" }
    }
}

/**
 * Остаток долга по группе: [formedOn] - дата формирования, [kind] - вид долга,
 * [dueOn] - срок (для покупки срок льготы), [graceEligible] - участвует ли группа в льготе,
 * [priority] - порядок погашения (null: по виду долга из условий).
 */
data class FinanceCreditGroup(
    val id: Long,
    val formedOn: Date,
    val kind: FinanceCreditDebtKind,
    val principal: Kop,
    val dueOn: Date? = null,
    val graceEligible: Boolean = false,
    val priority: Int? = null,
    /** Срок покупки восстановлен по сверке, пока нет более точных данных. */
    val estimatedGrace: Boolean = false,
) {
    init {
        require(id >= 0L) { "id группы не может быть отрицательным" }
        require(principal.v > 0L) { "остаток группы должен быть положительным" }
        require(!graceEligible || kind == FinanceCreditDebtKind.PURCHASE) { "льгота бывает только у покупки" }
    }
}

/** Обязательный минимум по выписке: сколько уже зачтено и сколько осталось. */
data class FinanceCreditMinimum(
    val amount: Kop,
    val dueOn: Date,
    val paid: Kop = Kop(0),
) {
    init {
        require(amount.v > 0L) { "минимум должен быть положительным" }
        require(paid.v >= 0L && paid.v <= amount.v) { "зачтённая часть минимума вне суммы" }
    }

    val remaining: Kop get() = Kop(amount.v - paid.v)
}

/** Назначенное «закрыть весь долг» на дату [on]. Намерение переживает сверку карты. */
data class FinanceCreditFullPayoff(val on: Date)

/**
 * Состояние карты: регистры лимита лежат в [terms] (версии с даты), собственная переплата [own],
 * долг разложен на [groups] и [minimums], [holds] - блокировки, [bankAvailable] - отдельное
 * банковское значение доступного, если оно известно. [asOf] - дата, по которую учтены все
 * операции и проценты. [groupsKnown] false означает, что состав групп долга неизвестен и
 * обещать льготный срок нельзя. [lastStatementDebt] и [lastStatementOn] - отдельный регистр
 * долга последней выписки и даты её формирования, он не меняется от текущих платежей.
 */
data class FinanceCreditState(
    val terms: List<FinanceCreditTerms>,
    val asOf: Date,
    val groups: List<FinanceCreditGroup> = emptyList(),
    val own: Kop = Kop(0),
    val holds: Kop = Kop(0),
    val bankAvailable: Kop? = null,
    val minimums: List<FinanceCreditMinimum> = emptyList(),
    val fullPayoffs: List<FinanceCreditFullPayoff> = emptyList(),
    val groupsKnown: Boolean = true,
    val lastStatementDebt: Kop? = null,
    val lastStatementOn: Date? = null,
) {
    init {
        require(own.v >= 0L) { "своя переплата не может быть отрицательной" }
        require(holds.v >= 0L) { "блокировки не могут быть отрицательными" }
        require(bankAvailable == null || bankAvailable.v >= 0L) { "банковский остаток не может быть отрицательным" }
        require(groups.all { it.principal.v > 0L }) { "нулевые группы надо убирать" }
        require(groups.map { it.id }.distinct().size == groups.size) { "id групп должны быть разными" }
        require(terms.map { it.from }.distinct().size == terms.size) { "версии условий должны иметь разные даты" }
        require(fullPayoffs.map { it.on }.distinct().size == fullPayoffs.size) { "дата полного погашения не должна повторяться" }
        require(lastStatementDebt == null || lastStatementDebt.v >= 0L) { "долг выписки не может быть отрицательным" }
    }
}

/** Причина, по которой сумму нельзя честно посчитать. */
enum class FinanceCreditUnknown {
    NO_TERMS,
    GROUPS_UNKNOWN,
    GRACE_DUE_UNKNOWN,
    GRACE_RULE_UNKNOWN,
    GRACE_LOST,

    /** Нужна выписка: её долг и дата минимума в профиле не хранятся, формула без них не считается. */
    STATEMENT_UNKNOWN,
}

/** Отказ провести операцию по строгой проверке лимита. Реальные операции профиля могут разрешать превышение флагом allowOverLimit. */
enum class FinanceCreditDecline { OVER_LIMIT }

/**
 * Результат изменения книги. [accepted] false, если операция не проведена: либо не хватает
 * условий ([unknown]), либо превышен доступный лимит ([declined]).
 */
data class FinanceCreditResult(
    val state: FinanceCreditState,
    val unknown: FinanceCreditUnknown? = null,
    val declined: FinanceCreditDecline? = null,
) {
    val accepted: Boolean get() = unknown == null && declined == null
}

/** Сумма с датой и причиной, почему она не рассчитана. */
data class FinanceCreditAmount(
    val amount: Kop? = null,
    val dueOn: Date? = null,
    val unknown: FinanceCreditUnknown? = null,
) {
    val calculated: Boolean get() = amount != null && unknown == null
}

/** Деньги, которые будут доступны на дату [on] для возврата долга. */
data class FinanceCreditFunds(val on: Date, val amount: Kop) {
    init { require(amount.v >= 0L) { "деньги не могут быть отрицательными" } }
}

/**
 * Явно введённая из выписки сумма для льготы: сколько нужно вернуть к дате [dueOn].
 *
 * Это не группа долга и не обязательный минимум: состав долга по-прежнему неизвестен.
 * Несколько нужд складываются как части долга со своими сроками. Сумма уже считается остатком
 * из выписки, поэтому платежи её не уменьшают: после оплаты человек вводит новую сумму.
 */
data class FinanceCreditGraceNeed(val amount: Kop, val dueOn: Date) {
    init {
        require(amount.v > 0L) { "сумма для льготы должна быть положительной" }
    }
}

/** Первая нехватка денег к сроку льготы. dueOn null и shortfall 0 означают, что нехватки нет. */
data class FinanceCreditShortfall(
    val dueOn: Date? = null,
    val shortfall: Kop = Kop(0),
    val need: Kop = Kop(0),
    val funded: Kop = Kop(0),
    val unknown: FinanceCreditUnknown? = null,
) {
    val calculated: Boolean get() = unknown == null
}

enum class FinanceCreditLimitCause { BUDGET, BANK_LIMIT, GRACE_RETURN }

/**
 * Предел покупки. [maxAmount] null означает, что срок льготы не рассчитан; при этом
 * бюджетный и банковский пределы всё равно доступны в [budgetLimit], [bankLimit] и [withoutGrace].
 * [returnLimit] - сколько свободных денег остаётся на возврат к сроку льготы после остальных платежей.
 */
data class FinanceCreditGraceQuote(
    val maxAmount: Kop?,
    val graceUntil: Date?,
    val budgetLimit: Kop,
    val bankLimit: Kop,
    val returnLimit: Kop?,
    val limitedBy: FinanceCreditLimitCause? = null,
    val unknown: FinanceCreditUnknown? = null,
) {
    /** Бюджетный и банковский предел без обещания льготы. */
    val withoutGrace: Kop get() = Kop(minOf(budgetLimit.v, bankLimit.v))

    val text: String
        get() = if (maxAmount != null) "С сохранением льготы до ${rubText(maxAmount)}" else "Срок льготы не рассчитан"

    /** Сколько ещё нужно копеек сверх предела; null, если предел не рассчитан. */
    fun shortfallFor(amount: Kop): Kop? =
        maxAmount?.let { Kop(maxOf(0L, amount.v - it.v)) }
}

/** Можно ли использовать лимит карты для нужного платежа. null в условиях - не подтверждено. */
enum class FinanceCreditInterceptionStatus { CREDIT_USABLE, CREDIT_NOT_USABLE, CREDIT_NOT_CONFIRMED }

/**
 * Перехват дефицита. [hypotheticalUncovered] - только арифметика: дефицит минус весь лимит.
 * [uncovered] считается по [usableCredit], который равен нулю, пока перевод кредитных средств
 * не разрешён явно. [cost] - известные комиссия и проценты за использование лимита.
 */
data class FinanceCreditInterception(
    val shortage: Kop,
    val availableLimit: Kop,
    val cost: Kop,
    val usableCredit: Kop,
    val uncovered: Kop,
    val hypotheticalUncovered: Kop,
    val status: FinanceCreditInterceptionStatus,
)

/**
 * Ядро кредитки по ТЗ 2.0, раздел 10. Деньги только в копейках [Kop], проценты в базисных пунктах.
 *
 * Все операции идут по датам: перед операцией проценты начисляются по дату операции. Условия
 * выбираются по дате из версий [FinanceCreditState.terms]. Неполные данные дают unknown, а не
 * придуманный срок или процент. Баланс не уходит в минус, по умолчанию покупка сверх доступного отклоняется.
 */
object FinanceCredit {
    /** Условия, действующие на дату [on]: последняя версия с [FinanceCreditTerms.from] не позже даты. */
    fun termsOn(state: FinanceCreditState, on: Date): FinanceCreditTerms? =
        state.terms.filter { it.from <= on }.maxByOrNull { it.from }

    /** Сумма тела долга: покупки, наличные, правки сверки и прочее, кроме процентов и комиссий. */
    fun principalDebt(state: FinanceCreditState): Kop =
        Kop(state.groups.filter { it.kind != FinanceCreditDebtKind.INTEREST && it.kind != FinanceCreditDebtKind.FEE }.sumOf { it.principal.v })

    fun interestDebt(state: FinanceCreditState): Kop =
        Kop(state.groups.filter { it.kind == FinanceCreditDebtKind.INTEREST }.sumOf { it.principal.v })

    fun feesDebt(state: FinanceCreditState): Kop =
        Kop(state.groups.filter { it.kind == FinanceCreditDebtKind.FEE }.sumOf { it.principal.v })

    /** Весь долг на дату [FinanceCreditState.asOf]: тело, проценты и комиссии. */
    fun totalDebt(state: FinanceCreditState): Kop = Kop(state.groups.sumOf { it.principal.v })

    /**
     * Доступный кредит: лимит минус весь долг плюс своя переплата минус блокировки, не ниже нуля.
     * Если состав групп неизвестен, возвращается только сохранённое банковское значение или null.
     */
    fun available(state: FinanceCreditState): Kop? {
        if (!state.groupsKnown) return state.bankAvailable
        val terms = termsOn(state, state.asOf) ?: return null
        val raw = terms.limit.v - totalDebt(state).v + state.own.v - state.holds.v
        return Kop(maxOf(0L, raw))
    }

    /**
     * Долг из банковского доступного: лимит минус доступное. Работает только без своей переплаты
     * и без неучтённых блокировок. Иначе null: банковское значение надо хранить отдельно.
     */
    fun debtFromBankAvailable(
        limit: Kop,
        bankAvailable: Kop,
        own: Kop = Kop(0),
        holds: Kop = Kop(0),
    ): Kop? {
        require(limit.v >= 0L && bankAvailable.v >= 0L && own.v >= 0L && holds.v >= 0L) { "отрицательные регистры" }
        if (own.v != 0L || holds.v != 0L) return null
        val debt = limit.v - bankAvailable.v
        return if (debt < 0L) null else Kop(debt)
    }

    /** Сумма обязательного минимума по долгу выписки: максимум из процента и фиксированной части. */
    fun minimumPayment(statementDebt: Kop, terms: FinanceCreditTerms): Kop {
        require(statementDebt.v >= 0L) { "долг выписки не может быть отрицательным" }
        val percent = roundMulDiv(statementDebt.v, terms.minPercentBp.toLong(), 10_000L)
        return Kop(maxOf(terms.minFixed.v, percent))
    }

    /** Сколько обязательных минимумов ещё не зачтено. Минимум не прибавляется к сумме для льготы. */
    fun minimumRemaining(state: FinanceCreditState): Kop = Kop(state.minimums.sumOf { it.remaining.v })

    /**
     * Начислить проценты по всем процентным группам с [FinanceCreditState.asOf] по дату [to].
     * Покупка в льготе не получает процентов до своего срока включительно; наличные, комиссия
     * и покупка вне льготы процентные с первого дня. Комиссия и начисленные проценты процентов
     * на себя не дают. Если срок или правило после срока неизвестны, возвращается неизменное
     * состояние с причиной unknown.
     */
    fun accrue(state: FinanceCreditState, to: Date): FinanceCreditResult {
        require(to >= state.asOf) { "дата начисления раньше уже учтённой даты" }
        if (to == state.asOf) return FinanceCreditResult(state)
        val startDay = state.asOf.epochDay
        val endDay = to.epochDay
        // Одинаковые ставка, отрезок и база считаются одной суммой тела: округление до копейки
        // делается один раз на отрезок, как в договорном расчёте, а не на каждую группу долга.
        val buckets = LinkedHashMap<Triple<Int, Long, Int>, Long>()
        for (group in state.groups) {
            if (group.kind == FinanceCreditDebtKind.INTEREST || group.kind == FinanceCreditDebtKind.FEE) continue
            var fromDay = startDay
            if (group.kind == FinanceCreditDebtKind.CASH_WITHDRAWAL) {
                val cashGraceDay = termsOn(state, Date.fromEpochDay(startDay))?.cashGraceUntil?.epochDay
                if (cashGraceDay != null) fromDay = maxOf(fromDay, cashGraceDay)
            }
            if (group.graceEligible) {
                val due = group.dueOn ?: return FinanceCreditResult(state, unknown = FinanceCreditUnknown.GRACE_DUE_UNKNOWN)
                val dueDay = due.epochDay
                if (endDay <= dueDay) continue
                val lossTerms = termsOn(state, due) ?: return FinanceCreditResult(state, unknown = FinanceCreditUnknown.NO_TERMS)
                if (lossTerms.graceLoss == null) {
                    return FinanceCreditResult(state, unknown = FinanceCreditUnknown.GRACE_RULE_UNKNOWN)
                }
                fromDay = maxOf(fromDay, dueDay)
                if (fromDay >= endDay) continue
            }
            if (fromDay >= endDay) continue
            val cuts = ArrayList<Long>()
            cuts += fromDay
            for (version in state.terms) {
                val day = version.from.epochDay
                if (day > fromDay && day < endDay) cuts += day
            }
            cuts += endDay
            cuts.sort()
            for (i in 0 until cuts.size - 1) {
                val a = cuts[i]
                val b = cuts[i + 1]
                if (b <= a) continue
                val version = termsOn(state, Date.fromEpochDay(a))
                    ?: return FinanceCreditResult(state, unknown = FinanceCreditUnknown.NO_TERMS)
                val days = b - a
                val rateBp = if (group.kind == FinanceCreditDebtKind.CASH_WITHDRAWAL) {
                    version.cashAnnualRateBp ?: version.annualRateBp
                } else {
                    version.annualRateBp
                }
                val key = Triple(rateBp, days, version.dayBasis)
                buckets[key] = (buckets[key] ?: 0L) + group.principal.v
            }
        }
        var interest = 0L
        for ((key, principal) in buckets) {
            val (rateBp, days, dayBasis) = key
            interest += roundMulDiv(principal, rateBp.toLong() * days, 10_000L * dayBasis)
        }
        var next = state.copy(asOf = to)
        if (interest > 0L) {
            val id = (next.groups.maxOfOrNull { it.id } ?: 0L) + 1L
            next = next.copy(
                groups = next.groups + FinanceCreditGroup(
                    id = id,
                    formedOn = to,
                    kind = FinanceCreditDebtKind.INTEREST,
                    principal = Kop(interest),
                ),
            )
        }
        return FinanceCreditResult(next)
    }

    /**
     * Провести операцию [operation]. Сначала проценты начисляются по дату операции и попадают
     * в регистр процентов отдельными группами. Взнос гасит группы по договорной очередности,
     * излишек становится своей переплатой. Покупка сначала тратит свою переплату, затем
     * увеличивает долг. Возврат уменьшает только покупки, остаток становится переплатой.
     * Снятие и комиссия всегда вне льготы. Покупка сверх доступного отклоняется,
     * если [allowOverLimit] не разрешает записать реальную операцию с долгом выше лимита.
     */
    fun apply(
        state: FinanceCreditState,
        operation: FinanceCreditOperation,
        allowOverLimit: Boolean = false,
    ): FinanceCreditResult {
        require(operation.date >= state.asOf) { "операция раньше уже учтённой даты" }
        val accrued = accrue(state, operation.date)
        if (accrued.unknown != null) return FinanceCreditResult(state, unknown = accrued.unknown)
        val base = accrued.state
        return when (operation.type) {
            FinanceCreditOpType.PURCHASE,
            FinanceCreditOpType.CASH_WITHDRAWAL,
            FinanceCreditOpType.FEE -> {
                val terms = termsOn(base, operation.date)
                    ?: return FinanceCreditResult(base, unknown = FinanceCreditUnknown.NO_TERMS)
                charge(base, terms, operation, allowOverLimit)
            }

            FinanceCreditOpType.PAYMENT -> pay(base, operation)
            FinanceCreditOpType.REFUND -> refund(base, operation)
        }
    }

    private fun charge(
        base: FinanceCreditState,
        terms: FinanceCreditTerms,
        operation: FinanceCreditOperation,
        allowOverLimit: Boolean,
    ): FinanceCreditResult {
        if (!base.groupsKnown) return FinanceCreditResult(base, unknown = FinanceCreditUnknown.GROUPS_UNKNOWN)
        val rawAvailable = terms.limit.v - totalDebt(base).v + base.own.v - base.holds.v
        if (!allowOverLimit && operation.amount.v > maxOf(0L, rawAvailable)) {
            return FinanceCreditResult(base, declined = FinanceCreditDecline.OVER_LIMIT)
        }
        val ownUsed = minOf(base.own.v, operation.amount.v)
        val rest = operation.amount.v - ownUsed
        var groups = base.groups
        if (rest > 0L) {
            val kind = when (operation.type) {
                FinanceCreditOpType.PURCHASE -> FinanceCreditDebtKind.PURCHASE
                FinanceCreditOpType.CASH_WITHDRAWAL -> FinanceCreditDebtKind.CASH_WITHDRAWAL
                FinanceCreditOpType.FEE -> FinanceCreditDebtKind.FEE
                else -> error("неизвестный расход $operation")
            }
            val eligible = operation.type == FinanceCreditOpType.PURCHASE && (operation.grace ?: true)
            groups = groups + FinanceCreditGroup(
                id = nextGroupId(base),
                formedOn = operation.date,
                kind = kind,
                principal = Kop(rest),
                dueOn = if (operation.type == FinanceCreditOpType.PURCHASE) operation.dueOn else null,
                graceEligible = eligible,
                priority = operation.priority,
            )
        }
        return FinanceCreditResult(base.copy(groups = groups, own = Kop(base.own.v - ownUsed)))
    }

    private fun pay(base: FinanceCreditState, operation: FinanceCreditOperation): FinanceCreditResult {
        var minLeft = operation.amount.v
        val mins = base.minimums.toMutableList()
        val order = mins.indices.sortedWith(compareBy<Int>({ mins[it].dueOn }, { it }))
        for (index in order) {
            if (minLeft == 0L) break
            val m = mins[index]
            val used = minOf(m.remaining.v, minLeft)
            if (used > 0L) {
                mins[index] = m.copy(paid = Kop(m.paid.v + used))
                minLeft -= used
            }
        }
        var remaining = operation.amount.v
        val newGroups: List<FinanceCreditGroup>
        if (base.groups.isEmpty()) {
            newGroups = base.groups
        } else {
            val terms = termsOn(base, operation.date)
                ?: return FinanceCreditResult(base, unknown = FinanceCreditUnknown.NO_TERMS)
            val balances = base.groups.associate { it.id to it.principal.v }.toMutableMap()
            for (group in base.groups.sortedWith(groupOrder(terms))) {
                if (remaining == 0L) break
                val balance = balances.getValue(group.id)
                val used = minOf(balance, remaining)
                if (used > 0L) {
                    balances[group.id] = balance - used
                    remaining -= used
                }
            }
            newGroups = base.groups.mapNotNull { group ->
                val balance = balances.getValue(group.id)
                if (balance == 0L) null else group.copy(principal = Kop(balance))
            }
        }
        return FinanceCreditResult(
            base.copy(
                groups = newGroups,
                own = Kop(base.own.v + remaining),
                minimums = mins.toList(),
            ),
        )
    }

    private fun refund(base: FinanceCreditState, operation: FinanceCreditOperation): FinanceCreditResult {
        var remaining = operation.amount.v
        val purchases = base.groups
            .filter { it.kind == FinanceCreditDebtKind.PURCHASE }
            .sortedWith(compareByDescending<FinanceCreditGroup> { it.formedOn.epochDay }.thenByDescending { it.id })
        val reduce = purchases.associate { it.id to 0L }.toMutableMap()
        for (group in purchases) {
            if (remaining == 0L) break
            val used = minOf(group.principal.v, remaining)
            reduce[group.id] = used
            remaining -= used
        }
        val newGroups = base.groups.mapNotNull { group ->
            val cut = reduce[group.id] ?: 0L
            val left = group.principal.v - cut
            if (left <= 0L) null else group.copy(principal = Kop(left))
        }
        return FinanceCreditResult(base.copy(groups = newGroups, own = Kop(base.own.v + remaining)))
    }

    /**
     * Сверка долга на дату [on]. Сначала проценты доводятся до даты сверки, затем общий долг
     * приводится к [actualDebt]. Положительная разница становится группой правки [FinanceCreditDebtKind.ADJUSTMENT],
     * а не покупкой. Отрицательная сначала уменьшает тело долга по очередности, затем комиссии и
     * проценты. Назначенные полные погашения не сбрасываются, [FinanceCreditState.bankAvailable]
     * сохраняется отдельно. Состав групп от сверки не становится известным.
     */
    fun reconcile(
        state: FinanceCreditState,
        on: Date,
        actualDebt: Kop,
        bankAvailable: Kop? = state.bankAvailable,
    ): FinanceCreditResult {
        require(on >= state.asOf) { "сверка раньше уже учтённой даты" }
        require(actualDebt.v >= 0L) { "долг по сверке не может быть отрицательным" }
        require(bankAvailable == null || bankAvailable.v >= 0L) { "банковский остаток не может быть отрицательным" }
        val accrued = accrue(state, on)
        if (accrued.unknown != null) return FinanceCreditResult(state, unknown = accrued.unknown)
        var base = accrued.state.copy(bankAvailable = bankAvailable)
        val diff = actualDebt.v - totalDebt(base).v
        if (diff == 0L) return FinanceCreditResult(base)
        if (diff > 0L) {
            val adjusted = base.copy(
                groups = base.groups + FinanceCreditGroup(
                    id = nextGroupId(base),
                    formedOn = on,
                    kind = FinanceCreditDebtKind.ADJUSTMENT,
                    principal = Kop(diff),
                ),
            )
            return FinanceCreditResult(adjusted)
        }
        val terms = termsOn(base, on) ?: return FinanceCreditResult(base, unknown = FinanceCreditUnknown.NO_TERMS)
        var need = -diff
        val order = groupOrder(terms)
        val bodyKinds = setOf(
            FinanceCreditDebtKind.PURCHASE,
            FinanceCreditDebtKind.CASH_WITHDRAWAL,
            FinanceCreditDebtKind.ADJUSTMENT,
            FinanceCreditDebtKind.OTHER,
        )
        val ordered = base.groups.filter { it.kind in bodyKinds }.sortedWith(order) +
            base.groups.filter { it.kind !in bodyKinds }.sortedWith(order)
        val cuts = HashMap<Long, Long>()
        for (group in ordered) {
            if (need == 0L) break
            val cut = minOf(group.principal.v, need)
            cuts[group.id] = cut
            need -= cut
        }
        check(need == 0L) { "сверка не смогла разложить разницу долга" }
        val groups = base.groups.mapNotNull { group ->
            val left = group.principal.v - (cuts[group.id] ?: 0L)
            if (left <= 0L) null else group.copy(principal = Kop(left))
        }
        base = base.copy(groups = groups)
        return FinanceCreditResult(base)
    }

    /**
     * Сумма к возврату, чтобы сохранить льготу по всем льготным группам со сроком не позже [by].
     * Сумма для льготы не включает отдельный обязательный минимум: он уже внутри долга.
     * Если состав групп неизвестен, срок покупки не задан или срок уже прошёл, возвращается
     * unknown, а не обещание беспроцентного срока.
     */
    fun graceAmount(state: FinanceCreditState, by: Date): FinanceCreditAmount {
        if (!state.groupsKnown) return FinanceCreditAmount(unknown = FinanceCreditUnknown.GROUPS_UNKNOWN)
        var sum = 0L
        for (group in state.groups) {
            if (!group.graceEligible) continue
            val due = group.dueOn ?: return FinanceCreditAmount(unknown = FinanceCreditUnknown.GRACE_DUE_UNKNOWN)
            if (due < state.asOf) return FinanceCreditAmount(unknown = FinanceCreditUnknown.GRACE_LOST)
            if (due <= by) sum += group.principal.v
        }
        return FinanceCreditAmount(amount = Kop(sum))
    }

    /**
     * Первая по дате нехватка денег на льготные группы. [funds] - поступления с датами,
     * накопленный остаток переносится на следующие сроки. Если нехватки нет, dueOn null.
     */
    fun firstGraceShortfall(state: FinanceCreditState, funds: List<FinanceCreditFunds>): FinanceCreditShortfall {
        if (!state.groupsKnown) return FinanceCreditShortfall(unknown = FinanceCreditUnknown.GROUPS_UNKNOWN)
        val needs = HashMap<Long, Long>()
        val needDates = HashMap<Long, Date>()
        for (group in state.groups) {
            if (!group.graceEligible) continue
            val due = group.dueOn ?: return FinanceCreditShortfall(unknown = FinanceCreditUnknown.GRACE_DUE_UNKNOWN)
            if (due < state.asOf) return FinanceCreditShortfall(unknown = FinanceCreditUnknown.GRACE_LOST)
            val day = due.epochDay
            needs[day] = (needs[day] ?: 0L) + group.principal.v
            needDates[day] = due
        }
        val sortedFunds = funds.sortedBy { it.on }
        var funded = 0L
        var needSum = 0L
        var fundIndex = 0
        for (day in needs.keys.sorted()) {
            val due = needDates.getValue(day)
            while (fundIndex < sortedFunds.size && sortedFunds[fundIndex].on <= due) {
                funded += sortedFunds[fundIndex].amount.v
                fundIndex++
            }
            needSum += needs.getValue(day)
            if (funded < needSum) {
                return FinanceCreditShortfall(
                    dueOn = due,
                    shortfall = Kop(needSum - funded),
                    need = Kop(needSum),
                    funded = Kop(funded),
                )
            }
        }
        return FinanceCreditShortfall()
    }

    /**
     * Предел покупки с сохранением льготы. Берётся минимум из бюджета, доступного лимита карты и
     * денег на возврат к сроку льготы. [requiredForGrace] - результат [graceAmount] на дату [graceUntil]:
     * если он не рассчитан или срок/деньги на возврат не заданы, льгота не обещается, но бюджетный
     * и банковский пределы остаются в ответе. Необязательный ввод из выписки можно передать сюда
     * как [FinanceCreditAmount] с суммой и сроком, не восстанавливая все покупки.
     */
    fun graceQuote(
        budgetLimit: Kop,
        bankLimit: Kop,
        returnLimit: Kop?,
        graceUntil: Date?,
        requiredForGrace: FinanceCreditAmount? = null,
    ): FinanceCreditGraceQuote {
        require(budgetLimit.v >= 0L && bankLimit.v >= 0L) { "пределы не могут быть отрицательными" }
        require(returnLimit == null || returnLimit.v >= 0L) { "деньги на возврат не могут быть отрицательными" }
        val unknown = requiredForGrace?.unknown
            ?: if (returnLimit == null || graceUntil == null) FinanceCreditUnknown.GRACE_DUE_UNKNOWN else null
        if (unknown != null) {
            return FinanceCreditGraceQuote(
                maxAmount = null,
                graceUntil = graceUntil,
                budgetLimit = budgetLimit,
                bankLimit = bankLimit,
                returnLimit = returnLimit,
                unknown = unknown,
            )
        }
        val ret = returnLimit?.v ?: 0L
        val max = minOf(budgetLimit.v, bankLimit.v, ret)
        val cause = when (max) {
            ret -> FinanceCreditLimitCause.GRACE_RETURN
            budgetLimit.v -> FinanceCreditLimitCause.BUDGET
            else -> FinanceCreditLimitCause.BANK_LIMIT
        }
        return FinanceCreditGraceQuote(
            maxAmount = Kop(max),
            graceUntil = graceUntil,
            budgetLimit = budgetLimit,
            bankLimit = bankLimit,
            returnLimit = returnLimit,
            limitedBy = cause,
        )
    }

    /**
     * Перехват дефицита [shortage] доступным лимитом карты [availableLimit]. Кредит считается
     * покрытием только при явном разрешении перевода [transferAllowed] = true и за вычетом
     * известной стоимости [cost]. При false или null покрытие нулевое, а [FinanceCreditInterception.hypotheticalUncovered]
     * остаётся справочной арифметикой. Путь возврата и проценты по дням проверяет вызывающий код.
     */
    fun interception(
        shortage: Kop,
        availableLimit: Kop,
        transferAllowed: Boolean?,
        cost: Kop = Kop(0),
    ): FinanceCreditInterception {
        require(shortage.v >= 0L && availableLimit.v >= 0L && cost.v >= 0L) { "отрицательные суммы перехвата" }
        val hypothetical = maxOf(0L, shortage.v - availableLimit.v)
        val status = when (transferAllowed) {
            true -> FinanceCreditInterceptionStatus.CREDIT_USABLE
            false -> FinanceCreditInterceptionStatus.CREDIT_NOT_USABLE
            null -> FinanceCreditInterceptionStatus.CREDIT_NOT_CONFIRMED
        }
        val usable = if (transferAllowed == true) {
            minOf(shortage.v, maxOf(0L, availableLimit.v - cost.v))
        } else {
            0L
        }
        return FinanceCreditInterception(
            shortage = shortage,
            availableLimit = availableLimit,
            cost = cost,
            usableCredit = Kop(usable),
            uncovered = Kop(maxOf(0L, shortage.v - usable)),
            hypotheticalUncovered = Kop(hypothetical),
            status = status,
        )
    }

    /** Назначить «закрыть весь долг» на дату [on]. Повторное назначение на ту же дату не плодит запись. */
    fun scheduleFullPayoff(state: FinanceCreditState, on: Date): FinanceCreditState {
        require(on >= state.asOf) { "дата полного погашения раньше учтённой даты" }
        if (state.fullPayoffs.any { it.on == on }) return state
        return state.copy(fullPayoffs = state.fullPayoffs + FinanceCreditFullPayoff(on))
    }

    /** Снять намерение полного погашения на дату [on]. */
    fun cancelFullPayoff(state: FinanceCreditState, on: Date): FinanceCreditState =
        state.copy(fullPayoffs = state.fullPayoffs.filterNot { it.on == on })

    /**
     * «Весь долг на дату» [on]: все операции до этой даты должны быть уже применены, проценты
     * доводятся расчётом до [on]. Если долг не рассчитан, amount null. Команда не создаёт
     * собственную переплату: сумма равна долгу, а не большему переводу.
     */
    fun fullPayoff(state: FinanceCreditState, on: Date): FinanceCreditAmount {
        require(on >= state.asOf) { "дата полного погашения раньше учтённой даты" }
        if (!state.groupsKnown) return FinanceCreditAmount(unknown = FinanceCreditUnknown.GROUPS_UNKNOWN)
        val accrued = accrue(state, on)
        if (accrued.unknown != null) return FinanceCreditAmount(unknown = accrued.unknown)
        return FinanceCreditAmount(amount = totalDebt(accrued.state), dueOn = on)
    }

    /**
     * Провести полное погашение на дату [on] ровно на сумму [fullPayoff] и убрать это намерение.
     * Лишняя копейка не проводится: переплата от команды не появляется. Если сумма не рассчитана,
     * состояние не меняется и возвращается причина unknown.
     */
    fun settleFullPayoff(state: FinanceCreditState, on: Date): FinanceCreditResult {
        require(on >= state.asOf) { "дата полного погашения раньше учтённой даты" }
        if (!state.groupsKnown) return FinanceCreditResult(state, unknown = FinanceCreditUnknown.GROUPS_UNKNOWN)
        val accrued = accrue(state, on)
        if (accrued.unknown != null) return FinanceCreditResult(state, unknown = accrued.unknown)
        val base = accrued.state
        val amount = totalDebt(base)
        val result = if (amount.v == 0L) {
            FinanceCreditResult(base)
        } else {
            apply(base, FinanceCreditOperation(date = on, type = FinanceCreditOpType.PAYMENT, amount = amount))
        }
        if (!result.accepted) return result
        return result.copy(state = result.state.copy(fullPayoffs = result.state.fullPayoffs.filterNot { it.on == on }))
    }

    private fun nextGroupId(state: FinanceCreditState): Long =
        (state.groups.maxOfOrNull { it.id } ?: 0L) + 1L

    private fun groupOrder(terms: FinanceCreditTerms): Comparator<FinanceCreditGroup> =
        compareBy<FinanceCreditGroup>(
            { effectivePriority(terms, it) },
            { it.dueOn?.epochDay ?: Long.MAX_VALUE },
            { it.formedOn.epochDay },
            { it.id },
        )

    private fun effectivePriority(terms: FinanceCreditTerms, group: FinanceCreditGroup): Int {
        group.priority?.let { return it }
        val index = terms.repaymentOrder.indexOf(group.kind)
        return if (index >= 0) index else Int.MAX_VALUE
    }
}

/** Рубли с копейками без округления вверх: «2 400» или «2 400,50». */
private fun rubText(k: Kop): String {
    if (k.v < 0L) return "-" + rubText(Kop(-k.v))
    if (k.v % 100L == 0L) return fmtRub(k)
    val rubles = (k.v / 100L).toString().reversed().chunked(3).joinToString("\u202F").reversed()
    val kopecks = (k.v % 100L).toString().padStart(2, '0')
    return "$rubles,$kopecks"
}
