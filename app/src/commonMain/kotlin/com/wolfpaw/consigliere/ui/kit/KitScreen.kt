package com.wolfpaw.consigliere.ui.kit

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Каркас экрана: шапка с заголовком и «Назад», одна прокрутка, нижняя панель.
 *
 * Один каркас на всё приложение, чтобы экраны не строили шапку каждый по-своему: до 28.11
 * шапку отдельно рисовали «Деньги», «План», «Цели», «Данные», мастер и каждый лист.
 * Возврат на предыдущий уровень это кнопка «Назад» 48 dp в шапке и системная кнопка телефона:
 * обе снимают один уровень навигации (`Nav.kt`, `BackLevel`).
 *
 * [scroll] выключается там, где экран показывает свой ленивый список (лента месяца).
 * [bottom] это нижняя панель: главное действие экрана, всегда на одном месте.
 *
 * [compact] убирает шапку с заголовком и «Назад». Нужен там, где на экране открыта клавиатура
 * и высоты мало: на 320 при шрифте 2,0 и в альбоме 900 на 411 шапка занимала половину видимого
 * места, и поле с кнопкой «Записать» уезжали вверх (`B-186`). Возвращается вместе с клавиатурой.
 *
 * Просвет между шапкой и первым блоком берётся из кита (`Kit.BlockGap`), а не задаётся листом:
 * до 01.12 листы начинали содержимое вплотную к шапке, а полосные экраны с 4 или 6 dp (`B-214`).
 */
@Composable
fun KitScreen(
    title: String,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    backLabel: String = "Назад",
    action: (@Composable () -> Unit)? = null,
    bottom: (@Composable () -> Unit)? = null,
    scroll: Boolean = true,
    spacing: Dp = Kit.BlockGap,
    compact: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier.fillMaxSize().background(Kit.Bg)) {
        if (!compact) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = Kit.Touch + Kit.Space8)
                    .padding(horizontal = Kit.ScreenPad),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Kit.Space4),
            ) {
                if (onBack != null) KitIconButton(KitIcon.LEFT, backLabel, onClick = onBack)
                KitText(
                    title,
                    modifier = Modifier.weight(1f).padding(start = if (onBack == null) Kit.Space4 else 0.dp),
                    size = KitType.Big,
                    weight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                    maxLines = 2,
                )
                action?.invoke()
            }
        }
        val body = @Composable {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Kit.ScreenPad, vertical = Kit.BlockGap),
                verticalArrangement = Arrangement.spacedBy(spacing),
            ) { content() }
        }
        if (scroll) {
            Column(
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = Kit.ScreenPad),
            ) { body() }
        } else {
            Box(Modifier.weight(1f)) { body() }
        }
        if (bottom != null) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .background(Kit.Bg)
                    .padding(horizontal = Kit.ScreenPad, vertical = Kit.Space8),
            ) { bottom() }
        }
    }
}

/** Разделитель под шапкой: тонкая линия во всю ширину, когда шапка отделена от содержимого. */
@Composable
fun KitHeaderLine() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(Kit.Line))
}

/**
 * Полоса над содержимым экрана: шапка месяца, наборы плана, части «Данных».
 *
 * Полоса это тот же блок с точки зрения расстояний: от неё до первого блока ровно столько же,
 * сколько между блоками (`Kit.BlockGap`). Поэтому просвет стоит здесь, в ките, а не в каждом
 * экране своим числом: до 01.12 на «Деньгах» было 4 dp, на «Плане» 6, на «Данных» 4, а в листах
 * ноль (`B-214`). Внутри полосы экран сам решает про свои поля и прокрутку.
 */
@Composable
fun KitStrip(modifier: Modifier = Modifier, compact: Boolean = false, content: @Composable () -> Unit) {
    val gap = if (compact) Modifier else Modifier.padding(bottom = Kit.BlockGap)
    Box(modifier.fillMaxWidth().then(gap)) { content() }
}
