package com.wolfpaw.consigliere.core.finance

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.model.Fact
import com.wolfpaw.consigliere.core.model.OneOffKind
import com.wolfpaw.consigliere.core.model.Profile

/**
 * Факт плановой строки, приведённый к постоянному ключу чистого ядра.
 *
 * Файлы прежних версий пишут ключ строки без месяца: `bill:kom`, `loan:<id>`, `prepay:<id>`,
 * `income:<id>`, `pension:<id>`, `oneoff:<id>`. У чистого ядра тот же ключ содержит расчётный
 * месяц: `bill:kom:2026-01`, `loan:<id>:2026-01`, `income:<id>:2026-01`. Старый ключ
 * дополняется месяцем плановой даты факта, ключ с месяцем остаётся как есть. Факт премии
 * старого образца `bonus:<работа>:<дата>` без названия находит единственную премию этого дня.
 *
 * [movedTo] сдвигает только дату денег, [ref] и расчётный месяц строки не меняются.
 */
internal data class FinanceResolvedFact(
    val source: String,
    val ref: String,
    val date: Date,
    val amount: Kop,
    val movedTo: Date?,
) {
    val newDate: Date get() = movedTo ?: date
    val key: Pair<String, Date> get() = ref to date
}

/** Итог применения фактов к операциям книги: какие ключи нашли свою строку и что не вышло. */
internal data class FinanceFactsOperations(
    val operations: List<FinanceOperation>,
    val matched: Set<Pair<String, Date>>,
    val gaps: List<FinanceGap>,
)

/** Итог применения фактов к строкам календаря. */
internal data class FinanceFactsEntries(
    val entries: List<FinanceCalendarEntry>,
    val matched: Set<Pair<String, Date>>,
    val gaps: List<FinanceGap>,
)

/**
 * Факты профиля в чистом ядре (решение владельца, `B-434`, `B-708`, `B-680`).
 *
 * Факт заменяет сумму одной плановой строки и, если задано [Fact.movedTo], её дату; правило
 * следующего месяца не меняется. Расходы читаются по модулю (старые файлы могли записать минус),
 * доходы остаются со своим знаком. Нулевой факт убирает строку: денег в этот день не было.
 * Факт, который не нашёл строку, это blocking gap [FinanceGapCode.FACT_OUT_OF_SLICE]; нулевой
 * факт без строки допускается: он подтверждает, что выплаты не было (так записаны нулевые
 * отпускные месяцы старого расчётного листка).
 *
 * Факт меняет денежную строку, а не начисление: оклад, НДФЛ и график кредита остаются
 * расчётными, а расхождение с ними покажет сверка. Факты на переводы, кредитные карты,
 * кэшбэк, проценты и вычет в срез не входят: это отдельные blocking gap, а не тихий пропуск.
 */
internal object FinanceFacts {
    private val monthSuffix = Regex(""":\d{4}-\d{2}$""")

    /** Семейства ключей, которые факт умеет заменять в этом срезе. */
    private val supportedPrefixes = listOf(
        "bill:", "loan:", "prepay:", "loanprepay:", "series:",
        "advance:", "salary:", "bonus:", "vacation:", "sick:",
        "income:", "pension:", "tax:", "oneoff:", "financebuy:", "cardmin:",
    )

    /** Ключи, которые существуют в старом плане, но в чистом срезе фактом не меняются. */
    private val unsupportedPrefixes = listOf(
        "card:", "card-cash:", "cardbuy:", "cardpay:", "cardcash:", "financecardpay:",
        "cashback:", "interest:", "deduction:",
    )

    /**
     * Разобрать факты профиля в пределах расчётного горизонта [planStart]..[calcLast].
     * Факты прошлого до начала плана и дальше горизонта не входят: старый план прошлое не
     * переписывает. Нулевые факты не требуют строки, ненулевые требуют её на этапе применения.
     */
    fun resolve(profile: Profile, planStart: YearMonth, calcLast: YearMonth, input: List<Fact> = paymentHistory(profile.facts).facts): List<FinanceResolvedFact> {
        if (profile.facts.isEmpty()) return emptyList()
        val first = planStart.first
        val last = calcLast.last
        return input.mapNotNull { fact ->
            if (fact.date < first || fact.date > last) return@mapNotNull null
            FinanceResolvedFact(fact.ref, resolveRef(profile, fact), fact.date, fact.amount, fact.movedTo)
        }
    }

