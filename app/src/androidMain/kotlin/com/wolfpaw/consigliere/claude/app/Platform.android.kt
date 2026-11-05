package com.wolfpaw.consigliere.claude.app

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import java.io.File
import java.io.FileOutputStream

@Composable
actual fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit) = BackHandler(enabled, onBack)

/**
 * Данные во внутренней папке приложения. Запись атомарная: сначала во временный файл с fsync,
 * прежняя версия становится .bak, затем временный файл переименовывается. При сбое читается .bak.
 */
class FileStorage(private val dir: File) : Storage {
    private val file = File(dir, "consigliere.json")
    private val backup = File(dir, "consigliere.json.bak")

    override fun read(): String? = when {
        file.exists() -> file.readText()
        backup.exists() -> backup.readText()
        else -> null
    }

    override fun write(text: String) {
        val tmp = File(dir, "consigliere.json.tmp")
        FileOutputStream(tmp).use { out ->
            out.write(text.toByteArray(Charsets.UTF_8))
            out.fd.sync()
        }
        if (file.exists() && !file.renameTo(backup)) error("Не удалось сохранить прежнюю версию данных")
        if (!tmp.renameTo(file)) error("Не удалось сохранить данные")
    }

    override fun keepCorrupt(text: String) {
        File(dir, "consigliere-unreadable-${System.currentTimeMillis()}.json").writeText(text)
    }
}
