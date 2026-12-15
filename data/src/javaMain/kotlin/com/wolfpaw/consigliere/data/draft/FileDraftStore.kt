package com.wolfpaw.consigliere.data.draft

import com.wolfpaw.consigliere.data.headSchemaVersion
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Черновик мастера в файле рядом с профилем (`wizard-draft.json`, `wizard-draft-demo.json`).
 *
 * Правила те же, что у профиля, и по той же причине: человека нельзя оставить без ввода.
 *
 * 1. Пишем во временный файл, сбрасываем на диск и проверяем чтением: оборванная запись не портит черновик.
 * 2. Замена основного делается `ATOMIC_MOVE`: человек видит либо старый черновик, либо новый.
 * 3. Прежний черновик уходит в `.bak`, но только если сам читается: битый файл не затирает годную копию.
 *    Если прежний черновик не разобрался, он сохраняется копией `.broken`, и ввод не исчезает молча.
 * 4. Черновик из более новой версии приложения не читается: поля, которых этот APK не знает, потерялись бы.
 * 5. Ошибка записи возвращается строкой, а не бросается: мастер показывает её и продолжает ввод.
 * 6. Файл из нуля байт это не битый черновик, а его отсутствие: причина человеку не называется (`B-178`).
 */
class FileDraftStore(private val dir: File) : DraftStore {

    override fun load(slot: DraftSlot): DraftLoad {
        if (!dir.isDirectory) {
            return if (dir.exists()) DraftLoad.Failed("папка данных не папка: ${dir.path}") else DraftLoad.Empty
        }
        val tried = mutableListOf<String>()
        for (name in listOf(slot.fileName, slot.bakFileName)) {
            val file = File(dir, name)
            if (!file.isFile) continue
            when (val result = read(file)) {
                is DraftLoad.Ok -> return result
                is DraftLoad.Failed -> tried += result.reason
                DraftLoad.Empty -> Unit
            }
        }
        // Ни одного файла не было: черновика нет, мастер начинается с первого шага. Это не ошибка.
        if (tried.isEmpty()) return DraftLoad.Empty
        return DraftLoad.Failed(tried.joinToString("; "))
    }

    override fun save(slot: DraftSlot, place: DraftPlace, draft: WizardDraft, editedAt: String): String? {
        val text = try {
            WizardDraftCodec.encode(
                WizardDraftFile(
                    section = place.section,
                    stepInSection = place.step,
                    editedAt = editedAt,
                    draft = draft,
                ),
            )
        } catch (e: Exception) {
            return "черновик не удалось превратить в текст: ${e.message ?: "ошибка кодирования"}"
        }
        // Проверка в памяти: то, что пишем, обязано читаться обратно, иначе лучше не писать вовсе.
        verification(text)?.let { return "черновик не читается после кодирования: $it" }
        if (!dir.isDirectory && !dir.mkdirs()) return "не удалось создать папку данных: ${dir.path}"
        // Черновик более новой схемы не перезаписывается: в нём незнакомые поля.
        newerDraftReason(File(dir, slot.fileName))?.let { return it }

        val tmp = File(dir, slot.tmpFileName)
        writeSynced(tmp, text.toByteArray(StandardCharsets.UTF_8))?.let { return it }
        // Проверка того, что действительно легло на диск, а не только в буфер.
        val onDisk = try {
            tmp.readText(StandardCharsets.UTF_8)
        } catch (e: IOException) {
            tmp.delete()
            return "временный файл черновика не читается: ${e.message ?: "ошибка чтения"}"
        }
        verification(onDisk)?.let {
            tmp.delete()
            return "временный файл черновика не читается: $it"
        }
        keepPrevious(slot)?.let {
            tmp.delete()
            return it
        }
        moveAtomically(tmp, File(dir, slot.fileName))?.let { return it }
        return null
    }

    override fun clear(slot: DraftSlot): String? {
        // Черновик и его копия из более новой схемы не стираются: в них незнакомые поля.
        for (name in listOf(slot.fileName, slot.bakFileName)) {
            newerDraftReason(File(dir, name))?.let { return it }
        }
        // Копии стираются вместе с черновиком: иначе пропавший основной файл вернул бы старый ввод.
        for (name in listOf(slot.fileName, slot.bakFileName, slot.tmpFileName, slot.brokenFileName)) {
            val file = File(dir, name)
            if (!file.isFile) continue
            if (!file.delete() && file.exists()) return "не удалось стереть черновик: ${file.name}"
        }
        return null
    }

