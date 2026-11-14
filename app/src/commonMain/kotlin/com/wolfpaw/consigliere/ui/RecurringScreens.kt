package com.wolfpaw.consigliere.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.wolfpaw.consigliere.core.*

// ---------- Повтор в форме записи (макеты 2.13, одна форма для траты, дохода и перевода) ----------

/** Блок «Повтор» формы: 0 раз, 1 месяц, 2 квартал, 3 год, 4 каждые N дней; окончание с даты по желанию. */
class RepeatState(pick0: Int = 0, end0: Date? = null) {
    var pick by mutableStateOf(pick0)
    var days by mutableStateOf("14")
    var hasEnd by mutableStateOf(end0 != null)
    var end by mutableStateOf(end0)
    var endOpen by mutableStateOf(false)

    val repeats: Boolean get() = pick > 0
    val period: RecPeriod get() = when (pick) { 2 -> RecPeriod.QUARTER; 3 -> RecPeriod.YEAR; 4 -> RecPeriod.DAYS; else -> RecPeriod.MONTH }
    val daysInt: Int get() = days.filter { it.isDigit() }.toIntOrNull() ?: 0
    /** Можно записывать: для «каждые N дней» нужно число от 1 до 365. */
    val valid: Boolean get() = pick != 4 || daysInt in 1..365

    /** Последнее повторение: выбранная дата, но не раньше первого. */
    fun untilFor(first: Date): Date? = if (!hasEnd) null else (end ?: first.plusDays(365)).let { if (it < first) first else it }

    fun rule(name: String, kind: RecKind, amount: Kop, first: Date, account: String?, to: String? = null, category: String = "", max: Kop = 0) =
        Recurring("", name, kind, amount, first, period, if (pick == 4) daysInt else 0, untilFor(first), account, to, category, max)
}

/** «каждый месяц 24-го», «раз в квартал, 15-го», «раз в год, 1 марта», «каждые 10 дней». */
fun periodText(r: Recurring): String = when (r.period) {
    RecPeriod.MONTH -> "каждый месяц ${r.start.d}-го"
    RecPeriod.QUARTER -> "раз в квартал, ${r.start.d}-го"
    RecPeriod.YEAR -> "раз в год, ${dayMonth(r.start)}"
    RecPeriod.DAYS -> if (r.days == 1) "каждый день" else "каждые ${days(r.days)}"
}

/** То же, коротко, для строки ленты. */
fun periodShort(r: Recurring): String = when (r.period) {
    RecPeriod.MONTH -> "каждый месяц"
    RecPeriod.QUARTER -> "раз в квартал"
    RecPeriod.YEAR -> "раз в год"
    RecPeriod.DAYS -> if (r.days == 1) "каждый день" else "каждые ${days(r.days)}"
}

/** Подпись строки ленты для повторяющейся операции. */
fun recSub(r: Recurring, planned: Boolean): String = when (r.kind) {
    RecKind.TRANSFER -> "на ${r.to ?: "счёт"} · ${periodShort(r)}"
    RecKind.SPEND -> periodShort(r) + if (planned) " · уже вычтено" else ""
    RecKind.INCOME -> periodShort(r)
}

private fun repeatText(st: RepeatState, first: Date): String = when (st.pick) {
    1 -> "каждый месяц ${first.d}-го"
    2 -> "раз в квартал, ${first.d}-го"
    3 -> "раз в год, ${dayMonth(first)}"
    4 -> if (st.daysInt == 1) "каждый день" else "каждые ${days(st.daysInt)}"
    else -> ""
} + (st.untilFor(first)?.let { ", последний раз ${dayMonth(it)} ${it.y}" } ?: "")

