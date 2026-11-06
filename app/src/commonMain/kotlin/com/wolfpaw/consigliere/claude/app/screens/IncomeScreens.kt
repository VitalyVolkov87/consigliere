package com.wolfpaw.consigliere.claude.app.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wolfpaw.consigliere.claude.app.AppModel
import com.wolfpaw.consigliere.claude.app.Route
import com.wolfpaw.consigliere.claude.app.dayMonth
import com.wolfpaw.consigliere.claude.app.dayShort
import com.wolfpaw.consigliere.claude.app.full
import com.wolfpaw.consigliere.claude.app.input
import com.wolfpaw.consigliere.claude.app.my
import com.wolfpaw.consigliere.claude.app.parseMoney
import com.wolfpaw.consigliere.claude.app.parseMy
import com.wolfpaw.consigliere.claude.app.parseRate
import com.wolfpaw.consigliere.claude.app.pct
import com.wolfpaw.consigliere.claude.app.plural
import com.wolfpaw.consigliere.claude.app.quoted
import com.wolfpaw.consigliere.claude.app.rateInput
import com.wolfpaw.consigliere.claude.app.rub
import com.wolfpaw.consigliere.claude.app.title
import com.wolfpaw.consigliere.claude.app.titleLower
import com.wolfpaw.consigliere.claude.app.ui.CardBox
import com.wolfpaw.consigliere.claude.app.ui.DateField
import com.wolfpaw.consigliere.claude.app.ui.Field
import com.wolfpaw.consigliere.claude.app.ui.FormScreen
import com.wolfpaw.consigliere.claude.app.ui.Icons
import com.wolfpaw.consigliere.claude.app.ui.Line
import com.wolfpaw.consigliere.claude.app.ui.Muted
import com.wolfpaw.consigliere.claude.app.ui.NavRow
import com.wolfpaw.consigliere.claude.app.ui.Pill
import com.wolfpaw.consigliere.claude.app.ui.PrimaryButton
import com.wolfpaw.consigliere.claude.app.ui.SecondaryButton
import com.wolfpaw.consigliere.claude.app.ui.SectionLabel
import com.wolfpaw.consigliere.claude.app.ui.Segmented
import com.wolfpaw.consigliere.claude.app.ui.Separator
import com.wolfpaw.consigliere.claude.app.ui.SubHeader
import com.wolfpaw.consigliere.claude.app.ui.SwitchRow
import com.wolfpaw.consigliere.claude.app.ui.Title
import com.wolfpaw.consigliere.claude.app.ui.pal
import com.wolfpaw.consigliere.claude.core.Date
import com.wolfpaw.consigliere.claude.core.EventKind
import com.wolfpaw.consigliere.claude.core.FlowKind
import com.wolfpaw.consigliere.claude.core.Money
import com.wolfpaw.consigliere.claude.core.Overview
import com.wolfpaw.consigliere.claude.core.Recurring
import com.wolfpaw.consigliere.claude.core.YearMonth
import com.wolfpaw.consigliere.claude.core.income.Absence
import com.wolfpaw.consigliere.claude.core.income.AbsenceKind
import com.wolfpaw.consigliere.claude.core.income.Bonus
import com.wolfpaw.consigliere.claude.core.income.BonusPeriod
import com.wolfpaw.consigliere.claude.core.income.OkladStep
import com.wolfpaw.consigliere.claude.core.income.PayKind
import com.wolfpaw.consigliere.claude.core.income.Salary
import com.wolfpaw.consigliere.claude.core.income.SalaryProfile
import com.wolfpaw.consigliere.claude.core.income.WorkSchedule
import com.wolfpaw.consigliere.claude.core.store.Commands
import com.wolfpaw.consigliere.claude.core.store.Edits

/* ───────── доходы ───────── */

