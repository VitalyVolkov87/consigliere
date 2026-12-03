package com.wolfpaw.consigliere3.core.payroll

import com.wolfpaw.consigliere3.core.Date
import com.wolfpaw.consigliere3.core.Kop
import com.wolfpaw.consigliere3.core.divRound
import com.wolfpaw.consigliere3.core.model.Bp
import com.wolfpaw.consigliere3.core.model.Job
import com.wolfpaw.consigliere3.core.model.Overtime
import com.wolfpaw.consigliere3.core.model.SickLeave
import com.wolfpaw.consigliere3.core.model.UnpaidLeave
import com.wolfpaw.consigliere3.core.model.Vacation
import com.wolfpaw.consigliere3.core.pct
import com.wolfpaw.consigliere3.core.rub
import com.wolfpaw.consigliere3.core.time.ProductionCalendar

/*
 * Отметки календаря человека: отпуск, больничный, отпуск без сохранения, сверхурочные (FIN-SALARY, FIN-VACATION-PAY,
 * FIN-SICK, FIN-OVERTIME). Здесь чистые формулы и операции над отметками; сборка в расчётный листок и выплаты -
 * в [Payroll] и [PayrollBook].
 */

/** Календарные дни периода включительно. */
val SickLeave.days: Int get() = (end.epochDay - start.epochDay + 1).toInt()

fun SickLeave.contains(d: Date): Boolean = d >= start && d <= end

fun Vacation.contains(d: Date): Boolean = d >= start && d <= end

val Vacation.calendarDays: Int get() = (end.epochDay - start.epochDay + 1).toInt()

/**
 * Оплачиваемые дни отпуска: календарные дни без нерабочих праздничных дней внутри (ст. 112 и 120 ТК).
 * Отпуск 1–14 мая 2026 года содержит 1 мая и 9 мая, поэтому оплачивается за 12 дней, а не за 14.
 * Перенесённый выходной праздником не считается: 11 мая 2026 года праздник не уменьшает число дней.
 */
fun Vacation.paidDays(cal: ProductionCalendar): Int =
    (0 until calendarDays).count { !cal.isHoliday(start.plusDays(it.toLong())) }

fun UnpaidLeave.contains(d: Date): Boolean = d >= start && d <= end

/**
 * Оплата сверхурочных за один день (ст. 152 ТК): первые 2 часа не меньше 1,5 часовой ставки, дальше 2 ставки.
 * Часовая ставка = оклад ÷ норма часов месяца. Формула в минутах, без дробей:
 * оклад / норма × (1,5 × первые минуты + 2 × остальные) / 60 = оклад × (3 × первые + 4 × остальные) / (норма × 120).
 */
fun overtimePay(salary: Kop, minutes: Int, normHours: Int): Kop {
    if (minutes <= 0 || normHours <= 0) return Kop(0)
    val first = minOf(minutes, 120)
    val rest = minutes - first
    return Kop(divRound(salary.v * (3L * first + 4L * rest), normHours * 120L))
}

/** Что отметить в календаре: больничный или отпуск без сохранения. */
enum class DayMark { SICK, UNPAID }

private typealias Span = Pair<Date, Date>

/** Вырезать дни [start]–[end] из списка периодов: задетый период делится на оставшиеся куски. */
private fun cutSpans(spans: List<Span>, start: Date, end: Date): List<Span> = spans.flatMap { (a, b) ->
    when {
        b < start || a > end -> listOf(a to b)
        else -> listOfNotNull(if (a < start) a to start.plusDays(-1) else null, if (b > end) end.plusDays(1) to b else null)
    }
}

/** Склеить пересекающиеся и соседние периоды: продление больничного на следующий день - тот же больничный. */
private fun mergeSpans(spans: List<Span>): List<Span> {
    val out = ArrayList<Span>()
    for (s in spans.sortedBy { it.first }) {
        val last = out.lastOrNull()
        if (last != null && s.first <= last.second.plusDays(1)) out[out.lastIndex] = last.first to maxOf(last.second, s.second)
        else out += s
    }
    return out
}

private fun Job.sickSpans(): List<Span> = sick.map { it.start to it.end }

private fun Job.unpaidSpans(): List<Span> = unpaid.map { it.start to it.end }

