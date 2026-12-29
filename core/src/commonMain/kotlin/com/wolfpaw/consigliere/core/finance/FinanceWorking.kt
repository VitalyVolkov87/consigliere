package com.wolfpaw.consigliere.core.finance

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.mulDiv

/**
 * Часть месяца для рабочих остатков (ТЗ 7.4, п. 3-4).
 *
 * [allotted] - исходная доля части (её уже раздал FinanceParts.allocate).
 * [spent] - уже использованное и назначенное только в этой части без разовых покупок.
 * [purchase] - назначенные в этой части покупки: они вычитаются из доли, но сами
 * перераспределением не уменьшаются.
 * [daysLeft] - сколько дней части осталось начиная с today; у закрытой части дней нет.
 * [closed] - часть закрыта (последний день уже прошёл).
 * [reconciled] = false у закрытой части: её остаток расчётный, сверки ещё не было.
 */
data class FinanceWorkingPart(
    val allotted: Kop,
    val spent: Kop = Kop(0),
    val purchase: Kop = Kop(0),
    val daysLeft: Int = 0,
    val closed: Boolean = false,
    val reconciled: Boolean = true,
) {
    init {
        require(daysLeft >= 0) { "дней части не может быть меньше нуля" }
    }

    /** Знаковый остаток части до перераспределения: allotted - spent - purchase. */
    val signed: Kop get() = Kop(allotted.v - spent.v - purchase.v)

    companion object {
        /**
         * Часть по границам дат и сегодняшнему дню [today]: закрыта, если её последний день
         * уже прошёл; [daysLeft] считается от сегодня или от начала части, если она в будущем.
         * Это обёртка для подключения календаря; сам расчёт дат не знает и today не хранит.
         */
        fun ofDates(
            allotted: Kop,
            start: Date,
            end: Date,
            today: Date,
            spent: Kop = Kop(0),
            purchase: Kop = Kop(0),
            reconciled: Boolean = true,
        ): FinanceWorkingPart {
            require(end >= start) { "конец части раньше её начала" }
            val closed = end < today
            val left = if (closed) 0L else end.epochDay - maxOf(start.epochDay, today.epochDay) + 1L
            return FinanceWorkingPart(
                allotted = allotted,
                spent = spent,
                purchase = purchase,
                daysLeft = left.coerceAtLeast(0L).toInt(),
                closed = closed,
                reconciled = reconciled,
            )
        }
    }
}

/** Итог по одной части: знаковый остаток до и рабочий остаток после перераспределения. */
data class FinanceWorkingPartResult(
    val signed: Kop,
    /** Рабочий остаток части; всегда не меньше нуля. У закрытой части он 0. */
    val working: Kop,
    val closed: Boolean,
    /** Закрытая часть не сверена: её знаковый остаток расчётный. */
    val estimated: Boolean,
    /** Порог малого перерасхода этой части: floor(max(0, allotted) * bp / 10 000). */
    val threshold: Kop,
)

/**
 * Итог §7.4 п. 3-4 для месяца.
 *
 * [remainder] это R, сумма знаковых остатков частей; [left] = max(0, R);
 * [over] = max(0, -R), превышение месяца: его нельзя вычитать второй раз.
 * [placed] = [left] - [onAccounts], сумма рабочих остатков открытых частей.
 * [onAccounts] - положительный остаток, которому не досталось открытых дней
 * ("Останется на счетах"): он входит в следующий вход.
 * [minShortfall] - недостача до месячного минимума по исходному бюджету после покупок:
 * max(0, monthlyMin - (сумма allotted - сумма purchase)); потраченное сюда не входит,
 * так устроен отдельный контроль минимума из §8.2 и P10.
 */
data class FinanceWorkingResult(
    val parts: List<FinanceWorkingPartResult>,
    val remainder: Kop,
    val left: Kop,
    val over: Kop,
    val onAccounts: Kop,
    val minShortfall: Kop,
) {
    /** Сумма рабочих остатков всех частей; всегда не меньше нуля. */
    val placed: Kop get() = Kop(parts.sumOf { it.working.v })
}

/**
 * Рабочие остатки частей месяца (ТЗ 7.4, п. 3-4; сценарии P10-P14).
 *
 * Как считается:
 * 1. signed = allotted - spent - purchase. Покупки уже вычтены и остаются назначенными.
 * 2. Свободный остаток части без оставшихся дней (закрытой) уходит открытым частям
 *    пропорционально их оставшимся дням (FinanceParts.splitByDays, последняя доля забирает
 *    остаток копеек). Свободный остаток открытой части остаётся в её днях.
 * 3. Перерасход уменьшает положительные остатки. Если он не больше порога
 *    floor(max(0, allotted) * thresholdBp / 10 000) и порог не нулевой, сначала по
 *    календарю уменьшаются следующие доступные части, начиная с ближайшей; если их не
 *    хватило, остаток распределяется по оставшимся дням, как крупный. Крупный перерасход
 *    (больше порога) и перерасход с нулевой базы (allotted <= 0, порог 0) распределяются
 *    по числу оставшихся дней всех доступных частей; часть, остаток которой стал нулём,
 *    в следующих итерациях не участвует.
 * 4. Если после всего положительный остаток есть, а открытых дней нет, он не пропадает:
 *    [FinanceWorkingResult.onAccounts] = left - placed.
 *
 * Инвариант: сумма working по всем частям + onAccounts = max(0, remainder) = left;
 * отрицательных рабочих остатков нет. Отрицательный remainder целиком уже в over и
 * второй раз из частей не вычитается.
 *
 * [monthlyMin] нужен только для [FinanceWorkingResult.minShortfall] (контроль P10).
 */
