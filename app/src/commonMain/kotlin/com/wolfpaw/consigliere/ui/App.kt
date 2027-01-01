package com.wolfpaw.consigliere.ui

import com.wolfpaw.consigliere.ui.kit.KitType
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Text
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitButton
import com.wolfpaw.consigliere.ui.kit.KitText
import com.wolfpaw.consigliere.ui.kit.KitQuietButton
import com.wolfpaw.consigliere.ui.kit.accessibleClick
import com.wolfpaw.consigliere.ui.kit.fontStepOf
import com.wolfpaw.consigliere.ui.kit.KitIcon
import com.wolfpaw.consigliere.ui.kit.KitIconView
import com.wolfpaw.consigliere.core.model.ThemeKind
import com.wolfpaw.consigliere.ui.screens.data.DataScreen
import com.wolfpaw.consigliere.ui.screens.error.LoadErrorScreen
import com.wolfpaw.consigliere.ui.screens.goals.GoalsScreen
import com.wolfpaw.consigliere.ui.screens.money.MoneyScreen
import com.wolfpaw.consigliere.ui.screens.money.rubAmount
import com.wolfpaw.consigliere.ui.screens.money.dayMonth
import com.wolfpaw.consigliere.ui.screens.plan.PlanScreen
import com.wolfpaw.consigliere.ui.tour.LocalTourRects
import com.wolfpaw.consigliere.ui.tour.TutorialOverlay
import com.wolfpaw.consigliere.ui.tour.tourTarget
import com.wolfpaw.consigliere.ui.wizard.IntroScreen
import com.wolfpaw.consigliere.ui.wizard.WizardDraftStore
import com.wolfpaw.consigliere.ui.wizard.WizardScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.withLock

/**
 * Точка сборки интерфейса: экран ошибки чтения, мастер поверх всего, пока профиля нет, иначе вкладки.
 * Состояние приходит снаружи: приложение не создаёт его само, поэтому экран можно открыть в тесте
 * с любым профилем и любой датой (требования 43, 44).
 *
 * Порядок важен: ошибка чтения идёт первой. Пока файл не прочитан, мастер не открывается,
 * иначе первое сохранение затёрло бы то, что ещё можно восстановить из копии (K11).
 */
@Composable
fun App(state: AppState) {
    // Тема выбирается до первого цвета на экране: тёмная, светлая или как в системе (`B-45`).
    // Чтение профиля здесь же означает, что переключение темы в настройках сразу доходит до кита.
    Kit.useTheme(
        kind = appTheme(
            wizardOpen = state.wizardOpen,
            draftTheme = { WizardDraftStore.draft.theme },
            profileTheme = state.profile?.theme,
        ),
        systemDark = isSystemInDarkTheme(),
    )
    // Стек навигации видят листы и вложенные экраны: они сами встают на него, пока стоят на экране.
    CompositionLocalProvider(LocalNav provides state.nav, LocalTourRects provides state.tourRects) {
        Box(Modifier.fillMaxSize().background(Kit.Bg).safeDrawingPadding()) {
            when {
                // Блокировка раньше всего: пока код не введён, суммы на экране не показываем.
                AppLock.enabled && !AppLock.unlocked -> LockScreen()
                state.loadError != null -> LoadErrorScreen(state)
                // Знакомство: один раз, пока профиля нет. Отсюда два пути: свои данные или пример.
                state.introOpen -> IntroScreen(
                    onDemo = { state.openDemo() },
                    onStart = { state.openWizard() },
                    hasDraft = state.hasDraft,
                    onContinue = { state.openWizard() },
                    // Готовый файл профиля можно открыть сразу: мастер для этого не нужен
                    // (слова владельца 10.12). На платформе без выбора файла кнопки не будет.
                    onImport = FileTransfer.import,
                )
                state.wizardOpen -> WizardScreen(
                    state,
                    onDone = { profile -> state.openAfterWizard(profile) },
                    onCancel = { if (state.hasProfile) state.closeWizard() },
                )
                else -> MainTabs(state)
            }
        }
    }
}

/**
 * Чья тема задаёт вид экрана: пока мастер открыт, решает ответ на его итоге, иначе тему задаёт профиль,
 * а без профиля как на телефоне (решение владельца 01.12, `B-159`).
 *
 * [draftTheme] читается только у открытого мастера: черновик меняется на каждой букве в поле,
 * и брошенный черновик не должен перерисовывать главный экран.
 */
