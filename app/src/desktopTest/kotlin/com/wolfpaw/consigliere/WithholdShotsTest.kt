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
 * Снимки задачи №4 «Удержания в „Моих данных“»: 390×844 dp, плотность 2. Макеты 4.17, 4.18, 1.17.
 * Файлы — папка app/build/shots, имена начинаются с Withhold или DataWithholds.
 */
class WithholdShotsTest {
    private val out = File("build/shots").apply { mkdirs() }

    private fun shot(name: String, content: @Composable () -> Unit) = render(name, 1688, content)

    /** Высокий снимок: для форм, которые на обычном экране прокручиваются и обрезаются внизу. */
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

    private val base = Demo.profile.copy(demo = false)
    private fun withJob(vararg ws: Withhold, job: Job = Demo.job) = base.copy(jobs = listOf(job.copy(withholds = ws.toList())))

    // Как на макете 4.18: двое детей, у старшего 18 лет 14 мая 2029, у младшего 3 сентября 2033.
    private val alimony = Withhold("alimony", "Алименты", afterTax = true, id = "w-al", payee = "Анна",
        children = listOf(Child("Первый ребёнок", Date(2011, 5, 14)), Child("Второй ребёнок", Date(2015, 9, 3))), law = true)
    private val union = Withhold("union", "Профсоюзные взносы", bp = 100, id = "w-un")
    private val writ = Withhold("writ", "Исполнительный лист", fixed = rub(30_000), afterTax = true, id = "w-wr", until = Date(2027, 3, 31))
    private val loanEnded = Withhold("loan", "Заём работодателю", fixed = rub(3_000), afterTax = true, id = "w-ln", until = Date(2026, 10, 31))

    @Test fun shots() {
        // 4.17: пусто и со строками, раздел в «Моих данных».
        shot("WithholdsEmpty") { App(model(base), UiState(screen = "data", sheet = SheetReq("withholds"))) }
        val all = withJob(alimony, union, writ, loanEnded)
        shotTall("WithholdsList") { App(model(all), UiState(screen = "data", sheet = SheetReq("withholds"))) }
        shot("DataWithholds") { App(model(all), UiState(screen = "data")) }
        shot("DataWithholdsEmpty") { App(model(base), UiState(screen = "data")) }

        // 4.18: алименты. Правка готовой строки, новая строка, ребёнок раскрыт.
        val one = withJob(alimony)
        shotTall("WithholdAlimony") { App(model(one), UiState(screen = "data", sheet = SheetReq("withhold", id = "job", account = "w-al"))) }
        shotTall("WithholdAlimonyKid", direct { WithholdSheet(model(one), "job", "w-al", {}, open0 = 0) })
        // Тот же экран ниже: «Закончить с этой даты» и вопрос прямо в листе.
        render("WithholdAlimonyKidBottom", 3400, direct { WithholdSheet(model(one), "job", "w-al", {}, open0 = 0) })
        shotTall("WithholdEndConfirm", direct { WithholdSheet(model(one), "job", "w-al", {}, ask0 = true) })
        shotTall("WithholdAdultNew") { App(model(base), UiState(screen = "data", sheet = SheetReq("withhold", id = "job", account = "new:alimonyAdult"))) }
        // «Плачу сам»: выплата не уменьшается, в плане платёж на 27-е.
        val selfAl = alimony.copy(id = "w-sf", self = true, payDay = 27)
        shotTall("WithholdSelf") { App(model(withJob(selfAl)), UiState(screen = "data", sheet = SheetReq("withhold", id = "job", account = "w-sf"))) }
        val selfModel = model(withJob(selfAl))
        shotTall("WithholdSelfMonth") { App(selfModel, UiState(tab = 1, sheet = SheetReq("month", id = "2026-11"))) }
        shotTall("WithholdAlimonyNew") { App(model(base), UiState(screen = "data", sheet = SheetReq("withhold", id = "job", account = "new:alimony"))) }
        shotTall("WithholdUnionNew") { App(model(base), UiState(screen = "data", sheet = SheetReq("withhold", id = "job", account = "new:union"))) }
        shotTall("WithholdWritNew") { App(model(base), UiState(screen = "data", sheet = SheetReq("withhold", id = "job", account = "new:writ"))) }
        shotTall("WithholdWritEdit") { App(model(withJob(writ)), UiState(screen = "data", sheet = SheetReq("withhold", id = "job", account = "w-wr"))) }

        // Листок выплаты с удержаниями: вторая выплата, аванс, отпускные.
        val mOne = model(one)
        val novFlows = mOne.engine.incomes(YearMonth(2026, 11))
        shotTall("WithholdSalary") { App(mOne, UiState(sheet = SheetReq("flow", flow = novFlows.first { it.ref.startsWith("salary") }))) }
        shotTall("WithholdAdvance") { App(mOne, UiState(sheet = SheetReq("flow", flow = novFlows.first { it.ref.startsWith("advance") }))) }
        shotTall("WithholdVacation") { App(mOne, UiState(sheet = SheetReq("flow", flow = novFlows.first { it.ref.startsWith("vacation") }))) }

        // Предел 70%: алименты 1/3 и лист на 30 000 не помещаются, листок показывает урезание.
        val cut = model(withJob(alimony, writ.copy(until = null)))
        shotTall("WithholdSalaryCut") { App(cut, UiState(sheet = SheetReq("flow", flow = cut.engine.incomes(YearMonth(2026, 11)).first { it.ref.startsWith("salary") }))) }
        // Профсоюз сверх предела: листок показывает его отдельной строкой.
        val withUnion = model(withJob(alimony, union))
        shotTall("WithholdSalaryUnion") { App(withUnion, UiState(sheet = SheetReq("flow", flow = withUnion.engine.incomes(YearMonth(2026, 11)).first { it.ref.startsWith("salary") }))) }

        // Больничный: удержание с части работодателя и части СФР.
        val sickJob = Demo.job.copy(sick = listOf(SickLeave(Date(2026, 11, 9), Date(2026, 11, 13))), seniorityMonths = 120, withholds = listOf(alimony))
        val sickModel = model(base.copy(jobs = listOf(sickJob)))
        val sickFlow = sickModel.engine.incomes(YearMonth(2026, 11)).first { it.ref.startsWith("sick:") }
        shotTall("WithholdSick") { App(sickModel, UiState(sheet = SheetReq("flow", flow = sickFlow))) }
    }
}
