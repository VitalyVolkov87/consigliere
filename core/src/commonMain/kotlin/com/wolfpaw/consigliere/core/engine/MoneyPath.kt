package com.wolfpaw.consigliere.core.engine

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.divRound

/** Деньги месяца до расхода на жизнь по дням: начало плюс приходы минус обязательства и переводы. */
internal fun dailyCash(
    ym: YearMonth,
    moneyStart: Kop,
    income: List<com.wolfpaw.consigliere.core.payroll.Income>,
    obligations: List<Obligation>,
    transfers: List<TransferMove>,
    ownGains: List<OwnGain>,
    include: (String, Date) -> Boolean = { _, _ -> true },
    withOwnGains: Boolean = true,
): LongArray {
    val lastDay = ym.last.d
    val arr = LongArray(lastDay + 1)
    var base = moneyStart.v
    fun add(date: Date, amount: Long) {
        if (date < ym.first) base += amount else if (date.ym == ym) arr[date.d] += amount
    }
    income.forEach { if (include(it.ref, it.date)) add(it.date, it.amount.v) }
    obligations.forEach { if (include(it.ref, it.date)) add(it.date, -it.amount.v) }
    // Перевод в накопления уносит деньги из свободных, обратный возвращает: это не платёж, но для
    // свободных денег разницы нет.
    transfers.forEach { add(it.date, it.free.v) }
    // Свои деньги карты сверх долга появляются в день своего погашения (`B-01`).
    if (withOwnGains) ownGains.forEach { add(it.date, it.amount.v) }
    arr[0] = base
    for (d in 1..lastDay) arr[d] += arr[d - 1]
    return arr
}

internal fun MonthBudget.cashOnDays(
    include: (String, Date) -> Boolean = { _, _ -> true },
    withOwnGains: Boolean = true,
): LongArray = dailyCash(ym, moneyStart, income, obligations, transfers, ownGains, include, withOwnGains)

/**
 * Деньги месяца на любую дату, а не только на конец.
 *
 * Нужно для сверки (ожидаемый остаток на день наблюдения) и для ленты по дням.
 * Закрытая часть израсходована целиком, будущая не израсходована вовсе, текущая - по дням
 * с учётом денег на счетах ([plannedLifeSpentBy]).
 */
fun MonthBudget.moneyOn(d: Date): Kop {
    if (d < ym.first) return moneyStart
    if (d >= ym.last) return moneyEnd
    val cash = cashOnDays()
    val life = plannedLifeSpentBy(this, d) { day -> cash[day.d.coerceIn(0, cash.lastIndex)] }
    val correction = correctionByDay.getOrNull(d.d)?.v ?: 0L
    return Kop(cash[d.d] - life + correction)
}

/**
 * Израсходовано жизни месяца по плану к концу дня [on] с учётом денег на счетах по дням (B-594):
 * равномерная доля части сдерживается деньгами дня, а узкое место в деньгах сдерживает расход
 * и всех предыдущих дней этой части. Если денег хватает, расход равен [lifeSpentIn].
 */
internal fun plannedLifeSpentBy(month: MonthBudget, on: Date, cashAt: (Date) -> Long): Long {
    if (on < month.ym.first) return 0L
    var prior = 0L
    for (p in month.parts) {
        if (on < p.start) break
        // Разовые покупки части уже ушли из денег в свои дни, поэтому равномерная жизнь части
        // это её лимит минус эти покупки (B-613): иначе покупка вычиталась бы дважды.
        val limit = (p.limit.v - month.plannedSpendIn(p).v).coerceAtLeast(0L)
        if (on >= p.end) {
            prior += limit
            continue
        }
        val days = p.days
        val passedOn = (on.epochDay - p.start.epochDay + 1).toInt().coerceAtLeast(0)
        var next = minOf(limit, maxOf(0L, cashAt(p.end) - prior))
        if (passedOn >= days) return prior + next
        for (passed in days - 1 downTo 1) {
            val day = p.start.plusDays((passed - 1).toLong())
            val uniform = divRound(limit * passed, days.toLong())
            val cap = maxOf(0L, cashAt(day) - prior)
            next = minOf(uniform, next, cap)
            if (passed == passedOn) return prior + next
        }
        return prior
    }
    return prior
}

/**
 * Израсходовано в части по плану к концу дня [d], в копейках.
 * Округление половина от нуля; последний день части отдаёт всю норму, поэтому сумма по дням равна норме.
 */
fun lifeSpentIn(part: MonthPart, d: Date): Long {
    if (d < part.start) return 0L
    if (d >= part.end) return part.limit.v
    val passed = d.epochDay - part.start.epochDay + 1
    return divRound(part.limit.v * passed, part.days.toLong())
}

/** Остаток части на конец дня [d]: выделено минус израсходованное по плану. */
fun MonthPart.leftOn(d: Date): Kop = Kop(limit.v - lifeSpentIn(this, d))
