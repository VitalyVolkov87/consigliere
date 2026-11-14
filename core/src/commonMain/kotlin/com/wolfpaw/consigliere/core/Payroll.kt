package com.wolfpaw.consigliere.core

/**
 * Премия (FIN-BONUS). Размер: процент [bp] или сумма [fixed] (если больше 0, процент не используется).
 * Срок: [payDate] — разовая премия, выплата в эту дату отдельно от зарплаты; иначе по [months] с зарплатой за месяц начисления.
 */
data class Bonus(
    val name: String,
    val bp: Int,
    /** Негарантированная премия не тратится заранее: в план не входит, пришедшая — распределяется по лесенке. */
    val guaranteed: Boolean = true,
    /** Начисляются ли на премию районный коэффициент и северная надбавка. */
    val withCoefficients: Boolean = true,
    /** Месяцы начисления (1–12); пусто — каждый месяц. Квартальная — 3, 6, 9, 12 (или со сдвигом: 1, 4, 7, 10). */
    val months: List<Int> = emptyList(),
    /** База процента: true — оклад за отработанные дни, false — полный оклад. */
    val onWorked: Boolean = true,
    /** Сумма до НДФЛ; 0 — премия процентом от оклада. */
    val fixed: Kop = 0,
    /** Разовая премия: дата выплаты. Месяцы [months] тогда не используются, в зарплату она не входит. */
    val payDate: Date? = null,
) {
    /** Начисляется ли премия с зарплатой за месяц [ym]: разовая нет, она выплачивается в свою дату. */
    fun due(ym: YearMonth) = payDate == null && (months.isEmpty() || ym.m in months)
}

/** Премия в расчётном листке: [amount] — начислено по ней за месяц без районного и северной (они в листке отдельно). */
data class BonusLine(val bonus: Bonus, val amount: Kop)

/** Условия одной работы по найму на дату [from] (история условий — список таких записей). */
data class JobTerms(
    val from: Date,
    val salary: Kop,
    val bonuses: List<Bonus> = emptyList(),
    /** Районный коэффициент как надбавка: 1,2 → 2000 bp. */
    val districtBp: Int = 0,
    /** Северная надбавка: 16% → 1600 bp. */
    val northBp: Int = 0,
    val advanceDay: Int = 25,
    /** Зарплата за месяц — в этот день следующего месяца. */
    val salaryDay: Int = 10,
    /** FIN-PAYDAY-SHIFT: выплата в выходной или праздник — в рабочий день до него. Настройка, по умолчанию да. */
    val shiftPayday: Boolean = true,
    /** Аванс как доля оклада (bp) или фиксированная сумма; оба 0 — оплата дней 1–15. */
    val advancePctBp: Int = 0,
    val advanceFixed: Kop = 0,
    /**
     * Повышение оклада в этой записи действует для всех сотрудников (организации или подразделения): тогда средний
     * заработок для отпускных повышается на коэффициент (ПП № 922, п. 16). «Индексация» ставит true.
     */
    val raiseForAll: Boolean = false,
    /**
     * День, когда запись введена задним числом (дата [from] раньше этого дня; задача №28). Выплаты, которые пришли не позже
     * этого дня, остались как были: разницу движок ([Engine]) приносит строкой «Перерасчёт» с первой зарплатой после дня ввода.
     * null — запись введена вовремя (или исправляет прошлое): выплаты считаются по ней целиком.
     */
    val enteredOn: Date? = null,
    /** Ставка в час при почасовой оплате ([Job.hourly]); оклад тогда не используется (задача №15). */
    val hourlyRate: Kop = 0,
    /** Вахта: надбавка за каждый день на вахте, без НДФЛ, приходит со второй выплатой. */
    val watchDaily: Kop = 0,
)

/** Условия на дату: последняя запись с from ≤ даты; до первой записи действуют первые условия. */
fun termsAt(history: List<JobTerms>, d: Date): JobTerms =
    history.filter { it.from <= d }.maxByOrNull { it.from } ?: history.minBy { it.from }

