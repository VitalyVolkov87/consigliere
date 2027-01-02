package com.wolfpaw.consigliere.ui.screens.money

import com.wolfpaw.consigliere.core.finance.FinanceBook
import com.wolfpaw.consigliere.data.SaveOutcome
import com.wolfpaw.consigliere.ui.kit.KitTextInput
import com.wolfpaw.consigliere.ui.kit.moneyTyping
import com.wolfpaw.consigliere.ui.kit.KitScreen
import com.wolfpaw.consigliere.ui.kit.kitInputBox
import com.wolfpaw.consigliere.ui.kit.KitType
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import com.wolfpaw.consigliere.ui.kit.KitLabel
import androidx.compose.runtime.LaunchedEffect
import com.wolfpaw.consigliere.core.finance.FinanceEngine
import com.wolfpaw.consigliere.core.finance.cardAllowances
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wolfpaw.consigliere.core.Currencies
import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.fmtPpm
import com.wolfpaw.consigliere.core.rateFor
import com.wolfpaw.consigliere.core.rateSnapshot
import com.wolfpaw.consigliere.core.signOf
import com.wolfpaw.consigliere.core.transferBreakdown
import com.wolfpaw.consigliere.core.model.cashWithdrawal
import com.wolfpaw.consigliere.core.model.Account
import com.wolfpaw.consigliere.core.model.AccountId
import com.wolfpaw.consigliere.core.model.accountsInDisplayOrder
import com.wolfpaw.consigliere.core.model.Loan
import com.wolfpaw.consigliere.core.model.Op
import com.wolfpaw.consigliere.core.model.categoryIdFor
import com.wolfpaw.consigliere.core.model.OneOff
import com.wolfpaw.consigliere.core.model.OneOffId
import com.wolfpaw.consigliere.core.model.OneOffKind
import com.wolfpaw.consigliere.core.model.PrepayEffect
import com.wolfpaw.consigliere.core.model.OpId
import com.wolfpaw.consigliere.core.model.OpKind
import com.wolfpaw.consigliere.core.model.OpSource
import com.wolfpaw.consigliere.core.model.Profile
import com.wolfpaw.consigliere.core.model.SeriesVersion
import com.wolfpaw.consigliere.core.series.newSeriesId
import com.wolfpaw.consigliere.ui.AppState
import com.wolfpaw.consigliere.ui.BackLevel
import com.wolfpaw.consigliere.ui.LocalKeyboardVisible
import com.wolfpaw.consigliere.ui.LocalSheetLevel
import com.wolfpaw.consigliere.ui.NavLevelKind
import com.wolfpaw.consigliere.ui.editingWithKeyboard
import com.wolfpaw.consigliere.ui.kit.FontStep
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.accessibleClick
import com.wolfpaw.consigliere.ui.kit.cappedTextSp
import com.wolfpaw.consigliere.ui.kit.fontStepOf
import com.wolfpaw.consigliere.ui.kit.KitButton
import com.wolfpaw.consigliere.ui.kit.KitCheck
import com.wolfpaw.consigliere.ui.kit.KitText
import com.wolfpaw.consigliere.ui.categories.ALL_CATEGORIES
import com.wolfpaw.consigliere.ui.categories.NO_CATEGORY
import com.wolfpaw.consigliere.ui.categories.categoryColor
import com.wolfpaw.consigliere.ui.categories.categoryGlyph
import com.wolfpaw.consigliere.ui.kit.CategoryIcon
import com.wolfpaw.consigliere.ui.kit.KitIcon
import com.wolfpaw.consigliere.ui.kit.KitIconView
import com.wolfpaw.consigliere.ui.kit.KitSheet
import com.wolfpaw.consigliere.ui.kit.accountTint
import com.wolfpaw.consigliere.ui.kit.icon
import com.wolfpaw.consigliere.ui.kit.rubText

/**
 * Листы раздела: объяснение числа и ввод траты.
 *
 * Это экраны, а не диалоги (`B-80`): лист занимает весь экран, затемнения нет и нажатие мимо
 * ничего не закрывает. Объяснение считается из того же месяца плана, что и экран, поэтому
 * подпись и число не могут разойтись (требование 43).
 */

/**
 * Лист раздела: заголовок, круг «Назад» и содержимое на всю высоту.
 *
 * Экран, а не окно (`B-80`): затемнения и подложки снизу нет, окно поверх осталось только
 * у подтверждений (`B-83`). «Назад» закрывает ровно один уровень навигации через [onClose],
 * поэтому одно нажатие не снимает лист и вкладку сразу.
 */
@Composable
fun ExplainSheet(
    title: String,
    onClose: () -> Unit,
    bottom: (@Composable () -> Unit)? = null,
    /** Тесный вид: клавиатура открыта, шапка уступает место полю и нижней панели (`B-186`). */
    compact: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    // Лист это один уровень навигации: «Назад» закрывает его, а не приложение.
    // В разделе «Данных» тот же лист считается уровнем вложенного экрана (LocalSheetLevel).
    // Раздел это экран, а не окно на часть экрана: затемнения под разделами больше нет.
    // Окно поверх осталось только у подтверждений (B-83), они рисуются отдельно.
    BackLevel(LocalSheetLevel.current, onClose)
    ScreenBody(title, onClose, bottom, compact, content)
}

/**
 * Закрываем от касаний страницу под листом, включая просветы между элементами.
 * События дочерних полей и прокрутки не поглощаем.
 */
private fun Modifier.sheetSurface() = pointerInput(Unit) {
    awaitPointerEventScope { while (true) awaitPointerEvent() }
}

/**
 * Страница раздела: заголовок, «Назад» и содержимое на всю высоту.
 * Рисуется общим каркасом кита, своего вида у страницы нет (`KitScreen`).
 *
 * [bottom] это нижняя панель кита: главное действие экрана стоит там и видно сразу,
 * а не в конце прокрутки. Так кнопка «Записать» перестала уезжать за экран (B-70).
 *
 * [compact] отдаёт всю высоту полю и нижней панели: на низком экране с открытой клавиатурой
 * шапка с заголовком и «Назад» занимает всё место, и поле уезжает вверх (`B-186`).
 *
 * Просвет между блоками лист не задаёт: его берёт каркас кита (`Kit.BlockGap`). До волны 104
 * здесь стояло 6 dp, на вкладках 10 или 12, и один и тот же блок на разных листах вставал по-разному
 * (`B-214`).
 */
@Composable
private fun ScreenBody(
    title: String,
    onClose: () -> Unit,
    bottom: (@Composable () -> Unit)? = null,
    compact: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    KitScreen(
        title = title,
        onBack = onClose,
        modifier = Modifier.sheetSurface(),
        backLabel = "Назад",
        bottom = bottom,
        compact = compact,
    ) {
        content()
    }
}


/**
 * Объяснение периода месяца: откуда взялся лимит, что записано и чем период кончился.
 *
 * Потрачено это записи человека, «Без категории» сверки и запланированные траты месяца.
 * Нормы прожитых дней и поправок частей здесь нет: нет трат, нет и потраченного.
 */
@Composable
fun PartExplain(now: MoneyView, index: Int, onClose: () -> Unit = {}) {
    val part = now.parts[index]
    val itemized = now.recorded(index)
    val unknown = now.unknown(index)
    val viaCard = if (now.containsToday(index)) Kop(now.financeCreditCards.sumOf { it.forPurchases.v }) else Kop(0)
    val planned = now.plannedSpend(index) - viaCard
    val left = now.left(index) + viaCard
    val closedResult = now.partResult(index)
    MoneyRow("какие дни", partLabel(part), tag = "explain-part-date")
    MoneyRow("первоначально на период", rubAmount(part.allotted), tag = "explain-part-allotted")
    MoneyRow("записано трат", rubText(itemized) + " ₽", tag = "explain-part-itemized")
    if (viaCard.v > 0L) {
        MoneyRow("из остатка на покупки с карты", rubAmount(viaCard), tag = "explain-part-card")
    }
    if (planned.v > 0L) {
        MoneyRow("запланированные траты", rubText(planned) + " ₽", tag = "explain-part-planned")
    }
    if (unknown.v > 0L) {
        MoneyRow("не разложено по категориям", rubText(unknown) + " ₽", tag = "explain-part-unknown")
    }
    when (now.result(index)) {
        PeriodResult.ECONOMY -> MoneyRow("экономия", rubText(closedResult) + " ₽", tag = "explain-part-economy", valueColor = Kit.Green)
        PeriodResult.OVERSHED -> MoneyRow(
            "перерасход",
            rubText(Kop(-closedResult.v)) + " ₽",
            tag = "explain-part-over",
            valueColor = Kit.Danger,
        )
        PeriodResult.LEFT -> MoneyRow(
            if (part.start > now.today) "выделено" else "осталось",
            rubText(left) + " ₽",
            tag = "explain-part-left",
            valueColor = if (left.v < 0) Kit.Danger else Kit.Text,
        )
    }
    if (!now.closed(index) && now.containsToday(index) && now.monthLeft.v < (part.allotted - now.spent(index)).v) {
        Text("С учётом предыдущих периодов на месяц осталось " + rubAmount(now.monthLeft + viaCard) +
            ". Текущая сумма ограничена этим остатком и платежами до следующего поступления.",
            color = Kit.Muted, fontSize = KitType.Small.sp)
    } else {
        Text("Остаток учитывает сверки, записанные покупки и траты по плану. Один и тот же расход учитывается один раз.",
            color = Kit.Muted, fontSize = KitType.Small.sp)
    }
}


@Composable
fun MonthExplain(state: AppState, month: MonthBudget, onClose: () -> Unit = {}) {
    MoneyRow("деньги на начало месяца", rubText(month.moneyStart) + "\u00A0₽", tag = "explain-month-start")
    MoneyRow("придёт за месяц", rubText(month.incomeSum) + "\u00A0₽", tag = "explain-month-in", valueColor = Kit.Green)
    // Остаток месяца меняют ещё три статьи: переводы, свои деньги карты и поправка сверки.
    // Без них сложение «придёт минус спишется» не сходилось (`B-501`).
    monthExtras(month).forEachIndexed { i, extra ->
        val sign = if (extra.amount.v < 0L) "−" else "+"
        MoneyRow(
            extra.label,
            sign + rubText(com.wolfpaw.consigliere.core.Kop(kotlin.math.abs(extra.amount.v))) + " ₽",
            tag = "explain-month-extra-$i",
            valueColor = if (extra.amount.v < 0L) Kit.Warn else Kit.Green,
        )
    }
    MoneyRow("уйдёт по обязательствам", rubText(month.obligationSum) + "\u00A0₽", tag = "explain-month-out", valueColor = Kit.Warn)
    MoneyRow("после платежей, без начального остатка", rubText(month.remainder) + "\u00A0₽", tag = "explain-month-remainder")
    MoneyRow("сумма на жизнь", rubText(month.level) + "\u00A0₽", tag = "explain-month-life")
    MoneyRow("деньги на конец месяца", rubText(month.moneyEnd) + "\u00A0₽", tag = "explain-month-end")
    Text(
        "Прогноз на конец месяца предполагает, что оставшийся бюджет на жизнь будет потрачен. " +
            "Следующий месяц начнётся с этого остатка.",
        color = Kit.Muted,
        fontSize = KitType.Small.sp,
    )
    if (month.income.isNotEmpty()) {
        Text("Откуда придут деньги", color = Kit.Text, fontSize = KitType.Body.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium)
        month.income.forEachIndexed { i, income ->
            MoneyRow(
                label = dateLabel(income.date) + ", " + income.title,
                value = rubText(income.amount) + "\u00A0₽",
                tag = "explain-income-$i",
                valueColor = Kit.Green,
            )
        }
    }
    if (month.obligations.isNotEmpty()) {
        Text("Что уйдёт по обязательствам", color = Kit.Text, fontSize = KitType.Body.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium)
        month.obligations.forEachIndexed { i, o ->
            MoneyRow(
                label = dateLabel(o.date) + ", " + o.title,
                value = "−" + rubText(o.amount) + "\u00A0₽",
                tag = "explain-obligation-$i",
                valueColor = Kit.Warn,
            )
        }
    }
}

/**
 * Кредиты для выбора досрочки: все, а не первые четыре (`B-273`).
 *
 * Выбор кредита это решение человека, а не вид экрана: пятый и шестой кредит нельзя прятать.
 * Ряд прокручивается по горизонтали, поэтому длинные названия не сжимают плитки.
 */
internal fun prepayLoanChoices(loans: List<Loan>): List<Loan> = loans

/** Что сказать о трате, дата которой ещё не наступила: она уже входит в план месяца. */
internal fun futureSpendNotice(): String =
    "Трата уменьшит свободные деньги месяца: «потрачено» и остаток месяца изменятся сразу после сохранения."

/**
 * Что сказать о будущей записи, которая не трата: она станет планом на свой день,
 * а деньги до этой даты не изменятся.
 */
