package com.wolfpaw.consigliere.core.finance

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.roundMulDiv

/**
 * Банковское событие будущего дня (ТЗ 2.0, 7.4 п. 5): доход положительный, обязательство
 * отрицательное. События датой сегодня и раньше уже должны быть учтены в остатке на счетах.
 */
data class FinanceAvailabilityEvent(val date: Date, val amount: Kop, val income: Boolean = amount.v > 0L)

/**
 * Защищённое назначение: сумма уже закреплена за покупкой на [date] и не входит в [FinanceAvailability.guide]
 * (рабочий остаток, как его отдаёт FinanceWorking). В запасе она вычитается один раз, в свой день.
 */
data class FinanceAvailabilityAssignment(val date: Date, val amount: Kop)

/**
 * Часть периода (месяца или нескольких месяцев подряд) для календарной доступности: [guide]
 * это рабочий остаток именно этой части (после потраченного и защищённых покупок), он делится
 * на её оставшиеся дни. Части идут по возрастанию и не пересекаются; [start] может быть
 * раньше [today].
 */
data class FinanceAvailabilityPart(val start: Date, val end: Date, val guide: Kop)

/**
 * Точка календаря на конец дня [date] после его событий, назначений и доли ориентира.
 *
 * [guideShare] - доля ориентира на этот день; [events] - сумма всех событий дня со знаком;
 * [income] - только положительные события дня; [assignments] - защищённые назначения дня;
 * [reserve] - накопленный запас после всего перечисленного (может быть отрицательным, если
 * ориентир не обеспечен деньгами); [allowance] - сколько дополнительно можно потратить,
 * начиная с этого дня, с учётом всех будущих точек: max(0, минимум reserve по хвосту).
 */
data class FinanceAvailabilityPoint(
    val date: Date,
    val guideShare: Kop,
    val events: Kop,
    val income: Kop,
    val assignments: Kop,
    val reserve: Kop,
    val allowance: Kop,
)

/**
 * Итог календарной доступности.
 *
 * [minReserve] - минимум [FinanceAvailabilityPoint.reserve] по всем оставшимся дням (со знаком).
 * [availableNow] = min(onAccounts, max(0, minReserve)): сколько можно дополнительно потратить
 * сейчас сверх ориентира. Если первая точка периода позже сегодняшнего дня, доход этой точки
 * ещё не лежит на счетах и не делает availableNow больше onAccounts. [guideShortfall] =
 * max(0, -minReserve): сколько ориентиру не хватает денег.
 * [availableAtEnd] = max(0, reserve последнего дня): весь дополнительный запас периода.
 * [availableLater] = availableAtEnd - availableNow: недоступная сейчас часть этого запаса.
 * [firstAvailableDate] - первая дата, с которой доступна вся сумма availableLater (тогда
 * allowance достигает availableAtEnd); null, если availableLater = 0. [firstAvailableAfterIncome]
 * говорит, что в этот день есть поступление, тогда показывают «после поступления».
 */
data class FinanceAvailabilityResult(
    val today: Date,
    val guide: Kop,
    val onAccounts: Kop,
    val points: List<FinanceAvailabilityPoint>,
    val minReserve: Kop,
    val availableNow: Kop,
    val availableAtEnd: Kop,
    val availableLater: Kop,
    val firstAvailableDate: Date?,
    val firstAvailableAfterIncome: Boolean,
    val guideShortfall: Kop,
) {
    /**
     * Первая дата, с которой можно дополнительно потратить [amount] целиком. Сегодня, если
     * сумма уже помещается в [availableNow]; null, если за оставшиеся дни она не набирается.
     * Ничего не вычитает и не меняет: это проверка суммы, а не запись покупки.
     */
    fun firstDateFor(amount: Kop): Date? {
        require(amount.v >= 0L) { "сумма дополнительной траты не может быть отрицательной" }
        return points.firstOrNull { it.allowance.v >= amount.v }?.date
    }
}

