package com.wolfpaw.consigliere.ui.screens.data

import com.wolfpaw.consigliere.ui.kit.KitIcon
import com.wolfpaw.consigliere.ui.screens.money.dateText
import com.wolfpaw.consigliere.ui.kit.KitType
import com.wolfpaw.consigliere.ui.kit.MenuLine
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import com.wolfpaw.consigliere.core.finance.movesDebit
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wolfpaw.consigliere.core.model.Account
import com.wolfpaw.consigliere.core.model.DisplayList
import com.wolfpaw.consigliere.core.model.Profile
import com.wolfpaw.consigliere.core.model.accountsInDisplayOrder
import com.wolfpaw.consigliere.core.model.incomesInDisplayOrder
import com.wolfpaw.consigliere.core.model.jobsInDisplayOrder
import com.wolfpaw.consigliere.core.model.loansInDisplayOrder
import com.wolfpaw.consigliere.core.model.pensionsInDisplayOrder
import com.wolfpaw.consigliere.core.model.portfoliosInDisplayOrder
import com.wolfpaw.consigliere.core.model.toolsInDisplayOrder
import com.wolfpaw.consigliere.core.model.withholdingsInDisplayOrder
import com.wolfpaw.consigliere.core.series.activeVersion
import com.wolfpaw.consigliere.core.series.seriesEntries
import com.wolfpaw.consigliere.core.series.seriesFirstVersion
import com.wolfpaw.consigliere.core.series.seriesIdsInDisplayOrder
import com.wolfpaw.consigliere.ui.AppState
import com.wolfpaw.consigliere.ui.Tab
import com.wolfpaw.consigliere.ui.BackLevel
import com.wolfpaw.consigliere.ui.NavLevelKind
import com.wolfpaw.consigliere.ui.NestedScreen
import com.wolfpaw.consigliere.ui.categories.ALL_CATEGORIES
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitCard
import com.wolfpaw.consigliere.ui.kit.KitLabel
import com.wolfpaw.consigliere.ui.kit.KitRow
import com.wolfpaw.consigliere.ui.kit.KitStrip
import com.wolfpaw.consigliere.ui.kit.KitTitle
import com.wolfpaw.consigliere.ui.kit.accessibleClick
import com.wolfpaw.consigliere.ui.kit.rubText
import com.wolfpaw.consigliere.ui.screens.settings.SettingsSheet

/**
 * «Мои данные»: всё, из чего складывается расчёт (4.01).
 *
 * Пять главных частей открываются своим экраном, а не прокруткой к месту в общем списке
 * (решение владельца 30.11, `B-198`). На корне остаётся то, что человек ищет без раздела:
 * настройки, уведомления банка и учебный пример. Второго расчёта здесь нет: остатки кредитов,
 * долг и доступный лимит карт, свои деньги счетов, удержания и горизонт серий берутся из
 * одного `FinanceSnapshot` (см. [dataScreenModel]).
 *
 * Открытый раздел это один уровень навигации: «Назад» возвращает к списку, а не закрывает приложение.
 */
@Composable
fun DataScreen(state: AppState) {
    // «Данные» открываются настройками: в них профили, учебный пример и остальные настройки.
    // Отдельного корневого листа нет (слова владельца 07.12).
    val opened = state.dataSection ?: Section.SETTINGS
    val close: () -> Unit = {
        if (opened == Section.SETTINGS) state.tab = Tab.MONEY else state.dataSection = Section.SETTINGS
    }
    NestedScreen { SectionView(state, opened, close, openPart = { state.dataSection = it }) }
}

/** Куда ведёт вкладка полосы: настройки это свой экран, остальные пять это части «Данных». */
private fun sectionOf(jump: DataJump): Section =
    if (jump == DataJump.SETTINGS) Section.SETTINGS else Section.Part(jump)

/**
 * Настройки своим экраном с той же полосой разделов, что у частей «Данных»: у настроек есть
 * своя вкладка (решение владельца 03.12), и она подсвечена, пока экран открыт.
 */
