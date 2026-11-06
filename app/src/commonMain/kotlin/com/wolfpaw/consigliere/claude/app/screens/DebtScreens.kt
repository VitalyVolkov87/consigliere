package com.wolfpaw.consigliere.claude.app.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wolfpaw.consigliere.claude.app.AppModel
import com.wolfpaw.consigliere.claude.app.Route
import com.wolfpaw.consigliere.claude.app.dayMonth
import com.wolfpaw.consigliere.claude.app.dayShort
import com.wolfpaw.consigliere.claude.app.full
import com.wolfpaw.consigliere.claude.app.input
import com.wolfpaw.consigliere.claude.app.inMonth
import com.wolfpaw.consigliere.claude.app.monthShort
import com.wolfpaw.consigliere.claude.app.my
import com.wolfpaw.consigliere.claude.app.nameOf
import com.wolfpaw.consigliere.claude.app.parseMoney
import com.wolfpaw.consigliere.claude.app.parseMy
import com.wolfpaw.consigliere.claude.app.parseRate
import com.wolfpaw.consigliere.claude.app.quoted
import com.wolfpaw.consigliere.claude.app.rateInput
import com.wolfpaw.consigliere.claude.app.rateText
import com.wolfpaw.consigliere.claude.app.rub
import com.wolfpaw.consigliere.claude.app.title
import com.wolfpaw.consigliere.claude.app.ui.Big
import com.wolfpaw.consigliere.claude.app.ui.CardBox
import com.wolfpaw.consigliere.claude.app.ui.DateBadge
import com.wolfpaw.consigliere.claude.app.ui.DateField
import com.wolfpaw.consigliere.claude.app.ui.Field
import com.wolfpaw.consigliere.claude.app.ui.FormScreen
import com.wolfpaw.consigliere.claude.app.ui.Icons
import com.wolfpaw.consigliere.claude.app.ui.Line
import com.wolfpaw.consigliere.claude.app.ui.LinkText
import com.wolfpaw.consigliere.claude.app.ui.Muted
import com.wolfpaw.consigliere.claude.app.ui.Notice
import com.wolfpaw.consigliere.claude.app.ui.OperationRow
import com.wolfpaw.consigliere.claude.app.ui.Pill
import com.wolfpaw.consigliere.claude.app.ui.PrimaryButton
import com.wolfpaw.consigliere.claude.app.ui.Progress
import com.wolfpaw.consigliere.claude.app.ui.SecondaryButton
import com.wolfpaw.consigliere.claude.app.ui.SectionLabel
import com.wolfpaw.consigliere.claude.app.ui.Segmented
import com.wolfpaw.consigliere.claude.app.ui.Separator
import com.wolfpaw.consigliere.claude.app.ui.SubHeader
import com.wolfpaw.consigliere.claude.app.ui.SwitchRow
import com.wolfpaw.consigliere.claude.app.ui.Title
import com.wolfpaw.consigliere.claude.app.ui.Tone
import com.wolfpaw.consigliere.claude.app.ui.pal
import com.wolfpaw.consigliere.claude.core.AfterStrategy
import com.wolfpaw.consigliere.claude.core.Date
import com.wolfpaw.consigliere.claude.core.EventKind
import com.wolfpaw.consigliere.claude.core.ExtraPrepay
import com.wolfpaw.consigliere.claude.core.Loan
import com.wolfpaw.consigliere.claude.core.LoanKind
import com.wolfpaw.consigliere.claude.core.LoanOutlook
import com.wolfpaw.consigliere.claude.core.LoanTerms
import com.wolfpaw.consigliere.claude.core.Money
import com.wolfpaw.consigliere.claude.core.Overview
import com.wolfpaw.consigliere.claude.core.PaymentType
import com.wolfpaw.consigliere.claude.core.PrepayPriority
import com.wolfpaw.consigliere.claude.core.PrepayVariants
import com.wolfpaw.consigliere.claude.core.ReduceMode
import com.wolfpaw.consigliere.claude.core.Strategy
import com.wolfpaw.consigliere.claude.core.YearMonth
import com.wolfpaw.consigliere.claude.core.store.Commands
import com.wolfpaw.consigliere.claude.core.store.Edits
import kotlin.math.roundToLong

