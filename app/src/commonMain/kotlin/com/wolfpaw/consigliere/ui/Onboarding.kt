package com.wolfpaw.consigliere.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.wolfpaw.consigliere.core.*

// ---------- Черновик первого запуска ----------

/** Процент для поля ввода без знака: 1650 → «16,5», 1600 → «16». Дробные проценты не теряются: из «16,5» не должно выходить 16. */
internal fun bpText(bp: Int) = fmtBp(bp).removeSuffix("%")

class JobDraft(var name: String) {
    var mode by mutableStateOf("5")
    var salary by mutableStateOf("")
    var district by mutableStateOf(0)
    var districtOther by mutableStateOf("")
    var north by mutableStateOf("")
    var monthly by mutableStateOf(false); var monthlyPct by mutableStateOf("")
    var quarterly by mutableStateOf(false); var quarterlyPct by mutableStateOf("")
    var annual by mutableStateOf(false); var annualPct by mutableStateOf(""); var annualMonth by mutableStateOf(12)
    var onWorked by mutableStateOf(true)
    var advDay by mutableStateOf(25)
    var salDay by mutableStateOf(10)
    var advMode by mutableStateOf(0); var advValue by mutableStateOf("")
    var shift by mutableStateOf(true)
    /** График (задача №15): оплата по часам, цикл смен или вахты, надбавка за день вахты. */
    var hourly by mutableStateOf(false); var hourlyRate by mutableStateOf("")
    var cycOn by mutableStateOf("2"); var cycOff by mutableStateOf("2"); var shiftH by mutableStateOf("12"); var nightH by mutableStateOf("0")
    var watchDaily by mutableStateOf(""); var cycStart by mutableStateOf<Date?>(null)
    fun cycle() = Cycle(
        (cycOn.toIntOrNull() ?: 2).coerceIn(1, 90), (cycOff.toIntOrNull() ?: 2).coerceIn(1, 90),
        (shiftH.toIntOrNull() ?: 12).coerceIn(1, 24) * 60, (nightH.toIntOrNull() ?: 0).coerceIn(0, (shiftH.toIntOrNull() ?: 12).coerceIn(1, 24)) * 60, 2000, cycStart)
    fun schedule() = WorkSchedule(WorkMode.of(mode), hourly, cycle())
    var actual by mutableStateOf("")
    val withholds = mutableStateListOf<Withhold>()
    var vacStart by mutableStateOf(""); var vacEnd by mutableStateOf("")
    var vacDays by mutableStateOf("28")
    /** Район Крайнего Севера или приравненный: null — не отмечено, считается по северной надбавке. */
    var farNorth by mutableStateOf<Boolean?>(null)
    fun farNorthOn() = farNorth ?: (bp(north) > 0)
    var id = "job"; var earnings12 = 0L; var keepTerms: List<JobTerms> = emptyList(); var vacations: List<Vacation> = emptyList()
    /** Условия, показанные в мастере, и дата начала работы: без правок история и «Работаю с» остаются как есть. */
    var baseTerms: JobTerms? = null; var startedAt: Date? = null
    /** Работа, с которой начали правку: всё, чего мастер не показывает (больничные, стаж, база НДФЛ с начала года), остаётся как было. */
    var original: Job? = null

    fun bp(s: String) = (parseRub(s.replace(" ", "")) ?: 0L).toInt()
    fun districtBp() = if (district >= 0) district else bp(districtOther)
    fun terms(from: Date) = JobTerms(
        from, parseRub(salary.replace(" ", "")) ?: 0,
        buildList {
            if (monthly && bp(monthlyPct) > 0) add(Bonus("Ежемесячная", bp(monthlyPct), onWorked = onWorked))
            if (quarterly && bp(quarterlyPct) > 0) add(Bonus("Квартальная", bp(quarterlyPct), months = listOf(3, 6, 9, 12), onWorked = onWorked))
            if (annual && bp(annualPct) > 0) add(Bonus("Годовая", bp(annualPct), months = listOf(annualMonth), onWorked = onWorked))
        },
        districtBp(), bp(north), advDay, salDay, shift,
        advancePctBp = if (advMode == 1) bp(advValue) else 0, advanceFixed = if (advMode == 2) parseRub(advValue.replace(" ", "")) ?: 0 else 0,
        hourlyRate = if (hourly) parseRub(hourlyRate.replace(" ", "")) ?: 0 else 0,
        watchDaily = if (mode == "watch") parseRub(watchDaily.replace(" ", "")) ?: 0 else 0,
    )
    fun job(from: Date): Job {
        val t = terms(from)
        // Мастер не знает про признак «повышение для всех», поэтому при сравнении он не учитывается.
        val same = baseTerms?.let { it.copy(from = t.from, raiseForAll = false) == t } == true
        val gross = Payroll(ProductionCalendar.russia(), t).month(from.ym).gross
        val terms = if (same) keepTerms else keepTerms.filter { it.from < from } + t + keepTerms.filter { it.from > from }
        return (original ?: Job(id, name, terms)).copy(id = id, name = name, terms = terms, vacations = vacations, earnings12 = earnings12, mode = mode, withholds = withholds.toList(), startedAt = startedAt, hourly = hourly, cycle = cycle(),
            vacationDaysYear = (vacDays.toIntOrNull() ?: 28).coerceIn(0, 120), farNorth = farNorth)
    }
    companion object {
        fun from(j: Job, today: Date) = JobDraft(j.name).apply {
            val t = j.termsAt(today); id = j.id; earnings12 = j.earnings12; keepTerms = j.terms; vacations = j.vacations; mode = j.mode; baseTerms = t; startedAt = j.startedAt; original = j
            salary = amountText(t.salary); district = if (t.districtBp in listOf(0, 1500, 2000, 3000, 5000, 7000)) t.districtBp else -1
            districtOther = if (district < 0) bpText(t.districtBp) else ""; north = if (t.northBp > 0) bpText(t.northBp) else ""
            t.bonuses.forEach { b -> when { b.months.isEmpty() -> { monthly = true; monthlyPct = bpText(b.bp) }; b.months.size == 4 -> { quarterly = true; quarterlyPct = bpText(b.bp) }; else -> { annual = true; annualPct = bpText(b.bp); annualMonth = b.months.first() } }; onWorked = b.onWorked }
            advDay = t.advanceDay; salDay = t.salaryDay; shift = t.shiftPayday
            advMode = if (t.advanceFixed > 0) 2 else if (t.advancePctBp > 0) 1 else 0; advValue = if (t.advanceFixed > 0) amountText(t.advanceFixed) else if (t.advancePctBp > 0) bpText(t.advancePctBp) else ""
            withholds.addAll(j.withholds); vacDays = "${j.vacationDaysYear}"; farNorth = j.farNorth
            hourly = j.hourly; hourlyRate = if (t.hourlyRate > 0) amountText(t.hourlyRate) else ""; watchDaily = if (t.watchDaily > 0) amountText(t.watchDaily) else ""
            j.cycle.let { c -> cycOn = "${c.on}"; cycOff = "${c.off}"; shiftH = "${c.shiftMinutes / 60}"; nightH = "${c.nightMinutes / 60}"; cycStart = c.start }
        }
    }
}

