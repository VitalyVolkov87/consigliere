package com.wolfpaw.consigliere.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.wolfpaw.consigliere.core.*

/** Ставка: 2790 → «27,9%». */
private fun cardPct(bp: Int): String {
    val frac = bp % 100
    return "${bp / 100}" + (if (frac == 0) "" else "," + frac.toString().padStart(2, '0').trimEnd('0')) + "%"
}

/** Строка карты на экране «Цели»: долг и состояние льготы. */
@Composable
fun CardGoalRow(engine: Engine, now: Now, a: Account, onClick: () -> Unit) {
    val t = a.card ?: return
    val st = engine.cards[a.name]?.at(now.today)
    val sub = when {
        st == null -> "долг ${money(-a.balance)}"
        t.grace <= 0 -> "без льготы · проценты со дня покупки"
        st.graceActive -> "льгота действует" + (st.groups.mapNotNull { it.deadline }.minOrNull()?.let { " · ближайший срок ${dayMonth(it)}" } ?: "")
        else -> "проценты идут на ${money(st.bearing)}"
    }
    CardBox(onClick = onClick, gap = 6) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(40.dp).clip(CircleShape).background(C.raised), contentAlignment = Alignment.Center) { Ic("card", C.red, 20) }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row { T(a.name, 16, 700, modifier = Modifier.weight(1f)); T(money(st?.debt ?: -a.balance), 14, 700) }
                Sub(sub)
            }
            Ic("chev", C.faint, 18)
        }
    }
}

/** Лист кредитки с льготным периодом (макет LoanCard): долг, состояние льготы, график, строки банка. */
@Composable
fun CardSheet(model: AppModel, engine: Engine, now: Now, name: String, startTab: Int, onClose: () -> Unit, onTerms: () -> Unit, onPay: () -> Unit) {
    val acc = model.profile.accounts.firstOrNull { it.name == name && it.card != null }
    val t = acc?.card
    val run = engine.cards[name]
    if (acc == null || t == null || run == null) { onClose(); return }
    var tab by remember { mutableStateOf(startTab) }
    val today = now.today
    val st = run.at(today)
    val minText = if (t.minPctBp > 0 || t.minFixed > 0) "минимум ${cardPct(t.minPctBp)}, не меньше ${money(t.minFixed)} ₽ до ${t.minDay}-го" else "без минимального платежа"
    Sheet(onClose, gap = 10) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                T(name, 20, 800)
                Sub("${cardPct(t.rateBp)} · лимит ${money(acc.limit)} · $minText")
            }
            Pill("Условия") { onTerms() }
        }
        Well(gap = 4) {
            Row(verticalAlignment = Alignment.CenterVertically) { Sub("Долг на", Modifier.weight(1f), 14); Pill("сегодня, ${dayMonth(today)}", "cal", iconColor = C.accent) }
            T("${money(st.debt)} ₽", 30, 800)
            Sub("основной долг ${money(st.principal)} + проценты ${money(st.interest)}", size = 12)
        }
        val under = st.groups.filter { !it.lost && it.principal > 0 }
        Well(gap = 6) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                T("Льготный период", 14, 700, modifier = Modifier.weight(1f))
                when {
                    t.grace <= 0 -> Tag("без льготы", C.muted, C.raised)
                    st.graceActive -> Tag("действует", C.green, C.okBg)
                    else -> Tag("не действует", C.red, C.redBg)
                }
            }
            val rows = under.mapNotNull { gr -> gr.deadline?.let { "Без процентов до ${dayMonth(it)}" to money(gr.principal) } } +
                listOf("Проценты идут на" to money(st.bearing), "Проценты в месяц сейчас" to "≈ " + money(divRound(st.bearing * t.rateBp, 120_000)))
            Kv(rows)
            Sub(when {
                t.grace <= 0 -> "Проценты идут со дня покупки."
                st.graceActive -> "Проценты не идут, пока каждую сумму вносят до её срока и вовремя платят минимум."
                else -> "Проценты идут на долг без льготы. Остальное остаётся без процентов, пока его гасят в срок."
            })
        }
        Seg(listOf("График", "Строки банка"), tab) { tab = it }
        if (tab == 0) {
            val rows = run.events.filter { it.date >= today }.take(8)
            Column {
                Row(Modifier.fillMaxWidth().height(30.dp), verticalAlignment = Alignment.CenterVertically) {
                    listOf("Дата", "Платёж", "Сумма", "Долг").forEachIndexed { k, h -> T(h, 11, 600, C.muted, Modifier.weight(1f), if (k == 0) TextAlign.Start else TextAlign.End) }
                }
                rows.forEach { f ->
                    Row(Modifier.fillMaxWidth().height(40.dp), verticalAlignment = Alignment.CenterVertically) {
                        T("${f.date.d} ${SHORT[f.date.m - 1]}", 14, modifier = Modifier.weight(1f))
                        T(if (f.min) "минимум" else "погашение", 14, color = C.muted, modifier = Modifier.weight(1f), align = TextAlign.End)
                        T(money(f.amount), 14, modifier = Modifier.weight(1f), align = TextAlign.End)
                        T(money(run.at(f.date).debt), 14, 600, modifier = Modifier.weight(1f), align = TextAlign.End)
                    }
                }
                if (rows.isEmpty()) Sub("Платежей впереди нет")
            }
            Sub("Деньги уходят со своего счёта в день платежа. Покупки по карте уже потратили деньги на жизнь в своей части.", size = 12)
        } else BankLinesTab(model, name, t, today)
        Spacer(Modifier.weight(1f))
        Btn("Внести платёж", onClick = onPay)
    }
}

