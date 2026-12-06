package com.wolfpaw.consigliere.core.debt

import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.model.Loan

/**
 * Итог по кредитам одного варианта досрочки: сколько уйдёт процентами и когда долг кончится.
 *
 * [closeAt] это месяц, в котором закрылся последний кредит, а не последний месяц с долгом: человеку нужна
 * дата свободы. null значит «не знаем»: один из кредитов не закрывается в горизонте расчёта, и тогда
 * честнее прочерк, чем дата соседа.
 */
data class DebtOutcome(val interest: Kop, val closeAt: YearMonth?)

/** Строка сравнения: порядок долгов и его итог на одной и той же сумме досрочки. */
data class PrepayCase(val strategy: PrepayStrategy, val outcome: DebtOutcome)

/**
 * Сравнение досрочки (B-50): что даёт заданная досрочка и какой порядок долгов дешевле.
 *
 * [now] это действующий график, [without] тот же профиль без регулярной досрочки (разовые погашения
 * остаются), [cases] четыре порядка на одной сумме. Все числа считает [loanSchedule], второго расчёта нет.
 */
data class PrepayCompare(
    val now: DebtOutcome,
    val without: DebtOutcome,
    val cases: List<PrepayCase>,
) {
    /** Сколько процентов экономит досрочка: без неё минус сейчас. Может быть нулём и отрицательной. */
    val saving: Kop get() = Kop(without.interest.v - now.interest.v)

    /** На сколько месяцев досрочка приближает закрытие всех кредитов; null - одной из дат нет. */
    val monthsEarlier: Int? get() = if (now.closeAt != null && without.closeAt != null) {
        monthsBetween(now.closeAt, without.closeAt)
    } else {
        null
    }

    /** Строка порядка [strategy]: порядки всегда все четыре. */
    fun caseOf(strategy: PrepayStrategy): PrepayCase? = cases.firstOrNull { it.strategy == strategy }
}

/**
 * Итог по графику [schedule]: проценты всех месяцев и месяц закрытия последнего кредита.
 * Месяцы после закрытия дают нули, поэтому горизонт шире долга чисел не меняет.
 */
fun debtOutcome(loans: List<Loan>, schedule: List<LoanMonth>): DebtOutcome {
    val ends = loans.map { loanEndMonth(schedule, it) }
    val closeAt = if (ends.isEmpty() || ends.any { it == null }) null else ends.filterNotNull().maxOrNull()
    return DebtOutcome(Kop(schedule.sumOf { it.interest.v }), closeAt)
}

/**
 * Сравнение досрочки по кредитам [loans] на горизонте [months].
 *
 * [base] это действующий график плана: строка своего порядка берётся из него, а не считается заново,
 * иначе округление дало бы на копейку другое число, чем в дороге и в истории платежей.
 * Остальные варианты считает тот же [loanSchedule] на той же сумме: меняется только порядок или
 * пропадает регулярная досрочка.
 */
fun comparePrepay(
    loans: List<Loan>,
    months: List<YearMonth>,
    plan: PrepayPlan,
    base: List<LoanMonth> = loanSchedule(loans, months, plan),
): PrepayCompare = PrepayCompare(
    now = debtOutcome(loans, base),
    without = debtOutcome(loans, loanSchedule(loans, months, plan.withoutRegular())),
    cases = PrepayStrategy.entries.map { strategy ->
        val outcome = if (strategy == plan.strategy) {
            debtOutcome(loans, base)
        } else {
            debtOutcome(loans, loanSchedule(loans, months, plan.copy(strategy = strategy)))
        }
        PrepayCase(strategy, outcome)
    },
)

/**
 * Тот же план без регулярной досрочки: суммы в месяц нет, с какого месяца она шла и потолки не нужны,
 * пропуски тоже. Разовые погашения по датам остаются: это не досрочка «каждый месяц», а решение по дню,
 * и человек его не отменял.
 */
fun PrepayPlan.withoutRegular(): PrepayPlan = copy(
    monthly = Kop(0),
    from = null,
    skip = emptySet(),
    cap = emptyMap(),
    // Очередь из стратегии это та же регулярная досрочка, только по месяцам. Без неё значит без неё.
    remainder = emptyMap(),
)
