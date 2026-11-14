package com.wolfpaw.consigliere.core

/**
 * Кредит или кредитная карта: остаток, годовая ставка, обязательный платёж.
 * [terms] — изменения условий «с даты» (задача №5), по возрастанию дат: [rateBp] и [payment] верны до первой записи.
 * [startsOn] — кредит открыт этой датой (после рефинансирования), [balance] — долг на эту дату; null — открыт с начала плана.
 * [closedOn] — кредит закрыт этой датой рефинансированием: остаток гасит новый кредит, платёж больше не освобождается.
 */
data class Loan(val name: String, val balance: Kop, val rateBp: Int, val payment: Kop, val day: Int = 25,
                val terms: List<LoanTerms> = emptyList(), val startsOn: Date? = null, val closedOn: Date? = null)

/** Месяц погашения: всего и по каждому кредиту ([pays] — по графику, [prepays] — досрочно). */
data class LoanMonth(val ym: YearMonth, val payments: Kop, val prepay: Kop, val balances: List<Kop>, val interest: Kop,
                     val pays: List<Kop> = emptyList(), val prepays: List<Kop> = emptyList(), val ints: List<Kop> = emptyList())

/**
 * Погашение (FIN-PAYOFF): каждый месяц — проценты и обязательные платежи, затем досрочка [extra]
 * плюс платежи уже закрытых кредитов идут по порядку [loans] (порядок задаёт стратегия: «сначала дорогие» и т. п.).
 * Проценты — месячные от остатка на начало, с округлением до копейки.
 */
fun payoff(loans: List<Loan>, extra: Kop, months: List<YearMonth>, once: Map<YearMonth, List<Pair<Int, Kop>>> = emptyMap(), order: List<Int> = loans.indices.toList()): List<LoanMonth> {
    val first = months.firstOrNull()
    // Кредит, который откроется позже начала расчёта, до своего месяца не имеет долга.
    val bal = loans.map { l -> if (l.startsOn != null && first != null && l.startsOn.ym > first) 0L else l.balance }.toLongArray()
    return months.map { ym ->
        var pays = 0L; var freed = 0L; var interest = 0L
        val each = LongArray(loans.size); val eachPre = LongArray(loans.size); val eachInt = LongArray(loans.size)
        loans.forEachIndexed { i, l ->
            val payDate = ym.day(l.day)
            val opens = l.startsOn?.ym
            if (opens != null) {
                if (ym < opens) return@forEachIndexed
                if (ym == opens && first != null && opens > first) bal[i] = l.balance
            }
            // Открыт, но первый платёж позже: долг есть, процентов и платежа нет.
            val firstPay = l.firstPayMonth()
            if (firstPay != null && ym < firstPay) return@forEachIndexed
            val closed = l.closedOn
            if (closed != null && (ym > closed.ym || (ym == closed.ym && payDate > closed))) { bal[i] = 0; return@forEachIndexed }
            if (bal[i] == 0L) { if (closed == null) freed += l.paymentOn(payDate); return@forEachIndexed }
            // Ставка периода — на его первый день (день после прошлого платежа): смена ставки в середине периода начинает действовать со следующего.
            val int = divRound(bal[i] * l.rateOn(ym.prev().day(l.day).plusDays(1)), 120_000)
            interest += int; eachInt[i] = int
            val need = bal[i] + int
            val pay = minOf(l.paymentOn(payDate), need)
            bal[i] = need - pay; pays += pay; each[i] = pay
            // Закрыт рефинансированием в этом месяце: всё, что осталось после платежа, гасит новый кредит.
            if (closed != null && ym == closed.ym) bal[i] = 0
        }
        var prep = 0L
        // Разовое погашение конкретного кредита (лист «Погасить»).
        once[ym]?.forEach { (i, amt) -> if (i in loans.indices) { val x = minOf(amt, bal[i]); bal[i] -= x; prep += x; eachPre[i] += x } }
        var budget = extra + freed
        for (i in order) {
            // Кредит, открытый рефинансированием, принимает досрочку только с месяца первого платежа.
            if (loans[i].firstPayMonth()?.let { ym < it } == true) continue
            val x = minOf(budget, bal[i]); bal[i] -= x; budget -= x; prep += x; eachPre[i] += x
        }
        LoanMonth(ym, pays, prep, bal.toList(), interest, each.toList(), eachPre.toList(), eachInt.toList())
    }
}

/** Месяц плана: всё, что пришло и ушло, и резерв на начало и на конец (FIN-RESERVE). */
data class PlanMonth(
    val ym: YearMonth,
    val income: Kop,
    /** Кредиты, платежи, досрочка, цели — всё обязательное и отложенное. */
    val fixed: Kop,
    val life: Kop,
    val reserveStart: Kop,
) {
    /** Резерв на конец = на начало + доходы − обязательное − жизнь. Его не трогать: он для следующих месяцев. */
    val reserveEnd: Kop get() = reserveStart + income - fixed - life
    val reserveDelta: Kop get() = reserveEnd - reserveStart
}

/**
 * Лесенка (FIN-STAIRCASE): на жизнь — одинаковая сумма каждый месяц до узкого месяца, где резерв опускается
 * ниже всего, затем ступенька. Сумма — наибольшая кратная [step], при которой резерв нигде не уходит в минус.
 */
fun staircase(flows: List<Triple<YearMonth, Kop, Kop>>, reserveStart: Kop, step: Kop = rub(100)): List<PlanMonth> {
    val n = flows.size
    val out = ArrayList<PlanMonth>(n)
    var i = 0; var bal = reserveStart
    while (i < n) {
        var best = Long.MAX_VALUE; var s = 0L
        for (j in i until n) {
            s += flows[j].second - flows[j].third
            val v = PlanMath.floorDiv(bal + s, (j - i + 1).toLong())
            best = minOf(best, PlanMath.floorDiv(v, step) * step)
        }
        var b = bal; var mn = Long.MAX_VALUE; var mj = i
        for (j in i until n) {
            b += flows[j].second - flows[j].third - best
            if (b <= mn) { mn = b; mj = j }
        }
        for (j in i..mj) {
            val (ym, inc, fix) = flows[j]
            out += PlanMonth(ym, inc, fix, best, bal)
            bal += inc - fix - best
        }
        i = mj + 1
    }
    return out
}

/** Узкий месяц для месяца [from]: конец ступеньки, где резерв минимален. */
fun narrowMonth(plan: List<PlanMonth>, from: YearMonth): YearMonth? {
    val start = plan.indexOfFirst { it.ym == from }.takeIf { it >= 0 } ?: return null
    val life = plan[start].life
    var k = start
    while (k + 1 < plan.size && plan[k + 1].life == life) k++
    return plan[k].ym
}

private object PlanMath {
    fun floorDiv(a: Long, b: Long): Long { val q = a / b; return if ((a % b != 0L) && ((a < 0) != (b < 0))) q - 1 else q }
}

/**
 * Порядок досрочки (FIN-PAYOFF-STRATEGY): rate — сначала дорогие, small — сначала маленькие,
 * free — сначала тот, что быстрее освободит платёж (остаток / платёж), custom — как в списке.
 */
fun payoffOrder(loans: List<Loan>, strategy: String): List<Int> = when (strategy) {
    "rate" -> loans.indices.sortedByDescending { loans[it].rateBp }
    "small" -> loans.indices.sortedBy { loans[it].balance }
    "free" -> loans.indices.sortedBy { if (loans[it].payment > 0) loans[it].balance * 1000 / loans[it].payment else Long.MAX_VALUE }
    else -> loans.indices.toList()
}
