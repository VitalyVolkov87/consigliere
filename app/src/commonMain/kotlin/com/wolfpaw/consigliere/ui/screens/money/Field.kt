package com.wolfpaw.consigliere.ui.screens.money

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitText
import com.wolfpaw.consigliere.ui.kit.KitTextInput
import com.wolfpaw.consigliere.ui.kit.KitType
import com.wolfpaw.consigliere.ui.kit.kitInputBox

/**
 * Поле листа: подпись и ввод. Живёт в пакете листов «Денег», им пользуется и лист профилей.
 *
 * Раньше стояло в листе сценариев. Сценарии удалены волной 221 (слова владельца 09.12),
 * а поле осталось нужным, поэтому переехало отдельным файлом без смены пакета.
 */
@Composable
internal fun Field(
    label: String,
    value: String,
    tag: String,
    description: String,
    keyboard: KeyboardType = KeyboardType.Decimal,
    onChange: (String) -> Unit,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        KitText(label, color = Kit.Muted, size = KitType.Label)
        KitTextInput(
            value = value,
            onValueChange = onChange,
            textStyle = TextStyle(color = Kit.Text, fontSize = KitType.Emphasis.sp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = Kit.Touch)
                .kitInputBox()
                .testTag(tag)
                .semantics { contentDescription = description },
        )
    }
}
