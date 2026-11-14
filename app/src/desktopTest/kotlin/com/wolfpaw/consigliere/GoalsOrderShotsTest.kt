package com.wolfpaw.consigliere

import androidx.compose.runtime.Composable
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import com.wolfpaw.consigliere.core.*
import com.wolfpaw.consigliere.ui.*
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import kotlin.test.Test

/** Снимки задачи №40: «Цели» в обоих режимах, порядок, подушка, прогноз капитала, «Как посчитано» с деньгами на цели. */
class GoalsOrderShotsTest {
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
    private val order = listOf(GoalKey.CUSHION, GoalKey.PREPAY, GoalKey.goal("vac"))
    private val goals = demo.copy(goalOrder = order, allocMode = AllocMode.GOALS, goalsBudget = rub(22_000), lifeTarget = rub(45_000))
    private val life = goals.copy(allocMode = AllocMode.LIFE)

    @Test fun shots() {
        shotTall("GoalsOrderGoalsMode") { App(model(goals), UiState(tab = 2)) }
        shotTall("GoalsOrderLifeMode") { App(model(life), UiState(tab = 2)) }
        // Досрочка выше подушки.
        shotTall("GoalsOrderMoved") { App(model(GoalEdits.move(life, GoalKey.PREPAY, -1)), UiState(tab = 2)) }
        // Нехватка: хотим на жизнь больше, чем есть.
        shotTall("GoalsOrderShortage") { App(model(life.copy(lifeTarget = rub(90_000))), UiState(tab = 2)) }
        // Порядок ещё не задан: кнопка «Цели по порядку».
        shotTall("GoalsOrderEmpty") { App(model(demo), UiState(tab = 2)) }
        shotTall("GoalsOrderCushion") { App(model(life.copy(cushionTarget = rub(150_000), cushionMonths = 0, cushionFrom = YearMonth(2027, 2), cushionBy = YearMonth(2027, 6))), UiState(tab = 2, sheet = SheetReq("cushion"))) }
        // Подушке нужен накопительный счёт: без него в форме подсказка и «Сохранить» недоступно.
        val noSav = life.copy(accounts = life.accounts.filter { it.kind != Account.Kind.SAVINGS }, cushionAccount = null, cushionMonths = 3, goals = emptyList(), goalOrder = listOf(GoalKey.PREPAY))
        shotTall("GoalsOrderCushionNoAccount") { App(model(noSav), UiState(tab = 2, sheet = SheetReq("cushion"))) }
        // Подушка и «Отпуск» на одном накопительном счёте: у цели поле «из денег счёта на эту цель».
        val sharedAcc = life.copy(goals = life.goals.map { it.copy(account = "Подушка") })
        shotTall("GoalsOrderSharedAccount") { App(model(sharedAcc), UiState(tab = 2, sheet = SheetReq("goal", id = "vac"))) }
        shot("GoalsOrderHowLife") { App(model(life), UiState(sheet = SheetReq("howcalc", id = "-1"))) }
        shot("GoalsOrderHowShortage") { App(model(life.copy(lifeTarget = rub(90_000))), UiState(sheet = SheetReq("howcalc", id = "-1"))) }
    }
}