/** Строки из банка: «без процентов: сумма, до даты» и «минимум: сумма, до даты». */
@Composable
private fun BankLinesTab(model: AppModel, name: String, t: CardTerms, today: Date) {
    var min by remember { mutableStateOf(0) }
    var text by remember { mutableStateOf("") }
    var date by remember { mutableStateOf(today.plusDays(7)) }
    var cal by remember { mutableStateOf(false) }
    val amount = parseRub(text.replace(" ", "")) ?: 0L
    val open = t.lines.filter { it.until > today }.sortedBy { it.until }
    Sub("Что показывает банк на ${dayMonth(today)}: сколько можно внести без процентов и какой минимум. Строки становятся плановыми платежами.")
    if (open.isEmpty()) Sub("Строк пока нет. Весь долг считается без льготы.", color = C.text)
    else CardBox(gap = 0, padV = 2, padH = 12) {
        open.forEachIndexed { k, l ->
            Li(52, divider = k < open.lastIndex) {
                Ic(if (l.min) "bank" else "check", if (l.min) C.accent else C.green, 18)
                Column(Modifier.weight(1f)) {
                    T((if (l.min) "Минимум " else "Без процентов ") + money(l.amount) + " ₽", 15, 600)
                    Sub("до ${dayMonth(l.until)}")
                }
                IBtn("trash", 36, 16, C.red) {
                    val rest = t.lines - l
                    model.setCardTerms(name, t.copy(lines = rest, linesAt = if (rest.isEmpty()) null else t.linesAt))
                }
            }
        }
    }
    Seg(listOf("Без процентов", "Минимум"), min) { min = it }
    Column { Lbl("Сумма"); Spacer(Modifier.height(6.dp)); TextIn(text, { text = it }, "0", number = true, suffix = "₽") }
    DateField(date, today, cal, { cal = !cal }, "До какой даты") { date = it; cal = false }
    if (date <= today) Sub("Дата должна быть позже сегодняшней.", color = C.red)
    Btn("Добавить строку", amount > 0 && date > today) {
        model.setCardTerms(name, t.copy(linesAt = today, lines = t.lines.filter { it.until > today } + BankLine(min == 1, amount, date)))
        text = ""
    }
}

