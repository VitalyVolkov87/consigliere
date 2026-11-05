package com.wolfpaw.consigliere.claude.app.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.wolfpaw.consigliere.claude.app.AppModel
import com.wolfpaw.consigliere.claude.app.Demo
import com.wolfpaw.consigliere.claude.app.Route
import com.wolfpaw.consigliere.claude.app.Section
import com.wolfpaw.consigliere.claude.app.input
import com.wolfpaw.consigliere.claude.app.inMonth
import com.wolfpaw.consigliere.claude.app.parseMoney
import com.wolfpaw.consigliere.claude.app.rateText
import com.wolfpaw.consigliere.claude.app.rub
import com.wolfpaw.consigliere.claude.app.title
import com.wolfpaw.consigliere.claude.app.ui.BottomAction
import com.wolfpaw.consigliere.claude.app.ui.CardBox
import com.wolfpaw.consigliere.claude.app.ui.Choice
import com.wolfpaw.consigliere.claude.app.ui.Field
import com.wolfpaw.consigliere.claude.app.ui.Line
import com.wolfpaw.consigliere.claude.app.ui.Muted
import com.wolfpaw.consigliere.claude.app.ui.NavRow
import com.wolfpaw.consigliere.claude.app.ui.PrimaryButton
import com.wolfpaw.consigliere.claude.app.ui.SecondaryButton
import com.wolfpaw.consigliere.claude.app.ui.SectionLabel
import com.wolfpaw.consigliere.claude.app.ui.Separator
import com.wolfpaw.consigliere.claude.app.ui.SubHeader
import com.wolfpaw.consigliere.claude.app.ui.SwitchRow
import com.wolfpaw.consigliere.claude.app.ui.Title
import com.wolfpaw.consigliere.claude.core.AfterStrategy
import com.wolfpaw.consigliere.claude.core.Money
import com.wolfpaw.consigliere.claude.core.PeriodPolicy
import com.wolfpaw.consigliere.claude.core.Periods
import com.wolfpaw.consigliere.claude.core.PrepayVariant
import com.wolfpaw.consigliere.claude.core.PrepayVariants
import com.wolfpaw.consigliere.claude.core.Strategy
import com.wolfpaw.consigliere.claude.core.store.Budget
import com.wolfpaw.consigliere.claude.core.store.Codec
import com.wolfpaw.consigliere.claude.core.store.Command
import com.wolfpaw.consigliere.claude.core.store.Commands
import com.wolfpaw.consigliere.claude.core.store.Edits
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Досрочка «снежный ком»: сумма, день, счёт, что дальше; сравнение сумм; порядок кредитов. */
@Composable
internal fun StrategyScreen(model: AppModel, budget: Budget) {
    val p = budget.profile
    val o = model.overview
    val today = model.now().date
    val s = p.strategy
    val budgetAccounts = p.accounts.filter { it.inBudget }
    val savingAccounts = p.accounts.filter { !it.inBudget }

    var enabled by remember { mutableStateOf(s != null) }
    var amount by remember { mutableStateOf(s?.monthly?.input() ?: "") }
    var day by remember { mutableStateOf((s?.prepayDay ?: 26).toString()) }
    var account by remember { mutableStateOf(s?.account ?: budgetAccounts.first().id) }
    var after by remember { mutableStateOf(s?.afterDone ?: AfterStrategy.SAVE) }
    var savings by remember { mutableStateOf(s?.savingsAccount ?: savingAccounts.firstOrNull()?.id) }

    val monthly = parseMoney(amount)?.takeIf { it.minor > 0 }
    val dayValue = day.toIntOrNull()?.takeIf { it in 1..31 }
    val valid = !enabled || (monthly != null && dayValue != null)

    // Сравнение сумм считается в фоне: 15 лет по дням для трёх вариантов.
    var variants by remember { mutableStateOf<List<PrepayVariant>>(emptyList()) }
    LaunchedEffect(monthly, o) {
        val ov = o ?: return@LaunchedEffect
        val profile = ov.profile
        val m = monthly ?: return@LaunchedEffect
        val step = Money.rubles(5_000)
        val amounts = listOfNotNull((m - step).takeIf { it.minor > 0 }, m, m + step)
        val end = ov.plan.periods.last().period.end
        val base = profile.strategy ?: Strategy(m, dayValue ?: 26, account)
        variants = withContext(Dispatchers.Default) {
            PrepayVariants.compare(profile.copy(strategy = base), today.plusDays(1), end, amounts)
        }
    }

    Column(Modifier.fillMaxSize()) {
        SubHeader("Досрочка", "Стратегия «Снежный ком»", onBack = { model.nav.pop() })
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            CardBox {
                SwitchRow("Гасить досрочно", "Каждый месяц одна сумма идёт на первый кредит очереди; закрыт — вместе с его платежом на следующий", enabled) { enabled = it }
            }
            if (enabled) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Field(amount, { amount = it }, "Сумма в месяц", Modifier.weight(1.4f), keyboard = KeyboardType.Decimal, suffix = "₽",
                        error = if (amount.isNotBlank() && monthly == null) "Сумма больше нуля" else null)
                    Field(day, { day = it.filter(Char::isDigit).take(2) }, "День", Modifier.weight(1f), keyboard = KeyboardType.Number,
                        error = if (day.isNotBlank() && dayValue == null) "От 1 до 31" else null)
                }
                Muted("Лучше на следующий день после зарплаты: так досрочка не мешает платежам.")
                SectionLabel("Со счёта")
                Choice(budgetAccounts.map { it.id to it.name }, account) { account = it }
                SectionLabel("Когда кредиты очереди закроются")
                Choice(listOf(AfterStrategy.SAVE to "Откладывать", AfterStrategy.LIVING to "Тратить на жизнь"), after) { after = it }
                if (after == AfterStrategy.SAVE && savingAccounts.isNotEmpty()) {
                    Choice(listOf<Pair<String?, String>>(null to "Без счёта") + savingAccounts.map { it.id to it.name }, savings) { savings = it }
                }

                if (variants.isNotEmpty()) {
                    CardBox {
                        Title("Что даёт сумма")
                        variants.forEach { v ->
                            val current = v.monthly == monthly
                            Line(
                                v.monthly.rub() + if (current) " · сейчас" else "",
                                (v.done?.let { "до " + it.yearMonth.inMonth().removePrefix("в ") } ?: "не закроются") + " · −" + v.interestSaved.rub(),
                                bold = current,
                            )
                        }
                        Muted("Срок — когда закроются все кредиты очереди. После «−» — проценты, которые не придётся платить.")
                    }
                }

                val queue = (o?.profile ?: p).loans.filter { it.strategyOrder != null }.sortedBy { it.strategyOrder }
                CardBox {
                    Title("Очередь")
                    if (queue.isEmpty()) Muted("В очереди нет кредитов. Включите «В очереди досрочки» в карточке кредита.")
                    queue.forEachIndexed { i, l -> Line("${i + 1}. ${l.name}", rateText(l.annualRateBp)) }
                    val byRate = queue.sortedByDescending { it.annualRateBp }
                    if (queue.size > 1 && byRate != queue) {
                        SecondaryButton("Упорядочить по ставке", Modifier.fillMaxWidth()) {
                            val commands = mutableListOf<Command>()
                            byRate.forEachIndexed { i, l ->
                                val stored = p.loans.first { it.id == l.id }
                                if (stored.strategyOrder != i + 1) {
                                    commands += Edits.saveLoan(budget, stored, l, l.copy(strategyOrder = i + 1), today, model.newId("l"))
                                }
                            }
                            model.execute(Commands.Batch(commands, "Очередь по ставке"))
                        }
                    }
                    Muted("Первым выгоднее гасить кредит с самой высокой ставкой.")
                }
            }
            Spacer(Modifier.height(8.dp))
        }
        BottomAction("Сохранить", enabled = valid) {
            val new = if (!enabled) null else Strategy(monthly!!, dayValue!!, account, after, if (after == AfterStrategy.SAVE) savings else null)
            if (new == s) {
                model.nav.pop()
            } else if (model.execute(Edits.saveStrategy(budget, new, today))) {
                model.nav.pop()
            }
        }
    }
}

