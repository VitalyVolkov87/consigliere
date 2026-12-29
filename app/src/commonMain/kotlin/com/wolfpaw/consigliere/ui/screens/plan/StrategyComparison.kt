package com.wolfpaw.consigliere.ui.screens.plan

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.finance.*
import com.wolfpaw.consigliere.core.model.Profile
import com.wolfpaw.consigliere.ui.kit.*
import com.wolfpaw.consigliere.ui.screens.money.monthTitle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Non-debt goals keep their positions. Each alternative moves one debt to the front. */
internal fun debtOrders(order: List<String>, active: Set<String>): List<List<String>> {
    val debts = order.filter { it in active && (it.startsWith("card:") || it.startsWith("queue:")) }
    return (listOf(order) + debts.drop(1).map { first ->
        val reordered = (listOf(first) + (debts - first)).iterator()
        order.map { if (it in debts) reordered.next() else it }
    }).distinct()
}

private data class Outcome(
    val loanCost: Kop, val cardCost: Kop, val paid: Kop, val floor: Kop,
    val lastDebt: Kop?, val finish: YearMonth?, val dates: Map<String, YearMonth?>
) {
    val cost get() = loanCost + cardCost
}

private fun result(s: FinanceSnapshot, end: YearMonth): Outcome? {
    if (s.blocked || s.months.lastOrNull()?.ym != end) return null
    val start = s.months.first().ym
    val capital = s.capital.filter { it.ym in start..end }
    val last = capital.lastOrNull { it.ym == end }?.debt
    val owed = capital.lastOrNull { it.debt.v > 0L }
    val finish = if (last?.v == 0L && capital.size == s.months.size) owed?.ym?.next() ?: start else null
    return Outcome(
        Kop(s.loanSchedule.filter { it.ym in start..end }.sumOf { it.interest.v }),
        Kop(s.cardSchedule.filter { it.ym in start..end }.sumOf { it.interest.v }),
        Kop(s.months.sumOf { m ->
            val f = m.row.flows
            f.loans.v + f.early.v + f.cards.v - f.goalEvents.filter { it.ref.startsWith("cardgoal:") }.sumOf { it.amount.v }
        }),
        Kop(s.months.minOf { it.row.closing.v }), last, finish, s.goalRoad.steps.associate { it.key to it.closedAt }
    )
}

@Composable
internal fun StrategyComparison(profile: Profile, current: FinanceSnapshot, choose: (List<String>) -> Unit) {
    val names = remember(current) { current.goalRoad.steps.associate { it.key to it.title } }
    val orders = remember(profile) { debtOrders(profile.goalOrder, names.keys) }
    val end = current.months.lastOrNull()?.ym ?: return
    val base = remember(current) { result(current, end) } ?: return
    var results by remember(profile) { mutableStateOf(listOf<Outcome?>(base)) }
    LaunchedEffect(profile) {
        for (order in orders.drop(1)) {
            val variant = withContext(Dispatchers.Default) {
                try { result(FinanceBook.calculate(profile.copy(goalOrder = order), current.asOf).full, end) }
                catch (_: Exception) { null }
            }
            results = results + variant
        }
    }
    fun date(m: YearMonth?) = if (m == null) "нет даты" else monthTitle(m.m) + " " + m.y
    fun money(k: Kop) = rubText(k) + " ₽"
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(Kit.ScreenPad),
        verticalArrangement = Arrangement.spacedBy(Kit.BlockGap)) {
        KitTitle("Что погасить первым?")
        if (orders.size == 1) {
            KitLabel("Добавьте в цели хотя бы две очереди кредитов или одну очередь и карту. Каждый долг должен занимать отдельное место в списке.")
            return@Column
        }
        KitLabel("По очереди ставим каждый долг первым среди долгов. Остальные цели сохраняют места. Настройки бюджета одинаковы, фактические платежи могут различаться.")
        KitLabel("Прогноз до " + date(end) + ". Учитываем проценты по всем кредитам и картам.")
        if (results.size < orders.size) KitLabel("Рассчитано " + results.size + " из " + orders.size + "…")
        results.forEachIndexed { index, variant ->
            val order = orders[index]
            val debts = order.filter { it in names && (it.startsWith("queue:") || it.startsWith("card:")) }
            KitCard {
                KitLabel(if (index == 0) "Текущий порядок" else "Вариант " + index, color = Kit.Accent)
                KitTitle(debts.joinToString(" → ") { names.getValue(it) })
                if (variant == null) {
                    KitLabel("На общем горизонте вариант не рассчитан.", color = Kit.Warn)
                } else {
                    KitRow("Все проценты", value = money(variant.cost))
                    val diff = variant.cost - base.cost
                    if (index > 0) KitLabel(when {
                        diff.v < 0 -> "Процентов меньше на " + money(-diff)
                        diff.v > 0 -> "Процентов больше на " + money(diff)
                        else -> "Сумма процентов совпадает"
                    })
                    KitRow("По кредитам", value = money(variant.loanCost))
                    KitRow("По картам", value = money(variant.cardCost))
                    KitRow("Выплаты по долгам", value = money(variant.paid))
                    KitRow("Самый низкий резерв на конец месяца", value = money(variant.floor))
                    KitRow("Без долгов с конца месяца", value = date(variant.finish))
                    if (variant.lastDebt == null || variant.lastDebt.v > 0L)
                        KitLabel("На конец прогноза долг " + (variant.lastDebt?.let(::money) ?: "неизвестен") + ". Сумма процентов неполная.", color = Kit.Warn)
                    for (key in debts) KitRow(names.getValue(key), value = date(variant.dates[key]))
                    if (index > 0) KitButton("Выбрать", fullWidth = true,
                        description = "Выбрать в черновике") { choose(order) }
                }
            }
        }
    }
}
