@file:OptIn(ExperimentalLayoutApi::class)

package ru.vitaly.budget.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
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
        item { SecondaryButton("+ Добавить счёт") { vm.go(Route.AccountR(null)) } }
        val curs = (s.accounts.map { it.currency } + s.otherIncomes.map { it.currency }).filter { it != "RUB" }.distinct()
        if (curs.isNotEmpty()) {
            item { Section("Курсы валют", s.ratesDate?.let { "на ${dy(LocalDate.parse(it))}" } ?: "") }
            item {
                Card {
                    curs.forEach { c ->
                        FieldRow("1 ${Rates.sign(c)} ($c), ₽") {
                            key(s.ratesDate, c) { NumField(s.rate(c), { v -> vm.update { it.copy(rates = it.rates + (c to v), ratesAuto = false) } }, 110.dp) }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) { Text("Обновлять по курсу ЦБ"); Muted("раз в день, нужен интернет") }
                        Switch(s.ratesAuto, { v -> vm.update { it.copy(ratesAuto = v) }; if (v) vm.refreshRates(true) })
                    }
                    Pill("обновить сейчас", C.acc) { vm.update { it.copy(ratesAuto = true) }; vm.refreshRates(true) }
                }
            }
        }
        item { Section("История остатков") }
        items(s.snapshots.sortedByDescending { it.date }) { sn ->
            Card {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(dy(LocalDate.parse(sn.date)), fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Text(rub(s.rub(sn.balances) { true }), fontWeight = FontWeight.Bold)
                }
                sn.balances.forEach { (id, v) -> val a = s.acc(id); KV(a?.name ?: "удалённый счёт", money(v) + " " + Rates.sign(a?.currency ?: "RUB")) }
                sn.cardDebts.forEach { (id, v) -> KV((s.loans.firstOrNull { it.id == id }?.name ?: id) + ", долг", "−" + money(v), vColor = C.pay) }
                if (s.snapshots.size > 1) Pill("удалить", C.pay) { vm.update { st -> st.copy(snapshots = st.snapshots.filter { it.date != sn.date }) } }
            }
        }
    }
}

@Composable
fun AccountEditScreen(vm: AppVM, s: AppState, r: Result, id: String?) {
    val orig = s.accounts.firstOrNull { it.id == id }
    var a by remember { mutableStateOf(orig ?: Account(newId(), "", "", AccountKind.SAVINGS, s.accounts.size, inBudget = false)) }
    var curText by remember { mutableStateOf(if (a.currency in Rates.popular) "" else a.currency) }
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
            FlowRow {
                Rates.popular.forEach { c -> ChipSel("${Rates.sign(c)} $c", a.currency == c) { a = a.copy(currency = c); curText = "" } }
            }
            FieldRow("другая (код, напр. GBP)") { TextFieldY(curText, { t -> curText = t.uppercase().take(3); if (curText.length == 3) a = a.copy(currency = curText) }, Modifier.width(80.dp)) }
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
        if (orig != null) SecondaryButton("Удалить счёт") { vm.update { st -> st.copy(accounts = st.accounts.filter { it.id != orig.id }) }; vm.back() }
        if (orig != null && orig.inBudget != a.inBudget) Muted("Перевод счёта ${if (a.inBudget) "в бюджет" else "из бюджета"} пересчитает «на жизнь»: его деньги ${if (a.inBudget) "добавятся к" else "уйдут из"} бюджета.", Modifier.padding(top = 8.dp))
    }
}
