package com.wolfpaw.consigliere.core.v09

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth

/** Что связано с границей месяца: конец месяца или день операции, до которой тратят. */
enum class V09BoundKind { BEFORE_LIFE, END }

/**
 * Граница ровной месячной суммы (ТЗ 7.2). [dateKey] для конца месяца это "гггг-мм", для дня
 * операции - "гггг-мм-дд": так сравнивает эталон ТЗ. [months] - сколько полных месяцев уже позади.
 */
data class V09Bound(
    val limit: Kop,
    val dateKey: String,
    val kind: V09BoundKind,
    val months: Int,
    val balance: Kop,
) : Comparable<V09Bound> {
    override fun compareTo(other: V09Bound): Int {
        compareValues(limit, other.limit).let { if (it != 0) return it }
        compareValues(dateKey, other.dateKey).let { if (it != 0) return it }
        compareValues(kind.ordinal, other.kind.ordinal).let { if (it != 0) return it }
        compareValues(months, other.months).let { if (it != 0) return it }
        return compareValues(balance, other.balance)
    }
}

/** Строка помесячного плана 0.9: от входа до выхода и ограничитель, который её определил. */
data class V09MonthRow(
    val ym: YearMonth,
    val opening: Kop,
    val income: Kop,
    val payments: Kop,
    val cap: Kop,
    val ordinary: Kop,
    val closing: Kop,
    val bound: V09Bound,
    /** Уже занято: расходы по сверкам и операциям плюс неоплаченные назначенные покупки (U + P). */
    val used: Kop = ordinary,
) {
    /** Осталось по бюджету: max(0, L - U - P). */
    val left: Kop get() = Kop(maxOf(0L, cap.v - used.v))
    /** Превышение общего лимита: max(0, U + P - L). */
    val over: Kop get() = Kop(maxOf(0L, used.v - cap.v))
}

object V09Balance {
    /**
     * Месяц календаря без разовых покупок: [fixedMonth] отбрасывает ссылки "oneoff:". Внутри дня
     * сначала идут списания, затем приходы (сортировка по сумме): так утро необеспеченнее вечера.
     */
    fun fixedMonth(moves: List<V09Move>, month: YearMonth): List<V09Move> =
        moves.filter { it.date.y == month.y && it.date.m == month.m && !it.ref.startsWith("oneoff:") }
            .sortedWith(compareBy({ it.date }, { it.amount.v }))

    /**
     * Предел ровной суммы на месяц при выравнивании включённом (ТЗ 7.2, 8.2).
     * Идём вперёд до [span] месяцев от [opening]: после каждого движения дня j>0
     * получаем floor(остаток / j), в конце месяца floor(остаток / (j+1)). Минимум границ и есть
     * максимальная одинаковая сумма на месяц. Отрицательная граница не обрезается: её обрежет
     * вызывающий до нуля, чтобы был виден разрыв.
     */
    fun ceiling(moves: List<V09Move>, month: YearMonth, opening: Kop, span: Int = 12): V09Bound {
        var balance = opening.v
        var best: V09Bound? = null
        for (j in 0 until span) {
            val ym = month.shift(j)
            val rows = fixedMonth(moves, ym)
            require(rows.isNotEmpty()) { "Календарь неполон: $ym" }
            for (event in rows) {
                balance += event.amount.v
                if (j > 0) {
                    val bound = V09Bound(
                        limit = Kop(floorDiv(balance, j.toLong())),
                        dateKey = event.date.toString(),
                        kind = V09BoundKind.BEFORE_LIFE,
                        months = j,
                        balance = Kop(balance),
                    )
                    if (best == null || bound < best) best = bound
                }
            }
            val endBound = V09Bound(
                limit = Kop(floorDiv(balance, (j + 1).toLong())),
                dateKey = ym.toString(),
                kind = V09BoundKind.END,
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
        moves: List<V09Move>,
        startMonth: YearMonth,
        opening: Kop,
        buy: Kop = Kop(0),
        spent: Kop = Kop(0),
        span: Int = 12,
        months: Int = 13,
    ): List<V09MonthRow> = walkMonths(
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
        moves: List<V09Move>,
        startMonth: YearMonth,
        opening: Kop,
        spentByMonth: Map<YearMonth, Kop>,
        buysByMonth: Map<YearMonth, Kop>,
        span: Int = 12,
        months: Int = 13,
    ): List<V09MonthRow> {
        val out = ArrayList<V09MonthRow>(months)
        var balance = opening.v
        for (i in 0 until months) {
            val ym = startMonth.shift(i)
            val top = ceiling(moves, ym, Kop(balance), span)
            val cap = maxOf(0L, top.limit.v)
            val fixed = fixedMonth(moves, ym)
            var income = 0L
            var payments = 0L
            for (event in fixed) {
                if (event.amount.v > 0L) income += event.amount.v else payments -= event.amount.v
            }
            val used = (spentByMonth[ym]?.v ?: 0L) + (buysByMonth[ym]?.v ?: 0L)
            val ordinary = maxOf(used, cap)
            val end = balance + income - payments - ordinary
            out += V09MonthRow(
                ym = ym,
                opening = Kop(balance),
                income = Kop(income),
                payments = Kop(payments),
                cap = Kop(cap),
                ordinary = Kop(ordinary),
                closing = Kop(end),
                bound = top,
                used = Kop(used),
            )
            balance = end
        }
        return out
    }

    /**
     * Выравнивание выключено (ТЗ 7.3): X = вход + доходы − обязательства; Z это запас под
     * будущие обязательные движения до конца окна с нулевыми обычными тратами. L = max(0, X − Z).
     */
    fun unalignedLimit(moves: List<V09Move>, month: YearMonth, opening: Kop, span: Int = 12): Kop {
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
