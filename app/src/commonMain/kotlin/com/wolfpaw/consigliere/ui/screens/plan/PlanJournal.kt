package com.wolfpaw.consigliere.ui.screens.plan

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.finance.*
import com.wolfpaw.consigliere.core.model.*
import com.wolfpaw.consigliere.data.SaveOutcome
import com.wolfpaw.consigliere.ui.AppState
import com.wolfpaw.consigliere.ui.kit.*
import com.wolfpaw.consigliere.ui.screens.money.MoneyField
import com.wolfpaw.consigliere.ui.screens.money.MonthNavigation
import com.wolfpaw.consigliere.ui.screens.money.monthGestures
import com.wolfpaw.consigliere.ui.screens.money.monthTitle
import com.wolfpaw.consigliere.ui.screens.money.dateText
import com.wolfpaw.consigliere.ui.screens.money.parseRubSumText
import com.wolfpaw.consigliere.ui.screens.money.rubAmount
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

internal data class JournalCell(
    val label: String, val value: Kop?, val date: Date,
    val ref: String? = null, val fact: Fact? = null,
    val kind: OneOffKind? = null, val item: OneOff? = null,
    val card: AccountId? = null,
    val adjust: FinanceCardBudget? = null,
) {
    val edited get() = item != null || fact != null
}

private fun editable(ref: String) = listOf("salary:", "advance:", "bill:", "income:", "series:").any { ref.startsWith(it) }

internal fun journalCells(p: Profile, s: FinanceSnapshot, ym: YearMonth): List<JournalCell> = buildList {
    val start = maxOf(ym.first, s.asOf)
    val facts = p.facts.filter { editable(it.ref) && (it.movedTo ?: it.date).ym == ym }
    val matched = mutableSetOf<Fact>()
    for (e in s.calendar.ofMonth(ym).filter { it.date >= start && editable(it.ref) }.distinctBy { it.ref to it.date }) {
        val fact = facts.firstOrNull {
            (it.ref == e.ref || e.ref == it.ref + ":" + it.date.ym) &&
                ((it.movedTo ?: it.date) == e.date || e.ref.startsWith("salary:") || e.ref.startsWith("advance:"))
        }
        if (fact != null) matched += fact
        val title = e.title.ifBlank { when {
            e.ref.startsWith("salary:") -> "Зарплата"
            e.ref.startsWith("advance:") -> "Аванс"
            e.amount.v < 0 -> "Платёж"
            else -> "Доход"
        } }
        add(JournalCell(e.date.d.toString() + " · " + title, Kop(kotlin.math.abs(e.amount.v)), e.date, e.ref, fact))
    }
    for (f in facts.filter { it !in matched && it.amount.v == 0L && (it.movedTo ?: it.date) >= start }) {
        val title = when (f.ref.substringBefore(":")) {
            "advance" -> "Аванс"
            "salary" -> "Зарплата"
            "income" -> "Доход"
            "series" -> p.seriesVersions.lastOrNull { f.ref.startsWith("series:" + it.seriesId.v + ":") }
                ?.note?.takeIf { it.isNotBlank() } ?: "По расписанию"
            else -> "Платёж"
        }
        add(JournalCell("Пропуск " + (f.movedTo ?: f.date).d + " числа · " + title,
            f.amount, f.movedTo ?: f.date, f.ref, f))
    }
    if (p.accounts.any { it.holdsFreeMoney && it.currency == "RUB" }) {
        if (ym == s.asOf.ym) for (card in s.cards) {
            val kind = OneOffKind.CARD_PAY
            card.budget?.let { budget ->
                val payment = p.oneOffs.firstOrNull {
                    it.card == card.id && it.date == budget.since && it.cardBudget != null
                }
                if (payment != null) add(JournalCell("Остаток на покупки · " + card.name,
                    budget.remaining, start, kind = kind, item = payment, card = card.id, adjust = budget))
            }
            val prefix = journalId(ym, kind, card.id)
            val item = p.oneOffs.firstOrNull { it.date == start && it.card == card.id &&
                (it.id == prefix || it.id.v == prefix.v + "-" + start.d) }
            add(JournalCell("Внести на карту · " + card.name, item?.amount, start,
                kind = kind, item = item, card = card.id))
        }
        for (kind in listOf(OneOffKind.INCOME, OneOffKind.SPEND)) {
            val item = p.oneOffs.firstOrNull { it.id == journalId(ym, kind) }
            if (item != null && item.date < start) continue
            add(JournalCell(if (kind == OneOffKind.INCOME) "Разовый доход" else "Крупная покупка",
                item?.amount, item?.date ?: start, kind = kind, item = item))
        }
    }
}

