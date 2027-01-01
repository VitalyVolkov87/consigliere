package com.wolfpaw.consigliere.core.series

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.model.AccountId
import com.wolfpaw.consigliere.core.model.DisplayList
import com.wolfpaw.consigliere.core.model.OpKind
import com.wolfpaw.consigliere.core.model.Profile
import com.wolfpaw.consigliere.core.model.SeriesAction
import com.wolfpaw.consigliere.core.model.SeriesException
import com.wolfpaw.consigliere.core.model.SeriesId
import com.wolfpaw.consigliere.core.model.SeriesVersion
import com.wolfpaw.consigliere.core.model.orderedForDisplay

/**
 * Одно вхождение серии: что и когда случится по правилам версий и исключений.
 *
 * [originalDate] это ключ вхождения: он не меняется ни при переносе, ни при замене суммы. По нему
 * исключение находит своё вхождение и по нему же записанная человеком сумма (факт) привязывается
 * к нужному дню. [date] это дата, которую человек видит: после переноса она другая.
 */
data class SeriesEntry(
    val seriesId: SeriesId,
    val originalDate: Date,
    val date: Date,
    val kind: OpKind,
    val amount: Kop,
    val categoryId: String,
    val categoryName: String,
    val note: String,
    val account: AccountId,
    /** Счёт-получатель перевода; у траты и дохода null (решение владельца 02.12, пункт 17). */
    val to: AccountId? = null,
    /** Как считается сумма перевода: фиксированная или по разрыву месяца получателя. */
    val mode: com.wolfpaw.consigliere.core.model.SeriesAmountMode =
        com.wolfpaw.consigliere.core.model.SeriesAmountMode.FIXED,
    /** Погашение кредитной карты по расписанию: [to] это карта. */
    val payCard: Boolean = false,
) {
    /** Ссылка на вхождение: серия и её исходная дата. По ней лежит записанная сумма. */
    val ref: String get() = "series:${seriesId.v}:$originalDate"
}

/**
 * Развёртывание серии в даты. Считается из версий и исключений, второго правила нет.
 *
 * Сетка месяцев одна на версию: [SeriesVersion.anchorMonth] плюс шаги по [SeriesVersion.everyMonths].
 * День берётся из версии и зажимается к последнему дню месяца: 31-е в феврале это 28-е, а в марте
 * снова 31-е. Если две версии покрывают одну исходную дату, действует та, у которой [SeriesVersion.validFrom]
 * позже: так закрытая версия не спорит с открытой.
 *
 * Исключение ищет вхождение по исходной дате и не двигает соседей: перенос с 5-го на 7-е оставляет
 * ключ на 5-м. Отбор идёт по видимой дате [SeriesEntry.date], поэтому перенесённое вхождение попадает
 * в тот месяц, где человек его видит, а не в месяц исходной даты.
 */
