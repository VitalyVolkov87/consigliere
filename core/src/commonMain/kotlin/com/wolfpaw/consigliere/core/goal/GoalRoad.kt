package com.wolfpaw.consigliere.core.goal

import com.wolfpaw.consigliere.core.ceilDiv
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.debt.plusMonths
import com.wolfpaw.consigliere.core.model.SavingsMode
import com.wolfpaw.consigliere.core.model.GoalGrowth

/**
 * Дорога целей: куда идут свободные деньги и когда закроется каждая ступень.
 *
 * Правила владельца 05.12 (`B-355`, `B-340`, `B-348`, `B-356`):
 * 1. Свободные деньги месяца это доходы минус обязательные платежи.
 * 2. Сумма на цели это свободные минус жизнь. Человек может задать её сам.
 * 3. Деньги идут по порядку ступеней: первая незакрытая имеет статус «сейчас», остальные «в очереди».
 * 4. Если ступень закрылась меньшей суммой, остаток в том же месяце идёт следующей.
 * 5. На жизнь остаток не уходит.
 *
 * Здесь только арифметика порядка. Числа доходов, обязательных и жизни приходят из плана месяца,
 * поэтому второго расчёта денег нет.
 */

/** Что это за ступень: очередь кредитов, своя цель, подушка или накопления. */
enum class GoalStepKind { QUEUE, GOAL, CUSHION, SAVINGS }

/** Статус ступени на дороге. Других слов экран не пишет. */
enum class GoalStatus { NOW, QUEUED, DONE }

/**
 * Деньги месяца для дороги целей.
 *
 * [mustPay] это обязательные платежи по введённым договорам (счета, кредиты, карты), без взносов
 * в цели: взносы это и есть распределение суммы на цели. [life] это жизнь месяца из плана.
 */
data class GoalMonthMoney(
    val ym: YearMonth,
    val income: Kop,
    val mustPay: Kop,
    val life: Kop,
    /** Освободившиеся платежи месяца: уменьшенные и закрытые кредиты (`B-335`). */
    val freed: Kop = Kop(0),
    /** Платежи кредитов, которые закрылись в этом месяце: часть [freed]. */
    val closed: Kop = Kop(0),
) {
    /** Свободные деньги месяца: доходы минус обязательные платежи. */
    val free: Kop get() = Kop(income.v - mustPay.v)

    /** Сумма на цели: своя из настроек или свободные минус жизнь. Отрицательной не бывает. */
    fun budget(fixed: Kop?, growth: GoalGrowth = GoalGrowth.NONE): Kop {
        if (fixed == null) return Kop((free.v - life.v).coerceAtLeast(0L))
        // Ноль значит «на цели ничего не распределяем»: прирост к нулю не прибавляется.
        if (fixed.v <= 0L) return Kop(0)
        val add = when (growth) {
            GoalGrowth.NONE -> 0L
            GoalGrowth.FREED -> freed.v
            GoalGrowth.AFTER_CLOSE -> closed.v
        }
        return Kop((fixed.v + add).coerceAtLeast(0L))
    }
}

/**
 * Одна часть ступени: кредит в очереди или сама ступень, если она одна.
 *
 * [need] это сколько нужно всего в деньгах месяца, [saved] это уже отложенное. Второе это факт
 * со счёта, оно не уменьшается от того, что ступень стоит в очереди.
 */
data class GoalPartNeed(
    val key: String,
    val title: String,
    val need: Kop,
    val saved: Kop,
)

/**
 * Ступень порядка: цель досрочного погашения, своя цель, подушка или накопления.
 *
 * Сумм внутри целей нет (решение владельца 16.12, 3А): сумма одна на экране «Цели».
 * [until] задан только у накоплений в режиме «знаю дату»: до какого месяца копить без суммы.
 */
data class GoalStepNeed(
    val key: String,
    val kind: GoalStepKind,
    val title: String,
    val parts: List<GoalPartNeed>,
    /** Цель ступени не задана: она стоит в порядке и ждёт настройки, а не считается набранной. */
    val open: Boolean = false,
    val until: YearMonth? = null,
    /**
     * Цена части это остаток долга на этот месяц, а не постоянная сумма цели: у цели досрочного
     * погашения нужда приходит из графика на каждый месяц, поэтому накопленные платежи из неё
     * не вычитаются второй раз.
     */
    val capacity: Boolean = false,
)

/** Один платёж месяца: какая ступень, какая её часть и сколько. */
data class GoalMove(
    val step: String,
    val part: String,
    val title: String,
    val ym: YearMonth,
    val amount: Kop,
)

