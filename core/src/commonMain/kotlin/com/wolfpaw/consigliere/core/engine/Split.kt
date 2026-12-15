package com.wolfpaw.consigliere.core.engine

/**
 * Разносит [delta] по весам так, что сумма результата равна [delta] точно (`B-465`).
 *
 * Одна функция на оценки движка и на оценку счёта при сверке: раньше `distribute` и `spread`
 * считали одно и то же разными способами и расходились на копейки.
 *
 * Плюс раздаётся пропорционально весам. Минус снимается тоже пропорционально, но не ниже нуля:
 * доля больше оценки снимает оценку до нуля, остаток разносится по остальным. Копейки от деления
 * достаются первым по величине веса, поэтому результат воспроизводим до копейки.
 */
internal fun distribute(delta: Long, weights: List<Long>): List<Long> {
    if (weights.isEmpty()) return emptyList()
    val out = LongArray(weights.size)
    if (delta == 0L) return out.toList()

    val positive = weights.indices.filter { weights[it] > 0L }
    if (positive.isEmpty()) {
        // Весов нет: делим поровну, остаток от деления достаётся первым.
        val each = delta / weights.size
        var rest = delta - each * weights.size
        for (i in weights.indices) {
            out[i] = each
            if (rest != 0L) {
                out[i] += if (rest > 0) 1 else -1
                rest += if (rest > 0) -1 else 1
            }
        }
        return out.toList()
    }

    val order = positive.sortedWith(compareByDescending<Int> { weights[it] }.thenBy { it })

    if (delta > 0L) {
        val total = positive.sumOf { weights[it] }
        var rest = delta
        for (i in positive) {
            val part = mulDiv(delta, weights[i], total)
            out[i] = part
            rest -= part
        }
        var k = 0
        while (rest > 0L) {
            out[order[k % order.size]] += 1L
            rest -= 1L
            k++
        }
        return out.toList()
    }

    var need = -delta
    var guard = 0
    while (need > 0L && guard <= positive.size) {
        guard++
        val left = positive.filter { weights[it] + out[it] > 0L }
        if (left.isEmpty()) break
        val total = left.sumOf { weights[it] + out[it] }
        val budget = minOf(need, total)
        var rest = budget
        for (i in left) {
            val cap = weights[i] + out[i]
            val cut = minOf(cap, mulDiv(budget, cap, total))
            out[i] -= cut
            rest -= cut
        }
        // Копейки от деления снимаются с самых больших весов, но не больше того, что на счёте есть.
        val byWeight = left.sortedByDescending { weights[it] }
        var k = 0
        while (rest > 0L && k < byWeight.size * 2) {
            val i = byWeight[k % byWeight.size]
            if (weights[i] + out[i] > 0L) {
                out[i] -= 1L
                rest -= 1L
            }
            k++
        }
        need -= (budget - rest)
    }
    if (need > 0L) {
        // Деньги меньше нуля: счёт честно уходит в минус, сумма оценок остаётся равной деньгам.
        out[order.first()] -= need
    }
    return out.toList()
}

/** `a × b / c` без потери точности и без переполнения: сначала целая часть, потом остаток. */
private fun mulDiv(a: Long, b: Long, c: Long): Long = (a / c) * b + ((a % c) * b) / c
