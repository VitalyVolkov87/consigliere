package com.wolfpaw.consigliere.core.finance

import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth

/*
 * Целевой срез единого календаря 0.9 (ТЗ 2.0, §6.2, пункты 6-7 и G03-G04).
 *
 * Здесь: равные взносы до срока и фиксированный взнос с первой достижимой датой, очередь
 * целей, раздача только реально свободного ресурса без двойного расхода, политики CUT_LIFE
 * и PROTECT_LIFE с неприкосновенными обязательными платежами, защищённый резерв и покупка
 * из него как одна внешняя трата. Чего ещё нет: индексации стоимости, подушки от базы,
 * взносов по расписанию и полного сценария профиля.
 */

/** Цель: стоимость [target], уже отложено [saved], срок [due], приоритет (меньше - раньше) и фиксированный взнос. */
data class FinanceCalendarGoal(
    val id: String,
    val target: Kop,
    val saved: Kop = Kop(0),
    val due: YearMonth,
    val priority: Int = 0,
    /** Ноль значит равные взносы до срока. */
    val monthly: Kop = Kop(0),
) {
    val left: Kop get() = Kop(maxOf(0L, target.v - saved.v))
}

data class FinanceCalendarGoalMonth(val ym: YearMonth, val amount: Kop)

object FinanceCalendarGoals {
    /** Равные взносы: floor(остаток / число дат), остаток копеек забирает последняя дата. */
    fun equal(left: Kop, from: YearMonth, due: YearMonth): List<FinanceCalendarGoalMonth> {
        if (left.v <= 0L) return emptyList()
        val n = monthsBetween(from, due) + 1
        if (n <= 0) return listOf(FinanceCalendarGoalMonth(from, left))
        val base = left.v / n
        val rem = left.v % n
        return (0 until n).map { i ->
            FinanceCalendarGoalMonth(monthShift(from, i), Kop(if (i == n - 1) base + rem else base))
        }
    }

    /** Фиксированный взнос: последняя дата закрывает точно остаток, её месяц и есть первая достижимая дата. */
    fun fixed(left: Kop, monthly: Kop, from: YearMonth): List<FinanceCalendarGoalMonth> {
        if (left.v <= 0L || monthly.v <= 0L) return emptyList()
        val n = ((left.v + monthly.v - 1L) / monthly.v).toInt()
        return (0 until n).map { i ->
            FinanceCalendarGoalMonth(monthShift(from, i), Kop(if (i == n - 1) left.v - monthly.v * (n - 1L) else monthly.v))
        }
    }

    fun plan(goal: FinanceCalendarGoal, from: YearMonth): List<FinanceCalendarGoalMonth> =
        if (goal.monthly.v > 0L) fixed(goal.left, goal.monthly, from) else equal(goal.left, from, goal.due)

    /** Раздать [free] по целям в порядке приоритета, затем ID. Больше остатка цель не получает. */
    fun queue(free: Kop, goals: List<FinanceCalendarGoal>): Map<String, Kop> {
        var rest = maxOf(0L, free.v)
        val out = LinkedHashMap<String, Kop>()
        val ordered = goals.sortedWith(compareBy({ it.priority }, { it.id }))
        for (goal in ordered) {
            val give = minOf(rest, goal.left.v)
            out[goal.id] = Kop(give)
            rest -= give
        }
        return out
    }
}

enum class FinanceCalendarShortagePolicy { CUT_LIFE, PROTECT_LIFE }

/** Сколько просит цель в месяце: [need] и её [priority] (меньше - раньше). */
data class FinanceCalendarGoalAsk(val id: String, val need: Kop, val priority: Int = 0)

/** Месячные заявки: доход, обязательные платежи, свободные траты, цели и добровольная досрочка. */
data class FinanceCalendarClaims(
    val income: Kop,
    val mandatory: Kop,
    val life: Kop,
    val goals: List<FinanceCalendarGoalAsk> = emptyList(),
    val prepay: Kop = Kop(0),
    val policy: FinanceCalendarShortagePolicy = FinanceCalendarShortagePolicy.CUT_LIFE,
)

data class FinanceCalendarAllocation(
    /** Сколько обязательных платежей начислилось: эта сумма не уменьшается политикой. */
    val mandatoryDue: Kop,
    /** Сколько из них реально покрыто доходом. */
    val mandatoryPaid: Kop,
    val life: Kop,
    val goals: Map<String, Kop>,
    val prepay: Kop,
    /** Не покрытая доходом часть обязательных платежей. */
    val deficit: Kop,
    val warnings: List<String>,
) {
    /** Распределено денег: не больше дохода, каждая копейка один раз. */
    val spent: Kop get() = Kop(mandatoryPaid.v + life.v + goals.values.sumOf { it.v } + prepay.v)
}

