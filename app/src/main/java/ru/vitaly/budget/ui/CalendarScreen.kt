@file:OptIn(ExperimentalLayoutApi::class)

package ru.vitaly.budget.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.vitaly.budget.data.*
import ru.vitaly.budget.engine.Result
import ru.vitaly.budget.engine.Salary
import ru.vitaly.budget.engine.WorkCal
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth

private val modes = EventKind.entries.map { it.title } + listOf("🎉 Праздник", "💼 Рабочий день")
private val cSick = Color(0xFF7E57C2)
private val cVac = Color(0xFF2FA36B)
private val cOff = Color(0xFFF2A516)
private val cUnp = Color(0xFF8D6E63)
private val cHol = Color(0xFFE5484D)

/** Рабочий календарь: праздники, рабочие субботы, отпуска, отгулы — всё на сетке месяца. */
@Composable
fun WorkCalendarScreen(vm: AppVM, s: AppState, r: Result) {
    var ym by remember { mutableStateOf(YearMonth.from(r.today)) }
    var mode by remember { mutableIntStateOf(0) }
    var first by remember { mutableStateOf<LocalDate?>(null) }
    val cal = WorkCal(s.holidays, s.workSaturdays)
    val prof = s.salaries.firstOrNull()
    val evs = s.events.mapNotNull { e -> runCatching { Triple(e, LocalDate.parse(e.from), LocalDate.parse(e.to)) }.getOrNull() }
    fun eventAt(d: LocalDate) = evs.firstOrNull { !d.isBefore(it.second) && !d.isAfter(it.third) }?.first
    val pays = r.payments.map { it.date }.toSet()

    fun tap(d: LocalDate) {
        val ex = eventAt(d)
        when (mode) {
            in EventKind.entries.indices -> {
                if (first == null && ex != null) { vm.go(Route.EventR(ex.id)); return }
                val f = first
                if (f == null) { first = d; return }
                val (a, b) = if (d.isBefore(f)) d to f else f to d
                val kind = EventKind.entries[mode]
                vm.update { st -> st.copy(events = st.events + WorkEvent(newId(), kind, a.toString(), b.toString(), profileId = prof?.id ?: "")) }
                first = null
            }
            EventKind.entries.size -> vm.update { st -> val k = d.toString(); st.copy(holidays = if (k in st.holidays) st.holidays - k else (st.holidays + k).sorted(), workSaturdays = st.workSaturdays - k) }
            else -> vm.update { st ->
                val k = d.toString()
                if (k in st.holidays) st.copy(holidays = st.holidays - k)
                else if (d.dayOfWeek == DayOfWeek.SATURDAY || d.dayOfWeek == DayOfWeek.SUNDAY) st.copy(workSaturdays = if (k in st.workSaturdays) st.workSaturdays - k else (st.workSaturdays + k).sorted())
                else st
            }
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
        Card {
            Text("Что отмечаю", fontWeight = FontWeight.Bold)
            FlowRow(Modifier.padding(top = 4.dp)) { modes.forEachIndexed { i, t -> ChipSel(t, mode == i) { mode = i; first = null } } }
            Muted(when (mode) {
                0, 1, 2 -> if (first == null) "Нажми первый день, потом последний. Нажатие на уже отмеченный день — открыть и изменить." else "Первый день — ${d(first!!)}. Теперь нажми последний."
                3 -> "Нажми на день, чтобы сделать его праздником (или вернуть обычным)."
                else -> "Нажми на выходной, чтобы сделать его рабочим (перенос), или на праздник — чтобы убрать его."
            }, color = if (first != null) C.acc else null)
        }
        Card(Modifier.swipe({ ym = ym.minusMonths(1) }, { ym = ym.plusMonths(1) })) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("‹", fontSize = 24.sp, modifier = Modifier.clickable { ym = ym.minusMonths(1) }.padding(horizontal = 12.dp))
                Text(monthName(ym), Modifier.weight(1f), textAlign = TextAlign.Center, fontWeight = FontWeight.Bold)
                Text("›", fontSize = 24.sp, modifier = Modifier.clickable { ym = ym.plusMonths(1) }.padding(horizontal = 12.dp))
            }
            Spacer(Modifier.height(6.dp))
            Row { listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс").forEach { Text(it, Modifier.weight(1f), textAlign = TextAlign.Center, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
            val lead = ym.atDay(1).dayOfWeek.value - 1
            val cells = List(lead) { null } + (1..ym.lengthOfMonth()).map { ym.atDay(it) }
            cells.chunked(7).forEach { week ->
                Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                    for (i in 0 until 7) {
                        val day = week.getOrNull(i)
                        Box(Modifier.weight(1f).aspectRatio(1f).padding(2.dp)) {
                            if (day != null) {
                                val ev = eventAt(day)
                                val hol = cal.isHoliday(day)
                                val work = prof?.let { Salary.scheduled(it, cal, day) } ?: cal.isWork(day)
                                val bg = when (ev?.kind) { EventKind.VACATION -> cVac; EventKind.DAYOFF -> cOff; EventKind.UNPAID -> cUnp; EventKind.SICK -> cSick; null -> if (hol) cHol.copy(alpha = .15f) else Color.Transparent }
                                val sel = first == day
                                Column(Modifier.fillMaxSize().clip(RoundedCornerShape(8.dp)).background(if (ev != null) bg.copy(alpha = .8f) else bg)
                                    .then(if (day == r.today || sel) Modifier.border(2.dp, if (sel) C.acc else MaterialTheme.colorScheme.onSurface, RoundedCornerShape(8.dp)) else Modifier)
                                    .clickable { tap(day) }, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                                    Text(day.dayOfMonth.toString(), fontSize = 14.sp,
                                        fontWeight = if (work) FontWeight.SemiBold else FontWeight.Normal,
                                        color = when { ev != null -> Color.White; hol -> cHol; !work -> MaterialTheme.colorScheme.onSurfaceVariant; else -> MaterialTheme.colorScheme.onSurface })
                                    Text(if (day in pays) "💰" else if (work && ev == null) "•" else " ", fontSize = 8.sp, color = if (ev != null) Color.White else C.acc)
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            FlowRow {
                listOf(cVac to "отпуск", cOff to "отгул", cUnp to "за свой счёт", cSick to "больничный", cHol to "праздник").forEach { (c, t) ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(end = 10.dp, bottom = 4.dp)) { Dot(c, 8.dp); Spacer(Modifier.width(4.dp)); Muted(t) }
                }
                Muted("• рабочий день  💰 выплата")
            }
            val norm = generateSequence(ym.atDay(1)) { it.plusDays(1) }.takeWhile { it.monthValue == ym.monthValue }.count { prof?.let { p -> Salary.scheduled(p, cal, it) } ?: cal.isWork(it) }
            Muted("${if (prof?.schedule == ScheduleKind.SHIFT || prof?.schedule == ScheduleKind.ROTATION) "Смен" else "Рабочих дней"} в месяце: $norm")
        }
        val monthEvents = evs.filter { !it.third.isBefore(ym.atDay(1)) && !it.second.isAfter(ym.atEndOfMonth()) }
        if (monthEvents.isNotEmpty()) {
            Section("В этом месяце")
            Card {
                monthEvents.forEach { (e, f, t) ->
                    Row(Modifier.fillMaxWidth().clickable { vm.go(Route.EventR(e.id)) }.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("${modes[e.kind.ordinal]} · ${d(f)}–${d(t)}", modifier = Modifier.weight(1f))
                        if ((e.kind == EventKind.VACATION || e.kind == EventKind.SICK) && prof != null) Text(money(Salary.vacation(prof, e, cal, events = s.events).net), fontWeight = FontWeight.SemiBold, color = C.live)
                        Text("  ›", color = C.acc)
                    }
                }
            }
        }
    }
}
