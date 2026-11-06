package com.wolfpaw.consigliere.claude.app.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.wolfpaw.consigliere.claude.app.AppModel
import com.wolfpaw.consigliere.claude.app.Route
import com.wolfpaw.consigliere.claude.app.full
import com.wolfpaw.consigliere.claude.app.input
import com.wolfpaw.consigliere.claude.app.my
import com.wolfpaw.consigliere.claude.app.parseMoney
import com.wolfpaw.consigliere.claude.app.parseMy
import com.wolfpaw.consigliere.claude.app.parseRate
import com.wolfpaw.consigliere.claude.app.rateInput
import com.wolfpaw.consigliere.claude.app.rateText
import com.wolfpaw.consigliere.claude.app.rub
import com.wolfpaw.consigliere.claude.app.ui.CardBox
import com.wolfpaw.consigliere.claude.app.ui.Field
import com.wolfpaw.consigliere.claude.app.ui.FormScreen
import com.wolfpaw.consigliere.claude.app.ui.Icons
import com.wolfpaw.consigliere.claude.app.ui.Line
import com.wolfpaw.consigliere.claude.app.ui.Muted
import com.wolfpaw.consigliere.claude.app.ui.NavRow
import com.wolfpaw.consigliere.claude.app.ui.Notice
import com.wolfpaw.consigliere.claude.app.ui.Pill
import com.wolfpaw.consigliere.claude.app.ui.PrimaryButton
import com.wolfpaw.consigliere.claude.app.ui.SecondaryButton
import com.wolfpaw.consigliere.claude.app.ui.SectionLabel
import com.wolfpaw.consigliere.claude.app.ui.Segmented
import com.wolfpaw.consigliere.claude.app.ui.Separator
import com.wolfpaw.consigliere.claude.app.ui.SubHeader
import com.wolfpaw.consigliere.claude.app.ui.SwitchRow
import com.wolfpaw.consigliere.claude.app.ui.Title
import com.wolfpaw.consigliere.claude.app.ui.Tone
import com.wolfpaw.consigliere.claude.app.ui.pal
import com.wolfpaw.consigliere.claude.core.Money
import com.wolfpaw.consigliere.claude.core.Overview
import com.wolfpaw.consigliere.claude.core.PeriodPolicy
import com.wolfpaw.consigliere.claude.core.income.TaxBracket
import com.wolfpaw.consigliere.claude.core.income.TaxSettings
import com.wolfpaw.consigliere.claude.core.store.Codec
import com.wolfpaw.consigliere.claude.core.store.Commands

/** «Ещё»: всё, что настраивается редко. */
@Composable
fun MoreScreen(model: AppModel, o: Overview) {
    val p = o.profile
    val nav = model.nav
    Column(Modifier.fillMaxSize()) {
        SubHeader("Ещё", model.document.active?.name, onBack = { nav.pop() })
        LazyColumn(Modifier.weight(1f).padding(horizontal = 12.dp), contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                CardBox(padding = 12) {
                    NavRow("Доходы", if (p.salaries.isEmpty()) "зарплата, подработка, аренда" else "работа: ${p.salaries.joinToString { it.name }}", Icons.Work) { nav.push(Route.Incomes) }
                    Separator()
                    NavRow("Обязательные платежи", "связь, коммунальные, подписки, переводы", Icons.Calendar) { nav.push(Route.Bills) }
                    Separator()
                    NavRow("Счета", "${p.accounts.size} · ввод остатков", Icons.Bank) { nav.push(Route.Accounts) }
                    Separator()
                    NavRow("Категории и лимиты", "${p.categories.size} категорий", Icons.List) { nav.push(Route.Categories) }
                }
            }
            item {
                CardBox(padding = 12) {
                    NavRow("Настройки", "периоды, сумма на жизнь, тема", Icons.Settings) { nav.push(Route.Settings) }
                    Separator()
                    NavRow("Налог с зарплаты", if (p.tax.enabled) p.tax.name else "не удерживается", Icons.Chart) { nav.push(Route.Tax) }
                    Separator()
                    NavRow("Профили", "отдельный бюджет для семьи или примера", Icons.Swap) { nav.push(Route.Profiles) }
                    Separator()
                    NavRow("Резервная копия", "сохранить или восстановить все данные", Icons.Undo) { nav.push(Route.Backup) }
                }
            }
            item { Muted("Консильери C · данные хранятся только на телефоне.", Modifier.padding(8.dp), size = 12) }
        }
    }
}

