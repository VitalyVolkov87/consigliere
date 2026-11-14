package com.wolfpaw.consigliere.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.wolfpaw.consigliere.core.*

/** Что открыто поверх экрана. */
data class SheetReq(val kind: String, val date: Date? = null, val account: String? = null, val id: String? = null, val flow: Flow? = null, val edit: Boolean = false)

/** Состояние навигации; снимки экранов задают его напрямую. */
class UiState(tab: Int = 0, part: Int? = null, sheet: SheetReq? = null, screen: String? = null) {
    var tab by mutableStateOf(tab)
    var part by mutableStateOf(part)
    var monthShift by mutableStateOf(0)
    var sheet by mutableStateOf(sheet)
    var screen by mutableStateOf(screen)
    var planSet by mutableStateOf(PLAN_DEFAULT)
    /** Для снимков: начальная прокрутка альбомной таблицы плана вбок. */
    var planScrollX = 0
    /** Состояние экрана «План»: годы, раскрытые месяцы, выбранный месяц. */
    val plan = PlanState()
    /** Для снимков: верхняя карточка «Сейчас» открыта с выбором частей. */
    var topOpen = false
    var onbStep = 0
    var onbPreset: Profile? = null
    /** Для снимков: точка отсчёта «Считать с» в мастере (задача №36). */
    var onbPoint: Date? = null
}

@Composable
fun App(model: AppModel, ui: UiState = remember { UiState() }) {
    CompositionLocalProvider(LocalInter provides interFamily(), LocalCats provides model.profile.cats,
        LocalQuick provides remember(model.profile, model.today) { CategoryEdits.quick(model.profile, model.today).map { Cat(it.icon, androidx.compose.ui.graphics.Color(it.color), it.name) } }) {
        Box(Modifier.fillMaxSize().background(C.bg)) {
            AppContent(model, ui)
        }
    }
}

