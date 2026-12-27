package com.wolfpaw.consigliere.core.finance

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.model.AlignTerm

/**
 * Что связано с границей месяца: конец месяца, день операции, до которой тратят, или месяц
 * без выравнивания. У выключенного выравнивания ([UNALIGNED]) граница одна: предел ТЗ 7.3
 * L = max(0, X - Z), посчитанный на вход месяца, а не окно ровной суммы.
 */
enum class FinanceBoundKind { BEFORE_LIFE, END, UNALIGNED }

/**
 * Граница ровной месячной суммы (ТЗ 7.2). [dateKey] для конца месяца это "гггг-мм", для дня
 * операции - "гггг-мм-дд": так сравнивает эталон ТЗ. [months] - сколько полных месяцев уже позади.
 */
data class FinanceBound(
    val limit: Kop,
    val dateKey: String,
    val kind: FinanceBoundKind,
    val months: Int,
    val balance: Kop,
) : Comparable<FinanceBound> {
    override fun compareTo(other: FinanceBound): Int {
        compareValues(limit, other.limit).let { if (it != 0) return it }
        compareValues(dateKey, other.dateKey).let { if (it != 0) return it }
        compareValues(kind.ordinal, other.kind.ordinal).let { if (it != 0) return it }
        compareValues(months, other.months).let { if (it != 0) return it }
        return compareValues(balance, other.balance)
    }
}

/** Строка помесячного плана 0.9: от входа до выхода и ограничитель, который её определил. */
data class FinanceMonthRow(
    val ym: YearMonth,
    val opening: Kop,
    val income: Kop,
    val payments: Kop,
    val cap: Kop,
    val ordinary: Kop,
    val closing: Kop,
    val bound: FinanceBound,
    /** Уже занято: расходы по сверкам и операциям плюс неоплаченные назначенные покупки (U + P). */
    val used: Kop = ordinary,
    /**
     * Разрыв первого месяца до первого поступления: насколько остаток уходил ниже нуля внутри
     * дня j=0. У следующих месяцев своя граница уже входит в [bound], здесь ноль.
     */
    val firstGap: Kop = Kop(0),
    /** Часть покупок в долг. Занимает бюджет, но не снимает деньги со своих счетов. */
    val financed: Kop = Kop(0),
    val savingsTransfer: Kop = Kop(0),
    val borrowed: Kop = Kop(0),
    val correction: Kop = Kop(0),
) {
    val otherCash: Kop get() = savingsTransfer + borrowed + correction
    val cashForLife: Kop get() = ordinary - financed
    /** Осталось по бюджету: max(0, L - U - P). */
    val left: Kop get() = Kop(maxOf(0L, cap.v - used.v))
    /** Превышение общего лимита: max(0, U + P - L). */
    val over: Kop get() = Kop(maxOf(0L, used.v - cap.v))
}

object FinanceBalance {
    /**
     * Месяц календаря без разовых покупок: [fixedMonth] отбрасывает только ссылки покупок
     * "oneoff:op:" и "financebuy:", но оставляет погашение карты и досрочку "oneoff:<id>".
     * Внутри дня сначала идут списания, затем приходы (сортировка по сумме): так утро необеспеченнее вечера.
     */
    fun fixedMonth(moves: List<FinanceMove>, month: YearMonth): List<FinanceMove> =
        moves.filter {
            it.date.y == month.y && it.date.m == month.m &&
                !it.ref.startsWith("oneoff:op:") && !it.ref.startsWith("financebuy:")
        }
            .sortedWith(compareBy({ it.date }, { it.amount.v }))

    /**
     * Предел ровной суммы на месяц при выравнивании включённом (ТЗ 7.2, 8.2).
     * Идём вперёд до [span] месяцев от [opening]: после каждого движения дня j>0
     * получаем floor(остаток / j), в конце месяца floor(остаток / (j+1)). Минимум границ и есть
     * максимальная одинаковая сумма на месяц. Отрицательная граница не обрезается: её обрежет
     * вызывающий до нуля, чтобы был виден разрыв.
     */
    fun ceiling(moves: List<FinanceMove>, month: YearMonth, opening: Kop, span: Int = 12): FinanceBound {
        var balance = opening.v
        var best: FinanceBound? = null
        for (j in 0 until span) {
            val ym = month.shift(j)
            val rows = fixedMonth(moves, ym)
            require(rows.isNotEmpty()) { "Календарь неполон: $ym" }
            for (event in rows) {
                balance += event.amount.v
                if (j > 0) {
                    val bound = FinanceBound(
                        limit = Kop(floorDiv(balance, j.toLong())),
                        dateKey = event.date.toString(),
                        kind = FinanceBoundKind.BEFORE_LIFE,
                        months = j,
                        balance = Kop(balance),
                    )
                    if (best == null || bound < best) best = bound
                }
            }
            val endBound = FinanceBound(
                limit = Kop(floorDiv(balance, (j + 1).toLong())),
                dateKey = ym.toString(),
                kind = FinanceBoundKind.END,
                months = j + 1,
                balance = Kop(balance),
            )
            if (best == null || endBound < best) best = endBound
        }
        return best ?: error("Пустое окно выравнивания")
    }

