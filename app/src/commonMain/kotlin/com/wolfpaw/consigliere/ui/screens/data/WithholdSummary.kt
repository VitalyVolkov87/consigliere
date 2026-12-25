package com.wolfpaw.consigliere.ui.screens.data

import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.finance.FinanceWithholdingLine
import com.wolfpaw.consigliere.core.model.WithholdId
import com.wolfpaw.consigliere.ui.kit.rubText
import com.wolfpaw.consigliere.ui.screens.money.monthTitlePrepositional

/**
 * Строка удержания за месяц для карточки «Удержания»: сколько удержано и сколько не влезло.
 *
 * Предел половины выплаты (ст. 138 ТК) режет удержание молча: план показывает удержанное,
 * и человек не видит, что часть исполнительного листа осталась неуделённой. Строка называет
 * оба числа, чтобы это было видно без выписки банка.
 *
 * null значит, что в этом месяце удержания нет: лист начинается позже или уже кончился.
 */
internal fun withholdMonthLine(id: WithholdId, lines: List<FinanceWithholdingLine>, ym: YearMonth): String? {
    val mine = lines.filter { it.withholdingId == id.v && it.paymentDate.ym == ym }
    if (mine.isEmpty()) return null
    val held = Kop(mine.sumOf { it.withheld.v })
    val rest = Kop(mine.sumOf { it.uncovered.v })
    val head = "в " + monthTitlePrepositional(ym.m) + " удержано " + rubText(held) + "\u00A0₽"
    if (rest.v <= 0L) return head
    return head + " · не удержано " + rubText(rest) + "\u00A0₽: предел половины каждой выплаты"
}
