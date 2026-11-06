package com.wolfpaw.consigliere.claude.app.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wolfpaw.consigliere.claude.app.AddKind
import com.wolfpaw.consigliere.claude.app.AppModel
import com.wolfpaw.consigliere.claude.app.Route
import com.wolfpaw.consigliere.claude.app.Tab
import com.wolfpaw.consigliere.claude.app.color
import com.wolfpaw.consigliere.claude.app.dayMonth
import com.wolfpaw.consigliere.claude.app.dayShort
import com.wolfpaw.consigliere.claude.app.describe
import com.wolfpaw.consigliere.claude.app.full
import com.wolfpaw.consigliere.claude.app.icon
import com.wolfpaw.consigliere.claude.app.input
import com.wolfpaw.consigliere.claude.app.isIncoming
import com.wolfpaw.consigliere.claude.app.monthShort
import com.wolfpaw.consigliere.claude.app.parseMoney
import com.wolfpaw.consigliere.claude.app.plural
import com.wolfpaw.consigliere.claude.app.quoted
import com.wolfpaw.consigliere.claude.app.relative
import com.wolfpaw.consigliere.claude.app.rub
import com.wolfpaw.consigliere.claude.app.signed
import com.wolfpaw.consigliere.claude.app.signedRub
import com.wolfpaw.consigliere.claude.app.subtitle
import com.wolfpaw.consigliere.claude.app.title
import com.wolfpaw.consigliere.claude.app.ui.Big
import com.wolfpaw.consigliere.claude.app.ui.CardBox
import com.wolfpaw.consigliere.claude.app.ui.DateBadge
import com.wolfpaw.consigliere.claude.app.ui.Field
import com.wolfpaw.consigliere.claude.app.ui.Icons
import com.wolfpaw.consigliere.claude.app.ui.Line
import com.wolfpaw.consigliere.claude.app.ui.LinkText
import com.wolfpaw.consigliere.claude.app.ui.Muted
import com.wolfpaw.consigliere.claude.app.ui.Notice
import com.wolfpaw.consigliere.claude.app.ui.OperationRow
import com.wolfpaw.consigliere.claude.app.ui.RoundIcon
import com.wolfpaw.consigliere.claude.app.ui.SectionLabel
import com.wolfpaw.consigliere.claude.app.ui.Separator
import com.wolfpaw.consigliere.claude.app.ui.StackBar
import com.wolfpaw.consigliere.claude.app.ui.SubHeader
import com.wolfpaw.consigliere.claude.app.ui.Tile
import com.wolfpaw.consigliere.claude.app.ui.Title
import com.wolfpaw.consigliere.claude.app.ui.Tone
import com.wolfpaw.consigliere.claude.app.ui.pal
import com.wolfpaw.consigliere.claude.core.Date
import com.wolfpaw.consigliere.claude.core.EventKind
import com.wolfpaw.consigliere.claude.core.Money
import com.wolfpaw.consigliere.claude.core.Overview
import com.wolfpaw.consigliere.claude.core.Period
import com.wolfpaw.consigliere.claude.core.Periods
import com.wolfpaw.consigliere.claude.core.PrepayPriority
import com.wolfpaw.consigliere.claude.core.Snapshot
import com.wolfpaw.consigliere.claude.core.Transfer
import com.wolfpaw.consigliere.claude.core.store.Commands

/** Что показывает «Сегодня» о выбранном периоде. */
private data class PeriodView(
    val period: Period,
    val state: Int, // -1 прошлый, 0 текущий, 1 будущий
    val allocated: Money?,
    val spent: Money,
    val manual: Boolean,
)

/**
 * «Сегодня»: сколько осталось на жизнь до конца периода, что сделать сейчас (досрочка, перевод, нехватка),
 * операции периода и ближайшие события. Периоды листаются ‹ ›. Внизу — деньги на счетах.
 */
