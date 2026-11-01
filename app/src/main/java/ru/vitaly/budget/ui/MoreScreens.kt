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
            Triple("📊", "Доходы и резерв", Route.IncomeReserve),
            Triple("🧾", "Обязательные расходы", Route.Bills),
            Triple("🛍", "Запланированные покупки", Route.Plans),
            Triple("🛒", "Покупки и категории", Route.Purchases),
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
        Muted("Доход по периодам пока взят из таблицы. Расчёт зарплаты по окладу, отпускам и НДФЛ — следующая версия. Факт дохода меняется в карточке периода.")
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
                    lines = listOf(ms.map { it.loanPay + it.bills + it.prepay + it.plans + it.live } to C.pay))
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
    val list = s.purchases.filter { YearMonth.from(LocalDate.parse(it.date)) == ym }.sortedByDescending { it.date }
    val mIdx = r.months.indexOfFirst { it.ym == ym }
    val unalloc = if (mIdx >= 0) r.months[mIdx].periods.filter { it.snapshotDate != null }.sumOf { (it.spentKnown - it.purchases).coerceAtLeast(0) } else 0L
    val byCat = list.groupBy { it.category.ifEmpty { "Без категории" } }.mapValues { e -> e.value.sumOf { it.amount } }.toList().sortedByDescending { it.second }
    val total = byCat.sumOf { it.second } + unalloc
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp), contentPadding = PaddingValues(bottom = 40.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 8.dp)) {
                Text("‹", fontSize = 24.sp, modifier = Modifier.clickable { ym = ym.minusMonths(1) }.padding(horizontal = 12.dp))
                Text(monthName(ym), Modifier.weight(1f), textAlign = TextAlign.Center, fontWeight = FontWeight.SemiBold)
                Text("›", fontSize = 24.sp, modifier = Modifier.clickable { ym = ym.plusMonths(1) }.padding(horizontal = 12.dp))
            }
        }
        item {
            Card {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val segs = byCat.mapIndexed { i, (_, v) -> v.toFloat() / total.coerceAtLeast(1) to C.catColors[i % (C.catColors.size - 1)] } +
                        listOf(unalloc.toFloat() / total.coerceAtLeast(1) to C.res)
                    Ring(segs, size = 104.dp, stroke = 14.dp) { Column(horizontalAlignment = Alignment.CenterHorizontally) { Muted("за месяц"); Text(money(total), fontWeight = FontWeight.Bold) } }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        byCat.forEachIndexed { i, (c, v) -> Row(verticalAlignment = Alignment.CenterVertically) { Dot(C.catColors[i % (C.catColors.size - 1)]); Spacer(Modifier.width(6.dp)); KV(c, money(v)) } }
                        if (unalloc > 0) Row(verticalAlignment = Alignment.CenterVertically) { Dot(C.res); Spacer(Modifier.width(6.dp)); KV("Не распределено", money(unalloc)) }
                        if (total == 0L) Muted("Пока нет покупок. Кнопка «+» на главном экране.")
                    }
                }
            }
        }
        list.groupBy { it.date }.forEach { (date, ps) ->
            item { Section(d(LocalDate.parse(date)), money(ps.sumOf { it.amount })) }
            item {
                Card {
                    ps.forEach { p ->
                        var ask by remember { mutableStateOf(false) }
                        ActionRow("🛒", p.name.ifEmpty { p.category.ifEmpty { "Покупка" } }, listOf(p.category, s.accounts.firstOrNull { it.id == p.accountId }?.name ?: "").filter { it.isNotEmpty() }.joinToString(" · ")) {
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

@Composable
fun AccountsScreen(vm: AppVM, s: AppState) {
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp), contentPadding = PaddingValues(bottom = 40.dp)) {
        item { PrimaryButton("Ввести остатки на сегодня") { vm.sheet.value = Sheet.BALANCES } }
        item { Section("Счета", "+ счёт", onRight = {
            vm.update { st -> st.copy(accounts = st.accounts + Account(newId(), "Новый счёт", "", AccountKind.SAVINGS, st.accounts.size)) } }) }
        item {
            Card {
                s.accounts.forEach { a ->
                    var name by remember(a.id) { mutableStateOf(a.name) }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
                        Dot(C.tiles[a.color % C.tiles.size], 14.dp); Spacer(Modifier.width(8.dp))
                        TextFieldY(name, { name = it; vm.update { st -> st.copy(accounts = st.accounts.map { x -> if (x.id == a.id) x.copy(name = it) else x }) } }, Modifier.weight(1f))
                        Spacer(Modifier.width(6.dp))
                        Pill("✕", C.res) { vm.update { st -> st.copy(accounts = st.accounts.filter { it.id != a.id }) } }
                    }
                }
                Muted("Удалённый счёт пропадёт из ввода остатков. Старые остатки сохранятся.")
            }
        }
        item { Section("История остатков") }
        items(s.snapshots.sortedByDescending { it.date }) { sn ->
            Card {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(dy(LocalDate.parse(sn.date)), fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Text("${money(sn.balances.values.sum())} ₽", fontWeight = FontWeight.Bold)
                }
                sn.balances.forEach { (id, v) -> KV(s.accounts.firstOrNull { it.id == id }?.name ?: id, money(v)) }
                sn.cardDebts.forEach { (id, v) -> KV((s.loans.firstOrNull { it.id == id }?.name ?: id) + ", долг", "−" + money(v), vColor = C.pay) }
                if (s.snapshots.size > 1) Pill("удалить", C.pay) { vm.update { st -> st.copy(snapshots = st.snapshots.filter { it.date != sn.date }) } }
            }
        }
    }
}

@Composable
fun SettingsScreen(vm: AppVM, s: AppState) {
    val clip = LocalClipboardManager.current
    var fake by remember { mutableStateOf(s.fakeToday?.let { LocalDate.parse(it).format(java.time.format.DateTimeFormatter.ofPattern("dd.MM.yyyy")) } ?: "") }
    var importText by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf("") }
    var confirmReset by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
        Card {
            Text("Проверка: подменить «сегодня»", fontWeight = FontWeight.Bold)
            Muted("Чтобы посмотреть, как приложение будет выглядеть в другой день. Пусто — настоящая дата.")
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                TextFieldY(fake, { fake = it }, Modifier.weight(1f), placeholder = "дд.мм.гггг")
                Spacer(Modifier.width(8.dp))
                Pill("применить", C.acc) { vm.update { st -> st.copy(fakeToday = parseDmy(fake)?.toString()) } }
            }
        }
        Card {
            Text("Резервная копия", fontWeight = FontWeight.Bold)
            Muted("Скопируй данные и сохрани в заметки или отправь себе. Восстановление — вставь текст и нажми «загрузить».")
            SecondaryButton("Скопировать все данные") { clip.setText(AnnotatedString(vm.repo.exportJson())); msg = "Скопировано" }
            TextFieldY(importText, { importText = it }, Modifier.fillMaxWidth().padding(top = 8.dp), placeholder = "вставь сюда резервную копию")
            SecondaryButton("Загрузить из текста") { msg = if (vm.repo.importJson(importText)) "Загружено" else "Не удалось прочитать" }
            if (msg.isNotEmpty()) Muted(msg, color = C.live)
        }
        Card {
            Text("Сбросить к исходным данным", fontWeight = FontWeight.Bold)
            Muted("Вернёт данные из таблицы (остатки на 31.10, кредиты, план). Все твои изменения пропадут.")
            if (!confirmReset) SecondaryButton("Сбросить…") { confirmReset = true }
            else PrimaryButton("Да, сбросить всё", C.pay) { vm.repo.reset(); confirmReset = false; vm.tab(0) }
        }
        Muted("Версия ${ru.vitaly.budget.BuildConfig.VERSION_NAME}")
    }
}