internal fun appTheme(
    wizardOpen: Boolean,
    draftTheme: () -> ThemeKind,
    profileTheme: ThemeKind?,
): ThemeKind = if (wizardOpen) draftTheme() else profileTheme ?: ThemeKind.SYSTEM

@Composable
private fun MainTabs(state: AppState) {
    // Первый расчёт плана греем в фоне один раз за запуск: на холодном старте книга владельца
    // это 46 месяцев и 7 кредитов, и первый кадр не должен ждать.
    //
    // Дальше готовность не сбрасывается. Раньше она зависела от профиля, поэтому каждая правка
    // уводила весь экран с композиции на пересчёт: выбранный период, раскрытые дни, прокрутка
    // и открытый раздел «Данных» терялись, а лист с галочками закрывался после первой галочки.
    // Теперь после правки тот же экран перерисовывается на месте, а расчёт занимает кадр.
    var firstReady by remember { mutableStateOf(state.profile == null) }
    val summaryKey = state.summaryKey()
    val summaryStore = state.summaryStore
    var cached by remember(summaryKey) { mutableStateOf<StartupSummary?>(null) }
    LaunchedEffect(Unit) {
        // При пересоздании окна предыдущая корутина может ещё считать ту же книгу.
        // Ждём её без блокировки главного потока и используем уже готовый результат.
        state.startupLock.withLock {
            while (true) {
                val warmProfile = state.profile ?: break
                val pending = withContext(Dispatchers.Default) {
                    // Обзор является срезом полного расчёта. Если добавляются закрытые
                    // части, план для обновлённого профиля тоже готовим здесь.
                    val snapshot = state.startupSnapshot(warmProfile)
                    state.prepareClosures(warmProfile, snapshot)
                }
                if (state.profile !== warmProfile) continue
                state.applyClosedParts(pending, warmProfile)
                break
            }
        }
        firstReady = true
    }
    LaunchedEffect(summaryKey, firstReady, state.profile) {
        if (summaryKey == null || summaryStore == null) return@LaunchedEffect
        if (!firstReady) {
            cached = withContext(Dispatchers.IO) {
                StartupSummary.decode(runCatching { summaryStore.read(summaryKey) }.getOrNull(), state.asOf)
            }
        } else {
            val p = state.profile ?: return@LaunchedEffect
            val summary = withContext(Dispatchers.Default) {
                state.financeSnapshot?.let { StartupSummary.of(p, it) }
            }
            if (state.profile === p && state.summaryKey() == summaryKey && state.saveError == null) {
                runCatching { summaryStore.write(summaryKey, summary?.encode()) }
            }
        }
    }
    LaunchedEffect(firstReady, summaryKey) {
        if (firstReady && summaryKey != null) state.archivePast(summaryKey)
    }
    LaunchedEffect(firstReady, state.profile) {
        if (firstReady && state.profile != null) {
            withContext(Dispatchers.Default) {
                state.financePlanSnapshot
                state.prepayCompare
            }
            state.markPlanReady()
        }
    }
    // Сумма набирается с открытой клавиатурой: вкладки внизу на это время уступают место листу.
    // На 320 при шрифте 2,0 и в альбоме 900 на 411 вместе с ними поле и «Записать» не помещаются (`B-186`).
    var typing by remember { mutableStateOf(false) }
    val keyboardVisible = LocalKeyboardVisible.current
    val editing = editingWithKeyboard(typing, keyboardVisible)
    // Ушли на другую вкладку: старый признак ввода с прошлого экрана не должен прятать новые вкладки.
    LaunchedEffect(state.tab) { typing = false }
    Column(Modifier.fillMaxSize()) {
        // Жёлтая полоса учебных данных стоит выше всех вкладок и видна на каждой (слова владельца
        // 04.12). Она остаётся выше обзора: выйти из примера можно в любой момент, даже во время
        // обучения, поэтому обзор лежит только на содержимом ниже полосы.
        if (state.demoMode) DemoStrip(state)
        Box(Modifier.weight(1f)) {
            Column(Modifier.fillMaxSize()) {
                // Крупного заголовка над «Данными» нет (решение владельца 30.11, `B-209`): название
                // раздела уже стоит на нижней кнопке, а список начинается с полосы разделов, как «План».
                Box(Modifier.weight(1f)) {
                    if (!firstReady) {
                        LoadingPlan(cached)
                    } else when (state.tab) {
                        Tab.MONEY -> MoneyScreen(state, onTyping = { typing = it })
                        Tab.PLAN -> PlanScreen(state)
                        Tab.GOALS -> GoalsScreen(state)
                        Tab.DATA -> DataScreen(state)
                    }
                }
                // Строка состояния стоит над вкладками: причина записи видна на любом экране.
                NoticeBar(state)
                SaveErrorBar(state)
                if (!editing) BottomBar(state)
            }
            // Обзор лежит поверх содержимого и нижних вкладок, но не поверх жёлтой полосы.
            // Пока человек читает шаг, экран под ним не нажимается; полоса остаётся живой.
            if (state.tourStep >= 0 && firstReady) TutorialOverlay(state)
        }
    }
}

