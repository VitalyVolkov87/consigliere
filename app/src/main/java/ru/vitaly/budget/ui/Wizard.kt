@file:OptIn(ExperimentalLayoutApi::class)

package ru.vitaly.budget.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.vitaly.budget.data.*
import ru.vitaly.budget.engine.Engine
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.roundToLong

private val stepTitles = listOf("Добро пожаловать", "Счета и остатки", "Работа и зарплата", "Постоянные платежи", "Кредиты и долги", "Накопления", "Досрочное погашение", "Сколько на жизнь", "Готово")

/** Мастер первоначальной настройки. Работает с черновиком; сохраняет всё в конце. */
@Composable
fun Wizard(vm: AppVM, s0: AppState) {
    var d by remember { mutableStateOf(s0) }
    var step by remember { mutableIntStateOf(0) }
    val today = Engine.today(d)
    BackHandler(enabled = step > 0) { step-- }
    androidx.compose.material3.Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
    Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
            Muted(if (step == 0) "Первоначальная настройка" else "Шаг $step из ${stepTitles.size - 2}")
            Text(stepTitles[step], fontSize = 24.sp, fontWeight = FontWeight.Bold)
            if (step in 1 until stepTitles.size - 1) ProgressBar(step.toFloat() / (stepTitles.size - 2), C.acc, Modifier.padding(top = 6.dp), 5.dp)
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
            Intro(step)
            when (step) {
                0 -> WStart()
                1 -> WAccounts(d, today) { d = it }
                2 -> WWork(vm, d, today) { d = it }
                3 -> WBills(d) { d = it }
                4 -> WLoans(d) { d = it }
                5 -> WSavings(d, today) { d = it }
                6 -> WPrepay(d) { d = it }
                7 -> WLive(d) { d = it }
                else -> WDone(d)
            }
            Spacer(Modifier.height(16.dp))
        }
        Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (step == 0) SecondaryButton("Пропустить", Modifier.weight(1f)) { vm.update { it.copy(onboarded = true) } }
            else SecondaryButton("Назад", Modifier.weight(1f)) { step-- }
            if (step < stepTitles.lastIndex) PrimaryButton(if (step == 0) "Начать" else "Далее", modifier = Modifier.weight(1f)) { step++ }
            else PrimaryButton("Готово", C.live, Modifier.weight(1f)) { val x = d.copy(onboarded = true); vm.update { x }; vm.tab(0) }
        }
    }
    }
}

private val stepIntro = listOf(
    "",
    "Где лежат твои деньги. Впиши, сколько сейчас на каждой карте и копилке — с этой суммы приложение начнёт считать бюджет.\n\nПереключатель у счёта: включён — деньги для текущих трат и платежей; выключен — накопления, которые не тратишь.",
    "Откуда приходят деньги. Выбери режим работы и впиши оклад с надбавками — приложение само посчитает аванс и зарплату на каждый месяц с учётом налога, праздников и отпусков.\n\nВнизу видно, сколько придёт на руки. Если сумма не сходится с расчётным листком — поправь оклад или надбавки.",
    "Что платишь каждый месяц, кроме кредитов: квартплата, интернет, связь, садик, подписки. Эти деньги приложение заранее отложит из каждой зарплаты.",
    "Все долги: кредиты, ипотека, кредитки, долги знакомым. По ним приложение строит график платежей, считает переплату и дату закрытия.\n\nОстаток — сколько осталось вернуть банку на начало учёта.",
    "Деньги, которые копишь. Счета накоплений не участвуют в бюджете на жизнь.\n\nЦель — накопить сумму к дате (отпуск, ремонт, подушка): приложение будет откладывать нужную часть каждый месяц.",
    "Досрочка — деньги сверх обязательных платежей, которые идут на закрытие кредитов. Чем она больше, тем меньше переплата банку и раньше свобода от долгов — но тем меньше остаётся на жизнь.\n\nПередвинь ползунок и сравни варианты ниже.",
    "Сколько денег остаётся на еду, транспорт, развлечения после всех платежей, досрочки и целей.\n\nЕсли мало — впиши, сколько тебе нужно, и приложение подберёт досрочку, при которой этих денег хватит.",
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
        Muted("Поля уже заполнены твоими данными — проверь, поправь, если что-то изменилось, и жми «Далее». Всё можно поменять позже.")
    }
}

