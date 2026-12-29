package com.wolfpaw.consigliere.ui.screens.data

import com.wolfpaw.consigliere.ui.kit.KitType
import com.wolfpaw.consigliere.ui.screens.money.shortDateText
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.ui.kit.KitRow
import com.wolfpaw.consigliere.ui.kit.KitButton
import com.wolfpaw.consigliere.ui.screens.money.*
import com.wolfpaw.consigliere.core.model.JobId
import com.wolfpaw.consigliere.core.model.jobsInDisplayOrder
import com.wolfpaw.consigliere.ui.AppState
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitCard
import com.wolfpaw.consigliere.ui.kit.KitEmpty
import com.wolfpaw.consigliere.ui.kit.KitLabel
import com.wolfpaw.consigliere.ui.kit.KitTitle
import com.wolfpaw.consigliere.ui.kit.rubText
import com.wolfpaw.consigliere.ui.screens.money.ExplainSheet
import com.wolfpaw.consigliere.ui.screens.money.monthTitle
import com.wolfpaw.consigliere.ui.screens.money.PayslipSheet

/**
 * История выплат (4.14): что и когда пришло за последние месяцы, и листок по нажатию.
 *
 * Числа берутся из одного [com.wolfpaw.consigliere.core.finance.FinanceSnapshot]: строки это
 * поступления снимка, поэтому суммы совпадают с календарём и лентой «Денег». Отпускные
 * показываются отдельной карточкой: у них своя дата, оплачиваемые дни и средний заработок (4.13).
 */