class SideDraft(var kind: String, var name: String) {
    var amount by mutableStateOf(""); var day by mutableStateOf(27); var gph by mutableStateOf(kind == "gph"); var rate by mutableStateOf(400)
    var varies by mutableStateOf(false); var max by mutableStateOf("")
    var id = ""
    fun side(from: YearMonth, k: Int): SideIncome {
        val a = parseRub(amount.replace(" ", "")) ?: 0
        val taxed = kind == "self" || kind == "gph"
        val net = if (gph) a - pct(a, 1300) else a
        return SideIncome(id.ifEmpty { "side$k" }, name, net, day, if (kind == "self" && !gph) rate else 0, from = null,
            amountMax = if (varies) (parseRub(max.replace(" ", "")) ?: 0).let { if (gph) it - pct(it, 1300) else it } else 0).also { if (!taxed) Unit }
    }
}

class OnbState(val today: Date, base: Profile?) {
    val counts = mutableStateMapOf("job" to 1, "self" to 0, "gph" to 0, "pension" to 0, "rent" to 0, "other" to 0)
    val jobs = mutableStateListOf<JobDraft>()
    val sides = mutableStateListOf<SideDraft>()
    val bills = mutableStateListOf<Bill>()
    val loans = mutableStateListOf<Loan>()
    val cards = mutableStateMapOf<String, Kop>()   // кредитка → лимит
    val accounts = mutableStateListOf<Account>()
    var prepay by mutableStateOf("")
    var prepayFrom by mutableStateOf<YearMonth?>(null)
    init {
        if (base != null && !base.demo) {
            jobs.addAll(base.jobs.map { JobDraft.from(it, today) }); counts["job"] = jobs.size
            sides.addAll(base.side.map { s -> SideDraft(if (s.rateBp > 0) "self" else "other", s.name).apply { id = s.id; amount = amountText(s.amount); day = s.day; rate = if (s.rateBp > 0) s.rateBp else 400; varies = s.amountMax > 0; max = if (s.amountMax > 0) amountText(s.amountMax) else "" } })
            counts["self"] = sides.count { it.kind == "self" }; counts["other"] = sides.count { it.kind == "other" }
            bills.addAll(base.bills); loans.addAll(base.loans); accounts.addAll(base.accounts.filter { it.kind != Account.Kind.CARD })
            base.accounts.filter { it.kind == Account.Kind.CARD }.forEach { cards[it.name] = it.limit }
            prepay = if (base.prepay > 0) amountText(base.prepay) else ""
            prepayFrom = base.prepayFrom
        }
    }
    /** Подогнать черновики под отмеченные доходы. */
    fun sync() {
        val n = counts["job"] ?: 0
        while (jobs.size < n) jobs += JobDraft(if (jobs.isEmpty()) "Основная работа" else "Работа ${jobs.size + 1}")
        while (jobs.size > n) jobs.removeAt(jobs.lastIndex)
        listOf("self" to "Подработка", "gph" to "Договор ГПХ", "pension" to "Пенсия", "rent" to "Аренда жилья", "other" to "Другой доход").forEach { (k, t) ->
            val want = counts[k] ?: 0; val have = sides.filter { it.kind == k }
            if (have.size < want) repeat(want - have.size) { sides += SideDraft(k, if (want > 1) "$t ${have.size + it + 1}" else t) }
            if (have.size > want) have.takeLast(have.size - want).forEach { sides.remove(it) }
        }
    }
    fun profile(base: Profile?): Profile {
        val from = today.ym.first
        val cardAccs = loans.filter { cards.containsKey(it.name) }.map { Account(it.name, Account.Kind.CARD, -it.balance, cards[it.name] ?: 0) }
        val accs = accounts.toList() + cardAccs
        val own = accs.filter { it.kind == Account.Kind.OWN }.sumOf { it.balance }
        val p = base?.takeIf { !it.demo }
        return (p ?: Profile(demo = false, startMonth = today.ym, reserveStart = own, planFrom = today, balancesAt = today)).copy(
            demo = false, jobs = jobs.map { it.job(from) }, side = sides.mapIndexed { k, s -> s.side(today.ym, k) }, bills = bills.toList(), loans = loans.toList(),
            prepay = parseRub(prepay.replace(" ", "")) ?: 0, prepayFrom = prepayFrom, accounts = if (p == null) accs else accs.map { a -> p.accounts.firstOrNull { it.name == a.name && it.kind == a.kind }?.copy(limit = a.limit) ?: a },
            setup = -1, strategy = p?.strategy ?: "rate",
        )
    }
}

// ---------- Экран ----------

/**
 * Первый запуск (макеты OnbIncomes, Onb1–Onb8, Onb5b, OnbWithhold, OnbOther, OnbDone). С [base] не из учебного примера — правка своих данных:
 * записанные операции, цели и счета сохраняются.
 */