@Composable
fun TodayScreen(model: AppModel, o: Overview) {
    val budget = model.document.active ?: return
    val nav = model.nav
    val today = o.now.date
    val profile = o.profile
    val shownStart = nav.todayPeriod
    val period = shownStart?.let { Periods.containing(it, profile.periodPolicy) } ?: o.current
    val view = remember(o, period) {
        when {
            period == o.current -> PeriodView(period, 0, o.allocated, o.consumed.total, profile.liveOverrides.containsKey(period.start))
            period.end < today -> PeriodView(period, -1, budget.locked[period.start], o.ledger.consumptionIn(period).total, false)
            else -> {
                val row = o.plan.periods.firstOrNull { it.period == period }
                PeriodView(period, 1, row?.living, Money.zero(), row?.livingManual == true)
            }
        }
    }
    var editLiving by remember { mutableStateOf(false) }
    var showAll by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.weight(1f).padding(horizontal = 12.dp), contentPadding = PaddingValues(bottom = 88.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { PeriodSwitcher(model, o, view) }
            item { MainCard(model, o, view) { editLiving = true } }

            if (view.state == 0) {
                // Досрочка этого периода — напоминание, сколько и куда внести.
                val prepays = o.plan.periods.first().events.filter { it.kind == EventKind.PREPAY }
                if (prepays.isNotEmpty()) item {
                    CardBox(bg = pal.prepay.copy(alpha = 0.10f)) {
                        prepays.forEach { e ->
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Icon(Icons.Bolt, null, Modifier.width(20.dp), tint = pal.prepay)
                                Column(Modifier.weight(1f)) {
                                    Text("Внести досрочно ${e.amount.rub()}", fontWeight = FontWeight.Bold, color = pal.prepay, fontSize = 15.sp)
                                    Muted("на «${e.title}» · ${e.date.relative(today)} · с ${profile.quoted(e.account)}", size = 12)
                                }
                            }
                        }
                        o.plan.prepayCuts[today.yearMonth]?.let { (was, now) ->
                            Muted("Снижено с ${was.rub()} до ${now.rub()}: в этом месяце денег не хватает на всё.", color = pal.warningInk, size = 12)
                        }
                    }
                }
                // Не хватит на конкретном счёте — перевести с другого.
                o.liquidity.advice.filter { it.date <= today.plusDays(10) }.forEach { a ->
                    item {
                        val reason = a.reasons.firstOrNull()
                        val now = a.date <= today
                        Notice(
                            "На ${profile.quoted(a.to)} не хватит ${a.amount.rub()}" + (reason?.let { " к ${it.date.dayMonth()} — ${it.title()}" } ?: "") +
                                ". Траты на жизнь считаются с ${profile.quoted(profile.budgetIds.first())}.",
                            Tone.WARN, title = if (now) "Перевести сегодня" else "Перевести ${a.date.relative(today)}",
                            action = if (now) "Перевёл ${a.amount.rub()} с ${profile.quoted(a.from)}" else null,
                            onAction = {
                                model.execute(Commands.AddFact(Transfer(model.newId("t"), model.now(), a.amount, a.from, a.to), "Записан перевод ${a.amount.rub()}"))
                            },
                        )
                    }
                }
                o.plan.deficit?.let { d ->
                    item {
                        Notice("Платежи и траты на эти даты больше денег на счетах: не хватает ${(-d.minimum).rub()} к ${d.minimumDate.dayMonth()}. " +
                            "Перенесите или уменьшите трату по плану, уменьшите досрочку или добавьте доход.", Tone.DANGER, title = "Не хватит денег",
                            onClick = { nav.openMonth(d.period.month) })
                    }
                }
                if (o.remaining.isNegative) item {
                    Notice(
                        "Потрачено больше на ${(-o.remaining).rub()}. " + if (profile.priority == PrepayPriority.KEEP_LIVING)
                            "Перерасход покрывается из ближайшей досрочки." else "Следующие периоды пересчитаны: на жизнь в них немного меньше.",
                        Tone.DANGER,
                    )
                }
            }

            item { Operations(model, o, view) }

            if (view.state == 0) {
                val upcoming = o.plan.periods.asSequence().flatMap { it.events }
                    .filter { it.date <= today.plusDays(10) && it.kind != EventKind.GOAL }.take(8).toList()
                if (upcoming.isNotEmpty()) {
                    item { SectionLabel("Ближайшие события") }
                    item {
                        CardBox(padding = 12) {
                            upcoming.forEachIndexed { i, e ->
                                if (i > 0) Separator()
                                val c = e.kind.color(pal)
                                OperationRow(
                                    badge = { DateBadge(e.date.day, e.date.monthShort(), c) },
                                    title = e.title(),
                                    subtitle = (e.date - today).let { d -> if (d == 1) "завтра" else "через ${plural(d, "день", "дня", "дней")}" } + " · " + e.subtitle(profile),
                                    amount = e.signed(),
                                    amountColor = if (e.isIncoming) pal.live else MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }
            }
        }
        PinnedMoney(model, o, showAll) { showAll = !showAll }
    }

    if (editLiving) LivingDialog(model, o, view.period) { editLiving = false }
}

@Composable
private fun PeriodSwitcher(model: AppModel, o: Overview, v: PeriodView) {
    val nav = model.nav
    val policy = o.profile.periodPolicy
    Row(Modifier.fillMaxWidth().padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { nav.todayPeriod = Periods.containing(v.period.start.minusDays(1), policy).start }) { Icon(Icons.Back, "Предыдущий период") }
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("${v.period.start.dayShort()} – ${v.period.end.dayShort()}", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground)
            Text(
                when (v.state) { 0 -> "текущий период"; -1 -> "прошлый период — вернуться к сегодня"; else -> "будущий период — вернуться к сегодня" },
                Modifier.clip(RoundedCornerShape(6.dp)).clickable(enabled = v.state != 0) { nav.todayPeriod = null }.padding(horizontal = 4.dp),
                fontSize = 12.sp, color = if (v.state == 0) pal.muted else MaterialTheme.colorScheme.primary,
            )
        }
        IconButton(onClick = { nav.todayPeriod = v.period.end.plusDays(1) }) { Icon(Icons.Forward, "Следующий период") }
    }
}

