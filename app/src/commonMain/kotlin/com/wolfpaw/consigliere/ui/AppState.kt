package com.wolfpaw.consigliere.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.engine.Engine
import com.wolfpaw.consigliere.core.engine.withChecks
import com.wolfpaw.consigliere.core.engine.MoneyView
import com.wolfpaw.consigliere.core.engine.MonthBudget
import com.wolfpaw.consigliere.core.imports.ImportOutcome
import com.wolfpaw.consigliere.core.imports.StatementOptions
import com.wolfpaw.consigliere.core.model.Account
import com.wolfpaw.consigliere.core.model.AccountId
import com.wolfpaw.consigliere.core.model.Observation
import com.wolfpaw.consigliere.core.model.ObservationId
import com.wolfpaw.consigliere.core.model.Op
import com.wolfpaw.consigliere.core.model.Profile
import com.wolfpaw.consigliere.core.model.migrateBillsToSeries
import com.wolfpaw.consigliere.core.model.repairedCardsAndGoals
import com.wolfpaw.consigliere.core.model.withCashAccount
import com.wolfpaw.consigliere.data.BackupInfo
import com.wolfpaw.consigliere.data.LoadResult
import com.wolfpaw.consigliere.data.MAIN_PROFILE
import com.wolfpaw.consigliere.data.ProfileEntry
import com.wolfpaw.consigliere.data.ProfileStore
import com.wolfpaw.consigliere.data.SaveOutcome
import com.wolfpaw.consigliere.data.draft.DraftSlot
import com.wolfpaw.consigliere.data.draft.DraftStore
import com.wolfpaw.consigliere.data.draft.MemoryDraftStore
import com.wolfpaw.consigliere.ui.screens.data.Section
import com.wolfpaw.consigliere.ui.wizard.WizardDraftStore

/**
 * Состояние приложения: один профиль, один расчёт на всё приложение (архитектурное решение 8).
 * Экраны не создают [Engine] сами: считается один раз на изменение профиля, иначе карточка, таблица
 * и объяснение разойдутся (требование 43).
 *
 * «Сегодня» приходит снаружи: ядро и состояние часов не читают, поэтому расчёт воспроизводим.
 *
 * Ошибки не глотаются: [saveError] виден строкой состояния поверх вкладок, [loadError] открывает
 * отдельный экран со списком копий. Молчаливый отказ записи запрещён (K11).
 */
