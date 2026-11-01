package ru.vitaly.budget.ui

import android.app.Application
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import ru.vitaly.budget.data.AppState
import ru.vitaly.budget.data.Repo
import ru.vitaly.budget.engine.Engine
import ru.vitaly.budget.engine.Result

sealed class Route {
    data class Tab(val i: Int) : Route()
    data class PeriodR(val idx: Int) : Route()
    data class PlanR(val id: String?) : Route()
    data class LoanR(val id: String?) : Route()
    data class PlannerR(val strategyId: String) : Route()
    data class BillR(val id: String?) : Route()
    data object IncomeReserve : Route()
    data object Bills : Route()
    data object Plans : Route()
    data object Purchases : Route()
    data object Accounts : Route()
    data object Settings : Route()
}

enum class Sheet { PURCHASE, BALANCES }

class AppVM(app: Application) : AndroidViewModel(app) {
    val repo = Repo(app)
    val state: StateFlow<AppState> = repo.state
    val result: StateFlow<Result> = repo.state.map { Engine.compute(it) }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, Engine.compute(repo.state.value))

    val stack = mutableStateListOf<Route>(Route.Tab(0))
    val sheet = mutableStateOf<Sheet?>(null)

    fun update(f: (AppState) -> AppState) = repo.update(f)
    fun go(r: Route) { stack.add(r) }
    fun tab(i: Int) { stack.clear(); stack.add(Route.Tab(i)) }
    fun back(): Boolean = if (stack.size > 1) { stack.removeAt(stack.lastIndex); true } else false
}
