package com.wolfpaw.consigliere.sys

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import com.wolfpaw.consigliere.core.imports.StatementFile
import com.wolfpaw.consigliere.core.imports.readStatementFile
import com.wolfpaw.consigliere.data.FileProfileStore
import com.wolfpaw.consigliere.data.LoadResult
import com.wolfpaw.consigliere.data.SchemaMismatchException
import com.wolfpaw.consigliere.data.ProfileCodec
import com.wolfpaw.consigliere.data.decodeFileForTransfer
import com.wolfpaw.consigliere.data.replaceProfileFromImportOutcome
import com.wolfpaw.consigliere.data.ProfileFile
import com.wolfpaw.consigliere.ui.FileTransfer
import com.wolfpaw.consigliere.ui.PickedStatement
import com.wolfpaw.consigliere.ui.profileImportMessage
import com.wolfpaw.consigliere.ui.profileImportReplaced
import java.io.File

/**
 * Экспорт и импорт профиля через выбор файла Android.
 *
 * Экспорт отдаёт тот же профиль, только что прочитанный с устройства: версия схемы и все данные.
 * Импорт проверяет версию до замены, снимает копию текущего состояния и только потом пишет.
 * Файл из будущей версии не читается и не перезаписывается. Личные суммы в журнал не пишем.
 */
object ProfileTransfer {
    /** Куда приложение отдаёт результат выбора файла: ставит MainActivity. */
    var exportLauncher: ActivityResultLauncher<Intent>? = null
    var importLauncher: ActivityResultLauncher<Intent>? = null
    var csvLauncher: ActivityResultLauncher<Intent>? = null
    var opsLauncher: ActivityResultLauncher<Intent>? = null
    var statementLauncher: ActivityResultLauncher<Intent>? = null

    /** Последний ответ для строки состояния в настройках. */
    var lastMessage: String? = null

    private fun store(context: Context) = FileProfileStore(File(context.filesDir, "consigliere"))

    /** Что записать в файл, когда человек выберет место. Текст готовит экран отчёта. */
    private var pendingCsv: String = ""

    /** Флаг: готовится HTML-страница. Ей BOM не нужен, в отличие от CSV для Excel. */
    private var pendingHtml: Boolean = false

    /** Готовые байты выгрузки операций: BOM уже внутри, второй раз его не пишем. */
    private var pendingOps: ByteArray = ByteArray(0)

    fun fileName(): String {
        val now = java.time.LocalDate.now()
        return "consigliere-$now.json"
    }

