package ru.vitaly.budget.engine

import ru.vitaly.budget.data.*
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

/** Поступление денег. */
data class Payment(
    val date: LocalDate,
    val amount: Long,
    val title: String,
    val sourceId: String,
    val emoji: String = "💰",
    val accountId: String = "",
)

/** Производственный календарь: явные праздники для лет из списка, для остальных — стандартные. */
class WorkCal(holidays: List<String>, saturdays: List<String>) {
    private val hol = holidays.mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }.toSet()
    private val sat = saturdays.mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }.toSet()
    private val years = hol.map { it.year }.toSet()

    fun isHoliday(d: LocalDate): Boolean {
        if (d.year in years) return d in hol
        val md = d.monthValue * 100 + d.dayOfMonth
        return md in 101..108 || md == 223 || md == 308 || md == 501 || md == 509 || md == 612 || md == 1104
    }

    fun isWork(d: LocalDate): Boolean = d in sat || (d.dayOfWeek != DayOfWeek.SATURDAY && d.dayOfWeek != DayOfWeek.SUNDAY && !isHoliday(d))

    fun lastWorkOnOrBefore(d: LocalDate): LocalDate { var x = d; var i = 0; while (!isWork(x) && i < 20) { x = x.minusDays(1); i++ }; return x }
}

data class VacationInfo(val paidDays: Int, val gross: Double, val net: Long, val payDate: LocalDate)

data class SalaryMonth(
    val ym: YearMonth, val oklad: Long, val norm: Int, val worked1: Int, val worked: Int,
    val earned: Double, val tax: Double, val advance: Long, val rest: Long,
    val advanceDate: LocalDate, val restDate: LocalDate, val vacationNet: Long, val ytdBase: Double, val taxRate: Double,
)

object Salary {
    const val LIMIT = 2_400_000.0
    const val T1 = 0.13
    const val T2 = 0.15

    fun okladAt(p: SalaryProfile, ym: YearMonth): Long {
        val steps = p.oklad.mapNotNull { st -> runCatching { YearMonth.parse(st.from) to st.amount }.getOrNull() }.sortedBy { it.first }
        return steps.lastOrNull { !it.first.isAfter(ym) }?.second ?: steps.firstOrNull()?.second ?: 0L
    }

    private fun evs(p: SalaryProfile, events: List<WorkEvent>, single: Boolean) =
        events.filter { it.profileId == p.id || (single && it.profileId.isEmpty()) }
            .mapNotNull { e -> runCatching { Triple(e, LocalDate.parse(e.from), LocalDate.parse(e.to)) }.getOrNull() }

    fun vacation(p: SalaryProfile, e: WorkEvent, cal: WorkCal, taxRate: Double = T1): VacationInfo {
        val f = LocalDate.parse(e.from); val t = LocalDate.parse(e.to)
        var paid = 0; var d = f
        while (!d.isAfter(t)) { if (!cal.isHoliday(d)) paid++; d = d.plusDays(1) }
        val gross = e.factNet?.let { it / (1 - T1) } ?: paid * p.avgDaily
        val net = e.factNet ?: (gross * (1 - taxRate)).roundToLong()
        val date = e.factDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: cal.lastWorkOnOrBefore(f.minusDays(4))
        return VacationInfo(paid, gross, net, date)
    }

