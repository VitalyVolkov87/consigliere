package com.wolfpaw.consigliere.core.finance

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop

/**
 * Операции, поправки экземпляров и сверки ТЗ 2.0, §4-5.
 *
 * Модуль чистый: только [Date], [Kop] и списки. Он не читает профиль, не строит кредитный
 * график и не зависит от Compose или Engine. Деньги везде в копейках ([Kop]), долг хранится
 * положительным числом: плюс в проводке увеличивает долг, минус уменьшает.
 */

/** Вид регулярной строки: приход увеличивает свои деньги, расход уменьшает. */
enum class FinanceInstanceKind { INCOME, EXPENSE }

/** Стабильный ключ экземпляра: источник, исходный расчётный период и номер строки. */
data class FinanceInstanceKey(val source: String, val period: String, val line: Int) {
    /** Строковый ID экземпляра для ссылок из операций. */
    val id: String get() = "$source:$period:$line"
}

/** Расчётная строка до поправок: дата, сумма, вид, счёт и участие в свободном бюджете. */
data class FinanceInstance(
    val key: FinanceInstanceKey,
    val date: Date,
    val amount: Kop,
    val kind: FinanceInstanceKind = FinanceInstanceKind.EXPENSE,
    val account: String,
    val budgeted: Boolean = kind == FinanceInstanceKind.EXPENSE,
) {
    init {
        require(amount.v >= 0L) { "Сумма экземпляра задаётся положительной величиной" }
        require(account.isNotBlank()) { "У экземпляра должен быть счёт" }
    }
}

/**
 * Версионированная поправка экземпляра. null в [date] или [amount] значит "не менять",
 * ноль - допустимая сумма. [cancelled] отменяет денежный эффект всей строки.
 * Поправки применяются по возрастанию [version], затем [changedAt]; поля дополняются
 * необнулёнными значениями новой версии.
 */
data class FinanceAmendment(
    val key: FinanceInstanceKey,
    val version: Long,
    val changedAt: Date,
    val date: Date? = null,
    val amount: Kop? = null,
    val cancelled: Boolean = false,
)

/** Экземпляр с исходными и действующими значениями после поправок. */
data class FinanceEffectiveInstance(
    val key: FinanceInstanceKey,
    val originalDate: Date,
    val originalAmount: Kop,
    val originalKind: FinanceInstanceKind,
    val date: Date,
    val amount: Kop,
    val kind: FinanceInstanceKind,
    val account: String,
    val budgeted: Boolean,
    val cancelled: Boolean,
    val version: Long?,
)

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

/** Строка среза: null в [own] или [debt] значит, что этот остаток в срезе не указан. */
data class FinanceCutLine(
    val account: String,
    val own: Kop? = null,
    val debt: Kop? = null,
)

/**
 * Срез (сверка) на дату. [order] задаёт порядок срезов одного дня, [included] - ID операций,
 * которые уже вошли в указанные остатки. Следующий интервал для счёта идёт от его прошлого
 * среза, так что пропущенный в частичном срезе счёт не обнуляется.
 */
data class FinanceCut(
    val id: String,
    val date: Date,
    val order: Long = 0,
    val lines: List<FinanceCutLine>,
    val included: Set<String> = emptySet(),
)

/** Разница одного счёта между соседними срезами. Показывается на дате завершающего среза [date]. */
data class FinanceAccountDiff(
    val account: String,
    val from: Date,
    val date: Date,
    val opening: Kop,
    val moves: Kop,
    val expected: Kop,
    val closing: Kop,
    val diff: Kop,
)

/** Итог сверки: разницы своих денег и долга и вычисленные операции поправок. */
data class FinanceReconciliation(
    val own: List<FinanceAccountDiff>,
    val debt: List<FinanceAccountDiff>,
    val adjustments: List<FinanceOperation>,
)

/** Итог оплат экземпляра: остаток к оплате и сумма, освобождённая закрытием. */
data class FinancePaidInstance(
    val key: FinanceInstanceKey,
    val planned: Kop,
    val paid: Kop,
    val remaining: Kop,
    val released: Kop,
    val closed: Boolean,
)

