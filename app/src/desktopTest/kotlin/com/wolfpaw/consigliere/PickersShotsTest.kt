package com.wolfpaw.consigliere

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import com.wolfpaw.consigliere.core.*
import com.wolfpaw.consigliere.ui.*
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import kotlin.test.Test

/**
 * Снимки задач №41 и №37: календарь месяцев досрочки (свёрнут и раскрыт), выпадающие списки вместо рядов кнопок
 * (районный коэффициент, группа категории, вид счёта) и блоки выбора месяца со стрелками по краям («Сейчас» и «План»).
 */
class PickersShotsTest {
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

    /** Все выпадающие списки и календарь месяцев раскрыты. */
    private fun opened(content: @Composable () -> Unit): @Composable () -> Unit = { CompositionLocalProvider(LocalPickersOpen provides true) { content() } }

    private fun model(p: Profile) = AppModel(null, { Demo.today }, p)

    private val demo = Demo.profile.copy(demo = false)

    @Test fun shots() {
        val set = demo.copy(prepayFrom = YearMonth(2027, 2), prepaySkip = setOf(YearMonth(2027, 7)))
        val many = demo.copy(prepayFrom = YearMonth(2027, 2), prepaySkip = setOf(YearMonth(2027, 7), YearMonth(2027, 8), YearMonth(2027, 12)))
        // №41: календарь месяцев — свёрнут одной строкой и раскрыт сеткой года.
        shotTall("PickersMonthsCollapsed") { App(model(set), UiState(tab = 2, sheet = SheetReq("strategy"))) }
        shotTall("PickersMonthsManySkips") { App(model(many), UiState(tab = 2, sheet = SheetReq("strategy"))) }
        shotTall("PickersMonthsOpen", opened { App(model(set), UiState(tab = 2, sheet = SheetReq("strategy"))) })
        shotTall("PickersMonthsWizardOpen", opened { App(model(demo), UiState(screen = "setup").also { it.onbStep = 8; it.onbPreset = demo.copy(prepayFrom = YearMonth(2027, 2)) }) })
        // №41: выпадающие списки вместо рядов кнопок.
        shot("PickersCoefClosed") { App(model(demo), UiState(screen = "setup").also { it.onbStep = 2; it.onbPreset = demo }) }
        shot("PickersCoefOpen", opened { App(model(demo), UiState(screen = "setup").also { it.onbStep = 2; it.onbPreset = demo }) })
        shot("PickersCategoryGroupOpen", opened { App(model(demo), UiState(screen = "data", sheet = SheetReq("cat"))) })
        shot("PickersAccountKindOpen", opened { App(model(demo), UiState(screen = "data", sheet = SheetReq("account"))) })
        // №37: блок месяца со стрелками «‹ ›» по краям.
        shot("PickersNowHeader") { App(model(demo), UiState()) }
        shot("PickersNowHeaderNext") { App(model(demo), UiState().also { it.monthShift = 1 }) }
        shot("PickersPlanMonth") { App(model(demo), UiState(tab = 1, sheet = SheetReq("month", id = "2026-12"))) }
    }
}
