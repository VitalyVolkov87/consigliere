package com.wolfpaw.consigliere.core.engine

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.model.*
import com.wolfpaw.consigliere.core.goal.GoalForecast
import com.wolfpaw.consigliere.core.goal.GoalMonthMoney
import com.wolfpaw.consigliere.core.goal.GoalMove
import com.wolfpaw.consigliere.core.goal.GoalPartNeed
import com.wolfpaw.consigliere.core.goal.GoalRoad
import com.wolfpaw.consigliere.core.goal.GoalStepKind
import com.wolfpaw.consigliere.core.goal.GoalStepNeed
import com.wolfpaw.consigliere.core.mulDiv
import com.wolfpaw.consigliere.core.goal.goalRoad
import com.wolfpaw.consigliere.core.goal.monthsWord
import com.wolfpaw.consigliere.core.invest.PortfolioMoney
import com.wolfpaw.consigliere.core.payroll.Income
import com.wolfpaw.consigliere.core.payroll.PayrollBook
import com.wolfpaw.consigliere.core.debt.CardMoney
import com.wolfpaw.consigliere.core.debt.CardPurchase
import com.wolfpaw.consigliere.core.debt.CardRow
import com.wolfpaw.consigliere.core.debt.CashDraw
import com.wolfpaw.consigliere.core.debt.LoanMonth
import com.wolfpaw.consigliere.core.debt.cardSchedule
import com.wolfpaw.consigliere.core.debt.cardGraceEnd
import com.wolfpaw.consigliere.core.debt.cashAccrualFrom
import com.wolfpaw.consigliere.core.debt.cashInterestOf
import com.wolfpaw.consigliere.core.debt.firstPayMonth
import com.wolfpaw.consigliere.core.debt.PrepayPlan
import com.wolfpaw.consigliere.core.debt.PrepayStrategy
import com.wolfpaw.consigliere.core.debt.queueOrder
import com.wolfpaw.consigliere.core.debt.PrepayCompare
import com.wolfpaw.consigliere.core.debt.comparePrepay
import com.wolfpaw.consigliere.core.debt.withoutRegular
import com.wolfpaw.consigliere.core.debt.loanEndMonth
import com.wolfpaw.consigliere.core.debt.loanSchedule
import com.wolfpaw.consigliere.core.debt.plusMonths
import com.wolfpaw.consigliere.core.plan.LevelChange
import com.wolfpaw.consigliere.core.plan.PlanMonth
import com.wolfpaw.consigliere.core.plan.ShortagePolicy
import com.wolfpaw.consigliere.core.plan.planMonths
import com.wolfpaw.consigliere.core.reconcile.ReconcileResult
import com.wolfpaw.consigliere.core.reconcile.planMoneyOn
import com.wolfpaw.consigliere.core.reconcile.reconcile
import com.wolfpaw.consigliere.core.report.PeriodSpend
import com.wolfpaw.consigliere.core.report.SpendCompare
import com.wolfpaw.consigliere.core.report.SpendReport
import com.wolfpaw.consigliere.core.series.SeriesEntry
import com.wolfpaw.consigliere.core.series.seriesEntries
import com.wolfpaw.consigliere.core.time.ProductionCalendar
import com.wolfpaw.consigliere.core.divRound
import com.wolfpaw.consigliere.core.rateFor
import com.wolfpaw.consigliere.core.rubEquivalent

/** Платёж по обязательству: из расписания, договора или разовой досрочки. */
data class Obligation(val date: Date, val title: String, val amount: Kop, val ref: String, val account: AccountId? = null)

/** Ссылка будущей траты, записанной обычной операцией: до своего дня она живёт в плане месяца. */
internal const val OP_SPEND_REF_PREFIX = "oneoff:op:"

/**
 * Платёж по счёту или повторяющаяся трата: в таблице плана это столбец «Платежи».
 *
 * Коммуналка после перевода счетов в серии хранится серией траты (`series:`), а не счётом (`bill:`).
 * Признак один на таблицу, раскрытие месяца, водопад и подушку, иначе коммуналка 10 000 пропадает
 * из «Платежей» и «Обязательных» (слова владельца 17.12).
 */
fun Obligation.isBillLike(): Boolean = ref.startsWith("bill:") || ref.startsWith("series:")

/**
 * Постоянный платёж месяца: счёт, повторяющаяся трата, кредит или карта. Только они входят
 * в подушку (`B-152`).
 *
 * Вид обязательства задаёт ключ: `bill:` счёта, `series:` повторяющаяся трата, `loan:` кредиты,
 * `card:` и `card-cash:` карты. Разовые траты (`oneoff:`), досрочка (`prepay:`), цели (`goal:`)
 * и налоги (`tax:`, `tax-interest:`, `topup:`) это не постоянные платежи: без дохода человек их не платит.
 */
private fun Obligation.isMustPay(): Boolean =
    isBillLike() || ref.startsWith("loan:") ||
        ref.startsWith("card:") || ref.startsWith("card-cash:")

/** Один месяц подушки: обязательные платежи ([MonthBudget.mustPay]) и жизнь месяца. */
data class CushionMonth(val ym: YearMonth, val mustPay: Kop, val life: Kop) {
    val total: Kop get() = mustPay + life
}

/**
 * Подушка на [CUSHION_MONTHS] ближайших месяцев (3.23, решение владельца 29.11, `B-152`).
 *
 * [ownLife] это своё число жизни из профиля; null значит «жизнь из плана». Разбивка по месяцам
 * остаётся видна человеку: сумма считается сложением месяцев, а не умножением одного месяца.
 */
data class Cushion(
    val months: List<CushionMonth>,
    val ownLife: Kop?,
    val ownSum: Kop? = null,
    val monthsCount: Int = months.size,
) {
    /** Своя сумма задана и заменяет расчёт по сроку (ответ владельца 05.12, `B-337`). */
    val custom: Boolean get() = ownSum != null && ownSum.v > 0L

    /** Расчёт по сроку без своей суммы: виден рядом, чтобы человек сравнивал. */
    val calculated: Kop get() = Kop(months.sumOf { it.total.v })

    /** Сколько нужно: своя сумма сильнее расчёта по сроку. */
    val need: Kop get() = if (custom) ownSum!! else calculated
}

/**
 * База удержания: только те доходы, с которых удерживают по исполнительному листу.
 *
 * Ответ владельца 14.12 (`B-538`, вариант Б): заработок и приравненные выплаты, то есть аванс,
 * зарплата, премии, больничные и отпускные, плюс пенсия. Аренда, кэшбэк, проценты по вкладу
 * и налоговый вычет в базу не входят: это не заработок.
 *
 * Числа владельца: месяц с авансом 50 000, зарплатой 50 000, пенсией 30 000, арендой 20 000,
 * кэшбэком 500 и процентами 2 000 при листе на 25 процентов даёт базу 130 000 и удержание 32 500,
 * а не 38 125 со всех доходов.
 */
fun withholdingBase(incomes: List<Income>): List<Income> =
    incomes.filter { it.amount.v > 0L && withheldFromIncome(it.ref) }

/**
 * С какого дохода удерживают по исполнительному листу (ответ владельца 14.12, `B-538`, вариант Б).
 *
 * Заработок и приравненные к нему выплаты: аванс, зарплата, премии, больничные, отпускные. Плюс пенсия.
 * Аренда, кэшбэк, проценты по вкладу, налоговый вычет и разовые доходы в базу не входят:
 * это не заработок, и удерживать с них по листу нельзя.
 */
fun withheldFromIncome(ref: String): Boolean = when {
    ref.startsWith("advance:") -> true
    ref.startsWith("salary:") -> true
    ref.startsWith("bonus:") -> true
    ref.startsWith("sick:") -> true
    ref.startsWith("vacation:") -> true
    ref.startsWith("pension:") -> true
    else -> false
}

/**
 * Удержание по одной выплате: сколько удержано и сколько не влезло в предел выплаты (ст. 138 ТК).
 * Нулевое удержание с непокрытым остатком это не ошибка: второму листу предел уже не оставил денег,
 * и человек видит, сколько с него не удержали.
 */
data class WithholdLine(
    val withholding: Withholding,
    val payment: Date,
    val paymentTitle: String,
    val withheld: Kop,
    val uncovered: Kop,
)

/**
 * Точка, где долг карты известен заново: в день [date] сверка называет долг [observed].
 * Нужна, чтобы график не переписывал прошлое: до этой точки всё как было, с неё новый долг.
 */
internal class CardCut(val date: Date, val observed: Kop)

/** Вид движения между строками графика для процентов по долгу карты. */
internal enum class CashMoveKind {
    /** Снятие вне льготы: тело сразу приносит проценты. */
    DRAW,

    /** Снятие в льготу: тело сидит в долге, но проценты пойдут с [CashMoveKind.START]. */
    GRACE_DRAW,

    /** Конец льготы снятия: всё тело в льготе начинает приносить проценты. */
    START,

    /** Записанная покупка: растёт обычный долг со своего дня по ставке карты (`B-05`, `B-446`). */
    BUY,

    /** Погашение: сначала гасит остальной долг, потом тело снятия. */
    PAY,
}

/**
 * Движение между строками графика: снятие и покупка растят свой долг в свой день, погашение уменьшает
 * сначала остальной долг, потом долг снятия (`B-02`, `B-446`).
 */
internal class CashTail(val date: Date, val amount: Long, val kind: CashMoveKind)

/**
 * Свои деньги, которые появились в этот день сверх дохода.
 *
 * Излишек погашения карты сверх долга не исчезает: он остаётся на карте своими деньгами
 * (решение владельца 28.11, `B-01`). День важен: до погашения этих денег не было, и часть
 * месяца до него показывает прежний остаток, а не будущий излишек.
 */
data class OwnGain(val date: Date, val amount: Kop)

/** Месяц, где свободные траты ниже минимального остатка на жизнь (решение владельца 18.12, B-614). */
data class BelowMinFree(val ym: YearMonth, val life: Kop, val min: Kop)

/**
 * Часть месяца между выплатами и её деньги на жизнь.
 *
 * [allotted] это лимит части: доля уровня или снимок закрытой части. Сумма [allotted] по частям
 * месяца равна уровню всегда. Переноса экономии и перерасхода между частями нет (B-603):
 * доступный лимит [limit] равен [allotted], а экономия или перерасход видны только в остатке части.
 */
data class MonthPart(
    val start: Date,
    val end: Date,
    val allotted: Kop,
    val openedBy: PartOpener? = null,
) {
    val days: Int get() = (end.epochDay - start.epochDay + 1).toInt()
    fun contains(d: Date): Boolean = d >= start && d <= end

    /** Доступный лимит части: свой лимит, переноса больше нет. */
    val limit: Kop get() = Kop(allotted.v.coerceAtLeast(0L))
}

/**
 * Чем открыта часть месяца. Слова владельца 09.12 (`B-395`): период называется по выплате,
 * «до зарплаты» или «до аванса», а не по дате. Признак ставит движок: он один знает книгу выплат.
 */
enum class PartOpener { SALARY, ADVANCE }

/** Месяц плана: доходы, обязательства, остаток, ёмкость и уровень, части месяца. */
data class MonthBudget(
    val ym: YearMonth,
    val income: List<Income>,
    val obligations: List<Obligation>,
    val plan: PlanMonth,
    val parts: List<MonthPart>,
    /** Ёмкость по формуле книги: верхняя граница ровной суммы, а не обещанная. */
    val capacityKop: Kop = plan.life,
    /**
     * Переводы месяца между своими счетами. В обязательства они не входят: это не платёж и не трата,
     * а движение денег между котлами. Их изменение свободных денег уже внутри [plan] и [remainder].
     */
    val transfers: List<TransferMove> = emptyList(),
    /**
     * Свои деньги сверх дохода по дням: излишек погашения карты (`B-01`).
     *
     * Месяцу сумма без дат не нужна: его конец уже посчитан в [plan]. Частям месяца даты нужны,
     * иначе поправка месяца приходится на каждую часть сразу и в четырёх частях декабря
     * появляются одни и те же 5 471 ₽.
     */
    val ownGains: List<OwnGain> = emptyList(),
    /**
     * Поправки сверки к расходу частей этого месяца: ключ, первый день части, значение, сколько
     * в части реально израсходовано сверх плана. Водопад и лист объяснения берут одно число,
     * а не собирают остаток в последнюю часть (`B-274`). Схема файла не меняется: это расчёт.
     */
    val correctionByPart: Map<Date, Kop> = emptyMap(),
    /**
     * Поправка сверки за месяц целиком: сколько денег месяц получил или потерял из-за сверки остатков.
     *
     * Входит в остаток месяца рядом с доходами, переводами и своими деньгами карты. Лист «из чего
     * состоит сумма» называет её отдельной строкой, иначе сложение не сходится (`B-501`).
     */
    val moneyDelta: Kop = Kop(0),
    /**
     * Разовые покупки месяца (решение владельца 18.12, B-613): они уже внутри свободного лимита
     * [plan] и показываются в «потрачено» того месяца, даже если он ещё не наступил.
     */
    val plannedSpends: List<Obligation> = emptyList(),
    /**
     * Поправка сверки по дням месяца: [correctionByDay][d] это накопленная поправка с 1-го числа
     * по день d включительно (B-669). Нужна `moneyOn` промежуточных дней; у прошлых месяцев пусто,
     * там поправка уже в конце месяца.
     */
    val correctionByDay: List<Kop> = emptyList(),
) {
    /** Разовые покупки этого месяца: сумма, которая уже потрачена из свободного лимита (B-613). */
    val plannedSpendSum: Kop get() = Kop(plannedSpends.sumOf { it.amount.v })

    /** Разовые покупки внутри части месяца. */
    fun plannedSpendIn(part: MonthPart): Kop = Kop(plannedSpends.filter { part.contains(it.date) }.sumOf { it.amount.v })

    val incomeSum: Kop get() = Kop(income.sumOf { it.amount.v })
    val obligationSum: Kop get() = Kop(obligations.sumOf { it.amount.v })
    val remainder: Kop get() = plan.remainder

    /**
     * Жизнь месяца для экранов: сумма лимитов частей, а если частей нет, уровень (`B-436`, `B-498`).
     * Переноса перерасхода между частями нет (B-603): лимит части равен её доле, сумма равна уровню.
     */
    val lifeLimit: Kop get() = if (parts.isEmpty()) plan.life else Kop(parts.sumOf { it.allotted.v })

    /**
     * Обязательные платежи месяца для подушки: счета, кредиты и карты (решение владельца 29.11, `B-152`).
     *
     * Это не все обязательства: разовые траты, досрочка, взносы в цели и налоги без дохода человек
     * не платит, поэтому в подушку они не входят. Второго числа нет: экраны берут это.
     */
    val mustPay: Kop get() = Kop(obligations.sumOf { if (it.isMustPay()) it.amount.v else 0L })

    /** Изменение свободных денег переводами за весь месяц: минус у уходов в накопления. */
    val transferDelta: Kop get() = Kop(transfers.sumOf { it.free.v })

    /** Изменение свободных денег переводами по день [d] включительно. */
    fun transferOn(d: Date): Kop = Kop(transfers.sumOf { if (it.date <= d) it.free.v else 0L })

    /** Ёмкость: сколько можно тратить ровно, если не держать прошлый уровень. */
    val capacity: Kop get() = capacityKop

    /** Уровень: ровная сумма, которую человек видит. Совпадает с ёмкостью, пока её хватает. */
    val level: Kop get() = plan.life
    val moneyStart: Kop get() = plan.moneyStart
    val moneyEnd: Kop get() = plan.moneyEnd

    /**
     * Свободные деньги месяца: доходы минус обязательные платежи ([mustPay]).
     *
     * Тот же счёт, по которому делит дорога целей ([com.wolfpaw.consigliere.core.goal.GoalMonthMoney.free]):
     * одно число на карточку «Деньги месяца», на лист стратегии и на дорогу. Взносы в цели сюда
     * не входят: они и есть распределение этих денег, а не платёж. Минус не прячется: он означает,
     * что обязательные больше доходов, и человек видит нехватку числом, а не пустым местом.
     */
    val free: Kop get() = Kop(incomeSum.v - mustPay.v)

    /** Обязательства не покрываются даже при нулевой жизни: это нехватка, а не отрицательная жизнь. */
    val short: Boolean get() = plan.short

    /** Сколько не хватает при нулевой жизни; ноль, если хватает. */
    val shortage: Kop get() = if (plan.capacity.v < 0L) Kop(-plan.capacity.v) else Kop(0)

    /**
     * Весь расход месяца: обязательные платежи плюс жизнь. Одна и та же величина, независимо от того,
     * выделил человек коммуналку в обязательные или оставил её внутри жизни (FIN-LIFE-SCOPE).
     */
    val outflow: Kop get() = Kop(obligationSum.v + level.v)
}

/**
 * Расчёт по профилю: доходы из условий работы, обязательства из договоров и расписаний, деньги на жизнь
 * по ёмкости из книги владельца. Часы не читаются: дата расчёта приходит снаружи ([asOf]), поэтому результат
 * воспроизводим.
 *
 * Ничего не требует: если данных нет, считается то, что есть. Нет работ - нет доходов; нет наблюдений -
 * прогноз от стартовых денег (FIN-SELF-EXECUTING, FIN-INPUT).
 *
 * Деньги считаются одной величиной: свободные деньги это свои счета и наличные минус долг карт, без
 * защищённых счетов. Суммы на счетах это последние остатки, их сумма равна «Своим деньгам»;
 * прогноз плана живёт отдельно (`docs/spec/money-core.md`, правило FIN-MONEY-FACT).
 */
