package com.wolfpaw.consigliere.ui.kit

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
internal fun OverviewPanel(title: String, amount: String, caption: String, negative: Boolean = false) {
    val scale = androidx.compose.ui.platform.LocalDensity.current.fontScale
    Column(Modifier.fillMaxWidth().background(
        Brush.linearGradient(listOf(Kit.PeriodBg, Kit.PeriodEnd)), RoundedCornerShape(Kit.RadiusBig))
        .padding(Kit.Space16), verticalArrangement = Arrangement.spacedBy(Kit.Space4)) {
        KitText(title, color = Kit.PeriodText, size = KitType.Emphasis, weight = FontWeight.SemiBold)
        KitText(amount, color = if (negative) Kit.CurrentPeriodDanger else Kit.OnPeriodGood,
            size = moneyAmountSp(if (amount.length < 15) 31f else 25f, scale), weight = FontWeight.Bold)
        KitText(caption, color = Kit.PeriodMuted, size = KitType.Body)
    }
}

@Composable
internal fun MenuLine(
    icon: KitIcon, title: String, detail: String, tag: String,
    tint: androidx.compose.ui.graphics.Color = Kit.Accent,
    click: () -> Unit,
) {
    Row(Modifier.fillMaxWidth().heightIn(min = Kit.Touch).accessibleClick(click, title + ". " + detail)
        .padding(vertical = Kit.Space8).testTag(tag),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Kit.Space12)) {
        Box(Modifier.size(40.dp).background(tint.copy(alpha = 0.12f), RoundedCornerShape(Kit.RadiusSmall)),
            contentAlignment = Alignment.Center) { KitIconView(icon, tint, 21.dp) }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Kit.Space4)) {
            KitText(title, weight = FontWeight.SemiBold, size = KitType.Title)
            KitText(detail, color = Kit.Muted, size = KitType.Label)
        }
        KitChevron()
    }
}

@Composable
internal fun RevealSection(title: String, tag: String, value: String? = null, initial: Boolean = false,
    content: @Composable () -> Unit) {
    var expanded by remember(tag) { mutableStateOf(initial) }
    KitCard {
        KitRow(title, Modifier.testTag(tag), value = value, expanded = expanded, onClick = { expanded = !expanded })
        if (expanded) content()
    }
}
