package com.wolfpaw.consigliere.core.finance

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.roundMulDiv

/*
 * Зарплатный срез единого календаря 0.9 (ТЗ 2.0, §6.1).
 *
 * Что здесь: листок как набор начислений за свой расчётный месяц, две расчётные выплаты по датам
 * из версионируемых условий, перенос декабрьской зарплаты, факт всего листка, разовые поправки
 * отдельных выплат, разовая гарантированная премия фиксированной суммой, день отпускных по
 * дате начала, часть больничного СФР по десятому рабочему дню и пособие работодателя по
 * ближайшему дню выплат. Что ещё не здесь: почасовой график, праздники, сверхурочные,
 * прогрессивный НДФЛ и отпускные по среднему заработку. Их по-прежнему считает старый payroll.
 */

/** Условия выплат на дату: дни аванса и зарплаты, перенос с выходного, декабрьский день зарплаты. */
data class FinanceCalendarPayRule(
    val advanceDay: Int = 25,
    val salaryDay: Int = 10,
    val shiftPayday: Boolean = true,
    val decSalaryDay: Int? = null,
) {
    init {
        require(advanceDay in 1..31) { "день аванса вне месяца: $advanceDay" }
        require(salaryDay in 1..31) { "день зарплаты вне месяца: $salaryDay" }
        require(decSalaryDay == null || decSalaryDay in 1..31) { "декабрьский день вне месяца: $decSalaryDay" }
    }
}

/** Вид строки листка. На расчёт выплат не влияет и нужен отчёту и тестам. */
enum class FinanceCalendarPayCode { SALARY, BONUS, VACATION, SICK, OVERTIME, WEEKEND, DISTRICT, NORTH, OTHER }

/** Строка начисления листка. Сумма может быть отрицательной: это корректировка начисления. */
data class FinanceCalendarPayLine(
    val title: String,
    val amount: Kop,
    val code: FinanceCalendarPayCode = FinanceCalendarPayCode.OTHER,
)

/**
 * Расчётный листок за месяц [ym]. [lines] - начисления (оклад, премия, надбавки и так далее),
 * [ndfl] - удержанный НДФЛ, [advanceNet] - аванс этого месяца на руки. Начисление относится
 * к своему месяцу, даже если деньги придут в следующем.
 */
data class FinanceCalendarPayslip(
    val ym: YearMonth,
    val lines: List<FinanceCalendarPayLine>,
    val ndfl: Kop,
    val advanceNet: Kop,
) {
    val gross: Kop get() = Kop(lines.sumOf { it.amount.v })
    val net: Kop get() = gross - ndfl
    /** Остаток ко второй выплате: начислено на руки минус аванс, не ниже нуля. */
    val salaryNet: Kop get() = Kop(maxOf(0L, net.v - advanceNet.v))
    /** Аванс оказался больше начисленного: это не отрицательная выплата, а повод показать разницу. */
    val overpaidAdvance: Kop get() = Kop(maxOf(0L, advanceNet.v - net.v))
}

/** Факт всего листка за [ym]: заменяет расчётные начисления и НДФЛ этого месяца. */
data class FinanceCalendarPayslipFact(val ym: YearMonth, val gross: Kop, val ndfl: Kop, val source: String) {
    val net: Kop get() = gross - ndfl
}

/** Разовая поправка одной выплаты по постоянному ключу строки. Настройки работы не меняет. */
data class FinanceCalendarPaymentFix(val ref: String, val amount: Kop, val source: String) {
    init { require(amount.v >= 0L) { "выплата не бывает отрицательной: $amount" } }
}

/** Противоречие листка и выплат: показать разницу и источники, вторую выплату не создавать. */
data class FinanceCalendarPayProblem(
    val ym: YearMonth,
    val expected: Kop,
    val known: Kop,
    val difference: Kop,
    val sources: List<String>,
)

data class FinanceCalendarPayResult(val entries: List<FinanceCalendarEntry>, val problems: List<FinanceCalendarPayProblem>)

object FinanceCalendarPay {
    private const val SICK_SFR_WORKDAYS = 10

    fun advanceRef(key: String, ym: YearMonth): String = "advance:$key:$ym"
    fun salaryRef(key: String, ym: YearMonth): String = "salary:$key:$ym"

