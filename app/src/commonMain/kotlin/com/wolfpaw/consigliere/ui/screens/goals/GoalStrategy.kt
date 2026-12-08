package com.wolfpaw.consigliere.ui.screens.goals

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.goal.GoalRoadMonth
import com.wolfpaw.consigliere.core.model.AllocSide
import com.wolfpaw.consigliere.core.model.GoalGrowth
import com.wolfpaw.consigliere.core.model.goalOrderOn
import com.wolfpaw.consigliere.core.model.FixedSide
import com.wolfpaw.consigliere.core.model.PrepayEffect
import com.wolfpaw.consigliere.ui.AppState
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitButton
import com.wolfpaw.consigliere.ui.kit.KitCard
import com.wolfpaw.consigliere.ui.kit.KitChip
import com.wolfpaw.consigliere.ui.kit.KitChipFlow
import com.wolfpaw.consigliere.ui.kit.KitField
import com.wolfpaw.consigliere.ui.kit.KitIcon
import com.wolfpaw.consigliere.ui.kit.KitLabel
import com.wolfpaw.consigliere.ui.kit.KitSplitBar
import com.wolfpaw.consigliere.ui.kit.KitSplitBar
import com.wolfpaw.consigliere.ui.kit.KitRow
import com.wolfpaw.consigliere.ui.kit.KitTitle
import com.wolfpaw.consigliere.ui.kit.rubRoundText
import com.wolfpaw.consigliere.ui.kit.rubText
import com.wolfpaw.consigliere.ui.screens.money.ExplainSheet
import com.wolfpaw.consigliere.ui.screens.money.MoneyRow
import com.wolfpaw.consigliere.ui.screens.money.monthTitle
import com.wolfpaw.consigliere.ui.screens.money.parseRubText

/**
 * Распределение месяца: главное число «на цели» и полоса «жизнь и цели» (дизайн v4, экран 1).
 *
 * Числа берутся из дороги целей движка: свободно это доходы минус обязательные, на цели это
 * свободные минус жизнь. Второго расчёта здесь нет, поэтому карточка и полоса не могут разойтись.
 */
@Composable
internal fun DistributionCard(
    state: AppState,
    onStrategy: () -> Unit,
    onRemainder: () -> Unit,
) {
    val engine = state.engine ?: return
    val road = engine.goalRoad
    val today = state.asOf.ym
    val month = road.months.lastOrNull { it.ym <= today } ?: road.months.firstOrNull()
    KitCard(
        Modifier.testTag("goals-distribution"),
        onClick = onStrategy,
        talk = "Распределение месяца, открыть стратегию",
    ) {
        BlockHead("Распределение", KitIcon.TARGET, onStrategy)
        if (month == null) {
            KitLabel("Распределение появится, когда в плане будут доходы и платежи.")
            return@KitCard
        }
        KitLabel(monthLower(month.ym.m) + " " + month.ym.y, Modifier.testTag("goals-distribution-month"))
        val fixed = state.profile?.goalsBudget
        KitLabel(if (fixed != null) "На цели" else "Свободно после жизни")
        BigMoney(
            value = rubRoundText(month.budget) + "\u00A0₽",
            tag = "goals-distribution-budget",
            description = if (fixed != null) {
                "На цели " + rubRoundText(month.budget) + " рублей в месяц"
            } else {
                "Свободно после жизни " + rubRoundText(month.budget) + " рублей в месяц, сумма на цели не введена"
            },
        )
        // Действие стоит у самой суммы: не нужно прокручивать полосу и подписи, чтобы её настроить.
        KitButton(
            "Настроить стратегию",
            Modifier.fillMaxWidth().testTag("goals-strategy-open"),
            secondary = true,
            fullWidth = true,
        ) { onStrategy() }
        KitSplitBar(
            first = month.life.v,
            second = month.budget.v,
            modifier = Modifier.testTag("goals-distribution-bar"),
            talk = "жизнь " + rubRoundText(month.life) + " ₽, " +
                (if (fixed != null) "цели " else "свободно ") + rubRoundText(month.budget) + "\u00A0₽",
        )
        KitLabel(
            "жизнь " + rubRoundText(month.life) + " ₽ · " +
                (if (fixed != null) "цели " else "свободно ") + rubRoundText(month.budget) + "\u00A0₽",
            Modifier.testTag("goals-distribution-bar-text"),
        )
        KitLabel(
            "до жизни " + rubRoundText(month.free) + " ₽ · " + startWords(state),
            Modifier.testTag("goals-distribution-free"),
        )
        KitRow(
            "Что делать с освободившимися деньгами",
            value = "настроить",
            valueColor = Kit.Accent,
            onClick = onRemainder,
        )
    }
}


