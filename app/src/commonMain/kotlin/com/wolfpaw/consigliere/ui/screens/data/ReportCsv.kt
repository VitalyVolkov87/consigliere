package com.wolfpaw.consigliere.ui.screens.data

import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.imports.csvMoney
import com.wolfpaw.consigliere.core.model.categoryNameFor
import com.wolfpaw.consigliere.core.rubEquivalent
import com.wolfpaw.consigliere.ui.AppState
import com.wolfpaw.consigliere.ui.screens.money.monthTitle

/**
 * Выгрузка отчёта в CSV: месяц, вид (факт или план), доход, обязательства, крупные траты, жизнь,
 * остаток, затем итоги по факту и плану и суммы по категориям. Разделитель точка с запятой,
 * копейки через запятую: так файл открывается в русском Excel без настроек. Записи человека
 * идут отдельной таблицей, чтобы суммы отчёта не смешивались с журналом.
 */
object ReportCsv {
    fun text(state: AppState, year: Int): String {
        val snapshot = state.financePlanSnapshot ?: return ""
        val profile = state.profile ?: return ""
        if (snapshot.blocked) return ""
        val months = snapshot.months.filter { it.ym.y == year }
        val out = StringBuilder()
        out.append("Отчёт за ").append(year).append('\n')
        out.append("Месяц;Вид;Доход;Обязательства;Крупные;Жизнь;Остаток\n")
        var factIncome = 0L
        var factObligations = 0L
        var factBig = 0L
        var factLife = 0L
        var planIncome = 0L
        var planObligations = 0L
        var planBig = 0L
        var planLife = 0L
        months.forEach { m ->
            val monthBig = bigOf(snapshot, m.ym)
            // Вид месяца тот же, что на экране: до сегодняшнего дня записанное, после прогноз.
            val fact = m.ym <= state.asOf.ym
            if (fact) {
                factIncome += m.row.income.v
                factObligations += m.row.payments.v
                factBig += monthBig
                factLife += m.row.cap.v
            } else {
                planIncome += m.row.income.v
                planObligations += m.row.payments.v
                planBig += monthBig
                planLife += m.row.cap.v
            }
            out.append(monthTitle(m.ym.m)).append(';')
                .append(if (fact) "факт" else "план").append(';')
                .append(money(m.row.income)).append(';')
                .append(money(m.row.payments)).append(';')
                .append(money(Kop(monthBig))).append(';')
                .append(money(m.row.cap)).append(';')
                .append(money(m.row.closing)).append('\n')
        }
        out.append("Итого факт;факт;").append(money(Kop(factIncome))).append(';')
            .append(money(Kop(factObligations))).append(';')
            .append(money(Kop(factBig))).append(';')
            .append(money(Kop(factLife))).append(';').append('\n')
        out.append("Итого план;план;").append(money(Kop(planIncome))).append(';')
            .append(money(Kop(planObligations))).append(';')
            .append(money(Kop(planBig))).append(';')
            .append(money(Kop(planLife))).append(';').append('\n')
        val ops = profile.ops.filter { it.date.y == year && it.kind.name == "SPEND" }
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
