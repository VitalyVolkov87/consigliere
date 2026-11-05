package com.wolfpaw.consigliere.claude.core.income

import com.wolfpaw.consigliere.claude.core.Date

/**
 * Производственный календарь: праздники и рабочие субботы.
 * Для лет, которые есть в списке праздников, действует список (с переносами выходных).
 * Для остальных — стандартные нерабочие праздники России без переносов.
 */
class WorkCalendar(holidays: Collection<Date>, workSaturdays: Collection<Date> = emptyList()) {
    val holidays: Set<Date> = holidays.toSet()
    val workSaturdays: Set<Date> = workSaturdays.toSet()
    private val listedYears = this.holidays.map { it.year }.toSet()

    fun isHoliday(d: Date): Boolean {
        if (d.year in listedYears) return d in holidays
        val md = d.month * 100 + d.day
        return md in 101..108 || md == 223 || md == 308 || md == 501 || md == 509 || md == 612 || md == 1104
    }

    /** Рабочий день пятидневки. */
    fun isWork(d: Date): Boolean = d in workSaturdays || (d.dayOfWeek <= 5 && !isHoliday(d))

    /** Выплата в выходной или праздник переносится на предыдущий рабочий день. */
    fun lastWorkOnOrBefore(d: Date): Date {
        var x = d
        var i = 0
        while (!isWork(x) && i < 20) { x = x.minusDays(1); i++ }
        return x
    }

    override fun equals(other: Any?) = other is WorkCalendar && other.holidays == holidays && other.workSaturdays == workSaturdays
    override fun hashCode() = holidays.hashCode() * 31 + workSaturdays.hashCode()

    companion object {
        /** Официальные производственные календари России 2026–2029 (с переносами). */
        val RUSSIA = WorkCalendar(
            listOf(
                "2026-01-01", "2026-01-02", "2026-01-05", "2026-01-06", "2026-01-07", "2026-01-08", "2026-01-09", "2026-02-23", "2026-03-09",
                "2026-05-01", "2026-05-11", "2026-06-12", "2026-11-04", "2026-12-31",
                "2027-01-01", "2027-01-04", "2027-01-05", "2027-01-06", "2027-01-07", "2027-01-08", "2027-02-22", "2027-02-23", "2027-03-08",
                "2027-05-03", "2027-05-10", "2027-06-14", "2027-11-04", "2027-11-05", "2027-12-31",
                "2028-01-03", "2028-01-04", "2028-01-05", "2028-01-06", "2028-01-07", "2028-02-23", "2028-03-08", "2028-05-01", "2028-05-09",
                "2028-06-12", "2028-11-06",
                "2029-01-01", "2029-01-02", "2029-01-03", "2029-01-04", "2029-01-05", "2029-01-08", "2029-02-23", "2029-03-08", "2029-05-01",
                "2029-05-09", "2029-06-12", "2029-11-05",
            ).map(Date::parse),
            listOf(Date.parse("2027-02-20")),
        )
    }
}
