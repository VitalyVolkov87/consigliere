package com.wolfpaw.consigliere.core.finance

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.divRound
import com.wolfpaw.consigliere.core.model.WageKind.*
import com.wolfpaw.consigliere.core.model.travelTaxBase
import com.wolfpaw.consigliere.core.model.Bonus
import com.wolfpaw.consigliere.core.model.Job
import com.wolfpaw.consigliere.core.model.JobSchedule
import com.wolfpaw.consigliere.core.model.JobTerms
import com.wolfpaw.consigliere.core.model.Profile
import com.wolfpaw.consigliere.core.model.SickLeave
import com.wolfpaw.consigliere.core.model.Vacation
import com.wolfpaw.consigliere.core.model.WeekendPay
import com.wolfpaw.consigliere.core.model.WorkTrip
import com.wolfpaw.consigliere.core.model.WorkMode
import com.wolfpaw.consigliere.core.model.cashAccountId
import com.wolfpaw.consigliere.core.roundMulDiv
import com.wolfpaw.consigliere.core.rub
import com.wolfpaw.consigliere.core.time.ProductionCalendar

/** Вид выплаты работы: аванс за месяц, вторая часть зарплаты, разовая премия, отпускные или больничный. */
enum class FinanceSalaryPaymentKind { ADVANCE, SALARY, BONUS, VACATION, SICK_EMPLOYER, SICK_SFR }

/**
 * Параметры отпускных выплаты: начало отпуска, оплачиваемые календарные дни и средний дневной
 * заработок. Экран «История выплат» показывает их отдельной карточкой (4.13).
 */
data class FinanceSalaryVacation(
    val start: Date,
    val days: Int,
    val averageDaily: Kop,
)

/**
 * Выплата работы, уже начисленная и уменьшенная на НДФЛ. [gross] и [ndfl] относятся к этой
 * выплате отдельно, [amount] равно `gross - ndfl` и совпадает с суммой строки календаря [ref].
 * Факт плановой строки [FinanceResolvedFact] заменяет [amount] и [date] на фактическую сумму и
 * день выплаты, а [gross] и [ndfl] оставляет расчётными по условиям: начисление и НДФЛ факт не
 * пересчитывает, расхождение с фактом показывает сверка. [vacation] заполнено только у отпускных:
 * оттуда экран берёт начало отпуска, оплачиваемые дни и средний дневной заработок.
 */
data class FinanceSalaryPayment(
    val jobId: String,
    val jobName: String,
    val ym: YearMonth,
    val kind: FinanceSalaryPaymentKind,
    val date: Date,
    val gross: Kop,
    val ndfl: Kop,
    val amount: Kop,
    val ref: String,
    val vacation: FinanceSalaryVacation? = null,
    /** Без фактического перевода, долга из ведомости и поправок пользователя. */
    val calculatedDate: Date = date,
    val calculatedAmount: Kop = gross - ndfl,
    /** Уже включённые в расчёт изменения суммы на руки. */
    val allowanceTax: Kop = Kop(0),
    val revisionNet: Kop = Kop(0),
    /** Часть среднего заработка, отнесённая к отдельной базе РК и СН. */
    val averageRegional: Kop = Kop(0),
    val taxableMainToDate: Kop = Kop(0),
    val taxableRegionalToDate: Kop = Kop(0),
    val balanceFromPrior: Kop? = null,
    val leaveHistoryMonths: Int? = null,
    val usesPriorVacation: Boolean = false,
)

/** Внутренний итог генератора: строки для календаря, проводки и выплаты для снимка. */
internal data class FinanceProfileWork(
    val gaps: List<FinanceGap> = emptyList(),
    val entries: List<FinanceCalendarEntry> = emptyList(),
    val operations: List<FinanceOperation> = emptyList(),
    val payments: List<FinanceSalaryPayment> = emptyList(),
    /** Расчётные листки по месяцам начисления: строки начислений, НДФЛ и выплаты месяца. */
    val payslips: List<FinancePayslip> = emptyList(),
)

private const val BP_DEN = 10_000L

/**
 * Шкала основной базы НДФЛ: 13% до 2,4 млн, 15% до 5 млн, 18% до 20 млн, 20% до 50 млн,
 * 22% выше. Пороги в копейках, ставки в базисных пунктах.
 */
internal val NDFL_MAIN_SCALE: List<Pair<Long, Int>> = listOf(
    240_000_000L to 1300,
    500_000_000L to 1500,
    2_000_000_000L to 1800,
    5_000_000_000L to 2000,
    Long.MAX_VALUE to 2200,
)

/** Шкала районной базы (районный коэффициент и северная надбавка): 13% до 5 млн, 15% выше. */
internal val NDFL_DISTRICT_SCALE: List<Pair<Long, Int>> = listOf(
    500_000_000L to 1300,
    Long.MAX_VALUE to 1500,
)

/** Общий знаменатель дней месяцев (28 × 29 × 30 × 31): 29,3 дня месяца считаются точной дробью. */
private const val COMMON_MONTH_DAYS = 755_160L

/** 29,3 среднемесячных дня в сотых: 2 930. */
private const val AVG_MONTH_DAYS = 2_930L

/** 29,3 = 293 / 10: делитель для среднего из оклада. */
private const val AVG_DEN = 293L

/** Отпускные приходят за столько календарных дней до начала отпуска. */
internal const val VACATION_DAYS_BEFORE = 4

/**
 * НДФЛ с накопленной базы по шкале в целых рублях: одно округление на всю базу, без
 * промежуточного округления ступеней (п. 6 ст. 52 НК). [base] в копейках, ставки в bp.
 */
private fun ndflCumulative(base: Long, scale: List<Pair<Long, Int>>): Long {
    if (base <= 0L) return 0L
    var at = 0L
    var t = 0L
    for ((hi, bp) in scale) {
        if (base <= at) break
        val part = minOf(base, hi) - at
        t += part * bp
        at += part
    }
    return divRound(t, 1_000_000L) * 100L
}

/** НДФЛ выплаты с накопленной базы [ytd]: налог с базы после выплаты минус налог с базы до неё. */
internal fun ndflTax(ytd: Long, amount: Long, scale: List<Pair<Long, Int>>): Long =
    ndflCumulative(ytd + amount, scale) - ndflCumulative(ytd, scale)

/** Условие работы на дату: последнее с `from` не позже даты, до первой записи действует первая. */
/** Выплата состоит только из дневной ставки за целое число дней и НДФЛ.
 * Копейки дневной ставки и целые рубли налога дают дополнительную проверку.
 * Несколько решений или прочие удержания, оставляем исходный прогноз. */
internal fun leaveGrossFromDeposit(base: Long, net: Long, days: Int, district: Long = 0L,
    portion: (Long) -> Long = { 0L }): Long? {
    fun taxFor(gross: Long): Long {
        val share = portion(gross)
        return ndflTax(base,gross - share,NDFL_MAIN_SCALE) + ndflTax(district,share,NDFL_DISTRICT_SCALE)
    }
    if (net !in 1..10000000000L || days <= 0) return null
    var due = 0L
    repeat(24) {
        val candidate = taxFor(net + due)
        if (candidate == due) {
            // При ставках до 22% два решения могут быть только соседними рублями.
            return listOf(due - 100L, due, due + 100L).filter { tax ->
                tax >= 0L && (net + tax) % days == 0L &&
                    taxFor(net + tax) == tax
            }.singleOrNull()?.let { net + it }
        }
        due = candidate
    }
    return null
}

private fun termOn(terms: List<JobTerms>, date: Date): JobTerms =
    terms.lastOrNull { it.from <= date } ?: terms.first()

private fun pctOf(amount: Long, bp: Int): Long = roundMulDiv(amount, bp.toLong(), BP_DEN)

/**
 * Оплата сверхурочных за день (ст. 152 ТК): первые 2 часа не меньше 1,5 часовой ставки, дальше
 * 2 ставки. Часовая ставка = оклад ÷ норма часов месяца. Формула в минутах, без дробей:
 * оклад × (3 × первые + 4 × остальные) / (норма × 120).
 */
private fun overtimePay(salary: Kop, minutes: Int, normHours: Int): Kop {
    if (minutes <= 0 || normHours <= 0) return Kop(0)
    val first = minOf(minutes, 120)
    val rest = minutes - first
    return Kop(divRound(salary.v * (3L * first + 4L * rest), normHours * 120L))
}

/** Начисление месяца до НДФЛ и разбиение аванса на основную и районную базы. */
/** Часы дней по норме календаря: пятидневка 8, шестидневка 7 в будни и 5 в субботу. */
private fun hourlyMinutes(calendar: ProductionCalendar, six: Boolean, days: List<Date>): Long =
    days.sumOf { calendar.dayHours(it, six).toLong() * 60L }

/** Оплата по часам куска: ставка условия, иначе оклад ÷ норма часов месяца; округление одно на кусок. */
private fun hourlyPay(calendar: ProductionCalendar, six: Boolean, t: JobTerms, days: List<Date>, normHours: Int): Long {
    val minutes = hourlyMinutes(calendar, six, days)
    if (minutes <= 0L) return 0L
    return if (t.hourlyRate.v > 0L) {
        divRound(t.hourlyRate.v * minutes, 60L)
    } else if (t.salary.v > 0L) {
        divRound(t.salary.v * minutes, 60L * maxOf(1, normHours))
    } else {
        0L
    }
}

