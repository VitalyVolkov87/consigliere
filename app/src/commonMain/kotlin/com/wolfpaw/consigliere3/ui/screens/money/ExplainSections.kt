package com.wolfpaw.consigliere3.ui.screens.money

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.wolfpaw.consigliere3.ui.kit.Kit
import com.wolfpaw.consigliere3.ui.kit.KitText
import com.wolfpaw.consigliere3.ui.kit.KitType

/**
 * Какой раздел листа «Из чего состоит сумма» нажали (решение владельца 02.12, пункт 7, ответ «Б»).
 *
 * [BOTH] значит нажали значок «как посчитано» в шапке карточки: видны оба раздела, ни один
 * не подсвечен. Раньше нажатие на сумму периода при невыбранном периоде открывало лист месяца,
 * потому что колбэк не знал, куда нажали.
 */
internal enum class ExplainTarget { MONTH, PART, BOTH }

/**
 * Раздел листа: заголовок и строки. Нажатый раздел залит подложкой выбора, чтобы человек видел,
 * про что он спросил, и рядом сразу читал второе число.
 */
@Composable
internal fun ExplainSection(
    title: String,
    pressed: Boolean,
    tag: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(if (pressed) Kit.Selected else Color.Transparent, RoundedCornerShape(Kit.RadiusSmall))
            .padding(10.dp)
            .testTag(tag),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        KitText(
            title,
            color = if (pressed) Kit.Accent else Kit.Muted,
            size = KitType.Label,
            weight = FontWeight.Bold,
        )
        content()
    }
}
