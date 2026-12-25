package com.wolfpaw.consigliere.data

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Файловая часть миграции §12.2 (B-757, U03) для самодостаточного файла-выгрузки профиля:
 * `Временное/v2_profile.json`, `Заказчику/...json` и т.п.
 *
 * Порядок один: прочитать исходные байты → чистый план [FinanceMigration.plan] → синхронизированная
 * резервная копия рядом → временный файл рядом с профилем с `fsync` → проверка его чтением и
 * счётчиками → атомарная замена (`ATOMIC_MOVE`, запасной вариант `Files.move`) → контроль чтением.
 * При сбое до замены основной файл не тронут; при сбое после замены он возвращается из резервной
 * копии байт в байт. Сама миграция схемы 68 тождественна, поэтому `migrate` для неё ничего не пишет.
 *
 * Боевой каталог (`profile.json` + `ops.jsonl` + `ops.jsonl.owner`) ведёт явный слой
 * `FileProfileStore.financeMigrationPlan()` / `migrateFinance()`: план здесь только читает, а снимок
 * сырых файлов, запись штатными `load`/`saveOutcome` и откат живут в `FinanceMigrationDirectory`.
 * Из `FileProfileStore.load()` миграция не запускается: старые схемы читаются без записи.
 * Для старой схемы в папке с журналом `planDirectory` ставит `requiresStoreWrite = true`
 * (`canWrite = false`): переносить её `migrate(file)` не умеет и не должен.
 */
object FinanceMigrationFiles {
    /** Этапы, на которых стенд (или сбой) может прервать миграцию. */
    enum class Stage { AFTER_BACKUP, AFTER_TEMP_WRITE, AFTER_TEMP_VERIFY, AFTER_REPLACE }

    /**
     * Итог записи. [written] ложен и у отказа, и у тождественной миграции; [restored] значит,
     * что после сбоя после замены основной файл уже возвращён из резервной копии.
     */
    data class Outcome(
        val plan: FinanceMigration.Plan,
        val written: Boolean = false,
        val backup: String? = null,
        val restored: Boolean = false,
        val error: String? = null,
    ) {
        val ok: Boolean get() = error == null
    }

    /** Резервная копия по умолчанию лежит рядом с файлом: `profile.finance-backup.json`. */
    fun defaultBackup(file: File): File =
        File(file.parentFile, file.name.removeSuffix(".json") + ".finance-backup.json")

    /** План по файлу-выгрузке: файл только читается, байты и время изменения не трогаются. */
    fun plan(file: File): FinanceMigration.Plan {
        val text = try {
            file.readText(StandardCharsets.UTF_8)
        } catch (e: IOException) {
            return FinanceMigration.failed(null, "файл ${file.name} не читается: ${e.message ?: "ошибка чтения"}")
        }
        return FinanceMigration.plan(text)
    }

