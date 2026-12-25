package com.wolfpaw.consigliere.ui.screens.data

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.ui.screens.money.dateText
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.finance.FinanceSnapshot
import com.wolfpaw.consigliere.core.model.Profile
import com.wolfpaw.consigliere.core.finance.financeSpendReport
import com.wolfpaw.consigliere.ui.kit.rubText
import com.wolfpaw.consigliere.ui.screens.money.monthTitle

/**
 * Годовой отчёт одной страницей HTML: его можно открыть в браузере и распечатать или сохранить в PDF.
 *
 * Числа те же, что на экране «Отчёт за год»: месяцы берутся из плана, категории из отчёта
 * «Записано расходов». HTML собирается здесь, без Android: это чистая строка, её держит тест.
 * Чужие названия категорий экранируются, чтобы угловая скобка в имени не сломала страницу.
 */
internal fun annualReportHtml(profile: Profile, snapshot: FinanceSnapshot, year: Int, asOf: Date): String {
    val months = snapshot.months.filter { it.ym.y == year }
    val html = StringBuilder()
    html.append("<!doctype html><html lang=\"ru\"><head><meta charset=\"utf-8\">")
    html.append("<title>Консильери, отчёт за ").append(year).append("</title>")
    html.append(
        "<style>body{font-family:'Noto Sans',Roboto,'Segoe UI',Arial,sans-serif;color:#111;margin:28px;line-height:1.45}" +
            "h1{font-size:22px;margin:0 0 6px}h2{font-size:17px;margin:22px 0 6px}" +
            "p{color:#444;margin:4px 0}table{border-collapse:collapse;width:100%;margin:8px 0}" +
            "th,td{border-bottom:1px solid #bbb;padding:6px 8px;text-align:left;font-size:14px}" +
            "th{background:#eee}td.n{text-align:right;white-space:nowrap}" +
            "tr.total td{font-weight:bold;border-top:2px solid #333}" +
            "footer{margin-top:26px;color:#666;font-size:12px}</style></head><body>",
    )
    html.append("<h1>Консильери. Отчёт за ").append(year).append(" год</h1>")
    html.append("<p>Старт: ").append(dateText(profile.startDate)).append("</p>")
    html.append("<p>Составлен ").append(dateText(asOf)).append(". Месяцы до этой даты это факт, после неё прогноз.</p>")

    if (snapshot.blocked) {
        html.append("<p>Расчёт недоступен: ").append(escape(blockedReason(snapshot))).append(".</p>")
        html.append("<p>За этот год плана нет.</p>")
    } else if (months.isEmpty()) {
        html.append("<p>За этот год плана нет.</p>")
    } else {
        html.append("<h2>Месяцы</h2><table><tr><th>Месяц</th><th>Вид</th><th>Начало</th><th>Доходы</th>")
        html.append("<th>Обязательства</th><th>Жизнь</th><th>Конец</th></tr>")
        // Итоги раздельные: сложить факт с планом значило бы выдать прогноз за уже случившееся,
        // а на экране отчёта и в выгрузке эти два итога стоят отдельно (`B-476`).
        var factStart = 0L
        var factIncome = 0L
        var factObligations = 0L
        var factLife = 0L
        var factEnd = 0L
        var planStart = 0L
        var planIncome = 0L
        var planObligations = 0L
        var planLife = 0L
        var planEnd = 0L
        months.forEach { m ->
            if (m.ym <= asOf.ym) {
                factStart += m.row.opening.v
                factIncome += m.row.income.v
                factObligations += m.row.payments.v
                factLife += m.row.cap.v
                factEnd += m.row.closing.v
            } else {
                planStart += m.row.opening.v
                planIncome += m.row.income.v
                planObligations += m.row.payments.v
                planLife += m.row.cap.v
                planEnd += m.row.closing.v
            }
            html.append("<tr><td>").append(cap(monthTitle(m.ym.m))).append(" ").append(m.ym.y).append("</td>")
            html.append("<td>").append(if (m.ym <= asOf.ym) "факт" else "план").append("</td>")
            html.append(moneyCell(m.row.opening)).append(moneyCell(m.row.income))
            html.append(moneyCell(m.row.payments)).append(moneyCell(m.row.cap)).append(moneyCell(m.row.closing))
            html.append("</tr>")
        }
        html.append("<tr class=\"total\"><td>Итого факт</td>")
        html.append(moneyCell(Kop(factStart))).append(moneyCell(Kop(factIncome)))
        html.append(moneyCell(Kop(factObligations))).append(moneyCell(Kop(factLife))).append(moneyCell(Kop(factEnd)))
        html.append("</tr>")
        html.append("<tr class=\"total\"><td>Итого план</td>")
        html.append(moneyCell(Kop(planStart))).append(moneyCell(Kop(planIncome)))
        html.append(moneyCell(Kop(planObligations))).append(moneyCell(Kop(planLife))).append(moneyCell(Kop(planEnd)))
        html.append("</tr></table>")
    }

    val categories = categoryTotals(profile, year, asOf)
    html.append("<h2>Записано расходов по категориям</h2>")
    if (categories.isEmpty()) {
        html.append("<p>Записей за год нет.</p>")
    } else {
        html.append("<table><tr><th>Категория</th><th>Записей</th><th>Сумма</th></tr>")
        categories.forEach { row ->
            html.append("<tr><td>").append(escape(row.name)).append("</td>")
            html.append("<td class=\"n\">").append(row.count).append("</td>")
            html.append(moneyCell(row.amount)).append("</tr>")
        }
        html.append("</table>")
    }
    html.append("<footer>Работает без интернета: данные лежат на телефоне.</footer>")
    html.append("</body></html>")
    return html.toString()
}

/** Строка итогов по категориям за год. */
internal data class HtmlCategory(val name: String, val amount: Kop, val count: Int)

/** Сложение месячных отчётов: сумма и число записей по каждой категории. */
internal fun categoryTotals(profile: Profile, year: Int, asOf: Date): List<HtmlCategory> {
    val sums = LinkedHashMap<String, Long>()
    val counts = LinkedHashMap<String, Int>()
    val names = LinkedHashMap<String, String>()
    (1..12).forEach { m ->
        val report = financeSpendReport(profile, com.wolfpaw.consigliere.core.YearMonth(year, m), asOf)
        report.rows.forEach { row ->
            sums[row.categoryId] = (sums[row.categoryId] ?: 0L) + row.amount.v
            counts[row.categoryId] = (counts[row.categoryId] ?: 0) + row.count
            names[row.categoryId] = row.name
        }
    }
    return sums.map { (id, sum) ->
        HtmlCategory(
            name = names[id]?.ifBlank { null } ?: "Без категории",
            amount = Kop(sum),
            count = counts[id] ?: 0,
        )
    }.filter { it.amount.v != 0L || it.count > 0 }.sortedByDescending { it.amount.v }
}

/** Угловая скобка и амперсанд в названии категории не должны ломать страницу. */
internal fun escape(text: String): String = text
    .replace("&", "&amp;")
    .replace("<", "&lt;")
    .replace(">", "&gt;")
    .replace("\"", "&quot;")

private fun moneyCell(k: Kop): String = "<td class=\"n\">" + rubText(k) + "\u00A0₽</td>"

private fun cap(text: String): String = text.replaceFirstChar { it.uppercase() }
