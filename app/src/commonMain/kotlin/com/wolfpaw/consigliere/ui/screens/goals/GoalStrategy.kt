package com.wolfpaw.consigliere.ui.screens.goals

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.model.GoalGrowth
import com.wolfpaw.consigliere.core.model.LoanQueue
import com.wolfpaw.consigliere.core.model.PrepayEffect
import com.wolfpaw.consigliere.core.model.goalOrderOn
import com.wolfpaw.consigliere.ui.AppState
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitButton
import com.wolfpaw.consigliere.ui.kit.KitChip
import com.wolfpaw.consigliere.ui.kit.KitChipFlow
import com.wolfpaw.consigliere.ui.kit.KitField
import com.wolfpaw.consigliere.ui.kit.KitIcon
import com.wolfpaw.consigliere.core.engine.Engine
import com.wolfpaw.consigliere.core.engine.MonthBudget
import com.wolfpaw.consigliere.ui.kit.KitIconButton
import com.wolfpaw.consigliere.ui.kit.KitLabel
import com.wolfpaw.consigliere.ui.kit.KitRow
import com.wolfpaw.consigliere.ui.kit.KitText
import com.wolfpaw.consigliere.ui.kit.KitTitle
import com.wolfpaw.consigliere.ui.kit.KitType
import com.wolfpaw.consigliere.ui.kit.rubText
import com.wolfpaw.consigliere.ui.screens.money.ExplainSheet
import com.wolfpaw.consigliere.ui.screens.money.parseRubSumText

/**
 * Лист «Стратегия» (дизайн v4, экран 2): с какого месяца, сумма на цели, прирост, порядок, досрочка.
 *
 * Месяц начала выбирается шагами: поле «03.2027» человек разбирал с ошибками (слова владельца
 * 09.12, `B-412`). «Что закрепить» с этого листа убрано: закрепление живёт в карточке
 * «Деньги месяца», и второго места у одного решения быть не должно.
 *
 * Сумма на цели ограничена свободными деньгами месяца и показывает, что остаётся на свободные
 * траты. Считает по-прежнему движок: лист пишет профиль и показывает готовые числа плана.
 */
/**
 * Деньги месяца для листа «Стратегия» (`B-471`): месяц, выбранный полем «С какого месяца».
 *
 * Лист считал свободные деньги и потолок на сегодняшний месяц, а сумма на цели действует с выбранного.
 * В ноябре свободно было минус 4 926,59, а лист разрешал 30 000: потолок брался из другого месяца.
 * Месяца нет в плане - остаётся сегодняшний, иначе листу нечего показать.
 */
internal fun strategyMonth(
    engine: Engine,
    from: com.wolfpaw.consigliere.core.YearMonth,
    fallback: MonthBudget?,
): MonthBudget? = engine.plan.firstOrNull { it.ym == from } ?: fallback