/**
 * Календарная доступность внутри периода (ТЗ 2.0, 7.4 п. 5).
 *
 * Ориентир [guide] (рабочий остаток на оставшиеся дни) делится на все оставшиеся дни равными
 * долями с округлением половины вверх; остаток копеек забирает последний день. Для каждого дня:
 *   reserve[день] = onAccounts + сумма events до дня - сумма assignments до дня - сумма долей
 *                  ориентира до дня.
 * Дополнительная трата сейчас = max(0, минимум reserve по всем оставшимся дням). Несколько
 * отрицательных точек не складываются. Следующий день доступности считается по минимуму
 * reserve хвоста от этого дня до конца периода. Деньги только целые копейки, в минус выдача
 * не уходит и новых денег не появляется: availableNow не больше остатка на счетах.
 *
 * Договор со вызывающим:
 * - [guide] - рабочий остаток ПОСЛЕ потраченного и после защищённых назначений. Если бы
 *   назначение было вычтено ещё и из guide, получилось бы двойное вычитание.
 * - [assignments] - те же защищённые назначения отдельным списком: они уже не входят в guide,
 *   но деньги на них ещё лежат на счетах, поэтому из запаса вычитаются один раз, в свою дату.
 * - не передавай назначение ещё и как отрицательное событие и не добавляй уже потраченное:
 *   проверяемая дополнительная покупка сравнивается с [FinanceAvailabilityResult.availableNow]
 *   (или [FinanceAvailabilityResult.firstDateFor]) и не вычитается из ориентира.
 * - события и назначения принимаются только на будущие дни этого периода, строго после [today].
 * - если [onAccounts] не передан, считается, что денег на счетах ровно [guide]; это явное
 *   допущение по умолчанию, а не оценка владельца.
 *
 * Обёртка [compute] принимает границы периода start/end и берёт оставшиеся дни от max(today, start)
 * до end включительно. [computeDays] принимает готовый список оставшихся дней (по возрастанию).
 */
object FinanceAvailability {
    fun compute(
        today: Date,
        start: Date,
        end: Date,
        guide: Kop,
        events: List<FinanceAvailabilityEvent> = emptyList(),
        assignments: List<FinanceAvailabilityAssignment> = emptyList(),
        onAccounts: Kop? = null,
    ): FinanceAvailabilityResult {
        require(start <= end) { "начало периода позже его конца" }
        require(today <= end) { "период уже закончился: оставшихся дней нет" }
        val first = maxOf(today, start)
        val count = (end.epochDay - first.epochDay + 1L).toInt()
        require(count > 0) { "период уже закончился: оставшихся дней нет" }
        val days = List(count) { Date.fromEpochDay(first.epochDay + it) }
        return computeDays(today, days, guide, events, assignments, onAccounts)
    }

    fun computeDays(
        today: Date,
        days: List<Date>,
        guide: Kop,
        events: List<FinanceAvailabilityEvent> = emptyList(),
        assignments: List<FinanceAvailabilityAssignment> = emptyList(),
        onAccounts: Kop? = null,
    ): FinanceAvailabilityResult {
        require(days.isNotEmpty()) { "в периоде не осталось дней" }
        require(days.first() >= today) { "день периода раньше сегодняшнего" }
        for (i in 1 until days.size) {
            require(days[i] > days[i - 1]) { "дни периода должны идти строго по возрастанию без повторов" }
        }
        require(guide.v >= 0L) { "ориентир не может быть отрицательным" }
        val accounts = onAccounts ?: guide
        return computeShares(
            today = today,
            days = days,
            shares = splitGuide(guide, days.size),
            guide = guide,
            events = events,
            assignments = assignments,
            accounts = accounts,
        )
    }

