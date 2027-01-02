package com.wolfpaw.consigliere.ui.wizard

import androidx.compose.foundation.background
import com.wolfpaw.consigliere.ui.screens.money.dateText
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.model.PaymentKind
import com.wolfpaw.consigliere.core.model.Account
import com.wolfpaw.consigliere.core.model.Profile
import com.wolfpaw.consigliere.data.draft.DraftAccount
import com.wolfpaw.consigliere.data.draft.DraftBill
import com.wolfpaw.consigliere.ui.screens.data.diffPaymentsLine
import com.wolfpaw.consigliere.data.draft.DraftBalance
import com.wolfpaw.consigliere.data.draft.DraftLoan
import com.wolfpaw.consigliere.data.draft.DraftLoanMode
import com.wolfpaw.consigliere.data.draft.WizardDraft
import com.wolfpaw.consigliere.ui.AppState
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitButton
import com.wolfpaw.consigliere.ui.kit.KitCard
import com.wolfpaw.consigliere.ui.kit.KitIcon
import com.wolfpaw.consigliere.ui.kit.KitIconButton
import com.wolfpaw.consigliere.ui.kit.KitIconView
import com.wolfpaw.consigliere.ui.kit.KitLabel
import com.wolfpaw.consigliere.ui.kit.MonthYearStepper
import com.wolfpaw.consigliere.ui.kit.KitText
import com.wolfpaw.consigliere.ui.kit.KitType
import com.wolfpaw.consigliere.ui.kit.KitTitle
import com.wolfpaw.consigliere.ui.kit.accountKinds
import com.wolfpaw.consigliere.ui.kit.accessibleClick
import com.wolfpaw.consigliere.ui.kit.rubText
import com.wolfpaw.consigliere.ui.kit.title
import com.wolfpaw.consigliere.ui.screens.money.CARD_AVAILABLE_LABEL
import com.wolfpaw.consigliere.ui.screens.money.monthTitle

/**
 * Шаги мастера: главный маршрут и шаги ветки.
 *
 * Слова владельца 12.12 (`B-516`): первый шаг это источники дохода и работа, каждая новая работа ведёт
 * по отдельной ветке, после ветки человек возвращается к списку. Поэтому графика, оклада, премий,
 * дат выплат и листка в общем потоке нет: они живут в ветке типа ([branchRoute]). Главный маршрут:
 * список источников, счета, кредиты и итог.
 *
 * Любой шаг проходится пустым: в ветке «Пропустить» закрывает ветку, в главном маршруте раздел.
 * Пустое поле значит «не задано», а не ошибку.
 */
enum class WizardStep(val title: String) {
    INCOMES("Когда и сколько приходит"),
    KIND("Название и тип"),
    SCHEDULE("График работы"),
    SALARY("Оклад и надбавки"),
    RATE("Ставка в час"),
    BONUSES("Премии"),
    PAYDAYS("Даты выплат"),
    WITHHOLDINGS("Расчётный листок"),
    INCOME("Сумма и день"),
    TAX("Ставка налога"),
    PENSION("Пенсия"),
    // Счета спрашиваются до кредитов (решение владельца 30.11, `B-157`): иначе кредит заводится
    // без счёта, а счёт становится обязательным везде (`B-156`).
    ACCOUNTS("Сколько денег сейчас"),
    LOANS("Обязательные платежи"),
    RESULT("Итог"),
    ;

    /**
     * Пропускается любой шаг, и «Пропустить» стоит рядом с «Дальше»: роль кнопки не прячется
     * за главной (замечание 1.19). Пропуск оставляет пустую коллекцию, а не ошибку.
     */
    val skippable: Boolean get() = this != RESULT
}

/**
 * Мастер первого запуска: три вопроса и итог (решение владельца 17.12, `B-618`).
 *
 * Всё, что человек ввёл, лежит в черновике ([WizardDraftStore]) и в профиль попадает только по «Открыть».
 * Черновик пишется в файл после каждого изменения, поэтому мастер можно бросить на любом шаге, закрыть
 * приложение и продолжить с того же места; действующие данные остаются нетронутыми (требования 47, 61).
 * Ни один шаг не требует числа: пропустить можно любой раздел, и профиль всё равно соберётся.
 *
 * Последний шаг это экран 1.22 ([WizardResult]): те же числа, что увидит экран «Деньги» после «Открыть».
 * [onDone] возвращает причину, по которой профиль не записался. Тогда итог остаётся на месте,
 * показывает причину, и «Открыть» можно повторить: закрывать мастер при ошибке записи нельзя (K11).
 */