    /** Проверка факта до применения: неподдерживаемый ключ, перенос вне горизонта, дубль. */
    fun validate(facts: List<FinanceResolvedFact>, planStart: YearMonth, calcLast: YearMonth): List<FinanceGap> {
        if (facts.isEmpty()) return emptyList()
        val first = planStart.first
        val last = calcLast.last
        val gaps = ArrayList<FinanceGap>()
        val seen = HashSet<Pair<String, Date>>()
        for (f in facts) {
            val bad = unsupportedPrefixes.any { f.source.startsWith(it) } ||
                unsupportedPrefixes.any { f.ref.startsWith(it) } ||
                supportedPrefixes.none { f.ref.startsWith(it) }
            if (bad) {
                gaps += FinanceGap(FinanceGapCode.FACT_OUT_OF_SLICE, detail = "факт ${f.source} на ${f.date}: вид не входит в срез")
                continue
            }
            if (f.movedTo != null && (f.movedTo < first || f.movedTo > last)) {
                gaps += FinanceGap(FinanceGapCode.FACT_OUT_OF_SLICE, detail = "факт ${f.source} на ${f.date}: перенос ${f.movedTo} вне горизонта")
                continue
            }
            if (!seen.add(f.key)) {
                gaps += FinanceGap(FinanceGapCode.FACT_OUT_OF_SLICE, detail = "факт ${f.ref} на ${f.date} записан дважды")
            }
        }
        return gaps
    }

    private fun resolveRef(profile: Profile, fact: Fact): String {
        val ref = fact.ref
        val ym = fact.date.ym
        return when {
            ref.startsWith("oneoff:op:") -> ref
            ref.startsWith("oneoff:") -> {
                val id = ref.removePrefix("oneoff:")
                when (profile.oneOffs.firstOrNull { it.id.v == id }?.kind) {
                    OneOffKind.SPEND -> "financebuy:$id"
                    OneOffKind.CARD_PAY -> "financecardpay:$id"
                    else -> "oneoff:$id"
                }
            }
            (ref.startsWith("bill:") || ref.startsWith("loan:")) && !monthSuffix.containsMatchIn(ref) -> "$ref:$ym"
            ref.startsWith("prepay:") -> "loanprepay:${ref.removePrefix("prepay:")}:$ym"
            (ref.startsWith("income:") || ref.startsWith("pension:")) && !monthSuffix.containsMatchIn(ref) -> "$ref:$ym"
            else -> ref
        }
    }

    /** Старый ключ премии без названия `bonus:<работа>:<дата>` находит премию этого дня. */
    private fun bonusAlias(actual: String, factRef: String): Boolean =
        factRef.startsWith("bonus:") && actual.startsWith("$factRef:")

    // Факт может сдвинуть дату или убрать строку, но не меняет её ключ и позицию.
    // Для старых премий сохраняем поиск по префиксу в исходном порядке.
    private inline fun candidates(size: Int, facts: List<FinanceResolvedFact>, ref: (Int) -> String):
        (FinanceResolvedFact) -> Iterable<Int> {
        val all = 0 until size
        if (facts.size < 2) return { all }
        val wanted = facts.associate { it.ref to mutableListOf<Int>() }
        for (i in all) wanted[ref(i)]?.add(i)
        return { f -> if (f.ref.startsWith("bonus:")) all else wanted.getValue(f.ref) }
    }

    private fun opMatches(op: FinanceOperation, fact: FinanceResolvedFact): Boolean =
        (op.date == fact.date || stablePayment(op.id, fact)) && (op.id == fact.ref || bonusAlias(op.id, fact.ref))

    private fun entryMatches(entry: FinanceCalendarEntry, fact: FinanceResolvedFact): Boolean =
        (entry.date == fact.date || stablePayment(entry.ref, fact)) &&
            (entry.ref == fact.ref || bonusAlias(entry.ref, fact.ref))

    // Перенос рабочего дня меняет расчётную дату, но не работодателя и месяц выплаты.
    private fun stablePayment(ref: String, fact: FinanceResolvedFact): Boolean =
        ref == fact.ref && (ref.startsWith("vacation:") || monthSuffix.containsMatchIn(ref) &&
            (ref.startsWith("salary:") || ref.startsWith("advance:") || ref.startsWith("loan:") || ref.startsWith("loanprepay:")))

