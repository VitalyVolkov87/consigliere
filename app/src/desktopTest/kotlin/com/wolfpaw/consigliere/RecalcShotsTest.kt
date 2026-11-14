package com.wolfpaw.consigliere

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import com.wolfpaw.consigliere.core.*
import com.wolfpaw.consigliere.ui.*
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import kotlin.test.Test

/**
 * Снимки задачи №28 «Изменения задним числом»: 390×844 dp, плотность 2. Макеты 4.06, 2.22.
 * «Сегодня» — 18 ноября 2026. Индексация 5% с 1 октября введена сегодня: октябрьские выплаты прежние, разница 4 080
 * (НДФЛ 531) приходит с первой зарплатой после ввода, 10 декабря, строкой «Перерасчёт за октябрь»; аванс 25 ноября уже по новым условиям. Файлы — папка app/build/shots, имена начинаются с Recalc.
 */
class RecalcShotsTest {
    private val out = File("build/shots").apply { mkdirs() }

    private fun shot(name: String, content: @Composable () -> Unit) = render(name, 1688, content)

    /** Высокий снимок: для листов, которые на обычном экране прокручиваются и обрезаются внизу. */
    private fun shotTall(name: String, content: @Composable () -> Unit) = render(name, 2600, content)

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

    /** Лист без навигации «Приложения»: для состояний, которые задаются параметрами листа. */
    private fun direct(content: @Composable () -> Unit): @Composable () -> Unit = {
        CompositionLocalProvider(LocalInter provides interFamily()) { Box(Modifier.fillMaxSize().background(C.bg)) { content() } }
    }

    private fun model(p: Profile) = AppModel(null, { Demo.today }, p)

    private val today = Demo.today
    private val oct1 = Date(2026, 10, 1)
    private val terms = JobTerms(Date(2026, 3, 1), rub(50_000), listOf(Bonus("Ежемесячная", 2000)), districtBp = 2000, northBp = 1600)
    /** Работа без отпуска, как в расчётах задачи: октябрь 81 600, ноябрь 81 600. */
    private val job = Job("job", "Основная работа", listOf(terms))
    private val base = Demo.profile.copy(demo = false, jobs = listOf(job))
    private fun withJob(j: Job) = base.copy(jobs = listOf(j))

    @Test fun shots() {
        // Выбор прошлой даты: форма «Изменить с даты» и «Индексация» показывают, что придёт перерасчётом и когда.
        shot("RecalcChangePast", direct { WorkChangeSheet(model(base), job, {}, date0 = oct1, salary0 = "52 500") })
        shot("RecalcIndexPast", direct { WorkIndexSheet(model(base), job, {}, pct0 = "5", date0 = oct1) })
        // Запись уже стоит на прошлой дате: заменить её нельзя, кнопка не работает.
        shot("RecalcChangePastTaken", direct { WorkChangeSheet(model(base), job, {}, date0 = Date(2026, 3, 1), salary0 = "52 500") })

        // Листок зарплаты за ноябрь 10 декабря со строкой «Перерасчёт за октябрь»; второй кадр — листок второй части за октябрь, он прежний.
        val indexed = job.indexedFrom(oct1, 500, today)
        val m = model(withJob(indexed))
        val nov = YearMonth(2026, 11)
        val dec = YearMonth(2026, 12)
        val flows = m.engine.incomes(nov)
        shotTall("RecalcSalaryNovember") { App(m, UiState(sheet = SheetReq("flow", flow = m.engine.incomes(dec).first { it.ref.startsWith("salary") }))) }
        shotTall("RecalcSalaryOctober") { App(m, UiState(sheet = SheetReq("flow", flow = flows.first { it.ref.startsWith("salary") }))) }

        // Отпускные 16–22 ноября пришли 13 ноября по прежним условиям: разница идёт отдельной строкой рядом с перерасчётом зарплаты.
        val onVacation = job.copy(vacations = listOf(Vacation(Date(2026, 11, 16), Date(2026, 11, 22)))).indexedFrom(oct1, 500, today)
        val mv = model(withJob(onVacation))
        shotTall("RecalcVacation") { App(mv, UiState(sheet = SheetReq("flow", flow = mv.engine.incomes(dec).first { it.ref.startsWith("salary") }))) }

        // Удержание задним числом: форма с прошлой датой и листок, где доудержание идёт отдельной строкой.
        val alimony = Withhold("alimony", "Алименты", bp = 2500, afterTax = true, id = "w-al", from = Date(2026, 10, 1))
        shotTall("RecalcWithholdForm", direct { WithholdSheet(model(base), "job", "new:alimony", {}, from0 = oct1) })
        val held = withJob(job.withholdAdded(alimony, today))
        val mh = model(held)
        val salFlow = mh.engine.incomes(dec).first { it.ref.startsWith("salary") }
        shotTall("RecalcWithholdSalary") { App(mh, UiState(sheet = SheetReq("flow", flow = salFlow))) }
        // Предел ст. 138 ТК: доудержание не помещается, остаток идёт долгом на следующие выплаты.
        val big = alimony.copy(bp = 0, law = true, children = listOf(Child("Ребёнок", Date(2015, 5, 5))), id = "w-big")
        val mb = model(withJob(job.withholdAdded(big, today).withholdAdded(Withhold("writ", "Исполнительный лист", fixed = rub(30_000), afterTax = true, id = "w-wr", from = oct1), today)))
        val bigFlow = mb.engine.incomes(dec).first { it.ref.startsWith("salary") }
        shotTall("RecalcWithholdCut") { App(mb, UiState(sheet = SheetReq("flow", flow = bigFlow))) }
    }
}
