package com.wolfpaw.consigliere.core.finance

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.divRound
import com.wolfpaw.consigliere.core.fmtRub
import com.wolfpaw.consigliere.core.model.Bonus
import com.wolfpaw.consigliere.core.model.Bp
import com.wolfpaw.consigliere.core.model.Cycle
import com.wolfpaw.consigliere.core.model.Job
import com.wolfpaw.consigliere.core.model.JobSchedule
import com.wolfpaw.consigliere.core.model.JobTerms
import com.wolfpaw.consigliere.core.model.WorkMode

/*
 * История условий работы (FIN-SALARY, FIN-RECALC): каждая запись условий действует с даты [JobTerms.from]
 * до следующей записи. Прошлое не переписывается: изменение «с даты» добавляет запись, прежние остаются.
 */

/**
 * Новая запись условий с даты [from]. За основу берутся условия, действовавшие на эту дату, к ним применяется [edit].
 * Если запись с такой датой уже есть, она заменяется, а записи после [from] не трогаются.
 * [today] - день ввода: если [from] раньше него, запись вводится задним числом ([JobTerms.enteredOn]),
 * и уже прошедшие выплаты не меняются. Замена записи на ту же дату оставляет её день ввода: это исправление,
 * а не новое условие.
 */
fun Job.changedFrom(from: Date, today: Date? = null, edit: (JobTerms) -> JobTerms): Job {
    val same = terms.firstOrNull { it.from == from }
    val entered = if (same != null) same.enteredOn else today?.takeIf { from < it }
    val old = termsAt(terms, from)
    val edited = edit(old)
    // Новая сумма с даты это личное повышение, пока не доказано обратное через indexedFrom.
    // Иначе признак «для всех» старой индексации пересчитает ею весь прошлый заработок.
    val personalRaise = edited.salary != old.salary
    val next = edited.copy(
        from = from,
        enteredOn = entered,
        raiseForAll = if (personalRaise) false else edited.raiseForAll,
        raiseBp = if (personalRaise) Bp(0) else edited.raiseBp,
    )
    return copy(terms = (terms.filter { it.from != from } + next).sortedBy { it.from })
}

/**
 * Индексация: оклад × (1 + [bp]) с даты [from], округление до копейки, остальные условия прежние.
 * Индексация - повышение для всех сотрудников, поэтому в среднем заработке даёт коэффициент (ПП 922, п. 16).
 */
fun Job.indexedFrom(from: Date, bp: Bp, today: Date? = null): Job {
    val changed = changedFrom(from, today) {
        it.copy(
            salary = Kop(divRound(it.salary.v * (10_000L + bp.v), 10_000L)),
        )
    }
    // Индексация это повышение для всех. Признак и процент ставим после changedFrom,
    // который для обычной смены суммы очищает унаследованные признаки.
    return changed.copy(
        terms = changed.terms.map {
            if (it.from == from) it.copy(raiseForAll = true, raiseBp = bp) else it
        },
    )
}

/** График на дату: последняя запись истории не позже даты, до первой действует первая. */
fun Job.scheduleOn(d: Date): JobSchedule {
    if (scheduleHistory.isEmpty()) return currentSchedule
    return scheduleHistory.lastOrNull { it.from <= d } ?: scheduleHistory.first()
}

/** Действующий график: последняя запись истории, а у старого файла поля работы. */
val Job.currentSchedule: JobSchedule
    get() = scheduleHistory.lastOrNull() ?: JobSchedule(startedAt ?: terms.first().from, mode, hourly, cycle)

/**
 * Сменить график с первого числа месяца [from], не пересчитывая прошлое.
 * При первой смене история начинается с прежнего графика, действовавшего до этой даты.
 */
fun Job.scheduleFrom(from: Date, mode: WorkMode, hourly: Boolean, cycle: Cycle): Job {
    val effective = YearMonth(from.y, from.m).first
    val next = JobSchedule(effective, mode, hourly, cycle)
    val history = if (scheduleHistory.isEmpty()) {
        val baselineFrom = listOfNotNull(startedAt, terms.minOfOrNull { it.from }, effective).minOrNull() ?: effective
        if (effective <= baselineFrom) {
            listOf(next)
        } else {
            (listOf(JobSchedule(baselineFrom, this.mode, this.hourly, this.cycle), next)).sortedBy { it.from }
        }
    } else {
        (scheduleHistory.filter { it.from != effective } + next).sortedBy { it.from }
    }
    val current = history.last()
    return copy(
        mode = current.mode,
        hourly = current.hourly,
        cycle = current.cycle,
        scheduleHistory = history,
    )
}

/**
 * Индексация «с месяца»: то же, что [indexedFrom], но новый оклад действует с первого числа месяца [ym].
 * Так человек вводит второй способ повышения: процент и месяц вместо суммы и даты (`B-60`).
 * Прошлые месяцы остаются на прежнем окладе, записи после месяца индексации сохраняют свою сумму.
 */
