package com.wolfpaw.consigliere3.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.wolfpaw.consigliere3.core.engine.SavedScenario

/**
 * Сохранённые сценарии дохода и тот, по которому считается план (решение владельца 01.12, `B-210`).
 *
 * Пока сценарий включён, единственный расчёт идёт по копии профиля со сценарием: месяцы плана,
 * главный экран и цели считаются под него. Выключенный возвращает числа ровно к прежним.
 *
 * Общий код не знает про файл: читает и пишет платформа через [bind] и [bindSave].
 */
object Scenarios {

    var items: List<SavedScenario> by mutableStateOf(emptyList())
        private set

    /** Какой сценарий включён: пусто значит «план как есть». */
    var activeId: String? by mutableStateOf(null)
        private set

    /** Счётчик правок для кэша движка: включили сценарий, числа пересчитаны. */
    var version: Int by mutableStateOf(0)
        private set

    private var onSave: ((List<SavedScenario>, String?) -> Unit)? = null

    fun bind(list: List<SavedScenario>, active: String?) {
        items = list
        activeId = active?.takeIf { id -> list.any { it.id == id } }
        version++
    }

    fun bindSave(save: (List<SavedScenario>, String?) -> Unit) {
        onSave = save
    }

    /** Включённый сценарий: по нему и считается план. */
    fun active(): SavedScenario? = activeId?.let { id -> items.firstOrNull { it.id == id } }

    /** Сохранить сценарий из листа: новый или тот же по имени, если такой уже есть. */
    fun save(scenario: SavedScenario) {
        val existing = items.firstOrNull { it.title == scenario.title }
        items = if (existing == null) items + scenario else items.map { if (it.title == scenario.title) scenario.copy(id = it.id) else it }
        changed()
    }

    /**
     * Замена сохранённого сценария по номеру (решение 01.12, `B-230`): правка не должна
     * оставлять рядом второй такой же сценарий под новым именем.
     */
    fun replace(id: String, scenario: SavedScenario) {
        if (items.none { it.id == id }) return save(scenario)
        items = items.map { if (it.id == id) scenario.copy(id = id) else it }
        changed()
    }

    fun remove(id: String) {
        if (items.none { it.id == id }) return
        items = items.filterNot { it.id == id }
        if (activeId == id) activeId = null
        changed()
    }

    /** Включить или выключить сценарий: null возвращает план к обычному. */
    fun activate(id: String?) {
        val next = id?.takeIf { wanted -> items.any { it.id == wanted } }
        if (activeId == next) return
        activeId = next
        changed()
    }

    fun clear() {
        items = emptyList()
        activeId = null
        changed()
    }

    private fun changed() {
        version++
        onSave?.invoke(items, activeId)
    }

    /** Имя для нового сценария: c1, c2 без столкновений. */
    fun nextId(existing: List<SavedScenario>): String {
        var n = existing.size + 1
        while (existing.any { it.id == "sc$n" }) n++
        return "sc$n"
    }
}
