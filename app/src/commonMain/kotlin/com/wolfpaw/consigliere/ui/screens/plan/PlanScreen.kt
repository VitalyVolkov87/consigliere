package com.wolfpaw.consigliere.ui.screens.plan
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import com.wolfpaw.consigliere.core.model.PLAN_HORIZON_DEFAULT_MONTHS
import com.wolfpaw.consigliere.ui.AppState
import com.wolfpaw.consigliere.ui.Checks
import com.wolfpaw.consigliere.ui.Tab
import com.wolfpaw.consigliere.ui.tour.tourTarget
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import com.wolfpaw.consigliere.ui.kit.FontStep
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitActionPair
import com.wolfpaw.consigliere.ui.kit.KitButton
import com.wolfpaw.consigliere.ui.kit.cappedTextSp
import com.wolfpaw.consigliere.ui.kit.KitIcon
import com.wolfpaw.consigliere.ui.kit.KitIconButton
import com.wolfpaw.consigliere.ui.kit.KitIconSquare
import com.wolfpaw.consigliere.ui.kit.KitIconView
import com.wolfpaw.consigliere.ui.kit.KitLabel
import com.wolfpaw.consigliere.ui.kit.KitText
import com.wolfpaw.consigliere.ui.kit.KitStrip
import com.wolfpaw.consigliere.ui.kit.KitTitle
import com.wolfpaw.consigliere.ui.kit.KitType
import com.wolfpaw.consigliere.ui.kit.accessibleClick
import com.wolfpaw.consigliere.ui.kit.behindSheet
import com.wolfpaw.consigliere.ui.kit.fontStepOf
import com.wolfpaw.consigliere.ui.screens.money.ExplainSheet
import com.wolfpaw.consigliere.ui.screens.money.IncomeScenarioSheet
import com.wolfpaw.consigliere.ui.screens.money.WhatIfSheet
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
    val engine = state.engine
    val profile = state.profile
    val all = state.plan
    if (engine == null || profile == null || all.isEmpty()) {
        PlanEmpty(state)
        return
    }
    val horizon = profile.planHorizonMonths
    val plan = remember(all, horizon) {
        all.take(planShownCount(horizon, all.size))
    }
    val order = remember(profile.planOrder) { planOrder(profile.planOrder) }
    var currentId by remember(order) { mutableStateOf(order.firstOrNull()?.id ?: PlanSets.first().id) }
    // Один лист настроек плана вместо двух: поля набора и порядок наборов (03.12, `B-285`).
    var settingsOpen by remember { mutableStateOf(false) }
    // Сравнение двух сценариев: отдельный слой поверх плана.
    var compareOpen by remember { mutableStateOf(false) }
    var full by remember { mutableStateOf(false) }
    var openKey by remember { mutableStateOf<String?>(null) }
    val capital = remember(engine) { engine.capital.associateBy { it.ym } }
    // Долг без регулярной досрочки и строка экономии: пунктир как на вкладке «Долги» в «Деньгах».
    val debtWithout = remember(engine) { engine.debtWithoutPrepay }
    val debtNote = remember(engine) {
        if (profile.loans.isEmpty()) "" else {
            val compare = engine.prepayCompare
            debtSavingText(compare.saving, compare.monthsEarlier).orEmpty()
        }
    }
    val set = order.firstOrNull { it.id == currentId } ?: order.first()
    // Выбор месяца и периода общий для таблицы и диаграммы: нажали месяц, диаграмма перерисовалась.
    val current = plan.lastOrNull { it.ym <= state.asOf.ym }?.ym ?: plan.first().ym
    var selected by remember { mutableStateOf(current) }
    var selectedPart by remember { mutableStateOf<Int?>(null) }
    // Три состояния месяца словами: сверено, оценка по движениям, план (решение владельца 03.12, 4А).
    val observedMonths = remember(engine) { engine.reconciliation.entries.map { it.date.ym }.toSet() }
    val selectedState = remember(selected, observedMonths, state.asOf.ym) {
        monthState(selected, state.asOf.ym, observedMonths)
    }
    // Сценарий дохода открывается блоком под диаграммой (решение владельца, `B-123`):
    // это тот же расчёт на копии профиля, что и в листе «Что будет, если».
    // Свёрнутость диаграммы это вид экрана, а не данные профиля: переключение не должно
    // запускать пересчёт плана на полминуты.
    var chartOpen by rememberSaveable { mutableStateOf(profile.planChartOpen) }
    // Прошлые месяцы скрыты по умолчанию. Переключатель стоит в полоске над таблицей, когда там
    // есть место, и в настройке вида, когда его там нет: переменная одна на оба входа (`B-184`).
    var showPast by remember { mutableStateOf(false) }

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
                PlanTable(
                    plan = plan,
                    capital = capital,
                    setId = set.id,
                    hidden = profile.planHidden,
                    fields = profile.planFields,
                    today = state.asOf,
                    selected = selected,
                    selectedPart = selectedPart,
                    onSelect = { ym, part ->
                        selected = ym
                        selectedPart = part
                    },
                    openKey = openKey,
                    onOpen = { openKey = it },
                    showPast = showPast,
                    onPast = { showPast = it },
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
    val sheetOpen = state.scenariosOpen || state.scenarioOpen || settingsOpen || full || compareOpen
    Column(Modifier.fillMaxSize().behindSheet(sheetOpen)) {
        KitStrip {
            // Столбец обязателен: KitStrip это Box, и два ребёнка легли бы друг на друга.
            Column(Modifier.fillMaxWidth()) {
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
                Column(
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
                                    selected = ym
                                    selectedPart = null
                                    openKey = monthKey(ym)
                                },
                                modifier = Modifier.weight(0.6f).tourTarget("plan-chart"),
                                monthState = selectedState,
                                debtWithout = debtWithout,
                                debtNote = debtNote,
                            )
                            Box(Modifier.weight(0.4f)) {
                                PlanScenarioBlock(
                                    hasJob = profile.jobs.isNotEmpty(),
                                    checks = Checks.items.size,
                                    checksEnabled = Checks.enabled,
                                    onOpen = { state.openScenarios() },
                                    onToggle = { Checks.toggle() },
                                    onSetup = { state.tab = Tab.DATA },
                                )
                            }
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
                                selected = ym
                                selectedPart = null
                                openKey = monthKey(ym)
                            },
                            modifier = Modifier.fillMaxWidth().tourTarget("plan-chart"),
                            monthState = selectedState,
                            debtWithout = debtWithout,
                            debtNote = debtNote,
                        )
                        // Вход сценария дохода блоком, а не строкой-ссылкой (решение владельца, `B-123`).
                        // Без работы блок ведёт в «Данные»: сценарий считается по работе.
                        PlanScenarioBlock(
                            hasJob = profile.jobs.isNotEmpty(),
                            checks = Checks.items.size,
                            checksEnabled = Checks.enabled,
                            onOpen = { state.openScenarios() },
                            onToggle = { Checks.toggle() },
                            onSetup = { state.tab = Tab.DATA },
                        )
                    }
                }
                Box(Modifier.weight(1f).fillMaxWidth().tourTarget("plan-table")) {
                    PlanTable(
                        plan = plan,
                        capital = capital,
                        setId = set.id,
                        hidden = profile.planHidden,
                        fields = profile.planFields,
                        today = state.asOf,
                        selected = selected,
                        selectedPart = selectedPart,
                        onSelect = { ym, part ->
                            selected = ym
                            selectedPart = part
                        },
                        openKey = openKey,
                        onOpen = { openKey = it },
                        showPast = showPast,
                        onPast = { showPast = it },
                        onFullScreen = { full = true },
                        pastInSheet = true,
                    )
                }
            }
        }
    }

    // Один инструмент: проверки покупок и сценарии дохода в одном листе, вход только здесь
    // (решение владельца 01.12, `B-212`).
    if (state.scenariosOpen) WhatIfSheet(
        state = state,
        onCheck = { state.requestCheck() },
        onScenario = { state.openScenario() },
        onTransfer = { check -> state.transferCheck(check) },
        onClose = { state.closeScenarios() },
        onCompare = { state.closeScenarios(); compareOpen = true },
    )
    if (state.scenarioOpen) IncomeScenarioSheet(state) { state.closeScenario() }

    if (settingsOpen) {
        PlanSettingsSheet(
            order = order,
            fields = profile.planFields,
            hidden = profile.planHidden,
            horizon = horizon,
            showPast = showPast,
            onOrder = { ids -> state.edit { p -> p.copy(planOrder = ids) } },
            onFields = { id, ids -> state.edit { p -> p.copy(planFields = p.planFields + (id to ids)) } },
            onHorizon = { months -> state.edit { p -> p.copy(planHorizonMonths = months) } },
            onPast = { showPast = it },
            onClose = { settingsOpen = false },
        )
    }

    if (compareOpen) {
        ScenarioCompareSheet(state) { compareOpen = false }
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
private fun PlanSwitch(on: Boolean) {
    Row(
        Modifier
            .size(width = 40.dp, height = 22.dp)
            .background(if (on) Kit.Accent else Kit.SurfaceHigh, RoundedCornerShape(Kit.RadiusSmall)),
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

@Composable
private fun PlanEmpty(state: AppState) {
    Column(
        Modifier.fillMaxSize().padding(Kit.ScreenPad),
        verticalArrangement = Arrangement.spacedBy(Kit.BlockGap),
    ) {
        KitTitle("Пока нечего считать")
        KitLabel("План появится, когда будет точка отсчёта и деньги на начало.")
        KitButton("Настроить", Modifier.testTag("plan-setup")) { state.openWizard() }
    }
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
            PlanSwitch(showPast)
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
                                column.title + ", " + if (on) "включено" else "выключено",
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