@Composable
fun PaymentsSheet(state: AppState, onClose: () -> Unit) {
    val profile = state.profile ?: return
    val snapshot = state.financeSnapshot ?: return
    var slip by remember { mutableStateOf<Pair<JobId, YearMonth>?>(null) }
    var selected by remember { mutableStateOf(snapshot.asOf.ym) }
    val model = paymentsSheetModel(snapshot, selected)
    var editing by remember { mutableStateOf<String?>(null) }
    var choose by remember { mutableStateOf(false) }
    var travel by remember { mutableStateOf<JobId?>(null) }
    var editor by remember { mutableStateOf<Pair<JobId, PayEditor>?>(null) }
    val active = editor
    val currentJob = profile.jobs.firstOrNull { it.id == active?.first }
    if (currentJob != null && active != null) {
        PayrollEventSheet(state, currentJob, selected, active.second) { editor = null }
        return
    }
    val travelJob = profile.jobs.firstOrNull { it.id == travel }
    if (travelJob != null) {
        TravelSheet(state, travelJob, selected) { travel = null }
        return
    }
    val months = (model?.months.orEmpty().map { it.ym } + profile.payslipFacts.map { it.ym } +
        profile.jobs.flatMap { it.travel }.map { it.ym } +
        generateSequence(snapshot.asOf.ym) { it.next() }.take(13).toList()).distinct().sortedDescending()
    val shown = model?.months?.firstOrNull { it.ym == selected }
    val current = slip
    if (current != null) {
        PayslipSheet(state, current.first, current.second) { slip = null }
        return
    }
    val row = shown?.rows?.firstOrNull { it.ref == editing }
    if (row != null) {
        ExplainSheet("Уточнить выплату", { editing = null }) {
            KitTitle(row.title)
            FlowDetails(state, Flow(row.date, FlowKind.INCOME, row.title, row.amount, row.ref),
                onSlip = { id, ym -> slip = id to ym })
        }
        return
    }
    ExplainSheet("Зарплата", onClose) {
        KitCard {
            PayMonthPicker(selected, minOf(months.last(), profile.startDate.ym), months.first(),
                { selected = it
                    choose = false }, { choose = !choose })
            if (choose) {
                for (ym in months) {
                    KitRow(monthTitle(ym.m) + " " + ym.y,
                        value = if (profile.payslipFacts.any { it.ym == ym }) "Есть листок" else "Журнал",
                        modifier = Modifier.testTag("payments-month-" + ym.y + "-" + ym.m),
                        onClick = { selected = ym ; choose = false })
                }
            }
        }
        for (job in profile.jobs) {
            if (profile.jobs.size > 1) KitTitle(job.name)
            PayrollEvents(job, selected) { editor = job.id to it }
            val allowance = job.travel.singleOrNull { it.ym == selected }
            val extra = job.sheets.firstOrNull { it.ym == selected }?.taxableExtra
            KitRow("Суточные", Modifier.testTag("pay-travel"),
                value = when {
                    allowance != null -> rubAmount(allowance.total)
                    extra != null && extra.v > 0L -> "Сверх нормы " + rubAmount(extra)
                    else -> "Россия и зарубежье"
                }, onClick = { travel = job.id })
            val document = profile.payslipFacts.firstOrNull { it.ym == selected && it.job == job.id }
            if (document != null) {
                KitCard {
                    KitLabel("По листку за " + monthTitle(selected.m).lowercase())
                    KitTitle(rubAmount(document.gross))
                    KitLabel("Начислено до удержаний · НДФЛ " + rubAmount(document.ndfl))
                    KitRow("Поступления по листку", value = rubAmount(Kop(document.payments.sumOf { it.amount.v })))
                    KitButton("Проверить статьи", Modifier.testTag("open-pay-audit"), fullWidth = true) {
                        slip = document.job to selected
                    }
                }
            } else {
                if (snapshot.payslips.any { it.ym == selected && it.jobId == job.id.v }) KitCard {
                    KitLabel("Расчётный листок за этот месяц ещё не загружен.")
                    KitRow("Посмотреть начисления", value = "Прогноз", onClick = { slip = job.id to selected })
                }
            }
        }
        if (model == null) KitEmpty("Расчёт неполный. Проверьте данные профиля.")
        else if (shown != null) {
            KitTitle("Поступления в журнале")
            KitLabel("По дате зачисления. Здесь может быть зарплата за прошлый месяц. Выберите выплату, чтобы уточнить сумму.")
            for (r in shown.rows) {
                val pay = snapshot.salaryPayments.firstOrNull { it.ref == r.ref }
                val record = profile.facts.lastOrNull { it.ref == r.ref }
                val linked = profile.payslipFacts.any { sheet -> sheet.payments.any { it.ref == r.ref } }
                KitCard {
                    KitLabel(shortDateText(r.date) + " · " + r.title)
                    KitTitle(rubAmount(r.amount))
                    if (pay != null) {
                        val expected = pay.calculatedAmount
                        val fromClosing = profile.jobs.any { j -> j.id.v == pay.jobId &&
                            j.sheets.any { it.ym == pay.ym && it.closing == r.amount } } &&
                            pay.kind == com.wolfpaw.consigliere.core.finance.FinanceSalaryPaymentKind.SALARY
                        val source = when {
                            record != null -> "Введено вручную"
                            linked -> "По листку"
                            fromClosing -> "Остаток к выплате по листку"
                            r.amount != expected && profile.facts.any { it.offsetAdvance && it.ref == "advance:" + pay.jobId + ":" + pay.ym } -> "С зачётом аванса"
                            r.amount != expected -> "С учётом расчётов"
                            else -> "Прогноз"
                        }
                        KitLabel(source + " за " + monthTitle(pay.ym.m).lowercase() + " " + pay.ym.y)
                        if (!linked && pay.balanceFromPrior != null && record == null) {
                            KitLabel("По прошлому месяцу · долг на начало + начислено − удержано − уже выплачено.")
                        }
                        pay.leaveHistoryMonths?.let { months ->
                            KitLabel("Прогноз отпускных · табелей за год " + months + " из 12" +
                                if (months < 12) ". Пробелы оценены по окладу и графику." else "")
                        }
                        if (pay.usesPriorVacation) KitLabel("Налоговая база уточнена по полученным отпускным.")
                        if (pay.averageRegional.v > 0L) KitLabel(
                            "В среднем заработке учтена расчётная доля районного коэффициента и северной надбавки " +
                                rubAmount(pay.averageRegional) + ". По имеющимся табелям или условиям работы.")
                        if (pay.taxableRegionalToDate.v > 0L) KitLabel(
                            "Прогноз баз НДФЛ после выплаты с начала года · основная " +
                                rubAmount(pay.taxableMainToDate) + " · северная " + rubAmount(pay.taxableRegionalToDate))
                        if (pay.revisionNet.v != 0L) KitLabel("В расчёте · перерасчёт по табелю " + differenceText(pay.revisionNet))
                        if (pay.allowanceTax.v != 0L) KitLabel("В расчёте · НДФЛ с суточных " + differenceText(-pay.allowanceTax))
                        if (r.date != pay.calculatedDate) KitLabel("По графику " + shortDateText(pay.calculatedDate))
                        if (r.amount != expected) {
                            KitLabel("Формула " + rubAmount(expected) + " · разница " + differenceText(r.amount - expected))
                            if (record != null && record.differences.isNotEmpty()) {
                                val rest = residualPayment(expected, r.amount, record.differences)
                                KitLabel(if (rest.v == 0L) "Разница объяснена" else "Осталось объяснить " + differenceText(rest))
                            }
                        }
                        KitRow("Уточнить выплату", Modifier.testTag("payments-row-" + r.ref),
                            value = "По статьям", onClick = { editing = r.ref })
                    }
                }
            }
            KitLabel("Всего в журнале за месяц · " + rubAmount(shown.total))
        } else if (profile.payslipFacts.none { it.ym == selected }) KitEmpty("В этом месяце пока нет поступлений.")
        model?.vacations.orEmpty().filter { it.date.ym == selected }.forEach { v ->
            KitCard {
                KitTitle("Отпуск с " + shortDateText(v.start))
                KitLabel(v.days.toString() + " дн. × " + rubAmount(v.averageDaily) + " · начислено " + rubAmount(v.gross))
            }
        }
    }
}