    /** Чтение одного файла. Причина отказа нужна человеку, поэтому она возвращается строкой. */
    private fun read(file: File): DraftLoad {
        val text = try {
            file.readText(StandardCharsets.UTF_8)
        } catch (e: IOException) {
            return DraftLoad.Failed("файл ${file.name} не читается: ${e.message ?: "ошибка чтения"}")
        }
        // Ноль байт это не битый черновик, а его отсутствие: файл остаётся от сбоя записи или от
        // закрытия мастера без ввода. Мастер начинает с первого шага молча (`B-178`).
        if (text.isEmpty()) return DraftLoad.Empty
        return try {
            val loaded = WizardDraftCodec.decode(text)
            DraftLoad.Ok(loaded.place(), loaded.draft)
        } catch (e: NewerDraftException) {
            DraftLoad.Failed("черновик из более новой версии: схема ${e.found}, приложение знает ${e.known}")
        } catch (e: Exception) {
            DraftLoad.Failed("файл ${file.name} не разбирается: ${e.message ?: "ошибка разбора"}")
        }
    }

    /** Причина не трогать черновик: он из более новой схемы, где поля ещё не знакомы. */
    private fun newerDraftReason(file: File): String? {
        if (!file.isFile) return null
        val version = try {
            headSchemaVersion(file.readText(StandardCharsets.UTF_8))
        } catch (e: IOException) {
            return "прежний черновик не читается: ${e.message ?: "ошибка чтения"}"
        }
        return if (version != null && version > WizardDraftCodec.SCHEMA) {
            "черновик из более новой версии: схема $version, приложение знает ${WizardDraftCodec.SCHEMA}"
        } else {
            null
        }
    }

    /** Читается ли текст обратно. null означает, что всё в порядке. */
    private fun verification(text: String): String? = try {
        WizardDraftCodec.decode(text)
        null
    } catch (e: NewerDraftException) {
        "черновик из более новой версии: схема ${e.found}"
    } catch (e: Exception) {
        e.message ?: "текст черновика не разбирается"
    }

    /**
     * Прежний черновик не теряется при замене: читаемый уходит в `.bak`, нечитаемый в `.broken`.
     * Годная копия при этом не затирается битым файлом.
     */
    private fun keepPrevious(slot: DraftSlot): String? {
        val main = File(dir, slot.fileName)
        if (!main.isFile) return null
        val text = try {
            main.readText(StandardCharsets.UTF_8)
        } catch (e: IOException) {
            return "не удалось прочитать прежний черновик: ${e.message ?: "ошибка чтения"}"
        }
        // Пустой файл хранить незачем: ввода в нём нет, и копия из нуля байт только путает (`B-178`).
        if (text.isEmpty()) return null
        val readable = read(main) is DraftLoad.Ok
        val target = File(dir, if (readable) slot.bakFileName else slot.brokenFileName)
        return writeSynced(target, text.toByteArray(StandardCharsets.UTF_8))
    }

    /**
     * Пишет файл целиком и сбрасывает данные на диск до переименования: иначе после сбоя питания
     * на месте черновика может оказаться ноль байт.
     */
    private fun writeSynced(file: File, bytes: ByteArray): String? = try {
        FileOutputStream(file).use { out ->
            out.write(bytes)
            out.flush()
            out.fd.sync()
        }
        null
    } catch (e: IOException) {
        file.delete()
        "не удалось записать ${file.name}: ${e.message ?: "ошибка ввода вывода"}"
    }

    private fun moveAtomically(from: File, to: File): String? = try {
        try {
            Files.move(from.toPath(), to.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } catch (e: AtomicMoveNotSupportedException) {
            // Файловая система без атомарной замены: переименование в той же папке всё равно одно действие.
            Files.move(from.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
        null
    } catch (e: IOException) {
        from.delete()
        "не удалось заменить ${to.name}: ${e.message ?: "ошибка переименования"}"
    }
}
