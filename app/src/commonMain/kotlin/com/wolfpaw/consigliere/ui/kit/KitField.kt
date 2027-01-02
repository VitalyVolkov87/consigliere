package com.wolfpaw.consigliere.ui.kit

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Одна рамка для всех полей ввода: фон, линия и поля внутри.
 *
 * Слова владельца 04.12: поле суммы в форме цели было без рамки, все поля для ввода сумм
 * должны выглядеть одинаково. Поэтому рамка живёт в ките, а не в каждой форме.
 */
fun Modifier.kitInputBox(): Modifier = this
    .fillMaxWidth()
    .heightIn(min = Kit.Touch)
    .background(Kit.Bg, RoundedCornerShape(Kit.RadiusSmall))
    .border(1.dp, Kit.Line, RoundedCornerShape(Kit.RadiusSmall))
    .padding(horizontal = 12.dp, vertical = 10.dp)
    // Текст стоит по центру поля: без этого при высоте касания 48 он прилипал к верху.
    .wrapContentHeight(Alignment.CenterVertically)

/**
 * Поле ввода кита: одно на всё приложение.
 *
 * Подпись сверху, единица измерения в конце строки подписи, ниже значение и линия.
 * Знак рубля стоит в строке подписи, а не после числа: иначе в паре полей «Сумма | День месяца»
 * он встаёт на месте числа соседа и поле читается как «₽ 10» (замечание ревью 28.11, пункт 3).
 *
 * Заглушка набирается тем же кеглем, что значение, но тише втрое: иначе «125 000» читается
 * как уже введённые деньги, а строкой ниже стоит «0 ₽» (пункт 5).
 *
 * Касание по всей площади поля ставит курсор: подпись и линия тоже нажимаются.
 */
@Composable
fun KitField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    unit: String? = null,
    placeholder: String = "",
    big: Boolean = false,
    numeric: Boolean = false,
    tag: String? = null,
    description: String? = null,
) {
    val size = if (big) KitType.Number else KitType.Title
    val focus = remember { FocusRequester() }
    val spoken = description ?: if (unit == null) label else "$label, $unit"
    // Значение и место курсора живут вместе. С одной строкой вместо TextFieldValue курсор
    // остаётся на старой позиции, и следующая цифра встаёт в середину: «50000» превращалось
    // в «50 007» (проверено на эмуляторе 28.11).
    var typed by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
    LaunchedEffect(value) {
        if (typed.text != value) typed = syncFieldValue(typed, value, numeric)
    }
    Column(
        modifier
            .fillMaxWidth()
            .heightIn(min = Kit.Touch)
            .clickable { focus.requestFocus() }
            .semantics { contentDescription = spoken },
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(top = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(label, color = Kit.Muted, fontSize = KitType.Label.sp)
            if (unit != null) Text(unit, color = Kit.Faint, fontSize = KitType.Label.sp)
        }
        Box(
            Modifier.heightIn(min = Kit.Touch).kitInputBox(),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (typed.text.isEmpty() && placeholder.isNotEmpty()) {
                Text(placeholder, color = Kit.Faint.copy(alpha = 0.55f), fontSize = size.sp)
            }
            BasicTextField(
                value = typed,
                onValueChange = { next ->
                    // Место курсора остаётся там, куда его поставил человек, и в числах тоже:
                    // правку 5 на 7 в середине «123 456,78» нельзя заставлять делать заново.
                    // Разряды пересобирает форматирование, а курсор переносится по числу знаков.
                    typed = next
                    onValueChange(next.text)
                },
                singleLine = true,
                textStyle = TextStyle(
                    color = Kit.Text,
                    fontSize = size.sp,
                    fontWeight = if (big) FontWeight.SemiBold else FontWeight.Normal,
                ),
                cursorBrush = SolidColor(Kit.Accent),
                keyboardOptions = KeyboardOptions(
                    keyboardType = if (numeric) KeyboardType.Decimal else KeyboardType.Text,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focus)
                    .then(if (tag == null) Modifier else Modifier.testTag(tag)),
            )
        }
    }
}

/**
 * Поле ввода без подписи: рамка и вид приходят от модификатора, место курсора хранится вместе
 * с текстом. Одна реализация на все формы, иначе в каждой появляется свой сброс курсора в конец.
 */
@Composable
fun KitTextInput(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    textStyle: TextStyle = TextStyle(color = Kit.Text, fontSize = 16.sp),
    singleLine: Boolean = true,
    numeric: Boolean = false,
    placeholder: String = "",
    imeAction: ImeAction = ImeAction.Default,
    acceptEdit: (String) -> Boolean = { true },
    onDone: (() -> Unit)? = null,
) {
    var typed by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
    LaunchedEffect(value) {
        if (typed.text != value) typed = syncFieldValue(typed, value, numeric)
    }
    Box {
        if (typed.text.isEmpty() && placeholder.isNotEmpty()) {
            Text(placeholder, color = Kit.Faint, fontSize = textStyle.fontSize)
        }
        BasicTextField(
            value = typed,
            onValueChange = { next ->
                if (!acceptEdit(next.text)) return@BasicTextField
                typed = next
                onValueChange(next.text)
            },
            singleLine = singleLine,
            textStyle = textStyle,
            cursorBrush = SolidColor(Kit.Accent),
            keyboardOptions = KeyboardOptions(
                keyboardType = if (numeric) KeyboardType.Decimal else KeyboardType.Text,
                imeAction = imeAction,
            ),
            keyboardActions = if (onDone == null) KeyboardActions.Default else KeyboardActions(onDone = { onDone() }),
            modifier = modifier,
        )
    }
}

/**
 * Курсор после форматирования числового поля: считаем значащие знаки до курсора (цифры, запятую,
 * точку и минус), затем находим место после того же их числа в новой строке. Так «123 4|56,7»
 * при замене 4 на 9 остаётся «123 9|56,7», а пробелы разрядов не уводят курсор в конец.
 */
internal fun significantPrefixLength(text: String, end: Int): Int =
    text.take(end.coerceIn(0, text.length)).count { isNumberSign(it) }

private fun isNumberSign(ch: Char): Boolean =
    ch.isDigit() || ch == ',' || ch == '.' || ch == '-' || ch == '\u2212'

internal fun caretAfterSignificant(formatted: String, count: Int): Int {
    var pos = 0
    var seen = 0
    while (pos < formatted.length && seen < count) {
        if (isNumberSign(formatted[pos])) seen++
        pos++
    }
    return pos
}

/** Те же значащие знаки строки без пробелов разрядов: форматирование их не меняет. */
internal fun sameNumberSigns(a: String, b: String): Boolean =
    a.filter(::isNumberSign) == b.filter(::isNumberSign)

/**
 * Синхронизируя поле со значением снаружи: если человек сам правил число и пришло только его
 * форматирование, курсор остаётся на своём месте по числу знаков; если значение сменили извне
 * (быстрая кнопка, выбор суммы), курсор идёт в конец.
 */
internal fun syncFieldValue(typed: TextFieldValue, value: String, numeric: Boolean): TextFieldValue {
    if (typed.text == value) return typed
    if (!numeric) return TextFieldValue(value, TextRange(value.length))
    return if (sameNumberSigns(typed.text, value)) {
        val count = significantPrefixLength(typed.text, typed.selection.end)
        TextFieldValue(value, TextRange(caretAfterSignificant(value, count)))
    } else {
        TextFieldValue(value, TextRange(value.length))
    }
}
