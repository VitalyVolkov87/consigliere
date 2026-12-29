package com.wolfpaw.consigliere.core.finance

import com.wolfpaw.consigliere.core.*
import com.wolfpaw.consigliere.core.model.*
import com.wolfpaw.consigliere.core.model.WageKind.*
import com.wolfpaw.consigliere.core.time.ProductionCalendar

private fun Kop.precise() = (if (v < 0L) "−" else "") + (kotlin.math.abs(v) / 100) + "," +
    (kotlin.math.abs(v) % 100).toString().padStart(2, '0')

data class WageLine(val input: WageUnit, val title: String, val amount: Kop, val basis: String)

data class WageCalculation(
    val sheet: WorkSheet,
    val lines: List<WageLine>,
    val advanceMain: Kop,
    val advanceRegional: Kop,
) {
    val gross get() = Kop(lines.sumOf { it.amount.v })
    fun transferTotal(withheld: Kop) = sheet.opening + gross - withheld - sheet.closing
    fun sum(vararg kinds: WageKind) = Kop(lines.filter { it.input.kind in kinds }.sumOf { it.amount.v })
}

fun Profile.wageCalculation(job: Job, sheet: WorkSheet): WageCalculation {
    val cal = calendarEdits.fold(ProductionCalendar.russia()) { c, e -> c.withEdit(e.date, e.working) }
    return sheet.calculate(job) { ym ->
        val mode = job.scheduleHistory.lastOrNull { it.from <= ym.first }?.mode ?: job.mode
        cal.normHours(ym, mode == WorkMode.SIX)
    }
}

/** Целые копейки. Ставка выходного округляется до умножения, оклад после деления.
 * Средние за день взяты из табеля. В отпускном периоде учитываются и прошлые начисления. */
fun WorkSheet.calculate(job: Job, hours: (YearMonth) -> Int): WageCalculation {
    fun terms(p: YearMonth) = job.terms.lastOrNull { it.from <= p.first } ?: job.terms.first()
    fun rate(p: YearMonth) = terms(p).let { t ->
        t.hourlyRate.v.takeIf { it > 0 } ?: divRound(t.salary.v, maxOf(1, hours(p)).toLong())
    }
    fun salary(p: YearMonth, n: Int, full: Boolean = false): Long {
        val t = terms(p)
        val factor = if (full) 10000L + t.districtBp.v + t.northBp.v else 10000L
        val norm = maxOf(1, hours(p)).toLong()
        val monthly = if (t.hourlyRate.v > 0) t.hourlyRate.v * norm else t.salary.v
        return roundMulDiv(monthly, factor * n, 10000L * norm)
    }
    fun regional(base: Long, bp: Bp) = roundMulDiv(base, bp.v.toLong(), 10000L)
    fun normal(unit: WageUnit, n: Int): Long = when (unit.kind) {
        BASE -> salary(unit.period, n)
        WEEKEND -> rate(unit.period) * n
        else -> 0L
    }
    fun earnings(p: YearMonth, half: Boolean = false) = rows.filter { it.period == p }
        .sumOf { normal(it, if (half) it.firstHalf else it.units) }
    fun annual(p: YearMonth) = terms(p).bonuses.filter { it.guaranteed && it.payDate?.ym == p }
        .sumOf { it.fixed.v }
    var advance = 0L
    var coefs = 0L
    val result = rows.map { r ->
        val p = r.period
        val n = r.units
        val t = terms(p)
        fun line(name: String, v: Long, info: String) = WageLine(r, name, Kop(v), info)
        when (r.kind) {
            BASE -> {
                advance += normal(r, r.firstHalf)
                line("Оклад", normal(r, n), "$n из ${hours(p)} ч · до 15-го ${r.firstHalf} ч")
            }
            WEEKEND, TRAVEL_WEEKEND -> {
                advance += rate(p) * r.firstHalf
                line(if (r.kind == WEEKEND) "Работа в выходной" else "Выходной в командировке",
                    rate(p) * n, "$n ч × ${Kop(rate(p)).precise()} ₽/ч")
            }
            NORTH, DISTRICT, ANNUAL_DISTRICT, ANNUAL_NORTH -> {
                val bonus = r.kind == ANNUAL_DISTRICT || r.kind == ANNUAL_NORTH
                val north = r.kind == NORTH || r.kind == ANNUAL_NORTH
                val bp = if (north) t.northBp else t.districtBp
                val base = if (bonus) annual(p) else earnings(p)
                if (!bonus) coefs += regional(earnings(p, true), bp)
                line((if (north) "Северная надбавка" else "Районный коэффициент") +
                    if (bonus) " к премии" else "", regional(base, bp), "${Kop(base).precise()} ₽ × $bp")
            }
            ANNUAL -> line("Годовая премия", annual(p), "Из условий работы")
            TRIP, LEAVE -> {
                if (r.kind == TRIP) advance += r.daily.v * r.firstHalf
                line(if (r.kind == TRIP) "Командировка" else if (r.revision) "Перерасчёт отпуска" else "Отпускные",
                    n * r.daily.v, "$n дн. × ${r.daily.precise()} ₽ · ставка из листка")
            }
            TRIP_EXTRA, LEAVE_EXTRA -> {
                val trip = r.kind == TRIP_EXTRA
                val pool = if (trip) rows else job.sheets.filter { it.ym <= ym }.flatMap { it.rows }
                val paid = pool.filter { it.period == p && it.kind == (if (trip) TRIP else LEAVE) }
                    .sumOf { it.daily.v * it.units }
                val target = salary(p, n, true)
                line(if (trip) "Доплата за командировку" else "Доплата за отпуск",
                    maxOf(0L, target - paid), "За $n ч ${Kop(target).precise()} ₽, учтено ${Kop(paid).precise()} ₽")
            }
        }
    }
    return WageCalculation(this, result, Kop(advance), Kop(coefs))
}