/**
 * «Долги»: сколько и когда закончится — с досрочкой и без; что важнее при нехватке; снежный ком и его сумма
 * в этом месяце; очередь кредитов; разовые досрочки; графики.
 */
@Composable
fun DebtsScreen(model: AppModel, o: Overview) {
    val budget = model.document.active ?: return
    val p = o.profile
    val today = o.now.date
    val d = o.debts
    val active = d.loans
    val future = p.loans.filter { it.issue != null && it.issue!! > today }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp), contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (active.isEmpty() && future.isEmpty()) {
            item {
                CardBox {
                    Title("Долгов нет")
                    Muted("Если есть кредит, ипотека, рассрочка или долг человеку — добавьте: приложение посчитает платежи, досрочку и когда всё закроется. " +
                        "Без долгов свободные деньги идут в накопления — смотрите «Капитал».")
                    PrimaryButton("Добавить кредит", Modifier.fillMaxWidth(), Icons.Plus) { model.nav.push(Route.LoanEdit(null)) }
                }
            }
            return@LazyColumn
        }
        item { DebtSummary(o) }
        if (p.strategy != null || d.hasStrategy) item { StrategyCard(model, o) }
        item { PriorityCard(model, o) }
        item { SectionLabel("Кредиты · очередь досрочки", "добавить") { model.nav.push(Route.LoanEdit(null)) } }
        item {
            CardBox(padding = 12) {
                val strategyIds = active.filter { it.loan.strategyOrder != null }.map { it.loan.id }
                active.forEachIndexed { i, lo ->
                    if (i > 0) Separator()
                    LoanRow(model, o, lo, strategyIds)
                }
                future.forEach { l ->
                    Separator()
                    OperationRow(
                        badge = { Icon(Icons.Calendar, null, Modifier.size(22.dp), tint = pal.muted) },
                        title = l.name, subtitle = "будет получен ${l.issue?.full() ?: ""} · ${rateText(l.annualRateBp)}",
                        amount = l.balance.rub(), onClick = { model.nav.push(Route.LoanEdit(l.id)) },
                    )
                }
            }
        }
        if (active.size > 1) item { Gantt(o) }
        val extras = p.extraPrepays.sortedByDescending { it.date }
        if (extras.isNotEmpty()) {
            item { SectionLabel("Разовые досрочки", "добавить") { model.nav.sheet = com.wolfpaw.consigliere.claude.app.AddKind.PREPAY } }
            item {
                CardBox(padding = 12) {
                    extras.forEachIndexed { i, x ->
                        if (i > 0) Separator()
                        OperationRow(
                            badge = { DateBadge(x.date.day, x.date.monthShort(), if (x.date > today) pal.prepay else Color.Unspecified) },
                            title = budget.profile.loans.firstOrNull { it.id == x.loanId }?.name ?: "Кредит",
                            subtitle = (if (x.date > today) "запланирована" else "внесена") + " · уменьшает ${x.reduce.title} · с ${p.quoted(x.account)}",
                            amount = x.amount.rub(), amountColor = pal.prepay, onClick = { model.nav.push(Route.ExtraPrepayEdit(x.id)) },
                        )
                    }
                }
            }
        } else item {
            SecondaryButton("Внести досрочно — любую сумму на любой кредит", Modifier.fillMaxWidth(), Icons.Bolt, pal.prepay) {
                model.nav.sheet = com.wolfpaw.consigliere.claude.app.AddKind.PREPAY
            }
        }
        item { DebtChartCard(o) }
    }
}

@Composable
private fun DebtSummary(o: Overview) {
    val d = o.debts
    CardBox {
        Muted("Долг сейчас")
        Big(d.total.rub(), 32, pal.loan)
        val done = d.strategyDone ?: o.plan.periods.firstOrNull { it.debtEnd.isZero }?.period?.end
        if (done != null) Line("Кредиты очереди закроются", done.full(), valueColor = pal.prepay, bold = true)
        d.strategyDoneWithout?.let { Line("Без досрочки", it.full()) }
        if (d.strategyDone != null && d.strategyDoneWithout != null) {
            val months = (d.strategyDoneWithout!!.yearMonth.let { it.year * 12 + it.month } - d.strategyDone!!.yearMonth.let { it.year * 12 + it.month })
            if (months > 0) Line("Раньше на", com.wolfpaw.consigliere.claude.app.monthsText(months), valueColor = pal.live)
        }
        if (!d.interestSaved.isZero) Line("Сбережёте на процентах", d.interestSaved.rub(), valueColor = pal.live)
        d.nextPrepay?.let { e -> Line("Ближайшая досрочка", "${e.amount.rub()} · ${e.date.dayShort()}", sub = "на «${e.title}»", valueColor = pal.prepay) }
    }
}

