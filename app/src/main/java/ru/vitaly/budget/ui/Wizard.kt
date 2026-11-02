@file:OptIn(ExperimentalLayoutApi::class)

package ru.vitaly.budget.ui

import kotlin.math.abs
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.vitaly.budget.data.*
import ru.vitaly.budget.engine.Engine
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.roundToLong

private val stepTitles = listOf("Добро пожаловать", "Счета и остатки", "Работа и зарплата", "Отпуска и отгулы", "Постоянные платежи", "Кредиты и долги", "Накопления", "Досрочка и деньги на жизнь", "Итог")

/** Что из черновика мастера можно сохранить: только без ошибок (незаполненный кредит или зарплата подождут). */
private fun wizardSave(d: AppState, step: Int): AppState {
    val loans = d.loans.filter { l -> l.kind == LoanKind.CARD || (l.balance > 0 && (l.kind == LoanKind.FRIEND || l.payment > 0)) }
    val sal = d.salaries.filter { p -> p.hourly && p.hourlyRate > 0 || p.oklad.any { it.amount > 0 } }
    // долг по кредиткам — в тот же ввод остатков, что и счета (один источник)
    val last = d.snapshots.maxByOrNull { it.date }
    val cards = loans.filter { it.kind == LoanKind.CARD }.associate { it.id to it.balance }
    val snaps = if (last == null || cards.isEmpty()) d.snapshots else d.snapshots.map { if (it === last) it.copy(cardDebts = it.cardDebts + cards) else it }
    return d.copy(loans = loans, salaries = sal, accounts = d.accounts.filter { it.name.isNotBlank() }, bills = d.bills.filter { it.amount > 0 },
        snapshots = snaps, onboarded = false, wizardStep = step)
}

/** Мастер первоначальной настройки. Всё введённое без ошибок сохраняется сразу — можно выйти и продолжить с того же шага. */
@Composable
fun Wizard(vm: AppVM, s0: AppState) {
    var d by remember { mutableStateOf(s0) }
    var step by remember { mutableIntStateOf(s0.wizardStep.coerceIn(0, stepTitles.lastIndex)) }
    LaunchedEffect(d, step) { kotlinx.coroutines.delay(400); vm.update { cur -> if (cur.onboarded) cur else wizardSave(d, step) } }
    var skipAsk by remember { mutableStateOf(false) }
    val today = Engine.today(d)
    BackHandler(enabled = step > 0) { step-- }
    androidx.compose.material3.Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
    Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
            Muted(when (step) { 0 -> "Первоначальная настройка"; stepTitles.lastIndex -> "Настройка завершена"; else -> "Шаг $step из ${stepTitles.size - 2}" })
            Text(stepTitles[step], fontSize = 24.sp, fontWeight = FontWeight.Bold)
            if (step in 1 until stepTitles.size - 1) ProgressBar(step.toFloat() / (stepTitles.size - 2), C.acc, Modifier.padding(top = 6.dp), 5.dp)
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
            Intro(step)
            when (step) {
                0 -> {
                    WStart()
                    if (skipAsk) Card(bg = C.pay.copy(alpha = .12f)) {
                        Text("Пропустить настройку?", fontWeight = FontWeight.Bold)
                        Muted("Тогда счета и остатки, зарплату, постоянные платежи, кредиты и накопления нужно будет ввести самому в соответствующих разделах. Пока их нет, план и сумма на жизнь будут пустыми.")
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                            SecondaryButton("Пройти мастер", Modifier.weight(1f)) { skipAsk = false; step = 1 }
                            PrimaryButton("Пропустить", C.pay, Modifier.weight(1f)) { vm.update { wizardSave(d, 0).copy(onboarded = true) }; vm.tab(0) }
                        }
                    }
                }
                1 -> WAccounts(d, today) { d = it }
                2 -> WWork(vm, d, today) { d = it }
                3 -> WVacations(d, today) { d = it }
                4 -> WBills(d) { d = it }
                5 -> WLoans(d) { d = it }
                6 -> WSavings(d, today) { d = it }
                7 -> { WPrepay(d) { d = it }; WLive(d) { d = it } }
                else -> WDone(d)
            }
            Spacer(Modifier.height(16.dp))
        }
        Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (step == 0) SecondaryButton("Пропустить", Modifier.weight(1f)) { skipAsk = true }
            else SecondaryButton("Назад", Modifier.weight(1f)) { step-- }
            if (step < stepTitles.lastIndex) PrimaryButton(if (step == 0) "Начать" else "Далее", modifier = Modifier.weight(1f)) { step++ }
            else PrimaryButton("Готово", C.live, Modifier.weight(1f)) {
                val x = wizardSave(d, 0).copy(onboarded = true); vm.update { x }; vm.tab(0)
            }
        }
    }
    }
}

private val stepIntro = listOf(
    "",
    "Где лежат твои деньги: карты, накопительные счета, вклады, наличные, кредитки. Впиши остаток на каждом — с этих сумм приложение начнёт считать бюджет.\n\nУ каждого счёта выбери тип. Переключатель: включён — деньги для текущих трат и платежей; выключен — накопления, которые не тратишь (растут по ставке). Копить можно и на обычной карте — через цели на шаге «Накопления».",
    "Откуда приходят деньги. Выбери режим работы и впиши оклад с надбавками — приложение само посчитает аванс и зарплату на каждый месяц с учётом налога, праздников и отпусков.\n\nВнизу видно, сколько придёт на руки. Если сумма не сходится с расчётным листком — поправь оклад или надбавки.",
    "Запланированные отпуска, отгулы и дни за свой счёт. Отпускные приходят заранее, а зарплата за эти дни меньше — приложение учтёт это в доходах.\n\nЕсли не знаешь даты — просто нажми «Далее», отпуска можно добавить позже в рабочем календаре.",
    "Что платишь каждый месяц, кроме кредитов: квартплата, интернет, связь, садик, подписки. Эти деньги приложение заранее отложит из каждой зарплаты.",
    "Все долги: кредиты, ипотека, кредитки, долги знакомым. По ним приложение строит график платежей, считает переплату и дату закрытия.\n\nОстаток — сколько осталось вернуть банку на начало учёта.",
    "Деньги, которые копишь. Счета накоплений не участвуют в бюджете на жизнь.\n\nЦель — накопить сумму к дате (отпуск, ремонт, подушка): приложение будет откладывать нужную часть каждый месяц.",
    "Досрочка — деньги сверх обязательных платежей, которые идут на закрытие кредитов. Чем она больше, тем меньше переплата банку и раньше свобода от долгов — но тем меньше остаётся на жизнь.\n\nДвигай ползунок — внизу сразу видно, сколько останется на жизнь в каждом месяце. Или впиши, сколько нужно на жизнь, и приложение само подберёт досрочку.",
    "",
)

@Composable
private fun Intro(step: Int) {
    val t = stepIntro.getOrNull(step) ?: ""
    if (t.isNotEmpty()) Card(bg = C.acc.copy(alpha = .12f)) { Text(t, style = MaterialTheme.typography.bodyMedium) }
}

