package com.wolfpaw.consigliere.core.payroll

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.divRound
import com.wolfpaw.consigliere.core.model.Bonus
import com.wolfpaw.consigliere.core.model.Job
import com.wolfpaw.consigliere.core.model.JobId
import com.wolfpaw.consigliere.core.model.JobTerms
import com.wolfpaw.consigliere.core.model.SickLeave
import com.wolfpaw.consigliere.core.model.Vacation
import com.wolfpaw.consigliere.core.model.WorkMode
import com.wolfpaw.consigliere.core.model.of
import com.wolfpaw.consigliere.core.pct
import com.wolfpaw.consigliere.core.time.ProductionCalendar

/*
 * Зарплата как подсистема (FIN-SALARY, FIN-ADVANCE-NDFL, FIN-NDFL-YEAR, FIN-NDFL-YEAR-TOPUP, FIN-VACATION-PAY,
 * FIN-SICK, FIN-OVERSTRIKE): листки по месяцам, выплаты по датам, годовые базы НДФЛ и средний заработок.
 * Дни среднего заработка считаются точной дробью (решение владельца 12.12, `B-488`): общий знаменатель
 * 28 × 29 × 30 × 31 делится на дни любого месяца, поэтому 29,3 × отработанные / дни месяца не округляется.
 *
 * Годовой НДФЛ считается по дате выплаты (ст. 223 п. 2 НК): каждая выплата облагается с накопленной базы года,
 * а не с собственного прироста. Поэтому без книги, которая знает все выплаты года по порядку, листок посчитать нельзя.
 */
private const val COMMON_MONTH_DAYS = 755_160L

