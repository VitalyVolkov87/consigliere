package com.wolfpaw.consigliere3.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.wolfpaw.consigliere3.core.engine.PlannedCheck

/**
 * Заданные проверки «что будет, если» и переключатель к ним (решение владельца 30.11, `B-206`).
 *
 * Пока переключатель включён, проверки входят в единственный расчёт как настоящие запланированные
 * траты. Выключенный переключатель возвращает числа без них, и профиль при этом не трогается.
 *
 * Общий код не знает про файл: читает и пишет платформа через [bind] и [bindSave]. Объект один
 * на приложение, поэтому экран и расчёт смотрят на один список.
 */
object Checks {

    var items: List<PlannedCheck> by mutableStateOf(emptyList())
        private set

    /** Переключатель с главного: включённые проверки считаются в плане. */
    var enabled: Boolean by mutableStateOf(true)
        private set

    /**
     * Счётчик правок: по нему главный расчёт понимает, что кэш движка устарел.
     * Состояние, а не число в памяти, чтобы экран перерисовался на переключение.
     */
    var version: Int by mutableStateOf(0)
        private set

    private var onSave: ((List<PlannedCheck>, Boolean) -> Unit)? = null

    /** Подстановка с платформы: что лежит в файле. */
    fun bind(list: List<PlannedCheck>, on: Boolean) {
        items = list
        enabled = on
        version++
    }

    /** Куда писать изменения. Подставляется платформой. */
    fun bindSave(save: (List<PlannedCheck>, Boolean) -> Unit) {
        onSave = save
    }

    /** Проверки выключены, список сохранён: при открытии другой копии гипотезы не переносятся. */
    fun disable() {
        if (!enabled) return
        enabled = false
        changed()
    }

    /** Проверки, которые входят в расчёт: при выключенном переключателе ни одна. */
    fun active(): List<PlannedCheck> = if (enabled) items else emptyList()

    /** Переключатель с главного: мгновенно меняет числа, файл пишется рядом. */
    fun toggle() {
        enabled = !enabled
        changed()
    }

    /** Новая проверка: в конец списка, как её и завели. */
    fun add(check: PlannedCheck) {
        items = items + check
        changed()
    }

    /** Проверка убрана человеком. */
    fun remove(id: String) {
        if (items.none { it.id == id }) return
        items = items.filterNot { it.id == id }
        changed()
    }

    /** Правка проверки: та же строка с новыми числами. */
    fun replace(check: PlannedCheck) {
        if (items.none { it.id == check.id }) return
        items = items.map { if (it.id == check.id) check else it }
        changed()
    }

    /** Список заменили целиком: перенос в план убирает проверку из списка. */
    fun keepOnly(list: List<PlannedCheck>) {
        items = list
        changed()
    }

    private fun changed() {
        version++
        onSave?.invoke(items, enabled)
    }
}