@Composable
private fun DataSettingsScreen(
    state: AppState,
    onClose: () -> Unit,
    onSwitch: (DataJump) -> Unit,
    onProfiles: () -> Unit,
    onOpen: (Section) -> Unit,
) {
    // Уровень «Назад» ставит сам лист настроек: второй такой же закрывал бы два уровня за раз.
    var settings by remember { mutableStateOf(false) }
    var budgetPage by remember { mutableStateOf<Section?>(null) }
    val page = budgetPage
    if (page != null) {
        NestedScreen {
            SectionView(state, page, { budgetPage = null }, onOpen)
        }
        return
    }
    if (settings) {
        SettingsSheet(
            state = state,
            onClose = { settings = false },
            onLevel = { budgetPage = Section.LEVEL },
            onRemainder = { budgetPage = Section.REMAINDER },
            onFinance = { budgetPage = Section.Finance },
            showHeader = true,
        )
        return
    }
    BackLevel(NavLevelKind.SCREEN, onClose)
    val profile = state.profile
    val cards = profile?.accounts.orEmpty().filter { it.kind == Account.Kind.CREDIT_CARD }
    val card = cards.singleOrNull()
    val amounts = state.financeSnapshot?.cards?.find { it.id == card?.id }
    val minimum = amounts?.nextMinimum
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(Kit.ScreenPad),
        verticalArrangement = Arrangement.spacedBy(Kit.BlockGap)) {
        KitTitle("Данные")
        if (profile?.jobs?.isNotEmpty() == true) {
            KitCard {
                MenuLine(KitIcon.CASH, "Сверка зарплаты", "Сколько пришло · Разница по статьям · Листки", "data-payroll") {
                    onOpen(Section.PAYMENTS)
                }
            }
        }
        KitLabel("Счета и обязательства")
        KitCard {
            MenuLine(KitIcon.WALLET, "Счета и остатки", "Свои деньги, накопления, вклады", "data-jump-accounts") {
                onSwitch(DataJump.ACCOUNTS)
            }
            MenuLine(KitIcon.CARD_CREDIT, "Кредитные карты",
                when {
                    minimum != null -> (if (minimum.bank) "По банку " else "В плане ") + rubText(minimum.left) + " ₽ до " + dateText(minimum.date)
                    card != null -> card.name + " · Указать платёж из банка"
                    else -> "Лимиты, выписки, льготный период"
                }, "settings-cards") { onOpen(if (card == null) Section.CARDS else Section.Card(card.id.v)) }
            MenuLine(KitIcon.CASH, "Доходы", "Зарплата, пенсия, другие поступления", "data-jump-income") { onSwitch(DataJump.INCOME) }
            MenuLine(KitIcon.BANK, "Кредиты и платежи", "Договоры, регулярные расходы, удержания", "data-jump-debts") {
                onSwitch(DataJump.DEBTS)
            }
        }
        KitLabel("Управление")
        KitCard {
            MenuLine(KitIcon.BARS, "Отчёты", "Расходы по категориям и итоги года", "data-jump-reports") { onSwitch(DataJump.REPORTS) }
            MenuLine(KitIcon.PERSON, "Профили и копии", state.profileName, "data-profiles") { onProfiles() }
            MenuLine(KitIcon.SLIDERS, "Настройки", "Бюджет, напоминания, тема и код входа", "data-jump-settings") { settings = true }
        }
        KitRow("Валюты и курсы", Modifier.testTag("data-jump-currencies"), onClick = { onSwitch(DataJump.CURRENCIES) })
    }
}

/** Что открыто поверх списка: лист записи, отчёт, настройки или часть «Данных» своим экраном. */
@Composable
private fun SectionView(
    state: AppState,
    opened: Section,
    close: () -> Unit,
    openPart: (Section) -> Unit,
) {
    when (opened) {
        Section.ACCOUNTS -> AccountsSheet(state, close)
        Section.SETTINGS -> DataSettingsScreen(
            state = state,
            onClose = close,
            onSwitch = { next -> openPart(sectionOf(next)) },
            onProfiles = { openPart(Section.PROFILES) },
            onOpen = { openPart(it) },
        )
        Section.LOANS -> LoansSheet(state, close)
        Section.JOBS -> JobsSheet(state, close)
        Section.INCOMES -> IncomesSheet(state, close)
        Section.PENSIONS -> PensionsSheet(state, close)
        Section.WITHHOLDS -> WithholdingsSheet(state, close)
        Section.CATEGORIES -> CategoriesSheet(state, close)
        Section.PAYMENTS -> PaymentsSheet(state, close)
        Section.CALENDAR -> CalendarSheet(state, state.profile?.jobs?.firstOrNull()?.id, close)
        Section.PERIODS -> PeriodsSheet(state, close)
        Section.LEVEL -> LevelSheet(state, close)
        Section.REMAINDER -> RemainderSheet(state, close)
        Section.REPORT -> ReportSheet(state, close)
        Section.PROFILES -> ProfilesSheet(state, onClose = close)
        Section.MONTH_REPORT -> SpendReportSheet(state, close)
        Section.CURRENCIES -> CurrenciesSheet(state, close)
        Section.INVEST -> InvestSheet(state, close)
        Section.Finance -> FinanceScreen(state, close)
        is Section.Part -> DataPartScreen(
            state = state,
            jump = opened.jump,
            onClose = close,
            onSwitch = { next -> openPart(sectionOf(next)) },
        )
        is Section.Job -> JobsSheet(state, close, openId = opened.id)
        is Section.Income -> IncomesSheet(state, close, openId = opened.id)
        is Section.Pension -> PensionsSheet(state, close, openId = opened.id)
        is Section.Loan -> LoansSheet(state, close, openId = opened.id)
        is Section.Account -> AccountsSheet(state, close, openId = opened.id)
        Section.CARDS -> AccountsSheet(state, close, onlyKind = Account.Kind.CREDIT_CARD)
        is Section.Card -> CardSheet(state, opened.id, close)
        is Section.Series -> com.wolfpaw.consigliere.ui.screens.money.SeriesSheet(
            state,
            com.wolfpaw.consigliere.core.model.SeriesId(opened.id),
            close,
        )
        is Section.Portfolio -> PortfolioScreen(state, opened.id, close)
    }
}

