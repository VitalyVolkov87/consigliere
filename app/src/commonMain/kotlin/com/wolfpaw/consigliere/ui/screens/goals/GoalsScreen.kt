package com.wolfpaw.consigliere.ui.screens.goals

import com.wolfpaw.consigliere.ui.kit.FontStep
import com.wolfpaw.consigliere.core.model.GoalBlock as GoalSection
import com.wolfpaw.consigliere.ui.kit.KitType
import com.wolfpaw.consigliere.ui.kit.fontStepOf
import com.wolfpaw.consigliere.ui.kit.accessibleClick
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.finance.loanExecution
import com.wolfpaw.consigliere.core.finance.FinanceCapitalMonth
import com.wolfpaw.consigliere.core.finance.FinanceCushionMonth
import com.wolfpaw.consigliere.core.finance.FinanceGoalStepResult
import com.wolfpaw.consigliere.core.finance.FinanceLoanScheduleRow
import com.wolfpaw.consigliere.core.finance.FinanceLoanSummary
import com.wolfpaw.consigliere.core.finance.loanBalanceAt
import com.wolfpaw.consigliere.core.finance.FinanceSnapshot
import com.wolfpaw.consigliere.core.finance.financeSavingsSaved
import com.wolfpaw.consigliere.core.model.goalOrderOn
import com.wolfpaw.consigliere.core.model.Account
import com.wolfpaw.consigliere.core.model.Bp
import com.wolfpaw.consigliere.core.model.Goal
import com.wolfpaw.consigliere.core.model.Loan
import com.wolfpaw.consigliere.core.model.LoanId
import com.wolfpaw.consigliere.core.model.LoanQueue
import com.wolfpaw.consigliere.core.model.Profile
import com.wolfpaw.consigliere.core.model.SavingsMode
import com.wolfpaw.consigliere.ui.AppState
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitButton
import com.wolfpaw.consigliere.ui.kit.KitCard
import com.wolfpaw.consigliere.ui.kit.KitCheck
import com.wolfpaw.consigliere.ui.kit.KitIcon
import com.wolfpaw.consigliere.ui.kit.KitIconView
import com.wolfpaw.consigliere.ui.kit.KitLabel
import com.wolfpaw.consigliere.ui.kit.KitRow
import com.wolfpaw.consigliere.ui.kit.KitText
import com.wolfpaw.consigliere.ui.kit.KitQuietButton
import com.wolfpaw.consigliere.ui.kit.KitTitle
import com.wolfpaw.consigliere.ui.kit.Months
import com.wolfpaw.consigliere.ui.kit.rateText
import com.wolfpaw.consigliere.ui.kit.rubRoundText
import com.wolfpaw.consigliere.ui.kit.rubRoundValue
import com.wolfpaw.consigliere.ui.kit.rublesText
import com.wolfpaw.consigliere.ui.kit.rubText
import com.wolfpaw.consigliere.ui.screens.data.GoalsSheet
import com.wolfpaw.consigliere.ui.screens.money.ExplainSheet
import com.wolfpaw.consigliere.ui.screens.money.MoneyRow
import com.wolfpaw.consigliere.ui.screens.money.monthName
import com.wolfpaw.consigliere.ui.screens.money.monthTitle
import com.wolfpaw.consigliere.ui.screens.data.payLineCaption
import com.wolfpaw.consigliere.ui.screens.data.remainderPolicyLabel
import com.wolfpaw.consigliere.ui.screens.data.prepayDayText
import com.wolfpaw.consigliere.ui.screens.data.payLineMoney

/**
 * Цели: дорога 3.12. Сверху капитал, то есть все деньги минус долги, дальше блоки по порядку дат:
 * цели профиля, погашение кредитов и подушка. Внизу стратегия погашения и то, что ещё не настроено.
 *
 * Второго расчёта на экране нет (требование 43): капитал, дорога целей, подушка, долги и месяцы
 * приходят из [FinanceSnapshot]. Экран складывает готовые числа в подписи. Если снимок заблокирован
 * или данных не хватает, экран честно говорит об этом и не подставляет старый расчёт.
 *
 * Правка живёт в одном месте: нажатие на цель открывает [GoalsSheet] из раздела «Данные», там же взнос,
 * срок и счёт. Вложения теперь живут в «Данных»: пункт «Вложения» стоит здесь только пока их нет,
 * и ведёт словами туда же, а не в пустой экран.
 */
