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

/** Файл резервной копии: все профили сразу. */
@Serializable
data class FullBackup(val app: String = "dengi", val format: Int = 1, val active: String = "", val profiles: List<ProfileData> = emptyList())

@Serializable
data class ProfileData(val id: String, val name: String, val state: AppState)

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

    /* ---------- автокопии: раз в день, последние 14 дней — внутри профиля, удаляются вместе с ним ---------- */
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
            f.writeText(json.encodeToString(s))
            backups().filter { it.profile == pid }.drop(14).forEach { it.file.delete() }
        } catch (_: Exception) {}
    }

    fun restore(b: Backup): Boolean = try {
        val st = Defaults.migrate(json.decodeFromString<AppState>(b.file.readText()))
        _state.value = st; save(st); true
    } catch (e: Exception) { false }

    /** Все профили одним текстом (для файла и текстовой версии). */
    fun exportAll(): String {
        val p = _profiles.value
        val pretty = Json { encodeDefaults = true; prettyPrint = true }
        return pretty.encodeToString(FullBackup(active = p.active, profiles = p.list.map { pr ->
            ProfileData(pr.id, pr.name, if (pr.id == p.active) _state.value else load(pr.id)) }))
    }

    /**
     * Загрузить копию: профили из неё добавляются, профиль с тем же id заменяется.
     * Понимает и копию одного профиля (старый формат) — она добавляется новым профилем.
     * Возвращает число загруженных профилей или null, если текст не прочитался.
     */
    fun importAll(text: String, fallbackName: String = "Загруженный профиль"): Int? {
        val list: List<ProfileData> = runCatching { json.decodeFromString<FullBackup>(text).profiles.takeIf { it.isNotEmpty() } }.getOrNull()
            ?: runCatching { listOf(ProfileData(newId(), fallbackName, json.decodeFromString<AppState>(text))) }.getOrNull()
            ?: return null
        var p = _profiles.value
        for (pd in list) {
            val st = Defaults.migrate(pd.state)
            try { fileOf(pd.id).writeText(json.encodeToString(st)) } catch (_: Exception) {}
            p = if (p.list.any { it.id == pd.id }) p.copy(list = p.list.map { if (it.id == pd.id) it.copy(name = pd.name) else it })
                else p.copy(list = p.list + Profile(pd.id, pd.name))
        }
        saveProfiles(p)
        _state.value = load(p.active)
        return list.size
    }

    /** Переключиться на профиль. */    /** Переключиться на профиль. */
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

    /** Полностью чистое приложение. */
    fun wipeAll() {
        (context.filesDir.listFiles() ?: emptyArray()).filter { it.name.startsWith("state") || it.name.startsWith("profiles") }.forEach { runCatching { it.delete() } }
        (backupDir.listFiles() ?: emptyArray()).forEach { runCatching { it.delete() } }
        val p = Profiles(listOf(Profile("main", "Основной")), "main")
        saveProfiles(p)
        val s = Defaults.empty(java.time.LocalDate.now())
        _state.value = s
        try { fileOf("main").writeText(json.encodeToString(s)) } catch (_: Exception) {}
    }

    fun rename(id: String, name: String) = saveProfiles(_profiles.value.copy(list = _profiles.value.list.map { if (it.id == id) it.copy(name = name) else it }))

    /** Удалить профиль вместе с его автокопиями. Последний профиль — приложение становится чистым. */
    fun delete(id: String) {
        val p = _profiles.value
        if (p.list.size <= 1) { wipeAll(); return }
        val rest = p.list.filter { it.id != id }
        runCatching { fileOf(id).delete() }
        backups().filter { it.profile == id }.forEach { runCatching { it.file.delete() } }
        if (p.active == id) { saveProfiles(p.copy(list = rest, active = rest.first().id)); _state.value = load(rest.first().id) }
        else saveProfiles(p.copy(list = rest))
    }
}

fun newId(): String = java.util.UUID.randomUUID().toString().take(8)
