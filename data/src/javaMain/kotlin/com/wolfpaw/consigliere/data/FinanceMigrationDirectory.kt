package com.wolfpaw.consigliere.data

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Сырой снимок боевого каталога перед явной миграцией 0.9 (B-757).
 *
 * Снимок это отдельная папка [SNAPSHOT_ROOT] внутри каталога данных, а не `backups`: дневные,
 * месячные и `replaced-` копии ведёт [FileProfileStore], и сырой снимок не должен попадать
 * в их список. В снимок идут [RAW_FILES], которые может изменить штатное сохранение:
 * `profile.json`, `ops.jsonl`, `ops.jsonl.owner` и прежний `profile.json.bak` (если он есть).
 * Каждый файл пишется с `fsync`, атомарно ставится на место и проверяется чтением.
 *
 * Восстановление возвращает снимок байт в байт, а файлы, которых до миграции не было
 * (`ops.jsonl.owner`, `.bak`), убирает. Временные файлы и сброс кешей [FileProfileStore]
 * делает сам `migrateFinance` после успешного восстановления.
 */
object FinanceMigrationDirectory {
    /** Этапы явной миграции каталога, на которых стенд может устроить сбой. */
    enum class Stage {
        /** Снимок уже записан и проверен; профиль ещё не читали. */
        AFTER_SNAPSHOT,

        /** Штатный load прочитал профиль; запись ещё не начиналась. */
        AFTER_LOAD,

        /** Временный profile.json.tmp записан и проверен, `.bak` ещё не тронут. */
        AFTER_TEMP_WRITE,

        /** `.bak` обновлён, временный профиль готов; основной файл ещё старый. */
        BEFORE_REPLACE,

        /** Основной файл уже заменён, штатный saveOutcome ещё не вернул итог. */
        AFTER_REPLACE,

        /** Штатное сохранение вернулось; контрольное чтение ещё не делали. */
        AFTER_SAVE,
    }

    /** Корень сырых снимков внутри каталога данных. В список копий профиля не входит. */
    const val SNAPSHOT_ROOT = "finance-snapshots"

    /** Файлы, которые снимаются до записи; порядок чтения. */
    val RAW_FILES: List<String> = listOf(
        FileProfileStore.MAIN_NAME,
        FileProfileStore.OPS_NAME,
        FileProfileStore.OPS_OWNER_NAME,
        FileProfileStore.BAK_NAME,
    )

    /** В каком порядке возвращать: основной файл последним, чтобы старые журнал и привязка уже были на месте. */
    private val RESTORE_ORDER: List<String> = listOf(
        FileProfileStore.OPS_NAME,
        FileProfileStore.OPS_OWNER_NAME,
        FileProfileStore.BAK_NAME,
        FileProfileStore.MAIN_NAME,
    )

    /** Снимок: папка с копиями и ровно те байты, которые были сняты. */
    class Snapshot internal constructor(
        val directory: File,
        val files: Map<String, ByteArray>,
    )

    /**
     * Снять сырые байты [RAW_FILES] в новую папку под [SNAPSHOT_ROOT]. При любой ошибке
     * недописанная папка удаляется и бросается [IOException]: до снимка писать нельзя.
     */
    fun snapshot(dir: File): Snapshot {
        val root = File(dir, SNAPSHOT_ROOT)
        if (!root.isDirectory && !root.mkdirs()) throw IOException("не удалось создать папку снимков: ${root.path}")
        var n = 1
        var snapshotDir = File(root, "snapshot-$n")
        while (snapshotDir.exists()) {
            n++
            snapshotDir = File(root, "snapshot-$n")
        }
        if (!snapshotDir.mkdirs()) throw IOException("не удалось создать папку снимка: ${snapshotDir.path}")
        val out = LinkedHashMap<String, ByteArray>()
        try {
            for (name in RAW_FILES) {
                val source = File(dir, name)
                if (!source.isFile) continue
                val bytes = source.readBytes()
                val copy = File(snapshotDir, name)
                writeSynced(copy, bytes)
                if (!copy.readBytes().contentEquals(bytes)) {
                    throw IOException("снимок $name не читается обратно")
                }
                out[name] = bytes
            }
            if (!out.containsKey(FileProfileStore.MAIN_NAME)) {
                throw IOException("в каталоге нет ${FileProfileStore.MAIN_NAME}: снимать нечего")
            }
        } catch (e: Exception) {
            snapshotDir.deleteRecursively()
            throw e
        }
        return Snapshot(snapshotDir, out)
    }

    /**
     * Вернуть [RAW_FILES] из снимка байт в байт. Файлы, которых до миграции не было, удаляются.
     * null значит восстановлено; строка это причина, по которой откат не удался.
     */
    fun restore(dir: File, snapshot: Snapshot): String? = try {
        for (name in RESTORE_ORDER) {
            val target = File(dir, name)
            val original = snapshot.files[name]
            if (original == null) {
                if (target.exists() && !target.delete()) throw IOException("не удалось убрать созданный файл $name")
                continue
            }
            val copy = File(snapshot.directory, name)
            if (!copy.isFile) throw IOException("в снимке нет файла $name")
            val bytes = copy.readBytes()
            if (!bytes.contentEquals(original)) throw IOException("снимок $name не совпал с исходными байтами")
            writeSynced(target, bytes)
            if (!target.readBytes().contentEquals(original)) {
                throw IOException("$name после отката не совпал с исходными байтами")
            }
        }
        null
    } catch (e: Exception) {
        e.message ?: "ошибка отката"
    }

    private fun writeSynced(file: File, bytes: ByteArray) {
        val temp = File(file.parentFile, file.name + ".tmp")
        try {
            FileOutputStream(temp).use { out ->
                out.write(bytes)
                out.flush()
                out.fd.sync()
            }
            moveAtomically(temp, file)
        } catch (e: IOException) {
            temp.delete()
            throw IOException("не удалось записать ${file.name}: ${e.message ?: "ошибка ввода вывода"}", e)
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
}
