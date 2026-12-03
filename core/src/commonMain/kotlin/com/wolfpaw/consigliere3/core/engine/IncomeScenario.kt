package com.wolfpaw.consigliere3.core.engine

import com.wolfpaw.consigliere3.core.Date
import com.wolfpaw.consigliere3.core.Kop
import com.wolfpaw.consigliere3.core.YearMonth
import com.wolfpaw.consigliere3.core.model.Job
import com.wolfpaw.consigliere3.core.model.JobId
import com.wolfpaw.consigliere3.core.model.Profile

/**
 * Что человек проверяет сценарием дохода.
 *
 * Сценарий это временный расчёт: профиль не меняется, считается копия. Второй математики нет,
 * числа берутся из того же [Engine], что и на экране, поэтому разойтись они не могут.
 */
enum class IncomeScenarioKind(val label: String) {
    /** Работы больше нет с этой даты: доход прекращается, расчёт при увольнении (ст. 140 ТК) как есть. */
    JOB_LOSS("Потеря работы"),

    /** Оклад падает на [IncomeScenario.months] месяцев и возвращается прежним. */
    TEMP_DROP("Снижение на время"),

    /** Оклад растёт с этой даты и остаётся таким. */
    RAISE("Повышение"),

    /** Разовая покупка на эту дату: деньги уходят один раз, доход не меняется. */
    PURCHASE("Покупка"),

    /** Новая постоянная трата с этой даты: столько в месяц, каждый месяц. */
    SPEND("Новая трата"),

    /** Новый кредит с этой даты: деньги приходят на дату выдачи, платёж каждый месяц по графику. */
    CREDIT("Новый кредит"),
    ;

    /** Меняет ли вид доход работы: у покупки и траты работы нет. */
    val isIncome: Boolean get() = this == JOB_LOSS || this == TEMP_DROP || this == RAISE
}

/**
 * Сценарий дохода: работа, вид сценария, дата, срок и новый оклад.
 *
 * [months] читается только у снижения: ноль у повышения значит «остаётся навсегда», у потери работы
 * срок не задаётся вовсе. [salary] читается у снижения и повышения: это оклад в месяц, тот же,
 * что человек вводит в условиях работы, а не сумма на руки.
 */
data class IncomeScenario(
    val kind: IncomeScenarioKind,
    val jobId: JobId,
    /** Первый день, с которого действует сценарий. */
    val from: Date,
    /** Сколько месяцев длится снижение; у остальных видов ноль. */
    val months: Int = 0,
    /** Оклад в месяц для снижения и повышения. */
    val salary: Kop = Kop(0),
) {
    init {
        require(months in 0..Engine.MAX_MONTHS) { "срок сценария - от 0 до ${Engine.MAX_MONTHS} месяцев" }
        require(salary.v >= 0L) { "оклад не бывает отрицательным" }
    }
}

/** Один месяц сценария: что меняется в доходе, в сумме на жизнь и в деньгах на конец. */
data class ScenarioMonth(
    val ym: YearMonth,
    val incomeBefore: Kop,
    val incomeAfter: Kop,
    val lifeBefore: Kop,
    val lifeAfter: Kop,
    val endBefore: Kop,
    val endAfter: Kop,
) {
    val incomeChanged: Boolean get() = incomeBefore != incomeAfter
    val lifeChanged: Boolean get() = lifeBefore != lifeAfter
    val endChanged: Boolean get() = endBefore != endAfter
}

/**
 * Ответ сценария. [applicable] равно false, когда наложить сценарий некуда: тогда [note] говорит почему,
 * а [months] пуст. [runsOutBefore] и [runsOutAfter] это первый месяц, в котором на конец месяца денег
 * не остаётся; null значит, что денег хватает до конца плана.
 */
data class IncomeScenarioResult(
    val applicable: Boolean,
    val note: String,
    val months: List<ScenarioMonth>,
    val runsOutBefore: YearMonth?,
    val runsOutAfter: YearMonth?,
    /** Первый месяц сценария: с него меняются числа, его и называют словами. */
    val firstMonth: YearMonth? = null,
) {
    /** Первый месяц сценария из показанных: с него человек и читает числа. */
    val atStart: ScenarioMonth? get() = firstMonth?.let { m -> months.firstOrNull { it.ym == m } }

    /** Первый месяц, где меняются деньги на конец месяца. */
    val firstEndChange: ScenarioMonth? get() = months.firstOrNull { it.endChanged }

    /** Последний показанный месяц: по нему видно, чем сценарий кончился. */
    val lastShown: ScenarioMonth? get() = months.lastOrNull()

    /** Сценарий вообще ничего не меняет: числа на экране останутся прежними. */
    val changesNothing: Boolean get() = applicable && months.none { it.incomeChanged || it.lifeChanged || it.endChanged }
}

/** Пустой ответ с причиной: сценарий накладывать некуда. */
internal fun notApplicable(note: String) =
    IncomeScenarioResult(applicable = false, note = note, months = emptyList(), runsOutBefore = null, runsOutAfter = null)

/**
 * Профиль со сценарием. Исходный профиль не меняется: возвращается копия.
 *
 * Сценарий выражается только тем, что в профиле уже есть, и ничего нового не придумывает:
 * потеря работы это последний рабочий день ([Job.endedOn]), снижение и повышение это записи истории
 * условий ([Job.terms]). Поэтому отпускные, больничный, НДФЛ и аванс считаются обычными правилами.
 *
 * Возвращает null, когда наложить сценарий некуда: работы нет, она уже закончена, после даты сценария
 * уже записано другое изменение условий. Тогда человеку не предлагается выбор правила: сценарий
 * просто не строится, а [incomeScenario] объясняет причину словами.
 */