/** Доходы: работа (зарплата считается по окладу), выплаты по месяцам, отпуска и больничные, другие доходы, налог. */
@Composable
fun IncomesScreen(model: AppModel, o: Overview) {
    val p = o.profile
    val today = o.now.date
    val pays = o.plan.periods.flatMap { it.events }.filter { it.kind == EventKind.INCOME }.filter { it.date < today.yearMonth.plusMonths(12).first }
    val byMonth = pays.groupBy { it.date.yearMonth }
    var open by remember { mutableStateOf<YearMonth?>(null) }
    Column(Modifier.fillMaxSize()) {
        SubHeader("Доходы", onBack = { model.nav.pop() })
        LazyColumn(Modifier.weight(1f).padding(horizontal = 12.dp), contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { SectionLabel("Работа", "добавить") { model.nav.push(Route.SalaryEdit(null)) } }
            item {
                CardBox(padding = 12) {
                    if (p.salaries.isEmpty()) Muted("Зарплата по окладу считается сама: аванс и вторая часть, районный коэффициент и северные, НДФЛ по прогрессивной шкале, отпускные и больничные.")
                    p.salaries.forEachIndexed { i, s ->
                        if (i > 0) Separator()
                        val net = runCatching { Salary.typicalNet(s, p.calendar, today.yearMonth, p.tax) }.getOrDefault(Money.zero())
                        NavRow(s.name, "${s.schedule.title} · оклад ${Salary.okladAt(s, today.yearMonth).rub()} · на руки ≈ ${net.rub()} в месяц", Icons.Work) {
                            model.nav.push(Route.SalaryEdit(s.id))
                        }
                    }
                }
            }
            if (byMonth.isNotEmpty()) {
                item { SectionLabel("Поступления на год вперёд") }
                item {
                    CardBox(padding = 12) {
                        byMonth.entries.forEachIndexed { i, (ym, list) ->
                            if (i > 0) Separator()
                            Row(Modifier.fillMaxWidth().clickable { open = if (open == ym) null else ym }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(ym.title(), Modifier.weight(1f), fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurface)
                                val special = list.any { it.salary == PayKind.BONUS || it.salary == PayKind.VACATION || it.salary == PayKind.SICK }
                                if (special) Text("премия/отпускные · ", fontSize = 12.sp, color = pal.muted)
                                Text(Money(list.sumOf { it.amount.minor }).rub(), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = pal.live)
                            }
                            if (open == ym) list.forEach { e ->
                                Line("${e.date.dayShort()} · ${e.title}", e.amount.rub())
                            }
                        }
                    }
                }
            }
            item { SectionLabel("Отпуска, больничные, отгулы", "добавить") { model.nav.push(Route.AbsenceEdit(null)) } }
            item {
                CardBox(padding = 12) {
                    if (p.absences.isEmpty()) Muted("Отпуск меняет зарплату: отпускные приходят за 3 дня до него, а зарплата за месяц меньше. Добавьте даты — план пересчитается.")
                    p.absences.sortedByDescending { it.from }.forEachIndexed { i, a ->
                        if (i > 0) Separator()
                        NavRow(a.kind.title, "${a.from.dayShort()} – ${a.to.full()} · ${plural(a.to - a.from + 1, "день", "дня", "дней")}", Icons.Calendar,
                            a.factNet?.rub()) { model.nav.push(Route.AbsenceEdit(a.id)) }
                    }
                }
            }
            item { SectionLabel("Другие доходы", "добавить") { model.nav.push(Route.RecurringEdit(null, FlowKind.INCOME)) } }
            item {
                CardBox(padding = 12) {
                    val other = p.recurring.filter { it.kind == FlowKind.INCOME && (it.until == null || it.until!! >= today) }
                    if (other.isEmpty()) Muted("Подработка, аренда, пенсия, алименты. Если сумма плавает — задайте минимум и максимум.")
                    other.forEachIndexed { i, r ->
                        if (i > 0) Separator()
                        NavRow(r.name, recurringRule(r) + " · на ${p.quoted(r.account)}", null, r.effective.rub()) { model.nav.push(Route.RecurringEdit(r.id, FlowKind.INCOME)) }
                    }
                }
            }
            item { CardBox(padding = 12) { NavRow("Налог с зарплаты", if (p.tax.enabled) "${p.tax.name}: прогрессивная шкала, северные — отдельно" else "не удерживается", Icons.Bank) { model.nav.push(Route.Tax) } } }
        }
    }
}