/** Очистить дни [start]–[end]: больничный, «без сохранения» и сверхурочные в них пропадают. */
fun Job.cleared(start: Date, end: Date): Job = copy(
    sick = cutSpans(sickSpans(), start, end).map { SickLeave(it.first, it.second) },
    unpaid = cutSpans(unpaidSpans(), start, end).map { UnpaidLeave(it.first, it.second) },
    overtime = overtime.filter { it.date < start || it.date > end },
)

/**
 * Отметить дни [start]–[end] как больничный или отпуск без сохранения. Прежние отметки на этих днях
 * заменяются, соседние периоды одного вида склеиваются.
 */
fun Job.marked(mark: DayMark, start: Date, end: Date): Job {
    val c = cleared(start, end)
    return when (mark) {
        DayMark.SICK -> c.copy(sick = mergeSpans(c.sickSpans() + (start to end)).map { SickLeave(it.first, it.second) })
        DayMark.UNPAID -> c.copy(unpaid = mergeSpans(c.unpaidSpans() + (start to end)).map { UnpaidLeave(it.first, it.second) })
    }
}

/** Сверхурочные на день [date]: [minutes] минут; 0 - убрать. День освобождается от больничного и «без сохранения». */
fun Job.withOvertime(date: Date, minutes: Int): Job {
    val c = cleared(date, date)
    return if (minutes > 0) c.copy(overtime = (c.overtime + Overtime(date, minutes)).sortedBy { it.date }) else c
}

/**
 * Константы пособия по временной нетрудоспособности (ФЗ № 255-ФЗ, ст. 7 и 14) и предельные величины баз.
 */
object SickRules {
    /**
     * Предельная величина базы для начисления взносов и пособий за год: 2022 - 1 032 000, 2023 - 1 917 000,
     * 2024 - 2 225 000, 2025 - 2 759 000, 2026 - 2 979 000. Для неизвестного будущего года берётся последняя
     * известная база, для более раннего года - самая ранняя.
     */
    val LIMIT: Map<Int, Kop> = mapOf(
        2022 to rub(1_032_000),
        2023 to rub(1_917_000),
        2024 to rub(2_225_000),
        2025 to rub(2_759_000),
        2026 to rub(2_979_000),
    )

    /** МРОТ с 1 января года: 2024 - 19 242, 2025 - 22 440, 2026 - 27 093. */
    val MROT: Map<Int, Kop> = mapOf(2024 to rub(19_242), 2025 to rub(22_440), 2026 to rub(27_093))

    /** Расчётный период - два календарных года, делитель - 730 дней (ст. 14 ч. 3). */
    const val PERIOD_DAYS = 730L

    /** Первые три дня больничного оплачивает работодатель, дальше - СФР (ст. 3 ч. 1). */
    const val EMPLOYER_DAYS = 3

    /** Стаж меньше 6 месяцев: за день не больше МРОТ за полный месяц (ст. 7 ч. 6). */
    const val SHORT_SENIORITY_MONTHS = 6

    private fun valueFor(table: Map<Int, Kop>, y: Int): Kop =
        table[y] ?: table.entries.filter { it.key <= y }.maxByOrNull { it.key }?.value
            ?: table.entries.minByOrNull { it.key }?.value ?: Kop(0)

    fun limit(y: Int): Kop = valueFor(LIMIT, y)

    fun mrot(y: Int): Kop = valueFor(MROT, y)

    fun limitKnown(y: Int): Boolean = y in LIMIT

    fun mrotKnown(y: Int): Boolean = y in MROT

    /**
     * Процент пособия по страховому стажу (ст. 7 ч. 1): до 5 лет - 60%, от 5 до 8 - 80%, от 8 лет - 100%.
     * Стаж не указан - 60%: доход не завышается, в интерфейсе об этом сказано.
     */
    fun pctBp(months: Int?): Int {
        val years = (months ?: 0) / 12
        return when {
            years >= 8 -> 10_000
            years >= 5 -> 8_000
            else -> 6_000
        }
    }

    /**
     * Минимальный средний дневной заработок: МРОТ на день начала болезни × 24 ÷ 730, с районным коэффициентом
     * (он умножает минимум), округление до копейки.
     */
    fun minDaily(mrot: Kop, districtBp: Bp): Kop =
        Kop(divRound(mrot.v * 24 * (10_000L + districtBp.v), PERIOD_DAYS * 10_000L))
}

