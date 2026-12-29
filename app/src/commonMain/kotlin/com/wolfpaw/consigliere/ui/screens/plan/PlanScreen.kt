package com.wolfpaw.consigliere.ui.screens.plan
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import com.wolfpaw.consigliere.ui.screens.money.MonthNavigation
import com.wolfpaw.consigliere.ui.screens.money.monthGestures
import com.wolfpaw.consigliere.core.YearMonth
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.finance.FinanceSnapshot
import com.wolfpaw.consigliere.core.model.PLAN_HORIZON_DEFAULT_MONTHS
import com.wolfpaw.consigliere.ui.AppState
import com.wolfpaw.consigliere.ui.Tab
import com.wolfpaw.consigliere.ui.tour.tourTarget
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import com.wolfpaw.consigliere.ui.kit.FontStep
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitButton
import com.wolfpaw.consigliere.ui.kit.cappedTextSp
import com.wolfpaw.consigliere.ui.kit.KitIcon
import com.wolfpaw.consigliere.ui.kit.KitIconButton
import com.wolfpaw.consigliere.ui.kit.KitIconSquare
import com.wolfpaw.consigliere.ui.kit.KitIconView
import com.wolfpaw.consigliere.ui.kit.KitLabel
import com.wolfpaw.consigliere.ui.kit.KitText
import com.wolfpaw.consigliere.ui.kit.KitStrip
import com.wolfpaw.consigliere.ui.kit.KitSwitch
import com.wolfpaw.consigliere.ui.kit.KitTitle
import com.wolfpaw.consigliere.ui.kit.KitType
import com.wolfpaw.consigliere.ui.kit.accessibleClick
import com.wolfpaw.consigliere.ui.kit.behindSheet
import com.wolfpaw.consigliere.ui.kit.fontStepOf
import com.wolfpaw.consigliere.ui.screens.money.ExplainSheet
/**
 * План: диаграмма набора и длинная таблица по месяцам (требование 45).
 *
 * Верхняя полоска это наборы одним рядом: нажатие выбирает набор, квадрат справа открывает лист
 * «Настройки плана». На обычном шрифте пять наборов делят ширину поровну и встают целиком,
 * при крупном шрифте ряд листается вбок. Порядок и скрытые столбцы пишутся в профиль, поэтому
 * переживают перезапуск. Самый левый набор открывается по умолчанию (решение 77).
 *
 * У каждого набора своя диаграмма, как в сборке G: жизнь по месяцам, водопад денег месяца, долги,
 * накопления, капитал и доходы. Свёрнутость одна на все наборы и тоже живёт в профиле.
 *
 * Горизонт показа задаётся в настройке набора и не пишется словами над таблицей. Деньги от него
 * не меняются: движок считает план не меньше двадцати лет (решение владельца 29.11, `B-112`),
 * таблица показывает выбранный срок.
 */
