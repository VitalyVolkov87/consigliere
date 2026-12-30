package com.wolfpaw.consigliere.ui.screens.data

import com.wolfpaw.consigliere.ui.kit.KitType
import com.wolfpaw.consigliere.ui.kit.Months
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
import androidx.compose.foundation.clickable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.ui.AppState
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitCard
import com.wolfpaw.consigliere.ui.kit.KitLabel
import com.wolfpaw.consigliere.ui.kit.KitQuietButton
import com.wolfpaw.consigliere.ui.kit.KitTitle
import com.wolfpaw.consigliere.ui.kit.rubText
import com.wolfpaw.consigliere.ui.screens.money.ExplainSheet
import com.wolfpaw.consigliere.ui.screens.money.MoneyField
import com.wolfpaw.consigliere.ui.screens.money.MoneyRow
import com.wolfpaw.consigliere.ui.screens.money.OpCalendar
import com.wolfpaw.consigliere.ui.screens.money.parseRubText

/**
 * Минимальный остаток на жизнь с историей (решение владельца 18.12, `B-614`): сумма, ниже которой
 * свободные траты месяца не должны опускаться. Это не желаемая сумма на жизнь, а нижняя граница
 * тревоги: если трата её пробивает, месяц помечается нехваткой. Ручной уровень жизни убран (B-615).
 */
@Composable
fun LevelSheet(state: AppState, onClose: () -> Unit) {
    val profile = state.profile ?: return
    var minText by remember { mutableStateOf(profile.minFreeOn(state.asOf.ym)?.let { rubText(it) } ?: "") }
    var minFrom by remember { mutableStateOf(state.asOf) }
    var minCalendarOpen by remember { mutableStateOf(false) }
    var minError by remember { mutableStateOf<String?>(null) }

    ExplainSheet("Минимальный остаток на жизнь", onClose) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            KitCard {
                KitTitle("Минимальный остаток на жизнь")
                KitLabel("Ниже этой суммы свободные траты месяца не должны опускаться. Это не желаемая сумма на жизнь, а нижняя граница тревоги: если трата её пробивает, месяц помечается нехваткой.")
                MoneyField(
                    value = minText,
                    onValueChange = { minText = it.filter { ch -> ch.isDigit() || ch == ' ' || ch == ',' || ch == '.' } },
                    label = "Минимум на месяц",
                    tag = "minfree-amount",
                    hint = "Например, 30 000,00",
                )
                Text(
                    "с " + fullDate(minFrom),
                    Modifier
                        .fillMaxWidth()
                        .clickable { minCalendarOpen = true }
                        .padding(vertical = 8.dp)
                        .testTag("minfree-date"),
                    color = Kit.Accent,
                    fontSize = KitType.Emphasis.sp,
                )
                if (minError != null) {
                    Text(minError.orEmpty(), Modifier.testTag("minfree-error"), color = Kit.Danger, fontSize = KitType.Label.sp)
                }
                KitQuietButton("Сохранить минимум", Modifier.testTag("minfree-save")) {
                    val value = parseRubText(minText)
                    if (value == null || value.v < 0L) {
                        minError = "Введите положительную сумму."
                    } else {
                        val outcome = state.edit { p -> p.withMinFree(minFrom, value) }
                        if (outcome is com.wolfpaw.consigliere.data.SaveOutcome.Failed) minError = outcome.message else onClose()
                    }
                }
            }

            KitCard {
                KitTitle("История изменений")
                if (profile.minFreeTerms.isEmpty()) {
                    KitLabel("Пока минимума нет: месяц может уйти в ноль без предупреждения.")
                } else {
                    profile.minFreeHistory.reversed().forEach { term ->
                        MoneyRow(fullDate(term.from), rubText(term.amount) + "\u00A0₽", tag = "minfree-term-" + term.from)
                    }
                }
            }

            KitLabel(
                "Месяц берёт последнюю запись с датой не позже его последнего дня. " +
                    "Свой минимум держится, пока вы не зададите следующую.",
            )
        }

        if (minCalendarOpen) {
            OpCalendar(
                asOf = state.asOf,
                selected = minFrom,
                ops = emptyList(),
                onPick = { picked -> minFrom = picked; minCalendarOpen = false },
                onClose = { minCalendarOpen = false },
            )
        }
    }
}

/** Дата словами и числом: «22 ноября 2026». Год нужен, потому что история живёт годами. */
private fun fullDate(d: Date): String = "${d.d} " + Months.genitive(d.m) + " ${d.y}"
