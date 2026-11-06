package com.wolfpaw.consigliere.core

/**
 * Деньги — целые копейки в Long. Никаких Double в расчётах.
 * Проценты и коэффициенты — в базисных пунктах: 1% = 100 bp, 13% = 1300 bp, коэффициент 1,2 = 2000 bp надбавки.
 */
typealias Kop = Long

fun rub(r: Long): Kop = r * 100

/** Деление с округлением половины вверх (для неотрицательных и отрицательных — симметрично от нуля). */
fun divRound(a: Long, b: Long): Long {
    require(b > 0)
    return if (a >= 0) (a * 2 + b) / (b * 2) else -((-a * 2 + b) / (b * 2))
}

/** Доля в базисных пунктах с округлением до копейки. */
fun pct(k: Kop, bp: Int): Kop = divRound(k * bp, 10_000)

/** Округление до целых рублей (НДФЛ исчисляется в полных рублях). */
fun toWholeRub(k: Kop): Kop = divRound(k, 100) * 100

/** «12 400» — рубли без копеек, с неразрывными пробелами по разрядам. */
fun fmtRub(k: Kop): String {
    val r = divRound(k, 100)
    val s = kotlin.math.abs(r).toString().reversed().chunked(3).joinToString(" ").reversed()
    return if (r < 0) "−$s" else s
}
