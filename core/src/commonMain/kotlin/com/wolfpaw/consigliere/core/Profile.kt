package com.wolfpaw.consigliere.core

/** Работа по найму: история условий, отпуска, заработок за 12 месяцев для отпускных. */
data class Job(
    val id: String,
    val name: String,
    val terms: List<JobTerms>,
    val vacations: List<Vacation> = emptyList(),
    val earnings12: Kop = 0,
    /** Режим: 5 — пятидневка, 6 — шестидневка, shift — сменный, watch — вахта. Считается пока по пятидневке. */
    val mode: String = "5",
    /** Удержания из зарплаты: профсоюз, алименты, исполнительный лист, заём. */
    val withholds: List<Withhold> = emptyList(),
    /** Работаю с этой даты: оплата, отпускные и средний заработок не берут дни и месяцы до неё. null — не указано. */
    val startedAt: Date? = null,
    /** Больничные, отпуска без сохранения и сверхурочные из «Моего календаря» (задача №3). */
    val sick: List<SickLeave> = emptyList(),
    val unpaid: List<UnpaidLeave> = emptyList(),
    val overtime: List<Overtime> = emptyList(),
    /** Страховой стаж в месяцах: до 5 лет — пособие 60%, 5–8 — 80%, от 8 — 100%; меньше 6 месяцев — не больше МРОТ. null — не указан, считается 60%. */
    val seniorityMonths: Int? = null,
    /** Заработок за календарный год, введённый вручную (год → копейки); заменяет расчёт приложения для больничного. */
    val earningsByYear: Map<Int, Kop> = emptyMap(),
    /**
     * Доход этой работы с 1 января до начала учёта ([Profile.startMonth]) для НДФЛ по накопленной годовой базе (задача №27):
     * основная база (оклад, премии, отпускные, пособия) и районная (районный коэффициент и северная надбавка). Нужен, если
     * учёт начат в середине года; не берётся, если работа начата с начала учёта или позже ([startedAt]).
     */
    val yearBaseMain: Kop = 0,
    val yearBaseDistrict: Kop = 0,
) {
    /** Условия, действующие на дату: последние с from ≤ даты. */
    fun termsAt(d: Date): JobTerms = com.wolfpaw.consigliere.core.termsAt(terms, d)
}

/**
 * Удержание из выплат работы (FIN-WITHHOLD). [kind]: alimony — алименты на детей, writ — исполнительный лист,
 * alimonyAdult — алименты совершеннолетним (супруг, родители, нетрудоспособный ребёнок), loan — заём работодателю,
 * union — профсоюз, other — своё (по заявлению работника).
 * Размер: [law] — доля по закону от числа несовершеннолетних детей (1/4, 1/3, 1/2 по ст. 81 СК); иначе [bp] от базы плюс
 * [fixed] в месяц. База — выплата после НДФЛ; [afterTax] = false — старая запись «от начисленного».
 * [from] и [until] — удержание действует по дате выплаты с [from] по [until] включительно (null — без границы).
 * Одну строку («Алименты») составляют записи с общим [id]: правка «с даты» закрывает старую запись и начинает новую.
 */
data class Withhold(
    val kind: String, val name: String, val bp: Int = 0, val fixed: Kop = 0, val afterTax: Boolean = false,
    val id: String = "", val from: Date? = null, val until: Date? = null,
    /** Кому платятся алименты (имя). */
    val payee: String = "",
    /** Дети, на которых платятся алименты. */
    val children: List<Child> = emptyList(),
    val law: Boolean = false,
    /** Исполнительный лист о вреде здоровью, смерти кормильца, ущербе от преступления: первая очередь и предел 70%. */
    val severe: Boolean = false,
    /** «Плачу сам»: выплата работы не уменьшается, вместо этого в плане обязательный платёж на день [payDay] каждого месяца. */
    val self: Boolean = false,
    val payDay: Int = 0,
    /** Удерживать и с части больничного, которую платит СФР (по умолчанию нет: её платит фонд, не работодатель). */
    val onSfr: Boolean = false,
) {
    /** Общий ключ строки: у старых записей без [id] — вид и название. */
    val key: String get() = id.ifEmpty { "$kind:$name" }
    fun activeOn(d: Date): Boolean = (from == null || d >= from) && (until == null || d <= until)
}

/** Ребёнок, на которого платятся алименты. С 18-летия ([adultOn]) алименты на него не удерживаются. */
data class Child(val name: String, val birth: Date) {
    val adultOn: Date get() = if (birth.m == 2 && birth.d == 29 && !Date.isLeap(birth.y + 18)) Date(birth.y + 18, 3, 1) else Date(birth.y + 18, birth.m, birth.d)
    fun minorOn(d: Date): Boolean = d < adultOn
}

/** Разовое досрочное погашение кредита [loan] (номер в списке) со счёта [account]. */
data class OncePrepay(val id: String, val date: Date, val loan: Int, val amount: Kop, val account: String? = null)

/** Подработка на самозанятости (FIN-NPD). */
data class SideIncome(val id: String, val name: String, val amount: Kop, val day: Int, val rateBp: Int = 400,
                      val from: YearMonth? = null, val until: YearMonth? = null, val amountMax: Kop = 0) {
    fun active(ym: YearMonth) = (from == null || ym >= from) && (until == null || ym <= until)
}

/**
 * Обязательный платёж: каждый месяц или раз в [every] месяцев, считая от [from] (раз в квартал — 3, раз в год — 12).
 * [account] — с какого счёта списывается; null — с основного своего счёта.
 */