@Composable
fun WizardScreen(state: AppState, onDone: (Profile) -> String?, onCancel: () -> Unit) {
    val draft = WizardDraftStore.draft
    val route = WizardDraftStore.route
    val step = WizardDraftStore.current

    // У итога своя прокрутка и своя кнопка «Открыть»: общий каркас мастера ему не нужен (1.22).
    if (step == WizardStep.RESULT) {
        ResultStep(draft, state.asOf, onDone, state.hasProfile, onCancel)
        return
    }

    Column(Modifier.fillMaxSize().padding(horizontal = Kit.ScreenPad)) {
        Header(step, route, state.hasProfile, onCancel)
        // fill = false: короткий шаг больше не оставляет 500 dp пустоты между полями и кнопкой,
        // нижняя панель встаёт сразу за содержимым (ревью 28.11, пункт 7).
        Column(
            Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(top = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Причина, по которой черновик не записан: строка стоит первой в потоке формы, а не
            // в нижней панели. Панель на низком экране занимала почти 240 dp и уводила поля
            // за границу (`B-185`).
            WizardDraftStore.problem?.let { reason ->
                WizardNote(reason, Modifier.fillMaxWidth().testTag("wizard-draft-error"), color = Kit.Warn)
            }
            if (step == WizardStep.ACCOUNTS && !state.hasProfile) {
                WizardLink("Учебный пример", "wizard-demo") { state.openDemo() }
                WizardNote("Можно сначала посмотреть выдуманные данные: правки в них не попадут в ваш профиль.")
            }
            when (step) {
                WizardStep.INCOMES -> IncomeStep(draft, state.asOf)
                WizardStep.KIND -> WizardDraftStore.branchAt?.let { at ->
                    draft.jobs.getOrNull(at)?.let { KindStep(at, it) }
                }

                WizardStep.SCHEDULE -> WizardDraftStore.branchAt?.let { at -> ScheduleStep(draft, at) }
                WizardStep.SALARY -> WizardDraftStore.branchAt?.let { at -> SalaryStep(draft, state.asOf, at) }
                WizardStep.RATE -> WizardDraftStore.branchAt?.let { at ->
                    draft.jobs.getOrNull(at)?.let { RateStep(at, it) }
                }

                WizardStep.BONUSES -> WizardDraftStore.branchAt?.let { at -> BonusStep(draft, at) }
                WizardStep.PAYDAYS -> WizardDraftStore.branchAt?.let { at -> PaydaysStep(draft, at) }
                WizardStep.WITHHOLDINGS -> WizardDraftStore.branchAt?.let { at -> PayslipStep(draft, state.asOf, at) }
                WizardStep.INCOME -> WizardDraftStore.branchAt?.let { at ->
                    draft.jobs.getOrNull(at)?.let { IncomeBranchStep(at, it, draft.accounts) }
                }

                WizardStep.TAX -> WizardDraftStore.branchAt?.let { at ->
                    draft.jobs.getOrNull(at)?.let { TaxStep(at, it) }
                }

                WizardStep.PENSION -> WizardDraftStore.branchAt?.let { at ->
                    draft.jobs.getOrNull(at)?.let { PensionStep(at, it, draft.accounts) }
                }

                WizardStep.LOANS -> LoansStep(draft, state.asOf)
                WizardStep.ACCOUNTS -> MoneyStep(draft, state.asOf)
                WizardStep.RESULT -> Unit
            }
            // Полная формулировка «Пропустить» стоит последней в теле шага, прямо над панелью:
            // подпись на кнопке короткая (решение владельца 28.11, `B-85`).
            WizardNote(skipNote(step), Modifier.fillMaxWidth().testTag("wizard-skip-note"))
            Spacer(Modifier.height(8.dp))
        }
        val issue = draft.inputProblem(state.asOf, step, WizardDraftStore.branchAt)
        if (issue == null) Footer(step)
        else WizardNote(issue, Modifier.fillMaxWidth().padding(vertical = 8.dp).testTag("wizard-input-error"), color = Kit.Danger)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Header(step: WizardStep, route: List<WizardStep>, canClose: Boolean, onClose: () -> Unit) {
    val section = step.section()
    val index = route.indexOf(step).coerceAtLeast(0)
    val ticks = route.filter { it != WizardStep.RESULT }
    Column(Modifier.fillMaxWidth().padding(top = 6.dp)) {
        // «Назад» кругом 48 dp и «Закрыть» стоят своей строкой над названиями разделов: возврат
        // и закрытие не отбирают у них ширину (ревью 28.11, пункты 2 и 5; дефект D10, волна 64).
        // В ветке «Назад» с первого шага возвращает к списку, поэтому кнопка видна и там.
        val canGoBack = WizardDraftStore.branchAt != null || WizardDraftStore.step > 0
        if (canGoBack || canClose) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (canGoBack) {
                    KitIconButton(KitIcon.LEFT, "Назад", Modifier.testTag("wizard-back")) {
                        WizardDraftStore.back()
                    }
                }
                Spacer(Modifier.weight(1f))
                if (canClose) WizardLink("Закрыть", "wizard-close", color = Kit.Muted, onClick = onClose)
            }
        }
        // Названия разделов измеряются по своему тексту: при тесной строке следующее переносится
        // целиком, а не делит остаток ширины на четыре равные доли и не режется по одной строке.
        // Порядок WizardSection.entries остаётся прежним.
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Kit.Space8),
            verticalArrangement = Arrangement.spacedBy(Kit.Space4),
        ) {
            WizardSection.entries.forEach { item ->
                KitText(
                    item.title,
                    modifier = Modifier.testTag("wizard-section-" + item.name.lowercase()),
                    color = if (item == section) Kit.Text else Kit.Faint,
                    size = KitType.Caption,
                    lineHeight = KitType.CaptionLine,
                    weight = if (item == section) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
        Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
            // В ветке видно, чью ветку человек проходит: название работы или источника.
            WizardDraftStore.branchAt?.let { at ->
                WizardDraftStore.draft.jobs.getOrNull(at)?.let { job -> KitLabel(jobTitle(job, at)) }
            }
            KitTitle(step.title)
            // Счётчик считает шаги текущего маршрута: «1 из 3» в главном, «2 из 6» в ветке оклада.
            counterOf(route, step)?.let { KitLabel("Шаг $it") }
        }
        Row(
            Modifier.fillMaxWidth().padding(top = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            ticks.forEachIndexed { i, _ ->
                Box(
                    Modifier
                        .weight(1f)
                        .height(3.dp)
                        .background(
                            if (i <= index) Kit.Accent else Kit.SurfaceHigh,
                            RoundedCornerShape(Kit.RadiusTick),
                        ),
                )
            }
        }
    }
}

/**
 * Нижняя панель мастера: только команды (`B-185`). Пояснение пропуска и причина незаписанного
 * черновика живут в потоке формы, поэтому панель в базовом кегле занимает 126 dp, а на 320 на 640
 * при 2,0 это 134 dp вместо прежних 250, и форме остаётся 246 dp видимой области при минимуме 160.
 */
@Composable
private fun Footer(step: WizardStep) {
    val inBranch = step.isBranchStep()
    Column(
        Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        wizardFooterButtons(step, WizardDraftStore.lastInBranch).forEach { command ->
            val skip = command == WizardFooterButton.SKIP
            WizardButton(
                text = command.label,
                tag = command.tag,
                modifier = Modifier.fillMaxWidth(),
                primary = !skip,
                wide = true,
                description = when (command) {
                    WizardFooterButton.SKIP -> if (inBranch) {
                        "Уточнить позже: закрыть ветку источника"
                    } else {
                        "Уточнить позже: закрыть раздел «" + step.section()?.title.orEmpty() + "»"
                    }

                    WizardFooterButton.DONE -> "Готово: вернуться к списку источников"
                    WizardFooterButton.NEXT -> command.label
                },
            ) {
                when (command) {
                    WizardFooterButton.SKIP -> WizardDraftStore.skipSection()
                    // «Готово» и «Дальше» ведут себя по маршруту: на последнем шаге ветки next()
                    // закрывает ветку и возвращает к списку источников (слова владельца 12.12).
                    WizardFooterButton.DONE, WizardFooterButton.NEXT -> WizardDraftStore.next()
                }
            }
        }
    }
}

/**
 * Последний шаг: экран 1.22 ([WizardResult]) вместо прежнего списка проверок.
 *
 * Итог считает тем же движком, что экран «Деньги», поэтому числа совпадают до копейки. Причина, по которой
 * профиль не записался, стоит строкой сверху: сам итог её не рисует, а мастер при ошибке остаётся открытым.
 */
@Composable
private fun ResultStep(
    draft: WizardDraft,
    asOf: Date,
    onDone: (Profile) -> String?,
    canClose: Boolean,
    onClose: () -> Unit,
) {
    var openError by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize()) {
        // Один шаг назад остаётся: у итога по спеке одна кнопка «Открыть», но не тупик же.
        // «Назад» кругом 48 dp в шапке, как на остальных шагах (ревью 28.11, пункт 5).
        Row(
            Modifier.fillMaxWidth().padding(horizontal = Kit.ScreenPad, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            KitIconButton(KitIcon.LEFT, "Назад", Modifier.testTag("wizard-result-back")) {
                WizardDraftStore.back()
            }
            KitLabel("Итог", Modifier.weight(1f).padding(start = 4.dp))
            if (canClose) WizardLink("Закрыть", "wizard-result-close", color = Kit.Muted, onClick = onClose)
        }
        openError?.let { reason ->
            WizardNote(
                "Не сохранено: $reason. Всё введённое осталось в мастере, «Открыть» можно нажать ещё раз.",
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Kit.ScreenPad, vertical = 8.dp)
                    .testTag("wizard-open-error"),
                color = Kit.Danger,
            )
        }
        val problem = draft.inputProblem(asOf)
        if (problem != null) {
            WizardNote(problem, Modifier.padding(Kit.ScreenPad), color = Kit.Danger)
            WizardButton("Исправить", "wizard-fix") {
                WizardDraftStore.goTo(MAIN_ROUTE.first { draft.inputProblem(asOf, it) != null })
            }
            return@Column
        }
        val checked = remember(draft, asOf) { runCatching { draft.toProfile(asOf) }.getOrNull() }
        if (checked == null) {
            WizardNote("Проверьте условия доходов и платежей. Черновик сохранён.", color = Kit.Danger)
            return@Column
        }
        WizardResult(
            profile = checked,
            asOf = asOf,
            // Тема из черновика: вопрос стоит на самом итоге, выбор виден сразу (`B-142`).
            theme = draft.theme,
            onTheme = { kind -> WizardDraftStore.change { d -> d.copy(theme = kind) } },
            alignMoney = draft.alignMoney,
            onAlignMoney = { value -> WizardDraftStore.change { d -> d.copy(alignMoney = value) } },
            onOpen = {
                // «Открыть» пишет профиль одной операцией и стирает черновик: следующий проход с начала.
                // Стирание черновика живёт в одном месте с записью профиля (AppState.openAfterWizard).
                openError = onDone(checked)
            },
        )
    }
}

/**
 * Последний шаг: сколько денег сейчас.
 *
 * Здесь же точка отсчёта и деньги на начало: раньше деньги спрашивались первым шагом, но без доходов
 * и обязательств сумма ничего не значит. Общей суммы на все счета нет: деньги на начало это сумма
 * остатков на счетах (слова владельца 13.12, `B-524`), а счёт «Наличные» шаг предлагает сам.
 */
@Composable
private fun MoneyStep(draft: WizardDraft, asOf: Date) {
    val month = draft.startOn(asOf).ym
    WizardNote(
        "Сколько у вас на картах, в кошельке и на вкладах на дату начала расчёта. " +
            "Пустое поле значит нулевой остаток.",
    )
    // Решение владельца 17.12 (B-593): точка отсчёта только месяцем и годом, план с 1 числа; авто по самой ранней дате убрано.
    KitLabel("Начало расчёта")
    MonthYearStepper(month, "wizard") { ym ->
        WizardDraftStore.change { it.copy(startDate = dateText(ym.first)) }
    }
    WizardLink("Текущий месяц", "wizard-month-today") {
        WizardDraftStore.change { it.copy(startDate = dateText(asOf.ym.first)) }
    }
    WizardNote(
        "Месяц и год задают точку начала: расчёт начинается с 1 числа выбранного месяца. " +
            "Месяц может быть в прошлом: тогда приложение предложит заполнить остатки за прошедшие месяцы.",
    )
    WizardNote(
        "Напишите остаток на каждом счёте: деньги на начало это их сумма. Можно оставить пустым: " +
            "тогда деньги на начало будут нулевыми, а план посчитается по расходам.",
    )
    draft.accounts.forEachIndexed { i, account ->
        AccountCard(i, account, removable = draft.accounts.size > 1)
    }
    MonthHistoryBlock(draft, asOf)
    KitButton(
        "Добавить счёт",
        Modifier.testTag("wizard-account-add"),
        secondary = true,
        fullWidth = true,
        icon = KitIcon.PLUS,
    ) {
        WizardDraftStore.change { it.copy(accounts = it.accounts + DraftAccount()) }
    }
    val money = accountsMoney(draft.accounts)
    KitLabel(
        "Деньги на начало: " + rubText(money) + " ₽ по остаткам на счетах",
        Modifier.fillMaxWidth().testTag("wizard-money-total"),
    )
}

/** Остатки на 1-е число месяцев после точки отсчёта: слова владельца 12.12. */
@Composable
private fun MonthHistoryBlock(draft: WizardDraft, asOf: Date) {
    val start = draft.startOn(asOf).ym
    if (start >= asOf.ym || draft.accounts.isEmpty()) return
    val months = ArrayList<YearMonth>()
    var m = start.next()
    while (m <= asOf.ym) {
        months += m
        m = m.next()
    }
    if (months.isEmpty()) return
    WizardNote(
        "Остатки на 1-е число за прошедшие месяцы. Заполните те, что знаете: разница с соседним месяцем " +
            "покажет расходы месяца. Пустое поле значит «не знаю».",
    )
    months.forEach { ym ->
        val key = ym.toString()
        val filled = draft.accounts.count { a -> a.history.any { it.ym == key && it.amount.isNotBlank() } }
        var open by remember(key, start) { mutableStateOf(ym == months.first()) }
        KitCard(Modifier.fillMaxWidth().testTag("wizard-month-card-" + key)) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .accessibleClick({ open = !open }, "Остатки на 1 " + monthTitle(ym.m).lowercase() + " " + ym.y)
                    .testTag("wizard-month-open-" + key),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    KitTitle(monthTitle(ym.m) + " " + ym.y)
                    KitLabel(
                        if (filled > 0) "Заполнено счетов: " + filled + " из " + draft.accounts.size else "Не заполнено",
                    )
                }
                KitIconView(if (open) KitIcon.UP else KitIcon.DOWN, Kit.Muted, 18.dp)
            }
            if (open) {
                draft.accounts.forEachIndexed { i, a ->
                    WizardField(
                        label = a.name.ifBlank { "Счёт " + (i + 1) },
                        value = a.history.firstOrNull { it.ym == key }?.amount.orEmpty(),
                        tag = "wizard-month-" + key + "-acc-" + i,
                        numeric = true,
                        suffix = "₽",
                        placeholder = "0",
                    ) { v -> setHistory(i, ym, v) }
                }
            }
        }
    }
}

