package com.wolfpaw.consigliere.core.finance

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.model.Fact
import com.wolfpaw.consigliere.core.model.Profile

private val monthlyRef = Regex(""":\d{4}-\d{2}$""")

/** Дата списания меняется. Номер договора и месяц взноса остаются прежними. */
private fun loanMonth(ref: String, date: Date): String? {
    val prefix = ref.substringBefore(':')
    if ((prefix != "loan" && prefix != "prepay" && prefix != "loanprepay") || ':' !in ref) return null
    val normalized = if (prefix == "prepay") "loanprepay:" + ref.substringAfter(':') else ref
    return if (monthlyRef.containsMatchIn(normalized)) normalized else "$normalized:${date.ym}"
}

fun Fact.matchesPayment(ref: String, day: Date): Boolean {
    val key = loanMonth(ref, day)
    if (key != null) return key == loanMonth(this.ref, date)
    if (this.ref != ref) return false
    return date == day || movedTo == day ||
        (monthlyRef.containsMatchIn(ref) && (ref.startsWith("advance:") || ref.startsWith("salary:")))
}

fun Profile.changePayment(ref: String, day: Date, replacement: Fact?): Profile {
    val rest = facts.filterNot { it.matchesPayment(ref, day) }
    return copy(facts = if (replacement == null) rest else rest + replacement)
}

data class LoanCorrectionConflict(val ref: String, val choices: List<Fact>) {
    val early get() = ref.startsWith("loanprepay:")
    val loanId get() = ref.substringAfter(':').substringBeforeLast(':')
    val month get() = ref.substringAfterLast(':')
    fun description(p: Profile): String {
        val name = p.loans.firstOrNull { it.id.v == loanId }?.name ?: loanId
        val kind = if (early) "Досрочный взнос" else "Платёж"
        return "$name · $kind за " + month.takeLast(2) + "." + month.take(4)
    }
}

internal data class PaymentHistory(val facts: List<Fact>, val conflicts: List<LoanCorrectionConflict>)

/** Старые версии при правке A → B → C оставляли обе записи. Схлопываем только
 * непрерывную цепочку той же суммы или точный повтор. При разных суммах нужен выбор человека. */
internal fun paymentHistory(input: List<Fact>): PaymentHistory {
    val loans = input.groupBy { loanMonth(it.ref, it.date) }
    if (loans.none { (key, rows) -> key != null && rows.size > 1 }) return PaymentHistory(input, emptyList())
    val conflicts = mutableListOf<LoanCorrectionConflict>()
    val result = mutableListOf<Fact>()
    for ((key, group) in loans) {
        if (key == null || group.size == 1) {
            result.addAll(group)
            continue
        }
        val ordered = group.sortedBy { it.recordedAt }
        val first = ordered.first()
        var lastDay = first.movedTo ?: first.date
        val continuous = ordered.drop(1).all { next ->
            val to = next.movedTo ?: next.date
            val follows = (to == lastDay || next.date == lastDay && next.movedTo != null) &&
                kotlin.math.abs(next.amount.v) == kotlin.math.abs(first.amount.v)
            lastDay = to
            follows
        }
        if (!continuous) {
            conflicts += LoanCorrectionConflict(key, ordered)
        } else {
            result += ordered.last().copy(ref = key, date = first.date, movedTo = lastDay.takeUnless { it == first.date })
        }
    }
    return PaymentHistory(result, conflicts)
}

fun Profile.loanCorrectionConflicts(): List<LoanCorrectionConflict> = paymentHistory(facts).conflicts