@Composable
fun GoalsScreen(state: AppState) {
    var prepay by remember { mutableStateOf(false) }
    if (prepay) {
        com.wolfpaw.consigliere.ui.screens.goals.PrepaySheet(state) { prepay = false }
        return
    }
    // Договор кредита открывается из дороги (3.13) и ведёт в рефинансирование с уже выбранным кредитом.
    var contractId by remember { mutableStateOf<LoanId?>(null) }
    if (contractId != null) {
        com.wolfpaw.consigliere.ui.screens.data.LoansSheet(state, { contractId = null }, contractId?.v)
        return
    }
    val profile = state.profile
    val snapshot = state.financePlanReady?.takeIf { !it.blocked }
        ?: state.financeSnapshot?.takeIf { !it.blocked }
    if (profile == null || snapshot == null || snapshot.months.isEmpty()) {
        GoalsEmpty(state, state.financeSnapshot ?: state.financePlanSnapshot)
        return
    }

    // «Сейчас» внутри снимка: за концом горизонта смотреть нечего, но пустым экран не становится.
    val nowYm = snapshot.months.lastOrNull { it.ym <= state.asOf.ym }?.ym ?: snapshot.months.first().ym
    val today = state.asOf.ym
    var pickedMonth by remember(nowYm) { mutableStateOf(nowYm) }
    val viewYm = snapshot.months.firstOrNull { it.ym == pickedMonth }?.ym ?: nowYm
    val prepayMonth = remember(snapshot, viewYm) { prepayByLoan(snapshot, viewYm) }
    val capital = remember(snapshot) { snapshot.capital }
    val todayDebts = remember(snapshot, profile, state.asOf) { debtLines(snapshot, profile, state.asOf) }
    val debts = remember(todayDebts, snapshot, viewYm) { debtPaymentsFor(todayDebts, snapshot, viewYm) }
    val cushion = remember(snapshot, profile) { cushionOf(snapshot, profile) }
    val cushionGoal = remember(profile.goals) { profile.goals.any { it.name.startsWith(CUSHION_NAME, ignoreCase = true) } }
    // В ленте только активные цели из goalOrder (схема 59), в порядке распределения денег.
    val road = remember(profile, debts, cushionGoal) { roadItems(profile, debts, cushionGoal) }

    var goalsSheet by remember { mutableStateOf(false) }
    var goalToOpen by remember { mutableStateOf<com.wolfpaw.consigliere.core.model.GoalId?>(null) }
    var cushionSheet by remember { mutableStateOf(false) }
    var savingsSheet by remember { mutableStateOf(false) }
    var orderSheet by remember { mutableStateOf(false) }
    var queueSheet by remember { mutableStateOf<LoanQueue?>(null) }
    var queueNew by remember { mutableStateOf(false) }
    var cardGoalSheet by remember { mutableStateOf(false) }
    var strategySheet by remember { mutableStateOf(false) }
    var remainderSheet by remember { mutableStateOf(false) }
    var addSheet by remember { mutableStateOf(false) }
    var debtsSheet by remember { mutableStateOf(false) }

    val openGoal: (Goal?) -> Unit = { goal ->
        goalToOpen = goal?.id
        goalsSheet = true
    }

    val activeKeys = remember(profile) { profile.goalOrderOn().toSet() }
    val inactiveQueues = remember(profile) {
        profile.loanQueues.filter { it.loans.isNotEmpty() && "queue:" + it.id !in activeKeys }
    }
    val inactiveGoals = remember(profile) {
        profile.goals.filter { "goal:" + it.id.v !in activeKeys }
    }
    val unqueued = remember(profile, debts) {
        val queued = profile.loanQueues.flatMap { it.loans }.toSet()
        debts.filter { it.loan !in queued }
    }
    val cushionInactive = "cushion" !in activeKeys && !cushionGoal
    val savingsInactive = "savings" !in activeKeys

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(Kit.ScreenPad),
        verticalArrangement = Arrangement.spacedBy(Kit.BlockGap),
    ) {
        KitTitle("Цели")
        snapshot.notices.forEach { KitLabel(it, color = Kit.Warn) }
        MonthMoneyCard(
            state = state,
            nowYm = nowYm,
            selected = viewYm,
            onMonth = { pickedMonth = it },
            onStrategy = { strategySheet = true },
            onRemainder = { remainderSheet = true },
        )

        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            SectionLabel("Приоритеты", Modifier.weight(1f))
            if (road.isNotEmpty()) KitQuietButton(
                "Изменить",
                Modifier.testTag("goals-order-open"),
                description = "Изменить порядок распределения денег",
            ) { orderSheet = true }
        }
        if (road.isEmpty()) {
            KitCard(Modifier.testTag("goals-road-empty")) {
                KitTitle("На что копить?")
                KitLabel("Сначала деньги идут на первую цель. Когда она достигнута, остаток переходит к следующей.")
            }
        }
        road.forEach { item ->
            StepStatusLine(
                state = state,
                key = when (item) {
                    is RoadItem.GoalBlock -> "goal:" + item.goal.id.v
                    is RoadItem.Queue -> "queue:" + item.queue.id
                    is RoadItem.CardDebt -> "card:" + item.account.id.v
                    RoadItem.Cushion -> "cushion"
                    RoadItem.Savings -> "savings"
                },
            )
            when (item) {
                is RoadItem.GoalBlock -> RoadRow(item.date, "goals-road-goal-" + item.goal.id.v) {
                    GoalBlock(goal = item.goal, today = today, profile = profile) { openGoal(item.goal) }
                }
                is RoadItem.Queue -> RoadRow(item.date, "goals-road-queue-" + item.queue.id) {
                    QueueBlock(
                        queue = item.queue,
                        lines = queueOrder(item.queue, profile.loans).mapNotNull { id ->
                            debts.firstOrNull { it.loan == id }
                        },
                        close = item.date,
                        prepayDay = profile.prepayDay,
                        viewYm = viewYm,
                        prepayMonth = prepayMonth,
                        on = state.asOf,
                        schedule = remember(snapshot) { snapshot.loanExecution() },
                        onContract = { contractId = it },
                        onOpen = { queueSheet = item.queue },
                    )
                }
                is RoadItem.CardDebt -> RoadRow(
                    snapshot.goalRoad.step("card:" + item.account.id.v)?.closedAt,
                    "goals-road-card-" + item.account.id.v,
                ) {
                    CardDebtBlock(
                        account = item.account,
                        snapshot = snapshot,
                        step = snapshot.goalRoad.step("card:" + item.account.id.v),
                    )
                }
                RoadItem.Cushion -> RoadRow(
                    snapshot.goalRoad.step("cushion")?.closedAt ?: stepDate(state, "cushion"),
                    "goals-road-cushion",
                ) {
                    CushionLine(
                        cushion = cushion,
                        today = today,
                        close = snapshot.goalRoad.step("cushion")?.closedAt ?: stepDate(state, "cushion"),
                        left = cushion.left,
                        onOpen = { cushionSheet = true },
                    )
                }
                RoadItem.Savings -> RoadRow(
                    snapshot.goalRoad.step("savings")?.closedAt ?: stepDate(state, "savings"),
                    "goals-road-savings",
                ) {
                    SavingsCard(
                        profile = profile,
                        capital = capital,
                        nowYm = nowYm,
                        step = snapshot.goalRoad.step("savings"),
                        onOpen = { savingsSheet = true },
                    )
                }
            }
        }

        // Настроенные или готовые к настройке цели, которых нет в ленте (схема 59).
        val hasInactive = cushionInactive || savingsInactive || inactiveQueues.isNotEmpty() ||
            inactiveGoals.isNotEmpty() || unqueued.isNotEmpty()
        AddGoalButton { addSheet = true }
        var inactiveOpen by remember { mutableStateOf(false) }
        if (hasInactive) KitCard {
            KitRow("Вне плана", expanded = inactiveOpen, onClick = { inactiveOpen = !inactiveOpen })
        }
        if (hasInactive && inactiveOpen) {
            if (cushionInactive) {
                InactiveRow(
                    title = "Подушка на " + profile.cushionMonths + " " + goalMonthsWord(profile.cushionMonths),
                    subtitle = "обязательные и жизнь за срок, включить в план",
                    tag = "inactive-cushion",
                ) { cushionSheet = true }
            }
            inactiveQueues.forEach { q ->
                InactiveRow(
                    title = q.name,
                    subtitle = "досрочное погашение, " + q.loans.size + " " + loansWord(q.loans.size) +
                        ", включить в план",
                    tag = "inactive-queue-" + q.id,
                ) { queueSheet = q }
            }
            inactiveGoals.forEach { g ->
                InactiveRow(
                    title = g.name,
                    subtitle = "цель на деньги, включить в план",
                    tag = "inactive-goal-" + g.id.v,
                ) { openGoal(g) }
            }
            if (savingsInactive) {
                InactiveRow(
                    title = "Накопления",
                    subtitle = "отдельные счета и срок, включить в план",
                    tag = "inactive-savings",
                ) { savingsSheet = true }
            }
            if (unqueued.isNotEmpty()) {
                InactiveRow(
                    title = "Кредиты вне целей",
                    subtitle = "досрочного погашения нет: " + rubText(Kop(unqueued.sumOf { it.debt.v })) + " ₽",
                    tag = "inactive-debts",
                ) { debtsSheet = true }
            }
        }

        var forecast by remember { mutableStateOf(false) }
        KitCard {
            KitRow("Капитал и прогноз", expanded = forecast, onClick = { forecast = !forecast })
        }
        if (forecast) {
            CapitalCard(capital, viewYm)
            ForecastCard(capital)
        }

    }

    if (goalsSheet) GoalsSheet(
        state,
        onClose = {
            goalsSheet = false
            goalToOpen = null
        },
        openGoal = profile.goals.firstOrNull { it.id == goalToOpen },
        addNew = goalToOpen == null,
    )
    if (cushionSheet) com.wolfpaw.consigliere.ui.screens.data.CushionSheet(state) { cushionSheet = false }
    if (savingsSheet) com.wolfpaw.consigliere.ui.screens.data.SavingsSheet(state) { savingsSheet = false }
    if (remainderSheet) com.wolfpaw.consigliere.ui.screens.data.RemainderSheet(state) { remainderSheet = false }
    if (orderSheet) GoalOrderSheet(
        state,
        onClose = { orderSheet = false },
        onAddGoal = {
            orderSheet = false
            addSheet = true
        },
    )
    if (strategySheet) StrategySheet(state) { strategySheet = false }
    if (queueNew || queueSheet != null) {
        QueueForm(state, queueSheet) {
            queueNew = false
            queueSheet = null
        }
    }
    if (cardGoalSheet) CardGoalForm(state) { cardGoalSheet = false }
    if (addSheet) AddGoalSheet(
        onClose = { addSheet = false },
        onMoney = {
            addSheet = false
            openGoal(null)
        },
        onPrepay = {
            addSheet = false
            queueNew = true
        },
        onCardDebt = {
            addSheet = false
            cardGoalSheet = true
        },
        onCushion = {
            addSheet = false
            cushionSheet = true
        },
        onSavings = {
            addSheet = false
            savingsSheet = true
        },
    )
    if (debtsSheet) ExplainSheet("Кредиты вне целей", { debtsSheet = false }) {
        DebtsBlock(
            profile = profile,
            lines = unqueued,
            lastClose = closureOf(unqueued),
            on = state.asOf,
            viewYm = viewYm,
            prepayMonth = prepayMonth,
            schedule = remember(snapshot) { snapshot.loanExecution() },
            onOpen = { debtsSheet = false; prepay = true },
            onContract = { debtsSheet = false; contractId = it },
            title = "Кредиты вне целей",
            noteOverride = "в цели досрочного погашения не входят: деньги целей сюда не идут, платежи по графику",
        )
    }
}

/** Сколько кредитов словами: 1 кредит, 2 кредита, 5 кредитов. */
private fun loansWord(n: Int): String {
    val ten = n % 100
    val one = n % 10
    return when {
        ten in 11..14 -> "кредитов"
        one == 1 -> "кредит"
        one in 2..4 -> "кредита"
        else -> "кредитов"
    }
}

/** Строка цели, которая не в ленте: название, подпись и вход в настройки. */
@Composable
private fun InactiveRow(title: String, subtitle: String, tag: String, onOpen: () -> Unit) {
    KitCard(Modifier.fillMaxWidth().testTag(tag), onClick = onOpen, talk = title + ", " + subtitle) {
        Text(
            title,
            Modifier.fillMaxWidth(),
            color = Kit.Text,
            fontSize = KitType.Emphasis.sp,
            fontWeight = FontWeight.SemiBold,
        )
        KitLabel(subtitle)
    }
}

/** Выбор типа новой цели для ленты: деньги, досрочное погашение, карта, подушка или накопления. */
@Composable
private fun AddGoalSheet(
    onClose: () -> Unit,
    onMoney: () -> Unit,
    onPrepay: () -> Unit,
    onCardDebt: () -> Unit,
    onCushion: () -> Unit,
    onSavings: () -> Unit,
) {
    ExplainSheet("Добавить цель", onClose) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Kit.BlockGap)) {
            KitLabel("Куда направить деньги?")
            InactiveRow(
                "Цель на деньги",
                "задайте сумму и срок",
                "add-goal-money",
            ) { onMoney() }
            InactiveRow(
                "Досрочное погашение",
                "список кредитов, целей может быть несколько",
                "add-goal-prepay",
            ) { onPrepay() }
            InactiveRow(
                "Погашение долга кредитной карты",
                "сумма на цели идёт на карту, долг пересчитывается после сверки",
                "add-goal-card",
            ) { onCardDebt() }
            InactiveRow(
                "Подушка",
                "обязательные платежи и жизнь за срок",
                "add-goal-cushion",
            ) { onCushion() }
            InactiveRow(
                "Накопления",
                "отдельные счета и срок",
                "add-goal-savings",
            ) { onSavings() }
        }
    }
}

/** Профиля нет или плана нет: говорим об этом словами и даём один путь дальше. */
@Composable
private fun GoalsEmpty(state: AppState, snapshot: FinanceSnapshot? = null) {
    com.wolfpaw.consigliere.ui.screens.data.ProfileReview(state, snapshot)
}

// ---------------------------------------------------------------------------------------------
// Верх: капитал
// ---------------------------------------------------------------------------------------------

/**
 * «Капитал» 3.12: все деньги минус долги и подпись, с какого месяца план выходит в плюс.
 *
 * Число берёт снимок ([FinanceCapitalMonth]): свободные деньги месяца
 * плюс накопления минус остатки кредитов и долг карт (п. 11.3). Знак и месяц выхода в плюс
 * считаются по всему горизонту, а не пишутся словами.
 */
