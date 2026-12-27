package com.wolfpaw.consigliere.ui.screens.money

import com.wolfpaw.consigliere.core.Currencies
import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.finance.cardAllowances
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.divRound
import com.wolfpaw.consigliere.core.finance.FinanceCardPayment
import com.wolfpaw.consigliere.core.finance.FinanceCreditInterception
import com.wolfpaw.consigliere.core.finance.FinanceCreditShortfall
import com.wolfpaw.consigliere.core.finance.FinanceEngine
import com.wolfpaw.consigliere.core.finance.FinanceMonth
import com.wolfpaw.consigliere.core.finance.FinancePart
import com.wolfpaw.consigliere.core.finance.FinancePartOpener
import com.wolfpaw.consigliere.core.finance.FinanceSeriesKind
import com.wolfpaw.consigliere.core.finance.FinanceSnapshot
import com.wolfpaw.consigliere.core.finance.FinanceWindow
import com.wolfpaw.consigliere.core.model.Account
import com.wolfpaw.consigliere.core.model.AccountId
import com.wolfpaw.consigliere.core.model.Op
import com.wolfpaw.consigliere.core.model.OpId
import com.wolfpaw.consigliere.core.model.OpKind
import com.wolfpaw.consigliere.core.model.Profile
import com.wolfpaw.consigliere.core.model.accountsInDisplayOrder
import com.wolfpaw.consigliere.core.model.observationOrder
import com.wolfpaw.consigliere.core.rateFor
import com.wolfpaw.consigliere.core.rubEquivalent
import com.wolfpaw.consigliere.core.transferBreakdown

/**
 * Чистые модели представления экрана «Деньги» и листов.
 *
 * Всё здесь строится из [FinanceSnapshot], [Profile] и даты расчёта. Старого движка эти модели
 * не зовут и его типов не импортируют: только чистые данные снимка и простые вычисления показа.
 */

/** Вид строки в ленте месяца: доход, платёж, досрочка, взнос в цель, разовая трата, перевод. */
enum class FlowKind { INCOME, PAYMENT, PREPAY, GOAL, SPEND, TRANSFER }

/** Что показывает блок периода: остаток у открытого, экономию или перерасход у закрытого. */
enum class PeriodResult { LEFT, ECONOMY, OVERSHED }

/** Строка дня в ленте: плановая строка плана, запись человека или трата, найденная сверкой. */
sealed interface DayRow {
    data class Planned(val flow: Flow) : DayRow
    data class Recorded(val op: Op) : DayRow
    data class Reconciled(val date: Date, val amount: Kop) : DayRow
}

/** Строка «Без категории» сверки: день наблюдения и сумма со знаком денег. */
data class ReconcileMove(val date: Date, val amount: Kop)

/** Плановая строка месяца: доход или обязательство. */
data class Flow(
    val date: Date,
    val kind: FlowKind,
    val title: String,
    val amount: Kop,
    val ref: String,
    val account: String? = null,
    val planned: Boolean = true,
)

/** Одна кредитная карта в снимке FinanceCredit для «Денег». */
data class FinanceCreditCardView(
    val account: AccountId,
    val name: String,
    val available: com.wolfpaw.consigliere.core.finance.FinanceCreditAmount,
    val minimumRemaining: com.wolfpaw.consigliere.core.finance.FinanceCreditAmount,
    val minimumPayment: com.wolfpaw.consigliere.core.finance.FinanceCreditAmount? = null,
    val graceShortfall: FinanceCreditShortfall? = null,
    val interception: FinanceCreditInterception? = null,
    val budget: com.wolfpaw.consigliere.core.finance.FinanceCardBudget? = null,
    val forPurchases: Kop = Kop(0),
)

/** Подсказка записи снятия, у которой не выбран счёт получателя. */
const val CASH_RECEIVER_HINT: String = "Куда пришли наличные"

/** Подсказка под записью снятия: без счёта получателя наличные на счёт не пришли. */
fun cashHint(op: Op): String? =
    if (op.kind == OpKind.CARD_CASH && op.amount.v > 0L && op.to == null) CASH_RECEIVER_HINT else null

/** Строка ленты записи снятия: подпись и сумма в валюте карты. */
data class CashLine(val title: String, val amount: Kop)

/** Строки ленты записи снятия: полученные наличные и комиссия отдельно. */
fun cashLines(op: Op): List<CashLine> {
    if (op.kind != OpKind.CARD_CASH || op.amount.v <= 0L) return emptyList()
    return buildList {
        add(CashLine("Снятие", op.amount))
        if (op.fee.v > 0L) add(CashLine("Комиссия", op.fee))
    }
}

/** Строка шага расчёта нехватки: дата, что происходит с деньгами и на сколько меняется остаток. */
data class ShortStep(val date: Date, val title: String, val amount: Kop)

/** Нехватка на одном счёте. */
data class AccountShort(
    val account: AccountId,
    val name: String,
    val date: Date,
    val missing: Kop,
    val start: Kop,
    val steps: List<ShortStep>,
    val from: AccountId? = null,
    val fromName: String? = null,
    val fromSpare: Kop = Kop(0),
)

/** Итог проверки суммы погашения карты. */
data class CardPayLimit(val debt: Kop, val over: Boolean, val surplus: Kop = Kop(0)) {
    /** Что подставить в поле ввода по кнопке «Закрыть весь долг»: ровно долг, без излишка. */
    val suggestion: Kop get() = debt
}

/** Подпись излишка: столько погашения ушло сверх долга и осталось на карте своими деньгами. */
const val CARD_PAY_SURPLUS_HINT: String = "Излишек останется своими деньгами на карте"

/** Деньги кредитной карты: долг, свои деньги и лимит. */
data class CardMoney(val debt: Kop, val own: Kop, val limit: Kop) {
    /** Сколько банк даёт в долг, лимит минус долг. */
    val freeLimit: Kop get() = Kop((limit.v - debt.v).coerceAtLeast(0L))

    /** Доступно к трате с карты: кредит плюс свои деньги. */
    val available: Kop get() = freeLimit + own

    /** Из доступного кредит: своя переплата кредитом не считается. */
    val credit: Kop get() = Kop(maxOf(0L, minOf(available.v, freeLimit.v)))

    /** Долг и свои деньги в одном состоянии гасят друг друга. */
    fun netted(): CardMoney {
        val paid = minOf(own.v.coerceAtLeast(0L), debt.v)
        return CardMoney(debt = Kop(debt.v - paid), own = Kop(own.v - paid), limit = limit)
    }

    /** Трата [amount] с карты: сначала уходят свои деньги, потом появляется долг. */
    fun spend(amount: Kop): CardMoney {
        require(amount.v >= 0L) { "трата не бывает отрицательной: $amount" }
        val fromOwn = minOf(own.v.coerceAtLeast(0L), amount.v)
        return CardMoney(debt = Kop(debt.v + (amount.v - fromOwn)), own = Kop(own.v - fromOwn), limit = limit)
    }

    /** Погашение [amount]: тело гасит долг до нуля, остаток становится своими деньгами на карте. */
    fun payoff(amount: Kop): CardMoney {
        require(amount.v >= 0L) { "погашение не бывает отрицательным: $amount" }
        val toDebt = minOf(debt.v, amount.v)
        return CardMoney(debt = Kop(debt.v - toDebt), own = Kop(own.v + (amount.v - toDebt)), limit = limit)
    }
}

/** Проверка суммы погашения карты: долг и сумма в одной валюте. */
fun cardPayLimit(debt: Kop, amount: Kop): CardPayLimit {
    val after = CardMoney(debt = debt, own = Kop(0), limit = Kop(0)).payoff(amount)
    return CardPayLimit(debt, over = after.own.v > 0L, surplus = after.own)
}

/** Долг карты в валюте записи. null значит, что у одной из валют курса нет. */
fun cardDebtInCurrency(
    debt: Kop,
    cardCurrency: String,
    entryCurrency: String,
    rates: List<com.wolfpaw.consigliere.core.model.Rate>,
    on: Date,
): Kop? {
    val card = rateFor(rates, cardCurrency, on)
    val entry = rateFor(rates, entryCurrency, on)
    if (card.missing || entry.missing) return null
    return entry.minor(card.rub(debt.v))
}

/** Чем открыта часть месяца. */
enum class PartOpener { SALARY, ADVANCE }

/**
 * Часть месяца между выплатами и её деньги на жизнь.
 */
data class MonthPart(
    val start: Date,
    val end: Date,
    val allotted: Kop,
    val openedBy: PartOpener? = null,
) {
    val days: Int get() = (end.epochDay - start.epochDay + 1).toInt()
    fun contains(d: Date): Boolean = d >= start && d <= end

    /** Доступный лимит части. */
    val limit: Kop get() = Kop(allotted.v.coerceAtLeast(0L))
}

/** Доход месяца. */
data class Income(
    val date: Date,
    val title: String,
    val amount: Kop,
    val ref: String,
    val account: String? = null,
)

/** Обязательство месяца. */
data class Obligation(
    val date: Date,
    val title: String,
    val amount: Kop,
    val ref: String,
    val account: AccountId? = null,
)