internal fun futurePlanNotice(day: Date): String =
    dateLabel(day) + " в будущем. Запись станет планом на этот день, а деньги до даты не изменятся."

/**
 * Подсказка листа записи для будущего дня: своя у траты, дохода и остальных видов.
 * Доход не «показывает, на что потрачено», а погашение карты и снятие не трата вовсе.
 */
internal fun futureOpNotice(type: OpType, day: Date): String = when (type) {
    OpType.SPEND -> dateLabel(day) + " в будущем. " + futureSpendNotice()
    OpType.INCOME -> dateLabel(day) + " в будущем. Доход появится в плане на этот день, " +
        "а деньги до даты не изменятся."
    else -> futurePlanNotice(day)
}

@Composable
fun OpSheet(
    state: AppState,
    asOf: Date,
    startType: OpType = OpType.SPEND,
    /**
     * Готовый перевод из подсказки о нехватке на счёте (`B-52`): счёт-источник, получатель,
     * сумма и день уже стоят в полях. Человек их видит и может поправить: это его перевод.
     */
    startFrom: AccountId? = null,
    startTo: AccountId? = null,
    /** Карта, выбранная в её карточке: «Погасить» открывает именно её, а не первую кредитку. */
    startCard: AccountId? = null,
    startAmount: Kop? = null,
    startDay: Date? = null,
    /** Лист открыт из возврата перехвата (B-675): сразу «Погасить весь долг» на дату возврата. */
    startFull: Boolean = false,
    onSaved: (Op) -> Unit = {},
    /** Вход в сценарий дохода: он тоже считает копию профиля и ничего не пишет (`B-58`). */
    /**
     * Клавиатура открыта в поле суммы. Вкладки внизу на это время уступают место листу:
     * на низком экране вместе с ними поле и «Записать» не помещаются (`B-186`).
     */
    onTyping: (Boolean) -> Unit = {},
    startMonthly: Boolean = false,
    onClose: () -> Unit,
) {
    val profile = state.profile ?: return
    val snapshot = state.financeSnapshot
    val accounts = profile.accountsInDisplayOrder().filter { !it.savings }
    var type by remember { mutableStateOf(startType) }
    var amountText by remember { mutableStateOf(startAmount?.let { rubText(it) } ?: "") }
    // Погасить карту целиком: сумма не задаётся, её посчитает день платежа (`B-260`).
    var fullPay by remember { mutableStateOf(startFull) }
    // Погасить кредит целиком (`B-477`): сумма закрытия считается в движке на выбранную дату.
    var fullLoan by remember { mutableStateOf(false) }
    var noteText by remember { mutableStateOf("") }
    // Память категорий строится один раз при открытии листа: на каждое нажатие клавиши идёт
    // одно обращение к готовой карте, а не перебор записей (решение владельца 28.11 по `B-56`).
    val categoryMemory = remember { com.wolfpaw.consigliere.core.model.CategoryMemory.of(profile) }
    val categoryTiles = remember { com.wolfpaw.consigliere.ui.categories.visibleCategories(profile) }
    var categoryFill by remember { mutableStateOf(CategoryFill()) }
    val category = categoryFill.name
    // Источник перевода не бывает получателем: лист «перевод на этот счёт» иначе открывался бы
    // с переводом счёта на себя (дефект найден 05.12 на карточке «платежи без прихода»).
    var account by remember { mutableStateOf(startFrom ?: defaultTransferSource(profile, startTo)) }
    var toAccount by remember {
        mutableStateOf(
            startTo ?: profile.accounts.firstOrNull { it.savings }?.id ?: defaultSpendAccount(profile),
        )
    }
    var card by remember {
        mutableStateOf(startCard ?: profile.accounts.firstOrNull { it.kind == Account.Kind.CREDIT_CARD }?.id)
    }
    var cashTo by remember { mutableStateOf<AccountId?>(profile.accounts.firstOrNull { it.kind == Account.Kind.CASH }?.id) }
    var loan by remember { mutableStateOf(profile.loans.firstOrNull()?.id) }
    var effect by remember { mutableStateOf(PrepayEffect.TERM) }
    var day by remember { mutableStateOf(startDay ?: asOf) }
    var calendarOpen by remember { mutableStateOf(false) }
    var hint by remember { mutableStateOf<String?>(null) }
    var repeatPeriod by remember { mutableStateOf(if (startMonthly) RepeatPeriod.MONTH else RepeatPeriod.NONE) }
    // Как считается сумма повторяющегося перевода: одна и та же или по разрыву получателя.
    var repeatMode by remember { mutableStateOf(com.wolfpaw.consigliere.core.model.SeriesAmountMode.FIXED) }
    var repeatDaysText by remember { mutableStateOf("30") }
    // Ввод суммы с открытой клавиатурой: лист на это время отдаёт всю высоту полю и кнопке.
    var typing by remember { mutableStateOf(false) }
    val keyboardVisible = LocalKeyboardVisible.current
    val compact = editingWithKeyboard(typing, keyboardVisible)
    // Лист закрылся или записал: клавиатуры больше нет, вкладки возвращаются на место.
    DisposableEffect(compact) {
        onTyping(compact)
        onDispose { if (compact) onTyping(false) }
    }

    /**
     * Смена вида записи.
     *
     * Повтор каждый месяц есть только у траты и дохода. Уходя на другой вид, человек теряет
     * строку повтора с глаз, поэтому состояние сбрасывается: иначе возврат к трате молча
     * включил бы серию, о которой человек уже забыл.
     */
    fun chooseType(next: OpType) {
        type = next
        hint = null
        // Полное погашение живёт только у карты и кредита: уйдя на другой вид, человек его не имеет в виду.
        if (next != OpType.TRANSFER) repeatMode = com.wolfpaw.consigliere.core.model.SeriesAmountMode.FIXED
        if (next != OpType.CARD_PAY) fullPay = false
        if (next != OpType.PREPAY) fullLoan = false
        repeatPeriod = repeatAfterTypeChange(repeatPeriod, next)
    }

    // Карта для погашения и для снятия: одна и та же кредитка, выбранная в листе.
    val takenFromCard = type == OpType.CARD_PAY || type == OpType.CASH
    val cardTarget = if (takenFromCard) {
        val id = card ?: profile.accounts.firstOrNull { it.kind == Account.Kind.CREDIT_CARD }?.id
        profile.accounts.firstOrNull { it.id == id }
    } else {
        null
    }
    // Валюта записи это валюта счёта: проверка покупки и досрочка живут в плане и считаются в рублях.
    val currency = when (type) {
        OpType.PREPAY -> Currencies.rub.code
        // Снятие идёт в валюте карты: наличные выдают в ней же, и долг живёт в ней.
        OpType.CASH -> cardTarget?.currency ?: Currencies.rub.code
        else -> profile.accounts.firstOrNull { it.id == account }?.currency ?: Currencies.rub.code
    }
    val autoCover = type == OpType.TRANSFER && repeatPeriod != RepeatPeriod.NONE &&
        repeatMode == com.wolfpaw.consigliere.core.model.SeriesAmountMode.COVER_SHORTFALL
    var includedInCheck by remember(day, account, type) { mutableStateOf(day < asOf) }
    val sameDayCheck = (type == OpType.SPEND || type == OpType.INCOME) && repeatPeriod == RepeatPeriod.NONE &&
        profile.observations.any { it.date == day && it.account == account && it.afterPayments }
    val parsed = if (autoCover) null else operationAmount(amountText, currency)
    val transferTo = if (type == OpType.TRANSFER) profile.accounts.firstOrNull { it.id == toAccount } else null
    val transferFrom = if (type == OpType.TRANSFER) profile.accounts.firstOrNull { it.id == account } else null
    val accountHint = operationAccountHint(
        type, day, profile.accounts.firstOrNull { it.id == account }, transferTo, repeatPeriod != RepeatPeriod.NONE,
    )
    val coverVersion = remember(profile, autoCover, repeatPeriod, repeatDaysText, day, account, toAccount) {
        if (!autoCover || account == toAccount || repeatPeriodProblem(repeatPeriod, repeatDaysText) != null ||
            transferFrom == null || transferTo == null ||
            transferFrom.kind == Account.Kind.CREDIT_CARD || transferTo.kind == Account.Kind.CREDIT_CARD ||
            transferFrom.currencyOn(day) != "RUB" || transferTo.currencyOn(day) != "RUB" ||
            listOf(transferFrom, transferTo).any { a -> a.openedOn?.let { it > day } == true }
        ) null else SeriesVersion(
            seriesId = newSeriesId(profile), validFrom = day, anchorMonth = day.ym, day = day.d,
            everyMonths = repeatEveryMonths(repeatPeriod), everyDays = repeatEveryDays(repeatPeriod, repeatDaysText),
            kind = OpKind.TRANSFER, accountId = account, to = toAccount, mode = repeatMode,
            // Положительное значение нужно только для пробной версии. В план попадёт рассчитанная сумма.
            amount = Kop(1),
        )
    }
    var firstCover by remember(profile, coverVersion) { mutableStateOf<Kop?>(null) }
    var coverError by remember(profile, coverVersion) { mutableStateOf<String?>(null) }
    if (coverVersion != null) LaunchedEffect(profile, coverVersion) {
        kotlinx.coroutines.delay(220)
        val trial = profile.copy(seriesVersions = profile.seriesVersions + coverVersion)
        val check = state.preparePreview(profile, trial)
        val preview = if (check == null) null else state.previewPlan(trial)
        val id = coverVersion.seriesId.v
        coverError = coverSeriesZeroHint(preview, id, coverVersion.validFrom)
        if (coverError == null) firstCover = firstCoverEntry(preview, id)?.paid
    }
    val coverHint = when {
        !autoCover -> null
        accountHint != null -> accountHint
        account == toAccount -> TRANSFER_SELF_HINT
        repeatPeriodProblem(repeatPeriod, repeatDaysText) != null -> repeatPeriodProblem(repeatPeriod, repeatDaysText)
        coverVersion == null -> "Выберите два рублёвых счёта без кредитного лимита, открытых к дате перевода."
        coverError != null -> coverError
        firstCover == null -> "Рассчитываем первый перевод…"
        else -> null
    }
    val transfer = if (parsed != null && transferFrom != null && transferTo != null) {
        transferBreakdown(transferFrom, transferTo, Kop(parsed), profile.rates, day)
    } else {
        null
    }
    // Погашение карты: предел это долг на дату платежа, а не на сегодня (решение владельца 24.11).
    val payCard = if (type == OpType.CARD_PAY) cardTarget else null
    // Полное погашение: сумма не вводится, её считает день платежа (`B-276`).
    val fullCardPay = type == OpType.CARD_PAY && fullPay
    // Полное погашение кредита: сумма закрытия с процентами по фактическим дням (`B-477`).
    val fullLoanPay = type == OpType.PREPAY && fullLoan
    val fullPayoff = fullCardPay || fullLoanPay
    // Гасимая карта не может быть источником: перевод с неё на себя не платёж (`B-276`).
    val paySources = if (type == OpType.CARD_PAY) paymentSources(profile, day) else emptyList()
    LaunchedEffect(type, card, day) {
        if (type == OpType.CARD_PAY && paySources.none { it.id == account }) {
            account = paySources.firstOrNull()?.id ?: account
        }
    }
    // Сумма закрытия кредита на выбранную дату по снимку: лист только показывает число (`B-477`).
    val closeSum = if (type == OpType.PREPAY && loan != null) {
        val id = loan!!
        remember(id, day, snapshot) { closeSumOn(snapshot, id, day) }
    } else {
        null
    }
    fun cardFullPayOn(card: Account, d: Date): Kop? =
        com.wolfpaw.consigliere.ui.screens.money.cardFullPayOn(snapshot, profile, card, d)
    val payDebt = if (payCard != null) {
        cardDebtOn(snapshot, profile, payCard, day)?.let { debt ->
            cardDebtInCurrency(debt, payCard.currency, currency, profile.rates, day)
        }
    } else {
        null
    }
    val payLimit = if (payDebt != null && parsed != null) cardPayLimit(payDebt, Kop(parsed)) else null
    val payOver = payLimit?.let { cardPayHint(it) }
    // Сколько стоит закрыть карту на выбранную дату: для режима «Погасить весь долг» (B-675).
    val fullCardAmount = if (fullCardPay && payCard != null) {
        cardFullPayOn(payCard, day)?.let { debt ->
            cardDebtInCurrency(debt, payCard.currency, currency, profile.rates, day)
        }
    } else {
        null
    }
    // Перевод с карты это снятие (решение 25.11): комиссия по условиям снятия и проценты по ставке снятия.
    val transferCard = if (type == OpType.TRANSFER) {
        profile.accounts.firstOrNull { it.id == account && it.kind == Account.Kind.CREDIT_CARD }
    } else {
        null
    }
    val transferTerms = transferCard?.card
    val transferFee = if (transferTerms != null && parsed != null) {
        cashWithdrawal(transferTerms, Kop(parsed), day).fee
    } else {
        Kop(0)
    }
    // Трата с карты: сначала свои деньги, потом долг. Считает то же ядро, что и график карты.
    val spendCard = if (type == OpType.SPEND) {
        profile.accounts.firstOrNull { it.id == account && it.kind == Account.Kind.CREDIT_CARD }
    } else {
        null
    }
    val routed = remember(snapshot) { snapshot?.cardAllowances().orEmpty() }
    val spendMoney = spendCard?.let { card -> cardMoneyOn(snapshot, profile, card, day)?.let { card to it } }
    // Снятие наличных: столько на руки, столько комиссия и на столько вырастет долг (FIN-CARD-CASH).
    val cashTerms = if (type == OpType.CASH) cardTarget?.card else null
    val cashTake = if (cashTerms != null && parsed != null) cashWithdrawal(cashTerms, Kop(parsed), day) else null

    Box(Modifier.fillMaxSize()) {
        // Главное действие стоит в нижней панели каркаса: кнопка видна при открытии,
        // а не в конце прокрутки, где её приходилось искать (B-70).
        ExplainSheet(
            title = recordSheetTitle(type),
            onClose = onClose,
            compact = compact,
            bottom = {
                val sum = if (autoCover) firstCover else parsed?.let { Kop(it) }
                Column(
                    Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    // Сумма стоит отдельной строкой: в подписи кнопки она теряла цифры на узком экране.
                    if (autoCover) {
                        KitText(coverHint ?: ("Первый перевод " + dateLabel(day) + " · " + rubText(firstCover ?: Kop(0)) + " ₽"),
                            Modifier.testTag("op-cover-first"), color = if (coverHint == null) Kit.Green else Kit.Muted,
                            size = KitType.Label, lineHeight = KitType.NoteLine)
                    } else if (fullCardPay) {
                        KitText(
                            "Весь долг на " + dateLabel(day) +
                                (fullCardAmount?.let { ": " + moneyText(it.v, currency) } ?: ""),
                            color = Kit.Muted,
                            size = KitType.Label,
                            lineHeight = KitType.NoteLine,
                        )
                    } else if (fullLoanPay) {
                        KitText(
                            loanCloseLabel(closeSum ?: Kop(0), currency) + " на " + dateLabel(day),
                            color = Kit.Muted,
                            size = KitType.Label,
                            lineHeight = KitType.NoteLine,
                        )
                    } else {
                        opSaveAmount(type, parsed, currency)?.let { amount ->
                            KitText(amount, color = Kit.Muted, size = KitType.Label, lineHeight = KitType.NoteLine)
                        }
                    }
                    // Проверка траты до сохранения: сколько можно потратить после этой суммы.
                    if (type == OpType.SPEND && parsed != null) {
                        // Прогноз считается на выбранный день: после зарплаты лимит уже другой,
                        // и помнить старую оценку по asOf нельзя (ревью 20.12, B-688).
                        val safe = remember(snapshot, state.profile, state.asOf, day) {
                            spendableOn(snapshot, state.profile, day)
                        }
                        // Сумма в валюте счёта переводится в рубли по курсу на день записи, как сама
                        // запись: доллар не вычитается из рублей один к одному (B-628).
                        val spendRub = rateFor(profile.rates, currency, day).rub(parsed)
                        if (safe != null && day == asOf && parsed > 0L && (spendCard != null || routed.isNotEmpty() || sameDayCheck)) {
                            val source = account
                            var preview by remember(profile, day, source, parsed, category, includedInCheck, sameDayCheck) { mutableStateOf<Spendable?>(null) }
                            var done by remember(profile, day, source, parsed, category, includedInCheck, sameDayCheck) { mutableStateOf(false) }
                            LaunchedEffect(profile, day, source, parsed, category, includedInCheck, sameDayCheck) {
                                delay(180)
                                preview = withContext(Dispatchers.Default) {
                                    afterCardPurchase(profile, day, source, Kop(parsed), category,
                                        rateSnapshot(profile.rates, currency, day), includedInCheck)
                                }
                                done = true
                            }
                            val after = preview
                            val text = when {
                                after != null -> "После покупки до " + dayMonth(after.until) + " останется " +
                                    rubAmount(after.totalForPurchases) + if (after.byCard.v > 0L)
                                    ", из них с карты " + rubAmount(after.byCard) else ""
                                !done -> "Пересчитываю остаток…"
                                else -> "Не удалось рассчитать остаток. Проверьте сумму и счёт."
                            }
                            KitText(text, Modifier.testTag("op-save-left"), color = if (done && after == null)
                                Kit.Warn else Kit.Muted, size = KitType.Label, lineHeight = KitType.NoteLine)
                            if (spendRub > safe.totalForPurchases) KitLabel(
                                "Сверх бюджета на " + rubAmount(spendRub - safe.totalForPurchases), color = Kit.Warn)
                        } else if (safe != null) {
                            val rest = safe.amount.v - spendRub.v
                            KitText(
                                "Оценка на " + dateLabel(day),
                                Modifier.testTag("op-save-day"),
                                color = Kit.Muted,
                                size = KitType.Small,
                                lineHeight = KitType.NoteLine,
                            )
                            KitText(
                                spendAfterLine(safe, spendRub),
                                Modifier.testTag("op-save-left"),
                                color = if (rest < 0L) Kit.Warn else Kit.Muted,
                                size = KitType.Label,
                                lineHeight = KitType.NoteLine,
                            )
                            spendOverAvailableWarning(safe, spendRub)?.let { warning ->
                                KitText(
                                    warning,
                                    Modifier.testTag("op-save-warning"),
                                    color = Kit.Warn,
                                    size = KitType.Label,
                                    lineHeight = KitType.NoteLine,
                                )
                            }
                        }
                    }
                    // Причина отказа стоит рядом с кнопкой, а не в конце длинной формы: человек
                    // нажимает «Записать» и сразу видит, чего не хватает (аудит 1 декабря, D01).
                    (if (autoCover) hint else accountHint ?: hint)?.let { message ->
                        KitText(
                            message,
                            modifier = Modifier.testTag("op-save-error").semantics {
                                liveRegion = LiveRegionMode.Polite
                            },
                            color = Kit.Warn,
                            size = KitType.Label,
                            lineHeight = KitType.NoteLine,
                        )
                    }
                    KitButton(
                        text = opSaveLabel(type),
                        modifier = Modifier.testTag("op-save"),
                        enabled = coverHint == null && accountHint == null,
                        fullWidth = true,
                    ) {
                        if (sum == null && !fullPayoff) {
                            hint = "Введите положительную сумму в валюте счёта."
                        } else if (type == OpType.CARD_PAY && account == cardTarget?.id) {
                            hint = "Выберите другой счёт для погашения карты."
                        } else if (type == OpType.CARD_PAY && paySources.none { it.id == account }) {
                            hint = "Выберите обычный рублёвый счёт, открытый к дате платежа."
                        } else if (type == OpType.CARD_PAY && cardTarget?.openedOn?.let { it > day } == true) {
                            hint = "Выберите дату после открытия карты."
                        } else if (type == OpType.CASH && (cashTo == null || cashTo == cardTarget?.id)) {
                            hint = "Выберите счёт для зачисления наличных."
                        } else if (type == OpType.TRANSFER && toAccount == account) {
                            hint = TRANSFER_SELF_HINT
                        } else if (type == OpType.PREPAY && loan == null) {
                            hint = "Выберите кредит: досрочке нужен адресат"
                        } else if (type == OpType.CASH && cardTarget == null) {
                            hint = "Выберите карту: снимать не с чего"
                        } else if (type == OpType.CARD_PAY && cardTarget == null) {
                            hint = "Выберите карту: погашать нечего"
                        } else if (type == OpType.TRANSFER && !autoCover && transfer == null) {
                            hint = TRANSFER_NO_RATE_HINT
                        } else if (
                            opTypeRepeatsInMode(type, fullPayoff) &&
                            repeatPeriodProblem(repeatPeriod, repeatDaysText) != null
                        ) {
                            // Пока шаг «Свой шаг» не число от 1 до 366, серию не создаём:
                            // иначе пустой шаг стал бы ежемесячным повтором (ревью 20.12, B-689).
                            hint = repeatPeriodProblem(repeatPeriod, repeatDaysText)
                        } else {
                            // Запись, которую только что создали: экран предложит её отменить.
                            val saveSum = sum ?: Kop(0)
                            var justSaved: Op? = null
                            var outcome: SaveOutcome = SaveOutcome.Saved
                            fun record(created: Op) {
                                val result = state.addOp(created, includedInCheck)
                                if (result is SaveOutcome.Failed) {
                                    outcome = result
                                    return
                                }
                                justSaved = created
                            }
                            when (type) {
                                OpType.SPEND, OpType.INCOME, OpType.TRANSFER, OpType.CARD_PAY ->
                                    if (fullCardPay && card != null) {
                                        // Полное погашение это план, а не факт: сумма живёт в дне платежа.
                                        // Номер по типу: nextOpId не видит разовые операции и повторялся бы.
                                        outcome = state.edit { p ->
                                            p.copy(
                                                oneOffs = p.oneOffs + OneOff(
                                                    id = OneOffId(nextCardFullId(p)),
                                                    date = day,
                                                    amount = Kop(0),
                                                    kind = OneOffKind.CARD_PAY,
                                                    title = noteText.ifBlank { "Погашение карты" }.trim(),
                                                    account = account,
                                                    card = card,
                                                    full = true,
                                                ),
                                            )
                                        }
                                    } else if (repeatPeriod != RepeatPeriod.NONE) {
                                    // Серия это правило на будущее: сетка месяцев, а не одна запись.
                                    val amountRub = scheduleRub(rateFor(profile.rates, currency, day), saveSum.v)
                                    if (amountRub == null) {
                                        hint = "Проверьте курс и сумму. После пересчёта нужна хотя бы одна копейка."
                                        return@KitButton
                                    }
                                    val seriesId = newSeriesId(profile)
                                    val version = SeriesVersion(
                                        seriesId = seriesId,
                                        validFrom = day,
                                        anchorMonth = day.ym,
                                        day = day.d,
                                        everyMonths = repeatEveryMonths(repeatPeriod),
                                        everyDays = repeatEveryDays(repeatPeriod, repeatDaysText),
                                        // Повтор живёт в плане, а план считается в рублях: сумма
                                        // переводится курсом на день записи один раз, как снимок.
                                        amount = amountRub,
                                        kind = when (type) {
                                            OpType.SPEND -> OpKind.SPEND
                                            OpType.INCOME -> OpKind.INCOME
                                            // Погашение карты это перевод на карту, но в ленте
                                            // оно не появляется: платёж уже стоит в плане (пункт 17).
                                            else -> OpKind.TRANSFER
                                        },
                                        accountId = account,
                                        // Получатель и режим нужны переводу и погашению карты:
                                        // у траты и дохода получателя нет.
                                        to = when (type) {
                                            OpType.TRANSFER -> toAccount
                                            OpType.CARD_PAY -> card
                                            else -> null
                                        },
                                        payCard = type == OpType.CARD_PAY,
                                        mode = if (type == OpType.TRANSFER) repeatMode
                                        else com.wolfpaw.consigliere.core.model.SeriesAmountMode.FIXED,
                                        categoryId = if (type == OpType.SPEND) categoryIdFor(profile, category) else "",
                                        categoryName = if (type == OpType.SPEND) category else "",
                                        note = noteText.trim().ifBlank {
                                            when (type) {
                                                OpType.SPEND -> "Трата"
                                                // Перевод без названия не называется «Доход».
                                                OpType.TRANSFER -> ""
                                                else -> "Доход"
                                            }
                                        },
                                    )
                                    outcome = if (state.profile !== profile) {
                                        SaveOutcome.Failed("Данные изменились. Откройте операцию заново.")
                                    } else {
                                        state.edit { p -> p.copy(seriesVersions = p.seriesVersions + version) }
                                    }
                                } else if (type == OpType.CARD_PAY) {
                                    record(
                                        Op(
                                            id = nextOpId(profile),
                                            date = day,
                                            amount = Kop(-saveSum.v),
                                            account = account,
                                            to = card,
                                            kind = OpKind.TRANSFER,
                                            recordedAt = asOf,
                                            source = OpSource.USER,
                                            note = noteText.ifBlank { "Погашение карты" }.trim(),
                                            ratePpm = rateSnapshot(profile.rates, currency, day),
                                        ),
                                    )
                                } else if (type == OpType.TRANSFER) {
                                    record(
                                        Op(
                                            id = nextOpId(profile),
                                            date = day,
                                            amount = Kop(-saveSum.v),
                                            account = account,
                                            to = toAccount,
                                            kind = OpKind.TRANSFER,
                                            recordedAt = asOf,
                                            source = OpSource.USER,
                                            note = noteText.trim(),
                                            // Перевод с карты это снятие: комиссия лежит в записи, как у снятия наличных.
                                            fee = transferFee,
                                            ratePpm = rateSnapshot(profile.rates, currency, day),
                                        ),
                                    )
                                } else {
                                    record(
                                        Op(
                                            id = nextOpId(profile),
                                            date = day,
                                            amount = if (type == OpType.SPEND) Kop(-saveSum.v) else saveSum,
                                            account = account,
                                            kind = if (type == OpType.SPEND) OpKind.SPEND else OpKind.INCOME,
                                            recordedAt = asOf,
                                            source = OpSource.USER,
                                            category = if (type == OpType.SPEND) category else "",
                                            categoryId = if (type == OpType.SPEND) {
                                                categoryIdFor(profile, category)
                                            } else "",
                                            note = noteText.trim(),
                                            inBalance = false,
                                            // Снимок курса: прошлое потом не пересчитывается сегодняшним курсом.
                                            ratePpm = rateSnapshot(profile.rates, currency, day),
                                        ),
                                    )
                                }
                                OpType.CASH -> record(
                                    Op(
                                        id = nextOpId(profile),
                                        date = day,
                                        // Сумма записи это то, что человек получил на руки, а комиссия лежит рядом:
                                        // из неё считается рост долга, и правка условий карты прошлое не меняет.
                                        amount = saveSum,
                                        fee = cashTake?.fee ?: Kop(0),
                                        account = cardTarget!!.id,
                                        // Куда пришли наличные: без счёта они не зачисляются.
                                        to = cashTo,
                                        kind = OpKind.CARD_CASH,
                                        recordedAt = asOf,
                                        source = OpSource.USER,
                                        note = noteText.ifBlank { "Снятие наличных" }.trim(),
                                        ratePpm = rateSnapshot(profile.rates, currency, day),
                                    ),
                                )
                                OpType.PREPAY -> outcome = state.edit { p ->
                                    p.copy(
                                        oneOffs = p.oneOffs + OneOff(
                                            id = OneOffId(com.wolfpaw.consigliere.core.model.NewIds.next("prepay")),
                                            date = day,
                                            // Полное погашение суммы не хранит: её каждый раз считает
                                            // движок остатком и процентами на дату (`B-477`).
                                            amount = if (fullLoanPay) Kop(0) else saveSum,
                                            kind = OneOffKind.PREPAY,
                                            title = noteText.ifBlank { if (fullLoanPay) "Погашение кредита" else "Досрочка" }.trim(),
                                            loan = loan,
                                            full = fullLoanPay,
                                            effect = effect,
                                        ),
                                    )
                                }
                            }
                            // Отказ записи оставляет форму открытой: введённое не теряется,
                            // причина уже стоит в строке состояния (B-267).
                            val saved = outcome
                            if (saved is SaveOutcome.Failed) {
                                hint = saved.message
                            } else {
                                justSaved?.let(onSaved)
                                onClose()
                            }
                        }
                    }
                }
            },
        ) {
            OpLabel("Что записываем")
            // Шесть видов записи: снятие наличных стоит рядом с погашением, проверка покупки живёт ссылкой под суммой.
            // Ряды стоят в Column: пока они лежали прямо в BoxWithConstraints, то есть в Box, второй ряд
            // рисовался поверх первого. На экране было три плитки вместо шести, «Доход» и «Перевод»
            // из сетки не выбирались (B-84).
            // Сколько плиток в ряду, решают ширина и измеренная ширина подписи: на крупном шрифте
            // «Досрочка» перестаёт помещаться в треть полосы, и плиток в ряду становится две.
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val scale = LocalDensity.current.fontScale
                val labelWidthDp = widestLabelDp(
                    OpType.writeKinds.map { it.title },
                    opChipLabelSp(scale),
                    FontWeight.SemiBold,
                )
                val columns = opTypeColumns(maxWidth.value, scale, labelWidthDp)
                OpEqualGrid(opTypeRows(columns), columns) { t, tile ->
                    OpChip(t.title, type == t, "op-type-" + t.name.lowercase(), tile, KitSheet.Kind, t.icon) {
                        chooseType(t)
                    }
                }
            }

            // При полном погашении сумму не вводят: её считает день платежа.
            if (!fullPayoff && !autoCover) {
                OpAmountField(
                    value = amountText,
                    sign = signOf(currency),
                    onValueChange = { text ->
                        amountText = if (operationAmount(text, currency) != null) moneyTyping(text) else text
                        hint = null
                    },
                    onClear = {
                        amountText = ""
                        hint = null
                    },
                    onTyping = { typing = it },
                )
            }

            if (!fullPayoff && !autoCover) {
                // Быстрые суммы: частые траты набираются одним нажатием, копейки не теряются.
                // Только для записи: правка начинается с уже готовой суммы.
                // В один ряд, пока все три подписи помещаются в треть ширины; иначе плитки
                // переносятся целиком, и слово не режется.
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val scale = LocalDensity.current.fontScale
                    val quick = QUICK_ADD.map { "+" + rubText(it) to it }
                    val labelWidthDp = widestLabelDp(quick.map { it.first }, opChipLabelSp(scale), FontWeight.Normal)
                    val columns = quickAddColumns(maxWidth.value, labelWidthDp)
                    OpEqualGrid(gridRows(quick, columns), columns) { (label, add), tile ->
                        OpChip(label, false, "op-quick-" + add.v, tile, KitSheet.Quick, choice = false) {
                            amountText = addAmountText(amountText, add)
                            hint = null
                        }
                    }
                }
            }

            if (sameDayCheck) {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = Kit.Touch)
                        .clickable { includedInCheck = !includedInCheck }.testTag("op-already-checked"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        OpLabel("Уже учтено при сверке")
                        OpNote(when {
                            includedInCheck -> "Сверенный остаток останется прежним."
                            type == OpType.INCOME -> "Поступление увеличит остаток после сверки."
                            else -> "Покупка уменьшит остаток после сверки."
                        })
                    }
                    OpSwitch(includedInCheck)
                }
            }

            // Повтор прошлой записи того же вида: сумма, название, категория и счёт подставляются разом.
            val repeatKind = when (type) {
                OpType.SPEND -> OpKind.SPEND
                OpType.INCOME -> OpKind.INCOME
                else -> null
            }
            val lastSame = repeatKind?.let { k -> lastRepeatable(profile.ops, k, day) }
            if (lastSame != null) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = Kit.Touch)
                        .clickable {
                            // Повторить последнюю трату одним нажатием: запись создаётся сразу (B-606).
                            val nowProfile = state.profile ?: profile
                            val copy = lastSame.copy(
                                id = nextOpId(nowProfile),
                                date = day,
                                recordedAt = asOf,
                                source = OpSource.USER,
                                account = if (nowProfile.accounts.any { it.id == lastSame.account }) lastSame.account else account,
                                categoryId = com.wolfpaw.consigliere.core.model.categoryIdFor(nowProfile, lastSame.category),
                            )
                            val outcome = state.addOp(copy, if (copy.account == account) includedInCheck else day < asOf)
                            if (outcome is SaveOutcome.Failed) hint = outcome.message else {
                                onSaved(copy)
                                onClose()
                            }
                        }
                        .testTag("op-repeat-last")
                        .semantics { contentDescription = repeatLabel(lastSame) },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    KitIconView(KitIcon.CLOCK, Kit.Accent, 16.dp)
                    Text(repeatLabel(lastSame), color = Kit.Accent, fontSize = KitType.Label.sp, maxLines = 2)
                }
            }
            // Плитки частых трат с суммой по умолчанию (B-606): касание подставляет сумму, название, категорию и счёт.
            if (type == OpType.SPEND) {
                val frequent = remember(profile.ops, day) { frequentSpends(profile.ops, day) }
                if (frequent.isNotEmpty()) {
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        frequent.forEachIndexed { i, sp ->
                            OpChip(
                                text = sp.title + " · " + rubText(sp.amount) + " ₽",
                                selected = false,
                                tag = "op-frequent-$i",
                                surface = KitSheet.Quick,
                                choice = false,
                            ) {
                                amountText = rubText(sp.amount)
                                noteText = sp.note
                                categoryFill = CategoryFill(sp.category)
                                if (profile.accounts.any { it.id == sp.account }) account = sp.account
                                hint = null
                            }
                        }
                    }
                }
            }

            when (type) {
                OpType.SPEND, OpType.INCOME -> {
                    OpLabel(if (type == OpType.SPEND) "С какого счёта" else "На какой счёт")
                    if (accounts.isEmpty()) {
                        OpNote("Запись пойдёт в общую сумму: счёт можно не выбирать")
                    } else {
                        OpAccountChips(accounts, account) { picked ->
                            account = picked
                            hint = null
                        }
                        // Трата с кредитной карты: сначала уходят свои деньги, а долг начинается после них.
                        val onCard = spendMoney
                        if (onCard != null) {
                            val (card, money) = onCard
                            cardOwnLabel(money, card.currency)?.let { OpInfo(it) }
                            OpInfo(cardAvailableLabel(money, card.currency))
                            if (day == asOf) routed[card.id]?.let { allocated ->
                                OpInfo("На покупки из бюджета выделено " + rubAmount(allocated))
                            }
                            val sum = parsed
                            if (sum != null) OpInfo(cardSpendLabel(money, Kop(sum), card.currency))
                        }
                    }
                }
                OpType.TRANSFER -> {
                    OpLabel("Откуда")
                    OpAccountChips(profile.accountsInDisplayOrder(), account) { picked ->
                        account = picked
                        hint = null
                    }
                    OpLabel("Куда")
                    OpAccountChips(profile.accountsInDisplayOrder().filter { it.id != account }, toAccount) { picked ->
                        toAccount = picked
                        hint = null
                    }
                }
                OpType.CARD_PAY -> {
                    OpLabel("С какого счёта")
                    // Гасимая карта не предлагается источником: перевод с неё на себя не платёж.
                    if (paySources.isEmpty()) {
                        OpNote("Нет счёта, с которого платить")
                    } else {
                        OpAccountChips(paySources, account) { picked ->
                            account = picked
                            hint = null
                        }
                    }
                    OpLabel("Какую карту гасим")
                    val cards = profile.accounts.filter { it.kind == Account.Kind.CREDIT_CARD }
                    if (cards.isEmpty()) {
                        OpNote("Кредитных карт нет")
                    } else {
                        OpAccountChips(cards, card ?: cards.first().id) { picked ->
                            card = picked
                            hint = null
                        }
                        // Одно действие на выбор: внести сумму или погасить весь долг (`B-276`).
                        OpLabel("Что делаем")
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OpChip("Внести сумму", !fullPay, "op-card-amount") {
                                fullPay = false
                                hint = null
                            }
                            OpChip("Погасить весь долг", fullPay, "op-card-full") {
                                fullPay = true
                                repeatPeriod = RepeatPeriod.NONE
                                amountText = ""
                                hint = null
                            }
                        }
                        // Долг на выбранную дату: подстановка для режима «Внести сумму».
                        val debt = payDebt
                        if (!fullPay && debt != null) {
                            val whole = payLimit?.suggestion ?: debt
                            Text(
                                "Закрыть весь долг: " + moneyText(whole.v, currency) + " на " + dateLabel(day),
                                Modifier
                                    .heightIn(min = Kit.Touch)
                                    .accessibleClick({ amountText = rubText(whole) }, "Закрыть весь долг"),
                                color = Kit.Accent,
                                fontSize = KitType.Label.sp,
                            )
                        }
                        if (fullPay) {
                            Text(
                                "Сумма посчитается в день платежа: в неё войдут проценты и траты до него.",
                                Modifier.fillMaxWidth().testTag("op-card-full-hint"),
                                color = Kit.Muted,
                                fontSize = KitType.Label.sp,
                                lineHeight = 18.sp,
                            )
                        }
                        // Больше долга записать можно: излишек останется своими деньгами на карте.
                        val over = payOver
                        if (over != null) {
                            Text(
                                over,
                                Modifier.fillMaxWidth().testTag("op-card-over"),
                                color = Kit.Warn,
                                fontSize = KitType.Label.sp,
                                lineHeight = 18.sp,
                            )
                        }
                        val onCard = payCard?.let { card -> cardMoneyOn(snapshot, profile, card, day)?.let { card to it } }
                        if (onCard != null) {
                            val (card, money) = onCard
                            cardOwnLabel(money, card.currency)?.let { OpInfo(it) }
                            OpInfo(cardAvailableLabel(money, card.currency))
                        }
                    }
                }
                OpType.CASH -> {
                    OpLabel("С какой карты снимаем")
                    val cards = profile.accounts.filter { it.kind == Account.Kind.CREDIT_CARD }
                    if (cards.isEmpty()) {
                        OpNote("Кредитных карт нет")
                    } else {
                        OpAccountChips(cards, card ?: cards.first().id) { picked ->
                            card = picked
                            hint = null
                        }
                        val take = cashTake
                        if (take != null) {
                            OpInfo(
                                "Наличными " + moneyText(take.cash.v, currency) + ", комиссия " +
                                    moneyText(take.fee.v, currency) + ". Долг карты вырастет на " +
                                    moneyText(take.debt.v, currency) + ".",
                            )
                        }
                        if (cashTerms == null) {
                            OpNote("Снятие без комиссии: условия снятия правятся в «Данных», лист счёта.")
                        }
                    }
                    // Наличные приходят на свой счёт: без него они бы на счёт не попали.
                    OpLabel(CASH_RECEIVER_HINT)
                    val receivers = profile.accountsInDisplayOrder().filter { it.kind != Account.Kind.CREDIT_CARD }
                    if (receivers.isEmpty()) {
                        OpNote("Заведите счёт, куда зачислять наличные.")
                    } else {
                        // Наличные всегда приходят на счёт: «Без счёта» больше нет, по умолчанию
                        // это «Наличные» (слова владельца 04.12). Счёт можно сменить.
                        OpAccountChips(receivers, cashTo ?: receivers.first().id) { picked ->
                            cashTo = picked
                            hint = null
                        }
                    }
                }
                OpType.PREPAY -> {
                    OpLabel("Какой кредит")
                    val loans = profile.loans
                    if (loans.isEmpty()) {
                        OpNote("Кредитов нет")
                    } else {
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            prepayLoanChoices(loans).forEach { l ->
                                OpChip(l.name, loan == l.id, "op-loan-" + l.id.v) { loan = l.id }
                            }
                        }
                    }
                    OpLabel("Сколько")
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OpChip("Досрочка", !fullLoan, "op-loan-part") {
                            fullLoan = false
                            hint = null
                        }
                        OpChip("Погасить весь кредит", fullLoan, "op-loan-full") {
                            fullLoan = true
                            repeatPeriod = RepeatPeriod.NONE
                            amountText = ""
                            hint = null
                        }
                    }
                    // Что уменьшаем, спрашивается только у частичной досрочки: закрытому кредиту
                    // нечего уменьшать (`B-477`).
                    if (!fullLoan) {
                        OpLabel("Что уменьшаем")
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OpChip("Срок", effect == PrepayEffect.TERM, "op-effect-term") { effect = PrepayEffect.TERM }
                            OpChip("Платёж", effect == PrepayEffect.PAYMENT, "op-effect-payment") { effect = PrepayEffect.PAYMENT }
                        }
                        // Сумма закрытия видна и без включения режима: человек решает, хватает ли денег.
                        val sum = closeSum
                        if (sum != null && sum.v > 0L) {
                            Text(
                                "Закрыть весь кредит: " + moneyText(sum.v, currency) + " на " + dateLabel(day),
                                Modifier
                                    .heightIn(min = Kit.Touch)
                                    .accessibleClick({ fullLoan = true; amountText = "" }, "Закрыть весь кредит"),
                                color = Kit.Accent,
                                fontSize = KitType.Label.sp,
                            )
                        }
                    } else {
                        Text(
                            loanCloseLabel(closeSum ?: Kop(0), currency) + " на " + dateLabel(day) +
                                ". В сумму входят тело долга и проценты по фактическим дням.",
                            Modifier.fillMaxWidth().testTag("op-loan-full-hint"),
                            color = Kit.Muted,
                            fontSize = KitType.Label.sp,
                            lineHeight = 18.sp,
                        )
                    }
                }
            }

            // Повтор это свойство обычной записи: тумблер «Повторять» и два вида: каждый месяц
            // или свой шаг в днях (решение владельца 01.01.2027). У полного погашения повтора нет:
            // это разовое закрытие долга (`B-276`).
            if (opTypeRepeatsInMode(type, fullPayoff)) {
                OpRepeatPicker(repeatPeriod, repeatDaysText, {
                    repeatPeriod = it
                    if (it == RepeatPeriod.NONE) repeatMode = com.wolfpaw.consigliere.core.model.SeriesAmountMode.FIXED
                    hint = null
                }, { repeatDaysText = it; hint = null })
                // Режим суммы нужен только переводу: трата и доход всегда одной суммой.
                if (type == OpType.CARD_PAY && repeatPeriod != RepeatPeriod.NONE) {
                    OpInfo("Платёж по расписанию уменьшает долг и учитывается в минимальном платеже. После погашения долга переводы продолжатся, пока вы не отключите повтор.")
                }
                if (type == OpType.TRANSFER && repeatPeriod != RepeatPeriod.NONE) {
                    OpLabel("Сумма перевода")
                    if (autoCover) OpInfo("В каждый срок перевод закроет нехватку получателя до конца месяца в пределах свободных денег отправителя.")
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OpChip(
                            "Одна сумма",
                            repeatMode == com.wolfpaw.consigliere.core.model.SeriesAmountMode.FIXED,
                            "op-repeat-fixed",
                        ) { hint = null; repeatMode = com.wolfpaw.consigliere.core.model.SeriesAmountMode.FIXED }
                        OpChip(
                            "Покрывать нехватку",
                            repeatMode == com.wolfpaw.consigliere.core.model.SeriesAmountMode.COVER_SHORTFALL,
                            "op-repeat-cover",
                        ) { hint = null; repeatMode = com.wolfpaw.consigliere.core.model.SeriesAmountMode.COVER_SHORTFALL }
                    }
                }
                repeatPeriodProblem(repeatPeriod, repeatDaysText)?.let { problem ->
                    KitText(problem, color = Kit.Warn, size = KitType.Label, lineHeight = KitType.NoteLine)
                }
            }

            OpLabel("Название · необязательно")
            OpNameField(noteText) { text ->
                noteText = text
                // Знакомое название подставляет свою категорию, пока человек не выбрал другую.
                if (type == OpType.SPEND) {
                    categoryFill = categoryAfterTyping(text, categoryFill, categoryMemory, categoryTiles)
                }
            }

            OpLabel("Дата")
            OpDateDrop(day, asOf) { calendarOpen = true }

            if (type == OpType.SPEND) {
                OpLabel("Категория · можно не выбирать")
                // Полное имя выбранного стоит над сеткой: плитки узкие и сокращают длинные слова.
                OpSelectedCategory(category, "op-category-selected")
                OpCategoryGrid(profile, category, state.asOf, ops = profile?.ops.orEmpty()) { picked ->
                    categoryFill = CategoryFill(picked)
                }
                if (categoryFill.auto) {
                    OpNote("Категория по прошлой трате с таким началом названия. Можно выбрать другую.")
                }
            }

            if (type != OpType.PREPAY && type != OpType.TRANSFER) {
                val reconciled = profile.observations.firstOrNull { it.date == day && it.account == account }
                if (day > asOf) {
                    if (type == OpType.SPEND) {
                        OpInfo(dateLabel(day) + " в будущем. " + futureSpendNotice())
                    } else {
                        OpInfo(futureOpNotice(type, day))
                    }
                } else if (reconciled != null && !sameDayCheck) {
                    OpInfo("Счёт «" + accountName(profile, account) + "» сверяли " + dateLabel(day) + ".")
                }
            }

            // Перевод с карты: это снятие, а не перевод между своими. Человек видит комиссию и рост долга.
            if (transferCard != null) {
                OpInfo("Перевод с кредитной карты это снятие: комиссия и проценты")
                if (parsed != null) {
                    OpInfo(
                        "Комиссия " + moneyText(transferFee.v, transferCard.currency) +
                            ". Долг карты вырастет на " +
                            moneyText(parsed + transferFee.v, transferCard.currency) + ".",
                    )
                }
            }

            // Перевод в другую валюту: сколько зачислится и сколько рублей съест округление курса.
            if (type == OpType.TRANSFER && parsed != null && transferFrom != null && transferTo != null) {
                if (transfer == null) {
                    OpInfo(TRANSFER_RATE_NOTE)
                } else if (transfer.cross) {
                    OpInfo(
                        "Спишется " + moneyText(transfer.debited.v, transfer.fromCurrency) + ", зачислится " +
                            moneyText(transfer.credited.v, transfer.toCurrency) + " по курсу " +
                            fmtPpm(transfer.ppm) + "\u00A0₽ за единицу.",
                    )
                    OpInfo("Разница курса: " + rubText(transfer.difference) + "\u00A0₽. Она не создаёт денег: округление при переводе.")
                }
            }

            OpNote(
                when (type) {
                    OpType.SPEND -> "Трата входит в бюджет. Перерасход уменьшит остаток, который перейдёт в следующий месяц."
                    OpType.INCOME -> "Доход увеличит свободные деньги месяца. Сумму на жизнь он не увеличивает сам: она пересчитается планом."
                    OpType.TRANSFER -> "Между обычными счетами свободные деньги не меняются: деньги остаются у вас. " +
                        "С копилки свободных станет больше, на копилку меньше."
                    OpType.CARD_PAY -> "Погашение карты это перевод: долг уменьшается, деньги уходят со счёта. " +
                        "Больше долга записать можно: излишек останется своими деньгами на карте."
                    OpType.CASH -> "Снятие это не доход: деньги заняты у банка. Долг карты вырастет на сумму и комиссию."
                    OpType.PREPAY -> "Досрочка уменьшает долг и не тратит жизнь. Она изменит график с этой даты."
                },
            )

        }

        if (calendarOpen) {
            OpCalendar(
                asOf = asOf,
                selected = day,
                ops = profile.ops,
                futureHint = if (type == OpType.SPEND) futureSpendNotice() else null,
                onPick = { picked ->
                    day = picked
                    calendarOpen = false
                },
                onClose = { calendarOpen = false },
            )
        }
    }
}