/** Повтор: период, число дней и окончание. [withOnce] — есть ли вариант «Раз» (у нового постоянного дохода его нет). */
@Composable
fun RepeatPicker(st: RepeatState, first: Date, today: Date, withOnce: Boolean) {
    val labels = listOf("Раз", "Месяц", "Квартал", "Год", "N дней")
    val off = if (withOnce) 0 else 1
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column { Lbl("Повтор"); Spacer(Modifier.height(6.dp)); Seg(labels.drop(off), st.pick - off) { st.pick = it + off } }
        if (st.pick == 4) Column {
            Lbl("Каждые сколько дней"); Spacer(Modifier.height(6.dp))
            TextIn(st.days, { st.days = it.filter { c -> c.isDigit() }.take(3) }, "14", number = true, suffix = "дней")
        }
        if (st.repeats) {
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp)).background(C.raised).padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.weight(1f)) {
                    T("Закончится", 14)
                    Sub(if (st.hasEnd) "последнее повторение в выбранный день" else "повторяется, пока не отключите", size = 12)
                }
                Toggle(st.hasEnd) { st.hasEnd = !st.hasEnd; if (st.hasEnd && st.end == null) st.end = first.plusDays(365) }
            }
            if (st.hasEnd) DateField(st.untilFor(first) ?: first, today, st.endOpen, { st.endOpen = !st.endOpen }, label = "Последнее повторение", year = true, min = first) {
                st.end = it; st.endOpen = false
            }
        }
    }
}

/** Что сказать под формой, когда выбран повтор. */
fun repeatNote(st: RepeatState, first: Date, kind: RecKind, life: Int = 0, onSavings: Boolean = false): String = "Повторяется ${repeatText(st, first)}. " + when (kind) {
    // [onSavings]: доход и трата на накопительном счёте меняют только накопления (задача №20).
    RecKind.SPEND -> if (onSavings) "Уменьшит накопления, деньги на жизнь не изменятся." else "Уйдёт из денег на жизнь заранее, как коммуналка."
    RecKind.INCOME -> if (onSavings) "Увеличит накопления, деньги на жизнь не изменятся." else "Войдёт в план как плановый доход."
    // [life]: -1 на накопления, 1 с накоплений, 0 между счетами одного рода (см. Engine.transferLife).
    RecKind.TRANSFER -> when (life) {
        -1 -> "Уйдёт из денег на жизнь заранее, как взнос в цель."
        1 -> "Войдёт в план как плановый доход, но не больше остатка накоплений."
        else -> "Деньги на жизнь не изменятся, поменяются остатки счетов."
    }
}

// ---------- Одно повторение: правка и удаление (макеты 2.19, 2.20) ----------

/**
 * Строка плана из повторяющейся операции. Сумму и дату можно поменять только у этого повторения или у этого и всех
 * следующих; счёт и категорию только у «этого и дальше» (правки одной даты хранят только сумму и дату).
 * Удаление показывает, что изменится в месяцах, до подтверждения. [scope0], [del0] — для снимков.
 */
