package com.wolfpaw.consigliere

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import com.wolfpaw.consigliere.core.*
import com.wolfpaw.consigliere.ui.*
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import kotlin.test.Test

/** Снимки задачи №15: выбор режима работы (1.11), цикл смен и вахты, производственный календарь (4.11) и его источник с регионом (4.12). */
class ScheduleShotsTest {
    private val out = File("build/shots").apply { mkdirs() }

    private fun shot(name: String, h: Int = 1688, content: @Composable () -> Unit) {
        val scene = ImageComposeScene(780, h, Density(2f), content = content)
        try {
            scene.render(0)
            scene.render(500_000_000)
            val img = scene.render(1_000_000_000)
            File(out, "$name.png").writeBytes(img.encodeToData(EncodedImageFormat.PNG)!!.bytes)
        } catch (e: Throwable) {
            File(out, "$name.error.txt").writeText(e.stackTraceToString())
        } finally { scene.close() }
    }

    private fun direct(content: @Composable () -> Unit): @Composable () -> Unit = {
        CompositionLocalProvider(LocalInter provides interFamily()) { Box(Modifier.fillMaxSize().background(C.bg)) { content() } }
    }

    private fun model(p: Profile) = AppModel(null, { Demo.today }, p)

    /** Мастер на шаге «режим» первой работы: в данных шагов — номер шага «mode» (после «Откуда приходят деньги?»). */
    private fun modeStep(job: Job, tall: Boolean = false) {
        val demo = Demo.profile.copy(demo = false, jobs = listOf(job))
        shot("Schedule" + job.mode.replaceFirstChar { it.uppercase() } + if (tall) "Tall" else "", if (tall) 2700 else 1688) { App(model(demo), UiState(screen = "edit").also { it.onbStep = jobStep(0) }) }
    }

    @Test fun shots() {
        val base = Demo.profile.jobs.first()
        // Пятидневка (по умолчанию), шестидневка, сменный с циклом, вахта с надбавкой, почасовая оплата.
        modeStep(base)
        modeStep(base.copy(mode = "6"))
        modeStep(base.copy(mode = "shift", cycle = Cycle(1, 3, 1440, 0, 2000, Date(2026, 11, 3))))
        modeStep(base.copy(mode = "shift", cycle = Cycle(1, 3, 1440, 0, 2000, Date(2026, 11, 3))), tall = true)
        modeStep(base.copy(mode = "watch", hourly = true, cycle = Cycle(15, 15, 720, 0, 2000, Date(2026, 11, 1)),
            terms = base.terms.map { it.copy(hourlyRate = rub(400), watchDaily = rub(1_500)) }), tall = true)
        // Оплата по часам на шаге «Оклад»: поле ставки в час.
        val hourly = Demo.profile.copy(demo = false, jobs = listOf(base.copy(hourly = true, terms = base.terms.map { it.copy(salary = 0, hourlyRate = rub(500)) })))
        shot("ScheduleHourlySalary") { App(model(hourly), UiState(screen = "edit").also { it.onbStep = jobStep(0) + 1 }) }

        // Календарь: «Мой график» шестидневки и производственный календарь ноября 2026 с региональным днём и правкой.
        val six = Demo.profile.copy(demo = false, jobs = listOf(base.copy(mode = "6")))
        val ms = model(six)
        shot("ScheduleCalSix") { direct { WorkCalSheet(ms, six.jobs.first(), {}, month0 = YearMonth(2026, 11)) }() }
        val edited = Demo.profile.copy(demo = false, calendar = CalendarSettings("Республика Татарстан", setOf(Date(2026, 11, 6)), mapOf(Date(2026, 11, 10) to false)))
        val me = model(edited)
        shot("ScheduleCalProd") { direct { WorkCalSheet(me, edited.jobs.first(), {}, month0 = YearMonth(2026, 11), prod0 = true) }() }
        shot("ScheduleProdCal") { direct { ProdCalSheet(me) {} }() }
        shot("ScheduleProdCalEmpty") { direct { ProdCalSheet(model(Demo.profile.copy(demo = false))) {} }() }
    }
}
