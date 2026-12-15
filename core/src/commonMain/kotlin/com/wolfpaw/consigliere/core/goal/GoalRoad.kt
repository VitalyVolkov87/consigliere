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
 * Ступень порядка: очередь кредитов, своя цель, подушка или накопления.
 *
 * [monthly] это взнос ступени в месяц, если человек его ограничил. null значит «сколько даст бюджет».
 * У очереди кредитов и подушки ограничения нет: сумма идёт по порядку.
 */
data class GoalStepNeed(
    val key: String,
    val kind: GoalStepKind,
    val title: String,
    val parts: List<GoalPartNeed>,
    val monthly: Kop? = null,
    /** Цель ступени не задана: она стоит в порядке и ждёт настройки, а не считается набранной. */
    val open: Boolean = false,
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
    val monthly: Kop?,
    val paid: Kop,
    val closedAt: YearMonth?,
    val status: GoalStatus,
    val parts: List<GoalPartResult>,
    /** Цель ступени не задана: экран предлагает настроить, а не показывает «набрано». */
    val open: Boolean = false,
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
 * [order] это порядок ступеней. Ключ, которого нет в [need], пропускается: пустая очередь
 * не показывается и место на дороге не занимает. [fixedBudget] это своя сумма на цели;
 * null значит «свободные минус жизнь».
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
                var stepLeft = 0L
                for (part in step.parts) {
                    stepLeft += (part.need.v - part.saved.v - (paid[part.key] ?: 0L)).coerceAtLeast(0L)
                }
                if (stepLeft <= 0L) continue
                var give = minOf(left, stepLeft)
                step.monthly?.let { give = minOf(give, it.v) }
                if (give <= 0L) continue
                for (part in step.parts) {
                    if (give <= 0L) break
                    val partLeft = (part.need.v - part.saved.v - (paid[part.key] ?: 0L)).coerceAtLeast(0L)
                    if (partLeft <= 0L) continue
                    val take = minOf(give, partLeft)
                    paid[part.key] = (paid[part.key] ?: 0L) + take
                    give -= take
                    left -= take
                    moves += GoalMove(step.key, part.key, part.title, m.ym, Kop(take))
                    if (paid[part.key]!! >= part.need.v - part.saved.v) closedParts[part.key] = m.ym
                }
            }
        }
        roads += GoalRoadMonth(m.ym, m.free, m.life, budget, moves)
    }

    // Ступени в порядке: те, что встретились хоть раз. Нужное число берётся из последнего месяца,
    // где ступень была: цена цели к её месяцу растёт, и экран должен видеть последнюю.
    // Первый месяц дороги: «набрано» значит собрано уже сейчас, а не за весь горизонт плана.
    val firstYm = roads.firstOrNull()?.ym
    val steps = ArrayList<GoalStepResult>()
    for (key in order) {
        val s = firstNeed[key] ?: continue
        // Числа ступени это то, что нужно сейчас: долг на сегодня, цена цели в её месяце,
        // подушка на ближайший срок. Прошлые месяцы их не уменьшают.
        val parts = s.parts.map { p ->
            GoalPartResult(
                key = p.key,
                title = p.title,
                need = p.need,
                saved = p.saved,
                paid = Kop(paid[p.key] ?: 0L),
                closedAt = closedParts[p.key],
            )
        }
        val needSum = Kop(parts.sumOf { it.need.v })
        val savedSum = Kop(parts.sumOf { it.saved.v })
        val paidSum = Kop(parts.sumOf { it.paid.v })
        val done = !s.open && parts.all { it.left.v <= 0L } &&
            (firstYm == null || parts.all { it.closedAt != null && it.closedAt <= firstYm })
        steps += GoalStepResult(
            key = key,
            kind = s.kind,
            title = s.title,
            need = needSum,
            saved = savedSum,
            monthly = s.monthly,
            paid = paidSum,
            // Месяц закрытия это прогноз: он нужен экрану и у ступени, которая ещё в очереди.
            closedAt = parts.mapNotNull { it.closedAt }.maxOrNull(),
            status = if (done) GoalStatus.DONE else GoalStatus.QUEUED,
            parts = parts,
            open = s.open,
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

/** Прогноз одной цели: когда наберётся и сколько будет к сроку (`B-540`). */
data class GoalForecast(
    /** Сколько взносов до набора суммы. Ноль значит уже набрано или взноса нет. */
    val months: Int,
    /** Месяц набора суммы; null значит при таком взносе и бюджете не набрать. */
    val finish: YearMonth?,
    /** Сколько будет отложено к концу месяца [until], если срок задан. */
    val atUntil: Kop?,
    /**
     * Равномерный взнос, который набирает сумму к сроку [until] включительно: остаток поровну
     * по месяцам с округлением вверх до копейки. null без срока, после срока или когда сумма уже
     * набрана: советовать взнос нечего.
     */
    val monthlyToMakeIt: Kop?,
)

/**
 * Прогноз одной цели по месяцам (`B-540`).
 *
 * В каждом месяце цель получает не больше своего взноса [monthly] и не больше суммы на цели [budget]
 * этого месяца: бюджет приходит из движка уже с ростом (`GoalGrowth`). Срок [until] не обрывает взнос,
 * а только спрашивает, сколько наберётся к этому месяцу. Больше [maxMonths] месяцев не считаем.
 */
fun goalForecast(
    need: Kop,
    saved: Kop,
    monthly: Kop,
    from: YearMonth,
    until: YearMonth?,
    maxMonths: Int = 600,
    budget: (YearMonth) -> Kop,
): GoalForecast {
    val left = (need.v - saved.v).coerceAtLeast(0L)
    if (left <= 0L) {
        return GoalForecast(0, from, until?.let { Kop(minOf(saved.v, need.v)) }, null)
    }
    if (monthly.v <= 0L) {
        return GoalForecast(0, null, until?.let { Kop(saved.v.coerceAtLeast(0L)) }, null)
    }
    var acc = 0L
    var months = 0
    var finish: YearMonth? = null
    var atUntil: Kop? = null
    if (until != null && until < from) atUntil = Kop(saved.v.coerceAtLeast(0L))
    var ym = from
    val limit = maxMonths.coerceAtLeast(1)
    var step = 0
    while (step < limit) {
        if (finish != null && (until == null || atUntil != null || ym > until)) break
        if (finish == null) {
            val room = (left - acc).coerceAtLeast(0L)
            val give = minOf(monthly.v.coerceAtLeast(0L), budget(ym).v.coerceAtLeast(0L), room)
            acc += give
            months++
            if (acc >= left) finish = ym
        }
        if (until != null && ym == until) atUntil = Kop(saved.v + acc)
        ym = ym.plusMonths(1)
        step++
    }
    if (until != null && atUntil == null) atUntil = Kop(saved.v + acc)
    // Равномерный взнос, чтобы успеть к сроку: остаток делится на месяцы до срока включительно.
    val monthlyToMakeIt: Kop? = until?.let { u ->
        val monthsInTerm = (u.y - from.y) * 12 + (u.m - from.m) + 1
        if (monthsInTerm > 0) Kop(ceilDiv(left, monthsInTerm.toLong())) else null
    }
    return GoalForecast(months, finish, atUntil, monthlyToMakeIt)
}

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

/** Накопления: в режиме суммы считается дата, в режиме даты считается сумма. */
data class SavingsForecast(
    val mode: SavingsMode,
    val saved: Kop,
    val monthly: Kop,
    val target: Kop?,
    val until: YearMonth?,
    val months: Int,
    val paid: Kop,
    val left: Kop,
    val closeAt: YearMonth?,
    val atDate: Kop?,
)

/**
 * Прогноз накоплений в двух режимах (ответ владельца 05.12, `B-345`).
 *
 * «Знаю сумму»: [target] задана, считается [closeAt]. «Знаю дату»: [until] задана, считается
 * [atDate] (сколько будет на счёте к концу месяца цели). [from] это первый месяц, в котором
 * приходит взнос.
 */
fun savingsForecast(
    mode: SavingsMode,
    saved: Kop,
    monthly: Kop,
    from: YearMonth,
    until: YearMonth?,
    target: Kop?,
): SavingsForecast {
    if (mode == SavingsMode.DATE) {
        val months = until?.let { countMonths(from, it) } ?: 0
        val paid = Kop(monthly.v.coerceAtLeast(0L) * months)
        return SavingsForecast(
            mode = mode,
            saved = saved,
            monthly = monthly,
            target = target,
            until = until,
            months = months,
            paid = paid,
            left = Kop(0),
            closeAt = null,
            atDate = Kop(saved.v + paid.v),
        )
    }
    val goal = target ?: Kop(0)
    val left = Kop((goal.v - saved.v).coerceAtLeast(0L))
    if (left.v <= 0L) {
        return SavingsForecast(mode, saved, monthly, target, until, 0, Kop(0), Kop(0), from, null)
    }
    if (monthly.v <= 0L) {
        return SavingsForecast(mode, saved, monthly, target, until, 0, Kop(0), left, null, null)
    }
    val months = ((left.v + monthly.v - 1L) / monthly.v).toInt()
    val closeAt = from.plusMonths(months - 1)
    return SavingsForecast(mode, saved, monthly, target, until, months, left, left, closeAt, null)
}

/** Сколько месяцев от [from] до [to] включительно. Раньше начала значит ноль. */
private fun countMonths(from: YearMonth, to: YearMonth): Int {
    val diff = (to.y - from.y) * 12 + (to.m - from.m) + 1
    return diff.coerceAtLeast(0)
}
