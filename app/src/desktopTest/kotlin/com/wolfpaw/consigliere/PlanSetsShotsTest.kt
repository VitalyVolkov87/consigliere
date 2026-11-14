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
import kotlin.test.assertTrue

/** Снимки задач №39 и №38: у каждого набора «Плана» своя диаграмма, «Все» раскрывается по частям, кредиты, покупки и цели разделены. */
class PlanSetsShotsTest {
    private val out = File("build/shots").apply { mkdirs() }

    private fun shot(name: String, content: @Composable () -> Unit) {
        val scene = ImageComposeScene(780, 1688, Density(2f), content = content)
        try {
            scene.render(0)
            scene.render(500_000_000)
            val img = scene.render(1_000_000_000)
            File(out, "$name.png").writeBytes(img.encodeToData(EncodedImageFormat.PNG)!!.bytes)
        } catch (e: Throwable) {
            File(out, "$name.error.txt").writeText(e.stackTraceToString())
        } finally { scene.close() }
    }

    private val demo = Demo.profile.copy(demo = false,
        // Запланированная покупка: подарки к Новому году.
        recurring = listOf(Recurring("gift", "Подарки к Новому году", RecKind.SPEND, rub(12_000), Date(2026, 12, 25), RecPeriod.YEAR)))

    private fun model(p: Profile = demo) = AppModel(null, { Demo.today }, p)
    private fun plan(set: Int, years: Boolean = false, p: Profile = demo, setup: UiState.() -> Unit = {}) =
        UiState(tab = 1).also { it.planSet = set; it.plan.years = years; it.setup() }.let { ui -> @Composable { App(model(p), ui) } }

    @Test fun shots() {
        // Каждый набор: своя диаграмма в «Месяцах» и в «Годах».
        listOf("Life" to 0, "All" to 1, "Loans" to 2, "Save" to 3, "Capital" to 4, "Income" to 5).forEach { (n, k) ->
            shot("PlanSet$n", plan(k))
            shot("PlanSet${n}Years", plan(k, years = true))
        }
        // Набор без данных: та же рамка, пустая, с подсказкой внутри.
        shot("PlanSetSaveEmpty", plan(3, p = demo.copy(accounts = demo.accounts.filter { it.kind != Account.Kind.SAVINGS }, goals = emptyList())))
        // Диаграмма свёрнута: состояние общее для всех наборов.
        shot("PlanChartClosed", plan(1, p = demo.copy(planChartOpen = false)))
        shot("PlanChartClosedLoans", plan(2, p = demo.copy(planChartOpen = false)))
        // «Все»: два месяца раскрыты на части прямо в таблице, диаграмма — для выбранного месяца.
        shot("PlanAllOpen2", plan(1) { plan.open = setOf(YearMonth(2026, 11), YearMonth(2026, 12)); plan.month = YearMonth(2026, 12) })
        // Разделение: кредиты, досрочка, покупки, платежи, цели (остальные столбцы скрыты).
        val split = demo.copy(planHidden = mapOf("all" to listOf("life", "delta", "reserve", "income", "debt", "sav", "cap")))
        shot("PlanAllSplit", plan(1, p = split) { plan.month = YearMonth(2026, 12) })
        shot("PlanAllSplitOpen", plan(1, p = split) { plan.open = setOf(YearMonth(2026, 12)); plan.month = YearMonth(2026, 12) })
        // «Как посчитано» по ячейкам: покупки и цели.
        shot("PlanHowPurchases", { App(model(), UiState(tab = 1, sheet = SheetReq("howcell", id = "2026-12", account = "purchases")).also { it.planSet = 1 }) })
        shot("PlanHowGoals", { App(model(), UiState(tab = 1, sheet = SheetReq("howcell", id = "2026-12", account = "goals")).also { it.planSet = 1 }) })
        // Порядок наборов: во время перетаскивания и после (сохранён в профиле).
        shot("PlanDragging", plan(3) { plan.dragSet = 3; plan.dragDx = 120f })
        shot("PlanDragAfter", plan(3, p = demo.copy(planSetOrder = listOf("savings", "all", "life"))))
        // Лист выбора столбцов набора.
        shot("PlanColsSheet", { App(model(demo.copy(planHidden = mapOf("all" to listOf("reserve", "debt")))), UiState(tab = 1, sheet = SheetReq("plancols", id = "all")).also { it.planSet = 1 }) })
        // Страница месяца без диаграммы (она теперь наверху «Все»).
        shot("PlanMonthSheet", { App(model(), UiState(tab = 1, sheet = SheetReq("month", id = "2026-11")).also { it.planSet = 0 }) })
    }

    @Test fun purchasesSplitKeepsTotals() {
        val d = PlanData(Engine(demo), model().now())
        d.months.forEach { pm ->
            // Кредиты, досрочка, покупки, платежи и цели вместе дают те же суммы, что давали «Платежи» и «Цели» до разделения.
            val flows = d.fixedOf(pm.ym)
            assertEquals(flows.filter { it.kind == Flow.Kind.PAYMENT }.sumOf { it.amount }, d.bills(pm.ym) + d.purchases(pm.ym))
            assertEquals(flows.filter { it.kind == Flow.Kind.GOAL }.sumOf { it.amount }, d.goals(pm.ym))
        }
        assertEquals(rub(12_000), d.purchases(YearMonth(2026, 12)))
        assertEquals(0L, d.purchases(YearMonth(2026, 11)))
    }

    @Test fun orderHelpers() {
        assertEquals(PLAN_ORDER, planOrder(emptyList()))
        assertEquals(listOf(3, 1, 0, 2, 4, 5), planOrder(listOf("savings", "all", "nonsense")))
        assertEquals(listOf(0, 2, 1), moveItem(listOf(0, 1, 2), 1, 2))
        assertEquals(listOf(0, 1, 2), moveItem(listOf(0, 1, 2), 1, 7))
        assertTrue(planOrder(listOf("income")).toSet() == (0..5).toSet())
    }

    @Test fun hiddenColumnsNeverEmpty() {
        val d = PlanData(Engine(demo), model().now())
        val all = planCols(d, 1).map { it.key }
        assertEquals(all, planColsShown(d, 1, all).map { it.key })
        assertEquals(all - "debt", planColsShown(d, 1, listOf("debt")).map { it.key })
    }
}
