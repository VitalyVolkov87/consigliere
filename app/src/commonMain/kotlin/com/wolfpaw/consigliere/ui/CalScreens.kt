package com.wolfpaw.consigliere.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.wolfpaw.consigliere.core.*

/**
 * Задача №3, макеты WorkCal и WorkCalDay: «Мой календарь» (отметить больничный, дни без сохранения, сверхурочные)
 * и расчёт больничного. Отметки лежат в данных работы; зарплату и выплаты по ним считает ядро.
 */

private fun exact(k: Kop) = if (Privacy.hidden) "•••" else fmtExact(k)

/** Часы из минут: 90 → «1,5», 120 → «2», 75 → «1,25». */
internal fun hoursText(minutes: Int): String {
    val frac = (minutes % 60 * 100 + 30) / 60
    return "${minutes / 60}" + if (frac == 0) "" else "," + frac.toString().padStart(2, '0').trimEnd('0')
}

/** Минуты из ввода часов: «1,5» → 90; пусто или мусор → null. */
private fun minutesOf(text: String): Int? = parseRub(text)?.let { ((it * 60 + 50) / 100).toInt() }

private fun periodText(l: SickLeave): String = when {
    l.start == l.end -> "${dayMonth(l.start)} ${l.end.y}"
    l.start.ym == l.end.ym -> "${l.start.d}–${l.end.d} ${GEN[l.end.m - 1]} ${l.end.y}"
    else -> "${dayMonth(l.start)} – ${dayMonth(l.end)} ${l.end.y}"
}

private class DayLook(val bg: Color, val fg: Color, val label: String?)

/** День производственного календаря (макет 4.11): праздник, региональный день, сокращённый день, правка пользователя. */
private fun prodLook(cal: ProductionCalendar, d: Date): DayLook {
    val edit = cal.userEdits[d]
    return when {
        edit != null -> DayLook(C.raised2, if (edit) C.green else C.red, "правка")
        d in cal.regional -> DayLook(C.violet.copy(alpha = 0.18f), C.violet, "рег")
        cal.isHolidayOff(d) && !cal.isWorkday(d) -> DayLook(C.redBg, C.red, "празд")
        cal.isWorkday(d) && cal.dayHours(d) < 8 -> DayLook(C.raised, C.text, "−1 ч")
        cal.isWorkday(d) -> DayLook(C.raised, C.text, null)
        else -> DayLook(Color.Transparent, C.faint, null)
    }
}

private fun lookOf(job: Job, cal: ProductionCalendar, d: Date): DayLook {
    val ot = job.overtime.firstOrNull { it.date == d }
    return when {
        job.sick.any { it.contains(d) } -> DayLook(C.redBg, C.red, "бол")
        job.unpaid.any { it.contains(d) } -> DayLook(C.raised2, C.soft, "б/с")
        job.vacations.any { it.contains(d) } -> DayLook(C.bannerBg, C.amber, "отп")
        ot != null -> DayLook(C.selected, C.accent, "+${hoursText(ot.minutes)}ч")
        job.schedule.scheduled(cal, d) -> DayLook(C.okBg, C.green, null)
        d.isWeekend || job.schedule.byCycle -> DayLook(Color.Transparent, C.faint, null)
        else -> DayLook(Color.Transparent, C.red, "празд")
    }
}

@Composable
private fun RowScope.DayCell(d: Date, look: DayLook, isToday: Boolean, onClick: () -> Unit) {
    Column(
        Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(10.dp)).background(look.bg)
            .then(if (isToday) Modifier.border(2.dp, C.accent, RoundedCornerShape(10.dp)) else Modifier)
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        T("${d.d}", 15, 600, look.fg)
        look.label?.let { T(it, 9, 700, look.fg) }
    }
}

@Composable
private fun Legend(color: Color, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) { Dot(color); Sub(text, size = 12) }
}

