package com.wolfpaw.consigliere.core.engine

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.debt.plusMonths
import com.wolfpaw.consigliere.core.model.Observation
import com.wolfpaw.consigliere.core.model.OpKind
import com.wolfpaw.consigliere.core.rubEquivalent
import com.wolfpaw.consigliere.core.model.observationOrder
import com.wolfpaw.consigliere.core.v09.V09Balance
import com.wolfpaw.consigliere.core.v09.V09CheckRow
import com.wolfpaw.consigliere.core.v09.V09Checkpoint
import com.wolfpaw.consigliere.core.v09.V09Ledger
import com.wolfpaw.consigliere.core.v09.V09Line
import com.wolfpaw.consigliere.core.v09.V09MonthRow
import com.wolfpaw.consigliere.core.v09.V09Move
import com.wolfpaw.consigliere.core.v09.V09OpenPart
import com.wolfpaw.consigliere.core.v09.V09Parts

/**
 * Книга 0.9 на дату [asOf]: срезы, фактические расходы по сверкам и цепочка из 13 месяцев,
 * начиная с месяца даты. Это уже не опытный отдельный экран, а данные для вкладки «Деньги».
 */
data class V09Book(
    val asOf: Date,
    val checks: List<V09CheckRow>,
    val spentByMonth: Map<YearMonth, Kop>,
    val buysByMonth: Map<YearMonth, Kop>,
    val opening: Kop,
    val rows: List<V09MonthRow>,
)

/** Собрать книгу 0.9 на дату [asOf]. null: нет срезов, нет входа месяца или план короче 24 месяцев. */
fun Engine.v09Book(asOf: Date = this.asOf, months: Int = 13): V09Book? {
    val month = asOf.ym
    val allMonths = plan
    if (allMonths.isEmpty()) return null
    if (months < 1) return null
    if (allMonths.last().ym < month.plusMonths(months + 10)) return null
    val firstDay = allMonths.first().ym.first
    val observed = profile.observations.filter { it.date >= firstDay && it.date <= asOf }
    if (observed.isEmpty()) return null
    val checkpoints = observed.sortedWith(observationOrder).groupBy { it.date }.toSortedMap().entries
        .mapIndexed { index, entry ->
            val latest = LinkedHashMap<String, Observation>()
            for (o in entry.value) latest[o.account.v] = o
            V09Checkpoint(
                date = entry.key,
                order = index.toLong(),
                lines = latest.keys.sorted().map { key ->
                    val o = latest.getValue(key)
                    V09Line(o.account.v, o.balance, o.debt)
                },
            )
        }
    val moves = ArrayList<V09Move>()
    for (m in allMonths) {
        for (i in m.income) moves += V09Move(i.date, i.amount, i.ref)
        for (o in m.obligations) moves += V09Move(o.date, Kop(-o.amount.v), o.ref)
    }
    val checks = V09Ledger.reconcile(moves, checkpoints)
    val opening = V09Ledger.moneyAtStartOf(moves, checkpoints, month.first)?.own ?: return null
    val spentByMonth = HashMap<YearMonth, Long>()
    for (c in checks) if (c.diff.v < 0L) {
        spentByMonth[c.date.ym] = (spentByMonth[c.date.ym] ?: 0L) - c.diff.v
    }
    // U: уже записанные обычные траты. Будущие операции, которые уже стали назначенной
    // покупкой (ссылка oneoff:op:), сюда не входят: они считаются один раз как P в buysByMonth.
    val advanceOpIds = HashSet<String>()
    for (mv in moves) if (mv.ref.startsWith(OP_SPEND_REF_PREFIX)) advanceOpIds += mv.ref.removePrefix(OP_SPEND_REF_PREFIX)
    for (op in profile.ops) {
        if (op.date > asOf || op.id.v in advanceOpIds) continue
        when (op.kind) {
            OpKind.SPEND, OpKind.CARD_CASH, OpKind.FEE -> if (op.amount.v < 0L) {
                val amount = -op.rubEquivalent(profile.accounts).v
                spentByMonth[op.date.ym] = (spentByMonth[op.date.ym] ?: 0L) + maxOf(0L, amount)
            }
            else -> Unit
        }
    }
    val buysByMonth = HashMap<YearMonth, Long>()
    for (mv in moves) if (mv.ref.startsWith("oneoff:") && mv.amount.v < 0L) {
        buysByMonth[mv.date.ym] = (buysByMonth[mv.date.ym] ?: 0L) - mv.amount.v
    }
    val rows = V09Balance.walkMonths(
        moves = moves,
        startMonth = month,
        opening = opening,
        spentByMonth = spentByMonth.mapValues { Kop(it.value) },
        buysByMonth = buysByMonth.mapValues { Kop(it.value) },
        span = 12,
        months = months,
    )
    return V09Book(
        asOf = asOf,
        checks = checks,
        spentByMonth = spentByMonth.mapValues { Kop(it.value) },
        buysByMonth = buysByMonth.mapValues { Kop(it.value) },
        opening = opening,
        rows = rows,
    )
}