private fun journalId(ym: YearMonth, kind: OneOffKind, card: AccountId? = null) =
    OneOffId("journal-" + kind.name + "-" + ym + (card?.let { "-" + it.v } ?: ""))

internal fun journalDraft(p: Profile, cell: JournalCell, today: Date, amount: Kop?, day: Date,
                          accountId: AccountId?, through: Date? = null): Profile? {
    if (day.ym != cell.date.ym || day < today || (amount != null && amount.v < 0L)) return null
    if (cell.adjust == null && cell.kind != null && (amount?.v ?: 0L) > 0L && accountId == null) return null
    return journalChange(p, cell, today, amount, day, accountId, through)
}

internal fun journalChange(p: Profile, cell: JournalCell, today: Date, amount: Kop?, day: Date, accountId: AccountId?,
                           through: Date? = null): Profile {
    val ym = cell.date.ym
    require(day.ym == ym && day >= today && (amount == null || amount.v >= 0))
    if (cell.adjust != null) {
        val payment = requireNotNull(cell.item)
        val route = requireNotNull(payment.cardBudget)
        val used = cell.adjust.assigned - cell.adjust.remaining
        val limit = if (amount == null) null else used + amount
        require(limit == null || limit <= payment.amount)
        return p.copy(oneOffs = p.oneOffs.map {
            if (it.id == payment.id) it.copy(cardBudget = route.copy(limit = limit)) else it
        })
    }
    if (cell.kind != null) {
        val prefix = journalId(ym, cell.kind, cell.card)
        val id = cell.item?.id ?: if (cell.card == null) prefix else OneOffId(prefix.v + "-" + day.d)
        val keep = p.oneOffs.filterNot { it.id == id }
        if (amount == null || amount.v == 0L) return p.copy(oneOffs = keep)
        val target = requireNotNull(accountId)
        val entry = OneOff(id, day, amount, cell.kind, cell.label,
            account = target.takeIf { cell.kind != OneOffKind.INCOME }, card = cell.card,
            to = target.takeIf { cell.kind == OneOffKind.INCOME },
            cardBudget = through?.let { end ->
                val earlier = cell.item?.cardBudget?.earlierPurchases ?: p.ops.filter {
                    it.account == cell.card && it.date == today &&
                        (it.kind == OpKind.SPEND || it.kind == OpKind.CARD_CASH || it.kind == OpKind.TRANSFER)
                }.map { it.id.v }
                CardBudgetPlan(end, earlier)
            })
        return p.copy(oneOffs = keep + entry)
    }
    if (cell.ref != null) {
        val keep = p.facts.filterNot { it == cell.fact }
        if (amount == null) return p.copy(facts = keep)
        val fact = cell.fact?.copy(amount = amount, recordedAt = today)
            ?: Fact(cell.ref, cell.date, amount, recordedAt = today)
        return p.copy(facts = keep + fact)
    }
    return p
}

