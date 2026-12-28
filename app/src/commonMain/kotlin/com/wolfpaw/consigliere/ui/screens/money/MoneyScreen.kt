package com.wolfpaw.consigliere.ui.screens.money

import com.wolfpaw.consigliere.core.finance.changePayment
import com.wolfpaw.consigliere.core.finance.matchesPayment
import com.wolfpaw.consigliere.ui.kit.KitTextInput
import com.wolfpaw.consigliere.ui.kit.moneyTyping
import com.wolfpaw.consigliere.ui.kit.KitType
import com.wolfpaw.consigliere.ui.kit.kitInputBox
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.finance.FinanceOptionStatus
import com.wolfpaw.consigliere.core.model.accountsInDisplayOrder
import com.wolfpaw.consigliere.core.finance.financeIncomeTopUps
import com.wolfpaw.consigliere.core.finance.financePeriodSpend
import com.wolfpaw.consigliere.core.finance.financeUnboundOf
import com.wolfpaw.consigliere.core.rubEquivalent
import com.wolfpaw.consigliere.core.model.Account
import com.wolfpaw.consigliere.core.model.Op
import com.wolfpaw.consigliere.core.model.OpKind
import com.wolfpaw.consigliere.core.model.OneOff
import com.wolfpaw.consigliere.core.model.OneOffId
import com.wolfpaw.consigliere.core.model.OneOffKind
import com.wolfpaw.consigliere.ui.AppState
import com.wolfpaw.consigliere.ui.Tab
import com.wolfpaw.consigliere.data.SaveOutcome
import com.wolfpaw.consigliere.ui.categories.categoryColor
import com.wolfpaw.consigliere.ui.categories.categoryGlyph
import com.wolfpaw.consigliere.ui.kit.CategoryIcon
import com.wolfpaw.consigliere.ui.kit.FontStep
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitBar
import com.wolfpaw.consigliere.ui.kit.KitCard
import com.wolfpaw.consigliere.ui.kit.KitCountLine
import com.wolfpaw.consigliere.ui.kit.rubText
import com.wolfpaw.consigliere.ui.kit.KitButton
import com.wolfpaw.consigliere.ui.kit.KitEmpty
import com.wolfpaw.consigliere.ui.kit.KitIcon
import com.wolfpaw.consigliere.ui.tour.tourTarget
import com.wolfpaw.consigliere.ui.kit.KitIconButton
import com.wolfpaw.consigliere.ui.kit.KitIconView
import com.wolfpaw.consigliere.ui.kit.KitLabel
import com.wolfpaw.consigliere.ui.kit.KitRow
import com.wolfpaw.consigliere.ui.kit.KitStrip
import com.wolfpaw.consigliere.ui.kit.KitText
import com.wolfpaw.consigliere.ui.kit.KitTitle
import com.wolfpaw.consigliere.ui.kit.countWord
import com.wolfpaw.consigliere.ui.kit.periodSurface
import com.wolfpaw.consigliere.ui.kit.accessibleClick
import com.wolfpaw.consigliere.ui.kit.behindSheet
import com.wolfpaw.consigliere.ui.kit.fontStepOf
import com.wolfpaw.consigliere.ui.screens.data.Section

/**
 * Вкладка «Деньги» по присланному макету: карточка «Деньги на жизнь» с месяцем и текущим периодом,
 * сегментированная полоса с отметкой «Сегодня», три отдельные суммы (свои, лимит карт, накопления),
 * строка сверки, рекомендация, «Что будет, если» и лента месяца по дням.
 *
 * Период открывается нажатием на правую колонку карточки: тогда сверху появляются чипы периодов
 * и шкала выплат, а карточка показывает только выбранный период. Лента записей при этом всегда
 * идёт за весь месяц целиком (слова владельца 16.12): период её не сужает.
 *
 * Настроек в шапке нет: они живут в «Данных» (решение владельца 29.11, `B-119`).
 * Из прошлого месяца возвращает значок «К текущему месяцу» в той же шапке: стрелками по одному
 * до сегодняшнего дня можно идти десятки нажатий.
 *
 * Вид у экрана один: карточка с двумя равными блоками (решение владельца 22.11). Второй вид,
 * «Полоса», убран решением владельца 29.11 (`B-125`) вместе с переключателем в настройках.
 *
 * Второго расчёта на экране нет: всё из [MoneyView].
 */
