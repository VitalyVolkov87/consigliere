package com.wolfpaw.consigliere.claude.core.income

import com.wolfpaw.consigliere.claude.core.Date
import com.wolfpaw.consigliere.claude.core.Money
import com.wolfpaw.consigliere.claude.core.YearMonth
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToLong

/** Режим работы. */
enum class WorkSchedule(val title: String, val hint: String) {
    FIVE_DAY("Пятидневка 5/2", "Пн–Пт, оклад делится на рабочие дни месяца по производственному календарю"),
    SIX_DAY("Шестидневка 6/1", "Пн–Сб, оклад делится на рабочие дни шестидневки"),
    SHIFT("Сменный график", "2/2, 1/3, 3/3… Оплата за отработанные часы; ночные и праздничные — дороже"),
    ROTATION("Вахта", "15/15, 30/30… Оплата за часы на вахте и надбавка за каждый день вахты"),
}

enum class BonusPeriod(val title: String) { MONTHLY("каждый месяц"), QUARTERLY("раз в квартал"), YEARLY("раз в год"), ONCE("разово") }

/**
 * Премия: начисляется за месяц и приходит вместе с зарплатой за него.
 * Сумма до налога или процент оклада ([pctBp] — в сотых долях процента, 2500 = 25%).
 */
data class Bonus(
    val id: String,
    val name: String = "Премия",
    val period: BonusPeriod = BonusPeriod.QUARTERLY,
    val amount: Money = Money.zero(),
    val pctBp: Int = 0,
    /** Для годовой — месяц начисления. */
    val month: Int = 12,
    /** Для разовой — за какой месяц. */
    val once: YearMonth? = null,
    /** Начислять районный коэффициент и северные на премию. */
    val withAllowances: Boolean = true,
) {
    fun dueIn(ym: YearMonth): Boolean = when (period) {
        BonusPeriod.MONTHLY -> true
        BonusPeriod.QUARTERLY -> ym.month % 3 == 0
        BonusPeriod.YEARLY -> ym.month == month
        BonusPeriod.ONCE -> once == ym
    }
}

/** Оклад с месяца [from]. Повышения — новые ступени. */
data class OkladStep(val from: YearMonth, val amount: Money)

/**
 * Работа с окладом или почасовой ставкой. Аванс — за 1–15 число в [advanceDay] этого месяца,
 * остальное — в [salaryDay] следующего. Проценты — в сотых долях (5000 = 50%), часы — в минутах.
 */
data class SalaryProfile(
    val id: String,
    val name: String,
    val account: String,
    val oklad: List<OkladStep>,
    /** Районный коэффициент и северная надбавка: 1,5 — это 5000 (50%). */
    val rkBp: Int = 0,
    val snBp: Int = 0,
    val advanceDay: Int = 25,
    val salaryDay: Int = 10,
    /** Зарплату за декабрь платят до Нового года. */
    val decemberEarly: Boolean = true,
    val decemberDay: Int = 29,
    val schedule: WorkSchedule = WorkSchedule.FIVE_DAY,
    val hourly: Boolean = false,
    val hourlyRate: Money = Money.zero(),
    val shiftOn: Int = 2,
    val shiftOff: Int = 2,
    val shiftMinutes: Int = 720,
    val nightMinutes: Int = 0,
    val nightBp: Int = 2000,
    val cycleStart: Date? = null,
    /** Вахта: надбавка за каждый день на вахте (не облагается). */
    val rotationDaily: Money = Money.zero(),
    val bonuses: List<Bonus> = emptyList(),
    val vacationDays: Int = 28,
    /** Средний дневной для отпускных вручную (до налога); null — по зарплате. */
    val avgDaily: Money? = null,
    val avgMonths: Int = 12,
    val sickMonths: Int = 24,
    val sickPct: Int = 100,
    val sickMaxDaily: Money = Money.rubles(6_827),
    /** Ежегодная индексация в месяц [indexMonth], начиная после [indexFrom] (или последнего повышения). */
    val indexBp: Int = 0,
    val indexMonth: Int = 1,
    val indexFrom: YearMonth? = null,
) {
    val allowanceBp: Int get() = rkBp + snBp
    val isShift: Boolean get() = schedule == WorkSchedule.SHIFT || schedule == WorkSchedule.ROTATION
}

