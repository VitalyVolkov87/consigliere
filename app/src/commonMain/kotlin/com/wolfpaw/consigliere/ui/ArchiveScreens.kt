package com.wolfpaw.consigliere.ui

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.wolfpaw.consigliere.core.*

private fun full(d: Date) = "${d.d} ${GEN[d.m - 1]} ${d.y}"

/** «трёх средних месячных заработков» или «шести» для района Крайнего Севера. */
internal fun freeMonthsText(n: Int) = if (n == 6) "шести средних месячных заработков" else "трёх средних месячных заработков"

/** Дни в сотых долях: «7 дней», «9,33 дня». */
internal fun daysH(h: Long): String =
    if (h % 100 == 0L) days((h / 100).toInt()) else "${h / 100},${(h % 100).toString().padStart(2, '0').trimEnd('0')} дня"

/**
 * Окончание работы (задача №20): последний рабочий день, после него выплат нет, работа уходит в архив «Моих данных».
 * Из архива работа возвращается с даты; дни между окончанием и возвратом не оплачиваются. Прошлые выплаты не меняются.
 * Задача №16: с последней зарплатой приходят компенсация неиспользованного отпуска (ст. 127 ТК) и выходное пособие (ст. 178 ТК);
 * здесь они видны заранее и после окончания. [sevMode0] и [sevText0] — начальный ввод пособия (0 нет, 1 суммой, 2 средний × дни).
 */
@Composable
fun JobEndBlock(model: AppModel, job: Job, onDone: () -> Unit, open0: Boolean = false, sevMode0: Int = 0, sevText0: String = "") {
    val today = model.today
    val end = job.endedOn
    // Возврат: позже последнего рабочего дня и не раньше сегодня, прошлое не переписывается.
    val min = if (end == null) today else maxOf(today, end.plusDays(1))
    var open by remember { mutableStateOf(open0) }
    var day by remember { mutableStateOf(min) }
    var sevMode by remember { mutableStateOf(sevMode0) }
    var sevText by remember { mutableStateOf(sevText0) }
    var vacDays by remember(job.id) { mutableStateOf(job.vacationDaysYear.toString()) }
    var vacUsed by remember(job.id) { mutableStateOf(if (job.vacationUsedBefore > 0) job.vacationUsedBefore.toString() else "") }
    val sum = if (sevMode == 1) parseRub(sevText) ?: 0L else 0L
    // Рабочие дни пособия по умолчанию: рабочие дни по графику за месяц после последнего дня.
    val defaultDays = remember(job, day) { Engine(model.profile).severanceDefaultDays(job, day) }
    val sevDays = if (sevMode == 2) sevText.toIntOrNull() ?: defaultDays else 0
    Well(gap = 8) {
        if (end == null) {
            T("Закончить работу", 15, 700)
            Sub("Последний рабочий день. За дни после него выплат не будет, прошлые остаются.")
        } else {
            T("Работа закончилась ${full(end)}", 15, 700)
            Sub("Лежит в архиве. Вернуть можно с даты: дни между ними не оплачиваются.")
        }
        DateField(day, today, open, { open = !open }, if (end == null) "Последний день" else "Вернуться с", year = true, min = min) { day = it; open = false }
        if (end == null) {
            Lbl("Отпуск в году")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) { TextIn(vacDays, { x -> vacDays = x.filter(Char::isDigit).take(3); model.setVacationDays(job.id, (vacDays.toIntOrNull() ?: 28).coerceIn(0, 120), vacUsed.toIntOrNull() ?: 0) }, "28", number = true, suffix = "дней") }
                Column(Modifier.weight(1f)) { TextIn(vacUsed, { x -> vacUsed = x.filter(Char::isDigit).take(3); model.setVacationDays(job.id, (vacDays.toIntOrNull() ?: 28).coerceIn(0, 120), vacUsed.toIntOrNull() ?: 0) }, "0", number = true, suffix = "уже были") }
            }
            Sub("Сколько дней отпуска положено в год и сколько вы уже отгуляли до начала учёта: остаток оплатят при окончании работы.", size = 12)
            Lbl("Выходное пособие")
            Seg(listOf("Нет", "Суммой", "Средний × дни"), sevMode) { sevMode = it; sevText = "" }
            if (sevMode == 2) Sub("Рабочие дни, за которые платят пособие. По умолчанию рабочие дни по графику за месяц после последнего дня: $defaultDays.", size = 12)
            if (sevMode == 1) AmountInput(sevText, { sevText = it }, label = "Сумма пособия", focus = false)
            if (sevMode == 2) TextIn(sevText, { x -> sevText = x.filter(Char::isDigit).take(3) }, "$defaultDays", number = true, suffix = "дней")
        }
        // Что придёт с последней зарплатой: считаем так, будто работа закончена в выбранный день (или уже закончилась).
        val shown = end ?: day
        val p2 = remember(shown, sevMode, sevText, vacDays, vacUsed, model.profile) {
            if (end == null) ArchiveEdits.endJob(model.profile, job.id, shown, today, sum, sevDays) else model.profile
        }
        val j2 = p2.jobs.firstOrNull { it.id == job.id } ?: job
        val calc = remember(p2) {
            val e = Engine(p2)
            val st = e.settlement(j2)
            val date = e.slip(j2, shown.ym).salaryDate
            val extras = e.jobPayments(j2, date.ym).firstOrNull { it.ref == "salary:${j2.id}:${shown.ym}" }?.extras ?: emptyList()
            Triple(st, date, extras)
        }
        val (st, payDate, extras) = calc
        if (st != null && (end == null || st.gross > 0)) {
            Divider()
            if (j2.startedAt == null) Sub("Укажите, с какой даты вы работаете: без неё компенсацию отпуска не посчитать.", size = 12)
            Kv(buildList {
                add("Компенсация отпуска" to money(st.compensation))
                if (st.severance > 0) add("Выходное пособие" to money(st.severance))
                val ndfl = extras.sumOf { it.ndfl }
                if (ndfl > 0) add("НДФЛ" to money(-ndfl))
            })
            if (st.compensation > 0) Sub("Не использовано ${daysH(st.unusedHundredths)} из ${daysH(st.earnedHundredths)}, положенных за ${st.months} ${plural(st.months, "месяц", "месяца", "месяцев")} работы. Средний заработок ${money(st.avgDaily)} в день.", size = 12)
            if (st.severance > 0 && st.severanceDays > 0) Sub("Средний заработок ${money(st.severanceAvg)} за ${if (st.severanceByHours) "час" else "рабочий день"} × ${days(st.severanceDays)}.", size = 12)
            if (st.severance > 0) Sub(
                if (st.severanceTaxable > 0) "Без НДФЛ в пределах ${freeMonthsText(st.freeMonths)}, ${money(st.severanceLimit)}. Облагается ${money(st.severanceTaxable)}."
                else "Без НДФЛ: в пределах ${freeMonthsText(st.freeMonths)}, ${money(st.severanceLimit)}.", size = 12)
            Sub("Придут ${dayMonth(payDate)}, в последний рабочий день.", size = 12)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (end == null) Btn2("Закончить работу", "check") { model.endJob(job.id, day, sum, sevDays); onDone() }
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
