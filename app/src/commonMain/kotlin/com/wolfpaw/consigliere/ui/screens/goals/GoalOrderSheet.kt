package com.wolfpaw.consigliere.ui.screens.goals

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.engine.Engine
import com.wolfpaw.consigliere.core.goal.GoalRoad
import com.wolfpaw.consigliere.core.goal.monthsWord
import com.wolfpaw.consigliere.core.model.Loan
import com.wolfpaw.consigliere.core.model.LoanId
import com.wolfpaw.consigliere.core.model.LoanQueue
import com.wolfpaw.consigliere.core.model.goalOrderOn
import com.wolfpaw.consigliere.ui.AppState
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitButton
import com.wolfpaw.consigliere.ui.kit.KitCard
import com.wolfpaw.consigliere.ui.kit.KitChip
import com.wolfpaw.consigliere.ui.kit.KitChipFlow
import com.wolfpaw.consigliere.ui.kit.KitCheck
import com.wolfpaw.consigliere.ui.kit.KitField
import com.wolfpaw.consigliere.ui.kit.KitLabel
import com.wolfpaw.consigliere.ui.kit.KitQuietButton
import com.wolfpaw.consigliere.ui.kit.KitRow
import com.wolfpaw.consigliere.ui.kit.KitTitle
import com.wolfpaw.consigliere.ui.kit.accessibleClick
import com.wolfpaw.consigliere.ui.kit.rubText
import com.wolfpaw.consigliere.ui.screens.money.ExplainSheet
import com.wolfpaw.consigliere.ui.screens.money.MoneyRow
import com.wolfpaw.consigliere.ui.screens.money.parseRubText
import com.wolfpaw.consigliere.ui.screens.money.monthTitlePrepositional
import kotlin.math.roundToInt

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
    var actions by remember { mutableStateOf<String?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }

    if (queueNew || queueEdit != null) {
        QueueForm(
            state = state,
            queue = queueEdit,
            onClose = { queueNew = false; queueEdit = null },
        )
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

    ExplainSheet("Порядок целей", onClose) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Kit.BlockGap)) {
            KitLabel("Деньги идут по порядку сверху вниз. Первая незакрытая ступень берёт сумму на цели. Тяните за ≡ или откройте действия справа.")
            order.forEachIndexed { index, stepKey ->
                key(stepKey) { OrderStepCard(state, stepKey, index, order) { actions = it } }
            }

            val unqueued = profile.loans.filter { loan -> profile.loanQueues.none { loan.id in it.loans } }
            if (unqueued.isNotEmpty()) {
                KitCard(Modifier.fillMaxWidth().testTag("order-unqueued")) {
                    KitTitle("Вне очереди")
                    KitLabel("Кредит вне очереди в цели не входит: его платёж считается в обязательных.")
                    unqueued.forEach { loan ->
                        // Остаток берётся у движка на сегодня и до копейки: в профиле лежит число
                        // с прошлой сверки, а округление до рублей расходилось с карточкой кредита (`B-474`).
                        val left = loanLeftOn(state.engine, loan, state.asOf)
                        MoneyRow(
                            label = loan.name,
                            value = rubText(left) + " ₽",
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

/**
 * Своя стратегия группы: ключ профиля и слова для чипа. null значит порядок состава.
 *
 * Ключи те же, что у общей стратегии досрочки (`rate`, `small`, `free`): одно правило, одни слова.
 */
internal data class QueueStrategyOption(val key: String?, val title: String)

internal val queueStrategyOptions: List<QueueStrategyOption> = listOf(
    QueueStrategyOption(null, "Как записаны"),
    QueueStrategyOption("rate", "Сначала дорогие"),
    QueueStrategyOption("small", "Сначала маленькие"),
    QueueStrategyOption("free", "Освободить платёж"),
)

/** Что значит выбранная стратегия группы: слова, а не только чип. */
internal fun queueStrategyHint(key: String?): String = when (key) {
    "rate" -> "Деньги идут кредиту с самой высокой ставкой, дальше по убыванию."
    "small" -> "Деньги идут меньшему долгу: быстрее видно закрытую строку."
    "free" -> "Деньги идут тому, кто быстрее освободит ежемесячный платёж."
    else -> "Деньги идут в порядке состава: сверху тот, кого гасим первым."
}

/** Та же стратегия для подписи карточки группы: короткая строка без заглавных. */
internal fun queueStrategyWords(key: String?): String = when (key) {
    "rate" -> "сначала дорогие"
    "small" -> "сначала маленькие"
    "free" -> "быстрее освободить платёж"
    else -> "порядок состава"
}

/** Ступень [index] на новом месте через [delta] шагов: за края списка не выходит. */
internal fun reorderSteps(order: List<String>, index: Int, delta: Int): List<String> {
    if (order.isEmpty()) return order
    val from = index.coerceIn(0, order.lastIndex)
    val to = (from + delta).coerceIn(0, order.lastIndex)
    if (to == from) return order
    val next = order.toMutableList()
    val step = next.removeAt(from)
    next.add(to, step)
    return next
}

/** Поменять две соседние ступени местами. */
internal fun move(state: AppState, order: List<String>, index: Int, delta: Int) {
    val next = reorderSteps(order, index, delta)
    if (next == order) return
    state.edit { p -> p.copy(goalOrder = next) }
}

/** Название ступени словами: очередь, подушка, своя цель или накопления. */
internal fun stepTitleOf(state: AppState, key: String): String {
    val profile = state.profile ?: return key
    return when {
        key == "cushion" -> "Подушка на " + profile.cushionMonths + " " + monthsWord(profile.cushionMonths)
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

/**
 * Сумма ступени в месяц: сколько она получает в первом месяце с деньгами.
 *
 * Своё ограничение ступени сильнее: у цели оно задаётся человеком, поэтому оно и называется.
 * У очереди кредитов и подушки ограничения нет, и тогда берётся первое вхождение дороги:
 * так человек видит, сколько ступень забирает сейчас, а не обещание.
 */
internal fun stepMonthlyOf(road: GoalRoad?, key: String): Kop? {
    val step = road?.step(key) ?: return null
    step.monthly?.let { return it }
    val first = road.months.firstOrNull { m -> m.moves.any { it.step == key } } ?: return null
    return Kop(first.moves.filter { it.step == key }.sumOf { it.amount.v })
}

/** Подпись строки порядка числами: сумма в месяц и дата закрытия. */
internal fun orderStepWords(road: GoalRoad?, key: String): String {
    val monthly = stepMonthlyOf(road, key)
    val money = if (monthly == null) "пока не получает" else rubText(monthly) + "\u00A0₽ в месяц"
    val date = road?.step(key)?.closedAt
        ?.let { "закроется в " + monthTitlePrepositional(it.m) + " " + it.y }
        ?: "дата не считается"
    return money + " · " + date
}

/**
 * Строка порядка целей (слова владельца 09.12, `B-413`): ручка ≡, название, сумма в месяц
 * и дата закрытия, справа меню действий.
 *
 * Название занимает всю середину строки и не прилипает к ручке или кнопке: справа стоит отдельное
 * место касания 48 dp. Тот же вид на листе «Порядок целей» и на листе «Стратегия»: второго
 * редактора порядка нет.
 */
@Composable
internal fun OrderStepCard(
    state: AppState,
    key: String,
    index: Int,
    order: List<String>,
    onActions: (String) -> Unit,
) {
    val title = stepTitleOf(state, key)
    val density = LocalDensity.current
    var cardHeight by remember { mutableStateOf(0) }
    val stepPx = if (cardHeight > 0) {
        cardHeight + with(density) { Kit.BlockGap.toPx() }
    } else {
        with(density) { 96.dp.toPx() }
    }
    KitCard(Modifier.fillMaxWidth().onSizeChanged { cardHeight = it.height }.testTag("order-step-" + index)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            DragHandle(title, index, stepPx) { delta -> move(state, order, index, delta) }
            Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
                KitTitle(title)
                KitLabel(orderStepWords(state.engine?.goalRoad, key))
            }
            Box(
                Modifier
                    .size(Kit.Touch)
                    .accessibleClick({ onActions(key) }, "Действия со ступенью «" + title + "»")
                    .testTag("order-menu-" + index),
                contentAlignment = Alignment.Center,
            ) {
                KitTitle("⋯", Modifier.clearAndSetSemantics { })
            }
        }
    }
}

/**
 * Меню действий ступени: «Выше», «Ниже», «Убрать из порядка» у цели и «Кредиты очереди» у очереди.
 *
 * Действия диктора те же: «Поднять выше» и «Опустить ниже» есть и на самой ручке.
 */
@Composable
internal fun StepActionsSheet(
    state: AppState,
    key: String,
    order: List<String>,
    onClose: () -> Unit,
    onQueue: (() -> Unit)? = null,
) {
    val index = order.indexOf(key)
    ExplainSheet("Действия", onClose) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Kit.BlockGap)) {
            KitTitle(stepTitleOf(state, key))
            KitLabel(orderStepWords(state.engine?.goalRoad, key))
            if (index > 0) {
                KitRow("Выше", Modifier.testTag("order-action-up"), onClick = { move(state, order, index, -1) })
            }
            if (index >= 0 && index < order.lastIndex) {
                KitRow("Ниже", Modifier.testTag("order-action-down"), onClick = { move(state, order, index, 1) })
            }
            when {
                key.startsWith("goal:") -> KitRow(
                    "Убрать из порядка",
                    Modifier.testTag("order-action-drop"),
                    onClick = {
                        state.edit { p ->
                            p.copy(goalOrder = order.filter { it != key })
                        }
                        onClose()
                    },
                )

                key.startsWith("queue:") -> if (onQueue != null) {
                    KitRow("Кредиты очереди", Modifier.testTag("order-action-queue"), onClick = onQueue)
                }

                key == "cushion" -> KitLabel("Подушка стоит в порядке всегда: её меняют срок и сумма.")
                key == "savings" -> KitLabel("Накопления стоят в порядке всегда: их настраивают в своём листе.")
            }
        }
    }
}

/**
 * Остаток кредита на сегодня для листов цели (`B-474`): считает движок, и до копейки.
 *
 * В профиле лежит остаток с прошлой сверки, а не на сегодня, и раньше он ещё округлялся до рублей:
 * карточка кредита показывала 840 121,91, а «Порядок целей» 887 807. Движка нет (профиль ещё
 * не посчитан) - остаётся число из профиля, чтобы экран не был пустым.
 */
internal fun loanLeftOn(engine: Engine?, loan: Loan, asOf: Date): Kop =
    engine?.loanBalanceOn(loan.id, asOf) ?: loan.balance

/**
 * Форма очереди: имя и кредиты галочками (дизайн v4, лист «Очередь кредитов»).
 *
 * Порядок кредитов внутри очереди это порядок галочек: кто выше, тот гасится первым.
 * Суммы считает движок, форма только пишет выбор.
 */
@Composable
internal fun QueueForm(state: AppState, queue: LoanQueue?, onClose: () -> Unit) {
    val profile = state.profile ?: return
    var name by remember(queue?.id) { mutableStateOf(queue?.name ?: "") }
    var picked by remember(queue?.id) { mutableStateOf(queue?.loans.orEmpty()) }
    // Своя сумма и своя стратегия группы (решение владельца 09.12, `B-403`).
    var monthlyText by remember(queue?.id) {
        mutableStateOf(queue?.monthly?.takeIf { it.v > 0L }?.let { rubText(it) } ?: "")
    }
    var strategy by remember(queue?.id) { mutableStateOf(queue?.strategy) }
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
                        // Остаток на сегодня до копейки: 840 121,91 вместо округлённых 887 807 (`B-474`).
                        val left = loanLeftOn(state.engine, loan, state.asOf)
                        KitLabel(rubText(left) + " ₽ остаток")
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
            KitTitle("Своя сумма в месяц")
            KitField(
                "Сумма",
                monthlyText,
                { text -> monthlyText = text; problem = null },
                unit = "₽",
                numeric = true,
                placeholder = "сколько даст дорога",
                tag = "queue-monthly",
            )
            KitLabel("Пусто значит группа берёт всё, что осталось до следующей ступени. Своя сумма режет группу: остаток месяца уходит следующей ступени, а не висит здесь.")
            KitTitle("Порядок внутри группы")
            KitChipFlow {
                queueStrategyOptions.forEach { option ->
                    KitChip(
                        option.title,
                        selected = strategy == option.key,
                        tag = "queue-strategy-" + (option.key ?: "composition"),
                    ) { strategy = option.key; problem = null }
                }
            }
            KitLabel(queueStrategyHint(strategy))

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
                if (monthlyText.isNotBlank() && (parseRubText(monthlyText) == null || monthlyText.contains('-'))) {
                    problem = "Сумма не разобрана: пишите 30 000 или 30000,50."
                    return@KitButton
                }
                val id = queue?.id ?: nextQueueId(profile.loanQueues)
                val monthly = parseRubText(monthlyText)?.takeIf { it.v > 0L }
                val next = LoanQueue(id, title, picked, monthly = monthly, strategy = strategy)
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
 * Тянуть можно вверх или вниз на несколько ступеней: смещение делится на шаг строки (высота
 * карточки плюс промежуток), и на отпускании ступень встаёт на новое место. Последний обработчик
 * берётся через [rememberUpdatedState]: после первой перестановки следующий жест двигает уже
 * новую ступень, а не прежнюю.
 */
@Composable
internal fun DragHandle(title: String, index: Int, stepPx: Float, onMove: (Int) -> Unit) {
    val latestOnMove by rememberUpdatedState(onMove)
    val latestStepPx by rememberUpdatedState(stepPx)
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
                        val steps = (offset / latestStepPx).roundToInt()
                        if (steps != 0) latestOnMove(steps)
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
