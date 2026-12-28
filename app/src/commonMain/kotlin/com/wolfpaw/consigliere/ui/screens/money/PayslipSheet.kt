package com.wolfpaw.consigliere.ui.screens.money

import com.wolfpaw.consigliere.ui.kit.KitType
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.finance.wageCalculation
import com.wolfpaw.consigliere.core.finance.wageTaxes
import androidx.compose.runtime.remember
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.finance.FinancePayslipFact
import com.wolfpaw.consigliere.core.model.JobId
import com.wolfpaw.consigliere.ui.AppState
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitCard
import com.wolfpaw.consigliere.ui.kit.KitLabel
import com.wolfpaw.consigliere.ui.kit.KitTitle
import com.wolfpaw.consigliere.ui.kit.rubText

/**
 * Расчётный листок (2.21): из чего сложилась зарплата месяца.
 *
 * Числа берутся из того же снимка, что и выплаты календаря: оклад по отработанным дням, премии,
 * районный и северный, НДФЛ, аванс и вторая выплата уже посчитаны ядром. Своей арифметики на
 * экране нет, старый Engine не вызывается.
 */
@Composable
fun PayslipSheet(state: AppState, jobId: JobId, ym: YearMonth, onClose: () -> Unit) {
    val slip = payslipOf(state.financeSnapshot, jobId, ym)
    val fact = payslipFactOf(state.financeSnapshot, jobId, ym)
    val job = state.profile?.jobs?.firstOrNull { it.id == jobId }
    ExplainSheet("Листок за " + monthTitle(ym.m) + " " + ym.y, onClose) {
        // Если за месяц есть факт расчётного листка, показываем строки документа: командировки,
        // доплаты и годовая премия в общую формулу оклада не входят (B-680).
        if (fact != null) {
            val sheet = job?.sheets?.singleOrNull { it.ym == ym }
            val profile = state.profile
            if (sheet != null && job != null && profile != null) {
                val calc = remember(profile, sheet) { profile.wageCalculation(job, sheet) }
                val tax = remember(profile, sheet) { profile.wageTaxes(job)[ym] }
                val cash = Kop(fact.payments.sumOf { it.amount.v })
                KitCard {
                    KitLabel("Начислено за месяц")
                    KitTitle(rub(calc.gross))
                    KitLabel("Листок " + rub(fact.gross) + " · " + differenceText(fact.gross - calc.gross))
                    if (tax != null) Row2("НДФЛ с начала года · за этот месяц", "Расчёт " + rub(tax) +
                        " · в листке " + rub(fact.ndfl) + " · " + differenceText(fact.ndfl - tax), "pay-tax")
                    if (sheet.taxableExtra.v > 0) KitLabel("Суточные сверх нормы " +
                        rub(sheet.taxableExtra) + " увеличивают налоговую базу без повторной выплаты.")
                }
                KitCard {
                    KitTitle("Сколько поступило")
                    Row2("Долг на начало", rub(sheet.opening), "pay-opening")
                    Row2("Начислено за вычетом НДФЛ из листка", rub(calc.gross - fact.ndfl), "pay-earned")
                    Row2("Долг на конец", rub(sheet.closing), "pay-closing")
                    KitLabel("Долг работодателя прибавляем на начало и вычитаем на конец. Минус означает долг сотрудника.")
                    Row2("Поступления по балансу", rub(calc.transferTotal(fact.ndfl)), "pay-balance", true)
                    KitLabel("Выплаты по листку " + rub(cash) + " · " + differenceText(cash - calc.transferTotal(fact.ndfl)))
                }
                KitTitle("Проверка каждой выплаты")
                KitLabel("Сравниваем с расчётом по табелю до учёта фактических переводов и ручных поправок.")
                val payroll = state.financeSnapshot?.salaryPayments.orEmpty().associateBy { it.ref }
                val document = profile.payslipFacts.singleOrNull { it.ym == ym && it.job == jobId }
                document?.payments?.sortedBy { it.date }?.forEachIndexed { index, payment ->
                    val model = payment.ref?.let { payroll[it] }
                    KitCard {
                        KitTitle(payment.title)
                        Row2("В листке · " + payDayText(payment.date), rub(payment.amount), "pay-deposit-$index")
                        if (model == null) {
                            KitLabel("Нет отдельного расчёта этой выплаты")
                        } else {
                            Row2("Расчёт · " + payDayText(model.calculatedDate), rub(model.calculatedAmount), "pay-formula-$index")
                            val diff = payment.amount - model.calculatedAmount
                            val comment = when {
                                diff.v > 0L -> "Выплатили больше на " + rub(diff)
                                diff.v < 0L -> "Выплатили меньше на " + rub(-diff)
                                model.calculatedDate != payment.date -> "Сумма совпала, дата отличается"
                                else -> "Сумма и дата совпали"
                            }
                            KitLabel(comment, color = if (diff.v != 0L) Kit.Warn else Kit.Muted)
                        }
                    }
                }
                KitTitle("Статьи начислений")
                KitLabel("Средние дневные ставки восстановлены по суммам и дням листка. Для независимой проверки средних нужна история работодателя.")
                calc.lines.forEachIndexed { index, l ->
                    val original = fact.lines.getOrNull(index)
                    KitCard {
                        KitTitle(l.title + if (l.input.period != ym) " · " + monthTitle(l.input.period.m) else "")
                        KitLabel(l.basis)
                        Row2("По формуле", rub(l.amount), "pay-line-$index", true)
                        if (original != null) KitLabel("Листок " + rub(original.amount) + " · " + differenceText(original.amount - l.amount))
                    }
                }
                return@ExplainSheet
            }
            if (slip != null) {
                val rows = compareAccruals(slip, fact)
                if (rows.isNotEmpty()) KitCard {
                    KitTitle("Сверка начислений")
                    KitLabel("Сопоставлены одноимённые статьи. Суммы в листке показаны до удержаний.")
                    for (row in rows) {
                        Row2(row.title + " · " + differenceText(row.difference),
                            "Расчёт " + rub(row.plan) + " · листок " + rub(row.actual), "pay-compare-" + row.title)
                    }
                    KitLabel("Отдельные выплаты и перерасчёты смотрите ниже. Они не входят в это сравнение.")
                }
            }
            PayslipFactBody(job?.name.orEmpty(), fact)
            return@ExplainSheet
        }
        if (slip == null || job == null) {
            KitLabel("Листка за этот месяц нет")
            return@ExplainSheet
        }
        KitCard {
            KitTitle(job.name)
            Row2("Рабочих дней по норме", slip.normDays.toString(), "payslip-norm")
            Row2("Отработано", slip.workedDays.toString(), "payslip-worked")
            if (slip.sickDays > 0) Row2("Из них больничных", slip.sickDays.toString(), "payslip-sick")
            if (slip.unpaidDays > 0) Row2("Без сохранения", slip.unpaidDays.toString(), "payslip-unpaid")
        }
        KitCard {
            KitTitle("Начислено")
            Row2("Оклад по расчёту", rub(slip.base), "payslip-base")
            slip.bonusLines.forEachIndexed { i, line ->
                Row2("Премия: " + line.title, rub(line.amount), "payslip-bonus-" + i)
            }
            if (slip.bonus.v > 0L && slip.bonusLines.isEmpty()) Row2("Премия", rub(slip.bonus), "payslip-bonus")
            if (slip.overtime.v > 0L) Row2("Сверхурочные", rub(slip.overtime), "payslip-overtime")
            if (slip.weekend.v > 0L) Row2("Работа в выходной", rub(slip.weekend), "payslip-weekend")
            Row2("Районный коэффициент", rub(slip.district), "payslip-district")
            Row2("Северная надбавка", rub(slip.north), "payslip-north")
            Row2("Всего начислено", rub(slip.gross), "payslip-gross", strong = true)
        }
        KitCard {
            KitTitle("Удержано")
            Row2("НДФЛ", rub(slip.ndfl), "payslip-ndfl")
            // НДФЛ листка уже равен сумме НДФЛ его выплат: на руки это начислено минус он.
            Row2("По начислению", rub(slip.net), "payslip-net", strong = true)
            if (slip.paid != slip.net) {
                Row2("Выплаты по журналу", rub(slip.paid), "payslip-paid", strong = true)
                Row2("Разница", rub(slip.paid - slip.net), "payslip-difference")
            }
        }
        KitCard {
            KitTitle("Как приходит")
            // Выплаты по порядку дат (слова владельца 05.12, `B-317`): 10.12 раньше 25.12.
            payslipPaysOf(slip).forEach { pay ->
                val salary = pay.kind == PayslipPayKind.SALARY
                Row2(
                    (if (salary) "Расчёт " else "Аванс ") + payDayText(pay.date),
                    rub(pay.amount),
                    if (salary) "payslip-salary" else "payslip-advance",
                )
            }
        }
        if (state.profile?.withholdings?.isNotEmpty() == true) {
            KitCard {
                KitTitle("Удержания")
                KitLabel("Удержания из выплат идут отдельными строками в плане: столько получите уже без них.")
            }
        }
        Text(
            "Начисления относятся к месяцу работы. Зачисления попадают в журнал по дате выплаты.",
            Modifier.fillMaxWidth().padding(top = 4.dp),
            color = Kit.Muted,
            fontSize = KitType.Small.sp,
        )
    }
}

