package com.wolfpaw.consigliere.ui

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.wolfpaw.consigliere.core.*

// Задача №33: форма кредита с тремя способами ввода и счётом списания (мастер, шаг «Кредиты и кредитные карты»).

/** Черновик кредита в форме. Поля — тексты, как их видит человек. */
class LoanDraft(mode: LoanMode = LoanMode.BALANCE) {
    var mode by mutableStateOf(mode)
    var name by mutableStateOf("")
    var bal by mutableStateOf("")
    var rate by mutableStateOf("")
    var pay by mutableStateOf("")
    /** Платёж введён вручную: иначе он считается аннуитетом по сумме, ставке и сроку. */
    var payTouched by mutableStateOf(false)
    var day by mutableStateOf("25")
    var card by mutableStateOf(false)
    var limit by mutableStateOf("")
    var account by mutableStateOf<String?>(null)
    var amount by mutableStateOf("")
    var term by mutableStateOf("")
    var issued by mutableStateOf<Date?>(null)
    var received by mutableStateOf<Date?>(null)
    var purpose by mutableStateOf(LoanEntry.BUY)
    var category by mutableStateOf("")

    companion object {
        fun from(l: Loan, isCard: Boolean, limit: Kop?) = LoanDraft(if (isCard) LoanMode.BALANCE else l.mode).apply {
            name = l.name; rate = bpText(l.rateBp); day = "${l.day}"; card = isCard; this.limit = limit?.let { amountText(it) } ?: ""; account = l.account
            bal = amountText(l.balance); pay = amountText(l.payment)
            when (l.mode) {
                LoanMode.ISSUED -> { amount = amountText(l.amount); term = "${l.termMonths}"; issued = l.issuedOn; payTouched = true }
                LoanMode.PLANNED -> { amount = amountText(l.amount); term = "${l.termMonths}"; received = l.startsOn; purpose = l.purpose.ifEmpty { LoanEntry.BUY }; category = l.purposeCategory; payTouched = true }
                LoanMode.BALANCE -> {}
            }
        }
    }
}

/** Способ ввода: у нового способа сразу видна дата (человек её поправит). */
internal fun LoanDraft.pick(m: LoanMode, today: Date) {
    mode = m
    if (m == LoanMode.ISSUED && issued == null) issued = Date(today.y - 1, today.m, minOf(today.d, Date.daysIn(today.y - 1, today.m)))
    if (m == LoanMode.PLANNED && received == null) received = today.plusDays(30)
}

private fun kop(s: String): Kop? = parseRub(s.replace(" ", ""))
private fun bps(s: String): Int? = parseRub(s)?.takeIf { it in 0..100_000 }?.toInt()

/** Платёж, который покажет форма: свой, если введён, иначе аннуитет; null — данных не хватает. */
internal fun LoanDraft.autoPayment(): Kop? {
    val a = kop(amount)?.takeIf { it > 0 } ?: return null
    val r = bps(rate) ?: return null
    val n = term.toIntOrNull()?.takeIf { it in 1..600 } ?: return null
    val on = (if (mode == LoanMode.ISSUED) issued else received) ?: return null
    return annuityFor(a, r, n, on, day.toIntOrNull()?.coerceIn(1, 31) ?: 25)
}

/**
 * Кредит из черновика; null — данных не хватает. [old] — правимый кредит: история условий, закрытие и всё, чего форма не показывает, остаётся.
 * Кредит с датой выдачи сразу получает остаток на начало плана [planStart] по графику.
 */
