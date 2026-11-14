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
    val regional: Set<Date> = emptySet(),
    /** Правки пользователя: true — рабочий, false — нерабочий. */
    val userEdits: Map<Date, Boolean> = emptyMap(),
) {
    /**
     * Рабочий день; [six] — шестидневка: выходные — воскресенье и праздники ст. 112 ч. 1 ТК в любой день недели (9 мая 2026,
     * суббота, — выходной без переноса: суббота при шестидневке рабочая, 11 мая 2026 — рабочий). Праздник вне 1–8 января,
     * совпавший с воскресеньем, переносит выходной на следующий рабочий день (ст. 112 ч. 2 ТК: 8 марта 2026 → 9 марта).
     * Январские переносы постановлением (3–4 января → 9 января, 31 декабря) к шестидневке не применяются: 9 января 2026 — рабочий.
     */
    fun isWorkday(d: Date, six: Boolean = false): Boolean {
        userEdits[d]?.let { return it }
        if (d in regional) return false
        if (six) return d.dayOfWeek != 7 && !isStatutoryHoliday(d) && !sundayHolidayMovedTo(d)
        if (d in workingWeekends) return true
        if (d.y !in official && d in forecastFor(d.y)) return false
        return !(if (six) d.dayOfWeek == 7 else d.isWeekend) && d !in holidays
    }

    /**
     * Праздничный день для двойной оплаты смен (ст. 153 ТК): только нерабочие праздничные дни из ст. 112 ч. 1 ТК
     * (1–8 января, 23 февраля, 8 марта, 1 и 9 мая, 12 июня, 4 ноября) в любой день недели, региональный праздник профиля
     * и будний день, который пользователь отметил нерабочим. Выходной, перенесённый на другой день (9 января, 9 марта,
     * 11 мая, 31 декабря 2026 и т. п.), праздником не считается: смена в него оплачивается в одинарном размере.
     * Рабочая правка и рабочая суббота праздником не считаются.
     */
    fun isHoliday(d: Date): Boolean {
        userEdits[d]?.let { return !it && !d.isWeekend }
        if (d in regional) return true
        if (d in workingWeekends) return false
        return isStatutoryHoliday(d)
    }

    /** Праздничный или перенесённый выходной по календарю (для показа красным в календаре); на оплату не влияет, см. [isHoliday]. */
    fun isHolidayOff(d: Date): Boolean {
        userEdits[d]?.let { return !it && !d.isWeekend }
        if (d in regional) return true
        if (d in workingWeekends) return false
        return if (d.y in official) d in holidays else d in forecastFor(d.y)
    }

    /**
     * Часы рабочего дня по норме: при пятидневке 8, при шестидневке 40-часовой недели (ст. 91 ТК) 7 в будни и 5 в субботу;
     * перед нерабочим праздником на час меньше (ст. 95 ч. 3 ТК); в нерабочий день 0.
     */
    fun dayHours(d: Date, six: Boolean = false): Int {
        if (!isWorkday(d, six)) return 0
        val full = if (!six) 8 else if (d.dayOfWeek == 6) 5 else 7
        return full - (if (isStatutoryHoliday(d.plusDays(1))) 1 else 0)
    }

    /** Поставленное значение дня: без региональных праздников и правок пользователя. */
    fun officialWorkday(d: Date): Boolean = ProductionCalendar(holidays, workingWeekends, official).isWorkday(d)

    fun withEdits(edits: Map<Date, Boolean>) = ProductionCalendar(holidays, workingWeekends, official, regional, edits)
    fun withoutEdit(d: Date) = ProductionCalendar(holidays, workingWeekends, official, regional, userEdits - d)

    fun isForecast(y: Int) = y !in official

    fun withRegional(days: Set<Date>) = ProductionCalendar(holidays, workingWeekends, official, days, userEdits)
    fun withEdit(d: Date, working: Boolean) = ProductionCalendar(holidays, workingWeekends, official, regional, userEdits + (d to working))

    /** Рабочие дни месяца (по производственному календарю). */
    fun workdays(ym: YearMonth, from: Int = 1, to: Int = ym.days): Int = (from..to).count { isWorkday(ym.day(it)) }

    /**
     * Норма часов месяца при 40-часовой неделе: сумма часов дней по [dayHours] (при пятидневке 8 на рабочий день,
     * при шестидневке [six] 7 в будни и 5 в субботу), на час меньше перед нерабочим праздником (ст. 95 ТК). Праздники — даты
     * по ст. 112 ТК, даже если выпали на выходной (8 мая 2026 короткий: 9 мая — праздник, суббота). Региональные праздники
     * и правки пользователя день не сокращают.
     */
    fun normHours(ym: YearMonth, six: Boolean = false): Int = ym.dates().sumOf { dayHours(it, six) }

    /** Шестидневка: [d] — первый рабочий день после нерабочего праздника (не январского), совпавшего с воскресеньем. */
    private fun sundayHolidayMovedTo(d: Date): Boolean {
        var p = d.plusDays(-1)
        while (isStatutoryHoliday(p) && !(p.m == 1 && p.d in 1..8) && p.dayOfWeek != 7) p = p.plusDays(-1)
        return p.dayOfWeek == 7 && isStatutoryHoliday(p) && !(p.m == 1 && p.d in 1..8) && !isStatutoryHoliday(d)
    }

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
        /**
         * Правки пользователя, дни которых после обновления календаря поменяли поставленное значение: приложение показывает их
         * и спрашивает, оставить ли правку (экран 4.11). Сами правки обновление не затирает.
         */
        fun affectedEdits(old: ProductionCalendar, new: ProductionCalendar): List<Date> =
            old.userEdits.keys.filter { old.officialWorkday(it) != new.officialWorkday(it) }.sorted()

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
