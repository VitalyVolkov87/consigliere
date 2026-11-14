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
    /**
     * К какому месяцу начала учёта относится введённая база НДФЛ ([yearBaseMain], [yearBaseDistrict]); null — к нынешнему [Profile.startMonth] (задача №36).
     * Когда точку отсчёта сдвигают, введённое не теряется: база на новую точку считается от введённой по выплатам между точками.
     */
    val beforeAt: YearMonth? = null,
    /** К какому месяцу начала учёта относится [earningsBefore]; null — к нынешнему [Profile.startMonth]: заработок остаётся за свои месяцы при сдвиге точки (задача №36). */
    val earningsAt: YearMonth? = null,
    /** Последний рабочий день (включительно): с этой даты работа закончилась и ушла в архив, выплаты за дни после неё не приходят (задача №20). null — работаю. */
    val endedOn: Date? = null,
    /**
     * День, когда окончание записано в приложении ([endedOn] введён). Аванс месяца, который пришёл не позже этого дня и не позже
     * [endedOn], остаётся таким, каким был до окончания: прошлая выплата не пересчитывается, переплата уходит в зарплату
     * за последний месяц (зарплата не ниже 0, остаток не взыскивается, ст. 137 ТК). null — день не известен, аванс считается по окончанию.
     */
    val endedEnteredOn: Date? = null,
    /** Почасовая оплата: ставка в час ([JobTerms.hourlyRate]) вместо оклада (задача №15). */
    val hourly: Boolean = false,
    /** Цикл смен или вахты; для пятидневки и шестидневки не используется. */
    val cycle: Cycle = Cycle(),
    /**
     * Заработок за месяцы до начала учёта ([Profile.startMonth]), которых приложение не считало (задача №16): сумма за все месяцы
     * от начала работы ([startedAt]) или от 12 месяцев до начала учёта, смотря что позже. Если задана, средний заработок для отпускных
     * берёт эти месяцы по ней, а не по начислению от первых условий. 0 — не введён, считается по условиям.
     */
    val earningsBefore: Kop = 0,
    /** Дней отпуска в год для компенсации при окончании работы (ст. 127 ТК): 28 основных. */
    val vacationDaysYear: Int = 28,
    /** Сколько дней отпуска уже использовано до начала учёта: в приложении таких отпусков нет, а компенсация считается за все неиспользованные. */
    val vacationUsedBefore: Int = 0,
    /**
     * Выходное пособие при окончании работы (ст. 178 ТК): фиксированная сумма [severanceSum] или средний заработок за отработанный
     * рабочий день × [severanceDays] рабочих дней (п. 9 ПП № 922; при вахте и сменах средний часовой × часы, п. 13). Сумма важнее дней; оба 0 — пособия нет.
     */
    val severanceSum: Kop = 0,
    /** Выходное пособие по среднему: число рабочих дней по графику (при вахте и сменах по их часам). */
    val severanceDays: Int = 0,
    /**
     * Район Крайнего Севера или приравненный: выходное пособие не облагается НДФЛ в пределах шести средних месячных вместо трёх.
     * null — не отмечено: считается районом, если на день окончания есть северная надбавка ([JobTerms.northBp] больше 0).
     */
    val farNorth: Boolean? = null,
) {
    /** Район Крайнего Севера или приравненный на день [d]: отметка работы, а без неё северная надбавка. */
    fun farNorthOn(d: Date): Boolean = farNorth ?: (termsAt(d).northBp > 0)

    /** График работы: режим [mode], оплата по часам и цикл. */
    val schedule: WorkSchedule get() = WorkSchedule(WorkMode.of(mode), hourly, cycle)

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
    /** День, когда запись введена задним числом ([from] раньше него; задача №28). null — введена вовремя. */
    val enteredOn: Date? = null,
    /** Обрывы записи задним числом: правка с прошлой даты закончила её раньше ([until] уже новый), здесь — как было. */
    val cuts: List<WithholdCut> = emptyList(),
) {
    /** Общий ключ строки: у старых записей без [id] — вид и название. */
    val key: String get() = id.ifEmpty { "$kind:$name" }
    fun activeOn(d: Date): Boolean = (from == null || d >= from) && (until == null || d <= until)

    /** Запись такой, какой она была известна в конце дня [t]; null — к этому дню её ещё не вводили. */
    fun knownAt(t: Date): Withhold? {
        val e = enteredOn
        if (e != null && e > t) return null
        val cut = cuts.filter { it.on > t }.minByOrNull { it.on } ?: return this
        return copy(until = cut.was)
    }
}

/** Запись удержания оборвана задним числом: [on] — день ввода правки, [was] — последний день удержания до неё (null — без границы). */
data class WithholdCut(val on: Date, val was: Date?)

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
/** [refundOf] — номер покупки, к которой относится возврат (задача №19); пусто — обычная запись. [split] — разбивка чека по категориям (пусто — одна категория). */
/** [reconOn] — день сверки, которая записала недостачу или лишние деньги: куски одной сверки лежат в разных частях, а день у них один. null — не из сверки (или старый файл). */
/** [pair] — связь записей одного перевода: у списания, зачисления и комиссии одна и та же ссылка (задача №14); пусто — не связана (обычная запись или старый файл). */
data class Op(val id: String, val date: Date, val amount: Kop, val account: String, val category: String = "", val note: String = "", val inBalance: Boolean = false,
              val refundOf: String = "", val split: List<SplitLine> = emptyList(), val reconOn: Date? = null, val pair: String = "") {
    /** Категории записи с суммами без знака: разбивка чека или одна строка. */
    fun lines(): List<SplitLine> = split.ifEmpty { listOf(SplitLine(category, kotlin.math.abs(amount))) }
}

/** Строка разбивки чека: категория и сумма без знака. */
data class SplitLine(val category: String, val amount: Kop)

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
    /** Досрочка идёт с этого месяца; null — с начала плана (задача №32). До него ни суммы, ни платежей закрытых кредитов в досрочку нет. */
    val prepayFrom: YearMonth? = null,
    /** Месяцы без досрочки (отпуск и т. п.): деньги остаются на жизнь, снежный ком в них тоже не идёт. */
    val prepaySkip: Set<YearMonth> = emptySet(),
    val goals: List<Goal> = emptyList(),
    /** Остатки счетов на дату [balancesAt] (последняя сверка). */
    val accounts: List<Account> = emptyList(),
    val balancesAt: Date = startMonth.first,
    val ops: List<Op> = emptyList(),
    val overspendThresholdBp: Int = 2500,
    /** План начат с этого дня (первый запуск в середине месяца): резерв на начало = свои деньги в этот день. */
    val planFrom: Date? = null,
    /**
     * Сколько месяцев прошло от точки отсчёта до дня, когда её выбрали (задача №36): горизонт плана длиннее на них, чтобы вперёд оставалось
     * те же 24 месяца. 0 — точка выбрана сегодня, как раньше.
     */
    val pastMonths: Int = 0,
    /** Первый запуск не закончен: номер шага; -1 — план готов. */
    val setup: Int = -1,
    /** Как направлять досрочку: rate / small / free / custom (порядок списка). */
    val strategy: String = "custom",
    /** Подушка: на сколько месяцев расходов и на каком счёте; 0 — не настроена. */
    val cushionMonths: Int = 0,
    val cushionAccount: String? = null,
    /**
     * Цели по порядку (задача №40): ключи [GoalKey] в порядке важности. Каждый месяц деньги идут в первую незакрытую цель,
     * набранная отдаёт остаток следующей. Пусто — как раньше: досрочка [prepay] и взносы целей [Goal.monthly].
     */
    val goalOrder: List<String> = emptyList(),
    /** Как считать деньги на цели: [AllocMode.GOALS] — на цели [goalsBudget] в месяц, остальное на жизнь; [AllocMode.LIFE] — держать на жизнь [lifeTarget], всё сверх идёт в цели. */
    val allocMode: String = AllocMode.GOALS,
    /** Режим «Держать на жизнь»: сколько оставлять на жизнь в месяц. */
    val lifeTarget: Kop = 0,
    /** Режим «На цели в месяц»: сколько отдавать целям в месяц. */
    val goalsBudget: Kop = 0,
    /** Подушка суммой; 0 — по числу месяцев расходов [cushionMonths]. */
    val cushionTarget: Kop = 0,
    /** Подушка копится с этого месяца; null — с начала плана. */
    val cushionFrom: YearMonth? = null,
    /** Желаемый срок подушки: к этому месяцу хотелось бы набрать. Деньги по нему не меняются, приложение только показывает, успеваем ли. */
    val cushionBy: YearMonth? = null,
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
    /** Свои повторяющиеся операции: трата, доход, перевод (задача №18). Правки отдельных дат лежат в [overrides]. */
    val recurring: List<Recurring> = emptyList(),
    /** Производственный календарь: регион, региональные нерабочие дни и правки пользователя (задача №15). */
    val calendar: CalendarSettings = CalendarSettings(),
    /** Диаграмма «Плана» развёрнута; одно состояние для всех наборов (задача №39). */
    val planChartOpen: Boolean = true,
    /** Порядок наборов «Плана»: ключи наборов; пусто — порядок по умолчанию (задача №39). */
    val planSetOrder: List<String> = emptyList(),
    /** Скрытые столбцы таблицы набора «Плана»: ключ набора -> ключи столбцов (задача №39). */
    val planHidden: Map<String, List<String>> = emptyMap(),
)

/**
 * Свой слой производственного календаря. Хранится отдельно от поставленного календаря и обновлением не затирается:
 * [regional] — региональные нерабочие дни, [edits] — правки дня (true — рабочий, false — нерабочий), [region] — подпись региона.
 */
data class CalendarSettings(val region: String = "", val regional: Set<Date> = emptySet(), val edits: Map<Date, Boolean> = emptyMap()) {
    fun build(): ProductionCalendar = ProductionCalendar.russia().withRegional(regional).withEdits(edits)
}

/** Накопленные с 1 января базы работы (основная и районная) до и после выплат месяца: пояснение к НДФЛ. */
data class NdflYear(val mainFrom: Kop, val mainTo: Kop, val districtFrom: Kop, val districtTo: Kop)

/** Расчёт по профилю: выплаты, план, лесенка, «Сейчас». */
class Engine(val profile: Profile, val cal: ProductionCalendar = profile.calendar.build(), val horizon: Int = 24 + profile.pastMonths) {

    val months: List<YearMonth> = generateSequence(profile.startMonth) { it.next() }.take(horizon).toList()

    private fun payroll(job: Job, ym: YearMonth) = Payroll(cal, job.terms, job.startedAt, job.endedOn?.plusDays(1), sch = job.schedule)

    /** Листок без налога по годовой базе (налог с нуля): начислено и даты те же, что в [slip]. Нужен для сумм и дат и чтобы расчёт налога не ходил по кругу. */
    private val rawSlips = HashMap<Pair<String, YearMonth>, Payslip>()
    private fun rawSlip(job: Job, ym: YearMonth): Payslip =
        rawSlips.getOrPut(job.id to ym) {
            val s = payroll(job, ym).month(ym, job.vacations, sick = job.sick, unpaid = job.unpaid, overtime = job.overtime)
            val end = job.endedOn
            val entered = job.endedEnteredOn
            // Аванс пришёл до того, как записали окончание, и при работающем человеке: он такой, каким был без окончания.
            val kept =
                if (end == null || entered == null || s.advanceDate > entered || s.advanceDate > end) s
                else Payroll(cal, job.terms, job.startedAt, sch = job.schedule).month(ym, job.vacations, sick = job.sick, unpaid = job.unpaid, overtime = job.overtime)
                    .let { b -> s.copy(advanceGross = b.advanceGross, advanceNdfl = b.advanceNdfl, advanceBase = b.advanceBase) }
            // Окончательный расчёт в последний рабочий день (ст. 140 и 84.1 ТК): зарплата за последний месяц и за прошлый, если её день
            // после последнего, приходит в последний день. Налог по дате выплаты берёт [yearTax] из этой же даты.
            if (end != null && kept.salaryDate > end) kept.copy(salaryDate = end) else kept
        }