@Composable
fun PlanScreen(state: AppState) {
    var journalOpen by rememberSaveable { mutableStateOf(false) }
    val snapshot = state.financePlanReady
    val profile = state.profile
    if (snapshot == null) {
        // Полный план ещё считается в фоне: не запускаем 240 месяцев на главном потоке.
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            KitLabel("Считаю план")
        }
        return
    }
    // Полный план на горизонт профиля считает один чистый снимок; у blocked-снимка месяцев нет.
    val all = remember(snapshot) { planMonthsOf(snapshot) }
    if (profile == null || all.isEmpty()) {
        PlanEmpty(state, snapshot)
        return
    }
    var compare by remember { mutableStateOf(false) }
    val horizon = profile.planHorizonMonths
    val current = all.first().ym
    val earliest = profile.startDate.ym
    var showPast by remember { mutableStateOf(state.monthShift < 0) }
    var history by remember(snapshot) { mutableStateOf(emptyList<PlanHistoryRow>()) }
    var loadedFrom by remember(snapshot) { mutableStateOf(current) }
    var skipped by remember(snapshot) { mutableStateOf(0) }
    val requested = com.wolfpaw.consigliere.ui.screens.money.shiftedMonthOf(snapshot, state.asOf, state.monthShift)
    val selected = requested.takeIf { it >= earliest && it <= all.last().ym } ?: current
    val includeHistory = showPast || selected < current
    LaunchedEffect(snapshot, includeHistory, earliest) {
        if (includeHistory) {
            // Сначала показываем ближайший прошлый месяц. Будущие строки старых снимков
            // не храним и не смешиваем с текущим прогнозом.
            while (loadedFrom > earliest) {
                val previous = loadedFrom.prev()
                val row = withContext(Dispatchers.Default) { historyRow(profile, previous) }
                if (row != null) history = listOf(row) + history else skipped++
                loadedFrom = previous
            }
        }
    }
    val historyStatus = when {
        !includeHistory -> null
        earliest >= current -> "Учёт начался в текущем месяце. Прошлых месяцев нет."
        loadedFrom > earliest -> "Загружаю прошлые месяцы · " + planShift(loadedFrom, current) +
            " из " + planShift(earliest, current)
        skipped > 0 -> "Пропущено месяцев из-за ошибок расчёта · " + skipped
        else -> null
    }
    val plan = remember(all, history, includeHistory, horizon, state.monthShift) {
        val forecast = all.take(maxOf(planShownCount(horizon, all.size), state.monthShift + 1))
        if (includeHistory) history.map { it.month } + forecast else forecast
    }
    val order = remember(profile.planOrder) { planOrder(profile.planOrder) }
    var currentId by remember(order) { mutableStateOf(order.firstOrNull()?.id ?: PlanSets.first().id) }
    // Один лист настроек плана вместо двух: поля набора и порядок наборов (03.12, `B-285`).
    var settingsOpen by remember { mutableStateOf(false) }
    // Сравнение двух сценариев: отдельный слой поверх плана.
    var full by remember { mutableStateOf(false) }
    var openKey by remember { mutableStateOf<String?>(null) }
    val capital = remember(snapshot, history) {
        planCapitalOf(snapshot) + history.mapNotNull { it.capital?.let { row -> row.ym to row } }.toMap()
    }
    // Долга без досрочки по месяцам в снимке нет: пунктир не выдумывается.
    val debtWithout = remember(snapshot) { emptyList<Kop>() }
    // Строка экономии досрочки: то же чистое сравнение, что в листе «Досрочка». У blocked-снимка
    // и без кредитов сравнения нет, и подпись пустая: число не выдумывается.
    val debtNote = remember(state.prepayCompareReady) {
        val compare = state.prepayCompareReady
        if (compare == null) "" else debtSavingText(compare.saving, compare.monthsEarlier).orEmpty()
    }
    val set = order.firstOrNull { it.id == currentId } ?: order.first()
    // Выбор месяца и периода общий для таблицы и диаграммы: нажали месяц, диаграмма перерисовалась.
    fun selectMonth(ym: YearMonth) {
        if (ym < earliest || ym > all.last().ym) return
        if (ym < current) showPast = true
        val shift = planShift(current, ym)
        if (shift != state.monthShift) {
            state.monthShift = shift
            state.moneyPart = null
        }
    }
    var selectedPart by remember { mutableStateOf<Int?>(null) }
    // Три состояния месяца словами: сверено, оценка по движениям, план (решение владельца 03.12, 4А).
    val observedMonths = remember(snapshot) { snapshot.checks.map { it.date.ym }.toSet() }
    val selectedState = remember(selected, observedMonths, state.asOf.ym) {
        monthState(selected, state.asOf.ym, observedMonths)
    }
    // Сценарий дохода открывается блоком под диаграммой (решение владельца, `B-123`):
    // это тот же расчёт на копии профиля, что и в листе «Что будет, если».
    // Свёрнутость диаграммы это вид экрана, а не данные профиля: переключение не должно
    // запускать пересчёт плана на полминуты.
    var chartOpen by rememberSaveable { mutableStateOf(false) }
    fun toggleHistory(visible: Boolean) {
        if (!visible && selected < current) selectMonth(current)
        showPast = visible
        selectedPart = null
        openKey = null
    }

    // Альбом живёт ровно столько, сколько открыта полная таблица набора «Все» (решение владельца
    // 02.12, пункт 11): другие наборы и закрытие возвращают портрет (`B-264`).
    androidx.compose.runtime.DisposableEffect(full, set.id) {
        if (planTurnsLandscape(full, set.id)) com.wolfpaw.consigliere.ui.Orientation.landscape()
        onDispose { com.wolfpaw.consigliere.ui.Orientation.portrait() }
    }
    if (full) {
        androidx.compose.ui.window.Dialog(
            onDismissRequest = { full = false },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Column(
                Modifier
                    .fillMaxSize()
                    .background(Kit.Bg)
                    .padding(horizontal = 6.dp, vertical = 6.dp),
            ) {
                PlanTable(snapshot = snapshot,
                    plan = plan,
                    capital = capital,
                    setId = set.id,
                    hidden = profile.planHidden,
                    fields = profile.planFields,
                    today = state.asOf,
                    selected = selected,
                    selectedPart = selectedPart,
                    onSelect = { ym, part ->
                        selectMonth(ym)
                        selectedPart = part
                    },
                    openKey = openKey,
                    onOpen = { openKey = it },
                    showPast = includeHistory,
                    onPast = { toggleHistory(it) },
                    historyStatus = historyStatus,
                    wide = true,
                    onClose = { full = false },
                )
            }
        }
        return
    }

    // Вкладки наборов стоят там же, где шапка месяца на «Деньгах»: поля 12 по бокам, 6 сверху.
    // Слова владельца 04.12: «В Плане не нужен заголовок сверху. Линии наборов надо ужать и
    // вместить кнопку настроек на одной линии с ними». Поэтому ни подписи, ни отдельной строки
    // под кнопку: наборы идут прокручиваемым рядом, квадрат настроек стоит справа в том же ряду.
    // Лист поверх плана закрывает фон для диктора (решение 01.12, `B-194`): иначе обход
    // доступности читает строки таблицы, которых человек под листом не видит.
    if (compare) {
        PlanExperiment(state, profile, snapshot, maxOf(selected, current)) { compare = false }
    }
    if (journalOpen) {
        PlanJournal(state, profile, snapshot, selected, { selectMonth(it); selectedPart = null }) { journalOpen = false }
        return
    }
    val sheetOpen = settingsOpen || full
    fun browse(step: Int) {
        val next = if (step < 0) selected.prev() else selected.next()
        if (next < earliest || next > plan.last().ym) return
        selectedPart = null
        openKey = null
        selectMonth(next)
    }
    val gestures = if (sheetOpen) Modifier else Modifier.monthGestures(selected, { step -> browse(step) })
    Column(Modifier.fillMaxSize().behindSheet(sheetOpen).then(gestures)) {
        KitStrip(compact = true) {
            Column(Modifier.fillMaxWidth()) {
                MonthNavigation(selected, selected != current, selected > earliest,
                    selected < plan.last().ym, { step -> browse(step) }) {
                    selectedPart = null
                    openKey = null
                    selectMonth(current)
                }
                PlanSetRow(
                    modifier = Modifier.padding(
                        start = Kit.ScreenPad,
                        end = Kit.ScreenPad,
                        top = 4.dp,
                        bottom = 0.dp,
                    ),
                    order = order,
                    currentId = set.id,
                    onPick = { id -> currentId = id },
                    onSettings = { settingsOpen = true },
                )
                PlanActions(
                    chartOpen = chartOpen,
                    onJournal = { journalOpen = true },
                    onChart = { chartOpen = !chartOpen },
                    onCompare = { compare = true },
                )
            }
        }
        BoxWithConstraints(Modifier.weight(1f).padding(horizontal = Kit.ScreenPad)) {
            val sideBySide = planBodyLandscape(maxWidth.value, maxHeight.value)
            // Предел верха запоминается числом: внутри Column имя maxHeight перекрыто оболочкой.
            val topLimit = maxHeight * 0.6f
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(Kit.BlockGap)) {
                // Верх (диаграмма и сценарий) берёт не больше трёх пятых высоты и листается вниз.
                // На 320 dp со шрифтом 2,0 они вдвоём выше тела плана (403 dp и 287 dp при 703 dp),
                // и без предела полоска таблицы сжималась до 6 dp, а команда «Развернуть»
                // уходила за нижнюю панель (`B-180`). Предел это heightIn, а не weight: вес
                // оставлял под таблицей пустое место, когда верх был ниже своей доли (слова
                // владельца 04.12: «таблицы обрезаются, остаётся промежуток до вкладок»).
                // Таблица теперь забирает весь остаток высоты и доходит до нижней полосы.
                if (chartOpen && plan.any { it.ym == selected }) Column(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = topLimit)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(Kit.BlockGap),
                ) {
                    if (sideBySide) {
                        // Решение владельца 30.11: в альбоме график слева шестьюдесятью процентами
                        // ширины, сценарий справа сорока, верх по одной линии. Содержимое не меняется.
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            PlanChart(
                                kind = chartOfSet(set.id),
                                plan = plan,
                                capital = capital,
                                selected = selected,
                                selectedPart = selectedPart,
                                open = chartOpen,
                                onToggle = { chartOpen = !chartOpen },
                                onPickMonth = { ym ->
                                    selectMonth(ym)
                                    selectedPart = null
                                    openKey = monthKey(ym)
                                },
                                modifier = Modifier.fillMaxWidth().tourTarget("plan-chart"),
                                monthState = selectedState,
                                debtWithout = debtWithout,
                                debtNote = debtNote,
                            )
                        }
                    } else {
                        PlanChart(
                            kind = chartOfSet(set.id),
                            plan = plan,
                            capital = capital,
                            selected = selected,
                            selectedPart = selectedPart,
                            open = chartOpen,
                            onToggle = { chartOpen = !chartOpen },
                            onPickMonth = { ym ->
                                selectMonth(ym)
                                selectedPart = null
                                openKey = monthKey(ym)
                            },
                            modifier = Modifier.fillMaxWidth().tourTarget("plan-chart"),
                            monthState = selectedState,
                            debtWithout = debtWithout,
                            debtNote = debtNote,
                        )
                    }
                }
                Box(Modifier.weight(1f).fillMaxWidth().tourTarget("plan-table")) {
                    PlanTable(snapshot = snapshot,
                        plan = plan,
                        capital = capital,
                        setId = set.id,
                        hidden = profile.planHidden,
                        fields = profile.planFields,
                        today = state.asOf,
                        selected = selected,
                        selectedPart = selectedPart,
                        onSelect = { ym, part ->
                            selectMonth(ym)
                            selectedPart = part
                        },
                        openKey = openKey,
                        onOpen = { openKey = it },
                        showPast = includeHistory,
                        onPast = { toggleHistory(it) },
                        onFullScreen = { full = true },
                        historyStatus = historyStatus,
                        pastInSheet = true,
                    )
                }
            }
        }
    }

    if (settingsOpen) {
        PlanSettingsSheet(
            order = order,
            fields = profile.planFields,
            hidden = profile.planHidden,
            horizon = horizon,
            showPast = includeHistory,
            onOrder = { ids -> state.edit { p -> p.copy(planOrder = ids) } },
            onFields = { id, ids -> state.edit { p -> p.copy(planFields = p.planFields + (id to ids)) } },
            onHorizon = { months -> state.edit { p -> p.copy(planHorizonMonths = months) } },
            onPast = { toggleHistory(it) },
            onClose = { settingsOpen = false },
        )
    }

}

