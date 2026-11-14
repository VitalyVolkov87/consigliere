package com.wolfpaw.consigliere

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.wolfpaw.consigliere.core.*
import com.wolfpaw.consigliere.ui.*
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Задача №34: форма премии (название, размер процентом или суммой, срок, «Не гарантирована»), список премий работы,
 * лист работы, «Как посчитано» с формулой премии и разовая премия с датой. «Сегодня» — 18 ноября 2026.
 * Снимки формы — во всех режимах: процент от оклада за отработанные дни и от полного оклада, сумма, каждый месяц, квартал, год,
 * один раз, не гарантирована, ошибка названия, пустая форма.
 */
class BonusShotsTest {
    private val out = File("build/shots").apply { mkdirs() }
    private val today = Demo.today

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

    private fun direct(content: @Composable () -> Unit): @Composable () -> Unit = {
        CompositionLocalProvider(LocalInter provides interFamily()) { Box(Modifier.fillMaxSize().background(C.bg)) { content() } }
    }

    private fun model(p: Profile) = AppModel(null, { Demo.today }, p)

    private val demo = Demo.profile.copy(demo = false)
    private fun withBonuses(vararg b: Bonus): Profile = demo.copy(jobs = demo.jobs.map { j -> j.copy(terms = j.terms.map { it.copy(bonuses = b.toList()) }) })

    private val monthly = Bonus("Ежемесячная", 2000)
    private val quarterly = Bonus("Квартальная", 1000, months = listOf(2, 5, 8, 11), onWorked = false)
    private val annual = Bonus("Годовая", 5000, guaranteed = false, months = listOf(12), onWorked = false)
    private val once = Bonus("Разовая", 0, fixed = rub(150_000), payDate = Date(2027, 4, 1))
    private val fixedMonthly = Bonus("Надбавка за результат", 0, fixed = rub(15_000), withCoefficients = false)

    /** Шаг «Премии» мастера с формой [d] поверх: как в мастере, колонка с отступами. */
    private fun form(d: BonusDraft, at: Int = -1, others: List<BonusDraft> = emptyList()): @Composable () -> Unit = direct {
        val j = remember { JobDraft("Основная работа").apply { district = 2000; north = "16"; bonuses.addAll(others); editAt = at; editing = d } }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(top = 14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            StepBonus(j, 0, 1, today)
        }
    }

    private fun draft(b: Bonus) = BonusDraft.from(b)

    @Test fun shots() {
        // Форма во всех режимах.
        shotTall("BonusFormEmpty", form(BonusDraft()))
        shotTall("BonusFormPctWorked", form(draft(monthly), at = 0, others = listOf(draft(quarterly))))
        shotTall("BonusFormPctFull", form(draft(quarterly), at = 1, others = listOf(draft(monthly))))
        shotTall("BonusFormSum", form(draft(fixedMonthly), at = 0))
        shotTall("BonusFormQuarter", form(draft(quarterly.copy(months = listOf(3, 6, 9, 12))), at = 0))
        shotTall("BonusFormYear", form(draft(annual.copy(guaranteed = true, months = listOf(4))), at = 0))
        shotTall("BonusFormOnce", form(draft(once), at = 0))
        shotTall("BonusFormNotGuaranteed", form(draft(annual), at = 0))
        shotTall("BonusFormDuplicate", form(BonusDraft("Ежемесячная").also { it.pct = "10" }, at = -1, others = listOf(draft(monthly))))
        shotTall("BonusFormLongName", form(draft(Bonus("Премия за выполнение квартального плана продаж по региону", 1500, months = listOf(3, 6, 9, 12))), at = 0))

        // Список премий в мастере: пусто и несколько.
        shot("BonusListEmpty") { App(model(withBonuses()), UiState(screen = "setup").also { it.onbStep = 3; it.onbPreset = withBonuses() }) }
        val all = withBonuses(monthly, quarterly, annual, once, fixedMonthly)
        shotTall("BonusList") { App(model(all), UiState(screen = "setup").also { it.onbStep = 3; it.onbPreset = all }) }
        shot("BonusCheck") { App(model(all), UiState(screen = "setup").also { it.onbStep = 5; it.onbPreset = withBonuses(monthly, fixedMonthly) }) }

        // Лист работы и «Изменить с даты».
        shotTall("BonusWork") { App(model(all), UiState(screen = "data", sheet = SheetReq("work", id = "job"))) }
        shotTall("BonusWorkChange") { App(model(all), UiState(screen = "data", sheet = SheetReq("workchange", id = "job"))) }

        // «Как посчитано»: зарплата за ноябрь (приходит 10 декабря) с ежемесячной, квартальной (ноябрь — 2-й месяц квартала) и негарантированной.
        val nov = withBonuses(monthly, quarterly, fixedMonthly, annual.copy(months = listOf(11)))
        val novModel = model(nov)
        val salary = novModel.engine.incomes(YearMonth(2026, 12)).first { it.ref.startsWith("salary") }
        shotTall("BonusHowSalary") { App(novModel, UiState(sheet = SheetReq("flow", flow = salary))) }

        // Разовая премия: в плане декабря и её «Как посчитано».
        val oncePay = model(withBonuses(once.copy(payDate = Date(2026, 12, 1), fixed = rub(30_000))))
        val payFlow = oncePay.engine.incomes(YearMonth(2026, 12)).first { it.ref.startsWith("bonus:") }
        shotTall("BonusHowOnce") { App(oncePay, UiState(sheet = SheetReq("flow", flow = payFlow))) }
        shot("BonusPlanMonth") { App(oncePay, UiState(tab = 1, sheet = SheetReq("month", id = "2026-12"))) }
    }

    /** Черновик возвращает ту же премию: все режимы, старые данные (набор месяцев, не квартальный) и пустые поля. */
    @Test fun draftRoundTrip() {
        val odd = Bonus("Два раза", 700, months = listOf(2, 9))
        for (b in listOf(monthly, quarterly, annual, once, fixedMonthly, odd, Bonus("Дробная", 1250, onWorked = false))) assertEquals(b, BonusDraft.from(b).bonus(), b.name)
        assertEquals(listOf(3, 6, 9, 12), BonusDraft().also { it.every = 1; it.pct = "5" }.bonus()?.months)
        assertEquals(listOf(1, 4, 7, 10), BonusDraft().also { it.every = 1; it.quarter = 1; it.pct = "5" }.bonus()?.months)
        assertNull(BonusDraft().bonus())
        assertNull(BonusDraft().also { it.every = 3; it.byPct = false; it.sum = "" ; it.payDate = Date(2027, 4, 1) }.bonus())
        assertNull(BonusDraft().also { it.every = 3; it.sum = "100 000"; it.payDate = null }.bonus())
        // Разовая — только суммой, даже если оставили «Процент».
        assertEquals(Bonus("Разовая", 0, fixed = rub(100_000), payDate = Date(2027, 4, 1)),
            BonusDraft().also { it.every = 3; it.byPct = true; it.pct = "10"; it.sum = "100 000"; it.payDate = Date(2027, 4, 1) }.bonus())
    }

    /** Мастер без правок возвращает те же условия с любыми премиями. */
    @Test fun wizardKeepsAllBonuses() {
        val job = Demo.job.copy(terms = Demo.job.terms.map { it.copy(bonuses = listOf(monthly, quarterly, annual, once, fixedMonthly)) })
        assertEquals(job.terms, JobDraft.from(job, today).job(today.ym.first).terms)
    }
}
