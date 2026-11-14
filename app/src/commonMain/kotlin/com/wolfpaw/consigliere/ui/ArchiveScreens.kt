package com.wolfpaw.consigliere.ui

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.wolfpaw.consigliere.core.*

private fun full(d: Date) = "${d.d} ${GEN[d.m - 1]} ${d.y}"

/**
 * Окончание работы (задача №20): последний рабочий день, после него выплат нет, работа уходит в архив «Моих данных».
 * Из архива работа возвращается с даты; дни между окончанием и возвратом не оплачиваются. Прошлые выплаты не меняются.
 */
@Composable
fun JobEndBlock(model: AppModel, job: Job, onDone: () -> Unit, open0: Boolean = false) {
    val today = model.today
    val end = job.endedOn
    // Возврат: позже последнего рабочего дня и не раньше сегодня, прошлое не переписывается.
    val min = if (end == null) today else maxOf(today, end.plusDays(1))
    var open by remember { mutableStateOf(open0) }
    var day by remember { mutableStateOf(min) }
    Well(gap = 8) {
        if (end == null) {
            T("Закончить работу", 15, 700)
            Sub("Последний рабочий день. За дни после него выплат не будет, прошлые остаются.")
        } else {
            T("Работа закончилась ${full(end)}", 15, 700)
            Sub("Лежит в архиве. Вернуть можно с даты: дни между ними не оплачиваются.")
        }
        DateField(day, today, open, { open = !open }, if (end == null) "Последний день" else "Вернуться с", year = true, min = min) { day = it; open = false }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (end == null) Btn2("Закончить работу", "check") { model.endJob(job.id, day); onDone() }
            else Btn2("Вернуть из архива", "history") { model.returnJob(job.id, day); onDone() }
        }
    }
}

/** Закрыть кредит датой: платежи до неё идут как обычно, долг на эту дату гасится целиком, после неё кредита нет. Кредит уходит в архив. */
@Composable
fun LoanCloseBlock(model: AppModel, i: Int, onDone: () -> Unit, open0: Boolean = false) {
    val today = model.today
    var open by remember { mutableStateOf(open0) }
    var day by remember { mutableStateOf(today) }
    Well(gap = 8) {
        T("Закрыть кредит", 15, 700)
        Sub("Платежи до этой даты остаются, долг на эту дату гасится целиком, после неё платежей не будет. Кредит уйдёт в архив, его можно вернуть.")
        DateField(day, today, open, { open = !open }, "Закрыт с", year = true, min = today) { day = it; open = false }
        val debt = remember(day, model.profile) { ArchiveEdits.closingDebt(model.profile, i, day) }
        if (debt != null) Row { T("Погашение ${dayMonth(day)}", 14, modifier = Modifier.weight(1f)); T(money(debt), 14, 700) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Btn2("Закрыть кредит", "check") { model.closeLoan(i, day); onDone() } }
    }
}

/** Вернуть закрытый кредит из архива с даты и долгом на эту дату: открывается новая запись, прошлое остаётся. */
@Composable
fun LoanReturnBlock(model: AppModel, i: Int, l: Loan, onDone: () -> Unit, open0: Boolean = false) {
    val today = model.today
    val closed = l.closedOn ?: return
    val min = maxOf(today, closed)
    var open by remember { mutableStateOf(open0) }
    var day by remember { mutableStateOf(min) }
    var bal by remember { mutableStateOf("") }
    val sum = parseRub(bal)
    Well(gap = 8) {
        T("Вернуть кредит", 15, 700)
        Sub("Откроется новая запись с этой даты: ставка и платёж прежние, долг вы вводите сами.")
        DateField(day, today, open, { open = !open }, "Вернуть с", year = true, min = min) { day = it; open = false }
        AmountInput(bal, { bal = it }, label = "Долг на эту дату", focus = false)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Btn2("Вернуть из архива", "history", onClick = if (sum != null && sum > 0) ({ model.returnLoan(i, day, sum); onDone() }) else null)
        }
    }
}