    /**
     * Доступность на нескольких оставшихся частях месяца (ТЗ 2.0, 7.4 п. 5). Ориентир каждой
     * части делится на её оставшиеся дни; запас после событий, назначений и долей ориентира
     * переносится через границу части. Так видно, что сегодняшняя трата не ломает будущую часть.
     *
     * Части могут идти через границу месяца: даты частей задают календарь, а месяц для расчёта
     * не нужен. Пропуск дней между частями допустим: события и назначения вне дней частей
     * не передавай, они не попадут в запас. Для целого горизонта без пропусков используй
     * [computeHorizon].
     *
     * [onAccounts] null означает, что на счетах ровно сумма ориентиров частей (явное допущение,
     * как в [compute]); [events] и [assignments] датируются по объединению оставшихся дней частей.
     */
    fun computeParts(
        today: Date,
        parts: List<FinanceAvailabilityPart>,
        events: List<FinanceAvailabilityEvent> = emptyList(),
        assignments: List<FinanceAvailabilityAssignment> = emptyList(),
        onAccounts: Kop? = null,
        allowDeficit: Boolean = false,
    ): FinanceAvailabilityResult {
        require(parts.isNotEmpty()) { "в месяце не осталось частей" }
        val days = ArrayList<Date>()
        val shares = ArrayList<Kop>()
        var guideSum = 0L
        for ((i, part) in parts.withIndex()) {
            require(part.start <= part.end) { "начало части позже её конца" }
            require(part.end >= today) { "часть уже закончилась: оставшихся дней нет" }
            if (i > 0) require(part.start > parts[i - 1].end) { "части должны идти по возрастанию и не пересекаться" }
            require(part.guide.v >= 0L) { "ориентир части не может быть отрицательным" }
            val first = maxOf(today, part.start)
            val count = (part.end.epochDay - first.epochDay + 1L).toInt()
            require(count > 0) { "часть уже закончилась: оставшихся дней нет" }
            val partDays = List(count) { Date.fromEpochDay(first.epochDay + it) }
            days += partDays
            shares += splitGuide(part.guide, count)
            guideSum += part.guide.v
        }
        return computeShares(
            today = today,
            days = days,
            shares = shares,
            guide = Kop(guideSum),
            events = events,
            assignments = assignments,
            accounts = onAccounts ?: Kop(guideSum),
            allowDeficit = allowDeficit,
        )
    }

    /**
     * Доступность на горизонт нескольких месяцев (ТЗ 2.0, 7.4 п. 5): [parts] это оставшиеся
     * части подряд, в том числе через границу месяца. В отличие от [computeParts] части обязаны
     * покрывать каждый день от [today] до конца последней части без пропусков и пересечений:
     * иначе доход или обязательство пропущенного дня не попали бы в минимум запаса и доступное
     * сейчас оказалось бы завышено. Запас, доли, события и назначения считает тот же
     * [computeParts], поэтому правила одни для месяца и для горизонта.
     */
    fun computeHorizon(
        today: Date,
        parts: List<FinanceAvailabilityPart>,
        events: List<FinanceAvailabilityEvent> = emptyList(),
        assignments: List<FinanceAvailabilityAssignment> = emptyList(),
        onAccounts: Kop? = null,
    ): FinanceAvailabilityResult {
        require(parts.isNotEmpty()) { "в горизонте не осталось частей" }
        var next = today
        for (part in parts) {
            require(part.start <= part.end) { "начало части позже её конца" }
            require(part.end >= today) { "часть уже закончилась: оставшихся дней нет" }
            val first = maxOf(today, part.start)
            require(first == next) { "части должны покрывать все дни подряд, без пропусков и пересечений" }
            next = part.end.plusDays(1L)
        }
        return computeParts(today, parts, events, assignments, onAccounts, allowDeficit = true)
    }