@Composable
private fun WStart() {
    Card {
        Text("Приложение помогает:", fontWeight = FontWeight.Bold)
        listOf(
            "📅 видеть деньги по месяцам — доходы, обязательные платежи и сколько свободно на жизнь;",
            "☀ каждый день знать, сколько можно потратить до следующей зарплаты;",
            "🏦 гасить кредиты досрочно с минимальной переплатой;",
            "🌱 после кредитов — копить подушку и капитал.",
        ).forEach { Text(it, modifier = Modifier.padding(top = 6.dp)) }
    }
    Card {
        Text("Займёт 3–5 минут", fontWeight = FontWeight.Bold)
        Muted("Заполни, что знаешь, остальное можно пропустить кнопкой «Далее» и добавить позже. Всё можно поменять в любой момент.")
    }
}

/* ---------- счета ---------- */
private val accKinds = listOf("💳 Карта", "🐷 Накопительный", "🏦 Вклад", "💵 Наличные", "📈 Инвестиции")

@Composable
private fun WAccounts(d: AppState, today: LocalDate, set: (AppState) -> Unit) {
    val snap = d.snapshots.maxByOrNull { it.date }
    // остатки — на выбранную дату (по умолчанию сегодня)
    var balD by remember { mutableStateOf(fmtDmy(snap?.date ?: today.toString())) }
    val balDate = parseDmy(balD)?.takeIf { !it.isAfter(today) } ?: today
    fun setBal(id: String, v: Long) {
        val sn = (snap ?: Snapshot(balDate.toString(), emptyMap())).copy(date = balDate.toString(), created = System.currentTimeMillis(), id = snap?.id?.ifEmpty { null } ?: newId())
        set(d.copy(snapshots = d.snapshots.filter { it.date != snap?.date && it.date != sn.date } + sn.copy(balances = sn.balances + (id to v))))
    }
    fun up(a: Account) = set(d.copy(accounts = d.accounts.map { if (it.id == a.id) a else it }))
    Card {
        var stT by remember { mutableStateOf(fmtMy(d.startMonth)) }
        FieldRow("Вести учёт с месяца (мм.гггг)") { DateText(stT, { t -> stT = t; parseMy(t)?.let { ym -> if (ym.toString() != d.startMonth) set(Defaults.changeStart(d, ym)) } }, Modifier.width(118.dp), "мм.гггг", TextAlign.Center, month = true) }
        Muted("Обычно — текущий месяц. Можно начать раньше, например с января, чтобы видеть весь год: тогда остатки кредитов указывай на начало этого месяца. Прошлые месяцы в таблице «Месяцы» будут свёрнуты.")
    }
    Card {
        FieldRow("Остатки на дату") { DateText(balD, { t -> balD = t; parseDmy(t)?.takeIf { !it.isAfter(today) }?.let { nd -> snap?.let { sn -> set(d.copy(snapshots = d.snapshots.filter { it.date != sn.date && it.date != nd.toString() } + sn.copy(date = nd.toString()))) } } }, Modifier.width(144.dp), align = TextAlign.Center) }
        Muted("Обычно сегодня. Можно указать другой день, например из выписки, — на конец этого дня.")
    }
    d.accounts.forEach { a ->
        Card {
            Row(verticalAlignment = Alignment.CenterVertically) {
                key(a.id) { TextFieldY(a.name, { n -> up(a.copy(name = n)) }, Modifier.weight(1f)) }
                Spacer(Modifier.width(8.dp))
                key(a.id) { MoneyField(snap?.balances?.get(a.id), { v -> setBal(a.id, v ?: 0) }, width = 120.dp) }
                Spacer(Modifier.width(6.dp))
                Pill("✕", C.res) { set(d.copy(accounts = d.accounts.filter { it.id != a.id })) }
            }
            FlowRow(Modifier.padding(top = 4.dp)) { accKinds.forEachIndexed { i, t ->
                val kind = listOf(AccountKind.CARD, AccountKind.SAVINGS, AccountKind.DEPOSIT, AccountKind.CASH, AccountKind.INVEST)[i]
                ChipSel(t, a.kind == kind) { up(a.copy(kind = kind, inBudget = if (kind == AccountKind.DEPOSIT || kind == AccountKind.INVEST) false else a.inBudget)) }
            } }
            if (a.kind != AccountKind.CARD && a.kind != AccountKind.CASH) FieldRow("Ставка, % годовых") { key(a.id) { NumField(a.ratePct, { up(a.copy(ratePct = it)) }, 80.dp) } }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(if (a.inBudget) "Деньги для текущих трат" else "Накопления — не трачу", fontSize = 13.sp)
                    Muted(if (a.inBudget) "идут на платежи и «на жизнь»" else "не участвуют в бюджете, растут по ставке")
                }
                Switch(a.inBudget, { v -> up(a.copy(inBudget = v)) })
            }
        }
    }
    SecondaryButton("+ Счёт") { set(d.copy(accounts = d.accounts + Account(newId(), "Новый счёт", "", AccountKind.CARD, d.accounts.size))) }

    // кредитные карты — это и счёт (с них тратишь), и долг
    Text("Кредитные карты", fontWeight = FontWeight.Bold, fontSize = 17.sp, modifier = Modifier.padding(top = 14.dp, start = 4.dp))
    Muted("С кредитки можно тратить, но это долг: приложение посчитает обязательные платежи и проценты, если не уложишься в льготный период.", Modifier.padding(4.dp))
    fun upL(l: Loan) = set(d.copy(loans = d.loans.map { if (it.id == l.id) l else it }))
    d.loans.filter { it.kind == LoanKind.CARD }.forEach { l ->
        Card {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("💳", fontSize = 20.sp); Spacer(Modifier.width(6.dp))
                key(l.id) { TextFieldY(l.name, { upL(l.copy(name = it)) }, Modifier.weight(1f)) }
                Spacer(Modifier.width(6.dp))
                Pill("✕", C.res) { set(d.copy(loans = d.loans.filter { it.id != l.id })) }
            }
            FieldRow("Кредитный лимит") { key(l.id) { MoneyField(l.limit, { upL(l.copy(limit = it ?: 0)) }, width = 130.dp) } }
            if (l.limit > 0) {
                FieldRow("Доступно сейчас") { key(l.id, l.limit) { MoneyField((l.limit - l.balance).coerceAtLeast(0), { v -> upL(l.copy(balance = (l.limit - (v ?: 0)).coerceAtLeast(0))) }, width = 130.dp) } }
                Muted("долг = лимит − доступно = ${money(l.balance)} ₽")
            } else FieldRow("Долг сейчас") { key(l.id) { MoneyField(l.balance, { upL(l.copy(balance = it ?: 0)) }, width = 130.dp) } }
            FieldRow("Ставка после льготного периода, %") { key(l.id) { NumField(l.ratePct, { upL(l.copy(ratePct = it)) }, 80.dp) } }
            FieldRow("Обязательный платёж списывается, число") { key(l.id) { IntField(l.day, { upL(l.copy(day = it.coerceIn(1, 31))) }) } }
            FieldRow("Обязательный платёж, % от долга") { key(l.id) { NumField(l.minPct, { upL(l.copy(minPct = it)) }, 80.dp) } }
            FieldRow("Льготный период, дней") { key(l.id) { IntField(l.graceDays, { upL(l.copy(graceDays = it.coerceIn(0, 400))) }) } }
            var gs by remember(l.id) { mutableStateOf(fmtDmy(l.graceStart)) }
            FieldRow("начался (дд.мм.гггг)") { DateText(gs, { t -> gs = t; parseDmy(t)?.let { upL(l.copy(graceStart = it.toString())) } }, Modifier.width(144.dp), "дд.мм.гггг", TextAlign.Center) }
            graceEnd(l)?.let { Muted("без процентов до ${dy(it)}", color = C.live) }
        }
    }
    SecondaryButton("+ Кредитная карта") { set(d.copy(loans = d.loans + Loan(newId(), "Кредитка", LoanKind.CARD, 0, 25.0, 0, 25, d.accounts.firstOrNull { it.inBudget }?.id ?: "", graceDays = 100))) }
}

