package com.wolfpaw.consigliere.ui.screens.plan

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.finance.*
import com.wolfpaw.consigliere.ui.kit.*
import com.wolfpaw.consigliere.ui.screens.money.monthTitle
import com.wolfpaw.consigliere.ui.screens.money.dateText

internal data class CellSelection(val row: PlanRow, val column: PlanColumn, val part: Int?)

private fun movementName(move: FinanceMove, s: FinanceSnapshot?, month: PlanMonthData): String {
    val type = move.ref.substringBefore(':')
    val id = move.ref.substringAfter(':').substringBefore(':')
    val card = s?.cards?.find { it.id.v == id }?.name ?: "Карта"
    val loan = s?.loans?.find { it.id.v == id }?.name ?: "Кредит"
    return when (type) {
        "cardmin" -> "$card · минимум"
        "cardgoal" -> "$card · из целей"
        else -> month.entries.firstOrNull { it.ref == move.ref && it.date == move.date }?.title?.takeIf { it.isNotBlank() }
            ?: when (type) {
                "loan" -> loan
                "loanprepay", "prepay" -> "$loan · досрочно"
                "advance" -> "Аванс"
                "salary" -> "Зарплата"
                "goal" -> "Взнос на цель"
                "snowball", "remainder" -> "Накопления"
                else -> if (move.amount.v > 0) "Поступление" else "Платёж"
            }
    }
}

private fun moneyCell(k: Kop) = rubText(k) + " ₽"