@Composable
fun MoneyScreen(state: AppState, onTyping: (Boolean) -> Unit = {}) {
    val shortPlan = state.financeSnapshot
    val snapshot = if (shortPlan != null && state.monthShift >= shortPlan.months.size) {
        state.financePlanReady ?: shortPlan
    } else shortPlan
    val ym = shiftedMonthOf(snapshot, state.asOf, state.monthShift)
    val now = remember(snapshot, state.profile, state.asOf, ym) {
        moneyViewOf(snapshot, state.profile, state.asOf, ym)
    }
    if (now == null) {
        EmptyMoney(state, snapshot, ym)
        return
    }
    val snapshotMonths = remember(snapshot, state.profile) { monthBudgetsOf(snapshot, state.profile) }
    // Главное число: сколько действительно можно потратить до ближайшего прихода.
    // Его считает чистый снимок, экран только печатает число и показывает состав.
    val spendable = remember(snapshot, state.profile, state.asOf, now.ym) {
        if (now.ym == state.asOf.ym) spendableOn(snapshot, state.profile, state.asOf) else null
    }
    // Выбор периода, раскрытые дни, прокрутка и отмена живут в состоянии: правка профиля
    // пересчитывает план, экран на миг уходит с композиции, и место человека не должно теряться.
    val sel: Int? = state.moneyPart
    fun pickPart(value: Int?) { state.moneyPart = value }
    var opOpen by remember { mutableStateOf(false) }
    // Перед первой записью профиль получает счёт «Наличные»: «Без счёта» больше нет.
    fun openOperation() {
        state.ensureCashAccount()
        opOpen = true
    }
    // Какой раздел нажали в карточке (решение владельца 02.12, пункт 7, ответ «Б»): в одном листе
    // видны и месяц, и период, а нажатый раздел подсвечен. null значит «лист закрыт».
    var explain by remember { mutableStateOf<ExplainTarget?>(null) }
    var editOp by remember { mutableStateOf<Op?>(null) }
    var flowInfo by remember { mutableStateOf<Flow?>(null) }
    // День факта, выбранный в календаре: null значит «как в плане». Живёт рядом с листом,
    // потому что календарь открывается выше листа и не должен терять уже набранную сумму.
    var flowDate by remember { mutableStateOf<Date?>(null) }
    var flowDateOpen by remember { mutableStateOf(false) }
    LaunchedEffect(flowInfo) {
        flowDate = null
        flowDateOpen = false
    }
    var seriesEdit by remember { mutableStateOf<com.wolfpaw.consigliere.core.model.SeriesId?>(null) }
    // Перевод по расписанию не имеет строки в календаре: нажатие открывает его серию, где видна
    // сумма и её можно поправить. Остальные плановые строки идут в лист подробностей.
    fun openFlowDetails(f: Flow) {
        if (f.kind == FlowKind.TRANSFER && f.ref.startsWith("series:")) {
            val id = f.ref.split(':').getOrNull(1).orEmpty()
            if (id.isNotBlank()) {
                seriesEdit = com.wolfpaw.consigliere.core.model.SeriesId(id)
            }
        } else {
            flowInfo = f
        }
    }
    var accountsOpen by remember { mutableStateOf(false) }
    // Лист «Доход, нужно, отложено» (B-51): причина отложенного и таблица по месяцам.
    var setAsideOpen by remember { mutableStateOf(false) }
    // Подтверждение планового возврата перехвата (B-675): полное погашение карты на дату возврата.
    var repayOpen by remember { mutableStateOf(false) }
    // Нехватка на счёте (B-52): лист с шагами расчёта и готовый перевод из него.
    // Открытое дело ленты предупреждений (решение владельца 02.12, пункт 6): null значит «закрыто».
    var minimumCard by remember { mutableStateOf<String?>(null) }
    var warnCard by remember { mutableStateOf<WarnCard?>(null) }
    // Экран привязки записей к счёту: одна дверь для «дохода не привязан» и «записей без счёта».
    var attachOpen by remember { mutableStateOf(false) }
    var shortTransfer by remember { mutableStateOf<AccountShort?>(null) }
    // Новый перевод из диспетчера 0.9: донор, получатель, сумма и дата уже выбраны.
    var dispatchTransfer by remember { mutableStateOf<FinanceDispatchTransferDraft?>(null) }
    var restMove by remember { mutableStateOf<RestTransfer?>(null) }
    // Настроек в шапке больше нет: лист живёт в разделе «Данные» (решение владельца 29.11, B-119).
    var searchOpen by remember { mutableStateOf(false) }
    var slipOf by remember { mutableStateOf<Pair<com.wolfpaw.consigliere.core.model.JobId, com.wolfpaw.consigliere.core.YearMonth>?>(null) }
    // Кнопка «плюс» на виджете просит записать трату (B-48): лист открывается сразу, без хождения
    // по экрану. Просьба одноразовая: снимается, как только лист открыт.
    // Кнопка «Сверить» в карточке карты и счёта просит тот же список «На счетах», что блок сумм
    // и строка сверки (`B-462`): отдельного листа сверки нет с волны 221.
    LaunchedEffect(state.reconcileOpen) {
        if (state.reconcileOpen) {
            state.reconcileOpen = false
            accountsOpen = true
        }
    }
    LaunchedEffect(state.recordRequest) {
        if (!state.recordRequest) return@LaunchedEffect
        state.recordSpendTaken()
        openOperation()
    }
    // Прошедшие дни текущего месяца свёрнуты по умолчанию: строка раскрывается нажатием,
    // а не остаётся единственным способом смотреть историю.
    val pastOpen = state.moneyPastOpen
    // Записи без счёта (решение владельца 30.11, `B-156`): сводка считается один раз на профиль,
    // а не на каждый кадр: в большом профиле это 10 000 разовых операций.
    val unbound = remember(state.profile, state.asOf.ym) {
        state.profile?.let { financeUnboundOf(it, state.asOf.ym) } ?: com.wolfpaw.consigliere.core.finance.FinanceUnbound(emptyList())
    }
    // Блок «Что сделать»: агрегированные предложения переводов по каждому приходу денег текущего
    // месяца (решение владельца 25.12): одна карточка на счёт-получатель и приход, в сумме
    // несколько платежей до следующего прихода. Далёкие месяцы в текущем не показываем.
    // Остальные действия диспетчера (ручные платежи, переносы) берём только за этот месяц.
    val financeDispatch = state.financeDispatchResult
    val financeAccounts = remember(state.profile) {
        state.profile?.accounts.orEmpty().associate { it.id.v to it.name }
    }
    val incomeTopUps = remember(state.profile, snapshot, now.ym, now.today, now.finance, now.isPast) {
        val p = state.profile
        if (p == null || snapshot == null || !now.finance || now.isPast) {
            emptyList()
        } else {
            incomeTopUpsForMonth(financeIncomeTopUps(p, snapshot), now.ym)
        }
    }
    val incomeTopUpCards = remember(incomeTopUps) { financeIncomeTopUpCards(incomeTopUps) }
    val incomeTopUpDrafts = remember(incomeTopUps, now.today) {
        incomeTopUps.filterNot { it.unfunded }.associate { financeIncomeTopUpCardId(it) to financeIncomeTopUpDraft(it, now.today) }
    }
    val financeCards = remember(incomeTopUpCards, now.shorts, now.finance, now.isPast, now.ym, now.today, financeDispatch, financeAccounts) {
        if (!now.finance || now.isPast) {
            emptyList()
        } else {
            // Ручные платежи и остальные дела диспетчера остаются у текущего месяца; подсказки
            // пополнений по приходам видны на том месяце, где стоит их приход или их платёж.
            val other = if (now.ym == now.today.ym) {
                if (financeDispatch != null) {
                    FinanceDispatchActions.all(financeDispatch, financeAccounts)
                        .filter {
                            it.kind != FinanceDispatchActionKind.TOP_UP &&
                                it.kind != FinanceDispatchActionKind.RISK &&
                                it.date.ym == now.ym
                        }
                        .mapNotNull { task ->
                            val covered = incomeTopUps.any { t ->
                                t.recipient.v == task.accountId?.value &&
                                    t.payments.any { it.date == task.date }
                            }
                            task.card.withAggregateTransfer(covered)
                        }
                } else if (incomeTopUpCards.isEmpty()) {
                    financeShortActionCards(now.shorts)
                } else {
                    emptyList()
                }
            } else {
                emptyList()
            }
            val urgent = incomeTopUps.filter { it.immediate }.mapTo(mutableSetOf()) { financeIncomeTopUpCardId(it) }
            incomeTopUpCards.filter { it.id in urgent } + other + incomeTopUpCards.filterNot { it.id in urgent }
        }
    }
    // Карточка агрегированного пополнения открывает перевод с прихода на счёт-получатель.
    // Карточка диспетчера открывает только свой источник. Старые карточки нехватки
    // по-прежнему находят свой AccountShort по financeTopUpId.
    fun openDispatchTopUp(card: FinanceActionCard) {
        val direct = incomeTopUpDrafts[card.id]
        if (direct != null) {
            dispatchTransfer = direct
            return
        }
        val action = financeDispatch?.let { FinanceDispatchActions.find(it, card, financeAccounts) }
        val draft = action?.topUpDraft()
        if (draft != null) {
            dispatchTransfer = draft
        } else {
            now.shorts.firstOrNull { financeTopUpId(it) == card.id }?.let { shortTransfer = it }
        }
    }
    fun openDispatchFlow(card: FinanceActionCard) {
        val action = financeDispatch?.let { FinanceDispatchActions.find(it, card, financeAccounts) }
        action?.paymentFlow()?.let { flowInfo = it }
    }
    // «Скрыть напоминание»: закрывается только своё напоминание в памяти экрана.
    // Это не оплата и не запись профиля; чужой или устаревший ID ничего не меняет.
    fun dismissDispatchReminder(card: FinanceActionCard) {
        val action = financeDispatch?.let { FinanceDispatchActions.find(it, card, financeAccounts) }
        val reminderId = action?.dismissReminderId() ?: return
        state.financeDismissReminder(reminderId)
    }
    fun openDispatchMove(card: FinanceActionCard) {
        val action = financeDispatch?.let { FinanceDispatchActions.find(it, card, financeAccounts) }
        // «Перенести перевод»: меняется дата той же записи профиля (moveEarlier).
        // Если вариант не подошёл или не записался, остаётся существующий лист правки записи.
        val option = financeDispatch?.options?.firstOrNull {
            it.status == FinanceOptionStatus.MOVE_EARLIER && action?.transferId != null &&
                it.transferId == action.transferId
        }
        if (option != null && state.financeMoveEarlier(option) !is SaveOutcome.Failed) return
        val opId = action?.plannedOpId()
        editOp = opId?.let { id -> state.profile?.ops?.firstOrNull { it.id.v == id } }
    }
    // Любой открытый лист закрывает главное: под ним ни дерева доступности, ни клавиатурного
    // фокуса (`B-171`, `B-189`). Окна подтверждения сюда не входят: они живут поверх листа
    // и закрывают его только на время вопроса.
    val sheetOpen = opOpen || accountsOpen || attachOpen || restMove != null ||
        setAsideOpen || warnCard != null || shortTransfer != null || dispatchTransfer != null || searchOpen ||
        editOp != null || flowInfo != null || slipOf != null ||
        seriesEdit != null || explain != null || repayOpen
    // Фокус снимается с кнопки закрытого слоя: лист это новый уровень, и человек с клавиатурой
    // начинает с него, а не с команды, которую он уже не видит.
    val focus = LocalFocusManager.current
    LaunchedEffect(sheetOpen) { if (sheetOpen) focus.clearFocus(force = true) }

    // Свайп по странице листает месяцы: влево следующий, вправо прошлый. Горизонтальный жест
    // ловится только после порога, поэтому нажатия на строки, кнопки и карточку не страдают,
    // а вертикальная прокрутка ленты остаётся за списком. Открытый лист свайп отключает.
    val monthSwipe = if (sheetOpen) Modifier else Modifier.pointerInput(now.ym) {
        val threshold = 64.dp.toPx()
        var dragX = 0f
        detectHorizontalDragGestures(
            onDragStart = { dragX = 0f },
            onHorizontalDrag = { change, amount ->
                dragX += amount
                change.consume()
            },
            onDragEnd = {
                when (monthSwipeShift(dragX, threshold)) {
                    1 -> if (hasNextMonth(snapshot, now.ym)) {
                        state.monthShift += 1
                        pickPart(null)
                        state.moneyPastOpen = false
                    }
                    -1 -> if (hasPrevMonth(snapshot, now.ym)) {
                        state.monthShift -= 1
                        pickPart(null)
                        state.moneyPastOpen = false
                    }
                }
                dragX = 0f
            },
            onDragCancel = { dragX = 0f },
        )
    }
    Column(
        Modifier
            .fillMaxSize()
            .behindSheet(sheetOpen)
            .then(monthSwipe),
    ) {
        KitStrip(Modifier.testTag("money-header").tourTarget("money-header")) {
            MoneyHeader(
                state,
                now,
                canPrev = hasPrevMonth(snapshot, now.ym),
                canNext = hasNextMonth(snapshot, now.ym),
                onBack = { pickPart(null); state.moneyPastOpen = false },
                onToday = {
                    state.monthShift = 0
                    pickPart(null)
                    state.moneyPastOpen = false
                },
            )
        }
        Box(Modifier.weight(1f)) {
        // Лента ленивая (B-17): строки показывает LazyColumn, поэтому месяц с тысячами записей
        // собирает только видимые строки. Порядок строк и вид экрана при этом не меняются.
        val feed = moneyFeed(now, pastOpen)
        val showBlank = state.profile?.let { isBlankProfile(it) } == true
        // Отчёт по тратам периода считается здесь один раз: он же решает, стоять ли карточке.
        val spendPart = sel?.let { now.parts.getOrNull(it) }
        val spendFrom = spendPart?.start ?: now.ym.first
        val spendTo = spendPart?.end ?: now.ym.last
        val spendProfile = state.profile
        val spendReport = remember(spendProfile, spendFrom, spendTo, state.asOf) {
            spendProfile?.let { financePeriodSpend(it, spendFrom, spendTo, state.asOf) }
        }
        val spend = spendReport?.takeIf { it.rows.isNotEmpty() }?.let { SpendCardData(spendFrom, spendTo, it) }
        // В прошедшем месяце советовать бессмысленно: человек уже жил этот месяц.
        val errors = snapshot?.gaps.orEmpty().filter { it.blocking }.map { gap ->
            gap.detail.ifBlank { gap.code.name }
        }
        val tips = if (now.isPast) emptyList() else tipTexts(
            over = if (now.containsToday(now.partIndex)) -now.partResult(now.partIndex) else Kop(0),
            errors = errors,
            short = now.month.short,
            levelAbove = now.levelAboveCapacity,
            levelGap = now.levelGap,
        )
        // Отложенное месяца и платежи по счетам: числа для ленты предупреждений. Всё из снимка,
        // экран только показывает: второго расчёта нет.
        val setAsideForWarn = setAsideView(snapshotMonths, now.ym)?.month?.setAside ?: Kop(0)
        // Месячный платёж счёта берётся из месяца его нехватки: нехватка в следующем месяце
        // не должна показывать ноль только потому, что в текущем месяце платежей нет.
        val payByAccount = remember(snapshot, state.profile, now.ym) {
            val out = HashMap<com.wolfpaw.consigliere.core.model.AccountId, Kop>()
            now.shorts.forEach { s ->
                val m = monthPaymentsByAccount(snapshot, state.profile, s.date.ym)
                out[s.account] = m[s.account] ?: Kop(0)
            }
            out
        }
        val fundedAccounts = remember(snapshot, state.profile, state.asOf) {
            fundedAccountsOf(snapshot, state.profile, state.asOf)
        }
        val cardConsents = remember(snapshot, state.profile, state.asOf, now.ym, now.today.ym) {
            if (now.ym != now.today.ym) emptyList()
            else cardMinConsentsFor(snapshot, state.profile, state.asOf, now.ym)
        }
        // Слова владельца 09.12: «Категории трат» стоят прямо над лентой «Декабрь по дням».
        // Порядок блоков задаёт одна функция: экран его не переставляет (`B-505`).
        val blocks = moneyBlocks(
            spend = spend != null,
            tips = tips.isNotEmpty(),
            level = now.levelAboveCapacity && !now.short,
            confirm = now.pending.isNotEmpty(),
        )
        // Сколько строк стоит до ленты: по этому числу прокрутка находит новую запись.
        val feedHeaderItems = (if (showBlank) 1 else 0) +
            (if (state.backupSource != null) 1 else 0) +
            2 + blocks.size
    // Шаг «Лента записей» сначала прокручивает список к заголовку ленты: без этого подсветка
    // хватала низ экрана, где стоят «Категории трат» и предупреждения (слова владельца 10.12).
    LaunchedEffect(state.tourStep) {
        if (state.tourStep == 4) {
            state.moneyList.animateScrollToItem((feedHeaderItems - 1).coerceAtLeast(0))
        }
    }
    // Только что созданная запись: полоса отмены гаснет сама через шесть секунд.
    // Пока полоса стоит, лента получает нижний отступ на её высоту и прокручивается к самой записи,
    // а не в конец месяца: человек видит, что именно попало в ленту (слова владельца 04.12).
    LaunchedEffect(state.moneyUndo?.id) {
        val shown = state.moneyUndo ?: return@LaunchedEffect
        kotlinx.coroutines.delay(80)
        val at = feed.indexOfFirst { line ->
            when (line) {
                is FeedLine.Recorded -> line.op.id == shown.id
                is FeedLine.RecordedCash -> line.op.id == shown.id
                else -> false
            }
        }
        if (at >= 0) state.moneyList.animateScrollToItem(feedHeaderItems + at)
        kotlinx.coroutines.delay(6000)
        if (state.moneyUndo?.id == shown.id) state.moneyUndo = null
    }

        LazyColumn(
            Modifier
                .fillMaxSize()
                .padding(horizontal = Kit.ScreenPad)
                .testTag("money-feed")
                .tourTarget("money-feed"),
            state = state.moneyList,
            verticalArrangement = Arrangement.spacedBy(Kit.BlockGap),
            // Отступ снизу равен высоте полосы отмены: самая нижняя запись читается целиком.
            // Полоса исчезла, отступ вернулся к обычному, и лента снова прижата к нижнему краю.
            contentPadding = PaddingValues(bottom = if (state.moneyUndo != null) 84.dp else Kit.ScreenPad),
        ) {
            // Профиль без единой цифры: говорим словами, что всё в порядке, и ведём в «Данные».
            if (showBlank) item { BlankStartCard { state.tab = Tab.DATA } }
            // Профиль прочитан из копии: сказано словами, от какого числа, и основной файл не тронут.
            state.backupSource?.let { name ->
                item { CopyNotice(name) { state.promoteBackup() } }
            }
            item {
                snapshot?.notices?.forEach { note ->
                    KitCard { KitLabel(note, color = Kit.Warn) }
                }
                LifeCard(
                    now = now,
                    sel = sel,
                    spendable = spendable,
                    canMoveRest = now.isPast && now.monthLeft.v > 0L &&
                        state.profile?.accounts?.any { it.savings } == true &&
                        state.profile?.accounts?.any { it.holdsFreeMoney } == true,
                    onMoveRest = {
                        val p = state.profile
                        val target = p?.accounts?.firstOrNull { it.savings }?.id
                        if (target != null) {
                            restMove = RestTransfer(
                                from = p.accountsInDisplayOrder().firstOrNull { it.holdsFreeMoney }?.id,
                                to = target,
                                amount = now.monthLeft,
                            )
                        }
                    },
                    onPickPeriod = { pickPart(it) },
                    onPickMonth = { pickPart(null) },
                    onExplain = { explain = it },
                    onPlanRepay = { repayOpen = true },
                )
            }
            item {
                val operation: @Composable (Modifier) -> Unit = { mod ->
                    KitButton("Операция", mod.testTag("money-operation").tourTarget("money-operation"),
                        icon = KitIcon.PLUS, fullWidth = true) { openOperation() }
                }
                val reconcile: @Composable (Modifier) -> Unit = { mod ->
                    KitButton("Сверить счета", mod.testTag("money-check"), secondary = true,
                        fullWidth = true) { accountsOpen = true }
                }
                if (metricsStacked(LocalDensity.current.fontScale)) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        operation(Modifier.fillMaxWidth())
                        reconcile(Modifier.fillMaxWidth())
                    }
                } else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    operation(Modifier.weight(1f))
                    reconcile(Modifier.weight(1f))
                }
            }
            if (financeCards.isNotEmpty()) {
                item {
                    val due = incomeTopUps.filter { it.immediate && !it.unfunded }
                    if (due.isNotEmpty()) {
                        val sum = Kop(due.sumOf { it.amount.v })
                        Text("Пополнить счета сегодня · " + rubAmount(sum), color = Kit.Accent,
                            fontSize = KitType.Emphasis.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(vertical = 6.dp).testTag("transfers-today"))
                    }
                    FinanceActionsBlock(
                        state = FinanceActionsState.Ready(FinanceActionsContent(cards = financeCards)),
                        callbacks = FinanceActionsCallbacks(
                            onTopUp = { card -> openDispatchTopUp(card) },
                            onPayManual = { card -> openDispatchFlow(card) },
                            onCheckPayment = { card -> openDispatchFlow(card) },
                            onMoveEarlier = { card -> openDispatchMove(card) },
                            onDismiss = { card -> dismissDispatchReminder(card) },
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            // Состав блоков считается до списка (решение владельца 02.12, пункт 2): пустой блок
            // не попадает в LazyColumn вообще, иначе spacedBy даёт просвет и до него, и после.
            val monthShorts = if (now.isPast || (now.finance && snapshot != null && !snapshot.blocked)) emptyList() else shortsOnView(now.shorts, now.ym, now.today.ym)
            items(blocks) { block ->
                when (block) {
                    // Блок сумм и строка сверки открывают один список счетов (решение владельца 02.12,
                    // `B-254`: «один список „На счетах"»). Листа сверки больше нет.
                    MoneyBlock.METRICS -> MetricsRow(now = now, onReconcile = { accountsOpen = true })
                    // «Куда ушёл период»: записанные траты по категориям прямо на главном (28.11, B-06).
                    MoneyBlock.SPEND -> spend?.let { SpendPeriodCard(it, now) }
                    // Доход, нужда и отложенное месяца: почему откладываем или берём из запаса (B-51).
                    // Предупреждения месяца одним блоком (решение владельца 30.11, `B-197`). В прошедшем
                    // месяце совета о нехватке нет.
                    MoneyBlock.WARN -> MonthWarnBlock(
                        cards = warnCards(
                            setAside = setAsideForWarn,
                            // Свои деньги решают, красное это или спокойная строка (`B-527`):
                            // сумму берёт движок из остатков счетов, экран её не считает.
                            ownMoney = now.ownMoney,
                            shorts = monthShorts,
                            // Обеспеченность считает движок: доход ИЛИ перевод, в том числе
                            // по расписанию (слова владельца 05.12, `B-313`).
                            fundedAccounts = fundedAccounts,
                            payByAccount = payByAccount,
                            unbound = unbound,
                            belowMin = belowMinFreeOf(snapshot, state.profile).filter { it.ym >= now.ym },
                            grace = if (graceShownFor(now.ym, now.today.ym)) cardGraceDueOf(snapshot) else emptyList(),
                            cardConsents = cardConsents,
                        ),
                        plan = snapshotMonths,
                        ym = now.ym,
                        onCard = { warnCard = it },
                        onSetAside = { setAsideOpen = true },
                    )
                    MoneyBlock.TIPS -> TipsCard(tips)
                    MoneyBlock.LEVEL -> LevelOffer(state, now)
                    // Календарь на сегодня уже учтён. Правка нужна при отклонении.
                    MoneyBlock.CONFIRM -> PendingCard(
                        now = now,
                        accounts = state.profile?.accounts.orEmpty(),
                        onConfirm = { f ->
                            state.edit { p ->
                                val one = pendingAllFacts(listOf(f), now.today).singleOrNull()
                                if (one == null) p else p.changePayment(one.ref, one.date, one)
                            }
                        },
                        onConfirmAll = { list ->
                            state.edit { p ->
                                pendingAllFacts(list, now.today).fold(p) { q, one ->
                                    q.changePayment(one.ref, one.date, one)
                                }
                            }
                        },
                        onEdit = { f -> openFlowDetails(f) },
                    )
                    MoneyBlock.FEED -> FeedHead(now, onSearch = { searchOpen = true })
                }
            }
            items(feed) { line ->
                FeedLineView(
                    line = line,
                    now = now,
                    profile = state.profile,
                    onTogglePast = { state.moneyPastOpen = !state.moneyPastOpen },
                    onOp = { op -> editOp = op },
                    onFlow = { f -> openFlowDetails(f) },
                    onAttach = { attachOpen = true },
                )
            }
            item { Spacer(Modifier.height(10.dp)) }
        }
        // Полоса отмены стоит над лентой, а не в её начале: после записи человек уже внизу экрана.
        state.moneyUndo?.let { op ->
            UndoBar(
                op = op,
                onUndo = {
                    state.edit { p -> p.copy(ops = p.ops.filterNot { it.id == op.id }) }
                    state.moneyUndo = null
                },
            )
        }
        }
    }

    if (opOpen) OpSheet(state, state.asOf, onSaved = { state.moneyUndo = it }, onTyping = onTyping) { opOpen = false }
    restMove?.let { move ->
        OpSheet(
            state,
            state.asOf,
            startType = OpType.TRANSFER,
            startFrom = move.from,
            startTo = move.to,
            startAmount = move.amount,
            startDay = state.asOf,
            onSaved = { state.moneyUndo = it },
            onTyping = onTyping,
        ) { restMove = null }
    }
    dispatchTransfer?.let { draft ->
        OpSheet(
            state,
            state.asOf,
            startType = OpType.TRANSFER,
            startFrom = draft.from,
            startTo = draft.to,
            startAmount = draft.amount,
            startDay = draft.date,
            onSaved = { state.moneyUndo = it },
            onTyping = onTyping,
        ) { dispatchTransfer = null }
    }
    if (accountsOpen) AccountsListSheet(
        state = state,
        now = now,
        onClose = { accountsOpen = false },
        // Ответ владельца 05.12, пункт 5Б: из списка счетов видно, что на счёт не приходит
        // доход или перевод, и сразу открывается перевод. Перевод на счёт и есть лист записи.
        onTransferTo = { id ->
            accountsOpen = false
            val acc = state.profile?.accounts?.firstOrNull { it.id == id }
            val monthly = monthPaymentsByAccount(snapshot, state.profile, now.ym)[id]
                ?: com.wolfpaw.consigliere.core.Kop(0)
            shortTransfer = AccountShort(
                account = id,
                name = acc?.name.orEmpty(),
                date = state.asOf,
                missing = monthly,
                start = com.wolfpaw.consigliere.core.Kop(0),
                steps = emptyList(),
            )
        },
    )
    // Возврат перехвата (B-675): тот же лист записи, что и «Погасить весь долг» карты, только
    // сумма не числом на дату возврата, а полным погашением. Траты до срока войдут в неё сами.
    val repayDate = spendable?.takeIf { it.isBorrowing }?.repayBy
    if (repayOpen && repayDate != null) {
        OpSheet(
            state = state,
            asOf = state.asOf,
            startType = OpType.CARD_PAY,
            startFull = true,
            startDay = repayDate,
        ) { repayOpen = false }
    }
    if (setAsideOpen) SetAsideSheet(snapshotMonths, now.ym) { setAsideOpen = false }
    minimumCard?.let { id ->
        com.wolfpaw.consigliere.ui.screens.data.CardSheet(state, id) { minimumCard = null }
    }
    warnCard?.let { card ->
        WarnPage(
            card = card,
            plan = snapshotMonths,
            ym = now.ym,
            onTransfer = { short ->
                warnCard = null
                shortTransfer = short
            },
            onSetAside = {
                warnCard = null
                setAsideOpen = true
            },
            // Привязка живёт здесь же: кнопка «Счета» больше не уводит в настройки (пункт 6).
            onAttach = {
                warnCard = null
                attachOpen = true
            },
            onCardMinOpen = { item -> minimumCard = item.payment.cardId.v },
            onClose = { warnCard = null },
        )
    }
    if (attachOpen) UnboundAttachSheet(state) { attachOpen = false }
    // Перевод из подсказки: тот же лист записи, что у кнопки «Операция», с готовыми полями.
    shortTransfer?.let { short ->
        OpSheet(
            state,
            state.asOf,
            startType = OpType.TRANSFER,
            startFrom = short.from,
            startTo = short.account,
            startAmount = short.missing,
            startDay = transferDay(short, state.asOf),
            onSaved = { state.moneyUndo = it },
            onTyping = onTyping,
        ) { shortTransfer = null }
    }
    if (searchOpen) OpSearchSheet(
        state = state,
        onPick = { op ->
            searchOpen = false
            editOp = op
        },
        onClose = { searchOpen = false },
    )
    editOp?.let { op -> OpEditSheet(state, op) { editOp = null } }
    flowInfo?.let { f ->
        ExplainSheet(f.title, onClose = { flowInfo = null }) {
            FlowDetails(
                state,
                f,
                movedTo = flowDate,
                onPickDate = { current ->
                    flowDate = current
                    flowDateOpen = true
                },
                onSlip = { job, ym -> flowInfo = null; slipOf = job to ym },
                onSeries = { id -> flowInfo = null; seriesEdit = id },
            )
        }
    }
    // Календарь дня факта лежит выше листа: сумма, уже набранная в листе, не теряется.
    if (flowDateOpen && flowInfo != null) {
        val f = flowInfo!!
        OpCalendar(
            asOf = now.today,
            selected = flowDate ?: f.date,
            ops = now.ops,
            onPick = { picked ->
                flowDate = picked
                flowDateOpen = false
            },
            onClose = { flowDateOpen = false },
            futureHint = "Факт перенесёт приход или списание на выбранный день. Сумма и остальные " +
                "месяцы считаются по условиям.",
        )
    }
    slipOf?.let { (job, ym) -> PayslipSheet(state, job, ym) { slipOf = null } }
    seriesEdit?.let { id -> SeriesSheet(state, id) { seriesEdit = null } }
    explain?.let { pressed ->
        ExplainSheet("Из чего состоит сумма", onClose = { explain = null }) {
            if (now.ym == now.today.ym && spendable != null) {
                ExplainSection("СКОЛЬКО МОЖНО ПОТРАТИТЬ", pressed == ExplainTarget.BOTH, "explain-section-now") {
                    SpendableExplain(spendable)
                    now.journalSummary?.let {
                        Text(it, color = Kit.Text, fontSize = KitType.Label.sp, modifier = Modifier.testTag("journal-balance"))
                    }
                    val availability = financeAvailabilityText(now)
                    if (availability != null && (now.financeAvailableNow.v > 0L || now.financeAvailableLater.v > 0L ||
                            now.financeGuideShortfall.v > 0L)) {
                        com.wolfpaw.consigliere.ui.kit.RevealSection("Запас сверх бюджета", "now-finance-availability-open") {
                            Text(availability, modifier = Modifier.testTag("now-finance-availability"), color = Kit.Text, fontSize = KitType.Label.sp)
                            Text("Это прогноз на год с учётом будущих платежей. Доступную сегодня сумму смотрите выше.",
                                color = Kit.Muted, fontSize = KitType.Label.sp)
                        }
                    }
                }
            }
            // Один лист на обе суммы: нажатый раздел подсвечен, соседний стоит рядом, и видно,
            // как сумма месяца складывается из частей. Двух листов больше нет.
            ExplainSection("МЕСЯЦ", pressed == ExplainTarget.MONTH, "explain-section-month") {
                MonthExplain(state, now.month)
            }
            val partIndex = sel ?: now.partIndex
            now.parts.getOrNull(partIndex)?.let { p ->
                ExplainSection(
                    "ПЕРИОД " + dayRange(p.start, p.end),
                    pressed == ExplainTarget.PART,
                    "explain-section-part",
                ) {
                    PartExplain(now, partIndex)
                }
            }
        }
    }
}

/**
 * Полоса отмены: что записано и одна кнопка «Отменить». Показывается поверх ленты, гаснет сама.
 * Удаление идёт по идентификатору записи, поэтому отменяется ровно то, что только что создали.
 */
@Composable
private fun BoxScope.UndoBar(op: Op, onUndo: () -> Unit) {
    Row(
        Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .padding(horizontal = Kit.ScreenPad, vertical = Kit.ScreenPad)
            .background(Kit.SurfaceHigh, RoundedCornerShape(Kit.Radius))
            .padding(start = 14.dp)
            .heightIn(min = Kit.Touch)
            .testTag("money-undo-bar")
            .semantics { contentDescription = undoText(op) + ". Отменить" },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        KitIconView(KitIcon.CHECK, Kit.Green, 16.dp)
        Text(undoText(op), Modifier.weight(1f), color = Kit.Soft, fontSize = KitType.Label.sp, maxLines = 2)
        Box(
            Modifier
                .heightIn(min = Kit.Touch)
                .accessibleClick(onClick = onUndo, description = "Отменить запись"),
            contentAlignment = Alignment.Center,
        ) {
            Text("Отменить", color = Kit.Accent, fontSize = KitType.Body.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

/**
 * Что стоит в шапке главного экрана, слева направо.
 *
 * Настроек в шапке нет (решение владельца 29.11, `B-119`): они открываются вкладкой «Данные».
 * Возврата к текущему месяцу в шапке тоже нет (решение владельца 01.12, `B-215`): значок
 * занимал место справа и сдвигал название месяца при перелистывании. Возврат теперь двойное
 * касание по названию. Список отдельный, чтобы вид шапки проверялся числами, а не глазами.
 */
internal enum class MoneyHeaderSlot { PREV, TITLE, NEXT }

/**
 * Места шапки: две стрелки и название месяца, и на другом месяце те же три места.
 * Название стоит вторым всегда, поэтому блоки под шапкой не сдвигаются ни на шаг.
 */
internal fun moneyHeaderSlots(): List<MoneyHeaderSlot> =
    listOf(MoneyHeaderSlot.PREV, MoneyHeaderSlot.TITLE, MoneyHeaderSlot.NEXT)

/**
 * Что делает касание по названию месяца (решение владельца 01.12, `B-215`).
 *
 * Возврат к текущему месяцу это двойное касание по названию: одиночное не меняет ничего.
 * На текущем месяце возвращаться некуда, поэтому двойное касание тоже молчит.
 */
internal fun monthTapAction(shifted: Boolean, double: Boolean): Boolean = shifted && double

/**
 * Сдвиг месяца от горизонтального свайпа: влево (dragX отрицательный) следующий месяц,
 * вправо прошлый. Меньше порога [threshold] не свайп, а случайное дрожание пальца.
 */
internal fun monthSwipeShift(dragX: Float, threshold: Float): Int = when {
    dragX <= -threshold -> 1
    dragX >= threshold -> -1
    else -> 0
}

/**
 * Шапка: две стрелки и название месяца. Настроек здесь нет: они в «Данных».
 * Двойное касание по названию возвращает к текущему месяцу (решение владельца 01.12, `B-215`).
 */
@Composable
private fun MoneyHeader(
    state: AppState,
    now: MoneyView,
    canPrev: Boolean,
    canNext: Boolean,
    onBack: () -> Unit,
    onToday: () -> Unit,
) {
    val shifted = state.monthShift != 0
    Row(
        Modifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        moneyHeaderSlots().forEach { slot ->
            when (slot) {
                MoneyHeaderSlot.PREV -> KitIconButton(KitIcon.LEFT, "Прошлый месяц", enabled = canPrev) {
                    if (canPrev) {
                        state.monthShift -= 1
                        onBack()
                    }
                }
                MoneyHeaderSlot.TITLE -> Text(
                    titleCase(monthTitle(now.ym.m)) + " " + now.ym.y,
                    Modifier
                        .weight(1f)
                        .padding(horizontal = 2.dp)
                        // Двойное касание возвращает к текущему месяцу (`B-215`). Одиночное
                        // не делает ничего: название это подпись, а не кнопка.
                        .pointerInput(shifted) {
                            detectTapGestures(
                                onTap = {},
                                onDoubleTap = { if (monthTapAction(shifted, true)) onToday() },
                            )
                        },
                    color = Kit.Text,
                    fontSize = 20.sp,
                    lineHeight = 24.sp,
                    fontWeight = FontWeight.ExtraBold,
                    textAlign = TextAlign.Center,
                    // При системном шрифте 2,0 название месяца не влезает в одну строку: две строки
                    // лучше, чем «Сентябрь 20…» без года.
                    maxLines = 2,
                )
                MoneyHeaderSlot.NEXT -> KitIconButton(KitIcon.RIGHT, "Следующий месяц", enabled = canNext) {
                    if (canNext) {
                        state.monthShift += 1
                        onBack()
                    }
                }
            }
        }
    }
}

/**
 * «Деньги на жизнь»: слева месяц целиком, справа текущий период (он выделен).
 * Под ними полоса месяца: каждая часть залита тем, что в ней израсходовано, и отметка «Сегодня».
 */
@Composable
private fun LifeCard(
    now: MoneyView,
    sel: Int?,
    spendable: Spendable?,
    canMoveRest: Boolean,
    onMoveRest: () -> Unit,
    onPickPeriod: (Int?) -> Unit,
    onPickMonth: () -> Unit,
    onExplain: (ExplainTarget) -> Unit,
    onPlanRepay: () -> Unit = {},
) {
    // В текущем месяце период показан сразу, в прошлых и будущих он появляется только по нажатию на полосу.
    val currentMonth = now.today.ym == now.ym
    val shownPart = sel ?: now.partIndex
    val showPart = sel != null || currentMonth
    val part = now.parts.getOrNull(shownPart) ?: return
    Column(
        Modifier
            .fillMaxWidth()
            .background(Kit.Surface, RoundedCornerShape(Kit.RadiusBig))
            // Слова владельца 05.12: «зачем такое расстояние» над «Свободными деньгами». Строка
            // заголовка высокая из-за кнопки «Как посчитано» 48 dp, и заголовок центрировался
            // в ней: сверху выходила пустая полоса. Верх карточки держит 2 dp, заголовок
            // стоит в 14 dp от края, как обычный отступ карточки.
            .padding(start = 14.dp, end = 14.dp, top = 2.dp, bottom = 14.dp)
            .testTag("now-life-card")
            .tourTarget("now-life-card"),
        verticalArrangement = Arrangement.spacedBy(Kit.BlockGap),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Свободные деньги", Modifier.weight(1f), color = Kit.Text, fontSize = KitType.Emphasis.sp, fontWeight = FontWeight.Bold)
            val infoTarget = Modifier.size(Kit.Touch).clickable { onExplain(ExplainTarget.BOTH) }.semantics { contentDescription = "Как посчитано" }
            Box(infoTarget, contentAlignment = Alignment.Center) { KitIconView(KitIcon.INFO, Kit.Accent, 18.dp) }
        }
        LifeColumns(now, shownPart, showPart, spendable, canMoveRest, onMoveRest, onPickPeriod, onPickMonth, onExplain)
        if (now.finance && now.partResult(shownPart).v < 0L) {
            val excess = Kop(-now.partResult(shownPart).v)
            val reserved = now.spent(shownPart) - now.paidInPeriod(shownPart)
            Text(if (reserved.v > 0L) "В этом периоде запланировано ещё " + rubAmount(reserved) +
                ". С учётом плана не хватает " + rubAmount(excess) + "."
                else "Перерасход периода " + rubAmount(excess) + ". Учтён в остатке месяца.",
                Modifier.testTag("now-period-over"), color = Kit.Danger, fontSize = KitType.Label.sp)
        }
        if (currentMonth && shownPart == now.partIndex && spendable != null) {
            val assigned = now.financeCreditCards.filter { it.budget != null }
            if (assigned.isNotEmpty()) {
                MoneyRow("Со своих счетов", rubAmount(spendable.amount), tag = "now-budget-own")
                for (card in assigned) {
                    val plan = requireNotNull(card.budget)
                    MoneyRow("Карта «" + card.name + "»", rubAmount(card.forPurchases),
                        caption = "Из " + rubAmount(plan.assigned) + " до " + dayMonth(plan.through), tag = "now-budget-card-" + card.account.v)
                }
            }
        }
        if (currentMonth && shownPart == now.partIndex && (now.parts.size > 1 || now.spentMonth > now.paidInMonth)) {
            val paid = now.paidInMonth
            val budget = now.monthLife
            Text("За месяц потрачено " + rubAmount(paid) + " из " + rubAmount(budget),
                color = if (paid > budget) Kit.Danger else Kit.Muted, fontSize = KitType.Label.sp,
                modifier = Modifier.testTag("now-month-progress"))
            val pending = now.spentMonth - paid
            if (pending.v > 0L && (now.partResult(shownPart).v >= 0L || pending != now.spent(shownPart) - now.paidInPeriod(shownPart))) {
                Text("Ещё запланировано " + rubAmount(pending) + ". " +
                    if (now.monthLeft.v < 0L) "Сверх бюджета " + rubAmount(-now.monthLeft)
                    else "Останется " + rubAmount(now.monthLeft),
                    color = if (now.monthLeft.v < 0L) Kit.Danger else Kit.Muted, fontSize = KitType.Label.sp,
                    modifier = Modifier.testTag("now-month-planned"))
            }
        }
        if (now.parts.size > 1) MonthBar(now, onPick = { onPickPeriod(it) }, selected = if (showPart) shownPart else null)
        if (now.finance && currentMonth) {
            if (now.financeOnAccounts.v > 0L) {
                Text(
                    "Вне бюджета на жизнь: " + rubAmount(now.financeOnAccounts),
                    modifier = Modifier.testTag("now-finance-on-accounts"),
                    color = Kit.Text,
                    fontSize = KitType.Label.sp,
                )
            }
            if (now.financeMinShortfall.v > 0L) {
                Text(
                    "Не хватает до минимума на жизнь: " + rubAmount(now.financeMinShortfall),
                    modifier = Modifier.testTag("now-finance-min-shortfall"),
                    color = Kit.Warn,
                    fontSize = KitType.Label.sp,
                )
            }
            // firstGap относится к началу месяца. Текущий риск выводит SpendableWarning
            // по дневному остатку после последней сверки.
            val close = now.journalClose
            if (close != null) {
                Row(Modifier.fillMaxWidth().clickable { onExplain(ExplainTarget.MONTH) }.padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("На счетах к концу месяца", Modifier.weight(1f), color = Kit.Muted, fontSize = KitType.Label.sp)
                    Text(rubAmount(close), color = if (close.v < 0L) Kit.Warn else Kit.Text,
                        fontSize = KitType.Emphasis.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        // Исключение владельца 20.12: кредитка не свободные траты. Предупреждаем только когда
        // своих после обязательных платежей не осталось и приходится перехватить до зарплаты.
        if (currentMonth && spendable != null) SpendableWarning(spendable, onPlanRepay)
    }
}

/**
 * Две колонки карточки: месяц и период. На узком экране (320 dp) они встают друг под друга:
 * рядом каждому числу достаётся меньше половины ширины, и «50 000,00 ₽» рвётся посередине.
 */
@Composable
private fun LifeColumns(
    now: MoneyView,
    shownPart: Int,
    showPart: Boolean,
    spendable: Spendable?,
    canMoveRest: Boolean,
    onMoveRest: () -> Unit,
    onPickPeriod: (Int?) -> Unit,
    onPickMonth: () -> Unit,
    onExplain: (ExplainTarget) -> Unit,
) {
    val part = now.parts[shownPart]
    val current = now.ym == now.today.ym
    val selectedToday = shownPart == now.partIndex
    val viaCard = if (current && spendable != null) spendable.byCard else Kop(0)
    val monthSafe = if (viaCard.v > 0) Kop(now.monthLeft.v.coerceAtLeast(0L)) + viaCard else now.monthLeft
    val monthBudget = now.monthLife
    val shownPartSafe = if (current && selectedToday && spendable != null) spendable.totalForPurchases else now.left(shownPart)
    val partBudget = part.limit
    val currentLabel = if (viaCard.v > 0L) "Всего можно потратить" else "Можно потратить"
    if (current && selectedToday && now.parts.size == 1 && spendable != null &&
        monthSafe.v == shownPartSafe.v && !spendable.isBorrowing) {
        MoneyColumn(
            modifier = Modifier.fillMaxWidth().testTag("now-month-column"),
            title = "До " + dayMonth(part.end) + " включительно",
            left = shownPartSafe, spent = now.paidInMonth, budget = monthBudget,
            label = currentLabel, selected = true, state = ColumnState.CURRENT,
            onClick = { onExplain(ExplainTarget.BOTH) }, tag = "now-part-column",
            current = true, finance = now.finance, single = true,
        )
        return
    }
    val monthCell: @Composable (Modifier) -> Unit = { m ->
        MoneyColumn(
            modifier = m,
            // Название говорит назначение числа, а не месяц: «до конца месяца» это и есть лимит.
            title = if (now.isPast) {
                "Итог за " + monthTitle(now.ym.m)
            } else {
                "Свободные траты на " + monthTitle(now.ym.m).lowercase()
            },
            left = monthSafe,
            spent = now.paidInMonth,
            budget = monthBudget,
            label = if (current && spendable != null) "По плану на " + monthTitle(now.ym.m).lowercase() else null,
            selected = false,
            state = when {
                now.isPast -> ColumnState.PAST
                now.isFuture -> ColumnState.FUTURE
                else -> ColumnState.CURRENT
            },
            onClick = onPickMonth,
            onAmountClick = { onExplain(ExplainTarget.MONTH) },
            tag = "now-month-column",
            finance = now.finance,
        )
    }
    val partCell: @Composable (Modifier) -> Unit = { m ->
        MoneyColumn(
            modifier = m,
            single = true,
            title = if (current && selectedToday && spendable != null && spendable.until < part.end)
                "До поступления " + dayMonth(spendable.until)
            else partTitle(part, now.parts.getOrNull(shownPart + 1), now.closed(shownPart)),
            left = shownPartSafe,
            spent = now.paidInPeriod(shownPart),
            budget = partBudget,
            showSpent = !(current && selectedToday && spendable?.isBorrowing == true) && partBudget.v > 0L,
            label = if (current && selectedToday && spendable != null) {
                if (spendable.isBorrowing) "Своих до аванса" else currentLabel
            } else {
                null
            },
            selected = true,
            current = now.containsToday(shownPart),
            state = when {
                now.closed(shownPart) -> ColumnState.PAST
                now.containsToday(shownPart) -> ColumnState.CURRENT
                else -> ColumnState.FUTURE
            },
            onClick = { onPickPeriod(shownPart) },
            onAmountClick = { onExplain(ExplainTarget.PART) },
            tag = "now-part-column",
            finance = now.finance,
        )
    }
    val hint: @Composable (Modifier) -> Unit = { m ->
        if (now.isPast) {
            PastMonthSummary(now, canMoveRest, onMoveRest, m)
        } else {
            // В будущем месяце правой колонки нет. Пустое место объясняет, откуда взять период.
            Column(m.padding(start = 12.dp, top = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Дни периода", color = Kit.Muted, fontSize = KitType.Caption.sp)
                Text(
                    "Нажмите на полосу месяца: покажу дни периода, остаток и перерасход.",
                    color = Kit.Faint,
                    fontSize = KitType.Caption.sp,
                    lineHeight = 15.sp,
                )
            }
        }
    }
    if (showPart) {
        partCell(Modifier.fillMaxWidth())
        if (monthSafe != shownPartSafe || !selectedToday)
        Row(Modifier.fillMaxWidth().heightIn(min = Kit.Touch).testTag("now-month-column")
            .accessibleClick(onPickMonth, "Весь месяц, " + rubAmount(monthSafe)).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(if (now.isPast) "Итог месяца" else if (monthSafe.v < 0 && now.spentMonth > now.paidInMonth) "Сверх бюджета по плану" else if (monthSafe.v < 0) "Перерасход за месяц" else "До конца месяца",
                Modifier.weight(1f), color = Kit.Muted, fontSize = KitType.Label.sp)
            Text(rubAmount(monthSafe), Modifier.clickable { onExplain(ExplainTarget.MONTH) },
                color = if (monthSafe.v < 0L) Kit.Danger else Kit.Text,
                fontSize = KitType.Emphasis.sp, fontWeight = FontWeight.SemiBold)
            KitIconView(KitIcon.INFO, Kit.Accent, 18.dp)
        }
    } else {
        monthCell(Modifier.fillMaxWidth())
        hint(Modifier.fillMaxWidth())
    }
}

/**
 * Колонка карточки: осталось, потрачено, из бюджета и полоса израсходованного лимита.
 *
 * Панель периода тёмная в обеих темах, поэтому у неё свои цвета текста и полосы (03.12, `B-285`).
 * [selected] выделяет период, [current] говорит, что в нём сегодня.
 */
@Composable
private fun MoneyColumn(
    modifier: Modifier,
    title: String,
    left: Kop,
    spent: Kop,
    budget: Kop,
    label: String? = null,
    selected: Boolean,
    state: ColumnState,
    onClick: () -> Unit,
    tag: String,
    current: Boolean = false,
    onAmountClick: (() -> Unit)? = null,
    showSpent: Boolean = true,
    finance: Boolean = false,
    single: Boolean = false,
) {
    val shape = RoundedCornerShape(Kit.RadiusBig)
    val onPanel = selected && current
    val labelColor = when {
        onPanel -> Kit.PeriodMuted
        selected -> Kit.Soft
        else -> Kit.Muted
    }
    val amountColor = when {
        left.v < 0 && onPanel -> Kit.CurrentPeriodDanger
        left.v < 0 -> Kit.Danger
        onPanel -> Kit.PeriodText
        else -> Kit.Text
    }
    val over = spentOver(spent, budget)
    val barColor = when {
        over && onPanel -> Kit.CurrentPeriodDanger
        over -> Kit.Danger
        onPanel -> Kit.OnPeriodGood
        else -> Kit.Green
    }
    val overrun = finance && state == ColumnState.CURRENT && left.v < 0L
    val shownValue = if (overrun) Kop(-left.v) else left
    val shownLabel = if (overrun) "Перерасход" else label ?: leftLabel(left, state)
    val talk = title + ". " + shownLabel + " " + rubAmount(shownValue) +
        if (showSpent) ". " + spentText(spent, budget) else ""
    Column(
        modifier
            .background(androidx.compose.ui.graphics.Brush.linearGradient(
                if (onPanel) listOf(Kit.PeriodBg, Kit.PeriodEnd)
                else listOf(periodSurface(selected, current), periodSurface(selected, current))), shape)
            .accessibleClick(onClick, talk)
            .padding(if (onPanel) 18.dp else 12.dp)
            .testTag(tag),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            title,
            color = if (onPanel) Kit.PeriodText else Kit.Text,
            fontSize = KitType.Label.sp,
            fontWeight = FontWeight.SemiBold,
            // Две строки под заголовок заказаны в обеих карточках сразу: короткая подпись
            // не поднимает свои строки выше соседних (`B-394`).
            minLines = if (single) 1 else 2,
            maxLines = 3,
        )
        Text(shownLabel, color = labelColor, fontSize = KitType.Caption.sp)
        // Крупное число держим в физическом размере: при системном шрифте 2,0 оно иначе
        // не влезает в половину ширины и знак ₽ уезжает на вторую строку. Решение владельца 28.11:
        // сумма остаётся прежней, подписи растут. Правило и числа держит `MoneyAmountTest`.
        val scale = androidx.compose.ui.platform.LocalDensity.current.fontScale
        Text(
            if (single) rubAmount(shownValue) else rubAmountRound(shownValue),
            // Нажатие на само число открывает расчёт: так обещает учебная подсказка 1.08.
            modifier = if (onAmountClick != null) Modifier.clickable(onClick = onAmountClick) else Modifier,
            color = if (onPanel && !overrun && left.v >= 0L) Kit.OnPeriodGood else amountColor,
            fontSize = com.wolfpaw.consigliere.ui.kit.moneyAmountSp(if (onPanel && rubAmount(shownValue).length <= 14) 34f else 26f, scale).sp,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 2,
        )
        // Потрачено и бюджет видны вместе: из этого складывается остаток или экономия.
        // У перехвата шкалы расходов нет: занятые деньги банка не бюджет жизни.
        if (showSpent) {
            Text(
                spentText(spent, budget),
                color = labelColor,
                fontSize = KitType.Caption.sp,
                maxLines = 3,
            )
        }
        // Пустое место прижимает полосу к низу: при разной длине подписей полосы двух карточек
        // стоят на одной высоте (`B-394`).
        if (!single) Spacer(Modifier.weight(1f))
        // Полоса израсходованного лимита внизу карточки (решение владельца 03.12, `B-285`):
        // заполнение от потраченного к бюджету, зелёная в норме и красная при перерасходе.
        if (showSpent) {
            KitBar(
                permille = moneyLimitPermille(spent, budget),
                modifier = Modifier.padding(top = 6.dp).testTag(tag + "-limit"),
                color = barColor,
                track = if (onPanel) Kit.PeriodLine else Kit.Line,
                description = spentText(spent, budget),
            )
        }
    }
}

/**
 * Сколько тысячных лимита израсходовано: 1 100 из 45 214 это 24.
 *
 * Сравнение с пределом, а не денежная арифметика: копейки остаются копейками, делим только
 * для показа полосы. Перерасход упирается в 1000, отрицательное тратой не считается, а нулевой
 * бюджет полосы не имеет: делить не на что, и ноль не говорит «ничего не потрачено».
 */
internal fun moneyLimitPermille(spent: Kop, budget: Kop): Int {
    if (budget.v <= 0L || spent.v <= 0L) return 0
    val part = spent.v * 1_000L / budget.v
    return part.coerceIn(0L, 1_000L).toInt()
}

/** Перерасход: трата больше бюджета. Нулевой бюджет не перерасход, а отсутствие лимита. */
internal fun spentOver(spent: Kop, budget: Kop): Boolean = budget.v > 0L && spent.v > budget.v

/** Полоса месяца: сегменты по частям, заливка израсходованного, отметка «Сегодня». */
@Composable
private fun MonthBar(now: MoneyView, onPick: (Int) -> Unit, selected: Int?) {
    val scale = monthBarScale(now.parts) ?: return
    val totalDays = scale.totalDays.toFloat()
    Column(
        Modifier.fillMaxWidth().testTag("now-month-bar").tourTarget("now-month-bar"),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (now.today.ym == now.ym) {
            val f = monthBarFraction(now.today, scale)
            // Подпись, затем отдельный промежуток, в котором точка стоит ровно по центру.
            BoxWithConstraints(Modifier.fillMaxWidth().heightIn(min = 14.dp)) {
                val w = maxWidth
                // Подпись «Сегодня 22» при крупном шрифте шире: не обрезаем её.
                val labelWidth = (64f * minOf(1.8f, androidx.compose.ui.platform.LocalDensity.current.fontScale)).dp
                Box(
                    Modifier
                        .width(labelWidth)
                        .offset(x = (w * f - labelWidth / 2).coerceIn(0.dp, (w - labelWidth).coerceAtLeast(0.dp))),
                    contentAlignment = Alignment.Center,
                ) {
                    // Подпись опущена к точке на 3 пункта, точка остаётся над полосой на своём месте.
                    Text("Сегодня " + now.today.d, color = Kit.Text, fontSize = 10.sp, maxLines = 1, modifier = Modifier.offset(y = 3.dp))
                }
            }
            BoxWithConstraints(Modifier.fillMaxWidth().height(6.dp)) {
                val w = maxWidth
                Box(
                    Modifier
                        .offset(x = (w * f - 2.dp).coerceIn(0.dp, (w - 4.dp).coerceAtLeast(0.dp)))
                        .align(Alignment.CenterStart)
                        .size(4.dp)
                        .background(Kit.Text, RoundedCornerShape(2.dp)),
                )
            }
        }
        Row(Modifier.fillMaxWidth().height(12.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            // Дни до начала первой части остаются пустыми: профиль, начатый 6-го, не сдвигает
            // полосу влево, а показывает весь месяц и пустое место до старта (слова владельца 10.12).
            if (scale.leadDays > 0) Spacer(Modifier.weight(scale.leadDays.toFloat()))
            now.parts.forEachIndexed { i, p ->
                val weight = (p.end.epochDay - p.start.epochDay + 1).toFloat()
                Segment(now, i, p, weight / totalDays, selected == i) { onPick(i) }
            }
            if (scale.trailDays > 0) Spacer(Modifier.weight(scale.trailDays.toFloat()))
        }
        // Подписи дат ставятся точно под границами отрезков, а не растягиваются по всей ширине.
        BoxWithConstraints(Modifier.fillMaxWidth().heightIn(min = 14.dp)) {
            val w = maxWidth
            val marks = scale.marks.map { day ->
                day to ((day - scale.first.d).toFloat() / totalDays)
            }
            // Подписи не наезжают друг на друга: при 320 dp и шрифте 2,0 «30» и «31» слипались
            // в «3031» (`B-232`). Идём с конца, чтобы последний день месяца остался виден.
            val placed = mutableListOf<Float>()
            marks.asReversed().forEach { (day, f) ->
                val x = (w * f - 8.dp).coerceIn(0.dp, (w - 18.dp).coerceAtLeast(0.dp))
                if (placed.any { kotlin.math.abs(it - x.value) < 18f }) return@forEach
                placed += x.value
                Text(
                    "$day",
                    Modifier.offset(x = x),
                    color = Kit.Muted,
                    fontSize = 10.sp,
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * Отрезок месяца. Заливка это доля факта от лимита периода, а не прожитые дни.
 * Прошедший: зелёный на долю израсходованного. Перерасход: красный отрезок целиком и более тёмная
 * красная шкала, показывающая, во сколько раз потрачено больше нормы (100 процентов = вдвое).
 * Текущий: синий на долю факта. Будущий: серый.
 */
@Composable
private fun androidx.compose.foundation.layout.RowScope.Segment(
    now: MoneyView,
    i: Int,
    p: MonthPart,
    weight: Float,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val spent = now.paidInPeriod(i).v
    val norm = p.limit.v.coerceAtLeast(1L)
    val over = spent - norm
    val isOver = over > 0L
    val spentFrac = (spent.toFloat() / norm).coerceIn(0f, 1f)
    val savedFrac = (1f - spentFrac).coerceIn(0f, 1f)
    Box(
        Modifier
            .weight(weight)
            .height(12.dp)
            .clip(RoundedCornerShape(6.dp))
            .then(if (selected) Modifier.border(2.dp, Kit.Accent, RoundedCornerShape(6.dp)) else Modifier)
            .background(Kit.SurfaceHigh)
            .accessibleClick(onClick = onClick, description = "Период " + dayRange(p.start, p.end)),
    ) {
        when {
            // Перерасход: красный отрезок и тёмная шкала доли перерасхода, 100 процентов это две нормы.
            isOver -> {
                Box(Modifier.fillMaxSize().background(Kit.Danger))
                val extra = (over.toFloat() / norm).coerceIn(0f, 1f)
                if (extra > 0f) Box(Modifier.fillMaxWidth(extra).fillMaxHeight().background(Kit.DangerDeep))
            }
            // Закрытая часть: зелёным потраченное, тёмно-зелёным сэкономленное.
            now.closed(i) -> {
                Row(Modifier.fillMaxSize()) {
                    if (spentFrac > 0f) Box(Modifier.weight(spentFrac).fillMaxHeight().background(Kit.Green))
                    if (savedFrac > 0f) Box(Modifier.weight(savedFrac).fillMaxHeight().background(Kit.GreenDeep))
                }
            }
            // Текущая часть: синяя заливка на долю факта от лимита, а не на прожитые дни.
            now.containsToday(i) -> if (spentFrac > 0f) {
                Box(Modifier.fillMaxWidth(spentFrac).fillMaxHeight().background(Kit.Accent))
            }
            // Будущая часть: пусто, только подложка.
            else -> Unit
        }
    }
}

/**
 * Суммы главного: три числа всегда, без сворачивания.
 *
 * Решение владельца 03.12: «Верни отображение трех сумм на главном экране». Свернуть надо было
 * верхнюю информацию в окне сверки на «Плане», а не этот блок: свои деньги, доступно по картам
 * и накопления это три разные величины, и складывать их нельзя.
 */
/**
 * Подпись лимита карты одна на всё приложение (решения владельца 03.12 и 12.12, `B-284`, `B-496`).
 *
 * `[СЛОВА]` 12.12, вопрос В8 ревью: «Вариант В, «Доступно по картам» везде». До волны 245 одно
 * и то же число называлось двумя словами: на главном и в сверке одним, в карточке карты и в мастере
 * другим. Число при этом одно: лимит карты минус долг, переплата в него не входит и своим деньгам
 * оно не равно. Прежних двух слов в коде экранов нет: их держит `CardAvailableLabelTest`.
 */
internal const val CARD_AVAILABLE_LABEL: String = "Доступно по картам"

@Composable
private fun MetricsRow(now: MoneyView, onReconcile: () -> Unit) {
    // Счёт в валюте без курса не входит ни в одну сумму и не показывает ноль: он стоит отдельной строкой.
    val missing = now.withoutRate
    val approx = now.estimates.filter { it.approx && !it.rateMissing }
    val stacked = metricsStacked(androidx.compose.ui.platform.LocalDensity.current.fontScale)
    val last = now.observations.maxByOrNull { it.date }?.date
    Column(
        Modifier
            .fillMaxWidth()
            // Три суммы это один вход в сверку (слова владельца 04.12): нажатие на любую из них
            // открывает тот же список счетов, что и подпись даты. Диктор читает все три числа
            // из подписи узла: `clearAndSetSemantics` стирает тексты внутри (`B-308`).
            .accessibleClick(onReconcile, metricsTalk(now.ownMoney, now.freeCredit, now.savings, last))
            .background(Kit.Surface, RoundedCornerShape(Kit.Radius))
            .padding(vertical = 12.dp)
            .testTag("now-metrics"),
    ) {
        if (stacked) {
            // Крупный шрифт: три суммы в строку не влезают. Каждая становится своей строкой,
            // подпись слева, число справа, как в остальных строках приложения.
            MetricLine(KitIcon.CASH, "Свои деньги", now.ownMoney)
            MetricDivider()
            MetricLine(KitIcon.CARD, CARD_AVAILABLE_LABEL, now.freeCredit)
            MetricDivider()
            MetricLine(KitIcon.TARGET, "Накопления", now.savings)
        } else {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Metric(Modifier.weight(1f), KitIcon.CASH, "Свои деньги", now.ownMoney)
                VerticalDivider()
                Metric(Modifier.weight(1f), KitIcon.CARD, CARD_AVAILABLE_LABEL, now.freeCredit)
                VerticalDivider()
                Metric(Modifier.weight(1f), KitIcon.TARGET, "Накопления", now.savings)
            }
        }
        // Кредитка по снимку FinanceCredit: сумма только когда движок её доказал, иначе
        // предупреждение вместо нуля. Старая оценка «лимит минус долг» остаётся строкой выше.
        val creditLine = financeCreditText(now)
        if (creditLine != null) {
            Text(
                creditLine,
                Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 12.dp, top = 10.dp)
                    .testTag("now-finance-credit"),
                color = if (now.financeCreditAvailable?.calculated == true) Kit.Text else Kit.Warn,
                fontSize = KitType.Caption.sp,
                lineHeight = 15.sp,
            )
        }
        // Дата последней сверки стоит внизу блока сумм, а не отдельной строкой ниже (решение
        // владельца 30.11, `B-204`): числа и дата, которой им можно верить, читаются вместе.
        // Слова владельца 04.12: подпись выровнена по правому краю и без значка вопроса.
        Text(
            reconcileStamp(last),
            Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 12.dp, top = 10.dp)
                .testTag("now-reconcile-line"),
            color = Kit.Muted,
            fontSize = KitType.Small.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.End,
        )
        // Явной строки «На счетах» больше нет: слова владельца 09.12 (`B-396`), блок трёх сумм
        // и так нажимается целиком, а вторая подпись внутри него только повторяла вход.
        if (missing.isNotEmpty()) {
            Text(
                "Валютные счета ждут курс: " + missing.joinToString(", ") { foreignAmount(it) } +
                    ". В рубли они попадут, когда появится курс; его можно вписать в строке счёта при сверке " +
                    "или в «Данных», раздел «Валюты и курсы».",
                Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 8.dp).testTag("now-rate-missing"),
                color = Kit.Warn,
                fontSize = KitType.Caption.sp,
                lineHeight = 15.sp,
            )
        } else if (approx.isNotEmpty()) {
            Text(
                "Курса на эту дату нет: сумма счёта «" + approx.first().name + "» посчитана по самому раннему курсу.",
                Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 8.dp).testTag("now-rate-approx"),
                color = Kit.Muted,
                fontSize = KitType.Caption.sp,
                lineHeight = 15.sp,
            )
        }
        // Несверенные счета входят в сумму начальным остатком. Человек видит, по каким счетам
        // число может быть старым, и решает, сверять ли их сейчас (решение владельца 11.12).
        val stale = now.unchecked
        if (stale.isNotEmpty()) {
            val names = stale.joinToString(", ") { it.name }
            Text(
                if (stale.size == 1) {
                    "Не сверен 1 счёт: " + names + ". Остаток может быть старым."
                } else {
                    "Не сверены " + stale.size + " " + countWord(stale.size, "счёт", "счёта", "счетов") +
                        ": " + names + ". Остатки могут быть старыми."
                },
                Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 8.dp).testTag("now-unchecked"),
                color = Kit.Muted,
                fontSize = KitType.Caption.sp,
                lineHeight = 15.sp,
            )
        }
    }
}

/** Сколько дошло до счёта-получателя: сумма в его валюте по курсу на день перевода. */
private fun creditedText(t: TransferMove, profile: com.wolfpaw.consigliere.core.model.Profile?): String {
    val currency = profile?.accounts?.firstOrNull { it.id == t.to }?.currency
        ?: com.wolfpaw.consigliere.core.Currencies.rub.code
    return moneyText(t.creditedMinor.v, currency)
}

/** Счёт в валюте без курса: название и остаток в своей валюте, у карты ещё и долг. */
private fun foreignAmount(a: AccountEstimate): String {
    val own = "«" + a.name + " " + moneyText(a.balance.v, a.currency)
    return if (a.debt.v > 0L) own + ", долг " + moneyText(a.debt.v, a.currency) + "»" else own + "»"
}

/** Тонкая черта между суммами в строке: разделяет, но не рисует рамку. */
@Composable
private fun VerticalDivider() {
    Box(Modifier.size(width = 1.dp, height = 44.dp).background(Kit.Line))
}

/** Та же черта в столбце: горизонтальная, на всю ширину блока. */
@Composable
private fun MetricDivider() {
    Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp).height(1.dp).background(Kit.Line))
}

/** Строка суммы при крупном шрифте: значок, подпись, число справа. */
@Composable
private fun MetricLine(icon: KitIcon, label: String, value: Kop) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = Kit.Touch).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        KitIconView(icon, Kit.Muted, 18.dp)
        Text(label, Modifier.weight(1f), color = Kit.Muted, fontSize = KitType.Label.sp, maxLines = 2)
        Text(rubAmountRound(value), color = Kit.Text, fontSize = KitType.Emphasis.sp, fontWeight = FontWeight.Bold, maxLines = 2, textAlign = TextAlign.End)
    }
}

/** Раскладка трёх сумм: до 1,25 шрифта в строку, с 1,25 в столбец (единый порог `fontStepOf`). */
internal fun metricsStacked(fontScale: Float): Boolean = fontStepOf(fontScale).isBig

/** Одна из трёх сумм: значок, подпись, значение. Складывать их нельзя, это разные величины. */
@Composable
private fun Metric(modifier: Modifier, icon: KitIcon, label: String, value: Kop) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Box(Modifier.height(18.dp), contentAlignment = Alignment.Center) { KitIconView(icon, Kit.Muted, 18.dp) }
        Box(Modifier.heightIn(min = 26.dp), contentAlignment = Alignment.Center) {
            Text(label, color = Kit.Muted, fontSize = 10.sp, textAlign = TextAlign.Center, maxLines = 2)
        }
        Text(
            rubAmountRound(value),
            color = Kit.Text,
            fontSize = KitType.Body.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
    }
}

/**
 * Дата сверки словами и числом: «Дата последней сверки: 15.11.26» (`B-204`).
 *
 * До волны 81 строка стояла отдельным блоком и говорила «Остатки сверены 15 ноября». Владелец
 * попросил дату числом и место внизу блока трёх сумм: там она отвечает, можно ли верить числам.
 * Пустая история говорит «не было», а не прячется.
 */
internal fun reconcileStamp(last: com.wolfpaw.consigliere.core.Date?): String {
    if (last == null) return "Дата последней сверки: не было"
    fun two(v: Int): String = v.toString().padStart(2, '0')
    return "Дата последней сверки: " + two(last.d) + "." + two(last.m) + "." + two(last.y % 100)
}

/**
 * Подпись блока трёх сумм для диктора: все три числа и дата сверки одной строкой (`B-308`).
 *
 * До волны 185 узел читался только как «Сверить остатки. Дата…»: `clearAndSetSemantics` стирал
 * подписи и числа внутри блока, и слепой человек не слышал ни «Свои деньги», ни «Накопления».
 * Числа берутся с копейками, а не округлёнными: в озвучивании место есть, и терять точность незачем.
 */
internal fun metricsTalk(
    own: com.wolfpaw.consigliere.core.Kop,
    credit: com.wolfpaw.consigliere.core.Kop,
    savings: com.wolfpaw.consigliere.core.Kop,
    last: com.wolfpaw.consigliere.core.Date?,
): String = "Сверить остатки. Свои деньги " + rubAmount(own) +
    ". " + CARD_AVAILABLE_LABEL + " " + rubAmount(credit) +
    ". Накопления " + rubAmount(savings) + ". " + reconcileStamp(last)



/**
 * Жизнь выше расчёта: приложение не понижает сумму само (FIN-LEVEL). Оно называет разницу и даёт
 * выбор: понизить жизнь до расчёта, урезать досрочку или перенести цель. Здесь работает первый.
 */
@Composable
private fun LevelOffer(state: AppState, now: MoneyView) {
    // В нехватке предлагать нечего: жизнь уже ноль, вопрос только в том, чего не хватает.
    if (!now.levelAboveCapacity || now.short) return
    val capacity = now.month.capacity
    val gap = now.levelGap
    // Второй путь есть только тогда, когда есть что урезать: без регулярной досрочки
    // кнопка обещала бы то, чего нет.
    val monthly = state.profile?.goalMonthly?.v ?: 0L
    val canCut = monthly > 0L && gap.v > 0L
    // Подбор суммы строит несколько планов и на телефоне занимает секунды: считаем его
    // в фоне, а кнопки на это время гаснут. Иначе нажатие замораживает экран (пойман ANR).
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    Column(
        Modifier
            .fillMaxWidth()
            // Слова владельца 09.12 (`B-399`): это блок предупреждений, значит и цвет у него
            // предупреждения, а не обычной карточки (`B-400`).
            .background(Kit.Warn.copy(alpha = 0.14f), RoundedCornerShape(Kit.Radius))
            .padding(12.dp)
            .testTag("level-offer"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            KitIconView(KitIcon.WARN, Kit.Warn, 16.dp)
            Text("Свободные траты выше расчёта", color = Kit.Warn, fontSize = KitType.Body.sp, fontWeight = FontWeight.SemiBold)
        }
        Text(
            "Сейчас на жизнь " + rubText(now.month.level) + "\u00A0₽" +
                ", расчёт даёт " + rubText(capacity) + "\u00A0₽" +
                ". Разрыв " + rubText(gap) + "\u00A0₽. Сумму сам не понижаю: выбор ваш.",
            color = Kit.Text,
            fontSize = KitType.Label.sp,
            lineHeight = 18.sp,
        )
        // Две кнопки одной ширины: первая понижает жизнь, вторая забирает разрыв из досрочки.
        // Ряд из двух подписей на 360 dp режет «Взять из досрочки», поэтому кнопки стоят
        // друг под другом и выровнены по ширине блока.
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            KitButton(
                "Понизить траты",
                Modifier.fillMaxWidth().testTag("level-lower"),
                fullWidth = true,
                enabled = !busy,
            ) {
                state.edit { p -> p.withLevel(now.today, capacity) }
            }
            if (canCut) {
                KitButton(
                    if (busy) "Считаю" else "Из досрочки",
                    Modifier.fillMaxWidth().testTag("level-from-prepay"),
                    secondary = true,
                    fullWidth = true,
                    enabled = !busy,
                    description = "Взять из досрочки: сумма на цели уменьшится, жизнь останется прежней",
                ) {
                    // Сумму подбирает расчёт: урезание досрочки поднимает жизнь не на свою
                    // величину, часть освободившихся денег уходит в проценты банку.
                    val profileForCut = state.profile ?: return@KitButton
                    busy = true
                    scope.launch {
                        val cut = withContext(Dispatchers.Default) {
                            goalCutToClose(now.ym, now.month.level, profileForCut, state.asOf)
                        }
                        if (cut.v > 0L) state.edit { p -> p.withGoalCut(now.ym, cut) }
                        busy = false
                    }
                }
            }
        }
        Text(
            if (canCut) {
                "Взять из досрочки значит уменьшить сумму на цели с этого месяца. Доля " +
                    "освободившихся денег уйдёт в проценты банку: долг закроется позже, " +
                    "поэтому цели урежутся больше разрыва. Жизнь останется прежней."
            } else {
                "Регулярной досрочки в этом месяце нет: перенести цель можно в «Целях»."
            },
            color = Kit.Muted,
            fontSize = KitType.Small.sp,
        )
    }
}

/**
 * Советы карточки «Рекомендации»: подсказка, а не требование.
 *
 * Сверки здесь нет: её совет несёт строка «Остатки ещё не сверялись» над карточкой, и второй
 * такой же текст дублировал бы одну мысль дважды. Список пуст значит, что говорить нечего
 * и карточки на экране нет.
 */
internal fun tipTexts(over: Kop, errors: List<String>, short: Boolean, levelAbove: Boolean, levelGap: Kop): List<String> =
    buildList {
        if (over.v > 0L) add(
            "В этом периоде перерасход " + rubAmount(over) +
                ". Сумма уже учтена в остатке месяца и прогнозе.",
        )
        errors.forEach { err -> add(err) }
        if (short) add("Обязательства больше доходов: даже при нулевой жизни платежи не покрываются.")
        if (levelAbove) {
            add(
                "Свободные траты выше расчёта на " + rubAmount(levelGap) +
                    ". Так бывает после перерасхода: понизить траты, урезать досрочку или перенести цель.",
            )
        }
    }

/**
 * «Рекомендации»: подсказка, а не требование. Показывается только когда есть что сказать:
 * часть ушла в перерасход, сверка не применилась, своих денег не хватает, жизнь выше расчёта.
 */
@Composable
private fun TipsCard(tips: List<String>) {
    // Тексты приходят готовыми: по ним же решается, стоять ли карточке в списке блоков.
    if (tips.isEmpty()) return
    Column(
        Modifier
            .fillMaxWidth()
            .background(Kit.TipsBg, RoundedCornerShape(14.dp))
            .padding(12.dp)
            .testTag("now-tips"),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            // Лампочка ушла (слова владельца 09.12, `B-398`): она не нравилась, а слово
            // «Рекомендации» и цвет подложки уже говорят, что это совет.
            Text("Рекомендации", color = Kit.TipsText, fontSize = KitType.Label.sp, fontWeight = FontWeight.Bold)
        }
        tips.forEach { Text(it, color = Kit.TipsText, fontSize = KitType.Label.sp) }
    }
}