@Composable
fun Onboarding(model: AppModel, edit: Boolean, onCancel: () -> Unit, startStep: Int = 0, preset: Profile? = null, onDone: () -> Unit) {
    val today = if (edit || preset != null) model.today else model.realToday
    val st = remember { OnbState(today, if (edit) model.profile else preset) }
    var step by remember { mutableStateOf(startStep) }
    var sub by remember { mutableStateOf("") }   // подшаг проверки: "", "actual", "withhold"
    // Шаги: доходы → по каждой работе 5 шагов → по каждому доходу 1 → платежи → кредиты → счета → готово.
    val steps = buildList {
        add("incomes")
        st.jobs.indices.forEach { j -> listOf("mode", "salary", "bonus", "dates", "check").forEach { add("$it:$j") } }
        st.sides.indices.forEach { add("side:$it") }
        add("bills"); add("loans"); if (!edit) add("accounts"); add("done")
    }
    val key = steps.getOrElse(step) { "done" }
    val (kind, idx) = key.split(':').let { it[0] to (it.getOrNull(1)?.toIntOrNull() ?: 0) }
    val section = when (kind) { "incomes", "mode", "salary", "bonus", "dates", "check", "side" -> 0; "bills" -> 1; "loans" -> 2; else -> 3 }
    fun next() { sub = ""; if (kind == "incomes") st.sync(); step++ }
    fun back() { if (sub.isNotEmpty()) sub = "" else if (step == 0) onCancel() else step-- }
    OnBack { back() }
    if (kind == "done") {
        val p = remember(step) { st.profile(if (edit) model.profile else null) }
        OnbDone(p, today, edit) { model.startOwn(p); onDone() }
        return
    }
    Column(Modifier.fillMaxSize().background(C.bg).windowInsetsPadding(WindowInsets.safeDrawing).imePadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            IBtn("back", onClick = ::back)
            val jobStep = kind in listOf("mode", "salary", "bonus", "dates") || (kind == "check" && sub == "withhold")
            if (jobStep) {
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp)) { repeat(10) { k -> Box(Modifier.weight(1f).height(5.dp).clip(RoundedCornerShape(3.dp)).background(if (k <= jobNo(kind, sub)) C.accent else C.line)) } }
            } else Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("Доходы" to 2.2f, "Платежи" to 1.2f, "Долги" to 0.8f, "Счета" to 0.8f).forEachIndexed { k, (t, w) ->
                    Column(Modifier.weight(w)) {
                        Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(if (k <= section) C.accent else C.line))
                        T(t, 11, if (k == section) 700 else 400, if (k == section) C.text else C.muted, lines = 1)
                    }
                }
            }
            if (kind == "bills" || kind == "loans") T("Пропустить", 14, 600, C.accent, Modifier.clickable { next() })
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(top = 14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            when (kind) {
                "incomes" -> StepIncomes(st)
                "mode" -> StepMode(st.jobs[idx], idx, st.jobs.size, today)
                "salary" -> StepSalary(st.jobs[idx], idx, st.jobs.size)
                "bonus" -> StepBonus(st.jobs[idx], idx, st.jobs.size)
                "dates" -> StepDates(st.jobs[idx], idx, st.jobs.size, today)
                "check" -> StepCheck(st.jobs[idx], today, sub) { sub = it }
                "side" -> StepSide(st.sides[idx], st.sides.filter { it.kind == st.sides[idx].kind }.indexOf(st.sides[idx]), st.sides.count { it.kind == st.sides[idx].kind })
                "bills" -> StepBills(st)
                "loans" -> StepLoans(st)
                "accounts" -> StepAccounts(st)
            }
            Spacer(Modifier.height(4.dp))
        }
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Ic("check", C.green, 16); Sub(if (edit) "Записанные траты, цели и счета не меняются" else "Можно вернуться назад и поправить; всё правится потом в «Моих данных»") }
            val label = when {
                kind == "check" && sub == "" -> "Пропустить, проверю потом"
                kind == "accounts" || (edit && kind == "loans") -> "Готово"
                else -> "Дальше"
            }
            val ok = when (kind) { "incomes" -> st.counts.values.sum() > 0; "salary" -> st.jobs[idx].let { jb -> (parseRub((if (jb.hourly) jb.hourlyRate else jb.salary).replace(" ", "")) ?: 0) > 0 }; else -> true }
            Btn(label, ok) { next() }
        }
    }
}

private fun jobNo(kind: String, sub: String) = when (kind) { "mode" -> 1; "salary" -> 2; "bonus" -> 3; "dates" -> 4; else -> 5 }

@Composable
private fun StepHead(over: String, title: String, sub: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Sub(over); T(title, 28, 800, lineHeight = androidx.compose.ui.unit.TextUnit(32f, androidx.compose.ui.unit.TextUnitType.Sp)); T(sub, 15, color = C.muted)
    }
}

private fun jobLabel(i: Int, n: Int) = if (n > 1) "Работа ${i + 1} из $n" else "Основная работа"

@Composable
private fun Option(title: String, sub: String, on: Boolean, icon: String? = null, iconColor: Color = C.muted, right: @Composable RowScope.() -> Unit = {}, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(if (on) C.selected else C.surface).border(if (on) 2.dp else 0.dp, if (on) C.accent else Color.Transparent, RoundedCornerShape(14.dp))
        .clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (icon != null) Ic(icon, iconColor, 20)
        Column(Modifier.weight(1f)) { T(title, 16, 700); if (sub.isNotEmpty()) Sub(sub) }
        right()
    }
}

@Composable
private fun StepIncomes(st: OnbState) {
    StepHead("1 из 6", "Откуда приходят деньги?", "Отметьте всё, что есть. Мест работы может быть несколько, каждое посчитаем отдельно.")
    listOf(Triple("job", "Работа по найму", "основная и совместительство") to ("bag" to C.green), Triple("self", "Самозанятость", "подработка, заказы · налог 4% или 6%") to ("up" to C.green),
        Triple("gph", "Договор ГПХ", "оплата по актам") to ("book" to C.accent), Triple("pension", "Пенсия", "страховая, социальная") to ("shield" to C.violet),
        Triple("rent", "Сдаю жильё", "аренда") to ("home" to C.amber), Triple("other", "Другое", "") to ("more" to C.muted)).forEach { (t, ic) ->
        val (k, title, sub) = t; val n = st.counts[k] ?: 0
        Option(title, sub, n > 0, ic.first, ic.second, right = {
            if (n > 0) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.size(28.dp).clip(CircleShape).background(C.raised).clickable { st.counts[k] = n - 1 }, contentAlignment = Alignment.Center) { T("−", 16, 700) }
                T("$n", 16, 700)
                IBtn("plus", 28, 14, C.text, onClick = { st.counts[k] = n + 1 })
            }
        }) { if (n == 0) st.counts[k] = 1 }
    }
}

