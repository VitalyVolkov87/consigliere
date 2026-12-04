package com.wolfpaw.consigliere.ui.wizard

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.engine.Engine
import com.wolfpaw.consigliere.data.draft.DraftAbsence
import com.wolfpaw.consigliere.data.draft.DraftDayKind
import com.wolfpaw.consigliere.data.draft.WizardDraft
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitChip
import com.wolfpaw.consigliere.ui.kit.KitChipFlow
import com.wolfpaw.consigliere.ui.kit.KitIcon
import com.wolfpaw.consigliere.ui.kit.KitIconButton
import com.wolfpaw.consigliere.ui.kit.KitLabel
import com.wolfpaw.consigliere.ui.kit.KitText
import com.wolfpaw.consigliere.ui.kit.KitTextButton
import com.wolfpaw.consigliere.ui.kit.KitType
import com.wolfpaw.consigliere.ui.kit.accessibleClick
import com.wolfpaw.consigliere.ui.screens.money.monthTitle

/**
 * Личный календарь мастера: отпуска, больничные, дни за свой счёт и работа в выходной.
 *
 * Слова владельца 05.12 (`B-318`): «хорошо бы дать возможность нырнуть в производственный календарь
 * и проставить свои отпуска, отгулы и прочее». Уточнение того же дня: «Должен быть рабочий день
 * в выходной с оплатой в двойном размере либо с выдачей отгула и отгул за свой счет».
 *
 * Отметки живут в черновике мастера, а не в профиле: до «Открыть» рабочие данные не трогаются.
 * Отпуск, больничный и «за свой счёт» задаются двумя касаниями (первый и последний день),
 * работа в выходной одним касанием. Числа листка на шаге пересчитываются сразу: это тот же [Engine].
 */
@Composable
internal fun WizardCalendarCard(draft: WizardDraft, asOf: Date, engine: Engine) {
    var open by remember { mutableStateOf(false) }
    val records = draft.absences
    Column(
        Modifier.fillMaxWidth().background(Kit.Surface, RoundedCornerShape(Kit.Radius)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                KitLabel("Производственный календарь")
                KitText(
                    if (records.isEmpty()) "Отпуска и больничные не отмечены" else "Отметок: " + records.size,
                    color = Kit.Muted,
                    size = KitType.Label,
                )
            }
            KitTextButton(
                if (open) "Свернуть" else "Открыть",
                Modifier.testTag("wizard-calendar-toggle"),
            ) { open = !open }
        }
        if (!open) return@Column
        WizardCalendarBody(draft, asOf, engine)
    }
}