fun seriesEntries(
    versions: List<SeriesVersion>,
    exceptions: List<SeriesException>,
    seriesId: SeriesId,
    from: Date,
    until: Date,
): List<SeriesEntry> {
    if (from > until) return emptyList()
    val mine = versions.filter { it.seriesId == seriesId }.sortedBy { it.validFrom }
    if (mine.isEmpty()) return emptyList()
    val changes = exceptions.filter { it.seriesId == seriesId }
    val last = changes.filter { it.replacementDate?.let { d -> d in from..until } == true }
        .fold(until) { end, change -> maxOf(end, change.originalDate) }
    val untilMonth = last.ym.next()
    val placed = LinkedHashMap<Date, SeriesVersion>()
    // Свой шаг в днях считается от даты первой записи серии: так сетка не сдвигается коротким
    // месяцем, и 45 дней остаются 45 днями (решение владельца 01.12, `B-219`).
    val firstDate = mine.first().validFrom
    mine.forEach { version ->
        val everyDays = version.everyDays
        if (everyDays != null) {
            var date = firstDate
            while (date <= last.ym.last) {
                val inside = date >= version.validFrom &&
                    (version.untilExclusive == null || date < version.untilExclusive) &&
                    activeVersion(mine, date) == version
                if (inside) placed[date] = version
                date = date.plusDays(everyDays.toLong())
            }
            return@forEach
        }
        var ym = version.anchorMonth
        while (ym <= untilMonth && (version.untilExclusive == null || ym.first < version.untilExclusive)) {
            val step = monthsBetween(version.anchorMonth, ym)
            if (step % version.everyMonths == 0) {
                val date = ym.day(version.day)
                val inside = date >= version.validFrom &&
                    (version.untilExclusive == null || date < version.untilExclusive) &&
                    activeVersion(mine, date) == version
                if (inside) placed[date] = version
            }
            ym = ym.next()
        }
    }
    val byKey = resolvedExceptions(placed.keys, changes)
    val entries = placed.mapNotNull { (originalDate, version) ->
        val entry = SeriesEntry(
            seriesId = seriesId,
            originalDate = originalDate,
            date = originalDate,
            kind = version.kind,
            amount = version.amount,
            categoryId = version.categoryId,
            categoryName = version.categoryName,
            note = version.note,
            account = version.accountId,
            to = version.to,
            mode = version.mode,
            payCard = version.payCard,
        )
        when (val change = byKey[originalDate]) {
            null -> entry
            else -> when (change.action) {
                SeriesAction.SKIP -> null
                SeriesAction.REPLACE -> entry.copy(
                    date = change.replacementDate ?: entry.date,
                    amount = change.amount ?: entry.amount,
                    note = change.note ?: entry.note,
                )
            }
        }
    }

    return entries
        .filter { it.date >= from && it.date <= until }
        .sortedWith(compareBy({ it.date }, { it.originalDate }))
}

/** Версии одной серии по возрастанию даты начала: так видно, какая из них действует сейчас. */
fun versionsOf(versions: List<SeriesVersion>, seriesId: SeriesId): List<SeriesVersion> =
    versions.filter { it.seriesId == seriesId }.sortedBy { it.validFrom }

/**
 * Версия, действующая на исходную дату [on]: последняя с началом не позже неё, если её срок ещё не кончился.
 * null значит, что в эту дату серия не действует.
 */
fun activeVersion(versions: List<SeriesVersion>, seriesId: SeriesId, on: Date): SeriesVersion? =
    activeVersion(versionsOf(versions, seriesId), on)

private fun activeVersion(sorted: List<SeriesVersion>, on: Date): SeriesVersion? =
    sorted.lastOrNull { on >= it.validFrom && (it.untilExclusive == null || on < it.untilExclusive) }

/**
 * Что не так с версиями: null значит, можно сохранять.
 *
 * На одну исходную дату действует не больше одной версии. Две открытые версии одной серии означали бы
 * две суммы на один день, и какая из них верна, приложение угадывать не должно.
 */
fun seriesVersionProblem(versions: List<SeriesVersion>): String? {
    versions.groupBy { it.seriesId }.forEach { (seriesId, list) ->
        val sorted = list.sortedBy { it.validFrom }
        sorted.zipWithNext().forEach { (before, after) ->
            if (before.untilExclusive == null || before.untilExclusive > after.validFrom) {
                return "у серии ${seriesId.v} две версии на дату ${after.validFrom}: " +
                    "предыдущая должна кончиться не позже"
            }
        }
    }
    return null
}

/** Вхождения одной серии с видимыми датами в промежутке [from]..[until]. */
fun Profile.seriesEntries(seriesId: SeriesId, from: Date, until: Date): List<SeriesEntry> =
    seriesEntries(seriesVersions, seriesExceptions, seriesId, from, until)

