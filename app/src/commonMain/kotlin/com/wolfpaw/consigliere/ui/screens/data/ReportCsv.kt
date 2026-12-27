package com.wolfpaw.consigliere.ui.screens.data

import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.finance.FinanceMonth
import com.wolfpaw.consigliere.core.finance.FinanceSnapshot
import com.wolfpaw.consigliere.core.imports.csvMoney
import com.wolfpaw.consigliere.core.model.categoryNameFor
import com.wolfpaw.consigliere.core.rubEquivalent
import com.wolfpaw.consigliere.ui.AppState
import com.wolfpaw.consigliere.ui.screens.money.monthTitle

/** Остатки берём на границах, суммируются только обороты. */
internal data class AnnualTotals(
    val opening: Kop, val income: Kop, val payments: Kop, val big: Kop, val cap: Kop,
    val correction: Kop, val transfers: Kop, val borrowed: Kop, val cashForLife: Kop,
    val closing: Kop, val financed: Kop,
)

internal fun annualTotals(snapshot: FinanceSnapshot, months: List<FinanceMonth>): AnnualTotals {
    require(months.isNotEmpty())
    return AnnualTotals(
        opening = months.first().row.opening,
        income = Kop(months.sumOf { it.row.income.v }),
        payments = Kop(months.sumOf { it.row.payments.v }),
        big = Kop(months.sumOf { bigOf(snapshot, it.ym) }),
        cap = Kop(months.sumOf { it.row.cap.v }),
        correction = Kop(months.sumOf { it.row.correction.v }),
        transfers = Kop(months.sumOf { it.row.savingsTransfer.v }),
        borrowed = Kop(months.sumOf { it.row.borrowed.v }),
        cashForLife = Kop(months.sumOf { it.row.cashForLife.v }),
        closing = months.last().row.closing,
        financed = Kop(months.sumOf { it.row.financed.v }),
    )
}

internal fun reportPeriod(month: YearMonth, current: YearMonth): String = when {
    month == current -> "текущий"
    month < current -> "прошлый"
    else -> "план"
}

/** Первые семь полей сохраняют порядок прежней выгрузки. Справочные суммы не суммировать дважды. */
object ReportCsv {
    fun text(state: AppState, year: Int): String {
        val snapshot = state.financePlanSnapshot ?: return ""
        val profile = state.profile ?: return ""
        if (snapshot.blocked) return ""
        val months = snapshot.months.filter { it.ym.y == year }
        val out = StringBuilder()
        out.append("Отчёт за ").append(year).append('\n')
        out.append("Месяц;Вид;Доход;Обязательства;Крупные (справочно);Лимит на жизнь;Остаток;Начало;")
        out.append("Сверка;Из накоплений (+) или в накопления (-);Получено в долг;На жизнь со счетов;На жизнь в долг\n")
        fun line(name: String, kind: String, t: AnnualTotals) {
            out.append(name).append(';').append(kind)
            listOf(t.income, t.payments, t.big, t.cap, t.closing, t.opening, t.correction, t.transfers,
                t.borrowed, t.cashForLife, t.financed).forEach { out.append(';').append(money(it)) }
            out.append('\n')
        }
        for (m in months) {
            line(monthTitle(m.ym.m), reportPeriod(m.ym, state.asOf.ym), annualTotals(snapshot, listOf(m)))
        }
        for ((period, group) in months.groupBy { reportPeriod(it.ym, state.asOf.ym) }) {
            line("Итого " + period, period, annualTotals(snapshot, group))
        }
        val ops = profile.ops.filter { it.date.y == year && it.date <= state.asOf && it.kind.name == "SPEND" }
        // Запись в чужой валюте входит в отчёт рублёвым эквивалентом по снимку курса, а не по сегодняшнему.
        if (ops.isNotEmpty()) {
            out.append('\n').append("Категория;Сумма\n")
            ops.groupBy { categoryNameFor(profile, it).ifBlank { "Без категории" } }
                .mapValues { (_, list) -> Kop(list.sumOf { -it.rubEquivalent(profile.accounts).v }) }
                .toList()
                .sortedByDescending { it.second.v }
                .forEach { (name, sum) -> out.append(name).append(';').append(money(sum)).append('\n') }
        }
        return out.toString()
    }

    /** Копейки в виде `1234,50`: общий форматтер выгрузки и отчёта. */
    fun money(k: Kop): String = csvMoney(k)
}