@Composable
private fun StepMode(j: JobDraft, i: Int, n: Int, today: Date) {
    StepHead("Шаг 2 из 10 · ${jobLabel(i, n)}", "Как вы работаете?", "От режима зависит, сколько рабочих дней в месяце и сколько придёт.")
    listOf(Triple("5", "Пятидневка", "пн–пт, по производственному календарю"), Triple("6", "Шестидневка", "пн–сб"), Triple("shift", "Сменный график", "2/2, сутки через трое, свой цикл"),
        Triple("watch", "Вахта", "15/15, 30/30, с дорогой")).forEach { (k, t, s) ->
        Option(t, s, j.mode == k, right = { if (j.mode == k) Ic("check", C.accent, 18) }) {
            j.mode = k
            if (j.cycStart == null && (k == "shift" || k == "watch")) j.cycStart = today
            if (k == "watch" && j.cycOn == "2" && j.cycOff == "2") { j.cycOn = "15"; j.cycOff = "15" }
        }
    }
    if (j.mode == "shift" || j.mode == "watch") CycleFields(j, today)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { T("Оплата по часам", 15, 700); Sub("ставка в час, оплата по норме часов") }
        Toggle(j.hourly) { j.hourly = !j.hourly }
    }
}

/** Цикл смен или вахты: сколько дней работы и отдыха, длина смены, первый рабочий день цикла. */
@Composable
private fun CycleFields(j: JobDraft, today: Date) {
    val watch = j.mode == "watch"
    Lbl(if (watch) "Вахта и межвахта, дней" else "Цикл")
    val presets = if (watch) listOf(Triple("15/15", 15, 15), Triple("30/30", 30, 30), Triple("60/30", 60, 30))
    else listOf(Triple("2/2", 2, 2), Triple("3/3", 3, 3), Triple("сутки через трое", 1, 3))
    presets.chunked(2).forEach { row ->
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            row.forEach { (t, a, b) -> Chip(t, j.cycOn == "$a" && j.cycOff == "$b", Modifier.weight(1f)) { j.cycOn = "$a"; j.cycOff = "$b"; if (!watch) j.shiftH = if (a == 1) "24" else "12" } }
            if (row.size == 1) Spacer(Modifier.weight(1f))
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) { Sub("Работа, дней"); TextIn(j.cycOn, { j.cycOn = it.filter { c -> c.isDigit() }.take(2) }, "2", number = true) }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) { Sub("Отдых, дней"); TextIn(j.cycOff, { j.cycOff = it.filter { c -> c.isDigit() }.take(2) }, "2", number = true) }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) { Sub(if (watch) "Часов в день" else "Смена, часов"); TextIn(j.shiftH, { j.shiftH = it.filter { c -> c.isDigit() }.take(2) }, "12", number = true) }
        if (!watch) Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) { Sub("Из них ночных"); TextIn(j.nightH, { j.nightH = it.filter { c -> c.isDigit() }.take(2) }, "0", number = true) }
        else Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) { Sub("Надбавка за день"); TextIn(j.watchDaily, { j.watchDaily = it }, "0", number = true, suffix = "₽") }
    }
    var open by remember { mutableStateOf(false) }
    DateField(j.cycStart ?: today, today, open, { open = !open }, "Первый рабочий день цикла", year = true) { j.cycStart = it; open = false }
    if (watch) Sub("Надбавка за день вахты не облагается НДФЛ и приходит со второй выплатой.", size = 13)
    else Sub("Ночные часы оплачиваются с надбавкой 20%, праздничные смены вдвое.", size = 13)
}

@Composable
private fun StepSalary(j: JobDraft, i: Int, n: Int) {
    StepHead("Шаг 3 из 10 · ${jobLabel(i, n)}", "Оклад и надбавки", "Как в трудовом договоре или в расчётном листке.")
    if (j.hourly) AmountInput(j.hourlyRate, { j.hourlyRate = it }, label = "Ставка в час, до налога", focus = false)
    else AmountInput(j.salary, { j.salary = it }, label = "Оклад в месяц, до налога", focus = false)
    Lbl("Районный коэффициент")
    val opts = listOf(0 to "нет", 1500 to "1,15", 2000 to "1,2", 3000 to "1,3", 5000 to "1,5", 7000 to "1,7", -1 to "другой")
    opts.chunked(6).forEach { row -> Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { row.forEach { (v, t) -> Chip(t, j.district == v, pad = 12) { j.district = v } } } }
    if (j.district == -1) TextIn(j.districtOther, { j.districtOther = it }, "надбавка, например 40", number = true, suffix = "%")
    Lbl("Северная надбавка")
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.width(110.dp)) { TextIn(j.north, { j.north = it }, "0", number = true, suffix = "%") }
        Pill("растёт по стажу", fg = C.accent)
    }
    InfoBox { T("Не помните? Возьмите расчётный листок: там есть все строки. На шаге 6 сверим расчёт с ним.", 13, color = C.soft) }
}

@Composable
private fun StepBonus(j: JobDraft, i: Int, n: Int) {
    StepHead("Шаг 4 из 10 · ${jobLabel(i, n)}", "Премии", "Если премий нет, просто нажмите «Дальше».")
    @Composable fun line(t: String, s: String, on: Boolean, v: String, onV: (String) -> Unit, onT: () -> Unit) {
        Li(56) {
            Column(Modifier.weight(1f)) { T(t, 15, 700); Sub(s) }
            if (on) Box(Modifier.width(92.dp)) { TextIn(v, onV, "0", number = true, suffix = "%") }
            Toggle(on, onT)
        }
    }
    Column {
        line("Ежемесячная", "от оклада", j.monthly, j.monthlyPct, { j.monthlyPct = it }) { j.monthly = !j.monthly }
        line("Квартальная", "в марте, июне, сентябре, декабре", j.quarterly, j.quarterlyPct, { j.quarterlyPct = it }) { j.quarterly = !j.quarterly }
        line("Годовая", "месяц и размер", j.annual, j.annualPct, { j.annualPct = it }) { j.annual = !j.annual }
    }
    if (j.annual) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { listOf(12, 1, 3).forEach { m -> Chip("в ${PREP[m - 1]}", j.annualMonth == m, Modifier.weight(1f)) { j.annualMonth = m } } }
    Lbl("Премию начисляют на")
    Seg(listOf("Оклад за отработанное", "Полный оклад"), if (j.onWorked) 0 else 1) { j.onWorked = it == 0 }
    Sub("Премия не гарантирована? Отметьте: план будет считать без неё, а пришедшую добавит при сверке.", size = 13)
}