/** Независимый контроль по начислениям с января. В платёжном календаре налог
 * распределяется по датам переводов, поэтому в месяце возможна разница округления. */
fun Profile.wageTaxes(job: Job): Map<YearMonth, Kop> {
    val result = mutableMapOf<YearMonth, Kop>()
    val history = job.sheets.associate { it.ym to wageCalculation(job,it) }
    val average = AverageTax(job, history)
    for ((_, sheets) in job.sheets.groupBy { it.ym.y }) {
        var main = 0L
        var region = 0L
        for ((i, sheet) in sheets.sortedBy { it.ym }.withIndex()) {
            if (sheet.ym.m != i + 1) break
            val w = history.getValue(sheet.ym)
            val averagePart = if (sheet.ym.y < 2026) 0L else w.lines.filter {
                it.input.kind == TRIP || it.input.kind == LEAVE
            }.groupBy { it.input.leaveStart?.ym ?: it.input.period }.entries.sumOf { (start, lines) ->
                average.portion(start,lines.sumOf { it.amount.v })
            }
            val d = w.sum(DISTRICT, NORTH, ANNUAL_DISTRICT, ANNUAL_NORTH).v + averagePart
            val m = w.gross.v - d + sheet.taxableExtra.v
            result[sheet.ym] = Kop(ndflTax(main, m, NDFL_MAIN_SCALE) + ndflTax(region, d, NDFL_DISTRICT_SCALE))
            main += m
            region += d
        }
    }
    return result
}

/** Для неполного года берём последний известный средний командировки
 * при неизменных условиях. Отпускные используют другой знаменатель. */
data class PriorDailyRate(val source: YearMonth, val amount: Kop)

fun Job.priorTripDaily(start: Date): PriorDailyRate? {
    val months = generateSequence(start.ym.prev()) { it.prev() }.take(12)
        .takeWhile { m -> startedAt?.let { it <= m.last } != false }.toSet()
    val prior = sheets.filter { it.ym in months }
    if (prior.map { it.ym }.distinct().size == months.size) return null
    val candidates = prior.flatMap { sheet ->
        sheet.rows.filter { it.kind == TRIP && !it.revision && it.daily.v > 0 && it.units > 0 &&
            it.period in months }.map { sheet.ym to it }
    }
    val (source, item) = candidates.maxWithOrNull(compareBy({ it.first }, { it.second.period })) ?: return null
    if (terms.any { it.from > item.period.first && it.from <= start } ||
        scheduleHistory.any { it.from > item.period.first && it.from <= start }) return null
    val rate = candidates.filter { it.first == source }.map { it.second.daily }.distinct().singleOrNull() ?: return null
    return PriorDailyRate(source, rate)
}

/** Остаток по закрытому месяцу восстанавливаем без суммы будущего перевода.
 * Для частичной загрузки без всех статей не пытаемся угадать недостающие удержания. */
internal fun Profile.wageBalance(job: Job, sheet: WorkSheet, doc: PayslipFact): Kop? {
    if (doc.job != job.id || doc.ym != sheet.ym || doc.payments.any { it.date.ym != sheet.ym }) return null
    val wage = wageCalculation(job, sheet)
    if (wage.gross != doc.gross) return null
    return sheet.opening + wage.gross - doc.ndfl - Kop(doc.payments.sumOf { it.amount.v })
}