data class Bill(val id: String, val name: String, val amount: Kop, val day: Int, val category: String = "Дом",
                val from: YearMonth? = null, val until: YearMonth? = null, val every: Int = 1, val account: String? = null) {
    fun active(ym: YearMonth): Boolean {
        if ((from != null && ym < from) || (until != null && ym > until)) return false
        if (every <= 1 || from == null) return true
        val k = (ym.y - from.y) * 12 + (ym.m - from.m)
        return k % every == 0
    }
}

/** Цель: сколько откладывать в месяц, до какого месяца и на какой счёт. */
/** Цель: [monthly] в месяц до [until]; [target] — сколько нужно, [have] — уже есть (если не на отдельном счёте), [icon] — значок. */
data class Goal(val id: String, val name: String, val monthly: Kop, val until: YearMonth, val day: Int = 10, val account: String? = null,
                val target: Kop = 0, val have: Kop = 0, val icon: String = "flag")

/** Записанная операция. amount < 0 — трата, > 0 — доход. [account] — имя счёта. */
/** [inBalance] — уже учтена в остатке счёта на дату сверки (записана задним числом или до сверки). */
data class Op(val id: String, val date: Date, val amount: Kop, val account: String, val category: String = "", val note: String = "", val inBalance: Boolean = false)

/** Всё, что человек рассказал о своих деньгах. Хранится только на телефоне. */
data class Profile(
    val demo: Boolean,
    val startMonth: YearMonth,
    val reserveStart: Kop,
    val jobs: List<Job> = emptyList(),
    val side: List<SideIncome> = emptyList(),
    val bills: List<Bill> = emptyList(),
    val loans: List<Loan> = emptyList(),
    val prepay: Kop = 0,
    val goals: List<Goal> = emptyList(),
    /** Остатки счетов на дату [balancesAt] (последняя сверка). */
    val accounts: List<Account> = emptyList(),
    val balancesAt: Date = startMonth.first,
    val ops: List<Op> = emptyList(),
    val overspendThresholdBp: Int = 2500,
    /** План начат с этого дня (первый запуск в середине месяца): резерв на начало = свои деньги в этот день. */
    val planFrom: Date? = null,
    /** Первый запуск не закончен: номер шага; -1 — план готов. */
    val setup: Int = -1,
    /** Как направлять досрочку: rate / small / free / custom (порядок списка). */
    val strategy: String = "custom",
    /** Подушка: на сколько месяцев расходов и на каком счёте; 0 — не настроена. */
    val cushionMonths: Int = 0,
    val cushionAccount: String? = null,
    /** Разовые досрочные погашения: кредит по номеру в [loans], дата, сумма, счёт. */
    val prepayOnce: List<OncePrepay> = emptyList(),
    /** Разовые изменения плановых строк: ключ «ref@гггг-мм», значение — сумма (0 — пропустить в этом месяце). */
    val overrides: Map<String, Kop> = emptyMap(),
    /** Когда пользователь последний раз сверял остатки. */
    val reconciledAt: Date? = null,
    /** Когда сверяли каждый счёт (по имени): дата ставится только счетам, по которым введено число. */
    val reconciledOn: Map<String, Date> = emptyMap(),
    /**
     * Плановые строки, которые по плану уже прошли, а в банке, похоже, ещё нет («ожидается», FIN-RECONCILE): ключ
     * «ref@дата строки». Строка остаётся исполненной в свою дату; на следующей сверке этого счёта о ней спросят первой.
     */
    val awaiting: Set<String> = emptySet(),
    /** Как разнести перерасход части (ключ — начало части): next / spread / reserve. */
    val choices: Map<Date, String> = emptyMap(),
    /** Какие «Советы консильери» уже прочитаны. */
    val tipsSeen: Set<String> = emptySet(),
    /** Когда последний раз сохранена резервная копия в файл. */
    val backupAt: Date? = null,
    /** Закрытые счета: в расчёт не входят, записи по ним остаются в истории. */
    val closedAccounts: List<Account> = emptyList(),
    /** Открывать приложение со скрытыми суммами. */
    val hideSums: Boolean = false,
    /** Напоминать о сверке в конце каждой части месяца. */
    val remindReconcile: Boolean = true,
    /** На какой счёт пришёл плановый доход, исполненный записанным («да, это он», №26): ключ «ref@гггг-мм плановой даты». Нет записи — основной свой счёт. */
    val incomeAccount: Map<String, String> = emptyMap(),
    /** Свои категории и правки библиотеки (название, значок, цвет, скрыта). Пусто — библиотека как есть. */
    val cats: List<CatDef> = emptyList(),
)

/** Расчёт по профилю: выплаты, план, лесенка, «Сейчас». */
class Engine(val profile: Profile, val cal: ProductionCalendar = ProductionCalendar.russia(), val horizon: Int = 24) {

    val months: List<YearMonth> = generateSequence(profile.startMonth) { it.next() }.take(horizon).toList()

    private fun payroll(job: Job, ym: YearMonth) = Payroll(cal, job.terms, job.startedAt)

    /** Листок без годовой базы (налог с нуля): начислено в нём то же, что в [slip]. Нужен там, где налог не важен, и чтобы расчёт налога не ходил по кругу. */
    private val rawSlips = HashMap<Pair<String, YearMonth>, Payslip>()
    private fun rawSlip(job: Job, ym: YearMonth): Payslip = rawSlips.getOrPut(job.id to ym) { monthSlip(job, ym, 0, 0) }

    private fun monthSlip(job: Job, ym: YearMonth, ytdMain: Kop, ytdDistrict: Kop): Payslip =
        payroll(job, ym).month(ym, job.vacations, ytdMain, ytdDistrict, sick = job.sick, unpaid = job.unpaid, overtime = job.overtime)

