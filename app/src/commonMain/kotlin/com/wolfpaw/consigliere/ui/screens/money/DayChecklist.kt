package com.wolfpaw.consigliere.ui.screens.money

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.finance.*
import com.wolfpaw.consigliere.core.model.*
import com.wolfpaw.consigliere.ui.kit.*
import com.wolfpaw.consigliere.ui.screens.data.ChoiceChips

/** Две стороны перевода имеют единый статус и один идентификатор. */
internal data class BankItem(val id: String, val title: String, val amounts: Map<String, Kop>)

internal fun checksOnDay(snapshot: FinanceSnapshot?, p: Profile, day: Date): List<BankItem> =
    snapshot?.bankEvents.orEmpty().filter { it.date == day }.mapNotNull { event ->
        val changes = event.postings.groupBy { it.account }.mapValues { (_, rows) ->
            Kop(rows.sumOf { it.own.v - it.debt.v })
        }.filterValues { it.v != 0L }
        if (changes.isEmpty()) return@mapNotNull null
        val op = p.ops.firstOrNull { event.id.substringAfter(':') == it.id.v }
        val fallback = when (event.kind) {
            FinanceOperationKind.TRANSFER -> "Перевод"
            FinanceOperationKind.PURCHASE -> "Покупка"
            FinanceOperationKind.REFUND -> "Возврат"
            FinanceOperationKind.INCOME -> "Поступление"
            FinanceOperationKind.PAYMENT -> "Платёж по карте"
            else -> "Операция"
        }
        val title = if (event.kind == FinanceOperationKind.TRANSFER) fallback
            else event.purpose.ifBlank { op?.category?.takeIf { it.isNotBlank() } ?: fallback }
        BankItem(event.id, title, changes)
    }

internal fun uncheckedCount(items: List<BankItem>, choices: Map<String, Boolean>) =
    items.count { it.id !in choices }

internal fun waitingOn(items: List<BankItem>, choices: Map<String, Boolean>, id: AccountId): Map<String, Kop> =
    items.filter { choices[it.id] == false }.mapNotNull { item ->
        item.amounts[id.v]?.let { item.id to it }
    }.toMap()

internal fun BalanceRow.atBank(items: List<BankItem>, choices: Map<String, Boolean>): BalanceRow {
    val later = waitingOn(items, choices, account.id).values.sumOf { it.v }
    if (later == 0L) return this
    val current = estimate - Kop(later)
    return copy(estimate = current, prefill = current, estimateText = "на момент сверки " + moneyText(current.v, account.currency))
}

@Composable
internal fun DayChecklist(p: Profile, day: Date, items: List<BankItem>, choices: Map<String, Boolean>,
                          onPick: (String, Boolean) -> Unit) {
    if (items.isEmpty()) return
    val left = uncheckedCount(items, choices)
    KitCard {
        KitTitle("Операции за " + dateText(day))
        KitLabel("Что уже отражено в банке? Ожидаемые суммы останутся в плане до конца дня.")
        for ((i, event) in items.withIndex()) {
            KitLabel(event.title, modifier = Modifier.testTag("bank-item-$i"), color = Kit.Text)
            for ((key, amount) in event.amounts.entries.sortedBy { it.value.v }) {
                val acc = p.accounts.firstOrNull { it.id.v == key }
                val sign = if (amount.v > 0) "+" else "−"
                KitLabel((acc?.name ?: key) + "  " + sign + moneyText(kotlin.math.abs(amount.v), acc?.currency ?: "RUB"))
            }
            ChoiceChips(listOf(1, 0), when (choices[event.id]) { true -> 1; false -> 0; null -> -1 },
                { if (it == 1) "Прошла" else "Ещё нет" }, { "bank-$i-$it" }, { onPick(event.id, it == 1) })
        }
        KitLabel(if (left == 0) "Все операции проверены" else "Осталось проверить " + left + " из " + items.size,
            color = if (left == 0) Kit.Green else Kit.Warn)
    }
}
