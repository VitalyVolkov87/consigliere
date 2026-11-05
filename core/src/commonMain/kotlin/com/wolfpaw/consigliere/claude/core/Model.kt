package com.wolfpaw.consigliere.claude.core

import com.wolfpaw.consigliere.claude.core.income.Absence
import com.wolfpaw.consigliere.claude.core.income.SalaryProfile
import com.wolfpaw.consigliere.claude.core.income.TaxSettings
import com.wolfpaw.consigliere.claude.core.income.WorkCalendar

/** Вид счёта: влияет на значок и на то, что предлагает модуль накоплений. */
enum class AccountKind(val title: String) {
    CARD("Карта"), CASH("Наличные"), SAVINGS("Накопительный счёт"), DEPOSIT("Вклад"), BROKER("Брокерский счёт"), IIS("ИИС"),
}

/**
 * Счёт с деньгами. [inBudget] — участвует ли в деньгах на жизнь (карты, наличные) или это накопления (вклад, брокерский).
 * [rateBp] — доходность в сотых долях процента годовых (1600 = 16%): для прогноза накоплений.
 */
data class Account(
    val id: String,
    val name: String,
    val inBudget: Boolean = true,
    val kind: AccountKind = if (inBudget) AccountKind.CARD else AccountKind.SAVINGS,
    val rateBp: Int = 0,
)

/** Вид денежного движения в плане. */
enum class FlowKind {
    /** Доход: подработка, аренда, пенсия, кэшбэк. Зарплата считается отдельно — по окладу. */
    INCOME,

    /** Обязательный платёж не по кредиту: связь, коммунальные, аренда, страховка. */
    BILL,

    /** Перевод в накопления: деньги не тратятся, но и на жизнь не идут. [Recurring.toAccount] — куда. */
    SAVING,

    /** Перевод между своими счетами бюджета: на деньги бюджета не влияет, только на остатки счетов. */
    TRANSFER,
}

/** Что брать в расчёт, если сумма дохода плавает. */
enum class AmountChoice(val title: String) { MIN("минимум"), AVERAGE("среднее"), MAX("максимум"), CUSTOM("своя") }

/** Плавающая сумма: от [min] до [max], в расчёт идёт по [use]. */
data class AmountRange(val min: Money, val max: Money, val use: AmountChoice = AmountChoice.AVERAGE)

/**
 * Регулярная операция: каждый месяц, раз в квартал или раз в год в день [day].
 * Плановая операция в свою дату считается исполненной (решение Виталия): подтверждать её не нужно,
 * расхождение покажет сверка. Изменённые условия действуют с даты ([from]/[until]), прошлое не меняется.
 *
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
    val toAccount: String? = null,
    val range: AmountRange? = null,
) {
    init {
        require(day in 1..31) { "День месяца — от 1 до 31: $day" }
        require(!effective.isNegative && !effective.isZero) { "Сумма регулярной операции — больше нуля" }
    }

    /** Сумма, которая идёт в расчёт. */
    val effective: Money
        get() = when (range?.use) {
            null, AmountChoice.CUSTOM -> amount
            AmountChoice.MIN -> range.min
            AmountChoice.MAX -> range.max
            AmountChoice.AVERAGE -> Money((range.min.minor + range.max.minor) / 2)
        }

    fun dateIn(month: YearMonth): Date? {
        if (months.isNotEmpty() && month.month !in months) return null
        val d = month.atDayClamped(day)
        if (from != null && d < from) return null
        if (until != null && d > until) return null
        return d
    }
}

/** Разовая будущая операция (устаревшее: теперь это запись с будущей датой). */
data class OneOff(
    val id: String,
    val name: String,
    val kind: FlowKind,
    val amount: Money,
    val date: Date,
    val account: String,
)

/** Что уменьшает досрочное погашение. */
enum class ReduceMode(val title: String) { TERM("срок"), PAYMENT("платёж") }

enum class LoanKind(val title: String) { CREDIT("Кредит"), MORTGAGE("Ипотека"), INSTALLMENT("Рассрочка"), PRIVATE("Долг человеку") }

/** Аннуитет: платёж одинаковый. Дифференцированный: [Loan.payment] — погашение долга в месяц, проценты сверху. */
enum class PaymentType(val title: String) { ANNUITY("аннуитетный"), DIFF("дифференцированный") }

