package com.wolfpaw.consigliere.core.engine

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.model.Bp

/**
 * Перенос разницы частей месяца (экономии и перерасхода) в следующие части (FIN-OVERSPEND, `B-543`).
 *
 * Разница это «доступный лимит − потрачено»: плюс значит экономию, минус перерасход. Небольшая разница
 * (модуль не больше [thresholdBp] от доступного лимита следующего периода) идёт в следующий период,
 * крупная делится по дням на все оставшиеся открытые периоды месяца. Сумма долей равна разнице точно.
 *
 * Экономия прибавляется к [MonthPart.carryIn] следующих периодов. Перерасход прибавляется к [MonthPart.cut]
 * и уменьшает доступный лимит [MonthPart.limit] не ниже нуля: «можно потратить минус 1 000 ₽» это не число;
 * если своего лимита не хватило, остаток перерасхода уходит в деньги следующего месяца.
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
 * Перенос одной разницы [delta] из части [from] в следующие за ней части списка [out].
 *
 * Список меняется на месте: экономия увеличивает `carryIn` получателей, перерасход увеличивает их `cut`.
 * Собственные лимиты `allotted` не трогаются, поэтому сумма частей остаётся равной уровню.
 * Непоместившийся остаток перерасхода никуда не записывается: он уже лежит в деньгах месяца поправкой
 * сверки и уходит в деньги следующего месяца.
 */
internal fun applyCarry(out: MutableList<MonthPart>, from: Int, delta: Kop, thresholdBp: Bp) {
    if (from < 0 || from >= out.size - 1) return
    val targets = (from + 1 until out.size).toList()
    // Небольшая разница идёт одной следующей части, крупная делится по дням между всеми оставшимися.
    val next = out[from + 1]
    val need = kotlin.math.abs(delta.v)
    val small = need <= next.limit.v * thresholdBp.v / 10_000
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
