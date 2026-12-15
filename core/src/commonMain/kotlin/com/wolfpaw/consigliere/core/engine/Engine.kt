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
import com.wolfpaw.consigliere.core.goal.goalForecast
import com.wolfpaw.consigliere.core.goal.goalRoad
import com.wolfpaw.consigliere.core.goal.monthsWord
import com.wolfpaw.consigliere.core.goal.savingsForecast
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

/** Платёж по обязательству: из расписания, договора или разовой досрочки. */
data class Obligation(val date: Date, val title: String, val amount: Kop, val ref: String, val account: AccountId? = null)

/**
 * Постоянный платёж месяца: счёт, кредит или карта. Только они входят в подушку (`B-152`).
 *
 * Вид обязательства задаёт ключ: `bill:` счета, `loan:` кредиты, `card:` и `card-cash:` карты.
 * Разовые траты (`oneoff:`), досрочка (`prepay:`), цели (`goal:`) и налоги (`tax:`, `tax-interest:`,
 * `topup:`) это не постоянные платежи: без дохода человек их не платит.
 */
private fun Obligation.isMustPay(): Boolean =
    ref.startsWith("bill:") || ref.startsWith("loan:") ||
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
private class CardCut(val date: Date, val observed: Kop)

/** Вид движения между строками графика для процентов по долгу карты. */
private enum class CashMoveKind {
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
private class CashTail(val date: Date, val amount: Long, val kind: CashMoveKind)

/**
 * Свои деньги, которые появились в этот день сверх дохода.
 *
 * Излишек погашения карты сверх долга не исчезает: он остаётся на карте своими деньгами
 * (решение владельца 28.11, `B-01`). День важен: до погашения этих денег не было, и часть
 * месяца до него показывает прежний остаток, а не будущий излишек.
 */
data class OwnGain(val date: Date, val amount: Kop)

/** Часть месяца между выплатами и её деньги на жизнь. */
data class MonthPart(val start: Date, val end: Date, val allotted: Kop, val openedBy: PartOpener? = null) {
    val days: Int get() = (end.epochDay - start.epochDay + 1).toInt()
    fun contains(d: Date): Boolean = d >= start && d <= end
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
) {
    val incomeSum: Kop get() = Kop(income.sumOf { it.amount.v })
    val obligationSum: Kop get() = Kop(obligations.sumOf { it.amount.v })
    val remainder: Kop get() = plan.remainder

    /**
     * Жизнь месяца для экранов: сумма лимитов частей, а если частей нет, уровень (`B-436`, `B-498`).
     * После переноса перерасхода части урезаны, и тратить можно их сумму, а не уровень.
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

    private val book = PayrollBook(
        cal = workCal,
        startMonth = profile.startMonth,
        jobs = profile.jobs,
        manualEarnings12 = profile.jobs.associate { it.id to it.earnings12 }.filterValues { it.v > 0 },
    )

    private val prepay = PrepayPlan(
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
                com.wolfpaw.consigliere.core.debt.OncePrepay(it.id.v, it.date, it.loan!!, it.amount, it.full, it.effect)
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
        goalObligations(ym, probe).forEach { add(it.amount.v) }
        topupObligations(ym).forEach { add(it.amount.v) }
    }.sum()

    /** График кредитов на весь горизонт: с досрочкой и с остатком месяца по политике. */
    val schedule: List<LoanMonth> by lazy { remainderPass.schedule }

    /** График без досрочки: по нему видно, сколько платежа освободилось в каждом месяце. */
    private val baseSchedule: List<LoanMonth> by lazy { loanSchedule(profile.loans, months, PrepayPlan()) }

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
    private val profileTransfers: List<TransferMove> by lazy {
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
                    val account = incomeAccount(inc.ref)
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
    private val savings: List<Kop> by lazy {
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
    private val investments: List<Kop> by lazy {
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
                        if (incomeAccount(inc.ref) in savingsIds) sum += inc.amount.v
                    }
                }
            }
            sum
        }
        plan.mapIndexed { i, m ->
            // Долг карты в чужой валюте переводится в рубли по курсу на конец месяца.
            val cardDebt = cards.sumOf {
                rateFor(profile.rates, it.currency, m.ym.last).rub(cardDebtOn(it, m.ym.last).v).v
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
     * Прогноз цели для листа правки (`B-540`): число берётся у движка с учётом роста суммы на цели.
     *
     * Сумма на цели месяца это своя сумма плюс её рост по режиму [Profile.growth]; взнос цели
     * ограничен её месячным взносом [monthly]. Без своей суммы на цели движок живёт по прежнему
     * правилу (каждая цель берёт свой взнос), и рост не действует.
     */
    fun goalForecast(
        need: Kop,
        saved: Kop,
        monthly: Kop,
        from: YearMonth = asOf.ym,
        until: YearMonth? = null,
    ): GoalForecast {
        val base = profile.goalsBudget
        val budget: (YearMonth) -> Kop = if (base == null) {
            { monthly }
        } else {
            { ym -> Kop(minOf(monthly.v, grownBudget(ym, schedule).v)) }
        }
        return goalForecast(need, saved, monthly, from, until, maxMonths = MAX_MONTHS) { ym -> budget(ym) }
    }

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
    private val facts: Map<Pair<String, Date>, Fact> by lazy {
        profile.facts.associateBy { it.ref to it.date }
    }

    /**
     * Листок зарплаты работы за месяц: начисления, НДФЛ, аванс и вторая выплата (2.21).
     * Считает тот же [PayrollBook], что и план, поэтому числа совпадают с лентой до копейки.
     */
    fun payslip(jobId: JobId, ym: YearMonth): com.wolfpaw.consigliere.core.payroll.Payslip? =
        profile.jobs.firstOrNull { it.id == jobId }?.let { book.slip(it, ym) }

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

    private fun computeDeductionYears(): List<DeductionYear> {
        val d = profile.deduction
        if (!d.enabled) return emptyList()
        // Вычет дают только отмеченные ипотеки: отметка на кредите, а не догадка по названию.
        val mortgages = profile.loans.filter { it.mortgage }
        if (mortgages.isEmpty()) return emptyList()
        val first = months.first()
        val last = months.last()
        var year = if (first.m == 1) first.y else first.y + 1
        if (year > last.y) return emptyList()
        val sched = loanSchedule(profile.loans, months, prepay)
        var left = Kop((DeductionRule.RETURN_CAP.v - d.used.v).coerceAtLeast(0L))
        val out = ArrayList<DeductionYear>()
        while (year <= last.y) {
            val interest = Kop(
                sched.filter { it.ym.y == year }
                    .sumOf { m -> mortgages.sumOf { m.interestOf(it.id).v } },
            )
            val ndfl = ndflOfYear(year)
            val refund = deductionRefund(interest, ndfl, left)
            // После закрытия ипотеки ни процентов, ни возврата нет: годы за ней не считаем.
            // Иначе двадцатилетний горизонт (`B-112`) дал бы двадцать строк «0 ₽».
            if (interest.v == 0L && refund.v == 0L) break
            out += DeductionYear(year, interest, ndfl, refund, deductionLimit(interest, ndfl, left))
            left = Kop((left.v - refund.v).coerceAtLeast(0L))
            year++
        }
        return out
    }

    /**
     * НДФЛ, удержанный за год: по всем работам плюс доплата при нескольких работодателях.
     * Доплата это тот же налог года, просто заплаченный самим человеком по декларации.
     */
    private fun ndflOfYear(year: Int): Kop =
        Kop(profile.jobs.sumOf { book.yearTax(it, year).withheld.v } + (book.topup(year)?.amount?.v ?: 0L))

    /**
     * Возврат вычета за прошлый год в выбранном месяце: одна строка «Вычет по ипотеке за 2026 год»
     * пятнадцатого числа. Месяц и включение решает владелец (решение 28.11).
     */
    private fun deductionIncomes(ym: YearMonth): List<Income> {
        val d = profile.deduction
        if (!d.enabled || ym.m != d.month) return emptyList()
        val year = ym.y - 1
        val row = deductionYears.firstOrNull { it.year == year } ?: return emptyList()
        if (row.refund.v <= 0L) return emptyList()
        return listOf(
            Income(ym.day(DeductionRule.DAY), "Вычет по ипотеке за $year год", row.refund, DEDUCTION_REF + year),
        )
    }

    /** Доходы месяца: зарплата, аванс, отпускные, пособия, разовые премии, разовые доходы. */
    fun incomes(ym: YearMonth): List<Income> = incomesByMonth.getOrPut(ym) { computeIncomes(ym) }

    // Месяцы считаются по требованию: горизонт в двадцать лет не должен тормозить запуск.
    private val incomesByMonth = HashMap<YearMonth, List<Income>>()

    private fun computeIncomes(ym: YearMonth): List<Income> {
        if (ym < profile.startMonth) return emptyList()
        return (book.incomes(ym) + sourceIncomes(ym) + pensionIncomes(ym) + seriesIncomes(ym) +
            oneOffIncomes(ym) + interestIncomes(ym) + deductionIncomes(ym) + cashbackIncomes(ym))
            .filter { it.date >= profile.startDate }
            .map { i ->
                facts[i.ref to i.date]?.let { i.copy(amount = it.amount, date = it.movedTo ?: i.date) } ?: i
            }
            // Факт мог сдвинуть день в соседний месяц: в этом месяце такой строки больше нет.
            .filter { it.date.ym == ym }
            .sortedBy { it.date }
    }

    /**
     * Доходы сверх работы: подработка, аренда, пособие. Приходят в свой день месяца уже без налога:
     * ставка налога хранится у источника (НПД 4 процента, НДФЛ 13 процентов). Имя по умолчанию берётся
     * из вида: аренду, заведённую без названия, видно как «Аренда», а не как «Доход».
     *
     * Сумма одна: примерная сумма в месяц, одна выплата в свой день. У файла, записанного до 12.12,
     * сумма бывала разной, и в план идёт выбранная оценка диапазона ([IncomeSource.planned]):
     * 8 000 - 15 000 со средней дают 11 500. Прошлое не пересчитывается.
     */
    private fun sourceIncomes(ym: YearMonth): List<Income> = profile.incomes
        .filter { it.active(ym) && it.planned().v > 0L }
        .map { Income(ym.day(it.day), it.name.ifBlank { it.kind.label }, it.planned(), "income:${it.id.v}") }

    /**
     * Пенсии месяца (4.16): каждая приходит в свой день, сумма растёт индексациями с их дат.
     *
     * Пенсия отдельная сущность, а не вид дохода: НДФЛ с неё не удерживается, поэтому отдельного
     * обязательства «налог с пенсии» не появляется. В доходы месяца она входит ровно один раз.
     */
    private fun pensionIncomes(ym: YearMonth): List<Income> = profile.pensions.mapNotNull { p ->
        val date = p.paydayIn(ym) ?: return@mapNotNull null
        val amount = p.amountOn(date)
        if (amount.v <= 0L) null else Income(date, "Пенсия · ${p.kind.label}", amount, "pension:${p.id.v}")
    }

    /**
     * Счёт, на который падает доход без привязки: «Наличные».
     *
     * Слова владельца 05.12 (`B-314`): «Любой доход обязан быть на этапе настроек дохода привязан
     * к счету», а если деньги появились без привязки, они падают на обязательный неудаляемый счёт
     * «Наличные». Старому файлу и книге счёт добавляется в памяти: деньги на конец от этого
     * не меняются, меняются только остатки счетов.
     */
    private val cashAccount: AccountId by lazy { profile.cashAccountId() }

    /**
     * Счёт, на который приходит доход: свой у работы, источника дохода, пенсии и у возврата вычета
     * (`B-115`, `B-103`). Доход без привязки падает на «Наличные» (`B-314`): в общую сумму он больше
     * не уходит, иначе в сверке один и тот же доход был бы и нигде, и везде.
     */
    private fun incomeAccount(ref: String): AccountId? = when {
        // Проценты на остаток приходят на свой счёт: оценка остатка его видит (`B-35`).
        ref.startsWith(INTEREST_REF) ->
            AccountId(ref.removePrefix(INTEREST_REF).substringBeforeLast(':'))

        // Кэшбэк тоже приходит на карту, по которой он начислен (`B-55`).
        ref.startsWith(CASHBACK_REF) ->
            AccountId(ref.removePrefix(CASHBACK_REF).substringBeforeLast(':'))

        // Возврат вычета идёт на свой счёт вычета (решение владельца 29.11, `B-103`).
        ref.startsWith(DEDUCTION_REF) -> profile.deduction.account ?: cashAccount

        // Зарплата, аванс, премия, отпускные и больничный приходят на счёт работы (`B-115`).
        else -> jobAccountOf(ref)
            ?: profile.incomes.firstOrNull { "income:${it.id.v}" == ref }?.account
            ?: profile.pensions.firstOrNull { "pension:${it.id.v}" == ref }?.account
            ?: cashAccount
    }

    /** Счёт работы по ссылке её выплаты: `salary:`, `advance:`, `bonus:`, `vacation:` или `sick:`. */
    private fun jobAccountOf(ref: String): AccountId? {
        val prefix = JOB_REFS.firstOrNull { ref.startsWith(it) } ?: return null
        val id = ref.removePrefix(prefix).substringBefore(':')
        return profile.jobs.firstOrNull { it.id.v == id }?.account
    }

    /**
     * Налог с доходов сверх работы: приходит отдельной строкой 28-го числа следующего месяца,
     * как НПД. Доход показывается полной суммой, налог уходит из денег отдельно (4.15).
     *
     * Налог считается с той же суммы, что идёт в план: у старого дохода с диапазоном 8 000 - 15 000
     * и средней это 460 с 11 500, а не 320 с нижней границы.
     */
    private fun sourceTaxes(ym: YearMonth): List<Obligation> {
        val previous = ym.prev()
        return profile.incomes
            .filter { it.active(previous) && it.planned().v > 0L && it.taxBp.v > 0 }
            .map { s ->
                val tax = Kop(s.planned().v - s.net().v)
                Obligation(ym.day(28), "Налог: ${s.name.ifBlank { "доход" }}", tax, "tax:${s.id.v}:$previous")
            }
            .filter { it.amount.v > 0L }
    }

    /**
     * Вхождения всех серий на горизонт плана.
     *
     * Серия бесконечна, а расчёт кончен: развёртывание идёт от первого дня горизонта до последнего.
     * Считается один раз: иначе каждый месяц заново перебирал бы версии и исключения.
     */
    private val series: List<SeriesEntry> by lazy {
        val from = months.first().first
        val until = months.last().last
        profile.seriesEntries(from, until)
    }

    /** Вхождения серии в месяце: сетка считается версиями, а перенос показывается видимой датой. */
    private fun seriesIn(ym: YearMonth): List<SeriesEntry> =
        series.filter { it.date.ym == ym }

    /**
     * Доходы серий: подработка по расписанию, аренда, регулярный возврат.
     * Это настоящий доход месяца, поэтому он двигает деньги. Вхождение траты деньги не двигает.
     */
    private fun seriesIncomes(ym: YearMonth): List<Income> = seriesIn(ym)
        .filter { it.kind == OpKind.INCOME && it.amount.v > 0L }
        .map { Income(it.date, it.note.ifBlank { "Повторяющийся доход" }, it.amount, it.ref) }

    /** Разовые доходы месяца: подарок, продажа, премия не по расписанию. */
    private fun oneOffIncomes(ym: YearMonth): List<Income> = profile.oneOffs
        .filter { it.kind == OneOffKind.INCOME && it.date.ym == ym }
        .map { Income(it.date, it.title.ifBlank { "Разовый доход" }, it.amount, "oneoff:${it.id}") }

    /**
     * Проценты месяца по каждому счёту со ставкой (решение владельца 28.11, `B-35`).
     *
     * Остаток берётся по записям: последняя сверка до первого числа месяца, а если сверок не было,
     * остаток счёта из профиля. Движения плана остаток не меняют: приложение не знает, с какого счёта
     * человек заплатит, и выдумывать базу процентов нельзя. Начисленное приходит на свой счёт
     * последним днём месяца, поэтому оценка остатка счёта его видит.
     */
    private fun interestIncomes(ym: YearMonth): List<Income> = interestLines.getOrPut(ym) {
        profile.accounts.mapNotNull { a ->
            val amount = interestOf(a, ym)
            if (amount.v <= 0L) {
                null
            } else {
                Income(ym.last, "Проценты: ${a.name}", amount, INTEREST_REF + a.id.v + ":" + ym)
            }
        }
    }

    private val interestLines = HashMap<YearMonth, List<Income>>()

    /**
     * Кэшбэк месяца: за покупки прошлого месяца, в свой день выплаты (решение владельца 28.11, `B-55`).
     *
     * Банк считает кэшбэк за прожитый месяц и платит его после его конца, поэтому строка месяца [ym]
     * считается по записям месяца [ym] минус один. Сумму считает одно место в ядре ([cashbackMonth]),
     * экран только печатает. Без настроенного кэшбэка метод сразу выходит: проход по записям
     * большого профиля не оплачивается теми, у кого кэшбэка нет.
     *
     * У кредитной карты с графиком кэшбэк не доход, а погашение её долга (`B-108`): строки дохода
     * не появляется, а долг уменьшается в тот же день (`cashbackPayoffs`). Иначе один и тот же
     * кэшбэк вернулся бы в капитал дважды: деньгами месяца и уменьшением долга.
     */
    private fun cashbackIncomes(ym: YearMonth): List<Income> = cashbackLines.getOrPut(ym) {
        if (profile.accounts.none { it.cashback?.on == true }) return@getOrPut emptyList()
        val bought = ym.prev()
        profile.accounts.mapNotNull { a ->
            val cb = a.cashback ?: return@mapNotNull null
            // У кредитной карты с графиком кэшбэк сначала гасит долг (`B-108`), поэтому доходом
            // месяца он не становится: в капитал он возвращается уменьшением долга, а не деньгами.
            if (a.kind == Account.Kind.CREDIT_CARD && a.card != null) return@mapNotNull null
            val month = com.wolfpaw.consigliere.core.cashback.cashbackMonth(profile, a, bought)
            if (month.total.v <= 0L) {
                null
            } else {
                Income(ym.day(cb.day), "Кэшбэк: ${a.name}", month.total, CASHBACK_REF + a.id.v + ":" + ym)
            }
        }
    }

    private val cashbackLines = HashMap<YearMonth, List<Income>>()

    /**
     * Проценты по счёту за месяц: остаток на первое число × ставка × дни месяца / дни года.
     *
     * Валюта: проценты считаются в валюте счёта и переводятся в рубли по курсу последнего дня месяца,
     * потому что план ведётся в рублях. Курса нет: пересчёт один к одному, как у остальных сумм.
     */
    private fun interestOf(account: Account, ym: YearMonth): Kop {
        if (account.rateBp.v <= 0 || ym < profile.startMonth) return Kop(0)
        val from = maxOf(ym.first, profile.startDate)
        val days = ym.last.d - from.d + 1
        if (days <= 0) return Kop(0)
        val base = interestBase(account, ym)
        if (base.v <= 0L) return Kop(0)
        return rubIn(account, interestFor(base, account.rateBp, days, ym.y), ym.last)
    }

    /** Остаток, на который начисляются проценты: по записям, а не по прогнозу. */
    private fun interestBase(account: Account, ym: YearMonth): Kop =
        if (ym == profile.startMonth) {
            // В первый месяц база это остаток счёта из профиля: он и есть деньги на начало.
            account.balance
        } else {
            profile.observationsOf(account.id)
                .lastOrNull { it.date >= profile.startDate && it.date < ym.first }
                ?.balance
                ?: account.balance
        }

    /**
     * Проценты месяца по всем счетам: общая сумма налога считается от неё.
     *
     * Берётся из доходов месяца, а не из черновика строк: если человек записал факт процентов,
     * налог считается от фактической суммы, а не от расчётной.
     */
    private fun interest(ym: YearMonth): Kop =
        Kop(incomes(ym).filter { it.ref.startsWith(INTEREST_REF) }.sumOf { it.amount.v })

    /** Проценты года по этот месяц включительно: с января, потому что необлагаемая сумма годовая. */
    private fun interestThrough(ym: YearMonth): Kop = interestThroughYear.getOrPut(ym) {
        if (ym.m == 1) interest(ym) else interestThrough(ym.prev()) + interest(ym)
    }

    private val interestThroughYear = HashMap<YearMonth, Kop>()

    /**
     * Налог с процентов месяца: 13 процентов с превышения накопленных процентов года над необлагаемой
     * суммой (1 000 000 ₽ × ключевая ставка года).
     *
     * Необлагаемая сумма берётся по максимальной ставке, действовавшей на 1-е число месяцев года
     * (ст. 214.2 НК, решение владельца `B-94`). Поэтому она одна на весь год, даже если ставка
     * внутри года менялась: налог месяца остаётся приростом налога года, и сумма месяцев равна
     * налогу года копейка в копейку. Налог месяца это прирост налога года, а в январе счёт года
     * начинается заново. Решение владельца 28.11: налог это расход месяца,
     * в котором проценты получены, а не платежа следующего года.
     */
    private fun interestTaxOf(ym: YearMonth): Kop = interestTaxes.getOrPut(ym) {
        if (ym < profile.startMonth) return@getOrPut Kop(0)
        val allowance = interestAllowance(profile.keyRateOfYear(ym.y))
        val now = interestTax(interestThrough(ym), allowance)
        val before = if (ym.m == 1) Kop(0) else interestTax(interestThrough(ym.prev()), allowance)
        Kop((now.v - before.v).coerceAtLeast(0L))
    }

    private val interestTaxes = HashMap<YearMonth, Kop>()

    /** Налог с процентов отдельной строкой в том же месяце, в котором пришли проценты. */
    private fun interestTaxObligations(ym: YearMonth): List<Obligation> {
        val tax = interestTaxOf(ym)
        if (tax.v <= 0L) return emptyList()
        return listOf(Obligation(ym.last, "Налог с процентов", tax, "tax-interest:$ym"))
    }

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
        return buildList {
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
                if (row.pay.v > 0L) add(Obligation(ym.day(loan.day), "Платёж: ${loan.name}", row.pay, "loan:${loan.id}", loan.account))
                // Досрочка встаёт в свою дату: у разовой она из записи, у регулярной из настроек.
                // Одна дата даёт одну строку, чтобы две досрочки в один день не задвоили ссылку.
                val byDate = LinkedHashMap<Date, Long>()
                row.once.forEach { o -> byDate[o.date] = (byDate[o.date] ?: 0L) + o.amount.v }
                val regular = row.prepay.v - row.once.sumOf { it.amount.v }
                val regularDay = prepay.dayIn(loan, ym)
                if (regular > 0L) byDate[regularDay] = (byDate[regularDay] ?: 0L) + regular
                byDate.forEach { (at, sum) ->
                    if (sum > 0L) add(Obligation(at, "Досрочно: ${loan.name}", Kop(sum), "prepay:${loan.id}", loan.account))
                }
            }
            addAll(cardObligations(ym))
            addAll(withholdingObligations(ym))
            addAll(sourceTaxes(ym))
            addAll(interestTaxObligations(ym))
            addAll(oneOffObligations(ym))
            if (strategyGoals != null) addAll(strategyGoals[ym].orEmpty()) else addAll(goalObligations(ym, sched))
            addAll(topupObligations(ym))
        }.filter { it.date >= profile.startDate }
            // Факт обязательства всегда положительный: знак ставит только показ. Старые файлы могли
            // записать минус, поэтому читаем по модулю, а не показываем «−−9 177».
            .map { o ->
                facts[o.ref to o.date]?.let {
                    o.copy(amount = Kop(kotlin.math.abs(it.amount.v)), date = it.movedTo ?: o.date)
                } ?: o
            }
            .filter { it.amount.v != 0L }
            .filter { it.date.ym == ym }
            .sortedBy { it.date }
    }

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

