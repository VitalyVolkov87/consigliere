package com.wolfpaw.consigliere3.ui.screens.money

import com.wolfpaw.consigliere3.core.Date
import com.wolfpaw.consigliere3.core.Kop
import com.wolfpaw.consigliere3.core.engine.CashLine
import com.wolfpaw.consigliere3.core.engine.DayRow
import com.wolfpaw.consigliere3.core.engine.Flow
import com.wolfpaw.consigliere3.core.engine.MoneyView
import com.wolfpaw.consigliere3.core.engine.MonthPart
import com.wolfpaw.consigliere3.core.engine.cashLines
import com.wolfpaw.consigliere3.core.model.Op
import com.wolfpaw.consigliere3.core.rubEquivalent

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

    /** Название дня месяца. [today] отделяет сегодняшний день зелёной линией. */
    data class DayHead(val date: Date, val today: Boolean) : FeedLine

    /** Плановая строка дня: доход или обязательство. */
    data class Planned(val flow: Flow) : FeedLine

    /** Запись человека одной строкой. Снятие наличных распадается на две, см. [RecordedCash]. */
    data class Recorded(val op: Op) : FeedLine

    /** Строка снятия наличных: полученные деньги и комиссия банка отдельными числами. */
    data class RecordedCash(val op: Op, val line: CashLine, val first: Boolean) : FeedLine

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
 * Список строится одним проходом по записям месяца: в месяце с тысячами записей дорога не сборка
 * строк, а их показ, и показ ограничен видимой частью экрана.
 */
fun moneyFeed(now: MoneyView, sel: Int?, pastOpen: Boolean): List<FeedLine> {
    // Выбранный период сужает ленту: человек смотрит часть месяца, а не всё сразу.
    val part = sel?.let { now.parts.getOrNull(it) }
    val from = part?.start ?: now.ym.first
    val to = part?.end ?: now.ym.last
    // Месяц без записей и без плана говорит словами: заголовок сегодняшнего дня с чертой
    // и пустотой под ним ничего не объясняет (B-79).
    if (now.ops.none { it.date in from..to } && now.flows.none { it.date in from..to }) {
        return listOf(FeedLine.Nothing(nothingWords(now, part)))
    }
    val days = (
        now.ops.filter { it.date in from..to }.map { it.date } +
            now.flows.filter { it.date in from..to }.map { it.date } +
            listOfNotNull(now.today.takeIf { it in from..to })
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
    val pastOps = now.ops.count { it.date in pastDays }
    val lines = ArrayList<FeedLine>(days.size + now.ops.size)
    if (past.isNotEmpty() && pastOps > 0) {
        // Свёрнутая строка прошедших дней складывает рубли, а не суммы разных валют.
        val spent = now.ops
            .filter { it.date in pastDays && it.amount.v < 0L }
            .sumOf { -it.rubEquivalent(now.ownAccounts).v }
        lines += FeedLine.PastCollapsed(past.first(), past.last(), pastOps, Kop(spent))
    }
    // Раскрытые прошедшие дни получают свою строку «свернуть»: вернуть свёрнутый вид можно без прокрутки вверх.
    if (!now.isPast && pastOpen) lines += FeedLine.PastExpanded
    val shownDays = days.filter { it !in pastDays }
    shownDays.forEach { d ->
        lines += FeedLine.DayHead(d, d == now.today)
        now.dayRows(d).forEach { row ->
            when (row) {
                is DayRow.Planned -> lines += FeedLine.Planned(row.flow)
                is DayRow.Recorded -> lines += recordLines(row.op)
            }
        }
    }
    return lines
}

/**
 * Слова пустого месяца или периода: что именно пусто и за какой срок.
 *
 * Месяц называется предложным падежом («в декабре»), период диапазоном дней: человек
 * только что выбрал его сам и помнит выбор.
 */
internal fun nothingWords(now: MoneyView, part: MonthPart?): String =
    if (part == null) {
        "В " + monthIn(now.ym.m) + " записей пока нет"
    } else {
        "За " + dayRange(part.start, part.end) + " записей пока нет"
    }

/** Строки одной записи: обычная запись одной строкой, снятие наличных - наличные и комиссия. */
fun recordLines(op: Op): List<FeedLine> {
    val cash = cashLines(op)
    if (cash.isEmpty()) return listOf(FeedLine.Recorded(op))
    return cash.mapIndexed { i, line -> FeedLine.RecordedCash(op, line, i == 0) }
}
