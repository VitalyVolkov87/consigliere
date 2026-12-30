package com.wolfpaw.consigliere.ui.screens.money

import com.wolfpaw.consigliere.ui.kit.KitTextInput
import com.wolfpaw.consigliere.ui.kit.moneyTyping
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
import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.finance.FinanceSnapshot
import com.wolfpaw.consigliere.core.model.OpKind
import com.wolfpaw.consigliere.core.model.SeriesId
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
    var amountText by remember(seriesId, current?.originalDate) {
        mutableStateOf(current?.let { rubText(it.amount) } ?: "")
    }
    var dateInput by remember(seriesId, current?.originalDate) {
        mutableStateOf(current?.let { dateText(it.date) } ?: "")
    }
    var hint by remember(seriesId) { mutableStateOf<String?>(null) }
    var askDelete by remember(seriesId) { mutableStateOf(false) }

    val first = versions.firstOrNull()
    if (first == null) {
        ExplainSheet("Серия", onClose) { KitLabel("Серии больше нет.") }
        return
    }
    // В шапке действующие условия выбранного дня, а не самые первые: человек видит то, что считается.
    val head = activeVersion(profile.seriesVersions, seriesId, current?.originalDate ?: state.asOf) ?: first

    /** Проверка полей правки: сумма и дата нужны обе, иначе сохранять нечего. */
    fun values(): Pair<com.wolfpaw.consigliere.core.Kop, Date>? {
        val sum = parseRubText(amountText)
        if (sum == null || sum.v <= 0L) {
            hint = "Укажите сумму больше нуля."
            return null
        }
        val date = parseDateText(dateInput)
        if (date == null) {
            hint = "Дата не распознана: напишите её как 07.03.2027"
            return null
        }
        hint = null
        return sum to date
    }

    ExplainSheet("Серия", onClose) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Kit.BlockGap)) {
            KitCard {
                KitTitle(if (head.kind == OpKind.TRANSFER && head.note.trim().equals("Доход", ignoreCase = true))
                    "Перевод по расписанию" else head.note.ifBlank { "Повтор" })
                KitRow("Вид", value = seriesKindText(head.kind))
                KitRow("Сумма", value = rubText(head.amount) + "\u00A0₽")
                KitRow("День", value = head.day.toString() + " числа")
                KitRow("Периодичность", value = repeatText(head))
                if (versions.size > 1) {
                    KitLabel("Версий условий: ${versions.size}. Прошлые месяцы не пересчитываются.")
                }
                KitLabel(
                    if (head.kind == OpKind.INCOME) {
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
                            value = rubText(entry.amount) + "\u00A0₽",
                            valueColor = if (entry.originalDate == current?.originalDate) Kit.Accent else Kit.Text,
                            onClick = { selected = entry.originalDate },
                        )
                    }
                }
            }

            if (current != null) {
                KitCard {
                    KitTitle("Изменить операцию")
                    KitLabel("Сумма")
                    SeriesField(amountText, { text ->
                        amountText = if (parseRubText(text) == null) text else com.wolfpaw.consigliere.ui.kit.signedMoneyTyping(text)
                        hint = null
                    }, "series-amount", "Сумма операции")
                    KitLabel("Новая дата")
                    SeriesField(dateInput, { text ->
                        dateInput = text.filter { ch -> ch.isDigit() || ch == '.' || ch == ',' || ch == ' ' }
                        hint = null
                    }, "series-date", "Дата операции")
                    // Вопрос над кнопками называет выбор целиком, на кнопках две слова (`B-85`).
                    KitLabel("К каким платежам применить изменения?")
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        KitButton("Один раз", Modifier.weight(1f).testTag("series-only"), fullWidth = true) {
                            val (sum, date) = values() ?: return@KitButton
                            val key = current.originalDate
                            val result = state.edit { p -> p.replaceOccurrence(seriesId, key, date = date, amount = sum) }
                            hint = (result as? com.wolfpaw.consigliere.data.SaveOutcome.Failed)?.message
                        }
                        KitButton("И дальше", Modifier.weight(1f).testTag("series-onward"), secondary = true, fullWidth = true) {
                            val (sum, date) = values() ?: return@KitButton
                            val key = current.originalDate
                            // Месяц сетки остаётся исходным: день берётся из даты, фаза не сдвигается.
                            val result = state.edit { p -> p.changeSeriesFrom(seriesId, key, amount = sum, day = date.d) }
                            hint = (result as? com.wolfpaw.consigliere.data.SaveOutcome.Failed)?.message
                        }
                    }
                    KitButton("Пропустить", Modifier.testTag("series-skip"), secondary = true) {
                        val key = current.originalDate
                        val result = state.edit { p -> p.skipOccurrence(seriesId, key) }
                        hint = (result as? com.wolfpaw.consigliere.data.SaveOutcome.Failed)?.message
                    }
                    KitLabel(
                        "«И дальше» применит новую сумму и число месяца " +
                            "с выбранной даты. Прошлые месяцы сохранятся.",
                    )
                }
            }

            hint?.let { KitLabel(it, color = Kit.Warn) }
            KitCard {
                KitTitle("Удаление серии")
                KitLabel("Сначала покажем, что исчезнет: даты, месяцы и записанные суммы.")
                KitButton("Удалить серию", Modifier.testTag("series-delete"), danger = true) { askDelete = true }
            }
        }
    }

    if (askDelete) {
        val preview = profile.seriesDeletePreview(seriesId, state.asOf, horizon)
        ExplainSheet("Удалить серию", onClose = { askDelete = false }) {
            if (preview == null) {
                KitLabel("Серии больше нет.")
            } else {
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
    KitRow(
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
