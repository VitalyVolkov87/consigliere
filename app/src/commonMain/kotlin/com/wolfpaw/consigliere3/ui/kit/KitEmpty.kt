package com.wolfpaw.consigliere3.ui.kit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/**
 * Пустое состояние: шляпа знака и слова, которые объясняют, что тут будет.
 *
 * Пустой экран без единого слова читается как поломка, поэтому пустое состояние это
 * шляпа и одна фраза по делу. Знак знакомый: та же шляпа стоит в уведомлениях приложения.
 */
@Composable
fun KitEmpty(text: String, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxWidth().padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        BrandHat(40.dp)
        KitText(
            text,
            color = Kit.Muted,
            size = KitType.Label,
            lineHeight = KitType.NoteLine,
            align = TextAlign.Center,
        )
    }
}
