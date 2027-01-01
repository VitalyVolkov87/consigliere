package com.wolfpaw.consigliere.ui.screens.settings

import com.wolfpaw.consigliere.ui.kit.KitTextInput
import com.wolfpaw.consigliere.ui.kit.MonthYearStepper
import com.wolfpaw.consigliere.ui.kit.KitType
import com.wolfpaw.consigliere.ui.kit.kitInputBox
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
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
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.finance.FinanceDeductionRule
import com.wolfpaw.consigliere.core.finance.financeRemainderReason
import com.wolfpaw.consigliere.core.model.AccountId
import com.wolfpaw.consigliere.core.model.accountsInDisplayOrder
import com.wolfpaw.consigliere.core.model.MortgageDeduction
import com.wolfpaw.consigliere.core.model.cashAccountId
import com.wolfpaw.consigliere.core.model.withStartMonth
import com.wolfpaw.consigliere.ui.screens.money.dateText
import com.wolfpaw.consigliere.ui.kit.rubText
import com.wolfpaw.consigliere.ui.screens.data.remainderHint
import com.wolfpaw.consigliere.ui.screens.data.remainderPolicyLabel
import com.wolfpaw.consigliere.ui.screens.data.deductionBasisLine
import com.wolfpaw.consigliere.ui.screens.data.deductionEmptyLine
import com.wolfpaw.consigliere.ui.screens.data.deductionForecastLine
import com.wolfpaw.consigliere.ui.screens.data.deductionHint
import com.wolfpaw.consigliere.ui.screens.data.deductionMonthLabel
import com.wolfpaw.consigliere.core.model.Profile
import com.wolfpaw.consigliere.core.model.ThemeKind
import com.wolfpaw.consigliere.core.model.alignChoiceFrom
import com.wolfpaw.consigliere.core.model.alignTimeline
import com.wolfpaw.consigliere.core.model.withAlignChoice
import com.wolfpaw.consigliere.ui.screens.data.ChoiceChips
import com.wolfpaw.consigliere.ui.AppState
import com.wolfpaw.consigliere.ui.Notifications
import com.wolfpaw.consigliere.ui.ReminderSettings
import com.wolfpaw.consigliere.ui.reminderDaysWord
import com.wolfpaw.consigliere.ui.reminderTimeWord
import com.wolfpaw.consigliere.ui.kit.accessibleClick
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitButton
import com.wolfpaw.consigliere.ui.kit.KitCard
import com.wolfpaw.consigliere.ui.kit.KitConfirm
import com.wolfpaw.consigliere.ui.kit.KitField
import com.wolfpaw.consigliere.ui.kit.KitLabel
import com.wolfpaw.consigliere.ui.kit.KitRow
import com.wolfpaw.consigliere.ui.kit.KitSwitchRow
import com.wolfpaw.consigliere.ui.kit.KitTitle
import com.wolfpaw.consigliere.ui.kit.themeTitle
import com.wolfpaw.consigliere.ui.screens.money.ExplainSheet
import com.wolfpaw.consigliere.ui.screens.money.OpCalendar
import com.wolfpaw.consigliere.ui.screens.money.bpText
import com.wolfpaw.consigliere.ui.screens.money.parseBpText
import com.wolfpaw.consigliere.ui.screens.money.parseRubText
import com.wolfpaw.consigliere.ui.screens.goals.inflationSourceLine
import com.wolfpaw.consigliere.ui.screens.data.ChoiceChips
import com.wolfpaw.consigliere.ui.screens.data.accountName

/**
 * Настройки и копии (4.22). Восстановление заменяет профиль целиком, поэтому сначала спрашиваем,
 * а копия текущего состояния остаётся в `.bak`. Экспорт файла появится вместе с выбором файла на Android.
 */