/**
 * Экран одной части «Данных»: своя полоса сверху и только её карточки.
 *
 * Так человек не ищет нужную карточку прокруткой двух десятков, а видит часть целиком
 * (решение владельца 30.11, `B-198`).
 */
@Composable
private fun DataPartScreen(state: AppState, jump: DataJump, onClose: () -> Unit, onSwitch: (DataJump) -> Unit) {
    val p = state.profile
    // Часть это полноценный уровень: «Назад» возвращает к списку частей, а не в другую вкладку.
    BackLevel(NavLevelKind.SCREEN, onClose)
    // Внутри части свои листы: запись, серия, портфель. Это второй уровень, «Назад» возвращает сюда.
    var inner by remember { mutableStateOf<Section?>(null) }
    val open: (Section) -> Unit = { next ->
        if (next is Section.Part) onSwitch(next.jump) else inner = next
    }
    val openedInner = inner
    if (openedInner != null) {
        NestedScreen { SectionView(state, openedInner, { inner = null }, { next -> if (next is Section.Part) onSwitch(next.jump) }) }
        return
    }
    Column(Modifier.fillMaxSize()) {
        KitStrip {
            Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                com.wolfpaw.consigliere.ui.kit.KitIconButton(KitIcon.LEFT, "К разделам", onClick = onClose)
                DataJumpBar(Modifier.weight(1f), current = jump) { picked ->
                if (picked != jump) onSwitch(picked)
                }
            }
        }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(start = Kit.ScreenPad, end = Kit.ScreenPad, bottom = Kit.ScreenPad),
            verticalArrangement = Arrangement.spacedBy(Kit.BlockGap),
        ) {
            if (p == null) {
                KitLabel("Профиль ещё не создан. Начните с мастера.")
                return@Column
            }
            when (jump) {
                // «Доходы» это только деньги, которые приходят: работы, разовые, пенсии, проценты.
                // Уровень, удержания и постоянные расходы отсюда ушли (слова владельца 09.12, `B-415`).
                DataJump.INCOME -> IncomeCard(state, p) { open(it) }
                // «Обязательства» это всё, что надо платить каждый месяц: постоянные расходы,
                // удержания, кредиты и карты.
                DataJump.DEBTS -> {
                    LoansCard(state, p) { open(it) }
                    CardsCard(state, p) { open(it) }
                    SeriesCard(state, p) { open(it) }
                    WithholdsCard(state, p) { open(it) }
                }
                DataJump.ACCOUNTS -> {
                    AccountsCard(state, p) { open(it) }
                    InvestCard(state, p) { open(it) }
                }
                DataJump.CURRENCIES -> CurrenciesCard(state, p) { open(it) }
                DataJump.REPORTS -> {
                    ReportsCard { open(it) }
                    CategoriesCard(p) { open(it) }
                }
                // Настройки открываются своим экраном (Section.SETTINGS) и частью «Данных» не бывают.
                DataJump.SETTINGS -> Unit
            }
        }
    }
}