/** Вид записи в листе «+». Досрочка это план, остальные - записи человека. */
enum class OpType(val title: String, val icon: KitIcon) {
    SPEND("Трата", KitIcon.WALLET),
    INCOME("Доход", KitIcon.PLUS),
    TRANSFER("Перевод", KitIcon.RIGHT),
    CARD_PAY("Погасить", KitIcon.CARD_CREDIT),
    PREPAY("Досрочка", KitIcon.CLOCK),
    CASH("Снятие", KitIcon.CASH),
    ;

    companion object {
        /** Шесть видов записи в плитках. */
        val writeKinds: List<OpType> = listOf(SPEND, INCOME, TRANSFER, CARD_PAY, PREPAY, CASH)
    }
}

/**
 * Сколько плиток вида записи в ряду: ширина полосы, системный шрифт и ширина самой подписи.
 *
 * [widthDp] приходит без полей страницы: их уже снял каркас листа, как и в [accountColumns].
 * [labelWidthDp] это измеренная ширина самой длинной подписи в тех же dp, каким её нарисует плитка.
 *
 * Ширина задаёт предел: уже 360 dp три плитки стояли бы тесно. Ступень шрифта HUGE (1,8 и выше)
 * тоже даёт две: подпись растёт быстрее плитки. Последнее слово за мерой: если подпись
 * не влезла в треть, колонок две, а в крайнем случае одна.
 *
 * Числа держит `OpTypeTilesTest`: 411 dp и шрифт 1,0 дают три, 320 dp и крупный шрифт две.
 */
