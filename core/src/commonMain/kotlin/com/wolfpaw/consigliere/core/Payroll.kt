package com.wolfpaw.consigliere.core

/** Премия (FIN-BONUS). [bp] — доля оклада за отработанные дни. */
data class Bonus(
    val name: String,
    val bp: Int,
    /** Негарантированная премия не тратится заранее: в план не входит, пришедшая — распределяется по лесенке. */
    val guaranteed: Boolean = true,
    /** Начисляются ли на премию районный коэффициент и северная надбавка. */
    val withCoefficients: Boolean = true,
    /** Месяцы начисления (1–12); пусто — каждый месяц. Квартальная — 3, 6, 9, 12. */
    val months: List<Int> = emptyList(),
    /** База: true — оклад за отработанные дни, false — полный оклад. */
    val onWorked: Boolean = true,
) {
    fun due(ym: YearMonth) = months.isEmpty() || ym.m in months
}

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
)

/** Отпуск: календарные дни с [start] по [end] включительно. */
data class Vacation(val start: Date, val end: Date) {
    fun contains(d: Date) = d >= start && d <= end
}

/**
 * НДФЛ (FIN-ADVANCE-NDFL, FIN-NDFL-YEAR).
 * Две базы с 2025 года: основная (оклад, премии, отпускные) — 13/15/18/20/22% по порогам 2,4/5/20/50 млн;
 * районная (районный коэффициент и северная надбавка) — 13% до 5 млн и 15% выше.
 * Налог считается с прироста базы с начала года и округляется до рубля.
 */
object Ndfl {
    val MAIN = listOf(rub(2_400_000) to 1300, rub(5_000_000) to 1500, rub(20_000_000) to 1800, rub(50_000_000) to 2000, Long.MAX_VALUE to 2200)
    val DISTRICT = listOf(rub(5_000_000) to 1300, Long.MAX_VALUE to 1500)

    /** Налог с суммы [amount], если с начала года по этой базе уже было [ytd]. */
    fun tax(ytd: Kop, amount: Kop, scale: List<Pair<Kop, Int>>): Kop {
        var rest = amount; var at = ytd; var t = 0L
        for ((hi, bp) in scale) {
            if (rest <= 0) break
            if (at < hi) {
                val part = minOf(rest, hi - at)
                t += part * bp
                rest -= part; at += part
            }
        }
        return toWholeRub(divRound(t, 10_000))
    }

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
) {
    val gross: Kop get() = base + bonus + district + north
    val ndfl: Kop get() = ndflMain + ndflDistrict
    val advanceNet: Kop get() = advanceGross - advanceNdfl
    /** Вторая выплата: начислено − весь НДФЛ месяца − аванс на руки. */
    val salaryNet: Kop get() = gross - ndfl - advanceNet
}

/** Отпускные (FIN-VACATION-PAY): средний дневной заработок × календарные дни, приходят за 3 дня до начала. */
data class VacationPay(val vacation: Vacation, val days: Int, val avgDaily: Kop, val gross: Kop, val ndfl: Kop, val date: Date) {
    val net: Kop get() = gross - ndfl
}

class Payroll(private val cal: ProductionCalendar, private val terms: JobTerms) {

    /** Месяц: [vacations] уменьшают отработанные дни; [ytdMain]/[ytdDistrict] — базы с начала года до этого месяца. */
    fun month(ym: YearMonth, vacations: List<Vacation> = emptyList(), ytdMain: Kop = 0, ytdDistrict: Kop = 0): Payslip {
        val t = terms
        val norm = cal.workdays(ym)
        fun worked(to: Int) = (1..to).count { val d = ym.day(it); cal.isWorkday(d) && vacations.none { v -> v.contains(d) } }
        val w = worked(ym.days)
        val w15 = worked(15)

        val base = divRound(t.salary * w, norm.toLong())
        val bonusAll = t.bonuses.filter { it.guaranteed && it.due(ym) }
        fun bonusOf(b: Bonus) = pct(if (b.onWorked) base else t.salary, b.bp)
        val bonus = bonusAll.sumOf { bonusOf(it) }
        val coefBase = base + bonusAll.filter { it.withCoefficients }.sumOf { bonusOf(it) }
        val district = pct(coefBase, t.districtBp)
        val north = pct(coefBase, t.northBp)

        // Аванс: оклад за отработанные дни 1–15 с районным и северной, без премии. НДФЛ — при выплате.
        val advBase = when {
            t.advanceFixed > 0 -> t.advanceFixed
            t.advancePctBp > 0 -> pct(t.salary, t.advancePctBp)
            else -> divRound(t.salary * w15, norm.toLong())
        }
        val advDistrict = if (t.advanceFixed > 0 || t.advancePctBp > 0) 0L else pct(advBase, t.districtBp) + pct(advBase, t.northBp)
        val advNdfl = Ndfl.tax(ytdMain, advBase, Ndfl.MAIN) + Ndfl.tax(ytdDistrict, advDistrict, Ndfl.DISTRICT)

        val ndflMain = Ndfl.tax(ytdMain, base + bonus, Ndfl.MAIN)
        val ndflDistrict = Ndfl.tax(ytdDistrict, district + north, Ndfl.DISTRICT)

        fun pay(d: Date) = if (t.shiftPayday) cal.shiftBack(d) else d
        return Payslip(
            ym, norm, w, base, bonus, district, north, ndflMain, ndflDistrict,
            advanceGross = advBase + advDistrict, advanceNdfl = advNdfl,
            advanceDate = pay(ym.day(t.advanceDay)), salaryDate = pay(ym.next().day(t.salaryDay)),
        )
    }

    /** [earnings12] — начислено за 12 месяцев до отпуска; средний дневной = earnings12 / 12 / 29,3. */
    fun vacationPay(v: Vacation, earnings12: Kop, ytdMain: Kop = 0, daysBefore: Int = 3, avgDaily: Kop? = null): VacationPay {
        val days = (v.end.epochDay - v.start.epochDay + 1).toInt()
        val avg = avgDaily ?: divRound(earnings12 * 10, 12L * 293)
        val gross = avg * days
        val ndfl = Ndfl.tax(ytdMain, gross, Ndfl.MAIN)
        val date = if (terms.shiftPayday) cal.shiftBack(v.start.plusDays(-daysBefore.toLong())) else v.start.plusDays(-daysBefore.toLong())
        return VacationPay(v, days, avg, gross, ndfl, date)
    }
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