/** Свои деньги, которые появились в этот день сверх дохода. */
data class OwnGain(val date: Date, val amount: Kop)

/** Перевод между своими счетами и то, что он делает с деньгами. */
data class TransferMove(
    val id: OpId,
    val date: Date,
    val from: AccountId,
    val to: AccountId,
    val creditedMinor: Kop,
    val debited: Kop,
    val credited: Kop,
    val free: Kop,
    val difference: Kop,
    val cross: Boolean = false,
    val toCard: Boolean = false,
) {
    fun balanceMove(account: AccountId): Kop = when {
        account == from -> Kop(-debited.v)
        account == to && !toCard -> credited
        else -> Kop(0)
    }
}

/** Месяц плана без старого движка. */
data class PlanMonth(
    val moneyStart: Kop,
    val remainder: Kop,
    val life: Kop,
    val capacity: Kop = life,
    val short: Boolean = capacity.v < 0L,
    val plannedSpend: Kop = Kop(0),
) {
    /** Деньги на конец месяца. */
    val moneyEnd: Kop get() = moneyStart + remainder + minOf(plannedSpend, life) - life

    /** Сколько не хватает при нулевой жизни. */
    val shortage: Kop get() = if (capacity.v < 0L) Kop(-capacity.v) else Kop(0)
}

/** Месяц плана: доходы, обязательства, остаток, жизнь и части месяца. */
data class MonthBudget(
    val ym: YearMonth,
    val income: List<Income>,
    val obligations: List<Obligation>,
    val plan: PlanMonth,
    val parts: List<MonthPart>,
    val capacityKop: Kop = plan.capacity,
    val transfers: List<TransferMove> = emptyList(),
    val ownGains: List<OwnGain> = emptyList(),
    val moneyDelta: Kop = Kop(0),
    val plannedSpends: List<Obligation> = emptyList(),
    val row: com.wolfpaw.consigliere.core.finance.FinanceMonthRow? = null,
) {
    val plannedSpendSum: Kop get() = Kop(plannedSpends.sumOf { it.amount.v })

    fun plannedSpendIn(part: MonthPart): Kop =
        Kop(plannedSpends.filter { part.contains(it.date) }.sumOf { it.amount.v })

    val incomeSum: Kop get() = Kop(income.sumOf { it.amount.v })
    val obligationSum: Kop get() = Kop(obligations.sumOf { it.amount.v })
    val remainder: Kop get() = plan.remainder

    val lifeLimit: Kop get() = if (parts.isEmpty()) plan.life else Kop(parts.sumOf { it.allotted.v })

    val mustPay: Kop get() = Kop(obligations.sumOf { if (isMustPayRef(it.ref)) it.amount.v else 0L })

    val transferDelta: Kop get() = Kop(transfers.sumOf { it.free.v })

    fun transferOn(d: Date): Kop = Kop(transfers.sumOf { if (it.date <= d) it.free.v else 0L })

    val capacity: Kop get() = capacityKop
    val level: Kop get() = plan.life
    val moneyStart: Kop get() = plan.moneyStart
    val moneyEnd: Kop get() = plan.moneyEnd
    val free: Kop get() = Kop(incomeSum.v - mustPay.v)
    val short: Boolean get() = plan.short
    val shortage: Kop get() = plan.shortage
    val outflow: Kop get() = Kop(obligationSum.v + level.v)
}

private fun isMustPayRef(ref: String): Boolean =
    ref.startsWith("bill:") || ref.startsWith("series:") || ref.startsWith("loan:") ||
        ref.startsWith("card:") || ref.startsWith("card-cash:") || ref.startsWith("cardmin:") ||
        ref.startsWith("cardpay:") || ref.startsWith("financecardpay:")

/** Отложенное месяца: сколько месяц прибавил к запасу или забрал из него. */
class SetAsideMonth(
    val ym: YearMonth,
    val income: Kop,
    val need: Kop,
    val extra: Kop,
    val setAside: Kop,
)

/** Отложенное месяца по числам плана. */
fun MonthBudget.setAside(): SetAsideMonth {
    val reserve = Kop(plan.moneyEnd.v - plan.moneyStart.v)
    val insideLife = minOf(plan.plannedSpend.v, plan.life.v)
    val need = Kop(outflow.v - insideLife)
    return SetAsideMonth(
        ym = ym,
        income = incomeSum,
        need = need,
        extra = Kop(reserve.v + need.v - incomeSum.v),
        setAside = reserve,
    )
}

/** Оценка одного счёта на дату. */
data class AccountEstimate(
    val account: AccountId,
    val name: String,
    val kind: Account.Kind,
    val balance: Kop,
    val debt: Kop,
    val net: Kop,
    val limit: Kop = Kop(0),
    val lastSeen: Date? = null,
    val unchecked: Boolean = false,
    val savings: Boolean = false,
    val currency: String = "RUB",
    val rub: Kop = net,
    val rubDebt: Kop = debt,
    val rubLimit: Kop = limit,
    val approx: Boolean = false,
    val rateMissing: Boolean = false,
) {
    val protectedMoney: Boolean get() = savings

    /** Доступно по картам в рублях: сколько банк даёт в долг. */
    val freeCredit: Kop
        get() = if (kind == Account.Kind.CREDIT_CARD) Kop((rubLimit.v - rubDebt.v).coerceAtLeast(0)) else Kop(0)
}

/** Предупреждение о конце льготы карты. */
data class CardGraceDue(
    val account: AccountId,
    val name: String,
    val date: Date,
    val amount: Kop,
    val daysLeft: Long,
)

/** Месяц, где свободные траты ниже минимального остатка на жизнь. */
data class BelowMinFree(val ym: YearMonth, val life: Kop, val min: Kop)

/** Платёж карты, который банк спишет автоматически и который ждёт согласия человека. */
data class CardMinConsent(
    val payment: FinanceCardPayment,
    val cardName: String,
    /** Имя счёта списания для человека, а не внутренний номер вроде vtb-card. */
    val sourceName: String? = null,
)

/** Сколько действительно можно потратить с сегодняшнего дня до ближайшего прихода. */
enum class SpendableHorizon { PAYDAY, INCOME, PERIOD_END }

/** Сколько действительно можно потратить с сегодняшнего дня до ближайшего прихода. */
data class Spendable(
    val today: Date,
    val until: Date,
    val horizon: SpendableHorizon,
    val own: Kop,
    val cards: Kop,
    val incomesBefore: Kop,
    val payments: Kop,
    val dayIncome: Kop = Kop(0),
    val dayPayments: Kop = Kop(0),
    val available: Kop,
    val planLeft: Kop,
    val budgetLeft: Kop,
    val amount: Kop,
    val shortfall: Kop,
    val borrow: Kop = Kop(0),
    val repayBy: Date? = null,
    val lifeNeed: Kop = Kop(0),
    val monthAvailable: Kop,
    val monthPlanLeft: Kop,
    val monthSafe: Kop,
    val freeOwn: Kop = Kop(0),
    val reserved: Kop = Kop(0),
    val reservedNames: List<String> = emptyList(),
    val shortAccounts: List<AccountShort> = emptyList(),
    val byCard: Kop = Kop(0),
) {
    val totalForPurchases: Kop get() = amount + byCard
    val isShort: Boolean get() = shortfall.v > 0L
    val isBorrowing: Boolean get() = borrow.v > 0L

    /** Главное число экрана: свои траты, а в исключении перехват с кредитки. */
    val headline: Kop get() = if (borrow.v > 0L) borrow else amount
}

