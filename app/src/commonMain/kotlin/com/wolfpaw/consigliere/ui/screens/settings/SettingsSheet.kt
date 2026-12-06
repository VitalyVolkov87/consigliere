package com.wolfpaw.consigliere.ui.screens.settings

import com.wolfpaw.consigliere.ui.kit.KitTextInput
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
import com.wolfpaw.consigliere.core.engine.DeductionRule
import com.wolfpaw.consigliere.core.model.AccountId
import com.wolfpaw.consigliere.core.model.MortgageDeduction
import com.wolfpaw.consigliere.core.model.cashAccountId
import com.wolfpaw.consigliere.ui.kit.rubText
import com.wolfpaw.consigliere.ui.screens.data.deductionBasisLine
import com.wolfpaw.consigliere.ui.screens.data.deductionEmptyLine
import com.wolfpaw.consigliere.ui.screens.data.deductionForecastLine
import com.wolfpaw.consigliere.ui.screens.data.deductionHint
import com.wolfpaw.consigliere.ui.screens.data.deductionMonthLabel
import com.wolfpaw.consigliere.core.model.Profile
import com.wolfpaw.consigliere.core.model.ThemeKind
import com.wolfpaw.consigliere.data.BackupPolicy
import com.wolfpaw.consigliere.ui.AppState
import com.wolfpaw.consigliere.ui.ReminderSettings
import com.wolfpaw.consigliere.ui.reminderDaysWord
import com.wolfpaw.consigliere.ui.reminderTimeWord
import com.wolfpaw.consigliere.ui.kit.accessibleClick
import com.wolfpaw.consigliere.ui.kit.Kit
import com.wolfpaw.consigliere.ui.kit.KitButton
import com.wolfpaw.consigliere.ui.kit.KitCard
import com.wolfpaw.consigliere.ui.kit.KitField
import com.wolfpaw.consigliere.ui.kit.KitLabel
import com.wolfpaw.consigliere.ui.kit.KitRow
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
fun SettingsSheet(state: AppState, onClose: () -> Unit, onProfiles: () -> Unit = {}) {
    // Свежая копия сверху: четыре показанные это четыре последние, а не четыре по алфавиту (`B-89`).
    val backups = remember {
        val all = state.backups()
        BackupPolicy.freshFirst(all.map { it.name }).mapNotNull { name -> all.firstOrNull { it.name == name } }
    }
    var ask by remember { mutableStateOf<String?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    var lockAsk by remember { mutableStateOf<String?>(null) }
    // Форма «ставка с даты»: день, новое число и своё сообщение об ошибке.
    var addingRate by remember { mutableStateOf(false) }
    var rateFrom by remember { mutableStateOf(state.asOf) }
    var rateTyped by remember { mutableStateOf("") }
    var rateProblem by remember { mutableStateOf<String?>(null) }
    var rateCalendar by remember { mutableStateOf(false) }
    // Семь копий подряд занимали весь первый экран настроек: показываем четыре, остальные по кнопке.
    var allBackups by remember { mutableStateOf(false) }

    ExplainSheet("Настройки", onClose) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Kit.BlockGap)) {
            KitCard {
                KitRow("Профили", value = "открыть", valueColor = Kit.Accent, onClick = onProfiles)
                KitLabel("Рабочая база, второй профиль с нуля и переключение между ними.")
            }
            if (!state.demoMode) {
                KitCard {
                    KitRow("Учебный пример", value = "открыть", valueColor = Kit.Accent, onClick = { state.openDemo() })
                    KitLabel("Посмотреть приложение на выдуманных данных, не трогая свои.")
                }
            }
            KitCard {
                KitTitle("Тема")
                val theme = state.profile?.theme ?: ThemeKind.SYSTEM
                KitLabel(
                    "Светлая тема для солнца и дневного света, тёмная для вечера. " +
                        "«Как в системе» повторяет настройку телефона. Тема это только вид: числа не меняются.",
                )
                ChoiceChips(
                    options = listOf(ThemeKind.SYSTEM, ThemeKind.LIGHT, ThemeKind.DARK),
                    selected = theme,
                    label = { themeTitle(it) },
                    tag = { "theme-" + it },
                    onPick = { kind -> state.edit { p -> p.copy(theme = kind) } },
                )
            }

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
                KitButton("Применить", Modifier.fillMaxWidth().testTag("key-rate-save"), fullWidth = true) {
                    val bp = parseBpText(typed)
                    if (bp == null) {
                        problem = "Нужно число процентов, например 16 или 16,5"
                    } else {
                        state.edit { p -> p.copy(keyRateBp = bp) }
                        note = "Ключевая ставка сохранена"
                    }
                }
                if (own) {
                    KitRow(
                        "Вернуть ставку версии",
                        value = "сбросить",
                        valueColor = Kit.Accent,
                        onClick = {
                            state.edit { p -> p.copy(keyRateBp = null) }
                            note = "Работает ставка версии"
                        },
                    )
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
                    KitButton("Сохранить", Modifier.fillMaxWidth().testTag("key-rate-new-save"), fullWidth = true) {
                        val bp = parseBpText(rateTyped)
                        if (bp == null) {
                            rateProblem = "Нужно число процентов, например 16 или 16,5"
                        } else {
                            state.edit { p -> p.withKeyRate(rateFrom, bp) }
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
                KitButton("Применить", Modifier.fillMaxWidth().testTag("inflation-save"), fullWidth = true) {
                    val bp = parseBpText(typed)
                    if (bp == null) {
                        problem = "Нужно число процентов, например 4 или 4,5"
                    } else {
                        state.edit { p -> p.copy(inflationBp = bp) }
                        note = "Инфляция сохранена"
                    }
                }
                if (own) {
                    KitRow(
                        "Вернуть число версии",
                        value = "сбросить",
                        valueColor = Kit.Accent,
                        onClick = {
                            state.edit { p -> p.copy(inflationBp = null) }
                            note = "Работает инфляция версии"
                        },
                    )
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
                    val accounts = state.profile?.accounts.orEmpty()
                    val cashId = state.profile?.cashAccountId()
                    ChoiceChips<AccountId?>(
                        options = accounts.map { it.id },
                        selected = d.account ?: cashId,
                        label = { id -> id?.let { accountName(accounts, it) }.orEmpty() },
                        tag = { id -> "deduction-account-" + (id?.v ?: "cash") },
                        onPick = { id -> state.edit { p -> p.copy(deduction = p.deduction.copy(account = id)) } },
                    )
                    KitLabel("Деньги приходят на выбранный счёт. По умолчанию это «Наличные».")
                    val years = state.engine?.deductionYears.orEmpty()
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
                                    (DeductionRule.RETURN_CAP.v - d.used.v).coerceAtLeast(0L),
                                ),
                            ) +
                            "\u00A0₽ из " + rubText(DeductionRule.RETURN_CAP) + "\u00A0₽.",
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
                    KitButton("Сохранить", Modifier.fillMaxWidth().testTag("deduction-used-save"), fullWidth = true) {
                        val sum = if (usedText.isBlank()) {
                            com.wolfpaw.consigliere.core.Kop(0)
                        } else {
                            parseRubText(usedText)
                        }
                        if (sum == null || usedText.contains('-')) {
                            usedProblem = "Нужна сумма в рублях, например 120 000"
                        } else {
                            state.edit { p -> p.copy(deduction = p.deduction.copy(used = sum)) }
                            usedProblem = null
                        }
                    }
                }
            }

            KitCard {
                KitTitle("Резервные копии")
                if (backups.isEmpty()) {
                    KitLabel("Копий пока нет: они делаются при первом сохранении за день.")
                } else {
                    KitLabel("Хранятся ${copies(backups.size)}. Восстановление заменяет профиль целиком.")
                    val shown = if (allBackups) backups else backups.take(4)
                    shown.forEach { b ->
                        KitRow(
                            b.name,
                            value = "восстановить",
                            valueColor = Kit.Accent,
                            onClick = { ask = b.name },
                        )
                    }
                    if (backups.size > shown.size || allBackups) {
                        KitRow(
                            if (allBackups) "Свернуть список" else "Показать все копии (${backups.size})",
                            value = if (allBackups) "свернуть" else "открыть",
                            valueColor = Kit.Accent,
                            onClick = { allBackups = !allBackups },
                        )
                    }
                }
            }

            KitCard {
                KitTitle("Блокировка входа")
                if (com.wolfpaw.consigliere.ui.AppLock.enabled) {
                    KitLabel("При запуске приложение спрашивает код из четырёх цифр.")
                    KitRow("Выключить блокировку", value = "код", valueColor = Kit.Accent, onClick = { lockAsk = "off" })
                } else {
                    KitLabel("Код из четырёх цифр защитит суммы от чужого взгляда. Забытый код не восстановить.")
                    KitRow("Включить блокировку", value = "задать", valueColor = Kit.Accent, onClick = { lockAsk = "on" })
                }
            }

            (com.wolfpaw.consigliere.ui.FileTransfer.message ?: note)?.let {
                Text(it, Modifier.fillMaxWidth().testTag("settings-note"), color = Kit.Muted, fontSize = KitType.Label.sp, lineHeight = 18.sp)
            }

            KitCard {
                KitTitle("Напоминания")
                // Время одно на все напоминания: человек выбирает, когда ему удобно смотреть на телефон.
                KitLabel(
                    "В выбранное время приложение смотрит план: платёж завтра, поступление сегодня, " +
                        "последний день периода. Суммы называются с копейками. " +
                        "Пока напоминания выключены, приложение молчит.",
                )
                KitRow(
                    "Напоминать",
                    value = if (ReminderSettings.enabled) "да" else "нет",
                    valueColor = Kit.Accent,
                    onClick = { ReminderSettings.set(!ReminderSettings.enabled) },
                )
                if (ReminderSettings.enabled) {
                    KitRow(
                        "Показывать суммы",
                        value = if (ReminderSettings.showAmounts) "да" else "нет",
                        valueColor = Kit.Accent,
                        onClick = { ReminderSettings.setAmounts(!ReminderSettings.showAmounts) },
                    )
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
                KitTitle("Виджет на рабочем столе")
                KitLabel(
                    "Показывает «до конца периода» и «на месяц», с копейками. " +
                        "Если профиль не прочитался, виджет так и пишет, а не показывает ноль.",
                )
                KitLabel("Добавить: долгое нажатие на свободном месте рабочего стола, «Виджеты», «Консильери».")
            }

            KitCard {
                KitTitle("Файл профиля")
                KitLabel("Экспорт отдаёт тот же файл, что лежит на устройстве. Импорт проверяет версию и снимает копию.")
                KitRow(
                    "Экспорт файла",
                    value = "сохранить",
                    valueColor = Kit.Accent,
                    onClick = {
                        val run = com.wolfpaw.consigliere.ui.FileTransfer.export
                        if (run == null) note = "Экспорт недоступен на этом устройстве" else { run(); note = "Выберите место для файла" }
                    },
                )
                KitRow(
                    "Импорт файла",
                    value = "заменить",
                    valueColor = Kit.Accent,
                    onClick = {
                        val run = com.wolfpaw.consigliere.ui.FileTransfer.import
                        if (run == null) note = "Импорт недоступен на этом устройстве" else { run(); note = "Выберите файл профиля" }
                    },
                )
            }

            KitCard {
                KitTitle("Что с данными")
                KitLabel("Профиль хранится одним файлом на устройстве.")
                KitLabel("Работает без интернета: данные лежат на телефоне и никуда не уходят.")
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

    @Composable
    fun restorePreview(name: String) {
        val preview = remember(name) { state.peekBackup(name) }
        when (preview) {
            is com.wolfpaw.consigliere.data.LoadResult.Ok -> KitLabel(backupSummary(preview.profile))
            is com.wolfpaw.consigliere.data.LoadResult.Failed -> Text(
                "Копия не читается: " + preview.reason,
                color = Kit.Danger,
                fontSize = KitType.Label.sp,
                lineHeight = 18.sp,
            )
            com.wolfpaw.consigliere.data.LoadResult.Empty -> Text(
                "Копия пуста: восстанавливать нечего.",
                color = Kit.Warn,
                fontSize = KitType.Label.sp,
            )
        }
    }

    ask?.let { name ->
        ExplainSheet("Восстановить копию", { ask = null }) {
            KitLabel("Профиль заменится целиком: записи, сверки и настройки станут как в копии $name.")
            restorePreview(name)
            KitButton("Восстановить", Modifier.fillMaxWidth().testTag("settings-restore"), fullWidth = true) {
                val problem = state.restoreBackup(name)
                ask = null
                note = if (problem == null) "Восстановлено из копии $name" else "Не получилось: $problem"
            }
        }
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

/** Сколько копий: 1 копия, 2 копии, 5 копий. */
private fun copies(n: Int): String {
    val tail = n % 100
    val word = if (tail in 11..14) "копий" else when (n % 10) {
        1 -> "копия"
        2, 3, 4 -> "копии"
        else -> "копий"
    }
    return "$n $word"
}
