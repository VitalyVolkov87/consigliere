package com.wolfpaw.consigliere3.core.engine

import com.wolfpaw.consigliere3.core.Date
import com.wolfpaw.consigliere3.core.Kop
import com.wolfpaw.consigliere3.core.divRound

/**
 * Деньги месяца на любую дату, а не только на конец.
 *
 * Нужно для сверки (ожидаемый остаток на день наблюдения) и для ленты по дням.
 * Жизнь расходуется равномерно внутри части (FIN-SELF-EXECUTING): закрытая часть израсходована целиком,
 * текущая - на долю прошедших дней, будущая не израсходована вовсе.
 */
fun MonthBudget.moneyOn(d: Date): Kop {
    if (d < ym.first) return moneyStart
    if (d >= ym.last) return moneyEnd
    var sum = moneyStart.v
    income.forEach { if (it.date <= d) sum += it.amount.v }
    obligations.forEach { if (it.date <= d) sum -= it.amount.v }
    // Перевод в накопления уносит деньги из свободных, обратный возвращает: это не платёж, но для свободных
    // денег разницы нет.
    sum += transferOn(d).v
    // Свои деньги карты сверх долга появляются в день своего погашения (`B-01`): до него
    // переплаты ещё нет, и остаток на карте её не содержит. Без этой строки остаток на 24 декабря
    // был бы на 5 471 ₽ меньше, чем есть, а конец месяца уже включает эти деньги.
    ownGains.forEach { if (it.date <= d) sum += it.amount.v }
    sum -= parts.sumOf { p ->
        when {
            p.end < d -> p.allotted.v
            p.contains(d) -> lifeSpentIn(p, d)
            else -> 0L
        }
    }
    return Kop(sum)
}

/**
 * Израсходовано в части по плану к концу дня [d], в копейках.
 * Округление половина от нуля; последний день части отдаёт всю норму, поэтому сумма по дням равна норме.
 */
fun lifeSpentIn(part: MonthPart, d: Date): Long {
    if (d < part.start) return 0L
    if (d >= part.end) return part.allotted.v
    val passed = d.epochDay - part.start.epochDay + 1
    return divRound(part.allotted.v * passed, part.days.toLong())
}

/** Остаток части на конец дня [d]: выделено минус израсходованное по плану. */
fun MonthPart.leftOn(d: Date): Kop = Kop(allotted.v - lifeSpentIn(this, d))
