package com.wolfpaw.consigliere.core.finance

import com.wolfpaw.consigliere.core.*

/** Бюджет и движение денег различны. В частности, покупка в долг занимает лимит,
 * но списание своих денег наступит при погашении карты. */
data class JournalSegment(
    val start: Date, val end: Date, val allotted: Kop, val cash: Kop? = null,
)
data class JournalMovement(
    val opening: Kop, val flows: JournalFlows, val life: Kop, val delta: Kop, val closing: Kop,
    val correction: Kop, val difference: Kop,
)

fun journalFlowsOf(entries: List<FinanceCalendarEntry>): JournalFlows = classifyJournal(
    entries.filterNot { it.ref.startsWith("oneoff:op:") || it.ref.startsWith("financebuy:") }.map { it.move() },
)

/** Сверка со знаком минус уже входит в потраченное. Отдельно показываем её ровно
 * один раз, исключая из остальных трат. Разрыв между исходной выпиской и расчётом
 * сохраняется явно, его нельзя автоматически записывать как банковскую сверку. */
fun journalMovement(opening: Kop, closing: Kop, flows: JournalFlows, life: Kop, cash: Kop?,
                    checks: List<Pair<Date, Kop>>): JournalMovement {
    val delta = closing - opening
    val negative = checks.sumOf { minOf(it.second.v, 0L) }
    val observed = flows.correction + Kop(negative)
    val correction = if (cash == null && checks.isEmpty()) delta - flows.net - flows.otherCash + life + flows.correction
        else observed
    val difference = delta - flows.net - flows.transfer - flows.borrowing - correction + life
    return JournalMovement(opening, flows, life, delta, closing, correction, difference)
}

fun journalPeriods(opening: Kop, closing: Kop, entries: List<FinanceCalendarEntry>,
                   parts: List<JournalSegment>, checks: List<Pair<Date, Kop>>): List<JournalMovement> {
    var running = opening
    return parts.mapIndexed { i, part ->
        val flow = journalFlowsOf(entries.filter { it.date in part.start..part.end })
        val inPart = checks.filter { it.first in part.start..part.end }
        val cash = part.cash ?: (part.allotted - Kop(inPart.sumOf { minOf(it.second.v, 0L) }))
        val end = if (i == parts.lastIndex && part.cash == null) closing else running + flow.net + flow.otherCash - cash
        journalMovement(running, end, flow, part.allotted, part.cash, inPart).also { running = end }
    }
}
