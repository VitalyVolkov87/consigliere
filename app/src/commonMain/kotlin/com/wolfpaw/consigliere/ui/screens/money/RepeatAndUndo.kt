package com.wolfpaw.consigliere.ui.screens.money

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.model.Op
import com.wolfpaw.consigliere.core.model.OpKind
import com.wolfpaw.consigliere.core.model.OpSource
import com.wolfpaw.consigliere.ui.kit.rubText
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

/** Частая трата: название, сумма по умолчанию, категория и счёт последней такой траты (B-606). */
internal data class FrequentSpend(
    val title: String,
    val amount: Kop,
    val note: String,
    val category: String,
    val account: com.wolfpaw.consigliere.core.model.AccountId,
)

/**
 * Плитки частых операций (решение владельца 17.12, `B-606`): до [limit] самых частых трат человека
 * за последние [days] дней. Сумма по умолчанию это сумма последней такой траты.
 */
internal fun frequentSpends(
    ops: List<Op>,
    today: Date,
    days: Int = 90,
    limit: Int = 4,
): List<FrequentSpend> {
    if (limit <= 0) return emptyList()
    val from = today.epochDay - days
    data class Key(val category: String, val note: String, val account: com.wolfpaw.consigliere.core.model.AccountId)
    val count = HashMap<Key, Int>()
    val lastOp = HashMap<Key, Op>()
    ops.forEach { op ->
        if (op.kind != OpKind.SPEND || op.source != OpSource.USER || op.amount.v >= 0L) return@forEach
        if (op.date.epochDay < from || op.date.epochDay > today.epochDay) return@forEach
        val key = Key(op.category.trim(), op.note.trim(), op.account)
        count[key] = (count[key] ?: 0) + 1
        val prev = lastOp[key]
        if (prev == null || compareBy<Op> { it.date.epochDay }.thenBy { it.recordedAt.epochDay }.compare(op, prev) > 0) {
            lastOp[key] = op
        }
    }
    return count.keys
        .sortedWith(
            compareByDescending<Key> { count[it] ?: 0 }
                .thenByDescending { lastOp[it]?.date?.epochDay ?: Long.MIN_VALUE }
                .thenBy { it.category },
        )
        .take(limit)
        .mapNotNull { key ->
            val op = lastOp[key] ?: return@mapNotNull null
            val title = key.note.ifBlank { key.category.ifBlank { "Трата" } }
            FrequentSpend(title, Kop(-op.amount.v), key.note, key.category, key.account)
        }
}
