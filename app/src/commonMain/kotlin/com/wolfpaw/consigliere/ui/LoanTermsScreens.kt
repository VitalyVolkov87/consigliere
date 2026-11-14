package com.wolfpaw.consigliere.ui

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.wolfpaw.consigliere.core.*

// Задача №5: изменение условий кредита «с даты», плавающая ставка, рефинансирование (макеты 3.19, 3.20).

internal fun rateTxt(bp: Int) = "${bp / 100}," + (bp % 100).toString().padStart(2, '0').trimEnd('0').ifEmpty { "0" } + "%"
private fun rateField(bp: Int) = rateTxt(bp).removeSuffix("%")
private fun parseBp(s: String): Int? = parseRub(s)?.takeIf { it in 0..100_000 }?.toInt()
private fun endText(ym: YearMonth?) = ym?.let { "${PREP[it.m - 1]} ${it.y}" } ?: "позже плана"
private fun dateYear(d: Date) = "${dayMonth(d)} ${d.y}"

/** Ближайший день платежа кредита: сегодня, если он ещё не прошёл, иначе в следующем месяце. */
private fun nextPayDate(l: Loan, today: Date): Date { val d = today.ym.day(l.day); return if (d >= today) d else today.ym.next().day(l.day) }

/**
 * «Что случилось с кредитом?» (макеты 3.19 и 3.20): [refi] false, условия изменились с даты, прошлые платежи не меняются;
 * true, рефинансирую: новый кредит гасит этот, комиссия и страховка учтены в выгоде.
 * Параметры [date0]…[insMonthly0] задают начальные значения полей (для снимков).
 */
@Composable
fun LoanTermsSheet(model: AppModel, i: Int, refi: Boolean, onBack: () -> Unit, onRates: () -> Unit, onAccepted: (Int) -> Unit,
                   date0: Date? = null, rate0: String? = null, pay0: String? = null, months0: String? = null, byTerm0: Boolean = false,
                   fee0: String = "", ins0: String = "", insMonthly0: Boolean = false) {
    val p = model.profile
    val l = p.loans.getOrNull(i)
    if (l == null || l.closedOn != null) { LaunchedEffect(Unit) { onBack() }; return }
    val today = model.today
    var tab by remember { mutableStateOf(if (refi) 1 else 0) }
    var date by remember { mutableStateOf(date0 ?: nextPayDate(l, today)) }
    var calOpen by remember { mutableStateOf(false) }
    val canRefi = canRefinance(p, i)
    Sheet(onBack) {
        H1("Что случилось с кредитом?")
        Sub(l.name)
        if (canRefi) Seg(listOf("Изменились условия", "Рефинансирую"), tab) { tab = it; calOpen = false }
        if (tab == 0) ChangeBody(model, i, l, date, { date = it }, calOpen, { calOpen = !calOpen }, rate0, pay0, months0, byTerm0, onBack, onRates)
        else RefiBody(model, i, l, date, { date = it }, calOpen, { calOpen = !calOpen }, rate0, months0, fee0, ins0, insMonthly0, onBack, onAccepted)
    }
}

