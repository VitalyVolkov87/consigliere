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

/** Наблюдение хранит фактический остаток банка. Позднейшие движения в него ещё не входили. */
internal fun Profile.recordEntry(op: Op, includedInCheck: Boolean): Profile {
    return copy(ops = ops + op).trackCheck(op, includedInCheck)
}

private fun Profile.trackCheck(op: Op, includedInCheck: Boolean): Profile {
    if (op.kind != OpKind.SPEND && op.kind != OpKind.INCOME) return this
    val check = observations.filter { it.account == op.account && it.date == op.date }
        .maxWithOrNull(observationOrder)?.takeIf { it.afterPayments } ?: return this
    if (includedInCheck) return this.withPostings(op.date, mapOf(op.postingId to true))
    val ref = when {
        op.kind == OpKind.INCOME -> "financeincome:"
        accounts.any { it.id == op.account && it.kind == Account.Kind.CREDIT_CARD } -> "cardbuy:"
        else -> "financeop:"
    } + op.id.v
    return this.copy(observations = observations.map {
        if (it !== check) it else it.copy(pendingMoves = it.pendingMoves + (ref to op.amount))
    })
}

/** При отмене, удалении и правке не оставляем прежнюю сумму внутри сверки. */
internal fun Profile.changeEntry(old: Op, replacement: Op?): Profile {
    if (old.kind != OpKind.SPEND && old.kind != OpKind.INCOME) {
        return copy(ops = ops.mapNotNull { if (it.id == old.id) replacement else it })
    }
    var later = false
    val cleaned = observations.map { obs ->
        if (obs.date != old.date || obs.account != old.account) return@map obs
        val rest = obs.pendingMoves.filterKeys { postingKey(it) != old.postingId }
        if (rest.size == obs.pendingMoves.size) return@map obs
        later = true
        obs.copy(pendingMoves = rest)
    }
    val base = copy(
        observations = cleaned,
        postingMarks = postingMarks.filterNot { it.id == old.postingId && it.day == old.date },
    )
    val updated = ops.mapNotNull { if (it.id == old.id) replacement else it }
    if (replacement == null) return base.copy(ops = updated)
    if (replacement.date == old.date && replacement.account == old.account && replacement.amount == old.amount) {
        return copy(ops = updated)
    }
    val moved = replacement.date != old.date || replacement.account != old.account
    val included = moved && replacement.date < replacement.recordedAt
    if (!moved && !later) return copy(ops = updated)
    val profile = if (moved) base else base.copy(postingMarks = postingMarks)
    return profile.copy(ops = updated).trackCheck(replacement, included)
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
