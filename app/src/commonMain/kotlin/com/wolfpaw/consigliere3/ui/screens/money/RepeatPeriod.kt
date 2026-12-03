package com.wolfpaw.consigliere3.ui.screens.money

/**
 * Периодичность повтора (решение владельца 01.12, `B-219`).
 *
 * `[СЛОВА]` «отдельно 30 дней не надо, это свой шаг». Поэтому в списке четыре привычные сетки
 * и один свой шаг числом дней; отдельного пункта «30 суток» нет.
 *
 * Свой шаг считается от даты первой записи серии, а не от месяца: 30-е число в коротком месяце
 * сдвигало бы сетку. Это делает ядро (`seriesEntries`), здесь только выбор.
 */
internal enum class RepeatPeriod(val months: Int, val label: String) {
    /** Повтора нет: одна запись. */
    NONE(0, "Не повторять"),

    /** Каждый месяц: сетка месяца и дня. */
    MONTH(1, "Месяц"),

    /** Раз в три месяца. */
    QUARTER(3, "Квартал"),

    /** Раз в шесть месяцев. */
    HALF_YEAR(6, "Полгода"),

    /** Раз в год. */
    YEAR(12, "Год"),

    /** Свой шаг в днях: 30, 45, 90 и любой другой. */
    CUSTOM(0, "Свой шаг"),
}

/** Пункты выбора в порядке показа: от частого к редкому, свой шаг последним. */
internal val repeatPeriods: List<RepeatPeriod> = RepeatPeriod.entries

/** Повторяет ли этот вид записи: перевод, погашение и досрочка живут в плане, а не в серии. */
internal fun repeatPeriodProblem(period: RepeatPeriod, daysText: String): String? {
    if (period != RepeatPeriod.CUSTOM) return null
    val days = daysText.trim().toIntOrNull()
    if (days == null) return "Свой шаг: введите число дней"
    if (days !in 1..366) return "Свой шаг: от 1 до 366 дней"
    return null
}

/** Шаг в днях для записи в профиль: null у месячных сеток и у выключенного повтора. */
internal fun repeatEveryDays(period: RepeatPeriod, daysText: String): Int? =
    if (period == RepeatPeriod.CUSTOM && repeatPeriodProblem(period, daysText) == null) {
        daysText.trim().toInt()
    } else {
        null
    }

/** Месяцев между вхождениями: ноль значит повтор выключен или сетка в днях. */
internal fun repeatEveryMonths(period: RepeatPeriod): Int =
    if (period == RepeatPeriod.CUSTOM) 1 else period.months
