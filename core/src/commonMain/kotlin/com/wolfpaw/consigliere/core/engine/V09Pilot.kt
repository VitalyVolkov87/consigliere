package com.wolfpaw.consigliere.core.engine

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.debt.plusMonths
import com.wolfpaw.consigliere.core.model.Observation
import com.wolfpaw.consigliere.core.model.observationOrder
import com.wolfpaw.consigliere.core.v09.V09Balance
import com.wolfpaw.consigliere.core.v09.V09CheckRow
import com.wolfpaw.consigliere.core.v09.V09Checkpoint
import com.wolfpaw.consigliere.core.v09.V09Ledger
import com.wolfpaw.consigliere.core.v09.V09Line
import com.wolfpaw.consigliere.core.v09.V09MonthRow
import com.wolfpaw.consigliere.core.v09.V09Move

/**
 * Опытный расчёт 0.9 по календарю текущего плана и срезам профиля (ТЗ 2.0, волна 378).
 *
 * Это переходный мост: старый Engine отдаёт только развёрнутый календарь доходов и обязательств
 * (как в контрольном наборе ТЗ, раздел 12.4), а предел, доли частей, сверка и нужда счёта
 * считаются правилами 0.9. Генераторы зарплаты, договоров и целей, а также экраны «Денег»
 * и «Плана» пока остаются старыми: их перевод это следующая волна.
 *
 * Расход без категории относится к месяцу среза, который его обнаружил (ТЗ 5, 4.2). Поэтому в
 * бюджет месяца входят только отрицательные разницы срезов этого месяца; разницы прошлых месяцев
 * уже сидят в фактическом остатке на начало. [checks] содержит все разницы, попавшие в календарь.
 */
data class V09Pilot(
    val month: YearMonth,
    val checks: List<V09CheckRow>,
    val spentThisMonth: Kop,
    val incomeThisMonth: Kop,
    val buyThisMonth: Kop,
    val opening: Kop,
    val rows: List<V09MonthRow>,
) {
    val current: V09MonthRow get() = rows.first()
    val spentAll: Kop get() = V09Ledger.spentByChecks(checks)
    val incomeAll: Kop get() = V09Ledger.incomeByChecks(checks)
}

/**
 * Собрать опытный расчёт на дату [asOf]. null значит: календарь плана не покрывает окно
 * выравнивания (24 месяца от текущего) или до текущего месяца нет ни одного среза.
 * Функция ничего не пишет в профиль и не зависит от состояния экранов.
 */
fun Engine.v09Pilot(asOf: Date = this.asOf): V09Pilot? {
    val book = v09Book(asOf) ?: return null
    val month = asOf.ym
    val inMonth = book.checks.filter { it.date.y == month.y && it.date.m == month.m }
    return V09Pilot(
        month = month,
        checks = book.checks,
        spentThisMonth = V09Ledger.spentByChecks(inMonth),
        incomeThisMonth = V09Ledger.incomeByChecks(inMonth),
        buyThisMonth = book.buysByMonth[month] ?: Kop(0),
        opening = book.opening,
        rows = book.rows,
    )
}