internal fun opTypeColumns(widthDp: Float, fontScale: Float, labelWidthDp: Float): Int {
    val byWidth = if (widthDp < 360f) 2 else 3
    val byFont = if (fontStepOf(fontScale) == FontStep.HUGE) 2 else 3
    var columns = minOf(byWidth, byFont)
    while (columns > 1 && !tileFitsLabel(widthDp, columns, labelWidthDp, ChoiceTilePadDp)) columns--
    return columns
}

/** Ряды плиток видов записи: все шесть видов, по [columns] в ряду, второй ряд не теряется. */
internal fun opTypeRows(columns: Int): List<List<OpType>> = gridRows(OpType.writeKinds, columns)

/** Ряды равной сетки: по [columns] плиток, последний ряд бывает короче. */
internal fun <T> gridRows(items: List<T>, columns: Int): List<List<T>> = items.chunked(columns)

/**
 * У каких видов записи есть повтор.
 *
 * Трата, доход и перевод (решение владельца 02.12, пункт 17, ответ «1Б»). У погашения карты
 * повтор идёт своим графиком, у досрочки настройкой кредита, снятие повторять незачем.
 */
internal fun opTypeRepeats(type: OpType): Boolean =
    type == OpType.SPEND || type == OpType.INCOME || type == OpType.TRANSFER || type == OpType.CARD_PAY

