package com.wolfpaw.consigliere3.core.plan

import com.wolfpaw.consigliere3.core.Kop
import com.wolfpaw.consigliere3.core.divRound

/** Месяц плана: сколько пришло, сколько ушло по обязательствам и сколько осталось на жизнь. */
data class PlanMonth(
    /** Деньги на начало месяца (пришли из прошлого). */
    val moneyStart: Kop,
    /** Остаток месяца до жизни: доходы минус обязательное, крупные траты, погашение карт и досрочка. */
    val remainder: Kop,
    /** Ровная сумма на жизнь по правилу сглаживания. Никогда не отрицательная. */
    val life: Kop,
    /** Ёмкость до применения уровня: может быть отрицательной, это и есть нехватка. */
    val capacity: Kop = life,
    /** Обязательства не покрываются даже при нулевой жизни. */
    val short: Boolean = capacity.v < 0L,
) {
    /** Деньги на конец месяца: станут началом следующего. */
    val moneyEnd: Kop get() = moneyStart + remainder - life

    /** Сколько не хватает при нулевой жизни; ноль, если хватает. */
    val shortage: Kop get() = if (capacity.v < 0L) Kop(-capacity.v) else Kop(0)
}

/**
 * Ровная сумма на жизнь для месяца [from] при деньгах на его начало [money] (FIN-SMOOTHING).
 *
 * Правило взято из книги владельца, лист «Расчёт»: сумма ровная, пока её выдерживает
 * любое будущее окно. Для каждой длины окна W считается среднее «деньги на начало плюс остатки месяцев
 * from..from+W−1, делённое на W»; берётся минимум. Ограничение ставится на конец окна, а не на каждый месяц,
 * поэтому внутри периода деньги могут уходить в минус и возвращаться.
 *
 * Проверено на 40 месяцах книги владельца с точностью до копейки.
 */
fun lifeAt(remainders: List<Kop>, from: Int, money: Kop): Kop {
    var sum = 0L
    var best = Long.MAX_VALUE
    for (w in 1..remainders.size - from) {
        sum += remainders[from + w - 1].v
        val avg = divRound(money.v + sum, w.toLong())
        if (avg < best) best = avg
    }
    return Kop(if (best == Long.MAX_VALUE) 0L else best)
}

/**
 * Весь план по остаткам месяцев и стартовым деньгам. Жизнь и деньги на начало считаются последовательно:
 * жизнь месяца зависит от денег на его начало и всех будущих остатков. Отрицательная ёмкость означает,
 * что даже при нулевых тратах обязательства не покрываются: это состояние «нехватка» с названной суммой,
 * а не отрицательная жизнь.
 */
fun planMonths(remainders: List<Kop>, startMoney: Kop): List<PlanMonth> {
    val out = ArrayList<PlanMonth>(remainders.size)
    var money = startMoney
    for (m in remainders.indices) {
        val capacity = lifeAt(remainders, m, money)
        val life = if (capacity.v < 0L) Kop(0) else capacity
        out += PlanMonth(money, remainders[m], life, capacity = capacity, short = capacity.v < 0L)
        money = money + remainders[m] - life
    }
    return out
}
