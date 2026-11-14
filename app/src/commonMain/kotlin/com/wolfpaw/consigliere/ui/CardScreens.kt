package com.wolfpaw.consigliere.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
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
fun CardSheet(model: AppModel, engine: Engine, now: Now, name: String, startTab: Int, onClose: () -> Unit, onTerms: () -> Unit, onPay: () -> Unit, onChange: () -> Unit = {}) {
    val acc = model.profile.accounts.firstOrNull { it.name == name && it.card != null }
    val t = acc?.card
    val run = engine.cards[name]
    if (acc == null || t == null || run == null) { onClose(); return }
    var tab by remember { mutableStateOf(startTab) }
    val today = now.today
    val st = run.at(today)
    val minText = if (t.minPctOn(today) > 0 || t.minFixedOn(today) > 0) "минимум ${cardPct(t.minPctOn(today))}, не меньше ${money(t.minFixedOn(today))} ₽ до ${t.minDay}-го" else "без минимального платежа"
    Sheet(onClose, gap = 10) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                T(name, 20, 800)
                Sub("${cardPct(t.rateOn(today))} · лимит ${money(acc.limit)} · $minText")
            }
            Pill("Условия") { onTerms() }
        }
        Well(gap = 4) {
            Row(verticalAlignment = Alignment.CenterVertically) { Sub("Долг на", Modifier.weight(1f), 14); Pill("сегодня, ${dayMonth(today)}", "cal", iconColor = C.accent) }
            T("${money(st.debt)} ₽", 30, 800)
            Sub("основной долг ${money(st.principal)} + проценты ${money(st.interest)}", size = 12)
        }
        if (t.minBelowCashInterest(st.principal, st.groups.filter { it.lost && it.cash }.sumOf { it.principal }, today))
            Note("Минимальный платёж меньше процентов: долг снятия не уменьшается.", "warn")
        CloseChart(run, today)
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
                listOf("Проценты идут на" to money(st.bearing), "Проценты в месяц сейчас" to "≈ " + money(monthlyInterest(t, st, today)))
            Kv(rows)
            Sub(when {
                t.grace <= 0 -> "Проценты идут со дня покупки."
                st.graceActive -> "Проценты не идут, пока каждую сумму вносят до её срока и вовремя платят минимум."
                else -> "Проценты идут на долг без льготы. Остальное остаётся без процентов, пока его гасят в срок."
            })
        }
        t.cash?.let { c -> Sub("Снятие и переводы: ${cardPct(t.cashRateOn(today))}, комиссия ${cardPct(c.feePctBp)}" + (if (c.feeMin > 0) ", не меньше ${money(c.feeMin)} ₽" else "") + (if (c.grace) ", с льготой" else ", без льготы"), size = 13) }
        Seg(listOf("График", "Строки банка", "Изменения"), tab) { tab = it }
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
        } else if (tab == 1) BankLinesTab(model, name, t, today)
        else ChangesTab(model, name, t, today, onChange)
        Spacer(Modifier.weight(1f))
        Btn("Внести платёж", onClick = onPay)
    }
}

/** Проценты в месяц на долг, который сейчас их несёт: основной долг без льготы по ставке карты, снятие и переводы по своей ставке (1/12 годовых). */
private fun monthlyInterest(t: CardTerms, st: CardState, d: Date): Kop =
    st.groups.filter { it.lost }.sumOf { g -> divRound(g.principal * (if (g.cash) t.cashRateOn(d) else t.rateOn(d)), 120_000) }