/** Правка остатка одного счёта на 1-е число: пустое поле убирает запись. */
private fun setHistory(index: Int, ym: YearMonth, value: String) {
    val key = ym.toString()
    WizardDraftStore.change { d ->
        d.copy(
            accounts = d.accounts.mapIndexed { i, a ->
                if (i != index) {
                    a
                } else {
                    val rest = a.history.filterNot { it.ym == key }
                    val next = if (value.isBlank()) rest else rest + DraftBalance(key, value)
                    a.copy(history = next.sortedBy { it.ym })
                }
            },
        )
    }
}

/**
 * Карточка счёта на шаге денег. Остаток пишется в сумму сразу: отдельной кнопки подтверждения
 * больше нет, потому что деньги на начало это сумма остатков (слова владельца 13.12, `B-524`).
 * Последний счёт убрать нельзя: без него человеку некуда вписать деньги.
 */
@Composable
private fun AccountCard(index: Int, account: DraftAccount, removable: Boolean) {
    val card = account.kind == Account.Kind.CREDIT_CARD
    Column(
        Modifier.fillMaxWidth().background(Kit.Surface, RoundedCornerShape(Kit.Radius)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(Kit.BlockGap),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            KitLabel("Счёт ${index + 1}", Modifier.weight(1f))
            if (removable) {
                WizardLink("Убрать", "wizard-account-remove-$index", color = Kit.Muted) {
                    WizardDraftStore.change { it.withoutAccount(index) }
                }
            }
        }
        // Вид счёта это только «где лежат деньги»: накопления отдельной галочкой ниже.
        accountKinds.chunked(2).forEach { row ->
            WizardChips {
                row.forEach { kind ->
                    WizardChoice(
                        title = kind.title,
                        selected = account.kind == kind,
                        tag = "wizard-account-kind-$index-${kind.name}",
                        icon = accountIcon(kind),
                    ) {
                        WizardDraftStore.change { d -> d.withAccount(index) { it.copy(kind = kind) } }
                    }
                }
                repeat(2 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        WizardCheck("Накопления", account.savings, "wizard-account-savings-$index") { v ->
            WizardDraftStore.change { d -> d.withAccount(index) { it.copy(savings = v) } }
        }
        if (account.savings) {
            WizardNote("Такой счёт не входит в деньги на начало и в сумму на жизнь: с него только переводы.")
        }
        if (account.kind == Account.Kind.DEPOSIT) {
            WizardNote("Срок вклада в этом расчёте не учитывается.")
        }
        WizardField("Название", account.name, "wizard-account-name-$index") { v ->
            WizardDraftStore.change { d -> d.withAccount(index) { it.copy(name = v) } }
        }
        WizardField(
            if (card) "Свои деньги (переплата)" else "Остаток",
            account.balance,
            "wizard-account-balance-$index",
            numeric = true,
            suffix = "₽",
        ) { v ->
            WizardDraftStore.change { d -> d.withAccount(index) { it.copy(balance = moneyInput(v)) } }
        }
        // Проценты на остаток спрашиваются у дебетовых и накопительных счетов (решение 01.12, `B-92`):
        // без них человек, прошедший мастер, до первой правки счёта получал ноль процентов.
        if (account.kind.acceptsBalanceInterest()) {
            WizardField(
                label = "Ставка на остаток, %",
                value = account.interest,
                tag = "wizard-account-interest-$index",
                numeric = true,
                placeholder = "0",
            ) { v -> WizardDraftStore.change { d -> d.withAccount(index) { it.copy(interest = percentInput(v)) } } }
        }
        if (card) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                WizardField(
                    label = "Лимит",
                    value = account.limit,
                    tag = "wizard-account-limit-$index",
                    numeric = true,
                    suffix = "₽",
                    modifier = Modifier.weight(1f),
                ) { v -> WizardDraftStore.change { d -> d.withAccount(index) { it.copy(limit = moneyInput(v)) } } }
                WizardField(
                    label = "Долг",
                    value = account.debt,
                    tag = "wizard-account-debt-$index",
                    numeric = true,
                    suffix = "₽",
                    modifier = Modifier.weight(1f),
                ) { v -> WizardDraftStore.change { d -> d.withAccount(index) { it.copy(debt = moneyInput(v)) } } }
            }
            WizardNote(
                "У карты свои деньги это переплата сверх долга, обычно 0. " +
                    CARD_AVAILABLE_LABEL + " считается как лимит минус долг и в свои деньги не входит.",
            )
            if (parseKop(account.debt).v > parseKop(account.limit).v && parseKop(account.limit).v > 0L) {
                WizardNote("Долг больше лимита: проверьте числа из приложения банка.", color = Kit.Warn)
            }
            val details = remember(index) { mutableStateOf(false) }
            WizardNote("Сумму и дату платежа из банка можно указать в карточке после создания профиля.")
            com.wolfpaw.consigliere.ui.kit.KitRow("Льгота и прогноз", expanded = details.value,
                onClick = { details.value = !details.value })
            if (details.value) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                WizardField(
                    label = "Ставка после льготы, %",
                    value = account.rate,
                    tag = "wizard-account-rate-$index",
                    numeric = true,
                    modifier = Modifier.weight(1f),
                ) { v -> WizardDraftStore.change { d -> d.withAccount(index) { it.copy(rate = percentInput(v)) } } }
                WizardField(
                    label = "Льгота, месяцев",
                    value = account.grace,
                    tag = "wizard-account-grace-$index",
                    numeric = true,
                    placeholder = "0",
                    modifier = Modifier.weight(1f),
                ) { v -> WizardDraftStore.change { d -> d.withAccount(index) { it.copy(grace = countInput(v)) } } }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                WizardField(
                    label = "Минимум, % долга",
                    value = account.minPct,
                    tag = "wizard-account-min-pct-$index",
                    numeric = true,
                    modifier = Modifier.weight(1f),
                ) { v -> WizardDraftStore.change { d -> d.withAccount(index) { it.copy(minPct = percentInput(v)) } } }
                WizardField(
                    label = "Не ниже суммы",
                    value = account.minFixed,
                    tag = "wizard-account-min-fixed-$index",
                    numeric = true,
                    suffix = "₽",
                    modifier = Modifier.weight(1f),
                ) { v -> WizardDraftStore.change { d -> d.withAccount(index) { it.copy(minFixed = moneyInput(v)) } } }
            }
            WizardNote(
                "Минимальный платёж это процент от долга, но не ниже суммы. Оба поля пусты: платёж не считается, долг не уменьшается.",
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                WizardField(
                    label = "День выписки",
                    value = account.statementDay,
                    tag = "wizard-account-statement-day-$index",
                    numeric = true,
                    placeholder = "1",
                    modifier = Modifier.weight(1f),
                ) { v -> WizardDraftStore.change { d -> d.withAccount(index) { it.copy(statementDay = dayInput(v)) } } }
                WizardField(
                    label = "День платежа",
                    value = account.minDay,
                    tag = "wizard-account-min-day-$index",
                    numeric = true,
                    placeholder = "25",
                    modifier = Modifier.weight(1f),
                ) { v -> WizardDraftStore.change { d -> d.withAccount(index) { it.copy(minDay = dayInput(v)) } } }
            }
            WizardNote("Выписка банка заменит прогноз. Пополнения уменьшают оставшийся платёж.")
            }
        }
    }
}

