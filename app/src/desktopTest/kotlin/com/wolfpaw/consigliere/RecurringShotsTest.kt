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
 * Снимки задачи №18: форма повтора (макет 2.13) для траты, дохода и перевода, вопрос правки «только эта / эта и дальше»
 * (2.19), удаление с последствиями (2.20), список в «Моих данных», лента и перенос даты выплаты зарплаты.
 */
class RecurringShotsTest {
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

    private fun direct(content: @Composable () -> Unit): @Composable () -> Unit = {
        CompositionLocalProvider(LocalInter provides interFamily()) { Box(Modifier.fillMaxSize().background(C.bg)) { content() } }
    }

    private fun model(p: Profile) = AppModel(null, { Demo.today }, p)

    private val music = Recurring("music", "Подписка на музыку", RecKind.SPEND, rub(299), Date(2026, 11, 20), category = "Развлечения")
    private val save = Recurring("save", "Откладываю на отпуск", RecKind.TRANSFER, rub(3_000), Date(2026, 11, 20), RecPeriod.DAYS, days = 14, to = "Вклад")
    private val garage = Recurring("garage", "Аренда гаража", RecKind.INCOME, rub(4_000), Date(2026, 12, 15), RecPeriod.QUARTER)

    @Test fun shots() {
        val demo = Demo.profile.copy(demo = false)
        val m = model(demo)

        // Форма: одна на трату, доход и перевод; блок «Повтор» с периодом и окончанием.
        shotTall("RecFormSpend", direct { EntrySheet(m, m.now(), "spend", null, null, {}, text0 = "299", rep0 = 1) })
        shotTall("RecFormSpendEnd", direct { EntrySheet(m, m.now(), "spend", null, null, {}, text0 = "30 000", rep0 = 3, repEnd0 = Date(2029, 11, 18)) })
        shotTall("RecFormIncome", direct { EntrySheet(m, m.now(), "income", Date(2026, 12, 15), null, {}, text0 = "4 000", src0 = "new", rep0 = 2) })
        shotTall("RecFormTransfer", direct { EntrySheet(m, m.now(), "transfer", null, null, {}, text0 = "3 000", rep0 = 4) })

        // Правка и удаление одного повторения.
        val full = model(demo.copy(recurring = listOf(music, save, garage)))
        val f = full.engine.occurrences(music, Demo.today).first()
        shotTall("RecEditOne", direct { RecurringSheet(full, f, music, {}) })
        shotTall("RecEditFrom", direct { RecurringSheet(full, f, music, {}, scope0 = 1) })
        // «Эту и дальше»: сколько правок отдельных будущих дат пропадёт (пропуск, другая сумма, перенос даты).
        var withEdits = demo.copy(recurring = listOf(music, save, garage))
        withEdits = RecurringEdits.deleteOne(withEdits, music, Date(2027, 1, 20))
        withEdits = RecurringEdits.editOne(withEdits, music, Date(2027, 2, 20), rub(349))
        withEdits = RecurringEdits.editOne(withEdits, music, Date(2027, 3, 20), rub(299), Date(2027, 3, 22))
        val edited = model(withEdits)
        val fe = edited.engine.occurrences(music, Demo.today).first()
        shotTall("RecEditFromLost", direct { RecurringSheet(edited, fe, music, {}, scope0 = 1) })
        // Перевод на накопления: «Куда» без кредитки и кредита.
        val tf = full.engine.occurrences(save, Demo.today).first()
        shotTall("RecEditTransferFrom", direct { RecurringSheet(full, tf, save, {}, scope0 = 1) })
        // Доход уже пришёл по факту: «Эту и дальше» его не меняет.
        val g0 = full.engine.incomes(Date(2026, 12, 15).ym).first { it.ref.startsWith("rec:garage") }
        val paid = model(Reconcile.executePlanned(full.profile, g0, Date(2026, 12, 16), rub(3_900), "Карта"))
        val g1 = paid.engine.incomes(Date(2026, 12, 15).ym).first { it.ref.startsWith("rec:garage") }
        shotTall("RecEditFromDone", direct { RecurringSheet(paid, g1, garage, {}, scope0 = 1) })
        shot("RecDeleteAsk", direct { RecurringSheet(full, f, music, {}, del0 = -1) })
        shot("RecDeleteOne", direct { RecurringSheet(full, f, music, {}, del0 = 0) })
        shot("RecDeleteFrom", direct { RecurringSheet(full, f, music, {}, del0 = 1) })
        val t = full.engine.occurrences(save, Demo.today).first()
        shot("RecDeleteTransfer", direct { RecurringSheet(full, t, save, {}, del0 = 1) })

        // Лента «Сейчас» и список в «Моих данных».
        shot("RecMain") { App(full, UiState(part = 1)) }
        shotTall("RecData") { App(full, UiState(screen = "data")) }

        // Перенос даты выплаты: суббота (предупреждения), уже перенесённая выплата.
        val adv = m.engine.incomes(Demo.today.ym).first { it.ref.startsWith("advance:") }
        shotTall("RecSalaryMove", direct { SalarySheet(m, adv, {}, moveTo0 = Date(2026, 11, 28), onWork = {}) })
        val moved = model(PayMove.move(demo, adv, Date(2026, 11, 27)))
        val adv2 = moved.engine.incomes(Demo.today.ym).first { it.ref == adv.ref }
        shotTall("RecSalaryMoved", direct { SalarySheet(moved, adv2, {}, onWork = {}) })
    }
}