private data class WorkAccruedMonth(
    val ym: YearMonth,
    val lines: List<FinanceCalendarPayLine>,
    val gross: Kop,
    val mainBase: Kop,
    val districtBase: Kop,
    val advanceMain: Kop,
    val advanceDistrict: Kop,
    /** Начислено по каждому куску месяца со своими условиями: для среднего заработка (ПП 922, п. 16). */
    val pieces: List<Pair<JobTerms, Kop>> = emptyList(),
    /** Норма рабочих дней месяца и сколько из них отработано. */
    val normDays: Int = 0,
    val workedDays: Int = 0,
    /** Рабочие дни месяца на больничном и в отпуске без сохранения: оклад за них не начислен. */
    val sickDays: Int = 0,
    val unpaidDays: Int = 0,
    /** Оклад по отработанным дням без премий, сверхурочных, выходных и надбавок. */
    val base: Kop = Kop(0),
    /** Регулярные гарантированные премии месяца и их строки по названиям. */
    val bonus: Kop = Kop(0),
    val bonusLines: List<FinancePayslipLine> = emptyList(),
    val annual: Kop = Kop(0),
    val tripGross: Kop = Kop(0),
    val tripAdvance: Kop = Kop(0),
    val overtime: Kop = Kop(0),
    val weekend: Kop = Kop(0),
    val district: Kop = Kop(0),
    val north: Kop = Kop(0),
) {
    val advanceGross: Kop get() = advanceMain + advanceDistrict
    val salaryMain: Kop get() = mainBase - advanceMain
    val salaryDistrict: Kop get() = districtBase - advanceDistrict
    val salaryGross: Kop get() = salaryMain + salaryDistrict
}

private data class WorkMonthOutcome(val value: WorkAccruedMonth? = null, val problem: String? = null)

private data class PaymentDraft(
    val ym: YearMonth,
    val kind: FinanceSalaryPaymentKind,
    val date: Date,
    val mainBase: Kop,
    val districtBase: Kop,
    val gross: Kop,
    val ref: String,
    val order: Int,
    /** Заполнено только у разовой премии: из него FinanceCalendarPay.once строит строку календаря. */
    val once: FinanceCalendarOnceBonus? = null,
    /** Заполнено только у отпускных: начало отпуска и оформление строки календаря. */
    val vacation: Vacation? = null,
    /** Заполнено только у отпускных: начало, оплачиваемые дни и средний для экрана выплат. */
    val vacationInfo: FinanceSalaryVacation? = null,
    /** Заполнено только у больничного: его дни и признак части СФР. */
    val sick: SickLeave? = null,
    val sickSfr: Boolean = false,
    /** Готовый НДФЛ отдельного агента (часть СФР): 13% с выплаты, базу работы не меняет. */
    val flatNdfl: Kop? = null,
)

/** Дни отпуска включительно. */
private fun vacationDays(v: Vacation): Int = (v.end.epochDay - v.start.epochDay + 1).toInt()

/** Оплачиваемые дни отпуска: календарные дни без нерабочих праздничных дней внутри (ст. 112 и 120 ТК). */
private fun paidVacationDays(v: Vacation, calendar: ProductionCalendar): Int =
    (0 until vacationDays(v)).count { !calendar.isHoliday(v.start.plusDays(it.toLong())) }

/** День занят другим отпуском, больничным или отпуском без сохранения: в среднем не считается. */
private fun otherLeave(job: Job, d: Date, v: Vacation): Boolean =
    job.vacations.any { it.start != v.start && d >= it.start && d <= it.end } ||
        job.sick.any { d >= it.start && d <= it.end } ||
        job.unpaid.any { d >= it.start && d <= it.end }

/** Повышение оклада «для всех» после куска [index] умножает начисленное (ПП 922, п. 16). */
private fun raisedForAverage(history: List<JobTerms>, index: Int, amount: Long, until: Date): Long {
    if (index < 0) return amount
    var x = amount
    for (i in index + 1 until history.size) {
        val r = history[i]
        val was = history[i - 1].salary.v
        if (r.raiseForAll && r.from <= until && r.salary.v > was && was > 0) {
            x = divRound(x * r.salary.v, was)
        }
    }
    return x
}

/**
 * Базы НДФЛ с 1 января до начала учёта действуют, только если учёт начат не с января и работа
 * шла до него; иначе это чужой год или работа, начатая одновременно с учётом.
 */
private fun manualBaseApplies(job: Job, planStart: YearMonth): Boolean {
    if (job.baseMain.v == 0L && job.baseDistrict.v == 0L) return false
    if (planStart.m == 1) return false
    val s = job.startedAt
    if (s != null && s >= planStart.first) return false
    return true
}

/** Начислено за месяц для среднего заработка с учётом повышений «для всех» после месяца. */
private fun averageEarnings(job: Job, a: WorkAccruedMonth, until: Date): Long {
    // В gross входят дни, уже оплаченные по среднему. Не включаем их повторно.
    if (job.terms.none { it.raiseForAll }) return a.pieces.sumOf { it.second.v }
    val hist = job.terms.sortedBy { it.from }
    return a.pieces.sumOf { (t, g) -> raisedForAverage(hist, hist.indexOf(t), g.v, until) }
}

/**
 * Средний дневной заработок для отпускных (ст. 139 ТК, ПП 922). Порядок как в старом PayrollBook:
 * 1. Заработок за 12 месяцев введён вручную ([Job.earnings12]) - по нему.
 * 2. Иначе свои начисления за 12 месяцев до месяца отпуска: начислено делить на
 *    29,3 × полные месяцы + 29,3 × отработанные календарные дни / дни месяца (точная дробь).
 *    Месяцы до начала работы не берутся; дни другого отпуска, больничного и «без сохранения»
 *    исключаются (п. 5).
 * 3. Нет заработка в расчётном периоде - по начисленному за отработанные дни месяца начала (п. 8).
 * 4. И его нет - от оклада на начало отпуска с районным и северной делить на 29,3 (п. 9).
 */
private fun vacationAverage(
    job: Job,
    v: Vacation,
    monthOf: (YearMonth, Date?) -> WorkMonthOutcome,
): Pair<Long, String?> {
    val manual = job.earnings12
    if (manual.v > 0L) return divRound(manual.v * 10, 12L * AVG_DEN) to null
    var annual = 0L
    var norm = 0L
    var eligibleWork = 0L
    val start = job.startedAt
    var earned = 0L
    var dayNum = 0L
    var m = v.start.ym.prev()
    var i = 0
    while (i < 12) {
        if (start == null || m >= start.ym) {
            val outcome = monthOf(m, null)
            val a = outcome.value
            if (a == null) return 0L to (outcome.problem ?: "месяц $m не посчитан")
            earned += averageEarnings(job, a, v.start)
            val sheet = job.sheets.firstOrNull { it.ym == m }
            // Годовая премия из табеля выплачена отдельно от обычной зарплаты.
            norm += a.normDays
            eligibleWork += a.workedDays
            val bonus = termOn(job.terms, m.first).bonuses.filter { it.guaranteed && it.payDate?.ym == m }
            if (bonus.isNotEmpty() && bonus.all { it.onWorked }) earned += a.annual.v
            else annual += a.annual.v
            val eligible = m.dates().filter { d -> (start == null || d >= start) && !otherLeave(job, d, v) }
            val excluded = eligible.count { d -> job.trips.any { d in it.start..it.end } }
            val documented = sheet?.rows.orEmpty().filter { it.kind == TRIP }.sumOf { it.units }
            val counted = (eligible.size - maxOf(excluded, documented)).coerceAtLeast(0)
            dayNum += AVG_MONTH_DAYS * counted * (COMMON_MONTH_DAYS / m.days)
        }
        m = m.prev()
        i++
    }
    if (norm > 0) earned += roundMulDiv(annual, minOf(eligibleWork, norm), norm)
    if (earned > 0 && dayNum > 0) return divRound(earned * 100 * COMMON_MONTH_DAYS, dayNum) to null
    // П. 8: заработка в расчётном периоде нет - по начисленному за отработанные дни месяца начала отпуска.
    val month = v.start.ym
    val worked = month.dates().count { d -> d < v.start && (start == null || d >= start) && !otherLeave(job, d, v) && job.trips.none { d in it.start..it.end } }
    val outcome = monthOf(month, v.start)
    val a = outcome.value
    if (a == null) return 0L to (outcome.problem ?: "месяц $month не посчитан")
    if (a.gross.v > 0L && worked > 0) {
        val dayNum8 = AVG_MONTH_DAYS * worked * (COMMON_MONTH_DAYS / month.days)
        return divRound(a.gross.v * 100 * COMMON_MONTH_DAYS, dayNum8) to null
    }
    // П. 9: от оклада на начало отпуска с районным коэффициентом и северной надбавкой.
    val t = termOn(job.terms, v.start)
    val full = t.salary.v + pctOf(t.salary.v, t.districtBp.v) + pctOf(t.salary.v, t.northBp.v)
    return divRound(full * 10, AVG_DEN) to null
}

/** Предельные базы для пособия по временной нетрудоспособности (ФЗ 255-ФЗ, ст. 14). */
private val SICK_LIMITS: List<Pair<Int, Kop>> = listOf(
    2022 to rub(1_032_000),
    2023 to rub(1_917_000),
    2024 to rub(2_225_000),
    2025 to rub(2_759_000),
    2026 to rub(2_979_000),
)

/** МРОТ на 1 января года: им ограничен минимум пособия и стаж меньше шести месяцев. */
private val SICK_MROTS: List<Pair<Int, Kop>> = listOf(
    2024 to rub(19_242),
    2025 to rub(22_440),
    2026 to rub(27_093),
)

/** Значение по году: неизвестный будущий год берёт последнюю известную строку, ранний - первую. */
private fun sickYearValue(table: List<Pair<Int, Kop>>, year: Int): Kop =
    table.lastOrNull { it.first <= year }?.second ?: table.first().second

private fun sickLimit(year: Int): Kop = sickYearValue(SICK_LIMITS, year)

private fun sickMrot(year: Int): Kop = sickYearValue(SICK_MROTS, year)

/** Процент пособия по страховому стажу: до 5 лет 60%, 5-8 лет 80%, от 8 лет 100%; не указан - 60%. */
private fun sickPctBp(months: Int?): Int {
    val years = (months ?: 0) / 12
    return when {
        years >= 8 -> 10_000
        years >= 5 -> 8_000
        else -> 6_000
    }
}

private const val SICK_PERIOD_DAYS = 730L
private const val SICK_EMPLOYER_DAYS = 3
private const val SICK_SHORT_SENIORITY_MONTHS = 6
private const val NDFL_SFR_BP = 1300

/** Минимальный средний дневной заработок: МРОТ x 24 / 730 с районным коэффициентом. */
private fun sickMinDaily(mrot: Kop, districtBp: Int): Long =
    divRound(mrot.v * 24L * (10_000L + districtBp), SICK_PERIOD_DAYS * 10_000L)

