package com.wolfpaw.consigliere.core

/**
 * Окончание работы (задача №16, FIN-ARCHIVE): компенсация неиспользованного отпуска (ст. 127 ТК) и выходное пособие (ст. 178 ТК).
 * Здесь чистые формулы; сборка в выплату и НДФЛ по годовой базе — в [Engine].
 */
object Settle {
    /**
     * Выходное пособие не облагается НДФЛ в пределах трёх средних месячных заработков, в районах Крайнего Севера и приравненных
     * местностях шести (абз. 7 п. 1 ст. 217 НК, с 2025 г.); сверх — облагается.
     */
    fun freeMonths(farNorth: Boolean): Int = if (farNorth) 6 else 3

    /** Делитель среднего месячного заработка по ПП № 1540: календарных дней в расчётном периоде и дней в месяце (30,4). */
    private const val PERIOD_DAYS = 730L

    /** Дата через [n] полных месяцев после [d]; если в том месяце нет такого дня — его последний день. */
    fun addMonths(d: Date, n: Int): Date {
        val total = d.y * 12 + (d.m - 1) + n
        val y = total / 12
        val m = total % 12 + 1
        return Date(y, m, minOf(d.d, Date.daysIn(y, m)))
    }

    /**
     * Отработанные месяцы с [from] по [to] включительно (п. 35 Правил об очередных и дополнительных отпусках, 1930): полные месяцы,
     * излишек меньше половины месяца отбрасывается, излишек в половину месяца и больше считается полным месяцем.
     * Месяц считается от числа начала: с 15 января по 14 февраля полный месяц.
     */
    fun workedMonths(from: Date, to: Date): Int {
        if (to < from) return 0
        var n = 0
        while (addMonths(from, n + 1).plusDays(-1) <= to) n++
        val a = addMonths(from, n)
        val surplus = to.epochDay - a.epochDay + 1
        val length = addMonths(from, n + 1).epochDay - a.epochDay
        return if (surplus * 2 >= length) n + 1 else n
    }

    /** Неиспользованные дни отпуска в сотых долях дня: [daysYear] в год за [months] месяцев минус [used] дней. Меньше нуля не бывает. */
    fun unusedHundredths(daysYear: Int, months: Int, used: Int): Long =
        maxOf(0L, divRound(daysYear * 100L * months, 12) - used * 100L)

    /** Компенсация: средний дневной заработок × дни (в сотых долях), до копейки. */
    fun compensation(avgDaily: Kop, hundredths: Long): Kop = divRound(avgDaily * hundredths, 100)

    /** Дней расчётного периода для предела: 730 минус исключаемые (больничные и отпуска без сохранения), не меньше одного. */
    fun limitDays(excluded: Int): Long = maxOf(1L, PERIOD_DAYS - excluded)

    /**
     * Предел необлагаемой части выходного пособия: [months] средних месячных заработков по правилам ПП № 1540. Средний месячный =
     * заработок за два года [counted] (с предельными базами, как в FIN-SICK) ÷ [days] × 30,4, но не меньше МРОТ [mrot].
     * Одно округление до копейки на всю сумму: 1 000 000 за два года ÷ 730 × 30,4 × 3 = 124 931,51.
     */
    fun severanceLimit(counted: Kop, days: Long, mrot: Kop, months: Int): Kop =
        maxOf(divRound(counted * 304L * months, 10L * days), mrot * months)

    /** Номер рабочего года (с 0) дня [d] у работающего с [start]: год считается от даты начала работы. */
    fun workYear(start: Date, d: Date): Int {
        var k = d.y - start.y
        if (k > 0 && addMonths(start, 12 * k) > d) k--
        return maxOf(0, k)
    }

    /**
     * Дни отпуска без сохранения заработной платы сверх 14 в каждом рабочем году (ст. 121 ТК): в стаж для отпуска они не входят.
     * Считаются дни с [start] по [end] включительно, пересечения периодов не задваиваются.
     */
    fun unpaidExcess(start: Date, end: Date, unpaid: List<UnpaidLeave>): Int {
        val days = HashSet<Long>()
        for (u in unpaid) for (e in maxOf(u.start.epochDay, start.epochDay)..minOf(u.end.epochDay, end.epochDay)) days += e
        return days.groupBy { workYear(start, Date.fromEpochDay(it)) }.values.sumOf { maxOf(0, it.size - 14) }
    }
}

/** Расчёт при окончании работы [lastDay]: средний заработок, компенсация отпуска, выходное пособие и его необлагаемая часть. */
data class Settlement(
    val lastDay: Date,
    val avgDaily: Kop,
    val avgBasis: Engine.AvgBasis,
    /** Отработанные месяцы с «Работаю с» по последний день (с округлением излишка), 0 — «Работаю с» не указано. */
    val months: Int,
    /** Положенные за эти месяцы дни отпуска и использованные (в приложении и введённые до начала учёта), в сотых долях дня. */
    val earnedHundredths: Long,
    val usedDays: Int,
    val unusedHundredths: Long,
    val compensation: Kop,
    val severance: Kop,
    /** Предел необлагаемой части выходного пособия: [freeMonths] средних месячных заработков по ПП № 1540. */
    val severanceLimit: Kop,
    /** Сколько средних месячных не облагается: 3, в районе Крайнего Севера или приравненном 6. */
    val freeMonths: Int = 3,
    /** Средний месячный заработок по ПП № 1540 (за один месяц, для показа): за два года до года окончания ÷ (730 − исключаемые дни) × 30,4, не меньше МРОТ. */
    val limitMonthly: Kop = 0,
    /**
     * Выходное пособие по среднему (п. 9 и 13 ПП № 922): [severanceAvg] — средний заработок за отработанный рабочий день или, при вахте и
     * сменах (суммированный учёт), за час ([severanceByHours]); [severanceDays] — рабочих дней пособия, [severanceMinutes] — их минуты по графику.
     */
    val severanceAvg: Kop = 0,
    val severanceByHours: Boolean = false,
    val severanceDays: Int = 0,
    val severanceMinutes: Long = 0,
    /** Дни без сохранения сверх 14 в рабочем году, не вошедшие в стаж для компенсации (ст. 121 ТК). */
    val unpaidExcess: Int = 0,
) {
    val severanceFree: Kop get() = minOf(severance, severanceLimit)
    val severanceTaxable: Kop get() = severance - severanceFree
    val gross: Kop get() = compensation + severance
}

/** Строка выплаты сверх зарплаты месяца: компенсация отпуска или выходное пособие в последней выплате. [ndfl] — налог с облагаемой части. */
data class PayExtra(val title: String, val gross: Kop, val ndfl: Kop, val key: String) {
    val net: Kop get() = gross - ndfl
}