@Composable
private fun WizardCalendarBody(draft: WizardDraft, asOf: Date, engine: Engine) {
    var jobAt by remember { mutableStateOf(0) }
    if (draft.jobs.size > 1) {
        KitLabel("Работа")
        WizardChips {
            draft.jobs.forEachIndexed { index, job ->
                KitChip(
                    text = job.name.trim().ifBlank { "Работа ${index + 1}" },
                    selected = jobAt == index,
                    tag = "wizard-calendar-job-$index",
                ) { jobAt = index }
            }
        }
    }

    var month by remember { mutableStateOf(asOf.ym) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        KitIconButton(KitIcon.LEFT, "Предыдущий месяц", Modifier.testTag("wizard-calendar-prev")) {
            month = month.prev()
        }
        KitText(
            monthTitle(month.m) + " " + month.y,
            Modifier.weight(1f),
            color = Kit.Text,
            size = KitType.Emphasis,
            weight = FontWeight.SemiBold,
            align = androidx.compose.ui.text.style.TextAlign.Center,
        )
        KitIconButton(KitIcon.RIGHT, "Следующий месяц", Modifier.testTag("wizard-calendar-next")) {
            month = month.next()
        }
    }

    var weekend by remember { mutableStateOf(false) }
    var weekendDouble by remember { mutableStateOf(true) }
    var kind by remember { mutableStateOf(DraftDayKind.VACATION) }
    var pending by remember { mutableStateOf<Date?>(null) }
    var dayOff by remember { mutableStateOf("") }

    KitLabel("Вид дня")
    // Четыре вида в одну строку не влезают: «Работа в выходной» обрезалась до «Ра…».
    // Ряд переносится, как все ряды чипов в приложении (B-19, B-315).
    KitChipFlow {
        listOf(DraftDayKind.VACATION, DraftDayKind.SICK, DraftDayKind.UNPAID).forEach { k ->
            KitChip(
                text = k.title,
                selected = !weekend && kind == k,
                tag = "wizard-calendar-kind-" + k.name.lowercase(),
            ) {
                weekend = false
                kind = k
                pending = null
            }
        }
        KitChip("Работа в выходной", weekend, tag = "wizard-calendar-kind-weekend") {
            weekend = true
            pending = null
        }
    }
    if (weekend) {
        WizardChips {
            KitChip("Вдвое", weekendDouble, tag = "wizard-calendar-weekend-double") { weekendDouble = true }
            KitChip("С отгулом", !weekendDouble, tag = "wizard-calendar-weekend-off") { weekendDouble = false }
        }
        if (!weekendDouble) {
            WizardField(
                label = "День отгула",
                value = dayOff,
                tag = "wizard-calendar-dayoff",
                placeholder = "дд.мм.гггг",
            ) { dayOff = dateInput(it) }
            WizardNote("Сначала укажите день отгула, потом нажмите день работы в выходной.")
        }
    }

    val grid = remember(month) { monthGrid(month) }
    grid.chunked(7).forEach { week ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            week.forEach { day ->
                if (day == null) {
                    Box(Modifier.weight(1f).aspectRatio(1f))
                } else {
                    CalendarCell(
                        day = day,
                        workday = engine.calendar.isWorkday(day),
                        marks = marksOn(draft.absences, jobAt, day),
                        pending = pending == day,
                        onPick = {
                            if (weekend) {
                                val k = if (weekendDouble) DraftDayKind.WEEKEND_DOUBLE else DraftDayKind.WEEKEND_DAYOFF
                                val record = DraftAbsence(jobAt, k, dateText(day), dateText(day), if (weekendDouble) "" else dayOff)
                                WizardDraftStore.change { d -> d.copy(absences = d.absences + record) }
                            } else {
                                val start = pending
                                if (start == null) {
                                    pending = day
                                } else {
                                    val a = if (day < start) day else start
                                    val b = if (day < start) start else day
                                    val record = DraftAbsence(jobAt, kind, dateText(a), dateText(b))
                                    WizardDraftStore.change { d -> d.copy(absences = d.absences + record) }
                                    pending = null
                                }
                            }
                        },
                    )
                }
            }
        }
    }
    if (pending != null) {
        WizardNote("Начало " + dateText(pending!!) + ". Нажмите последний день.", color = Kit.Accent)
    }

    val mine = draft.absences.withIndex().filter { it.value.jobAt == jobAt }
    if (mine.isEmpty()) {
        KitText("Отметок нет: календарь считается официальным.", color = Kit.Muted, size = KitType.Label)
    } else {
        mine.forEach { entry ->
            Row(Modifier.fillMaxWidth().heightIn(min = Kit.Touch), verticalAlignment = Alignment.CenterVertically) {
                KitText(entry.value.label(), Modifier.weight(1f), color = Kit.Text, size = KitType.Label)
                KitTextButton("Убрать", Modifier.testTag("wizard-calendar-remove-" + entry.index)) {
                    WizardDraftStore.change { d ->
                        d.copy(absences = d.absences.filterIndexed { index, _ -> index != entry.index })
                    }
                }
            }
        }
    }
    val noDates = draft.absences.count {
        (it.kind == DraftDayKind.VACATION || it.kind == DraftDayKind.SICK || it.kind == DraftDayKind.UNPAID) &&
            it.daysOf() == null
    }
    if (noDates > 0) {
        WizardNote("Отметок с неверными датами: $noDates. В листок они не попадут.", color = Kit.Warn)
    }
    val noOff = draft.absences.count { it.kind == DraftDayKind.WEEKEND_DAYOFF && it.weekendOf() == null }
    if (noOff > 0) {
        WizardNote("У работы в выходной с отгулом укажите день отгула: без даты она в листок не попадёт.", color = Kit.Warn)
    }
    WizardNote("Отпуск и больничный меняют отработанные дни листка. Официальные праздники приложение знает само.")
}

