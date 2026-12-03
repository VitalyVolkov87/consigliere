package com.wolfpaw.consigliere3.ui.screens.data

import com.wolfpaw.consigliere3.ui.kit.KitType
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
import com.wolfpaw.consigliere3.core.Date
import com.wolfpaw.consigliere3.core.Kop
import com.wolfpaw.consigliere3.ui.AppState
import com.wolfpaw.consigliere3.ui.kit.Kit
import com.wolfpaw.consigliere3.ui.kit.KitButton
import com.wolfpaw.consigliere3.ui.kit.KitCard
import com.wolfpaw.consigliere3.ui.kit.KitLabel
import com.wolfpaw.consigliere3.ui.kit.KitTitle
import com.wolfpaw.consigliere3.ui.kit.rubText
import com.wolfpaw.consigliere3.ui.screens.money.ExplainSheet
import com.wolfpaw.consigliere3.ui.screens.money.MoneyField
import com.wolfpaw.consigliere3.ui.screens.money.MoneyRow
import com.wolfpaw.consigliere3.ui.screens.money.OpCalendar
import com.wolfpaw.consigliere3.ui.screens.money.parseRubText

/**
 * Сумма на жизнь с историей (решение владельца 24.11): сумма на месяц и дата, с которой она действует.
 *
 * Сумма берётся как есть: рост дохода её не поднимает, колебания не опускают. Понижение бывает
 * только новым действием человека здесь. Прошлые месяцы не пересчитываются задним числом.
 */
@Composable
fun LevelSheet(state: AppState, onClose: () -> Unit) {
    val profile = state.profile ?: return
    val engine = state.engine ?: return
    val month = engine.plan.firstOrNull { it.ym == state.asOf.ym }
    // Сумму не надо набирать заново: в поле стоит действующая, человек меняет только то, что хочет.
    var amountText by remember { mutableStateOf(month?.level?.let { rubText(it) } ?: "") }
    var from by remember { mutableStateOf(state.asOf) }
    var calendarOpen by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    ExplainSheet("Сколько на жизнь", onClose) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            MoneyRow("сейчас на жизнь", rubText(month?.level ?: Kop(0)) + "\u00A0₽", tag = "level-now")
            MoneyRow("по расчёту выходит", rubText(month?.capacity ?: Kop(0)) + "\u00A0₽", tag = "level-capacity")
            KitLabel("Сумма берётся как есть: рост дохода её не поднимает, понизить её может только человек.")

            KitCard {
                KitTitle("Изменить сумму с даты")
                MoneyField(
                    value = amountText,
                    onValueChange = { amountText = it.filter { ch -> ch.isDigit() || ch == ' ' || ch == ',' || ch == '.' } },
                    label = "Сумма на месяц",
                    tag = "level-amount",
                    hint = "Например, 44 114,44",
                )
                Text(
                    "с " + fullDate(from),
                    Modifier
                        .fillMaxWidth()
                        .clickable { calendarOpen = true }
                        .padding(vertical = 8.dp)
                        .testTag("level-date"),
                    color = Kit.Accent,
                    fontSize = KitType.Emphasis.sp,
                )
                if (error != null) {
                    Text(error.orEmpty(), Modifier.testTag("level-error"), color = Kit.Danger, fontSize = KitType.Label.sp)
                }
                KitButton("Сохранить сумму", Modifier.testTag("level-save")) {
                    val value = parseRubText(amountText)
                    when {
                        value == null -> error = "Введите сумму: без неё менять нечего."
                        else -> {
                            state.edit { p -> p.withLevel(from, value) }
                            onClose()
                        }
                    }
                }
            }

            KitCard {
                KitTitle("История изменений")
                if (profile.levelTerms.isEmpty()) {
                    KitLabel("Пока считаем по расчёту. Впишите сумму здесь, и она будет держаться.")
                } else {
                    profile.levelHistory.reversed().forEach { term ->
                        MoneyRow(fullDate(term.from), rubText(term.desired) + "\u00A0₽", tag = "level-term-" + term.from)
                    }
                }
            }

            KitLabel(
                "Месяц берёт последнюю запись с датой не позже его последнего дня. " +
                    "Своя сумма держится, пока вы не зададите следующую.",
            )
        }

        if (calendarOpen) {
            OpCalendar(
                asOf = state.asOf,
                selected = from,
                ops = emptyList(),
                onPick = { picked -> from = picked; calendarOpen = false },
                onClose = { calendarOpen = false },
            )
        }
    }
}

/** Дата словами и числом: «22 ноября 2026». Год нужен, потому что история живёт годами. */
private fun fullDate(d: Date): String {
    val months = listOf(
        "января", "февраля", "марта", "апреля", "мая", "июня",
        "июля", "августа", "сентября", "октября", "ноября", "декабря",
    )
    return "${d.d} " + months[(d.m - 1).coerceIn(0, 11)] + " ${d.y}"
}
