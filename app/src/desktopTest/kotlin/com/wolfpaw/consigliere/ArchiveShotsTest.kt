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
 * Снимки задачи №20: архивы «Моих данных» (закончившаяся работа, закрытый кредит, закрытый счёт) свёрнутые и раскрытые,
 * окончание работы и возврат, закрытие кредита и возврат, блокировка входа, предупреждение радара о переводе с накоплений.
 */
class ArchiveShotsTest {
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

    private fun shotTall(name: String, content: @Composable () -> Unit) = render(name, 2800, content)
    private fun shotLong(name: String, content: @Composable () -> Unit) = render(name, 5200, content)

    private fun direct(content: @Composable () -> Unit): @Composable () -> Unit = {
        CompositionLocalProvider(LocalInter provides interFamily()) { Box(Modifier.fillMaxSize().background(C.bg)) { content() } }
    }

    private fun model(p: Profile) = AppModel(null, { Demo.today }, p)

    private val demo = Demo.profile.copy(demo = false)
    private val old = Job("old", "Прежняя работа", listOf(JobTerms(Date(2025, 1, 1), rub(40_000))), endedOn = Date(2026, 9, 30))
    private val shut = Loan("Рассрочка", rub(30_000), 0, rub(5_000), 10, closedOn = Date(2026, 10, 20), closedByUser = true)
    private val archived = demo.copy(jobs = demo.jobs + old, loans = demo.loans + shut, closedAccounts = listOf(Account("Старая карта", Account.Kind.OWN, 0)))
    private val back = Recurring("back", "Из накоплений", RecKind.TRANSFER, rub(20_000), Date(2026, 12, 5), account = "Вклад", to = "Карта")

    @Test fun shots() {
        // 4.01: архивы свёрнуты (по умолчанию) и раскрыты; в конце экрана настройки.
        shotLong("ArchiveDataCollapsed", { App(model(archived), UiState(screen = "data")) })
        ArchiveShots.open = true
        shotLong("ArchiveDataOpen", { App(model(archived), UiState(screen = "data")) })
        ArchiveShots.open = false

        // 4.22: настройки с блокировкой входа (Android) и экран закрытого приложения.
        AppLock.supported = true; AppLock.enabled = true
        shotLong("ArchiveSettingsLockOn", { App(model(demo), UiState(screen = "data")) })
        shotTall("ArchiveLockScreen", direct { LockScreen() })
        AppLock.supported = false; AppLock.enabled = false

        // Работа: форма «Закончить работу», календарь, закончившаяся работа с возвратом.
        shotTall("ArchiveWorkSheet", { App(model(archived), UiState(tab = 2, sheet = SheetReq("work", id = "job"))) })
        shotTall("ArchiveJobEndOpen", direct { Column(Modifier.padding(16.dp)) { JobEndBlock(model(archived), Demo.job, {}, open0 = true) } })
        shotTall("ArchiveWorkEnded", { App(model(archived), UiState(tab = 2, sheet = SheetReq("work", id = "old"))) })

        // Кредит: закрыть датой, закрытый мной кредит с возвратом.
        shotTall("ArchiveLoanSheet", { App(model(archived), UiState(tab = 2, sheet = SheetReq("loan", id = "1"))) })
        shotTall("ArchiveLoanCloseOpen", direct { Column(Modifier.padding(16.dp)) { LoanCloseBlock(model(archived), 1, {}, open0 = true) } })
        shotTall("ArchiveLoanClosed", { App(model(archived), UiState(tab = 2, sheet = SheetReq("loan", id = "2"))) })
        shotTall("ArchiveLoanReturn", direct { Column(Modifier.padding(16.dp)) { LoanReturnBlock(model(archived), 2, shut, {}) } })

        // Радар: перевод с накоплений больше их остатка.
        val short = demo.copy(recurring = listOf(back))
        shotTall("ArchiveRadarSavings", direct { RadarSheet(model(short), {}) {} })
    }
}