/**
 * Сколько месяцев показывает таблица плана.
 *
 * Горизонт это только показ: расчёт идёт не меньше двадцати лет (решение владельца 29.11, `B-112`).
 * Пункта «До платежа» больше нет (слова владельца 04.12), поэтому ноль старых файлов читается
 * как пять лет, а не как конец последнего платежа. Выбранный срок не может быть больше расчёта
 * и меньше одного месяца.
 */
internal fun planShownCount(horizon: Int, total: Int): Int {
    val want = if (horizon <= 0) PLAN_HORIZON_DEFAULT_MONTHS else horizon
    return want.coerceIn(1, maxOf(total, 1))
}

/**
 * Горизонты показа в листе настроек. «До платежа» убрано: человек не понимал, что оно значит
 * (слова владельца 04.12), а по умолчанию стоит пять лет.
 */
internal val PLAN_HORIZON_OPTIONS: List<Pair<Int, String>> = listOf(
    12 to "1 год",
    36 to "3 года",
    PLAN_HORIZON_DEFAULT_MONTHS to "5 лет",
    120 to "10 лет",
    240 to "20 лет",
)

/**
 * Сколько чипов горизонта встаёт в один ряд: при крупном системном шрифте их делят на два ряда.
 * На обычном шрифте пять чипов делят ширину поровну, и слово стоит по центру своей ячейки.
 * Порог берётся из [fontStepOf], а не числом: числа ступеней живут в одном месте кита.
 */
