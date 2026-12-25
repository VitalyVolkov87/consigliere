package com.wolfpaw.consigliere.ui.screens.data

import com.wolfpaw.consigliere.ui.kit.KitType
import com.wolfpaw.consigliere.ui.kit.accessibleClick
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.model.Profile
import com.wolfpaw.consigliere.core.model.periodDaysOf
import com.wolfpaw.consigliere.ui.AppState
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitCard
import com.wolfpaw.consigliere.ui.kit.KitLabel
import com.wolfpaw.consigliere.ui.kit.KitRow
import com.wolfpaw.consigliere.ui.kit.KitTitle
import com.wolfpaw.consigliere.ui.kit.rubText
import com.wolfpaw.consigliere.ui.screens.money.ExplainSheet
import com.wolfpaw.consigliere.ui.screens.money.monthTitle

/**
 * Периоды месяца (решение владельца 24.11): месяц делится на периоды при настройке.
 *
 * По умолчанию границы это даты выплат: аванс и зарплата открывают новый период в свой день.
 * Свои дни от 2 до 28 заменяют даты выплат: иначе убрать выплату из границ было бы нельзя.
 * Первое число границей не бывает, месяц и так с него начинается.
 *
 * Правка не переписывает закрытые периоды: перед изменением дописываются снимки уже прошедших
 * периодов, и их лимит остаётся тем, что был.
 */
@Composable
fun PeriodsSheet(state: AppState, onClose: () -> Unit) {
    val profile = state.profile ?: return
    val snapshot = state.financeSnapshot
    var month by remember { mutableStateOf(state.asOf.ym) }

    /** Начать новый период с этого дня или убрать его: дни хранятся без повторов и по возрастанию. */
    fun toggleDay(day: Int) {
        // Сначала замораживаем то, что уже прошло: иначе новая граница перерезала бы закрытый период.
        state.applyClosedParts(state.pendingClosedPartsNow())
        state.edit { p: Profile ->
            val next = if (day in p.periodStarts) p.periodStarts - day else p.periodStarts + day
            p.copy(periodDays = periodDaysOf(next))
        }
    }

    ExplainSheet("Периоды месяца", onClose) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            MonthSwitch(month = month, onPrev = { month = month.prev() }, onNext = { month = month.next() })

            // Показываем те же части месяца, что в едином снимке: их границы и назначенные суммы.
            val model = snapshot?.let { periodsSheetModel(it, month) }
            if (model == null) {
                KitLabel(
                    when {
                        snapshot == null -> "Расчёт ещё не готов."
                        snapshot.blocked -> "Расчёт неполный: части месяца не показаны."
                        else -> "Этот месяц вне расчётного горизонта: части месяца не показаны."
                    },
                    Modifier.testTag("periods-empty"),
                )
            } else {
                model.parts.forEachIndexed { i, part ->
                    KitRow(
                        "Период " + (i + 1) + " · " + dayRangeText(part.start, part.end),
                        value = rubText(part.allotted) + "\u00A0₽",
                    )
                }
            }

            if (profile.periodStarts.isEmpty()) {
                KitLabel("Сейчас границы по датам выплат: аванс и зарплата открывают новый период в свой день.")
            } else {
                KitLabel(
                    "Свои дни: " + profile.periodStarts.joinToString(", ") +
                        " числа. Они заменяют даты выплат.",
                )
            }

            KitCard {
                KitTitle("Дни границ")
                KitLabel("Нажмите день, чтобы начать с него новый период. Повторное нажатие убирает день.")
                val paydays = model?.paydays.orEmpty()
                // Дни идут неделями по семь: так сетка не расползается на узком экране.
                (Profile.FIRST_PERIOD_DAY..Profile.LAST_PERIOD_DAY).chunked(7).forEach { week ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        week.forEach { day ->
                            DayChip(
                                day = day,
                                chosen = day in profile.periodStarts,
                                payday = day in paydays,
                                modifier = Modifier.weight(1f),
                            ) { toggleDay(day) }
                        }
                        repeat(7 - week.size) { Box(Modifier.weight(1f)) }
                    }
                }
            }

            if (profile.periodStarts.isNotEmpty()) {
                Text(
                    "Вернуть по датам выплат",
                    Modifier
                        .clickable {
                            state.applyClosedParts(state.pendingClosedPartsNow())
                            state.edit { p -> p.copy(periodDays = emptyList()) }
                        }
                        .padding(top = 4.dp)
                        .testTag("periods-reset"),
                    color = Kit.Accent,
                    fontSize = KitType.Label.sp,
                )
            }

            KitLabel(
                "Правка с даты не переписывает закрытые периоды: их лимит уже заморожен снимком. " +
                    "Сумма месяца делится между периодами по числу дней, остаток копеек достаётся первому.",
            )
        }
    }
}

/** Стрелки месяца: границы смотрят по одному месяцу, чтобы видеть, что получится. */
@Composable
private fun MonthSwitch(month: YearMonth, onPrev: () -> Unit, onNext: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        com.wolfpaw.consigliere.ui.kit.KitIconButton(
            com.wolfpaw.consigliere.ui.kit.KitIcon.LEFT,
            "Прошлый месяц",
            Modifier.testTag("periods-prev"),
        ) { onPrev() }
        Text(
            monthTitle(month.m) + " " + month.y,
            color = Kit.Text,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
        )
        com.wolfpaw.consigliere.ui.kit.KitIconButton(
            com.wolfpaw.consigliere.ui.kit.KitIcon.RIGHT,
            "Следующий месяц",
            Modifier.testTag("periods-next"),
        ) { onNext() }
    }
}

/** День месяца: выбранный обведён, день выплаты помечен точкой. */
@Composable
private fun DayChip(
    day: Int,
    chosen: Boolean,
    payday: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier
            .size(48.dp)
            .background(if (chosen) Kit.Selected else Kit.Surface, RoundedCornerShape(10.dp))
            .then(if (chosen) Modifier.border(2.dp, Kit.Accent, RoundedCornerShape(10.dp)) else Modifier)
            .accessibleClick(onClick = onClick, description = "День $day"),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            day.toString(),
            color = if (chosen) Kit.Text else Kit.Soft,
            fontSize = KitType.Label.sp,
            fontWeight = if (chosen) FontWeight.Bold else FontWeight.Normal,
            textAlign = TextAlign.Center,
        )
        if (payday) {
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 4.dp)
                    .size(4.dp)
                    .background(Kit.Green, RoundedCornerShape(2.dp)),
            )
        }
    }
}

/** «с 1 по 6 декабря» или «1 декабря»: подпись периода без длинного тире. */
private fun dayRangeText(a: Date, b: Date): String {
    fun monthName(m: Int) = com.wolfpaw.consigliere.ui.kit.Months.genitive(m)
    return if (a == b) "${a.d} " + monthName(a.m)
    else if (a.m == b.m) "с ${a.d} по ${b.d} " + monthName(b.m)
    else "с ${a.d} " + monthName(a.m) + " по ${b.d} " + monthName(b.m)
}
