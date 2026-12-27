package com.wolfpaw.consigliere.core.finance

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.model.GoalGrowth
import com.wolfpaw.consigliere.core.model.Profile
import com.wolfpaw.consigliere.core.model.RemainderPolicy

/*
 * Сравнение досрочки в чистом Finance 1.0: сколько процентов она экономит и какой порядок долгов дешевле.
 *
 * Числа берутся только из FinanceSnapshot: один и тот же FinanceEngine считает действующий профиль,
 * профиль без регулярной досрочки и четыре порядка долгов на одной сумме. Второго расчёта процентов
 * здесь нет: итог по кредитам это сумма процентов их строк графика и месяц закрытия последнего кредита.
 *
 * Горизонт сравнения двадцать лет от даты расчёта: столько же, сколько минимальный горизонт
 * старого плана. Кредит, который не закрывается за эти двадцать лет, честно получает closeAt = null:
 * прочерк вместо даты соседа. Прошедшие до asOf проценты в сравнение не входят, потому что снимок
 * считается от даты расчёта вперёд.
 */

/** Сколько процентов уйдёт и когда закроется последний кредит одного варианта досрочки. */
data class FinancePrepayOutcome(val interest: Kop, val closeAt: YearMonth?)

/**
 * Порядок долгов для сравнения. Ключи те же, что пишет [Profile.strategy]:
 * `rate` (сначала дорогие), `small` (сначала маленькие), `free` (быстрее освободить платёж),
 * `custom` (свой порядок из [Profile.prepayOrder]).
 */
enum class FinancePrepayOrder(val key: String) {
    RATE("rate"),
    SMALL("small"),
    FREE("free"),
    CUSTOM("custom"),
}

/** Строка сравнения: порядок долгов и его итог на одной и той же сумме досрочки. */
data class FinancePrepayCase(val strategy: FinancePrepayOrder, val outcome: FinancePrepayOutcome)

/**
 * Сравнение досрочки: [now] это действующий график, [without] тот же профиль без регулярной досрочки
 * (разовые погашения и снежный ком остаются, как в старом правиле), [cases] четыре порядка на одной
 * сумме. Все числа считает чистый FinanceEngine на горизонте [FINANCE_PREPAY_COMPARE_MONTHS].
 */
data class FinancePrepayCompare(
    val now: FinancePrepayOutcome,
    val without: FinancePrepayOutcome,
    val cases: List<FinancePrepayCase>,
) {
    /** Сколько процентов экономит досрочка: без неё минус сейчас. Может быть нулём и отрицательной. */
    val saving: Kop get() = Kop(without.interest.v - now.interest.v)

    /** На сколько месяцев досрочка приближает закрытие всех кредитов; null - одной из дат нет. */
    val monthsEarlier: Int?
        get() = if (now.closeAt != null && without.closeAt != null) {
            monthsBetween(now.closeAt, without.closeAt)
        } else {
            null
        }

    /** Строка порядка [strategy]: порядки всегда все четыре. */
    fun caseOf(strategy: FinancePrepayOrder): FinancePrepayCase? =
        cases.firstOrNull { it.strategy == strategy }
}

/** Горизонт сравнения: двадцать лет от даты расчёта, как минимальный горизонт плана. */
const val FINANCE_PREPAY_COMPARE_MONTHS = 240

/**
 * Итог по кредитам снимка: проценты всех строк графика и месяц закрытия последнего кредита.
 *
 * [FinanceSnapshot.loans] даёт [FinanceLoanSummary.totals] по строкам показанного горизонта и
 * [FinanceLoanSummary.closedOn]. Если кредитов нет или хотя бы один не закрылся в горизонте,
 * дата закрытия неизвестна и равна null: подставлять дату соседа нельзя.
 */
fun financePrepayOutcome(snapshot: FinanceSnapshot): FinancePrepayOutcome {
    val loans = snapshot.loans
    val ends = loans.map { it.closedOn }
    val closeAt = if (ends.isEmpty() || ends.any { it == null }) null else ends.filterNotNull().maxOrNull()
    return FinancePrepayOutcome(Kop(loans.sumOf { it.totals.interest.v }), closeAt)
}

/**
 * Сравнение досрочки по профилю на дату [asOf]. null значит «сравнение не посчитано»:
 * кредитов нет, снимок действующего профиля заблокирован (причина в его gaps), либо один из
 * вариантов вне среза. Ноль вместо неизвестного не возвращается.
 */
fun financePrepayCompare(profile: Profile, asOf: Date): FinancePrepayCompare? {
    if (profile.loans.isEmpty()) return null
    fun outcome(p: Profile): FinancePrepayOutcome? {
        val snapshot = FinanceBook.calculate(p, asOf).full
        if (snapshot.window.months != FINANCE_PREPAY_COMPARE_MONTHS) return null
        return if (snapshot.blocked) null else financePrepayOutcome(snapshot)
    }
    val now = outcome(profile) ?: return null
    val without = outcome(profile.withoutRegularPrepay()) ?: return null
    val cases = ArrayList<FinancePrepayCase>(FinancePrepayOrder.entries.size)
    for (order in FinancePrepayOrder.entries) {
        val result = if (order.key == profile.strategy) now else outcome(profile.copy(strategy = order.key)) ?: return null
        cases += FinancePrepayCase(order, result)
    }
    return FinancePrepayCompare(now = now, without = without, cases = cases)
}

/**
 * Тот же профиль без регулярной досрочки: суммы в месяц нет, остаток месяца в досрочку не идёт,
 * очереди целей не распределяют деньги. Остаются разовые погашения и снежный ком: освободившийся
 * платёж закрытого кредита человек продолжает отдавать в долг, как в действующем графике.
 * Поля целей очищаются вместе: очередь без суммы на цели дала бы blocking gap, а не «без досрочки».
 */
internal fun Profile.withoutRegularPrepay(): Profile = copy(
    prepay = Kop(0),
    prepayFrom = null,
    remainderPolicy = RemainderPolicy.NONE,
    goalsBudget = null,
    goalOrder = emptyList(),
    loanQueues = emptyList(),
    goalsFrom = null,
    growth = GoalGrowth.NONE,
    goalCuts = emptyList(),
)

private fun monthsBetween(a: YearMonth, b: YearMonth): Int = (b.y - a.y) * 12 + (b.m - a.m)