    /** Попросить место и записать файл. */
    fun export(context: Context) {
        val launcher = exportLauncher ?: run {
            lastMessage = "Экспорт недоступен на этом экране"
            return
        }
        com.wolfpaw.consigliere.ui.FileTransfer.busy = true
        launcher.launch(
            Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "application/json"
                putExtra(Intent.EXTRA_TITLE, fileName())
            },
        )
    }

    /** Попросить файл и прочитать его с проверкой версии. */
    fun import(context: Context) {
        val launcher = importLauncher ?: run {
            lastMessage = "Импорт недоступен на этом экране"
            return
        }
        com.wolfpaw.consigliere.ui.FileTransfer.busy = true
        launcher.launch(
            Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
            },
        )
    }

    /** Попросить место и записать отчёт в CSV. */
    fun exportCsv(context: Context, text: String, name: String) {
        val launcher = csvLauncher ?: run {
            lastMessage = "Выгрузка недоступна на этом экране"
            return
        }
        pendingCsv = text
        pendingHtml = false
        com.wolfpaw.consigliere.ui.FileTransfer.busy = true
        launcher.launch(
            Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "text/csv"
                putExtra(Intent.EXTRA_TITLE, name)
            },
        )
    }

    /** Попросить место и записать годовой отчёт страницей HTML: её открывают в браузере и печатают. */
    fun exportHtml(context: Context, text: String, name: String) {
        val launcher = csvLauncher ?: run {
            lastMessage = "Выгрузка недоступна на этом экране"
            return
        }
        pendingCsv = text
        pendingHtml = true
        com.wolfpaw.consigliere.ui.FileTransfer.busy = true
        launcher.launch(
            Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "text/html"
                putExtra(Intent.EXTRA_TITLE, name)
            },
        )
    }

    /** Попросить файл и прочитать выписку как текст. Ошибка кодировки видна в листе импорта. */
    fun pickStatement(context: Context) {
        val launcher = statementLauncher ?: run {
            lastMessage = "Импорт выписки недоступен на этом экране"
            return
        }
        FileTransfer.busy = true
        launcher.launch(
            Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
            },
        )
    }

    /** Имя файла для подписи источника: без него повтор файла не отличить от другой выписки. */
    private fun displayName(context: Context, uri: Uri): String = try {
        val cursor = context.contentResolver.query(
            uri,
            arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),
            null,
            null,
            null,
        )
        cursor?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
            ?: uri.lastPathSegment
            ?: "выписка"
    } catch (e: Exception) {
        uri.lastPathSegment ?: "выписка"
    }

    /** Прочитать выбранный файл выписки и положить его в очередь листа импорта. */
    fun readStatement(context: Context, uri: Uri) {
        val name = displayName(context, uri)
        try {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            if (bytes == null) {
                FileTransfer.statementIncoming = PickedStatement(name, "", "Не удалось прочитать файл")
                return
            }
            when (val file = readStatementFile(bytes)) {
                is StatementFile.Text -> FileTransfer.statementIncoming = PickedStatement(name, file.text, "")
                is StatementFile.WrongEncoding ->
                    FileTransfer.statementIncoming = PickedStatement(name, "", file.message)
            }
        } catch (e: Exception) {
            FileTransfer.statementIncoming =
                PickedStatement(name, "", "Файл не читается: ${e.message ?: "ошибка"}")
        }
    }

    /** Попросить место и записать выгрузку операций. BOM уже внутри байтов. */
    fun exportOps(context: Context, bytes: ByteArray, name: String) {
        val launcher = opsLauncher ?: run {
            lastMessage = "Выгрузка недоступна на этом экране"
            return
        }
        pendingOps = bytes
        FileTransfer.busy = true
        launcher.launch(
            Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "text/csv"
                putExtra(Intent.EXTRA_TITLE, name)
            },
        )
    }

    /** Записать выгрузку операций в выбранный файл. */
    fun writeOps(context: Context, uri: Uri): String {
        val bytes = pendingOps
        if (bytes.isEmpty()) return done("Выгружать нечего")
        return try {
            context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                out.write(bytes)
                out.flush()
            } ?: return done("Не удалось открыть файл для записи")
            done("Операции сохранены в файл")
        } catch (e: Exception) {
            done("Не получилось сохранить: ${e.message ?: "ошибка"}")
        }
    }

    /** Записать отчёт в выбранный файл. BOM в начале: без него русский Excel читает кракозябры. */
    fun writeCsv(context: Context, uri: Uri): String {
        val text = pendingCsv
        if (text.isEmpty()) return done("Отчёт пуст: выгружать нечего")
        return try {
            context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                // CSV для Excel пишется с BOM, HTML без него: браузеру маркер в начале не нужен.
                if (!pendingHtml) out.write(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()))
                out.write(text.toByteArray(Charsets.UTF_8))
                out.flush()
            } ?: return done("Не удалось открыть файл для записи")
            done(if (pendingHtml) "Отчёт для печати сохранён" else "Отчёт сохранён в файл")
        } catch (e: Exception) {
            done("Не получилось сохранить: ${e.message ?: "ошибка"}")
        }
    }

    /** Записать профиль в выбранный файл. Возвращает текст для строки состояния. */
    fun writeTo(context: Context, uri: Uri): String {
        val loaded = when (val r = store(context).load()) {
            is LoadResult.Ok -> r
            else -> return done("Профиля нет: экспортировать нечего")
        }
        val text = ProfileCodec.encode(
            ProfileFile(
                profile = loaded.profile,
                appVersion = "export",
                savedAt = java.time.LocalDate.now().toString(),
                profileId = loaded.profileId,
                profileName = loaded.profileName,
            ),
        )
        return try {
            context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                out.write(text.toByteArray(Charsets.UTF_8))
                out.flush()
            } ?: return done("Не удалось открыть файл для записи")
            done("Профиль сохранён в файл")
        } catch (e: Exception) {
            done("Не получилось сохранить: ${e.message ?: "ошибка"}")
        }
    }

    /** Прочитать выбранный файл и заменить профиль. Возвращает текст для строки состояния. */
    fun readFrom(context: Context, uri: Uri): String {
        return try {
        val bytes = context.contentResolver.openInputStream(uri)?.use { input -> input.readBytes() }
            ?: return done("Не удалось прочитать файл")
        val incoming = decodeFileForTransfer(bytes)
        val today = com.wolfpaw.consigliere.core.Date.parse(java.time.LocalDate.now().toString())
        com.wolfpaw.consigliere.ui.incomingProfileProblem(incoming.profile, today)?.let {
            return done("Файл не загружен. " + it)
        }
        val s = store(context)
        // Копия текущего состояния и замена: пустой профиль после удаления приложения не мешает.
        val outcome = replaceProfileFromImportOutcome(
            s, incoming.profile, profileId = incoming.profileId, profileName = incoming.profileName,
        )
        done(profileImportMessage(outcome))
        } catch (e: SchemaMismatchException) {
            done("Файл другой схемы: ${e.message}")
        } catch (e: Exception) {
            done("Файл не читается: ${e.message ?: "ошибка"}")
        }
    }

    private fun done(message: String): String {
        lastMessage = message
        return message
    }
}