/** Главная карточка (вариант Б): крупный остаток, полоса потраченного, дни периода. */
@Composable
private fun MainCard(model: AppModel, o: Overview, v: PeriodView, onEdit: () -> Unit) {
    val today = o.now.date
    val allocated = v.allocated
    val left = allocated?.let { it - v.spent }
    val over = left?.isNegative == true
    CardBox(padding = 18) {
        Muted(
            when (v.state) {
                0 -> "Осталось на жизнь до ${v.period.end.dayMonth()}"
                -1 -> "Итог периода на жизнь"
                else -> "На жизнь в этом периоде"
            },
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Big(
                when {
                    left == null -> "—"
                    v.state == 1 -> allocated?.rub() ?: "—"
                    over -> "−" + (-left).rub()
                    else -> left.rub()
                },
                40, if (over) pal.overspend else if (v.state == 1) MaterialTheme.colorScheme.onSurface else pal.live, Modifier.weight(1f),
            )
            if (v.manual) { Icon(Icons.Lock, "Своя сумма", Modifier.width(18.dp), tint = pal.muted); Spacer(Modifier.width(6.dp)) }
            if (v.state >= 0) RoundIcon(Icons.Edit, "Изменить сумму на жизнь", onClick = onEdit)
        }
        if (allocated != null && v.state <= 0) {
            val spent = v.spent.minor.coerceAtLeast(0)
            StackBar(
                if (over) listOf(allocated.minor to pal.reserve, (spent - allocated.minor) to pal.overspend)
                else listOf(spent to pal.reserve, (allocated.minor - spent) to pal.live),
                14.dp,
            )
            Row {
                Text("Потрачено ", fontSize = 13.sp, color = pal.muted)
                Text(v.spent.rub(), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.weight(1f))
                Text("из ${allocated.rub()}", fontSize = 13.sp, color = pal.muted)
            }
        }
        if (v.state == 0) {
            DaysStrip(v.period, today)
            val daysLeft = v.period.end - today + 1
            if (left != null && !over && left.minor > 0) {
                Muted("≈ ${Money(left.minor / daysLeft).rub()} в день · ${plural(daysLeft, "день", "дня", "дней")} до конца периода")
            }
            LinkText("Как посчитано") { model.nav.push(Route.Explain) }
        } else if (v.state == 1) {
            Muted("${plural(v.period.days, "день", "дня", "дней")} · сумма закрепится в первый день периода")
        }
    }
}