    /**
     * Цепочка месяцев (ТЗ 8.3, 8.4). В месяце 0 уже занято [spent] и [buy]; в следующих месяцах
     * предполагается расходование всего предела [cap]. Поэтому покупка 32 000 сначала замещает
     * предусмотренные траты декабря, а остаток уменьшает вход января.
     */
    fun walk(
        moves: List<FinanceMove>,
        startMonth: YearMonth,
        opening: Kop,
        buy: Kop = Kop(0),
        spent: Kop = Kop(0),
        span: Int = 12,
        months: Int = 13,
    ): List<FinanceMonthRow> = walkMonths(
        moves = moves,
        startMonth = startMonth,
        opening = opening,
        spentByMonth = if (spent.v == 0L) emptyMap() else mapOf(startMonth to spent),
        buysByMonth = if (buy.v == 0L) emptyMap() else mapOf(startMonth to buy),
        span = span,
        months = months,
    )

    /**
     * Та же цепочка, но со своим фактом и своими покупками у любого месяца окна. Это нужно
     * экрану «Деньги»: при просмотре месяца назад или вперёд сверки уже известных месяцев
     * входят в цепочку своими суммами, а не предполагаемым расходом всего предела.
     */
    fun walkMonths(
        moves: List<FinanceMove>,
        startMonth: YearMonth,
        opening: Kop,
        spentByMonth: Map<YearMonth, Kop>,
        buysByMonth: Map<YearMonth, Kop>,
        span: Int = 12,
        months: Int = 13,
        /**
         * Нижняя граница предела месяца: сумма уже закрытых частей. Закрытая часть это снимок
         * прошлого, её лимит не отменяется ни ёмкостью, ни нехваткой; поэтому жизнь месяца не
         * ниже этой суммы, а открытые части получают только остаток (или ноль). Без записей
         * поведение прежнее: предел равен ёмкости.
         */
        capFloorByMonth: Map<YearMonth, Kop> = emptyMap(),
        /**
         * История выбора выравнивания ([AlignTerm], по возрастанию даты). Последняя запись не
         * позже месяца решает его судьбу: `false` ведёт месяц по ТЗ 7.3 (L = max(0, X - Z),
         * [unalignedLimit]), `true` и `null` - по ТЗ 7.2 (ровная сумма, [ceiling]). Пустой список
         * значит новый автоматический режим: выравнивание включено. Записи до окна действуют на
         * всё окно, записи после окна на него не влияют.
         */
        alignment: List<AlignTerm> = emptyList(),
        /**
         * Записанный человеком уровень жизни: месяц -> сумма. Последняя запись [AlignTerm]-подобной
         * истории уже выбрана вызывающим ([com.wolfpaw.consigliere.core.model.Profile.levelOn]).
         * Уровень сильнее ёмкости: сколько названо, столько и тратится, если месяц не в нехватке.
         * Пусто значит жизнь по расчёту (ёмкость), как раньше.
         */
        levelByMonth: Map<YearMonth, Kop> = emptyMap(),
        financedByMonth: Map<YearMonth, Kop> = emptyMap(),
        routedByMonth: Map<YearMonth, Kop> = emptyMap(),
        cashReserves: List<FinanceMove> = emptyList(),
    ): List<FinanceMonthRow> {
        val out = ArrayList<FinanceMonthRow>(months)
        var balance = opening.v
        // Деньги на счёте увеличиваются при снятии и уменьшаются при погашении.
        // Бюджет исключает непогашенное тело в обе стороны. Комиссии и проценты остаются.
        val changes = cashReserves.filter { it.date.ym >= startMonth }.associateBy { it.ref }.toMutableMap()
        val budgetMoves = if (changes.isEmpty()) moves else buildList {
            for (move in moves) {
                val reserve = changes.remove(move.ref)
                add(if (reserve == null) move else move.copy(amount = move.amount - reserve.amount))
            }
            // Погашение по сверке или кешбэком может не иметь строки платёжного счёта.
            for (reserve in changes.values) add(reserve.copy(amount = -reserve.amount))
        }
        var cashAdvance = cashReserves.filter { it.date.ym < startMonth }.sumOf { it.amount.v }
        for (i in 0 until months) {
            val ym = startMonth.shift(i)
            val aligned = alignment.lastOrNull { it.from <= ym }?.align != false
            val top: FinanceBound
            val cap: Long
            val floor = capFloorByMonth[ym]?.v ?: 0L
            val recorded = levelByMonth[ym]?.v
            // Взнос под покупки уже попал в платежи. Для лимита нейтрализуем только
            // его часть, заменившую расход со своего счёта. Деньги и долг идут как есть.
            val capacity = Kop(balance - cashAdvance + (routedByMonth[ym]?.v ?: 0L))
            if (aligned) {
                top = ceiling(budgetMoves, ym, capacity, span)
                cap = capWithLevel(base = maxOf(0L, top.limit.v), floor = floor, recorded = recorded)
            } else {
                val limit = unalignedLimit(budgetMoves, ym, capacity, span)
                cap = capWithLevel(base = maxOf(0L, limit.v), floor = floor, recorded = recorded)
                top = FinanceBound(
                    limit = limit,
                    dateKey = ym.toString(),
                    kind = FinanceBoundKind.UNALIGNED,
                    months = 0,
                    balance = Kop(balance),
                )
            }
            val fixed = fixedMonth(moves, ym)
            var income = 0L
            var payments = 0L
            var savingsTransfer = 0L
            var borrowed = 0L
            var correction = 0L
            for (event in fixed) {
                when (financeFlowOf(event.ref, event.amount)) {
                    FinanceCalendarFlow.INCOME -> income += event.amount.v
                    FinanceCalendarFlow.PAYMENT -> payments -= event.amount.v
                    FinanceCalendarFlow.TRANSFER -> savingsTransfer += event.amount.v
                    FinanceCalendarFlow.BORROWING -> borrowed += event.amount.v
                    FinanceCalendarFlow.CORRECTION -> correction += event.amount.v
                    FinanceCalendarFlow.EMPTY -> Unit
                }
            }
            cashAdvance += cashReserves.filter { it.date.ym == ym }.sumOf { it.amount.v }
            val used = (spentByMonth[ym]?.v ?: 0L) + (buysByMonth[ym]?.v ?: 0L)
            val ordinary = maxOf(used, cap)
            val financed = financedByMonth[ym]?.v ?: 0L
            val end = balance + income + savingsTransfer + borrowed + correction - payments - ordinary + financed
            var walk = balance
            var lowest = balance
            if (i == 0) {
                for (event in fixed) {
                    walk += event.amount.v
                    if (walk < lowest) lowest = walk
                }
            }
            out += FinanceMonthRow(
                ym = ym,
                opening = Kop(balance),
                income = Kop(income),
                payments = Kop(payments),
                cap = Kop(cap),
                ordinary = Kop(ordinary),
                financed = Kop(financed),
                savingsTransfer = Kop(savingsTransfer),
                borrowed = Kop(borrowed),
                correction = Kop(correction),
                closing = Kop(end),
                bound = top,
                used = Kop(used),
                firstGap = if (i == 0) Kop(maxOf(0L, -lowest)) else Kop(0),
            )
            balance = end
        }
        return out
    }

