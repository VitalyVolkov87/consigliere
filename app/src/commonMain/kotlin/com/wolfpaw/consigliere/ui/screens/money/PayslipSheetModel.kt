package com.wolfpaw.consigliere.ui.screens.money

import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.finance.FinancePayslip
import com.wolfpaw.consigliere.core.finance.FinancePayslipFact
import com.wolfpaw.consigliere.core.finance.FinanceSnapshot
import com.wolfpaw.consigliere.core.model.JobId

/**
 * Факт расчётного листка за месяц из снимка: строки документа, НДФЛ и выплаты.
 * Снимок уже проверил дубли и границы, экран второй раз профиль не разбирает.
 */
internal fun payslipFactOf(snapshot: FinanceSnapshot?, jobId: JobId, ym: YearMonth): FinancePayslipFact? =
    snapshot?.payslipFacts?.firstOrNull { it.jobId == jobId.v && it.ym == ym }

/**
 * Расчётный листок работы за месяц начисления из того же снимка, что и выплаты календаря.
 * Строки начислений, дни, НДФЛ и выплаты уже посчитаны ядром; экран второй раз не считает.
 * У заблокированного снимка и для чужого месяца листка нет (null), а не нули.
 */
internal fun payslipOf(snapshot: FinanceSnapshot?, jobId: JobId, ym: YearMonth): FinancePayslip? =
    snapshot?.payslips?.firstOrNull { it.jobId == jobId.v && it.ym == ym }
