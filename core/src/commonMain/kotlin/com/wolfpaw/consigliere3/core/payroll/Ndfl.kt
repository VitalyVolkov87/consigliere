package com.wolfpaw.consigliere3.core.payroll

import com.wolfpaw.consigliere3.core.Date
import com.wolfpaw.consigliere3.core.Kop
import com.wolfpaw.consigliere3.core.divRound
import com.wolfpaw.consigliere3.core.pct
import com.wolfpaw.consigliere3.core.rub
import com.wolfpaw.consigliere3.core.toWholeRub

/**
 * НДФЛ (FIN-ADVANCE-NDFL, FIN-NDFL-YEAR, FIN-NDFL-YEAR-TOPUP).
 *
 * С 2025 года баз две: основная (оклад, премии, отпускные, сверхурочные, часть больничного от работодателя)
 * по шкале 13/15/18/20/22% с порогами 2,4/5/20/50 млн и районная (районный коэффициент и северная надбавка)
 * по шкале 13% до 5 млн и 15% выше. Каждая база накапливается с 1 января по каждой работе отдельно.
 *
 * НДФЛ выплаты = налог с накопленной базы после выплаты, округлённый до рубля, минус удержанное
 * с этой базы раньше в этом году. Поэтому три выплаты по 1 003,80 дают 130 + 131 + 130 = 391, а не 3 × 130.
 */
object Ndfl {
    val MAIN: List<Pair<Kop, Int>> = listOf(
        rub(2_400_000) to 1300,
        rub(5_000_000) to 1500,
        rub(20_000_000) to 1800,
        rub(50_000_000) to 2000,
        Kop(Long.MAX_VALUE) to 2200,
    )
    val DISTRICT: List<Pair<Kop, Int>> = listOf(rub(5_000_000) to 1300, Kop(Long.MAX_VALUE) to 1500)

    /** Ставка с части больничного, которую платит СФР: отдельный налоговый агент, 13% с каждой выплаты. */
    const val SFR_BP = 1300

    /**
     * Налог с накопленной базы [base] по шкале, в целых рублях: одно округление на всю базу,
     * без промежуточного округления ступеней (п. 6 ст. 52 НК).
     */
    fun cumulative(base: Kop, scale: List<Pair<Kop, Int>>): Kop {
        var at = 0L
        var t = 0L
        for ((hi, bp) in scale) {
            if (base.v <= at) break
            val part = minOf(base.v, hi.v) - at
            t += part * bp
            at += part
        }
        return Kop(divRound(t, 1_000_000) * 100)
    }

    /**
     * НДФЛ выплаты [amount], если с начала года по этой базе уже накоплено [ytd]: налог с базы после выплаты
     * минус налог с базы до неё (то есть ровно то, что удерживается с этой выплаты).
     */
    fun tax(ytd: Kop, amount: Kop, scale: List<Pair<Kop, Int>>): Kop {
        val before = maxOf(0L, ytd.v)
        return Kop(
            cumulative(Kop(maxOf(0L, before + amount.v)), scale).v -
                cumulative(Kop(before), scale).v,
        )
    }

    /** Ставки (bp), по которым облагается база от [from] до [to]: по одной на каждую затронутую ступень шкалы. */
    fun rates(from: Kop, to: Kop, scale: List<Pair<Kop, Int>>): List<Int> {
        val lo = maxOf(0L, from.v)
        val hi = maxOf(lo, to.v)
        var at = 0L
        val out = ArrayList<Int>()
        for ((top, bp) in scale) {
            if ((hi > at && lo < top.v) || (hi == lo && lo >= at && lo < top.v)) out += bp
            at = top.v
        }
        return out
    }

    /** Пороги шкалы, которые база прошла между [from] и [to] (строго внутри): для пояснения «порог пройден». */
    fun crossed(from: Kop, to: Kop, scale: List<Pair<Kop, Int>>): List<Kop> =
        scale.map { it.first }.filter { it.v < Long.MAX_VALUE && from.v < it.v && to.v > it.v }

    /** НДФЛ с выплаты СФР: 13% с выплаты, в целых рублях; база работы для этого не нужна. */
    fun sfr(amount: Kop): Kop = toWholeRub(pct(amount, SFR_BP))

    /** Налог за год с двух баз, если считать их вместе: для доплаты при нескольких работах. */
    fun yearTax(main: Kop, district: Kop): Kop = tax(Kop(0), main, MAIN) + tax(Kop(0), district, DISTRICT)

    /**
     * Доплата при нескольких работах (FIN-NDFL-YEAR-TOPUP). Каждый работодатель считает шкалу только по своим
     * выплатам, поэтому при переходе через порог сообща удержано меньше, чем нужно с общего годового дохода.
     * [mainByJob] и [districtByJob] - годовые базы по каждой работе, [withheldByJob] - суммарный НДФЛ, который
     * с них удержали. Доплата - разница, не меньше нуля: переплату налоговая возвращает по заявлению,
     * плановым расходом она не становится.
     */
    fun topupAmount(mainByJob: List<Kop>, districtByJob: List<Kop>, withheldByJob: List<Kop>): Kop {
        val total = yearTax(Kop(mainByJob.sumOf { it.v }), Kop(districtByJob.sumOf { it.v }))
        val withheld = Kop(withheldByJob.sumOf { it.v })
        return Kop(maxOf(0L, total.v - withheld.v))
    }

    /** Доплата при нескольких работах: отдельная плановая трата 1 декабря года, следующего за налоговым. */
    data class YearTopup(
        val year: Int,
        val date: Date,
        val amount: Kop,
        /** Налог за год со всех работ вместе. */
        val total: Kop,
        /** Сколько удержали работодатели по отдельности. */
        val withheld: Kop,
    )

    fun topup(year: Int, mainByJob: List<Kop>, districtByJob: List<Kop>, withheldByJob: List<Kop>): YearTopup {
        val amount = topupAmount(mainByJob, districtByJob, withheldByJob)
        val total = yearTax(Kop(mainByJob.sumOf { it.v }), Kop(districtByJob.sumOf { it.v }))
        return YearTopup(year, Date(year + 1, 12, 1), amount, total, Kop(withheldByJob.sumOf { it.v }))
    }
}