/** Подключение выбора файла к активити: два лончера и запись результата. */
fun ComponentActivity.registerProfileTransfer() {
    ProfileTransfer.exportLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            com.wolfpaw.consigliere.ui.FileTransfer.busy = false
            val uri = result.data?.data
            if (result.resultCode == Activity.RESULT_OK && uri != null) {
                com.wolfpaw.consigliere.ui.FileTransfer.message = ProfileTransfer.writeTo(this, uri)
            }
        }
    ProfileTransfer.csvLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            com.wolfpaw.consigliere.ui.FileTransfer.busy = false
            val uri = result.data?.data
            if (result.resultCode == Activity.RESULT_OK && uri != null) {
                com.wolfpaw.consigliere.ui.FileTransfer.message = ProfileTransfer.writeCsv(this, uri)
            }
        }
    ProfileTransfer.importLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            com.wolfpaw.consigliere.ui.FileTransfer.busy = false
            val uri = result.data?.data
            if (result.resultCode == Activity.RESULT_OK && uri != null) {
                val message = ProfileTransfer.readFrom(this, uri)
                com.wolfpaw.consigliere.ui.FileTransfer.message = message
                if (profileImportReplaced(message)) {
                    com.wolfpaw.consigliere.ui.FileTransfer.onImported?.invoke(message)
                }
            }
        }
    ProfileTransfer.opsLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            com.wolfpaw.consigliere.ui.FileTransfer.busy = false
            val uri = result.data?.data
            if (result.resultCode == Activity.RESULT_OK && uri != null) {
                com.wolfpaw.consigliere.ui.FileTransfer.message = ProfileTransfer.writeOps(this, uri)
            }
        }
    ProfileTransfer.statementLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            com.wolfpaw.consigliere.ui.FileTransfer.busy = false
            val uri = result.data?.data
            if (result.resultCode == Activity.RESULT_OK && uri != null) {
                ProfileTransfer.readStatement(this, uri)
            }
        }
}
