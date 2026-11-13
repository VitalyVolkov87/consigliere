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

/** Снимки задачи №26: разовый доход, вопрос «Это он пришёл?» (макет 2.16) и «Сейчас» после записанного дохода. */
class IncomeShotsTest {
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

    private fun direct(content: @Composable () -> Unit): @Composable () -> Unit = {
        CompositionLocalProvider(LocalInter provides interFamily()) { Box(Modifier.fillMaxSize().background(C.bg)) { content() } }
    }

    private fun model(p: Profile) = AppModel(null, { Demo.today }, p)

    @Test fun shots() {
        val demo = Demo.profile.copy(demo = false)
        val m = model(demo)
        val on28 = Date(2026, 11, 28)
        // Подработка 26 042 ₽ по плану 27 ноября, пришло 26 500 ₽ 28-го: вопрос, да выбрано.
        shot("IncomeMatch", direct { EntrySheet(m, m.now(), "income", on28, null, {}, text0 = "26 500", src0 = "once") })
        // Тот же вопрос, выбрано «Нет, это отдельный доход».
        shot("IncomeMatchNo", direct { EntrySheet(m, m.now(), "income", on28, null, {}, text0 = "26 500", src0 = "once", yes0 = false) })
        // Рядом с плановым ничего нет: вопроса нет.
        shot("IncomeOnce", direct { EntrySheet(m, m.now(), "income", Date(2026, 11, 18), null, {}, text0 = "5 000", src0 = "once") })
        // Подарок 500 ₽ 25 ноября: сумма не похожа на аванс (±30%), вопроса нет.
        shot("IncomeGift", direct { EntrySheet(m, m.now(), "income", Date(2026, 11, 25), null, {}, text0 = "500", src0 = "once") })
        // «Да» исполнило подработку: строка в ленте с суммой факта, в листе строки есть «Вернуть как по плану».
        val yes = model(demo)
        yes.executePlanned(yes.engine.incomes(YearMonth(2026, 11)).first { it.ref == "side:side" }, on28, rub(26_500), "Карта")
        val done = yes.engine.incomes(YearMonth(2026, 11)).first { it.ref == "side:side" }
        shot("IncomeExecutedMain") { App(yes, UiState(part = 2)) }
        shot("IncomeExecutedSheet") { App(yes, UiState(part = 2, sheet = SheetReq("flow", flow = done))) }
        // «Сейчас» после дохода 500 ₽ на Карту: часть 25–30 выросла на 44 ₽, декабрь и январь на 228 ₽.
        val after = model(demo)
        after.addIncome(rub(500), "Карта", "Подарок")
        shot("IncomeAfterMain") { App(after, UiState(part = 2)) }
        // Доход на накопительный счёт: деньги на жизнь не меняются.
        val sav = model(demo)
        sav.addIncome(rub(5_000), "Вклад", "Проценты")
        shot("IncomeAfterSavings") { App(sav, UiState(part = 2)) }
    }
}