    /** Помесячный расчёт и поступления по профилю с месяца ytdMonth до toMonth включительно. */
    fun calc(p: SalaryProfile, events: List<WorkEvent>, cal: WorkCal, fromMonth: YearMonth, toMonth: YearMonth, single: Boolean): Pair<List<SalaryMonth>, List<Payment>> {
        val ev = evs(p, events, single)
        val calcFrom = runCatching { YearMonth.parse(p.ytdMonth) }.getOrNull() ?: fromMonth.minusMonths(1)
        val fromDate = fromMonth.atDay(1)
        val k = (p.rkPct + p.snPct) / 100.0
        val months = ArrayList<SalaryMonth>()
        val pays = ArrayList<Payment>()
        // отпускные: дата выплаты и брутто
        val vac = ev.filter { it.first.kind == EventKind.VACATION }.map { it.first to vacation(p, it.first, cal) }
        var cum = if (calcFrom.monthValue == 1 && p.ytdBase == 0L) 0.0 else p.ytdBase.toDouble()
        var ym = calcFrom
        while (!ym.isAfter(toMonth)) {
            if (ym != calcFrom && ym.monthValue == 1) cum = 0.0
            val oklad = okladAt(p, ym).toDouble()
            val rate = oklad * (1 + k)
            var norm = 0; var w1 = 0; var w = 0
            var d = ym.atDay(1)
            while (d.monthValue == ym.monthValue) {
                if (cal.isWork(d)) {
                    norm++
                    val absent = ev.any { !d.isBefore(it.second) && !d.isAfter(it.third) }
                    if (!absent) { w++; if (d.dayOfMonth <= 15) w1++ }
                }
                d = d.plusDays(1)
            }
            val taxRate = if (cum >= LIMIT) T2 else T1
            // отпускные, выплачиваемые в этом месяце
            var vGross = 0.0; var vNet = 0L
            for ((e, vi) in vac) {
                if (YearMonth.from(vi.payDate) != ym) continue
                val net = e.factNet ?: (vi.gross * (1 - taxRate)).roundToLong()
                vGross += vi.gross; vNet += net
                if (!vi.payDate.isBefore(fromDate)) pays.add(Payment(vi.payDate, net, "Отпускные · ${p.name}", p.id, "🏖", p.accountId))
            }
            val x = if (norm > 0) oklad * w / norm else 0.0
            val c0 = cum + vGross
            val stdTax = T1 * (min(c0 + x, LIMIT) - min(c0, LIMIT)) + T2 * (max(c0 + x, LIMIT) - max(c0, LIMIT))
            val tax = stdTax + T1 * oklad * k * (if (norm > 0) w.toDouble() / norm else 0.0)
            val earned = if (norm > 0) rate * w / norm else 0.0
            val adv = if (norm > 0) (rate * w1 / norm * (1 - T1)).roundToLong() else 0L
            val rest = (earned - tax).roundToLong() - adv
            val advDate = cal.lastWorkOnOrBefore(ym.atDay(p.advanceDay.coerceIn(1, ym.lengthOfMonth())))
            val restDate = if (ym.monthValue == 12) cal.lastWorkOnOrBefore(ym.atDay(p.decemberDay.coerceIn(1, 31)))
            else ym.plusMonths(1).let { n -> cal.lastWorkOnOrBefore(n.atDay(p.salaryDay.coerceIn(1, n.lengthOfMonth()))) }
            if (adv > 0 && !advDate.isBefore(fromDate)) pays.add(Payment(advDate, adv, "Аванс · ${p.name}", p.id, "💰", p.accountId))
            if (rest != 0L && !restDate.isBefore(fromDate)) pays.add(Payment(restDate, rest, "Зарплата · ${p.name}", p.id, "💰", p.accountId))
            months.add(SalaryMonth(ym, oklad.roundToLong(), norm, w1, w, earned, tax, adv, rest, advDate, restDate, vNet, cum, taxRate))
            cum += x + vGross
            ym = ym.plusMonths(1)
        }
        return months to pays
    }

    /** Все поступления с fromMonth по toMonth. */
    fun payments(s: AppState, fromMonth: YearMonth, toMonth: YearMonth): List<Payment> {
        val cal = WorkCal(s.holidays, s.workSaturdays)
        val out = ArrayList<Payment>()
        val single = s.salaries.size == 1
        for (p in s.salaries) out += calc(p, s.events, cal, fromMonth, toMonth, single).second
        val from = fromMonth.atDay(1); val to = toMonth.atEndOfMonth()
        for (o in s.otherIncomes) {
            val rub = (o.amount * s.rate(o.currency)).roundToLong()
            if (o.date != null) {
                val d = runCatching { LocalDate.parse(o.date) }.getOrNull() ?: continue
                if (!d.isBefore(from) && !d.isAfter(to)) out.add(Payment(d, rub, o.name, o.id, o.emoji, o.accountId))
            } else if (o.day != null) {
                var ym = fromMonth
                val f = o.from?.let { runCatching { YearMonth.parse(it) }.getOrNull() }
                val t = o.to?.let { runCatching { YearMonth.parse(it) }.getOrNull() }
                while (!ym.isAfter(toMonth)) {
                    if ((f == null || !ym.isBefore(f)) && (t == null || !ym.isAfter(t)))
                        out.add(Payment(ym.atDay(o.day.coerceIn(1, ym.lengthOfMonth())), rub, o.name, o.id, o.emoji, o.accountId))
                    ym = ym.plusMonths(1)
                }
            }
        }
        return out.sortedBy { it.date }
    }
}
