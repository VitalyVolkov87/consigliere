package com.wolfpaw.consigliere3.ui.screens.money

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wolfpaw.consigliere3.ui.kit.Kit
import com.wolfpaw.consigliere3.ui.kit.KitButton
import com.wolfpaw.consigliere3.ui.kit.KitIcon
import com.wolfpaw.consigliere3.ui.kit.KitIconView
import com.wolfpaw.consigliere3.ui.kit.KitSheet
import com.wolfpaw.consigliere3.ui.kit.KitText
import com.wolfpaw.consigliere3.ui.kit.KitTitle
import com.wolfpaw.consigliere3.ui.kit.KitType

/**
 * Плитка предупреждения с действием (решение владельца 01.12, `B-217`).
 *
 * `[СЛОВА]` «в предупреждениях просто текст, что нужно сделать». Теперь у каждой плитки своё
 * действие: перевести деньги, посмотреть расчёт или привязать записи к счетам. Решение принимается
 * на месте, а не после похода по разделам.
 *
 * Одна плитка это значок, название, одна строка с числом и кнопка. Кнопка одна: два действия
 * в предупреждении читались бы как выбор, которого нет.
 */
@Composable
internal fun WarnTile(
    icon: KitIcon,
    title: String,
    value: String,
    action: String,
    tag: String,
    talk: String,
    onAction: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(KitSheet.Account, RoundedCornerShape(Kit.Radius))
            .testTag(tag)
            .padding(Kit.Space12),
        verticalArrangement = Arrangement.spacedBy(Kit.Space8),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Kit.Space8)) {
            KitIconView(icon, Kit.Warn, 18.dp)
            KitTitle(title, Modifier.weight(1f))
        }
        if (value.isNotBlank()) {
            KitText(value, color = Kit.Soft, size = KitType.Label, lineHeight = KitType.NoteLine)
        }
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
            KitButton(
                action,
                Modifier.testTag(tag + "-action"),
                secondary = true,
                small = true,
                description = talk,
            ) { onAction() }
        }
    }
}
