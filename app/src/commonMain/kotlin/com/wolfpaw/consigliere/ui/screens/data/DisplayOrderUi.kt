package com.wolfpaw.consigliere.ui.screens.data

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.wolfpaw.consigliere.core.model.reorderDisplaySubset
import com.wolfpaw.consigliere.core.model.withDisplayOrder
import com.wolfpaw.consigliere.ui.AppState
import com.wolfpaw.consigliere.ui.kit.DragHandle

/** Промежуток между строками внутри карточки: тот же, что verticalArrangement у KitCard. */
private val RowGap = 8.dp

/**
 * Строка списка с ручкой ≡ слева (слова владельца 17.12, `B-585`).
 *
 * Шаг перетаскивания равен высоте этой строки плюс промежуток между строками: тянуть можно
 * на несколько строк за раз. Содержимое строки остаётся прежним, ручка только добавляет
 * место 48 dp слева.
 */
@Composable
internal fun DragRow(
    title: String,
    index: Int,
    tag: String,
    onMove: (Int) -> Unit,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    var rowHeight by remember { mutableStateOf(0) }
    val stepPx = if (rowHeight > 0) {
        rowHeight + with(density) { RowGap.roundToPx() }
    } else {
        with(density) { 56.dp.toPx() }
    }
    Row(
        Modifier.fillMaxWidth().onSizeChanged { rowHeight = it.height },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DragHandle(title, index, stepPx.toFloat(), tag = tag) { delta -> onMove(delta) }
        Box(Modifier.weight(1f)) { content() }
    }
}

/**
 * Сохранить новый порядок списка [key]: [fullIds] это весь список по порядку, [subsetIds]
 * тянущаяся часть по порядку. Обычный список передаёт один и тот же список дважды; у кредитных
 * карт подмножество карт двигается среди всех счетов, не сдвигая чужие строки.
 */
internal fun reorderDisplayList(
    state: AppState,
    key: String,
    fullIds: List<String>,
    index: Int,
    delta: Int,
    subsetIds: List<String> = fullIds,
) {
    val next = reorderDisplaySubset(fullIds, subsetIds, index, delta)
    if (next == fullIds) return
    state.edit { p -> p.withDisplayOrder(key, next) }
}