/** Повтор доступен и в выбранном режиме: у полного погашения его нет (`B-276`). */
internal fun opTypeRepeatsInMode(type: OpType, fullCardPay: Boolean): Boolean =
    opTypeRepeats(type) && !(type == OpType.CARD_PAY && fullCardPay)

/**
 * Состояние повтора после смены вида записи: включённый повтор гаснет там, где его нет.
 *
 * Иначе человек уходил на перевод и возвращался к трате с серией, строку которой уже не видел.
 */
internal fun repeatAfterTypeChange(current: RepeatPeriod, next: OpType): RepeatPeriod =
    if (opTypeRepeats(next)) current else RepeatPeriod.NONE

/** Зазор между плитками плотной сетки: 6 dp, шкала 4/8/12/16/24 разрешает его в сетках. */
private const val TileGapDp = 6f

/** Поля плитки выбора по бокам: 10 dp с каждой стороны. */
private const val ChoiceTilePadDp = 10f

/** Поля плитки счёта по бокам: 8 dp, имя в две смысловые строки и без значка. */
private const val AccountTilePadDp = 8f

/** Ширина одной плитки равной сетки: [columns] плиток и зазоры между ними. */
internal fun tileWidthDp(widthDp: Float, columns: Int): Float =
    (widthDp - TileGapDp * (columns - 1)) / columns

