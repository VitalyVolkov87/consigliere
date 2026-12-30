package com.wolfpaw.consigliere.ui.screens.data

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import kotlinx.coroutines.launch
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.wolfpaw.consigliere.core.*
import com.wolfpaw.consigliere.core.model.*
import com.wolfpaw.consigliere.data.SaveOutcome
import com.wolfpaw.consigliere.ui.AppState
import com.wolfpaw.consigliere.ui.kit.*
import com.wolfpaw.consigliere.ui.screens.money.*

import com.wolfpaw.consigliere.core.finance.tripEstimate
import com.wolfpaw.consigliere.core.finance.priorTripDaily
import androidx.compose.ui.Alignment

internal data class PayEditor(
    val kind: WageKind, val trip: WorkTrip? = null,
    val weekend: WeekendWork? = null, val change: PayrollChange? = null,
) {
    val existing get() = trip != null || weekend != null || change != null
}

private fun caption(ym: YearMonth) = monthTitle(ym.m) + " " + ym.y
private fun installment(ym: YearMonth, early: Boolean) =
    (if (early) "Аванс" else "Зарплата") + " за " + caption(ym).lowercase()

@Composable
internal fun PayMonthPicker(
    month: YearMonth, from: YearMonth, to: YearMonth,
    select: (YearMonth) -> Unit, pick: (() -> Unit)? = null,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        KitIconButton(KitIcon.LEFT, "Прошлый месяц", enabled = month > from) { select(month.prev()) }
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            if (pick == null) KitTitle(caption(month))
            else KitRow(caption(month), Modifier.testTag("pay-month-picker"), onClick = pick)
        }
        KitIconButton(KitIcon.RIGHT, "Следующий месяц", enabled = month < to) { select(month.next()) }
    }
}

@Composable
internal fun PayrollEvents(job: Job, month: YearMonth, open: (PayEditor) -> Unit) {
    val sheet = job.sheets.firstOrNull { it.ym == month }
    KitCard {
        KitTitle(if (sheet == null) "Что изменит зарплату" else "По табелю")
        if (sheet != null) {
            val rows = sheet.rows
            val days = rows.filter { it.kind == WageKind.TRIP }.sumOf { it.units }
            if (days > 0) KitRow("Командировки", value = "$days раб. дн.")
            val weekends = rows.filter { it.kind == WageKind.WEEKEND || it.kind == WageKind.TRAVEL_WEEKEND }
            for ((period, items) in weekends.groupBy { it.period }) {
                // Две строки двойной оплаты могут относиться к одной смене.
                KitLabel("Выходные за " + caption(period).lowercase() + " · строки оплаты " +
                    items.joinToString(" + ") { it.units.toString() + " ч" })
            }
            KitLabel("Табель заменяет прогноз за этот месяц. Исправление добавьте в месяц начисления.")
        }
        for (v in job.trips.filter { it.start.ym <= month && it.end.ym >= month }) {
            KitRow("Командировка", value = shortDateText(v.start) + " – " + shortDateText(v.end),
                onClick = if (sheet == null) { { open(PayEditor(WageKind.TRIP, trip = v)) } } else null)
            if (sheet != null) KitLabel("Оплата по табелю")
            else KitLabel((if (v.daily.v == 0L) "Средний по истории" else rubAmount(v.daily) + " в день") +
                if (v.topUp) " · с доплатой до оклада" else "")
        }
        for (w in job.weekendWork.filter { it.credited == month || it.date.ym == month }) {
            KitRow("Выходной · " + shortDateText(w.date), value = w.hours.toString() +
                if (w.pay == WeekendPay.DOUBLE) " ч × 2" else " ч × 1",
                onClick = if (job.sheets.none { it.ym == w.credited }) { { open(PayEditor(WageKind.WEEKEND, weekend = w)) } } else null)
            KitLabel(if (job.sheets.any { it.ym == w.credited }) "В расчёте используется табель"
                else installment(w.credited, w.advance ?: (job.hourly && (w.date.d <= 15 || w.credited > w.date.ym))))
        }
        for (c in job.payChanges.filter { it.credited == month || it.source == month }) {
            KitRow(c.title, value = rubAmount(c.delta), onClick = { open(PayEditor(WageKind.BASE, change = c)) })
            KitLabel("Перерасчёт за " + caption(c.source).lowercase() + " · " +
                installment(c.credited, c.advance) + if (c.net) " · на руки" else " · до налога")
        }
        if (sheet == null) {
            KitRow("Командировка", Modifier.testTag("add-trip"), value = "+ Добавить",
                onClick = { open(PayEditor(WageKind.TRIP)) })
            KitRow("Работа в выходной", Modifier.testTag("add-weekend"), value = "+ Добавить",
                onClick = { open(PayEditor(WageKind.WEEKEND)) })
            KitRow("Перерасчёт", Modifier.testTag("add-revision"), value = "+ Добавить",
                onClick = { open(PayEditor(WageKind.BASE)) })
        }
    }
}

