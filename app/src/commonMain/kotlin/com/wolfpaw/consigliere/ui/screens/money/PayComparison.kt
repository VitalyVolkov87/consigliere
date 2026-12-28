package com.wolfpaw.consigliere.ui.screens.money

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.wolfpaw.consigliere.core.Kop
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

@Composable
internal fun PayDifferenceEditor(pay: FinanceSalaryPayment, amount: Kop?, note: String, onNote: (String) -> Unit) {
    val expected = pay.gross - pay.ndfl
    val diff = amount?.minus(expected)
    var expanded by remember(pay.ref) { mutableStateOf(false) }
    KitCard {
        KitLabel("По формуле на руки " + rubAmount(expected) + " (" + rubAmount(pay.gross) + " минус НДФЛ " + rubAmount(pay.ndfl) + ")")
        if (diff != null && diff.v != 0L) {
            KitTitle(if (diff.v > 0) "Больше на " + rubAmount(diff) else "Меньше на " + rubAmount(-diff))
            KitLabel("Одна сумма не определяет причину. Сверьте строки листка или оставьте причину неизвестной.")
        } else if (diff != null) KitLabel("Сумма совпадает с расчётом")
        KitRow("Причина расхождения", value = note.ifBlank { "Уточнить" }, wide = true,
            expanded = expanded, onClick = { expanded = !expanded })
        if (expanded) {
            ChoiceChips(listOf("Оклад и часы", "Премия", "Выходные", "Отпускные", "Надбавки", "НДФЛ", "Перерасчёт"),
                note, { it }, { "pay-reason-" + it }, onNote)
            KitTextInput(note, onNote, Modifier.fillMaxWidth().kitInputBox().testTag("pay-reason"),
                placeholder = "Свой комментарий")
            KitLabel("Сохранится одна выплата и пояснение к ней. Условия работы и налог останутся расчётными.")
        }
    }
}
