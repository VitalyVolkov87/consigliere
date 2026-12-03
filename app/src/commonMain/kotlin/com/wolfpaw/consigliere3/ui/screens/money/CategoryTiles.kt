package com.wolfpaw.consigliere3.ui.screens.money

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import com.wolfpaw.consigliere3.ui.categories.NO_CATEGORY
import com.wolfpaw.consigliere3.ui.categories.categoryColor
import com.wolfpaw.consigliere3.ui.categories.categoryGlyph
import com.wolfpaw.consigliere3.ui.kit.CategoryIcon
import com.wolfpaw.consigliere3.ui.kit.FontStep
import com.wolfpaw.consigliere3.ui.kit.Kit
import com.wolfpaw.consigliere3.ui.kit.KitText
import com.wolfpaw.consigliere3.ui.kit.KitType
import com.wolfpaw.consigliere3.ui.kit.accessibleClick
import com.wolfpaw.consigliere3.ui.kit.fontStepOf

/** Ширина здесь уже без полей страницы. */
internal fun categoryColumns(widthDp: Float, fontScale: Float): Int {
    val widthLimit = when {
        widthDp >= 336f -> 4
        widthDp >= 240f -> 3
        widthDp >= 144f -> 2
        else -> 1
    }
    val fontLimit = when (fontStepOf(fontScale)) {
        FontStep.HUGE -> 2
        FontStep.BIG -> 3
        FontStep.NORMAL -> 4
    }
    return minOf(widthLimit, fontLimit)
}

/**
 * Подпись выбранной категории: полное имя словами над сеткой.
 *
 * Плитка при 320 dp и кегле 2,0 сокращает длинное слово до «Благотвор…», а лист должен называть
 * выбранное целиком: и глазами, и диктором (`B-188`). Пустая строка это «Без категории».
 */
internal fun selectedCategoryText(selected: String): String {
    val name = selected.trim()
    return "Выбрано: " + if (name.isEmpty()) NO_CATEGORY else name
}

/**
 * Что делает касание плитки категории (решение владельца 01.12, `B-222`).
 *
 * Повторное касание выбранной категории снимает выбор: без категории остаётся выбором, а не только
 * отдельной плиткой «Без категории». Касание по пустой строке это и есть «Без категории».
 */
internal fun categoryPick(selected: String, tapped: String): String =
    if (tapped == selected) "" else tapped

@Composable
internal fun CategoryTiles(
    names: List<String>,
    selected: String,
    tagPrefix: String,
    onPick: (String) -> Unit,
) {
    val density = LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = categoryColumns(maxWidth.value, density.fontScale)
        val gapPx = with(density) { Kit.Space8.roundToPx() }
        val cellWidth = (constraints.maxWidth - gapPx * (columns - 1)) / columns
        val labelWidthPx = (cellWidth - gapPx * 2).coerceAtLeast(0)
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Kit.Space8)) {
            names.distinct().chunked(columns).forEach { row ->
                Row(
                    Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(Kit.Space8),
                ) {
                    row.forEach { name ->
                        CategoryTile(name, selected, tagPrefix, Modifier.weight(1f), labelWidthPx, onPick)
                    }
                    repeat(columns - row.size) { Box(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun CategoryTile(
    name: String,
    selected: String,
    tagPrefix: String,
    modifier: Modifier,
    labelWidthPx: Int,
    onPick: (String) -> Unit,
) {
    val none = name == NO_CATEGORY
    val on = if (none) selected.isBlank() else selected == name
    val shape = RoundedCornerShape(Kit.RadiusSmall)
    val weight = if (on) FontWeight.Bold else FontWeight.Normal
    // Подпись всегда одна строка (решение владельца 01.12, `B-220`): до волны 108 длинное имя
    // переносилось по пробелу на две строки, и плитки в одном ряду стояли разной высоты.
    // Широкое слово сокращает сам Text многоточием.
    Column(
        modifier
            .heightIn(min = Kit.CategoryTileMin)
            .fillMaxHeight()
            .background(if (on) Kit.Selected else Kit.SurfaceHigh, shape)
            .then(if (on) Modifier.border(Kit.SelectionStroke, Kit.Accent, shape) else Modifier)
            .testTag(tagPrefix + "-" + if (none) "none" else name)
            .accessibleClick(
                { onPick(categoryPick(selected, if (none) "" else name)) },
                "Категория " + name + if (on) ", выбрано. Повторное касание снимает выбор" else "",
            )
            .padding(horizontal = Kit.Space8, vertical = Kit.Space8),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Kit.Space4, Alignment.CenterVertically),
    ) {
        CategoryIcon(categoryGlyph(name), categoryColor(name), Kit.CategoryTileIcon, label = name)
        KitText(
            name,
            color = if (on) Kit.Text else Kit.Soft,
            size = KitType.Caption,
            lineHeight = KitType.CaptionLine,
            weight = weight,
            maxLines = 1,
            align = TextAlign.Center,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
