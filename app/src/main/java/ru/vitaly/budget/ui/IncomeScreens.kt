@file:OptIn(ExperimentalLayoutApi::class)

package ru.vitaly.budget.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.vitaly.budget.data.*
import ru.vitaly.budget.engine.Result
import ru.vitaly.budget.engine.Salary
import ru.vitaly.budget.engine.WorkCal
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import kotlin.math.roundToLong

private val evNames = EventKind.entries.map { it.title }

@Composable
fun IncomeScreen(vm: AppVM, s: AppState, r: Result) {
    val cal = WorkCal(s.holidays, s.workSaturdays)
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp), contentPadding = PaddingValues(bottom = 40.dp)) {
        item { Section("Ближайшие поступления") }
        item {
            Card {
                val next = r.payments.filter { !it.date.isBefore(r.today) }.take(6)
                if (next.isEmpty()) Muted("нет — добавь зарплату или другой доход ниже")
                next.forEach { p ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(d(p.date), fontWeight = FontWeight.SemiBold, modifier = Modifier.width(52.dp))
                        Text("${p.emoji} ${p.title}", modifier = Modifier.weight(1f))
                        Text("+" + money(p.amount), fontWeight = FontWeight.Bold, color = C.live)
                    }
                }
                Muted("Если пришло не столько — впиши факт в карточке периода (План → период).")
            }
        }
        item { Section("Зарплата", "+ работа", onRight = { vm.go(Route.SalaryR(null)) }) }
        item {
            Card {
                if (s.salaries.isEmpty()) Muted("Расчёт по окладу с районным и северной, НДФЛ, отпусками. Нажми «+ работа».")
                s.salaries.forEach { p ->
                    val ym = YearMonth.from(r.today)
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(p.name, fontWeight = FontWeight.SemiBold)
                            Muted("оклад ${money(Salary.okladAt(p, ym))} · +${pct(p.rkPct + p.snPct)}% надбавки · аванс ${p.advanceDay}-го, остаток ${p.salaryDay}-го" + (s.acc(p.accountId)?.let { " · на ${it.name}" } ?: ""))
                        }
                        Pill("›", C.acc) { vm.go(Route.SalaryR(p.id)) }
                    }
                }
            }
        }
        item { Section("Отпуска, отгулы, за свой счёт") }
        item { PrimaryButton("📅 Рабочий календарь: праздники, отпуска, отгулы") { vm.go(Route.WorkCalendar) } }
        item {
            var yr by androidx.compose.runtime.saveable.rememberSaveable { mutableIntStateOf(r.today.year) }
            Card(Modifier.swipe({ yr-- }, { yr++ })) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("‹", fontSize = 22.sp, modifier = Modifier.clickable { yr-- }.padding(horizontal = 10.dp))
                    Text("$yr", Modifier.weight(1f), fontWeight = FontWeight.Bold, fontSize = 17.sp, textAlign = TextAlign.Center)
                    Text("›", fontSize = 22.sp, modifier = Modifier.clickable { yr++ }.padding(horizontal = 10.dp))
                }
                val evs = s.events.filter { runCatching { LocalDate.parse(it.from).year == yr || LocalDate.parse(it.to).year == yr }.getOrDefault(false) }.sortedBy { it.from }
                s.salaries.firstOrNull()?.let { prof ->
                    val used = evs.filter { it.kind == EventKind.VACATION && LocalDate.parse(it.from).year == yr }.sumOf { Salary.vacation(prof, it, cal, events = s.events).paidDays }
                    Row(Modifier.fillMaxWidth().clickable { vm.go(Route.SalaryR(prof.id)) }.padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Muted("отпуск: запланировано $used из ${prof.vacationDays} дней", Modifier.weight(1f), color = if (used > prof.vacationDays) C.pay else null)
                        Text("изменить ›", fontSize = 12.sp, color = C.acc)
                    }
                }
                if (evs.isEmpty()) Muted("В $yr году нет отпусков и отгулов. Отпуск оплачивается отпускными (за 3 дня до начала), отгул и за свой счёт уменьшают зарплату.")
                evs.forEach { e ->
                    val f = runCatching { LocalDate.parse(e.from) }.getOrNull() ?: return@forEach
                    val t = runCatching { LocalDate.parse(e.to) }.getOrNull() ?: return@forEach
                    val prof = s.salaries.firstOrNull { it.id == e.profileId } ?: s.salaries.firstOrNull()
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("${evNames[e.kind.ordinal]} · ${d(f)}–${d(t)}", fontWeight = FontWeight.SemiBold)
                            val days = ChronoUnit.DAYS.between(f, t).toInt() + 1
                            Muted(if ((e.kind == EventKind.VACATION || e.kind == EventKind.SICK) && prof != null) Salary.vacation(prof, e, cal, events = s.events).let { v ->
                                "$days ${dayWord(days)} · ${if (e.kind == EventKind.SICK) "больничный" else "отпускные"} ${money(v.net)} ₽ ${if (e.factNet != null) "пришли" else "придут"} ${d(v.payDate)}" }
                            else "$days ${dayWord(days)} · без оплаты")
                        }
                        Pill("›", C.acc) { vm.go(Route.EventR(e.id)) }
                    }
                }
            }
        }
        val morts = s.loans.filter { it.kind == LoanKind.MORTGAGE }
        if (morts.isNotEmpty()) {
            item { Section("Налоговый вычет по ипотеке") }
            item {
                Card {
                    Muted("Можно вернуть 13% от уплаченных процентов по ипотеке (с процентов до 3 млн ₽ — до 390 000 ₽ за всё время) и 13% от стоимости жилья (до 260 000 ₽). За год — не больше НДФЛ, удержанного с зарплаты. Деньги приходят после подачи 3-НДФЛ в следующем году, обычно через 1–3 месяца.")
                    val y = r.today.year
                    var capLeft = 390_000L
                    for (yy in (y - 1)..(y + 5)) {
                        val interest = morts.sumOf { l -> r.sim.tracks.firstOrNull { it.loan.id == l.id }?.months?.withIndex()?.filter { (i, _) -> r.start.plusMonths(i.toLong()).year == yy }?.sumOf { it.value.interest } ?: 0.0 }
                        if (interest < 1 || capLeft <= 0) continue
                        val ms = r.months.filter { it.ym.year == yy }
                        val ndfl = if (ms.size == 12) (ms.sumOf { it.income } / 0.87 * 0.13).roundToLong() else Long.MAX_VALUE
                        val ded = minOf((minOf(interest, 3_000_000.0) * 0.13).roundToLong(), capLeft, ndfl)
                        capLeft -= ded
                        val name = "Вычет по ипотеке за $yy"
                        val added = s.otherIncomes.firstOrNull { it.name == name }
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                            Column(Modifier.weight(1f)) {
                                Text("За $yy год ≈ ${money(ded)} ₽", fontWeight = FontWeight.SemiBold)
                                Muted("проценты ${money(interest.roundToLong())} ₽ × 13%" + (if (ded == ndfl) " · ограничено НДФЛ за год" else "") +
                                    (if (r.start.year == yy && r.start.monthValue > 1) " · с ${monthName(r.start).lowercase()}, раньше — по справке банка" else ""))
                            }
                            if (added != null) Pill("✓ ${added.date?.let { runCatching { LocalDate.parse(it) }.getOrNull() }?.let { "%02d.%02d.%d".format(it.dayOfMonth, it.monthValue, it.year) } ?: "в плане"}", C.live) { vm.go(Route.OtherIncomeR(added.id)) }
                            else Pill("запланировать", C.acc) {
                                vm.update { st -> st.copy(otherIncomes = st.otherIncomes + OtherIncome(newId(), name, "🧾", ded, date = "${yy + 1}-05-15", accountId = st.salaries.firstOrNull()?.accountId ?: "")) }
                            }
                        }
                    }
                    Muted("Запланированный вычет придёт как разовый доход 15 мая следующего года. Нажмите на него, чтобы поправить дату, сумму или счёт. Эти деньги удобно направить в досрочку.", Modifier.padding(top = 8.dp))
                }
            }
        }
        item { Section("Другие доходы", "+ доход", onRight = { vm.go(Route.OtherIncomeR(null)) }) }
        item {
            Card {
                if (s.otherIncomes.isEmpty()) Muted("Вторая работа, подработка, аренда, валютная зарплата, премия, налоговый вычет…")
                s.otherIncomes.forEach { o ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("${o.emoji} ${o.name}", fontWeight = FontWeight.SemiBold)
                            Muted((if (o.date != null) "разово ${fmtDmy(o.date)}" else "каждый месяц ${o.day}-го") +
                                if (o.currency != "RUB") " · ≈ ${money((o.amount * s.rate(o.currency)).roundToLong())} ₽" else "")
                        }
                        Text(money(o.amount) + " " + Rates.sign(o.currency), fontWeight = FontWeight.Bold)
                        Spacer(Modifier.width(6.dp)); Pill("›", C.acc) { vm.go(Route.OtherIncomeR(o.id)) }
                    }
                }
            }
        }
        item { Section("По месяцам") }
        val byMonth = r.payments.groupBy { YearMonth.from(it.date) }.toSortedMap().filterKeys { !it.isBefore(YearMonth.from(r.today)) }.entries.take(12)
        byMonth.forEach { (ym, ps) ->
            item {
                Card {
                    Row { Text(monthName(ym), fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f)); Text(rub(ps.sumOf { it.amount }), fontWeight = FontWeight.Bold) }
                    ps.forEach { p -> KV("${d(p.date)} ${p.emoji} ${p.title}", money(p.amount)) }
                }
            }
        }
    }
}

