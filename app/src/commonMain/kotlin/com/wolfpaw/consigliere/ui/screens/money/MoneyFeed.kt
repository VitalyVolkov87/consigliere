package com.wolfpaw.consigliere.ui.screens.money

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.model.Op
import com.wolfpaw.consigliere.core.model.OpKind
import com.wolfpaw.consigliere.core.rubEquivalent

/**
 * Строка ленты месяца. Лента на главном ленивая (B-17): список собирает только видимые строки,
 * поэтому строки месяца идут не вложенными блоками, а одним плоским списком.
 *
 * Порядок дней, порядок строк внутри дня и свёрнутая строка прошедших дней остаются прежними:
 * решение владельца 28.11 (`B-04`) и вид экрана не меняются.
 */
sealed interface FeedLine {

    /**
     * Прошедшие дни текущего месяца одной строкой: диапазон, число записей и сумма трат в рублях.
     * Дни с [first] по [last] в ленте не показываются, пока строку не раскрыли.
     */
    data class PastCollapsed(val first: Date, val last: Date, val ops: Int, val spent: Kop) : FeedLine

    /** Строка «Свернуть прошедшие дни»: возвращает свёрнутый вид, не прокручивая ленту вверх. */
    data object PastExpanded : FeedLine

    /** Название дня месяца. [today] выделяет сегодняшний день цветом. */
    data class DayHead(val date: Date, val today: Boolean) : FeedLine

    /** Плановая строка дня: доход или обязательство. */
    data class Planned(val flow: Flow) : FeedLine

    /** Запись человека одной строкой. Снятие наличных распадается на две, см. [RecordedCash]. */
    data class Recorded(val op: Op) : FeedLine

    /** Трата «Без категории», найденная сверкой в этот день: недостача [amount] на дату [date]. */
    data class Reconciled(val date: Date, val amount: Kop) : FeedLine

    /** Строка снятия наличных: полученные деньги и комиссия банка отдельными числами. */
    data class RecordedCash(val op: Op, val line: CashLine, val first: Boolean) : FeedLine

    /**
     * Граница только в текущем месяце. Выше отмеченные, ниже ожидаемые операции.
     */
    data object PlanBoundary : FeedLine

    /**
     * Месяц или период без единой строки: словами, а не заголовком сегодняшнего дня с чертой.
     * Заголовок дня без записей ничего не объясняет, поэтому пустой месяц говорит сам (B-79).
     */
    data class Nothing(val words: String) : FeedLine
}

/**
 * Строки ленты месяца в том порядке, в котором их видит человек: свёрнутые прошедшие дни,
 * дальше каждый день месяца по возрастанию, внутри дня сначала план, потом записи.
 *
 * Лента всегда идёт за весь месяц и не сужается выбранным периодом (слова владельца 16.12).
 * Список строится одним проходом по записям месяца: в месяце с тысячами записей дорога не сборка
 * строк, а их показ, и показ ограничен видимой частью экрана.
 */
