package com.wolfpaw.consigliere3.ui.screens.data

import com.wolfpaw.consigliere3.ui.kit.KitType
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wolfpaw.consigliere3.core.Kop
import com.wolfpaw.consigliere3.core.YearMonth
import com.wolfpaw.consigliere3.core.model.JobId
import com.wolfpaw.consigliere3.ui.AppState
import com.wolfpaw.consigliere3.ui.kit.Kit
import com.wolfpaw.consigliere3.ui.kit.KitCard
import com.wolfpaw.consigliere3.ui.kit.KitEmpty
import com.wolfpaw.consigliere3.ui.kit.KitLabel
import com.wolfpaw.consigliere3.ui.kit.KitTitle
import com.wolfpaw.consigliere3.ui.kit.rubText
import com.wolfpaw.consigliere3.ui.screens.money.ExplainSheet
import com.wolfpaw.consigliere3.ui.screens.money.monthTitle
import com.wolfpaw.consigliere3.ui.screens.money.PayslipSheet

/**
 * История выплат (4.14): что и когда пришло за последние месяцы, и листок по нажатию.
 *
 * Считает тот же движок: строки это доходы месяца, поэтому суммы совпадают с лентой «Денег».
 * Отпускные показываются отдельной карточкой: у них своя дата и свой средний заработок (4.13).
 */
@Composable
fun PaymentsSheet(state: AppState, onClose: () -> Unit) {
    val profile = state.profile ?: return
    val engine = state.engine ?: return
    var slip by remember { mutableStateOf<Pair<JobId, YearMonth>?>(null) }
    var open by remember { mutableStateOf<String?>(null) }

    if (slip != null) {
        PayslipSheet(state, slip!!.first, slip!!.second) { slip = null }
        return
    }

    ExplainSheet("История выплат", onClose) {
        val months = engine.months.filter { it <= state.asOf.ym }.takeLast(12).reversed()
        if (months.isEmpty()) {
            KitEmpty("Выплат пока нет. Запишите доходы и работу, тогда здесь появятся месяцы.")
            return@ExplainSheet
        }
        months.forEach { ym ->
            val incomes = engine.incomes(ym)
            if (incomes.isEmpty()) return@forEach
            val sum = Kop(incomes.sumOf { it.amount.v })
            val key = ym.y * 12 + ym.m
            val expanded = open == key.toString()
            KitCard {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clickable { open = if (expanded) null else key.toString() }
                        .testTag("payments-month-" + ym.y + "-" + ym.m),
                ) {
                    KitTitle(monthTitle(ym.m) + " " + ym.y)
                    Text(
                        rubText(sum) + "\u00A0₽ · " + incomes.size + " " + paymentsWord(incomes.size),
                        color = Kit.Muted,
                        fontSize = KitType.Label.sp,
                    )
                    if (expanded) {
                        incomes.forEach { i ->
                            Text(
                                i.date.d.toString().padStart(2, '0') + "." + i.date.m.toString().padStart(2, '0') +
                                    " · " + i.title + " · " + rubText(i.amount) + "\u00A0₽",
                                Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp)
                                    .clickable { slip = jobOf(i.ref)?.let { it to i.date.ym } }
                                    .testTag("payments-row-" + i.ref),
                                color = Kit.Text,
                                fontSize = KitType.Label.sp,
                            )
                        }
                    }
                }
            }
        }

        profile.jobs.forEach { job ->
            val pays = engine.vacationPays(job.id)
            if (pays.isEmpty()) return@forEach
            KitCard {
                KitTitle("Отпускные · " + job.name)
                pays.forEach { p ->
                    KitLabel(
                        p.vacation.start.d.toString().padStart(2, '0') + "." + p.vacation.start.m.toString().padStart(2, '0') +
                            " · " + p.days + " дней · средний " + rubText(p.avgDaily) + "\u00A0₽",
                    )
                    Text(
                        "начислено " + rubText(p.gross) + "\u00A0₽, НДФЛ " + rubText(p.ndfl) +
                            "\u00A0₽, придёт " + p.date.d.toString().padStart(2, '0') + "." +
                            p.date.m.toString().padStart(2, '0'),
                        color = Kit.Muted,
                        fontSize = KitType.Small.sp,
                    )
                }
            }
        }
    }
}

/** Работа из ссылки выплаты: `salary:<работа>:...`, `advance:<работа>:...`, `vac:<работа>:...` или `sick:`. */
private fun jobOf(ref: String): JobId? {
    val parts = ref.split(":")
    if (parts.size < 2) return null
    return when (parts[0]) {
        "salary", "advance", "vac", "sick" -> JobId(parts[1])
        else -> null
    }
}

private fun paymentsWord(n: Int): String {
    val tail = n % 100
    if (tail in 11..14) return "выплат"
    return when (n % 10) {
        1 -> "выплата"
        2, 3, 4 -> "выплаты"
        else -> "выплат"
    }
}
