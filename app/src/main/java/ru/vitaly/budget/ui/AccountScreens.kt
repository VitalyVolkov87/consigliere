@file:OptIn(ExperimentalLayoutApi::class)

package ru.vitaly.budget.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.vitaly.budget.data.*
import ru.vitaly.budget.engine.Result
import java.time.LocalDate
import kotlin.math.roundToLong

private val kindNames = listOf("💳 Карта", "🐷 Копилка", "🏦 Вклад", "💵 Наличные", "📈 Инвестиции")

@Composable
fun AccountRow(vm: AppVM, s: AppState, a: Account, bal: Long) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Dot(C.tiles[a.color % C.tiles.size], 12.dp); Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(a.name, fontWeight = FontWeight.SemiBold)
            Muted(listOfNotNull(kindNames[a.kind.ordinal].drop(3), if (a.ratePct > 0) "${pct(a.ratePct)}%" else null,
                if (a.currency != "RUB") "${money(bal)} ${Rates.sign(a.currency)}" else null).joinToString(" · "))
        }
        Text(rub((bal * s.rate(a.currency)).roundToLong()), fontWeight = FontWeight.Bold)
        Spacer(Modifier.width(6.dp)); Pill("›", C.acc) { vm.go(Route.AccountR(a.id)) }
    }
}