@Composable
internal fun StepDates(j: JobDraft, i: Int, n: Int, today: Date) {
    StepHead("Шаг 5 из 10 · ${jobLabel(i, n)}", "Когда платят?", "Числа месяца, как в договоре. Переносы на рабочие дни приложение сделает само.")
    var openA by remember { mutableStateOf(false) }; var openS by remember { mutableStateOf(false) }
    Drop("Аванс", "${j.advDay} число этого месяца") { openA = !openA }
    if (openA) DayGrid(j.advDay) { j.advDay = it; openA = false }
    Drop("Зарплата", "${j.salDay} число следующего месяца") { openS = !openS }
    if (openS) DayGrid(j.salDay) { j.salDay = it; openS = false }
    Lbl("Как считается аванс")
    Seg(listOf("Оплата 1–15 числа", "% оклада", "Сумма"), j.advMode) { j.advMode = it }
    if (j.advMode > 0) TextIn(j.advValue, { j.advValue = it }, if (j.advMode == 1) "например 40" else "сумма до налога", number = true, suffix = if (j.advMode == 1) "%" else "₽")
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { T("Выходной или праздник: платить раньше", 15, 700); Sub("в ближайший рабочий день до него") }
        Toggle(j.shift) { j.shift = !j.shift }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { T("Район Крайнего Севера или приравненный", 15, 700); Sub("Нужно для выходного пособия: без налога шесть средних месячных заработков вместо трёх") }
        Toggle(j.farNorthOn()) { j.farNorth = !j.farNorthOn() }
    }
    Lbl("Отпуск в году")
    TextIn(j.vacDays, { s -> j.vacDays = s.filter(Char::isDigit).take(3) }, "28", number = true, suffix = "дней")
    Sub("Основной отпуск: от него зависит компенсация, если работа закончится. Отпускные приходят за 3 дня до начала отпуска.")
    val cal = ProductionCalendar.russia()
    val t = j.terms(today.ym.first)
    val p = Payroll(cal, listOf(t), sch = j.schedule())
    val nextAdv = listOf(today.ym, today.ym.next()).map { p.month(it).advanceDate }.firstOrNull { it >= today }
    val nextSal = listOf(today.ym.prev(), today.ym).map { p.month(it).salaryDate }.firstOrNull { it >= today }
    val dec = p.month(YearMonth(today.y, 12)).salaryDate
    Well(gap = 6) {
        Kv(listOfNotNull(nextAdv?.let { "Ближайший аванс" to "${it.d} ${SHORT[it.m - 1]}, ${WD_LOW[it.dayOfWeek - 1]}" }, nextSal?.let { "Ближайшая зарплата" to "${it.d} ${SHORT[it.m - 1]}, ${WD_LOW[it.dayOfWeek - 1]}" },
            "Зарплата за декабрь" to "${dec.d} ${SHORT[dec.m - 1]}" + if (dec.ym.m == 12) ", праздники" else ""))
    }
}