@Composable
internal fun PlanJournal(state: AppState, profile: Profile, forecast: FinanceSnapshot, selected: YearMonth,
                         onSelect: (YearMonth) -> Unit, close: () -> Unit) {
    val current = forecast.months.first().ym
    val historical = selected < current
    var past by remember(selected, profile) { mutableStateOf<FinanceSnapshot?>(null) }
    LaunchedEffect(selected, profile) {
        if (historical) past = withContext(Dispatchers.Default) {
            com.wolfpaw.consigliere.ui.screens.money.historicalFeedSnapshot(profile, selected)
        }
    }
    val base = if (historical) past else forecast
    val ym = selected
    val index = base?.months?.indexOfFirst { it.ym == ym } ?: -1
    var cell by remember(ym, profile) { mutableStateOf<JournalCell?>(null) }
    var changes by remember(ym) { mutableStateOf(false) }
    com.wolfpaw.consigliere.ui.BackLevel(com.wolfpaw.consigliere.ui.NavLevelKind.SCREEN) {
        when {
            cell != null -> cell = null
            changes -> changes = false
            else -> close()
        }
    }
    fun browse(step: Int) {
        val next = if (step < 0) ym.prev() else ym.next()
        if (cell == null && next in profile.startDate.ym..forecast.months.last().ym) onSelect(next)
    }
    val gestures = if (cell == null) Modifier.monthGestures(ym, { step -> browse(step) }) else Modifier
    key(ym) {
        Column(Modifier.fillMaxSize().background(Kit.Bg).then(gestures),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            KitStrip(Modifier.testTag("journal-header")) {
                MonthNavigation(ym, ym != current && cell == null, ym > profile.startDate.ym && cell == null,
                    ym < forecast.months.last().ym && cell == null, { step -> browse(step) }) {
                    if (cell == null) onSelect(current)
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = Kit.ScreenPad), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (ym != current && cell == null) {
                    KitButton("Текущий месяц", Modifier.weight(1f), secondary = true, small = true) {
                        onSelect(current)
                    }
                } else KitTitle(if (cell == null) "Разбор месяца" else "Правки", Modifier.weight(1f))
                KitButton(if (cell == null) "К таблице" else "Отмена", secondary = true, small = true) {
                    if (cell != null) cell = null else close()
                }
            }
            if (base == null || index < 0) {
                KitLabel(if (base == null) "Загружаю месяц…" else "Данные за этот месяц недоступны.")
                return@Column
            }
            key(ym, cell, changes) {
                Column(Modifier.weight(1f).padding(horizontal = Kit.ScreenPad).verticalScroll(rememberScrollState()).imePadding(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val edit = cell
                    if (edit != null) {
                        JournalEditor(state, profile, base, index, edit) { cell = null }
                    } else {
                        base.notices.forEach { KitLabel(it, color = Kit.Warn) }
                        if (historical) KitLabel("История на конец месяца. Операции можно уточнить в разделе «Деньги».")
                        else KitButton(if (changes) "Свернуть" else "Изменить месяц",
                            Modifier.testTag("journal-edit"), small = true, fullWidth = true) { changes = !changes }
                        if (changes) {
                            val cells = remember(base, profile, ym) { journalCells(profile, base, ym) }
                            if (cells.isNotEmpty()) KitCard {
                                KitTitle("Правки месяца")
                                if ((profile.goalsBudget?.v ?: 0L) > 0L) KitLabel("Общий взнос меняется в разделе «Цели».")
                                for (c in cells) {
                                    val changed = c.edited
                                    KitRow(c.label, value = c.value?.let { rubAmount(it) } ?: "Добавить",
                                        valueColor = if (changed || c.value == null) Kit.Accent else Kit.Text,
                                        onClick = { cell = c })
                                }
                            }
                            if (cells.isEmpty()) KitLabel("Добавьте платёжный счёт в разделе данных.")
                        }
                        JournalTotals(base, index)
                        if (!historical) for (account in profile.accounts) {
                            if (account.card?.statements?.any { it.due >= state.asOf && ym in it.checked.ym..it.due.ym } == true)
                                KitCard { com.wolfpaw.consigliere.ui.screens.data.LegacyStatementReview(state, account) }
                        }
                        if (ym == current) {
                            val payments = remember(base, profile) {
                                financeIncomeTopUps(profile, base).filter { it.immediate }
                            }
                            if (payments.isNotEmpty()) KitCard {
                                KitTitle("К ближайшим платежам")
                                for (item in payments) {
                                    val label = if (item.unfunded) "Не хватает · " + item.recipientName
                                        else item.sourceName + " → " + item.recipientName
                                    JournalLine(label, item.amount)
                                }
                                KitLabel("Переводы можно запланировать на экране «Деньги».")
                            }
                            val history = remember(profile, base, ym) { profile.closedParts.filter { it.end < ym.first } }
                            if (history.isNotEmpty() || base.checks.isNotEmpty()) {
                                var historyOpen by remember { mutableStateOf(false) }
                                KitButton(if (historyOpen) "Скрыть историю" else "Прошлые месяцы",
                                    secondary = true, fullWidth = true, small = true) { historyOpen = !historyOpen }
                                if (historyOpen) {
                                    history.groupBy { it.start.ym }.entries.sortedByDescending { it.key }.forEach { (key, parts) ->
                                        JournalLine(monthTitle(key.m) + " " + key.y + " · закрытый бюджет",
                                            parts.firstNotNullOfOrNull { it.monthCap } ?: Kop(parts.sumOf { it.allotted.v }))
                                    }
                                    if (base.checks.isNotEmpty()) KitTitle("Сверки и поправки")
                                    base.checks.asReversed().forEach { check ->
                                        JournalLine(dateText(check.date) + " · остаток", check.closing)
                                        JournalLine("Расхождение с расчётом", check.diff)
                                    }
                                }
                            }
                        }
                        com.wolfpaw.consigliere.ui.kit.RevealSection("Платежи по дням", "journal-days") {
                        base.calendar.ofMonth(ym).filter { it.amount.v != 0L }.sortedBy { it.date }.forEach {
                            JournalLine(it.date.d.toString() + " · " + it.title.ifBlank {
                                if (it.amount.v < 0) "Списание" else "Поступление"
                            }, it.amount)
                        }
                        }
                        val loans = base.months[index].journal.loans
                        if (loans.isNotEmpty()) com.wolfpaw.consigliere.ui.kit.RevealSection(
                            "График кредитов", "journal-contracts", loans.size.toString()
                        ) {
                        loans.forEach { loan ->
                            KitTitle(loan.name)
                            JournalLine("Платёж", loan.payment)
                            JournalLine("Из него проценты", loan.interest)
                            JournalLine("Досрочно", loan.early)
                            JournalLine("Долг на конец", loan.closing)
                        }
                        }
                    }
                    Spacer(Modifier.height(32.dp))
                }
            }
        }
    }
}

@Composable
private fun JournalLine(label: String, value: Kop, bold: Boolean = false) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        KitLabel(label, Modifier.weight(1f), color = if (bold) Kit.Text else Kit.Muted)
        KitLabel(rubAmount(value), color = when { value.v < 0 -> Kit.Warn; bold -> Kit.Accent; else -> Kit.Text })
    }
}