@Composable
fun SalaryEditScreen(vm: AppVM, s: AppState, r: Result, id: String?) {
    val orig = s.salaries.firstOrNull { it.id == id }
    val today = r.today
    var p by remember { mutableStateOf(orig ?: SalaryProfile(newId(), "Работа", listOf(OkladStep(YearMonth.from(today).toString(), 0)),
        accountId = s.accounts.firstOrNull { it.inBudget }?.id ?: "")) }
    var year by remember { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
        Card {
            FieldRow("Название") { TextFieldY(p.name, { p = p.copy(name = it) }, Modifier.width(200.dp)) }
            Text("Приходит на карту", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp, bottom = 4.dp))
            AccountChips(s, p.accountId) { p = p.copy(accountId = it) }
            if (p.accountId.isEmpty()) Muted("выбери карту — иначе остаток на ней не будет пересчитываться", color = C.pay)
            Text("Валюта", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp, bottom = 4.dp))
            CurrencyChips(vm, s, p.currency) { p = p.copy(currency = it) }
        }
        Card {
            Text("Режим работы", fontWeight = FontWeight.Bold)
            FlowRow(Modifier.padding(top = 4.dp)) { ScheduleKind.entries.forEach { k -> ChipSel(k.title, p.schedule == k) {
                p = p.copy(schedule = k, shiftOn = if (k == ScheduleKind.ROTATION && p.shiftOn < 7) 15 else if (k == ScheduleKind.SHIFT && p.shiftOn > 6) 2 else p.shiftOn,
                    shiftOff = if (k == ScheduleKind.ROTATION && p.shiftOff < 7) 15 else if (k == ScheduleKind.SHIFT && p.shiftOff > 6) 2 else p.shiftOff,
                    shiftHours = if (k == ScheduleKind.ROTATION && p.shiftHours > 11) 11.0 else p.shiftHours) } } }
            Muted(p.schedule.hint)
            if (p.schedule == ScheduleKind.SHIFT || p.schedule == ScheduleKind.ROTATION) {
                FieldRow(if (p.schedule == ScheduleKind.ROTATION) "Дней на вахте" else "Рабочих смен подряд") { IntField(p.shiftOn, { p = p.copy(shiftOn = it.coerceIn(1, 90)) }) }
                FieldRow(if (p.schedule == ScheduleKind.ROTATION) "Дней междувахтового отдыха" else "Выходных подряд") { IntField(p.shiftOff, { p = p.copy(shiftOff = it.coerceIn(0, 90)) }) }
                FieldRow("Часов в смене") { NumField(p.shiftHours, { p = p.copy(shiftHours = it) }, 70.dp) }
                FieldRow("из них ночных (22:00–6:00)") { NumField(p.nightHours, { p = p.copy(nightHours = it) }, 70.dp) }
                FieldRow("Доплата за ночные, %") { NumField(p.nightPct, { p = p.copy(nightPct = it) }, 70.dp) }
                var cs by remember { mutableStateOf(fmtDmy(p.cycleStart)) }
                FieldRow("Первый день цикла (дд.мм.гггг)") { DateText(cs, { t -> cs = t; parseDmy(t)?.let { p = p.copy(cycleStart = it.toString()) } }, Modifier.width(144.dp), "дд.мм.гггг", TextAlign.Center) }
                if (p.schedule == ScheduleKind.ROTATION) FieldRow("Надбавка за день вахты, ₽") { MoneyField(p.rotationDaily, { p = p.copy(rotationDaily = it ?: 0) }) }
                Muted("Работа в праздник оплачивается вдвое. При окладе час стоит оклад ÷ норма часов месяца (пятидневка, 40 ч в неделю).")
            }
            Spacer(Modifier.height(6.dp))
            Segmented(listOf("Оклад в месяц", "Ставка в час"), if (p.hourly) 1 else 0) { p = p.copy(hourly = it == 1) }
            if (p.hourly) FieldRow("Ставка в час, до налога") { NumField(p.hourlyRate, { p = p.copy(hourlyRate = it) }, 100.dp) }
        }
        Card {
            Text(if (p.hourly) "Оклад — не используется при оплате по часам" else "Оклад (до вычета налога)", fontWeight = FontWeight.Bold)
            p.oklad.forEachIndexed { i, st ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 3.dp)) {
                    Muted("с ", Modifier.padding(end = 4.dp))
                    var mt by remember(i, p.oklad.size) { mutableStateOf(fmtMy(st.from)) }
                    DateText(mt, { t -> mt = t; parseMy(t)?.let { ym -> p = p.copy(oklad = p.oklad.mapIndexed { j, x -> if (j == i) x.copy(from = ym.toString()) else x }) } },
                        Modifier.width(110.dp), "мм.гггг", TextAlign.Center, month = true)
                    Spacer(Modifier.weight(1f))
                    MoneyField(st.amount, { v -> p = p.copy(oklad = p.oklad.mapIndexed { j, x -> if (j == i) x.copy(amount = v ?: 0) else x }) }, width = 120.dp)
                    if (p.oklad.size > 1) { Spacer(Modifier.width(6.dp)); Pill("✕", C.res) { p = p.copy(oklad = p.oklad.filterIndexed { j, _ -> j != i }) } }
                }
            }
            Pill("+ повышение оклада с месяца", C.acc) { p = p.copy(oklad = p.oklad + OkladStep(YearMonth.from(today).plusMonths(1).toString(), p.oklad.lastOrNull()?.amount ?: 0)) }
            FieldRow("Индексация в год, %") { NumField(p.indexPct, { p = p.copy(indexPct = it) }, 70.dp) }
            if (p.indexPct != 0.0) {
                Muted("Месяц индексации", Modifier.padding(top = 4.dp, bottom = 4.dp))
                FlowRow { (1..12).forEach { mo -> ChipSel(java.time.Month.of(mo).getDisplayName(java.time.format.TextStyle.SHORT_STANDALONE, java.util.Locale("ru")), p.indexMonth == mo) { p = p.copy(indexMonth = mo) } } }
                Muted("Каждый год в этом месяце оклад${if (p.hourly) " и ставка" else ""} растут на ${pct(p.indexPct)}% — начиная со следующего такого месяца после последнего повышения.")
            }
            Spacer(Modifier.height(8.dp))
            var adv by remember { mutableStateOf(p.rkPct + p.snPct > 0) }
            Row(Modifier.fillMaxWidth().clickable { adv = !adv }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Дополнительно: районный коэффициент и северные надбавки", Modifier.weight(1f), fontSize = 14.sp, color = C.acc)
                Text(if (adv) "▲" else "▼", color = C.acc)
            }
            if (adv) {
                FieldRow("Районный коэффициент, %") { NumField(p.rkPct, { p = p.copy(rkPct = it) }) }
                FieldRow("Северная надбавка, %") { NumField(p.snPct, { p = p.copy(snPct = it) }) }
                Muted("Для Крайнего Севера и приравненных местностей. Например, районный 1,5 — это 50%.")
            }
        }
        Card {
            Text("Когда платят", fontWeight = FontWeight.Bold)
            FieldRow("Аванс (за 1–15 число месяца), число") { IntField(p.advanceDay, { p = p.copy(advanceDay = it.coerceIn(1, 31)) }) }
            FieldRow("Зарплата за месяц — в следующем месяце, число") { IntField(p.salaryDay, { p = p.copy(salaryDay = it.coerceIn(1, 31)) }) }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                Column(Modifier.weight(1f)) { Text("Зарплату за декабрь платят до Нового года"); Muted("частая практика; иначе — в январе в обычный день") }
                androidx.compose.material3.Switch(p.decemberEarly, { p = p.copy(decemberEarly = it) })
            }
            if (p.decemberEarly) FieldRow("в декабре, число") { IntField(p.decemberDay, { p = p.copy(decemberDay = it.coerceIn(1, 31)) }) }
            Muted("Выходной или праздник — выплата в предыдущий рабочий день.")
        }
        Card { BonusEditor(p.bonuses, p.rkPct + p.snPct > 0) { p = p.copy(bonuses = it) } }
        Card {
            Text("Отпуск и отпускные", fontWeight = FontWeight.Bold)
            FieldRow("Оплачиваемых дней отпуска в год") { IntField(p.vacationDays, { p = p.copy(vacationDays = it.coerceIn(0, 120)) }) }
            Muted("Обычно 28; на Крайнем Севере +24, в местностях, приравненных к нему, +16 (ХМАО — 28 + 16 = 44), плюс дополнительные дни по договору.")
            FieldRow("Средний за, месяцев") { IntField(p.avgMonths, { p = p.copy(avgMonths = it.coerceIn(1, 36)) }) }
            val calX = WorkCal(s.holidays, s.workSaturdays)
            val auto = remember(p) { Salary.avgDailyVacation(p.copy(avgDaily = 0.0), s.events, calX, Engine0.today(s)) }
            Muted("По ТК — 12 месяцев; бывает другой период, если так записано в коллективном договоре. Сейчас средний дневной ≈ ${money(Math.round(auto))} ₽ (заработок за ${p.avgMonths} мес. ÷ 29,3 дня в месяце).")
            FieldRow("Средний дневной вручную") { NumField(p.avgDaily, { p = p.copy(avgDaily = it) }, 110.dp) }
            Muted("Оставь 0 — посчитается по зарплате. Впиши, если знаешь точно: в расчётном листке за отпуск — отпускные до налога ÷ оплаченные дни.")
        }
        Card {
            Text("Больничные", fontWeight = FontWeight.Bold)
            FieldRow("Средний за, месяцев") { IntField(p.sickMonths, { p = p.copy(sickMonths = it.coerceIn(1, 36)) }) }
            FieldRow("Оплата, % (по стажу)") { IntField(p.sickPct, { p = p.copy(sickPct = it.coerceIn(0, 100)) }) }
            FieldRow("Максимум в день, ₽") { MoneyField(p.sickMaxDaily, { p = p.copy(sickMaxDaily = it ?: 0) }, width = 110.dp) }
            Muted("По закону — средний за 2 года (24 мес.), стаж до 5 лет — 60%, 5–8 лет — 80%, от 8 лет — 100%. Максимум зависит от предельной базы взносов за эти годы — поменяй, если изменится. Больничный добавляется в календаре.")
        }
        Card(onClick = { vm.go(Route.Taxes) }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Налог: ${if (s.tax.enabled) s.tax.name else "не удерживается"}", fontWeight = FontWeight.Bold)
                    Muted(if (s.tax.enabled) s.tax.main.joinToString(" → ") { "${pct(it.ratePct)}%" } + " · общие настройки для всех доходов" else "включить в настройках")
                }
                Text("›")
            }
        }
        val cal = WorkCal(s.holidays, s.workSaturdays)
        val y0 = today.year + year
        Section("Поступления по месяцам")
        Segmented(listOf("${today.year}", "${today.year + 1}"), year) { year = it }
        Card {
            val (_, pays) = Salary.calc(p, s.events, cal, YearMonth.of(y0, 1), YearMonth.of(y0, 12), s.salaries.size <= 1, s.tax)
            val byM = pays.filter { it.date.year == y0 }.groupBy { YearMonth.from(it.date) }.toSortedMap()
            byM.forEach { (ym, ps) ->
                Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(monthName(ym), fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Text(money(ps.sumOf { it.amount }), fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
                ps.sortedBy { it.date }.forEach { pay ->
                    Row(Modifier.padding(start = 12.dp, top = 1.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("${pay.date.dayOfMonth}-го: ${pay.title.substringBefore(" · ")}", fontSize = 13.sp, modifier = Modifier.weight(1f), color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(money(pay.amount), fontSize = 13.sp)
                    }
                }
            }
            KV("За год на руки", money(byM.values.flatten().sumOf { it.amount }), bold = true)
            Muted("Сколько и когда реально придёт на карту, ${Rates.sign(p.currency)}. В месяце приходит остаток за прошлый месяц и аванс за текущий, поэтому суммы по месяцам разные: меньше в январе и мае (праздники), в месяцы отпуска, после превышения порога налога.")
        }
        PrimaryButton("Сохранить") { vm.update { st -> st.copy(salaries = if (orig == null) st.salaries + p else st.salaries.map { if (it.id == p.id) p else it }) }; vm.back() }
        if (orig != null) SecondaryButton("Удалить") { vm.remove("Удалено") { st -> st.copy(salaries = st.salaries.filter { it.id != orig.id }) }; vm.back() }
    }
}

@Composable
fun EventEditScreen(vm: AppVM, s: AppState, r: Result, id: String?) {
    val orig = s.events.firstOrNull { it.id == id }
    var e by remember { mutableStateOf(orig ?: WorkEvent(newId(), EventKind.VACATION, r.today.plusDays(14).toString(), r.today.plusDays(27).toString(), profileId = s.salaries.firstOrNull()?.id ?: "")) }
    var fT by remember { mutableStateOf(fmtDmy(e.from)) }
    var tT by remember { mutableStateOf(fmtDmy(e.to)) }
    var factD by remember { mutableStateOf(fmtDmy(e.factDate)) }
    val cal = WorkCal(s.holidays, s.workSaturdays)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
        Segmented(evNames, e.kind.ordinal) { e = e.copy(kind = EventKind.entries[it]) }
        Card {
            FieldRow("С (дд.мм.гггг)") { DateText(fT, { t -> fT = t; parseDmy(t)?.let { e = e.copy(from = it.toString()) } }, Modifier.width(144.dp), align = TextAlign.Center) }
            FieldRow("По (включительно)") { TextFieldY(tT, { t -> tT = t; parseDmy(t)?.let { e = e.copy(to = it.toString()) } }, Modifier.width(144.dp), align = TextAlign.Center) }
            if (s.salaries.size > 1) {
                Muted("Работа", Modifier.padding(top = 6.dp, bottom = 4.dp))
                FlowRow { s.salaries.forEach { p -> ChipSel(p.name, e.profileId == p.id) { e = e.copy(profileId = p.id) } } }
            }
            val f = runCatching { LocalDate.parse(e.from) }.getOrNull(); val t = runCatching { LocalDate.parse(e.to) }.getOrNull()
            if (f != null && t != null && !t.isBefore(f)) {
                var wd = 0; var x: LocalDate = f; while (!x.isAfter(t)) { if (cal.isWork(x)) wd++; x = x.plusDays(1) }
                Muted("рабочих дней пропущено: $wd — зарплата за них не начисляется")
                val prof = s.salaries.firstOrNull { it.id == e.profileId } ?: s.salaries.firstOrNull()
                if (e.kind == EventKind.VACATION && prof != null) {
                    val v = Salary.vacation(prof, e, cal, events = s.events)
                    Muted("оплачиваемых дней ${v.paidDays} (праздники не оплачиваются) · отпускные ≈ ${money(v.net)} ₽ на руки, ${d(v.payDate)}", color = C.live)
                    if (prof.avgDaily <= 0) Muted("средний дневной ≈ ${money(Math.round(Salary.avgDailyVacation(prof, s.events, cal, f)))} ₽ — по зарплате за ${prof.avgMonths} мес.")
                }
                if (e.kind == EventKind.SICK && prof != null) {
                    val v = Salary.vacation(prof, e, cal, events = s.events)
                    Muted("${v.paidDays} календарных дней · ≈ ${money(v.net)} ₽ на руки (${prof.sickPct}% среднего за ${prof.sickMonths} мес.), придёт ≈ ${d(v.payDate)}", color = C.live)
                    Muted("Первые 3 дня платит работодатель, остальное — Социальный фонд. Дату и сумму можно поправить, когда деньги придут.")
                }
            }
        }
        if (e.kind == EventKind.VACATION || e.kind == EventKind.SICK) Muted("Когда деньги придут — подтверди сумму на главном экране или в карточке периода.", Modifier.padding(4.dp))
        PrimaryButton("Сохранить") { vm.update { st -> st.copy(events = if (orig == null) st.events + e else st.events.map { if (it.id == e.id) e else it }) }; vm.back() }
        if (orig != null) SecondaryButton("Удалить") { vm.remove("Удалено") { st -> st.copy(events = st.events.filter { it.id != orig.id }) }; vm.back() }
    }
}

@Composable
fun OtherIncomeEditScreen(vm: AppVM, s: AppState, r: Result, id: String?) {
    val orig = s.otherIncomes.firstOrNull { it.id == id }
    var o by remember { mutableStateOf(orig ?: OtherIncome(newId(), "", amount = 0, day = 10, accountId = s.accounts.firstOrNull()?.id ?: "")) }
    var dateT by remember { mutableStateOf(fmtDmy(o.date ?: r.today.toString())) }
    var fromT by remember { mutableStateOf(o.from?.let { fmtMy(it) } ?: "") }
    var toT by remember { mutableStateOf(o.to?.let { fmtMy(it) } ?: "") }
    val once = o.date != null
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
        Segmented(listOf("Регулярно", "Один раз"), if (once) 1 else 0) { i ->
            o = if (i == 1) o.copy(date = parseDmy(dateT)?.toString() ?: r.today.toString(), day = null) else o.copy(date = null, day = o.day ?: 10)
        }
        Card {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextFieldY(o.emoji, { o = o.copy(emoji = it.take(2)) }, Modifier.width(52.dp), align = TextAlign.Center)
                Spacer(Modifier.width(8.dp))
                TextFieldY(o.name, { o = o.copy(name = it) }, Modifier.weight(1f), placeholder = "Что за доход")
            }
            FieldRow("Сумма на руки") { MoneyField(o.amount, { o = o.copy(amount = it ?: 0) }, width = 130.dp) }
            if (!once) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                    Column(Modifier.weight(1f)) { Text("Сумма плавает"); Muted("подработка, чаевые, сдельная оплата") }
                    androidx.compose.material3.Switch(o.minAmount != null, { v -> o = o.copy(minAmount = if (v) o.amount / 2 else null) })
                }
                if (o.minAmount != null) {
                    FieldRow("Закладывать в план") { MoneyField(o.minAmount, { o = o.copy(minAmount = it ?: 0) }, width = 130.dp) }
                    Muted("В план идёт осторожная сумма, чтобы не потратить то, чего не будет. Когда деньги придут — подтверди фактическую сумму, лишнее добавится к «на жизнь».")
                }
            }
            Muted("Валюта", Modifier.padding(top = 4.dp, bottom = 4.dp))
            CurrencyChips(vm, s, o.currency) { o = o.copy(currency = it) }
            if (o.currency != "RUB") Muted("≈ ${money((o.amount * s.rate(o.currency)).roundToLong())} ₽ по курсу ${pct(s.rate(o.currency))}")
            if (once) FieldRow("Дата (дд.мм.гггг)") { DateText(dateT, { t -> dateT = t; parseDmy(t)?.let { o = o.copy(date = it.toString()) } }, Modifier.width(144.dp), align = TextAlign.Center) }
            else {
                FieldRow("Число месяца") { IntField(o.day ?: 10, { o = o.copy(day = it.coerceIn(1, 31)) }) }
                FlowRow {
                    val cm = r.today.monthValue
                    ChipSel("каждый месяц", o.months.isEmpty()) { o = o.copy(months = emptyList()) }
                    ChipSel("раз в квартал", o.months.size == 4) { o = o.copy(months = (0..3).map { ((cm - 1 + it * 3) % 12) + 1 }.sorted()) }
                    ChipSel("раз в год", o.months.size == 1) { o = o.copy(months = listOf(cm)) }
                }
                FieldRow("С месяца (мм.гггг)") { DateText(fromT, { t -> fromT = t; o = o.copy(from = parseMy(t)?.toString()) }, Modifier.width(118.dp), "сразу", TextAlign.Center, month = true) }
                FieldRow("По месяц") { TextFieldY(toT, { t -> toT = t; o = o.copy(to = parseMy(t)?.toString()) }, Modifier.width(118.dp), "без конца", TextAlign.Center) }
            }
            Muted("На счёт", Modifier.padding(top = 6.dp, bottom = 4.dp)); AccountChips(s, o.accountId) { o = o.copy(accountId = it) }
        }
        PrimaryButton("Сохранить") {
            val x = o.copy(name = o.name.ifBlank { "Доход" })
            vm.update { st -> st.copy(otherIncomes = if (orig == null) st.otherIncomes + x else st.otherIncomes.map { if (it.id == x.id) x else it }) }
            if (x.currency != "RUB") vm.refreshRates(false)
            vm.back()
        }
        if (orig != null) SecondaryButton("Удалить") { vm.remove("Удалено") { st -> st.copy(otherIncomes = st.otherIncomes.filter { it.id != orig.id }) }; vm.back() }
    }
}


