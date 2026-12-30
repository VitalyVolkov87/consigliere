package com.wolfpaw.consigliere.ui.screens.goals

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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.finance.FinanceGoalRoad
import com.wolfpaw.consigliere.core.finance.FinanceGoalStatus
import com.wolfpaw.consigliere.core.finance.FinanceSnapshot
import com.wolfpaw.consigliere.core.model.Account
import com.wolfpaw.consigliere.core.model.Loan
import com.wolfpaw.consigliere.core.model.LoanId
import com.wolfpaw.consigliere.core.model.LoanQueue
import com.wolfpaw.consigliere.core.model.loansInDisplayOrder
import com.wolfpaw.consigliere.core.model.goalKeyExists
import com.wolfpaw.consigliere.core.model.goalOrderOn
import com.wolfpaw.consigliere.core.model.withGoalInFeed
import com.wolfpaw.consigliere.ui.AppState
import com.wolfpaw.consigliere.ui.kit.DragHandle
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

/**
 * Лист «Порядок целей»: активные ступени сверху вниз в порядке денег. Убрать ступень из ленты
 * можно действиями справа; добавить цель можно кнопкой «Добавить цель».
 *
 * Порядок это деньги: он задаёт, какая ступень берёт сумму на цели первой. Поэтому запись идёт
 * одним списком ключей `queue:<id>`, `goal:<id>`, `card:<id>`, `cushion`, `savings` в поле `goalOrder`.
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
    var actions by remember { mutableStateOf<String?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }

    if (queueEdit != null) {
        QueueForm(
            state = state,
            queue = queueEdit,
            onClose = { queueEdit = null },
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
                    KitTitle("Вне целей досрочного погашения")
                    KitLabel("Кредит вне цели в ленту не входит: его платёж идёт по графику в обязательных.")
                    unqueued.forEach { loan ->
                        // Остаток берётся у снимка на сегодня и до копейки: в профиле лежит число
                        // с прошлой сверки, а округление до рублей расходилось с карточкой кредита (`B-474`).
                        // У заблокированного снимка число не подставляется: оно неизвестно.
                        val left = loanLeftOn(state.financeSnapshot, loan)
                        MoneyRow(
                            label = loan.name,
                            value = if (left == null) "сумма не рассчитана" else rubText(left) + " ₽",
                            tag = "order-unqueued-" + loan.id.v,
                        )
                    }
                }
            }

            problem?.let { KitLabel(it, Modifier.fillMaxWidth().testTag("order-problem"), color = Kit.Danger) }
            KitButton("Добавить цель", Modifier.fillMaxWidth().testTag("order-add-goal"), fullWidth = true) {
                onAddGoal()
            }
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
        key == "cushion" -> "Подушка на " + profile.cushionMonths + " " + goalMonthsWord(profile.cushionMonths)
        key == "savings" -> "Накопления"
        key.startsWith("queue:") ->
            profile.loanQueues.firstOrNull { "queue:" + it.id == key }?.name ?: "Досрочное погашение"

        key.startsWith("card:") -> {
            val id = key.removePrefix("card:")
            val name = profile.accounts.firstOrNull { it.id.v == id }?.name ?: "кредитная карта"
            "Погашение долга: " + name
        }

        key.startsWith("goal:") -> {
            val id = key.removePrefix("goal:")
            profile.goals.firstOrNull { it.id.v == id }?.name ?: "Цель"
        }

        else -> key
    }
}

/** Подпись строки порядка числами: остаток на сегодня и дата закрытия по дороге. */
internal fun orderStepWords(road: FinanceGoalRoad?, key: String): String {
    val step = road?.step(key)
    if (step == null) return "пока не получает · дата не считается"
    if (step.kind == com.wolfpaw.consigliere.core.finance.FinanceGoalStepKind.CARD_DEBT && step.need.v <= 0L) {
        return "долга нет"
    }
    if (step.status == FinanceGoalStatus.DONE) return "набрано"
    val date = step.closedAt
        ?.let { "закроется в " + monthTitlePrepositional(it.m) + " " + it.y }
        ?: "дата не считается"
    return "осталось " + rubText(step.left) + " ₽ · " + date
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
                KitLabel(orderStepWords(state.financeSnapshot?.goalRoad, key))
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
 * Меню действий ступени: «Выше», «Ниже», «Кредиты цели» у цели досрочного погашения и «Убрать из ленты».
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
            KitLabel(orderStepWords(state.financeSnapshot?.goalRoad, key))
            if (index > 0) {
                KitRow("Выше", Modifier.testTag("order-action-up"), onClick = { move(state, order, index, -1) })
            }
            if (index >= 0 && index < order.lastIndex) {
                KitRow("Ниже", Modifier.testTag("order-action-down"), onClick = { move(state, order, index, 1) })
            }
            if (key.startsWith("queue:") && onQueue != null) {
                KitRow("Кредиты цели", Modifier.testTag("order-action-queue"), onClick = onQueue)
            }
            KitRow(
                "Убрать из ленты",
                Modifier.testTag("order-action-drop"),
                onClick = {
                    if (state.edit { p -> p.withGoalInFeed(key, false) } !is com.wolfpaw.consigliere.data.SaveOutcome.Failed) onClose()
                },
            )
        }
    }
}

