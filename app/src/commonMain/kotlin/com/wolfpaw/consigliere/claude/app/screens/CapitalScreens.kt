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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import com.wolfpaw.consigliere.claude.app.dayShort
import com.wolfpaw.consigliere.claude.app.full
import com.wolfpaw.consigliere.claude.app.icon
import com.wolfpaw.consigliere.claude.app.input
import com.wolfpaw.consigliere.claude.app.my
import com.wolfpaw.consigliere.claude.app.parseMoney
import com.wolfpaw.consigliere.claude.app.parseMy
import com.wolfpaw.consigliere.claude.app.parseRate
import com.wolfpaw.consigliere.claude.app.pct
import com.wolfpaw.consigliere.claude.app.quoted
import com.wolfpaw.consigliere.claude.app.rateInput
import com.wolfpaw.consigliere.claude.app.rateText
import com.wolfpaw.consigliere.claude.app.rub
import com.wolfpaw.consigliere.claude.app.signedRub
import com.wolfpaw.consigliere.claude.app.title
import com.wolfpaw.consigliere.claude.app.titleLower
import com.wolfpaw.consigliere.claude.app.ui.Big
import com.wolfpaw.consigliere.claude.app.ui.CardBox
import com.wolfpaw.consigliere.claude.app.ui.DateField
import com.wolfpaw.consigliere.claude.app.ui.Dot
import com.wolfpaw.consigliere.claude.app.ui.Field
import com.wolfpaw.consigliere.claude.app.ui.FormScreen
import com.wolfpaw.consigliere.claude.app.ui.Icons
import com.wolfpaw.consigliere.claude.app.ui.Legend
import com.wolfpaw.consigliere.claude.app.ui.Line
import com.wolfpaw.consigliere.claude.app.ui.LineChart
import com.wolfpaw.consigliere.claude.app.ui.LinkText
import com.wolfpaw.consigliere.claude.app.ui.Muted
import com.wolfpaw.consigliere.claude.app.ui.NavRow
import com.wolfpaw.consigliere.claude.app.ui.Notice
import com.wolfpaw.consigliere.claude.app.ui.Pill
import com.wolfpaw.consigliere.claude.app.ui.PrimaryButton
import com.wolfpaw.consigliere.claude.app.ui.Progress
import com.wolfpaw.consigliere.claude.app.ui.SecondaryButton
import com.wolfpaw.consigliere.claude.app.ui.SectionLabel
import com.wolfpaw.consigliere.claude.app.ui.Segmented
import com.wolfpaw.consigliere.claude.app.ui.Separator
import com.wolfpaw.consigliere.claude.app.ui.StackBar
import com.wolfpaw.consigliere.claude.app.ui.SubHeader
import com.wolfpaw.consigliere.claude.app.ui.SwitchRow
import com.wolfpaw.consigliere.claude.app.ui.Title
import com.wolfpaw.consigliere.claude.app.ui.Tone
import com.wolfpaw.consigliere.claude.app.ui.pal
import com.wolfpaw.consigliere.claude.core.CapitalForecast
import com.wolfpaw.consigliere.claude.core.CapitalPhase
import com.wolfpaw.consigliere.claude.core.CapitalPlanner
import com.wolfpaw.consigliere.claude.core.Date
import com.wolfpaw.consigliere.claude.core.Goal
import com.wolfpaw.consigliere.claude.core.GoalOp
import com.wolfpaw.consigliere.claude.core.InvestCatalog
import com.wolfpaw.consigliere.claude.core.InvestStrategy
import com.wolfpaw.consigliere.claude.core.Money
import com.wolfpaw.consigliere.claude.core.Overview
import com.wolfpaw.consigliere.claude.core.SaveMode
import com.wolfpaw.consigliere.claude.core.YearMonth
import com.wolfpaw.consigliere.claude.core.store.Commands

/**
 * «Капитал»: что есть сейчас, дорожная карта (долги → подушка → первый миллион → жить на проценты),
 * советы с числами, стратегии вложений с прогнозом, цели и счета накоплений. Для тех, кто гасит, копит и инвестирует.
 */