@Composable
private fun ColumnScope.ChangeBody(model: AppModel, i: Int, l: Loan, date: Date, onDate: (Date) -> Unit, calOpen: Boolean, onCal: () -> Unit,
                                   rate0: String?, pay0: String?, months0: String?, byTerm0: Boolean, onBack: () -> Unit, onRates: () -> Unit) {
    val p = model.profile
    val today = model.today
    Sub("Тот же кредит, те же деньги: банк снизил ставку, пересчитал платёж или срок. Прошлые платежи не меняются, новое действует с даты.", size = 14)
    // Кредит с датой выдачи (задача №33): условия можно менять и с даты до начала плана, платежи там посчитаны по графику.
    val pastFrom = l.issuedOn?.takeIf { it < p.startMonth.first }
    DateField(date, today, calOpen, onCal, "С какой даты", year = true, min = pastFrom ?: today) { onDate(it); onCal() }
    val badGap = date < today && !model.pastChangeOk(i, date)
    if (badGap) Note("Месяцы плана задним числом не меняются: выберите дату до ${dayMonth(p.startMonth.first)} ${p.startMonth.first.y} или сегодня и позже", "warn")
    var byTerm0s by remember { mutableStateOf(byTerm0) }
    // Срок вместо платежа считается от долга на дату: для даты до начала плана (кредит с датой выдачи) только платёж.
    val byTerm = byTerm0s && date >= today
    var rate by remember(date) { mutableStateOf(rate0 ?: rateField(l.rateOn(date))) }
    var pay by remember(date) { mutableStateOf(pay0 ?: amountText(l.paymentOn(date))) }
    val left = remember(p, i, date) { p.paymentsLeftFrom(i, date) }
    var term by remember(date) { mutableStateOf(months0 ?: left?.toString().orEmpty()) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f)) { Lbl("Ставка"); Spacer(Modifier.height(6.dp)); TextIn(rate, { rate = it }, "0", number = true, suffix = "%") }
        if (!byTerm) Column(Modifier.weight(1f)) { Lbl("Платёж"); Spacer(Modifier.height(6.dp)); TextIn(pay, { pay = it }, "0", number = true, suffix = "₽") }
        else Column(Modifier.weight(1f)) { Lbl("Срок, мес."); Spacer(Modifier.height(6.dp)); TextIn(term, { term = it }, "0", number = true) }
    }
    if (date >= today) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Chip("Задать платёж", !byTerm, Modifier.weight(1f)) { byTerm0s = false }
        Chip("Задать срок", byTerm, Modifier.weight(1f)) { byTerm0s = true }
    }
    val newRate = parseBp(rate)
    val months = term.toIntOrNull()?.takeIf { it in 1..600 }
    // Срок задан: платёж считается так, чтобы кредит закрылся за этот срок, считая с платежа на дату или позже.
    val newPay: Kop? = remember(p, i, date, newRate, months, byTerm, pay) {
        if (!byTerm) parseRub(pay)?.takeIf { it > 0 } else if (newRate != null && months != null) p.paymentForTermFrom(i, date, newRate, months) else null
    }
    val changedLoan = remember(p, i, date, newRate, newPay) { if (newRate != null && newPay != null) l.changedFrom(date, newRate, newPay).settled(p.startMonth) else null }
    val pv = remember(changedLoan) { changedLoan?.let { p.termsPreview(i, it) } }
    val changed = changedLoan != null && (newRate != l.rateOn(date) || newPay != l.paymentOn(date))
    if (byTerm && newPay != null) Sub("Платёж ${money(newPay)} ₽ в месяц", size = 13, color = C.text)
    if (pv != null && changed) InfoBox {
        if (pv.after.end == null) T("Платёж меньше процентов: кредит не закроется.", 14, 700)
        else {
            if (pv.before.end != null) {
                val s = pv.saved
                T(if (s > 0) "Сбережёт ещё ${money(s)} ₽ процентов." else if (s < 0) "Переплата вырастет на ${money(-s)} ₽." else "Проценты те же.", 14, 700)
            }
            T(if (pv.before.end == pv.after.end) "Закроется так же: в ${endText(pv.after.end)}."
              else "Закроется в ${endText(pv.after.end)}" + (pv.before.end?.let { ", а не в ${endText(it)}" } ?: "") + ".", 14)
        }
    } else Sub("Измените ставку или платёж, и здесь появится, что поменяется.", size = 13)
    Sub("Ставка плавающая? Введите её по датам.", size = 13)
    Row { Btn2("Плавающая ставка", icon = "chart", onClick = onRates) }
    Spacer(Modifier.weight(1f))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Btn2("Отмена", height = 56, size = 16, onClick = onBack)
        Box(Modifier.weight(1f)) { Btn("Применить", changed && !badGap) { model.changeLoanFrom(i, date, newRate, newPay); onBack() } }
    }
}