@Composable
fun RecurringSheet(model: AppModel, f: Flow, r: Recurring, onClose: () -> Unit, scope0: Int = 0, del0: Int = -2) {
    val p = model.profile
    val today = model.today
    val cat = when {
        r.kind == RecKind.SPEND && r.category.isNotEmpty() -> catOf(r.category, p.cats)
        r.kind == RecKind.TRANSFER -> catOf("Перевод", p.cats)
        else -> flowCat(f)
    }
    val executed = model.engine.executed(f)
    val main = p.accounts.firstOrNull { it.kind == Account.Kind.OWN }?.name ?: ""
    var text by remember { mutableStateOf(amountText(f.amount)) }
    var date by remember { mutableStateOf(f.date) }
    var calOpen by remember { mutableStateOf(false) }
    var scope by remember { mutableStateOf(scope0) }
    var acc by remember { mutableStateOf(r.account ?: main) }
    var to by remember { mutableStateOf(r.to ?: "") }
    var category by remember { mutableStateOf(r.category) }
    var allCats by remember { mutableStateOf(false) }
    // -2 — вопрос закрыт, -1 — выбор «только эта или эта и дальше», 0 и 1 — последствия выбранного.
    var del by remember { mutableStateOf(del0) }
    val prev = r.dates(r.start, f.planDate.plusDays(-1)).lastOrNull()
    val amt = parseRub(text.replace(" ", "")) ?: 0L
    // Правки отдельных будущих дат (пропуски, суммы, даты), которые «Эту и дальше» отменит.
    val lost = remember(p) { RecurringEdits.lostEdits(p, r, f.planDate) }
    fun payable(name: String) = p.accounts.firstOrNull { it.name == name }?.let { a -> a.kind != Account.Kind.CARD && p.loans.none { l -> l.name == a.name } } ?: false
    val toOk = payable(to)
    val fromOk = payable(acc)
    Sheet(onClose) {
        if (allCats) { CatPicker(category, { category = it; allCats = false }) { allCats = false }; return@Sheet }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(36.dp).clip(CircleShape).background(tint(cat.color)), contentAlignment = Alignment.Center) { Ic(cat.icon, cat.color, 18) }
            Column(Modifier.weight(1f)) {
                T(f.title, 18, 700)
                Sub(periodText(r) + (r.category.takeIf { it.isNotEmpty() && r.kind == RecKind.SPEND }?.let { " · $it" } ?: ""))
            }
        }
        if (executed) {
            Note("Пришло по факту: сумма и дата взяты из записанного дохода.", "info")
            Row { Btn2("Вернуть как по плану", "back") { model.revertPlanned(f); onClose() } }
        }
        AmountInput(text, { text = it }, if (r.kind == RecKind.INCOME) C.green else C.text, focus = false)
        DateField(date, today, calOpen, { calOpen = !calOpen }, year = date.y != today.y, min = if (scope == 1) prev?.plusDays(1) else null) { date = it; calOpen = false }
        if (scope == 1) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when (r.kind) {
                RecKind.SPEND -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
                    Drop("Категория", category.ifEmpty { "Без категории" }, Modifier.weight(1f)) { allCats = true }
                    AccDrop("Со счёта", p.accounts.filter { it.kind != Account.Kind.SAVINGS }, acc, Modifier.weight(1f)) { acc = it }
                }
                RecKind.INCOME -> AccDrop("На счёт", p.accounts.filter { it.kind != Account.Kind.CARD }, acc) { acc = it }
                RecKind.TRANSFER -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
                    // Кредитку и кредит в «Откуда» и «Куда» выбрать нельзя: погашение идёт по плану карты, снятие и переводы с кредитки — задача №14.
                    AccDrop("Откуда", p.accounts.filter { payable(it.name) }, acc, Modifier.weight(1f)) { acc = it }
                    AccDrop("Куда", p.accounts.filter { payable(it.name) }, to, Modifier.weight(1f)) { to = it }
                }
            }
            if (executed) Note("Это повторение уже исполнено и не изменится. Новые условия начнутся со следующего.", "info")
            if (lost > 0) Note("Правки отдельных дат отменятся: $lost.", "warn")
        } else Sub("Сумма и дата меняются только у этого повторения. Счёт и категорию можно поменять в «Эту и дальше».", size = 12)
        Column { Lbl("Что поменять"); Spacer(Modifier.height(6.dp)); Seg(listOf("Только эту", "Эту и дальше"), scope) { scope = it } }
        if (f.amount != r.amount || PayMove.isMoved(f)) Row { Btn2("Вернуть как в правиле", "back") { model.restoreRecurringOne(r, f.planDate); onClose() } }
        Spacer(Modifier.weight(1f))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Btn2("Удалить", "trash", red = true) { del = -1 }
            Btn2("Копировать") {
                val a = acc.ifEmpty { main }
                when (r.kind) {
                    RecKind.SPEND -> model.addSpend(f.amount, a, r.category.ifEmpty { "Без категории" }, r.name, today)
                    RecKind.INCOME -> model.addIncome(f.amount, a, r.name, today)
                    RecKind.TRANSFER -> if (to.isNotEmpty()) model.addTransfer(f.amount, a, to, today, r.name)
                }
                onClose()
            }
        }
        Btn("Сохранить", amt > 0 && (r.kind != RecKind.TRANSFER || (to.isNotEmpty() && to != acc && toOk && fromOk))) {
            // Исполненное повторение при «Эту и дальше» остаётся как записано.
            if (executed && scope == 0) model.revertPlanned(f)
            if (scope == 0) model.editRecurringOne(r, f.planDate, amt, date)
            else model.editRecurringFrom(r, f.planDate, RecEdit(r.name, amt, date, category, acc.takeIf { it != main }, to.takeIf { r.kind == RecKind.TRANSFER && it.isNotEmpty() }))
            onClose()
        }
    }
    if (del > -2) Dialog({ del = -2 }) {
        T("Удалить «${f.title}»?", 18, 700)
        if (del < 0) {
            Sub("Это повторяющаяся операция, ${periodText(r)}.", size = 14)
            Row { Btn2("Только ${dayMonth(f.planDate)}", bg = C.raised2) { del = 0 } }
            Row { Btn2("${dayMonth(f.planDate)} и все следующие", red = true, bg = C.raised2) { del = 1 } }
            Row(Modifier.fillMaxWidth().height(44.dp).clickable { del = -2 }, horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) { T("Отмена", 15, 600) }
        } else {
            val one = del == 0
            val after = remember(del) { if (one) RecurringEdits.deleteOne(p, r, f.planDate) else RecurringEdits.endFrom(p, r, f.planDate) }
            val impact = remember(del) { RecurringEdits.impact(p, after, r, f.planDate) }
            Sub(if (one) "Только ${dayMonth(f.planDate)}, следующие останутся."
                else if (executed) "Это повторение уже исполнено, оно останется. Правило закончится после него."
                else "С ${dayMonth(f.planDate)} правило закончится, прошлые повторения останутся.", size = 14)
            Consequences(r, if (one) 1 else impact.count, if (one) f.amount else impact.total, impact.rows)
            Row { Btn2("Удалить", red = true, bg = C.raised2) {
                if (executed && one) model.revertPlanned(f)
                if (one) model.deleteRecurringOne(r, f.planDate) else model.endRecurringFrom(r, f.planDate)
                del = -2; onClose()
            } }
            Row(Modifier.fillMaxWidth().height(44.dp).clickable { del = -1 }, horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) { T("Назад", 15, 600) }
        }
    }
}