@Composable
fun StrategySheet(state: AppState, onClose: () -> Unit) {
    val profile = state.profile ?: return
    val engine = state.engine ?: return
    val road = engine.goalRoad
    val now = state.asOf.ym
    val planMonths = engine.plan.map { it.ym }
    if (planMonths.isEmpty()) return

    val order = profile.goalOrderOn()
    var from by remember { mutableStateOf(profile.goalsFrom ?: profile.startMonth) }
    // Деньги и потолок считаются на выбранный месяц начала, а не на сегодняшний (`B-471`).
    val month = strategyMonth(engine, from, state.currentMonth)
    var budgetText by remember {
        // Ноль показывается нулём: пустое поле значит «по расчёту», и спутать их нельзя.
        val own = profile.goalsBudget ?: profile.prepay.takeIf { it.v > 0L }
        mutableStateOf(own?.let { rubText(it) } ?: "")
    }
    var dayText by remember { mutableStateOf(profile.prepayDay.toString()) }
    var growth by remember { mutableStateOf(profile.growth) }
    var effect by remember { mutableStateOf(profile.prepayEffect) }
    var problem by remember { mutableStateOf<String?>(null) }
    // Действия над ступенью порядка: тот же лист, что на «Порядке целей» (B-413).
    var actions by remember { mutableStateOf<String?>(null) }
    var queueEdit by remember { mutableStateOf<LoanQueue?>(null) }

    val queue = queueEdit
    if (queue != null) {
        QueueForm(state, queue, onClose = { queueEdit = null })
        return
    }
    val open = actions
    if (open != null) {
        StepActionsSheet(
            state = state,
            key = open,
            order = order,
            onClose = { actions = null },
            onQueue = {
                queueEdit = profile.loanQueues.firstOrNull { "queue:" + it.id == open }
                actions = null
            },
        )
        return
    }

    val incomes = month?.incomeSum ?: Kop(0)
    val must = month?.mustPay ?: Kop(0)
    val free = month?.free ?: Kop(0)
    val spend = month?.level ?: Kop(0)
    val field = parseGoalBudgetField(budgetText)
    val refuse = when (field) {
        GoalBudgetField.Empty -> null
        GoalBudgetField.Bad -> "Сумма не разобрана: пишите 70 000 или 70000,50."
        is GoalBudgetField.Set -> pinRefusal(field.amount, free)
    }

    ExplainSheet("Стратегия", onClose) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Kit.BlockGap)) {
            KitTitle("С какого месяца")
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                KitIconButton(
                    KitIcon.LEFT,
                    "Прошлый месяц",
                    Modifier.testTag("strategy-from-prev"),
                    enabled = from > profile.startMonth,
                ) { from = stepStart(planMonths, from, profile.startMonth, -1) }
                KitText(
                    monthFrom(from),
                    Modifier.weight(1f).testTag("strategy-from-month"),
                    size = KitType.Title,
                    align = androidx.compose.ui.text.style.TextAlign.Center,
                )
                KitIconButton(
                    KitIcon.RIGHT,
                    "Следующий месяц",
                    Modifier.testTag("strategy-from-next"),
                    enabled = from < planMonths.last(),
                ) { from = stepStart(planMonths, from, profile.startMonth, 1) }
            }
            KitLabel("С этого месяца сумма на цели действует. Раньше начала плана она быть не может.")
            if (month != null) {
                KitTitle("Деньги " + monthFrom(month.ym))
                KitRow("Доходы", value = rubText(incomes) + "\u00A0₽")
                KitRow("Обязательные", value = rubText(must) + "\u00A0₽")
                KitRow("Свободно", value = rubText(free) + "\u00A0₽", valueColor = Kit.Text)
                KitRow("Свободные траты", value = rubText(spend) + "\u00A0₽")
                KitLabel("Обязательные считаются по платежам, которые вы ввели: кредиты, счета, карты, налоги.")
            }

            KitTitle("Сумма на цели в месяц")
            KitField(
                "Сумма",
                budgetText,
                { text -> budgetText = text; problem = null },
                unit = "₽",
                numeric = true,
                placeholder = "сколько свободных денег отдать на цели",
                tag = "strategy-budget",
            )
            when {
                refuse != null -> KitLabel(refuse, Modifier.fillMaxWidth(), color = Kit.Danger)
                field is GoalBudgetField.Set -> KitLabel(
                    if (field.amount.v == 0L) {
                        "На цели ничего: на свободные траты остаётся " + rubText(free) + "\u00A0₽."
                    } else {
                        "На свободные траты остаётся " + rubText(Kop(free.v - field.amount.v)) + "\u00A0₽."
                    },
                    Modifier.testTag("strategy-spend-left"),
                )
                else -> road.months.firstOrNull { it.ym == now }?.let { m ->
                    KitLabel(
                        "Пусто значит по расчёту: " + rubText(m.budget) + "\u00A0₽ на цели. " +
                            "Ноль значит на цели ничего.",
                        Modifier.testTag("strategy-spend-left"),
                    )
                }
            }

            KitTitle("Прирост")
            KitChipFlow {
                KitChip("Нет", growth == GoalGrowth.NONE, tag = "strategy-growth-none") {
                    growth = GoalGrowth.NONE
                }
                KitChip("Освободившиеся платежи", growth == GoalGrowth.FREED, tag = "strategy-growth-freed") {
                    growth = GoalGrowth.FREED
                }
                KitChip("После закрытия кредита", growth == GoalGrowth.AFTER_CLOSE, tag = "strategy-growth-close") {
                    growth = GoalGrowth.AFTER_CLOSE
                }
            }
            KitLabel(
                when (growth) {
                    GoalGrowth.NONE -> "Сумма на цели стоит на месте."
                    GoalGrowth.FREED -> "Любое уменьшение платежа по кредиту добавляет разницу к сумме: закрытые и уменьшенные кредиты."
                    GoalGrowth.AFTER_CLOSE -> "Сумма растёт только когда кредит закрылся: его платёж добавляется целиком."
                },
            )

            // Порядок ступеней на том же листе: он и есть стратегия, а не отдельная настройка.
            KitTitle("Порядок целей")
            order.forEachIndexed { index, stepKey ->
                key(stepKey) { OrderStepCard(state, stepKey, index, order) { actions = it } }
            }
            KitLabel("Тяните за ≡ или откройте действия справа. Первая ступень берёт сумму первой.")

            KitTitle("Досрочка")
            KitField(
                "День месяца",
                dayText,
                { text -> dayText = text; problem = null },
                numeric = true,
                placeholder = "20",
                tag = "strategy-prepay-day",
            )
            KitLabel("Что уменьшать")
            KitChipFlow {
                KitChip("Уменьшать платёж", effect == PrepayEffect.PAYMENT, tag = "strategy-effect-payment") {
                    effect = PrepayEffect.PAYMENT
                }
                KitChip("Уменьшать срок", effect == PrepayEffect.TERM, tag = "strategy-effect-term") {
                    effect = PrepayEffect.TERM
                }
            }
            KitLabel("Схема действует на все кредиты; у своего кредита может быть своя схема.")

            problem?.let { KitLabel(it, Modifier.fillMaxWidth().testTag("strategy-problem"), color = Kit.Danger) }

            KitButton("Сохранить", Modifier.fillMaxWidth().testTag("strategy-save"), fullWidth = true) {
                if (refuse != null) {
                    problem = refuse
                    return@KitButton
                }
                val day = dayText.trim().toIntOrNull()
                if (day == null || day !in 1..31) {
                    problem = "День досрочки от 1 до 31."
                    return@KitButton
                }
                val budget = when (field) {
                    GoalBudgetField.Empty -> null
                    is GoalBudgetField.Set -> field.amount
                    GoalBudgetField.Bad -> null
                }
                state.edit { p ->
                    p.copy(
                        // Начало плана и «с начала плана» это один и тот же месяц: лишней записи нет.
                        goalsFrom = from.takeIf { it != p.startMonth },
                        goalsBudget = budget,
                        growth = growth,
                        prepayDay = day,
                        prepayEffect = effect,
                    )
                }
                onClose()
            }
        }
    }
}

