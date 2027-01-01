package com.wolfpaw.consigliere.ui.screens.money

import androidx.compose.runtime.*
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.finance.*
import com.wolfpaw.consigliere.ui.kit.*

@Composable
internal fun AccountCalendarSheet(
    plan: FinanceDispatchPlan, tips: List<FinanceIncomeTopUp>, names: Map<String, String>,
    own: Kop?, complete: Boolean, debts: List<PayoffDebt>, close: () -> Unit,
) {
    val rows = remember(plan, tips, own, complete) { accountCalendar(plan, tips, own, complete) }
    var selected by remember(plan) { mutableStateOf(rows.firstOrNull()?.account?.id) }
    ExplainSheet("Календарь по счетам", close) {
        KitLabel("До " + dayMonth(plan.horizon) + " " + plan.horizon.y +
            " · свои рубли без накоплений и кредитного лимита. Нажмите на счёт для подробностей.")
        if (!complete) KitLabel("Есть платежи без источника или без привязки к счёту. Сумма снятия скрыта.", color = Kit.Warn)
        if (debts.isNotEmpty()) PayoffPanel(plan, rows, debts, names, own, complete)
        for (row in rows) {
            val a = row.account
            val key = a.id.value
            val name = names[key] ?: "Счёт"
            val gap = row.firstGap
            val free = row.removable
            KitCard {
                MoneyRow(name, rubAmount(a.opening), "calendar-" + key,
                    caption = if (free == null) "Открыть расчёт" else "Можно снять до " + rubAmount(free),
                    onClick = { selected = if (selected == a.id) null else a.id })
                if (gap != null) {
                    KitLabel(dayMonth(gap.date) + " · до защищённого остатка может не хватить " +
                        rubAmount(gap.amount), color = Kit.Warn)
                }
                if (selected == a.id) {
                    MoneyRow("Минимум по плану", rubAmount(row.floor), "floor-" + key)
                    MoneyRow("Защищённый остаток", rubAmount(a.reserve), "reserve-" + key)
                    if (row.earmarked.v > 0) MoneyRow("На переводы другим счетам", rubAmount(row.earmarked), "out-" + key)
                    if (own != null) MoneyRow("Общий лимит своих денег на сегодня", rubAmount(own), "own-" + key)
                    KitLabel("Из минимума вычитаем защиту и предложенные переводы. Снятие ограничено общим доступным бюджетом. Лимиты счетов не складываются.")
                    for (tip in tips.filter { it.recipient.v == key && it.shortageDate <= plan.horizon }) {
                        val label = if (tip.unfunded) "Нет источника" else
                            "Перевести " + dayMonth(tip.incomeDate) + " со счёта «" + tip.sourceName + "»"
                        MoneyRow(label, rubAmount(tip.amount), "tip-" + tip.incomeRef + key,
                            caption = "К " + dayMonth(tip.shortageDate) + " · " +
                                tip.payments.joinToString { it.title + " " + rubAmount(it.amount) },
                            valueColor = if (tip.unfunded) Kit.Warn else Kit.Text)
                    }
                    if (gap != null) {
                        KitLabel("Проверьте поступления и перенесите необязательные покупки за " +
                            dayMonth(gap.date) + ". Если доход и платёж в один день, проверьте их порядок.")
                    }
                    KitLabel("Остатки на конец дня без предложенных переводов. По умолчанию для минимума считаем списания первыми.")
                    if (row.days.isEmpty()) KitLabel("Движений в этот период нет.")
                    for (day in row.days) {
                        val detail = buildList {
                            if (day.incoming.v > 0) add("Приход " + rubAmount(day.incoming))
                            if (day.outgoing.v > 0) add("Расход " + rubAmount(day.outgoing))
                            if (day.low < day.closing) add("Минимум " + rubAmount(day.low))
                        }
                        MoneyRow(dayMonth(day.date), rubAmount(day.closing), "day-" + key + day.date,
                            caption = detail.joinToString(" · "), valueColor = if (day.low < a.reserve) Kit.Warn else Kit.Text)
                    }
                }
            }
        }
    }
}

@Composable
private fun PayoffPanel(plan: FinanceDispatchPlan, rows: List<AccountCalendar>, debts: List<PayoffDebt>,
    names: Map<String, String>, own: Kop?, complete: Boolean) {
    var open by remember { mutableStateOf(false) }
    var percent by remember { mutableStateOf(50) }
    KitCard {
        KitQuietButton(if (open) "Свернуть стратегию" else "Погашение кредиток") { open = !open }
        if (!open) return@KitCard
        KitLabel("До " + dayMonth(plan.horizon) + ". Сначала обязательные платежи, затем льгота по срокам, затем долг по убыванию ставки.")
        for (card in debts) {
            MoneyRow(card.name, rubAmount(card.debt), "debt-" + card.id.v,
                caption = "Ставка " + (card.rateBp / 100) + "," + (card.rateBp % 100).toString().padStart(2, '0') + "%")
            card.minimum?.let {
                MoneyRow("Минимум к " + dayMonth(it.date), rubAmount(it.requested), "min-" + card.id.v,
                    caption = "Зачтено " + rubAmount(it.credited) + " · в плане " + rubAmount(it.planned) +
                        " · осталось " + rubAmount(it.left))
            }
            for (g in card.grace.filter { it.date <= plan.horizon }) {
                MoneyRow("Льгота до " + dayMonth(g.date), rubAmount(g.amount), "grace-" + card.id.v + g.date)
            }
        }
        val cap = (own?.v ?: 0L).coerceAtLeast(0L)
        val budget = Kop(cap / 100 * percent + cap % 100 * percent / 100)
        KitLabel("Сколько из доступных сегодня своих денег выделить сверх плана")
        for (part in listOf(25, 50, 100)) {
            KitQuietButton(if (percent == part) "Выбрано $part%" else "$part%") { percent = part }
        }
        val guide = remember(plan, rows, debts, budget, complete) {
            payoffGuide(plan, rows, debts, budget, complete && own != null)
        }
        MoneyRow("Распределено из " + rubAmount(budget), rubAmount(Kop(guide.steps.sumOf { it.amount.v })), "payoff-total")
        for (warning in guide.warnings) KitLabel(warning, color = Kit.Warn)
        for ((i, step) in guide.steps.withIndex()) {
            val why = step.graceUntil?.let { "Льгота до " + dayMonth(it) } ?: "По ставке"
            val source = names[step.source.value] ?: "Счёт"
            MoneyRow(dayMonth(step.date) + " · " + step.card.name, rubAmount(step.amount), "extra-" + i,
                caption = source + " → " + step.card.name + " · " + why +
                    if (step.date > plan.asOf) " · после поступления" else "")
        }
        if (guide.steps.isEmpty() && guide.warnings.isEmpty()) KitLabel("Дополнительных платежей в пределах выбранной суммы нет.")
        KitLabel("Это расчёт по плану. Сверьте льготу и порядок зачёта с банком. После внесения платежа обновите план. Переводы автоматически не создаются.")
    }
}