@Composable
fun AccountsScreen(vm: AppVM, s: AppState, r: Result) {
    val snap = s.snapshots.maxByOrNull { it.date }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp), contentPadding = PaddingValues(bottom = 40.dp)) {
        item { PrimaryButton("Ввести остатки на сегодня") { vm.sheet.value = Sheet.BALANCES } }
        val budget = s.accounts.filter { it.inBudget }; val sav = s.accounts.filter { !it.inBudget }
        item { Section("В бюджете", snap?.let { rub(s.rub(it.balances) { a -> a.inBudget }) } ?: "") }
        item {
            Card {
                budget.forEach { AccountRow(vm, s, it, snap?.balances?.get(it.id) ?: 0) }
                Muted("Деньги этих счетов идут на платежи и «на жизнь». Остатки — на ${snap?.let { dy(LocalDate.parse(it.date)) } ?: "—"}.")
            }
        }
        item { Section("Накопления — вне бюджета", snap?.let { rub(s.rub(it.balances) { a -> !a.inBudget }) } ?: "") }
        item {
            Card {
                if (sav.isEmpty()) Muted("Нет. Вклады, накопительные, брокерские и валютные счета, которые не трогаешь на текущие траты.")
                sav.forEach { AccountRow(vm, s, it, snap?.balances?.get(it.id) ?: 0) }
            }
        }
        val cards = s.loans.filter { it.kind == LoanKind.CARD }
        item { Section("Кредитные карты", "+ кредитка", onRight = { vm.go(Route.LoanR(null)) }) }
        item {
            Card {
                if (cards.isEmpty()) Muted("Нет. Кредитку можно добавить здесь — она появится и в долгах.")
                cards.forEach { c ->
                    val debt = r.cardNow[c.id] ?: c.balance
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("💳", fontSize = 18.sp); Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(c.title, fontWeight = FontWeight.SemiBold)
                            Muted(listOfNotNull(if (c.limit > 0) "доступно ${money((c.limit - debt).coerceAtLeast(0))} из ${money(c.limit)}" else null, graceEnd(c)?.let { "без % до ${dy(it)}" }).joinToString(" · "))
                        }
                        Text("−" + money(debt), fontWeight = FontWeight.Bold, color = C.pay)
                        Spacer(Modifier.width(6.dp)); Pill("›", C.acc) { vm.go(Route.LoanR(c.id)) }
                    }
                }
            }
        }
        item { SecondaryButton("+ Добавить счёт") { vm.go(Route.AccountR(null)) } }
        item { Section("История остатков") }
        // годы → месяцы → вводы; раскрыты только последний год и месяц
        val byYear = s.snapshots.mapNotNull { sn -> runCatching { LocalDate.parse(sn.date) to sn }.getOrNull() }.sortedByDescending { it.first }.groupBy { it.first.year }
        val lastYm = byYear.values.firstOrNull()?.firstOrNull()?.first?.let { java.time.YearMonth.from(it) }
        byYear.forEach { (y, list) ->
            item(key = "y$y") {
                var openY by remember { mutableStateOf(lastYm?.year == y) }
                Card {
                    Row(Modifier.fillMaxWidth().clickable { openY = !openY }, verticalAlignment = Alignment.CenterVertically) {
                        Text("$y", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f)); Muted("${list.size} ${if (list.size == 1) "ввод" else if (list.size in 2..4) "ввода" else "вводов"}  ${if (openY) "▴" else "▾"}")
                    }
                    if (openY) list.groupBy { java.time.YearMonth.from(it.first) }.forEach { (ym, ms) ->
                        var openM by remember(ym) { mutableStateOf(ym == lastYm) }
                        Row(Modifier.fillMaxWidth().clickable { openM = !openM }.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(monthName(ym).substringBefore(" "), fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f)); Muted("${ms.size}  ${if (openM) "▴" else "▾"}")
                        }
                        if (openM) ms.forEach { (dt, sn) ->
                            var openS by remember(sn.id, sn.created) { mutableStateOf(false) }
                            // за один день действует последний ввод — более ранние заменены
                            val replaced = s.snapshots.any { it.date == sn.date && it.created > sn.created }
                            val time = sn.created.takeIf { it > 0 }?.let { java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneId.systemDefault()).toLocalTime().let { t -> " %02d:%02d".format(t.hour, t.minute) } } ?: ""
                            Row(Modifier.fillMaxWidth().clickable { openS = !openS }.padding(start = 10.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(dy(dt) + time)
                                    if (replaced) Muted("заменён более поздним вводом этого дня")
                                }
                                Text(rub(s.rub(sn.balances) { true }), fontWeight = FontWeight.SemiBold, color = if (replaced) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
                            }
                            if (openS) Column(Modifier.padding(start = 10.dp)) {
                                sn.balances.forEach { (id, v) -> val a = s.acc(id); KV(a?.name ?: "удалённый счёт", money(v) + " " + Rates.sign(a?.currency ?: "RUB")) }
                                sn.cardDebts.forEach { (id, v) -> KV((s.loans.firstOrNull { it.id == id }?.name ?: id) + ", долг", "−" + money(v), vColor = C.pay) }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                                    Pill("изменить", C.acc) { vm.go(Route.SnapshotR(sn.id)) }
                                    if (s.snapshots.size > 1) Pill("удалить", C.pay) { vm.remove("Ввод остатков удалён") { st -> st.copy(snapshots = st.snapshots.filter { it.id != sn.id }) } }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AccountEditScreen(vm: AppVM, s: AppState, r: Result, id: String?) {
    val orig = s.accounts.firstOrNull { it.id == id }
    var a by remember { mutableStateOf(orig ?: Account(newId(), "", "", AccountKind.SAVINGS, s.accounts.size, inBudget = false)) }
    val snap = s.snapshots.maxByOrNull { it.date }
    var bal by remember { mutableStateOf(snap?.balances?.get(a.id)) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
        Card {
            FieldRow("Название") { TextFieldY(a.name, { a = a.copy(name = it) }, Modifier.width(200.dp), "например, Вклад Т-Банк") }
            FieldRow("Банк") { TextFieldY(a.bank, { a = a.copy(bank = it) }, Modifier.width(200.dp)) }
            Muted("Тип", Modifier.padding(top = 6.dp, bottom = 4.dp))
            FlowRow { kindNames.forEachIndexed { i, k -> ChipSel(k, a.kind.ordinal == i) {
                val kind = AccountKind.entries[i]
                a = a.copy(kind = kind, inBudget = if (orig == null) kind == AccountKind.CARD || kind == AccountKind.CASH else a.inBudget) } } }
            Muted("Валюта", Modifier.padding(top = 6.dp, bottom = 4.dp))
            CurrencyChips(vm, s, a.currency) { a = a.copy(currency = it) }
            if (a.currency != "RUB") Muted("курс: 1 ${Rates.sign(a.currency)} = ${pct(s.rate(a.currency))} ₽" + if (s.rate(a.currency) == 0.0) " — обновится при подключении к интернету" else "")
            FieldRow("Ставка / доходность, % годовых") { NumField(a.ratePct, { a = a.copy(ratePct = it) }) }
        }
        Card {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Участвует в бюджете", fontWeight = FontWeight.Bold)
                    Muted(if (a.inBudget) "Деньги идут на платежи и «на жизнь». Так нужно для карт и копилок, где лежат деньги на ближайшие платежи."
                    else "Накопления: не тратятся в бюджете, показываются в «Капитале» и растут по ставке.")
                }
                Switch(a.inBudget, { a = a.copy(inBudget = it) })
            }
        }
        Card {
            if (!a.inBudget) {
                FieldRow("Сейчас на счёте, ${Rates.sign(a.currency)}") { MoneyField(bal, { bal = it }, width = 140.dp) }
                Muted("Пополнения из бюджета задаются в «Капитал → Как пополняются накопления».")
            } else {
                KV("Остаток на ${snap?.let { dy(LocalDate.parse(it.date)) } ?: "—"}", money(snap?.balances?.get(a.id) ?: 0) + " " + Rates.sign(a.currency))
                Muted("Остатки бюджетных счетов вводятся все сразу — так приложение считает, сколько потрачено.")
                SecondaryButton("Ввести остатки") { vm.sheet.value = Sheet.BALANCES }
            }
        }
        PrimaryButton("Сохранить") {
            val acc = a.copy(name = a.name.ifBlank { "Счёт" })
            vm.update { st ->
                var x = st.copy(accounts = if (orig == null) st.accounts + acc else st.accounts.map { if (it.id == acc.id) acc else it })
                if (!acc.inBudget && bal != null) x = withSavingBalance(x, r.today, acc.id, bal!!)
                x
            }
            vm.back()
        }
        if (orig != null) SecondaryButton("Удалить счёт") { vm.remove("Счёт удалён") { st -> st.copy(accounts = st.accounts.filter { it.id != orig.id }) }; vm.back() }
        if (orig != null && orig.inBudget != a.inBudget) Muted("Перевод счёта ${if (a.inBudget) "в бюджет" else "из бюджета"} пересчитает «на жизнь»: его деньги ${if (a.inBudget) "добавятся к" else "уйдут из"} бюджета.", Modifier.padding(top = 8.dp))
    }
}


/** Правка одного ввода остатков: дата, остатки счетов, долги по кредиткам. */
@Composable
fun SnapshotEditScreen(vm: AppVM, s: AppState, id: String) {
    val orig = s.snapshots.firstOrNull { it.id == id } ?: run { Muted("Ввод удалён", Modifier.padding(16.dp)); return }
    var dT by remember { mutableStateOf(fmtDmy(orig.date)) }
    val vals = remember { mutableStateMapOf<String, Long?>().apply { s.accounts.forEach { put(it.id, orig.balances[it.id]) } } }
    val cards = s.loans.filter { it.kind == LoanKind.CARD }
    val debts = remember { mutableStateMapOf<String, Long?>().apply { cards.forEach { put(it.id, orig.cardDebts[it.id]) } } }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
        Card {
            FieldRow("Остатки на дату") { DateText(dT, { dT = it }, Modifier.width(144.dp)) }
            s.accounts.forEach { a -> FieldRow(a.name + if (a.currency != "RUB") ", ${Rates.sign(a.currency)}" else "") { MoneyField(vals[a.id], { vals[a.id] = it }, width = 140.dp) } }
            cards.forEach { c -> FieldRow("${c.title} — долг") { MoneyField(debts[c.id], { debts[c.id] = it }, width = 140.dp) } }
        }
        PrimaryButton("Сохранить") {
            val dd = parseDmy(dT) ?: return@PrimaryButton
            val upd = orig.copy(date = dd.toString(), balances = vals.filterValues { it != null }.mapValues { it.value!! }, cardDebts = debts.filterValues { it != null }.mapValues { it.value!! })
            vm.update { st -> st.copy(snapshots = st.snapshots.map { if (it.id == id) upd else it }) }; vm.back()
        }
        if (s.snapshots.size > 1) SecondaryButton("Удалить этот ввод") { vm.remove("Ввод остатков удалён") { st -> st.copy(snapshots = st.snapshots.filter { it.id != id }) }; vm.back() }
        else Muted("Это единственный ввод остатков — его можно изменить, но не удалить.", Modifier.padding(top = 6.dp))
    }
}