    /**
     * Листок месяца с НДФЛ по накопленной годовой базе (FIN-NDFL-YEAR, задача №27). С месяца начала плана налог считается с базы
     * с начала года; месяцы до начала плана в прошлых годах считаются с нулевой базой (учёт до начала плана не ведётся).
     */
    fun slip(job: Job, ym: YearMonth): Payslip {
        val start = profile.startMonth
        return when {
            ym.y < start.y -> rawSlip(job, ym)
            ym >= start -> yearTax(job, ym.y).slips.getValue(ym)
            else -> preStartSlips.getOrPut(job.id to ym) {
                // Введённая база включает и эти месяцы (она «до начала учёта»): до месяца [ym] база = введённая минус их начисления.
                val (manualMain, manualDistrict) = manualBase(job)
                val later = generateSequence(ym) { it.next() }.takeWhile { it < start }.map { rawSlip(job, it) }.toList()
                monthSlip(job, ym, maxOf(0L, manualMain - later.sumOf { it.mainBase }), maxOf(0L, manualDistrict - later.sumOf { it.districtBase }))
            }
        }
    }
    private val preStartSlips = HashMap<Pair<String, YearMonth>, Payslip>()

    /** Введённая база с начала года до начала учёта; работа, начатая с начала учёта или позже, её не имеет. */
    private fun manualBase(job: Job): Pair<Kop, Kop> {
        val s = job.startedAt
        return if (s != null && s >= profile.startMonth.first) 0L to 0L else job.yearBaseMain to job.yearBaseDistrict
    }

    /** Выплата, входящая в основную базу года: отпускные или пособие. [put] запоминает НДФЛ, посчитанный с накопленной базы. */
    private class Taxable(val date: Date, val gross: Kop, val put: (Kop) -> Unit)

    /** НДФЛ года по порядку: листки месяцев, отпускные и пособия. */
    private class YearTax(val job: Job, val slips: Map<YearMonth, Payslip>, val vacation: Map<Vacation, Kop>, val employer: Map<SickLeave, Kop>, val sfr: Map<SickLeave, Kop>)

    private val yearTaxes = HashMap<Pair<String, Int>, YearTax>()

    /**
     * Накопленная с 1 января база работы (основная и районная отдельно) и налог каждой выплаты: налог с базы после выплаты
     * минус налог с базы до неё (то есть минус удержанное раньше), округление до рубля у каждой выплаты. В месяце сначала
     * идут отпускные и пособия по дате выплаты, потом начисление зарплаты (доход за месяц признаётся в его последний день).
     * В год начала плана счёт идёт с месяца начала плана от введённой базы; в следующие годы с 1 января с нуля.
     */
    private fun yearTax(job: Job, y: Int): YearTax = yearTaxes[job.id to y]?.takeIf { it.job == job } ?: buildYearTax(job, y).also { yearTaxes[job.id to y] = it }

    private fun buildYearTax(job: Job, y: Int): YearTax {
        val start = profile.startMonth
        val first = if (y == start.y) start else YearMonth(y, 1)
        var main = 0L; var district = 0L
        if (y == start.y) manualBase(job).let { main = it.first; district = it.second }
        val vac = HashMap<Vacation, Kop>(); val employer = HashMap<SickLeave, Kop>(); val sfr = HashMap<SickLeave, Kop>()
        val items = ArrayList<Taxable>()
        fun inScope(d: Date) = d.y == y && d.ym >= first
        rawVacationPays(job).filter { inScope(it.date) }.forEach { p -> items += Taxable(p.date, p.gross) { vac[p.vacation] = it } }
        rawSickPays(job).forEach { p ->
            if (inScope(p.employerDate)) items += Taxable(p.employerDate, p.employerGross) { employer[p.leave] = it }
            if (p.sfrDays > 0 && inScope(p.sfrDate)) items += Taxable(p.sfrDate, p.sfrGross) { sfr[p.leave] = it }
        }
        val slips = HashMap<YearMonth, Payslip>()
        var m = first
        while (m.y == y) {
            items.filter { it.date.ym == m }.sortedBy { it.date }.forEach { it.put(Ndfl.tax(main, it.gross, Ndfl.MAIN)); main += it.gross }
            val s = monthSlip(job, m, main, district)
            slips[m] = s
            main += s.mainBase; district += s.districtBase
            m = m.next()
        }
        return YearTax(job, slips, vac, employer, sfr)
    }

    private fun rawVacationPays(job: Job): List<VacationPay> = job.vacations.map { payroll(job, it.start.ym).vacationPay(it, job.earnings12, avgDaily = avgDaily(job, it)) }

    /** Отпускные; НДФЛ с накопленной годовой базы, если выплата в учитываемом периоде (с месяца начала плана). */
    fun vacationPays(job: Job): List<VacationPay> = rawVacationPays(job).map { p ->
        if (p.date.ym < profile.startMonth) p else yearTax(job, p.date.y).vacation[p.vacation]?.let { p.copy(ndfl = it) } ?: p
    }

    /** Откуда взят средний дневной заработок. */
    enum class AvgBasis { MANUAL, PERIOD, MONTH, SALARY }

