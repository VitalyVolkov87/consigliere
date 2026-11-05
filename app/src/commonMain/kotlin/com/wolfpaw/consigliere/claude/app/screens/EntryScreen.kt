package com.wolfpaw.consigliere.claude.app.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.wolfpaw.consigliere.claude.app.AppModel
import com.wolfpaw.consigliere.claude.app.EntryKind
import com.wolfpaw.consigliere.claude.app.Route
import com.wolfpaw.consigliere.claude.app.dayMonth
import com.wolfpaw.consigliere.claude.app.hm
import com.wolfpaw.consigliere.claude.app.input
import com.wolfpaw.consigliere.claude.app.parseMoney
import com.wolfpaw.consigliere.claude.app.relative
import com.wolfpaw.consigliere.claude.app.rub
import com.wolfpaw.consigliere.claude.app.ui.BottomAction
import com.wolfpaw.consigliere.claude.app.ui.CardBox
import com.wolfpaw.consigliere.claude.app.ui.Choice
import com.wolfpaw.consigliere.claude.app.ui.Field
import com.wolfpaw.consigliere.claude.app.ui.Line
import com.wolfpaw.consigliere.claude.app.ui.Muted
import com.wolfpaw.consigliere.claude.app.ui.SectionLabel
import com.wolfpaw.consigliere.claude.app.ui.Segmented
import com.wolfpaw.consigliere.claude.app.ui.SubHeader
import com.wolfpaw.consigliere.claude.app.ui.SwitchRow
import com.wolfpaw.consigliere.claude.app.ui.extra
import com.wolfpaw.consigliere.claude.core.Fact
import com.wolfpaw.consigliere.claude.core.Moment
import com.wolfpaw.consigliere.claude.core.Money
import com.wolfpaw.consigliere.claude.core.Overview
import com.wolfpaw.consigliere.claude.core.Receipt
import com.wolfpaw.consigliere.claude.core.Snapshot
import com.wolfpaw.consigliere.claude.core.Spending
import com.wolfpaw.consigliere.claude.core.Transfer
import com.wolfpaw.consigliere.claude.core.store.Commands

internal fun kindOf(f: Fact): EntryKind = when (f) {
    is Receipt -> EntryKind.RECEIPT
    is Transfer -> EntryKind.TRANSFER
    else -> EntryKind.SPENDING
}