/** Новые условия кредита с даты: ставка, платёж, день. Прошлые платежи остаются по прежним условиям. */
data class LoanTerms(
    val from: Date,
    val rateBp: Int? = null,
    /** Новый платёж; null — пересчитать на оставшийся срок (при изменении ставки) или оставить прежний. */
    val payment: Money? = null,
    val day: Int? = null,
    val account: String? = null,
)

/** Фактический долг на конец дня [date]: расчёт с этой даты идёт от него. */
data class BalancePoint(val date: Date, val balance: Money)

/**
 * Кредит. [balance] — долг на начало учёта, а для будущего кредита ([issue]) — его сумма.
 * [annualRateBp] — ставка в сотых долях процента (27,9% = 2790).
 * Проценты по умолчанию — по дням, как считают банки: долг × ставка × дни / дней в году.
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
    val kind: LoanKind = LoanKind.CREDIT,
    val payType: PaymentType = PaymentType.ANNUITY,
    val dailyInterest: Boolean = true,
    val terms: List<LoanTerms> = emptyList(),
    val corrections: List<BalancePoint> = emptyList(),
    /** Месяцы без платежа: каникулы, отсрочка. Проценты копятся. */
    val skips: Set<YearMonth> = emptySet(),
    /** Будущий кредит: дата получения. */
    val issue: Date? = null,
    /** Будущий кредит: деньги придут на этот счёт (null — сразу уходят на покупку). */
    val receiveTo: String? = null,
    /** День досрочки по стратегии для этого кредита; 0 — день стратегии. */
    val prepayDay: Int = 0,
    /** Банк не примет досрочку меньше; меньшие суммы копятся. */
    val minPrepay: Money = Money.zero(),
    /** Кредит закрыт (или удалён) с этого дня: дальше платежей нет. */
    val closedAt: Date? = null,
    /** Платёж по договору до уменьшений досрочкой: разница освобождается и идёт в снежный ком. null — [payment]. */
    val basePayment: Money? = null,
) {
    init {
        require(annualRateBp in 0..100_000) { "Ставка вне разумных пределов: $annualRateBp" }
        require(paymentDay in 1..31) { "День платежа — от 1 до 31" }
        require(!balance.isNegative) { "Долг не может быть отрицательным" }
        require(terms.zipWithNext().all { (a, b) -> a.from < b.from }) { "Изменения условий — по возрастанию дат" }
    }

    fun rateOn(day: Date): Int = terms.lastOrNull { it.from <= day && it.rateBp != null }?.rateBp ?: annualRateBp
    fun dayOn(day: Date): Int = terms.lastOrNull { it.from <= day && it.day != null }?.day ?: paymentDay
    fun accountOn(day: Date): String = terms.lastOrNull { it.from <= day && it.account != null }?.account ?: account
    fun activeOn(day: Date): Boolean = (issue == null || day >= issue) && (closedAt == null || day <= closedAt)
}

/** Разовая досрочка на выбранный кредит в выбранный день (сверх стратегии). Будущая — запланирована. */
data class ExtraPrepay(
    val id: String,
    val loanId: String,
    val date: Date,
    val amount: Money,
    val reduce: ReduceMode = ReduceMode.TERM,
    val account: String,
)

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
    /** Начать с месяца; null — сразу. */
    val startMonth: YearMonth? = null,
)

/** Прежняя стратегия досрочки: действовала по [until] включительно. null — досрочки тогда не было. */
data class StrategyPeriod(val until: Date, val strategy: Strategy?)

/**
 * Приоритет при нехватке (решение Виталия: по умолчанию как в «Деньгах», переключается в любой момент).
 * KEEP_PREPAY — перерасход уменьшает жизнь; досрочка уменьшается сама, только если денег не хватает даже без трат на жизнь.
 * KEEP_LIVING — сначала уменьшается досрочка.
 */
enum class PrepayPriority { KEEP_PREPAY, KEEP_LIVING }

/**
 * Цель накоплений: подушка, отпуск, ремонт. Деньги лежат на [account] (часто на карте бюджета)
 * и в «на жизнь» не входят. Взнос — [monthly] или сам: (цель − накоплено) / месяцы до [deadline].
 */
data class Goal(
    val id: String,
    val name: String,
    val target: Money = Money.zero(),
    val monthly: Money = Money.zero(),
    val deadline: YearMonth? = null,
    val account: String,
    /** День взноса; 0 — день досрочки или 26-е. */
    val day: Int = 0,
    val from: YearMonth? = null,
    /** Ручные движения: + отложил, − взял. */
    val ops: List<GoalOp> = emptyList(),
    /** Цель достигнута и деньги потрачены — больше не копится. */
    val closed: Boolean = false,
)

