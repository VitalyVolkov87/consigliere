package com.wolfpaw.consigliere.core.payroll

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.divRound
import com.wolfpaw.consigliere.core.model.Bonus
import com.wolfpaw.consigliere.core.model.JobTerms
import com.wolfpaw.consigliere.core.model.Overtime
import com.wolfpaw.consigliere.core.model.SickLeave
import com.wolfpaw.consigliere.core.model.UnpaidLeave
import com.wolfpaw.consigliere.core.model.Vacation
import com.wolfpaw.consigliere.core.model.WorkMode
import com.wolfpaw.consigliere.core.model.of
import com.wolfpaw.consigliere.core.time.ProductionCalendar

/*
 * Расчётный листок за месяц (FIN-SALARY, FIN-ADVANCE-NDFL): оклад за отработанные дни, премии по базе, районный
 * коэффициент и северная надбавка, аванс, сверхурочные, вахтовая надбавка, НДФЛ двумя базами.
 * Сборка выплат по датам и годовой НДФЛ - в [PayrollBook].
 */

/** Начисляется ли премия с зарплатой за месяц [ym]: разовая премия нет, она приходит в свою дату. */
fun Bonus.due(ym: YearMonth): Boolean = payDate == null && (months.isEmpty() || ym.m in months)

/** Премия в расчётном листке: [amount] - начислено по ней за месяц без районного коэффициента и северной. */
data class BonusLine(val bonus: Bonus, val amount: Kop)

/** Расчётный листок за месяц. Все суммы - до удержаний, кроме явно названных «на руки». */
data class Payslip(
    val ym: YearMonth,
    val normDays: Int,
    val workedDays: Int,
    val base: Kop,
    val bonus: Kop,
    val district: Kop,
    val north: Kop,
    val ndflMain: Kop,
    val ndflDistrict: Kop,
    val advanceGross: Kop,
    val advanceNdfl: Kop,
    val advanceDate: Date,
    val salaryDate: Date,
    /** Начислено по каждому куску месяца со своими условиями (для коэффициента повышения в среднем заработке). */
    val pieces: List<Pair<JobTerms, Kop>> = emptyList(),
    /** Рабочие дни месяца на больничном и в отпуске без сохранения: оклад за них не начисляется. */
    val sickDays: Int = 0,
    val unpaidDays: Int = 0,
    /** Оплата сверхурочных без районного и северной (они входят в [district] и [north]) и сами минуты. */
    val overtime: Kop = Kop(0),
    val overtimeMinutes: Int = 0,
    /** Часть аванса, которая идёт в основную базу (оклад); остальное - районная база. */
    val advanceBase: Kop = Kop(0),
    /** Надбавка за дни вахты: без НДФЛ, в начисленное не входит, приходит со второй выплатой. */
    val watch: Kop = Kop(0),
    /** Премии месяца по названиям: сколько начислено по каждой (в сумме они дают [bonus]). */
    val bonusLines: List<BonusLine> = emptyList(),
    /** Работа в выходной: вдвое или обычной оплатой с отгулом (ст. 153 ТК). */
    val weekend: Kop = Kop(0),
) {
    val gross: Kop get() = base + bonus + overtime + weekend + district + north
    val ndfl: Kop get() = ndflMain + ndflDistrict

    /** Что месяц добавляет к основной годовой базе (оклад, премии, сверхурочные, выходные) и к районной. */
    val mainBase: Kop get() = base + bonus + overtime + weekend
    val districtBase: Kop get() = district + north
    val advanceNet: Kop get() = advanceGross - advanceNdfl

    /**
     * Вторая выплата по каждой базе: начислено минус выплаченный аванс, не ниже нуля. Если работа закончилась
     * раньше, чем начислено авансом, переплата не взыскивается (ст. 137 ТК): остаток переплаты пропадает.
     */
    val salaryMain: Kop get() = Kop(maxOf(0L, mainBase.v - advanceBase.v))
    val salaryDistrict: Kop get() = Kop(maxOf(0L, districtBase.v - (advanceGross.v - advanceBase.v)))
    val salaryGross: Kop get() = salaryMain + salaryDistrict

    /** Вторая выплата: начислено за вычетом аванса минус НДФЛ второй выплаты, не ниже нуля, плюс вахтовая надбавка. */
    val salaryNet: Kop get() = salaryGross - Kop(maxOf(0L, ndfl.v - advanceNdfl.v)) + watch
}

