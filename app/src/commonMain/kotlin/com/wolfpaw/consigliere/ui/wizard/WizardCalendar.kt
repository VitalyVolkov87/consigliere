package com.wolfpaw.consigliere.ui.wizard

import androidx.compose.foundation.background
import com.wolfpaw.consigliere.ui.screens.money.dateText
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
import com.wolfpaw.consigliere.data.draft.DraftAbsence
import com.wolfpaw.consigliere.data.draft.DraftCalendarEdit
import com.wolfpaw.consigliere.data.draft.DraftDayKind
import com.wolfpaw.consigliere.data.draft.WizardDraft
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitChip
import com.wolfpaw.consigliere.ui.kit.KitChipFlow
import com.wolfpaw.consigliere.ui.kit.KitIcon
import com.wolfpaw.consigliere.ui.kit.KitIconButton
import com.wolfpaw.consigliere.ui.kit.KitLabel
import com.wolfpaw.consigliere.ui.kit.KitText
import com.wolfpaw.consigliere.ui.kit.KitQuietButton
import com.wolfpaw.consigliere.ui.kit.KitType
import com.wolfpaw.consigliere.ui.kit.accessibleClick
import com.wolfpaw.consigliere.ui.screens.data.profileWorkCalendar
import com.wolfpaw.consigliere.ui.screens.money.monthTitle

/**
 * Календарь мастера: свой календарь и производственный.
 *
 * Слова владельца 05.12: «проставить свои отпуска, отгулы и прочее», «рабочий день в выходной
 * с оплатой в двойном размере либо с выдачей отгула и отгул за свой счет» (`B-318`), затем
 * «выходной нужен для региональных праздников и если человек сам будет править производственный
 * календарь» и сверхурочные часы (`B-320`).
 *
 * Свой календарь: отпуск, больничный, за свой счёт, работа в выходной, сверхурочные. Они принадлежат
 * работе. Производственный: праздник региона, перенос, свой выходной. Он действует на все работы
 * и меняет норму дней месяца, поэтому оклад за месяц не падает от лишнего праздника.
 *
 * Отметки живут в черновике и в профиль попадают только по «Открыть». Числа листка пересчитывает
 * чистый FinanceSnapshot, а сетка дней идёт по тому же календарю профиля, что и лист «Календарь»
 * ([profileWorkCalendar]): поставленный календарь России плюс правки черновика.
 */
@Composable
internal fun WizardCalendarCard(draft: WizardDraft, asOf: Date) {
    var open by remember { mutableStateOf(false) }
    val count = draft.absences.size + draft.calendarEdits.size
    Column(
        Modifier.fillMaxWidth().background(Kit.Surface, RoundedCornerShape(Kit.Radius)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                KitLabel("Календарь")
                KitText(
                    if (count == 0) "Отпуска и праздники не отмечены" else "Отметок: " + count,
                    color = Kit.Muted,
                    size = KitType.Label,
                )
            }
            KitQuietButton(
                if (open) "Свернуть" else "Открыть",
                Modifier.testTag("wizard-calendar-toggle"),
            ) { open = !open }
        }
        if (!open) return@Column
        WizardCalendarBody(draft, asOf)
    }
}