/** Отпуск: календарные дни с [start] по [end] включительно. */
data class Vacation(val start: Date, val end: Date) {
    fun contains(d: Date) = d >= start && d <= end
}

/**
 * НДФЛ (FIN-ADVANCE-NDFL, FIN-NDFL-YEAR).
 * Две базы с 2025 года: основная (оклад, премии, отпускные, часть больничного работодателя) — 13/15/18/20/22% по порогам
 * 2,4/5/20/50 млн; районная (районный коэффициент и северная надбавка) — 13% до 5 млн и 15% выше.
 * НДФЛ выплаты = налог с накопленной базы после выплаты, округлённый до рубля, минус удержанное раньше с этой базы в этом году.
 * Накопленную базу и порядок выплат ведёт [Engine].
 */
object Ndfl {
    val MAIN = listOf(rub(2_400_000) to 1300, rub(5_000_000) to 1500, rub(20_000_000) to 1800, rub(50_000_000) to 2000, Long.MAX_VALUE to 2200)
    val DISTRICT = listOf(rub(5_000_000) to 1300, Long.MAX_VALUE to 1500)
    /** Ставка НДФЛ с части больничного, которую платит СФР: отдельный налоговый агент, 13% с каждой выплаты. */
    const val SFR_BP = 1300

    /** Налог с накопленной базы [base] по шкале, в целых рублях (п. 6 ст. 52 НК: одно округление, без промежуточного до копейки). */
    private fun cumulative(base: Kop, scale: List<Pair<Kop, Int>>): Kop {
        var at = 0L; var t = 0L
        for ((hi, bp) in scale) {
            if (base <= at) break
            val part = minOf(base, hi) - at
            t += part * bp
            at += part
        }
        return divRound(t, 1_000_000) * 100
    }

    /**
     * НДФЛ выплаты [amount], если с начала года по этой базе уже накоплено [ytd]: налог с базы после выплаты, округлённый до рубля,
     * минус налог с базы до неё (то есть минус удержанное раньше: каждая выплата удерживает ровно эту разницу).
     */
    fun tax(ytd: Kop, amount: Kop, scale: List<Pair<Kop, Int>>): Kop {
        val before = maxOf(0L, ytd)
        return cumulative(maxOf(0L, before + amount), scale) - cumulative(before, scale)
    }

    /** Ставки (bp), по которым облагается база от [from] до [to]: по одной на каждую затронутую ступень шкалы. */
    fun rates(from: Kop, to: Kop, scale: List<Pair<Kop, Int>>): List<Int> {
        val lo = maxOf(0L, from); val hi = maxOf(lo, to)
        var at = 0L
        val out = ArrayList<Int>()
        for ((top, bp) in scale) {
            if ((hi > at && lo < top) || (hi == lo && lo >= at && lo < top)) out += bp
            at = top
        }
        return out
    }

    /** Пороги шкалы, которые база прошла между [from] и [to] (строго внутри): для пояснения «порог пройден». */
    fun crossed(from: Kop, to: Kop, scale: List<Pair<Kop, Int>>): List<Kop> = scale.map { it.first }.filter { it < Long.MAX_VALUE && from < it && to > it }

    /** НДФЛ с выплаты СФР: 13% в целых рублях, база работы не нужна. */
    fun sfr(amount: Kop): Kop = toWholeRub(pct(amount, SFR_BP))

    /** Ставка выше 13% хотя бы по одной базе — значит, при нескольких работах будет доплата. */
    fun yearTax(main: Kop, district: Kop): Kop = tax(0, main, MAIN) + tax(0, district, DISTRICT)
}