/* ---------- работа ---------- */
@Composable
private fun WWork(vm: AppVM, d: AppState, today: LocalDate, set: (AppState) -> Unit) {
    val p = d.salaries.firstOrNull()
    if (p == null) {
        Card {
            Text("Зарплаты пока нет", fontWeight = FontWeight.Bold)
            Muted("Добавь работу — приложение само посчитает аванс и зарплату по дням выплат. Если доход нерегулярный, пропусти шаг и вноси доходы кнопкой «+».")
            PrimaryButton("+ Добавить работу") {
                set(d.copy(salaries = listOf(SalaryProfile(newId(), "Основная работа", listOf(OkladStep(YearMonth.from(today).toString(), 0)), rkPct = 0.0, snPct = 0.0, accountId = d.accounts.firstOrNull { it.inBudget }?.id ?: ""))))
            }
        }
        return
    }
    fun up(x: SalaryProfile) = set(d.copy(salaries = d.salaries.map { if (it.id == x.id) x else it }))
    Card {
        Text("Режим работы", fontWeight = FontWeight.Bold)
        FlowRow(Modifier.padding(top = 4.dp)) { ScheduleKind.entries.forEach { k -> ChipSel(k.title, p.schedule == k) { up(p.copy(schedule = k)) } } }
        Muted(p.schedule.hint)
        if (p.schedule == ScheduleKind.SHIFT || p.schedule == ScheduleKind.ROTATION) {
            FieldRow("Работаю дней подряд") { IntField(p.shiftOn, { up(p.copy(shiftOn = it.coerceIn(1, 90))) }) }
            FieldRow("Отдыхаю дней подряд") { IntField(p.shiftOff, { up(p.copy(shiftOff = it.coerceIn(0, 90))) }) }
            FieldRow("Часов в смене") { NumField(p.shiftHours, { up(p.copy(shiftHours = it)) }, 70.dp) }
            Muted("Ночные часы, первый день цикла и надбавку за вахту можно уточнить потом в «Доходах».")
        }
    }
    Card {
        val cur = Salary0.okladNow(p, today)
        Text("Оклад в месяц, до налога", fontWeight = FontWeight.Bold)
        FieldRow("Сейчас") { MoneyField(cur, { v -> up(p.copy(oklad = p.oklad.dropLast(1) + (p.oklad.lastOrNull() ?: OkladStep(YearMonth.from(today).toString(), 0)).copy(amount = v ?: 0))) }, width = 130.dp) }
        var adv by remember { mutableStateOf(p.rkPct + p.snPct > 0) }
        Row(Modifier.fillMaxWidth().clickable { adv = !adv }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Дополнительно: районный и северные", Modifier.weight(1f), fontSize = 14.sp, color = C.acc)
            Text(if (adv) "▲" else "▼", color = C.acc)
        }
        if (adv) {
            FieldRow("Районный коэффициент, %") { NumField(p.rkPct, { up(p.copy(rkPct = it)) }) }
            FieldRow("Северная надбавка, %") { NumField(p.snPct, { up(p.copy(snPct = it)) }) }
        }
        FieldRow("Аванс приходит, число") { IntField(p.advanceDay, { up(p.copy(advanceDay = it.coerceIn(1, 31))) }) }
        FieldRow("Зарплата за месяц приходит, число") { IntField(p.salaryDay, { up(p.copy(salaryDay = it.coerceIn(1, 31))) }) }
        Muted("На карту", Modifier.padding(top = 6.dp, bottom = 4.dp))
        FlowRow { d.accounts.forEach { a -> ChipSel(a.name, a.id == p.accountId) { up(p.copy(accountId = a.id)) } } }
    }
    Card { BonusEditor(p.bonuses, p.rkPct + p.snPct > 0) { up(p.copy(bonuses = it)) } }
    val cal = ru.vitaly.budget.engine.WorkCal(d.holidays, d.workSaturdays)
    val ym = YearMonth.from(today)
    val (months, _) = ru.vitaly.budget.engine.Salary.calc(p, d.events, cal, ym, ym.plusMonths(2), true, d.tax)
    Card {
        Text("Получится на руки", fontWeight = FontWeight.Bold)
        val k = (p.rkPct + p.snPct) / 100
        val okl = Salary0.okladNow(p, today)
        val full = (okl * (1 + k) * (1 - (d.tax.main.firstOrNull()?.ratePct ?: 0.0) / 100)).roundToLong()
        Big(rub(full), 26, C.live)
        Muted("в обычный полный месяц: оклад ${money(okl)}${if (k > 0) " × ${pct(1 + k)} (с надбавками)" else ""} − налог ${pct(d.tax.main.firstOrNull()?.ratePct ?: 0.0)}%")
        Muted("Почему по месяцам сумма плавает:\n• аванс приходит за первую половину этого месяца, а остаток — за весь месяц уже в следующем; поэтому в месяце приходит «остаток за прошлый + аванс за текущий»;\n• в январе и мае аванс меньше — в первой половине месяца много праздников;\n• зарплату за декабрь часто платят до Нового года — тогда в январе приходит только аванс;\n• в отпуске зарплата меньше, а отпускные приходят заранее, за 3 дня до отпуска;\n• когда доход с начала года превысит ${money(d.tax.main.firstOrNull()?.upTo ?: 0)} ₽, налог станет выше;\n• премии приходят в отдельные месяцы.\nВсё это приложение учитывает само — по рабочему календарю, отпускам и премиям.", Modifier.padding(top = 8.dp))
    }
}

object Salary0 {
    fun okladNow(p: SalaryProfile, today: LocalDate) = ru.vitaly.budget.engine.Salary.okladAt(p, YearMonth.from(today))
}