    /**
     * Средний дневной заработок для отпускных (ст. 139 ТК, ПП № 922, FIN-VACATION-PAY). Порядок:
     * 1. Заработок за 12 месяцев введён вручную — по нему.
     * 2. Иначе свои расчёты за 12 месяцев до месяца отпуска: начислено ÷ (29,3 × полные месяцы + 29,3 ÷ дни месяца ×
     *    отработанные календарные дни в месяцах с другими отпусками). Месяцы до первых введённых условий считаются
     *    по первым условиям. Месяцы до начала работы ([Job.startedAt]) не берутся; в месяце начала считаются дни
     *    с этой даты. Повышение «для всех» ([JobTerms.raiseForAll]) увеличивает начисленное до него (п. 16).
     * 3. Нет заработка в расчётном периоде — по заработку за дни, отработанные в месяце начала отпуска до отпуска (п. 8).
     * 4. И его нет — от оклада на начало отпуска с районным и северными: сумма ÷ 29,3 (п. 9). Средний не бывает 0.
     */
    fun avgDaily(job: Job, v: Vacation): Kop = average(job, v).first

    fun avgBasis(job: Job, v: Vacation): AvgBasis = average(job, v).second

    private fun average(job: Job, v: Vacation): Pair<Kop, AvgBasis> {
        if (job.earnings12 > 0) return divRound(job.earnings12 * 10, 12L * 293) to AvgBasis.MANUAL
        val months = generateSequence(v.start.ym.prev()) { it.prev() }.take(12).toList()
        var earned = 0L; var hundredths = 0L
        val start = job.startedAt
        for (m in months) {
            if (start != null && m < start.ym) continue
            earned += earnedFor(job, m, v)
            val counted = m.dates().count { d -> (start == null || d >= start) && !otherLeave(job, d, v) }
            hundredths += divRound(2930L * counted, m.days.toLong())
        }
        if (earned > 0 && hundredths > 0) return divRound(earned * 100, hundredths) to AvgBasis.PERIOD
        // П. 8: дни месяца отпуска до его начала, отработанные на самом деле.
        val m = v.start.ym
        val worked = m.dates().count { d -> d < v.start && (start == null || d >= start) && !otherLeave(job, d, v) }
        val pay = Payroll(cal, job.terms, start, until = v.start).month(m, job.vacations, sick = job.sick, unpaid = job.unpaid, overtime = job.overtime).gross
        if (pay > 0 && worked > 0) return divRound(pay * 100, divRound(2930L * worked, m.days.toLong())) to AvgBasis.MONTH
        // П. 9: от оклада на начало отпуска.
        val t = job.termsAt(v.start)
        val monthly = t.salary + pct(t.salary, t.districtBp) + pct(t.salary, t.northBp)
        return divRound(monthly * 10, 293L) to AvgBasis.SALARY
    }

    /** День [d] занят другим отпуском, больничным или отпуском без сохранения: такие дни исключаются из расчётного периода (ПП № 922, п. 5). */
    private fun otherLeave(job: Job, d: Date, v: Vacation) =
        job.vacations.any { it != v && it.contains(d) } || job.sick.any { it.contains(d) } || job.unpaid.any { it.contains(d) }

    /** Начислено за месяц для среднего заработка: куски до повышения «для всех» умножены на коэффициент (п. 16). */
    private fun earnedFor(job: Job, m: YearMonth, v: Vacation): Kop {
        val s = rawSlip(job, m)
        if (job.terms.none { it.raiseForAll }) return s.gross
        val hist = job.terms.sortedBy { it.from }
        return s.pieces.sumOf { (t, g) -> raisedForAverage(hist, hist.indexOf(t), g, v.start) }
    }

    /** Начислено за 12 месяцев до отпуска по расчётам приложения, с коэффициентом повышения (для показа в листе отпускных). */
    fun earnings12(job: Job, v: Vacation): Kop {
        if (job.earnings12 > 0) return job.earnings12
        return generateSequence(v.start.ym.prev()) { it.prev() }.take(12).sumOf { earnedFor(job, it, v) }
    }

    // ---------- Больничный (задача №3) ----------

    /**
     * Заработок за два календарных года перед годом начала больничного. Год введён вручную ([Job.earningsByYear]) — берётся он;
     * иначе начислено по расчётам приложения за месяцы года (месяцы до «Работаю с» не берутся) плюс отпускные, выплаченные в этом году.
     */
    fun sickYears(job: Job, leave: SickLeave): List<SickYear> = listOf(leave.start.y - 2, leave.start.y - 1).map { y ->
        val manual = job.earningsByYear[y]
        if (manual != null) SickYear(y, manual, SickRules.limit(y), manual = true, months = 12)
        else {
            val start = job.startedAt
            val ms = (1..12).map { YearMonth(y, it) }.filter { start == null || it.last >= start }
            val earned = ms.sumOf { rawSlip(job, it).gross } + rawVacationPays(job).filter { it.date.y == y }.sumOf { it.gross }
            SickYear(y, earned, SickRules.limit(y), manual = false, months = ms.size)
        }
    }

    /** Ближайшая после [after] выплата работодателя: аванс или зарплата (с переносом на рабочий день). */
    fun employerPayday(job: Job, after: Date): Date {
        val all = listOf(after.ym.prev(), after.ym, after.ym.next()).flatMap { x -> rawSlip(job, x).let { listOf(it.advanceDate, it.salaryDate) } }
        return all.filter { it > after }.minOrNull() ?: after.plusDays(1)
    }

    /**
     * Пособие по больничному. Часть работодателя (первые 3 дня) приходит с ближайшей выплатой после закрытия больничного,
     * часть СФР — через 10 рабочих дней по производственному календарю после закрытия (переносится только вперёд).
     */
    private fun rawSickPay(job: Job, leave: SickLeave): SickPay {
        var sfr = leave.end
        var n = 0
        while (n < 10) { sfr = sfr.plusDays(1); if (cal.isWorkday(sfr)) n++ }
        return Sick.pay(leave, sickYears(job, leave), job.termsAt(leave.start).districtBp, job.seniorityMonths, employerPayday(job, leave.end), sfr)
    }

