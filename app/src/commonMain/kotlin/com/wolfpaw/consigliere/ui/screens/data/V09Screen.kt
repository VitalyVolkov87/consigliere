package com.wolfpaw.consigliere.ui.screens.data

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.engine.v09Pilot
import com.wolfpaw.consigliere.ui.AppState
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitCard
import com.wolfpaw.consigliere.ui.kit.KitLabel
import com.wolfpaw.consigliere.ui.kit.KitRow
import com.wolfpaw.consigliere.ui.kit.KitTitle
import com.wolfpaw.consigliere.ui.kit.rubText
import com.wolfpaw.consigliere.ui.screens.money.ExplainSheet
import com.wolfpaw.consigliere.ui.screens.money.dateText
import com.wolfpaw.consigliere.ui.screens.money.monthName

/** Знак и рубли с копейками для строк этого экрана: rubText уже ставит минус типографским знаком. */
private fun rub(k: Kop): String = rubText(k) + " ₽"

private fun monthLabel(ym: YearMonth): String = "${monthName(ym.m)} ${ym.y}"

/**
 * Экран расчёта 0.9 (ТЗ 2.0, волна 378). Подробный разбор того же числа, которое теперь
 * показывают «Деньги»: предел месяца с выравниванием, расход по сверкам, доли и цепочка
 * месяцев. Календарь доходов и обязательств берётся из плана, срезы из профиля. Это чтение:
 * экран ничего не пишет. Прошлые месяцы и дальний план ещё считаются прежним ядром.
 */
@Composable
fun V09Screen(state: AppState, onClose: () -> Unit) {
    val engine = state.engine
    val pilot = remember(engine, state.asOf) { engine?.v09Pilot(state.asOf) }
    ExplainSheet("Расчёт 0.9", onClose) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).testTag("v09-screen"),
            verticalArrangement = Arrangement.spacedBy(Kit.BlockGap),
        ) {
            KitLabel(
                "Расчёт по ТЗ 2.0 от 21 декабря 2026. Предел месяца, сверка, доли и конец месяца " +
                    "считаются новым ядром 0.9. Те же числа теперь на экранах «Деньги» и «План». " +
                    "Прошлые месяцы, дальний план, зарплата, кредиты и цели пока идут по прежнему ядру.",
            )
            if (pilot == null) {
                KitCard {
                    KitTitle("Расчёт 0.9")
                    KitLabel(
                        "Расчёт 0.9 доступен, когда календарь плана покрывает 24 месяца вперёд " +
                            "и в профиле есть срез не позже начала текущего месяца.",
                    )
                }
                return@Column
            }
            val cur = pilot.current
            KitCard {
                KitTitle(monthLabel(pilot.month))
                KitRow("Лимит свободных трат", Modifier.testTag("v09-cap"), value = rub(cur.cap))
                KitRow("Учтено по сверкам", Modifier.testTag("v09-spent"), value = rub(pilot.spentThisMonth))
                KitRow("Покупки в плане", Modifier.testTag("v09-buy"), value = rub(pilot.buyThisMonth))
                KitRow("Занято всего", Modifier.testTag("v09-used"), value = rub(cur.used))
                if (cur.over.v > 0L) {
                    KitRow("Превышение", Modifier.testTag("v09-over"), value = rub(cur.over), valueColor = Kit.Danger)
                } else {
                    KitRow("Осталось", Modifier.testTag("v09-left"), value = rub(cur.left))
                }
                KitRow("Конец месяца по плану", Modifier.testTag("v09-closing"), value = rub(cur.closing))
                KitRow("Лимит следующего месяца", Modifier.testTag("v09-next-cap"), value = rub(pilot.rows[1].cap))
                KitLabel(
                    "На начало месяца: ${rub(pilot.opening)}. Расход без категории относится к месяцу " +
                        "среза, который его нашёл. Разницы прошлых месяцев уже сидят в остатке на начало.",
                )
            }
            KitCard {
                KitTitle("Сверки в календаре")
                if (pilot.checks.isEmpty()) {
                    KitLabel("Срезов, между которыми есть интервал, пока мало: расчёт идёт по календарю без поправок.")
                } else {
                    for (row in pilot.checks) {
                        KitRow(
                            "${dateText(row.date)}: движение ${rub(row.moves)}",
                            value = rub(row.diff),
                            valueColor = if (row.diff.v < 0L) Kit.Danger else Kit.Text,
                        )
                    }
                }
                KitLabel("Всего срезов: ${pilot.checks.size}. Это все интервалы, которые покрывает календарь плана.")
            }
            KitCard {
                KitTitle("Цепочка месяцев")
                for (row in pilot.rows) {
                    KitRow(
                        "${row.ym.m.toString().padStart(2, '0')}.${row.ym.y}",
                        value = "лимит ${rub(row.cap)}, конец ${rub(row.closing)}",
                    )
                }
                KitLabel(
                    "В следующих месяцах предполагается расходование всего предела месяца. " +
                        "Покупка занимает лимит своего месяца сразу, а деньги уходят по её дате.",
                )
            }
            KitLabel("Экран только читает профиль. «Деньги» и план на 12 месяцев вперёд считаются этим же ядром 0.9.")
        }
    }
}