object FinanceOperations {
    private val amendmentOrder: Comparator<FinanceAmendment> = compareBy(
        { it.version },
        { it.changedAt },
        { it.cancelled },
        { it.date?.epochDay ?: Long.MIN_VALUE },
        { it.amount?.v ?: Long.MIN_VALUE },
    )

    private val operationOrder: Comparator<FinanceOperation> = compareBy(
        { it.date },
        { it.entered },
        { it.id },
        { it.kind.ordinal },
        { it.budget.v },
    )

    private val cutOrder: Comparator<FinanceCut> = compareBy({ it.date }, { it.order }, { it.id })

    /**
     * Действующие значения экземпляров после всех поправок. Исходные дата, сумма и вид
     * сохраняются, отменённый экземпляр остаётся в списке с [FinanceEffectiveInstance.cancelled].
     * Повтор того же экземпляра по стабильному ключу не создаёт вторую строку.
     */
    fun apply(instances: List<FinanceInstance>, amendments: List<FinanceAmendment>): List<FinanceEffectiveInstance> {
        val byKey = amendments.groupBy { it.key }
        val ordered = instances.sortedWith(compareBy({ it.key.source }, { it.key.period }, { it.key.line }))
        val seen = HashMap<FinanceInstanceKey, FinanceInstance>()
        val out = ArrayList<FinanceEffectiveInstance>(ordered.size)
        for (inst in ordered) {
            val prev = seen[inst.key]
            if (prev != null) {
                require(prev == inst) { "Ключ экземпляра ${inst.key.id} у двух разных строк" }
                continue
            }
            seen[inst.key] = inst
            var date = inst.date
            var amount = inst.amount
            var cancelled = false
            var version: Long? = null
            for (a in byKey[inst.key].orEmpty().sortedWith(amendmentOrder)) {
                val newDate = a.date
                if (newDate != null) date = newDate
                val newAmount = a.amount
                if (newAmount != null) amount = newAmount
                cancelled = a.cancelled
                version = a.version
            }
            out += FinanceEffectiveInstance(
                key = inst.key,
                originalDate = inst.date,
                originalAmount = inst.amount,
                originalKind = inst.kind,
                date = date,
                amount = amount,
                kind = inst.kind,
                account = inst.account,
                budgeted = inst.budgeted,
                cancelled = cancelled,
                version = version,
            )
        }
        return out
    }

    /** Действующие, не отменённые экземпляры в хронологическом порядке. */
    fun active(effective: List<FinanceEffectiveInstance>): List<FinanceEffectiveInstance> =
        effective.filter { !it.cancelled }.sortedWith(
            compareBy({ it.date }, { it.key.source }, { it.key.period }, { it.key.line }),
        )

    /**
     * Плановые операции действующих экземпляров. Частично оплаченный экземпляр даёт только
     * остаток, закрытый не даёт операции вовсе. [operations] нужны, чтобы увидеть платежи
     * вида [FinanceOperationKind.PAYMENT] со ссылкой на ключ экземпляра.
     */
    fun instanceOperations(
        instances: List<FinanceInstance>,
        amendments: List<FinanceAmendment> = emptyList(),
        operations: List<FinanceOperation> = emptyList(),
    ): List<FinanceOperation> {
        val effective = apply(instances, amendments)
        val states = paidStates(effective, operations).associateBy { it.key }
        val out = ArrayList<FinanceOperation>(effective.size)
        for (inst in effective) {
            if (inst.cancelled) continue
            val state = states[inst.key] ?: continue
            if (state.closed) continue
            val amount = state.remaining
            val income = inst.kind == FinanceInstanceKind.INCOME
            val signed = if (income) amount.v else -amount.v
            out += FinanceOperation(
                id = "instance:${inst.key.id}",
                kind = if (income) FinanceOperationKind.INCOME else FinanceOperationKind.EXPENSE,
                date = inst.date,
                entered = inst.date,
                postings = listOf(FinancePosting(inst.account, own = Kop(signed))),
                budget = if (!income && inst.budgeted) amount else Kop(0),
                purpose = inst.key.source,
                link = inst.key.id,
            )
        }
        return out.sortedWith(operationOrder)
    }