/** Заработок одного календарного года расчётного периода: сколько, предельная база, откуда взято. */
data class SickYear(val year: Int, val earned: Kop, val limit: Kop, val manual: Boolean, val months: Int) {
    /** Учитывается не больше предельной базы. */
    val counted: Kop get() = Kop(minOf(earned.v, limit.v))
}

/** Пособие по больничному: расчёт и две выплаты (работодатель и СФР), каждая со своим НДФЛ. */
data class SickPay(
    val leave: SickLeave,
    val years: List<SickYear>,
    /** Средний дневной заработок по заработку за два года, до сравнения с минимумом. */
    val avgDaily: Kop,
    val minDaily: Kop,
    /** Средний дневной после сравнения: большее из [avgDaily] и [minDaily]. */
    val baseDaily: Kop,
    val pctBp: Int,
    /** Пособие за один день = [baseDaily] × [pctBp]. */
    val daily: Kop,
    val employerDays: Int,
    val sfrDays: Int,
    val employerGross: Kop,
    val employerNdfl: Kop,
    val employerDate: Date,
    val sfrGross: Kop,
    val sfrNdfl: Kop,
    val sfrDate: Date,
    /** Пособие ограничено МРОТ за месяц из-за стажа меньше 6 месяцев. */
    val capped: Boolean = false,
) {
    val usedMin: Boolean get() = minDaily > avgDaily
    val employerNet: Kop get() = employerGross - employerNdfl
    val sfrNet: Kop get() = sfrGross - sfrNdfl
    val gross: Kop get() = employerGross + sfrGross
    val net: Kop get() = employerNet + sfrNet
}

object Sick {
    /**
     * Пособие за больничный [leave] по 255-ФЗ. [years] - заработок за два календарных года перед годом болезни,
     * [districtBp] - районный коэффициент на день начала болезни (умножает только минимум; к самому пособию
     * сверх среднего районный коэффициент и северная надбавка не добавляются), [seniorityMonths] - страховой стаж
     * в месяцах (null - не указан, значит 60%). НДФЛ части работодателя считается здесь с нулевой базы;
     * [PayrollBook] пересчитывает его по накопленной базе года, часть СФР всегда 13% с выплаты.
     */
    fun pay(leave: SickLeave, years: List<SickYear>, districtBp: Bp, seniorityMonths: Int?, employerDate: Date, sfrDate: Date): SickPay {
        val avg = Kop(divRound(years.sumOf { it.counted.v }, SickRules.PERIOD_DAYS))
        val min = SickRules.minDaily(SickRules.mrot(leave.start.y), districtBp)
        val base = maxOf(avg, min)
        val ratio = SickRules.pctBp(seniorityMonths)
        val daily = pct(base, ratio)
        val employerDays = minOf(leave.days, SickRules.EMPLOYER_DAYS)
        val sfrDays = leave.days - employerDays
        // Стаж меньше 6 месяцев: за каждый день не больше МРОТ с районным коэффициентом, делённого на дни его месяца.
        val monthCap = if (seniorityMonths != null && seniorityMonths < SickRules.SHORT_SENIORITY_MONTHS) {
            Kop(divRound(SickRules.mrot(leave.start.y).v * (10_000L + districtBp.v), 10_000L))
        } else {
            null
        }
        val amounts = (0 until leave.days).map { i ->
            val d = leave.start.plusDays(i.toLong())
            if (monthCap == null) daily else minOf(daily, Kop(divRound(monthCap.v, d.ym.days.toLong())))
        }
        val employer = Kop(amounts.take(employerDays).sumOf { it.v })
        val sfr = Kop(amounts.drop(employerDays).sumOf { it.v })
        return SickPay(
            leave = leave, years = years, avgDaily = avg, minDaily = min, baseDaily = base, pctBp = ratio, daily = daily,
            employerDays = employerDays, sfrDays = sfrDays, employerGross = employer, employerNdfl = Ndfl.tax(Kop(0), employer, Ndfl.MAIN),
            employerDate = employerDate, sfrGross = sfr, sfrNdfl = Ndfl.sfr(sfr), sfrDate = sfrDate,
            capped = amounts.any { it < daily },
        )
    }
}