@Composable
private fun DayGrid(sel: Int, onPick: (Int) -> Unit) {
    Well(gap = 4) {
        (1..31).chunked(7).forEach { row ->
            Row(Modifier.fillMaxWidth()) {
                row.forEach { d -> Box(Modifier.weight(1f).height(34.dp).padding(2.dp).clip(RoundedCornerShape(8.dp)).background(if (d == sel) C.primary else Color.Transparent).clickable { onPick(d) }, contentAlignment = Alignment.Center) {
                    T("$d", 14, if (d == sel) 700 else 400, if (d == sel) Color.White else C.text) } }
                repeat(7 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** Шаг 6: проверим расчёт (Onb5) → не сошлось (Onb5b) → удержания (OnbWithhold). */
@Composable
private fun StepCheck(j: JobDraft, today: Date, sub: String, onSub: (String) -> Unit) {
    val ym = today.ym.prev()
    val t = j.terms(ym.first)
    val s = Payroll(ProductionCalendar.russia(), listOf(t), sch = j.schedule()).month(ym)
    // Мастер сверяет вторую выплату: удержания считаются с неё по тем же правилам, что и в плане (твёрдая сумма — с первой выплаты календарного месяца).
    val take = { ws: List<Withhold> -> Withholds.apply(ws, s.salaryDate, s.gross - s.advanceGross, s.ndfl - s.advanceNdfl, first = t.salaryDay <= t.advanceDay) }
    val held = take(j.withholds)
    val calc = s.salaryNet - held.total
    when (sub) {
        "" -> {
            StepHead("${j.name} · 6 из 6", "Проверим расчёт", "Вот что получилось за ${monthLow(ym)}. Пока не проверено, суммы в плане помечены «≈».")
            Well(gap = 6) {
                Row(verticalAlignment = Alignment.CenterVertically) { T("Зарплата за ${monthLow(ym)} · ${dayMonth(s.salaryDate)}", 15, 700, modifier = Modifier.weight(1f)); Tag("≈ не проверено", C.amber, C.warnBg) }
                Kv(buildList {
                    add("Оклад, ${s.workedDays} из ${s.normDays} дней" to money(s.base))
                    if (s.bonus > 0) add("Премия" to money(s.bonus))
                    if (s.district > 0) add("Районный" to money(s.district))
                    if (s.north > 0) add("Северная ${fmtBp(t.northBp)}" to money(s.north))
                })
                Divider()
                Kv(listOf("Начислено" to money(s.gross), "НДФЛ (две базы)" to money(-s.ndfl), "Аванс ${dayMonth(s.advanceDate)} на руки" to money(-s.advanceNet)) +
                    held.lines.map { it.withhold.name to money(-it.taken) } + listOf("К выплате" to money(calc)), total = true)
            }
            Lbl("КАК ПРОВЕРИТЬ")
            Option("Сверить с тем, что пришло на карту", "одна цифра, из приложения банка", false, "check", C.accent, right = { Ic("chev", C.faint, 16) }) { onSub("actual") }
            Option("Сравнить с расчётным листком", "построчно найдём, где расходится", false, "book", C.muted, right = { Ic("chev", C.faint, 16) }) { onSub("actual") }
        }
        "actual" -> {
            StepHead("${j.name} · 6 из 6", "Найдём, откуда разница", "Подберём правило, чтобы следующие выплаты сходились.")
            AmountInput(j.actual, { j.actual = it }, label = "Сколько пришло ${dayMonth(s.salaryDate)}")
            Sub("по расчёту ${money(calc)}")
            val a = parseRub(j.actual.replace(" ", "")) ?: 0
            if (a > 0) {
                val diff = a - calc
                if (diff == 0L) Note("Сошлось до рубля. План будет считать так же.", "ok")
                else {
                    Note("Разница ${money(diff, true)} ₽. Чаще всего так бывает из-за:")
                    Option("Удержания: профсоюз, алименты, заём", "", false, right = { Ic("chev", C.faint, 16) }) { onSub("withhold") }
                    Option("В ${PREP[ym.m - 1]} был больничный или отгул", "тогда в следующие месяцы сойдётся само", false, right = { Ic("chev", C.faint, 16) }) {}
                    Option("Премия считается иначе", "вернитесь на шаг «Премии»", false, right = { Ic("chev", C.faint, 16) }) {}
                    Sub("Пока не разберёмся, план возьмёт расчётную сумму и поправится при сверке.", size = 13)
                }
            }
        }
        else -> {
            val a = parseRub(j.actual.replace(" ", "")) ?: 0
            val diff = if (a > 0) a - calc else 0
            StepHead("Шаг 6 из 10 · ${j.name}", "Что удерживают из зарплаты?", "Отметьте строки из расчётного листка.")
            if (a > 0) Column(Modifier.padding(start = 14.dp)) { Sub("Разница за ${monthLow(ym)}"); T("${money(diff, true)} ₽", 24, 800) }
            Lbl("ЧТО УДЕРЖИВАЮТ")
            // Мастер ведёт только простые записи (без своего номера); строки из «Моих данных → Удержания» он не трогает.
            // Профсоюз считается от начисленного с выплаты (макет 1.17), не от суммы после НДФЛ.
            val gross2 = s.gross - s.advanceGross
            val unionBp = if (diff < 0 && gross2 > 0) ((-diff * 10_000 + gross2 / 2) / gross2).toInt() else 100
            listOf(Triple("union", "Профсоюзные взносы", "user") to Withhold("union", "Профсоюзные взносы", bp = unionBp.coerceIn(1, 300)),
                Triple("alimony", "Алименты", "kid") to Withhold("alimony", "Алименты", bp = 2500, afterTax = true),
                Triple("writ", "Исполнительный лист", "bank") to Withhold("writ", "Исполнительный лист", fixed = maxOf(0, -diff)),
                Triple("other", "Заём, ДМС, другое", "swap") to Withhold("other", "Удержание", fixed = maxOf(0, -diff))).forEach { (t, w) ->
                val own = j.withholds.firstOrNull { it.kind == t.first && it.id.isEmpty() }
                val on = own != null
                Option(t.second, if (own != null) (if (own.bp > 0) "${bpText(own.bp)}% от ${if (own.afterTax) "суммы после НДФЛ" else "начисленного ${money(s.gross)}"}" else "сумма ${money(own.fixed)} в месяц") else "",
                    on, t.third, C.accent, right = { if (own != null) T(money(-(held.lines.firstOrNull { it.withhold == own }?.taken ?: 0L)), 15, 700) }) {
                    if (own != null) j.withholds.remove(own) else j.withholds += w
                }
            }
            if (j.withholds.any { it.id.isNotEmpty() }) Sub("Остальные удержания настроены в «Моих данных», здесь они не меняются.", size = 13)
            val left = if (a > 0) a - (s.salaryNet - take(j.withholds).total) else null
            if (left == 0L) Note("Сошлось до рубля. С этой работы каждый месяц будет удерживаться так же: следующие выплаты уже с этим.", "ok")
            else if (left != null) Note("Пока расходится на ${money(left, true)} ₽.", "warn")
        }
    }
}

@Composable
private fun StepSide(s: SideDraft, i: Int, n: Int) {
    val (title, over) = when (s.kind) { "self" -> "Подработка" to "Самозанятость"; "gph" -> "Договор ГПХ" to "ГПХ"; "pension" -> "Пенсия" to "Пенсия"; "rent" -> "Аренда" to "Сдаю жильё"; else -> "Другой доход" to "Другое" }
    StepHead("$over · ${i + 1} из $n", title, if (s.kind == "pension") "Сумма на руки и день прихода." else "Второй доход: как в договоре.")
    Column { Lbl("Название"); Spacer(Modifier.height(6.dp)); TextIn(s.name, { s.name = it }) }
    AmountInput(s.amount, { s.amount = it }, C.green, if (s.kind == "self" || s.kind == "gph") "Сколько платит заказчик" else "Сколько приходит", focus = false)
    if (s.kind == "self" || s.kind == "gph") Seg(listOf("Самозанятость · ${s.rate / 100}%", "Договор ГПХ"), if (s.gph) 1 else 0) { s.gph = it == 1 }
    if (s.kind == "self" && !s.gph) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { Chip("Физлица · 4%", s.rate == 400, Modifier.weight(1f)) { s.rate = 400 }; Chip("Компании · 6%", s.rate == 600, Modifier.weight(1f)) { s.rate = 600 } }
    var open by remember { mutableStateOf(false) }
    Drop("Когда", "${s.day} число, каждый месяц") { open = !open }
    if (open) DayGrid(s.day) { s.day = it; open = false }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { T("Сумма бывает разной", 15, 700); Sub("тогда укажите от и до") }
        Toggle(s.varies) { s.varies = !s.varies }
    }
    if (s.varies) TextIn(s.max, { s.max = it }, "наибольшая сумма", number = true, suffix = "₽")
    val a = parseRub(s.amount.replace(" ", "")) ?: 0
    if (a > 0) Well(gap = 6) {
        val gph = s.gph; val self = s.kind == "self" && !gph
        Kv(listOfNotNull("Придёт ${s.day}-го" to money(if (gph) a - pct(a, 1300) else a, true),
            if (self) "Налог ${s.rate / 100}%: отдельный платёж 28-го следующего месяца" to money(-pct(a, s.rate)) else null,
            if (gph) "НДФЛ 13% удержит заказчик" to money(-pct(a, 1300)) else null))
        if (s.varies) Sub("План считает по меньшей сумме; если пришло больше, разница разойдётся при сверке.", size = 12)
    }
}

@Composable
private fun StepBills(st: OnbState) {
    StepHead("Шаг 8 из 10", "Обязательные платежи", "То, что платите каждый месяц. Кредиты на следующем шаге.")
    var editing by remember { mutableStateOf<Int?>(null) }
    var name by remember { mutableStateOf("") }; var amt by remember { mutableStateOf("") }; var day by remember { mutableStateOf("10") }
    fun start(i: Int?, n: String = "") { editing = i ?: -1; val b = i?.let { st.bills[it] }; name = b?.name ?: n; amt = b?.let { amountText(it.amount) } ?: ""; day = "${b?.day ?: 10}" }
    Column {
        st.bills.forEachIndexed { i, b ->
            val c = flowCat(Flow(Date(2000, 1, 1), b.name, b.amount, Flow.Kind.PAYMENT))
            Li(56, onClick = { start(i) }) {
                Box(Modifier.size(36.dp).clip(CircleShape).background(C.raised), contentAlignment = Alignment.Center) { Ic(c.icon, c.color, 18) }
                Column(Modifier.weight(1f)) { T(b.name, 15, 700); Sub("каждый месяц ${b.day}-го") }
                T(money(b.amount), 15, 700)
            }
        }
    }
    if (editing != null) Well(gap = 8) {
        TextIn(name, { name = it }, "Название")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Box(Modifier.weight(1f)) { TextIn(amt, { amt = it }, "Сумма", true, suffix = "₽") }; Box(Modifier.width(110.dp)) { TextIn(day, { day = it }, "Число", true, suffix = "-го") } }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (editing!! >= 0) Btn2("Удалить", red = true, height = 42, size = 14) { st.bills.removeAt(editing!!); editing = null }
            Btn2("Сохранить", height = 42, size = 14) {
                val a = parseRub(amt.replace(" ", "")) ?: 0
                if (a > 0) { val b = Bill(if (editing!! >= 0) st.bills[editing!!].id else "b${st.bills.size}-${name.hashCode()}", name.ifBlank { "Платёж" }, a, day.toIntOrNull()?.coerceIn(1, 31) ?: 10,
                    if (editing!! >= 0) st.bills[editing!!].category else "Дом")
                    if (editing!! >= 0) st.bills[editing!!] = b else st.bills += b }
                editing = null
            }
        }
    } else Row(Modifier.clickable { start(null) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) { Ic("plus", C.accent, 18); T("Добавить", 15, 600, C.accent) }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { listOf("Аренда", "Детский сад").forEach { t -> Pill(t, "plus", height = 40, iconColor = C.accent) { start(null, t) } } }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { listOf("Страховка", "Подписки").forEach { t -> Pill(t, "plus", height = 40, iconColor = C.accent) { start(null, t) } } }
}

@Composable
private fun StepLoans(st: OnbState) {
    StepHead("Шаг 9 из 10", "Кредиты и кредитные карты", "Если кредитов нет, нажмите «Пропустить».")
    var editing by remember { mutableStateOf<Int?>(null) }
    var name by remember { mutableStateOf("") }; var bal by remember { mutableStateOf("") }; var rate by remember { mutableStateOf("") }
    var pay by remember { mutableStateOf("") }; var day by remember { mutableStateOf("25") }; var card by remember { mutableStateOf(false) }; var limit by remember { mutableStateOf("") }
    fun start(i: Int?) {
        editing = i ?: -1; val l = i?.let { st.loans[it] }
        name = l?.name ?: ""; bal = l?.let { amountText(it.balance) } ?: ""; rate = l?.let { "${it.rateBp / 100}" + if (it.rateBp % 100 != 0) ",${(it.rateBp % 100).toString().padStart(2, '0').trimEnd('0')}" else "" } ?: ""
        pay = l?.let { amountText(it.payment) } ?: ""; day = "${l?.day ?: 25}"; card = l != null && st.cards.containsKey(l.name); limit = l?.let { st.cards[it.name] }?.let { amountText(it) } ?: ""
    }
    Column {
        st.loans.forEachIndexed { i, l ->
            val isCard = st.cards.containsKey(l.name)
            Li(56, onClick = { start(i) }) {
                Box(Modifier.size(36.dp).clip(CircleShape).background(C.raised), contentAlignment = Alignment.Center) { Ic(if (isCard) "card" else "bank", if (isCard) C.red else C.muted, 18) }
                Column(Modifier.weight(1f)) {
                    T(l.name, 15, 700)
                    Sub("${l.rateBp / 100},${(l.rateBp % 100).toString().padStart(2, '0').trimEnd('0').ifEmpty { "0" }}% · " + if (isCard) "лимит ${money(st.cards[l.name] ?: 0)}" else "${money(l.payment)} ₽ ${l.day}-го")
                }
                T(money(l.balance), 15, 700)
            }
        }
    }
    if (editing != null) Well(gap = 8) {
        Seg(listOf("Кредит", "Кредитная карта"), if (card) 1 else 0) { card = it == 1 }
        TextIn(name, { name = it }, if (card) "Например, Кредитка" else "Например, Потребкредит")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Box(Modifier.weight(1f)) { TextIn(bal, { bal = it }, if (card) "Долг" else "Остаток долга", true, suffix = "₽") }; Box(Modifier.width(110.dp)) { TextIn(rate, { rate = it }, "Ставка", true, suffix = "%") } }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Box(Modifier.weight(1f)) { TextIn(pay, { pay = it }, if (card) "Мин. платёж" else "Платёж", true, suffix = "₽") }; Box(Modifier.width(110.dp)) { TextIn(day, { day = it }, "Число", true, suffix = "-го") } }
        if (card) TextIn(limit, { limit = it }, "Лимит", true, suffix = "₽")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (editing!! >= 0) Btn2("Удалить", red = true, height = 42, size = 14) { st.cards.remove(st.loans[editing!!].name); st.loans.removeAt(editing!!); editing = null }
            Btn2("Сохранить", height = 42, size = 14) {
                val b = parseRub(bal.replace(" ", "")) ?: 0
                if (b > 0) {
                    val l = Loan(name.ifBlank { if (card) "Кредитка" else "Кредит ${st.loans.size + 1}" }, b, ((parseRub(rate) ?: 0L)).toInt(), parseRub(pay.replace(" ", "")) ?: 0, day.toIntOrNull()?.coerceIn(1, 31) ?: 25)
                    if (editing!! >= 0) { st.cards.remove(st.loans[editing!!].name); st.loans[editing!!] = l } else st.loans += l
                    if (card) st.cards[l.name] = parseRub(limit.replace(" ", "")) ?: 0
                }
                editing = null
            }
        }
    } else Row(Modifier.clickable { start(null) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) { Ic("plus", C.accent, 18); T("Добавить", 15, 600, C.accent) }
    if (st.loans.isNotEmpty()) Column { Lbl("Досрочно в месяц, сверх платежей"); Spacer(Modifier.height(6.dp)); TextIn(st.prepay, { st.prepay = it }, "0", true, suffix = "₽") }
    if (st.loans.isNotEmpty()) Column { Lbl("Начать с"); Spacer(Modifier.height(6.dp)); PrepayFromChips(st.today.ym, st.prepayFrom) { st.prepayFrom = it } }
    InfoBox { T("Достаточно остатка долга, ставки и платежа, график посчитается сам. Можно взять цифры из приложения банка.", 13, color = C.soft) }
}

@Composable
private fun StepAccounts(st: OnbState) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) { T("Сколько денег сейчас", 28, 800); T("На картах, в кошельке, на вкладах. Кредитки уже добавлены.", 15, color = C.muted) }
    if (st.accounts.isEmpty()) { st.accounts += Account("Карта", Account.Kind.OWN, 0); st.accounts += Account("Наличные", Account.Kind.OWN, 0) }
    var editing by remember { mutableStateOf<Int?>(null) }
    var name by remember { mutableStateOf("") }; var amt by remember { mutableStateOf("") }; var sav by remember { mutableStateOf(false) }
    Column {
        st.accounts.forEachIndexed { i, a ->
            val (ic, c) = accIcon(a)
            Li(56, onClick = { editing = i; name = a.name; amt = if (a.balance != 0L) amountText(a.balance) else ""; sav = a.kind == Account.Kind.SAVINGS }) {
                Box(Modifier.size(36.dp).clip(CircleShape).background(C.raised), contentAlignment = Alignment.Center) { Ic(ic, c, 18) }
                Column(Modifier.weight(1f)) { T(a.name, 15, 700); Sub(if (a.kind == Account.Kind.SAVINGS) "накопления" else "свои деньги") }
                T(money(a.balance), 15, 700, if (a.balance == 0L) C.faint else C.text)
            }
        }
    }
    if (editing != null) Well(gap = 8) {
        Seg(listOf("Свои деньги", "Накопления"), if (sav) 1 else 0) { sav = it == 1 }
        TextIn(name, { name = it }, "Название")
        AmountInput(amt, { amt = it }, label = "Сколько сейчас", focus = true)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (editing!! >= 0) Btn2("Удалить", red = true, height = 42, size = 14) { st.accounts.removeAt(editing!!); editing = null }
            Btn2("Сохранить", height = 42, size = 14) {
                val a = Account(name.ifBlank { "Счёт" }, if (sav) Account.Kind.SAVINGS else Account.Kind.OWN, parseRub(amt.replace(" ", "")) ?: 0)
                if (editing!! >= 0) st.accounts[editing!!] = a else st.accounts += a; editing = null
            }
        }
    } else Row(Modifier.clickable { editing = -1; name = ""; amt = ""; sav = false }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) { Ic("plus", C.accent, 18); T("Добавить", 15, 600, C.accent) }
}

