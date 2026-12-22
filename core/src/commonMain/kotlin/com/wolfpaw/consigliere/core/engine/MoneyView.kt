package com.wolfpaw.consigliere.core.engine

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.divRound
import com.wolfpaw.consigliere.core.model.Account
import com.wolfpaw.consigliere.core.model.Op
import com.wolfpaw.consigliere.core.model.OpKind

/** Вид строки в ленте месяца: доход, платёж, досрочка, взнос в цель, разовая трата. */
enum class FlowKind { INCOME, PAYMENT, PREPAY, GOAL, SPEND }

/** Что показывает блок периода: остаток у открытого, экономию или перерасход у закрытого. */
enum class PeriodResult { LEFT, ECONOMY, OVERSHED }

/** Строка дня в ленте: плановая строка плана, запись человека или трата, найденная сверкой. */
sealed interface DayRow {
    data class Planned(val flow: Flow) : DayRow
    data class Recorded(val op: Op) : DayRow
    /** Строка «Без категории» сверки в этот день: минус это расход, плюс это доход. */
    data class Reconciled(val date: Date, val amount: Kop) : DayRow
}

/** Строка «Без категории» сверки: день наблюдения и сумма со знаком денег (минус расход, плюс доход). */
data class ReconcileMove(val date: Date, val amount: Kop)

/**
 * Плановая строка месяца: доход или обязательство. [planned] - исполняется по плану без участия человека
 * (FIN-SELF-EXECUTING): деньги уже уменьшены, подтверждать нечего.
 */
data class Flow(
    val date: Date,
    val kind: FlowKind,
    val title: String,
    val amount: Kop,
    val ref: String,
    val account: String? = null,
    val planned: Boolean = true,
)

/**
 * Месяц глазами экрана «Деньги»: одна карточка с деньгами на жизнь, лента месяца по дням и деньги на счетах.
 *
 * Здесь нет второго расчёта: всё берётся из [MonthBudget] и записей человека. Так карточка, лента
 * и объяснение не расходятся (требование 43).
 *
 * Расхода на день нет: остаток периода это лимит минус записанные траты, а не минус прожитые дни.
 */