/** Шаг «Обязательные платежи»: платежи, кредиты и карты. */
@Composable
private fun LoansStep(draft: WizardDraft, asOf: Date) {
    val startYm = draft.startOn(asOf).ym
    WizardNote("Отметьте обязательные платежи: коммуналку, аренду, кредиты и карты. Если ничего нет, нажмите «Уточнить позже».")
    KitLabel("Обязательные платежи")
    draft.bills.forEachIndexed { i, bill -> BillCard(i, bill, draft.accounts) }
    WizardLink("Добавить платёж", "wizard-bill-add", color = Kit.Accent) {
        WizardDraftStore.change { it.copy(bills = it.bills + DraftBill()) }
    }
    KitLabel("Кредиты и карты")
    draft.loans.forEachIndexed { i, loan -> LoanCard(i, loan, startYm, draft.accounts) }
    WizardLink("Добавить кредит", "wizard-loan-add", color = Kit.Accent) {
        WizardDraftStore.change { it.copy(loans = it.loans + DraftLoan()) }
    }
    WizardNote("У кредита спросим платёж и день, у платежа сумму и день. Остальные условия можно уточнить позже в «Данных».")
}

/** Карточка обязательного платежа: название, сумма и день месяца. */
@Composable
private fun BillCard(index: Int, bill: DraftBill, accounts: List<DraftAccount>) {
    Column(
        Modifier.fillMaxWidth().background(Kit.Surface, RoundedCornerShape(Kit.Radius)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(Kit.BlockGap),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            KitLabel("Платёж ${index + 1}", Modifier.weight(1f))
            WizardLink("Убрать", "wizard-bill-remove-$index", color = Kit.Muted) {
                WizardDraftStore.change { d -> d.copy(bills = d.bills.filterIndexed { i, _ -> i != index }) }
            }
        }
        WizardField("Название", bill.name, "wizard-bill-name-$index", placeholder = "Коммуналка") { v ->
            WizardDraftStore.change { d -> d.withBill(index) { it.copy(name = v) } }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            WizardField(
                label = "Сумма",
                value = bill.amount,
                tag = "wizard-bill-amount-$index",
                numeric = true,
                suffix = "₽",
                modifier = Modifier.weight(1f),
            ) { v -> WizardDraftStore.change { d -> d.withBill(index) { it.copy(amount = moneyInput(v)) } } }
            WizardField(
                label = "День месяца",
                value = bill.day,
                tag = "wizard-bill-day-$index",
                numeric = true,
                placeholder = "10",
                modifier = Modifier.weight(1f),
            ) { v -> WizardDraftStore.change { d -> d.withBill(index) { it.copy(day = dayInput(v)) } } }
        }
        PaymentAccountPicker(accounts, bill.accountAt, "wizard-bill-account-$index-") { at ->
            WizardDraftStore.change { d -> d.withBill(index) { it.copy(accountAt = at) } }
        }
    }
}