/** «10-го каждый месяц», «15-го в мар, июн…», «с 03.2027». */
fun recurringRule(r: Recurring): String {
    val months = if (r.months.isEmpty()) "каждый месяц" else "в " + r.months.sorted().joinToString { YearMonth(2000, it).titleLower().substringBefore(' ').take(3) }
    return "${r.day}-го $months" + (r.from?.let { " с ${it.yearMonth.my()}" } ?: "") + (r.until?.let { " по ${it.yearMonth.my()}" } ?: "") +
        (r.range?.let { " · от ${it.min.rub()} до ${it.max.rub()}" } ?: "")
}

/* ───────── работа ───────── */

private class BonusDraft(var name: String, var period: BonusPeriod, var amount: String, var pct: String, var month: String, var once: String, var allowances: Boolean)

/**
 * Работа: оклад и повышения, районный и северные, график, дни выплат, премии, отпуск, индексация.
 * Внизу — выплаты на полгода вперёд по тому же расчёту, что в плане.
 */
@Composable
fun SalaryEditScreen(model: AppModel, o: Overview, id: String?) {
    val p = o.profile
    val today = o.now.date
    val stored = id?.let { i -> p.salaries.firstOrNull { it.id == i } }
    var name by remember { mutableStateOf(stored?.name ?: "Работа") }
    var account by remember { mutableStateOf(stored?.account ?: p.firstBudget().id) }
    var schedule by remember { mutableStateOf(stored?.schedule ?: WorkSchedule.FIVE_DAY) }
    var oklad by remember { mutableStateOf(stored?.oklad?.sortedBy { it.from }?.lastOrNull { it.from <= today.yearMonth }?.amount?.input() ?: "") }
    val raises = remember { mutableStateListOf<Pair<String, String>>().apply { stored?.oklad?.filter { it.from > today.yearMonth }?.forEach { add(it.from.my() to it.amount.input()) } } }
    var rk by remember { mutableStateOf(stored?.rkBp?.takeIf { it > 0 }?.let { rateInput(it) } ?: "") }
    var sn by remember { mutableStateOf(stored?.snBp?.takeIf { it > 0 }?.let { rateInput(it) } ?: "") }
    var advanceDay by remember { mutableStateOf((stored?.advanceDay ?: 25).toString()) }
    var salaryDay by remember { mutableStateOf((stored?.salaryDay ?: 10).toString()) }
    var decEarly by remember { mutableStateOf(stored?.decemberEarly ?: true) }
    var decDay by remember { mutableStateOf((stored?.decemberDay ?: 29).toString()) }
    var hourlyRate by remember { mutableStateOf(stored?.hourlyRate?.takeIf { it.minor > 0 }?.input() ?: "") }
    var shiftOn by remember { mutableStateOf((stored?.shiftOn ?: 2).toString()) }
    var shiftOff by remember { mutableStateOf((stored?.shiftOff ?: 2).toString()) }
    var shiftHours by remember { mutableStateOf(((stored?.shiftMinutes ?: 720) / 60).toString()) }
    var nightHours by remember { mutableStateOf(((stored?.nightMinutes ?: 0) / 60).toString()) }
    var cycleStart by remember { mutableStateOf(stored?.cycleStart) }
    var rotationDaily by remember { mutableStateOf(stored?.rotationDaily?.takeIf { it.minor > 0 }?.input() ?: "") }
    var vacationDays by remember { mutableStateOf((stored?.vacationDays ?: 28).toString()) }
    var avgDaily by remember { mutableStateOf(stored?.avgDaily?.input() ?: "") }
    var indexPct by remember { mutableStateOf(stored?.indexBp?.takeIf { it > 0 }?.let { rateInput(it) } ?: "") }
    var indexMonth by remember { mutableStateOf((stored?.indexMonth ?: 1).toString()) }
    val bonuses = remember { mutableStateListOf<Bonus>().apply { stored?.bonuses?.let { addAll(it) } } }
    var bonusDraft by remember { mutableStateOf<BonusDraft?>(null) }

    /** Работа из полей; null — не хватает данных. */
    fun build(): SalaryProfile? {
        val shift = schedule == WorkSchedule.SHIFT || schedule == WorkSchedule.ROTATION
        val base = parseMoney(oklad)
        val rate = parseMoney(hourlyRate)
        if (!shift && base == null) return null
        if (shift && rate == null && base == null) return null
        val month = today.yearMonth
        val past = stored?.oklad?.filter { it.from < month }.orEmpty()
        val curStep = stored?.oklad?.sortedBy { it.from }?.lastOrNull { it.from <= month }
        val nowStep = base?.let { b -> if (curStep != null && curStep.amount == b) curStep else OkladStep(month, b) }
        val future = raises.mapNotNull { (m, a) -> val ym = parseMy(m) ?: return@mapNotNull null; val v = parseMoney(a) ?: return@mapNotNull null; OkladStep(ym, v) }
        val steps = (past.filter { s -> nowStep == null || s.from < nowStep.from } + listOfNotNull(nowStep) + future.filter { it.from > month })
            .sortedBy { it.from }.distinctBy { it.from }
            .ifEmpty { listOf(OkladStep(YearMonth(2000, 1), Money.zero())) }
        return (stored ?: SalaryProfile(model.newId("job"), "", account, steps)).copy(
            name = name.trim().ifEmpty { "Работа" }, account = account, oklad = steps, schedule = schedule,
            rkBp = parseRate(rk) ?: 0, snBp = parseRate(sn) ?: 0,
            advanceDay = advanceDay.toIntOrNull()?.coerceIn(1, 31) ?: 25, salaryDay = salaryDay.toIntOrNull()?.coerceIn(1, 31) ?: 10,
            decemberEarly = decEarly, decemberDay = decDay.toIntOrNull()?.coerceIn(1, 31) ?: 29,
            hourly = shift && rate != null, hourlyRate = rate ?: Money.zero(),
            shiftOn = shiftOn.toIntOrNull()?.coerceIn(1, 60) ?: 2, shiftOff = shiftOff.toIntOrNull()?.coerceIn(0, 60) ?: 2,
            shiftMinutes = (shiftHours.toIntOrNull()?.coerceIn(1, 24) ?: 12) * 60, nightMinutes = (nightHours.toIntOrNull()?.coerceIn(0, 24) ?: 0) * 60,
            cycleStart = cycleStart, rotationDaily = parseMoney(rotationDaily) ?: Money.zero(),
            bonuses = bonuses.toList(), vacationDays = vacationDays.toIntOrNull()?.coerceIn(0, 90) ?: 28,
            avgDaily = parseMoney(avgDaily)?.takeIf { it.minor > 0 },
            indexBp = parseRate(indexPct) ?: 0, indexMonth = indexMonth.toIntOrNull()?.coerceIn(1, 12) ?: 1,
        )
    }

    val draft = build()
    FormScreen(if (stored == null) "Новая работа" else stored.name, onBack = { model.nav.pop() }, action = "Сохранить", onAction = {
        val s = draft ?: return@FormScreen model.say("Введите оклад или ставку")
        if (model.execute(Commands.EditProfile(if (stored == null) "Добавлена работа «${s.name}»" else "Работа «${s.name}» изменена") { pr ->
                pr.copy(salaries = if (stored == null) pr.salaries + s else pr.salaries.map { if (it.id == s.id) s else it })
            })) model.nav.pop()
    }) {
        Field(name, { name = it }, "Название")
        FormLabel("Зарплата на счёт")
        AccountChips(p, account, { account = it })
        FormLabel("График")
        FlowChips(WorkSchedule.entries.map { it to it.title }, schedule) { schedule = it }
        Muted(schedule.hint, size = 12)
        val shift = schedule == WorkSchedule.SHIFT || schedule == WorkSchedule.ROTATION
        if (!shift) MoneyField(oklad, { oklad = it }, "Оклад до налога", big = true)
        else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MoneyField(hourlyRate, { hourlyRate = it }, "Ставка в час", Modifier.weight(1f))
                MoneyField(oklad, { oklad = it }, "или оклад", Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IntField(shiftOn, { shiftOn = it }, "Дней работы", 1..60, Modifier.weight(1f))
                IntField(shiftOff, { shiftOff = it }, "Дней отдыха", 0..60, Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IntField(shiftHours, { shiftHours = it }, "Часов в смене", 1..24, Modifier.weight(1f))
                IntField(nightHours, { nightHours = it }, "Из них ночных", 0..24, Modifier.weight(1f))
            }
            DateField(cycleStart, { cycleStart = it }, "Первый день цикла", today, hint = "день, с которого начинается смена")
            if (schedule == WorkSchedule.ROTATION) MoneyField(rotationDaily, { rotationDaily = it }, "Надбавка за день вахты", hint = "не облагается налогом")
        }
        FormLabel("Повышения оклада")
        raises.toList().forEachIndexed { i, (m, a) ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MonthField(m, { raises[i] = it to raises[i].second }, "С месяца", Modifier.weight(1f))
                MoneyField(a, { raises[i] = raises[i].first to it }, "Новый оклад", Modifier.weight(1f))
                Icon(Icons.Trash, "Убрать", Modifier.size(32.dp).clip(CircleShape).clickable { raises.removeAt(i) }.padding(6.dp), tint = pal.muted)
            }
        }
        Pill("Добавить повышение") { raises.add(today.yearMonth.plusMonths(1).my() to "") }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            RateField(rk, { rk = it }, "Районный коэф., %", Modifier.weight(1f), hint = "1,5 → 50")
            RateField(sn, { sn = it }, "Северные, %", Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            IntField(advanceDay, { advanceDay = it }, "Аванс, число", 1..31, Modifier.weight(1f), hint = "за 1–15 число")
            IntField(salaryDay, { salaryDay = it }, "Зарплата, число", 1..31, Modifier.weight(1f), hint = "следующего месяца")
        }
        SwitchRow("Декабрьская зарплата до Нового года", "часто её платят в конце декабря", decEarly) { decEarly = it }
        if (decEarly) IntField(decDay, { decDay = it }, "Число в декабре", 1..31)
        Separator()
        Title("Премии")
        bonuses.toList().forEachIndexed { i, b ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(b.name, fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurface)
                    Muted(
                        (if (b.pctBp > 0) "${pct(b.pctBp)}% оклада" else b.amount.rub()) + " · " +
                            (if (b.period == BonusPeriod.ONCE) "за ${b.once?.titleLower() ?: ""}" else b.period.title +
                                if (b.period == BonusPeriod.YEARLY) " (${YearMonth(2000, b.month).titleLower().substringBefore(' ')})" else ""),
                        size = 12,
                    )
                }
                Icon(Icons.Trash, "Убрать", Modifier.size(32.dp).clip(CircleShape).clickable { bonuses.removeAt(i) }.padding(6.dp), tint = pal.muted)
            }
        }
        val bd = bonusDraft
        if (bd == null) Pill("Добавить премию") { bonusDraft = BonusDraft("Премия", BonusPeriod.QUARTERLY, "", "", "12", today.yearMonth.my(), true) }
        else BonusEditor(bd, onDone = { b -> if (b != null) bonuses.add(b.copy(id = model.newId("b"))); bonusDraft = null })
        Separator()
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            IntField(vacationDays, { vacationDays = it }, "Дней отпуска в год", 0..90, Modifier.weight(1f))
            MoneyField(avgDaily, { avgDaily = it }, "Средний дневной", Modifier.weight(1f), hint = "пусто — по зарплате")
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            RateField(indexPct, { indexPct = it }, "Индексация в год", Modifier.weight(1f))
            IntField(indexMonth, { indexMonth = it }, "в месяце (1–12)", 1..12, Modifier.weight(1f))
        }
        if (draft != null) SalaryPreview(o, draft)
        if (stored != null) SecondaryButton("Удалить работу", Modifier.fillMaxWidth(), Icons.Trash, pal.overspend) {
            if (model.execute(Commands.EditProfile("Работа «${stored.name}» удалена") { pr ->
                    pr.copy(salaries = pr.salaries.filter { it.id != stored.id }, absences = pr.absences.filter { it.profileId != stored.id })
                })) model.nav.pop()
        }
    }
}