/**
 * Что человек ввёл в поле суммы на цели: пустое поле значит «по расчёту» ([Empty]),
 * ноль это число «на цели ничего» ([Set]), неразобранный текст это [Bad].
 */
internal sealed interface GoalBudgetField {
    data object Empty : GoalBudgetField
    data class Set(val amount: Kop) : GoalBudgetField
    data object Bad : GoalBudgetField
}

/** Разбор поля суммы на цели: «0» это ноль рублей, пустое поле это «по расчёту». */
internal fun parseGoalBudgetField(text: String): GoalBudgetField = when {
    text.isBlank() -> GoalBudgetField.Empty
    else -> parseRubSumText(text)?.let { GoalBudgetField.Set(it) } ?: GoalBudgetField.Bad
}

/**
 * Шаг месяца начала внутри плана: не раньше начала плана и не позже конца горизонта.
 *
 * Шаг считается по месяцам плана, поэтому пропусков в подписи не бывает: соседний месяц всегда
 * существует, пока человек не дошёл до края.
 */
internal fun stepStart(plan: List<YearMonth>, chosen: YearMonth, start: YearMonth, delta: Int): YearMonth {
    if (plan.isEmpty()) return chosen
    val from = plan.indexOfFirst { it >= start }.let { if (it < 0) plan.lastIndex else it }
    val at = plan.indexOf(chosen).let { if (it < 0) from else it }
    return plan[(at + delta).coerceIn(from, plan.lastIndex)]
}

/** Разбор месяца из поля: 03.2027, 3.2027, 03/2027. Нужен листу накоплений. */
internal fun parseMonthOf(text: String): YearMonth? {
    val parts = text.trim().split(".", "/", "-")
    if (parts.size != 2) return null
    val m = parts[0].toIntOrNull() ?: return null
    val y = parts[1].toIntOrNull() ?: return null
    if (m !in 1..12 || y !in 2000..2100) return null
    return YearMonth(y, m)
}

/**
 * Статус ступени перед её карточкой: «сейчас», «в очереди» или «набрано» и сколько осталось.
 *
 * Слова ровно эти: других статусов человек не читает (дизайн v4). Число остатка берёт движок.
 */
@Composable
internal fun StepStatusLine(state: AppState, key: String?) {
    if (key == null) return
    val step = state.engine?.goalRoad?.step(key) ?: return
    val status = when (step.status) {
        com.wolfpaw.consigliere.core.goal.GoalStatus.NOW -> "сейчас"
        com.wolfpaw.consigliere.core.goal.GoalStatus.QUEUED -> "в очереди"
        com.wolfpaw.consigliere.core.goal.GoalStatus.DONE -> "набрано"
    }
    val atDate = step.atDate
    val left = when {
        step.status == com.wolfpaw.consigliere.core.goal.GoalStatus.DONE -> ""
        // Накопления «знаю дату»: показываем, сколько накопится к сроку по платежам дороги.
        atDate != null -> " · к сроку " + rubText(atDate) + " ₽"
        else -> " · осталось " + rubText(step.left) + " ₽"
    }
    val head = if (key.startsWith("queue:")) "Цель «" + step.title + "»: " else ""
    KitLabel(
        head + status + left,
        Modifier.testTag("goals-step-status").semantics { contentDescription = "Статус " + status },
        color = if (step.status == com.wolfpaw.consigliere.core.goal.GoalStatus.NOW) Kit.Accent else Kit.Muted,
    )
}

/** Месяц закрытия ступени по дороге: его показывает колонка дат. */
internal fun stepDate(state: AppState, key: String): YearMonth? =
    state.engine?.goalRoad?.step(key)?.closedAt

/** Кнопка «Добавить цель»: стоит всегда, когда цели уже есть (требование владельца). */
@Composable
internal fun AddGoalButton(onAdd: () -> Unit) {
    KitButton(
        "Добавить цель",
        Modifier.fillMaxWidth().testTag("goals-add"),
        fullWidth = true,
    ) { onAdd() }
}
