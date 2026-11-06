package com.wolfpaw.consigliere.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.wolfpaw.consigliere.core.*

/** Что открыто поверх экрана. */
data class SheetReq(val kind: String, val date: Date? = null, val account: String? = null, val id: String? = null, val flow: Flow? = null)

/** Состояние навигации; снимки экранов задают его напрямую. */
class UiState(tab: Int = 0, part: Int? = null, sheet: SheetReq? = null, screen: String? = null) {
    var tab by mutableStateOf(tab)
    var part by mutableStateOf(part)
    var monthShift by mutableStateOf(0)
    var sheet by mutableStateOf(sheet)
    var screen by mutableStateOf(screen)
}

@Composable
fun App(model: AppModel, ui: UiState = remember { UiState() }) {
    CompositionLocalProvider(LocalInter provides interFamily()) {
        Box(Modifier.fillMaxSize().background(C.bg)) {
            AppContent(model, ui)
        }
    }
}

@Composable
private fun AppContent(model: AppModel, ui: UiState) {
    val profile = model.profile
    val engine = remember(profile) { model.engine }
    val now = remember(profile) { model.now() }
    val act = remember(ui) {
        object : NowActions {
            override fun add(kind: String, date: Date?, account: String?) { ui.sheet = SheetReq("add:$kind", date, account) }
            override fun op(id: String) { ui.sheet = SheetReq("op", id = id) }
            override fun flow(f: Flow) { ui.sheet = SheetReq("flow", flow = f) }
            override fun accounts() { ui.sheet = SheetReq("accounts") }
            override fun data() { ui.sheet = SheetReq("data") }
            override fun howCalc(part: Int?) { ui.screen = "howcalc:${part ?: -1}" }
            override fun choice(partStart: Date, mode: String?) { model.setChoice(partStart, mode) }
            override fun startOwn() { ui.screen = "setup" }
        }
    }
    when (val s = ui.screen) {
        "setup" -> { SetupScreen(model.realToday, onCancel = { ui.screen = null }) { model.startOwn(it); ui.screen = null; ui.tab = 0 }; return }
        "edit" -> { SetupScreen(model.today, edit = profile, onCancel = { ui.screen = null }) { model.startOwn(it); ui.screen = null }; return }
        else -> if (s != null && s.startsWith("howcalc:")) {
            val k = engine.plan.indexOfFirst { it.ym == now.month.ym }.coerceAtLeast(0)
            engine.plan.getOrNull(k)?.let { pm -> MonthSheet(pm, engine.incomes(pm.ym), engine.fixed(pm.ym), now.lifeAdj[pm.ym] ?: 0L) { ui.screen = null } }
            return
        }
    }
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        Box(Modifier.weight(1f)) {
            when (ui.tab) {
                0 -> NowScreen(model, ui.part, { ui.part = it }, ui.monthShift, { ui.monthShift = it }, act)
                1 -> PlanScreen(engine.plan, now.lifeAdj) { ui.sheet = SheetReq("month", id = "$it") }
                else -> GoalsScreen(now, profile, engine) { ui.sheet = SheetReq("goal", id = it) }
            }
        }
        NavBar(ui.tab) { ui.tab = it; if (it == 0) { ui.part = null; ui.monthShift = 0 } }
    }
    val sh = ui.sheet ?: return
    val close = { ui.sheet = null }
    when {
        sh.kind.startsWith("add:") -> EntrySheet(model, now, sh.kind.removePrefix("add:"), sh.date, sh.account, close)
        sh.kind == "op" -> profile.ops.firstOrNull { it.id == sh.id }?.let { OpSheet(model, it, close) } ?: close()
        sh.kind == "flow" -> sh.flow?.let { FlowSheet(model, it, close) { _ -> ui.sheet = null; ui.screen = "howcalc:-1" } }
        sh.kind == "accounts" -> AccountsSheet(model, now, close, onReconcile = { ui.sheet = SheetReq("reconcile") },
            onTransfer = { ui.sheet = SheetReq("add:transfer") }, onAdd = { ui.sheet = SheetReq("add:spend", account = it) })
        sh.kind == "reconcile" -> ReconcileSheet(model, now, close)
        sh.kind == "data" -> DataSheet(profile, onClose = close, onSetup = { ui.sheet = null; ui.screen = "setup" }, onEdit = { ui.sheet = null; ui.screen = "edit" },
            onReset = { model.resetToDemo(); ui.sheet = null })
        sh.kind == "month" -> engine.plan.getOrNull(sh.id?.toIntOrNull() ?: 0)?.let { pm -> MonthSheet(pm, engine.incomes(pm.ym), engine.fixed(pm.ym), now.lifeAdj[pm.ym] ?: 0L, close) }
        sh.kind == "goal" -> GoalSheet(profile.goals.firstOrNull { it.id == sh.id }, now, close, onDelete = { model.deleteGoal(it); close() }) { model.saveGoal(it); close() }
    }
}
