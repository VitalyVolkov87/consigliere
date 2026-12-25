package com.wolfpaw.consigliere.ui.screens.money

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitButton
import com.wolfpaw.consigliere.ui.kit.KitCard
import com.wolfpaw.consigliere.ui.kit.KitEmpty
import com.wolfpaw.consigliere.ui.kit.KitIcon
import com.wolfpaw.consigliere.ui.kit.KitIconView
import com.wolfpaw.consigliere.ui.kit.KitLabel
import com.wolfpaw.consigliere.ui.kit.KitQuietButton
import com.wolfpaw.consigliere.ui.kit.KitRow
import com.wolfpaw.consigliere.ui.kit.KitText
import com.wolfpaw.consigliere.ui.kit.KitTitle
import com.wolfpaw.consigliere.ui.kit.KitType
import com.wolfpaw.consigliere.ui.kit.countWord

/**
 * Блок «Что сделать» по ТЗ 2.0, §11.1.5 и U01.
 *
 * Экран ничего не считает и не форматирует деньги: суммы, даты и пояснения приходят готовыми
 * строками в [FinanceActionCard]. Источник суммы у действия один, это [FinanceActionCard.amountText].
 * Выбор порядка, показ первых трёх действий, сворачивание остальных и озвучивание делает
 * этот файл. Состояния загрузки и ошибки не подставляют нули: без готовых данных сумм нет.
 */

/** Тон карточки. Цвет всегда продублирован видимым текстом статуса и значком. */
enum class FinanceActionTone { NEUTRAL, GOOD, ATTENTION, DANGER }

/**
 * Вид дела. Порядок объявления это приоритет показа по §11.1.5:
 * сначала риск просрочки, затем пополнения, ручные платежи, перенос, льгота и
 * обеспеченные списания. Старые виды сохранены на прежних местах.
 */
enum class FinanceActionKind {
    OVERDUE_RISK,
    TOP_UP,
    MANUAL_PAYMENT,
    PAY_MANUAL,
    CHECK_PAYMENT,
    PAY_WITH_TOP_UP,
    MOVE_EARLIER,
    LEAVE,
    GRACE,
    SECURED_WRITEOFF,
    ALREADY_TRANSFERRED,
}

/**
 * Одна готовая карточка действия. [amountText], [dateText], [detailText] и [statusText] уже
 * отформатированы снаружи. [id] должен быть устойчивым: из него строятся testTag карточки
 * и её кнопок. [amountTalk] это та же сумма словами для диктора, вместе с валютой; по умолчанию
 * равна [amountText].
 */
data class FinanceActionCard(
    val id: String,
    val kind: FinanceActionKind,
    val title: String,
    val amountText: String,
    val dateText: String,
    val detailText: String = "",
    /** Короткий статус. Пустая строка значит «взять название вида из [financeKindLabel]». */
    val statusText: String = "",
    val tone: FinanceActionTone = FinanceActionTone.NEUTRAL,
    val amountTalk: String = amountText,
    /**
     * Напоминание можно закрыть: это только скрывает карточку, а не платёж.
     * У риска, перевода и обеспеченного списания кнопки закрытия нет.
     */
    val dismissible: Boolean = false,
)

/** Название вида действия для строки статуса и для диктора. */
fun financeKindLabel(kind: FinanceActionKind): String = when (kind) {
    FinanceActionKind.OVERDUE_RISK -> "Риск просрочки"
    FinanceActionKind.TOP_UP -> "Пополнить счёт"
    FinanceActionKind.MANUAL_PAYMENT -> "Оплатить вручную"
    FinanceActionKind.PAY_MANUAL -> "Оплатить вручную"
    FinanceActionKind.CHECK_PAYMENT -> "Проверить оплату"
    FinanceActionKind.PAY_WITH_TOP_UP -> "Оплатить с пополнением"
    FinanceActionKind.MOVE_EARLIER -> "Перенести перевод"
    FinanceActionKind.LEAVE -> "Оставить на счёте"
    FinanceActionKind.GRACE -> "Льгота по карте"
    FinanceActionKind.SECURED_WRITEOFF -> "Обеспеченное списание"
    FinanceActionKind.ALREADY_TRANSFERRED -> "Уже переведено"
}