/** Снежный ком: сумма в месяц и ползунок этого месяца (на следующий месяц снова стоит расчёт). */
@Composable
private fun StrategyCard(model: AppModel, o: Overview) {
    val p = o.profile
    val s = p.strategy
    CardBox {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Title("Снежный ком", Modifier.weight(1f))
            Pill("Настроить") { model.nav.push(Route.PrepaySettings) }
        }
        if (s == null) {
            Muted("Досрочка выключена. Включите — и каждый месяц сумма пойдёт на первый кредит очереди, а платежи закрытых кредитов добавятся к ней.")
            return@CardBox
        }
        Muted("${s.monthly.rub()} в месяц ${s.prepayDay}-го с ${p.quoted(s.account)} + платежи закрытых кредитов очереди.")
        val next = o.plan.periods.asSequence().flatMap { it.events }.firstOrNull { it.kind == EventKind.PREPAY && it.refId == null }
        if (next != null) {
            val ym = next.date.yearMonth
            val planned = Money(o.plan.periods.flatMap { it.events }.filter { it.kind == EventKind.PREPAY && it.refId == null && it.date.yearMonth == ym }.sumOf { it.amount.minor })
            val manual = p.prepayOverrides[ym]
            val top = maxOf(planned.minor, s.monthly.minor) * 2 + 1_000_000
            var value by remember(planned, manual) { mutableStateOf((manual ?: planned).minor.toFloat()) }
            Separator()
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Досрочка ${ym.inMonth()}", fontSize = 14.sp, color = pal.muted)
                    Text(Money(value.roundToLong()).rub(), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = pal.prepay)
                }
                if (manual != null) Pill("Вернуть расчёт") { model.execute(Commands.SetPrepayOverride(ym, null)) }
            }
            Slider(
                value = value.coerceIn(0f, top.toFloat()), onValueChange = { value = (it / 50_000).roundToLong() * 50_000f },
                valueRange = 0f..top.toFloat(),
                onValueChangeFinished = { model.execute(Commands.SetPrepayOverride(ym, Money(value.roundToLong()))) },
            )
            Muted(
                (if (manual != null) "Своя сумма только на этот месяц; со следующего — снова расчёт. " else "По расчёту — ${planned.rub()}. ") +
                    "Сдвиньте, если в этом месяце хотите внести больше или меньше: «на жизнь» пересчитается.",
                size = 12,
            )
            o.plan.prepayCuts[ym]?.let { (was, now) -> Muted("Снижено с ${was.rub()} до ${now.rub()}: денег не хватает на всё.", color = pal.warningInk, size = 12) }
        }
    }
}

@Composable
private fun PriorityCard(model: AppModel, o: Overview) {
    val keepLiving = o.profile.priority == PrepayPriority.KEEP_LIVING
    CardBox {
        Title("Если денег не хватает")
        Segmented(listOf("Досрочка важнее", "Жизнь важнее"), if (keepLiving) 1 else 0, { i ->
            val pr = if (i == 1) PrepayPriority.KEEP_LIVING else PrepayPriority.KEEP_PREPAY
            if (pr != o.profile.priority) model.execute(Commands.SetPriority(pr))
        }, compact = true)
        Muted(
            if (keepLiving) "Перерасход и нехватка сначала уменьшают досрочку, сумма на жизнь держится."
            else "Перерасход уменьшает «на жизнь» в следующих периодах, досрочка не трогается. Уменьшится сама, только если денег не хватает даже без трат на жизнь.",
            size = 12,
        )
    }
}

