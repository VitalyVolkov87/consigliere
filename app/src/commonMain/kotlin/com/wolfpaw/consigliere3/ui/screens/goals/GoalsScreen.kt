package com.wolfpaw.consigliere3.ui.screens.goals

import com.wolfpaw.consigliere3.ui.kit.FontStep
import com.wolfpaw.consigliere3.core.model.GoalBlock as GoalSection
import com.wolfpaw.consigliere3.core.model.goalBlocksOn
import com.wolfpaw.consigliere3.ui.kit.KitType
import com.wolfpaw.consigliere3.ui.kit.fontStepOf
import com.wolfpaw.consigliere3.ui.kit.accessibleClick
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
import com.wolfpaw.consigliere3.core.Date
import com.wolfpaw.consigliere3.core.Kop
import com.wolfpaw.consigliere3.core.YearMonth
import com.wolfpaw.consigliere3.core.debt.CardMoney
import com.wolfpaw.consigliere3.core.debt.CardRow
import com.wolfpaw.consigliere3.core.debt.DebtRef
import com.wolfpaw.consigliere3.core.debt.LoanMonth
import com.wolfpaw.consigliere3.core.debt.PauseKind
import com.wolfpaw.consigliere3.core.debt.PrepayCompare
import com.wolfpaw.consigliere3.core.debt.PrepayPlan
import com.wolfpaw.consigliere3.core.debt.PrepayStrategy
import com.wolfpaw.consigliere3.core.debt.loanEndMonth
import com.wolfpaw.consigliere3.core.debt.monthlyPaymentAt
import com.wolfpaw.consigliere3.core.debt.monthsBetween
import com.wolfpaw.consigliere3.core.debt.plusMonths
import com.wolfpaw.consigliere3.core.debt.prepayOrder
import com.wolfpaw.consigliere3.core.engine.CapitalMonth
import com.wolfpaw.consigliere3.core.engine.CUSHION_MONTHS
import com.wolfpaw.consigliere3.core.engine.CushionMonth
import com.wolfpaw.consigliere3.core.engine.Engine
import com.wolfpaw.consigliere3.core.engine.MonthBudget
import com.wolfpaw.consigliere3.core.model.Account
import com.wolfpaw.consigliere3.core.model.AccountId
import com.wolfpaw.consigliere3.core.model.Bp
import com.wolfpaw.consigliere3.core.model.Goal
import com.wolfpaw.consigliere3.core.model.LoanId
import com.wolfpaw.consigliere3.core.model.Profile
import com.wolfpaw.consigliere3.core.model.RemainderPolicy
import com.wolfpaw.consigliere3.ui.AppState
import com.wolfpaw.consigliere3.ui.kit.Kit
import com.wolfpaw.consigliere3.ui.kit.KitButton
import com.wolfpaw.consigliere3.ui.kit.KitCard
import com.wolfpaw.consigliere3.ui.kit.KitCheck
import com.wolfpaw.consigliere3.ui.kit.KitIcon
import com.wolfpaw.consigliere3.ui.kit.KitIconView
import com.wolfpaw.consigliere3.ui.kit.KitLabel
import com.wolfpaw.consigliere3.ui.kit.KitRow
import com.wolfpaw.consigliere3.ui.kit.KitText
import com.wolfpaw.consigliere3.ui.kit.KitTitle
import com.wolfpaw.consigliere3.ui.kit.Months
import com.wolfpaw.consigliere3.ui.kit.rateText
import com.wolfpaw.consigliere3.ui.kit.rubRoundText
import com.wolfpaw.consigliere3.ui.kit.rubText
import com.wolfpaw.consigliere3.ui.screens.data.GoalsSheet
import com.wolfpaw.consigliere3.ui.screens.data.InvestSheet
import com.wolfpaw.consigliere3.ui.screens.data.LoansSheet
import com.wolfpaw.consigliere3.ui.screens.money.MoneyRow
import com.wolfpaw.consigliere3.ui.screens.money.monthName
import com.wolfpaw.consigliere3.ui.screens.money.monthTitle
import com.wolfpaw.consigliere3.ui.screens.data.payLineCaption
import com.wolfpaw.consigliere3.ui.screens.data.prepayDayText
import com.wolfpaw.consigliere3.ui.screens.data.payLineMoney

/**
 * Цели: дорога 3.12. Сверху капитал, то есть все деньги минус долги, дальше блоки по порядку дат:
 * цели профиля, погашение кредитов и подушка. Внизу стратегия погашения и то, что ещё не настроено.
 *
 * Второго расчёта на экране нет (требование 43): деньги месяца и остатки кредитов приходят из [Engine],
 * месяцы закрытия долгов считает график, место в очереди досрочки: `prepayOrder`. Экран складывает
 * готовые числа в подписи. Если данных не хватает, на месте числа стоит прочерк и слова, чего не хватает.
 *
 * Правка живёт в одном месте: нажатие на цель открывает [GoalsSheet] из раздела «Данные», там же взнос,
 * срок и счёт. Вложения теперь живут в «Данных»: пункт «Вложения» стоит здесь только пока их нет,
 * и ведёт словами туда же, а не в пустой экран.
 */