/** «Когда закроется» (макет 3.17): долг на конец каждого месяца, пока он не станет нулём; точка — месяц закрытия. */
@Composable
private fun CloseChart(run: CardRun, today: Date) {
    val debt = run.at(today).debt
    val closed = run.closedOn(today)
    val ends = generateSequence(today.ym) { it.next() }.map { it.last }.filter { it > today }.take(24).toList()
    val pts = (listOf(debt) + ends.map { run.at(it).debt }).let { l -> val z = l.indexOfFirst { it == 0L }; if (z >= 0) l.take(z + 1) else l }
    Well(gap = 6) {
        T("Когда закроется", 14, 700)
        when {
            debt <= 0L -> Sub("Долга нет.", size = 13)
            closed == null -> Sub("За время плана не закроется: платят только минимум.", size = 13)
            else -> Sub("Закроется в ${PREP[closed.m - 1]} ${closed.y}, если платить по плану.", size = 13)
        }
        if (pts.size >= 2) {
            val max = maxOf(1L, pts.max())
            Canvas(Modifier.fillMaxWidth().height(64.dp)) {
                val w = size.width; val h = size.height - 8.dp.toPx()
                drawLine(C.line, Offset(0f, h), Offset(w, h), 1f)
                val path = Path()
                pts.forEachIndexed { i, v ->
                    val x = i * w / (pts.size - 1); val y = h - v.toFloat() / max * (h - 6.dp.toPx())
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                drawPath(path, C.accent, style = Stroke(2.5.dp.toPx()))
                if (closed != null && pts.last() == 0L) drawCircle(C.green, 4.dp.toPx(), Offset(w, h))
            }
        }
    }
}

/** Изменения условий карты «с даты» (как у кредита): что действовало, что будет, кнопка «Изменить условия с даты». */
@Composable
private fun ChangesTab(model: AppModel, name: String, t: CardTerms, today: Date, onChange: () -> Unit) {
    fun line(rate: Int, pctBp: Int, fixed: Kop) = "${cardPct(rate)} · минимум ${cardPct(pctBp)}" + (if (fixed > 0) ", не меньше ${money(fixed)} ₽" else "")
    Sub("Банк меняет ставку или минимальный платёж: впишите новое с даты, прошлое не изменится.")
    Well(gap = 8) {
        Column { T("С начала", 14, 700, C.muted); Sub(line(t.rateBp, t.minPctBp, t.minFixed), size = 13) }
        t.changes.sortedBy { it.from }.forEach { c ->
            val future = c.from > today
            Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) {
                    T("С ${dayMonth(c.from)} ${c.from.y}", 14, 700, if (future) C.text else C.muted)
                    Sub(line(c.rateBp, c.minPctBp, c.minFixed), size = 13)
                    c.cashRateBp?.let { Sub("снятие и переводы ${cardPct(it)}", size = 13) }
                }
                if (future) Tag("будет", C.accent, C.selected)
                if (future) IBtn("trash", 32, 16, C.red) { model.removeCardChange(name, c.from) }
            }
        }
        if (t.changes.isEmpty()) Sub("Условия пока не менялись.", size = 12)
    }
    Row { Btn2("Изменить условия с даты", icon = "chart", onClick = onChange) }
}

/**
 * «Изменить условия с даты» (как «Что случилось с кредитом»): ставка после льготы, минимум, ставка снятия с выбранной даты.
 * Прошлые проценты не меняются. Предпросмотр: проценты в месяц и месяц закрытия до и после.
 */
