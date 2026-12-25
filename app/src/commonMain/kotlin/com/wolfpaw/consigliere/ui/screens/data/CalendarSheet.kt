package com.wolfpaw.consigliere.ui.screens.data

import com.wolfpaw.consigliere.ui.kit.KitType
import com.wolfpaw.consigliere.ui.screens.money.dateText
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.model.CalendarEdit
import com.wolfpaw.consigliere.core.model.Job
import com.wolfpaw.consigliere.core.model.JobId
import com.wolfpaw.consigliere.core.model.jobsInDisplayOrder
import com.wolfpaw.consigliere.core.time.ProductionCalendar
import com.wolfpaw.consigliere.ui.AppState
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitCard
import com.wolfpaw.consigliere.ui.kit.KitLabel
import com.wolfpaw.consigliere.ui.kit.KitTitle
import com.wolfpaw.consigliere.ui.screens.money.ExplainSheet
import com.wolfpaw.consigliere.ui.screens.money.monthTitle

/**
 * Личный календарь (4.09, 4.11): какие дни рабочие, где отпуск, больничный и праздник.
 *
 * Нажатие на день переключает его вручную: рабочий или нерабочий. Правка хранится в профиле отдельной
 * записью и видна значком «своя». Официальный праздник не переписывается молча: его видно под сеткой.
 */
@Composable
fun CalendarSheet(state: AppState, jobId: JobId?, onClose: () -> Unit) {
    val profile = state.profile ?: return
    // Календарь с правками человека: тот же производственный календарь, по которому считает ядро.
    val calendar = remember(profile.calendarEdits) { profileWorkCalendar(profile) }
    // Работу выбирает человек, а не первая из списка: календарь у каждой работы свой.
    var picked by remember { mutableStateOf(jobId ?: profile.jobs.firstOrNull()?.id) }
    val job = profile.jobs.firstOrNull { it.id == picked } ?: profile.jobs.firstOrNull()
    var month by remember { mutableStateOf(state.asOf.ym) }

    ExplainSheet("Личный календарь", onClose) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (profile.jobs.size > 1) {
                com.wolfpaw.consigliere.ui.kit.KitChipFlow(Modifier.testTag("calendar-job-pick")) {
                    profile.jobsInDisplayOrder().forEach { j ->
                        com.wolfpaw.consigliere.ui.kit.KitChip(
                            j.name,
                            selected = j.id == job?.id,
                            tag = "calendar-job-" + j.id.v,
                        ) { picked = j.id }
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                com.wolfpaw.consigliere.ui.kit.KitIconButton(
                    com.wolfpaw.consigliere.ui.kit.KitIcon.LEFT,
                    "Прошлый месяц",
                    Modifier.testTag("calendar-prev"),
                ) { month = month.prev() }
                Text(monthTitle(month.m) + " " + month.y, color = Kit.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                com.wolfpaw.consigliere.ui.kit.KitIconButton(
                    com.wolfpaw.consigliere.ui.kit.KitIcon.RIGHT,
                    "Следующий месяц",
                    Modifier.testTag("calendar-next"),
                ) { month = month.next() }
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                listOf("пн", "вт", "ср", "чт", "пт", "сб", "вс").forEach {
                    Text(it, Modifier.weight(1f), color = Kit.Muted, fontSize = KitType.Caption.sp, textAlign = TextAlign.Center)
                }
            }
            // Сетка по семь: пустые клетки до первого числа и после последнего.
            val slots = ArrayList<Date?>()
            repeat(month.first.dayOfWeek - 1) { slots += null }
            slots += month.dates()
            while (slots.size % 7 != 0) slots += null
            slots.chunked(7).forEach { week ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    week.forEach { d ->
                        if (d == null) Box(Modifier.weight(1f).heightIn(min = 48.dp)) else DayCell(state, calendar, job, d)
                    }
                }
            }

            KitCard {
                KitTitle("Обозначения")
                KitLabel("Светлый день рабочий, тёмный выходной. Зелёная точка это отпуск, красная больничный, жёлтая своя правка.")
                KitLabel("Нажмите на день, чтобы сделать его рабочим или нерабочим. Повторное нажатие снимает правку.")
            }
            if (profile.calendarEdits.isNotEmpty()) {
                KitCard {
                    KitTitle("Свои правки")
                    profile.calendarEdits.sortedBy { it.date }.forEach { e ->
                        Text(
                            dateText(e.date) + " · " + if (e.working) "рабочий" else "нерабочий",
                            color = Kit.Text,
                            fontSize = KitType.Label.sp,
                        )
                    }
                    Text(
                        "Снять все правки",
                        Modifier
                            .clickable { state.edit { p -> p.copy(calendarEdits = emptyList()) } }
                            .padding(top = 6.dp)
                            .testTag("calendar-clear"),
                        color = Kit.Accent,
                        fontSize = KitType.Label.sp,
                    )
                }
            } else {
                KitLabel("Своих правок нет: календарь официальный.")
            }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.DayCell(
    state: AppState,
    calendar: ProductionCalendar,
    job: Job?,
    d: Date,
) {
    val profile = state.profile ?: return
    val edit = profile.calendarEdits.firstOrNull { it.date == d }
    val worked = calendar.isWorkday(d)
    val vacation = job?.vacations?.any { d >= it.start && d <= it.end } == true
    val sick = job?.sick?.any { d >= it.start && d <= it.end } == true
    val holiday = calendar.isHoliday(d)
    val bg = when {
        edit != null -> Kit.Selected
        worked -> Kit.Surface
        else -> Kit.Bg
    }
    Box(
        Modifier
            .weight(1f)
            .heightIn(min = 48.dp)
            .background(bg, RoundedCornerShape(10.dp))
            .clickable {
                val next = if (edit == null) !worked else null
                state.edit { p ->
                    val rest = p.calendarEdits.filterNot { it.date == d }
                    p.copy(calendarEdits = if (next == null) rest else rest + CalendarEdit(d, next))
                }
            }
            .testTag("calendar-day-" + d.d)
            .semantics {
                contentDescription = "День " + d.d + if (workout(worked, edit)) " рабочий" else " нерабочий"
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(d.d.toString(), color = if (worked) Kit.Text else Kit.Muted, fontSize = KitType.Label.sp)
        val dot = when {
            sick -> Kit.Danger
            vacation -> Kit.Green
            edit != null -> Kit.Warn
            holiday -> Kit.Warn
            else -> null
        }
        if (dot != null) {
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 3.dp)
                    .size(5.dp)
                    .background(dot, RoundedCornerShape(3.dp)),
            )
        }
    }
}

private fun workout(worked: Boolean, edit: CalendarEdit?): Boolean = edit?.working ?: worked
