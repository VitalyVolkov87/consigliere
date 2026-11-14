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
 * Снимки задачи №14: кредитка, снятие и переводы, комиссии, условия с даты. Макет 3.17.
 * Файлы — папка app/build/shots, имена начинаются с CardCash.
 */
class CardCashShotsTest {
    private val out = File("build/shots").apply { mkdirs() }

    private fun shot(name: String, content: @Composable () -> Unit) = render(name, 1688, content)

    /** Высокий снимок: для форм и листов, которые на обычном экране прокручиваются. */
    private fun shotTall(name: String, content: @Composable () -> Unit) = render(name, 2600, content)

    /** Очень высокий снимок: лист условий карты с блоком снятия и порядком погашения не помещается в обычную высоту. */
    private fun shotXTall(name: String, content: @Composable () -> Unit) = render(name, 3700, content)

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
    private val cash = CashTerms(rateBp = 5990, feePctBp = 390, feeMin = rub(390), grace = false)

    /** Карта с условиями [t] и долгом [debt] на учебном примере. */
    private fun cardProfile(t: CardTerms, debt: Kop, ops: List<Op> = emptyList()): Profile {
        val p = demo.copy(accounts = demo.accounts.map { if (it.kind == Account.Kind.CARD) it.copy(balance = -debt) else it })
        return AccountEdits.setCardTerms(p, "Кредитка", t).let { it.copy(ops = it.ops + ops) }
    }

    // Минимум 20% от долга: долг 40 000 закрывается за год, на графике видна точка закрытия.
    private val fast = CardTerms("c1", GraceMode.MONTHS, 4, 5, 2790, 2000, rub(2_600), 25, cash = cash)
    // Минимум 5%: долг 118 400 за время плана не закрывается.
    private val slow = CardTerms("c1", GraceMode.MONTHS, 4, 5, 2790, 500, rub(2_600), 25, cash = cash)

    // Минимум 3% без фиксированной суммы: на снятии 51 950 минимум 1 558,50 меньше процентов за месяц (≈ 2 593,10).
    private val weak = CardTerms("c1", GraceMode.MONTHS, 4, 5, 2790, 300, 0, 25, cash = cash)

    private fun withdrawal(p: Profile, rub: Long, to: String = "Карта") = CardCash.transfer(p, "Кредитка", to, rub(rub), Demo.today, "Кредитка → $to") { "w${rub}-$to" }