@Composable
private fun BonusEditor(d: BonusDraft, onDone: (Bonus?) -> Unit) {
    var name by remember { mutableStateOf(d.name) }
    var period by remember { mutableStateOf(d.period) }
    var byPct by remember { mutableStateOf(false) }
    var amount by remember { mutableStateOf(d.amount) }
    var pctText by remember { mutableStateOf(d.pct) }
    var month by remember { mutableStateOf(d.month) }
    var once by remember { mutableStateOf(d.once) }
    var allowances by remember { mutableStateOf(d.allowances) }
    CardBox(padding = 12, bg = MaterialTheme.colorScheme.surfaceVariant) {
        Field(name, { name = it }, "Название")
        FlowChips(BonusPeriod.entries.map { it to it.title }, period) { period = it }
        Segmented(listOf("Сумма", "% оклада"), if (byPct) 1 else 0, { byPct = it == 1 }, compact = true)
        if (!byPct) MoneyField(amount, { amount = it }, "До налога") else RateField(pctText, { pctText = it }, "Процент оклада")
        if (period == BonusPeriod.YEARLY) IntField(month, { month = it }, "Месяц начисления (1–12)", 1..12)
        if (period == BonusPeriod.ONCE) MonthField(once, { once = it }, "За какой месяц")
        SwitchRow("Начислять районный и северные", null, allowances) { allowances = it }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill("Отмена", pal.muted) { onDone(null) }
            Pill("Добавить", filled = true) {
                val a = if (!byPct) parseMoney(amount) else null
                val pc = if (byPct) parseRate(pctText) else null
                if (a == null && pc == null) return@Pill
                onDone(
                    Bonus("", name.trim().ifEmpty { "Премия" }, period, a ?: Money.zero(), pc ?: 0, month.toIntOrNull()?.coerceIn(1, 12) ?: 12,
                        if (period == BonusPeriod.ONCE) parseMy(once) else null, allowances),
                )
            }
        }
    }
}