internal fun planHorizonColumns(scale: Float): Int = if (fontStepOf(scale).isBig) 3 else 5

/**
 * Вкладки наборов встают в одну строку без прокрутки на обычном шрифте: слова владельца 04.12
 * «наборы совсем чуть-чуть не влазят в ленту, сожми их». При крупном шрифте ряд снова листается:
 * пять слов в половину ладони не влезают, и резать их нельзя.
 */
internal fun planSetsOneRow(scale: Float): Boolean = !fontStepOf(scale).isBig

/**
 * Стоят ли диаграмма и сценарий рядом: альбом это ширина от 720 dp и высота меньше ширины.
 *
 * Решение владельца 30.11: в альбоме 900 на 411 dp график слева шестьюдесятью процентами
 * ширины, сценарий дохода справа сороковыми, таблица ниже. Портрет остаётся столбцом.
 */
internal fun planBodyLandscape(widthDp: Float, heightDp: Float): Boolean =
    widthDp >= 720f && heightDp < widthDp

/**
 * Описание вкладки для озвучивания: имя набора и пометка выбора.
 *
 * Жестов у вкладки больше нет: порядок и поля меняет лист настроек, поэтому диктору нечего
 * рассказывать про долгое нажатие (решение владельца 03.12, `B-285`).
 */
