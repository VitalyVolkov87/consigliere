package com.wolfpaw.consigliere.ui.screens.money

import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.engine.MonthBudget
import com.wolfpaw.consigliere.core.engine.setAside
import com.wolfpaw.consigliere.ui.kit.rubText

/**
 * Ограничение свободных трат с учётом отложенного (решение владельца 17.12, `B-602`).
 *
 * Когда у человека есть цели или стратегия (досрочка, копилка), деньги на счетах больше того,
 * что действительно можно потратить: часть уже отложена. Ограничение показывается одной строкой
 * и считается из того же плана: взносы в цели, досрочка и переводы в накопления месяца плюс
 * остаток месяца, который месяц откладывает на будущие тонкие месяцы.
 */
internal fun isDeferredRef(ref: String): Boolean =
    ref.startsWith("goal:") || ref.startsWith("prepay:") || ref.startsWith("strategy:") ||
        ref.startsWith("queue:") || ref == "cushion" || ref == "savings"

/** Сколько денег месяца отложено на цели, стратегию и будущие тонкие месяцы. */
internal fun deferredOnMonth(month: MonthBudget, plan: List<MonthBudget>, ym: YearMonth): Kop {
    val goals = month.obligations.filter { isDeferredRef(it.ref) }.sumOf { it.amount.v }
    val toSavings = month.transfers.filter { it.free.v < 0L }.sumOf { -it.free.v }
    val setAside = setAsideView(plan, ym)?.month?.setAside?.v ?: month.setAside().setAside.v
    val reserved = if (setAside > 0L) setAside else 0L
    return Kop(goals + toSavings + reserved)
}

/** Сколько можно потратить с учётом отложенного: лимит месяца минус отложенное, не ниже нуля. */
internal fun deferredLimit(monthLife: Kop, deferred: Kop): Kop =
    Kop((monthLife.v - deferred.v).coerceAtLeast(0L))

/** Одна строка ограничения: сколько можно потратить с учётом отложенного. */
internal fun deferredLimitLine(limit: Kop): String =
    "С учётом отложенного можно потратить " + rubText(limit) + "\u00A0₽"
