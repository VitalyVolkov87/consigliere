package com.wolfpaw.consigliere.ui.kit

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import kotlin.math.roundToInt

/**
 * Ручка перетаскивания строки списка: ≡ слева от названия (`B-363`, `B-585`).
 *
 * Тянуть можно вверх или вниз на несколько строк: смещение делится на шаг строки (высота
 * строки плюс промежуток), и на отпускании строка встаёт на новое место. Последний обработчик
 * берётся через [rememberUpdatedState]: после первой перестановки следующий жест двигает уже
 * новую строку, а не прежнюю. Диктор двигает строку действиями «Поднять выше» и «Опустить ниже».
 */
@Composable
fun DragHandle(
    title: String,
    index: Int,
    stepPx: Float,
    tag: String = "order-handle-" + index,
    onMove: (Int) -> Unit,
) {
    val latestOnMove by rememberUpdatedState(onMove)
    val latestStepPx by rememberUpdatedState(stepPx)
    var dragging by remember { mutableStateOf(false) }
    var offset by remember { mutableStateOf(0f) }
    Box(
        Modifier
            .size(Kit.Touch)
            .background(if (dragging) Kit.Selected else Kit.Surface)
            .testTag(tag)
            .semantics {
                contentDescription = "Перетащить «" + title + "»: выше или ниже"
                customActions = listOf(
                    CustomAccessibilityAction("Поднять выше") { onMove(-1); true },
                    CustomAccessibilityAction("Опустить ниже") { onMove(1); true },
                )
            }
            .pointerInput(index) {
                detectDragGestures(
                    onDragStart = { dragging = true; offset = 0f },
                    onDrag = { change, amount ->
                        change.consume()
                        offset += amount.y
                    },
                    onDragEnd = {
                        dragging = false
                        val steps = (offset / latestStepPx).roundToInt()
                        if (steps != 0) latestOnMove(steps)
                        offset = 0f
                    },
                    onDragCancel = { dragging = false; offset = 0f },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        KitTitle("≡", Modifier.clearAndSetSemantics { })
    }
}