    private fun rawSickPays(job: Job): List<SickPay> = job.sick.map { rawSickPay(job, it) }

    /** Пособие; пособие входит в основную базу года, НДФЛ каждой выплаты считается с накопленной базы (задача №27). */
    fun sickPay(job: Job, leave: SickLeave): SickPay = withYearTax(job, rawSickPay(job, leave))

    private fun withYearTax(job: Job, p: SickPay): SickPay {
        val start = profile.startMonth
        val employer = if (p.employerDate.ym >= start) yearTax(job, p.employerDate.y).employer[p.leave] else null
        val sfr = if (p.sfrDays > 0 && p.sfrDate.ym >= start) yearTax(job, p.sfrDate.y).sfr[p.leave] else null
        return if (employer == null && sfr == null) p else p.copy(employerNdfl = employer ?: p.employerNdfl, sfrNdfl = sfr ?: p.sfrNdfl)
    }

    fun sickPays(job: Job): List<SickPay> = rawSickPays(job).map { withYearTax(job, it) }

    /**
     * Выплаты работодателя, которые приходят в месяце [ym]: аванс, вторая выплата зарплаты, отпускные, больничные
     * (часть работодателя и часть СФР). Суммы — до удержаний: начислено и НДФЛ каждой выплаты.
     */
    fun jobPayments(job: Job, ym: YearMonth): List<JobPay> {
        val out = ArrayList<JobPay>()
        val start = job.startedAt
        for (x in listOf(ym.prev().prev(), ym.prev(), ym)) {
            if (start != null && x.last < start) continue
            val p = slip(job, x)
            if (p.salaryDate.ym == ym) out += JobPay(p.salaryDate, "Зарплата за ${monthName(x)}", "salary:${job.id}:$x", p.gross - p.advanceGross, p.ndfl - p.advanceNdfl)
            if (p.advanceDate.ym == ym) out += JobPay(p.advanceDate, "Аванс за ${monthName(x)}", "advance:${job.id}:$x", p.advanceGross, p.advanceNdfl)
        }
        vacationPays(job).filter { it.date.ym == ym }.forEach { out += JobPay(it.date, "Отпускные", "vacation:${job.id}:${it.vacation.start}", it.gross, it.ndfl) }
        sickPays(job).forEach { p ->
            val ref = "sick:${job.id}:${p.leave.start}"
            if (p.employerDate.ym == ym) out += JobPay(p.employerDate, "Больничный, работодатель", ref, p.employerGross, p.employerNdfl)
            if (p.sfrDays > 0 && p.sfrDate.ym == ym) out += JobPay(p.sfrDate, "Больничный, СФР", "$ref:sfr", p.sfrGross, p.sfrNdfl)
        }
        return out
    }

    private class Ledger { val results = HashMap<Pair<String, Date>, WithholdResult>(); var through: YearMonth? = null; val debts = HashMap<String, Kop>() }
    private val ledgers = HashMap<String, Ledger>()

    /** Первая по дате выплата месяца среди тех, где действует запись [w]: с неё удерживается твёрдая сумма в месяц. */
    private fun isFirst(w: Withhold, pays: List<JobPay>, pay: JobPay): Boolean =
        pays.filter { w.activeOn(it.date) && (!it.ref.endsWith(":sfr") || w.onSfr) }.minWithOrNull(compareBy<JobPay>({ it.date }, { it.ref })) == pay

    private fun computeWithhold(job: Job, pay: JobPay, pays: List<JobPay>, debts: Map<String, Kop>): WithholdResult {
        val list = job.withholds.filter { !it.self && (!pay.ref.endsWith(":sfr") || it.onSfr) }
        return Withholds.apply(list, pay.date, pay.gross, pay.ndfl, { w -> isFirst(w, pays, pay) }, debts)
    }

    /** Выплаты работы по порядку с начала плана до месяца [ym]: недоудержанное из-за предела копится долгом по записи и уходит в следующие выплаты. */
    private fun ledgerFor(job: Job, ym: YearMonth): Ledger {
        val l = ledgers.getOrPut(job.id) { Ledger() }
        var m = l.through?.next() ?: profile.startMonth
        while (m <= ym) {
            val pays = jobPayments(job, m).sortedWith(compareBy<JobPay>({ it.date }, { it.ref }))
            for (pay in pays) {
                val res = computeWithhold(job, pay, pays, l.debts)
                l.results[pay.ref to pay.date] = res
                l.debts.putAll(res.debtAfter)
            }
            l.through = m
            m = m.next()
        }
        return l
    }

    /**
     * Удержания из выплаты [pay] (FIN-WITHHOLD). [pays] — все выплаты работы в этом месяце: твёрдая сумма в месяц
     * удерживается один раз, с первой по дате выплаты месяца, где запись действует; доли — с каждой выплаты.
     * Недоудержанное из-за предела переходит долгом на следующие выплаты. Записи «плачу сам» не удерживаются.
     */
    fun withhold(job: Job, pay: JobPay, pays: List<JobPay> = jobPayments(job, pay.date.ym)): WithholdResult {
        if (job.withholds.none { !it.self && it.activeOn(pay.date) }) return WithholdResult(pay.net, emptyList(), 0)
        if (pay.date.ym >= profile.startMonth) ledgerFor(job, pay.date.ym).results[pay.ref to pay.date]?.let { return it }
        return computeWithhold(job, pay, pays, emptyMap())
    }

