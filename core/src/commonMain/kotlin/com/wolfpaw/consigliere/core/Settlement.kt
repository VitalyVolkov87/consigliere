package com.wolfpaw.consigliere.core

/**
 * Окончание работы (задача №16, FIN-ARCHIVE): компенсация неиспользованного отпуска (ст. 127 ТК) и выходное пособие (ст. 178 ТК).
 * Здесь чистые формулы; сборка в выплату и НДФЛ по годовой базе — в [Engine].
 */
object Settle {
    /** Выходное пособие не облагается НДФЛ в пределах трёх средних месячных заработков (п. 3 ст. 217 НК); сверх — облагается. */
    const val FREE_MONTHS = 3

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

    /** Средний месячный заработок = средний дневной × 29,3. */
    fun avgMonthly(avgDaily: Kop): Kop = divRound(avgDaily * 293, 10)

    /** Сколько выходного пособия не облагается НДФЛ: [FREE_MONTHS] средних месячных заработка. */
    fun severanceFree(avgDaily: Kop): Kop = FREE_MONTHS * avgMonthly(avgDaily)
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
    /** Предел необлагаемой части выходного пособия: три средних месячных заработка. */
    val severanceLimit: Kop,
) {
    val severanceFree: Kop get() = minOf(severance, severanceLimit)
    val severanceTaxable: Kop get() = severance - severanceFree
    val gross: Kop get() = compensation + severance
}

/** Строка выплаты сверх зарплаты месяца: компенсация отпуска или выходное пособие в последней выплате. [ndfl] — налог с облагаемой части. */
data class PayExtra(val title: String, val gross: Kop, val ndfl: Kop, val key: String) {
    val net: Kop get() = gross - ndfl
}