fun Job.indexedFromMonth(ym: YearMonth, bp: Bp, today: Date? = null): Job {
    require(bp.v in 1..10_000) { "процент индексации от 0,01 до 100: ${bp.v}" }
    require(canIndexFrom(ym)) { "индексация только после ${terms.last().from}: месяц $ym уже занят" }
    return indexedFrom(ym.first, bp, today)
}

/**
 * Можно ли индексировать оклад с месяца [ym]: первое число месяца должно быть позже последнего условия.
 * Месяц последнего условия уже занят: индексация в нём дала бы вторую запись на тот же день.
 */
fun Job.canIndexFrom(ym: YearMonth): Boolean = terms.last().from < ym.first

/**
 * Коэффициент повышения для среднего заработка (ПП 922, п. 16). [amount] - начислено по записи с номером [index]
 * в [history] (по возрастанию дат). Каждое повышение «для всех» после этой записи, действующее не позже [until]
 * (дня начала отпуска), умножает начисленное на новый оклад / прежний; повышения идут по порядку, каждое
 * округляется до копейки. Понижение оклада и повышение без признака «для всех» коэффициента не дают.
 */
fun raisedForAverage(history: List<JobTerms>, index: Int, amount: Kop, until: Date): Kop {
    if (index < 0) return amount
    var x = amount.v
    for (i in index + 1 until history.size) {
        val r = history[i]
        val was = history[i - 1].salary.v
        if (r.raiseForAll && r.from <= until && r.salary.v > was && was > 0) x = divRound(x * r.salary.v, was)
    }
    return Kop(x)
}

/** Записи после даты [from]: изменение «с даты» их не затрагивает, их значения остаются своими. */
fun Job.laterThan(from: Date): List<JobTerms> = terms.filter { it.from > from }

/** Одна строка истории: что изменилось. [old] - null, если параметра раньше не было. */
data class TermChange(val title: String, val old: String?, val new: String)

/** «5%», «5,5%», «16%», «12,5%». */
fun fmtBp(bp: Bp): String {
    val frac = (bp.v % 100).toString().padStart(2, '0').trimEnd('0')
    return "${bp.v / 100}" + (if (frac.isEmpty()) "" else ",$frac") + "%"
}

/** Сумма в рублях с копейками, если они есть: «50 000», «50 646,66». */
fun fmtExact(k: Kop): String {
    val rub = fmtRub(Kop(k.v - k.v % 100))
    val kop = k.v % 100
    return if (kop == 0L) rub else rub + "," + kop.toString().padStart(2, '0')
}

/** Размер премии для подписей: «20%» или «50 000 ₽». */
fun Bonus.sizeText(): String = if (fixed.v > 0) fmtExact(fixed) + "\u00A0₽" else fmtBp(bp)

/** Районный коэффициент как множитель: 2000 bp → «1,2», 1500 bp → «1,15», 0 → «нет». */
fun fmtCoef(bp: Bp): String {
    if (bp.v <= 0) return "нет"
    val frac = (bp.v % 10_000).toString().padStart(4, '0').trimEnd('0')
    return "${1 + bp.v / 10_000}" + (if (frac.isEmpty()) "" else ",$frac")
}

/** «29-го» или «нет» для истории условий: null значит обычное правило. */
private fun dayOrNo(day: Int?): String = if (day == null) "нет" else "$day-го"

private fun advanceText(t: JobTerms): String = when {
    t.advanceFixed.v > 0 -> "${fmtExact(t.advanceFixed)}\u00A0₽"
    t.advancePctBp.v > 0 -> "${fmtBp(t.advancePctBp)} оклада"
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
    if (t.decSalaryDay != prev.decSalaryDay) {
        add(TermChange("Декабрьская зарплата", dayOrNo(prev.decSalaryDay), dayOrNo(t.decSalaryDay)))
    }
    if (t.advancePctBp != prev.advancePctBp || t.advanceFixed != prev.advanceFixed) add(TermChange("Аванс", advanceText(prev), advanceText(t)))
    if (t.shiftPayday != prev.shiftPayday) {
        add(TermChange("Выплата в выходной раньше", if (prev.shiftPayday) "да" else "нет", if (t.shiftPayday) "да" else "нет"))
    }
}

/** Коротко об условиях: «оклад 50 000 · премия 20% · районный 1,2 · северная 16%». */
fun termsSummary(t: JobTerms): String = buildList {
    add("оклад ${fmtExact(t.salary)}")
    t.bonuses.forEach { add("премия ${it.sizeText()}") }
    if (t.districtBp.v > 0) add("районный ${fmtCoef(t.districtBp)}")
    if (t.northBp.v > 0) add("северная ${fmtBp(t.northBp)}")
}.joinToString(" · ")

/** Условия на дату: последняя запись с from не позже даты; до первой записи действуют первые условия. */
fun termsAt(history: List<JobTerms>, d: Date): JobTerms =
    history.filter { it.from <= d }.maxByOrNull { it.from } ?: history.minByOrNull { it.from }
        ?: throw IllegalArgumentException("у работы нет ни одного условия")
