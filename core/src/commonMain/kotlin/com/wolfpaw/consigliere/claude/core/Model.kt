package com.wolfpaw.consigliere.claude.core

/** Счёт с деньгами. [inBudget] — участвует ли в деньгах на жизнь (карты, копилки) или это накопления (вклад). */
data class Account(
    val id: String,
    val name: String,
    val inBudget: Boolean = true,
)

/** Вид денежного движения в плане. */
enum class FlowKind {
    /** Доход на счёт бюджета: зарплата, аванс, кэшбэк. */
    INCOME,

    /** Обязательный платёж не по кредиту: связь, страховка, коммунальные. */
    BILL,

    /** Перевод из бюджета в накопления: деньги не тратятся, но и на жизнь не идут. */
    SAVING,
}

/**
 * Регулярное движение денег в определённый день месяца.
 * Плановая операция в свою дату считается исполненной (решение Виталия): подтверждать её не нужно,
 * расхождение покажет сверка.
 *
 * @param day день месяца; если в месяце нет такого дня, берётся последний.
 * @param months номера месяцев, в которые операция бывает; пусто — каждый месяц.
 */
data class Recurring(
    val id: String,
    val name: String,
    val kind: FlowKind,
    val amount: Money,
    val day: Int,
    val account: String,
    val months: Set<Int> = emptySet(),
    val from: Date? = null,
    val until: Date? = null,
) {
    init {
        require(day in 1..31) { "День месяца — от 1 до 31: $day" }
        require(!amount.isNegative && !amount.isZero) { "Сумма регулярной операции — больше нуля" }
    }

    fun dateIn(month: YearMonth): Date? {
        if (months.isNotEmpty() && month.month !in months) return null
        val d = month.atDayClamped(day)
        if (from != null && d < from) return null
        if (until != null && d > until) return null
        return d
    }
}

/** Разовая будущая операция: крупная покупка, премия, отпускные. */
data class OneOff(
    val id: String,
    val name: String,
    val kind: FlowKind,
    val amount: Money,
    val date: Date,
    val account: String,
)

/** Что уменьшает досрочное погашение. */
enum class ReduceMode { TERM, PAYMENT }

/**
 * Кредит. [balance] — остаток долга на начало расчёта (или на начало дня [from]), [annualRateBp] — ставка в сотых долях процента (27,9% = 2790).
 * [strategyOrder] — место в очереди досрочки (1 — гасится первым); null — кредит вне стратегии.
 */
data class Loan(
    val id: String,
    val name: String,
    val balance: Money,
    val annualRateBp: Int,
    val payment: Money,
    val paymentDay: Int,
    val account: String,
    val strategyOrder: Int? = null,
    val reduce: ReduceMode = ReduceMode.TERM,
    val from: Date? = null,
    val until: Date? = null,
) {
    init {
        require(annualRateBp in 0..100_000) { "Ставка вне разумных пределов: $annualRateBp" }
        require(paymentDay in 1..31) { "День платежа — от 1 до 31" }
        require(!balance.isNegative) { "Долг не может быть отрицательным" }
        require(from == null || until == null || from <= until.plusDays(1)) { "Кредит заканчивается раньше, чем начинается" }
    }

    /**
     * Версия кредита действует с [from] по [until]. Изменённые условия — новая версия с сегодняшним долгом,
     * а прежняя заканчивается: так прошлые платежи в учёте остаются как были.
     */
    fun activeOn(day: Date): Boolean = (from == null || day >= from) && (until == null || day <= until)
}

/** Что делать с деньгами снежного кома, когда все кредиты стратегии закрыты. */
enum class AfterStrategy { SAVE, LIVING }

/**
 * Стратегия досрочного погашения «снежный ком».
 * Каждый месяц в [prepayDay] вносится [monthly] плюс платежи уже закрытых кредитов стратегии.
 */
data class Strategy(
    val monthly: Money,
    val prepayDay: Int = 26,
    val account: String,
    val afterDone: AfterStrategy = AfterStrategy.SAVE,
    val savingsAccount: String? = null,
)

/**
 * Приоритет при нехватке (решение Виталия: по умолчанию как в «Деньгах», переключается в любой момент).
 * KEEP_PREPAY — перерасход уменьшает жизнь; досрочка уменьшается сама, только если денег не хватает даже без трат на жизнь.
 * KEEP_LIVING — сначала уменьшается досрочка.
 */
enum class PrepayPriority { KEEP_PREPAY, KEEP_LIVING }

/** Всё, из чего строится план. Только данные, без расчёта. */
data class Profile(
    val accounts: List<Account>,
    val recurring: List<Recurring> = emptyList(),
    val oneOffs: List<OneOff> = emptyList(),
    val loans: List<Loan> = emptyList(),
    val strategy: Strategy? = null,
    val periodPolicy: PeriodPolicy = PeriodPolicy(),
    val priority: PrepayPriority = PrepayPriority.KEEP_PREPAY,
    /** Прежние условия досрочки по порядку дат: учёт прошлого идёт по тем, что действовали тогда. */
    val strategyHistory: List<StrategyPeriod> = emptyList(),
    /**
     * Досрочка конкретного месяца, выбранная вручную (ползунок). Каждый месяц ползунок стоит на расчётной сумме
     * (сумма стратегии плюс платежи закрытых кредитов очереди), пока человек сам не сдвинет его для этого месяца.
     */
    val prepayOverrides: Map<YearMonth, Money> = emptyMap(),
) {
    init {
        val ids = accounts.map { it.id }
        require(ids.toSet().size == ids.size) { "Повторяются ID счетов" }
        require(accounts.any { it.inBudget }) { "Нужен хотя бы один счёт с деньгами на жизнь" }
        (recurring.map { it.account } + oneOffs.map { it.account } + loans.map { it.account } + listOfNotNull(strategy?.account))
            .forEach { require(it in ids) { "Неизвестный счёт: $it" } }
        require(strategyHistory.zipWithNext().all { (a, b) -> a.until < b.until }) { "История досрочки — по возрастанию дат" }
    }

    fun account(id: String): Account = accounts.first { it.id == id }

    /** Условия досрочки, действовавшие в день [day]. */
    fun strategyOn(day: Date): Strategy? {
        val past = strategyHistory.firstOrNull { day <= it.until }
        return if (past != null) past.strategy else strategy
    }
}

/** Прежняя стратегия досрочки: действовала по [until] включительно. null — досрочки тогда не было. */
data class StrategyPeriod(val until: Date, val strategy: Strategy?)

/**
 * Положение дел на сегодня: деньги на счетах бюджета и что осталось на жизнь в текущем периоде.
 * Остаток периода — резерв: он ещё может быть потрачен в любой день до конца периода.
 */
data class Situation(
    val today: Date,
    val balances: Map<String, Money>,
    val currentPeriodAllocated: Money,
    val currentPeriodRemaining: Money,
)
