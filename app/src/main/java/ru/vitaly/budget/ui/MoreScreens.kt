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
            Triple("💰", "Доходы: зарплата, отпуска, другие", Route.Income),
            Triple("📊", "Доходы и резерв по месяцам", Route.IncomeReserve),
            Triple("🧾", "Обязательные расходы", Route.Bills),
            Triple("🛍", "Запланированные покупки", Route.Plans),
            Triple("🛒", "Траты по месяцам и покупки", Route.Purchases),
            Triple("💳", "Счета и остатки", Route.Accounts),
            Triple("⚙", "Настройки и резервная копия", Route.Settings),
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
                Row { listOf("мес" to 1.1f, "доход" to 1f, "нужно" to 1f, "резерв ±" to 1.1f, "в резерве" to 1.1f).forEach { (t, w) -> Muted(t, Modifier.weight(w)) } }
                ms.forEach { m ->
                    val need = m.loanPay + m.bills + m.prepay + m.plans + m.live
                    val flow = m.endMoney - m.startMoney
                    Row(Modifier.padding(vertical = 4.dp)) {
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
    fun spentOf(m: ru.vitaly.budget.engine.MonthSum) = m.periods.sumOf { if (it.snapshotDate != null) it.spentKnown else it.purchases }
    val total = mo?.let { spentOf(it) } ?: list.sumOf { it.amount }
    val byCat = list.groupBy { it.category.ifEmpty { "Без категории" } }.mapValues { e -> e.value.sumOf { it.amount } }.toList().sortedByDescending { it.second }
    val other = (total - list.sumOf { it.amount }).coerceAtLeast(0)
    val hist = r.months.filter { !it.ym.isAfter(YearMonth.from(r.today)) }.takeLast(12)
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp), contentPadding = PaddingValues(bottom = 96.dp)) {
        item {
            Card {
                Text("Траты на жизнь по месяцам", fontWeight = FontWeight.Bold)
                Muted("Сколько ушло помимо обязательных платежей. Если сверял остатки — по ним, иначе — по записанным тратам.")
                if (hist.isNotEmpty()) {
                    StackedBars(hist.map { listOf(spentOf(it) to C.live) }, lines = listOf(hist.map { it.live } to MaterialTheme.colorScheme.onSurface), selected = hist.indexOfFirst { it.ym == ym }, height = 110.dp)
                    Row { hist.forEach { m -> Text(m.ym.month.getDisplayName(java.time.format.TextStyle.NARROW_STANDALONE, java.util.Locale("ru")), fontSize = 10.sp, modifier = Modifier.weight(1f).clickable { ym = m.ym }, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
                    Muted("линия — сколько было на жизнь по плану; нажми на месяц")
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
        item {
            Card {
                Row { Text("Потрачено", Modifier.weight(1f)); Text(rub(total), fontWeight = FontWeight.Bold) }
                mo?.let { Muted("план на жизнь ${money(it.live)} ₽" + if (total > it.live) " · перерасход ${money(total - it.live)}" else " · осталось ${money(it.live - total)}") }
                Spacer(Modifier.height(6.dp))
                StackBar(byCat.mapIndexed { i, (_, v) -> v to C.catColors[i % (C.catColors.size - 1)] } + (other to C.res), 12.dp)
                Spacer(Modifier.height(6.dp))
                byCat.forEachIndexed { i, (c, v) -> Row(verticalAlignment = Alignment.CenterVertically) { Dot(C.catColors[i % (C.catColors.size - 1)]); Spacer(Modifier.width(6.dp)); KV(c, money(v)) } }
                if (other > 0) Row(verticalAlignment = Alignment.CenterVertically) { Dot(C.res); Spacer(Modifier.width(6.dp)); KV("Другое (не записано)", money(other)) }
                if (total == 0L) Muted("Трат нет. Записывай их кнопкой «+» или сверяй остатки на картах — тогда всё незаписанное попадёт в «Другое».")
            }
        }
        list.groupBy { it.date }.forEach { (date, ps) ->
            item { Section(d(LocalDate.parse(date)), money(ps.sumOf { it.amount })) }
            item {
                Card {
                    ps.forEach { p ->
                        var ask by remember { mutableStateOf(false) }
                        ActionRow("🛒", p.name.ifEmpty { p.category.ifEmpty { "Трата" } }, listOf(p.category, s.accounts.firstOrNull { it.id == p.accountId }?.name ?: "").filter { it.isNotEmpty() }.joinToString(" · ")) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(money(p.amount), fontWeight = FontWeight.SemiBold)
                                Spacer(Modifier.width(6.dp))
                                if (ask) Pill("удалить", C.pay) { vm.update { st -> st.copy(purchases = st.purchases.filter { it.id != p.id }) } }
                                else Pill("✕", C.res) { ask = true }
                            }
                        }
                    }
                }
            }
        }
    }
}