class Engine(
    val profile: Profile,
    val cal: ProductionCalendar = ProductionCalendar.russia(),
    val asOf: Date = profile.startDate,
) {
    /** Календарь с правками человека: свои рабочие и нерабочие дни (4.11). */
    val calendar: ProductionCalendar = profile.calendarEdits.fold(cal) { c, e -> c.withEdit(e.date, e.working) }

    private val workCal = calendar

    /**
     * Разовые покупки месяца: `OneOff(SPEND)` и траты, записанные заранее операцией на будущую дату.
     * Их сумма идёт внутрь свободного лимита месяца, а не сглаживается по прошлым месяцам.
     *
     * Признак записи «на будущее» это `date > recordedAt`, а не сравнение с сегодняшним днём:
     * после наступления даты покупка остаётся в том же плане месяца и не переписывает прошлое.
     */
    private val advanceOpSpends: List<Op> = profile.ops.filter {
        it.kind == OpKind.SPEND && it.amount.v < 0L && it.date > it.recordedAt &&
            profile.accounts.firstOrNull { a -> a.id == it.account }?.kind != Account.Kind.CREDIT_CARD
    }
    private val advanceOpSpendRefs: Set<String> = advanceOpSpends.mapTo(HashSet()) { OP_SPEND_REF_PREFIX + it.id.v }
    private val advanceOpIds: Set<String> = advanceOpSpends.mapTo(HashSet()) { it.id.v }
    private val oneOffSpendRefs: Set<String> = profile.oneOffs
        .filter { it.kind == OneOffKind.SPEND }
        .mapTo(HashSet()) { "oneoff:${it.id}" }
    private val plannedSpendRefs: Set<String> = oneOffSpendRefs + advanceOpSpendRefs

    internal val book = PayrollBook(
        cal = workCal,
        startMonth = profile.startMonth,
        jobs = profile.jobs,
        manualEarnings12 = profile.jobs.associate { it.id to it.earnings12 }.filterValues { it.v > 0 },
    )

    internal val prepay = PrepayPlan(
        monthly = profile.prepay,
        from = profile.prepayFrom,
        // День и минимум регулярной досрочки (решение владельца 28.11, `B-42`) и то, что она уменьшает
        // (`B-44`). Значения по умолчанию (20, ноль и срок) оставляют книгу владельца прежней.
        day = profile.prepayDay,
        snowball = profile.snowball,
        freedToSavings = profile.freedToSavings,
        effect = profile.prepayEffect,
        strategy = PrepayStrategy.parse(profile.strategy),
        // Разовые досрочки из записей идут в график: иначе деньги уходят, а долг не уменьшается.
        // Свой порядок долгов: только для стратегии custom (3.16).
        custom = profile.prepayOrder.map { com.wolfpaw.consigliere.core.debt.DebtRef.OfLoan(it) },
        once = profile.oneOffs
            .filter { it.kind == OneOffKind.PREPAY && it.loan != null && (it.amount.v > 0L || it.full) }
            .map {
                com.wolfpaw.consigliere.core.debt.OncePrepay(
                    it.id.v, it.date, it.loan!!, it.amount, it.full, it.effect, it.linkedAccount(profile),
                )
            },
    )

    /**
     * Горизонт: от точки отсчёта до последнего обязательства, но не меньше двадцати лет.
     * Кредит на двадцать лет не обрезается - это требование универсальности.
     *
     * Двадцать лет это пол, а не предел (решение владельца 29.11, `B-112`: «план не может кончаться
     * на кредитах»). Человек может задать своё число месяцев в настройке набора «План»:
     * [Profile.planHorizonMonths] удлиняет расчёт, поэтому капитал на двадцать лет считается на том же
     * плане, а не выдумывается отдельно. Больше [MAX_MONTHS] не считаем: это защита от бесконечности.
     */
    val months: List<YearMonth> by lazy {
        val requested = profile.planHorizonMonths
        val count = maxOf(MIN_MONTHS, byObligations, requested).coerceAtMost(MAX_MONTHS)
        monthsFrom(profile.startMonth, count)
    }

    /**
     * Горизонт нормы жизни: до последнего обязательства, но не меньше двух лет.
     *
     * Он не растягивается ни двадцатью годами, ни заданным сроком показа. Норма это сколько человек
     * тратит в месяц сейчас, и обнулять её из-за далёкого 2044 года нельзя: по правилу нехватки
     * (FIN-SHORTAGE) жизнь обнуляется, когда денег не хватает даже при нулевых тратах, а на двадцати
     * годах нехватку получит каждый, кто живёт с накоплений. Прогноз капитала идёт по [months],
     * а норма и «ёмкость расчёта» считаются здесь и потом продолжаются на весь план без изменения.
     */
    private val normMonths: List<YearMonth> by lazy {
        val count = maxOf(NORM_MIN_MONTHS, byObligations).coerceAtMost(months.size)
        monthsFrom(profile.startMonth, count)
    }

    /**
     * Сколько месяцев вперёд живёт долг: кредиты по графику с досрочкой и карты с платежами.
     * Считается пробным графиком на [MAX_MONTHS], потому что иначе длинный долг обрезался бы
     * горизонтом, который от него же и зависит.
     */
    private val byObligations: Int by lazy {
        val probe = monthsFrom(profile.startMonth, MAX_MONTHS)
        val long = loanSchedule(profile.loans, probe, prepay)
        val lastObligation = long.lastOrNull { m -> m.rows.any { it.balance.v > 0L || it.pay.v > 0L } }?.ym
        val byLoans = if (lastObligation == null) 0 else monthsBetween(profile.startMonth, lastObligation) + 1
        val lastCard = probeCards(probe.last().last)
            // Строка без платежа это не долг, а свои деньги: переплата или кэшбэк сверх долга. Горизонт
            // она не тянет: иначе поток кэшбэка на десять лет растянул бы весь план на те же десять лет.
            .filter { it.payment.v > 0L }
            .maxOfOrNull { it.date.ym }
        val byCards = if (lastCard == null) 0 else monthsBetween(profile.startMonth, lastCard) + 1
        maxOf(byLoans, byCards)
    }

    /**
     * Досрочка с учётом политики нехватки (FIN-SHORTAGE). Политика по умолчанию `CUT_LIFE` сначала уменьшает
     * жизнь, и только там, где жизни уже нет, режет добровольную регулярную досрочку на недостающее.
     * Режется только остаток месяца, который ещё не прошёл: досрочка 20-го числа, которая уже была,
     * задним числом не отменяется.
     *
     * Политика `CUT_PREPAY` защищает жизнь: досрочка получает только то, что осталось от стартовых денег
     * и дохода месяца после обязательного. Раньше стартовые деньги не учитывались, и месяц без дохода
     * не мог заплатить досрочку даже при деньгах на счетах.
     */
    private val effectivePrepay: PrepayPlan by lazy {
        if (prepay.monthly.v <= 0L) return@lazy prepay
        val probe = loanSchedule(profile.loans, months, prepay)
        val caps = when (profile.shortagePolicy) {
            ShortagePolicy.CUT_PREPAY -> months.associateWith { ym ->
                val income = incomeSum(ym).v
                val mandatory = mandatorySum(ym, probe)
                Kop((profile.startMoney.v + income - mandatory).coerceAtLeast(0L))
            }

            ShortagePolicy.CUT_LIFE -> {
                // Пробный план с полной досрочкой: из него видно, в каких месяцах жизни уже нет.
                val remainders = months.map { ym -> Kop(incomeSum(ym).v - computeObligations(ym, probe).sumOf { o -> o.amount.v }) }
                val probePlan = planMonths(remainders, profile.startMoney)
                months.mapIndexedNotNull { i, ym ->
                    val shortage = probePlan[i].shortage.v
                    val ahead = ym > asOf.ym || (ym == asOf.ym && prepay.commonDayIn(ym) >= asOf)
                    if (shortage > 0L && ahead) ym to Kop((prepay.monthly.v - shortage).coerceAtLeast(0L)) else null
                }.toMap()
            }
        }.filterValues { it.v < prepay.monthly.v }
        if (caps.isEmpty()) prepay else prepay.copy(cap = caps, skip = emptySet())
    }

    /** Сумма обязательств месяца без досрочки: платежи, серии трат, кредиты, карта, разовые траты, цели. */
    private fun mandatorySum(ym: YearMonth, probe: List<LoanMonth>): Long = buildList {
        profile.bills.filter { it.active(ym) }.forEach { b -> if (b.amountOn(ym.day(b.day)).v > 0L) add(b.amountOn(ym.day(b.day)).v) }
        // Слова владельца 04.12: обязательным считается всё, у чего настроена периодичность.
        // Серия траты это и есть периодическая операция, поэтому она входит в обязательства месяца.
        series.filter { it.date.ym == ym && it.kind == OpKind.SPEND && it.amount.v > 0L }
            .forEach { add(it.amount.v) }
        probe.firstOrNull { it.ym == ym }?.rows?.forEach { row ->
            add(row.pay.v)
            // Разовые досрочки обязательные: деньги на них уже отданы, в потолок досрочки они не входят.
            row.once.forEach { add(it.amount.v) }
        }
        cardRows.forEach { (id, rows) ->
            val card = profile.accounts.firstOrNull { it.id == id }
            if (card != null) rows.filter { it.date.ym == ym }.forEach { add(rubIn(card, cardPlanPayment(it), it.date).v) }
        }
        // Досрочка идёт своим путём, через график кредитов: здесь её нет, иначе посчиталась бы дважды.
        profile.oneOffs.filter {
            it.date.ym == ym && it.kind != OneOffKind.INCOME && it.kind != OneOffKind.PREPAY && it.amount.v > 0L
        }.forEach { add(it.amount.v) }
        // Траты, записанные заранее операцией, уже входят в план месяца так же, как разовые покупки:
        // без них политика «резать досрочку» не видит обязательной покупки и пропускает минус.
        advanceOpSpends.filter { it.date.ym == ym }.forEach { op ->
            add(-op.rubEquivalent(profile.accounts).v)
        }
        goalObligations(ym, probe).forEach { add(it.amount.v) }
        topupObligations(ym).forEach { add(it.amount.v) }
    }.sum()

    /** График кредитов на весь горизонт: с досрочкой и с остатком месяца по политике. */
    val schedule: List<LoanMonth> by lazy { remainderPass.schedule }

    /** График без досрочки: по нему видно, сколько платежа освободилось в каждом месяце. */
    internal val baseSchedule: List<LoanMonth> by lazy { loanSchedule(profile.loans, months, PrepayPlan()) }

    /**
     * Сравнение досрочки (B-50): сколько процентов она экономит и какой порядок долгов дешевле.
     *
     * Горизонт растёт от горизонта плана, пока все варианты не закроются: без досрочки долг живёт
     * дольше плана, но считать сразу [MAX_MONTHS] незачем. На книжном профиле счёт идёт по 46 месяцам
     * вместо 600: замер дал 1,5 мс вместо 90-150, и экран не замирает на открытии.
     * Действующий вариант это [schedule] целиком, остальные считает тот же [loanSchedule] на том же плане,
     * поэтому второго расчёта нет, а числа сходятся с дорогой и историей платежей до копейки.
     */
    /**
     * Долг по месяцам без регулярной досрочки: пунктир сравнения на графике «Кредиты»
     * (решение владельца 02.12, пункт 12: «на вкладке Долг посмотри диаграмму - такую нужно»).
     *
     * Считает тот же `loanSchedule` на том же горизонте, что и действующий график, поэтому
     * две линии на графике не могут разойтись по расчёту: они отличаются только досрочкой.
     */
    val debtWithoutPrepay: List<Kop> by lazy {
        val plan = effectivePrepay.withoutRegular()
        loanSchedule(profile.loans, months, plan).map { m -> Kop(m.rows.sumOf { it.balance.v }) }
    }

    /**
     * Порядок долгов, которым график отдаёт досрочку. Тот же вызов, что внутри [loanSchedule]:
     * экран не вычисляет свой порядок и не расходится с деньгами.
     */
    val prepayQueue: List<com.wolfpaw.consigliere.core.debt.DebtRef> by lazy {
        com.wolfpaw.consigliere.core.debt.prepayOrder(profile.loans, prepay, emptyList(), months.firstOrNull())
    }

    /** Сколько досрочки по графику ушло кредиту [id] в месяце [ym]. Ноль значит не досталось. */
    fun prepayOf(ym: YearMonth, id: LoanId): Kop =
        schedule.firstOrNull { it.ym == ym }?.prepayOf(id) ?: Kop(0)

    /**
     * Сумма полного погашения кредита [id] в день [d] (`B-477`, ответ владельца 12.12, вариант А).
     *
     * Это тело долга и проценты по фактическим дням, без месячной 1/12 (`B-449`). Считается тем же
     * графиком, что план: к плану добавляется разовая полная досрочка этого дня, а потолок досрочки
     * по деньгам снят: сумма закрытия от денег человека не зависит, её платят целиком. Второго
     * расчёта процентов нет, и экран не может разойтись с планом.
     */
    fun closeSumOn(id: LoanId, d: Date): Kop {
        if (profile.loans.none { it.id == id }) return Kop(0)
        val probe = com.wolfpaw.consigliere.core.debt.OncePrepay(
            id = "close-probe",
            date = d,
            loan = id,
            full = true,
        )
        val base = remainderPass.prepay
        val plan = base.copy(once = base.once + probe, cap = emptyMap())
        return loanSchedule(profile.loans, months, plan)
            .firstOrNull { it.ym == d.ym }?.prepayOf(id) ?: Kop(0)
    }

    val prepayCompare: PrepayCompare by lazy {
        var count = months.size
        var result = compareAt(count)
        while (count < MAX_MONTHS && result.hasUnclosedVariant) {
            count = minOf(MAX_MONTHS, count * 2)
            result = compareAt(count)
        }
        result
    }

    /** Сравнение досрочки на горизонте [count] месяцев от начала плана. */
    private fun compareAt(count: Int): PrepayCompare = comparePrepay(
        loans = profile.loans,
        months = monthsFrom(profile.startMonth, count),
        plan = remainderPass.prepay,
        base = schedule,
    )

    /** Есть вариант, который на этом горизонте ещё не закрылся: дата закрытия неизвестна. */
    private val PrepayCompare.hasUnclosedVariant: Boolean
        get() = without.closeAt == null || cases.any { it.outcome.closeAt == null }

    /**
     * Переводы из дневника (FIN-TRANSFER). Считаются из самих записей, поэтому повторный расчёт не применяет
     * эффект второй раз: одна запись даёт одно движение. Политики остатка здесь нет: она строится из плана,
     * а план из переводов.
     */
    internal val profileTransfers: List<TransferMove> by lazy {
        // Переводы по расписанию идут тем же путём, что и записанные: общая сумма денег от них
        // не меняется, меняются остатки счетов (решение владельца 02.12, пункт 17).
        //
        // Горизонт у них свой, а не горизонт плана: план строится из переводов, и брать окно
        // из месяцев значило бы считать одно через другое (проверено: переполнение стека).
        // Двадцать пять лет вперёд хватает любому кредиту, а сетка серии от окна не зависит.
        val until = Date(profile.startDate.y + 25, 12, 31)
        transferMoves(profile) + seriesTransferMoves(profile, profile.seriesEntries(profile.startDate, until))
    }

    /** Все переводы расчёта: дневник и остаток месяца в накопления по политике. */
    val transfers: List<TransferMove> by lazy { remainderPass.transfers }

    /**
     * Движения денег по счетам: привязанные платежи, переводы и доходы на счёт.
     *
     * Нужны накоплениям: остаток копилки меняется от того, что на неё перевели или ей пришёл доход.
     * Те же движения видит [accountEstimatesOn], поэтому две суммы на один вопрос не расходятся.
     */
    private val accountMoves: List<AccountMove> by lazy {
        buildList {
            plan.forEach { m ->
                m.obligations.forEach { o -> o.account?.let { add(AccountMove(it, o.date, Kop(-o.amount.v))) } }
            }
            transfers.forEach { t ->
                val out = t.balanceMove(t.from)
                if (out.v != 0L) add(AccountMove(t.from, t.date, out))
                val into = t.balanceMove(t.to)
                if (into.v != 0L) add(AccountMove(t.to, t.date, into))
            }
            // Наличные со снятия приходят на счёт получателя: это занятые у банка деньги, а не доход.
            cashCredits(profile).forEach { c -> add(AccountMove(c.account, c.date, c.amount)) }
            plan.forEach { m ->
                m.income.forEach { inc ->
                    val account = incomeAccount(inc.ref, inc.date)
                    if (account != null) add(AccountMove(account, inc.date, inc.amount))
                }
            }
        }
    }

    /**
     * Накопления на конец каждого месяца горизонта, в порядке [months].
     *
     * Это деньги на счетах с галочкой накоплений, а не накопленный итог взносов в цели: взнос это
     * расход месяца в колонке «Цели», а копилку можно пополнить и без цели, и снять с неё.
     */
    internal val savings: List<Kop> by lazy {
        balancesOnMonths(
            profile.accounts.filter { it.savings },
            profile.observations,
            profile.rates,
            months,
            profile.startDate,
            accountMoves,
        )
    }

    /**
     * Сколько денег счёта вложено и сколько осталось свободным (решение владельца 09.12, `B-406`).
     *
     * [invested] это сумма вложений со счётом [id] в валюте счёта, [free] это остаток счёта минус
     * вложенное. Вложения не прибавляются к деньгам: капитал и свободные деньги считают счёт один раз.
     * [short] значит «вложено больше, чем лежит на счёте»: остаток мог быть не сверен, поэтому это
     * подсказка словами, а не запрет.
     */
    fun investedOn(id: AccountId, on: Date = asOf): InvestedOnAccount {
        val invested = Kop(profile.tools.filter { it.account == id }.sumOf { it.value.v })
        val money = accountEstimatesOn(on).firstOrNull { it.account == id }?.balance ?: Kop(0)
        return InvestedOnAccount(
            invested = invested,
            free = Kop(money.v - invested.v),
            short = invested.v > money.v,
        )
    }

    /**
     * Вложения: деньги на брокерских счетах на конец каждого месяца.
     *
     * Брокерский счёт без галочки накоплений входит в свободные деньги как обычный счёт, поэтому
     * эта строка это часть свободных денег, а не отдельный котёл: капитал её не прибавляет второй раз.
     * Счёт с галочкой накоплений остаётся в [savings]: галочка сильнее вида (решение владельца 24.11).
     */
    internal val investments: List<Kop> by lazy {
        balancesOnMonths(
            profile.accounts.filter { it.kind == Account.Kind.BROKER && it.holdsFreeMoney },
            profile.observations,
            profile.rates,
            months,
            profile.startDate,
            accountMoves,
        )
    }

    /**
     * Капитал по месяцам горизонта: единственный расчёт капитала в приложении (п. 11.3 спеки).
     *
     * Свободные деньги плюс накопления минус непогашенное тело долгов. Долг это остатки кредитов после
     * платежей и долг карт на конец месяца; в свободных деньгах долга карты нет, поэтому он вычитается
     * один раз. Таблица плана, диаграммы и экран «Цели» берут это число готовым.
     */
    val capital: List<CapitalMonth> by lazy {
        val loans = schedule.associate { m -> m.ym to Kop(m.rows.sumOf { it.balance.v }) }
        val cards = profile.accounts.filter { it.kind == Account.Kind.CREDIT_CARD }
        // Доход, пришедший сразу на счёт накоплений, уже сидит в остатке этого счёта. Из свободных
        // денег его надо убрать, иначе один и тот же доход считается дважды (B-453).
        val savingsIds = profile.accounts.filter { it.savings }.mapTo(HashSet()) { it.id }
        val incomeToSavings = months.map { ym ->
            var sum = 0L
            plan.forEach { m ->
                if (m.ym <= ym) {
                    m.income.forEach { inc ->
                        if (incomeAccount(inc.ref, inc.date) in savingsIds) sum += inc.amount.v
                    }
                }
            }
            sum
        }
        plan.mapIndexed { i, m ->
            // Долг карты в чужой валюте переводится в рубли по курсу на конец месяца.
            // Курса нет вовсе: карта не входит в капитал (FIN-RATE), долг не считается один к одному.
            val cardDebt = cards.sumOf {
                val fx = rateFor(profile.rates, it.currencyOn(m.ym.last), m.ym.last)
                if (fx.missing) 0L else fx.rub(cardDebtOn(it, m.ym.last).v).v
            }
            CapitalMonth(
                ym = m.ym,
                free = Kop(m.moneyEnd.v - incomeToSavings[i]),
                savings = savings.getOrElse(i) { Kop(0) },
                debt = Kop((loans[m.ym]?.v ?: 0L) + cardDebt),
                investments = investments.getOrElse(i) { Kop(0) },
            )
        }
    }

    /**
     * Прогноз капитала на 5, 10 и 20 лет от месяца [from] (`B-34`).
     *
     * Своего расчёта нет: точки берутся из [capital], поэтому прогноз не может разойтись с капиталом
     * на «Целях» ни на копейку. Срок за концом плана не выдумывается, число берётся у последнего месяца.
     */
    fun forecast(from: YearMonth): List<ForecastPoint> = Forecast.points(capital, from)

    /**
     * Четыре шага пути к свободе на месяц [from] (`B-34`): долги, подушка, миллион, проценты.
     *
     * [cushionNeed] и [monthlyOutflow] это подушка и расход месяца с экрана «Цели»: второго числа
     * расходов не появляется.
     */
    fun roadOf(from: YearMonth, cushionNeed: Kop, monthlyOutflow: Kop): List<RoadPoint> =
        Forecast.road(capital, from, cushionNeed, monthlyOutflow, savingsRateBp)

    /**
     * Ставка накоплений для шага «жить на проценты»: самая высокая среди счетов с галочкой накоплений.
     *
     * Выше нуля, иначе null: ставка это правило денег, и приложение не подставляет свою.
     */
    val savingsRateBp: Int? by lazy {
        profile.accounts.filter { it.savings }.maxOfOrNull { it.rateBp.v }?.takeIf { it > 0 }
    }

    /** Факты по ссылке и дате: реальная сумма вместо расчётной. */
    internal val facts: Map<Pair<String, Date>, Fact> by lazy {
        profile.facts.associateBy { it.ref to it.date }
    }

    /**
     * Листок зарплаты работы за месяц: начисления, НДФЛ, аванс и вторая выплата (2.21).
     * Считает тот же [PayrollBook], что и план, поэтому числа совпадают с лентой до копейки.
     */
    fun payslip(jobId: JobId, ym: YearMonth): com.wolfpaw.consigliere.core.payroll.Payslip? =
        profile.jobs.firstOrNull { it.id == jobId }?.let { book.slip(it, ym) }

    /** Факт расчётного листка за месяц: строки документа важнее расчётной формулы (B-680). */
    fun payslipFact(jobId: JobId, ym: YearMonth): com.wolfpaw.consigliere.core.model.PayslipFact? =
        profile.payslipFacts.firstOrNull { it.job == jobId && it.ym == ym }

    /** Отпускные работы: сколько дней, средний дневной заработок, начислено, НДФЛ и дата выплаты (4.13). */
    fun vacationPays(jobId: JobId): List<com.wolfpaw.consigliere.core.payroll.VacationPay> =
        profile.jobs.firstOrNull { it.id == jobId }?.let { book.vacationPays(it) }.orEmpty()

    /**
     * Годы вычета по ипотеке: проценты, НДФЛ и возврат по каждому году плана (решение владельца 28.11, `B-41`).
     *
     * Считается по графику с досрочкой из профиля, а не по [schedule]: [schedule] строится через остаток
     * месяца, тот через доходы, а доходы через этот список. Кольца нет, а разница только в остатке месяца,
     * который уходит в досрочку по отдельной политике.
     *
     * Годы идут по порядку, потому что предел 390 000 ₽ общий за всё время: возврат прошлого года
     * уменьшает остаток для следующего. Первый год плана бывает неполным (точка отсчёта не в январе),
     * и тогда он пропускается: проценты января-октября приложению неизвестны, а выдумывать их нельзя.
     */
    val deductionYears: List<DeductionYear> by lazy { computeDeductionYears() }


    /** Доходы месяца: зарплата, аванс, отпускные, пособия, разовые премии, разовые доходы. */
    fun incomes(ym: YearMonth): List<Income> = incomesByMonth.getOrPut(ym) { computeIncomes(ym) }

    // Месяцы считаются по требованию: горизонт в двадцать лет не должен тормозить запуск.
    internal val incomesByMonth = HashMap<YearMonth, List<Income>>()

    /** Счёт, на который падает доход без привязки: «Наличные» (KDoc в EngineIncomes). */
    internal val cashAccount: AccountId by lazy { profile.cashAccountId() }

    /** Вхождения всех серий на горизонт плана (KDoc в EngineIncomes). */
    internal val series: List<SeriesEntry> by lazy {
        val from = months.first().first
        val until = months.last().last
        profile.seriesEntries(from, until)
    }

    internal val interestLines = HashMap<YearMonth, List<Income>>()

    internal val cashbackLines = HashMap<YearMonth, List<Income>>()

    internal val interestThroughYear = HashMap<YearMonth, Kop>()

    internal val interestTaxes = HashMap<YearMonth, Kop>()
    /** Обязательства месяца: платежи, кредиты, карта, досрочка, разовые траты, взносы в цели. */
    fun obligations(ym: YearMonth): List<Obligation> = obligationsByMonth.getOrPut(ym) {
        computeObligations(ym, schedule, remainderPass.strategy?.goalsByMonth)
    }

    private val obligationsByMonth = HashMap<YearMonth, List<Obligation>>()

    /**
     * Обязательства месяца по заданному графику кредитов. [sched] подставляется пробным расчётом:
     * политика нехватки считает месяц с полной досрочкой, чтобы понять, где жизни уже нет.
     */
    private fun computeObligations(
        ym: YearMonth,
        sched: List<LoanMonth> = schedule,
        strategyGoals: Map<YearMonth, List<Obligation>>? = null,
    ): List<Obligation> {
        if (ym < profile.startMonth) return emptyList()
        val raw = rawObligations(ym, sched, strategyGoals)
        // Факт обязательства всегда положительный: знак ставит только показ. Старые файлы могли
        // записать минус, поэтому читаем по модулю, а не показываем «−−9 177». Если у одной ссылки
        // в этот день несколько счетов, делим сумму факта между строками пропорционально расчёту:
        // иначе каждая строка взяла бы весь факт и удвоила бы платёж.
        // Группируем только строки, у которых есть факт: в обычном месяце фактов нет, и общий
        // groupBy на каждом пересчёте плана заметно замедлял бы расчёт. Без фактов вовсе не
        // создаём ни одной лишней пары ключей: это тот же путь, что был до деления по счетам.
        val applied = if (facts.isEmpty()) raw else buildList {
            val emitted = HashSet<Pair<String, Date>>()
            for (o in raw) {
                val key = o.ref to o.date
                val fact = facts[key]
                if (fact == null) {
                    add(o)
                } else if (emitted.add(key)) {
                    val lines = raw.filter { it.ref == o.ref && it.date == o.date }
                    val total = kotlin.math.abs(fact.amount.v)
                    val sum = lines.sumOf { it.amount.v }.coerceAtLeast(1L)
                    var given = 0L
                    lines.forEachIndexed { i, line ->
                        val share = if (i == lines.lastIndex) total - given else total * line.amount.v / sum
                        given += share
                        add(line.copy(amount = Kop(share), date = fact.movedTo ?: line.date))
                    }
                }
            }
        }
        // Факт мог сдвинуть день в соседний месяц (B-708): тогда строка приходит из своего
        // прежнего месяца с той же суммой и той же ссылкой. В своём месяце она уже отброшена.
        val movedIn = if (facts.isEmpty()) emptyList() else buildList {
            facts.values.forEach { f ->
                val to = f.movedTo ?: return@forEach
                if (to.ym != ym || f.date.ym == ym) return@forEach
                val lines = rawObligations(f.date.ym, sched, strategyGoals)
                    .filter { it.ref == f.ref && it.date == f.date }
                if (lines.isEmpty()) return@forEach
                val total = kotlin.math.abs(f.amount.v)
                val sum = lines.sumOf { it.amount.v }.coerceAtLeast(1L)
                var given = 0L
                lines.forEachIndexed { i, line ->
                    val share = if (i == lines.lastIndex) total - given else total * line.amount.v / sum
                    given += share
                    add(line.copy(amount = Kop(share), date = to))
                }
            }
        }
        return (applied + movedIn)
            .filter { it.amount.v != 0L }
            .filter { it.date.ym == ym }
            .sortedBy { it.date }
    }

    /** Обязательства месяца по условиям до применения фактов: факты двигают и заменяют суммы. */
    private fun rawObligations(
        ym: YearMonth,
        sched: List<LoanMonth> = schedule,
        strategyGoals: Map<YearMonth, List<Obligation>>? = null,
    ): List<Obligation> = buildList {
            profile.bills.filter { it.active(ym) }.forEach { b ->
                val day = ym.day(b.day)
                val amount = b.amountOn(day)
                if (amount.v > 0L) add(Obligation(day, b.name, amount, "bill:${b.id}", b.account))
            }
            // Периодическая трата задаётся Операцией и становится обязательством месяца.
            // Ссылка серии та же, что у вхождения, поэтому записанная сумма заменяет план (`facts`).
            seriesIn(ym).filter { it.kind == OpKind.SPEND && it.amount.v > 0L }.forEach { entry ->
                val title = entry.note.ifBlank {
                    entry.categoryName.ifBlank { "Платёж" }
                }
                add(Obligation(entry.date, title, entry.amount, entry.ref, entry.account))
            }
            sched.firstOrNull { it.ym == ym }?.rows?.forEach { row ->
                val loan = profile.loans.first { it.id == row.loan }
                if (row.pay.v > 0L) add(Obligation(ym.day(loan.dayOn(ym.first)), "Платёж: ${loan.name}", row.pay, "loan:${loan.id}", loan.account))
                // Досрочка встаёт в свою дату. Счёт входит в ключ: разовые досрочки с разных счетов
                // и регулярная со счёта кредита остаются отдельными строками, и остатки не врут.
                val byAccount = LinkedHashMap<Pair<Date, AccountId?>, Long>()
                row.once.forEach { o ->
                    val key = o.date to (o.account ?: loan.account)
                    byAccount[key] = (byAccount[key] ?: 0L) + o.amount.v
                }
                val regular = row.prepay.v - row.once.sumOf { it.amount.v }
                val regularDay = prepay.dayIn(loan, ym)
                if (regular > 0L) {
                    val key = regularDay to loan.account
                    byAccount[key] = (byAccount[key] ?: 0L) + regular
                }
                byAccount.forEach { (key, sum) ->
                    if (sum > 0L) {
                        add(
                            Obligation(
                                key.first,
                                "Досрочно: ${loan.name}",
                                Kop(sum),
                                "prepay:${loan.id}",
                                key.second,
                            ),
                        )
                    }
                }
            }
            addAll(cardObligations(ym))
            addAll(withholdingObligations(ym))
            addAll(sourceTaxes(ym))
            addAll(interestTaxObligations(ym))
            addAll(oneOffObligations(ym))
            // Трата, записанная заранее операцией на будущую дату: это такой же план месяца,
            // как OneOff(SPEND). В ленте остаётся сама запись, поэтому отдельной плановой строки
            // для неё нет, а в деньги месяца она входит этим обязательством. Сумма в рублях по
            // снимку курса: иначе покупка в валюте считалась бы по номиналу.
            advanceOpSpends.filter { it.date.ym == ym }.forEach { op ->
                val amount = Kop(-op.rubEquivalent(profile.accounts).v)
                if (amount.v > 0L) {
                    add(
                        Obligation(
                            op.date,
                            op.note.ifBlank { op.category.ifBlank { "Трата" } },
                            amount,
                            OP_SPEND_REF_PREFIX + op.id.v,
                            op.account,
                        ),
                    )
                }
            }
            if (strategyGoals != null) addAll(strategyGoals[ym].orEmpty()) else addAll(goalObligations(ym, sched))
            addAll(topupObligations(ym))
        }.filter { it.date >= profile.startDate }

    /**
     * Удержания из выплат: алименты, исполнительные листы, взносы (FIN-WITHHOLD).
     *
     * Предел удержания один на выплату, а не на каждое удержание отдельно (ст. 138 ТК): алименты на детей
     * удерживают до 70 процентов выплаты, остальное до половины. Если на одну выплату в 100 000 приходятся
     * два исполнительных листа по 50 процентов, удержано 50 000, на руки 50 000, а второе удержание
     * показывает непокрытый остаток 50 000.
     *
     * Порядок удержаний это порядок в профиле. Твёрдая сумма уходит один раз в месяц, с первой выплаты.
     */
    fun withholdingLines(ym: YearMonth): List<WithholdLine> {
        val active = profile.withholdings.filter { it.active(ym) }
        if (active.isEmpty()) return emptyList()
        val payments = withholdingBase(incomes(ym))
        if (payments.isEmpty()) return emptyList()
        val fixedLeft = active.associateTo(LinkedHashMap()) { it.id to it.amount.v }
        val out = ArrayList<WithholdLine>()
        payments.forEach { pay ->
            val onThis = active.filter { it.active(pay.date) }
            if (onThis.isEmpty()) return@forEach
            var left = onThis.maxOf { holdLimit(it, pay.amount) }
            onThis.forEach { wh ->
                val rest = fixedLeft[wh.id] ?: 0L
                val fixed = if (rest > 0L) rest else 0L
                val share = com.wolfpaw.consigliere.core.divRound(pay.amount.v * wh.shareBp.v, 10_000)
                val wanted = share + fixed
                val held = minOf(wanted, left)
                left -= held
                fixedLeft[wh.id] = rest - minOf(fixed, held)
                out += WithholdLine(wh, pay.date, pay.title, Kop(held), Kop(wanted - held))
            }
        }
        return out
    }

    /**
     * Погашения карты, которые уменьшают долг в свою дату, в валюте карты: разовая операция
     * [OneOffKind.CARD_PAY] и запись перевода на карту.
     *
     * Эффект считается по самой записи: одна запись даёт одно погашение, поэтому повторный расчёт
     * не уменьшает долг второй раз. Запись раньше точки отсчёта не учитывается: в стартовом долге
     * она уже есть, и прошлое не пересчитывается.
     */
    /**
     * Погашения карты по расписанию: серия с признаком [SeriesVersion.payCard] разворачивается
     * в такие же разовые операции, как записанные человеком (решение владельца 02.12, пункт 17).
     *
     * Так у повтора нет второго пути: долг, деньги счёта и оценки видят одну и ту же разовую
     * операцию. Горизонт свой, как у переводов по расписанию: план строится из них, и брать окно
     * из месяцев значило бы считать одно через другое.
     */
    internal val seriesCardPays: List<OneOff> by lazy {
        val until = Date(profile.startDate.y + 25, 12, 31)
        profile.seriesEntries(profile.startDate, until)
            .filter { it.payCard && it.to != null && it.amount.v > 0L }
            .map { e ->
                OneOff(
                    id = OneOffId("card:" + e.ref),
                    date = e.date,
                    amount = e.amount,
                    kind = OneOffKind.CARD_PAY,
                    title = e.note.ifBlank { "Погашение карты" },
                    account = e.account,
                    card = e.to,
                )
            }
    }

    /** Все погашения карт: записанные человеком и по расписанию. Второго списка нет. */
    internal val cardPays: List<OneOff> by lazy { profile.oneOffs + seriesCardPays }

    /**
     * Кэшбэк кредитных карт, который уходит в их долг (правило тим-лида 29.11, `B-108`).
     *
     * Банк зачисляет кэшбэк на карту, и при долге эти деньги гасят долг, а не приходят на руки:
     * иначе одно и то же число вернулось бы в капитал дважды. Сумму считает тот же [cashbackMonth],
     * что и доход, поэтому второго расчёта нет; в валюту карты она переводится по курсу дня выплаты.
     *
     * Горизонт здесь свой, а не [months]: [cardHasMoney] спрашивают до того, как [months] посчитан,
     * и обращение к нему замкнуло бы расчёт. Месяцы без записей пропускаются: по ним кэшбэк ноль,
     * и перебирать шестьсот месяцев незачем.
     */
    internal val cashbackPayoffs: Map<AccountId, List<Pair<Date, Kop>>> by lazy {
        val last = monthsFrom(profile.startMonth, MAX_MONTHS).last()
        val boughtMonths = profile.ops.asSequence()
            .filter { it.date >= profile.startDate }
            .map { it.date.ym }
            .toSortedSet()
        profile.accounts
            .filter {
                it.kind == Account.Kind.CREDIT_CARD && it.card != null &&
                    (it.cashback?.on == true || it.changes.any { ch -> ch.cashback?.on == true })
            }
            .associate { acc ->
                val list = boughtMonths.mapNotNull { bought ->
                    val ym = bought.next()
                    if (ym > last) return@mapNotNull null
                    val cb = acc.cashbackOn(bought.last) ?: return@mapNotNull null
                    if (!cb.on) return@mapNotNull null
                    val total = com.wolfpaw.consigliere.core.cashback.cashbackMonth(profile, acc, bought).total
                    if (total.v <= 0L) return@mapNotNull null
                    val date = ym.day(cb.day)
                    val amount = inAccount(acc, total, date)
                    if (amount.v <= 0L) null else date to amount
                }.sortedBy { it.first }
                acc.id to list
            }
    }

    /**
     * Записанные покупки с карты по счетам: трата человека со счёта карты, в валюте карты
     * (решение владельца 28.11, `B-05`).
     *
     * Трата в магазине снятием не считается ([cashAdvances]): у неё нет комиссии и ставки снятия, зато
     * она растит долг карты и становится процентом в графике. Запись с датой раньше точки отсчёта
     * не учитывается: тогда она уже в стартовом долге, и прошлое не пересчитывается.
     *
     * Считается один раз на профиль: [cardDebtOn] читается циклом по месяцам, и перебор всех записей
     * на каждый день стоил бы времени на профиле в тысячи записей.
     */
    internal val cardBuys: Map<AccountId, List<CardPurchase>> by lazy {
        profile.accounts
            .filter { it.kind == Account.Kind.CREDIT_CARD }
            .associate { acc ->
                acc.id to profile.ops
                    .filter { it.account == acc.id && it.date >= profile.startDate && it.kind == OpKind.SPEND }
                    .filter { it.amount.v < 0L }
                    .map { CardPurchase(it.date, Kop(-it.amount.v)) }
                    .sortedBy { it.date }
            }
    }

    /** График платежей по каждой карте с долгом: минимальные платежи, проценты, разовые погашения. */
    internal val cardRows: Map<AccountId, List<CardRow>> by lazy {
        profile.accounts
            .filter { it.kind == Account.Kind.CREDIT_CARD && it.card != null && cardHasMoney(it) }
            .associate { acc -> acc.id to cardRowsFor(acc, months.last().last) }
    }


    /** Свои деньги карты на дату: переплата сверх долга. Расчёт в EngineCards. */
    fun cardOwnOn(account: Account, d: Date): Kop = cardOwnOnCalc(account, d)

    /** Платежи карты по графику. Расчёт в EngineCards. */
    fun cardPayments(id: AccountId): List<CardRow> = cardPaymentsCalc(id)

    /** Деньги карты на дату: долг, доступный остаток, переплата. Расчёт в EngineCards. */
    fun cardMoneyOn(account: Account, d: Date): CardMoney = cardMoneyOnCalc(account, d)

    /** Проценты месяца по карте. Расчёт в EngineCards. */
    fun cardInterest(ym: YearMonth): Kop = cardInterestCalc(ym)

    /** Долг карты на дату. Расчёт в EngineCards. */
    fun cardDebtOn(account: Account, d: Date): Kop = cardDebtOnCalc(account, d)

    /**
     * Сколько нужно, чтобы закрыть карту [account] в день [d], если запланировать полное погашение.
     * Сумма считается по графику на эту дату: траты до неё и проценты входят сами (B-675).
     */
    fun cardFullPayOn(account: Account, d: Date): Kop =
        if (d < profile.startDate) Kop(0)
        // Горизонт на месяц вперёд: строка закрытия встаёт в ближайший день платежа после неё.
        else cardRowsFor(account, d.plusMonths(1), extraClosing = d).lastOrNull { it.date == d }?.payment ?: Kop(0)

    /**
     * Сумма из валюты счёта в рубли по курсу на дату: так суммы разных валют входят в план.
     * Курса нет вовсе: счёт не входит в суммы (FIN-RATE), поэтому и рублёвая сумма нулевая,
     * а не один к одному.
     */
    internal fun rubIn(account: Account, amount: Kop, on: Date): Kop {
        val fx = rateFor(profile.rates, account.currencyOn(on), on)
        return if (fx.missing) Kop(0) else fx.rub(amount.v)
    }
    /**
     * Остаток кредита на дату [d]: тело долга, без начисленных процентов.
     *
     * График пишет остаток на конец месяца, то есть после платежа в день `Loan.day`. Поэтому до дня
     * платежа остаток это конец прошлого месяца, а в день платежа и позже остаток этого месяца: на 5-е и на 20-е
     * числа у кредита с платежом 12-го остатки разные, и оба совпадают с графиком. До открытия
     * и после закрытия долга нет.
     */
    fun loanBalanceOn(id: LoanId, d: Date, sched: List<LoanMonth> = schedule): Kop {
        val loan = profile.loans.firstOrNull { it.id == id } ?: return Kop(0)
        if (loan.startsOn != null && d < loan.startsOn) return Kop(0)
        if (loan.closedOn != null && d >= loan.closedOn) return Kop(0)
        // До первого платежа долг это сумма кредита: в графике строки до него ещё нет.
        val first = loan.firstPayMonth()
        if (first != null && d < first.day(loan.day)) return loan.balance
        // День платежа это уже новый остаток. День 31 в коротком месяце сравнивается с последним
        // днём месяца, а не с числом 31: 28 февраля платёж уже прошёл (B-447).
        val payday = d.ym.day(loan.day)
        val at = if (d < payday) d.ym.prev() else d.ym
        return sched.lastOrNull { it.ym <= at }?.row(id)?.balance ?: loan.balance
    }

    /**
     * Итог политики остатка (FIN-REMAINDER): что ушло в досрочку или в накопления и по каким месяцам.
     * Число остатка считается в одном месте ([remainderPass]) и берётся экранами готовым.
     */
    val remainder: RemainderOutcome by lazy {
        val p = remainderPass
        RemainderOutcome(profile.remainderPolicy, p.reason, p.free, p.passes, p.converged)
    }

    /** Сверка остатков: единственное, что меняет факт денег (FIN-RECONCILE). */
    val reconciliation: ReconcileResult by lazy { remainderPass.reconciliation }

    /**
     * План с уровнем и поправками сверки: то, что видит человек.
     *
     * Уровень берётся из ёмкости без поправок: сверка не понижает жизнь сама. Она меняет деньги,
     * а человек видит нехватку и решает, что уменьшать (FIN-LEVEL, FIN-SHORTAGE). Иначе перерасход
     * задним числом менял бы норму уже потраченной части.
     */
    val plan: List<MonthBudget> by lazy { remainderPass.plan }

    /**
     * Месяцы плана, где свободные траты (жизнь месяца) ниже минимального остатка на жизнь.
     * Порог не перекраивает план: он только говорит, что в месяце не хватает до минимума (B-614).
     */
    fun belowMinFree(): List<BelowMinFree> = plan.filter { it.ym in normMonths }.mapNotNull { m ->
        val min = profile.minFreeOn(m.ym) ?: return@mapNotNull null
        if (min.v > 0L && m.level.v < min.v) BelowMinFree(m.ym, m.level, min) else null
    }

    /**
     * Подушка на три месяца без дохода (3.23, решение владельца 29.11, `B-152`).
     *
     * Месяцы это три ближайших от сегодняшнего, а не первые месяцы плана: подушка нужна на то,
     * что человеку предстоит прожить. В каждом месяце только постоянные платежи ([MonthBudget.mustPay])
     * и жизнь; разовые траты, досрочка, цели и налоги не входят. Своё число жизни из профиля
     * заменяет жизнь плана во всех трёх месяцах.
     */
    val cushion: Cushion by lazy {
        val own = profile.cushionLife?.takeIf { it.v > 0L }
        val today = asOf.ym
        val count = profile.cushionMonths.coerceAtLeast(0)
        val months = plan
            .filter { it.ym >= today }
            .take(count)
            .map { m -> CushionMonth(m.ym, m.mustPay, own ?: m.level) }
        Cushion(months, own, profile.cushionOwn, count)
    }

    /**
     * Дорога целей: куда идёт сумма на цели и когда закроется каждая ступень (дизайн v4, `B-358`).
     *
     * Числа доходов, обязательных и жизни берутся из плана месяцев, поэтому второго расчёта денег нет.
     * Правило одно: сумма на цели идёт по порядку ступеней, остаток закрывшейся ступени достаётся
     * следующей в том же месяце, на жизнь остаток не уходит.
     *
     * В порядке только активные цели ленты ([goalOrderOn], схема 59). Неактивные цели денег
     * не получают. Подушка считается как обязательные плюс жизнь за срок либо своей суммой.
     * Накопления живут в двух режимах: знаю сумму или знаю дату.
     */
    val goalRoad: GoalRoad by lazy {
        if ((profile.goalsBudget?.v ?: 0L) > 0L) {
            return@lazy strategyRoad(remainderPass)
        }
        val from = profile.goalsFrom ?: asOf.ym
        val months = plan.filter { it.ym >= from }
            .map { m ->
                val (freed, closed) = freedAndClosed(m.ym, schedule)
                GoalMonthMoney(m.ym, m.incomeSum, m.mustPay, m.level, freed, closed)
            }
        if (months.isEmpty()) {
            GoalRoad(emptyList(), emptyList())
        } else {
            // Деньги накопительных счетов: активная подушка занимает их первой, остальное это накопления.
            // Неактивная подушка денег не получает и счёт не резервирует (решение владельца 21.12, B-736).
            val cushionActive = "cushion" in profile.goalOrderOn()
            val onAccounts = capital.lastOrNull { it.ym <= from }?.savings
                ?: capital.firstOrNull()?.savings ?: Kop(0)
            val cushionSaved = if (cushionActive) {
                Kop(minOf(onAccounts.v, cushion.need.v).coerceAtLeast(0L))
            } else {
                Kop(0)
            }
            val savingsSaved = Kop((onAccounts.v - cushionSaved.v).coerceAtLeast(0L))
            val need: (String, YearMonth) -> GoalStepNeed? = { key, ym ->
                goalStepNeedAt(key, ym, cushionSaved, savingsSaved)
            }
            val nowNeed: (String) -> GoalStepNeed? = { key ->
                goalNowNeed(key, cushionSaved, savingsSaved, plan, schedule)
            }
            goalRoad(
                months, profile.goalOrderOn(), need, profile.goalsBudget, profile.growth,
                goalCutsByMonth(months.map { it.ym }), today = asOf.ym, nowNeed = nowNeed,
                endAt = { key -> if (key.startsWith("queue:")) queueEndAt(key, schedule) else null },
            )
        }
    }

    /** Базовая стратегия: вся сумма на цели одним обязательством, отдельной досрочки нет. */
internal fun Engine.baseStrategy(): StrategyPlan? {
        val budget = profile.goalsBudget?.takeIf { it.v > 0L } ?: return null
        val goals = months.associateWith { ym ->
            listOf(Obligation(ym.day(1), "Цели", budget, "strategy:goals", null))
        }
        return StrategyPlan(emptyMap(), goals)
    }

    /** Деньги накопительных счетов на дату: в рублях по курсу этой даты. */
internal fun Engine.savingsOn(date: Date): Kop = Kop(
        profile.accounts.filter { it.savingsOn(date) }.sumOf { a ->
            val fx = rateFor(profile.rates, a.currencyOn(date), date)
            // Счёт в валюте без курса не входит в суммы (FIN-RATE). Остаток берётся из последней
            // сверки на дату: введённый человеком balance после сверки остаётся старым (B-713).
            val last = profile.observationsOf(a.id).lastOrNull { it.date <= date }?.balance ?: a.balance
            if (fx.missing) 0L else fx.rub(last.v).v
        },
    )

    /** Дорога от базового прохода: цель досрочного погашения и цели делят одну сумму, отдельной досрочки нет. */
/** План досрочки для стратегии: только адресные суммы очередей, без снежного кома и остатка. */
internal fun Engine.planUsedForStrategy(strategy: StrategyPlan): PrepayPlan = prepay.copy(
    monthly = Kop(0),
    // Сумма очереди идёт адресно: общий остаток выключен, иначе она утечёт постороннему.
    remainder = emptyMap(),
    assigned = strategy.queueByDebt,
    cap = emptyMap(),
    skip = emptySet(),
    // Освободившиеся платежи распределяет дорога целей (прирост суммы на цели),
    // а не снежный ком графика: иначе одни и те же деньги ушли бы дважды.
    snowball = false,
)

internal fun Engine.strategyRoad(base: RemainderPass): GoalRoad {
        val from = profile.goalsFrom ?: asOf.ym
        // Карты месяцев вместо поиска по списку: freedAndClosed и нужда кредитов зовутся на каждый месяц.
        val baseRows = baseSchedule.associateBy { it.ym }
        val actualRows = base.schedule.associateBy { it.ym }
        fun freedOf(ym: YearMonth): Pair<Kop, Kop> {
            if (profile.growth == GoalGrowth.NONE) return Kop(0) to Kop(0)
            val bm = baseRows[ym] ?: return Kop(0) to Kop(0)
            val am = actualRows[ym] ?: return Kop(0) to Kop(0)
            var freed = 0L
            var closed = 0L
            profile.loans.forEach { l ->
                val b = bm.row(l.id)
                val a = am.row(l.id)
                val bp = b?.pay?.v ?: 0L
                val ap = a?.pay?.v ?: 0L
                if (bp > ap) freed += bp - ap
                if (b != null && a != null && b.balance.v > 0L && a.balance.v == 0L) closed += bp
            }
            return Kop(freed) to Kop(closed)
        }
        val months = base.plan.filter { it.ym >= from }.map { m ->
            val (freed, closed) = freedOf(m.ym)
            GoalMonthMoney(m.ym, m.incomeSum, m.mustPay, m.level, freed, closed)
        }
        if (months.isEmpty()) return GoalRoad(emptyList(), emptyList())
        val onAccounts = savingsOn(asOf)
        val count = profile.cushionMonths.coerceAtLeast(0)
        val own = profile.cushionOwn?.takeIf { it.v > 0L }
        val ownLife = profile.cushionLife?.takeIf { it.v > 0L }
        // Нужда подушки на сегодня: по ней же делим счета на подушку и накопления, если подушка
        // в ленте. Неактивная ступень счёт не резервирует (решение владельца 21.12, B-736).
        val cushionActive = "cushion" in profile.goalOrderOn()
        val cushionNeed = own ?: Kop(
            base.plan.filter { it.ym >= asOf.ym && it.ym < asOf.ym.plusMonths(count) }
                .sumOf { it.mustPay.v + (ownLife ?: it.level).v },
        )
        val cushionSaved = if (cushionActive) {
            Kop(minOf(onAccounts.v, cushionNeed.v).coerceAtLeast(0L))
        } else {
            Kop(0)
        }
        val savingsSaved = Kop((onAccounts.v - cushionSaved.v).coerceAtLeast(0L))
        // Одна и та же нужда ступени за месяц считается один раз: дорога спрашивает её дважды.
        val cache = HashMap<String, GoalStepNeed?>()
        val need: (String, YearMonth) -> GoalStepNeed? = { key, ym ->
            val k = key + ":" + ym.y * 12 + ym.m
            if (cache.containsKey(k)) cache[k] else {
                val v = goalStepNeedAt(key, ym, cushionSaved, savingsSaved, base.plan, base.schedule, capacityMode = true)
                cache[k] = v
                v
            }
        }
        val nowNeed: (String) -> GoalStepNeed? = { key ->
            goalNowNeed(key, cushionSaved, savingsSaved, base.plan, base.schedule)
        }
        return goalRoad(
            months, profile.goalOrderOn(), need, profile.goalsBudget, profile.growth,
            goalCutsByMonth(months.map { it.ym }), today = asOf.ym, nowNeed = nowNeed,
            endAt = { key -> if (key.startsWith("queue:")) queueEndAt(key, base.schedule) else null },
        )
    }

/** Месяц, когда закрыты все кредиты цели досрочного погашения по графику [sched]. */
internal fun Engine.queueEndAt(key: String, sched: List<LoanMonth>): YearMonth? {
    val queue = profile.loanQueues.firstOrNull { "queue:" + it.id == key } ?: return null
    return queue.loans.mapNotNull { id ->
        profile.loans.firstOrNull { it.id == id }?.let { loanEndMonth(sched, it) }
    }.maxOrNull()
}

/** Движение дороги становится обязательством плана: цель, подушка или накопления. */
internal fun Engine.goalMoveObligation(move: GoalMove): Obligation {
        val goal = profile.goals.firstOrNull { "goal:" + it.id.v == move.step }
        val day = if (goal != null) goal.day else 1
        val title = when {
            move.step == "cushion" -> "Подушка"
            move.step == "savings" -> "Накопления"
            goal != null -> "Цель: " + goal.name
            else -> move.title
        }
        return Obligation(move.ym.day(day), title, move.amount, move.step, goal?.account)
    }

    /**
     * Огромная нужда накоплений «знаю дату»: цель без суммы берёт всё, что даёт дорога, до срока.
     * Триллион рублей в копейках: больше любого возможного бюджета и суммы без переполнения.
     */
    private val DATED_SAVINGS_NEED: Kop = Kop(1_000_000_000_000_000L)

    /** Сколько нужно ступени [key] в месяце [ym]: остаток кредитов, цена цели, подушка или накопления. */
internal fun Engine.goalStepNeedAt(
        key: String,
        ym: YearMonth,
        cushionSaved: Kop,
        savingsSaved: Kop,
        planForNeed: List<MonthBudget> = plan,
        schedForNeed: List<LoanMonth> = schedule,
        capacityMode: Boolean = false,
    ): GoalStepNeed? = when {
        key == "cushion" -> {
            val count = profile.cushionMonths.coerceAtLeast(0)
            val own = profile.cushionOwn?.takeIf { it.v > 0L }
            val ownLife = profile.cushionLife?.takeIf { it.v > 0L }
            val need = own ?: Kop(
                planForNeed.filter { it.ym >= ym && it.ym < ym.plusMonths(count) }
                    .sumOf { it.mustPay.v + (ownLife ?: it.level).v },
            )
            val title = "Подушка на " + count + " " + monthsWord(count)
            GoalStepNeed(
                key = key,
                kind = GoalStepKind.CUSHION,
                title = title,
                parts = listOf(GoalPartNeed(key, title, need, cushionSaved)),
            )
        }

        key == "savings" -> {
            val mode = profile.savingsMode
            val target = profile.savingsTarget?.takeIf { it.v > 0L }
            val until = profile.savingsUntil
            when {
                mode == SavingsMode.SUM && target == null -> null
                mode == SavingsMode.DATE && until == null -> null
                mode == SavingsMode.SUM -> GoalStepNeed(
                    key = key,
                    kind = GoalStepKind.SAVINGS,
                    title = "Накопления",
                    parts = listOf(GoalPartNeed(key, "Накопления", target ?: Kop(0), savingsSaved)),
                )
                else -> {
                    // «Знаю дату»: копит без суммы, сколько даст дорога, до месяца срока включительно.
                    val need = if (ym <= until!!) DATED_SAVINGS_NEED else Kop(0)
                    GoalStepNeed(
                        key = key,
                        kind = GoalStepKind.SAVINGS,
                        title = "Накопления",
                        parts = listOf(GoalPartNeed(key, "Накопления", need, savingsSaved)),
                        until = until,
                    )
                }
            }
        }

        key.startsWith("queue:") -> {
            val queue = profile.loanQueues.firstOrNull { "queue:" + it.id == key } ?: return null
            val parts = if (capacityMode) {
                // Стратегия: цена части это остаток долга до досрочки этого месяца по графику
                // текущего прохода (остаток после платежа плюс досрочка, применённая в этом месяце).
                val month = schedForNeed.firstOrNull { it.ym == ym }
                queueOrder(queue, profile.loans).mapNotNull { id ->
                    val loan = profile.loans.firstOrNull { it.id == id } ?: return@mapNotNull null
                    val row = month?.row(id) ?: return@mapNotNull null
                    // Разовая досрочка уже оплачена и входит в row.prepay: в цену очереди для
                    // бюджета она второй раз не входит (B-735). Остаётся только регулярная и стратегия.
                    val capacity = Kop(
                        (row.balance.v + row.prepay.v - row.once.sumOf { it.amount.v }).coerceAtLeast(0L),
                    )
                    if (capacity.v <= 0L) return@mapNotNull null
                    GoalPartNeed(id.v, loan.name, capacity, Kop(0))
                }
            } else {
                // Кредит входит в цель с месяца своего старта и выходит, когда долг закрыт: остаток
                // берётся на конец месяца [ym] по графику.
                queueOrder(queue, profile.loans).mapNotNull { id ->
                    val loan = profile.loans.firstOrNull { it.id == id } ?: return@mapNotNull null
                    val balance = loanBalanceOn(id, ym.last, schedForNeed)
                    if (balance.v <= 0L) return@mapNotNull null
                    GoalPartNeed(id.v, loan.name, balance, Kop(0))
                }
            }
            if (parts.isEmpty()) {
                null
            } else {
                GoalStepNeed(
                    key = key, kind = GoalStepKind.QUEUE, title = queue.name, parts = parts,
                    capacity = capacityMode,
                )
            }
        }

        key.startsWith("goal:") -> {
            val goal = profile.goals.firstOrNull { "goal:" + it.id.v == key }
            if (goal == null || (goal.from != null && ym < goal.from.ym)) {
                null
            } else {
                GoalStepNeed(
                    key = key,
                    kind = GoalStepKind.GOAL,
                    title = goal.name,
                    parts = listOf(GoalPartNeed(key, goal.name, goal.target, goal.savedTotal())),
                )
            }
        }

        else -> null
    }

/** Остаток кредита на сегодня так же, как в карточке кредитов: до старта видна сумма договора. */
internal fun Engine.loanDebtToday(loan: Loan, sched: List<LoanMonth> = schedule): Kop =
    if (loan.startsOn != null && asOf < loan.startsOn) loan.balance else loanBalanceOn(loan.id, asOf, sched)

/** Числа ступени [key] на сегодня: экран и статусы показывают их, а не числа начала дороги. */
internal fun Engine.goalNowNeed(
    key: String,
    cushionSaved: Kop,
    savingsSaved: Kop,
    planForNeed: List<MonthBudget> = plan,
    schedForNeed: List<LoanMonth> = schedule,
): GoalStepNeed? = when {
    key == "cushion" -> {
        val count = profile.cushionMonths.coerceAtLeast(0)
        val own = profile.cushionOwn?.takeIf { it.v > 0L }
        val ownLife = profile.cushionLife?.takeIf { it.v > 0L }
        val need = own ?: Kop(
            planForNeed.filter { it.ym >= asOf.ym && it.ym < asOf.ym.plusMonths(count) }
                .sumOf { it.mustPay.v + (ownLife ?: it.level).v },
        )
        val title = "Подушка на " + count + " " + monthsWord(count)
        GoalStepNeed(
            key = key,
            kind = GoalStepKind.CUSHION,
            title = title,
            parts = listOf(GoalPartNeed(key, title, need, cushionSaved)),
        )
    }

    key == "savings" -> {
        val mode = profile.savingsMode
        val target = profile.savingsTarget?.takeIf { it.v > 0L }
        val until = profile.savingsUntil
        when {
            mode == SavingsMode.SUM && target == null -> null
            mode == SavingsMode.DATE && until == null -> null
            mode == SavingsMode.SUM -> GoalStepNeed(
                key = key,
                kind = GoalStepKind.SAVINGS,
                title = "Накопления",
                parts = listOf(GoalPartNeed(key, "Накопления", target ?: Kop(0), savingsSaved)),
            )
            else -> GoalStepNeed(
                key = key,
                kind = GoalStepKind.SAVINGS,
                title = "Накопления",
                parts = listOf(GoalPartNeed(key, "Накопления", DATED_SAVINGS_NEED, savingsSaved)),
                until = until,
            )
        }
    }

    key.startsWith("queue:") -> {
        val queue = profile.loanQueues.firstOrNull { "queue:" + it.id == key } ?: return null
        val parts = queueOrder(queue, profile.loans).mapNotNull { id ->
            val loan = profile.loans.firstOrNull { it.id == id } ?: return@mapNotNull null
            val debt = loanDebtToday(loan, schedForNeed)
            if (debt.v <= 0L) return@mapNotNull null
            GoalPartNeed(id.v, loan.name, debt, Kop(0))
        }
        // Пустая очередь сегодня (все кредиты закрыты) остаётся ступенью со статусом «набрано».
        GoalStepNeed(key = key, kind = GoalStepKind.QUEUE, title = queue.name, parts = parts)
    }

    key.startsWith("goal:") -> {
        val goal = profile.goals.firstOrNull { "goal:" + it.id.v == key } ?: return null
        GoalStepNeed(
            key = key,
            kind = GoalStepKind.GOAL,
            title = goal.name,
            parts = listOf(GoalPartNeed(key, goal.name, goal.target, goal.savedTotal())),
        )
    }

    else -> null
}

    /**
     * Один проход расчёта: график, переводы, сверка и план, плюс остаток месяца и просьба политики.
     * Проходов бывает несколько: политика тратит деньги, а деньги меняют следующий месяц.
     */
    /** Движения стратегии: очередь идёт в график, цели, подушка и накопления в план. */
    internal data class StrategyPlan(
        val queueByMonth: Map<YearMonth, Kop>,
        val goalsByMonth: Map<YearMonth, List<Obligation>>,
        /** Очередь по конкретным кредитам: график читает адресата, а не только сумму месяца. */
        val queueByDebt: Map<YearMonth, Map<LoanId, Kop>> = emptyMap(),
    )

    internal data class RemainderPass(
        val free: Map<YearMonth, Kop>,
        val next: Map<YearMonth, Kop>,
        val schedule: List<LoanMonth>,
        val transfers: List<TransferMove>,
        val reconciliation: ReconcileResult,
        val plan: List<MonthBudget>,
        val reason: RemainderReason?,
        /** План досрочки, по которому построен [schedule]: из него считается сравнение (B-50). */
        val prepay: PrepayPlan,
        /** Сколько проходов сделал расчёт. */
        val passes: Int = 1,
        /** Сошлись ли суммы политики; false значит взят последний проход после предела. */
        val converged: Boolean = true,
        /** Движения стратегии, по которым построены план и график. */
        val strategy: StrategyPlan? = null,
    )

    /** Обязательства и переводы одного месяца: из них считается и план, и остаток. */
    internal class MonthFlow(val obligations: List<Obligation>, val transfers: List<TransferMove>) {
        val obligationSum: Kop get() = Kop(obligations.sumOf { it.amount.v })
        val transferDelta: Kop get() = Kop(transfers.sumOf { it.free.v })
    }

    /**
     * Единственный расчёт остатка месяца и плана вместе: пока суммы, которые просит политика,
     * не перестанут меняться. Начало это ноль (политика не работает), дальше каждый проход
     * идёт месяц за месяцем вперёд, поэтому сходится за два-три прохода, а не за число месяцев.
     *
     * Предел проходов нужен на случай, когда сходимости нет: тогда берётся последний проход,
     * и деньги не уходят дважды: остаток в нём уже посчитан по тому, что было.
     */
    internal val remainderPass: RemainderPass by lazy {
        val policy = profile.remainderPolicy
        val target = if (policy == RemainderPolicy.SAVINGS) savingsTarget(profile) else null
        val source = if (policy == RemainderPolicy.SAVINGS) savingsSource(profile.accounts, target?.id) else null
        val reason = when (policy) {
            RemainderPolicy.NONE -> null
            RemainderPolicy.PREPAY -> when {
                profile.levelTerms.isEmpty() -> RemainderReason.NO_LEVEL
                profile.loans.all { it.balance.v == 0L } -> RemainderReason.NO_DEBT
                else -> null
            }
            RemainderPolicy.SAVINGS -> when {
                profile.levelTerms.isEmpty() -> RemainderReason.NO_LEVEL
                target == null -> RemainderReason.NO_SAVINGS_ACCOUNT
                source == null -> RemainderReason.NO_SOURCE_ACCOUNT
                else -> null
            }
        }
        if ((profile.goalsBudget?.v ?: 0L) > 0L) {
            val base = baseStrategy() ?: return@lazy pass(emptyMap(), null, null, reason)
            val basePass = pass(emptyMap(), null, null, null, base)
            var current = basePass
            // Первый проход всегда применяет дорогу хотя бы раз: если в ленте нет активных целей
            // или сумма на цели ноль, обязательства «Цели» из базового прохода не остаются.
            var strategy: StrategyPlan? = null
            var count = 1
            var converged = false
            fun strategyOf(road: GoalRoad): StrategyPlan = StrategyPlan(
                queueByMonth = road.queueByMonth(),
                goalsByMonth = road.goalsByMonth().mapValues { (_, moves) -> moves.map { goalMoveObligation(it) } },
                queueByDebt = road.queueAssignments().mapValues { (_, byPart) ->
                    byPart.mapKeys { (id, _) -> LoanId(id) }
                },
            )
            while (count < MAX_REMAINDER_PASSES) {
                // Внутренний добор: график пересчитывается без полного плана, пока раскладка
                // по целям досрочного погашения не перестанет меняться при том же плане.
                var fast = current
                var s = strategy
                var inner = 0
                while (inner < MAX_REMAINDER_PASSES) {
                    val road = strategyRoad(fast)
                    val next = strategyOf(road)
                    if (next == s) break
                    s = next
                    fast = fast.copy(schedule = loanSchedule(profile.loans, months, planUsedForStrategy(next)))
                    inner++
                }
                val refined = s ?: strategyOf(strategyRoad(current))
                val nextPass = pass(emptyMap(), null, null, null, refined)
                val after = strategyOf(strategyRoad(nextPass))
                if (after == refined) {
                    converged = true
                    return@lazy nextPass.copy(passes = count, converged = true)
                }
                strategy = refined
                current = nextPass
                count++
            }
            return@lazy current.copy(passes = count, converged = converged)
        }
        if (reason != null) return@lazy pass(emptyMap(), null, null, reason)
        var requested = emptyMap<YearMonth, Kop>()
        var last = pass(requested, target, source, null)
        var passes = 1
        var converged = last.next == requested
        while (!converged && passes < MAX_REMAINDER_PASSES) {
            requested = last.next
            last = pass(requested, target, source, null)
            passes++
            converged = last.next == requested
        }
        last.copy(passes = passes, converged = converged)
    }

    private fun pass(
        requested: Map<YearMonth, Kop>,
        target: Account?,
        source: Account?,
        reason: RemainderReason?,
        strategy: StrategyPlan? = null,
    ): RemainderPass {
        // Остаток как досрочка идёт в график только по политике PREPAY: в накопления он уходит переводом.
        val toDebt = if (profile.remainderPolicy == RemainderPolicy.PREPAY) requested else emptyMap()
        val planUsed = if (strategy != null) {
            planUsedForStrategy(strategy)
        } else {
            effectivePrepay.copy(remainder = toDebt)
        }
        val sched = loanSchedule(profile.loans, months, planUsed)
        // Обязательства месяцев не зависят от переводов, поэтому считаются до них: перевод
        // «покрыть нехватку» должен знать разрыв получателя, а не гадать.
        val obligationsOfPlan = months.associateWith { ym ->
            computeObligations(ym, sched, strategy?.goalsByMonth)
        }
        val cover = coverTransfers(obligationsOfPlan)
        // Снежный ком выключен, а освободившиеся платежи идут в накопления (ответ владельца 05.12):
        // платёж закрытого кредита перекладывается на счёт накоплений, капитал не меняется.
        val freedToSavings = if (strategy == null && !profile.snowball && profile.freedToSavings) {
            savingsTransfers(
                sched.associate { it.ym to it.freed },
                savingsTarget(profile),
                savingsSource(profile.accounts, target?.id),
                idPrefix = "snowball",
            )
        } else {
            emptyList()
        }
        val moves = (profileTransfers + cover + savingsTransfers(requested, target, source) + freedToSavings)
            .sortedWith(compareBy({ it.date }, { it.id.v }))
        val monthFlows = months.associateWith { ym ->
            MonthFlow(obligationsOfPlan.getValue(ym), moves.filter { it.date.ym == ym })
        }
        // Движение самой политики не уменьшает ёмкость: она перекладывает остаток после жизни,
        // а не забирает деньги, на которые жизнь рассчитана. Без этого поправка PREPAY снижала
        // ёмкость и экран писал «Жизнь выше расчёта» (ответ владельца 05.12).
        fun policyMove(ym: YearMonth): Long = when (profile.remainderPolicy) {
            RemainderPolicy.NONE -> 0L
            RemainderPolicy.PREPAY -> sched.firstOrNull { it.ym == ym }?.policy?.v ?: 0L
            RemainderPolicy.SAVINGS -> requested[ym]?.v ?: 0L
        }
        // Переплата по карте это прибавка к свободным деньгам месяца, а не расход (B-01).
        // Разовые траты не сглаживаются по прошлым месяцам (решение владельца 18.12, B-613):
        // они вычитаются из свободных денег своего месяца, а не из ровной жизни предыдущих.
        fun oneOffSpends(ym: YearMonth): Long = monthFlows.getValue(ym).obligations
            .filter { it.ref in plannedSpendRefs }
            .sumOf { it.amount.v }
        fun freeFlow(ym: YearMonth): Kop = Kop(
            incomeSum(ym).v - monthFlows.getValue(ym).obligationSum.v + monthFlows.getValue(ym).transferDelta.v +
                cardOwnGain(ym).v + policyMove(ym) + oneOffSpends(ym),
        )
        // Ёмкость без поправок сверки: из неё ставится уровень. Только на горизонте нормы:
        // на двадцати годах минимум средних обнулил бы жизнь тому, кто живёт с накоплений.
        val capacityBase = planMonths(normMonths.map { ym -> freeFlow(ym) }, profile.startMoney)
        val levels = levelsFor(capacityBase)
        // План без поправок сверки: нужен сверке как прогноз, чтобы не было замкнутого круга.
        val basePlan = buildPlan(levels, capacityBase, { Kop(0) }, monthFlows, emptyMap())
        // Слова владельца 12.12: сегодняшний платёж без подтверждения ещё не прошёл. Сверка не должна
        // считать его списанным, иначе неизменившийся счёт даст мнимый доход на сумму платежа.
        val pending = if (asOf.ym in months) {
            val income = computeIncomes(asOf.ym)
                .filter { it.date == asOf && !facts.containsKey(it.ref to it.date) }
            val obligations = computeObligations(asOf.ym, sched, strategy?.goalsByMonth)
                .filter { it.date == asOf && !facts.containsKey(it.ref to it.date) }
                .filter { it.ref !in advanceOpSpendRefs }
            (income.map { it.ref to it.date } + obligations.map { it.ref to it.date }).toSet()
        } else {
            emptySet()
        }
        val rec = reconcile(profile, basePlan, pending)
        // Сверка не меняет норму месяца: она уменьшает остаток, а не доступные свободные деньги.
        // Ёмкость без поправок остаётся и в итоговом плане, поправка идёт только в деньги.
        // Поправка сверки по дням месяца (волна 356, B-594): массив по дню месяца, чтобы цикл по дням
        // в buildPlan не создавал даты и не читал карту на каждом месяце плана.
        val deltaDays: Map<YearMonth, LongArray> = rec.moneyDeltaByDay.entries
            .groupBy({ it.key.ym }, { it.key to it.value.v })
            .mapValues { (ym, list) ->
                LongArray(ym.last.d + 1).also { a -> list.forEach { (d, v) -> a[d.d] += v } }
            }
        // Жизнь, которую базовый план уже «прожил» к каждому наблюдению этого месяца.
        // Сверка считает разницу от денег плана после этой жизни, поэтому в деньгах итогового
        // плана её нужно снять: иначе к факту остатка прибавлялась бы ещё раз прожитая по плану жизнь,
        // и лимит периода получался выше реальных денег (B-594 и жалоба владельца 19.12).
        val baseCurrent = basePlan.firstOrNull { it.ym == asOf.ym }
        val lifeBeforeObs: Map<Date, Long> = if (baseCurrent == null) emptyMap() else {
            val baseCash = baseCurrent.cashOnDays()
            val baseAt: (Date) -> Long = { d -> baseCash[d.d.coerceIn(0, baseCash.lastIndex)] }
            profile.observations.map { it.date }.filter { it.ym == asOf.ym }.distinct()
                .associateWith { d -> plannedLifeSpentBy(baseCurrent, d, baseAt) }
        }
        var finalPlan = buildPlan(
            levels, capacityBase, { ym -> rec.moneyDelta(ym) },
            monthFlows, rec.correctionByPart,
            deltaDays = deltaDays,
            rework = true,
            lifeBeforeObs = lifeBeforeObs,
            reconcileByDay = rec.reconcileByDay,
        )

        // Выравнивание денег по месяцам (решение владельца 20.12, B-677; ревью 20.12, B-681).
        // У режима теперь есть дата начала. Явные записи alignTerms действуют каждая со своего
        // месяца; старый одиночный alignMoney без истории получает закреплённую границу: месяц
        // после последней сверки (или начало плана). Переход asOf на другой месяц границу больше
        // не передвигает и не переписывает уже показанный бюджет.
        // true: заново считаем ровную жизнь от денег на начало месяца записи и будущих остатков.
        // false: каждый месяц тратит всё, что в нём осталось после обязательных платежей.
        // null: возвращает расчёт по ёмкости, как было до выбора.
        val alignTerms: List<AlignTerm> = profile.alignTimeline()
        if (alignTerms.isNotEmpty()) {
            val newLevels = levels.toMutableList()
            val newCaps = MutableList(months.size) { i -> capacityBase.getOrNull(i) ?: capacityBase.last() }
            for (term in alignTerms) {
                val anchor = months.indexOfFirst { it >= term.from }.let { if (it < 0) months.size else it }
                if (anchor >= months.size) continue
                when (term.align) {
                    true -> {
                        val end = if (anchor < normMonths.size) normMonths.size.coerceAtMost(months.size) else months.size
                        val flows = (anchor until end).map { i ->
                            val ym = months[i]
                            Kop(freeFlow(ym).v + rec.moneyDelta(ym).v)
                        }
                        // Закрытая часть месяца это уже прожитое: её снимок не пересчитывается,
                        // значит жизнь такого месяца не ниже суммы снимков. Сглаживание обязано
                        // это учесть, иначе следующие месяцы получат меньше денег (B-724).
                        var money = finalPlan[anchor].moneyStart
                        var idx = 0
                        var last = PlanMonth(Kop(0), Kop(0), Kop(0))
                        while (idx < flows.size) {
                            val smoothed = planMonths(flows.subList(idx, flows.size), money)
                            val first = smoothed[0]
                            val floor = closedInfo(months[anchor + idx]).sum
                            val life = maxOf(first.life.v, floor.v)
                            last = first.copy(
                                life = Kop(life),
                                capacity = if (first.capacity.v >= 0L) {
                                    Kop(maxOf(first.capacity.v, life))
                                } else {
                                    first.capacity
                                },
                            )
                            newLevels[anchor + idx] = last.life
                            newCaps[anchor + idx] = last
                            money = Kop(money.v + flows[idx].v - life)
                            idx += 1
                        }
                        // За горизонтом нормы жизнь остаётся последней ровной, как и раньше.
                        for (i in anchor + flows.size until months.size) {
                            newLevels[i] = last.life
                            newCaps[i] = last
                        }
                    }
                    false -> {
                        var money = finalPlan[anchor].moneyStart
                        for (i in anchor until months.size) {
                            val ym = months[i]
                            val flow = monthFlows.getValue(ym)
                            val remainder = Kop(
                                incomeSum(ym).v - flow.obligationSum.v + rec.moneyDelta(ym).v +
                                    flow.transferDelta.v + cardOwnGain(ym).v,
                            )
                            val planned = flow.obligations.filter { it.ref in plannedSpendRefs }.sumOf { it.amount.v }
                            val available = money.v + remainder.v + planned
                            val life = Kop(available.coerceAtLeast(0L))
                            newLevels[i] = life
                            newCaps[i] = PlanMonth(
                                moneyStart = money,
                                remainder = remainder,
                                life = life,
                                capacity = Kop(available),
                                short = available < 0L,
                                narrowMonths = 1,
                                plannedSpend = Kop(planned),
                            )
                            money = Kop(money.v + remainder.v + minOf(planned, life.v) - life.v)
                        }
                    }
                    null -> {
                        // «Как раньше»: с месяца записи снова действует расчёт по ёмкости без выравнивания.
                        for (i in anchor until months.size) {
                            newLevels[i] = levels.getOrElse(i) { levels.last() }
                            newCaps[i] = capacityBase.getOrNull(i) ?: capacityBase.last()
                        }
                    }
                }
                finalPlan = buildPlan(
                    newLevels, newCaps, { ym -> rec.moneyDelta(ym) },
                    monthFlows, rec.correctionByPart,
                    deltaDays = deltaDays,
                    rework = true,
                    lifeBeforeObs = lifeBeforeObs,
                    reconcileByDay = rec.reconcileByDay,
                )
            }
        }

        val policy = profile.remainderPolicy
        val free = LinkedHashMap<YearMonth, Kop>(months.size)
        val next = LinkedHashMap<YearMonth, Kop>(months.size)
        months.forEachIndexed { i, ym ->
            val month = finalPlan[i]
            // Движение самой политики в этом месяце, уже записанное в график или в переводы.
            val moved = when (policy) {
                RemainderPolicy.NONE -> 0L
                RemainderPolicy.PREPAY -> sched.firstOrNull { it.ym == ym }?.policy?.v ?: 0L
                RemainderPolicy.SAVINGS -> requested[ym]?.v ?: 0L
            }
            // Остаток месяца это только его собственные деньги: доходы минус обязательства и жизнь.
            // Запас прошлых месяцев политика не трогает (ответ владельца 05.12): иначе забирался
            // буфер, и жизнь следующих месяцев оказывалась выше расчёта.
            val flow = Kop(month.moneyEnd.v - month.moneyStart.v + moved)
            free[ym] = flow
            // Сколько политика может взять в этом месяце: долг не больше остатка, деньги двигаются всегда.
            val room = if (policy == RemainderPolicy.PREPAY) roomFor(ym, requested, sched) else Long.MAX_VALUE
            val take = if (flow.v > 0L && policy.appliesOn(ym, asOf, profile.prepayDay)) minOf(flow.v, room) else 0L
            next[ym] = Kop(take)
        }
        return RemainderPass(free, next, sched, moves, rec, finalPlan, reason, planUsed, strategy = strategy)
    }

    /**
     * Сколько остатка месяца может уйти в досрочку: остаток долга на этот месяц.
     * Из прошлого прохода видно, сколько политика попросила и сколько получила: если получила меньше,
     * долг кончился, и больше взять неоткуда.
     */
    private fun roomFor(ym: YearMonth, requested: Map<YearMonth, Kop>, sched: List<LoanMonth>): Long {
        val month = sched.firstOrNull { it.ym == ym } ?: return 0L
        if (month.policy.v < (requested[ym]?.v ?: 0L)) return month.policy.v
        val left = month.rows.sumOf { it.balance.v }
        return maxOf(left, month.policy.v)
    }

    /**
     * Уровни по месяцам: ровная сумма, которую человек видит.
     *
     * Ручной записи уровня (levelTerms) больше нет в интерфейсе (B-615), поэтому для профилей без
     * неё ровная жизнь равна ёмкости месяца: сглаживание по доходам и обязательствам уже дало
     * нужную сумму (B-603, B-617). Порог и удержание прежнего уровня остаются только для старых
     * файлов с записанным уровнем: заданная человеком сумма берётся как есть (FIN-LEVEL).
     */
    private fun levelsFor(capacities: List<PlanMonth>): List<Kop> {
        if (capacities.isEmpty()) return emptyList()
        if (profile.levelTerms.isEmpty()) {
            val last = capacities.last().life
            return months.indices.map { i -> capacities.getOrNull(i)?.life ?: last }
        }
        var previous: Kop? = null
        return months.indices.map { i ->
            val cap = capacities.getOrNull(i) ?: return@map (previous ?: Kop(0))
            // Запись уровня из старого файла продолжает действовать: ручной уровень убран из
            // интерфейса (B-615), но прошлое не пересчитывается.
            val desired = if (profile.fixedSideNow == FixedSide.PREPAY) null else profile.levelOn(months[i])
            val applied = if (desired != null) {
                desired
            } else {
                val decision = com.wolfpaw.consigliere.core.plan.nextLevel(previous, cap.life)
                // Понижение без согласия человека не применяется: остаётся прошлый уровень.
                if (decision.change == LevelChange.LOWERED) previous ?: cap.life else decision.level
            }
            previous = applied
            applied
        }
    }

    private fun buildPlan(
        levels: List<Kop>,
        capacities: List<PlanMonth>,
        delta: (YearMonth) -> Kop,
        monthFlows: Map<YearMonth, MonthFlow>,
        corrections: Map<Date, Kop>,
        deltaDays: Map<YearMonth, LongArray> = emptyMap(),
        /** Итоговый план после сверки: деньги считаются от факта, части ограничены остатком. */
        rework: Boolean = false,
        /** Сколько базовый план уже прожил к наблюдениям этого месяца. */
        lifeBeforeObs: Map<Date, Long> = emptyMap(),
        /** Отрицательные строки сверки по дням: они уже потрачены и входят в лимит части. */
        reconcileByDay: Map<Date, Kop> = emptyMap(),
    ): List<MonthBudget> {
        val out = ArrayList<MonthBudget>(months.size)
        var money = profile.startMoney
        months.forEachIndexed { i, ym ->
            val flow = monthFlows.getValue(ym)
            // Излишек погашения карты сверх долга остаётся своими деньгами и приходит в остаток месяца (B-01).
            val remainder = Kop(
                incomeSum(ym).v - flow.obligationSum.v + delta(ym).v + flow.transferDelta.v + cardOwnGain(ym).v,
            )
            // За горизонтом нормы ёмкость не пересчитана: остаётся последняя, а не ноль (иначе
            // таблица на двадцать лет показала бы ёмкость 0 в каждом дальнем месяце).
            val cap = capacities.getOrNull(i) ?: capacities.lastOrNull()
            val capacity = cap?.life ?: Kop(0)
            val rawLife = levels.getOrNull(i) ?: capacity
            val shortMonth = (cap?.capacity ?: Kop(0)).v < 0L
            val closed = closedInfo(ym)
            val closedFloor = closed.sum
            val baseLife = when {
                // Нехватка: даже при нулевой жизни обязательства не покрываются. Жизнь обнуляется,
                // уровень остаётся желаемым и показывается отдельно (FIN-SHORTAGE).
                shortMonth -> Kop(0)
                closed.allClosed -> closedFloor
                else -> prorateFirstMonth(ym, rawLife)
            }
            // Закрытая часть это снимок прошлого: ни понижение уровня, ни нехватка её не отменяют.
            // Поэтому жизнь месяца не ниже суммы закрытых частей, а сумма allotted равна жизни
            // всегда (FIN-PARTS): открытые части получают только остаток.
            // B-600 (решение владельца 18.12): свободные траты не выше остатка денег месяца:
            // деньги на начало плюс доходы минус обязательства, переводы и свои деньги карты.
            // Будущие тонкие месяцы учтены уровнем и ёмкостью (с жирного откладываем).
            // Разовые покупки месяца (B-613): покупка тратит свободный лимит месяца, поэтому
            // деньги до покупки это available + plannedSpend. Лимит остаётся 100, покупка 10
            // показывается как потрачено 10 из 100, а на жизнь остаётся 90.
            val plannedSpends = flow.obligations.filter { it.ref in plannedSpendRefs }
            val plannedSpend = plannedSpends.sumOf { it.amount.v }
            val monthIncomes = incomes(ym)
            val monthOwnGains = ownGains(ym)
            // B-594 (решение владельца 18.12): лимит периода не больше денег на счетах до следующего
            // прихода. Деньги дня это начало месяца, поправка сверки, доходы минус обязательства,
            // переводы и свои деньги карты по этот день включительно. Прошлое не пересчитываем.
            var dayCorrections: List<Kop> = emptyList()
            val cashDays = if (ym < asOf.ym) null else {
                // Разовые покупки уже внутри лимита жизни, поэтому в деньгах для раздачи по частям
                // их не вычитаем ещё раз: лимит части это и есть деньги на жизнь вместе с покупкой.
                val cashObl = if (plannedSpend == 0L) flow.obligations else flow.obligations.filter { it.ref !in plannedSpendRefs }
                val arr = dailyCash(ym, money, monthIncomes, cashObl, flow.transfers, monthOwnGains)
                // Поправка сверки видна со дня наблюдения (волна 356, B-594).
                val dd = deltaDays[ym]
                if (dd == null) {
                    arr[arr.lastIndex] += delta(ym).v
                } else {
                    var acc = 0L
                    val cumulative = LongArray(ym.last.d + 1)
                    for (d in 1..ym.last.d) {
                        acc += dd[d]
                        arr[d] += acc
                        cumulative[d] = acc
                    }
                    arr[arr.lastIndex] += delta(ym).v - acc
                    dayCorrections = cumulative.map { Kop(it) }
                }
                arr
            }
            // Путь денег для ограничения частей: та же сумма, но без уже прожитой по плану жизни,
            // которая сидит в разнице сверки. Нужен только расчёту лимита; деньги месяца и
            // объяснение по-прежнему считаются от остатка и условий.
            val capDays = if (cashDays == null || !rework) {
                cashDays
            } else {
                val arr = cashDays.copyOf()
                if (rework && ym == asOf.ym && lifeBeforeObs.isNotEmpty()) {
                    val obs = lifeBeforeObs.keys.filter { it.ym == ym }.sorted()
                    var j = 0
                    var life = 0L
                    for (d in 1..ym.last.d) {
                        while (j < obs.size && obs[j].d <= d) {
                            life = lifeBeforeObs.getValue(obs[j])
                            j += 1
                        }
                        arr[d] -= life
                    }
                }
                arr
            }
            val available = Kop(money.v + remainder.v)
            // Закрытая часть это снимок прошлого: она не ниже своего снимка, даже если денег в месяце нет.
            val life = Kop(maxOf(closedFloor.v, minOf(baseLife.v, available.v + plannedSpend)).coerceAtLeast(0L))
            val cashAt: ((Date) -> Long)? = cashDays?.let { arr -> { d: Date -> arr[d.d.coerceIn(0, arr.lastIndex)] } }
            val capAt: ((Date) -> Long)? = capDays?.let { arr -> { d: Date -> arr[d.d.coerceIn(0, arr.lastIndex)] } }
            val monthParts = if (rework && capAt != null) {
                partsCapped(ym, life, capAt, reconcileByDay, plannedSpends)
            } else {
                partsInternal(ym, life, cashAt)
            }
            val planMonth = PlanMonth(
                moneyStart = money,
                remainder = remainder,
                life = Kop(life.v.coerceAtLeast(0)),
                capacity = cap?.capacity ?: Kop(0),
                short = (cap?.capacity ?: Kop(0)).v < 0L,
                narrowMonths = cap?.narrowMonths ?: 1,
                plannedSpend = Kop(plannedSpend),
            )
            out += MonthBudget(
                ym, monthIncomes, flow.obligations, planMonth, monthParts,
                capacityKop = cap?.capacity ?: capacity,
                transfers = flow.transfers,
                ownGains = monthOwnGains,
                correctionByPart = corrections.filterKeys { it.ym == ym },
                moneyDelta = delta(ym),
                plannedSpends = plannedSpends,
                correctionByDay = dayCorrections,
            )
            money = planMonth.moneyEnd
        }
        return out
    }

    /** Первый месяц начинается с точки отсчёта: норма делится на остаток дней, а не на весь месяц. */
    private fun prorateFirstMonth(ym: YearMonth, life: Kop): Kop {
        if (ym != profile.startMonth) return life
        val daysInMonth = ym.last.d
        val startDay = profile.startDate.d
        if (startDay <= 1) return life
        val left = daysInMonth - startDay + 1
        return Kop(divRound(life.v * left, daysInMonth.toLong()))
    }

    /**
     * Снимки закрытых частей месяца по фактическим границам: граница выплаты, попавшая внутрь
     * закрытой части, её не режет, поэтому часть остаётся той же, что в снимке. Сумма и признак
     * «все части закрыты» считаются по этим же границам, иначе жизнь месяца и сумма частей
     * расходятся, когда выплату передвинули задним числом.
     */
    private class ClosedInfo(val allClosed: Boolean, val sum: Kop)

    private fun closedInfo(ym: YearMonth): ClosedInfo {
        val from = if (ym == profile.startMonth) profile.startDate else ym.first
        // Прошлый месяц без периодов: одна часть месяц целиком (B-601).
        if (ym < asOf.ym) {
            val c = profile.closedParts.firstOrNull { it.start == from && it.end == ym.last }
            return ClosedInfo(c != null, Kop(c?.allotted?.v ?: 0L))
        }
        val closedHere = profile.closedParts.filter { it.start.ym == ym }
        val raw = partStarts(ym)
        val starts = (raw.filter { start ->
            closedHere.none { c -> start > c.start && start <= c.end }
        } + closedHere.map { it.start })
            .filter { it >= from }
            .distinct()
            .sorted()
        val frozen = profile.closedParts.associateBy { it.start }
        var sum = 0L
        var allClosed = starts.isNotEmpty()
        for (s in starts) {
            val c = frozen[s]
            if (c == null) allClosed = false else sum += c.allotted.v
        }
        return ClosedInfo(allClosed, Kop(sum))
    }

    private fun partStarts(ym: YearMonth): List<Date> {
        val from = if (ym == profile.startMonth) profile.startDate else ym.first
        // Прошлый месяц без периодов: одна часть месяц целиком (B-601).
        if (ym < asOf.ym) return listOf(from)
        // Одинаковая дата у двух выплат режет период один раз: границы объединяются.
        return (listOf(from) + periodBoundaries(ym).filter { it > from }).distinct().sorted()
    }

    /**
     * Границы периодов месяца. Пустой список дней у человека значит «по датам выплат»: аванс и зарплата
     * каждой работы открывают новый период в свой день, с календарным переносом. Заданные человеком дни
     * заменяют даты выплат, а не дополняют их: иначе убрать выплату из границ было бы нельзя.
     */
    private fun periodBoundaries(ym: YearMonth): List<Date> {
        val fixed = profile.periodStarts
        if (fixed.isNotEmpty()) return fixed.map { ym.day(it) }
        // Две даты из условий работ (дни аванса и зарплаты), без календарного переноса: перенос
        // двигает дату прихода, но не режет период (решение владельца 17.12, B-601).
        return profile.jobs.mapNotNull { j -> j.terms.lastOrNull() }
            .flatMap { listOf(it.advanceDay, it.salaryDay) }
            .distinct().sorted().map { ym.day(it) }
    }

    /**
     * Части месяца: границы это дни выплат или заданные человеком дни периодов. Деньги делятся по числу дней
     * в копейках, сумма частей равна норме точно (FIN-PARTS). В первый месяц начало это точка отсчёта,
     * а не 1-е число. Переноса экономии и перерасхода между частями нет (B-603).
     */
    fun parts(ym: YearMonth, life: Kop): List<MonthPart> = partsInternal(ym, life)

    /**
     * Итоговые части после сверки: лимит каждой открытой части не больше реальных денег
     * на её конец плюс уже потраченное, что в этих деньгах сидит.
     *
     * Сверка уменьшает остаток счёта на сумму недостачи. Эта недостача уже стала тратой части
     * («Без категории»), поэтому деньги на конец периода дают только остаток, а прежняя трата
     * возвращается в общий лимит: иначе одна и та же недостача вычиталась бы дважды.
     * Освободившаяся от раннего периода сумма уходит следующим открытым частям: месяц не теряет
     * свой лимит, а до зарплаты видно ровно столько, сколько лежит на счетах после платежей.
     */
    private fun partsCapped(
        ym: YearMonth,
        life: Kop,
        cashAt: (Date) -> Long,
        reconcileByDay: Map<Date, Kop>,
        plannedSpends: List<Obligation>,
    ): List<MonthPart> {
        val from = if (ym == profile.startMonth) profile.startDate else ym.first
        val closedHere = profile.closedParts.filter { it.start.ym == ym }
        val raw = partStarts(ym)
        val starts = (raw.filter { start ->
            closedHere.none { c -> start > c.start && start <= c.end }
        } + closedHere.map { it.start })
            .filter { it >= from }
            .distinct()
            .sorted()
        val bounds = starts.mapIndexed { i, s -> s to (if (i + 1 < starts.size) starts[i + 1].plusDays(-1) else ym.last) }
        val frozen = profile.closedParts.associateBy { it.start }
        val openIdx = bounds.indices.filter { frozen[bounds[it].first] == null }
        val frozenSum = bounds.indices.sumOf { frozen[bounds[it].first]?.allotted?.v ?: 0L }
        val openMoney = (life.v - frozenSum).coerceAtLeast(0L)
        val openWeights = openIdx.map { (bounds[it].second.epochDay - bounds[it].first.epochDay + 1).toInt() }

        // Последнее наблюдение этого месяца: траты до него уже отражены в факте остатка.
        // Траты после него в деньги ещё не попали и уменьшают остаток через «потрачено» части.
        val anchor = profile.observations.filter { it.date <= asOf }
            .maxWithOrNull(com.wolfpaw.consigliere.core.model.observationOrder)?.date
            ?.takeIf { it.ym == ym }

        fun partSpend(part: MonthPart): Long {
            val before = if (anchor != null && anchor.ym == ym) {
                // Покупки, записанные заранее, уже входят в plannedSpends ниже. В факте до
                // наблюдения их не повторяем, иначе одна трата считалась бы дважды.
                val factOps = profile.ops.filter { it.id.v !in advanceOpIds }
                partItemizedOn(part, factOps, anchor, profile.accounts).v +
                    partUnknownOn(part, reconcileByDay, anchor).v
            } else {
                0L
            }
            val planned = plannedSpends.filter { part.contains(it.date) }.sumOf { it.amount.v }
            return before + planned
        }

        val out = LongArray(bounds.size)
        bounds.forEachIndexed { i, (s, _) -> frozen[s]?.let { out[i] = it.allotted.v } }
        // Решение владельца 20.12: плановая трата в следующем периоде не оставляет его в минусе.
        // Сначала период получает свою плановую трату и долю минимального остатка по дням, а
        // недостающее перераспределяется из других открытых периодов этого месяца.
        val targets = plannedPeriodTargets(
            openMoney = openMoney,
            bounds = bounds,
            openIdx = openIdx,
            openWeights = openWeights,
            plannedSpends = plannedSpends,
            minFree = profile.minFreeOn(ym)?.v ?: 0L,
        )
        var cumLimit = 0L
        var cumSpent = 0L
        // Остаток, не влезший в ранний период из-за денег на его конец, идёт следующим открытым
        // периодам по числу дней. При обычных долях без плановой траты это прежний алгоритм.
        var spill = 0L
        for ((pos, idx) in openIdx.withIndex()) {
            val end = bounds[idx].second
            val extra = if (pos == openIdx.lastIndex) {
                spill
            } else {
                splitKop(Kop(spill), openWeights.subList(pos, openWeights.size))[0].v
            }
            spill -= extra
            val want = targets[pos] + extra
            cumSpent += partSpend(MonthPart(bounds[idx].first, end, Kop(0)))
            val room = (cashAt(end) + cumSpent - cumLimit).coerceAtLeast(0L)
            val give = minOf(want, room)
            out[idx] = give
            cumLimit += give
            spill += want - give
        }
        // Сумма частей всегда равна жизни месяца (FIN-PARTS). Если деньги на конец месяца
        // не покрыли остаток открытых частей, остаток получает последняя: иначе месяц потерял бы
        // часть своего лимита, а не только отложил его на следующий период.
        if (spill > 0L && openIdx.isNotEmpty()) out[openIdx.last()] += spill
        val openers = paydayOpeners(ym)
        return bounds.mapIndexed { i, (s, e) ->
            MonthPart(s, e, Kop(out[i]), openers[s])
        }
    }

    /**
     * Доли открытых частей до ограничения деньгами на конец периода.
     *
     * Без плановой траты это прежнее деление жизни месяца по дням. Если в части есть плановая
     * трата, её доля поднимается до этой траты плюс минимальный остаток на жизнь, приходящийся
     * на дни части. Недостающее берётся у других открытых частей пропорционально их дням.
     * Когда на все такие доли денег месяца не хватает, деление остаётся прежним: нехватка
     * не прячется, её показывает обычный расчёт.
     */
    private fun plannedPeriodTargets(
        openMoney: Long,
        bounds: List<Pair<Date, Date>>,
        openIdx: List<Int>,
        openWeights: List<Int>,
        plannedSpends: List<Obligation>,
        minFree: Long,
    ): LongArray {
        val base = LongArray(openIdx.size)
        var remaining = openMoney
        for (pos in openIdx.indices) {
            val want = if (pos == openIdx.lastIndex) {
                remaining
            } else {
                splitKop(Kop(remaining), openWeights.subList(pos, openWeights.size))[0].v
            }
            base[pos] = want
            remaining -= want
        }
        if (remaining != 0L && base.isNotEmpty()) base[base.lastIndex] += remaining
        if (openIdx.isEmpty() || plannedSpends.isEmpty()) return base

        val partDays = bounds.map { (s, e) -> (e.epochDay - s.epochDay + 1).toInt() }
        val minShares = if (minFree > 0L) splitKop(Kop(minFree), partDays) else partDays.map { Kop(0) }
        val plannedOnly = LongArray(openIdx.size)
        val floors = LongArray(openIdx.size)
        var sumPlanned = 0L
        var sumFloors = 0L
        for (pos in openIdx.indices) {
            val idx = openIdx[pos]
            val (s, e) = bounds[idx]
            val planned = plannedSpends.filter { it.date >= s && it.date <= e }.sumOf { it.amount.v }
            if (planned > 0L) {
                plannedOnly[pos] = planned
                floors[pos] = planned + minShares[idx].v
                sumPlanned += planned
                sumFloors += floors[pos]
            }
        }
        if (sumPlanned == 0L) return base

        // Если денег месяца не хватает даже на плановые траты, отдаём их частям с планом
        // по дням: нехватка остаётся видимой, но не прячется в других периодах.
        if (sumPlanned > openMoney) {
            val takers = openIdx.indices.filter { plannedOnly[it] > 0L }
            val shares = splitKop(Kop(openMoney), takers.map { openWeights[it] })
            return LongArray(openIdx.size).also { result ->
                takers.forEachIndexed { j, pos -> result[pos] = shares[j].v }
            }
        }

        // На плановые траты денег хватает, а на все минимальные остатки после них ещё нет:
        // сначала траты целиком, затем остаток месяца в те же части пропорционально дням.
        if (sumFloors > openMoney) {
            val takers = openIdx.indices.filter { plannedOnly[it] > 0L }
            val extra = splitKop(Kop(openMoney - sumPlanned), takers.map { openWeights[it] })
            return LongArray(openIdx.size).also { result ->
                takers.forEachIndexed { j, pos ->
                    result[pos] = plannedOnly[pos] + extra[j].v
                }
            }
        }

        val out = base.copyOf()
        var deficit = 0L
        for (i in out.indices) {
            if (out[i] < floors[i]) {
                deficit += floors[i] - out[i]
                out[i] = floors[i]
            }
        }
        var need = deficit
        while (need > 0L) {
            val donors = out.indices.filter { out[it] > floors[it] }
            if (donors.isEmpty()) return base
            val shares = splitKop(Kop(need), donors.map { openWeights[it] })
            var given = 0L
            donors.forEachIndexed { j, i ->
                val take = minOf(shares[j].v, out[i] - floors[i])
                out[i] -= take
                given += take
            }
            if (given == 0L) return base
            need -= given
        }
        return out
    }

    /**
     * Наибольший лимит части: деньги на счетах до следующей зарплаты, то есть на конец последнего
     * дня части ([cashAt]), минус уже выделенное до неё [prior] (решение владельца 18.12, B-594).
     */
    private fun maxAllotForPart(end: Date, prior: Long, cashAt: (Date) -> Long): Long =
        (cashAt(end) - prior).coerceAtLeast(0L)

    /**
     * Доли открытых частей месяца с учётом денег на счетах. Без ограничений доли прежние: по дням,
     * остаток копеек первым. Если деньги части меньше её доли, часть получает сколько помещается,
     * а остаток уходит следующим открытым частям (после зарплаты можно получить всю сумму месяца).
     */
    private fun allocateOpen(
        bounds: List<Pair<Date, Date>>,
        frozen: Map<Date, com.wolfpaw.consigliere.core.model.ClosedPart>,
        openWeights: List<Int>,
        openMoney: Long,
        cashAt: (Date) -> Long,
    ): List<Long> {
        val base = splitKop(Kop(openMoney), openWeights).map { it.v }
        var prior = 0L
        var baseFits = true
        var k = 0
        for ((s, e) in bounds) {
            val c = frozen[s]
            if (c != null) {
                prior += c.allotted.v
            } else {
                val want = base[k++]
                if (want > maxAllotForPart(e, prior, cashAt)) {
                    baseFits = false
                    break
                }
                prior += want
            }
        }
        if (baseFits) return base
        val out = LongArray(openWeights.size)
        var pool = openMoney
        prior = 0L
        var pos = 0
        for ((s, e) in bounds) {
            val c = frozen[s]
            if (c != null) {
                prior += c.allotted.v
                continue
            }
            val want = if (pos == openWeights.lastIndex) {
                pool
            } else {
                splitKop(Kop(pool), openWeights.subList(pos, openWeights.size))[0].v
            }
            val cap = maxAllotForPart(e, prior, cashAt)
            val give = minOf(want, maxOf(0L, cap))
            out[pos] = give
            pool -= give
            prior += give
            pos++
        }
        return out.toList()
    }

    private fun partsInternal(
        ym: YearMonth,
        life: Kop,
        cashAt: ((Date) -> Long)? = null,
    ): List<MonthPart> {
        val from = if (ym == profile.startMonth) profile.startDate else ym.first
        // Прошлый месяц без периодов: одна часть месяц целиком (решение владельца 17.12, B-601).
        if (ym < asOf.ym) {
            // Снимок месяца целиком: старый снимок части (конец раньше конца месяца) не подходит.
            val frozen = profile.closedParts.firstOrNull { it.start == from && it.end == ym.last }
            return listOf(MonthPart(from, ym.last, frozen?.allotted ?: life, paydayOpeners(ym)[from]))
        }
        // Закрытая часть держит свои границы: выплату могли передвинуть задним числом, но уже прожитые
        // дни не должны получить другой лимит. Точка выплаты внутри закрытого интервала не режет его,
        // а начало снимка становится границей, даже если новой выплаты в этот день больше нет.
        val closedHere = profile.closedParts.filter { it.start.ym == ym }
        val raw = partStarts(ym)
        val starts = (raw.filter { start ->
            closedHere.none { c -> start > c.start && start <= c.end }
        } + closedHere.map { it.start })
            .filter { it >= from }
            .distinct()
            .sorted()
        val bounds = starts.mapIndexed { i, s -> s to (if (i + 1 < starts.size) starts[i + 1].plusDays(-1) else ym.last) }
        val frozen = profile.closedParts.associateBy { it.start }
        val openIdx = bounds.indices.filter { frozen[bounds[it].first] == null }
        val frozenSum = bounds.indices.sumOf { frozen[bounds[it].first]?.allotted?.v ?: 0L }
        val openWeights = openIdx.map { (bounds[it].second.epochDay - bounds[it].first.epochDay + 1).toInt() }
        // Открытым частям остаётся норма минус уже закрытое. Если норма стала меньше закрытого,
        // делить нечего: отрицательный лимит «можно потратить минус 8 181 ₽» это не число, а ошибка.
        val openMoney = (life.v - frozenSum).coerceAtLeast(0L)
        val openShares: List<Kop> = if (openIdx.isEmpty()) {
            emptyList()
        } else if (cashAt == null) {
            splitKop(Kop(openMoney), openWeights)
        } else {
            allocateOpen(bounds, frozen, openWeights, openMoney, cashAt).map { Kop(it) }
        }
        var k = 0
        val openers = paydayOpeners(ym)
        val result = bounds.mapIndexed { i, (s, e) ->
            MonthPart(s, e, frozen[s]?.allotted ?: openShares[k++], openers[s])
        }
        return result
    }

    /** Дни выплат месяца: аванс и зарплата каждой работы. По ним и режутся части. */
    fun paydays(ym: YearMonth): List<Date> = profile.jobs.flatMap { job ->
        // Части месяца режут только регулярные выплаты: аванс и зарплата. Отпускные, больничный
        // и разовые доходы периода не дробят: они приходят в уже наступившую часть.
        book.payments(job, ym).filter { it.title.startsWith("Аванс") || it.title.startsWith("Зарплата") }.map { it.date }
    }.sorted()

    /**
     * Чем открывается день: зарплатой или авансом. Нужно для подписи периода на главном
     * (`B-395`): часть, которая кончается за день до зарплаты, называется «до зарплаты».
     */
    private fun paydayOpeners(ym: YearMonth): Map<Date, PartOpener> {
        val out = HashMap<Date, PartOpener>()
        profile.jobs.forEach { job ->
            val t = job.terms.lastOrNull() ?: return@forEach
            out[ym.day(t.advanceDay)] = PartOpener.ADVANCE
            out[ym.day(t.salaryDay)] = PartOpener.SALARY
        }
        return out
    }

    /**
     * Свободные деньги на дату: свои счета и наличные минус долг карт, без защищённых счетов.
     *
     * Пока сверки не было, это прогноз по плану: стартовые деньги плюс доходы минус обязательства
     * минус жизнь. После сверки это факт из последних наблюдений плюс движение плана от дня
     * наблюдения до [d]. Поправка сверки в факте уже есть, поэтому её из движения вычитаем, иначе
     * один и тот же перерасход считался бы дважды.
     */
    fun freeMoneyOn(d: Date): Kop {
        val last = profile.observations.filter { it.date <= d }.maxWithOrNull(com.wolfpaw.consigliere.core.model.observationOrder)
        if (last != null) {
            // Факт на день последней сверки: остатки наблюдений и привязанные движения, без раздачи плана.
            val fact = accountEstimatesOn(last.date, allocateToPlan = false)
                .filter { !it.protectedMoney && !it.rateMissing }
                .sumOf { it.rub.v }
            // Движение плана от дня сверки до d без поправок сверки: поправки уже в факте.
            val monthAtD = plan.lastOrNull { it.ym <= d.ym } ?: plan.lastOrNull() ?: return Kop(fact)
            val monthAtLast = plan.firstOrNull { it.ym == last.date.ym } ?: monthAtD
            // moneyOn в конце месяца отдаёт moneyEnd, где поправка месяца уже сидит. Поправки
            // прошлых месяцев сидят в начале каждого следующего месяца. Убираем их, чтобы
            // движение плана было только доходами, обязательствами и жизнью.
            fun withoutCorrections(m: MonthBudget, date: Date): Long {
                val before = reconciliation.moneyDeltaByMonth
                    .filterKeys { it < m.ym }
                    .values.sumOf { it.v }
                // Внутри месяца поправка уже видна по дням (B-669), в конце месяца это вся delta.
                val own = if (date >= m.ym.last) {
                    reconciliation.moneyDelta(m.ym).v
                } else {
                    m.correctionByDay.getOrNull(date.d)?.v ?: 0L
                }
                return m.moneyOn(date).v - before - own
            }
            val planMove = withoutCorrections(monthAtD, d) - withoutCorrections(monthAtLast, last.date)
            // Факт на дату сверки уже без неподтверждённых строк, но движение плана от неё до
            // сегодняшнего дня их включает. Пока сверка была вчера или раньше, сегодняшний
            // неподтверждённый доход ещё не пришёл, а платёж ещё не прошёл: исключаем их ровно
            // один раз. Если сверка сегодня, fact + planMove их уже не содержит (B-442).
            val pendingToday = if (d == asOf && last.date < d) pendingMoney(d).v else 0L
            return Kop(fact + planMove - pendingToday)
        }
        val month = plan.lastOrNull { it.ym <= d.ym } ?: return profile.startMoney
        if (d.ym > plan.last().ym) return plan.last().moneyEnd
        // В последний день месяца moneyOn отдаёт moneyEnd, где поправка сверки уже есть.
        if (d == d.ym.last) return Kop(month.moneyOn(d).v - pendingMoney(d).v)
        // Сверки на дату [d] ещё не было: поправка месяца из будущего наблюдения сюда не входит
        // (B-669). После первой сверки работает ветка выше, где факт уже содержит поправку.
        return Kop(month.moneyOn(d).v - pendingMoney(d).v)
    }

    /**
     * Деньги сегодняшних строк, которые ещё не подтверждены: доходы плюс, платежи минус.
     *
     * План месяца и книга считаются как раньше: они отвечают на вопрос «что будет по условиям».
     * А свободные деньги на сегодня отвечают на вопрос «что есть сейчас», поэтому до подтверждения
     * зарплата в них не входит, а неподтверждённый платёж не вычитается (решение владельца 10.12).
     * Со следующего дня строки в [pendingOn] уже нет: она считается по плану сама.
     */
    private fun pendingMoney(d: Date): Kop {
        if (d != asOf) return Kop(0)
        return Kop(pendingOn(d).sumOf { if (it.kind == FlowKind.INCOME) it.amount.v else -it.amount.v })
    }

    /**
     * Оценки по счетам на дату. В обычном режиме сумма оценок свободных счетов равна прогнозу
     * [freeMoneyOn]. В режиме [factOnly] это факт последних остатков и записей: его сумма равна
     * «Своим деньгам», а план остаётся отдельным числом (FIN-MONEY-FACT).
     */
    fun accountEstimatesOn(
        d: Date,
        allocateToPlan: Boolean = true,
        factOnly: Boolean = false,
    ): List<AccountEstimate> {
        val known = LinkedHashMap<AccountId, Kop>()
        val bound = LinkedHashMap<AccountId, Kop>()
        val seen = LinkedHashMap<AccountId, Date>()
        val credits = cashCredits(profile)
        // Сегодняшние неподтверждённые строки не двигают и оценки счетов: иначе сумма оценок
        // разошлась бы со свободными деньгами (FIN-MONEY-AGGREGATE).
        val pendingKeys: Set<Pair<String, Date>> =
            if (d == asOf) pendingOn(d).mapTo(HashSet()) { it.ref to it.date } else emptySet()
        profile.accounts.forEach { a ->
            val obs = profile.observationsOf(a.id).lastOrNull { it.date <= d }
            if (obs != null) {
                known[a.id] = obs.balance
                seen[a.id] = obs.date
            }
            // Записи человека (переводы, снятия наличных) это факт, они действуют и без сверки.
            // План в факт не входит: ни обязательства, ни доходы, ни погашения карт (FIN-MONEY-FACT).
            val since = obs?.date ?: profile.startDate
            var sum = 0L
            if (factOnly && a.kind == Account.Kind.CREDIT_CARD) {
                // Свои деньги карты это только переплата из наблюдения или профиля. Погашение
                // уменьшает долг, а не прибавляет своих денег: долг считается отдельно.
            } else {
                if (!factOnly) {
                    plan.forEach { m ->
                        m.obligations.forEach { o ->
                            if (o.account == a.id && (o.ref to o.date) !in pendingKeys &&
                                o.date > since && o.date <= d
                            ) {
                                sum -= o.amount.v
                            }
                        }
                    }
                    cardPays.forEach { o ->
                        if (o.kind == OneOffKind.CARD_PAY && o.card == a.id &&
                            o.date > since && o.date <= d
                        ) {
                            sum += o.amount.v
                        }
                    }
                    // Доход, у которого указан счёт, приходит на этот счёт. Зарплата без привязки
                    // остаётся общей суммой: приложение не знает, на какую карту её перевели.
                    plan.forEach { m ->
                        m.income.forEach { inc ->
                            if (incomeAccount(inc.ref, inc.date) == a.id && (inc.ref to inc.date) !in pendingKeys &&
                                inc.date > since && inc.date <= d
                            ) {
                                sum += inc.amount.v
                            }
                        }
                    }
                }
                // Переводы: у источника остаток тает, у получателя растёт. У кредитной карты своих денег
                // не прибавляется: платёж по ней уменьшает долг, а его считает график карты.
                transfers.forEach { t ->
                    if (t.date > since && t.date <= d) sum += t.balanceMove(a.id).v
                }
                // Наличные со снятия: на счёт получателя в свою дату, по самой записи.
                credits.forEach { c ->
                    if (c.account == a.id && c.date > since && c.date <= d) sum += c.amount.v
                }
            }
            if (sum != 0L) bound[a.id] = Kop(sum)
        }
        // Долг карты убывает по графику: оценка показывает остаток на дату, а не долг из профиля.
        // В факте правило то же: запись человека, включая плановое погашение карты, считается
        // свершившейся (слова владельца 12.12). Сам долг карты в «Свои деньги» не входит:
        // их даёт только переплата, поэтому второй раз прогноз в сумму не попадает.
        val accounts = profile.accounts.map { a ->
            if (a.kind != Account.Kind.CREDIT_CARD) {
                a
            } else {
                a.copy(debt = cardDebtOn(a, d))
            }
        }
        // Для экрана «На счетах» оценки подгоняются под свободные деньги на дату: их сумма равна
        // прогнозу, и счёт не уходит в минус, хотя общая сумма положительная. Для проверки покупки
        // нужны сырые остатки: человек сравнивает покупку с тем, что лежит в банке.
        // Курс берётся на дату расчёта: суммы счетов в чужой валюте складываются в рубли только через него.
        return accountEstimates(
            accounts,
            if (allocateToPlan && !factOnly) freeMoneyOn(d) else null,
            known,
            bound,
            seen,
            profile.rates,
            d,
        )
    }

    /**
     * Движения денег по счетам для проверки нехватки (`B-52`): платежи плана, доходы с указанным
     * счётом, переводы и наличные со снятия. Одни и те же движения видит [accountEstimatesOn],
     * поэтому два числа на один вопрос не расходятся.
     *
     * Траты на жизнь сюда не входят: приложение не знает, с какой карты человек платит в магазине.
     */
    private val shortMoves: List<ShortMove> by lazy {
        buildList {
            plan.forEach { m ->
                m.obligations.forEach { o ->
                    val account = o.account
                    if (account != null) add(ShortMove(account, o.date, o.title, Kop(-o.amount.v)))
                }
                m.income.forEach { inc ->
                    val account = incomeAccount(inc.ref, inc.date)
                    if (account != null) add(ShortMove(account, inc.date, inc.title, inc.amount))
                }
            }
            transfers.forEach { t ->
                val out = t.balanceMove(t.from)
                if (out.v != 0L) add(ShortMove(t.from, t.date, TRANSFER_SHORT_TITLE, out))
                val into = t.balanceMove(t.to)
                if (into.v != 0L) add(ShortMove(t.to, t.date, TRANSFER_SHORT_TITLE, into))
            }
            // Наличные со снятия приходят на счёт получателя: это занятые у банка деньги, а не доход.
            cashCredits(profile).forEach { c -> add(ShortMove(c.account, c.date, CASH_SHORT_TITLE, c.amount)) }
        }
    }

    /**
     * Счета, которым план приносит доход (решение владельца 02.12, пункт 6, правило «А»).
     *
     * Проверка нехватки сравнивает платежи счёта с его остатком. Когда доход к счёту не привязан,
     * сравнение честно только с одной стороны: карта платит всё, а получает ничего, и минус
     * на карточке вырастает до суммы всех её платежей. Такой счёт не кричит о нехватке,
     * а просит привязать доход: дело это закрывается одним действием.
     */
    val incomeAccounts: Set<AccountId> by lazy {
        plan.flatMap { m -> m.income.mapNotNull { incomeAccount(it.ref, it.date) } }.toSet()
    }

    /**
     * Счета, на которые план приносит деньги: доход или перевод, включая перевод по расписанию.
     *
     * Слова владельца 05.12 (`B-313`): «Может, на эту карту я не получаю доход, но регулярно перевожу
     * с других карт, чтобы вносить платежи». Такой счёт обеспечен, и нехватка на нём честная:
     * переводы уже входят в движения проверки нехватки. Счёт без дохода и без переводов просит
     * не «привязать доход», а настроить перевод.
     *
     * Окно то же, что у проверки нехватки: до конца второго месяца вперёд. Перевод через год
     * сегодняшнюю нехватку не закрывает.
     */
    val fundedAccounts: Set<AccountId> by lazy {
        val endYm = asOf.ym.next().next()
        val end = endYm.last
        // Доход в окне проверки: доход через год сегодняшнюю нехватку не закрывает, как и перевод.
        val incomeNow = plan
            .filter { it.ym >= asOf.ym && it.ym <= endYm }
            .flatMap { m -> m.income.mapNotNull { incomeAccount(it.ref, it.date) } }
            .toSet()
        // Перевод в окне и не в прошлом: один перевод полгода назад не делает счёт обеспеченным навсегда.
        val transferNow = transfers
            .filter { it.date >= asOf && it.date <= end && it.credited.v > 0L }
            .map { it.to }
        incomeNow + transferNow
    }

    /**
     * Нехватка на счетах на дату расчёта [asOf]: где и когда платёж с этого счёта не пройдёт
     * и откуда можно перевести (`B-52`). Считается один раз: план за время жизни движка неизменен.
     *
     * Окно проверки такое же, как в старой программе: до конца второго месяца вперёд. Дальше года
     * смотреть незачем: суммы на счетах это прогноз (FIN-MONEY-AGGREGATE), и через полгода остаток
     * на счёте всё равно считается от сегодняшнего, а не от банковской выписки.
     */
    val accountShorts: List<AccountShort> by lazy {
        val balances = accountEstimatesOn(asOf, allocateToPlan = true).associate { it.account to it.rub }
        accountShortsOf(profile.accounts, balances, movesForShort(asOf), asOf, asOf.ym.next().next().last)
    }

    /**
     * Движения для проверки нехватки и свободного остатка: будущие и сегодняшние неподтверждённые
     * платежи. Остальные сегодняшние строки уже сидят в оценке остатка, поэтому их не повторяем.
     */
    private fun movesForShort(on: Date): List<ShortMove> {
        val pendingToday = if (on == asOf) {
            pendingOn(on).filter { it.kind != FlowKind.INCOME }.mapNotNull { f ->
                val id = f.account ?: return@mapNotNull null
                ShortMove(AccountId(id), f.date, f.title, Kop(-f.amount.v))
            }
        } else {
            emptyList()
        }
        return shortMoves.filter { it.date > on } + pendingToday
    }

    /**
     * Свободные деньги на счетах на дату [on]: только остаток, который остаётся на каждом счёте
     * после его собственных платежей и приходов до того же окна, что у [accountShorts]. Счёт,
     * которому впереди не хватает, свободных денег не даёт: его остаток уже занят его платежами.
     */
    fun accountSpareOn(on: Date = asOf): Map<AccountId, Kop> {
        // Берём настоящие остатки счетов, а не перераспределённый план: иначе свободные деньги
        // раскладываются по счетам и «Сбер · копилка» получает чужую долю.
        val balances = accountEstimatesOn(on, allocateToPlan = false).associate { it.account to it.rub }
        // Свободные деньги это все свои счета, а не только рублёвые для предупреждений о нехватке:
        // валютный счёт по курсу и переплата кредитной карты тоже свои (B-717).
        val freeAccounts = profile.accounts.filter { !it.savings }
        return accountSpareOf(
            profile.accounts, balances, movesForShort(on), on, on.ym.next().next().last, freeAccounts,
        )
    }

    /** Нехватки на счетах по настоящим остаткам счетов, без перераспределения плана. */
    fun accountShortsFactOn(on: Date = asOf, spent: Map<AccountId, Kop> = emptyMap()): List<AccountShort> {
        val balances = accountEstimatesOn(on, allocateToPlan = false).associate { it.account to it.rub }
        // Записанные траты после последней сверки уже потрачены, но в оценку остатка ещё не вошли:
        // уменьшаем ими старт счёта, иначе нехватка остаётся прежней (B-706).
        val start = balances.mapValues { (id, amount) ->
            Kop(amount.v - (spent[id]?.v ?: 0L))
        }
        return accountShortsOf(profile.accounts, start, movesForShort(on), on, on.ym.next().next().last)
    }

    /**
     * Деньги портфеля на его брокерском счёте; null значит, что счёт не выбран или его больше нет.
     *
     * Сумма берётся из того же расчёта, что и экран «На счетах» ([accountEstimatesOn]): иначе строка
     * портфеля и карточка счёта говорили бы разные числа про одно и то же. Перевод на счёт сразу виден:
     * оценка растёт на зачисленное, а свободные деньги на счёте-источнике тают.
     *
     * Портфель в капитал не входит: сумма на счёте уже есть в свободных деньгах, и второй раз её
     * никто не прибавляет. Счёт без курса сравнивать не с чем: [PortfolioMoney.rateMissing] говорит об этом.
     */
    fun portfolioMoney(portfolio: Portfolio, on: Date = asOf): PortfolioMoney? {
        if (portfolio.accounts.isEmpty()) return null
        val estimates = accountEstimatesOn(on)
        // Портфель собирается из нескольких счетов (решение владельца 01.12, `B-211`): деньги это
        // сумма остатков выбранных счетов, а не остаток одного.
        val picked = portfolio.accounts.mapNotNull { id -> estimates.firstOrNull { it.account == id } }
        if (picked.isEmpty()) return null
        val sum = Kop(picked.sumOf { it.rub.v })
        val allKnown = picked.none { it.rateMissing }
        val name = if (picked.size == 1) {
            picked.single().name
        } else {
            picked.size.toString() + " " + if (picked.size in 2..4) "счёта" else "счетов"
        }
        return PortfolioMoney(
            name = name,
            amount = sum,
            rateMissing = !allKnown,
            short = allKnown && sum.v < portfolio.amount.v,
        )
    }

    /**
     * Месяц глазами экрана «Деньги»: карточка, лента по дням, деньги на счетах.
     * [view] - какой месяц смотреть (по умолчанию тот, где сегодня); [today] - «сегодня» экрана.
     */
    /**
     * Поправки суммы на цели по месяцам плана: в месяце действует запись своего месяца
     * или последняя запись раньше него (`Profile.goalCutOn`).
     */
    private fun goalCutsByMonth(months: List<YearMonth>): Map<YearMonth, Kop> {
        if (profile.goalCuts.isEmpty()) return emptyMap()
        return months.mapNotNull { ym ->
            val cut = profile.goalCutOn(ym)
            if (cut.v > 0L) ym to cut else null
        }.toMap()
    }

    /**
     * Сколько урезать сумму на цели с месяца [ym], чтобы жизнь [level] встала в расчёт.
     *
     * Урезание досрочки поднимает расчёт не на свою величину: часть освободившихся денег уходит
     * в проценты банку, потому что долг закрывается позже. Поэтому сумма подбирается двумя
     * замерами плана, а не берётся равной разрыву. Ноль значит «урезать нечего».
     */
    fun goalCutToClose(ym: YearMonth, level: Kop): Kop {
        val monthly = profile.goalMonthly.v
        if (monthly <= 0L) return Kop(0)
        val start = money(ym).month.capacity.v
        val need = level.v - start
        if (need <= 0L) return Kop(0)
        val first = minOf(monthly, need)
        val capFirst = capacityWithGoalCut(ym, first)
        if (capFirst >= level.v) return Kop(first)
        val gain = (capFirst - start).coerceAtLeast(1L)
        val estimate = divRound(divRound(need * first, gain) * 11L, 10L)
        val cut = estimate.coerceIn(0L, monthly)
        if (capacityWithGoalCut(ym, cut) >= level.v) return Kop(cut)
        return Kop(monthly)
    }

    /** Ёмкость месяца при сумме на цели, урезанной с [ym]: пробный план на копии профиля. */
    private fun capacityWithGoalCut(ym: YearMonth, cut: Long): Long =
        Engine(profile.withGoalCut(ym, Kop(cut)), cal, asOf).money(ym).month.capacity.v

    fun money(view: YearMonth? = null, today: Date = asOf): MoneyView {
        val ym = view ?: today.ym
        val mb = plan.firstOrNull { it.ym == ym } ?: plan.last()
        val monthObligations = obligations(mb.ym)
        // Ссылки обязательств: серия траты уже стоит в обязательствах месяца (`B-290`), и её
        // вхождение в дневнике дало бы вторую строку на ту же сумму (найдено 05.12 на волне 185).
        val plannedRefs = monthObligations.map { it.ref }.toSet()
        // Сегодняшние строки без факта живут в блоке подтверждений, а не в ленте месяца:
        // до подтверждения они не деньги, и второй раз их показывать незачем.
        val pending = if (today.ym == mb.ym) pendingOn(today) else emptyList()
        val pendingKeys = pending.mapTo(HashSet()) { it.ref to it.date }
        val flows = (
            incomes(mb.ym).map {
                // Счёт дохода виден в ленте (`B-115`): пусто значит «счёт не указан», а не «Карта».
                Flow(it.date, FlowKind.INCOME, it.title, it.amount, it.ref, incomeAccount(it.ref, it.date)?.v)
            } +
                monthObligations.filter { it.ref !in advanceOpSpendRefs }.map { obligationFlow(it) } +
                // Вхождения трат и переводов это дневник: они видны в ленте, но денег не двигают.
                seriesIn(mb.ym)
                    // Погашение карты по расписанию в ленту не идёт: его строка уже стоит
                    // в обязательствах месяца, и вторая была бы дублем (пункт 17).
                    .filter { it.kind != OpKind.INCOME && !it.payCard }
                    // Трата по серии уже посчитана обязательством месяца: второй строки нет.
                    .filter { it.ref !in plannedRefs }
                    .map { Flow(it.date, FlowKind.SPEND, it.note.ifBlank { "Повтор" }, it.amount, it.ref, it.account.v) }
            ).filter { (it.ref to it.date) !in pendingKeys }.sortedBy { it.date }
        val ops = profile.ops.filter { it.date.ym == mb.ym }
        // Главное число это факт остатков, а не прогноз: сумма последних наблюдений плюс записи
        // человека. План остаётся в блоке месяца и в таблице плана (решение владельца 11.12).
        val estimates = accountEstimatesOn(today, allocateToPlan = false, factOnly = true)
        return MoneyView(
            ym = mb.ym,
            today = today,
            month = mb,
            ops = ops,
            flows = flows,
            pending = pending,
            estimates = estimates,
            freeMoney = Kop(estimates.filter { !it.protectedMoney && !it.rateMissing }.sumOf { it.rub.v }),
            ownAccounts = profile.accounts,
            observations = profile.observations,
            transfers = transfers.filter { it.date.ym == mb.ym },
            shorts = accountShorts,
            reconcileMoves = reconciliation.reconcileByDay
                .filterKeys { it.ym == mb.ym }
                .map { ReconcileMove(it.key, it.value) }
                .sortedBy { it.date },
        )
    }

    /**
     * Плановые строки дня [d], которые ещё не подтверждены: их человек видит в ленте подтверждений.
     *
     * Это единственное место, где сегодняшние строки берутся без фильтра «без факта не считать»:
     * сам расчёт ([incomes], [obligations], [plan]) их уже не видит. Порядок тот же, что в ленте дня:
     * сначала приход, потом платежи.
     */
    fun pendingOn(d: Date): List<Flow> = pendingByDate.getOrPut(d) {
        val income = computeIncomes(d.ym)
            .filter { it.date == d && !facts.containsKey(it.ref to it.date) }
            .map { Flow(it.date, FlowKind.INCOME, it.title, it.amount, it.ref, incomeAccount(it.ref, it.date)?.v) }
        val obligations = computeObligations(
            d.ym, schedule, remainderPass.strategy?.goalsByMonth,
        )
            .filter { it.date == d && !facts.containsKey(it.ref to it.date) }
            .filter { it.ref !in advanceOpSpendRefs }
            .map { obligationFlow(it) }
        income + obligations
    }

    private val pendingByDate = HashMap<Date, List<Flow>>()

    /** Месяц расчёта на дату [asOf]. */
    fun monthOn(d: Date): MonthBudget? = plan.firstOrNull { it.ym == d.ym }
        ?: plan.firstOrNull { it.ym == profile.startMonth }

    /**
     * «Записано расходов» за месяц: только записи дневника, без условий и без будущих дат.
     * Считает тот же профиль и ту же дату [asOf], что и остальное приложение.
     */
    fun spendReport(ym: YearMonth): SpendReport =
        com.wolfpaw.consigliere.core.report.spendReport(profile, ym, asOf)

    /**
     * Сравнение отчёта с прошлым месяцем и с тем же месяцем год назад (`B-57`).
     * Считает тот же [spendReport], что печатает лист «Записано расходов»: второго расчёта нет.
     */
    fun spendCompare(ym: YearMonth): SpendCompare =
        com.wolfpaw.consigliere.core.report.spendCompare(profile, ym, asOf)

    /**
     * «Куда ушёл период»: те же записи дневника за дни периода, что и месячный отчёт.
     * Отличается только отрезок дат, второго расчёта нет.
     */
    fun periodSpend(from: Date, to: Date): PeriodSpend =
        com.wolfpaw.consigliere.core.report.periodSpend(profile, from, to, asOf)

    companion object {
        /** Не меньше двадцати лет вперёд: план не может кончаться на кредитах (решение владельца 29.11, `B-112`). */
        const val MIN_MONTHS = 240

        /** Не меньше двух лет вперёд для нормы жизни: человеку нужна норма, даже если обязательств мало. */
        const val NORM_MIN_MONTHS = 12

        /** Защита от бесконечности: пятьдесят лет. Дольше кредитов не бывает. */
        const val MAX_MONTHS = 600

        /** Начало ссылки на проценты на остаток: `interest:<счёт>:<месяц>`. */
        const val INTEREST_REF = "interest:"

        /** Начало ссылки на кэшбэк карты: `cashback:<счёт>:<месяц выплаты>` (решение 28.11, `B-55`). */
        const val CASHBACK_REF = "cashback:"

        /** Начало ссылки на возврат вычета: `deduction:<год>` (решение 29.11, `B-103`). */
        const val DEDUCTION_REF = "deduction:"

        /**
         * Начала ссылок выплат работы: `salary:<работа>:<месяц>`, `advance:`, `bonus:`, `vacation:`, `sick:`.
         * По любой из них доход приходит на счёт работы (`B-115`).
         */
        val JOB_REFS = listOf("salary:", "advance:", "bonus:", "vacation:", "sick:")

        /** Строка перевода в шагах расчёта нехватки на счёте (`B-52`). */
        const val TRANSFER_SHORT_TITLE = "Перевод между своими счетами"

        /** Строка наличных со снятия в шагах расчёта нехватки на счёте (`B-52`). */
        const val CASH_SHORT_TITLE = "Снятие наличных"

        /**
         * Сколько раз пересчитывается план вместе с политикой остатка. Политика тратит деньги,
         * а деньги меняют следующий месяц, поэтому проходов больше одного. Двенадцать это запас:
         * на живых данных сходится за два-три.
         */
        const val MAX_REMAINDER_PASSES = 24

        fun monthsFrom(from: YearMonth, count: Int): List<YearMonth> {
            val out = ArrayList<YearMonth>(count)
            var ym = from
            repeat(count) { out += ym; ym = ym.next() }
            return out
        }

        fun monthsBetween(a: YearMonth, b: YearMonth): Int = (b.y - a.y) * 12 + (b.m - a.m)

        /** Делит сумму по весам в копейках: остаток от деления достаётся первым. */
        fun splitKop(total: Kop, weights: List<Int>): List<Kop> {
            val sum = weights.sum().toLong()
            if (sum == 0L) return weights.map { Kop(0) }
            val base = weights.map { Kop(total.v * it / sum) }
            var rest = total.v - base.sumOf { it.v }
            val order = weights.indices.sortedByDescending { (total.v * weights[it]) % sum }
            val out = base.toMutableList()
            var i = 0
            while (rest != 0L && out.isNotEmpty()) {
                val k = order[i % order.size]
                out[k] = Kop(out[k].v + if (rest > 0) 1 else -1)
                rest += if (rest > 0) -1 else 1
                i++
            }
            return out
        }
    }
}

/** Подпись разовой операции в списке обязательств: по виду и названию, без служебных имён. */
fun OneOff.obligationTitle(): String = when (kind) {
    OneOffKind.SPEND -> title.ifBlank { "Крупная трата" }
    OneOffKind.PREPAY -> "Досрочно: " + title.ifBlank { "кредит" }
    OneOffKind.CARD_PAY -> "Погашение: " + title.ifBlank { "карта" }
    OneOffKind.INCOME -> title.ifBlank { "Разовый доход" }
}

/** Уровень месяца с причиной изменения - для экрана «почему такая сумма». */
fun MonthBudget.levelChange(previous: MonthBudget?): LevelChange =
    when {
        previous == null -> LevelChange.SET
        level > previous.level -> LevelChange.RAISED
        level < previous.level -> LevelChange.LOWERED
        else -> LevelChange.KEPT
    }