    /**
     * Сформировать выплаты по листкам. Для каждого листка две строки: аванс в месяце заработка
     * (условия на 15-е) и остаток в следующем месяце (условия на последний день). В декабре
     * зарплата может прийти своим днём [FinanceCalendarPayRule.decSalaryDay]; тогда строки на 10.01 нет.
     *
     * [facts] заменяют листок целиком. Если одновременно есть [fixes] отдельных выплат, сначала
     * учитываются они и остаток идёт в последнюю расчётную выплату. Если суммы не сходятся,
     * создаётся [FinanceCalendarPayProblem] с разницей и источниками, но третьей выплаты нет.
     * Отрицательные суммы листка уменьшают начисление: отрицательных банковских строк не возникает.
     *
     * [notBefore] - дата приёма: аванс не может прийти раньше неё (праздничный перенос сдвигает
     * его на прошлый месяц), а свой декабрьский день зарплаты, оказавшийся раньше приёма, уступает
     * обычному дню следующего месяца. Без [notBefore] даты считаются как прежде.
     *
     * [notAfter] - последний рабочий день (увольнение): окончательный расчёт по ст. 140 ТК не
     * позже него, поэтому зарплата, обычная дата которой позже, приходит в [notAfter]. Аванс
     * свою дату не меняет: его отсутствие в месяце увольнения решает листок (advanceNet = 0).
     */
    fun schedule(
        key: String,
        slips: List<FinanceCalendarPayslip>,
        rules: List<FinanceCalendarRule<FinanceCalendarPayRule>>,
        facts: List<FinanceCalendarPayslipFact> = emptyList(),
        fixes: List<FinanceCalendarPaymentFix> = emptyList(),
        shift: (Date) -> Date = { it },
        notBefore: Date? = null,
        notAfter: Date? = null,
    ): FinanceCalendarPayResult {
        require(rules.isNotEmpty()) { "нет условий выплат" }
        require(slips.map { it.ym }.distinct().size == slips.size) { "листок за один месяц записан дважды" }
        val factByMonth = facts.groupBy { it.ym }
        val fixByRef = fixes.associateBy { it.ref }
        val entries = ArrayList<FinanceCalendarEntry>()
        val problems = ArrayList<FinanceCalendarPayProblem>()
        for (slip in slips) {
            val ym = slip.ym
            val advRef = advanceRef(key, ym)
            val salRef = salaryRef(key, ym)
            val (advDate, salDate) = payDates(ym, rules, shift, notBefore, notAfter)

            val fact = factByMonth[ym]?.lastOrNull()
            val expected = fact?.net ?: slip.net
            val advFix = fixByRef[advRef]
            val salFix = fixByRef[salRef]
            val advance = advFix?.amount ?: slip.advanceNet
            var salary = salFix?.amount ?: slip.salaryNet
            if (fact != null && salFix == null) {
                salary = Kop(maxOf(0L, expected.v - advance.v))
            }
            val known = Kop(advance.v + salary.v)
            if (known.v != expected.v) {
                val sources = listOfNotNull(fact?.source, advFix?.source, salFix?.source)
                    .ifEmpty { listOf("листок $ym") }
                problems += FinanceCalendarPayProblem(ym, expected, known, Kop(expected.v - known.v), sources)
            }
            if (advance.v > 0L) {
                entries += FinanceCalendarEntry(advDate, advance, advRef, ym, "Аванс за $ym")
            }
            if (salary.v > 0L) {
                entries += FinanceCalendarEntry(salDate, salary, salRef, ym, "Зарплата за $ym")
            }
        }
        entries.sortWith(compareBy({ it.date }, { it.ref }))
        return FinanceCalendarPayResult(entries, problems)
    }

