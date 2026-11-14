package com.wolfpaw.consigliere.ui

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.wolfpaw.consigliere.core.*

/** Процент в базисных пунктах из ввода: «12,5» → 1250; пусто или мусор → 0. */
internal fun pctBpOf(s: String): Int = (parseRub(s.replace(" ", "")) ?: 0L).toInt()

/**
 * Черновик одной премии (задача №34). Срок [every]: 0 — каждый месяц, 1 — раз в квартал ([quarter] — номер месяца в квартале, по умолчанию
 * последний), 2 — раз в год ([yearMonth]), 3 — один раз ([payDate]), 4 — другие месяцы из старых данных ([rawMonths], не меняются).
 * Размер: процент ([byPct], [pct], база [onWorked]) или сумма [sum] до НДФЛ; разовая премия — только суммой.
 */
class BonusDraft(name: String = "") {
    var name by mutableStateOf(name)
    var byPct by mutableStateOf(true)
    var pct by mutableStateOf("")
    var sum by mutableStateOf("")
    var onWorked by mutableStateOf(true)
    var coef by mutableStateOf(true)
    var guaranteed by mutableStateOf(true)
    var every by mutableStateOf(0)
    var quarter by mutableStateOf(3)
    var yearMonth by mutableStateOf(12)
    var payDate by mutableStateOf<Date?>(null)
    var rawMonths: List<Int> = emptyList()

    fun defaultName() = when (every) { 0 -> "Ежемесячная"; 1 -> "Квартальная"; 2 -> "Годовая"; 3 -> "Разовая"; else -> "Премия" }
    /** Название для списка и записи: введённое или по сроку. */
    fun title() = name.trim().ifEmpty { defaultName() }
    /** Разовая премия суммой; остальные — как выбрано. */
    fun pctMode() = byPct && every != 3

    fun copy() = BonusDraft(name).also { c ->
        c.byPct = byPct; c.pct = pct; c.sum = sum; c.onWorked = onWorked; c.coef = coef; c.guaranteed = guaranteed
        c.every = every; c.quarter = quarter; c.yearMonth = yearMonth; c.payDate = payDate; c.rawMonths = rawMonths
    }

    /** Премия для условий работы; null — размер или дата не заполнены. */
    fun bonus(): Bonus? {
        val months = when (every) { 1 -> quarterMonths(quarter); 2 -> listOf(yearMonth); 4 -> rawMonths; else -> emptyList() }
        val bp = if (pctMode()) pctBpOf(pct) else 0
        val fixed = if (pctMode()) 0L else parseRub(sum.replace(" ", "")) ?: 0L
        if (bp <= 0 && fixed <= 0) return null
        if (every == 3 && payDate == null) return null
        return Bonus(title(), bp, guaranteed, coef, months, onWorked, fixed, if (every == 3) payDate else null)
    }

    companion object {
        fun from(b: Bonus) = BonusDraft(b.name).apply {
            byPct = b.fixed <= 0L; pct = if (b.bp > 0) bpText(b.bp) else ""; sum = if (b.fixed > 0) amountText(b.fixed) else ""
            onWorked = b.onWorked; coef = b.withCoefficients; guaranteed = b.guaranteed
            payDate = b.payDate; rawMonths = b.months
            when {
                b.payDate != null -> every = 3
                b.months.isEmpty() -> every = 0
                quarterOf(b.months) != null -> { every = 1; quarter = quarterOf(b.months) ?: 3 }
                b.months.size == 1 -> { every = 2; yearMonth = b.months.first() }
                else -> every = 4
            }
        }
    }
}

/** Шаг мастера «Премии»: список премий работы и форма одной премии. */
@Composable
fun StepBonus(j: JobDraft, i: Int, n: Int, today: Date) {
    StepHead("Шаг 4 из 10 · ${if (n > 1) "Работа ${i + 1} из $n" else "Основная работа"}", "Премии", "Если премий нет, просто нажмите «Дальше».")
    val e = j.editing
    if (e == null) {
        j.bonuses.forEachIndexed { k, d ->
            val b = d.bonus()
            CardBox(onClick = { j.editAt = k; j.editing = d.copy() }, gap = 4) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    T(d.title(), 16, 700, modifier = Modifier.weight(1f))
                    if (b != null) T(b.sizeText(), 16, 700)
                }
                if (b != null) {
                    Sub(bonusWhen(b))
                    if (b.fixed <= 0) Sub(bonusBase(b))
                } else Sub("Не заполнена: размер или дата выплаты")
                if (!d.guaranteed) Tag("Не гарантирована", C.amber, C.warnBg)
            }
        }
        Row { Btn2("Добавить премию", "plus") { j.editAt = -1; j.editing = BonusDraft().also { it.pct = "" } } }
        if (j.bonuses.any { !it.guaranteed }) Sub("Не гарантированные премии план не считает, пока они не пришли.", size = 13)
    } else {
        BonusForm(j, e, today)
    }
}