/**
 * Заголовок ленты месяца: всегда месяц целиком, даже когда в карточке выбран период.
 * «Декабрь по дням» отвечает ленте транзакций за весь месяц (слова владельца 16.12).
 */
internal fun feedTitle(now: MoneyView): String =
    titleCase(monthTitle(now.ym.m)) + " по дням"

@Composable
private fun FeedHead(now: MoneyView, onSearch: () -> Unit) {
    val title = feedTitle(now)
    // На 320 dp и шрифте 2,0 заголовок и «+ Операция» в одну строку не влезают: заголовок
    // рвался слева, а кнопка справа. Тогда кнопка остаётся со значком, а название встаёт строкой выше.
    val stacked = com.wolfpaw.consigliere.ui.kit.fontStepOf(
        androidx.compose.ui.platform.LocalDensity.current.fontScale,
    ).isBig
    val rowModifier = Modifier.fillMaxWidth().padding(top = 2.dp)
        .testTag("money-feed-head").tourTarget("money-feed-head")
    if (stacked) {
        Column(rowModifier, verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(4.dp)) {
            Text(title, color = Kit.Text, fontSize = KitType.Title.sp, fontWeight = FontWeight.Bold)
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    Modifier
                        .size(Kit.Touch)
                        .accessibleClick(onSearch, "Поиск по записям")
                        .testTag("money-search"),
                    contentAlignment = Alignment.Center,
                ) {
                    KitIconView(KitIcon.SEARCH, Kit.Muted, 20.dp)
                }
            }
        }
        return
    }
    Row(rowModifier, verticalAlignment = Alignment.CenterVertically) {
        Text(
            title,
            Modifier.weight(1f),
            color = Kit.Text,
            fontSize = KitType.Title.sp,
            fontWeight = FontWeight.Bold,
        )
        // Поиск рядом с записью: старую покупку ищут словом или суммой, а не листанием месяцев.
        Box(
            Modifier
                .size(Kit.Touch)
                .accessibleClick(onSearch, "Поиск по записям")
                .testTag("money-search"),
            contentAlignment = Alignment.Center,
        ) {
            KitIconView(KitIcon.SEARCH, Kit.Muted, 20.dp)
        }
    }
}