/** Границы периодов: дни, с которых начинаются периоды месяца. */
@Composable
internal fun PeriodsScreen(model: AppModel, budget: Budget) {
    val current = budget.profile.periodPolicy
    var text by remember { mutableStateOf(current.startDays.joinToString(", ")) }
    val days = text.split(',', ' ', ';').filter { it.isNotBlank() }.map { it.toIntOrNull() }
    val policy = runCatching { PeriodPolicy(days.map { it!! }.sorted().distinct()) }.getOrNull()
    val today = model.now().date

    Column(Modifier.fillMaxSize()) {
        SubHeader("Периоды", "На сколько частей делить месяц", onBack = { model.nav.pop() })
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Muted("Удобно делить по дням зарплаты: деньги на жизнь выдаются с каждым поступлением. Сумма месяца делится между периодами по числу дней.")
            Choice(listOf("10, 25" to "10 и 25", "15" to "15", "5, 20" to "5 и 20"), text) { text = it }
            Field(text, { text = it }, "Дни начала периодов", keyboard = KeyboardType.Number,
                error = if (policy == null) "Дни от 2 до 28 через запятую" else null)
            policy?.let { pol ->
                CardBox {
                    Title("Как будет в ${today.yearMonth.title().lowercase()}")
                    Periods.inMonth(today.yearMonth, pol).forEach { per -> Line(per.title(), "${per.days} дн.") }
                }
            }
            Muted("Новые границы действуют сразу. Сумма текущего периода посчитается заново.")
        }
        BottomAction("Сохранить", enabled = policy != null && policy != current) {
            if (model.execute(Commands.SetPeriodPolicy(policy!!))) model.nav.pop()
        }
    }
}

