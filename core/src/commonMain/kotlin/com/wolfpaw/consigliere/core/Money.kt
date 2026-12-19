package com.wolfpaw.consigliere.core

import kotlinx.serialization.Serializable

/** Деньги - целые копейки. Никаких Double: копейка неделима, а банковский расчёт живёт округлениями. */
@Serializable
@JvmInline
value class Kop(val v: Long) : Comparable<Kop> {
    operator fun plus(o: Kop) = Kop(v + o.v)
    operator fun minus(o: Kop) = Kop(v - o.v)
    operator fun unaryMinus() = Kop(-v)
    override fun compareTo(other: Kop) = v.compareTo(other.v)
    override fun toString() = fmtRub(this)
}

fun rub(r: Long): Kop = Kop(r * 100)

/** Деление с округлением половины от нуля (как в бухгалтерии: 0,5 копейки вверх по модулю). */
fun divRound(a: Long, b: Long): Long {
    require(b > 0) { "делитель должен быть положительным" }
    return if (a >= 0) (a * 2 + b) / (b * 2) else -((-a * 2 + b) / (b * 2))
}

/** Доля в базисных пунктах (1% = 100 bp) с округлением до копейки. */
fun pct(k: Kop, bp: Int): Kop = Kop(roundMulDiv(k.v, bp.toLong(), 10_000L))

/**
 * [a] × [b] / [c] с округлением половины от нуля и без переполнения произведения.
 *
 * Деньги на проценты могут выйти за Long (10 трлн ₽ × 100 процентов), а сама доля в него помещается:
 * целая часть и остаток считаются отдельно. Настоящее переполнение доли упирается в предел Long,
 * как при пересчёте валюты, а не превращается в мусор.
 */
fun roundMulDiv(a: Long, b: Long, c: Long): Long {
    require(c > 0) { "делитель должен быть положительным" }
    if (a == 0L || b == 0L) return 0L
    val negative = (a < 0L) != (b < 0L)
    val ua = if (a >= 0L) a else -a
    val ub = if (b >= 0L) b else -b
    val q = ua / c
    val r = ua % c
    // r*ub не переполняется: r < c, а ub ограничен Int (проценты). q*ub может, и тогда доля за Long.
    if (q > Long.MAX_VALUE / ub) return if (negative) Long.MIN_VALUE else Long.MAX_VALUE
    val whole = q * ub
    val frac = r * ub
    val extra = frac / c
    if (whole > Long.MAX_VALUE - extra) return if (negative) Long.MIN_VALUE else Long.MAX_VALUE
    val result = whole + extra
    val rounded = if ((frac % c) * 2L >= c && result < Long.MAX_VALUE) result + 1L else result
    return if (negative) -rounded else rounded
}

/**
 * Сумма, выросшая на [bp] процентов в год за [months] месяцев: целые годы в степени,
 * остаток месяца одной долей года. Округление половины от нуля на каждом шаге, поэтому
 * один и тот же вход всегда даёт одно и то же число копеек, а `Double` в денежном пути не появляется.
 *
 * Месяцы неположительны или процент ноль: сумма остаётся как есть. Слишком длинный срок
 * останавливается на [MONEY_CEIL]: лучше потолок, чем переполнение в минус.
 */
fun inflated(k: Kop, months: Int, bp: Int): Kop {
    if (k.v <= 0L || months <= 0 || bp <= 0) return k
    var sum = k.v
    repeat(months / 12) { sum = growthStep(sum, 10_000L + bp, 10_000L) }
    val rest = months % 12
    if (rest > 0) sum = growthStep(sum, 120_000L + bp.toLong() * rest, 120_000L)
    return Kop(sum)
}

/** Потолок роста: 10 триллионов рублей в копейках. Дальше сумма не растёт, чтобы не было переполнения. */
private const val MONEY_CEIL = 1_000_000_000_000_000L

/** Умножение с делением без переполнения: [a] × [b] / [c], порядок операций безопасен для денег. */
fun mulDiv(a: Long, b: Long, c: Long): Long = (a / c) * b + ((a % c) * b) / c

/** Деление вверх без переполнения: ceil(a/b). Для денег: положительный остаток добавляет копейку. */
fun ceilDiv(a: Long, b: Long): Long {
    require(b > 0) { "делитель должен быть положительным" }
    // Отрицательное делимое при делении к нулю уже даёт потолок: ceil(-5 / 2) = -2.
    return a / b + if (a % b > 0L) 1 else 0
}

/** Один шаг роста [sum] × [num] / [den] с округлением и остановкой на потолке. */
private fun growthStep(sum: Long, num: Long, den: Long): Long {
    if (sum >= MONEY_CEIL) return MONEY_CEIL
    // divRound удваивает числитель и прибавляет делитель: запас нужен вдвое больше числителя.
    val room = (Long.MAX_VALUE - den) / (2 * num)
    if (sum > room) return MONEY_CEIL
    val next = divRound(sum * num, den)
    return if (next > MONEY_CEIL) MONEY_CEIL else next
}

/** Округление до целых рублей: НДФЛ и другие налоги считаются в полных рублях. */
fun toWholeRub(k: Kop): Kop = Kop(divRound(k.v, 100) * 100)

/** «12 400» - рубли без копеек, разряды через узкий неразрывный пробел, минус - типографский. */
fun fmtRub(k: Kop): String {
    val r = divRound(k.v, 100)
    val s = kotlin.math.abs(r).toString().reversed().chunked(3).joinToString("\u202F").reversed()
    return if (r < 0) "−$s" else s
}