    private fun computeShares(
        today: Date,
        days: List<Date>,
        shares: List<Kop>,
        guide: Kop,
        events: List<FinanceAvailabilityEvent>,
        assignments: List<FinanceAvailabilityAssignment>,
        accounts: Kop,
        allowDeficit: Boolean = false,
    ): FinanceAvailabilityResult {
        require(days.isNotEmpty()) { "в периоде не осталось дней" }
        require(days.first() >= today) { "день периода раньше сегодняшнего" }
        for (i in 1 until days.size) {
            require(days[i] > days[i - 1]) { "дни периода должны идти строго по возрастанию без повторов" }
        }
        require(shares.size == days.size) { "долей ориентира должно быть столько же, сколько дней" }
        require(allowDeficit || accounts.v >= 0L) { "остаток на счетах не может быть отрицательным" }
        for (a in assignments) require(a.amount.v >= 0L) { "защищённое назначение не может быть отрицательным" }

        val index = HashMap<Date, Int>(days.size)
        for (i in days.indices) index[days[i]] = i
        val eventByDay = LongArray(days.size)
        val incomeByDay = LongArray(days.size)
        for (e in events) {
            val i = index[e.date] ?: throw IllegalArgumentException("событие ${e.date} вне оставшихся дней периода")
            require(e.date > today) { "события на сегодня и раньше должны быть уже учтены в остатке на счетах" }
            eventByDay[i] += e.amount.v
            if (e.income && e.amount.v > 0L) incomeByDay[i] += e.amount.v
        }
        val assignedByDay = LongArray(days.size)
        for (a in assignments) {
            val i = index[a.date] ?: throw IllegalArgumentException("назначение ${a.date} вне оставшихся дней периода")
            require(a.date > today) { "назначения на сегодня и раньше должны быть уже учтены в остатке на счетах" }
            assignedByDay[i] += a.amount.v
        }

        val reserve = LongArray(days.size)
        var running = accounts.v
        for (i in days.indices) {
            running += eventByDay[i] - assignedByDay[i] - shares[i].v
            reserve[i] = running
        }
        val forward = LongArray(days.size)
        var low = Long.MAX_VALUE
        for (i in days.indices.reversed()) {
            low = minOf(low, reserve[i])
            forward[i] = low
            // Трата после прихода возможна сегодня, но вчера нельзя было тратить деньги,
            // нужные для сегодняшних утренних платежей и назначенных покупок.
            if (incomeByDay[i] > 0L) low = minOf(low, reserve[i] - incomeByDay[i] + shares[i].v)
        }
        val points = List(days.size) { i ->
            FinanceAvailabilityPoint(
                date = days[i],
                guideShare = shares[i],
                events = Kop(eventByDay[i]),
                income = Kop(incomeByDay[i]),
                assignments = Kop(assignedByDay[i]),
                reserve = Kop(reserve[i]),
                allowance = Kop(maxOf(0L, forward[i])),
            )
        }
        val minReserve = forward[0]
        // Если период начинается позже сегодня, доход его первого дня ещё не получен:
        // сейчас можно распоряжаться только тем, что уже лежит на счетах.
        val availableNow = minOf(accounts.v, minReserve).coerceAtLeast(0L)
        val availableAtEnd = maxOf(0L, reserve.last())
        val later = availableAtEnd - availableNow
        var firstIndex: Int? = null
        if (later > 0L) {
            for (i in days.indices) {
                if (forward[i] >= availableAtEnd) {
                    firstIndex = i
                    break
                }
            }
        }
        return FinanceAvailabilityResult(
            today = today,
            guide = guide,
            onAccounts = accounts,
            points = points,
            minReserve = Kop(minReserve),
            availableNow = Kop(availableNow),
            availableAtEnd = Kop(availableAtEnd),
            availableLater = Kop(later),
            firstAvailableDate = firstIndex?.let { days[it] },
            firstAvailableAfterIncome = firstIndex?.let { incomeByDay[it] > 0L } ?: false,
            guideShortfall = Kop(maxOf(0L, -minReserve)),
        )
    }

    /** Равные доли ориентира по дням: половина копейки вверх, остаток забирает последний день. */
    private fun splitGuide(guide: Kop, days: Int): List<Kop> {
        require(days > 0) { "нет дней для раздачи ориентира" }
        val out = ArrayList<Kop>(days)
        var rest = guide.v
        for (i in 0 until days - 1) {
            val restDays = (days - i).toLong()
            val share = minOf(rest, roundMulDiv(rest, 1L, restDays))
            out += Kop(share)
            rest -= share
        }
        out += Kop(rest)
        return out
    }
}
