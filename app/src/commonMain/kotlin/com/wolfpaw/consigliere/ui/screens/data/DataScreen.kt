package com.wolfpaw.consigliere.ui.screens.data

import com.wolfpaw.consigliere.ui.kit.KitIcon
import com.wolfpaw.consigliere.ui.screens.money.dateText
import com.wolfpaw.consigliere.ui.kit.MenuLine
import androidx.compose.foundation.background
import com.wolfpaw.consigliere.core.finance.movesDebit
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitCard
import com.wolfpaw.consigliere.ui.kit.KitLabel
import com.wolfpaw.consigliere.ui.kit.KitRow
import com.wolfpaw.consigliere.ui.kit.KitStrip
import com.wolfpaw.consigliere.ui.kit.KitTitle
import com.wolfpaw.consigliere.ui.kit.accessibleClick
import com.wolfpaw.consigliere.ui.kit.rubText
import com.wolfpaw.consigliere.ui.screens.settings.SettingsSheet
import com.wolfpaw.consigliere.ui.kit.KitField
import com.wolfpaw.consigliere.ui.kit.KitIconButton
import com.wolfpaw.consigliere.ui.kit.KitButton
import com.wolfpaw.consigliere.ui.screens.money.ExplainSheet
import com.wolfpaw.consigliere.ui.screens.money.OpSheet

internal data class DataEntry(
    val section: Section, val title: String, val detail: String, val icon: KitIcon, val tag: String,
    val keywords: String = "",
)

internal fun dataDirectory(p: Profile?, name: String, query: String): Map<String, List<DataEntry>> {
    val accounts = p?.accounts.orEmpty()
    val cards = accounts.filter { it.kind == Account.Kind.CREDIT_CARD }
    val own = accounts.filterNot { it.kind == Account.Kind.CREDIT_CARD }
    val loans = p?.loans.orEmpty()
    val groups = linkedMapOf(
        "Деньги" to listOf(
            DataEntry(Section.ACCOUNTS, "Счета и остатки", if (own.isEmpty()) "Наличные, счета и вклады" else
                count(own.size, "счёт", "счёта", "счетов") + " · Свои деньги", KitIcon.WALLET, "data-jump-accounts", own.joinToString { it.name }),
            DataEntry(Section.CARDS, "Кредитные карты", if (cards.isEmpty()) "Добавить первую карту" else
                count(cards.size, "карта", "карты", "карт") + " · Лимиты и платежи", KitIcon.CARD_CREDIT, "settings-cards", cards.joinToString { it.name }),
            DataEntry(Section.CURRENCIES, "Валюты и курсы", "Курсы обмена по датам", KitIcon.CASH, "data-jump-currencies", "доллар евро usd eur"),
            DataEntry(Section.INVEST, "Вложения", "Портфели и инструменты", KitIcon.BARS, "data-invest", "инвестиции"),
        ),
        "Доходы" to listOf(
            DataEntry(Section.JOBS, "Работа и оклад", "Места работы и даты выплат", KitIcon.PERSON, "data-jump-income", "зарплата"),
            DataEntry(Section.PAYMENTS, "Зарплата", if (p?.jobs.isNullOrEmpty()) "Добавить место работы" else "Прогноз, поездки и сверка", KitIcon.CASH, "data-payroll"),
            DataEntry(Section.INCOMES, "Другие доходы", "Подработки и поступления", KitIcon.PLUS, "data-incomes"),
            DataEntry(Section.PENSIONS, "Пенсия", "Суммы и даты зачисления", KitIcon.BANK, "data-pensions"),
        ),
        "Обязательства" to listOf(
            DataEntry(Section.LOANS, "Кредиты", if (loans.isEmpty()) "Договоры и графики платежей" else
                count(loans.size, "договор", "договора", "договоров") + " · Графики платежей", KitIcon.BANK, "data-jump-debts"),
            DataEntry(Section.SCHEDULE, "Регулярные платежи", "Расходы, доходы и переводы", KitIcon.CLOCK, "data-schedule", "повторы расписание " + p?.bills.orEmpty().joinToString { it.name }),
            DataEntry(Section.WITHHOLDS, "Удержания", "Доли и фиксированные суммы", KitIcon.DOWN, "data-withholds"),
        ),
        "Календарь и учёт" to listOf(
            DataEntry(Section.CALENDAR, "Личный календарь", "Рабочие и выходные дни", KitIcon.CAL, "data-calendar"),
            DataEntry(Section.PERIODS, "Периоды месяца", "Границы расчётных периодов", KitIcon.CLOCK, "data-periods"),
            DataEntry(Section.CATEGORIES, "Категории", "Распределение расходов", KitIcon.TARGET, "data-categories"),
            DataEntry(Section.MONTH_REPORT, "Расходы за месяц", "Отчёт по категориям", KitIcon.BARS, "data-jump-reports"),
            DataEntry(Section.REPORT, "Отчёт за год", "Итоги по месяцам", KitIcon.BARS, "data-report"),
        ),
        "Управление" to listOf(
            DataEntry(Section.ORDER, "Порядок списков", "Перетащите строки в нужном порядке", KitIcon.UP, "data-order"),
            DataEntry(Section.PROFILES, "Профили и копии", name, KitIcon.PERSON, "data-profiles", "резерв пример"),
            DataEntry(Section.PREFERENCES, "Настройки", "Бюджет, напоминания, тема и код входа", KitIcon.SLIDERS, "data-jump-settings"),
        ),
    )
    fun normalize(text: String) = text.lowercase().replace('ё', 'е')
    val words = normalize(query).split(' ').filter { it.isNotBlank() }
    return groups.mapValues { (group, entries) ->
        entries.filter { row ->
            val text = normalize(listOf(group, row.title, row.detail, row.keywords).joinToString(" "))
            words.all { it in text }
        }
    }.filterValues { it.isNotEmpty() }
}

