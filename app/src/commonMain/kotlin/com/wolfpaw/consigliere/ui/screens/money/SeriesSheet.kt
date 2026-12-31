package com.wolfpaw.consigliere.ui.screens.money

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.finance.FinanceSnapshot
import com.wolfpaw.consigliere.core.model.OpKind
import com.wolfpaw.consigliere.core.model.SeriesAmountMode
import com.wolfpaw.consigliere.core.model.SeriesId
import com.wolfpaw.consigliere.core.model.SeriesVersion
import com.wolfpaw.consigliere.core.series.SeriesDeletePreview
import com.wolfpaw.consigliere.core.series.SeriesEntry
import com.wolfpaw.consigliere.core.series.activeVersion
import com.wolfpaw.consigliere.core.series.changeSeriesFrom
import com.wolfpaw.consigliere.core.series.deleteSeries
import com.wolfpaw.consigliere.core.series.replaceOccurrence
import com.wolfpaw.consigliere.core.series.seriesDeletePreview
import com.wolfpaw.consigliere.core.series.seriesDeleteProblem
import com.wolfpaw.consigliere.core.series.seriesEntries
import com.wolfpaw.consigliere.core.series.skipOccurrence
import com.wolfpaw.consigliere.core.series.stopSeriesAfter
import com.wolfpaw.consigliere.core.series.stopSeriesProblem
import com.wolfpaw.consigliere.core.series.versionsOf
import com.wolfpaw.consigliere.data.SaveOutcome
import com.wolfpaw.consigliere.ui.AppState
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitButton
import com.wolfpaw.consigliere.ui.kit.KitCard
import com.wolfpaw.consigliere.ui.kit.KitChip
import com.wolfpaw.consigliere.ui.kit.KitLabel
import com.wolfpaw.consigliere.ui.kit.KitRow
import com.wolfpaw.consigliere.ui.kit.KitTextInput
import com.wolfpaw.consigliere.ui.kit.KitTitle
import com.wolfpaw.consigliere.ui.kit.kitInputBox
import com.wolfpaw.consigliere.ui.kit.rubText

/** При изменении только суммы февральское 28-е не заменяет 31-е во всех следующих месяцах. */
internal fun onwardDay(head: SeriesVersion, original: Date, requested: Date): Int? = when {
    requested == original -> head.day
    head.everyDays != null || requested.ym != original.ym || requested < original -> null
    else -> requested.d
}

internal fun seriesShownAmount(entry: SeriesEntry, snapshot: FinanceSnapshot?): Kop? {
    if (entry.mode != SeriesAmountMode.COVER_SHORTFALL) return entry.amount
    return snapshot?.takeUnless { it.blocked }?.seriesEntries?.firstOrNull { it.ref == entry.ref }?.paid
}

/**
 * Горизонт вхождений серии для листа: последний день окна FinanceSnapshot. У заблокированного снимка
 * окна нет, тогда остаётся только дата расчёта: старый расчёт за горизонт не спрашивается.
 */
internal fun seriesHorizon(snapshot: FinanceSnapshot?, asOf: Date): Date =
    snapshot?.takeIf { !it.blocked }?.months?.lastOrNull()?.ym?.last ?: asOf

/** Название повтора в шапке листа и в списке: человек видит то, что сам назвал. */
internal fun seriesTitle(version: SeriesVersion): String = when {
    version.payCard -> "Погашение карты"
    version.kind == OpKind.TRANSFER && (version.note.isBlank() || version.note.trim().equals("Доход", ignoreCase = true)) -> "Перевод"
    version.note.isNotBlank() -> version.note.trim()
    version.kind == OpKind.INCOME -> "Доход"
    version.kind == OpKind.TRANSFER -> "Перевод"
    else -> "Трата"
}

/** Когда приходит повтор: «каждого 1 числа», «раз в 3 месяца», «каждые 30 дней». */
internal fun seriesWhen(version: SeriesVersion): String {
    val days = version.everyDays
    if (days != null) return daysText(days)
    return if (version.everyMonths <= 1) "каждого " + version.day + " числа"
    else version.day.toString() + " числа, " + everyMonthsText(version.everyMonths)
}

