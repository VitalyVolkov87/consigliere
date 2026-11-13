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
) {
    /** Условия, действующие на дату: последние с from ≤ даты. */
    fun termsAt(d: Date): JobTerms = com.wolfpaw.consigliere.core.termsAt(terms, d)
}

/**
 * Удержание из зарплаты (FIN-WITHHOLD): [bp] — доля, [fixed] — сумма; [afterTax] — от суммы после НДФЛ (алименты, листы),
 * иначе от начисленного (профсоюз). Удерживается из второй выплаты месяца.
 */
data class Withhold(val kind: String, val name: String, val bp: Int = 0, val fixed: Kop = 0, val afterTax: Boolean = false) {
    fun of(p: Payslip): Kop = fixed + pct(if (afterTax) p.gross - p.ndfl else p.gross, bp)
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
    /** Свои категории и правки библиотеки (название, значок, цвет, скрыта). Пусто — библиотека как есть. */
    val cats: List<CatDef> = emptyList(),
)

/** Расчёт по профилю: выплаты, план, лесенка, «Сейчас». */
class Engine(val profile: Profile, val cal: ProductionCalendar = ProductionCalendar.russia(), val horizon: Int = 24) {

    val months: List<YearMonth> = generateSequence(profile.startMonth) { it.next() }.take(horizon).toList()

    private fun payroll(job: Job, ym: YearMonth) = Payroll(cal, job.terms, job.startedAt)

    private val slips = HashMap<Pair<String, YearMonth>, Payslip>()
    fun slip(job: Job, ym: YearMonth): Payslip = slips.getOrPut(job.id to ym) { payroll(job, ym).month(ym, job.vacations, sick = job.sick, unpaid = job.unpaid, overtime = job.overtime) }

