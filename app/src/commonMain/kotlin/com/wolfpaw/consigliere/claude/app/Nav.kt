package com.wolfpaw.consigliere.claude.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.wolfpaw.consigliere.claude.core.Date

enum class Tab(val title: String) { NOW("Сейчас"), PLAN("План"), DEBTS("Долги"), MORE("Ещё") }

/** Что записываем: трата, доход вне расписания или перевод между своими счетами. */
enum class EntryKind(val title: String) { SPENDING("Трата"), RECEIPT("Доход"), TRANSFER("Перевод") }

/** Части профиля, которые редактируются отдельными экранами. */
enum class Section(val title: String) {
    ACCOUNTS("Счета"), INCOMES("Доходы"), BILLS("Обязательные платежи"), ONE_OFFS("Разовые операции"), LOANS("Кредиты"),
    STRATEGY("Досрочка"), PERIODS("Периоды"), PROFILES("Профили"), BACKUP("Резервная копия"),
}

/** Экраны поверх вкладок. */
sealed interface Route {
    data class Entry(val kind: EntryKind = EntryKind.SPENDING, val editId: String? = null) : Route
    data object Balances : Route
    data class Recon(val snapshotId: String) : Route
    data object Explain : Route
    data object Setup : Route
    data class Edit(val section: Section) : Route
    data class Item(val section: Section, val id: String?) : Route
    data class PeriodDetail(val start: Date) : Route
}

/** Простая навигация: вкладка и стопка экранов поверх неё. Живёт в модели, чтобы пережить поворот экрана. */
class Nav {
    var tab by mutableStateOf(Tab.NOW)
    var stack by mutableStateOf(listOf<Route>())
        private set

    val top: Route? get() = stack.lastOrNull()

    /** План: 0 — лента, 1 — таблица, 2 — график. Таблица — по месяцам или по годам, раскрытые строки. */
    var planMode by mutableStateOf(0)
    var tableByYears by mutableStateOf(false)
    val expanded = mutableStateListOf<String>()

    fun push(route: Route) {
        stack = stack + route
    }

    fun pop() {
        stack = stack.dropLast(1)
    }

    fun replace(route: Route) {
        stack = stack.dropLast(1) + route
    }

    fun reset(tab: Tab = Tab.NOW) {
        stack = emptyList()
        this.tab = tab
    }
}