/** Вхождения всех серий профиля: серия бесконечна, а расчёт идёт до своего горизонта. */
fun Profile.seriesEntries(from: Date, until: Date): List<SeriesEntry> =
    seriesVersions.map { it.seriesId }.distinct()
        .flatMap { id -> seriesEntries(seriesVersions, seriesExceptions, id, from, until) }
        .sortedWith(compareBy({ it.date }, { it.seriesId.v }, { it.originalDate }))

/** Серии профиля по порядку первого появления: подпись и порядок строк на экране. */
fun Profile.seriesIds(): List<SeriesId> = seriesVersions.map { it.seriesId }.distinct()

/** Серии в порядке отображения, который человек задал в «Данных» (`B-585`). Расчёт порядок не меняет. */
fun Profile.seriesIdsInDisplayOrder(): List<SeriesId> =
    orderedForDisplay(seriesIds(), displayOrder[DisplayList.SERIES]) { it.v }

/** Версия серии с самым первым началом: по ней берутся подпись и вид для списка. */
fun Profile.seriesFirstVersion(seriesId: SeriesId): SeriesVersion? =
    versionsOf(seriesVersions, seriesId).firstOrNull()

/**
 * Новый номер серии. Не берётся из дневника: у двух серий подряд с пустым дневником номера разные.
 *
 * Номер берётся следующим за всеми занятыми, а не первым свободным: номер удалённой серии мог остаться
 * в записанных суммах, и новая серия не должна унаследовать чужие записи.
 */
fun newSeriesId(profile: Profile): SeriesId {
    // Записанные суммы тоже помнят номер серии: удалённая серия не должна его отдать новой.
    val recorded = profile.facts.mapNotNull { fact ->
        if (!fact.ref.startsWith("series:")) return@mapNotNull null
        fact.ref.removePrefix("series:").substringBefore(':').takeIf { it.isNotBlank() }
    }
    val known = (profile.seriesVersions.map { it.seriesId.v } + profile.seriesExceptions.map { it.seriesId.v } + recorded)
        .distinct()
    val used = known.toSet()
    val numbers = known.mapNotNull { id ->
        if (id.startsWith(SERIES_PREFIX)) id.removePrefix(SERIES_PREFIX).toIntOrNull() else null
    }
    var n = (numbers.maxOrNull() ?: 0) + 1
    while (SERIES_PREFIX + n in used) n += 1
    return SeriesId(SERIES_PREFIX + n)
}

/** Начало номера новой серии в файле. */
private const val SERIES_PREFIX: String = "series-"

private fun monthsBetween(a: YearMonth, b: YearMonth): Int = (b.y - a.y) * 12 + (b.m - a.m)

/** После смены числа сохраняем пропуск или замену единственного платежа месяца. */
internal fun resolvedExceptions(dates: Set<Date>, changes: List<SeriesException>): Map<Date, SeriesException> {
    if (changes.isEmpty()) return emptyMap()
    val result = changes.associateBy { it.originalDate }.toMutableMap()
    for (change in changes) {
        if (change.originalDate in dates || change.replacementDate != null) continue
        val target = dates.singleOrNull { it.ym == change.originalDate.ym && it !in result } ?: continue
        result[target] = change
    }
    return result
}

/** Дальняя серия доступна для правки даже при коротком или заблокированном прогнозе. */
fun Profile.nextSeriesEntry(id: SeriesId, today: Date, horizon: Date): SeriesEntry? {
    val versions = versionsOf(seriesVersions, id)
    if (versions.isEmpty()) return null
    val current = seriesEntries(id, today, horizon).firstOrNull()
    if (current != null) return current
    val last = versions.last()
    val start = maxOf(today, last.validFrom, last.anchorMonth.first)
    val steps = seriesExceptions.count { it.seriesId == id } + 1L
    val span = last.everyDays?.toLong() ?: (31L * last.everyMonths)
    val end = start.plusDays((span * steps + 31L).coerceAtMost(36600L))
    return seriesEntries(id, today, end).firstOrNull()
}