/** Верхняя строка блока: остаток, превышение или нехватка на счетах. Строки готовые. */
data class FinanceActionsHeadline(
    val labelText: String,
    val amountText: String,
    val noteText: String = "",
    val tone: FinanceActionTone = FinanceActionTone.NEUTRAL,
)

/** Вид состояния денег, для которого [financeBudgetHeadline] даёт готовую подпись и тон. */
enum class FinanceBudgetKind { LEFT, ZERO, OVER, NO_MONEY }

/**
 * Готовая шапка для состояний §11: есть остаток, ровно ноль, превышение, нет денег на счетах.
 *
 * [amountText] приходит снаружи уже с валютой. Для [FinanceBudgetKind.ZERO] экран сам ставит «0 ₽»
 * и не берёт переданную сумму: ноль показывается только тогда, когда дефицита в копейках нет.
 * Для [FinanceBudgetKind.ZERO] пустое [noteText] заменяется на «Бюджет месяца израсходован».
 */
fun financeBudgetHeadline(
    kind: FinanceBudgetKind,
    amountText: String = "",
    noteText: String = "",
): FinanceActionsHeadline = when (kind) {
    FinanceBudgetKind.LEFT -> FinanceActionsHeadline(
        labelText = "Остаток до аванса",
        amountText = amountText,
        noteText = noteText,
        tone = FinanceActionTone.GOOD,
    )
    FinanceBudgetKind.ZERO -> FinanceActionsHeadline(
        labelText = "Остаток до аванса",
        amountText = "0 ₽",
        noteText = noteText.ifBlank { "Бюджет месяца израсходован" },
        tone = FinanceActionTone.ATTENTION,
    )
    FinanceBudgetKind.OVER -> FinanceActionsHeadline(
        labelText = "Превышение бюджета",
        amountText = amountText,
        noteText = noteText,
        tone = FinanceActionTone.DANGER,
    )
    FinanceBudgetKind.NO_MONEY -> FinanceActionsHeadline(
        labelText = "На счетах не хватает",
        amountText = amountText,
        noteText = noteText,
        tone = FinanceActionTone.DANGER,
    )
}

/** Сколько действий показывается на первом экране блока. Остальные открываются по ссылке. */
const val Finance_FIRST_ACTIONS: Int = 3

/**
 * Первые действия для первого экрана: по приоритету вида, внутри вида в порядке входа.
 * Обеспеченные списания в выбор не входят: они всегда живут в отдельном свёрнутом блоке.
 * Это чистая функция, денег она не считает.
 */
fun financeFirstActions(cards: List<FinanceActionCard>, limit: Int = Finance_FIRST_ACTIONS): List<FinanceActionCard> {
    if (limit <= 0) return emptyList()
    return cards
        .filter { it.kind != FinanceActionKind.SECURED_WRITEOFF }
        .sortedBy { it.kind.ordinal }
        .take(limit)
}

/** Что слышит диктор о карточке: статус, название, сумма с периодом и пояснение. */
fun financeCardTalk(card: FinanceActionCard): String {
    val status = card.statusText.ifBlank { financeKindLabel(card.kind) }
    val parts = mutableListOf(status, card.title, card.amountTalk + ", " + card.dateText)
    if (card.detailText.isNotBlank()) parts += card.detailText
    return parts.joinToString(". ")
}

/** Подпись диктора для кнопки [label] в карточке [card]. Сумма и дата входят в неё. */
fun financeActionTalk(label: String, card: FinanceActionCard): String = label + ". " + financeCardTalk(card)

/** Готовое содержимое блока: шапка и карточки действий. */
data class FinanceActionsContent(
    val headline: FinanceActionsHeadline? = null,
    val cards: List<FinanceActionCard> = emptyList(),
)

/** Состояние данных блока. Только [Ready] и последний удачный расчёт [Error.lastGood] несут суммы. */
sealed interface FinanceActionsState {
    /** Идёт расчёт: показываем ожидание, а не нули. */
    data object Loading : FinanceActionsState