/** Выплаты на полгода вперёд по черновику — тот же расчёт, что в плане. */
@Composable
private fun SalaryPreview(o: Overview, s: SalaryProfile) {
    val p = o.profile
    val today = o.now.date
    val (months, pays) = remember(s, p.absences, p.tax) {
        runCatching { Salary.calc(s, p.absences, p.calendar, today.yearMonth, today.yearMonth.plusMonths(5), p.salaries.size <= 1, p.tax) }
            .getOrDefault(emptyList<com.wolfpaw.consigliere.claude.core.income.SalaryMonth>() to emptyList())
    }
    val now = months.firstOrNull { it.month == today.yearMonth }
    CardBox(padding = 12, bg = pal.nowBg) {
        Title("Выплаты по расчёту")
        if (now != null) {
            Muted("${today.yearMonth.title()}: норма ${plural(now.normDays, "день", "дня", "дней")}, отработано ${now.worked}", size = 12)
            Line("Начислено", now.earned.rub())
            Line("Налог (${pct(now.taxRateBp)}%)", now.tax.rub())
            Line("Аванс ${now.advanceDate.dayShort()}", now.advance.rub(), valueColor = pal.live)
            Line("Зарплата ${now.restDate.dayShort()}", now.rest.rub(), valueColor = pal.live)
            Separator()
        }
        pays.filter { it.date >= today }.take(10).forEach { pay -> Line("${pay.date.dayShort()} · ${pay.title}", pay.amount.rub()) }
        if (pays.isEmpty()) Muted("Введите оклад — здесь появятся выплаты.")
    }
}

