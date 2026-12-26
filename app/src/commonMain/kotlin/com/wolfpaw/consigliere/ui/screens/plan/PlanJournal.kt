package com.wolfpaw.consigliere.ui.screens.plan

import androidx.compose.foundation.background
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
import com.wolfpaw.consigliere.ui.screens.money.monthTitle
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
) {
    val edited get() = item != null || fact != null
}

private fun editable(ref: String) = listOf("salary:", "advance:", "bill:", "income:", "series:").any { ref.startsWith(it) }

internal fun journalCells(p: Profile, s: FinanceSnapshot, ym: YearMonth): List<JournalCell> = buildList {
    val start = maxOf(ym.first, s.asOf)
    s.goalRoad.month(ym)?.let {
        add(JournalCell("Досрочка и другие цели", it.budget, start))
    }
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
            val item = p.oneOffs.firstOrNull { it.id == journalId(ym, kind, card.id) }
            if (item != null && item.date != start) continue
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

internal fun journalChange(p: Profile, cell: JournalCell, today: Date, amount: Kop?, day: Date, accountId: AccountId?): Profile {
    val ym = cell.date.ym
    require(day.ym == ym && day >= today && (amount == null || amount.v >= 0))
    if (cell.kind != null) {
        val id = journalId(ym, cell.kind, cell.card)
        val keep = p.oneOffs.filterNot { it.id == id }
        if (amount == null || amount.v == 0L) return p.copy(oneOffs = keep)
        val target = requireNotNull(accountId)
        val entry = OneOff(id, day, amount, cell.kind, cell.label,
            account = target.takeIf { cell.kind != OneOffKind.INCOME }, card = cell.card,
            to = target.takeIf { cell.kind == OneOffKind.INCOME })
        return p.copy(oneOffs = keep + entry)
    }
    if (cell.ref != null) {
        val keep = p.facts.filterNot { it == cell.fact }
        if (amount == null) return p.copy(facts = keep)
        val fact = cell.fact?.copy(amount = amount, recordedAt = today)
            ?: Fact(cell.ref, cell.date, amount, recordedAt = today)
        return p.copy(facts = keep + fact)
    }
    val keep = p.journalTargets.filterNot { it.ym == ym }
    return p.copy(journalTargets = if (amount == null) keep else keep + JournalTarget(ym, amount))
}

@Composable
internal fun PlanJournal(state: AppState, profile: Profile, base: FinanceSnapshot, selected: YearMonth,
                         onSelect: (YearMonth) -> Unit, close: () -> Unit) {
    val index = base.months.indexOfFirst { it.ym == selected }.coerceAtLeast(0)
    val ym = base.months[index].ym
    var cell by remember(ym, profile) { mutableStateOf<JournalCell?>(null) }
    Dialog(onDismissRequest = { if (cell != null) cell = null else close() },
        properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(Kit.Bg).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                KitTitle("Журнал", Modifier.weight(1f))
                KitButton(if (cell == null) "Закрыть" else "Отмена", secondary = true, small = true) {
                    if (cell != null) cell = null else close()
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween) {
                KitButton("‹", enabled = index > 0 && cell == null, description = "Предыдущий месяц") { onSelect(ym.prev()) }
                KitTitle(monthTitle(ym.m).replaceFirstChar { it.uppercase() } + " " + ym.y)
                KitButton("›", enabled = index < base.months.lastIndex && cell == null, description = "Следующий месяц") { onSelect(ym.next()) }
            }
            key(ym, cell) {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).imePadding(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val edit = cell
                    if (edit != null) {
                        JournalEditor(state, profile, base, index, edit, close)
                    } else {
                        JournalTotals(base, index)
                        if (index == 0) {
                            val shorts = remember(base, profile) {
                                com.wolfpaw.consigliere.ui.screens.money.accountShortsOf(base, profile, base.asOf)
                                    .filter { it.date.ym == ym }.sortedBy { it.date }
                            }
                            if (shorts.isNotEmpty()) KitTitle("Пополнить к платежам")
                            shorts.forEach { short ->
                                JournalLine(short.name + " · до " + short.date.d + " числа", short.missing)
                            }
                            val history = remember(profile, base) { profile.closedParts.filter { it.end < ym.first } }
                            if (history.isNotEmpty() || base.checks.isNotEmpty()) {
                                var historyOpen by remember { mutableStateOf(false) }
                                KitButton(if (historyOpen) "Скрыть историю" else "Прошлые месяцы",
                                    secondary = true, fullWidth = true, small = true) { historyOpen = !historyOpen }
                                if (historyOpen) {
                                    history.groupBy { it.start.ym }.entries.sortedByDescending { it.key }.forEach { (key, parts) ->
                                        JournalLine(monthTitle(key.m) + " " + key.y + " · закрытый бюджет",
                                            Kop(parts.sumOf { it.allotted.v }))
                                    }
                                    if (base.checks.isNotEmpty()) KitTitle("Сверки и поправки")
                                    base.checks.asReversed().forEach { check ->
                                        JournalLine(check.date.toString() + " · остаток", check.closing)
                                        JournalLine("Расхождение с расчётом", check.diff)
                                    }
                                }
                            }
                        }
                        KitTitle("Изменить только этот месяц")
                        KitLabel("Остальные суммы рассчитываются автоматически. Обычные траты можно не записывать.")
                        val cells = remember(base, profile, ym) { journalCells(profile, base, ym) }
                        cells.forEach { c ->
                            KitButton(c.label + "   " + (c.value?.let { rubAmount(it) } ?: "+"),
                                fullWidth = true, small = true, secondary = true) { cell = c }
                        }
                        KitTitle("По дням")
                        base.calendar.ofMonth(ym).filter { it.amount.v != 0L }.sortedBy { it.date }.forEach {
                            JournalLine(it.date.d.toString() + " · " + it.title.ifBlank {
                                if (it.amount.v < 0) "Списание" else "Поступление"
                            }, it.amount)
                        }
                        base.loanSchedule.filter { it.ym == ym }.forEach { loan ->
                            KitTitle(profile.loans.firstOrNull { it.id == loan.loanId }?.name ?: "Кредит")
                            JournalLine("Платёж", loan.payment)
                            JournalLine("Из него проценты", loan.interest)
                            JournalLine("Досрочно", loan.prepaid)
                            JournalLine("Долг на конец", loan.closing)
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
    Column(Modifier.fillMaxWidth().background(Kit.Surface).padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        JournalLine("На начало", r.opening)
        JournalLine("+ Доход", r.income)
        JournalLine("− Платежи и цели", r.payments)
        JournalLine("После платежей за месяц", r.income - r.payments)
        JournalLine("− На жизнь за месяц", r.ordinary)
        JournalLine("Изменение остатка", r.closing - r.opening)
        JournalLine("На конец", r.closing, true)
        JournalLine("Лимит на жизнь", r.cap)
        JournalLine("Потрачено и назначено", r.used)
        if (r.over.v > 0L) JournalLine("Сверх лимита", r.over)
        JournalLine("Осталось по бюджету", r.left, true)
        month.parts.forEach { part ->
            JournalLine("Дни " + part.start.d + "–" + part.end.d + " · остаток", part.working.working)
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
    val draft = remember(p, reset, parsed, date, account) {
        if ((!reset && parsed == null) || date == null || date < base.asOf) null
        else journalChange(p, cell, base.asOf, parsed, date, account?.id)
    }
    var preview by remember(draft) { mutableStateOf<FinanceSnapshot?>(null) }
    LaunchedEffect(draft) {
        error = null
        if (draft != null && draft != p) {
            delay(240)
            try {
                preview = withContext(Dispatchers.Default) { FinanceEngine(base.window).calculate(draft, base.asOf) }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { error = e.message ?: "Проверьте введённые данные" }
        }
    }
    KitTitle(cell.label)
    if (!reset) {
        MoneyField(amount, { amount = it }, "Сумма в рублях", "journal-amount")
        if (cell.kind != null) {
            if (cell.card == null) MoneyField(day, { day = it }, "Число месяца", "journal-day")
            else KitLabel("Взнос сегодня. Сохранится только перевод. Покупка ниже нужна для проверки.")
            KitButton("Счёт · " + account?.name.orEmpty(), secondary = true, fullWidth = true) {
                val pos = accounts.indexOfFirst { it.id == account?.id }
                account = accounts[(pos + 1) % accounts.size]
            }
        } else KitLabel("Ноль пропускает этот взнос или платёж. Следующий месяц считается по правилам.")
    }
    if (cell.edited || (cell.ref == null && cell.kind == null && p.journalTargets.any { it.ym == ym })) {
        KitButton(if (reset) "Вернуть правку" else if (cell.kind == null) "Вернуть расчёт" else "Убрать запись",
            secondary = true, fullWidth = true) { reset = !reset }
    }
    val result = preview
    when {
        error != null -> KitLabel(error.orEmpty(), color = Kit.Warn)
        draft == null -> KitLabel("Проверьте сумму и дату. Прошедшие дни здесь закрыты.")
        draft == p -> KitLabel("Пока без изменений")
        result == null -> KitLabel("Пересчитываю журнал…")
        result.blocked -> KitLabel(result.gaps.firstOrNull { it.blocking }?.detail.orEmpty(), color = Kit.Warn)
        else -> {
            val funded = if (cell.card != null && parsed != null && parsed.v > 0) {
                val card = result.cards.firstOrNull { it.id == cell.card }
                val from = base.accounts.firstOrNull { it.id == account?.id }
                val oldPayment = if (cell.item?.account == account?.id) cell.item?.amount?.v ?: 0L else 0L
                val source = (from?.own?.v ?: 0L) + oldPayment
                if (card != null) {
                    val before = com.wolfpaw.consigliere.ui.screens.money.spendableToday(base)
                    val available = Kop(minOf(before.v + oldPayment, parsed.v, card.available.v, source).coerceAtLeast(0L))
                    JournalLine("На счёте до взноса", Kop(source))
                    JournalLine("Долг после взноса", card.debt)
                    JournalLine("Доступно по карте", card.available)
                    JournalLine("Из внесённого в пределах бюджета", available, true)
                    JournalLine("Долг после такой покупки", card.debt + Kop((available.v - card.own.v).coerceAtLeast(0)))
                    val due = result.cardGraceDue.filter { it.id == card.id }.minByOrNull { it.date }
                    if (due != null) JournalLine("По текущему долгу до " + due.date, due.amount)
                    KitLabel("Это часть бюджета периода. Взнос не увеличивает бюджет. Срок и возможность беспроцентного возврата новой покупки не подтверждены.", color = Kit.Warn)
                    if (source < parsed.v) KitLabel("На выбранном счёте недостаточно денег.", color = Kit.Warn)
                }
                card != null && source >= parsed.v
            } else true
            KitTitle("До и после · на конец месяца")
            for (i in 0..minOf(index + 2, base.months.lastIndex)) {
                val old = base.months[i].row
                val new = result.months[i].row
                if (i < index && old == new) continue
                JournalLine(monthTitle(old.ym.m) + " " + old.ym.y + "   " + rubAmount(old.closing) + " →", new.closing, true)
                if (old.cap != new.cap) JournalLine("Лимит " + rubAmount(old.cap) + " →", new.cap)
            }
            JournalTotals(result, index)
            KitButton("Сохранить", Modifier.testTag("journal-save"), fullWidth = true, enabled = funded) {
                if (state.profile != p || state.asOf != base.asOf) error = "Данные изменились. Откройте журнал заново."
                else {
                    val saved = state.update(draft)
                    if (saved is SaveOutcome.Failed) error = saved.message else close()
                }
            }
        }
    }
}