/** Помещается ли подпись шириной [labelWidthDp] в плитку равной сетки: [padDp] это поля с каждой стороны. */
internal fun tileFitsLabel(widthDp: Float, columns: Int, labelWidthDp: Float, padDp: Float): Boolean =
    columns >= 1 && tileWidthDp(widthDp, columns) - 2 * padDp >= labelWidthDp

/**
 * Сколько плиток счёта в ряду.
 *
 * При 411 dp и шрифте 1,0 три: под плитку остаётся 125 dp при полях 12 и зазорах 6.
 * На 320 dp и при крупном шрифте две, когда самое длинное слово имени ещё помещается
 * в половину полосы, иначе одна. Имя переносится по словам, поэтому мерит именно слово.
 */
internal fun accountColumns(widthDp: Float, fontScale: Float, wordWidthDp: Float): Int {
    val byWidth = if (widthDp < 360f) 2 else 3
    val byFont = if (fontStepOf(fontScale) == FontStep.HUGE) 2 else 3
    var columns = minOf(byWidth, byFont)
    while (columns > 1 && !tileFitsLabel(widthDp, columns, wordWidthDp, AccountTilePadDp)) columns--
    return columns
}

/**
 * Сколько плиток быстрой суммы в ряду.
 *
 * Пока самая длинная подпись помещается в треть ширины, все три стоят одним рядом.
 * Если не помещается, плитки переносятся целиком: два и одно, слово не режется.
 */
internal fun quickAddColumns(widthDp: Float, labelWidthDp: Float): Int {
    var columns = 3
    while (columns > 1 && !tileFitsLabel(widthDp, columns, labelWidthDp, ChoiceTilePadDp)) columns--
    return columns
}

/**
 * Строки имени счёта в плитке.
 *
 * Типовое имя вида «Банк · карта» это два смысловых поля: банк и вид счёта. Они и становятся
 * двумя строками. Своё имя человека остаётся одним целым и переносится по словам при отрисовке.
 */
internal fun accountTileLines(name: String): List<String> {
    val clean = name.trim().replace(Regex("\\s+"), " ")
    if (clean.isEmpty()) return listOf("Счёт")
    val parts = clean.split('·').map { it.trim() }.filter { it.isNotEmpty() }
    if (parts.size != 2) return listOf(clean)
    return listOf(parts[0], parts[1].replaceFirstChar { it.uppercaseChar() })
}

/**
 * Ширина самой широкой подписи в dp при текущем кегле и начертании.
 *
 * Мерит тот же движок разметки, что потом рисует подпись: правило колонок опирается
 * на фактическую ширину, а не на число букв. Ключ запоминания это сами подписи,
 * иначе список, собранный на каждой перерисовке, заставлял бы мерить заново.
 */
@Composable
private fun widestLabelDp(labels: List<String>, sizeSp: Float, weight: FontWeight): Float {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val key = labels.joinToString("\u0000")
    return remember(key, sizeSp, weight, density) {
        val style = TextStyle(fontSize = sizeSp.sp, fontWeight = weight)
        val widest = labels.maxOfOrNull { label ->
            measurer.measure(label, style = style, softWrap = false, maxLines = 1).size.width
        } ?: 0
        widest / density.density
    }
}

/**
 * Сетка равных плиток: [columns] в ряду, последний ряд добирается пустым местом.
 *
 * Одна геометрия на виды записи и быстрые суммы: зазор 6 dp, равные доли ширины.
 */
@Composable
private fun <T> OpEqualGrid(rows: List<List<T>>, columns: Int, tile: @Composable (T, Modifier) -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(TileGapDp.dp)) {
        rows.forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(TileGapDp.dp)) {
                row.forEach { item -> tile(item, Modifier.weight(1f)) }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** Кегль подписи плитки выбора: 13 sp, но не мельче 10 sp на экране при крупном системном шрифте. */
internal fun opChipLabelSp(fontScale: Float): Float = cappedTextSp(13f, fontScale, 10f)

/**
 * Плитка выбора: фон, минимум 48 dp, радиус 12 и нажатие лежат на контейнере.
 *
 * Раньше всё это висело прямо на `Text`, и `TextAlign.Center` центрировал только по горизонтали:
 * над буквами оставалось около 10 dp, под ними втрое больше (ревью 1 декабря, P1).
 * Теперь подпись центрирована по обеим осям внутри [Box].
 */
@Composable
internal fun OpChip(
    text: String,
    selected: Boolean,
    tag: String,
    modifier: Modifier = Modifier,
    /** Подложка группы: у вида записи и у быстрых сумм они разные (решение 01.12, `B-221`). */
    surface: Color = KitSheet.Kind,
    /** Значок над подписью: у шести видов записи свой (решение владельца 03.12, `B-285`). */
    icon: KitIcon? = null,
    /**
     * Чип выбирает один вариант из группы: тогда у узла роль переключателя и состояние «выбрано».
     * Быстрые суммы и частые траты это действия, у них остаётся роль кнопки.
     */
    choice: Boolean = true,
    onClick: () -> Unit,
) {
    // Три чипа в ряд: при системном шрифте 2,0 «Погасить» и «Досрочка» перестают влезать
    // и обрезаются. Держим физический размер подписи около 20, иначе слово теряет половину букв.
    val labelSize = opChipLabelSp(LocalDensity.current.fontScale).sp
    Box(
        modifier
            .heightIn(min = Kit.Touch)
            // Подложка листа это SurfaceHigh: невыбранный чип на ней должен быть темнее, иначе он невидим.
            .background(if (selected) Kit.Accent else surface, RoundedCornerShape(Kit.RadiusSmall))
            .then(
                if (choice) {
                    Modifier.accessibleClick(
                        onClick = onClick,
                        description = text,
                        role = Role.RadioButton,
                        selected = selected,
                    )
                } else {
                    Modifier.accessibleClick(onClick = onClick, description = text)
                },
            )
            .testTag(tag)
            .padding(horizontal = ChoiceTilePadDp.dp, vertical = Kit.Space8),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (icon != null) {
                KitIconView(icon, if (selected) Kit.Bg else Kit.Muted, 18.dp)
            }
            Text(
                text,
                color = if (selected) Kit.Bg else Kit.Text,
                fontSize = labelSize,
                maxLines = 1,
                textAlign = TextAlign.Center,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            )
        }
    }
}

/**
 * Строка настройки повтора: во всю ширину, радиус 12, слева название, справа переключатель и слово.
 *
 * Один узел касания и озвучивания на всю строку: раньше чип «Каждый месяц: нет» был кнопкой
 * ростом в подпись, а рядом стояли счета с другим радиусом.
 */
@Composable
private fun OpRepeatPicker(
    period: RepeatPeriod,
    daysText: String,
    onPick: (RepeatPeriod) -> Unit,
    onDays: (String) -> Unit,
) {
    val on = period != RepeatPeriod.NONE
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = Kit.Touch)
            .clickable { onPick(if (on) RepeatPeriod.NONE else RepeatPeriod.MONTH) }
            .testTag("op-repeat-toggle"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            OpLabel("Повторять")
            OpNote(
                when {
                    !on -> "Одна запись, без повтора"
                    period == RepeatPeriod.CUSTOM -> "Раз в несколько дней"
                    else -> "Каждый месяц в это же число"
                },
            )
        }
        OpSwitch(on)
    }
    if (on) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(TileGapDp.dp)) {
            OpChip(
                "Каждый месяц",
                period == RepeatPeriod.MONTH,
                "op-repeat-month",
                Modifier.weight(1f),
                KitSheet.Repeat,
            ) { onPick(RepeatPeriod.MONTH) }
            OpChip(
                "Свой шаг",
                period == RepeatPeriod.CUSTOM,
                "op-repeat-custom",
                Modifier.weight(1f),
                KitSheet.Repeat,
            ) { onPick(RepeatPeriod.CUSTOM) }
        }
        if (period == RepeatPeriod.CUSTOM) {
            OpLabel("Каждые сколько дней")
            KitTextInput(
                value = daysText,
                onValueChange = { text -> onDays(text.trim()) },
                modifier = Modifier.fillMaxWidth().heightIn(min = Kit.Touch).kitInputBox().testTag("op-repeat-days"),
                textStyle = TextStyle(color = Kit.Text, fontSize = KitType.Emphasis.sp),
                numeric = true,
            )
        }
    }
}

/** Переключатель строки настройки: дорожка 40 на 22 dp и бегунок 18 dp, состояние видно по цвету. */
@Composable
internal fun OpSwitch(on: Boolean) {
    Row(
        Modifier
            .size(width = 40.dp, height = 22.dp)
            .background(if (on) Kit.Accent else KitSheet.Repeat, RoundedCornerShape(Kit.RadiusSmall)),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (on) Arrangement.End else Arrangement.Start,
    ) {
        Box(
            Modifier
                .padding(horizontal = 2.dp)
                .size(18.dp)
                .background(if (on) Kit.Bg else Kit.Muted, RoundedCornerShape(Kit.RadiusSmall)),
        )
    }
}

/** Счёт траты по умолчанию: сначала свои свободные деньги, потом карта.
 *
 * По умолчанию тратить свои, а не занимать: долг по карте это решение человека, а не наше.
 * Свободные это счёт без галочки накоплений и не кредитная карта: вклад и кошелёк тоже подходят.
 */
private fun defaultSpendAccount(profile: Profile): AccountId =
    profile.accounts.firstOrNull { it.holdsFreeMoney }?.id
        ?: profile.accounts.firstOrNull { it.kind == Account.Kind.CREDIT_CARD }?.id
        ?: firstAccount(profile)

/**
 * Откуда переводить, когда в листе задан только получатель ([target]).
 *
 * Сначала «Наличные»: туда падает доход без привязки (`B-314`), и деньги на переводе обычно оттуда.
 * Потом обычный счёт трат. Сам получатель источником не бывает: перевод счёта на себя это не перевод.
 */
internal fun defaultTransferSource(profile: Profile, target: com.wolfpaw.consigliere.core.model.AccountId?): com.wolfpaw.consigliere.core.model.AccountId =
    listOfNotNull(
        profile.accounts.firstOrNull { it.kind == Account.Kind.CASH && it.id != target }?.id,
        defaultSpendAccount(profile).takeIf { it != target },
        profile.accounts.firstOrNull { it.id != target && it.holdsFreeMoney }?.id,
        profile.accounts.firstOrNull { it.id != target }?.id,
        defaultSpendAccount(profile),
    ).first()

/** Отказываем до создания серии, если после пересчёта нет положительной суммы. */
internal fun scheduleRub(rate: com.wolfpaw.consigliere.core.CurrencyRate, minor: Long): Kop? =
    if (rate.missing || rate.ppm <= 0L) null else rate.toRub(minor)?.takeIf { it.v > 0L }

internal fun paymentSources(profile: Profile, day: Date): List<Account> =
    profile.accountsInDisplayOrder().filter { source ->
        source.kind != Account.Kind.CREDIT_CARD && !source.savingsOn(day) && source.currencyOn(day) == "RUB" &&
            source.openedOn?.let { it > day } != true
    }

private fun firstCoverEntry(
    preview: com.wolfpaw.consigliere.core.finance.FinanceSnapshot?,
    seriesId: String,
) = preview?.seriesEntries?.filter {
    it.seriesId == seriesId &&
        it.kind == com.wolfpaw.consigliere.core.finance.FinanceSeriesKind.TRANSFER
}?.minByOrNull { it.date }

