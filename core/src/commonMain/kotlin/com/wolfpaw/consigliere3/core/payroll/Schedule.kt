package com.wolfpaw.consigliere3.core.payroll

import com.wolfpaw.consigliere3.core.Date
import com.wolfpaw.consigliere3.core.Kop
import com.wolfpaw.consigliere3.core.divRound
import com.wolfpaw.consigliere3.core.model.Cycle
import com.wolfpaw.consigliere3.core.model.JobTerms
import com.wolfpaw.consigliere3.core.model.WorkMode
import com.wolfpaw.consigliere3.core.time.ProductionCalendar

/**
 * График работы (FIN-SCHEDULE). Пятидневка и шестидневка идут по производственному календарю, смены и вахта -
 * по циклу; календарь в этом случае влияет только на двойную оплату праздничных смен.
 *
 * Почасовая оплата: норма - 40-часовая неделя по производственному календарю (ст. 91, 95 ТК), при шестидневке
 * 7 часов в будни и 5 в субботу. Ставка в час берётся из условий, действующих на день оплаты ([JobTerms.hourlyRate]);
 * если там ноль, она приходит параметром «ставка в час», и тогда часовая оплата считается от оклада и нормы часов.
 */
data class WorkSchedule(
    val mode: WorkMode = WorkMode.FIVE,
    val hourly: Boolean = false,
    val cycle: Cycle = Cycle(),
) {
    val byCycle: Boolean get() = mode == WorkMode.SHIFT || mode == WorkMode.WATCH

    /** Оплата считается по часам, а не «оклад × отработанные дни / рабочие дни месяца». */
    val paidByHours: Boolean get() = hourly || byCycle

    /** Рабочий день по графику человека. */
    fun scheduled(cal: ProductionCalendar, d: Date): Boolean {
        return when (mode) {
            WorkMode.FIVE -> cal.isWorkday(d)
            WorkMode.SIX -> cal.isWorkday(d, six = true)
            WorkMode.SHIFT, WorkMode.WATCH -> {
                val start = cycle.start
                if (!cycle.active || start == null) cal.isWorkday(d)
                else {
                    val n = (cycle.on + cycle.off).toLong()
                    (((d.epochDay - start.epochDay) % n) + n) % n < cycle.on
                }
            }
        }
    }

    /**
     * Отработанные часы дней [days], умноженные на 10 000: смена целиком, праздничная смена ещё раз
     * (ст. 153 ТК), обычный день - часы по норме календаря. В минутах, чтобы не делить часы дробно.
     */
    fun weightedMinutes(cal: ProductionCalendar, days: List<Date>): Long = days.sumOf { d ->
        if (byCycle) cycle.shiftMinutes * 10_000L * (if (cal.isHoliday(d)) 2 else 1)
        else cal.dayHours(d, mode == WorkMode.SIX) * 60L * 10_000L
    }

    /**
     * Оплата дней [days] по условиям [t] с одной оговоркой: [rate] это ставка в час, если она известна
     * (почасовик или смена). Без ставки часовая оплата = оклад ÷ норма часов месяца × отработанные часы.
     * Одно округление до копейки на весь кусок.
     */
    fun pay(cal: ProductionCalendar, t: JobTerms, days: List<Date>, normHours: Int, rate: Kop = Kop(0)): Kop {
        val w = weightedMinutes(cal, days)
        val minorUnits = if (rate.v > 0) rate.v else t.salary.v
        val divisor = if (rate.v > 0) 600_000L else 600_000L * maxOf(1, normHours)
        return Kop(divRound(minorUnits * w, divisor))
    }

    /** Минуты смены для вахты и суммированного учёта; null - день считается по производственному календарю. */
    val shiftMinutesOrNull: Int? get() = if (byCycle && cycle.active) cycle.shiftMinutes else null
}