/* ---------- отпуска ---------- */
@Composable
private fun WVacations(d: AppState, today: LocalDate, set: (AppState) -> Unit) {
    val prof = d.salaries.firstOrNull()
    val cal = ru.vitaly.budget.engine.WorkCal(d.holidays, d.workSaturdays)
    val names = EventKind.entries.map { it.title }
    if (prof != null) Card {
        Text("Ежегодный оплачиваемый отпуск", fontWeight = FontWeight.Bold)
        FieldRow("дней в год") { IntField(prof.vacationDays, { v -> set(d.copy(salaries = d.salaries.map { if (it.id == prof.id) it.copy(vacationDays = v.coerceIn(0, 120)) else it })) }) }
        val y = today.year
        val used = d.events.filter { it.kind == EventKind.VACATION && (it.profileId == prof.id || it.profileId.isEmpty()) }.sumOf { e ->
            runCatching { ru.vitaly.budget.engine.Salary.vacation(prof, e, cal, events = d.events).let { v -> if (LocalDate.parse(e.from).year == y) v.paidDays else 0 } }.getOrDefault(0)
        }
        Muted("Обычно 28 дней, на Крайнем Севере и в приравненных местностях больше. В $y году запланировано $used, осталось ${(prof.vacationDays - used).coerceAtLeast(0)}.")
    }
    d.events.filter { runCatching { !LocalDate.parse(it.to).isBefore(today.minusMonths(1)) }.getOrDefault(true) }.sortedBy { it.from }.forEach { e ->
        Card {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${names[e.kind.ordinal]} · ${fmtDmy(e.from)} – ${fmtDmy(e.to)}", Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                Pill("✕", C.res) { set(d.copy(events = d.events.filter { it.id != e.id })) }
            }
            if ((e.kind == EventKind.VACATION || e.kind == EventKind.SICK) && prof != null) runCatching { ru.vitaly.budget.engine.Salary.vacation(prof, e, cal, events = d.events) }.getOrNull()?.let { v ->
                Muted("${v.paidDays} оплачиваемых дней · отпускные ≈ ${money(v.net)} ₽, придут ${d(v.payDate)}")
            }
        }
    }
    Card {
        Text("Добавить", fontWeight = FontWeight.Bold)
        var kind by remember { mutableIntStateOf(0) }
        var f by remember { mutableStateOf("") }
        var t by remember { mutableStateOf("") }
        FlowRow(Modifier.padding(top = 4.dp)) { names.forEachIndexed { i, n -> ChipSel(n, kind == i) { kind = i } } }
        FieldRow("с (дд.мм.гггг)") { DateText(f, { f = it }, Modifier.width(144.dp), "дд.мм.гггг", TextAlign.Center) }
        FieldRow("по (включительно)") { DateText(t, { t = it }, Modifier.width(144.dp), "дд.мм.гггг", TextAlign.Center) }
        PrimaryButton("Добавить") {
            val a = parseDmy(f); val b = parseDmy(t)
            if (a != null && b != null && !b.isBefore(a)) {
                set(d.copy(events = d.events + WorkEvent(newId(), EventKind.entries[kind], a.toString(), b.toString(), profileId = prof?.id ?: "")))
                f = ""; t = ""
            }
        }
        Muted("Праздники внутри отпуска не оплачиваются и продлевают его. После мастера всё это удобно править в рабочем календаре.")
    }
}

/* ---------- постоянные платежи ---------- */
@Composable
private fun WBills(d: AppState, set: (AppState) -> Unit) {
    Muted("Квартплата, интернет, связь, садик, подписки — всё, что платишь каждый месяц, кроме кредитов.", Modifier.padding(4.dp))
    d.bills.forEach { b ->
        Card {
            Row(verticalAlignment = Alignment.CenterVertically) {
                key(b.id) { TextFieldY(b.name, { n -> set(d.copy(bills = d.bills.map { if (it.id == b.id) it.copy(name = n) else it })) }, Modifier.weight(1f)) }
                Spacer(Modifier.width(6.dp))
                key(b.id) { MoneyField(b.amount, { v -> set(d.copy(bills = d.bills.map { if (it.id == b.id) it.copy(amount = v ?: 0) else it })) }, width = 100.dp) }
                Spacer(Modifier.width(6.dp))
                Pill("✕", C.res) { set(d.copy(bills = d.bills.filter { it.id != b.id })) }
            }
            FieldRow("Число месяца") { key(b.id) { IntField(b.day, { v -> set(d.copy(bills = d.bills.map { if (it.id == b.id) it.copy(day = v.coerceIn(1, 31)) else it })) }) } }
        }
    }
    Muted("Добавить:", Modifier.padding(4.dp))
    FlowRow {
        listOf("🏠" to "Квартплата", "🌐" to "Интернет", "📱" to "Связь", "🧒" to "Детский сад", "📺" to "Подписки", "🚗" to "Бензин").forEach { (e, n) ->
            ChipSel("$e $n", false) { set(d.copy(bills = d.bills + Bill(newId(), n, e, 0, 10, d.accounts.firstOrNull { it.inBudget }?.id ?: ""))) }
        }
        ChipSel("+ другое", false) { set(d.copy(bills = d.bills + Bill(newId(), "Платёж", "🧾", 0, 10, d.accounts.firstOrNull { it.inBudget }?.id ?: ""))) }
    }
}

/* ---------- кредиты ---------- */
@Composable
private fun WLoans(d: AppState, set: (AppState) -> Unit) {
    fun up(l: Loan) = set(d.copy(loans = d.loans.map { if (it.id == l.id) l else it }))
    Muted("Остаток — на любую дату, например из приложения банка. Приложение само пересчитает его на начало учёта по графику платежей.", Modifier.padding(4.dp))
    Muted("Кредитные карты — на шаге «Счета».", Modifier.padding(4.dp))
    d.loans.filter { it.kind != LoanKind.CARD }.forEach { l ->
        Card {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(when (l.kind) { LoanKind.CREDIT -> "🏦"; LoanKind.MORTGAGE -> "🏠"; LoanKind.CARD -> "💳"; LoanKind.FRIEND -> "🤝" }, fontSize = 20.sp)
                Spacer(Modifier.width(6.dp))
                key(l.id) { TextFieldY(l.name, { up(l.copy(name = it)) }, Modifier.weight(1f)) }
                Spacer(Modifier.width(6.dp))
                Pill("✕", C.res) { set(d.copy(loans = d.loans.filter { it.id != l.id })) }
            }
            FlowRow(Modifier.padding(top = 4.dp)) { listOf("Кредит", "Ипотека", "Кредитка", "Долг человеку").forEachIndexed { i, t -> if (i != 2) ChipSel(t, l.kind.ordinal == i) { up(l.copy(kind = LoanKind.entries[i])) } } }
            FieldRow(if (l.kind == LoanKind.CARD) "Долг по карте" else "Остаток долга") { key(l.id) { MoneyField(l.balance, { up(l.copy(balance = it ?: 0)) }, width = 130.dp) } }
            if (l.kind != LoanKind.CARD) FieldRow("Остаток на дату") { DateText(fmtDmy(l.balanceDate ?: "${d.startMonth}-01"), { t -> up(l.copy(balanceDate = parseDmy(t)?.toString())) }, Modifier.width(130.dp)) }
            if (l.kind != LoanKind.FRIEND) FieldRow("Ставка, %") { key(l.id) { NumField(l.ratePct, { up(l.copy(ratePct = it)) }, 80.dp) } }
            if (l.kind == LoanKind.CARD) {
                FieldRow("Кредитный лимит") { key(l.id) { MoneyField(l.limit, { up(l.copy(limit = it ?: 0)) }, width = 130.dp) } }
                FieldRow("Льготный период, дней") { key(l.id) { IntField(l.graceDays, { up(l.copy(graceDays = it.coerceIn(0, 400))) }) } }
                Muted(graceEnd(l)?.let { "без процентов до ${dy(it)}" } ?: "начало льготного периода — в карточке кредитки")
            } else {
                FieldRow("Платёж в месяц") { key(l.id) { MoneyField(l.payment, { up(l.copy(payment = it ?: 0)) }) } }
                FieldRow("Число платежа") { key(l.id) { IntField(l.day, { up(l.copy(day = it.coerceIn(1, 31))) }) } }
                val n = Engine.nper(l.balance.toDouble(), l.ratePct, l.payment.toDouble())
                if (l.balance > 0 && l.payment > 0) Muted(if (n >= 600) "платёж не покрывает проценты" else "по графику закроется в ${monthName(YearMonth.parse(d.startMonth).plusMonths(n - 1L)).lowercase()}")
            }
        }
    }
    SecondaryButton("+ Кредит или долг") { set(d.copy(loans = d.loans + Loan(newId(), "Кредит", LoanKind.CREDIT, 0, 0.0, 0, 15, d.accounts.firstOrNull { it.inBudget }?.id ?: ""))) }
}

