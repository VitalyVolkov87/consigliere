package com.wolfpaw.consigliere.ui.screens.money

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.finance.changePayment
import com.wolfpaw.consigliere.core.finance.matchesPayment
import com.wolfpaw.consigliere.core.model.*

/** Банк может назвать одну запись по-разному в зависимости от вида счёта. */
internal val Op.postingId: String get() = "op:" + id.v

internal fun postingKey(ref: String): String = when (ref.substringBefore(':')) {
    "cardpay" -> if (ref.startsWith("cardpay:series:")) ref else "op:" + ref.substringAfter(':')
    "financeop", "financeincome", "cardbuy", "cardcash" -> "op:" + ref.substringAfter(':')
    "oneoff" -> if (ref.startsWith("oneoff:op:")) ref.removePrefix("oneoff:") else ref
    "cover" -> ref.removePrefix("cover:")
    else -> ref
}

internal fun Profile.postedOn(day: Date): Set<String> =
    postingMarks.filter { it.day == day && it.posted }.mapTo(hashSetOf()) { it.id }

internal fun Profile.withPostings(day: Date, changes: Map<String, Boolean>): Profile {
    if (changes.isEmpty()) return this
    val before = postingMarks.filter { it.day == day }.associateBy { it.id }
    return copy(postingMarks = postingMarks.filterNot { it.day == day && it.id in changes } +
        changes.map { (id, done) -> PostingMark(id, day, done, before[id]?.from) })
}

internal data class PostingTarget(val id: String, val date: Date, val title: String, val flow: Flow? = null)

internal fun FeedLine.target(): PostingTarget? {
    val op = when (this) {
        is FeedLine.Recorded -> op
        is FeedLine.RecordedCash -> if (first) op else return null
        is FeedLine.Planned -> return PostingTarget(flow.ref, flow.date, flow.title, flow)
        else -> return null
    }
    if (op.kind == OpKind.RECONCILE) return null
    return PostingTarget(op.postingId, op.date, op.category.ifBlank { op.note.ifBlank { "Операция" } })
}

/** У обычной галочки нет денежного эффекта. Только снятие в прошлом переносит исполнение. */
internal fun Profile.togglePosting(item: PostingTarget, today: Date): Profile {
    if (item.date > today) return this
    val id = item.id
    if (item.date == today) return withPostings(today, mapOf(id to (id !in postedOn(today))))
    val old = postingMarks.lastOrNull { it.id == id && it.day == item.date }
    val shifted = when {
        item.flow == null -> copy(ops = ops.map {
            if (it.postingId == id && it.date == item.date) it.copy(date = today) else it
        })
        id.startsWith("cardpay:series:") || (id.startsWith("series:") && item.flow.kind == FlowKind.TRANSFER) -> {
            val date = Date.parse(id.substringAfterLast(':'))
            val key = SeriesId(id.removePrefix("cardpay:").removePrefix("series:").substringBeforeLast(':'))
            val rest = seriesExceptions.filterNot { it.seriesId == key && it.originalDate == date }
            val prev = seriesExceptions.firstOrNull { it.seriesId == key && it.originalDate == date }
            val change = prev?.copy(action = SeriesAction.REPLACE, replacementDate = today)
                ?: SeriesException(key, date, SeriesAction.REPLACE, replacementDate = today)
            copy(seriesExceptions = rest + change)
        }
        id.startsWith("financecardpay:") -> copy(oneOffs = oneOffs.map {
            if (it.id.v == id.substringAfter(':')) it.copy(date = today) else it
        })
        else -> {
            val fact = facts.lastOrNull { it.matchesPayment(id, item.date) }
                ?: Fact(id, item.date, item.flow.amount, recordedAt = today)
            changePayment(id, item.date, fact.copy(movedTo = today, recordedAt = today))
        }
    }
    return shifted.copy(
        postingMarks = postingMarks.filterNot { it.id == id && (it.day == item.date || it.day == today) } +
            PostingMark(id, today, false, old?.from ?: item.date),
        observations = observations.map { obs ->
            if (obs.date != item.date || obs.pendingMoves.keys.none { postingKey(it) == id }) obs
            else obs.copy(pendingMoves = obs.pendingMoves.filterKeys { postingKey(it) != id })
        },
        closedParts = closedParts.filter { it.end < item.date },
    )
}