internal fun planSetDescription(name: String, selected: Boolean): String =
    "Набор " + name + (if (selected) ", выбран" else "")

/**
 * Альбом только у полной таблицы набора «Все» (`B-264`).
 *
 * `[СЛОВА]` Владелец 02.12, пункт 11: «Эта функция исключительно для таблицы Все в разделе План,
 * когда нажимаешь Развернуть». Полная таблица другого набора остаётся в портрете: там меньше
 * столбцов, и поворот не нужен.
 */
internal fun planTurnsLandscape(full: Boolean, setId: String): Boolean = full && setId == "all"

/** Переключатель строки настройки: дорожка 40 на 22 dp и бегунок 18 dp, состояние видно по цвету. */
@Composable
private fun PlanEmpty(state: AppState, snapshot: FinanceSnapshot?) {
    com.wolfpaw.consigliere.ui.screens.data.ProfileReview(state, snapshot)
}

/**
 * Вкладки наборов одной строкой (решение владельца 04.12): на обычном шрифте пять наборов
 * делят ширину поровну и встают целиком вместе с квадратной кнопкой настроек справа.
 * При системном шрифте 2,0 ряд листается: пять слов в узкую ячейку не влезают.
 *
 * Порядок и поля меняет лист настроек, который открывает кнопка с ползунками: в ряду
 * равных ячеек перетаскивать нечего, а порядок виден и правится стрелками.
 */
