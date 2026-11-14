package com.wolfpaw.consigliere

import androidx.compose.runtime.Composable
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import com.wolfpaw.consigliere.core.*
import com.wolfpaw.consigliere.ui.*
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import kotlin.test.Test

/** Снимки задачи №9: альбомный «План» 844×390 dp (плотность 2), макеты 3.05 и 3.04. */
class LandscapeShotsTest {
    private val out = File("build/shots").apply { mkdirs() }

    private fun shot(name: String, content: @Composable () -> Unit) {
        val scene = ImageComposeScene(1688, 780, Density(2f), content = content)
        try {
            scene.render(0)
            scene.render(500_000_000)
            val img = scene.render(1_000_000_000)
            File(out, "$name.png").writeBytes(img.encodeToData(EncodedImageFormat.PNG)!!.bytes)
        } catch (e: Throwable) {
            File(out, "$name.error.txt").writeText(e.stackTraceToString())
        } finally { scene.close() }
    }

    private fun model() = AppModel(null, { Demo.today }, Demo.profile.copy(demo = false))

    @Test fun shots() {
        // Набор «Все»: 11 столбцов, колонка месяцев слева, нижней панели нет.
        shot("LandscapeAll") { App(model(), UiState(tab = 1).also { it.planSet = 1 }) }
        // Прокрутка вбок: месяцы закреплены, видны правые столбцы.
        // Прокрутка ровно на два столбца (2 × 88 dp × 2): левый столбец целый, колонка месяцев на месте.
        shot("LandscapeAllScrolled") { App(model(), UiState(tab = 1).also { it.planSet = 1; it.planScrollX = 352 }) }
        // До упора вправо: виден последний столбец «Капитал».
        shot("LandscapeAllEnd") { App(model(), UiState(tab = 1).also { it.planSet = 1; it.planScrollX = 5000 }) }
        // Нажатие на ячейку: «как посчитано».
        shot("LandscapeHowCell") { App(model(), UiState(tab = 1, sheet = SheetReq("howcell", id = "2026-12", account = "life")).also { it.planSet = 1 }) }
        shot("LandscapeHowCellDebt") { App(model(), UiState(tab = 1, sheet = SheetReq("howcell", id = "2026-12", account = "cap")).also { it.planSet = 1 }) }
        // Другие наборы в альбоме.
        shot("LandscapeLoans") { App(model(), UiState(tab = 1).also { it.planSet = 2 }) }
        shot("LandscapeLife") { App(model(), UiState(tab = 1).also { it.planSet = 0 }) }
        // Портрет и другие вкладки не меняются: размер 390×844 покрывает общий ShotsTest.
        shot("LandscapeNow") { App(model(), UiState()) }
    }
}
