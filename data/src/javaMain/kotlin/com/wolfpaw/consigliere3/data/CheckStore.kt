package com.wolfpaw.consigliere3.data

import com.wolfpaw.consigliere3.core.Date
import com.wolfpaw.consigliere3.core.Kop
import com.wolfpaw.consigliere3.core.engine.PlannedCheck
import com.wolfpaw.consigliere3.core.engine.PlannedKind
import com.wolfpaw.consigliere3.core.model.LoanId
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Заданные проверки «что будет, если» и переключатель к ним (решение владельца 30.11, `B-206`).
 *
 * Отдельный маленький файл рядом с профилем, а не поле профиля: владелец ответил, что список
 * при переносе телефона теряется (ответ 3.3). Схема профиля от этого не меняется, миграции нет.
 *
 * Правила записи те же, что у очереди предложений: временный файл, потом атомарная замена.
 * Битый или чужой файл читается как пустой список с включённым переключателем: проверки можно
 * завести заново, а приложение обязано открыться.
 */
class CheckStore(private val dir: File) {

    private val main: File get() = File(dir, NAME)
    private val tmp: File get() = File(dir, TMP_NAME)

    /** Проверки профиля [profile]: у именованной базы своя папка, основной читает прежний файл. */
    fun load(profile: String): CheckList =
        if (profile == MAIN_PROFILE) load() else CheckStore(File(dir, hypothesesFolder(profile))).load()

    /** Записать проверки профиля [profile]. */
    fun save(profile: String, checks: CheckList): CheckList =
        if (profile == MAIN_PROFILE) save(checks) else CheckStore(File(dir, hypothesesFolder(profile))).save(checks)

    /** Что лежит в файле: переключатель и список проверок. */
    fun load(): CheckList {
        val file = main
        if (!file.isFile) return CheckList(emptyList(), true)
        return try {
            val rows = json.decodeFromString<File4>(file.readText(Charsets.UTF_8))
            CheckList(rows.items.map { it.toCheck() }.take(CAP), rows.enabled)
        } catch (e: Exception) {
            CheckList(emptyList(), true)
        }
    }

    /** Записать переключатель и список целиком. Возвращает то, что теперь лежит в файле. */
    fun save(checks: CheckList): CheckList = synchronized(LOCK) {
        val next = CheckList(checks.items.take(CAP), checks.enabled)
        write(next)
        next
    }

    private fun write(checks: CheckList) {
        if (!dir.exists()) dir.mkdirs()
        val text = json.encodeToString(File4(checks.enabled, checks.items.map { Row.of(it) }))
        tmp.writeText(text, Charsets.UTF_8)
        try {
            Files.move(
                tmp.toPath(),
                main.toPath(),
                StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING,
            )
        } catch (e: AtomicMoveNotSupportedException) {
            Files.move(tmp.toPath(), main.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }

    /** Строка файла: та же информация, но без зависимости формата от модели ядра. */
    @Serializable
    private data class Row(
        val id: String,
        val title: String,
        val amount: Long,
        val date: Date,
        val kind: String = PlannedKind.SPEND.name,
        val loan: String? = null,
    ) {
        fun toCheck() = PlannedCheck(
            id = id,
            title = title,
            amount = Kop(amount),
            date = date,
            kind = if (kind == PlannedKind.PREPAY.name) PlannedKind.PREPAY else PlannedKind.SPEND,
            loan = loan?.let { LoanId(it) },
        )

        companion object {
            fun of(c: PlannedCheck) = Row(
                id = c.id,
                title = c.title,
                amount = c.amount.v,
                date = c.date,
                kind = c.kind.name,
                loan = c.loan?.v,
            )
        }
    }

    @Serializable
    private data class File4(val enabled: Boolean, val items: List<Row>)

    companion object {
        /** Имя файла рядом с профилем. */
        const val NAME = "whatif.json"
        private const val TMP_NAME = "whatif.json.tmp"

        /** Сколько проверок помнит список: больше человек не проверяет разом. */
        const val CAP = 40

        private val LOCK = Any()
        private val json = Json { ignoreUnknownKeys = true }
    }
}

/** Переключатель и заданные проверки: то, что лежит в `whatif.json`. */
data class CheckList(val items: List<PlannedCheck>, val enabled: Boolean) {
    companion object {
        val EMPTY = CheckList(emptyList(), true)
    }
}
