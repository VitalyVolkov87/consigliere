package com.wolfpaw.consigliere.ui

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.wolfpaw.consigliere.core.*

/**
 * «Что будет, если» (экран 3.28 из предложений ChatGPT, пункт 5 плана): проверить покупку или досрочку до записи.
 * Расчёт тот же, что у настоящей записи, только на копии данных: ничего не сохраняется, пока не нажать «Записать».
 */
@Composable
fun WhatIfSheet(model: AppModel, onClose: () -> Unit, preset: String? = null, presetKind: Int = 0) {
    val p = model.profile
    val today = model.today
    var kind by remember { mutableStateOf(presetKind) }
    var text by remember { mutableStateOf(preset ?: "") }
    var date by remember { mutableStateOf(today) }
    var calOpen by remember { mutableStateOf(false) }
    val payable = model.now().accounts.filter { it.kind != Account.Kind.SAVINGS }
    var acc by remember { mutableStateOf(payable.firstOrNull()?.name ?: "") }
    var loan by remember { mutableStateOf(0) }
    val amount = parseRub(text.replace(" ", "")) ?: 0L
    Sheet(onClose, height = 800) {
        H1("Что будет, если")
        Sub("Проверка без записи: план посчитается так, будто это уже сделано.")
        Seg(listOf("Купить", "Погасить досрочно"), kind) { kind = it }
        AmountInput(text, { text = it }, focus = false)
        if (kind == 0) AccChips("Чем платить", payable, acc) { acc = it }
        else if (p.loans.isNotEmpty()) Column {
            Lbl("Какой кредит"); Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { p.loans.take(3).forEachIndexed { i, l -> Chip(l.name, loan == i, Modifier.weight(1f), pad = 8) { loan = i } } }
        }
        DateField(date, today, calOpen, { calOpen = !calOpen }) { date = it; calOpen = false }
        if (amount <= 0) { Sub("Введите сумму, и здесь появится, что изменится."); return@Sheet }
        if (kind == 1 && p.loans.isEmpty()) { Note("Кредитов нет.", "info"); return@Sheet }

        val before = model.engine
        val after = remember(p, kind, amount, date, acc, loan) {
            Engine(if (kind == 0) p.copy(ops = p.ops + Op("whatif", date, -amount, acc, "Без категории", "Проверка"))
                   else p.copy(prepayOnce = p.prepayOnce + OncePrepay("whatif", date, loan, amount, p.accounts.firstOrNull { it.kind == Account.Kind.OWN }?.name)))
        }
        val nb = before.now(today, date.ym); val na = after.now(today, date.ym)
        val rows = ArrayList<Triple<String, String, Boolean>>()
        fun row(k: String, a: Kop, b: Kop, betterUp: Boolean = true) { if (a != b) rows += Triple(k, "${money(a)} → ${money(b)}", (b > a) == betterUp) }
        if (kind == 0) {
            row("На жизнь до конца ${GEN[date.m - 1]}", nb.monthLeft, na.monthLeft)
            val pi = na.parts.indexOfFirst { it.contains(date) }
            if (pi >= 0) row("В части ${partLong(na.parts[pi])}", nb.partLeft(pi), na.partLeft(pi))
            row("Свои деньги сейчас", nb.ownMoney, na.ownMoney)
            if (payable.firstOrNull { it.name == acc }?.kind == Account.Kind.CARD) row("Долг по кредитке", nb.cardDebt, na.cardDebt, betterUp = false)
        } else {
            row("На жизнь в ${PREP[date.m - 1]}", nb.monthLife, na.monthLife)
            val b0 = before.loanMonths.firstOrNull { it.balances.getOrNull(loan) == 0L }?.ym
            val a0 = after.loanMonths.firstOrNull { it.balances.getOrNull(loan) == 0L }?.ym
            if (a0 != b0) rows += Triple("«${p.loans[loan].name}» закроется", "${b0?.let { monthShort(it) } ?: "позже"} → ${a0?.let { monthShort(it) } ?: "позже"}", true)
            val saved = before.loanMonths.sumOf { it.interest } - after.loanMonths.sumOf { it.interest }
            if (saved != 0L) rows += Triple("Проценты за ${before.loanMonths.size} мес.", "меньше на ${money(saved)}", saved > 0)
        }
        Lbl("ЧТО ИЗМЕНИТСЯ")
        CardBox(bg = C.bg, gap = 8) {
            if (rows.isEmpty()) Sub("Почти ничего: сумма укладывается в план.")
            rows.forEach { (k, v, good) ->
                Row(verticalAlignment = Alignment.CenterVertically) { T(k, 14, color = C.soft, modifier = Modifier.weight(1f)); T(v, 14, 700, if (good) C.green else C.text) }
            }
        }
        // Куда разойдётся перерасход: те же правила, что после настоящей покупки.
        if (kind == 0 && !na.isPast && !na.isFuture && na.partLeft(na.partIndex) < 0) {
            val shifts = after.preview(na)
            if (shifts.isNotEmpty()) {
                Lbl("ПЕРЕРАСХОД РАЗОЙДЁТСЯ ТАК")
                CardBox(bg = C.redBg, gap = 6) {
                    shifts.forEach { s ->
                        val label = if (s.label == "part") partLong(na.parts.first { it.start == s.start }) else MONTHS[s.start.m - 1]
                        Row { T(label, 14, color = C.redText, modifier = Modifier.weight(1f)); T(money(s.delta, true), 14, 700) }
                    }
                }
            }
        }
        // Радар после: появится ли нехватка денег по дням.
        val rb = remember(p) { Radar.risks(before, today, p.reconciledAt, p.backupAt).filter { it.kind == "short" || it.kind == "move" || it.kind == "minus" } }
        val ra = remember(after) { Radar.risks(after, today, p.reconciledAt, p.backupAt).filter { it.kind == "short" || it.kind == "move" || it.kind == "minus" } }
        val fresh = ra.filter { r -> rb.none { it.kind == r.kind } }
        if (fresh.isNotEmpty()) fresh.forEach { Note("${it.title}${it.date?.let { d -> ", ${dayMonth(d)}" } ?: ""}: ${it.action.replaceFirstChar { c -> c.lowercase() }}.", "warn") }
        else Note("Денег на счетах хватит каждый день.", "ok")
        Spacer(Modifier.weight(1f))
        Btn(if (kind == 0) "Записать покупку" else "Запланировать досрочку") {
            if (kind == 0) model.addSpend(amount, acc, "Без категории", "Покупка", date) else model.addPrepayOnce(loan, amount, date, p.accounts.firstOrNull { it.kind == Account.Kind.OWN }?.name ?: "")
            onClose()
        }
    }
}
