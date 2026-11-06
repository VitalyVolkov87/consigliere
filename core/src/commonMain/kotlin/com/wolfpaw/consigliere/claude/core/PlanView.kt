package com.wolfpaw.consigliere.claude.core

/** Уровень строки плана: год раскрывается в месяцы, месяц — в периоды. */
enum class RowLevel { YEAR, MONTH, PERIOD }

/**
 * Строка таблицы плана: сумма периодов за год, месяц или один период.
 * Деньги — по счетам бюджета; [minimum] — меньше всего денег внутри строки и в какой день.
 */
data class PlanRow(
    val level: RowLevel,
    val key: String,
    val from: Date,
    val to: Date,
    val start: Money,
    val income: Money,
    val loanPayments: Money,
    val bills: Money,
    val prepay: Money,
    val planned: Money,
    val savings: Money,
    val living: Money,
    val end: Money,
    val minimum: Money,
    val minimumDate: Date,
    val debtEnd: Money,
    val isCurrent: Boolean,
    val hasBinding: Boolean,
    /** Уровень жизни в месяц в начале и в конце строки. */
    val levelFrom: Money?,
    val levelTo: Money?,
    /** Кредиты, закрывшиеся внутри строки: название и дата. */
    val closings: List<Pair<String, Date>>,
    /** Досрочка по кредитам внутри строки: название и сумма. */
    val prepayTo: List<Pair<String, Money>>,
    val livingManual: Boolean,
    /** Вся строка в прошлом — из учёта. */
    val isPast: Boolean = false,
) {
    val payments: Money get() = loanPayments + bills
    /** Резерв: «+» — откладываем из толстого месяца, «−» — берём в тонкий. */
    val reserve: Money get() = end - start
}

/** Веха плана: закрытие кредита или новая ступенька суммы на жизнь. */
data class Milestone(val date: Date, val loanName: String? = null, val level: Money? = null)

/** Представления плана на разные горизонты: годы, месяцы, периоды. Все суммы — из одного [Plan]. */
class PlanView(private val plan: Plan, private val profile: Profile, history: List<PlanPeriod> = emptyList()) {
    /** Прошедшие периоды из учёта и план с текущего периода — одна лента. */
    private val all = history + plan.periods

    private val names = profile.loans.associate { it.id to it.name }

    private fun row(level: RowLevel, key: String, rows: List<PlanPeriod>): PlanRow {
        val first = rows.first()
        val last = rows.last()
        val min = rows.minWith(compareBy<PlanPeriod> { it.minimum }.thenBy { it.minimumDate })
        fun sum(f: (PlanPeriod) -> Money) = Money(rows.sumOf { f(it).minor })
        return PlanRow(
            level = level, key = key, from = first.period.start, to = last.period.end,
            start = first.start, income = sum { it.income }, loanPayments = sum { it.loanPayments }, bills = sum { it.bills },
            prepay = sum { it.prepay }, planned = sum { it.planned }, savings = sum { it.savings }, living = sum { it.living }, end = last.end,
            minimum = min.minimum, minimumDate = min.minimumDate, debtEnd = last.debtEnd,
            isCurrent = rows.any { it.isCurrent }, hasBinding = rows.any { it.isBindingPoint },
            levelFrom = plan.levelAt(first.period), levelTo = plan.levelAt(last.period),
            closings = plan.loanClosings.filter { (_, d) -> d >= first.period.start && d <= last.period.end }
                .map { (id, d) -> (names[id] ?: id) to d }.sortedBy { it.second },
            prepayTo = rows.flatMap { it.events }.filter { it.kind == EventKind.PREPAY }.groupBy { it.loanId }
                .map { (id, evs) -> (names[id] ?: id ?: "") to Money(evs.sumOf { it.amount.minor }) }.sortedByDescending { it.second },
            livingManual = rows.any { it.livingManual },
            isPast = rows.all { it.isPast },
        )
    }

    fun years(): List<PlanRow> = all.groupBy { it.period.start.year }.map { (y, rows) -> row(RowLevel.YEAR, "$y", rows) }

    fun months(year: Int? = null): List<PlanRow> = all
        .filter { year == null || it.period.start.year == year }
        .groupBy { it.period.month }
        .map { (m, rows) -> row(RowLevel.MONTH, m.toString(), rows) }

    fun periods(month: YearMonth): List<PlanRow> = all
        .filter { it.period.month == month }
        .map { row(RowLevel.PERIOD, it.period.start.toString(), listOf(it)) }

    /** Закрытия кредитов и новые ступеньки суммы на жизнь — по порядку. */
    fun milestones(): List<Milestone> {
        val closings = plan.loanClosings.map { (id, d) -> Milestone(d, loanName = names[id] ?: id) }
        val levels = plan.segments.drop(1).map { Milestone(it.from.start, level = it.monthlyLiving) }
        return (closings + levels).sortedWith(compareBy<Milestone> { it.date }.thenBy { it.level != null })
    }

    /**
     * Накопления на конец каждого периода: сегодняшние деньги на счетах вне бюджета плюс переводы в накопления по плану.
     * Переводы без счёта назначения тоже считаются накоплениями.
     */
    fun capital(balancesToday: Map<String, Money>): List<Pair<Date, Money>> {
        var total = profile.accounts.filter { !it.inBudget }.sumOf { balancesToday[it.id]?.minor ?: 0L }
        return plan.periods.map { p ->
            total += p.savings.minor
            p.period.end to Money(total)
        }
    }
}
