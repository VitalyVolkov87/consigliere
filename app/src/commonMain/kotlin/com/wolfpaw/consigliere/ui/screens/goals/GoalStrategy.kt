package com.wolfpaw.consigliere.ui.screens.goals

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.finance.FinanceGoalStatus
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
import com.wolfpaw.consigliere.ui.kit.KitLabel
import com.wolfpaw.consigliere.ui.kit.KitTitle
import com.wolfpaw.consigliere.ui.kit.rubText
import com.wolfpaw.consigliere.ui.screens.money.ExplainSheet

/** Прирост настраивается вместе с первым месяцем и суммой. */
@Composable
internal fun GrowthChoice(growth: GoalGrowth, choose: (GoalGrowth) -> Unit) {
    KitLabel("Когда увеличивать взнос", color = Kit.Text)
    KitChipFlow {
        KitChip("Не увеличивать", growth == GoalGrowth.NONE, tag = "strategy-growth-none") {
            choose(GoalGrowth.NONE)
        }
        KitChip("Освободившиеся платежи", growth == GoalGrowth.FREED, tag = "strategy-growth-freed") {
            choose(GoalGrowth.FREED)
        }
        KitChip("После закрытия кредита", growth == GoalGrowth.AFTER_CLOSE, tag = "strategy-growth-close") {
            choose(GoalGrowth.AFTER_CLOSE)
        }
    }
    KitLabel(
        when (growth) {
            GoalGrowth.NONE -> "Взнос каждый месяц одинаковый."
            GoalGrowth.FREED -> "К взносу добавляется разница между исходными и фактическими платежами по кредитам, и она остаётся в нём и дальше."
            GoalGrowth.AFTER_CLOSE -> "Со следующего месяца платёж погашенного кредита прибавляется ко всем дальнейшим взносам."
        },
    )
}

@Composable
fun StrategySheet(state: AppState, onClose: () -> Unit) {
    val profile = state.profile ?: return
    val order = profile.goalOrderOn()
    var dayText by remember { mutableStateOf(profile.prepayDay.toString()) }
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

    ExplainSheet("Стратегия", onClose) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Kit.BlockGap)) {
            KitLabel(
                "Начало, сумму и увеличение взноса можно изменить в «Плане взносов» на экране «Цели».",
                Modifier.fillMaxWidth().testTag("strategy-where"),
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
                val day = dayText.trim().toIntOrNull()
                if (day == null || day !in 1..31) {
                    problem = "День досрочки от 1 до 31."
                    return@KitButton
                }
                val outcome = state.edit { p ->
                    p.copy(
                        prepayDay = day,
                        prepayEffect = effect,
                    )
                }
                if (outcome is com.wolfpaw.consigliere.data.SaveOutcome.Failed) problem = outcome.message else onClose()
            }
        }
    }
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
    val step = state.financeSnapshot?.goalRoad?.step(key) ?: return
    val status = when (step.status) {
        FinanceGoalStatus.NOW -> "сейчас"
        FinanceGoalStatus.QUEUED -> "в очереди"
        FinanceGoalStatus.DONE -> "набрано"
    }
    val left = if (step.status == FinanceGoalStatus.DONE) "" else " · осталось " + rubText(step.left) + " ₽"
    val head = if (key.startsWith("queue:")) "Цель «" + step.title + "»: " else ""
    KitLabel(
        head + status + left,
        Modifier.testTag("goals-step-status").semantics { contentDescription = "Статус " + status },
        color = if (step.status == FinanceGoalStatus.NOW) Kit.Accent else Kit.Muted,
    )
}

/** Месяц закрытия ступени по дороге: его показывает колонка дат. */
internal fun stepDate(state: AppState, key: String): YearMonth? =
    state.financeSnapshot?.goalRoad?.step(key)?.closedAt

/** Кнопка «Добавить цель»: стоит всегда, когда цели уже есть (требование владельца). */
@Composable
internal fun AddGoalButton(onAdd: () -> Unit) {
    KitButton(
        "Добавить цель",
        Modifier.fillMaxWidth().testTag("goals-add"),
        fullWidth = true,
    ) { onAdd() }
}
