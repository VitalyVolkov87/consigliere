package com.wolfpaw.consigliere3.core.engine

import com.wolfpaw.consigliere3.core.Kop
import com.wolfpaw.consigliere3.core.model.Op
import com.wolfpaw.consigliere3.core.model.OpKind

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
