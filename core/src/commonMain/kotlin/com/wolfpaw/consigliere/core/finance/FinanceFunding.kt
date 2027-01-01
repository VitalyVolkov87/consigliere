package com.wolfpaw.consigliere.core.finance

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop

/** Движение по одному счёту со знаком: плюс приход, минус списание. */
data class FinanceDatedMove(val date: Date, val amount: Kop, val rank: Int = 0)

/** Сколько денег не хватает счёту к сроку [date] после уже запланированных движений. */
data class FinanceNeedPoint(val date: Date, val need: Kop)

/**
 * Диспетчер пополнения счёта (ТЗ 9.1). Формула эталона:
 *   остаток[k] = старт + приходы − списания;
 *   нужно[T] = max(0, максимум по k <= T от (защита[k] − остаток[k]));
 *   дополнительно к предыдущему сроку = нужно[T] − нужно[прошлый срок].
 * Отрицательные остатки нескольких дней не складываются: нужда это наибольшая ямка, а не сумма ям.
 * Защита - нижняя граница остатка на дату (блокировка, неприкосновенный запас); по умолчанию ноль.
 */
object FinanceFunding {
    fun need(start: Kop, moves: List<FinanceDatedMove>, protection: Map<Date, Kop> = emptyMap()): List<FinanceNeedPoint> {
        val grouped = moves.groupBy { it.date }
        val dates = (grouped.keys + protection.keys).sorted()
        var balance = start.v
        var need = 0L
        val out = ArrayList<FinanceNeedPoint>(dates.size)
        for (day in dates) {
            val floor = protection[day]?.v ?: 0L
            val rows = grouped[day].orEmpty()
            if (rows.all { it.rank == 0 }) {
                balance += rows.sumOf { it.amount.v }
                need = maxOf(need, floor - balance)
            } else {
                for (row in rows.sortedBy { it.rank }) {
                    balance += row.amount.v
                    need = maxOf(need, floor - balance)
                }
            }
            out += FinanceNeedPoint(day, Kop(need))
        }
        return out
    }

    /** Нужда к сроку [date]: последняя точка не позже него; до первой точки нужды нет. */
    fun needAt(points: List<FinanceNeedPoint>, date: Date): Kop =
        points.lastOrNull { it.date <= date }?.need ?: Kop(0)

    /** Сколько добавить к прошлому предложению, чтобы закрыть и новый срок: нужно[T] − нужно[было]. */
    fun extra(points: List<FinanceNeedPoint>, previous: Date?, next: Date): Kop =
        needAt(points, next) - (if (previous == null) Kop(0) else needAt(points, previous))
}
