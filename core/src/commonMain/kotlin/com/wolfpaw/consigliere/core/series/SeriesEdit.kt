package com.wolfpaw.consigliere.core.series

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.model.AccountId
import com.wolfpaw.consigliere.core.model.OpKind
import com.wolfpaw.consigliere.core.model.Profile
import com.wolfpaw.consigliere.core.model.SeriesAction
import com.wolfpaw.consigliere.core.model.SeriesAmountMode
import com.wolfpaw.consigliere.core.model.SeriesException
import com.wolfpaw.consigliere.core.model.SeriesId
import com.wolfpaw.consigliere.core.model.SeriesVersion

/**
 * Правки серии: «только эта», «эта и дальше», пропуск вхождения и удаление серии.
 *
 * Ни один случай не переписывает прошлое: «только эта» оставляет исключение на исходной дате,
 * «эта и дальше» закрывает прежнюю версию и открывает новую с выбранной даты. Исключения будущих
 * вхождений при этом остаются на своих датах: они ключуются исходной датой, а не номером версии.
 */

/**
 * «Только эта»: меняет одно вхождение, остальные месяцы считаются по прежним условиям.
 *
 * [originalDate] это ключ вхождения, а не выбранная дата. Перенос с 5-го на 7-е хранится как
 * исключение с ключом 5-го и датой 7-го, поэтому следующее вхождение по-прежнему 5-го.
 * Сумма, дата и заметка необязательны: null значит «как в версии». Если менять нечего, исключение
 * убирается и вхождение возвращается к расчёту.
 */
fun Profile.replaceOccurrence(
    seriesId: SeriesId,
    originalDate: Date,
    date: Date? = null,
    amount: Kop? = null,
    note: String? = null,
): Profile {
    val rest = seriesExceptions.filterNot { it.seriesId == seriesId && it.originalDate == originalDate }
    val moved = date?.takeIf { it != originalDate }
    if (moved == null && amount == null && note == null) return copy(seriesExceptions = rest)
    return copy(
        seriesExceptions = rest + SeriesException(
            seriesId = seriesId,
            originalDate = originalDate,
            action = SeriesAction.REPLACE,
            replacementDate = moved,
            amount = amount,
            note = note,
        ),
    )
}

/** «В этот раз не было»: вхождение убирается, соседние месяцы остаются на своих датах. */
fun Profile.skipOccurrence(seriesId: SeriesId, originalDate: Date): Profile = copy(
    seriesExceptions = seriesExceptions.filterNot { it.seriesId == seriesId && it.originalDate == originalDate } +
        SeriesException(seriesId = seriesId, originalDate = originalDate, action = SeriesAction.SKIP),
)

/**
 * «И дальше»: прежняя версия закрывается датой [from], с неё открывается новая.
 *
 * [from] это исходная дата вхождения, с которого начинаются новые условия. Более поздние версии и дата окончания сохраняются. Исключения не трогаются:
 * изменения отдельных будущих вхождений остаются на своих исходных датах.
 *
 * Не заданные поля берутся из действующей версии. Поэтому правка суммы не сдвигает день и периодичность,
 * а правка дня не сдвигает сетку месяцев: квартальная серия остаётся квартальной.
 */
fun Profile.changeSeriesFrom(
    seriesId: SeriesId,
    from: Date,
    amount: Kop? = null,
    day: Int? = null,
    everyMonths: Int? = null,
    everyDays: Int? = null,
    kind: OpKind? = null,
    categoryId: String? = null,
    categoryName: String? = null,
    note: String? = null,
    account: AccountId? = null,
    to: AccountId? = null,
    mode: SeriesAmountMode? = null,
    payCard: Boolean? = null,
    notBefore: Date? = null,
): Profile {
    val current = activeVersion(seriesVersions, seriesId, from) ?: return this
    // Первую будущую дату разрешено сдвинуть в пределах её месяца, не пересекая другую версию.
    val earlier = day?.let { from.ym.day(it) }
    val start = if (notBefore != null && current.everyDays == null && earlier != null && earlier < from) {
        require(earlier >= notBefore && seriesVersions.none {
            it.seriesId == seriesId && it.validFrom < current.validFrom &&
                (it.untilExclusive == null || it.untilExclusive > earlier)
        }) { "Новый день затрагивает прошлое или другие условия повтора." }
        earlier
    } else from
    val version = SeriesVersion(
        seriesId = seriesId,
        validFrom = start,
        untilExclusive = current.untilExclusive,
        anchorMonth = current.anchorMonth,
        day = day ?: current.day,
        everyMonths = everyMonths ?: current.everyMonths,
        everyDays = everyDays ?: current.everyDays,
        kind = kind ?: current.kind,
        amount = amount ?: current.amount,
        categoryId = categoryId ?: current.categoryId,
        categoryName = categoryName ?: current.categoryName,
        note = note ?: current.note,
        accountId = account ?: current.accountId,
        to = to ?: current.to,
        mode = mode ?: current.mode,
        payCard = payCard ?: current.payCard,
    )
    val kept = seriesVersions
        .filterNot { it.seriesId == seriesId && it.validFrom == current.validFrom && start <= current.validFrom }
        .map { old ->
            val covers = old.seriesId == seriesId && old.validFrom < start &&
                (old.untilExclusive == null || old.untilExclusive > start)
            if (covers) old.copy(untilExclusive = start) else old
        }
    val next = (kept + version).sortedBy { it.validFrom }
    check(seriesVersionProblem(next) == null) { "версии серии не должны пересекаться" }
    return copy(seriesVersions = next)
}