/** Месяц глазами экрана «Деньги»: карточка, лента месяца по дням и деньги на счетах. */
class MoneyView(
    val ym: YearMonth,
    val today: Date,
    val month: MonthBudget,
    val ops: List<Op>,
    val flows: List<Flow>,
    val pending: List<Flow> = emptyList(),
    val estimates: List<AccountEstimate> = emptyList(),
    val freeMoney: Kop = Kop(0),
    val ownAccounts: List<Account>,
    val observations: List<com.wolfpaw.consigliere.core.model.Observation> = emptyList(),
    val transfers: List<TransferMove> = emptyList(),
    val shorts: List<AccountShort> = emptyList(),
    val reconcileMoves: List<ReconcileMove> = emptyList(),
    val finance: Boolean = false,
    val financeSpent: List<Kop> = emptyList(),
    val financeWorking: List<Kop> = emptyList(),
    val financeSigned: List<Kop> = emptyList(),
    val financeOnAccounts: Kop = Kop(0),
    val financeMinShortfall: Kop = Kop(0),
    val financeFirstGap: Kop = Kop(0),
    val financeAvailableNow: Kop = Kop(0),
    val financeAvailableLater: Kop = Kop(0),
    val financeFirstAvailableDate: Date? = null,
    val financeFirstAvailableAfterIncome: Boolean = false,
    val financeGuideShortfall: Kop = Kop(0),
    val financeAvailabilityKnown: Boolean = false,
    val journalSummary: String? = null,
    val journalClose: Kop? = null,
    val financeCreditChecked: Boolean = false,
    val financeCreditAvailable: com.wolfpaw.consigliere.core.finance.FinanceCreditAmount? = null,
    val financeCreditCards: List<FinanceCreditCardView> = emptyList(),
    val notYetPaid: List<Kop> = emptyList(),
) {
    val parts: List<MonthPart> get() = month.parts
    val isPast: Boolean get() = ym < today.ym
    val isFuture: Boolean get() = ym > today.ym

    /** Часть, внутри которой сегодня; для прошедшего месяца последняя, для будущего первая. */
    val partIndex: Int
        get() = when {
            isFuture -> 0
            isPast -> parts.lastIndex.coerceAtLeast(0)
            else -> parts.indexOfFirst { it.contains(today) }.coerceAtLeast(0)
        }

    fun closed(i: Int): Boolean = parts.getOrNull(i)?.end?.let { it < today } ?: false

    fun containsToday(i: Int): Boolean = parts.getOrNull(i)?.contains(today) ?: false

    fun recorded(i: Int): Kop {
        val part = parts.getOrNull(i) ?: return Kop(0)
        return partItemizedOn(part, ops, today, ownAccounts)
    }

    fun unknown(i: Int): Kop {
        val part = parts.getOrNull(i) ?: return Kop(0)
        return partUnknownOn(part, movesByDay, today)
    }

    fun plannedSpend(i: Int): Kop {
        val p = parts.getOrNull(i) ?: return Kop(0)
        return month.plannedSpends.filter { p.contains(it.date) }.sumOf { it.amount.v }.let { Kop(it) }
    }

    fun spent(i: Int): Kop {
        if (finance && i in financeSpent.indices) return financeSpent[i]
        val p = parts.getOrNull(i) ?: return Kop(0)
        return partSpentOn(p, ops, movesByDay, today, ownAccounts) + plannedSpend(i)
    }

    private val movesByDay: Map<Date, Kop> by lazy {
        reconcileMoves.associate { it.date to it.amount }
    }

    fun left(i: Int): Kop =
        if (finance && i in financeWorking.indices) financeWorking[i]
        else parts.getOrNull(i)?.let { Kop(it.limit.v - spent(i).v) } ?: Kop(0)

    fun partResult(i: Int): Kop =
        if (finance && i in financeSigned.indices) financeSigned[i] else left(i)

    fun result(i: Int): PeriodResult = when {
        closed(i) && partResult(i).v < 0L -> PeriodResult.OVERSHED
        closed(i) -> PeriodResult.ECONOMY
        else -> PeriodResult.LEFT
    }

    val monthLife: Kop
        get() = if (finance) month.level else month.lifeLimit

    /** Назначенные деньги уже заняты для расчёта остатка, но покупка ещё не состоялась. */
    fun paidInPeriod(i: Int): Kop = spent(i) - (notYetPaid.getOrNull(i) ?: Kop(0))
    val paidInMonth: Kop get() = Kop(parts.indices.sumOf { paidInPeriod(it).v })
    val spentMonth: Kop get() = Kop(parts.indices.sumOf { spent(it).v })

    val monthLeft: Kop get() = Kop(monthLife.v - spentMonth.v)

    val ownMoney: Kop
        get() = if (estimates.isNotEmpty()) {
            Kop(estimates.filter { !it.protectedMoney && !it.rateMissing }.sumOf { it.rub.v })
        } else {
            freeMoney
        }

    val unchecked: List<AccountEstimate> get() = estimates.filter { it.unchecked && !it.rateMissing }

    val freeCredit: Kop
        get() = if (estimates.isNotEmpty()) {
            Kop(estimates.sumOf { it.freeCredit.v })
        } else {
            Kop(ownAccounts.filter { it.kind == Account.Kind.CREDIT_CARD }.sumOf { it.free.v })
        }

    val savings: Kop get() = Kop(estimates.filter { it.protectedMoney }.sumOf { it.rub.v })

    val withoutRate: List<AccountEstimate> get() = estimates.filter { it.rateMissing }

    val creditDebt: Kop
        get() = if (estimates.isNotEmpty()) {
            Kop(estimates.sumOf { it.rubDebt.v })
        } else {
            Kop(ownAccounts.sumOf { it.debt.v })
        }

    val canPayNow: Kop get() = ownMoney + freeCredit

    val short: Boolean get() = month.short

    val levelGap: Kop get() = Kop((month.level.v - month.capacity.v).coerceAtLeast(0))

    val levelAboveCapacity: Boolean
        get() {
            if (short) return false
            val tolerance = maxOf(50_000L, month.level.v / 100)
            return levelGap.v > tolerance
        }

    val shortage: Kop get() = month.shortage

    // Снимок неизменяем. Не прогоняем все записи через фильтр на каждый день месяца.
    private val byFlowDay by lazy { flows.groupBy { it.date } }
    private val byOpDay by lazy { ops.groupBy { it.date } }
    private val checksByDay by lazy { reconcileMoves.groupBy { it.date } }

    fun flowsOn(d: Date): List<Flow> = byFlowDay[d].orEmpty()

    fun opsOn(d: Date): List<Op> = byOpDay[d].orEmpty()

    fun dayRows(d: Date): List<DayRow> = buildList {
        flowsOn(d).filter { it.kind == FlowKind.INCOME }.forEach { add(DayRow.Planned(it)) }
        flowsOn(d).filter { it.kind != FlowKind.INCOME }.forEach { add(DayRow.Planned(it)) }
        opsOn(d).forEach { add(DayRow.Recorded(it)) }
        checksByDay[d].orEmpty().forEach { add(DayRow.Reconciled(it.date, it.amount)) }
    }

    val days: List<Date>
        get() = (flows.map { it.date } + ops.map { it.date } + reconcileMoves.map { it.date } +
            listOfNotNull(today.takeIf { it.ym == ym }))
            .distinct()
            .sorted()

    fun opsIn(i: Int): List<Op> {
        val p = parts.getOrNull(i) ?: return emptyList()
        return ops.filter { it.date in p.start..p.end }
    }

    fun incomesIn(i: Int): List<Flow> {
        val p = parts.getOrNull(i) ?: return emptyList()
        return flows.filter { it.kind == FlowKind.INCOME && it.date in p.start..p.end }
    }

    fun nextIncome(): Flow? = flows.firstOrNull { it.kind == FlowKind.INCOME && it.date >= today }

    fun lastSeen(a: AccountId): Date? = observations.filter { it.account == a }.maxOfOrNull { it.date }
}

private fun partItemizedOn(part: MonthPart, ops: List<Op>, today: Date, accounts: List<Account>): Kop {
    var sum = 0L
    ops.forEach { op ->
        if (op.date < part.start || op.date > part.end || op.date > today) return@forEach
        when (op.kind) {
            OpKind.SPEND, OpKind.CARD_CASH, OpKind.FEE -> if (op.amount.v < 0L) {
                sum += if (accounts.isEmpty()) -op.amount.v else -op.rubEquivalent(accounts).v
            }
            else -> Unit
        }
    }
    return Kop(sum)
}

private fun partUnknownOn(part: MonthPart, moves: Map<Date, Kop>, today: Date): Kop {
    var sum = 0L
    moves.forEach { (d, amount) ->
        if (d >= part.start && d <= part.end && d <= today && amount.v < 0L) sum += -amount.v
    }
    return Kop(sum)
}

private fun partSpentOn(
    part: MonthPart,
    ops: List<Op>,
    moves: Map<Date, Kop>,
    today: Date,
    accounts: List<Account>,
): Kop = Kop(partItemizedOn(part, ops, today, accounts).v + partUnknownOn(part, moves, today).v)

/** Плановая строка из обязательства по ссылке: вид задаёт ключ. */
internal fun obligationFlow(o: Obligation): Flow {
    val kind = when {
        o.ref.startsWith("prepay:") || o.ref.startsWith("loanprepay:") -> FlowKind.PREPAY
        o.ref.startsWith("goal:") || o.ref.startsWith("cushion:") || o.ref.startsWith("savings:") ||
            o.ref.startsWith("remainder:") -> FlowKind.GOAL
        o.ref.startsWith("oneoff:") || o.ref.startsWith("financebuy:") ||
            o.ref.startsWith("series:") -> FlowKind.SPEND
        else -> FlowKind.PAYMENT
    }
    return Flow(o.date, kind, o.title, o.amount, o.ref, o.account?.v)
}