/** Дата выплаты отпускных: с тремя полными днями до начала с переносом с выходного по условиям. */
private fun vacationPayDate(job: Job, v: Vacation, shift: (Date) -> Date): Date {
    val wanted = v.start.plusDays(-VACATION_DAYS_BEFORE.toLong())
    val active = termOn(job.terms, v.start)
    return if (active.shiftPayday) shift(wanted) else wanted
}

/** Заработок года расчётного периода больничного: ручной [Job.earningsByYear] важнее расчёта. */
private data class SickYearEarnings(val year: Int, val earned: Kop, val limit: Kop)

/**
 * Заработок календарного года [year] для пособия: введённый вручную [Job.earningsByYear]
 * важнее расчёта; иначе начисления за месяцы года (с месяца приёма) плюс отпускные,
 * выплаченные в этом году. Ошибка месяца или среднего возвращается причиной, а не нулём.
 */
private fun sickYearEarnings(
    job: Job,
    year: Int,
    monthOf: (YearMonth, Date?) -> WorkMonthOutcome,
    shift: (Date) -> Date,
    vacationGross: (Vacation) -> Pair<Kop, String?>,
): Pair<SickYearEarnings?, String?> {
    val manual = job.earningsByYear[year]
    if (manual != null) return SickYearEarnings(year, manual, sickLimit(year)) to null
    val start = job.startedAt
    var earned = 0L
    for (m in 1..12) {
        val ym = YearMonth(year, m)
        if (start != null && ym.last < start) continue
        val out = monthOf(ym, null)
        val a = out.value ?: return null to (out.problem ?: "месяц $ym не посчитан")
        earned += a.gross.v
    }
    for (v in job.vacations) {
        if (vacationPayDate(job, v, shift).y != year) continue
        val (gross, problem) = vacationGross(v)
        if (problem != null) return null to "отпускные $year: $problem"
        earned += gross.v
    }
    return SickYearEarnings(year, Kop(earned), sickLimit(year)) to null
}

/** Начисление отпускных [v]: средний дневной заработок умножить на оплачиваемые дни. */
private fun vacationGrossOf(
    job: Job,
    v: Vacation,
    calendar: ProductionCalendar,
    monthOf: (YearMonth, Date?) -> WorkMonthOutcome,
): Pair<Kop, String?> {
    val days = paidVacationDays(v, calendar)
    if (days <= 0) return Kop(0) to null
    val (avg, problem) = vacationAverage(job, v, monthOf)
    if (problem != null) return Kop(0) to problem
    return Kop(avg * days) to null
}

/**
 * Чистый генератор доходов от работы из [Profile] по правилам, проверенным старым payroll,
 * но без его вызовов.
 *
 * Расчёт ведётся независимо для каждой работы: пятидневка или шестидневка без почасовой
 * оплаты, смена графика берётся на первое число месяца; приём и увольнение [Job.endedOn] могут
 * быть внутри окна. Отпуск без сохранения [Job.unpaid] уменьшает отработанные дни
 * оклада и аванса за дни 1-15 так же, как отпуск, но не оплачивается и не даёт выплаты; если все
 * дни до 16-го без сохранения, аванс долей или суммой равен нулю. Условия работы могут меняться: каждый кусок месяца считается со
 * своими окладом, районным и северным коэффициентами. Поддержаны аванс за отработанные дни
 * 1-15 (по умолчанию), аванс долей или фиксированной суммой, день выплаты, перенос с выходного
 * и декабрьский день зарплаты. НДФЛ считается по накопленной с начала года базе по прогрессивной
 * шкале: основная 13/15/18/20/22 процента с порогами 2,4/5/20/50 млн, районная 13/15 процентов
 * с порогом 5 млн (одно округление на всю базу, налог выплаты это разность налогов базы после
 * и до неё). В год начала учёта, если он начат не с января и работа шла до него, база стартует
 * с введённых [Job.baseMain] и [Job.baseDistrict]; при старте работы с начала учёта или в январе
 * они не берутся. Разовая гарантированная
 * премия фиксированной суммой с датой выплаты [Bonus.payDate] приходит отдельной выплатой,
 * с районным и северным коэффициентами условий на дату выплаты и НДФЛ из того же годового
 * контура; она входит в базы года по своей дате и не меняет листки месяцев. Регулярные
 * премии (без даты выплаты) приходят с зарплатой в свои месяцы. Работа в выходной [Job.weekendWork] оплачивается по
 * ст. 153 ТК: вдвое дневной ставки или один раз с отгулом; дневная ставка это оклад условия
 * на дату выхода делить на норму рабочих дней месяца, доплата входит в основную базу НДФЛ и
 * в базу районного и северного коэффициентов, аванс не меняет.
 *
 * Отпуска [Job.vacations]: дни отпуска уменьшают отработанные дни оклада и аванса за дни, а из
 * среднего заработка за 12 месяцев исключается другой отпуск (ПП 922, п. 5). Отпускные
 * считаются по ст. 139 ТК и ПП 922: вручную введённый заработок [Job.earnings12] важнее
 * расчёта; иначе свои начисления за 12 месяцев до месяца отпуска; если их нет - месяц начала
 * отпуска (п. 8); иначе оклад с коэффициентами (п. 9). Оплачиваются календарные дни без
 * нерабочих праздников (ст. 112, 120 ТК). Отпускные приходят за четыре календарных дня до начала
 * с переносом с выходного по условиям на эту дату, входят в основную базу НДФЛ по дате выплаты
 * и не меняют листок месяца. Приём внутри среза поддержан: дни до [Job.startedAt] не работают,
 * аванс не датируется раньше приёма, а свой декабрьский день зарплаты раньше приёма уступает
 * обычному дню следующего месяца.
 *
 * Больничные [Job.sick]: дни болезни уменьшают отработанные дни оклада и аванса, как отпуск,
 * а из среднего заработка исключаются. Пособие по 255-ФЗ: расчётный период - два календарных
 * года перед годом болезни, ручной [Job.earningsByYear] важнее своих начислений (к ним
 * добавляются отпускные этих лет); год ограничен предельной базой, средний дневной не ниже
 * МРОТ с районным коэффициентом, процент по стажу 60/80/100, при стаже меньше шести месяцев
 * день ограничен МРОТ месяца. Первые три календарных дня платит работодатель (ближайшая
 * выплата после закрытия, входит в основную базу НДФЛ), остальные - СФР на десятый рабочий
 * день (отдельный агент, 13% с выплаты).
 *
 * Увольнение [Job.endedOn]: последний рабочий день включительно. Дни после него не оплачиваются
 * окладом, авансом, выходными и сверхурочными; отпуск и больничный обрезаются по нему. Аванс
 * не платится, если его дата не раньше последнего рабочего дня: всё заработанное приходит
 * окончательным расчётом. Зарплата, обычная дата которой позже увольнения, приходит в последний
 * рабочий день (ст. 140 ТК). Разовая премия с датой выплаты после него не приходит. Сверхурочные,
 * часы, вахта, удержания, факты и листки-факты дают gap.
 */
