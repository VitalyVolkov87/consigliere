package ru.vitaly.budget.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class Profile(val id: String, val name: String)

@Serializable
data class Profiles(val list: List<Profile> = listOf(Profile("main", "Основной")), val active: String = "main")

/** Хранилище: несколько профилей, у каждого свой файл данных. */
class Repo(private val context: Context) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = false }
    private val profFile: File get() = File(context.filesDir, "profiles.json")
    private fun fileOf(id: String) = File(context.filesDir, if (id == "main") "state.json" else "state_$id.json")

    private val _profiles = MutableStateFlow(loadProfiles())
    val profiles: StateFlow<Profiles> = _profiles

    private val _state = MutableStateFlow(load(_profiles.value.active))
    val state: StateFlow<AppState> = _state

    private fun loadProfiles(): Profiles = try {
        if (profFile.exists()) json.decodeFromString<Profiles>(profFile.readText()) else Profiles()
    } catch (e: Exception) { Profiles() }

    private fun saveProfiles(p: Profiles) {
        _profiles.value = p
        try { profFile.writeText(json.encodeToString(p)) } catch (_: Exception) {}
    }

    private fun load(id: String): AppState = try {
        val f = fileOf(id)
        if (f.exists()) Defaults.migrate(json.decodeFromString<AppState>(f.readText())) else Defaults.state()
    } catch (e: Exception) {
        Defaults.state()
    }

    fun update(f: (AppState) -> AppState) {
        val s = f(_state.value)
        _state.value = s
        save(s)
    }

    private fun save(s: AppState) {
        try {
            val target = fileOf(_profiles.value.active)
            val tmp = File(context.filesDir, target.name + ".tmp")
            tmp.writeText(json.encodeToString(s))
            tmp.renameTo(target)
        } catch (_: Exception) {
        }
        autoBackup(s)
        Thread { runCatching { ru.vitaly.budget.sys.BudgetWidget.refresh(context) } }.start()
    }

    /* ---------- автокопии: раз в день, последние 14 дней на профиль + файл в «Загрузки» ---------- */
    private val backupDir: File get() = File(context.filesDir, "backups").apply { mkdirs() }

    data class Backup(val file: File, val date: String, val profile: String)

    fun backups(): List<Backup> = (backupDir.listFiles() ?: emptyArray()).filter { it.name.endsWith(".json") }.mapNotNull { f ->
        val parts = f.name.removeSuffix(".json").split("__")
        if (parts.size == 2) Backup(f, parts[1], parts[0]) else null
    }.sortedByDescending { it.date }

    private fun autoBackup(s: AppState) {
        try {
            val pid = _profiles.value.active
            val day = java.time.LocalDate.now().toString()
            val f = File(backupDir, "${pid}__$day.json")
            val first = !f.exists()
            f.writeText(json.encodeToString(s))
            backups().filter { it.profile == pid }.drop(14).forEach { it.file.delete() }
            if (first) toDownloads(s, day)
        } catch (_: Exception) {}
    }

    /** Копия в общую папку «Загрузки/Деньги» — переживёт удаление приложения. */
    private fun toDownloads(s: AppState, day: String) {
        if (android.os.Build.VERSION.SDK_INT < 29) return
        try {
            val name = (_profiles.value.list.firstOrNull { it.id == _profiles.value.active }?.name ?: "профиль").replace(Regex("[^\\p{L}\\p{N}]+"), "_")
            val cr = context.contentResolver
            val v = android.content.ContentValues().apply {
                put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, "dengi_${name}_$day.json")
                put(android.provider.MediaStore.MediaColumns.MIME_TYPE, "application/json")
                put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, "Download/Деньги")
            }
            val uri = cr.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, v) ?: return
            cr.openOutputStream(uri)?.use { it.write(json.encodeToString(s).toByteArray()) }
        } catch (_: Exception) {}
    }

    fun restore(b: Backup): Boolean = importJson(b.file.readText())

    /** данные другого профиля без переключения (для сравнения) */
    fun peek(id: String): AppState = load(id)

    fun exportJson(): String = json.encodeToString(_state.value)

    fun importJson(text: String): Boolean = try {
        val s = Defaults.migrate(json.decodeFromString<AppState>(text))
        _state.value = s; save(s); true
    } catch (e: Exception) {
        false
    }

    fun reset() {
        val s = Defaults.state()
        _state.value = s; save(s)
    }

    /** Переключиться на профиль. */
    fun switchTo(id: String) {
        if (_profiles.value.list.none { it.id == id }) return
        saveProfiles(_profiles.value.copy(active = id))
        _state.value = load(id)
    }

    /** Новый профиль: initial — его стартовые данные. Сразу становится активным. */
    fun create(name: String, initial: AppState) {
        val id = newId()
        saveProfiles(_profiles.value.copy(list = _profiles.value.list + Profile(id, name), active = id))
        _state.value = initial
        save(initial)
    }

    /** Копия любого профиля под новым именем. */
    fun copyOf(id: String, name: String) {
        val src = if (id == _profiles.value.active) _state.value else load(id)
        create(name, src.copy(onboarded = true))
    }

    /** Удалить всё, кроме активного профиля: другие профили, автокопии, копии в «Загрузках». Возвращает (профилей, копий). */
    fun keepOnlyActive(): Pair<Int, Int> {
        val p = _profiles.value
        val others = p.list.filter { it.id != p.active }
        others.forEach { runCatching { fileOf(it.id).delete() } }
        // файлы удалённых когда-то профилей, оставшиеся на диске
        val keep = fileOf(p.active).name
        (context.filesDir.listFiles() ?: emptyArray()).filter { it.name.startsWith("state") && it.name.endsWith(".json") && it.name != keep }.forEach { runCatching { it.delete() } }
        var n = 0
        (backupDir.listFiles() ?: emptyArray()).forEach { if (runCatching { it.delete() }.getOrDefault(false)) n++ }
        n += clearDownloads()
        saveProfiles(p.copy(list = p.list.filter { it.id == p.active }))
        save(_state.value)
        return others.size to n
    }

    /** Полностью чистое приложение. */
    fun wipeAll() {
        (context.filesDir.listFiles() ?: emptyArray()).filter { it.name.startsWith("state") || it.name.startsWith("profiles") }.forEach { runCatching { it.delete() } }
        (backupDir.listFiles() ?: emptyArray()).forEach { runCatching { it.delete() } }
        clearDownloads()
        val p = Profiles(listOf(Profile("main", "Основной")), "main")
        saveProfiles(p)
        val s = Defaults.empty(java.time.LocalDate.now())
        _state.value = s
        try { fileOf("main").writeText(json.encodeToString(s)) } catch (_: Exception) {}
    }

    /** Копии в «Загрузки/Деньги», созданные приложением. */
    private fun clearDownloads(): Int {
        if (android.os.Build.VERSION.SDK_INT < 29) return 0
        return try {
            context.contentResolver.delete(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                "${android.provider.MediaStore.MediaColumns.RELATIVE_PATH} LIKE ? AND ${android.provider.MediaStore.MediaColumns.DISPLAY_NAME} LIKE ?",
                arrayOf("Download/Деньги%", "dengi_%"))
        } catch (_: Exception) { 0 }
    }

    fun rename(id: String, name: String) = saveProfiles(_profiles.value.copy(list = _profiles.value.list.map { if (it.id == id) it.copy(name = name) else it }))

    fun delete(id: String) {
        val p = _profiles.value
        if (p.list.size <= 1) return
        val rest = p.list.filter { it.id != id }
        runCatching { fileOf(id).delete() }
        if (p.active == id) { saveProfiles(p.copy(list = rest, active = rest.first().id)); _state.value = load(rest.first().id) }
        else saveProfiles(p.copy(list = rest))
    }
}

fun newId(): String = java.util.UUID.randomUUID().toString().take(8)