@Composable
private fun CapitalCard(series: List<FinanceCapitalMonth>, nowYm: YearMonth) {
    val point = series.firstOrNull { it.ym == nowYm }
    val note = point?.let { capitalNote(it, series) }.orEmpty()

    KitCard(Modifier.testTag("goals-capital")) {
        KitLabel("Капитал на конец " + monthFrom(nowYm))
        if (point == null) {
            BigMoney(NO_VALUE, "goals-capital-value", "Капитал: посчитается с планом")
            KitLabel("Капитал посчитается, когда появится план.")
            return@KitCard
        }
        BigMoney(
            value = rubRoundText(point.capital) + "\u00A0₽",
            tag = "goals-capital-value",
            // Диктор слышит полный состав с вложениями и месяцем, на экране стоит короткая строка.
            description = "Капитал: " + rubRoundText(point.capital) + " рублей. " + note + " " + capitalTalk(point, nowYm),
            color = if (point.capital.v >= 0L) Kit.Green else Kit.Text,
        )
        KitLabel(note, Modifier.testTag("goals-capital-status"))
        Text(
            capitalComposition(point),
            Modifier.fillMaxWidth().testTag("goals-capital-note"),
            color = Kit.Muted,
            fontSize = KitType.Label.sp,
            lineHeight = 18.sp,
        )
    }
}

/**
 * Из чего сложился капитал: свободные деньги, накопления, вложения и долг на конец месяца.
 *
 * Вложения это деньги на брокерских счетах, и они уже внутри свободных денег: строка называет их,
 * а не прибавляет второй раз. Поэтому капитал от появления портфеля не меняется.
 */
internal fun capitalComposition(point: FinanceCapitalMonth): String {
    val p = capitalParts(point)
    return "накопления " + rublesText(p.savings) + "\u00A0₽ · свои деньги " + rublesText(p.free) +
        "\u00A0₽ · долги " + rublesText(p.debt) + "\u00A0₽"
}

/** Три числа строки капитала в рублях, уже сведённые так, что накопления плюс свои минус долги равны капиталу. */
internal data class CapitalParts(val savings: Long, val free: Long, val debt: Long)

/**
 * Округление каждого числа по отдельности может дать разницу в рубль: 161 875,43 и 5 541 934,57
 * печатаются как 161 875 и 5 541 935, а капитал −5 380 059,14 как −5 380 059. Строка тогда
 * не сходится на рубль, и человек видит ошибку там, где её нет. Поэтому разницу забирает
 * самая крупная часть: правило подгонки то же, что у ячеек частей месяца.
 */
internal fun capitalParts(point: FinanceCapitalMonth): CapitalParts {
    val s = rubRoundValue(point.savings)
    val f = rubRoundValue(point.free)
    var d = rubRoundValue(point.debt)
    var savings = s
    var free = f
    val diff = rubRoundValue(point.capital) - (s + f - d)
    when {
        diff == 0L -> Unit
        kotlin.math.abs(d) >= maxOf(kotlin.math.abs(s), kotlin.math.abs(f)) -> d -= diff
        kotlin.math.abs(f) >= kotlin.math.abs(s) -> free += diff
        else -> savings += diff
    }
    return CapitalParts(savings, free, d)
}

/** Тот же состав словами для диктора: вложения уже внутри свободных денег, месяц назван. */
internal fun capitalTalk(point: FinanceCapitalMonth, nowYm: YearMonth): String {
    val savings = if (point.savings.v > 0L) " плюс накопления " + rubRoundText(point.savings) + "\u00A0₽" else ""
    val investments = if (point.investments.v > 0L) ", в том числе вложения " + rubRoundText(point.investments) + "\u00A0₽" else ""
    return "Свободные деньги " + rubRoundText(point.free) + "\u00A0₽" + investments + savings + " минус долги " +
        rubRoundText(point.debt) + "\u00A0₽ на конец " + monthGen(nowYm) + "."
}

/** Подпись относится только к выбранному месяцу и его будущему. */
internal fun capitalNote(point: FinanceCapitalMonth, series: List<FinanceCapitalMonth>): String {
    if (point.capital.v < 0L) {
        val next = series.firstOrNull { it.ym > point.ym && it.capital.v > 0L }
        if (next != null) return "По плану капитал выйдет в плюс в " + monthIn(next.ym) + "."
        return if (point.debt.v > 0L) "Долг превышает деньги и накопления." else "Свободный остаток отрицательный."
    }
    if (point.debt.v == 0L) return "Долга нет."
    if (point.capital.v == 0L) return "Деньги и накопления равны долгу."
    return "Долг ещё есть, но денег и накоплений уже больше."
}

// ---------------------------------------------------------------------------------------------
// Дорога: блок цели
// ---------------------------------------------------------------------------------------------

/**
 * Блок цели: сколько уже есть из нужного, полоса и подпись к сроку и счёту. Сумма и срок стоят в профиле,
 * «уже есть» это сумма на день заведения плюс журнал взносов, тот же счёт у листа цели.
 */
