package com.wolfpaw.consigliere.core.engine

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.model.Op
import com.wolfpaw.consigliere.core.model.OpKind

/**
 * Потрачено части месяца (решение владельца 17.12, B-600: «потрачено это потрачено»):
 * записанные траты плюс строки «Без категории» сверки по дням этой части. Нормы прожитых дней
 * и поправок частей нет: часть не тратит свой лимит по умолчанию, она тратит только записи.
 */

/** Записанные человеком траты части на дату [today] включительно: трата, комиссия, снятие. */
fun partItemizedOn(part: MonthPart, ops: List<Op>, today: Date): Kop {
    var sum = 0L
    ops.forEach { op ->
        if (op.date < part.start || op.date > part.end || op.date > today) return@forEach
        when (op.kind) {
            OpKind.SPEND, OpKind.CARD_CASH, OpKind.FEE -> if (op.amount.v < 0L) sum += -op.amount.v
            else -> Unit
        }
    }
    return Kop(sum)
}

/** «Без категории» части на дату [today]: расход строк сверки по дням, доход тратой не считается. */
fun partUnknownOn(part: MonthPart, moves: Map<Date, Kop>, today: Date): Kop {
    var sum = 0L
    moves.forEach { (d, amount) ->
        if (d >= part.start && d <= part.end && d <= today && amount.v < 0L) sum += -amount.v
    }
    return Kop(sum)
}

/**
 * Потрачено части на дату [today]: записанные траты плюс расход «Без категории» этой части.
 * Норма прожитых дней не входит (волна 336, B-600).
 */
fun partSpentOn(
    part: MonthPart,
    ops: List<Op>,
    moves: Map<Date, Kop>,
    today: Date,
): Kop = Kop(partItemizedOn(part, ops, today).v + partUnknownOn(part, moves, today).v)