/** Доходы: работа, подработка, пенсия и всё, что вокруг выплат. */
@Composable
private fun IncomeCard(state: AppState, p: Profile, open: (Section) -> Unit) {
    KitCard {
        CardHead("Доходы") { open(Section.JOBS) }
        if (p.jobs.isEmpty() && p.incomes.isEmpty() && p.pensions.isEmpty()) {
            KitLabel("нет · работа, подработка, пенсия")
        }
        val jobs = p.jobsInDisplayOrder()
        val jobIds = jobs.map { it.id.v }
        jobs.forEachIndexed { index, j ->
            key(j.id.v) {
                DragRow(j.name, index, "display-handle-jobs-" + index, onMove = { delta ->
                    reorderDisplayList(state, DisplayList.JOBS, jobIds, index, delta)
                }) {
                    // Условия на сегодня, а не последняя редакция: будущая индексация не должна
                    // показывать зарплату, которой ещё нет.
                    val terms = j.termsAt(state.asOf)
                    val hourly = jobHourlyOn(j, state.asOf)
                    // Почасовая работа называет ставку в час: ноль рублей оклада ничего не говорит человеку.
                    val paid = if (hourly && terms.hourlyRate.v > 0L) {
                        rubText(terms.hourlyRate) + "\u00A0₽ в час · " + terms.advanceDay + " и " + terms.salaryDay + " числа"
                    } else {
                        rubText(terms.salary) + "\u00A0₽ · " + terms.advanceDay + " и " + terms.salaryDay + " числа"
                    }
                    KitRow(
                        j.name,
                        value = paid,
                        onClick = { open(Section.Job(j.id.v)) },
                        wide = true,
                    )
                }
            }
        }
        // Аренда и подработка живут здесь: это доходы в свой день, без табеля и отпускных.
        val incomes = p.incomesInDisplayOrder()
        val incomeIds = incomes.map { it.id.v }
        incomes.forEachIndexed { index, s ->
            key(s.id.v) {
                DragRow(s.name.ifBlank { s.kind.label }, index, "display-handle-incomes-" + index, onMove = { delta ->
                    reorderDisplayList(state, DisplayList.INCOMES, incomeIds, index, delta)
                }) {
                    KitRow(
                        s.name.ifBlank { s.kind.label },
                        value = incomeRowText(s),
                        onClick = { open(Section.Income(s.id.v)) },
                        wide = true,
                    )
                }
            }
        }
        // Пенсия это такой же доход в свой день, поэтому она живёт в этой же карточке: решение
        // владельца 29.11 (`B-116`), одна карточка вместо двух. Свои условия пенсии открывают лист.
        if (p.pensions.isEmpty()) {
            KitRow("Пенсия", value = "нет", onClick = { open(Section.PENSIONS) })
        } else {
            val pensions = p.pensionsInDisplayOrder()
            val pensionIds = pensions.map { it.id.v }
            pensions.forEachIndexed { index, pension ->
                key(pension.id.v) {
                    DragRow(pensionTitle(pension), index, "display-handle-pensions-" + index, onMove = { delta ->
                        reorderDisplayList(state, DisplayList.PENSIONS, pensionIds, index, delta)
                    }) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            KitRow(
                                pensionTitle(pension),
                                value = pensionRowText(pension, state.asOf),
                                onClick = { open(Section.Pension(pension.id.v)) },
                            )
                            if (pension.indexations.isNotEmpty()) KitLabel(indexationsText(pension.indexations))
                        }
                    }
                }
            }
            KitLabel("Сумма берётся из выписки СФР, индексация это прогноз.")
        }
        KitRow("Доход не по окладу", onClick = { open(Section.INCOMES) })
        KitRow("Сверка зарплаты", onClick = { open(Section.PAYMENTS) })
        KitRow("Личный календарь", onClick = { open(Section.CALENDAR) })
        // Решение 24.11: месяц делится на периоды, по умолчанию датами выплат.
        KitRow(
            "Периоды месяца",
            value = if (p.periodStarts.isEmpty()) "по датам выплат" else p.periodStarts.joinToString(", ") + " числа",
            onClick = { open(Section.PERIODS) },
        )
    }
}

