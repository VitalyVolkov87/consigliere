package com.wolfpaw.consigliere.claude.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.wolfpaw.consigliere.claude.core.Date
import com.wolfpaw.consigliere.claude.core.FlowKind
import com.wolfpaw.consigliere.claude.core.YearMonth

enum class Tab(val title: String) { TODAY("Сегодня"), PLAN("План"), SPEND("Расходы"), CAPITAL("Капитал"), DEBTS("Долги") }

/** Вкладки окна «+»: одна механика для всех операций. */
enum class AddKind(val title: String) { SPENDING("Трата"), INCOME("Доход"), TRANSFER("Перевод"), PREPAY("Досрочно"), BALANCES("Остатки") }

/** Экраны поверх вкладок. */
sealed interface Route {
    data class FactEdit(val id: String) : Route
    data class Recon(val snapshotId: String) : Route
    data object Explain : Route
    data class PeriodDetail(val start: Date) : Route
    data class LoanEdit(val id: String?) : Route
    data class LoanSchedule(val id: String) : Route
    data object PrepaySettings : Route
    data class ExtraPrepayEdit(val id: String) : Route
    data class GoalEdit(val id: String?) : Route
    data object SavingsSettings : Route
    data class StrategyInfo(val id: String) : Route
    data object Incomes : Route
    data class SalaryEdit(val id: String?) : Route
    data class AbsenceEdit(val id: String?) : Route
    data class RecurringEdit(val id: String?, val kind: FlowKind) : Route
    data object Bills : Route
    data object Accounts : Route
    data class AccountEdit(val id: String?) : Route
    data object Categories : Route
    data object Settings : Route
    data object Tax : Route
    data object Profiles : Route
    data object Backup : Route
    data object More : Route
    data object Setup : Route
}

/** Навигация: вкладка, стопка экранов, окно «+», состояние плана. Живёт в модели, чтобы пережить поворот экрана. */
class Nav {
    var tab by mutableStateOf(Tab.TODAY)
    var stack by mutableStateOf(listOf<Route>())
        private set
    var sheet by mutableStateOf<AddKind?>(null)

    /** «Сегодня»: какой период показан (null — текущий). */
    var todayPeriod by mutableStateOf<Date?>(null)

    /** План: 0 — таблица, 1 — события, 2 — график. */
    var planMode by mutableStateOf(0)
    var tableByYears by mutableStateOf(false)
    var showPast by mutableStateOf(false)
    var selectedMonth by mutableStateOf<YearMonth?>(null)
    var selectedPeriod by mutableStateOf<Date?>(null)
    var detailOpen by mutableStateOf(true)
    val expanded = mutableStateListOf<String>()

    val top: Route? get() = stack.lastOrNull()

    fun push(route: Route) {
        sheet = null
        stack = stack + route
    }

    fun pop() {
        stack = stack.dropLast(1)
    }

    fun replace(route: Route) {
        stack = stack.dropLast(1) + route
    }

    fun reset(tab: Tab = Tab.TODAY) {
        stack = emptyList()
        sheet = null
        this.tab = tab
    }

    /** Открыть месяц в таблице плана. */
    fun openMonth(ym: YearMonth) {
        stack = emptyList()
        tab = Tab.PLAN
        planMode = 0
        tableByYears = false
        selectedMonth = ym
        selectedPeriod = null
        if (ym.toString() !in expanded) expanded.add(ym.toString())
    }
}