@Composable
internal fun CellDetails(cell: CellSelection, year: List<PlanRow>, snapshot: FinanceSnapshot?,
                        capital: Map<YearMonth, FinanceCapitalMonth>, close: () -> Unit) {
    val (row, column, part) = cell
    val m = row.month
    val ym = m.ym
    val segment = part?.let { m.parts[it] }
    val movement = part?.let { m.periods[it] } ?: m.movement
    val f = movement.flows
    val total = if (part == null) row.value(column) else when (column) {
        PlanColumn.INCOME -> f.income
        PlanColumn.LOANS -> f.loans
        PlanColumn.BILLS -> f.bills + f.cardMinimum
        PlanColumn.SETASIDE -> f.required + f.cardMinimum
        PlanColumn.PREPAY -> f.early
        PlanColumn.GOALS -> f.goals
        PlanColumn.LIFE -> movement.life
        PlanColumn.RESERVE -> movement.closing
        PlanColumn.DELTA -> movement.delta
        else -> null
    }
    val label = when {
        year.isNotEmpty() -> ym.y.toString()
        segment != null -> dateText(segment.start) + " – " + dateText(segment.end)
        else -> monthTitle(ym.m) + " " + ym.y
    }
    Dialog(onDismissRequest = close) {
        KitCard(Modifier.fillMaxWidth().heightIn(max = 610.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            KitLabel(label)
            KitTitle(column.talk + " · " + (total?.let(::moneyCell) ?: "—"))
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (year.isNotEmpty()) {
                    val balance = column in listOf(PlanColumn.RESERVE, PlanColumn.DEBT, PlanColumn.CAPITAL, PlanColumn.SAVINGS)
                    KitLabel(if (balance) "Показан остаток последнего месяца. Ниже — остатки по месяцам." else "Сумма месяцев в таблице")
                    for (r in year) KitRow(monthTitle(r.month.ym.m), value = r.value(column)?.let(::moneyCell))
                } else when (column) {
                    PlanColumn.DELTA, PlanColumn.RESERVE -> {
                        KitRow("На начало", value = moneyCell(movement.opening))
                        KitRow("Доходы", value = moneyCell(f.income))
                        KitRow("Платежи", value = moneyCell(-f.payments))
                        KitRow("На жизнь", value = moneyCell(-movement.life))
                        val other = movement.delta - f.net + movement.life
                        if (other.v != 0L) KitRow("Переводы и поправки", value = moneyCell(other))
                        KitRow("Изменение", value = moneyCell(movement.delta))
                        KitRow("На конец", value = moneyCell(movement.closing))
                    }
                    PlanColumn.LIFE -> {
                        KitLabel("Лимит расходов с учётом будущих обязательств")
                        for (p in m.parts.filter { segment == null || it == segment })
                            KitRow(dateText(p.start) + " – " + dateText(p.end), value = moneyCell(p.allotted))
                        if (part == null) {
                            KitRow("Уже занято", value = moneyCell(m.used))
                            KitRow("Осталось", value = moneyCell(m.left))
                            if (m.over.v > 0) KitRow("Превышение", value = moneyCell(m.over))
                        }
                    }
                    PlanColumn.CAPITAL, PlanColumn.SAVINGS -> {
                        val cap = capital[ym]
                        if (cap == null) KitLabel("Подробных данных за этот месяц нет.")
                        else if (column == PlanColumn.CAPITAL) {
                            KitRow("Свободные деньги", value = moneyCell(cap.free))
                            KitRow("Накопления", value = moneyCell(cap.savings))
                            KitRow("Минус долг", value = moneyCell(-cap.debt))
                        } else {
                            KitLabel("Остаток на накопительных счетах на конец месяца")
                            capital[ym.prev()]?.let {
                                KitRow("На начало", value = moneyCell(it.savings))
                                KitRow("Изменение", value = moneyCell(cap.savings - it.savings))
                            }
                        }
                    }
                    PlanColumn.DEBT -> {
                        KitLabel("Остатки долгов на конец месяца")
                        var sum = 0L
                        if (snapshot != null) {
                            for (loan in snapshot.loanSchedule.filter { it.ym == ym && it.debtAtMonthEnd.v > 0 }) {
                                KitRow(snapshot.loans.find { it.id == loan.loanId }?.name ?: "Кредит", value = moneyCell(loan.debtAtMonthEnd))
                                sum += loan.debtAtMonthEnd.v
                            }
                            for (card in snapshot.cardSchedule.filter { it.ym == ym && it.closing.v > 0 }) {
                                KitRow(snapshot.cards.find { it.id == card.cardId }?.name ?: "Карта", value = moneyCell(card.closing))
                                sum += card.closing.v
                            }
                        }
                        if (total != null && total.v != sum) KitRow("Без детализации", value = moneyCell(total - Kop(sum)))
                        if (total?.v == 0L) KitLabel("Долгов на конец месяца нет.")
                    }
                    else -> {
                        val minimum = f.cardEvents.filter { it.ref.startsWith("cardmin:") }
                        val moves = when (column) {
                            PlanColumn.INCOME -> f.salaryEvents + f.otherEvents
                            PlanColumn.LOANS -> f.requiredEvents.filter { it.ref.startsWith("loan:") }
                            PlanColumn.BILLS -> f.requiredEvents.filterNot { it.ref.startsWith("loan:") } + minimum
                            PlanColumn.SETASIDE -> f.requiredEvents + minimum
                            PlanColumn.PAY -> f.requiredEvents + minimum + f.earlyEvents + f.goalEvents
                            PlanColumn.PREPAY -> f.earlyEvents
                            PlanColumn.GOALS -> f.goalEvents
                            else -> emptyList()
                        }
                        for (move in moves.sortedBy { it.date }) {
                            val value = if (column == PlanColumn.INCOME) move.amount else -move.amount
                            KitRow(move.date.d.toString() + " · " + movementName(move, snapshot, m), value = moneyCell(value))
                        }
                        if (moves.isEmpty()) KitLabel("На этот период нет назначенных сумм в этом столбце.")
                        if (column in listOf(PlanColumn.SETASIDE, PlanColumn.BILLS, PlanColumn.PAY)) {
                            for (card in snapshot?.cards.orEmpty()) {
                                val due = card.nextMinimum ?: continue
                                if (due.date.ym != ym || (segment != null && !segment.contains(due.date))) continue
                                KitLabel(card.name + " · " + dateText(due.date))
                                KitRow("Минимум", value = moneyCell(due.requested))
                                KitRow("Зачтено", value = moneyCell(due.credited))
                                if (due.planned.v > 0) KitRow("Другие пополнения", value = moneyCell(due.planned))
                                KitRow("Осталось внести", value = moneyCell(due.left))
                            }
                        }
                        if (column == PlanColumn.PREPAY && f.goals.v > 0L)
                            KitLabel("В этом периоде на цели направлено " + moneyCell(f.goals) + ". Подробности в столбце «Цели».")
                    }
                }
            }
            KitButton("Закрыть", fullWidth = true, secondary = true, onClick = close)
            }
        }
    }
}