@Composable
private fun PlanSetRow(
    modifier: Modifier = Modifier,
    order: List<PlanSet>,
    currentId: String,
    onPick: (String) -> Unit,
    onSettings: () -> Unit,
) {
    val scale = LocalDensity.current.fontScale
    // На обычном шрифте вкладки делят ширину поровну и встают целиком вместе с кнопкой настроек.
    // При крупном шрифте ряд снова листается: пять слов в узкую ячейку не влезают.
    val oneRowByFont = planSetsOneRow(scale)
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val narrow = maxWidth < 360.dp
        // На узком экране пять слов в одну строку не влезают: ряд снова листается.
        val oneRow = oneRowByFont && !narrow
        val labelMin = if (narrow) 9f else 10f
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(SetGap.dp),
        ) {
            Row(
                (
                    if (oneRow) Modifier.weight(1f)
                    else Modifier.weight(1f).horizontalScroll(rememberScrollState())
                    ),
                horizontalArrangement = Arrangement.spacedBy(SetGap.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                order.forEach { item ->
                    PlanSetCell(
                        item = item,
                        selected = item.id == currentId,
                        modifier = if (oneRow) Modifier.weight(1f) else Modifier.widthIn(min = 52.dp),
                        labelMinSp = labelMin,
                        onPick = { onPick(item.id) },
                    )
                }
            }
            KitIconSquare(
                KitIcon.SLIDERS,
                "Настройки плана: порядок наборов и поля",
                Modifier.testTag("plan-settings"),
            ) { onSettings() }
        }
    }
}

