package com.wolfpaw.consigliere.core.finance

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.model.AccountId
import com.wolfpaw.consigliere.core.model.LoanId

/**
 * Настройки окна первого среза.
 *
 * [months] это сколько месяцев показывает снимок начиная с месяца даты расчёта. [span] это
 * сколько месяцев вперёд смотрит ограничитель ровной суммы у каждого месяца. Чтобы
 * FinanceBalance.walkMonths не споткнулся о пустой хвост, календарь строится на
 * [calculationMonths] месяцев: months + span - 1. По умолчанию это текущий месяц и 12
 * следующих, а ограничитель смотрит на 12 месяцев вперёд.
 */
data class FinanceWindow(val months: Int = 13, val span: Int = 12) {
    /** Сколько месяцев календаря нужно, чтобы ограничитель последнего показанного месяца видел свой хвост. */
    val calculationMonths: Int get() = months + span - 1
}

/** Код причины, по которой профиль не входит в границы первого среза. */
enum class FinanceGapCode {
    /** Счёт не подходит: вид, валюта, накопления, ставка, кэшбэк, история или повтор идентификатора. */
    ACCOUNT_OUT_OF_SLICE,
    /** Наблюдение с вне допустимого отрезка дат, с неизвестным счётом или с долгом не у карты. */
    OBSERVATION_OUT_OF_SLICE,
    /** Поле профиля относится к расчёту, которого в срезе ещё нет. */
    PROFILE_FIELD_OUT_OF_SLICE,
    /** Платёж вне границ: повтор id, неположительная сумма или сумма истории, счёт неизвестный или кредитная карта. */
    BILL_OUT_OF_SLICE,
    /** Ручная операция вида, которого нет в срезе, или с недопустимыми полями. */
    OPERATION_OUT_OF_SLICE,
    /** Разовая операция вида, которого нет в срезе, или с недопустимыми полями. */
    ONEOFF_OUT_OF_SLICE,
    /** Окно задано недопустимыми числами месяцев. */
    WINDOW_INVALID,
    /** Нет опоры для остатка на начало окна, на конец дня расчёта или для одного из счетов. */
    OPENING_UNKNOWN,
    /** Свои деньги на конец дня расчёта отрицательны: календарная доступность такого не принимает. */
    ON_ACCOUNTS_NEGATIVE,
    /** Работа не входит в зарплатный срез: график, особые выплаты, отсутствие периода или НДФЛ выше 13%. */
    JOB_OUT_OF_SLICE,
    /** Кредит не входит в срез: вид, счёт, ставка, история, отсрочка, каникулы или досрочка. */
    LOAN_OUT_OF_SLICE,
    /**
     * Кредитная карта не входит в срез: условия карты неизвестны или история, льгота, выписка,
     * снятие, неустойка, лишние операции, переполнение лимита либо сверка долга и своих денег.
     */
    CREDIT_CARD_OUT_OF_SLICE,
    /**
     * Доход сверх работы или пенсия не входят в срез: нет счёта, счёт вне среза или кредитная
     * карта, отрицательная сумма, ставка или день вне допустимых значений, повтор идентификатора.
     */
    INCOME_OUT_OF_SLICE,
    /**
     * Серия повторов не входит в срез: вид, счёт, режим суммы, погашение карты, пересечение
     * версий, исключение без серии, повтор исключения или перенос за пределы расчёта.
     */
    SERIES_OUT_OF_SLICE,
    /**
     * Факт плановой строки не лёг на строку: ключ вне среза, перенос за горизонт, дубль
     * ключа на дату, факт на перевод или долг карты, отрицательный доход.
     */
    FACT_OUT_OF_SLICE,
    /** Листок-факт не входит в срез: один месяц работы записан дважды. */
    PAYSLIP_FACT_OUT_OF_SLICE,
}

/**
 * Честная неизвестность среза. В первом срезе все gaps блокирующие: если есть хотя бы один,
 * снимок пуст и его числа не показываются как посчитанные. Как только появится поддержка
 * нового вида данных, gap с ним заменится настоящим расчётом, а не молчаливым нулём.
 */