/** Профили: несколько бюджетов в одном приложении — свой, семейный, пример. */
@Composable
internal fun ProfilesScreen(model: AppModel) {
    val doc = model.document
    val active = doc.active
    var name by remember(active?.id) { mutableStateOf(active?.name ?: "") }
    Column(Modifier.fillMaxSize()) {
        SubHeader("Профили", onBack = { model.nav.pop() })
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            CardBox(padding = 12) {
                doc.budgets.forEachIndexed { i, b ->
                    if (i > 0) Separator()
                    NavRow(b.name, if (b.id == doc.activeId) "Открыт сейчас" else "Открыть") {
                        if (b.id != doc.activeId) {
                            model.execute(Commands.SelectBudget(b.id))
                            model.nav.reset()
                        }
                    }
                }
            }
            if (active != null) {
                Field(name, { name = it }, "Название профиля")
                if (name.isNotBlank() && name.trim() != active.name) {
                    PrimaryButton("Переименовать", Modifier.fillMaxWidth()) { model.execute(Commands.RenameBudget(active.id, name.trim())) }
                }
            }
            SecondaryButton("Новый профиль", Modifier.fillMaxWidth()) { model.nav.push(Route.Setup) }
            if (doc.budgets.none { it.id == "demo" }) {
                SecondaryButton("Открыть пример", Modifier.fillMaxWidth()) {
                    model.execute(Commands.CreateBudget(Demo.budget(model.now())))
                    model.nav.reset()
                }
            }
            if (active != null) {
                SecondaryButton("Удалить профиль «${active.name}»", Modifier.fillMaxWidth()) {
                    if (model.execute(Commands.DeleteBudget(active.id))) model.nav.reset()
                }
                Muted("Удаление можно отменить кнопкой «Вернуть», пока приложение открыто. Надёжнее — сначала сделать резервную копию.")
            }
        }
    }
}

/** Резервная копия: весь файл данных текстом — скопировать и восстановить. */
@Composable
internal fun BackupScreen(model: AppModel) {
    val clipboard = LocalClipboardManager.current
    var pasted by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize()) {
        SubHeader("Резервная копия", onBack = { model.nav.pop() })
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            CardBox {
                Title("Сохранить")
                Muted("Все профили и записи копируются текстом. Вставьте его в заметку или письмо себе — это и есть копия.")
                PrimaryButton("Скопировать копию", Modifier.fillMaxWidth()) {
                    val text = Codec.encode(model.document)
                    clipboard.setText(AnnotatedString(text))
                    model.say("Копия в буфере: ${text.length / 1024 + 1} КБ")
                }
            }
            CardBox {
                Title("Восстановить")
                Muted("Вставьте текст копии. Текущие данные заменятся; «Вернуть» отменит замену, пока приложение открыто.")
                OutlinedTextField(
                    pasted, { pasted = it; error = null }, Modifier.fillMaxWidth().heightIn(min = 120.dp, max = 220.dp),
                    label = { Text("Текст копии") }, isError = error != null,
                    supportingText = if (error != null) {
                        { Text(error ?: "") }
                    } else null,
                )
                SecondaryButton("Вставить из буфера", Modifier.fillMaxWidth()) { pasted = clipboard.getText()?.text ?: "" }
                PrimaryButton("Восстановить", Modifier.fillMaxWidth(), enabled = pasted.isNotBlank()) {
                    val doc = runCatching { Codec.decode(pasted.trim()) }
                    doc.onSuccess {
                        if (model.execute(Commands.Restore(it))) {
                            pasted = ""
                            model.nav.reset()
                        }
                    }.onFailure { error = "Это не копия «Консильери C»: ${it.message}" }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}
