package com.wolfpaw.consigliere.core.model

import com.wolfpaw.consigliere.core.*
import kotlinx.serialization.Serializable

@Serializable
data class PayDifference(val title: String, val delta: Kop)

/** Статья табеля. Период работы может отличаться от месяца начисления. */
@Serializable
enum class WageKind {
    BASE, WEEKEND, TRAVEL_WEEKEND, DISTRICT, NORTH, TRIP, LEAVE, TRIP_EXTRA, LEAVE_EXTRA,
    ANNUAL, ANNUAL_DISTRICT, ANNUAL_NORTH
}

@Serializable
data class WageUnit(
    val kind: WageKind,
    val period: YearMonth,
    val units: Int = 0,
    val firstHalf: Int = 0,
    val daily: Kop = Kop(0),
    val leaveStart: Date? = null,
    val revision: Boolean = false,
) {
    init {
        require(units in 0..744 && firstHalf in 0..units)
        require(daily.v in -10000000000L..10000000000L)
    }
}

/** В расчёте начислений нет сумм выплат, удержаний или итогов строк листка. */
@Serializable
data class WorkSheet(
    val ym: YearMonth,
    val days: Int,
    val rows: List<WageUnit>,
    val opening: Kop = Kop(0),
    val closing: Kop = Kop(0),
    val taxableExtra: Kop = Kop(0),
) {
    init { require(days in 0..31 && rows.size <= 200) }
}

/** Суточные за месяц отражения в зарплате. Дни календарные, суммы в рублях в пересчёте на день. */
@Serializable
data class TravelMonth(
    val ym: YearMonth,
    val homeDays: Int,
    val homeRate: Kop,
    val abroadDays: Int,
    val abroadRate: Kop,
) {
    init {
        require(homeDays in 0..366 && abroadDays in 0..366 && homeDays + abroadDays in 1..366)
        require(homeRate.v in 0..100000000L && abroadRate.v in 0..100000000L)
    }

    val home get() = Kop(homeDays * homeRate.v)
    val abroad get() = Kop(abroadDays * abroadRate.v)
    val total get() = home + abroad

    // НК РФ ст. 217. Неиспользованный предел по одной стране не уменьшает базу другой.
    val taxable get() = Kop(homeDays * maxOf(0L, homeRate.v - 70000L) +
        abroadDays * maxOf(0L, abroadRate.v - 250000L))
}

/** Листок уже содержит результат расчёта суточных за этот месяц. Повторно его не прибавляем. */
fun Job.travelTaxBase(ym: YearMonth): Kop =
    sheets.firstOrNull { it.ym == ym }?.taxableExtra ?: travel.singleOrNull { it.ym == ym }?.taxable ?: Kop(0)
