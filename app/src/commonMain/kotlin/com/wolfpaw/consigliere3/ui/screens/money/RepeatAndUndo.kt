package com.wolfpaw.consigliere3.ui.screens.money

import com.wolfpaw.consigliere3.core.Date
import com.wolfpaw.consigliere3.core.Kop
import com.wolfpaw.consigliere3.core.model.Op
import com.wolfpaw.consigliere3.core.model.OpKind
import com.wolfpaw.consigliere3.core.model.OpSource
import com.wolfpaw.consigliere3.ui.kit.rubText
import kotlin.math.abs

/**
 * Повтор прошлой записи и полоса отмены: две мелочи, из которых складывается скорость работы.
 *
 * Частые траты человек вводит почти одинаково: та же категория, тот же счёт, та же сумма.
 * «Как прошлая» подставляет всё это разом, а не заставляет искать запись в ленте и вспоминать числа.
 *
 * Отмена нужна, потому что запись создаётся одним нажатием и промах пальцем не должен стоить
 * похода в ленту: полоса отмены убирает только что созданную запись.
 */

/** Последняя запись человека того же вида на дату не позже [before]. Импорт и сверка не в счёт. */
internal fun lastRepeatable(ops: List<Op>, kind: OpKind, before: Date): Op? =
    ops.filter { it.kind == kind && it.source == OpSource.USER && it.date <= before }
        .maxWithOrNull(compareBy<Op> { it.date.epochDay }.thenBy { it.recordedAt.epochDay })

/** Подпись кнопки повтора: «Повторить: 1 250,50 ₽ · Кофе». Название берётся из записи. */
internal fun repeatLabel(op: Op): String {
    val amount = rubText(Kop(abs(op.amount.v))) + "\u00A0₽"
    val what = op.note.ifBlank { op.category.ifBlank { "запись" } }
    return "Повторить: " + amount + " · " + what
}

/** Полоса отмены: «Записано −450 ₽» и действие «Отменить». */
internal fun undoText(op: Op): String {
    val sign = if (op.amount.v < 0L) "−" else "+"
    val what = op.note.ifBlank { op.category.ifBlank { "запись" } }
    return "Записано $sign" + rubText(Kop(abs(op.amount.v))) + "\u00A0₽ · " + what
}