fun scenarioProfile(profile: Profile, scenario: IncomeScenario): Profile? {
    val job = profile.jobs.firstOrNull { it.id == scenario.jobId } ?: return null
    val changed = scenarioJob(job, scenario) ?: return null
    return profile.copy(jobs = profile.jobs.map { if (it.id == job.id) changed else it })
}

/** Работа после сценария: последний рабочий день или новая запись истории условий. */
private fun scenarioJob(job: Job, scenario: IncomeScenario): Job? {
    // У покупки и траты работы нет: это отдельные виды, и работа над ними не ставится.
    if (!scenario.kind.isIncome) return null
    return when (scenario.kind) {
        // Работа уже закончена: терять нечего, сценарий ничего не покажет.
        IncomeScenarioKind.JOB_LOSS -> {
            val started = job.startedAt
            when {
                job.endedOn != null -> null
                started != null && scenario.from <= started -> null
                else -> job.copy(endedOn = scenario.from.plusDays(-1))
            }
        }

        IncomeScenarioKind.TEMP_DROP, IncomeScenarioKind.RAISE -> {
            // Ветка покупки и траты сюда не доходит: выше стоит проверка вида.
            // После этой даты уже записано другое изменение: два правила на один день не сталкиваются.
            if (job.terms.any { it.from >= scenario.from }) {
                null
            } else {
                val base = job.terms.last()
                val dropped = base.copy(from = scenario.from, salary = scenario.salary)
                when {
                    scenario.kind == IncomeScenarioKind.RAISE -> job.copy(terms = job.terms + dropped)
                    scenario.months < 1 -> null
                    else -> {
                        val back = plusMonths(scenario.from.ym, scenario.months - 1).next().first
                        job.copy(terms = job.terms + dropped + base.copy(from = back))
                    }
                }
            }
        }

        // Недостижимо: выше стоит проверка вида. Компилятор требует ветку.
        IncomeScenarioKind.PURCHASE, IncomeScenarioKind.SPEND, IncomeScenarioKind.CREDIT -> null
    }
}

/**
 * Сценарий дохода целиком: копия профиля, два расчёта одного [Engine] и разница по месяцам.
 *
 * Показывается столько месяцев, сколько нужно, чтобы увидеть сценарий и его хвост: оклад считается
 * по отработанным дням, поэтому вторая часть зарплаты приходит уже в следующем месяце, и один месяц
 * после сценария показывается всегда. У потерянной работы окна нет, поэтому показываются первые
 * шесть месяцев: дальше видно только одно и то же.
 */
fun incomeScenario(profile: Profile, scenario: IncomeScenario, asOf: Date): IncomeScenarioResult {
    val probe = scenarioProfile(profile, scenario) ?: return notApplicable(whyNot(profile, scenario))
    val before = Engine(profile, asOf = asOf)
    val after = Engine(probe, asOf = asOf)
    val start = if (scenario.from.ym < profile.startMonth) profile.startMonth else scenario.from.ym
    // Показывается весь горизонт плана, а не шесть месяцев (решение владельца 01.12, `B-212`):
    // человек смотрит, что его ждёт через годы, а не только в первые месяцы после сценария.
    // Месяц до сценария тоже входит: по нему видно, с чего начали, и в него попадает расчёт
    // при увольнении, который приходит раньше обычного дня зарплаты.
    val window = buildList {
        if (start > profile.startMonth) add(start.prev())
        val last = before.months.lastOrNull() ?: return@buildList
        var ym = start
        while (ym <= last) {
            add(ym)
            ym = ym.next()
        }
    }
    if (window.isEmpty()) return notApplicable("Дата за горизонтом плана: сравнивать нечего")
    val rows = window.mapNotNull { ym ->
        val b = before.monthOn(Date(ym.y, ym.m, 1)) ?: return@mapNotNull null
        val a = after.monthOn(Date(ym.y, ym.m, 1)) ?: return@mapNotNull null
        ScenarioMonth(
            ym = ym,
            incomeBefore = b.incomeSum,
            incomeAfter = a.incomeSum,
            lifeBefore = b.level,
            lifeAfter = a.level,
            endBefore = b.moneyEnd,
            endAfter = a.moneyEnd,
        )
    }
    return IncomeScenarioResult(
        applicable = true,
        note = "",
        months = rows,
        runsOutBefore = before.plan.firstOrNull { it.moneyEnd.v < 0L }?.ym,
        runsOutAfter = after.plan.firstOrNull { it.moneyEnd.v < 0L }?.ym,
        firstMonth = start,
    )
}

/** Почему сценарий не наложился: словами для человека, без номеров строк и без внутренних имён. */
private fun whyNot(profile: Profile, scenario: IncomeScenario): String {
    val job = profile.jobs.firstOrNull { it.id == scenario.jobId }
        ?: return "Работы в профиле нет: сценарий накладывать не на что"
    return when {
        scenario.kind == IncomeScenarioKind.JOB_LOSS && job.endedOn != null ->
            "Работа уже закончена: терять нечего"
        scenario.kind == IncomeScenarioKind.JOB_LOSS ->
            "Сценарий начинается не позже первого дня работы: сокращать нечего"
        scenario.kind == IncomeScenarioKind.TEMP_DROP && scenario.months < 1 ->
            "Снижению нужен срок хотя бы в один месяц"
        else -> "После этой даты уже записано изменение условий: выберите дату раньше"
    }
}

/** Сдвиг месяца на [n] месяцев вперёд или назад. */
private fun plusMonths(ym: YearMonth, n: Int): YearMonth {
    val total = ym.y * 12 + (ym.m - 1) + n
    return YearMonth(total / 12, total % 12 + 1)
}

/** Сколько месяцев показывает потеря работы и повышение. */
