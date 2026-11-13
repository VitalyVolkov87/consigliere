package com.wolfpaw.consigliere.core

/**
 * Производственный календарь (FIN-CALENDAR).
 * Годы из [official] — по постановлениям Правительства; остальные — прогноз по ст. 112 ТК:
 * праздник, выпавший на выходной, переносится на следующий рабочий день (кроме январских).
 * Поверх — региональные праздники и правки пользователя; правки хранятся отдельно и обновлением не затираются.
 */
class ProductionCalendar(
    private val holidays: Set<Date>,
    private val workingWeekends: Set<Date>,
    val official: Set<Int>,
    private val regional: Set<Date> = emptySet(),
    /** Правки пользователя: true — рабочий, false — нерабочий. */
    val userEdits: Map<Date, Boolean> = emptyMap(),
) {
    fun isWorkday(d: Date): Boolean {
        userEdits[d]?.let { return it }
        if (d in regional) return false
        if (d in workingWeekends) return true
        if (d.y !in official && d in forecastFor(d.y)) return false
        return !d.isWeekend && d !in holidays
    }

    fun isForecast(y: Int) = y !in official

    fun withRegional(days: Set<Date>) = ProductionCalendar(holidays, workingWeekends, official, days, userEdits)
    fun withEdit(d: Date, working: Boolean) = ProductionCalendar(holidays, workingWeekends, official, regional, userEdits + (d to working))

    /** Рабочие дни месяца (по производственному календарю). */
    fun workdays(ym: YearMonth, from: Int = 1, to: Int = ym.days): Int = (from..to).count { isWorkday(ym.day(it)) }

    /**
     * Норма часов месяца при пятидневке по 40 часов: 8 × рабочие дни минус 1 час за каждый рабочий день перед
     * нерабочим праздником (ст. 95 ТК). Праздники — даты по ст. 112 ТК, даже если выпали на выходной (8 мая 2026 короткий:
     * 9 мая — праздник, суббота). Региональные праздники и правки пользователя день не сокращают.
     */
    fun normHours(ym: YearMonth): Int =
        8 * workdays(ym) - ym.dates().count { isWorkday(it) && isStatutoryHoliday(it.plusDays(1)) }

    private fun isStatutoryHoliday(d: Date) = (d.m == 1 && d.d in 1..8) || (d.m to d.d) in STATUTORY

    /** День выплаты: если выходной или праздник — ближайший рабочий день до него (FIN-PAYDAY-SHIFT). */
    fun shiftBack(d: Date): Date { var x = d; while (!isWorkday(x)) x = x.plusDays(-1); return x }

    private val forecastCache = HashMap<Int, Set<Date>>()
    private fun forecastFor(y: Int): Set<Date> = forecastCache.getOrPut(y) {
        val out = HashSet<Date>()
        (1..8).forEach { out += Date(y, 1, it) }
        for ((m, d) in listOf(2 to 23, 3 to 8, 5 to 1, 5 to 9, 6 to 12, 11 to 4)) {
            var x = Date(y, m, d)
            while (x.isWeekend || x in out) x = x.plusDays(1)
            out += x
        }
        out
    }

    companion object {
        private val STATUTORY = setOf(2 to 23, 3 to 8, 5 to 1, 5 to 9, 6 to 12, 11 to 4)

        /** Россия: 2026 и 2027 — официально, дальше — прогноз. */
        fun russia(): ProductionCalendar {
            val h = HashSet<Date>()
            fun add(vararg s: String) = s.forEach { h += Date.parse(it) }
            // 2026
            (1..9).forEach { h += Date(2026, 1, it) }
            add("2026-02-23", "2026-03-09", "2026-05-01", "2026-05-11", "2026-06-12", "2026-11-04", "2026-12-31")
            // 2027: 2 января → 5 ноября, 3 января → 31 декабря, 20 февраля (сб) — рабочая, 22 февраля — выходной
            add("2027-01-01", "2027-01-04", "2027-01-05", "2027-01-06", "2027-01-07", "2027-01-08",
                "2027-02-22", "2027-02-23", "2027-03-08", "2027-05-03", "2027-05-10", "2027-06-14",
                "2027-11-04", "2027-11-05", "2027-12-31")
            return ProductionCalendar(h, setOf(Date(2027, 2, 20)), official = setOf(2026, 2027))
        }
    }
}