@Composable
private fun LoanCard(index: Int, loan: DraftLoan, startYm: YearMonth, accounts: List<DraftAccount>) {
    val annuity = loan.kind == PaymentKind.ANNUITY
    val byTerm = loan.mode == DraftLoanMode.TERM
    val noPayment = !byTerm && annuity && parseKop(loan.balance).v > 0L && parseKop(loan.payment).v == 0L
    Column(
        Modifier.fillMaxWidth().background(Kit.Surface, RoundedCornerShape(Kit.Radius)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(Kit.BlockGap),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            KitLabel("Кредит ${index + 1}", Modifier.weight(1f))
            WizardLink("Убрать", "wizard-loan-remove-$index", color = Kit.Muted) {
                WizardDraftStore.change { it.withoutLoan(index) }
            }
        }
        WizardField("Название", loan.name, "wizard-loan-name-$index") { v ->
            WizardDraftStore.change { d -> d.withLoan(index) { it.copy(name = v) } }
        }
        PaymentAccountPicker(accounts, loan.accountAt, "wizard-loan-account-$index-") { at ->
            WizardDraftStore.change { d -> d.withLoan(index) { it.copy(accountAt = at) } }
        }
        KitLabel("Как задан кредит")
        WizardChips {
            WizardChoice(
                title = "По платежу",
                selected = loan.mode == DraftLoanMode.PAYMENT,
                tag = "wizard-loan-mode-$index-payment",
                icon = KitIcon.CARD,
                hint = "остаток и платёж из банка",
            ) {
                WizardDraftStore.change { d -> d.withLoan(index) { it.copy(mode = DraftLoanMode.PAYMENT) } }
            }
            WizardChoice(
                title = "По сроку",
                selected = byTerm,
                tag = "wizard-loan-mode-$index-term",
                icon = KitIcon.CAL,
                hint = "сумма, дата, ставка, срок",
            ) {
                WizardDraftStore.change { d -> d.withLoan(index) { it.copy(mode = DraftLoanMode.TERM) } }
            }
        }
        KitLabel("Вид платежа")
        // Во всю ширину: слово «Дифференцированный» в половину ряда не влезало и обрезалось.
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            WizardChoiceWide(
                title = "Аннуитет",
                selected = annuity,
                tag = "wizard-loan-kind-$index-annuity",
                icon = KitIcon.BARS,
                hint = "платёж одинаковый",
            ) {
                WizardDraftStore.change { d -> d.withLoan(index) { it.copy(kind = PaymentKind.ANNUITY) } }
            }
            WizardChoiceWide(
                title = "Дифференцированный",
                selected = !annuity,
                tag = "wizard-loan-kind-$index-diff",
                icon = KitIcon.BARS,
                hint = "тело равными долями",
            ) {
                WizardDraftStore.change { d -> d.withLoan(index) { it.copy(kind = PaymentKind.DIFFERENTIATED) } }
            }
        }
        if (byTerm) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                WizardField(
                    label = "Сумма кредита",
                    value = loan.amount,
                    tag = "wizard-loan-amount-$index",
                    numeric = true,
                    suffix = "₽",
                    modifier = Modifier.weight(1f),
                ) { v -> WizardDraftStore.change { d -> d.withLoan(index) { it.copy(amount = moneyInput(v)) } } }
                WizardField(
                    label = "Дата выдачи",
                    value = loan.issuedOn,
                    tag = "wizard-loan-issued-$index",
                    placeholder = "01.01.2027",
                    modifier = Modifier.weight(1f),
                ) { v -> WizardDraftStore.change { d -> d.withLoan(index) { it.copy(issuedOn = dateInput(v)) } } }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                WizardField(
                    label = "Ставка, %",
                    value = loan.rate,
                    tag = "wizard-loan-rate-$index",
                    numeric = true,
                    modifier = Modifier.weight(1f),
                ) { v -> WizardDraftStore.change { d -> d.withLoan(index) { it.copy(rate = percentInput(v)) } } }
                WizardField(
                    label = "Срок, месяцев",
                    value = loan.termMonths,
                    tag = "wizard-loan-term-$index",
                    numeric = true,
                    placeholder = "60",
                    modifier = Modifier.weight(1f),
                ) { v -> WizardDraftStore.change { d -> d.withLoan(index) { it.copy(termMonths = countInput(v)) } } }
            }
            WizardField(
                label = "День платежа",
                value = loan.day,
                tag = "wizard-loan-day-$index",
                numeric = true,
                placeholder = "25",
            ) { v -> WizardDraftStore.change { d -> d.withLoan(index) { it.copy(day = dayInput(v)) } } }
            WizardNote("Платёж посчитается по сумме, ставке и сроку. Платежи до начала плана учтёт график.")
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                WizardField(
                    label = "Остаток",
                    value = loan.balance,
                    tag = "wizard-loan-balance-$index",
                    numeric = true,
                    suffix = "₽",
                    modifier = Modifier.weight(1f),
                ) { v -> WizardDraftStore.change { d -> d.withLoan(index) { it.copy(balance = moneyInput(v)) } } }
                if (annuity) {
                    WizardField(
                        label = "Платёж",
                        value = loan.payment,
                        tag = "wizard-loan-payment-$index",
                        numeric = true,
                        suffix = "₽",
                        modifier = Modifier.weight(1f),
                    ) { v -> WizardDraftStore.change { d -> d.withLoan(index) { it.copy(payment = moneyInput(v)) } } }
                } else {
                    WizardField(
                        label = "Осталось месяцев",
                        value = loan.termMonths,
                        tag = "wizard-loan-term-$index",
                        numeric = true,
                        placeholder = "60",
                        modifier = Modifier.weight(1f),
                    ) { v -> WizardDraftStore.change { d -> d.withLoan(index) { it.copy(termMonths = countInput(v)) } } }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                WizardField(
                    label = "Ставка, %",
                    value = loan.rate,
                    tag = "wizard-loan-rate-$index",
                    numeric = true,
                    modifier = Modifier.weight(1f),
                ) { v -> WizardDraftStore.change { d -> d.withLoan(index) { it.copy(rate = percentInput(v)) } } }
                WizardField(
                    label = "День платежа",
                    value = loan.day,
                    tag = "wizard-loan-day-$index",
                    numeric = true,
                    placeholder = "25",
                    modifier = Modifier.weight(1f),
                ) { v -> WizardDraftStore.change { d -> d.withLoan(index) { it.copy(day = dayInput(v)) } } }
            }
            if (noPayment) WizardNote("Без платежа кредит в план не попадёт.", color = Kit.Warn)
            if (!annuity && loan.termMonths.isBlank()) {
                WizardNote("Дифференцированному платежу нужен срок в месяцах.", color = Kit.Warn)
            }
        }
        // Те же два числа, что увидит план: считает график движка, а не экран.
        // Строка стоит вне выбора «как задан кредит»: она нужна обоим способам.
        val firstLast = loan.diffPayments(startYm)
        if (firstLast != null) {
            KitLabel(
                diffPaymentsLine(firstLast.first, firstLast.second),
                Modifier.testTag("wizard-loan-first-last-$index"),
            )
        }
    }
}