/* ---------- накопления ---------- */
@Composable
private fun WSavings(d: AppState, today: LocalDate, set: (AppState) -> Unit) {
    val sav = d.accounts.filter { !it.inBudget }
    val snap = d.snapshots.maxByOrNull { it.date }
    Card {
        Text("Счета накоплений", fontWeight = FontWeight.Bold)
        if (sav.isEmpty()) Muted("Нет. Вклад или накопительный счёт можно добавить на шаге «Счета» (выключив «на текущие траты») или позже в «Капитале».")
        sav.forEach { a -> KV(a.name, money(snap?.balances?.get(a.id) ?: 0)) }
    }
    Card {
        Text("Цели", fontWeight = FontWeight.Bold)
        Muted("Накопить к дате: отпуск, ремонт, подушка. Приложение будет откладывать нужную сумму каждый месяц.")
        d.funds.forEach { f ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
                key(f.id) { TextFieldY(f.name, { n -> set(d.copy(funds = d.funds.map { if (it.id == f.id) it.copy(name = n) else it })) }, Modifier.weight(1f), "на что") }
                Spacer(Modifier.width(6.dp))
                key(f.id) { MoneyField(f.target, { v -> set(d.copy(funds = d.funds.map { if (it.id == f.id) it.copy(target = v ?: 0) else it })) }, width = 100.dp) }
                Spacer(Modifier.width(6.dp))
                Pill("✕", C.res) { set(d.copy(funds = d.funds.filter { it.id != f.id })) }
            }
            var dl by remember(f.id) { mutableStateOf(f.deadline?.let { fmtMy(it) } ?: "") }
            FieldRow("к месяцу (мм.гггг)") { DateText(dl, { t -> dl = t; parseMy(t)?.let { ym -> set(d.copy(funds = d.funds.map { if (it.id == f.id) it.copy(deadline = ym.toString()) else it })) } }, Modifier.width(118.dp), "мм.гггг", TextAlign.Center, month = true) }
        }
        SecondaryButton("+ Цель") {
            set(d.copy(funds = d.funds + Fund(newId(), "", "🎯", 0, deadline = YearMonth.from(today).plusMonths(12).toString(), accountId = d.accounts.firstOrNull { it.inBudget }?.id ?: "")))
        }
    }
}

/* ---------- досрочка ---------- */
private val strategyText = listOf(
    "Сначала самые дорогие" to "Досрочка идёт в кредит с самой высокой ставкой, пока он не закроется, потом в следующий по ставке. Каждый рубль гасит самые «дорогие» проценты — поэтому переплата банкам почти всегда минимальная. Минус: если дорогой кредит большой, первые кредиты закрываются не скоро.",
    "Сначала самые маленькие" to "Досрочка идёт в кредит с самым маленьким остатком. Кредиты закрываются быстро один за другим, и их платежи освобождаются — это мотивирует и уменьшает число платежей. Переплата обычно чуть больше, чем при «сначала дорогие».",
    "Больше платёж на рубль долга" to "Первым гасится кредит, у которого платёж большой относительно остатка. Закрыв его, ты сразу освобождаешь много денег в месяц — удобно, если важнее быстро снизить ежемесячную нагрузку.",
)

