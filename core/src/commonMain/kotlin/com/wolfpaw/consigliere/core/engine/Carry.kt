package com.wolfpaw.consigliere.core.engine

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.model.Bp

/**
 * Перенос разницы закрытого периода (экономии и перерасхода) в следующие открытые периоды
 * того же месяца (FIN-OVERSPEND, `B-543`).
 *
 * Разница это «выделено − потрачено»: плюс значит экономию, минус перерасход. Небольшая разница
 * (модуль не больше [thresholdBp] от доступного лимита следующего периода) идёт в следующий период,
 * крупная делится по дням на все оставшиеся открытые периоды месяца. Сумма долей равна разнице точно.
 *
 * Экономия идёт тем же путём с плюсом и прибавляется к [MonthPart.carryIn] следующих периодов:
 * собственные лимиты [MonthPart.allotted] и бюджет месяца не меняются, иначе экономия считалась бы
 * дважды. Перерасход уменьшает собственный лимит [MonthPart.allotted] не ниже нуля, а что не поместилось,
 * уходит в деньги следующего месяца. Уровень от переноса не меняется: он меняется только новой
 * записью человека (FIN-LEVEL).
 *
 * @param deltas разница по началу периода: плюс экономия, минус перерасход.
 * @param frozen начала закрытых периодов: их лимит уже зафиксирован снимком, трогать его нельзя.
 */
fun carryParts(
    parts: List<MonthPart>,
    deltas: Map<Date, Kop>,
    thresholdBp: Bp,
    frozen: Set<Date> = emptySet(),
): List<MonthPart> {
    if (parts.size < 2 || deltas.isEmpty()) return parts
    val out = parts.toMutableList()
    for (i in 0 until out.size - 1) {
        val delta = deltas[out[i].start] ?: continue
        if (delta.v == 0L) continue
        val targets = (i + 1 until out.size).filter { out[it].start !in frozen }
        if (targets.isEmpty()) continue
        // Правило порога прежнее: небольшая разница идёт одной следующей части, крупная делится по дням.
        // Замороженная следующая часть порог не считает: разница сразу раскладывается по открытым.
        val nextOpen = out[i + 1].start !in frozen
        val need = kotlin.math.abs(delta.v)
        val small = nextOpen && need <= out[i + 1].limit.v * thresholdBp.v / 10_000
        val weights = targets.map { t -> if (small) (if (t == i + 1) 1 else 0) else out[t].days }
        val shares = Engine.splitKop(Kop(need), weights)
        if (delta.v > 0L) {
            // Экономия не поднимает свои лимиты частей и бюджет месяца: она становится переносом.
            targets.forEachIndexed { k, j ->
                val add = shares[k].v
                if (add != 0L) out[j] = out[j].copy(carryIn = Kop(out[j].carryIn.v + add))
            }
        } else {
            var rest = 0L
            targets.forEachIndexed { k, j ->
                val want = shares[k].v + rest
                // Доступный лимит периода не опускается ниже нуля: сначала свой лимит, потом перенос.
                val cut = minOf(want, out[j].limit.v.coerceAtLeast(0L))
                val fromAllot = minOf(cut, out[j].allotted.v.coerceAtLeast(0L))
                val fromCarry = cut - fromAllot
                out[j] = out[j].copy(
                    allotted = Kop(out[j].allotted.v - fromAllot),
                    carryIn = Kop(out[j].carryIn.v - fromCarry),
                )
                rest = want - cut
            }
            // rest не поместился ни в один период месяца: он остаётся в деньгах и уходит в следующий месяц.
        }
    }
    return out
}