/** Расчётный листок за месяц: начисления, НДФЛ двумя базами, аванс и вторая выплата. */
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
    /** Оплата сверхурочных без районного и северных (они входят в [district] и [north]) и сами минуты. */
    val overtime: Kop = 0,
    val overtimeMinutes: Int = 0,
    /** Часть аванса, которая идёт в основную базу (оклад); остальное — районная база. */
    val advanceBase: Kop = 0,
    /** Надбавка за дни вахты: без НДФЛ, в начислено не входит, приходит со второй выплатой. */
    val watch: Kop = 0,
    /** Премии месяца по названиям: сколько начислено по каждой (в сумме они дают [bonus]). */
    val bonusLines: List<BonusLine> = emptyList(),
) {
    val gross: Kop get() = base + bonus + overtime + district + north
    val ndfl: Kop get() = ndflMain + ndflDistrict
    /** Что месяц добавляет к основной годовой базе (оклад, премии, сверхурочные) и к районной (районный коэффициент и северная надбавка). */
    val mainBase: Kop get() = base + bonus + overtime
    val districtBase: Kop get() = district + north
    val advanceNet: Kop get() = advanceGross - advanceNdfl
    /**
     * Вторая выплата до НДФЛ: начислено минус выплаченный аванс, по каждой базе не ниже 0. Если работа закончилась раньше, чем
     * начислено авансом, переплата не взыскивается (ст. 137 ТК): зарплата за месяц нулевая, остаток переплаты пропадает.
     */
    val salaryMain: Kop get() = maxOf(0L, mainBase - advanceBase)
    val salaryDistrict: Kop get() = maxOf(0L, districtBase - (advanceGross - advanceBase))
    val salaryGross: Kop get() = salaryMain + salaryDistrict
    /** Вторая выплата: начислено за вычетом аванса − НДФЛ второй выплаты, не ниже 0; плюс вахтовая надбавка (без НДФЛ, №15). */
    val salaryNet: Kop get() = salaryGross - maxOf(0L, ndfl - advanceNdfl) + watch
}

/** Отпускные (FIN-VACATION-PAY): средний дневной заработок × календарные дни, приходят за 3 дня до начала. */
data class VacationPay(val vacation: Vacation, val days: Int, val avgDaily: Kop, val gross: Kop, val ndfl: Kop, val date: Date) {
    val net: Kop get() = gross - ndfl
}

/**
 * Расчёт месяца по истории условий [history]. Если условия меняются в середине месяца, месяц делится на куски по дням:
 * каждый кусок считается по своим условиям (оклад × отработанные дни куска / рабочие дни всего месяца,
 * премии и надбавки по ставкам куска), куски складываются. [since] — день начала работы: дни до него не оплачиваются;
 * [until] — считать только дни до этой даты (не включая её).
 */