    /** Предел удержания с одной выплаты: на детей до 70 процентов, на остальное до половины (ст. 138 ТК). */
    private fun holdLimit(wh: Withholding, payment: Kop): Long = when (wh.kind) {
        WithholdKind.ALIMONY -> payment.v * 70 / 100
        else -> payment.v / 2
    }

    private fun withholdingObligations(ym: YearMonth): List<Obligation> =
        withholdingLines(ym).filter { it.withheld.v > 0L }.map { line ->
            Obligation(
                line.payment, "Удержание: ${line.withholding.name}", line.withheld,
                "withhold:${line.withholding.id}:${line.payment}", null,
            )
        }

    /**
     * Сумма из плана в валюте счёта: платежи, взносы и разовые операции заданы в рублях, а долг карты
     * и остаток счёта живут в валюте счёта. Курс берётся на день платежа.
     */
    private fun inAccount(account: Account, amount: Kop, on: Date): Kop =
        rateFor(profile.rates, account.currency, on).minor(amount)

    /** Сумма из валюты счёта в рубли по курсу на дату: так суммы разных валют входят в план. */
    private fun rubIn(account: Account, amount: Kop, on: Date): Kop =
        rateFor(profile.rates, account.currency, on).rub(amount.v)

    /**
     * Последнее наблюдение долга карты позже точки отсчёта: с него долг берётся из сверки.
     * Сверка не пересчитывает прошлое, а меняет долг и график с дня наблюдения.
     */
    private fun observedDebt(acc: Account): Observation? =
        profile.observationsOf(acc.id).lastOrNull { it.date > profile.startDate }

