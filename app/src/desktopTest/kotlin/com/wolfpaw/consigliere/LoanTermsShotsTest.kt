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
 * Снимки задачи №5: изменение условий кредита, плавающая ставка, рефинансирование. Макеты 3.18, 3.19, 3.20.
 * Файлы — папка app/build/shots, имена начинаются с LoanTerms, LoanRates, LoanRefi.
 */
class LoanTermsShotsTest {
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

    private val demo = Demo.profile.copy(demo = false)
    private val jan25 = Date(2027, 1, 25)
    private val offer = RefiOffer(Demo.today, 1190, 24, fee = rub(3_000), insurance = rub(500))
    private val refied = acceptRefinance(demo, 1, offer, "ins")
    private val floating = demo.copy(loans = demo.loans.mapIndexed { i, l ->
        if (i == 1) l.changedFrom(Date(2026, 12, 25), rateBp = 1390).changedFrom(Date(2027, 3, 25), rateBp = 1250) else l })

    @Test fun shots() {
        // 3.19: изменение условий с даты, предпросмотр; срок вместо платежа.
        shotTall("LoanTermsChange", direct { LoanTermsSheet(model(demo), 1, false, {}, {}, {}, date0 = jan25, rate0 = "12,9", pay0 = "18 600") })
        shotTall("LoanTermsChangeEmpty", direct { LoanTermsSheet(model(demo), 1, false, {}, {}, {}) })
        shotTall("LoanTermsByTerm", direct { LoanTermsSheet(model(demo), 1, false, {}, {}, {}, date0 = jan25, rate0 = "12,9", months0 = "10", byTerm0 = true) })
        shotTall("LoanTermsPayLow", direct { LoanTermsSheet(model(demo), 1, false, {}, {}, {}, date0 = jan25, rate0 = "14,9", pay0 = "1 000") })
        // Плавающая ставка: список «ставка с даты».
        shotTall("LoanRatesList", direct { LoanRatesSheet(model(floating), 1, {}, date0 = Date(2027, 6, 25), rate0 = "11,5", recalc0 = true) })
        shotTall("LoanRatesEmpty", direct { LoanRatesSheet(model(demo), 1, {}) })
        // 3.20: рефинансирование, сравнение.
        shotTall("LoanRefiEmpty", direct { LoanTermsSheet(model(demo), 1, true, {}, {}, {}) })
        shotTall("LoanRefiCompare", direct { LoanTermsSheet(model(demo), 1, true, {}, {}, {}, date0 = jan25, rate0 = "11,9", months0 = "24", fee0 = "3 000", ins0 = "500") })
        shotTall("LoanRefiMonthly", direct { LoanTermsSheet(model(demo), 1, true, {}, {}, {}, date0 = jan25, rate0 = "11,9", months0 = "24", fee0 = "3 000", ins0 = "500", insMonthly0 = true) })
        shotTall("LoanRefiLoss", direct { LoanTermsSheet(model(demo), 1, true, {}, {}, {}, date0 = jan25, rate0 = "14,5", months0 = "24", fee0 = "30 000") })
        // После «Принять»: новый кредит, старый закрыт, список в «Моих данных».
        shotTall("LoanRefiAfterNew", { App(model(refied), UiState(tab = 2, sheet = SheetReq("loan", id = "2"))) })
        shotTall("LoanRefiAfterOld", { App(model(refied), UiState(tab = 2, sheet = SheetReq("loan", id = "1"))) })
        shotTall("LoanRefiAfterData", { App(model(refied), UiState(screen = "data")) })
        // 3.18: лист кредита после смены ставки.
        shotTall("LoanTermsLoanSheet", { App(model(floating), UiState(tab = 2, sheet = SheetReq("loan", id = "1"))) })
        // Правка данных: без истории условий ставка и платёж исправляются, с историей только подсказка «Изменить с даты».
        shotTall("LoanEditFix", { App(model(demo), UiState(tab = 2, sheet = SheetReq("loan", id = "1", edit = true))) })
        shotTall("LoanEditWithHistory", { App(model(floating), UiState(tab = 2, sheet = SheetReq("loan", id = "1", edit = true))) })
    }
}
