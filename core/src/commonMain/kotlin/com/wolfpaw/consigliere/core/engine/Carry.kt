package com.wolfpaw.consigliere.core.engine

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.model.Bp
import com.wolfpaw.consigliere.core.model.Op

/**
 * Перенос разницы частей месяца (экономии и перерасхода) вперёд (FIN-OVERSPEND).
 *
 * Разница это «доступный лимит − потрачено»: плюс значит экономию, минус перерасход. Небольшая разница
 * (модуль не больше [thresholdBp] от доступного лимита следующей части того же месяца) идёт в следующую
 * часть, крупная или уходящая за границу месяца делится по дням на все оставшиеся части до конца узкого
 * месяца включительно (длина окна сглаживания, [com.wolfpaw.consigliere.core.plan.PlanMonth.narrowMonths]).
 * Сумма долей равна разнице точно.
 *
 * Экономия прибавляется к [MonthPart.carryIn] следующих частей. Перерасход прибавляется к [MonthPart.cut]
 * и уменьшает доступный лимит [MonthPart.limit] не ниже нуля: «можно потратить минус 1 000 ₽» это не число;
 * что не поместилось в одну часть, идёт следующей по списку целей. Если не поместилось до конца узкого
 * месяца, остаток уходит в деньги следующего месяца.
 *
 * Собственные лимиты [MonthPart.allotted] и бюджет месяца не меняются: сумма частей равна уровню всегда
 * (инвариант «сумма частей равна уровню»). Меняется только доступный лимит [MonthPart.limit].
 * Уровень от переноса не меняется: он меняется только новой записью человека (FIN-LEVEL).
 *
 * @param deltas разница по началу периода: плюс экономия, минус перерасход.
 */
fun carryParts(
    parts: List<MonthPart>,
    deltas: Map<Date, Kop>,
    thresholdBp: Bp,
): List<MonthPart> {
    if (parts.size < 2 || deltas.isEmpty()) return parts
    val out = parts.toMutableList()
    for (i in 0 until out.size - 1) {
        val delta = deltas[out[i].start] ?: continue
        if (delta.v == 0L) continue
        applyCarry(out, i, delta, thresholdBp)
    }
    return out
}

/**
 * Перенос одной разницы [delta] из части [from] в следующие части списка [out] с позиции `from + 1`
 * по [until] включительно. [sameMonthEnd] это последняя часть месяца исходной части: небольшая разница
 * уходит одной следующей части, только пока она в том же месяце; за границей месяца разница делится
 * по дням, как крупная.
 *
 * Список меняется на месте: экономия увеличивает `carryIn` получателей, перерасход увеличивает их `cut`.
 * Собственные лимиты `allotted` не трогаются, поэтому сумма частей остаётся равной уровню.
 */
internal fun applyCarry(
    out: MutableList<MonthPart>,
    from: Int,
    delta: Kop,
    thresholdBp: Bp,
    until: Int = out.lastIndex,
    sameMonthEnd: Int = until,
) {
    if (from < 0 || from >= until) return
    val targets = (from + 1..until).toList()
    // Небольшая разница идёт одной следующей части того же месяца, крупная или за границей месяца
    // делится по дням между всеми оставшимися частями до узкого месяца.
    val next = out[from + 1]
    val need = kotlin.math.abs(delta.v)
    val sameMonth = from + 1 <= sameMonthEnd
    val small = sameMonth && need <= next.limit.v * thresholdBp.v / 10_000
    val weights = targets.map { t -> if (small) (if (t == from + 1) 1 else 0) else out[t].days }
    val shares = Engine.splitKop(Kop(need), weights)
    if (delta.v > 0L) {
        targets.forEachIndexed { k, j ->
            val add = shares[k].v
            if (add != 0L) out[j] = out[j].copy(carryIn = Kop(out[j].carryIn.v + add))
        }
    } else {
        var rest = 0L
        targets.forEachIndexed { k, j ->
            val want = shares[k].v + rest
            // Доступный лимит периода не опускается ниже нуля: урезаем ровно то, что в нём есть.
            val cut = minOf(want, out[j].limit.v)
            if (cut != 0L) out[j] = out[j].copy(cut = Kop(out[j].cut.v + cut))
            rest = want - cut
        }
    }
}

/**
 * Перенос разницы по частям всего плана слева направо: от закрытой части её экономия или перерасход
 * размазываются по дням до конца узкого месяца (в том числе по частям следующих месяцев), поэтому
 * граница месяца перенос не режет. Закрытый месяц с остатком или перерасходом отдаёт разницу
 * следующим месяцам, а перерасход открытой части, не поместившийся в её месяц, урезает следующие.
 *
 * [narrowEnds] это индекс месяца, до конца которого идёт перенос для месяца с тем же индексом.
 * Части идут в хронологическом порядке: к началу части в ней уже учтены переносы прошлых частей.
 */
internal fun applyCarryAcross(
    months: List<MonthBudget>,
    narrowEnds: List<Int>,
    ops: List<Op>,
    corrections: Map<Date, Kop>,
    correctionThrough: Map<Date, Date>,
    frozen: Set<Date>,
    today: Date,
    thresholdBp: Bp,
): List<MonthBudget> {
    if (months.isEmpty()) return months
    val flat = ArrayList<MonthPart>()
    val monthOf = ArrayList<Int>()
    val first = IntArray(months.size)
    val last = IntArray(months.size)
    months.forEachIndexed { mi, m ->
        first[mi] = flat.size
        m.parts.forEach { p ->
            flat += p
            monthOf += mi
        }
        last[mi] = flat.size - 1
    }
    if (flat.isEmpty()) return months
    for (pos in flat.indices) {
        val p = flat[pos]
        val mi = monthOf[pos]
        val spent = partSpentOn(
            p, p.limit, ops,
            corrections[p.start] ?: Kop(0), correctionThrough[p.start], today,
        )
        val closed = p.start in frozen
        // Закрытая часть переносит всю разницу, открытая только видимый перерасход: экономия ждёт снимка.
        val delta = if (closed) Kop(p.limit.v - spent.v) else Kop(minOf(p.limit.v - spent.v, 0L))
        if (delta.v == 0L) continue
        val endMonth = narrowEnds.getOrElse(mi) { mi }.coerceIn(mi, months.lastIndex)
        applyCarry(flat, pos, delta, thresholdBp, until = last[endMonth], sameMonthEnd = last[mi])
    }
    return months.mapIndexed { mi, m ->
        if (last[mi] < first[mi]) m else m.copy(parts = flat.subList(first[mi], last[mi] + 1).toList())
    }
}
