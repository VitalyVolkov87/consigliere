package com.wolfpaw.consigliere.ui

import com.wolfpaw.consigliere.core.series.seriesHistoryProblem
import com.wolfpaw.consigliere.core.finance.withNewClosures
import com.wolfpaw.consigliere.ui.screens.money.PostingTarget
import com.wolfpaw.consigliere.ui.screens.money.togglePosting
import com.wolfpaw.consigliere.ui.screens.money.withPostings
import com.wolfpaw.consigliere.ui.screens.money.recordEntry
import com.wolfpaw.consigliere.core.finance.FinanceBook
import com.wolfpaw.consigliere.core.finance.monthForPurchases
import androidx.compose.runtime.getValue
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.imports.ImportOutcome
import com.wolfpaw.consigliere.core.imports.StatementOptions
import com.wolfpaw.consigliere.core.model.Account
import com.wolfpaw.consigliere.core.model.AccountId
import com.wolfpaw.consigliere.core.model.Observation
import com.wolfpaw.consigliere.core.model.ObservationId
import com.wolfpaw.consigliere.core.model.Op
import com.wolfpaw.consigliere.core.model.OpKind
import com.wolfpaw.consigliere.core.model.Profile
import com.wolfpaw.consigliere.core.model.Rate
import com.wolfpaw.consigliere.core.model.prepayNotGoal
import com.wolfpaw.consigliere.core.model.withCashAccount
import com.wolfpaw.consigliere.core.model.withRates
import com.wolfpaw.consigliere.data.BackupInfo
import com.wolfpaw.consigliere.data.LoadResult
import com.wolfpaw.consigliere.data.MAIN_PROFILE
import com.wolfpaw.consigliere.data.ProfileEntry
import com.wolfpaw.consigliere.data.ProfileStore
import com.wolfpaw.consigliere.data.SaveOutcome
import com.wolfpaw.consigliere.data.FinanceMigration
import com.wolfpaw.consigliere.data.FinanceMigrationStore
import com.wolfpaw.consigliere.data.draft.DraftSlot
import com.wolfpaw.consigliere.data.draft.DraftStore
import com.wolfpaw.consigliere.data.draft.MemoryDraftStore
import com.wolfpaw.consigliere.core.finance.FinanceDispatchPlan
import com.wolfpaw.consigliere.core.finance.FinanceDispatchResult
import com.wolfpaw.consigliere.core.finance.FinanceDispatcher
import com.wolfpaw.consigliere.core.finance.FinanceEngine
import com.wolfpaw.consigliere.core.finance.FinanceOptionStatus
import com.wolfpaw.consigliere.core.finance.FinancePrepayCompare
import com.wolfpaw.consigliere.core.finance.FinanceSnapshot
import com.wolfpaw.consigliere.core.finance.FinanceTransferOption
import com.wolfpaw.consigliere.core.finance.financePrepayCompare
import com.wolfpaw.consigliere.ui.screens.data.Section
import com.wolfpaw.consigliere.ui.screens.money.financeDispatchOptionKey
import com.wolfpaw.consigliere.ui.wizard.WizardDraftStore

/**
 * Итог импорта выписки для экрана (`B-726`): [written] это сколько строк реально записано,
 * а [save] несёт отказ или замечание записи. При отказе записи [written] равен нулю.
 */