data class FinanceGap(
    val code: FinanceGapCode,
    val blocking: Boolean = true,
    val month: YearMonth? = null,
    val detail: String = "",
)

/**
 * Один снимок финансового ядра на дату [asOf]. Он не содержит старых видов расчёта и не
 * вызывает их: только календарь, месяцы, сверки, счета, доступность, кредиты и дорога очередей
 * досрочного погашения, которые посчитал срез. Своих целей, капитала и диспетчера в снимке нет.
 *
 * [remaining] и [availableNow] равны null у заблокированного снимка: ноль там был бы
 * выдумкой, а не ответом.
 */
data class FinanceSnapshot(
    val asOf: Date,
    val window: FinanceWindow,
    val calendar: FinanceCalendar,
    val months: List<FinanceMonth>,
    val checks: List<FinanceCheckRow>,
    val accounts: List<FinanceSnapshotAccount>,
    val availability: FinanceAvailabilityResult?,
    val notices: List<String> = emptyList(),
    val priorEstimate: Kop = Kop(0),
    val priorClosed: List<com.wolfpaw.consigliere.core.model.ClosedPart> = emptyList(),
    val gaps: List<FinanceGap> = emptyList(),
    /** Выплаты работ, вошедшие в окно: дата, начислено, НДФЛ и сумма на руки. */
    val salaryPayments: List<FinanceSalaryPayment> = emptyList(),
    /** Кредиты профиля: остаток тела на конец дня [asOf], действующая ставка и итоги показанного графика. */
    val loans: List<FinanceLoanSummary> = emptyList(),
    /** Строки графика кредитов на месяцы расчётного горизонта: от месяца [asOf] до конца календаря. */
    val loanSchedule: List<FinanceLoanScheduleRow> = emptyList(),
    /** Кредитные карты профиля: состояние FinanceCredit на конец дня [asOf] и его итоги. */
    val cards: List<FinanceCardSummary> = emptyList(),
    /** Строки графика кредитных карт на месяцы расчётного горизонта: от месяца [asOf] до конца календаря. */
    val cardSchedule: List<FinanceCardScheduleRow> = emptyList(),
    /** Ближайшие сроки льготы карт в пределах 14 дней от [asOf]: срок, остаток тела и дней до срока. */
    val cardGraceDue: List<FinanceCardGraceDue> = emptyList(),
    /** Все ближайшие сроки льготы карт с остатком тела: срок, сумма и дней до срока, без окна 14 дней. */
    val cardGraceDeadlines: List<FinanceCardGraceDue> = emptyList(),
    /** Платежи по картам календаря: дата, карта, сколько уплачено и полное ли погашение. */
    val cardPayments: List<FinanceCardPayment> = emptyList(),
    /** Кэшбэк кредитных карт за месяцы покупок: месяц покупок, дата выплаты и сумма к выплате. */
    val cardCashback: List<FinanceCardCashback> = emptyList(),
    /** Поступления сверх работы, пенсии, разовые доходы и налоги источников, вошедшие в расчёт. */
    val receipts: List<FinanceReceipt> = emptyList(),
    /**
     * Удержания из выплат профиля: доля и твёрдая сумма с заработка и пенсии, сколько удержано
     * и сколько не влезло в предел выплаты. Строки без удержанного остаются, чтобы экран показал
     * непокрытое; в календарь и книгу идёт только удержанное.
     */
    val withholdings: List<FinanceWithholdingLine> = emptyList(),
    /** Вхождения серий повторов профиля за расчётный горизонт: дата, исходная дата, сумма, счёт и вид. */
    val seriesEntries: List<FinanceSeriesEntry> = emptyList(),
    /**
     * Факты расчётных листков Profile.payslipFacts: строки документа, НДФЛ и выплаты месяца.
     * Это данные экрана «Листок», а не расчёт: суммарные числа снимка они не меняют.
     */
    val payslipFacts: List<FinancePayslipFact> = emptyList(),
    /**
     * Расчётные листки работ по месяцам начисления: из чего сложилась зарплата месяца и как
     * она приходит. Считает тот же FinanceSalary, что и выплаты календаря, поэтому строки
     * листка и лента месяца не могут разойтись. Пусто у заблокированного снимка.
     */
    val payslips: List<FinancePayslip> = emptyList(),
    /**
     * Годы налогового вычета по ипотеке: проценты года, НДФЛ года, возврат и его предел.
     * Пусто, если вычет выключен или ипотек с отметкой нет. Это результат расчёта для экрана.
     */
    val deductionYears: List<FinanceDeductionYear> = emptyList(),
    /**
     * Дорога целей: ступени по порядку `goalOrder` (очереди досрочного погашения и свои цели),
     * месяцы с суммой на цели, адресные досрочки в графике кредитов и взносы на счета своих целей.
     * Без суммы на цели и без ступеней дорога пустая.
     */
    val goalRoad: FinanceGoalRoad = FinanceGoalRoad(),
    /**
     * Итог политики остатка месяца: свободные деньги каждого месяца окна и сведения о проходах.
     * У заблокированного снимка null: причина уже в [gaps], числа не выдумываются.
     */
    val remainder: FinanceRemainderOutcome? = null,
    /**
     * Подушка на ближайшие месяцы: постоянные платежи и жизнь месяцев снимка. У заблокированного
     * снимка null: причина уже в [gaps], числа не выдумываются.
     */
    val cushion: FinanceCushion? = null,
    /** Капитал месяца по месяцам окна: свободные деньги плюс накопления минус долг. */
    val capital: List<FinanceCapitalMonth> = emptyList(),
    /** Движения по счетам для проверки статусов на момент ввода остатков. */
    val bankEvents: List<FinanceOperation> = emptyList(),
) {
    /** Есть ли причина не доверять пустым месяцам как посчитанному результату. */
    val blocked: Boolean get() = gaps.any { it.blocking }
    /** Сколько ещё можно потратить по бюджету текущего месяца: cap минус used, не ниже нуля. */
    val remaining: Kop? get() = months.firstOrNull()?.row?.left
    /** Сколько можно дополнительно потратить сейчас по календарной доступности. */
    val availableNow: Kop? get() = availability?.availableNow
}