@Composable
fun DataScreen(state: AppState) {
    val opened = state.dataSection ?: Section.SETTINGS
    val scroll = rememberScrollState()
    val resultsScroll = rememberScrollState()
    var searching by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    val close: () -> Unit = { state.dataSection = null }
    if (opened != Section.SETTINGS) {
        NestedScreen { SectionView(state, opened, close, openPart = { state.dataSection = it }) }
        return
    }
    fun resetSearch() {
        searching = false
        query = ""
    }
    BackLevel(NavLevelKind.SCREEN) { if (searching) resetSearch() else state.tab = Tab.MONEY }
    val profile = state.profile
    val name = state.profileName
    val groups = remember(profile, name, query) { dataDirectory(profile, name, query) }
    Column(Modifier.fillMaxSize().padding(Kit.ScreenPad)) {
        KitStrip(compact = true) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                KitTitle("Данные")
                if (searching) KitButton("Сбросить") { resetSearch() }
                else KitIconButton(KitIcon.SEARCH, "Найти раздел") { searching = true }
            }
        }
        if (searching) KitField("Поиск", query, { query = it }, placeholder = "Раздел или название счёта", tag = "data-search")
        LaunchedEffect(query) { resultsScroll.scrollTo(0) }
        Column(Modifier.verticalScroll(if (searching) resultsScroll else scroll),
            verticalArrangement = Arrangement.spacedBy(Kit.BlockGap)) {
            if (groups.isEmpty()) KitLabel("Ничего не найдено. Попробуйте другое название.")
            groups.forEach { (title, rows) ->
                Column(verticalArrangement = Arrangement.spacedBy(Kit.Space8)) {
                    val tint = when (title) {
                        "Доходы" -> Kit.Green
                        "Обязательства" -> Kit.Warn
                        "Календарь и учёт" -> Kit.Violet
                        "Управление" -> Kit.Muted
                        else -> Kit.Accent
                    }
                    KitLabel(title, color = tint)
                    KitCard(verticalArrangement = Arrangement.spacedBy(0.dp)) {
                        rows.forEach { row ->
                            MenuLine(row.icon, row.title, row.detail, row.tag, tint) { state.dataSection = row.section }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DataList(state: AppState, schedule: Boolean, close: () -> Unit) {
    val p = state.profile ?: return
    var child by remember { mutableStateOf<Section?>(null) }
    var adding by remember { mutableStateOf(false) }
    var creating by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<com.wolfpaw.consigliere.core.model.Bill?>(null) }
    val page = child
    val open: (Section) -> Unit = { child = it }
    when {
        creating || editing != null -> NestedScreen { BillEditor(state, editing) { creating = false; editing = null } }
        adding -> NestedScreen { OpSheet(state, state.asOf, startMonthly = true) { adding = false } }
        page != null -> NestedScreen { SectionView(state, page, { child = null }, open) }
        schedule -> ExplainSheet("Регулярные платежи", close) {
            KitButton("Добавить платёж", Modifier.fillMaxWidth(), fullWidth = true) { creating = true }
            if (p.bills.isNotEmpty()) KitCard {
                KitTitle("Обязательные платежи")
                p.bills.sortedBy { it.day }.forEach { bill ->
                    val month = state.asOf.ym
                    val day = month.day(bill.day)
                    val frequency = when {
                        bill.until?.let { it < month } == true -> "Завершён"
                        bill.every == 1 -> "Ежемесячно"
                        else -> "Раз в " + bill.every + " мес."
                    }
                    KitRow(bill.name, value = rubText(bill.amountOn(day)) + " ₽",
                        modifier = Modifier.testTag("bill-row-" + bill.id.v), onClick = { editing = bill })
                    val source = p.accounts.find { it.id == bill.account }?.name ?: "Общий бюджет"
                    KitLabel(frequency + " · " + bill.day + " числа · " + source)
                }
            }
            if (p.seriesVersions.isNotEmpty()) SeriesCard(state, p, open)
            KitButton("Повтор операции", Modifier.fillMaxWidth(), secondary = true, fullWidth = true) { adding = true }
            KitLabel("Для повторяющихся трат, переводов и поступлений из журнала.")
        }
        else -> ExplainSheet("Порядок списков", close) {
            KitLabel("Удерживайте значок у строки и перетаскивайте её вверх или вниз.")
            if (p.accounts.any { it.kind != Account.Kind.CREDIT_CARD }) AccountsCard(state, p) { open(it) }
            if (p.accounts.any { it.kind == Account.Kind.CREDIT_CARD }) CardsCard(state, p) { open(it) }
            if (p.loans.isNotEmpty()) LoansCard(state, p) { open(it) }
            if (p.jobs.isNotEmpty() || p.incomes.isNotEmpty() || p.pensions.isNotEmpty()) IncomeCard(state, p) { open(it) }
            if (p.withholdings.isNotEmpty()) WithholdsCard(state, p) { open(it) }
            if (p.seriesVersions.isNotEmpty()) SeriesCard(state, p) { open(it) }
            if (p.toolsInDisplayOrder().isNotEmpty() || p.portfoliosInDisplayOrder().isNotEmpty()) InvestCard(state, p) { open(it) }
        }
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
        Section.SETTINGS -> Unit
        Section.SCHEDULE, Section.ORDER -> DataList(state, opened == Section.SCHEDULE, close)
        Section.PREFERENCES -> {
            var budgetPage by remember { mutableStateOf<Section?>(null) }
            val page = budgetPage
            if (page != null) NestedScreen { SectionView(state, page, { budgetPage = null }, openPart) }
            else SettingsSheet(state, close, onLevel = { budgetPage = Section.LEVEL },
                onRemainder = { budgetPage = Section.REMAINDER }, onFinance = { budgetPage = Section.Finance })
        }
        Section.LOANS -> LoansSheet(state, close)
        Section.JOBS -> JobsSheet(state, close)
        Section.INCOMES -> IncomesSheet(state, close)
        Section.PENSIONS -> PensionsSheet(state, close)
        Section.WITHHOLDS -> WithholdingsSheet(state, close)
        Section.CATEGORIES -> CategoriesSheet(state, close)
        Section.PAYMENTS -> if (state.profile?.jobs.isNullOrEmpty()) JobsSheet(state, close) else PaymentsSheet(state, close)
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
        is Section.Job -> JobsSheet(state, close, openId = opened.id)
        is Section.Income -> IncomesSheet(state, close, openId = opened.id)
        is Section.Pension -> PensionsSheet(state, close, openId = opened.id)
        is Section.Loan -> LoansSheet(state, close, openId = opened.id)
        is Section.Account -> AccountsSheet(state, close, openId = opened.id)
        Section.CARDS -> AccountsSheet(state, close, onlyKind = Account.Kind.CREDIT_CARD)
        is Section.Card -> CardSheet(state, opened.id, close)
        is Section.Payment -> {
            val payment = state.profile?.bills?.firstOrNull { it.id.v == opened.id }
            if (payment != null) BillEditor(state, payment, close)
            else DataList(state, true, close)
        }
        is Section.Series -> com.wolfpaw.consigliere.ui.screens.money.SeriesSheet(
            state,
            com.wolfpaw.consigliere.core.model.SeriesId(opened.id),
            close,
        )
        is Section.Portfolio -> PortfolioScreen(state, opened.id, close)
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
                        value = incomeRowText(s, state.asOf.ym),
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
        val allIds = p.accountsInDisplayOrder().map { it.id.v }
        val accounts = p.accountsInDisplayOrder().filterNot { it.kind == Account.Kind.CREDIT_CARD }
        if (accounts.isEmpty()) {
            KitLabel("нет")
        } else {
            // Свои деньги счетов и долг карт на дату снимка: один результат на всех экранах.
            val snapshot = state.financeSnapshot
            val model = remember(snapshot) { snapshot?.let(::dataScreenModel) }
            val accountIds = accounts.map { it.id.v }
            accounts.forEachIndexed { index, a ->
                key(a.id.v) {
                    DragRow(a.name, index, "display-handle-accounts-" + index, onMove = { delta ->
                        reorderDisplayList(state, DisplayList.ACCOUNTS, allIds, index, delta, subsetIds = accountIds)
                    }) {
                        val own = model?.accountOwn(a.id)
                        // Дата сверки у каждого счёта своя: по ней видно, какому остатку верить.
                        val seen = p.observationsOf(a.id).lastOrNull()?.date
                        // Валюта на экране знаком, а не кодом (`B-528`): «100 000 ₽», как в листе счетов.
                        val sign = com.wolfpaw.consigliere.core.signOf(a.currency)
                        val amount = when {
                            own != null -> rubText(own) + "\u00A0" + sign
                            else -> "сумма не рассчитана"
                        }
                        KitRow(
                            a.name,
                            value = amount + " · " +
                                (seen?.let { "сверен " + com.wolfpaw.consigliere.ui.screens.money.dateText(it) }
                                    ?: "не сверялся"),
                            onClick = { open(Section.Account(a.id.v)) },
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
private fun SeriesCard(state: AppState, p: Profile, open: (Section) -> Unit) {
    KitCard {
        KitTitle("Повторы из журнала")
        val ids = p.seriesIdsInDisplayOrder()
        if (ids.isEmpty()) {
            KitLabel("Здесь появятся операции с повтором.")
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
                val title = if (version.payCard) "Погашение карты" else when (version.kind) {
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

    data object ORDER : Section
    data object SCHEDULE : Section
    data object PREFERENCES : Section

    /**
     * Строка списка открывает выбранную запись по номеру, а не раздел целиком: касание работы,
     * дохода, цели, кредита, счёта или карты ведёт в свою форму. Одинаковые на вид строки
     * реагируют одинаково.
     */
    data class Payment(val id: String) : Section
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