@Composable
private fun ColumnScope.RefiBody(model: AppModel, i: Int, l: Loan, date: Date, onDate: (Date) -> Unit, calOpen: Boolean, onCal: () -> Unit,
                                 rate0: String?, months0: String?, fee0: String, ins0: String, insMonthly0: Boolean,
                                 onBack: () -> Unit, onAccepted: (Int) -> Unit) {
    val p = model.profile
    val today = model.today
    Sub("Новый кредит в другом банке гасит этот целиком. ${l.name} закроется, в Целях появится новый со своей ставкой и графиком.", size = 14)
    DateField(date, today, calOpen, onCal, "Дата", year = true, min = today) { onDate(it); onCal() }
    var rate by remember { mutableStateOf(rate0 ?: "") }
    var months by remember { mutableStateOf(months0 ?: "") }
    var fee by remember { mutableStateOf(fee0) }
    var ins by remember { mutableStateOf(ins0) }
    var monthly by remember { mutableStateOf(insMonthly0) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f)) { Lbl("Ставка"); Spacer(Modifier.height(6.dp)); TextIn(rate, { rate = it }, "0", number = true, suffix = "%") }
        Column(Modifier.weight(1f)) { Lbl("Срок, мес."); Spacer(Modifier.height(6.dp)); TextIn(months, { months = it }, "0", number = true) }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f)) { Lbl("Комиссия"); Spacer(Modifier.height(6.dp)); TextIn(fee, { fee = it }, "0", number = true, suffix = "₽") }
        Column(Modifier.weight(1f)) { Lbl("Страховка"); Spacer(Modifier.height(6.dp)); TextIn(ins, { ins = it }, "0", number = true, suffix = "₽") }
    }
    Seg(listOf("Страховка разово", "Каждый месяц"), if (monthly) 1 else 0) { monthly = it == 1 }
    val offer = remember(date, rate, months, fee, ins, monthly) {
        val r = parseBp(rate); val m = months.toIntOrNull()
        if (r != null && m != null && m in 1..600 && l.openOn(date)) RefiOffer(date, r, m, parseRub(fee) ?: 0, parseRub(ins) ?: 0, monthly) else null
    }
    val c = remember(p, i, offer) { offer?.let { compareRefinance(p, i, it) } }
    if (c == null) Sub("Введите ставку и срок из предложения банка, и здесь появится сравнение.", size = 13)
    else RefiCompareCard(c, date)
    Spacer(Modifier.weight(1f))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Btn2("Отмена", height = 56, size = 16, onClick = onBack)
        Box(Modifier.weight(1f)) { Btn("Рефинансировать", offer != null) { offer?.let { model.refinanceLoan(i, it); onAccepted(model.profile.loans.lastIndex) } } }
    }
}

/** Сравнение «как есть / после»: платёж, проценты до конца, закрытие; ниже долги, расходы перехода и выгода (макет 3.20). */
@Composable
fun RefiCompareCard(c: RefiCompare, date: Date) {
    Well(gap = 6) {
        Row { T("", 13, modifier = Modifier.weight(1.2f)); T("Сейчас", 12, 600, C.muted, Modifier.weight(1f), TextAlign.End); T("После", 12, 600, C.muted, Modifier.weight(1f), TextAlign.End) }
        listOf(
            Triple("Платёж", money(c.old.payment) + " ₽", money(c.new.payment) + " ₽"),
            Triple("Проценты до конца", money(c.oldInterest) + " ₽", money(c.new.interest) + " ₽"),
            Triple("Закроется", c.old.end?.let { monthShort(it) } ?: "позже", c.new.end?.let { monthShort(it) } ?: "позже"),
        ).forEach { (k, a, b) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                T(k, 14, modifier = Modifier.weight(1.2f)); T(a, 14, color = C.muted, modifier = Modifier.weight(1f), align = TextAlign.End); T(b, 14, 700, modifier = Modifier.weight(1f), align = TextAlign.End)
            }
        }
    }
    Well(gap = 6) {
        val rows = ArrayList<Pair<String, String>>()
        rows += "Старый долг на ${dayMonth(date)}" to money(c.debt.total)
        if (c.fees > 0) rows += (if (c.offer.insurance > 0 && !c.offer.insuranceMonthly) "Комиссия и страховка" else "Комиссия") to money(c.fees)
        rows += "Новый долг" to money(c.newDebt)
        if (c.insuranceMonthlyTotal > 0) rows += "Страховка ${money(c.offer.insurance)} в месяц, за срок" to money(c.insuranceMonthlyTotal)
        rows += "Проценты меньше на" to money(c.interestSaved)
        val b = c.benefit
        rows += "Выгода за вычетом комиссии" to (b?.let { money(it) } ?: "нет")
        Kv(rows, total = true, colors = mapOf(rows.lastIndex to if (b == null) C.muted else if (b > 0) C.green else C.red))
        if (c.old.end == null) Sub("Старый кредит по своим условиям не закрывается, сравнивать не с чем.", size = 12)
    }
}