/**
 * Покупки через карту уже входят в P. Если пользователь потратил больше с других
 * счетов, не предлагаем тот же остаток повторно. При нескольких картах делим лимит один раз.
 */
fun FinanceSnapshot.cardAllowances(): Map<AccountId, Kop> {
    val month = months.firstOrNull() ?: return emptyMap()
    val part = month.parts.firstOrNull { asOf in it.start..it.end } ?: return emptyMap()
    val active = cards.filter { it.budget != null }.sortedBy { it.id.v }
    if (active.isEmpty()) return emptyMap()
    val planned = active.sumOf { requireNotNull(it.budget).remaining.v }
    val deficit = maxOf(month.row.over.v, -part.working.signed.v)
    var limit = (planned - deficit).coerceAtLeast(0L)
    return active.associate { card ->
        val available = minOf(requireNotNull(card.budget).availableToday.v, limit)
        limit -= available
        card.id to Kop(available)
    }
}

data class FinanceReturnCheck(
    val due: Date,
    val required: Kop,
    val assigned: Kop,
    val firstGap: Date?,
    val missing: Kop,
    val uncertainDebt: Boolean,
    val beyondCalendar: Boolean,
)

/** Сравниваем срок покупки сегодня с уже назначенными платежами по карте.
 * Взнос сегодня исполнен, не используем его второй раз. На срок льготы не
 * переносим более ранний дефицит. Деньги из неподтверждённого минимума не обещаем. */
fun FinanceSnapshot.returnCheck(card: FinanceCardSummary, amount: Kop): FinanceReturnCheck? {
    val deadline = card.budget?.purchaseDue ?: return null
    val needs = mutableMapOf(deadline to (amount.v - card.own.v).coerceAtLeast(0L))
    var uncertain = !card.state.groupsKnown
    for (group in card.state.groups) {
        if (group.principal.v <= 0L) continue
        val due = group.dueOn
        if (!group.graceEligible || due == null || due <= asOf) uncertain = true
        else if (due <= deadline) needs[due] = (needs[due] ?: 0L) + group.principal.v
    }
    val scheduled = cardPayments.filter { it.cardId == card.id && it.date > asOf &&
        it.date <= deadline && !it.needsConsent }.sortedBy { it.date }
    var needed = 0L
    var first: Date? = null
    var gap = 0L
    for ((date, principal) in needs.entries.sortedBy { it.key }) {
        needed += principal
        val funds = scheduled.takeWhile { it.date <= date }.sumOf { it.amount.v }
        if (funds < needed && first == null) {
            first = date
            gap = needed - funds
        }
    }
    return FinanceReturnCheck(deadline, Kop(needed), Kop(scheduled.sumOf { it.amount.v }),
        first, Kop(gap), uncertain, deadline > months.last().ym.last)
}

