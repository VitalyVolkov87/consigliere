package com.wolfpaw.consigliere.ui.screens.plan

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.finance.*
import com.wolfpaw.consigliere.core.model.Profile
import com.wolfpaw.consigliere.data.SaveOutcome
import com.wolfpaw.consigliere.ui.AppState
import com.wolfpaw.consigliere.ui.kit.*
import com.wolfpaw.consigliere.ui.screens.data.*
import com.wolfpaw.consigliere.ui.screens.goals.GoalsScreen
import com.wolfpaw.consigliere.ui.screens.money.monthTitle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private enum class Editor(val label: String) {
    STRATEGY("Сравнить стратегии"), PREPAY("Досрочное погашение кредита"), MONTH("Покупка или разовый доход"), JOB("Работа и зарплата"), INCOME("Другие доходы"),
    PAYMENT("Трата, перевод или повтор"), SALARY("Расчётные листки"), LOAN("Кредиты"), ACCOUNT("Счета"), CARD("Кредитные карты"),
    GOALS("Цели и досрочка"), PENSION("Пенсии")
}

private fun YearMonth.caption() = monthTitle(m) + " " + y

private fun changes(a: Profile, b: Profile) = buildList {
    if (a.jobs != b.jobs) add("Работа и зарплата")
    if (a.incomes != b.incomes || a.pensions != b.pensions) add("Доходы")
    if (a.accounts != b.accounts || a.observations != b.observations) add("Счета и карты")
    if (a.bills != b.bills || a.seriesVersions != b.seriesVersions) add("Регулярные платежи")
    if (a.loans != b.loans) add("Кредиты")
    if (a.ops != b.ops || a.facts != b.facts || a.oneOffs != b.oneOffs) add("Операции месяца")
    if (a.goalOrder != b.goalOrder) add("Порядок целей")
    if (a.goals != b.goals || a.goalsBudget != b.goalsBudget || a.goalsFrom != b.goalsFrom ||
        a.prepayDay != b.prepayDay || a.loanQueues != b.loanQueues || a.growth != b.growth ||
        a.goalCuts != b.goalCuts) add("Цели и досрочка")
}.ifEmpty { listOf("Другие настройки профиля") }.joinToString(" · ")