internal fun LoanDraft.toLoan(old: Loan?, planStart: YearMonth, today: Date, fallbackName: String, auto: Kop? = autoPayment()): Loan? {
    val nm = name.ifBlank { fallbackName }
    val d = day.toIntOrNull()?.coerceIn(1, 31) ?: 25
    val keep = old?.let { o -> o.copy(issuedOn = null, amount = 0, termMonths = 0, purpose = "", purposeCategory = "", startsOn = o.startsOn.takeIf { o.mode == LoanMode.BALANCE }) }
    return when (mode) {
        LoanMode.BALANCE -> {
            val b = kop(bal)?.takeIf { it > 0 } ?: return null
            (keep ?: Loan(nm, b, 0, 0, d)).copy(name = nm, balance = b, rateBp = (parseRub(rate) ?: 0L).toInt(), payment = kop(pay) ?: 0, day = d, account = account)
        }
        LoanMode.ISSUED -> {
            val a = kop(amount)?.takeIf { it > 0 } ?: return null
            val on = issued?.takeIf { it <= today } ?: return null
            val r = bps(rate) ?: return null
            val n = term.toIntOrNull()?.takeIf { it in 1..600 } ?: return null
            val p = (if (payTouched) kop(pay) else auto)?.takeIf { it > 0 } ?: return null
            val fresh = Loan(nm, a, r, p, d, account = account, issuedOn = on, amount = a, termMonths = n)
            val l = (old?.let { o -> fresh.copy(terms = o.terms, closedOn = o.closedOn, closedByUser = o.closedByUser) } ?: fresh).settled(planStart)
            l.takeIf { it.balance > 0 }
        }
        LoanMode.PLANNED -> {
            val a = kop(amount)?.takeIf { it > 0 } ?: return null
            val on = received?.takeIf { it > today || (old?.startsOn == it) } ?: return null
            val r = bps(rate) ?: return null
            val n = term.toIntOrNull()?.takeIf { it in 1..600 } ?: return null
            val p = (if (payTouched) kop(pay) else auto)?.takeIf { it > 0 } ?: return null
            val fresh = plannedLoan(nm, a, on, r, n, d, purpose, category, p, account)
            old?.let { o -> fresh.copy(terms = o.terms, closedOn = o.closedOn, closedByUser = o.closedByUser) } ?: fresh
        }
    }
}

/**
 * Форма кредита: тип (кредит или кредитная карта), способ ввода и поля. [editing] — номер правимого кредита в [OnbState.loans], -1 — новый.
 * [onDone] вызывается после «Сохранить» и «Удалить».
 */