/** «с марта 2026»: с какого месяца действует стратегия. */
private fun startWords(state: AppState): String {
    val from = state.profile?.goalsFrom ?: state.profile?.startMonth
    return if (from == null) "с начала плана" else "с " + monthFrom(from)
}

/**
 * Лист «Стратегия» (дизайн v4, экран 2): месяц начала, деньги месяца, что закрепить, сумма на цели,
 * досрочка. Поля пишут те же поля профиля, что и остальные листы: второго редактора нет.
 */
@Composable
fun StrategySheet(state: AppState, onClose: () -> Unit) {
    val profile = state.profile ?: return
    val engine = state.engine ?: return
    val month = state.currentMonth
    val road = engine.goalRoad
    val now = state.asOf.ym

    var monthText by remember { mutableStateOf(profile.goalsFrom?.let { monthTextOf(it) } ?: "") }
    var budgetText by remember {
        mutableStateOf(profile.goalMonthly.takeIf { it.v > 0L }?.let { rubText(it) } ?: "")
    }
    var dayText by remember { mutableStateOf(profile.prepayDay.toString()) }
    var side by remember {
        mutableStateOf(
            profile.allocSide ?: if (profile.fixedSideNow == FixedSide.LIFE) AllocSide.LIFE else AllocSide.GOALS,
        )
    }
    var growth by remember { mutableStateOf(profile.growth) }
    var effect by remember { mutableStateOf(profile.prepayEffect) }
    var problem by remember { mutableStateOf<String?>(null) }

    val incomes = month?.incomeSum ?: Kop(0)
    val must = month?.mustPay ?: Kop(0)
    val free = Kop((incomes.v - must.v).coerceAtLeast(0L))
    val life = month?.level ?: Kop(0)

    ExplainSheet("Стратегия", onClose) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Kit.BlockGap)) {
            KitTitle("С какого месяца")
            KitField(
                "Месяц",
                monthText,
                { text -> monthText = text; problem = null },
                placeholder = "как в плане",
                tag = "strategy-from",
            )
            KitLabel("Пишите так: 03.2027. Пусто значит с начала плана.")

            KitTitle("Деньги месяца")
            KitRow("Доходы", value = rubRoundText(incomes) + "\u00A0₽")
            KitRow("Обязательные", value = rubRoundText(must) + "\u00A0₽")
            KitRow("Свободно", value = rubRoundText(free) + "\u00A0₽")
            KitRow("Жизнь", value = rubRoundText(life) + "\u00A0₽")
            KitLabel("Обязательные считаются по платежам, которые вы ввели: кредиты, счета, карты, налоги.")

            KitTitle("Что закрепить")
            KitChipFlow {
                KitChip("На цели", side == AllocSide.GOALS, tag = "strategy-side-goals") { side = AllocSide.GOALS }
                KitChip("На жизнь", side == AllocSide.LIFE, tag = "strategy-side-life") { side = AllocSide.LIFE }
            }

            KitTitle("Сумма на цели в месяц")
            KitField(
                "Сумма",
                budgetText,
                { text -> budgetText = text; problem = null },
                unit = "₽",
                numeric = true,
                placeholder = rubRoundText(Kop((free.v - life.v).coerceAtLeast(0L))),
                tag = "strategy-budget",
            )
            KitLabel(
                if (side == AllocSide.LIFE) {
                    "На жизнь остаётся " + rubRoundText(life) + "\u00A0₽, остальное идёт на цели."
                } else {
                    "Цели получают свою сумму, на жизнь идёт остаток свободных денег."
                },
            )
            // Расчётная строка: что получится, если поле оставить пустым.
            road.months.firstOrNull { it.ym == now }?.let { m ->
                KitRow("по расчёту на цели", value = rubRoundText(m.budget) + "\u00A0₽")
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
            if (side == AllocSide.LIFE) {
                KitLabel("Когда закреплена жизнь, на цели и так идёт всё свободное: прирост не складывается с остатком.")
            }

            // Порядок ступеней на том же листе: он и есть стратегия, а не отдельная настройка.
            KitTitle("Порядок целей")
            val order = profile.goalOrderOn()
            order.forEachIndexed { index, key ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    DragHandle(stepTitleOf(state, key), index) { delta ->
                        move(state, order, index, delta)
                    }
                    KitLabel(stepTitleOf(state, key), Modifier.weight(1f))
                }
            }
            KitLabel("Тяните за ≡; с диктором откройте действия «Поднять выше» и «Опустить ниже». Первая ступень берёт сумму первой.")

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
                val from = if (monthText.isBlank()) null else parseMonthOf(monthText)
                if (monthText.isNotBlank() && from == null) {
                    problem = "Месяц не разобран: пишите 03.2027."
                    return@KitButton
                }
                if (from != null && from < profile.startMonth) {
                    problem = "Месяц начала не может быть раньше начала плана."
                    return@KitButton
                }
                if (budgetText.isNotBlank() && (parseRubText(budgetText) == null || budgetText.contains('-'))) {
                    problem = "Сумма на цели не разобрана: пишите 70 000 или 70000,50."
                    return@KitButton
                }
                val day = dayText.trim().toIntOrNull()
                if (day == null || day !in 1..31) {
                    problem = "День досрочки от 1 до 31."
                    return@KitButton
                }
                val budget = parseRubText(budgetText)?.takeIf { it.v > 0L }
                state.edit { p ->
                    p.copy(
                        goalsFrom = from,
                        goalsBudget = budget,
                        allocSide = side,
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

/** Месяц в виде 03.2027 из поля. */
internal fun monthTextOf(ym: YearMonth): String = ym.m.toString().padStart(2, '0') + "." + ym.y

/** Разбор месяца из поля: 03.2027, 3.2027, 03/2027. */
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
    val left = if (step.status == com.wolfpaw.consigliere.core.goal.GoalStatus.DONE) {
        ""
    } else {
        " · осталось " + rubRoundText(step.left) + " ₽"
    }
    // У очереди статус относится к очереди, а не ко всей карточке долгов: называем её словами.
    val head = if (key.startsWith("queue:")) "Очередь «" + step.title + "»: " else ""
    KitLabel(
        head + status + left,
        Modifier.testTag("goals-step-status").semantics { contentDescription = "Статус " + status },
        color = if (step.status == com.wolfpaw.consigliere.core.goal.GoalStatus.NOW) Kit.Accent else Kit.Muted,
    )
}

/** Месяц закрытия ступени по дороге: его показывает колонка дат. */
internal fun stepDate(state: AppState, key: String): YearMonth? =
    state.engine?.goalRoad?.step(key)?.closedAt

/** Кнопка «Добавить цель»: стоит всегда, даже когда цели уже есть (требование владельца). */
@Composable
internal fun AddGoalButton(onAdd: () -> Unit) {
    KitButton(
        "Добавить цель",
        Modifier.fillMaxWidth().testTag("goals-add"),
        fullWidth = true,
    ) { onAdd() }
}

/** Название месяца без заглавной: «декабрь 2026» под заголовком распределения. */
internal fun monthLower(m: Int): String = monthTitle(m).lowercase()
