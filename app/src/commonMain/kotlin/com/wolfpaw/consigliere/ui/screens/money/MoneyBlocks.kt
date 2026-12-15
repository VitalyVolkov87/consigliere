package com.wolfpaw.consigliere.ui.screens.money

import com.wolfpaw.consigliere.ui.kit.KitType
import com.wolfpaw.consigliere.ui.kit.KitTextInput
import com.wolfpaw.consigliere.ui.kit.kitInputBox
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitCard
import com.wolfpaw.consigliere.ui.kit.KitLabel
import com.wolfpaw.consigliere.ui.kit.accessibleClick
import com.wolfpaw.consigliere.ui.kit.fontStepOf
import androidx.compose.foundation.layout.heightIn

/**
 * Мелкие блоки экрана «Деньги»: заголовок раздела, строка «подпись и число» и поле ввода.
 *
 * Строка и число сами подстраиваются под размер шрифта: при крупном шрифте подпись встаёт над числом,
 * поэтому сумма не уезжает за край экрана. Число подбирает кегль под свободную ширину.
 */

/** Заголовок раздела внутри карточки. */
/** Строка «подпись и число». Нажатие объясняет, откуда число. */
@Composable
fun MoneyRow(
    label: String,
    value: String,
    tag: String,
    caption: String? = null,
    valueColor: Color = Kit.Text,
    onClick: (() -> Unit)? = null,
) {
    val stacked = fontStepOf(LocalDensity.current.fontScale).isBig
    val description = listOfNotNull(label, value, caption).joinToString(", ")
    Column(
        Modifier
            .fillMaxWidth()
            .then(
                if (onClick != null) {
                    Modifier.heightIn(min = com.wolfpaw.consigliere.ui.kit.Kit.Touch)
                        .accessibleClick(onClick, description)
                } else {
                    Modifier.semantics(mergeDescendants = true) { contentDescription = description }
                },
            )
            .testTag(tag)
            .padding(vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        if (stacked) {
            Text(label, color = Kit.Muted, fontSize = KitType.Body.sp)
            Text(value, color = valueColor, fontSize = 18.sp, fontWeight = FontWeight.Medium)
        } else {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(label, color = Kit.Muted, fontSize = KitType.Body.sp, modifier = Modifier.weight(1f, fill = false))
                Text(value, color = valueColor, fontSize = KitType.Emphasis.sp, fontWeight = FontWeight.Medium)
            }
        }
        if (caption != null) Text(caption, color = Kit.Muted, fontSize = KitType.Small.sp)
    }
}

/** Поле ввода с подписью и подсказкой. Ошибка ввода показывается словами под полем, окно не блокирует. */
@Composable
fun MoneyField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    tag: String,
    hint: String? = null,
    /**
     * Действие внутри рамки справа: календарь, стрелка или сброс. Поле остаётся текстовым,
     * отдельной кнопки рядом нет (слова владельца 12.12, `B-517`).
     */
    trailing: (@Composable () -> Unit)? = null,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        KitLabel(label)
        Box(
            Modifier.heightIn(min = Kit.Touch).kitInputBox(),
            contentAlignment = Alignment.CenterStart,
        ) {
            KitTextInput(
                value = value,
                onValueChange = onValueChange,
                textStyle = TextStyle(color = Kit.Text, fontSize = KitType.Big.sp),
                modifier = Modifier
                    .fillMaxWidth()
                    // Место под значок освобождается всегда: текст не заезжает под него.
                    .padding(end = if (trailing == null) 0.dp else Kit.Touch)
                    .testTag(tag)
                    .semantics { contentDescription = label },
            )
            if (trailing != null) {
                Box(Modifier.align(Alignment.CenterEnd)) { trailing() }
            }
        }
        if (hint != null) Text(hint, color = Kit.Muted, fontSize = KitType.Small.sp)
    }
}