/** Переводы записей профиля по возрастанию даты. */
internal fun transferMovesOf(profile: Profile): List<TransferMove> {
    if (profile.ops.none { it.kind == OpKind.TRANSFER }) return emptyList()
    val byId = profile.accounts.associateBy { it.id }
    return profile.ops
        .filter { it.kind == OpKind.TRANSFER }
        .mapNotNull { op ->
            val target = op.to?.let { byId[it] } ?: return@mapNotNull null
            val source = byId[op.account] ?: return@mapNotNull null
            if (source.id == target.id) return@mapNotNull null
            val amount = Kop(kotlin.math.abs(op.amount.v))
            if (amount.v == 0L) return@mapNotNull null
            if (rateFor(profile.rates, source.currency, op.date).missing) return@mapNotNull null
            if (rateFor(profile.rates, target.currency, op.date).missing) return@mapNotNull null
            val cut = transferBreakdown(source, target, amount, profile.rates, op.date) ?: return@mapNotNull null
            val isCard = target.kind == Account.Kind.CREDIT_CARD
            val free = when {
                source.savings && !target.savings -> cut.rubCredited
                !source.savings && target.savings -> Kop(-cut.rubDebited.v)
                isCard -> Kop(-cut.rubDebited.v)
                else -> Kop(cut.rubCredited.v - cut.rubDebited.v)
            }
            TransferMove(
                id = op.id,
                date = op.date,
                from = source.id,
                to = target.id,
                creditedMinor = cut.credited,
                debited = cut.rubDebited,
                credited = cut.rubCredited,
                free = free,
                difference = cut.difference,
                cross = cut.cross,
                toCard = isCard,
            )
        }
        .sortedWith(compareBy({ it.date }, { it.id.v }))
}

/**
 * Переводы по расписанию за месяц с фактической суммой из снимка.
 *
 * У покрытия нехватки берётся [FinanceSeriesEntry.paid], а не сумма версии: движок мог не
 * перевести ничего или перевести меньше. Переводы без суммы в план не попадают.
 */
internal fun seriesTransferMoves(
    snapshot: FinanceSnapshot?,
    profile: Profile?,
    ym: YearMonth,
): List<TransferMove> {
    if (snapshot == null || profile == null) return emptyList()
    val accounts = profile.accounts.associateBy { it.id }
    return snapshot.seriesEntries
        .filter {
            it.kind == FinanceSeriesKind.TRANSFER && it.date.ym == ym && it.paid.v > 0L
        }
        .mapNotNull { entry ->
            val targetId = entry.to ?: return@mapNotNull null
            val source = accounts[entry.account] ?: return@mapNotNull null
            val target = accounts[targetId] ?: return@mapNotNull null
            if (source.id == target.id) return@mapNotNull null
            val cut = transferBreakdown(source, target, entry.paid, profile.rates, entry.date)
                ?: return@mapNotNull null
            val isCard = target.kind == Account.Kind.CREDIT_CARD
            val free = when {
                source.savings && !target.savings -> cut.rubCredited
                !source.savings && target.savings -> Kop(-cut.rubDebited.v)
                isCard -> Kop(-cut.rubDebited.v)
                else -> Kop(cut.rubCredited.v - cut.rubDebited.v)
            }
            TransferMove(
                id = OpId(entry.ref),
                date = entry.date,
                from = source.id,
                to = target.id,
                creditedMinor = cut.credited,
                debited = cut.rubDebited,
                credited = cut.rubCredited,
                free = free,
                difference = cut.difference,
                cross = cut.cross,
                toCard = isCard,
            )
        }
        .sortedWith(compareBy({ it.date }, { it.id.v }))
}

/** Строки ленты для переводов по расписанию, где движок действительно перевёл сумму. */
internal fun seriesTransferFlows(
    profile: Profile?,
    snapshot: FinanceSnapshot?,
    ym: YearMonth,
): List<Flow> {
    if (snapshot == null || profile == null) return emptyList()
    val accounts = profile.accounts.associateBy { it.id }
    return snapshot.seriesEntries
        .filter {
            it.kind == FinanceSeriesKind.TRANSFER && it.date.ym == ym && it.paid.v > 0L && it.to != null
        }
        .map { entry ->
            val toName = accounts[entry.to]?.name ?: entry.to?.v.orEmpty()
            Flow(
                date = entry.date,
                kind = FlowKind.TRANSFER,
                title = "Перевод на «" + toName + "»",
                amount = entry.paid,
                ref = entry.ref,
                account = entry.account.v,
            )
        }
}

/** Счёт строки календаря по ссылке, если его можно назвать из профиля. */
internal fun entryAccount(profile: Profile, ref: String): AccountId? {
    val parts = ref.split(':')
    val head = parts.firstOrNull().orEmpty()
    val id = parts.getOrNull(1).orEmpty()
    return when {
        head == "bill" -> profile.bills.firstOrNull { it.id.v == id }?.account
        head == "loan" || head == "loanprepay" || head == "prepay" ->
            profile.loans.firstOrNull { it.id.v == id }?.account
        head == "salary" || head == "advance" || head == "bonus" || head == "vacation" || head == "sick" ->
            profile.jobs.firstOrNull { it.id.v == id }?.account
        head == "oneoff" || head == "financecardpay" || head == "financebuy" -> {
            val raw = if (head == "oneoff" && id == "op") parts.getOrNull(2).orEmpty() else id
            if (head == "oneoff" && id == "op") {
                profile.ops.firstOrNull { it.id.v == raw }?.account
            } else {
                profile.oneOffs.firstOrNull { it.id.v == raw }?.account
            }
        }
        head == "series" -> profile.seriesVersions.firstOrNull { it.seriesId.v == id }?.accountId
        head == "income" -> profile.incomes.firstOrNull { it.id.v == id }?.account
        head == "pension" -> profile.pensions.firstOrNull { it.id.v == id }?.account
        head == "goal" -> profile.goals.firstOrNull { it.id.v == id }?.account
        head == "cardmin" || head == "financecheck" || head == "remainder" || head == "savings" ||
            head == "cushion" -> null
        else -> null
    }
}

/** Заголовок строки календаря, если генератор не дал своего. */
internal fun entryTitle(profile: Profile, ref: String, stored: String): String {
    if (stored.isNotBlank()) return stored
    val parts = ref.split(':')
    val head = parts.firstOrNull().orEmpty()
    val id = parts.getOrNull(1).orEmpty()
    return when (head) {
        "bill" -> profile.bills.firstOrNull { it.id.v == id }?.name ?: "Платёж"
        "loan" -> profile.loans.firstOrNull { it.id.v == id }?.name?.let { "Платёж: $it" } ?: "Платёж по кредиту"
        "loanprepay", "prepay" -> profile.loans.firstOrNull { it.id.v == id }?.name?.let { "Досрочка: $it" } ?: "Досрочка"
        "salary" -> "Зарплата"
        "advance" -> "Аванс"
        "bonus" -> "Премия"
        "vacation" -> "Отпускные"
        "sick" -> "Больничный"
        "income" -> profile.incomes.firstOrNull { it.id.v == id }?.name ?: "Доход"
        "pension" -> "Пенсия"
        "tax" -> "Налог"
        "withhold" -> "Удержание"
        "goal" -> profile.goals.firstOrNull { it.id.v == id }?.name?.let { "Цель: $it" } ?: "Цель"
        "financebuy" -> profile.oneOffs.firstOrNull { it.id.v == id }?.title?.ifBlank { "Крупная трата" } ?: "Крупная трата"
        "oneoff" -> {
            if (id == "op") {
                profile.ops.firstOrNull { it.id.v == parts.getOrNull(2).orEmpty() }?.note?.ifBlank { "Трата" } ?: "Трата"
            } else {
                profile.oneOffs.firstOrNull { it.id.v == id }?.title?.ifBlank { "Разовое списание" } ?: "Разовое списание"
            }
        }
        "series" -> "Повтор"
        "cardmin" -> "Минимальный платёж карты"
        "financecardpay" -> "Погашение карты"
        "cashback" -> "Кэшбэк"
        "interest" -> "Проценты"
        "deduction" -> "Вычет"
        "remainder", "savings" -> "Накопления"
        "cushion" -> "Подушка"
        "financecheck" -> "Разница сверки"
        else -> "Платёж"
    }
}

private fun entryFlow(profile: Profile, date: Date, amount: Kop, ref: String, storedTitle: String): Flow {
    val magnitude = Kop(kotlin.math.abs(amount.v))
    val kind = if (amount.v > 0L) {
        FlowKind.INCOME
    } else {
        obligationFlow(
            Obligation(date, entryTitle(profile, ref, storedTitle), magnitude, ref, entryAccount(profile, ref)),
        ).kind
    }
    return Flow(
        date = date,
        kind = kind,
        title = entryTitle(profile, ref, storedTitle),
        amount = magnitude,
        ref = ref,
        account = entryAccount(profile, ref)?.v,
    )
}

/** Факт профиля покрывает строку календаря: проверка по ключу и дате. */
private fun factCovers(profile: Profile, ref: String, date: Date): Boolean {
    if (profile.facts.isEmpty()) return false
    val monthSuffix = Regex(""":\d{4}-\d{2}$""")
    fun normalized(raw: String, factDate: Date): String = when {
        raw.startsWith("oneoff:op:") -> raw
        raw.startsWith("oneoff:") -> {
            val id = raw.removePrefix("oneoff:")
            val kind = profile.oneOffs.firstOrNull { it.id.v == id }?.kind
            when (kind) {
                com.wolfpaw.consigliere.core.model.OneOffKind.SPEND -> "financebuy:$id"
                com.wolfpaw.consigliere.core.model.OneOffKind.CARD_PAY -> "financecardpay:$id"
                else -> "oneoff:$id"
            }
        }
        (raw.startsWith("bill:") || raw.startsWith("loan:")) && !monthSuffix.containsMatchIn(raw) ->
            raw + ":" + factDate.ym
        raw.startsWith("prepay:") -> "loanprepay:" + raw.removePrefix("prepay:") + ":" + factDate.ym
        (raw.startsWith("income:") || raw.startsWith("pension:")) && !monthSuffix.containsMatchIn(raw) ->
            raw + ":" + factDate.ym
        else -> raw
    }
    return profile.facts.any { fact ->
        val key = normalized(fact.ref, fact.date)
        (key == ref || ref.startsWith(key + ":")) &&
            (fact.date == date || fact.movedTo == date ||
                (fact.movedTo != null && fact.movedTo == date))
    }
}