    fun vacationPays(job: Job): List<VacationPay> = job.vacations.map { payroll(job, it.start.ym).vacationPay(it, job.earnings12, avgDaily = avgDaily(job, it)) }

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
        val s = slip(job, m)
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
            val earned = ms.sumOf { slip(job, it).gross } + vacationPays(job).filter { it.date.y == y }.sumOf { it.gross }
            SickYear(y, earned, SickRules.limit(y), manual = false, months = ms.size)
        }
    }

    /** Ближайшая после [after] выплата работодателя: аванс или зарплата (с переносом на рабочий день). */
    fun employerPayday(job: Job, after: Date): Date {
        val all = listOf(after.ym.prev(), after.ym, after.ym.next()).flatMap { x -> slip(job, x).let { listOf(it.advanceDate, it.salaryDate) } }
        return all.filter { it > after }.minOrNull() ?: after.plusDays(1)
    }

    /**
     * Пособие по больничному. Часть работодателя (первые 3 дня) приходит с ближайшей выплатой после закрытия больничного,
     * часть СФР — через 10 рабочих дней по производственному календарю после закрытия (переносится только вперёд).
     */
    fun sickPay(job: Job, leave: SickLeave): SickPay {
        var sfr = leave.end
        var n = 0
        while (n < 10) { sfr = sfr.plusDays(1); if (cal.isWorkday(sfr)) n++ }
        return Sick.pay(leave, sickYears(job, leave), job.termsAt(leave.start).districtBp, job.seniorityMonths, employerPayday(job, leave.end), sfr)
    }

    fun sickPays(job: Job): List<SickPay> = job.sick.map { sickPay(job, it) }

    fun incomes(ym: YearMonth): List<Flow> {
        val out = ArrayList<Flow>()
        val two = profile.jobs.size > 1
        for (job in profile.jobs) {
            val tag = if (two) " · ${job.name}" else ""
            val start = job.startedAt
            for (x in listOf(ym.prev().prev(), ym.prev(), ym)) {
                if (start != null && x.last < start) continue
                val p = slip(job, x)
                if (p.salaryDate.ym == ym) out += Flow(p.salaryDate, "Зарплата за ${monthName(x)}$tag", p.salaryNet - job.withholds.sumOf { it.of(p) }, Flow.Kind.INCOME, "salary:${job.id}:$x")
                if (p.advanceDate.ym == ym) out += Flow(p.advanceDate, "Аванс за ${monthName(x)}$tag", p.advanceNet, Flow.Kind.INCOME, "advance:${job.id}:$x")
            }
            vacationPays(job).filter { it.date.ym == ym }.forEach { out += Flow(it.date, "Отпускные$tag", it.net, Flow.Kind.INCOME, "vacation:${job.id}") }
            sickPays(job).forEach { p ->
                val ref = "sick:${job.id}:${p.leave.start}"
                if (p.employerDate.ym == ym) out += Flow(p.employerDate, "Больничный, работодатель$tag", p.employerNet, Flow.Kind.INCOME, ref)
                if (p.sfrDays > 0 && p.sfrDate.ym == ym) out += Flow(p.sfrDate, "Больничный, СФР$tag", p.sfrNet, Flow.Kind.INCOME, "$ref:sfr")
            }
        }
        profile.side.filter { it.active(ym) }.forEach { s -> sideAmount(s, ym).takeIf { it > 0 }?.let { out += Flow(ym.day(s.day), s.name, it, Flow.Kind.INCOME, "side:${s.id}") } }
        return out.filter(::inPlan).sortedBy { it.date }
    }

    /** Плановая строка отмечена выполненной раньше срока (перевод «из плана»). */
    fun done(f: Flow): Boolean = profile.overrides.containsKey("done:${CardLedger.eventRef(f.ref)}@${f.date.ym}")

    /** Подработка в месяце: разовая правка или обычная сумма. */
    fun sideAmount(s: SideIncome, ym: YearMonth): Kop = profile.overrides["side:${s.id}@$ym"] ?: s.amount

    private fun inPlan(f: Flow) = profile.planFrom == null || f.date > profile.planFrom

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
        return out.filter(::inPlan).sortedBy { it.date }
    }

    val plan: List<PlanMonth> by lazy {
        staircase(months.map { ym -> Triple(ym, incomes(ym).sumOf { it.amount }, fixed(ym).sumOf { it.amount }) }, profile.reserveStart)
    }

    fun paydays(ym: YearMonth): List<Date> = incomes(ym).filter { it.title.startsWith("Зарплата") || it.title.startsWith("Аванс") }.map { it.date }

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
        if (f.kind == Flow.Kind.INCOME) return listOf(main to f.amount)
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
        var ym = profile.balancesAt.ym
        while (ym <= today.ym && ym <= months.last()) {
            if (ym >= profile.startMonth) {
                (incomes(ym) + fixed(ym) + cardCash(ym)).filter { it.date > profile.balancesAt && (it.date <= today || done(it)) }.forEach { f ->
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
        val adj = HashMap<YearMonth, Kop>()
        val accounts = balances(today)
        val target = if (plan.any { it.ym == view }) view else plan.first().ym
        for (pm in plan) {
            if (pm.ym > target) break
            val from = profile.planFrom?.takeIf { it.ym == pm.ym } ?: pm.ym.first
            val incoming = adj[pm.ym] ?: 0L
            val parts = splitMonth(pm.ym, paydays(pm.ym), pm.life + incoming, from).toMutableList()
            val spent = parts.map { p -> -spends.filter { it.date >= from && p.contains(it.date) }.sumOf { it.amount } }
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
                val extra = reconIncome.filter { it.date >= from && it.date <= today && parts[i].contains(it.date) }.sumOf { it.amount }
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
        private val NAMES = listOf("январь", "февраль", "март", "апрель", "май", "июнь", "июль", "август", "сентябрь", "октябрь", "ноябрь", "декабрь")
        fun monthName(ym: YearMonth) = NAMES[ym.m - 1]
    }
}