/**
 * Учебные данные: жёлтая полоса во всю ширину, без скруглений, самой верхней строкой.
 *
 * Слова владельца 04.12: «У блок "Учебные данные" в режиме учебных данных сделай самым верхним
 * жёлтым блоком во всю ширину без скруглений углов, который показывается во всех вкладках
 * и из него в любой момент можно выйти». Поэтому полоса живёт в общей рамке вкладок, а не в ленте
 * «Денег»: человек видит, что данные выдуманные, на любом экране.
 */
@Composable
private fun DemoStrip(state: AppState) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(Kit.DemoBg)
            .padding(start = Kit.ScreenPad, end = Kit.ScreenPad, top = 6.dp, bottom = 6.dp)
            .testTag("demo-strip"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        KitIconView(KitIcon.INFO, Kit.OnDemo, 16.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            KitText("Учебные данные", color = Kit.OnDemo, size = KitType.Label, weight = FontWeight.Bold)
            KitText(
                "Это пример: правки не попадут в ваш профиль.",
                color = Kit.OnDemo,
                size = KitType.Caption,
                maxLines = 2,
            )
        }
        KitQuietButton(
            "Выйти",
            Modifier.testTag("demo-exit"),
            color = Kit.OnDemo,
            description = "Выйти из учебных данных",
        ) { state.exitDemo() }
    }
}

/** Короткая заглушка на время расчёта: не пустой экран и не ложные нули. */
@Composable
private fun LoadingPlan(summary: StartupSummary?) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Kit.BlockGap)) {
            if (summary != null) {
                Text("Прошлый расчёт на " + dayMonth(summary.date) + " " + summary.date.y,
                    color = Kit.Warn, fontSize = KitType.Body.sp)
                Text("Остаток бюджета на покупки", color = Kit.Muted, fontSize = KitType.Body.sp)
                Text(rubAmount(summary.left), color = Kit.Text, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                summary.available?.let {
                    Text("Было доступно " + rubAmount(it), color = Kit.Text, fontSize = KitType.Body.sp)
                }
            }
            CircularProgressIndicator(color = Kit.Accent, strokeWidth = 2.dp)
            Text(if (summary == null) "Считаю план" else "Обновляю данные…",
                color = Kit.Muted, fontSize = KitType.Body.sp)
        }
    }
}

/**
 * Слова про запись, оборванную сбоем телефона: одна строка и ответ «Понятно».
 *
 * Говорится один раз: хвост журнала убирается при чтении, поэтому на следующем открытии сказать
 * уже нечего (`JournalTailTest.noticeIsSaidOnlyOnce`). Стирается ответом человека, а не таймером:
 * сообщение про его записи не должно исчезать само, не дочитанным.
 */