enum class AbsenceKind(val title: String) { VACATION("Отпуск"), DAYOFF("Отгул"), UNPAID("За свой счёт"), SICK("Больничный") }

/** Отпуск, больничный, отгул или день за свой счёт. [factNet]/[factDate] — когда деньги уже пришли. */
data class Absence(
    val id: String,
    val kind: AbsenceKind,
    val from: Date,
    val to: Date,
    val factNet: Money? = null,
    val factDate: Date? = null,
    val profileId: String = "",
) {
    fun covers(d: Date) = d >= from && d <= to
}

/** Ступень шкалы налога: ставка до суммы [upTo] с начала года (null — без ограничения). */
data class TaxBracket(val upTo: Money?, val rateBp: Int)

/** Налог с зарплаты. По умолчанию — НДФЛ России с 2025 года: прогрессивная шкала, северные — по своей шкале. */
data class TaxSettings(
    val enabled: Boolean = true,
    val name: String = "НДФЛ",
    val main: List<TaxBracket> = RF_MAIN,
    /** Отдельная шкала для районного коэффициента и северных; пусто — по основной. */
    val allowance: List<TaxBracket> = RF_NORTH,
    /** Удерживать налог с аванса (иначе весь — из второй выплаты). */
    val withholdAdvance: Boolean = true,
    /** Облагаемый доход с начала года на начало месяца [ytdMonth] — если учёт начат в середине года. */
    val ytdMonth: YearMonth? = null,
    val ytdBase: Money = Money.zero(),
) {
    companion object {
        val RF_MAIN = listOf(
            TaxBracket(Money.rubles(2_400_000), 1300), TaxBracket(Money.rubles(5_000_000), 1500),
            TaxBracket(Money.rubles(20_000_000), 1800), TaxBracket(Money.rubles(50_000_000), 2000), TaxBracket(null, 2200),
        )
        val RF_NORTH = listOf(TaxBracket(Money.rubles(5_000_000), 1300), TaxBracket(null, 1500))
    }
}

enum class PayKind { ADVANCE, SALARY, BONUS, VACATION, SICK }

/** Выплата на карту. */
data class SalaryPayment(val date: Date, val amount: Money, val title: String, val kind: PayKind, val profileId: String, val account: String)

/** Расчёт месяца: начислено, налог, аванс и остаток. */
data class SalaryMonth(
    val month: YearMonth,
    val oklad: Money,
    val normDays: Int,
    val workedFirstHalf: Int,
    val worked: Int,
    val earned: Money,
    val tax: Money,
    val advance: Money,
    val rest: Money,
    val advanceDate: Date,
    val restDate: Date,
    val vacationNet: Money,
    val ytdBase: Money,
    val taxRateBp: Int,
)

data class LeavePay(val paidDays: Int, val gross: Double, val net: Money, val payDate: Date)

/**
 * Зарплата: начисления по графику и календарю, надбавки, премии, отпускные и больничные, НДФЛ по шкале с начала года.
 * Внутри — рубли с дробной частью, на выходе — копейки. Налог считается нарастающим итогом.
 */
object Salary {
    private fun toMoney(rub: Double) = Money((rub * 100).roundToLong())
    private fun Money.rub(): Double = minor / 100.0

    /** Налог на прирост [add] при базе с начала года [base]. */
    fun taxOn(base: Double, add: Double, brackets: List<TaxBracket>): Double {
        if (add <= 0 || brackets.isEmpty()) return 0.0
        var tax = 0.0
        var lo = 0.0
        for (b in brackets) {
            val hi = b.upTo?.rub() ?: Double.MAX_VALUE
            val from = max(base, lo)
            val to = min(base + add, hi)
            if (to > from) tax += (to - from) * b.rateBp / 10_000.0
            lo = hi
            if (lo >= base + add) break
        }
        return tax
    }

    /** Ставка при базе [base] — для аванса и отпускных. */
    fun marginal(base: Double, brackets: List<TaxBracket>): Double {
        for (b in brackets) if (b.upTo == null || base < b.upTo.rub()) return b.rateBp / 10_000.0
        return (brackets.lastOrNull()?.rateBp ?: 0) / 10_000.0
    }

