package com.wolfpaw.consigliere.core.finance

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth

/**
 * Единый календарь 0.9 по ТЗ 2.0, §6.
 *
 * Здесь только даты, копейки и условия. Модуль не вызывает старый Engine и не зависит от Compose:
 * старый план отдаёт уже посчитанные строки, а [FinanceCalendarProjection] переводит их в знаковые
 * движения без пересчёта. Условия (оклад, ставка, день выплаты) хранятся историей: запись
 * действует с даты [FinanceCalendarRule.from] до следующей, прошлое не переписывается.
 */

/** Условие, действующее с даты [from]. Например оклад, ставка или день выплаты. */
data class FinanceCalendarRule<T>(val from: Date, val value: T)

object FinanceCalendarRules {
    /** Значение последнего условия не позже [date]. Раньше первого условия значения нет: ошибка, не догадка. */
    fun <T> on(rules: List<FinanceCalendarRule<T>>, date: Date): T =
        rules.filter { it.from <= date }.maxByOrNull { it.from }?.value
            ?: error("нет условия на $date")
}

enum class FinanceCalendarFlow { INCOME, PAYMENT, TRANSFER, BORROWING, CORRECTION, EMPTY }

/** Знак показывает движение платёжных денег, но не его источник. */
internal fun financeFlowOf(ref: String, amount: Kop): FinanceCalendarFlow = when {
    amount.v == 0L -> FinanceCalendarFlow.EMPTY
    ref.startsWith("owntransfer:") -> FinanceCalendarFlow.TRANSFER
    ref.startsWith("cardcash:") && amount.v > 0L -> FinanceCalendarFlow.BORROWING
    ref.startsWith("financecheck:") -> FinanceCalendarFlow.CORRECTION
    amount.v > 0L -> FinanceCalendarFlow.INCOME
    else -> FinanceCalendarFlow.PAYMENT
}

/**
 * Строка единого календаря. [date] - день денег на счёте, [ym] - расчётный месяц (за какой месяц
 * заработок или начисление). [ref] - постоянный ключ без даты. Перенос меняет только [date]:
 * [ym] и [ref] остаются прежними, поэтому строка не теряется и не удваивается.
 */
data class FinanceCalendarEntry(
    val date: Date,
    val amount: Kop,
    val ref: String,
    val ym: YearMonth,
    val title: String = "",
) {
    val flow: FinanceCalendarFlow get() = financeFlowOf(ref, amount)
    val isIncome: Boolean get() = flow == FinanceCalendarFlow.INCOME
    val isPayment: Boolean get() = flow == FinanceCalendarFlow.PAYMENT
    fun move(): FinanceMove = FinanceMove(date, amount, ref)
}

/** Календарь как набор строк. [moves] отдаёт знаковые движения для FinanceLedger и FinanceBalance. */
data class FinanceCalendar(val entries: List<FinanceCalendarEntry>) {
    fun moves(): List<FinanceMove> = entries.map { it.move() }

    fun on(date: Date): List<FinanceCalendarEntry> = entries.filter { it.date == date }

    fun ofMonth(month: YearMonth): List<FinanceCalendarEntry> = entries.filter { it.date.ym == month }

    /** Строки расчётного месяца: дата получения может лежать в другом месяце. */
    fun ofEarningMonth(ym: YearMonth): List<FinanceCalendarEntry> = entries.filter { it.ym == ym }

    /** Сумма строк за [from, to): день начала входит, день конца нет. */
    fun total(from: Date, to: Date): Kop =
        Kop(entries.sumOf { if (it.date >= from && it.date < to) it.amount.v else 0L })

    /**
     * Перенос одной выплаты на другую дату. Ключ должен встречаться ровно один раз: перенос
     * не создаёт вторую строку и не меняет границы периодов (они считаются отдельно, [FinanceCalendarPeriods]).
     */
    fun moved(ref: String, date: Date): FinanceCalendar {
        require(entries.count { it.ref == ref } == 1) { "для переноса нужна ровно одна строка с ключом $ref" }
        return copy(entries = entries.map { if (it.ref == ref) it.copy(date = date) else it })
    }

    /** Ключи, которые повторяются у разных денежных строк. В готовом календаре их быть не должно. */
    fun duplicateRefs(): List<String> =
        entries.groupingBy { it.ref }.eachCount().filterValues { it > 1 }.keys.sorted()
}

/** Период месяца. Границы задаются настроенными днями выплат, а не фактической датой дохода. */
data class FinanceCalendarPeriod(val start: Date, val end: Date) {
    val days: Int get() = (end.epochDay - start.epochDay + 1).toInt()
    fun contains(date: Date): Boolean = date >= start && date <= end
}

object FinanceCalendarPeriods {
    /**
     * Периоды месяца по двум дням (по умолчанию 10 и 25: 1-9, 10-24, 25-последнее число).
     * Совпадающие границы объединяются, пустых периодов нет. Доход 30.12 не создаёт четвёртый период:
     * список границ зависит только от настройки, а не от того, когда деньги пришли.
     */
    fun of(ym: YearMonth, days: List<Int> = listOf(10, 25)): List<FinanceCalendarPeriod> {
        val cuts = days.filter { it in 2..ym.days }.distinct().sorted()
        val starts = listOf(1) + cuts
        return starts.mapIndexed { i, start ->
            val end = (starts.getOrNull(i + 1) ?: (ym.days + 1)) - 1
            FinanceCalendarPeriod(ym.day(start), ym.day(end))
        }
    }
}

/**
 * Строка уже посчитанного старого плана. [amount] положителен и у дохода, и у обязательства:
 * знак ставит проекция, а не исходная строка.
 */
data class FinanceCalendarPlanLine(val date: Date, val amount: Kop, val ref: String, val title: String = "")

/** Доходы и обязательства одного месяца старого Engine.plan. */
data class FinanceCalendarPlanMonth(
    val ym: YearMonth,
    val income: List<FinanceCalendarPlanLine>,
    val obligations: List<FinanceCalendarPlanLine>,
)

/**
 * Мост старого плана в единый календарь. Ничего не пересчитывает и не двигает: даты, суммы,
 * ключи и расчётный месяц переносятся как есть. Подключение в Engine:
 * `FinanceCalendarPlanMonth(m.ym, m.income.map { FinanceCalendarPlanLine(it.date, it.amount, it.ref, it.title) },
 * m.obligations.map { FinanceCalendarPlanLine(it.date, it.amount, it.ref, it.title) })`.
 */
object FinanceCalendarProjection {
    fun entries(month: FinanceCalendarPlanMonth): List<FinanceCalendarEntry> =
        month.income.map { FinanceCalendarEntry(it.date, it.amount, it.ref, month.ym, it.title) } +
            month.obligations.map { FinanceCalendarEntry(it.date, -it.amount, it.ref, month.ym, it.title) }

    fun entries(months: List<FinanceCalendarPlanMonth>): List<FinanceCalendarEntry> = months.flatMap { entries(it) }

    fun moves(months: List<FinanceCalendarPlanMonth>): List<FinanceMove> = entries(months).map { it.move() }
}