@Composable
private fun GoalBlock(goal: Goal, today: YearMonth, profile: Profile, onOpen: () -> Unit) {
    val hasTarget = goal.target.v > 0L
    val saved = savedOf(goal, today)
    val where = goal.account?.let { id -> profile.accounts.firstOrNull { it.id == id }?.name }
    // Цель в сегодняшних деньгах (B-59): сумма вписана в ценах своего месяца, а к месяцу цели
    // та же вещь стоит дороже. Это нужная сумма, а не взнос: взносы и план от переключателя не меняются.
    val need = profile.goalNeed(goal)
    val pricesLine = goalPricesLine(goal.target, need, profile.goalPricesOn(goal), goal.until, profile.inflation)

    KitCard(
        modifier = Modifier.testTag("goals-card-" + goal.id.v),
        onClick = onOpen,
        talk = "Цель " + goal.name + ", открыть правку",
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            KitIconView(KitIcon.TARGET, Kit.Muted, 20.dp)
            Spacer(Modifier.width(8.dp))
            KitText(goal.name, color = Kit.Text, size = KitType.Title, weight = FontWeight.SemiBold)
        }
        if (hasTarget) {
            Text(
                "накоплено " + rubText(saved) + " из " + rubText(goal.target) + "\u00A0₽",
                Modifier
                    .fillMaxWidth()
                    .testTag("goals-card-" + goal.id.v + "-saved")
                    .semantics {
                        contentDescription = "Накоплено " + rubText(saved) + " рублей из нужного " +
                            rubText(goal.target)
                    },
                color = Kit.Text,
                fontSize = KitType.Emphasis.sp,
                fontWeight = FontWeight.SemiBold,
            )
            ProgressLine(
                part = saved.v,
                whole = goal.target.v,
                color = Kit.Accent,
                tag = "goals-card-" + goal.id.v + "-bar",
                description = "Полоса цели " + goal.name + ": " + permilleText(saved.v, goal.target.v),
            )
        } else {
            Text(
                NO_VALUE,
                Modifier
                    .fillMaxWidth()
                    .testTag("goals-card-" + goal.id.v + "-saved")
                    .semantics { contentDescription = "Цель без суммы" },
                color = Kit.Muted,
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
            )
            KitLabel("Сколько нужно, решаете вы: откройте цель и впишите сумму.")
        }
        if (pricesLine.isNotEmpty()) {
            Text(
                pricesLine,
                Modifier
                    .fillMaxWidth()
                    .testTag("goals-card-" + goal.id.v + "-prices")
                    .semantics { contentDescription = pricesLine },
                color = Kit.Muted,
                fontSize = KitType.Label.sp,
                lineHeight = 18.sp,
            )
        }
        Text(
            buildString {
                append("к " + monthTo(goal.until))
                append(if (where != null) " · со счёта " + where else " · без счёта")
            },
            Modifier
                .fillMaxWidth()
                .testTag("goals-card-" + goal.id.v + "-note")
                .semantics {
                    contentDescription = buildString {
                        append("Цель к " + monthTo(goal.until))
                        append(if (where != null) ", счёт " + where else ", без счёта")
                    }
                },
            color = Kit.Muted,
            fontSize = KitType.Label.sp,
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Дорога: блок долгов
// ---------------------------------------------------------------------------------------------

/**
 * Карточка группы кредитов (решение владельца 09.12, `B-403`): своё место в порядке, свой состав,
 * своя сумма в месяц и свой порядок внутри.
 *
 * Числа берутся из тех же строк долгов, что у графика: остаток на сегодня и досрочка этого месяца
 * по каждому кредиту. Своего расчёта у карточки нет, поэтому она не может разойтись с планом.
 * Нажатие открывает настройки группы: состав, сумму и порядок внутри.
 */
@Composable
private fun QueueBlock(
    queue: LoanQueue,
    viewYm: YearMonth,
    lines: List<DebtLine>,
    close: YearMonth?,
    prepayDay: Int,
    /** Досрочка каждого кредита за выбранный месяц: «в этом месяце» значит выбранный (`B-484`). */
    prepayMonth: Map<LoanId, Kop>,
    on: Date,
    schedule: List<FinanceLoanScheduleRow>,
    onContract: (LoanId) -> Unit,
    onOpen: () -> Unit,
) {
    // Раскрыт один договор за раз, как в общей карточке долгов: строка кредита открывает
    // договор с историей платежей (`B-473`).
    var openKey by remember { mutableStateOf<String?>(null) }
    val total = Kop(lines.sumOf { it.debt.v })
    val monthly = Kop(lines.sumOf { monthPrepayOf(it, prepayMonth).v })
    val note = queueStrategyWords(queue.strategy) + ", " + prepayDayText(prepayDay)
    KitCard(
        Modifier.testTag("goals-queue-" + queue.id),
        onClick = onOpen,
        talk = "Цель «" + queue.name + "»: состав и порядок кредитов",
    ) {
        BlockHead(queue.name, KitIcon.CARD_CREDIT, onOpen)
        KitLabel("Долг на " + dayMonth(on))
        Text(
            rubText(total) + " ₽",
            Modifier
                .fillMaxWidth()
                .testTag("goals-queue-total")
                .semantics { contentDescription = "Долгов в цели " + rubText(total) + " рублей" },
            color = Kit.Text,
            fontSize = 24.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            note,
            Modifier.fillMaxWidth().testTag("goals-queue-note"),
            color = Kit.Muted,
            fontSize = KitType.Label.sp,
            lineHeight = 18.sp,
        )
        lines.forEachIndexed { index, line ->
            val open = openKey == line.key
            MoneyRow(
                label = (index + 1).toString() + " · " + line.name,
                value = if (monthPrepayOf(line, prepayMonth).v > 0L) rubText(monthPrepayOf(line, prepayMonth)) + " ₽" else NO_VALUE,
                tag = "goals-queue-loan-" + line.key,
                caption = line.note,
                onClick = { openKey = if (open) null else line.key },
            )
            if (open) {
                DebtDetail(line, on, schedule, viewYm, onContract = onContract)
            }
        }
        MoneyRow(
            "Досрочно в " + monthIn(viewYm),
            value = if (monthly.v > 0L) rubText(monthly) + " ₽" else NO_VALUE,
            tag = "goals-queue-month-" + queue.id,
        )
        MoneyRow(
            "закроется",
            value = close?.let { monthTitle(it.m) + " " + it.y } ?: NO_VALUE,
            tag = "goals-queue-close-" + queue.id,
        )
        KitLabel("Нажмите на кредит, чтобы увидеть договор и историю платежей. Нажатие на карточку вне строк открывает состав и порядок цели.")
    }
}

/**
 * Блок «Погасить кредиты»: сумма долгов, полоса погашенного и строки «1 · кредит → месяц».
 *
 * Порядок строк это порядок закрытия: месяц берётся из графика движка, а при одном месяце решает очередь
 * досрочки (`prepayOrder`), поэтому номер совпадает с тем, кому досрочка достанется первой.
 * Блока нет, когда кредитов нет: пустой блок про долги только пугает.
 */
@Composable
private fun DebtsBlock(
    profile: Profile,
    lines: List<DebtLine>,
    lastClose: YearMonth?,
    on: Date,
    /** Месяц, за который карточка называет досрочку (слова владельца 12.12, `B-484`). */
    viewYm: YearMonth,
    /** Досрочка каждого кредита за [viewYm]: её считает график движка. */
    prepayMonth: Map<LoanId, Kop>,
    schedule: List<FinanceLoanScheduleRow>,
    onOpen: () -> Unit,
    onContract: (LoanId) -> Unit,
    /** Заголовок и подпись меняются, когда карточка показывает только кредиты вне групп (`B-403`). */
    title: String = "Погасить кредиты",
    noteOverride: String? = null,
) {
    // Раскрыт один договор за раз: дорога не превращается в портянку из всех кредитов сразу.
    var openKey by remember { mutableStateOf<String?>(null) }
    // Список кредитов свёрнут по умолчанию: первая строка очереди видна всегда, остальные по запросу.
    var listOpen by remember { mutableStateOf(false) }
    val total = Kop(lines.sumOf { it.debt.v })
    val start = Kop(lines.sumOf { it.from.v })
    val strategy = strategyOf(profile.strategy)
    val monthly = Kop(lines.sumOf { monthPrepayOf(it, prepayMonth).v })
    val gantt = remember(lines, schedule, on) { debtGantt(schedule, lines, on.ym) }

    // Вся карточка открывает досрочку, а не только заголовок (слова владельца 05.12). Строки
    // долгов внутри перехватывают нажатие сами: они раскрывают договор.
    KitCard(
        Modifier.testTag("goals-debts"),
        onClick = onOpen,
        talk = title + ", открыть досрочку и порядок долгов",
    ) {
        BlockHead(title, KitIcon.CARD_CREDIT, onOpen)
        KitLabel("Долг на " + dayMonth(on))
        Text(
            rubText(total) + "\u00A0₽",
            Modifier
                .fillMaxWidth()
                .testTag("goals-debts-total")
                .semantics { contentDescription = "Долгов всего " + rubText(total) + " рублей" },
            color = Kit.Text,
            fontSize = 24.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            noteOverride ?: debtsNoteWords(viewYm, monthly, profile.prepayDay, strategy.title, hasPrepay(profile)),
            Modifier
                .fillMaxWidth()
                .testTag("goals-debts-note")
                .semantics { contentDescription = strategy.title + ", " + strategy.hint },
            color = Kit.Muted,
            fontSize = KitType.Label.sp,
            lineHeight = 18.sp,
        )
        if (start.v > 0L) {
            // Одна полоса и подпись словами: вторая полоса без подписи была непонятна (слова 05.12).
            Text(
                "погашено " + rubText(Kop(start.v - total.v)) + " ₽ из " + rubText(start) +
                    " ₽ долга на начало плана, " + permilleText(start.v - total.v, start.v),
                Modifier.fillMaxWidth().testTag("goals-debts-bar-note"),
                color = Kit.Muted,
                fontSize = KitType.Label.sp,
                lineHeight = 18.sp,
            )
            ProgressLine(
                part = start.v - total.v,
                whole = start.v,
                color = Kit.Warn,
                tag = "goals-debts-bar",
                description = "Погашено " + permilleText(start.v - total.v, start.v) + " от долга на начало плана",
            )
        }
        // Слова владельца 05.12: «зачем эти две непонятные зеленые полосы». Полоса сэкономленных
        // процентов убрана: числа досрочки стоят строкой, вторая полоса без подписи не нужна.
        if (gantt != null) DebtGanttChart(gantt)
        // Две задачи разведены: очередь отвечает «кому и сколько», прогноз «когда закроется».
        KitLabel("Досрочное погашение в " + monthIn(viewYm))
        // Деньги очереди ниже минимума банка не списаны и ждут следующий месяц: это «перенесено» (`B-478`).
        val shownLoans = lines.mapNotNull { it.loan?.v }.toSet()
        val carriedMonth = schedule.firstOrNull { it.ym == viewYm }
            ?.queueLeft?.filterKeys { it in shownLoans }?.values?.sumOf { it.v }?.let { Kop(it) } ?: Kop(0)
        if (carriedMonth.v > 0L) {
            KitRow(
                "Перенесено на следующий месяц",
                Modifier.testTag("goals-prepay-carry"),
                value = rubText(carriedMonth) + "\u00A0₽",
            )
            KitLabel("Досрочка меньше своего минимума банка в этом месяце не платится: она ждёт следующего.")
        }
        val shown = if (listOpen) lines else lines.take(1)
        shown.forEachIndexed { index, line ->
            val open = openKey == line.key
            MoneyRow(
                label = (index + 1).toString() + " · " + line.name,
                value = if (monthPrepayOf(line, prepayMonth).v > 0L) rubText(monthPrepayOf(line, prepayMonth)) + " ₽" else NO_VALUE,
                tag = "goals-debt-" + line.key,
                caption = line.note,
                onClick = { openKey = if (open) null else line.key },
            )
            if (open) {
                DebtDetail(line, on, schedule, viewYm, onContract = onContract)
            }
        }
        if (lines.size > 1) {
            KitRow(
                if (listOpen) "Свернуть список" else "Все кредиты",
                expanded = listOpen,
                onClick = { listOpen = !listOpen },
            )
        }
        KitLabel("Прогноз закрытия: даты по графику, от ближней к дальней.")
        lines.filter { it.closeAt != null }.sortedBy { it.closeAt }.forEach { line ->
            MoneyRow(
                label = line.name,
                value = shortYm(line.closeAt!!),
                tag = "goals-close-" + line.key,
            )
        }
        lines.filter { it.closeAt == null }.forEach { line ->
            MoneyRow(
                label = line.name,
                value = "за горизонтом",
                tag = "goals-close-late-" + line.key,
            )
        }
        MoneyRow(
            label = "последнее закрытие",
            value = lastClose?.let { monthTitle(it.m) + " " + it.y } ?: NO_VALUE,
            tag = "goals-debts-last",
            caption = if (lastClose == null) "Один из долгов не закрывается в горизонте расчёта." else null,
        )
        KitLabel("Досрочка идёт по порядку стратегии, платёж закрытого долга переходит следующему.")
    }
}

/** Ширина колонки имён в Ганте: полосы начинаются на одной вертикали. */
private val GanttName = 104.dp

/**
 * Подпись года над дорогой Ганта: сам год, где она начинается и сколько ширины ей дали.
 * Ширина подписи не меньше измеренной ширины текста, иначе год печатается как «202» (B-72).
 */
internal class GanttYear(val year: Int, val x: Float, val width: Float)

/**
 * Места годов над дорогой Ганта.
 *
 * Год стоит над своим первым месяцем и печатается целиком: [labelWidth] это измеренная ширина
 * подписи, [gap] это просвет, ниже которого годы сливаются в одно число.
 * Год, у которого столбец уже подписи, остаётся целым: подпись сдвигается вправо, но не наезжает
 * на соседнюю. Последний год дороги виден всегда: по нему видно, где кончается расчёт.
 */
internal fun ganttYearLabels(
    first: YearMonth,
    months: Int,
    width: Float,
    labelWidth: Float,
    gap: Float,
): List<GanttYear> {
    val out = ArrayList<GanttYear>()
    var i = 0
    while (i < months) {
        val year = first.plusMonths(i).y
        var count = 0
        while (i + count < months && first.plusMonths(i + count).y == year) count++
        // Год стоит над своим первым месяцем; если столбец уже подписи, подпись сдвигается вправо,
        // но не наезжает на предыдущую. За правый край дороги подпись не выходит.
        val start = width * i / months
        val after = out.lastOrNull()?.let { it.x + it.width + gap } ?: 0f
        val x = maxOf(start, after).coerceAtMost(width - labelWidth)
        if (x >= after - 0.01f) out += GanttYear(year, x, labelWidth)
        i += count
    }
    // Последний год дороги виден всегда: по нему видно, где кончается расчёт. Если для него
    // не осталось места, уступают ближние годы, а не он.
    val lastYear = first.plusMonths(months - 1).y
    if (out.isEmpty() || out.last().year != lastYear) {
        val x = maxOf(0f, width - labelWidth)
        out.removeAll { it.x + it.width + gap > x + 0.01f }
        out += GanttYear(lastYear, x, labelWidth)
    }
    return out
}

/** Высота полосы: на ней видна и линия дороги, и сама полоса. */
private val GanttBar = 10.dp

/**
 * Гант по кредитам: годы над дорогой и полоса каждого долга до месяца закрытия.
 *
 * Имя стоит слева, потому что это не ось и не шкала, а список долгов: без него полосы не различить.
 * Номер тот же, что у строки в дороге, поэтому легенда не нужна. Черта это сегодняшний месяц.
 * Дорога кончается последним месяцем с долгом, а не горизонтом плана: пустые годы не рисуются.
 */
@Composable
private fun DebtGanttChart(gantt: DebtGantt) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val yearStyle = TextStyle(color = Kit.Muted, fontSize = KitType.Caption.sp)
    // Место под год считается по самой подписи: четыре цифры при обычном шрифте это 24 dp,
    // а при системном 2,0 вдвое больше. Строка годов растёт вместе с подписью.
    val sample = remember(density.fontScale) {
        measurer.measure(AnnotatedString("2026"), yearStyle, softWrap = false, maxLines = 1)
    }
    val labelWidth = sample.size.width.toFloat()
    val yearLine = with(density) { sample.size.height.toDp() }
    Column(
        Modifier
            .fillMaxWidth()
            .testTag("goals-debts-gantt")
            // Пояснение к рисунку с экрана убрано (B-72), но диктор его слышит:
            // без него полоса и черта остаются безымянными.
            .semantics {
                contentDescription = "Гант по кредитам: полоса идёт до месяца закрытия" +
                    if (gantt.today != null) ", черта это сегодня" else ""
            },
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.width(GanttName))
            Canvas(Modifier.weight(1f).height(yearLine)) {
                // Год печатается целиком: место под подпись это её собственная ширина,
                // а не ширина его месяцев (B-72). Дорога начинается от левого края карточки.
                ganttYearLabels(gantt.first, gantt.months, size.width, labelWidth, 4.dp.toPx())
                    .forEach { year ->
                        drawText(
                            measurer.measure(AnnotatedString(year.year.toString()), yearStyle, softWrap = false, maxLines = 1),
                            topLeft = Offset(year.x, 0f),
                        )
                    }
            }
        }
        gantt.bars.forEach { bar ->
            val from = gantt.first.plusMonths(bar.from)
            val to = gantt.first.plusMonths(bar.from + bar.months - 1)
            val description = bar.num.toString() + " · " + bar.name + ": с " + monthTitle(from.m) + " " + from.y +
                " по " + monthTitle(to.m) + " " + to.y
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    bar.num.toString() + " · " + bar.name,
                    Modifier.width(GanttName).padding(end = 6.dp),
                    color = Kit.Muted,
                    fontSize = KitType.Caption.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Canvas(
                    Modifier
                        .weight(1f)
                        .height(GanttBar)
                        .semantics { contentDescription = description },
                ) {
                    val w = size.width
                    // Дорога: тонкая линия на всю ширину, по ней видно, где кончается расчёт.
                    drawRect(Kit.Line, Offset(0f, size.height / 2f - 1f), Size(w, 2f))
                    val x0 = w * bar.from / gantt.months
                    val x1 = w * (bar.from + bar.months) / gantt.months
                    drawRoundRect(
                        Kit.Accent,
                        Offset(x0, 0f),
                        Size(x1 - x0, size.height),
                        CornerRadius(size.height / 2f),
                    )
                    gantt.today?.let { today ->
                        drawRect(Kit.Muted, Offset(w * today / gantt.months, 0f), Size(1.dp.toPx(), size.height))
                    }
                }
            }
        }
    }
}

