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
        File("build/vitaly-profile.json").writeText(json.encodeToString<AppState>(s))
    }
}