/** Текущий день сохраняется. Ключ вхождения может отличаться от даты после переноса. */
fun Profile.stopSeriesAfter(seriesId: SeriesId, through: Date): Profile {
    val end = through.plusDays(1)
    val nextVersions = seriesVersions.mapNotNull { version ->
        when {
            version.seriesId != seriesId -> version
            version.validFrom >= end -> null
            version.untilExclusive == null || version.untilExclusive > end -> version.copy(untilExclusive = end)
            else -> version
        }
    }
    val nextExceptions = seriesExceptions.mapNotNull { change ->
        when {
            change.seriesId != seriesId -> change
            change.originalDate >= end -> null
            change.replacementDate != null && change.replacementDate >= end ->
                SeriesException(seriesId, change.originalDate, SeriesAction.SKIP)
            else -> change
        }
    }
    require(stopSeriesProblem(seriesId, through) == null)
    return copy(seriesVersions = nextVersions, seriesExceptions = nextExceptions)
}

/** Нельзя убрать исходную дату, если на неё ссылается уже перенесённый в прошлое платёж. */
fun Profile.stopSeriesProblem(seriesId: SeriesId, through: Date): String? {
    val moved = seriesExceptions.firstOrNull {
        it.seriesId == seriesId && it.originalDate > through && it.action == SeriesAction.REPLACE &&
            it.replacementDate != null && it.replacementDate <= through
    }
    if (moved != null) {
        return "Платёж с " + moved.originalDate + " перенесён на более раннюю дату. Чтобы сохранить его, остановите повтор после исходной даты."
    }
    val fact = facts.firstOrNull {
        it.ref.substringBeforeLast(':') == "series:" + seriesId.v && (it.date > through || (it.movedTo ?: it.date) > through)
    }
    if (fact != null) return "В расписании есть отдельно подтверждённая сумма за " + fact.date + ". Проверьте её перед остановкой."
    return null
}

/** Удаление серии: уходят и версии, и исключения. Записанные человеком суммы остаются, они не серии. */
fun Profile.deleteSeries(seriesId: SeriesId): Profile = copy(
    seriesVersions = seriesVersions.filterNot { it.seriesId == seriesId },
    seriesExceptions = seriesExceptions.filterNot { it.seriesId == seriesId },
)

/**
 * Почему серию нельзя удалить целиком: null значит, удаление ничего не сломает.
 *
 * Удаление убирает все версии и исключения, включая прошлые вхождения. Если серия уже была
 * в прошлом, прошлые месяцы изменились бы. Если по ней есть записанная сумма (`Fact` с ключом
 * `series:<номер>:<дата>`), после удаления она осталась бы без плановой строки и дала бы
 * blocking gap `FACT_OUT_OF_SLICE`. Такую серию не удаляют: её останавливают.
 */
fun Profile.seriesDeleteProblem(seriesId: SeriesId, today: Date): String? {
    val first = seriesFirstVersion(seriesId) ?: return null
    val earliest = seriesExceptions.filter { it.seriesId == seriesId }.mapNotNull { it.replacementDate }
        .fold(first.validFrom) { date, moved -> minOf(date, moved) }
    val past = seriesEntries(seriesVersions, seriesExceptions, seriesId, earliest, today.plusDays(-1))
    if (past.isNotEmpty()) {
        return "Этот повтор уже был в прошлом. Прошлые месяцы не меняются, поэтому удалить его целиком нельзя."
    }
    if (facts.any { it.ref.startsWith("series:${seriesId.v}:") }) {
        return "По этому повтору уже записана сумма. Прошлые месяцы не меняются, поэтому удалить его целиком нельзя."
    }
    return null
}

/** Не допускаем ни исчезновения, ни появления проведённых в прошлом вхождений. */
fun Profile.seriesHistoryProblem(next: Profile, today: Date): String? {
    if (seriesVersions == next.seriesVersions && seriesExceptions == next.seriesExceptions) return null
    val through = today.plusDays(-1)
    val ids = (seriesVersions + next.seriesVersions).map { it.seriesId }.distinct()
    for (id in ids) {
        val old = versionsOf(seriesVersions, id)
        if (old.isEmpty()) continue
        val versions = versionsOf(next.seriesVersions, id)
        val changes = seriesExceptions.filter { it.seriesId == id }
        val fresh = next.seriesExceptions.filter { it.seriesId == id }
        if (versions == old && changes == fresh) continue
        if (versions.isEmpty()) seriesDeleteProblem(id, today)?.let { return it }
        val start = (changes + fresh).mapNotNull { it.replacementDate }
            .fold(minOf(old.first().validFrom, versions.firstOrNull()?.validFrom ?: today), ::minOf)
        if (seriesEntries(id, start, through) != next.seriesEntries(id, start, through)) {
            return "Правка изменит прошедшие платежи. Выберите другую дату или сохраните прежний день."
        }
        if (versions.isNotEmpty() && changes == fresh && changes.any { it.replacementDate != null && it.originalDate >= today }) {
            val end = changes.maxOf { it.originalDate }
            val originals = next.seriesEntries(id, start, maxOf(end, changes.mapNotNull { it.replacementDate }.max())).map { it.originalDate }.toSet()
            if (changes.any { it.replacementDate != null && it.originalDate >= today && it.originalDate !in originals }) {
                return "Изменение дня отменит перенос платежа. Сохраните прежний день."
            }
        }
    }
    return null
}