    /** Рабочий ли день по графику человека. */
    fun scheduled(p: SalaryProfile, cal: WorkCalendar, d: Date): Boolean = when (p.schedule) {
        WorkSchedule.FIVE_DAY -> cal.isWork(d)
        WorkSchedule.SIX_DAY -> d.dayOfWeek != 7 && !cal.isHoliday(d)
        else -> {
            val start = p.cycleStart ?: Date.of(2026, 1, 1)
            val cycle = (p.shiftOn + p.shiftOff).coerceAtLeast(1)
            (d - start).mod(cycle) < p.shiftOn
        }
    }

    /** Множитель индексации к месяцу [ym]. */
    fun indexFactor(p: SalaryProfile, ym: YearMonth): Double {
        if (p.indexBp == 0) return 1.0
        val lastStep = p.oklad.map { it.from }.filter { it <= ym }.maxOrNull()
        val from = listOfNotNull(lastStep, p.indexFrom).maxOrNull() ?: return 1.0
        var n = 0
        var x = from.plusMonths(1)
        while (x <= ym) { if (x.month == p.indexMonth) n++; x = x.plusMonths(1) }
        return (1 + p.indexBp / 10_000.0).pow(n)
    }

    fun okladAt(p: SalaryProfile, ym: YearMonth): Money {
        val steps = p.oklad.sortedBy { it.from }
        val base = steps.lastOrNull { it.from <= ym }?.amount ?: steps.firstOrNull()?.amount ?: Money.zero()
        return toMoney(base.rub() * indexFactor(p, ym))
    }

    private fun absencesOf(p: SalaryProfile, absences: List<Absence>, single: Boolean) =
        absences.filter { it.profileId == p.id || (single && it.profileId.isEmpty()) }

    private fun hours5(cal: WorkCalendar, ym: YearMonth): Int {
        var h = 0
        var d = ym.first
        while (d.month == ym.month) { if (cal.isWork(d)) h += 8; d = d.plusDays(1) }
        return h
    }

    private fun hourlyRate(p: SalaryProfile, cal: WorkCalendar, ym: YearMonth, oklad: Double): Double {
        if (p.hourly) return p.hourlyRate.rub() * indexFactor(p, ym)
        val h = hours5(cal, ym)
        return if (h > 0) oklad / h else 0.0
    }

    /** Оплата одной смены при сменном графике и вахте. */
    private fun shiftPay(p: SalaryProfile, cal: WorkCalendar, d: Date, hourly: Double): Double {
        val hours = p.shiftMinutes / 60.0
        return hourly * hours + hourly * (p.nightMinutes / 60.0) * p.nightBp / 10_000.0 + (if (cal.isHoliday(d)) hourly * hours else 0.0)
    }

    /** Начислено за месяц без отпускных и больничных (с надбавками и премиями) и доля отработанного. */
    fun monthGross(p: SalaryProfile, absences: List<Absence>, cal: WorkCalendar, ym: YearMonth): Pair<Double, Double> {
        val oklad = okladAt(p, ym).rub()
        val k = p.allowanceBp / 10_000.0
        val hourly = hourlyRate(p, cal, ym, oklad)
        var norm = 0
        var worked = 0
        var shift = 0.0
        var d = ym.first
        while (d.month == ym.month) {
            if (scheduled(p, cal, d)) {
                norm++
                if (absences.none { it.covers(d) }) {
                    worked++
                    if (p.isShift) shift += shiftPay(p, cal, d, hourly)
                }
            }
            d = d.plusDays(1)
        }
        val base = when {
            p.isShift -> shift
            p.hourly -> hourly * 8 * worked
            norm > 0 -> oklad * worked / norm
            else -> 0.0
        }
        var bonus = 0.0
        for (b in p.bonuses) {
            if (!b.dueIn(ym)) continue
            val amount = if (b.pctBp > 0) oklad * b.pctBp / 10_000.0 else b.amount.rub()
            bonus += amount * (if (b.withAllowances) 1 + k else 1.0)
        }
        return (base * (1 + k) + bonus) to (if (norm > 0) worked.toDouble() / norm else 1.0)
    }

    /** Средний дневной для отпускных: заработок за [SalaryProfile.avgMonths] месяцев ÷ (29,3 × доля отработанного). */
    fun avgDailyVacation(p: SalaryProfile, absences: List<Absence>, cal: WorkCalendar, start: Date): Double {
        p.avgDaily?.let { return it.rub() }
        val own = absences.filter { it.profileId == p.id || it.profileId.isEmpty() }
        val n = p.avgMonths.coerceIn(1, 36)
        var sum = 0.0
        var days = 0.0
        val sm = start.yearMonth
        for (i in 1..n) {
            val (g, f) = monthGross(p, own, cal, sm.plusMonths(-i))
            sum += g
            days += 29.3 * f
        }
        return if (days > 0) sum / days else 0.0
    }