/** Условия льготы кредитки: шаблон банка, режим, срок, выписка, ставка, минимальный платёж. */
@Composable
fun CardTermsSheet(model: AppModel, name: String, onClose: () -> Unit, onDone: () -> Unit) {
    val acc = model.profile.accounts.firstOrNull { it.name == name && it.kind == Account.Kind.CARD }
    if (acc == null) { onClose(); return }
    val cur = acc.card
    val newId = remember { model.newKey("c") }
    var mode by remember { mutableStateOf(cur?.mode ?: GraceMode.MONTHS) }
    var grace by remember { mutableStateOf((cur?.grace ?: 0).toString()) }
    var stmt by remember { mutableStateOf((cur?.statementDay ?: 1).toString()) }
    var rate by remember { mutableStateOf(amountText((cur?.rateBp ?: 0).toLong())) }
    var minPct by remember { mutableStateOf(amountText((cur?.minPctBp ?: 0).toLong())) }
    var minFixed by remember { mutableStateOf(amountText(cur?.minFixed ?: 0L)) }
    var minDay by remember { mutableStateOf((cur?.minDay ?: 25).toString()) }
    var pen by remember { mutableStateOf(cur?.penaltyBp ?: 0) }
    val g = grace.toIntOrNull()
    val sd = stmt.toIntOrNull()
    val md = minDay.toIntOrNull()
    val r = parseRub(rate)
    val mp = parseRub(minPct)
    val mf = parseRub(minFixed)
    val terms = if (g != null && g >= 0 && sd != null && sd in 1..31 && md != null && md in 1..31 && r != null && mp != null && mp <= 10_000 && mf != null)
        (cur ?: CardTerms(newId)).copy(mode = mode, grace = g, statementDay = sd, rateBp = r.toInt(), minPctBp = mp.toInt(), minFixed = mf, minDay = md, penaltyBp = pen) else null
    Sheet(onClose, gap = 10) {
        Column {
            H1("Льготный период")
            Sub("Карта «$name»: от этих условий зависят сроки, проценты и минимальный платёж")
        }
        Lbl("Шаблон банка. Он только заполнит поля, дальше можно править")
        CardTemplates.all.forEach { tpl ->
            Chip(tpl.name, mode == tpl.mode && grace == tpl.grace.toString(), Modifier.fillMaxWidth()) {
                mode = tpl.mode; grace = tpl.grace.toString()
                tpl.minPctBp?.let { minPct = amountText(it.toLong()) }; tpl.minFixed?.let { minFixed = amountText(it) }; tpl.penaltyBp?.let { pen = it }
            }
        }
        Seg(listOf("По месяцам", "От выписки", "От покупки"), mode.ordinal) { mode = GraceMode.values()[it] }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                Lbl(if (mode == GraceMode.MONTHS) "Месяцев, считая месяц покупки" else "Дней"); Spacer(Modifier.height(6.dp))
                TextIn(grace, { grace = it }, "0", number = true)
            }
            Column(Modifier.weight(1f)) { Lbl("День выписки"); Spacer(Modifier.height(6.dp)); TextIn(stmt, { stmt = it }, "1", number = true) }
        }
        Sub("0: льготы нет, проценты идут со дня покупки.", size = 12)
        Column { Lbl("Ставка после льготы, % годовых"); Spacer(Modifier.height(6.dp)); TextIn(rate, { rate = it }, "0", number = true, suffix = "%") }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) { Lbl("Минимум, % от долга"); Spacer(Modifier.height(6.dp)); TextIn(minPct, { minPct = it }, "0", number = true, suffix = "%") }
            Column(Modifier.weight(1f)) { Lbl("Не меньше"); Spacer(Modifier.height(6.dp)); TextIn(minFixed, { minFixed = it }, "0", number = true, suffix = "₽") }
        }
        Column { Lbl("Вносить минимум до числа"); Spacer(Modifier.height(6.dp)); TextIn(minDay, { minDay = it }, "25", number = true) }
        Spacer(Modifier.weight(1f))
        if (cur == null && model.profile.loans.any { it.name == name }) Note("Обычный кредит с этим именем будет убран: платежи считаются по условиям карты.", "info")
        if (cur != null) Row { Btn2("Не считать льготу", "x", red = true) { model.setCardTerms(name, null); onDone() } }
        Btn(if (cur == null) "Включить льготный период" else "Сохранить", terms != null) {
            if (terms != null) { model.setCardTerms(name, terms); onDone() }
        }
    }
}

/** Вопрос после сверки: «Платёж по кредитке 18 400 ₽ до 25-го прошёл?» — да, частично, нет. */
@Composable
fun CardQuestionSheet(model: AppModel, q: CardQuestion, onClose: () -> Unit) {
    var sel by remember { mutableStateOf(0) }
    var text by remember { mutableStateOf("") }
    val part = parseRub(text.replace(" ", "")) ?: 0L
    val paid = when (sel) { 0 -> q.planned; 1 -> part; else -> 0L }
    val ok = sel != 1 || (part > 0 && part < q.planned)
    Sheet(onClose, gap = 10) {
        Column {
            H1("Платёж по кредитке ${money(q.planned)} ₽ до ${q.date.d}-го прошёл?")
            Sub("Сверка показала долг по карте «${q.account}» больше расчётного на ${money(q.shortfall)} ₽")
        }
        listOf("Да, внесён полностью", "Частично", "Нет, не внесён").forEachIndexed { k, label ->
            Li(52, divider = k < 2, onClick = { sel = k }) {
                Dot(if (sel == k) C.accent else C.line2)
                T(label, 15, if (sel == k) 700 else 400, modifier = Modifier.weight(1f))
                if (sel == k) Ic("check", C.accent, 18)
            }
        }
        if (sel == 1) Column { Lbl("Сколько внесено"); Spacer(Modifier.height(6.dp)); TextIn(text, { text = it }, "0", number = true, suffix = "₽") }
        Sub("Ответ поправит эту плановую строку, проценты пересчитаются. Долг останется таким, как вы ввели при сверке.", size = 13)
        Spacer(Modifier.weight(1f))
        Btn("Готово", ok) { model.answerCard(q, paid); onClose() }
    }
}
