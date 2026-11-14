package com.wolfpaw.consigliere.core

/** Режим работы (задача №15). [key] хранится в [Job.mode]. */
enum class WorkMode(val key: String) {
    FIVE("5"), SIX("6"), SHIFT("shift"), WATCH("watch");
    companion object { fun of(key: String): WorkMode = values().firstOrNull { it.key == key } ?: FIVE }
}

/**
 * Цикл смен или вахты: [on] дней работы, [off] дней отдыха (2/2, сутки через трое — 1/3 при смене 1440 минут, вахта 15/15),
 * [start] — первый день работы цикла (null — 1 января 2026). Смена [shiftMinutes], из них ночных [nightMinutes] с надбавкой [nightBp].
 */
data class Cycle(
    val on: Int = 2, val off: Int = 2, val shiftMinutes: Int = 720,
    val nightMinutes: Int = 0, val nightBp: Int = 2000, val start: Date? = null,
)

/**
 * График работы: режим, оплата по часам и цикл. Пятидневка и шестидневка работают по производственному календарю;
 * смены и вахта — по циклу, календарь влияет только на двойную оплату праздничных смен.
 */
data class WorkSchedule(val mode: WorkMode = WorkMode.FIVE, val hourly: Boolean = false, val cycle: Cycle = Cycle()) {
    val byCycle: Boolean get() = mode == WorkMode.SHIFT || mode == WorkMode.WATCH
    /** Оплата считается по часам (а не оклад × отработанные дни / рабочие дни). */
    val paidByHours: Boolean get() = hourly || byCycle

    /** Рабочий день по графику человека. */
    fun scheduled(cal: ProductionCalendar, d: Date): Boolean = when (mode) {
        WorkMode.FIVE -> cal.isWorkday(d)
        WorkMode.SIX -> cal.isWorkday(d, true)
        else -> {
            val start = cycle.start ?: Date(2026, 1, 1)
            val n = maxOf(1, cycle.on + cycle.off).toLong()
            (((d.epochDay - start.epochDay) % n) + n) % n < cycle.on
        }
    }

    /**
     * Оплачиваемые минуты отработанных дней [days], умноженные на 10 000: смена целиком, праздничная смена ещё раз,
     * ночные минуты с надбавкой. Пятидневка и шестидневка по часам: часы дня по норме ([ProductionCalendar.dayHours]);
     * шестидневка — 40-часовая неделя: 7 часов в будни, 5 в субботу, на час меньше перед праздником.
     */
    fun weightedMinutes(cal: ProductionCalendar, days: List<Date>): Long =
        if (byCycle) days.sumOf { d ->
            cycle.shiftMinutes * 10_000L * (if (cal.isHoliday(d)) 2 else 1) + cycle.nightMinutes.toLong() * cycle.nightBp
        } else days.sumOf { cal.dayHours(it, mode == WorkMode.SIX) * 60L * 10_000L }

    /**
     * Оплата отработанных дней [days] по условиям [t]: ставка в час ([JobTerms.hourlyRate]) или, без неё, оклад ÷ норма часов
     * месяца [normHours]. Одно округление до копейки.
     */
    fun pay(cal: ProductionCalendar, t: JobTerms, days: List<Date>, normHours: Int): Kop {
        val w = weightedMinutes(cal, days)
        return if (hourly) divRound(t.hourlyRate * w, 600_000L) else divRound(t.salary * w, 600_000L * maxOf(1, normHours))
    }
}