/** Периоды, сумма на жизнь, тема, начало учёта. */
@Composable
fun SettingsScreen(model: AppModel, o: Overview) {
    val budget = model.document.active ?: return
    val p = o.profile
    var days by remember { mutableStateOf(p.periodPolicy.startDays.joinToString(", ")) }
    var growth by remember { mutableStateOf(p.live.growthBp.takeIf { it > 0 }?.let { rateInput(it) } ?: "") }
    var fixed by remember { mutableStateOf(p.live.fixedMonthly?.input() ?: "") }
    val parsedDays = days.split(',', ' ', ';').filter { it.isNotBlank() }.map { it.toIntOrNull() }
    val policy = if (parsedDays.any { it == null }) null else runCatching { PeriodPolicy(parsedDays.filterNotNull().sorted()) }.getOrNull()
    FormScreen("Настройки", onBack = { model.nav.pop() }, action = "Сохранить", onAction = {
        val pol = policy ?: return@FormScreen model.say("Дни границ — числа от 2 до 28 через запятую")
        val live = p.live.copy(growthBp = parseRate(growth) ?: 0, fixedMonthly = parseMoney(fixed)?.takeIf { it.minor > 0 })
        val ok = model.execute(Commands.Batch(listOfNotNull(
            if (pol != p.periodPolicy) Commands.SetPeriodPolicy(pol) else null,
            if (live != p.live) Commands.EditProfile("Сумма на жизнь") { it.copy(live = live) } else null,
        ), "Настройки сохранены"))
        if (ok) model.nav.pop()
    }) {
        Title("Тема")
        Segmented(listOf("Как в системе", "Светлая", "Тёмная"), model.document.theme, { model.execute(Commands.SetTheme(it), announce = false) }, compact = true)
        Separator()
        Title("Периоды")
        Field(days, { days = it }, "Дни начала периодов", hint = "Обычно — дни выплат: 10, 25. Можно три: 10, 20, 25", error = if (policy == null) "Числа от 2 до 28 по возрастанию" else null)
        Muted("Период — от выплаты до выплаты: в нём тратим то, что выделено на жизнь. Сумма месяца делится между периодами по дням.", size = 12)
        Separator()
        Title("Сумма на жизнь")
        RateField(growth, { growth = it }, "Рост с каждым январём", hint = "на инфляцию; пусто — без роста")
        MoneyField(fixed, { fixed = it }, "Своя сумма в месяц", hint = "пусто — считать автоматически: всё, что остаётся после платежей и досрочки")
        if (parseMoney(fixed) != null) Notice("Своя сумма: остаток копится на счетах, а если её не хватает на платежи — приложение предупредит.", Tone.INFO)
        Separator()
        Title("Учёт")
        Line("Начат", budget.opening.date.full())
        if (!budget.openingSpent.isZero) Line("Потрачено в первом периоде до начала", budget.openingSpent.rub())
    }
}

/** Налог: прогрессивная шкала, отдельная шкала для северных, налог с аванса, доход с начала года. */
@Composable
fun TaxScreen(model: AppModel, o: Overview) {
    val t = o.profile.tax
    var enabled by remember { mutableStateOf(t.enabled) }
    var advance by remember { mutableStateOf(t.withholdAdvance) }
    var ytdMonth by remember { mutableStateOf(t.ytdMonth?.my() ?: "") }
    var ytdBase by remember { mutableStateOf(t.ytdBase.takeIf { it.minor > 0 }?.input() ?: "") }
    FormScreen("Налог с зарплаты", onBack = { model.nav.pop() }, action = "Сохранить", onAction = {
        if (ytdMonth.isNotBlank() && parseMy(ytdMonth) == null) return@FormScreen model.say("Месяц вида 03.2026")
        val updated = t.copy(enabled = enabled, withholdAdvance = advance, ytdMonth = parseMy(ytdMonth), ytdBase = parseMoney(ytdBase) ?: Money.zero())
        if (model.execute(Commands.EditProfile("Налог сохранён") { it.copy(tax = updated) })) model.nav.pop()
    }) {
        SwitchRow("Удерживать ${t.name}", "Работодатель платит на руки за вычетом налога", enabled) { enabled = it }
        if (enabled) {
            SwitchRow("Налог с аванса", "Иначе весь налог — из второй выплаты", advance) { advance = it }
            Title("Основная шкала")
            Brackets(t.main)
            Title("Районный и северные")
            if (t.allowance.isEmpty()) Muted("По основной шкале.") else Brackets(t.allowance)
            Muted("Шкала прогрессивная: ставка растёт с доходом с начала года. Северные надбавки облагаются по своей шкале (13% до 5 млн, дальше 15%).", size = 12)
            Separator()
            Title("Если учёт начат не с января")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MonthField(ytdMonth, { ytdMonth = it }, "На начало месяца", Modifier.weight(1f))
                MoneyField(ytdBase, { ytdBase = it }, "Доход с января", Modifier.weight(1f))
            }
            Muted("Из справки 2-НДФЛ или расчётных листков: облагаемый доход с начала года. Тогда налог в конце года посчитается точно.", size = 12)
            if (t.main != TaxSettings().main || t.allowance != TaxSettings().allowance) Pill("Вернуть шкалы РФ") {
                model.execute(Commands.EditProfile("Шкалы налога РФ") { it.copy(tax = it.tax.copy(main = TaxSettings().main, allowance = TaxSettings().allowance)) })
            }
        }
    }
}