/** Строка календаря, которую человек может подтвердить фактом: остальные идут по плану сами. */
private fun pendingFactRef(ref: String): Boolean =
    ref.startsWith("bill:") || ref.startsWith("series:") || ref.startsWith("loan:") ||
        ref.startsWith("loanprepay:") || ref.startsWith("prepay:") ||
        ref.startsWith("advance:") || ref.startsWith("salary:") || ref.startsWith("bonus:") ||
        ref.startsWith("vacation:") || ref.startsWith("sick:") || ref.startsWith("income:") ||
        ref.startsWith("pension:") || ref.startsWith("tax:") || ref.startsWith("oneoff:") ||
        ref.startsWith("financebuy:")

private fun pendingFlowsOf(snapshot: FinanceSnapshot, profile: Profile, today: Date): List<Flow> {
    if (today.ym != snapshot.asOf.ym && today != snapshot.asOf) return emptyList()
    return snapshot.calendar.on(today)
        .filter { (it.isIncome || it.isPayment) && !it.ref.startsWith("oneoff:op:") && pendingFactRef(it.ref) }
        .filter { !factCovers(profile, it.ref, it.date) }
        .map { entryFlow(profile, it.date, it.amount, it.ref, it.title) }
        .sortedWith(compareBy({ if (it.kind == FlowKind.INCOME) 0 else 1 }, { it.date }, { it.ref }))
}

private fun partOpener(opener: FinancePartOpener?): PartOpener? = when (opener) {
    FinancePartOpener.SALARY -> PartOpener.SALARY
    FinancePartOpener.ADVANCE -> PartOpener.ADVANCE
    null -> null
}

private fun monthBudgetOf(month: FinanceMonth, snapshot: FinanceSnapshot, profile: Profile): MonthBudget {
    val entries = snapshot.calendar.ofMonth(month.ym)
    val incomes = entries.filter { it.isIncome }.map { entry ->
        Income(entry.date, entryTitle(profile, entry.ref, entry.title), entry.amount, entry.ref, entryAccount(profile, entry.ref)?.v)
    }
    val obligations = entries.filter { it.isPayment }.map { entry ->
        Obligation(entry.date, entryTitle(profile, entry.ref, entry.title), Kop(-entry.amount.v), entry.ref, entryAccount(profile, entry.ref))
    }
    val parts = month.parts.map { p: FinancePart ->
        MonthPart(p.start, p.end, p.allotted, partOpener(p.opener))
    }
    val row = month.row
    val x = row.opening.v + row.income.v + row.otherCash.v - row.payments.v
    val short = row.cap.v == 0L && x < 0L
    val capacity = if (short) Kop(x) else row.cap
    val planned = month.plannedSpends.map { s ->
        Obligation(s.date, s.title.ifBlank { "Крупная трата" }, s.amount, "oneoff:" + s.id)
    }
    val transfers = transferMovesOf(profile).filter { it.date.ym == month.ym } +
        seriesTransferMoves(snapshot, profile, month.ym)
    val plan = PlanMonth(
        moneyStart = row.opening,
        remainder = Kop(row.closing.v - row.opening.v + row.cap.v),
        life = row.cap,
        capacity = capacity,
        short = short,
        plannedSpend = Kop(0),
    )
    return MonthBudget(
        ym = month.ym,
        income = incomes,
        obligations = obligations,
        plan = plan,
        parts = parts,
        capacityKop = capacity,
        transfers = transfers,
        ownGains = emptyList(),
        moneyDelta = row.correction,
        row = row,
        plannedSpends = planned,
    )
}

/** Месяцы снимка в модели экрана. У blocked-снимка список пуст. */
internal fun monthBudgetsOf(snapshot: FinanceSnapshot?, profile: Profile?): List<MonthBudget> {
    if (snapshot == null || profile == null || snapshot.blocked) return emptyList()
    return snapshot.months.map { monthBudgetOf(it, snapshot, profile) }
}

/** Оценки счетов по снимку и профилю на дату [on]. */
internal fun accountEstimatesOn(snapshot: FinanceSnapshot?, profile: Profile, on: Date): List<AccountEstimate> {
    val cardById = snapshot?.cards?.associateBy { it.id }.orEmpty()
    val accById = snapshot?.accounts?.associateBy { it.id }.orEmpty()
    val live = snapshot != null && !snapshot.blocked && on == snapshot.asOf
    return profile.accountsInDisplayOrder().map { acc ->
        val lastObs = profile.observations
            .filter { it.account == acc.id && it.date <= on }
            .maxWithOrNull(observationOrder)
        val card = cardById[acc.id]
        val isCard = acc.kind == Account.Kind.CREDIT_CARD
        val own: Kop
        val debt: Kop
        val limit: Kop
        if (live && card != null) {
            own = card.own
            debt = card.debt
            limit = card.limit
        } else if (live && accById[acc.id] != null) {
            own = accById.getValue(acc.id).own
            debt = if (isCard) lastObs?.debt ?: acc.debt else Kop(0)
            limit = if (isCard) acc.limitOn(on) else Kop(0)
        } else {
            own = lastObs?.balance ?: acc.balance
            debt = if (isCard) lastObs?.debt ?: acc.debt else Kop(0)
            limit = if (isCard) acc.limitOn(on) else Kop(0)
        }
        val currency = acc.currencyOn(on)
        val fx = rateFor(profile.rates, currency, on)
        val rub = if (fx.missing) Kop(0) else fx.rub(own.v)
        val rubDebt = if (fx.missing) Kop(0) else fx.rub(debt.v)
        val rubLimit = if (fx.missing) Kop(0) else fx.rub(limit.v)
        AccountEstimate(
            account = acc.id,
            name = acc.name,
            kind = acc.kind,
            balance = own,
            debt = debt,
            net = own,
            limit = limit,
            lastSeen = lastObs?.date,
            unchecked = lastObs == null,
            savings = acc.savingsOn(on),
            currency = fx.currency,
            rub = rub,
            rubDebt = rubDebt,
            rubLimit = rubLimit,
            approx = fx.approx,
            rateMissing = fx.missing,
        )
    }
}

private fun shiftedYmOf(base: YearMonth, shift: Int): YearMonth {
    var ym = base
    repeat(kotlin.math.abs(shift)) { ym = if (shift > 0) ym.next() else ym.prev() }
    return ym
}

/** Месяц, который показывает экран при сдвиге [shift] от месяца даты расчёта. */
internal fun shiftedMonthOf(snapshot: FinanceSnapshot?, asOf: Date, shift: Int): YearMonth =
    shiftedYmOf(snapshot?.months?.firstOrNull()?.ym ?: asOf.ym, shift)

/** Есть ли в снимке месяц раньше [ym]. */
internal fun hasPrevMonth(snapshot: FinanceSnapshot?, ym: YearMonth): Boolean =
    snapshot?.months?.any { it.ym < ym } == true

/** Есть ли в снимке месяц позже [ym]. */
internal fun hasNextMonth(snapshot: FinanceSnapshot?, ym: YearMonth): Boolean =
    snapshot?.months?.any { it.ym > ym } == true