@Composable
private fun LoanRow(model: AppModel, o: Overview, lo: LoanOutlook, strategyIds: List<String>) {
    val budget = model.document.active ?: return
    val l = lo.loan
    val order = strategyIds.indexOf(l.id)
    Column(Modifier.fillMaxWidth().clickable { model.nav.push(Route.LoanEdit(l.id)) }.padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                Modifier.size(26.dp).clip(CircleShape).background(if (order >= 0) pal.prepay else MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) { Text(if (order >= 0) "${order + 1}" else "–", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = if (order >= 0) Color.White else pal.muted) }
            Column(Modifier.weight(1f)) {
                Text(l.name, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                Muted("${l.kind.title} · ${rateText(l.annualRateBp)} · ${l.payment.rub()} ${l.paymentDay}-го", size = 12)
            }
            Text(l.balance.rub(), fontSize = 15.sp, fontWeight = FontWeight.Bold, color = pal.loan)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                lo.closes?.let { "закроется ${it.dayMonth()} ${it.year}" } ?: "не закроется в горизонте плана",
                Modifier.weight(1f), fontSize = 12.sp, color = if (lo.closes != null) pal.live else pal.muted,
            )
            if (lo.closesWithout != null && lo.closes != null && lo.closesWithout != lo.closes) Text("без досрочки ${lo.closesWithout!!.yearMonth.my()}", fontSize = 12.sp, color = pal.muted)
        }
        if (order >= 0 && strategyIds.size > 1) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (order > 0) Pill("выше") { model.execute(Edits.reorderLoans(budget, o.profile.loans, swapOrder(strategyIds, order, order - 1), o.now.date)) }
            if (order < strategyIds.size - 1) Pill("ниже") { model.execute(Edits.reorderLoans(budget, o.profile.loans, swapOrder(strategyIds, order, order + 1), o.now.date)) }
        }
    }
}

private fun swapOrder(ids: List<String>, a: Int, b: Int): Map<String, Int?> {
    val list = ids.toMutableList()
    val t = list[a]
    list[a] = list[b]
    list[b] = t
    return list.mapIndexed { i, id -> id to (i + 1) }.toMap()
}

/** Когда закроется каждый кредит: полоски от сегодня до закрытия. */
@Composable
private fun Gantt(o: Overview) {
    val today = o.now.date
    val loans = o.debts.loans
    val last = loans.mapNotNull { it.closes }.maxOrNull() ?: return
    val span = (last - today).coerceAtLeast(1)
    CardBox {
        Title("Когда закроются")
        loans.forEach { lo ->
            val end = lo.closes
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row {
                    Text(lo.loan.name, Modifier.weight(1f), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
                    Text(end?.yearMonth?.my() ?: "позже", fontSize = 12.sp, color = pal.muted)
                }
                Progress(if (end == null) 1f else (end - today).toFloat() / span, if (lo.loan.strategyOrder != null) pal.prepay else pal.loan, 8.dp)
            }
        }
    }
}

/* ───────── кредит ───────── */

/**
 * Кредит: все условия. Изменённые ставка, платёж, день и счёт действуют с завтрашнего дня, другой долг — с сегодняшнего;
 * прошлые платежи не переписываются. Будущий кредит — с датой получения. Каникулы — месяцы без платежа.
 */
