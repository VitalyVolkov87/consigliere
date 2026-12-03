package com.wolfpaw.consigliere3.core.engine

import com.wolfpaw.consigliere3.core.Date
import com.wolfpaw.consigliere3.core.Kop
import com.wolfpaw.consigliere3.core.YearMonth
import com.wolfpaw.consigliere3.core.model.Account
import com.wolfpaw.consigliere3.core.model.Op
import com.wolfpaw.consigliere3.core.model.OpKind

/** Вид строки в ленте месяца: доход, платёж, досрочка, взнос в цель, разовая трата. */
enum class FlowKind { INCOME, PAYMENT, PREPAY, GOAL, SPEND }

/** Что показывает блок периода: остаток у открытого, экономию или перерасход у закрытого. */
enum class PeriodResult { LEFT, ECONOMY, OVERSHED }

/** Строка дня в ленте: плановая строка плана или запись человека. */
sealed interface DayRow {
    data class Planned(val flow: Flow) : DayRow
    data class Recorded(val op: Op) : DayRow
}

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
    /** Поправки сверки по началу части: минус - израсходовано больше нормы. */
    val corrections: Map<Date, Kop>,
    /** Оценки по счетам: их сумма равна свободным деньгам (FIN-MONEY-AGGREGATE). */
    val estimates: List<AccountEstimate> = emptyList(),
    /** Свободные деньги на дату: свои счета и наличные минус долг карт, без накоплений. */
    val freeMoney: Kop = Kop(0),
    val ownAccounts: List<Account>,
    /** Наблюдения остатков: по ним видно, какой счёт сверен, а какой ждёт пересчёта. */
    val observations: List<com.wolfpaw.consigliere3.core.model.Observation> = emptyList(),
    /** Переводы месяца: из них видно, сколько не доехало до получателя из-за округления курса. */
    val transfers: List<TransferMove> = emptyList(),
    /**
     * Нехватка на счетах впереди (`B-52`): где и когда платёж с этого счёта не пройдёт.
     * Экран показывает те, что попадают в его месяц и часть: остальные ждут своего месяца.
     */
    val shorts: List<AccountShort> = emptyList(),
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

    /** Часть закончилась: её итог уже известен. */
    fun closed(i: Int): Boolean = parts[i].end < today

    fun containsToday(i: Int): Boolean = parts[i].contains(today)

    /** Поправка сверки в части: минус значит, что потрачено больше нормы. */
    fun correction(i: Int): Kop = corrections[parts[i].start] ?: Kop(0)

    /** Поправка в терминах расхода: плюс значит, что потрачено больше нормы. */
    private fun spendCorrection(i: Int): Kop = Kop(-correction(i).v)

    /**
     * Фактические затраты периода: сумма записей-трат, чья дата попала в период и уже наступила.
     * Плановые строки обязательств сюда не входят: платёж по кредиту не трата на жизнь.
     *
     * Поправка сверки входит: это тоже потраченное, просто без категории. Запись, датированная будущим,
     * фактом не становится: будущий план не делает текущий период перерасходом.
     */
    fun spent(i: Int): Kop {
        val p = parts[i]
        var sum = 0L
        ops.forEach { op ->
            if (op.date < p.start || op.date > p.end || op.date > today) return@forEach
            when (op.kind) {
                OpKind.SPEND, OpKind.CARD_CASH, OpKind.FEE -> if (op.amount.v < 0L) sum += -op.amount.v
                else -> Unit
            }
        }
        return Kop((sum + spendCorrection(i).v).coerceAtLeast(0L))
    }

    /**
     * Осталось в периоде: лимит минус фактические затраты. У текущего периода число может быть
     * отрицательным и показывается с минусом; у закрытого это экономия или перерасход.
     */
    fun left(i: Int): Kop = Kop(parts[i].allotted.v - spent(i).v)

    /** Что означает число периода: остаток, экономию или перерасход. */
    fun result(i: Int): PeriodResult = when {
        closed(i) && left(i).v < 0L -> PeriodResult.OVERSHED
        closed(i) -> PeriodResult.ECONOMY
        else -> PeriodResult.LEFT
    }

    /** Сумма на жизнь за месяц. */
    val monthLife: Kop get() = month.level

    /** Потрачено за месяц записями и поправками сверки. */
    val spentMonth: Kop get() = Kop(parts.indices.sumOf { spent(it).v })

    /**
     * Осталось на жизнь за месяц: у будущего это уровень целиком, у прошедшего и текущего это сумма
     * остатков периодов со знаком, то есть экономия с плюсом или перерасход с минусом.
     */
    val monthLeft: Kop
        get() = if (isFuture) monthLife else Kop(parts.indices.sumOf { left(it).v })

    /**
     * Свободные деньги на сегодня: сумма своих счетов и наличных минус долг карт, без накоплений
     * и без кредитного лимита (FIN-MONEY-AGGREGATE). Оценки по счетам в сумме дают ровно эту величину.
     */
    val ownMoney: Kop
        get() = if (estimates.isNotEmpty()) {
            Kop(estimates.filter { !it.protectedMoney }.sumOf { it.rub.v })
        } else {
            freeMoney
        }

    /** Свободный лимит карт: сколько можно потратить с кредитных карт, это не доход и не капитал. */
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

    /** Долг по кредитным картам: показывается минусом, это не свободный лимит. */
    val creditDebt: Kop
        get() = if (estimates.isNotEmpty()) {
            Kop(estimates.sumOf { it.rubDebt.v })
        } else {
            Kop(ownAccounts.sumOf { it.debt.v })
        }

    /** Можно расплатиться: свои деньги плюс свободный лимит. */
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
    }

    /** Дни месяца, о которых есть что показать: записи, плановые строки, сегодня. */
    val days: List<Date>
        get() = (flows.map { it.date } + ops.map { it.date } + listOfNotNull(today.takeIf { it.ym == ym }))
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
    fun lastSeen(a: com.wolfpaw.consigliere3.core.model.AccountId): com.wolfpaw.consigliere3.core.Date? =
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
