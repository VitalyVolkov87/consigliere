package com.wolfpaw.consigliere.core.finance

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.model.DayOrder
import com.wolfpaw.consigliere.core.model.Profile

private val occurrence = Regex(""":\d{4}-\d{2}(-\d{2})?$""")

/** Дата в ссылке обозначает вхождение. Разовые операции сохраняют полный идентификатор. */
internal fun orderKey(ref: String): String = when {
    ref.startsWith("oneoff:op:") -> ref.removePrefix("oneoff:")
    ref.startsWith("cover:") -> ref.removePrefix("cover:")
    ref.startsWith("financeop:") || ref.startsWith("financeincome:") || ref.startsWith("cardbuy:") ||
        ref.startsWith("cardcash:") -> "op:" + ref.substringAfter(':')
    else -> ref
}

private fun recurringKey(ref: String): String {
    val key = orderKey(ref)
    return when (key.substringBefore(':')) {
        "loan", "loanprepay", "salary", "advance", "income", "pension", "bill", "series",
        "bonus", "cardmin", "cardgoal", "goal", "interest", "cashback" -> key.replace(occurrence, "")
        "cardpay" -> if (key.startsWith("cardpay:series:")) key.replace(occurrence, "") else key
        else -> key
    }
}

fun Profile.withDayOrder(day: Date, refs: List<String>, repeat: Boolean): Profile {
    val keys = refs.map(::orderKey).distinct()
    require(keys.size >= 2)
    val existing = dayOrders.filterNot { it.from == day && (it.repeat == repeat || repeat) }
    return copy(dayOrders = existing + DayOrder(day, repeat, keys))
}

/** Позднее правило меняет места только своих строк. Исключение на день применяется последним. */
internal fun Profile.dayRanks(day: Date, refs: List<String>): Map<String, Int> {
    if (dayOrders.isEmpty()) return emptyMap()
    val keys = refs.map(::orderKey).distinct().toMutableList()
    var matched = false
    val rules = dayOrders.filter { if (it.repeat) it.from <= day else it.from == day }
        .sortedWith(compareBy<DayOrder> { !it.repeat }.thenBy { it.from })
    for (rule in rules) {
        fun id(key: String) = if (rule.repeat) recurringKey(key) else orderKey(key)
        val rank = rule.refs.map(::id).distinct().withIndex().associate { it.value to it.index }
        val slots = keys.indices.filter { id(keys[it]) in rank }
        if (slots.size < 2) continue
        val sorted = slots.map { keys[it] }.sortedBy { rank[id(it)] }
        slots.forEachIndexed { index, slot -> keys[slot] = sorted[index] }
        matched = true
    }
    return if (matched) keys.withIndex().associate { it.value to it.index } else emptyMap()
}

fun Profile.orderedDayRefs(day: Date, refs: List<String>): List<String> {
    val ranks = dayRanks(day, refs)
    return if (ranks.isEmpty()) refs else refs.sortedBy { ranks[orderKey(it)] ?: Int.MAX_VALUE }
}
