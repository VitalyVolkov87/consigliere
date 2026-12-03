package com.wolfpaw.consigliere3.core.model

import com.wolfpaw.consigliere3.core.Kop
import com.wolfpaw.consigliere3.core.divRound
import com.wolfpaw.consigliere3.core.pct

import kotlinx.serialization.Serializable

/** Надбавки и проценты - в базисных пунктах: 1% = 100 bp, районный коэффициент 1,2 = 2000 bp надбавки. */
@Serializable
@JvmInline value class Bp(val v: Int) {
    init { require(v >= 0) { "процент не может быть отрицательным: $v" } }
    override fun toString() = "${v / 100},${(v % 100).toString().padStart(2, '0')}%"
}

/** Доля от суммы по базисным пунктам, с округлением до копейки. */
fun Kop.of(bp: Bp): Kop = pct(this, bp.v)

/** Сумма с надбавкой: 100 000 при надбавке 50% → 150 000. */
fun Kop.plusBp(bp: Bp): Kop = this + of(bp)

/**
 * Доходность за год в базисных пунктах. От [Bp] отличается тем, что бывает отрицательной:
 * плохой год на рынке и полная потеря по опциону это минус, а не ошибка ввода.
 *
 * Минус ниже −10 000 (минус сто процентов) невозможен: потерять больше вложенного нельзя.
 * Верхнего предела в модели нет: крипта за год дорожает и в десять раз, и это дело человека, а не проверки.
 */
@Serializable
@JvmInline value class YieldBp(val v: Int) {
    init { require(v >= -10_000) { "потерять больше ста процентов нельзя: $v" } }

    /** Сумма через год: 100 000 по −30 процентам дают 70 000, по 10 процентам 110 000. */
    fun on(amount: Kop): Kop = amount + Kop(divRound(amount.v * v, 10_000))
}