/** Премии: редактор, общий для мастера и настройки зарплаты. */
@Composable
fun BonusEditor(bonuses: List<Bonus>, allowances: Boolean, onChange: (List<Bonus>) -> Unit) {
    Column {
            Text("Премии", fontWeight = FontWeight.Bold)
            Muted("Месячные, квартальные, годовые или разовые. Приходят вместе с зарплатой за месяц, облагаются налогом; надбавки на них можно начислять.")
            bonuses.forEach { b ->
                fun up(x: Bonus) { onChange(bonuses.map { if (it.id == x.id) x else it }) }
                Column(Modifier.padding(top = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        key(b.id) { TextFieldY(b.name, { up(b.copy(name = it)) }, Modifier.weight(1f)) }
                        Spacer(Modifier.width(6.dp)); Pill("✕", C.res) { onChange(bonuses.filter { it.id != b.id }) }
                    }
                    FlowRow(Modifier.padding(top = 4.dp)) { BonusPeriod.entries.forEach { bp -> ChipSel(bp.title, b.period == bp) { up(b.copy(period = bp)) } } }
                    Segmented(listOf("Сумма", "% от оклада"), if (b.pctOfOklad > 0) 1 else 0) { i -> up(if (i == 1) b.copy(pctOfOklad = if (b.pctOfOklad > 0) b.pctOfOklad else 25.0) else b.copy(pctOfOklad = 0.0)) }
                    if (b.pctOfOklad > 0) FieldRow("% от оклада") { key(b.id) { NumField(b.pctOfOklad, { up(b.copy(pctOfOklad = it)) }, 70.dp) } }
                    else FieldRow("Сумма до налога") { key(b.id) { MoneyField(b.amount, { up(b.copy(amount = it ?: 0)) }, width = 120.dp) } }
                    if (b.period == BonusPeriod.YEARLY) FieldRow("За какой месяц (1–12)") { key(b.id) { IntField(b.month, { up(b.copy(month = it.coerceIn(1, 12))) }) } }
                    if (b.period == BonusPeriod.ONCE) {
                        var oT by remember(b.id) { mutableStateOf(b.once?.let { fmtMy(it) } ?: "") }
                        FieldRow("За месяц (мм.гггг)") { DateText(oT, { t -> oT = t; parseMy(t)?.let { up(b.copy(once = it.toString())) } }, Modifier.width(118.dp), "мм.гггг", TextAlign.Center, month = true) }
                    }
                    if (b.period == BonusPeriod.QUARTERLY) Muted("за март, июнь, сентябрь и декабрь — приходит со следующей зарплатой")
                    if (allowances) Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Начислять районный и северные", Modifier.weight(1f), fontSize = 13.sp)
                        androidx.compose.material3.Switch(b.withAllowances, { up(b.copy(withAllowances = it)) })
                    }
                }
            }
            Pill("+ премия", C.acc) { onChange(bonuses + Bonus(newId())) }
    }
}