@Composable
private fun JournalTotals(snapshot: FinanceSnapshot, index: Int) {
    val month = snapshot.months[index]
    val r = month.row
    val f = r.flows
    val j = month.journal
    var details by remember(month.ym) { mutableStateOf(false) }
    com.wolfpaw.consigliere.ui.kit.OverviewPanel("На конец месяца", rubAmount(r.closing),
        "На начало " + rubAmount(r.opening) + when {
            r.delta.v > 0L -> " · За месяц прибавится " + rubAmount(r.delta)
            r.delta.v < 0L -> " · За месяц убудет " + rubAmount(-r.delta)
            else -> " · Остаток не изменится"
        }, r.closing.v < 0L)
    KitCard {
        JournalLine("Доходы", r.income)
        JournalLine("Платежи", r.payments)
        val cardRows = snapshot.calendar.ofMonth(month.ym).filter {
            it.ref.startsWith("cardmin:") || it.ref.startsWith("cardgoal:")
        }.sortedBy { it.date }
        for (card in snapshot.cards) {
            val due = card.nextMinimum ?: continue
            if (due.date.ym == month.ym && due.left.v == 0L && due.requested.v > 0L) {
                KitLabel(card.name + " · минимум " + rubAmount(due.requested) +
                    ". Зачтено " + rubAmount(due.credited) + ", запланировано " + rubAmount(due.planned) +
                    ". Дополнительно к оплате 0 ₽.")
            }
        }
        for (entry in cardRows) {
            val minimum = entry.ref.startsWith("cardmin:")
            val id = entry.ref.substringAfter(":").substringBefore(":")
            val name = snapshot.cards.firstOrNull { it.id.v == id }?.name ?: "Кредитка"
            val kind = if (minimum) "минимум" else "из целей"
            JournalLine("в т. ч. " + entry.date.d + " · " + name + " · " + kind, -entry.amount)
        }
        JournalLine("На жизнь со своих счетов", r.cashForLife)
        if (r.over.v > 0L) KitLabel("Бюджет превышен на " + rubAmount(r.over) + ". Это уже учтено в остатке.", color = Kit.Warn)
        if (r.correction.v != 0L) JournalLine("Поправка по сверке", r.correction)
        if (r.borrowed.v != 0L) JournalLine("Получено в долг", r.borrowed)
        if (r.savingsTransfer.v != 0L) JournalLine("Переводы по накоплениям", r.savingsTransfer)
    }
    com.wolfpaw.consigliere.ui.kit.RevealSection("Из чего сложился остаток", "journal-equation") {
        JournalLine("На начало", r.opening)
        if (f.salary.v > 0) JournalLine("+ Выплаты по работе", f.salary)
        if (f.other.v > 0) JournalLine("+ Другие доходы", f.other)
        val mandatory = f.required + f.cardMinimum
        if (mandatory.v > 0) JournalLine("− Обязательные платежи", mandatory)
        if (f.reserved.v > 0) JournalLine("− Другие списания", f.reserved)
        if (f.cards.v > f.cardMinimum.v) JournalLine("− Прочие платежи по картам", f.cards - f.cardMinimum)
        if (f.early.v > 0) JournalLine("− Досрочно", f.early)
        if (f.goals.v > 0) JournalLine("− На цели", f.goals)
        JournalLine("Доходы за вычетом платежей", r.net, true)
        if (r.correction.v != 0L) JournalLine("Сверка", r.correction)
        if (r.savingsTransfer.v > 0L) JournalLine("+ Из накоплений", r.savingsTransfer)
        if (r.savingsTransfer.v < 0L) JournalLine("− В накопления", -r.savingsTransfer)
        if (r.borrowed.v > 0L) JournalLine("+ Получено в долг", r.borrowed)
        JournalLine("− На жизнь со своих счетов", r.cashForLife)
        Box(Modifier.fillMaxWidth().height(1.dp).background(Kit.Line))
        JournalLine("Изменение за месяц", r.delta)
        JournalLine("На конец", r.closing, true)
        val next = snapshot.months.getOrNull(index + 1)?.row
        if (next != null && next.net.v < 0) {
            JournalLine("Нехватка до расходов на жизнь · " + monthTitle(next.ym.m), -next.net)
        }
        if (r.over.v > 0L) {
            JournalLine("Сверх бюджета", r.over)
            KitLabel("Превышение уже учтено в остатке на конец месяца.", color = Kit.Warn)
        }
    }
    KitCard {
        KitTitle("Бюджет на жизнь")
        JournalLine("Выделено", r.cap)
        JournalLine("Потрачено", j.spent)
        if (j.planned.v != 0L) JournalLine("Занято по плану", j.planned)
        if (r.financed.v > 0L) JournalLine("В том числе в долг", r.financed)
        val routed = if (index == 0) snapshot.cardAllowances() else emptyMap()
        if (routed.isNotEmpty()) {
            JournalLine("Со своих счетов", r.left)
            for (card in snapshot.cards) {
                val amount = routed[card.id] ?: continue
                JournalLine("Карта «" + card.name + "»", amount)
            }
        }
        JournalLine("Осталось на жизнь", if (index == 0) snapshot.monthForPurchases ?: r.left else r.left, true)
        KitRow("Как рассчитано",
            expanded = details, onClick = { details = !details })
        if (details) {
            val b = r.bound
            if (b.kind != FinanceBoundKind.UNALIGNED && b.months > 0) {
                val d = b.dateKey
                val date = if (d.length == 10) d.takeLast(2) + "." + d.substring(5, 7) + "." + d.take(4)
                    else d.takeLast(2) + "." + d.take(4)
                val label = if (b.kind == FinanceBoundKind.END) "На конец " else "К дате "
                JournalLine(label + date + " до расходов на жизнь", b.balance)
                JournalLine("Предел в месяц · " + b.months + " мес.", b.limit)
                if (b.limit != r.cap) KitLabel("Предел и бюджет различаются. Учитываются закрытые периоды и заданная сумма на жизнь.")
            }
            month.parts.forEach { part ->
                val closed = part.working.closed
                JournalLine("Дни " + part.start.d + "–" + part.end.d + if (closed) " · итог" else " · остаток",
                    if (closed) part.working.signed else part.working.working)
            }
        }
    }
    j.check?.let { check ->
        KitCard {
            KitTitle("Сверка · " + dateText(check.day))
            for (a in check.accounts) {
                val own = a.own
                if (own == null) KitLabel(a.name + " · нет сверки в этот день")
                else JournalLine(a.name, own)
                a.debt?.takeIf { it.v > 0 }?.let { JournalLine("Долг · " + a.name, it) }
            }
            check.net?.let { JournalLine("За вычетом долга по картам", it, true) }
            j.actual?.let { JournalLine("Расходы за месяц", it) }
            j.variance?.let { JournalLine("Экономия или превышение", it) }
        }
    }
    if (j.loans.isNotEmpty() || j.cardDebt.v > 0L) KitCard {
        KitTitle("Долги на конец месяца")
        if (j.cardDebt.v > 0L) {
            JournalLine("По картам", j.cardDebt)
            JournalLine("Деньги за вычетом долга по картам", r.afterCards(j.cardDebt))
        }
        if (j.loans.isNotEmpty()) {
            JournalLine("По кредитам", j.loanDebt)
            JournalLine("Проценты за месяц", j.interest)
            for (l in j.paidEarly) JournalLine("Досрочно · " + l.name, l.early)
            for (l in j.closed) KitLabel("Закрытие · " + l.name, color = Kit.Accent)
        }
    }
}