@Composable
fun WPrepay(d0: AppState, set: (AppState) -> Unit) {
    val credits = d0.loans.filter { it.kind == LoanKind.CREDIT || it.kind == LoanKind.FRIEND }
    val all = d0.loans.filter { it.kind != LoanKind.CARD }
    if (all.isEmpty()) { Card { Text("Кредитов нет — досрочка не нужна 🎉", fontWeight = FontWeight.Bold); Muted("Кредиты добавляются в «Долги → + Добавить долг».") }; return }
    val fresh = d0.strategies.isEmpty()
    val d = if (fresh) {
        val ordered = credits.sortedByDescending { it.ratePct }
        d0.copy(strategies = listOf(Strategy("snow", "Досрочка", "❄", 10_000, null, true)),
            loans = d0.loans.map { l -> val i = ordered.indexOfFirst { it.id == l.id }; if (i >= 0) l.copy(strategyId = "snow", priority = i + 1) else l })
    } else d0
    LaunchedEffect(Unit) { if (fresh) set(d) }
    val st = d.strategies.first()
    // какие кредиты гасить досрочно
    Card {
        Text("Какие кредиты гасить досрочно", fontWeight = FontWeight.Bold)
        all.forEach { l0 ->
            val l = d.loans.first { it.id == l0.id }
            val on = l.strategyId == st.id && l.priority > 0
            Row(Modifier.fillMaxWidth().clickable {
                set(d.copy(loans = d.loans.map { x ->
                    if (x.id != l.id) x else if (on) x.copy(strategyId = null, priority = 0)
                    else x.copy(strategyId = st.id, priority = (d.loans.filter { it.strategyId == st.id }.maxOfOrNull { it.priority } ?: 0) + 1)
                }))
            }, verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.material3.Checkbox(on, null)
                Column(Modifier.weight(1f)) { Text(l.title); Muted("${money(l.balance)} ₽ · платёж ${money(l.payment)}") }
            }
        }
    }
    if (d.loans.none { it.strategyId == st.id && it.priority > 0 }) { Muted("Отметь хотя бы один кредит.", Modifier.padding(4.dp)); return }
    val free = remember(d.loans, d.bills, d.salaries, d.otherIncomes) {
        val z = d.copy(strategies = d.strategies.map { it.copy(monthly = 0) })
        val rr = Engine.compute(z)
        val from = st0Month(d, rr)
        val ms = rr.months.drop(from).take(12)
        // «обычный месяц» (медиана), как и для денег на жизнь: свободно = доход − платежи − постоянные − покупки по плану
        ms.map { it.income - it.loanPay - it.bills - it.plans }.sorted().let { if (it.isEmpty()) 0L else it[it.size / 2] }
    }
    val maxV = (free / 1000 * 1000).coerceAtLeast(2000)
    val ids = d.loans.filter { it.strategyId == st.id && it.priority > 0 }.sortedBy { it.priority }
    val curOrder = ids.map { it.id }
    val variants = remember(d.loans, st.monthly, st.startMonth, st.snowball) {
        listOf(
            ids.sortedByDescending { it.ratePct },
            ids.sortedBy { it.balance },
            ids.sortedByDescending { if (it.balance > 0) it.payment.toDouble() / it.balance else 0.0 },
        ).map { o -> o.map { it.id } to Engine.orderScenario(d, st.id, o.map { it.id }) }
    }
    val customRes = remember(d.loans, st.monthly, st.startMonth, st.snowball) { Engine.orderScenario(d, st.id, curOrder) }
    val isCustom = variants.none { it.first == curOrder }
    val bestIdx = variants.indices.minByOrNull { variants[it].second.first } ?: 0
    Card {
        Text("Досрочка в месяц", fontWeight = FontWeight.Bold)
        // снежный ком: платежи уже закрытых кредитов прибавились к досрочке — ползунок показывает её сегодняшний размер
        val rNow = remember(d) { Engine.compute(d) }
        val mNow = rNow.now.period.m
        val freedAll = rNow.sim.freed.getOrNull(mNow)?.get(st.id) ?: 0L
        val freedNow = if (st.snowball) (freedAll - st.snowBase).coerceAtLeast(0) else 0L
        val eff = st.monthly + freedNow
        val top = maxOf(maxV, eff)
        Big(rub(eff), 26)
        if (freedNow > 0) Muted("сейчас: ${money(st.monthly)} + ${money(freedNow)} — платежи закрытых и уменьшенных кредитов (снежный ком). Каждый месяц сумма обновляется сама.")
        var sl by remember(eff) { mutableFloatStateOf(eff.toFloat().coerceIn(1000f, top.toFloat())) }
        TickSlider(sl, 1000f, top.toFloat(), { sl = ((it / 1000).roundToLong() * 1000).toFloat() }) {
            // выбранная сумма — ровно столько с этого месяца; дальше прибавляется только то, что освободится потом
            set(d.copy(strategies = d.strategies.map { if (it.id == st.id) it.copy(monthly = sl.toLong(), snowBase = if (st.snowball) freedAll else 0L) else it }))
        }
        Row { Muted("1 000", Modifier.weight(1f)); Muted("засечки — 10, 20, 30… тыс", Modifier.weight(2f)); Muted(money(top)) }
        Muted("Максимум — ${money(maxV)} ₽: столько в обычный месяц остаётся от дохода после платежей по кредитам, постоянных расходов и покупок по плану (с месяца начала досрочки). Досрочка + деньги на жизнь ≈ этой сумме. Ниже видно, сколько останется на жизнь.")
        var stT by remember { mutableStateOf(st.startMonth?.let { fmtMy(it) } ?: "") }
        FieldRow("Начать с месяца (мм.гггг)") { DateText(stT, { t -> stT = t; set(d.copy(strategies = d.strategies.map { if (it.id == st.id) it.copy(startMonth = parseMy(t)?.toString()) else it })) }, Modifier.width(118.dp), "сразу", TextAlign.Center, month = true) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Text("Снежный ком"); Muted("когда кредит закрыт, его платёж добавляется к досрочке — она растёт сама") }
            Switch(st.snowball, { v -> set(d.copy(strategies = d.strategies.map { if (it.id == st.id) it.copy(snowball = v) else it })) })
        }
    }
    val opts = remember(d.loans, st.startMonth, st.snowball, maxV) {
        (listOf(0L) + (10_000L..maxV step 10_000L).toList()).map { it to Engine.scenario(d, st.id, it) }
    }
    Card {
        Text("Что даёт досрочка", fontWeight = FontWeight.Bold)
        Muted("Переплата процентами по кредитам из плана и месяц, когда закроется последний. Нажми на строку, чтобы выбрать сумму.")
        val mx = opts.maxOf { it.second.first }.coerceAtLeast(1)
        opts.forEach { (m, res) ->
            val on = m == st.monthly
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()
                .then(if (m > 0) Modifier.clickable { set(d.copy(strategies = d.strategies.map { if (it.id == st.id) it.copy(monthly = m, snowBase = if (st.snowball) (Engine.compute(d).let { rr -> rr.sim.freed.getOrNull(rr.now.period.m)?.get(st.id) } ?: 0L) else 0L) else it })) } else Modifier)
                .background(if (on) C.acc.copy(alpha = .12f) else androidx.compose.ui.graphics.Color.Transparent).padding(vertical = 4.dp)) {
                Text(if (m == 0L) "без досрочки" else "${m / 1000} тыс/мес", modifier = Modifier.width(96.dp), fontSize = 13.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal)
                Box(Modifier.weight(1f)) { ProgressBar(res.first.toFloat() / mx, if (m == 0L) C.pay else C.pre, height = 12.dp) }
                Text(" ${thousands(res.first)}", fontSize = 12.sp, modifier = Modifier.width(76.dp), textAlign = TextAlign.End)
                Text(res.second?.let { " " + monthShort(it) } ?: " —", fontSize = 12.sp, modifier = Modifier.width(60.dp), textAlign = TextAlign.End)
            }
        }
    }
    Card {
        Text("В каком порядке гасить", fontWeight = FontWeight.Bold)
        Muted("Досрочка идёт в один кредит, пока он не закроется, потом в следующий. От порядка зависят переплата и то, как быстро освобождаются платежи.")
        variants.forEachIndexed { i, (o, res) ->
            val on = o == curOrder
            Card(border = if (on) C.acc else null, bg = if (on) C.acc.copy(alpha = .08f) else null, onClick = { set(d.copy(loans = d.loans.map { l -> val k = o.indexOf(l.id); if (k >= 0) l.copy(priority = k + 1) else l })) }) {
                Text((if (on) "◉ " else "○ ") + strategyText[i].first + if (i == bestIdx) "  ★ выгоднее всего" else "", fontWeight = FontWeight.Bold)
                Muted(strategyText[i].second)
                Text("Переплата ${money(res.first)}" + (res.second?.let { " · всё закрыто к ${monthName(it).lowercase()}" } ?: ""), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 4.dp))
                Muted("Порядок: " + o.mapNotNull { id -> d.loans.firstOrNull { it.id == id }?.title }.joinToString(" → "))
            }
        }
        if (isCustom) Card(border = C.acc, bg = C.acc.copy(alpha = .08f)) {
            Text("◉ Свой порядок", fontWeight = FontWeight.Bold)
            Muted("Порядок, заданный вручную: " + curOrder.mapNotNull { id -> d.loans.firstOrNull { it.id == id }?.title }.joinToString(" → "))
            Text("Переплата ${money(customRes.first)}" + (customRes.second?.let { " · всё закрыто к ${monthName(it).lowercase()}" } ?: ""), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 4.dp))
            val diff = customRes.first - variants[bestIdx].second.first
            if (diff > 0) Muted("на ${money(diff)} ₽ дороже лучшего варианта", color = C.bill)
        }
        var edit by remember { mutableStateOf(false) }
        SecondaryButton(if (edit) "Готово" else "Задать свой порядок") { edit = !edit }
        if (edit) {
            Muted("Стрелками поставь кредиты в нужном порядке: первый — тот, куда пойдёт досрочка сначала.")
            ids.forEachIndexed { i, l ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 3.dp)) {
                    Text("${i + 1}. ${l.title}", Modifier.weight(1f))
                    fun move(to: Int) { val o = curOrder.toMutableList().apply { add(to, removeAt(i)) }; set(d.copy(loans = d.loans.map { x -> val k = o.indexOf(x.id); if (k >= 0) x.copy(priority = k + 1) else x })) }
                    if (i > 0) Pill("↑", C.acc) { move(i - 1) }
                    Spacer(Modifier.width(4.dp))
                    if (i < ids.lastIndex) Pill("↓", C.acc) { move(i + 1) }
                }
            }
        }
    }
}