/** Месяц снимка: строка FinanceBalance, доли, рабочие остатки и запланированные разовые покупки. */
data class FinanceMonth(
    val ym: YearMonth,
    val row: FinanceMonthRow,
    val parts: List<FinancePart>,
    val working: FinanceWorkingResult,
    val plannedSpends: List<FinancePlannedSpend>,
    val journal: JournalDetails = JournalDetails(),
)

/** Чем открывается часть месяца: выплатой зарплаты или аванса (подпись «до зарплаты» / «до аванса»). */
enum class FinancePartOpener { SALARY, ADVANCE }

/** Одна часть месяца: границы, назначено, потрачено, покупки и итог рабочего остатка. */
data class FinancePart(
    val start: Date,
    val end: Date,
    val allotted: Kop,
    val spent: Kop,
    val purchase: Kop,
    val working: FinanceWorkingPartResult,
    /** Выплата, с которой начинается часть; null у начала месяца, начала плана и закрытых частей. */
    val opener: FinancePartOpener? = null,
    val cashForLife: Kop? = null,
)

/** Запланированная разовая покупка месяца (OneOffKind.SPEND). */
data class FinancePlannedSpend(
    val date: Date,
    val amount: Kop,
    val id: String,
    val title: String = "",
)

/** Строка начисления в листке-факте: как названа в документе и сколько начислено. */
data class FinancePayslipFactLine(val title: String, val amount: Kop)

/** Выплата из листка-факта: дата, короткое название и сумма на руки. */
data class FinancePayslipFactPayment(val date: Date, val title: String, val amount: Kop)

/**
 * Факт расчётного листка за месяц: начисления, НДФЛ и выплаты перенесены из документа.
 * Экран показывает строки документа вместо расчётного листка, а календарь, деньги и доступность
 * по-прежнему считаются по условиям работы и фактам плановых строк Profile.facts.
 */
data class FinancePayslipFact(
    val jobId: String,
    val ym: YearMonth,
    val gross: Kop,
    val ndfl: Kop,
    val lines: List<FinancePayslipFactLine> = emptyList(),
    val payments: List<FinancePayslipFactPayment> = emptyList(),
) {
    /** На руки по документу: начислено минус НДФЛ, как в старом листке. */
    val net: Kop get() = gross - ndfl
}

/** Строка начисления расчётного листка: название и сумма без районного и северной надбавок. */
data class FinancePayslipLine(val title: String, val amount: Kop)

/**
 * Выплата расчётного листка: аванс или вторая часть зарплаты. [gross] и [ndfl] относятся
 * к этой выплате отдельно, [amount] равно `gross - ndfl` и совпадает с суммой выплаты календаря.
 */
data class FinancePayslipPay(
    val kind: FinanceSalaryPaymentKind,
    val date: Date,
    val gross: Kop,
    val ndfl: Kop,
    val amount: Kop,
)

/**
 * Расчётный листок работы за месяц начисления [ym]: норма и отработанные дни, оклад, премии,
 * сверхурочные, выходные, районный коэффициент и северная надбавка, НДФЛ и выплаты месяца.
 *
 * Числа листка это начисление месяца, а не факт плановой строки: факт двигает только деньги
 * календаря, расхождение с ним показывает сверка. [ndfl] равен сумме НДФЛ выплат листка
 * (аванс плюс вторая часть), поэтому «на руки» = [gross] - [ndfl] совпадает с суммой [pays].
 * Отпускные, больничные, разовые премии и отпуск без сохранения в листок не входят: это
 * отдельные выплаты, а дни отпуска и болезни только уменьшают [workedDays].
 */