/**
 * Собрать MonthBudget по строке книги 0.9: предел, доли и конец месяца из книги, а лента,
 * подтверждения и разовые покупки из прежнего месяца (их генераторы ещё не переведены).
 */
private fun Engine.v09RebuildMonth(old: MonthBudget, row: V09MonthRow, today: Date): MonthBudget {
    val monthDays = daysInMonth(old.ym)
    val closedParts = old.parts.filter { it.end < today }
    val openParts = old.parts.filter { it.end >= today }
    val shares = V09Parts.allocate(
        limit = row.cap,
        closed = closedParts.map { it.allotted },
        open = openParts.map { V09OpenPart(it.days, old.plannedSpendIn(it)) },
        monthlyMin = profile.minFreeOn(old.ym) ?: Kop(0),
        monthDays = monthDays,
    )
    val allotted = ArrayList<Kop>(old.parts.size)
    var openIndex = 0
    for (part in old.parts) {
        if (part.end < today) allotted += part.allotted else allotted += shares[openIndex++].allotted
    }
    val newParts = old.parts.mapIndexed { i, part -> part.copy(allotted = allotted[i]) }
    val x = row.opening.v + row.income.v - row.payments.v
    val lack = row.cap.v == 0L && x < 0L
    // Плановая трата и перерасход уже сидят в [row.ordinary]. Остаток месяца до жизни
    // уменьшаем на разницу обычного расхода над пределом, а разовую покупку в PlanMonth
    // не дублируем: тогда moneyEnd снова равен концу месяца книги 0.9.
    val overOrdinary = row.ordinary.v - row.cap.v
    val newPlan = old.plan.copy(
        moneyStart = row.opening,
        remainder = Kop(row.income.v - row.payments.v - overOrdinary),
        life = row.cap,
        capacity = if (lack) Kop(x) else row.cap,
        short = lack,
        plannedSpend = Kop(0),
    )
    return old.copy(
        plan = newPlan,
        parts = newParts,
        capacityKop = row.cap,
        moneyDelta = Kop(0),
        correctionByPart = emptyMap(),
        correctionByDay = emptyList(),
    )
}

/**
 * «Деньги» по-новому: тот же [MoneyView], но месяц, предел, доли и сверки взяты из книги 0.9.
 *
 * Суммы доходов и обязательств, лента, подтверждения и остатки счетов остаются из старого
 * расчёта: их генераторы на 0.9 ещё не переведены. Для месяца раньше [today] и дальше 12 месяцев
 * от него возвращается null: там экран пока работает по-старому.
 */
fun Engine.v09Money(view: YearMonth? = null, today: Date = asOf): MoneyView? {
    val ym = view ?: today.ym
    if (ym < today.ym) return null
    val offset = (ym.y - today.y) * 12 + (ym.m - today.m)
    if (offset > 12) return null
    val book = v09Book(today) ?: return null
    val row = book.rows.getOrNull(offset) ?: return null
    val old = money(ym, today)
    if (old.ym != ym) return null
    val newMonth = v09RebuildMonth(old.month, row, today)
    val checksMonth = book.checks.filter { it.date.ym == ym }
    return MoneyView(
        ym = old.ym,
        today = old.today,
        month = newMonth,
        ops = old.ops,
        flows = old.flows,
        pending = old.pending,
        estimates = old.estimates,
        freeMoney = old.freeMoney,
        ownAccounts = old.ownAccounts,
        observations = old.observations,
        transfers = old.transfers,
        shorts = old.shorts,
        reconcileMoves = checksMonth.map { ReconcileMove(it.date, it.diff) }.sortedBy { it.date },
        v09 = true,
    )
}

/**
 * План на весь горизонт, где месяцы от [today] посчитаны книгой 0.9, а прошлое и последние
 * 11 месяцев (им не хватает окна выравнивания) остаются прежними. Нужен экрану «План».
 */
fun Engine.v09Plan(today: Date = asOf): List<MonthBudget>? {
    val all = plan
    if (all.isEmpty()) return null
    val diff = (all.last().ym.y - today.y) * 12 + (all.last().ym.m - today.m)
    val count = diff - 10
    if (count < 13) return null
    val book = v09Book(today, count) ?: return null
    val out = ArrayList<MonthBudget>(all.size)
    for (m in all) {
        val index = (m.ym.y - today.y) * 12 + (m.ym.m - today.m)
        out += if (index in 0 until count) v09RebuildMonth(m, book.rows[index], today) else m
    }
    return out
}

private fun daysInMonth(ym: YearMonth): Int = ym.plusMonths(1).first.epochDay.toInt() - ym.first.epochDay.toInt()