/** Форма одной премии: название, размер, срок, «Не гарантирована». Правит копию [d]; «Сохранить» кладёт её в список работы. */
@Composable
internal fun BonusForm(j: JobDraft, d: BonusDraft, today: Date) {
    var open by remember { mutableStateOf(false) }
    val others = j.bonuses.filterIndexed { k, _ -> k != j.editAt }.map { it.title() }
    val dup = d.title() in others
    val ready = d.bonus() != null && !dup
    val hasCoef = j.districtBp() > 0 || j.bp(j.north) > 0

    H1(if (j.editAt >= 0) "Премия" else "Новая премия")
    Column {
        Lbl("Название"); Spacer(Modifier.height(6.dp))
        TextIn(d.name, { d.name = it }, d.defaultName())
        if (dup) { Spacer(Modifier.height(6.dp)); Sub("Такое название уже есть, выберите другое.", color = C.red) }
    }

    Lbl("Когда выплачивается")
    listOf(listOf(0 to "Каждый месяц", 1 to "Раз в квартал"), listOf(2 to "Раз в год", 3 to "Один раз")).forEach { row ->
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            row.forEach { (v, t) ->
                Chip(t, d.every == v, Modifier.weight(1f)) {
                    d.every = v
                    if (v == 3) { if (d.payDate == null) d.payDate = today; d.byPct = false }
                }
            }
        }
    }
    when (d.every) {
        0 -> Sub("Выплачивается с зарплатой за месяц начисления.")
        1 -> {
            Lbl("В каком месяце квартала")
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(1 to "1-й месяц", 2 to "2-й месяц", 3 to "3-й месяц").forEach { (q, t) -> Chip(t, d.quarter == q, Modifier.weight(1f)) { d.quarter = q } }
            }
            Sub("В ${quarterMonths(d.quarter).joinToString(", ") { PREP[it - 1] }}. Выплачивается с зарплатой за месяц начисления.")
        }
        2 -> {
            Lbl("В каком месяце")
            MONTHS.chunked(3).forEachIndexed { r, row ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.forEachIndexed { c, t -> val m = r * 3 + c + 1; Chip(t, d.yearMonth == m, Modifier.weight(1f)) { d.yearMonth = m } }
                }
            }
            Sub("Выплачивается с зарплатой за месяц начисления.")
        }
        3 -> {
            DateField(d.payDate ?: today, today, open, { open = !open }, "Дата выплаты", year = true) { d.payDate = it; open = false }
            Sub("Придёт в эту дату, отдельно от зарплаты.")
        }
        else -> Sub("Месяцы из прежних данных: ${monthList(d.rawMonths)}. Чтобы изменить, выберите срок выше.")
    }

    Lbl("Размер")
    if (d.every == 3) {
        AmountInput(d.sum, { d.sum = it }, label = "Сумма до налога", focus = false)
    } else {
        Seg(listOf("Процент", "Сумма"), if (d.byPct) 0 else 1) { d.byPct = it == 0 }
        if (d.byPct) {
            Box(Modifier.width(140.dp)) { TextIn(d.pct, { d.pct = it }, "0", number = true, suffix = "%") }
            Lbl("Процент от чего")
            Option("От оклада за отработанные дни", "отпуск и больничный уменьшают её", d.onWorked, right = { if (d.onWorked) Ic("check", C.accent, 18) }) { d.onWorked = true }
            Option("От полного оклада", "отпуск и больничный её не уменьшают", !d.onWorked, right = { if (!d.onWorked) Ic("check", C.accent, 18) }) { d.onWorked = false }
        } else AmountInput(d.sum, { d.sum = it }, label = "Сумма до налога", focus = false)
    }

    if (hasCoef) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(Modifier.weight(1f)) { T("Начислять районный и северный", 15, 700); Sub("Надбавки считаются и на премию.") }
        Toggle(d.coef) { d.coef = !d.coef }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(Modifier.weight(1f)) {
            T("Не гарантирована", 15, 700)
            Sub("В план не входит, пока не придёт. Пришедшую добавит сверка.")
        }
        Toggle(!d.guaranteed) { d.guaranteed = !d.guaranteed }
    }

    Btn("Сохранить премию", ready) {
        val k = j.editAt
        if (k >= 0 && k < j.bonuses.size) j.bonuses[k] = d else j.bonuses.add(d)
        j.editing = null; j.editAt = -1
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Btn2("Отмена") { j.editing = null; j.editAt = -1 }
        if (j.editAt >= 0) Btn2("Удалить", red = true) { j.bonuses.removeAt(j.editAt); j.editing = null; j.editAt = -1 }
    }
}
