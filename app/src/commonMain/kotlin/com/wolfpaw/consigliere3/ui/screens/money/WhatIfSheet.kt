package com.wolfpaw.consigliere3.ui.screens.money

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wolfpaw.consigliere3.core.Date
import com.wolfpaw.consigliere3.core.engine.PlannedCheck
import com.wolfpaw.consigliere3.core.engine.PlannedKind
import com.wolfpaw.consigliere3.ui.AppState
import com.wolfpaw.consigliere3.ui.Checks
import com.wolfpaw.consigliere3.ui.kit.Kit
import com.wolfpaw.consigliere3.ui.kit.KitButton
import com.wolfpaw.consigliere3.ui.kit.KitLabel
import com.wolfpaw.consigliere3.ui.kit.KitRow
import com.wolfpaw.consigliere3.ui.kit.KitTitle
import com.wolfpaw.consigliere3.ui.kit.KitType
import com.wolfpaw.consigliere3.ui.kit.rubText

/** Название листа: одно и то же на кнопке входа и в шапке листа. */
internal const val WHAT_IF_TITLE: String = "Что будет, если"

/** Подпись кнопки проверки покупки: два слова, как у остальных кнопок решения 28.11 (`B-85`). */
internal const val WHAT_IF_BUTTON: String = "Проверить покупку"

/**
 * Обещание проверки словами: ничего не записывается без согласия, и видно, что станется с планом.
 *
 * Читает диктор и видит человек в листе: на экране главного эта подпись больше не стоит.
 */
internal const val WHAT_IF_TALK: String =
    "Проверим покупку до записи: хватит ли денег в этом месяце и что станет с планом. " +
        "Ничего не записывается, пока вы не согласитесь."

/** Кнопка сценария дохода в листе: два слова, как у остальных кнопок решения 28.11 (`B-85`). */
internal const val WHAT_IF_SCENARIO_BUTTON: String = "Сценарий дохода"

/**
 * Лист «Что будет, если» со списком заданных проверок (решение владельца 30.11, `B-206`).
 *
 * Проверка это покупка или досрочка, которую человек проверил и оставил: пока переключатель
 * на главном включён, она считается в плане как настоящая запланированная трата. Записи нет:
 * профиль не меняется ни на копейку, а список живёт отдельным файлом (ответ владельца 3.3).
 *
 * Список можно пополнять, удалять проверки и переносить их в настоящий план. Перенос делает
 * проверку обычной разовой тратой профиля и убирает её из списка: это одна и та же операция,
 * посчитанная один раз.
 */
@Composable
internal fun WhatIfSheet(
    state: AppState,
    onCheck: () -> Unit,
    onScenario: () -> Unit,
    onTransfer: (PlannedCheck) -> Unit,
    onClose: () -> Unit,
    /** Сравнение двух сценариев (решение владельца 02.12, пункт 14, ответ «В»). */
    onCompare: () -> Unit = {},
) {
    ExplainSheet(WHAT_IF_TITLE, onClose = onClose) {
        OpNote(WHAT_IF_TALK)
        OpNote(
            "Заданные проверки считаются в плане как настоящие запланированные траты, пока включён " +
                "переключатель на «Плане». Профиль не меняется: запись появляется только после «В план».",
        )
        KitButton(
            WHAT_IF_BUTTON,
            Modifier.testTag("whatif-check"),
            fullWidth = true,
            onClick = onCheck,
        )
        // Сценарий дохода рядом с проверкой покупки: это один инструмент с разными сценариями
        // (решение владельца 01.12, `B-212`), а не два разных дела в разных вкладках.
        KitButton(
            WHAT_IF_SCENARIO_BUTTON,
            Modifier.testTag("whatif-scenario"),
            fullWidth = true,
            onClick = onScenario,
        )
        // Два варианта рядом: без этого сценарий это набор полей без ответа на вопрос.
        KitButton(
            "Сравнить сценарии",
            Modifier.testTag("whatif-compare"),
            fullWidth = true,
            secondary = true,
            onClick = onCompare,
        )
        KitTitle("Заданные проверки")
        if (Checks.items.isEmpty()) {
            OpNote("Здесь появятся проверки, которые вы решили оставить.")
        }
        var editingId by remember { mutableStateOf<String?>(null) }
        Checks.items.forEach { check ->
            if (editingId == check.id) {
                EditCheck(
                    check = check,
                    onSave = { updated ->
                        Checks.replace(updated)
                        editingId = null
                    },
                    onCancel = { editingId = null },
                )
            } else {
                CheckRow(
                    check = check,
                    onEdit = { editingId = check.id },
                    onTransfer = onTransfer,
                )
            }
        }
        AddCheck(state.asOf)
        KitLabel("Список хранится рядом с профилем, но не в нём: при переносе на другой телефон он теряется.")
    }
}

/** Строка списка: название, сумма с днём и две команды. */
@Composable
private fun CheckRow(check: PlannedCheck, onEdit: () -> Unit, onTransfer: (PlannedCheck) -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(top = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        KitRow(
            check.title,
            Modifier.testTag("whatif-row-" + check.id),
            value = rubText(check.amount) + "\u00A0₽ · " + checkDay(check.date),
            onClick = { onEdit() },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            KitButton(
                "Изменить",
                Modifier.testTag("whatif-edit-" + check.id),
                secondary = true,
                small = true,
            ) { onEdit() }
            KitButton(
                "В план",
                Modifier.testTag("whatif-to-plan-" + check.id),
                secondary = true,
                small = true,
            ) { onTransfer(check) }
            KitButton(
                "Удалить",
                Modifier.testTag("whatif-remove-" + check.id),
                secondary = true,
                danger = true,
                small = true,
            ) { Checks.remove(check.id) }
        }
    }
}