object FinanceWorking {
    /** Порог малого перерасхода по умолчанию: 25% положительной исходной доли (2500 bp). */
    const val DEFAULT_THRESHOLD_BP: Int = 2500

    fun compute(
        parts: List<FinanceWorkingPart>,
        thresholdBp: Int = DEFAULT_THRESHOLD_BP,
        monthlyMin: Kop = Kop(0),
        monthlyCap: Kop? = null,
    ): FinanceWorkingResult {
        require(thresholdBp in 0..10_000) { "порог перерасхода должен быть в базисных пунктах 0..10000" }
        val n = parts.size
        val signed = LongArray(n) { parts[it].signed.v }
        var sum = 0L
        for (v in signed) sum += v
        val rem = signed.copyOf()
        val days = IntArray(n) { i -> if (parts[i].closed) 0 else parts[i].daysLeft }

        // 1. Свободное у частей без оставшихся дней получают открытые части по дням.
        var idle = 0L
        var free = 0L
        for (i in 0 until n) {
            if (days[i] == 0 && rem[i] > 0L) {
                free += rem[i]
                rem[i] = 0L
            }
        }
        if (free > 0L) {
            val open = (0 until n).filter { days[it] > 0 }
            if (open.isEmpty()) {
                idle = free
            } else {
                val shares = FinanceParts.splitByDays(Kop(free), open.map { days[it] })
                for (k in open.indices) rem[open[k]] += shares[k].v
            }
        }

        // 2. Перерасход частей в календарном порядке.
        for (i in 0 until n) {
            if (rem[i] >= 0L) continue
            var need = -rem[i]
            rem[i] = 0L
            val threshold = mulDiv(maxOf(0L, parts[i].allotted.v), thresholdBp.toLong(), 10_000L)
            if (need <= threshold) {
                // Малый: ближайшие доступные части после перерасходованной, по календарю.
                for (j in i + 1 until n) {
                    if (need == 0L) break
                    if (days[j] == 0 || rem[j] <= 0L) continue
                    val take = minOf(need, rem[j])
                    rem[j] -= take
                    need -= take
                }
            }
            if (need > 0L) need = absorbByDays(need, rem, days)
            if (need > 0L && idle > 0L) {
                val take = minOf(need, idle)
                idle -= take
                need -= take
            }
        }

        // Закрытые доли нужны для истории, но их сумма не создаёт новый ресурс.
        val total = parts.sumOf { it.allotted.v }
        val reduction = (total - (monthlyCap?.v ?: total)).coerceAtLeast(0L)
        if (reduction > 0L) {
            sum -= reduction
            absorbByDays(reduction, rem, days)
        }
        val left = maxOf(0L, sum)
        val over = maxOf(0L, -sum)
        val placed = rem.sum()
        check(placed <= left) { "рабочие остатки не могут превышать max(0, R)" }
        val onAccounts = left - placed

        val resultParts = List(n) { i ->
            val p = parts[i]
            FinanceWorkingPartResult(
                signed = Kop(signed[i]),
                working = Kop(rem[i]),
                closed = p.closed,
                estimated = p.closed && !p.reconciled,
                threshold = Kop(mulDiv(maxOf(0L, p.allotted.v), thresholdBp.toLong(), 10_000L)),
            )
        }
        val plannedLeft = total - reduction - parts.sumOf { it.purchase.v }
        return FinanceWorkingResult(
            parts = resultParts,
            remainder = Kop(sum),
            left = Kop(left),
            over = Kop(over),
            onAccounts = Kop(onAccounts),
            minShortfall = Kop(maxOf(0L, monthlyMin.v - plannedLeft)),
        )
    }

    /**
     * Раздать [need] по оставшимся дням [days] среди положительных остатков [rem], не трогая
     * части с нулевыми днями. Доля, которой не хватило остатка части, возвращается в котёл;
     * часть с нулевым остатком следующую итерацию не получает. Возвращает непокрытое.
     */
    private fun absorbByDays(need0: Long, rem: LongArray, days: IntArray): Long {
        var need = need0
        while (need > 0L) {
            val active = rem.indices.filter { rem[it] > 0L && days[it] > 0 }
            if (active.isEmpty()) break
            val shares = FinanceParts.splitByDays(Kop(need), active.map { days[it] })
            var moved = 0L
            for (k in active.indices) {
                val i = active[k]
                val take = minOf(rem[i], shares[k].v)
                if (take > 0L) {
                    rem[i] -= take
                    moved += take
                }
            }
            if (moved == 0L) break
            need -= moved
        }
        return need
    }
}