@Composable
private fun WithholdsCard(state: AppState, p: Profile, open: (Section) -> Unit) {
    KitCard {
        CardHead("Удержания") { open(Section.WITHHOLDS) }
        if (p.withholdings.isEmpty()) {
            KitLabel("нет · алименты, исполнительные листы, взносы")
        } else {
            // Строки месяца берутся из того же снимка, что и весь экран: из них видно,
            // что удержали и что не влезло в предел выплаты.
            val snapshot = state.financeSnapshot
            val model = remember(snapshot) { snapshot?.let(::dataScreenModel) }
            val lines = model?.withholdings.orEmpty()
            if (model == null) {
                KitLabel("Расчёт неполный: суммы удержаний не показаны", color = Kit.Warn)
            }
            val withholdings = p.withholdingsInDisplayOrder()
            val withholdingIds = withholdings.map { it.id.v }
            withholdings.forEachIndexed { index, w ->
                val title = w.name.ifBlank { "Удержание" }
                key(w.id.v) {
                    DragRow(title, index, "display-handle-withholdings-" + index, onMove = { delta ->
                        reorderDisplayList(state, DisplayList.WITHHOLDINGS, withholdingIds, index, delta)
                    }) {
                        val how = if (w.shareBp.v > 0) com.wolfpaw.consigliere.ui.screens.money.bpText(w.shareBp) + " %" else "${rubText(w.amount)}\u00A0₽"
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            KitRow(title, value = how + " с " + w.from.d + "." + w.from.m)
                            withholdMonthLine(w.id, lines, state.asOf.ym)?.let { month ->
                                KitLabel(month, Modifier.testTag("withhold-month-" + w.id.v))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LoansCard(state: AppState, p: Profile, open: (Section) -> Unit) {
    KitCard {
        CardHead("Кредиты") { open(Section.LOANS) }
        val loans = p.loansInDisplayOrder()
        if (loans.isEmpty()) KitLabel("нет")
        // Остаток кредита на дату снимка, а не поле профиля: одно число с графиком и «Деньгами».
        val snapshot = state.financeSnapshot
        val model = remember(snapshot) { snapshot?.let(::dataScreenModel) }
        val loanIds = loans.map { it.id.v }
        loans.forEachIndexed { index, l ->
            key(l.id.v) {
                DragRow(l.name, index, "display-handle-loans-" + index, onMove = { delta ->
                    reorderDisplayList(state, DisplayList.LOANS, loanIds, index, delta)
                }) {
                    val left = model?.loanBalance(l.id)
                    val payment = model?.loanPayment(l.id)
                    val due = snapshot?.loanSchedule?.asSequence()?.filter { it.loanId == l.id }
                        ?.flatMap { it.debits.asSequence() }?.filter { !it.early && it.date >= state.asOf && it.amount.v > 0L }
                        ?.minByOrNull { it.date }
                    val whenDue = if (due == null) "" else "\n" +
                        (if (due.date == state.asOf) "Сегодня" else dateText(due.date)) + " · " +
                        rubText(due.amount) + " ₽"
                    val rule = if (l.movesDebit) "Перенос на рабочий день" else "Без переноса"
                    val leftWords = if (left != null) " · остаток ${rubText(left)}\u00A0₽" else ""
                    KitRow(
                        l.name,
                        // Платёж из снимка: у дифференцированного это строка графика, а не поле профиля.
                        value = if (payment != null) {
                            if (left != null && left.v == 0L && due == null) "Погашен"
                            else if (due != null) "Долг " + rubText(left ?: l.balance) + " ₽" + whenDue + "\n" + rule
                            else rubText(payment) + "\u00A0₽ за месяц" + leftWords
                        } else {
                            "сумма не рассчитана"
                        },
                        onClick = { open(Section.Loan(l.id.v)) },
                        wide = true,
                    )
                }
            }
        }
    }
}

/** Кредитные карты отдельной карточкой: счета этого вида тянутся тем же порядком счетов. */
@Composable
private fun CardsCard(state: AppState, p: Profile, open: (Section) -> Unit) {
    KitCard {
        CardHead("Кредитные карты") { open(Section.CARDS) }
        val all = p.accountsInDisplayOrder()
        val allIds = all.map { it.id.v }
        val cards = all.filter { it.kind == Account.Kind.CREDIT_CARD }
        if (cards.isEmpty()) KitLabel("нет")
        val snapshot = state.financeSnapshot
        val model = remember(snapshot) { snapshot?.let(::dataScreenModel) }
        val cardIds = cards.map { it.id.v }
        cards.forEachIndexed { index, c ->
            key(c.id.v) {
                DragRow(c.name, index, "display-handle-cards-" + index, onMove = { delta ->
                    reorderDisplayList(state, DisplayList.ACCOUNTS, allIds, index, delta, subsetIds = cardIds)
                }) {
                    val money = model?.cardNumbers(c.id)
                    val bill = snapshot?.cards?.find { it.id == c.id }?.nextMinimum
                    KitRow(
                        c.name,
                        // То же число, что в карточке карты и на главном, названное коротко тем же словом.
                        value = if (money != null) {
                            (bill?.let { (if (it.bank) "По банку " else "В плане ") + rubText(it.left) +
                                " ₽ до " + it.date.d + "." + it.date.m + "\n" } ?: "") + "долг " + rubText(money.debt) + "\u00A0₽, доступно " + rubText(money.available) + "\u00A0₽"
                        } else {
                            "сумма не рассчитана"
                        },
                        onClick = { open(Section.Card(c.id.v)) },
                        wide = true,
                    )
                }
            }
        }
    }
}

@Composable
private fun AccountsCard(state: AppState, p: Profile, open: (Section) -> Unit) {
    KitCard {
        CardHead("Счета") { open(Section.ACCOUNTS) }
        val accounts = p.accountsInDisplayOrder()
        if (accounts.isEmpty()) {
            KitLabel("нет")
        } else {
            // Свои деньги счетов и долг карт на дату снимка: один результат на всех экранах.
            val snapshot = state.financeSnapshot
            val model = remember(snapshot) { snapshot?.let(::dataScreenModel) }
            val accountIds = accounts.map { it.id.v }
            accounts.forEachIndexed { index, a ->
                val card = a.kind == Account.Kind.CREDIT_CARD
                key(a.id.v) {
                    DragRow(a.name, index, "display-handle-accounts-" + index, onMove = { delta ->
                        reorderDisplayList(state, DisplayList.ACCOUNTS, accountIds, index, delta)
                    }) {
                        val money = if (card) model?.cardNumbers(a.id) else null
                        val own = if (card) null else model?.accountOwn(a.id)
                        // Дата сверки у каждого счёта своя: по ней видно, какому остатку верить.
                        val seen = p.observationsOf(a.id).lastOrNull()?.date
                        // Валюта на экране знаком, а не кодом (`B-528`): «100 000 ₽», как в листе счетов.
                        val sign = com.wolfpaw.consigliere.core.signOf(a.currency)
                        val amount = when {
                            money != null -> "долг " + rubText(money.debt) + "\u00A0" + sign
                            own != null -> rubText(own) + "\u00A0" + sign
                            else -> "сумма не рассчитана"
                        }
                        KitRow(
                            a.name,
                            value = amount + " · " +
                                (seen?.let { "сверен " + com.wolfpaw.consigliere.ui.screens.money.dateText(it) }
                                    ?: "не сверялся"),
                            onClick = { open(if (card) Section.Card(a.id.v) else Section.Account(a.id.v)) },
                            wide = true,
                        )
                    }
                }
            }
        }
        // Счёт в чужой валюте без курса: рубли по нему не считаются, и человек должен это видеть здесь.
        val withoutRate = accountsWithoutRate(p, state.asOf)
        if (withoutRate.isNotEmpty()) {
            KitLabel(
                "Курса ждут: " + withoutRate.joinToString(", ") { it.name } +
                    ". В рубли они попадут, когда появится курс.",
                color = Kit.Warn,
            )
        }
    }
}

@Composable
private fun CurrenciesCard(state: AppState, p: Profile, open: (Section) -> Unit) {
    KitCard {
        CardHead("Валюты и курсы") { open(Section.CURRENCIES) }
        val needed = rateCurrencies(p)
        if (needed.isEmpty()) {
            KitLabel("нет · курс нужен только для счетов в чужой валюте")
        } else {
            needed.forEach { code ->
                val currency = com.wolfpaw.consigliere.core.Currencies.of(code)
                KitRow(currency.code + " · " + currency.name, value = rateLine(p, code, state.asOf))
                // Связанные счета: человек видит, какие суммы зависят от этого курса, и открывает счёт.
                p.accountsInDisplayOrder().filter { it.currency == code }.forEach { a ->
                    KitRow(
                        "  " + a.name,
                        value = rubText(a.balance) + "\u00A0" + code,
                        onClick = { open(Section.Account(a.id.v)) },
                    )
                }
            }
        }
    }
}

@Composable
private fun SeriesCard(state: AppState, p: Profile, open: (Section) -> Unit) {
    KitCard {
        KitTitle("Платежи и переводы по расписанию")
        val ids = p.seriesIdsInDisplayOrder()
        if (ids.isEmpty()) {
            KitLabel("нет · траты и доходы по расписанию")
        } else {
            // Горизонт тот же, что у снимка: серии ищутся только в посчитанных месяцах.
            val snapshot = state.financeSnapshot
            val model = remember(snapshot) { snapshot?.let(::dataScreenModel) }
            val horizon = model?.horizon ?: state.asOf
            val shown = ids.mapNotNull { id ->
                (activeVersion(p.seriesVersions, id, state.asOf) ?: p.seriesFirstVersion(id))?.let { id to it }
            }
            val idStrings = shown.map { it.first.v }
            shown.forEachIndexed { index, pair ->
                val (id, version) = pair
                val title = when (version.kind) {
                    com.wolfpaw.consigliere.core.model.OpKind.TRANSFER ->
                        if (version.note.isBlank() || version.note.trim().equals("Доход", ignoreCase = true)) "Перевод"
                        else "Перевод · " + version.note
                    else -> version.note.ifBlank { "Повтор" }
                }
                key(id.v) {
                    DragRow(title, index, "display-handle-series-" + index, onMove = { delta ->
                        reorderDisplayList(state, DisplayList.SERIES, idStrings, index, delta)
                    }) {
                        val next = seriesEntries(p.seriesVersions, p.seriesExceptions, id, state.asOf, horizon)
                            .firstOrNull()?.date
                        val sign = if (version.kind == com.wolfpaw.consigliere.core.model.OpKind.INCOME) "+" else ""
                        KitRow(
                            title,
                            value = sign + com.wolfpaw.consigliere.ui.screens.money.seriesDirection(
                                version,
                                p.accounts.associate { it.id.v to it.name },
                            )?.plus(" · ") .orEmpty() +
                                com.wolfpaw.consigliere.ui.screens.money.seriesRowText(version) +
                                (next?.let { " · ближайшее " + it.d + "." + it.m + "." + it.y } ?: " · дат нет"),
                            onClick = { open(Section.Series(id.v)) },
                        )
                    }
                }
            }
        }
        if (ids.isNotEmpty()) KitLabel("Нажмите на строку, чтобы изменить сумму или пропустить дату.")
    }
}

@Composable
private fun InvestCard(state: AppState, p: Profile, open: (Section) -> Unit) {
    KitCard {
        CardHead("Вложения") { open(Section.INVEST) }
        val tools = p.toolsInDisplayOrder()
        val portfolios = p.portfoliosInDisplayOrder()
        if (tools.isEmpty() && portfolios.isEmpty()) {
            KitLabel("нет · инструменты и портфели: банк, рынок, крипта, опцион")
        } else {
            val toolIds = tools.map { it.id.v }
            tools.forEachIndexed { index, tool ->
                key(tool.id.v) {
                    DragRow(tool.name, index, "display-handle-tools-" + index, onMove = { delta ->
                        reorderDisplayList(state, DisplayList.TOOLS, toolIds, index, delta)
                    }) {
                        KitRow(tool.name, value = toolRowText(tool, p.accounts), wide = true)
                    }
                }
            }
            val portfolioIds = portfolios.map { it.id.v }
            portfolios.forEachIndexed { index, portfolio ->
                key(portfolio.id.v) {
                    DragRow(portfolio.name, index, "display-handle-portfolios-" + index, onMove = { delta ->
                        reorderDisplayList(state, DisplayList.PORTFOLIOS, portfolioIds, index, delta)
                    }) {
                        KitRow(
                            portfolio.name,
                            value = portfolioRowText(portfolio, p.tools),
                            onClick = { open(Section.Portfolio(portfolio.id.v)) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ReportsCard(open: (Section) -> Unit) {
    KitCard {
        KitTitle("Отчёты")
        KitRow("Записано расходов за месяц", onClick = { open(Section.MONTH_REPORT) })
        KitRow("Отчёт за год", onClick = { open(Section.REPORT) })
    }
}

@Composable
private fun CategoriesCard(p: com.wolfpaw.consigliere.core.model.Profile, open: (Section) -> Unit) {
    KitCard {
        CardHead("Категории") { open(Section.CATEGORIES) }
        KitLabel(com.wolfpaw.consigliere.ui.categories.categoriesSummary(p))
    }
}

/**
 * Заголовок карточки, которая открывает раздел: справа тонкая стрелка.
 * Без неё нажимаемая карточка выглядит как обычная и человек её не пробует.
 */
@Composable
private fun CardHead(title: String, onOpen: () -> Unit) {
    // Нажимается заголовок, а не вся карточка: внутри карточки есть свои строки-действия,
    // и общее нажатие на всю карточку озвучивалось бы безымянной кнопкой вокруг них.
    androidx.compose.foundation.layout.Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = com.wolfpaw.consigliere.ui.kit.Kit.Touch)
            .accessibleClick(onOpen, "Открыть раздел «" + title + "»")
            .testTag("data-open-" + title),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
    ) {
        KitTitle(title)
        com.wolfpaw.consigliere.ui.kit.KitChevron()
    }
}

/** Пять частей «Данных»: каждая открывает свой экран. */
internal enum class DataJump(val title: String) {
    INCOME("Доходы"),
    DEBTS("Обязательства"),
    ACCOUNTS("Счета"),
    CURRENCIES("Валюты"),
    REPORTS("Отчёты"),

    /** Своя вкладка настроек (решение владельца 03.12): раньше это была карточка на корне. */
    SETTINGS("Все данные"),
}

/** Подпись кнопки для озвучивания. */
internal fun jumpLabel(jump: DataJump): String = "Открыть раздел «" + jump.title + "»"

/** Та же подпись с пометкой, что этот раздел открыт сейчас. */
internal fun jumpTalk(jump: DataJump, current: Boolean): String =
    jumpLabel(jump) + if (current) ", вы здесь" else ""

/**
 * Кегль подписи вкладки: мелкий, чтобы длинное название не резалось в тесной вкладке.
 *
 * Раньше в сетке стоял кегль 13 sp, и «Обязательства» на 320 dp обрезались. Мелкая подпись
 * осталась, но раскладка теперь другая: вкладки идут одной лентой и листаются.
 */
internal const val DATA_TAB_SP = 13f

/**
 * Полоса частей: шесть вкладок одной лентой, которая листается вбок.
 *
 * Слова владельца 10.12: вкладки не должны вставать в два ряда, нужна прокрутка. Поэтому
 * на телефоне все шесть идут одной строкой, каждая по своей подписи и не уже 64 dp,
 * а не влезающие уходят за правый край и достаются сдвигом. Слова владельца 08.12 о сетке
 * три на два отменены.
 */
@Composable
private fun DataJumpBar(modifier: Modifier = Modifier, current: DataJump?, onJump: (DataJump) -> Unit) {
    // Лента помнит свою прокрутку и подводит активную вкладку: «Настройки» стоят за правым краем,
    // и без подводки человек не видел, какой раздел открыт (`B-492`).
    val state = androidx.compose.foundation.lazy.rememberLazyListState()
    val index = DataJump.entries.indexOf(current).coerceAtLeast(0)
    LaunchedEffect(current) {
        if (current != null) state.animateScrollToItem(index)
    }
    androidx.compose.foundation.lazy.LazyRow(
        modifier
            .fillMaxWidth()
            .background(Kit.Bg)
            .padding(horizontal = Kit.ScreenPad, vertical = 4.dp),
        state = state,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        items(DataJump.entries.size) { i ->
            val jump = DataJump.entries[i]
            DataJumpTab(
                jump = jump,
                selected = jump == current,
                onJump = onJump,
                modifier = Modifier.widthIn(min = 64.dp),
                labelSp = DATA_TAB_SP,
                sidePad = 8.dp,
            )
        }
    }
}

/** Один раздел полосы: тот же вид, что у набора «Плана». */
@Composable
private fun DataJumpTab(
    jump: DataJump,
    selected: Boolean,
    onJump: (DataJump) -> Unit,
    modifier: Modifier = Modifier,
    labelSp: Float = KitType.Label,
    sidePad: androidx.compose.ui.unit.Dp = Kit.Space12,
) {
    Box(
        modifier
            .heightIn(min = Kit.Touch)
            .background(
                if (selected) Kit.Selected else Kit.Surface,
                androidx.compose.foundation.shape.RoundedCornerShape(Kit.RadiusSmall),
            )
            .accessibleClick({ onJump(jump) }, jumpTalk(jump, selected))
            .padding(horizontal = sidePad)
            .testTag("data-jump-" + jump.name.lowercase()),
        contentAlignment = androidx.compose.ui.Alignment.Center,
    ) {
        Text(
            jump.title,
            color = if (selected) Kit.Accent else Kit.Text,
            fontSize = labelSp.sp,
            maxLines = 1,
            softWrap = false,
            fontWeight = if (selected) androidx.compose.ui.text.font.FontWeight.SemiBold else androidx.compose.ui.text.font.FontWeight.Normal,
        )
    }
}

/** Раздел «Данных», открытый вместо списка разделов. */
internal sealed interface Section {
    data object ACCOUNTS : Section
    data object CARDS : Section
    data object SETTINGS : Section
    data object LOANS : Section
    data object JOBS : Section
    data object INCOMES : Section
    data object PENSIONS : Section
    data object WITHHOLDS : Section
    data object CATEGORIES : Section
    data object PAYMENTS : Section
    data object CALENDAR : Section
    data object PERIODS : Section
    data object LEVEL : Section
    data object REMAINDER : Section
    data object REPORT : Section
    data object MONTH_REPORT : Section
    data object CURRENCIES : Section
    data object INVEST : Section
    data object Finance : Section
    data object PROFILES : Section

    /** Одна из пяти главных частей: свой экран со своими карточками. */
    data class Part(val jump: DataJump) : Section

    /**
     * Строка списка открывает выбранную запись по номеру, а не раздел целиком: касание работы,
     * дохода, цели, кредита, счёта или карты ведёт в свою форму. Одинаковые на вид строки
     * реагируют одинаково.
     */
    data class Series(val id: String) : Section
    data class Portfolio(val id: String) : Section
    data class Job(val id: String) : Section
    data class Income(val id: String) : Section
    data class Pension(val id: String) : Section
    data class Loan(val id: String) : Section
    data class Account(val id: String) : Section
    data class Card(val id: String) : Section
}

/** Русское число с существительным: 1 счёт, 2 счёта, 5 счетов. */
private fun count(n: Int, one: String, few: String, many: String): String {
    val tail = n % 100
    val word = if (tail in 11..14) many else when (n % 10) {
        1 -> one
        2, 3, 4 -> few
        else -> many
    }
    return "$n $word"
}