    /**
     * Выравнивание выключено (ТЗ 7.3): X = вход + доходы − обязательства; Z это запас под
     * будущие обязательные движения до конца окна с нулевыми обычными тратами. L = max(0, X − Z).
     */
    fun unalignedLimit(moves: List<FinanceMove>, month: YearMonth, opening: Kop, span: Int = 12): Kop {
        val x = opening.v + fixedMonth(moves, month).sumOf { it.amount.v }
        var balance = 0L
        var lowest = 0L
        for (j in 1 until span) {
            for (event in fixedMonth(moves, month.shift(j))) {
                balance += event.amount.v
                if (balance < lowest) lowest = balance
            }
        }
        return Kop(maxOf(0L, x + lowest))
    }

    /** Деление вниз, как // в эталоне ТЗ: отрицательное частное округляется к минус бесконечности. */
    internal fun floorDiv(a: Long, b: Long): Long {
        require(b > 0L) { "делитель должен быть положительным" }
        var q = a / b
        if (a % b != 0L && a < 0L) q -= 1L
        return q
    }

    internal fun YearMonth.shift(n: Int): YearMonth {
        val z = y * 12 + (m - 1) + n
        return YearMonth(z / 12, z % 12 + 1)
    }
}

/**
 * Предел месяца с записанным человеком уровнем жизни.
 *
 * Без записи это прежняя жизнь по расчёту: ёмкость, но не ниже закрытых частей.
 * С записью уровень сильнее ёмкости и держится, как в старом правиле FIN-LEVEL: записанная сумма
 * не поднимается ёмкостью. Месяц нехватки (ёмкость ноль и ниже) жизнь обнуляет, но закрытые части
 * остаются нижней границей: прошлое не переписывается.
 */
private fun capWithLevel(base: Long, floor: Long, recorded: Long?): Long = when {
    recorded == null -> maxOf(base, floor)
    base <= 0L -> floor
    else -> maxOf(recorded, floor)
}