    /** Отпуска, за которые приходят отпускные: после последнего рабочего дня отпуск не начавшийся отбрасывается, идущий обрезается по него. */
    private fun vacationsOf(job: Job): List<Vacation> {
        val e = job.endedOn ?: return job.vacations
        return job.vacations.filter { it.start <= e }.map { if (it.end > e) it.copy(end = e) else it }
    }

    /** Больничные, по которым приходит пособие: так же обрезаются по последний рабочий день. */
    private fun sickOf(job: Job): List<SickLeave> {
        val e = job.endedOn ?: return job.sick
        return job.sick.filter { it.start <= e }.map { if (it.end > e) it.copy(end = e) else it }
    }

    // ---------- Изменения задним числом (задача №28) ----------
    //
    // Запись условий, введённая задним числом ([JobTerms.enteredOn] = день ввода e), не меняет выплаты, которые уже пришли
    // (дата выплаты не позже e): они считаются по условиям, какими те были до ввода. «Вид k» — условия, известные после k-го
    // ввода (вид 0 — до первого, последний вид — все записи, то есть сама работа). Выплата идёт по самому раннему виду, после
    // которого она уже пришла; разницу между последним видом и выплаченным [termRecalcs] приносит первая зарплата после дня ввода (не аванс, не отпускные).
    // Без записей с днём ввода всё это не работает: выплаты считаются по работе, как раньше.

    /** Дни, когда условия вводились задним числом, по возрастанию. */
    private val termCutCache = HashMap<String, List<Date>>()
    private fun termCuts(job: Job): List<Date> = termCutCache.getOrPut(job.id) { job.terms.mapNotNull { it.enteredOn }.distinct().sorted() }

    /** Работа с условиями вида [k]: записи, введённые не позже [k]-го дня ввода. Последний вид — сама работа. */
    private val termViews = HashMap<Pair<String, Int>, Job>()
    private fun termsView(job: Job, k: Int): Job {
        val cuts = termCuts(job)
        if (k >= cuts.size) return job
        return termViews.getOrPut(job.id to k) {
            val limit = if (k == 0) null else cuts[k - 1]
            val known = job.terms.filter { t -> val e = t.enteredOn; e == null || (limit != null && e <= limit) }
            job.copy(id = "${job.id}#$k", terms = known.ifEmpty { listOf(job.terms.minBy { it.from }) })
        }
    }

    /**
     * Номер вида, по которому выплачена выплата: самый ранний вид k, при котором выплата пришла не позже дня следующего
     * ввода (его условий она не знала). [dateOf] — дата выплаты по условиям вида: ввод мог сдвинуть и день выплаты.
     */
    private fun paidIndex(job: Job, dateOf: (Job) -> Date): Int {
        val cuts = termCuts(job)
        var k = 0
        while (k < cuts.size && dateOf(termsView(job, k)) > cuts[k]) k++
        return k
    }

    private fun paidView(job: Job, dateOf: (Job) -> Date): Job = termsView(job, paidIndex(job, dateOf))

    /**
     * Листок месяца так, как выплаты пришли: аванс по условиям, известным ему, вторая часть зарплаты по условиям, известным ей
     * (она всё остальное: начислено минус выплаченный аванс). Без записей задним числом это [rawSlip].
     */
    private val paidSlips = HashMap<Pair<String, YearMonth>, Payslip>()
    private fun paidSlip(job: Job, ym: YearMonth): Payslip {
        if (termCuts(job).isEmpty()) return rawSlip(job, ym)
        return paidSlips.getOrPut(job.id to ym) {
            val adv = rawSlip(paidView(job) { rawSlip(it, ym).advanceDate }, ym)
            val sal = rawSlip(paidView(job) { rawSlip(it, ym).salaryDate }, ym)
            sal.copy(advanceGross = adv.advanceGross, advanceBase = adv.advanceBase, advanceDate = adv.advanceDate)
        }
    }

    /**
     * Листок месяца с НДФЛ по накопленной годовой базе (FIN-NDFL-YEAR, задача №27). Аванс и вторая часть зарплаты — две выплаты
     * в свои даты: каждая облагается с базы на день выплаты, зарплата за декабрь, выплаченная в январе, идёт в базу нового года.
     */
    fun slip(job: Job, ym: YearMonth): Payslip {
        val s = paidSlip(job, ym)
        val adv = yearTax(job, s.advanceDate.y).tax["adv:$ym"] ?: NO_TAX
        val sal = yearTax(job, s.salaryDate.y).tax["sal:$ym"] ?: NO_TAX
        return s.copy(ndflMain = adv.main + sal.main, ndflDistrict = adv.district + sal.district, advanceNdfl = adv.main + adv.district)
    }

    /** Условия на день [d] такими, по каким выплачена зарплата за месяц [ym]: для подписей в листке (после записи задним числом они прежние). */
    fun paidTermsAt(job: Job, ym: YearMonth, d: Date): JobTerms = paidView(job) { rawSlip(it, ym).salaryDate }.termsAt(d)

    /**
     * Накопленная с 1 января база работы до первой и после последней выплаты месяца [ym] (аванс и вторая часть зарплаты): для пояснения
     * «как посчитан НДФЛ». Выплаты других видов между ними (отпускные) в базу входят.
     */
    fun ndflYear(job: Job, ym: YearMonth): NdflYear {
        val s = paidSlip(job, ym)
        val adv = yearTax(job, s.advanceDate.y).tax["adv:$ym"] ?: NO_TAX
        val sal = yearTax(job, s.salaryDate.y).tax["sal:$ym"] ?: NO_TAX
        val sameYear = s.advanceDate.y == s.salaryDate.y
        return NdflYear(if (sameYear) adv.fromMain else sal.fromMain, sal.toMain, if (sameYear) adv.fromDistrict else sal.fromDistrict, sal.toDistrict)
    }

    /**
     * База с 1 января до начала учёта (задача №36). Работа, начатая с начала учёта или позже, её не имеет; точка отсчёта на 1 января — тоже:
     * до неё в этом году дохода нет. Введённая база относится к месяцу [Job.beforeAt] (null — к нынешнему началу учёта): если точку сдвинули,
     * база на новую точку — введённая плюс выплаты между точками (точка раньше: минус, не меньше нуля). Введённая в прошлом году к этому
     * году не относится: база считается от 1 января по выплатам. [pays] — все выплаты работы года начала учёта.
     */
    private fun manualBase(job: Job, pays: List<BasePay>): Pair<Kop, Kop> {
        val start = profile.startMonth
        val s = job.startedAt
        if ((s != null && s >= start.first) || start.m == 1) return 0L to 0L
        val at = job.beforeAt
        if (at == null || at == start) return job.yearBaseMain to job.yearBaseDistrict
        fun between(a: Date, b: Date) = pays.filter { it.date >= a && it.date < b }
        return when {
            at.y < start.y -> between(Date(start.y, 1, 1), start.first).let { l -> l.sumOf { it.main } to l.sumOf { it.district } }
            at.y > start.y -> 0L to 0L
            at < start -> between(at.first, start.first).let { l -> (job.yearBaseMain + l.sumOf { it.main }) to (job.yearBaseDistrict + l.sumOf { it.district }) }
            else -> between(start.first, at.first).let { l -> maxOf(0L, job.yearBaseMain - l.sumOf { it.main }) to maxOf(0L, job.yearBaseDistrict - l.sumOf { it.district }) }
        }
    }

    /** Выплата работы, входящая в годовую базу: [key] — какая, [main] и [district] — сколько в основную и районную базу, [order] — порядок в один день. */
    private class BasePay(val key: String, val date: Date, val order: Int, val main: Kop, val district: Kop)

    /** НДФЛ одной выплаты по основной и районной базе, и обе базы с начала года до выплаты и после неё. */
    private class PayTax(val main: Kop, val district: Kop, val fromMain: Kop, val fromDistrict: Kop, val toMain: Kop, val toDistrict: Kop)
    private val NO_TAX = PayTax(0, 0, 0, 0, 0, 0)

    /** НДФЛ каждой выплаты года: ключ выплаты → налог и базы. */
    private class YearTax(val job: Job, val tax: Map<String, PayTax>)

    /** Разовая премия (FIN-BONUS): выплата в свою дату, [main] в основную базу НДФЛ, [district] (районный и северная) в районную. */
    class OncePay(val bonus: Bonus, val date: Date, val main: Kop, val district: Kop) {
        val key: String get() = "bonus:${bonus.name}:$date"
        val gross: Kop get() = main + district
    }

    /**
     * Разовые премии работы: суммой, с датой выплаты, гарантированные. Выплата идёт, если в условиях на её дату премия есть, а работа
     * на эту дату идёт: до «Работаю с» и после последнего дня премия не приходит. Районный и северная — по ставкам на дату выплаты.
     * Сумма разовой премии процентом не считается (правило не утверждено).
     */
    fun onceBonuses(job: Job): List<OncePay> =
        job.terms.flatMap { t -> t.bonuses.filter { it.payDate != null && it.guaranteed && it.fixed > 0 } }
            .distinctBy { it.name to it.payDate }
            .mapNotNull { b ->
                val d = b.payDate ?: return@mapNotNull null
                val t = job.termsAt(d)
                val tb = t.bonuses.firstOrNull { it.name == b.name && it.payDate == d && it.guaranteed && it.fixed > 0 } ?: return@mapNotNull null
                if (job.startedAt?.let { d < it } == true || job.endedOn?.let { d > it } == true) return@mapNotNull null
                val extra = if (tb.withCoefficients) pct(tb.fixed, t.districtBp) + pct(tb.fixed, t.northBp) else 0L
                // Дата выплаты на выходной — накануне в рабочий день, как зарплата (ст. 136 ТК), если у работы включён перенос.
                OncePay(tb, if (t.shiftPayday) cal.shiftBack(d) else d, tb.fixed, extra)
            }.sortedWith(compareBy<OncePay>({ it.date }, { it.bonus.name }))

    /** Ссылка выплаты разовой премии (ключ плановой строки). */
    fun onceRef(job: Job, o: OncePay) = "bonus:${job.id}:${o.date}:${o.bonus.name}"

    /** НДФЛ разовой премии по основной и районной базе и накопленные базы до и после неё: для пояснения «как посчитано». */
    class OnceTax(val main: Kop, val district: Kop, val year: NdflYear)

    fun onceTax(job: Job, o: OncePay): OnceTax {
        val t = yearTax(job, o.date.y).tax[o.key] ?: NO_TAX
        return OnceTax(t.main, t.district, NdflYear(t.fromMain, t.toMain, t.fromDistrict, t.toDistrict))
    }

    private val yearTaxes = HashMap<Pair<String, Int>, YearTax>()

    private fun yearTax(job: Job, y: Int): YearTax = yearTaxes[job.id to y]?.takeIf { it.job == job } ?: buildYearTax(job, y).also { yearTaxes[job.id to y] = it }