@Composable
fun SettingsSheet(
    state: AppState,
    onClose: () -> Unit,
    onLevel: () -> Unit = {},
    onRemainder: () -> Unit = {},
    onFinance: () -> Unit = {},
    /**
     * Заголовок с кнопкой назад. У вкладки «Настройки» его нет: вкладки это верхний уровень,
     * полоса разделов уже показывает, где человек, а назад ведут нижние вкладки и системная кнопка.
     */
    showHeader: Boolean = true,
) {
    // Сообщение переноса файла живёт до ухода с экрана: на чужом экране оно не всплывает (`B-493`).
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose { com.wolfpaw.consigliere.ui.FileTransfer.message = null }
    }

    var note by remember { mutableStateOf<String?>(null) }
    var lockAsk by remember { mutableStateOf<String?>(null) }
    // Форма «ставка с даты»: день, новое число и своё сообщение об ошибке.
    var addingRate by remember { mutableStateOf(false) }
    var rateFrom by remember { mutableStateOf(state.asOf) }
    var rateTyped by remember { mutableStateOf("") }
    var rateProblem by remember { mutableStateOf<String?>(null) }
    var rateCalendar by remember { mutableStateOf(false) }
    // Подтверждение раннего «Начала расчёта» живёт на уровне листа: KitConfirm рисуется поверх содержимого.
    var startAsk by remember { mutableStateOf<YearMonth?>(null) }
    // Подтверждение явного переноса профиля тоже рисуется поверх листа (B-757).
    var financeConfirm by remember { mutableStateOf(false) }

    ExplainSheet("Настройки", onClose, compact = !showHeader) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Kit.BlockGap)) {
            var panel by remember { mutableStateOf("") }
            fun toggle(key: String) { panel = if (panel == key) "" else key }
            val calculationOpen = panel == "budget"
            val economicsOpen = panel == "economics"
            val theme = state.profile?.theme ?: ThemeKind.SYSTEM
            KitCard {
                KitTitle("Бюджет")
                KitRow("Расчёт месяца", Modifier.testTag("finance-open"), onClick = onFinance)
                KitRow("Правила бюджета", expanded = calculationOpen,
                    modifier = Modifier.testTag("settings-budget"), onClick = { toggle("budget") })
            }
            if (calculationOpen) {
                LevelCard(state, onLevel, onRemainder)
                StartDateCard(state, onConfirmEarlier = { startAsk = it })
            }
            KitCard {
                KitTitle("Приложение")
                KitRow("Тема", value = themeTitle(theme), expanded = panel == "theme", onClick = { toggle("theme") })
                if (panel == "theme") {
                ChoiceChips(
                    options = listOf(ThemeKind.SYSTEM, ThemeKind.LIGHT, ThemeKind.DARK),
                    selected = theme,
                    label = { themeTitle(it) },
                    tag = { "theme-" + it },
                    onPick = { kind -> state.edit { p -> p.copy(theme = kind) } },
                )
                }
                KitRow("Напоминания", value = if (ReminderSettings.enabled) reminderTimeWord(ReminderSettings.minuteOfDay) else "Выкл.",
                    expanded = panel == "reminders", onClick = { toggle("reminders") })
                KitRow("Код входа", value = if (com.wolfpaw.consigliere.ui.AppLock.enabled) "Вкл." else "Выкл.",
                    expanded = panel == "lock", onClick = { toggle("lock") })
            }
            KitCard {
                KitRow("Политика конфиденциальности", expanded = panel == "privacy",
                    modifier = Modifier.testTag("settings-privacy"), onClick = { toggle("privacy") })
                if (panel == "privacy") {
                    KitLabel("Консильери · WolfPaw · 1 января 2027 г.")
                    for ((title, text) in privacySections) {
                        KitTitle(title)
                        KitLabel(text)
                    }
                }
            }
            if (panel == "lock") KitCard {
                KitTitle("Блокировка входа")
                if (com.wolfpaw.consigliere.ui.AppLock.enabled) {
                    KitLabel("При запуске приложение спрашивает код из четырёх цифр.")
                    KitRow("Выключить блокировку", onClick = { lockAsk = "off" })
                } else {
                    KitLabel("Код из четырёх цифр защитит суммы от чужого взгляда. Забытый код не восстановить.")
                    KitRow("Включить блокировку", onClick = { lockAsk = "on" })
                }
            }

            (com.wolfpaw.consigliere.ui.FileTransfer.message ?: note)?.let {
                Text(it, Modifier.fillMaxWidth().testTag("settings-note"), color = Kit.Muted, fontSize = KitType.Label.sp, lineHeight = 18.sp)
            }

            if (panel == "reminders") KitCard {
                KitTitle("Напоминания")
                KitLabel("Платежи, поступления и сверка остатков.")
                KitSwitchRow(
                    "Напоминать",
                    ReminderSettings.enabled,
                    Modifier.testTag("reminders-enabled"),
                ) { ReminderSettings.set(it) }
                // Разрешение системы спрашивается здесь, по кнопке: на входе диалог закрывал бы
                // первый экран. Без разрешения будильник срабатывает, а уведомление не показывается,
                // и человек видит молчание, хотя напоминания включены.
                if (ReminderSettings.enabled && !Notifications.allowed) {
                    KitRow("Разрешить уведомления", onClick = { Notifications.request() })
                    KitLabel(
                        if (Notifications.asked) {
                            "Разрешение выдаётся в настройках Android: Приложения, Консильери, Уведомления. " +
                                "Окно запроса второй раз может не появиться."
                        } else {
                            "Система пока не показывает уведомления приложения. Без разрешения напоминания молчат."
                        },
                    )
                }
                if (ReminderSettings.enabled) {
                    KitSwitchRow(
                        "Показывать суммы",
                        ReminderSettings.showAmounts,
                        Modifier.testTag("reminders-amounts"),
                    ) { ReminderSettings.setAmounts(it) }
                    KitLabel(
                        if (ReminderSettings.showAmounts) {
                            "Суммы видны и на экране блокировки."
                        } else {
                            "На экране блокировки только вид и название, без денег."
                        },
                    )
                    KitLabel("Время")
                    ChoiceChips(
                        options = ReminderSettings.TIMES,
                        selected = ReminderSettings.minuteOfDay,
                        label = { reminderTimeWord(it) },
                        tag = { "reminder-time-" + it },
                        onPick = { ReminderSettings.chooseTime(it) },
                    )
                    KitLabel("Сверка остатков: напомнить, если не сверялись дольше")
                    ChoiceChips(
                        options = listOf(3, 7, 14, 30),
                        selected = ReminderSettings.days,
                        label = { reminderDaysWord(it) },
                        tag = { "reminder-days-" + it },
                        onPick = { ReminderSettings.chooseDays(it) },
                    )
                    KitLabel("Вопрос об остатках не задваивается: в последний день периода приходит он, а не сверка.")
                }
            }

            KitCard {
                KitRow("Налоги, вычет и инфляция", expanded = economicsOpen, onClick = { toggle("economics") },
                    modifier = Modifier.testTag("settings-economics"))
                KitRow("Обучение и виджет", expanded = panel == "help", onClick = { toggle("help") })
            }
            if (economicsOpen) {
                KitCard {
                    KitTitle("Налог с процентов")
                    val saved = state.profile?.keyRate ?: Profile.KEY_RATE_BP
                    val own = state.profile?.keyRateBp != null
                    val terms = state.profile?.keyRateHistory.orEmpty()
                    val year = state.asOf.y
                    val ofYear = state.profile?.keyRateOfYear(year) ?: Profile.KEY_RATE_BP
                    var typed by remember(saved, own) { mutableStateOf(bpText(saved)) }
                    var problem by remember { mutableStateOf<String?>(null) }
                    KitLabel(
                        "Проценты на остаток счёта приходят доходом последнего дня месяца. Налог берётся " +
                            "с суммы сверх необлагаемой: 1 000 000\u00A0₽ × ключевая ставка за год, 13 процентов с превышения.",
                    )
                    KitField(
                        "Ключевая ставка",
                        typed,
                        { text -> typed = text; problem = null },
                        unit = "% годовых",
                        numeric = true,
                        tag = "key-rate",
                    )
                    KitLabel(keyRateLine(saved, own))
                    problem?.let {
                        Text(
                            it,
                            Modifier.fillMaxWidth().testTag("key-rate-error"),
                            color = Kit.Danger,
                            fontSize = KitType.Label.sp,
                            lineHeight = 18.sp,
                        )
                    }
                    KitButton("Применить", Modifier.fillMaxWidth().testTag("key-rate-save"), secondary = true, fullWidth = true) {
                        val bp = parseBpText(typed)
                        if (bp == null) {
                            problem = "Нужно число процентов, например 16 или 16,5"
                        } else {
                            val result = state.edit { p -> p.copy(keyRateBp = bp) }
                            if (result is com.wolfpaw.consigliere.data.SaveOutcome.Failed) problem = result.message else note = "Ключевая ставка сохранена"
                        }
                    }
                    if (own) {
                        KitButton(
                            "Сбросить",
                            Modifier.fillMaxWidth().testTag("key-rate-reset"),
                            secondary = true,
                            fullWidth = true,
                            description = "Вернуть ставку версии",
                        ) {
                            val result = state.edit { p -> p.copy(keyRateBp = null) }
                            if (result is com.wolfpaw.consigliere.data.SaveOutcome.Failed) problem = result.message else note = "Восстановлена исходная ставка"
                        }
                    }

                    // Год берёт максимум по первым числам месяцев, поэтому сумма года может быть больше
                    // последней записи истории. Сначала число года, потом сами записи (`B-94`).
                    KitLabel(keyRateYearLine(ofYear, year), Modifier.testTag("key-rate-year"))
                    KitLabel(keyRateHistoryLine(terms), Modifier.testTag("key-rate-history"))
                    terms.reversed().forEach { term ->
                        KitRow(
                            keyRateValueWords(term.rateBp),
                            Modifier.testTag("key-rate-term-" + term.from),
                            value = "с " + keyRateDateWords(term.from),
                        )
                    }
                    KitButton(
                        "Добавить изменение",
                        Modifier.fillMaxWidth().testTag("key-rate-add"), fullWidth = true,
                        secondary = true,
                    ) {
                        rateProblem = null
                        addingRate = !addingRate
                    }
                    if (addingRate) {
                        KitTitle("Ставка с даты")
                        Text(
                            "с " + keyRateDateWords(rateFrom),
                            Modifier
                                .fillMaxWidth()
                                .clickable { rateCalendar = true }
                                .padding(vertical = 8.dp)
                                .testTag("key-rate-from"),
                            color = Kit.Accent,
                            fontSize = KitType.Emphasis.sp,
                        )
                        KitField(
                            "Новая ставка",
                            rateTyped,
                            { text -> rateTyped = text; rateProblem = null },
                            unit = "% годовых",
                            numeric = true,
                            tag = "key-rate-new",
                        )
                        rateProblem?.let {
                            Text(
                                it,
                                Modifier.fillMaxWidth().testTag("key-rate-new-error"),
                                color = Kit.Danger,
                                fontSize = KitType.Label.sp,
                                lineHeight = 18.sp,
                            )
                        }
                        KitButton("Сохранить", Modifier.fillMaxWidth().testTag("key-rate-new-save"), secondary = true, fullWidth = true) {
                            val bp = parseBpText(rateTyped)
                            if (bp == null) {
                                rateProblem = "Нужно число процентов, например 16 или 16,5"
                            } else {
                                val result = state.edit { p -> p.withKeyRate(rateFrom, bp) }
                                if (result is com.wolfpaw.consigliere.data.SaveOutcome.Failed) {
                                    rateProblem = result.message
                                    return@KitButton
                                }
                                note = "Ставка с " + keyRateDateWords(rateFrom) + " сохранена"
                                rateTyped = ""
                                addingRate = false
                            }
                        }
                    }
                }

                KitCard {
                    KitTitle("Инфляция")
                    val saved = state.profile?.inflation ?: Profile.INFLATION_BP
                    val own = state.profile?.inflationBp != null
                    val on = state.profile?.inflationOn == true
                    var typed by remember(saved, own) { mutableStateOf(bpText(saved)) }
                    var problem by remember { mutableStateOf<String?>(null) }
                    KitLabel(
                        "Сумма цели вписана в сегодняшних деньгах. При включённой инфляции приложение " +
                            "называет, сколько цель будет стоить к своему месяцу. Взносы и план не меняются: " +
                            "откладывается та сумма, которую вы вписали.",
                    )
                    ChoiceChips(
                        options = listOf(false, true),
                        selected = on,
                        label = { if (it) "Считать" else "Не считать" },
                        tag = { "inflation-on-" + it },
                        onPick = { value -> state.edit { p -> p.copy(inflationOn = value) } },
                    )
                    KitField(
                        "Инфляция",
                        typed,
                        { text -> typed = text; problem = null },
                        unit = "% в год",
                        numeric = true,
                        tag = "inflation-rate",
                    )
                    KitLabel(inflationSourceLine(saved, own), Modifier.testTag("inflation-source"))
                    problem?.let {
                        Text(
                            it,
                            Modifier.fillMaxWidth().testTag("inflation-error"),
                            color = Kit.Danger,
                            fontSize = KitType.Label.sp,
                            lineHeight = 18.sp,
                        )
                    }
                    KitButton("Применить", Modifier.fillMaxWidth().testTag("inflation-save"), secondary = true, fullWidth = true) {
                        val bp = parseBpText(typed)
                        if (bp == null) {
                            problem = "Нужно число процентов, например 4 или 4,5"
                        } else {
                            val result = state.edit { p -> p.copy(inflationBp = bp) }
                            if (result is com.wolfpaw.consigliere.data.SaveOutcome.Failed) problem = result.message else note = "Инфляция сохранена"
                        }
                    }
                    if (own) {
                        KitButton(
                            "Сбросить",
                            Modifier.fillMaxWidth().testTag("inflation-reset"),
                            secondary = true,
                            fullWidth = true,
                            description = "Вернуть число версии",
                        ) {
                            val result = state.edit { p -> p.copy(inflationBp = null) }
                            if (result is com.wolfpaw.consigliere.data.SaveOutcome.Failed) problem = result.message else note = "Восстановлен исходный прогноз инфляции"
                        }
                    }
                }

                KitCard {
                    KitTitle("Вычет по ипотеке")
                    val d = state.profile?.deduction ?: MortgageDeduction()
                    KitLabel(deductionHint())
                    ChoiceChips(
                        options = listOf(false, true),
                        selected = d.enabled,
                        label = { if (it) "Считать" else "Не считать" },
                        tag = { "deduction-enabled-" + it },
                        onPick = { on -> state.edit { p -> p.copy(deduction = p.deduction.copy(enabled = on)) } },
                    )
                    if (d.enabled) {
                        KitLabel("Месяц, в который приходят деньги")
                        ChoiceChips(
                            options = (1..12).toList(),
                            selected = d.month,
                            label = { deductionMonthLabel(it) },
                            tag = { "deduction-month-" + it },
                            onPick = { m -> state.edit { p -> p.copy(deduction = p.deduction.copy(month = m)) } },
                        )
                        // Счёт возврата (решение владельца 29.11, `B-103`): деньги приходят на свой счёт.
                        // Варианта «Без счёта» больше нет (решение 05.12, `B-314`): доход без привязки
                        // падает на «Наличные», и выбор показывает этот счёт сразу.
                        KitLabel("Счёт, на который приходит возврат")
                        val accounts = state.profile?.accountsInDisplayOrder().orEmpty()
                        val cashId = state.profile?.cashAccountId()
                        ChoiceChips<AccountId?>(
                            options = accounts.map { it.id },
                            selected = d.account ?: cashId,
                            label = { id -> id?.let { accountName(accounts, it) }.orEmpty() },
                            tag = { id -> "deduction-account-" + (id?.v ?: "cash") },
                            onPick = { id -> state.edit { p -> p.copy(deduction = p.deduction.copy(account = id)) } },
                        )
                        KitLabel("Деньги приходят на выбранный счёт. По умолчанию это «Наличные».")
                        val years = state.financeSnapshot?.deductionYears.orEmpty()
                        val next = years.firstOrNull { it.refund.v > 0L }
                        if (next != null) {
                            KitRow(
                                "Ближайший возврат",
                                Modifier.testTag("deduction-next"),
                                value = rubText(next.refund) + "\u00A0₽",
                            )
                            KitLabel(deductionForecastLine(next, d.month))
                            KitLabel(deductionBasisLine(next))
                        } else {
                            KitLabel(deductionEmptyLine(), Modifier.testTag("deduction-empty"))
                        }

                        // Сколько человек уже вернул: предел 390 000 ₽ общий за всё время, а не годовой.
                        var usedText by remember(d.used) {
                            mutableStateOf(if (d.used.v == 0L) "" else rubText(d.used))
                        }
                        var usedProblem by remember { mutableStateOf<String?>(null) }
                        KitField(
                            "Уже вернули по этой ипотеке",
                            usedText,
                            { text -> usedText = text; usedProblem = null },
                            unit = "₽",
                            numeric = true,
                            tag = "deduction-used",
                        )
                        KitLabel(
                            "Осталось предела: " +
                                rubText(
                                    com.wolfpaw.consigliere.core.Kop(
                                        (FinanceDeductionRule.RETURN_CAP.v - d.used.v).coerceAtLeast(0L),
                                    ),
                                ) +
                                "\u00A0₽ из " + rubText(FinanceDeductionRule.RETURN_CAP) + "\u00A0₽.",
                        )
                        usedProblem?.let {
                            Text(
                                it,
                                Modifier.fillMaxWidth().testTag("deduction-used-error"),
                                color = Kit.Danger,
                                fontSize = KitType.Label.sp,
                                lineHeight = 18.sp,
                            )
                        }
                        KitButton("Сохранить", Modifier.fillMaxWidth().testTag("deduction-used-save"), secondary = true, fullWidth = true) {
                            val sum = if (usedText.isBlank()) {
                                com.wolfpaw.consigliere.core.Kop(0)
                            } else {
                                parseRubText(usedText)
                            }
                            if (sum == null || sum.v < 0L) {
                                usedProblem = "Нужна сумма в рублях, например 120 000"
                            } else {
                                val result = state.edit { p -> p.copy(deduction = p.deduction.copy(used = sum)) }
                                usedProblem = (result as? com.wolfpaw.consigliere.data.SaveOutcome.Failed)?.message
                            }
                        }
                    }
                }

            }
            if (panel == "help") {
            if (!state.demoMode) {
                KitCard {
                    KitRow("Учебный пример", onClick = { state.openDemo() })
                    KitLabel("Посмотреть приложение на выдуманных данных, не трогая свои.")
                    KitRow("Повторить обучение", onClick = { state.replayTour() })
                }
            }
            KitCard {
                KitTitle("Виджет на рабочем столе")
                KitLabel(
                    "Показывает «до конца периода» и «на месяц», с копейками. " +
                        "Если профиль не прочитался, виджет так и пишет, а не показывает ноль.",
                )
                KitLabel("Добавить: долгое нажатие на свободном месте рабочего стола, «Виджеты», «Консильери».")
            }
            }
            if (state.financeMigrationAllowed) {
                FinanceMigrationCard(state, onAsk = { financeConfirm = true })
            }

        }
    }

    // День новой записи выбирается тем же календарём, что у записи траты: второго выбора даты нет.
    // Стоит вне листа: внутри ColumnScope календарь встаёт в поток колонки, а не поверх экрана.
    if (rateCalendar) {
        OpCalendar(
            asOf = state.asOf,
            selected = rateFrom,
            ops = emptyList(),
            onPick = { picked -> rateFrom = picked; rateCalendar = false },
            onClose = { rateCalendar = false },
        )
    }

    lockAsk?.let { mode ->
        ExplainSheet(if (mode == "on") "Включить блокировку" else "Выключить блокировку", { lockAsk = null }) {
            var code by remember { mutableStateOf("") }
            var problem by remember { mutableStateOf<String?>(null) }
            KitLabel(if (mode == "on") "Придумайте код из четырёх цифр." else "Введите текущий код.")
            KitTextInput(
                value = code,
                onValueChange = { t -> code = t.filter { it.isDigit() }.take(4); problem = null },
                textStyle = androidx.compose.ui.text.TextStyle(color = Kit.Text, fontSize = 24.sp),
                numeric = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .kitInputBox()
                    .testTag("lock-setup-code"),
            )
            problem?.let { Text(it, Modifier.fillMaxWidth().testTag("lock-setup-error"), color = Kit.Danger, fontSize = KitType.Label.sp) }
            KitButton(if (mode == "on") "Включить" else "Выключить", Modifier.fillMaxWidth().testTag("lock-setup-save"), fullWidth = true) {
                if (code.length != 4) {
                    problem = "Нужны четыре цифры"
                } else if (mode == "on") {
                    if (com.wolfpaw.consigliere.ui.AppLock.setCode?.invoke(code) == true) {
                        note = "Блокировка включена"
                        lockAsk = null
                    } else {
                        problem = "Не получилось сохранить код"
                    }
                } else {
                    if (com.wolfpaw.consigliere.ui.AppLock.verify?.invoke(code) == true) {
                        com.wolfpaw.consigliere.ui.AppLock.clearCode?.invoke()
                        note = "Блокировка выключена"
                        lockAsk = null
                    } else {
                        problem = "Код не подошёл"
                    }
                }
            }
        }
    }

    startAsk?.let { ym ->
        KitConfirm(
            tag = "settings-start-confirm",
            title = "Начать расчёт с " + dateText(ym.first) + "?",
            sub = "Деньги на начало, остатки и долги всех счетов обнулятся. Выбором другого месяца это не вернуть: суммы придётся вписать заново.",
            confirmTag = "settings-start-confirm-ok",
            cancelTag = "settings-start-confirm-cancel",
            confirmText = "Начать раньше",
            onCancel = { startAsk = null },
            onConfirm = {
                state.edit { prof -> prof.withStartMonth(ym) }
                startAsk = null
            },
        )
    }

    if (financeConfirm) {
        KitConfirm(
            tag = "finance-migrate-confirm",
            title = "Обновить формат файла?",
            sub = "Файл профиля и журнал записей будут сохранены в текущем формате. Перед записью старые файлы сохранятся в отдельном снимке. При сбое файлы вернутся из снимка, профиль останется прежним.",
            confirmTag = "finance-migrate-confirm-ok",
            cancelTag = "finance-migrate-confirm-cancel",
            confirmText = "Обновить",
            onCancel = { financeConfirm = false },
            onConfirm = {
                financeConfirm = false
                state.migrateFinance()
            },
        )
    }

}

