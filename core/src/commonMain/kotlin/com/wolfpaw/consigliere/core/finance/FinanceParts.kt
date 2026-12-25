package com.wolfpaw.consigliere.core.finance

import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.mulDiv
import com.wolfpaw.consigliere.core.roundMulDiv

/** Открытая часть месяца: сколько в ней календарных дней и сколько покупок в неё назначено. */
data class FinanceOpenPart(val days: Int, val purchase: Kop = Kop(0))

/** Итог раздачи части: назначено и сколько её нижней границы осталось не покрыто. */
data class FinanceShare(val allotted: Kop, val shortfall: Kop = Kop(0))

/**
 * Доли открытых частей месяца (ТЗ 7.4, 8.2).
 *
 * Сначала из лимита вычитаются уже закреплённые доли закрытых частей. Остаток делится
 * пропорционально дням, последняя доля забирает остаток. Затем часть с покупкой получает
 * нижнюю границу P + round(минимум × дни / дни месяца); недостающее переносится из превышения
 * других открытых долей над их границами пропорционально дням. Если превышения не хватает,
 * сначала покрываются покупки по сроку, затем минимумы, а непокрытое возвращается как [FinanceShare.shortfall].
 * Новых денег раздача не создаёт: сумма назначенного равна min(лимит, доступное) и не больше.
 */
object FinanceParts {
    /** Делит [free] по [days] с округлением половины вверх; остаток забирает последняя доля. */
    fun splitByDays(free: Kop, days: List<Int>): List<Kop> {
        require(days.isNotEmpty()) { "нет частей для раздачи" }
        require(days.all { it > 0 }) { "у части должен быть хотя бы один день" }
        val total = days.sum().toLong()
        val out = ArrayList<Kop>(days.size)
        var rest = free.v
        var restDays = total
        for (i in days.indices) {
            if (i == days.lastIndex) {
                out += Kop(rest)
            } else {
                val share = roundMulDiv(rest, days[i].toLong(), restDays)
                val capped = maxOf(0L, minOf(share, rest))
                out += Kop(capped)
                rest -= capped
                restDays -= days[i]
            }
        }
        return out
    }

    /**
     * Раздать лимит между открытыми частями. [closed] - уже закреплённые доли закрытых частей,
     * [monthDays] - число дней месяца, [monthlyMin] - минимум обычной жизни на месяц.
     */
    fun allocate(
        limit: Kop,
        closed: List<Kop>,
        open: List<FinanceOpenPart>,
        monthlyMin: Kop = Kop(0),
        monthDays: Int = 30,
    ): List<FinanceShare> {
        if (open.isEmpty()) return emptyList()
        require(monthDays > 0) { "в месяце должен быть хотя бы один день" }
        require(open.all { it.days > 0 }) { "у части должен быть хотя бы один день" }
        val available = maxOf(0L, limit.v - closed.sumOf { it.v })
        val n = open.size
        val shares = splitByDays(Kop(available), open.map { it.days }).map { it.v }.toLongArray()
        val floors = LongArray(n) { i ->
            val part = open[i]
            if (part.purchase.v > 0L) part.purchase.v + roundMulDiv(monthlyMin.v, part.days.toLong(), monthDays.toLong()) else 0L
        }
        val days = open.map { it.days }.toIntArray()
        var guard = 0
        while (guard++ < 128) {
            val deficit = LongArray(n) { maxOf(0L, floors[it] - shares[it]) }
            val need = deficit.sum()
            if (need == 0L) break
            val excess = LongArray(n) { maxOf(0L, shares[it] - floors[it]) }
            if (excess.sum() == 0L) break
            val move = minOf(need, excess.sum())
            val taken = takeProportional(excess, days, move)
            for (i in 0 until n) shares[i] -= taken[i]
            var pool = taken.sum()
            // Сначала покупки по сроку: части идут в календарном порядке.
            for (i in 0 until n) {
                if (pool == 0L) break
                val now = maxOf(0L, floors[i] - shares[i])
                val buyNeed = maxOf(0L, minOf(now, open[i].purchase.v - shares[i]))
                val give = minOf(pool, buyNeed)
                if (give > 0L) {
                    shares[i] += give
                    pool -= give
                }
            }
            // Затем минимумы в том же порядке.
            for (i in 0 until n) {
                if (pool == 0L) break
                val rem = maxOf(0L, floors[i] - shares[i])
                val give = minOf(pool, rem)
                if (give > 0L) {
                    shares[i] += give
                    pool -= give
                }
            }
            if (pool != 0L) error("Раздача долей потеряла копейки: остаток $pool")
        }
        return (0 until n).map { i -> FinanceShare(allotted = Kop(shares[i]), shortfall = Kop(maxOf(0L, floors[i] - shares[i]))) }
    }

    /** Сколько взять у частей-доноров пропорционально дням; берём не больше их превышения над границей. */
    private fun takeProportional(excess: LongArray, days: IntArray, target: Long): LongArray {
        val n = excess.size
        val out = LongArray(n)
        var remaining = minOf(target, excess.sum())
        val totalDays = (0 until n).filter { excess[it] > 0L }.sumOf { days[it] }.toLong()
        if (totalDays == 0L) return out
        val wanted = remaining
        for (i in 0 until n) {
            if (excess[i] <= 0L) continue
            val ideal = mulDiv(wanted, days[i].toLong(), totalDays)
            val take = minOf(excess[i], ideal, remaining)
            out[i] = take
            remaining -= take
        }
        for (i in 0 until n) {
            if (remaining == 0L) break
            val room = excess[i] - out[i]
            if (room > 0L) {
                val take = minOf(room, remaining)
                out[i] += take
                remaining -= take
            }
        }
        return out
    }
}