/**
 * Лист повтора: что это за платёж, ближайшие даты и три понятных действия.
 *
 * «Изменить» меняет выбранный платёж или все следующие с него. «Остановить повтор» прекращает
 * платежи с завтра, сохраняя сегодняшний и прошлые. «Удалить повтор» доступен только тому повтору,
 * у которого ещё не было платежей в прошлом и нет записанных сумм: прошлое не переписывается.
 */
@Composable
fun SeriesSheet(state: AppState, seriesId: SeriesId, onClose: () -> Unit) {
    val profile = state.profile ?: return
    val horizon = seriesHorizon(state.financeSnapshot, state.asOf)
    val entries = profile.seriesEntries(seriesId, state.asOf, horizon)
    val versions = versionsOf(profile.seriesVersions, seriesId)
    var selected by remember(seriesId) { mutableStateOf(entries.firstOrNull()?.originalDate) }
    val current = entries.firstOrNull { it.originalDate == selected } ?: entries.firstOrNull()
    var amountText by remember(seriesId, current) {
        mutableStateOf(current?.let { rubText(it.amount) } ?: "")
    }
    var dateInput by remember(seriesId, current) {
        mutableStateOf(current?.let { dateText(it.date) } ?: "")
    }
    var toAll by remember(seriesId) { mutableStateOf(false) }
    var hint by remember(seriesId) { mutableStateOf<String?>(null) }
    var askStop by remember(seriesId, profile) { mutableStateOf(false) }
    var askDelete by remember(seriesId) { mutableStateOf(false) }

    val first = versions.firstOrNull()
    if (first == null) {
        ExplainSheet("Повтор", onClose) { KitLabel("Повтора больше нет.") }
        return
    }
    // В шапке действующие условия выбранного дня, а не самые первые: человек видит то, что считается.
    val head = activeVersion(profile.seriesVersions, seriesId, current?.originalDate ?: state.asOf) ?: versions.last()
    val automatic = head.mode == SeriesAmountMode.COVER_SHORTFALL
    val names = profile.accounts.associate { it.id to it.name }
    val title = seriesTitle(head)

    fun values(): Pair<Kop, Date>? {
        val sum = if (automatic) head.amount else parseRubText(amountText)
        if (sum == null || sum.v <= 0L) {
            hint = "Укажите сумму больше нуля."
            return null
        }
        val date = parseDateText(dateInput)
        if (date == null) {
            hint = "Дата не распознана: напишите её как 07.03.2027"
            return null
        }
        if (date < state.asOf || date > horizon) {
            hint = "Выберите дату с " + dateText(state.asOf) + " по " + dateText(horizon) + "."
            return null
        }
        hint = null
        return sum to date
    }

    fun save() {
        val entry = current ?: return
        val (sum, date) = values() ?: return
        val key = entry.originalDate
        val result: SaveOutcome = if (toAll) {
            val day = onwardDay(head, key, date)
            if (day == null || entry.date != key) {
                hint = "С «Этот и следующие» меняется день в этом же месяце. Для переноса на другую дату выберите «Только этот»."
                return
            }
            if (versions.any { it.validFrom > key } || head.untilExclusive != null) {
                hint = "Дальше уже есть другие условия. Измените эту дату отдельно."
                return
            }
            if (day != head.day && profile.seriesExceptions.any { it.seriesId == seriesId && it.originalDate > key }) {
                hint = "Дальше есть переносы или пропуски. Измените эту дату отдельно."
                return
            }
            state.edit { p ->
                p.replaceOccurrence(seriesId, key).changeSeriesFrom(seriesId, key, amount = sum, day = day)
            }
        } else {
            state.edit { p ->
                p.replaceOccurrence(seriesId, key, date = date, amount = sum.takeUnless { automatic })
            }
        }
        hint = (result as? SaveOutcome.Failed)?.message
    }

    ExplainSheet(title, onClose) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Kit.BlockGap)) {
            KitCard {
                KitRow("Сумма", value = if (automatic) "по нехватке" else rubText(head.amount) + "\u00A0₽")
                KitRow("Когда", value = seriesWhen(head))
                KitRow("Счёт", value = names[head.accountId] ?: head.accountId.v)
                if (head.kind == OpKind.TRANSFER) {
                    head.to?.let { KitRow("Куда", value = names[it] ?: it.v) }
                }
                KitLabel(
                    if (head.payCard) {
                        "Взнос уменьшит долг карты. Излишек останется на карте."
                    } else if (automatic) {
                        "Сумма считается каждый раз по нехватке получателя."
                    } else if (head.kind == OpKind.INCOME) {
                        "Каждое поступление увеличивает остаток на счёте."
                    } else if (head.kind == OpKind.TRANSFER) {
                        "Перевод меняет остатки двух счетов. В доходы он не входит."
                    } else {
                        "Трата входит в обязательные платежи месяца."
                    },
                )
            }

            KitCard {
                KitTitle("Ближайшие даты")
                if (entries.isEmpty()) {
                    KitLabel("Следующих платежей нет. Повтор завершён.")
                } else {
                    entries.take(6).forEach { entry ->
                        val label = dateText(entry.date) +
                            if (entry.originalDate != entry.date) " (перенос с " + dateText(entry.originalDate) + ")" else ""
                        KitRow(
                            label,
                            value = seriesShownAmount(entry, state.financeSnapshot)?.let { rubText(it) + " ₽" } ?: "По расчёту",
                            valueColor = if (entry.originalDate == current?.originalDate) Kit.Green else Kit.Text,
                            onClick = { selected = entry.originalDate; hint = null },
                        )
                    }
                    KitLabel("Выберите дату, чтобы изменить или пропустить один платёж.")
                }
            }

            if (current != null) {
                KitCard {
                    KitTitle("Изменить платёж " + dateText(current.date))
                    if (!automatic) {
                        KitLabel("Сумма")
                        SeriesField(amountText, { text ->
                            amountText = if (parseRubText(text) == null) text else com.wolfpaw.consigliere.ui.kit.signedMoneyTyping(text)
                            hint = null
                        }, "series-amount", "Сумма платежа")
                    }
                    KitLabel("Дата")
                    SeriesField(dateInput, { text ->
                        dateInput = text.trim()
                        hint = null
                    }, "series-date", "Дата платежа")
                    KitLabel("К каким платежам применить")
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        KitChip("Только этот", !toAll, Modifier.weight(1f), tag = "series-only") {
                            toAll = false
                            hint = null
                        }
                        KitChip("Этот и следующие", toAll, Modifier.weight(1f), tag = "series-onward") {
                            toAll = true
                            hint = null
                        }
                    }
                    KitButton("Сохранить", Modifier.testTag("series-save"), fullWidth = true) { save() }
                    KitButton("Пропустить", Modifier.testTag("series-skip"), secondary = true, fullWidth = true) {
                        val key = current.originalDate
                        val result = state.edit { p -> p.skipOccurrence(seriesId, key) }
                        hint = (result as? SaveOutcome.Failed)?.message
                    }
                    KitLabel(
                        if (toAll) "Новая сумма и день действуют с выбранной даты и дальше."
                        else "Меняется только выбранный платёж, остальные месяцы остаются прежними.",
                    )
                }
            }

            hint?.let { KitLabel(it, color = Kit.Warn) }

            val tomorrow = state.asOf.plusDays(1)
            val hasFuture = entries.any { it.date >= tomorrow }
            val deleteProblem = profile.seriesDeleteProblem(seriesId, state.asOf)
            KitCard {
                KitTitle(if (hasFuture) "Остановить повтор" else "Повтор завершён")
                if (hasFuture) {
                    val stopError = profile.stopSeriesProblem(seriesId, state.asOf)
                    KitLabel("С " + dateText(tomorrow) + " новые платежи по этому повтору не появятся. Сегодняшний и прошлые платежи сохранятся.")
                    if (stopError != null) {
                        KitLabel(stopError, color = Kit.Warn)
                    } else if (askStop) {
                        entries.firstOrNull { it.date >= tomorrow }?.let { KitLabel("Первый отменяемый платёж: " + dateText(it.date)) }
                        KitButton("Подтвердить остановку", Modifier.fillMaxWidth().testTag("series-stop-confirm"), secondary = true, fullWidth = true) {
                            val result = state.edit { it.stopSeriesAfter(seriesId, state.asOf) }
                            if (result is SaveOutcome.Failed) {
                                hint = result.message
                                askStop = false
                            } else onClose()
                        }
                        KitButton("Отмена", Modifier.fillMaxWidth(), secondary = true, fullWidth = true) { askStop = false }
                    } else {
                        KitButton("Остановить повтор", Modifier.fillMaxWidth().testTag("series-stop"), secondary = true, fullWidth = true) {
                            askStop = true
                            hint = null
                        }
                    }
                } else {
                    KitLabel("Следующих платежей нет. Прошлые платежи сохранены.")
                }
                if (!askStop && deleteProblem != null) KitLabel(deleteProblem)
            }

            if (!askStop && deleteProblem == null) {
                KitCard {
                    KitTitle("Удалить повтор")
                    KitLabel("Платежей по этому повтору ещё не было. Расписание исчезнет, прошлые месяцы не изменятся.")
                    KitButton("Удалить повтор", Modifier.fillMaxWidth().testTag("series-delete"), secondary = true,
                        fullWidth = true, danger = true) { askDelete = true }
                }
            }
        }
    }

    if (askDelete) {
        val preview = profile.seriesDeletePreview(seriesId, state.asOf, horizon)
        ExplainSheet("Удалить повтор", onClose = { askDelete = false }) {
            if (preview == null) {
                KitLabel("Повтора больше нет.")
            } else {
                KitLabel("Платежей по нему ещё не было. Расписание исчезнет, прошлые месяцы не изменятся.")
                SeriesDeleteView(preview)
                Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    KitButton("Оставить", Modifier.testTag("series-delete-cancel")) { askDelete = false }
                    KitButton("Удалить", Modifier.testTag("series-delete-confirm"), danger = true) {
                        val result = state.edit { p -> p.deleteSeries(seriesId) }
                        askDelete = false
                        if (result is SaveOutcome.Failed) hint = result.message else onClose()
                    }
                }
            }
        }
    }
}