@Composable
internal fun PlanExperiment(state: AppState, profile: Profile, plan: FinanceSnapshot, selected: YearMonth, close: () -> Unit) {
    val base = remember { profile }
    val original = remember { plan }
    val previous = remember { state.previousPlanProfile() }
    val draft = remember { state.scenarioCopy(base) }
    val candidate = draft.profile ?: return
    var month by remember { mutableStateOf(selected.coerceIn(plan.months.first().ym, plan.months.last().ym)) }
    var editor by remember { mutableStateOf<Editor?>(null) }
    var history by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val dirty = remember(candidate) { candidate.copy(mainChanges = base.mainChanges) != base }
    val target = if (history) previous ?: base else candidate
    var result by remember(target, history) { mutableStateOf<FinanceSnapshot?>(if (target === base) original else null) }
    var failed by remember(target, history) { mutableStateOf(false) }
    LaunchedEffect(target, history) {
        if (target !== base) {
            val calculated = withContext(Dispatchers.Default) {
                runCatching { if (history) FinanceBook.calculate(target, state.asOf).full else draft.financePlanSnapshot }.getOrNull()
            }
            result = calculated
            failed = calculated == null || calculated.months.isEmpty()
        }
    }
    fun leave() {
        when {
            confirm.isNotEmpty() -> confirm = ""
            editor != null -> editor = null
            history -> history = false
            dirty -> confirm = "discard"
            else -> close()
        }
    }
    Dialog(onDismissRequest = { leave() }, properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false)) {
        Column(Modifier.fillMaxSize().background(Kit.Bg).safeDrawingPadding()) {
            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                KitTitle(if (history) "Что изменилось" else "Что, если?", Modifier.weight(1f))
                KitButton(if (editor != null) "К сравнению" else if (history) "Назад" else "Закрыть",
                    small = true, secondary = true) { leave() }
            }
            if (!history) KitLabel("Черновик в памяти · основной профиль не меняется",
                Modifier.padding(horizontal = Kit.ScreenPad, vertical = 4.dp), color = Kit.Accent)
            val exit: () -> Unit = { editor = null }
            val ready = result?.takeIf { it.months.isNotEmpty() }
            val last = minOf(original.months.last().ym, ready?.months?.lastOrNull()?.ym ?: original.months.last().ym)
            LaunchedEffect(last) { if (month > last) month = last }
            if (profile !== base) {
                KitLabel("Профиль изменился. Откройте сравнение заново.")
                KitButton("Закрыть", onClick = close)
            } else if (confirm.isNotEmpty()) {
                KitCard(Modifier.padding(16.dp)) {
                    val apply = confirm == "apply"
                    KitTitle(if (apply) "Записать изменения в профиль?" else "Удалить черновик?")
                    KitLabel(changes(base, candidate))
                    KitButton(if (apply) "Применить к профилю" else "Удалить черновик", danger = !apply, fullWidth = true) {
                        if (!apply) close() else {
                            val saved = state.applyScenario(base, draft)
                            if (saved is SaveOutcome.Failed) {
                                error = saved.message
                                confirm = ""
                            } else close()
                        }
                    }
                    KitButton("Вернуться", secondary = true, fullWidth = true) { confirm = "" }
                }
            } else if (editor != null) {
                Box(Modifier.weight(1f)) {
                    when (editor) {
                        Editor.STRATEGY -> if (ready != null && !ready.blocked) {
                            StrategyComparison(draft, candidate, ready) { order ->
                                val result = draft.update(candidate.copy(goalOrder = order))
                                error = (result as? SaveOutcome.Failed)?.message
                                editor = null
                            }
                        }
                        Editor.JOB -> JobsSheet(draft, exit)
                        Editor.INCOME -> IncomesSheet(draft, exit)
                        Editor.LOAN -> LoansSheet(draft, exit)
                        Editor.ACCOUNT -> AccountsSheet(draft, exit)
                        Editor.CARD -> AccountsSheet(draft, exit, onlyKind = com.wolfpaw.consigliere.core.model.Account.Kind.CREDIT_CARD)
                        Editor.PREPAY -> com.wolfpaw.consigliere.ui.screens.money.OpSheet(draft, state.asOf,
                            startType = com.wolfpaw.consigliere.ui.screens.money.OpType.PREPAY,
                            startDay = maxOf(state.asOf, month.first), onClose = exit)
                        Editor.PAYMENT -> com.wolfpaw.consigliere.ui.screens.money.OpSheet(draft, state.asOf,
                            startDay = maxOf(state.asOf, month.first), onClose = exit)
                        Editor.SALARY -> PaymentsSheet(draft, exit)
                        Editor.PENSION -> PensionsSheet(draft, exit)
                        Editor.GOALS -> GoalsScreen(draft)
                        Editor.MONTH -> if (ready != null && !ready.blocked)
                            PlanJournal(draft, candidate, ready, month, { month = maxOf(it, state.asOf.ym) }, exit)
                        null -> Unit
                    }
                }
            } else Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(Kit.ScreenPad),
                verticalArrangement = Arrangement.spacedBy(Kit.BlockGap)) {
                if (history) KitLabel("Последняя сохранённая правка этого сеанса. Обе версии рассчитаны на одну дату.")
                if (!history && !dirty && previous != null)
                    KitButton("Что изменилось", fullWidth = true, secondary = true,
                        description = "Что изменилось после последней правки") { history = true }
                if (!history && !dirty) KitLabel("Выберите месяц и измените данные. Черновик хранится до закрытия приложения.")
                if (history || dirty) KitLabel(if (history) changes(target, base) else changes(base, target), color = Kit.Text)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    KitIconButton(KitIcon.LEFT, "Предыдущий месяц", enabled = month > original.months.first().ym) { month = month.prev() }
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { KitTitle(month.caption()) }
                    KitIconButton(KitIcon.RIGHT, "Следующий месяц", enabled = month < last) { month = month.next() }
                }
                when {
                    failed -> KitLabel("Не удалось рассчитать вариант.", color = Kit.Warn)
                    ready == null -> KitLabel("Сравниваю планы…")
                    ready.blocked -> KitLabel(ready.gaps.firstOrNull { it.blocking }?.detail ?: "Проверьте данные", color = Kit.Warn)
                    history -> Impact(ready, original, month) { month = it }
                    dirty -> Impact(original, ready, month) { month = it }
                }
                error?.let { KitLabel(it, color = Kit.Warn) }
                if (!history) {
                    if (ready != null && !ready.blocked) KitButton("Сравнить стратегии", fullWidth = true,
                        secondary = dirty) { editor = Editor.STRATEGY }
                    if (dirty && ready != null && !ready.blocked)
                        KitButton("Применить изменения", Modifier.testTag("scenario-apply"), fullWidth = true) { confirm = "apply" }
                    val sections = listOf(
                        "Месяц" to listOf(Editor.MONTH, Editor.PAYMENT, Editor.PREPAY),
                        "Доходы" to listOf(Editor.JOB, Editor.SALARY, Editor.INCOME, Editor.PENSION),
                        "Счета и обязательства" to listOf(Editor.ACCOUNT, Editor.CARD, Editor.LOAN, Editor.GOALS),
                    )
                    for ((title, items) in sections) {
                        KitLabel(title, color = Kit.Accent)
                        KitCard(verticalArrangement = Arrangement.spacedBy(0.dp)) {
                            for (item in items) {
                                if (item == Editor.MONTH && (ready == null || ready.blocked)) continue
                                if (item == Editor.PREPAY && candidate.loans.isEmpty()) continue
                                if (item == Editor.SALARY && candidate.jobs.isEmpty()) continue
                                KitRow(item.label, onClick = { error = null; editor = item })
                            }
                        }
                    }
                    if (dirty) KitButton("Отменить всё", secondary = true, fullWidth = true,
                        description = "Отменить все изменения") { confirm = "discard" }
                }
            }
        }
    }
}

