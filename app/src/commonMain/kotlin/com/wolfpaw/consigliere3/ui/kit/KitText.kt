package com.wolfpaw.consigliere3.ui.kit

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp

/**
 * Текст кита: единственное место, где кегль берётся числом.
 *
 * Экран выбирает размер из [KitType] и цвет из [Kit], а не пишет `fontSize = 17.sp`.
 * Правило держит `ViewRulesTest`: файл вида вне кита с числовым кеглем ломает прогон.
 */
@Composable
fun KitText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Kit.Text,
    size: Float = KitType.Body,
    weight: FontWeight? = null,
    maxLines: Int = Int.MAX_VALUE,
    lineHeight: Float? = null,
    align: TextAlign = TextAlign.Start,
    softWrap: Boolean = true,
    overflow: TextOverflow = TextOverflow.Clip,
) {
    if (weight == null && lineHeight == null && align == TextAlign.Start) {
        Text(
            text, modifier = modifier, color = color, fontSize = size.sp, maxLines = maxLines,
            softWrap = softWrap, overflow = overflow,
        )
    } else {
        Text(
            text,
            modifier = modifier,
            color = color,
            fontSize = size.sp,
            fontWeight = weight,
            maxLines = maxLines,
            lineHeight = (lineHeight ?: size).sp,
            textAlign = align,
            softWrap = softWrap,
            overflow = overflow,
        )
    }
}
