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
 * Снимки задачи №19: будущая покупка (2.10, 2.11), разбивка чека, вопрос рядом со сверкой (2.12), возврат, лента.
 */
class PurchasesShotsTest {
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

    private val demo = Demo.profile.copy(demo = false)
    private val lines = listOf(SplitLine("Продукты", rub(2_000)), SplitLine("Бытовое", rub(1_000)))

    @Test fun shots() {
        val m = model(demo)
        // Будущая покупка: заранее занимает деньги части 25–30, со счёта спишется 28 ноября.
        shotTall("PurchaseFuture", direct { EntrySheet(m, m.now(), "spend", Date(2026, 11, 28), null, {}, text0 = "3 000") })
        // Разбивка чека: разнесено целиком / осталось разнести.
        shotTall("PurchaseSplit", direct { EntrySheet(m, m.now(), "spend", null, null, {}, text0 = "3 000", split0 = listOf("Продукты" to "2 000", "Бытовое" to "1 000")) })
        shotTall("PurchaseSplitLeft", direct { EntrySheet(m, m.now(), "spend", null, null, {}, text0 = "3 000", split0 = listOf("Продукты" to "2 000", "Бытовое" to "")) })
        // Трата рядом со сверкой: вопрос «уже в остатке или после сверки».
        val ask = ReconAsk(rub(860), "Карта", "Кафе", "Обед", Date(2026, 11, 16), emptyList())
        shot("PurchaseReconAsk", direct { EntrySheet(m, m.now(), "spend", Date(2026, 11, 16), null, {}, text0 = "860", ask0 = ask) })

        // Возврат: форма и запись с разбивкой, частично возвращённой.
        val bought = demo.copy(ops = demo.ops + Op("b", Date(2026, 11, 14), -rub(3_000), "Карта", "Продукты", "Магазин", split = lines))
        val mb = model(bought)
        val op = bought.ops.last()
        shot("RefundForm", direct { OpSheet(mb, op, {}, refund0 = true) })
        val refunded = Purchases.refund(bought, "b", rub(400), Demo.today, "r1", "Бытовое") ?: bought
        val mr = model(refunded)
        shotTall("RefundPurchase", direct { OpSheet(mr, refunded.ops.first { it.id == "b" }, {}) })
        shot("RefundRow", direct { OpSheet(mr, refunded.ops.first { it.id == "r1" }, {}) })

        // Правка суммы чека с разбивкой: строки остаются для правки, сохранить нельзя, пока сумма строк не равна сумме записи.
        shotTall("PurchaseEditSplitChanged", direct { OpSheet(mr, refunded.ops.first { it.id == "b" }, {}, text0 = "3 500") })
        // Возврат больше, чем осталось вернуть (покупка 3 000, возвращено 400): ошибка под формой, «Сохранить» недоступно.
        shot("RefundEditOverLimit", direct { OpSheet(mr, refunded.ops.first { it.id == "r1" }, {}, text0 = "3 100") })
        // Покупка меньше возвратов: куртка 2 000, возвращено 800, правка до 500.
        val jacket = demo.copy(ops = demo.ops + Op("j", Date(2026, 11, 5), -rub(2_000), "Карта", "Одежда", "Куртка"))
        val jr = Purchases.refund(jacket, "j", rub(800), Demo.today, "jr") ?: jacket
        shot("PurchaseEditBelowRefunds", direct { OpSheet(model(jr), jr.ops.first { it.id == "j" }, {}, text0 = "500") })

        // Лента: будущая покупка в части 25–30 и возврат в части 10–24.
        val future = bought.copy(ops = bought.ops + Op("f", Date(2026, 11, 28), -rub(3_000), "Карта", "Одежда", "Куртка"))
        shot("PurchaseMainFuture") { App(model(future), UiState(part = 2)) }
        shot("PurchaseMainRefund") { App(mr, UiState(part = 1)) }
    }
}
