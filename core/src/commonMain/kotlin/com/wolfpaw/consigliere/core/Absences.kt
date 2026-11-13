package com.wolfpaw.consigliere.core

/**
 * Задача №3: больничный, отпуск без сохранения, сверхурочные (FIN-SALARY). Отдельных правил FIN-* для больничного
 * и сверхурочных в spec.md пока нет: тим-лид решает, добавлять ли (см. описание PR).
 * Здесь данные календаря человека и чистые формулы; сборка в зарплату и выплаты — в [Payroll] и [Engine].
 */

/** Больничный: календарные дни с [start] по [end] включительно. */
data class SickLeave(val start: Date, val end: Date) {
    fun contains(d: Date) = d >= start && d <= end
    val days: Int get() = (end.epochDay - start.epochDay + 1).toInt()
}

/** Отпуск без сохранения заработной платы: календарные дни с [start] по [end] включительно. */
data class UnpaidLeave(val start: Date, val end: Date) {
    fun contains(d: Date) = d >= start && d <= end
}

/** Сверхурочная работа в день [date]: [minutes] минут сверх нормы. */
data class Overtime(val date: Date, val minutes: Int)

/**
 * Оплата сверхурочных за один день (ст. 152 ТК): первые 2 часа не меньше 1,5 часовой ставки, дальше 2 ставки.
 * Часовая ставка = оклад ÷ норма часов месяца ([normHours]). Формула в минутах без дробей:
 * оклад / норма × (1,5 × первые минуты + 2 × остальные) / 60 = оклад × (3 × первые + 4 × остальные) / (норма × 120).
 */
fun overtimePay(salary: Kop, minutes: Int, normHours: Int): Kop {
    if (minutes <= 0 || normHours <= 0) return 0
    val first = minOf(minutes, 120)
    val rest = minutes - first
    return divRound(salary * (3L * first + 4L * rest), normHours * 120L)
}

/** Что отметить в календаре: больничный или отпуск без сохранения. */
enum class DayMark { SICK, UNPAID }

private typealias Span = Pair<Date, Date>

/** Вырезать дни [start]–[end] из списка периодов: период, задетый вырезом, делится на оставшиеся куски. */
private fun cutSpans(spans: List<Span>, start: Date, end: Date): List<Span> = spans.flatMap { (a, b) ->
    when {
        b < start || a > end -> listOf(a to b)
        else -> listOfNotNull(if (a < start) a to start.plusDays(-1) else null, if (b > end) end.plusDays(1) to b else null)
    }
}

/** Склеить пересекающиеся и соседние периоды: продление больничного на следующий день — тот же больничный. */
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

/** Очистить дни [start]–[end]: больничный, без сохранения и сверхурочные в них пропадают. */
fun Job.cleared(start: Date, end: Date): Job = copy(
    sick = cutSpans(sickSpans(), start, end).map { SickLeave(it.first, it.second) },
    unpaid = cutSpans(unpaidSpans(), start, end).map { UnpaidLeave(it.first, it.second) },
    overtime = overtime.filter { it.date < start || it.date > end },
)

/**
 * Отметить дни [start]–[end] как больничный или без сохранения. Прежние отметки на этих днях заменяются,
 * соседние периоды одного вида склеиваются.
 */
fun Job.marked(mark: DayMark, start: Date, end: Date): Job {
    val c = cleared(start, end)
    return when (mark) {
        DayMark.SICK -> c.copy(sick = mergeSpans(c.sickSpans() + (start to end)).map { SickLeave(it.first, it.second) })
        DayMark.UNPAID -> c.copy(unpaid = mergeSpans(c.unpaidSpans() + (start to end)).map { UnpaidLeave(it.first, it.second) })
    }
}

/** Сверхурочные на день [date]: [minutes] минут; 0 — убрать. День освобождается от больничного и «без сохранения». */
fun Job.withOvertime(date: Date, minutes: Int): Job {
    val c = cleared(date, date)
    return if (minutes > 0) c.copy(overtime = (c.overtime + Overtime(date, minutes)).sortedBy { it.date }) else c
}

/**
 * Пособие по больничному (ФЗ № 255-ФЗ от 29.12.2006 «Об обязательном социальном страховании на случай временной
 * нетрудоспособности и в связи с материнством», ст. 7 и 14) и константы расчёта.
 */
object SickRules {
    /**
     * Предельная величина базы для начисления взносов и пособий за год (ст. 14 ч. 3.2, постановления Правительства РФ):
     * 2022 — 1 032 000 (ФСС, от 16.11.2021 № 1951), 2023 — 1 917 000 (единая, от 25.11.2022 № 2143),
     * 2024 — 2 225 000 (от 10.11.2023 № 1883), 2025 — 2 759 000 (от 31.10.2024 № 1457), 2026 — 2 979 000 (от 31.10.2025 № 1705).
     * Источники: kontur.ru/articles/4261 (2024–2026), buh.ru/news/uchet_nalogi/158995 (2023) и /137298 (2022), проверено 13.11.2026.
     * Для 2022 взята база ФСС, а не пенсионная 1 565 000: пособия считаются по базе на случай нетрудоспособности.
     */
    val LIMIT: Map<Int, Kop> = mapOf(2022 to rub(1_032_000), 2023 to rub(1_917_000), 2024 to rub(2_225_000), 2025 to rub(2_759_000), 2026 to rub(2_979_000))