    /** Удержания из выплаты работы с номером [ref] в день [date] (для листка выплаты); null — такой выплаты нет. */
    fun withholdOf(job: Job, ref: String, date: Date): WithholdResult? {
        val pays = jobPayments(job, date.ym)
        val pay = pays.firstOrNull { it.ref == ref && it.date == date } ?: return null
        return withhold(job, pay, pays)
    }

    fun incomes(ym: YearMonth): List<Flow> {
        val out = ArrayList<Flow>()
        val two = profile.jobs.size > 1
        for (job in profile.jobs) {
            val tag = if (two) " · ${job.name}" else ""
            val pays = jobPayments(job, ym)
            pays.forEach { pay -> out += Flow(pay.date, pay.title + tag, pay.net - withhold(job, pay, pays).total, Flow.Kind.INCOME, pay.ref) }
        }
        profile.side.filter { it.active(ym) }.forEach { s -> sideAmount(s, ym).takeIf { it > 0 }?.let { out += Flow(ym.day(s.day), s.name, it, Flow.Kind.INCOME, "side:${s.id}") } }
        return out.map(::planned).filter(::inPlan).sortedBy { it.date }
    }

    /**
     * Плановый доход с правкой «пришло иначе» (задача №26): сумма и дата только этого повторения, ключи
     * «ref@гггг-мм» и «date:ref@гггг-мм» (месяц — выплаты по плану). Правило будущих выплат не меняется.
     */
    private fun planned(f: Flow): Flow {
        val a = profile.overrides["${f.ref}@${f.date.ym}"]
        val d = profile.overrides["$DATE_KEY${f.ref}@${f.date.ym}"]
        if (a == null && d == null) return f
        return f.copy(amount = a ?: f.amount, date = d?.let { Date.fromEpochDay(it) } ?: f.date)
    }

    /** Плановый доход уже исполнен записанным доходом («да, это он»): сумма и дата взяты из факта. */
    fun executed(f: Flow): Boolean = profile.overrides.containsKey("$DATE_KEY${f.ref}@${f.planDate.ym}")

    /** Плановая строка отмечена выполненной раньше срока (перевод «из плана»). */
    fun done(f: Flow): Boolean = profile.overrides.containsKey("done:${CardLedger.eventRef(f.ref)}@${f.date.ym}")

    /** Подработка в месяце: разовая правка или обычная сумма. */
    fun sideAmount(s: SideIncome, ym: YearMonth): Kop = profile.overrides["side:${s.id}@$ym"] ?: s.amount

    private fun inPlan(f: Flow) = profile.planFrom == null || f.planDate > profile.planFrom

    /** Кредитки с льготным периодом: расчёт по дням до конца плана, по имени счёта. */
    val cards: Map<String, CardRun> by lazy {
        profile.accounts.filter { it.kind == Account.Kind.CARD && it.card != null }.associate { it.name to CardLedger.run(profile, it, months.last().last) }
    }

    /** Погашение покупок жизни по карте: деньги уходят в свою дату, но в план и в деньги на жизнь не входят (покупка уже потратила жизнь). */
    fun cardCash(ym: YearMonth): List<Flow> =
        cards.values.flatMap { r -> r.flows.filter { it.date.ym == ym && !CardLedger.inPlan(it) } }.filter(::inPlan).sortedBy { it.date }

    val loanMonths: List<LoanMonth> by lazy {
        payoff(profile.loans, profile.prepay, months, profile.prepayOnce.groupBy { it.date.ym }.mapValues { (_, v) -> v.map { it.loan to it.amount } },
            payoffOrder(profile.loans, profile.strategy))
    }

    fun fixed(ym: YearMonth): List<Flow> {
        val out = ArrayList<Flow>()
        profile.bills.filter { it.active(ym) }.forEach { b ->
            val amt = profile.overrides["bill:${b.id}@$ym"] ?: b.amount
            if (amt > 0) out += Flow(ym.day(b.day), b.name, amt, Flow.Kind.PAYMENT, "bill:${b.id}")
        }
        // Налог НПД за прошлый и позапрошлый месяц — по фактической дате платежа.
        for (x in listOf(ym.prev().prev(), ym.prev())) profile.side.filter { it.active(x) }.forEach {
            val n = NpdIncome(x.day(it.day), sideAmount(it, x), it.rateBp)
            if (n.gross > 0 && n.taxDate(cal).ym == ym) out += Flow(n.taxDate(cal), "Налог НПД · ${it.name}", n.tax, Flow.Kind.PAYMENT, "npd:${it.id}")
        }
        loanMonths.firstOrNull { it.ym == ym }?.let { lm ->
            profile.loans.forEachIndexed { i, l ->
                lm.pays.getOrNull(i)?.takeIf { it > 0 }?.let { out += Flow(ym.day(l.day), "Платёж: ${l.name}", it, Flow.Kind.LOAN, "loan:$i") }
                val once = profile.prepayOnce.filter { it.loan == i && it.date.ym == ym }
                once.forEach { o -> out += Flow(o.date, "Досрочно: ${l.name}", o.amount, Flow.Kind.PREPAY, "once:${o.id}") }
                lm.prepays.getOrNull(i)?.let { it - once.sumOf { o -> o.amount } }?.takeIf { it > 0 }?.let { out += Flow(ym.day(20), "Досрочно: ${l.name}", it, Flow.Kind.PREPAY, "prepay:$i") }
            }
        }
        profile.goals.filter { ym <= it.until }.forEach { out += Flow(ym.day(it.day), it.name, it.monthly, Flow.Kind.GOAL, "goal:${it.id}") }
        // Кредитки с льготой: погашение групп из плана и минимальные платежи.
        cards.values.forEach { r -> out += r.flows.filter { it.date.ym == ym && CardLedger.inPlan(it) } }
        // Удержания «плачу сам»: платёж на выбранный день месяца той же суммой, что удержал бы работодатель (без предела), с выплат месяца.
        for (job in profile.jobs) {
            if (job.withholds.none { it.self }) continue
            val pays = jobPayments(job, ym)
            val tag = if (profile.jobs.size > 1) " · ${job.name}" else ""
            for (w in job.withholds.filter { it.self }) {
                val src = pays.filter { w.activeOn(it.date) && (!it.ref.endsWith(":sfr") || w.onSfr) }
                val amt = src.sumOf { pay -> Withholds.wanted(w, pay.date, pay.gross, pay.ndfl, isFirst(w, pays, pay)) }
                // Платёж не раньше первой выплаты, с которой он считается: иначе он встал бы в прошлое и потерялся.
                if (amt > 0) out += Flow(maxOf(ym.day(w.payDay.coerceIn(1, 31)), src.minOf { it.date }), "${w.name}, плачу сам$tag", amt, Flow.Kind.PAYMENT, "wh:${job.id}:${w.key}")
            }
        }
        return out.filter(::inPlan).sortedBy { it.date }
    }

