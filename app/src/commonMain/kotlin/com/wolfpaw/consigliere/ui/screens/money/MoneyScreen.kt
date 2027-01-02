package com.wolfpaw.consigliere.ui.screens.money

import com.wolfpaw.consigliere.core.finance.changePayment
import com.wolfpaw.consigliere.core.finance.matchesPayment
import com.wolfpaw.consigliere.ui.kit.KitTextInput
import com.wolfpaw.consigliere.ui.kit.KitType
import com.wolfpaw.consigliere.ui.kit.kitInputBox
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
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
import com.wolfpaw.consigliere.ui.summaryKey
import com.wolfpaw.consigliere.core.finance.payoffDebts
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
import androidx.compose.ui.draw.clipToBounds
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
import com.wolfpaw.consigliere.ui.kit.KitCard
import com.wolfpaw.consigliere.ui.kit.KitCountLine
import com.wolfpaw.consigliere.ui.kit.rubText
import com.wolfpaw.consigliere.ui.kit.KitButton
import com.wolfpaw.consigliere.ui.kit.KitCheck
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
    val ym = shiftedMonthOf(shortPlan, state.asOf, state.monthShift)
    val profileForHistory = state.profile
    val historyId = state.summaryKey()
    val archive = state.localHistory
    var livePast by remember(historyId, ym) { mutableStateOf(false) }
    if (!livePast && ym < state.asOf.ym && profileForHistory != null && archive != null && historyId != null) {
        androidx.compose.runtime.key(historyId, ym) {
            FrozenMonth(state, profileForHistory, archive, historyId, ym) { livePast = true }
        }
        return
    }
    val history = remember(ym, profileForHistory, state.asOf) {
        if (ym < state.asOf.ym && profileForHistory != null) historicalFeedSnapshot(profileForHistory, ym) else null
    }
    val snapshot = history ?: if (shortPlan != null && state.monthShift >= shortPlan.months.size) {
        state.financePlanReady ?: shortPlan
    } else shortPlan
    val now = remember(snapshot, state.profile, state.asOf, ym) {
        moneyViewOf(snapshot, state.profile, state.asOf, ym)
    }
    if (now == null) {
        if (history != null || (snapshot != null && !snapshot.blocked && state.monthShift != 0)) {
            Column(Modifier.fillMaxSize().padding(Kit.ScreenPad)) {
                KitLabel(if (history != null) "Не удалось восстановить операции за " + setAsideMonthName(ym)
                    else "Прогноз за " + setAsideMonthName(ym) + " пока недоступен.")
                KitButton("Сегодня") { state.monthShift = 0 }
            }
        } else EmptyMoney(state, snapshot, ym)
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
    val sel: Int? = state.moneyPart?.takeIf { it in now.parts.indices && now.hasBudgetPeriods() }
    fun pickPart(value: Int?) { state.moneyPart = value }
    var calendarOpen by remember { mutableStateOf(false) }
    var orderDay by remember(now.ym) { mutableStateOf<Date?>(null) }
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
    val allTips = remember(state.profile, snapshot, now.finance, now.isPast) {
        val p = state.profile
        if (p == null || snapshot == null || !now.finance || now.isPast) emptyList() else financeIncomeTopUps(p, snapshot)
    }
    val incomeTopUps = remember(allTips, now.ym) {
        incomeTopUpsForMonth(allTips, now.ym)
    }
    val accountPlan = if (now.ym == state.asOf.ym) state.financeDispatchPlan else null
    val calendarTips = remember(allTips, accountPlan) {
        if (accountPlan != null) allTips
            .filter { it.incomeDate <= accountPlan.horizon && it.shortageDate <= accountPlan.horizon } else emptyList()
    }
    val incomeTopUpCards = remember(incomeTopUps) { financeIncomeTopUpCards(incomeTopUps) }
    val incomeTopUpDrafts = remember(incomeTopUps, now.today) {
        incomeTopUps.filterNot { it.unfunded }.associate { financeIncomeTopUpCardId(it) to financeIncomeTopUpDraft(it, now.today) }
    }
    val keep = remember(financeDispatch, now.ym, now.today) {
        financeDispatch?.options.orEmpty().filter {
            it.status == com.wolfpaw.consigliere.core.finance.FinanceOptionStatus.LEAVE &&
                it.date.ym == now.ym && it.date >= now.today
        }
    }
    val dueToday = incomeTopUps.filter { it.immediate && !it.unfunded && it.incomeDate.ym == now.ym }
    val posted = state.profile?.postedOn(now.today).orEmpty()
    val financeCards = remember(posted, incomeTopUpCards, now.shorts, now.finance, now.isPast, now.ym, now.today, financeDispatch, financeAccounts) {
        if (!now.finance || now.isPast) {
            emptyList()
        } else {
            // Ручные платежи и остальные дела диспетчера остаются у текущего месяца; подсказки
            // пополнений по приходам видны на том месяце, где стоит их приход или их платёж.
            val other = if (now.ym == now.today.ym) {
                if (financeDispatch != null) {
                    FinanceDispatchActions.all(financeDispatch, financeAccounts)
                        .filter {
                            it.kind != FinanceDispatchActionKind.LEAVE &&
                                it.kind != FinanceDispatchActionKind.TOP_UP &&
                                it.kind != FinanceDispatchActionKind.RISK &&
                                it.date.ym == now.ym &&
                                (it.date > now.today || it.paymentFlow()?.let { flow ->
                                    it.date == now.today && postingKey(flow.ref) !in posted
                                } != false)
                        }
                        .mapNotNull { task ->
                            val ref = task.paymentFlow()?.ref
                            val covered = incomeTopUps.any { t ->
                                t.recipient.v == task.accountId?.value &&
                                    t.payments.any { it.date == task.date && it.ref == ref && it.amount == task.amount }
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
    orderDay?.let { day -> DayOrderSheet(state, day, now) { orderDay = null } }
    val sheetOpen = calendarOpen || orderDay != null || opOpen || accountsOpen || attachOpen || restMove != null ||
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
    val canPrev = state.profile?.let { now.ym > it.startMonth } == true
    val canNext = now.ym < state.asOf.ym || hasNextMonth(snapshot, now.ym) ||
        hasNextMonth(state.financePlanReady, now.ym)
    fun browse(step: Int) {
        if ((step == -1 && canPrev) || (step == 1 && canNext)) {
            state.monthShift += step
            pickPart(null)
            state.moneyPastOpen = false
        }
    }
    val monthSwipe = if (sheetOpen) Modifier else Modifier.monthGestures(now.ym, { step -> browse(step) })
    Column(
        Modifier
            .fillMaxSize()
            .behindSheet(sheetOpen)
            .then(monthSwipe),
    ) {
        KitStrip(Modifier.testTag("money-header").tourTarget("money-header")) {
            MonthNavigation(
                now.ym, state.monthShift != 0, canPrev, canNext, { step -> browse(step) },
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
        val feed = moneyFeed(now, pastOpen, posted, state.profile)
        val showBlank = state.profile?.let { isBlankProfile(it) } == true
        // Отчёт по тратам периода считается здесь один раз: он же решает, стоять ли карточке.
        val spendPart = sel?.let { now.parts.getOrNull(it) }
        val spendFrom = spendPart?.start ?: now.ym.first
        val spendTo = spendPart?.end ?: now.ym.last
        val spendProfile = state.profile
        val spendReport = remember(spendProfile, spendFrom, spendTo, state.asOf) {
            spendProfile?.let { financePeriodSpend(it, spendFrom, spendTo, state.asOf) }
        }
        val pastPurchases = remember(spendReport, spendProfile, now.ym, now.isPast, state.asOf) {
            when {
                !now.isPast || spendProfile == null -> null
                spendFrom == now.ym.first && spendTo == now.ym.last -> spendReport
                else -> financePeriodSpend(spendProfile, now.ym.first, now.ym.last, state.asOf)
            }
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
            confirm = false,
            past = now.isPast,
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
            if (livePast) item {
                KitCard {
                    KitLabel("Пересчёт по текущим данным. Сохранённая история не меняется.")
                    com.wolfpaw.consigliere.ui.kit.KitQuietButton("Сохранённый месяц") { livePast = false }
                }
            }
            if (showBlank) item { BlankStartCard { state.tab = Tab.DATA } }
            // Профиль прочитан из копии: сказано словами, от какого числа, и основной файл не тронут.
            state.backupSource?.let { name ->
                item { CopyNotice(name) { state.promoteBackup() } }
            }
            item {
                if (!now.isPast) {
                    snapshot?.notices?.forEach { note ->
                        KitCard { KitLabel(note, color = Kit.Warn) }
                    }
                }
                LifeCard(
                    now = now,
                    keep = keep,
                    onCalendar = if (accountPlan != null) ({ calendarOpen = true }) else null,
                    firstGap = calendarTips.filter { it.unfunded }.minByOrNull { it.shortageDate },
                    accountNames = financeAccounts,
                    transferToday = Kop(dueToday.sumOf { it.amount.v }),
                    pastPurchases = pastPurchases,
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
                    onExplain = { explain = it },
                    onPlanRepay = { repayOpen = true },
                )
            }
            if (!now.isPast) {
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
                        FinanceActionsBlock(
                            state = FinanceActionsState.Ready(FinanceActionsContent(cards = financeCards)),
                            callbacks = FinanceActionsCallbacks(
                                onTopUp = { card -> openDispatchTopUp(card) },
                                onOpenPayment = { card -> openDispatchFlow(card) },
                                onMoveEarlier = { card -> openDispatchMove(card) },
                                onDismiss = { card -> dismissDispatchReminder(card) },
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            } else item {
                KitLabel("Прошлые дни отмечены автоматически. Снимите галочку, чтобы перенести операцию на сегодня.")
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
                            closing = now.journalClose ?: now.month.moneyEnd,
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
                    MoneyBlock.CONFIRM -> Unit // Все движения теперь в ленте.
                    MoneyBlock.FEED -> FeedHead(now, onSearch = { searchOpen = true })
                }
            }
            items(feed) { line ->
                val item = line.target()
                val checked = item != null && (item.date < now.today || item.id in posted)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    if (item != null && item.date <= now.today) {
                        val label = when {
                            item.date < now.today -> "Перенести на сегодня"
                            checked -> "Вернуть в план"
                            else -> "Отметить прошедшей"
                        }
                        KitCheck(checked, "posted-" + item.id, label + " · " + item.title) {
                            val before = state.profile
                            state.toggleFeed(item, checked)
                            if (item.date < now.today && state.profile !== before && now.isPast) {
                                state.monthShift = 0
                                state.moneyPart = null
                            }
                        }
                    } else if (item != null || line is FeedLine.Recorded || line is FeedLine.RecordedCash || line is FeedLine.Reconciled) {
                        val (icon, label) = when {
                            item != null -> KitIcon.LOCK to "Отметка будет доступна в день операции"
                            line is FeedLine.RecordedCash -> KitIcon.DOWN to "Комиссия по снятию"
                            else -> KitIcon.WALLET to "Учтено при сверке"
                        }
                        Box(Modifier.size(Kit.Touch).semantics { contentDescription = label },
                            contentAlignment = Alignment.Center) {
                            KitIconView(icon, Kit.Muted, 24.dp)
                        }
                    }
                    Column(Modifier.weight(1f)) {
                        FeedLineView(
                            line = line,
                            now = now,
                            profile = state.profile,
                            onOrder = { orderDay = it },
                            onTogglePast = { state.moneyPastOpen = !state.moneyPastOpen },
                            onOp = { op -> editOp = op },
                            onFlow = { f -> openFlowDetails(f) },
                            onAttach = { attachOpen = true },
                        )
                        if (item != null) {
                            val mark = state.profile?.postingMarks?.lastOrNull { it.id == item.id && it.day == item.date }
                            mark?.from?.let { KitLabel("Перенесено с " + dateText(it)) }
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(10.dp)) }
        }
        // Полоса отмены стоит над лентой, а не в её начале: после записи человек уже внизу экрана.
        state.moneyUndo?.let { op ->
            UndoBar(
                op = op,
                onUndo = {
                    val result = state.edit { p -> p.changeEntry(op, null) }
                    if (result !is com.wolfpaw.consigliere.data.SaveOutcome.Failed) state.moneyUndo = null
                },
            )
        }
        }
    }

    if (calendarOpen && accountPlan != null) AccountCalendarSheet(
        accountPlan, calendarTips, financeAccounts, spendable?.amount,
        unbound.empty && calendarTips.none { it.unfunded }, snapshot?.payoffDebts().orEmpty(),
    ) { calendarOpen = false }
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
            val periodDetails: @Composable () -> Unit = {
                val partIndex = sel ?: now.partIndex
                now.parts.getOrNull(partIndex)?.let { p ->
                    ExplainSection(
                        "ПЕРИОД " + dayRange(p.start, p.end),
                        pressed == ExplainTarget.PART,
                        "explain-section-part",
                    ) {
                        BudgetDetails(now.budgetSlice(partIndex))
                        PartExplain(now, partIndex)
                    }
                }
            }
            if (pressed == ExplainTarget.PART) periodDetails()
            if (pressed != ExplainTarget.PART && now.ym == now.today.ym && spendable != null) {
                ExplainSection("СКОЛЬКО МОЖНО ПОТРАТИТЬ", pressed == ExplainTarget.BOTH, "explain-section-now") {
                    if (spendable.byCard.v > 0L) {
                        MoneyRow("Со своих счетов", rubAmount(spendable.amount), "now-budget-own")
                        now.financeCreditCards.filter { it.budget != null }.forEach { card ->
                            MoneyRow(card.name, rubAmount(card.forPurchases), "now-budget-card-" + card.account.v)
                        }
                    }
                    SpendableExplain(spendable)
                    val movements = snapshot?.calendar?.entries.orEmpty().filter {
                        it.date > spendable.today && it.date <= spendable.until &&
                            !it.ref.startsWith("financecheck:") && it.amount.v != 0L
                    }.sortedWith(compareBy({ it.date }, { it.amount.v }))
                    if (movements.isNotEmpty()) {
                        var showSteps by remember { mutableStateOf(false) }
                        com.wolfpaw.consigliere.ui.kit.KitQuietButton(
                            if (showSteps) "Свернуть" else "По дням",
                            description = "Расшифровка минимума на счетах",
                        ) { showSteps = !showSteps }
                        if (showSteps) {
                            var balance = spendable.freeOwn
                            MoneyRow("В начале", rubAmount(balance), "walk-opening")
                            for ((i, event) in movements.withIndex()) {
                                balance += event.amount
                                MoneyRow(dayMonth(event.date) + " · " + event.title, rubAmount(event.amount),
                                    "walk-" + i, caption = "Остаток " + rubAmount(balance),
                                    valueColor = if (balance.v < 0L) Kit.Warn else Kit.Text)
                            }
                        }
                    }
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
                val view = now.budgetSlice(null)
                BudgetDetails(view)
                now.journalClose?.let { MoneyRow("На счетах к концу месяца", rubAmount(it), "now-month-close") }
                if (now.financeOnAccounts.v > 0L) MoneyRow("Вне бюджета на жизнь", rubAmount(now.financeOnAccounts), "now-finance-on-accounts")
                if (now.financeMinShortfall.v > 0L) MoneyRow("До минимума на жизнь", rubAmount(now.financeMinShortfall), "now-finance-min-shortfall")
                MonthExplain(state, now.month)
            }
            if (pressed != ExplainTarget.PART) periodDetails()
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

/** Один и тот же распознаватель на журнале и ленте. Вложенная вертикальная прокрутка
 * сохраняет жест, если первой преодолела порог по вертикали. */
@Composable
internal fun Modifier.monthGestures(
    month: com.wolfpaw.consigliere.core.YearMonth, browse: (Int) -> Unit,
): Modifier {
    return pointerInput(month) {
        val threshold = 48.dp.toPx()
        var dragX = 0f
        detectHorizontalDragGestures(
            onDragStart = { dragX = 0f },
            onHorizontalDrag = { change, amount -> dragX += amount; change.consume() },
            onDragEnd = {
                val step = monthSwipeShift(dragX, threshold)
                if (step != 0) browse(step)
                dragX = 0f
            },
            onDragCancel = { dragX = 0f },
        )
    }
}

/**
 * Шапка: две стрелки и название месяца. Настроек здесь нет: они в «Данных».
 * Двойное касание по названию возвращает к текущему месяцу (решение владельца 01.12, `B-215`).
 */
@Composable
internal fun MonthNavigation(
    ym: com.wolfpaw.consigliere.core.YearMonth,
    shifted: Boolean,
    canPrev: Boolean,
    canNext: Boolean,
    browse: (Int) -> Unit,
    onToday: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        moneyHeaderSlots().forEach { slot ->
            when (slot) {
                MoneyHeaderSlot.PREV -> KitIconButton(KitIcon.LEFT, "Прошлый месяц", enabled = canPrev) {
                    if (canPrev) browse(-1)
                }
                MoneyHeaderSlot.TITLE -> Text(
                    titleCase(monthTitle(ym.m)) + " " + ym.y,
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
                    if (canNext) browse(1)
                }
            }
        }
    }
}

@Composable
private fun BudgetDetails(view: BudgetSlice) {
    KitLabel("Бюджет " + rubAmount(view.budget) + " − потрачено " + rubAmount(view.paid) +
        " − в плане " + rubAmount(view.planned) + " = " + rubAmount(view.balance))
}

internal data class BudgetSlice(
    val selection: Int?,
    val budget: Kop,
    val paid: Kop,
    val planned: Kop,
    val balance: Kop,
)

/** null всегда означает весь месяц, в том числе в сегодняшнем месяце. */
internal fun MoneyView.budgetSlice(index: Int?): BudgetSlice {
    val i = index?.takeIf { it in parts.indices }
    if (i == null) return BudgetSlice(null, monthLife, paidInMonth, spentMonth - paidInMonth, monthLeft)
    val paid = paidInPeriod(i)
    return BudgetSlice(i, parts[i].limit, paid, spent(i) - paid, partResult(i))
}

/** Свободный остаток может быть отрицательным. Тратить его как положительную сумму нельзя. */
internal fun BudgetSlice.resultLabel(closed: Boolean): String = when {
    balance.v < 0 && planned.v > 0 -> "Сверх бюджета по плану"
    balance.v < 0 -> "Перерасход"
    closed -> "Экономия"
    else -> "Останется в бюджете"
}

internal fun MoneyView.hasBudgetPeriods(): Boolean {
    val part = parts.singleOrNull() ?: return parts.isNotEmpty()
    return part.start != ym.first || part.end != ym.last ||
        budgetSlice(0).copy(selection = null) != budgetSlice(null)
}

internal data class BudgetHeadline(val label: String, val amount: Kop, val hint: String)

internal fun BudgetSlice.headline(closed: Boolean, period: String): BudgetHeadline {
    val label = when {
        balance.v < 0L -> resultLabel(closed)
        closed -> if (balance.v == 0L) "Остаток бюджета" else "Экономия на покупках"
        else -> "Остаток бюджета на покупки"
    }
    val hint = if (budget == balance) period else period + " · бюджет " + rubAmount(budget)
    return BudgetHeadline(label, balance, hint)
}

@Composable
private fun LifeCard(
    now: MoneyView,
    keep: List<com.wolfpaw.consigliere.core.finance.FinanceTransferOption>,
    onCalendar: (() -> Unit)?,
    firstGap: com.wolfpaw.consigliere.core.finance.FinanceIncomeTopUp?,
    accountNames: Map<String, String>,
    transferToday: Kop,
    pastPurchases: com.wolfpaw.consigliere.core.finance.FinancePeriodSpend?,
    sel: Int?,
    spendable: Spendable?,
    canMoveRest: Boolean,
    onMoveRest: () -> Unit,
    onPickPeriod: (Int?) -> Unit,
    onExplain: (ExplainTarget) -> Unit,
    onPlanRepay: () -> Unit = {},
) {
    val slice = now.budgetSlice(sel)
    val today = now.today.ym == now.ym
    val target = if (slice.selection == null) ExplainTarget.MONTH else ExplainTarget.PART
    val close = now.isPast || slice.selection?.let { now.closed(it) } == true
    val period = slice.selection?.let { now.parts[it] }
    val range = if (period == null) "Весь месяц" else dayRange(period.start, period.end)
    val (headline, shownValue, hint) = slice.headline(close, range)
    val info = target
    val background = androidx.compose.ui.graphics.Brush.linearGradient(listOf(Kit.PeriodBg, Kit.PeriodEnd, Kit.Cobalt))
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(Kit.RadiusBig))
            .background(Kit.Surface).testTag("now-life-card").tourTarget("now-life-card"),
    ) {
        Box(Modifier.fillMaxWidth().background(background)
            .accessibleClick({ onExplain(info) }, headline + ", " + rubAmount(shownValue) + ". " + hint)) {
            val accent = Kit.PeriodText
            androidx.compose.foundation.Canvas(Modifier.matchParentSize().clipToBounds()) {
                val center = androidx.compose.ui.geometry.Offset(size.width, 0f)
                for (radius in listOf(68, 96, 124)) {
                    drawCircle(accent.copy(alpha = 0.045f), radius.dp.toPx(), center,
                        style = androidx.compose.ui.graphics.drawscope.Stroke(16.dp.toPx()))
                }
            }
            Column(Modifier.fillMaxWidth().padding(Kit.Space16)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Kit.Space8)) {
                    KitIconView(KitIcon.WALLET, Kit.OnPeriodGood, 20.dp)
                    KitText(headline, Modifier.weight(1f), color = Kit.PeriodText,
                        size = KitType.Emphasis, weight = FontWeight.SemiBold)
                    KitIconView(KitIcon.INFO, Kit.PeriodMuted, 21.dp)
                }
                BudgetNumber(if (shownValue.v % 100L == 0L) rubAmountRound(shownValue) else rubAmount(shownValue), if (shownValue.v < 0L) Kit.CurrentPeriodDanger else Kit.PeriodText,
                    36f, 50, FontWeight.Bold)
                KitText(hint, if (now.hasBudgetPeriods()) Modifier else Modifier.tourTarget("now-month-bar"),
                    color = Kit.PeriodMuted, size = KitType.Label)
            }
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = Kit.Space16, vertical = Kit.Space12),
            verticalArrangement = Arrangement.spacedBy(Kit.Space8)) {
            if (now.hasBudgetPeriods()) BudgetTabs(now, slice.selection, onPickPeriod)
            Column(Modifier.fillMaxWidth().testTag(if (slice.selection == null) "now-month-column" else "now-part-column")
                .accessibleClick({ onExplain(target) }, "Расчёт бюджета. " + slice.resultLabel(close) + " " + rubAmount(slice.balance)),
                verticalArrangement = Arrangement.spacedBy(Kit.Space8)) {
                val untouched = slice.paid.v == 0L && slice.planned.v == 0L && slice.balance == slice.budget
                val deficit = slice.balance.v < 0L
                if (!untouched || deficit) {
                    if (slice.budget.v > 0L) BudgetMeter(slice)
                    if (slice.paid.v != 0L) BudgetLine(if (slice.paid.v > 0L) "Уже потрачено" else "Возвраты сверх трат",
                        if (slice.paid.v > 0L) slice.paid else -slice.paid, Kit.Accent, marker = true)
                    if (slice.planned.v != 0L) BudgetLine("Ещё запланировано", slice.planned, Kit.Violet, marker = true)
                } else {
                    KitLabel(if (slice.budget.v > 0L) "Расходов по бюджету пока нет" else "Бюджет на покупки равен нулю")
                }
            }
            if (today && spendable != null) {
                val available = if (spendable.isBorrowing) spendable.amount else spendable.totalForPurchases
                val note = when {
                    spendable.shortfall.v > 0L -> "Нехватка на платежи до " + dayMonth(spendable.until)
                    spendable.isBorrowing -> "Собственные деньги · без кредита"
                    spendable.byCard.v > 0L -> "Свои " + rubAmount(spendable.amount) + " · с карты " + rubAmount(spendable.byCard)
                    available.v == 0L && now.monthLeft.v < 0L -> "Покупки в плане превышают бюджет месяца"
                    available.v == 0L && spendable.planLeft.v == 0L -> "Бюджет на этот период уже занят"
                    spendable.horizon == SpendableHorizon.PERIOD_END -> "С учётом платежей до конца периода"
                    else -> "С учётом платежей до " + dayMonth(spendable.until)
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(Kit.Line))
                Column(Modifier.fillMaxWidth().heightIn(min = Kit.Touch).testTag("now-available-today")
                    .accessibleClick({ onExplain(ExplainTarget.BOTH) }, "Можно потратить сегодня " + rubAmount(available) + ". " + note),
                    verticalArrangement = Arrangement.spacedBy(Kit.Space4)) {
                    if (available == slice.balance && available.v > 0L && slice.selection == null &&
                        spendable.shortfall.v == 0L && spendable.byCard.v == 0L && !spendable.isBorrowing) {
                        KitText("Сегодня доступен весь остаток", color = Kit.Green, size = KitType.Label, weight = FontWeight.SemiBold)
                    } else {
                        BudgetLine("Можно потратить сегодня", available, Kit.Green, total = true)
                    }
                    KitLabel(note, color = if (spendable.shortfall.v > 0L) Kit.Warn else Kit.Muted)
                }
            }
            if (keep.isNotEmpty() || transferToday.v > 0L) {
                Box(Modifier.fillMaxWidth().height(1.dp).background(Kit.Line))
                if (keep.isNotEmpty()) {
                    Column(Modifier.fillMaxWidth().testTag("keep-on-accounts"),
                        verticalArrangement = Arrangement.spacedBy(Kit.Space4)) {
                        BudgetLine("Оставить на счетах", Kop(keep.sumOf { it.needByDeadline.v }), Kit.Text, total = true)
                        for (row in keep) {
                            val name = accountNames[row.recipientId.value] ?: "Счёт"
                            val whenPaid = if (row.date == now.today) "Сегодня" else dayMonth(row.date)
                            KitLabel(whenPaid + " · " + name + " · " + rubAmount(row.needByDeadline) +
                                " к " + dayMonth(row.deadline))
                        }
                    }
                }
                if (transferToday.v > 0L) {
                    Column(Modifier.fillMaxWidth().testTag("transfers-today")) {
                        BudgetLine("Пополнить счета сегодня", transferToday, Kit.Accent, total = true)
                    }
                }
            }
            if (onCalendar != null) {
                if (firstGap != null) KitLabel("К " + dayMonth(firstGap.shortageDate) + " на счёте «" +
                    firstGap.recipientName + "» не хватает " + rubAmount(firstGap.amount), color = Kit.Warn)
                com.wolfpaw.consigliere.ui.kit.KitQuietButton("Календарь счетов", Modifier.fillMaxWidth().testTag("account-calendar"),
                    description = "Пополнения, платежи и доступная сумма снятия по счетам", onClick = onCalendar)
            }
        }
    }
    if (today && spendable != null) SpendableWarning(spendable, onPlanRepay)
    if (now.isPast && pastPurchases != null) PastMonthSummary(now, canMoveRest, onMoveRest, pastPurchases)
}

/** Рамка имеет постоянную высоту. Размер цифр уменьшается только если строка не помещается. */
@Composable
private fun BudgetNumber(value: String, ink: Color, size: Float, height: Int, weight: FontWeight) {
    BoxWithConstraints(Modifier.fillMaxWidth().height(height.dp), contentAlignment = Alignment.CenterStart) {
        val width = maxWidth.value
        val scale = LocalDensity.current.fontScale
        val sp = com.wolfpaw.consigliere.ui.kit.moneyAmountSp(minOf(size, width / (value.length * 0.58f)), scale)
        Text(value, color = ink, fontSize = sp.sp, fontWeight = weight, maxLines = 1, softWrap = false)
    }
}

/** Доли задают длину цветных участков. Размер перерасхода показан отдельно в рублях. */
internal fun BudgetSlice.meter(): List<Int> {
    if (budget.v <= 0L) return listOf(0, 0, 0)
    val used = moneyLimitPermille(paid, budget)
    val left = moneyLimitPermille(balance, budget).coerceAtMost(1000 - used)
    val pending = if (planned.v > 0L) 1000 - used - left else 0
    return listOf(used, pending, 1000 - used - pending)
}

@Composable
private fun BudgetMeter(slice: BudgetSlice) {
    val colors = listOf(Kit.Accent, Kit.Violet, Kit.Green)
    Row(Modifier.fillMaxWidth().height(Kit.Space8).clip(RoundedCornerShape(Kit.Space4)).testTag("budget-meter")) {
        slice.meter().forEachIndexed { index, part ->
            if (part > 0) Box(Modifier.weight(part.toFloat()).fillMaxHeight().background(colors[index]))
        }
    }
}

@Composable
private fun BudgetLine(label: String, amount: Kop, tint: Color, marker: Boolean = false, total: Boolean = false) {
    val value = rubAmount(amount)
    val ink = if (total) tint else Kit.Text
    val scale = LocalDensity.current.fontScale
    val weight = if (total) FontWeight.Bold else FontWeight.SemiBold
    val size = com.wolfpaw.consigliere.ui.kit.moneyAmountSp(if (total) 18f else 15f, scale)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val stack = maxWidth.value < label.length * 7f * scale + value.length * (if (total) 11 else 9) + 32
        Column(verticalArrangement = Arrangement.spacedBy(Kit.Space4)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Kit.Space8)) {
                if (marker) Box(Modifier.size(Kit.Space8).background(tint, RoundedCornerShape(Kit.Space4)))
                KitText(label, Modifier.weight(1f), color = if (total) ink else Kit.Muted, size = KitType.Label,
                    weight = if (total) FontWeight.SemiBold else FontWeight.Normal)
                if (!stack) KitText(value, color = ink, weight = weight, size = size)
            }
            if (stack) KitText(value, Modifier.padding(start = if (marker) Kit.Space16 else 0.dp),
                color = ink, weight = weight, size = size)
        }
    }
}

@Composable
private fun BudgetTabs(now: MoneyView, selected: Int?, pick: (Int?) -> Unit) {
    val large = metricsStacked(LocalDensity.current.fontScale)
    val periods = now.parts
    val scroll = rememberScrollState()
    LaunchedEffect(now.ym, selected) { if (selected == null) scroll.scrollTo(0) }
    BoxWithConstraints(Modifier.fillMaxWidth().testTag("now-month-bar").tourTarget("now-month-bar")
        .background(Kit.SurfaceHigh, RoundedCornerShape(13.dp)).padding(3.dp)) {
        val fit = !large && periods.size <= 3 && maxWidth >= 273.dp
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            BudgetTab("Месяц", selected == null, false, "Весь месяц", "now-month-tab",
                if (fit) Modifier.weight(1.12f) else Modifier) { pick(null) }
            Row(if (fit) Modifier.weight(maxOf(1, periods.size).toFloat()) else Modifier.weight(1f).horizontalScroll(scroll)) {
                periods.forEachIndexed { index, part ->
                    val label = if (part.start == part.end) part.start.d.toString() else "${part.start.d}–${part.end.d}"
                    BudgetTab(label, selected == index, now.containsToday(index), "Период " + dayRange(part.start, part.end),
                        "now-period-$index", if (fit) Modifier.weight(1f) else Modifier) { pick(index) }
                }
            }
        }
    }
}

@Composable
private fun BudgetTab(
    label: String, active: Boolean, current: Boolean, talk: String, tag: String, modifier: Modifier, onPick: () -> Unit,
) {
    Box(modifier.heightIn(min = Kit.Touch).clip(RoundedCornerShape(10.dp))
        .background(if (active) Kit.Cobalt else Color.Transparent)
        .selectable(selected = active, onClick = onPick, role = androidx.compose.ui.semantics.Role.Tab)
        .testTag(tag).semantics { contentDescription = talk + if (current) ", сегодня" else "" }
        .padding(horizontal = 6.dp, vertical = 7.dp), contentAlignment = Alignment.Center) {
        Text(label, color = if (active) Kit.OnCobalt else Kit.Muted, fontWeight = FontWeight.SemiBold,
            fontSize = KitType.Label.sp, maxLines = 1, softWrap = false)
        if (current) Box(Modifier.align(Alignment.BottomCenter).size(4.dp)
            .background(if (active) Kit.OnCobalt else Kit.Accent, RoundedCornerShape(2.dp)))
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
    if (spent >= budget) return 1000
    if (spent.v <= Long.MAX_VALUE / 1000) return (spent.v * 1000 / budget.v).toInt()
    // Сравниваем с границами тысячных, не умножая большой остаток на тысячу.
    val whole = budget.v / 1000
    val tail = budget.v % 1000
    return (999 downTo 1).firstOrNull { spent.v >= whole * it + (tail * it + 999) / 1000 } ?: 0
}

/** Перерасход: трата больше бюджета. Нулевой бюджет не перерасход, а отсутствие лимита. */
internal fun spentOver(spent: Kop, budget: Kop): Boolean = budget.v > 0L && spent.v > budget.v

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
    val profile = state.profile ?: return
    val monthly = profile.availableGoalCut(now.ym, state.asOf)
    val canCut = monthly > 0L && gap.v > 0L
    // Подбор суммы строит несколько планов и на телефоне занимает секунды: считаем его
    // в фоне, а кнопки на это время гаснут. Иначе нажатие замораживает экран (пойман ANR).
    var busy by remember { mutableStateOf(false) }
    var problem by remember(profile, now.ym, state.asOf) { mutableStateOf<String?>(null) }
    var proposed by remember(profile, now.ym, state.asOf) { mutableStateOf(Kop(0)) }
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
        if (proposed.v > 0L) {
            KitLabel("С " + dateText(now.ym.first) + " взнос на цели уменьшится на " +
                rubText(Kop(proposed.v - profile.goalCutOn(now.ym).v)) +
                " ₽. Общее уменьшение составит " + rubText(proposed) + " ₽ в месяц.")
        }
        // Две кнопки одной ширины: первая понижает жизнь, вторая забирает разрыв из досрочки.
        // Ряд из двух подписей на 360 dp режет «Взять из досрочки», поэтому кнопки стоят
        // друг под другом и выровнены по ширине блока.
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            KitButton(
                "Понизить траты",
                Modifier.fillMaxWidth().testTag("level-lower"),
                fullWidth = true,
                enabled = !busy && proposed.v == 0L,
            ) {
                val result = state.edit { p -> p.withLevel(now.today, capacity) }
                problem = (result as? SaveOutcome.Failed)?.message
            }
            if (canCut) {
                KitButton(
                    if (busy) "Считаю" else if (proposed.v > 0L) "Подтвердить" else "Из досрочки",
                    Modifier.fillMaxWidth().testTag("level-from-prepay"),
                    secondary = true,
                    fullWidth = true,
                    enabled = !busy,
                    description = if (proposed.v > 0L) "Подтвердить уменьшение взноса" else "Взять из досрочки: рассчитать уменьшение взноса",
                ) {
                    // Сумму подбирает расчёт: урезание досрочки поднимает жизнь не на свою
                    // величину, часть освободившихся денег уходит в проценты банку.
                    val profileForCut = state.profile ?: return@KitButton
                    if (proposed.v > 0L) {
                        val cut = proposed
                        val result = state.edit { p -> p.withGoalCut(now.ym, cut) }
                        problem = (result as? SaveOutcome.Failed)?.message
                        proposed = Kop(0)
                        return@KitButton
                    }
                    val date = state.asOf
                    busy = true
                    problem = null
                    scope.launch {
                        try {
                            val cut = withContext(Dispatchers.Default) {
                                goalCutToClose(now.ym, now.month.level, profileForCut, date)
                            }
                            if (state.profile !== profileForCut || date != state.asOf) {
                                problem = "План изменился. Повторите расчёт."
                            } else if (cut.v > 0L) {
                                proposed = cut
                            } else {
                                problem = "Уменьшение взноса не закроет разрыв. План не изменён."
                            }
                        } catch (cancel: kotlinx.coroutines.CancellationException) {
                            throw cancel
                        } catch (_: Exception) {
                            problem = "Не удалось пересчитать взнос. Повторите попытку."
                        } finally {
                            busy = false
                        }
                    }
                }
                if (proposed.v > 0L) {
                    KitButton("Отмена", Modifier.fillMaxWidth(), fullWidth = true, secondary = true) {
                        proposed = Kop(0)
                    }
                }
            }
            problem?.let { KitLabel(it, color = Kit.Danger) }
        }
        Text(
            if (canCut) {
                "Сначала покажем, на сколько нужно уменьшить взнос на цели. Изменение действует с выбранного месяца до следующей поправки. Срок погашения кредита может увеличиться."
            } else {
                "Проверьте размер взноса и месяц начала в разделе «Цели»."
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
    onOrder: (Date) -> Unit,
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
            val canOrder = line.date >= now.today && profile != null &&
                now.orderedRows(line.date, profile).mapNotNull { it.orderRef() }.distinct().size > 1
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    if (line.today) TodayLine(words + " · СЕГОДНЯ") else DayLabel(words)
                }
                if (canOrder) com.wolfpaw.consigliere.ui.kit.KitQuietButton(
                    "Порядок", Modifier.testTag("day-order-" + line.date),
                    description = "Порядок операций " + dateText(line.date),
                ) { onOrder(line.date) }
            }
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
    @Composable fun side(out: Boolean, name: String, other: String, value: String) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(32.dp).background(Kit.Accent.copy(alpha = 0.14f), RoundedCornerShape(Kit.Radius)),
                contentAlignment = Alignment.Center) {
                KitIconView(if (out) KitIcon.RIGHT else KitIcon.LEFT, Kit.Accent, 16.dp)
            }
            Column(Modifier.weight(1f)) {
                MoneyRow(name, value, tag + if (out) "-out" else "-in",
                    caption = (if (out) "Перевод на «" else "Перевод с «") + other + "»", onClick = onClick)
            }
        }
    }
    side(true, source, target, "−" + moneyText(kotlin.math.abs(amount.v), from?.currency ?: "RUB"))
    side(false, target, source, "+" + moneyText(move.creditedMinor.v, to?.currency ?: "RUB"))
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
    val loan = f.ref.startsWith("loan:")
    val title = if (loan) f.title.substringBefore(" (по графику ") else f.title
    val sub = when (f.kind) {
        FlowKind.INCOME -> incomeAccountLine(accounts, f.account)
        FlowKind.PREPAY -> "по плану"
        FlowKind.PAYMENT -> if (loan) f.title.substringAfter(" (", "платёж по графику").removeSuffix(")") else "каждый месяц"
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
                    loan -> KitIcon.BANK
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
                category.takeIf { it.isNotBlank() && it != title && it != op.note && !isTransfer },
                if (title == category && !isTransfer) profile?.accounts?.firstOrNull { it.id == op.account }?.name else null,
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
        }?.calculatedAmount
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
        onValueChange = { amountText = nonNegativeInput(it) },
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
            if (value == null || value.v < 0L || amountText.any { it == '-' || it == '−' }) {
                error = if (cardMin) "Введите сумму: 0 отменяет платёж этого месяца"
                else "Введите сумму больше нуля с точностью до копейки"
                return@KitButton
            }
            // В профиль идёт величина без знака: движок сам знает, что платёж уменьшает деньги (K12).
            if (pendingDelta.isNotBlank()) {
                error = "Добавьте статью в разбор разницы или очистите её сумму."
                return@KitButton
            }
            if (offset && finalPay != null && payroll != null && value > finalPay + payroll.calculatedAmount) {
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
