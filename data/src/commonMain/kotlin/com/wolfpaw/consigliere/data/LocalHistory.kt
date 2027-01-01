package com.wolfpaw.consigliere.data

import com.wolfpaw.consigliere.core.*
import com.wolfpaw.consigliere.core.imports.csvMoney
import com.wolfpaw.consigliere.core.model.Op
import com.wolfpaw.consigliere.core.model.Profile
import com.wolfpaw.consigliere.core.finance.FinanceSnapshot
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*

@Serializable
data class RecordedLine(val day: Date, val title: String, val ref: String, val amount: Kop)

@Serializable
data class RecordedMonth(
    val month: YearMonth, val captured: Date, val income: Kop, val payments: Kop, val spent: Kop,
    val budget: Kop, val left: Kop, val closing: Kop, val lines: List<RecordedLine>,
) {
    // В формате 1.0.71 left хранит только доступную для трат сумму, без перерасхода.
    val signedBalance: Kop get() = budget - spent

    companion object {
        fun from(snapshot: FinanceSnapshot, ym: YearMonth, on: Date): RecordedMonth? {
            if (snapshot.blocked || ym >= on.ym || snapshot.asOf != ym.last) return null
            val row = snapshot.months.firstOrNull { it.ym == ym }?.row ?: return null
            val lines = snapshot.calendar.entries.filter { it.date.ym == ym && it.amount.v != 0L }
                .map { RecordedLine(it.date, it.title, it.ref, it.amount) }
            return RecordedMonth(ym, on, row.income, row.payments, row.used, row.cap, row.left, row.closing, lines)
        }
    }
}

data class Revision(val key: String, val stamp: String, val title: String)

interface LocalHistory {
    /** Только постановка в очередь после успешной записи. Остальные вызовы выполняются в фоне. */
    fun record(id: String, before: Profile, after: Profile, date: Date, undo: Boolean = false)
    fun revisions(id: String): List<Revision>
    fun revert(id: String, key: String, current: Profile): Profile?
    fun month(id: String, ym: YearMonth): RecordedMonth?
    fun freeze(id: String, value: RecordedMonth)
    fun forget(id: String)
    val warning: String?
}

internal val historyJson = Json { encodeDefaults = true; explicitNulls = false }

/** Отмена трёхсторонним сравнением. Совпадающие поздние правки не перетираются.
 * Для списков с постоянными id сохраняем все независимые добавления и правки. */
internal fun undoRevision(before: Profile, after: Profile, current: Profile): Profile? {
    fun json(p: Profile) = historyJson.encodeToJsonElement(Profile.serializer(), p).jsonObject
    val old = json(before)
    val edited = json(after)
    val now = json(current).toMutableMap()
    for (field in old.keys + edited.keys) {
        if (field == "mainChanges" || field == "closedParts" || old[field] == edited[field]) continue
        val a = old[field]
        val b = edited[field]
        val c = now[field]
        if (c == b) {
            if (a == null) now.remove(field) else now[field] = a
            continue
        }
        if (a !is JsonArray || b !is JsonArray || c !is JsonArray) return null
        fun indexed(rows: JsonArray): Map<JsonElement, JsonElement>? {
            val result = linkedMapOf<JsonElement, JsonElement>()
            for (row in rows) {
                val key = (row as? JsonObject)?.get("id") ?: return null
                if (result.put(key, row) != null) return null
            }
            return result
        }
        val left = indexed(a) ?: return null
        val right = indexed(b) ?: return null
        val live = indexed(c)?.toMutableMap() ?: return null
        if (left.keys.filter { it in right } != right.keys.filter { it in left }) return null
        for (key in left.keys + right.keys) {
            if (left[key] == right[key]) continue
            if (live[key] != right[key]) return null
            if (key !in left) live.remove(key) else live[key] = left.getValue(key)
        }
        val order = c.mapNotNull { it.jsonObject["id"] }.filter { it in live }.toMutableList()
        for (key in left.keys) if (key !in order && key in live) {
            val next = left.keys.dropWhile { it != key }.firstOrNull { it in order }
            if (next == null) order += key else order.add(order.indexOf(next), key)
        }
        now[field] = JsonArray(order.map { live.getValue(it) })
    }
    return historyJson.decodeFromJsonElement(Profile.serializer(), JsonObject(now))
}

internal fun revisionTitle(a: Profile, b: Profile): String = when {
    a.ops != b.ops -> operationTitle(a, b)
    a.seriesVersions != b.seriesVersions || a.seriesExceptions != b.seriesExceptions -> "Регулярные платежи"
    a.observations != b.observations -> "Сверка счетов"
    a.accounts != b.accounts -> "Счета и карты"
    a.jobs != b.jobs || a.incomes != b.incomes -> "Доходы"
    a.loans != b.loans -> "Кредиты"
    a.oneOffs != b.oneOffs -> "Разовые платежи"
    a.goals != b.goals || a.goalOrder != b.goalOrder -> "Цели"
    a.facts != b.facts -> "Платежи по факту"
    else -> "Изменение профиля"
}

private fun operationTitle(a: Profile, b: Profile): String {
    val old = a.ops.associateBy { it.id }
    val new = b.ops.associateBy { it.id }
    val changes = (old.keys + new.keys).filter { old[it] != new[it] }
    val id = changes.singleOrNull() ?: return if (changes.isEmpty()) "Порядок операций"
        else "Изменено операций · " + changes.size
    val before = old[id]
    val after = new[id]
    val op = after ?: requireNotNull(before)
    fun amount(profile: Profile, item: Op): String {
        val currency = profile.accounts.firstOrNull { it.id == item.account }?.currencyOn(item.date)
        val unit = if (currency == "RUB") "₽" else currency.orEmpty().take(8)
        return (csvMoney(item.amount).removeSuffix(",00") + " " + unit).trimEnd()
    }
    val title = when {
        before == null -> "Новая операция · " + amount(b, op)
        after == null -> "Удаление операции · " + amount(a, op)
        else -> {
            val was = amount(a, before)
            val now = amount(b, after)
            "Правка операции · " + if (was == now) now else "$was → $now"
        }
    }
    val detail = op.note.ifBlank { op.category }.take(40).lines().first().trim()
    return listOf(title, op.date.toString(), detail).filter { it.isNotEmpty() }.joinToString(" · ")
}