    /**
     * Заменить суммы и даты плановых операций. Несколько строк одного дня делят сумму факта
     * пропорционально расчёту (как старый план делил платёж между счетами). Переводы,
     * сверки и операции с долгом карты фактом не меняются.
     */
    fun applyOperations(ops: List<FinanceOperation>, facts: List<FinanceResolvedFact>): FinanceFactsOperations {
        if (facts.isEmpty() || ops.isEmpty()) return FinanceFactsOperations(ops, emptySet(), emptyList())
        val gaps = ArrayList<FinanceGap>()
        val result = ops.toMutableList()
        val removed = HashSet<Int>()
        val matched = HashSet<Pair<String, Date>>()
        val candidates = candidates(result.size, facts) { result[it].id }
        for (f in facts) {
            val indices = candidates(f).filter { it !in removed && opMatches(result[it], f) }
            if (indices.isEmpty()) continue
            val chosen = indices.filter {
                val kind = result[it].kind
                kind != FinanceOperationKind.TRANSFER && kind != FinanceOperationKind.MONEY_CHECK &&
                    kind != FinanceOperationKind.DEBT_CHECK && result[it].postings.none { p -> p.debt.v != 0L }
            }
            if (chosen.isEmpty()) {
                gaps += FinanceGap(FinanceGapCode.FACT_OUT_OF_SLICE, detail = "факт ${f.source} на ${f.date}: перевод или долг фактом не меняются")
                continue
            }
            val totals = chosen.map { idx -> result[idx].postings.sumOf { it.own.v } }
            if (f.amount.v < 0L && totals.any { it > 0L }) {
                gaps += FinanceGap(FinanceGapCode.FACT_OUT_OF_SLICE, detail = "факт ${f.source} на ${f.date}: доход не может быть отрицательным")
                continue
            }
            matched += f.key
            val absolute = if (f.amount.v == 0L) 0L else kotlin.math.abs(f.amount.v)
            val weights = totals.map { kotlin.math.abs(it) }
            val weightSum = weights.sum().coerceAtLeast(1L)
            var given = 0L
            chosen.forEachIndexed { k, idx ->
                val share = if (k == chosen.lastIndex) absolute - given else absolute * weights[k] / weightSum
                given += share
                val newTotal = (if (totals[k] < 0L) -1L else 1L) * share
                if (newTotal == 0L) {
                    removed += idx
                } else {
                    result[idx] = result[idx].copy(
                        date = f.newDate,
                        postings = scaleOwn(result[idx].postings, newTotal),
                    )
                }
            }
        }
        return FinanceFactsOperations(
            operations = result.filterIndexed { i, _ -> i !in removed },
            matched = matched,
            gaps = gaps,
        )
    }

    /** Заменить суммы и даты строк календаря; [ym] и [ref] строки при переносе не меняются. */
    fun applyEntries(entries: List<FinanceCalendarEntry>, facts: List<FinanceResolvedFact>): FinanceFactsEntries {
        if (facts.isEmpty() || entries.isEmpty()) return FinanceFactsEntries(entries, emptySet(), emptyList())
        val gaps = ArrayList<FinanceGap>()
        val result = entries.toMutableList()
        val removed = HashSet<Int>()
        val matched = HashSet<Pair<String, Date>>()
        val candidates = candidates(result.size, facts) { result[it].ref }
        for (f in facts) {
            val indices = candidates(f).filter { it !in removed && entryMatches(result[it], f) }
            if (indices.isEmpty()) continue
            val totals = indices.map { result[it].amount.v }
            if (f.amount.v < 0L && totals.any { it > 0L }) {
                gaps += FinanceGap(FinanceGapCode.FACT_OUT_OF_SLICE, detail = "факт ${f.source} на ${f.date}: доход не может быть отрицательным")
                continue
            }
            matched += f.key
            val absolute = if (f.amount.v == 0L) 0L else kotlin.math.abs(f.amount.v)
            val weights = totals.map { kotlin.math.abs(it) }
            val weightSum = weights.sum().coerceAtLeast(1L)
            var given = 0L
            indices.forEachIndexed { k, idx ->
                val share = if (k == indices.lastIndex) absolute - given else absolute * weights[k] / weightSum
                given += share
                val newAmount = (if (totals[k] < 0L) -1L else 1L) * share
                if (newAmount == 0L) {
                    removed += idx
                } else {
                    result[idx] = result[idx].copy(date = f.newDate, amount = Kop(newAmount))
                }
            }
        }
        return FinanceFactsEntries(
            entries = result.filterIndexed { i, _ -> i !in removed },
            matched = matched,
            gaps = gaps,
        )
    }