/** «Мой календарь»: месяц с отметками, итоги месяца и ссылки на расчёт больничных. Нажатие на день открывает выбор. */
@Composable
fun WorkCalSheet(model: AppModel, job: Job, onClose: () -> Unit, onSick: (SickLeave) -> Unit = {}, month0: YearMonth? = null, pick0: Date? = null,
                 prod0: Boolean = false, onProdCal: () -> Unit = {}) {
    val today = model.today
    var month by remember { mutableStateOf(month0 ?: today.ym) }
    var picked by remember { mutableStateOf(pick0) }
    var prod by remember { mutableStateOf(prod0) }
    var pickedProd by remember { mutableStateOf<Date?>(null) }
    val engine = remember(model.profile) { model.engine }
    val cal = engine.cal
    val s = engine.slip(job, month)
    Sheet(onClose, gap = 10) {
        H1("Календарь")
        Sub(if (prod) "${job.name}. Праздники, переносы и ваши правки: от них зависят норма и день выплаты." else "${job.name}. Отметьте больничный, дни без сохранения и сверхурочные: зарплата пересчитается.")
        Seg(listOf("Мой график", "Производственный"), if (prod) 1 else 0) { prod = it == 1 }
        Row(verticalAlignment = Alignment.CenterVertically) {
            IBtn("back") { month = month.prev() }
            T(monthTitle(month), 17, 700, modifier = Modifier.weight(1f), align = TextAlign.Center)
            IBtn("chev") { month = month.next() }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            WD_LOW.forEach { T(it, 12, color = C.muted, modifier = Modifier.weight(1f), align = TextAlign.Center) }
        }
        val cells: List<Date?> = List<Date?>(month.first.dayOfWeek - 1) { null } + month.dates()
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            cells.chunked(7).forEach { week ->
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (i in 0 until 7) {
                        val d = week.getOrNull(i)
                        if (d == null) Spacer(Modifier.weight(1f).height(44.dp))
                        else if (prod) DayCell(d, prodLook(cal, d), d == today) { pickedProd = d }
                        else DayCell(d, lookOf(job, cal, d), d == today) { picked = d }
                    }
                }
            }
        }
        if (prod) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { Legend(C.red, "праздник РФ"); Legend(C.violet, "региональный") }
            Sub("−1 ч: сокращённый день. Правка: ваша отметка, обновление календаря её не затрёт.", size = 12)
            val mine = (cal.userEdits.keys + cal.regional).filter { it.ym == month }.sorted()
            mine.forEach { d ->
                CardBox(bg = C.selected, gap = 6, radius = 16) {
                    T("${dayMonth(d)}: " + (cal.userEdits[d]?.let { if (it) "рабочий день по вашей правке" else "нерабочий день по вашей правке" } ?: "региональный нерабочий день"), 14, 700)
                    Row { Btn2("Убрать правку") { model.editDay(d, null) } }
                }
            }
            Sub((if (cal.isForecast(month.y)) "${month.y}: прогноз по ст. 112 ТК." else "${month.y}: постановление Правительства РФ.") + " Календарь общий для всех работ.", size = 12)
            Row { Btn2("Регион и источник календаря", onClick = onProdCal) }
        } else Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Legend(C.green, "работа"); Legend(C.faint, "выходной"); Legend(C.amber, "отпуск")
        }
        if (!prod) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Legend(C.red, "больничный"); Legend(C.muted, "без сохранения"); Legend(C.accent, "сверхурочные")
        }
        val calSick = month.dates().count { d -> job.sick.any { it.contains(d) } }
        val calUnpaid = month.dates().count { d -> job.unpaid.any { it.contains(d) } }
        Well(gap = 6) {
            Kv(buildList {
                add("Рабочих по графику" to "${s.normDays}")
                add("Отработано" to "${s.workedDays}")
                if (calSick > 0) add("Больничный" to days(calSick))
                if (calUnpaid > 0) add("Без сохранения" to days(calUnpaid))
                if (s.overtimeMinutes > 0) add("Сверхурочные" to "${hoursText(s.overtimeMinutes)} ч")
            })
        }
        job.sick.filter { it.start.ym <= month && it.end.ym >= month }.forEach { l ->
            val p = engine.sickPay(job, l)
            CardBox(bg = C.selected, gap = 6, radius = 16, onClick = { onSick(l) }) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(Modifier.weight(1f)) {
                        T("Больничный ${periodText(l)}", 14, 700)
                        Sub("На руки ${money(p.net)} ₽: " + if (p.sfrDays > 0) "${dayMonth(minOf(p.employerDate, p.sfrDate))} и ${dayMonth(maxOf(p.employerDate, p.sfrDate))}" else dayMonth(p.employerDate))
                    }
                    Ic("chev", C.accent, 16)
                }
            }
        }
        Sub("Больничные и дни без сохранения уменьшают оклад, премию «за отработанное», районный и северные. Праздники и переносы меняются на вкладке «Производственный».", size = 12)
        }
    }
    picked?.let { d -> DayDialog(model, job, d) { picked = null } }
    pickedProd?.let { d -> ProdDayDialog(model, d) { pickedProd = null } }
}

