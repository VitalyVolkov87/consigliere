package com.wolfpaw.consigliere.ui.wizard

import androidx.compose.foundation.background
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
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.model.PaymentKind
import com.wolfpaw.consigliere.core.model.Account
import com.wolfpaw.consigliere.core.model.Profile
import com.wolfpaw.consigliere.data.draft.DraftAccount
import com.wolfpaw.consigliere.data.draft.DraftLoan
import com.wolfpaw.consigliere.data.draft.DraftLoanMode
import com.wolfpaw.consigliere.data.draft.WizardDraft
import com.wolfpaw.consigliere.ui.AppState
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitButton
import com.wolfpaw.consigliere.ui.kit.KitIcon
import com.wolfpaw.consigliere.ui.kit.KitIconButton
import com.wolfpaw.consigliere.ui.kit.KitLabel
import com.wolfpaw.consigliere.ui.kit.KitText
import com.wolfpaw.consigliere.ui.kit.KitType
import com.wolfpaw.consigliere.ui.kit.KitTitle
import com.wolfpaw.consigliere.ui.kit.accountKinds
import com.wolfpaw.consigliere.ui.kit.rubText
import com.wolfpaw.consigliere.ui.kit.title

/**
 * Шаги мастера по порядку, как в документе «Мастер»: сначала источники дохода и работа, потом график,
 * оклад, премии, дни выплат, расчётный листок и подработка, затем платежи и кредиты, а последним
 * «Сколько денег сейчас». Десять шагов и итог: у итога свой экран 1.22 без счётчика.
 *
 * Любой шаг проходится пустым: нажал «Пропустить» и поехал, а пустое поле значит «не задано», а не ошибку.
 */
enum class WizardStep(val title: String) {
    INCOMES("Источники дохода и работа"),
    SCHEDULE("График работы"),
    SALARY("Оклад и надбавки"),
    BONUSES("Премии"),
    PAYDAYS("Даты выплат"),
    WITHHOLDINGS("Расчётный листок"),
    // Счета спрашиваются до подработки и до кредитов (решение владельца 30.11, `B-157`): иначе доход
    // и кредит заводятся без счёта, а счёт становится обязательным везде (`B-156`).
    ACCOUNTS("Сколько денег сейчас"),
    EXTRA("Подработка"),
    LOANS("Кредиты и карты"),
    RESULT("Итог"),
    ;

    /**
     * Пропускается любой шаг, и «Пропустить» стоит рядом с «Дальше» на каждом: роль кнопки не прячется
     * за главной (замечание 1.19). Пропуск раздела оставляет пустую коллекцию, а не ошибку.
     */
    val skippable: Boolean get() = this != RESULT
}

