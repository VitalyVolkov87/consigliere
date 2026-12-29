package com.wolfpaw.consigliere.core.finance

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop

/** Проводка по одному счёту. Свои деньги и долг меняются независимо. */
data class FinancePosting(
    val account: String,
    val own: Kop = Kop(0),
    val debt: Kop = Kop(0),
)

/** Вид операции. [MONEY_CHECK] и [DEBT_CHECK] - вычисленные поправки сверки, не движения счёта. */
enum class FinanceOperationKind {
    INCOME,
    EXPENSE,
    PURCHASE,
    REFUND,
    TRANSFER,
    PAYMENT,
    MONEY_CHECK,
    DEBT_CHECK,
    OTHER,
}

/**
 * Разовая операция или эффект экземпляра.
 *
 * [budget] - изменение использования свободного бюджета: покупка плюс, возврат минус.
 * [link] - ID покупки, возврата, экземпляра или среза. [externalKey] - внешний ключ строки
 * импорта, по которому повтор не создаёт второй эффект. [closes] - только для [FinanceOperationKind.PAYMENT]:
 * платёж закрывает экземпляр на уплаченную сумму и освобождает его остаток.
 */
data class FinanceOperation(
    val id: String,
    val kind: FinanceOperationKind,
    val date: Date,
    val entered: Date = date,
    val postings: List<FinancePosting> = emptyList(),
    val budget: Kop = Kop(0),
    val purpose: String = "",
    val link: String? = null,
    val externalKey: String? = null,
    val closes: Boolean = false,
) {
    init {
        require(id.isNotBlank()) { "У операции должен быть стабильный ID" }
    }
}

object FinanceOperations {
    private val operationOrder: Comparator<FinanceOperation> = compareBy(
        { it.date },
        { it.entered },
        { it.id },
        { it.kind.ordinal },
        { it.budget.v },
    )

    /**
     * Убирает повторный импорт и задаёт канонический порядок. Операции с одним [FinanceOperation.externalKey]
     * считаются одной строкой, даже если внутренний ID при повторном импорте новый. Разные покупки
     * с одной суммой и датой не сливаются: у них разные ключи. Конфликт содержимого по ключу - ошибка.
     */
    fun normalize(operations: List<FinanceOperation>): List<FinanceOperation> {
        val ordered = operations.distinct().sortedWith(operationOrder)
        val byExternal = LinkedHashMap<String, FinanceOperation>()
        val plain = ArrayList<FinanceOperation>()
        for (op in ordered) {
            val ext = op.externalKey
            if (ext == null) {
                plain += op
            } else {
                val prev = byExternal[ext]
                if (prev == null) {
                    byExternal[ext] = op
                } else {
                    require(sameImported(prev, op)) { "Внешний ключ $ext у двух разных операций" }
                }
            }
        }
        val byId = LinkedHashMap<String, FinanceOperation>()
        for (op in (plain + byExternal.values).sortedWith(operationOrder)) {
            val prev = byId[op.id]
            if (prev == null) {
                byId[op.id] = op
            } else {
                require(prev == op) { "ID операции ${op.id} у двух разных операций" }
            }
        }
        return byId.values.sortedWith(operationOrder)
    }

    private fun sameImported(a: FinanceOperation, b: FinanceOperation): Boolean =
        a.kind == b.kind && a.date == b.date && a.postings == b.postings && a.budget == b.budget &&
            a.purpose == b.purpose && a.link == b.link && a.externalKey == b.externalKey && a.closes == b.closes

    /** Покупка со своего счёта или в долг ([onCredit]). Свободный бюджет занимает на полную сумму. */
    fun purchase(
        id: String,
        date: Date,
        account: String,
        amount: Kop,
        onCredit: Boolean = false,
        purpose: String = "",
        link: String? = null,
        externalKey: String? = null,
        entered: Date = date,
    ): FinanceOperation {
        require(amount.v >= 0L) { "Сумма покупки не может быть отрицательной" }
        val posting = if (onCredit) FinancePosting(account, debt = amount) else FinancePosting(account, own = -amount)
        return FinanceOperation(
            id = id,
            kind = FinanceOperationKind.PURCHASE,
            date = date,
            entered = entered,
            postings = listOf(posting),
            budget = amount,
            purpose = purpose,
            link = link,
            externalKey = externalKey,
        )
    }