data class GoalOp(val date: Date, val amount: Money, val note: String = "")

/** Как пополняются накопления из бюджета. */
enum class SaveMode(val title: String) {
    NONE("не откладывать"), FIXED("фиксированная сумма"), PCT_INCOME("% от дохода"), PCT_FREE("% от свободных денег"), AFTER_DEBTS("деньги кредитов после их закрытия"),
}

/** Настройки накоплений и прогноза капитала. */
data class SavingsPlan(
    val mode: SaveMode = SaveMode.AFTER_DEBTS,
    val fixed: Money = Money.zero(),
    val pctBp: Int = 0,
    val day: Int = 26,
    val account: String? = null,
    val from: YearMonth? = null,
    /** Подушка — сколько месяцев расходов. */
    val cushionMonths: Int = 6,
    /** Расходы в месяц для подушки и «жить на проценты»; null — по плану. */
    val expense: Money? = null,
    /** Инфляция, сотые доли процента в год: для прогноза в сегодняшних деньгах. */
    val inflationBp: Int = 600,
    /** Выбранная стратегия инвестирования (id из каталога). */
    val strategyId: String? = null,
)

/** Как считать «на жизнь». */
data class LiveSettings(
    /** Рост суммы на жизнь с каждым январём, сотые доли процента. */
    val growthBp: Int = 0,
    /** Своя сумма на жизнь в месяц; null — считать автоматически. */
    val fixedMonthly: Money? = null,
)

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
    val salaries: List<SalaryProfile> = emptyList(),
    val absences: List<Absence> = emptyList(),
    val tax: TaxSettings = TaxSettings(),
    val calendar: WorkCalendar = WorkCalendar.RUSSIA,
    val extraPrepays: List<ExtraPrepay> = emptyList(),
    val goals: List<Goal> = emptyList(),
    val savings: SavingsPlan = SavingsPlan(),
    val live: LiveSettings = LiveSettings(),
    /** Своя сумма на жизнь в периоде (по дате начала периода). */
    val liveOverrides: Map<Date, Money> = emptyMap(),
    val categories: List<String> = DEFAULT_CATEGORIES,
    /** Лимиты трат по категориям в месяц. */
    val categoryLimits: Map<String, Money> = emptyMap(),
) {
    init {
        val ids = accounts.map { it.id }
        require(ids.toSet().size == ids.size) { "Повторяются ID счетов" }
        require(accounts.any { it.inBudget }) { "Нужен хотя бы один счёт с деньгами на жизнь" }
        (recurring.map { it.account } + recurring.mapNotNull { it.toAccount } + oneOffs.map { it.account } + loans.map { it.account } +
            listOfNotNull(strategy?.account) + salaries.map { it.account } + extraPrepays.map { it.account } + goals.map { it.account })
            .forEach { require(it in ids) { "Неизвестный счёт: $it" } }
        require(strategyHistory.zipWithNext().all { (a, b) -> a.until < b.until }) { "История досрочки — по возрастанию дат" }
    }

    fun account(id: String): Account = accounts.first { it.id == id }
    fun isBudget(id: String?): Boolean = id != null && accounts.firstOrNull { it.id == id }?.inBudget == true
    val budgetIds: Set<String> get() = accounts.filter { it.inBudget }.map { it.id }.toSet()

    /** Условия досрочки, действовавшие в день [day]. */
    fun strategyOn(day: Date): Strategy? {
        val past = strategyHistory.firstOrNull { day <= it.until }
        return if (past != null) past.strategy else strategy
    }

    companion object {
        val DEFAULT_CATEGORIES = listOf("Продукты", "Транспорт", "Дом", "Дети", "Кафе", "Здоровье", "Подарки", "Одежда", "Развлечения", "Другое")
    }
}

/**
 * Положение дел на сегодня: деньги на счетах бюджета и что осталось на жизнь в текущем периоде.
 * Остаток периода — резерв: он ещё может быть потрачен в любой день до конца периода.
 */
data class Situation(
    val today: Date,
    val balances: Map<String, Money>,
    val currentPeriodAllocated: Money,
    val currentPeriodRemaining: Money,
    /** Записи с будущей датой: траты по плану, ожидаемые доходы, переводы. */
    val planned: List<Fact> = emptyList(),
    /** Накоплено на цели к сегодняшнему дню. */
    val goalTotals: Map<String, Money> = emptyMap(),
)