data class FinancePayslip(
    val jobId: String,
    val jobName: String,
    val ym: YearMonth,
    val normDays: Int,
    val workedDays: Int,
    val sickDays: Int = 0,
    val unpaidDays: Int = 0,
    val base: Kop,
    val bonus: Kop = Kop(0),
    val bonusLines: List<FinancePayslipLine> = emptyList(),
    val overtime: Kop = Kop(0),
    val weekend: Kop = Kop(0),
    val district: Kop,
    val north: Kop,
    val gross: Kop,
    val ndfl: Kop,
    val pays: List<FinancePayslipPay> = emptyList(),
) {
    val net: Kop get() = gross - ndfl
    val paid: Kop get() = Kop(pays.sumOf { it.amount.v })
}

/** Свой рублёвый счёт на конец дня [FinanceSnapshot.asOf]; долгов в срезе нет. */
data class FinanceSnapshotAccount(
    val id: AccountId,
    val name: String,
    val own: Kop,
)

/**
 * Строка графика кредита: остаток до платежа, проценты месяца, обычный платёж, тело, досрочка
 * и остаток после. [uncovered] это проценты, которые платёж не покрыл и которые ушли в долг.
 */
data class FinanceLoanScheduleRow(
    val ym: YearMonth,
    val loanId: LoanId,
    val date: Date,
    val opening: Kop,
    val interest: Kop,
    val payment: Kop,
    val principal: Kop,
    val prepaid: Kop,
    val closing: Kop,
    val closed: Boolean,
    val uncovered: Kop = Kop(0),
    /**
     * Деньги очереди, которые банк не принял в этом месяце: меньше его минимума. Они ждут
     * тот же кредит и вносятся в следующем месяце вместе с новой суммой.
     */
    val queueLeft: Map<String, Kop> = emptyMap(),
    /**
     * Сколько остатка месяца политики PREPAY ушло в досрочку в этом месяце. Число общее для
     * всех кредитов месяца: это применённая сумма остатка, а не доля одного кредита.
     */
    val policy: Kop = Kop(0),
    val debits: List<LoanDebit> = emptyList(),
) {
    val lastMonth: YearMonth get() = maxOf(ym, debits.maxOfOrNull { it.date.ym } ?: date.ym)
    val debtAtMonthEnd: Kop get() = closing + Kop(debits.filter { it.date.ym > ym }.sumOf { it.reduction.v })

}

/** Итоги кредита по строкам показанного графика: от [opening] до [closing]. */
data class FinanceLoanTotals(
    val opening: Kop = Kop(0),
    val closing: Kop = Kop(0),
    val payment: Kop = Kop(0),
    val principal: Kop = Kop(0),
    val interest: Kop = Kop(0),
    val prepaid: Kop = Kop(0),
    val uncovered: Kop = Kop(0),
)

/**
 * Кредит снимка. [balanceOn] это остаток тела на конец дня [FinanceSnapshot.asOf], [rateBp] -
 * действующая ставка на эту дату, [payment] - договорный платёж, действующий на эту дату
 * ([Loan.paymentOn]). [closedOn] это месяц, когда
 * график впервые дал нулевой остаток, или null, если в расчётном горизонте кредит не закрыт.
 */
data class FinanceLoanSummary(
    val id: LoanId,
    val name: String,
    val balanceOn: Kop,
    val rateBp: Int,
    val payment: Kop,
    val day: Int,
    val kind: FinanceCalendarLoanKind,
    val closedOn: YearMonth? = null,
    val totals: FinanceLoanTotals = FinanceLoanTotals(),
    val startsOn: Date? = null,
)

/**
 * Кредитная карта снимка на конец дня [asOf]. [state] -- состояние FinanceCredit на границе
 * [asOf].plusDays(1), из него посчитаны [debt], [own], [available] и [rateBp]. [limit] взят
 * из условий карты; [holds] и банковского доступного в срезе нет.
 *
 * [minimum] -- обязательный минимум выписки. Долг выписки профиль не хранит, поэтому число
 * не подставляется: [FinanceCreditUnknown.STATEMENT_UNKNOWN], а не ноль. Формулу по известному
 * долгу выписки можно спросить у [minimumPayment]. [graceAmount] и [graceShortfall] считает
 * FinanceCredit; у карты с льготой группы покупок несут срок возврата и право на льготу.
 */