    val plan: List<PlanMonth> by lazy {
        staircase(months.map { ym -> Triple(ym, incomes(ym).sumOf { it.amount }, fixed(ym).sumOf { it.amount }) }, profile.reserveStart)
    }

    /** Выплаты по плану: части месяца не двигаются от «да, это он» с другой датой (задача №26). */
    fun paydays(ym: YearMonth): List<Date> = incomes(ym).filter { it.title.startsWith("Зарплата") || it.title.startsWith("Аванс") }.map { it.planDate }

    /**
     * Остатки на [today]: введённые на [Profile.balancesAt] + записанные операции + то, что по плану уже прошло
     * после [Profile.balancesAt] (доходы пришли, платежи ушли) — на первый свой счёт; взнос в цель — со своего
     * счёта на счёт цели. Если по факту иначе — поправит сверка.
     */
    /**
     * Как плановая строка меняет счета: доход — на основной свой счёт; платёж — с основного или со своего счёта платежа;
     * разовая досрочка — с выбранного счёта; взнос в цель — с основного на счёт цели.
     */
    fun moves(f: Flow): List<Pair<String, Kop>> {
        val main = profile.accounts.firstOrNull { it.kind == Account.Kind.OWN }?.name ?: return emptyList()
        if (f.kind == Flow.Kind.INCOME) return listOf((profile.incomeAccount["${f.ref}@${f.planDate.ym}"]?.takeIf { a -> profile.accounts.any { it.name == a } } ?: main) to f.amount)
        // Погашение кредитки: со своего счёта на карту, долг уменьшается.
        if (CardLedger.isCard(f)) {
            val card = profile.accounts.firstOrNull { it.card?.id == f.ref.split(':').getOrNull(1) }?.name
            return listOfNotNull(main to -f.amount, card?.let { it to f.amount })
        }
        val from = when {
            f.ref.startsWith("once:") -> profile.prepayOnce.firstOrNull { "once:${it.id}" == f.ref }?.account ?: main
            f.ref.startsWith("bill:") -> profile.bills.firstOrNull { "bill:${it.id}" == f.ref }?.account?.takeIf { a -> profile.accounts.any { it.name == a } } ?: main
            else -> main
        }
        val to = if (f.kind == Flow.Kind.GOAL) profile.goals.firstOrNull { it.name == f.title }?.account else null
        return listOfNotNull(from to -f.amount, to?.let { it to f.amount })
    }

    fun balances(today: Date): List<Account> {
        val main = profile.accounts.firstOrNull { it.kind == Account.Kind.OWN }?.name
        val delta = HashMap<String, Kop>()
        fun add(acc: String?, k: Kop) { if (acc != null) delta[acc] = (delta[acc] ?: 0L) + k }
        profile.ops.filter { !it.inBalance }.forEach { add(it.account, it.amount) }
        // С прошлого месяца: доход мог прийти в другой день, чем по плану, и попасть в соседний месяц.
        var ym = profile.balancesAt.ym.prev()
        // До следующего месяца включительно: «да, это он» мог перенести плановый доход на более раннюю дату (задача №26).
        while (ym <= today.ym.next() && ym <= months.last()) {
            if (ym >= profile.startMonth) {
                (incomes(ym) + fixed(ym) + cardCash(ym)).filter { it.date > profile.balancesAt && (it.date <= today || (ym <= today.ym && done(it))) }.forEach { f ->
                    moves(f).forEach { (acc, k) -> add(acc, k) }
                }
            }
            ym = ym.next()
        }
        // Кредитка, которая есть и в кредитах: долг уменьшается платежами по графику (платёж 25-го).
        profile.loans.forEachIndexed { i, l ->
            val acc = profile.accounts.firstOrNull { it.kind == Account.Kind.CARD && it.name == l.name && it.card == null } ?: return@forEachIndexed
            var before = l.balance; var after = l.balance
            for (lm in loanMonths) {
                val pay = lm.ym.day(l.day)
                if (pay <= profile.balancesAt) before = lm.balances[i]
                if (pay <= today) after = lm.balances[i] else break
            }
            add(acc.name, before - after)
        }
        // Кредитка с льготой: проценты, начисленные после даты остатков, увеличивают долг.
        cards.forEach { (name, r) -> add(name, -r.at(today).accrued) }
        return profile.accounts.map { a -> a.copy(balance = a.balance + (delta[a.name] ?: 0L)) }
    }