/** Месяцы подряд с одним и тем же «было → стало» сливаются в одну строку. */
internal fun groupMonths(rows: List<Triple<YearMonth, Kop, Kop>>): List<Pair<String, Pair<Kop, Kop>>> {
    val out = ArrayList<Triple<YearMonth, YearMonth, Pair<Kop, Kop>>>()
    for ((ym, a, b) in rows) {
        val last = out.lastOrNull()
        if (last != null && last.second.next() == ym && last.third == (a to b)) out[out.lastIndex] = Triple(last.first, ym, a to b)
        else out += Triple(ym, ym, a to b)
    }
    return out.map { g -> (if (g.first == g.second) monthShort(g.first) else "${monthShort(g.first)} – ${monthShort(g.second)}") to g.third }
}

/** Что изменится: сколько повторений уйдёт и как поменяются деньги на жизнь по месяцам. */
@Composable
internal fun Consequences(r: Recurring, count: Int, total: Kop, rows: List<Triple<YearMonth, Kop, Kop>>) {
    val verb = when (r.kind) { RecKind.SPEND -> "Не спишется"; RecKind.INCOME -> "Не придёт"; RecKind.TRANSFER -> "Не переведётся" }
    T("$verb: $count ${plural(count, "раз", "раза", "раз")}, ${money(total)} ₽", 14, 600)
    if (rows.isEmpty()) Sub("Деньги на жизнь не изменятся.", size = 13)
    else {
        Sub("Деньги на жизнь в месяц", size = 13)
        val groups = groupMonths(rows)
        groups.take(4).forEach { (label, v) ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                T(label, 14, modifier = Modifier.weight(1f), lines = 1)
                T("${money(v.first)} → ${money(v.second)}", 14, 700, lines = 1)
            }
        }
        if (groups.size > 4) Sub("и ещё ${groups.size - 4} ${plural(groups.size - 4, "период", "периода", "периодов")}", size = 12)
    }
}

