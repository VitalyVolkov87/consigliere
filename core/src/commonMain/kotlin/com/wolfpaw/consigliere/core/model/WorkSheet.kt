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
