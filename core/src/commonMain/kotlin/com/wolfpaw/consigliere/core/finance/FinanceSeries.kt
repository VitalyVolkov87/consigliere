package com.wolfpaw.consigliere.core.finance

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.model.Account
import com.wolfpaw.consigliere.core.model.AccountId
import com.wolfpaw.consigliere.core.model.OpKind
import com.wolfpaw.consigliere.core.model.Profile
import com.wolfpaw.consigliere.core.model.SeriesAction
import com.wolfpaw.consigliere.core.model.SeriesAmountMode
import com.wolfpaw.consigliere.core.model.SeriesException
import com.wolfpaw.consigliere.core.model.SeriesVersion

/** Вид вхождения серии в снимке. [amount] всегда положительная, знак задаёт вид. */
enum class FinanceSeriesKind { SPEND, INCOME, TRANSFER }

/**
 * Одно вхождение серии в снимке. [originalDate] -- дата сетки, ключ исключения;
 * [date] -- фактическая дата после переноса. [ref] остаётся на исходной дате и не меняется
 * при переносе. [to] задан только у перевода.
 */
data class FinanceSeriesEntry(
    val ref: String,
    val seriesId: String,
    val originalDate: Date,
    val date: Date,
    val kind: FinanceSeriesKind,
    val amount: Kop,
    val account: AccountId,
    val to: AccountId? = null,
    val title: String = "",
    /** Режим суммы версии: фиксированная или покрытие нехватки получателя. */
    val mode: SeriesAmountMode = SeriesAmountMode.FIXED,
    /**
     * Фактическая сумма перевода этого вхождения: у обычной серии равна [amount], у покрытия
     * нехватки это сумма, которую движок реально перевёл (0, если нехватки в окне не было).
     */
    val paid: Kop = amount,
)

/** Внутренний итог генератора серий: строки календаря, операции книги и вхождения снимка. */
internal data class FinanceProfileSeries(
    val gaps: List<FinanceGap> = emptyList(),
    val entries: List<FinanceCalendarEntry> = emptyList(),
    val operations: List<FinanceOperation> = emptyList(),
    val seriesEntries: List<FinanceSeriesEntry> = emptyList(),
    val cardPayments: List<FinanceSeriesEntry> = emptyList(),
)

/**
 * Чистый генератор серий повторов из [Profile] без старого Engine.
 *
 * Серия это расписание траты, дохода или перевода. Условия живут версиями [SeriesVersion]:
 * версия действует на исходную дату вхождения полуинтервалом `[validFrom, untilExclusive)`.
 * Сетка месяцев строится от `anchorMonth` с шагом `everyMonths`, день зажимается по длине
 * месяца (`YearMonth.day`). Свой шаг `everyDays` считается от даты первой записи серии
 * (самой ранней `validFrom`), а не от месяца и не от версии: смена условий не сдвигает фазу.
 * На одну исходную дату действует не больше одной версии, иначе blocking gap.
 *
 * Исключение [SeriesException] привязано к исходной дате вхождения: `SKIP` убирает вхождение,
 * `REPLACE` меняет только заданные дату, сумму и заметку, остальное берёт из версии. Перенос
 * не меняет ключ и соседние месяцы. Вхождения раньше `profile.startDate` не входят.
 *
 * Вхождения дохода приходят на счёт [SeriesVersion.accountId] и двигают деньги месяца.
 * Вхождения траты уходят со счёта и идут в обязательные платежи месяца. Перевод с фиксированной
 * суммой двигает деньги между своими счетами и общий итог не меняет. Ссылки:
 * `series:<id>:<исходная дата>`.
 *
 * Режим суммы `COVER_SHORTFALL` поддержан для перевода: сумма вхождения не берётся из версии,
 * а считается в [financeCoverTransfers] по остаткам получателя и свободному остатку источника.
 * Погашения карты идут отдельно в расчёт карт. Неверный счёт, неизвестный вид, пересечение
 * версий, исключение без серии, две замены одного вхождения и перенос за пределы расчётного
 * горизонта дают blocking gap [FinanceGapCode.SERIES_OUT_OF_SLICE], а не ноль и не пропуск строки.
 */