    internal fun payDates(
        ym: YearMonth,
        rules: List<FinanceCalendarRule<FinanceCalendarPayRule>>,
        shift: (Date) -> Date,
        notBefore: Date? = null,
        notAfter: Date? = null,
    ): Pair<Date, Date> {
        val advRule = payRuleOn(rules, ym.day(15))
        val salRule = payRuleOn(rules, ym.last)
        val advRaw = ym.day(advRule.advanceDay)
        val usual = ym.next().day(salRule.salaryDay)
        val wantedSalary = if (ym.m == 12 && salRule.decSalaryDay != null) {
            ym.day(salRule.decSalaryDay)
        } else {
            usual
        }
        // Свой декабрьский день раньше приёма не оплачивает декабрь: зарплата идёт обычным днём.
        val salRaw = if (notBefore != null && wantedSalary < notBefore) usual else wantedSalary
        val wantedAdvance = if (advRule.shiftPayday) shift(advRaw) else advRaw
        val advDate = if (notBefore != null && wantedAdvance < notBefore) notBefore else wantedAdvance
        val salDate = if (salRule.shiftPayday) shift(salRaw) else salRaw
        // Окончательный расчёт при увольнении: зарплата не позже последнего рабочего дня (ст. 140 ТК).
        val salClamped = if (notAfter != null && salDate > notAfter) notAfter else salDate
        return advDate to salClamped
    }

    /** Условие на дату, а до первой записи - первая, как в старом termsAt. */
    private fun payRuleOn(rules: List<FinanceCalendarRule<FinanceCalendarPayRule>>, date: Date): FinanceCalendarPayRule =
        rules.filter { it.from <= date }.maxByOrNull { it.from }?.value
            ?: rules.minByOrNull { it.from }?.value
            ?: error("нет условий выплат")

    /**
     * Ближайшая после [after] выплата работодателя: аванс или зарплата по условиям выплат на
     * месяцы around [after]. Поправки старого расчёта на дату приёма и последний рабочий день
     * здесь не учитываются; gate моста откажет, если такой день разойдётся со старым.
     */
    fun employerPayday(
        after: Date,
        rules: List<FinanceCalendarRule<FinanceCalendarPayRule>>,
        shift: (Date) -> Date = { it },
        notBefore: Date? = null,
        notAfter: Date? = null,
    ): Date {
        require(rules.isNotEmpty()) { "нет условий выплат" }
        val dates = ArrayList<Date>(6)
        for (ym in listOf(after.ym.prev(), after.ym, after.ym.next())) {
            val (advance, salary) = payDates(ym, rules, shift, notBefore, notAfter)
            dates += advance
            dates += salary
        }
        return dates.filter { it > after }.minOrNull() ?: after.plusDays(1)
    }

    /**
     * Разовая гарантированная премия: день выплаты с переносом с выходного по условиям на эту
     * дату, начислено с районным и северным коэффициентами, на руки минус переданный НДФЛ.
     * Ключ и заголовок как у старого PayrollBook: bonus:<key>:<date>:<name>, «Премия «name»».
     */
    fun once(key: String, bonus: FinanceCalendarOnceBonus, shift: (Date) -> Date = { it }): FinanceCalendarEntry {
        require(bonus.fixed.v > 0L) { "разовая премия должна быть положительной: ${bonus.fixed}" }
        val date = if (bonus.shiftPayday) shift(bonus.payDate) else bonus.payDate
        return FinanceCalendarEntry(
            date = date,
            amount = bonus.net,
            ref = "bonus:$key:$date:${bonus.name}",
            ym = date.ym,
            title = "Премия «${bonus.name}»",
        )
    }

    /**
     * Отпускные приходят за [FinanceCalendarVacationPay.daysBefore] календарных дней до начала
     * отпуска; выходной или праздник переносится по условиям на дату начала. Начислено и НДФЛ
     * передаются готовыми: средний заработок и налог пока считает старый контур.
     */
    fun vacation(key: String, pay: FinanceCalendarVacationPay, shift: (Date) -> Date = { it }): FinanceCalendarEntry {
        require(pay.daysBefore >= 0) { "дней до отпуска не может быть отрицательно: ${pay.daysBefore}" }
        val wanted = pay.start.plusDays(-pay.daysBefore.toLong())
        val date = if (pay.shiftPayday) shift(wanted) else wanted
        return FinanceCalendarEntry(
            date = date,
            amount = pay.gross - pay.ndfl,
            ref = "vacation:$key:${pay.start}",
            ym = pay.start.ym,
            title = "Отпускные",
        )
    }

