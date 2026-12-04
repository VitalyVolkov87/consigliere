package com.wolfpaw.consigliere.ui.screens.data

import com.wolfpaw.consigliere.ui.kit.KitType
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wolfpaw.consigliere.core.debt.monthlyPaymentAt
import com.wolfpaw.consigliere.core.model.FixedSide
import com.wolfpaw.consigliere.core.series.activeVersion
import com.wolfpaw.consigliere.core.series.seriesEntries
import com.wolfpaw.consigliere.core.series.seriesFirstVersion
import com.wolfpaw.consigliere.core.series.seriesIds
import com.wolfpaw.consigliere.ui.AppState
import com.wolfpaw.consigliere.ui.BackLevel
import com.wolfpaw.consigliere.ui.NavLevelKind
import com.wolfpaw.consigliere.ui.NestedScreen
import com.wolfpaw.consigliere.ui.categories.ALL_CATEGORIES
import com.wolfpaw.consigliere.ui.kit.FontStep
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitCard
import com.wolfpaw.consigliere.ui.kit.KitChip
import com.wolfpaw.consigliere.ui.kit.KitChipFlow
import com.wolfpaw.consigliere.ui.kit.KitLabel
import com.wolfpaw.consigliere.ui.kit.KitRow
import com.wolfpaw.consigliere.ui.kit.KitStrip
import com.wolfpaw.consigliere.ui.kit.KitTitle
import com.wolfpaw.consigliere.ui.kit.accessibleClick
import com.wolfpaw.consigliere.ui.kit.fontStepOf
import com.wolfpaw.consigliere.ui.kit.rubText
import com.wolfpaw.consigliere.ui.screens.settings.SettingsSheet

/**
 * «Мои данные»: всё, из чего складывается расчёт (4.01).
 *
 * Пять главных частей открываются своим экраном, а не прокруткой к месту в общем списке
 * (решение владельца 30.11, `B-198`). На корне остаётся то, что человек ищет без раздела:
 * настройки, уведомления банка и учебный пример. Второго расчёта здесь нет: числа берутся
 * из того же профиля и движка.
 *
 * Открытый раздел это один уровень навигации: «Назад» возвращает к списку, а не закрывает приложение.
 */
@Composable
fun DataScreen(state: AppState) {
    val p = state.profile
    // Открытый раздел живёт в состоянии приложения, а не в экране: повторное касание нижней
    // вкладки «Данные» возвращает к полосе частей одним касанием (решение владельца 01.12, `B-225`).
    val section = state.dataSection
    fun openSection(next: Section?) { state.dataSection = next }

    val opened = section
    if (opened != null) {
        val close = { openSection(null) }
        NestedScreen { SectionView(state, opened, close, openPart = { openSection(it) }) }
        return
    }

    Column(Modifier.fillMaxSize()) {
        // Полоса частей стоит первой и на корне, и в разделе: из раздела видно соседние.
        // Поля у полосы свои, поэтому здесь их нет: иначе пять подписей получают двойной отступ
        // и «Доходы» обрезаются. Просвет до первого блока даёт KitStrip, а не сама полоса (`B-214`).
        KitStrip { DataJumpBar(current = null) { jump -> openSection(sectionOf(jump)) } }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(start = Kit.ScreenPad, end = Kit.ScreenPad, bottom = Kit.ScreenPad),
            verticalArrangement = Arrangement.spacedBy(Kit.BlockGap),
        ) {
            if (p == null) {
                KitLabel("Профиль ещё не создан. Начните с мастера.")
                return@Column
            }
            RootProfiles { openSection(Section.PROFILES) }
            RootDemo(state)
        }
    }
}

/** Куда ведёт вкладка полосы: настройки это свой экран, остальные пять это части «Данных». */
private fun sectionOf(jump: DataJump): Section =
    if (jump == DataJump.SETTINGS) Section.SETTINGS else Section.Part(jump)

/**
 * Настройки своим экраном с той же полосой разделов, что у частей «Данных»: у настроек есть
 * своя вкладка (решение владельца 03.12), и она подсвечена, пока экран открыт.
 */