data class StatementImportResult(
    val outcome: ImportOutcome,
    val save: SaveOutcome,
) {
    val written: Int get() = if (save is SaveOutcome.Failed) 0 else outcome.written
    val failed: Boolean get() = save is SaveOutcome.Failed
}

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
    /** Версия схемы файла, который отказался читать старый APK: нужен путь «отложить файл» (`B-470`). */
    newerVersion: Int? = null,
    /** Слова про оборванную при сбое запись: говорятся один раз, пока человек не закрыл сообщение. */
    notice: String? = null,
    /** Куда пишется черновик мастера. По умолчанию в памяти: файл подключает вход в приложение. */
    private val drafts: DraftStore = MemoryDraftStore(),
    /**
     * Время последней правки черновика. Часы читаются только на входе в приложение: в общем коде
     * времени нет, поэтому по умолчанию в файл пишется дата, с которой работает приложение.
     */
    private val draftStamp: () -> String = { asOf.toString() },
    /**
     * Что сделать после удачной записи в основной файл: вход приложения обновляет виджет
     * на рабочем столе (`B-502`). В общем коде Android нет, поэтому действие приходит снаружи.
     */
    private val onSaved: () -> Unit = {},
    private val simulation: Boolean = false,
) {
    init {
        // Черновик читается до первого экрана: иначе кнопка «Продолжить» не знает про сохранённый шаг.
        if (!simulation) WizardDraftStore.bind(drafts, DraftSlot.OWN, draftStamp)
    }

    internal val planChart = com.wolfpaw.consigliere.ui.screens.plan.PlanChartPreference()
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

    /** Схема файла на диске новее приложения; null значит такого блокирующего файла нет (`B-470`). */
    var loadNewerVersion: Int? by mutableStateOf(newerVersion)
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

    /** Показать короткое сообщение о только что сделанном действии (например, импорте профиля). */
    fun showNotice(text: String) {
        notice = text
    }

    /** Перейти в «Данные»: так пустое состояние с блокирующей причиной ведёт к её исправлению. */
    fun openDataTab() {
        tab = Tab.DATA
    }

    /**
     * План явной миграции рабочего каталога на схему 0.9 (`B-757`). null значит план ещё не
     * запрашивали или хранилище этого не умеет. Заполняется только явным [readFinanceMigrationPlan]:
     * ни load, ни reload миграцию не запускают.
     */
    var financeMigrationPlan: FinanceMigration.Plan? by mutableStateOf(null)
        private set

    /** Идёт явная миграция 0.9: повторное нажатие её не запускает. */
    var financeMigrationBusy: Boolean by mutableStateOf(false)
        private set

    /** Ошибка явной миграции 0.9 словами для человека. Профиль в памяти при ней остаётся прежним. */
    var financeMigrationError: String? by mutableStateOf(null)
        private set

    /** Итог удачной явной миграции 0.9 словами для человека; null значит её ещё не запускали. */
    var financeMigrationMessage: String? by mutableStateOf(null)
        private set

    /** Хранилище умеет явную миграцию 0.9: файловое умеет, память нет. */
    val financeMigrationAvailable: Boolean get() = store is FinanceMigrationStore

    /**
     * Сейчас запуск разрешён: основной профиль на диске, не учебный пример и не копия из
     * резервного файла. Пока false, кнопка в настройках недоступна.
     */
    val financeMigrationAllowed: Boolean
        get() = financeMigrationAvailable && !demoMode && backupSource == null && profile != null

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

    /**
     * Последний чистый снимок и профиль, для которого он посчитан. Ключ это сам объект профиля:
     * каждая правка создаёт новую копию, поэтому старый снимок не выдаётся за новый.
     */
    private var lastEdit: Pair<Profile, Profile>? = null
    internal fun previousPlanProfile(): Profile? = lastEdit?.takeIf { it.second === profile }?.first

    internal fun scenarioCopy(base: Profile): AppState =
        AppState(com.wolfpaw.consigliere.data.MemoryProfileStore(base), asOf, base, simulation = true).also {
            it.currentBook = currentBook?.takeIf { cached -> cached.first === base }
        }

    /**
     * Снимок варианта для сравнения очередей целей (`B-815`): тот же `FinanceBook`, но расчёт
     * в фоне и через состояние, а не из экрана. Профиль варианта не сохраняется и не меняет текущий.
     */
    internal suspend fun scenarioSnapshot(next: Profile): FinanceSnapshot? =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            runCatching { FinanceBook.calculate(next, asOf).full }.getOrNull()
        }

    internal fun applyScenario(base: Profile, draft: AppState): SaveOutcome {
        if (profile !== base || !draft.simulation) return SaveOutcome.Failed("Профиль изменился. Откройте расчёт заново.")
        val next = draft.profile ?: return SaveOutcome.Failed("Нет данных")
        val prepared = draft.currentBook?.takeIf { it.first === next && !it.second.full.blocked }
            ?: return SaveOutcome.Failed("Дождитесь расчёта")
        val clean = next.copy(mainChanges = base.mainChanges)
        previewBook = clean to prepared.second
        return editAs("Что, если?") { clean }
    }

    private var currentBook: Pair<Profile, FinanceBook>? = null
    private var previewBook: Pair<Profile, FinanceBook>? = null
    private var planProfile: Profile? = null
    /** Меняется после фонового прогрева полного плана: экраны видят готовый снимок и перерисовываются. */
    private var planReadyEpoch by mutableStateOf(0)

    /** Последнее сравнение досрочки и профиль, для которого оно посчитано. */
    private var prepayCompareCache: Pair<Profile, FinancePrepayCompare?>? = null

    /** Одна книга на дату. У короткого списка и полного плана общие строки. */
    private fun bookFor(p: Profile): FinanceBook {
        currentBook?.let { if (it.first === p) return it.second }
        val fresh = previewBook?.takeIf { it.first === p }?.second ?: FinanceBook.calculate(p, asOf)
        if (profile === p) {
            currentBook = p to fresh
            if (previewBook?.first === p) previewBook = null
        }
        return fresh
    }

    private fun snapshotFor(p: Profile): FinanceSnapshot = bookFor(p).overview
    val financeSnapshot: FinanceSnapshot? get() = profile?.let { snapshotFor(it) }

    fun previewSnapshot(next: Profile): FinanceSnapshot? = runCatching {
        val book = bookFor(next)
        if (profile !== next) previewBook = next to book
        book.overview
    }.getOrNull()

    /** В фоне только расчёт неизменяемых данных. Публикация результата и сохранение идут на экране. */
    internal suspend fun preparePreview(base: Profile, next: Profile): FinanceSnapshot? {
        if (profile !== base) return null
        val current = currentBook?.takeIf { it.first === base }?.second
        val prepared = previewBook?.takeIf { it.first === next }?.second
        val (before, after) = try {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                val old = current ?: FinanceBook.calculate(base, asOf)
                val fresh = prepared ?: FinanceBook.calculate(next, asOf)
                old.overview
                fresh.overview
                old to fresh
            }
        } catch (cancel: kotlinx.coroutines.CancellationException) {
            throw cancel
        } catch (_: Exception) {
            return null
        }
        if (profile !== base) return null
        currentBook = base to before
        previewBook = next to after
        return after.overview
    }

    fun previewPlan(next: Profile): FinanceSnapshot {
        val book = bookFor(next)
        if (profile !== next) previewBook = next to book
        return book.full
    }

    val financePlanSnapshot: FinanceSnapshot?
        get() {
            val p = profile ?: return null
            val result = bookFor(p).full
            if (profile === p) planProfile = p
            return result
        }

    val financePlanReady: FinanceSnapshot?
        get() {
            planReadyEpoch
            val p = profile ?: return null
            if (p !== planProfile) return null
            return currentBook?.takeIf { it.first === p }?.second?.full
        }

    /**
     * Готовое сравнение досрочки для текущего профиля или null, пока его не посчитал фоновый
     * прогрев: «План» не запускает второй тяжёлый расчёт на главном потоке.
     */
    val prepayCompareReady: FinancePrepayCompare?
        get() {
            planReadyEpoch
            val p = profile ?: return null
            val kept = prepayCompareCache
            return if (kept != null && kept.first === p) kept.second else null
        }

    /** Отмечает, что фоновый прогрев положил свежий план и сравнение; вызывается на главном потоке. */
    fun markPlanReady() {
        planReadyEpoch++
    }

    /**
     * Сравнение досрочки для листа «Досрочка»: один расчёт на профиль, как и [financeSnapshot].
     * Числа даёт чистый FinanceEngine на горизонте двадцать лет; при заблокированном снимке,
     * без кредитов и при несходящемся варианте возвращается null, а не подставные числа.
     * Считается лениво и запоминается, поэтому повторные чтения при перерисовке не запускают
     * второй расчёт. После правки профиля (новый объект) сравнение считается заново.
     */
    val prepayCompare: FinancePrepayCompare?
        get() {
            val p = profile ?: return null
            val kept = prepayCompareCache
            if (kept != null && kept.first === p) return kept.second
            val base = snapshotFor(p)
            val fresh = if (base.blocked || p.loans.isEmpty()) null else financePrepayCompare(p, asOf)
            prepayCompareCache = p to fresh
            return fresh
        }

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

    /** Показать учебный обзор ещё раз: открыть пример, если нужно, и начать с первого шага. */
    fun replayTour() {
        if (!demoMode) openDemo()
        if (!demoMode) return
        tourStep = 0
        tab = Tab.MONEY
    }

    /** Профиль, который был до примера: возвращаем его при выходе. */
    private var beforeDemo: Profile? = null

    /** Устойчивые ключи вариантов диспетчера, уже выбранных человеком в этом сеансе. */
    var financeDispatchChosen: Set<String> by mutableStateOf(emptySet())
        private set

    /**
     * ID напоминаний, закрытых человеком. Это только память экрана: закрытие ничего не платит
     * и не пишется в профиль, как и [FinanceDispatcher.dismissReminder].
     */
    var financeDispatchDismissedReminders: Set<String> by mutableStateOf(emptySet())
        private set

    /**
     * Диспетчер переводов 0.9 на текущий день (`B-755`): вход моста и его результат.
     *
     * Считается из того же [engine], что и весь экран, и пересчитывается после каждой правки
     * профиля: записанный перевод возвращается в план мостом как `planned:<OpId>` и убирает
     * закрытую им нужду. null значит, что мост недоступен (нет проверяемых счетов или
     * отрицательный остаток): экран тогда остаётся на старых карточках нехватки.
     */
    private val financeDispatchSnapshot: FinanceDispatchSnapshot? by derivedStateOf {
        val p = profile ?: return@derivedStateOf null
        val snapshot = snapshotFor(p)
        val base = com.wolfpaw.consigliere.core.finance.financeDispatchPlanFromSnapshot(p, snapshot, asOf)
            ?: return@derivedStateOf null
        if (base.accounts.any { it.opening.v < 0L }) return@derivedStateOf null
        val plan = base.copy(
            dismissedReminders = base.dismissedReminders + financeDispatchDismissedReminders,
        )
        val result = try {
            FinanceDispatcher.evaluate(plan)
        } catch (error: IllegalArgumentException) {
            return@derivedStateOf null
        }
        FinanceDispatchSnapshot(plan, result)
    }

    /** План диспетчера на сегодня. null значит, что мост недоступен. */
    val financeDispatchPlan: FinanceDispatchPlan? get() = financeDispatchSnapshot?.plan

    /** Результат диспетчера на сегодня. null значит, что мост недоступен. */
    val financeDispatchResult: FinanceDispatchResult? get() = financeDispatchSnapshot?.result

    /**
     * «Перенести перевод» раньше срока по варианту [FinanceOptionStatus.MOVE_EARLIER].
     *
     * Меняется дата той же записи [OpKind.TRANSFER] с ID `planned:<OpId>`: второй экземпляр
     * не создаётся. Переводы, рассчитанные движком без записи профиля (серии, остаток),
     * не переносятся: у них нет OpId, а менять только память и терять перенос при пересчёте
     * нельзя. Ошибка проверки или записи оставляет профиль прежним.
     */
    fun financeMoveEarlier(option: FinanceTransferOption): SaveOutcome {
        val today = financeDispatchSnapshot
            ?: return SaveOutcome.Failed("Диспетчер не рассчитан: нет проверяемых счетов")
        if (option.status != FinanceOptionStatus.MOVE_EARLIER || option !in today.result.options) {
            return SaveOutcome.Failed("Вариант не из текущего расчёта: обновите план")
        }
        val key = financeDispatchOptionKey(option)
        if (key in financeDispatchChosen) return SaveOutcome.Failed("Этот перенос уже выполнен")
        val transferId = option.transferId
            ?: return SaveOutcome.Failed("У переноса нет идентификатора перевода")
        val raw = transferId.value
        val opId = if (raw.startsWith("planned:")) raw.removePrefix("planned:") else ""
        if (opId.isBlank()) {
            return SaveOutcome.Failed("Перевод задан расчётом, а не записью: перенести его здесь нельзя")
        }
        val p = profile ?: return SaveOutcome.Failed("профиля нет")
        if (p.ops.none { it.id.v == opId && it.kind == OpKind.TRANSFER }) {
            return SaveOutcome.Failed("Запись перевода не найдена: обновите план")
        }
        try {
            FinanceDispatcher.moveEarlier(today.plan, transferId, option.date)
        } catch (error: IllegalArgumentException) {
            return SaveOutcome.Failed(error.message ?: "Перенос не проходит проверку")
        }
        val outcome = editAs("перенос перевода") { current ->
            current.copy(
                ops = current.ops.map { if (it.id.v == opId) it.copy(date = option.date) else it },
            )
        }
        if (outcome !is SaveOutcome.Failed) financeDispatchChosen = financeDispatchChosen + key
        return outcome
    }

    /**
     * Закрыть напоминание диспетчера. Меняется только список закрытых ID в памяти:
     * оплата не проводится и профиль не пишется, как и [FinanceDispatcher.dismissReminder].
     */
    fun financeDismissReminder(reminderId: String): SaveOutcome {
        val today = financeDispatchSnapshot
            ?: return SaveOutcome.Failed("Диспетчер не рассчитан: нет проверяемых счетов")
        if (today.result.reminders.none { it.id == reminderId }) {
            return SaveOutcome.Failed("Напоминание уже неактуально")
        }
        val plan = FinanceDispatcher.dismissReminder(today.plan, reminderId)
        financeDispatchDismissedReminders = plan.dismissedReminders
        return SaveOutcome.Saved
    }

    /**
     * Запись профиля: в копию, если профиль прочитан из неё, иначе в основной файл.
     * Подменять основной файл копией без согласия человека нельзя (`B-158`).
     */
    private fun persist(p: Profile): SaveOutcome {
        val copy = backupSource
        if (copy != null) {
            return when (val problem = store.saveToBackup(copy, p, asOf.toString())) {
                null -> SaveOutcome.Saved
                else -> SaveOutcome.Failed(problem)
            }
        }
        val outcome = store.saveOutcome(p, asOf.toString())
        // Виджет читает основной файл: записанный профиль меняет числа на столе сразу,
        // а не при следующем открытии приложения (`B-502`). Замечание о копии не отказ:
        // профиль записан, и виджет обновляется.
        if (outcome !is SaveOutcome.Failed) onSaved()
        return outcome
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
        incomingProfileProblem(p, asOf)?.let { return "Копия не заменит основной профиль. " + it }
        when (val outcome = store.promoteBackupOutcome(copy, p, asOf.toString())) {
            is SaveOutcome.Failed -> return outcome.message
            else -> {
                applySaveMessage(outcome)
                // Копия стала основным файлом: виджет читает его и показывает те же числа (`B-502`).
                onSaved()
            }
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
    fun update(p: Profile): SaveOutcome = editAs(null) { p }

    private fun saveChecked(p: Profile): SaveOutcome {
        val old = profile
        if (demoMode) {
            profile = p
            saveError = null
            return SaveOutcome.Saved
        }
        val outcome = persist(p)
        if (outcome is SaveOutcome.Failed) {
            saveError = outcome.message
            return outcome
        }
        if (old != null && old != p && !simulation) {
            lastEdit = old to p
            summaryKey()?.let { id ->
                runCatching { localHistory?.record(id, old, p, asOf, undoingRevision) }
                    .onFailure { archiveNotice = "Правка записана, но не попала в журнал." }
            }
        }
        profile = p
        applySaveMessage(outcome)
        return outcome
    }

    /**
     * Учебные подсказки прочитаны в примере. Пример каждый раз собирается заново, поэтому отметка
     * переживает выход и повторный вход: иначе подсказки возвращались бы после каждого «Начать своё».
     */
    private var demoTipsSeen: Boolean = false

    /** После смены профиля не тащим выбранный месяц, период и отмену чужой записи. */
    private fun resetMoneyView() {
        monthShift = 0
        moneyPart = null
        moneyPastOpen = false
        moneyUndo = null
        financeDispatchChosen = emptySet()
        financeDispatchDismissedReminders = emptySet()
    }

    /** Открыть учебный пример: выдуманные данные, настоящий профиль остаётся на диске. */
    fun openDemo() {
        if (!demoMode) beforeDemo = profile
        // Пример начинается с первого дня текущего месяца: так видны все платежи месяца,
        // а не только те, что остались после сегодняшнего дня.
        // Подсказки могли быть прочитаны в прошлый раз: отметка живёт и в настоящем профиле.
        val seen = demoTipsSeen || beforeDemo?.tipsSeen == true
        // Пример для 1.0: те же условия, но счёт работы и цели привязаны к карте, иначе доход
        // остаётся общей суммой и счета уходят в минус. Числа плана те же.
        profile = com.wolfpaw.consigliere.core.demo.trainingProfileBound(asOf.ym.first).copy(tipsSeen = seen)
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
        resetMoneyView()
        // Учебный проход пишет свой черновик: свой ввод человека пример не подменяет.
        WizardDraftStore.bind(drafts, DraftSlot.DEMO, draftStamp)
    }

    /** Выйти из примера: вернуть настоящий профиль и открыть мастер, если его ещё нет. */
    fun exitDemo() {
        profile = beforeDemo
        demoMode = false
        tourStep = -1
        wizardOpen = beforeDemo == null
        beforeDemo = null
        // Возвращаемся к своему черновику, учебный остался в своём файле.
        if (!simulation) WizardDraftStore.bind(drafts, DraftSlot.OWN, draftStamp)
        resetMoneyView()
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
            }
            applySaveMessage(outcome)
        }
    }

    /**
     * Любая правка профиля через одно место: экраны не правят файл сами и не создают свои копии профиля.
     * Если профиля ещё нет, правка ничего не делает: сначала мастер.
     */
    internal fun markToday(id: String, posted: Boolean) {
        val p = profile ?: return
        val changed = p.withPostings(asOf, mapOf(id to posted))
        // Только положение строки. Денежная книга, в том числе сделанная сверка, прежняя.
        previewBook = changed to bookFor(p)
        update(changed)
    }

    internal fun toggleFeed(item: PostingTarget, posted: Boolean) {
        if (item.date > asOf) return
        if (item.date == asOf) return markToday(item.id, !posted)
        val p = profile ?: return
        val next = runCatching { p.togglePosting(item, asOf) }.getOrNull()
        val snapshot = next?.let { runCatching { previewPlan(it) }.getOrNull() }
        val present = when {
            snapshot == null || snapshot.blocked -> false
            item.flow == null -> next.ops.any { "op:" + it.id.v == item.id && it.date == asOf }
            else -> snapshot.calendar.on(asOf).any { it.ref == item.id } ||
                snapshot.seriesEntries.any { it.date == asOf && it.ref == item.id }
        }
        if (!present || next == null) {
            saveError = "Не удалось перенести «" + item.title + "» на сегодня. Дата осталась прежней. Откройте операцию и проверьте её условия."
            return
        }
        editAs("перенос на сегодня") { next }
    }

    fun edit(block: (Profile) -> Profile): SaveOutcome = editAs("правка", block)

    /** Правка с причиной для журнала главного числа (B-609): было, стало и почему. */
    /** После подготовки до edit нет точки приостановки, расчёт относится ровно к этому объекту. */
    internal suspend fun editPrepared(base: Profile, next: Profile, undo: Boolean = false): SaveOutcome {
        val stale = "Профиль изменился. Откройте запись заново."
        if (profile !== base) return rejectEdit(stale)
        if (next == base) return SaveOutcome.Saved
        val preview = preparePreview(base, next)
        if (profile !== base) return rejectEdit(stale)
        if (preview == null || previewBook?.first !== next || currentBook?.first !== base) {
            return rejectEdit("Не удалось рассчитать изменения. Проверьте данные и повторите.")
        }
        undoingRevision = undo
        return try { edit { next } } finally { undoingRevision = false }
    }

    private fun editAs(reason: String?, block: (Profile) -> Profile): SaveOutcome {
        val p = profile ?: return SaveOutcome.Failed("профиля нет")
        val checked = try {
            val next = block(p)
            if (next != p) {
                p.seriesHistoryProblem(next, asOf)?.let { return rejectEdit(it) }
                accountChangeProblem(p, next, asOf)?.let { return rejectEdit(it) }
                val previous = bookFor(p).full
                val proposed = previewPlan(next)
                if (!proposed.blocked) {
                    next.seriesOpeningProblem(proposed, p, previous)?.let { return rejectEdit(it) }
                    next.goalSourceProblem(proposed, p, previous, asOf)?.let { return rejectEdit(it) }
                    next.loanSourceProblem(proposed, p, previous, asOf)?.let { return rejectEdit(it) }
                }
                if (!previous.blocked && !proposed.blocked && proposed.months.size < previous.months.size) {
                    return rejectEdit("После правки прогноз стал короче. Проверьте даты и условия платежей.")
                }
                if (proposed.blocked) {
                    // Уже известные ошибки можно устранять по одной. Новые до записи не допускаем.
                    val remaining = previous.gaps.filter { it.blocking }.toMutableList()
                    val issue = proposed.gaps.firstOrNull { it.blocking && !remaining.remove(it) }
                    if (issue != null) {
                        val link = com.wolfpaw.consigliere.ui.screens.data.issueLink(next, issue)
                        return rejectEdit(link.label + ". " + link.hint)
                    }
                    if (!previous.blocked) return rejectEdit("Проверьте параметры плана.")
                }
            }
            if (reason == null) next else recordMainChange(p, next, reason)
        } catch (error: IllegalArgumentException) {
            return rejectEdit("Проверьте введённые значения.")
        } catch (error: ArithmeticException) {
            return rejectEdit("Проверьте суммы в плане.")
        } catch (error: IllegalStateException) {
            return rejectEdit("Не удалось рассчитать изменения. Проверьте счета и платежи.")
        }
        return saveChecked(checked)
    }

    private fun rejectEdit(reason: String): SaveOutcome.Failed {
        val message = "Изменение не сохранено. " + reason
        notice = message
        return SaveOutcome.Failed(message)
    }

    /**
     * Главное число месяца: остаток бюджета чистого снимка ([FinanceSnapshot.remaining], это
     * cap минус уже занятое). У заблокированного снимка его нет: null, а не ноль и не старый расчёт.
     */
    private fun mainNumber(p: Profile): com.wolfpaw.consigliere.core.Kop? = snapshotFor(p).monthForPurchases

    private fun recordMainChange(old: Profile, next: Profile, reason: String): Profile {
        if (old == next) return next
        val was = mainNumber(old) ?: return next
        val proposed = bookFor(next)
        previewBook = next to proposed
        val became = proposed.overview.monthForPurchases ?: return next
        if (was == became) return next
        val change = com.wolfpaw.consigliere.core.model.MainChange(asOf, was, became, reason)
        return next.copy(mainChanges = (next.mainChanges + change).takeLast(20)).also {
            previewBook = it to proposed
        }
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
        transfers: Map<Int, AccountId> = emptyMap(),
    ): StatementImportResult? {
        val p = profile ?: return null
        val outcome = com.wolfpaw.consigliere.core.imports.importStatement(
            profile = p,
            text = text,
            options = options,
            account = account,
            recordedAt = asOf,
            keepDisputed = keepDisputed,
            transfers = transfers,
        )
        // Отказ записи не отменяет профиль в памяти, но и не становится успехом (`B-726`).
        val save = if (outcome.written > 0) editAs("импорт выписки") { outcome.profile } else SaveOutcome.Saved
        return StatementImportResult(outcome, save)
    }

    /**
     * Снимки закрытых частей, которые надо дописать (HISTORY раздел 2). Считаются в фоне:
     * на главном потоке это лишние секунды, а результат нужен один раз за запуск.
     */
    fun pendingClosedPartsNow(): List<com.wolfpaw.consigliere.core.model.ClosedPart> {
        val p = profile ?: return emptyList()
        val snapshot = snapshotFor(p)
        return com.wolfpaw.consigliere.core.finance.financePendingClosedParts(p, snapshot, asOf)
    }

    internal var localHistory: com.wolfpaw.consigliere.data.LocalHistory? = null
    private var undoingRevision = false
    internal var archiveNotice by mutableStateOf<String?>(null)
    internal var summaryStore: SummaryStore? = null
    private var startupBook: StartupBook? = null

    internal fun beginStartup(): StartupBook? {
        val p = profile ?: return null
        val id = summaryKey() ?: return null
        if (currentBook?.first === p) return null
        return StartupBook(id, p, asOf).also { startupBook = it }
    }

    /** Вызывается под startupLock, в том числе при пересоздании окна. */
    internal fun startupSnapshot(base: Profile): FinanceSnapshot? {
        val shared = startupBook
        if (shared != null && profile === base && currentBook?.first !== base) {
            val result = shared.matching(profileId, base, asOf)
            if (result != null && profile === base) currentBook = base to result
        }
        startupBook = null
        return if (profile === base) snapshotFor(base) else null
    }

    internal val startupLock = kotlinx.coroutines.sync.Mutex()

    internal class PreparedClosures(val base: Profile, val next: Profile, val book: FinanceBook?)

    /** Вызывается в фоне. Не публикует черновик, пока окно не подтвердит актуальность профиля. */
    internal fun prepareClosures(base: Profile, snapshot: FinanceSnapshot?): PreparedClosures {
        if (snapshot == null || profile !== base) return PreparedClosures(base, base, null)
        val pending = com.wolfpaw.consigliere.core.finance.financePendingClosedParts(base, snapshot, asOf)
        if (pending.isEmpty()) return PreparedClosures(base, base, null)
        val next = base.withNewClosures(pending)
        if (next === base) return PreparedClosures(base, base, null)
        val book = try {
            FinanceBook.calculate(next, asOf).also { it.overview }
        } catch (cancel: kotlinx.coroutines.CancellationException) {
            throw cancel
        } catch (_: Exception) {
            null
        }
        return PreparedClosures(base, next, book)
    }

    /** На главном потоке остаются проверка актуальности и штатное сохранение без записи в журнал правок. */
    internal fun applyClosedParts(prepared: PreparedClosures, computedFor: Profile) {
        if (profile !== computedFor || prepared.base !== computedFor || prepared.next === computedFor) return
        val book = prepared.book
        if (book == null || currentBook?.first !== computedFor) {
            notice = "Не удалось пересчитать закрытые периоды. Данные не изменены."
            return
        }
        previewBook = prepared.next to book
        update(prepared.next)
    }

    /**
     * Записывает снимки закрытых частей. Снимок держит лимит закрытой части; переноса экономии
     * и перерасхода между частями нет (B-603), но план пересчитывается, чтобы снимок увидели экраны.
     *
     * [computedFor] это профиль, по которому снимки посчитали в фоне. Если с тех пор профиль
     * изменили (U04: человек поменял сумму, пока шёл расчёт),
     * устаревший ответ не пишется: снимки считаются заново по текущему профилю.
     * Без [computedFor] снимки принимаются как есть, как и раньше.
     */
    fun applyClosedParts(
        parts: List<com.wolfpaw.consigliere.core.model.ClosedPart>,
        computedFor: Profile? = null,
    ) {
        val p = profile ?: return
        val fresh = if (computedFor != null && computedFor != p) pendingClosedPartsNow() else parts
        if (fresh.isEmpty()) return
        val next = p.withNewClosures(fresh)
        if (next !== p) update(next)
    }

    /** Перечитать профиль с диска: нужно после импорта файла. */
    fun reload() {
        when (val r = store.load()) {
            is LoadResult.Ok -> {
                val migrated = r.profile.prepayNotGoal()
                // Режим копии следует за тем, откуда прочитан профиль: основной файл даёт null,
                // и после импорта, восстановления или открытия другого профиля записи снова идут
                // в основной файл, а не в старую копию (`B-630`).
                backupSource = r.backupName
                // Счёт «Наличные» есть всегда (слова владельца 05.12, `B-314`). В памяти он появляется
                // сразу, а на диск попадёт при первой правке: одно открытие файл не переписывает.
                profile = migrated.withCashAccount()
                // Подпись и номер пришли из файла вместе с данными (`B-727`): иначе после импорта
                // переименование и открытие идут по старому имени и задевают одноимённый чужой файл.
                profileName = r.profileName.ifBlank { MAIN_PROFILE }
                profileId = r.profileId.ifBlank { store.currentProfileId() }
                // Профиль перечитан (импорт, переключение, успешный перенос): старый план миграции
                // к нему уже не относится, а сообщения прошлого запуска больше не про этот файл.
                clearFinanceMigrationMark()
                saveError = null
                loadError = null
                loadNewerVersion = null
                introOpen = false
                wizardOpen = false
                resetMoneyView()
                if (migrated != r.profile) update(migrated.withCashAccount())
            }
            else -> Unit
        }
    }

    /** «Повторить» в строке состояния: пишет текущий профиль ещё раз, не меняя его. */
    fun retrySave() {
        val p = profile ?: return
        applySaveMessage(persist(p))
    }

    /**
     * Прочитать план явной миграции 0.9 для открытого каталога. Только чтение: файлы не меняются,
     * запись не идёт. Вызывается кнопкой в настройках, сам из load не запускается.
     */
    fun readFinanceMigrationPlan(): FinanceMigration.Plan? {
        val host = store as? FinanceMigrationStore ?: return null
        val plan = try {
            host.financeMigrationPlan()
        } catch (e: Exception) {
            financeMigrationPlan = null
            financeMigrationError = "Не удалось проверить формат файла: ${e.message ?: "ошибка чтения"}"
            return null
        }
        financeMigrationPlan = plan
        financeMigrationMessage = null
        return plan
    }

    /**
     * Явное действие владельца: перенести профиль на 0.9. Снимок, запись и откат делает
     * [FinanceMigrationStore.migrateFinance]. Успех перечитывает профиль с диска и обновляет план;
     * ошибка показывается в [financeMigrationError], а профиль в памяти остаётся прежним.
     * Возвращает итог миграции или null, если запуск не состоялся.
     */
    fun migrateFinance(): FinanceMigration.Outcome? {
        val host = store as? FinanceMigrationStore
        if (host == null) {
            financeMigrationError = "В этом хранилище нельзя обновить формат файла"
            return null
        }
        if (financeMigrationBusy) return null
        if (demoMode) {
            financeMigrationError = "Откройте свой профиль для обновления формата"
            return null
        }
        if (backupSource != null) {
            financeMigrationError = "Открыта копия профиля: перенос доступен только основному профилю"
            return null
        }
        if (profile == null) {
            financeMigrationError = "Профиль ещё не открыт"
            return null
        }
        financeMigrationError = null
        financeMigrationMessage = null
        financeMigrationBusy = true
        var outcome: FinanceMigration.Outcome? = null
        var thrown: String? = null
        try {
            outcome = host.migrateFinance()
        } catch (e: Exception) {
            thrown = e.message ?: "ошибка"
        } finally {
            financeMigrationBusy = false
        }
        val result = outcome
        if (result == null) {
            financeMigrationError = "Обновить формат профиля не удалось: $thrown"
            return null
        }
        if (result.error != null) {
            // Файлы вернул снимок (или миграция не начиналась), а память не трогаем: она прежняя.
            financeMigrationError = result.error
            financeMigrationPlan = try {
                host.financeMigrationPlan()
            } catch (e: Exception) {
                financeMigrationPlan
            }
            return result
        }
        if (result.written) {
            reload()
            onSaved()
        }
        financeMigrationPlan = result.finalPlan ?: try {
            host.financeMigrationPlan()
        } catch (e: Exception) {
            null
        }
        financeMigrationMessage = if (result.written) {
            "Профиль перенесён на схему ${result.finalPlan?.sourceSchema ?: FinanceMigration.TARGET_SCHEMA}"
        } else {
            "Перенос не нужен: профиль уже на схеме " +
                "${result.finalPlan?.sourceSchema ?: result.plan.sourceSchema ?: FinanceMigration.TARGET_SCHEMA}"
        }
        result.warning?.let { notice = it }
        return result
    }

    /** Сменился профиль на диске: старый план миграции к нему уже не относится. */
    private fun clearFinanceMigrationMark() {
        financeMigrationPlan = null
        financeMigrationError = null
        financeMigrationMessage = null
    }

    /** Резервные копии для экрана ошибки и раздела «Данные»: имя и время. */
    fun backups(): List<BackupInfo> = store.backups()

    /** Другие профили рядом с основным (`B-231`): имя файла и подпись. */
    fun profiles(): List<ProfileEntry> = store.profiles()

    /**
     * Профили папки без снимка открытого профиля.
     *
     * После «Открыть» выбранная копия остаётся файлом в папке, а данные её же лежат в основном файле
     * под тем же номером: такая строка повторила бы верхнюю строку «открыт». Отбор идёт по номеру
     * профиля, а не по имени: другой профиль с тем же именем (файлы прежних версий) остаётся видимым
     * и открывается (`B-518`).
     */
    fun otherProfiles(): List<ProfileEntry> {
        val open = profileId
        return profiles().filter { open.isBlank() || it.id != open }
    }

    /** Переименовать профиль в папке профилей. Основной файл не трогается. */
    fun renameProfile(from: String, to: String): String? = store.renameProfile(from, to)

    /** Удалить профиль из папки профилей. Основной файл не трогается. */
    fun deleteProfile(name: String): String? {
        val history = localHistory
        val id = if (history == null) null else otherProfiles().firstOrNull { it.name == name }?.id
        val result = store.deleteProfile(name)
        if (result == null && !id.isNullOrBlank() && id != profileId) history?.forget(id)
        return result
    }

    /**
     * Переименовать профиль, который сейчас открыт. Если он уже сохранён отдельным файлом,
     * файл переименовывается; если нет, меняется только имя рабочей базы.
     */
    fun renameCurrentProfile(name: String): String? {
        val next = name.trim()
        if (next.isEmpty()) return "Введите имя профиля"
        if (next == profileName) return null
        val entries = store.profiles()
        val own = entries.singleOrNull { profileId.isNotBlank() && it.id == profileId }
        if (entries.any { it != own && (it.fileName.equals(next, true) || it.name.equals(next, true)) }) {
            return "Профиль с таким именем уже есть. Выберите другое имя."
        }
        val original = own?.fileName
        if (original != null) store.renameProfile(original, next)?.let { return it }
        // Имя хранится в самом файле: после перезапуска открыт тот же профиль, а не «Основной».
        // В памяти имя меняется только после успешной записи (`B-469`).
        store.adopt(profileId, next)
        profile?.let { persist(it) }?.let { outcome ->
            if (outcome is SaveOutcome.Failed) {
                store.adopt(profileId, profileName)
                val rollback = original?.let { store.renameProfile(next, it) }
                val message = if (rollback == null) outcome.message else outcome.message + " " + rollback
                saveError = message
                return message
            }
            applySaveMessage(outcome)
        }
        profileName = next
        profileId = store.currentProfileId()
        // Отдельного файла профиля может не быть: тогда переименован основной, и это успех.
        return null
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
     * Имя для копии текущего профиля: свободное, «Основной 2» после занятого «Основной» (`B-518`).
     * Имя открытого профиля тоже занято: копия с тем же именем неотличима от него в списке.
     */
    fun freeCopyName(): String = store.freeProfileName(setOf(profileName))

    /**
     * Сохранить текущий профиль копией под свободным именем. null значит записано.
     * Замены одноимённого файла здесь быть не может: имя выбирается из свободных.
     */
    fun saveProfileCopy(): String? {
        val p = profile ?: return "профиля нет"
        return store.saveAs(freeCopyName(), p, asOf.toString())
    }

    /**
     * Открыть другой профиль основным: выбранный файл читается и пишется на место основного.
     * Возвращает null при успехе, иначе причину.
     */
    fun openProfile(name: String): String? {
        // Сначала читаем выбранный профиль в память и только потом пишем текущий. Имена профилей
        // не уникальны: «новый профиль с нуля» получает то же имя, что и прежний, а его копия лежит
        // в файле с тем же именем. Запись текущего до чтения уничтожила бы эту копию (`B-515`).
        val loaded = when (val r = store.peekProfile(name)) {
            is LoadResult.Ok -> r
            is LoadResult.Failed -> return r.reason
            else -> return "профиль $name пуст"
        }
        incomingProfileProblem(loaded.profile, asOf)?.let { return "Профиль не открыт. " + it }
        // Теперь текущий можно сохранить в его файл: данные выбранного уже в памяти. Отказ записи
        // останавливает переключение: иначе несохранённые данные остались бы только в памяти,
        // а открытым стал бы другой профиль.
        val current = profile
        if (current != null) {
            // Название внутри файла может совпадать у разных профилей. Заменяем только свой снимок.
            val entries = store.profiles()
            val own = entries.singleOrNull { profileId.isNotBlank() && it.id == profileId }
            val occupied = name.equals(profileName, true) || entries.any { it.fileName.equals(profileName, true) }
            val problem = when {
                own != null && !own.fileName.equals(name, true) ->
                    store.saveAs(own.fileName, current, asOf.toString(), replace = true)
                occupied -> saveProfileCopy()
                else -> store.saveAs(profileName, current, asOf.toString())
            }
            if (problem != null) {
                saveError = problem
                return problem
            }
        }
        // Номер и подпись едут с данными: следующий файл основного профиля будет уже этим профилем.
        // Для старого файла без номера хранилище создаст новый при записи.
        val id = loaded.profileId
        store.adopt(id, name)
        when (val outcome = store.saveOutcome(loaded.profile, asOf.toString())) {
            is SaveOutcome.Failed -> {
                store.adopt(profileId, profileName)
                return outcome.message
            }
            // Замечание о копии не отказ: профиль записан, и память должна перечитаться с диска.
            else -> {
                applySaveMessage(outcome)
                // Выбранный профиль лёг в основной файл: виджет показывает его числа (`B-502`).
                onSaved()
            }
        }
        profileName = name
        profileId = store.currentProfileId().ifBlank { id }
        reload()
        return null
    }

    /**
     * Восстановление из копии. Возвращает текст ошибки или null.
     * Копия заменяет всё, поэтому экран ошибки после удачи сменяется главным экраном.
     */
    /** Что лежит в копии: показывается до восстановления, ничего не меняя. */
    fun peekBackup(name: String): LoadResult = store.peek(name)

    fun restoreBackup(name: String): String? {
        val candidate = store.peek(name)
        if (candidate is LoadResult.Failed) return candidate.reason
        if (candidate !is LoadResult.Ok) return "Не удалось прочитать копию."
        incomingProfileProblem(candidate.profile, asOf)?.let { return "Копия не восстановлена. " + it }
        // Файл более новой схемы откладывается рядом после подтверждения: иначе запись копии запрещена (`B-470`).
        store.setAsideNewer()?.let { return it }
        return when (val r = store.restore(name)) {
            is LoadResult.Ok -> {
                // Копия стала основным файлом: режим копии снимается сразу, иначе следующая правка
                // ушла бы в старую копию и пропала бы после перезапуска (`B-630`).
                backupSource = null
                val migrated = r.profile.prepayNotGoal()
                profile = migrated.withCashAccount()
                // Копия приносит свою подпись и номер: восстановленный чужой снимок не становится
                // двойником под текущим именем (`B-729`).
                profileName = r.profileName.ifBlank { profileName }
                profileId = r.profileId.ifBlank { store.currentProfileId().ifBlank { profileId } }
                clearFinanceMigrationMark()
                // Замечание после записи (дневная копия) это не отказ: профиль уже восстановлен,
                // но человеку сказать надо, иначе он не узнает, что копии дня нет (`B-467`).
                saveError = r.notice
                loadError = null
                loadNewerVersion = null
                wizardOpen = false
                tab = Tab.MONEY
                resetMoneyView()
                // Миграция сама запишет профиль и обновит виджет; без неё файл уже заменён копией.
                if (migrated != r.profile) update(migrated.withCashAccount()) else onSaved()
                null
            }
            is LoadResult.Failed -> {
                store.adopt(profileId, profileName)
                r.reason
            }
            LoadResult.Empty -> "копия пуста"
        }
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
        val ready = p.prepayNotGoal().withCashAccount()
        incomingProfileProblem(ready, asOf)?.let { return it }
        // Новый профиль это новая база: номер прежнего ему не достаётся, имя выбирается из свободных.
        // Прежний профиль к этому времени уже сохранён копией под своим именем, поэтому обычно
        // свободно именно «Основной» (`B-518`).
        val name = store.freeProfileName()
        store.adopt("", name)
        val outcome = persist(ready)
        if (outcome is SaveOutcome.Failed) {
            store.adopt(profileId, profileName)
            saveError = outcome.message
            return outcome.message
        }
        lastEdit = null
        profile = ready
        applySaveMessage(outcome)
        // Имя выбрано до записи: в файле оно уже лежит вместе с данными.
        profileName = name
        profileId = store.currentProfileId()
        wizardOpen = false
        // Профиль появился: знакомство больше не показывается, видны обычные вкладки.
        introOpen = false
        tab = Tab.MONEY
        resetMoneyView()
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

    /**
     * «Начать заново» на экране ошибки чтения: профиля нет, мастер начинается с первого шага.
     * Файл более новой схемы перед этим откладывается рядом под именем `profile.json.newer` (`B-470`).
     */
    fun startFresh(): String? {
        store.setAsideNewer()?.let {
            saveError = it
            return it
        }
        // Имя нового профиля свободное: «Основной», «Основной 2» ... (`B-518`).
        val name = store.freeProfileName()
        profileName = name
        profileId = ""
        store.adopt("", name)
        // Новый профиль это новый основной файл, а не запись в копию, из которой он начат (`B-728`).
        backupSource = null
        profile = null
        loadError = null
        loadNewerVersion = null
        saveError = null
        WizardDraftStore.reset()
        wizardOpen = true
        tab = Tab.MONEY
        return null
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

    /** Ручной ввод за прошлый день по умолчанию относится к уже сверенной истории. */
    fun addOp(op: Op, includedInCheck: Boolean = op.date < asOf): SaveOutcome {
        val reason = when (op.kind) {
            OpKind.SPEND -> "трата"
            OpKind.INCOME -> "доход"
            else -> "запись"
        }
        return editAs(reason) { it.recordEntry(op, includedInCheck) }
    }

    /**
     * Несколько записей одним сохранением: набор правок идёт одним [update], а не N записями файла.
     * Сверка пишет так все остатки сразу (K11).
     */
    fun applyOps(list: List<Op>): SaveOutcome {
        if (list.isEmpty()) return SaveOutcome.Saved
        val reason = when {
            list.all { it.kind == com.wolfpaw.consigliere.core.model.OpKind.SPEND } -> "трата"
            list.all { it.kind == com.wolfpaw.consigliere.core.model.OpKind.INCOME } -> "доход"
            else -> "запись"
        }
        return editAs(reason) { p -> p.copy(ops = p.ops + list) }
    }

    /** Наблюдение остатка: единственное, что меняет факт денег (FIN-SELF-EXECUTING). */
    fun addObservation(observation: Observation): SaveOutcome = applyObservations(listOf(observation))

    /** Все наблюдения сверки одним сохранением: одна сверка это одна запись, а не по строке на счёт. */
    fun applyObservations(list: List<Observation>): SaveOutcome {
        if (list.isEmpty()) return SaveOutcome.Saved
        // Новая запись задним числом это тоже правка прошлого: снимки закрытых частей, которые
        // закончились не раньше самой ранней даты набора, убираются и создадутся заново.
        val since = list.minOf { it.date }
        return editAs("сверка") { p -> p.copy(observations = p.observations + list).forgetSnapshotsSince(since) }
    }

    /** Снимки закрытых частей, задетые правкой на дату [since]: конец не раньше неё. */
    private fun Profile.forgetSnapshotsSince(since: Date): Profile =
        if (closedParts.none { it.end >= since }) this else copy(closedParts = closedParts.filterNot { it.end >= since })

    /**
     * Одна сверка на дату: старый набор этой даты заменяется новым.
     *
     * Слова владельца 12.12: повторная сверка в тот же день затирает прошлое значение, а сохранение
     * подтверждает значения всех счетов на странице. Правка прошлой даты пересчитывает всё после неё,
     * поэтому снимки закрытых частей, которые закончились не раньше этой даты, убираются: при следующем
     * расчёте они создадутся заново по новым числам.
     *
     * [rates] это курсы, введённые в строках валютных счетов (решение владельца 12.12, `B-463`).
     * Они ложатся в историю тем же сохранением, что и остатки: либо записалось всё, либо ничего,
     * иначе сверка могла бы посчитать остаток по курсу, которого нет на диске.
     */
    fun replaceObservations(date: Date, list: List<Observation>, rates: List<Rate> = emptyList()): SaveOutcome {
        if (list.isEmpty()) return SaveOutcome.Saved
        return editAs("сверка") { p ->
            p.copy(
                observations = p.observations.filterNot { it.date == date } + list,
                closedParts = p.closedParts.filterNot { it.end >= date },
            ).withRates(rates)
        }
    }

    /**
     * Правка последнего ввода остатка (B-54). Правит запись по номеру, а не добавляет новую:
     * иначе история остатков росла бы от каждой ошибки в цифре.
     */
    fun replaceObservation(observation: Observation): SaveOutcome =
        editAs("сверка") { p ->
            p.copy(observations = p.observations.map { if (it.id == observation.id) observation else it })
                .forgetSnapshotsSince(observation.date)
        }

    /** Удаление последнего ввода остатка (B-54): факт перестаёт действовать, деньги считаются по операциям. */
    fun removeObservation(id: ObservationId): SaveOutcome =
        editAs("сверка") { p ->
            val gone = p.observations.firstOrNull { it.id == id } ?: return@editAs p
            p.copy(observations = p.observations.filterNot { it.id == id }).forgetSnapshotsSince(gone.date)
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
            onSaved: () -> Unit = {},
        ): AppState = when (val r = store.load()) {
            is LoadResult.Ok -> {
                val migrated = r.profile.prepayNotGoal()
                val state = AppState(
                    store, asOf, migrated.withCashAccount(), notice = r.notice, drafts = drafts,
                    draftStamp = draftStamp, onSaved = onSaved,
                ).also {
                    it.backupSource = r.backupName
                    // Подпись и номер приехали из файла: после перезапуска открыт тот же профиль.
                    it.profileName = r.profileName.ifBlank { MAIN_PROFILE }
                    it.profileId = r.profileId.ifBlank { store.currentProfileId() }
                }
                if (migrated != r.profile) state.update(migrated.withCashAccount())
                state
            }
            is LoadResult.Empty ->
                AppState(
                    store, asOf, null, drafts = drafts, draftStamp = draftStamp, onSaved = onSaved,
                )
            is LoadResult.Failed ->
                AppState(
                    store, asOf, null, loadError = r.reason, newerVersion = r.newerVersion,
                    drafts = drafts, draftStamp = draftStamp, onSaved = onSaved,
                )
        }
    }
}

/** Снимок диспетчера 0.9 на сегодня: вход и его результат для одного расчёта [Engine]. */
private data class FinanceDispatchSnapshot(
    val plan: FinanceDispatchPlan,
    val result: FinanceDispatchResult,
)

/** Вкладки нижней панели: четыре равные кнопки, «Данные» такая же, как остальные. */
enum class Tab(val title: String) {
    MONEY("Деньги"),
    PLAN("План"),
    GOALS("Цели"),
    DATA("Данные"),
}

/** Проверка до замены файла. Расчёт получает те же данные, что и при следующем запуске. */
internal fun incomingProfileProblem(profile: Profile, today: Date): String? {
    val ready = profile.prepayNotGoal().withCashAccount()
    val result = try {
        FinanceBook.calculate(ready, today).full
    } catch (e: IllegalArgumentException) {
        return "Проверьте даты и условия в профиле."
    } catch (e: ArithmeticException) {
        return "Проверьте суммы в профиле."
    } catch (e: IllegalStateException) {
        return "Не удалось рассчитать профиль. Проверьте счета и платежи."
    }
    if (!result.blocked) return null
    val issue = result.gaps.firstOrNull { it.blocking } ?: return "Не удалось рассчитать профиль."
    val link = com.wolfpaw.consigliere.ui.screens.data.issueLink(ready, issue)
    return link.label + ". " + link.hint
}