/** «План готов» (макет OnbDone). */
@Composable
private fun OnbDone(p: Profile, today: Date, edit: Boolean, onOpen: () -> Unit) {
    val e = remember(p) { Engine(p) }
    val now = remember(p) { e.now(today) }
    Column(Modifier.fillMaxSize().background(C.bg).windowInsetsPadding(WindowInsets.safeDrawing).padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Spacer(Modifier.height(30.dp))
        Box(Modifier.size(64.dp).clip(CircleShape).background(C.okBg), contentAlignment = Alignment.Center) { Ic("check", C.green, 28) }
        T(if (edit) "Данные обновлены" else "План готов", 26, 800)
        Column(Modifier.padding(start = 14.dp)) {
            Sub("На жизнь в ${PREP[now.month.ym.m - 1]} осталось")
            T("${money(now.monthLeft)} ₽", 40, 800)
            Sub(now.parts.indices.filter { !now.closed(it) }.mapIndexed { k, i -> val pp = now.parts[i]; (if (k == 0) "до ${pp.end.d}-го: " else "с ${pp.start.d}-го: ") + money(now.partLeft(i)) }.joinToString(" · ") + " · все платежи уже вычтены", size = 12)
        }
        val next = now.flows.firstOrNull { it.kind == Flow.Kind.INCOME && !e.isTransfer(it) && it.date > today } ?: e.incomes(today.ym.next()).firstOrNull()
        val close = p.loans.indices.mapNotNull { i -> e.loanMonths.firstOrNull { it.balances[i] == 0L }?.ym?.let { p.loans[i].name to it } }.minByOrNull { it.second }
        val narrow = narrowMonth(e.plan, today.ym)
        Column(Modifier.padding(start = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            @Composable fun kv(k: String, v: String) = Row { T(k, 15, modifier = Modifier.width(92.dp)); T(v, 15, 700, modifier = Modifier.weight(1f)) }
            next?.let { kv("Следующие деньги", "${dayMonth(it.date)}, ${it.title.substringBefore(" за").lowercase()} ${money(it.amount)}") }
            close?.let { (n, ym) -> kv("$n закроется", "${MONTHS[ym.m - 1].lowercase()} ${ym.y}") }
            narrow?.takeIf { it != today.ym }?.let { kv("Тонкий месяц", "${monthLow(it)}: откладываем заранее") }
        }
        Note("Премии и отпускные пока «≈»: проверим по первым выплатам. Сверьте остатки через неделю, план станет точнее.", "warn", "info")
        Sub("Цели, подушку и вложения можно настроить потом во вкладке «Цели».", size = 13)
        Spacer(Modifier.weight(1f))
        Btn(if (edit) "Готово" else "Открыть", onClick = onOpen)
    }
}