internal fun profileWorkIncome(
    profile: Profile,
    planStart: YearMonth,
    calcLast: YearMonth,
    asOf: Date,
): FinanceProfileWork {
    if (profile.jobs.isEmpty()) return FinanceProfileWork()
    val gaps = ArrayList<FinanceGap>()
    fun gap(detail: String) {
        gaps += FinanceGap(code = FinanceGapCode.JOB_OUT_OF_SLICE, blocking = true, detail = detail)
    }

    if (profile.jobs.size > 1) {
        if (profile.jobs.distinctBy { it.id }.size != profile.jobs.size) {
            gap("Две работы имеют одинаковый идентификатор. Проверьте список работ.")
            return FinanceProfileWork(gaps = gaps)
        }
        val jobs = profile.jobs.map { job ->
            profileWorkIncome(profile.copy(jobs = listOf(job)), planStart, calcLast, asOf)
        }
        val errors = jobs.flatMap { it.gaps }
        if (errors.isNotEmpty()) return FinanceProfileWork(gaps = errors)
        return FinanceProfileWork(
            entries = jobs.flatMap { it.entries }.sortedBy { it.date },
            operations = jobs.flatMap { it.operations }.sortedBy { it.date },
            payments = jobs.flatMap { it.payments }.sortedBy { it.date },
            payslips = jobs.flatMap { it.payslips }.sortedBy { it.ym },
        )
    }
    val job = profile.jobs.first()
    val key = job.id.v
    val slipStart = planStart.prev()
    val windowFirst = planStart.first
    val windowLast = calcLast.last

    // Работа без своего счёта платит на «Наличные» ([Profile.cashAccountId]): то же правило
    // старого движка (B-115, B-314), иначе старый файл с работой без счёта стал бы blocked.
    // Если счёта «Наличные» в профиле нет, выплаты остаются общей суммой, как в старом
    // движке (FIN-MONEY-AGGREGATE): доход входит в календарь и план, но ни на один счёт не
    // приходит. Явно заданный чужой счёт по-прежнему gap: его подменять нельзя.
    val account = job.account ?: profile.cashAccountId().takeIf { id -> profile.accounts.any { it.id == id } }
    if (account != null && profile.accounts.none { it.id == account }) {
        gap("работа $key: счёт ${account.v} не входит в срез")
    }
    // График: история [Job.scheduleHistory] действует с первого числа своего месяца, до первой
    // записи - первая запись (как Job.scheduleOn). Почасовая оплата пятидневки и шестидневки
    // входит в срез; сменные и вахтовые режимы не входят.
    val schedules = if (job.scheduleHistory.isEmpty()) {
        listOf(JobSchedule(job.startedAt ?: job.terms.first().from, job.mode, job.hourly, job.cycle))
    } else {
        job.scheduleHistory
    }
    for (s in schedules) {
        if (s.mode != WorkMode.FIVE && s.mode != WorkMode.SIX) {
            gap("работа $key: график ${s.mode} не входит в срез")
        }
        if (s.hourly && s.cycle.active) gap("работа $key: почасовая оплата по сменному циклу не входит в срез")
    }
    for (t in job.terms) {
        if (t.watchDaily.v != 0L) gap("работа $key: вахтовая надбавка не входит в срез")
    }
    if (gaps.isNotEmpty()) return FinanceProfileWork(gaps = gaps.toList())

    // Правки календаря человека (свой рабочий или нерабочий день) действуют тем же календарём,
    // что считает оклад, аванс, отпускные, пособия и перенос дней выплат: как в старом Engine,
    // где PayrollBook получал calendar с правками.
    val calendar = profile.calendarEdits.fold(ProductionCalendar.russia()) { c, e -> c.withEdit(e.date, e.working) }
    val shift: (Date) -> Date = { d -> calendar.shiftBack(d) }
    fun sixOn(ym: YearMonth): Boolean {
        val mode = if (job.scheduleHistory.isEmpty()) {
            job.mode
        } else {
            (job.scheduleHistory.lastOrNull { it.from <= ym.first } ?: job.scheduleHistory.first()).mode
        }
        return mode == WorkMode.SIX
    }
    fun hourlyOn(ym: YearMonth): Boolean {
        if (job.scheduleHistory.isEmpty()) return job.hourly
        return (job.scheduleHistory.lastOrNull { it.from <= ym.first } ?: job.scheduleHistory.first()).hourly
    }
    val tripJob = if (job.trips.none { it.daily.v == 0L }) job else job.copy(
        trips = job.trips.map { trip ->
            if (trip.daily.v > 0) trip else trip.copy(daily = estimatedTripDaily(job, trip.start, calendar).coerceAtMost(Kop(1000000000L)))
        },
    )
    // Увольнение: последний рабочий день [endedOn] включительно. Дни после него не оплачиваются,
    // отпуска и больничные обрезаются по нему, а окончательный расчёт приходит не позже него
    // (ст. 140 ТК). Для начисления это тот же Job, но с обрезанными отпусками и больничными.
    val endedOn = job.endedOn
    val endExclusive: Date? = endedOn?.plusDays(1)
    val accrualJob: Job = if (endedOn == null) {
        tripJob
    } else {
        tripJob.copy(
            vacations = job.vacations.filter { it.start <= endedOn }
                .map { if (it.end > endedOn) it.copy(end = endedOn) else it },
            sick = job.sick.filter { it.start <= endedOn }
                .map { if (it.end > endedOn) it.copy(end = endedOn) else it },
        )
    }
    val payRules = job.terms.map { t ->
        FinanceCalendarRule(t.from, FinanceCalendarPayRule(t.advanceDay, t.salaryDay, t.shiftPayday, t.decSalaryDay))
    }
    val monthCache = HashMap<YearMonth, WorkMonthOutcome>()
    fun monthOf(ym: YearMonth, untilExclusive: Date? = null): WorkMonthOutcome =
        if (untilExclusive == null) {
            monthCache.getOrPut(ym) {
                // Аванс не платится, если его дата не раньше последнего рабочего дня: всё
                // заработанное приходит окончательным расчётом (правило старого Payroll).
                val suppressAdvance = if (endedOn != null && endExclusive != null) {
                    val (advanceDate, _) = FinanceCalendarPay.payDates(ym, payRules, shift, job.startedAt, endedOn)
                    advanceDate >= endExclusive
                } else {
                    false
                }
                accrueWorkMonth(ym, accrualJob, sixOn(ym), hourlyOn(ym), calendar, endExclusive, suppressAdvance = suppressAdvance)
            }
        } else {
            accrueWorkMonth(ym, accrualJob, sixOn(ym), hourlyOn(ym), calendar, untilExclusive)
        }

    val accruals = LinkedHashMap<YearMonth, WorkAccruedMonth>()
    var month = slipStart
    while (month <= calcLast) {
        val outcome = monthOf(month)
        val problem = outcome.problem
        if (problem != null) {
            gap("работа $key, $month: $problem")
            break
        }
        val value = outcome.value
        if (value == null) {
            gap("работа $key, $month: месяц не посчитан")
            break
        }
        accruals[month] = value
        month = month.next()
    }
    if (gaps.isNotEmpty()) return FinanceProfileWork(gaps = gaps.toList())

    // Даты выплат даёт тот же FinanceCalendarPay: сначала с нулевым НДФЛ и полным авансом,
    // чтобы получить даты, потом с посчитанным НДФЛ. Суммы строк второго прохода те же.
    val provisional = FinanceCalendarPay.schedule(
        key = key,
        slips = accruals.map { (ym, a) -> FinanceCalendarPayslip(ym, a.lines, Kop(0), a.advanceGross) },
        rules = payRules,
        shift = shift,
        notBefore = job.startedAt,
        notAfter = endedOn,
    )
    if (provisional.problems.isNotEmpty()) {
        gap("работа $key: листок не сошёлся при расчёте дат: ${provisional.problems.first()}")
        return FinanceProfileWork(gaps = gaps.toList())
    }
    val dateByRef = provisional.entries.associateBy { it.ref }

    val history = job.sheets.associate { it.ym to profile.wageCalculation(job, it) }
    val average = AverageTax(job, history)
    val splitByRef = mutableMapOf<String, Long>()
    val cumulative = mutableMapOf<String, Pair<Long, Long>>()
    val drafts = ArrayList<PaymentDraft>()
    for ((ym, a) in accruals) {
        if (a.advanceGross.v > 0L) {
            val ref = FinanceCalendarPay.advanceRef(key, ym)
            val date = dateByRef[ref]?.date
            // Аванс месяца начала плана входит в расчёт НДФЛ и листок, даже если его дата
            // раньше первого числа окна: старый расчёт учитывает его так же.
            if (date != null && (ym >= planStart || (date >= windowFirst && date <= windowLast))) {
                drafts += PaymentDraft(ym, FinanceSalaryPaymentKind.ADVANCE, date, a.advanceMain, a.advanceDistrict, a.advanceGross, ref, 1)
            }
        }
        if (a.salaryGross.v > 0L) {
            val ref = FinanceCalendarPay.salaryRef(key, ym)
            val date = dateByRef[ref]?.date
            // Зарплата последнего месяца начисления приходит уже за концом календаря, но её
            // НДФЛ нужен листку этого месяца; в выплаты снимка она не попадёт (их режет visible).
            if (date != null && (ym >= planStart || (date >= windowFirst && date <= windowLast))) {
                drafts += PaymentDraft(ym, FinanceSalaryPaymentKind.SALARY, date, a.salaryMain, a.salaryDistrict, a.salaryGross, ref, 0)
            }
        }
    }

    // Разовые гарантированные премии фиксированной суммой: выплата в свою дату, один раз на
    // пару «название + дата», только если премия есть в условиях, действующих на эту дату.
    val bonusDrafts = ArrayList<PaymentDraft>()
    val seenBonus = HashSet<String>()
    for (t in job.terms) {
        for (b in t.bonuses) {
            val payDate = b.payDate ?: continue
            if (!b.guaranteed || b.fixed.v <= 0L) continue
            if (!seenBonus.add("${b.name}|$payDate")) continue
            val active = termOn(job.terms, payDate)
            val current = active.bonuses.firstOrNull {
                it.name == b.name && it.payDate == payDate && it.guaranteed && it.fixed.v > 0L
            } ?: continue
            if (job.startedAt?.let { payDate < it } == true) continue
            // Премия с датой выплаты после последнего рабочего дня не приходит: работа на эту
            // дату уже не идёт (проверяется исходная дата до переноса с выходного).
            if (endedOn?.let { payDate > it } == true) continue
            val once = FinanceCalendarOnceBonus(
                name = current.name,
                payDate = payDate,
                fixed = current.fixed,
                districtBp = if (current.withCoefficients && !current.coefficientsWithSalary) active.districtBp.v else 0,
                northBp = if (current.withCoefficients && !current.coefficientsWithSalary) active.northBp.v else 0,
                shiftPayday = active.shiftPayday,
            )
            val shifted = if (active.shiftPayday) shift(payDate) else payDate
            if (shifted < windowFirst || shifted > windowLast) continue
            bonusDrafts += PaymentDraft(
                ym = shifted.ym,
                kind = FinanceSalaryPaymentKind.BONUS,
                date = shifted,
                mainBase = current.fixed,
                districtBase = Kop(once.district.v + once.north.v),
                gross = once.gross,
                ref = "bonus:$key:$shifted:${current.name}",
                order = 7,
                once = once,
            )
        }
    }
    drafts += bonusDrafts

    // Отпускные: оплачиваемые календарные дни без праздников по среднему дневному заработку,
    // выплата за четыре календарных дня до начала с переносом с выходного по условиям на дату начала.
    val vacationDrafts = ArrayList<PaymentDraft>()
    for (v in accrualJob.vacations) {
        val days = paidVacationDays(v, calendar)
        if (days <= 0) continue
        val date = vacationPayDate(job, v, shift)
        if (date < windowFirst || date > windowLast) continue
        val sourceRate = job.sheets.flatMap { it.rows }.filter {
            it.kind == LEAVE && it.leaveStart == v.start && !it.revision
        }.map { it.daily.v }.distinct().singleOrNull()
        val (avg, problem) = if (sourceRate != null) sourceRate to null
            else vacationAverage(job, v) { ym, until -> monthOf(ym, until) }
        if (problem != null) {
            gap("работа $key, отпуск ${v.start}: $problem")
            continue
        }
        val gross = Kop(avg * days)
        vacationDrafts += PaymentDraft(
            ym = v.start.ym,
            kind = FinanceSalaryPaymentKind.VACATION,
            date = date,
            mainBase = gross,
            districtBase = Kop(0),
            gross = gross,
            ref = "vacation:$key:${v.start}",
            order = 2,
            vacation = v,
            vacationInfo = FinanceSalaryVacation(v.start, days, Kop(avg)),
        )
    }
    if (gaps.isNotEmpty()) return FinanceProfileWork(gaps = gaps.toList())
    drafts += vacationDrafts

    // Больничные: пособие по 255-ФЗ. Дни больничного уже уменьшили оклад и аванс, как отпуск.
    // Работодатель платит первые три календарных дня, СФР - остальные. Часть работодателя
    // входит в основную базу НДФЛ по дате выплаты; часть СФР - отдельный агент, 13% с выплаты.
    // Расчётный период - два календарных года перед годом начала болезни.
    val sickDrafts = ArrayList<PaymentDraft>()
    val isWorkday: (Date) -> Boolean = { d -> calendar.isWorkday(d) }
    for (l in accrualJob.sick) {
        val leaveDays = (l.end.epochDay - l.start.epochDay + 1).toInt()
        if (leaveDays <= 0) continue
        val active = termOn(job.terms, l.start)
        val empDate = FinanceCalendarPay.employerPayday(l.end, payRules, shift, job.startedAt, endedOn)
        val sfrDate = FinanceCalendarPay.sickSfrDate(l.end, isWorkday)
        val empVisible = empDate >= windowFirst && empDate <= windowLast
        val sfrVisible = sfrDate >= windowFirst && sfrDate <= windowLast
        if (!empVisible && !sfrVisible) continue

        var problem: String? = null
        val years = ArrayList<SickYearEarnings>()
        for (y in listOf(l.start.y - 2, l.start.y - 1)) {
            val (value, why) = sickYearEarnings(accrualJob, y, ::monthOf, shift) { v ->
                vacationGrossOf(accrualJob, v, calendar, ::monthOf)
            }
            if (value == null) {
                problem = why
                break
            }
            years += value
        }
        if (problem != null) {
            gap("работа $key, больничный ${l.start}: $problem")
            continue
        }

        val counted = years.sumOf { minOf(it.earned.v, it.limit.v) }
        val avg = divRound(counted, SICK_PERIOD_DAYS)
        val mrot = sickMrot(l.start.y)
        val minDaily = sickMinDaily(mrot, active.districtBp.v)
        val baseDaily = maxOf(avg, minDaily)
        val daily = roundMulDiv(baseDaily, sickPctBp(job.seniorityMonths).toLong(), BP_DEN)
        val employerDays = minOf(leaveDays, SICK_EMPLOYER_DAYS)
        // Стаж меньше шести месяцев: за день не больше МРОТ с районным коэффициентом,
        // делённого на дни месяца этого дня (ст. 7 ч. 6).
        val monthCap: Long? = if (job.seniorityMonths != null && job.seniorityMonths < SICK_SHORT_SENIORITY_MONTHS) {
            divRound(mrot.v * (10_000L + active.districtBp.v), BP_DEN)
        } else {
            null
        }
        val amounts = (0 until leaveDays).map { i ->
            val d = l.start.plusDays(i.toLong())
            if (monthCap == null) daily else minOf(daily, divRound(monthCap, d.ym.days.toLong()))
        }
        val employerGross = amounts.take(employerDays).sum()
        val sfrGross = amounts.drop(employerDays).sum()
        if (empVisible && employerGross > 0L) {
            sickDrafts += PaymentDraft(
                ym = l.start.ym,
                kind = FinanceSalaryPaymentKind.SICK_EMPLOYER,
                date = empDate,
                mainBase = Kop(employerGross),
                districtBase = Kop(0),
                gross = Kop(employerGross),
                ref = "sick:$key:${l.start}",
                order = 3,
                sick = l,
            )
        }
        if (sfrVisible && sfrGross > 0L) {
            // СФР - отдельный налоговый агент: 13% с выплаты в целых рублях, базу работы не меняет.
            val sfrNdfl = divRound(roundMulDiv(sfrGross, NDFL_SFR_BP.toLong(), BP_DEN), 100L) * 100L
            sickDrafts += PaymentDraft(
                ym = l.start.ym,
                kind = FinanceSalaryPaymentKind.SICK_SFR,
                date = sfrDate,
                mainBase = Kop(0),
                districtBase = Kop(0),
                gross = Kop(sfrGross),
                ref = "sick:$key:${l.start}:sfr",
                order = 4,
                sick = l,
                sickSfr = true,
                flatNdfl = Kop(sfrNdfl),
            )
        }
    }
    if (gaps.isNotEmpty()) return FinanceProfileWork(gaps = gaps.toList())
    drafts += sickDrafts

    val usesPriorVacation = mutableSetOf<String>()
    val taxByRef = HashMap<String, Long>()
    val allowanceTax = HashMap<String, Long>()
    val revisionTax = HashMap<String, Long>()
    val years = drafts.map { it.date.y }.distinct().sorted()
    for (year in years) {
        val pays = drafts.filter { it.date.y == year }.sortedWith(compareBy<PaymentDraft>({ it.date }, { it.order }))
        // В год начала учёта, если он начат не с января и работа шла до него, база стартует
        // с введённых [Job.baseMain] и [Job.baseDistrict]: всё, что до учёта, уже в них.
        val manual = year == planStart.y && manualBaseApplies(job, planStart)
        var main = if (manual) job.baseMain.v else 0L
        var district = if (manual) job.baseDistrict.v else 0L
        // Облагаемые суточные и сторно не увеличивают зачисление зарплаты.
        // Когда зарплаты нет, долг погашается со следующей выплаты.
        val changes = (job.sheets.map { it.ym } + job.travel.map { it.ym }).distinct()
            .filter { it.y == year && it >= planStart }.sorted()
        var cursor = 0
        var uncollected = 0L
        var leaveUpdated = false
        for (p in pays) {
            val flat = p.flatNdfl
            if (flat != null) {
                taxByRef[p.ref] = flat.v
                continue
            }
            var extra = 0L
            var travel = 0L
            var regionalRevision = 0L
            while (cursor < changes.size) {
                val month = changes[cursor]
                if (month >= p.date.ym && !(month == p.ym && p.kind == FinanceSalaryPaymentKind.SALARY)) break
                val sheet = job.sheets.firstOrNull { it.ym == month }
                if (year >= 2026) regionalRevision += sheet?.rows.orEmpty().filter {
                    it.revision && it.kind == LEAVE
                }.groupBy { it.leaveStart?.ym ?: it.period }.entries.sumOf { (period, values) ->
                    average.portion(period,values.sumOf { it.daily.v * it.units })
                }
                travel += job.travelTaxBase(month).v
                extra += job.travelTaxBase(month).v +
                    sheet?.rows.orEmpty().filter { it.revision }.sumOf { it.daily.v * it.units }
                cursor++
            }
            // Прогноз не переносит разницу с удержаниями по листку на следующий аванс.
            // Для корректировки требуется реальное событие перерасчёта.
            val share = if (year < 2026) 0L else when (p.kind) {
                FinanceSalaryPaymentKind.VACATION -> average.portion(p.ym, p.gross.v)
                FinanceSalaryPaymentKind.SALARY, FinanceSalaryPaymentKind.ADVANCE -> {
                    val sheet = history[p.ym]
                    val first = p.kind == FinanceSalaryPaymentKind.ADVANCE
                    if (sheet != null) {
                        sheet.lines.filter { it.input.kind == TRIP }.groupBy { it.input.period }
                            .entries.sumOf { (period, values) ->
                                val all = values.sumOf { it.amount.v }
                                val advance = values.sumOf { it.input.firstHalf * it.input.daily.v }
                                val early = average.portion(period,advance)
                                if (first) early else average.portion(period,all) - early
                            }
                    } else {
                        val a = accruals.getValue(p.ym)
                        val early = average.portion(p.ym,a.tripAdvance.v)
                        if (first) early else average.portion(p.ym,a.tripGross.v) - early
                    }
                }
                else -> 0L
            }.coerceIn(0L,p.mainBase.v.coerceAtLeast(0L))
            val ownBase = p.mainBase.v - share
            val regionalBase = p.districtBase.v + share
            splitByRef[p.ref] = share
            if (leaveUpdated) usesPriorVacation += p.ref
            val due = ndflTax(main, ownBase + extra - regionalRevision, NDFL_MAIN_SCALE) +
                ndflTax(district, regionalBase + regionalRevision, NDFL_DISTRICT_SCALE) + uncollected
            val collected = due.coerceIn(0L, p.gross.v.coerceAtLeast(0L))
            if (extra != 0L && collected == due && uncollected == 0L) {
                val ordinary = ndflTax(main, ownBase, NDFL_MAIN_SCALE)
                val withTravel = ndflTax(main, ownBase + travel, NDFL_MAIN_SCALE)
                allowanceTax[p.ref] = withTravel - ordinary
                revisionTax[p.ref] = due - withTravel - ndflTax(district,regionalBase,NDFL_DISTRICT_SCALE)
            }
            uncollected = due - collected
            taxByRef[p.ref] = collected
            // Не подменяем рассчитанные отпускные фактом. Уточняется только база
            // следующих выплат, если известный перевод однозначно задаёт её.
            val leave = p.vacationInfo
            val fact = if (leave != null && extra == 0L && uncollected == 0L &&
                job.sheets.none { it.ym == p.date.ym }) {
                profile.facts.singleOrNull { it.ref == p.ref && it.date == p.date && it.date <= asOf &&
                    it.recordedAt <= asOf && it.movedTo == null && it.differences.isEmpty() }
            } else null
            val knownGross = if (leave != null && fact != null && fact.amount.v != p.gross.v - collected)
                leaveGrossFromDeposit(main, fact.amount.v, leave.days, district) {
                    if (year >= 2026) average.portion(p.ym,it) else 0L
                } else null
            if (knownGross != null) leaveUpdated = true
            val knownShare = if (knownGross != null && year >= 2026) average.portion(p.ym,knownGross) else share
            main += (knownGross ?: p.mainBase.v) - knownShare + extra - regionalRevision
            district += p.districtBase.v + knownShare + regionalRevision
            cumulative[p.ref] = main to district
        }
    }

    val finalSlips = accruals.map { (ym, a) ->
        val advRef = FinanceCalendarPay.advanceRef(key, ym)
        val salRef = FinanceCalendarPay.salaryRef(key, ym)
        val advVisible = drafts.any { it.ref == advRef }
        val salVisible = drafts.any { it.ref == salRef }
        val advNet = if (advVisible) a.advanceGross.v - (taxByRef[advRef] ?: 0L) else 0L
        val salNet = if (salVisible) a.salaryGross.v - (taxByRef[salRef] ?: 0L) else 0L
        // FinanceCalendarPayslip выводит salaryNet = gross - ndfl - advanceNet. В последнем
        // месяце окна зарплата может прийти уже за календарём: её выплата скрывается нулём,
        // чтобы не создать лишнюю строку за пределами окна; видимые выплаты остаются точными.
        FinanceCalendarPayslip(ym, a.lines, Kop(a.gross.v - advNet - salNet), Kop(advNet))
    }
    val scheduled = FinanceCalendarPay.schedule(
        key, finalSlips, payRules, shift = shift, notBefore = job.startedAt, notAfter = endedOn,
    )
    if (scheduled.problems.isNotEmpty()) {
        gap("работа $key: листок не сошёлся: ${scheduled.problems.first()}")
        return FinanceProfileWork(gaps = gaps.toList())
    }
    val onceEntries = bonusDrafts.mapNotNull { d ->
        val once = d.once ?: return@mapNotNull null
        FinanceCalendarPay.once(key, once.copy(ndfl = Kop(taxByRef[d.ref] ?: 0L)), shift)
    }
    val vacationEntries = vacationDrafts.mapNotNull { d ->
        val v = d.vacation ?: return@mapNotNull null
        val at = termOn(job.terms, v.start)
        FinanceCalendarPay.vacation(
            key,
            FinanceCalendarVacationPay(
                start = v.start,
                gross = d.gross,
                ndfl = Kop(taxByRef[d.ref] ?: 0L),
                shiftPayday = at.shiftPayday,
            ),
            shift,
        )
    }
    val sickEntries = sickDrafts.mapNotNull { d ->
        val l = d.sick ?: return@mapNotNull null
        val ndfl = Kop(taxByRef[d.ref] ?: 0L)
        if (d.sickSfr) {
            FinanceCalendarPay.sickSfr(
                key,
                FinanceCalendarSickSfr(l.start, l.end, d.gross, ndfl),
                isWorkday,
            )
        } else {
            FinanceCalendarPay.sickEmployer(
                key,
                FinanceCalendarSickEmployer(l.start, l.end, d.gross, ndfl),
                payRules,
                shift,
                job.startedAt,
                endedOn,
            )
        }
    }
    val planned = (scheduled.entries + onceEntries + vacationEntries + sickEntries)
        .filter { it.date >= windowFirst && it.date <= windowLast }
        .sortedWith(compareBy({ it.date }, { it.ref }))
    val draftByRef = drafts.associateBy { it.ref }
    // Данные ведомости меняют только движение денег. Начисление и налог остаются
    // независимым прогнозом. Поправка пользователя имеет приоритет в FinanceFacts.
    val documents = profile.payslipFacts.filter { it.job == job.id }
    val deposits = documents.flatMap { it.payments }.filter { it.ref != null }
        .groupBy { it.ref }.mapValues { it.value.singleOrNull() }
    val carries = job.sheets.filter { s -> documents.any { it.ym == s.ym } }
        .associate { FinanceCalendarPay.salaryRef(key, it.ym) to it.closing }
    val balances = job.sheets.mapNotNull { sheet ->
        val doc = documents.singleOrNull { it.ym == sheet.ym } ?: return@mapNotNull null
        val balance = profile.wageBalance(job, sheet, doc) ?: return@mapNotNull null
        if (balance.v <= 0L || balance != sheet.closing) return@mapNotNull null
        FinanceCalendarPay.salaryRef(key, sheet.ym) to balance
    }.toMap()
    val offsets = profile.facts.filter { it.offsetAdvance }.associateBy { it.ref }
    val expected = planned.associateBy { it.ref }
    val unpaid = mutableMapOf<String, Long>()
    for (sheet in job.sheets) {
        val correction = sheet.rows.filter { it.revision }.sumOf { it.daily.v * it.units }
        if (correction == 0L) continue
        val next = planned.firstOrNull { it.date.ym > sheet.ym } ?: continue
        unpaid[next.ref] = (unpaid[next.ref] ?: 0L) + correction
    }
    val revisions = unpaid.toMap()
    for (change in job.payChanges) {
        if (!change.net || change.credited !in planStart..calcLast || job.sheets.any { it.ym == change.credited }) continue
        val ref = if (change.advance) FinanceCalendarPay.advanceRef(key,change.credited)
            else FinanceCalendarPay.salaryRef(key,change.credited)
        if (ref !in expected) {
            gap("Нет выплаты для перерасчёта за " + change.source + ". Выберите другую ведомость.")
            continue
        }
        unpaid[ref] = (unpaid[ref] ?: 0L) + change.delta.v
    }
    for ((ref,delta) in unpaid) {
        if ((expected[ref]?.amount?.v ?: 0L) + delta < 0 && job.payChanges.any { it.net }) {
            gap("Удержание больше выплаты. Разделите его по месяцам.")
        }
    }
    if (gaps.isNotEmpty()) return FinanceProfileWork(gaps = gaps.toList())
    fun calculated(ref: String): Kop {
        val net = expected.getValue(ref).amount.v
        return Kop((net + (unpaid[ref] ?: 0L)).coerceAtLeast(0L))
    }
    val visible = planned.map { e ->
        val deposit = deposits[e.ref]
        val carry = carries[e.ref]
        val draft = draftByRef[e.ref]
        val advanceRef = draft?.let { FinanceCalendarPay.advanceRef(key, it.ym) }
        val advance = expected[advanceRef]?.amount
        val offset = offsets[advanceRef]
        when {
            deposit != null -> e.copy(date = deposit.date, amount = deposit.amount)
            e.ref in balances -> e.copy(amount = balances.getValue(e.ref))
            carry != null && carry.v > 0L -> e.copy(amount = carry)
            draft?.kind == FinanceSalaryPaymentKind.SALARY && offset != null && advance != null ->
                e.copy(amount = Kop(maxOf(0L, calculated(e.ref).v + advance.v - offset.amount.v)))
            e.ref in unpaid -> e.copy(amount = calculated(e.ref))
            else -> e
        }
    }.filter { it.date in windowFirst..windowLast }.sortedWith(compareBy({ it.date }, { it.ref }))
    val payments = visible.mapNotNull { e ->
        val d = draftByRef[e.ref] ?: return@mapNotNull null
        FinanceSalaryPayment(
            jobId = key,
            jobName = job.name,
            ym = d.ym,
            kind = d.kind,
            date = e.date,
            gross = d.gross,
            ndfl = Kop(d.gross.v - expected.getValue(e.ref).amount.v),
            amount = e.amount,
            ref = e.ref,
            vacation = d.vacationInfo,
            calculatedDate = expected.getValue(e.ref).date,
            calculatedAmount = calculated(e.ref),
            allowanceTax = Kop(allowanceTax[e.ref] ?: 0L),
            averageRegional = Kop(splitByRef[e.ref] ?: 0L),
            taxableMainToDate = Kop(cumulative[e.ref]?.first ?: 0L),
            taxableRegionalToDate = Kop(cumulative[e.ref]?.second ?: 0L),
            balanceFromPrior = balances[e.ref],
            leaveHistoryMonths = d.vacation?.let { v ->
                if (job.earnings12.v > 0L || job.sheets.any { s ->
                        s.rows.any { it.kind == LEAVE && it.leaveStart == v.start && !it.revision }
                    }) null
                else generateSequence(v.start.ym.prev()) { it.prev() }.take(12)
                    .count { m -> job.sheets.any { it.ym == m } }
            },
            usesPriorVacation = e.ref in usesPriorVacation,
            revisionNet = Kop((revisions[e.ref] ?: 0L) - (revisionTax[e.ref] ?: 0L)),
        )
    }.sortedWith(compareBy({ it.date }, { it.ref }))
    // Расчётные листки: начисление месяца, его дни и обе выплаты с НДФЛ. Месяц перед началом
    // плана сюда не входит: его аванс уже был до начала учёта, а полного налогового года нет.
    val payslips = accruals.mapNotNull { (ym, a) ->
        if (ym < planStart) return@mapNotNull null
        val advRef = FinanceCalendarPay.advanceRef(key, ym)
        val salRef = FinanceCalendarPay.salaryRef(key, ym)
        val (advDate, salDate) = FinanceCalendarPay.payDates(ym, payRules, shift, job.startedAt, endedOn)
        val advTax = taxByRef[advRef] ?: 0L
        val salTax = taxByRef[salRef] ?: 0L
        val pays = listOf(
            FinancePayslipPay(
                kind = FinanceSalaryPaymentKind.ADVANCE,
                date = advDate,
                gross = a.advanceGross,
                ndfl = Kop(advTax),
                amount = Kop((a.advanceGross.v - advTax + (unpaid[advRef] ?: 0L)).coerceAtLeast(0L)),
            ),
            FinancePayslipPay(
                kind = FinanceSalaryPaymentKind.SALARY,
                date = salDate,
                gross = a.salaryGross,
                ndfl = Kop(salTax),
                amount = Kop((a.salaryGross.v - salTax + (unpaid[salRef] ?: 0L)).coerceAtLeast(0L)),
            ),
        )
        FinancePayslip(
            jobId = key,
            jobName = job.name,
            ym = ym,
            normDays = a.normDays,
            workedDays = a.workedDays,
            sickDays = a.sickDays,
            unpaidDays = a.unpaidDays,
            base = a.base,
            bonus = a.bonus,
            bonusLines = a.bonusLines,
            overtime = a.overtime,
            weekend = a.weekend,
            district = a.district,
            north = a.north,
            gross = a.gross,
            ndfl = Kop(advTax + salTax),
            pays = pays,
        )
    }
    // Без счёта (нет ни счёта работы, ни «Наличных») выплаты не разносятся по счетам: они
    // остаются общей суммой, как в старом движке (FIN-MONEY-AGGREGATE). Строки календаря,
    // выплаты и листки при этом те же, что у работы со счётом.
    val accountId = account?.v
    val operations = if (accountId == null) emptyList() else visible.map { e ->
        FinanceOperation(
            id = e.ref,
            kind = FinanceOperationKind.INCOME,
            date = e.date,
            postings = listOf(FinancePosting(accountId, own = e.amount)),
            purpose = e.title,
        )
    }
    return FinanceProfileWork(
        entries = visible.sortedWith(compareBy({ it.date }, { it.ref })),
        operations = operations,
        payments = payments,
        payslips = payslips,
    )
}