@Composable
private fun JournalEditor(state: AppState, p: Profile, base: FinanceSnapshot, index: Int, cell: JournalCell, close: () -> Unit) {
    val ym = cell.date.ym
    val accounts = remember(p) { p.accounts.filter { it.holdsFreeMoney && it.currency == "RUB" } }
    var amount by remember { mutableStateOf(cell.value?.let { rubText(it) }.orEmpty()) }
    var day by remember { mutableStateOf(cell.date.d.toString()) }
    var account by remember { mutableStateOf(accounts.firstOrNull { it.id == (cell.item?.account ?: cell.item?.to) } ?: accounts.firstOrNull()) }
    var reset by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val rawDay = day.toIntOrNull() ?: 0
    val date = if (reset) cell.date else if (rawDay in 1..ym.days) ym.day(rawDay) else null
    val parsed = if (reset) null else parseRubSumText(amount)
    val part = base.months[index].parts.firstOrNull { base.asOf in it.start..it.end }
    var route by remember { mutableStateOf(cell.item?.cardBudget != null) }
    val existingRoute = cell.card != null && p.oneOffs.any { item ->
        item.card == cell.card && item.id != cell.item?.id && item.cardBudget?.let { it.through >= base.asOf } == true
    }
    val through = if (route && !reset) cell.item?.cardBudget?.through ?: part?.end else null
    val maxRemainder = cell.adjust?.let { requireNotNull(cell.item).amount - it.assigned + it.remaining }
    val draft = remember(p, reset, parsed, date, account, through) {
        if ((!reset && parsed == null) || date == null || date < base.asOf) null
        else if (maxRemainder != null && parsed != null && parsed > maxRemainder) null
        else if (!reset && parsed == cell.value && date == cell.date && through == cell.item?.cardBudget?.through &&
            (cell.item == null || account?.id == (cell.item.account ?: cell.item.to))) p
        else journalDraft(p, cell, base.asOf, parsed, date, account?.id, through)
    }
    var preview by remember(draft) { mutableStateOf<FinanceSnapshot?>(null) }
    LaunchedEffect(draft) {
        error = null
        if (draft != null && draft != p) {
            delay(240)
            try {
                preview = withContext(Dispatchers.Default) { state.previewPlan(draft) }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { error = e.message ?: "Проверьте введённые данные" }
        }
    }
    KitTitle(cell.label)
    if (!reset) {
        MoneyField(amount, { amount = it }, "Сумма в рублях", "journal-amount")
        if (maxRemainder != null) {
            KitLabel("Введите остаток до " + dateText(requireNotNull(cell.adjust).through) + ". Можно от нуля до " +
                rubAmount(maxRemainder) + ". Сам взнос и записанные покупки сохранятся.")
        } else if (cell.kind != null) {
            if (cell.card == null) MoneyField(day, { day = it }, "Число месяца", "journal-day")
            else {
                if (!existingRoute && part != null) {
                    KitSwitchRow("Для покупок с карты", route, tag = "journal-card-route") { route = it }
                }
                if (route && through != null) {
                    KitLabel("Взнос сегодня. Покупки до " + dateText(through) + " входят в бюджет периода. " +
                        "Можно не записывать каждую. В конце периода остаток будет учтён как покупка по плану.")
                } else KitLabel(if (existingRoute) "На покупки уже выделено. Этот взнос только уменьшит долг."
                    else "Погасить долг сегодня. Новых покупок в плане не появится.")
            }
            KitLabel(if (cell.kind == OneOffKind.INCOME) "Куда зачислить" else "Откуда списать")
            com.wolfpaw.consigliere.ui.kit.KitChipFlow {
                accounts.forEach { option ->
                    com.wolfpaw.consigliere.ui.kit.KitChip(option.name, option.id == account?.id,
                        tag = "journal-account-" + option.id.v) { account = option }
                }
            }
        } else KitLabel("Ноль пропускает этот взнос или платёж. Следующий месяц считается по правилам.")
    }
    if (cell.edited) {
        KitButton(if (reset) "Вернуть правку" else if (cell.kind == null || cell.adjust != null) "Вернуть расчёт" else "Убрать запись",
            secondary = true, fullWidth = true) { reset = !reset }
    }
    val result = preview
    when {
        error != null -> KitLabel(error.orEmpty(), color = Kit.Warn)
        parsed != null && parsed.v < 0L -> KitLabel("Введите сумму от нуля.", color = Kit.Warn)
        draft == null && maxRemainder != null -> KitLabel("Нужна сумма до " + rubAmount(maxRemainder), color = Kit.Warn)
        draft == null -> KitLabel("Проверьте сумму и дату. Прошедшие дни здесь закрыты.")
        draft == p -> KitLabel("Пока без изменений")
        result == null -> KitLabel("Пересчитываю журнал…")
        result.blocked -> {
            val issue = result.gaps.firstOrNull { it.blocking }
            val link = issue?.let { com.wolfpaw.consigliere.ui.screens.data.issueLink(draft, it) }
            KitLabel(if (link == null) "Проверьте сумму и дату." else link.label + ". " + link.hint, color = Kit.Warn)
        }
        result.months.getOrNull(index)?.ym != base.months[index].ym ->
            KitLabel("После правки этот месяц за пределами прогноза. Уточните дату или сумму.", color = Kit.Warn)
        else -> {
            val funded = if (cell.adjust != null) {
                val card = result.cards.firstOrNull { it.id == cell.card }
                if (card != null) {
                    val left = result.cardAllowances()[card.id] ?: Kop(0)
                    JournalLine("Осталось для покупок с карты", left)
                    JournalLine("Другими способами", com.wolfpaw.consigliere.ui.screens.money.spendableToday(result))
                    JournalLine("Долг сегодня", card.debt)
                    if (left.v > 0L) ReturnDetails(result, card, left)
                }
                card != null
            } else if (cell.card != null && parsed != null && parsed.v > 0) {
                val card = result.cards.firstOrNull { it.id == cell.card }
                val from = base.accounts.firstOrNull { it.id == account?.id }
                val oldPayment = if (cell.item?.account == account?.id) cell.item?.amount?.v ?: 0L else 0L
                val source = (from?.own?.v ?: 0L) + oldPayment
                val before = com.wolfpaw.consigliere.ui.screens.money.spendableToday(base)
                val oldAllowance = if (cell.item?.cardBudget != null) cell.item.amount.v else 0L
                val allowance = result.cardAllowances()[cell.card]?.v ?: 0L
                val previous = base.cards.firstOrNull { it.id == cell.card }
                val debt = (previous?.debt?.v ?: 0L) + (cell.item?.amount?.v ?: 0L)
                val max = minOf(source, before.v + oldAllowance, debt).coerceAtLeast(0L)
                val adequate = card != null && source >= parsed.v &&
                    (!route || (parsed.v <= max && allowance == card.budget?.remaining?.v &&
                        (allowance == parsed.v || cell.item?.cardBudget != null)))
                JournalLine("На счёте до взноса", Kop(source))
                if (card != null) {
                    JournalLine("Долг к концу дня", card.debt)
                    JournalLine("Доступно по данным карты", card.available)
                    if (route) {
                        val cash = com.wolfpaw.consigliere.ui.screens.money.spendableToday(result)
                        JournalLine("Можно с карты", Kop(allowance), true)
                        JournalLine("Другими способами", cash)
                        val other = result.cardAllowances().filterKeys { it != card.id }.values.sumOf { it.v }
                        if (other > 0L) JournalLine("С других кредиток", Kop(other))
                        JournalLine("Всего сейчас", cash + Kop(allowance + other), true)
                        val delta = result.months[index].row.cap - base.months[index].row.cap
                        if (delta.v != 0L) {
                            JournalLine("Изменение лимита месяца", delta)
                            KitLabel("Взнос и покупки меняют будущий график платежей. Лимит пересчитан с учётом этого графика.")
                        }
                        JournalLine("Долг после покупки на эту сумму",
                            card.debt + Kop((allowance - card.own.v).coerceAtLeast(0)))
                        ReturnDetails(result, card, Kop(allowance))
                    } else {
                        JournalLine("Со своих счетов после взноса",
                            com.wolfpaw.consigliere.ui.screens.money.spendableToday(result))
                        val due = result.cardGraceDeadlines.filter { it.id == card.id }.minByOrNull { it.date }
                        if (due != null) JournalLine("По текущему долгу до " + dateText(due.date), due.amount)
                    }
                }
                if (source < parsed.v) KitLabel("На выбранном счёте недостаточно денег.", color = Kit.Warn)
                else if (route && !adequate) KitLabel(
                    "Уменьшите взнос. Из текущего бюджета в счёт долга можно направить до " + rubAmount(Kop(max)) +
                        ". Банк и график платежей могут ограничить сумму.", color = Kit.Warn)
                adequate
            } else true
            val impacts = (0 until minOf(base.months.size, result.months.size)).filter { i ->
                val old = base.months[i].row
                val new = result.months[i].row
                i == index || old.cap != new.cap || old.closing != new.closing || old.over != new.over
            }
            var expanded by remember(index) { mutableStateOf(false) }
            KitTitle("Изменения по месяцам")
            val visible = if (expanded) impacts else (impacts.take(3) + index + impacts.takeLast(1)).distinct().sorted()
            for (i in visible) {
                val old = base.months[i].row
                val new = result.months[i].row
                JournalLine(monthTitle(old.ym.m) + " " + old.ym.y + "   " + rubAmount(old.closing) + " →", new.closing, true)
                if (old.cap != new.cap) JournalLine("Лимит " + rubAmount(old.cap) + " →", new.cap)
            }
            if (impacts.size > 4) KitButton(if (expanded) "Свернуть" else "Все изменения", secondary = true,
                small = true) { expanded = !expanded }
            KitButton("Сохранить", Modifier.testTag("journal-save"), fullWidth = true, enabled = funded) {
                if (state.profile != p || state.asOf != base.asOf) error = "Данные изменились. Откройте журнал заново."
                else {
                    val saved = state.edit { draft }
                    if (saved is SaveOutcome.Failed) error = saved.message else close()
                }
            }
            JournalTotals(result, index)
        }
    }
}

@Composable
private fun ReturnDetails(s: FinanceSnapshot, card: FinanceCardSummary, amount: Kop) {
    val check = s.returnCheck(card, amount)
    if (check == null) {
        KitLabel("Срок льготы для покупки сегодня неизвестен.", color = Kit.Warn)
        return
    }
    KitLabel("Если купить сегодня, расчётный срок возврата по условиям карты " + dateText(check.due) + ".")
    if (check.uncertainDebt) {
        KitLabel("Есть долг вне известной льготы. Срок для новой покупки не гарантирует отсутствие процентов.",
            color = Kit.Warn)
    }
    if (check.beyondCalendar) {
        KitLabel("Срок позже конца плана. Проверить возврат пока нельзя.", color = Kit.Warn)
        return
    }
    JournalLine("По известным срокам", check.required)
    JournalLine("Назначено на возврат", check.assigned)
    val firstGap = check.firstGap
    if (firstGap != null) {
        JournalLine("Не назначено к " + dateText(firstGap), check.missing, true)
        KitLabel("Погашение не обеспечено. Проверьте сумму по выписке банка.", color = Kit.Warn)
    } else {
        KitLabel("Платежи по известным срокам назначены. Проверьте остаток на счёте перед списанием.")
    }
}
