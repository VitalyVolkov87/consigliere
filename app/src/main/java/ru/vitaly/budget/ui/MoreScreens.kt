package ru.vitaly.budget.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.vitaly.budget.data.*
import ru.vitaly.budget.engine.Result
import java.time.LocalDate
import java.time.YearMonth

@Composable
fun MoreScreen(vm: AppVM, s: AppState, r: Result) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
        listOf(
            Triple("💰", "Доходы: зарплата, отпуска, рабочий календарь, другие доходы", Route.Income),
            Triple("💳", "Счета и остатки", Route.Accounts),
            Triple("⚙", "Настройки: профиль, тема, категории, налоги, валюты, копия данных", Route.Settings),
        ).forEach { (e, t, route) ->
            Card(onClick = { vm.go(route) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(e, fontSize = 22.sp); Spacer(Modifier.width(12.dp))
                    Text(t, modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleSmall); Text("›", fontSize = 20.sp)
                }
            }
        }
    }
}

@Composable
fun IncomeReserveScreen(vm: AppVM, s: AppState, r: Result) {
    val from = r.now.period.m
    val ms = r.months.drop(from).take(18)
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp), contentPadding = PaddingValues(bottom = 40.dp)) {
        item {
            Card {
                Muted("Доход по месяцам (столбики) и сколько нужно: платежи + обязательные + досрочка + покупки + жизнь (линия)")
                Spacer(Modifier.height(6.dp))
                StackedBars(ms.map { listOf(it.income to C.live) },
                    lines = listOf(ms.map { it.loanPay + it.bills + it.prepay + it.plans + it.save + it.live } to C.pay))
                Row { ms.forEach { Text(it.ym.month.getDisplayName(java.time.format.TextStyle.NARROW_STANDALONE, java.util.Locale("ru")), fontSize = 10.sp, modifier = Modifier.weight(1f), textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
            }
        }
        item {
            Card {
                Row(verticalAlignment = Alignment.CenterVertically) { listOf("мес" to 1.1f, "доход" to 1f, "нужно" to 1f, "резерв ±" to 1.1f, "в резерве" to 1.1f).forEach { (t, w) -> Muted(t, Modifier.weight(w)) } }
                ms.forEach { m ->
                    val need = m.loanPay + m.bills + m.prepay + m.plans + m.live
                    val flow = m.endMoney - m.startMoney
                    Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(monthShort(m.ym), Modifier.weight(1.1f), fontSize = 13.sp)
                        Text(thousands(m.income).replace(" тыс", ""), Modifier.weight(1f), fontSize = 13.sp)
                        Text(thousands(need).replace(" тыс", ""), Modifier.weight(1f), fontSize = 13.sp)
                        Text(signed((flow + 500) / 1000), Modifier.weight(1.1f), fontSize = 13.sp, color = if (flow >= 0) C.live else C.pay, fontWeight = FontWeight.SemiBold)
                        Text(thousands(m.endMoney).replace(" тыс", ""), Modifier.weight(1.1f), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Muted("тыс ₽. «+» — откладываем из толстого месяца, «−» — берём в тонкий.")
            }
        }
        val thick = ms.firstOrNull { (it.endMoney - it.startMoney) > 50000 }
        if (thick != null) item {
            val next = r.months.getOrNull(thick.m + 1)
            Card(bg = yellowBg()) {
                Text("Почему в ${monthName(thick.ym).lowercase()} откладываем ${money(thick.endMoney - thick.startMoney)}?", fontWeight = FontWeight.Bold)
                if (next != null) Muted("В ${monthName(next.ym).lowercase()} доход ${money(next.income)}, а нужно ${money(next.loanPay + next.bills + next.prepay + next.plans + next.live)}. Без резерва не хватит.")
            }
        }
        item { Section("Доход по периодам — нажми, чтобы поправить на факт") }
        items(ms) { m ->
            Card {
                Text(monthName(m.ym), fontWeight = FontWeight.SemiBold)
                m.periods.forEach { p -> KV("${d(p.start)}–${d(p.end)}", signed(p.income), vColor = if (p.income > 0) C.live else androidx.compose.ui.graphics.Color.Unspecified, onClick = { vm.go(Route.PeriodR(p.idx)) }) }
            }
        }
    }
}

@Composable
fun PurchasesScreen(vm: AppVM, s: AppState, r: Result) {
    var ym by remember { mutableStateOf(YearMonth.from(r.today)) }
    val list = s.purchases.filter { runCatching { YearMonth.from(LocalDate.parse(it.date)) }.getOrNull() == ym }.sortedByDescending { it.date }
    val mo = r.months.firstOrNull { it.ym == ym }
    val past = !ym.isAfter(YearMonth.from(r.today))
    fun spentOf(m: ru.vitaly.budget.engine.MonthSum) = m.periods.sumOf { if (it.snapshotDate != null) it.spentKnown else it.purchases }
    val life = mo?.let { if (past) spentOf(it) else it.live } ?: list.sumOf { it.amount }
    val byCat = list.groupBy { it.category.ifEmpty { "Без категории" } }.mapValues { e -> e.value.sumOf { it.amount } }.toList().sortedByDescending { it.second }
    val other = (life - list.sumOf { it.amount }).coerceAtLeast(0)
    val items = mo?.periods?.flatMap { it.items }.orEmpty()
    val hist = r.months.drop((r.now.period.m - 6).coerceAtLeast(0)).take(12)
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp).swipe({ ym = ym.minusMonths(1) }, { ym = ym.plusMonths(1) }), contentPadding = PaddingValues(bottom = 96.dp)) {
        item { MonthsChart(r, ym) { ym = it } }
        val upcoming = s.plans.filter { it.status == PlanStatus.PLANNED }.sortedBy { it.date }
        item { Section("Запланированные траты", "+ запланировать", onRight = { vm.sheet.value = Sheet.PURCHASE }) }
        item {
            Card {
                if (upcoming.isEmpty()) Muted("Нет. Крупную покупку лучше запланировать заранее — приложение начнёт откладывать на неё из «на жизнь».")
                upcoming.forEach { pl ->
                    Row(Modifier.fillMaxWidth().clickable { vm.go(Route.PlanR(pl.id)) }.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(fmtDmy(pl.date).take(5), Modifier.width(48.dp), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("${pl.emoji} ${pl.name}", Modifier.weight(1f), maxLines = 1)
                        Text(money(r.planAmount[pl.id] ?: pl.amount), fontWeight = FontWeight.SemiBold)
                        Text("  ›", color = C.acc)
                    }
                }
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 6.dp)) {
                Text("‹", fontSize = 24.sp, modifier = Modifier.clickable { ym = ym.minusMonths(1) }.padding(horizontal = 12.dp))
                Text(monthName(ym), Modifier.weight(1f), textAlign = TextAlign.Center, fontWeight = FontWeight.SemiBold)
                Text("›", fontSize = 24.sp, modifier = Modifier.clickable { ym = ym.plusMonths(1) }.padding(horizontal = 12.dp))
            }
        }
        if (mo != null) item {
            Card {
                val oblig = mo.loanPay + mo.bills
                val tot = oblig + mo.plans + mo.prepay + mo.save + mo.fund + life
                Row { Text("Расходы за месяц", Modifier.weight(1f), fontWeight = FontWeight.Bold); Text(rub(tot), fontWeight = FontWeight.Bold) }
                KV("Обязательные: кредиты и постоянные", money(oblig))
                KV("Траты по плану", money(mo.plans))
                if (mo.prepay + mo.save + mo.fund != 0L) KV("Досрочка и накопления", money(mo.prepay + mo.save + mo.fund))
                KV(if (past) "Траты на жизнь (факт)" else "На жизнь (план)", money(life))
                KV("Доход", "+" + money(mo.income), vColor = C.live)
            }
        }
        fun group(title: String, kinds: Set<ru.vitaly.budget.engine.ItemKind>, add: String?, onAdd: (() -> Unit)?) {
            val g = items.filter { it.kind in kinds && (it.kind != ru.vitaly.budget.engine.ItemKind.PLAN || it.done) }
            item { Section(title, add ?: "", onRight = onAdd) }
            item {
                Card {
                    if (g.isEmpty()) Muted("нет")
                    g.forEach { e ->
                        Row(Modifier.fillMaxWidth().clickable { vm.openItem(e) }.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(d(e.date), Modifier.width(48.dp), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("${e.emoji} ${e.title}", Modifier.weight(1f), maxLines = 1)
                            Text(money(e.amount), fontWeight = FontWeight.SemiBold)
                            Text(if (e.done) "  ✎" else "  ›", color = C.acc)
                        }
                    }
                }
            }
        }
        group("Обязательные", setOf(ru.vitaly.budget.engine.ItemKind.LOAN, ru.vitaly.budget.engine.ItemKind.BILL), "+ постоянный платёж") { vm.go(Route.BillR(null)) }
        group("Сделано по плану", setOf(ru.vitaly.budget.engine.ItemKind.PLAN), null, null)
        if (items.any { it.kind == ru.vitaly.budget.engine.ItemKind.PREPAY || it.kind == ru.vitaly.budget.engine.ItemKind.SAVE || it.kind == ru.vitaly.budget.engine.ItemKind.FUND })
            group("Досрочка и накопления", setOf(ru.vitaly.budget.engine.ItemKind.PREPAY, ru.vitaly.budget.engine.ItemKind.SAVE, ru.vitaly.budget.engine.ItemKind.FUND), null, null)
        val lim = s.catLimits.filterValues { it > 0 }
        if (lim.isNotEmpty()) {
            item { Section("Лимиты по категориям") }
            item {
                Card {
                    lim.forEach { (c, l) ->
                        val sp = list.filter { it.category == c }.sumOf { it.amount }
                        val over = sp > l
                        Row { Text(c, Modifier.weight(1f)); Text("${money(sp)} из ${money(l)}", fontWeight = FontWeight.SemiBold, color = if (over) C.pay else androidx.compose.ui.graphics.Color.Unspecified) }
                        ProgressBar((sp.toFloat() / l).coerceIn(0f, 1f), if (over) C.pay else if (sp > l * 0.8) C.big else C.live, height = 8.dp)
                        Muted(if (over) "перерасход ${money(sp - l)} ₽" else "осталось ${money(l - sp)} ₽", Modifier.padding(bottom = 6.dp))
                    }
                    Muted("Лимиты задаются в «Настройки → Категории трат». Учитываются только записанные траты.")
                }
            }
        }
        item { Section("Траты на жизнь", "+ трата", onRight = { vm.sheet.value = Sheet.PURCHASE }) }
        item {
            Card {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Donut(byCat.mapIndexed { i, (_, v) -> v to C.catColors[i % (C.catColors.size - 1)] } + (other to C.res), money(life), if (past) "потрачено" else "на жизнь")
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        byCat.forEachIndexed { i, (c, v) -> Row(verticalAlignment = Alignment.CenterVertically) { Dot(C.catColors[i % (C.catColors.size - 1)]); Spacer(Modifier.width(6.dp)); KV(c, money(v)) } }
                        if (other > 0) Row(verticalAlignment = Alignment.CenterVertically) { Dot(C.res); Spacer(Modifier.width(6.dp)); KV(if (past) "Не записано" else "Ещё не потрачено", money(other)) }
                    }
                }
                Muted(if (past) "Сколько ушло помимо обязательных и плановых покупок. Если сверял остатки — по ним; всё, что не записано вручную, — в «Другое»." else "Месяц ещё впереди: показан план на жизнь.")
            }
        }
        list.groupBy { it.date }.forEach { (date, ps) ->
            item { Section(d(LocalDate.parse(date)), money(ps.sumOf { it.amount })) }
            item {
                Card {
                    ps.forEach { p ->
                        Row(Modifier.fillMaxWidth().clickable { vm.go(Route.PurchaseR(p.id)) }) {
                            ActionRow("🛒", p.name.ifEmpty { p.category.ifEmpty { "Трата" } }, listOf(p.category, s.accounts.firstOrNull { it.id == p.accountId }?.name ?: "").filter { it.isNotEmpty() }.joinToString(" · ")) {
                                Text(money(p.amount) + "  ›", fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        }
    }
}
