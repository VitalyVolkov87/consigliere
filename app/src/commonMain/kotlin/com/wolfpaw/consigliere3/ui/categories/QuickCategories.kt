package com.wolfpaw.consigliere3.ui.categories

import com.wolfpaw.consigliere3.core.Date
import com.wolfpaw.consigliere3.core.model.Op
import com.wolfpaw.consigliere3.core.model.OpKind

/**
 * Быстрые плитки категорий в листе записи траты (решение владельца 01.12, `B-144`).
 *
 * До волны в листе стояли все 36 плиток: девять рядов по четыре, при 320 dp и кегле 2,0
 * восемнадцать рядов по две. Плитки занимали почти весь лист, и «Продукты» человек искал глазами
 * каждый раз. Владелец выбрал: восемь самых частых за 90 дней и кнопка «Все категории».
 *
 * Частота считается по числу трат, а не по сумме: человек ищет то, что записывает часто, а не то,
 * на что много тратит. При равенстве вперёд идёт та категория, чья трата была позже.
 *
 * Пустая история это обычное дело первого месяца: тогда первые восемь идут по порядку каталога,
 * и лист выглядит как раньше, только короче.
 */
internal const val QUICK_CATEGORY_LIMIT = 8

/** Сколько дней истории считается частотой. */
internal const val QUICK_CATEGORY_DAYS = 90

/**
 * Восемь частых категорий. [visible] это порядок каталога: им добивается недобор, и он же решает
 * ничьи, если даты совпали.
 */
internal fun quickCategories(
    ops: List<Op>,
    asOf: Date,
    visible: List<String>,
    limit: Int = QUICK_CATEGORY_LIMIT,
): List<String> {
    if (limit <= 0) return emptyList()
    val from = asOf.epochDay - QUICK_CATEGORY_DAYS
    val known = visible.toSet()
    // Категория, дата последней траты и число трат: этого хватает и для отбора, и для порядка.
    val count = HashMap<String, Int>()
    val last = HashMap<String, Long>()
    ops.forEach { op ->
        if (op.kind != OpKind.SPEND) return@forEach
        if (op.date.epochDay < from || op.date.epochDay > asOf.epochDay) return@forEach
        val name = op.category.trim()
        if (name.isEmpty() || name !in known) return@forEach
        count[name] = (count[name] ?: 0) + 1
        val day = op.date.epochDay
        if ((last[name] ?: Long.MIN_VALUE) < day) last[name] = day
    }
    val order = visible.withIndex().associate { it.value to it.index }
    val frequent = count.keys.sortedWith(
        compareByDescending<String> { count[it] ?: 0 }
            .thenByDescending { last[it] ?: Long.MIN_VALUE }
            .thenBy { order[it] ?: Int.MAX_VALUE },
    )
    val picked = frequent.take(limit).toMutableList()
    // Недобор добирается порядком каталога: у нового человека истории ещё нет, а плитки нужны.
    for (name in visible) {
        if (picked.size >= limit) break
        if (name !in picked) picked += name
    }
    return picked.take(limit)
}