/**
 * Остаток кредита на сегодня для листов цели (`B-474`): считает снимок, и до копейки.
 *
 * В профиле лежит остаток с прошлой сверки, а не на сегодня, и раньше он ещё округлялся до рублей:
 * карточка кредита показывала 840 121,91, а «Порядок целей» 887 807. У заблокированного снимка
 * или без кредита число неизвестно и не подменяется числом из профиля: экран пишет слова.
 */
internal fun loanLeftOn(snapshot: FinanceSnapshot?, loan: Loan): Kop? =
    snapshot?.takeUnless { it.blocked }?.loans?.firstOrNull { it.id == loan.id }?.balanceOn

/**
 * Форма цели «Досрочное погашение»: имя, список кредитов и порядок внутри (схема 59, `B-555`).
 *
 * Одну и ту же цель можно добавить в ленту несколько раз, каждый раз с другим списком кредитов.
 * Кредит входит только в одну такую цель: выбранный здесь, он переносится из другой. Своей суммы
 * в месяц у цели нет, деньги приходят из общей суммы на цели по порядку ленты.
 */
@Composable
internal fun QueueForm(state: AppState, queue: LoanQueue?, onClose: () -> Unit) {
    val profile = state.profile ?: return
    var name by remember(queue?.id) { mutableStateOf(queue?.name ?: "Досрочное погашение") }
    var picked by remember(queue?.id) { mutableStateOf(queue?.loans.orEmpty()) }
    var strategy by remember(queue?.id) { mutableStateOf(queue?.strategy) }
    var problem by remember { mutableStateOf<String?>(null) }
    val inFeed = queue != null && ("queue:" + queue.id) in profile.goalOrderOn()

    ExplainSheet(if (queue == null) "Новая цель досрочного погашения" else "Досрочное погашение", onClose) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Kit.BlockGap)) {
            if (queue != null) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    KitCheck(on = inFeed, tag = "queue-in-feed", talk = "Цель досрочного погашения в ленте") {
                        state.edit { p -> p.withGoalInFeed("queue:" + queue.id, !inFeed) }
                    }
                    KitLabel("В ленте", color = Kit.Text)
                }
            }
            KitField(
                "Название",
                name,
                { text -> name = text; problem = null },
                placeholder = "Досрочное погашение",
                tag = "queue-name",
            )
            if (profile.loans.isEmpty()) {
                KitLabel("Кредитов пока нет: они заводятся в «Данных».")
            }
            profile.loansInDisplayOrder().forEach { loan ->
                val other = profile.loanQueues.firstOrNull { q ->
                    q.id != queue?.id && loan.id in q.loans
                }
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    KitCheck(
                        on = loan.id in picked,
                        tag = "queue-loan-" + loan.id.v,
                        talk = "Кредит «" + loan.name + "» в цели",
                    ) {
                        picked = if (loan.id in picked) picked - loan.id else picked + loan.id
                        problem = null
                    }
                    Column(Modifier.weight(1f)) {
                        KitLabel(loan.name, color = Kit.Text)
                        val left = loanLeftOn(state.financeSnapshot, loan)
                        KitLabel(if (left == null) "остаток не рассчитан" else rubText(left) + " ₽ остаток")
                        if (other != null && loan.id !in picked) {
                            KitLabel("сейчас в цели «" + other.name + "»: при выборе перейдёт сюда")
                        }
                    }
                    if (loan.id in picked) {
                        val place = picked.indexOf(loan.id)
                        if (place > 0) {
                            KitQuietButton("Выше", Modifier.testTag("queue-loan-up-" + loan.id.v), description = "Поднять кредит в цели") {
                                picked = picked.toMutableList().also { it.remove(loan.id); it.add(place - 1, loan.id) }
                            }
                        }
                    }
                }
            }
            KitTitle("Порядок внутри цели")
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
            KitButton("Сохранить цель", Modifier.fillMaxWidth().testTag("queue-save"), fullWidth = true) {
                val title = name.trim()
                if (title.isEmpty()) {
                    problem = "Название цели не может быть пустым."
                    return@KitButton
                }
                if (picked.isEmpty()) {
                    problem = "Выберите хотя бы один кредит: без кредитов цель не нужна."
                    return@KitButton
                }
                val id = queue?.id ?: nextQueueId(profile.loanQueues)
                val next = LoanQueue(id, title, picked, monthly = null, strategy = strategy)
                val result = state.edit { p ->
                    // Кредит входит только в одну цель досрочного погашения: из других он уходит,
                    // а цель без единого кредита больше не показывается и удаляется.
                    val others = p.loanQueues.filterNot { it.id == id }.mapNotNull { q ->
                        if (q.loans.none { it in picked }) q else {
                            val rest = q.loans.filterNot { it in picked }
                            if (rest.isEmpty()) null else q.copy(loans = rest)
                        }
                    }
                    val updated = p.copy(loanQueues = others + next)
                    val withFeed = if (queue == null) updated.withGoalInFeed("queue:" + id, true) else updated
                    withFeed.copy(goalOrder = withFeed.goalOrder.filter { withFeed.goalKeyExists(it) })
                }
                if (result is com.wolfpaw.consigliere.data.SaveOutcome.Failed) problem = result.message else onClose()
            }
            if (queue != null) {
                KitButton(
                    "Удалить цель",
                    Modifier.fillMaxWidth().testTag("queue-delete"),
                    secondary = true,
                    fullWidth = true,
                ) {
                    val result = state.edit { p ->
                        p.copy(loanQueues = p.loanQueues.filterNot { it.id == queue.id })
                            .withGoalInFeed("queue:" + queue.id, false)
                    }
                    if (result is com.wolfpaw.consigliere.data.SaveOutcome.Failed) problem = result.message else onClose()
                }
                KitLabel("Кредиты остаются в «Данных»: они просто выходят из целей досрочного погашения.")
            }
        }
    }
}

