package com.wolfpaw.consigliere.ui.screens.goals

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.wolfpaw.consigliere.core.model.LoanId
import com.wolfpaw.consigliere.core.model.LoanQueue
import com.wolfpaw.consigliere.core.model.goalOrderOn
import com.wolfpaw.consigliere.ui.AppState
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitButton
import com.wolfpaw.consigliere.ui.kit.KitCard
import com.wolfpaw.consigliere.ui.kit.KitCheck
import com.wolfpaw.consigliere.ui.kit.KitField
import com.wolfpaw.consigliere.ui.kit.KitLabel
import com.wolfpaw.consigliere.ui.kit.KitQuietButton
import com.wolfpaw.consigliere.ui.kit.KitTitle
import com.wolfpaw.consigliere.ui.screens.money.ExplainSheet
import com.wolfpaw.consigliere.ui.screens.money.MoneyRow

/**
 * Лист «Порядок целей» (дизайн v4, экран 3): ступени сверху вниз, свои цели и очереди
 * добавляются и удаляются, подушка и накопления стоят всегда и только настраиваются.
 *
 * Порядок это деньги: он задаёт, какая ступень берёт сумму на цели первой. Поэтому запись идёт
 * одним списком ключей `queue:<id>`, `goal:<id>`, `cushion`, `savings` в поле `goalOrder`.
 */
@Composable
fun GoalOrderSheet(
    state: AppState,
    onClose: () -> Unit,
    onAddGoal: () -> Unit,
) {
    val profile = state.profile ?: return
    val order = profile.goalOrderOn()
    var queueEdit by remember { mutableStateOf<LoanQueue?>(null) }
    var queueNew by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }

    if (queueNew || queueEdit != null) {
        QueueForm(
            state = state,
            queue = queueEdit,
            onClose = { queueNew = false; queueEdit = null },
        )
        return
    }

    ExplainSheet("Порядок целей", onClose) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Kit.BlockGap)) {
            KitLabel("Деньги идут по порядку сверху вниз. Первая незакрытая ступень берёт сумму на цели. Тяните за ≡; с диктором откройте действия «Поднять выше» и «Опустить ниже».")
            order.forEachIndexed { index, key ->
                val title = stepTitleOf(state, key)
                val talk = stepTalkOf(state, key)
                KitCard(Modifier.fillMaxWidth().testTag("order-step-" + index)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        DragHandle(title, index) { delta -> move(state, order, index, delta) }
                        Column(Modifier.weight(1f)) {
                            KitTitle(title)
                            KitLabel(talk)
                        }
                    }
                    when {
                        key.startsWith("goal:") -> KitQuietButton(
                            "Убрать из порядка",
                            Modifier.testTag("order-drop-" + index),
                            description = "Убрать «" + title + "»: цель останется в «Данных»",
                        ) {
                            state.edit { p ->
                                p.copy(goalOrder = order.filter { it != key })
                            }
                        }

                        key.startsWith("queue:") -> KitQuietButton(
                            "Кредиты очереди",
                            Modifier.testTag("order-queue-" + index),
                            description = "Выбрать кредиты очереди «" + title + "»",
                        ) {
                            queueEdit = profile.loanQueues.firstOrNull { "queue:" + it.id == key }
                        }

                        key == "cushion" -> KitLabel("Подушка стоит в порядке всегда: её меняют срок и сумма.")
                        key == "savings" -> KitLabel("Накопления стоят в порядке всегда: их настраивают в своём листе.")
                    }
                }
            }

            val unqueued = profile.loans.filter { loan -> profile.loanQueues.none { loan.id in it.loans } }
            if (unqueued.isNotEmpty()) {
                KitCard(Modifier.fillMaxWidth().testTag("order-unqueued")) {
                    KitTitle("Вне очереди")
                    KitLabel("Кредит вне очереди в цели не входит: его платёж считается в обязательных.")
                    unqueued.forEach { loan ->
                        MoneyRow(
                            label = loan.name,
                            value = com.wolfpaw.consigliere.ui.kit.rubRoundText(loan.balance) + "\u00A0₽",
                            tag = "order-unqueued-" + loan.id.v,
                        )
                    }
                }
            }

            problem?.let { KitLabel(it, Modifier.fillMaxWidth().testTag("order-problem"), color = Kit.Danger) }
            KitButton("Добавить цель", Modifier.fillMaxWidth().testTag("order-add-goal"), fullWidth = true) {
                onAddGoal()
            }
            KitButton(
                "Очередь кредитов",
                Modifier.fillMaxWidth().testTag("order-add-queue"),
                secondary = true,
                fullWidth = true,
            ) { queueNew = true }
        }
    }
}

