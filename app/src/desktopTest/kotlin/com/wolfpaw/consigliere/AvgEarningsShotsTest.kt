package com.wolfpaw.consigliere

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.wolfpaw.consigliere.core.*
import com.wolfpaw.consigliere.ui.*
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import kotlin.test.Test

/**
 * Снимки задачи №16: лист отпускных (макет 4.13) по введённому и по своему расчёту, ввод заработка до начала учёта,
 * «Отпуск в году» в мастере работы (4.07), окончание работы с компенсацией отпуска и выходным пособием, последняя зарплата с ними.
 * «Сегодня» — 18 ноября 2026. Файлы — папка app/build/shots, имена начинаются с Avg.
 */
class AvgEarningsShotsTest {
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

    private fun shotTall(name: String, content: @Composable () -> Unit) = render(name, 2600, content)
    private fun shotLong(name: String, content: @Composable () -> Unit) = render(name, 4200, content)

    private fun direct(content: @Composable () -> Unit): @Composable () -> Unit = {
        CompositionLocalProvider(LocalInter provides interFamily()) { Box(Modifier.fillMaxSize().background(C.bg)) { content() } }
    }

    private fun model(p: Profile) = AppModel(null, { Demo.today }, p)

    private val today = Demo.today
    private val nov = YearMonth(2026, 11)
    private val demo = Demo.profile.copy(demo = false)

    /** Работа без введённого заработка за 12 месяцев: средний считает приложение. */
    private val own = Demo.job.copy(earnings12 = 0)
    private fun withJob(j: Job) = demo.copy(jobs = listOf(j))

    /** Работаю с 16 марта 2026, учёт начат в ноябре: заработок за март – октябрь введён. */
    private val partial = own.copy(startedAt = Date(2026, 3, 16), earningsBefore = rub(760_000))

    /** Работа с 1 марта 2025: в календаре ничего, 28 дней уже отгуляны до начала учёта. */
    private val leaving = own.copy(vacations = emptyList(), startedAt = Date(2025, 3, 1), vacationUsedBefore = 28)

    @Test fun shots() {
        // 4.13: лист отпускных. Введённый заработок за 12 месяцев (учебный пример: 979 200, 2 785 в день) и свой расчёт приложения.
        val m1 = model(demo)
        shotTall("AvgVacationManual") { App(m1, UiState(sheet = SheetReq("flow", flow = m1.engine.incomes(nov).first { it.ref.startsWith("vacation") }))) }
        val m2 = model(withJob(partial))
        shotTall("AvgVacationPartial") { App(m2, UiState(sheet = SheetReq("flow", flow = m2.engine.incomes(nov).first { it.ref.startsWith("vacation") }))) }

        // Работа: блок «Заработок до начала учёта» (пустой и с суммой).
        val noStart = own.copy(startedAt = Date(2026, 3, 16))
        shotLong("AvgWorkBeforeEmpty") { App(model(withJob(noStart)), UiState(tab = 2, sheet = SheetReq("work", id = "job"))) }
        shotLong("AvgWorkBeforeFilled") { App(model(withJob(partial)), UiState(tab = 2, sheet = SheetReq("work", id = "job"))) }

        // 4.07: «Когда платят» с полем «Отпуск в году».
        shotTall("AvgWizardDates", direct { Column(Modifier.padding(16.dp)) { StepDates(JobDraft.from(own, today), 0, 1, today) } })
        // Отметка «Район Крайнего Севера или приравненный» включена: пособие без налога в пределах шести средних месячных.
        shotTall("AvgWizardDatesNorth", direct { Column(Modifier.padding(16.dp)) { StepDates(JobDraft.from(own.copy(farNorth = true), today), 0, 1, today) } })

        // Окончание работы: без пособия, с суммой сверх трёх средних, со «средний × дни», и закончившаяся работа.
        shotTall("AvgJobEndNone", direct { Column(Modifier.padding(16.dp)) { JobEndBlock(model(withJob(leaving)), leaving, {}) } })
        shotTall("AvgJobEndSum", direct { Column(Modifier.padding(16.dp)) { JobEndBlock(model(withJob(leaving)), leaving, {}, sevMode0 = 1, sevText0 = "400 000") } })
        // Дни пособия не введены: подставлены рабочие дни месяца после последнего дня.
        shotTall("AvgJobEndDaysDefault", direct { Column(Modifier.padding(16.dp)) { JobEndBlock(model(withJob(leaving)), leaving, {}, sevMode0 = 2) } })
        shotTall("AvgJobEndDays", direct { Column(Modifier.padding(16.dp)) { JobEndBlock(model(withJob(leaving)), leaving, {}, sevMode0 = 2, sevText0 = "60") } })
        val ended = leaving.copy(endedOn = Date(2026, 11, 30), endedEnteredOn = today, severanceSum = rub(400_000))
        shotLong("AvgWorkEnded") { App(model(withJob(ended)), UiState(tab = 2, sheet = SheetReq("work", id = "job"))) }

        // Последняя зарплата 30 ноября (окончательный расчёт в последний рабочий день): строки компенсации, пособия и НДФЛ с них.
        val m3 = model(withJob(ended))
        shotTall("AvgFinalSalary") { App(m3, UiState(sheet = SheetReq("flow", flow = m3.engine.incomes(nov).first { it.ref == "salary:${ended.id}:2026-11" }))) }
    }
}