    /**
     * Расчёт не обновился. [message] уже готовая фраза для человека.
     * Если был [lastGood], он показывается ниже с пометкой времени [lastGoodAtText].
     */
    data class Error(
        val message: String,
        val lastGood: FinanceActionsContent? = null,
        val lastGoodAtText: String = "",
    ) : FinanceActionsState {
        init {
            require(message.isNotBlank()) { "У ошибки должна быть готовая фраза для человека" }
            require(lastGood == null || lastGoodAtText.isNotBlank()) {
                "Последний удачный расчёт показывается только с пометкой времени"
            }
        }
    }

    /** Готовые данные. Пустой список карточек означает «сейчас ничего делать не нужно». */
    data class Ready(val content: FinanceActionsContent) : FinanceActionsState
}

/**
 * Колбэки блока. По умолчанию пустые: подключение задаёт свои. Банковских операций экран
 * не выполняет и ничего не сохраняет.
 */
data class FinanceActionsCallbacks(
    val onTopUp: (FinanceActionCard) -> Unit = {},
    val onScheduleTopUp: (FinanceActionCard) -> Unit = {},
    /** «Запланировать перевод» по SCHEDULE-варианту. По умолчанию работает прежний лист. */
    val onScheduleTransfer: (FinanceActionCard) -> Unit = onScheduleTopUp,
    val onAlreadyPaid: (FinanceActionCard) -> Unit = {},
    val onPostpone: (FinanceActionCard) -> Unit = {},
    val onEdit: (FinanceActionCard) -> Unit = {},
    val onCheckGrace: (FinanceActionCard) -> Unit = {},
    val onPayManual: (FinanceActionCard) -> Unit = {},
    val onCheckPayment: (FinanceActionCard) -> Unit = {},
    val onMoveEarlier: (FinanceActionCard) -> Unit = {},
    val onRetry: () -> Unit = {},
    /** «Скрыть напоминание»: закрытие не платит и не пишет профиль, его делает [MoneyScreen]. */
    val onDismiss: (FinanceActionCard) -> Unit = {},
)

/**
 * Блок «Что сделать» без своей прокрутки: вставляется в ленту «Денег».
 *
 * Показывает шапку, до трёх действий по приоритету, ссылку на остальные действия и свёрнутый
 * список обеспеченных списаний. Кнопки карточек: пополнение («Пополнить», «Запланировать»),
 * ручной платёж («Уже оплатил», «Перенести», «Изменить»), льгота («Проверить льготу»).
 * Риск просрочки информационный: его закрывает карточка пополнения.
 */
@Composable
fun FinanceActionsBlock(
    state: FinanceActionsState,
    callbacks: FinanceActionsCallbacks = FinanceActionsCallbacks(),
    modifier: Modifier = Modifier,
) {
    var showAll by rememberSaveable { mutableStateOf(false) }
    var securedOpen by rememberSaveable { mutableStateOf(false) }
    Column(
        modifier.fillMaxWidth().testTag("finance-actions-block"),
        verticalArrangement = Arrangement.spacedBy(Kit.BlockGap),
    ) {
        KitTitle("Что сделать", Modifier.testTag("finance-actions-title"))
        when (state) {
            FinanceActionsState.Loading -> FinanceActionsLoading()
            is FinanceActionsState.Error -> {
                FinanceActionsError(state, callbacks)
                state.lastGood?.let { last ->
                    FinanceActionsBody(
                        content = last,
                        callbacks = callbacks,
                        showAll = showAll,
                        onToggleAll = { showAll = !showAll },
                        securedOpen = securedOpen,
                        onToggleSecured = { securedOpen = !securedOpen },
                    )
                }
            }
            is FinanceActionsState.Ready -> FinanceActionsBody(
                content = state.content,
                callbacks = callbacks,
                showAll = showAll,
                onToggleAll = { showAll = !showAll },
                securedOpen = securedOpen,
                onToggleSecured = { securedOpen = !securedOpen },
            )
        }
    }
}

/**
 * Тот же блок отдельным экраном: поля 12 dp и вертикальная прокрутка.
 * Для листа 0.9 или отдельного маршрута; на «Деньгах» достаточно [FinanceActionsBlock].
 */
@Composable
fun FinanceActionsScreen(
    state: FinanceActionsState,
    callbacks: FinanceActionsCallbacks = FinanceActionsCallbacks(),
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(Kit.ScreenPad)
            .testTag("finance-actions-screen"),
        verticalArrangement = Arrangement.spacedBy(Kit.BlockGap),
    ) {
        FinanceActionsBlock(state = state, callbacks = callbacks)
    }
}