@Composable
fun CapitalScreen(model: AppModel, o: Overview) {
    var real by remember { mutableStateOf(false) }
    val c = remember(o, real) {
        if (!real) o.capital
        else CapitalPlanner.forecast(o.profile, o.plan, o.ledger.balances, o.ledger.goalTotals, o.budgetCash, o.capital.strategy, realMoney = true)
    }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp), contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { NetWorth(o) }
        item { Roadmap(o, c) }
        item { Advice(model, o) }
        item { Forecast(c, real) { real = it } }
        item { SectionLabel("Стратегии вложений", "как выбрать") { model.nav.push(Route.StrategyInfo(o.capital.strategy?.id ?: InvestCatalog.BALANCED.id)) } }
        item { Strategies(model, o) }
        item { SectionLabel("Цели", "добавить") { model.nav.push(Route.GoalEdit(null)) } }
        item { Goals(model, o) }
        item { SectionLabel("Счета накоплений", "добавить") { model.nav.push(Route.AccountEdit(null)) } }
        item { SavingsAccounts(model, o) }
        item {
            CardBox(padding = 12) {
                NavRow("Как откладывать", o.profile.savings.mode.title + " · в среднем ${o.capital.savingPerMonth.rub()} в месяц за год", Icons.Settings) {
                    model.nav.push(Route.SavingsSettings)
                }
            }
        }
    }
}

@Composable
private fun NetWorth(o: Overview) {
    val savings = o.capital.now.savings
    val budget = o.budgetCash
    val debt = o.debts.total
    val net = savings + budget - debt
    CardBox {
        Muted("Капитал сейчас: всё своё минус долги")
        Big(net.rub(), 32, if (net.isNegative) pal.loan else pal.live)
        StackBar(listOf(savings.minor to pal.savings, budget.minor.coerceAtLeast(0) to pal.live, debt.minor to pal.loan), 10.dp)
        Line("Накопления и цели", savings.rub(), valueColor = pal.savings)
        Line("Деньги на картах (без отложенного на цели)", budget.rub(), valueColor = pal.live)
        if (!debt.isZero) Line("Долги", (-debt).signedRub(), valueColor = pal.loan)
    }
}

/** Дорожная карта: этапы с датами по плану; текущий выделен. */
@Composable
private fun Roadmap(o: Overview, c: CapitalForecast) {
    val today = o.now.date.yearMonth
    data class Step(val phase: CapitalPhase, val title: String, val text: String, val at: String?, val done: Boolean)
    val debtDone = o.debts.total.isZero
    val steps = listOf(
        Step(CapitalPhase.DEBTS, "Погасить кредиты", if (debtDone) "Долгов нет" else "Сейчас ${o.debts.total.rub()}",
            (o.debts.strategyDone ?: c.debtFreeAt)?.full(), debtDone),
        Step(CapitalPhase.CUSHION, "Подушка безопасности", "${c.cushionTarget.rub()} — ${o.profile.savings.cushionMonths} мес. расходов по ${c.monthlyExpense.rub()}",
            c.cushionAt?.titleLower(), c.cushionAt?.let { it <= today } == true),
        Step(CapitalPhase.GROWTH, "Первый миллион", "Накопления минус долги — 1 000 000 ₽", c.millionAt?.titleLower(), c.millionAt?.let { it <= today } == true),
        Step(CapitalPhase.FREE, "Жить на проценты", "${c.freedomCapital.rub()} в сегодняшних деньгах: 4% в год покрывают расходы", c.freedomAt?.titleLower(),
            c.freedomAt?.let { it <= today } == true),
    )
    CardBox {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Title("Дорожная карта", Modifier.weight(1f))
            Text(c.phase.title, fontSize = 12.sp, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
        }
        steps.forEachIndexed { i, s ->
            val current = s.phase == c.phase
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    Modifier.size(28.dp).clip(CircleShape).background(
                        when {
                            s.done -> pal.live
                            current -> MaterialTheme.colorScheme.primary
                            else -> MaterialTheme.colorScheme.surfaceVariant
                        },
                    ),
                    contentAlignment = Alignment.Center,
                ) {
                    if (s.done) Icon(Icons.Check, null, Modifier.size(16.dp), tint = Color.White)
                    else Text("${i + 1}", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = if (current) Color.White else pal.muted)
                }
                Column(Modifier.weight(1f)) {
                    Text(s.title, fontSize = 15.sp, fontWeight = if (current) FontWeight.Bold else FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface)
                    Muted(s.text, size = 12)
                }
                Text(if (s.done) "готово" else s.at ?: "позже 30 лет", fontSize = 12.sp, color = if (s.done) pal.live else pal.muted)
            }
        }
        Muted("Даты — по вашему плану: что остаётся после жизни и платежей, уходит в накопления по выбранному правилу, с доходностью стратегии.", size = 12)
    }
}