/**
 * Правка заданной проверки: название, сумма и день. День вводится числом `дд.мм.гг`, потому что
 * календарь на весь экран здесь не нужен, а день проверки человек знает.
 */
@Composable
private fun EditCheck(check: PlannedCheck, onSave: (PlannedCheck) -> Unit, onCancel: () -> Unit) {
    var title by remember(check.id) { mutableStateOf(check.title) }
    var amountText by remember(check.id) { mutableStateOf(rubText(check.amount)) }
    var dayText by remember(check.id) { mutableStateOf(checkDayInput(check.date)) }
    val amount = parseRubText(amountText)
    val day = parseCheckDay(dayText)
    Column(Modifier.fillMaxWidth().padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        KitTitle("Изменить проверку")
        OpLabel("Название")
        CheckField(title, "whatif-edit-title", "Название проверки") { title = it }
        OpLabel("Сумма, ₽")
        CheckField(amountText, "whatif-edit-amount", "Сумма проверки", number = true) { amountText = it }
        OpLabel("День, дд.мм.гг")
        CheckField(dayText, "whatif-edit-day", "День проверки") { dayText = it }
        if (day == null) OpNote("День проверки не разобран: нужен вид 15.12.26.")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            KitButton(
                "Сохранить",
                Modifier.testTag("whatif-save"),
                enabled = amount != null && title.isNotBlank() && day != null,
                onClick = {
                    onSave(
                        check.copy(
                            title = title.trim(),
                            amount = amount ?: return@KitButton,
                            date = day ?: return@KitButton,
                        ),
                    )
                },
            )
            KitButton(
                "Отмена",
                Modifier.testTag("whatif-cancel"),
                secondary = true,
                onClick = onCancel,
            )
        }
    }
}

/** День проверки для ввода: дд.мм.гг. */
internal fun checkDayInput(d: Date): String = checkDay(d)

/**
 * Разбор дня проверки: `15.12.26`, `1.2.2027` и `15.12` с сегодняшним годом не принимаются
 * молча: нужен полный вид, иначе человек не поймёт, что записалось. Кривой день это null.
 */
internal fun parseCheckDay(text: String): Date? {
    val parts = text.trim().split(".")
    if (parts.size != 3) return null
    val d = parts[0].toIntOrNull() ?: return null
    val m = parts[1].toIntOrNull() ?: return null
    val y = parts[2].toIntOrNull() ?: return null
    val year = when {
        parts[2].length == 2 -> 2000 + y
        parts[2].length == 4 -> y
        else -> return null
    }
    if (m < 1 || m > 12) return null
    if (d < 1 || d > 31) return null
    return try {
        Date(year, m, d)
    } catch (e: IllegalArgumentException) {
        null
    }
}

/** Добавление проверки: название, сумма и сегодняшний день. */
@Composable
private fun AddCheck(today: Date) {
    var title by remember { mutableStateOf("") }
    var amountText by remember { mutableStateOf("") }
    val amount = parseRubText(amountText)
    Column(Modifier.fillMaxWidth().padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        KitTitle("Добавить проверку")
        OpLabel("Название")
        CheckField(title, "whatif-title", "Название проверки") { title = it }
        OpLabel("Сумма, ₽")
        CheckField(amountText, "whatif-amount", "Сумма проверки", number = true) { amountText = it }
        OpNote("День проверки сегодняшний: " + checkDay(today) + ".")
        KitButton(
            "Добавить",
            Modifier.testTag("whatif-add"),
            enabled = amount != null && title.isNotBlank(),
            onClick = {
                Checks.add(
                    PlannedCheck(
                        id = nextCheckId(Checks.items),
                        title = title.trim(),
                        amount = amount ?: return@KitButton,
                        date = today,
                        kind = PlannedKind.SPEND,
                    ),
                )
                title = ""
                amountText = ""
            },
        )
    }
}

/** Поле листа: своё, потому что поля формы записи заняты суммой и клавиатурой. */
@Composable
private fun CheckField(
    value: String,
    tag: String,
    description: String,
    number: Boolean = false,
    onChange: (String) -> Unit,
) {
    BasicTextField(
        value = value,
        onValueChange = onChange,
        singleLine = true,
        textStyle = TextStyle(color = Kit.Text, fontSize = KitType.Body.sp),
        keyboardOptions = KeyboardOptions(
            keyboardType = if (number) KeyboardType.Decimal else KeyboardType.Text,
            imeAction = ImeAction.Done,
        ),
        cursorBrush = SolidColor(Kit.Accent),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = Kit.Touch)
            .background(Kit.SurfaceHigh, RoundedCornerShape(Kit.RadiusSmall))
            .padding(horizontal = 12.dp, vertical = 12.dp)
            .testTag(tag)
            .semantics { contentDescription = description },
    )
}

/** День проверки двумя знаками: 15.12.26. */
internal fun checkDay(d: Date): String {
    fun two(v: Int): String = v.toString().padStart(2, '0')
    return two(d.d) + "." + two(d.m) + "." + two(d.y % 100)
}

/** Номер новой проверки: следующий свободный, чтобы строки списка не сталкивались. */
internal fun nextCheckId(items: List<PlannedCheck>): String {
    val taken = items.mapNotNull { it.id.removePrefix("c").toIntOrNull() }.toSet()
    var n = 1
    while (n in taken) n++
    return "c" + n
}