    /**
     * План для папки боевого хранилища (`profile.json` + внешний `ops.jsonl`), только для чтения.
     * Хвост журнала не подчищается: если он оборван, план это называет и не даёт писать.
     */
    fun planDirectory(dir: File): FinanceMigration.Plan {
        val main = File(dir, "profile.json")
        val text = try {
            main.readText(StandardCharsets.UTF_8)
        } catch (e: IOException) {
            return FinanceMigration.failed(null, "файл profile.json не читается: ${e.message ?: "ошибка чтения"}")
        }
        val version = schemaVersionOf(text)
        if (version == null) return FinanceMigration.failed(null, "в файле profile.json нет номера схемы")
        if (version > FinanceMigration.TARGET_SCHEMA) {
            return FinanceMigration.failed(version, "файл схемы $version новее известной ${FinanceMigration.TARGET_SCHEMA}")
        }
        if (version < ProfileCodec.SCHEMA_MIN) {
            return FinanceMigration.failed(version, "файл схемы $version старше ${ProfileCodec.SCHEMA_MIN}")
        }
        val file = try {
            ProfileCodec.decode(text)
        } catch (e: Exception) {
            return FinanceMigration.failed(version, "файл не разбирается: ${e.message ?: "ошибка разбора"}")
        }
        val journalName = file.opsJournal
        if (journalName.isBlank()) return FinanceMigration.planOf(file, version, text)
        val journal = File(main.parentFile ?: dir, journalName)
        if (!journal.isFile) return FinanceMigration.failed(version, "журнал записей $journalName не найден")
        val ownerFile = File(journal.parentFile ?: dir, FileProfileStore.OPS_OWNER_NAME)
        val owner = try {
            if (ownerFile.isFile) ownerFile.readText(StandardCharsets.UTF_8).trim() else null
        } catch (e: IOException) {
            return FinanceMigration.failed(version, "привязка журнала не читается: ${e.message ?: "ошибка чтения"}")
        }
        if (!owner.isNullOrBlank() && file.profileId.isNotBlank() && owner != file.profileId) {
            return FinanceMigration.failed(version, "журнал записей принадлежит профилю «$owner», основной файл это «${file.profileId}»")
        }
        val journalText = try {
            journal.readText(StandardCharsets.UTF_8)
        } catch (e: IOException) {
            return FinanceMigration.failed(version, "журнал записей $journalName не читается: ${e.message ?: "ошибка чтения"}")
        }
        val reading = try {
            OpsJournal.read(journalText, journalName)
        } catch (e: JournalLineException) {
            return FinanceMigration.failed(version, e.message ?: "журнал записей не читается")
        }
        val combined = file.copy(profile = file.profile.copy(ops = reading.ops))
        val p = FinanceMigration.planOf(combined, version, text)
        val tailProblem = if (reading.brokenTail) {
            "последняя строка журнала оборвана: FileProfileStore уберёт её при чтении; здесь только отчёт"
        } else {
            null
        }
        if (version != FinanceMigration.TARGET_SCHEMA) {
            return p.copy(
                needsWrite = true,
                canWrite = false,
                requiresStoreWrite = p.problem == null && p.duplicates.isEmpty() && tailProblem == null,
                migratedText = null,
                problem = p.problem ?: tailProblem,
            )
        }
        return if (reading.brokenTail) {
            p.copy(problem = tailProblem, canWrite = false)
        } else {
            p
        }
    }