@Composable
private fun AppContent(model: AppModel, ui: UiState) {
    val profile = model.profile
    // Порядок наборов, диаграмма и столбцы хранятся в профиле, но расчёт не меняют: движок не пересобираем.
    val core = profile.copy(planChartOpen = true, planSetOrder = emptyList(), planHidden = emptyMap())
    val engine = remember(core) { model.engine }
    val now = remember(core) { model.now() }
    val act = remember(ui) {
        object : NowActions {
            override fun add(kind: String, date: Date?, account: String?) { ui.sheet = SheetReq("add:$kind", date, account) }
            override fun op(id: String) { ui.sheet = SheetReq("op", id = id) }
            override fun flow(f: Flow) { ui.sheet = SheetReq("flow", flow = f) }
            override fun accounts() { ui.sheet = SheetReq("accounts") }
            override fun data() { ui.screen = "data" }
            override fun howCalc(part: Int?) { ui.sheet = SheetReq("howcalc", id = "${part ?: -1}") }
            override fun choice(partStart: Date, mode: String?) { model.setChoice(partStart, mode) }
            override fun startOwn() { ui.screen = "setup" }
            override fun radar() { ui.sheet = SheetReq("radar") }
            override fun whatIf() { ui.sheet = SheetReq("whatif") }
        }
    }
    when (val s = ui.screen) {
        "setup" -> { Onboarding(model, false, onCancel = { ui.screen = null }, startStep = ui.onbStep, preset = ui.onbPreset, point0 = ui.onbPoint) { ui.screen = null; ui.tab = 0; ui.part = null }; return }
        // Правка из «Моих данных» возвращает туда же.
        "edit" -> { Onboarding(model, true, onCancel = { ui.screen = "data" }, startStep = ui.onbStep) { ui.screen = "data" }; return }
        else -> {}
    }
    val dataAct = remember(ui) {
        object : DataActions {
            override fun back() { ui.screen = null }
            override fun editStep(step: Int) { ui.onbStep = step; ui.screen = "edit" }
            override fun sheet(req: SheetReq) { ui.sheet = req }
            override fun setupAgain() { ui.onbStep = 0; ui.onbPreset = null; ui.screen = "setup" }
        }
    }
    // «Назад» на вкладках: из части — к месяцу, с другой вкладки — на «Сейчас»; на «Сейчас» с месяцем — выход из приложения.
    OnBack(enabled = ui.screen == null && (ui.tab != 0 || ui.part != null)) { if (ui.part != null) ui.part = null else ui.tab = 0 }
    if (ui.screen == "data") Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) { DataScreen(model, now, dataAct) }
    else BoxWithConstraints(Modifier.fillMaxSize()) {
      // Поворот: окно шире, чем выше. На «Плане» тогда таблица без нижней панели (макет 3.05).
      val landscape = maxWidth > maxHeight && ui.tab == 1
      Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        if (landscape) PlanLandscape(engine, now, ui.planSet, { ui.planSet = it }, onCell = { ym, key -> ui.sheet = SheetReq("howcell", id = "$ym", account = key) }, scrollX = ui.planScrollX,
            order = planOrder(profile.planSetOrder), hidden = profile.planHidden[PLAN_KEYS[ui.planSet]] ?: emptyList(), onCols = { ui.sheet = SheetReq("plancols", id = PLAN_KEYS[ui.planSet]) })
        else Box(Modifier.weight(1f)) {
            when (ui.tab) {
                0 -> NowScreen(model, ui.part, { ui.part = it }, ui.monthShift, { ui.monthShift = it }, act, ui.topOpen)
                1 -> PlanScreen(engine, now, ui.planSet, { ui.planSet = it }, { ui.sheet = SheetReq("month", id = "$it") }, { ui.sheet = SheetReq("strategy") },
                    st = ui.plan, chartOpen = profile.planChartOpen, onChartOpen = { model.setPlanChartOpen(it) },
                    order = planOrder(profile.planSetOrder), onOrder = { model.setPlanSetOrder(it.map { i -> PLAN_KEYS[i] }) },
                    hidden = profile.planHidden[PLAN_KEYS[ui.planSet]] ?: emptyList(),
                    onCell = { ym, key -> ui.sheet = SheetReq("howcell", id = "$ym", account = key) }, onCols = { ui.sheet = SheetReq("plancols", id = PLAN_KEYS[ui.planSet]) })
                else -> GoalsScreen(model, engine, now) { if (it.kind == "data") ui.screen = "data" else ui.sheet = it }
            }
        }
        if (!landscape) NavBar(ui.tab) { ui.tab = it; if (it == 0) { ui.part = null; ui.monthShift = 0 } }
      }
    }
    val sh = ui.sheet ?: return
    val close = { ui.sheet = null }
    when {
        sh.kind.startsWith("add:") -> EntrySheet(model, now, sh.kind.removePrefix("add:"), sh.date, sh.account, close)
        sh.kind == "op" -> profile.ops.firstOrNull { it.id == sh.id }?.let { OpSheet(model, it, close) } ?: close()
        sh.kind == "flow" -> sh.flow?.let { f ->
            if (f.ref.startsWith("sick:")) {
                // sick:<работа>:<начало больничного>[:sfr] — расчёт пособия
                val parts = f.ref.split(':')
                val job = profile.jobs.firstOrNull { it.id == parts.getOrNull(1) }
                val leave = job?.sick?.firstOrNull { it.start.toString() == parts.getOrNull(2) }
                if (job != null && leave != null) SickSheet(model, job, leave, close) { ui.sheet = SheetReq("work", id = job.id) } else close()
            }
            else if (f.ref.startsWith("salary") || f.ref.startsWith("advance") || f.ref.startsWith("vacation") || f.ref.startsWith("bonus:"))
                SalarySheet(model, f, close, onSick = { j, l -> ui.sheet = SheetReq("worksick", id = j.id, date = l.start) }) { ui.sheet = SheetReq("data") }
            else if (f.ref.startsWith(Recurring.REF)) engine.recOf(f.ref)?.let { RecurringSheet(model, f, it, close) } ?: close()
            else FlowSheet(model, f, close) { ui.sheet = SheetReq("flow", flow = it) }
        }
        sh.kind == "howcalc" -> {
            val shown = engine.now(model.today, model.today.ym.let { var y = it; repeat(kotlin.math.abs(ui.monthShift)) { y = if (ui.monthShift > 0) y.next() else y.prev() }; y })
            val i = sh.id?.toIntOrNull() ?: -1
            if (i in shown.parts.indices) HowCalcPart(engine, shown, i, close) { ui.part = null; ui.sheet = SheetReq("howcalc", id = "-1") }
            else HowCalcMonth(engine, shown, close) { ui.tab = 1; ui.sheet = SheetReq("month", id = "${shown.month.ym}") }
        }
        sh.kind == "accounts" -> AccountsSheet(model, now, close, onReconcile = { ui.sheet = SheetReq("reconcile") },
            onTransfer = { ui.sheet = SheetReq("add:transfer") }, onAdd = { ui.sheet = SheetReq("add:spend", account = it) })
        // После сверки: если долг кредитки вырос, а в плане было погашение, спрашиваем, прошёл ли платёж.
        sh.kind == "reconcile" -> ReconcileSheet(model, now, onClose = { ui.sheet = if (model.cardQuestion() != null) SheetReq("cardq") else null })
        sh.kind == "cardq" -> model.cardQuestion()?.let { CardQuestionSheet(model, it, close) } ?: close()
        sh.kind == "card" -> CardSheet(model, engine, now, sh.account ?: "", sh.id?.toIntOrNull() ?: 0, close,
            onTerms = { ui.sheet = SheetReq("cardterms", account = sh.account) }, onPay = { ui.sheet = SheetReq("add:transfer") },
            onChange = { ui.sheet = SheetReq("cardchange", account = sh.account) })
        sh.kind == "cardchange" -> CardChangeSheet(model, sh.account ?: "", { ui.sheet = SheetReq("card", account = sh.account, id = "2") })
        sh.kind == "cardterms" -> CardTermsSheet(model, sh.account ?: "", close) { ui.sheet = SheetReq("card", account = sh.account) }
        sh.kind == "data" -> DataSheet(model, profile, onClose = close, onSetup = { ui.sheet = null; ui.screen = "setup" }, onEdit = { ui.sheet = null; ui.screen = "edit" },
            onReset = { model.resetToDemo(); ui.sheet = null })
        sh.kind == "month" -> MonthPlanSheet(engine, now, sh.id?.let { runCatching { val (y, m) = it.split('-'); YearMonth(y.toInt(), m.toInt()) }.getOrNull() } ?: now.month.ym, close) { ui.sheet = SheetReq("flow", flow = it) }
        // Из набора «Все» страница месяца не открывается: перечень остаётся в таблице.
        sh.kind == "howcell" -> HowCellSheet(engine, now, sh.id?.let { runCatching { val (y, m) = it.split('-'); YearMonth(y.toInt(), m.toInt()) }.getOrNull() } ?: now.month.ym, sh.account.orEmpty(), close, showMonth = ui.planSet != 1) { ui.sheet = SheetReq("month", id = sh.id) }
        sh.kind == "plancols" -> { val k = sh.id ?: "all"; val si = PLAN_KEYS.indexOf(k).coerceAtLeast(0)
            PlanColsSheet(engine, now, si, profile.planHidden[PLAN_KEYS[si]] ?: emptyList(), { model.setPlanHidden(PLAN_KEYS[si], it) }, close) }
        sh.kind == "goal" -> GoalSheet2(model, now, profile.goals.firstOrNull { it.id == sh.id }, close)
        sh.kind == "strategy" -> StrategySheet(model, engine, close)
        sh.kind == "loan" -> { val li = sh.id?.toIntOrNull() ?: 0
            LoanSheet(model, engine, now, li, close, onPay = { ui.sheet = SheetReq("add:payoff") }, onTerms = { ui.sheet = SheetReq("loanterms", id = "$li") }, onRates = { ui.sheet = SheetReq("loanrates", id = "$li") }, edit0 = sh.edit) }
        sh.kind == "loanterms" || sh.kind == "loanrefi" -> { val li = sh.id?.toIntOrNull() ?: 0
            LoanTermsSheet(model, li, sh.kind == "loanrefi", onBack = { ui.sheet = SheetReq("loan", id = "$li") }, onRates = { ui.sheet = SheetReq("loanrates", id = "$li") },
                onAccepted = { ni -> ui.sheet = SheetReq("loan", id = "$ni") }) }
        sh.kind == "loanrates" -> { val li = sh.id?.toIntOrNull() ?: 0; LoanRatesSheet(model, li, onBack = { ui.sheet = SheetReq("loan", id = "$li") }) }
        sh.kind == "cushion" -> CushionSheet(model, engine, now, close, onNewAccount = { ui.sheet = SheetReq("account") })
        sh.kind == "capital" -> CapitalSheet(engine, now, close)
        sh.kind == "invest" -> InvestSheet(close)
        sh.kind == "whatif" -> WhatIfSheet(model, close, sh.id?.substringBefore(":"), sh.id?.substringAfter(":", "0")?.toIntOrNull() ?: 0)
        sh.kind == "radar" -> RadarSheet(model, close) { k -> when (k) {
            "move", "grace" -> ui.sheet = SheetReq("add:transfer")
            "stale" -> ui.sheet = SheetReq("reconcile")
            else -> { ui.sheet = null; ui.screen = "data" }
        }; Unit }
        sh.kind == "search" -> SearchSheet(model, close) { ui.sheet = SheetReq("op", id = it) }
        sh.kind == "bill" -> BillSheet(model, profile.bills.firstOrNull { it.id == sh.id }, close)
        sh.kind == "cats" -> CategoriesSheet(model, close, onEdit = { ui.sheet = SheetReq("cat", id = it) }, onNew = { ui.sheet = SheetReq("cat") })
        sh.kind == "cat" -> CategoryEditSheet(model, sh.id, onClose = { ui.sheet = SheetReq("cats") })
        sh.kind == "startpoint" -> StartPointSheet(model, close, openCalendar = sh.edit, preset = sh.date)
        sh.kind == "account" -> AccountSheet(model, now, sh.account, close, onCard = { ui.sheet = SheetReq(if (profile.accounts.any { a -> a.name == it && a.card != null }) "card" else "cardterms", account = it) }) { ui.sheet = SheetReq("reconcile") }
        sh.kind == "withholds" -> WithholdsSheet(model, close,
            onOpen = { jobId, key -> ui.sheet = SheetReq("withhold", id = jobId, account = key) },
            onNew = { kind -> ui.sheet = SheetReq("withhold", id = profile.jobs.firstOrNull()?.id, account = "new:$kind") })
        sh.kind == "prodcal" -> ProdCalSheet(model) { ui.sheet = SheetReq("workcal", id = sh.id, edit = true) }
        // Удержание: id — работа, account — ключ строки или «new:вид» для новой.
        sh.kind == "withhold" -> WithholdSheet(model, sh.id.orEmpty(), sh.account.orEmpty(), { ui.sheet = SheetReq("withholds") })
        sh.kind.startsWith("work") -> profile.jobs.firstOrNull { it.id == sh.id }?.let { j ->
            val toWork = { ui.sheet = SheetReq("work", id = j.id) }
            val toHistory = { ui.sheet = SheetReq("workhist", id = j.id) }
            val toChange = { ui.sheet = SheetReq("workchange", id = j.id) }
            val toIndex = { ui.sheet = SheetReq("workindex", id = j.id) }
            when (sh.kind) {
                "work" -> WorkSheet(model, j, close, onHistory = toHistory, onChange = toChange, onIndex = toIndex,
                    onAll = { ui.sheet = null; ui.onbStep = jobStep(profile.jobs.indexOf(j)); ui.screen = "edit" },
                    onCal = { ui.sheet = SheetReq("workcal", id = j.id) })
                "workcal" -> WorkCalSheet(model, j, toWork, onSick = { l -> ui.sheet = SheetReq("worksick", id = j.id, date = l.start) }, month0 = sh.date?.ym,
                    prod0 = sh.edit, onProdCal = { ui.sheet = SheetReq("prodcal", id = j.id) })
                "worksick" -> j.sick.firstOrNull { it.start == sh.date }?.let { l -> SickSheet(model, j, l, { ui.sheet = SheetReq("workcal", id = j.id, date = l.start) }, onWork = toWork) } ?: toWork()
                "workhist" -> WorkHistorySheet(model, j, toWork, onChange = toChange, onIndex = toIndex)
                "workchange" -> WorkChangeSheet(model, j, toWork)
                "workindex" -> WorkIndexSheet(model, j, toWork)
                else -> Unit
            }
        } ?: close()
    }
}