@Composable
private fun Advice(model: AppModel, o: Overview) {
    val advice = remember(o) { CapitalPlanner.advice(o.profile, o.plan, o.capital, o.debts) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        advice.forEach { a ->
            CardBox(bg = pal.nowBg) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Target, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                    Text(a.title, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                }
                Text(a.text, fontSize = 14.sp, lineHeight = 19.sp, color = MaterialTheme.colorScheme.onSurface)
                a.strategyId?.let { id -> LinkText("Подробнее о стратегии") { model.nav.push(Route.StrategyInfo(id)) } }
            }
        }
    }
}

@Composable
private fun Forecast(c: CapitalForecast, real: Boolean, onReal: (Boolean) -> Unit) {
    val yearly = c.points.filterIndexed { i, _ -> i % 12 == 0 }
    CardBox {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Title("Прогноз накоплений", Modifier.weight(1f))
            Text(c.strategy?.name ?: "по ставкам счетов", fontSize = 12.sp, color = pal.muted)
        }
        Segmented(listOf("В рублях будущего", "В сегодняшних деньгах"), if (real) 1 else 0, { onReal(it == 1) }, compact = true)
        LineChart(listOf(yearly.map { it.savings.minor } to pal.savings, yearly.map { it.contributed.minor } to pal.muted))
        Legend(listOf(pal.savings to "накопления с доходом", pal.muted to "вложено своих"))
        listOf(5, 10, 20, 30).forEach { y ->
            val pnt = c.at(y)
            Line("Через ${com.wolfpaw.consigliere.claude.app.plural(y, "год", "года", "лет")}", pnt.savings.rub(), sub = "вложено ${pnt.contributed.rub()}", valueColor = pal.savings)
        }
        Muted("Доходность ${rateText(c.returnBp)} в год" + if (real) " минус инфляция." else " (с инфляцией). Взносы — из плана; после его конца — как в последний год.", size = 12)
    }
}