/**
 * Строка ленты по её виду: свёрнутые прошедшие дни, название дня, плановая строка или запись человека.
 * Каждая строка это отдельный элемент ленивого списка, поэтому в месяце с тысячами записей
 * собираются только видимые строки (B-17).
 */
@Composable
private fun FeedLineView(
    line: FeedLine,
    now: MoneyView,
    profile: com.wolfpaw.consigliere.core.model.Profile?,
    onTogglePast: () -> Unit,
    onOp: (Op) -> Unit,
    onFlow: (Flow) -> Unit,
    onAttach: () -> Unit = {},
) {
    when (line) {
        is FeedLine.PastCollapsed -> Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = Kit.Touch)
                .background(Kit.Surface, RoundedCornerShape(Kit.RadiusSmall))
                .accessibleClick(onClick = onTogglePast, description = "Показать прошедшие дни: " + pastDaysLabel(line.first, line.last, line.ops)),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            KitIconView(KitIcon.DOWN, Kit.Muted, 16.dp)
            Text(
                pastDaysLabel(line.first, line.last, line.ops),
                color = Kit.Soft,
                fontSize = KitType.Body.sp,
                modifier = Modifier.weight(1f),
                maxLines = 1,
            )
            Text("−" + rubText(line.spent), color = Kit.Text, fontSize = KitType.Body.sp, fontWeight = FontWeight.Bold)
        }

        is FeedLine.PastExpanded -> Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = Kit.Touch)
                .accessibleClick(onClick = onTogglePast, description = "Свернуть прошедшие дни"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            KitIconView(KitIcon.UP, Kit.Muted, 16.dp)
            Text("Свернуть прошедшие дни", color = Kit.Muted, fontSize = KitType.Label.sp)
        }

        is FeedLine.DayHead -> {
            val words = "${line.date.d} " + monthName(line.date.m).uppercase() + ", " + weekdayShort(line.date).uppercase()
            if (line.today) TodayLine(words + " · СЕГОДНЯ") else DayLabel(words)
        }

        is FeedLine.Planned -> {
            val f = line.flow
            val future = f.date > now.today
            val transfer = if (f.kind == FlowKind.TRANSFER) now.transfers.firstOrNull { it.id.v == f.ref } else null
            if (transfer != null) {
                TransferLines(transfer, profile?.accounts.orEmpty(), f.amount, "flow-line-" + f.ref) { onFlow(f) }
            } else {
                FlowLine(f, future, profile?.accounts.orEmpty(), onAttach) { onFlow(f) }
            }
        }

        is FeedLine.Recorded -> OpLine(line.op, profile, now.transfers.firstOrNull { it.id == line.op.id }) { onOp(line.op) }

        // Снятие видно двумя строками: наличные и комиссия это два разных числа.
        is FeedLine.RecordedCash -> CashOpLine(line.op, line.line, first = line.first, profile = profile) { onOp(line.op) }

        // Недостача, найденная сверкой, это трата «Без категории» того дня (слова владельца 17.12).
        is FeedLine.Reconciled -> ReconciledLine(line.date, line.amount)

        // Фактические строки выше этой черты, будущий план ниже. Она не привязана к заголовку
        // сегодняшнего дня: иначе сегодняшняя трата оказывалась бы по другую сторону от факта.
        is FeedLine.PlanBoundary -> PlanBoundaryLine()

        // Пустой месяц говорит словами: заголовок дня без записей ничего не объясняет (B-79).
        is FeedLine.Nothing -> KitEmpty(line.words, Modifier.testTag("money-feed-empty"))
    }
}

