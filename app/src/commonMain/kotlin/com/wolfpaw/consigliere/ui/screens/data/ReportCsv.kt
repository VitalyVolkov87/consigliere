package com.wolfpaw.consigliere.ui.screens.data

import com.wolfpaw.consigliere.core.Kop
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
        val engine = state.engine ?: return ""
        val profile = state.profile ?: return ""
        val months = engine.plan.filter { it.ym.y == year }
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
            val monthBig = bigOf(engine, m.ym)
            // Вид месяца тот же, что на экране: до сегодняшнего дня записанное, после прогноз.
            val fact = m.ym <= state.asOf.ym
            if (fact) {
                factIncome += m.incomeSum.v
                factObligations += m.obligationSum.v
                factBig += monthBig
                factLife += m.level.v
            } else {
                planIncome += m.incomeSum.v
                planObligations += m.obligationSum.v
                planBig += monthBig
                planLife += m.level.v
            }
            out.append(monthTitle(m.ym.m)).append(';')
                .append(if (fact) "факт" else "план").append(';')
                .append(money(Kop(m.incomeSum.v))).append(';')
                .append(money(Kop(m.obligationSum.v))).append(';')
                .append(money(Kop(monthBig))).append(';')
                .append(money(Kop(m.level.v))).append(';')
                .append(money(Kop(m.moneyEnd.v))).append('\n')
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

    /** Копейки в виде `1234,50`: без разрядов и без знака рубля, чтобы Excel понял число. */
    fun money(k: Kop): String {
        val sign = if (k.v < 0) "-" else ""
        val abs = kotlin.math.abs(k.v)
        return sign + (abs / 100) + "," + (abs % 100).toString().padStart(2, '0')
    }
}
