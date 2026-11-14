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

/**
 * Снимки задачи №36: поле «Считать с» в мастере (первый шаг и шаг счетов с подписью «Остатки на …») и в «Моих данных» (строка и лист с остатками на дату).
 * Сегодня — 18 ноября 2026 (день учебного примера), точка отсчёта — 1 января 2026.
 */
class StartPointShotsTest {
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

    private val today = Demo.today
    private val jan1 = Date(2026, 1, 1)
    private val own = Demo.profile.copy(demo = false, planFrom = today)
    /** Свои данные с точкой отсчёта 1 января 2026 (остатки на эту дату введены). */
    private val fromJan = StartPoint.set(own, jan1, today, mapOf("Карта" to rub(20_000), "Наличные" to rub(2_000), "Вклад" to rub(30_000), "Подушка" to rub(20_000)))

    /** Свои данные с кредиткой с условиями, счётом с минусом и точкой сегодня: форма остатков берёт все четыре и кредитку. */
    private val terms = CardTerms("c1", GraceMode.MONTHS, 4, 5, 2790, 300, rub(150), 25)
    private val withCard = own.copy(accounts = own.accounts.filter { it.kind != Account.Kind.CARD } + listOf(
        Account("Минус", Account.Kind.OWN, -rub(1_500)),
        Account("Кредитка Сбер", Account.Kind.CARD, -rub(40_000), limit = rub(100_000), card = terms),
    ))

    private fun model(p: Profile) = AppModel(null, { today }, p)

    @Test fun shots() {
        // Мастер, первый шаг: «Считать с» по умолчанию сегодня и выбранное 1 января.
        shot("StartPointWizardToday") { App(model(Demo.profile), UiState(screen = "setup")) }
        shot("StartPointWizardJan") { App(model(Demo.profile), UiState(screen = "setup").also { it.onbPoint = jan1 }) }
        // Мастер, шаг счетов: «Остатки на 1 января 2026».
        shot("StartPointWizardAccounts") { App(model(Demo.profile), UiState(screen = "setup").also { it.onbStep = 3; it.onbPoint = jan1 }) }
        // «Мои данные»: строка «Считать с» и лист с остатками на дату.
        shotTall("StartPointData") { App(model(fromJan), UiState(screen = "data")) }
        shot("StartPointSheet") { App(model(fromJan), UiState(sheet = SheetReq("startpoint"))) }
        // Точка назад: поля остатков пустые и обязательны, «Сохранить» недоступна.
        shotTall("StartPointSheetBack") { App(model(withCard), UiState(sheet = SheetReq("startpoint", date = jan1))) }
        // Точка вперёд (из января на 1 марта): подставлен расчёт на эту дату.
        shotTall("StartPointSheetForward") { App(model(StartPoint.set(withCard, jan1, today, StartPoint.inputAccounts(withCard).associate { it.name to it.balance })), UiState(sheet = SheetReq("startpoint", date = Date(2026, 3, 1)))) }
        shot("StartPointSheetCalendar") { App(model(own), UiState(sheet = SheetReq("startpoint", edit = true))) }
        // «Сейчас» с точкой в прошлом.
        shot("StartPointNow") { App(model(fromJan)) }
    }

    @Test fun modelSetsPoint() {
        val m = model(own)
        // Назад без остатков на новую точку нельзя: ничего не сохраняется.
        m.setStartPoint(jan1)
        assertEquals(today, m.profile.planFrom)
        m.setStartPoint(jan1, mapOf("Карта" to rub(20_000)))
        assertEquals(today, m.profile.planFrom)
        m.setStartPoint(jan1, mapOf("Карта" to rub(20_000), "Наличные" to rub(3_000), "Вклад" to rub(30_000), "Подушка" to rub(20_000)))
        assertEquals(jan1, m.profile.planFrom)
        assertEquals(YearMonth(2026, 1), m.profile.startMonth)
        // Своих денег на 1 января: введённые 20 000 на карте и 3 000 наличными.
        assertEquals(rub(23_000), m.profile.reserveStart)
        // Дата в будущем не принимается.
        m.setStartPoint(today.plusDays(1))
        assertEquals(jan1, m.profile.planFrom)
        // Учебный пример точку не меняет.
        val d = model(Demo.profile)
        d.setStartPoint(jan1)
        assertEquals(null, d.profile.planFrom)
        assertEquals(own.ops.map { it.id }, m.profile.ops.map { it.id })
    }

    @Test fun formTakesOnlyFilledFields() {
        val accs = StartPoint.inputAccounts(withCard)
        assertEquals(listOf("Карта", "Наличные", "Вклад", "Подушка", "Минус", "Кредитка Сбер"), accs.map { it.name })
        // Пустое поле и мусор в запрос не попадают (не ноль); ноль, минус и долг кредитки читаются как есть.
        val got = startPointInput(accs, mapOf("Карта" to "12 000", "Наличные" to "", "Вклад" to "0", "Подушка" to "abc", "Минус" to "-1 500,50", "Кредитка Сбер" to "40 000"))
        assertEquals(mapOf("Карта" to rub(12_000), "Вклад" to 0L, "Минус" to -150_050L, "Кредитка Сбер" to -rub(40_000)), got)
        // Назад с неполными данными модель ничего не сохраняет, с полными сохраняет.
        val m = model(withCard)
        m.setStartPoint(jan1, got)
        assertEquals(today, m.profile.planFrom)
        m.setStartPoint(jan1, got + mapOf("Наличные" to rub(1_000), "Подушка" to rub(2_000)))
        assertEquals(jan1, m.profile.planFrom)
        assertEquals(-rub(40_000), m.profile.accounts.first { it.name == "Кредитка Сбер" }.balance)
        assertEquals(rub(12_000) + rub(1_000) - 150_050L, m.profile.reserveStart)
    }

    @Test fun wizardWithPastPoint() {
        // Мастер с точкой 1 января: остатки введены на неё, кредит «сейчас» пересчитан назад (300 000 при 12% и платеже 10 000: на 1 января 366 299,13).
        val st = OnbState(today, null)
        st.sync(); st.ensureAccounts()
        st.accounts[0] = Account("Карта", Account.Kind.OWN, rub(20_000))
        st.accounts += Account("Вклад", Account.Kind.SAVINGS, rub(5_000))
        st.loans += Loan("Кредит", rub(300_000), 1200, rub(10_000), day = 20)
        st.point = jan1
        val p = st.profile(null)
        assertEquals(jan1, p.planFrom)
        assertEquals(YearMonth(2026, 1), p.startMonth)
        assertEquals(jan1, p.balancesAt)
        assertEquals(rub(20_000), p.reserveStart)
        assertEquals(36_629_913L, p.loans.single().balance)
        assertEquals(rub(5_000), p.accounts.first { it.kind == Account.Kind.SAVINGS }.balance)
        // Точка сегодня: как раньше, ничего не пересчитывается.
        st.point = today
        val t = st.profile(null)
        assertEquals(today, t.planFrom)
        assertEquals(rub(300_000), t.loans.single().balance)
    }
}
