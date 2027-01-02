package com.wolfpaw.consigliere.ui.screens.money

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.finance.orderedDayRefs
import com.wolfpaw.consigliere.core.finance.withDayOrder
import com.wolfpaw.consigliere.core.model.OpKind
import com.wolfpaw.consigliere.core.model.Profile
import com.wolfpaw.consigliere.core.model.reorderDisplay
import com.wolfpaw.consigliere.core.rubEquivalent
import com.wolfpaw.consigliere.data.SaveOutcome
import com.wolfpaw.consigliere.ui.AppState
import com.wolfpaw.consigliere.ui.kit.*

internal data class DayPayment(val ref: String, val title: String, val amount: String, val incoming: Boolean)

internal fun DayRow.orderRef(): String? = when (this) {
    is DayRow.Planned -> flow.ref
    is DayRow.Recorded -> op.postingId.takeUnless { op.kind == OpKind.RECONCILE }
    is DayRow.Reconciled -> null
}

internal fun MoneyView.orderedRows(day: Date, profile: Profile?): List<DayRow> {
    val rows = dayRows(day) + pending.filter { it.date == day }.map { DayRow.Planned(it) }
    if (profile == null || profile.dayOrders.isEmpty()) return rows
    val order = profile.orderedDayRefs(day, rows.mapNotNull { it.orderRef() })
    val ranks = order.withIndex().associate { it.value to it.index }
    return rows.sortedBy { ranks[it.orderRef()] ?: Int.MAX_VALUE }
}

/** Внутренние переводы и сверка сами по себе не создают дохода или расхода. */
internal fun List<DayRow>.hasIncomeAndExpense(): Boolean {
    var incoming = false
    var outgoing = false
    val seen = hashSetOf<String>()
    for (row in this) {
        val ref = row.orderRef() ?: continue
        if (!seen.add(ref)) continue
        when (row) {
            is DayRow.Planned -> {
                if (row.flow.amount.v == 0L || row.flow.kind == FlowKind.TRANSFER) continue
                if (row.flow.kind == FlowKind.INCOME) incoming = true else outgoing = true
            }
            is DayRow.Recorded -> {
                if (row.op.kind == OpKind.TRANSFER || row.op.kind == OpKind.CARD_CASH) continue
                if (row.op.amount.v > 0L) incoming = true
                if (row.op.amount.v < 0L) outgoing = true
            }
            is DayRow.Reconciled -> continue
        }
        if (incoming && outgoing) return true
    }
    return false
}

internal fun MoneyView.dayPayments(day: Date, profile: Profile): List<DayPayment> =
    orderedRows(day, profile).mapNotNull { row ->
        val id = row.orderRef() ?: return@mapNotNull null
        when (row) {
            is DayRow.Planned -> DayPayment(id, row.flow.title, rubAmount(row.flow.amount), row.flow.kind == FlowKind.INCOME)
            is DayRow.Recorded -> {
                val sum = row.op.rubEquivalent(profile.accounts)
                val title = row.op.note.ifBlank { row.op.category.ifBlank { "Операция" } }
                DayPayment(id, title, rubAmount(if (sum.v < 0L) -sum else sum), sum.v > 0L)
            }
            is DayRow.Reconciled -> null
        }
    }.distinctBy { it.ref }

@Composable
internal fun DayOrderSheet(state: AppState, day: Date, now: MoneyView, onClose: () -> Unit) {
    val profile = state.profile ?: return
    val payments = remember(day, now, profile) { now.dayPayments(day, profile) }
    val byId = remember(payments) { payments.associateBy { it.ref } }
    var order by remember(day, payments) { mutableStateOf(payments.map { it.ref }) }
    var repeat by remember(day) { mutableStateOf(true) }
    var error by remember(day) { mutableStateOf<String?>(null) }
    ExplainSheet("Порядок · " + dateText(day), onClose, bottom = {
        KitButton("Сохранить", Modifier.testTag("day-order-save"), fullWidth = true, enabled = order.size >= 2) {
            val result = state.edit { it.withDayOrder(day, order, repeat) }
            if (result is SaveOutcome.Failed) error = result.message else onClose()
        }
    }) {
        KitLabel("Сверху то, что происходит раньше. Поставьте зарплату выше платежей, которые оплачиваете из неё.")
        order.forEachIndexed { index, ref ->
            val item = byId.getValue(ref)
            Row(Modifier.fillMaxWidth().testTag("day-order-row-" + index),
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    KitText((index + 1).toString() + ". " + item.title, weight = FontWeight.SemiBold)
                    KitText((if (item.incoming) "+" else "−") + item.amount,
                        color = if (item.incoming) Kit.Green else Kit.Text, size = KitType.Label)
                }
                KitIconButton(KitIcon.UP, "Раньше · " + item.title, enabled = index > 0) {
                    order = reorderDisplay(order, index, -1)
                }
                KitIconButton(KitIcon.DOWN, "Позже · " + item.title, enabled = index < order.lastIndex) {
                    order = reorderDisplay(order, index, 1)
                }
            }
        }
        KitChip("С этого дня и дальше", repeat, tag = "day-order-repeat") { repeat = true }
        KitChip("Только этот день", !repeat, tag = "day-order-once") { repeat = false }
        KitLabel(if (repeat) "Если эти операции снова совпадут по дате, порядок сохранится."
            else "В следующие месяцы продолжит действовать обычный порядок.")
        error?.let { KitLabel(it, color = Kit.Warn) }
    }
}