    /**
     * МРОТ с 1 января года: 2024 — 19 242, 2025 — 22 440, 2026 — 27 093 (федеральные законы о МРОТ на год;
     * 2026 сверен по kontur.ru/articles/4261, 13.11.2026).
     */
    val MROT: Map<Int, Kop> = mapOf(2024 to rub(19_242), 2025 to rub(22_440), 2026 to rub(27_093))

    /** Расчётный период — два календарных года, делитель — 730 дней (ст. 14 ч. 3). */
    const val PERIOD_DAYS = 730L

    /** Первые три дня больничного оплачивает работодатель, дальше — СФР (ст. 3 ч. 1). */
    const val EMPLOYER_DAYS = 3

    /** Значение на год [y]: известное; для неизвестного будущего года — последнее известное (прогноз), для более раннего — самое раннее. */
    private fun valueFor(table: Map<Int, Kop>, y: Int): Kop =
        table[y] ?: table.entries.filter { it.key <= y }.maxByOrNull { it.key }?.value ?: table.entries.minByOrNull { it.key }?.value ?: 0L

    fun limit(y: Int): Kop = valueFor(LIMIT, y)
    fun mrot(y: Int): Kop = valueFor(MROT, y)
    fun limitKnown(y: Int): Boolean = y in LIMIT
    fun mrotKnown(y: Int): Boolean = y in MROT

    /**
     * Процент пособия по страховому стажу в месяцах (ст. 7 ч. 1), в базисных пунктах: до 5 лет — 60%, от 5 до 8 — 80%, от 8 — 100%.
     * Стаж не указан — 60% (осторожно: доход не завышается; в интерфейсе об этом сказано).
     */
    fun pctBp(months: Int?): Int {
        val years = (months ?: 0) / 12
        return when { years >= 8 -> 10_000; years >= 5 -> 8_000; else -> 6_000 }
    }

    /** Стаж меньше 6 месяцев: пособие не больше МРОТ за полный календарный месяц (ст. 7 ч. 6), с районным коэффициентом. */
    const val SHORT_SENIORITY_MONTHS = 6

    /**
     * Минимальный средний дневной заработок: МРОТ на день начала болезни × 24 ÷ 730 (ст. 14 ч. 1.1),
     * с районным коэффициентом (он умножает минимум), округление до копейки.
     */
    fun minDaily(mrot: Kop, districtBp: Int): Kop = divRound(mrot * 24 * (10_000L + districtBp), PERIOD_DAYS * 10_000L)
}

/** Заработок за один календарный год расчётного периода: сколько, откуда и какая предельная база. */
data class SickYear(val year: Int, val earned: Kop, val limit: Kop, val manual: Boolean, val months: Int) {
    /** Учитывается не больше предельной базы. */
    val counted: Kop get() = minOf(earned, limit)
}

/** Пособие по больничному: расчёт и две выплаты (работодатель и СФР), каждая с НДФЛ 13%. */
data class SickPay(
    val leave: SickLeave,
    val years: List<SickYear>,
    /** Средний дневной заработок по заработку за 2 года, до сравнения с минимумом. */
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
     * Пособие за больничный [leave]. [years] — заработок за два календарных года перед годом болезни;
     * [districtBp] — районный коэффициент на день начала болезни (умножает только минимум); [seniorityMonths] — страховой стаж в месяцах (null — не указан);
     * [employerDate] и [sfrDate] — даты выплат (считает [Engine]). Районный коэффициент к самому пособию сверх среднего не применяется,
     * северная надбавка — тоже. НДФЛ: часть работодателя здесь с нулевой базы ([Engine] пересчитывает по накопленной), часть СФР — 13% с выплаты в целых рублях.
     */
    fun pay(leave: SickLeave, years: List<SickYear>, districtBp: Int, seniorityMonths: Int?, employerDate: Date, sfrDate: Date): SickPay {
        val avg = divRound(years.sumOf { it.counted }, SickRules.PERIOD_DAYS)
        val min = SickRules.minDaily(SickRules.mrot(leave.start.y), districtBp)
        val base = maxOf(avg, min)
        val pctBp = SickRules.pctBp(seniorityMonths)
        val daily = pct(base, pctBp)
        val employerDays = minOf(leave.days, SickRules.EMPLOYER_DAYS)
        val sfrDays = leave.days - employerDays
        // Стаж меньше 6 месяцев: за каждый день не больше МРОТ с районным коэффициентом ÷ дни его месяца.
        val monthCap = if (seniorityMonths != null && seniorityMonths < SickRules.SHORT_SENIORITY_MONTHS)
            divRound(SickRules.mrot(leave.start.y) * (10_000L + districtBp), 10_000L) else null
        val amounts = (0 until leave.days).map { i ->
            val d = leave.start.plusDays(i.toLong())
            if (monthCap == null) daily else minOf(daily, divRound(monthCap, d.ym.days.toLong()))
        }
        val employer = amounts.take(employerDays).sum()
        val sfr = amounts.drop(employerDays).sum()
        return SickPay(
            leave, years, avg, min, base, pctBp, daily, employerDays, sfrDays,
            employer, Ndfl.tax(0, employer, Ndfl.MAIN), employerDate, sfr, Ndfl.sfr(sfr), sfrDate, amounts.any { it < daily },
        )
    }
}