@Composable
private fun NoticeBar(state: AppState) {
    val words = state.notice ?: return
    Row(
        Modifier
            .fillMaxWidth()
            .background(Kit.Selected)
            .padding(start = Kit.ScreenPad, end = Kit.ScreenPad, top = 8.dp, bottom = 8.dp)
            .testTag("notice-bar"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        KitIconView(KitIcon.INFO, Kit.Accent, 16.dp)
        KitText(
            words,
            Modifier.weight(1f).semantics { contentDescription = words },
            color = Kit.Soft,
            size = KitType.Label,
            lineHeight = 17f,
        )
        KitButton("Понятно", secondary = true, small = true, onClick = { state.dismissNotice() })
    }
}

/**
 * «Не сохранено: причина» с кнопкой «Повторить». Показывается, пока запись не прошла:
 * успех не объявляется раньше диска, а человек видит, что именно осталось только в памяти.
 */
@Composable
private fun SaveErrorBar(state: AppState) {
    val reason = state.saveError ?: return
    Column(
        Modifier
            .fillMaxWidth()
            .background(Kit.ErrorBg)
            .padding(start = Kit.ScreenPad, end = Kit.ScreenPad, top = 8.dp, bottom = 8.dp)
            .testTag("save-error-bar"),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            KitIconView(KitIcon.WARN, Kit.Danger, 16.dp)
            Text(
                "Не сохранено: $reason",
                Modifier.weight(1f).semantics { contentDescription = "Не сохранено: $reason" },
                color = Kit.Soft,
                fontSize = KitType.Label.sp,
                lineHeight = 17.sp,
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            KitButton("Повторить", small = true, description = "Повторить запись") { state.retrySave() }
        }
    }
}

/**
 * Что делает касание нижней вкладки: обычный переход или возврат к полосе частей «Данных».
 *
 * Возврат нужен только там, где человек уже в «Данных» и уже открыл раздел: касание по своей же
 * вкладке из раздела закрывает раздел (решение владельца 01.12, `B-225`). Из другой вкладки
 * касание «Данных» это обычный переход, и раздел не закрывается.
 */
internal fun tabTapClosesSection(current: Tab, tapped: Tab, sectionOpen: Boolean): Boolean =
    current == Tab.DATA && tapped == Tab.DATA && sectionOpen

/** Значки вкладок из комплекта: кошелёк, столбики, мишень, человек. */
private fun iconOf(t: Tab): KitIcon = when (t) {
    Tab.MONEY -> KitIcon.WALLET
    Tab.PLAN -> KitIcon.BARS
    Tab.GOALS -> KitIcon.TARGET
    Tab.DATA -> KitIcon.PERSON
}

@Composable
private fun BottomBar(state: AppState) {
    // Подписи вкладок не растут вместе с системным шрифтом без предела: при 2,0 «Данные» и «Деньги»
    // не влезают в четверть ширины и обрезаются. Держим физический размер подписи около 20 единиц,
    // а сами вкладки узнаются по значку и озвучиванию.
    val scale = androidx.compose.ui.platform.LocalDensity.current.fontScale
    // Полоса делится на четыре равные доли, выбранная залита целиком (решение владельца 02.12,
    // пункт 1, ответ «Б 1»). Линия сверху отделяет полосу от содержимого в обеих темах: разница
    // цвета Surface и Bg всего 1,1 по контрасту, одной заливки мало.
    Column(Modifier.fillMaxWidth().background(Kit.Surface).testTag("bottom-bar").tourTarget("bottom-bar")) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(Kit.Line))
        BoxWithConstraints(Modifier.fillMaxWidth().height(68.dp)) {
            // На узком экране (320 dp) и при крупном шрифте подпись не влезает в четверть ширины.
            val narrow = maxWidth < 360.dp
            val labelSize = com.wolfpaw.consigliere.ui.kit
                .cappedTextSp(12f, scale, if (narrow) 8f else 10f).sp
            Row(Modifier.fillMaxWidth().height(68.dp), verticalAlignment = Alignment.CenterVertically) {
                Tab.entries.forEach { t ->
                    val selected = state.tab == t
                    Box(
                        Modifier
                            .weight(1f)
                            .height(68.dp)

                            // Подпись и действие в одном узле: иначе озвучивание находит нажимаемый узел
                            // без подписи, а подпись лежит отдельным узлом рядом.
                            .accessibleClick(
                                onClick = {
                                    // Повторное касание «Данных» из открытого раздела возвращает к полосе
                                    // частей одним касанием (решение владельца 01.12, `B-225`).
                                    if (tabTapClosesSection(state.tab, t, state.dataSection != null)) {
                                        state.dataSection = null
                                    } else {
                                        state.tab = t
                                    }
                                },
                                description = "Вкладка ${t.title}" + if (selected) ", выбрана" else "",
                                role = androidx.compose.ui.semantics.Role.Tab,
                            )
                            .testTag("tab-${t.name.lowercase()}"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.background(if (selected) Kit.Selected else Color.Transparent,
                                androidx.compose.foundation.shape.RoundedCornerShape(Kit.Radius))
                                .padding(horizontal = Kit.Space16, vertical = Kit.Space4)) {
                                KitIconView(iconOf(t), if (selected) Kit.Accent else Kit.Muted, 24.dp)
                            }
                            Text(
                                t.title,
                                color = if (selected) Kit.Accent else Kit.Muted,
                                fontSize = labelSize,
                                maxLines = 1,
                                softWrap = false,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            )
                        }
                    }
                }
            }
        }
    }
}
