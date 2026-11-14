package com.wolfpaw.consigliere

import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import com.wolfpaw.consigliere.core.*
import com.wolfpaw.consigliere.ui.*
import kotlin.test.Test
import kotlin.test.assertEquals

/** Задача №39: долгое нажатие на кнопку набора и перетаскивание меняют порядок, порядок попадает в профиль. */
class PlanDragTest {
    @Test fun longPressDragReordersSets() {
        val model = AppModel(null, { Demo.today }, Demo.profile.copy(demo = false))
        val ui = UiState(tab = 1)
        val scene = ImageComposeScene(780, 1688, Density(2f)) { App(model, ui) }
        try {
            var t = 0L
            fun frame() { scene.render(t * 1_000_000) }
            frame()
            // Кнопка «На жизнь» — вторая в ряду (по умолчанию «Все», «На жизнь», «Кредиты»…), центр около (237, 156) px.
            val y = 156f
            scene.sendPointerEvent(PointerEventType.Press, Offset(237f, y), timeMillis = t)
            repeat(8) { t += 100; frame(); Thread.sleep(100) }
            var x = 237f
            repeat(12) { x += 20f; t += 16; scene.sendPointerEvent(PointerEventType.Move, Offset(x, y), timeMillis = t); frame() }
            t += 16
            scene.sendPointerEvent(PointerEventType.Release, Offset(x, y), timeMillis = t); frame()
            assertEquals(listOf("all", "loans", "life", "savings", "capital", "income"), model.profile.planSetOrder)
        } finally { scene.close() }
    }
}