/** Одна вкладка набора: то же место нажатия и та же подложка, что у вкладок «Данных». */
@Composable
private fun PlanSetCell(
    item: PlanSet,
    selected: Boolean,
    modifier: Modifier = Modifier,
    labelMinSp: Float = 10f,
    onPick: () -> Unit,
) {
    Box(
        modifier
            .heightIn(min = Kit.Touch)
            .background(if (selected) Kit.Selected else Kit.Surface, RoundedCornerShape(Kit.RadiusSmall))
            .accessibleClick(onPick, planSetDescription(item.name, selected), role = androidx.compose.ui.semantics.Role.Tab)
            .padding(horizontal = SetChipPad.dp, vertical = 4.dp)
            .testTag("plan-set-" + item.id),
        contentAlignment = Alignment.Center,
    ) {
        KitText(
            item.name,
            color = if (selected) Kit.Accent else Kit.Text,
            size = cappedTextSp(12f, LocalDensity.current.fontScale, labelMinSp),
            weight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            align = androidx.compose.ui.text.style.TextAlign.Center,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Отступ в наборе по бокам и просвет между наборами: ужаты, чтобы пять вкладок встали в ряд. */
private const val SetChipPad = 3
private const val SetGap = 4

/**
 * Что человек может сделать с набором: он не первый и не последний, поэтому стрелка жива.
 * Подпись для диктора называет набор, а не только сторону: на экране пять пар стрелок.
 */
internal fun planSetMoveUpEnabled(ids: List<String>, id: String): Boolean = ids.indexOf(id) > 0

internal fun planSetMoveDownEnabled(ids: List<String>, id: String): Boolean =
    ids.indexOf(id).let { at -> at >= 0 && at < ids.lastIndex }

/**
 * Настройки плана (решение владельца 03.12, `B-285`): порядок наборов стрелками, раскрытие набора
 * и чекбоксы полей, показ прошлых месяцев и горизонт.
 *
 * Одна правка это одна запись профиля: стрелка сразу двигает набор, галочка сразу включает поле.
 * Черновика и кнопки «Сохранить» нет: в макете их нет, а каждая правка видна на диаграмме
 * и в таблице сразу за листом.
 */
@Composable
private fun PlanSettingsSheet(
    order: List<PlanSet>,
    fields: Map<String, List<String>>,
    hidden: List<String>,
    horizon: Int,
    showPast: Boolean,
    onOrder: (List<String>) -> Unit,
    onFields: (String, List<String>) -> Unit,
    onHorizon: (Int) -> Unit,
    onPast: (Boolean) -> Unit,
    onClose: () -> Unit,
) {
    var expanded by remember { mutableStateOf<String?>(order.firstOrNull()?.id) }
    val ids = order.map { it.id }
    ExplainSheet("Настройки плана", onClose) {
        KitLabel("Стрелки меняют порядок. Нажмите на набор, чтобы раскрыть поля и отметить нужные.")
        order.forEachIndexed { index, set ->
            val open = expanded == set.id
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(Kit.Surface, RoundedCornerShape(Kit.RadiusSmall))
                    .padding(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    KitIconButton(
                        KitIcon.UP,
                        "Выше: " + set.name,
                        Modifier.testTag("plan-set-up-" + set.id),
                        enabled = planSetMoveUpEnabled(ids, set.id),
                        onClick = { planOrderMoved(ids, set.id, up = true)?.let(onOrder) },
                    )
                    KitIconButton(
                        KitIcon.DOWN,
                        "Ниже: " + set.name,
                        Modifier.testTag("plan-set-down-" + set.id),
                        enabled = planSetMoveDownEnabled(ids, set.id),
                        onClick = { planOrderMoved(ids, set.id, up = false)?.let(onOrder) },
                    )
                    Row(
                        Modifier
                            .weight(1f)
                            .heightIn(min = Kit.Touch)
                            .accessibleClick(
                                { expanded = if (open) null else set.id },
                                "Поля набора " + set.name + ", " + if (open) "свернуть" else "раскрыть",
                            )
                            .testTag("plan-set-fields-" + set.id),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        KitText(
                            set.name,
                            Modifier.weight(1f),
                            color = Kit.Text,
                            size = KitType.Emphasis,
                            weight = FontWeight.SemiBold,
                        )
                        KitIconView(if (open) KitIcon.UP else KitIcon.DOWN, Kit.Muted, 18.dp)
                    }
                }
                if (open) PlanFieldChecks(set, fields, hidden, onFields)
            }
        }

        KitTitle("Показ")
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = Kit.Touch)
                .background(Kit.Surface, RoundedCornerShape(Kit.RadiusSmall))
                .accessibleClick(
                    { onPast(!showPast) },
                    "Прошлые месяцы, " + if (showPast) "да" else "нет",
                    role = androidx.compose.ui.semantics.Role.Switch,
                )
                .testTag("plan-settings-past")
                .padding(horizontal = Kit.Space12),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Kit.Space8),
        ) {
            KitText("Прошлые месяцы", Modifier.weight(1f), color = Kit.Text, size = KitType.Emphasis)
            KitText(
                if (showPast) "Да" else "Нет",
                color = if (showPast) Kit.Accent else Kit.Muted,
                size = KitType.Emphasis,
                weight = if (showPast) FontWeight.SemiBold else FontWeight.Normal,
            )
            KitSwitch(showPast)
        }
        KitTitle("Горизонт")
        // На обычном шрифте пять чипов делят ширину поровну, слово стоит по центру ячейки.
        // Раньше чип был текстом с heightIn: текст рисовался у верхнего края (слова владельца 04.12).
        val horizonColumns = planHorizonColumns(LocalDensity.current.fontScale)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            PLAN_HORIZON_OPTIONS.chunked(horizonColumns).forEach { row ->
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    row.forEach { (months, title) ->
                        // Ноль старых файлов показывается как выбранные пять лет.
                        val on = if (horizon <= 0) months == PLAN_HORIZON_DEFAULT_MONTHS else horizon == months
                        Box(
                            Modifier
                                .weight(1f)
                                .heightIn(min = Kit.Touch)
                                .background(if (on) Kit.Selected else Kit.Surface, RoundedCornerShape(Kit.RadiusSmall))
                                .clickable { onHorizon(months) }
                                .padding(horizontal = 4.dp)
                                .testTag("plan-horizon-" + months),
                            contentAlignment = Alignment.Center,
                        ) {
                            KitText(
                                title,
                                color = if (on) Kit.Accent else Kit.Muted,
                                size = KitType.Small,
                                maxLines = 1,
                                align = androidx.compose.ui.text.style.TextAlign.Center,
                            )
                        }
                    }
                    // Последний ряд не добивается пустыми ячейками до края: он короче остальных.
                    repeat(horizonColumns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        KitLabel("Таблица и диаграмма показывают выбранный срок. План считается не меньше двадцати лет: горизонт срок расчёта не сокращает.")
        KitButton("Готово", Modifier.testTag("plan-settings-done"), onClick = onClose)
    }
}

/** Поля набора: две колонки чекбоксов в порядке, который человек видит в таблице. */
@Composable
private fun PlanFieldChecks(
    set: PlanSet,
    fields: Map<String, List<String>>,
    hidden: List<String>,
    onFields: (String, List<String>) -> Unit,
) {
    val visible = fieldsFor(set, fields, hidden)
    val shown = visible.map { it.id }.toSet()
    val orderNow = visible.filter { it != PlanColumn.MONTH }
    val rest = set.columns.filter { it != PlanColumn.MONTH && it !in orderNow }
    val rows = orderNow + rest
    Column(
        Modifier.fillMaxWidth().padding(start = 56.dp, end = 4.dp, bottom = 4.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        rows.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { column ->
                    val on = column.id in shown
                    Row(
                        Modifier
                            .weight(1f)
                            .heightIn(min = Kit.Touch)
                            .accessibleClick(
                                { planFieldToggled(rows, shown, column.id)?.let { onFields(set.id, it) } },
                                column.talk + ", " + if (on) "включено" else "выключено",
                                role = androidx.compose.ui.semantics.Role.Checkbox,
                            )
                            .testTag("plan-field-" + set.id + "-" + column.id),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            Modifier
                                .size(20.dp)
                                .background(if (on) Kit.Cobalt else Kit.Bg, RoundedCornerShape(Kit.RadiusTick)),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (on) KitIconView(KitIcon.CHECK, Kit.OnCobalt, 13.dp)
                        }
                        KitText(column.title, Modifier.weight(1f), color = Kit.Text, size = KitType.Small, maxLines = 2)
                    }
                }
                if (pair.size == 1) Box(Modifier.weight(1f))
            }
        }
    }
}

