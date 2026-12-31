package com.wolfpaw.consigliere.ui.screens.money

import com.wolfpaw.consigliere.ui.kit.KitTextInput
import com.wolfpaw.consigliere.ui.kit.KitType
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.model.SeriesAmountMode
import com.wolfpaw.consigliere.core.model.SeriesVersion
import com.wolfpaw.consigliere.core.series.SeriesEntry
import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.finance.FinanceSnapshot
import com.wolfpaw.consigliere.core.model.OpKind
import com.wolfpaw.consigliere.core.model.SeriesId
import com.wolfpaw.consigliere.core.series.stopSeriesAfter
import com.wolfpaw.consigliere.core.series.stopSeriesProblem
import com.wolfpaw.consigliere.core.series.SeriesDeletePreview
import com.wolfpaw.consigliere.core.series.activeVersion
import com.wolfpaw.consigliere.core.series.changeSeriesFrom
import com.wolfpaw.consigliere.core.series.deleteSeries
import com.wolfpaw.consigliere.core.series.replaceOccurrence
import com.wolfpaw.consigliere.core.series.seriesDeletePreview
import com.wolfpaw.consigliere.core.series.seriesEntries
import com.wolfpaw.consigliere.core.series.skipOccurrence
import com.wolfpaw.consigliere.core.series.versionsOf
import com.wolfpaw.consigliere.ui.AppState
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitButton
import com.wolfpaw.consigliere.ui.kit.KitCard
import com.wolfpaw.consigliere.ui.kit.KitLabel
import com.wolfpaw.consigliere.ui.kit.KitRow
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