@Composable
fun LoanEditScreen(model: AppModel, o: Overview, id: String?) {
    val budget = model.document.active ?: return
    val today = o.now.date
    val p = o.profile
    val stored = id?.let { i -> budget.profile.loans.firstOrNull { it.id == i } }
    val now = id?.let { i -> p.loans.firstOrNull { it.id == i } }
    val base = now ?: stored
    var name by remember { mutableStateOf(base?.name ?: "") }
    var kind by remember { mutableStateOf(base?.kind ?: LoanKind.CREDIT) }
    var balance by remember { mutableStateOf(base?.balance?.input() ?: "") }
    var rate by remember { mutableStateOf(base?.let { rateInput(it.annualRateBp) } ?: "") }
    var payment by remember { mutableStateOf(base?.payment?.input() ?: "") }
    var day by remember { mutableStateOf(base?.paymentDay?.toString() ?: "") }
    var payType by remember { mutableStateOf(base?.payType ?: PaymentType.ANNUITY) }
    var account by remember { mutableStateOf(base?.account ?: p.firstBudget().id) }
    var daily by remember { mutableStateOf(base?.dailyInterest ?: true) }
    var inStrategy by remember { mutableStateOf(base?.strategyOrder != null || base == null) }
    var reduce by remember { mutableStateOf(base?.reduce ?: ReduceMode.TERM) }
    var minPrepay by remember { mutableStateOf(base?.minPrepay?.takeIf { !it.isZero }?.input() ?: "") }
    var prepayDay by remember { mutableStateOf(base?.prepayDay?.takeIf { it > 0 }?.toString() ?: "") }
    val notIssued = stored?.issue?.let { it > today } ?: false
    var future by remember { mutableStateOf(notIssued) }
    var issue by remember { mutableStateOf(stored?.issue?.takeIf { it > today }) }
    var receiveTo by remember { mutableStateOf(stored?.receiveTo) }
    var skips by remember { mutableStateOf(base?.skips?.sorted()?.joinToString(", ") { it.my() } ?: "") }
    val parsedSkips = skips.split(',', ' ', ';').filter { it.isNotBlank() }.map { parseMy(it) }

    FormScreen(
        if (id == null) "Новый кредит" else name.ifBlank { "Кредит" }, onBack = { model.nav.pop() },
        subtitle = now?.let { o.plan.loanClosings[it.id]?.let { d -> "закроется по плану ${d.full()}" } },
        action = "Сохранить",
        onAction = {
            val bal = parseMoney(balance) ?: return@FormScreen model.say("Введите долг")
            val r = parseRate(rate) ?: return@FormScreen model.say("Введите ставку")
            val pay = parseMoney(payment) ?: return@FormScreen model.say("Введите платёж")
            val dd = day.toIntOrNull()?.takeIf { it in 1..31 } ?: return@FormScreen model.say("День платежа — от 1 до 31")
            if (parsedSkips.any { it == null }) return@FormScreen model.say("Каникулы — месяцы вида 03.2027 через запятую")
            val iss = issue
            if (future && (iss == null || iss <= today)) return@FormScreen model.say("Дата получения — в будущем")
            val order = if (!inStrategy) null else base?.strategyOrder ?: ((budget.profile.loans.mapNotNull { it.strategyOrder }.maxOrNull() ?: 0) + 1)
            try {
                val loan = Loan(
                    id = stored?.id ?: model.newId("loan"), name = name.trim().ifEmpty { kind.title }, balance = bal, annualRateBp = r, payment = pay,
                    paymentDay = dd, account = account, strategyOrder = order, reduce = reduce, kind = kind, payType = payType, dailyInterest = daily,
                    skips = parsedSkips.filterNotNull().toSet(), issue = if (future) issue else null, receiveTo = if (future) receiveTo else null,
                    prepayDay = prepayDay.toIntOrNull()?.coerceIn(0, 31) ?: 0, minPrepay = parseMoney(minPrepay) ?: Money.zero(),
                )
                if (model.execute(Edits.saveLoan(budget, stored, p.loans, loan, today))) model.nav.pop()
            } catch (e: IllegalArgumentException) {
                model.say(e.message ?: "Проверьте поля")
            }
        },
    ) {
        Field(name, { name = it }, "Название", hint = "Например, «Карта 27,9%» или «Ипотека»")
        FlowChips(LoanKind.entries.map { it to it.title }, kind) { kind = it }
        MoneyField(balance, { balance = it }, if (future) "Сумма кредита" else "Долг сейчас", hint = if (id != null && !future) "Изменение — поправка на сегодня; прошлые платежи не меняются" else null)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            RateField(rate, { rate = it }, "Ставка", Modifier.weight(1f))
            IntField(day, { day = it }, "День платежа", 1..31, Modifier.weight(1f))
        }
        FlowChips(PaymentType.entries.map { it to it.title }, payType) { payType = it }
        MoneyField(payment, { payment = it }, if (payType == PaymentType.DIFF) "Погашение долга в месяц" else "Платёж в месяц",
            hint = if (payType == PaymentType.DIFF) "Проценты начисляются сверху и уменьшаются с долгом" else null)
        FormLabel("Платить со счёта")
        AccountChips(p, account, { account = it })
        SwitchRow("Проценты по дням", "Как считают банки: долг × ставка × дни / дней в году. Выключите, если в договоре — месячные проценты.", daily) { daily = it }
        Separator()
        SwitchRow("В очереди досрочки", "Снежный ком гасит кредиты по очереди; порядок меняется в «Долгах»", inStrategy) { inStrategy = it }
        FormLabel("Досрочка уменьшает")
        Segmented(listOf("Срок", "Платёж"), if (reduce == ReduceMode.TERM) 0 else 1, { reduce = if (it == 0) ReduceMode.TERM else ReduceMode.PAYMENT }, compact = true)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MoneyField(minPrepay, { minPrepay = it }, "Мин. досрочка", Modifier.weight(1f), hint = "меньше банк не примет")
            IntField(prepayDay, { prepayDay = it }, "День досрочки", 0..31, Modifier.weight(1f), hint = "пусто — день стратегии")
        }
        Separator()
        if (id == null || notIssued) {
            SwitchRow("Кредит ещё не получен", "Например, ипотека через полгода: платежи начнутся после получения", future) { future = it }
            if (future) {
                DateField(issue, { issue = it }, "Дата получения", today)
                FormLabel("Деньги придут на")
                FlowChips(listOf<Pair<String?, String>>(null to "сразу на покупку") + p.accounts.map { it.id to it.name }, receiveTo) { receiveTo = it }
            }
        }
        Field(skips, { skips = it }, "Каникулы: месяцы без платежа", hint = "Например: 03.2027, 04.2027 — проценты копятся")
        if (stored != null) TermsBlock(model, o, stored)
        if (stored != null) {
            LinkText("График платежей") { model.nav.push(Route.LoanSchedule(stored.id)) }
            SecondaryButton(if (budget.opening.date < today && (stored.issue == null || stored.issue!! <= today)) "Закрыть кредит с сегодняшнего дня" else "Удалить",
                Modifier.fillMaxWidth(), Icons.Trash, pal.overspend) {
                if (model.execute(Edits.removeLoan(budget, stored, today))) model.nav.pop()
            }
        }
    }
}