@Composable
private fun Brackets(list: List<TaxBracket>) {
    var from = Money.zero()
    list.forEach { b ->
        val upTo = b.upTo
        Line(if (upTo == null) "свыше ${from.rub()}" else "до ${upTo.rub()}", rateText(b.rateBp))
        if (upTo != null) from = upTo
    }
}

/** Профили: несколько независимых бюджетов (свой, семейный, пример). */
@Composable
fun ProfilesScreen(model: AppModel) {
    val doc = model.document
    var rename by remember { mutableStateOf<String?>(null) }
    var delete by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize()) {
        SubHeader("Профили", onBack = { model.nav.pop() })
        LazyColumn(Modifier.weight(1f).padding(horizontal = 12.dp), contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                CardBox(padding = 12) {
                    doc.budgets.forEachIndexed { i, b ->
                        if (i > 0) Separator()
                        val active = b.id == doc.activeId
                        NavRow(b.name, (if (active) "открыт · " else "") + "с ${b.opening.date.full()}", if (active) Icons.Check else Icons.Wallet) {
                            if (!active) {
                                model.execute(Commands.SelectBudget(b.id))
                                model.nav.reset()
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Pill("Переименовать") { rename = b.id }
                            Pill("Удалить", pal.overspend) { delete = b.id }
                        }
                    }
                }
            }
            item { PrimaryButton("Новый профиль", Modifier.fillMaxWidth(), Icons.Plus) { model.nav.push(Route.Setup) } }
            if (doc.budgets.none { it.id == "demo" }) item {
                SecondaryButton("Открыть пример", Modifier.fillMaxWidth()) {
                    model.execute(Commands.CreateBudget(com.wolfpaw.consigliere.claude.app.Demo.budget(model.now())))
                    model.nav.reset()
                }
            }
        }
    }
    rename?.let { id ->
        var text by remember(id) { mutableStateOf(doc.budgets.firstOrNull { it.id == id }?.name ?: "") }
        AlertDialog(
            onDismissRequest = { rename = null },
            title = { Text("Название профиля") },
            text = { Field(text, { text = it }, "Название") },
            confirmButton = { TextButton(onClick = { if (text.isNotBlank()) model.execute(Commands.RenameBudget(id, text.trim())); rename = null }) { Text("Сохранить") } },
            dismissButton = { TextButton(onClick = { rename = null }) { Text("Отмена") } },
        )
    }
    delete?.let { id ->
        AlertDialog(
            onDismissRequest = { delete = null },
            title = { Text("Удалить «${doc.budgets.firstOrNull { it.id == id }?.name ?: ""}»?") },
            text = { Text("Все его записи и настройки удалятся. Отменить можно сразу после удаления.") },
            confirmButton = { TextButton(onClick = { model.execute(Commands.DeleteBudget(id)); delete = null; model.nav.reset() }) { Text("Удалить") } },
            dismissButton = { TextButton(onClick = { delete = null }) { Text("Отмена") } },
        )
    }
}

/** Резервная копия: весь документ одним текстом — скопировать или вставить. */
@Composable
fun BackupScreen(model: AppModel) {
    val clipboard = LocalClipboardManager.current
    var text by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf(false) }
    FormScreen("Резервная копия", onBack = { model.nav.pop() }) {
        Muted("Все профили, записи и настройки — одним текстом. Сохраните его в заметки или отправьте себе; чтобы восстановить, вставьте сюда.", size = 13)
        PrimaryButton("Скопировать копию", Modifier.fillMaxWidth(), Icons.Check) {
            clipboard.setText(AnnotatedString(Codec.encode(model.document)))
            model.say("Копия скопирована в буфер обмена")
        }
        Separator()
        Title("Восстановить")
        Field(text, { text = it }, "Вставьте текст копии", Modifier.heightIn(min = 120.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill("Вставить из буфера") { clipboard.getText()?.let { text = it.text } }
        }
        SecondaryButton("Восстановить из текста", Modifier.fillMaxWidth(), Icons.Undo) {
            if (text.isBlank()) model.say("Вставьте текст копии") else confirm = true
        }
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("Заменить все данные?") },
        text = { Text("Текущие профили заменятся данными из копии. Отменить можно сразу после восстановления.") },
        confirmButton = {
            TextButton(onClick = {
                confirm = false
                val doc = try {
                    Codec.decode(text)
                } catch (e: RuntimeException) {
                    model.say("Не получилось прочитать копию: ${e.message ?: "неверный формат"}")
                    null
                }
                if (doc != null && model.execute(Commands.Restore(doc))) model.nav.reset()
            }) { Text("Заменить") }
        },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Отмена") } },
    )
}