/** Новая запись или правка: трата, доход вне расписания, перевод между своими счетами. */
@Composable
fun EntryScreen(model: AppModel, o: Overview, route: Route.Entry) {
    val budget = model.document.active ?: return
    val profile = o.profile
    val today = o.now.date
    val editing = remember(route) { route.editId?.let { id -> budget.facts.firstOrNull { it.id == id } } }
    val budgetAccounts = profile.accounts.filter { it.inBudget }

    var kind by remember(route) { mutableStateOf(editing?.let(::kindOf) ?: route.kind) }
    var amountText by remember(route) {
        mutableStateOf(
            when (editing) {
                is Spending -> editing.amount.input()
                is Receipt -> editing.amount.input()
                is Transfer -> editing.amount.input()
                else -> ""
            },
        )
    }
    var account by remember(route) {
        mutableStateOf(
            when (editing) {
                is Spending -> editing.account
                is Receipt -> editing.account
                else -> budgetAccounts.first().id
            },
        )
    }
    var from by remember(route) { mutableStateOf((editing as? Transfer)?.from ?: budgetAccounts.first().id) }
    var to by remember(route) { mutableStateOf((editing as? Transfer)?.to ?: profile.accounts.firstOrNull { it.id != from }?.id ?: from) }
    var text by remember(route) {
        mutableStateOf(
            when (editing) {
                is Spending -> editing.category ?: ""
                is Receipt -> editing.title
                else -> ""
            },
        )
    }
    // Дата: 0 — сегодня, 1 — вчера, 2 — позавчера. У правки — своя дата.
    var dayBack by remember(route) { mutableStateOf(editing?.let { (today - it.at.date).coerceIn(0, 2) } ?: 0) }
    var included by remember(route) { mutableStateOf((editing as? Spending)?.includedIn != null) }

    val amount = parseMoney(amountText)
    val amountError = when {
        amountText.isBlank() -> null
        amount == null -> "Сумма вида 1250 или 1250,50"
        amount.minor <= 0 -> "Сумма больше нуля"
        else -> null
    }
    val date = today.minusDays(dayBack)
    // Ввод остатков в день покупки или позже: покупка могла в него уже войти (решение 5А).
    val snapshot = budget.facts.filterIsInstance<Snapshot>().filter { it.at.date >= date && it.id != editing?.id }.minByOrNull { it.at }
    val at = when {
        editing != null && editing.at.date == date -> editing.at
        dayBack == 0 -> model.now()
        else -> Moment(date, 12 * 60)
    }.let { if (kind == EntryKind.SPENDING && included && snapshot != null && it > snapshot.at) snapshot.at else it }

    val valid = amount != null && amount.minor > 0 && (kind != EntryKind.TRANSFER || from != to)
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (editing == null) runCatching { focus.requestFocus() } }

    Column(Modifier.fillMaxSize()) {
        SubHeader(if (editing == null) "Новая запись" else "Изменить запись", onBack = { model.nav.pop() })
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Segmented(EntryKind.entries.map { it.title }, kind.ordinal, { kind = EntryKind.entries[it] })
            Field(
                amountText, { amountText = it }, "Сумма", Modifier.focusRequester(focus),
                keyboard = KeyboardType.Decimal, suffix = "₽", error = amountError, hint = "Копейки — по желанию, после запятой", big = true,
            )

            when (kind) {
                EntryKind.SPENDING -> {
                    SectionLabel("Счёт")
                    Choice(budgetAccounts.map { it.id to it.name }, account) { account = it }
                    Field(text, { text = it }, "Категория — можно не указывать")
                    val recent = remember(budget.facts) {
                        budget.facts.asReversed().asSequence().filterIsInstance<Spending>().mapNotNull { it.category }.distinct().take(6).toList()
                    }
                    if (recent.isNotEmpty()) Choice(recent.map { it to it }, text) { text = if (text == it) "" else it }
                }
                EntryKind.RECEIPT -> {
                    Field(text, { text = it }, "Откуда деньги", hint = "Например: подарок, возврат долга, премия")
                    SectionLabel("На счёт")
                    Choice(profile.accounts.map { it.id to it.name }, account) { account = it }
                }
                EntryKind.TRANSFER -> {
                    SectionLabel("Откуда")
                    Choice(profile.accounts.map { it.id to it.name }, from) { from = it }
                    SectionLabel("Куда")
                    Choice(profile.accounts.filter { it.id != from }.map { it.id to it.name }, to) { to = it }
                    if (from == to) Muted("Выберите разные счета")
                }
            }

            SectionLabel("Когда")
            Choice(listOf(0 to "Сегодня", 1 to "Вчера", 2 to "Позавчера"), dayBack) { dayBack = it }

            if (kind == EntryKind.SPENDING && snapshot != null) {
                CardBox {
                    SwitchRow(
                        "Уже учтено в остатке",
                        "Остатки введены ${snapshot.at.date.relative(today)} в ${snapshot.at.hm()}. Включите, если покупка была до ввода: " +
                            "она уже есть в остатке и второй раз не спишется — уменьшится «Без категории».",
                        included,
                    ) { included = it }
                }
            }

            if (kind == EntryKind.SPENDING && amount != null && date >= o.current.start && !included) {
                val before = o.remaining + ((editing as? Spending)?.takeIf { it.includedIn == null && it.at.date >= o.current.start }?.amount ?: Money.zero())
                val after = before - amount
                CardBox {
                    Line(
                        "На жизнь до ${o.current.end.dayMonth()} останется",
                        if (after.isNegative) "перерасход ${(-after).rub()}" else after.rub(),
                        bold = true,
                        valueColor = if (after.isNegative) extra.overspend else androidx.compose.ui.graphics.Color.Unspecified,
                    )
                }
            }
            if (kind == EntryKind.RECEIPT) {
                Muted("Доход вне расписания распределится на жизнь до ближайшей точки привязки — в каждом месяце понемногу.")
            }
            Spacer(Modifier.height(8.dp))
        }
        BottomAction(if (editing == null) "Записать" else "Сохранить", enabled = valid) {
            val value = amount ?: return@BottomAction
            val id = editing?.id ?: model.newId(kind.name.first().lowercase())
            val fact: Fact = when (kind) {
                EntryKind.SPENDING -> Spending(id, at, value, account.takeIf { a -> budgetAccounts.any { it.id == a } } ?: budgetAccounts.first().id,
                    text.trim().ifEmpty { null }, if (included) snapshot?.id else null)
                EntryKind.RECEIPT -> Receipt(id, at, value, account, text.trim().ifEmpty { "Доход" })
                EntryKind.TRANSFER -> Transfer(id, at, value, from, to)
            }
            val label = when (kind) {
                EntryKind.SPENDING -> "Записана трата ${value.rub()}"
                EntryKind.RECEIPT -> "Записан доход ${value.rub()}"
                EntryKind.TRANSFER -> "Записан перевод ${value.rub()}"
            }
            val ok = if (editing == null) model.execute(Commands.AddFact(fact, label))
            else model.execute(Commands.UpdateFact(fact, "Изменена запись"))
            if (ok) model.nav.pop()
        }
    }
}