/**
 * Строка «Без категории» сверки на дне сверки: расход или доход по знаку разницы.
 *
 * Слова владельца 17.12: разница сверки пишется на дату сверки, как автоматические доходы
 * и платежи; денег стало больше - доход, стало меньше - расход. Сумма уже входит в расход
 * части через поправку сверки, строка только показывает её.
 */
@Composable
private fun ReconciledLine(date: Date, amount: Kop) {
    val income = amount.v > 0L
    val sign = if (income) "+" else "−"
    val money = moneyText(kotlin.math.abs(amount.v), com.wolfpaw.consigliere.core.Currencies.rub.code)
    val talk = "Без категории, сверка, " + sign + money
    Row(
        Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) { contentDescription = talk }
            .padding(vertical = 7.dp)
            .testTag("money-reconciled-" + date),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier.size(32.dp)
                .background(if (income) Kit.Green.copy(alpha = 0.14f) else Kit.Warn.copy(alpha = 0.14f), RoundedCornerShape(Kit.Radius)),
            contentAlignment = Alignment.Center,
        ) {
            if (income) {
                KitIconView(KitIcon.PLUS, Kit.Green, 16.dp)
            } else {
                CategoryIcon(categoryGlyph(""), categoryColor(""), 18.dp, label = "Без категории")
            }
        }
        Column(Modifier.weight(1f)) {
            Text("Без категории", color = Kit.Text, fontSize = KitType.Emphasis.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("сверка · " + dateLabel(date), color = Kit.Muted, fontSize = KitType.Small.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(
            sign + money,
            color = if (income) Kit.Green else Kit.Danger,
            fontSize = KitType.Emphasis.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

/**
 * Подпись счёта у строки дохода (решение владельца 29.11, `B-115`).
 *
 * Раньше строка дохода всегда писала «Карта», даже когда счёт не был указан: это было утверждение
 * о том, чего приложение не знает. Теперь стоит имя настоящего счёта, а без счёта честные слова
 * «счёт не указан»: деньги идут из общей суммы, и это правда.
 */
internal fun incomeAccountLine(accounts: List<Account>, account: String?): String {
    if (account == null) return "по расчёту · Наличные"
    // Номер счёта человеку ничего не говорит: если счёт удалён или не найден в списке,
    // пишем об этом словами, а не показываем acc-cash (ревью 20.12, B-695).
    val name = accounts.firstOrNull { it.id.v == account }?.name ?: return "по расчёту · Счёт не найден"
    return "по расчёту · " + name
}

/** Счёт дохода не найден в профиле: строке нужен переход к привязке (B-695). */
internal fun incomeAccountMissing(accounts: List<Account>, account: String?): Boolean =
    account != null && accounts.none { it.id.v == account }

/** Плановая строка: доход или обязательство. Знак суммы ставит только показ. */
@Composable
private fun TransferLines(move: TransferMove, accounts: List<Account>, amount: Kop, tag: String, onClick: () -> Unit) {
    val from = accounts.firstOrNull { it.id == move.from }
    val to = accounts.firstOrNull { it.id == move.to }
    val source = from?.name ?: move.from.v
    val target = to?.name ?: move.to.v
    MoneyRow(source, "−" + moneyText(kotlin.math.abs(amount.v), from?.currency ?: "RUB"),
        tag + "-out", caption = "Перевод на «" + target + "»", onClick = onClick)
    MoneyRow(target, "+" + moneyText(move.creditedMinor.v, to?.currency ?: "RUB"),
        tag + "-in", caption = "Перевод с «" + source + "»", onClick = onClick)
}

@Composable
private fun FlowLine(
    f: Flow,
    planned: Boolean,
    accounts: List<Account>,
    onAttach: () -> Unit = {},
    onClick: () -> Unit = {},
) {
    val income = f.kind == FlowKind.INCOME
    val title = f.title
    val sub = when (f.kind) {
        FlowKind.INCOME -> incomeAccountLine(accounts, f.account)
        FlowKind.PREPAY -> "по плану"
        FlowKind.PAYMENT -> if (f.ref.startsWith("loan:")) "платёж по графику" else "каждый месяц"
        FlowKind.GOAL -> "перевод в цель"
        FlowKind.SPEND -> if (f.ref.startsWith("series:")) "по серии" else "разово"
        FlowKind.TRANSFER -> {
            val from = accounts.firstOrNull { it.id.v == f.account }?.name
            listOfNotNull(from?.let { "с «" + it + "»" }, "по серии").joinToString(" · ")
        }
    }
    Row(
        Modifier
            .fillMaxWidth()
            .accessibleClick(onClick, title + ", " + factText(f.kind, f.amount))
            .padding(vertical = 7.dp)
            .testTag("flow-line-" + f.ref + "-" + f.date),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val transfer = f.kind == FlowKind.TRANSFER
        Box(
            Modifier.size(32.dp).background(
                when {
                    income -> Kit.Green.copy(alpha = 0.14f)
                    transfer -> Kit.Accent.copy(alpha = 0.14f)
                    else -> Kit.SurfaceHigh
                },
                RoundedCornerShape(Kit.Radius),
            ),
            contentAlignment = Alignment.Center,
        ) {
            KitIconView(
                when {
                    income -> KitIcon.PLUS
                    transfer -> KitIcon.RIGHT
                    f.kind == FlowKind.PREPAY -> KitIcon.BOLT
                    else -> KitIcon.DOT
                },
                when {
                    income -> Kit.Green
                    transfer -> Kit.Accent
                    else -> Kit.Muted
                },
                16.dp,
            )
        }
        Column(Modifier.weight(1f)) {
            Text(title, color = if (planned) Kit.Soft else Kit.Text, fontSize = KitType.Emphasis.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(sub, color = Kit.Muted, fontSize = KitType.Small.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (f.kind == FlowKind.INCOME && incomeAccountMissing(accounts, f.account)) {
                Text(
                    "Привязать",
                    color = Kit.Accent,
                    fontSize = KitType.Small.sp,
                    modifier = Modifier
                        .testTag("flow-attach-" + f.ref)
                        .accessibleClick(onClick = onAttach, description = "Привязать доход к счёту"),
                )
            }
        }
        Text(
            factText(f.kind, f.amount),
            // Слова владельца 04.12: приходы зелёные, расходы красные, в том числе плановые строки.
            // Перевод между своими счетами не трата и не приход: цвет обычный.
            color = when {
                income -> Kit.Green
                f.kind == FlowKind.TRANSFER -> Kit.Text
                else -> Kit.Danger
            },
            fontSize = KitType.Emphasis.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

/**
 * Заголовок записи в ленте: у перевода без названия это «Перевод», а не «Запись».
 * Перевод без названия больше не выглядит тратой с неизвестной категорией.
 */
internal fun opLineTitle(op: Op, category: String): String =
    op.note.ifBlank {
        when {
            op.kind == OpKind.TRANSFER -> "Перевод"
            category.isNotBlank() -> category
            else -> "Запись"
        }
    }

/** Счета перевода для подписи строки: «с «ВТБ · карта» на «Сбер · копилка»». */
internal fun transferPartiesLine(op: Op, profile: com.wolfpaw.consigliere.core.model.Profile?): String {
    if (op.kind != OpKind.TRANSFER) return ""
    val from = profile?.accounts?.firstOrNull { it.id == op.account }?.name
    val to = op.to?.let { id -> profile?.accounts?.firstOrNull { it.id == id }?.name }
    return listOfNotNull(from?.let { "с «" + it + "»" }, to?.let { "на «" + it + "»" })
        .joinToString(" ")
}

/** Запись человека в ленте. */
@Composable
private fun OpLine(
    op: Op,
    profile: com.wolfpaw.consigliere.core.model.Profile?,
    transfer: TransferMove?,
    onClick: () -> Unit,
) {
    if (op.kind == OpKind.TRANSFER && transfer != null) {
        TransferLines(transfer, profile?.accounts.orEmpty(), op.amount, "op-line-" + op.id.v, onClick)
        return
    }
    val category = profile?.let { com.wolfpaw.consigliere.core.model.categoryNameFor(it, op) } ?: op.category
    val positive = op.amount.v > 0
    val isTransfer = op.kind == OpKind.TRANSFER
    val title = opLineTitle(op, category)
    val parties = transferPartiesLine(op, profile)
    // Сумма записи живёт в валюте её счёта, а рублёвый эквивалент считается по снимку курса:
    // прошлое не пересчитывается сегодняшним курсом.
    val currency = profile?.accounts?.firstOrNull { it.id == op.account }?.currency
        ?: com.wolfpaw.consigliere.core.Currencies.rub.code
    val foreign = com.wolfpaw.consigliere.core.Currencies.code(currency) !=
        com.wolfpaw.consigliere.core.Currencies.rub.code
    val rubEquivalent = op.rubEquivalent(profile?.accounts.orEmpty())
    val talk = listOfNotNull(
        title,
        parties.takeIf { it.isNotBlank() },
        (if (positive) "+" else "−") + moneyText(kotlin.math.abs(op.amount.v), currency),
    ).joinToString(", ")
    Row(
        Modifier
            .fillMaxWidth()
            .accessibleClick(onClick, talk)
            .padding(vertical = 7.dp)
            .testTag("op-line-" + op.id.v),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier.size(32.dp).background(
                when {
                    isTransfer -> Kit.Accent.copy(alpha = 0.14f)
                    positive -> Kit.Green.copy(alpha = 0.14f)
                    else -> Kit.Warn.copy(alpha = 0.14f)
                },
                RoundedCornerShape(Kit.Radius),
            ),
            contentAlignment = Alignment.Center,
        ) {
            when {
                isTransfer -> KitIconView(KitIcon.RIGHT, Kit.Accent, 16.dp)
                positive -> KitIconView(KitIcon.PLUS, Kit.Green, 16.dp)
                else -> CategoryIcon(categoryGlyph(category), categoryColor(category), 18.dp, label = category)
            }
        }
        Column(Modifier.weight(1f)) {
            Text(title, color = Kit.Text, fontSize = KitType.Emphasis.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val sub = listOfNotNull(
                parties.takeIf { it.isNotBlank() },
                category.takeIf { it.isNotBlank() && it != op.note && !isTransfer },
                if (op.kind.name == "RECONCILE") "сверка" else null,
                // Снятие наличных: комиссия банка отдельно от суммы на руки, она увеличила долг карты.
                if (op.fee.v > 0L) "комиссия " + moneyText(op.fee.v, currency) + ", долг вырос" else null,
                if (foreign) "≈ " + rubText(rubEquivalent) + "\u00A0₽ по курсу" else null,
                // Перевод между валютами: сколько дошло до получателя и сколько съело округление.
                if (transfer != null && transfer.cross) "зачислено " + creditedText(transfer, profile) else null,
                if (transfer != null && transfer.cross) "разница курса " + rubText(transfer.difference) + "\u00A0₽" else null,
            ).joinToString(" · ")
            if (sub.isNotEmpty()) Text(sub, color = Kit.Muted, fontSize = KitType.Small.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(
            (if (positive) "+" else "−") + moneyText(kotlin.math.abs(op.amount.v), currency),
            // Слова владельца 04.12: приход зелёный, расход красный. Перевод и сверка не доход
            // и не трата, поэтому остаются обычным цветом текста.
            color = when (op.kind) {
                OpKind.INCOME -> Kit.Green
                OpKind.SPEND -> Kit.Danger
                else -> Kit.Text
            },
            fontSize = KitType.Emphasis.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

/**
 * Строка записи снятия (FIN-CARD-CASH): наличные и комиссия отдельными строками.
 *
 * Первая строка это сама запись: название человека, счёт получателя или подсказка, что счёта нет.
 * Вторая строка это комиссия банка: она ушла в долг карты, а не в расход на жизнь.
 * Нажатие на любую из двух строк открывает одну и ту же правку записи.
 */
@Composable
private fun CashOpLine(
    op: Op,
    line: CashLine,
    first: Boolean,
    profile: com.wolfpaw.consigliere.core.model.Profile?,
    onClick: () -> Unit,
) {
    val currency = profile?.accounts?.firstOrNull { it.id == op.account }?.currency
        ?: com.wolfpaw.consigliere.core.Currencies.rub.code
    val sub = if (first) {
        val receiver = op.to?.let { id -> profile?.accounts?.firstOrNull { it.id == id }?.name }
        listOfNotNull(op.note.takeIf { it.isNotBlank() }, receiver?.let { "на " + it } ?: cashHint(op))
            .joinToString(" · ")
    } else {
        "ушла в долг карты"
    }
    Row(
        Modifier
            .fillMaxWidth()
            .accessibleClick(onClick, cashLineText(line, currency))
            .padding(vertical = 7.dp)
            .testTag("op-line-" + op.id.v + if (first) "" else "-fee"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier.size(32.dp).background(
                if (first) Kit.Green.copy(alpha = 0.14f) else Kit.Warn.copy(alpha = 0.14f),
                RoundedCornerShape(Kit.Radius),
            ),
            contentAlignment = Alignment.Center,
        ) {
            if (first) KitIconView(KitIcon.PLUS, Kit.Green, 16.dp) else KitIconView(KitIcon.DOT, Kit.Warn, 16.dp)
        }
        Column(Modifier.weight(1f)) {
            Text(line.title, color = Kit.Text, fontSize = KitType.Emphasis.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (sub.isNotEmpty()) Text(sub, color = Kit.Muted, fontSize = KitType.Small.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(
            (if (first) "+" else "−") + moneyText(line.amount.v, currency),
            color = Kit.Text,
            fontSize = KitType.Emphasis.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun DayLabel(text: String) {
    Text(text, Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 2.dp), color = Kit.Muted, fontSize = KitType.Small.sp, fontWeight = FontWeight.Bold)
}

@Composable
private fun TodayLine(text: String) {
    Text(
        text,
        Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 2.dp).testTag("feed-today"),
        color = Kit.Accent,
        fontSize = KitType.Small.sp,
        fontWeight = FontWeight.ExtraBold,
    )
}

/** Тонкая черта «дальше план»: выше факт, ниже только будущие плановые строки. */
@Composable
private fun PlanBoundaryLine() {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 32.dp)
            .semantics(mergeDescendants = true) { contentDescription = "Дальше плановые строки" }
            .testTag("feed-plan-boundary"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.weight(1f).height(1.dp).background(Kit.Line))
        Text(
            "дальше план",
            color = Kit.Muted,
            fontSize = KitType.Caption.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Box(Modifier.weight(1f).height(1.dp).background(Kit.Line))
    }
}


@Composable
private fun EmptyMoney(state: AppState, snapshot: com.wolfpaw.consigliere.core.finance.FinanceSnapshot?, ym: com.wolfpaw.consigliere.core.YearMonth) {
    com.wolfpaw.consigliere.ui.screens.data.ProfileReview(state, snapshot, ym)
}

/**
 * Подробности плановой строки: кредит, досрочка или взнос в цель. Менять условия здесь нельзя:
 * они правятся в «Данных», а строки плана пересчитываются из условий.
 */
@Composable
internal fun FlowDetails(
    state: AppState,
    f: Flow,
    movedTo: Date? = null,
    onPickDate: ((Date) -> Unit)? = null,
    onSlip: (com.wolfpaw.consigliere.core.model.JobId, com.wolfpaw.consigliere.core.YearMonth) -> Unit = { _, _ -> },
    onSeries: (com.wolfpaw.consigliere.core.model.SeriesId) -> Unit = {},
) {
    val profile = state.profile
    val today = state.asOf
    val cardMin = f.ref.startsWith("cardmin:")
    // У cardmin в ключе лежит плановая дата: после переноса строка календаря уже на новом дне,
    // а факт всё ещё числится за исходным.
    val factDate = if (cardMin) {
        runCatching { Date.parse(f.ref.substringAfterLast(':')) }.getOrNull() ?: f.date
    } else {
        f.date
    }
    val existing = profile?.facts?.lastOrNull { it.matchesPayment(f.ref, factDate) }
    val originalDay = existing?.date ?: factDate
    val payroll = state.financeSnapshot?.salaryPayments?.firstOrNull { it.ref == f.ref }
    var explanation by remember(f.ref, existing) { mutableStateOf(existing?.note.orEmpty()) }
    // В поле сумма без знака: знак показывает подпись, а не ввод.
    var amountText by remember(f.ref, f.date) {
        mutableStateOf(rubText(factAmount(f.kind, existing?.amount ?: f.amount)))
    }
    var saved by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    // День меняется здесь: это сдвигает только этот факт, следующее вхождение снова по условиям.
    // Если факт уже сдвинут, лист показывает его день, а не плановый: иначе человек не увидит,
    // куда он перенёс приход в прошлый раз.
    val actualDay = movedTo ?: existing?.movedTo
    var pendingDelta by remember(f.ref, existing) { mutableStateOf("") }
    var breakdown by remember(f.ref, existing) { mutableStateOf(existing?.differences.orEmpty()) }
    var offset by remember(f.ref, existing) { mutableStateOf(existing?.offsetAdvance == true) }
    val finalPay = if (payroll?.kind == com.wolfpaw.consigliere.core.finance.FinanceSalaryPaymentKind.ADVANCE) {
        state.financeSnapshot?.salaryPayments?.firstOrNull { candidate ->
            candidate.jobId == payroll.jobId && candidate.ym == payroll.ym &&
                candidate.kind == com.wolfpaw.consigliere.core.finance.FinanceSalaryPaymentKind.SALARY &&
                profile?.facts.orEmpty().none { it.ref == candidate.ref } &&
                profile?.jobs.orEmpty().none { j -> j.id.v == candidate.jobId && j.sheets.any { it.ym == candidate.ym } }
        }?.let { it.gross - it.ndfl }
    } else null
    LaunchedEffect(amountText, actualDay, explanation, breakdown, offset, pendingDelta) {
        saved = false
        error = null
    }
    MoneyRow(
        "когда",
        value = dayMonth(actualDay ?: f.date),
        tag = "flow-info-date",
        caption = if (onPickDate != null) "нажмите, чтобы изменить" else "",
        onClick = onPickDate?.let { pick -> { pick(actualDay ?: f.date) } },
    )
    MoneyRow(
        label = if (payroll != null) "В журнале" else if (f.kind == FlowKind.INCOME) "придёт" else "уйдёт по обязательствам",
        value = factText(f.kind, f.amount),
        tag = "flow-info-amount",
    )
    // Серия открывает свой лист: там версии условий и правка одного вхождения.
    if (f.ref.startsWith("series:")) {
        val id = f.ref.split(':').getOrNull(1).orEmpty()
        Text(
            "Править серию",
            Modifier
                .accessibleClick({ onSeries(com.wolfpaw.consigliere.core.model.SeriesId(id)) }, "Открыть серию"),
            color = Kit.Accent,
            fontSize = KitType.Label.sp,
        )
    }
    // Зарплата и аванс открывают расчётный листок: видно, из чего сложилась сумма (2.21).
    val slip = slipRef(f.ref)
    if (slip != null) {
        Text(
            "Открыть листок",
            Modifier
                .accessibleClick({ onSlip(slip.first, slip.second) }, "Открыть расчётный листок"),
            color = Kit.Accent,
            fontSize = KitType.Label.sp,
        )
    }
    val loanId = f.ref.substringAfter(':').substringBeforeLast(':')
    val loan = profile?.loans?.firstOrNull {
        f.ref.substringBefore(':') in listOf("loan", "prepay", "loanprepay") && it.id.v == loanId
    }
    if (loan != null) {
        MoneyRow("кредит", loan.name, tag = "flow-info-loan")
        state.financeSnapshot?.loans?.firstOrNull { it.id == loan.id }?.let {
            MoneyRow("долг сегодня", rubAmount(it.balanceOn), tag = "flow-info-balance")
        }
    }

    Text(
        if (payroll != null) {
            "Сколько пришло на счёт, ₽"
        } else if (cardMin) {
            "Сумма 0 отменяет минимальный платёж этого месяца. Другая дата переносит его на выбранный " +
                "день; следующие месяцы по-прежнему считаются по условиям карты."
        } else {
            "Эта сумма уже учтена по плану. Меняйте её или дату только при отклонении. " +
                "Правка действует на одну выплату или один платёж."
        },
        color = Kit.Muted,
        fontSize = KitType.Small.sp,
    )
    KitTextInput(
        value = amountText,
        onValueChange = { amountText = moneyTyping(it) },
        textStyle = androidx.compose.ui.text.TextStyle(color = Kit.Text, fontSize = 24.sp),
        numeric = true,
        modifier = Modifier
            .fillMaxWidth()
            .kitInputBox()
            .testTag("flow-fact-amount")
            .semantics { contentDescription = "Сумма за этот день" },
    )
    if (payroll != null) PayDifferenceEditor(payroll, parseRubText(amountText), explanation, { explanation = it },
        breakdown, { breakdown = it }, finalPay, offset, { offset = it }, pendingDelta, { pendingDelta = it })
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        KitButton(if (saved) "Сохранено" else "Сохранить сумму", Modifier.testTag("flow-fact-save")) {
            val value = if (cardMin) parseRubSumText(amountText) else parseRubText(amountText)
            if (value == null) {
                error = if (cardMin) "Введите сумму: 0 отменяет платёж этого месяца"
                else "Введите сумму: ноль или пустое поле не сохраняются"
                return@KitButton
            }
            // В профиль идёт величина без знака: движок сам знает, что платёж уменьшает деньги (K12).
            if (pendingDelta.isNotBlank()) {
                error = "Добавьте статью в разбор разницы или очистите её сумму."
                return@KitButton
            }
            if (offset && finalPay != null && payroll != null && value > finalPay + payroll.gross - payroll.ndfl) {
                error = "Аванс превысил зарплату. Уточните разницу отдельно."
                return@KitButton
            }
            val stored = factAmount(f.kind, value)
            val outcome = state.edit { p ->
                p.changePayment(f.ref, factDate,
                        com.wolfpaw.consigliere.core.model.Fact(
                            ref = f.ref,
                            date = originalDay,
                            amount = stored,
                            note = explanation,
                            differences = breakdown,
                            offsetAdvance = offset && finalPay != null,
                            recordedAt = today,
                            movedTo = (movedTo ?: existing?.movedTo)?.takeIf { it != originalDay },
                    ),
                )
            }
            when (outcome) {
                is com.wolfpaw.consigliere.data.SaveOutcome.Failed -> error = outcome.message
                else -> {
                    saved = true
                    error = null
                }
            }
        }
        if (existing != null) {
            KitButton("Вернуть расчёт", Modifier.testTag("flow-fact-reset"), secondary = true) {
                val outcome = state.edit { p ->
                    p.changePayment(f.ref, factDate, null)
                }
                when (outcome) {
                    is com.wolfpaw.consigliere.data.SaveOutcome.Failed -> error = outcome.message
                    else -> {
                        saved = false
                        error = null
                    }
                }
            }
        }
    }
    error?.let { message ->
        KitText(
            message,
            Modifier.testTag("flow-fact-error"),
            color = Kit.Warn,
            size = KitType.Label,
            lineHeight = KitType.NoteLine,
        )
    }
}

// ---------- слова ----------

/** Что это за колонка: прошедшая, текущая или будущая. Подпись суммы зависит от этого. */
internal enum class ColumnState { PAST, CURRENT, FUTURE }

/**
 * Подпись суммы по состоянию колонки (таблица состояний money.md):
 * у прошедшей «Экономия» или «Перерасход», у текущей «Осталось», у будущей «Выделено».
 */
internal fun leftLabel(left: Kop, state: ColumnState): String = when {
    state == ColumnState.PAST && left.v < 0 -> "Перерасход"
    state == ColumnState.PAST -> "Экономия"
    state == ColumnState.FUTURE -> "Выделено"
    else -> "Осталось"
}

private fun partState(now: MoneyView, i: Int): String = when {
    now.closed(i) -> "прошёл"
    now.containsToday(i) -> "сейчас"
    else -> "впереди"
}

internal fun dayMonth(d: Date): String = "${d.d} " + monthName(d.m)

/** Месяц в предложном падеже: «в ноябре». */
internal fun monthIn(m: Int): String = listOf(
    "январе", "феврале", "марте", "апреле", "мае", "июне",
    "июле", "августе", "сентябре", "октябре", "ноябре", "декабре",
)[(m - 1).coerceIn(0, 11)]

internal fun dayRange(a: Date, b: Date): String =
    if (a == b) dayMonth(a) else if (a.m == b.m) "${a.d}-${b.d} " + monthName(b.m) else dayMonth(a) + " - " + dayMonth(b)

/**
 * Подпись периода (слова владельца 09.12, `B-395`): часть называется по выплате, которая начнёт
 * следующую: «До зарплаты (1-9 декабря)», «До аванса (10-24 декабря)», «До конца месяца (25-31 декабря)».
 *
 * Последняя часть месяца кончается концом месяца, а не выплатой. Если человек задал свои дни
 * периодов в «Данных», выплаты нет и подпись остаётся по дате: выдумывать зарплату нельзя.
 */
internal fun partTitle(
    part: MonthPart,
    next: MonthPart?,
    closed: Boolean,
): String = when {
    closed -> "Итог " + dayRange(part.start, part.end)
    // Слова владельца 09.12: дата периода стоит второй строкой, без скобок:
    // «До зарплаты» и под ним «с 1 по 9 декабря». Так заголовок читается в два приёма.
    // Владелец 19.12: длинные «Можно потратить до …» ломали высоту строк блоков.
    next == null -> "До конца месяца\n" + partRange(part)
    next.openedBy == PartOpener.SALARY ->
        "До зарплаты\n" + partRange(part)
    next.openedBy == PartOpener.ADVANCE ->
        "До аванса\n" + partRange(part)
    else -> "До " + dayMonth(part.end)
}

/** Дни периода словами для второй строки заголовка: «с 1 по 9 декабря». */
private fun partRange(part: MonthPart): String =
    if (part.start.m == part.end.m) {
        "с " + part.start.d + " по " + part.end.d + " " + monthName(part.end.m)
    } else {
        "с " + part.start.d + " " + monthName(part.start.m) + " по " + part.end.d + " " + monthName(part.end.m)
    }

private fun weekdayShort(d: Date): String = listOf("пн", "вт", "ср", "чт", "пт", "сб", "вс")[(d.dayOfWeek - 1).coerceIn(0, 6)]

/** «сегодня», «вчера», «2 ноября». */
internal fun relDay(d: Date, today: Date): String = when (d.epochDay) {
    today.epochDay -> "сегодня"
    today.epochDay - 1 -> "вчера"
    else -> dayMonth(d)
}

/**
 * Строка свёрнутых прошедших дней: «15 ноября · 3 операции», «1-21 ноября · 12 операций»,
 * «28 октября - 3 ноября · 5 операций». Диапазон в одном месяце печатается числами,
 * в разных месяцах название месяца стоит у обеих дат.
 */
internal fun pastDaysLabel(first: Date, last: Date, count: Int): String {
    val range = when {
        first == last -> dayMonth(first)
        first.m == last.m && first.y == last.y -> "${first.d}-${last.d} " + monthName(last.m)
        else -> dayMonth(first) + " - " + dayMonth(last)
    }
    return range + " · " + ops(count)
}

internal fun ops(n: Int): String {
    val w = when {
        n % 10 == 1 && n % 100 != 11 -> "операция"
        n % 10 in 2..4 && n % 100 !in 12..14 -> "операции"
        else -> "операций"
    }
    return "$n $w"
}

/**
 * Месяц и работа из ссылки выплаты: `salary:<работа>:2026-10` или `advance:<работа>:2026-11`.
 * Месяц в ссылке это месяц, за который платят, поэтому листок открывается за него.
 */
internal fun slipRef(ref: String): Pair<com.wolfpaw.consigliere.core.model.JobId, com.wolfpaw.consigliere.core.YearMonth>? {
    val parts = ref.split(":")
    if (parts.size != 3) return null
    if (parts[0] != "salary" && parts[0] != "advance") return null
    val ym = parts[2].split("-")
    if (ym.size != 2) return null
    val year = ym[0].toIntOrNull() ?: return null
    val month = ym[1].toIntOrNull() ?: return null
    if (month !in 1..12) return null
    return com.wolfpaw.consigliere.core.model.JobId(parts[1]) to com.wolfpaw.consigliere.core.YearMonth(year, month)
}
