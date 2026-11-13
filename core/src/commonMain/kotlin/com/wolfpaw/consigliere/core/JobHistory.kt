package com.wolfpaw.consigliere.core

/**
 * История условий работы (задача №2): каждая запись [JobTerms] действует с даты [JobTerms.from] до следующей записи.
 * Прошлое не меняется: изменение «с даты» добавляет новую запись, а записи до неё остаются как были.
 */

/**
 * Новая запись условий с даты [from]. За основу берутся условия, действовавшие на эту дату, к ним применяется [edit].
 * Если запись с такой датой уже есть, она заменяется. Записи после [from] не трогаются: каждая хранит свои значения.
 */
fun Job.changedFrom(from: Date, edit: (JobTerms) -> JobTerms): Job {
    val next = edit(termsAt(from)).copy(from = from)
    return copy(terms = (terms.filter { it.from != from } + next).sortedBy { it.from })
}

/** Индексация: оклад × (1 + [bp] / 10 000) с даты [from], округление до копейки. Остальные условия прежние. */
fun Job.indexedFrom(from: Date, bp: Int): Job =
    changedFrom(from) { it.copy(salary = divRound(it.salary * (10_000L + bp), 10_000L)) }

/** Записи после даты [from]: изменение «с даты» их не затрагивает, их значения остаются своими. */
fun Job.laterThan(from: Date): List<JobTerms> = terms.filter { it.from > from }

/** Одна строка истории: что изменилось. [old] — null, если параметра раньше не было. */
data class TermChange(val title: String, val old: String?, val new: String)

/** «5%», «5,5%», «16%». */
fun fmtBp(bp: Int): String {
    val frac = (bp % 100).toString().padStart(2, '0').trimEnd('0')
    return "${bp / 100}" + (if (frac.isEmpty()) "" else ",$frac") + "%"
}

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
        if (was == null) add(TermChange("Премия «${b.name}»", null, fmtBp(b.bp)))
        else if (was.bp != b.bp) add(TermChange("Премия «${b.name}»", fmtBp(was.bp), fmtBp(b.bp)))
    }
    for (b in prev.bonuses) if (t.bonuses.none { it.name == b.name }) add(TermChange("Премия «${b.name}»", fmtBp(b.bp), "нет"))
    if (t.advanceDay != prev.advanceDay) add(TermChange("День аванса", "${prev.advanceDay}-го", "${t.advanceDay}-го"))
    if (t.salaryDay != prev.salaryDay) add(TermChange("День зарплаты", "${prev.salaryDay}-го", "${t.salaryDay}-го"))
    if (t.advancePctBp != prev.advancePctBp || t.advanceFixed != prev.advanceFixed) add(TermChange("Аванс", advanceText(prev), advanceText(t)))
    if (t.shiftPayday != prev.shiftPayday) add(TermChange("Выплата в выходной раньше", if (prev.shiftPayday) "да" else "нет", if (t.shiftPayday) "да" else "нет"))
}

/** Коротко об условиях: «оклад 50 000 · премия 20% · районный 1,2 · северная 16%». */
fun termsSummary(t: JobTerms): String = buildList {
    add("оклад ${fmtExact(t.salary)}")
    t.bonuses.forEach { add("премия ${fmtBp(it.bp)}") }
    if (t.districtBp > 0) add("районный ${fmtCoef(t.districtBp)}")
    if (t.northBp > 0) add("северная ${fmtBp(t.northBp)}")
}.joinToString(" · ")