@Composable
private fun FinanceActionsLoading() {
    KitCard(modifier = Modifier.testTag("finance-actions-loading")) {
        FinanceToneLine("Считаю, что сделать", FinanceActionTone.NEUTRAL)
        KitLabel("Суммы появятся после расчёта.")
    }
}

@Composable
private fun FinanceActionsError(error: FinanceActionsState.Error, callbacks: FinanceActionsCallbacks) {
    val stale = error.lastGood != null
    KitCard(
        modifier = Modifier.testTag("finance-actions-error"),
        tint = if (stale) Kit.Surface else Kit.ErrorBg,
    ) {
        FinanceToneLine("Расчёт не обновился", FinanceActionTone.DANGER)
        KitText(error.message, color = Kit.Text, size = KitType.Label, lineHeight = KitType.NoteLine)
        if (stale) {
            KitLabel(
                "Ниже последний удачный расчёт на " + error.lastGoodAtText +
                    ". Он мог устареть: суммы могли измениться.",
            )
        }
        FinanceActionButton(
            text = "Повторить",
            tag = "finance-actions-retry",
            description = "Повторить расчёт",
            fullWidth = true,
            secondary = stale,
        ) { callbacks.onRetry() }
    }
}

@Composable
private fun FinanceActionsBody(
    content: FinanceActionsContent,
    callbacks: FinanceActionsCallbacks,
    showAll: Boolean,
    onToggleAll: () -> Unit,
    securedOpen: Boolean,
    onToggleSecured: () -> Unit,
) {
    content.headline?.let { FinanceHeadlineCard(it) }
    val actionable = content.cards.filter { it.kind != FinanceActionKind.SECURED_WRITEOFF }
    val secured = content.cards.filter { it.kind == FinanceActionKind.SECURED_WRITEOFF }
    if (actionable.isEmpty() && secured.isEmpty()) {
        KitCard(modifier = Modifier.testTag("finance-actions-empty")) {
            KitEmpty("Сейчас ничего делать не нужно")
        }
        return
    }
    val visible = if (showAll) actionable else financeFirstActions(actionable)
    if (visible.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(Kit.BlockGap)) {
            visible.forEach { card -> FinanceActionCardView(card, callbacks) }
        }
    }
    if (actionable.size > Finance_FIRST_ACTIONS) {
        val rest = actionable.size - visible.size
        val noun = countWord(rest, "действие", "действия", "действий")
        val text = if (showAll) "Свернуть" else "Ещё " + rest + " " + noun
        val talk = if (showAll) {
            "Свернуть список действий"
        } else {
            "Показать ещё " + rest + " " + noun
        }
        FinanceActionQuietButton(
            text = text,
            tag = "finance-actions-more",
            description = talk,
        ) { onToggleAll() }
    }
    if (secured.isNotEmpty()) {
        val title = "Обеспеченные списания: " + secured.size
        val talk = title + if (securedOpen) ". Свернуть." else ". Раскрыть."
        FinanceActionQuietButton(
            text = title,
            tag = "finance-actions-secured-toggle",
            description = talk,
        ) { onToggleSecured() }
        if (securedOpen) {
            KitCard(modifier = Modifier.testTag("finance-secured-list")) {
                secured.forEach { card ->
                    KitRow(
                        label = card.dateText + " · " + card.title,
                        modifier = Modifier.testTag("finance-secured-" + card.id),
                        value = card.amountText,
                        wide = true,
                    )
                    if (card.detailText.isNotBlank()) {
                        KitLabel(card.detailText)
                    }
                }
            }
        }
    }
}

@Composable
private fun FinanceHeadlineCard(headline: FinanceActionsHeadline) {
    KitCard(
        modifier = Modifier.testTag("finance-actions-headline"),
        tint = financeToneTint(headline.tone),
    ) {
        val talk = buildList {
            add(headline.labelText)
            add(headline.amountText)
            if (headline.noteText.isNotBlank()) add(headline.noteText)
        }.joinToString(". ")
        Column(
            Modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = talk },
            verticalArrangement = Arrangement.spacedBy(Kit.Space8),
        ) {
            FinanceToneLine(headline.labelText, headline.tone)
            KitText(
                text = headline.amountText,
                color = Kit.Text,
                size = KitType.Number,
                weight = FontWeight.SemiBold,
                lineHeight = 40f,
            )
            if (headline.noteText.isNotBlank()) {
                KitText(
                    text = headline.noteText,
                    color = Kit.Soft,
                    size = KitType.Label,
                    lineHeight = KitType.NoteLine,
                )
            }
        }
    }
}

