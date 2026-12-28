package com.wolfpaw.consigliere.ui.screens.money

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.finance.*
import com.wolfpaw.consigliere.core.model.*
import com.wolfpaw.consigliere.ui.kit.*
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.Alignment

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
    KitCard {
        KitTitle("Сегодня · " + dateText(day))
        KitLabel("Галочки общие с лентой. Остальные операции пройдут позже.")
        for ((i, event) in items.withIndex()) {
            val posted = choices[event.id] == true
            Row(verticalAlignment = Alignment.CenterVertically) {
                KitCheck(posted, "bank-$i", event.title) { onPick(event.id, !posted) }
                Column(Modifier.weight(1f)) {
                    KitLabel(event.title, modifier = Modifier.testTag("bank-item-$i"), color = Kit.Text)
                    for ((key, amount) in event.amounts.entries.sortedBy { it.value.v }) {
                        val acc = p.accounts.firstOrNull { it.id.v == key }
                        val sign = if (amount.v > 0) "+" else "−"
                        KitLabel((acc?.name ?: key) + "  " + sign + moneyText(kotlin.math.abs(amount.v), acc?.currency ?: "RUB"))
                    }
                }
            }
        }
    }
}