    /** Возврат за покупку [purchaseId]: плюс на свой счёт либо уменьшение долга, бюджет минус сумма. */
    fun refund(
        id: String,
        date: Date,
        account: String,
        amount: Kop,
        purchaseId: String,
        onCredit: Boolean = false,
        purpose: String = "",
        externalKey: String? = null,
        entered: Date = date,
    ): FinanceOperation {
        require(amount.v >= 0L) { "Сумма возврата не может быть отрицательной" }
        require(purchaseId.isNotBlank()) { "Возврат должен ссылаться на покупку" }
        val posting = if (onCredit) FinancePosting(account, debt = -amount) else FinancePosting(account, own = amount)
        return FinanceOperation(
            id = id,
            kind = FinanceOperationKind.REFUND,
            date = date,
            entered = entered,
            postings = listOf(posting),
            budget = -amount,
            purpose = purpose,
            link = purchaseId,
            externalKey = externalKey,
        )
    }

    /**
     * Перевод между своими счетами [from] и [to] с отдельной комиссией [fee]. Внутренняя часть
     * не меняет общую сумму своих денег, комиссия списывается со счёта [feeAccount].
     */
    fun transfer(
        id: String,
        date: Date,
        from: String,
        to: String,
        amount: Kop,
        fee: Kop = Kop(0),
        feeAccount: String = from,
        purpose: String = "",
        externalKey: String? = null,
        entered: Date = date,
    ): FinanceOperation {
        require(amount.v >= 0L) { "Сумма перевода не может быть отрицательной" }
        require(fee.v >= 0L) { "Комиссия не может быть отрицательной" }
        require(from != to) { "Перевод на тот же счёт не имеет смысла" }
        val postings = ArrayList<FinancePosting>(3)
        postings += FinancePosting(from, own = -amount)
        postings += FinancePosting(to, own = amount)
        if (fee.v != 0L) postings += FinancePosting(feeAccount, own = -fee)
        return FinanceOperation(
            id = id,
            kind = FinanceOperationKind.TRANSFER,
            date = date,
            entered = entered,
            postings = postings,
            purpose = purpose,
            externalKey = externalKey,
        )
    }

    /** Сумма своих денег по всем операциям после устранения повторов импорта. */
    fun ownTotal(operations: List<FinanceOperation>): Kop =
        Kop(normalize(operations).sumOf { op -> op.postings.sumOf { it.own.v } })

    /** Сумма изменений долга по всем операциям: плюс увеличивает долг, минус уменьшает. */
    fun debtTotal(operations: List<FinanceOperation>): Kop =
        Kop(normalize(operations).sumOf { op -> op.postings.sumOf { it.debt.v } })

    /** Использование свободного бюджета: покупки плюс, возвраты и поправки сверки минус. */
    fun usage(operations: List<FinanceOperation>): Kop = Kop(normalize(operations).sumOf { it.budget.v })

    /** Доступно из [limit]: предел минус использование, не ниже нуля. */
    fun available(limit: Kop, operations: List<FinanceOperation>): Kop =
        Kop(maxOf(0L, limit.v - usage(operations).v))

    /** Свои деньги по счёту на начало дня [day]: проводки с датой раньше дня. */
    fun ownAtStartOf(operations: List<FinanceOperation>, account: String, day: Date): Kop =
        Kop(
            normalize(operations).filter { it.date < day }.sumOf { op ->
                op.postings.sumOf { if (it.account == account) it.own.v else 0L }
            },
        )

    /** Долг по счёту на начало дня [day]: проводки с датой раньше дня. */
    fun debtAtStartOf(operations: List<FinanceOperation>, account: String, day: Date): Kop =
        Kop(
            normalize(operations).filter { it.date < day }.sumOf { op ->
                op.postings.sumOf { if (it.account == account) it.debt.v else 0L }
            },
        )

    /**
     * Движения своих денег для [FinanceLedger]. Вычисленные поправки сверки ([FinanceOperationKind.MONEY_CHECK],
     * [FinanceOperationKind.DEBT_CHECK]) не являются движениями счёта и в ленту не входят: срезы уже
     * задают фактические остатки, повторно применять разницу нельзя. Долг и бюджет сюда не входят.
     */
    fun moves(operations: List<FinanceOperation>): List<FinanceMove> {
        val out = ArrayList<FinanceMove>()
        for (op in normalize(operations)) {
            if (op.kind == FinanceOperationKind.MONEY_CHECK || op.kind == FinanceOperationKind.DEBT_CHECK) continue
            for (posting in op.postings) {
                if (posting.own.v != 0L) out += FinanceMove(op.date, posting.own, op.id)
            }
        }
        return out
    }
}
