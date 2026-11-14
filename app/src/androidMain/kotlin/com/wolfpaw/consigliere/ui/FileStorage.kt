package com.wolfpaw.consigliere.ui

import java.io.File
import java.io.FileOutputStream

/** Данные во внутренней папке приложения. Запись атомарная: временный файл с fsync, прежняя версия — в .bak. */
class FileStorage(private val dir: File, private val onWritten: () -> Unit = {}) : Storage {
    private val file = File(dir, "consigliere.json")
    private val backup = File(dir, "consigliere.json.bak")

    override fun read(): String? = when {
        file.exists() -> file.readText()
        backup.exists() -> backup.readText()
        else -> null
    }

    override fun write(text: String) {
        val tmp = File(dir, "consigliere.json.tmp")
        FileOutputStream(tmp).use { out -> out.write(text.toByteArray(Charsets.UTF_8)); out.fd.sync() }
        if (file.exists()) { backup.delete(); file.renameTo(backup) }
        check(tmp.renameTo(file)) { "Не удалось сохранить данные" }
        onWritten() // после записи: виджет перечитает файл
    }

    override fun keepCorrupt(text: String) {
        File(dir, "consigliere-unreadable-${System.currentTimeMillis()}.json").writeText(text)
    }
}