/**
 * Мастер первого запуска: десять шагов и итог.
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
    val step = WizardStep.entries[WizardDraftStore.step.coerceIn(0, WizardStep.entries.size - 1)]

    // У итога своя прокрутка и своя кнопка «Открыть»: общий каркас мастера ему не нужен (1.22).
    if (step == WizardStep.RESULT) {
        ResultStep(draft, state.asOf, onDone)
        return
    }

    Column(Modifier.fillMaxSize().padding(horizontal = Kit.ScreenPad)) {
        Header(step, state.hasProfile, onCancel)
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
            when (step) {
                WizardStep.INCOMES -> IncomeStep(draft)
                WizardStep.SCHEDULE -> ScheduleStep(draft)
                WizardStep.SALARY -> SalaryStep(draft, state.asOf)
                WizardStep.BONUSES -> BonusStep(draft)
                WizardStep.PAYDAYS -> PaydaysStep(draft)
                WizardStep.WITHHOLDINGS -> PayslipStep(draft, state.asOf)
                WizardStep.EXTRA -> ExtraIncomeStep(draft, state.asOf)
                WizardStep.LOANS -> LoansStep(draft)
                WizardStep.ACCOUNTS -> MoneyStep(draft, state.asOf)
                WizardStep.RESULT -> Unit
            }
            // Полная формулировка «Пропустить» стоит последней в теле шага, прямо над панелью:
            // подпись на кнопке короткая (решение владельца 28.11, `B-85`).
            step.section()?.let { section ->
                WizardNote(skipNote(section), Modifier.fillMaxWidth().testTag("wizard-skip-note"))
            }
            Spacer(Modifier.height(8.dp))
        }
        Footer(step)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Header(step: WizardStep, canClose: Boolean, onClose: () -> Unit) {
    val section = step.section()
    val part = step.part()
    val index = part?.steps?.indexOf(step) ?: 0
    Column(Modifier.fillMaxWidth().padding(top = 6.dp)) {
        // «Назад» кругом 48 dp и «Закрыть» стоят своей строкой над названиями разделов: возврат
        // и закрытие не отбирают у них ширину (ревью 28.11, пункты 2 и 5; дефект D10, волна 64).
        val canGoBack = WizardDraftStore.step > 0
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
            KitTitle(step.title)
            // Счётчик считает шаги раздела, а не всего мастера: «1 из 6», как в макете владельца.
            step.counter()?.let { KitLabel("Шаг $it") }
        }
        Row(
            Modifier.fillMaxWidth().padding(top = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            part?.steps?.forEachIndexed { i, _ ->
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
    val section = step.section()
    Column(
        Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        wizardFooterButtons(step).forEach { command ->
            val skip = command == WizardFooterButton.SKIP
            WizardButton(
                text = command.label,
                tag = command.tag,
                modifier = Modifier.fillMaxWidth(),
                primary = !skip,
                wide = true,
                description = if (skip) "Пропустить раздел «" + section?.title.orEmpty() + "»" else command.label,
            ) {
                if (skip) WizardDraftStore.skipSection() else WizardDraftStore.next()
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
private fun ResultStep(draft: WizardDraft, asOf: Date, onDone: (Profile) -> String?) {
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
        WizardResult(
            profile = draft.toProfile(asOf),
            asOf = asOf,
            // Тема из черновика: вопрос стоит на самом итоге, выбор виден сразу (`B-142`).
            theme = draft.theme,
            onTheme = { kind -> WizardDraftStore.change { d -> d.copy(theme = kind) } },
            onOpen = {
                // «Открыть» пишет профиль одной операцией и стирает черновик: следующий проход с начала.
                // Стирание черновика живёт в одном месте с записью профиля (AppState.openAfterWizard).
                openError = onDone(draft.toProfile(asOf))
            },
        )
    }
}

/**
 * Последний шаг: сколько денег сейчас.
 *
 * Здесь же точка отсчёта и общая сумма на жизнь: раньше деньги спрашивались первым шагом, но без доходов
 * и обязательств сумма ничего не значит. Счета идут ниже: если остатки по ним введены, деньги считаются
 * по остаткам, а не общей суммой (решение владельца 22.11).
 */
