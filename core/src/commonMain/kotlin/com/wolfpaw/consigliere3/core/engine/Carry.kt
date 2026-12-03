package com.wolfpaw.consigliere3.core.engine

import com.wolfpaw.consigliere3.core.Date
import com.wolfpaw.consigliere3.core.Kop
import com.wolfpaw.consigliere3.core.model.Bp

/**
 * Перенос перерасхода закрытого периода в следующие периоды того же месяца (FIN-OVERSPEND).
 *
 * Правило: перерасход не исчезает, но и не превращается в отрицательный лимит. Небольшой перерасход
 * (модуль не больше [thresholdBp] от лимита следующего периода) вычитается из следующего периода,
 * крупный делится по дням на все оставшиеся периоды месяца. Лимит каждого периода уменьшается
 * не ниже нуля: «можно потратить минус 1 000 ₽» это не число. Что не поместилось в периоды месяца,
 * уходит в деньги следующего месяца: эта же разница уже лежит в деньгах месяца поправкой сверки,
 * поэтому в лимитах она второй раз не показывается.
 *
 * Экономия закрытого периода остаётся в деньгах и лимиты будущих периодов вверх не увеличивает:
 * потратил меньше, значит эти деньги просто остались, а не стали разрешением тратить больше.
 *
 * Уровень от переноса не меняется: он меняется только новой записью человека (FIN-LEVEL).
 *
 * @param corrections поправка денег по началу периода: минус значит, что потрачено больше нормы.
 * @param frozen начала закрытых периодов: их лимит уже зафиксирован снимком, трогать его нельзя.
 */
fun carryParts(
    parts: List<MonthPart>,
    corrections: Map<Date, Kop>,
    thresholdBp: Bp,
    frozen: Set<Date> = emptySet(),
): List<MonthPart> {
    if (parts.size < 2 || corrections.isEmpty()) return parts
    val out = parts.toMutableList()
    for (i in 0 until out.size - 1) {
        val delta = corrections[out[i].start] ?: continue
        // Экономия остаётся в деньгах: лимиты будущих периодов вверх она не увеличивает.
        if (delta.v >= 0L) continue
        val need = -delta.v
        val targets = (i + 1 until out.size).filter { out[it].start !in frozen }
        if (targets.isEmpty()) continue
        // Правило порога прежнее: небольшая разница идёт одной следующей части, крупная делится по дням.
        // Замороженная следующая часть порог не считает: разница сразу раскладывается по открытым.
        val nextOpen = out[i + 1].start !in frozen
        val small = nextOpen && need <= kotlin.math.abs(out[i + 1].allotted.v) * thresholdBp.v / 10_000
        val weights = targets.map { t -> if (small) (if (t == i + 1) 1 else 0) else out[t].days }
        val shares = Engine.splitKop(Kop(need), weights)
        var rest = 0L
        targets.forEachIndexed { k, j ->
            val want = shares[k].v + rest
            // Лимит периода не опускается ниже нуля: остаток перерасхода идёт дальше, а не в минус.
            val cut = minOf(want, out[j].allotted.v.coerceAtLeast(0L))
            out[j] = out[j].copy(allotted = Kop(out[j].allotted.v - cut))
            rest = want - cut
        }
        // rest не поместился ни в один период месяца: он остаётся в деньгах и уходит в следующий месяц.
    }
    return out
}