/** Будущие изменения условий: с даты — новая ставка или платёж (например, после льготного периода). */
@Composable
private fun TermsBlock(model: AppModel, o: Overview, stored: Loan) {
    val today = o.now.date
    val upcoming = stored.terms.filter { it.from > today }
    var adding by remember { mutableStateOf(false) }
    var from by remember { mutableStateOf<Date?>(null) }
    var rate by remember { mutableStateOf("") }
    var payment by remember { mutableStateOf("") }
    FormLabel("Изменение условий с даты")
    upcoming.forEach { t ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "с ${t.from.full()}: " + listOfNotNull(t.rateBp?.let { rateText(it) }, t.payment?.let { "платёж ${it.rub()}" }, t.day?.let { "$it-го" }).joinToString(", "),
                Modifier.weight(1f), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurface,
            )
            Icon(Icons.Trash, "Убрать", Modifier.size(32.dp).clip(CircleShape).clickable {
                model.execute(Commands.EditProfile("Убрано изменение условий") { pr ->
                    pr.copy(loans = pr.loans.map { if (it.id == stored.id) it.copy(terms = it.terms - t) else it })
                })
            }.padding(6.dp), tint = pal.muted)
        }
    }
    if (!adding) Pill("Добавить изменение") { adding = true }
    else {
        DateField(from, { from = it }, "С даты", today)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            RateField(rate, { rate = it }, "Новая ставка", Modifier.weight(1f))
            MoneyField(payment, { payment = it }, "Новый платёж", Modifier.weight(1f), hint = "пусто — пересчитать")
        }
        PrimaryButton("Добавить", Modifier.fillMaxWidth()) {
            val f = from?.takeIf { it > today } ?: return@PrimaryButton model.say("Дата — в будущем")
            val r = parseRate(rate)
            val pay = parseMoney(payment)
            if (r == null && pay == null) return@PrimaryButton model.say("Укажите ставку или платёж")
            val term = LoanTerms(f, rateBp = r, payment = pay)
            if (model.execute(Commands.EditProfile("Условия кредита меняются с ${f.dayMonth()}") { pr ->
                    pr.copy(loans = pr.loans.map { l -> if (l.id == stored.id) l.copy(terms = (l.terms.filter { it.from != f } + term).sortedBy { it.from }) else l })
                })) adding = false
        }
    }
}