    /**
     * Все выплаты работы в году [y] одним списком по дате выплаты (ст. 223 п. 2 НК): аванс, вторая часть зарплаты (за декабрь
     * прошлого года она в январе), отпускные, часть больничного работодателя. В один день сначала зарплата, потом аванс,
     * отпускные и больничный. Часть больничного от СФР в базу работы не входит.
     * База растёт с 1 января с нуля; в год начала учёта ([Profile.startMonth]) она начинается с введённой ([Job.yearBaseMain],
     * [Job.yearBaseDistrict]): это всё, что выплачено с 1 января до первого дня начала учёта. Для выплат до начала учёта база до
     * выплаты = введённая минус все выплаты с этой по начало учёта.
     * НДФЛ выплаты = налог с базы после неё минус налог с базы до неё, оба округлены до рубля ([Ndfl.tax]).
     */
    private fun buildYearTax(job: Job, y: Int): YearTax {
        val pays = ArrayList<BasePay>()
        var m = YearMonth(y - 1, 12)
        while (m.y <= y) {
            val s = paidSlip(job, m)
            val advDistrict = s.advanceGross - s.advanceBase
            if (s.advanceDate.y == y) pays += BasePay("adv:$m", s.advanceDate, 1, s.advanceBase, advDistrict)
            if (s.salaryDate.y == y) pays += BasePay("sal:$m", s.salaryDate, 0, s.salaryMain, s.salaryDistrict)
            m = m.next()
        }
        rawVacationPays(job).filter { it.date.y == y }.forEach { pays += BasePay("vac:${it.vacation.start}", it.date, 2, it.gross, 0) }
        rawSickPays(job).filter { it.employerDate.y == y }.forEach { pays += BasePay("sick:${it.leave.start}", it.employerDate, 3, it.employerGross, 0) }
        // Разовая премия входит в базу в день выплаты, после остальных выплат этого дня (ст. 223 п. 2 НК).
        onceBonuses(job).filter { it.date.y == y }.forEach { pays += BasePay(it.key, it.date, 7, it.main, it.district) }
        // Перерасчёт за прошлые месяцы входит в базу в день зарплаты, с которой приходит, после остальных выплат этого дня.
        termRecalcs(job).values.flatten().filter { it.date.y == y }.forEach { pays += BasePay("rc:${it.payKey}:${it.part.key}", it.date, 4, it.part.main, it.part.district) }
        // Компенсация отпуска и облагаемая часть выходного пособия идут в основную базу в день последней зарплаты, после перерасчёта.
        settlementDate(job)?.takeIf { it.y == y }?.let { date ->
            settlement(job)?.let { st ->
                if (st.compensation > 0) pays += BasePay("term:comp", date, 5, st.compensation, 0)
                if (st.severanceTaxable > 0) pays += BasePay("term:sev", date, 6, st.severanceTaxable, 0)
            }
        }
        pays.sortWith(compareBy<BasePay>({ it.date }, { it.order }))

        val startYear = y == profile.startMonth.y
        val (manualMain, manualDistrict) = if (startYear) manualBase(job, pays) else 0L to 0L
        val before = if (startYear) pays.count { it.date < profile.startMonth.first } else 0
        val tax = HashMap<String, PayTax>()
        fun put(p: BasePay, main: Kop, district: Kop) {
            tax[p.key] = PayTax(Ndfl.tax(main, p.main, Ndfl.MAIN), Ndfl.tax(district, p.district, Ndfl.DISTRICT), main, district, main + p.main, district + p.district)
        }
        // С начала учёта: от введённой базы вперёд.
        var main = manualMain; var district = manualDistrict
        for (i in before until pays.size) { put(pays[i], main, district); main += pays[i].main; district += pays[i].district }
        // До начала учёта: от введённой базы назад.
        main = manualMain; district = manualDistrict
        for (i in before - 1 downTo 0) {
            main = maxOf(0L, main - pays[i].main); district = maxOf(0L, district - pays[i].district)
            put(pays[i], main, district)
        }
        return YearTax(job, tax)
    }

    /** Условия, по которым выплачены отпускные [v]: выплата, которая уже пришла до ввода задним числом, остаётся прежней. */
    private fun vacationView(job: Job, v: Vacation): Job = paidView(job) { payroll(it, v.start.ym).vacationDate(v) }

    private fun rawVacationPays(job: Job): List<VacationPay> = vacationsOf(job).map { v -> vacationPayIn(vacationView(job, v), v) }

    /** Отпускные [v] по условиям [vj] (вид условий или сама работа), до НДФЛ по годовой базе. */
    private fun vacationPayIn(vj: Job, v: Vacation): VacationPay = payroll(vj, v.start.ym).vacationPay(v, vj.earnings12, avgDaily = average(vj, v).first)