    /**
     * Снятия наличных по карте: дата, тело и комиссия. Долг растёт на выданное и комиссию,
     * оба числа лежат в записи ([Op.fee]), поэтому правка условий снятия позже прошлое не переписывает.
     * Запись с датой раньше точки отсчёта не учитывается: меняем сейчас, а не историю.
     *
     * Перевод с карты считается получением наличных (решение 25.11): получатель получает полную сумму,
     * а долг карты растёт на сумму и комиссию. Трата в магазине снятием не считается: у неё другой вид записи.
     */
    private fun cashAdvances(acc: Account): List<CashDraw> {
        val fromCard = profileTransfers.filter { it.from == acc.id }.map { it.id }.toSet()
        return profile.ops
            .filter { it.account == acc.id && it.date >= profile.startDate && it.amount.v != 0L }
            .filter { it.kind == OpKind.CARD_CASH || (it.kind == OpKind.TRANSFER && it.id in fromCard) }
            .map { CashDraw(it.date, Kop(kotlin.math.abs(it.amount.v)), it.fee) }
            .sortedBy { it.date }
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
    private val seriesCardPays: List<OneOff> by lazy {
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
    private val cardPays: List<OneOff> by lazy { profile.oneOffs + seriesCardPays }

    /** Дни полного погашения карты: долг закрывается целиком, сумма не задана (`B-260`). */
    private fun fullPayDates(acc: Account): List<Date> = cardPays
        .filter { it.kind == OneOffKind.CARD_PAY && it.card == acc.id && it.full }
        .map { it.date }
        .distinct()

    /**
     * Сколько стоит полное погашение в день [date]: весь долг этого дня вместе с процентами.
     *
     * Сумма берётся из строки закрытия графика, а не хранится числом: новая трата до дня платежа
     * попадает в долг, и сумма вырастает сама. Второго расчёта нет.
     */
    private fun fullPayAmount(acc: Account, date: Date): Kop =
        cardRowsFor(acc, date).lastOrNull { it.date == date }?.payment ?: Kop(0)

    /**
     * Погашения карты с заданной суммой плюс переводы на карту и кэшбэк: без полных, у тех сумма
     * известна только в своём дне.
     */
    private fun fixedCardPayoffs(acc: Account): List<Pair<Date, Kop>> = buildList {
        cardPays
            .filter { it.kind == OneOffKind.CARD_PAY && it.card == acc.id && it.amount.v > 0L && !it.full }
            .forEach { add(it.date to inAccount(acc, it.amount, it.date)) }
        // Перевод на карту это погашение: долг уменьшается в свою дату, как при наблюдении долга сверкой.
        profileTransfers
            .filter { it.toCard && it.to == acc.id && it.creditedMinor.v > 0L && it.date >= profile.startDate }
            .forEach { add(it.date to it.creditedMinor) }
        // Кэшбэк кредитной карты гасит её долг в свой день (`B-108`).
        cashbackPayoffs[acc.id].orEmpty().forEach { add(it) }
    }.sortedBy { it.first }

    /** Все погашения карты в валюте карты: заданные суммы, полные по расчёту дня, и переводы с кэшбэком. */
    private fun cardPayoffs(acc: Account): List<Pair<Date, Kop>> = buildList {
        addAll(fixedCardPayoffs(acc))
        fullPayDates(acc).forEach { d ->
            val amount = fullPayAmount(acc, d)
            if (amount.v > 0L) add(d to amount)
        }
    }.sortedBy { it.first }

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
    private val cashbackPayoffs: Map<AccountId, List<Pair<Date, Kop>>> by lazy {
        val last = monthsFrom(profile.startMonth, MAX_MONTHS).last()
        val boughtMonths = profile.ops.asSequence()
            .filter { it.date >= profile.startDate }
            .map { it.date.ym }
            .toSortedSet()
        profile.accounts
            .filter { it.kind == Account.Kind.CREDIT_CARD && it.card != null && it.cashback?.on == true }
            .associate { acc ->
                val cb = acc.cashback ?: return@associate acc.id to emptyList<Pair<Date, Kop>>()
                val list = boughtMonths.mapNotNull { bought ->
                    val ym = bought.next()
                    if (ym > last) return@mapNotNull null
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
    private val cardBuys: Map<AccountId, List<CardPurchase>> by lazy {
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

    /** Покупки одной карты; у карты без записей пусто. */
    private fun cardPurchases(acc: Account): List<CardPurchase> = cardBuys[acc.id].orEmpty()

    /**
     * График карты с учётом сверки и снятий наличных: до точки сверки всё как было, с этой точки долг
     * берётся из наблюдения. Льгота при этом не начинается заново: она отсчитана от начала расчёта.
     * Снятия едут в график одним списком: их тело идёт под ставку снятия, комиссия под обычную.
     * Записанные покупки идут туда же и растят долг в свой день.
     */
    private fun cardRowsFor(acc: Account, until: Date): List<CardRow> {
        val card = acc.card ?: return emptyList()
        val extras = fixedCardPayoffs(acc)
        val closings = fullPayDates(acc)
        val draws = cashAdvances(acc)
        val buys = cardPurchases(acc)
        val cuts = profile.observationsOf(acc.id)
            .filter { it.date > profile.startDate }
            .map { CardCut(it.date, it.debt) }
            .sortedBy { it.date }
        if (cuts.isEmpty()) {
            return cardSchedule(
                card, acc.debt, profile.startDate, until, extras,
                cash = draws, purchases = buys, closings = closings,
            )
        }

        val rows = ArrayList<CardRow>()
        var from = profile.startDate
        var debt = acc.debt
        var cashOpen = Kop(0)
        var buyOpen = Kop(0)
        cuts.forEach { cut ->
            if (cut.date > from) {
                val edge = cut.date.plusDays(-1)
                rows += cardSchedule(
                    card, debt, from, edge, extras,
                    graceFrom = profile.startDate, cash = draws, cashOpen = cashOpen,
                    purchases = buys, purchaseOpen = buyOpen, closings = closings,
                )
            }
            debt = cut.observed
            // Сверка называет долг, но не его состав: долг снятия не больше долга и не больше роста
            // от снятий, а растёт он на сумму и комиссию (B-02).
            // Снятия самого дня сверки график добавляет поверх названного долга, поэтому здесь они не в счёте.
            val bodies = draws
                .filter { it.date < cut.date && card.cashRateOn(it.date).v > 0 }
                .sumOf { it.rise.v }
            cashOpen = Kop(minOf(debt.v, bodies))
            // Покупки до сверки тоже уже в названном долге. Они гасятся после долга из выписки и до снятия,
            // и на день сверки от них осталось не больше, чем долг сверх снятия.
            val bought = buys.filter { it.date < cut.date }.sumOf { it.amount.v }
            buyOpen = Kop(minOf((debt.v - cashOpen.v).coerceAtLeast(0L), bought))
            from = cut.date
        }
        rows += cardSchedule(
            card, debt, from, until, extras,
            graceFrom = profile.startDate, cash = draws, cashOpen = cashOpen,
            purchases = buys, purchaseOpen = buyOpen,
        )
        return rows
    }

    /** График платежей по каждой карте с долгом: минимальные платежи, проценты, разовые погашения. */
    private val cardRows: Map<AccountId, List<CardRow>> by lazy {
        profile.accounts
            .filter { it.kind == Account.Kind.CREDIT_CARD && it.card != null && cardHasMoney(it) }
            .associate { acc -> acc.id to cardRowsFor(acc, months.last().last) }
    }

    /** Карта участвует в расчёте: у неё есть долг, наблюдение сверки, снятие наличных, покупка или погашение. */
    private fun cardHasMoney(acc: Account): Boolean =
        acc.debt.v > 0L || observedDebt(acc) != null || cashAdvances(acc).isNotEmpty() ||
            fixedCardPayoffs(acc).isNotEmpty() || fullPayDates(acc).isNotEmpty() ||
            cardPurchases(acc).isNotEmpty()

    /**
     * Свои деньги на карте на дату [d], в валюте карты: остаток счёта плюс переплата погашений.
     *
     * Переплата это не кредит (решение 25.11): погашение больше долга не сгорает, а ложится сюда,
     * поэтому свои деньги карты могут быть больше нуля. Один расчёт: переплату даёт тот же график карты,
     * что и долг, второго расчёта нет.
     *
     * Сверка называет свои деньги карты заново: переплата до её дня уже в названном остатке и второй раз
     * не прибавляется. Иначе карта показала бы вдвое больше, чем в банке.
     */
    fun cardOwnOn(account: Account, d: Date): Kop {
        val seen = profile.observationsOf(account.id).lastOrNull { it.date <= d }
        val extra = cardRows[account.id].orEmpty()
            .filter { it.date <= d && (seen == null || it.date > seen.date) }
            .sumOf { it.overpaid.v }
        return Kop((seen?.balance ?: account.balance).v + extra)
    }

    /**
     * Строки графика карты: платёж, проценты в нём и долг после платежа, как их посчитал график (`B-66`).
     * Наружу выходит тот же расчёт, что даёт [cardDebtOn] и [cardInterest]: второго счёта карты нет.
     * Экран показывает их историей платежей в договоре карты; карта без долга, снятий и погашений
     * строк не имеет.
     */
    fun cardPayments(id: AccountId): List<CardRow> = cardRows[id].orEmpty()

    /**
     * Деньги карты на дату: долг, свои деньги и лимит. Доступное к трате считается в одном месте
     * ([CardMoney.available]): кредит плюс свои деньги.
     */
    fun cardMoneyOn(account: Account, d: Date): CardMoney =
        CardMoney(debt = cardDebtOn(account, d), own = cardOwnOn(account, d), limit = account.limit).netted()

    /**
     * Сколько своих денег на картах прибавилось за месяц: переплата погашений, которая не сгорает.
     *
     * Решение владельца 28.11 (B-01): переплата это свои деньги, и в деньгах на конец месяца она есть.
     * Платёж списывается из свободных денег целиком, а его излишек остаётся на карте, поэтому без этой
     * прибавки деньги месяца теряли бы переплату. Берётся тот же график карты, что считает долг
     * и свои деньги ([cardOwnOn]): второго расчёта нет.
     */
    private fun cardOwnGain(ym: YearMonth): Kop = Kop(ownGains(ym).sumOf { it.amount.v })

    /**
     * Свои деньги сверх долга по дням месяца: одна строка графика карты даёт одну дату.
     *
     * Сумма этих строк и есть [cardOwnGain]: второго счёта тех же денег нет.
     */
    private fun ownGains(ym: YearMonth): List<OwnGain> = cardRows.entries.flatMap { (id, rows) ->
        val card = profile.accounts.firstOrNull { it.id == id } ?: return@flatMap emptyList()
        rows.asSequence()
            .filter { it.date.ym == ym && it.overpaid.v != 0L }
            .map { OwnGain(it.date, rubIn(card, it.overpaid, it.date)) }
            .toList()
    }

    /**
     * Платёж карты, который входит в план: весь платёж минус основной долг записанных покупок.
     *
     * Эти покупки уже уменьшили деньги на жизнь в свой день, поэтому второй раз план их не тратит
     * (решение владельца 28.11, `B-63`, ответ А). Проценты и долг из выписки в плане остаются.
     * Одно число на все вопросы о платеже в план: обязательства месяца, потолок досрочки и сверка.
     */
    private fun cardPlanPayment(row: CardRow): Kop = row.payment - row.purchasePaid

    /** Проценты по всем картам за месяц в рублях: нужны графику долга рядом с суммой долга. */
    fun cardInterest(ym: YearMonth): Kop = Kop(
        cardRows.entries.sumOf { (id, rows) ->
            val card = profile.accounts.firstOrNull { it.id == id }
            if (card == null) 0L
            else rows.filter { it.date.ym == ym }.sumOf { rubIn(card, it.interest, it.date).v }
        },
    )

    /**
     * Долг карты на дату: начальный минус погашенный основной долг, плюс непогашенные проценты
     * и проценты по снятию, накопленные после последней строки графика.
     *
     * График пишет строку только в день платежа, поэтому погашения между строками вычитаются
     * отдельно: иначе внесённые 10 000 в середине месяца десять дней не видны, а потом вычитаются
     * вместе с плановым платежом. Погашением считается и разовая операция, и запись перевода на карту.
     *
     * Непокрытые проценты входят в долг, но не в тело: если банк требует меньше начисленных процентов,
     * тело не растёт, а долг всё равно больше на эту разницу (FIN-CARD-DEBT). Проценты по снятию, накопленные
     * после последней строки, тоже входят в долг: иначе он отставал бы от банка между платежами.
     */
    fun cardDebtOn(account: Account, d: Date): Kop {
        val rows = cardRows[account.id] ?: return account.debt
        val card = account.card ?: return account.debt
        val cut = observedDebt(account)
        val last = rows.lastOrNull { it.date <= d }
        val paid = cardPayoffs(account)
            .filter { it.first <= d && (last == null || it.first > last.date) }
            .sumOf { it.second.v }
        // С какого дня известен [base]: с этой даты считаются движения, которых в графике ещё нет.
        var base = account.debt.v
        var anchor = profile.startDate
        var body = 0L
        var other = account.debt.v
        when {
            // После сверки долг отсчитывается от введённого числа, даже если платёж был раньше наблюдения.
            last != null && (cut == null || last.date >= cut.date) -> {
                base = last.debtAfter.v + last.uncovered.v
                anchor = last.date
                body = last.cashBody.v
                other = (last.debtAfter.v - body).coerceAtLeast(0L)
            }
            cut != null && d >= cut.date -> {
                base = cut.debt.v
                anchor = cut.date
                val bodies = cashAdvances(account)
                    .filter { it.date < cut.date && card.cashRateOn(it.date).v > 0 }
                    .sumOf { it.rise.v }
                body = minOf(cut.debt.v, bodies)
                other = (cut.debt.v - body).coerceAtLeast(0L)
            }
            last != null -> {
                base = last.debtAfter.v + last.uncovered.v
                anchor = last.date
                body = last.cashBody.v
                other = (last.debtAfter.v - body).coerceAtLeast(0L)
            }
        }
        // Снятие наличных между строками графика: долг растёт в свою дату, а строка платежа будет позже.
        // В день начала расчёта снятие ещё не сидит в начальном долге, поэтому он входит, а в день строки уже сидит.
        val cash = cashAdvances(account)
            .filter { it.date <= d && (it.date > anchor || (anchor == profile.startDate && it.date == anchor)) }
            .sumOf { it.rise.v }
        // Записанные покупки растут так же и в тот же день: строка платежа будет позже (`B-05`).
        val bought = cardPurchases(account)
            .filter { it.date <= d && (it.date > anchor || (anchor == profile.startDate && it.date == anchor)) }
            .sumOf { it.amount.v }
        val tail = tailInterest(card, account, anchor, body, other, d)
        return Kop((base + cash + bought + tail.v - paid).coerceAtLeast(0L))
    }

    /**
     * Проценты между последней строкой графика и днём [d] (`B-446`): на обычный долг [other] по ставке
     * карты [CardTerms.rateBp] на день и на тело снятия [body] по ставке снятия [CardTerms.cashRateBp].
     *
     * Дни считаются как в графике: день движения входит, день расчёта нет. Ставка одна на отрезок,
     * округление одно на отрезок; формула и делитель те же, что в графике ([cashInterestOf]), поэтому
     * это чтение, а не второй расчёт. Долг растёт в свои дни снятиями и записанными покупками,
     * а погашения уменьшают его в свои даты: сначала обычный долг, потом тело снятия.
     *
     * Льгота: пока она идёт, процентов на обычный долг нет, счёт дней начинается с её конца.
     * Тело снятия в льготу тоже не приносит процентов: его открывает отдельное событие графика.
     */
    private fun tailInterest(
        card: CardTerms,
        account: Account,
        anchor: Date,
        body: Long,
        other: Long,
        d: Date,
    ): Kop {
        if (d <= anchor) return Kop(0)
        val rate = card.rateOn(d).v
        val cashRate = card.cashRateOn(d).v
        if (rate <= 0 && cashRate <= 0) return Kop(0)
        // open это всё тело снятия в долге, accruing из него то, на что уже идут проценты.
        var open = body
        var accruing = body
        var rest = other
        var at = anchor
        val cashNum = HashMap<Int, Long>()
        val restNum = HashMap<Int, Long>()
        // Льгота не даёт процентов на обычный долг: счёт дней открывается с её конца.
        val graceEnd = cardGraceEnd(card, profile.startDate)?.epochDay
        // Числитель копится по длине года: соседние годы одной длины идут вместе (365 или 366, `B-487`).
        fun addDays(target: HashMap<Int, Long>, from: Date, to: Date, perDay: Long, after: Long?) {
            if (perDay == 0L) return
            var day = from
            while (day < to) {
                if (after == null || day.epochDay >= after) {
                    val length = if (Date.isLeap(day.y)) 366 else 365
                    target[length] = (target[length] ?: 0L) + perDay
                }
                day = day.plusDays(1)
            }
        }
        // Снятие в льготу сначала только сидит в долге, а счёт дней открывает отдельным событием.
        val moves = ArrayList<CashTail>()
        val firstDay = anchor == profile.startDate
        cashAdvances(account)
            .filter {
                it.date <= d && (it.date > anchor || (firstDay && it.date == anchor)) && card.cashRateOn(it.date).v > 0
            }
            .forEach { draw ->
                val start = cashAccrualFrom(card, profile.startDate, draw.date)
                val inGrace = start > draw.date
                moves += CashTail(draw.date, draw.rise.v, if (inGrace) CashMoveKind.GRACE_DRAW else CashMoveKind.DRAW)
                if (inGrace && start <= d) moves += CashTail(start, 0L, CashMoveKind.START)
            }
        cardPurchases(account)
            .filter { it.date <= d && (it.date > anchor || (firstDay && it.date == anchor)) }
            .forEach { buy -> moves += CashTail(buy.date, buy.amount.v, CashMoveKind.BUY) }
        cardPayoffs(account).filter { it.first > anchor && it.first <= d }
            .forEach { (date, sum) -> moves += CashTail(date, sum.v, CashMoveKind.PAY) }
        moves.sortWith(compareBy({ it.date }, { it.kind == CashMoveKind.PAY }))
        moves.forEach { move ->
            addDays(restNum, at, move.date, rest * rate, graceEnd)
            addDays(cashNum, at, move.date, accruing * cashRate, null)
            at = move.date
            when (move.kind) {
                CashMoveKind.DRAW -> {
                    open += move.amount
                    accruing += move.amount
                }
                CashMoveKind.GRACE_DRAW -> {
                    open += move.amount
                }
                CashMoveKind.BUY -> rest += move.amount
                CashMoveKind.START -> accruing = open
                CashMoveKind.PAY -> {
                    val toOther = minOf(move.amount, rest)
                    rest -= toOther
                    val toCash = move.amount - toOther
                    val free = open - accruing
                    val fromFree = minOf(toCash, free)
                    open = (open - toCash).coerceAtLeast(0L)
                    accruing = (accruing - (toCash - fromFree)).coerceAtLeast(0L)
                }
            }
        }
        addDays(restNum, at, d, rest * rate, graceEnd)
        addDays(cashNum, at, d, accruing * cashRate, null)
        return cashInterestOf(restNum) + cashInterestOf(cashNum)
    }

    /**
     * Минимальные платежи по кредитным картам. Долг карты это обязательство, а не пожелание:
     * он уменьшает свободные деньги и входит в план (FIN-CARD-DEBT, `docs/spec/money-core.md`).
     *
     * Из платежа в план не входит только основной долг записанных покупок ([cardPlanPayment]): эти деньги
     * ушли на жизнь в день покупки (решение владельца 28.11, `B-63`, ответ А). Проценты и долг из выписки
     * банка в плане остаются: проценты это новый расход, а не повтор.
     *
     * Проценты за снятие стоят отдельной строкой `card-cash:`: человек видит, что это плата за наличные,
     * а не за покупки. Сумма двух строк равна платежу графика без основного долга покупок, поэтому
     * план не меняется.
     */
    private fun cardObligations(ym: YearMonth): List<Obligation> {
        if (cardRows.isEmpty()) return emptyList()
        return buildList {
            cardRows.forEach { (id, rows) ->
                val account = profile.accounts.firstOrNull { it.id == id } ?: return@forEach
                // День полного погашения несёт разовая операция: она и есть движение денег со счёта-источника.
                // Строка графика в этот день это тот же платёж, и вторым обязательством он не становится.
                val closeDays = fullPayDates(account).toSet()
                rows.filter { it.date.ym == ym && it.date !in closeDays && cardPlanPayment(it).v > 0L }.forEach { row ->
                    val amount = rubIn(account, cardPlanPayment(row), row.date)
                    val cash = Kop(minOf(amount.v, rubIn(account, row.cashInterest, row.date).v))
                    val rest = amount - cash
                    if (rest.v > 0L) add(Obligation(row.date, "Кредитка: ${account.name}", rest, "card:${id.v}", id))
                    if (cash.v > 0L) {
                        add(Obligation(row.date, "Проценты за наличные: ${account.name}", cash, "card-cash:${id.v}", id))
                    }
                }
            }
        }
    }

    /** Пробный график карт на длинном горизонте: по нему видно, когда долг закроется. */
    private fun probeCards(horizon: Date): List<CardRow> = profile.accounts
        .filter { it.kind == Account.Kind.CREDIT_CARD && it.card != null && cardHasMoney(it) }
        .flatMap { acc -> cardRowsFor(acc, horizon) }

    /**
     * Разовые операции месяца как обязательства: крупная трата, досрочка, погашение карты.
     * Это план, а не запись человека: деньги уменьшаются, но расход на жизнь не растёт (FIN-ONE-OFF).
     */
    private fun oneOffObligations(ym: YearMonth): List<Obligation> = cardPays
        // Досрочки сюда не входят: их считает график кредитов (`prepay:` строки), иначе деньги
        // ушли бы дважды. Здесь остаются крупные траты и погашения карт.
        .filter { it.date.ym == ym && (it.kind == OneOffKind.SPEND || it.kind == OneOffKind.CARD_PAY) }
        // Два поручения закрыть одну карту в один день это одно движение денег: сумму закрытия
        // второй раз не списываем, иначе план показывал бы двойной расход (ревью 02.12, пункт про B-260).
        .distinctBy { o ->
            if (o.full && o.kind == OneOffKind.CARD_PAY) "full:" + o.card?.v + ":" + o.date.epochDay
            else "one:" + o.id.v
        }
        .mapNotNull { o ->
            val account = o.account
                ?: o.loan?.let { id -> profile.loans.firstOrNull { it.id == id }?.account }
            // Полное погашение карты стоит столько, сколько долг в свой день (`B-260`).
            val amount = if (o.full && o.kind == OneOffKind.CARD_PAY) {
                val card = profile.accounts.firstOrNull { it.id == o.card }
                if (card == null) Kop(0) else fullPayAmount(card, o.date)
            } else {
                o.amount
            }
            if (amount.v <= 0L) null else Obligation(o.date, o.obligationTitle(), amount, "oneoff:${o.id}", account)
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

    /** Взносы в цели месяца: цель живёт до своего месяца включительно. */
    /**
     * Обязательства целей месяца.
     *
     * Без своей суммы на цели все цели получают свой взнос, как раньше. Со своей суммой
     * (`goalsBudget`, дизайн v4, `B-340`) сумма делится по порядку целей: первая берёт свой
     * взнос, следующая получает остаток, и больше суммы на цели за месяц не уходит.
     * Это `B-360`: план больше не вычитает 90 000, когда человек задал 70 000.
     */
    private fun goalObligations(ym: YearMonth, sched: List<LoanMonth> = schedule): List<Obligation> {
        val budget = profile.goalsBudget ?: return goalObligationsOld(ym)
        // Ноль значит «на цели ничего не распределяем», а не «включи старые взносы целей».
        if (budget.v <= 0L) return emptyList()
        val from = profile.goalsFrom ?: asOf.ym
        if (ym < from) return goalObligationsOld(ym)
        val order = profile.goalOrderOn()
        val ordered = order.mapNotNull { key -> profile.goals.firstOrNull { "goal:" + it.id.v == key } }
        val rest = profile.goals.filter { g -> ordered.none { it.id == g.id } }
        var left = grownBudget(ym, sched).v
        return buildList {
            (ordered + rest).forEach { g ->
                if (left <= 0L || ym > g.until) return@forEach
                val amount = minOf(g.monthly.v, goalLeft(g, ym), left)
                if (amount <= 0L) return@forEach
                add(Obligation(ym.day(g.day), "Цель: " + g.name, Kop(amount), "goal:" + g.id, g.account))
                left -= amount
            }
        }
    }

    /** Сумма на цели с приростом: своя сумма плюс freed или closed по режиму (`B-335`). */
    private fun grownBudget(ym: YearMonth, sched: List<LoanMonth>): Kop {
        val base = profile.goalsBudget ?: return Kop(0)
        if (profile.growth == GoalGrowth.NONE) return base
        val (freed, closed) = freedAndClosed(ym, sched)
        val add = if (profile.growth == GoalGrowth.FREED) freed.v else closed.v
        return Kop(base.v + add)
    }

    /** Освободившиеся и закрытые платежи месяца: базовый график минус действующий. */
    private fun freedAndClosed(ym: YearMonth, sched: List<LoanMonth>): Pair<Kop, Kop> {
        val base = baseSchedule.firstOrNull { it.ym == ym } ?: return Kop(0) to Kop(0)
        val actual = sched.firstOrNull { it.ym == ym } ?: return Kop(0) to Kop(0)
        var freed = 0L
        var closed = 0L
        profile.loans.forEach { l ->
            val b = base.row(l.id)
            val a = actual.row(l.id)
            val bp = b?.pay?.v ?: 0L
            val ap = a?.pay?.v ?: 0L
            if (bp > ap) freed += bp - ap
            if (b != null && a != null && b.balance.v > 0L && a.balance.v == 0L) closed += bp
        }
        return Kop(freed) to Kop(closed)
    }

    /** Прежние взносы целей: каждый получает свой месячный взнос. */
    private fun goalObligationsOld(ym: YearMonth): List<Obligation> = profile.goals
        .filter { it.monthly.v > 0L && ym >= profile.startMonth && ym <= it.until }
        .mapNotNull { g ->
            val amount = if (g.target.v <= 0L) g.monthly else Kop(minOf(g.monthly.v, goalLeft(g, ym)))
            if (amount.v <= 0L) {
                null
            } else {
                Obligation(ym.day(g.day), "Цель: ${g.name}", amount, "goal:${g.id}", g.account)
            }
        }

    /**
     * Сколько осталось отложить по цели на начало месяца [ym]: сумма цели минус уже отложенное и взносы прошлых
     * месяцев. Последний взнос не больше остатка: цель 7 000 при взносе 3 000 откладывается как 3 000, 3 000
     * и 1 000, дальше ноль, а не переплата 2 000. Цель без суммы взносом не ограничена.
     *
     * «Уже отложено» берётся из [Goal.savedTotal]: к сумме на день заведения прибавлены взносы журнала (B-53),
     * иначе после первого же взноса план снова требовал бы полную сумму.
     */
    private fun goalLeft(g: Goal, ym: YearMonth): Long {
        var left = (g.target.v - g.savedTotal().v).coerceAtLeast(0L)
        var m = profile.startMonth
        while (m < ym && left > 0L) {
            if (m <= g.until) left = (left - g.monthly.v).coerceAtLeast(0L)
            m = m.next()
        }
        return left
    }

    /**
     * Доплата НДФЛ при нескольких работодателях (FIN-NDFL-YEAR-TOPUP): отдельным обязательством 1 декабря года,
     * следующего за налоговым. Каждый работодатель считал шкалу только по своим выплатам, приложение считает
     * налог с общего годового дохода и ставит разницу. У одной работы доплаты нет: работодатель удержал всё сам.
     */
    private fun topupObligations(ym: YearMonth): List<Obligation> {
        if (profile.jobs.size < 2 || ym.m != 12) return emptyList()
        val year = ym.y - 1
        if (year < profile.startMonth.y) return emptyList()
        val topup = book.topup(year) ?: return emptyList()
        if (topup.amount.v <= 0L) return emptyList()
        return listOf(Obligation(topup.date, "Доплата НДФЛ за $year год", topup.amount, "topup:$year"))
    }

    private fun incomeSum(ym: YearMonth): Kop = Kop(incomes(ym).sumOf { it.amount.v })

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
     * Порядок ступеней берётся из профиля ([goalOrderOn]); подушка и накопления стоят в нём всегда.
     * Подушка считается как обязательные плюс жизнь за срок либо своей суммой. Накопления живут
     * в двух режимах: знаю сумму или знаю дату.
     */
    val goalRoad: GoalRoad by lazy {
        if ((profile.goalsBudget?.v ?: 0L) > 0L) {
            return@lazy strategyRoad(remainderPass, remainderPass.queueSchedule)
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
            // Деньги накопительных счетов: подушка занимает их первой, остальное это накопления.
            // Так одно и то же не считается дважды, когда счёт у подушки и накоплений один.
            val onAccounts = capital.lastOrNull { it.ym <= from }?.savings
                ?: capital.firstOrNull()?.savings ?: Kop(0)
            val cushionSaved = Kop(minOf(onAccounts.v, cushion.need.v).coerceAtLeast(0L))
            val savingsSaved = Kop((onAccounts.v - cushionSaved.v).coerceAtLeast(0L))
            val need: (String, YearMonth) -> GoalStepNeed? = { key, ym ->
                goalStepNeedAt(key, ym, from, cushionSaved, savingsSaved)
            }
            goalRoad(months, profile.goalOrderOn(), need, profile.goalsBudget, profile.growth, goalCutsByMonth(months.map { it.ym }))
        }
    }

    /** Базовая стратегия: вся сумма на цели одним обязательством, отдельной досрочки нет. */
    private fun baseStrategy(): StrategyPlan? {
        val budget = profile.goalsBudget?.takeIf { it.v > 0L } ?: return null
        val goals = months.associateWith { ym ->
            listOf(Obligation(ym.day(1), "Цели", budget, "strategy:goals", null))
        }
        return StrategyPlan(emptyMap(), goals)
    }

    /** Накопления на начало стратегии: счета с галочкой, без плана и капитала. */
    private fun savingsAtStart(from: YearMonth): Kop {
        val day = from.day(1)
        return Kop(
            profile.accounts.filter { it.savings }.sumOf { a ->
                rateFor(profile.rates, a.currency, day).rub(a.balance.v).v
            },
        )
    }

    /** Дорога от базового прохода: очередь и цели делят одну сумму, отдельной досрочки нет. */
    private fun strategyRoad(base: RemainderPass, queueSchedule: List<LoanMonth>): GoalRoad {
        val from = profile.goalsFrom ?: asOf.ym
        val months = base.plan.filter { it.ym >= from }.map { m ->
            val (freed, closed) = if (profile.growth == GoalGrowth.NONE) {
                Kop(0) to Kop(0)
            } else {
                freedAndClosed(m.ym, base.schedule)
            }
            GoalMonthMoney(m.ym, m.incomeSum, m.mustPay, m.level, freed, closed)
        }
        if (months.isEmpty()) return GoalRoad(emptyList(), emptyList())
        val onAccounts = savingsAtStart(from)
        val count = profile.cushionMonths.coerceAtLeast(0)
        val own = profile.cushionOwn?.takeIf { it.v > 0L }
        val cushionNeed = own ?: Kop(
            base.plan.filter { it.ym >= from && it.ym < from.plusMonths(count) }
                .sumOf { it.mustPay.v + it.level.v },
        )
        val cushionSaved = Kop(minOf(onAccounts.v, cushionNeed.v).coerceAtLeast(0L))
        val savingsSaved = Kop((onAccounts.v - cushionSaved.v).coerceAtLeast(0L))
        val need: (String, YearMonth) -> GoalStepNeed? = { key, ym ->
            goalStepNeedAt(key, ym, from, cushionSaved, savingsSaved, base.plan, queueSchedule)
        }
        return goalRoad(months, profile.goalOrderOn(), need, profile.goalsBudget, profile.growth, goalCutsByMonth(months.map { it.ym }))
    }

    /** Движение дороги становится обязательством плана: цель, подушка или накопления. */
    private fun goalMoveObligation(move: GoalMove): Obligation {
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

    /** Сколько нужно ступени [key] в месяце [ym]: цена цели, остаток кредитов, подушка или накопления. */
    private fun goalStepNeedAt(
        key: String,
        ym: YearMonth,
        from: YearMonth,
        cushionSaved: Kop,
        savingsSaved: Kop,
        planForNeed: List<MonthBudget> = plan,
        schedForNeed: List<LoanMonth> = schedule,
    ): GoalStepNeed? = when {
        key == "cushion" -> {
            val count = profile.cushionMonths.coerceAtLeast(0)
            val own = profile.cushionOwn?.takeIf { it.v > 0L }
            val need = own ?: Kop(
                planForNeed.filter { it.ym >= ym && it.ym < ym.plusMonths(count) }
                    .sumOf { it.mustPay.v + it.level.v },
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
            val open = when (mode) {
                SavingsMode.SUM -> target == null
                SavingsMode.DATE -> until == null
            }
            val forecast = savingsForecast(
                mode = mode,
                saved = savingsSaved,
                monthly = profile.goalsBudget ?: Kop(0),
                from = from,
                until = until,
                target = target,
            )
            val need = when (mode) {
                SavingsMode.SUM -> target ?: Kop(0)
                SavingsMode.DATE -> forecast.atDate ?: savingsSaved
            }
            GoalStepNeed(
                key = key,
                kind = GoalStepKind.SAVINGS,
                title = "Накопления",
                parts = listOf(GoalPartNeed(key, "Накопления", need, savingsSaved)),
                open = open,
            )
        }

        key.startsWith("queue:") -> {
            val queue = profile.loanQueues.firstOrNull { "queue:" + it.id == key } ?: return null
            // Порядок внутри группы задаёт сама группа: состав или своя стратегия (`B-403`).
            // Деньги всё равно уходят только её кредитам: адресат берётся из этой же ступени.
            val parts = queueOrder(queue, profile.loans).mapNotNull { id ->
                val loan = profile.loans.firstOrNull { it.id == id } ?: return@mapNotNull null
                if (loan.closedOn?.let { it <= from.last } == true) return@mapNotNull null
                if (loan.startsOn?.let { it > from.last } == true) return@mapNotNull null
                GoalPartNeed(id.v, loan.name, loanBalanceOn(id, from.last, schedForNeed), Kop(0))
            }
            if (parts.isEmpty()) {
                null
            } else {
                GoalStepNeed(
                    key = key,
                    kind = GoalStepKind.QUEUE,
                    title = queue.name,
                    parts = parts,
                    // Своя сумма группы режет её, остаток месяца уходит следующей ступени.
                    monthly = queue.monthly?.takeIf { it.v > 0L },
                )
            }
        }

        key.startsWith("goal:") -> {
            val goal = profile.goals.firstOrNull { "goal:" + it.id.v == key } ?: return null
            GoalStepNeed(
                key = key,
                kind = GoalStepKind.GOAL,
                title = goal.name,
                parts = listOf(GoalPartNeed(key, goal.name, profile.goalNeed(goal), goal.savedTotal())),
                monthly = goal.monthly.takeIf { it.v > 0L },
            )
        }

        else -> null
    }

    /**
     * Один проход расчёта: график, переводы, сверка и план, плюс остаток месяца и просьба политики.
     * Проходов бывает несколько: политика тратит деньги, а деньги меняют следующий месяц.
     */
    /** Движения стратегии: очередь идёт в график, цели, подушка и накопления в план. */
    private data class StrategyPlan(
        val queueByMonth: Map<YearMonth, Kop>,
        val goalsByMonth: Map<YearMonth, List<Obligation>>,
        /** Очередь по конкретным кредитам: график читает адресата, а не только сумму месяца. */
        val queueByDebt: Map<YearMonth, Map<LoanId, Kop>> = emptyMap(),
    )

    private data class RemainderPass(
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
        /** Базовый график без стратегии: по нему очередь считает остаток долга. */
        val queueSchedule: List<LoanMonth> = emptyList(),
    )

    /** Обязательства и переводы одного месяца: из них считается и план, и остаток. */
    private class MonthFlow(val obligations: List<Obligation>, val transfers: List<TransferMove>) {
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
    private val remainderPass: RemainderPass by lazy {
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
            val queueSchedule = basePass.schedule
            var current = basePass
            var strategy = StrategyPlan(emptyMap(), emptyMap())
            var count = 1
            while (count < MAX_REMAINDER_PASSES) {
                val road = strategyRoad(current, queueSchedule)
                val next = StrategyPlan(
                    queueByMonth = road.queueByMonth(),
                    goalsByMonth = road.goalsByMonth().mapValues { (_, moves) -> moves.map { goalMoveObligation(it) } },
                    queueByDebt = road.queueAssignments().mapValues { (_, byPart) ->
                        byPart.mapKeys { (id, _) -> LoanId(id) }
                    },
                )
                if (next == strategy) break
                strategy = next
                current = pass(emptyMap(), null, null, null, strategy)
                count++
            }
            return@lazy current.copy(passes = count, converged = true, queueSchedule = queueSchedule)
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

    /**
     * Один проход с заданными суммами политики: график, переводы, сверка, план и остаток по месяцам.
     *
     * Остаток месяца (он же свободные деньги месяца) = деньги на начало плюс доходы минус обязательства
     * минус жизнь. Своё же движение этого месяца в него не входит: иначе досрочка или перевод
     * уменьшали бы остаток, из которого они же и посчитаны.
     */
    /**
     * Переводы с режимом «покрыть нехватку» (решение владельца 02.12, пункт 17, ответ «2В»).
     *
     * Сумма считается по остаткам и датам, как в постановке `docs/audit/регулярные-транзакции_2026-12-02.md`:
     * окно от дня перевода до конца месяца, самый низкий остаток получателя внутри окна, нехватка это
     * `max(0, -самый низкий остаток)`. Платёж раньше зарплаты даёт мост, даже если за месяц доход больше.
     *
     * Больше свободного остатка источника в день перевода не переводим: иначе перевод создавал бы
     * деньги. Два поручения делят этот остаток по очереди, а не берут каждое полную сумму.
     * Переводы этой же серии в остаток не входят: сумма не может зависеть от себя. Фиксированные
     * переводы, доходы и платежи входят, потому что они уже меняют остаток на счёте.
     */
    private fun coverTransfers(obligationsByMonth: Map<YearMonth, List<Obligation>>): List<TransferMove> {
        val until = Date(profile.startDate.y + 25, 12, 31)
        val entries = profile.seriesEntries(profile.startDate, until)
            .filter {
                it.kind == OpKind.TRANSFER && it.mode == SeriesAmountMode.COVER_SHORTFALL &&
                    it.to != null && it.to != it.account
            }
            .sortedWith(compareBy({ it.date }, { it.ref }))
        if (entries.isEmpty()) return emptyList()
        val first = entries.first().date.ym
        val last = entries.last().date.ym
        val span = months.filter { it >= first && it <= last }
        val incomes = span.associateWith { computeIncomes(it) }
        val ledger = CoverLedger(profile, span, obligationsByMonth, profileTransfers, incomes) { incomeAccount(it) }
        val assigned = ArrayList<TransferMove>(entries.size)
        val out = ArrayList<TransferMove>(entries.size)
        entries.forEach { e ->
            val to = e.to ?: return@forEach
            val monthEnd = e.date.ym.last
            val low = ledger.lowest(to, e.date, monthEnd, assigned) ?: return@forEach
            val deficit = maxOf(0L, -low)
            if (deficit == 0L) return@forEach
            val free = ledger.freeOn(e.account, e.date, assigned) ?: return@forEach
            val amount = minOf(deficit, maxOf(0L, free))
            if (amount <= 0L) return@forEach
            val move = transferMoveOfRub(profile, OpId("cover:" + e.ref), e.date, e.account, to, Kop(amount))
                ?: return@forEach
            assigned += move
            out += move
        }
        return out.sortedWith(compareBy({ it.date }, { it.id.v }))
    }

    /**
     * Движения по счетам для режима «покрыть нехватку»: остатки по датам без сборки плана.
     *
     * В план ещё нельзя смотреть: сумма перевода сама входит в план. Здесь только то, что известно
     * до него: наблюдения остатков, привязанные платежи и доходы месяца, фиксированные переводы
     * и наличные со снятия. Внутри дня сначала приходят деньги, потом уходят.
     */
    private class CoverLedger(
        private val profile: Profile,
        months: List<YearMonth>,
        obligationsByMonth: Map<YearMonth, List<Obligation>>,
        fixedTransfers: List<TransferMove>,
        incomesByMonth: Map<YearMonth, List<Income>>,
        private val incomeAccount: (String) -> AccountId?,
    ) {
        private class Event(val date: Date, val delta: Long)

        private val accounts = profile.accounts.associateBy { it.id }
        private val flows = HashMap<AccountId, MutableList<Event>>()

        init {
            fun add(account: AccountId?, date: Date, delta: Long) {
                if (account == null || delta == 0L) return
                flows.getOrPut(account) { ArrayList() } += Event(date, delta)
            }
            months.forEach { ym ->
                obligationsByMonth[ym].orEmpty().forEach { o -> add(o.account, o.date, -o.amount.v) }
                incomesByMonth[ym].orEmpty().forEach { inc ->
                    add(incomeAccount(inc.ref), inc.date, inc.amount.v)
                }
            }
            fixedTransfers.forEach { t ->
                add(t.from, t.date, t.balanceMove(t.from).v)
                add(t.to, t.date, t.balanceMove(t.to).v)
            }
            cashCredits(profile).forEach { c -> add(c.account, c.date, c.amount.v) }
        }

        /**
         * Самый низкий остаток счёта внутри окна [from, to]. null значит «курса нет, считать нечем».
         *
         * Остаток до окна только накапливается, низким он не считается: нехватка это то, что человеку
         * нужно перевести в день перевода, а не история до него. Уже назначенные переводы ([extra])
         * входят в остаток: второе поручение видит деньги, которые забрало первое.
         */
        fun lowest(id: AccountId, from: Date, to: Date, extra: List<TransferMove>): Long? {
            val start = startOf(id, from) ?: return null
            var balance = start.money
            var low = 0L
            var inside = false
            val events = ArrayList<Event>()
            flows[id].orEmpty().forEach { e ->
                if (afterAnchor(e.date, start) && e.date <= to) events += e
            }
            extra.forEach { t ->
                val delta = t.balanceMove(id)
                if (delta.v != 0L && afterAnchor(t.date, start) && t.date <= to) events += Event(t.date, delta.v)
            }
            events.sortWith(compareBy({ it.date }, { -it.delta }))
            events.forEach { e ->
                // До дня перевода остаток только копится; низким он становится с дня перевода.
                if (!inside && e.date >= from) {
                    inside = true
                    low = balance
                }
                balance += e.delta
                if (inside && balance < low) low = balance
            }
            // Движений в окне нет: низкий остаток это остаток на начало окна.
            if (!inside) low = balance
            return low
        }

        /** Свободный остаток счёта к концу дня [day] с учётом уже назначенных переводов. */
        fun freeOn(id: AccountId, day: Date, extra: List<TransferMove>): Long? {
            val start = startOf(id, day) ?: return null
            var balance = start.money
            flows[id].orEmpty().forEach { e ->
                if (afterAnchor(e.date, start) && e.date <= day) balance += e.delta
            }
            extra.forEach { t ->
                val delta = t.balanceMove(id)
                if (delta.v != 0L && afterAnchor(t.date, start) && t.date <= day) balance += delta.v
            }
            return balance
        }

        /**
         * Движение этой даты уже в опорном остатке или ещё впереди.
         *
         * Сверка это остаток на конец дня: её движения того же дня уже посчитаны, второй раз их
         * не берём. Стартовые деньги счёта это начало дня: платёж и перевод этого дня ещё впереди,
         * поэтому первый день месяца работает как все остальные. Раньше первый день терялся.
         */
        private fun afterAnchor(date: Date, start: Anchor): Boolean =
            date > start.date || (start.includesDay && date == start.date)

        /**
         * Остаток на начало дня [from]: последнее наблюдение не позже дня, а без него деньги счёта.
         * [includesDay] говорит, входит ли движение дня опоры в остаток: у сверки да, у стартовых денег нет.
         */
        private fun startOf(id: AccountId, from: Date): Anchor? {
            val account = accounts[id] ?: return null
            val obs = profile.observationsOf(id).lastOrNull { it.date <= from }
            val anchor = obs?.date ?: profile.startDate
            val money = obs?.balance ?: account.balance
            val fx = rateFor(profile.rates, account.currency, anchor)
            if (fx.missing) return null
            return Anchor(fx.rub(money.v).v, anchor, includesDay = obs == null)
        }

        private data class Anchor(val money: Long, val date: Date, val includesDay: Boolean)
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
            prepay.copy(
                monthly = Kop(0),
                // Сумма очереди идёт адресно: общий остаток выключен, иначе она утечёт постороннему.
                remainder = emptyMap(),
                assigned = strategy.queueByDebt,
                cap = emptyMap(),
                skip = emptySet(),
            )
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
        val freedToSavings = if (!profile.snowball && profile.freedToSavings) {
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
        fun freeFlow(ym: YearMonth): Kop = Kop(
            incomeSum(ym).v - monthFlows.getValue(ym).obligationSum.v + monthFlows.getValue(ym).transferDelta.v +
                cardOwnGain(ym).v + policyMove(ym),
        )
        // Ёмкость без поправок сверки: из неё ставится уровень. Только на горизонте нормы:
        // на двадцати годах минимум средних обнулил бы жизнь тому, кто живёт с накоплений.
        val capacityBase = planMonths(normMonths.map { ym -> freeFlow(ym) }, profile.startMoney)
        val levels = levelsFor(capacityBase)
        // План без поправок сверки: нужен сверке как прогноз, чтобы не было замкнутого круга.
        val basePlan = buildPlan(levels, capacityBase, { Kop(0) }, withCarry = false, monthFlows, emptyMap())
        // Слова владельца 12.12: сегодняшний платёж без подтверждения ещё не прошёл. Сверка не должна
        // считать его списанным, иначе неизменившийся счёт даст мнимый доход на сумму платежа.
        val pending = if (asOf.ym in months) {
            val income = computeIncomes(asOf.ym)
                .filter { it.date == asOf && !facts.containsKey(it.ref to it.date) }
            val obligations = computeObligations(asOf.ym, sched, strategy?.goalsByMonth)
                .filter { it.date == asOf && !facts.containsKey(it.ref to it.date) }
            (income.map { it.ref to it.date } + obligations.map { it.ref to it.date }).toSet()
        } else {
            emptySet()
        }
        val rec = reconcile(profile, basePlan, pending)
        // Сверка не меняет норму месяца: она уменьшает остаток, а не доступные свободные деньги.
        // Ёмкость без поправок остаётся и в итоговом плане, поправка идёт только в деньги.
        val finalPlan = buildPlan(levels, capacityBase, { ym -> rec.moneyDelta(ym) }, withCarry = true, monthFlows, rec.correctionByPart)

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
     * Заданный человеком уровень берётся как есть: ёмкость его не поднимает и не опускает, понижение
     * бывает только новой записью самого человека (FIN-LEVEL). Если истории уровня нет, работает старое
     * правило ёмкости: она выше уровня больше чем на порог, уровень повышается сам; ниже остаётся,
     * потому что понижать без согласия человека нельзя. Порог: большее из 500 ₽ и 1 процент уровня.
     */
    private fun levelsFor(capacities: List<PlanMonth>): List<Kop> {
        if (capacities.isEmpty()) return emptyList()
        var previous: Kop? = null
        return months.indices.map { i ->
            val cap = capacities.getOrNull(i) ?: return@map (previous ?: Kop(0))
            // Выбор владельца 29.11 (`B-117`): при фиксированной досрочке записанная жизнь
            // не применяется, на жизнь идёт ёмкость. Запись остаётся в профиле и снова
            // работает при возврате на фиксированную жизнь.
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
        withCarry: Boolean,
        monthFlows: Map<YearMonth, MonthFlow>,
        corrections: Map<Date, Kop>,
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
            val life = when {
                // Нехватка: даже при нулевой жизни обязательства не покрываются. Жизнь обнуляется,
                // уровень остаётся желаемым и показывается отдельно (FIN-SHORTAGE).
                shortMonth -> Kop(0)
                allPartsClosed(ym) -> frozenSum(ym)
                else -> prorateFirstMonth(ym, rawLife)
            }
            val planMonth = PlanMonth(
                moneyStart = money,
                remainder = remainder,
                life = Kop(life.v.coerceAtLeast(0)),
                capacity = cap?.capacity ?: Kop(0),
                short = (cap?.capacity ?: Kop(0)).v < 0L,
            )
            val monthParts = partsInternal(ym, planMonth.life, withCarry, corrections)
            out += MonthBudget(
                ym, incomes(ym), flow.obligations, planMonth, monthParts,
                capacityKop = cap?.capacity ?: capacity,
                transfers = flow.transfers,
                ownGains = ownGains(ym),
                correctionByPart = corrections.filterKeys { it.ym == ym },
                moneyDelta = delta(ym),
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

    private fun frozenSum(ym: YearMonth): Kop =
        Kop(profile.closedParts.filter { it.start.ym == ym }.sumOf { it.allotted.v })

    private fun allPartsClosed(ym: YearMonth): Boolean {
        val starts = partStarts(ym)
        if (starts.isEmpty()) return false
        val frozen = profile.closedParts.map { it.start }.toSet()
        return starts.all { it in frozen }
    }

    private fun partStarts(ym: YearMonth): List<Date> {
        val from = if (ym == profile.startMonth) profile.startDate else ym.first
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
        return paydays(ym)
    }

    /**
     * Части месяца: границы это дни выплат или заданные человеком дни периодов. Деньги делятся по числу дней
     * в копейках, сумма частей равна норме точно (FIN-PARTS). В первый месяц начало это точка отсчёта,
     * а не 1-е число.
     *
     * Закрытая часть берёт лимит из снимка и не пересчитывается. Открытые части делят остаток нормы.
     * Перенос перерасхода прошлой части (FIN-OVERSPEND) применяется, когда [withCarry].
     */
    fun parts(ym: YearMonth, life: Kop): List<MonthPart> = partsInternal(ym, life, withCarry = false)

    private fun partsInternal(
        ym: YearMonth,
        life: Kop,
        withCarry: Boolean,
        corrections: Map<Date, Kop> = emptyMap(),
    ): List<MonthPart> {
        val from = if (ym == profile.startMonth) profile.startDate else ym.first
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
        val openMoney = if (openIdx.isEmpty()) {
            emptyList()
        } else {
            splitKop(Kop((life.v - frozenSum).coerceAtLeast(0L)), openWeights)
        }
        var k = 0
        val openers = paydayOpeners(ym)
        val result = bounds.mapIndexed { i, (s, e) ->
            MonthPart(s, e, frozen[s]?.allotted ?: openMoney[k++], openers[s])
        }
        return if (withCarry) applyCarry(result, corrections) else result
    }

    /** Перенос разницы закрытой части в следующие части (FIN-OVERSPEND, `carryParts`). */
    private fun applyCarry(parts: List<MonthPart>, corrections: Map<Date, Kop>): List<MonthPart> =
        carryParts(parts, corrections, profile.overspendBp, profile.closedParts.map { it.start }.toSet())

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
            book.payments(job, ym).forEach { p ->
                when {
                    p.title.startsWith("Зарплата") -> out[p.date] = PartOpener.SALARY
                    p.title.startsWith("Аванс") -> out[p.date] = PartOpener.ADVANCE
                }
            }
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
        val last = profile.observations.filter { it.date <= d }.maxByOrNull { it.date }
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
                val own = if (date >= m.ym.last) reconciliation.moneyDelta(m.ym).v else 0L
                return m.moneyOn(date).v - before - own
            }
            val planMove = withoutCorrections(monthAtD, d) - withoutCorrections(monthAtLast, last.date)
            // Факт уже без неподтверждённых строк: они не входят ни в наблюдения, ни в движение плана.
            // Второй вычет превращал 84 000 при доходе 100 000 и трате 20 000 в 4 000 (B-442).
            return Kop(fact + planMove)
        }
        val month = plan.lastOrNull { it.ym <= d.ym } ?: return profile.startMoney
        if (d.ym > plan.last().ym) return plan.last().moneyEnd
        // В последний день месяца moneyOn отдаёт moneyEnd, где поправка сверки уже есть.
        if (d == d.ym.last) return Kop(month.moneyOn(d).v - pendingMoney(d).v)
        // Внутри месяца поправка сверки относится к месяцу целиком, а не к дню наблюдения:
        // сверка на ту же дату считает её так же, иначе два числа на один вопрос расходятся.
        return Kop(month.moneyOn(d).v + reconciliation.moneyDelta(d.ym).v - pendingMoney(d).v)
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
                            if (incomeAccount(inc.ref) == a.id && (inc.ref to inc.date) !in pendingKeys &&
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
                    val account = incomeAccount(inc.ref)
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
        plan.flatMap { m -> m.income.mapNotNull { incomeAccount(it.ref) } }.toSet()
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
        val end = asOf.ym.next().next().last
        incomeAccounts + transfers.filter { it.date <= end && it.credited.v > 0L }.map { it.to }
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
        accountShortsOf(profile.accounts, balances, shortMoves, asOf, asOf.ym.next().next().last)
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
                Flow(it.date, FlowKind.INCOME, it.title, it.amount, it.ref, incomeAccount(it.ref)?.v)
            } +
                monthObligations.map { obligationFlow(it) } +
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
            corrections = reconciliation.correctionByPart,
            correctionThrough = reconciliation.correctionThroughByPart,
            estimates = estimates,
            freeMoney = Kop(estimates.filter { !it.protectedMoney && !it.rateMissing }.sumOf { it.rub.v }),
            ownAccounts = profile.accounts,
            observations = profile.observations,
            transfers = transfers.filter { it.date.ym == mb.ym },
            shorts = accountShorts,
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
            .map { Flow(it.date, FlowKind.INCOME, it.title, it.amount, it.ref, incomeAccount(it.ref)?.v) }
        val obligations = computeObligations(
            d.ym, schedule, remainderPass.strategy?.goalsByMonth,
        )
            .filter { it.date == d && !facts.containsKey(it.ref to it.date) }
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
        const val NORM_MIN_MONTHS = 24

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
        const val MAX_REMAINDER_PASSES = 12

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