data class FinanceCardBudget(
    val since: Date,
    val through: Date,
    val assigned: Kop,
    val remaining: Kop,
    val purchaseDue: Date?,
    val availableToday: Kop,
)

data class CardMinimumPlan(
    val date: Date,
    val since: Date,
    val bank: Boolean,
    val requested: Kop,
    val credited: Kop,
    val planned: Kop,
    val left: Kop,
    val basis: Kop? = null,
    val interest: Kop = Kop(0),
)

data class FinanceCardSummary(
    val id: AccountId,
    val name: String,
    val asOf: Date,
    val state: FinanceCreditState,
    val limit: Kop,
    val debt: Kop,
    val own: Kop,
    val available: Kop,
    val rateBp: Int,
    val minimum: FinanceCreditAmount = FinanceCreditAmount(unknown = FinanceCreditUnknown.STATEMENT_UNKNOWN),
    val graceAmount: FinanceCreditAmount = FinanceCreditAmount(amount = Kop(0)),
    val graceShortfall: FinanceCreditShortfall = FinanceCreditShortfall(),
    val budget: FinanceCardBudget? = null,
    val nextMinimum: CardMinimumPlan? = null,
) {
    /** Минимум по долгу выписки [statementDebt] по условиям карты: максимум из процента и минимума. */
    fun minimumPayment(statementDebt: Kop): FinanceCreditAmount {
        val terms = FinanceCredit.termsOn(state, asOf)
            ?: return FinanceCreditAmount(unknown = FinanceCreditUnknown.NO_TERMS)
        return FinanceCreditAmount(amount = FinanceCredit.minimumPayment(statementDebt, terms))
    }
}

/**
 * Строка месячного графика кредитной карты. [opening] и [closing] -- весь долг на первое число
 * месяца и на начало следующего дня; [interest] начислено за месяц, [purchases] и [payment] --
 * суммы операций месяца, [own] -- свои деньги (переплата) на конец месяца, [available] --
 * доступный лимит на конец месяца. [date] -- последний день месяца [ym].
 */
data class FinanceCardScheduleRow(
    val ym: YearMonth,
    val cardId: AccountId,
    val date: Date,
    val opening: Kop,
    val interest: Kop,
    val purchases: Kop,
    val payment: Kop,
    val closing: Kop,
    val own: Kop,
    val available: Kop,
)

/**
 * Предупреждение о конце льготы карты: срок [date], сколько осталось вернуть [amount] и сколько
 * дней [daysLeft] до срока. В список попадают только сроки в пределах 14 дней от даты снимка
 * и только с положительным остатком тела; погашенная льготная покупка предупреждения не даёт.
 */
data class FinanceCardGraceDue(
    val id: AccountId,
    val name: String,
    val date: Date,
    val amount: Kop,
    val daysLeft: Long,
)

/**
 * Платёж по кредитной карте из календаря снимка: перевод со счёта или разовое погашение
 * карты. [amount] это сколько денег ушло на карту в тот день, [full] значит
 * «погасить весь долг», а не заданную сумму.
 */
data class FinanceCardPayment(
    val cardId: AccountId,
    val date: Date,
    val amount: Kop,
    val full: Boolean,
    val ref: String,
    /** Счёт-источник: для минимального платежа выбран по правилу B-761, для ручного взят из операции. */
    val source: AccountId? = null,
    /** Минимальный платёж, который банк спишет сам в день минимума. */
    val automatic: Boolean = false,
    /** Перед списанием блок предупреждений спрашивает согласие человека (решение 25.12, B-761). */
    val needsConsent: Boolean = false,
)

/**
 * Кэшбэк кредитной карты за месяц покупок [purchaseMonth]. В день выплаты [date] сумма гасит
 * долг карты, а излишек становится её своими деньгами; [amount] это сумма к выплате после лимита.
 */
data class FinanceCardCashback(
    val id: AccountId,
    val name: String,
    val purchaseMonth: YearMonth,
    val date: Date,
    val amount: Kop,
)