    @Test fun shots() {
        // 3.17: лист карты, график закрытия долга. Долг 40 000 + снятие 20 000 с комиссией: закрывается в срок плана.
        val closing = withdrawal(cardProfile(fast, rub(40_000)), 20_000)
        shotTall("CardCashSheetCloses") { App(model(closing), UiState(tab = 2, sheet = SheetReq("card", account = "Кредитка"))) }
        // Долг 118 400, платят минимум: за время плана не закроется.
        shot("CardCashSheetNoClose") { App(model(cardProfile(slow, rub(118_400))), UiState(tab = 2, sheet = SheetReq("card", account = "Кредитка"))) }
        // Минимум меньше процентов по снятию: предупреждение на листе карты и в форме перевода; на карте с минимумом 20% его нет (снимки выше).
        shotTall("CardCashSheetMinBelowInterest") { App(model(withdrawal(cardProfile(weak, 0), 50_000)), UiState(tab = 2, sheet = SheetReq("card", account = "Кредитка"))) }
        val weakForm = cardProfile(weak, 0)
        shotTall("CardCashTransferMinBelowInterest", direct { EntrySheet(model(weakForm), model(weakForm).now(), "transfer", null, "Кредитка", {}, text0 = "50 000", to0 = "Карта") })
        // Изменения условий: прошлая смена и будущая; кнопка «Изменить условия с даты».
        val changed = cardProfile(fast.changedFrom(Date(2026, 12, 1), rateBp = 2690).changedFrom(Date(2027, 1, 25), rateBp = 2490, cashRateBp = 4990), rub(40_000))
        shot("CardCashChanges") { App(model(changed), UiState(tab = 2, sheet = SheetReq("card", account = "Кредитка", id = "2"))) }
        shot("CardCashChangesEmpty") { App(model(cardProfile(fast, rub(40_000))), UiState(tab = 2, sheet = SheetReq("card", account = "Кредитка", id = "2"))) }
        // Форма «Изменить условия с даты»: пустая и с предпросмотром.
        shotTall("CardCashChangeEmpty", direct { CardChangeSheet(model(cardProfile(fast, rub(40_000))), "Кредитка", {}) })
        shotTall("CardCashChangeFilled", direct { CardChangeSheet(model(cardProfile(fast, rub(40_000))), "Кредитка", {},
            date0 = Date(2027, 1, 25), rate0 = "19,9", minPct0 = "10", cashRate0 = "49,9") })
        // Условия карты: пропуск минимума, три варианта; снятие и переводы со своей ставкой и комиссией.
        shotTall("CardCashTerms", direct { CardTermsSheet(model(cardProfile(fast.copy(onMiss = MissPolicy.KEEP_WITH_FINE, missFine = rub(500), missFineBp = 100,
            cash = cash.copy(grace = true)), rub(40_000))), "Кредитка", {}, {}) })
        // Порядок погашения: выбран «сначала снятие» (по умолчанию «сначала покупки»), снятие без льготы; низ листа целиком.
        shotXTall("CardCashTermsOrder", direct { CardTermsSheet(model(cardProfile(fast.copy(repayOrder = RepayOrder.CASH_FIRST), rub(40_000))), "Кредитка", {}, {}) })
        shotXTall("CardCashTermsOrderDefault", direct { CardTermsSheet(model(cardProfile(fast, rub(40_000))), "Кредитка", {}, {}) })
        shotTall("CardCashTermsDefault", direct { CardTermsSheet(model(cardProfile(slow.copy(cash = null), rub(40_000))), "Кредитка", {}, {}) })
        // Форма перевода с кредитки: сколько это стоит. Без льготы, с льготой, на накопления, без условий снятия, без суммы.
        val form = cardProfile(fast, rub(40_000))
        shotTall("CardCashTransferNoGrace", direct { EntrySheet(model(form), model(form).now(), "transfer", null, "Кредитка", {}, text0 = "50 000", to0 = "Карта") })
        val graceForm = cardProfile(fast.copy(cash = cash.copy(grace = true)), rub(40_000))
        shotTall("CardCashTransferGrace", direct { EntrySheet(model(graceForm), model(graceForm).now(), "transfer", null, "Кредитка", {}, text0 = "50 000", to0 = "Карта") })
        shotTall("CardCashTransferSavings", direct { EntrySheet(model(form), model(form).now(), "transfer", null, "Кредитка", {}, text0 = "20 000", to0 = "Вклад") })
        val plainForm = cardProfile(fast.copy(cash = null), rub(40_000))
        shotTall("CardCashTransferNoTerms", direct { EntrySheet(model(plainForm), model(plainForm).now(), "transfer", null, "Кредитка", {}, text0 = "50 000", to0 = "Карта") })
        shotTall("CardCashTransferEmpty", direct { EntrySheet(model(form), model(form).now(), "transfer", null, "Кредитка", {}, to0 = "Карта") })
        // После записи перевода: долг карты вырос, на «Карте» деньги, комиссия потратила жизнь.
        val done = withdrawal(form, 50_000)
        shot("CardCashAfterNow") { App(model(done), UiState()) }
        shot("CardCashAfterAccounts") { App(model(done), UiState(sheet = SheetReq("accounts"))) }
        // План: долг кредитки с льготой в графике долга и в капитале.
        shot("CardCashPlanLoans") { App(model(done), UiState(tab = 1).also { it.planSet = 2 }) }
        shot("CardCashPlanCapital") { App(model(done), UiState(tab = 1).also { it.planSet = 4 }) }
        shot("CardCashGoals") { App(model(done), UiState(tab = 2)) }
    }
}