/** График платежей кредита по плану: платежи и досрочки до закрытия. */
@Composable
fun LoanScheduleScreen(model: AppModel, o: Overview, id: String) {
    val loan = o.profile.loans.firstOrNull { it.id == id }
    val events = o.plan.periods.flatMap { it.events }.filter { it.loanId == id && (it.kind == EventKind.LOAN_PAYMENT || it.kind == EventKind.PREPAY) }
    val byMonth = events.groupBy { it.date.yearMonth }
    Column(Modifier.fillMaxSize()) {
        SubHeader(loan?.name ?: "Кредит", "долг ${loan?.balance?.rub() ?: "—"}" + (o.plan.loanClosings[id]?.let { " · закроется ${it.full()}" } ?: ""), onBack = { model.nav.pop() })
        LazyColumn(Modifier.weight(1f).padding(horizontal = 12.dp), contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            item {
                CardBox(padding = 12) {
                    Line("Платежей впереди", Money(events.filter { it.kind == EventKind.LOAN_PAYMENT }.sumOf { it.amount.minor }).rub())
                    Line("Досрочек впереди", Money(events.filter { it.kind == EventKind.PREPAY }.sumOf { it.amount.minor }).rub(), valueColor = pal.prepay)
                    o.plan.interest[id]?.let { Line("Проценты до закрытия", Money(it).rub(), valueColor = pal.loan) }
                }
            }
            for ((ym, list) in byMonth) item(ym.toString()) {
                CardBox(padding = 12) {
                    Row {
                        Text(ym.title(), Modifier.weight(1f), fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurface)
                        Text(Money(list.sumOf { it.amount.minor }).rub(), fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurface)
                    }
                    list.forEach { e ->
                        Row {
                            Text("${e.date.dayShort()} · " + if (e.kind == EventKind.PREPAY) "досрочка" else "платёж", Modifier.weight(1f), fontSize = 13.sp, color = pal.muted)
                            Text(e.amount.rub(), fontSize = 13.sp, color = if (e.kind == EventKind.PREPAY) pal.prepay else MaterialTheme.colorScheme.onSurface)
                        }
                    }
                }
            }
            if (events.isEmpty()) item { Muted("Платежей по плану нет: кредит закрыт или ещё не получен.", Modifier.padding(8.dp)) }
        }
    }
}

/* ───────── настройки досрочки ───────── */

/** Снежный ком: сумма в месяц, день, счёт, с какого месяца, куда деньги после закрытия кредитов; сравнение сумм. */
@Composable
fun PrepaySettingsScreen(model: AppModel, o: Overview) {
    val budget = model.document.active ?: return
    val p = o.profile
    val today = o.now.date
    val s = p.strategy
    var on by remember { mutableStateOf(s != null) }
    var monthly by remember { mutableStateOf(s?.monthly?.input() ?: "") }
    var day by remember { mutableStateOf((s?.prepayDay ?: 26).toString()) }
    var account by remember { mutableStateOf(s?.account ?: p.firstBudget().id) }
    var start by remember { mutableStateOf(s?.startMonth?.my() ?: "") }
    var after by remember { mutableStateOf(s?.afterDone ?: AfterStrategy.SAVE) }
    var savings by remember { mutableStateOf(s?.savingsAccount ?: p.accounts.firstOrNull { !it.inBudget }?.id) }
    val amount = parseMoney(monthly)
    val variants = remember(o, amount) {
        val base = amount?.minor?.takeIf { it > 0 } ?: 1_000_000L
        val horizon = o.plan.periods.last().period.end
        PrepayVariants.compare(
            p.copy(strategy = (s ?: Strategy(Money(base), 26, account)).copy(monthly = Money(base))), today.plusDays(1), horizon,
            listOf(base / 2, base, base * 3 / 2, base * 2).map { Money((it / 100_000) * 100_000) }.distinct(),
        )
    }
    FormScreen("Досрочное погашение", onBack = { model.nav.pop() }, action = "Сохранить", onAction = {
        val strategy = if (!on) null else {
            val m = amount?.takeIf { it.minor > 0 } ?: return@FormScreen model.say("Введите сумму в месяц")
            val d = day.toIntOrNull()?.takeIf { it in 1..31 } ?: return@FormScreen model.say("День — от 1 до 31")
            if (start.isNotBlank() && parseMy(start) == null) return@FormScreen model.say("Месяц вида 03.2027")
            Strategy(m, d, account, after, if (after == AfterStrategy.SAVE) savings else null, parseMy(start))
        }
        if (model.execute(Edits.saveStrategy(budget, strategy, today, p.loans))) model.nav.pop()
    }) {
        SwitchRow("Снежный ком", "Каждый месяц — на первый кредит очереди; закрылся — его платёж добавляется к досрочке следующего", on) { on = it }
        if (on) {
            MoneyField(monthly, { monthly = it }, "Сумма в месяц", big = true)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IntField(day, { day = it }, "День", 1..31, Modifier.weight(1f))
                MonthField(start, { start = it }, "С месяца", Modifier.weight(1f), "сразу")
            }
            FormLabel("Со счёта")
            AccountChips(p, account, { account = it }, onlyBudget = true)
            FormLabel("Когда кредиты очереди закроются, эти деньги")
            FlowChips(listOf(AfterStrategy.SAVE to "откладывать в накопления", AfterStrategy.LIVING to "тратить на жизнь"), after) { after = it }
            if (after == AfterStrategy.SAVE) {
                val nonBudget = p.accounts.filter { !it.inBudget }
                if (nonBudget.isEmpty()) Muted("Счёта накоплений нет — деньги останутся на карте как накопления. Добавьте вклад или брокерский счёт в «Ещё → Счета».", size = 12)
                else FlowChips(nonBudget.map { it.id to it.name }, savings) { savings = it }
            }
            if (variants.isNotEmpty()) {
                Separator()
                Title("Что даёт сумма")
                variants.forEach { v ->
                    Line("${v.monthly.rub()} в месяц", v.done?.yearMonth?.my() ?: "позже", sub = "сбережёте ${v.interestSaved.rub()} процентов",
                        valueColor = if (amount != null && v.monthly == amount) pal.prepay else MaterialTheme.colorScheme.onSurface) { monthly = v.monthly.input() }
                }
                Muted("Без учёта нехватки денег на жизнь. Нажмите на строку, чтобы выбрать сумму.", size = 12)
            }
        }
        Notice("Новые условия действуют с завтрашнего дня: прошлые досрочки остаются как были.", Tone.INFO)
    }
}

