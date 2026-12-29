package com.wolfpaw.consigliere.core.finance

import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.model.Job
import com.wolfpaw.consigliere.core.model.WageKind.*

/**
 * Доля РК и северной надбавки в среднем заработке. НК РФ ст. 210 п. 6.2.
 * Для прогноза используем известные начисления за работу за предыдущие 12 месяцев,
 * без самих отпускных и командировок. При отсутствии истории оценка по условиям.
 * Начислено не меняется. Разделяем одну сумму между двумя налоговыми базами.
 */
internal class AverageTax(private val job: Job, private val history: Map<YearMonth, WageCalculation>) {
    private val cache = mutableMapOf<YearMonth, Pair<Long, Long>>()

    private fun weight(start: YearMonth): Pair<Long, Long> {
        var regional = 0L
        var total = 0L
        var month = start
        repeat(12) {
            month = month.prev()
            val wages = history[month] ?: return@repeat
            val coefficients = wages.sum(DISTRICT, NORTH, ANNUAL_DISTRICT, ANNUAL_NORTH).v
            regional += coefficients
            total += wages.sum(BASE, WEEKEND, TRAVEL_WEEKEND, ANNUAL).v + coefficients
        }
        if (total > 0) return regional.coerceIn(0L,total) to total
        val term = job.terms.lastOrNull { it.from <= start.first } ?: job.terms.first()
        val bp = term.districtBp.v.toLong() + term.northBp.v
        return bp to (10000L + bp)
    }

    fun portion(start: YearMonth, amount: Long): Long {
        if (amount == 0L) return 0L
        val (num, den) = cache.getOrPut(start) { weight(start) }
        return proportionalPart(amount, num, den)
    }
}

// Округление до копейки в конце. Делим по битам, когда произведение не помещается в Long.
internal fun proportionalPart(amount: Long, num: Long, den: Long): Long {
    require(den > 0L && num in 0..den && amount != Long.MIN_VALUE)
    if (num == 0L || amount == 0L) return 0L
    if (num == den) return amount
    val value = kotlin.math.abs(amount)
    var whole = 0L
    var remainder = 0L
    if (value <= Long.MAX_VALUE / num) {
        whole = value * num / den
        remainder = value * num % den
    } else {
        for (bit in 62 downTo 0) {
            whole *= 2L
            if (remainder >= den - remainder) {
                remainder -= den - remainder
                whole++
            } else remainder += remainder
            if ((value ushr bit) and 1L != 0L) {
                if (remainder >= den - num) {
                    remainder -= den - num
                    whole++
                } else remainder += num
            }
        }
    }
    if (remainder >= den - remainder) whole++
    return if (amount < 0L) -whole else whole
}