/* ---------- на жизнь (тот же шаг) ---------- */
@Composable
fun WLive(d: AppState, set: (AppState) -> Unit) {
    val r = remember(d) { Engine.compute(d) }
    val ms = r.months.drop(r.now.period.m).take(12)
    // здесь — только то, что остаётся от дохода месяца (без запаса на счетах): так видно, как досрочка меняет сумму
    val lv = ms.map { flowLive(it) }
    val typical = lv.sorted().let { if (it.isEmpty()) 0L else it[it.size / 2] }
    val typIncome = ms.map { it.income }.sorted().let { if (it.isEmpty()) 0L else it[it.size / 2] }
    Card {
        Text("Останется на жизнь", fontWeight = FontWeight.Bold)
        Muted("в обычный месяц — около ${money(typical)} ₽")
        LabeledBars(lv, ms.map { it.ym })
        Muted("Это деньги на еду, транспорт, развлечения — из дохода месяца после платежей, досрочки, целей и покупок по плану. Запас, который уже лежит на счетах, приложение потом добавит сверху, распределив по месяцам.")
        val low = ms.filter { flowLive(it) < typical * 0.85 }
        if (low.isNotEmpty()) {
            Text("Почему в некоторых месяцах меньше", fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp))
            low.forEach { m ->
                val reasons = buildList {
                    m.periods.flatMap { it.items }.filter { it.kind == ru.vitaly.budget.engine.ItemKind.PLAN }.forEach { add("${it.emoji} ${it.title} ${money(it.amount)}") }
                    if (m.income < typIncome * 0.9) add("доход меньше обычного на ${money(typIncome - m.income)} (отпуск, праздники или выплата в другом месяце)")
                    if (m.prepay > st0(d) && m.prepay > 0) add("досрочка больше обычной")
                }
                Text("${monthName(m.ym)}: ${money(flowLive(m))}", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 4.dp))
                Muted(if (reasons.isEmpty()) "на этот месяц приходятся крупные платежи следующих месяцев" else reasons.joinToString("; "))
            }
            Muted("В приложении такие просадки сглаживаются: оно заранее откладывает на крупные траты и бедные месяцы из соседних, поэтому просадка распределяется на несколько месяцев, а не случается внезапно.", Modifier.padding(top = 4.dp))
        }
    }
    val st = d.strategies.firstOrNull()
    if (st != null) Card {
        Text("Подобрать досрочку под нужную сумму", fontWeight = FontWeight.Bold)
        var want by remember(typical) { mutableStateOf<Long?>(typical) }
        FieldRow("на жизнь в обычный месяц") { MoneyField(want, { want = it }, width = 130.dp) }
        var msg by remember { mutableStateOf("") }
        PrimaryButton("Подобрать") {
            val w = want ?: return@PrimaryButton
            fun typ(x: Long): Long {
                val dd = d.copy(strategies = d.strategies.map { if (it.id == st.id) it.copy(monthly = x) else it })
                val rr = Engine.compute(dd)
                return rr.months.drop(rr.now.period.m).take(12).map { flowLive(it) }.sorted().let { if (it.isEmpty()) 0L else it[it.size / 2] }
            }
            if (typ(1000) < w) { msg = "Даже с минимальной досрочкой в обычный месяц на жизнь меньше ${money(w)} ₽ — проверь доходы и постоянные расходы."; return@PrimaryButton }
            var lo = 1000L; var hi = 300_000L
            repeat(12) { val mid = (lo + hi) / 2; if (typ(mid) >= w) lo = mid else hi = mid }
            val x = lo / 1000 * 1000
            set(d.copy(strategies = d.strategies.map { if (it.id == st.id) it.copy(monthly = x) else it }))
            msg = "Досрочка ${money(x)} ₽ в месяц — тогда в обычный месяц на жизнь около ${money(w)} ₽. Ползунок вверху обновится."
        }
        if (msg.isNotEmpty()) Muted(msg, color = C.live)
        Muted("«Обычный месяц» — середина за год: половина месяцев с бо́льшей суммой, половина — с меньшей.")
    }
}

/** на жизнь из дохода месяца — без запаса на счетах */
private fun flowLive(m: ru.vitaly.budget.engine.MonthSum) = (m.income - m.loanPay - m.bills - m.plans - m.prepay - m.save - m.fund).coerceAtLeast(0)

private fun st0(d: AppState) = d.strategies.firstOrNull()?.monthly ?: 0L