/**
 * Серия повтора: условия, ближайшие вхождения и правка одного дня.
 *
 * Три действия, и все три не переписывают прошлое: «только эта» оставляет исключение на исходной дате,
 * «эта и дальше» закрывает прежнюю версию и открывает новую, «пропустить» убирает одно вхождение.
 * Удаление спрашивает подтверждение и показывает, что именно исчезнет: даты, число вхождений,
 * изменение доходов или записанных трат и сохранённые записи.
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
    var hint by remember(seriesId) { mutableStateOf<String?>(null) }
    var askStop by remember(seriesId, profile) { mutableStateOf(false) }
    var askDelete by remember(seriesId) { mutableStateOf(false) }

    val first = versions.firstOrNull()
    if (first == null) {
        ExplainSheet("Серия", onClose) { KitLabel("Серии больше нет.") }
        return
    }
    // В шапке действующие условия выбранного дня, а не самые первые: человек видит то, что считается.
    val head = activeVersion(profile.seriesVersions, seriesId, current?.originalDate ?: state.asOf) ?: first

    val automatic = head.mode == SeriesAmountMode.COVER_SHORTFALL
    fun values(): Pair<com.wolfpaw.consigliere.core.Kop, Date>? {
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

    ExplainSheet("Серия", onClose) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Kit.BlockGap)) {
            KitCard {
                KitTitle(if (head.payCard) "Погашение карты" else if (head.kind == OpKind.TRANSFER && head.note.trim().equals("Доход", ignoreCase = true))
                    "Перевод по расписанию" else head.note.ifBlank { "Повтор" })
                KitRow("Вид", value = if (head.payCard) "Платёж по карте" else seriesKindText(head.kind))
                val names = profile.accounts.associate { it.id to it.name }
                KitRow("Счёт", value = names[head.accountId] ?: head.accountId.v)
                head.to?.let { KitRow("Куда", value = names[it] ?: it.v) }
                KitRow("Сумма", value = if (automatic) "По нехватке" else rubText(head.amount) + "\u00A0₽")
                if (head.everyDays == null) KitRow("День", value = head.day.toString() + " числа")
                KitRow("Периодичность", value = repeatText(head))
                if (versions.size > 1) {
                    KitLabel("Версий условий: ${versions.size}. Прошлые месяцы не пересчитываются.")
                }
                KitLabel(
                    if (head.payCard) {
                        "Взнос уменьшит долг. Излишек останется на карте."
                    } else if (automatic) {
                        "Сумма зависит от нехватки получателя и свободных денег отправителя на каждую дату."
                    } else if (head.kind == OpKind.INCOME) {
                        "Каждое поступление увеличивает остаток на счёте."
                    } else if (head.kind == OpKind.TRANSFER) {
                        "Перевод меняет остатки двух счетов. В доходы он не входит."
                    } else {
                        "Расход уже учтён в плане. Измените сумму или пропустите дату, если планы поменялись."
                    },
                )
            }

            KitCard {
                KitTitle("Ближайшие даты")
                if (entries.isEmpty()) {
                    KitLabel("В плане больше нет повторов.")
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
                }
            }

            if (current != null) {
                KitCard {
                    KitTitle("Изменить операцию")
                    if (!automatic) {
                        KitLabel("Сумма")
                        SeriesField(amountText, { text ->
                            amountText = if (parseRubText(text) == null) text else com.wolfpaw.consigliere.ui.kit.signedMoneyTyping(text)
                            hint = null
                        }, "series-amount", "Сумма операции")
                    }
                    KitLabel("Новая дата")
                    SeriesField(dateInput, { text ->
                        dateInput = text.trim()
                        hint = null
                    }, "series-date", "Дата операции")
                    // Вопрос над кнопками называет выбор целиком, на кнопках две слова (`B-85`).
                    KitLabel("К каким платежам применить изменения?")
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        KitButton("Один раз", Modifier.weight(1f).testTag("series-only"), fullWidth = true) {
                            val (sum, date) = values() ?: return@KitButton
                            val key = current.originalDate
                            val result = state.edit { p -> p.replaceOccurrence(seriesId, key, date = date, amount = sum.takeUnless { automatic }) }
                            hint = (result as? com.wolfpaw.consigliere.data.SaveOutcome.Failed)?.message
                        }
                        KitButton("И дальше", Modifier.weight(1f).testTag("series-onward"), secondary = true, fullWidth = true) {
                            val (sum, date) = values() ?: return@KitButton
                            val key = current.originalDate
                            val day = onwardDay(head, key, date)
                            if (day == null || current.date != key) {
                                hint = "Для переноса на более раннюю дату, в другой месяц или при шаге в днях выберите «Один раз»."
                                return@KitButton
                            }
                            if (versions.any { it.validFrom > key } || head.untilExclusive != null) {
                                hint = "Дальше уже есть другие условия. Измените эту дату отдельно."
                                return@KitButton
                            }
                            if (day != head.day && profile.seriesExceptions.any { it.seriesId == seriesId && it.originalDate > key }) {
                                hint = "Дальше есть переносы или пропуски. Измените эту дату отдельно."
                                return@KitButton
                            }
                            val result = state.edit { p ->
                                p.replaceOccurrence(seriesId, key).changeSeriesFrom(seriesId, key, amount = sum, day = day)
                            }
                            hint = (result as? com.wolfpaw.consigliere.data.SaveOutcome.Failed)?.message
                        }
                    }
                    KitButton("Пропустить", Modifier.testTag("series-skip"), secondary = true) {
                        val key = current.originalDate
                        val result = state.edit { p -> p.skipOccurrence(seriesId, key) }
                        hint = (result as? com.wolfpaw.consigliere.data.SaveOutcome.Failed)?.message
                    }
                    KitLabel(
                        "«Один раз» меняет выбранный платёж. «И дальше» меняет расписание с этой даты.",
                    )
                }
            }

            hint?.let { KitLabel(it, color = Kit.Warn) }
            KitCard {
                val tomorrow = state.asOf.plusDays(1)
                val hasFuture = versions.any { it.untilExclusive?.let { end -> end > tomorrow } != false } ||
                    entries.any { it.date >= tomorrow }
                KitTitle(if (hasFuture) "Завершить повтор" else "Повтор завершён")
                if (hasFuture) {
                    val stopError = profile.stopSeriesProblem(seriesId, state.asOf)
                    KitLabel("С " + dateText(tomorrow) + " новых платежей по этому расписанию не будет. Сегодняшние и прошлые операции сохранятся.")
                    if (stopError != null) {
                        KitLabel(stopError, color = Kit.Warn)
                    } else if (askStop) {
                        val upcoming = entries.filter { it.date >= tomorrow }
                        upcoming.firstOrNull()?.let { KitLabel("Первый отменяемый платёж " + dateText(it.date)) }
                        KitButton("Подтвердить остановку", Modifier.fillMaxWidth().testTag("series-stop-confirm"), secondary = true, fullWidth = true) {
                            val result = state.edit { it.stopSeriesAfter(seriesId, state.asOf) }
                            if (result is com.wolfpaw.consigliere.data.SaveOutcome.Failed) {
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
                }
                if (!askStop) {
                    KitLabel("Удаление уберёт расписание за всё время. Это может изменить прошлые остатки.")
                    KitButton("Удалить серию", Modifier.fillMaxWidth().testTag("series-delete"), secondary = true,
                        fullWidth = true, danger = true) { askDelete = true }
                }
            }
        }
    }

    if (askDelete) {
        val preview = profile.seriesDeletePreview(seriesId, state.asOf, horizon)
        ExplainSheet("Удалить серию", onClose = { askDelete = false }) {
            if (preview == null) {
                KitLabel("Серии больше нет.")
            } else {
                KitLabel("Будет удалено всё расписание, включая прошедшие даты.", color = Kit.Warn)
                SeriesDeleteView(preview)
                Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    KitButton("Оставить", Modifier.testTag("series-delete-cancel")) { askDelete = false }
                    KitButton("Удалить", Modifier.testTag("series-delete-confirm"), danger = true) {
                        val result = state.edit { p -> p.deleteSeries(seriesId) }
                        askDelete = false
                        if (result is com.wolfpaw.consigliere.data.SaveOutcome.Failed) hint = result.message else onClose()
                    }
                }
            }
        }
    }
}

/** Что исчезнет вместе с серией: числа, а не обещания. */
@Composable
private fun SeriesDeleteView(preview: SeriesDeletePreview) {
    KitRow("Серия", value = preview.title)
    KitRow(
        "Три ближайшие даты",
        value = if (preview.nextDates.isEmpty()) "больше нет" else preview.nextDates.joinToString(", ") { dateText(it) },
    )
    KitRow("Повторов до конца плана", value = preview.occurrencesToHorizon.toString())
    val change = preview.monthChange.v
    if (preview.kind == OpKind.TRANSFER) {
        KitLabel("Пересчитаются остатки счетов и связанные платежи по карте.")
    } else KitRow(
        if (preview.kind == OpKind.INCOME) "Доход месяца" else "Записанные траты месяца",
        value = when {
            change < 0L -> "станет меньше на " + rubText(com.wolfpaw.consigliere.core.Kop(-change)) + "\u00A0₽"
            change > 0L -> "станет больше на " + rubText(com.wolfpaw.consigliere.core.Kop(change)) + "\u00A0₽"
            else -> "не изменится"
        },
    )
    KitRow("Записанных операций", value = preview.recorded.toString())
    KitLabel("Отдельно записанные операции сохранятся.")
}

/** Поле серии: сумма или дата. Набрано текстом, разбор отдельно, чтобы кривой ввод не стал числом. */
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
            textStyle = TextStyle(color = Kit.Text, fontSize = 18.sp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag(tag)
                .semantics { contentDescription = description },
        )
    }
}