private fun impactAmount(k: Kop) = rubText(k) + " ₽"

@Composable
private fun Difference(label: String, old: Kop, new: Kop) {
    if (old == new) return
    val diff = new - old
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        KitLabel(label + "  ·  " + (if (diff.v > 0) "+" else "") + impactAmount(diff), color = Kit.Accent)
        KitLabel(impactAmount(old) + "   →   " + impactAmount(new), color = Kit.Text)
    }
}

@Composable
private fun Impact(before: FinanceSnapshot, after: FinanceSnapshot, ym: YearMonth, pick: (YearMonth) -> Unit) {
    val a = before.months.firstOrNull { it.ym == ym }?.row ?: return
    val b = after.months.firstOrNull { it.ym == ym }?.row ?: return
    val x = before.capital.firstOrNull { it.ym == ym }
    val y = after.capital.firstOrNull { it.ym == ym }
    val first = remember(before, after) {
        val old = before.months.associateBy { it.ym }
        after.months.firstOrNull { m ->
            val r = old[m.ym]?.row
            r != null && (r.income != m.row.income || r.payments != m.row.payments ||
                r.used != m.row.used || r.closing != m.row.closing || r.cap != m.row.cap || r.flows.goals != m.row.flows.goals ||
                r.flows.early != m.row.flows.early || r.flows.cards != m.row.flows.cards)
        }?.ym
    }
    if (first != null && first != ym) KitButton("Первые изменения · " + first.caption(),
        small = true, secondary = true, fullWidth = true) { pick(first) }
    KitCard {
        KitTitle("Было → стало")
        val numbers = listOf(
            Triple("Доходы", a.income, b.income),
            Triple("Платежи по плану", a.payments, b.payments),
            Triple("Кредиты", a.flows.loans, b.flows.loans),
            Triple("Счета", a.flows.bills, b.flows.bills),
            Triple("Минимум по картам", a.flows.cardMinimum, b.flows.cardMinimum),
            Triple("Досрочка", a.flows.early, b.flows.early),
            Triple("Цели", a.flows.goals, b.flows.goals),
            Triple("Лимит на жизнь", a.cap, b.cap),
            Triple("Потрачено и запланировано", a.used, b.used),
            Triple("Осталось на жизнь", a.left, b.left),
            Triple("Сверх лимита", a.over, b.over),
            Triple("Резерв на конец", a.closing, b.closing)
        ) + if (x != null && y != null) listOf(Triple("Долг", x.debt, y.debt), Triple("Капитал", x.capital, y.capital)) else emptyList()
        if (numbers.none { it.second != it.third }) KitLabel("Эти показатели за выбранный месяц не изменились.")
        for ((label, old, new) in numbers) Difference(label, old, new)
        if (ym == before.asOf.ym) {
            Difference("Можно потратить сегодня со своих счетов", before.availableFromOwn, after.availableFromOwn)
        }
        val gap = after.months.firstOrNull { it.row.closing.v < 0L }
        if (gap != null && gap.ym != ym) {
            KitLabel("Первый месяц с нехваткой · " + gap.ym.caption() + " · " + impactAmount(-gap.row.closing), color = Kit.Warn)
            KitButton("Показать месяц", secondary = true, fullWidth = true) { pick(gap.ym) }
        }
        if (b.closing.v < 0L) KitLabel("Дефицит на конец месяца " + impactAmount(-b.closing), color = Kit.Warn)
    }
    val movements = remember(before, after, ym) {
        fun totals(s: FinanceSnapshot) = s.calendar.ofMonth(ym)
            .filter { it.isIncome || it.isPayment }
            .groupBy { e ->
                val title = e.title.ifBlank {
                    when (e.ref.substringBefore(":")) {
                        "salary" -> "Зарплата"
                        "advance" -> "Аванс"
                        "cardmin" -> "Минимум по карте"
                        "cardgoal" -> "Погашение карты из целей"
                        "loanprepay", "prepay" -> "Досрочка"
                        else -> if (e.isIncome) "Доход" else "Платёж"
                    }
                }
                e.date.d to title
            }.mapValues { (_, rows) -> Kop(rows.sumOf { it.amount.v }) }
        val l = totals(before)
        val r = totals(after)
        (l.keys + r.keys).sortedBy { it.first }.mapNotNull { key ->
            val old = l[key] ?: Kop(0)
            val new = r[key] ?: Kop(0)
            if (old == new) null else Triple(key.first.toString() + " · " + key.second, old, new)
        }
    }
    if (movements.isNotEmpty()) RevealSection("Какие операции изменились", "scenario-moves") {
        KitLabel("Списания показаны со знаком минус. Суммы сгруппированы по дню и названию.")
        for ((label, old, new) in movements) Difference(label, old, new)
    }
    val limit = minOf(before.months.last().ym, after.months.last().ym)
    val start = maxOf(before.months.first().ym, after.months.first().ym)
    fun interest(s: FinanceSnapshot) = Kop(s.loanSchedule.sumOf { if (it.ym in start..limit) it.interest.v else 0L } +
        s.cardSchedule.sumOf { if (it.ym in start..limit) it.interest.v else 0L })
    val oldCost = remember(before, limit) { interest(before) }
    val newCost = remember(after, limit) { interest(after) }
    fun cardCost(s: FinanceSnapshot) = Kop(s.cardSchedule.sumOf { if (it.ym in start..limit) it.interest.v else 0L })
    val oldCard = remember(before, limit) { cardCost(before) }
    val newCard = remember(after, limit) { cardCost(after) }
    val oldGoals = before.goalRoad.steps.associateBy { it.key }
    val newGoals = after.goalRoad.steps.associateBy { it.key }
    val keys = (oldGoals.keys + newGoals.keys).filter {
        oldGoals[it]?.closedAt != newGoals[it]?.closedAt || (it in oldGoals) != (it in newGoals)
    }
    if (oldCost != newCost || oldCard != newCard || keys.isNotEmpty()) KitCard {
        KitTitle("Прогноз до " + limit.caption())
        Difference("Проценты по кредитам", oldCost - oldCard, newCost - newCard)
        Difference("Проценты по картам", oldCard, newCard)
        Difference("Все проценты за период", oldCost, newCost)
        for (key in keys) {
            val left = oldGoals[key]
            val right = newGoals[key]
            fun date(step: FinanceGoalStepResult?) = if (step == null) "вне очереди" else
                step.closedAt?.caption() ?: "без даты"
            KitRow(right?.title ?: left?.title.orEmpty(), value = date(left) + " → " + date(right), wide = true)
        }
    }
}