/* ───────── отпуск, больничный ───────── */

@Composable
fun AbsenceEditScreen(model: AppModel, o: Overview, id: String?) {
    val p = o.profile
    val today = o.now.date
    val stored = id?.let { i -> p.absences.firstOrNull { it.id == i } }
    var kind by remember { mutableStateOf(stored?.kind ?: AbsenceKind.VACATION) }
    var from by remember { mutableStateOf(stored?.from) }
    var to by remember { mutableStateOf(stored?.to) }
    var job by remember { mutableStateOf(stored?.profileId?.takeIf { it.isNotEmpty() } ?: p.salaries.firstOrNull()?.id ?: "") }
    var factNet by remember { mutableStateOf(stored?.factNet?.input() ?: "") }
    var factDate by remember { mutableStateOf(stored?.factDate) }
    val profile = p.salaries.firstOrNull { it.id == job }
    val f = from
    val t = to
    val preview = if (profile != null && f != null && t != null && t >= f && (kind == AbsenceKind.VACATION || kind == AbsenceKind.SICK)) {
        val e = Absence("preview", kind, f, t, profileId = profile.id)
        runCatching {
            if (kind == AbsenceKind.VACATION) Salary.leavePay(profile, e, p.calendar, absences = p.absences) else Salary.sick(profile, e, p.absences, p.calendar)
        }.getOrNull()
    } else null
    FormScreen(if (stored == null) "Отпуск или больничный" else stored.kind.title, onBack = { model.nav.pop() }, action = "Сохранить", onAction = {
        val a = from ?: return@FormScreen model.say("Укажите начало")
        val b = to ?: return@FormScreen model.say("Укажите конец")
        if (b < a) return@FormScreen model.say("Конец раньше начала")
        val absence = Absence(stored?.id ?: model.newId("abs"), kind, a, b, parseMoney(factNet)?.takeIf { it.minor > 0 }, factDate, job)
        if (model.execute(Commands.EditProfile("${kind.title} ${a.dayShort()} – ${b.dayShort()}") { pr ->
                pr.copy(absences = if (stored == null) pr.absences + absence else pr.absences.map { if (it.id == absence.id) absence else it })
            })) model.nav.pop()
    }) {
        FlowChips(AbsenceKind.entries.map { it to it.title }, kind) { kind = it }
        if (p.salaries.size > 1) {
            FormLabel("Работа")
            FlowChips(p.salaries.map { it.id to it.name }, job) { job = it }
        }
        DateField(from, { from = it }, "С", today)
        DateField(to, { to = it }, "По (включительно)", today)
        if (preview != null) CardBox(padding = 12, bg = pal.nowBg) {
            Line(if (kind == AbsenceKind.VACATION) "Отпускные на руки" else "Больничный на руки", preview.net.rub(), valueColor = pal.live, bold = true)
            Line("Оплачено дней", preview.paidDays.toString())
            Line("Придут", preview.payDate.full())
            Muted(if (kind == AbsenceKind.VACATION) "По среднему дневному за ${profile?.avgMonths ?: 12} мес.; зарплата за месяц будет меньше на дни отпуска." else "По среднему за 2 года; первые 3 дня — работодатель, дальше — Соцфонд.", size = 12)
        }
        if (kind == AbsenceKind.DAYOFF || kind == AbsenceKind.UNPAID) Muted(if (kind == AbsenceKind.UNPAID) "Дни за свой счёт не оплачиваются: зарплата месяца станет меньше." else "Отгул оплачивается как обычный день.", size = 12)
        Separator()
        Title("Деньги уже пришли")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MoneyField(factNet, { factNet = it }, "Сколько", Modifier.weight(1f))
            DateField(factDate, { factDate = it }, "Когда", today, Modifier.weight(1f))
        }
        Muted("Если указать — в плане будет точная сумма вместо расчёта.", size = 12)
        if (stored != null) SecondaryButton("Удалить", Modifier.fillMaxWidth(), Icons.Trash, pal.overspend) {
            if (model.execute(Commands.EditProfile("Удалено: ${stored.kind.title.lowercase()}") { pr -> pr.copy(absences = pr.absences.filter { it.id != stored.id }) })) model.nav.pop()
        }
    }
}