/** Месяц дороги: сколько было свободно, сколько на цели и куда ушло. */
data class GoalRoadMonth(
    val ym: YearMonth,
    val free: Kop,
    val life: Kop,
    val budget: Kop,
    val moves: List<GoalMove>,
) {
    /** Сколько ушло на цели в этом месяце. */
    val toGoals: Kop get() = Kop(moves.sumOf { it.amount.v })

    /** Остаток суммы на цели: он остаётся на счетах и на жизнь не уходит. */
    val left: Kop get() = Kop((budget.v - toGoals.v).coerceAtLeast(0L))
}

/** Итог одной части ступени. */
data class GoalPartResult(
    val key: String,
    val title: String,
    val need: Kop,
    val saved: Kop,
    val paid: Kop,
    val closedAt: YearMonth?,
) {
    /** Сколько ещё нужно. */
    val left: Kop get() = Kop((need.v - saved.v - paid.v).coerceAtLeast(0L))

    /** Сколько будет на счёте: отложенное плюс взносы дороги. */
    val total: Kop get() = Kop(saved.v + paid.v)
}

/** Итог ступени: нужно, отложено, сколько дадут по дороге и когда закроется. */
data class GoalStepResult(
    val key: String,
    val kind: GoalStepKind,
    val title: String,
    val need: Kop,
    val saved: Kop,
    val paid: Kop,
    val closedAt: YearMonth?,
    val status: GoalStatus,
    val parts: List<GoalPartResult>,
    /** Цель ступени не задана: экран предлагает настроить, а не показывает «набрано». */
    val open: Boolean = false,
    /** Накопления «знаю дату»: сколько накопится к сроку по платежам дороги. null в других режимах. */
    val atDate: Kop? = null,
) {
    /** Сколько ещё нужно собрать: нужное минус уже отложенное. Это число человек видит в карточке. */
    val left: Kop get() = Kop((need.v - saved.v).coerceAtLeast(0L))

    /** Сколько останется нужно после взносов дороги: нужное минус отложенное и минус платежи плана. */
    val remaining: Kop get() = Kop((need.v - saved.v - paid.v).coerceAtLeast(0L))

    /** Сколько будет на счёте: отложенное плюс взносы дороги. */
    val total: Kop get() = Kop(saved.v + paid.v)
}

/** Дорога целиком: ступени по порядку и месяцы. */
data class GoalRoad(
    val steps: List<GoalStepResult>,
    val months: List<GoalRoadMonth>,
) {
    fun step(key: String): GoalStepResult? = steps.firstOrNull { it.key == key }

    /**
     * Очередь кредитов по месяцам: эти деньги становятся досрочкой в графике кредитов,
     * а не отдельной суммой (`B-360`).
     */
    fun queueByMonth(): Map<YearMonth, Kop> = months.mapNotNull { m ->
        val amount = m.moves.filter { it.step.startsWith("queue:") }.sumOf { it.amount.v }
        if (amount > 0L) m.ym to Kop(amount) else null
    }.toMap()

    /**
     * Очередь по кредитам: месяц, идентификатор кредита и сумма. Состав очереди важнее стратегии:
     * 70 000 из очереди A идут A, даже если «сначала дорогие» поставили первым B.
     *
     * Порядок внутри месяца это порядок частей ступени, то есть порядок кредитов в очереди.
     */
    fun queueAssignments(): Map<YearMonth, Map<String, Kop>> = months.mapNotNull { m ->
        val byPart = LinkedHashMap<String, Long>()
        m.moves.filter { it.step.startsWith("queue:") }.forEach { move ->
            byPart[move.part] = (byPart[move.part] ?: 0L) + move.amount.v
        }
        if (byPart.isEmpty()) null else m.ym to byPart.mapValues { (_, v) -> Kop(v) }
    }.toMap()

    /** Движения целей, подушки и накоплений: они идут в план обязательствами. */
    fun goalsByMonth(): Map<YearMonth, List<GoalMove>> = months.associate { m ->
        m.ym to m.moves.filterNot { it.step.startsWith("queue:") }
    }

    /** Первая незакрытая ступень: только у неё статус «сейчас». */
    val current: GoalStepResult? get() = steps.firstOrNull { it.status == GoalStatus.NOW }

    /** Итог месяца по номеру месяца плана. */
    fun month(ym: YearMonth): GoalRoadMonth? = months.firstOrNull { it.ym == ym }
}