/** Листок, перенесённый из документа: все строки начислений, НДФЛ и выплаты как в оригинале. */
@Composable
private fun PayslipFactBody(jobName: String, fact: FinancePayslipFact) {
    KitCard {
        if (jobName.isNotBlank()) KitTitle(jobName)
        KitLabel("Строки начислений, НДФЛ и выплаты перенесены из расчётного листка за этот месяц.")
    }
    KitCard {
        KitTitle("Начислено")
        fact.lines.forEachIndexed { i, line ->
            Row2(line.title, rub(line.amount), "payslip-fact-line-$i")
        }
        Row2("Всего начислено", rub(fact.gross), "payslip-gross", strong = true)
    }
    KitCard {
        KitTitle("Удержано")
        Row2("НДФЛ", rub(fact.ndfl), "payslip-ndfl")
        Row2("Начислено за вычетом НДФЛ", rub(fact.net), "payslip-net", strong = true)
    }
    if (fact.payments.isNotEmpty()) {
        KitCard {
            KitTitle("Выплачено по листку")
            fact.payments.forEachIndexed { i, pay ->
                Row2(payDayText(pay.date) + " · " + pay.title, rub(pay.amount), "payslip-fact-payment-$i")
            }
        }
    }
    Text(
        "Листок показан по факту. Будущие месяцы считаются по условиям работы и отпускам.",
        Modifier.fillMaxWidth().padding(top = 4.dp),
        color = Kit.Muted,
        fontSize = KitType.Small.sp,
    )
}

@Composable
private fun Row2(title: String, value: String, tag: String, strong: Boolean = false) {
    Column(Modifier.fillMaxWidth().testTag(tag), verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Text(title, color = Kit.Muted, fontSize = KitType.Small.sp)
        Text(value, color = Kit.Text, fontSize = if (strong) 17.sp else 15.sp)
    }
}

private fun rub(k: com.wolfpaw.consigliere.core.Kop): String = rubText(k) + "\u00A0₽"