/**
 * Начисление месяца. [untilExclusive] ограничивает дни до даты (для п. 8 среднего заработка),
 * [job.startedAt] отсекает дни до приёма. Дни отпуска не оплачиваются окладом и не входят в
 * аванс за дни; работа в выходной оплачивается отдельно и входит в базу коэффициентов.
 * Регулярные гарантированные премии без даты выплаты начисляются в свои месяцы и приходят
 * вместе с зарплатой; аванс они не меняют. Сверхурочные в рабочий день оплачиваются по ст. 152
 * ТК (первые 2 часа в полуторном размере, дальше вдвое) и входят в базу коэффициентов вместе
 * с окладом.
 */
/** Средний за фактически отработанные дни. Берём только прошлые месяцы.
 * Для неполной истории недостающие месяцы рассчитываются по условиям работы.
 * Оплата поездок, отпусков и разовые перерасчёты в базу второй раз не попадают. */
internal fun estimatedTripDaily(job: Job, start: Date, calendar: ProductionCalendar): Kop {
    job.priorTripDaily(start)?.let { return it.amount }
    var ym = start.ym.prev()
    var earned = 0L
    var count = 0L
    val manual = job.copy(payChanges = emptyList())
    repeat(12) {
        if (job.startedAt?.let { it <= ym.last } != false) {
            val schedule = job.scheduleHistory.lastOrNull { it.from <= ym.first } ?: job.scheduleHistory.firstOrNull()
            val six = (schedule?.mode ?: job.mode) == WorkMode.SIX
            val period = accrueWorkMonth(ym, manual, six, schedule?.hourly ?: job.hourly, calendar).value
            if (period != null) {
                earned += averageEarnings(job, period, start)
                count += period.workedDays
                val sheet = job.sheets.firstOrNull { it.ym == ym }
                if (sheet != null) {
                    earned += period.annual.v
                } else {
                    val t = termOn(job.terms, ym.first)
                    for (bonus in t.bonuses.filter { it.guaranteed && it.payDate?.ym == ym }) {
                        earned += bonus.fixed.v
                        if (bonus.withCoefficients) earned += pctOf(bonus.fixed.v,t.districtBp.v) + pctOf(bonus.fixed.v,t.northBp.v)
                    }
                }
                count += job.weekendWork.count { it.date.ym == ym && it.credited < start.ym && !calendar.isWorkday(it.date, six) }
            }
        }
        ym = ym.prev()
    }
    if (earned > 0L && count > 0L) return Kop(divRound(earned, count))
    val t = termOn(job.terms, start)
    val six = job.mode == WorkMode.SIX
    val full = if (t.hourlyRate.v > 0) t.hourlyRate.v * calendar.normHours(start.ym,six) else t.salary.v
    val days = start.ym.dates().count { calendar.isWorkday(it,six) }
    return Kop(divRound(full + pctOf(full,t.districtBp.v) + pctOf(full,t.northBp.v), maxOf(1,days).toLong()))
}

