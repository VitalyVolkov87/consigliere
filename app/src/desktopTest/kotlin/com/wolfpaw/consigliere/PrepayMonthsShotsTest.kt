package com.wolfpaw.consigliere

import androidx.compose.runtime.Composable
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import com.wolfpaw.consigliere.core.*
import com.wolfpaw.consigliere.ui.*
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import kotlin.test.Test

/**
 * Снимки задачи №32: настройка досрочки («Начать с» и «Без досрочки в»), шаг мастера со строкой «Начать с»,
 * «Как посчитано» месяца без досрочки и месяца до начала досрочки.
 */
class PrepayMonthsShotsTest {
    private val out = File("build/shots").apply { mkdirs() }

    private fun render(name: String, height: Int, content: @Composable () -> Unit) {
        val scene = ImageComposeScene(780, height, Density(2f), content = content)
        try {
            scene.render(0)
            scene.render(500_000_000)
            val img = scene.render(1_000_000_000)
            File(out, "$name.png").writeBytes(img.encodeToData(EncodedImageFormat.PNG)!!.bytes)
        } catch (e: Throwable) {
            File(out, "$name.error.txt").writeText(e.stackTraceToString())
        } finally { scene.close() }
    }

    private fun shot(name: String, content: @Composable () -> Unit) = render(name, 1688, content)
    private fun shotTall(name: String, content: @Composable () -> Unit) = render(name, 2800, content)

    private fun model(p: Profile) = AppModel(null, { Demo.today }, p)

    private val demo = Demo.profile.copy(demo = false)
    private val feb = YearMonth(2027, 2)

    @Test fun shots() {
        // Настройка досрочки: с февраля 2027, без досрочки июль и август 2027.
        val set = demo.copy(prepayFrom = feb, prepaySkip = setOf(YearMonth(2027, 7), YearMonth(2027, 8)))
        shotTall("PrepayMonthsSheet") { App(model(set), UiState(tab = 2, sheet = SheetReq("strategy"))) }
        // Настройка без ограничений: «Сразу», ни одного месяца не выбрано.
        shotTall("PrepayMonthsSheetDefault") { App(model(demo), UiState(tab = 2, sheet = SheetReq("strategy"))) }
        // Мастер, шаг кредитов (индекс 8): «Начать с» под суммой досрочки.
        shot("PrepayMonthsWizard") { App(model(demo), UiState(screen = "setup").also { it.onbStep = 8; it.onbPreset = demo.copy(prepayFrom = feb) }) }
        // «Как посчитано»: до февраля досрочки нет; ноябрь 2026 исключён.
        shot("PrepayMonthsHowFrom") { App(model(demo.copy(prepayFrom = feb)), UiState(sheet = SheetReq("howcalc", id = "-1"))) }
        shot("PrepayMonthsHowSkip") { App(model(demo.copy(prepaySkip = setOf(YearMonth(2026, 11)))), UiState(sheet = SheetReq("howcalc", id = "-1"))) }
    }
}