/** Дни периода полоской: прошедшие — заполнены, сегодня — в рамке. */
@Composable
private fun DaysStrip(p: Period, today: Date) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            for (d in p.start..p.end) {
                val past = d < today
                val now = d == today
                Box(
                    Modifier.weight(1f).height(10.dp).clip(RoundedCornerShape(5.dp))
                        .background(if (past) pal.muted.copy(alpha = 0.55f) else if (now) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
                        .then(if (now) Modifier.border(1.5.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(5.dp)) else Modifier),
                )
            }
        }
        Row {
            Text(p.start.dayShort(), fontSize = 11.sp, color = pal.muted)
            Spacer(Modifier.weight(1f))
            Text("день ${today - p.start + 1} из ${p.days}", fontSize = 11.sp, color = pal.muted)
            Spacer(Modifier.weight(1f))
            Text(p.end.dayShort(), fontSize = 11.sp, color = pal.muted)
        }
    }
}

/** Операции периода: плановые (уже прошли), записи, сверки. Нажатие — правка. */
@Composable
private fun Operations(model: AppModel, o: Overview, v: PeriodView) {
    val budget = model.document.active ?: return
    val today = o.now.date
    val profile = o.profile
    val until = if (v.state == 0) today else v.period.end
    data class Op(val date: Date, val order: Int, val title: String, val sub: String, val amount: String, val color: androidx.compose.ui.graphics.Color, val factId: String?)
    val ops = buildList {
        val scheduled = if (v.state == 1) o.plan.periods.firstOrNull { it.period == v.period }?.events.orEmpty()
        else o.ledger.scheduled.filter { it.date in v.period && it.date <= until }
        for (e in scheduled) if (e.kind != EventKind.GOAL) add(Op(e.date, 0, e.title(), e.subtitle(profile), e.signed(), if (e.isIncoming) pal.live else e.kind.color(pal), null))
        for (f in budget.facts) {
            if (f is Snapshot || f.at.date !in v.period || f.at.date > until) continue
            val (t, s) = f.describe(profile)
            add(Op(f.at.date, 1, t, s, f.signed(), if (f is com.wolfpaw.consigliere.claude.core.Receipt) pal.live else MaterialTheme.colorScheme.onSurface, f.id))
        }
        for (r in o.ledger.reconciliations) if (r.at.date in v.period) {
            val change = r.estimatedChange
            if (!change.isZero) add(Op(r.at.date, 2, if (change.minor > 0) "Не записано (по остаткам)" else "Осталось больше — на следующие периоды",
                "на счетах по расчёту ${r.expectedBudget.rub()}, введено ${r.enteredBudget.rub()}", (-change).signedRub(), pal.muted, r.snapshotId))
        }
    }.sortedWith(compareByDescending<Op> { it.date }.thenByDescending { it.order })
    SectionLabel(if (v.state == 0) "С ${v.period.start.dayMonth()} по сегодня" else "Операции периода", "все траты") { model.nav.tab = Tab.SPEND }
    CardBox(padding = 12) {
        if (ops.isEmpty()) Muted("Пока ничего. Нажмите «+», чтобы записать трату, или введите остатки — незаписанные траты посчитаются сами.")
        ops.forEachIndexed { i, op ->
            if (i > 0) Separator()
            OperationRow(
                badge = { Text(op.date.dayShort(), Modifier.width(48.dp), fontSize = 12.sp, color = pal.muted) },
                title = op.title, subtitle = op.sub, amount = op.amount, amountColor = op.color,
                onClick = op.factId?.let { id ->
                    {
                        if (budget.facts.any { it.id == id && it is Snapshot }) model.nav.push(Route.Recon(id)) else model.nav.push(Route.FactEdit(id))
                    }
                },
            )
        }
    }
}