/** Проверяется именно первое вхождение серии, включая день старта. */
internal fun coverSeriesZeroHint(
    preview: com.wolfpaw.consigliere.core.finance.FinanceSnapshot?,
    seriesId: String,
    expected: Date? = null,
): String? {
    if (preview == null || preview.blocked) return "Не удалось рассчитать перевод. Проверьте счета и дату."
    val first = firstCoverEntry(preview, seriesId)
    if (first == null || expected != null && first.date != expected) {
        return "Первый перевод вне прогноза. Выберите другую дату."
    }
    if (first.mode != com.wolfpaw.consigliere.core.model.SeriesAmountMode.COVER_SHORTFALL) return null
    if (first.paid.v > 0L) return null
    return "Первый перевод составит 0 ₽. До конца месяца нет нехватки или у отправителя нет свободных денег. " +
        "Выберите другой день или «Одна сумма»."
}

/** Название счёта словами; счёт без записи в профиле показывается как «Карта». */
private fun accountName(profile: Profile, id: AccountId): String =
    profile.accounts.firstOrNull { it.id == id }?.name ?: "Карта"

/** Подпись даты: «Сегодня, 18 ноября», «Вчера, 17 ноября», иначе «21 ноября» (макет 2.11). */
private fun opDateLabel(day: Date, asOf: Date): String = when {
    day == asOf -> "Сегодня, " + dateLabel(day)
    day.epochDay == asOf.epochDay - 1L -> "Вчера, " + dateLabel(day)
    else -> dateLabel(day)
}

private val weekdays = listOf("пн", "вт", "ср", "чт", "пт", "сб", "вс")

/** Подпись раздела в листе: 13, серый, как в макете. */
@Composable
internal fun OpLabel(text: String) {
    Text(text, color = Kit.Muted, fontSize = KitType.Label.sp, modifier = Modifier.padding(top = 4.dp))
}

/** Тихая подсказка под полями. */
@Composable
internal fun OpNote(text: String) {
    Text(text, color = Kit.Muted, fontSize = KitType.Small.sp)
}

/** Подсказка на подложке: будущая дата, день сверки (блок «info» макета). */
@Composable
internal fun OpInfo(text: String) {
    Text(
        text,
        color = Kit.Soft,
        fontSize = KitType.Label.sp,
        modifier = Modifier
            .fillMaxWidth()
            .background(Kit.Selected, RoundedCornerShape(Kit.Radius))
            .padding(horizontal = 14.dp, vertical = 12.dp),
    )
}

/** Кегль суммы в листе записи: 34 sp из макета 2.09. */
internal const val OpAmountSp = 34f

/**
 * Ниже этого кегля сумма не опускается: 15 sp это число в строке, а не подпись.
 * Мельче человек на телефоне сумму уже не читает, и тогда лучше прокрутка поля, чем нечитаемое.
 */
internal const val OpAmountMinSp = 15f

/** Запас под курсор и под погрешность шрифта: кегль считается по ширине минус эти 4 dp. */
internal const val OpAmountCursorDp = 4f

/**
 * Ширина цифры в долях кегля, с запасом на начертание: у Roboto цифра это 0,56 кегля,
 * у запасного шрифта бывает чуть больше. Сумма набирается цифрами, поэтому запас считается по ним.
 */
internal const val OpAmountDigitEm = 0.62f

/** Ширина запятой, точки и пробела в долях кегля: они уже цифры. */
internal const val OpAmountThinEm = 0.34f

/**
 * Ширина суммы в долях кегля: цифры считаются широкими, разделители узкими.
 *
 * Нужна, чтобы подобрать кегль без измерения шрифта: разметка и тест считают одно и то же
 * число одной функцией, и экран не может разойтись с проверкой.
 */
internal fun opAmountEm(text: String): Float {
    var em = 0f
    text.forEach { ch -> em += if (ch.isDigit()) OpAmountDigitEm else OpAmountThinEm }
    return em
}

/** Ширина, по которой подбирается кегль: вся ширина листа минус запас под курсор. */
internal fun opAmountFitDp(rowDp: Float): Float = rowDp - OpAmountCursorDp

/**
 * Кегль суммы по ширине поля и длине текста.
 *
 * Сумма обязана быть видна целиком. На 320 dp при системном шрифте 2,0 и сумме «12 345 678,90»
 * кегль 34 sp даёт около 480 dp ширины, и начало уходило за левый край поля. Кегль считается так,
 * чтобы текст занял ширину поля: сверху [OpAmountSp], снизу [OpAmountMinSp]. Ширина в dp, поэтому
 * кегль делится на системный шрифт: физический размер строки важнее числа sp, иначе при 2,0
 * сумма снова не помещается.
 */
internal fun opAmountSp(widthDp: Float, text: String, fontScale: Float): Float {
    val em = opAmountEm(text)
    if (em <= 0f || widthDp <= 0f) return OpAmountSp
    return (widthDp / em / fontScale.coerceAtLeast(0.1f)).coerceIn(OpAmountMinSp, OpAmountSp)
}

/**
 * Сумма крупным полем (макет 2.09): кегль 34, знак валюты и кнопка «Очистить сумму».
 *
 * Знак и очистка стоят в строке подписи, как в поле кита ([com.wolfpaw.consigliere.ui.kit.KitField]):
 * в строке поля они забирали около 68 dp, и на 320 dp при шрифте 2,0 начало суммы уходило за край.
 * Кегль подбирается по фактической ширине поля ([opAmountSp]), поэтому сумма видна целиком
 * и в узком листе, и в альбоме.
 *
 * Сумма вводится как есть: если человек набрал копейки, они не теряются (разбор в [parseRubText]).
 * Подсказки про копейки в листе нет: она запрещена решением владельца (`B-28`).
 * «Готово» на клавиатуре снимает фокус: клавиатура уходит, нижняя панель с «Записать» возвращается.
 * Фокус поля лист читает через [onTyping]: пока клавиатура открыта, шапка листа и вкладки
 * уступают место полю и нижней панели (`B-186`).
 */
@Composable
private fun OpAmountField(
    value: String,
    sign: String,
    onValueChange: (String) -> Unit,
    onClear: () -> Unit,
    onTyping: (Boolean) -> Unit,
) {
    val focusManager = LocalFocusManager.current
    val fontScale = LocalDensity.current.fontScale
    Column(Modifier.fillMaxWidth()) {
        OpLabel("Сумма")
        // Знак валюты и крестик стоят в одной строке с числом, по центру его высоты. Раньше они
        // были отдельной строкой над полем, и на экране казалось, что они висят выше суммы
        // (слова владельца 04.12).
        Row(
            Modifier.fillMaxWidth().heightIn(min = Kit.Touch),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BoxWithConstraints(Modifier.weight(1f)) {
                // Кегль зависит от ширины поля и от того, сколько знаков уже набрано: цифры растут
                // слева направо, а поле стоит на месте.
                val sp = opAmountSp(opAmountFitDp(maxWidth.value), value, fontScale)
                if (value.isEmpty()) {
                    Text("0", color = Kit.Faint, fontSize = sp.sp, fontWeight = FontWeight.Bold)
                }
                KitTextInput(
                    value = value,
                    onValueChange = onValueChange,
                    textStyle = TextStyle(color = Kit.Text, fontSize = sp.sp, fontWeight = FontWeight.Bold),
                    numeric = true,
                    acceptEdit = ::acceptOperationEdit,
                    imeAction = ImeAction.Done,
                    onDone = { focusManager.clearFocus() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = Kit.Touch)
                        .testTag("op-amount")
                        .onFocusChanged { onTyping(it.isFocused) }
                        .semantics { contentDescription = "Сумма" },
                )
            }
            Text(sign, color = Kit.Muted, fontSize = 26.sp, modifier = Modifier.padding(start = 8.dp))
            Box(
                Modifier
                    .size(Kit.Touch)
                    .accessibleClick(onClear, "Очистить сумму")
                    .testTag("op-amount-clear"),
                contentAlignment = Alignment.Center,
            ) {
                Text("×", color = Kit.Muted, fontSize = KitType.Big.sp)
            }
        }
        Box(Modifier.fillMaxWidth().height(2.dp).background(Kit.Accent, RoundedCornerShape(1.dp)))
    }
}

/** Название покупки (макет 2.10): одно поле, можно оставить пустым. */
@Composable
private fun OpNameField(value: String, onValueChange: (String) -> Unit) {
    KitTextInput(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = Kit.Touch).kitInputBox()
            .testTag("op-name")
            .semantics { contentDescription = "Название покупки" },
    )
}

/** Счета траты: плитки макета 2.09. Накопления не предлагаются, жизнь их не трогает. */
@Composable
private fun OpAccountChips(accounts: List<Account>, selected: AccountId, onPick: (AccountId) -> Unit) {
    OpAccountGrid(accounts, selected, "op-account") { onPick(it) }
}

/**
 * Плитка выбора счёта: что нарисовать, что прочитать вслух и по какому тегу найти.
 * [kind] нужен для значка и цвета плитки: у карты, наличных и брокерского счёта они разные (`B-218`).
 */
internal class AccountChoice(
    val id: AccountId?,
    val name: String,
    val talk: String,
    val tag: String,
    val kind: Account.Kind? = null,
)

/**
 * Плитки выбора счёта: счета в порядке профиля и, если выбор можно не делать, «Без счёта» первой.
 *
 * Полное имя счёта уходит и в подпись плитки, и в озвучивание: двумя строками рисуется только
 * типовое имя, а диктор всегда читает то, что человек видит в профиле.
 */
internal fun accountChoices(accounts: List<Account>, tagPrefix: String): List<AccountChoice> {
    val out = ArrayList<AccountChoice>(accounts.size)
    accounts.forEach { acc ->
        out += AccountChoice(acc.id, acc.name, "Счёт " + acc.name, tagPrefix + "-" + acc.id.v, acc.kind)
    }
    return out
}

/**
 * Счета равной сеткой: одинаковые плитки, имя в одну или две смысловые строки.
 *
 * Было: `FlowRow` мерил длину подписи, у всех счетов стоял один и тот же значок карты,
 * поля были по 14 dp. Семь счетов занимали четыре ряда разной ширины, а значок ничего
 * не различал. Теперь плитки равные, значков нет, выбор видно по фону и начертанию.
 */