fun Profile.tripEstimate(job: Job, start: Date): Kop {
    val calendar = calendarEdits.fold(ProductionCalendar.russia()) { c, e -> c.withEdit(e.date, e.working) }
    return estimatedTripDaily(job, start, calendar)
}

private fun accrueWorkMonth(
    ym: YearMonth,
    job: Job,
    six: Boolean,
    hourly: Boolean,
    calendar: ProductionCalendar,
    untilExclusive: Date? = null,
    suppressAdvance: Boolean = false,
): WorkMonthOutcome {
    val terms = job.terms
    val scheduledAll = ym.dates().filter { calendar.isWorkday(it, six) }
    val norm = scheduledAll.size
    if (norm == 0) return WorkMonthOutcome(problem = "нет рабочих дней по графику")
    val normHours = calendar.normHours(ym, six)
    val sheet = job.sheets.singleOrNull { it.ym == ym }
    if (sheet != null && untilExclusive == null) {
        val w = sheet.calculate(job) { calendar.normHours(it, six) }
        val district = w.sum(DISTRICT)
        val north = w.sum(NORTH)
        val regional = district + north
        val base = w.sum(BASE)
        val weekend = w.sum(WEEKEND, TRAVEL_WEEKEND)
        val extra = w.lines.filter { it.input.kind in listOf(TRIP, TRIP_EXTRA, LEAVE_EXTRA) }
        val extras = Kop(extra.sumOf { it.amount.v })
        val main = base + weekend + extras
        if (w.advanceMain > main || w.advanceRegional > regional) {
            return WorkMonthOutcome(problem = "в табеле за $ym аванс превышает начисление")
        }
        // Отпускные и разовые премии имеют отдельные даты. Здесь только две части зарплаты.
        val lines = w.lines.mapNotNull { l ->
            val code = when (l.input.kind) {
                BASE -> FinanceCalendarPayCode.SALARY
                WEEKEND, TRAVEL_WEEKEND -> FinanceCalendarPayCode.WEEKEND
                DISTRICT -> FinanceCalendarPayCode.DISTRICT
                NORTH -> FinanceCalendarPayCode.NORTH
                TRIP, TRIP_EXTRA, LEAVE_EXTRA -> FinanceCalendarPayCode.OTHER
                else -> return@mapNotNull null
            }
            FinanceCalendarPayLine(l.title, l.amount, code)
        }
        return WorkMonthOutcome(WorkAccruedMonth(ym, lines, main + regional, main, regional,
            w.advanceMain, w.advanceRegional, listOf(termOn(terms, ym.first) to (base + weekend + regional)),
            norm, sheet.days, base = base, weekend = weekend, district = district, north = north,
            annual = w.sum(ANNUAL, ANNUAL_DISTRICT, ANNUAL_NORTH),
            bonusLines = extra.filter { it.amount.v != 0L }.map { FinancePayslipLine(it.title, it.amount) }))
    }
    val since = job.startedAt
    val days = ym.dates().filter { (since == null || it >= since) && (untilExclusive == null || it < untilExclusive) }
    val scheduled = scheduledAll.toHashSet()
    fun onVacation(d: Date): Boolean = job.vacations.any { d >= it.start && d <= it.end }
    fun onUnpaid(d: Date): Boolean = job.unpaid.any { d >= it.start && d <= it.end }
    fun onSick(d: Date): Boolean = job.sick.any { d >= it.start && d <= it.end }
    fun absent(d: Date) = onVacation(d) || onUnpaid(d) || onSick(d)
    fun worked(d: Date): Boolean = d in scheduled && !absent(d) && job.trips.none { d in it.start..it.end }
    val byTerms = days.filter { it in scheduled }.groupBy { termOn(terms, it) }
    val lines = ArrayList<FinanceCalendarPayLine>()
    val pieces = ArrayList<Pair<JobTerms, Kop>>()
    val workedDays = days.count { worked(it) }
    val sickDays = days.count { it in scheduled && onSick(it) }
    val unpaidDays = days.count { it in scheduled && onUnpaid(it) }
    var base = 0L
    var bonusTotal = 0L
    var overtimeTotal = 0L
    var weekendTotal = 0L
    var district = 0L
    var north = 0L
    // Работа в выходной (ст. 153 ТК): вдвое дневной ставки или один раз с отгулом. Дневная
    // ставка - оклад условия на дату выхода, делённый на норму рабочих дней месяца.
    val extraLines = ArrayList<FinancePayslipLine>()
    var extra = 0L
    var earlyExtra = 0L
    var tripGross = 0L
    var tripAdvance = 0L
    var earlyWithoutRegional = 0L
    fun extraLine(title: String, amount: Long, early: Long = 0L) {
        if (amount == 0L) return
        extra += amount
        earlyExtra += early
        lines += FinanceCalendarPayLine(title, Kop(amount), FinanceCalendarPayCode.OTHER)
        extraLines += FinancePayslipLine(title, Kop(amount))
    }
    val trips = job.trips.filter { it.start <= ym.last && it.end >= ym.first }
    val tripDays = days.filter { d -> d in scheduled && !absent(d) && trips.any { d in it.start..it.end } }
    for (trip in trips) {
        val paid = tripDays.filter { it in trip.start..trip.end }
        val rate = trip.daily.v
        tripGross += rate * paid.size
        tripAdvance += rate * paid.count { it.d <= 15 }
        extraLine("Командировка · " + paid.size + " дн. с " + trip.start,
            rate * paid.size, rate * paid.count { it.d <= 15 })
    }
    val guaranteed = tripDays.filter { d -> trips.any { it.topUp && d in it.start..it.end } }
    if (guaranteed.isNotEmpty()) {
        val normal = guaranteed.groupBy { termOn(terms,it) }.entries.sumOf { (t, ds) ->
            val weight = if (hourly) hourlyMinutes(calendar,six,ds) / 60L else ds.size.toLong()
            val divisor = if (hourly) normHours else norm
            val full = if (hourly && t.hourlyRate.v > 0L) t.hourlyRate.v * normHours else t.salary.v
            roundMulDiv(full, weight * (BP_DEN + t.districtBp.v + t.northBp.v), BP_DEN * maxOf(1,divisor))
        }
        val paid = guaranteed.sumOf { d -> trips.first { d in it.start..it.end }.daily.v }
        extraLine("Доплата за командировку", (normal - paid).coerceAtLeast(0L))
    }
    for (change in job.payChanges.filter { it.credited == ym && !it.net }) {
        extraLine(change.title + " · за " + change.source, change.delta.v, if (change.advance) change.delta.v else 0L)
    }
    val earlyWeekends = mutableMapOf<JobTerms, Long>()
    val weekendByTerms = LinkedHashMap<JobTerms, Long>()
    var lateMain = 0L
    var lateRegional = 0L
    for (w in job.weekendWork) {
        if (w.credited != ym || (w.date.ym == ym && w.date !in days)) continue
        val t = termOn(terms, w.date)
        val mode = job.scheduleHistory.lastOrNull { it.from <= w.date }
        val workSix = (mode?.mode ?: job.mode) == WorkMode.SIX
        val workHours = (mode?.hourly ?: job.hourly) && !workSix
        val hours = calendar.normHours(w.date.ym, workSix).coerceAtLeast(1)
        val normalDays = w.date.ym.dates().count { calendar.isWorkday(it,workSix) }.coerceAtLeast(1)
        val daily = if (workHours || w.hours != 8) {
            val rate = t.hourlyRate.v.takeIf { it > 0 } ?: divRound(t.salary.v, hours.toLong())
            rate * w.hours
        } else divRound(t.salary.v, normalDays.toLong())
        val amount = if (w.pay == WeekendPay.DOUBLE) daily * 2L else daily
        val early = w.advance ?: (workHours && (w.date.ym < ym || w.date.d <= 15))
        if (!w.coefficients) {
            if (early) earlyWithoutRegional += amount
            pieces += t to Kop(amount)
            extraLine("Выходной без надбавок · " + w.date, amount, if (early) amount else 0L)
        } else if (w.date.ym < ym) {
            val local = pctOf(amount,t.districtBp.v)
            val polar = pctOf(amount,t.northBp.v)
            weekendTotal += amount
            district += local
            north += polar
            lines += FinanceCalendarPayLine("Выходной за " + w.date, Kop(amount), FinanceCalendarPayCode.WEEKEND)
            pieces += t to Kop(amount + local + polar)
            if (early) {
                lateMain += amount
                lateRegional += local + polar
            }
        } else {
            if (early) earlyWeekends[t] = (earlyWeekends[t] ?: 0L) + amount
            weekendByTerms[t] = (weekendByTerms[t] ?: 0L) + amount
        }
    }
    val termKeys = LinkedHashSet<JobTerms>()
    termKeys.addAll(byTerms.keys)
    termKeys.addAll(weekendByTerms.keys)
    val bonusLines = LinkedHashMap<String, Long>()
    for (t in termKeys) {
        val ds = byTerms[t].orEmpty()
        val workedList = ds.filter { worked(it) }
        val workedCount = workedList.size
        val workedHours = hourlyMinutes(calendar, six, workedList) / 60L
        val part = if (hourly) {
            hourlyPay(calendar, six, t, workedList, normHours)
        } else {
            roundMulDiv(t.salary.v, workedCount.toLong(), norm.toLong())
        }
        // Регулярная премия: гарантированная, без даты выплаты, в свои месяцы (пусто - каждый).
        // Сумма считается по своему куску условий, как в старом Payroll: фиксированная делится
        // по рабочим дням куска, процент от оклада - по рабочим дням куска; «за отработанные»
        // берёт отработанные дни и процент от оклада за них. Приходит с зарплатой, не с авансом.
        val due = t.bonuses.filter {
            it.payDate == null && it.guaranteed && (it.fixed.v > 0L || it.bp.v > 0) &&
                (it.months.isEmpty() || ym.m in it.months)
        }
        fun bonusOf(b: Bonus): Long = when {
            b.fixed.v > 0L -> {
                val daysBase = if (b.onWorked) workedCount else ds.size
                divRound(b.fixed.v * daysBase, norm.toLong())
            }
            b.onWorked -> pctOf(part, b.bp.v)
            else -> roundMulDiv(
                t.salary.v * b.bp.v,
                ds.size.toLong(),
                BP_DEN * norm.toLong(),
            )
        }
        var bonusPart = 0L
        var bonusWithCoef = 0L
        for (b in due) {
            val amount = bonusOf(b)
            if (amount == 0L) continue
            bonusPart += amount
            if (b.withCoefficients) bonusWithCoef += amount
            bonusLines[b.name] = (bonusLines[b.name] ?: 0L) + amount
        }
        // Сверхурочные только в рабочий день по графику вне отпуска, больничного и «без сохранения»
        // (ст. 152 ТК: работа сверх нормы в свой рабочий день; выходной - отдельное правило).
        val overtimeSalary = if (hourly && t.hourlyRate.v > 0L) Kop(t.hourlyRate.v * maxOf(1, normHours)) else t.salary
        val partOvertime = job.overtime
            .filter { o -> o.date in ds && worked(o.date) }
            .sumOf { o -> overtimePay(overtimeSalary, o.minutes, normHours).v }
        val weekendPart = weekendByTerms[t] ?: 0L
        // Работа в выходной и премия с коэффициентами входят в базу районного и северного вместе
        // с окладом и сверхурочными; премия без коэффициентов в неё не входит, но входит в основную
        // базу НДФЛ.
        val coefBase = part + weekendPart + bonusWithCoef + partOvertime
        val partDistrict = roundMulDiv(coefBase, t.districtBp.v.toLong(), BP_DEN)
        val partNorth = roundMulDiv(coefBase, t.northBp.v.toLong(), BP_DEN)
        base += part
        bonusTotal += bonusPart
        overtimeTotal += partOvertime
        weekendTotal += weekendPart
        district += partDistrict
        north += partNorth
        pieces += t to Kop(part + weekendPart + bonusPart + partOvertime + partDistrict + partNorth)
        if (part != 0L) {
            val label = if (hourly) "Оплата по часам: $workedHours ч." else "Оклад: $workedCount дн. из $norm"
            lines += FinanceCalendarPayLine(label, Kop(part), FinanceCalendarPayCode.SALARY)
        }
        if (weekendPart != 0L) {
            lines += FinanceCalendarPayLine("Работа в выходной", Kop(weekendPart), FinanceCalendarPayCode.WEEKEND)
        }
        if (partOvertime != 0L) {
            lines += FinanceCalendarPayLine("Сверхурочные", Kop(partOvertime), FinanceCalendarPayCode.OVERTIME)
        }
    }
    for ((name, amount) in bonusLines) {
        if (amount != 0L) lines += FinanceCalendarPayLine("Премия «$name»", Kop(amount), FinanceCalendarPayCode.BONUS)
    }
    // Отдельное зачисление не меняет аванс. Надбавки входят в расчёт за месяц один раз.
    for (term in job.terms) for (b in term.bonuses) {
        val date = b.payDate ?: continue
        if (date.ym != ym || !b.guaranteed || !b.withCoefficients || !b.coefficientsWithSalary ||
            term != termOn(job.terms, date) || job.startedAt?.let { date < it } == true ||
            job.endedOn?.let { date > it } == true) continue
        district += pctOf(b.fixed.v, term.districtBp.v)
        north += pctOf(b.fixed.v, term.northBp.v)
    }
    if (district != 0L) lines += FinanceCalendarPayLine("Районный коэффициент", Kop(district), FinanceCalendarPayCode.DISTRICT)
    if (north != 0L) lines += FinanceCalendarPayLine("Северная надбавка", Kop(north), FinanceCalendarPayCode.NORTH)

    val tAdv = termOn(terms, ym.day(15))
    val advByDays = tAdv.advanceFixed.v <= 0L && tAdv.advancePctBp.v <= 0
    var advanceMain = 0L
    var advanceDistrict = 0L
    if (suppressAdvance) {
        // Увольнение раньше дня аванса или в сам день аванса: аванс не выплачивается,
        // всё заработанное приходит окончательным расчётом в последний рабочий день.
    } else if (advByDays) {
        for ((t, ds) in byTerms) {
            val a = if (hourly) {
                hourlyPay(calendar, six, t, ds.filter { it.d <= 15 && worked(it) }, normHours)
            } else {
                roundMulDiv(t.salary.v, ds.count { it.d <= 15 && worked(it) }.toLong(), norm.toLong())
            }
            val first = a + (earlyWeekends[t] ?: 0L)
            advanceMain += first
            advanceDistrict += pctOf(first, t.districtBp.v) + pctOf(first, t.northBp.v)
        }
    } else if (days.none { it.d <= 15 && !onUnpaid(it) }) {
        // Работа началась позже 15-го или все дни до 16-го в отпуске без сохранения: аванса нет.
    } else if (tAdv.advanceFixed.v > 0L) {
        advanceMain = tAdv.advanceFixed.v
    } else if (hourly) {
        val full = hourlyPay(calendar, six, tAdv, days.filter { it in scheduled }, normHours)
        advanceMain = pctOf(full, tAdv.advancePctBp.v)
    } else {
        advanceMain = roundMulDiv(tAdv.salary.v, tAdv.advancePctBp.v.toLong(), BP_DEN)
    }
    if (!suppressAdvance) {
        if (!advByDays) {
            // При фиксированном авансе оклад не пересчитывается по дням поездки.
            advanceMain += job.payChanges.filter { it.credited == ym && !it.net && it.advance }.sumOf { it.delta.v }
            for ((t, value) in earlyWeekends) {
                advanceMain += value
                advanceDistrict += pctOf(value,t.districtBp.v) + pctOf(value,t.northBp.v)
            }
        }
        advanceMain += (if (advByDays) earlyExtra else earlyWithoutRegional) + lateMain
        advanceDistrict += lateRegional
    }
    if (advanceMain < 0) return WorkMonthOutcome(problem = "удержание больше аванса")
    val mainBase = base + bonusTotal + overtimeTotal + weekendTotal + extra
    val districtBase = district + north
    if (advanceMain > mainBase || advanceDistrict > districtBase) {
        return WorkMonthOutcome(
            problem = "аванс больше начисленного (основная $advanceMain из $mainBase, районная $advanceDistrict из $districtBase)",
        )
    }
    return WorkMonthOutcome(
        WorkAccruedMonth(
            ym = ym,
            lines = lines,
            gross = Kop(mainBase + districtBase),
            mainBase = Kop(mainBase),
            districtBase = Kop(districtBase),
            advanceMain = Kop(advanceMain),
            advanceDistrict = Kop(advanceDistrict),
            pieces = pieces,
            normDays = norm,
            workedDays = workedDays,
            sickDays = sickDays,
            unpaidDays = unpaidDays,
            base = Kop(base),
            bonus = Kop(bonusTotal),
            tripGross = Kop(tripGross),
            tripAdvance = Kop(if (advByDays) tripAdvance else 0L),
            bonusLines = bonusLines.map { FinancePayslipLine(it.key, Kop(it.value)) } + extraLines,
            overtime = Kop(overtimeTotal),
            weekend = Kop(weekendTotal),
            district = Kop(district),
            north = Kop(north),
        ),
    )
}
