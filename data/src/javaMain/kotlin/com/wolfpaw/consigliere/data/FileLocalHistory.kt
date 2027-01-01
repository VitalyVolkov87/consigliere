package com.wolfpaw.consigliere.data

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.model.Profile
import java.io.*
import java.nio.file.Files
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.UUID
import java.util.concurrent.Executors
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/** Отдельный каталог внутри закрытых файлов приложения. Порядок записей сохраняется
 * и при пересоздании Activity. Чтение журнала дожидается ранее поставленных записей. */
class FileLocalHistory(private val root: File) : LocalHistory {
    companion object {
        private val writer = Executors.newSingleThreadExecutor { task ->
            Thread(task, "consigliere-history").apply { isDaemon = true }
        }
        private val stamp = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
    }
    @Volatile override var warning: String? = null
        private set

    private fun dir(id: String): File {
        require(id.isNotBlank())
        return File(root, UUID.nameUUIDFromBytes(id.toByteArray()).toString())
    }

    private fun entries(id: String) = dir(id).listFiles().orEmpty()
        .filter { it.isFile && it.name.matches(Regex("r[0-9]+[.]gz")) }
        .sortedByDescending { it.name }

    private fun save(file: File, write: (DataOutputStream) -> Unit) {
        val folder = requireNotNull(file.parentFile)
        check(folder.isDirectory || folder.mkdirs() || folder.isDirectory)
        val pending = File.createTempFile("writing-", ".tmp", folder)
        try {
            DataOutputStream(GZIPOutputStream(pending.outputStream().buffered())).use(write)
            Files.move(pending.toPath(), file.toPath())
        } finally {
            pending.delete()
        }
    }

    private fun input(f: File) = DataInputStream(GZIPInputStream(f.inputStream().buffered()))
    private fun DataOutputStream.profile(id: String, p: Profile) {
        val bytes = ProfileCodec.encode(ProfileFile(profileId = id, profile = p)).toByteArray()
        writeInt(bytes.size)
        write(bytes)
    }
    private fun DataInputStream.profile(id: String): Profile {
        val size = readInt()
        require(size in 1..64_000_000)
        val bytes = ByteArray(size)
        readFully(bytes)
        val file = ProfileCodec.decode(bytes.decodeToString())
        require(file.profileId == id)
        return file.profile
    }

    override fun record(id: String, before: Profile, after: Profile, date: Date, undo: Boolean) {
        val time = LocalDateTime.now().format(stamp)
        writer.execute {
            try {
                if (before.copy(mainChanges = after.mainChanges, closedParts = after.closedParts) == after) return@execute
                val last = entries(id).firstOrNull()?.nameWithoutExtension?.drop(1)?.toLongOrNull() ?: 0L
                val seq = maxOf(System.currentTimeMillis(), last + 1)
                val file = File(dir(id), "r" + seq.toString().padStart(18, '0') + ".gz")
                save(file) {
                    it.writeUTF(id)
                    it.writeUTF(time)
                    it.writeUTF((if (undo) "Отмена · " else "") + revisionTitle(before, after))
                    it.profile(id, before)
                    it.profile(id, after)
                }
                entries(id).drop(50).forEach { it.delete() }
            } catch (_: Exception) {
                warning = "Одно из изменений не попало в журнал. Проверьте свободное место."
            }
        }
    }

    override fun revisions(id: String): List<Revision> = writer.submit<List<Revision>> {
        entries(id).mapNotNull { f ->
            try {
                input(f).use {
                    require(it.readUTF() == id)
                    Revision(f.name, it.readUTF(), it.readUTF())
                }
            } catch (_: Exception) {
                warning = "Часть журнала не удалось прочитать."
                null
            }
        }
    }.get()

    override fun revert(id: String, key: String, current: Profile): Profile? {
        val file = entries(id).singleOrNull { it.name == key } ?: return null
        return input(file).use {
            require(it.readUTF() == id)
            it.readUTF()
            it.readUTF()
            val old = it.profile(id)
            val changed = it.profile(id)
            check(it.read() == -1)
            undoRevision(old, changed, current)
        }
    }

    override fun month(id: String, ym: YearMonth): RecordedMonth? {
        val file = File(dir(id), "m$ym.gz")
        if (!file.isFile) return null
        return input(file).use {
            require(it.readUTF() == id)
            historyJson.decodeFromString(RecordedMonth.serializer(), it.readBytes().decodeToString())
                .also { row -> require(row.month == ym) }
        }
    }

    override fun freeze(id: String, value: RecordedMonth) {
        require(value.month < value.captured.ym)
        val f = File(dir(id), "m${value.month}.gz")
        if (f.exists()) return
        try {
            save(f) {
                it.writeUTF(id)
                it.write(historyJson.encodeToString(RecordedMonth.serializer(), value).toByteArray())
            }
        } catch (_: java.nio.file.FileAlreadyExistsException) {
            // Другой экран уже зафиксировал этот месяц.
        }
    }

    override fun forget(id: String) {
        writer.execute {
            dir(id).listFiles().orEmpty().filter { it.isFile }.forEach { it.delete() }
            dir(id).delete()
        }
    }
}
