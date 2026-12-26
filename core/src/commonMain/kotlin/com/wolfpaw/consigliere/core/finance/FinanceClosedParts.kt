package com.wolfpaw.consigliere.core.finance

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.model.ClosedPart
import com.wolfpaw.consigliere.core.model.Profile

/**
 * Закрытые части окна снимка, которые ещё не записаны в профиль: часть месяца закончилась
 * раньше [asOf] и её границ ещё нет в [Profile.closedParts]. Снимок хранит уже посчитанную долю
 * части, чтобы прошлое не пересчитывалось после новых правок. Будущие части и части,
 * закончившиеся сегодня, не закрываются.
 */
fun financePendingClosedParts(
    profile: Profile,
    snapshot: FinanceSnapshot,
    asOf: Date,
): List<ClosedPart> {
    if (snapshot.blocked) return emptyList()
    val known = profile.closedParts.mapTo(HashSet()) { it.start to it.end }
    return snapshot.priorClosed.filter { (it.start to it.end) !in known } + snapshot.months
        .flatMap { it.parts }
        .filter { it.end < asOf && (it.start to it.end) !in known }
        .sortedBy { it.start }
        .distinctBy { it.start }
        .map { ClosedPart(start = it.start, end = it.end, allotted = it.allotted, closedAt = asOf) }
}