/**
 * Договор долга (3.13): ставка, платёж, остаток на выбранную дату, месяц закрытия и вход в рефинансирование.
 *
 * Числа не считаются заново: остаток и месяц закрытия пришли из [DebtLine], ставка и платёж из условий.
 * Остаток подписан датой, потому что он взят на день, а не на конец месяца.
 * У карты вместо платежа стоит минимальный платёж этого месяца: он меняется от долга и ставки.
 * Ниже у кредита и у карты стоит история платежей: строки берутся из графика движка как есть.
 */
@Composable
private fun DebtDetail(
    line: DebtLine,
    on: Date,
    schedule: List<FinanceLoanScheduleRow>,
    viewYm: YearMonth,
    onContract: (LoanId) -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(Kit.SurfaceHigh, RoundedCornerShape(Kit.RadiusSmall))
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .testTag("goals-debt-detail-" + line.key),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        KitRow("ставка", value = rateText(line.rate))
        KitRow(
            if (line.loan != null) "Платёж в " + monthIn(viewYm) else "минимальный платёж",
            value = if (line.loan != null || line.payment.v > 0L) rubText(line.payment) + "\u00A0₽ за месяц" else "по условиям карты",
        )
        KitRow("остаток на " + dayMonth(on), value = rubText(line.debt) + "\u00A0₽")
        // Банк не принял часть суммы: деньги ждут этот кредит, а не уходят другому (`B-478`).
        val monthNow = schedule.firstOrNull { it.ym == viewYm && it.loanId == line.loan }
        if (monthNow != null) {
            KitRow("Долг на конец " + monthFrom(viewYm), value = rubText(monthNow.closing) + " ₽")
        }
        val waiting = monthNow?.queueLeft?.get(line.loan?.v) ?: Kop(0)
        if (waiting.v > 0L) {
            KitRow(
                "Перенесено",
                Modifier.testTag("goals-debt-carry-" + line.key),
                value = rubText(waiting) + "\u00A0₽",
            )
            KitLabel("Меньше своего минимума банк досрочку не принимает: эта сумма переносится на следующий месяц.")
        }
        KitRow(
            "закроется",
            value = line.closeAt?.let { monthTitle(it.m) + " " + it.y } ?: "не закрывается в горизонте",
        )
        val payments = line.loan?.let { id -> remember(schedule, id) { loanPayments(schedule, id) } }
        if (line.loan != null) {
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                KitButton("Открыть договор", Modifier.testTag("goals-debt-contract-" + line.key)) {
                    line.loan?.let(onContract)
                }
            }
        }
        // История стоит после договора и кнопки: сначала числа договора, потом всё, что будет.
        if (payments != null && payments.lines.isNotEmpty()) PaymentHistory(line.key, payments)
    }
}

/**
 * История платежей по кредиту: итоги и строка на месяц, первый месяц сверху.
 *
 * Суммы печатаются такие, какие их посчитало ядро: целый рубль без хвоста, копейка видна.
 * Это отчёт, и строки должны складываться в итог без подгонки (решение `B-32` о напечатанных частях).
 * Досрочка стоит отдельной суммой, поэтому «выплачено всего» больше платежа любой строки.
 */
@Composable
private fun PaymentHistory(key: String, payments: LoanPayments) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        KitTitle("История платежей")
        KitRow("выплачено всего", value = rubText(payments.pay) + "\u00A0₽")
        KitRow("из них проценты", value = rubText(payments.interest) + "\u00A0₽")
        if (payments.prepay.v > 0L) KitRow("из них досрочно", value = rubText(payments.prepay) + "\u00A0₽")
        if (!payments.closed) {
            KitLabel("Последняя строка долг не закрывает: в горизонте расчёта платежей не хватило.")
        }
        payments.lines.forEach { line ->
            MoneyRow(
                label = monthTitle(line.ym.m) + " " + line.ym.y,
                value = payLineMoney(null, line.payment),
                tag = "goals-pay-" + key + "-" + line.ym.y + "-" + line.ym.m,
                caption = payLineCaption(null, line.interest, line.prepay, line.balance),
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Дорога: подушка
// ---------------------------------------------------------------------------------------------

/**
 * Блок «Подушка на 3 месяца жизни»: сумма обязательных платежей и жизни, умноженная на три, сколько уже
 * лежит на накопительных счетах и с какого месяца есть из чего копить (месяц после закрытия долгов).
 *
 * Даты набора здесь нет: взнос подушки план не считает, его задают целью в «Данных». Поэтому блок стоит
 * после блоков с датой (решение 63) и говорит об этом словами, а не выдумывает месяц.
 */
@Composable
private fun CushionLine(
    cushion: Cushion,
    today: YearMonth,
    close: YearMonth?,
    left: Kop,
    onOpen: () -> Unit,
) {
    // Размер подушки считает движок по плану, но человек может его поправить: карточка открывает
    // лист с расчётом и полем своего минимума жизни (слова владельца 04.12).
    val count = cushion.months.size
    val title = "Подушка на " + count + " " + goalMonthsWord(count) + " жизни"
    KitCard(
        Modifier.testTag("goals-cushion"),
        onClick = onOpen,
        talk = title + ", открыть расчёт и поправить размер",
    ) {
        BlockHead(title, KitIcon.CASH, onOpen)
        if (cushion.need.v <= 0L) {
            KitLabel("Подушка сложится, когда в плане появятся платежи и жизнь.")
            return@KitCard
        }
        MoneyRow(
            label = "набрано",
            value = rubText(cushion.have) + " из " + rubText(cushion.need) + " ₽",
            tag = "goals-cushion-have",
            caption = if (cushion.hasSavings) null else "Накопительного счёта нет: подушку пока негде держать.",
        )
        ProgressLine(
            part = cushion.have.v,
            whole = cushion.need.v,
            color = Kit.Violet,
            tag = "goals-cushion-bar",
            description = "Полоса подушки: есть " + permilleText(cushion.have.v, cushion.need.v) + " от суммы",
        )
        Text(
            cushionRoadText(cushion, close, left),
            Modifier
                .fillMaxWidth()
                .testTag("goals-cushion-start")
                .semantics { contentDescription = cushionRoadText(cushion, close, left) },
            color = if (cushion.need.v <= cushion.have.v) Kit.Green else Kit.Muted,
            fontSize = KitType.Label.sp,
            lineHeight = 18.sp,
        )
        KitLabel("Размер считаю по плану. Нажмите, чтобы поправить свой минимум жизни.", Modifier.testTag("goals-cushion-edit"))
    }
}

/** «ноябрь 2026: 184 285 ₽ · декабрь 2026: 184 285 ₽ · январь 2027: 184 285 ₽»: из чего сложилась подушка. */
internal fun cushionMonthsLine(months: List<FinanceCushionMonth>): String =
    months.joinToString(" · ") { m ->
        // Пробел перед рублём неразрывный: иначе знак рубля уезжает на новую строку один.
        monthTitle(m.ym.m) + " " + m.ym.y + ": " + rubText(m.total) + "\u00A0₽"
    }

/**
 * Слова о подушке на дороге целей: статус и месяц закрытия берутся из дороги движка,
 * а не считаются здесь заново. Даты после кредитов задаёт порядок ступеней.
 */
private fun cushionRoadText(cushion: Cushion, close: YearMonth?, left: Kop): String {
    if (cushion.have.v >= cushion.need.v) {
        return "уже набрано: " + rubText(cushion.have) + " ₽ на накопительных счетах"
    }
    return if (close == null) {
        "нужно ещё " + rubText(left) + " ₽, месяц закрытия за горизонтом плана"
    } else {
        "нужно ещё " + rubText(left) + " ₽, закроется в " + monthIn(close)
    }
}

// Мелкие блоки
// ---------------------------------------------------------------------------------------------

/** Подпись раздела мелким шрифтом с разрядкой: «ПО ПОРЯДКУ ДАТ», «ЕЩЁ НЕ НАСТРОЕНО». */
@Composable
private fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(),
        modifier.padding(start = 4.dp, top = 4.dp),
        color = Kit.Faint,
        fontSize = KitType.Caption.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 1.sp,
    )
}