/** Что исчезнет вместе с повтором: числа, а не обещания. */
@Composable
private fun SeriesDeleteView(preview: SeriesDeletePreview) {
    KitRow("Повтор", value = preview.title)
    KitRow(
        "Ближайшие даты",
        value = if (preview.nextDates.isEmpty()) "больше нет" else preview.nextDates.joinToString(", ") { dateText(it) },
    )
    KitRow("Повторов до конца плана", value = preview.occurrencesToHorizon.toString())
    val change = preview.monthChange.v
    if (preview.kind == OpKind.TRANSFER) {
        KitLabel("Пересчитаются остатки счетов и связанные платежи по карте.")
    } else KitRow(
        if (preview.kind == OpKind.INCOME) "Доход месяца" else "Траты месяца",
        value = when {
            change < 0L -> "станет меньше на " + rubText(Kop(-change)) + "\u00A0₽"
            change > 0L -> "станет больше на " + rubText(Kop(change)) + "\u00A0₽"
            else -> "не изменятся"
        },
    )
}

/** Поле повтора: сумма или дата. Набрано текстом, разбор отдельно, чтобы кривой ввод не стал числом. */
@Composable
private fun SeriesField(value: String, onValueChange: (String) -> Unit, tag: String, description: String) {
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(min = Kit.Touch)
            .kitInputBox(),
    ) {
        KitTextInput(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier
                .fillMaxWidth()
                .testTag(tag)
                .semantics { contentDescription = description },
        )
    }
}