/** Правка производственного дня (макет 4.11): как в календаре, рабочий, нерабочий, региональный праздник. */
@Composable
private fun ProdDayDialog(model: AppModel, d: Date, onClose: () -> Unit) {
    val cal = model.engine.cal
    val cur = when { d in cal.regional -> 3; cal.userEdits[d] == true -> 1; cal.userEdits[d] == false -> 2; else -> 0 }
    val official = cal.officialWorkday(d)
    Dialog(onClose) {
        T(dateLong(d, model.today), 18, 700)
        Sub("По календарю: " + if (official) "рабочий день" else if (d.isWeekend) "выходной" else "праздник", size = 14)
        OptRow(C.muted, "Как в календаре", null, cur == 0) { model.editDay(d, null); onClose() }
        OptRow(C.green, "Рабочий день", null, cur == 1) { model.editDay(d, true); onClose() }
        OptRow(C.red, "Нерабочий день", null, cur == 2) { model.editDay(d, false); onClose() }
        OptRow(C.violet, "Региональный праздник", if (cur == 3) "Свой слой: меняет норму и день выплаты" else null, cur == 3) { model.markRegional(d); onClose() }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Btn2("Закрыть", onClick = onClose) }
    }
}

/** Производственный календарь (макет 4.12): откуда праздники и переносы, регион и региональные дни. */
@Composable
fun ProdCalSheet(model: AppModel, onBack: () -> Unit) {
    val cal = model.engine.cal
    val c = model.profile.calendar
    val years = cal.official.sorted()
    Sheet(onBack, gap = 12) {
        H1("Производственный календарь")
        Sub("откуда приложение знает праздники и переносы")
        Well(gap = 10) {
            years.forEach { y ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Ic("check", C.green, 20)
                    Column(Modifier.weight(1f)) {
                        T("$y", 16, 700)
                        Sub("постановление Правительства РФ · официально" + if (y == 2027) " · 2 и 3 января перенесены на 5 ноября и 31 декабря, 20 февраля (суббота) рабочий, 22 февраля выходной" else "", size = 13)
                    }
                }
                Divider()
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Ic("info", C.amber, 20)
                Column(Modifier.weight(1f)) {
                    T("${(years.maxOrNull() ?: 2026) + 1} и дальше · прогноз", 16, 700)
                    Sub("праздники по ст. 112 ТК; выпавший на выходной праздник переносится на следующий рабочий день", size = 13)
                }
            }
        }
        InfoBox { T("Прогноз помечен значком. Когда выйдет постановление на следующий год, календарь обновится вместе с приложением, без интернета и сервера. Месяцы, где прогноз поменялся, приложение покажет.", 13, color = C.soft) }
        Lbl("Регион")
        TextIn(c.region, { model.setRegion(it.take(60)) }, "например, Республика Татарстан")
        if (c.regional.isEmpty()) Sub("Региональных нерабочих дней нет. Отметьте день на вкладке «Производственный»: нажмите на число и выберите «Региональный праздник». Готового списка по регионам в приложении нет, даты вносятся вручную.", size = 13)
        c.regional.sorted().forEach { d ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Dot(C.violet)
                T(dateLong(d, model.today), 15, modifier = Modifier.weight(1f))
                Btn2("Убрать") { model.editDay(d, null) }
            }
        }
        Sub("Ваши правки производственного календаря хранятся отдельно и при обновлении не затираются.", size = 13)
    }
}

@Composable
private fun OptRow(color: Color, title: String, sub: String?, on: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp)).background(if (on) C.raised2 else Color.Transparent)
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Dot(color)
        Column(Modifier.weight(1f)) { T(title, 15, lines = 1); if (sub != null) Sub(sub, size = 12) }
        if (on) Ic("check", C.accent, 18)
    }
}

@Composable
private fun Step(label: String, onClick: () -> Unit) {
    Box(Modifier.size(40.dp).clip(CircleShape).background(C.raised2).clickable(onClick = onClick), contentAlignment = Alignment.Center) { T(label, 20, 700) }
}