internal fun profileSeries(
    profile: Profile,
    planStart: YearMonth,
    walkStart: YearMonth,
    calcLast: YearMonth,
): FinanceProfileSeries {
    if (profile.seriesVersions.isEmpty() && profile.seriesExceptions.isEmpty()) {
        return FinanceProfileSeries()
    }

    val gaps = ArrayList<FinanceGap>()
    fun gap(detail: String) {
        gaps += FinanceGap(code = FinanceGapCode.SERIES_OUT_OF_SLICE, blocking = true, detail = detail)
    }

    val plainAccounts = profile.accounts
        .filter { it.kind != Account.Kind.CREDIT_CARD }
        .mapTo(HashSet()) { it.id.v }

    val versionsBySeries = LinkedHashMap<String, MutableList<SeriesVersion>>()
    for (version in profile.seriesVersions) {
        val seriesId = version.seriesId.v
        val owner = "серия $seriesId"
        if (seriesId.isBlank()) {
            gap("серия: пустой идентификатор")
            continue
        }
        val kind = version.kind
        val supportedKind = kind == OpKind.SPEND || kind == OpKind.INCOME || kind == OpKind.TRANSFER
        if (!supportedKind) gap("$owner: вид $kind не входит в срез")
        if (version.amount.v <= 0L) gap("$owner: сумма ${version.amount.v}")
        if (version.accountId.v !in plainAccounts) {
            gap("$owner: счёт ${version.accountId.v} не входит в срез или является кредитной картой")
        }
        if (version.payCard && (kind != OpKind.TRANSFER || version.mode != SeriesAmountMode.FIXED ||
                profile.accounts.none { it.id == version.to && it.kind == Account.Kind.CREDIT_CARD })) {
            gap("$owner: для payCard нужны перевод на кредитную карту и фиксированная сумма")
        }
        if (version.mode != SeriesAmountMode.FIXED &&
            !(kind == OpKind.TRANSFER && version.mode == SeriesAmountMode.COVER_SHORTFALL)
        ) {
            gap("$owner: режим суммы ${version.mode} не входит в срез")
        }
        when (kind) {
            OpKind.SPEND, OpKind.INCOME -> {
                if (version.to != null) gap("$owner: поле to у траты или дохода")
            }
            OpKind.TRANSFER -> {
                val to = version.to
                if (to == null) {
                    gap("$owner: не задан счёт получателя to")
                } else if (to.v == version.accountId.v) {
                    gap("$owner: перевод на тот же счёт ${to.v}")
                } else if (!version.payCard && to.v !in plainAccounts) {
                    gap("$owner: счёт получателя ${to.v} не входит в срез или является кредитной картой")
                }
            }
            else -> Unit
        }
        versionsBySeries.getOrPut(seriesId) { ArrayList() } += version
    }

    for ((seriesId, versions) in versionsBySeries) {
        val sorted = versions.sortedBy { it.validFrom }
        for (i in 1 until sorted.size) {
            val previous = sorted[i - 1]
            val next = sorted[i]
            if (previous.untilExclusive == null || previous.untilExclusive > next.validFrom) {
                gap("серия $seriesId: версии пересекаются на ${next.validFrom}")
            }
        }
    }

    val versionSeriesIds = versionsBySeries.keys
    val exceptionsByKey = HashMap<Pair<String, Date>, SeriesException>()
    for (exception in profile.seriesExceptions) {
        val seriesId = exception.seriesId.v
        val owner = "серия $seriesId"
        if (seriesId !in versionSeriesIds) {
            gap("исключение $owner на ${exception.originalDate}: нет такой серии")
            continue
        }
        if (exception.action == SeriesAction.REPLACE && exception.replacementDate == null &&
            exception.amount == null && exception.note == null
        ) {
            gap("исключение $owner на ${exception.originalDate}: замена без новых значений")
            continue
        }
        val key = seriesId to exception.originalDate
        if (exceptionsByKey.put(key, exception) != null) {
            gap("исключение $owner на ${exception.originalDate}: повтор исходной даты")
        }
    }

    if (gaps.isNotEmpty()) return FinanceProfileSeries(gaps = gaps.toList())

    val horizonEnd = calcLast.last
    val entries = ArrayList<FinanceCalendarEntry>()
    val operations = ArrayList<FinanceOperation>()
    val seriesEntries = ArrayList<FinanceSeriesEntry>()
    val cardPayments = ArrayList<FinanceSeriesEntry>()

    for ((seriesId, versions) in versionsBySeries) {
        val owner = "серия $seriesId"
        val firstRecord = versions.minOf { it.validFrom }
        val byDate = HashMap<Date, SeriesVersion>()
        for (version in versions) {
            val everyDays = version.everyDays
            if (everyDays != null) {
                val step = everyDays.toLong()
                val startEpoch = firstRecord.epochDay
                val lower = maxOf(profile.startDate, version.validFrom)
                val upper = version.untilExclusive
                val maxDate = if (upper != null) minOf(horizonEnd, upper.plusDays(-1L)) else horizonEnd
                if (lower <= maxDate) {
                    val delta = lower.epochDay - startEpoch
                    var k = if (delta <= 0L) 0L else (delta + step - 1L) / step
                    var epoch = startEpoch + k * step
                    while (epoch <= maxDate.epochDay) {
                        val date = Date.fromEpochDay(epoch)
                        if (date >= profile.startDate && date >= version.validFrom &&
                            (upper == null || date < upper)
                        ) {
                            val previous = byDate.put(date, version)
                            if (previous != null && previous != version) {
                                gap("$owner: на $date действует несколько версий")
                            }
                        }
                        k += 1L
                        epoch = startEpoch + k * step
                    }
                }
            } else {
                val anchor = version.anchorMonth
                var month = if (anchor > planStart) anchor else planStart
                while (month <= calcLast) {
                    val idx = month.y * 12 + month.m - (anchor.y * 12 + anchor.m)
                    if (idx >= 0 && idx % version.everyMonths == 0) {
                        val date = month.day(version.day)
                        if (date >= profile.startDate && date <= horizonEnd &&
                            date >= version.validFrom &&
                            (version.untilExclusive == null || date < version.untilExclusive)
                        ) {
                            val previous = byDate.put(date, version)
                            if (previous != null && previous != version) {
                                gap("$owner: на $date действует несколько версий")
                            }
                        }
                    }
                    month = month.next()
                }
            }
        }

        val resolved = com.wolfpaw.consigliere.core.series.resolvedExceptions(
            byDate.keys, profile.seriesExceptions.filter { it.seriesId.v == seriesId },
        )
        for ((originalDate, version) in byDate.entries.sortedBy { it.key }) {
            val exception = resolved[originalDate]
            if (exception?.action == SeriesAction.SKIP) continue
            val date = exception?.replacementDate ?: originalDate
            val amount = exception?.amount ?: version.amount
            val note = exception?.note ?: version.note
            if (date < profile.startDate || date > horizonEnd) {
                gap("$owner: вхождение $originalDate перенесено на $date вне расчёта")
                continue
            }
            val kind = when (version.kind) {
                OpKind.SPEND -> FinanceSeriesKind.SPEND
                OpKind.INCOME -> FinanceSeriesKind.INCOME
                OpKind.TRANSFER -> FinanceSeriesKind.TRANSFER
                else -> continue
            }
            val title = if (kind == FinanceSeriesKind.TRANSFER && note.trim().equals("Доход", ignoreCase = true))
                "Перевод по расписанию" else note.ifBlank {
                when (kind) {
                    FinanceSeriesKind.SPEND -> "Трата по расписанию"
                    FinanceSeriesKind.INCOME -> "Доход по расписанию"
                    FinanceSeriesKind.TRANSFER -> "Перевод по расписанию"
                }
            }
            val ref = "series:$seriesId:$originalDate"
            val ownerAccount = version.accountId
            val to = if (kind == FinanceSeriesKind.TRANSFER) version.to else null
            if (version.payCard) {
                val source = profile.accounts.firstOrNull { it.id == ownerAccount }
                if (source == null || source.savingsOn(date) || source.currencyOn(date) != "RUB" ||
                    source.openedOn?.let { it > date } == true ||
                    profile.accounts.firstOrNull { it.id == to }?.openedOn?.let { it > date } == true) {
                    gap("$owner: проверьте дату открытия карты и платёжный счёт на $date")
                    continue
                }
                // Создавать обычный перевод нельзя: расчёт карты сам спишет деньги и уменьшит долг.
                cardPayments += FinanceSeriesEntry(
                    ref = "cardpay:" + ref, seriesId = seriesId, originalDate = originalDate,
                    date = date, kind = kind, amount = amount, account = ownerAccount, to = to, title = note,
                )
                continue
            }
            when (kind) {
                FinanceSeriesKind.SPEND -> {
                    operations += FinanceOperation(
                        id = ref,
                        kind = FinanceOperationKind.EXPENSE,
                        date = date,
                        postings = listOf(FinancePosting(ownerAccount.v, own = Kop(-amount.v))),
                        purpose = title,
                    )
                    if (date.ym >= walkStart && date <= horizonEnd) {
                        entries += FinanceCalendarEntry(date, Kop(-amount.v), ref, date.ym, title)
                    }
                }
                FinanceSeriesKind.INCOME -> {
                    operations += FinanceOperation(
                        id = ref,
                        kind = FinanceOperationKind.INCOME,
                        date = date,
                        postings = listOf(FinancePosting(ownerAccount.v, own = amount)),
                        purpose = title,
                    )
                    if (date.ym >= walkStart && date <= horizonEnd) {
                        entries += FinanceCalendarEntry(date, amount, ref, date.ym, title)
                    }
                }
                FinanceSeriesKind.TRANSFER -> {
                    val target = to
                    if (target == null) {
                        gap("$owner: перевод без счёта получателя")
                    } else if (version.mode != SeriesAmountMode.COVER_SHORTFALL) {
                        // Покрытие нехватки считается после сборки остальных движений:
                        // сумма зависит от остатков получателя и источника.
                        operations += FinanceOperations.transfer(
                            id = ref,
                            date = date,
                            from = ownerAccount.v,
                            to = target.v,
                            amount = amount,
                            purpose = title,
                        )
                    }
                }
            }
            seriesEntries += FinanceSeriesEntry(
                ref = ref,
                seriesId = seriesId,
                originalDate = originalDate,
                date = date,
                kind = kind,
                amount = amount,
                account = ownerAccount,
                to = to,
                title = title,
                mode = version.mode,
            )
        }
    }

    if (gaps.isNotEmpty()) return FinanceProfileSeries(gaps = gaps.toList())
    return FinanceProfileSeries(
        entries = entries.sortedWith(compareBy({ it.date }, { it.ref })),
        operations = operations.sortedWith(compareBy({ it.date }, { it.id })),
        cardPayments = cardPayments,
        seriesEntries = seriesEntries.sortedWith(compareBy({ it.date }, { it.ref })),
    )
}
