package com.wolfpaw.consigliere.core

/** Часть месяца от выплаты до выплаты и деньги на жизнь на неё. */
data class Part(val start: Date, val end: Date, val allotted: Kop) {
    val days: Int get() = (end.epochDay - start.epochDay + 1).toInt()
    fun contains(d: Date) = d >= start && d <= end
}

/** Распределить [total] пропорционально [weights] в целых рублях; остаток копеек — по наибольшим остаткам. */
fun splitByWeights(total: Kop, weights: List<Int>): List<Kop> {
    val sum = weights.sum().toLong()
    if (sum == 0L) return weights.map { 0L }
    val totalRub = divRound(total, 100)
    val exact = weights.map { totalRub * it }
    val floor = exact.map { it / sum }
    var rest = totalRub - floor.sum()
    val order = exact.indices.sortedByDescending { exact[it] % sum }
    val res = floor.toMutableList()
    for (i in order) { if (rest <= 0) break; res[i] += 1; rest-- }
    return res.map { it * 100 }
}

/**
 * Части месяца: границы — фактические дни выплат [paydays] внутри месяца (после переноса).
 * Деньги на жизнь [life] делятся по числу дней.
 */
fun splitMonth(ym: YearMonth, paydays: List<Date>, life: Kop, from: Date = ym.first): List<Part> {
    val starts = (listOf(from) + paydays.filter { it.ym == ym && it > from }).distinct().sorted()
    val bounds = starts.mapIndexed { i, s -> s to (if (i + 1 < starts.size) starts[i + 1].plusDays(-1) else ym.last) }
    val money = splitByWeights(life, bounds.map { (s, e) -> (e.epochDay - s.epochDay + 1).toInt() })
    return bounds.mapIndexed { i, (s, e) -> Part(s, e, money[i]) }
}

/** Куда уходит перерасход или сэкономленное: часть или месяц и на сколько меняются его деньги на жизнь. */
data class Shift(val label: String, val start: Date, val end: Date, val delta: Kop)

/**
 * FIN-OVERSPEND. Перерасход [amount] в части [idx] месяца:
 * — не больше [thresholdBp] (по умолчанию 25%) денег следующей части того же месяца → вычесть из неё;
 * — иначе (или следующая часть уже в другом месяце) → по дням на всё время от следующей части до конца
 *   узкого месяца [narrowEnd] включительно.
 * Сэкономленное и пришедшая негарантированная премия идут тем же путём с плюсом ([amount] < 0 — экономия).
 */
fun overspend(parts: List<Part>, idx: Int, amount: Kop, futureMonths: List<Pair<YearMonth, Kop>>, narrowEnd: YearMonth, thresholdBp: Int = 2500, mode: String? = null): List<Shift> {
    val next = parts.getOrNull(idx + 1)
    // Выбор пользователя: «next» — всё из следующей части, «spread» — по дням до узкого месяца,
    // «reserve» — из резерва: по дням на все будущие месяцы плана.
    if (mode == "next" && next != null) return listOf(Shift("part", next.start, next.end, -amount))
    if (mode == "reserve") return overspend(parts, idx, amount, futureMonths, futureMonths.maxOfOrNull { it.first } ?: narrowEnd, thresholdBp, "spread")
    if (mode == null && amount > 0 && next != null && amount * 10_000 <= next.allotted * thresholdBp) {
        return listOf(Shift("part", next.start, next.end, -amount))
    }
    // Крупный: по дням — оставшиеся части месяца и месяцы до узкого включительно.
    val spans = ArrayList<Triple<String, Date, Date>>()
    parts.drop(idx + 1).forEach { spans += Triple("part", it.start, it.end) }
    futureMonths.filter { it.first <= narrowEnd }.forEach { spans += Triple("month", it.first.first, it.first.last) }
    if (spans.isEmpty()) return emptyList()
    val share = splitByWeights(kotlin.math.abs(amount), spans.map { (_, s, e) -> (e.epochDay - s.epochDay + 1).toInt() })
    val sign = if (amount > 0) -1 else 1
    return spans.mapIndexed { i, (l, s, e) -> Shift(l, s, e, sign * share[i]) }
}