/** Выбор для дня (макет WorkCalDay): обычный, больничный, без сохранения, сверхурочные; для первых трёх — на сколько дней. */
@Composable
private fun DayDialog(model: AppModel, job: Job, d: Date, onClose: () -> Unit) {
    val cal = model.engine.cal
    val sickAt = job.sick.firstOrNull { it.contains(d) }
    val unpaidAt = job.unpaid.firstOrNull { it.contains(d) }
    val otAt = job.overtime.firstOrNull { it.date == d }
    var kind by remember { mutableStateOf(when { sickAt != null -> 1; unpaidAt != null -> 2; otAt != null -> 3; else -> 0 }) }
    var count by remember { mutableStateOf(
        sickAt?.let { (it.end.epochDay - d.epochDay + 1).toInt() } ?: unpaidAt?.let { (it.end.epochDay - d.epochDay + 1).toInt() } ?: 1) }
    var hours by remember { mutableStateOf(otAt?.let { hoursText(it.minutes) } ?: "2") }
    val minutes = minutesOf(hours)?.takeIf { it in 1..1440 }
    val valid = kind != 3 || minutes != null
    val end = d.plusDays((count - 1).toLong())
    Dialog(onClose) {
        T(dateLong(d, model.today), 18, 700)
        Sub("По графику: " + if (job.schedule.scheduled(cal, d)) "рабочий день" else if (job.schedule.byCycle) "выходной по циклу" else if (d.isWeekend) "выходной" else "праздник", size = 14)
        if (job.vacations.any { it.contains(d) }) Note("Этот день в отпуске. Отпуск и отпускные меняются в «Все настройки работы».", "info")
        OptRow(C.green, "Обычный день", null, kind == 0) { kind = 0 }
        OptRow(C.red, "Больничный", if (kind == 1) "Первые 3 дня платит работодатель, дальше СФР" else null, kind == 1) { kind = 1 }
        OptRow(C.muted, "Без сохранения", if (kind == 2) "Оклад и надбавки за эти дни не начисляются" else null, kind == 2) { kind = 2 }
        // Сверхурочные только в рабочий день вне отпуска и больничного; работа в выходной — отдельная задача.
        val canOvertime = job.schedule.scheduled(cal, d) && sickAt == null && job.vacations.none { it.contains(d) }
        if (canOvertime || kind == 3) OptRow(C.accent, "Сверхурочные", if (kind == 3) "Первые 2 часа ×1,5, дальше ×2" else null, kind == 3) { kind = 3 }
        if (kind == 3) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Sub("Часов", Modifier.weight(1f), 14)
                Box(Modifier.width(96.dp)) { TextIn(hours, { hours = it.filter { c -> c.isDigit() || c == ',' || c == '.' }.take(5) }, "2", number = true) }
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) {
                    Sub("Дней", size = 14)
                    if (count > 1) Sub("${dayMonth(d)} – ${dayMonth(end)}", size = 12)
                }
                Step("−") { if (count > 1) count-- }
                T("$count", 17, 700, modifier = Modifier.width(36.dp), align = TextAlign.Center)
                Step("+") { if (count < 90) count++ }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Btn2("Отмена", onClick = onClose)
            Btn2("Готово", bg = if (valid) C.primary else C.raised2, onClick = if (!valid) null else ({
                when (kind) {
                    0 -> model.clearDays(job.id, d, end)
                    1 -> model.markDays(job.id, DayMark.SICK, d, end)
                    2 -> model.markDays(job.id, DayMark.UNPAID, d, end)
                    else -> model.setOvertime(job.id, d, minutes ?: 0)
                }
                onClose()
            }))
        }
    }
}

/**
 * Больничный: как посчитано пособие и две выплаты. Заработок за год можно ввести самому, если приложение знает не все месяцы.
 * Средний дневной = заработок за 2 года (каждый год не больше предельной базы) ÷ 730, не меньше минимума; × процент по стажу.
 */