@Composable
private fun FinanceActionCardView(card: FinanceActionCard, callbacks: FinanceActionsCallbacks) {
    val status = card.statusText.ifBlank { financeKindLabel(card.kind) }
    KitCard(
        modifier = Modifier.testTag("finance-action-" + card.id),
        tint = financeToneTint(card.tone),
    ) {
        Column(
            Modifier.fillMaxWidth().semantics(mergeDescendants = true) {
                contentDescription = financeCardTalk(card)
            },
            verticalArrangement = Arrangement.spacedBy(Kit.Space8),
        ) {
            FinanceToneLine(status, card.tone)
            KitText(
                text = card.title,
                color = Kit.Text,
                size = KitType.Title,
                weight = FontWeight.SemiBold,
                lineHeight = KitType.Big,
            )
            KitText(
                text = card.amountText,
                color = Kit.Text,
                size = KitType.Big,
                weight = FontWeight.SemiBold,
                lineHeight = KitType.Number,
            )
            KitText(
                text = card.dateText,
                color = Kit.Muted,
                size = KitType.Label,
                lineHeight = KitType.NoteLine,
            )
            if (card.detailText.isNotBlank()) {
                KitText(
                    text = card.detailText,
                    color = Kit.Soft,
                    size = KitType.Label,
                    lineHeight = KitType.NoteLine,
                )
            }
        }
        FinanceActionButtons(card, callbacks)
    }
}

/**
 * Кнопки карточки. Все идут одной колонкой: на 320 dp и при шрифте 200% пары не встают,
 * а сумма и дата никогда не делят строку с кнопкой.
 */
@Composable
private fun FinanceActionButtons(card: FinanceActionCard, callbacks: FinanceActionsCallbacks) {
    when (card.kind) {
        FinanceActionKind.OVERDUE_RISK, FinanceActionKind.SECURED_WRITEOFF,
        FinanceActionKind.LEAVE, FinanceActionKind.ALREADY_TRANSFERRED -> Unit
        FinanceActionKind.TOP_UP -> Column(verticalArrangement = Arrangement.spacedBy(Kit.Space8)) {
            FinanceActionButton(
                text = "Пополнить",
                tag = "finance-action-" + card.id + "-topup",
                description = financeActionTalk("Пополнить", card),
                fullWidth = true,
            ) { callbacks.onTopUp(card) }
            FinanceActionButton(
                text = "Запланировать",
                tag = "finance-action-" + card.id + "-schedule",
                description = financeActionTalk("Запланировать", card),
                fullWidth = true,
                secondary = true,
            ) { callbacks.onScheduleTransfer(card) }
        }
        FinanceActionKind.PAY_MANUAL -> FinanceActionButton(
            text = "Оплатить",
            tag = "finance-action-" + card.id + "-pay",
            description = financeActionTalk("Оплатить", card),
            fullWidth = true,
        ) { callbacks.onPayManual(card) }
        FinanceActionKind.CHECK_PAYMENT -> FinanceActionButton(
            text = "Проверить оплату",
            tag = "finance-action-" + card.id + "-check",
            description = financeActionTalk("Проверить оплату", card),
            fullWidth = true,
        ) { callbacks.onCheckPayment(card) }
        FinanceActionKind.PAY_WITH_TOP_UP -> Column(verticalArrangement = Arrangement.spacedBy(Kit.Space8)) {
            FinanceActionButton(
                text = "Оплатить",
                tag = "finance-action-" + card.id + "-pay",
                description = financeActionTalk("Оплатить", card),
                fullWidth = true,
            ) { callbacks.onPayManual(card) }
            FinanceActionButton(
                text = "Пополнить",
                tag = "finance-action-" + card.id + "-topup",
                description = financeActionTalk("Пополнить", card),
                fullWidth = true,
                secondary = true,
            ) { callbacks.onTopUp(card) }
        }
        FinanceActionKind.MOVE_EARLIER -> FinanceActionButton(
            text = "Перенести",
            tag = "finance-action-" + card.id + "-move",
            description = financeActionTalk("Перенести", card),
            fullWidth = true,
        ) { callbacks.onMoveEarlier(card) }
        FinanceActionKind.MANUAL_PAYMENT -> Column(verticalArrangement = Arrangement.spacedBy(Kit.Space8)) {
            FinanceActionButton(
                text = "Уже оплатил",
                tag = "finance-action-" + card.id + "-paid",
                description = financeActionTalk("Уже оплатил", card),
                fullWidth = true,
            ) { callbacks.onAlreadyPaid(card) }
            FinanceActionButton(
                text = "Перенести",
                tag = "finance-action-" + card.id + "-postpone",
                description = financeActionTalk("Перенести", card),
                fullWidth = true,
                secondary = true,
            ) { callbacks.onPostpone(card) }
            FinanceActionQuietButton(
                text = "Изменить",
                tag = "finance-action-" + card.id + "-edit",
                description = financeActionTalk("Изменить", card),
            ) { callbacks.onEdit(card) }
        }
        FinanceActionKind.GRACE -> FinanceActionButton(
            text = "Проверить льготу",
            tag = "finance-action-" + card.id + "-grace",
            description = financeActionTalk("Проверить льготу", card),
            fullWidth = true,
            secondary = true,
        ) { callbacks.onCheckGrace(card) }
    }
    if (card.dismissible) {
        FinanceActionQuietButton(
            text = "Скрыть напоминание",
            tag = "finance-action-" + card.id + "-dismiss",
            description = financeActionTalk("Скрыть напоминание", card),
        ) { callbacks.onDismiss(card) }
    }
}

