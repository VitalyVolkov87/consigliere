package com.wolfpaw.consigliere.ui.screens.data

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.wolfpaw.consigliere.core.*
import com.wolfpaw.consigliere.core.model.*
import com.wolfpaw.consigliere.data.SaveOutcome
import com.wolfpaw.consigliere.ui.AppState
import com.wolfpaw.consigliere.ui.kit.*
import com.wolfpaw.consigliere.ui.screens.money.*

@Composable
internal fun TravelSheet(state: AppState, job: Job, month: YearMonth, close: () -> Unit) {
    val old = job.travel.singleOrNull { it.ym == month }
    val doc = job.sheets.singleOrNull { it.ym == month }
    val recent = job.travel.filter { it.ym < month }.maxByOrNull { it.ym }
    var homeDays by remember { mutableStateOf(old?.homeDays?.toString().orEmpty()) }
    var awayDays by remember { mutableStateOf(old?.abroadDays?.toString().orEmpty()) }
    var homeRate by remember { mutableStateOf((old ?: recent)?.homeRate?.let { rubText(it) }.orEmpty()) }
    var awayRate by remember { mutableStateOf((old ?: recent)?.abroadRate?.let { rubText(it) }.orEmpty()) }
    var error by remember { mutableStateOf<String?>(null) }
    fun save(travel: TravelMonth?) {
        val result = state.edit { p ->
            p.copy(jobs = p.jobs.map { j ->
                if (j.id != job.id) j else j.copy(travel = (j.travel.filterNot { it.ym == month } +
                    listOfNotNull(travel)).sortedBy { it.ym })
            })
        }
        if (result is SaveOutcome.Failed) error = result.message else close()
    }
    ExplainSheet("Суточные", close) {
        KitTitle(monthTitle(month.m) + " " + month.y)
        KitLabel("Выберите месяц, в котором бухгалтерия учла суточные. Сложите календарные дни поездок с одинаковой ставкой. День учитывается один раз.")
        if (doc != null) KitLabel("Сверх нормы по листку " + rubAmount(doc.taxableExtra) +
            ". В журнале сохраняется сумма из документа. Здесь можно проверить разбивку.")
        if (old == null && recent != null) KitLabel("Ставки подставлены из предыдущего месяца с поездками. Их можно изменить.")
        CountryInputs("Россия", "ru", homeDays, homeRate, { homeDays = it }, { homeRate = it })
        CountryInputs("За границей", "abroad", awayDays, awayRate, { awayDays = it }, { awayRate = it })
        val home = homeDays.toIntOrNull() ?: 0
        val abroad = awayDays.toIntOrNull() ?: 0
        val ru = parseRubSumText(homeRate)
        val kz = parseRubSumText(awayRate)
        val problem = when {
            home + abroad !in 1..366 -> "Укажите число дней, за которые начислены суточные."
            home > 0 && ru == null -> "Введите ставку по России."
            abroad > 0 && kz == null -> "Введите ставку за границей в рублях."
            (ru?.v ?: 0L) > 100000000L || (kz?.v ?: 0L) > 100000000L -> "Проверьте размер дневной ставки."
            else -> null
        }
        if (problem != null) KitLabel(problem)
        else {
            val item = TravelMonth(month, home, ru ?: Kop(0), abroad, kz ?: Kop(0))
            KitCard {
                KitLabel("За " + (home + abroad) + " дн. · Россия " + rubAmount(item.home) +
                    " · за границей " + rubAmount(item.abroad))
                KitTitle(rubAmount(item.total))
                KitLabel("Из них облагается " + rubAmount(item.taxable))
                if (doc != null) KitLabel("Листок минус расчёт · " + differenceText(doc.taxableExtra - item.taxable))
                KitLabel("Для обычных поездок из каждого дня исключаем до 700 ₽ в России и до 2 500 ₽ за границей.")
                KitLabel("Суточные выдаются отдельно. В зарплату попадает только налог. Сумма поездки не увеличит свободные деньги.")
            }
            KitButton("Сохранить", Modifier.testTag("travel-save"), fullWidth = true) { save(item) }
        }
        if (old != null) KitButton("Убрать разбивку", secondary = true, fullWidth = true) { save(null) }
        error?.let { KitLabel(it, color = Kit.Warn) }
    }
}

@Composable
private fun CountryInputs(
    title: String, key: String, days: String, rate: String,
    changeDays: (String) -> Unit, changeRate: (String) -> Unit,
) {
    KitCard {
        KitTitle(title)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(2f)) {
                KitLabel("Дней")
                KitTextInput(days, { changeDays(it.filter { c -> c.isDigit() }.take(3)) },
                    Modifier.fillMaxWidth().kitInputBox().testTag("travel-days-" + key)
                        .semantics { contentDescription = title + ", число дней" },
                    numeric = true, placeholder = "0")
            }
            Column(Modifier.weight(3f)) {
                KitLabel("₽ за день")
                KitTextInput(rate, { changeRate(moneyTyping(it)) },
                    Modifier.fillMaxWidth().kitInputBox().testTag("travel-rate-" + key)
                        .semantics { contentDescription = title + ", ставка в рублях" },
                    numeric = true, placeholder = "Ставка")
            }
        }
    }
}