/** Разовая досрочка: правка и удаление. */
@Composable
fun ExtraPrepayEditScreen(model: AppModel, o: Overview, id: String) {
    val budget = model.document.active ?: return
    val today = o.now.date
    val x = budget.profile.extraPrepays.firstOrNull { it.id == id }
    if (x == null) {
        FormScreen("Досрочка", onBack = { model.nav.pop() }) { Muted("Досрочка удалена.") }
        return
    }
    val p = o.profile
    var loanId by remember { mutableStateOf(x.loanId) }
    var amount by remember { mutableStateOf(x.amount.input()) }
    var date by remember { mutableStateOf<Date?>(x.date) }
    var reduce by remember { mutableStateOf(x.reduce) }
    var account by remember { mutableStateOf(x.account) }
    FormScreen("Разовая досрочка", onBack = { model.nav.pop() }, action = "Сохранить", onAction = {
        val a = parseMoney(amount)?.takeIf { it.minor > 0 } ?: return@FormScreen model.say("Введите сумму")
        val d = date?.takeIf { it > budget.opening.date } ?: return@FormScreen model.say("Дата — после начала учёта")
        val updated = ExtraPrepay(x.id, loanId, d, a, reduce, account)
        if (model.execute(Commands.EditProfile("Досрочка изменена") { pr -> pr.copy(extraPrepays = pr.extraPrepays.map { if (it.id == x.id) updated else it }) })) model.nav.pop()
    }) {
        FormLabel("Кредит")
        FlowChips(budget.profile.loans.filter { it.closedAt == null }.map { it.id to it.name }, loanId) { loanId = it }
        MoneyField(amount, { amount = it }, "Сумма", big = true)
        DateField(date, { date = it }, "Дата", today)
        FormLabel("Уменьшает")
        Segmented(listOf("Срок", "Платёж"), if (reduce == ReduceMode.TERM) 0 else 1, { reduce = if (it == 0) ReduceMode.TERM else ReduceMode.PAYMENT }, compact = true)
        FormLabel("Со счёта")
        AccountChips(p, account, { account = it }, onlyBudget = true)
        SecondaryButton("Удалить", Modifier.fillMaxWidth(), Icons.Trash, pal.overspend) {
            if (model.execute(Commands.EditProfile("Досрочка удалена") { pr -> pr.copy(extraPrepays = pr.extraPrepays.filter { it.id != x.id }) })) model.nav.pop()
        }
    }
}