    /**
     * Перенести самодостаточный файл-выгрузку на текущую схему с резервной копией и откатом.
     *
     * [fault] вызывается на этапах [Stage]; тест бросает из него ошибку или портит файл, чтобы
     * проверить отказ до замены и откат после неё. `Error` (как убийство процесса) не
     * перехватывается: после него на диске либо целый старый файл, либо уже целый новый.
     */
    fun migrate(
        file: File,
        backup: File = defaultBackup(file),
        fault: (Stage, File) -> Unit = { _, _ -> },
    ): Outcome {
        val original: ByteArray = try {
            file.readBytes()
        } catch (e: IOException) {
            return Outcome(FinanceMigration.failed(null, "файл ${file.name} не читается: ${e.message ?: "ошибка чтения"}"), error = "файл не прочитан")
        }
        val originalText = String(original, StandardCharsets.UTF_8)
        val plan = FinanceMigration.plan(originalText)
        plan.problem?.let { return Outcome(plan, error = it) }
        if (plan.duplicates.isNotEmpty()) {
            return Outcome(plan, error = "есть дубли: " + plan.duplicates.joinToString("; "))
        }
        if (!plan.canWrite) return Outcome(plan, error = "план не разрешает запись")
        if (!plan.needsWrite) return Outcome(plan)
        val targetText = plan.migratedText ?: return Outcome(plan, error = "в плане нет текста для записи")
        if (backup.absoluteFile == file.absoluteFile) {
            return Outcome(plan, error = "резервная копия совпадает с файлом профиля")
        }
        val targetBytes = targetText.toByteArray(StandardCharsets.UTF_8)
        val temp = File(file.parentFile, file.name + ".finance-migration.tmp")
        val backupTemp = File(backup.parentFile, backup.name + ".tmp")
        var replaced = false
        var backupDone = false

        fun fail(message: String): Outcome {
            var restored = false
            var note = message
            if (replaced) {
                try {
                    val saved = backup.readBytes()
                    if (!saved.contentEquals(original)) throw IOException("резервная копия не совпала с исходным профилем")
                    writeDirectSynced(temp, saved)
                    moveAtomically(temp, file)
                    if (!file.readBytes().contentEquals(original)) throw IOException("после восстановления файл не совпал с исходным")
                    restored = true
                } catch (e: Exception) {
                    note += "; откат не удался: ${e.message ?: "ошибка"}"
                }
            }
            deleteQuietly(temp)
            deleteQuietly(backupTemp)
            return Outcome(plan, backup = if (backupDone) backup.path else null, restored = restored, error = note)
        }

        try {
            // 1. Резервная копия ДО записи: синхронизирована, проверена чтением, атомарно на месте.
            backup.parentFile?.let { if (!it.isDirectory && !it.mkdirs()) throw IOException("не удалось создать папку резервной копии: ${it.path}") }
            writeDirectSynced(backupTemp, original)
            if (!backupTemp.readBytes().contentEquals(original)) throw IOException("резервная копия не совпала с исходным профилем")
            moveAtomically(backupTemp, backup)
            if (!backup.readBytes().contentEquals(original)) throw IOException("резервная копия не читается как исходный профиль")
            backupDone = true
            fault(Stage.AFTER_BACKUP, backup)

            // 2. Новый текст: во временный файл рядом с профилем, fsync, проверка чтением и счётчиками.
            writeDirectSynced(temp, targetBytes)
            fault(Stage.AFTER_TEMP_WRITE, temp)
            val tempRead = temp.readBytes()
            if (!tempRead.contentEquals(targetBytes)) throw IOException("временный файл не совпал с перенесённым текстом")
            val parsed = try {
                ProfileCodec.decode(String(tempRead, StandardCharsets.UTF_8))
            } catch (e: Exception) {
                throw IOException("временный файл не читается: ${e.message ?: "ошибка разбора"}")
            }
            if (parsed.schemaVersion != FinanceMigration.TARGET_SCHEMA) throw IOException("временный файл не той схемы")
            if (FinanceMigration.countsOf(parsed.profile) != plan.target) throw IOException("счётчики временного файла не совпали с планом")
            fault(Stage.AFTER_TEMP_VERIFY, temp)

            // 3. Атомарная замена основного файла: до неё старый файл не тронут.
            moveAtomically(temp, file)
            replaced = true
            fault(Stage.AFTER_REPLACE, file)

            // 4. Контроль после записи: прочитать заново, сверить схему, счётчики и повторный план.
            val finalText = file.readText(StandardCharsets.UTF_8)
            val finalFile = ProfileCodec.decode(finalText)
            if (finalFile.schemaVersion != FinanceMigration.TARGET_SCHEMA) throw IOException("после записи файл не схемы ${FinanceMigration.TARGET_SCHEMA}")
            if (FinanceMigration.countsOf(finalFile.profile) != plan.target) throw IOException("после записи счётчики профиля не совпали с планом")
            if (FinanceMigration.plan(finalText).needsWrite) throw IOException("повторный план после записи всё ещё требует миграции")
            return Outcome(plan, written = true, backup = backup.path)
        } catch (e: Exception) {
            return fail("миграция не записана: ${e.message ?: "ошибка"}")
        }
    }

    private fun writeDirectSynced(file: File, bytes: ByteArray) {
        FileOutputStream(file).use { out ->
            out.write(bytes)
            out.flush()
            out.fd.sync()
        }
    }

    private fun moveAtomically(from: File, to: File) {
        try {
            try {
                Files.move(from.toPath(), to.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (e: AtomicMoveNotSupportedException) {
                Files.move(from.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        } catch (e: IOException) {
            throw IOException("не удалось заменить ${to.name}: ${e.message ?: "ошибка переименования"}", e)
        }
    }

    private fun deleteQuietly(file: File) {
        try {
            if (file.exists()) file.delete()
        } catch (e: Exception) {
            // Временный файл не удалён: основной профиль от этого не меняется; причину скажет следующий запуск.
        }
    }
}