/** Подпись отметки в списке: вид, даты и день отгула. */
internal fun DraftAbsence.label(): String = when (kind) {
    DraftDayKind.VACATION, DraftDayKind.SICK, DraftDayKind.UNPAID ->
        kind.title + " " + from + if (to.isBlank() || to == from) "" else " - " + to
    DraftDayKind.WEEKEND_DOUBLE -> "Работа в выходной " + from + ", вдвое"
    DraftDayKind.WEEKEND_DAYOFF -> "Работа в выходной " + from + ", отгул " + dayOff.ifBlank { "дата отгула" }
}

/** Сетка месяца по семь дней: пустые клетки до первого числа и после последнего. */
internal fun monthGrid(month: YearMonth): List<Date?> {
    val slots = ArrayList<Date?>()
    repeat(month.first.dayOfWeek - 1) { slots += null }
    slots += month.dates()
    while (slots.size % 7 != 0) slots += null
    return slots
}

/** Виды отметок этого дня у этой работы: по ним клетка получает точки. */
internal fun marksOn(records: List<DraftAbsence>, jobAt: Int, day: Date): List<DraftDayKind> =
    records.filter { it.jobAt == jobAt }.mapNotNull { a ->
        when (a.kind) {
            DraftDayKind.VACATION, DraftDayKind.SICK, DraftDayKind.UNPAID -> {
                val range = a.daysOf()
                if (range != null && day >= range.first && day <= range.second) a.kind else null
            }
            DraftDayKind.WEEKEND_DOUBLE, DraftDayKind.WEEKEND_DAYOFF ->
                if (a.weekendOf()?.date == day) a.kind else null
        }
    }

@Composable
private fun androidx.compose.foundation.layout.RowScope.CalendarCell(
    day: Date,
    workday: Boolean,
    marks: List<DraftDayKind>,
    pending: Boolean,
    onPick: () -> Unit,
) {
    val dayText = day.d.toString()
    val background = when {
        pending -> Kit.Selected
        workday -> Kit.SurfaceHigh
        else -> Kit.Bg
    }
    Box(
        Modifier
            .weight(1f)
            .aspectRatio(1f)
            .background(background, RoundedCornerShape(Kit.RadiusSmall))
            .accessibleClick(onPick, dayTalk(day, workday, marks, pending))
            .testTag("wizard-calendar-day-" + day.y + "-" + day.m + "-" + day.d),
        contentAlignment = Alignment.Center,
    ) {
        KitText(dayText, color = if (workday) Kit.Text else Kit.Muted, size = KitType.Label)
        val dot = marks.firstOrNull()?.let { markColor(it) }
        if (dot != null) {
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 3.dp)
                    .size(5.dp)
                    .background(dot, CircleShape),
            )
        }
    }
}

/** Цвет отметки: отпуск зелёный, больничный красный, за свой счёт жёлтый, выходной синий. */
private fun markColor(kind: DraftDayKind): Color = when (kind) {
    DraftDayKind.VACATION -> Kit.Green
    DraftDayKind.SICK -> Kit.Danger
    DraftDayKind.UNPAID -> Kit.Warn
    DraftDayKind.WEEKEND_DOUBLE, DraftDayKind.WEEKEND_DAYOFF -> Kit.Accent
}

/** Что диктор говорит о клетке: день, рабочий он или нет и какие отметки на нём. */
internal fun dayTalk(day: Date, workday: Boolean, marks: List<DraftDayKind>, pending: Boolean): String {
    val head = "День " + day.d + ", " + dateText(day) + ", " + if (workday) "рабочий" else "нерабочий"
    val tail = when {
        pending -> ". Начало выбранного промежутка"
        marks.isEmpty() -> ""
        else -> ". " + marks.joinToString(", ") { it.title }
    }
    return head + tail
}