/** Форма цели «Погашение долга кредитной карты»: выбор карты, долг станет нуждой ступени. */
@Composable
internal fun CardGoalForm(state: AppState, onClose: () -> Unit) {
    val profile = state.profile ?: return
    val cards = profile.accounts.filter { it.kind == Account.Kind.CREDIT_CARD }
    val active = profile.goalOrderOn().toSet()
    var picked by remember { mutableStateOf<String?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    val snapshot = state.financeSnapshot?.takeUnless { it.blocked }
    ExplainSheet("Погашение долга кредитной карты", onClose) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Kit.BlockGap)) {
            KitLabel("Из бюджета целей вы доплачиваете сверх минимального платежа, пока есть долг. Остаток бюджета переходит к следующей цели.")
            if (cards.isEmpty()) {
                KitLabel("Кредитных карт пока нет: они заводятся в «Данных».")
            }
            cards.forEach { acc ->
                val key = "card:" + acc.id.v
                val inFeed = key in active
                val debt = snapshot?.cards?.firstOrNull { it.id == acc.id }?.debt
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    KitCheck(
                        on = picked == acc.id.v && !inFeed,
                        tag = "card-goal-" + acc.id.v,
                        talk = "Кредитная карта «" + acc.name + "»",
                    ) {
                        if (!inFeed) {
                            picked = acc.id.v
                            problem = null
                        }
                    }
                    Column(Modifier.weight(1f).padding(start = 8.dp)) {
                        KitLabel(acc.name, color = Kit.Text)
                        KitLabel(
                            when {
                                inFeed -> "уже в целях"
                                debt != null -> "долг " + rubText(debt) + " ₽"
                                else -> "долг не рассчитан"
                            },
                        )
                    }
                }
            }
            problem?.let { KitLabel(it, Modifier.fillMaxWidth().testTag("card-goal-problem"), color = Kit.Danger) }
            KitButton("Сохранить цель", Modifier.fillMaxWidth().testTag("card-goal-save"), fullWidth = true) {
                val id = picked
                if (id == null) {
                    problem = "Выберите кредитную карту."
                    return@KitButton
                }
                val result = state.edit { p -> p.withGoalInFeed("card:" + id, true) }
                if (result is com.wolfpaw.consigliere.data.SaveOutcome.Failed) problem = result.message else onClose()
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