/**
 * Считает дорогу.
 *
 * [order] это порядок ступеней (схема 59: только активные цели). Ключ, которого нет в [need],
 * пропускается: пустая очередь не показывается и место на дороге не занимает. [fixedBudget] это
 * своя сумма на цели; null значит «свободные минус жизнь».
 *
 * [today] это месяц, на который экран смотрит «сейчас»: от него считаются статусы и остатки.
 * [nowNeed] задаёт числа ступени на сегодня (долг на дату, нужда подушки на сегодня); null значит
 * взять числа из [need] на месяц [today].
 */
fun goalRoad(
    months: List<GoalMonthMoney>,
    order: List<String>,
    need: (String, YearMonth) -> GoalStepNeed?,
    fixedBudget: Kop? = null,
    growth: GoalGrowth = GoalGrowth.NONE,
    /**
     * Месяцы, где владелец забрал часть суммы на цели в жизнь (кнопка «Взять из досрочки»,
     * `B-399`). Поправка уменьшает бюджет своего месяца и не трогает соседние.
     */
    cuts: Map<YearMonth, Kop> = emptyMap(),
    today: YearMonth? = null,
    nowNeed: ((String) -> GoalStepNeed?)? = null,
    /** Месяц закрытия ступени по графику: у цели досрочного погашения он точнее оценки дороги. */
    endAt: ((String) -> YearMonth?)? = null,
): GoalRoad {
    val paid = HashMap<String, Long>()
    val closedParts = HashMap<String, YearMonth>()
    val roads = ArrayList<GoalRoadMonth>(months.size)
    val firstNeed = LinkedHashMap<String, GoalStepNeed>()
    val lastNeed = HashMap<String, GoalStepNeed>()

    // Ступени собираются по первому месяцу заранее: даже если денег до ступени не дошло,
    // она стоит на дороге со статусом «в очереди», а не пропадает с экрана.
    if (months.isNotEmpty()) {
        for (key in order) {
            val step = need(key, months.first().ym) ?: continue
            firstNeed[key] = step
            lastNeed[key] = step
        }
    }

    for (m in months) {
        val budget = Kop((m.budget(fixedBudget, growth).v - (cuts[m.ym]?.v ?: 0L)).coerceAtLeast(0L))
        var left = budget.v
        val moves = ArrayList<GoalMove>()
        if (left > 0L) {
            for (key in order) {
                if (left <= 0L) break
                val step = need(key, m.ym) ?: continue
                firstNeed.putIfAbsent(key, step)
                lastNeed[key] = step
                fun partLeftNow(part: GoalPartNeed): Long {
                    val used = if (step.capacity) 0L else (paid[part.key] ?: 0L)
                    return (part.need.v - part.saved.v - used).coerceAtLeast(0L)
                }
                var stepLeft = 0L
                for (part in step.parts) stepLeft += partLeftNow(part)
                if (stepLeft <= 0L) continue
                var give = minOf(left, stepLeft)
                if (give <= 0L) continue
                for (part in step.parts) {
                    if (give <= 0L) break
                    val partLeft = partLeftNow(part)
                    if (partLeft <= 0L) continue
                    val take = minOf(give, partLeft)
                    paid[part.key] = (paid[part.key] ?: 0L) + take
                    give -= take
                    left -= take
                    moves += GoalMove(step.key, part.key, part.title, m.ym, Kop(take))
                    if (step.capacity) {
                        // Остаток долга выбран целиком: кредит закрыт в этом месяце.
                        if (take >= partLeft) closedParts[part.key] = m.ym
                    } else if (paid[part.key]!! >= part.need.v - part.saved.v) {
                        closedParts[part.key] = m.ym
                    }
                }
            }
        }
        roads += GoalRoadMonth(m.ym, m.free, m.life, budget, moves)
    }

    // Числа ступени это то, что нужно сегодня: долг на дату, цена цели в сегодняшних деньгах,
    // подушка на ближайший срок. Если сегодня раньше дороги, берём первый месяц, позже конца - последний.
    val firstYm = roads.firstOrNull()?.ym
    val lastYm = roads.lastOrNull()?.ym
    val todayYm = today ?: firstYm
    val steps = ArrayList<GoalStepResult>()
    for (key in order) {
        val now = nowNeed?.invoke(key)
        val s = firstNeed[key] ?: now ?: continue
        val snap: GoalStepNeed = when {
            now != null -> now
            todayYm == null || firstYm == null -> s
            todayYm < firstYm -> firstNeed[key] ?: s
            lastYm != null && todayYm > lastYm -> lastNeed[key] ?: s
            else -> need(key, todayYm) ?: s
        }
        var parts = snap.parts.map { p ->
            GoalPartResult(
                key = p.key,
                title = p.title,
                need = p.need,
                saved = p.saved,
                paid = Kop(paid[p.key] ?: 0L),
                closedAt = closedParts[p.key],
            )
        }
        var needSum = Kop(parts.sumOf { it.need.v })
        val savedSum = Kop(parts.sumOf { it.saved.v })
        val paidSum = Kop(parts.sumOf { it.paid.v })
        var closedAt = parts.mapNotNull { it.closedAt }.maxOrNull()
        var atDate: Kop? = null
        val until = s.until
        if (until != null && s.kind == GoalStepKind.SAVINGS) {
            // «Знаю дату»: к сроку на счёте будет отложенное плюс платежи дороги по срок включительно.
            val byDate = Kop(
                savedSum.v + roads.filter { it.ym <= until }
                    .sumOf { m -> m.moves.filter { it.step == key }.sumOf { it.amount.v } },
            )
            atDate = byDate
            needSum = byDate
            closedAt = until
            parts = listOf(GoalPartResult(key, s.title, byDate, savedSum, paidSum, until))
        }
        val roadClosedAt = endAt?.invoke(key) ?: closedAt
        // Факт: цель уже набрана (отложено не меньше нужного) или долг закрыт. План: дорога
        // закрывает ступень не позже сегодняшнего месяца.
        val factDone = !s.open && until == null && parts.all { (it.need.v - it.saved.v) <= 0L }
        val roadDone = until == null && roadClosedAt != null && todayYm != null && roadClosedAt <= todayYm
        val dateDone = until != null && todayYm != null && until <= todayYm
        val done = !s.open && (factDone || roadDone || dateDone)
        steps += GoalStepResult(
            key = key,
            kind = s.kind,
            title = s.title,
            need = needSum,
            saved = savedSum,
            paid = paidSum,
            // Месяц закрытия это прогноз: он нужен экрану и у ступени, которая ещё в очереди.
            closedAt = roadClosedAt,
            status = if (done) GoalStatus.DONE else GoalStatus.QUEUED,
            parts = parts,
            open = s.open,
            atDate = atDate,
        )
    }
    val firstOpen = steps.indexOfFirst { it.status != GoalStatus.DONE }
    val statuses = steps.mapIndexed { index, step ->
        when {
            step.status == GoalStatus.DONE -> step
            index == firstOpen -> step.copy(status = GoalStatus.NOW)
            else -> step
        }
    }
    return GoalRoad(statuses, roads)
}