/** Месяц глазами экрана по снимку. null у blocked-снимка и для месяца вне окна. */
internal fun moneyViewOf(
    snapshot: FinanceSnapshot?,
    profile: Profile?,
    asOf: Date,
    ym: YearMonth? = null,
): MoneyView? {
    if (snapshot == null || profile == null || snapshot.blocked) return null
    val month = snapshot.months.firstOrNull { it.ym == (ym ?: asOf.ym) } ?: return null
    val budget = monthBudgetOf(month, snapshot, profile)
    val entries = snapshot.calendar.ofMonth(month.ym)
    val pendingToday = pendingFlowsOf(snapshot, profile, asOf)
    val pendingKeys = if (month.ym == asOf.ym) pendingToday.mapTo(HashSet()) { it.ref to it.date } else emptySet()
    val flows = (entries
        .filter { (it.isIncome || it.isPayment) }
        // Записанная заранее трата уже показана строкой записи с категорией; её строка
        // календаря нужна бюджету месяца, но второй строкой с подписью «разово» в ленте не идёт.
        .filter { !it.ref.startsWith("oneoff:op:") }
        .filter { (it.ref to it.date) !in pendingKeys }
        .map { entryFlow(profile, it.date, it.amount, it.ref, it.title) } +
        seriesTransferFlows(profile, snapshot, month.ym))
        .sortedBy { it.date }
    val ops = profile.ops.filter { it.date.ym == month.ym }.sortedBy { it.date }
    val observations = profile.observations
    val reconcileMoves = snapshot.checks
        .filter { it.date.ym == month.ym }
        .map { ReconcileMove(it.date, it.diff) }
        .sortedBy { it.date }
    val estimates = accountEstimatesOn(snapshot, profile, asOf)
    val transfers = transferMovesOf(profile).filter { it.date.ym == month.ym } +
        seriesTransferMoves(snapshot, profile, month.ym)
    val shorts = accountShortsOf(snapshot, profile, asOf)
    val pending = pendingToday
    val parts = budget.parts
    val working = month.parts.map { it.working }
    val spentList = month.parts.map { Kop(it.spent.v + it.purchase.v) }
    val workingList = month.parts.map { it.working.working }
    val signedList = month.parts.map { it.working.signed }
    val avail = snapshot.availability
    val current = month.ym == snapshot.asOf.ym || month.ym == asOf.ym
    val allowances = if (current) snapshot.cardAllowances() else emptyMap()
    val creditCards = if (current) snapshot.cards.map { card ->
        FinanceCreditCardView(
            account = card.id,
            name = card.name,
            available = com.wolfpaw.consigliere.core.finance.FinanceCreditAmount(amount = card.available),
            minimumRemaining = com.wolfpaw.consigliere.core.finance.FinanceCreditAmount(amount = Kop(0)),
            minimumPayment = card.minimum,
            graceShortfall = card.graceShortfall,
            interception = null,
            budget = card.budget,
            forPurchases = allowances[card.id] ?: Kop(0),
        )
    } else emptyList()
    val creditAvailable = if (current) {
        if (creditCards.isEmpty()) {
            com.wolfpaw.consigliere.core.finance.FinanceCreditAmount(amount = Kop(0))
        } else {
            com.wolfpaw.consigliere.core.finance.FinanceCreditAmount(
                amount = Kop(snapshot.cards.sumOf { it.available.v }),
            )
        }
    } else null
    val freeMoney = Kop(estimates.filter { !it.protectedMoney && !it.rateMissing }.sumOf { it.rub.v })
    return MoneyView(
        ym = month.ym,
        today = asOf,
        month = budget,
        ops = ops,
        flows = flows,
        pending = if (month.ym == asOf.ym) pending else emptyList(),
        estimates = estimates,
        freeMoney = freeMoney,
        ownAccounts = profile.accounts,
        observations = observations,
        transfers = transfers,
        shorts = shorts,
        reconcileMoves = reconcileMoves,
        finance = true,
        financeSpent = spentList,
        financeWorking = workingList,
        financeSigned = signedList,
        financeOnAccounts = month.working.onAccounts,
        financeMinShortfall = month.working.minShortfall,
        financeFirstGap = month.row.firstGap,
        financeAvailableNow = if (current) avail?.availableNow ?: Kop(0) else Kop(0),
        financeAvailableLater = if (current) avail?.availableLater ?: Kop(0) else Kop(0),
        financeFirstAvailableDate = if (current) avail?.firstAvailableDate else null,
        financeFirstAvailableAfterIncome = if (current) avail?.firstAvailableAfterIncome ?: false else false,
        financeGuideShortfall = if (current) avail?.guideShortfall ?: Kop(0) else Kop(0),
        financeAvailabilityKnown = current && avail != null,
        journalClose = month.row.closing,
        journalSummary = if (current) buildString {
            val row = month.row
            if (snapshot.priorEstimate.v > 0L) {
                append("До сверки учтены расчётные траты прошлых месяцев " + rubAmount(snapshot.priorEstimate) + ". ")
            }
            append("На начало " + rubAmount(row.opening) + ", доход " + rubAmount(row.income))
            if (row.correction.v != 0L) append(", сверка " + rubAmount(row.correction))
            if (row.savingsTransfer.v > 0L) append(", из накоплений " + rubAmount(row.savingsTransfer))
            if (row.savingsTransfer.v < 0L) append(", в накопления " + rubAmount(-row.savingsTransfer))
            if (row.borrowed.v > 0L) append(", получено в долг " + rubAmount(row.borrowed))
            append(", платежи " + rubAmount(row.payments) + ", со своих на жизнь " + rubAmount(row.cashForLife))
            if (row.financed.v > 0L) append(". В бюджет уже входят покупки в долг на " + rubAmount(row.financed))
            append(". На конец месяца " + rubAmount(row.closing) + ".")
            snapshot.months.getOrNull(1)?.let { next ->
                append(" " + monthTitle(next.ym.m).replaceFirstChar { it.uppercase() } + " начнётся с " + rubAmount(next.row.opening) + ".")
            }
        } else null,
        financeCreditChecked = current,
        financeCreditAvailable = creditAvailable,
        financeCreditCards = creditCards,
        notYetPaid = month.parts.map { part ->
            Kop(month.plannedSpends.filter { spend ->
                spend.date in part.start..part.end &&
                    (spend.date > asOf || (spend.date == asOf && spend.id.startsWith("cardplan:")))
            }.sumOf { it.amount.v })
        },
    )
}

/** Нехватка на счетах впереди по снимку и профилю. */
internal fun accountShortsOf(snapshot: FinanceSnapshot?, profile: Profile?, asOf: Date): List<AccountShort> {
    if (snapshot == null || profile == null || snapshot.blocked) return emptyList()
    val checked = profile.accounts.filter {
        it.currency == Currencies.rub.code && !it.savings && it.kind != Account.Kind.CREDIT_CARD
    }
    if (checked.isEmpty()) return emptyList()
    val estimates = accountEstimatesOn(snapshot, profile, asOf).associateBy { it.account }
    val start = checked.associate { it.id to (estimates[it.id]?.rub ?: it.balance) }
    val until = asOf.ym.next().next().last
    // Остаток счёта уже включает календарь сегодняшнего дня.
    val moves = ArrayList<Pair<AccountId, Triple<Date, String, Kop>>>()
    for (entry in snapshot.calendar.entries) {
        if (entry.amount.v == 0L) continue
        if (entry.date <= asOf || entry.date > until) continue
        val account = entryAccount(profile, entry.ref) ?: continue
        if (checked.none { it.id == account }) continue
        moves += account to Triple(entry.date, entryTitle(profile, entry.ref, entry.title), entry.amount)
    }
    val events = moves
        .filter { it.second.first >= asOf && it.second.first <= until }
        .sortedWith(compareBy({ it.second.first }, { it.second.third.v }, { it.second.second }))
    val lowest = HashMap<AccountId, Long>()
    start.forEach { (id, k) -> lowest[id] = k.v }
    val found = ArrayList<AccountShort>()
    checked.forEach { account ->
        val own = events.filter { it.first == account.id }
        var balance = start.getValue(account.id).v
        var low = balance
        var shortDate: Date? = null
        var missing = 0L
        val steps = ArrayList<ShortStep>()
        own.forEach { event ->
            val (date, title, amount) = event.second
            balance += amount.v
            if (balance < low) low = balance
            if (shortDate != null && date != shortDate) return@forEach
            steps += ShortStep(date, title, amount)
            if (amount.v < 0L && balance < 0L) {
                if (shortDate == null) shortDate = date
                if (-balance > missing) missing = -balance
            }
        }
        lowest[account.id] = low
        val day = shortDate ?: return@forEach
        found += AccountShort(
            account = account.id,
            name = account.name,
            date = day,
            missing = Kop(missing),
            start = start.getValue(account.id),
            steps = steps,
        )
    }
    return found.sortedWith(compareBy({ it.date }, { it.name })).map { short ->
        val best = checked
            .asSequence()
            .filter { it.id != short.account }
            .map { it to (lowest[it.id] ?: 0L) }
            .maxByOrNull { (_, spare) -> spare }
        val enough = best?.takeIf { (_, spare) -> spare >= short.missing.v }
        short.copy(
            from = enough?.first?.id,
            fromName = enough?.first?.name,
            fromSpare = Kop(maxOf(0L, best?.second ?: 0L)),
        )
    }
}

/** Счета, на которые приход или перевод приносят деньги в окне проверки. */
internal fun fundedAccountsOf(snapshot: FinanceSnapshot?, profile: Profile?, asOf: Date): Set<AccountId> {
    if (snapshot == null || profile == null || snapshot.blocked) return emptySet()
    val endYm = asOf.ym.next().next()
    val end = endYm.last
    val income = snapshot.calendar.entries
        .filter { it.isIncome && it.date >= asOf && it.date <= end }
        .mapNotNull { entryAccount(profile, it.ref) }
        .toSet()
    val transfers = transferMovesOf(profile)
        .filter { it.date >= asOf && it.date <= end && it.credited.v > 0L }
        .map { it.to }
    return income + transfers
}

/** Платежи месяца по счетам. */
internal fun monthPaymentsByAccount(snapshot: FinanceSnapshot?, profile: Profile?, ym: YearMonth): Map<AccountId, Kop> {
    if (snapshot == null || profile == null || snapshot.blocked) return emptyMap()
    val out = LinkedHashMap<AccountId, Long>()
    for (entry in snapshot.calendar.ofMonth(ym)) {
        if (!entry.isPayment) continue
        val account = entryAccount(profile, entry.ref) ?: continue
        out[account] = (out[account] ?: 0L) - entry.amount.v
    }
    return out.mapValues { Kop(it.value) }
}