    /**
     * Состояние оплат действующих экземпляров. Частичный платёж уменьшает [FinancePaidInstance.remaining],
     * закрывающий платёж освобождает разницу между назначением и уплаченным в [FinancePaidInstance.released].
     * Сумма платежа считается по уменьшению своих денег в проводках операции [FinanceOperationKind.PAYMENT].
     */
    fun paid(
        instances: List<FinanceInstance>,
        amendments: List<FinanceAmendment> = emptyList(),
        operations: List<FinanceOperation> = emptyList(),
    ): List<FinancePaidInstance> = paidStates(apply(instances, amendments), operations)

    private fun paidStates(
        effective: List<FinanceEffectiveInstance>,
        operations: List<FinanceOperation>,
    ): List<FinancePaidInstance> {
        val pays = normalize(operations).filter { it.kind == FinanceOperationKind.PAYMENT }
        val out = ArrayList<FinancePaidInstance>(effective.size)
        for (inst in effective) {
            if (inst.cancelled) continue
            val planned = inst.amount.v
            var sum = 0L
            var closed = false
            for (p in pays) {
                if (closed) break
                if (p.link != inst.key.id) continue
                for (posting in p.postings) {
                    if (posting.own.v < 0L) sum += -posting.own.v
                }
                if (p.closes) closed = true
                if (planned > 0L && sum >= planned) closed = true
            }
            if (closed) {
                out += FinancePaidInstance(
                    key = inst.key,
                    planned = inst.amount,
                    paid = Kop(sum),
                    remaining = Kop(0),
                    released = Kop(maxOf(0L, planned - sum)),
                    closed = true,
                )
            } else {
                out += FinancePaidInstance(
                    key = inst.key,
                    planned = inst.amount,
                    paid = Kop(sum),
                    remaining = Kop(maxOf(0L, planned - sum)),
                    released = Kop(0),
                    closed = false,
                )
            }
        }
        return out
    }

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