    /** Сумма с тем же знаком, что у старой: расходы по модулю факта, доходы как записано. */
    private fun signed(old: Long, factAmount: Long): Long =
        if (old < 0L) -kotlin.math.abs(factAmount) else factAmount

    private fun scaleOwn(postings: List<FinancePosting>, newTotal: Long): List<FinancePosting> {
        if (postings.isEmpty()) return postings
        if (postings.size == 1) return listOf(postings[0].copy(own = Kop(newTotal)))
        val total = postings.sumOf { it.own.v }
        if (total == 0L) return postings
        var given = 0L
        val scaled = postings.mapIndexed { i, p ->
            val own = if (i == postings.lastIndex) newTotal - given else newTotal * p.own.v / total
            given += own
            p.copy(own = Kop(own))
        }
        return scaled.filter { it.own.v != 0L || it.debt.v != 0L }
    }

    /**
     * Выплаты работы после факта: [FinanceSalaryPayment.amount] и дата берутся из факта,
     * [FinanceSalaryPayment.gross] и НДФЛ остаются расчётными по условиям. Нулевой факт убирает
     * выплату из снимка так же, как из календаря.
     */
    fun adjustedPayments(
        payments: List<FinanceSalaryPayment>,
        facts: List<FinanceResolvedFact>,
        matched: Set<Pair<String, Date>>,
    ): List<FinanceSalaryPayment> {
        if (facts.isEmpty() || payments.isEmpty()) return payments
        val used = facts.filter { it.key in matched }
        if (used.isEmpty()) return payments
        val out = ArrayList<FinanceSalaryPayment>(payments.size)
        for (p in payments) {
            val f = used.firstOrNull { (it.date == p.date || stablePayment(p.ref, it)) && (it.ref == p.ref || bonusAlias(p.ref, it.ref)) }
            if (f == null) {
                out += p
            } else if (f.amount.v != 0L) {
                out += p.copy(date = f.newDate, amount = Kop(kotlin.math.abs(f.amount.v)))
            }
        }
        return out.sortedWith(compareBy({ it.date }, { it.ref }))
    }

    /** Поступления и налоги после факта: сумма и дата заменяются, знак строки сохраняется. */
    fun adjustedReceipts(
        receipts: List<FinanceReceipt>,
        facts: List<FinanceResolvedFact>,
        matched: Set<Pair<String, Date>>,
    ): List<FinanceReceipt> {
        if (facts.isEmpty() || receipts.isEmpty()) return receipts
        val used = facts.filter { it.key in matched }
        if (used.isEmpty()) return receipts
        val out = ArrayList<FinanceReceipt>(receipts.size)
        for (r in receipts) {
            val f = used.firstOrNull { it.date == r.date && it.ref == r.ref }
            if (f == null) {
                out += r
            } else {
                val amount = signed(r.amount.v, f.amount.v)
                if (amount != 0L) out += r.copy(date = f.newDate, amount = Kop(amount))
            }
        }
        return out.sortedWith(compareBy({ it.date }, { it.ref }))
    }

    /** Вхождения серий после факта: сумма по модулю, дата сдвигается, ключ остаётся исходным. */
    fun adjustedSeriesEntries(
        entries: List<FinanceSeriesEntry>,
        facts: List<FinanceResolvedFact>,
        matched: Set<Pair<String, Date>>,
    ): List<FinanceSeriesEntry> {
        if (facts.isEmpty() || entries.isEmpty()) return entries
        val used = facts.filter { it.key in matched }
        if (used.isEmpty()) return entries
        val out = ArrayList<FinanceSeriesEntry>(entries.size)
        for (e in entries) {
            val f = used.firstOrNull { it.date == e.date && it.ref == e.ref && e.kind != FinanceSeriesKind.TRANSFER }
            if (f == null) {
                out += e
            } else if (f.amount.v != 0L) {
                out += e.copy(date = f.newDate, amount = Kop(kotlin.math.abs(f.amount.v)))
            }
        }
        return out.sortedWith(compareBy({ it.date }, { it.ref }))
    }
}
