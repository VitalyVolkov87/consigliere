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
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.model.JobId
import com.wolfpaw.consigliere.core.model.PayslipFact
import com.wolfpaw.consigliere.core.payroll.Payslip
import com.wolfpaw.consigliere.ui.AppState
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitCard
import com.wolfpaw.consigliere.ui.kit.KitLabel
import com.wolfpaw.consigliere.ui.kit.KitTitle
import com.wolfpaw.consigliere.ui.kit.rubText

/**
 * Расчётный листок (2.21): из чего сложилась зарплата месяца.
 *
 * Числа берутся из того же бухгалтерского расчёта, что и план: оклад по отработанным дням, премии,
 * районный и северный, НДФЛ, аванс и вторая выплата. Своей арифметики на экране нет.
 */
@Composable
fun PayslipSheet(state: AppState, jobId: JobId, ym: YearMonth, onClose: () -> Unit) {
    val slip = state.engine?.payslip(jobId, ym)
    val fact = state.engine?.payslipFact(jobId, ym)
    val job = state.profile?.jobs?.firstOrNull { it.id == jobId }
    ExplainSheet("Листок за " + monthTitle(ym.m) + " " + ym.y, onClose) {
        // Если за месяц есть факт расчётного листка, показываем строки документа: командировки,
        // доплаты и годовая премия в общую формулу оклада не входят (B-680).
        if (fact != null) {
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
            Row2("Оклад по дням", rub(slip.base), "payslip-base")
            slip.bonusLines.forEachIndexed { i, line ->
                Row2("Премия: " + line.bonus.name, rub(line.amount), "payslip-bonus-" + i)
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
            // Вахтовая надбавка НДФЛ не облагается и в начисленное не входит, поэтому прибавляется здесь.
            Row2("На руки", rub(com.wolfpaw.consigliere.core.Kop(slip.gross.v - slip.ndfl.v + slip.watch.v)), "payslip-net", strong = true)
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
            if (slip.watch.v > 0L) Row2("Вахтовая надбавка", rub(slip.watch), "payslip-watch")
        }
        if (state.profile?.withholdings?.isNotEmpty() == true) {
            KitCard {
                KitTitle("Удержания")
                KitLabel("Удержания из выплат идут отдельными строками в плане: столько получите уже без них.")
            }
        }
        Text(
            "Числа совпадают с лентой месяца: это один и тот же расчёт.",
            Modifier.fillMaxWidth().padding(top = 4.dp),
            color = Kit.Muted,
            fontSize = KitType.Small.sp,
        )
    }
}

/** Листок, перенесённый из документа: все строки начислений, НДФЛ и выплаты как в оригинале. */
@Composable
private fun PayslipFactBody(jobName: String, fact: PayslipFact) {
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
        Row2("На руки", rub(com.wolfpaw.consigliere.core.Kop(fact.gross.v - fact.ndfl.v)), "payslip-net", strong = true)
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
