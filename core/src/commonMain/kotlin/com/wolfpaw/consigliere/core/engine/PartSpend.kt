package com.wolfpaw.consigliere.core.engine

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.divRound
import com.wolfpaw.consigliere.core.model.Op
import com.wolfpaw.consigliere.core.model.OpKind

/**
 * Расход части месяца (FIN-UNKNOWN-SPEND): норма, поправка сверки, записанные траты и нераспределённый остаток.
 * Сумма записей и «Без категории» всегда дают [total] - один и тот же расход не считается дважды.
 */
data class PartSpend(
    val allotted: Kop,
    /** Поправка к расходу части: плюс - потрачено больше нормы, минус - меньше. */
    val correction: Kop,
    /** Записанные человеком траты этой части. */
    val itemized: Kop,
) {
    /** Расход части: норма плюс поправка. Записи его не меняют. */
    val total: Kop get() = allotted + correction

    /** Нераспределённая часть: «Без категории». Не бывает отрицательной. */
    val unknown: Kop get() = Kop((total.v - itemized.v).coerceAtLeast(0))

    /** Записали больше, чем израсходовано: разница - перерасход части. */
    val overspend: Kop get() = Kop((itemized.v - total.v).coerceAtLeast(0))

    init { require(itemized.v >= 0L) { "записанные траты не отрицательные" } }
}

/**
 * Считает расход части по записям человека. Траты и комиссии уменьшают «Без категории».
 *
 * Запись сверки хранит изменение денег: минус значит, что денег стало меньше, то есть потрачено больше.
 * Поэтому в расход части она идёт с обратным знаком: `корректировка расхода = −сумма записи`.
 * Так плюс в [PartSpend.correction] всегда значит «потрачено больше нормы».
 */
fun partSpend(part: MonthPart, allotted: Kop, ops: List<Op>): PartSpend {
    var itemized = 0L
    var correction = 0L
    ops.forEach { op ->
        if (op.date < part.start || op.date > part.end) return@forEach
        when (op.kind) {
            OpKind.SPEND, OpKind.CARD_CASH, OpKind.FEE -> if (op.amount.v < 0L) itemized += -op.amount.v
            OpKind.RECONCILE -> correction += -op.amount.v
            else -> Unit
        }
    }
    return PartSpend(allotted, Kop(correction), Kop(itemized))
}

/**
 * Расход части на дату [today]: записанные траты и поправка сверки.
 *
 * [limit] это доступный лимит части ([MonthPart.limit]): для сверенной части прожитая норма
 * берётся от него. [through] это день, по который поправка уже содержит записи: до него считаем
 * прожитую норму минус поправку, после него прибавляем только новые записи, иначе одни и те же
 * траты вошли бы дважды (`B-435`). Будущие записи фактом не становятся.
 */
fun partSpentOn(
    part: MonthPart,
    limit: Kop,
    ops: List<Op>,
    correction: Kop,
    through: Date?,
    today: Date,
): Kop {
    if (through != null) {
        val last = minOf(through, part.end, today)
        val days = if (last < part.start) 0 else (last.epochDay - part.start.epochDay + 1).toInt()
        val norm = divRound(limit.v * days, part.days.toLong())
        var after = 0L
        ops.forEach { op ->
            if (op.date <= through || op.date < part.start || op.date > part.end || op.date > today) return@forEach
            when (op.kind) {
                OpKind.SPEND, OpKind.CARD_CASH, OpKind.FEE -> if (op.amount.v < 0L) after += -op.amount.v
                else -> Unit
            }
        }
        return Kop((norm - correction.v + after).coerceAtLeast(0L))
    }
    var sum = 0L
    ops.forEach { op ->
        if (op.date < part.start || op.date > part.end || op.date > today) return@forEach
        when (op.kind) {
            OpKind.SPEND, OpKind.CARD_CASH, OpKind.FEE -> if (op.amount.v < 0L) sum += -op.amount.v
            else -> Unit
        }
    }
    return Kop(sum.coerceAtLeast(0L))
}