/* ───────── регулярные операции ───────── */

/** Регулярный доход, платёж или перевод. Новые условия — с сегодняшнего дня, прошлое не меняется. */
@Composable
fun RecurringEditScreen(model: AppModel, o: Overview, id: String?, kind: FlowKind) {
    val budget = model.document.active ?: return
    val p = o.profile
    val today = o.now.date
    val stored = id?.let { i -> budget.profile.recurring.firstOrNull { it.id == i } }
    val k = stored?.kind ?: kind
    var name by remember { mutableStateOf(stored?.name ?: "") }
    val amount = remember { AmountState(stored) }
    val w = remember { WhenState(today).also { s -> stored?.let { s.load(it) } } }
    var account by remember { mutableStateOf(stored?.account ?: p.firstBudget().id) }
    var to by remember { mutableStateOf(stored?.toAccount) }
    val title = when (k) {
        FlowKind.INCOME -> "Регулярный доход"
        FlowKind.BILL -> "Обязательный платёж"
        FlowKind.SAVING -> "Регулярно в накопления"
        FlowKind.TRANSFER -> "Регулярный перевод"
    }
    FormScreen(if (stored == null) title else stored.name, onBack = { model.nav.pop() }, subtitle = if (stored == null) null else title, action = "Сохранить", onAction = {
        val a = amount.stored() ?: return@FormScreen model.say("Введите сумму")
        val d = w.dayValue() ?: return@FormScreen model.say("Число месяца — от 1 до 31")
        if (!w.valid()) return@FormScreen model.say("Проверьте месяцы")
        if ((k == FlowKind.SAVING || k == FlowKind.TRANSFER) && to == null) return@FormScreen model.say("Выберите, куда переводить")
        try {
            val kindNow = if (k == FlowKind.SAVING || k == FlowKind.TRANSFER) (if (p.isBudget(account) && !p.isBudget(to)) FlowKind.SAVING else FlowKind.TRANSFER) else k
            val r = Recurring(stored?.id ?: model.newId("r"), name.trim().ifEmpty { title }, kindNow, a, d, account, w.months(), w.fromDate(), w.untilDate(),
                toAccount = if (kindNow == FlowKind.SAVING || kindNow == FlowKind.TRANSFER) to else null, range = amount.range())
            if (model.execute(Edits.saveRecurring(budget, stored, r, today, model.newId("r")))) model.nav.pop()
        } catch (e: IllegalArgumentException) {
            model.say(e.message ?: "Проверьте поля")
        }
    }) {
        Field(name, { name = it }, "Название")
        AmountBlock(amount)
        WhenBlock(true, w, today)
        FormLabel(if (k == FlowKind.INCOME) "На счёт" else "Со счёта")
        AccountChips(p, account, { account = it })
        if (k == FlowKind.SAVING || k == FlowKind.TRANSFER) {
            FormLabel("Куда")
            AccountChips(p, to, { to = it }, exclude = account)
        }
        if (stored != null) {
            Muted("Изменения действуют с сегодняшнего дня: прошлые операции остаются как были.", size = 12)
            SecondaryButton("Удалить", Modifier.fillMaxWidth(), Icons.Trash, pal.overspend) {
                if (model.execute(Edits.removeRecurring(budget, stored, today))) model.nav.pop()
            }
        }
    }
}