/** Свободные деньги месяца, ниже минимального остатка на жизнь. */
internal fun belowMinFreeOf(snapshot: FinanceSnapshot?, profile: Profile?): List<BelowMinFree> {
    if (snapshot == null || profile == null || snapshot.blocked) return emptyList()
    val norm = snapshot.months.take(12)
    return norm.mapNotNull { month ->
        val min = profile.minFreeOn(month.ym) ?: return@mapNotNull null
        if (min.v > 0L && month.row.cap.v < min.v) BelowMinFree(month.ym, month.row.cap, min) else null
    }
}

/** Сроки льготы карт из снимка. */
internal fun cardGraceDueOf(snapshot: FinanceSnapshot?): List<CardGraceDue> {
    if (snapshot == null || snapshot.blocked) return emptyList()
    return snapshot.cardGraceDue.map { CardGraceDue(it.id, it.name, it.date, it.amount, it.daysLeft) }
}

/**
 * Платежи карт, ждущие согласия на автоматический минимальный платёж в этом месяце: по одному
 * ближайшему на карту, а не все двадцать четыре месяца вперёд. Факт по платежу (оплачено или
 * отменено) снимает вопрос: деньги уже решены человеком.
 */
internal fun cardMinConsentsFor(
    snapshot: FinanceSnapshot?,
    profile: Profile?,
    asOf: Date,
    ym: YearMonth,
): List<CardMinConsent> {
    if (snapshot == null || snapshot.blocked) return emptyList()
    val accounts = profile?.accounts.orEmpty()
    return snapshot.cardPayments
        .filter {
            it.automatic && it.needsConsent && it.date >= asOf && it.date.ym == ym &&
                !cardPaymentCovered(profile, it)
        }
        .groupBy { it.cardId }
        .values
        .mapNotNull { list -> list.minByOrNull { it.date } }
        .sortedBy { it.date }
        .map { payment ->
            CardMinConsent(
                payment = payment,
                cardName = accounts.firstOrNull { it.id == payment.cardId }?.name ?: payment.cardId.v,
                sourceName = payment.source?.let { id -> accounts.firstOrNull { it.id == id }?.name },
            )
        }
}

/** По этому платежу карты уже записан факт: человек отметил «оплатил» или отменил месяц. */
internal fun cardPaymentCovered(profile: Profile?, payment: FinanceCardPayment): Boolean =
    profile != null && factCovers(profile, payment.ref, payment.date)

/** Деньги карты на дату по снимку: сегодня точное состояние, другой день по графику месяца. */
internal fun cardMoneyOn(snapshot: FinanceSnapshot?, profile: Profile?, account: Account, day: Date): CardMoney? {
    if (snapshot == null || profile == null || snapshot.blocked) return null
    val card = snapshot.cards.firstOrNull { it.id == account.id } ?: return null
    val rate = rateFor(profile.rates, account.currencyOn(day), day)
    if (rate.missing) return null
    if (day == snapshot.asOf) {
        return CardMoney(debt = card.debt, own = card.own, limit = card.limit).netted()
    }
    val row = snapshot.cardSchedule
        .filter { it.cardId == account.id && it.ym <= day.ym }
        .maxByOrNull { it.ym }
        ?: return null
    return CardMoney(debt = row.closing, own = row.own, limit = card.limit).netted()
}

/** Долг карты на дату по снимку. null значит, что снимок этого не знает. */
internal fun cardDebtOn(snapshot: FinanceSnapshot?, profile: Profile?, account: Account, day: Date): Kop? =
    cardMoneyOn(snapshot, profile, account, day)?.debt

/** Сколько стоит закрыть карту в день [day] по снимку. null значит, что число не выдумывается. */
internal fun cardFullPayOn(snapshot: FinanceSnapshot?, profile: Profile?, account: Account, day: Date): Kop? {
    if (snapshot == null || profile == null || snapshot.blocked) return null
    val card = snapshot.cards.firstOrNull { it.id == account.id } ?: return null
    if (day == snapshot.asOf) return card.debt
    val row = snapshot.cardSchedule
        .filter { it.cardId == account.id && it.ym <= day.ym }
        .maxByOrNull { it.ym }
    return row?.closing ?: card.debt
}

/** Сумма закрытия кредита на дату по снимку. null значит, что снимок этого не знает. */
internal fun closeSumOn(snapshot: FinanceSnapshot?, loanId: com.wolfpaw.consigliere.core.model.LoanId, day: Date): Kop? {
    if (snapshot == null || snapshot.blocked) return null
    val loan = snapshot.loans.firstOrNull { it.id == loanId } ?: return null
    if (day == snapshot.asOf) return loan.balanceOn
    val row = snapshot.loanSchedule
        .filter { it.loanId == loanId && it.ym <= day.ym }
        .maxByOrNull { it.ym }
    return row?.closing ?: loan.balanceOn
}

/** Подбор суммы на цели, при которой жизнь месяца [ym] закрывается уровнем [level]. */
internal fun goalCutToClose(ym: YearMonth, level: Kop, profile: Profile, asOf: Date): Kop {
    val monthly = profile.goalMonthly.v
    if (monthly <= 0L) return Kop(0)
    fun capacity(cut: Kop): Long {
        val test = profile.withGoalCut(ym, cut)
        val snap = FinanceEngine(FinanceWindow(months = 13, span = 12)).calculate(test, asOf)
        return snap.months.firstOrNull { it.ym == ym }?.row?.cap?.v ?: 0L
    }
    val start = capacity(Kop(0))
    val need = level.v - start
    if (need <= 0L) return Kop(0)
    val first = minOf(monthly, need)
    if (capacity(Kop(first)) >= level.v) return Kop(first)
    val gain = (capacity(Kop(first)) - start).coerceAtLeast(1L)
    val estimate = divRound(divRound(need * first, gain) * 11L, 10L)
    val cut = estimate.coerceIn(0L, monthly)
    if (capacity(Kop(cut)) >= level.v) return Kop(cut)
    return Kop(monthly)
}

/** Кредиты профиля: сумма закрытия на дату по снимку или ноль, если снимок blocked. */
internal fun cardNames(profile: Profile?): Map<String, String> =
    profile?.accounts.orEmpty().associate { it.id.v to it.name }

/** Минимум своих денег до следующей выплаты. Сегодняшний календарь уже проведён.
 * В следующий день банк может списать платёж до поступления зарплаты.
 */
private fun cashFloor(s: FinanceSnapshot, day: Date, until: Date, opening: Long): Long {
    var cash = opening
    var low = cash
    val days = s.calendar.entries.filter { it.date > day && it.date <= until && !it.ref.startsWith("financecheck:") }
        .groupBy { it.date }.entries.sortedBy { it.key }
    for ((_, events) in days) {
        cash += events.filter { it.amount.v < 0L }.sumOf { it.amount.v }
        low = minOf(low, cash)
        cash += events.filter { it.amount.v > 0L }.sumOf { it.amount.v }
    }
    return low
}

internal fun spendableToday(s: FinanceSnapshot): Kop {
    val today = s.asOf
    val month = s.months.firstOrNull() ?: return Kop(0)
    val part = month.parts.firstOrNull { today >= it.start && today <= it.end } ?: return Kop(0)
    val own = s.availability?.onAccounts?.v ?: return Kop(0)
    val until = com.wolfpaw.consigliere.ui.wizard.spendableUntil(s, month, today)
    return Kop(minOf(part.working.working.v, month.row.left.v, cashFloor(s, today, until, own)).coerceAtLeast(0L))
}