@Composable
internal fun LoanForm(st: OnbState, d: LoanDraft, editing: Int, onDone: () -> Unit, calOpen0: Boolean = false) {
    var cal by remember { mutableStateOf(calOpen0) }
    var allCats by remember { mutableStateOf(false) }
    val own = st.accounts.filter { it.kind == Account.Kind.OWN }
    val old = if (editing >= 0) st.loans.getOrNull(editing) else null
    val planned = d.mode == LoanMode.PLANNED
    val card = d.card
    if (allCats) { CatPicker(d.category, { d.category = it; allCats = false }) { allCats = false }; return }
    Well(gap = 8) {
        Seg(listOf("Кредит", "Кредитная карта"), if (card) 1 else 0) { d.card = it == 1; if (it == 1) d.mode = LoanMode.BALANCE }
        if (!card) {
            Option("Действующий: остаток сейчас", "", d.mode == LoanMode.BALANCE) { d.pick(LoanMode.BALANCE, st.today); cal = false }
            Option("Действующий: с даты выдачи", "", d.mode == LoanMode.ISSUED) { d.pick(LoanMode.ISSUED, st.today); cal = false }
            Option("Планирую новый", "", planned) { d.pick(LoanMode.PLANNED, st.today); cal = false }
        }
        TextIn(d.name, { d.name = it }, if (card) "Например, Кредитка" else "Например, Потребкредит")
        val auto = remember(d.mode, d.amount, d.rate, d.term, d.issued, d.received, d.day) { if (d.mode == LoanMode.BALANCE) null else d.autoPayment() }
        when (d.mode) {
            LoanMode.BALANCE -> {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Box(Modifier.weight(1f)) { TextIn(d.bal, { d.bal = it }, if (card) "Долг" else "Остаток долга", true, suffix = "₽") }; Box(Modifier.width(110.dp)) { TextIn(d.rate, { d.rate = it }, "Ставка", true, suffix = "%") } }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Box(Modifier.weight(1f)) { TextIn(d.pay, { d.pay = it }, if (card) "Мин. платёж" else "Платёж", true, suffix = "₽") }; Box(Modifier.width(110.dp)) { TextIn(d.day, { d.day = it }, "Число", true, suffix = "-го") } }
                if (card) TextIn(d.limit, { d.limit = it }, "Лимит", true, suffix = "₽")
            }
            else -> {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f)) { Lbl("Сумма кредита"); Spacer(Modifier.height(6.dp)); TextIn(d.amount, { d.amount = it }, "0", true, suffix = "₽") }
                    Column(Modifier.width(110.dp)) { Lbl("Ставка"); Spacer(Modifier.height(6.dp)); TextIn(d.rate, { d.rate = it }, "0", true, suffix = "%") }
                }
                val label = if (planned) "Дата получения" else "Дата выдачи"
                val date = if (planned) d.received else d.issued
                DateField(date ?: st.today, st.today, cal, { cal = !cal }, label, year = true, min = if (planned) st.today.plusDays(1) else null) {
                    if (planned) d.received = it else d.issued = it; cal = false
                }
                if (!planned && date != null && date > st.today) Note("Дата выдачи не может быть в будущем: новый кредит вводится как «Планирую новый»", "warn")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f)) { Lbl("Срок, месяцев"); Spacer(Modifier.height(6.dp)); TextIn(d.term, { d.term = it }, "0", true) }
                    Column(Modifier.width(110.dp)) { Lbl("День платежа"); Spacer(Modifier.height(6.dp)); TextIn(d.day, { d.day = it }, "25", true, suffix = "-го") }
                }
                Column { Lbl("Платёж в месяц"); Spacer(Modifier.height(6.dp)); TextIn(if (d.payTouched) d.pay else auto?.let { amountText(it) } ?: "", { d.pay = it; d.payTouched = true }, "0", true, suffix = "₽") }
                Sub(if (d.payTouched) "Платёж ваш, не по аннуитету" else "Аннуитет посчитан сам, платёж можно поправить", size = 12)
            }
        }
        if (!card && own.isNotEmpty()) {
            AccChips("Счёт списания · можно не выбирать", own, d.account) { d.account = if (d.account == it) null else it }
            if (planned) Sub("Деньги придут на этот счёт; без выбора на основной", size = 12)
        }
        if (planned) {
            Lbl("На что деньги")
            Seg(listOf("На покупку", "Деньги на руки"), if (d.purpose == LoanEntry.BUY) 0 else 1) { d.purpose = if (it == 0) LoanEntry.BUY else LoanEntry.CASH }
            if (d.purpose == LoanEntry.BUY) {
                CatGrid(d.category, { d.category = it }) { allCats = true }
                Sub("Покупка в тот же день: деньги на жизнь не меняются", size = 12)
            } else Sub("Деньги придут как доход: на жизнь станет больше", size = 12)
        }
        val saved = remember(d.mode, d.name, d.bal, d.rate, d.pay, d.payTouched, d.day, d.amount, d.term, d.issued, d.received, d.purpose, d.category, d.account, card, auto) {
            if (card) null else d.toLoan(old, st.planStart, st.today, "Кредит ${st.loans.size + 1}", auto)
        }
        if (d.mode == LoanMode.ISSUED && saved != null) {
            val n = saved.history(st.planStart).count { it.pays.firstOrNull()?.let { p -> p > 0 } == true }
            Sub("Остаток на начало плана по графику: ${money(saved.balance)} ₽ · платежей до плана: $n", size = 13, color = C.text)
        }
        if (d.mode == LoanMode.ISSUED && saved == null && d.issued?.let { it <= st.today } == true && kop(d.amount) != null && auto != null)
            Note("Проверьте данные: кредит не должен быть погашен к началу плана", "warn")
        if (planned && saved != null) saved.firstPayMonth()?.let { Sub("Первый платёж: ${saved.day.coerceAtMost(it.days)} ${GEN[it.m - 1]} ${it.y}", size = 13, color = C.text) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (editing >= 0) Btn2("Удалить", red = true, height = 42, size = 14) { st.cards.remove(st.loans[editing].name); st.loans.removeAt(editing); onDone() }
            Btn2("Сохранить", height = 42, size = 14) {
                if (card) {
                    val b = kop(d.bal) ?: 0
                    if (b > 0) {
                        val l = Loan(d.name.ifBlank { "Кредитка" }, b, (parseRub(d.rate) ?: 0L).toInt(), kop(d.pay) ?: 0, d.day.toIntOrNull()?.coerceIn(1, 31) ?: 25)
                        if (editing >= 0) { st.cards.remove(st.loans[editing].name); st.loans[editing] = l } else st.loans += l
                        st.cards[l.name] = kop(d.limit) ?: 0
                    }
                } else if (saved != null) {
                    if (editing >= 0) { st.cards.remove(st.loans[editing].name); st.loans[editing] = saved } else st.loans += saved
                }
                onDone()
            }
        }
    }
}
