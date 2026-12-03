package com.wolfpaw.consigliere3.core.time

import com.wolfpaw.consigliere3.core.Date
import com.wolfpaw.consigliere3.core.YearMonth

/**
 * Производственный календарь (FIN-CALENDAR).
 *
 * Годы из [official] заданы постановлениями Правительства, остальные считаются прогнозом по ст. 112 ТК:
 * нерабочий праздничный день, выпавший на выходной, переносится на следующий рабочий день. Январские каникулы
 * прогноз ставит по числам 1–8, остальные праздники - по датам ст. 112 ч. 1 ТК.
 *
 * Поверх календаря лежат три слоя, и они не смешиваются:
 * 1. поставленный календарь ([holidays], [workingWeekends], [official]) - обновляется приложением;
 * 2. региональные праздники ([regional]) - выбирает человек в настройках календаря;
 * 3. правки человека ([userEdits]) - конкретные дни «рабочий» или «нерабочий».
 *
 * Правки и региональные праздники живут отдельными полями, поэтому обновление календаря их не затирает,
 * а [affectedEdits] показывает, у каких правок после обновления поменялось поставленное значение.
 */
class ProductionCalendar(
    private val holidays: Set<Date>,
    private val workingWeekends: Set<Date>,
    val official: Set<Int>,
    val regional: Set<Date> = emptySet(),
    /** Правки человека: true - рабочий день, false - нерабочий. */
    val userEdits: Map<Date, Boolean> = emptyMap(),
) {
    /**
     * Рабочий день. [six] - шестидневка: выходной только воскресенье и нерабочие праздники ст. 112 ч. 1 ТК
     * в любой день недели, поэтому праздник в субботу не переносится (9 мая 2026, суббота, - выходной,
     * а 11 мая 2026 - рабочий). Праздник вне 1–8 января, совпавший с воскресеньем, переносит выходной
     * на следующий рабочий день (ст. 112 ч. 2 ТК: 8 марта 2026 → 9 марта). Январские переносы постановлением
     * к шестидневке не применяются: 9 января 2026 - рабочий день.
     */
    fun isWorkday(d: Date, six: Boolean = false): Boolean {
        userEdits[d]?.let { return it }
        if (d in regional) return false
        // Рабочая суббота, назначенная постановлением, остаётся рабочей и при шестидневке.
        if (d in workingWeekends) return true
        if (six) return d.dayOfWeek != 7 && !isStatutoryHoliday(d) && !sundayHolidayMovedTo(d)
        if (d.y !in official && d in forecastFor(d.y)) return false
        return !d.isWeekend && d !in holidays
    }

    /**
     * Нерабочий праздничный день для двойной оплаты (ст. 153 ТК): только дни ст. 112 ч. 1 ТК (1–8 января,
     * 23 февраля, 8 марта, 1 и 9 мая, 12 июня, 4 ноября) в любой день недели, региональный праздник
     * и будний день, который человек отметил нерабочим. Перенесённый выходной (9 января, 9 марта, 11 мая,
     * 31 декабря 2026 и подобные) праздником не считается: смена в него оплачивается в одинарном размере.
     */
    fun isHoliday(d: Date): Boolean {
        userEdits[d]?.let { return !it && !d.isWeekend }
        if (d in regional) return true
        if (d in workingWeekends) return false
        return isStatutoryHoliday(d)
    }

    /** Праздник или перенесённый выходной по календарю - для красной отметки в календаре; на оплату не влияет, см. [isHoliday]. */
    fun isHolidayOff(d: Date): Boolean {
        userEdits[d]?.let { return !it && !d.isWeekend }
        if (d in regional) return true
        if (d in workingWeekends) return false
        return if (d.y in official) d in holidays else d in forecastFor(d.y)
    }

    /**
     * Часы рабочего дня по норме 40-часовой недели: пятидневка - 8, шестидневка - 7 в будни и 5 в субботу
     * (ст. 91 ТК), перед нерабочим праздничным днём на час меньше (ст. 95 ч. 3 ТК), в нерабочий день 0.
     */
    fun dayHours(d: Date, six: Boolean = false): Int {
        if (!isWorkday(d, six)) return 0
        val full = if (!six) 8 else if (d.dayOfWeek == 6) 5 else 7
        return full - (if (isStatutoryHoliday(d.plusDays(1))) 1 else 0)
    }

    /** Поставленное значение дня: без региональных праздников и правок человека. */
    fun officialWorkday(d: Date): Boolean = ProductionCalendar(holidays, workingWeekends, official).isWorkday(d)

    fun isForecast(y: Int) = y !in official

    fun withRegional(days: Set<Date>) = ProductionCalendar(holidays, workingWeekends, official, days, userEdits)

    fun withEdit(d: Date, working: Boolean) = ProductionCalendar(holidays, workingWeekends, official, regional, userEdits + (d to working))

    fun withEdits(edits: Map<Date, Boolean>) = ProductionCalendar(holidays, workingWeekends, official, regional, edits)

    fun withoutEdit(d: Date) = ProductionCalendar(holidays, workingWeekends, official, regional, userEdits - d)

    /** Рабочие дни месяца с [from] по [to] включительно. */
    fun workdays(ym: YearMonth, from: Int = 1, to: Int = ym.days, six: Boolean = false): Int =
        (from..to).count { isWorkday(ym.day(it), six) }

    /**
     * Норма часов месяца: сумма часов дней по [dayHours] - 8 на рабочий день при пятидневке, 7 в будни и 5 в субботу
     * при шестидневке, на час меньше перед нерабочим праздничным днём. Праздники ст. 112 ТК сокращают день,
     * даже если выпали на выходной (8 мая 2026 короткий: 9 мая - праздник, суббота). Региональные праздники
     * и правки человека день не сокращают.
     */
    fun normHours(ym: YearMonth, six: Boolean = false): Int = (1..ym.days).sumOf { dayHours(ym.day(it), six) }

    /**
     * День выплаты (FIN-PAYDAY-SHIFT): если день [d] - выходной или праздник, выплата приходит в рабочий день
     * до него. Перенос включён по умолчанию (настройка [JobTerms][com.wolfpaw.consigliere3.core.model.JobTerms.shiftPayday]).
     * Календарь не может состоять из одних нерабочих дней, но защита от зацикливания нужна: больше 400 дней
     * подряд выплата не ищется, вместо тихого зависания приходит ошибка.
     */
    fun shiftBack(d: Date): Date {
        var x = d
        var guard = 0
        while (!isWorkday(x)) {
            x = x.plusDays(-1)
            guard++
            require(guard <= 400) { "не нашёлся рабочий день до $d: в календаре больше года нерабочих дней подряд" }
        }
        return x
    }

    private val forecastCache = HashMap<Int, Set<Date>>()

    /** Прогноз по ст. 112 ТК для года [y]: 1–8 января и каждый праздник ст. 112 ч. 1 ТК на своём рабочем месте. */
    private fun forecastFor(y: Int): Set<Date> = forecastCache.getOrPut(y) {
        val out = HashSet<Date>()
        (1..8).forEach { out += Date(y, 1, it) }
        for ((m, d) in STATUTORY) {
            var x = Date(y, m, d)
            while (x.isWeekend || x in out) x = x.plusDays(1)
            out += x
        }
        out
    }

    private fun isStatutoryHoliday(d: Date) = (d.m == 1 && d.d in 1..8) || (d.m to d.d) in STATUTORY

    /**
     * Шестидневка: [d] - первый рабочий день после нерабочего праздника (не январского), совпавшего с воскресеньем.
     * Такой праздник переносит выходной вперёд, и первый рабочий день после него - выходной.
     */
    private fun sundayHolidayMovedTo(d: Date): Boolean {
        if (isStatutoryHoliday(d)) return false
        var p = d.plusDays(-1)
        while (isStatutoryHoliday(p) && !(p.m == 1 && p.d in 1..8) && p.dayOfWeek != 7) p = p.plusDays(-1)
        return p.dayOfWeek == 7 && isStatutoryHoliday(p) && !(p.m == 1 && p.d in 1..8)
    }

    companion object {
        /**
         * Правки человека, у которых после обновления календаря поменялось поставленное значение: приложение
         * показывает их и спрашивает, оставить ли правку. Сами правки обновление не затирает.
         */
        fun affectedEdits(old: ProductionCalendar, new: ProductionCalendar): List<Date> =
            old.userEdits.keys.filter { old.officialWorkday(it) != new.officialWorkday(it) }.sorted()

        /** Нерабочие праздничные дни ст. 112 ч. 1 ТК: месяц и число. */
        private val STATUTORY = setOf(2 to 23, 3 to 8, 5 to 1, 5 to 9, 6 to 12, 11 to 4)

        /**
         * Календарь России: 2026 и 2027 - по постановлениям Правительства, дальше - прогноз.
         *
         * 2026: каникулы 1–11 января (переносы 3 января на 9 января и 4 января на 31 декабря), 23 февраля,
         * 9 марта, 1 и 11 мая, 12 июня, 4 ноября, 31 декабря.
         * 2027: 2 января перенесено на 5 ноября, 3 января - на 31 декабря; 20 февраля (суббота) - рабочий день,
         * 22 февраля - выходной.
         */
        fun russia(): ProductionCalendar {
            val h = HashSet<Date>()
            fun add(vararg s: String) = s.forEach { h += Date.parse(it) }
            // 2026
            (1..9).forEach { h += Date(2026, 1, it) }
            add("2026-02-23", "2026-03-09", "2026-05-01", "2026-05-11", "2026-06-12", "2026-11-04", "2026-12-31")
            // 2027: 2 января → 5 ноября, 3 января → 31 декабря, 20 февраля (сб) - рабочая, 22 февраля - выходной
            add(
                "2027-01-01", "2027-01-04", "2027-01-05", "2027-01-06", "2027-01-07", "2027-01-08",
                "2027-02-22", "2027-02-23", "2027-03-08", "2027-05-03", "2027-05-10", "2027-06-14",
                "2027-11-04", "2027-11-05", "2027-12-31",
            )
            return ProductionCalendar(h, setOf(Date(2027, 2, 20)), official = setOf(2026, 2027))
        }
    }
}