@Composable
fun GoalsScreen(state: AppState) {
    var prepay by remember { mutableStateOf(false) }
    if (prepay) {
        com.wolfpaw.consigliere3.ui.screens.goals.PrepaySheet(state) { prepay = false }
        return
    }
    // Договор кредита открывается из дороги (3.13) и ведёт в рефинансирование с уже выбранным кредитом.
    var refinance by remember { mutableStateOf<LoanId?>(null) }
    if (refinance != null) {
        RefinanceSheet(state, refinance) { refinance = null }
        return
    }
    val engine = state.engine
    val profile = state.profile
    val plan = engine?.plan.orEmpty()
    if (engine == null || profile == null || plan.isEmpty()) {
        GoalsEmpty(state)
        return
    }

    // «Сейчас» внутри плана: за концом горизонта смотреть нечего, но и пустым экран не становится.
    val nowYm = plan.lastOrNull { it.ym <= state.asOf.ym }?.ym ?: plan.first().ym
    val today = state.asOf.ym
    val capital = remember(engine) { engine.capital }
    // Остаток долга берётся на сегодня, а не на конец месяца: 5-го числа он еще старый, 20-го уже новый.
    val debts = remember(engine, state.asOf) { debtLines(engine, state.asOf) }
    // Сравнение досрочки (B-50) считает движок один раз на профиль: без кредитов сравнивать нечего.
    val compare = remember(engine) { if (profile.loans.isEmpty()) null else engine.prepayCompare }
    val month = plan.firstOrNull { it.ym == nowYm }
    val lastClose = remember(debts) { closureOf(debts) }
    val cushion = remember(engine, debts, lastClose) { cushionOf(engine, profile, debts, lastClose, nowYm) }
    val cushionGoal = remember(profile.goals) { profile.goals.any { it.name.startsWith(CUSHION_NAME, ignoreCase = true) } }
    // Включённые блоки «Целей» (решение владельца 02.12, `B-261`): null значит все, как было.
    val blocks = profile.goalBlocksOn()
    val road = remember(profile.goals, debts, lastClose, blocks) {
        roadItems(profile.goals, debts, lastClose, blocks)
    }
    // Путь (B-34) берёт ту же подушку, что уже стоит на экране: своего расчёта расходов здесь нет.
    val path = remember(engine, nowYm, cushion) { engine.roadOf(nowYm, cushion.need, month?.outflow ?: Kop(0)) }

    // Правка живёт здесь же: человек настраивает цель, кредит и вложения на «Целях»,
    // а не ходит за этим в «Данные». Листы те же самые, чтобы не заводить второй редактор.
    var goalsSheet by remember { mutableStateOf(false) }
    var loansSheet by remember { mutableStateOf(false) }
    var investSheet by remember { mutableStateOf(false) }

    // Включение блока живёт здесь: чек-бокс стоит внутри самого блока, а не отдельным списком.
    val toggleBlock: (GoalSection, Boolean) -> Unit = { block, on ->
        state.edit { p ->
            val list = p.goalBlocksOn().toMutableList()
            if (on) {
                if (block !in list) list += block
            } else {
                list -= block
            }
            p.copy(goalBlocks = list)
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(Kit.ScreenPad),
        verticalArrangement = Arrangement.spacedBy(Kit.BlockGap),
    ) {
        // Порядок постоянных блоков (слова владельца 03.12): капитал первый, путь к свободе второй,
        // прогноз третий. Дальше идёт лента достижения целей с включёнными блоками.
        CapitalCard(capital, nowYm)
        RoadCard(path, nowYm)
        ForecastCard(capital)

        if (road.isNotEmpty()) {
            SectionLabel("Лента достижения целей")
        }
        if (road.isEmpty()) {
            KitCard(Modifier.testTag("goals-road-empty")) {
                KitLabel("Лента пуста: ни целей, ни долгов.")
                KitLabel("Добавьте цель или кредит кнопкой ниже: правка живёт здесь же.")
            }
        }
        // Заголовок «Свои цели» с чек-боксом стоит перед первой карточкой цели на ленте.
        val firstGoal = road.indexOfFirst { it is RoadItem.GoalBlock }
        road.forEachIndexed { index, item ->
            when (item) {
                is RoadItem.GoalBlock -> {
                    if (index == firstGoal) {
                        GoalsBlockHead { toggleBlock(GoalSection.GOALS, false) }
                    }
                    RoadRow(item.date, "goals-road-goal-" + item.goal.id.v) {
                        GoalBlock(goal = item.goal, today = today, profile = profile) { goalsSheet = true }
                    }
                }
                is RoadItem.Debts -> RoadRow(item.date, "goals-road-debts") {
                    DebtsBlock(
                        profile = profile,
                        lines = debts,
                        lastClose = lastClose,
                        on = state.asOf,
                        schedule = engine.schedule,
                        engine = engine,
                        onPrepay = { prepay = true },
                        onRefinance = { refinance = it },
                        blockOn = true,
                        onBlock = { toggleBlock(GoalSection.DEBTS, it) },
                    )
                }
                RoadItem.Cushion -> RoadRow(null, "goals-road-cushion") {
                    CushionLine(
                        cushion = cushion,
                        today = today,
                        onSetup = if (cushionGoal) null else ({ goalsSheet = true }),
                        blockOn = true,
                        onBlock = { toggleBlock(GoalSection.CUSHION, it) },
                    )
                }
                RoadItem.Savings -> RoadRow(null, "goals-road-savings") {
                    SavingsCard(
                        profile = profile,
                        capital = capital,
                        nowYm = nowYm,
                        blockOn = true,
                        onBlock = { toggleBlock(GoalSection.SAVINGS, it) },
                    )
                }
            }
        }

        if (debts.isNotEmpty() && GoalSection.DEBTS in blocks) {
            // С досрочкой и без неё (B-50): карточка только там, где сумма в месяц действительно задана.
            if (compare != null && profile.prepay.v > 0L) PrepayCompareCard(compare, profile.prepay)
            StrategyCard(state, profile, orderNumbers(compare, profile))
        }

        // Внизу только выключенные блоки: включённые уже стоят на ленте со своим чек-боксом.
        val off = GoalSection.entries.filter { it !in blocks }
        if (off.isNotEmpty()) {
            SectionLabel("Неактивные блоки")
            KitCard(Modifier.testTag("goals-blocks-off")) {
                off.forEach { block ->
                    InactiveBlockRow(block) { toggleBlock(block, true) }
                }
            }
        }

        TodoSection(
            hasGoals = profile.goals.isNotEmpty(),
            hasInvestments = profile.tools.isNotEmpty() || profile.portfolios.isNotEmpty(),
        ) { kind ->
            when (kind) {
                Todo.INVEST -> investSheet = true
                Todo.GOAL -> goalsSheet = true
            }
        }
    }

    if (goalsSheet) GoalsSheet(state) { goalsSheet = false }
    if (loansSheet) LoansSheet(state) { loansSheet = false }
    if (investSheet) InvestSheet(state) { investSheet = false }
}

/** Профиля нет или плана нет: говорим об этом словами и даём один путь дальше. */
@Composable
private fun GoalsEmpty(state: AppState) {
    Column(
        Modifier.fillMaxSize().padding(Kit.ScreenPad),
        verticalArrangement = Arrangement.spacedBy(Kit.BlockGap),
    ) {
        KitTitle("Пока нечего считать")
        KitLabel("Дорога целей появится, когда будет точка отсчёта и деньги на начало.")
        KitButton("Настроить", Modifier.testTag("goals-setup")) { state.openWizard() }
    }
}

// ---------------------------------------------------------------------------------------------
// Верх: капитал
// ---------------------------------------------------------------------------------------------

/**
 * «Капитал» 3.12: все деньги минус долги и подпись, с какого месяца план выходит в плюс.
 *
 * Число берёт движок ([com.wolfpaw.consigliere3.core.engine.CapitalMonth]): свободные деньги месяца
 * плюс накопления минус остатки кредитов и долг карт (п. 11.3). Знак и месяц выхода в плюс
 * считаются по всему горизонту, а не пишутся словами.
 */
@Composable
private fun CapitalCard(series: List<CapitalMonth>, nowYm: YearMonth) {
    val point = series.firstOrNull { it.ym == nowYm }
    val plusFrom = series.firstOrNull { it.capital.v >= 0L }?.ym
    val lastYm = series.lastOrNull()?.ym
    val note = point?.let { capitalNote(it.capital, plusFrom, nowYm, lastYm) }.orEmpty()

    KitCard(Modifier.testTag("goals-capital")) {
        KitLabel("Капитал")
        if (point == null) {
            BigMoney(NO_VALUE, "goals-capital-value", "Капитал: посчитается с планом")
            KitLabel("Капитал посчитается, когда появится план.")
            return@KitCard
        }
        BigMoney(
            value = rubRoundText(point.capital) + "\u00A0₽",
            tag = "goals-capital-value",
            description = "Капитал: " + rubRoundText(point.capital) + " рублей, " + note,
            color = if (point.capital.v >= 0L) Kit.Green else Kit.Text,
        )
        Text(
            "все деньги минус долги · " + note,
            Modifier.fillMaxWidth().testTag("goals-capital-note"),
            color = Kit.Muted,
            fontSize = KitType.Label.sp,
            lineHeight = 18.sp,
        )
        KitLabel(capitalComposition(point, nowYm))
    }
}

/**
 * Из чего сложился капитал: свободные деньги, накопления, вложения и долг на конец месяца.
 *
 * Вложения это деньги на брокерских счетах, и они уже внутри свободных денег: строка называет их,
 * а не прибавляет второй раз. Поэтому капитал от появления портфеля не меняется.
 */
internal fun capitalComposition(point: CapitalMonth, nowYm: YearMonth): String {
    val savings = if (point.savings.v > 0L) ", в том числе накопления " + rubRoundText(point.savings) + "\u00A0₽" else ""
    val investments = if (point.investments.v > 0L) ", в том числе вложения " + rubRoundText(point.investments) + "\u00A0₽" else ""
    return "Свободные деньги " + rubRoundText(point.free) + "\u00A0₽" + savings + investments + " минус долги " +
        rubRoundText(point.debt) + "\u00A0₽ на конец " + monthGen(nowYm) + "."
}

/** Подпись капитала: в плюсе с какого месяца или в минусе до какого. */
private fun capitalNote(capital: Kop, plusFrom: YearMonth?, nowYm: YearMonth, lastYm: YearMonth?): String = when {
    capital.v >= 0L && plusFrom != null && plusFrom <= nowYm -> "в плюсе с " + monthGen(plusFrom)
    capital.v >= 0L -> "в плюсе"
    plusFrom != null -> "в минусе до " + monthGen(plusFrom)
    lastYm != null -> "в минусе до " + monthGen(lastYm) + ": за горизонтом долгов всё ещё больше, чем денег"
    else -> "в минусе: плана на будущее нет"
}

// ---------------------------------------------------------------------------------------------
// Дорога: блок цели
// ---------------------------------------------------------------------------------------------

/**
 * Блок цели: сколько уже есть из нужного, полоса и два уточнения словами. Взнос и срок стоят в профиле,
 * поэтому «уже есть» считается из них: сумма минус взносы за месяцы от текущего до последнего включительно.
 * Ровно так же считает лист цели, иначе число в дороге и в правке разошлось бы.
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
                "накоплено " + rubRoundText(saved) + " из " + rubRoundText(goal.target) + "\u00A0₽",
                Modifier
                    .fillMaxWidth()
                    .testTag("goals-card-" + goal.id.v + "-saved")
                    .semantics {
                        contentDescription = "Накоплено " + rubRoundText(saved) + " рублей из нужного " +
                            rubRoundText(goal.target)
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
                append(if (goal.monthly.v > 0L) "по " + rubRoundText(goal.monthly) + " ₽ в месяц" else "без взноса")
                append(" · к " + monthTo(goal.until))
                append(if (where != null) " · со счёта " + where else " · без счёта")
            },
            Modifier
                .fillMaxWidth()
                .testTag("goals-card-" + goal.id.v + "-note")
                .semantics {
                    contentDescription = buildString {
                        append(if (goal.monthly.v > 0L) "По " + rubRoundText(goal.monthly) + " рублей в месяц" else "Без взноса")
                        append(", цель к " + monthTo(goal.until))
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
    schedule: List<LoanMonth>,
    engine: Engine,
    onPrepay: () -> Unit,
    onRefinance: (LoanId) -> Unit,
    blockOn: Boolean = true,
    onBlock: (Boolean) -> Unit = {},
) {
    // Раскрыт один договор за раз: дорога не превращается в портянку из всех кредитов сразу.
    var openKey by remember { mutableStateOf<String?>(null) }
    val total = Kop(lines.sumOf { it.debt.v })
    val start = Kop(lines.sumOf { it.from.v })
    val strategy = strategyOf(profile.strategy)
    val gantt = remember(lines, schedule, on) { debtGantt(schedule, lines, on.ym) }

    KitCard(Modifier.testTag("goals-debts")) {
        BlockHead("Погасить кредиты", GoalSection.DEBTS, KitIcon.CARD_CREDIT, blockOn, onBlock)
        Text(
            rubRoundText(total) + "\u00A0₽",
            Modifier
                .fillMaxWidth()
                .testTag("goals-debts-total")
                .semantics { contentDescription = "Долгов всего " + rubRoundText(total) + " рублей" },
            color = Kit.Text,
            fontSize = 24.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            if (profile.prepay.v > 0L) {
                "досрочно " + rubRoundText(profile.prepay) + "\u00A0₽ в месяц, " +
                    prepayDayText(profile.prepayDay) + " · " + strategy.title
            } else {
                "досрочки нет, платежи по графику · " + strategy.title
            },
            Modifier
                .fillMaxWidth()
                .testTag("goals-debts-note")
                .semantics { contentDescription = strategy.title + ", " + strategy.hint },
            color = Kit.Muted,
            fontSize = KitType.Label.sp,
            lineHeight = 18.sp,
        )
        Text(
            "Настроить досрочку",
            Modifier
                .accessibleClick(onClick = onPrepay, description = "Настроить досрочку и порядок долгов"),
            color = Kit.Accent,
            fontSize = KitType.Label.sp,
        )
        if (start.v > 0L) {
            ProgressLine(
                part = start.v - total.v,
                whole = start.v,
                color = Kit.Warn,
                tag = "goals-debts-bar",
                description = "Погашено " + permilleText(start.v - total.v, start.v) + " от долга на начало плана",
            )
        }
        if (gantt != null) DebtGanttChart(gantt)
        lines.forEachIndexed { index, line ->
            val open = openKey == line.key
            MoneyRow(
                label = (index + 1).toString() + " · " + line.name,
                value = line.closeAt?.let { (if (open) "свернуть" else "→ " + shortYm(it)) } ?: NO_VALUE,
                tag = "goals-debt-" + line.key,
                caption = line.note,
                onClick = { openKey = if (open) null else line.key },
            )
            if (open) {
                DebtDetail(line, on, schedule, engine, onRefinance = onRefinance)
            }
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
    schedule: List<LoanMonth>,
    engine: Engine,
    onRefinance: (LoanId) -> Unit,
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
            if (line.loan != null) "платёж" else "минимальный платёж",
            value = if (line.payment.v > 0L) rubRoundText(line.payment) + "\u00A0₽ в месяц" else "по условиям карты",
        )
        KitRow("остаток на " + dayMonth(on), value = rubRoundText(line.debt) + "\u00A0₽")
        if (line.limit != null) KitRow("лимит карты", value = rubRoundText(line.limit) + "\u00A0₽")
        if (line.own.v != 0L) KitRow("Свои деньги на карте", value = rubRoundText(line.own) + "\u00A0₽")
        if (line.limit != null) {
            // Доступное к трате считается в одном месте: свободный лимит плюс свои деньги.
            val money = CardMoney(debt = line.debt, own = line.own, limit = line.limit)
            KitRow("доступно с карты", value = rubRoundText(money.available) + "\u00A0₽")
            KitRow("из них кредит", value = rubRoundText(money.credit) + "\u00A0₽")
        }
        KitRow(
            "закроется",
            value = line.closeAt?.let { monthTitle(it.m) + " " + it.y } ?: "не закрывается в горизонте",
        )
        val payments = line.loan?.let { id -> remember(schedule, id) { loanPayments(schedule, id) } }
        val cardPayments = line.card?.let { id -> remember(engine, id) { cardHistory(engine.cardPayments(id)) } }
        if (line.loan != null) {
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                KitButton("Рефинансировать", Modifier.testTag("goals-debt-refi-" + line.key)) {
                    line.loan?.let(onRefinance)
                }
            }
        }
        // История стоит после договора и кнопки: сначала числа договора, потом всё, что будет.
        if (payments != null && payments.lines.isNotEmpty()) PaymentHistory(line.key, payments)
        if (cardPayments != null && cardPayments.lines.isNotEmpty()) CardPaymentHistory(line.key, cardPayments)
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
                value = payLineMoney(line.pause, line.payment),
                tag = "goals-pay-" + key + "-" + line.ym.y + "-" + line.ym.m,
                caption = payLineCaption(line.pause, line.interest, line.prepay, line.balance),
            )
        }
    }
}

/**
 * История платежей по карте (B-66): итоги и строка на месяц, первый месяц сверху.
 *
 * Числа берутся из графика карты как есть, экран их только складывает по месяцам. Переплата стоит
 * отдельным итогом: это не платёж, а свои деньги на карте (решение 28.11, `B-01`), поэтому в «выплачено»
 * её нет. Проценты за наличные видны своим числом: человек видит, за что заплатил (решение 28.11, `B-02`).
 */
@Composable
private fun CardPaymentHistory(key: String, payments: CardPayments) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        KitTitle("История платежей")
        KitRow("выплачено всего", value = rubText(payments.pay) + "\u00A0₽")
        KitRow("из них проценты", value = rubText(payments.interest) + "\u00A0₽")
        if (payments.cashInterest.v > 0L) {
            KitRow("из них за наличные", value = rubText(payments.cashInterest) + "\u00A0₽")
        }
        if (payments.overpaid.v > 0L) {
            KitRow("сверх долга, осталось на карте", value = rubText(payments.overpaid) + "\u00A0₽")
        }
        if (!payments.closed) {
            KitLabel("Последняя строка долг не закрывает: в горизонте расчёта платежей не хватило.")
        }
        payments.lines.forEach { line ->
            val cash = if (line.cashInterest.v > 0L) {
                ", из них за наличные " + rubText(line.cashInterest) + "\u00A0₽"
            } else {
                ""
            }
            val over = if (line.overpaid.v > 0L) " · сверх долга " + rubText(line.overpaid) + "\u00A0₽" else ""
            MoneyRow(
                label = monthTitle(line.ym.m) + " " + line.ym.y,
                value = if (line.payment.v > 0L) rubText(line.payment) + "\u00A0₽" else NO_VALUE,
                tag = "goals-card-pay-" + key + "-" + line.ym.y + "-" + line.ym.m,
                caption = "проценты " + rubText(line.interest) + "\u00A0₽" + cash +
                    " · остаток " + rubText(line.balance) + "\u00A0₽" + over,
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
    onSetup: (() -> Unit)? = null,
    blockOn: Boolean = true,
    onBlock: (Boolean) -> Unit = {},
) {
    // Подушка это одна из целей, а не отдельный экран: одна строка с полосой вместо крупной
    // карточки (документ `docs/audit/цели-макет_2026-12-02.md`, блок 5).
    KitCard(Modifier.testTag("goals-cushion")) {
        BlockHead("Подушка на " + CUSHION_MONTHS + " месяца жизни", GoalSection.CUSHION, KitIcon.CASH, blockOn, onBlock)
        if (cushion.need.v <= 0L) {
            KitLabel("Подушка сложится, когда в плане появятся платежи и жизнь.")
            return@KitCard
        }
        MoneyRow(
            label = "набрано",
            value = rubRoundText(cushion.have) + " из " + rubRoundText(cushion.need) + " ₽",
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
            cushionStartText(cushion, today),
            Modifier
                .fillMaxWidth()
                .testTag("goals-cushion-start")
                .semantics { contentDescription = cushionStartText(cushion, today) },
            color = if (cushion.need.v <= cushion.have.v) Kit.Green else Kit.Muted,
            fontSize = KitType.Label.sp,
            lineHeight = 18.sp,
        )
        if (onSetup != null) {
            KitButton("Настроить", Modifier.testTag("goals-cushion-setup"), description = "Настроить подушку") {
                onSetup()
            }
        }
    }
}

/** «ноябрь 2026: 184 285 ₽ · декабрь 2026: 184 285 ₽ · январь 2027: 184 285 ₽»: из чего сложилась подушка. */
internal fun cushionMonthsLine(months: List<CushionMonth>): String =
    months.joinToString(" · ") { m ->
        // Пробел перед рублём неразрывный: иначе знак рубля уезжает на новую строку один.
        monthTitle(m.ym.m) + " " + m.ym.y + ": " + rubRoundText(m.total) + "\u00A0₽"
    }

/** С какого месяца копить подушку: после кредитов, если долги есть. */
private fun cushionStartText(cushion: Cushion, today: YearMonth): String = when {
    cushion.have.v >= cushion.need.v -> "уже набрано: " + rubRoundText(cushion.have) + "\u00A0₽ на накопительных счетах"
    cushion.startAt == null -> "начнём копить после закрытия долгов, месяц закрытия пока не посчитать"
    cushion.startAt <= today -> "копить можно с " + monthFrom(today)
    else -> "копить начнём в " + monthIn(cushion.startAt)
}

// ---------------------------------------------------------------------------------------------
// Стратегия погашения
// ---------------------------------------------------------------------------------------------

/**
 * Стратегия погашения (3.14): четыре строки с подписью, какая выбрана. Переключение пишет
 * `profile.strategy` через `state.edit`, больше ничего не меняя: порядок долгов пересчитает движок.
 */
@Composable
private fun StrategyCard(state: AppState, profile: Profile, compare: PrepayCompare?) {
    val chosen = strategyOf(profile.strategy)
    val chosenOrder = PrepayStrategy.parse(profile.strategy)
    KitCard(Modifier.testTag("goals-strategy")) {
        KitTitle("Как гасить кредиты")
        KitLabel(
            when {
                profile.prepay.v > 0L -> {
                    "досрочно " + rubRoundText(profile.prepay) + "\u00A0₽ в месяц сверх обычных платежей"
                }
                profile.remainderPolicy == RemainderPolicy.PREPAY -> "досрочка идёт из остатка месяца"
                else -> "досрочки пока нет: на числа порядок не влияет, его можно выбрать заранее"
            },
        )
        Strategy.entries.forEach { item ->
            StrategyRow(
                strategy = item,
                chosen = item == chosen,
                // Сравнение порядка с числами (B-50): цифры есть только там, где досрочка идёт в долг.
                numbers = compare?.let { compareCaseText(it, PrepayStrategy.parse(item.key), chosenOrder) },
            ) {
                if (item != chosen) state.edit { p -> p.copy(strategy = item.key) }
            }
        }
        if (compare != null) KitLabel(compareCaption(profile.prepay))
        KitLabel("Досрочка идёт в один кредит за раз, платёж закрытого переходит следующему.")
    }
}

/**
 * Номера порядка нужны, когда досрочка вообще идёт в долг и кредитов больше одного:
 * при одном кредите все четыре порядка дают одно и то же число.
 */
internal fun orderNumbers(compare: PrepayCompare?, profile: Profile): PrepayCompare? {
    if (compare == null || profile.loans.size < 2) return null
    val fromRemainder = profile.remainderPolicy == RemainderPolicy.PREPAY
    return if (profile.prepay.v > 0L || fromRemainder) compare else null
}

/** Строка стратегии: точка, название, подпись, числа сравнения и пометка «выбрана». */
@Composable
private fun StrategyRow(strategy: Strategy, chosen: Boolean, numbers: String? = null, onPick: () -> Unit) {
    val talk = buildString {
        append(strategy.title)
        append(", ")
        append(strategy.hint)
        if (numbers != null) {
            append(", ")
            append(numbers)
        }
        append(if (chosen) ", выбрана" else ", нажмите, чтобы выбрать")
    }
    Row(
        Modifier
            .fillMaxWidth()
            .background(if (chosen) Kit.Selected else Color.Transparent, RoundedCornerShape(Kit.RadiusSmall))
            .accessibleClick(onPick, talk, role = androidx.compose.ui.semantics.Role.RadioButton)
            .padding(horizontal = 10.dp, vertical = 10.dp)
            .testTag("goals-strategy-" + strategy.key),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            Modifier
                .padding(top = 4.dp)
                .size(14.dp)
                .background(if (chosen) Kit.Accent else Kit.Line, RoundedCornerShape(50)),
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    strategy.title,
                    color = if (chosen) Kit.Text else Kit.Soft,
                    fontSize = KitType.Emphasis.sp,
                    fontWeight = if (chosen) FontWeight.SemiBold else FontWeight.Normal,
                )
                if (chosen) Text("выбрана", color = Kit.Accent, fontSize = KitType.Small.sp)
            }
            Text(strategy.hint, color = Kit.Muted, fontSize = KitType.Small.sp, lineHeight = 16.sp)
            if (numbers != null) {
                Text(
                    numbers,
                    Modifier.testTag("goals-strategy-numbers-" + strategy.key),
                    color = Kit.Muted,
                    fontSize = KitType.Small.sp,
                    lineHeight = 16.sp,
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Можно добавить
// ---------------------------------------------------------------------------------------------

/**
 * «Можно добавить»: вложения и своя цель. Пункты всегда внизу (решение 63).
 *
 * Вложения настраиваются в «Данных», поэтому пункт исчезает, как только там появился хоть один инструмент
 * или портфель: держать настроенное в списке ненастроенного значило бы врать человеку.
 */
@Composable
private fun TodoSection(hasGoals: Boolean, hasInvestments: Boolean, onTodo: (Todo) -> Unit) {
    SectionLabel("Можно добавить")
    if (!hasGoals) {
        KitCard(Modifier.testTag("goals-no-goals")) {
            KitLabel("Своих целей пока нет: кредиты и досрочка уже в плане.")
            KitLabel("Первая цель заводится в «Данных», взнос сразу попадёт в план.")
        }
    }
    if (!hasInvestments) {
        TodoCard(
            title = "Вложения",
            hint = "что вам доступно и какой риск готовы нести",
            tag = "goals-todo-invest",
            buttonTag = "goals-todo-invest-setup",
            description = "Настроить вложения",
        ) { onTodo(Todo.INVEST) }
    }
    TodoCard(
        title = "Своя цель",
        hint = "машина, ремонт, учёба - что угодно",
        tag = "goals-todo-goal",
        buttonTag = "goals-todo-goal-setup",
        description = "Настроить свою цель",
    ) { onTodo(Todo.GOAL) }
}

/**
 * Карточка «Ещё не настроено»: название, пояснение и кнопка «Настроить».
 *
 * Кнопка из кита (`B-113`): своя плашка прижимала подпись к краю голубого прямоугольника,
 * похоже было на обрезку. Кит даёт отступ 20 dp по бокам и высоту касания 48.
 */
@Composable
private fun TodoCard(
    title: String,
    hint: String,
    tag: String,
    buttonTag: String,
    description: String,
    onSetup: () -> Unit,
) {
    KitCard(Modifier.testTag(tag)) {
        KitTitle(title)
        KitLabel(hint)
        KitButton("Настроить", Modifier.testTag(buttonTag), description = description) { onSetup() }
    }
}

// Мелкие блоки
// ---------------------------------------------------------------------------------------------

/** Подпись раздела мелким шрифтом с разрядкой: «ПО ПОРЯДКУ ДАТ», «ЕЩЁ НЕ НАСТРОЕНО». */
@Composable
private fun SectionLabel(text: String) {
    Text(
        text.uppercase(),
        Modifier.fillMaxWidth().padding(start = 4.dp, top = 4.dp),
        color = Kit.Faint,
        fontSize = KitType.Caption.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 1.sp,
    )
}

/** Крупное число блока: капитал, сумма долгов, сумма подушки. */
@Composable
private fun BigMoney(value: String, tag: String, description: String, color: Color = Kit.Text) {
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
// Числа: считает движок, экран только складывает готовое
// ---------------------------------------------------------------------------------------------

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
    /** Платёж по графику; у карты минимальный платёж этого месяца. */
    val payment: Kop = Kop(0),
    /** Лимит карты; у кредита null. */
    val limit: Kop? = null,
    /** Свои деньги на карте: остаток счёта плюс переплата погашений; у кредита ноль. */
    val own: Kop = Kop(0),
    /** Кредит, у которого есть рефинансирование; у карты null. */
    val loan: LoanId? = null,
    /** Карта, чей это долг: по ней берётся история платежей; у кредита null. */
    val card: AccountId? = null,
)

/**
 * Долги профиля на выбранную дату [on]: кредиты из графика движка и карты с долгом. Месяц закрытия берёт
 * `loanEndMonth` и график карт, место в очереди: `prepayOrder`, чтобы номера строк совпадали со стратегией.
 *
 * Остаток берётся на саму дату, а не на конец месяца ([Engine.loanBalanceOn] и [Engine.cardDebtOn]):
 * 5-го числа после платежа 12-го долг еще старый, 20-го уже новый. Строки идут по месяцу закрытия;
 * при одном месяце порядок решает очередь досрочки. Кредит, открытый позже (рефинансирование),
 * показывает свой остаток, а не ноль.
 */
internal fun debtLines(engine: Engine, on: Date): List<DebtLine> {
    val profile = engine.profile
    val now = on.ym
    val first = engine.plan.firstOrNull()?.ym ?: now
    val schedule = engine.schedule
    val queue = prepayOrder(
        loans = profile.loans,
        plan = PrepayPlan(
            monthly = profile.prepay,
            from = profile.prepayFrom,
            strategy = PrepayStrategy.parse(profile.strategy),
        ),
        anchor = now,
    )
    val rank = HashMap<LoanId, Int>()
    queue.forEachIndexed { index, ref -> if (ref is DebtRef.OfLoan) rank[ref.id] = index }

    val loans = profile.loans.map { loan ->
        val starts = loan.startsOn
        val openedLater = starts != null && on < starts
        val debtNow = if (openedLater) loan.balance else engine.loanBalanceOn(loan.id, on)
        val debtFrom = schedule.firstOrNull { it.ym == first }?.balanceOf(loan.id) ?: loan.balance
        val close = loanEndMonth(schedule, loan)
        DebtLine(
            key = "loan-" + loan.id.v,
            name = loan.name,
            debt = debtNow,
            from = debtFrom,
            closeAt = close,
            rank = rank[loan.id] ?: profile.loans.size,
            note = rateText(loan.rateBp) + " · платёж " + rubRoundText(loan.monthlyPaymentAt(on)) + "\u00A0₽",
            rate = loan.rateBp,
            payment = loan.monthlyPaymentAt(on),
            loan = loan.id,
        )
    }

    val cards = profile.accounts
        // Карта с переплатой тоже в списке: свои деньги на ней это не долг, но и не пропавшие деньги.
        .filter { it.kind == Account.Kind.CREDIT_CARD && (it.debt.v > 0L || engine.cardOwnOn(it, on).v > 0L) }
        .mapIndexed { index, card ->
            val money = engine.cardMoneyOn(card, on)
            val close = engine.plan.asSequence().map { it.ym }
                .firstOrNull { ym -> ym >= first && engine.cardDebtOn(card, ym.last).v == 0L }
            DebtLine(
                key = "card-" + card.id.v,
                name = card.name,
                debt = money.debt,
                from = engine.cardDebtOn(card, first.last),
                closeAt = close,
                rank = profile.loans.size + index,
                note = rateText(card.card?.rateBp ?: Bp(0)) + " · долг карты" +
                    if (money.own.v != 0L) " · свои " + rubRoundText(money.own) + "\u00A0₽" else "",
                rate = card.card?.rateBp ?: Bp(0),
                payment = cardPayment(engine, card.id),
                limit = card.limit,
                own = money.own,
                card = card.id,
            )
        }

    return (loans + cards)
        .filter { it.debt.v > 0L || it.own.v > 0L || (it.from.v > 0L && it.closeAt != null && it.closeAt >= now) }
        .sortedWith(compareBy<DebtLine, YearMonth?>(nullsLast()) { it.closeAt }.thenBy { it.rank })
}

/**
 * Минимальный платёж карты: ближайшая строка «card:» в плане, а не только этот месяц.
 * У карты с льготным периодом первый платёж бывает позже точки отсчёта, и ноль врал бы.
 */
private fun cardPayment(engine: Engine, id: com.wolfpaw.consigliere3.core.model.AccountId): Kop =
    engine.plan.asSequence()
        .map { m -> engine.obligations(m.ym).firstOrNull { it.ref == "card:" + id.v }?.amount }
        .firstOrNull { it != null && it.v > 0L } ?: Kop(0)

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
    /** Месяц без платежа: отсрочка (`B-36`) или льготный период (`B-38`). */
    val pause: PauseKind? = null,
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
 * История платежей по кредиту [id] из графика движка. Месяцы без платежа, процентов, досрочки и остатка
 * в историю не попадают: это месяцы до открытия кредита и после его закрытия.
 */
internal fun loanPayments(schedule: List<LoanMonth>, id: LoanId): LoanPayments {
    val lines = schedule.mapNotNull { month ->
        val row = month.row(id) ?: return@mapNotNull null
        if (row.pay.v == 0L && row.interest.v == 0L && row.prepay.v == 0L && row.balance.v == 0L) {
            return@mapNotNull null
        }
        PayLine(month.ym, row.pay, row.interest, row.prepay, row.balance, row.pause)
    }
    return LoanPayments(
        lines = lines,
        pay = Kop(lines.sumOf { it.payment.v } + lines.sumOf { it.prepay.v }),
        interest = Kop(lines.sumOf { it.interest.v }),
        prepay = Kop(lines.sumOf { it.prepay.v }),
    )
}

/**
 * Одна строка истории карты: месяц, платёж за месяц, проценты в нём и сколько из них за наличные,
 * остаток долга на конец месяца и переплата, ставшая своими деньгами.
 */
internal data class CardPayLine(
    val ym: YearMonth,
    val payment: Kop,
    val interest: Kop,
    val cashInterest: Kop,
    val balance: Kop,
    val overpaid: Kop,
)

/**
 * История платежей по карте и её итоги. [pay] это только платежи графика: переплата [overpaid] не платёж,
 * а свои деньги на карте (решение 28.11, `B-01`), поэтому в выплаченное она не входит.
 * [interest] и [cashInterest] связаны так же, как в строке графика: второе является частью первого.
 */
internal data class CardPayments(
    val lines: List<CardPayLine>,
    val pay: Kop,
    val interest: Kop,
    val cashInterest: Kop,
    val overpaid: Kop,
) {
    /** Последняя строка закрыла долг. У карты, которая не закрывается в горизонте, это false. */
    val closed: Boolean get() = lines.lastOrNull()?.balance?.v == 0L
}

/**
 * История платежей по карте из строк её графика ([Engine.cardPayments]). Строки складываются по месяцам:
 * в один месяц могут попасть платёж дня минимума, платёж дня сверки и погашение сверх долга.
 * Остаток берётся с последней строки месяца: строки графика идут по времени.
 * Экран эти числа не пересчитывает.
 */
internal fun cardHistory(rows: List<CardRow>): CardPayments {
    val lines = rows.groupBy { it.date.ym }.map { (ym, month) ->
        CardPayLine(
            ym = ym,
            payment = Kop(month.sumOf { it.payment.v }),
            interest = Kop(month.sumOf { it.interest.v }),
            cashInterest = Kop(month.sumOf { it.cashInterest.v }),
            balance = month.last().debtAfter,
            overpaid = Kop(month.sumOf { it.overpaid.v }),
        )
    }
    return CardPayments(
        lines = lines,
        pay = Kop(lines.sumOf { it.payment.v }),
        interest = Kop(lines.sumOf { it.interest.v }),
        cashInterest = Kop(lines.sumOf { it.cashInterest.v }),
        overpaid = Kop(lines.sumOf { it.overpaid.v }),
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
internal fun debtGantt(schedule: List<LoanMonth>, lines: List<DebtLine>, today: YearMonth): DebtGantt? {
    val first = schedule.firstOrNull()?.ym ?: return null
    val bars = ArrayList<DebtBar>()
    lines.forEachIndexed { index, line ->
        val id = line.loan ?: return@forEachIndexed
        val alive = schedule.withIndex().filter { (_, month) ->
            val row = month.row(id)
            row != null && (row.balance.v > 0L || row.pay.v > 0L || row.prepay.v > 0L)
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

/** Подушка на три месяца жизни: сколько нужно, сколько есть и с какого месяца копить. */
private data class Cushion(
    val months: List<CushionMonth>,
    val need: Kop,
    val have: Kop,
    val hasSavings: Boolean,
    val startAt: YearMonth?,
)

/**
 * Подушка по п. 11.7 и решению владельца 29.11 (`B-152`): три ближайших месяца плана, в каждом
 * постоянные платежи ([MonthBudget.mustPay]: счета, кредиты, карты) и жизнь. Сама сумма и разбивка
 * берутся из единственного расчёта ([Engine.cushion]), своего умножения на экране нет.
 * «Есть» это остатки накопительных счетов, копить начинаем после закрытия долгов.
 */
private fun cushionOf(
    engine: Engine,
    profile: Profile,
    debts: List<DebtLine>,
    lastClose: YearMonth?,
    now: YearMonth,
): Cushion {
    val months = engine.cushion.months
    val need = engine.cushion.need
    val savings = profile.accounts.filter { it.savings }
    // Накопления в чужой валюте складываются в рубли по курсу на сегодня: иначе суммы разных валют смешаются.
    val have = Kop(
        savings.sumOf { com.wolfpaw.consigliere3.core.rateFor(profile.rates, it.currency, now.first).rub(it.balance.v).v },
    )
    val start = when {
        need.v <= 0L -> null
        debts.isEmpty() -> now
        else -> lastClose?.next()
    }
    return Cushion(months, need, have, savings.isNotEmpty(), start)
}

/** Блок дороги: цель профиля, погашение кредитов или подушка. Сортируется по дате закрытия. */
internal sealed interface RoadItem {
    val date: YearMonth?

    data class GoalBlock(val goal: Goal, override val date: YearMonth?) : RoadItem
    data class Debts(override val date: YearMonth?) : RoadItem

    /** Подушка без даты закрытия: на ленте она стоит после блоков с датой. */
    data object Cushion : RoadItem {
        override val date: YearMonth? get() = null
    }

    /** Накопления без даты: это сумма по счетам, а не цель со сроком. */
    data object Savings : RoadItem {
        override val date: YearMonth? get() = null
    }
}

/**
 * Раскладка ленты достижения целей: цели и долги по месяцу окончания, потом блоки без даты.
 *
 * Выключенный блок не даёт строки на ленте (слова владельца 02.12, `B-261`). Включённые блоки
 * с датой сортируются по ней, подушка и накопления стоят последними: у них нет даты закрытия.
 */
internal fun roadItems(
    goals: List<Goal>,
    debts: List<DebtLine>,
    lastClose: YearMonth?,
    blocks: List<GoalSection> = GoalSection.entries.toList(),
): List<RoadItem> {
    val goalItems = if (GoalSection.GOALS in blocks) goals.map { RoadItem.GoalBlock(it, it.until) } else emptyList()
    val debtItems = if (debts.isEmpty() || GoalSection.DEBTS !in blocks) emptyList() else listOf(RoadItem.Debts(lastClose))
    val dated = (goalItems + debtItems)
        .sortedWith(compareBy<RoadItem, YearMonth?>(nullsLast()) { it.date })
    val out = dated.toMutableList()
    if (GoalSection.CUSHION in blocks) out += RoadItem.Cushion
    if (GoalSection.SAVINGS in blocks) out += RoadItem.Savings
    return out
}

/**
 * Чек-бокс блока стоит внутри самого блока (слова владельца 03.12): «Галочки должны быть внутри
 * каждого блока: кредиты, подушка, накопления, цели - проваливаешься в любой из них, настраиваешь
 * и сверху активируешь этой галочкой». Включённый блок лежит на ленте, выключенный уходит вниз
 * в «Неактивные блоки».
 */
@Composable
private fun BlockHead(
    title: String,
    block: GoalSection,
    icon: KitIcon,
    on: Boolean,
    onToggle: (Boolean) -> Unit,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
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
        KitCheck(
            on = on,
            tag = "goal-block-" + block.name.lowercase(),
            talk = "Блок «" + block.title + "» на ленте",
        ) { onToggle(!on) }
    }
}

/** Заголовок блока целей: карточки целей идут под ним, чек-бокс стоит в нём же. */
@Composable
private fun GoalsBlockHead(onOff: () -> Unit) {
    KitCard(Modifier.testTag("goals-goals-head")) {
        BlockHead(GoalSection.GOALS.title, GoalSection.GOALS, KitIcon.TARGET, on = true) { onOff() }
    }
}

/** Выключенный блок внизу: название и чек-бокс, который возвращает его на ленту. */
@Composable
private fun InactiveBlockRow(block: GoalSection, onCheck: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = Kit.Touch),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            block.title,
            Modifier.weight(1f),
            color = Kit.Muted,
            fontSize = KitType.Body.sp,
        )
        KitCheck(
            on = false,
            tag = "goal-block-" + block.name.lowercase(),
            talk = "Блок «" + block.title + "» выключен",
        ) { onCheck() }
    }
}

/**
 * Накопления блоком: сумма по счетам с галочкой «Накопления» из того же капитала месяца,
 * что и график. Своего расчёта нет, поэтому число совпадает с карточкой капитала.
 */
@Composable
internal fun SavingsCard(
    profile: com.wolfpaw.consigliere3.core.model.Profile,
    capital: List<com.wolfpaw.consigliere3.core.engine.CapitalMonth>,
    nowYm: YearMonth,
    blockOn: Boolean = true,
    onBlock: (Boolean) -> Unit = {},
) {
    val point = capital.firstOrNull { it.ym == nowYm }
    KitCard(Modifier.testTag("goals-savings")) {
        BlockHead(GoalSection.SAVINGS.title, GoalSection.SAVINGS, KitIcon.BANK, blockOn, onBlock)
        KitRow("Всего накоплений", value = rubText(point?.savings ?: Kop(0)) + " ₽")
        KitLabel("Сумма по счетам с галочкой «Накопления»: жизнь их не трогает.")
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
private fun monthShort(m: Int): String = listOf(
    "янв", "фев", "мар", "апр", "май", "июн", "июл", "авг", "сен", "окт", "ноя", "дек",
)[(m - 1).coerceIn(0, 11)]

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

/** Пункт «ещё не настроено»: вложения или своя цель. */
private enum class Todo { INVEST, GOAL }

/** Прочерк на месте числа: тире в интерфейсе не используется. */
private const val NO_VALUE = "-"

/** По этому началу имени узнаётся цель на подушку, её ведёт лист целей. */
private const val CUSHION_NAME = "Подушка"
