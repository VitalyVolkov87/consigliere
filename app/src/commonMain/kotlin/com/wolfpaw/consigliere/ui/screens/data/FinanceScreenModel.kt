package com.wolfpaw.consigliere.ui.screens.data

import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.finance.FinanceCheckRow
import com.wolfpaw.consigliere.core.finance.FinanceLedger
import com.wolfpaw.consigliere.core.finance.FinanceSnapshot

/** Строка цепочки месяцев на экране расчёта: лимит месяца и его конец. */
data class FinanceChainRow(val ym: YearMonth, val cap: Kop, val closing: Kop)

/**
 * Готовые числа экрана «Расчёт месяца». Всё берётся из одного [FinanceSnapshot]: экран не
 * пересчитывает деньги и не читает старый расчёт.
 */
data class FinanceScreenModel(
    val month: YearMonth,
    val opening: Kop,
    val cap: Kop,
    val used: Kop,
    val spentByChecks: Kop,
    val purchases: Kop,
    val left: Kop,
    val over: Kop,
    val closing: Kop,
    val nextCap: Kop?,
    val checks: List<FinanceCheckRow>,
    val chain: List<FinanceChainRow>,
) {
    /** Траты без плановых покупок: ручные операции, карты и минусы сверок. */
    val spentOther: Kop get() = Kop(maxOf(0L, used.v - purchases.v))
}

/**
 * Собрать экран из снимка. null значит, что снимок заблокирован или в нём нет месяцев: тогда
 * экран показывает причину, а не нули и не старые числа.
 */
fun financeScreenModel(snapshot: FinanceSnapshot): FinanceScreenModel? {
    if (snapshot.blocked) return null
    val month = snapshot.months.firstOrNull() ?: return null
    val row = month.row
    val inMonth = snapshot.checks.filter { it.date.ym == row.ym }
    return FinanceScreenModel(
        month = row.ym,
        opening = row.opening,
        cap = row.cap,
        used = row.used,
        spentByChecks = FinanceLedger.spentByChecks(inMonth),
        purchases = Kop(month.plannedSpends.sumOf { it.amount.v }),
        left = row.left,
        over = row.over,
        closing = row.closing,
        nextCap = snapshot.months.getOrNull(1)?.row?.cap,
        checks = snapshot.checks,
        chain = snapshot.months.map { FinanceChainRow(it.ym, it.row.cap, it.row.closing) },
    )
}