@Composable
internal fun PayrollEventSheet(state: AppState, job: Job, ym: YearMonth, editor: PayEditor, close: () -> Unit) {
    val profile = state.profile ?: return
    val trip = editor.kind == WageKind.TRIP
    val work = editor.kind == WageKind.WEEKEND
    val correction = !trip && !work
    val title = if (trip) "Командировка" else if (work) "Работа в выходной" else "Перерасчёт"
    val initial = editor.trip?.start ?: editor.weekend?.date ?: state.asOf.takeIf { it.ym == ym } ?: ym.first
    var start by remember { mutableStateOf(initial) }
    var end by remember { mutableStateOf(editor.trip?.end ?: start) }
    var credited by remember { mutableStateOf(editor.change?.credited ?: editor.weekend?.credited ?: ym) }
    var source by remember { mutableStateOf(editor.change?.source ?: ym.prev()) }
    var picking by remember { mutableStateOf("") }
    var hours by remember { mutableStateOf((editor.weekend?.hours ?: 8).toString()) }
    val away = job.trips.any { start in it.start..it.end }
    var twice by remember(start) { mutableStateOf(editor.weekend?.let { it.pay == WeekendPay.DOUBLE } ?: !away) }
    var regional by remember(start) { mutableStateOf(editor.weekend?.coefficients ?: !away) }
    var early by remember(start, credited) { mutableStateOf(editor.change?.advance ?: editor.weekend?.advance ?:
        (work && job.hourly && (start.d <= 15 || credited > start.ym))) }
    var topUp by remember { mutableStateOf(editor.trip?.topUp ?: job.trips.lastOrNull()?.topUp ?:
        job.sheets.any { s -> s.rows.any { it.kind == WageKind.TRIP_EXTRA } }) }
    var deduct by remember { mutableStateOf((editor.change?.delta?.v ?: 0L) < 0L) }
    var net by remember { mutableStateOf(editor.change?.net ?: false) }
    var reason by remember { mutableStateOf(editor.change?.title ?: "Исправление бухгалтерии") }
    var sum by remember { mutableStateOf((editor.trip?.daily ?: editor.change?.delta)?.v?.takeIf { it != 0L }
        ?.let { rubText(Kop(kotlin.math.abs(it))) }.orEmpty()) }
    var error by remember { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf(false) }
    if (picking.isNotEmpty()) {
        OpCalendar(state.asOf, if (picking == "До") end else start, emptyList(), { day ->
            if (picking == "До") end = day else {
                if (day.ym > credited || (credited == start.ym && editor.existing)) credited = day.ym
                if (end == start || day > end) end = day
                start = day
            }
            picking = ""
        }, { picking = "" }, title = picking, futureHint = "Дата для расчёта зарплаты")
        return
    }
    val trips = job.trips.filterNot { it == editor.trip }
    val weekends = job.weekendWork.filterNot { it == editor.weekend }
    val changes = editor.change?.let { job.payChanges - it } ?: job.payChanges
    val amount = parseRubSumText(sum)?.v ?: 0L
    val n = hours.toIntOrNull() ?: 0
    val last = if (trip) end else start
    val locked = job.sheets.any { it.ym == if (trip) start.ym else credited }
    val problem = when {
        locked -> "За этот месяц есть табель. Выберите месяц без табеля."
        !correction && (job.startedAt?.let { start < it } == true || job.endedOn?.let { last > it } == true) ->
            "Дата вне периода работы."
        !correction && (job.vacations.any { start <= it.end && last >= it.start } ||
            job.unpaid.any { start <= it.end && last >= it.start } ||
            job.sick.any { start <= it.end && last >= it.start }) -> "Даты пересекаются с отпуском или больничным."
        trip && job.sheets.any { it.ym in start.ym..end.ym } -> "Часть поездки уже закрыта табелем."
        trip && end < start -> "Окончание раньше начала."
        trip && trips.any { start <= it.end && end >= it.start } -> "На эти дни уже есть поездка."
        trip && sum.isNotBlank() && amount !in 1L..1000000000L -> "Проверьте ставку или оставьте поле пустым."
        work && n !in 1..24 -> "Укажите от 1 до 24 часов."
        work && weekends.any { it.date == start } -> "Этот выходной уже добавлен."
        correction && (amount !in 1L..10000000000L || reason.isBlank()) -> "Укажите причину и сумму больше нуля."
        else -> null
    }
    val update = if (problem != null) null else when {
        trip -> job.copy(trips = (trips + WorkTrip(start, end, Kop(amount), topUp)).sortedBy { it.start })
        work -> job.copy(weekendWork = (weekends + WeekendWork(start,
            if (twice) WeekendPay.DOUBLE else WeekendPay.DAY_OFF, if (twice) null else editor.weekend?.dayOff,
            n, credited, early, regional)).sortedBy { it.date })
        else -> job.copy(payChanges = changes + PayrollChange(source, credited, reason.trim(),
            Kop(if (deduct) -amount else amount), early, net))
    }
    fun candidate(j: Job) = profile.copy(jobs = profile.jobs.map { if (it.id == j.id) j else it })
    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    val draft = remember(profile, update) { update?.let { candidate(it) } }
    fun save(next: Profile) {
        if (saving) return
        if (job !in profile.jobs) {
            error = "Условия работы изменились. Откройте запись заново."
            return
        }
        saving = true
        error = null
        scope.launch {
            try {
                val snapshot = state.preparePreview(profile, next)
                if (state.profile !== profile) {
                    error = "Профиль изменился. Откройте запись заново."
                } else if (snapshot == null || snapshot.blocked) {
                    error = "Не удалось рассчитать выплаты. Проверьте сумму и даты."
                } else {
                    val result = state.edit { next }
                    if (result is SaveOutcome.Failed) error = result.message else close()
                }
            } finally {
                saving = false
            }
        }
    }
    ExplainSheet(title, close) {
        if (saving) {
            KitLabel("Проверяем выплаты и остатки по счетам…")
            return@ExplainSheet
        }
        if (!correction) KitCard {
            KitRow(if (trip) "С" else "День работы", Modifier.testTag("event-start"),
                value = dateText(start), onClick = { picking = if (trip) "С" else "День работы" })
            if (trip) KitRow("По", Modifier.testTag("event-end"), value = dateText(end), onClick = { picking = "До" })
            if (work) {
                MoneyField(hours, { hours = it }, "Часов", "event-hours")
                KitSwitchRow("Двойная оплата", twice) { twice = it }
                KitSwitchRow("Районная и северная", regional) { regional = it }
                KitLabel(if (away) "Выходной в командировке. Проверьте условия оплаты." else
                    "Стоимость часа берётся за месяц работы.")
            }
        }
        if (trip || correction) KitCard {
            if (trip) {
                val rate = remember(start, job) { runCatching { profile.tripEstimate(job, start) }.getOrNull() }
                val previous = remember(start, job) { job.priorTripDaily(start) }
                KitLabel("Прогноз за рабочий день")
                KitTitle(rate?.let { rubAmount(it) } ?: "Недостаточно данных")
                if (previous != null) KitLabel("История неполная. Использована ставка из табеля за " +
                    caption(previous.source).lowercase() + ". Бухгалтерия может пересчитать средний.")
                else KitLabel("По данным за предыдущие 12 месяцев. Пробелы заполняются по графику и окладу.")
            } else {
                KitLabel("За какой месяц исправление")
                PayMonthPicker(source, YearMonth(credited.y - 5, 1), credited, { source = it })
                MoneyField(reason, { reason = it.take(55) }, "Причина", "event-reason")
            }
            val label = if (trip) "Если известна ставка, ₽ в день" else "Сумма, ₽"
            KitLabel(label)
            KitTextInput(sum, { sum = com.wolfpaw.consigliere.ui.screens.money.nonNegativeInput(it) },
                Modifier.fillMaxWidth().kitInputBox().testTag("event-sum").semantics { contentDescription = label },
                numeric = true, placeholder = if (trip) "Автоматически" else "0")
            if (trip) {
                KitSwitchRow("Доплата до оклада", topUp) { topUp = it }
                KitLabel("Оплата по среднему заменит оклад за рабочие дни. Работу в выходной и суточные добавьте отдельно.")
            } else {
                KitSwitchRow("Удержать из выплаты", deduct) { deduct = it }
                KitSwitchRow("Сумма уже после налога", net) { net = it }
            }
        }
        if (!trip) KitCard {
            KitLabel("Месяц начисления")
            PayMonthPicker(credited, if (work) start.ym else source, YearMonth(ym.y + 2, 12), { credited = it })
            KitSwitchRow("Включить в аванс", early) { early = it }
            KitLabel(installment(credited, early) + if (early) "" else " · выплата в следующем месяце")
        }
        if (problem != null) KitLabel(problem, color = Kit.Warn)
        if (draft != null) {
            var preview by remember(draft) { mutableStateOf<List<String>?>(null) }
            var checking by remember(draft) { mutableStateOf(false) }
            if (preview == null) KitButton(if (checking) "Проверяем" else "Проверить выплаты",
                secondary = true, fullWidth = true, enabled = !checking) { checking = true }
            if (checking) LaunchedEffect(draft) {
                val check = state.preparePreview(profile, draft)
                val before = state.financeSnapshot?.salaryPayments.orEmpty().associateBy { it.ref }
                checking = false
                preview = if (check == null || check.blocked) listOf("Проверьте сумму и даты.")
                else {
                    val after = check.salaryPayments.associateBy { it.ref }
                    (before.keys + after.keys).mapNotNull { ref ->
                        val pay = after[ref] ?: before.getValue(ref)
                        val old = before[ref]?.amount ?: Kop(0)
                        val new = after[ref]?.amount ?: Kop(0)
                        if (old == new) null else pay.date to (dateText(pay.date) + "   " +
                            rubAmount(old) + " → " + rubAmount(new))
                    }.sortedBy { it.first }.map { it.second }.let { rows ->
                        rows.take(6) + if (rows.size > 6) listOf("Другие изменившиеся выплаты, всего " + (rows.size - 6))
                        else emptyList()
                    }.ifEmpty { listOf("В пределах прогноза выплаты не изменились.") }
                }
            }
            preview?.let { lines -> KitCard {
                KitTitle("Изменения на руки")
                for (line in lines) KitLabel(line)
            } }
            KitButton("Сохранить", Modifier.testTag("event-save"), fullWidth = true, enabled = !checking) { save(draft) }
        }
        if (editor.existing) KitButton(if (confirm) "Подтвердить удаление" else "Удалить", secondary = true,
            danger = true, fullWidth = true) {
            if (confirm) save(candidate(job.copy(trips = trips, weekendWork = weekends, payChanges = changes)))
            else confirm = true
        }
        error?.let { KitLabel(it, color = Kit.Warn) }
    }
}
