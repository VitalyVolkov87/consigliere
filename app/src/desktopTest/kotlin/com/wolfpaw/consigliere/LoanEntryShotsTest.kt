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
 * Снимки задачи №33: форма кредита в трёх режимах (остаток сейчас, с даты выдачи, планирую новый), лист кредита
 * (счёт списания, дата выдачи, сумма, история платежей), правка и «Изменить с даты» для кредита с датой выдачи.
 * Файлы — папка app/build/shots, имена начинаются с LoanEntry.
 */
class LoanEntryShotsTest {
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
    private fun shotTall(name: String, content: @Composable () -> Unit) = render(name, 2600, content)
    private fun shotXTall(name: String, content: @Composable () -> Unit) = render(name, 3700, content)

    private fun model(p: Profile) = AppModel(null, { Demo.today }, p)

    private val demo = Demo.profile.copy(demo = false)

    /** Форма кредита как в мастере, вне шагов: те же списки категорий, что в приложении. */
    private fun form(d: LoanDraft, p: Profile = demo): @Composable () -> Unit = {
        val quick = CategoryEdits.quick(p, Demo.today).map { Cat(it.icon, androidx.compose.ui.graphics.Color(it.color), it.name) }
        CompositionLocalProvider(LocalInter provides interFamily(), LocalCats provides p.cats, LocalQuick provides quick) {
            val st = OnbState(Demo.today, p)
            Box(Modifier.fillMaxSize().background(C.bg)) { Column(Modifier.padding(16.dp)) { LoanForm(st, d, -1, {}) } }
        }
    }

    private fun draft(mode: LoanMode, init: LoanDraft.() -> Unit) = LoanDraft(mode).apply { pick(mode, Demo.today); init() }

    // Кредит с датой выдачи: 600 000 ₽ под 14,9% на 36 месяцев, выдан 14 марта 2025, платёж 20-го, списание с «Наличные».
    private val issued = issuedLoan("Ремонт квартиры", rub(600_000), Date(2025, 3, 14), 1490, 36, 20, demo.startMonth, account = "Наличные")
    // Новый кредит: 400 000 ₽ под 13,5% на 24 месяца, получу 25 февраля 2027 на покупку, платёж 25-го.
    private val planned = plannedLoan("Автокредит", rub(400_000), Date(2027, 2, 25), 1350, 24, 25, LoanEntry.BUY, "Бытовое", account = "Карта")
    private val cash = plannedLoan("Заём на руки", rub(150_000), Date(2027, 3, 10), 1600, 12, 10, LoanEntry.CASH)
    private val withAccount = demo.copy(loans = demo.loans.mapIndexed { i, l -> if (i == 1) l.copy(account = "Наличные") else l })
    private val all = demo.copy(loans = demo.loans + issued + planned)

    @Test fun shots() {
        // Три режима формы нового кредита.
        shotTall("LoanEntryFormBalance", form(draft(LoanMode.BALANCE) { name = "Потребкредит"; bal = "266 900"; rate = "14,9"; pay = "18 600"; account = "Наличные" }))
        shotTall("LoanEntryFormIssued", form(draft(LoanMode.ISSUED) {
            name = "Ремонт квартиры"; amount = "600 000"; rate = "14,9"; term = "36"; day = "20"; issued = Date(2025, 3, 14); account = "Наличные" }))
        shotTall("LoanEntryFormPlannedBuy", form(draft(LoanMode.PLANNED) {
            name = "Автокредит"; amount = "400 000"; rate = "13,5"; term = "24"; day = "25"; received = Date(2027, 2, 25); category = "Бытовое"; account = "Карта" }))
        shotTall("LoanEntryFormPlannedCash", form(draft(LoanMode.PLANNED) {
            name = "Заём на руки"; amount = "150 000"; rate = "16"; term = "12"; day = "10"; received = Date(2027, 3, 10); purpose = LoanEntry.CASH }))
        // Дата получения в прошлом для «Планирую новый» и кредит, который к началу плана уже погашен: подсказки.
        shotTall("LoanEntryFormIssuedPaidOff", form(draft(LoanMode.ISSUED) {
            name = "Старый"; amount = "30 000"; rate = "12"; term = "6"; day = "20"; issued = Date(2025, 3, 14) }))
        // Мастер: список кредитов со счётом списания и тремя способами ввода.
        shot("LoanEntryWizardList") { App(model(demo), UiState(screen = "setup").also { it.onbStep = 8; it.onbPreset = all.copy(loans = all.loans + cash) }) }

        // Лист кредита: с датой выдачи (история платежей), новый (до даты долга нет), со счётом списания.
        shotXTall("LoanEntrySheetIssued", { App(model(all), UiState(tab = 2, sheet = SheetReq("loan", id = "2"))) })
        shotTall("LoanEntrySheetPlanned", { App(model(all), UiState(tab = 2, sheet = SheetReq("loan", id = "3"))) })
        shotTall("LoanEntrySheetAccount", { App(model(withAccount), UiState(tab = 2, sheet = SheetReq("loan", id = "1"))) })
        shotTall("LoanEntryEditIssued", { App(model(all), UiState(tab = 2, sheet = SheetReq("loan", id = "2", edit = true))) })
        // «Изменить с даты» для кредита с датой выдачи: прошлая дата до начала плана, платёж 25 000 с 20 июня 2026.
        shotTall("LoanEntryChangePast", direct { LoanTermsSheet(model(all), 2, false, {}, {}, {}, date0 = Date(2026, 6, 20), pay0 = "25 000") })
        // Плановые строки нового кредита в феврале 2027: приход и покупка в день получения.
        shotTall("LoanEntryPlanDay", {
            val e = Engine(all)
            val day = e.incomes(YearMonth(2027, 2)).filter { it.ref.startsWith("loanin:") } + e.fixed(YearMonth(2027, 2)).filter { it.ref.startsWith("loanbuy:") }
            CompositionLocalProvider(LocalInter provides interFamily(), LocalCats provides all.cats) {
                Box(Modifier.fillMaxSize().background(C.bg)) { Column(Modifier.padding(16.dp)) { day.forEach { FlowOp(it, all, planned = true, withDate = true) } } }
            }
        })
    }

    private fun direct(content: @Composable () -> Unit): @Composable () -> Unit = {
        CompositionLocalProvider(LocalInter provides interFamily()) { Box(Modifier.fillMaxSize().background(C.bg)) { content() } }
    }
}
