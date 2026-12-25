package com.wolfpaw.consigliere.ui.screens.data

import com.wolfpaw.consigliere.ui.kit.KitType
import com.wolfpaw.consigliere.ui.screens.money.shortDateText
import androidx.compose.foundation.clickable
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
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.model.JobId
import com.wolfpaw.consigliere.core.model.jobsInDisplayOrder
import com.wolfpaw.consigliere.ui.AppState
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitCard
import com.wolfpaw.consigliere.ui.kit.KitEmpty
import com.wolfpaw.consigliere.ui.kit.KitLabel
import com.wolfpaw.consigliere.ui.kit.KitTitle
import com.wolfpaw.consigliere.ui.kit.rubText
import com.wolfpaw.consigliere.ui.screens.money.ExplainSheet
import com.wolfpaw.consigliere.ui.screens.money.monthTitle
import com.wolfpaw.consigliere.ui.screens.money.PayslipSheet

/**
 * История выплат (4.14): что и когда пришло за последние месяцы, и листок по нажатию.
 *
 * Числа берутся из одного [com.wolfpaw.consigliere.core.finance.FinanceSnapshot]: строки это
 * поступления снимка, поэтому суммы совпадают с календарём и лентой «Денег». Отпускные
 * показываются отдельной карточкой: у них своя дата, оплачиваемые дни и средний заработок (4.13).
 */
@Composable
fun PaymentsSheet(state: AppState, onClose: () -> Unit) {
    val profile = state.profile ?: return
    val snapshot = state.financeSnapshot ?: return
    val model = paymentsSheetModel(snapshot)
    var slip by remember { mutableStateOf<Pair<JobId, YearMonth>?>(null) }
    var open by remember { mutableStateOf<String?>(null) }

    if (slip != null) {
        PayslipSheet(state, slip!!.first, slip!!.second) { slip = null }
        return
    }

    ExplainSheet("История выплат", onClose) {
        if (model == null) {
            KitEmpty("Расчёт неполный: история выплат не показана. Проверьте данные профиля.")
            return@ExplainSheet
        }
        val months = model.months
        if (months.isEmpty()) {
            KitEmpty("Выплат пока нет. Запишите доходы и работу, тогда здесь появятся месяцы.")
            return@ExplainSheet
        }
        months.forEach { month ->
            val ym = month.ym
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
                        rubText(month.total) + "\u00A0₽ · " + month.rows.size + " " + paymentsWord(month.rows.size),
                        color = Kit.Muted,
                        fontSize = KitType.Label.sp,
                    )
                    if (expanded) {
                        month.rows.forEach { row ->
                            val jobId = row.jobId
                            Text(
                                shortDateText(row.date) + " · " + row.title + " · " + rubText(row.amount) + "\u00A0₽",
                                Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp)
                                    .clickable { if (jobId != null) slip = JobId(jobId) to row.ym }
                                    .testTag("payments-row-" + row.ref),
                                color = Kit.Text,
                                fontSize = KitType.Label.sp,
                            )
                        }
                    }
                }
            }
        }

        val order = profile.jobsInDisplayOrder().map { it.id.v }
        model.vacations.groupBy { it.jobId }.toList()
            .sortedBy { (id, _) -> order.indexOf(id).let { if (it < 0) Int.MAX_VALUE else it } }
            .forEach { (_, pays) ->
                if (pays.isEmpty()) return@forEach
                KitCard {
                    KitTitle("Отпускные · " + pays.first().jobName)
                    pays.forEach { p ->
                        KitLabel(
                            shortDateText(p.start) + " · " + p.days + " дней · средний " +
                                rubText(p.averageDaily) + "\u00A0₽",
                        )
                        Text(
                            "начислено " + rubText(p.gross) + "\u00A0₽, НДФЛ " + rubText(p.ndfl) +
                                "\u00A0₽, придёт " + shortDateText(p.date),
                            color = Kit.Muted,
                            fontSize = KitType.Small.sp,
                        )
                    }
                }
            }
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