// ---------- «Мои данные»: список повторяющихся ----------

@Composable
fun RecurringSection(model: AppModel, act: DataActions) {
    val p = model.profile
    val today = model.today
    val e = model.engine
    // Правило без единого повторения (удалено с первого) в списке не нужно.
    val rules = p.recurring.filter { r -> r.until.let { u -> u == null || u >= r.start } }
    val active = rules.filter { r -> r.until.let { u -> u == null || u >= today } }
    val ended = rules.filter { r -> r.until.let { u -> u != null && u < today } }
    Section("ПОВТОРЯЮЩИЕСЯ", "Добавить") { act.sheet(SheetReq("add:spend")) }
    CardBox(gap = 0, padV = 2, padH = 12) {
        if (active.isEmpty()) Li(52, false) { Sub("Подписки, переводы и регулярные доходы появятся здесь. Добавить можно в «Операции».") }
        active.forEachIndexed { k, r ->
            val next = e.occurrences(r, today).firstOrNull()
            val cat = if (r.kind == RecKind.TRANSFER) catOf("Перевод", p.cats) else if (r.kind == RecKind.INCOME) catOf("Доход", p.cats) else catOf(r.category, p.cats)
            Li(52, divider = k < active.lastIndex, onClick = next?.let { f -> { act.sheet(SheetReq("flow", flow = f)) } }) {
                Ic(cat.icon, cat.color, 20)
                Column(Modifier.weight(1f)) {
                    T(r.name, 15, 600, lines = 1)
                    Sub(periodText(r) + (r.until?.let { " · до ${dayMonth(it)}" } ?: ""))
                }
                T((if (r.kind == RecKind.INCOME) "+" else "") + money(r.amount), 15, 700, if (r.kind == RecKind.INCOME) C.green else C.text)
            }
        }
    }
    if (ended.isNotEmpty()) Archive("Закончились: ${ended.size}") {
        ended.forEach { r -> ArchiveRow(r.name, r.until?.let { u -> "последнее повторение ${dayMonth(u)} ${u.y}" } ?: "") {} }
    }
}

// ---------- Перенос даты выплаты зарплаты ----------

private fun moveWarningText(w: MoveWarning, f: Flow): String = when (w) {
    MoveWarning.MANUAL -> "Сдвиг только этой выплаты. Следующие идут по правилу работы, части месяца остаются по плановой дате ${dayMonth(f.planDate)}."
    MoveWarning.NOT_WORKDAY -> "В этот день выходной или праздник, банк обычно не платит."
    MoveWarning.OTHER_MONTH -> "Выплата придёт в другом месяце, а в расчёте останется в ${PREP[f.planDate.m - 1]}."
    MoveWarning.PAST -> "Эта дата уже прошла: выплата считается пришедшей в этот день."
}

/** Дата выплаты в листе зарплаты: можно сдвинуть только эту выплату, с предупреждением о ручном смещении. [moveTo0] — для снимков. */
@Composable
fun ColumnScope.SalaryDate(model: AppModel, f: Flow, onClose: () -> Unit, moveTo0: Date? = null) {
    var moveTo by remember { mutableStateOf(moveTo0 ?: f.date) }
    var open by remember { mutableStateOf(false) }
    DateField(moveTo, model.today, open, { open = !open }, label = "Дата выплаты") { moveTo = it; open = false }
    if (PayMove.isMoved(f) && moveTo == f.date) {
        Note("Дата сдвинута вручную. По плану ${dayMonth(f.planDate)}.", "info")
        Row { Btn2("Вернуть дату по плану", "back") { model.clearMove(f); onClose() } }
    }
    if (moveTo != f.date) {
        PayMove.warnings(model.engine.cal, f, moveTo, model.today).forEach { w -> Note(moveWarningText(w, f), if (w == MoveWarning.MANUAL) "info" else "warn") }
        Btn(if (moveTo == f.planDate) "Вернуть на ${dayMonth(moveTo)}" else "Перенести на ${dayMonth(moveTo)}") { model.moveFlow(f, moveTo); onClose() }
    }
}