/** Все стратегии рядом: капитал через 10 и 20 лет, когда свобода. Выбранная — с рамкой. */
@Composable
private fun Strategies(model: AppModel, o: Overview) {
    val list = remember(o) { CapitalPlanner.compare(o.profile, o.plan, o.ledger.balances, o.ledger.goalTotals, o.budgetCash) }
    val chosen = o.profile.savings.strategyId
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        list.forEach { f ->
            val s = f.strategy ?: return@forEach
            CardBox(padding = 12, border = if (s.id == chosen) MaterialTheme.colorScheme.primary else null, onClick = { model.nav.push(Route.StrategyInfo(s.id)) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(s.name, Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                    RiskDots(s.risk)
                }
                AllocationBar(s)
                Row {
                    Column(Modifier.weight(1f)) { Muted("через 10 лет", size = 11); Text(f.at(10).savings.rub(), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = pal.savings) }
                    Column(Modifier.weight(1f)) { Muted("через 20 лет", size = 11); Text(f.at(20).savings.rub(), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = pal.savings) }
                    Column(Modifier.weight(1f)) { Muted("свобода", size = 11); Text(f.freedomAt?.my() ?: "> 30 лет", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface) }
                }
                if (s.id == chosen) Text("Выбрана", fontSize = 12.sp, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun RiskDots(risk: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
        Muted("риск", size = 11)
        Spacer(Modifier.width(2.dp))
        for (i in 1..5) Dot(if (i <= risk) pal.bill else MaterialTheme.colorScheme.surfaceVariant, 7.dp)
    }
}

private val assetColors = listOf(Color(0xFF8B93A1), Color(0xFF3557D6), Color(0xFF7652D6), Color(0xFF1E9A5F), Color(0xFFD79A00))

private fun colorOf(assetId: String): Color = assetColors[InvestCatalog.assets.indexOfFirst { it.id == assetId }.coerceAtLeast(0)]

@Composable
private fun AllocationBar(s: InvestStrategy) {
    StackBar(s.allocation.map { (a, pctValue) -> pctValue.toLong() to colorOf(a.id) }, 8.dp)
}

@Composable
private fun Goals(model: AppModel, o: Overview) {
    val goals = o.profile.goals
    CardBox(padding = 12) {
        if (goals.isEmpty()) {
            Muted("Отпуск, ремонт, машина, подушка — задайте сумму и срок, и приложение будет откладывать на цель каждый месяц. Деньги цели в «на жизнь» не входят.")
            return@CardBox
        }
        goals.forEachIndexed { i, g ->
            if (i > 0) Separator()
            val saved = o.ledger.goalTotals[g.id] ?: Money.zero()
            val frac = if (g.target.minor > 0) saved.minor.toFloat() / g.target.minor else 0f
            Column(Modifier.fillMaxWidth().clickable { model.nav.push(Route.GoalEdit(g.id)) }.padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(g.name + if (g.closed) " · закрыта" else "", Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                    Text(saved.rub() + if (g.target.minor > 0) " из ${g.target.rub()}" else "", fontSize = 13.sp, color = pal.savings, fontWeight = FontWeight.SemiBold)
                }
                if (g.target.minor > 0) Progress(frac, pal.savings, 6.dp)
                Muted(
                    listOfNotNull(
                        g.monthly.takeIf { it.minor > 0 }?.let { "${it.rub()} в месяц" },
                        g.deadline?.let { "к ${it.titleLower()}" },
                        "на ${o.profile.quoted(g.account)}",
                    ).joinToString(" · "),
                    size = 12,
                )
            }
        }
    }
}

@Composable
private fun SavingsAccounts(model: AppModel, o: Overview) {
    val list = o.profile.accounts.filter { !it.inBudget }
    CardBox(padding = 12) {
        if (list.isEmpty()) {
            Muted("Вклад, накопительный, брокерский счёт или ИИС — добавьте, чтобы видеть рост накоплений и прогноз по их ставкам.")
            return@CardBox
        }
        list.forEachIndexed { i, a ->
            if (i > 0) Separator()
            NavRow(a.name, a.kind.title + (if (a.rateBp > 0) " · ${rateText(a.rateBp)} годовых" else ""), a.kind.icon(), (o.ledger.balances[a.id] ?: Money.zero()).rub()) {
                model.nav.push(Route.AccountEdit(a.id))
            }
        }
    }
}

/* ───────── стратегия ───────── */

@Composable
fun StrategyInfoScreen(model: AppModel, o: Overview, id: String) {
    val s = InvestCatalog.byId(id) ?: InvestCatalog.BALANCED
    val f = remember(o, id) { CapitalPlanner.forecast(o.profile, o.plan, o.ledger.balances, o.ledger.goalTotals, o.budgetCash, s) }
    val chosen = o.profile.savings.strategyId == s.id
    Column(Modifier.fillMaxSize()) {
        SubHeader(s.name, "риск ${s.risk} из 5 · срок от ${com.wolfpaw.consigliere.claude.app.plural(s.minYears, "года", "лет", "лет")}", onBack = { model.nav.pop() })
        LazyColumn(Modifier.weight(1f).padding(horizontal = 12.dp), contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { FlowChips(InvestCatalog.strategies.map { it.id to it.name }, s.id) { model.nav.replace(Route.StrategyInfo(it)) } }
            item {
                CardBox {
                    Text(s.summary, fontSize = 14.sp, lineHeight = 19.sp, color = MaterialTheme.colorScheme.onSurface)
                    AllocationBar(s)
                    s.allocation.forEach { (a, share) ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Dot(colorOf(a.id), 9.dp)
                            Text(a.title, Modifier.weight(1f), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurface)
                            Text("$share%", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                        }
                    }
                    Separator()
                    Line("Доходность сверх инфляции", "≈ ${pct(s.realReturnBp)}% в год", valueColor = pal.live)
                    Line("Плохой год", "до −${s.drawdownPct}%", valueColor = pal.loan)
                }
            }
            item {
                CardBox {
                    Title("С вашими взносами")
                    Line("Через 5 лет", f.at(5).savings.rub(), valueColor = pal.savings)
                    Line("Через 10 лет", f.at(10).savings.rub(), valueColor = pal.savings)
                    Line("Через 20 лет", f.at(20).savings.rub(), valueColor = pal.savings)
                    Line("Жить на проценты", f.freedomAt?.titleLower() ?: "позже 30 лет")
                    Muted("Взносы — из плана: ${f.savingPerMonth.rub()} в месяц в среднем за ближайший год. Прогноз — не обещание: рынок бывает и хуже, и лучше среднего.", size = 12)
                }
            }
            item {
                CardBox {
                    Title("Плюсы")
                    s.pros.forEach { Text("• $it", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurface) }
                    Title("Минусы")
                    s.cons.forEach { Text("• $it", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurface) }
                }
            }
            item {
                CardBox {
                    Title("Из чего состоит")
                    s.allocation.forEach { (a, _) ->
                        Text(a.title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                        Muted(a.note, size = 12)
                    }
                }
            }
            item {
                if (chosen) SecondaryButton("Отменить выбор", Modifier.fillMaxWidth()) {
                    model.execute(Commands.EditProfile("Стратегия не выбрана") { it.copy(savings = it.savings.copy(strategyId = null)) })
                } else PrimaryButton("Выбрать «${s.name}»", Modifier.fillMaxWidth()) {
                    model.execute(Commands.EditProfile("Выбрана стратегия «${s.name}»") { it.copy(savings = it.savings.copy(strategyId = s.id)) })
                }
            }
            item { Muted("Это не индивидуальная инвестиционная рекомендация: доходности — средние исторические оценки по классам активов.", Modifier.padding(4.dp), size = 11) }
        }
    }
}

/* ───────── цель ───────── */

@Composable
fun GoalEditScreen(model: AppModel, o: Overview, id: String?) {
    val today = o.now.date
    val p = o.profile
    val g = id?.let { i -> p.goals.firstOrNull { it.id == i } }
    var name by remember { mutableStateOf(g?.name ?: "") }
    var target by remember { mutableStateOf(g?.target?.takeIf { it.minor > 0 }?.input() ?: "") }
    var byDeadline by remember { mutableStateOf(g?.deadline != null || g == null) }
    var monthly by remember { mutableStateOf(g?.monthly?.takeIf { it.minor > 0 }?.input() ?: "") }
    var deadline by remember { mutableStateOf(g?.deadline?.my() ?: today.yearMonth.plusMonths(12).my()) }
    var account by remember { mutableStateOf(g?.account ?: p.firstBudget().id) }
    var day by remember { mutableStateOf(g?.day?.takeIf { it > 0 }?.toString() ?: "") }
    var closed by remember { mutableStateOf(g?.closed ?: false) }
    val saved = g?.let { o.ledger.goalTotals[it.id] } ?: Money.zero()
    val months = parseMy(deadline)?.let { (it.year * 12 + it.month) - (today.year * 12 + today.month) }?.coerceAtLeast(1)
    val need = parseMoney(target)?.let { t -> months?.let { m -> Money(((t - saved).minor / m).coerceAtLeast(0)) } }

    FormScreen(if (g == null) "Новая цель" else g.name, onBack = { model.nav.pop() }, subtitle = g?.let { "накоплено ${saved.rub()}" }, action = "Сохранить", onAction = {
        val t = parseMoney(target) ?: Money.zero()
        val m = if (byDeadline) Money.zero() else parseMoney(monthly)?.takeIf { it.minor > 0 } ?: return@FormScreen model.say("Введите взнос в месяц")
        val dl = if (byDeadline) parseMy(deadline) ?: return@FormScreen model.say("Срок — месяц вида 12.2027") else null
        if (byDeadline && t.isZero) return@FormScreen model.say("Введите сумму цели")
        val goal = (g ?: Goal(model.newId("goal"), "", account = account, from = today.yearMonth)).copy(
            name = name.trim().ifEmpty { "Цель" }, target = t, monthly = m, deadline = dl, account = account,
            day = day.toIntOrNull()?.coerceIn(0, 31) ?: 0, closed = closed,
        )
        if (model.execute(Commands.EditProfile(if (g == null) "Добавлена цель «${goal.name}»" else "Цель «${goal.name}» изменена") { pr ->
                pr.copy(goals = if (g == null) pr.goals + goal else pr.goals.map { if (it.id == goal.id) goal else it })
            })) model.nav.pop()
    }) {
        Field(name, { name = it }, "Цель", hint = "Отпуск, ремонт, подушка, машина…")
        MoneyField(target, { target = it }, "Сколько нужно", hint = if (byDeadline) null else "можно не задавать")
        Segmented(listOf("К сроку", "Сумма в месяц"), if (byDeadline) 0 else 1, { byDeadline = it == 0 }, compact = true)
        if (byDeadline) {
            MonthField(deadline, { deadline = it }, "К какому месяцу")
            need?.let { Muted("Нужно откладывать ≈ ${it.rub()} в месяц — ${months?.let { m -> com.wolfpaw.consigliere.claude.app.monthsText(m) } ?: ""}.", color = pal.savings) }
        } else MoneyField(monthly, { monthly = it }, "Откладывать в месяц")
        FormLabel("Где лежат деньги")
        AccountChips(p, account, { account = it })
        Muted(if (p.isBudget(account)) "На карте бюджета: деньги остаются на ней, но в «на жизнь» не входят." else "Каждый месяц — перевод на этот счёт.", size = 12)
        IntField(day, { day = it }, "День взноса", 0..31, hint = "пусто — в день досрочки или 26-го")
        if (g != null) {
            GoalOps(model, o, g)
            SwitchRow("Цель достигнута, деньги потрачены", "Больше не копится и не считается в накоплениях", closed) { closed = it }
            SecondaryButton("Удалить цель", Modifier.fillMaxWidth(), Icons.Trash, pal.overspend) {
                if (model.execute(Commands.EditProfile("Цель «${g.name}» удалена") { pr -> pr.copy(goals = pr.goals.filter { it.id != g.id }) })) model.nav.pop()
            }
        }
    }
}

/** Ручные движения по цели: отложил сверх плана или взял. */
@Composable
private fun GoalOps(model: AppModel, o: Overview, g: Goal) {
    val today = o.now.date
    var amount by remember { mutableStateOf("") }
    var date by remember { mutableStateOf<Date?>(today) }
    var take by remember { mutableStateOf(false) }
    Separator()
    Title("Отложить или взять вручную")
    g.ops.sortedByDescending { it.date }.take(10).forEach { op ->
        Line(op.date.dayShort() + (if (op.note.isNotBlank()) " · ${op.note}" else ""), op.amount.signedRub(), valueColor = if (op.amount.isNegative) pal.bill else pal.savings)
    }
    Segmented(listOf("Отложить", "Взять"), if (take) 1 else 0, { take = it == 1 }, compact = true)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        MoneyField(amount, { amount = it }, "Сумма", Modifier.weight(1f))
        DateField(date, { date = it }, "Дата", today, Modifier.weight(1f))
    }
    Pill(if (take) "Взять с цели" else "Отложить на цель") {
        val a = parseMoney(amount)?.takeIf { it.minor > 0 } ?: return@Pill model.say("Введите сумму")
        val d = date ?: return@Pill model.say("Выберите дату")
        val op = GoalOp(d, if (take) -a else a)
        if (model.execute(Commands.EditProfile(if (take) "Взято с цели ${a.rub()}" else "Отложено на цель ${a.rub()}") { pr ->
                pr.copy(goals = pr.goals.map { if (it.id == g.id) it.copy(ops = it.ops + op) else it })
            })) amount = ""
    }
}

/* ───────── как откладывать ───────── */

@Composable
fun SavingsSettingsScreen(model: AppModel, o: Overview) {
    val p = o.profile
    val s = p.savings
    var mode by remember { mutableStateOf(s.mode) }
    var fixed by remember { mutableStateOf(s.fixed.takeIf { it.minor > 0 }?.input() ?: "") }
    var pctText by remember { mutableStateOf(if (s.pctBp > 0) rateInput(s.pctBp) else "") }
    var day by remember { mutableStateOf(s.day.toString()) }
    var account by remember { mutableStateOf(s.account) }
    var from by remember { mutableStateOf(s.from?.my() ?: "") }
    var cushion by remember { mutableStateOf(s.cushionMonths.toString()) }
    var expense by remember { mutableStateOf(s.expense?.input() ?: "") }
    var inflation by remember { mutableStateOf(rateInput(s.inflationBp)) }
    FormScreen("Как откладывать", onBack = { model.nav.pop() }, action = "Сохранить", onAction = {
        val updated = s.copy(
            mode = mode,
            fixed = if (mode == SaveMode.FIXED) parseMoney(fixed) ?: return@FormScreen model.say("Введите сумму") else s.fixed,
            pctBp = if (mode == SaveMode.PCT_INCOME || mode == SaveMode.PCT_FREE) parseRate(pctText) ?: return@FormScreen model.say("Введите процент") else s.pctBp,
            day = day.toIntOrNull()?.coerceIn(1, 31) ?: 26,
            account = account,
            from = parseMy(from),
            cushionMonths = cushion.toIntOrNull()?.coerceIn(1, 24) ?: 6,
            expense = parseMoney(expense)?.takeIf { it.minor > 0 },
            inflationBp = parseRate(inflation) ?: s.inflationBp,
        )
        if (model.execute(Commands.EditProfile("Настройки накоплений сохранены") { it.copy(savings = updated) })) model.nav.pop()
    }) {
        FormLabel("Сколько откладывать из бюджета")
        FlowChips(SaveMode.entries.map { it to it.title }, mode) { mode = it }
        when (mode) {
            SaveMode.FIXED -> MoneyField(fixed, { fixed = it }, "В месяц")
            SaveMode.PCT_INCOME -> RateField(pctText, { pctText = it }, "Процент от дохода")
            SaveMode.PCT_FREE -> RateField(pctText, { pctText = it }, "Процент от свободных денег", hint = "Свободные — что остаётся после платежей и досрочки")
            SaveMode.AFTER_DEBTS -> Muted("Платежи закрытых кредитов не тратятся, а идут в накопления — уровень жизни не падает, а капитал растёт.", size = 12)
            SaveMode.NONE -> Muted("Накопления растут только от процентов и ваших переводов.", size = 12)
        }
        if (mode != SaveMode.NONE) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IntField(day, { day = it }, "День", 1..31, Modifier.weight(1f))
                MonthField(from, { from = it }, "С месяца", Modifier.weight(1f), "сразу")
            }
            FormLabel("Куда")
            FlowChips(listOf<Pair<String?, String>>(null to "оставлять на карте") + p.accounts.filter { !it.inBudget }.map { it.id to it.name }, account) { account = it }
        }
        Separator()
        IntField(cushion, { cushion = it }, "Подушка — месяцев расходов", 1..24)
        MoneyField(expense, { expense = it }, "Расходы в месяц", hint = "пусто — по плану: жизнь и обязательные платежи, ${o.capital.monthlyExpense.rub()}")
        RateField(inflation, { inflation = it }, "Инфляция в год", hint = "для прогноза в сегодняшних деньгах")
    }
}
