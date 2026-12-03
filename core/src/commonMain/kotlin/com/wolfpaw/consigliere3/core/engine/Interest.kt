package com.wolfpaw.consigliere3.core.engine

import com.wolfpaw.consigliere3.core.Date
import com.wolfpaw.consigliere3.core.Kop
import com.wolfpaw.consigliere3.core.divRound
import com.wolfpaw.consigliere3.core.model.Bp

/**
 * Проценты на остаток счёта и налог с них (решение владельца 28.11, `B-35`).
 *
 * Формула та же, что у графика кредитной карты ([com.wolfpaw.consigliere3.core.debt]): сумма «остаток × дни»
 * делится на дни года, а не на условные 360, и округление одно до копейки. Поэтому високосный год
 * считается честно: делитель 366, а не 365.
 *
 * Все числа целые: `Double` в денежных путях запрещён, копейка не теряется.
 */

/** Дней в году: 365 или 366. Тот же делитель, что у процентов по карте. */
fun yearDays(year: Int): Int = if (Date.isLeap(year)) 366 else 365

/**
 * Проценты за [days] дней на остаток [balance] по ставке [rateBp] процентов годовых.
 * Сто тысяч под 10 процентов за 31 день: 10 000 000 × 31 × 1000 / (10 000 × 365) = 84 932 копейки.
 */
fun interestFor(balance: Kop, rateBp: Bp, days: Int, year: Int): Kop {
    if (balance.v <= 0L || days <= 0 || rateBp.v <= 0) return Kop(0)
    return Kop(divRound(balance.v * days * rateBp.v, 10_000L * yearDays(year)))
}

/**
 * Необлагаемые проценты за год: 1 000 000 ₽ × ключевая ставка.
 * Миллион это 100 000 000 копеек, поэтому сумма в копейках равна ставке в базисных пунктах × 10 000:
 * 16 процентов (1600 bp) дают 16 000 000 копеек, то есть 160 000 ₽.
 */
fun interestAllowance(keyRateBp: Bp): Kop = Kop(10_000L * keyRateBp.v)

/** Ставка налога с процентов сверх необлагаемой суммы: 13 процентов (1300 базисных пунктов). */
val INTEREST_TAX_BP: Bp = Bp(1300)

/**
 * Налог с процентов за год: 13 процентов с превышения необлагаемой суммы, округление до копейки.
 * Ниже необлагаемой суммы налог ноль, а не отрицательный.
 */
fun interestTax(interestForYear: Kop, allowance: Kop): Kop {
    val excess = interestForYear.v - allowance.v
    if (excess <= 0L) return Kop(0)
    return Kop(divRound(excess * INTEREST_TAX_BP.v, 10_000L))
}