/** Крупное число блока: капитал, сумма долгов, сумма подушки. */
@Composable
internal fun BigMoney(value: String, tag: String, description: String, color: Color = Kit.Text) {
    Text(
        value,
        Modifier
            .fillMaxWidth()
            .testTag(tag)
            .semantics { contentDescription = description },
        color = color,
        fontSize = KitType.Number.sp,
        fontWeight = FontWeight.SemiBold,
    )
}

/**
 * Строка дороги: слева колонка даты в две строки, от неё вниз линия, справа блок.
 * Блок без даты стоит после блоков с датой и показывает прочерк.
 */
@Composable
private fun RoadRow(date: YearMonth?, tag: String, content: @Composable () -> Unit) {
    // Ширина колонки растёт вместе с системным шрифтом: при 2,0 «сен 2030» в 56 dp не влезает.
    val scale = androidx.compose.ui.platform.LocalDensity.current.fontScale
    val dateWidth = (56f + (scale - 1f).coerceIn(0f, 1f) * 24f).dp
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).testTag(tag)) {
        Column(Modifier.width(dateWidth).padding(top = 16.dp)) {
            if (date == null) {
                Text(
                    NO_VALUE,
                    Modifier.semantics { contentDescription = "Без даты" },
                    color = Kit.Muted,
                    fontSize = KitType.Label.sp,
                    maxLines = 1,
                )
            } else {
                Text(monthShort(date.m), color = Kit.Muted, fontSize = KitType.Label.sp, maxLines = 1)
                Text(date.y.toString(), color = Kit.Muted, fontSize = KitType.Label.sp, maxLines = 1)
            }
        }
        Box(Modifier.width(2.dp).fillMaxHeight().background(Kit.Line))
        Box(Modifier.weight(1f).padding(start = 10.dp)) { content() }
    }
}

