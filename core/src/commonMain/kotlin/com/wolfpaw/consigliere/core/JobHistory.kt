package com.wolfpaw.consigliere.core

/**
 * История условий работы (задача №2): каждая запись [JobTerms] действует с даты [JobTerms.from] до следующей записи.
 * Прошлое не меняется: изменение «с даты» добавляет новую запись, а записи до неё остаются как были.
 */

/**
 * Новая запись условий с даты [from]. За основу берутся условия, действовавшие на эту дату, к ним применяется [edit].
 * Если запись с такой датой уже есть, она заменяется. Записи после [from] не трогаются: каждая хранит свои значения.
 * [today] — день ввода: если [from] раньше него, запись вводится задним числом ([JobTerms.enteredOn]) и уже прошедшие выплаты
 * не меняются. Замена записи на ту же дату оставляет её дату ввода: это исправление, а не новое условие.
 */
fun Job.changedFrom(from: Date, today: Date? = null, edit: (JobTerms) -> JobTerms): Job {
    val same = terms.firstOrNull { it.from == from }
    val entered = if (same != null) same.enteredOn else today?.takeIf { from < it }
    val next = edit(termsAt(from)).copy(from = from, enteredOn = entered)
    return copy(terms = (terms.filter { it.from != from } + next).sortedBy { it.from })
}

/**
 * Индексация: оклад × (1 + [bp] / 10 000) с даты [from], округление до копейки. Остальные условия прежние.
 * Индексация считается повышением для всех сотрудников ([JobTerms.raiseForAll]).
 */
fun Job.indexedFrom(from: Date, bp: Int, today: Date? = null): Job =
    changedFrom(from, today) { it.copy(salary = divRound(it.salary * (10_000L + bp), 10_000L), raiseForAll = true) }

/**
 * Коэффициент повышения для среднего заработка (ПП № 922, п. 16). [amount] — начислено по записи с номером [index]
 * в [history] (по возрастанию дат). Каждое повышение «для всех» после этой записи, действующее не позже [until]
 * (начала отпуска), умножает начисленное на новый оклад / прежний; повышения идут по порядку, каждое округляется до копейки.
 * Понижение оклада и повышение без признака «для всех» коэффициента не дают.
 */
fun raisedForAverage(history: List<JobTerms>, index: Int, amount: Kop, until: Date): Kop {
    if (index < 0) return amount
    var x = amount
    for (i in index + 1 until history.size) {
        val r = history[i]
        val was = history[i - 1].salary
        if (r.raiseForAll && r.from <= until && r.salary > was && was > 0) x = divRound(x * r.salary, was)
    }
    return x
}

/** Записи после даты [from]: изменение «с даты» их не затрагивает, их значения остаются своими. */
fun Job.laterThan(from: Date): List<JobTerms> = terms.filter { it.from > from }

/** Одна строка истории: что изменилось. [old] — null, если параметра раньше не было. */
data class TermChange(val title: String, val old: String?, val new: String)

/** «5%», «5,5%», «16%». */
fun fmtBp(bp: Int): String {
    val frac = (bp % 100).toString().padStart(2, '0').trimEnd('0')
    return "${bp / 100}" + (if (frac.isEmpty()) "" else ",$frac") + "%"
}

/** Размер премии для подписей: «20%» или «50 000 ₽». */
fun Bonus.sizeText(): String = if (fixed > 0) fmtExact(fixed) + "\u00A0₽" else fmtBp(bp)

/** Районный коэффициент как множитель: 2000 bp → «1,2», 1500 bp → «1,15», 0 → «нет». */
fun fmtCoef(bp: Int): String {
    if (bp <= 0) return "нет"
    val frac = (bp % 10_000).toString().padStart(4, '0').trimEnd('0')
    return "${1 + bp / 10_000}" + (if (frac.isEmpty()) "" else ",$frac")
}

/** Сумма в рублях с копейками, если они есть: «50 000», «50 646,66». */
fun fmtExact(k: Kop): String {
    val rub = fmtRub(k - k % 100)
    val kop = k % 100
    return if (kop == 0L) rub else rub + "," + kop.toString().padStart(2, '0')
}

private fun advanceText(t: JobTerms) = when {
    t.advanceFixed > 0 -> "${fmtExact(t.advanceFixed)} ₽"
    t.advancePctBp > 0 -> "${fmtBp(t.advancePctBp)} оклада"
    else -> "оплата 1–15 числа"
}

/** Чем запись [t] отличается от предыдущей [prev]: оклад, надбавки, премии, аванс и дни выплат. */
fun termsDiff(prev: JobTerms, t: JobTerms): List<TermChange> = buildList {
    if (t.salary != prev.salary) add(TermChange("Оклад", fmtExact(prev.salary), fmtExact(t.salary)))
    if (t.districtBp != prev.districtBp) add(TermChange("Районный коэффициент", fmtCoef(prev.districtBp), fmtCoef(t.districtBp)))
    if (t.northBp != prev.northBp) add(TermChange("Северная надбавка", fmtBp(prev.northBp), fmtBp(t.northBp)))
    for (b in t.bonuses) {
        val was = prev.bonuses.firstOrNull { it.name == b.name }
        if (was == null) add(TermChange("Премия «${b.name}»", null, b.sizeText()))
        else if (was.bp != b.bp || was.fixed != b.fixed) add(TermChange("Премия «${b.name}»", was.sizeText(), b.sizeText()))
    }
    for (b in prev.bonuses) if (t.bonuses.none { it.name == b.name }) add(TermChange("Премия «${b.name}»", b.sizeText(), "нет"))
    if (t.advanceDay != prev.advanceDay) add(TermChange("День аванса", "${prev.advanceDay}-го", "${t.advanceDay}-го"))
    if (t.salaryDay != prev.salaryDay) add(TermChange("День зарплаты", "${prev.salaryDay}-го", "${t.salaryDay}-го"))
    if (t.advancePctBp != prev.advancePctBp || t.advanceFixed != prev.advanceFixed) add(TermChange("Аванс", advanceText(prev), advanceText(t)))
    if (t.shiftPayday != prev.shiftPayday) add(TermChange("Выплата в выходной раньше", if (prev.shiftPayday) "да" else "нет", if (t.shiftPayday) "да" else "нет"))
}

/** Коротко об условиях: «оклад 50 000 · премия 20% · районный 1,2 · северная 16%». */
fun termsSummary(t: JobTerms): String = buildList {
    add("оклад ${fmtExact(t.salary)}")
    t.bonuses.forEach { add("премия ${it.sizeText()}") }
    if (t.districtBp > 0) add("районный ${fmtCoef(t.districtBp)}")
    if (t.northBp > 0) add("северная ${fmtBp(t.northBp)}")
}.joinToString(" · ")