@Composable
private fun MoneyStep(draft: WizardDraft, asOf: Date) {
    val date = draft.startOn(asOf)
    WizardNote(
        "Сколько у вас сейчас на картах, в кошельке и на вкладах. Кредитки и кредиты уже добавлены на прошлом шаге.",
    )
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        KitIconButton(
            KitIcon.LEFT,
            "Днём раньше",
            Modifier.testTag("wizard-date-prev"),
        ) { WizardDraftStore.change { it.copy(startDate = dateText(date.plusDays(-1))) } }
        WizardField(
            label = "Точка отсчёта",
            value = draft.startDate,
            tag = "wizard-date",
            placeholder = dateText(asOf),
            modifier = Modifier.weight(1f),
        ) { v -> WizardDraftStore.change { it.copy(startDate = v) } }
        KitIconButton(
            KitIcon.RIGHT,
            "Днём позже",
            Modifier.testTag("wizard-date-next"),
        ) { WizardDraftStore.change { it.copy(startDate = dateText(date.plusDays(1))) } }
    }
    WizardLink("Сегодня", "wizard-date-today") {
        WizardDraftStore.change { it.copy(startDate = dateText(asOf)) }
    }
    WizardNote("Дата может быть любой, в том числе в прошлом: план пересчитается от неё. По умолчанию сегодня.")
    WizardField(
        label = "Деньги на начало",
        value = draft.money,
        tag = "wizard-money",
        numeric = true,
        big = true,
        suffix = "₽",
        placeholder = "125 000",
    ) { v -> WizardDraftStore.change { it.copy(money = moneyInput(v)) } }
    WizardNote("Одна сумма на все счета. Можно пропустить: тогда деньги на начало будут нулевыми, а план посчитается по расходам.")
    // Счёт можно сохранить и поправить позже: кнопка подтверждает, что остаток учтён в деньгах на начало.
    var savedAccount by remember { mutableStateOf<Int?>(null) }
    draft.accounts.forEachIndexed { i, account ->
        AccountCard(
            i,
            account,
            saved = savedAccount == i,
            onSaved = {
                savedAccount = i
                // Слова владельца 09.12 (`B-397`): остаток подтверждённого счёта сам входит
                // в общую сумму денег на счетах, ждать ручной правки поля не нужно.
                val freeSum = accountsMoney(draft.accounts)
                if (freeSum.v > 0L) {
                    WizardDraftStore.change { d -> d.copy(money = moneyInput(rubText(freeSum))) }
                }
            },
        )
    }
    KitButton(
        "Добавить счёт",
        Modifier.testTag("wizard-account-add"),
        secondary = true,
        fullWidth = true,
        icon = KitIcon.PLUS,
    ) {
        WizardDraftStore.change { it.copy(accounts = it.accounts + DraftAccount()) }
        savedAccount = null
    }
    val money = draft.summary(asOf)
    // Суммы по счетам и в верхнем поле должны сходиться. Если человек ввёл счета на 70, а сверху 100,
    // приложение говорит, что 30 не разложены, и предлагает добавить счёт или наличные (слова владельца 04.12).
    val freeSum = accountsMoney(draft.accounts)
    val typed = parseKop(draft.money)
    val balancesEntered = draft.accounts.any { !it.savings && parseKop(it.balance).v != 0L }
    if (balancesEntered) {
        KitLabel("По остаткам на счетах: " + rubText(freeSum) + " ₽")
    }
    val gapWords = moneyGapWords(typed, freeSum, balancesEntered)
    if (gapWords != null) {
        WizardNote(gapWords, Modifier.fillMaxWidth().testTag("wizard-money-gap"), color = Kit.Warn)
    } else {
        KitLabel(
            "Деньги на начало: " + rubText(money.profile.startMoney) + " ₽" +
                if (money.moneyFromAccounts) " (по остаткам на каждом счёте)" else " (общей суммой)",
        )
    }
}

/**
 * Что сказать, если общая сумма и остатки на счетах разошлись.
 *
 * Слова владельца 04.12: «если человек введёт счета и карты на 70 рублей, вверху введёт общий
 * остаток 100, система не предлагает указать ещё один счёт или наличные». Возвращает null,
 * когда сходится или когда одна из сумм не введена.
 */
internal fun moneyGapWords(typed: Kop, onAccounts: Kop, balancesEntered: Boolean): String? {
    if (!balancesEntered || typed.v <= 0L || typed == onAccounts) return null
    val gap = if (typed.v > onAccounts.v) typed.v - onAccounts.v else onAccounts.v - typed.v
    return if (typed.v > onAccounts.v) {
        "В поле " + rubText(typed) + " ₽, а на счетах " + rubText(onAccounts) + " ₽. " +
            "Не разложено " + rubText(Kop(gap)) + " ₽: добавьте ещё счёт или наличные."
    } else {
        "На счетах " + rubText(onAccounts) + " ₽, а в поле " + rubText(typed) + " ₽. " +
            "Проверьте, не забыт ли счёт: разница " + rubText(Kop(gap)) + " ₽."
    }
}

