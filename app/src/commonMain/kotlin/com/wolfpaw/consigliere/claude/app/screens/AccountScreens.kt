package com.wolfpaw.consigliere.claude.app.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.wolfpaw.consigliere.claude.app.AddKind
import com.wolfpaw.consigliere.claude.app.AppModel
import com.wolfpaw.consigliere.claude.app.Route
import com.wolfpaw.consigliere.claude.app.dayMonth
import com.wolfpaw.consigliere.claude.app.full
import com.wolfpaw.consigliere.claude.app.hm
import com.wolfpaw.consigliere.claude.app.icon
import com.wolfpaw.consigliere.claude.app.input
import com.wolfpaw.consigliere.claude.app.parseMoney
import com.wolfpaw.consigliere.claude.app.parseRate
import com.wolfpaw.consigliere.claude.app.quoted
import com.wolfpaw.consigliere.claude.app.rateInput
import com.wolfpaw.consigliere.claude.app.rateText
import com.wolfpaw.consigliere.claude.app.rub
import com.wolfpaw.consigliere.claude.app.signedRub
import com.wolfpaw.consigliere.claude.app.ui.CardBox
import com.wolfpaw.consigliere.claude.app.ui.Field
import com.wolfpaw.consigliere.claude.app.ui.FormScreen
import com.wolfpaw.consigliere.claude.app.ui.Icons
import com.wolfpaw.consigliere.claude.app.ui.Line
import com.wolfpaw.consigliere.claude.app.ui.Muted
import com.wolfpaw.consigliere.claude.app.ui.NavRow
import com.wolfpaw.consigliere.claude.app.ui.Notice
import com.wolfpaw.consigliere.claude.app.ui.PrimaryButton
import com.wolfpaw.consigliere.claude.app.ui.SecondaryButton
import com.wolfpaw.consigliere.claude.app.ui.SectionLabel
import com.wolfpaw.consigliere.claude.app.ui.Separator
import com.wolfpaw.consigliere.claude.app.ui.SubHeader
import com.wolfpaw.consigliere.claude.app.ui.SwitchRow
import com.wolfpaw.consigliere.claude.app.ui.Title
import com.wolfpaw.consigliere.claude.app.ui.Tone
import com.wolfpaw.consigliere.claude.app.ui.pal
import com.wolfpaw.consigliere.claude.core.Account
import com.wolfpaw.consigliere.claude.core.AccountKind
import com.wolfpaw.consigliere.claude.core.FindingCode
import com.wolfpaw.consigliere.claude.core.Money
import com.wolfpaw.consigliere.claude.core.Overview
import com.wolfpaw.consigliere.claude.core.Periods
import com.wolfpaw.consigliere.claude.core.Snapshot
import com.wolfpaw.consigliere.claude.core.store.Commands

/** Счета: карты и наличные — бюджет, из них живём; вклады, накопительные, брокерские — накопления. */
@Composable
fun AccountsScreen(model: AppModel, o: Overview) {
    val p = o.profile
    val balances = o.ledger.balances
    Column(Modifier.fillMaxSize()) {
        SubHeader("Счета", onBack = { model.nav.pop() })
        LazyColumn(Modifier.weight(1f).padding(horizontal = 12.dp), contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            for ((budget, title) in listOf(true to "Бюджет — из этих денег живём и платим", false to "Накопления — в «на жизнь» не входят")) {
                val list = p.accounts.filter { it.inBudget == budget }
                if (list.isEmpty()) continue
                item { SectionLabel(title) }
                item {
                    CardBox(padding = 12) {
                        list.forEachIndexed { i, a ->
                            if (i > 0) Separator()
                            NavRow(a.name, a.kind.title + if (a.rateBp > 0) " · ${rateText(a.rateBp)}" else "", a.kind.icon(), (balances[a.id] ?: Money.zero()).rub()) {
                                model.nav.push(Route.AccountEdit(a.id))
                            }
                        }
                    }
                }
            }
            item { PrimaryButton("Добавить счёт", Modifier.fillMaxWidth(), Icons.Plus) { model.nav.push(Route.AccountEdit(null)) } }
            item { SecondaryButton("Ввести остатки", Modifier.fillMaxWidth(), Icons.Bank) { model.nav.pop(); model.nav.sheet = AddKind.BALANCES } }
        }
    }
}