/** Три действия в одной строке. Зона касания шире видимой подложки по вертикали. */
internal fun planActionIcons(width: Float, scale: Float): Boolean =
    width >= 300f * maxOf(1f, scale)

@Composable
private fun PlanActions(
    chartOpen: Boolean,
    onJournal: () -> Unit,
    onChart: () -> Unit,
    onCompare: () -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = Kit.ScreenPad)) {
        val scale = LocalDensity.current.fontScale
        val icons = planActionIcons(maxWidth.value, scale)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            PlanActionButton("Разбор", "plan-journal", "Разбор месяца", Modifier.weight(1f),
                if (icons) KitIcon.SEARCH else null, false, onJournal)
            ActionDivider()
            PlanActionButton("График", "plan-chart-toggle", if (chartOpen) "Скрыть график" else "Показать график",
                Modifier.weight(1f), if (icons) KitIcon.BARS else null, chartOpen, onChart)
            ActionDivider()
            PlanActionButton("Что, если?", "plan-compare", "Что, если? Сравнить изменения плана",
                Modifier.weight(1f), if (icons) KitIcon.LIGHT else null, false, onCompare)
        }
    }
}

@Composable
private fun ActionDivider() {
    Spacer(Modifier.size(1.dp, Kit.Space16).background(Kit.Line))
}

@Composable
private fun PlanActionButton(
    text: String,
    tag: String,
    description: String,
    modifier: Modifier,
    icon: KitIcon?,
    active: Boolean,
    onClick: () -> Unit,
) {
    val scale = LocalDensity.current.fontScale
    Box(modifier.heightIn(min = Kit.Touch).testTag(tag)
        .accessibleClick(onClick, description, selected = if (tag == "plan-chart-toggle") active else null),
        contentAlignment = Alignment.Center) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = Kit.Space4)
                .then(if (active) Modifier.background(Kit.Cobalt, RoundedCornerShape(Kit.RadiusSmall)) else Modifier)
                .heightIn(min = Kit.CompactButton),
            horizontalArrangement = Arrangement.spacedBy(Kit.Space4, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val ink = if (active) Kit.OnCobalt else Kit.Accent
            if (icon != null) KitIconView(icon, ink, Kit.Space16, stroke = 1.65f)
            KitText(text, color = ink, size = cappedTextSp(KitType.Label, scale, 9f),
                weight = FontWeight.SemiBold, align = androidx.compose.ui.text.style.TextAlign.Center,
                lineHeight = cappedTextSp(KitType.NoteLine, scale, 12f))
        }
    }
}
