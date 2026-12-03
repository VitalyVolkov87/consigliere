package com.wolfpaw.consigliere3.data

import com.wolfpaw.consigliere3.core.Date
import com.wolfpaw.consigliere3.core.Kop
import com.wolfpaw.consigliere3.core.engine.IncomeScenarioKind
import com.wolfpaw.consigliere3.core.engine.SavedScenario
import com.wolfpaw.consigliere3.core.model.JobId
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Сохранённые сценарии дохода и включённый (решение владельца 01.12, `B-210`).
 *
 * Отдельный маленький файл рядом с профилем, как у заданных проверок: при переносе телефона список
 * теряется, схема профиля не меняется, миграции нет.
 *
 * Правила записи те же: временный файл, потом атомарная замена. Битый или чужой файл читается
 * как пустой список: сценарии можно завести заново, а приложение обязано открыться.
 */
class ScenarioStore(private val dir: File) {

    private val main: File get() = File(dir, NAME)
    private val tmp: File get() = File(dir, TMP_NAME)

    /** Гипотезы профиля [profile]: у именованной базы своя папка, основной читает прежний файл. */
    fun load(profile: String): ScenarioList =
        if (profile == MAIN_PROFILE) load() else ScenarioStore(File(dir, hypothesesFolder(profile))).load()

    /** Записать гипотезы профиля [profile]. */
    fun save(profile: String, list: ScenarioList): ScenarioList =
        if (profile == MAIN_PROFILE) save(list) else ScenarioStore(File(dir, hypothesesFolder(profile))).save(list)

    /** Что лежит в файле: список сценариев и включённый. */
    fun load(): ScenarioList {
        val file = main
        if (!file.isFile) return ScenarioList.EMPTY
        return try {
            val rows = json.decodeFromString<FileRow>(file.readText(Charsets.UTF_8))
            ScenarioList(rows.items.map { it.toScenario() }.take(CAP), rows.active)
        } catch (e: Exception) {
            ScenarioList.EMPTY
        }
    }

    /** Записать список и включённый целиком. Возвращает то, что теперь лежит в файле. */
    fun save(list: ScenarioList): ScenarioList = synchronized(LOCK) {
        val next = ScenarioList(list.items.take(CAP), list.active)
        write(next)
        next
    }

    private fun write(list: ScenarioList) {
        if (!dir.exists()) dir.mkdirs()
        val text = json.encodeToString(FileRow(list.active, list.items.map { Row.of(it) }))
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

    /** Строка файла: поля сценария без ссылок на модель листа. */
    @Serializable
    private data class Row(
        val id: String,
        val title: String,
        val kind: String,
        val job: String,
        val from: Date,
        val months: Int = 0,
        val salary: Long = 0L,
    ) {
        fun toScenario() = SavedScenario(
            id = id,
            title = title,
            kind = IncomeScenarioKind.entries.firstOrNull { it.name == kind } ?: IncomeScenarioKind.JOB_LOSS,
            jobId = JobId(job),
            from = from,
            months = months.coerceAtLeast(0),
            salary = Kop(salary),
        )

        companion object {
            fun of(s: SavedScenario) = Row(
                id = s.id,
                title = s.title,
                kind = s.kind.name,
                job = s.jobId.v,
                from = s.from,
                months = s.months,
                salary = s.salary.v,
            )
        }
    }

    @Serializable
    private data class FileRow(val active: String? = null, val items: List<Row>)

    companion object {
        /** Имя файла рядом с профилем. */
        const val NAME = "scenarios.json"
        private const val TMP_NAME = "scenarios.json.tmp"

        /** Сколько сценариев помнит список. */
        const val CAP = 20

        private val LOCK = Any()
        private val json = Json { ignoreUnknownKeys = true }
    }
}

/** Сохранённые сценарии и включённый: то, что лежит в `scenarios.json`. */
data class ScenarioList(val items: List<SavedScenario>, val active: String?) {
    companion object {
        val EMPTY = ScenarioList(emptyList(), null)
    }
}