/** Плавающая ставка: «ставка с даты». Прошлые записи только видны, будущие можно убрать, новая добавляется с сегодняшней даты и позже. */
@Composable
fun LoanRatesSheet(model: AppModel, i: Int, onBack: () -> Unit, date0: Date? = null, rate0: String? = null, recalc0: Boolean = false) {
    val p = model.profile
    val l = p.loans.getOrNull(i)
    if (l == null) { LaunchedEffect(Unit) { onBack() }; return }
    val today = model.today
    var date by remember { mutableStateOf(date0 ?: nextPayDate(l, today)) }
    var calOpen by remember { mutableStateOf(false) }
    var rate by remember { mutableStateOf(rate0 ?: "") }
    var recalc by remember { mutableStateOf(recalc0) }
    val newRate = parseBp(rate)
    val steps = l.terms.sortedBy { it.from }
    // Платёж, при котором кредит закроется в тот же месяц после смены ставки.
    val left = remember(p, i, date) { p.paymentsLeftFrom(i, date) }
    val keep: Kop? = remember(p, i, date, newRate, recalc, left) { if (recalc && newRate != null && left != null) p.paymentForTermFrom(i, date, newRate, left) else null }
    val after = remember(p, i, date, newRate, keep) { if (newRate != null) l.changedFrom(date, newRate, keep ?: l.paymentOn(date)) else null }
    val pv = remember(after) { after?.let { p.termsPreview(i, it) } }
    Sheet(onBack) {
        H1("Плавающая ставка")
        Sub("${l.name}. Банк меняет ставку: впишите новую с даты, прошлое не изменится.")
        Well(gap = 6) {
            T("Ставка с даты", 15, 700)
            var prevPay = l.payment
            Row(verticalAlignment = Alignment.CenterVertically) { T("С начала", 14, color = C.muted, modifier = Modifier.weight(1f)); T(rateTxt(l.rateBp), 14, 700) }
            steps.forEach { t ->
                val future = t.from > today
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f)) {
                        T("С ${dateYear(t.from)}", 14, color = if (future) C.text else C.muted)
                        if (t.payment != prevPay) Sub("платёж ${money(prevPay)} → ${money(t.payment)} ₽", size = 12)
                    }
                    if (future) Tag("будет", C.accent, C.selected)
                    T(rateTxt(t.rateBp), 14, 700)
                    if (future) IBtn("trash", 32, 16, C.red) { model.removeLoanChange(i, t.from) }
                }
                prevPay = t.payment
            }
            if (steps.isEmpty()) Sub("Ставка пока не менялась.", size = 12)
        }
        DateField(date, today, calOpen, { calOpen = !calOpen }, "Новая ставка с даты", year = true, min = today) { date = it; calOpen = false }
        Column { Lbl("Ставка"); Spacer(Modifier.height(6.dp)); TextIn(rate, { rate = it }, "0", number = true, suffix = "%") }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f)) {
                T("Пересчитать платёж", 15, 700)
                Sub("Срок останется прежним, платёж изменится. Если выключено, платёж прежний.", size = 12)
            }
            Toggle(recalc) { recalc = !recalc }
        }
        if (pv != null && newRate != null) InfoBox {
            if (recalc && keep != null) T("Платёж с ${dayMonth(date)}: ${money(keep)} ₽", 14, 700)
            if (pv.after.end == null) T("Платёж меньше процентов: кредит не закроется.", 14, 700)
            else {
                val s = pv.saved
                if (pv.before.end != null && s != 0L) T(if (s > 0) "Проценты меньше на ${money(s)} ₽." else "Проценты больше на ${money(-s)} ₽.", 14, 700)
                T("Закроется в ${endText(pv.after.end)}.", 14)
            }
        } else Sub("Введите ставку, и здесь появится, что поменяется.", size = 13)
        Spacer(Modifier.weight(1f))
        Btn("Добавить ставку", newRate != null) { model.changeLoanFrom(i, date, newRate, keep); onBack() }
    }
}
