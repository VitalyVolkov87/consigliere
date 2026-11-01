package ru.vitaly.budget.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

class Repo(private val context: Context) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = false }
    private val file: File get() = File(context.filesDir, "state.json")

    private val _state = MutableStateFlow(load())
    val state: StateFlow<AppState> = _state

    private fun load(): AppState = try {
        if (file.exists()) Defaults.migrate(json.decodeFromString<AppState>(file.readText())) else Defaults.state()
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
            val tmp = File(context.filesDir, "state.json.tmp")
            tmp.writeText(json.encodeToString(s))
            tmp.renameTo(file)
        } catch (_: Exception) {
        }
    }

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
}

fun newId(): String = java.util.UUID.randomUUID().toString().take(8)
