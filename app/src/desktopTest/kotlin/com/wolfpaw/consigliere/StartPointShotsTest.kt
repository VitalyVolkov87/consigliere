package com.wolfpaw.consigliere

import androidx.compose.runtime.Composable
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import com.wolfpaw.consigliere.core.*
import com.wolfpaw.consigliere.ui.*
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Снимки задачи №36: поле «Считать с» в мастере (первый шаг и шаг счетов с подписью «Остатки на …») и в «Моих данных» (строка и лист с остатками на дату).
 * Сегодня — 18 ноября 2026 (день учебного примера), точка отсчёта — 1 января 2026.
 */
class StartPointShotsTest {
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

    private val today = Demo.today
    private val jan1 = Date(2026, 1, 1)
    private val own = Demo.profile.copy(demo = false, planFrom = today)
    /** Свои данные с точкой отсчёта 1 января 2026 (остатки на эту дату введены). */
    private val fromJan = StartPoint.set(own, jan1, today, mapOf("Карта" to rub(20_000), "Наличные" to rub(2_000), "Вклад" to rub(30_000), "Подушка" to rub(20_000)))

    private fun model(p: Profile) = AppModel(null, { today }, p)

    @Test fun shots() {
        // Мастер, первый шаг: «Считать с» по умолчанию сегодня и выбранное 1 января.
        shot("StartPointWizardToday") { App(model(Demo.profile), UiState(screen = "setup")) }
        shot("StartPointWizardJan") { App(model(Demo.profile), UiState(screen = "setup").also { it.onbPoint = jan1 }) }
        // Мастер, шаг счетов: «Остатки на 1 января 2026».
        shot("StartPointWizardAccounts") { App(model(Demo.profile), UiState(screen = "setup").also { it.onbStep = 8; it.onbPoint = jan1 }) }
        // «Мои данные»: строка «Считать с» и лист с остатками на дату.
        shotTall("StartPointData") { App(model(fromJan), UiState(screen = "data")) }
        shotTall("StartPointSheet") { App(model(fromJan), UiState(sheet = SheetReq("startpoint"))) }
        shot("StartPointSheetCalendar") { App(model(own), UiState(sheet = SheetReq("startpoint", edit = true))) }
        // «Сейчас» с точкой в прошлом.
        shot("StartPointNow") { App(model(fromJan)) }
    }

    @Test fun modelSetsPoint() {
        val m = model(own)
        m.setStartPoint(jan1, mapOf("Карта" to rub(20_000)))
        assertEquals(jan1, m.profile.planFrom)
        assertEquals(YearMonth(2026, 1), m.profile.startMonth)
        // Своих денег на 1 января: введённые 20 000 на карте и прежние 3 000 наличными.
        assertEquals(rub(23_000), m.profile.reserveStart)
        // Дата в будущем не принимается.
        m.setStartPoint(today.plusDays(1))
        assertEquals(jan1, m.profile.planFrom)
        // Учебный пример точку не меняет.
        val d = model(Demo.profile)
        d.setStartPoint(jan1)
        assertEquals(null, d.profile.planFrom)
        assertEquals(own.ops.map { it.id }, m.profile.ops.map { it.id })
    }
}
