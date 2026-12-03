package com.wolfpaw.consigliere3.core.engine

import com.wolfpaw.consigliere3.core.Kop
import com.wolfpaw.consigliere3.core.divRound
import com.wolfpaw.consigliere3.core.model.Bp
import com.wolfpaw.consigliere3.core.rub

/**
 * Налоговый вычет по ипотеке (решение владельца 28.11, `B-41`).
 *
 * Правило взято из первой версии, где оно уже работало
 * (`ref/old-app-src`, экран доходов, строки 105-129), и владелец его подтвердил:
 * «считать вычет», деньги приходят «раз в год в выбранном месяце, как возврат за прошлый год».
 *
 * Возврат за год это 13 процентов от процентов, уплаченных по ипотеке за этот год, но:
 * - проценты сверх 3 000 000 ₽ за год в расчёт не идут (13 процентов от трёх миллионов это 390 000 ₽);
 * - весь возврат за всё время не больше 390 000 ₽, поэтому уже полученное (`used` в профиле) вычитается
 *   из предела, а годы идут по порядку;
 * - и не больше НДФЛ, удержанного за тот год: вернуть больше, чем заплатил, нельзя.
 *
 * Все числа целые копейки, `Double` не участвует, округление одно и то же ([divRound]).
 */
object DeductionRule {
    /** Ставка возврата: 13 процентов (1300 базисных пунктов). */
    val RATE_BP: Bp = Bp(1300)

    /** Предел процентов, с которых считается возврат: 3 000 000 ₽ за год. */
    val INTEREST_CAP: Kop = rub(3_000_000)

    /** Предел возврата за всё время: 390 000 ₽. */
    val RETURN_CAP: Kop = rub(390_000)

    /** День месяца, в который приходит возврат: пятнадцатое, как в первой версии. */
    const val DAY = 15
}

/** Чем ограничен возврат за год: проценты, предел за всё время или удержанный НДФЛ. */
enum class DeductionLimit {
    /** Ничем: возврат это ровно 13 процентов от процентов года. */
    INTEREST,

    /** Пределом 390 000 ₽ за всё время. */
    RETURN_CAP,

    /** Удержанным за год НДФЛ. */
    NDFL,

    /** Возврата нет: процентов или налога не было, либо предел уже выбран. */
    NOTHING,
}

/**
 * Год вычета: сколько процентов уплачено, сколько НДФЛ удержано, сколько вернётся и что ограничило сумму.
 */
data class DeductionYear(
    val year: Int,
    val interest: Kop,
    val ndfl: Kop,
    val refund: Kop,
    val limit: DeductionLimit,
)

/** 13 процентов от процентов года без учёта пределов: база не больше [DeductionRule.INTEREST_CAP]. */
fun deductionRaw(interest: Kop): Kop {
    if (interest.v <= 0L) return Kop(0)
    val base = minOf(interest.v, DeductionRule.INTEREST_CAP.v)
    return Kop(divRound(base * DeductionRule.RATE_BP.v, 10_000L))
}

/**
 * Возврат за год: 13 процентов от процентов, не больше остатка предела [left] и не больше НДФЛ года [ndfl].
 *
 * Три ограничения действуют вместе, поэтому берётся меньшее из трёх. Ноль хотя бы в одном месте
 * значит ноль возврата: вернуть больше, чем заплатил процентов или налога, нельзя.
 */
fun deductionRefund(interest: Kop, ndfl: Kop, left: Kop): Kop {
    val raw = deductionRaw(interest)
    if (raw.v <= 0L || ndfl.v <= 0L || left.v <= 0L) return Kop(0)
    return Kop(minOf(raw.v, ndfl.v, left.v))
}

/**
 * Чем ограничен возврат при тех же числах: для строки на экране. Порядок проверок тот же, что
 * в [deductionRefund], поэтому название всегда совпадает с числом.
 */
fun deductionLimit(interest: Kop, ndfl: Kop, left: Kop): DeductionLimit {
    val raw = deductionRaw(interest)
    return when {
        raw.v <= 0L || left.v <= 0L -> DeductionLimit.NOTHING
        ndfl.v <= 0L -> DeductionLimit.NDFL
        ndfl.v < raw.v && ndfl.v <= left.v -> DeductionLimit.NDFL
        left.v < raw.v -> DeductionLimit.RETURN_CAP
        else -> DeductionLimit.INTEREST
    }
}