/** Доступность и свои деньги по снимку на дату [day]. */
internal fun spendableOn(snapshot: FinanceSnapshot?, profile: Profile?, day: Date): Spendable? {
    if (snapshot == null || profile == null || snapshot.blocked) return null
    val view = moneyViewOf(snapshot, profile, snapshot.asOf, day.ym) ?: return null
    val today = day
    val own = snapshot.availability?.onAccounts ?: view.ownMoney
    val cards = view.freeCredit
    val entries = snapshot.calendar.entries.filter { (it.isIncome || it.isPayment) }
    val futurePositive = entries.filter { it.isIncome && it.date > today }
    val payday = futurePositive
        .filter { it.ref.startsWith("salary:") || it.ref.startsWith("advance:") }
        .minOfOrNull { it.date }
    val anyIncome = futurePositive.minOfOrNull { it.date }
    val selected = view.parts.indexOfFirst { it.contains(day) }.takeIf { it >= 0 } ?: view.partIndex
    val part = view.parts.getOrNull(selected)
    val partEnd = part?.end ?: today.ym.last
    val until = payday ?: anyIncome ?: partEnd
    val horizon = when (until) {
        payday -> SpendableHorizon.PAYDAY
        anyIncome -> SpendableHorizon.INCOME
        else -> SpendableHorizon.PERIOD_END
    }
    val strictlyBefore: (Date) -> Boolean = if (horizon == SpendableHorizon.PERIOD_END) {
        { d -> d > today && d <= until }
    } else {
        { d -> d > today && d < until }
    }
    fun positives(range: (Date) -> Boolean): Long =
        entries.filter { it.isIncome && range(it.date) }.sumOf { it.amount.v }
    fun negatives(range: (Date) -> Boolean): Long =
        entries.filter { it.isPayment && range(it.date) }.sumOf { -it.amount.v }
    val dayIncome = if (horizon == SpendableHorizon.PERIOD_END) Kop(0) else Kop(positives { it == until })
    val dayPayments = if (horizon == SpendableHorizon.PERIOD_END) Kop(0) else Kop(negatives { it == until })
    val incomes = positives(strictlyBefore)
    val payments = negatives(strictlyBefore) + dayPayments.v
    val projected = if (day > snapshot.asOf) {
        val points = snapshot.availability?.points.orEmpty()
        val point = points.firstOrNull { it.date == day }
        if (point == null) own else point.reserve + point.guideShare
    } else own
    val beforeTarget = cashFloor(snapshot, today, until, projected.v)
    val freeOwn = projected
    val available = Kop(beforeTarget)
    val monthEnd = today.ym.last
    val monthIncomes = positives { it > today && it <= monthEnd }
    val monthObligations = negatives { it > today && it <= monthEnd }
    val monthAvailable = Kop(projected.v + monthIncomes - monthObligations)
    val monthPlanLeft = view.monthLeft
    val monthSafe = Kop(minOf(monthPlanLeft.v.coerceAtLeast(0L), monthAvailable.v.coerceAtLeast(0L)))
    val planLeft = Kop(minOf(view.left(selected).v, view.monthLeft.v).coerceAtLeast(0L))
    val amount = if (day == snapshot.asOf) spendableToday(snapshot)
        else Kop(minOf(available.v.coerceAtLeast(0L), planLeft.v))
    val shortfall = Kop((-beforeTarget).coerceAtLeast(0L))
    val periodLife = if (part != null && view.ym.days > 0) {
        divRound(view.month.level.v * part.days.toLong(), view.ym.days.toLong())
    } else 0L
    val lifeNeed = Kop((periodLife - view.spent(selected).v).coerceAtLeast(0L))
    var borrow = 0L
    var repayBy: Date? = null
    if (available.v <= 0L && cards.v > 0L) {
        val wanted = (shortfall.v + lifeNeed.v).coerceAtLeast(0L)
        if (wanted > 0L) {
            val take = minOf(cards.v, wanted)
            var acc = 0L
            for ((end, surplus) in fatPeriodsOf(snapshot, profile, today)) {
                acc += surplus
                if (acc < 0L) break
                if (acc >= take) {
                    repayBy = end
                    break
                }
            }
            if (repayBy != null) borrow = take
        }
    }
    return Spendable(
        today = today,
        until = until,
        horizon = horizon,
        own = own,
        cards = cards,
        incomesBefore = Kop(incomes),
        payments = Kop(payments),
        dayIncome = dayIncome,
        dayPayments = dayPayments,
        available = available,
        planLeft = planLeft,
        budgetLeft = planLeft,
        amount = amount,
        shortfall = shortfall,
        borrow = Kop(borrow),
        repayBy = repayBy,
        lifeNeed = lifeNeed,
        monthAvailable = monthAvailable,
        monthPlanLeft = monthPlanLeft,
        monthSafe = monthSafe,
        freeOwn = freeOwn,
        reserved = Kop(0),
        reservedNames = emptyList(),
        shortAccounts = emptyList(),
        byCard = if (day == snapshot.asOf) Kop(view.financeCreditCards.sumOf { it.forPurchases.v }) else Kop(0),
    )
}

private fun fatPeriodsOf(snapshot: FinanceSnapshot, profile: Profile, from: Date): List<Pair<Date, Long>> {
    val out = ArrayList<Pair<Date, Long>>()
    for (month in snapshot.months) {
        if (month.ym < from.ym) continue
        val entries = snapshot.calendar.ofMonth(month.ym)
        for (part in month.parts) {
            if (part.end < from) continue
            val income = entries.filter { it.isIncome && it.date in part.start..part.end }.sumOf { it.amount.v }
            val obligations = entries.filter { it.isPayment && it.date in part.start..part.end }.sumOf { -it.amount.v }
            val coveredSpend = minOf(part.purchase.v, part.allotted.v)
            val surplus = income - obligations - part.allotted.v + coveredSpend
            out += part.end to surplus
        }
    }
    return out
}

/** Строка результата сверки для экрана «Остатки сверены». */
data class ReconcileEntry(
    val account: AccountId,
    val date: Date,
    val expected: Kop,
    val observed: Kop,
    val delta: Kop,
    val partStart: Date,
    val kind: Kind,
) {
    enum class Kind { SPEND, SAVINGS, INCOME }
}

/** Подсказка при сверке. */
data class ReconcileQuestion(val date: Date, val text: String, val suggestedPart: Date)

/** Итог сверки по снимку для листа результата. */
class ReconcileResultView(
    val entries: List<ReconcileEntry>,
    val correctionByPart: Map<Date, Kop>,
    val questions: List<ReconcileQuestion>,
    val errors: List<String>,
) {
    val hasObservations: Boolean get() = entries.isNotEmpty()
}

/** Поправки сверки по частям месяца из снимка. */
internal fun reconcileCorrectionByPart(snapshot: FinanceSnapshot?): Map<Date, Kop> {
    if (snapshot == null || snapshot.blocked) return emptyMap()
    val out = LinkedHashMap<Date, Long>()
    for (check in snapshot.checks) {
        if (check.diff.v >= 0L) continue
        val month = snapshot.months.firstOrNull { it.ym == check.date.ym } ?: continue
        val part = month.parts.firstOrNull { check.date >= it.start && check.date <= it.end } ?: continue
        out[part.start] = (out[part.start] ?: 0L) - check.diff.v
    }
    return out.mapValues { Kop(it.value) }
}

/** Часть месяца по её первому дню по снимку. */
internal fun partOf(snapshot: FinanceSnapshot?, start: Date): MonthPart? {
    if (snapshot == null || snapshot.blocked) return null
    for (month in snapshot.months) {
        for (part in month.parts) {
            if (part.start == start) return MonthPart(part.start, part.end, part.allotted, partOpener(part.opener))
        }
    }
    return null
}

/** Итог сверки по снимку на дату [savedDate]. */
internal fun reconcileViewOf(snapshot: FinanceSnapshot?, profile: Profile, savedDate: Date, savedAccounts: List<AccountId>): ReconcileResultView {
    if (snapshot == null || snapshot.blocked) return ReconcileResultView(emptyList(), emptyMap(), emptyList(), emptyList())
    val checks = snapshot.checks.filter { it.date == savedDate }
    val totalDiff = Kop(checks.sumOf { it.diff.v })
    val ids = savedAccounts.toSet()
    val obsOn = profile.observations.filter { it.date == savedDate && it.account in ids }
    val previous = profile.observations
        .filter { it.date < savedDate && it.account in ids }
        .groupBy { it.account }
        .mapValues { (_, list) -> list.maxWithOrNull(observationOrder) }
    val entries = ArrayList<ReconcileEntry>()
    var given = 0L
    obsOn.forEachIndexed { index, obs ->
        val observed = obs.balance
        val delta = if (index == obsOn.lastIndex) {
            Kop(totalDiff.v - given)
        } else {
            val prev = previous[obs.account]?.balance
            val guess = if (prev != null) Kop(observed.v - prev.v) else Kop(0)
            val cap = totalDiff.v - given
            val share = when {
                totalDiff.v == 0L -> 0L
                guess.v != 0L -> if (guess.v > 0L == totalDiff.v > 0L) {
                    if (totalDiff.v > 0L) minOf(guess.v, cap) else maxOf(guess.v, cap)
                } else 0L
                else -> 0L
            }
            given += share
            Kop(share)
        }
        val expected = Kop(observed.v - delta.v)
        val month = snapshot.months.firstOrNull { it.ym == savedDate.ym }
        val part = month?.parts?.firstOrNull { savedDate >= it.start && savedDate <= it.end }
        entries += ReconcileEntry(
            account = obs.account,
            date = savedDate,
            expected = expected,
            observed = observed,
            delta = delta,
            partStart = part?.start ?: savedDate.ym.first,
            kind = if (delta.v < 0L) ReconcileEntry.Kind.SPEND else ReconcileEntry.Kind.INCOME,
        )
    }
    if (entries.isNotEmpty()) {
        val first = entries.first()
        val rest = entries.drop(1)
        given = rest.sumOf { it.delta.v }
        entries[0] = first.copy(delta = Kop(totalDiff.v - given), expected = Kop(first.observed.v - (totalDiff.v - given)))
    }
    return ReconcileResultView(
        entries = entries,
        correctionByPart = reconcileCorrectionByPart(snapshot),
        questions = emptyList(),
        errors = emptyList(),
    )
}