/** Поменять две соседние ступени местами. */
internal fun move(state: AppState, order: List<String>, index: Int, delta: Int) {
    if (order.isEmpty()) return
    val to = (index + delta).coerceIn(0, order.lastIndex)
    if (to == index) return
    val next = order.toMutableList()
    val step = next.removeAt(index)
    next.add(to, step)
    state.edit { p -> p.copy(goalOrder = next) }
}

/** Название ступени словами: очередь, подушка, своя цель или накопления. */
internal fun stepTitleOf(state: AppState, key: String): String {
    val profile = state.profile ?: return key
    return when {
        key == "cushion" -> "Подушка на " + profile.cushionMonths + " месяцев"
        key == "savings" -> "Накопления"
        key.startsWith("queue:") ->
            profile.loanQueues.firstOrNull { "queue:" + it.id == key }?.name ?: "Очередь кредитов"

        key.startsWith("goal:") -> {
            val id = key.removePrefix("goal:")
            profile.goals.firstOrNull { it.id.v == id }?.name ?: "Цель"
        }

        else -> key
    }
}

/** Подпись ступени для диктора и экрана: что в ней и в каком она статусе. */
internal fun stepTalkOf(state: AppState, key: String): String {
    val engine = state.engine
    val step = engine?.goalRoad?.step(key)
    val status = when (step?.status) {
        null -> "в очереди"
        com.wolfpaw.consigliere.core.goal.GoalStatus.NOW -> "сейчас"
        com.wolfpaw.consigliere.core.goal.GoalStatus.QUEUED -> "в очереди"
        com.wolfpaw.consigliere.core.goal.GoalStatus.DONE -> "набрано"
    }
    val left = step?.let { com.wolfpaw.consigliere.ui.kit.rubRoundText(it.left) + "\u00A0₽" } ?: "без расчёта"
    return status + ", осталось " + left
}

/**
 * Форма очереди: имя и кредиты галочками (дизайн v4, лист «Очередь кредитов»).
 *
 * Порядок кредитов внутри очереди это порядок галочек: кто выше, тот гасится первым.
 * Суммы считает движок, форма только пишет выбор.
 */