/** Прогноз цели по дороге: сколько месяцев до набора, месяц набора и сколько будет к сроку. */
data class GoalForecast(
    /** Сколько месяцев прошло от [from] до месяца набора; ноль значит уже набрано. */
    val months: Int,
    /** Месяц набора суммы; null значит по порядку ленты сумма не набирается. */
    val finish: YearMonth?,
    /** Сколько будет отложено к месяцу [until] включительно, если срок задан. */
    val atUntil: Kop?,
)

/** Название срока словами: 1 месяц, 3 месяца, 6 месяцев. */
fun monthsWord(n: Int): String {
    val ten = n % 100
    val one = n % 10
    return when {
        ten in 11..14 -> "месяцев"
        one == 1 -> "месяц"
        one in 2..4 -> "месяца"
        else -> "месяцев"
    }
}

/** Сколько нужно в подушке: обязательные плюс жизнь за [months] месяцев. */
fun cushionNeed(mustPay: Kop, life: Kop, months: Int): Kop =
    Kop((mustPay.v + life.v).coerceAtLeast(0L) * months.coerceAtLeast(0))

/** Подушка по ближайшим месяцам плана: сумма месяцев, а не умножение одного. */
fun cushionNeed(months: List<GoalMonthMoney>, count: Int): Kop =
    Kop(months.take(count.coerceAtLeast(0)).sumOf { it.mustPay.v + it.life.v })

/**
 * Итог подушки: своя сумма человека сильнее расчёта.
 *
 * Ноль и null у [own] значат «считать по сроку»: так читаются профили, где своя сумма не задана.
 */
fun cushionSum(perMonth: Kop, months: Int, own: Kop?): Kop {
    if (own != null && own.v > 0L) return own
    return Kop(perMonth.v.coerceAtLeast(0L) * months.coerceAtLeast(0))
}