    /**
     * Часть пособия, которую платит СФР: приходит на десятый рабочий день после закрытия
     * больничного [FinanceCalendarSickSfr.leaveEnd]. Начислено и НДФЛ передаются готовыми:
     * средний заработок, стаж и налог пока считает старый контур.
     */
    fun sickSfr(
        key: String,
        pay: FinanceCalendarSickSfr,
        isWorkday: (Date) -> Boolean,
    ): FinanceCalendarEntry {
        val date = sickSfrDate(pay.leaveEnd, isWorkday)
        return FinanceCalendarEntry(
            date = date,
            amount = pay.gross - pay.ndfl,
            ref = "sick:$key:${pay.leaveStart}:sfr",
            ym = pay.leaveStart.ym,
            title = "Больничный, СФР",
        )
    }

    /** Дата части пособия от СФР: десятый рабочий день после закрытия больничного [leaveEnd]. */
    fun sickSfrDate(leaveEnd: Date, isWorkday: (Date) -> Boolean): Date {
        var date = leaveEnd
        var left = SICK_SFR_WORKDAYS
        while (left > 0) {
            date = date.plusDays(1L)
            if (isWorkday(date)) left--
        }
        return date
    }

    /**
     * Пособие работодателя за первые дни больничного: день выплаты Finance находит по правилам
     * аванса и зарплаты (ближайшая выплата после закрытия), начислено и НДФЛ передаются готовыми.
     */
    fun sickEmployer(
        key: String,
        pay: FinanceCalendarSickEmployer,
        rules: List<FinanceCalendarRule<FinanceCalendarPayRule>>,
        shift: (Date) -> Date = { it },
        notBefore: Date? = null,
        notAfter: Date? = null,
    ): FinanceCalendarEntry {
        val date = employerPayday(pay.leaveEnd, rules, shift, notBefore, notAfter)
        return FinanceCalendarEntry(
            date = date,
            amount = pay.gross - pay.ndfl,
            ref = "sick:$key:${pay.leaveStart}",
            ym = pay.leaveStart.ym,
            title = "Больничный, работодатель",
        )
    }
}

/** Условия начисления упрощённого среза: оклад и надбавки. Применяются к отработанным дням. */
data class FinanceCalendarAccrualRule(val salary: Kop, val districtBp: Int = 0, val northBp: Int = 0)

/** Премия за месяцы [months] (пусто - каждый месяц). Пока только гарантированная фиксированная сумма. */
data class FinanceCalendarBonus(
    val name: String,
    val fixed: Kop,
    val months: Set<Int> = emptySet(),
    val guaranteed: Boolean = true,
    val withCoefficients: Boolean = true,
)

/**
 * Разовая гарантированная премия фиксированной суммой: дата выплаты из условий, районный и
 * северный коэффициенты на дату выплаты и удержанный НДФЛ. НДФЛ считает годовой контур, Finance
 * его только принимает готовым, как в [FinanceCalendarPayslip].
 */
data class FinanceCalendarOnceBonus(
    val name: String,
    val payDate: Date,
    val fixed: Kop,
    val districtBp: Int = 0,
    val northBp: Int = 0,
    val ndfl: Kop = Kop(0),
    val shiftPayday: Boolean = true,
) {
    val district: Kop get() = Kop(roundMulDiv(fixed.v, districtBp.toLong(), 10_000L))
    val north: Kop get() = Kop(roundMulDiv(fixed.v, northBp.toLong(), 10_000L))
    val gross: Kop get() = fixed + district + north
    val net: Kop get() = gross - ndfl
}

/**
 * Отпускные: начало отпуска [start], готовые начислено [gross] и НДФЛ [ndfl], за сколько
 * календарных дней до начала [daysBefore] и перенос с выходного по условиям на дату начала.
 */
data class FinanceCalendarVacationPay(
    val start: Date,
    val gross: Kop,
    val ndfl: Kop = Kop(0),
    val daysBefore: Int = VACATION_DAYS_BEFORE,
    val shiftPayday: Boolean = true,
)

/**
 * Часть пособия по больничному, которую платит СФР: начало и конец больничного, готовые
 * начислено [gross] и НДФЛ [ndfl]. Дату выплаты Finance считает сам по рабочему календарю.
 */