/* ---------- счета ---------- */
@Composable
private fun WAccounts(d: AppState, today: LocalDate, set: (AppState) -> Unit) {
    val snap = d.snapshots.maxByOrNull { it.date }
    fun setBal(id: String, v: Long) {
        val sn = snap ?: Snapshot(today.toString(), emptyMap())
        set(d.copy(snapshots = d.snapshots.filter { it.date != sn.date } + sn.copy(balances = sn.balances + (id to v))))
    }
    Muted("Карты, копилки, наличные, вклады. Остатки — на ${snap?.let { dy(LocalDate.parse(it.date)) } ?: "сегодня"}.", Modifier.padding(4.dp))
    d.accounts.forEach { a ->
        Card {
            Row(verticalAlignment = Alignment.CenterVertically) {
                key(a.id) { TextFieldY(a.name, { n -> set(d.copy(accounts = d.accounts.map { if (it.id == a.id) it.copy(name = n) else it })) }, Modifier.weight(1f)) }
                Spacer(Modifier.width(8.dp))
                key(a.id) { MoneyField(snap?.balances?.get(a.id), { v -> setBal(a.id, v ?: 0) }, width = 120.dp) }
                Spacer(Modifier.width(6.dp))
                Pill("✕", C.res) { set(d.copy(accounts = d.accounts.filter { it.id != a.id })) }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Muted(if (a.inBudget) "на текущие траты и платежи" else "накопления — не трогаю", Modifier.weight(1f))
                Switch(a.inBudget, { v -> set(d.copy(accounts = d.accounts.map { if (it.id == a.id) it.copy(inBudget = v) else it })) })
            }
        }
    }
    SecondaryButton("+ Счёт") { set(d.copy(accounts = d.accounts + Account(newId(), "Новый счёт", "", AccountKind.CARD, d.accounts.size))) }
    Muted("Переключатель справа: включён — деньги счёта идут на жизнь и платежи; выключен — это накопления.", Modifier.padding(4.dp))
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
        FieldRow("Районный коэффициент, %") { NumField(p.rkPct, { up(p.copy(rkPct = it)) }) }
        FieldRow("Северная надбавка, %") { NumField(p.snPct, { up(p.copy(snPct = it)) }) }
        FieldRow("Аванс приходит, число") { IntField(p.advanceDay, { up(p.copy(advanceDay = it.coerceIn(1, 31))) }) }
        FieldRow("Зарплата за месяц приходит, число") { IntField(p.salaryDay, { up(p.copy(salaryDay = it.coerceIn(1, 31))) }) }
        Muted("На карту", Modifier.padding(top = 6.dp, bottom = 4.dp))
        FlowRow { d.accounts.forEach { a -> ChipSel(a.name, a.id == p.accountId) { up(p.copy(accountId = a.id)) } } }
    }
    val cal = ru.vitaly.budget.engine.WorkCal(d.holidays, d.workSaturdays)
    val ym = YearMonth.from(today)
    val (months, _) = ru.vitaly.budget.engine.Salary.calc(p, d.events, cal, ym, ym.plusMonths(2), true, d.tax)
    Card {
        Text("Получится на руки", fontWeight = FontWeight.Bold)
        Row(Modifier.padding(top = 4.dp)) { listOf("месяц", "аванс", "зарплата").forEachIndexed { i, h -> Muted(h, Modifier.weight(if (i == 0) 1.4f else 1f)) } }
        months.filter { !it.ym.isBefore(ym) }.forEach { m ->
            Row(Modifier.padding(vertical = 3.dp)) {
                Text(monthShort(m.ym), Modifier.weight(1.4f))
                Text(money(m.advance), Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                Text(money(m.rest), Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
            }
        }
        Muted("Аванс — за первую половину месяца, приходит ${p.advanceDay}-го. Зарплата — за весь месяц минус аванс, приходит ${p.salaryDay}-го следующего месяца. Налог ${d.tax.name} уже вычтен. Отпуска и праздники отмечаются в рабочем календаре после мастера.", Modifier.padding(top = 4.dp))
    }
}

object Salary0 {
    fun okladNow(p: SalaryProfile, today: LocalDate) = ru.vitaly.budget.engine.Salary.okladAt(p, YearMonth.from(today))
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
    Muted("Остатки — на начало ${monthName(YearMonth.parse(d.startMonth)).lowercase()}. Платёж или дату последнего платежа можно уточнить позже в карточке кредита.", Modifier.padding(4.dp))
    d.loans.forEach { l ->
        Card {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(when (l.kind) { LoanKind.CREDIT -> "🏦"; LoanKind.MORTGAGE -> "🏠"; LoanKind.CARD -> "💳"; LoanKind.FRIEND -> "🤝" }, fontSize = 20.sp)
                Spacer(Modifier.width(6.dp))
                key(l.id) { TextFieldY(l.name, { up(l.copy(name = it)) }, Modifier.weight(1f)) }
                Spacer(Modifier.width(6.dp))
                Pill("✕", C.res) { set(d.copy(loans = d.loans.filter { it.id != l.id })) }
            }
            FlowRow(Modifier.padding(top = 4.dp)) { listOf("Кредит", "Ипотека", "Кредитка", "Долг человеку").forEachIndexed { i, t -> ChipSel(t, l.kind.ordinal == i) { up(l.copy(kind = LoanKind.entries[i])) } } }
            FieldRow(if (l.kind == LoanKind.CARD) "Долг по карте" else "Остаток долга") { key(l.id) { MoneyField(l.balance, { up(l.copy(balance = it ?: 0)) }, width = 130.dp) } }
            if (l.kind != LoanKind.FRIEND) FieldRow("Ставка, %") { key(l.id) { NumField(l.ratePct, { up(l.copy(ratePct = it)) }, 80.dp) } }
            if (l.kind == LoanKind.CARD) {
                FieldRow("Беспроцентный период, дней") { key(l.id) { IntField(l.graceDays, { up(l.copy(graceDays = it.coerceIn(0, 400))) }) } }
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
            FieldRow("к месяцу (мм.гггг)") { TextFieldY(dl, { t -> dl = t; parseMy(t)?.let { ym -> set(d.copy(funds = d.funds.map { if (it.id == f.id) it.copy(deadline = ym.toString()) else it })) } }, Modifier.width(100.dp), "мм.гггг", TextAlign.Center) }
        }
        SecondaryButton("+ Цель") {
            set(d.copy(funds = d.funds + Fund(newId(), "", "🎯", 0, deadline = YearMonth.from(today).plusMonths(12).toString(), accountId = d.accounts.firstOrNull { it.inBudget }?.id ?: "")))
        }
    }
}

/* ---------- досрочка ---------- */
@Composable
private fun WPrepay(d0: AppState, set: (AppState) -> Unit) {
    val credits = d0.loans.filter { it.kind == LoanKind.CREDIT || it.kind == LoanKind.FRIEND }
    if (credits.isEmpty()) { Card { Text("Кредитов нет — шаг пропускаем 🎉", fontWeight = FontWeight.Bold) }; return }
    // стратегия должна быть
    val d = if (d0.strategies.isEmpty()) {
        val ordered = credits.sortedByDescending { it.ratePct }
        d0.copy(strategies = listOf(Strategy("snow", "Досрочка", "❄", 0, null, true)),
            loans = d0.loans.map { l -> val i = ordered.indexOfFirst { it.id == l.id }; if (i >= 0) l.copy(strategyId = "snow", priority = i + 1) else l })
    } else d0
    LaunchedEffect(Unit) { if (d0.strategies.isEmpty()) set(d) }
    val st = d.strategies.first()
    Card {
        Text("Сколько в месяц направлять на досрочку", fontWeight = FontWeight.Bold)
        Big(rub(st.monthly), 26)
        var sl by remember { mutableFloatStateOf(st.monthly.toFloat()) }
        Slider(sl, { sl = (it / 1000).roundToLong() * 1000f }, valueRange = 0f..100_000f, onValueChangeFinished = {
            set(d.copy(strategies = d.strategies.map { if (it.id == st.id) it.copy(monthly = sl.toLong()) else it }))
        })
        var stT by remember { mutableStateOf(st.startMonth?.let { fmtMy(it) } ?: "") }
        FieldRow("Начать с месяца (мм.гггг)") { TextFieldY(stT, { t -> stT = t; set(d.copy(strategies = d.strategies.map { if (it.id == st.id) it.copy(startMonth = parseMy(t)?.toString()) else it })) }, Modifier.width(100.dp), "сразу", TextAlign.Center) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Text("Снежный ком"); Muted("платёж закрытого кредита добавляется к досрочке") }
            Switch(st.snowball, { v -> set(d.copy(strategies = d.strategies.map { if (it.id == st.id) it.copy(snowball = v) else it })) })
        }
    }
    val opts = remember(d.loans, st.startMonth, st.snowball) { listOf(0L, 10_000L, 20_000L, 30_000L, 50_000L).map { it to Engine.scenario(d, st.id, it) } }
    Card {
        Text("Сравнение", fontWeight = FontWeight.Bold)
        Muted("Переплата процентами и когда закроются кредиты из плана досрочки")
        val mx = opts.maxOf { it.second.first }.coerceAtLeast(1)
        opts.forEach { (m, res) ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 3.dp)) {
                Text(if (m == 0L) "без досрочки" else "${m / 1000} тыс/мес", modifier = Modifier.width(96.dp), fontSize = 13.sp, fontWeight = if (m == st.monthly) FontWeight.Bold else FontWeight.Normal)
                Box(Modifier.weight(1f)) { ProgressBar(res.first.toFloat() / mx, if (m == 0L) C.pay else C.pre, height = 12.dp) }
                Text(" ${thousands(res.first)}", fontSize = 12.sp, modifier = Modifier.width(78.dp), textAlign = TextAlign.End)
                Text(res.second?.let { " " + monthShort(it) } ?: " —", fontSize = 12.sp, modifier = Modifier.width(62.dp), textAlign = TextAlign.End)
            }
        }
    }
    val ids = d.loans.filter { it.strategyId == st.id && it.priority > 0 }.sortedBy { it.priority }
    val variants = remember(d.loans, st.monthly) {
        listOf(
            "Сначала дорогие" to ids.sortedByDescending { it.ratePct },
            "Сначала маленькие" to ids.sortedBy { it.balance },
            "Больше платёж на рубль долга" to ids.sortedByDescending { if (it.balance > 0) it.payment.toDouble() / it.balance else 0.0 },
        ).map { (n, o) -> Triple(n, o.map { it.id }, Engine.orderScenario(d, st.id, o.map { it.id })) }
    }
    val best = variants.minByOrNull { it.third.first }
    Card {
        Text("Порядок погашения", fontWeight = FontWeight.Bold)
        variants.forEach { (n, o, res) ->
            val on = o == ids.map { it.id }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(n + if (res == best?.third) " ★" else "", fontWeight = if (on) FontWeight.Bold else FontWeight.Normal)
                    Muted("переплата ${money(res.first)}" + (res.second?.let { " · до ${monthShort(it)}" } ?: ""))
                }
                if (on) Muted("✓ выбран") else Pill("выбрать", C.acc) { set(d.copy(loans = d.loans.map { l -> val i = o.indexOf(l.id); if (i >= 0) l.copy(priority = i + 1) else l })) }
            }
        }
        Muted("★ — минимальная переплата.")
    }
}