    /** Больничный: средний за [SalaryProfile.sickMonths] ÷ дни, не больше максимума, × % по стажу × календарные дни. */
    fun sick(p: SalaryProfile, e: Absence, absences: List<Absence>, cal: WorkCalendar, taxRate: Double = 0.13): LeavePay {
        val days = e.to - e.from + 1
        val own = absences.filter { (it.profileId == p.id || it.profileId.isEmpty()) && it.id != e.id }
        val n = p.sickMonths.coerceIn(1, 36)
        var sum = 0.0
        val sm = e.from.yearMonth
        for (i in 1..n) sum += monthGross(p, own, cal, sm.plusMonths(-i)).first
        val daily = min(sum / (n * 730.0 / 24), p.sickMaxDaily.rub()) * p.sickPct / 100
        val gross = e.factNet?.let { it.rub() / (1 - taxRate) } ?: (daily * days)
        val net = e.factNet ?: toMoney(gross * (1 - taxRate))
        return LeavePay(days, gross, net, e.factDate ?: e.to.plusDays(10))
    }

    /** Отпускные: оплачиваются календарные дни без праздников, приходят за 3 дня до начала (рабочий день). */
    fun leavePay(p: SalaryProfile, e: Absence, cal: WorkCalendar, taxRate: Double = 0.13, absences: List<Absence> = emptyList()): LeavePay {
        if (e.kind == AbsenceKind.SICK) return sick(p, e, absences, cal, taxRate)
        var paid = 0
        var d = e.from
        while (d <= e.to) { if (!cal.isHoliday(d)) paid++; d = d.plusDays(1) }
        val gross = e.factNet?.let { it.rub() / (1 - taxRate) } ?: (paid * avgDailyVacation(p, absences, cal, e.from))
        val net = e.factNet ?: toMoney(gross * (1 - taxRate))
        return LeavePay(paid, gross, net, e.factDate ?: cal.lastWorkOnOrBefore(e.from.minusDays(4)))
    }

