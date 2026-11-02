package ru.vitaly.budget

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Test
import ru.vitaly.budget.data.AppState
import ru.vitaly.budget.data.Defaults
import java.io.File

/** Выгрузка профиля Виталия в файл для импорта в чистое приложение. */
class ExportProfileTest {
    @Test fun exportVitaly() {
        val s = Defaults.migrate(VitalyData.vitaly().copy(onboarded = true))
        val json = Json { encodeDefaults = true; prettyPrint = true }
        File("build").mkdirs()
        val text = json.encodeToString<AppState>(s)
        File("build/vitaly-profile.json").writeText(text)
        // в лог одной строкой (base64), чтобы забрать без артефактов
        println("PROFILE_B64:" + java.util.Base64.getEncoder().encodeToString(text.toByteArray()))
    }
}
