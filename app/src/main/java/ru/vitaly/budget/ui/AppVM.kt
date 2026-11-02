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
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import ru.vitaly.budget.data.AppState
import ru.vitaly.budget.data.Repo
import ru.vitaly.budget.engine.Engine
import ru.vitaly.budget.engine.Result
import ru.vitaly.budget.engine.Capital
import ru.vitaly.budget.engine.CapitalOut
import ru.vitaly.budget.data.Rates
import kotlinx.coroutines.launch
import java.time.LocalDate
import androidx.compose.ui.unit.dp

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
    data object BackupText : Route()
    data object PrepaySetup : Route()
    data class SnapshotR(val id: String) : Route()
    data object Purchases : Route()
    data object Accounts : Route()
    data object Settings : Route()
    data object More : Route()
    data object Categories : Route()
    data object Income : Route()
    data class SalaryR(val id: String?) : Route()
    data class EventR(val id: String?) : Route()
    data class OtherIncomeR(val id: String?) : Route()
    data class AccountR(val id: String?) : Route()
    data class FundR(val id: String?) : Route()
    data class LoanHistR(val id: String) : Route()
    data class PurchaseR(val id: String) : Route()
    data object Taxes : Route()
    data object WorkCalendar : Route()
    data object Currencies : Route()
    data class TransferR(val id: String) : Route()
    data class GoalR(val id: String) : Route()
}

enum class Sheet { PURCHASE, INCOME, BALANCES }

class AppVM(app: Application) : AndroidViewModel(app) {
    val repo = Repo(app)
    val state: StateFlow<AppState> = repo.state
    // расчёт в фоне; при быстрой серии изменений считается только последнее
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val result: StateFlow<Result> = repo.state.mapLatest { Engine.compute(it) }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, Engine.compute(repo.state.value))

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val capital: StateFlow<CapitalOut> = result.mapLatest { Capital.project(repo.state.value, it) }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, Capital.project(repo.state.value, result.value))

    init { refreshRates(false) }

    fun refreshRates(force: Boolean) {
        val st = repo.state.value
        val needed = st.currencies.isNotEmpty()
        if (!force && (!st.ratesAuto || !needed || st.ratesDate == LocalDate.now().toString())) return
        viewModelScope.launch(Dispatchers.IO) {
            Rates.fetch()?.let { (_, m) -> repo.update { st -> st.copy(rates = st.rates + m.filterKeys { it !in st.manualRates }, ratesDate = LocalDate.now().toString()) } }
        }
    }

    val stack = mutableStateListOf<Route>(Route.Tab(0))
    val sheet = mutableStateOf<Sheet?>(null)
    /** операция, которую подтверждает пользователь */
    val confirm = mutableStateOf<ru.vitaly.budget.engine.PeriodItem?>(null)

    fun update(f: (AppState) -> AppState) = repo.update(f)

    /** удаление с возможностью отменить в течение нескольких секунд */
    /** высота закреплённого блока счетов на «Сегодня» — чтобы кнопка «+» его не перекрывала */
    val pinnedHeight = mutableStateOf(0.dp)
    /** счётчик записанных операций: экраны прокручиваются к списку операций */
    val opsTick = androidx.compose.runtime.mutableIntStateOf(0)
    val undo = mutableStateOf<Pair<String, AppState>?>(null)
    fun remove(label: String, f: (AppState) -> AppState) {
        val prev = repo.state.value
        repo.update(f)
        undo.value = label to prev
    }
    fun undoNow() { undo.value?.let { (_, prev) -> repo.update { prev } }; undo.value = null }

    /** операция из уведомления банка, которую записывают через форму траты */
    val bankTx = mutableStateOf<ru.vitaly.budget.data.BankTx?>(null)
    fun go(r: Route) { stack.add(r) }
    fun tab(i: Int) { stack.clear(); stack.add(Route.Tab(i)) }
    /** нажатие на операцию: покупка по плану — карточка, остальное — подтверждение суммы */
    fun openItem(it: ru.vitaly.budget.engine.PeriodItem) {
        when (it.kind) {
            ru.vitaly.budget.engine.ItemKind.PLAN -> confirm.value = it
            ru.vitaly.budget.engine.ItemKind.FUND -> it.refId?.let { id -> if (state.value.funds.any { f -> f.id == id }) go(Route.GoalR(id)) }
            ru.vitaly.budget.engine.ItemKind.SAVE -> when {
                it.key.isNotEmpty() -> confirm.value = it
                it.refId != null && state.value.transfers.any { t -> t.id == it.refId } -> go(Route.TransferR(it.refId))
                else -> {}
            }
            ru.vitaly.budget.engine.ItemKind.INCOME -> if (it.refId != null && state.value.transfers.any { t -> t.id == it.refId }) go(Route.TransferR(it.refId)) else if (it.key.isNotEmpty()) confirm.value = it
            else -> if (it.key.isNotEmpty()) confirm.value = it
        }
    }
    fun replace(r: Route) { stack[stack.lastIndex] = r }
    fun back(): Boolean = if (stack.size > 1) { stack.removeAt(stack.lastIndex); true } else false
}