@Composable
fun CardChangeSheet(model: AppModel, name: String, onBack: () -> Unit, date0: Date? = null, rate0: String? = null, minPct0: String? = null,
                    minFixed0: String? = null, cashRate0: String? = null) {
    val p = model.profile
    val acc = p.accounts.firstOrNull { it.name == name && it.kind == Account.Kind.CARD }
    val t = acc?.card
    if (acc == null || t == null) { LaunchedEffect(Unit) { onBack() }; return }
    val today = model.today
    var date by remember { mutableStateOf(date0 ?: today.plusDays(1)) }
    var cal by remember { mutableStateOf(false) }
    var rate by remember(date) { mutableStateOf(rate0 ?: amountText(t.rateOn(date).toLong())) }
    var minPct by remember(date) { mutableStateOf(minPct0 ?: amountText(t.minPctOn(date).toLong())) }
    var minFixed by remember(date) { mutableStateOf(minFixed0 ?: amountText(t.minFixedOn(date))) }
    var cashRate by remember(date) { mutableStateOf(cashRate0 ?: amountText(t.cashRateOn(date).toLong())) }
    val r = parseRub(rate)?.takeIf { it in 0..100_000 }?.toInt()
    val mp = parseRub(minPct)?.takeIf { it in 0..10_000 }?.toInt()
    val mf = parseRub(minFixed)
    val cr = parseRub(cashRate)?.takeIf { it in 0..100_000 }?.toInt()
    val ok = r != null && mp != null && mf != null && (t.cash == null || cr != null) && date >= today
    val changed = ok && (r != t.rateOn(date) || mp != t.minPctOn(date) || mf != t.minFixedOn(date) || (t.cash != null && cr != t.cashRateOn(date)))
    val after: Profile? = remember(p, date, r, mp, mf, cr) {
        if (ok && changed) AccountEdits.changeCardFrom(p, name, date, today, r, mp, mf, if (t.cash != null) cr else null) else null
    }
    val before = remember(p) { Engine(p).cards[name] }
    val next = remember(after) { after?.let { Engine(it).cards[name] } }
    Sheet(onBack) {
        H1("Изменить условия с даты")
        Sub("Карта «$name». Банк поменял ставку или минимум: прошлые проценты не меняются, новое действует с даты.", size = 14)
        DateField(date, today, cal, { cal = !cal }, "С какой даты", year = true, min = today) { date = it; cal = false }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) { Lbl("Ставка после льготы"); Spacer(Modifier.height(6.dp)); TextIn(rate, { rate = it }, "0", number = true, suffix = "%") }
            if (t.cash != null) Column(Modifier.weight(1f)) { Lbl("Ставка снятия"); Spacer(Modifier.height(6.dp)); TextIn(cashRate, { cashRate = it }, "0", number = true, suffix = "%") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) { Lbl("Минимум, % от долга"); Spacer(Modifier.height(6.dp)); TextIn(minPct, { minPct = it }, "0", number = true, suffix = "%") }
            Column(Modifier.weight(1f)) { Lbl("Не меньше"); Spacer(Modifier.height(6.dp)); TextIn(minFixed, { minFixed = it }, "0", number = true, suffix = "₽") }
        }
        if (next != null && before != null && changed) InfoBox {
            val st0 = before.at(date); val st1 = next.at(date)
            val a = monthlyInterest(t, st0, date)
            val nt = next.terms
            val b = monthlyInterest(nt, st1, date)
            T(if (b < a) "Проценты в месяц меньше: ≈ ${money(a)} → ${money(b)} ₽" else if (b > a) "Проценты в месяц больше: ≈ ${money(a)} → ${money(b)} ₽" else "Проценты в месяц те же: ≈ ${money(a)} ₽", 14, 700)
            val c0 = before.closedOn(today); val c1 = next.closedOn(today)
            fun end(d: Date?) = d?.let { "${PREP[it.m - 1]} ${it.y}" } ?: "позже плана"
            T(if (c0 == c1) "Закроется так же: ${end(c1)}." else "Закроется в ${end(c1)}, а не в ${end(c0)}.", 14)
        } else Sub("Измените ставку или минимум, и здесь появится, что поменяется.", size = 13)
        Spacer(Modifier.weight(1f))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Btn2("Отмена", height = 56, size = 16, onClick = onBack)
            Box(Modifier.weight(1f)) { Btn("Применить", changed) { model.changeCardFrom(name, date, r, mp, mf, if (t.cash != null) cr else null); onBack() } }
        }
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
    // Пропуск минимума: что бывает с льготой (три варианта, решение за человеком), штраф для третьего.
    var onMiss by remember { mutableStateOf(cur?.onMiss ?: MissPolicy.ALL_OPEN) }
    var fine by remember { mutableStateOf(amountText(cur?.missFine ?: 0L)) }
    var fineBp by remember { mutableStateOf(amountText((cur?.missFineBp ?: 0).toLong())) }
    // Снятие наличных и переводы с карты: свои ставка, комиссия и льгота (задача №14).
    val c0 = cur?.cash
    var cashOn by remember { mutableStateOf(c0 != null) }
    var cashRate by remember { mutableStateOf(amountText((c0?.rateBp ?: 0).toLong())) }
    var feePct by remember { mutableStateOf(amountText((c0?.feePctBp ?: 0).toLong())) }
    var feeMin by remember { mutableStateOf(amountText(c0?.feeMin ?: 0L)) }
    var cashGrace by remember { mutableStateOf(c0?.grace ?: false) }
    // Порядок погашения частей долга: по умолчанию худший для плана случай (сначала покупки, снятие гасится последним).
    var order by remember { mutableStateOf(cur?.repayOrder ?: RepayOrder.PURCHASES_FIRST) }
    val g = grace.toIntOrNull()
    val sd = stmt.toIntOrNull()
    val md = minDay.toIntOrNull()
    val r = parseRub(rate)
    val mp = parseRub(minPct)
    val mf = parseRub(minFixed)
    val fn = parseRub(fine)
    val fb = parseRub(fineBp)
    val cr = parseRub(cashRate)
    val fp = parseRub(feePct)
    val fm = parseRub(feeMin)
    val cash = if (cashOn && cr != null && fp != null && fp <= 10_000 && fm != null) CashTerms(cr.toInt(), fp.toInt(), fm, cashGrace) else null
    val terms = if (g != null && g >= 0 && sd != null && sd in 1..31 && md != null && md in 1..31 && r != null && mp != null && mp <= 10_000 && mf != null &&
        (onMiss != MissPolicy.KEEP_WITH_FINE || (fn != null && fb != null && fb <= 10_000)) && (!cashOn || cash != null))
        (cur ?: CardTerms(newId)).copy(mode = mode, grace = g, statementDay = sd, rateBp = r.toInt(), minPctBp = mp.toInt(), minFixed = mf, minDay = md, penaltyBp = pen,
            onMiss = onMiss, missFine = if (onMiss == MissPolicy.KEEP_WITH_FINE) fn ?: 0L else 0L, missFineBp = if (onMiss == MissPolicy.KEEP_WITH_FINE) fb?.toInt() ?: 0 else 0, cash = cash,
            repayOrder = order) else null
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
        Lbl("Если минимум не внесён")
        listOf(
            Triple(MissPolicy.ALL_OPEN, "Льгота пропадает на весь долг", "Проценты идут со дня покупок, по всем покупкам."),
            Triple(MissPolicy.UNPAID_ONLY, "Только на невнесённую часть", "Льготу теряют покупки, на которые пришёлся невнесённый остаток."),
            Triple(MissPolicy.KEEP_WITH_FINE, "Льгота остаётся, банк берёт штраф", "Штраф: сумма и процент от невнесённого."),
        ).forEachIndexed { k, (m, title, hint) ->
            Li(60, divider = k < 2, onClick = { onMiss = m }) {
                Dot(if (onMiss == m) C.accent else C.line2)
                Column(Modifier.weight(1f)) { T(title, 15, if (onMiss == m) 700 else 400); Sub(hint, size = 12) }
                if (onMiss == m) Ic("check", C.accent, 18)
            }
        }
        if (onMiss == MissPolicy.KEEP_WITH_FINE) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) { Lbl("Штраф"); Spacer(Modifier.height(6.dp)); TextIn(fine, { fine = it }, "0", number = true, suffix = "₽") }
            Column(Modifier.weight(1f)) { Lbl("И % от невнесённого"); Spacer(Modifier.height(6.dp)); TextIn(fineBp, { fineBp = it }, "0", number = true, suffix = "%") }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f)) {
                T("Снятие и переводы с карты", 15, 700)
                Sub("Свои ставка и комиссия. Без этого перевод с карты считается обычной покупкой.", size = 12)
            }
            Toggle(cashOn) { cashOn = !cashOn }
        }
        if (cashOn) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) { Lbl("Ставка, % годовых"); Spacer(Modifier.height(6.dp)); TextIn(cashRate, { cashRate = it }, "0", number = true, suffix = "%") }
                Column(Modifier.weight(1f)) { Lbl("Комиссия, % от суммы"); Spacer(Modifier.height(6.dp)); TextIn(feePct, { feePct = it }, "0", number = true, suffix = "%") }
            }
            Column { Lbl("Комиссия не меньше"); Spacer(Modifier.height(6.dp)); TextIn(feeMin, { feeMin = it }, "0", number = true, suffix = "₽") }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.weight(1f)) {
                    T("Льгота на снятие", 15, 700)
                    Sub(if (cashGrace) "Проценты не идут до срока, как у покупок." else "Проценты идут со дня снятия.", size = 12)
                }
                Toggle(cashGrace) { cashGrace = !cashGrace }
            }
            Lbl("Что гасится первым")
            listOf(
                Triple(RepayOrder.PURCHASES_FIRST, "Сначала покупки", "Снятие гасится последним, проценты по нему не занижены."),
                Triple(RepayOrder.CASH_FIRST, "Сначала снятие", "Как в договоре, если банк гасит снятие раньше."),
            ).forEachIndexed { k, (o, title, hint) ->
                Li(60, divider = k < 1, onClick = { order = o }) {
                    Dot(if (order == o) C.accent else C.line2)
                    Column(Modifier.weight(1f)) { T(title, 15, if (order == o) 700 else 400); Sub(hint, size = 12) }
                    if (order == o) Ic("check", C.accent, 18)
                }
            }
        }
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