    /** Отпускные с НДФЛ по накопленной годовой базе на день выплаты. */
    fun vacationPays(job: Job): List<VacationPay> = rawVacationPays(job).map { p ->
        yearTax(job, p.date.y).tax["vac:${p.vacation.start}"]?.let { p.copy(ndfl = it.main) } ?: p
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
    fun avgDaily(job: Job, v: Vacation): Kop = average(vacationView(job, v), v).first

    fun avgBasis(job: Job, v: Vacation): AvgBasis = average(vacationView(job, v), v).second

    private fun average(job: Job, v: Vacation): Pair<Kop, AvgBasis> {
        if (job.earnings12 > 0) return divRound(job.earnings12 * 10, 12L * 293) to AvgBasis.MANUAL
        val months = generateSequence(v.start.ym.prev()) { it.prev() }.take(12).toList()
        var earned = 0L; var hundredths = 0L
        val start = job.startedAt
        val prior = priorMonths(job)
        for (m in months) {
            if (start != null && m < start.ym) continue
            earned += if (m in prior) priorEarned(job, m, v) else earnedFor(job, m, v)
            val counted = m.dates().count { d -> (start == null || d >= start) && !otherLeave(job, d, v) }
            hundredths += divRound(2930L * counted, m.days.toLong())
        }
        if (earned > 0 && hundredths > 0) return divRound(earned * 100, hundredths) to AvgBasis.PERIOD
        // П. 8: дни месяца отпуска до его начала, отработанные на самом деле.
        val m = v.start.ym
        val worked = m.dates().count { d -> d < v.start && (start == null || d >= start) && !otherLeave(job, d, v) }
        val pay = Payroll(cal, job.terms, start, until = v.start, sch = job.schedule).month(m, job.vacations, sick = job.sick, unpaid = job.unpaid, overtime = job.overtime).gross
        if (pay > 0 && worked > 0) return divRound(pay * 100, divRound(2930L * worked, m.days.toLong())) to AvgBasis.MONTH
        // П. 9: от оклада на начало отпуска.
        val t = job.termsAt(v.start)
        val monthly = t.salary + pct(t.salary, t.districtBp) + pct(t.salary, t.northBp)
        return divRound(monthly * 10, 293L) to AvgBasis.SALARY
    }

    /** День [d] занят другим отпуском, больничным или отпуском без сохранения: такие дни исключаются из расчётного периода (ПП № 922, п. 5). */
    private fun otherLeave(job: Job, d: Date, v: Vacation) =
        job.vacations.any { it.start != v.start && it.contains(d) } || job.sick.any { it.contains(d) } || job.unpaid.any { it.contains(d) }

    /** Начислено за месяц для среднего заработка: куски до повышения «для всех» умножены на коэффициент (п. 16). */
    private fun earnedFor(job: Job, m: YearMonth, v: Vacation): Kop {
        val s = rawSlip(job, m)
        if (job.terms.none { it.raiseForAll }) return s.gross
        val hist = job.terms.sortedBy { it.from }
        return s.pieces.sumOf { (t, g) -> raisedForAverage(hist, hist.indexOf(t), g, v.start) }
    }

    /**
     * Введённый заработок за месяц [m] до начала учёта для среднего заработка: как и начисленное приложением, умножается на коэффициент
     * повышения «для всех», если оно позже месяца и действует не позже [v] (п. 16 ПП № 922). Месяц относится к записи условий, действовавшей
     * на его первое число; повышение внутри самого месяца умножает весь месяц.
     */
    private fun priorEarned(job: Job, m: YearMonth, v: Vacation): Kop {
        val share = priorShare(job, m)
        if (share == 0L || job.terms.none { it.raiseForAll }) return share
        val hist = job.terms.sortedBy { it.from }
        return raisedForAverage(hist, maxOf(0, hist.indexOfLast { it.from <= m.first }), share, v.start)
    }

    /** Начислено за 12 месяцев до отпуска по расчётам приложения, с коэффициентом повышения (для показа в листе отпускных). */
    fun earnings12(job: Job, v: Vacation): Kop {
        val vj = vacationView(job, v)
        if (vj.earnings12 > 0) return vj.earnings12
        val prior = priorMonths(vj)
        return generateSequence(v.start.ym.prev()) { it.prev() }.take(12).sumOf { if (it in prior) priorEarned(vj, it, v) else earnedFor(vj, it, v) }
    }

    /** Сколько из введённого заработка до начала учёта ([Job.earningsBefore]) вошло в расчётный период отпуска [v]; 0 — не введён или не задевает период. */
    fun earningsBeforeIn(job: Job, v: Vacation): Kop {
        val prior = priorMonths(job)
        return generateSequence(v.start.ym.prev()) { it.prev() }.take(12).filter { it in prior }.sumOf { priorShare(job, it) }
    }

    /**
     * Месяцы до начала учёта, которые покрывает введённый заработок [Job.earningsBefore]: от «Работаю с» (или от 12 месяцев до начала
     * учёта, что позже) по последний месяц перед началом учёта. Пусто, если заработок не введён.
     */
    fun priorMonths(job: Job): List<YearMonth> {
        if (job.earningsBefore <= 0) return emptyList()
        val at = job.earningsAt ?: profile.startMonth
        val first = generateSequence(at.prev()) { it.prev() }.take(12).last()
        val since = job.startedAt?.ym
        val from = if (since != null && since > first) since else first
        return generateSequence(from) { it.next() }.takeWhile { it < at }.toList()
    }

    /** Календарные дни месяца [m], которые входят во введённый заработок: в месяце начала работы — с этой даты. */
    private fun priorDays(job: Job, m: YearMonth): Long {
        val s = job.startedAt
        return m.dates().count { s == null || it >= s }.toLong()
    }

    /** Доля введённого заработка за месяц [m]: по календарным дням месяцев, остаток копеек в последнем месяце, так что вместе всегда ровно введённая сумма. */
    fun priorShare(job: Job, m: YearMonth): Kop {
        val ms = priorMonths(job)
        if (m !in ms) return 0
        val total = ms.sumOf { priorDays(job, it) }
        fun part(x: YearMonth) = divRound(job.earningsBefore * priorDays(job, x), total)
        return if (m == ms.last()) job.earningsBefore - ms.dropLast(1).sumOf { part(it) } else part(m)
    }

    // ---------- Окончание работы (задача №16) ----------

    /**
     * Расчёт при окончании работы (FIN-ARCHIVE, ст. 127 и 178 ТК); null — работа не закончена. Всё приходит в последний рабочий день.
     * Компенсация: средний дневной заработок считается как для отпуска, за 12 месяцев до месяца последнего дня (ст. 139 ТК, 29,3).
     * Дни = [Job.vacationDaysYear] в год за отработанные месяцы с «Работаю с» (излишек в половину месяца и больше считается месяцем,
     * п. 35 Правил 1930 г.; дни без сохранения сверх 14 в рабочем году в стаж не входят, ст. 121 ТК) минус использованные: отпуска
     * из календаря работы и введённые до начала учёта ([Job.vacationUsedBefore]); «Работаю с» не указано — компенсации нет.
     * Выходное пособие: [Job.severanceSum] или средний заработок за рабочий день × [Job.severanceDays] ([severancePay]); без НДФЛ в пределах
     * трёх средних месячных (шести в районе Крайнего Севера, [Job.farNorthOn]); средний месячный для предела — по ПП № 1540 ([Settle.severanceLimit]).
     */
    fun settlement(job: Job): Settlement? {
        val end = job.endedOn ?: return null
        val (avg, basis) = average(job, Vacation(end, end))
        val start = job.startedAt
        val excess = if (start == null) 0 else Settle.unpaidExcess(start, end, job.unpaid)
        val months = if (start == null) 0 else Settle.workedMonths(start, end.plusDays(-excess.toLong()))
        val used = vacationsOf(job).sumOf { (it.end.epochDay - it.start.epochDay + 1).toInt() } + job.vacationUsedBefore
        val earnedH = if (start == null) 0L else divRound(job.vacationDaysYear * 100L * months, 12)
        val unusedH = if (start == null) 0L else Settle.unusedHundredths(job.vacationDaysYear, months, used)
        val pay = severancePay(job, end)
        val free = Settle.freeMonths(job.farNorthOn(end))
        val counted = listOf(end.y - 2, end.y - 1).sumOf { yearEarnings(job, job, it).counted }
        val days = Settle.limitDays(excludedDays(job, Date(end.y - 2, 1, 1), Date(end.y - 1, 12, 31)))
        val mrot = SickRules.mrot(end.y)
        return Settlement(
            end, avg, basis, months, earnedH, used, unusedH, Settle.compensation(avg, unusedH), pay.sum, Settle.severanceLimit(counted, days, mrot, free),
            free, Settle.severanceLimit(counted, days, mrot, 1), pay.avg, pay.byHours, if (job.severanceSum > 0) 0 else job.severanceDays, pay.minutes, excess,
        )
    }

    /** Дни из больничных и отпусков без сохранения за период [from]–[to]: они исключаются из расчётного периода для предела пособия (ПП № 1540). */
    private fun excludedDays(job: Job, from: Date, to: Date): Int {
        val days = HashSet<Long>()
        for (r in job.sick.map { it.start to it.end } + job.unpaid.map { it.start to it.end })
            for (e in maxOf(r.first.epochDay, from.epochDay)..minOf(r.second.epochDay, to.epochDay)) days += e
        return days.size
    }

    /** Выходное пособие: сумма [sum], средний заработок [avg] (за день или за час, [byHours]) и минуты графика пособия. */
    private class Severance(val sum: Kop, val avg: Kop, val byHours: Boolean, val minutes: Long)

    /** Минуты рабочего дня [d] по графику: смена цикла или часы по производственному календарю. */
    private fun dayMinutes(job: Job, d: Date): Long =
        if (job.schedule.byCycle) job.schedule.cycle.shiftMinutes.toLong() else cal.dayHours(d, job.schedule.mode == WorkMode.SIX) * 60L

    /** Рабочие дни по графику со дня после [end]: первые [n] штук. */
    private fun daysAfter(job: Job, end: Date, n: Int): List<Date> =
        generateSequence(end.plusDays(1)) { it.plusDays(1) }.filter { job.schedule.scheduled(cal, it) }.take(n).toList()

    /**
     * Рабочие дни, за которые полагается выходное пособие, по умолчанию: рабочие дни по графику за месяц после последнего дня
     * (со следующего дня по ту же дату следующего месяца, ст. 178 ТК: не больше месяца со дня увольнения).
     */
    fun severanceDefaultDays(job: Job, end: Date): Int {
        val last = Settle.addMonths(end, 1)
        return generateSequence(end.plusDays(1)) { it.plusDays(1) }.takeWhile { it <= last }.count { job.schedule.scheduled(cal, it) }
    }

    /**
     * Выходное пособие по среднему заработку (ч. 3 ст. 139 ТК, п. 9 ПП № 922): начислено за 12 месяцев до месяца последнего дня за
     * отработанные дни ÷ отработанные рабочие дни по графику (без дней отпуска, больничных и без сохранения) × рабочие дни пособия.
     * Вахта и смены (суммированный учёт, п. 13): средний часовой × часы смен пособия. Нет заработка за 12 месяцев — по дням месяца
     * последнего дня до него, и нет его — от оклада с районным и северными ÷ рабочие дни месяца.
     */
    private fun severancePay(job: Job, end: Date): Severance {
        if (job.severanceSum > 0) return Severance(job.severanceSum, 0, false, 0)
        if (job.severanceDays <= 0) return Severance(0, 0, false, 0)
        val v = Vacation(end, end)
        val start = job.startedAt
        val prior = priorMonths(job)
        val byHours = job.schedule.byCycle
        fun worked(m: YearMonth, last: Date) = m.dates().filter { d -> d <= last && (start == null || d >= start) && !otherLeave(job, d, v) && job.schedule.scheduled(cal, d) }
        var earned = 0L; var days = 0; var minutes = 0L
        for (m in generateSequence(end.ym.prev()) { it.prev() }.take(12)) {
            if (start != null && m < start.ym) continue
            earned += if (m in prior) priorEarned(job, m, v) else earnedFor(job, m, v)
            worked(m, m.last).let { w -> days += w.size; minutes += w.sumOf { dayMinutes(job, it) } }
        }
        if (earned <= 0 || days == 0 || minutes == 0L) {
            val m = end.ym
            val w = worked(m, end)
            val part = Payroll(cal, job.terms, start, until = end.plusDays(1), sch = job.schedule)
                .month(m, job.vacations, sick = job.sick, unpaid = job.unpaid, overtime = job.overtime).gross
            if (part > 0 && w.isNotEmpty()) { earned = part; days = w.size; minutes = w.sumOf { dayMinutes(job, it) } }
            else {
                val t = job.termsAt(end)
                val all = worked(m, m.last)
                earned = t.salary + pct(t.salary, t.districtBp) + pct(t.salary, t.northBp)
                days = maxOf(1, all.size); minutes = maxOf(1L, all.sumOf { dayMinutes(job, it) })
            }
        }
        val next = daysAfter(job, end, job.severanceDays)
        val nextMinutes = next.sumOf { dayMinutes(job, it) }
        return if (byHours) {
            val perHour = divRound(earned * 60, minutes)
            Severance(divRound(perHour * nextMinutes, 60), perHour, true, nextMinutes)
        } else {
            val perDay = divRound(earned, days.toLong())
            Severance(perDay * job.severanceDays, perDay, false, nextMinutes)
        }
    }

    /** Дата последней зарплаты закончившейся работы: в неё приходят компенсация и выходное пособие. Это последний рабочий день. */
    private fun settlementDate(job: Job): Date? = job.endedOn

    /** Последняя зарплата [pay] с компенсацией и выходным пособием, если это зарплата за месяц последнего дня. */
    private fun withSettlement(job: Job, x: YearMonth, pay: JobPay): JobPay {
        if (job.endedOn?.ym != x) return pay
        val st = settlement(job) ?: return pay
        val tax = yearTax(job, pay.date.y).tax
        val parts = buildList {
            if (st.compensation > 0) add(PayExtra("Компенсация отпуска", st.compensation, tax["term:comp"]?.main ?: 0L, "comp"))
            if (st.severance > 0) add(PayExtra("Выходное пособие", st.severance, tax["term:sev"]?.main ?: 0L, "sev"))
        }
        if (parts.isEmpty()) return pay
        return pay.copy(gross = pay.gross + parts.sumOf { it.gross }, ndfl = pay.ndfl + parts.sumOf { it.ndfl }, extras = parts)
    }

    // ---------- Больничный (задача №3) ----------

    /**
     * Заработок за два календарных года перед годом начала больничного. Год введён вручную ([Job.earningsByYear]) — берётся он;
     * иначе начислено по расчётам приложения за месяцы года (месяцы до «Работаю с» не берутся) плюс отпускные, выплаченные в этом году.
     */
    fun sickYears(job: Job, leave: SickLeave): List<SickYear> = sickYearsOf(job, sickView(job, leave), leave)

    /** Условия, по которым выплачено пособие работодателя: выплата, которая уже пришла до ввода задним числом, остаётся прежней. */
    private fun sickView(job: Job, leave: SickLeave): Job = paidView(job) { employerPayday(it, leave.end) }

    /** [job] — работа (отпускные в заработок идут такими, как выплачены), [view] — её условия на день выплаты пособия. */
    private fun sickYearsOf(job: Job, view: Job, leave: SickLeave): List<SickYear> = listOf(leave.start.y - 2, leave.start.y - 1).map { yearEarnings(job, view, it) }

    /** Заработок за календарный год [y] (введённый вручную или по расчётам приложения с отпускными года) и предельная база года. */
    private fun yearEarnings(job: Job, view: Job, y: Int): SickYear {
        val manual = view.earningsByYear[y]
        if (manual != null) return SickYear(y, manual, SickRules.limit(y), manual = true, months = 12)
        val start = view.startedAt
        val ms = (1..12).map { YearMonth(y, it) }.filter { start == null || it.last >= start }
        val earned = ms.sumOf { rawSlip(view, it).gross } + rawVacationPays(job).filter { it.date.y == y }.sumOf { it.gross }
        return SickYear(y, earned, SickRules.limit(y), manual = false, months = ms.size)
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
        val vj = sickView(job, leave)
        return Sick.pay(leave, sickYearsOf(job, vj, leave), vj.termsAt(leave.start).districtBp, job.seniorityMonths, employerPayday(vj, leave.end), sfr)
    }

    private fun rawSickPays(job: Job): List<SickPay> = sickOf(job).map { rawSickPay(job, it) }

    /** Пособие: часть работодателя идёт в основную базу года (НДФЛ по накопленной базе на день выплаты), часть СФР — 13% с выплаты. */
    fun sickPay(job: Job, leave: SickLeave): SickPay = withYearTax(job, rawSickPay(job, leave))

    private fun withYearTax(job: Job, p: SickPay): SickPay =
        yearTax(job, p.employerDate.y).tax["sick:${p.leave.start}"]?.let { p.copy(employerNdfl = it.main) } ?: p

    fun sickPays(job: Job): List<SickPay> = rawSickPays(job).map { withYearTax(job, it) }

    /** Зарплата (вторая выплата месяца), которая получает перерасчёт: ключ как у [BasePay], ссылка как у [JobPay]. */
    private class PayEvent(val date: Date, val ref: String, val key: String)

    /** Вторые выплаты зарплаты, которые приходят в месяце [ym] (без сумм: только дата и ключи). Аванс и отпускные перерасчёт не получают. */
    private fun salaryEvents(job: Job, ym: YearMonth): List<PayEvent> {
        val start = job.startedAt
        val end = job.endedOn
        return listOf(ym.prev().prev(), ym.prev(), ym).filter { x -> (start == null || x.last >= start) && (end == null || x.first <= end) }
            .mapNotNull { x -> paidSlip(job, x).salaryDate.takeIf { it.ym == ym }?.let { PayEvent(it, "salary:${job.id}:$x", "sal:$x") } }
    }

    /**
     * Первая выплата зарплаты после дня [e] (дата строго позже [e]): с ней приходит перерасчёт и доудержание (FIN-RECALC).
     * Не аванс, не отпускные и не больничное пособие. null — зарплат дальше нет.
     */
    private fun nextSalaryAfter(job: Job, e: Date): PayEvent? =
        generateSequence(e.ym.prev()) { it.next() }.take(4).flatMap { salaryEvents(job, it).asSequence() }.filter { it.date > e }.minByOrNull { it.date }

    /** Перерасчёт [part] в зарплате с ключом [payKey] (дата [date], ссылка [ref]). */
    private class RecalcItem(val payKey: String, val ref: String, val date: Date, val part: PayRecalc)

    private val termRecalcCache = HashMap<String, Map<String, List<RecalcItem>>>()

    /**
     * Перерасчёт за прошлые месяцы по ключам зарплат: после каждого ввода задним числом (день e) за каждый месяц, зарплата за который
     * уже пришла (не позже e), набегает разница между новыми условиями и прежними, а приходит она с первой зарплатой после e.
     * Разница месяца — общая по основной и районной базе: меньше или равна нулю — не выплачивается (понижение задним числом
     * ничего не забирает назад), больше — приходит, а части по базам сохраняют свой знак (оклад повысили, северную снизили).
     * Отпускные, которые уже пришли, пересчитываются, если повышение задним числом попало в их расчётный период
     * (ПП № 922, п. 16): разница отпускных тоже строка перерасчёта, с тем же правилом про знак. Больничные не пересчитываются.
     */
    private fun termRecalcs(job: Job): Map<String, List<RecalcItem>> {
        val cuts = termCuts(job)
        if (cuts.isEmpty()) return emptyMap()
        return termRecalcCache.getOrPut(job.id) {
            val out = LinkedHashMap<String, MutableList<RecalcItem>>()
            for ((i, e) in cuts.withIndex()) {
                val k = i + 1
                val target = nextSalaryAfter(job, e) ?: continue
                fun add(part: PayRecalc) {
                    val list = out.getOrPut(target.key) { ArrayList() }
                    val at = list.indexOfFirst { it.part.key == part.key }
                    if (at >= 0) list[at] = RecalcItem(target.key, target.ref, target.date, part.copy(main = list[at].part.main + part.main, district = list[at].part.district + part.district))
                    else list += RecalcItem(target.key, target.ref, target.date, part)
                }
                var m = profile.startMonth.prev().prev()
                while (m <= e.ym) {
                    val salary = paidSlip(job, m).salaryDate
                    if (salary >= profile.startMonth.first && paidIndex(job) { rawSlip(it, m).salaryDate } < k) {
                        val before = rawSlip(termsView(job, k - 1), m)
                        val after = rawSlip(termsView(job, k), m)
                        val main = after.mainBase - before.mainBase
                        val district = after.districtBase - before.districtBase
                        if (main + district > 0) add(PayRecalc(m, main, district))
                    }
                    m = m.next()
                }
                for (v in vacationsOf(job)) {
                    val paidOn = payroll(vacationView(job, v), v.start.ym).vacationDate(v)
                    if (paidOn < profile.startMonth.first || paidIndex(job) { payroll(it, v.start.ym).vacationDate(v) } >= k) continue
                    val diff = vacationPayIn(termsView(job, k), v).gross - vacationPayIn(termsView(job, k - 1), v).gross
                    if (diff > 0) add(PayRecalc(v.start.ym, diff, 0, vacation = v.start))
                }
            }
            // Порядок один и для листка, и для НДФЛ в базе: по месяцам, в месяце зарплата, потом отпускные.
            out.mapValues { (_, list) -> list.sortedWith(compareBy<RecalcItem>({ it.part.ym }, { it.part.vacation != null })) }
        }
    }

    /** Зарплата [pay] с перерасчётом, который приходит с ней (ключ выплаты [key]): сумма и НДФЛ выплаты растут на него. */
    private fun withRecalc(job: Job, key: String, pay: JobPay): JobPay {
        val items = termRecalcs(job)[key] ?: return pay
        val tax = yearTax(job, pay.date.y).tax
        val parts = items.map { r -> tax["rc:$key:${r.part.key}"].let { t -> if (t == null) r.part else r.part.copy(ndfl = t.main + t.district) } }
        return pay.copy(gross = pay.gross + parts.sumOf { it.gross }, ndfl = pay.ndfl + parts.sumOf { it.ndfl }, recalc = parts)
    }

    /** Все выплаты с перерасчётом за прошлые месяцы (задача №28), по датам: для предпросмотра правки и пояснений. */
    fun recalcPayments(job: Job): List<JobPay> = months.flatMap { jobPayments(job, it) }.filter { it.recalc.isNotEmpty() }.sortedBy { it.date }

    /**
     * Выплаты работодателя, которые приходят в месяце [ym]: аванс, вторая выплата зарплаты, отпускные, больничные
     * (часть работодателя и часть СФР). Суммы — до удержаний: начислено и НДФЛ каждой выплаты.
     */
    fun jobPayments(job: Job, ym: YearMonth): List<JobPay> {
        val out = ArrayList<JobPay>()
        val start = job.startedAt
        val end = job.endedOn
        for (x in listOf(ym.prev().prev(), ym.prev(), ym)) {
            if (start != null && x.last < start) continue
            if (end != null && x.first > end) continue
            val p = slip(job, x)
            if (p.salaryDate.ym == ym) out += withSettlement(job, x, withRecalc(job, "sal:$x", JobPay(p.salaryDate, "Зарплата за ${monthName(x)}", "salary:${job.id}:$x", p.salaryGross, maxOf(0L, p.ndfl - p.advanceNdfl), period = x)))
            if (p.advanceDate.ym == ym) out += JobPay(p.advanceDate, "Аванс за ${monthName(x)}", "advance:${job.id}:$x", p.advanceGross, p.advanceNdfl, period = x)
        }
        onceBonuses(job).filter { it.date.ym == ym }.forEach { o ->
            val tax = onceTax(job, o)
            out += JobPay(o.date, "Премия «${o.bonus.name}»", onceRef(job, o), o.gross, tax.main + tax.district, period = o.date.ym)
        }
        vacationPays(job).filter { it.date.ym == ym }.forEach { out += JobPay(it.date, "Отпускные", "vacation:${job.id}:${it.vacation.start}", it.gross, it.ndfl, period = it.vacation.start.ym) }
        sickPays(job).forEach { p ->
            val ref = "sick:${job.id}:${p.leave.start}"
            if (p.employerDate.ym == ym) out += JobPay(p.employerDate, "Больничный, работодатель", ref, p.employerGross, p.employerNdfl, period = p.leave.start.ym)
            if (p.sfrDays > 0 && p.sfrDate.ym == ym) out += JobPay(p.sfrDate, "Больничный, СФР", "$ref:sfr", p.sfrGross, p.sfrNdfl, period = p.leave.start.ym)
        }
        return out
    }

    private class Ledger { val results = HashMap<Pair<String, Date>, WithholdResult>(); var through: YearMonth? = null; val debts = HashMap<String, Kop>() }
    private val ledgers = HashMap<String, Ledger>()

    /** Первая по дате выплата месяца среди тех, где действует запись [w]: с неё удерживается твёрдая сумма в месяц. */
    private fun isFirst(w: Withhold, pays: List<JobPay>, pay: JobPay): Boolean =
        pays.filter { w.activeOn(it.date) && (!it.ref.endsWith(":sfr") || w.onSfr) }.minWithOrNull(compareBy<JobPay>({ it.date }, { it.ref })) == pay

    /** Записи удержаний, известные к выплате в день [date]: введённые задним числом в этот день или позже её не касаются. */
    private fun knownWithholds(job: Job, date: Date): List<Withhold> =
        if (job.withholdCutDates().isEmpty()) job.withholds else job.withholdsKnownAt(date.plusDays(-1))

    private fun computeWithhold(job: Job, pay: JobPay, pays: List<JobPay>, debts: Map<String, Kop>): WithholdResult {
        val list = knownWithholds(job, pay.date).filter { !it.self && (!pay.ref.endsWith(":sfr") || it.onSfr) }
        return Withholds.apply(list, pay.date, pay.gross, pay.ndfl, { w -> isFirst(w, pays, pay) }, debts, whRecalc(job)[pay.ref to pay.date] ?: emptyMap())
    }

    private val whRecalcCache = HashMap<String, Map<Pair<String, Date>, Map<String, List<RecalcPart>>>>()

    /**
     * Доудержание за прошлые месяцы: запись удержания введена или изменена задним числом (день ввода e). Выплаты не позже e уже
     * пришли без неё; сколько с них положено по новой записи сверх прежней (по их собственной сумме после НДФЛ, без их предела),
     * набегает за месяц выплаты и удерживается с первой зарплаты после e (FIN-RECALC), вместе с остальными удержаниями и в их пределе (ст. 138 ТК).
     * То, что в предел не поместилось, уходит долгом на следующие выплаты, как и всё остальное. Меньше нуля не бывает:
     * если запись задним числом уменьшили, назад ничего не возвращается (FIN-RECALC: ст. 137 ТК, ст. 116 СК). Ключ: ссылка и дата выплаты → ключ строки → месяцы.
     */
    private fun whRecalc(job: Job): Map<Pair<String, Date>, Map<String, List<RecalcPart>>> {
        val cuts = job.withholdCutDates()
        if (cuts.isEmpty()) return emptyMap()
        return whRecalcCache.getOrPut(job.id) {
            val out = LinkedHashMap<Pair<String, Date>, LinkedHashMap<String, LinkedHashMap<YearMonth, Kop>>>()
            for (e in cuts) {
                val target = nextSalaryAfter(job, e) ?: continue
                val was = job.withholdsKnownAt(e.plusDays(-1))
                val now = job.withholdsKnownAt(e)
                // (ключ строки, месяц) → сколько добавилось по выплатам, которые пришли не позже e
                val diff = LinkedHashMap<Pair<String, YearMonth>, Kop>()
                var m = profile.startMonth.prev()
                while (m <= e.ym) {
                    val pays = jobPayments(job, m)
                    for (pay in pays) {
                        if (pay.date > e || pay.date < profile.startMonth.first) continue
                        val sfr = pay.ref.endsWith(":sfr")
                        fun wanted(ws: List<Withhold>) = ws.filter { !it.self && it.activeOn(pay.date) && (!sfr || it.onSfr) }.groupBy { it.key }
                            .mapValues { (_, rs) -> rs.sumOf { w -> Withholds.wanted(w, pay.date, pay.gross, pay.ndfl, isFirst(w, pays, pay)) } }
                        val a = wanted(was); val b = wanted(now)
                        for (key in b.keys) {
                            val d = (b[key] ?: 0L) - (a[key] ?: 0L)
                            if (d != 0L) diff.merge(key to (pay.period ?: pay.date.ym), d) { x, y -> x + y }
                        }
                    }
                    m = m.next()
                }
                for ((km, d) in diff) {
                    if (d <= 0) continue
                    val byKey = out.getOrPut(target.ref to target.date) { LinkedHashMap() }
                    val months = byKey.getOrPut(km.first) { LinkedHashMap() }
                    months.merge(km.second, d) { x, y -> x + y }
                }
            }
            out.mapValues { (_, byKey) -> byKey.mapValues { (_, months) -> months.entries.sortedBy { it.key }.map { RecalcPart(it.key, it.value) } } }
        }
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
        if (knownWithholds(job, pay.date).none { !it.self && it.activeOn(pay.date) } && whRecalc(job)[pay.ref to pay.date].isNullOrEmpty()) return WithholdResult(pay.net, emptyList(), 0)
        if (pay.date.ym >= profile.startMonth) ledgerFor(job, pay.date.ym).results[pay.ref to pay.date]?.let { return it }
        return computeWithhold(job, pay, pays, emptyMap())
    }

    /** Удержания из выплаты работы с номером [ref] в день [date] (для листка выплаты); null — такой выплаты нет. */
    fun withholdOf(job: Job, ref: String, date: Date): WithholdResult? {
        val pays = jobPayments(job, date.ym)
        val pay = pays.firstOrNull { it.ref == ref && it.date == date } ?: return null
        return withhold(job, pay, pays)
    }

    fun incomes(ym: YearMonth): List<Flow> = incomesBuild(ym, true)

    /** Доходы месяца; [capped] = false — перевод с накоплений не урезан до остатка (так их видит лента целей, чтобы не ходить по кругу через взносы в накопления). */
    private fun incomesBuild(ym: YearMonth, capped: Boolean): List<Flow> {
        val out = ArrayList<Flow>()
        val two = profile.jobs.size > 1
        for (job in profile.jobs) {
            val tag = if (two) " · ${job.name}" else ""
            val pays = jobPayments(job, ym)
            pays.forEach { pay -> out += Flow(pay.date, pay.title + tag, pay.net - withhold(job, pay, pays).total, Flow.Kind.INCOME, pay.ref) }
        }
        profile.side.filter { it.active(ym) }.forEach { s -> sideAmount(s, ym).takeIf { it > 0 }?.let { out += Flow(ym.day(s.day), s.name, it, Flow.Kind.INCOME, "side:${s.id}") } }
        // Перевод с накоплений на свой счёт — плановый доход (деньги на жизнь растут), см. [transferLife], но не больше прогнозного
        // остатка накопительного счёта на дату перевода: сверх остатка денег нет (задача №20). Доход на накопительный счёт сюда не входит:
        // он меняет только накопления, см. [savingsOps].
        val fromSavings = recMonth(ym, RecKind.TRANSFER).filter { it.kind == Flow.Kind.INCOME }.let { l -> if (capped) l.mapNotNull(::capBySavings) else l }
        // Новый кредит (задача №33): в день получения деньги приходят на счёт кредита как обычный плановый доход.
        profile.loans.forEachIndexed { i, l ->
            val d = l.startsOn
            if (l.paysOut && d != null && d.ym == ym) out += Flow(d, "Кредит: ${l.name}", l.amount, Flow.Kind.INCOME, "loanin:$i")
        }
        return (out.map(::planned) + recMonth(ym, RecKind.INCOME).filterNot(::onSavings) + fromSavings).filter(::inPlan).sortedBy { it.date }
    }

    /**
     * Повторение правила [r] на дату [d] как строка плана: ref «rec:id:дата». Перевод со своего счёта на накопительный
     * идёт как взнос в цель ([Flow.Kind.GOAL], уменьшает деньги на жизнь), с накопительного на свой — как доход
     * ([Flow.Kind.INCOME]); нейтральный остаётся [Flow.Kind.TRANSFER].
     */
    private fun recFlow(r: Recurring, d: Date): Flow = Flow(d, r.name, r.amount, when (r.kind) {
        RecKind.SPEND -> Flow.Kind.PAYMENT
        RecKind.INCOME -> Flow.Kind.INCOME
        RecKind.TRANSFER -> when (transferLife(r)) { -1 -> Flow.Kind.GOAL; 1 -> Flow.Kind.INCOME; else -> Flow.Kind.TRANSFER }
    }, r.ref(d))

    /** Повторения своих правил вида [kind] в месяце [ym] с правками отдельных дат; пропущенные (сумма 0) не входят. */
    private fun recMonth(ym: YearMonth, kind: RecKind): List<Flow> =
        profile.recurring.filter { it.kind == kind }.flatMap { r -> r.dates(ym.first, ym.last).map { d -> planned(recFlow(r, d)) } }.filter { it.amount > 0 }

    /** Повторения правила [r] от даты [from] (по плановой дате) до конца плана, с правками; пропущенные не входят. */
    fun occurrences(r: Recurring, from: Date): List<Flow> =
        months.flatMap { ym -> r.dates(maxOf(from, ym.first), ym.last) }.map { planned(recFlow(r, it)) }.filter { it.amount > 0 }

    /** Правило, которому принадлежит строка плана «rec:id:дата»; null — строка не из повторяющихся. */
    fun recOf(ref: String): Recurring? = Recurring.idOf(ref)?.let { id -> profile.recurring.firstOrNull { it.id == id } }

    /** Строка плана — повторяющийся перевод (в плане и лесенке он идёт как цель или доход, но это не взнос и не заработок). */
    fun isTransfer(f: Flow): Boolean = recOf(f.ref)?.kind == RecKind.TRANSFER

    private fun hasAccount(name: String?) = name != null && profile.accounts.any { it.name == name }

    /**
     * Как повторяющийся перевод [r] действует на деньги на жизнь. -1: со своего счёта на накопительный, плановый расход
     * в свою дату, как взнос в цель. 1: с накопительного на свой, плановый доход. 0: между двумя счетами одного рода
     * (оба для жизни или оба накопительные), только остатки. null: перевод не считается: нет счёта «куда», он закрыт,
     * совпадает со счётом «откуда» или кредитка и кредит стоят в «куда» или в «откуда» (погашение идёт по плану карты
     * и графику кредита; повторять снятие и переводы с кредитки нельзя: у каждого своя комиссия и проценты, задача №14 ведёт только разовые).
     */
    fun transferLife(r: Recurring): Int? {
        val from = profile.accounts.firstOrNull { it.name == r.account } ?: profile.accounts.firstOrNull { it.kind == Account.Kind.OWN } ?: return null
        val to = profile.accounts.firstOrNull { it.name == r.to } ?: return null
        if (from.name == to.name) return null
        if (to.kind == Account.Kind.CARD || profile.loans.any { it.name == to.name }) return null
        if (from.kind == Account.Kind.CARD || profile.loans.any { it.name == from.name }) return null
        val a = from.kind == Account.Kind.SAVINGS
        val b = to.kind == Account.Kind.SAVINGS
        return when { b && !a -> -1; a && !b -> 1; else -> 0 }
    }

    /**
     * Повторяющиеся переводы между счетами одного рода (оба для жизни или оба накопительные) в месяце [ym]. Деньги на жизнь
     * не меняют, в план не входят: двигают только остатки. Переводы на накопления и с них идут в [fixed] и [incomes].
     */
    fun transfers(ym: YearMonth): List<Flow> = recMonth(ym, RecKind.TRANSFER).filter(::inPlan).filter { f ->
        f.kind == Flow.Kind.TRANSFER && recOf(f.ref)?.let { transferLife(it) } == 0
    }.sortedBy { it.date }

    /** Строка повторяющегося дохода или траты привязана к накопительному счёту: на деньги на жизнь она не действует (задача №20). */
    private fun onSavings(f: Flow): Boolean {
        val a = recOf(f.ref)?.takeIf { it.kind != RecKind.TRANSFER }?.account ?: return false
        return profile.accounts.any { it.name == a && it.kind == Account.Kind.SAVINGS }
    }

    /**
     * Повторяющиеся доход на накопительный счёт и трата с него в месяце [ym]: меняют только остатки и прогноз накоплений
     * ([balances], [savings]), деньги на жизнь не трогают (решение тим-лида, задача №20). Как в сверке: операции на накоплениях жизнь не меняют.
     */
    fun savingsOps(ym: YearMonth): List<Flow> =
        (recMonth(ym, RecKind.INCOME) + recMonth(ym, RecKind.SPEND)).filter(::onSavings).filter(::inPlan).sortedBy { it.date }

    /** Перевод с накоплений на свой счёт, урезанный до прогнозного остатка на его дату; null — взять нечего. Остальные строки как есть. */
    private fun capBySavings(f: Flow): Flow? {
        val got = savingsTakes[f.ref]?.got ?: return f
        return when { got >= f.amount -> f; got > 0L -> f.copy(amount = got); else -> null }
    }

    /**
     * Перевод с накопительного счёта на свой, который больше прогнозного остатка накопительного: [wanted] — сколько задано,
     * [got] — сколько реально можно взять, [balance] — прогноз остатка перед переводом.
     */
    data class SavingsShort(val ref: String, val name: String, val account: String, val date: Date, val wanted: Kop, val got: Kop, val balance: Kop)

    private class SavEvent(val date: Date, val acc: String, val delta: Kop, val ref: String, val take: Boolean)

    /**
     * Проверка переводов с накоплений на свой счёт (задача №20): остаток накопительного счёта
     * идёт от остатка на дату сверки по дням вперёд (взносы в цели, переводы, доходы и траты на счёте, записанные операции).
     * Перевод берёт не больше остатка на его день: деньги на жизнь получают только взятое ([incomes]), сверх — ничего
     * (решение тим-лида, задача №20), а в радаре остаётся предупреждение. Сама проверка не зависит от [incomes], поэтому не ходит по кругу.
     */
    val savingsShortfalls: List<SavingsShort> by lazy { savingsTakes.values.filter { it.got < it.wanted }.sortedBy { it.date } }

    /** Все переводы с накоплений на свой счёт после даты остатков: ключ — ref строки плана, значение — сколько реально можно взять. */
    private val savingsTakes: Map<String, SavingsShort> by lazy {
        val names = profile.accounts.filter { it.kind == Account.Kind.SAVINGS }.map { it.name }.toSet()
        if (names.isEmpty() || profile.recurring.none { it.kind == RecKind.TRANSFER }) return@lazy emptyMap<String, SavingsShort>()
        val main = profile.accounts.firstOrNull { it.kind == Account.Kind.OWN }?.name
        val bal = HashMap<String, Kop>()
        profile.accounts.filter { it.name in names }.forEach { bal[it.name] = it.balance }
        val start = profile.balancesAt
        val ev = ArrayList<SavEvent>()
        profile.ops.filter { !it.inBalance && it.account in names }.forEach { o -> ev += SavEvent(maxOf(o.date, start.plusDays(1)), o.account, o.amount, "", false) }
        for (ym in months) {
            for (c in contribs(ym)) {
                val d = ym.day(c.day)
                if (c.account in names && d > start && (profile.planFrom == null || d > profile.planFrom)) ev += SavEvent(d, c.account, c.amount, "", false)
            }
            for (f in (recMonth(ym, RecKind.TRANSFER) + recMonth(ym, RecKind.INCOME) + recMonth(ym, RecKind.SPEND)).filter(::inPlan)) {
                if (f.date <= start) continue
                val r = recOf(f.ref) ?: continue
                when (r.kind) {
                    RecKind.INCOME -> { val a = r.account; if (a != null && a in names) ev += SavEvent(f.date, a, f.amount, "", false) }
                    RecKind.SPEND -> { val a = r.account; if (a != null && a in names) ev += SavEvent(f.date, a, -f.amount, "", false) }
                    RecKind.TRANSFER -> {
                        val life = transferLife(r) ?: continue
                        val src = r.account ?: main ?: continue
                        val dst = r.to ?: continue
                        if (life == 1) ev += SavEvent(f.date, src, f.amount, f.ref, true)
                        else {
                            if (src in names) ev += SavEvent(f.date, src, -f.amount, "", false)
                            if (dst in names) ev += SavEvent(f.date, dst, f.amount, "", false)
                        }
                    }
                }
            }
        }
        val out = LinkedHashMap<String, SavingsShort>()
        // В один день сначала приходы, потом списания.
        for (e in ev.sortedWith(compareBy<SavEvent>({ it.date }, { it.take || it.delta < 0 }))) {
            if (!e.take) { bal[e.acc] = (bal[e.acc] ?: 0L) + e.delta; continue }
            val have = bal[e.acc] ?: 0L
            val got = minOf(e.delta, maxOf(0L, have))
            out[e.ref] = SavingsShort(e.ref, recOf(e.ref)?.name ?: "", e.acc, e.date, e.delta, got, have)
            bal[e.acc] = have - got
        }
        out
    }

    /**
     * Накопления на счетах накоплений на конец месяца [ym] (без процентов). Идут от остатков [accounts] на [today] и
     * прибавляют всё, что ещё впереди с месяца [from]: взносы в цели; повторяющиеся переводы на накопления (плюс счёту
     * «куда»); повторяющиеся переводы с накоплений (минус со счёта «откуда»); между двумя накопительными счетами — и то и другое.
     * Что уже случилось к [today] или отмечено выполненным, в остатках есть и второй раз не считается.
     */
    fun savings(accounts: List<Account>, today: Date, from: YearMonth, ym: YearMonth): Map<String, Kop> {
        val names = accounts.filter { it.kind == Account.Kind.SAVINGS }.map { it.name }.toSet()
        val moved = HashMap<String, Kop>()
        for (m in plan.map { it.ym }.filter { it in from..ym }) {
            for (c in contribs(m)) {
                if (c.account !in names || (m == from && c.day <= today.d)) continue
                moved[c.account] = (moved[c.account] ?: 0L) + c.amount
            }
            // Перевод идёт строкой плана: на накопления — в [fixed], с накоплений — в [incomes], между накопительными — в [transfers].
            // Туда же: повторяющийся доход на накопительный счёт (плюс) и трата с него (минус), задача №20 (остаток №18): они в [savingsOps].
            // Перевод с накоплений берётся в [incomes] уже урезанным до остатка: сверх остатка со счёта не уходит.
            (fixed(m) + incomes(m) + transfers(m)).filter(::isTransfer).plus(savingsOps(m))
                .filter { it.date > today && !(m <= today.ym && done(it)) }.forEach { f ->
                moves(f).forEach { (acc, k) -> if (acc in names) moved[acc] = (moved[acc] ?: 0L) + k }
            }
        }
        return accounts.filter { it.name in names }.associate { it.name to it.balance + (moved[it.name] ?: 0L) }
    }

    /**
     * Плановый доход с правкой «пришло иначе» (задача №26): сумма и дата только этого повторения, ключи
     * «ref@гггг-мм» и «date:ref@гггг-мм» (месяц — выплаты по плану). Правило будущих выплат не меняется.
     */
    private fun planned(f: Flow): Flow {
        val a = profile.overrides["${f.ref}@${f.date.ym}"]
        val d = profile.overrides["$DATE_KEY${f.ref}@${f.date.ym}"] ?: profile.overrides["$MOVE_KEY${f.ref}@${f.date.ym}"]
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

    /** Расчёт кредиток с льготным периодом по именам счетов: идёт вместе с графиком кредитов, потому что снятие без льготы стоит в очереди досрочки. */
    private val cardQueues: Map<String, CashQueue> by lazy {
        profile.accounts.filter { it.kind == Account.Kind.CARD && it.card != null }.associate { it.name to CashQueue(profile, it, months.last().last) }
    }

    /** Кредитки с льготным периодом: расчёт по дням до конца плана, по имени счёта. */
    val cards: Map<String, CardRun> by lazy {
        loanMonths // сначала очередь досрочки: она вносит деньги в снятие по ходу расчёта карты
        cardQueues.mapValues { (_, q) -> q.run() }
    }

    /** Погашение покупок жизни по карте: деньги уходят в свою дату, но в план и в деньги на жизнь не входят (покупка уже потратила жизнь). */
    fun cardCash(ym: YearMonth): List<Flow> =
        cards.values.flatMap { r -> r.flows.filter { it.date.ym == ym && !CardLedger.inPlan(it) } }.filter(::inPlan).sortedBy { it.date }

    /** Долг кредиток с льготой на конец месяца [ym] (основной долг и проценты), в порядке [cards]. */
    fun cardDebts(ym: YearMonth): List<Kop> = cards.values.map { it.at(ym.last).debt }

    /**
     * Деньги, взятые по кредиткам и уже лежащие на своих счетах для жизни, на конец месяца [ym]: основной долг покупок
     * (деньги на жизнь уже потрачены, а платёж по ним в план не входит) и доля снятий и переводов, пришедшая на свой счёт.
     * Резерв плана этих денег не знает, поэтому в капитале они прибавляются к деньгам, а весь долг карты вычитается: заём капитал не меняет.
     * «На свой счёт» определяет счёт получателя у связанной записи перевода ([CardCash.receiver]), с условиями снятия карты или без них.
     * Перевод на накопления и на другую карту «взятыми деньгами» не считается (накопления в капитале уже учтены, карта только переносит долг).
     * Комиссия считается взятой: она потратила деньги на жизнь, а долг вырос.
     *
     * Без условий снятия перевод лежит в долге покупок: из него вычитается всё, что ушло не на свой счёт.
     * Со снятием по льготе доля считается от остатка долга снятия (платёж по сроку в план не входит, долг и взятые деньги убывают вместе).
     * Со снятием без льготы платежи по нему входят в план и уменьшают резерв, поэтому взятые деньги не убывают, пока они лежат на счетах.
     */
    fun cardBorrowed(ym: YearMonth): Kop = cards.entries.sumOf { (name, r) -> borrowedOn(ym, name, r) }

    private fun borrowedOn(ym: YearMonth, name: String, r: CardRun): Kop {
        val gs = r.at(ym.last).groups.filter { !it.planned }
        val moved = profile.ops.filter { o -> o.account == name && !o.inBalance && o.date <= ym.last && o.category == OpCat.TRANSFER && o.amount < 0 }
        val toOwn = moved.filter { o -> CardCash.receiver(profile, o)?.let { x -> profile.accounts.any { a -> a.name == x.account && a.kind == Account.Kind.OWN } } == true }
        val c = r.terms.cash
        if (c == null) return maxOf(0L, gs.sumOf { it.principal } - (-moved.sumOf { it.amount } + toOwn.sumOf { it.amount }))
        val fees = profile.ops.filter { o -> o.account == name && !o.inBalance && o.date <= ym.last && CardCash.isFee(o) }.sumOf { -it.amount }
        val all = -moved.sumOf { it.amount } + fees
        val share = -toOwn.sumOf { it.amount } + fees
        val cash = gs.filter { it.cash }.sumOf { it.principal }
        val onCash = when {
            all <= 0 -> 0L
            r.terms.grace <= 0 || !c.grace -> share
            else -> divRound(cash * share, all)
        }
        return gs.filter { !it.cash }.sumOf { it.principal } + onCash
    }

    val loanMonths: List<LoanMonth> by lazy { profile.loanSchedule(months, cardQueues.values.filter { it.active }, feed) }

    /** Лента целей по порядку (задача №40); null — порядок не задан, всё как раньше. */
    private val feed: GoalFeed? by lazy {
        if (profile.goalOrder.isEmpty()) null
        else GoalFeed(profile, months, { cushionTargetSum }, { ym -> incomesBuild(ym, false).sumOf { it.amount } }, { ym -> fixedBuild(ym, false).sumOf { it.amount } },
            { ym -> baseLoans[ym]?.let { it.payments + it.prepay } ?: 0L }, ::savingsDrain)
    }

    /** Кредиты по графику без досрочки (только платежи и разовые погашения): верхняя оценка будущих платежей для ленты целей. */
    private val baseLoans: Map<YearMonth, LoanMonth> by lazy {
        payoff(profile.loans, 0L, months, profile.prepayOnce.groupBy { it.date.ym }.mapValues { (_, v) -> v.map { it.loan to it.amount } },
            payoffOrder(profile.loans, profile.strategy), emptyList(), { true }).associateBy { it.ym }
    }

    /**
     * Траты и переводы с накопительных счетов в месяце [ym] (счёт, сумма): записанные операции после даты остатков, повторяющиеся траты
     * и переводы с накоплений (FIN-SAVINGS-OPS). Без урезания по остатку: оно зависит от взносов, а лента целей считается раньше.
     * Взносы в цели сюда не входят. Каждая такая трата уменьшает долю целей на счёте.
     */
    private fun savingsDrain(ym: YearMonth): Map<String, Kop> {
        val names = profile.accounts.filter { it.kind == Account.Kind.SAVINGS }.map { it.name }.toSet()
        if (names.isEmpty()) return emptyMap()
        val out = HashMap<String, Kop>()
        fun add(a: String?, x: Kop) { if (a != null && a in names && x > 0L) out[a] = (out[a] ?: 0L) + x }
        val start = profile.balancesAt
        profile.ops.filter { !it.inBalance && it.amount < 0L }.forEach { o -> if (maxOf(o.date, start.plusDays(1)).ym == ym) add(o.account, -o.amount) }
        val main = profile.accounts.firstOrNull { it.kind == Account.Kind.OWN }?.name
        for (f in (recMonth(ym, RecKind.TRANSFER) + recMonth(ym, RecKind.SPEND)).filter(::inPlan)) {
            if (f.date <= start) continue
            val r = recOf(f.ref) ?: continue
            when (r.kind) {
                RecKind.SPEND -> add(r.account, f.amount)
                RecKind.TRANSFER -> if (transferLife(r) != null) add(r.account ?: main, f.amount)
                else -> {}
            }
        }
        return out
    }

    /**
     * Обязательные платежи месяца [ym]: кредиты по графику (без досрочки), минимальные платежи и погашения кредиток по плану, регулярные
     * платежи (счета, налоги, удержания «плачу сам», траты). Без досрочки, взносов в цели и разовых погашений. По ним считается подушка в месяцах расходов.
     */
    fun mandatory(ym: YearMonth): Kop =
        fixedBuild(ym, false).filter { it.kind == Flow.Kind.PAYMENT || it.kind == Flow.Kind.LOAN }.sumOf { it.amount } + (baseLoans[ym]?.payments ?: 0L)

    /**
     * Куда пошли деньги на цели по месяцам (задача №40); пусто, если порядок целей не задан.
     * [AllocMonth.shares] — взносы по ключам [GoalKey] в порядке целей.
     */
    val allocation: List<AllocMonth> by lazy { loanMonths; feed?.result ?: emptyList() }

    /** Строка плана для взноса [sh] цели по порядку; у досрочки её нет: досрочка идёт строками кредитов. */
    private fun allocFlow(ym: YearMonth, sh: AllocShare): Flow? = when {
        sh.amount <= 0L || sh.key == GoalKey.PREPAY -> null
        sh.key == GoalKey.CUSHION -> Flow(ym.day(GoalKey.CUSHION_DAY), "Подушка", sh.amount, Flow.Kind.GOAL, GoalKey.CUSHION)
        else -> profile.goals.firstOrNull { GoalKey.goal(it.id) == sh.key }?.let { g -> Flow(ym.day(g.day), g.name, sh.amount, Flow.Kind.GOAL, sh.key) }
    }

    /** Взносы месяца [ym] на счета целей: счёт, день, сумма. Свои взносы старых целей и взносы по порядку (задача №40). */
    private class Contrib(val account: String, val day: Int, val amount: Kop)

    private fun contribs(ym: YearMonth): List<Contrib> = buildList {
        for (g in profile.goals) {
            val a = g.account ?: continue
            if (GoalKey.goal(g.id) !in goalKeys && ym <= g.until) add(Contrib(a, g.day, g.monthly))
        }
        allocOf(ym)?.shares?.forEach { sh ->
            if (sh.amount <= 0L) return@forEach
            if (sh.key == GoalKey.CUSHION) profile.cushionAccount?.let { add(Contrib(it, GoalKey.CUSHION_DAY, sh.amount)) }
            else profile.goals.firstOrNull { GoalKey.goal(it.id) == sh.key }?.let { g -> g.account?.let { add(Contrib(it, g.day, sh.amount)) } }
        }
    }

    /** Раздача месяца [ym]; null — порядок не задан или месяца нет в плане. */
    fun allocOf(ym: YearMonth): AllocMonth? = if (profile.goalOrder.isEmpty()) null else allocation.firstOrNull { it.ym == ym }

    /** Ключи целей по порядку без устаревших (цель удалена). */
    val goalKeys: List<String> by lazy { profile.goalOrder.filter { GoalKey.goalId(it)?.let { id -> profile.goals.any { g -> g.id == id } } ?: true }.distinct() }

    /** Сколько нужно накопить по цели [key]: подушка, накопление; у досрочки — 0 (долг считает график). */
    fun goalTarget(key: String): Kop = feed?.target(key) ?: 0L

    /** Сколько уже есть к началу плана по цели [key] (остаток счёта цели или введённое «уже есть»). */
    fun goalHaveStart(key: String): Kop = feed?.haveStart(key) ?: 0L

    /** Месяц, когда цель [key] набрана; для досрочки — когда закрыты все кредиты; null — позже плана или цели нет. */
    fun goalCloses(key: String): YearMonth? {
        loanMonths
        return if (key == GoalKey.PREPAY) allLoansClosed else feed?.closedAt?.get(key)
    }

    /**
     * Подушка суммой: [Profile.cushionTarget] или число месяцев расходов × расходы в месяц (деньги на жизнь и все обязательные платежи месяца, см. [mandatory]), вверх до 100 ₽.
     * В режиме «Держать на жизнь» деньги на жизнь известны сразу, иначе — из расчёта без подушки.
     */
    val cushionTargetSum: Kop by lazy {
        if (profile.cushionTarget > 0) return@lazy profile.cushionTarget
        if (profile.cushionMonths <= 0) return@lazy 0L
        val first = months.first()
        val bills = mandatory(first)
        val life = if (profile.allocMode == AllocMode.LIFE && profile.lifeTarget > 0) profile.lifeTarget
            else Engine(profile.copy(goalOrder = profile.goalOrder - GoalKey.CUSHION), cal, months.size).plan.first().life
        ((life + bills) * profile.cushionMonths + 9_999) / 10_000 * 10_000
    }

    /** Месяц закрытия кредита [i] (первый месяц с нулевым долгом после открытия); null — позже плана. */
    fun loanEnd(i: Int): YearMonth? = loanEndMonth(profile.loans, loanMonths, i)

    /** Месяц, когда закрыты все кредиты, в том числе открытые позже рефинансированием; null — позже плана. */
    val allLoansClosed: YearMonth? by lazy {
        val open = profile.loans.mapNotNull { it.startsOn?.ym }.maxOrNull()
        loanMonths.firstOrNull { (open == null || it.ym >= open) && it.balances.all { b -> b == 0L } }?.ym
    }

    /** Долг кредита [i] на день [d]: остаток после последнего платежа и проценты по дням. */
    fun loanDebt(i: Int, d: Date): LoanDebt {
        val l = profile.loans[i]
        // Новый кредит до даты получения: долга нет (задача №33).
        if (l.paysOut && l.startsOn?.let { d < it } == true) return LoanDebt(0, 0, 0, d)
        return loanDebtAt(l, i, loanMonths, d, profile.prepayOnce)
    }

    /**
     * Погашение кредита [i], который человек закрыл датой (не рефинансированием): долг на эту дату — остаток после последнего платежа
     * и разовых досрочек до даты плюс проценты по дням ([loanDebtAt]). Он гасится целиком в день закрытия. null — кредит не закрыт
     * человеком или его месяц вне плана.
     */
    fun loanClosing(i: Int): LoanDebt? {
        val l = profile.loans.getOrNull(i)?.takeIf { it.closedByUser } ?: return null
        val d = l.closedOn ?: return null
        // В графике закрытый кредит в месяц закрытия уже обнулён: остаток до закрытия лежит в [LoanMonth.repaid].
        if (loanMonths.none { it.ym == d.ym }) return null
        val lm = loanMonths.map { m -> if (m.ym == d.ym) m.copy(balances = m.balances.mapIndexed { k, b -> if (k == i) m.repaid.getOrElse(i) { 0L } else b }) else m }
        return loanDebtAt(l, i, lm, d, profile.prepayOnce)
    }

    fun fixed(ym: YearMonth): List<Flow> = fixedBuild(ym, true)

    /** Кредитки с льготой без досрочки в снятие: платежи карт для расчёта целей по порядку, который идёт до расчёта очереди досрочки. */
    private val cardsEstimate: Map<String, CardRun> by lazy {
        profile.accounts.filter { it.kind == Account.Kind.CARD && it.card != null }.associate { it.name to CashQueue(profile, it, months.last().last).run() }
    }

    /**
     * Обязательное и отложенное месяца. [full] = false — без кредитов и целей: то, что не зависит от расчёта досрочки
     * (по нему лента целей считает, сколько денег остаётся, задача №40).
     */
    private fun fixedBuild(ym: YearMonth, full: Boolean): List<Flow> {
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
        if (full) loanMonths.firstOrNull { it.ym == ym }?.let { lm ->
            profile.loans.forEachIndexed { i, l ->
                lm.pays.getOrNull(i)?.takeIf { it > 0 }?.let { out += Flow(ym.day(l.day), "Платёж: ${l.name}", it, Flow.Kind.LOAN, "loan:$i") }
                val once = profile.prepayOnce.filter { it.loan == i && it.date.ym == ym }
                once.forEach { o -> out += Flow(o.date, "Досрочно: ${l.name}", o.amount, Flow.Kind.PREPAY, "once:${o.id}") }
                lm.prepays.getOrNull(i)?.let { it - once.sumOf { o -> o.amount } }?.takeIf { it > 0 }?.let { out += Flow(ym.day(20), "Досрочно: ${l.name}", it, Flow.Kind.PREPAY, "prepay:$i") }
                // Кредит закрыт датой: весь долг на эту дату гасится одной строкой в день закрытия.
                l.closedOn?.takeIf { it.ym == ym }?.let { d -> loanClosing(i)?.total?.takeIf { it > 0 }?.let { out += Flow(d, "Погашение «${l.name}»", it, Flow.Kind.LOAN, "loanclose:$i") } }
            }
        }
        // Новый кредит «на покупку»: такая же трата в день получения, деньги на жизнь не меняются (задача №33).
        profile.loans.forEachIndexed { i, l ->
            val d = l.startsOn
            if (l.paysOut && l.purpose == LoanEntry.BUY && d != null && d.ym == ym)
                out += Flow(d, "Покупка: ${l.purposeCategory.ifEmpty { l.name }}", l.amount, Flow.Kind.PAYMENT, "loanbuy:$i")
        }
        if (full) {
            profile.goals.filter { ym <= it.until && GoalKey.goal(it.id) !in goalKeys }.forEach { out += Flow(ym.day(it.day), it.name, it.monthly, Flow.Kind.GOAL, "goal:${it.id}") }
            // Цели по порядку: взносы по разбивке месяца (задача №40).
            allocOf(ym)?.shares?.forEach { sh -> allocFlow(ym, sh)?.let { out += it } }
        }
        // Кредитки с льготой: погашение групп из плана и минимальные платежи.
        (if (full) cards else cardsEstimate).values.forEach { r -> out += r.flows.filter { it.date.ym == ym && CardLedger.inPlan(it) } }
        // Удержания «плачу сам»: платёж на выбранный день месяца той же суммой, что удержал бы работодатель (без предела), с выплат месяца.
        for (job in profile.jobs) {
            if (job.withholds.none { it.self }) continue
            val pays = jobPayments(job, ym)
            val tag = if (profile.jobs.size > 1) " · ${job.name}" else ""
            for (w in job.withholds.filter { it.self }) {
                // Запись, введённая задним числом, к выплатам, которые уже пришли, не относится: недоплата прошлых месяцев в план не ставится.
                val src = pays.filter { it.date.plusDays(-1).let { d -> w.knownAt(d)?.activeOn(it.date) == true } && (!it.ref.endsWith(":sfr") || w.onSfr) }
                val amt = src.sumOf { pay -> w.knownAt(pay.date.plusDays(-1))?.let { wk -> Withholds.wanted(wk, pay.date, pay.gross, pay.ndfl, isFirst(wk, pays, pay)) } ?: 0L }
                // Платёж не раньше первой выплаты, с которой он считается: иначе он встал бы в прошлое и потерялся.
                if (amt > 0) out += Flow(maxOf(ym.day(w.payDay.coerceIn(1, 31)), src.minOf { it.date }), "${w.name}, плачу сам$tag", amt, Flow.Kind.PAYMENT, "wh:${job.id}:${w.key}")
            }
        }
        // Трата с накопительного счёта в план жизни не входит: она меняет только накопления, см. [savingsOps].
        out += recMonth(ym, RecKind.SPEND).filterNot(::onSavings)
        // Перевод со своего счёта на накопительный: плановый расход в свою дату, как взнос в цель.
        out += recMonth(ym, RecKind.TRANSFER).filter { it.kind == Flow.Kind.GOAL }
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
    /**
     * Какие счета меняет плановая строка. Если счёт у строки не задан, деньги берутся с первого своего счёта ([unassigned] = null)
     * или с безымянного «общего» счёта ([unassigned] = "") — так считает радар: главное — общая сумма своих денег,
     * нехватка на конкретном счёте — только для строк с явно заданным счётом (замечание Виталия 14.11.2026).
     */
    fun moves(f: Flow, unassigned: String? = null): List<Pair<String, Kop>> {
        val first = profile.accounts.firstOrNull { it.kind == Account.Kind.OWN }?.name ?: return emptyList()
        val main = unassigned ?: first
        // Повторяющийся перевод: со своего счёта на счёт «куда», в плане он расход, доход или нейтрален (см. [transferLife]).
        recOf(f.ref)?.takeIf { it.kind == RecKind.TRANSFER }?.let { r ->
            if (transferLife(r) == null) return emptyList()
            val dest = r.to ?: return emptyList()
            return listOf((r.account?.takeIf { hasAccount(it) } ?: main) to -f.amount, dest to f.amount)
        }
        // Доход без указанного счёта приходит на первый свой счёт (зарплатная карта), даже для радара.
        if (f.kind == Flow.Kind.INCOME) return listOf((profile.incomeAccount["${f.ref}@${f.planDate.ym}"]?.takeIf { a -> profile.accounts.any { it.name == a } }
            ?: recOf(f.ref)?.account?.takeIf { hasAccount(it) }
            ?: (if (f.ref.startsWith("loanin:")) f.ref.removePrefix("loanin:").toIntOrNull()?.let { profile.loans.getOrNull(it) }?.account?.takeIf { hasAccount(it) } else null)
            ?: first) to f.amount)
        // Погашение кредитки: со своего счёта на карту, долг уменьшается.
        if (CardLedger.isCard(f)) {
            val card = profile.accounts.firstOrNull { it.card?.id == f.ref.split(':').getOrNull(1) }?.name
            return listOfNotNull(main to -f.amount, card?.let { it to f.amount })
        }
        // Платёж, досрочка и погашение кредита идут со счёта списания кредита (задача №33); без счёта или с закрытым счётом — как раньше.
        fun loanAcc(prefix: String): String? = f.ref.removePrefix(prefix).toIntOrNull()?.let { profile.loans.getOrNull(it) }?.account?.takeIf { hasAccount(it) }
        val from = when {
            f.ref.startsWith("once:") -> profile.prepayOnce.firstOrNull { "once:${it.id}" == f.ref }?.let { o -> o.account ?: profile.loans.getOrNull(o.loan)?.account?.takeIf { hasAccount(it) } } ?: main
            f.ref.startsWith("loan:") -> loanAcc("loan:") ?: main
            f.ref.startsWith("prepay:") -> loanAcc("prepay:") ?: main
            f.ref.startsWith("loanclose:") -> loanAcc("loanclose:") ?: main
            f.ref.startsWith("loanbuy:") -> loanAcc("loanbuy:") ?: main
            f.ref.startsWith("rec:") -> recOf(f.ref)?.account?.takeIf { hasAccount(it) } ?: main
            f.ref.startsWith("bill:") -> profile.bills.firstOrNull { "bill:${it.id}" == f.ref }?.account?.takeIf { a -> profile.accounts.any { it.name == a } } ?: main
            else -> main
        }
        val to = if (f.kind != Flow.Kind.GOAL) null else if (f.ref == GoalKey.CUSHION) profile.cushionAccount?.takeIf { hasAccount(it) } else profile.goals.firstOrNull { it.name == f.title }?.account
        return listOfNotNull(from to -f.amount, to?.let { it to f.amount })
    }

    fun balances(today: Date): List<Account> {
        val main = profile.accounts.firstOrNull { it.kind == Account.Kind.OWN }?.name
        val delta = HashMap<String, Kop>()
        fun add(acc: String?, k: Kop) { if (acc != null) delta[acc] = (delta[acc] ?: 0L) + k }
        // Запись с будущей датой остаток не меняет: деньги уходят в день покупки (задача №19).
        profile.ops.filter { !it.inBalance && it.date <= today }.forEach { add(it.account, it.amount) }
        // С прошлого месяца: доход мог прийти в другой день, чем по плану, и попасть в соседний месяц.
        var ym = profile.balancesAt.ym.prev()
        // До следующего месяца включительно: «да, это он» мог перенести плановый доход на более раннюю дату (задача №26).
        while (ym <= today.ym.next() && ym <= months.last()) {
            if (ym >= profile.startMonth) {
                (incomes(ym) + fixed(ym) + cardCash(ym) + transfers(ym) + savingsOps(ym)).filter { it.date > profile.balancesAt && (it.date <= today || (ym <= today.ym && done(it))) }.forEach { f ->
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
        val spends = profile.ops.filter { it.refundOf.isEmpty() && (it.amount < 0 || it.category == OpCat.NONE) && it.account !in savingsNames && it.category != OpCat.RECON && it.category != OpCat.TRANSFER } +
            Purchases.refundsInParts(profile, today, savingsNames)
        // Лишние деньги при сверке сверх «Без категории»: доход, который идёт по дням до узкого месяца.
        val reconIncome = profile.ops.filter { it.category == OpCat.RECON_INCOME && it.amount > 0 && it.account !in savingsNames }
        // Записанный доход на счёт для жизни (задача №26): одна запись, разнос считается здесь, поэтому удаление возвращает всё.
        // Записи «Доход» старой сверки (до №13, пометка «Разница при сверке») не разносятся: у них прежнее поведение.
        val incomeOps = profile.ops.filter { it.category == OpCat.INCOME && it.amount > 0 && it.account !in savingsNames && it.note != Reconcile.NOTE }
        val adj = HashMap<YearMonth, Kop>()
        val accounts = balances(today)
        val target = if (plan.any { it.ym == view }) view else plan.first().ym
        var waiting = 0L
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
                // Экономия закрытой части без сверки после её конца не переносится: траты могли быть не записаны
                // (решение Виталия, 14.11.2026). Остаток ждёт сверки в своём месяце; перерасход переносится как обычно.
                if (diff < 0L && profile.planFrom != null && profile.reconciledOn.values.none { it > parts[i].end }) {
                    if (pm.ym == target) waiting -= diff
                    continue
                }
                carry(overspend(parts, i, diff, future, narrowEnd, profile.overspendThresholdBp, profile.choices[parts[i].start]))
            }
            if (pm.ym == target) {
                return Now(today, pm, parts, spent, accounts, (incomes(pm.ym) + fixed(pm.ym) + cardCash(pm.ym) + transfers(pm.ym)).sortedBy { it.date },
                    profile.ops.filter { it.date.ym == pm.ym }, moved, incoming, adj.filterKeys { it > pm.ym }, waiting)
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
        /** Начало ключа ручного переноса даты одной выплаты в [Profile.overrides]; значение — номер дня. В отличие от [DATE_KEY] не значит «исполнено». */
        const val MOVE_KEY = "move:"
        private val NAMES = listOf("январь", "февраль", "март", "апрель", "май", "июнь", "июль", "август", "сентябрь", "октябрь", "ноябрь", "декабрь")
        fun monthName(ym: YearMonth) = NAMES[ym.m - 1]
    }
}
