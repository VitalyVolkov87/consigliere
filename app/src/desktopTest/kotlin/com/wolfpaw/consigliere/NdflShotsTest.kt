package com.wolfpaw.consigliere

import androidx.compose.runtime.Composable
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import com.wolfpaw.consigliere.core.*
import com.wolfpaw.consigliere.ui.*
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import kotlin.test.Test

/**
 * Снимки задачи №27 «НДФЛ по накопленной годовой базе»: 390×844 dp, плотность 2.
 * Файлы — папка app/build/shots, имена начинаются с Ndfl.
 * Лист работы в «Моих данных»: поля «Доход с 1 января до начала учёта» пустые и заполненные.
 * «Как посчитано» зарплаты: одна ставка и переход порога 2,4 млн в этой выплате.
 */
class NdflShotsTest {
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

    private val base = Demo.profile.copy(demo = false)

    /** До 1 ноября введено 2 380 000 основной базы и 900 000 районной: зарплата за октябрь (10 ноября) проходит порог 2,4 млн. */
    private val crossing = base.copy(jobs = listOf(Demo.job.copy(yearBaseMain = rub(2_380_000), yearBaseDistrict = rub(900_000))))

    @Test fun shots() {
        shotTall("NdflWorkEmpty") { App(model(base), UiState(screen = "data", sheet = SheetReq("work", id = "job"))) }
        shotTall("NdflWorkFilled") { App(model(crossing), UiState(screen = "data", sheet = SheetReq("work", id = "job"))) }

        // «Как посчитано» зарплаты за октябрь: в учебном примере база мала, ставка одна.
        val plain = model(base)
        val salPlain = plain.engine.incomes(YearMonth(2026, 11)).first { it.title.startsWith("Зарплата") }
        shotTall("NdflHowCalcRate") { App(plain, UiState(part = 1, sheet = SheetReq("flow", flow = salPlain))) }

        // С введённой базой та же зарплата проходит порог: ставки 13% и 15%.
        val over = model(crossing)
        val salOver = over.engine.incomes(YearMonth(2026, 11)).first { it.title.startsWith("Зарплата") }
        shotTall("NdflHowCalcThreshold") { App(over, UiState(part = 1, sheet = SheetReq("flow", flow = salOver))) }
    }
}