@Composable
private fun AccountCard(index: Int, account: DraftAccount, saved: Boolean = false, onSaved: () -> Unit = {}) {
    val card = account.kind == Account.Kind.CREDIT_CARD
    Column(
        Modifier.fillMaxWidth().background(Kit.Surface, RoundedCornerShape(Kit.Radius)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(Kit.BlockGap),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            KitLabel("Счёт ${index + 1}", Modifier.weight(1f))
            WizardLink("Убрать", "wizard-account-remove-$index", color = Kit.Muted) {
                WizardDraftStore.change { it.withoutAccount(index) }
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
            WizardNote("Ставки и срока вклада в модели пока нет: вид сохранится, поля появятся отдельной волной.")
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
        if (!card) {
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
                    "Свободный лимит считается как лимит минус долг и в свои деньги не входит.",
            )
            if (parseKop(account.debt).v > parseKop(account.limit).v && parseKop(account.limit).v > 0L) {
                WizardNote("Долг больше лимита: проверьте числа из приложения банка.", color = Kit.Warn)
            }
            KitLabel("Условия карты")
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
                    label = "Минимум, %",
                    value = account.minPct,
                    tag = "wizard-account-min-pct-$index",
                    numeric = true,
                    modifier = Modifier.weight(1f),
                ) { v -> WizardDraftStore.change { d -> d.withAccount(index) { it.copy(minPct = percentInput(v)) } } }
                WizardField(
                    label = "Минимум, ₽",
                    value = account.minFixed,
                    tag = "wizard-account-min-fixed-$index",
                    numeric = true,
                    suffix = "₽",
                    modifier = Modifier.weight(1f),
                ) { v -> WizardDraftStore.change { d -> d.withAccount(index) { it.copy(minFixed = moneyInput(v)) } } }
            }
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
            WizardNote("Минимальный платёж входит в обязательства месяца, а проценты считаются по ставке после льготы.")
        }
        val ready = account.name.isNotBlank() && (card || account.balance.isNotBlank())
        KitButton(
            "Сохранить счёт",
            Modifier.testTag("wizard-account-save-" + index),
            secondary = true,
            enabled = ready,
        ) { onSaved() }
        if (saved) {
            WizardNote(
                "Счёт сохранён: остаток " + rubText(parseKop(account.balance)) + " ₽ учтён в деньгах на начало.",
                Modifier.testTag("wizard-account-saved-" + index),
                color = Kit.Green,
            )
        } else if (!ready) {
            WizardNote("Название и остаток нужны, чтобы сохранить счёт.")
        }
    }
}

/** Шаг «Кредиты и карты»: остаток, ставка, платёж и день. */
@Composable
private fun LoansStep(draft: WizardDraft) {
    WizardNote("Если кредитов нет, нажмите «Пропустить».")
    draft.loans.forEachIndexed { i, loan -> LoanCard(i, loan) }
    WizardLink("Добавить кредит", "wizard-loan-add", color = Kit.Accent) {
        WizardDraftStore.change { it.copy(loans = it.loans + DraftLoan()) }
    }
    WizardNote("Выберите, как задан кредит: по платежу из банка или по сумме, дате выдачи, ставке и сроку. График посчитается сам.")
}

@Composable
private fun LoanCard(index: Int, loan: DraftLoan) {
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
        WizardChips {
            WizardChoice(
                title = "Аннуитет",
                selected = annuity,
                tag = "wizard-loan-kind-$index-annuity",
                icon = KitIcon.BARS,
                hint = "платёж одинаковый",
            ) {
                WizardDraftStore.change { d -> d.withLoan(index) { it.copy(kind = PaymentKind.ANNUITY) } }
            }
            WizardChoice(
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
    }
}