    /**
     * Платёж по экземпляру [instance]. [closes] закрывает экземпляр на уплаченную сумму.
     * Для бюджетного экземпляра передавай [budget] равным сумме платежа: остаток плана
     * занимает бюджет отдельно, и вместе они дают исходное назначение.
     */
    fun payment(
        id: String,
        date: Date,
        account: String,
        instance: FinanceInstanceKey,
        amount: Kop,
        closes: Boolean = false,
        budget: Kop = Kop(0),
        purpose: String = "",
        externalKey: String? = null,
        entered: Date = date,
    ): FinanceOperation {
        require(amount.v >= 0L) { "Сумма платежа не может быть отрицательной" }
        return FinanceOperation(
            id = id,
            kind = FinanceOperationKind.PAYMENT,
            date = date,
            entered = entered,
            postings = listOf(FinancePosting(account, own = -amount)),
            budget = budget,
            purpose = purpose,
            link = instance.id,
            externalKey = externalKey,
            closes = closes,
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
     * База будущего графика долга на начало [day]: проводки долга до дня плюс принятые поправки
     * сверки. Сам график (проценты, платежи, срок) строит кредитный движок; здесь только
     * заменённая сверкой база, от которой он должен считаться.
     */
    fun debtBase(
        operations: List<FinanceOperation>,
        reconciliation: FinanceReconciliation,
        account: String,
        day: Date,
    ): Kop = debtAtStartOf(normalize(operations + reconciliation.adjustments), account, day)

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

    /**
     * Сверка своих денег и долга по срезам. Для каждого счёта берётся его прошлый срез, поэтому
     * отсутствие счёта в частичном срезе его не обнуляет. Ожидание: прошлый остаток плюс движения
     * его счёта за [from, date) (день начала входит, день конца нет) плюс операции, явно указанные
     * в [FinanceCut.included]. Уже вошедшая в срез операция для этого счёта больше не считается.
     * Разница показывается на дате завершающего среза. Первый известный остаток - старт, не разница.
     * Возвращаемые [FinanceReconciliation.adjustments] применяются ровно один раз: отрицательная разница
     * своих денег - расход без категории, положительная - разовый приход, долг меняется отдельно
     * и свободный бюджет не занимает.
     */
    fun reconcile(operations: List<FinanceOperation>, cuts: List<FinanceCut>): FinanceReconciliation {
        val ops = normalize(operations)
        val ordered = cuts.sortedWith(cutOrder)
        val own = HashMap<String, Track>()
        val debt = HashMap<String, Track>()
        val ownRows = ArrayList<FinanceAccountDiff>()
        val debtRows = ArrayList<FinanceAccountDiff>()
        val adjustments = ArrayList<FinanceOperation>()
        for (cut in ordered) {
            for (line in cut.lines.sortedBy { it.account }) {
                val ownValue = line.own
                if (ownValue != null) {
                    val track = own.getOrPut(line.account) { Track() }
                    val known = track.known
                    val last = track.last
                    if (known != null && last != null) {
                        val slice = movesFor(ops, line.account, false, last, cut.date, cut.included, track.applied)
                        val expected = known + slice.sum
                        val diff = ownValue.v - expected
                        ownRows += FinanceAccountDiff(
                            account = line.account,
                            from = last,
                            date = cut.date,
                            opening = Kop(known),
                            moves = Kop(slice.sum),
                            expected = Kop(expected),
                            closing = ownValue,
                            diff = Kop(diff),
                        )
                        track.applied += slice.ids
                        if (diff != 0L) adjustments += ownCheck(cut, line.account, diff)
                    }
                    track.applied += cut.included
                    track.known = ownValue.v
                    track.last = cut.date
                }
                val debtValue = line.debt
                if (debtValue != null) {
                    val track = debt.getOrPut(line.account) { Track() }
                    val known = track.known
                    val last = track.last
                    if (known != null && last != null) {
                        val slice = movesFor(ops, line.account, true, last, cut.date, cut.included, track.applied)
                        val expected = known + slice.sum
                        val diff = debtValue.v - expected
                        debtRows += FinanceAccountDiff(
                            account = line.account,
                            from = last,
                            date = cut.date,
                            opening = Kop(known),
                            moves = Kop(slice.sum),
                            expected = Kop(expected),
                            closing = debtValue,
                            diff = Kop(diff),
                        )
                        track.applied += slice.ids
                        if (diff != 0L) adjustments += debtCheck(cut, line.account, diff)
                    }
                    track.applied += cut.included
                    track.known = debtValue.v
                    track.last = cut.date
                }
            }
        }
        return FinanceReconciliation(own = ownRows, debt = debtRows, adjustments = adjustments)
    }

    private class Track {
        var known: Long? = null
        var last: Date? = null
        val applied: MutableSet<String> = HashSet()
    }

    private class MoveSlice(val sum: Long, val ids: Set<String>)

    private fun movesFor(
        ops: List<FinanceOperation>,
        account: String,
        debt: Boolean,
        from: Date,
        to: Date,
        included: Set<String>,
        applied: Set<String>,
    ): MoveSlice {
        var sum = 0L
        val ids = HashSet<String>()
        for (op in ops) {
            if (op.kind == FinanceOperationKind.MONEY_CHECK || op.kind == FinanceOperationKind.DEBT_CHECK) continue
            if (op.id in applied) continue
            val inRange = op.date >= from && op.date < to
            if (!inRange && op.id !in included) continue
            var touches = false
            for (posting in op.postings) {
                if (posting.account != account) continue
                val value = if (debt) posting.debt.v else posting.own.v
                if (value != 0L) {
                    sum += value
                    touches = true
                }
            }
            if (touches) ids += op.id
        }
        return MoveSlice(sum, ids)
    }

    private fun ownCheck(cut: FinanceCut, account: String, diff: Long): FinanceOperation = FinanceOperation(
        id = "cut:${cut.id}:own:$account",
        kind = FinanceOperationKind.MONEY_CHECK,
        date = cut.date,
        entered = cut.date,
        postings = listOf(FinancePosting(account, own = Kop(diff))),
        budget = if (diff < 0L) Kop(-diff) else Kop(0),
        purpose = "разница своих денег по сверке ${cut.id}",
        link = cut.id,
    )

    private fun debtCheck(cut: FinanceCut, account: String, diff: Long): FinanceOperation = FinanceOperation(
        id = "cut:${cut.id}:debt:$account",
        kind = FinanceOperationKind.DEBT_CHECK,
        date = cut.date,
        entered = cut.date,
        postings = listOf(FinancePosting(account, debt = Kop(diff))),
        purpose = "разница долга по сверке ${cut.id}",
        link = cut.id,
    )
}