@Composable
private fun DataSettingsScreen(state: AppState, onClose: () -> Unit, onSwitch: (DataJump) -> Unit) {
    // Уровень «Назад» ставит сам лист настроек: второй такой же закрывал бы два уровня за раз.
    Column(Modifier.fillMaxSize()) {
        KitStrip {
            DataJumpBar(current = DataJump.SETTINGS) { picked ->
                if (picked == DataJump.SETTINGS) onClose() else onSwitch(picked)
            }
        }
        Box(Modifier.weight(1f)) { SettingsSheet(state, onClose) }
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
        Section.SETTINGS -> DataSettingsScreen(state, close) { next -> openPart(sectionOf(next)) }
        Section.LOANS -> LoansSheet(state, close)
        Section.GOALS -> GoalsSheet(state, close)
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
        Section.REFINANCE -> com.wolfpaw.consigliere.ui.screens.goals.RefinanceSheet(state, onClose = close)
        Section.REPORT -> ReportSheet(state, close)
        Section.PROFILES -> ProfilesSheet(state, onClose = close)
        Section.MONTH_REPORT -> SpendReportSheet(state, close)
        Section.CURRENCIES -> CurrenciesSheet(state, close)
        Section.INVEST -> InvestSheet(state, close)
        is Section.Part -> DataPartScreen(
            state = state,
            jump = opened.jump,
            onClose = close,
            onSwitch = { next -> openPart(sectionOf(next)) },
        )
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
            DataJumpBar(current = jump) { picked ->
                if (picked == jump) onClose() else onSwitch(picked)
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
                DataJump.INCOME -> {
                    IncomeCard(state, p) { open(it) }
                    LevelCard(state, p) { open(it) }
                    WithholdsCard(p) { open(it) }
                    SeriesCard(state, p) { open(it) }
                }
                DataJump.DEBTS -> {
                    LoansCard(state, p) { open(it) }
                    GoalsCard(p) { open(it) }
                }
                DataJump.ACCOUNTS -> {
                    AccountsCard(state, p) { open(it) }
                    InvestCard(p) { open(it) }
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


/**
 * Профили: переключение и новый с нуля (решение владельца 01.12, `B-226`, `B-231`).
 * Строка на корне «Данных» рядом с уведомлениями: это настройка, а не раздел денег.
 */
@Composable
private fun RootProfiles(open: () -> Unit) {
    KitCard {
        CardHead("Профили", open)
        KitLabel("Второй профиль заводится с нуля мастером, прежний остаётся в списке и открывается одной кнопкой.")
    }
}

@Composable
private fun RootDemo(state: AppState) {
    // В учебном режиме вход в пример не нужен: жёлтая полоса сверху и есть этот режим,
    // а из неё есть выход (слова владельца 04.12).
    if (state.demoMode) return
    KitCard {
        CardHead("Учебный пример") { state.openDemo() }
        KitLabel("Посмотреть приложение на выдуманных данных, не трогая свои.")
    }
}

/** Доходы: работа, подработка, пенсия и всё, что вокруг выплат. */
@Composable
private fun IncomeCard(state: AppState, p: com.wolfpaw.consigliere.core.model.Profile, open: (Section) -> Unit) {
    KitCard {
        CardHead("Доходы") { open(Section.JOBS) }
        if (p.jobs.isEmpty() && p.incomes.isEmpty() && p.pensions.isEmpty()) {
            KitLabel("нет · работа, подработка, пенсия")
        }
        p.jobs.forEach { j ->
            KitRow(j.name, value = "${rubText(j.terms.last().salary)}\u00A0₽ · ${j.terms.last().advanceDay} и ${j.terms.last().salaryDay} числа")
        }
        // Аренда и подработка живут здесь: это доходы в свой день, без табеля и отпускных.
        p.incomes.forEach { s ->
            KitRow(
                s.name.ifBlank { s.kind.label },
                value = incomeRowText(s),
                onClick = { open(Section.INCOMES) },
                wide = true,
            )
        }
        // Пенсия это такой же доход в свой день, поэтому она живёт в этой же карточке: решение
        // владельца 29.11 (`B-116`), одна карточка вместо двух. Свои условия пенсии открывают лист.
        if (p.pensions.isEmpty()) {
            KitRow("Пенсия", value = "добавить", valueColor = Kit.Accent, onClick = { open(Section.PENSIONS) })
        } else {
            p.pensions.forEach { pension ->
                KitRow(
                    pensionTitle(pension),
                    value = pensionRowText(pension, state.asOf),
                    onClick = { open(Section.PENSIONS) },
                )
                if (pension.indexations.isNotEmpty()) KitLabel(indexationsText(pension.indexations))
            }
            KitLabel("Сумма берётся из выписки СФР, индексация это прогноз.")
        }
        KitRow("Изменить доходы сверх работы", value = "открыть", valueColor = Kit.Accent, onClick = { open(Section.INCOMES) })
        KitRow("История выплат", value = "открыть", valueColor = Kit.Accent, onClick = { open(Section.PAYMENTS) })
        KitRow("Личный календарь", value = "открыть", valueColor = Kit.Accent, onClick = { open(Section.CALENDAR) })
        // Решение 24.11: месяц делится на периоды, по умолчанию датами выплат.
        KitRow(
            "Периоды месяца",
            value = if (p.periodStarts.isEmpty()) "по датам выплат" else p.periodStarts.joinToString(", ") + " числа",
            valueColor = Kit.Accent,
            onClick = { open(Section.PERIODS) },
        )
    }
}

/** Сколько на жизнь: что фиксировано при дележе и остаток месяца. */
@Composable
private fun LevelCard(state: AppState, p: com.wolfpaw.consigliere.core.model.Profile, open: (Section) -> Unit) {
    KitCard {
        CardHead("Сколько на жизнь") { open(Section.LEVEL) }
        val month = state.engine?.plan?.firstOrNull { it.ym == state.asOf.ym }
        // Что фиксировано при дележе денег (решение владельца 29.11, `B-117`): жизнь или досрочка.
        KitLabel("Что держим фиксированным")
        KitChipFlow(Modifier.testTag("data-fixed-side")) {
            FixedSide.entries.forEach { side ->
                KitChip(
                    fixedSideChip(side),
                    selected = p.fixedSideNow == side,
                    tag = "fixed-" + side.name.lowercase(),
                ) { state.edit { it.withFixedSide(side) } }
            }
        }
        KitLabel(fixedSideHint(p.fixedSideNow, month?.let { p.levelOn(it.ym) }))
        if (month != null) {
            KitRow("На жизнь в этом месяце", value = rubText(month.level) + "\u00A0₽")
            KitRow("По расчёту выходит", value = rubText(month.capacity) + "\u00A0₽")
        }
        if (p.levelTerms.isEmpty()) {
            KitLabel("Пока считаем по расчёту. Впишите сумму, и она будет держаться.")
        } else {
            p.levelHistory.reversed().forEach { term ->
                KitRow("с " + term.from.d.toString().padStart(2, '0') + "." + term.from.m.toString().padStart(2, '0') + "." + term.from.y, value = rubText(term.desired) + "\u00A0₽")
            }
        }
        // Решение владельца 25.11: остаток месяца уходит в досрочку или в накопления, а не лежит без дела.
        KitRow(
            "Остаток месяца",
            value = remainderPolicyLabel(p.remainderPolicy),
            valueColor = Kit.Accent,
            onClick = { open(Section.REMAINDER) },
        )
        KitLabel(remainderHint(p.remainderPolicy, state.engine?.remainder?.reason, p.prepayDay))
    }
}

@Composable
private fun WithholdsCard(p: com.wolfpaw.consigliere.core.model.Profile, open: (Section) -> Unit) {
    KitCard {
        CardHead("Удержания") { open(Section.WITHHOLDS) }
        if (p.withholdings.isEmpty()) {
            KitLabel("нет · алименты, исполнительные листы, взносы")
        } else {
            p.withholdings.forEach { w ->
                val how = if (w.shareBp.v > 0) com.wolfpaw.consigliere.ui.screens.money.bpText(w.shareBp) + " %" else "${rubText(w.amount)}\u00A0₽"
                KitRow(w.name.ifBlank { "Удержание" }, value = how + " с " + w.from.d + "." + w.from.m)
            }
        }
    }
}

@Composable
private fun LoansCard(state: AppState, p: com.wolfpaw.consigliere.core.model.Profile, open: (Section) -> Unit) {
    KitCard {
        CardHead("Кредиты и карты") { open(Section.LOANS) }
        if (p.loans.isEmpty() && p.accounts.none { it.kind == com.wolfpaw.consigliere.core.model.Account.Kind.CREDIT_CARD }) {
            KitLabel("нет")
        }
        p.loans.forEach { l -> KitRow(l.name, value = "${rubText(l.monthlyPaymentAt(state.asOf))}\u00A0₽ в месяц") }
        p.accounts.filter { it.kind == com.wolfpaw.consigliere.core.model.Account.Kind.CREDIT_CARD }.forEach { c ->
            KitRow(c.name, value = "долг ${rubText(c.debt)}\u00A0₽ из ${rubText(c.limit)}\u00A0₽")
        }
        KitRow("Рефинансировать кредит", value = "сравнить", valueColor = Kit.Accent, onClick = { open(Section.REFINANCE) })
    }
}

@Composable
private fun GoalsCard(p: com.wolfpaw.consigliere.core.model.Profile, open: (Section) -> Unit) {
    KitCard {
        CardHead("Цели") { open(Section.GOALS) }
        if (p.goals.isEmpty()) KitLabel("нет. Цель это сумма, которую вы копите по частям.")
        p.goals.forEach { g -> KitRow(g.name, value = "${rubText(g.monthly)}\u00A0₽ в месяц") }
    }
}

@Composable
private fun AccountsCard(state: AppState, p: com.wolfpaw.consigliere.core.model.Profile, open: (Section) -> Unit) {
    KitCard {
        CardHead("Счета") { open(Section.ACCOUNTS) }
        if (p.accounts.isEmpty()) {
            KitLabel("нет")
        } else {
            KitRow(count(p.accounts.size, "счёт", "счёта", "счетов"))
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
private fun CurrenciesCard(state: AppState, p: com.wolfpaw.consigliere.core.model.Profile, open: (Section) -> Unit) {
    KitCard {
        CardHead("Валюты и курсы") { open(Section.CURRENCIES) }
        val needed = rateCurrencies(p)
        if (needed.isEmpty()) {
            KitLabel("нет · курс нужен только для счетов в чужой валюте")
        } else {
            needed.forEach { code ->
                val currency = com.wolfpaw.consigliere.core.Currencies.of(code)
                KitRow(currency.code + " · " + currency.name, value = rateLine(p, code, state.asOf))
            }
        }
    }
}

@Composable
private fun SeriesCard(state: AppState, p: com.wolfpaw.consigliere.core.model.Profile, open: (Section) -> Unit) {
    KitCard {
        KitTitle("Серии повторов")
        val ids = p.seriesIds()
        if (ids.isEmpty()) {
            KitLabel("нет · траты и доходы по расписанию")
        } else {
            val horizon = state.engine?.months?.last()?.last ?: state.asOf
            ids.forEach { id ->
                val version = activeVersion(p.seriesVersions, id, state.asOf) ?: p.seriesFirstVersion(id)
                if (version != null) {
                    val next = seriesEntries(p.seriesVersions, p.seriesExceptions, id, state.asOf, horizon)
                        .firstOrNull()?.date
                    val sign = if (version.kind == com.wolfpaw.consigliere.core.model.OpKind.INCOME) "+" else ""
                    KitRow(
                        version.note.ifBlank { "Повтор" },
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
        KitLabel("Вхождение траты объясняет состав части, доход приносит деньги. Нажатие открывает серию.")
    }
}

@Composable
private fun InvestCard(p: com.wolfpaw.consigliere.core.model.Profile, open: (Section) -> Unit) {
    KitCard {
        CardHead("Вложения") { open(Section.INVEST) }
        if (p.tools.isEmpty() && p.portfolios.isEmpty()) {
            KitLabel("нет · инструменты и портфели: банк, рынок, крипта, опцион")
        } else {
            p.tools.forEach { tool -> KitRow(tool.name, value = toolRowText(tool)) }
            p.portfolios.forEach { portfolio ->
                KitRow(
                    portfolio.name,
                    value = portfolioRowText(portfolio, p.tools),
                    onClick = { open(Section.Portfolio(portfolio.id.v)) },
                )
            }
        }
    }
}

@Composable
private fun ReportsCard(open: (Section) -> Unit) {
    KitCard {
        KitTitle("Отчёты")
        KitRow("Записано расходов за месяц", value = "открыть", valueColor = Kit.Accent, onClick = { open(Section.MONTH_REPORT) })
        KitRow("Отчёт за год", value = "открыть", valueColor = Kit.Accent, onClick = { open(Section.REPORT) })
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
        Text("›", color = Kit.Accent, fontSize = 20.sp)
    }
}

/** Пять частей «Данных»: каждая открывает свой экран. */
internal enum class DataJump(val title: String) {
    INCOME("Доходы"),
    DEBTS("Долги"),
    ACCOUNTS("Счета"),
    CURRENCIES("Валюты"),
    REPORTS("Отчёты"),

    /** Своя вкладка настроек (решение владельца 03.12): раньше это была карточка на корне. */
    SETTINGS("Настройки"),
}

/** Подпись кнопки для озвучивания. */
internal fun jumpLabel(jump: DataJump): String = "Открыть раздел «" + jump.title + "»"

/** Та же подпись с пометкой, что этот раздел открыт сейчас. */
internal fun jumpTalk(jump: DataJump, current: Boolean): String =
    jumpLabel(jump) + if (current) ", вы здесь" else ""

/**
 * Полоса частей: на обычном шрифте и широком экране шесть вкладок делят ширину поровну.
 *
 * Решение владельца 04.12: «Влезают все шесть». На 411 dp и шрифте 1,0 каждой вкладке достаётся
 * около 61 dp, «Настройкам» при 10 sp нужно 51 dp подписи и 8 dp полей, поэтому ничего не уезжает
 * за край. Когда места не хватает (узкий экран или крупный шрифт), ряд листается вбок, как раньше.
 * Поля 12 dp совпадают с полями карточек: первая закладка стоит на одной оси с краем карточки.
 */
@Composable
private fun DataJumpBar(modifier: Modifier = Modifier, current: DataJump?, onJump: (DataJump) -> Unit) {
    BoxWithConstraints(modifier.fillMaxWidth().background(Kit.Bg).padding(top = 4.dp)) {
        val even = dataTabsEven(maxWidth.value.toInt(), androidx.compose.ui.platform.LocalDensity.current.fontScale)
        if (even) {
            androidx.compose.foundation.layout.Row(
                Modifier.fillMaxWidth().padding(horizontal = Kit.ScreenPad),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                DataJump.entries.forEach { jump ->
                    DataJumpTab(
                        jump = jump,
                        selected = jump == current,
                        onJump = onJump,
                        modifier = Modifier.weight(1f),
                        labelSp = DATA_TAB_EVEN_SP,
                        sidePad = 4.dp,
                    )
                }
            }
        } else {
            androidx.compose.foundation.layout.Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Kit.ScreenPad)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                DataJump.entries.forEach { jump ->
                    DataJumpTab(
                        jump = jump,
                        selected = jump == current,
                        onJump = onJump,
                        modifier = Modifier,
                        labelSp = KitType.Label,
                        sidePad = Kit.Space12,
                    )
                }
            }
        }
    }
}

/**
 * Ширина, при которой шесть разделов делят экран поровну.
 *
 * Вкладок шесть (решение владельца 03.12: у настроек своя вкладка), и подпись мельче: на 411 dp
 * каждой вкладке достаётся около 61 dp, «Настройкам» при 10 sp нужно 51 dp подписи и 8 dp полей.
 * На 360 dp достаётся 52 dp, и подпись перестаёт влезать: там полоса листается, как раньше.
 */
internal const val DATA_TABS_EVEN_DP = 400

/** Кегль подписи вкладки, когда шесть разделов делят ширину. */
internal const val DATA_TAB_EVEN_SP = 10f

/** Поровну или вбок: ширина решает вместе с системным шрифтом. */
internal fun dataTabsEven(contentDp: Int, fontScale: Float): Boolean =
    contentDp >= DATA_TABS_EVEN_DP && fontStepOf(fontScale) == FontStep.NORMAL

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
    data object SETTINGS : Section
    data object LOANS : Section
    data object GOALS : Section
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
    data object REFINANCE : Section
    data object REPORT : Section
    data object MONTH_REPORT : Section
    data object CURRENCIES : Section
    data object INVEST : Section
    data object PROFILES : Section

    /** Одна из пяти главных частей: свой экран со своими карточками. */
    data class Part(val jump: DataJump) : Section

    /** Серия повторов и портфель открываются с выбранной строки. */
    data class Series(val id: String) : Section
    data class Portfolio(val id: String) : Section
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
