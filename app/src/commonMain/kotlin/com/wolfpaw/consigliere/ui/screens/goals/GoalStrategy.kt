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

/**
 * Лист «Стратегия»: прирост суммы на цели, порядок целей, день и вид досрочки.
 *
 * Месяц начала и сумма на цели живут в одном месте: в карточке «Деньги месяца» на экране «Цели»
 * ([MonthMoneyCard]). Второго выбора месяца и суммы на этом листе нет: карточка уже знает месяц
 * и число, и «Закрепить сумму» пишет `goalsFrom` и `goalsBudget` с выбранного месяца
 * (слова владельца 16.12: «Почему внутри Выбрать стратегию еще один выбор месяца и суммы?»).
 *
 * Числа считает движок: лист пишет профиль и показывает готовые подписи вариантов.
 */
@Composable
fun StrategySheet(state: AppState, onClose: () -> Unit) {
    val profile = state.profile ?: return
    val order = profile.goalOrderOn()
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

    ExplainSheet("Стратегия", onClose) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Kit.BlockGap)) {
            KitLabel(
                "Сумма на цели и месяц начала задаются в «Деньгах месяца» на экране «Цели».",
                Modifier.fillMaxWidth().testTag("strategy-where"),
            )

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
                val day = dayText.trim().toIntOrNull()
                if (day == null || day !in 1..31) {
                    problem = "День досрочки от 1 до 31."
                    return@KitButton
                }
                state.edit { p ->
                    p.copy(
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