@Composable
private fun QueueForm(state: AppState, queue: LoanQueue?, onClose: () -> Unit) {
    val profile = state.profile ?: return
    var name by remember(queue?.id) { mutableStateOf(queue?.name ?: "") }
    var picked by remember(queue?.id) { mutableStateOf(queue?.loans.orEmpty()) }
    var problem by remember { mutableStateOf<String?>(null) }

    ExplainSheet(if (queue == null) "Новая очередь" else "Очередь кредитов", onClose) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Kit.BlockGap)) {
            KitField(
                "Название",
                name,
                { text -> name = text; problem = null },
                placeholder = "Потребительские кредиты",
                tag = "queue-name",
            )
            if (profile.loans.isEmpty()) {
                KitLabel("Кредитов пока нет: они заводятся в «Данных».")
            }
            profile.loans.forEach { loan ->
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    KitCheck(
                        on = loan.id in picked,
                        tag = "queue-loan-" + loan.id.v,
                        talk = "Кредит «" + loan.name + "» в очереди",
                    ) {
                        picked = if (loan.id in picked) picked - loan.id else picked + loan.id
                        problem = null
                    }
                    Column(Modifier.weight(1f)) {
                        KitLabel(loan.name, color = Kit.Text)
                        KitLabel(com.wolfpaw.consigliere.ui.kit.rubRoundText(loan.balance) + "\u00A0₽ остаток")
                    }
                    if (loan.id in picked) {
                        val place = picked.indexOf(loan.id)
                        if (place > 0) {
                            KitQuietButton("Выше", Modifier.testTag("queue-loan-up-" + loan.id.v), description = "Поднять кредит в очереди") {
                                picked = picked.toMutableList().also { it.remove(loan.id); it.add(place - 1, loan.id) }
                            }
                        }
                    }
                }
            }
            problem?.let { KitLabel(it, Modifier.fillMaxWidth().testTag("queue-problem"), color = Kit.Danger) }
            KitButton("Сохранить очередь", Modifier.fillMaxWidth().testTag("queue-save"), fullWidth = true) {
                val title = name.trim()
                if (title.isEmpty()) {
                    problem = "Название очереди не может быть пустым."
                    return@KitButton
                }
                if (picked.isEmpty()) {
                    problem = "Выберите хотя бы один кредит: пустая очередь не показывается."
                    return@KitButton
                }
                val id = queue?.id ?: nextQueueId(profile.loanQueues)
                val next = LoanQueue(id, title, picked)
                state.edit { p ->
                    val others = p.loanQueues.filterNot { it.id == id }
                    val queues = others + next
                    // Новая очередь встаёт в конец порядка, а не в начало: человек сам поднимет её выше.
                    val order = p.goalOrderOn().let { list ->
                        if ("queue:" + id in list) list else list + ("queue:" + id)
                    }
                    p.copy(loanQueues = queues, goalOrder = order)
                }
                onClose()
            }
            if (queue != null) {
                KitButton(
                    "Удалить очередь",
                    Modifier.fillMaxWidth().testTag("queue-delete"),
                    secondary = true,
                    fullWidth = true,
                ) {
                    state.edit { p ->
                        p.copy(
                            loanQueues = p.loanQueues.filterNot { it.id == queue.id },
                            goalOrder = p.goalOrder.filterNot { it == "queue:" + queue.id },
                        )
                    }
                    onClose()
                }
                KitLabel("Кредиты остаются в «Данных»: они просто выходят из целей.")
            }
        }
    }
}

/** Ключ новой очереди: первый свободный номер. */
internal fun nextQueueId(queues: List<LoanQueue>): String {
    var n = queues.size + 1
    while (queues.any { it.id == "q" + n }) n++
    return "q" + n
}

/** Кредит по ключу очереди: нужен экрану, чтобы показать состав ступени. */
internal fun loansOfQueue(loans: List<LoanId>, queue: LoanQueue): List<LoanId> =
    queue.loans.filter { it in loans }

/**
 * Ручка перетаскивания ступени (`B-363`): ≡ слева от названия.
 *
 * Тянуть можно вверх или вниз на несколько ступеней: смещение делится на высоту шага,
 * и на отпускании ступень встаёт на новое место. Диктором те же два действия доступны
 * из меню действий: «Поднять выше» и «Опустить ниже».
 */
@Composable
internal fun DragHandle(title: String, index: Int, onMove: (Int) -> Unit) {
    val density = LocalDensity.current
    val stepPx = with(density) { 56.dp.toPx() }
    var dragging by remember { mutableStateOf(false) }
    var offset by remember { mutableStateOf(0f) }
    Box(
        Modifier
            .size(Kit.Touch)
            .background(if (dragging) Kit.Selected else Kit.Surface)
            .testTag("order-handle-" + index)
            .semantics {
                contentDescription = "Перетащить «" + title + "»: выше или ниже"
                customActions = listOf(
                    CustomAccessibilityAction("Поднять выше") { onMove(-1); true },
                    CustomAccessibilityAction("Опустить ниже") { onMove(1); true },
                )
            }
            .pointerInput(index) {
                detectDragGestures(
                    onDragStart = { dragging = true; offset = 0f },
                    onDrag = { change, amount ->
                        change.consume()
                        offset += amount.y
                    },
                    onDragEnd = {
                        dragging = false
                        val steps = (offset / stepPx).toInt()
                        if (steps != 0) onMove(steps)
                        offset = 0f
                    },
                    onDragCancel = { dragging = false; offset = 0f },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        KitTitle("≡", Modifier.clearAndSetSemantics { })
    }
}
