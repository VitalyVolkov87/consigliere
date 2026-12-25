package com.wolfpaw.consigliere.core.finance

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.divRound
import com.wolfpaw.consigliere.core.model.WithholdKind
import com.wolfpaw.consigliere.core.model.Withholding
import com.wolfpaw.consigliere.core.model.Profile

/**
 * Удержание из выплаты в снимке: алименты, исполнительный лист, взнос или заём.
 *
 * [payment] это сумма выплаты до удержания (уже после НДФЛ), [withheld] сколько удержано,
 * [uncovered] сколько хотелось удержать, но не дал предел выплаты. Строки идут по датам выплат
 * и в порядке удержаний профиля.
 */
data class FinanceWithholdingLine(
    val withholdingId: String,
    val name: String,
    val paymentDate: Date,
    val paymentTitle: String,
    val paymentRef: String,
    val payment: Kop,
    val withheld: Kop,
    val uncovered: Kop,
)

/** Одна выплата, с которой может удержать профиль: заработок или пенсия. */
internal data class FinanceWithholdPayment(
    val date: Date,
    val title: String,
    val amount: Kop,
    val ref: String,
    val account: String,
)

/** Итог удержаний: строки снимка, строки календаря и проводки книги. */
internal data class FinanceProfileWithholdings(
    val lines: List<FinanceWithholdingLine> = emptyList(),
    val entries: List<FinanceCalendarEntry> = emptyList(),
    val operations: List<FinanceOperation> = emptyList(),
)

/**
 * Удержания из выплат по правилам ТЗ 2.0 и проверенных старых чисел (FIN-WITHHOLD).
 *
 * База это заработок (аванс, зарплата, премии, отпускные, больничные) и пенсия. Аренда, кэшбэк,
 * проценты и вычет в базу не входят: сюда приходят уже только подходящие выплаты.
 *
 * - Доля берётся с каждой выплаты и округляется на каждой выплате отдельно ([divRound]).
 * - Твёрдая сумма уходит один раз в месяц с первой выплаты, где удержание действует; остаток
 *   твёрдой суммы уменьшается только на удержанное.
 * - Предел один на выплату, а не на каждое удержание: если среди действующих есть алименты,
 *   предел всей выплаты 70 процентов, иначе половина (ст. 138 ТК). Удержания идут в порядке
 *   профиля; не влезшее в предел показывается в [FinanceWithholdingLine.uncovered].
 * - Удержание действует с даты [Withholding.from] по [Withholding.until] включительно;
 *   в месяце удержание берётся, только если действует на дату выплаты.
 *
 * Удержанное уменьшает деньги месяца и счёт, с которого пришла выплата: строка календаря
 * `withhold:<id>:<ref выплаты>` и проводка книги с тем же ключом. Доход и начисление при этом
 * не переписываются: человек видит начисленное и удержанное отдельно.
 */
internal fun financeWithholdings(
    profile: Profile,
    payments: List<FinanceWithholdPayment>,
): FinanceProfileWithholdings {
    if (profile.withholdings.isEmpty() || payments.isEmpty()) return FinanceProfileWithholdings()
    val byMonth = payments
        .filter { it.amount.v > 0L }
        .sortedWith(compareBy({ it.date }, { it.ref }))
        .groupBy { it.date.ym }
    val lines = ArrayList<FinanceWithholdingLine>()
    val entries = ArrayList<FinanceCalendarEntry>()
    val operations = ArrayList<FinanceOperation>()
    for ((ym, monthPayments) in byMonth.toSortedMap()) {
        val active: List<Withholding> = profile.withholdings.filter { it.active(ym) }
        if (active.isEmpty()) continue
        val fixedLeft = LinkedHashMap<String, Long>()
        active.forEach { fixedLeft[it.id.v] = it.amount.v }
        for (pay in monthPayments) {
            val onThis = active.filter { it.active(pay.date) }
            if (onThis.isEmpty()) continue
            // Предел один на выплату: алименты поднимают его всей выплате до 70 процентов.
            var left = onThis.maxOf { holdLimit(it, pay.amount).v }
            for (wh in onThis) {
                val rest = fixedLeft[wh.id.v] ?: 0L
                val fixed = if (rest > 0L) rest else 0L
                val share = divRound(pay.amount.v * wh.shareBp.v, 10_000L)
                val wanted = share + fixed
                val held = minOf(wanted, left)
                left -= held
                fixedLeft[wh.id.v] = rest - minOf(fixed, held)
                lines += FinanceWithholdingLine(
                    withholdingId = wh.id.v,
                    name = wh.name,
                    paymentDate = pay.date,
                    paymentTitle = pay.title,
                    paymentRef = pay.ref,
                    payment = pay.amount,
                    withheld = Kop(held),
                    uncovered = Kop(wanted - held),
                )
            }
        }
    }
    for (line in lines) {
        if (line.withheld.v <= 0L) continue
        val pay = payments.firstOrNull { it.ref == line.paymentRef && it.date == line.paymentDate } ?: continue
        val ref = "withhold:${line.withholdingId}:${line.paymentRef}"
        val title = "Удержание: ${line.name}"
        entries += FinanceCalendarEntry(line.paymentDate, Kop(-line.withheld.v), ref, line.paymentDate.ym, title)
        operations += FinanceOperation(
            id = ref,
            kind = FinanceOperationKind.EXPENSE,
            date = line.paymentDate,
            postings = listOf(FinancePosting(pay.account, own = Kop(-line.withheld.v))),
            purpose = title,
        )
    }
    return FinanceProfileWithholdings(lines = lines, entries = entries, operations = operations)
}

/** Предел удержания с одной выплаты: на детей до 70 процентов, на остальное до половины (ст. 138 ТК). */
private fun holdLimit(wh: Withholding, payment: Kop): Kop =
    if (wh.kind == WithholdKind.ALIMONY) Kop(payment.v * 70L / 100L) else Kop(payment.v / 2L)