@Composable
fun AccountEditScreen(model: AppModel, o: Overview, id: String?) {
    val p = o.profile
    val stored = id?.let { i -> p.accounts.firstOrNull { it.id == i } }
    var name by remember { mutableStateOf(stored?.name ?: "") }
    var kind by remember { mutableStateOf(stored?.kind ?: AccountKind.CARD) }
    var inBudget by remember { mutableStateOf(stored?.inBudget ?: true) }
    var rate by remember { mutableStateOf(stored?.rateBp?.takeIf { it > 0 }?.let { rateInput(it) } ?: "") }
    var opening by remember { mutableStateOf("") }
    FormScreen(if (stored == null) "Новый счёт" else stored.name, onBack = { model.nav.pop() }, action = "Сохранить", onAction = {
        val n = name.trim().ifEmpty { return@FormScreen model.say("Введите название") }
        val acc = Account(stored?.id ?: model.newId("acc"), n, inBudget, kind, parseRate(rate) ?: 0)
        val start = if (stored == null) parseMoney(opening) ?: Money.zero() else null
        if (model.execute(Commands.UpsertAccount(acc, start))) model.nav.pop()
    }) {
        Field(name, { name = it }, "Название", hint = "Например, «Зарплатная карта» или «Вклад 18%»")
        FlowChips(AccountKind.entries.map { it to it.title }, kind) { k ->
            kind = k
            if (stored == null) inBudget = k == AccountKind.CARD || k == AccountKind.CASH
        }
        SwitchRow("Деньги бюджета", "Включено — живём с этого счёта, его остаток входит в «на жизнь». Выключено — накопления.", inBudget) { inBudget = it }
        if (!inBudget || kind == AccountKind.SAVINGS || kind == AccountKind.DEPOSIT) RateField(rate, { rate = it }, "Доходность, % годовых", hint = "для прогноза роста накоплений")
        if (stored == null) MoneyField(opening, { opening = it }, "Сколько сейчас", allowMinus = true)
        else {
            Line("Остаток по расчёту", (o.ledger.balances[stored.id] ?: Money.zero()).rub())
            Muted("Остаток меняется операциями или вводом остатков («+» → Остатки).", size = 12)
            if (stored.inBudget && p.accounts.count { it.inBudget } == 1 && !inBudget) Notice("Нужен хотя бы один счёт бюджета.", Tone.WARN)
            SecondaryButton("Удалить счёт", Modifier.fillMaxWidth(), Icons.Trash, pal.overspend) {
                if (model.execute(Commands.RemoveAccount(stored.id))) model.nav.pop()
            }
        }
    }
}

/**
 * Итог ввода остатков: сколько ожидалось и сколько есть, что ушло в «без категории», подсказки
 * (похоже, плановая операция ещё не прошла; введены не все счета). Если между вводами больше одного периода —
 * спросить, к какому отнести незаписанное.
 */
@Composable
fun ReconScreen(model: AppModel, o: Overview, snapshotId: String) {
    val budget = model.document.active ?: return
    val p = o.profile
    val snap = budget.facts.firstOrNull { it.id == snapshotId } as? Snapshot
    val r = o.ledger.reconciliations.firstOrNull { it.snapshotId == snapshotId }
    Column(Modifier.fillMaxSize()) {
        SubHeader("Сверка остатков", snap?.let { "${it.at.date.full()}, ${it.at.hm()}" }, onBack = { model.nav.pop() })
        if (snap == null) {
            Muted("Ввод остатков удалён.", Modifier.padding(16.dp))
            return@Column
        }
        LazyColumn(Modifier.weight(1f).padding(horizontal = 12.dp), contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (r == null) {
                item { Muted("Считаю…", Modifier.padding(8.dp)) }
                return@LazyColumn
            }
            item {
                CardBox {
                    Title("Деньги бюджета")
                    Line("По расчёту", r.expectedBudget.rub())
                    Line("Введено", r.enteredBudget.rub(), bold = true)
                    Separator()
                    val change = r.estimatedChange
                    when {
                        change.minor > 0 -> Line("Не записано трат", change.rub(), valueColor = pal.overspend, sub = "добавлено в «без категории» — уменьшит «на жизнь» периода")
                        change.minor < 0 -> Line("Оценка трат уменьшена", (-change).rub(), valueColor = pal.live, sub = "прошлый ввод насчитал лишнее")
                        else -> Line("Совпало", "всё записано", valueColor = pal.live)
                    }
                    if (!r.unexplainedIncrease.isZero) Line("Денег больше расчёта", r.unexplainedIncrease.rub(), valueColor = pal.live,
                        sub = "не записанный доход или возврат — останется в свободных деньгах")
                    if (!r.capitalChange.isZero) Line("Накопления изменились", r.capitalChange.signedRub(), sub = "проценты, рост или незаписанный перевод")
                }
            }
            if (r.findings.isNotEmpty()) item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    r.findings.forEach { f ->
                        Notice(
                            when (f.code) {
                                FindingCode.SCHEDULED_NOT_OBSERVED -> "Разница ${f.amount.rub()} равна операции «${f.title ?: ""}»" + (f.date?.let { " ${it.dayMonth()}" } ?: "") +
                                    ". Возможно, она ещё не прошла по счёту — тогда введите остатки позже."
                                FindingCode.PARTIAL_BUDGET_SNAPSHOT -> "Введены не все счета бюджета, а денег больше на ${f.amount.rub()}. Возможно, был перевод с другого счёта — введите и его."
                            },
                            Tone.WARN,
                        )
                    }
                }
            }
            if (r.askPeriod) item {
                CardBox {
                    Title("К какому периоду отнести незаписанное?")
                    Muted("С прошлого ввода остатков прошло больше одного периода.", size = 12)
                    val periods = generateSequence(r.attributedTo) { Periods.containing(it.start.minusDays(1), p.periodPolicy) }.take(3).toList().reversed() +
                        listOf(r.suggestedPeriod).filter { it != r.attributedTo }
                    FlowChips(periods.distinct().map { it to "${it.start.day}–${it.end.dayMonth()}" }, r.attributedTo) { per ->
                        model.execute(Commands.UpdateFact(snap.copy(attributeTo = per), "Незаписанное отнесено к ${per.start.day}–${per.end.dayMonth()}"))
                    }
                }
            }
            item {
                CardBox {
                    Title("Счета")
                    snap.balances.forEach { (acc, v) -> Line(p.quoted(acc), v.rub()) }
                }
            }
            item {
                SecondaryButton("Удалить ввод остатков", Modifier.fillMaxWidth(), Icons.Trash, pal.overspend) {
                    if (model.execute(Commands.RemoveFact(snap.id, "Удалён ввод остатков"))) model.nav.pop()
                }
            }
        }
    }
}