/** Столбики с подписями сумм. */
@Composable
fun LabeledBars(vals: List<Long>, yms: List<YearMonth>, color: androidx.compose.ui.graphics.Color = C.live) {
    val mx = (vals.maxOrNull() ?: 1L).coerceAtLeast(1)
    Row(Modifier.fillMaxWidth().height(150.dp).padding(top = 6.dp), verticalAlignment = Alignment.Bottom) {
        vals.forEachIndexed { i, v ->
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.Bottom, horizontalAlignment = Alignment.CenterHorizontally) {
                Text(if (v >= 1000) "${v / 1000}" else money(v), fontSize = 9.sp, maxLines = 1, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Box(Modifier.padding(horizontal = 2.dp).fillMaxWidth().fillMaxHeight((v.toFloat() / mx).coerceIn(0.02f, 0.85f)).background(color, androidx.compose.foundation.shape.RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)))
            }
        }
    }
    Row { yms.forEach { Text(it.month.getDisplayName(java.time.format.TextStyle.NARROW_STANDALONE, java.util.Locale("ru")), fontSize = 10.sp, modifier = Modifier.weight(1f), textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
    Muted("подписи — тысячи ₽", Modifier.padding(top = 2.dp))
}

/* ---------- итог ---------- */
@Composable
private fun WDone(d: AppState) {
    val r = remember(d) { Engine.compute(d) }
    val r0 = remember(d) { Engine.compute(d.copy(strategies = d.strategies.map { it.copy(monthly = 0, snowball = false) })) }
    val ms = r.months.drop(r.now.period.m).take(12)
    val n = ms.size.coerceAtLeast(1)
    Card {
        Text("В среднем за месяц (следующие 12)", fontWeight = FontWeight.Bold)
        KV("Доход", "+" + money(ms.sumOf { it.income } / n), vColor = C.live)
        KV("Платежи по кредитам", money(ms.sumOf { it.loanPay } / n))
        KV("Постоянные платежи", money(ms.sumOf { it.bills } / n))
        if (ms.any { it.prepay > 0 }) KV("Досрочка", money(ms.sumOf { it.prepay } / n))
        if (ms.any { it.plans > 0 }) KV("Траты по плану", money(ms.sumOf { it.plans } / n))
        if (ms.any { it.fund + it.save > 0 }) KV("Накопления и цели", money(ms.sumOf { it.fund + it.save } / n))
        KV("На жизнь", money(ms.sumOf { it.live } / n), bold = true, vColor = C.live)
        val rest = ms.sumOf { it.income - it.loanPay - it.bills - it.prepay - it.plans - it.fund - it.save - it.live } / n
        if (abs(rest) >= 100) KV(if (rest > 0) "Остаётся на счетах" else "Берётся со счетов", money(abs(rest)))
        Muted("Средние за ${ms.firstOrNull()?.let { monthShort(it.ym) } ?: ""} – ${ms.lastOrNull()?.let { monthShort(it.ym) } ?: ""}. Доход включает отпускные и премии, поэтому в отдельные месяцы он больше или меньше среднего.")
    }
    val bad = d.loans.filter { it.id in r.sim.underpaid }
    if (bad.isNotEmpty()) Card {
        Text("Проверь платежи", fontWeight = FontWeight.Bold, color = C.pay)
        Muted("Платёж по ${bad.joinToString { "«${it.name}»" }} меньше начисляемых процентов — такой долг никогда не закроется. Для расчёта взят платёж на 10 лет; поправь сумму платежа в кредите.")
    }
    if (d.loans.isNotEmpty()) {
        val H = minOf(r.months.size, r0.months.size)
        val lastM = ((r0.allFinish?.let { (it.year - r.start.year) * 12 + it.monthValue - r.start.monthValue } ?: H) + 2).coerceAtMost(H)
        Card {
            val xs = (0 until lastM).map { r.start.plusMonths(it.toLong()) }
            Text("Долг: с досрочкой и без", fontWeight = FontWeight.Bold)
            ProChart(listOf(
                ChartSeries("Долг с досрочкой", r.months.take(lastM).map { it.debtAll.toDouble() }, C.pre, area = true),
                ChartSeries("Долг без досрочки", r0.months.take(lastM).map { it.debtAll.toDouble() }, C.pay, dashed = true),
            ), xs, 190.dp)
            Spacer(Modifier.height(10.dp))
            Text("Платежи по кредитам в месяц", fontWeight = FontWeight.Bold)
            ProChart(listOf(
                ChartSeries("Всего на кредиты (платежи + досрочка)", r.months.take(lastM).map { (it.loanPay + it.prepay).toDouble() }, C.pre),
                ChartSeries("Обязательный платёж при досрочке", r.months.take(lastM).map { it.loanPay.toDouble() }, C.live),
                ChartSeries("Обязательный платёж без досрочки", r0.months.take(lastM).map { it.loanPay.toDouble() }, C.pay, dashed = true),
            ), xs, 170.dp)
            Muted("С досрочкой обязательные платежи (зелёная) падают быстрее, чем без неё (красная), а кредиты закрываются раньше. Синяя — сколько всего ты отдаёшь на кредиты по плану.")
            Spacer(Modifier.height(6.dp))
            KV("Сейчас долгов", rub(r.months.getOrNull(r.now.period.m)?.debtAll ?: 0))
            KV("Переплата процентами с досрочкой", rub(r.overpay), vColor = C.live)
            KV("Переплата без досрочки", rub(r0.overpay))
            KV("Экономия", rub(r0.overpay - r.overpay), bold = true, vColor = C.live)
            r.strategyFinish.values.filterNotNull().maxOrNull()?.let { a ->
                val b = r0.strategyFinish.values.filterNotNull().maxOrNull()
                KV("Кредиты из плана досрочки закроются", monthName(a) + (b?.let { " (без досрочки — ${monthShort(it)})" } ?: ""), bold = true)
            }
        }
    }
    Card { Muted("Дальше: «Сегодня» — сколько можно тратить до зарплаты, «Месяцы» — деньги по месяцам, «Расходы» — все траты и покупки, «+» — записать трату или доход.") }
}

/** Ползунок с засечками на круглых суммах (кратных tick), точно совпадающими со шкалой. */
@Composable
fun TickSlider(value: Float, min: Float, max: Float, onChange: (Float) -> Unit, tick: Float = 10_000f, onDone: () -> Unit) {
    val track = MaterialTheme.colorScheme.outlineVariant
    val accent = C.acc
    val ink = MaterialTheme.colorScheme.onSurfaceVariant
    val ch = rememberUpdatedState(onChange); val dn = rememberUpdatedState(onDone)
    val pad = 14.dp
    androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(40.dp)
        .androidxPointer(min, max, pad, {}, { ch.value(it) }, { dn.value() })) {
        val p = pad.toPx(); val ww = size.width - 2 * p; val cy = size.height / 2
        fun xOf(v: Float) = p + ww * ((v - min) / (max - min)).coerceIn(0f, 1f)
        drawLine(track, androidx.compose.ui.geometry.Offset(p, cy), androidx.compose.ui.geometry.Offset(p + ww, cy), 6.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
        drawLine(accent, androidx.compose.ui.geometry.Offset(p, cy), androidx.compose.ui.geometry.Offset(xOf(value), cy), 6.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
        var t = kotlin.math.ceil(min / tick) * tick
        while (t <= max) {
            val x = xOf(t)
            drawLine(ink, androidx.compose.ui.geometry.Offset(x, cy + 7.dp.toPx()), androidx.compose.ui.geometry.Offset(x, cy + 13.dp.toPx()), 1.5.dp.toPx())
            t += tick
        }
        drawCircle(accent, 11.dp.toPx(), androidx.compose.ui.geometry.Offset(xOf(value), cy))
        drawCircle(androidx.compose.ui.graphics.Color.White, 5.dp.toPx(), androidx.compose.ui.geometry.Offset(xOf(value), cy))
    }
}

private fun Modifier.androidxPointer(min: Float, max: Float, pad: androidx.compose.ui.unit.Dp, onW: (Float) -> Unit, onChange: (Float) -> Unit, onDone: () -> Unit): Modifier =
    this.pointerInput(min, max) {
        val p = pad.toPx()
        fun v(x: Float) = min + (max - min) * ((x - p) / (size.width - 2 * p)).coerceIn(0f, 1f)
        detectTapGestures { o -> onChange(v(o.x)); onDone() }
    }.pointerInput(min, max) {
        val p = pad.toPx()
        fun v(x: Float) = min + (max - min) * ((x - p) / (size.width - 2 * p)).coerceIn(0f, 1f)
        detectHorizontalDragGestures(onDragEnd = onDone) { ch, _ -> onChange(v(ch.position.x)) }
    }

private fun st0Month(d: AppState, r: ru.vitaly.budget.engine.Result): Int {
    val sm = d.strategies.firstOrNull()?.startMonth?.let { runCatching { YearMonth.parse(it) }.getOrNull() } ?: return r.now.period.m
    return ((sm.year - r.start.year) * 12 + sm.monthValue - r.start.monthValue).coerceIn(r.now.period.m, (r.months.size - 1).coerceAtLeast(0))
}