class Payroll(private val cal: ProductionCalendar, private val history: List<JobTerms>, private val since: Date? = null, private val until: Date? = null,
              private val sch: WorkSchedule = WorkSchedule()) {

    constructor(cal: ProductionCalendar, terms: JobTerms, sch: WorkSchedule = WorkSchedule()) : this(cal, listOf(terms), sch = sch)

    /**
     * Месяц: [vacations], [sick] и [unpaid] уменьшают отработанные дни (оклад, премии «за отработанное», районный и северные
     * уменьшаются пропорционально рабочим дням); [overtime] — оплата сверхурочных; [ytdMain]/[ytdDistrict] — базы с начала года до этого месяца.
     */
    fun month(
        ym: YearMonth, vacations: List<Vacation> = emptyList(), ytdMain: Kop = 0, ytdDistrict: Kop = 0,
        sick: List<SickLeave> = emptyList(), unpaid: List<UnpaidLeave> = emptyList(), overtime: List<Overtime> = emptyList(),
    ): Payslip {
        val norm = maxOf(1, ym.dates().count { sch.scheduled(cal, it) }).toLong()
        // Норма часов по графику: шестидневка — 40-часовая неделя (7 часов в будни, 5 в субботу).
        val normHours = cal.normHours(ym, sch.mode == WorkMode.SIX)
        val days = ym.dates().filter { (since == null || it >= since) && (until == null || it < until) }
        fun onVacation(d: Date) = vacations.any { v -> v.contains(d) }
        fun onSick(d: Date) = sick.any { it.contains(d) }
        fun onUnpaid(d: Date) = unpaid.any { it.contains(d) }
        fun worked(d: Date) = sch.scheduled(cal, d) && !onVacation(d) && !onSick(d) && !onUnpaid(d)
        val w = days.count { worked(it) }
        // Больничный и «без сохранения» в отпуске не считаются: за этот день оклад и так не платится.
        val sickDays = days.count { sch.scheduled(cal, it) && !onVacation(it) && onSick(it) }
        val unpaidDays = days.count { sch.scheduled(cal, it) && !onVacation(it) && !onSick(it) && onUnpaid(it) }

        // Условия на 15-е задают аванс: день выплаты, доля или сумма. Условия на последний день месяца — день зарплаты.
        val tAdv = termsAt(history, ym.day(15))
        val tLast = termsAt(history, ym.last)
        val advByDays = tAdv.advanceFixed <= 0 && tAdv.advancePctBp <= 0

        var base = 0L; var bonus = 0L; var district = 0L; var north = 0L
        var overtimeSum = 0L; var overtimeMinutes = 0
        var advBase = 0L; var advExtra = 0L; var watchSum = 0L
        val pieces = ArrayList<Pair<JobTerms, Kop>>()
        val bonusLines = LinkedHashMap<String, BonusLine>()
        for ((t, ds) in days.groupBy { termsAt(history, it) }) {
            // Каждый кусок округляется до копейки отдельно.
            val part = if (sch.paidByHours) sch.pay(cal, t, ds.filter { worked(it) }, normHours) else divRound(t.salary * ds.count { worked(it) }, norm)
            val due = t.bonuses.filter { it.guaranteed && it.due(ym) }
            // База «полный оклад»: делится по рабочим дням куска по производственному календарю, как оклад
            // (отпуск дни не уменьшает); весь месяц — полная премия.
            val calWork = ds.count { sch.scheduled(cal, it) }
            // При почасовой оплате оклада нет: полный оклад куска — начисление за все дни графика куска (ставка × часы).
            val fullPart = if (sch.hourly) sch.pay(cal, t, ds.filter { sch.scheduled(cal, it) }, normHours) else 0L
            // Сумма делится по рабочим дням куска, как оклад с базой «полный оклад»: отпуск и больничный её не уменьшают.
            fun bonusOf(b: Bonus) = when {
                b.fixed > 0 -> divRound(b.fixed * calWork, norm)
                b.onWorked -> pct(part, b.bp)
                sch.hourly -> pct(fullPart, b.bp)
                else -> divRound(t.salary * b.bp * calWork, 10_000L * norm)
            }
            // Сверхурочные дней куска: часовая ставка по окладу куска; районный и северные начисляются и на них.
            val ot = overtime.filter { o -> o.date in ds }
            val otSalary = if (sch.hourly) t.hourlyRate * normHours else t.salary
            val partOvertime = ot.sumOf { overtimePay(otSalary, it.minutes, normHours) }
            val coefBase = part + partOvertime + due.filter { it.withCoefficients }.sumOf { bonusOf(it) }
            val partBonus = due.sumOf { bonusOf(it) }
            due.forEach { b -> bonusLines[b.name] = BonusLine(b, (bonusLines[b.name]?.amount ?: 0L) + bonusOf(b)) }
            val partDistrict = pct(coefBase, t.districtBp)
            val partNorth = pct(coefBase, t.northBp)
            base += part
            if (sch.mode == WorkMode.WATCH) watchSum += t.watchDaily * ds.count { worked(it) }
            bonus += partBonus
            overtimeSum += partOvertime
            overtimeMinutes += ot.sumOf { it.minutes }
            district += partDistrict
            north += partNorth
            pieces += t to (part + partOvertime + partBonus + partDistrict + partNorth)
            // Аванс: оклад за отработанные дни 1–15 с районным и северной, без премии.
            if (advByDays) {
                val a = if (sch.paidByHours) sch.pay(cal, t, ds.filter { it.d <= 15 && worked(it) }, normHours)
                else divRound(t.salary * ds.count { it.d <= 15 && worked(it) }, norm)
                advBase += a
                advExtra += pct(a, t.districtBp) + pct(a, t.northBp)
            }
        }
        // Аванс долей оклада или суммой: надбавки не добавляются; если работа началась позже 15-го или все дни до 16-го
        // в отпуске без сохранения, аванса нет.
        // При почасовой оплате доля берётся от начисления за весь месяц по графику (ставка × часы или смены), а не от нулевого оклада.
        if (!advByDays) {
            advBase = when {
                days.none { it.d <= 15 && !onUnpaid(it) } -> 0L
                tAdv.advanceFixed > 0 -> tAdv.advanceFixed
                sch.hourly -> pct(sch.pay(cal, tAdv, ym.dates().filter { sch.scheduled(cal, it) }, normHours), tAdv.advancePctBp)
                else -> pct(tAdv.salary, tAdv.advancePctBp)
            }
        }
        fun pay(d: Date, shift: Boolean) = if (shift) cal.shiftBack(d) else d
        val advanceDate = pay(ym.day(tAdv.advanceDay), tAdv.shiftPayday)
        // Работа закончилась раньше дня аванса (последний день — [until] − 1): аванса нет, заработанное приходит с зарплатой.
        if (until != null && advanceDate >= until) { advBase = 0L; advExtra = 0L }
        // НДФЛ — при выплате аванса и по итогам месяца.
        val advNdfl = Ndfl.tax(ytdMain, advBase, Ndfl.MAIN) + Ndfl.tax(ytdDistrict, advExtra, Ndfl.DISTRICT)
        val ndflMain = Ndfl.tax(ytdMain, base + bonus + overtimeSum, Ndfl.MAIN)
        val ndflDistrict = Ndfl.tax(ytdDistrict, district + north, Ndfl.DISTRICT)

        return Payslip(
            ym, norm.toInt(), w, base, bonus, district, north, ndflMain, ndflDistrict,
            advanceGross = advBase + advExtra, advanceNdfl = advNdfl,
            advanceDate = advanceDate, salaryDate = pay(ym.next().day(tLast.salaryDay), tLast.shiftPayday),
            pieces = pieces, sickDays = sickDays, unpaidDays = unpaidDays, overtime = overtimeSum, overtimeMinutes = overtimeMinutes,
            advanceBase = advBase, watch = watchSum, bonusLines = bonusLines.values.toList(),
        )
    }

    /** [earnings12] — начислено за 12 месяцев до отпуска; средний дневной = earnings12 / 12 / 29,3. */
    fun vacationPay(v: Vacation, earnings12: Kop, ytdMain: Kop = 0, daysBefore: Int = 3, avgDaily: Kop? = null): VacationPay {
        val days = (v.end.epochDay - v.start.epochDay + 1).toInt()
        val avg = avgDaily ?: divRound(earnings12 * 10, 12L * 293)
        val gross = avg * days
        val ndfl = Ndfl.tax(ytdMain, gross, Ndfl.MAIN)
        return VacationPay(v, days, avg, gross, ndfl, vacationDate(v, daysBefore))
    }

    /** Когда приходят отпускные: за [daysBefore] дней до начала отпуска, выходной или праздник — в рабочий день до него. */
    fun vacationDate(v: Vacation, daysBefore: Int = 3): Date =
        v.start.plusDays(-daysBefore.toLong()).let { if (termsAt(history, v.start).shiftPayday) cal.shiftBack(it) else it }
}

/** Самозанятость (FIN-NPD): приход в день оплаты, налог отдельным платежом 28-го следующего месяца. */
data class NpdIncome(val date: Date, val gross: Kop, val rateBp: Int = 400) {
    val tax: Kop get() = toWholeRub(pct(gross, rateBp))
    fun taxDate(cal: ProductionCalendar): Date {
        var d = date.ym.next().day(28)
        while (!cal.isWorkday(d)) d = d.plusDays(1)
        return d
    }
}