/** Отпускные (FIN-VACATION-PAY): средний дневной заработок × календарные дни, приходят за 3 дня до начала. */
data class VacationPay(val vacation: Vacation, val days: Int, val avgDaily: Kop, val gross: Kop, val ndfl: Kop, val date: Date) {
    val net: Kop get() = gross - ndfl
}

/**
 * Расчёт месяца по истории условий [history]. Если условия меняются в середине месяца, месяц делится на куски
 * по дням: каждый кусок считается по своим условиям (оклад × отработанные дни куска / рабочие дни всего месяца,
 * премии и надбавки по ставкам куска), куски складываются.
 *
 * [since] - день начала работы: дни до него не оплачиваются; [until] - считать только дни до этой даты (не включая её).
 * [rate] это ставка в час, если её нет в условиях на этот день; без ставки час считается от оклада и нормы часов
 * месяца. [watchDaily] это надбавка за день вахты, если её нет в условиях на этот день (ст. 302 ТК).
 * Ставка и надбавка берутся из условий, действующих на дату: история датированных условий не теряется.
 */
class Payroll(
    private val cal: ProductionCalendar,
    private val history: List<JobTerms>,
    private val since: Date? = null,
    private val until: Date? = null,
    private val sch: WorkSchedule = WorkSchedule(),
    private val rate: Kop = Kop(0),
    private val watchDaily: Kop = Kop(0),
) {
    constructor(cal: ProductionCalendar, terms: JobTerms) : this(cal, listOf(terms))

    /**
     * Листок за месяц [ym]. [vacations], [sick] и [unpaid] уменьшают отработанные дни (оклад, премии «за отработанное»,
     * районный коэффициент и северная уменьшаются пропорционально рабочим дням), [overtime] - оплата сверхурочных,
     * [ytdMain] и [ytdDistrict] - базы с начала года до этого месяца.
     */
    fun month(
        ym: YearMonth,
        vacations: List<Vacation> = emptyList(),
        ytdMain: Kop = Kop(0),
        ytdDistrict: Kop = Kop(0),
        sick: List<SickLeave> = emptyList(),
        unpaid: List<UnpaidLeave> = emptyList(),
        overtime: List<Overtime> = emptyList(),
        weekendWork: List<com.wolfpaw.consigliere.core.model.WeekendWork> = emptyList(),
    ): Payslip {
        val norm = maxOf(1, ym.dates().count { sch.scheduled(cal, it) }).toLong()
        // Норма часов по графику: шестидневка - 40-часовая неделя (7 часов в будни, 5 в субботу).
        val normHours = cal.normHours(ym, sch.mode == WorkMode.SIX)
        val days = ym.dates().filter { (since == null || it >= since) && (until == null || it < until) }
        fun onVacation(d: Date) = vacations.any { it.contains(d) }
        fun onSick(d: Date) = sick.any { it.contains(d) }
        fun onUnpaid(d: Date) = unpaid.any { it.contains(d) }
        fun worked(d: Date) = sch.scheduled(cal, d) && !onVacation(d) && !onSick(d) && !onUnpaid(d)
        val w = days.count { worked(it) }
        // Больничный и «без сохранения» в отпуске не считаются: за этот день оклад и так не платится.
        val sickDays = days.count { sch.scheduled(cal, it) && !onVacation(it) && onSick(it) }
        val unpaidDays = days.count { sch.scheduled(cal, it) && !onVacation(it) && !onSick(it) && onUnpaid(it) }
        // Работа в выходной (ст. 153 ТК): вдвое дневной или сменной ставки либо один раз с отгулом.
        // День после увольнения или до приёма не оплачивается: [days] уже обрезан по since и until.
        val weekendByTerms = LinkedHashMap<JobTerms, Long>()
        var weekendSum = 0L
        weekendWork.filter { it.date in days }.forEach { ww ->
            val t = termsAt(history, ww.date)
            val daily = weekendDaily(t, ym, normHours, norm)
            val amount = if (ww.pay == com.wolfpaw.consigliere.core.model.WeekendPay.DOUBLE) daily.v * 2 else daily.v
            weekendByTerms[t] = (weekendByTerms[t] ?: 0L) + amount
            weekendSum += amount
        }

        // Условия на 15-е задают аванс: день выплаты, доля или сумма. Условия на последний день месяца - день зарплаты.
        val tAdv = termsAt(history, ym.day(15))
        val tLast = termsAt(history, ym.last)
        val advByDays = tAdv.advanceFixed.v <= 0 && tAdv.advancePctBp.v <= 0

        var base = 0L
        var bonus = 0L
        var district = 0L
        var north = 0L
        var overtimeSum = 0L
        var overtimeMinutes = 0
        var advBase = 0L
        var advExtra = 0L
        var watchSum = 0L
        val pieces = ArrayList<Pair<JobTerms, Kop>>()
        val bonusLines = LinkedHashMap<String, BonusLine>()
        for ((t, ds) in days.groupBy { termsAt(history, it) }) {
            // Каждый кусок округляется до копейки отдельно.
            val part = if (sch.paidByHours) sch.pay(cal, t, ds.filter { worked(it) }, normHours, rateOf(t))
            else Kop(divRound(t.salary.v * ds.count { worked(it) }, norm))
            val due = t.bonuses.filter { it.guaranteed && it.due(ym) }
            // База «полный оклад»: делится по рабочим дням куска по производственному календарю, как оклад
            // (отпуск дни не уменьшает); весь месяц - полная премия.
            val calWork = ds.count { sch.scheduled(cal, it) }
            // При почасовой оплате оклада нет: полный оклад куска - начисление за все дни графика куска.
            val fullPart = if (sch.paidByHours) sch.pay(cal, t, ds.filter { sch.scheduled(cal, it) }, normHours, rateOf(t)) else Kop(0)
            fun bonusOf(b: Bonus): Kop = when {
                b.fixed.v > 0 -> {
                    val daysBase = if (b.onWorked) ds.count { worked(it) } else calWork
                    Kop(divRound(b.fixed.v * daysBase, norm))
                }
                b.onWorked -> part.of(b.bp)
                sch.paidByHours -> fullPart.of(b.bp)
                else -> Kop(divRound(t.salary.v * b.bp.v * calWork, 10_000L * norm))
            }
            // Сверхурочные только в рабочий день по графику вне отпуска, больничного и «без сохранения»
            // (ст. 152 ТК: работа сверх нормы в свой рабочий день; работа в выходной - отдельное правило).
            val ot = overtime.filter { o -> o.date in ds && worked(o.date) }
            val otSalary = if (sch.paidByHours) otSalaryFor(t, normHours) else t.salary
            val partOvertime = Kop(ot.sumOf { overtimePay(otSalary, it.minutes, normHours).v })
            val partBonus = Kop(due.sumOf { bonusOf(it).v })
            // Премия без коэффициентов в базу районного и северного не входит: 10 000 без коэффициентов дают
            // 78 000 вместо 81 600 при окладе 50 000, районном 20 и северной 16 процентах.
            // Работа в выходной входит в базу районного и северной: доплата 10 476,20 при 110 000
            // и надбавках 20 и 16 процентов даёт 3 771,43 сверху.
            val weekendPart = weekendByTerms[t] ?: 0L
            val coefBase = part + partOvertime + Kop(due.filter { it.withCoefficients }.sumOf { bonusOf(it).v } + weekendPart)
            due.forEach { b ->
                val was = bonusLines[b.name]?.amount?.v ?: 0L
                bonusLines[b.name] = BonusLine(b, Kop(was + bonusOf(b).v))
            }
            val partDistrict = coefBase.of(t.districtBp)
            val partNorth = coefBase.of(t.northBp)
            base += part.v
            if (sch.mode == WorkMode.WATCH) watchSum += watchOf(t).v * ds.count { worked(it) }
            bonus += partBonus.v
            overtimeSum += partOvertime.v
            overtimeMinutes += ot.sumOf { it.minutes }
            district += partDistrict.v
            north += partNorth.v
            pieces += t to Kop(part.v + partOvertime.v + partBonus.v + weekendPart + partDistrict.v + partNorth.v)
            // Аванс: оклад за отработанные дни 1–15 с районным коэффициентом и северной, без премии.
            if (advByDays) {
                val a = if (sch.paidByHours) sch.pay(cal, t, ds.filter { it.d <= 15 && worked(it) }, normHours, rateOf(t))
                else Kop(divRound(t.salary.v * ds.count { it.d <= 15 && worked(it) }, norm))
                advBase += a.v
                advExtra += a.of(t.districtBp).v + a.of(t.northBp).v
            }
        }
        // Аванс долей оклада или суммой: надбавки не добавляются. Если работа началась позже 15-го или все дни
        // до 16-го в отпуске без сохранения, аванса нет. При почасовой оплате доля берётся от начисления за весь
        // месяц по графику, а не от нулевого оклада.
        if (!advByDays) {
            advBase = when {
                days.none { it.d <= 15 && !onUnpaid(it) } -> 0L
                tAdv.advanceFixed.v > 0 -> tAdv.advanceFixed.v
                sch.paidByHours -> sch.pay(cal, tAdv, ym.dates().filter { sch.scheduled(cal, it) }, normHours, rateOf(tAdv)).of(tAdv.advancePctBp).v
                else -> tAdv.salary.of(tAdv.advancePctBp).v
            }
        }
        fun pay(d: Date, shift: Boolean) = if (shift) cal.shiftBack(d) else d

        /**
         * Дата второй выплаты за месяц [ym]. Обычно зарплата приходит в следующем месяце в свой день;
         * за декабрь она может прийти в декабре своим днём ([JobTerms.decSalaryDay], решение владельца 28.11).
         * Раньше первого рабочего дня выплата не приходит: до него человек ещё не работал.
         */
        fun salaryDateOf(): Date {
            val usual = ym.next().day(tLast.salaryDay)
            val own = tLast.decSalaryDay
            val wanted = if (own != null && ym.m == 12) ym.day(own) else usual
            val date = if (since != null && wanted < since) usual else wanted
            return pay(date, tLast.shiftPayday)
        }

        val wantedAdvance = pay(ym.day(tAdv.advanceDay), tAdv.shiftPayday)
        // До приёма человек ещё не работал: перенос на праздник не может датировать аванс раньше startedAt.
        val advanceDate = if (since != null && wantedAdvance < since) since else wantedAdvance
        // Работа закончилась раньше дня аванса (последний день - [until] минус один день): аванса нет, заработанное
        // приходит с зарплатой.
        if (until != null && advanceDate >= until) {
            advBase = 0L
            advExtra = 0L
        }
        // НДФЛ - при выплате аванса и по итогам месяца.
        val advNdfl = Ndfl.tax(ytdMain, Kop(advBase), Ndfl.MAIN) + Ndfl.tax(ytdDistrict, Kop(advExtra), Ndfl.DISTRICT)
        val ndflMain = Ndfl.tax(ytdMain, Kop(base + bonus + overtimeSum + weekendSum), Ndfl.MAIN)
        val ndflDistrict = Ndfl.tax(ytdDistrict, Kop(district + north), Ndfl.DISTRICT)

        return Payslip(
            ym = ym, normDays = norm.toInt(), workedDays = w, base = Kop(base), bonus = Kop(bonus), district = Kop(district),
            north = Kop(north), ndflMain = ndflMain, ndflDistrict = ndflDistrict,
            advanceGross = Kop(advBase + advExtra), advanceNdfl = advNdfl,
            advanceDate = advanceDate, salaryDate = salaryDateOf(),
            pieces = pieces, sickDays = sickDays, unpaidDays = unpaidDays, overtime = Kop(overtimeSum),
            overtimeMinutes = overtimeMinutes, advanceBase = Kop(advBase), watch = Kop(watchSum),
            bonusLines = bonusLines.values.toList(), weekend = Kop(weekendSum),
        )
    }

    /** Ставка в час куска: своя у условия на этот день, иначе переданная снаружи. */
    private fun rateOf(t: JobTerms): Kop = if (t.hourlyRate.v > 0L) t.hourlyRate else rate

    /**
     * Дневная оплата выхода в выходной. У окладника это оклад ÷ рабочие дни месяца.
     * У почасовика часы берутся из смены цикла или нормы дня графика, а не из нулевого оклада.
     * Праздничное удвоение здесь не применяется: его задаёт вид оплаты самого выхода.
     */
    private fun weekendDaily(t: JobTerms, ym: YearMonth, normHours: Int, norm: Long): Kop {
        if (!sch.paidByHours) return Kop(divRound(t.salary.v, norm))
        val hourly = rateOf(t)
        val minutes = if (sch.byCycle) {
            sch.cycle.shiftMinutes.toLong() * 10_000L
        } else {
            val six = sch.mode == WorkMode.SIX
            val anchor = ym.dates().firstOrNull {
                sch.scheduled(cal, it) && cal.dayHours(it, six) > 0 && (!six || it.dayOfWeek != 6)
            }
            val hours = anchor?.let { cal.dayHours(it, six) } ?: if (six) 7 else 8
            hours.toLong() * 60L * 10_000L
        }
        val minorUnits = if (hourly.v > 0L) hourly.v else t.salary.v
        val divisor = if (hourly.v > 0L) 600_000L else 600_000L * maxOf(1, normHours)
        return Kop(divRound(minorUnits * minutes, divisor))
    }

    /** Надбавка за день вахты куска: своя у условия на этот день, иначе переданная снаружи. */
    private fun watchOf(t: JobTerms): Kop = if (t.watchDaily.v > 0L) t.watchDaily else watchDaily

    /** Оклад, от которого считается часовая ставка сверхурочных: при почасовой оплате - ставка × норма часов месяца. */
    private fun otSalaryFor(t: JobTerms, normHours: Int): Kop =
        if (rateOf(t).v > 0L) Kop(rateOf(t).v * maxOf(1, normHours)) else t.salary

    /** Отпускные: средний дневной × оплачиваемые дни отпуска. [earnings12] это начислено за 12 месяцев до отпуска. */
    fun vacationPay(
        v: Vacation,
        earnings12: Kop,
        ytdMain: Kop = Kop(0),
        daysBefore: Int = 3,
        avgDaily: Kop? = null,
    ): VacationPay {
        // Нерабочие праздничные дни внутри отпуска не оплачиваются (ст. 112, 120 ТК): 1–14 мая 2026 это 12 дней.
        val days = v.paidDays(cal)
        val avg = avgDaily ?: Kop(divRound(earnings12.v * 10, 12L * 293))
        val gross = Kop(avg.v * days)
        val ndfl = Ndfl.tax(ytdMain, gross, Ndfl.MAIN)
        return VacationPay(v, days, avg, gross, ndfl, vacationDate(v, daysBefore))
    }

    /** Когда приходят отпускные: за [daysBefore] дней до начала отпуска, выходной или праздник - в рабочий день до него. */
    fun vacationDate(v: Vacation, daysBefore: Int = 3): Date =
        v.start.plusDays(-daysBefore.toLong()).let { if (termsAt(history, v.start).shiftPayday) cal.shiftBack(it) else it }
}

/** Условия на дату: последняя запись с from не позже даты; до первой записи действуют первые условия. */
fun termsAt(history: List<JobTerms>, d: Date): JobTerms =
    history.filter { it.from <= d }.maxByOrNull { it.from } ?: history.minByOrNull { it.from }
        ?: throw IllegalArgumentException("у работы нет ни одного условия")

/** Начислено за полный месяц: оклад плюс районный коэффициент и северная надбавка. */
fun JobTerms.fullMonthly(): Kop = salary + salary.of(districtBp) + salary.of(northBp)

/**
 * Расчёт по одной записи условий: короткая форма [Payroll] для месяца без истории условий.
 * [sch] это график, [rate] это ставка в час, [watchDaily] это надбавка за день вахты.
 */
fun payrollOf(
    cal: ProductionCalendar,
    terms: JobTerms,
    sch: WorkSchedule = WorkSchedule(),
    rate: Kop = Kop(0),
    watchDaily: Kop = Kop(0),
): Payroll = Payroll(cal, listOf(terms), sch = sch, rate = rate, watchDaily = watchDaily)
