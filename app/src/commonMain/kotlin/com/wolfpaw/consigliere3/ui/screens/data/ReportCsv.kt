package com.wolfpaw.consigliere3.ui.screens.data

import com.wolfpaw.consigliere3.core.Kop
import com.wolfpaw.consigliere3.core.model.categoryNameFor
import com.wolfpaw.consigliere3.core.rubEquivalent
import com.wolfpaw.consigliere3.ui.AppState
import com.wolfpaw.consigliere3.ui.screens.money.monthTitle

/**
 * Выгрузка отчёта в CSV: месяц, доход, обязательства, крупные траты, жизнь, остаток, затем итог
 * и суммы по категориям. Разделитель точка с запятой, копейки через запятую: так файл открывается
 * в русском Excel без настроек. Записи человека идут отдельной таблицей, чтобы суммы отчёта
 * не смешивались с журналом.
 */
object ReportCsv {
    fun text(state: AppState, year: Int): String {
        val engine = state.engine ?: return ""
        val profile = state.profile ?: return ""
        val months = engine.plan.filter { it.ym.y == year }
        val out = StringBuilder()
        out.append("Отчёт за ").append(year).append('\n')
        out.append("Месяц;Доход;Обязательства;Крупные;Жизнь;Остаток\n")
        var income = 0L
        var obligations = 0L
        var big = 0L
        var life = 0L
        months.forEach { m ->
            val monthBig = bigOf(engine, m.ym)
            income += m.incomeSum.v
            obligations += m.obligationSum.v
            big += monthBig
            life += m.level.v
            out.append(monthTitle(m.ym.m)).append(';')
                .append(money(Kop(m.incomeSum.v))).append(';')
                .append(money(Kop(m.obligationSum.v))).append(';')
                .append(money(Kop(monthBig))).append(';')
                .append(money(Kop(m.level.v))).append(';')
                .append(money(Kop(m.moneyEnd.v))).append('\n')
        }
        out.append("Итого;").append(money(Kop(income))).append(';')
            .append(money(Kop(obligations))).append(';')
            .append(money(Kop(big))).append(';')
            .append(money(Kop(life))).append(';').append('\n')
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
