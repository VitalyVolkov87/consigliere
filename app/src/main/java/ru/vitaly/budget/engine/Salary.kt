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
    /** налог на прирост add при базе с начала года base0 по шкале br */
    fun taxOn(base0: Double, add: Double, br: List<TaxBracket>): Double {
        if (add <= 0 || br.isEmpty()) return 0.0
        var t = 0.0; var lo = 0.0
        for (b in br) {
            val hi = if (b.upTo <= 0) Double.MAX_VALUE else b.upTo.toDouble()
            val from = max(base0, lo); val to = min(base0 + add, hi)
            if (to > from) t += (to - from) * b.ratePct / 100
            lo = hi
            if (lo >= base0 + add) break
        }
        return t
    }

    /** ставка при базе base (для аванса и отпускных) */
    fun marginal(base: Double, br: List<TaxBracket>): Double {
        var lo = 0.0
        for (b in br) { val hi = if (b.upTo <= 0) Double.MAX_VALUE else b.upTo.toDouble(); if (base < hi) return b.ratePct / 100; lo = hi }
        return br.lastOrNull()?.ratePct?.div(100) ?: 0.0
    }

    /** рабочий ли день по графику человека */
    fun scheduled(p: SalaryProfile, cal: WorkCal, d: LocalDate): Boolean = when (p.schedule) {
        ScheduleKind.FIVE_DAY -> cal.isWork(d)
        ScheduleKind.SIX_DAY -> d.dayOfWeek != DayOfWeek.SUNDAY && !cal.isHoliday(d)
        else -> {
            val st = p.cycleStart?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: LocalDate.of(2026, 1, 1)
            val cyc = (p.shiftOn + p.shiftOff).coerceAtLeast(1)
            val pos = Math.floorMod(java.time.temporal.ChronoUnit.DAYS.between(st, d), cyc.toLong())
            pos < p.shiftOn
        }
    }

    /** множитель индексации: сколько раз наступил месяц индексации после последнего изменения оклада и после текущего месяца */
    fun indexFactor(p: SalaryProfile, ym: YearMonth): Double {
        if (p.indexPct == 0.0) return 1.0
        val steps = p.oklad.mapNotNull { st -> runCatching { YearMonth.parse(st.from) }.getOrNull() }
        val from = listOfNotNull(steps.filter { !it.isAfter(ym) }.maxOrNull(), YearMonth.now()).maxOrNull()!!
        var n = 0; var x = from.plusMonths(1)
        while (!x.isAfter(ym)) { if (x.monthValue == p.indexMonth) n++; x = x.plusMonths(1) }
        return Math.pow(1 + p.indexPct / 100, n.toDouble())
    }

    fun okladAt(p: SalaryProfile, ym: YearMonth): Long {
        val steps = p.oklad.mapNotNull { st -> runCatching { YearMonth.parse(st.from) to st.amount }.getOrNull() }.sortedBy { it.first }
        val base = steps.lastOrNull { !it.first.isAfter(ym) }?.second ?: steps.firstOrNull()?.second ?: 0L
        return (base * indexFactor(p, ym)).roundToLong()
    }

    private fun evs(p: SalaryProfile, events: List<WorkEvent>, single: Boolean) =
        events.filter { it.profileId == p.id || (single && it.profileId.isEmpty()) }
            .mapNotNull { e -> runCatching { Triple(e, LocalDate.parse(e.from), LocalDate.parse(e.to)) }.getOrNull() }

    /** Начислено за месяц без отпускных/больничных (брутто, с надбавками и премиями) и доля отработанного. */
    fun monthGross(p: SalaryProfile, ev: List<Triple<WorkEvent, LocalDate, LocalDate>>, cal: WorkCal, ym: YearMonth): Pair<Double, Double> {
        val oklad = okladAt(p, ym).toDouble()
        val k = (p.rkPct + p.snPct) / 100.0
        val shift = p.schedule == ScheduleKind.SHIFT || p.schedule == ScheduleKind.ROTATION
        var hours5 = 0
        run { var d = ym.atDay(1); while (d.monthValue == ym.monthValue) { if (cal.isWork(d)) hours5 += 8; d = d.plusDays(1) } }
        val hourly = if (p.hourly) p.hourlyRate * indexFactor(p, ym) else if (hours5 > 0) oklad / hours5 else 0.0
        var norm = 0; var w = 0; var sx = 0.0
        var d = ym.atDay(1)
        while (d.monthValue == ym.monthValue) {
            if (scheduled(p, cal, d)) {
                norm++
                if (ev.none { !d.isBefore(it.second) && !d.isAfter(it.third) }) {
                    w++
                    if (shift) sx += hourly * p.shiftHours + hourly * p.nightHours * p.nightPct / 100 + (if (cal.isHoliday(d)) hourly * p.shiftHours else 0.0)
                }
            }
            d = d.plusDays(1)
        }
        val x = when { shift -> sx; p.hourly -> p.hourlyRate * indexFactor(p, ym) * 8 * w; norm > 0 -> oklad * w / norm; else -> 0.0 }
        var bonus = 0.0
        for (b in p.bonuses) {
            val due = when (b.period) {
                BonusPeriod.MONTHLY -> true
                BonusPeriod.QUARTERLY -> ym.monthValue % 3 == 0
                BonusPeriod.YEARLY -> ym.monthValue == b.month
                BonusPeriod.ONCE -> b.once == ym.toString()
            }
            if (!due) continue
            val base = if (b.pctOfOklad > 0) oklad * b.pctOfOklad / 100 else b.amount.toDouble()
            bonus += base * (if (b.withAllowances) 1 + k else 1.0)
        }
        return (x * (1 + k) + bonus) to (if (norm > 0) w.toDouble() / norm else 1.0)
    }

    /** Средний дневной для отпускных: заработок за avgMonths месяцев до месяца начала ÷ (29,3 × отработанная доля месяцев). */
    fun avgDailyVacation(p: SalaryProfile, events: List<WorkEvent>, cal: WorkCal, start: LocalDate): Double {
        if (p.avgDaily > 0) return p.avgDaily
        val ev = events.filter { it.profileId == p.id || it.profileId.isEmpty() }
            .mapNotNull { e -> runCatching { Triple(e, LocalDate.parse(e.from), LocalDate.parse(e.to)) }.getOrNull() }
        val n = p.avgMonths.coerceIn(1, 36)
        var sum = 0.0; var days = 0.0
        val sm = YearMonth.from(start)
        for (i in 1..n) { val (g, f) = monthGross(p, ev, cal, sm.minusMonths(i.toLong())); sum += g; days += 29.3 * f }
        return if (days > 0) sum / days else 0.0
    }

    /** Больничный: средний за sickMonths (÷ дни периода, не больше максимума) × % по стажу × календарные дни. Выплата ≈ через 10 дней после закрытия. */
    fun sick(p: SalaryProfile, e: WorkEvent, events: List<WorkEvent>, cal: WorkCal, taxRate: Double = 0.13): VacationInfo {
        val f = LocalDate.parse(e.from); val t = LocalDate.parse(e.to)
        val days = (java.time.temporal.ChronoUnit.DAYS.between(f, t) + 1).toInt()
        val ev = events.filter { it.profileId == p.id || it.profileId.isEmpty() }
            .mapNotNull { x -> runCatching { Triple(x, LocalDate.parse(x.from), LocalDate.parse(x.to)) }.getOrNull() }
        val n = p.sickMonths.coerceIn(1, 36)
        var sum = 0.0
        val sm = YearMonth.from(f)
        for (i in 1..n) sum += monthGross(p, ev.filter { it.first.id != e.id }, cal, sm.minusMonths(i.toLong())).first
        val daily = min(sum / (n * 730.0 / 24), p.sickMaxDaily.toDouble()) * p.sickPct / 100
        val gross = e.factNet?.let { it / (1 - taxRate) } ?: daily * days
        val net = e.factNet ?: (gross * (1 - taxRate)).roundToLong()
        val date = e.factDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: t.plusDays(10)
        return VacationInfo(days, gross, net, date)
    }

    fun vacation(p: SalaryProfile, e: WorkEvent, cal: WorkCal, taxRate: Double = 0.13, events: List<WorkEvent> = emptyList()): VacationInfo {
        if (e.kind == EventKind.SICK) return sick(p, e, events, cal, taxRate)
        val f = LocalDate.parse(e.from); val t = LocalDate.parse(e.to)
        var paid = 0; var d = f
        while (!d.isAfter(t)) { if (!cal.isHoliday(d)) paid++; d = d.plusDays(1) }
        val gross = e.factNet?.let { it / (1 - taxRate) } ?: paid * avgDailyVacation(p, events, cal, f)
        val net = e.factNet ?: (gross * (1 - taxRate)).roundToLong()
        val date = e.factDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: cal.lastWorkOnOrBefore(f.minusDays(4))
        return VacationInfo(paid, gross, net, date)
    }

    /** Помесячный расчёт и поступления (в валюте профиля) с месяца базы налога до toMonth. */
    fun calc(p: SalaryProfile, events: List<WorkEvent>, cal: WorkCal, fromMonth: YearMonth, toMonth: YearMonth, single: Boolean, tax: TaxSettings = TaxSettings()): Pair<List<SalaryMonth>, List<Payment>> {
        val ev = evs(p, events, single)
        val calcFrom = listOfNotNull(runCatching { YearMonth.parse(tax.ytdMonth) }.getOrNull(), fromMonth.minusMonths(1)).minOrNull()!!
        val fromDate = fromMonth.atDay(1)
        val k = (p.rkPct + p.snPct) / 100.0
        val main = if (tax.enabled) tax.main else emptyList()
        val allw = if (!tax.enabled) emptyList() else tax.allowance.ifEmpty { tax.main }
        val months = ArrayList<SalaryMonth>()
        val pays = ArrayList<Payment>()
        val vac = ev.filter { it.first.kind == EventKind.VACATION || it.first.kind == EventKind.SICK }.map { it.first to vacation(p, it.first, cal, events = events) }
        val ytdM = runCatching { YearMonth.parse(tax.ytdMonth) }.getOrNull()
        var cum = if (ytdM == calcFrom) tax.ytdBase.toDouble() else 0.0
        var cumA = cum * k
        var ym = calcFrom
        while (!ym.isAfter(toMonth)) {
            if (ym != calcFrom && ym.monthValue == 1) { cum = 0.0; cumA = 0.0 }
            val oklad = okladAt(p, ym).toDouble()
            val shift = p.schedule == ScheduleKind.SHIFT || p.schedule == ScheduleKind.ROTATION
            var hours5 = 0
            run { var d = ym.atDay(1); while (d.monthValue == ym.monthValue) { if (cal.isWork(d)) hours5 += 8; d = d.plusDays(1) } }
            val hourly = if (p.hourly) p.hourlyRate * indexFactor(p, ym) else if (hours5 > 0) oklad / hours5 else 0.0
            var norm = 0; var w1 = 0; var w = 0
            var sx = 0.0; var sx1 = 0.0; var rotAllow = 0.0
            var d = ym.atDay(1)
            while (d.monthValue == ym.monthValue) {
                if (scheduled(p, cal, d)) {
                    norm++
                    val absent = ev.any { !d.isBefore(it.second) && !d.isAfter(it.third) }
                    if (!absent) {
                        w++; if (d.dayOfMonth <= 15) w1++
                        if (shift) {
                            val pay = hourly * p.shiftHours + hourly * p.nightHours * p.nightPct / 100 + (if (cal.isHoliday(d)) hourly * p.shiftHours else 0.0)
                            sx += pay; if (d.dayOfMonth <= 15) sx1 += pay
                            if (p.schedule == ScheduleKind.ROTATION) rotAllow += p.rotationDaily
                        }
                    }
                }
                d = d.plusDays(1)
            }
            val taxRate = marginal(cum, main)
            var vGross = 0.0; var vNet = 0L
            for ((e, vi) in vac) {
                if (YearMonth.from(vi.payDate) != ym) continue
                val net = e.factNet ?: (vi.gross * (1 - taxRate)).roundToLong()
                vGross += vi.gross; vNet += net
                val sickE = e.kind == EventKind.SICK
                if (!vi.payDate.isBefore(fromDate)) pays.add(Payment(vi.payDate, net, (if (sickE) "Больничный · " else "Отпускные · ") + p.name, p.id, if (sickE) "🤒" else "🏖", p.accountId))
            }
            val x = when {
                shift -> sx
                p.hourly -> p.hourlyRate * indexFactor(p, ym) * 8 * w
                norm > 0 -> oklad * w / norm
                else -> 0.0
            }
            val x1 = when {
                shift -> sx1
                p.hourly -> p.hourlyRate * indexFactor(p, ym) * 8 * w1
                norm > 0 -> oklad * w1 / norm
                else -> 0.0
            }
            val xa = x * k
            val tax_ = taxOn(cum + vGross, x, main) + taxOn(cumA, xa, allw)
            val earned = x + xa
            val adv = (x1 * (1 + k) * (1 - if (tax.withholdAdvance) taxRate else 0.0)).roundToLong()
            val rest = (earned - tax_ + rotAllow).roundToLong() - adv
            val advDate = cal.lastWorkOnOrBefore(ym.atDay(p.advanceDay.coerceIn(1, ym.lengthOfMonth())))
            val restDate = if (ym.monthValue == 12 && p.decemberEarly) cal.lastWorkOnOrBefore(ym.atDay(p.decemberDay.coerceIn(1, 31)))
            else ym.plusMonths(1).let { n -> cal.lastWorkOnOrBefore(n.atDay(p.salaryDay.coerceIn(1, n.lengthOfMonth()))) }
            if (adv > 0 && !advDate.isBefore(fromDate)) pays.add(Payment(advDate, adv, "Аванс · ${p.name}", p.id, "💰", p.accountId))
            // премии за этот месяц — приходят вместе с зарплатой
            var bonusBase = 0.0; var bonusAllow = 0.0
            for (b in p.bonuses) {
                val due = when (b.period) {
                    BonusPeriod.MONTHLY -> true
                    BonusPeriod.QUARTERLY -> ym.monthValue % 3 == 0
                    BonusPeriod.YEARLY -> ym.monthValue == b.month
                    BonusPeriod.ONCE -> b.once == ym.toString()
                }
                if (!due) continue
                val base = if (b.pctOfOklad > 0) oklad * b.pctOfOklad / 100 else b.amount.toDouble()
                val allow = if (b.withAllowances) base * k else 0.0
                val t = taxOn(cum + vGross + x + bonusBase, base, main) + taxOn(cumA + xa + bonusAllow, allow, allw)
                bonusBase += base; bonusAllow += allow
                val net = (base + allow - t).roundToLong()
                if (net > 0 && !restDate.isBefore(fromDate)) pays.add(Payment(restDate, net, "${b.name} · ${p.name}", p.id + "|" + b.id, "🎁", p.accountId))
            }
            if (rest != 0L && !restDate.isBefore(fromDate)) pays.add(Payment(restDate, rest, "Зарплата · ${p.name}", p.id, "💰", p.accountId))
            months.add(SalaryMonth(ym, oklad.roundToLong(), norm, w1, w, earned, tax_, adv, rest, advDate, restDate, vNet, cum, taxRate))
            cum += x + vGross + bonusBase; cumA += xa + bonusAllow
            ym = ym.plusMonths(1)
        }
        return months to pays
    }

    /** Все поступления с fromMonth по toMonth. */
    fun payments(s: AppState, fromMonth: YearMonth, toMonth: YearMonth): List<Payment> {
        val cal = WorkCal(s.holidays, s.workSaturdays)
        val out = ArrayList<Payment>()
        val single = s.salaries.size == 1
        for (p in s.salaries) {
            val r = s.rate(p.currency)
            out += calc(p, s.events, cal, fromMonth, toMonth, single, s.tax).second.map { if (p.currency == "RUB") it else it.copy(amount = (it.amount * r).roundToLong()) }
        }
        val from = fromMonth.atDay(1); val to = toMonth.atEndOfMonth()
        for (o in s.otherIncomes) {
            val rub = ((o.minAmount ?: o.amount) * s.rate(o.currency)).roundToLong()
            if (o.date != null) {
                val d = runCatching { LocalDate.parse(o.date) }.getOrNull() ?: continue
                if (!d.isBefore(from) && !d.isAfter(to)) out.add(Payment(d, rub, o.name, o.id, o.emoji, o.accountId))
            } else if (o.day != null) {
                var ym = fromMonth
                val f = o.from?.let { runCatching { YearMonth.parse(it) }.getOrNull() }
                val t = o.to?.let { runCatching { YearMonth.parse(it) }.getOrNull() }
                while (!ym.isAfter(toMonth)) {
                    if ((f == null || !ym.isBefore(f)) && (t == null || !ym.isAfter(t)) && (o.months.isEmpty() || ym.monthValue in o.months))
                        out.add(Payment(ym.atDay(o.day.coerceIn(1, ym.lengthOfMonth())), rub, o.name, o.id, o.emoji, o.accountId))
                    ym = ym.plusMonths(1)
                }
            }
        }
        return out.sortedBy { it.date }
    }
}