/** Обязательные платежи и регулярные переводы. */
@Composable
fun BillsScreen(model: AppModel, o: Overview) {
    val p = o.profile
    val today = o.now.date
    val active = p.recurring.filter { it.until == null || it.until!! >= today }
    val bills = active.filter { it.kind == FlowKind.BILL }
    val moves = active.filter { it.kind == FlowKind.SAVING || it.kind == FlowKind.TRANSFER }
    val monthly = Money(bills.filter { it.months.isEmpty() }.sumOf { it.effective.minor } + bills.filter { it.months.isNotEmpty() }.sumOf { it.effective.minor * it.months.size / 12 })
    Column(Modifier.fillMaxSize()) {
        SubHeader("Обязательные платежи", "≈ ${monthly.rub()} в месяц в среднем", onBack = { model.nav.pop() })
        LazyColumn(Modifier.weight(1f).padding(horizontal = 12.dp), contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { SectionLabel("Платежи", "добавить") { model.nav.push(Route.RecurringEdit(null, FlowKind.BILL)) } }
            item {
                CardBox(padding = 12) {
                    if (bills.isEmpty()) Muted("Связь, коммунальные, аренда, страховка, подписки. Кредиты — во вкладке «Долги».")
                    bills.sortedBy { it.day }.forEachIndexed { i, r ->
                        if (i > 0) Separator()
                        NavRow(r.name, recurringRule(r) + " · с ${p.quoted(r.account)}", null, r.effective.rub()) { model.nav.push(Route.RecurringEdit(r.id, FlowKind.BILL)) }
                    }
                }
            }
            item { SectionLabel("Регулярные переводы", "добавить") { model.nav.push(Route.RecurringEdit(null, FlowKind.TRANSFER)) } }
            item {
                CardBox(padding = 12) {
                    if (moves.isEmpty()) Muted("Например, каждый месяц на вклад или на карту для трат.")
                    moves.forEachIndexed { i, r ->
                        if (i > 0) Separator()
                        NavRow(r.name, recurringRule(r) + " · ${p.quoted(r.account)} → ${p.quoted(r.toAccount)}", null, r.effective.rub()) {
                            model.nav.push(Route.RecurringEdit(r.id, r.kind))
                        }
                    }
                }
            }
        }
    }
}