/* ---------- на жизнь ---------- */
@Composable
private fun WLive(d: AppState, set: (AppState) -> Unit) {
    val r = remember(d) { Engine.compute(d) }
    val ms = r.months.drop(r.now.period.m).take(12)
    val minLive = ms.minOfOrNull { it.live } ?: 0
    Card {
        Text("На жизнь в месяц при этом плане", fontWeight = FontWeight.Bold)
        Big(if (ms.isEmpty()) "—" else "от ${money(minLive)} ₽", 24)
        StackedBars(ms.map { listOf(it.live to C.live) }, height = 100.dp)
        MonthAxis(ms.map { it.ym })
        Muted("Это всё, что остаётся после платежей, постоянных расходов, досрочки, целей и покупок по плану — на еду, транспорт, развлечения.")
    }
    val st = d.strategies.firstOrNull()
    if (st != null) Card {
        Text("Хочу на жизнь не меньше", fontWeight = FontWeight.Bold)
        var want by remember { mutableStateOf<Long?>(minLive) }
        FieldRow("в месяц") { MoneyField(want, { want = it }, width = 130.dp) }
        var msg by remember { mutableStateOf("") }
        PrimaryButton("Подобрать досрочку") {
            val w = want ?: return@PrimaryButton
            var lo = 0L; var hi = 300_000L
            fun ok(x: Long): Boolean {
                val dd = d.copy(strategies = d.strategies.map { if (it.id == st.id) it.copy(monthly = x) else it })
                val rr = Engine.compute(dd)
                return (rr.months.drop(rr.now.period.m).take(12).minOfOrNull { it.live } ?: 0) >= w
            }
            if (!ok(0)) { msg = "Даже без досрочки на жизнь меньше ${money(w)} ₽ — проверь доходы и расходы."; return@PrimaryButton }
            repeat(12) { val mid = (lo + hi) / 2; if (ok(mid)) lo = mid else hi = mid }
            val x = lo / 1000 * 1000
            set(d.copy(strategies = d.strategies.map { if (it.id == st.id) it.copy(monthly = x) else it }))
            msg = "Досрочка ${money(x)} ₽ в месяц — тогда на жизнь не меньше ${money(w)} ₽."
        }
        if (msg.isNotEmpty()) Muted(msg, color = C.live)
    }
}

/* ---------- итог ---------- */
@Composable
private fun WDone(d: AppState) {
    val r = remember(d) { Engine.compute(d) }
    val m = r.months.getOrNull(r.now.period.m)
    Card {
        Text("Твой план на ${m?.let { monthName(it.ym).lowercase() } ?: "месяц"}", fontWeight = FontWeight.Bold)
        if (m != null) {
            KV("Доход", "+" + money(m.income), vColor = C.live)
            KV("Кредиты по графику", money(m.loanPay))
            KV("Постоянные платежи", money(m.bills))
            KV("Досрочка", money(m.prepay))
            KV("Покупки по плану", money(m.plans))
            KV("На жизнь", money(m.live), bold = true, vColor = C.live)
        }
        r.strategyFinish.values.filterNotNull().maxOrNull()?.let { KV("Кредиты из плана досрочки закроются", monthName(it), bold = true) }
    }
    Card { Muted("Дальше: «Месяцы» — все месяцы и свободные деньги, «Сегодня» — сколько можно тратить до зарплаты, «+» — записать трату или доход.") }
}