/**
 * Что лежит в копии, словами: старт, деньги на начало, сколько счетов, кредитов и записей.
 * Восстановление заменяет профиль целиком, поэтому до нажатия человек должен видеть, что берёт.
 */
internal fun backupSummary(profile: com.wolfpaw.consigliere.core.model.Profile): String {
    val start = profile.startDate
    return "Старт " + start.d + " " + com.wolfpaw.consigliere.ui.screens.money.monthName(start.m) + " " + start.y +
        ", " + com.wolfpaw.consigliere.ui.kit.rubText(profile.startMoney) + "\u00A0₽ на начало. " +
        count(profile.accounts.size, "счёт", "счёта", "счетов") + ", " +
        count(profile.loans.size, "кредит", "кредита", "кредитов") + ", " +
        count(profile.ops.size, "запись", "записи", "записей") + "."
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

/**
 * Свободные траты месяца: сумма, которая держится, её история и судьба остатка.
 *
 * Сюда карточка переехала из «Доходов» (слова владельца 09.12, `B-415`): доход это то, что приходит,
 * а сумма свободных трат это настройка денег. Закрепление живёт в карточке «Деньги месяца» на «Целях»,
 * потому что там же видно, сколько свободно в месяце.
 */
/**
 * Точка начала расчёта: месяц и год выбором из списка (решение владельца 19.12).
 * Авто-расчёта по самой ранней дате больше нет; старт всегда с 1 числа выбранного месяца,
 * а у существующего профиля прежняя дата остаётся, пока человек сам не выберет другой месяц.
 *
 * Выбор месяца держится локально до кнопки «Применить» и не пишет профиль сразу.
 * Ранний месяц требует подтверждения, потому что обнуляет деньги на начало и остатки с долгами.
 */
@Composable
private fun StartDateCard(state: AppState, onConfirmEarlier: (YearMonth) -> Unit) {
    val p = state.profile ?: return
    var pending by remember(p.startDate.ym) { mutableStateOf(p.startDate.ym) }
    KitCard {
        KitTitle("Начало расчёта")
        KitLabel("Сейчас начало: " + dateText(p.startDate) + ".")
        MonthYearStepper(pending, "settings-start") { ym -> pending = ym }
        KitLabel(
            "Выберите месяц и год: расчёт начнётся с 1 числа выбранного месяца. " +
                "Изменение применится по кнопке «Применить», а не сразу.",
        )
        if (pending > state.asOf.ym) {
            KitLabel("Начало расчёта не может быть позже текущего месяца.", color = Kit.Warn)
        } else if (pending < p.startDate.ym) {
            KitLabel(
                "Месяц раньше текущего: деньги на начало и остатки и долги всех счетов обнулятся. Выбором другого месяца это не вернуть.",
                color = Kit.Warn,
            )
        }
        KitButton(
            "Применить",
            Modifier.fillMaxWidth().testTag("settings-start-apply"),
            enabled = pending <= state.asOf.ym && pending != p.startDate.ym,
            secondary = true,
            fullWidth = true,
        ) {
            when (startMonthAction(p.startDate.ym, pending)) {
                StartMonthAction.APPLY -> state.edit { prof -> prof.withStartMonth(pending) }
                StartMonthAction.CONFIRM -> onConfirmEarlier(pending)
                StartMonthAction.KEEP -> Unit
            }
        }
    }
}

/** Что делает «Применить» с выбранным месяцем начала расчёта. */
internal enum class StartMonthAction { KEEP, APPLY, CONFIRM }

/** Тот же месяц оставляет дату, ранний просит подтверждение, поздний применяется сразу. */
internal fun startMonthAction(current: YearMonth, picked: YearMonth): StartMonthAction = when {
    picked == current -> StartMonthAction.KEEP
    picked < current -> StartMonthAction.CONFIRM
    else -> StartMonthAction.APPLY
}

@Composable
private fun LevelCard(state: AppState, onLevel: () -> Unit, onRemainder: () -> Unit) {
    val p = state.profile ?: return
    KitCard {
        // Ручной уровень жизни убран (B-615): ровная жизнь считается по ёмкости. Здесь остались
        // выравнивание денег (B-677), минимальный остаток на жизнь и судьба остатка месяца.
        val timeline = p.alignTimeline()
        val chosen = timeline.lastOrNull()?.align
        val choiceFrom = timeline.lastOrNull()?.from
        KitTitle("Бюджет на жизнь")
        ChoiceChips(
            options = listOf(true, false),
            selected = chosen ?: true,
            label = { value -> if (value) "Сгладить доходы" else "По месяцам" },
            tag = { value -> if (value) "settings-align-money-yes" else "settings-align-money-no" },
        ) { value ->
            // Дата выбора записывается в профиль: переход на другой месяц не передвинет границу
            // и не перепишет уже показанные месяцы (ревью 20.12, B-681).
            state.edit { profile -> profile.withAlignChoice(value, profile.alignChoiceFrom(state.asOf)) }
        }
        choiceFrom?.let { from ->
            KitLabel("Выбор действует с " + dateText(from.first) + ".")
        }
        KitLabel(
            if (chosen != false) "Часть денег из доходного месяца остаётся на месяцы с меньшим доходом."
            else "Каждый месяц получает остаток после платежей. Проверьте, хватает ли денег в следующих месяцах.",
        )
        val month = state.financeSnapshot?.months?.firstOrNull { it.ym == state.asOf.ym }
        if (month != null) {
            KitRow(
                "Минимальный остаток на жизнь",
                Modifier.testTag("settings-minfree"),
                value = p.minFreeOn(state.asOf.ym)?.let { rubText(it) + " ₽" } ?: "пока нет",
                onClick = onLevel,
            )
        }
        KitRow(
            "Остаток месяца",
            Modifier.testTag("settings-remainder"),
            value = remainderPolicyLabel(p.remainderPolicy),
            onClick = onRemainder,
        )
        KitLabel(remainderHint(p.remainderPolicy, financeRemainderReason(p), p.prepayDay))
        KitLabel("Чтобы задать сумму на жизнь или на цели, откройте «Цели» и нажмите «Изменить распределение».")
    }
}