fun moneyFeed(now: MoneyView, pastOpen: Boolean, posted: Set<String> = emptySet(),
    profile: com.wolfpaw.consigliere.core.model.Profile? = null,
): List<FeedLine> {
    val pending = now.pending.filter { it.date.ym == now.ym }
    val from = now.ym.first
    val to = now.ym.last
    // Месяц без записей и без плана говорит словами: заголовок сегодняшнего дня с чертой
    // и пустотой под ним ничего не объясняет (B-79).
    if (pending.isEmpty() && now.ops.none { it.date in from..to } && now.flows.none { it.date in from..to } &&
        now.reconcileMoves.none { it.date in from..to }
    ) {
        return listOf(FeedLine.Nothing(nothingWords(now)))
    }
    // Сегодняшний заголовок без единой строки не выводим: пустой день только отвлекает.
    // Цель линии факт/план знает [now.today], поэтому сам день в список не добавляется.
    val days = (
        now.ops.filter { it.date in from..to }.map { it.date } +
            now.flows.filter { it.date in from..to }.map { it.date } + pending.map { it.date } +
            now.reconcileMoves.filter { it.date in from..to }.map { it.date }
        ).distinct().sorted()
    // В прошедшем месяце сворачивать нечего: там вся история. В текущем сворачиваем до тех пор,
    // пока человек сам не раскрыл прошедшие дни.
    val collapsed = !now.isPast && !pastOpen
    // Свёртка прячет записи человека, а не план: день с плановой строкой и без записи остаётся
    // в ленте. Иначе месяц, где записи ещё не начаты, показывает один заголовок сегодняшнего дня
    // и пустоту, а плановые строки пропадают вовсе (B-79).
    val opDays = now.ops.mapTo(HashSet()) { it.date }
    val past = if (collapsed) days.filter { it < now.today && it in opDays } else emptyList()
    val pastDays = past.toSet()
    // Свёрнутая строка прошедших дней считает и ростки сверки: недостача это тоже трата дня.
    val pastReconciled = now.reconcileMoves.filter { it.date in pastDays }
    val pastOps = now.ops.count { it.date in pastDays } + pastReconciled.size
    val lines = ArrayList<FeedLine>(days.size + now.ops.size)
    if (past.isNotEmpty() && pastOps > 0) {
        // Свёрнутая строка прошедших дней складывает рубли, а не суммы разных валют.
        val spent = now.ops
            .filter { it.date in pastDays && it.amount.v < 0L }
            .sumOf { -it.rubEquivalent(now.ownAccounts).v } +
            pastReconciled.filter { it.amount.v < 0L }.sumOf { -it.amount.v }
        lines += FeedLine.PastCollapsed(past.first(), past.last(), pastOps, Kop(spent))
    }
    // Раскрытые прошедшие дни получают свою строку «свернуть»: вернуть свёрнутый вид можно без прокрутки вверх.
    if (!now.isPast && pastOpen && days.any { it < now.today }) lines += FeedLine.PastExpanded
    val shownDays = days.filter { it !in pastDays }
    var boundary = false
    fun divide() {
        if (!boundary && now.today.ym == now.ym) {
            lines += FeedLine.PlanBoundary
            boundary = true
        }
    }
    for (d in shownDays) {
        if (d > now.today && lines.isNotEmpty()) divide()
        lines += FeedLine.DayHead(d, d == now.today)
        val rows = now.orderedRows(d, profile)
        fun emit(row: DayRow) {
            when (row) {
                is DayRow.Planned -> lines += FeedLine.Planned(row.flow)
                is DayRow.Recorded -> lines += recordLines(row.op)
                is DayRow.Reconciled -> lines += FeedLine.Reconciled(row.date, row.amount)
            }
        }
        if (d != now.today) {
            rows.forEach(::emit)
        } else {
            val (done, waiting) = rows.partition { row ->
                when (row) {
                    is DayRow.Planned -> row.flow.ref in posted
                    is DayRow.Recorded -> row.op.kind == OpKind.RECONCILE || row.op.postingId in posted
                    is DayRow.Reconciled -> true
                }
            }
            done.forEach(::emit)
            if (waiting.isNotEmpty()) divide()
            waiting.forEach(::emit)
        }
    }
    return lines
}

/**
 * Слова пустого месяца: что именно пусто и за какой срок.
 *
 * Месяц называется предложным падежом («в декабре»): лента всегда показывает месяц целиком.
 */
internal fun nothingWords(now: MoneyView): String = "В " + monthIn(now.ym.m) + " записей пока нет"

/** Строки одной записи: обычная запись одной строкой, снятие наличных - наличные и комиссия. */
fun recordLines(op: Op): List<FeedLine> {
    val cash = cashLines(op)
    if (cash.isEmpty()) return listOf(FeedLine.Recorded(op))
    return cash.mapIndexed { i, line -> FeedLine.RecordedCash(op, line, i == 0) }
}