class MoneyView(
    val ym: YearMonth,
    val today: Date,
    val month: MonthBudget,
    /** Записи человека за месяц: траты, доходы, переводы, итоги сверки. */
    val ops: List<Op>,
    /** Плановые строки месяца: доходы и обязательства, по возрастанию даты. */
    val flows: List<Flow>,
    /**
     * Плановые строки сегодняшнего дня без факта: ждут подтверждения (решение владельца 10.12).
     * В [flows] их нет: до подтверждения они не считаются. После подтверждения строка уходит
     * в [flows] с фактической суммой и датой.
     */
    val pending: List<Flow> = emptyList(),
    /** Оценки по счетам: в факте их сумма равна своим деньгам плюс накопления (FIN-MONEY-FACT). */
    val estimates: List<AccountEstimate> = emptyList(),
    /** Свободные деньги на дату: свои счета и наличные минус долг карт, без накоплений. */
    val freeMoney: Kop = Kop(0),
    val ownAccounts: List<Account>,
    /** Наблюдения остатков: по ним видно, какой счёт сверен, а какой ждёт пересчёта. */
    val observations: List<com.wolfpaw.consigliere.core.model.Observation> = emptyList(),
    /** Переводы месяца: из них видно, сколько не доехало до получателя из-за округления курса. */
    val transfers: List<TransferMove> = emptyList(),
    /**
     * Нехватка на счетах впереди (`B-52`): где и когда платёж с этого счёта не пройдёт.
     * Экран показывает те, что попадают в его месяц и часть: остальные ждут своего месяца.
     */
    val shorts: List<AccountShort> = emptyList(),
    /** Строки «Без категории» сверки этого месяца по дням: из них в ленте дня появляется строка сверки. */
    val reconcileMoves: List<ReconcileMove> = emptyList(),
    /** Месяц считается книгой 0.9: предел, доли и сверки новые, а не прежние. */
    val v09: Boolean = false,
) {
    val parts: List<MonthPart> get() = month.parts
    val isPast: Boolean get() = ym < today.ym
    val isFuture: Boolean get() = ym > today.ym

    /** Часть, внутри которой сегодня; для прошедшего месяца - последняя, для будущего - первая. */
    val partIndex: Int
        get() = when {
            isFuture -> 0
            isPast -> parts.lastIndex
            else -> parts.indexOfFirst { it.contains(today) }.coerceAtLeast(0)
        }

    /** Записи, которые были сделаны заранее и уже входят в [MonthBudget.plannedSpends]. */
    private val plannedOpIds: Set<String> by lazy {
        month.plannedSpends.asSequence()
            .map { it.ref }
            .filter { it.startsWith(OP_SPEND_REF_PREFIX) }
            .mapTo(HashSet()) { it.removePrefix(OP_SPEND_REF_PREFIX) }
    }

    /** Ссылки запланированных покупок, которые к дате [today] уже стали фактом, по частям месяца. */
    private val actualAdvanceRefs: Map<Int, Set<String>> by lazy {
        val out = HashMap<Int, MutableSet<String>>()
        ops.forEach { op ->
            if (op.date <= today && op.id.v in plannedOpIds) {
                val i = parts.indexOfFirst { it.contains(op.date) }
                if (i >= 0) out.getOrPut(i) { HashSet() } += OP_SPEND_REF_PREFIX + op.id.v
            }
        }
        out
    }

    /** Часть закончилась: её итог уже известен. */
    fun closed(i: Int): Boolean = parts[i].end < today

    fun containsToday(i: Int): Boolean = parts[i].contains(today)

    /** Записанные человеком траты части на сегодня (B-600): норма прожитых дней не входит. */
    fun recorded(i: Int): Kop = partItemizedOn(parts[i], ops, today, ownAccounts)

    /** «Без категории» части на сегодня: расход строк сверки по дням части. */
    fun unknown(i: Int): Kop = partUnknownOn(parts[i], movesByDay, today)

    /**
     * Разовые покупки части, которые ещё не стали фактом к [today]: запланированные заранее
     * операции и `OneOff(SPEND)`. Уже наступившая такая операция входит в [recorded], а не сюда,
     * иначе одна трата считалась бы дважды.
     */
    fun plannedSpend(i: Int): Kop {
        val p = parts[i]
        val counted = actualAdvanceRefs[i].orEmpty()
        return Kop(month.plannedSpends.filter { p.contains(it.date) && it.ref !in counted }.sumOf { it.amount.v })
    }

    /**
     * Потрачено части: фактические записи до [today], «Без категории» сверки и ещё не наступившие
     * разовые покупки. Платёж по кредиту сюда не входит: это не трата на жизнь.
     */
    fun spent(i: Int): Kop {
        val p = parts[i]
        // Разовые покупки месяца уже потрачены из свободного лимита (B-613): у будущего месяца
        // «потрачено 10 из 100» видно до его наступления.
        return partSpentOn(p, ops, movesByDay, today, ownAccounts) + plannedSpend(i)
    }

    /** Строки «Без категории» по дням: расход сверки входит в потрачено части. */
    private val movesByDay: Map<Date, Kop> by lazy {
        reconcileMoves.associate { it.date to it.amount }
    }

    /**
     * Осталось в периоде: лимит минус фактические затраты. У текущего периода число может быть
     * отрицательным и показывается с минусом; у закрытого это экономия или перерасход.
     */
    fun left(i: Int): Kop = Kop(parts[i].limit.v - spent(i).v)

    /** Что означает число периода: остаток, экономию или перерасход. */
    fun result(i: Int): PeriodResult = when {
        closed(i) && left(i).v < 0L -> PeriodResult.OVERSHED
        closed(i) -> PeriodResult.ECONOMY
        else -> PeriodResult.LEFT
    }

    /**
     * Бюджет месяца для карточки: сумма лимитов частей, а не уровень. Покупки месяца внутри
     * лимита (B-613) уже включены в части, поэтому бюджет минус потрачено равно остатку (B-436).
     * Сам уровень остаётся в [month] и в таблице плана.
     */
    val monthLife: Kop
        get() = month.lifeLimit

    /** Потрачено за месяц: записи, «Без категории» и разовые покупки месяца (B-613). */
    val spentMonth: Kop get() = Kop(parts.indices.sumOf { spent(it).v })

    /**
     * Осталось на жизнь за месяц: лимит месяца минус потрачено (записи, «Без категории» и разовые
     * покупки месяца). Одно правило для прошлого, текущего и будущего месяца (B-613).
     */
    val monthLeft: Kop
        get() = Kop(monthLife.v - spentMonth.v)

    /**
     * Свои деньги на сегодня: сумма последних введённых остатков по свободным счетам, картам
     * (переплата) и наличным, без накоплений и без кредитного лимита. Это факт, а не прогноз плана:
     * план остаётся в блоке месяца и в таблице плана (решение владельца 11.12).
     *
     * Счёт в валюте без курса не входит: рублёвого эквивалента у него нет. Несверенные счета
     * показываются отдельно ([unchecked]), их начальный остаток входит в сумму.
     */
    val ownMoney: Kop
        get() = if (estimates.isNotEmpty()) {
            Kop(estimates.filter { !it.protectedMoney && !it.rateMissing }.sumOf { it.rub.v })
        } else {
            freeMoney
        }

    /** Счета, которые ни разу не сверяли: их число может быть старым, но оно входит в [ownMoney]. */
    val unchecked: List<AccountEstimate> get() = estimates.filter { it.unchecked && !it.rateMissing }

    /** Доступно по картам: сколько банк даёт в долг по картам, это не доход и не капитал. */
    val freeCredit: Kop
        get() = if (estimates.isNotEmpty()) {
            Kop(estimates.sumOf { it.freeCredit.v })
        } else {
            Kop(ownAccounts.filter { it.kind == Account.Kind.CREDIT_CARD }.sumOf { it.free.v })
        }

    /** Нетронутые накопления: их не трогают ни жизнь, ни досрочка. Сумма в рублях по курсу на дату. */
    val savings: Kop get() = Kop(estimates.filter { it.protectedMoney }.sumOf { it.rub.v })

    /**
     * Счета в валюте без курса: в свои деньги и в накопления они не входят, пока курс не задан.
     * Экран показывает их отдельной строкой с подсказкой задать курс в «Данных» (FIN-RATE).
     */
    val withoutRate: List<AccountEstimate> get() = estimates.filter { it.rateMissing }

    /** Долг по кредитным картам: показывается минусом, это не доступное по картам. */
    val creditDebt: Kop
        get() = if (estimates.isNotEmpty()) {
            Kop(estimates.sumOf { it.rubDebt.v })
        } else {
            Kop(ownAccounts.sumOf { it.debt.v })
        }

    /** Можно расплатиться: свои деньги плюс доступное по картам. */
    val canPayNow: Kop get() = ownMoney + freeCredit

    /** Обязательства не покрываются даже при нулевой жизни. */
    val short: Boolean get() = month.short

    /** Насколько жизнь выше расчёта: уровень держится, а ёмкость уже ниже (FIN-LEVEL). */
    val levelGap: Kop get() = Kop((month.level.v - month.capacity.v).coerceAtLeast(0))

    /**
     * Жизнь выше ёмкости больше чем на порог: пора показать причину и предложить выбор.
     * Порог тот же, что у уровня: большее из 500 ₽ и 1 процента.
     */
    val levelAboveCapacity: Boolean
        get() {
            // При нехватке разрыв равен самой нехватке: это уже сказано строкой «Обязательства
            // больше доходов», второй подсказки про уровень быть не должно (B-437).
            if (short) return false
            val tolerance = maxOf(50_000L, month.level.v / 100)
            return levelGap.v > tolerance
        }

    /** Сколько не хватает при нулевой жизни. */
    val shortage: Kop get() = month.shortage

    /** Плановые строки месяца по дням, включая доходы. */
    fun flowsOn(d: Date): List<Flow> = flows.filter { it.date == d }

    /** Записи человека за день. */
    fun opsOn(d: Date): List<Op> = ops.filter { it.date == d }

    /**
     * Строки дня в порядке показа (решение владельца 28.11, B-04): сначала приход, потом плановые
     * платежи, потом записи человека. Деньги пришли, обязательства ушли, и только за ними видно,
     * что человек записал сам. Порядок живёт здесь один: лента и тест смотрят в него же.
     */
    fun dayRows(d: Date): List<DayRow> = buildList {
        flows.filter { it.date == d && it.kind == FlowKind.INCOME }.forEach { add(DayRow.Planned(it)) }
        flows.filter { it.date == d && it.kind != FlowKind.INCOME }.forEach { add(DayRow.Planned(it)) }
        opsOn(d).forEach { add(DayRow.Recorded(it)) }
        reconcileMoves.filter { it.date == d }.forEach { add(DayRow.Reconciled(it.date, it.amount)) }
    }

    /** Дни месяца, о которых есть что показать: записи, план, сверка, сегодня. */
    val days: List<Date>
        get() = (flows.map { it.date } + ops.map { it.date } + reconcileMoves.map { it.date } +
            listOfNotNull(today.takeIf { it.ym == ym }))
            .distinct()
            .sorted()

    /** Записи человека внутри части месяца. */
    fun opsIn(i: Int): List<Op> {
        val p = parts[i]
        return ops.filter { it.date in p.start..p.end }
    }

    /** Доходы внутри части: из них видно, чем эта часть живёт. */
    fun incomesIn(i: Int): List<Flow> {
        val p = parts[i]
        return flows.filter { it.kind == FlowKind.INCOME && it.date in p.start..p.end }
    }

    /** Ближайший доход после сегодня: до него человеку и нужно дотянуть. */
    fun nextIncome(): Flow? = flows.firstOrNull { it.kind == FlowKind.INCOME && it.date >= today }

    /** Когда счёт сверяли в последний раз; null - ни разу. */
    fun lastSeen(a: com.wolfpaw.consigliere.core.model.AccountId): com.wolfpaw.consigliere.core.Date? =
        observations.filter { it.account == a }.maxOfOrNull { it.date }
}

/** Плановая строка из обязательства: вид определяется ссылкой. */
fun obligationFlow(o: Obligation): Flow {
    val kind = when {
        o.ref.startsWith("prepay:") || o.ref.startsWith("oneoff:") && o.title.startsWith("Досрочно") -> FlowKind.PREPAY
        o.ref.startsWith("goal:") -> FlowKind.GOAL
        o.ref.startsWith("oneoff:") -> FlowKind.SPEND
        else -> FlowKind.PAYMENT
    }
    return Flow(o.date, kind, o.title, o.amount, o.ref, o.account?.v)
}
