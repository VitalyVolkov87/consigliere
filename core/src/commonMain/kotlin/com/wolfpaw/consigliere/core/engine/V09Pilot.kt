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
    val month = asOf.ym
    val allMonths = plan
    if (allMonths.isEmpty()) return null
    val firstDay = allMonths.first().ym.first
    if (allMonths.last().ym < month.plusMonths(23)) return null
    // Срезы в окне календаря; более ранние не входят: движений для них всё равно нет.
    val observed = profile.observations.filter { it.date >= firstDay && it.date <= asOf }
    if (observed.isEmpty()) return null
    val checkpoints = observed.sortedWith(observationOrder).groupBy { it.date }.toSortedMap().entries
        .mapIndexed { index, entry ->
            val latest = LinkedHashMap<String, Observation>()
            for (o in entry.value) latest[o.account.v] = o
            V09Checkpoint(
                date = entry.key,
                order = index.toLong(),
                lines = latest.keys.sorted().map { key ->
                    val o = latest.getValue(key)
                    V09Line(o.account.v, o.balance, o.debt)
                },
            )
        }
    val moves = ArrayList<V09Move>()
    for (m in allMonths) {
        for (i in m.income) moves += V09Move(i.date, i.amount, i.ref)
        for (o in m.obligations) moves += V09Move(o.date, Kop(-o.amount.v), o.ref)
    }
    val checks = V09Ledger.reconcile(moves, checkpoints)
    val opening = V09Ledger.moneyAtStartOf(moves, checkpoints, month.first)?.own ?: return null
    val inMonth = checks.filter { it.date.y == month.y && it.date.m == month.m }
    val spentThisMonth = V09Ledger.spentByChecks(inMonth)
    val incomeThisMonth = V09Ledger.incomeByChecks(inMonth)
    val buy = moves.filter { it.date.y == month.y && it.date.m == month.m && it.ref.startsWith("oneoff:") }
        .sumOf { -it.amount.v }
    val rows = V09Balance.walk(moves, month, opening, Kop(buy), spentThisMonth)
    return V09Pilot(
        month = month,
        checks = checks,
        spentThisMonth = spentThisMonth,
        incomeThisMonth = incomeThisMonth,
        buyThisMonth = Kop(buy),
        opening = opening,
        rows = rows,
    )
}