    /**
     * Помесячный расчёт и выплаты с месяца [fromMonth] по [toMonth].
     * Налог считается нарастающим итогом с января (или с [TaxSettings.ytdMonth]); выплаты раньше [fromMonth] не возвращаются.
     */
    fun calc(
        p: SalaryProfile,
        absences: List<Absence>,
        cal: WorkCalendar,
        fromMonth: YearMonth,
        toMonth: YearMonth,
        single: Boolean,
        tax: TaxSettings = TaxSettings(),
    ): Pair<List<SalaryMonth>, List<SalaryPayment>> {
        val ev = absencesOf(p, absences, single)
        val calcFrom = listOfNotNull(tax.ytdMonth, fromMonth.plusMonths(-1), YearMonth(fromMonth.year, 1)).minOrNull()!!
        val fromDate = fromMonth.first
        val k = p.allowanceBp / 10_000.0
        val main = if (tax.enabled) tax.main else emptyList()
        val allw = if (!tax.enabled) emptyList() else tax.allowance.ifEmpty { tax.main }
        val months = ArrayList<SalaryMonth>()
        val pays = ArrayList<SalaryPayment>()
        val leave = ev.filter { it.kind == AbsenceKind.VACATION || it.kind == AbsenceKind.SICK }.map { it to leavePay(p, it, cal, absences = absences) }
        var cum = if (tax.ytdMonth == calcFrom) tax.ytdBase.rub() else 0.0
        var cumA = cum * k
        var ym = calcFrom
        while (ym <= toMonth) {
            if (ym != calcFrom && ym.month == 1) { cum = 0.0; cumA = 0.0 }
            val oklad = okladAt(p, ym).rub()
            val hourly = hourlyRate(p, cal, ym, oklad)
            var norm = 0
            var w1 = 0
            var w = 0
            var sx = 0.0
            var sx1 = 0.0
            var rotation = 0.0
            var d = ym.first
            while (d.month == ym.month) {
                if (scheduled(p, cal, d)) {
                    norm++
                    if (ev.none { it.covers(d) }) {
                        w++
                        if (d.day <= 15) w1++
                        if (p.isShift) {
                            val pay = shiftPay(p, cal, d, hourly)
                            sx += pay
                            if (d.day <= 15) sx1 += pay
                            if (p.schedule == WorkSchedule.ROTATION) rotation += p.rotationDaily.rub()
                        }
                    }
                }
                d = d.plusDays(1)
            }
            val rate = marginal(cum, main)
            var leaveGross = 0.0
            var leaveNet = 0L
            for ((e, lp) in leave) {
                if (lp.payDate.yearMonth != ym) continue
                val net = e.factNet ?: toMoney(lp.gross * (1 - rate))
                leaveGross += lp.gross
                leaveNet += net.minor
                if (lp.payDate >= fromDate) {
                    val sickE = e.kind == AbsenceKind.SICK
                    pays += SalaryPayment(lp.payDate, net, (if (sickE) "Больничный · " else "Отпускные · ") + p.name,
                        if (sickE) PayKind.SICK else PayKind.VACATION, p.id, p.account)
                }
            }
            val x = when {
                p.isShift -> sx
                p.hourly -> hourly * 8 * w
                norm > 0 -> oklad * w / norm
                else -> 0.0
            }
            val x1 = when {
                p.isShift -> sx1
                p.hourly -> hourly * 8 * w1
                norm > 0 -> oklad * w1 / norm
                else -> 0.0
            }
            val xa = x * k
            val monthTax = taxOn(cum + leaveGross, x, main) + taxOn(cumA, xa, allw)
            val earned = x + xa
            val adv = toMoney(x1 * (1 + k) * (1 - if (tax.withholdAdvance) rate else 0.0))
            val rest = toMoney(earned - monthTax + rotation) - adv
            val advDate = cal.lastWorkOnOrBefore(ym.atDayClamped(p.advanceDay))
            val restDate = if (ym.month == 12 && p.decemberEarly) cal.lastWorkOnOrBefore(ym.atDayClamped(p.decemberDay))
            else cal.lastWorkOnOrBefore(ym.plusMonths(1).atDayClamped(p.salaryDay))
            if (adv.minor > 0 && advDate >= fromDate) pays += SalaryPayment(advDate, adv, "Аванс · ${p.name}", PayKind.ADVANCE, p.id, p.account)
            var bonusBase = 0.0
            var bonusAllow = 0.0
            for (b in p.bonuses) {
                if (!b.dueIn(ym)) continue
                val base = if (b.pctBp > 0) oklad * b.pctBp / 10_000.0 else b.amount.rub()
                val allow = if (b.withAllowances) base * k else 0.0
                val t = taxOn(cum + leaveGross + x + bonusBase, base, main) + taxOn(cumA + xa + bonusAllow, allow, allw)
                bonusBase += base
                bonusAllow += allow
                val net = toMoney(base + allow - t)
                if (net.minor > 0 && restDate >= fromDate) pays += SalaryPayment(restDate, net, "${b.name} · ${p.name}", PayKind.BONUS, p.id + "|" + b.id, p.account)
            }
            if (!rest.isZero && restDate >= fromDate) pays += SalaryPayment(restDate, rest, "Зарплата · ${p.name}", PayKind.SALARY, p.id, p.account)
            months += SalaryMonth(ym, toMoney(oklad), norm, w1, w, toMoney(earned), toMoney(monthTax), adv, rest, advDate, restDate,
                Money(leaveNet), toMoney(cum), (rate * 10_000).roundToLong().toInt())
            cum += x + leaveGross + bonusBase
            cumA += xa + bonusAllow
            ym = ym.plusMonths(1)
        }
        return months to pays.sortedBy { it.date }
    }

    /** На руки в обычный полный месяц без отпусков: для подсказки при вводе. */
    fun typicalNet(p: SalaryProfile, cal: WorkCalendar, ym: YearMonth, tax: TaxSettings = TaxSettings()): Money {
        val (_, pays) = calc(p.copy(bonuses = emptyList()), emptyList(), cal, ym, ym.plusMonths(1), single = true, tax = tax)
        val advance = pays.firstOrNull { it.kind == PayKind.ADVANCE && it.date.yearMonth == ym }?.amount ?: Money.zero()
        val rest = pays.firstOrNull { it.kind == PayKind.SALARY && it.date.yearMonth == ym.plusMonths(1) }?.amount ?: Money.zero()
        return advance + rest
    }
}