data class FinanceCalendarSickSfr(
    val leaveStart: Date,
    val leaveEnd: Date,
    val gross: Kop,
    val ndfl: Kop = Kop(0),
)

/**
 * Пособие работодателя за первые дни больничного: начало и конец больничного, готовые
 * начислено [gross] и НДФЛ [ndfl]. День выплаты Finance находит по условиям выплат работы.
 */
data class FinanceCalendarSickEmployer(
    val leaveStart: Date,
    val leaveEnd: Date,
    val gross: Kop,
    val ndfl: Kop = Kop(0),
)

data class FinanceCalendarAccrual(
    val ym: YearMonth,
    val lines: List<FinanceCalendarPayLine>,
    val workedDays: Int,
    val normDays: Int,
)

object FinanceCalendarPayMath {
    /**
     * Упрощённое начисление оклада за отработанные дни месяца [ym]. Дни берутся с условием,
     * действующим на дату дня, каждый кусок округляется отдельно: повышение с 16-го не меняет
     * оплату 1-15-го. Повтор даты в [workedDays] не оплачивается дважды. Дни отпуска и больничного
     * в [workedDays] не входят, поэтому оклад за них не начисляется второй раз; отпускные
     * передаются отдельной суммой [vacationPay], а не смешиваются с оплатой часов.
     *
     * Не заменяет старый payroll: нет нормы по производственному календарю, часов, сверхурочных,
     * больничных, среднего заработка и НДФЛ. Это ядро правила «кусок месяца по своим условиям»
     * и «премия в своём периоде» для P03.
     */
    fun accrue(
        ym: YearMonth,
        normDays: Int,
        workedDays: List<Date>,
        rules: List<FinanceCalendarRule<FinanceCalendarAccrualRule>>,
        bonuses: List<FinanceCalendarBonus> = emptyList(),
        vacationPay: Kop = Kop(0),
    ): FinanceCalendarAccrual {
        require(normDays > 0) { "норма дней должна быть положительной: $normDays" }
        require(rules.isNotEmpty()) { "нет условий начисления" }
        val days = workedDays.filter { it.ym == ym }.distinct().sorted()
        val lines = ArrayList<FinanceCalendarPayLine>()
        fun add(title: String, amount: Kop, code: FinanceCalendarPayCode) {
            if (amount.v != 0L) lines += FinanceCalendarPayLine(title, amount, code)
        }
        val byRule = days.groupBy { FinanceCalendarRules.on(rules, it) }
        for ((rule, ds) in byRule) {
            val base = Kop(roundMulDiv(rule.salary.v, ds.size.toLong(), normDays.toLong()))
            add("Оклад: ${ds.size} дн. из $normDays", base, FinanceCalendarPayCode.SALARY)
            add("Районный коэффициент к окладу", Kop(roundMulDiv(base.v, rule.districtBp.toLong(), 10_000L)), FinanceCalendarPayCode.DISTRICT)
            add("Северная надбавка к окладу", Kop(roundMulDiv(base.v, rule.northBp.toLong(), 10_000L)), FinanceCalendarPayCode.NORTH)
        }
        val lastRule = FinanceCalendarRules.on(rules, ym.last)
        for (bonus in bonuses) {
            if (!bonus.guaranteed || bonus.fixed.v <= 0L) continue
            if (bonus.months.isNotEmpty() && ym.m !in bonus.months) continue
            add(bonus.name, bonus.fixed, FinanceCalendarPayCode.BONUS)
            if (bonus.withCoefficients) {
                add("Районный коэффициент к премии", Kop(roundMulDiv(bonus.fixed.v, lastRule.districtBp.toLong(), 10_000L)), FinanceCalendarPayCode.DISTRICT)
                add("Северная надбавка к премии", Kop(roundMulDiv(bonus.fixed.v, lastRule.northBp.toLong(), 10_000L)), FinanceCalendarPayCode.NORTH)
            }
        }
        if (vacationPay.v != 0L) add("Отпускные", vacationPay, FinanceCalendarPayCode.VACATION)
        return FinanceCalendarAccrual(ym, lines, days.size, normDays)
    }
}
