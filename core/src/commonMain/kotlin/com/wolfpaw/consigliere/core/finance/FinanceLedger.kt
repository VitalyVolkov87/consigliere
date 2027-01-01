package com.wolfpaw.consigliere.core.finance

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop

/**
 * Ядро 0.9 по ТЗ 2.0 (Consigliere-Math-v2, редакция 21.12.2026).
 *
 * Пакет независим от Engine и Compose: только суммы в копейках, даты и правила ТЗ.
 * Здесь пять узлов: сверка ленты, месячный предел с выравниванием, доли открытых частей,
 * нужда счёта и карта. Общие генераторы зарплаты, договоров и целей остаются старым ядром
 * до следующей волны: 0.9 переводит на эти правила то, что уже описано ТЗ числами.
 */

/** Движение денег со знаком: плюс приход, минус расход. [ref] связывает движение с источником. */
data class FinanceMove(val date: Date, val amount: Kop, val ref: String)

/** Остаток одного счёта в срезе: свои деньги и, для карты, долг. */
data class FinanceLine(val account: String, val own: Kop, val debt: Kop = Kop(0))

/** Срез на начало дня. [order] различает несколько срезов одной даты. */
data class FinanceCheckpoint(val date: Date, val order: Long = 0, val lines: List<FinanceLine>)

/**
 * Разница между соседними срезами.
 *
 * [previous] - дата предыдущего среза, [date] - дата этого среза. В [moves] входят движения
 * с [previous] включительно по [date] исключительно (ТЗ 4.2). [diff] это [closing] минус
 * [opening] и [moves]: минус становится расходом без категории, плюс разовым приходом.
 */
data class FinanceCheckRow(
    val date: Date,
    val previous: Date,
    val opening: Kop,
    val moves: Kop,
    val closing: Kop,
    val diff: Kop,
    val afterPayments: Boolean = false,
)

/** Свои деньги и долг всех счетов на начало дня [day]. */
data class FinanceMoneyAtDay(val own: Kop, val debt: Kop)

/** Движения одного счёта в порядке дат из FinanceOperations.normalize.
 * Сумма до начала дня исключает все движения этого дня, в том числе при совпадении дат. */
internal class FinanceMoveIndex(private val moves: List<FinanceMove>) {
    private val sums = LongArray(moves.size + 1)
    init {
        for (i in moves.indices) sums[i + 1] = sums[i] + moves[i].amount.v
    }

    private fun before(day: Date): Long {
        var low = 0
        var high = moves.size
        while (low < high) {
            val mid = (low + high) ushr 1
            if (moves[mid].date < day) low = mid + 1 else high = mid
        }
        return sums[low]
    }

    fun movesIn(from: Date, to: Date): Long = if (from >= to) 0L else before(to) - before(from)
}

object FinanceLedger {
    /**
     * Сверка ленты по срезам. Отсутствующий в срезе счёт не обнуляется: остаётся прошлое значение.
     * Суммы не зависят от порядка строк: срезы упорядочены по дате и номеру, движения - по дате и ссылке.
     */
    fun reconcile(moves: List<FinanceMove>, checkpoints: List<FinanceCheckpoint>): List<FinanceCheckRow> {
        val orderedChecks = checkpoints.sortedWith(compareBy({ it.date }, { it.order }))
        val own = HashMap<String, Long>()
        val debt = HashMap<String, Long>()
        val rows = ArrayList<FinanceCheckRow>()
        var previous: Date? = null
        var opening = 0L
        for (cp in orderedChecks) {
            for (line in cp.lines) {
                own[line.account] = line.own.v
                debt[line.account] = line.debt.v
            }
            val closing = own.values.sum()
            val before = previous
            if (before != null) {
                val moved = movesIn(moves, before, cp.date)
                rows += FinanceCheckRow(
                    date = cp.date,
                    previous = before,
                    opening = Kop(opening),
                    moves = Kop(moved),
                    closing = Kop(closing),
                    diff = Kop(closing - opening - moved),
                )
            }
            previous = cp.date
            opening = closing
        }
        return rows
    }

    /** Сумма движений за [from, to): день начала входит, день конца нет. */
    fun movesIn(moves: List<FinanceMove>, from: Date, to: Date): Long =
        moves.sumOf { if (it.date >= from && it.date < to) it.amount.v else 0L }

    /** Сумма движений за календарный месяц. */
    fun monthTotal(moves: List<FinanceMove>, month: com.wolfpaw.consigliere.core.YearMonth): Long =
        moves.sumOf { if (it.date.y == month.y && it.date.m == month.m) it.amount.v else 0L }

    /** Расход без категории по сверкам: сумма отрицательных разниц. */
    fun spentByChecks(rows: List<FinanceCheckRow>): Kop = Kop(rows.sumOf { if (it.diff.v < 0L) -it.diff.v else 0L })

    /** Разовый приход по сверкам: сумма положительных разниц. */
    fun incomeByChecks(rows: List<FinanceCheckRow>): Kop = Kop(rows.sumOf { if (it.diff.v > 0L) it.diff.v else 0L })

    /**
     * Свои деньги и долг на начало [day]: последний срез не позже этого дня плюс движения
     * с его даты по день перед [day]. До первого среза денег нет: null, а не выдуманный ноль.
     */
    fun moneyAtStartOf(moves: List<FinanceMove>, checkpoints: List<FinanceCheckpoint>, day: Date): FinanceMoneyAtDay? {
        val orderedChecks = checkpoints.sortedWith(compareBy({ it.date }, { it.order }))
        val own = HashMap<String, Long>()
        val debt = HashMap<String, Long>()
        var lastDate: Date? = null
        for (cp in orderedChecks) {
            if (cp.date > day) break
            for (line in cp.lines) {
                own[line.account] = line.own.v
                debt[line.account] = line.debt.v
            }
            lastDate = cp.date
        }
        val from = lastDate ?: return null
        return FinanceMoneyAtDay(
            own = Kop(own.values.sum() + movesIn(moves, from, day)),
            debt = Kop(debt.values.sum()),
        )
    }

    /**
     * Первый срез задаёт старт фактических остатков; фиктивной зарплаты или расхода на всю
     * сумму он не создаёт (ТЗ 5). Если известен один поздний срез, строк сверки ещё нет.
     */
    fun hasReliableStart(rows: List<FinanceCheckRow>): Boolean = rows.isNotEmpty()
}