/** Полоса заполнения: шесть точек высотой, как в макете. Показывает долю, а не деньги. */
@Composable
private fun ProgressLine(part: Long, whole: Long, color: Color, tag: String, description: String) {
    val share = permille(part, whole)
    Box(
        Modifier
            .fillMaxWidth()
            .height(6.dp)
            .background(Kit.Line, RoundedCornerShape(3.dp))
            .testTag(tag)
            .semantics { contentDescription = description },
    ) {
        if (share > 0) {
            Box(
                Modifier
                    .fillMaxWidth(share / 1000f)
                    .fillMaxHeight()
                    .background(color, RoundedCornerShape(3.dp)),
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Числа: считает снимок, экран только складывает готовое
// ---------------------------------------------------------------------------------------------

/** Год-месяц через [n] месяцев: арифметика без старого пакета долгов. */
private fun YearMonth.plusMonths(n: Int): YearMonth {
    val z = y * 12 + (m - 1) + n
    return YearMonth(z / 12, z % 12 + 1)
}

/** Сколько месяцев от [from] до [to]. */
private fun monthsBetween(from: YearMonth, to: YearMonth): Int =
    (to.y - from.y) * 12 + (to.m - from.m)

/** Один долг в дороге: имя, остаток сейчас, остаток на начало плана, месяц закрытия и место в очереди. */
internal data class DebtLine(
    val key: String,
    val name: String,
    val debt: Kop,
    val from: Kop,
    val closeAt: YearMonth?,
    val rank: Int,
    val note: String,
    /** Ставка из условий: показывается в договоре и в подписи строки. */
    val rate: Bp = Bp(0),
    /** Платёж по графику кредита. */
    val payment: Kop = Kop(0),
    /** Кредит, у которого есть рефинансирование. */
    val loan: LoanId? = null,
    /** Сколько досрочки график отдаёт этому кредиту в текущем месяце. Ноль значит не досталось. */
    val monthly: Kop = Kop(0),
)

/**
 * Порядок кредитов внутри группы (решение владельца 09.12, `B-403`): та же стратегия, что у
 * чистой дороги целей. null и незнакомое значение значат порядок состава.
 */
internal fun queueOrder(queue: LoanQueue, loans: List<Loan>): List<LoanId> {
    val own = loans.filter { it.id in queue.loans }
    return when (queue.strategy) {
        "rate" -> own.sortedByDescending { it.rateBp.v }.map { it.id }
        "small" -> own.sortedBy { it.balance.v }.map { it.id }
        "free" -> own.sortedBy { l ->
            val p = l.payment.v
            if (p > 0L) l.balance.v * 1000L / p else Long.MAX_VALUE
        }.map { it.id }
        else -> queue.loans.filter { id -> own.any { it.id == id } }
    }
}

/** Место каждого кредита в очереди досрочки по стратегии профиля и остаткам снимка. */
private fun debtRanks(profile: Profile?, loans: List<FinanceLoanSummary>): Map<LoanId, Int> {
    val ids = loans.map { it.id }
    val order = when (profile?.strategy ?: "custom") {
        "rate" -> loans.sortedByDescending { it.rateBp }.map { it.id }
        "small" -> loans.sortedBy { it.balanceOn.v }.map { it.id }
        "free" -> loans.sortedBy { l ->
            val p = l.payment.v
            if (p > 0L) l.balanceOn.v * 1000L / p else Long.MAX_VALUE
        }.map { it.id }
        else -> {
            val named = profile?.prepayOrder.orEmpty().map { it }.filter { it in ids }.distinct()
            named + ids.filter { it !in named }
        }
    }
    return order.withIndex().associate { it.value to it.index }
}

/** Остаток тела кредита на день [on]: до платежа месяца остаток прошлого месяца, после платежа новый. */


/**
 * Долги профиля на выбранную дату [on]: только кредиты из снимка. Кредитная карта
 * не ступень порядка: её минимальный платёж стоит в обязательствах месяца, а долг виден в «Данных»
 * и в строке кредитного лимита на «Деньгах» (решение владельца 07.12).
 *
 * Остаток берётся на саму дату, а не на конец месяца: 5-го числа после платежа 12-го долг ещё
 * старый, 20-го уже новый. Строки идут по очереди досрочки: задачи «кому деньги» и «когда закроется»
 * разведены, дата живёт в отдельном прогнозе.
 */
internal fun debtLines(snapshot: FinanceSnapshot, profile: Profile?, on: Date): List<DebtLine> {
    if (snapshot.blocked) return emptyList()
    val now = on.ym
    val rank = debtRanks(profile, snapshot.loans)
    val rowsByLoan = snapshot.loanSchedule.groupBy { it.loanId }
    val loans = snapshot.loans.map { summary ->
        val rows = rowsByLoan[summary.id].orEmpty().sortedBy { it.ym }
        val payment = snapshot.months.firstOrNull { it.ym == on.ym }?.journal?.loans
            ?.firstOrNull { it.id == summary.id }?.payment ?: Kop(0)
        DebtLine(
            key = "loan-" + summary.id.v,
            name = summary.name,
            debt = snapshot.loanBalanceAt(summary.id, on) ?: summary.balanceOn,
            from = if (rows.isEmpty()) summary.totals.opening else rows.first().opening,
            closeAt = summary.closedOn,
            rank = rank[summary.id] ?: snapshot.loans.size,
            note = rateText(Bp(summary.rateBp)) + " · платёж " + rubText(payment) + "\u00A0₽",
            rate = Bp(summary.rateBp),
            payment = payment,
            loan = summary.id,
            monthly = prepayOf(snapshot, now, summary.id),
        )
    }

    // Кредитная карта в порядок долгов не входит: это возобновляемый лимит, а не кредит с датой
    // закрытия. Её минимальный платёж уже стоит в обязательствах месяца, а долг виден в «Данных»
    // и в строке кредитного лимита на «Деньгах» (решение владельца 07.12).
    return loans
        .filter { it.debt.v > 0L || (it.from.v > 0L && it.closeAt != null && it.closeAt >= now) }
        .sortedBy { it.rank }
}

/** Остаток на сегодня не меняется при перелистывании. Оба платежа относятся к выбранному месяцу. */
internal fun debtPaymentsFor(lines: List<DebtLine>, snapshot: FinanceSnapshot, ym: YearMonth): List<DebtLine> {
    val month = snapshot.months.firstOrNull { it.ym == ym } ?: return lines
    val payments = month.journal.loans.associateBy { it.id }
    return lines.map { line ->
        val id = line.loan ?: return@map line
        val row = payments[id]
        val payment = row?.payment ?: Kop(0)
        val note = when {
            line.closeAt != null && line.closeAt < ym -> "Кредит уже погашен по плану"
            payment.v == 0L -> "В " + monthIn(ym) + " нет платежа по графику"
            else -> "Платёж в " + monthIn(ym) + " · " + rubText(payment) + " ₽"
        }
        line.copy(payment = payment, monthly = row?.early ?: Kop(0), note = note)
    }
}

/** Досрочка кредита [id] за месяц [ym] из графика снимка: второго расчёта нет. */
internal fun prepayOf(snapshot: FinanceSnapshot, ym: YearMonth, id: LoanId?): Kop =
    if (id == null) Kop(0)
    else snapshot.months.firstOrNull { it.ym == ym }?.journal?.loans?.firstOrNull { it.id == id }?.early ?: Kop(0)

/** Досрочка каждого кредита за месяц [ym]: числа из графика снимка, второго расчёта нет. */
internal fun prepayByLoan(snapshot: FinanceSnapshot, ym: YearMonth): Map<LoanId, Kop> =
    snapshot.loans.associate { it.id to prepayOf(snapshot, ym, it.id) }

/** Сколько кредит получает за выбранный месяц: без своего числа строка не остаётся. */
private fun monthPrepayOf(line: DebtLine, prepayMonth: Map<LoanId, Kop>): Kop =
    line.loan?.let { prepayMonth[it] } ?: line.monthly

/**
 * Подпись блока долгов: сколько на цели за выбранный месяц.
 *
 * Слова владельца 12.12 (`B-484`): «Строку на цели показывать только на рассматриваемый месяц
 * (зачем в таблице декабря писать про сумму на цели февраля?)». Поэтому «в месяц» из подписи ушло,
 * вместо него назван месяц, и в декабре стоит 0 ₽, а сумма февраля в декабре не пишется.
 */
internal fun debtsNoteWords(
    month: YearMonth,
    monthly: Kop,
    prepayDay: Int,
    strategy: String,
    hasPrepay: Boolean,
): String = when {
    monthly.v > 0L -> "на цели в " + monthIn(month) + " " + rubText(monthly) + "\u00A0₽, досрочка по порядку, " +
        prepayDayText(prepayDay) + " · " + strategy
    // Режим остатка месяца (FIN-REMAINDER): суммы в месяц нет, но досрочка есть.
    hasPrepay -> "на цели в " + monthIn(month) + " 0\u00A0₽ · " + strategy
    else -> "досрочки нет, платежи по графику · " + strategy
}

// ---------------------------------------------------------------------------------------------
// История платежей и Гант по кредитам
// ---------------------------------------------------------------------------------------------

/** Одна строка истории платежей: месяц, платёж по графику, проценты в нём, досрочка и остаток на конец. */
internal data class PayLine(
    val ym: YearMonth,
    val payment: Kop,
    val interest: Kop,
    val prepay: Kop,
    val balance: Kop,
)

/**
 * История платежей по кредиту и её итоги. [pay] это платежи вместе с досрочкой, поэтому выплаченное
 * сходится с долгом: [pay] = остаток на начало + [interest]. Экран эти числа не пересчитывает.
 */
internal data class LoanPayments(
    val lines: List<PayLine>,
    val pay: Kop,
    val interest: Kop,
    val prepay: Kop,
) {
    /** Последняя строка закрыла долг. У кредита, который не закрывается в горизонте, это false. */
    val closed: Boolean get() = lines.lastOrNull()?.balance?.v == 0L
}

/**
 * История платежей по кредиту [id] из графика снимка. Месяцы без платежа, процентов, досрочки и остатка
 * в историю не попадают: это месяцы до открытия кредита и после его закрытия.
 */
internal fun loanPayments(schedule: List<FinanceLoanScheduleRow>, id: LoanId): LoanPayments {
    val lines = schedule.filter { it.loanId == id }.sortedBy { it.ym }.mapNotNull { row ->
        if (row.payment.v == 0L && row.interest.v == 0L && row.prepaid.v == 0L && row.closing.v == 0L) {
            return@mapNotNull null
        }
        PayLine(row.ym, row.payment, row.interest, row.prepaid, row.closing)
    }
    return LoanPayments(
        lines = lines,
        pay = Kop(lines.sumOf { it.payment.v } + lines.sumOf { it.prepay.v }),
        interest = Kop(lines.sumOf { it.interest.v }),
        prepay = Kop(lines.sumOf { it.prepay.v }),
    )
}

/** Полоса Ганта одного долга: номер строки в дороге, имя, с какого месяца и сколько месяцев. */
internal data class DebtBar(val num: Int, val key: String, val name: String, val from: Int, val months: Int)

/**
 * Гант по кредитам: начало дороги, её длина в месяцах, место сегодняшнего месяца и полосы долгов.
 * [today] это номер месяца от начала дороги; null значит «сегодня вне дороги», и черты нет.
 */
internal data class DebtGantt(val first: YearMonth, val months: Int, val today: Int?, val bars: List<DebtBar>)

/**
 * Гант по [lines] на графике [schedule]: полоса каждого кредита от первого месяца с долгом до последнего
 * такого месяца. Карты полосы не получают: у них нет графика кредита, и выдумывать его для картинки нельзя.
 * Номер полосы это номер строки в дороге, поэтому карта между кредитами чужой номер не съедает.
 * null значит «рисовать нечего»: кредитов в горизонте нет.
 */
internal fun debtGantt(schedule: List<FinanceLoanScheduleRow>, lines: List<DebtLine>, today: YearMonth): DebtGantt? {
    val monthsList = schedule.map { it.ym }.distinct().sorted()
    val first = monthsList.firstOrNull() ?: return null
    val byLoan = schedule.groupBy { it.loanId }
    val bars = ArrayList<DebtBar>()
    lines.forEachIndexed { index, line ->
        val id = line.loan ?: return@forEachIndexed
        val rows = byLoan[id].orEmpty()
        val alive = monthsList.withIndex().filter { (_, ym) ->
            rows.any { it.ym == ym && (it.closing.v > 0L || it.payment.v > 0L || it.prepaid.v > 0L) }
        }
        val from = alive.firstOrNull()?.index ?: return@forEachIndexed
        val months = alive.last().index - from + 1
        bars += DebtBar(num = index + 1, key = line.key, name = line.name, from = from, months = months)
    }
    if (bars.isEmpty()) return null
    val months = bars.maxOf { it.from + it.months }
    val offset = monthsBetween(first, today)
    return DebtGantt(first, months, if (offset in 0 until months) offset else null, bars)
}

/**
 * Месяц последнего закрытия. null значит «не знаем»: либо долгов нет, либо один из них не закрывается
 * в горизонте расчёта, и тогда честнее прочерк, чем дата соседа.
 */
private fun closureOf(lines: List<DebtLine>): YearMonth? {
    if (lines.isEmpty() || lines.any { it.closeAt == null }) return null
    return lines.mapNotNull { it.closeAt }.maxOrNull()
}

/** Подушка на три месяца жизни: сколько нужно и сколько есть на накопительных счетах. */
private data class Cushion(
    val months: List<FinanceCushionMonth>,
    val need: Kop,
    val have: Kop,
    val hasSavings: Boolean,
) {
    /** Сколько ещё нужно собрать: нужда минус отложенное, не ниже нуля. */
    val left: Kop get() = Kop((need.v - minOf(have.v, need.v)).coerceAtLeast(0L))
}

/**
 * Подушка по п. 11.7 и решению владельца 29.11 (`B-152`): месяцы, обязательные платежи и жизнь
 * приходят из [FinanceSnapshot.cushion], своего умножения на экране нет. «Есть» это свои деньги
 * на счетах с галочкой накоплений из того же снимка.
 */
private fun cushionOf(snapshot: FinanceSnapshot, profile: Profile): Cushion {
    val cushion = snapshot.cushion
    val savings = profile.accounts.filter { it.savings }
    val have = financeSavingsSaved(profile, snapshot.accounts)
    return Cushion(
        months = cushion?.months.orEmpty(),
        need = cushion?.need ?: Kop(0),
        have = have,
        hasSavings = savings.isNotEmpty(),
    )
}

/** Блок дороги: цель профиля, погашение кредитов или подушка. Сортируется по дате закрытия. */
internal sealed interface RoadItem {
    val date: YearMonth?

    data class GoalBlock(val goal: Goal, override val date: YearMonth?) : RoadItem

    /** Цель досрочного погашения (схема 59, `B-555`). */
    data class Queue(val queue: LoanQueue, override val date: YearMonth?) : RoadItem

    /** Погашение долга кредитной карты: сумма на цели идёт на карту до нуля долга. */
    data class CardDebt(val account: Account, override val date: YearMonth?) : RoadItem

    /** Подушка без даты закрытия: на ленте она стоит после блоков с датой. */
    data object Cushion : RoadItem {
        override val date: YearMonth? get() = null
    }

    /** Накопления без даты: это сумма по счетам, а не цель со сроком. */
    data object Savings : RoadItem {
        override val date: YearMonth? get() = null
    }
}

/** Карточка цели погашения долга кредитной карты: текущий долг из снимка и прогноз закрытия. */
@Composable
private fun CardDebtBlock(account: Account, snapshot: FinanceSnapshot, step: FinanceGoalStepResult?) {
    val debt = snapshot.cards.firstOrNull { it.id == account.id }?.debt ?: account.debt
    val month = step?.closedAt
    KitCard(Modifier.fillMaxWidth().testTag("goals-card-debt-" + account.id.v)) {
        BlockHead("Погашение долга: " + account.name, KitIcon.CARD_CREDIT)
        KitRow("долг сейчас", value = rubText(debt) + "\u00A0₽")
        if (month != null) KitLabel("По текущему плану закроется в " + monthGen(month) + ".")
        KitLabel("Минимальный платёж учитывается отдельно. Доплату из бюджета целей смотрите в столбце «Цели» на экране «План». После сверки долг пересчитывается.")
    }
}

/**
 * Раскладка ленты достижения целей (схема 59): только активные цели из `goalOrder` в их порядке.
 *
 * Подушка и накопления встают в ленту, только если названы в порядке. Кредиты вне целей
 * досрочного погашения карточкой в ленте не показываются: они в «Не в ленте» на экране.
 */
internal fun roadItems(
    profile: Profile,
    debts: List<DebtLine>,
    /** В профиле есть своя цель «Подушка»: системную подушку не дублируем (слова владельца 05.12). */
    cushionGoal: Boolean = false,
): List<RoadItem> {
    val out = ArrayList<RoadItem>()
    for (key in profile.goalOrderOn()) {
        when {
            key.startsWith("queue:") -> {
                val queue = profile.loanQueues.firstOrNull { "queue:" + it.id == key } ?: continue
                val lines = debts.filter { it.loan in queue.loans }
                out += RoadItem.Queue(queue, closureOf(lines))
            }

            key == "cushion" -> if (!cushionGoal) out += RoadItem.Cushion

            key == "savings" -> out += RoadItem.Savings

            key.startsWith("card:") -> {
                val id = key.removePrefix("card:")
                profile.accounts.firstOrNull {
                    it.id.v == id && it.kind == Account.Kind.CREDIT_CARD
                }?.let { out += RoadItem.CardDebt(it, null) }
            }

            key.startsWith("goal:") -> {
                val id = key.removePrefix("goal:")
                profile.goals.firstOrNull { it.id.v == id }?.let { out += RoadItem.GoalBlock(it, it.until) }
            }
        }
    }
    return out
}

/**
 * Заголовок блока «Целей». Галочки здесь нет: слова владельца 04.12 требуют держать её внутри
 * настроек карточки. Заголовок сам открывает настройки, поэтому отдельная кнопка не нужна.
 */
@Composable
internal fun BlockHead(
    title: String,
    icon: KitIcon,
    onClick: (() -> Unit)? = null,
) {
    Row(
        Modifier.fillMaxWidth().then(
            if (onClick == null) Modifier
            else Modifier.accessibleClick(onClick, "Открыть «" + title + "»"),
        ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Значок блока (решение владельца 03.12, `B-285`): кредиты, подушка, цели и накопления
        // различаются на глаз, как в выбранном макете.
        KitIconView(icon, Kit.Muted, 20.dp)
        Spacer(Modifier.width(8.dp))
        Text(
            title,
            Modifier.weight(1f),
            color = Kit.Text,
            fontSize = KitType.Big.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}


/**
 * Накопления блоком: сумма по счетам с галочкой «Накопления» из того же капитала месяца,
 * что и график. Прогноз берётся у дороги движка: в режиме суммы дата закрытия, в режиме даты
 * сумма к сроку (`step.atDate`). Своего расчёта нет.
 */
@Composable
internal fun SavingsCard(
    profile: Profile,
    capital: List<FinanceCapitalMonth>,
    nowYm: YearMonth,
    step: FinanceGoalStepResult?,
    onOpen: () -> Unit,
) {
    val point = capital.firstOrNull { it.ym == nowYm }
    val total = point?.savings ?: Kop(0)
    val target = profile.savingsTarget?.takeIf { it.v > 0L }
    val until = profile.savingsUntil
    val risks = remember(profile) {
        profile.portfolios.mapNotNull { p -> com.wolfpaw.consigliere.core.invest.lossChance(p, profile.tools) }
    }
    val riskAmount = Kop(risks.sumOf { it.amount.v })
    val riskBp = risks.maxOfOrNull { it.chance.v } ?: 0
    KitCard(
        Modifier.testTag("goals-savings"),
        onClick = onOpen,
        talk = "Накопления: счета и вложения, открыть",
    ) {
        BlockHead(GoalSection.SAVINGS.title, KitIcon.BANK, onOpen)
        KitRow("Всего накоплений", value = rubText(total) + "\u00A0₽")
        when {
            profile.savingsMode == SavingsMode.SUM && target != null -> {
                KitRow("Цель", value = rubText(target) + "\u00A0₽")
                val left = step?.left ?: Kop((target.v - total.v).coerceAtLeast(0L))
                if (left.v > 0L) {
                    val close = step?.closedAt
                    KitLabel(
                        "Осталось " + rubText(left) + " ₽." + if (close != null) {
                            " По порядку ленты цель закроется в " + monthGen(close) + "."
                        } else {
                            " По порядку ленты в горизонте плана не наберётся."
                        },
                    )
                } else {
                    KitLabel("Цель набрана.")
                }
            }
            profile.savingsMode == SavingsMode.DATE && until != null -> {
                KitRow(
                    "К " + monthGen(until),
                    value = step?.atDate?.let { rubText(it) + "\u00A0₽" } ?: "нет данных",
                )
                KitLabel("Столько накопится по порядку ленты к сроку.")
            }
            else -> KitLabel("Цели пока нет: откройте лист и выберите «знаю сумму» или «знаю дату».")
        }
        if (riskAmount.v > 0L) {
            KitLabel(
                "Риск полной потери: до " +
                    com.wolfpaw.consigliere.ui.screens.money.bpText(
                        com.wolfpaw.consigliere.core.model.Bp(riskBp),
                    ) + "%, это " + rubText(riskAmount) + " ₽. Это ваша оценка, а не гарантия.",
            )
        }
        KitLabel("Счета с галочкой и вложения. Жизнь их не трогает: открываются одним листом.")
    }
}

/**
 * Сколько уже отложено на цель. Это факт из профиля, а не производная от взноса и срока:
 * человек сам говорит, сколько у него есть, и приложение это не пересчитывает.
 */
/** «Уже есть» считается одинаково с листом цели: сумма на день заведения плюс журнал взносов (B-53). */
private fun savedOf(goal: Goal, today: YearMonth): Kop = goal.savedTotal()

/** Доля в тысячных: экран показывает только её, деньги остаются целыми копейками. */
private fun permille(part: Long, whole: Long): Int {
    if (whole <= 0L) return 0
    return ((part.coerceIn(0L, whole) * 1000L) / whole).toInt()
}

/** «53%» без дробей и с округлением: 53,3% это 53, а 3,9% это 4, как в макете. */
private fun permilleText(part: Long, whole: Long): String {
    val share = permille(part, whole)
    return ((share + 5) / 10).toString() + "%"
}

// ---------------------------------------------------------------------------------------------
// Слова
// ---------------------------------------------------------------------------------------------

/** «22.11»: подпись дня в строке договора. Год рядом не нужен: он есть в колонке дат дороги. */
private fun dayMonth(d: Date): String = d.d.toString().padStart(2, '0') + "." + d.m.toString().padStart(2, '0')

/** «июн 27»: столбец даты узкий, год двумя цифрами. */
private fun shortYm(ym: YearMonth): String = monthShort(ym.m) + " " + (ym.y % 100).toString().padStart(2, '0')

/** Три буквы месяца: «июн». */
private fun monthShort(m: Int): String = Months.short(m)

/** «мая 2027»: подпись капитала и месяц цен цели. */
internal fun monthGen(ym: YearMonth): String = monthName(ym.m) + " " + ym.y

/** «к июню 2027»: дата цели. */
internal fun monthTo(ym: YearMonth): String = listOf(
    "январю", "февралю", "марту", "апрелю", "маю", "июню",
    "июлю", "августу", "сентябрю", "октябрю", "ноябрю", "декабрю",
)[(ym.m - 1).coerceIn(0, 11)] + " " + ym.y

/** «в ноябре 2027»: когда начнём копить подушку и на какой месяц считаются её расходы. */
internal fun monthIn(ym: YearMonth): String = Months.prepositional(ym.m) + " " + ym.y

/** Месяц после «с»: родительный падеж. «Копить можно с мая 2027», а не «с мае» (`B-150`). */
internal fun monthFrom(ym: YearMonth): String = Months.genitive(ym.m) + " " + ym.y

/** Стратегия погашения: ключ профиля, название и подпись из макета 3.14. */
internal enum class Strategy(val key: String, val title: String, val hint: String) {
    RATE("rate", "сначала дорогие", "досрочка идёт в кредит с самой высокой ставкой"),
    SMALL("small", "сначала маленькие", "закрываем самый маленький долг - быстрая победа"),
    FREE("free", "быстрее освободить платёж", "сначала тот, что быстрее снимет ежемесячный платёж"),
    CUSTOM("custom", "свой порядок", "вы сами расставляете кредиты"),
}

/** Стратегия профиля по ключу; неизвестный ключ это «свой порядок», как в ядре. */
private fun strategyOf(key: String): Strategy =
    Strategy.entries.firstOrNull { it.key == key } ?: Strategy.CUSTOM

/** Прочерк на месте числа: тире в интерфейсе не используется. */
private const val NO_VALUE = "-"

/** По этому началу имени узнаётся цель на подушку, её ведёт лист целей. */
private const val CUSHION_NAME = "Подушка"