object FinanceCalendarQueue {
    /**
     * Раздать доход месяца по заявкам.
     *
     * Обязательные платежи не уменьшаются: они всегда стоят в [FinanceCalendarAllocation.mandatoryDue],
     * а нехватка дохода видна как [FinanceCalendarAllocation.deficit], а не как отмена платежа.
     * CUT_LIFE сначала режет свободные траты (цели идут раньше них, добровольная досрочка тоже),
     * и лишь когда траты уже нулевые, уменьшает досрочку с предупреждением. PROTECT_LIFE сначала
     * режет добровольную досрочку. Цели в обеих политиках получают по приоритету, затем по ID.
     */
    fun allocate(claims: FinanceCalendarClaims): FinanceCalendarAllocation {
        require(claims.income.v >= 0L) { "доход не может быть отрицательным" }
        require(claims.mandatory.v >= 0L && claims.life.v >= 0L && claims.prepay.v >= 0L) { "заявка отрицательна" }
        require(claims.goals.map { it.id }.distinct().size == claims.goals.size) { "цель записана дважды" }
        var rest = claims.income.v
        val mandatoryPaid = minOf(rest, claims.mandatory.v)
        rest -= mandatoryPaid
        val deficit = claims.mandatory.v - mandatoryPaid
        var lifePaid = 0L
        var prepayPaid = 0L
        val goalPaid = LinkedHashMap<String, Long>()
        val ordered = claims.goals.sortedWith(compareBy({ it.priority }, { it.id }))
        when (claims.policy) {
            FinanceCalendarShortagePolicy.PROTECT_LIFE -> {
                lifePaid = minOf(rest, claims.life.v)
                rest -= lifePaid
                for (goal in ordered) {
                    val give = minOf(rest, goal.need.v)
                    goalPaid[goal.id] = give
                    rest -= give
                }
                prepayPaid = minOf(rest, claims.prepay.v)
                rest -= prepayPaid
            }
            FinanceCalendarShortagePolicy.CUT_LIFE -> {
                for (goal in ordered) {
                    val give = minOf(rest, goal.need.v)
                    goalPaid[goal.id] = give
                    rest -= give
                }
                prepayPaid = minOf(rest, claims.prepay.v)
                rest -= prepayPaid
                lifePaid = minOf(rest, claims.life.v)
                rest -= lifePaid
            }
        }
        val warnings = ArrayList<String>()
        if (deficit > 0L) warnings += "Обязательные платежи не покрыты на $deficit копеек"
        if (lifePaid < claims.life.v) warnings += "Свободные траты уменьшены на ${claims.life.v - lifePaid} копеек"
        val goalNeed = claims.goals.sumOf { it.need.v }
        val goalGiven = goalPaid.values.sum()
        if (goalGiven < goalNeed) warnings += "Взносы в цели уменьшены на ${goalNeed - goalGiven} копеек"
        if (prepayPaid < claims.prepay.v) warnings += "Добровольная досрочка уменьшена на ${claims.prepay.v - prepayPaid} копеек"
        return FinanceCalendarAllocation(
            mandatoryDue = claims.mandatory,
            mandatoryPaid = Kop(mandatoryPaid),
            life = Kop(lifePaid),
            goals = goalPaid.mapValues { Kop(it.value) },
            prepay = Kop(prepayPaid),
            deficit = Kop(deficit),
            warnings = warnings,
        )
    }
}

/** Доступные деньги и защищённый резерв. Капитал это их сумма: перевод в резерв его не меняет. */
data class FinanceCalendarEnvelope(val liquid: Kop, val reserved: Kop = Kop(0)) {
    val capital: Kop get() = liquid + reserved
}

/** Итог покупки: из резерва, из доступных денег, одна внешняя трата и чего не хватило. */
data class FinanceCalendarGoalPayment(
    val envelope: FinanceCalendarEnvelope,
    val fromReserve: Kop,
    val fromLiquid: Kop,
    val externalSpend: Kop,
    val missing: Kop = Kop(0),
)

object FinanceCalendarGoalMoney {
    /** Взнос в защищённый резерв: свободные деньги уменьшаются, капитал не падает. */
    fun contribute(envelope: FinanceCalendarEnvelope, amount: Kop): FinanceCalendarEnvelope {
        require(amount.v >= 0L) { "взнос не может быть отрицательным" }
        require(amount.v <= envelope.liquid.v) { "взнос больше доступных денег" }
        return envelope.copy(liquid = envelope.liquid - amount, reserved = envelope.reserved + amount)
    }

    /**
     * Оплата из накопленного: сначала резерв, затем доступные деньги. [externalSpend] - одна
     * внешняя трата, ровно на неё падает капитал. Свободные деньги не уменьшаются второй раз.
     */
    fun pay(envelope: FinanceCalendarEnvelope, price: Kop): FinanceCalendarGoalPayment {
        require(price.v >= 0L) { "цена не может быть отрицательной" }
        val fromReserve = minOf(envelope.reserved.v, price.v)
        val rest = price.v - fromReserve
        val fromLiquid = minOf(envelope.liquid.v, rest)
        val missing = rest - fromLiquid
        return FinanceCalendarGoalPayment(
            envelope = FinanceCalendarEnvelope(envelope.liquid - Kop(fromLiquid), envelope.reserved - Kop(fromReserve)),
            fromReserve = Kop(fromReserve),
            fromLiquid = Kop(fromLiquid),
            externalSpend = Kop(price.v - missing),
            missing = Kop(missing),
        )
    }
}

private fun monthsBetween(a: YearMonth, b: YearMonth): Int = (b.y - a.y) * 12 + (b.m - a.m)

private fun monthShift(ym: YearMonth, n: Int): YearMonth {
    val z = ym.y * 12 + (ym.m - 1) + n
    return YearMonth(z / 12, z % 12 + 1)
}