    /**
     * Текущее положение на [today]. Месяцы проходятся с начала плана: каждая закончившаяся часть закрывается,
     * её перерасход или экономия переносится по FIN-OVERSPEND — в следующую часть (небольшой) или по дням
     * до конца узкого месяца (крупный, последний в месяце, экономия). Переносы в будущие месяцы — в [Now.lifeAdj].
     */
    fun now(today: Date, view: YearMonth = today.ym): Now {
        val savingsNames = profile.accounts.filter { it.kind == Account.Kind.SAVINGS }.map { it.name }.toSet()
        // «Без категории» с плюсом — возврат при сверке: уменьшает траты части.
        val spends = profile.ops.filter { (it.amount < 0 || it.category == OpCat.NONE) && it.account !in savingsNames && it.category != OpCat.RECON && it.category != OpCat.TRANSFER }
        // Лишние деньги при сверке сверх «Без категории»: доход, который идёт по дням до узкого месяца.
        val reconIncome = profile.ops.filter { it.category == OpCat.RECON_INCOME && it.amount > 0 && it.account !in savingsNames }
        // Записанный доход на счёт для жизни (задача №26): одна запись, разнос считается здесь, поэтому удаление возвращает всё.
        // Записи «Доход» старой сверки (до №13, пометка «Разница при сверке») не разносятся: у них прежнее поведение.
        val incomeOps = profile.ops.filter { it.category == OpCat.INCOME && it.amount > 0 && it.account !in savingsNames && it.note != Reconcile.NOTE }
        val adj = HashMap<YearMonth, Kop>()
        val accounts = balances(today)
        val target = if (plan.any { it.ym == view }) view else plan.first().ym
        for (pm in plan) {
            if (pm.ym > target) break
            val from = profile.planFrom?.takeIf { it.ym == pm.ym } ?: pm.ym.first
            val incoming = adj[pm.ym] ?: 0L
            val parts = splitMonth(pm.ym, paydays(pm.ym), pm.life + incoming, from).toMutableList()
            val spent = parts.map { p -> -spends.filter { it.date >= from && p.contains(it.date) }.sumOf { it.amount } }.toMutableList()
            // Доход сначала уменьшает «Без категории» своей части (как лишние деньги при сверке), остаток идёт вперёд.
            // Доход с будущей датой действует целиком в свою дату.
            val incomeExtra = LongArray(parts.size)
            for (i in parts.indices) {
                var noCat = Reconcile.noCategory(profile, parts[i].start, parts[i].end)
                for (o in incomeOps.filter { it.date >= from && it.date <= today && parts[i].contains(it.date) }.sortedBy { it.date }) {
                    val (back, inc) = Reconcile.split(o.amount, noCat)
                    noCat -= back; spent[i] -= back; incomeExtra[i] += inc
                }
            }
            val narrowEnd = maxOf(narrowMonth(plan, pm.ym) ?: pm.ym, pm.ym.next())
            val future = plan.filter { it.ym > pm.ym }.map { it.ym to it.life }
            val moved = ArrayList<Shift>()
            fun carry(shifts: List<Shift>) {
                for (sh in shifts) {
                    moved += sh
                    if (sh.label == "part") {
                        val k = parts.indexOfFirst { it.start == sh.start }
                        parts[k] = parts[k].copy(allotted = parts[k].allotted + sh.delta)
                    } else adj[sh.start.ym] = (adj[sh.start.ym] ?: 0L) + sh.delta
                }
            }
            for (i in parts.indices) {
                // Доход при сверке идёт тем же путём, что сэкономленное, только сразу.
                val extra = reconIncome.filter { it.date >= from && it.date <= today && parts[i].contains(it.date) }.sumOf { it.amount } + incomeExtra[i]
                if (extra > 0L) carry(overspend(parts, i, -extra, future, narrowEnd, profile.overspendThresholdBp))
                if (parts[i].end >= today) continue
                val diff = spent[i] - parts[i].allotted
                if (diff == 0L) continue
                carry(overspend(parts, i, diff, future, narrowEnd, profile.overspendThresholdBp, profile.choices[parts[i].start]))
            }
            if (pm.ym == target) {
                return Now(today, pm, parts, spent, accounts, (incomes(pm.ym) + fixed(pm.ym) + cardCash(pm.ym)).sortedBy { it.date },
                    profile.ops.filter { it.date.ym == pm.ym }, moved, incoming, adj.filterKeys { it > pm.ym })
            }
        }
        error("нет месяца плана")
    }

    /** Куда разойдётся перерасход текущей части, если он так и останется (для карточки «Перерасход…»). */
    fun preview(now: Now, mode: String? = null): List<Shift> {
        val i = now.partIndex
        val left = now.partLeft(i)
        if (left >= 0) return emptyList()
        val future = plan.filter { it.ym > now.month.ym }.map { it.ym to it.life }
        val narrowEnd = maxOf(narrowMonth(plan, now.month.ym) ?: now.month.ym, now.month.ym.next())
        return overspend(now.parts, i, -left, future, narrowEnd, profile.overspendThresholdBp, mode ?: profile.choices[now.parts[i].start])
    }

    companion object {
        /** Начало ключа правки даты планового дохода в [Profile.overrides]; значение — номер дня. */
        const val DATE_KEY = "date:"
        private val NAMES = listOf("январь", "февраль", "март", "апрель", "май", "июнь", "июль", "август", "сентябрь", "октябрь", "ноябрь", "декабрь")
        fun monthName(ym: YearMonth) = NAMES[ym.m - 1]
    }
}