@Composable
private fun WizardCalendarBody(draft: WizardDraft, asOf: Date) {
    // Календарь профиля черновика: тот же, что у листа «Календарь» и у чистого расчёта.
    val calendar = remember(draft, asOf) { profileWorkCalendar(draft.toProfile(asOf)) }
    var jobAt by remember { mutableStateOf(0) }
    var production by remember { mutableStateOf(false) }
    // Отметки календаря касаются работы с табелем: у доходов и пенсии его нет (слова владельца 12.12, `B-523`).
    val jobs = draft.tabledJobs()
    if (jobs.size > 1 && !production) {
        KitLabel("Работа")
        WizardChips {
            jobs.forEach { (index, job) ->
                KitChip(
                    text = job.name.trim().ifBlank { "Работа ${index + 1}" },
                    selected = jobAt == index,
                    tag = "wizard-calendar-job-$index",
                ) { jobAt = index }
            }
        }
    }

    var weekend by remember { mutableStateOf(false) }
    var weekendDouble by remember { mutableStateOf(true) }
    var kind by remember { mutableStateOf(DraftDayKind.VACATION) }
    var pending by remember { mutableStateOf<Date?>(null) }
    var dayOff by remember { mutableStateOf("") }
    var hours by remember { mutableStateOf("") }

    // Два календаря: свой и производственный (ответ владельца 05.12, `B-320`).
    WizardChips {
        KitChip("Свой календарь", !production, tag = "wizard-calendar-mode-own") {
            production = false
            pending = null
        }
        KitChip("Производственный", production, tag = "wizard-calendar-mode-production") {
            production = true
            pending = null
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

    if (production) {
        WizardNote(
            "Праздник региона, перенос или свой выходной. Норма дней месяца уменьшится, оклад " +
                "за полный месяц не изменится. Нажмите день, чтобы сделать его рабочим или нерабочим.",
        )
    } else {
        KitLabel("Вид дня")
        KitChipFlow {
            listOf(DraftDayKind.VACATION, DraftDayKind.SICK, DraftDayKind.UNPAID).forEach { k ->
                KitChip(
                    text = k.title,
                    selected = !weekend && !isOvertime(kind) && kind == k,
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
            KitChip("Сверхурочные", isOvertime(kind), tag = "wizard-calendar-kind-overtime") {
                weekend = false
                kind = DraftDayKind.OVERTIME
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
        if (isOvertime(kind)) {
            WizardField(
                label = "Часов сверхурочно",
                value = hours,
                tag = "wizard-calendar-overtime-hours",
                placeholder = "2",
            ) { v -> hours = v.filter { c -> c.isDigit() || c == ',' || c == '.' }.take(4) }
            WizardNote("Оплата по статье 152 ТК: первые два часа в полуторном размере, дальше в двойном.")
        }
    }

    val grid = remember(month) { monthGrid(month) }
    grid.chunked(7).forEach { week ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            week.forEach { day ->
                if (day == null) {
                    Box(Modifier.weight(1f).aspectRatio(1f))
                } else {
                    val edit = calendarEditOn(draft.calendarEdits, day)
                    CalendarCell(
                        day = day,
                        workday = if (production) (edit?.working ?: calendar.isWorkday(day)) else calendar.isWorkday(day),
                        marks = if (production) emptyList() else marksOn(draft.absences, jobAt, day),
                        pending = !production && pending == day,
                        edited = production && edit != null,
                        onPick = {
                            if (production) {
                                // Второе нажатие снимает правку: официальное значение возвращается.
                                WizardDraftStore.change { d ->
                                    val rest = d.calendarEdits.filterNot { parseDateOrNull(it.date) == day }
                                    d.copy(
                                        calendarEdits = if (edit == null) {
                                            rest + DraftCalendarEdit(dateText(day), !calendar.isWorkday(day))
                                        } else {
                                            rest
                                        },
                                    )
                                }
                            } else if (weekend) {
                                val k = if (weekendDouble) DraftDayKind.WEEKEND_DOUBLE else DraftDayKind.WEEKEND_DAYOFF
                                val record = DraftAbsence(jobAt, k, dateText(day), dateText(day), if (weekendDouble) "" else dayOff)
                                WizardDraftStore.change { d -> d.copy(absences = d.absences + record) }
                            } else if (isOvertime(kind)) {
                                val record = DraftAbsence(jobAt, DraftDayKind.OVERTIME, dateText(day), dateText(day), hours = hours)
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
    if (!production && pending != null) {
        WizardNote("Начало " + dateText(pending!!) + ". Нажмите последний день.", color = Kit.Accent)
    }

    if (production) {
        val edits = draft.calendarEdits.withIndex()
        if (edits.none()) {
            KitText("Правок нет: календарь официальный.", color = Kit.Muted, size = KitType.Label)
        } else {
            edits.forEach { entry ->
                Row(Modifier.fillMaxWidth().heightIn(min = Kit.Touch), verticalAlignment = Alignment.CenterVertically) {
                    KitText(
                        entry.value.date + (if (entry.value.working) " · рабочий" else " · нерабочий"),
                        Modifier.weight(1f),
                        color = Kit.Text,
                        size = KitType.Label,
                    )
                    KitQuietButton("Убрать", Modifier.testTag("wizard-calendar-edit-remove-" + entry.index)) {
                        WizardDraftStore.change { d ->
                            d.copy(calendarEdits = d.calendarEdits.filterIndexed { index, _ -> index != entry.index })
                        }
                    }
                }
            }
        }
        return
    }

    val mine = draft.absences.withIndex().filter { it.value.jobAt == jobAt }
    if (mine.isEmpty()) {
        KitText("Отметок нет: календарь считается официальным.", color = Kit.Muted, size = KitType.Label)
    } else {
        mine.forEach { entry ->
            Row(Modifier.fillMaxWidth().heightIn(min = Kit.Touch), verticalAlignment = Alignment.CenterVertically) {
                KitText(entry.value.label(), Modifier.weight(1f), color = Kit.Text, size = KitType.Label)
                KitQuietButton("Убрать", Modifier.testTag("wizard-calendar-remove-" + entry.index)) {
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
    val noHours = draft.absences.count { it.kind == DraftDayKind.OVERTIME && it.overtimeOf() == null }
    if (noHours > 0) {
        WizardNote("У сверхурочных укажите часы: без часов отметка в листок не попадёт.", color = Kit.Warn)
    }
    WizardNote("Отпуск и больничный меняют отработанные дни листка. Официальные праздники приложение знает само.")
}

/** Сверхурочные это не работа в выходной: у них свои часы и своя оплата. */
private fun isOvertime(kind: DraftDayKind): Boolean = kind == DraftDayKind.OVERTIME

/** Правка производственного календаря на этот день, если она есть. */
internal fun calendarEditOn(edits: List<DraftCalendarEdit>, day: Date): DraftCalendarEdit? =
    edits.firstOrNull { parseDateOrNull(it.date) == day }

/** Подпись отметки в списке: вид, даты, часы и день отгула. */
internal fun DraftAbsence.label(): String = when (kind) {
    DraftDayKind.VACATION, DraftDayKind.SICK, DraftDayKind.UNPAID ->
        kind.title + " " + from + if (to.isBlank() || to == from) "" else " - " + to
    DraftDayKind.WEEKEND_DOUBLE -> "Работа в выходной " + from + ", вдвое"
    DraftDayKind.WEEKEND_DAYOFF -> "Работа в выходной " + from + ", отгул " + dayOff.ifBlank { "дата отгула" }
    DraftDayKind.OVERTIME -> "Сверхурочные " + from + ", " + hours + " ч"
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
            DraftDayKind.OVERTIME -> if (a.overtimeOf()?.date == day) a.kind else null
        }
    }

@Composable
private fun androidx.compose.foundation.layout.RowScope.CalendarCell(
    day: Date,
    workday: Boolean,
    marks: List<DraftDayKind>,
    pending: Boolean,
    edited: Boolean,
    onPick: () -> Unit,
) {
    val dayText = day.d.toString()
    val background = when {
        pending || edited -> Kit.Selected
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

/** Цвет отметки: отпуск зелёный, больничный красный, за свой счёт жёлтый, выходной и часы синие. */
private fun markColor(kind: DraftDayKind): Color = when (kind) {
    DraftDayKind.VACATION -> Kit.Green
    DraftDayKind.SICK -> Kit.Danger
    DraftDayKind.UNPAID -> Kit.Warn
    DraftDayKind.WEEKEND_DOUBLE, DraftDayKind.WEEKEND_DAYOFF -> Kit.Accent
    DraftDayKind.OVERTIME -> Kit.Accent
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