/** Закреплённый снизу блок: деньги на счетах. */
@Composable
private fun PinnedMoney(model: AppModel, o: Overview, showAll: Boolean, toggle: () -> Unit) {
    val p = o.profile
    val balances = o.ledger.balances
    val budgetSum = o.ledger.budgetBalance(p)
    val earmarked = o.ledger.earmarked(p)
    Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 8.dp) {
        Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth().clickable(onClick = toggle), verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f)) {
                    Muted("На картах и счетах бюджета", size = 12)
                    Text(budgetSum.rub(), fontWeight = FontWeight.Bold, fontSize = 17.sp, color = MaterialTheme.colorScheme.onSurface)
                }
                if (!earmarked.isZero) Column(horizontalAlignment = Alignment.End) {
                    Muted("из них на цели", size = 12)
                    Text(earmarked.rub(), fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = pal.savings)
                }
                Icon(if (showAll) Icons.Down else Icons.Up, null, Modifier.padding(start = 8.dp).width(18.dp), tint = pal.muted)
            }
            if (showAll) {
                p.accounts.chunked(2).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEachIndexed { i, a ->
                            val color = if (a.inBudget) pal.tiles[i % 2] else pal.savings
                            Tile(a.name, (balances[a.id] ?: Money.zero()).rub(), color, Modifier.weight(1f).height(84.dp),
                                sub = if (a.inBudget) null else "накопления", icon = a.kind.icon()) { model.nav.sheet = AddKind.BALANCES }
                        }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
                Text("Ввести остатки", Modifier.fillMaxWidth().clickable { model.nav.sheet = AddKind.BALANCES }.padding(4.dp),
                    textAlign = TextAlign.Center, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

/** Своя сумма на жизнь в периоде: действует только в нём, помечается замочком; разница уходит в следующие периоды. */
@Composable
internal fun LivingDialog(model: AppModel, o: Overview, period: Period, close: () -> Unit) {
    val p = o.profile
    val current = p.liveOverrides[period.start] ?: if (period == o.current) o.allocated else o.plan.periods.firstOrNull { it.period == period }?.living
    val recommended = o.plan.recommended[period.start] ?: (if (period == o.current) model.document.active?.locked?.get(period.start) else null)
    var text by remember { mutableStateOf(current?.input() ?: "") }
    val value = parseMoney(text)?.takeIf { !it.isNegative }
    AlertDialog(
        onDismissRequest = close,
        title = { Text("На жизнь ${period.title()}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Field(text, { text = it }, "Своя сумма", keyboard = KeyboardType.Decimal, suffix = "₽")
                if (recommended != null && period != o.current) Line("Расчёт приложения", recommended.rub(), valueColor = pal.live)
                Muted("Своя сумма действует только в этом периоде и помечается замочком. Разница уходит в следующие периоды.")
            }
        },
        confirmButton = {
            TextButton(enabled = value != null, onClick = {
                val v = value ?: return@TextButton
                model.execute(Commands.EditProfile("Своя сумма на жизнь ${v.rub()}") { it.copy(liveOverrides = it.liveOverrides + (period.start to v)) })
                close()
            }) { Text("Сохранить") }
        },
        dismissButton = {
            if (p.liveOverrides.containsKey(period.start)) TextButton(onClick = {
                model.execute(Commands.EditProfile("Сумма на жизнь — по расчёту") { it.copy(liveOverrides = it.liveOverrides - period.start) })
                close()
            }) { Text("Вернуть расчёт") }
            else TextButton(onClick = close) { Text("Отмена") }
        },
    )
}

/** «Как посчитано»: откуда сумма периода и уровень жизни в месяц. Все числа — из того же расчёта. */
@Composable
fun ExplainScreen(model: AppModel, o: Overview) {
    val period = o.current
    val segment = o.plan.segments.firstOrNull()
    val upTo = segment?.to ?: period
    val rows = o.plan.periods.filter { it.period <= upTo }
    fun sum(f: (com.wolfpaw.consigliere.claude.core.PlanPeriod) -> Money) = Money(rows.sumOf { f(it).minor })
    Column(Modifier.fillMaxSize()) {
        SubHeader("Как посчитано", onBack = { model.nav.pop() })
        LazyColumn(Modifier.weight(1f).padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                CardBox {
                    Title("Этот период, ${period.title()}")
                    Line("Выделено на жизнь", o.allocated.rub())
                    Line("Записано трат", (-o.consumed.recorded).signedRub())
                    if (!o.consumed.estimated.isZero) Line("Без категории, по сверке", (-o.consumed.estimated).signedRub())
                    Separator()
                    Line(if (o.remaining.isNegative) "Перерасход" else "Осталось", o.remaining.rub(), bold = true)
                    Muted("Сумма закрепляется в первый день периода. Сумма месяца делится между его периодами по числу дней: " +
                        "в этом периоде ${plural(period.days, "день", "дня", "дней")} из ${period.monthDays}.")
                }
            }
            if (segment != null && rows.isNotEmpty()) item {
                CardBox {
                    Title("Откуда ${segment.monthlyLiving.rub()} в месяц")
                    Line("Свободные деньги сейчас", rows.first().start.rub())
                    Line("Поступит до ${upTo.end.dayMonth()}", sum { it.income }.signedRub(), valueColor = pal.live)
                    Line("Кредиты", (-sum { it.loanPayments }).signedRub())
                    Line("Постоянные платежи", (-sum { it.bills }).signedRub())
                    if (!sum { it.prepay }.isZero) Line("Досрочка", (-sum { it.prepay }).signedRub())
                    if (!sum { it.planned }.isZero) Line("Траты по плану", (-sum { it.planned }).signedRub())
                    if (!sum { it.savings }.isZero) Line("Накопления и цели", (-sum { it.savings }).signedRub())
                    Line("Ещё на жизнь в этом периоде", (-rows.first().living).signedRub())
                    Separator()
                    Line("На жизнь до ${upTo.end.dayMonth()}", Money(rows.drop(1).sumOf { it.living.minor }).rub(), bold = true)
                    Line("Останется ${upTo.end.dayMonth()}", rows.last().end.rub())
                    Muted("${upTo.end.full()} — узкое место: денег меньше всего. Если тратить больше, к этому дню не хватит на платежи. " +
                        "Поэтому до него каждый месяц одинаково, а после сумма считается заново.")
                }
            }
            if (o.plan.segments.size > 1) item {
                CardBox {
                    Title("Ступеньки дальше")
                    o.plan.segments.take(8).forEach { s -> Line("с ${s.from.start.full()}", "${s.monthlyLiving.rub()} в месяц") }
                    Muted("Сумма растёт, когда закрываются кредиты и освобождаются платежи. Подробно — «План → События».")
                }
            }
            item {
                CardBox {
                    Title("Перерасход и экономия")
                    Muted("Потратили меньше — остаток не сгорает, а распределяется на следующие периоды до узкого места. " +
                        (if (o.profile.priority == PrepayPriority.KEEP_LIVING) "Перерасход покрывается из ближайшей досрочки (так выбрано в «Долгах»)."
                        else "Перерасход тоже распределяется: следующие периоды получают немного меньше."))
                }
            }
        }
    }
}
