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

/** Полный месяц определяется непрерывным покрытием, в том числе несколькими снимками. */
internal fun completedMonthCap(profile: Profile, month: com.wolfpaw.consigliere.core.YearMonth,
    parts: List<ClosedPart>): com.wolfpaw.consigliere.core.Kop? {
    var next = maxOf(month.first, profile.startDate)
    for (part in parts.sortedBy { it.start }) {
        if (part.start != next || part.end.ym != month || part.end < part.start || part.allotted.v < 0L) return null
        next = part.end.plusDays(1)
    }
    if (next != month.next().first || parts.isEmpty()) return null
    return parts.firstOrNull { it.end == month.last }?.monthCap?.takeIf { it.v >= 0L }
        ?: com.wolfpaw.consigliere.core.Kop(parts.sumOf { it.allotted.v })
}

/** Запуск не может заменить записанный отрезок, даже если получил устаревшую подборку. */
fun Profile.withNewClosures(incoming: List<ClosedPart>): Profile {
    val result = closedParts.toMutableList()
    for (part in incoming) {
        if (part.start > part.end || part.start.ym != part.end.ym || part.allotted.v < 0L ||
            part.start < startDate || part.end >= part.closedAt) continue
        if (result.none { it.start <= part.end && part.start <= it.end }) result += part
    }
    return if (result.size == closedParts.size) this else copy(closedParts = result)
}