@Composable
private fun OpAccountGrid(
    accounts: List<Account>,
    selected: AccountId?,
    tagPrefix: String,
    onPick: (AccountId) -> Unit,
) {
    val choices = remember(accounts, tagPrefix) { accountChoices(accounts, tagPrefix) }
    // Мерит именно слово: имя переносится по словам, а не режется посередине.
    val words = remember(choices) {
        choices.flatMap { accountTileLines(it.name) }.flatMap { it.split(' ') }.filter { it.isNotBlank() }
    }
    val wordWidthDp = widestLabelDp(words, KitType.Body, FontWeight.Bold)
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val fontScale = density.fontScale
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = accountColumns(maxWidth.value, fontScale, wordWidthDp)
        // Сколько строк занимает самое длинное имя в плитке такой ширины. Все плитки получают
        // одно и то же число строк, иначе ряд с коротким именем ниже ряда с длинным
        // (слова владельца 10.12: «кнопки счетов разные по высоте»).
        val labelWidthPx = with(density) {
            (tileWidthDp(maxWidth.value, columns) - 2 * AccountTilePadDp).dp.roundToPx()
        }.coerceAtLeast(1)
        val tileLines = remember(choices, columns, labelWidthPx, fontScale) {
            val style = TextStyle(
                fontSize = KitType.Body.sp,
                lineHeight = KitType.EmphasisLine.sp,
                fontWeight = FontWeight.Bold,
            )
            choices.maxOfOrNull { choice ->
                measurer.measure(
                    accountTileLines(choice.name).joinToString("\n"),
                    style = style,
                    constraints = Constraints(maxWidth = labelWidthPx),
                    maxLines = 6,
                ).lineCount.coerceAtLeast(1)
            } ?: 1
        }
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(TileGapDp.dp)) {
            gridRows(choices, columns).forEach { row ->
                Row(
                    Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(TileGapDp.dp),
                ) {
                    row.forEach { choice ->
                        OpAccountTile(
                            choice = choice,
                            on = choice.id == selected,
                            lines = tileLines,
                            modifier = Modifier.weight(1f),
                        ) { onPick(choice.id!!) }
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

/**
 * Плитка счёта: от 56 dp в высоту, радиус 12, имя по центру.
 * Выбранный счёт залит кобальтом и написан полужирным, остальные стоят на поверхности.
 */
@Composable
private fun OpAccountTile(choice: AccountChoice, on: Boolean, lines: Int, modifier: Modifier, onClick: () -> Unit) {
    // Значок и цвет от вида счёта, как у категорий (решение владельца 01.12, `B-218`):
    // карта, наличные, вклад и брокерский счёт отличаются с первого взгляда.
    val tint = if (on) Kit.OnCobalt else choice.kind?.let { accountTint(it) } ?: Kit.Muted
    Column(
        modifier
            .heightIn(min = Kit.Touch + Kit.Space8)
            .fillMaxHeight()
            .background(if (on) Kit.Cobalt else KitSheet.Account, RoundedCornerShape(Kit.RadiusSmall))
            .accessibleClick(onClick, choice.talk + if (on) ", выбрано" else "")
            .testTag(choice.tag)
            .padding(horizontal = AccountTilePadDp.dp, vertical = Kit.Space8),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Kit.Space4, Alignment.CenterVertically),
    ) {
        KitIconView(choice.kind?.icon ?: KitIcon.DOT, tint, 18.dp)
        Text(
            accountTileLines(choice.name).joinToString("\n"),
            Modifier.fillMaxWidth(),
            color = if (on) Kit.OnCobalt else Kit.Text,
            fontSize = KitType.Body.sp,
            lineHeight = KitType.EmphasisLine.sp,
            fontWeight = if (on) FontWeight.Bold else FontWeight.Normal,
            textAlign = TextAlign.Center,
            // Столько строк, сколько занимает самое длинное имя в сетке: плитки одной высоты.
            minLines = lines,
            maxLines = lines,
        )
    }
}

/** Дата записи: нажатие открывает календарь (макеты 2.10 и 2.11). */
@Composable
internal fun OpDateDrop(day: Date, asOf: Date, tag: String = "op-date", onClick: () -> Unit) {
    val label = opDateLabel(day, asOf)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = Kit.Touch)
            .background(Kit.SurfaceHigh, RoundedCornerShape(Kit.RadiusSmall))
            .accessibleClick(onClick, "Дата: $label. Открыть календарь")
            .padding(horizontal = 12.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        KitIconView(KitIcon.CAL, Kit.Accent, 18.dp)
        Text(label, color = Kit.Text, fontSize = KitType.Emphasis.sp, modifier = Modifier.weight(1f))
        KitIconView(KitIcon.DOWN, Kit.Muted, 16.dp)
    }
}

/**
 * Категории траты: видимые категории профиля и плитка «Без категории». Вид общий с правкой записи.
 *
 * Сверху восемь частых за 90 дней (решение владельца 01.12, `B-144`): человек ищет то, что записывает
 * часто, а не листает все 36 плиток. Остальные за кнопкой «Все категории». Если выбранная категория
 * не попала в восемь, список сразу открыт целиком и ничего не прячет.
 */
@Composable
private fun OpCategoryGrid(
    profile: Profile?,
    selected: String,
    asOf: com.wolfpaw.consigliere.core.Date,
    ops: List<com.wolfpaw.consigliere.core.model.Op>,
    onPick: (String) -> Unit,
) {
    val visible = com.wolfpaw.consigliere.ui.categories.visibleCategories(profile)
    val quick = remember(ops, asOf, visible) {
        com.wolfpaw.consigliere.ui.categories.quickCategories(ops, asOf, visible)
    }
    val outside = selected.trim().isNotEmpty() && selected !in quick
    var all by remember(selected) { mutableStateOf(outside) }
    CategoryTiles(
        names = if (all) visible else quick,
        selected = selected,
        tagPrefix = "op-category",
        onPick = onPick,
    )
    if (!all) {
        Text(
            "Все категории",
            Modifier
                .heightIn(min = Kit.Touch)
                .accessibleClick({ all = true }, "Показать все категории")
                .testTag("op-category-all"),
            color = Kit.Accent,
            fontSize = KitType.Label.sp,
        )
    }
}

/**
 * Выбранная категория полным именем над сеткой (`B-188`): плитка сокращает длинное слово до
 * «Благотвор…», а лист называет выбор целиком. Строка растёт с системным кеглем и переносится,
 * а не рвётся: сокращать здесь нечего, это и есть полное имя.
 */
@Composable
internal fun OpSelectedCategory(selected: String, tag: String) {
    Text(
        selectedCategoryText(selected),
        Modifier.fillMaxWidth().testTag(tag),
        color = Kit.Text,
        fontSize = KitType.Label.sp,
        lineHeight = KitType.NoteLine.sp,
    )
}

/**
 * Календарь даты записи (макет 2.11). Прошлые дни и сегодня выбираются сразу, будущий день говорит,
 * что запись станет планом на этот день. Стрелки листают месяцы в пределах года от сегодня.
 *
 * Это экран каркаса, а не окно поверх экрана (`B-80`): затемнение 0,72 убрано вместе с окном.
 * Выбор дня не теряет того, что человек уже набрал: календарь лежит выше листа в стеке уровней,
 * «Назад» снимает только его.
 */
@Composable
internal fun OpCalendar(
    asOf: Date,
    selected: Date,
    ops: List<Op>,
    onPick: (Date) -> Unit,
    onClose: () -> Unit,
    /** Что сказать про будущий день. null значит слова записи человека; факт говорит свои. */
    futureHint: String? = null,
    /** Заголовок экрана: у сверки он свой, у записи свой. */
    title: String = "Дата записи",
    /** Даты с готовыми данными: у записи это записи, у сверки это введённые остатки. */
    marks: Set<Date> = emptySet(),
) {
    var draft by remember { mutableStateOf(selected) }
    var month by remember { mutableStateOf(selected.ym) }
    val shift = (month.y - asOf.y) * 12 + (month.m - asOf.m)
    BackLevel(LocalSheetLevel.current, onClose)

    KitScreen(
        title = title,
        onBack = onClose,
        modifier = Modifier.sheetSurface(),
        backLabel = "Назад",
        bottom = {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.weight(1f)) {
                    KitButton(
                        text = "Отмена",
                        modifier = Modifier.testTag("op-calendar-cancel"),
                        secondary = true,
                        fullWidth = true,
                        onClick = onClose,
                    )
                }
                Box(Modifier.weight(1f)) {
                    KitButton(
                        text = "Выбрать " + dateLabel(draft),
                        modifier = Modifier.testTag("op-calendar-pick"),
                        fullWidth = true,
                        onClick = { onPick(draft) },
                    )
                }
            }
        },
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            OpMonthArrow(KitIcon.LEFT, "Прошлый месяц", "op-calendar-prev", shift > -12) { month = month.prev() }
            Text(
                titleCase(monthTitle(month.m)) + " " + month.y,
                Modifier.weight(1f),
                color = Kit.Text,
                fontSize = KitType.Title.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )
            OpMonthArrow(KitIcon.RIGHT, "Следующий месяц", "op-calendar-next", shift < 12) { month = month.next() }
        }
        Row(Modifier.fillMaxWidth()) {
            weekdays.forEach { name ->
                Text(
                    name,
                    Modifier.weight(1f),
                    color = Kit.Muted,
                    fontSize = KitType.Small.sp,
                    textAlign = TextAlign.Center,
                )
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            val first = Date(month.y, month.m, 1)
            val cells: List<Date?> = List(first.dayOfWeek - 1) { null } + month.dates()
            cells.chunked(7).forEach { week ->
                Row(Modifier.fillMaxWidth()) {
                    week.forEach { date ->
                        if (date == null) {
                            Box(Modifier.weight(1f))
                        } else {
                            OpDayCell(
                                day = date,
                                chosen = date == draft,
                                today = date == asOf,
                                marked = date in marks || ops.any { it.date == date },
                                modifier = Modifier.weight(1f),
                            ) { draft = date }
                        }
                    }
                    repeat(7 - week.size) { Box(Modifier.weight(1f)) }
                }
            }
        }
        if (draft > asOf) {
            OpInfo(
                futureHint ?: (dateLabel(draft) + " в будущем. Запись станет планом на этот день, " +
                    "а деньги до даты не изменятся."),
            )
        }
    }
}

@Composable
private fun OpMonthArrow(icon: KitIcon, label: String, tag: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(Kit.Touch)
            .then(
                if (enabled) {
                    Modifier.accessibleClick(onClick, label)
                } else {
                    Modifier.semantics { contentDescription = label }
                },
            )
            .testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        KitIconView(icon, if (enabled) Kit.Text else Kit.Faint, 18.dp)
    }
}

/** День календаря: выбранный залит, сегодня обведён, дни с записями помечены точкой. */
@Composable
private fun OpDayCell(day: Date, chosen: Boolean, today: Boolean, marked: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .heightIn(min = Kit.Touch)
            .padding(1.dp)
            .background(if (chosen) Kit.Cobalt else Color.Transparent, RoundedCornerShape(Kit.RadiusBig))
            .then(if (today) Modifier.border(2.dp, Kit.Accent, RoundedCornerShape(Kit.RadiusBig)) else Modifier)
            .accessibleClick(onClick, dayDescription(day, chosen, today, marked))
            .testTag("op-calendar-day-" + day.d),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            day.d.toString(),
            color = if (chosen) Kit.OnCobalt else if (day.isWeekend) Kit.Faint else Kit.Text,
            fontSize = KitType.Emphasis.sp,
            fontWeight = if (chosen) FontWeight.ExtraBold else FontWeight.Normal,
        )
        if (marked) {
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 4.dp)
                    .size(4.dp)
                    .background(if (chosen) Kit.Text else Kit.Accent, RoundedCornerShape(2.dp)),
            )
        }
    }
}

/** Как день читает вслух: дата, сегодня, есть записи, выбрано. */
private fun dayDescription(day: Date, chosen: Boolean, today: Boolean, marked: Boolean): String {
    val parts = mutableListOf(dateLabel(day))
    if (today) parts.add("сегодня")
    if (marked) parts.add("есть записи")
    if (chosen) parts.add("выбрано")
    return parts.joinToString(", ")
}

/** Одна короткая команда: сумма живёт отдельной строкой над кнопкой (`B-85`, `B-161`). */
internal fun opSaveLabel(type: OpType): String = "Записать"

/**
 * Сумма над кнопкой записи: ровно то число, которое уйдёт в профиль, с копейками.
 * Проверка покупки ничего не записывает, поэтому суммы у неё нет.
 */
internal fun opSaveAmount(type: OpType, sum: Long?, currency: String): String? =
    if (sum == null) null else "Сумма записи · " + moneyText(sum, currency)

/** Свободный идентификатор записи: не повторяет уже занятые. */
internal fun nextOpId(profile: Profile): OpId {
    val used = profile.ops.map { it.id.v }.toSet()
    var n = profile.ops.size + 1
    while (used.contains("op-$n")) n++
    return OpId("op-$n")
}

/**
 * Свободный номер полного погашения по типу (`B-276`).
 *
 * `nextOpId` считает только записи дневника, а полное погашение живёт разовой операцией плана:
 * два поручения подряд получали один `cardfull-op-N` и сливались в одно.
 */
internal fun nextCardFullId(profile: Profile): String {
    val used = profile.oneOffs.map { it.id.v }.toSet()
    var n = 1
    while (used.contains("cardfull-$n")) n++
    return "cardfull-$n"
}

/** Счёт, к которому относится трата. Счёта нет, значит запись идёт в общую сумму. */
internal fun firstAccount(profile: Profile): AccountId = profile.accounts.firstOrNull()?.id ?: AccountId("main")

/** Предпросмотр повторяет реальную запись на копии. Оплата по назначению вытесняет
 * расчётную покупку на ту же сумму, а не отнимается ещё раз от денег других счетов. */
internal fun afterCardPurchase(
    profile: Profile, day: Date, account: AccountId, amount: Kop, category: String, rate: Long,
    includedInCheck: Boolean = false,
): Spendable? {
    if (amount.v <= 0L) return null
    return try {
        val op = Op(id = nextOpId(profile), date = day, amount = -amount, account = account,
            kind = OpKind.SPEND, recordedAt = day, source = OpSource.USER, category = category,
            categoryId = categoryIdFor(profile, category), inBalance = false, ratePpm = rate)
        val draft = profile.recordEntry(op, includedInCheck)
        val snapshot = FinanceBook.calculate(draft, day).overview
        spendableOn(snapshot, draft, day)
    } catch (e: IllegalArgumentException) {
        null
    } catch (e: ArithmeticException) {
        null
    }
}

internal fun operationAccountHint(
    type: OpType, day: Date, source: Account?, destination: Account?, repeats: Boolean,
): String? {
    if (type != OpType.TRANSFER && type != OpType.SPEND && type != OpType.INCOME) return null
    if (source == null) return if (type == OpType.TRANSFER || repeats) "Выберите счёт для операции." else null
    if (source.openedOn?.let { it > day } == true) return "Счёт «" + source.name + "» ещё не открыт на эту дату."
    if (repeats && source.kind == Account.Kind.CREDIT_CARD) {
        return "Для повтора выберите счёт без кредитного лимита или отключите повтор."
    }
    if (type != OpType.TRANSFER) return null
    if (destination == null) return "Выберите счёт получателя."
    if (destination.id == source.id) return TRANSFER_SELF_HINT
    if (destination.openedOn?.let { it > day } == true) return "Счёт «" + destination.name + "» ещё не открыт на эту дату."
    if (repeats && destination.kind == Account.Kind.CREDIT_CARD) {
        return "Для регулярного платежа на кредитку выберите «Погасить» и настройте повтор."
    }
    return null
}