class AppState(
    val store: ProfileStore,
    val asOf: Date,
    initial: Profile?,
    loadError: String? = null,
    /** Слова про оборванную при сбое запись: говорятся один раз, пока человек не закрыл сообщение. */
    notice: String? = null,
    /** Куда пишется черновик мастера. По умолчанию в памяти: файл подключает вход в приложение. */
    private val drafts: DraftStore = MemoryDraftStore(),
    /**
     * Время последней правки черновика. Часы читаются только на входе в приложение: в общем коде
     * времени нет, поэтому по умолчанию в файл пишется дата, с которой работает приложение.
     */
    private val draftStamp: () -> String = { asOf.toString() },
    /** Сохранить сценарии и проверки профиля [name] перед переключением (`B-271`). */
    private val saveHypotheses: (String) -> Unit = {},
    /** Прочитать сценарии и проверки профиля [name] после переключения (`B-271`). */
    private val loadHypotheses: (String) -> Unit = {},
) {
    init {
        // Черновик читается до первого экрана: иначе кнопка «Продолжить» не знает про сохранённый шаг.
        WizardDraftStore.bind(drafts, DraftSlot.OWN, draftStamp)
    }

    var profile: Profile? by mutableStateOf(initial)
        private set

    /** Имя рабочей базы: видно на экране «Данные», записи идут в неё (`B-271`, ответ 2Б). */
    var profileName: String by mutableStateOf(MAIN_PROFILE)
        private set

    /**
     * Постоянный номер рабочей базы. Едет вместе с данными в файле, поэтому переименование
     * меняет подпись, а не принадлежность сценариев и проверок.
     */
    var profileId: String by mutableStateOf("")
        private set

    /** Ошибка записи. Показывается, а не глотается: успех не объявляется раньше записи. */
    var saveError: String? by mutableStateOf(null)
        private set

    /**
     * Ошибка чтения: причина, из-за которой профиль не открылся. Пока она есть, вместо вкладок и мастера
     * показывается экран ошибки с копиями. Мастер при ошибке чтения не открывается: он затёр бы файл.
     */
    var loadError: String? by mutableStateOf(loadError)
        private set

    /**
     * Слова для человека один раз: последняя запись журнала оборвалась при сбое, остальные целы.
     * Сообщение живёт, пока человек его не закрыл: оно не возвращается на каждом экране.
     */
    var notice: String? by mutableStateOf(notice)
        private set

    /** Человек прочитал сообщение: убираем его с экрана. */
    fun dismissNotice() {
        notice = null
    }

    var tab: Tab by mutableStateOf(Tab.MONEY)

    /**
     * Открытый раздел «Данных»: null значит настройки, первый экран раздела с 07.12.
     *
     * Живёт здесь, а не в экране, ради одного действия: повторное касание нижней вкладки «Данные»
     * возвращает к первому экрану одним касанием (решение владельца 01.12, `B-225`).
     */
    internal var dataSection: Section? by mutableStateOf(null)

    /**
     * Открытые уровни навигации: листы и вложенные экраны «Данных», снизу вверх.
     * Наполняется сам, пока уровень на экране, поэтому состояние навигации живёт в одном месте.
     */
    val nav = NavStack()

    /** Что видит системная кнопка «Назад»: открытые уровни и выбранная вкладка. */
    fun navLevels(): NavLevels = NavLevels(nav.levels.map { it.kind }, tab)

    /**
     * Одно нажатие «Назад»: снимает верхний уровень или возвращает на главный экран.
     * Возвращает, что сделано. «Выход» остаётся оболочке: приложение закрывает система.
     */
    fun back(): BackAction {
        val action = backAction(navLevels())
        when (action) {
            BackAction.CLOSE_SHEET, BackAction.CLOSE_SCREEN -> nav.popTop()
            BackAction.SWITCH_TAB -> tab = Tab.MONEY
            BackAction.EXIT -> Unit
        }
        return action
    }

    /** Сдвиг просмотра месяцев: 0 это текущий, минус прошлые, плюс будущие. */
    var monthShift: Int by mutableStateOf(0)

    /**
     * Место, где человек остановился на «Деньгах»: выбранный период, раскрытые прошедшие дни,
     * прокрутка и только что созданная запись.
     *
     * После каждой правки профиль меняется, и экран «Деньги» на время пересчёта плана уходит
     * с композиции. Состояние в самой композиции при этом терялось: человек оказывался в начале
     * ленты без выбранного периода, а полоса отмены не успевала появиться. Поэтому состояние живёт здесь.
     */
    var moneyPart: Int? by mutableStateOf(null)
    var moneyPastOpen: Boolean by mutableStateOf(false)
    var moneyUndo: Op? by mutableStateOf(null)

    /**
     * Кнопка «плюс» на виджете попросила лист записи траты (`B-48`). Просьба одноразовая:
     * главный экран снимает её, как только лист открыт, иначе лист возвращался бы после закрытия.
     */
    var recordRequest: Boolean by mutableStateOf(false)
        private set

    /** Перейти на «Деньги» и открыть лист записи. Без профиля записывать нечего, просьба не ставится. */
    fun requestRecordSpend() {
        if (profile == null) return
        tab = Tab.MONEY
        recordRequest = true
    }

    /** Лист записи открыт по просьбе виджета: второй раз он сам не откроется. */
    fun recordSpendTaken() {
        recordRequest = false
    }

    /** Прокрутка ленты главного: ленивый список помнит первую видимую строку и смещение в ней. */
    val moneyList: androidx.compose.foundation.lazy.LazyListState = androidx.compose.foundation.lazy.LazyListState()

    /** Открыт лист сверки остатков. */
    var reconcileOpen: Boolean by mutableStateOf(false)

    /**
     * Лист «Сценарии» открыт с «Плана» (решение владельца 01.12, `B-212`).
     *
     * Один вход на весь инструмент: проверки покупок и сценарии дохода живут в одном листе,
     * а не двумя входами на разных вкладках.
     */
    var scenariosOpen: Boolean by mutableStateOf(false)
        private set

    fun openScenarios() {
        scenariosOpen = true
        tab = Tab.PLAN
    }

    fun closeScenarios() {
        scenariosOpen = false
    }

    /**
     * Проверка покупки просится из листа «Сценарии»: лист записи откроется на вкладке «Деньги».
     * Тот же путь, что у «плюса» на виджете: просьба одноразовая и снимается, как только лист открыт.
     */
    var checkRequest: Boolean by mutableStateOf(false)
        private set

    fun requestCheck() {
        scenariosOpen = false
        checkRequest = true
        tab = Tab.MONEY
    }

    fun checkTaken() {
        checkRequest = false
    }

    /** Сценарий дохода открыт: из листа «Сценарии» или из проверки покупки. */
    var scenarioOpen: Boolean by mutableStateOf(false)
        private set

    fun openScenario() {
        scenarioOpen = true
    }

    fun closeScenario() {
        scenarioOpen = false
    }

    /**
     * Перенос проверки в настоящий план: она становится обычной разовой тратой профиля и уходит
     * из списка. Одна операция, посчитанная один раз.
     *
     * Живёт здесь, а не на экране, потому что проверки теперь открываются с «Плана» (решение
     * владельца 01.12, `B-212`), а лист записи остался на «Деньгах».
     */
    fun transferCheck(check: com.wolfpaw.consigliere.core.engine.PlannedCheck) {
        edit { p ->
            p.copy(
                oneOffs = p.oneOffs + com.wolfpaw.consigliere.core.model.OneOff(
                    id = com.wolfpaw.consigliere.core.model.OneOffId("plan-" + check.id + "-" + p.oneOffs.size),
                    date = check.date,
                    amount = check.amount,
                    kind = com.wolfpaw.consigliere.core.model.OneOffKind.SPEND,
                    title = check.title,
                ),
            )
        }
        Checks.remove(check.id)
    }

    /**
     * Знакомство показывается один раз, пока профиля нет: обещание, объяснение и выбор
     * «сразу к своим» или «учебный пример». Мастер открывается после выбора.
     */
    var introOpen: Boolean by mutableStateOf(initial == null && loadError == null)
        private set

    /** Мастер открыт. Черновик живёт в мастере и не затирает рабочие данные. */
    var wizardOpen: Boolean by mutableStateOf(false)
        private set

    /** Закрыть знакомство: дальше либо мастер, либо пример. */
    fun closeIntro() {
        introOpen = false
    }

    /**
     * Имя копии, из которой прочитан профиль (`B-158`, `B-199`). Не null значит: основной файл
     * не читается, человек работает с копией, записи идут в неё, а основной файл не подменяется
     * до его решения «Сделать основным».
     */
    var backupSource: String? by androidx.compose.runtime.mutableStateOf(null)
        private set

    private var cached: Engine? = null

    /** Счётчик сценариев, при котором посчитан кэш: включили другой, и числа пересчитаны. */
    private var cachedScenarios: Int = -1

    /** Номер правки проверок, под который посчитан кэш движка. */
    private var cachedChecks: Int = -1

    /** Последний выданный номер наблюдения: сверка готовит строки до записи и не должна повторять номер. */
    private var observationSeq: Int = 0

    val hasProfile: Boolean get() = profile != null

    /** Учебный пример открыт: правки идут в память и не трогают настоящий файл. */
    var demoMode: Boolean by mutableStateOf(false)
        private set

    /**
     * Шаг учебного обзора: подсветка элемента и объяснение. Минус один значит обзор закрыт.
     * Обзор идёт только в примере и только пока подсказки не прочитаны.
     */
    var tourStep: Int by mutableStateOf(-1)
        private set

    /** Места элементов экрана для подсветки: заполняются раскладкой, обзор только читает. */
    val tourRects: com.wolfpaw.consigliere.ui.tour.TourRects = com.wolfpaw.consigliere.ui.tour.TourRects()

    /** Дальше: последний шаг закрывает обзор той же отметкой, что «Понятно». */
    fun tourNext() {
        if (tourStep < 0) return
        if (com.wolfpaw.consigliere.ui.tour.tourIsLast(tourStep)) {
            markTipsSeen()
        } else {
            val next = tourStep + 1
            // Шаги Плана показываются на самой вкладке «План», а не на «Деньгах».
            com.wolfpaw.consigliere.ui.tour.tourTabFor(next)?.let { tab = it }
            tourStep = next
        }
    }

    /** Профиль, который был до примера: возвращаем его при выходе. */
    private var beforeDemo: Profile? = null

    /**
     * Единственный расчёт приложения. Заданные проверки «что будет, если» входят в него, пока
     * переключатель на главном включён (`B-206`): профиль от этого не меняется, считается копия.
     * Счётчик [Checks.version] держит кэш честным: переключили, и числа пересчитаны.
     */
    val engine: Engine?
        get() = profile?.let { p ->
            if (cached != null && cachedChecks == Checks.version && cachedScenarios == Scenarios.version) {
                cached
            } else {
                // Включённый сценарий дохода меняет доход и все месяцы (решение владельца 01.12, `B-210`).
                // Профиль от этого не меняется: считается копия теми же правилами.
                val base = p.withChecks(Checks.active())
                val underScenario = Scenarios.active()?.let { saved ->
                    com.wolfpaw.consigliere.core.engine.scenarioProfile(base, saved.toScenario())
                } ?: base
                Engine(underScenario, asOf = asOf).also {
                    cached = it
                    cachedChecks = Checks.version
                    cachedScenarios = Scenarios.version
                }
            }
        }

    val plan: List<MonthBudget> get() = engine?.plan.orEmpty()

    /** Месяц, внутри которого находится «сегодня»: его и показывает экран «Деньги». */
    val currentMonth: MonthBudget? get() = plan.firstOrNull { asOf in it.ym.first..it.ym.last } ?: plan.firstOrNull()

    /** Сколько месяцев назад или вперёд можно листать: за пределами плана смотреть нечего. */
    val canPrevMonth: Boolean
        get() {
            val first = plan.firstOrNull()?.ym ?: return false
            return shiftedMonth()?.let { it > first } ?: false
        }

    val canNextMonth: Boolean
        get() {
            val last = plan.lastOrNull()?.ym ?: return false
            return shiftedMonth()?.let { it < last } ?: false
        }

    /** Месяц, который сейчас смотрит человек, с учётом сдвига. */
    fun shiftedMonth(): YearMonth? {
        val base = currentMonth?.ym ?: return null
        var ym = base
        val n = monthShift
        repeat(kotlin.math.abs(n)) { ym = if (n > 0) ym.next() else ym.prev() }
        return ym
    }

    /**
     * Месяц глазами экрана «Деньги»: один расчёт на карточку, ленту и объяснение (требование 43).
     * Живёт в состоянии, а не в композиции: экран не создаёт второй движок.
     */
    fun money(): MoneyView? = engine?.money(shiftedMonth(), asOf)

    /**
     * Запись профиля: в копию, если профиль прочитан из неё, иначе в основной файл.
     * Подменять основной файл копией без согласия человека нельзя (`B-158`).
     */
    private fun persist(p: Profile): SaveOutcome {
        val copy = backupSource
        return if (copy != null) {
            when (val problem = store.saveToBackup(copy, p, asOf.toString())) {
                null -> SaveOutcome.Saved
                else -> SaveOutcome.Failed(problem)
            }
        } else {
            store.saveOutcome(p, asOf.toString())
        }
    }

    /** Слова об исходе записи: отказ идёт в красную строку, замечание в сообщение над экраном. */
    private fun applySaveMessage(outcome: SaveOutcome) {
        when (outcome) {
            is SaveOutcome.Failed -> saveError = outcome.message
            is SaveOutcome.SavedWithWarning -> {
                saveError = null
                notice = outcome.message
            }
            else -> saveError = null
        }
    }

    /** Человек нажал «Сделать основным»: копия становится основным файлом, режим копии снимается. */
    fun promoteBackup(): String? {
        val p = profile ?: return null
        val copy = backupSource ?: return null
        when (val outcome = store.promoteBackupOutcome(copy, p, asOf.toString())) {
            is SaveOutcome.Failed -> return outcome.message
            else -> applySaveMessage(outcome)
        }
        backupSource = null
        saveError = null
        return null
    }

    /**
     * Счёт «Наличные» по требованию: создаётся перед первой записью, а не при чтении профиля.
     * Так старый файл не меняется от одного открытия, а новая трата уже не остаётся без счёта.
     */
    fun ensureCashAccount(): AccountId? {
        val p = profile ?: return null
        val existing = p.accounts.firstOrNull { it.kind == Account.Kind.CASH }
        if (existing != null) return existing.id
        val id = com.wolfpaw.consigliere.core.model.CASH_ACCOUNT_ID
        val updated = p.copy(
            accounts = p.accounts + Account(
                id = id,
                name = "Наличные",
                kind = Account.Kind.CASH,
                balance = com.wolfpaw.consigliere.core.Kop(0),
            ),
        )
        val outcome = update(updated)
        return if (outcome is SaveOutcome.Failed) null else id
    }

    /**
     * Записать правку профиля. Возвращает исход: экран вправе не закрываться, если запись не прошла.
     * При отказе профиль в памяти остаётся прежним: на диске и в памяти одно и то же число (`B-267`).
     */
    fun update(p: Profile): SaveOutcome {
        if (demoMode) {
            profile = p
            cached = null
            saveError = null
            return SaveOutcome.Saved
        }
        val outcome = persist(p)
        if (outcome is SaveOutcome.Failed) {
            saveError = outcome.message
            return outcome
        }
        profile = p
        cached = null
        applySaveMessage(outcome)
        return outcome
    }

    /**
     * Учебные подсказки прочитаны в примере. Пример каждый раз собирается заново, поэтому отметка
     * переживает выход и повторный вход: иначе подсказки возвращались бы после каждого «Начать своё».
     */
    private var demoTipsSeen: Boolean = false

    /** Открыть учебный пример: выдуманные данные, настоящий профиль остаётся на диске. */
    fun openDemo() {
        if (!demoMode) beforeDemo = profile
        // Пример начинается с первого дня текущего месяца: так видны все платежи месяца,
        // а не только те, что остались после сегодняшнего дня.
        // Подсказки могли быть прочитаны в прошлый раз: отметка живёт и в настоящем профиле.
        val seen = demoTipsSeen || beforeDemo?.tipsSeen == true
        profile = com.wolfpaw.consigliere.core.demo.trainingProfile(asOf.ym.first).copy(tipsSeen = seen)
        cached = null
        demoMode = true
        // Обзор начинается сразу и только один раз: после отметки «прочитано» его нет.
        tourStep = if (seen) -1 else 0
        introOpen = false
        wizardOpen = false
        saveError = null
        // Слова владельца 04.12: после нажатия «Учебный пример» человек должен сразу увидеть
        // главный экран, а не остаться в том разделе, откуда нажал. Иначе кажется, что кнопка
        // не работает: профиль уже подменён, а на экране прежние настройки.
        tab = Tab.MONEY
        monthShift = 0
        moneyPart = null
        moneyPastOpen = false
        scenarioOpen = false
        scenariosOpen = false
        // Учебный проход пишет свой черновик: свой ввод человека пример не подменяет.
        WizardDraftStore.bind(drafts, DraftSlot.DEMO, draftStamp)
    }

    /** Выйти из примера: вернуть настоящий профиль и открыть мастер, если его ещё нет. */
    fun exitDemo() {
        profile = beforeDemo
        cached = null
        demoMode = false
        tourStep = -1
        wizardOpen = beforeDemo == null
        beforeDemo = null
        // Возвращаемся к своему черновику, учебный остался в своём файле.
        WizardDraftStore.bind(drafts, DraftSlot.OWN, draftStamp)
    }

    /**
     * Учебные подсказки прочитаны. В примере отметка ставится и примеру, и настоящему профилю:
     * пример собирается заново при каждом входе, а подсказки не должны возвращаться после перезапуска.
     */
    fun markTipsSeen() {
        tourStep = -1
        val p = profile ?: return
        val seen = p.copy(tipsSeen = true)
        if (demoMode) {
            profile = seen
            cached = null
            demoTipsSeen = true
            val real = beforeDemo
            if (real != null && !real.tipsSeen) {
                val marked = real.copy(tipsSeen = true)
                val outcome = persist(marked)
                if (outcome !is SaveOutcome.Failed) beforeDemo = marked
                applySaveMessage(outcome)
            }
        } else {
            val outcome = persist(seen)
            if (outcome !is SaveOutcome.Failed) {
                profile = seen
                cached = null
            }
            applySaveMessage(outcome)
        }
    }

    /**
     * Любая правка профиля через одно место: экраны не правят файл сами и не создают свои копии профиля.
     * Если профиля ещё нет, правка ничего не делает: сначала мастер.
     */
    fun edit(block: (Profile) -> Profile): SaveOutcome {
        val p = profile ?: return SaveOutcome.Failed("профиля нет")
        return update(block(p))
    }

    /**
     * Импорт выписки: проверка повтора и запись живут в одной команде ядра, на профиле этого момента.
     * Экран показывает готовый предпросмотр, но между показом и нажатием профиль мог измениться.
     * Ничего не пишется, если новых строк не осталось.
     */
    fun importStatement(
        text: String,
        options: StatementOptions,
        account: AccountId,
        keepDisputed: Set<Int> = emptySet(),
    ): ImportOutcome? {
        val p = profile ?: return null
        val outcome = com.wolfpaw.consigliere.core.imports.importStatement(
            profile = p,
            text = text,
            options = options,
            account = account,
            recordedAt = asOf,
            keepDisputed = keepDisputed,
        )
        if (outcome.written > 0) update(outcome.profile)
        return outcome
    }

    /**
     * Снимки закрытых частей, которые надо дописать (HISTORY раздел 2). Считаются в фоне:
     * на главном потоке это лишние секунды, а результат нужен один раз за запуск.
     */
    fun pendingClosedPartsNow(): List<com.wolfpaw.consigliere.core.model.ClosedPart> {
        val p = profile ?: return emptyList()
        val e = engine ?: return emptyList()
        return com.wolfpaw.consigliere.core.engine.pendingClosedParts(p, e.plan, asOf)
    }

    /**
     * Записывает снимки закрытых частей. План от снимка не меняется: в нём тот же лимит,
     * который уже стоит у части, поэтому движок остаётся тем же и экран не пересчитывается заново.
     */
    fun applyClosedParts(parts: List<com.wolfpaw.consigliere.core.model.ClosedPart>) {
        if (parts.isEmpty()) return
        val p = profile ?: return
        val updated = p.copy(closedParts = p.closedParts + parts)
        if (demoMode) {
            profile = updated
            return
        }
        val outcome = persist(updated)
        if (outcome !is SaveOutcome.Failed) profile = updated
        applySaveMessage(outcome)
    }

    /** Перечитать профиль с диска: нужно после импорта файла. */
    fun reload() {
        when (val r = store.load()) {
            is LoadResult.Ok -> {
                val migrated = r.profile.migrateBillsToSeries().repairedCardsAndGoals()
                // Счёт «Наличные» есть всегда (слова владельца 05.12, `B-314`). В памяти он появляется
                // сразу, а на диск попадёт при первой правке: одно открытие файл не переписывает.
                profile = migrated.withCashAccount()
                profileId = store.currentProfileId()
                cached = null
                saveError = null
                loadError = null
                introOpen = false
                wizardOpen = false
                // Старые обязательные платежи становились сериями один раз: файл переписывается,
                // чтобы следующий запуск уже не нёс две сущности про одно и то же.
                if (migrated != r.profile) update(migrated)
            }
            else -> Unit
        }
    }

    /** «Повторить» в строке состояния: пишет текущий профиль ещё раз, не меняя его. */
    fun retrySave() {
        val p = profile ?: return
        applySaveMessage(persist(p))
    }

    /** Резервные копии для экрана ошибки и раздела «Данные»: имя и время. */
    fun backups(): List<BackupInfo> = store.backups()

    /** Другие профили рядом с основным (`B-231`): имя файла и подпись. */
    fun profiles(): List<ProfileEntry> = store.profiles()

    /** Переименовать профиль в папке профилей. Основной файл не трогается. */
    fun renameProfile(from: String, to: String): String? = store.renameProfile(from, to)

    /** Удалить профиль из папки профилей. Основной файл не трогается. */
    fun deleteProfile(name: String): String? = store.deleteProfile(name)

    /**
     * Переименовать профиль, который сейчас открыт. Если он уже сохранён отдельным файлом,
     * файл переименовывается; если нет, меняется только имя рабочей базы.
     */
    fun renameCurrentProfile(name: String): String? {
        val next = name.trim()
        if (next.isEmpty()) return "Введите имя профиля"
        if (next == profileName) return null
        val problem = store.renameProfile(profileName, next)
        val missing = problem != null && problem.startsWith("профиль " + profileName + " не найден")
        if (problem != null && !missing) return problem
        profileName = next
        // Имя хранится в самом файле: после перезапуска открыт тот же профиль, а не «Основной».
        store.adopt(profileId, next)
        profile?.let { persist(it) }?.let { outcome ->
            if (outcome is SaveOutcome.Failed) {
                saveError = outcome.message
                return outcome.message
            }
            applySaveMessage(outcome)
        }
        profileId = store.currentProfileId()
        return problem
    }

    /**
     * Сохранить текущий профиль отдельным файлом под именем [name]. null значит записано.
     * [replace] приходит только после явного подтверждения замены одноимённого профиля.
     */
    fun saveProfileAs(name: String, replace: Boolean = false): String? {
        val p = profile ?: return "профиля нет"
        if (name.isBlank()) return "Введите имя профиля"
        return store.saveAs(name, p, asOf.toString(), replace)
    }

    /**
     * Открыть другой профиль основным: выбранный файл читается и пишется на место основного.
     * Возвращает null при успехе, иначе причину.
     */
    fun openProfile(name: String): String? {
        // Сначала сохраняем текущий профиль в его файл. Отказ записи останавливает переключение:
        // иначе несохранённые данные остались бы в памяти, а открытым стал бы другой профиль.
        val current = profile
        if (current != null) {
            val problem = store.saveAs(profileName, current, asOf.toString(), replace = true)
            if (problem != null) {
                saveError = problem
                return problem
            }
        }
        val loaded = when (val r = store.peekProfile(name)) {
            is LoadResult.Ok -> r
            is LoadResult.Failed -> return r.reason
            else -> return "профиль $name пуст"
        }
        // Гипотезы текущей базы сохраняются, гипотезы выбранной читаются: у профиля свои
        // сценарии и проверки (ответ владельца 2Б, `B-271`).
        saveHypotheses(profileName)
        // Номер и подпись едут с данными: следующий файл основного профиля будет уже этим профилем.
        val id = loaded.profileId.ifBlank { profileId }
        store.adopt(id, name)
        when (val outcome = store.saveOutcome(loaded.profile, asOf.toString())) {
            is SaveOutcome.Failed -> return outcome.message
            // Замечание о копии не отказ: профиль записан, и память должна перечитаться с диска.
            else -> applySaveMessage(outcome)
        }
        profileName = name
        profileId = store.currentProfileId().ifBlank { id }
        loadHypotheses(name)
        reload()
        return null
    }

    /** Гипотезы не переходят на другую копию: сценарий выключается, проверки перестают считаться. */
    private fun dropHypotheses() {
        Scenarios.activate(null)
        Checks.disable()
    }

    /**
     * Восстановление из копии. Возвращает текст ошибки или null.
     * Копия заменяет всё, поэтому экран ошибки после удачи сменяется главным экраном.
     */
    /** Что лежит в копии: показывается до восстановления, ничего не меняя. */
    fun peekBackup(name: String): LoadResult = store.peek(name)

    fun restoreBackup(name: String): String? = when (val r = store.restore(name)) {
        is LoadResult.Ok -> {
            val migrated = r.profile.migrateBillsToSeries().repairedCardsAndGoals()
            profile = migrated.withCashAccount()
            cached = null
            saveError = null
            loadError = null
            wizardOpen = false
            tab = Tab.MONEY
            if (migrated != r.profile) update(migrated)
            null
        }
        is LoadResult.Failed -> r.reason
        LoadResult.Empty -> "копия пуста"
    }

    /**
     * «Открыть» в мастере. Профиль сначала пишется на диск и только потом показывается: если запись
     * не удалась, мастер остаётся открытым, причина возвращается строкой, а рабочие данные не тронуты (K11).
     *
     * Запись профиля и стирание черновика это одна операция: после успешной записи черновик чист,
     * и следующий проход начинается с первого шага. Повторное «Открыть» второго экземпляра счетов
     * не создаёт: профиль собирается из того же черновика целиком, с теми же номерами счетов.
     */
    fun openAfterWizard(p: Profile): String? {
        // Новый профиль это новая база: номер прежнего ему не достаётся.
        store.adopt("", MAIN_PROFILE)
        val outcome = persist(p)
        if (outcome is SaveOutcome.Failed) {
            saveError = outcome.message
            return outcome.message
        }
        // Гипотезы прежней базы сохраняются, новая начинается с пустыми: чужой сценарий
        // не должен считать новый профиль (`B-271`).
        saveHypotheses(profileName)
        profile = p
        cached = null
        applySaveMessage(outcome)
        profileName = MAIN_PROFILE
        profileId = store.currentProfileId()
        store.adopt(profileId, MAIN_PROFILE)
        dropHypotheses()
        saveHypotheses(MAIN_PROFILE)
        wizardOpen = false
        // Профиль появился: знакомство больше не показывается, видны обычные вкладки.
        introOpen = false
        tab = Tab.MONEY
        WizardDraftStore.reset()
        return null
    }

    /**
     * «Заменить профиль» в разделе «Данные»: сначала копия текущего профиля на диск, потом мастер
     * с чистого листа. Без копии данные не заменяются: возвращается причина.
     */
    fun replaceProfile(): String? {
        val p = profile
        if (p != null) {
            val outcome = persist(p)
            if (outcome is SaveOutcome.Failed) {
                saveError = outcome.message
                return outcome.message
            }
            applySaveMessage(outcome)
        }
        saveError = null
        WizardDraftStore.reset()
        wizardOpen = true
        return null
    }

    /** «Начать заново» на экране ошибки чтения: профиля нет, мастер начинается с первого шага. */
    fun startFresh() {
        // Профиля нет, а сценарий и проверки живут на уровне приложения: их надо выключить,
        // иначе первая же запись нового профиля посчитается по чужой гипотезе.
        saveHypotheses(profileName)
        profileName = MAIN_PROFILE
        profileId = ""
        store.adopt("", MAIN_PROFILE)
        dropHypotheses()
        profile = null
        cached = null
        loadError = null
        saveError = null
        WizardDraftStore.reset()
        wizardOpen = true
        tab = Tab.MONEY
    }

    fun openWizard() {
        introOpen = false
        wizardOpen = true
    }

    /**
     * Черновик прочитан из файла: на первом экране есть что продолжать, и видна кнопка «Продолжить».
     * Она открывает тот же шаг с теми же значениями: мастер сам живёт в [WizardDraftStore].
     */
    val hasDraft: Boolean get() = WizardDraftStore.restored

    fun closeWizard() {
        wizardOpen = false
    }

    /** Запись человека: трата, доход, перевод. Трата объясняет состав жизни, но денег не двигает. */
    fun addOp(op: Op): SaveOutcome = applyOps(listOf(op))

    /**
     * Несколько записей одним сохранением: набор правок идёт одним [update], а не N записями файла.
     * Сверка пишет так все остатки сразу (K11).
     */
    fun applyOps(list: List<Op>): SaveOutcome {
        if (list.isEmpty()) return SaveOutcome.Saved
        return edit { p -> p.copy(ops = p.ops + list) }
    }

    /** Наблюдение остатка: единственное, что меняет факт денег (FIN-SELF-EXECUTING). */
    fun addObservation(observation: Observation) = applyObservations(listOf(observation))

    /** Все наблюдения сверки одним сохранением: одна сверка это одна запись, а не по строке на счёт. */
    fun applyObservations(list: List<Observation>) {
        if (list.isEmpty()) return
        edit { p -> p.copy(observations = p.observations + list) }
    }

    /**
     * Правка последнего ввода остатка (B-54). Правит запись по номеру, а не добавляет новую:
     * иначе история остатков росла бы от каждой ошибки в цифре.
     */
    fun replaceObservation(observation: Observation) {
        edit { p ->
            p.copy(observations = p.observations.map { if (it.id == observation.id) observation else it })
        }
    }

    /** Удаление последнего ввода остатка (B-54): факт перестаёт действовать, деньги считаются по операциям. */
    fun removeObservation(id: ObservationId) {
        edit { p -> p.copy(observations = p.observations.filterNot { it.id == id }) }
    }

    /**
     * Номер наблюдения. Растёт и внутри набора: сверка готовит все строки до записи,
     * поэтому номер не повторяется, даже если профиль ещё не пополнился (K11).
     */
    fun newObservationId(): ObservationId {
        val used = profile?.observations?.map { it.id.v }.orEmpty().toSet()
        var n = maxOf(used.size, observationSeq)
        var id: String
        do {
            n += 1
            id = "obs-$n"
        } while (id in used)
        observationSeq = n
        return ObservationId(id)
    }

    companion object {
        /** Состояние из хранилища: пустой профиль это не ошибка, а первый запуск. */
        fun fromStore(
            store: ProfileStore,
            asOf: Date,
            drafts: DraftStore = MemoryDraftStore(),
            draftStamp: () -> String = { asOf.toString() },
            saveHypotheses: (String) -> Unit = {},
            loadHypotheses: (String) -> Unit = {},
        ): AppState = when (val r = store.load()) {
            is LoadResult.Ok -> {
                val migrated = r.profile.migrateBillsToSeries().repairedCardsAndGoals()
                val state = AppState(
                    store, asOf, migrated.withCashAccount(), notice = r.notice, drafts = drafts, draftStamp = draftStamp,
                    saveHypotheses = saveHypotheses, loadHypotheses = loadHypotheses,
                ).also {
                    it.backupSource = r.backupName
                    // Подпись и номер приехали из файла: после перезапуска открыт тот же профиль.
                    it.profileName = r.profileName.ifBlank { MAIN_PROFILE }
                    it.profileId = r.profileId.ifBlank { store.currentProfileId() }
                    // Гипотезы читаются для открытого профиля: у B свой набор, а не корневой.
                    loadHypotheses(it.profileName)
                }
                if (migrated != r.profile) state.update(migrated)
                state
            }
            is LoadResult.Empty ->
                AppState(
                    store, asOf, null, drafts = drafts, draftStamp = draftStamp,
                    saveHypotheses = saveHypotheses, loadHypotheses = loadHypotheses,
                )
            is LoadResult.Failed ->
                AppState(
                    store, asOf, null, loadError = r.reason, drafts = drafts, draftStamp = draftStamp,
                    saveHypotheses = saveHypotheses, loadHypotheses = loadHypotheses,
                )
        }
    }
}

/** Вкладки нижней панели: четыре равные кнопки, «Данные» такая же, как остальные. */
enum class Tab(val title: String) {
    MONEY("Деньги"),
    PLAN("План"),
    GOALS("Цели"),
    DATA("Данные"),
}