/** Кнопка действия: один testTag и одна подпись для диктора на всех карточках. */
@Composable
private fun FinanceActionButton(
    text: String,
    tag: String,
    description: String,
    modifier: Modifier = Modifier,
    secondary: Boolean = false,
    fullWidth: Boolean = false,
    onClick: () -> Unit,
) {
    KitButton(
        text = text,
        modifier = modifier.testTag(tag),
        secondary = secondary,
        fullWidth = fullWidth,
        description = description,
        onClick = onClick,
    )
}

/** Тихая кнопка действия: тот же обязательный testTag и та же озвучка. */
@Composable
private fun FinanceActionQuietButton(
    text: String,
    tag: String,
    description: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    KitQuietButton(
        text = text,
        modifier = modifier.fillMaxWidth().testTag(tag),
        description = description,
        onClick = onClick,
    )
}

/** Строка статуса: значок и текст одного тона, поэтому смысл не держится на одном цвете. */
@Composable
private fun FinanceToneLine(text: String, tone: FinanceActionTone) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Kit.Space8),
    ) {
        KitIconView(financeToneIcon(tone), financeToneColor(tone), 18.dp)
        KitText(
            text = text,
            modifier = Modifier.weight(1f),
            color = financeToneColor(tone),
            size = KitType.Label,
            weight = FontWeight.SemiBold,
            lineHeight = KitType.NoteLine,
        )
    }
}

private fun financeToneColor(tone: FinanceActionTone): Color = when (tone) {
    FinanceActionTone.NEUTRAL -> Kit.Muted
    FinanceActionTone.GOOD -> Kit.Green
    FinanceActionTone.ATTENTION -> Kit.Warn
    FinanceActionTone.DANGER -> Kit.Danger
}

private fun financeToneTint(tone: FinanceActionTone): Color = when (tone) {
    FinanceActionTone.NEUTRAL -> Kit.Surface
    FinanceActionTone.GOOD -> Kit.GreenSurface
    FinanceActionTone.ATTENTION -> Kit.Surface
    FinanceActionTone.DANGER -> Kit.ErrorBg
}

private fun financeToneIcon(tone: FinanceActionTone): KitIcon = when (tone) {
    FinanceActionTone.NEUTRAL -> KitIcon.INFO
    FinanceActionTone.GOOD -> KitIcon.CHECK
    FinanceActionTone.ATTENTION -> KitIcon.WARN
    FinanceActionTone.DANGER -> KitIcon.WARN
}