@Composable
fun SickSheet(model: AppModel, job: Job, leave: SickLeave, onClose: () -> Unit, onWork: () -> Unit = {}) {
    val engine = remember(model.profile) { model.engine }
    val p = engine.sickPay(job, leave)
    // Удержания (алименты и другие) берутся с каждой части пособия отдельно.
    val heldE = engine.withholdOf(job, "sick:${job.id}:${leave.start}", p.employerDate)
    val heldS = if (p.sfrDays > 0) engine.withholdOf(job, "sick:${job.id}:${leave.start}:sfr", p.sfrDate) else null
    var edit by remember { mutableStateOf<Int?>(null) }
    var text by remember { mutableStateOf("") }
    Sheet(onClose) {
        H1("Больничный")
        Sub("${periodText(leave)} · ${days(leave.days)}")
        T("${money(p.net - (heldE?.total ?: 0L) - (heldS?.total ?: 0L))} ₽", 40, 800, C.green)
        Sub("на руки, " + if (p.sfrDays > 0) "две выплаты" else "одна выплата")

        val editing = edit
        if (editing != null) {
            AmountInput(text, { text = it }, label = "Заработок за $editing", focus = false)
            Btn("Сохранить", parseRub(text) != null) { model.setYearEarnings(job.id, editing, parseRub(text)); edit = null }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Btn2("Расчёт приложения", "rotate") { model.setYearEarnings(job.id, editing, null); edit = null }
                Btn2("Отмена") { edit = null }
            }
            return@Sheet
        }

        Lbl("ЗАРАБОТОК ЗА 2 ГОДА")
        CardBox(gap = 0, padV = 2, padH = 12) {
            p.years.forEachIndexed { i, y ->
                Li(56, divider = i < p.years.lastIndex, onClick = { edit = y.year; text = amountText(y.earned) }) {
                    Column(Modifier.weight(1f)) {
                        T("${y.year}", 15, 600)
                        Sub(if (y.manual) "введено вами" else "${y.months} из 12 мес. по расчётам приложения")
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        T(money(y.counted), 15, 700)
                        if (y.earned > y.limit) Sub("предел ${money(y.limit)}", size = 12)
                    }
                }
            }
        }
        val months = p.years.sumOf { if (it.manual) 12 else it.months }
        if (months < 24) Note("По расчётам приложения только $months из 24 месяцев. Если вы работали раньше, нажмите на год и введите заработок.")
        if (job.seniorityMonths == null) {
            Note("Стаж не указан, пособие считается как 60%. Укажите стаж в данных о работе, пособие может быть больше.", "info")
            Row { Btn2("Данные о работе", onClick = onWork) }
        }

        Well(gap = 6) {
            Kv(buildList {
                add("Заработок за 2 года" to money(p.years.sumOf { it.counted }))
                add("÷ 730 дней, средний дневной" to exact(p.avgDaily))
                if (p.usedMin) add("Минимум в день, МРОТ × 24 ÷ 730" to exact(p.minDaily))
                add("Пособие в день, ${fmtBp(p.pctBp)} по стажу" to exact(p.daily))
            })
            if (p.capped) Sub("Стаж меньше 6 месяцев: за день не больше МРОТ за месяц" + if (job.termsAt(leave.start).districtBp > 0) " с районным коэффициентом." else ".", size = 12)
            if (p.usedMin) Sub("Заработок меньше минимума, поэтому берётся минимум" + if (job.termsAt(leave.start).districtBp > 0) " с районным коэффициентом." else ".", size = 12)
        }

        Lbl("ВЫПЛАТЫ")
        CardBox(gap = 10) {
            PayRow("Работодатель, ${days(p.employerDays)}", p.employerDate, p.employerGross, p.employerNdfl, heldE?.total ?: 0L)
            if (p.sfrDays > 0) { Divider(); PayRow("СФР, ${days(p.sfrDays)}", p.sfrDate, p.sfrGross, p.sfrNdfl, heldS?.total ?: 0L) }
        }
        WithholdCutNote(heldE)
        WithholdCutNote(heldS)
        Sub("Работодатель платит первые 3 дня с ближайшей выплатой после закрытия больничного, СФР переводит остальное через 10 рабочих дней. Районный коэффициент и северная надбавка к пособию не добавляются.", size = 12)
    }
}

@Composable
private fun PayRow(title: String, date: Date, gross: Kop, ndfl: Kop, held: Kop = 0L) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(Modifier.weight(1f)) {
            T(title, 15, 600)
            Sub("${dayMonth(date)} · начислено ${exact(gross)}, НДФЛ ${money(ndfl)}" + if (held > 0) ", удержано ${money(held)}" else "")
        }
        T(money(gross - ndfl - held), 15, 700)
    }
}
