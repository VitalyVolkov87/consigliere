package com.wolfpaw.consigliere.ui.wizard

import com.wolfpaw.consigliere.ui.kit.KitType
import com.wolfpaw.consigliere.ui.kit.accessibleClick
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitIcon
import com.wolfpaw.consigliere.ui.kit.KitIconView
import com.wolfpaw.consigliere.ui.kit.KitButton
import com.wolfpaw.consigliere.ui.kit.KitText
import com.wolfpaw.consigliere.ui.kit.KitField
import com.wolfpaw.consigliere.ui.kit.countTyping
import com.wolfpaw.consigliere.ui.kit.labelMaxLines
import com.wolfpaw.consigliere.ui.kit.labelWraps
import com.wolfpaw.consigliere.ui.kit.dayTyping
import com.wolfpaw.consigliere.ui.kit.moneyTyping
import com.wolfpaw.consigliere.ui.kit.percentTyping

/**
 * Поля мастера: подпись сверху, ввод снизу, тонкая линия под ним. Свои, а не из `Kit`, потому что мастер
 * правит только он, а `Kit` общий для всех экранов.
 *
 * У каждого поля есть [tag] и подпись для чтения с экрана: мастер проходится вслепую одним пальцем.
 */

/**
 * Поле мастера это поле кита: подпись, единица в строке подписи, значение, линия.
 * Своей копии у мастера больше нет: поле в двух видах и знак ₽ в чужой колонке были бедой ревью 28.11.
 */
@Composable
internal fun WizardField(
    label: String,
    value: String,
    tag: String,
    modifier: Modifier = Modifier,
    numeric: Boolean = false,
    big: Boolean = false,
    suffix: String? = null,
    placeholder: String = "",
    onValueChange: (String) -> Unit,
) {
    KitField(
        label = label,
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        unit = suffix,
        placeholder = placeholder,
        big = big,
        numeric = numeric,
        tag = tag,
    )
}

/**
 * Кнопка мастера это кнопка кита. [description] нужна там, где видимый текст короче смысла:
 * например у стрелки дня видно «‹», а вслух звучит «Днём раньше».
 */
@Composable
internal fun WizardButton(
    text: String,
    tag: String,
    modifier: Modifier = Modifier,
    primary: Boolean = true,
    wide: Boolean = false,
    description: String = text,
    onClick: () -> Unit,
) {
    KitButton(
        text = text,
        modifier = modifier.testTag(tag),
        secondary = !primary,
        fullWidth = wide,
        description = description,
        onClick = onClick,
    )
}

/** Маленькая ссылка в строке: «Убрать», «Ещё счёт». Не отвлекает от главного действия. */
@Composable
internal fun WizardLink(
    text: String,
    tag: String,
    color: Color = Kit.Accent,
    onClick: () -> Unit,
) {
    KitText(
        text,
        color = color,
        size = KitType.Emphasis,
        modifier = Modifier.accessibleClick({ onClick() }, text),
    )
}

/** Выбор из двух-трёх видов: нажал и видно, что выбрано. */
@Composable
internal fun RowScope.WizardChoice(
    title: String,
    selected: Boolean,
    tag: String,
    icon: KitIcon,
    hint: String? = null,
    /** Полное имя для диктора, когда на кнопке стоит короткое (`B-315`). */
    talk: String? = null,
    onClick: () -> Unit,
) = ChoiceBody(Modifier.weight(1f), title, selected, tag, icon, hint, talk, onClick)

/**
 * Тот же выбор во всю ширину. Нужен там, где название вида длинное: в половину ряда
 * «Дифференцированный» не влезал и обрезался многоточием, а решать по обрезанному слову нельзя.
 */
@Composable
internal fun WizardChoiceWide(
    title: String,
    selected: Boolean,
    tag: String,
    icon: KitIcon,
    hint: String? = null,
    talk: String? = null,
    onClick: () -> Unit,
) = ChoiceBody(Modifier.fillMaxWidth(), title, selected, tag, icon, hint, talk, onClick)

@Composable
private fun ChoiceBody(
    modifier: Modifier,
    title: String,
    selected: Boolean,
    tag: String,
    icon: KitIcon,
    hint: String?,
    talk: String?,
    onClick: () -> Unit,
) {
    Row(
        modifier
            .heightIn(min = 56.dp)
            .background(
                if (selected) Kit.Selected else Kit.SurfaceHigh,
                RoundedCornerShape(Kit.RadiusSmall),
            )
            .accessibleClick({ onClick() }, (talk ?: title) + if (selected) ", выбрано" else "")
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        KitIconView(icon, if (selected) Kit.Accent else Kit.Muted, 18.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            val scale = androidx.compose.ui.platform.LocalDensity.current.fontScale
            // Решение владельца 05.12 (`B-315`, `B-316`): на обычном шрифте название одной строкой,
            // иначе «Каждый месяц» рвался на «Кажды» и «й», а кнопки ряда выходили разной высоты.
            KitText(
                title,
                color = if (selected) Kit.Text else Kit.Muted,
                size = KitType.Body,
                weight = if (selected) FontWeight.Medium else null,
                maxLines = labelMaxLines(scale),
                overflow = TextOverflow.Ellipsis,
            )
            if (hint != null) {
                KitText(
                    hint,
                    color = Kit.Faint,
                    size = KitType.Caption,
                    lineHeight = 14f,
                    maxLines = if (labelWraps(scale)) 2 else 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (selected) KitIconView(KitIcon.CHECK, Kit.Accent, 14.dp, stroke = 2.2f)
    }
}

/** Ряд чипов с отступами: вид счёта или другое короткое решение. */
@Composable
internal fun WizardChips(content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        content = content,
    )
}

/** Пояснение под полем: почему поле не обязательно или что будет, если его не заполнить. */
@Composable
internal fun WizardNote(text: String, modifier: Modifier = Modifier, color: Color = Kit.Muted) {
    KitText(text, modifier = modifier, color = color, size = KitType.Label, lineHeight = KitType.NoteLine)
}

/**
 * Отметка: нажал и видно, что выбрано. Настоящий флажок, а не переключатель (замечание 1.13):
 * человек отмечает одно свойство, а не выбирает из двух.
 */
@Composable
internal fun WizardCheck(
    text: String,
    checked: Boolean,
    tag: String,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = Kit.Touch)
            .accessibleClick({ onCheckedChange(!checked) }, if (checked) "$text, отмечено" else "$text, не отмечено"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier
                .size(20.dp)
                .background(if (checked) Kit.Cobalt else Kit.SurfaceHigh, RoundedCornerShape(Kit.RadiusTick)),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) KitIconView(KitIcon.CHECK, Kit.OnCobalt, 14.dp, stroke = 2.2f)
        }
        KitText(text, color = if (checked) Kit.Text else Kit.Muted, size = KitType.Emphasis)
    }
}

// ---------------------------------------------------------------------------------------------
// Фильтры ввода: одно правило на всё приложение, живёт в ките
// ---------------------------------------------------------------------------------------------

/** В поле суммы только цифры и один разделитель, разряды разделяются узким пробелом. */
internal fun moneyInput(text: String): String = moneyTyping(text)

/** Проценты: цифры и один разделитель, до двух знаков после запятой. */
internal fun percentInput(text: String): String = percentTyping(text)

/** День месяца: не больше двух цифр. */
internal fun dayInput(text: String): String = dayTyping(text)

/** Счётное поле: дни цикла, месяцы льготы. Четырёх цифр хватает с запасом. */
internal fun countInput(text: String): String = countTyping(text)
