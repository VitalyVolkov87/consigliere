package com.wolfpaw.consigliere.ui.screens.money

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.model.PayDifference
import com.wolfpaw.consigliere.core.finance.*
import com.wolfpaw.consigliere.ui.kit.*
import com.wolfpaw.consigliere.ui.screens.data.ChoiceChips

internal data class PayComparison(val title: String, val plan: Kop, val actual: Kop) {
    val difference get() = actual - plan
}

internal fun compareAccruals(slip: FinancePayslip, fact: FinancePayslipFact): List<PayComparison> {
    if (slip.ym != fact.ym || slip.jobId != fact.jobId) return emptyList()
    val groups = fact.lines.groupBy { line ->
        val s = line.title.lowercase()
        when {
            "отпуск" in s || "командиров" in s || "преми" in s -> null
            "районн" in s && "коэф" in s -> "Районный коэффициент"
            "северн" in s -> "Северная надбавка"
            "праздничн" in s || "выходн" in s -> "Выходные и праздники"
            "сверхуроч" in s -> "Сверхурочные"
            "оклад" in s -> "Оклад"
            else -> null
        }
    }
    val plan = listOf("Оклад" to slip.base, "Выходные и праздники" to slip.weekend,
        "Сверхурочные" to slip.overtime, "Районный коэффициент" to slip.district, "Северная надбавка" to slip.north)
    return plan.mapNotNull { (name, amount) ->
        val rows = groups[name] ?: return@mapNotNull null
        PayComparison(name, amount, Kop(rows.sumOf { it.amount.v }))
    }
}

internal fun differenceText(value: Kop): String =
    if (value.v == 0L) "Совпадает" else (if (value.v > 0) "+" else "") + rubAmount(value)

internal fun residualPayment(expected: Kop, received: Kop, rows: List<PayDifference>): Kop =
    received - expected - Kop(rows.sumOf { it.delta.v })

@Composable
internal fun PayDifferenceEditor(
    pay: FinanceSalaryPayment, amount: Kop?, note: String, onNote: (String) -> Unit,
    rows: List<PayDifference>, onRows: (List<PayDifference>) -> Unit,
    finalPay: Kop?, offset: Boolean, onOffset: (Boolean) -> Unit,
    pending: String, onPending: (String) -> Unit,
) {
    val expected = pay.calculatedAmount
    val diff = amount?.minus(expected)
    val rest = amount?.let { residualPayment(expected, it, rows) }
    var expanded by remember(pay.ref) { mutableStateOf(rows.isNotEmpty()) }
    var category by remember(pay.ref) { mutableStateOf("Оклад") }
    val extra = pending
    var decrease by remember(pay.ref) { mutableStateOf(false) }
    KitCard {
        KitLabel("Прогноз на руки · " + rubAmount(expected))
        KitLabel("Начислено " + rubAmount(pay.gross) + " минус НДФЛ " + rubAmount(pay.ndfl))
        val prior = expected - (pay.gross - pay.ndfl)
        if (prior.v != 0L) KitLabel("Перерасчёт прошлых месяцев " + differenceText(prior))
        if (pay.date != pay.calculatedDate) KitLabel("По графику " + dateText(pay.calculatedDate))
        if (diff == null) KitLabel("Введите поступление с точностью до копейки")
        else if (diff.v == 0L) KitTitle("Поступление совпадает")
        else KitTitle(if (diff.v > 0) "Больше на " + rubAmount(diff) else "Меньше на " + rubAmount(-diff))
        if (finalPay != null && diff != null && diff.v != 0L) {
            val adjusted = finalPay - diff
            KitLabel("Изменилась только доля аванса?")
            ChoiceChips(listOf(false, true), offset, { if (it) "Зачесть в зарплате" else "Отдельная сумма" },
                { "pay-offset-" + it }, onOffset)
            KitLabel(if (offset && adjusted.v < 0L) "Разница больше остатка зарплаты. Проверьте сумму."
                else "Останется к зарплате " + rubAmount(if (offset) adjusted else finalPay))
        }
        KitRow("Разобрать разницу", value = if (rows.isEmpty()) "По статьям" else rows.size.toString(),
            expanded = expanded, onClick = { expanded = !expanded })
        if (expanded) {
            KitLabel("Внесите только разницу по каждой статье. Доплата увеличивает сумму на руки, удержание уменьшает.")
            rows.forEachIndexed { index, row ->
                KitRow(row.title, value = differenceText(row.delta) + " ×", onClick = {
                    onRows(rows.filterIndexed { i, _ -> i != index })
                }, modifier = Modifier.testTag("pay-remove-" + index))
            }
            if (rows.isNotEmpty()) KitLabel("Нажмите на строку, чтобы убрать её.")
            if (rest != null) KitTitle(if (rest.v == 0L) "Вся разница объяснена" else "Осталось объяснить " + differenceText(rest))
            if (rest != null && rest.v != 0L && extra.isBlank()) {
                KitRow("Взять остаток", value = differenceText(rest), onClick = {
                    decrease = rest.v < 0L
                    onPending(rubText(if (decrease) -rest else rest))
                })
                val taxOnly = pay.ndfl - rest
                if (rows.isEmpty() && taxOnly.v >= 0L && taxOnly.v % 100L == 0L && taxOnly <= pay.gross) {
                    KitLabel("Если начисление совпало и других удержаний нет, проверьте НДФЛ. При таком поступлении он составил бы " + rubAmount(taxOnly) + ".")
                }
            }
            ChoiceChips(listOf("Оклад", "Премия", "Выходные", "Отпускные", "Командировка", "Районный", "Северная", "НДФЛ", "Удержание", "Прочее"),
                category, { it }, { "pay-reason-" + it }, {
                    category = it
                    if (extra.isBlank()) decrease = it == "НДФЛ" || it == "Удержание"
                })
            ChoiceChips(listOf(false, true), decrease, { if (it) "− Уменьшает" else "+ Увеличивает" },
                { "pay-sign-" + it }, { decrease = it })
            KitTextInput(extra, { onPending(nonNegativeInput(it)) }, Modifier.fillMaxWidth().kitInputBox().testTag("pay-delta"),
                numeric = true, placeholder = "Разница в рублях")
            val delta = parseRubText(extra)?.takeIf { it.v > 0L }
            KitButton("Добавить статью", secondary = true, enabled = delta != null) {
                if (delta != null) {
                    onRows(rows + PayDifference(category, if (decrease) -delta else delta))
                    onPending("")
                }
            }
            if (extra.isNotBlank()) KitRow("Очистить ввод", onClick = { onPending("") })
            KitTextInput(note, onNote, Modifier.fillMaxWidth().kitInputBox().testTag("pay-reason"),
                placeholder = "Комментарий по желанию")
            KitLabel("Можно сохранить и с остатком. Статьи объясняют одно поступление и не добавляют денег второй раз.")
        }
    }
}