class PayrollBook(
    val cal: ProductionCalendar,
    val startMonth: YearMonth,
    val jobs: List<Job>,
    /** Заработок за 12 месяцев до отпуска, введённый человеком вручную: он важнее расчёта. */
    val manualEarnings12: Map<JobId, Kop> = emptyMap(),
) {
    // ---------- листки и выплаты ----------

    private fun payroll(job: Job, ym: YearMonth): Payroll {
        val schedule = job.scheduleOn(ym.first)
        return Payroll(
            cal, job.terms, job.startedAt, job.endedOn?.plusDays(1),
            sch = WorkSchedule(schedule.mode, schedule.hourly, schedule.cycle),
        )
    }

    /** Отпуска, за которыми приходят отпускные: начавшийся после последнего рабочего дня отбрасывается, идущий обрезается по него. */
    private fun vacationsOf(job: Job): List<Vacation> {
        val e = job.endedOn ?: return job.vacations
        return job.vacations.filter { it.start <= e }.map { if (it.end > e) Vacation(it.start, e) else it }
    }

    /** Больничные, по которым приходит пособие: так же обрезаются по последний рабочий день. */
    private fun sickOf(job: Job): List<SickLeave> {
        val e = job.endedOn ?: return job.sick
        return job.sick.filter { it.start <= e }.map { if (it.end > e) SickLeave(it.start, e) else it }
    }

    private val rawSlips = HashMap<Pair<JobId, YearMonth>, Payslip>()

    /**
     * Листок без годового НДФЛ (налог считается с нуля): начислено и даты те же, что в [slip].
     * Нужен для сумм и дат и для того, чтобы расчёт годового налога не ходил по кругу.
     */
    fun rawSlip(job: Job, ym: YearMonth): Payslip = rawSlips.getOrPut(job.id to ym) {
        val s = payroll(job, ym).month(ym, job.vacations, sick = job.sick, unpaid = job.unpaid, overtime = job.overtime, weekendWork = job.weekendWork)
        val end = job.endedOn
        // Окончательный расчёт (ст. 140 ТК): если день зарплаты позже последнего рабочего дня, деньги приходят в него.
        if (end != null && s.salaryDate > end) s.copy(salaryDate = end) else s
    }

    /**
     * Листок месяца с НДФЛ по накопленной годовой базе (FIN-NDFL-YEAR). Аванс и вторая часть зарплаты - две выплаты
     * в свои даты: каждая облагается с базы на день выплаты, зарплата за декабрь, выплаченная в январе,
     * идёт в базу нового года.
     */
    fun slip(job: Job, ym: YearMonth): Payslip {
        val s = rawSlip(job, ym)
        val adv = yearTax(job, s.advanceDate.y).tax["adv:$ym"] ?: NO_TAX
        val sal = yearTax(job, s.salaryDate.y).tax["sal:$ym"] ?: NO_TAX
        return s.copy(ndflMain = adv.main + sal.main, ndflDistrict = adv.district + sal.district, advanceNdfl = adv.main + adv.district)
    }

    /**
     * Выплаты работы, которые приходят в месяце [ym]: аванс, вторая часть зарплаты, разовая премия, отпускные,
     * больничные (часть работодателя и часть СФР). Суммы - до удержаний: начислено и НДФЛ каждой выплаты.
     */
    fun payments(job: Job, ym: YearMonth): List<JobPay> {
        val out = ArrayList<JobPay>()
        val start = job.startedAt
        val end = job.endedOn
        // Следующий месяц нужен для аванса, перенесённого на конец этого месяца.
        for (x in listOf(ym.prev().prev(), ym.prev(), ym, ym.next())) {
            if (start != null && x.last < start) continue
            if (end != null && x.first > end) continue
            val p = slip(job, x)
            if (p.salaryDate.ym == ym) {
                out += JobPay(p.salaryDate, "Зарплата за ${monthName(x)}", "salary:${job.id}:$x", p.salaryGross + p.watch, Kop(maxOf(0L, p.ndfl.v - p.advanceNdfl.v)), x)
            }
            if (p.advanceDate.ym == ym) out += JobPay(p.advanceDate, "Аванс за ${monthName(x)}", "advance:${job.id}:$x", p.advanceGross, p.advanceNdfl, x)
        }
        onceBonuses(job).filter { it.date.ym == ym }.forEach { o ->
            val t = onceTax(job, o)
            out += JobPay(o.date, "Премия «${o.bonus.name}»", onceRef(job, o), o.gross, t.main + t.district, o.date.ym)
        }
        vacationPays(job).filter { it.date.ym == ym }.forEach {
            out += JobPay(it.date, "Отпускные", "vacation:${job.id}:${it.vacation.start}", it.gross, it.ndfl, it.vacation.start.ym)
        }
        sickPays(job).forEach { p ->
            val ref = "sick:${job.id}:${p.leave.start}"
            if (p.employerDate.ym == ym) out += JobPay(p.employerDate, "Больничный, работодатель", ref, p.employerGross, p.employerNdfl, p.leave.start.ym)
            if (p.sfrDays > 0 && p.sfrDate.ym == ym) out += JobPay(p.sfrDate, "Больничный, СФР", "$ref:sfr", p.sfrGross, p.sfrNdfl, p.leave.start.ym)
        }
        return out.sortedWith(compareBy<JobPay>({ it.date }, { it.ref }))
    }

    /** Все выплаты работы в месяцах [from]–[to] по порядку дат: для ленты доходов и проверок. */
    fun payments(job: Job, from: YearMonth, to: YearMonth): List<JobPay> {
        val out = ArrayList<JobPay>()
        var m = from
        while (m <= to) {
            out += payments(job, m)
            m = m.next()
        }
        return out.sortedWith(compareBy<JobPay>({ it.date }, { it.ref }))
    }

    /** Доходы месяца по всем работам: суммы на руки (начислено минус НДФЛ). */
    fun incomes(ym: YearMonth): List<Income> {
        val two = jobs.size > 1
        return jobs.flatMap { job ->
            val tag = if (two) " · ${job.name}" else ""
            payments(job, ym).map { Income(it.date, it.title + tag, it.net, it.ref) }
        }.sortedBy { it.date }
    }

    // ---------- разовые премии ----------

    /** Разовая премия: выплата в свою дату, [main] в основную базу НДФЛ, [district] - районная надбавка к ней. */
    class OncePay(val bonus: Bonus, val date: Date, val main: Kop, val district: Kop) {
        val key: String get() = "bonus:${bonus.name}:$date"
        val gross: Kop get() = main + district
    }

    /**
     * Разовые премии работы: суммой, с датой выплаты, гарантированные. Выплата идёт, если в условиях на её дату
     * премия есть, а работа на эту дату идёт: до «Работаю с» и после последнего рабочего дня премия не приходит.
     * Районный коэффициент и северная - по ставкам на дату выплаты. Процент у разовой премии не считается
     * (правило владельцем не утверждено).
     */
    fun onceBonuses(job: Job): List<OncePay> =
        job.terms.flatMap { t -> t.bonuses.filter { it.payDate != null && it.guaranteed && it.fixed.v > 0 } }
            .distinctBy { it.name to it.payDate }
            .mapNotNull { b ->
                val d = b.payDate ?: return@mapNotNull null
                val t = termsAt(job.terms, d)
                val tb = t.bonuses.firstOrNull { it.name == b.name && it.payDate == d && it.guaranteed && it.fixed.v > 0 }
                    ?: return@mapNotNull null
                if (job.startedAt?.let { d < it } == true || job.endedOn?.let { d > it } == true) return@mapNotNull null
                val extra = tb.fixed.of(t.districtBp) + tb.fixed.of(t.northBp)
                // Дата выплаты на выходной - накануне в рабочий день, как зарплата (ст. 136 ТК), если включён перенос.
                OncePay(tb, if (t.shiftPayday) cal.shiftBack(d) else d, tb.fixed, extra)
            }.sortedWith(compareBy<OncePay>({ it.date }, { it.bonus.name }))

    fun onceRef(job: Job, o: OncePay) = "bonus:${job.id}:${o.date}:${o.bonus.name}"

    fun onceTax(job: Job, o: OncePay): PayTax = yearTax(job, o.date.y).tax[o.key] ?: NO_TAX

    // ---------- годовой НДФЛ ----------

    /** Базы с начала года до первой и после последней выплаты месяца: для пояснения «как посчитан НДФЛ». */
    data class NdflYear(val mainFrom: Kop, val mainTo: Kop, val districtFrom: Kop, val districtTo: Kop)

    /**
     * Накопленная с 1 января база до первой и после последней выплаты месяца [ym] (аванс и вторая часть зарплаты).
     * Выплаты других видов между ними (отпускные) в базу входят.
     */
    fun ndflYear(job: Job, ym: YearMonth): NdflYear {
        val s = rawSlip(job, ym)
        val adv = yearTax(job, s.advanceDate.y).tax["adv:$ym"] ?: NO_TAX
        val sal = yearTax(job, s.salaryDate.y).tax["sal:$ym"] ?: NO_TAX
        val sameYear = s.advanceDate.y == s.salaryDate.y
        return NdflYear(
            if (sameYear) adv.fromMain else sal.fromMain, sal.toMain,
            if (sameYear) adv.fromDistrict else sal.fromDistrict, sal.toDistrict,
        )
    }

    /** НДФЛ одной выплаты по обеим базам и обе базы с начала года до выплаты и после неё. */
    class PayTax(val main: Kop, val district: Kop, val fromMain: Kop, val fromDistrict: Kop, val toMain: Kop, val toDistrict: Kop)

    private fun PayTax.plus(o: PayTax) = PayTax(
        main + o.main, district + o.district, fromMain, fromDistrict, toMain, toDistrict,
    )

    private val NO_TAX = PayTax(Kop(0), Kop(0), Kop(0), Kop(0), Kop(0), Kop(0))

    /** НДФЛ всех выплат года по ключам и итоги года: базы и удержанное. */
    class YearTax(
        val job: Job,
        val tax: Map<String, PayTax>,
        val mainBase: Kop,
        val districtBase: Kop,
        val withheld: Kop,
    )

    private class BasePay(val key: String, val date: Date, val order: Int, val main: Kop, val district: Kop)

    private val yearTaxes = HashMap<Pair<JobId, Int>, YearTax>()

    fun yearTax(job: Job, y: Int): YearTax = yearTaxes[job.id to y] ?: buildYearTax(job, y).also { yearTaxes[job.id to y] = it }

    /** База с 1 января до начала учёта: работа, начатая с начала учёта или позже, её не имеет; январь - тоже. */
    private fun manualBase(job: Job): Pair<Kop, Kop> {
        val s = job.startedAt
        if ((s != null && s >= startMonth.first) || startMonth.m == 1) return Kop(0) to Kop(0)
        return job.baseMain to job.baseDistrict
    }

    /**
     * Все выплаты работы в году [y] одним списком по дате (ст. 223 п. 2 НК): аванс, вторая часть зарплаты
     * (за декабрь прошлого года приходит в январе), отпускные, часть больничного работодателя, разовые премии.
     * В один день сначала зарплата, потом аванс, отпускные, больничный, последней - разовая премия.
     * База растёт с 1 января с нуля, в год начала учёта начинается с введённой [Job.baseMain] и [Job.baseDistrict].
     */
    private fun buildYearTax(job: Job, y: Int): YearTax {
        val pays = ArrayList<BasePay>()
        var m = YearMonth(y - 1, 12)
        // Январь следующего года нужен для аванса, выплаченного в декабре этого года.
        val last = YearMonth(y, 12).next()
        while (m <= last) {
            val s = rawSlip(job, m)
            if (s.advanceDate.y == y) pays += BasePay("adv:$m", s.advanceDate, 1, s.advanceBase, s.advanceGross - s.advanceBase)
            if (s.salaryDate.y == y) pays += BasePay("sal:$m", s.salaryDate, 0, s.salaryMain, s.salaryDistrict)
            m = m.next()
        }
        rawVacationPays(job).filter { it.date.y == y }.forEach { pays += BasePay("vac:${it.vacation.start}", it.date, 2, it.gross, Kop(0)) }
        rawSickPays(job).filter { it.employerDate.y == y }.forEach { pays += BasePay("sick:${it.leave.start}", it.employerDate, 3, it.employerGross, Kop(0)) }
        onceBonuses(job).filter { it.date.y == y }.forEach { pays += BasePay(it.key, it.date, 7, it.main, it.district) }
        pays.sortWith(compareBy<BasePay>({ it.date }, { it.order }))

        val startYear = y == startMonth.y
        val (manualMain, manualDistrict) = if (startYear) manualBase(job) else Kop(0) to Kop(0)
        val before = if (startYear) pays.count { it.date < startMonth.first } else 0
        val tax = HashMap<String, PayTax>()
        fun put(p: BasePay, main: Kop, district: Kop) {
            tax[p.key] = PayTax(
                Ndfl.tax(main, p.main, Ndfl.MAIN), Ndfl.tax(district, p.district, Ndfl.DISTRICT),
                main, district, main + p.main, district + p.district,
            )
        }
        // С начала учёта: от введённой базы вперёд.
        var main = manualMain
        var district = manualDistrict
        for (i in before until pays.size) {
            put(pays[i], main, district)
            main += pays[i].main
            district += pays[i].district
        }
        // Итоги года: введённая база плюс всё, что выплачено с начала учёта.
        val yearMain = main
        val yearDistrict = district
        // До начала учёта: от введённой базы назад, не ниже нуля.
        main = manualMain
        district = manualDistrict
        for (i in before - 1 downTo 0) {
            main = Kop(maxOf(0L, main.v - pays[i].main.v))
            district = Kop(maxOf(0L, district.v - pays[i].district.v))
            put(pays[i], main, district)
        }
        val withheld = Kop(tax.values.sumOf { (it.main + it.district).v })
        return YearTax(job, tax, yearMain, yearDistrict, withheld)
    }

    /**
     * Доплата НДФЛ за год [y] при нескольких работах (FIN-NDFL-YEAR-TOPUP): каждый работодатель считал шкалу только
     * по своим выплатам, приложение считает налог с общего годового дохода и ставит разницу плановой тратой
     * 1 декабря следующего года. null - доплаты нет.
     */
    fun topup(y: Int): Ndfl.YearTopup? {
        if (jobs.isEmpty()) return null
        val taxes = jobs.map { yearTax(it, y) }
        val t = Ndfl.topup(y, taxes.map { it.mainBase }, taxes.map { it.districtBase }, taxes.map { it.withheld })
        return if (t.amount.v > 0) t else null
    }

    // ---------- отпускные (FIN-VACATION-PAY) ----------

    /** Из какого правила взят средний дневной заработок. */
    enum class AvgBasis { MANUAL, PERIOD, MONTH, SALARY }

    /** Отпускные с НДФЛ по накопленной годовой базе на день выплаты. */
    fun vacationPays(job: Job): List<VacationPay> = vacationsOf(job).map { v ->
        val p = payroll(job, v.start.ym).vacationPay(v, earnings12(job, v), avgDaily = avgDaily(job, v))
        yearTax(job, p.date.y).tax["vac:${v.start}"]?.let { p.copy(ndfl = it.main) } ?: p
    }

    private fun rawVacationPays(job: Job): List<VacationPay> = vacationsOf(job).map { v ->
        payroll(job, v.start.ym).vacationPay(v, earnings12(job, v), avgDaily = avgDaily(job, v))
    }

    /** Средний дневной заработок для отпускных (ст. 139 ТК, ПП 922). */
    fun avgDaily(job: Job, v: Vacation): Kop = average(job, v).first

    fun avgBasis(job: Job, v: Vacation): AvgBasis = average(job, v).second

    /**
     * Средний дневной заработок (ст. 139 ТК, ПП 922). Порядок:
     * 1. Заработок за 12 месяцев введён вручную - по нему.
     * 2. Иначе свои начисления за 12 месяцев до месяца отпуска: начислено ÷ (29,3 × полные месяцы + 29,3 ×
     *    отработанные календарные дни / дни месяца). Месяцы до начала работы не берутся, в месяце начала
     *    считаются дни с этой даты; дни другого отпуска, больничного и «без сохранения» исключаются (п. 5).
     *    Повышение «для всех» умножает начисленное до него (п. 16).
     * 3. Нет заработка в расчётном периоде - по заработку за отработанные дни месяца начала отпуска (п. 8).
     * 4. И его нет - от оклада на начало отпуска с районным и северной ÷ 29,3 (п. 9). Средний не бывает нулём.
     */
    private fun average(job: Job, v: Vacation): Pair<Kop, AvgBasis> {
        manualEarnings12[job.id]?.takeIf { it.v > 0 }?.let {
            return Kop(divRound(it.v * 10, 12L * 293)) to AvgBasis.MANUAL
        }
        val months = generateSequence(v.start.ym.prev()) { it.prev() }.take(12).toList()
        var earned = 0L
        var dayNum = 0L
        val start = job.startedAt
        for (m in months) {
            if (start != null && m < start.ym) continue
            earned += earnedFor(job, m, v).v
            val counted = m.dates().count { d -> (start == null || d >= start) && !otherLeave(job, d, v) }
            dayNum += 2930L * counted * (COMMON_MONTH_DAYS / m.days)
        }
        if (earned > 0 && dayNum > 0) return Kop(divRound(earned * 100 * COMMON_MONTH_DAYS, dayNum)) to AvgBasis.PERIOD
        // П. 8: дни месяца отпуска до его начала, отработанные на самом деле.
        val m = v.start.ym
        val worked = m.dates().count { d -> d < v.start && (start == null || d >= start) && !otherLeave(job, d, v) }
        val schedule = job.scheduleOn(m.first)
        val pay = Payroll(
            cal, job.terms, job.startedAt, v.start,
            sch = WorkSchedule(schedule.mode, schedule.hourly, schedule.cycle),
        ).month(m, job.vacations, sick = job.sick, unpaid = job.unpaid, overtime = job.overtime, weekendWork = job.weekendWork).gross
        if (pay.v > 0 && worked > 0) {
            val dayNum = 2930L * worked * (COMMON_MONTH_DAYS / m.days)
            return Kop(divRound(pay.v * 100 * COMMON_MONTH_DAYS, dayNum)) to AvgBasis.MONTH
        }
        // П. 9: от оклада на начало отпуска с районным коэффициентом и северной надбавкой.
        return Kop(divRound(termsAt(job.terms, v.start).fullMonthly().v * 10, 293L)) to AvgBasis.SALARY
    }

    /** День занят другим отпуском, больничным или «без сохранения»: такие дни из расчётного периода исключаются. */
    private fun otherLeave(job: Job, d: Date, v: Vacation) =
        job.vacations.any { it.start != v.start && it.contains(d) } || job.sick.any { it.contains(d) } || job.unpaid.any { it.contains(d) }

    /** Начислено за месяц для среднего заработка: куски до повышения «для всех» умножены на коэффициент (п. 16). */
    private fun earnedFor(job: Job, m: YearMonth, v: Vacation): Kop {
        val s = rawSlip(job, m)
        if (job.terms.none { it.raiseForAll }) return s.gross
        val hist = job.terms.sortedBy { it.from }
        return Kop(s.pieces.sumOf { (t, g) -> raisedForAverage(hist, hist.indexOf(t), g, v.start).v })
    }

    /** Начислено за 12 месяцев до отпуска: для показа в листе отпускных. */
    fun earnings12(job: Job, v: Vacation): Kop {
        manualEarnings12[job.id]?.takeIf { it.v > 0 }?.let { return it }
        return Kop(generateSequence(v.start.ym.prev()) { it.prev() }.take(12).sumOf { earnedFor(job, it, v).v })
    }

    // ---------- больничный (FIN-SICK) ----------

    /**
     * Заработок за два календарных года перед годом начала болезни. Год введён вручную ([Job.earningsByYear]) -
     * берётся он; иначе начислено по расчётам приложения за месяцы года (месяцы до «Работаю с» не берутся)
     * плюс отпускные, выплаченные в этом году.
     */
    fun sickYears(job: Job, leave: SickLeave): List<SickYear> = listOf(leave.start.y - 2, leave.start.y - 1).map { yearEarnings(job, it) }

    private fun yearEarnings(job: Job, y: Int): SickYear {
        val manual = job.earningsByYear[y]
        if (manual != null) return SickYear(y, manual, SickRules.limit(y), manual = true, months = 12)
        val start = job.startedAt
        val ms = (1..12).map { YearMonth(y, it) }.filter { start == null || it.last >= start }
        val earned = Kop(ms.sumOf { rawSlip(job, it).gross.v }) +
            Kop(rawVacationPays(job).filter { it.date.y == y }.sumOf { it.gross.v })
        return SickYear(y, earned, SickRules.limit(y), manual = false, months = ms.size)
    }

    /** Ближайшая после [after] выплата работодателя: аванс или зарплата, с переносом на рабочий день. */
    fun employerPayday(job: Job, after: Date): Date {
        val all = listOf(after.ym.prev(), after.ym, after.ym.next()).flatMap { x ->
            val s = rawSlip(job, x)
            listOf(s.advanceDate, s.salaryDate)
        }
        return all.filter { it > after }.minOrNull() ?: after.plusDays(1)
    }

    private fun rawSickPay(job: Job, leave: SickLeave): SickPay {
        var sfr = leave.end
        var n = 0
        // 10 рабочих дней по производственному календарю после закрытия больничного, только вперёд.
        while (n < 10) {
            sfr = sfr.plusDays(1)
            if (cal.isWorkday(sfr)) n++
        }
        val t = termsAt(job.terms, leave.start)
        return Sick.pay(leave, sickYears(job, leave), t.districtBp, job.seniorityMonths, employerPayday(job, leave.end), sfr)
    }

    private fun rawSickPays(job: Job): List<SickPay> = sickOf(job).map { rawSickPay(job, it) }

    /** Пособие: часть работодателя входит в основную базу года, часть СФР - 13% с выплаты в целых рублях. */
    fun sickPay(job: Job, leave: SickLeave): SickPay = withYearTax(job, rawSickPay(job, leave))

    fun sickPays(job: Job): List<SickPay> = rawSickPays(job).map { withYearTax(job, it) }

    private fun withYearTax(job: Job, p: SickPay): SickPay =
        yearTax(job, p.employerDate.y).tax["sick:${p.leave.start}"]?.let { p.copy(employerNdfl = it.main) } ?: p

    companion object {
        private val MONTHS = listOf(
            "январь", "февраль", "март", "апрель", "май", "июнь",
            "июль", "август", "сентябрь", "октябрь", "ноябрь", "декабрь",
        )

        /** «ноябрь» - для подписей выплат: «Зарплата за ноябрь». */
        fun monthName(ym: YearMonth): String = MONTHS[ym.m - 1]
    }
}

/** Выплата работы: начислено, НДФЛ и что осталось на руки. */
data class JobPay(val date: Date, val title: String, val ref: String, val gross: Kop, val ndfl: Kop, val period: YearMonth) {
    val net: Kop get() = gross - ndfl
}

/** Доход месяца: одна строка ленты доходов. */
data class Income(val date: Date, val title: String, val amount: Kop, val ref: String)
