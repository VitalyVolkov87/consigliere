package com.wolfpaw.consigliere.core.finance

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop

@JvmInline
value class FinanceAccountId(val value: String)

@JvmInline
value class FinancePaymentId(val value: String)

@JvmInline
value class FinanceTransferId(val value: String)

enum class FinanceAccountKind { PAYMENT, PROTECTED_SAVINGS }

enum class FinanceExecutionMode { AUTOMATIC, MANUAL, UNKNOWN }

enum class FinanceTransferState { PLANNED, EXECUTED, RECONCILED }

data class FinancePayment(
    val id: FinancePaymentId,
    val amount: Kop,
    val due: Date,
    val mode: FinanceExecutionMode = FinanceExecutionMode.MANUAL,
    val title: String = "",
    val checkBeforePayment: Boolean = false,
    val rank: Int = 0,
)

data class FinanceIncome(val date: Date, val amount: Kop, val rank: Int = 0)

/**
 * Счёт на начало дня [FinanceDispatchPlan.asOf]. [opening] уже учитывает все прошлые операции.
 * [reserve] - неснижаемый остаток этого счёта, [kind] PROTECTED_SAVINGS полностью закрыт для переводов.
 */
data class FinanceAccount(
    val id: FinanceAccountId,
    val opening: Kop,
    val reserve: Kop = Kop(0),
    val kind: FinanceAccountKind = FinanceAccountKind.PAYMENT,
    val preferred: Boolean = false,
    val payments: List<FinancePayment> = emptyList(),
    val incomes: List<FinanceIncome> = emptyList(),
)

/**
 * Перевод между своими счетами. PLANNED и EXECUTED меняют прогноз один раз, RECONCILED уже вошёл
 * в начальные остатки и в прогнозе не повторяется. PLANNED можно перенести, не создавая дубль.
 */
data class FinanceTransfer(
    val id: FinanceTransferId,
    val from: FinanceAccountId,
    val to: FinanceAccountId,
    val amount: Kop,
    val sendDate: Date,
    val arrivalDate: Date = sendDate,
    val fee: Kop = Kop(0),
    val state: FinanceTransferState = FinanceTransferState.PLANNED,
    val rank: Int = 0,
)

/**
 * Вход диспетчера. [transferFee] - фиксированная комиссия нового перевода, [transitDays] - срок
 * зачисления. Горизонт ограничивает только рекомендации и риски, нужда по точкам видна и дальше.
 */
data class FinanceDispatchPlan(
    val asOf: Date,
    val horizon: Date,
    val accounts: List<FinanceAccount>,
    val transfers: List<FinanceTransfer> = emptyList(),
    val transitDays: Int = 0,
    val transferFee: Kop = Kop(0),
    val dismissedReminders: Set<String> = emptySet(),
    /**
     * ID уже записанных переводов профиля. Перевод самого дня и прошлых дней уже в остатке
     * счетов и в [transfers] не лежит, но новый вариант не должен получить его ID.
     */
    val usedTransferIds: Set<String> = emptySet(),
)

enum class FinanceOptionStatus { SCHEDULE, ALREADY_TRANSFERRED, MOVE_EARLIER, LEAVE }

enum class FinanceReminderKind(val actionLabel: String?) {
    AUTO_CALENDAR(null),
    TOP_UP("Пополнить"),
    PAY_WITH_TOP_UP("Оплатить"),
    CHECK_PAYMENT("Проверить оплату"),
}

data class FinanceAccountFunding(
    val accountId: FinanceAccountId,
    val points: List<FinanceNeedPoint>,
)

data class FinanceFreeFunds(
    val accountId: FinanceAccountId,
    val freeNow: Kop,
)

/**
 * Вариант действия. [deadline] - ближайший критический срок, [needByDeadline] - нужда на него.
 * [amountNow] может закрывать и следующие точки до горизонта, поэтому он бывает больше ближайшей
 * нужды. [remainsToFund] - что останется обеспечить на горизонте после всех рекомендаций расчёта.
 * [budgetDecrease] - новое уменьшение свободного бюджета: у внутреннего перевода это только комиссия.
 * Для LEAVE [donorId] пуст: доход уже лежит на платёжном счёте, перевод себе не нужен.
 * [planDate] - дата, на которую по умолчанию ставить перевод: день ближайшего поступления
 * донору до срока (получка, с которой переводят деньги), иначе день срока.
 */
data class FinanceTransferOption(
    val recipientId: FinanceAccountId,
    val needByDeadline: Kop,
    val amountNow: Kop,
    val remainsToFund: Kop,
    val donorId: FinanceAccountId?,
    val date: Date,
    val deadline: Date,
    val fee: Kop,
    val status: FinanceOptionStatus,
    val transferId: FinanceTransferId? = null,
    val budgetDecrease: Kop = Kop(0),
    val reason: String = "",
    val planDate: Date = deadline,
)

data class FinanceReminder(
    val id: String,
    val paymentId: FinancePaymentId,
    val accountId: FinanceAccountId,
    val title: String,
    val amount: Kop,
    val dueDate: Date,
    val kind: FinanceReminderKind,
    val actionLabel: String?,
    val fundingGap: Kop,
)

data class FinanceRisk(
    val recipientId: FinanceAccountId,
    val date: Date,
    val amount: Kop,
)

data class FinanceDispatchResult(
    val funding: List<FinanceAccountFunding>,
    val free: List<FinanceFreeFunds>,
    val options: List<FinanceTransferOption>,
    val risks: List<FinanceRisk>,
    val reminders: List<FinanceReminder>,
)

/**
 * Диспетчер по ТЗ 9.1-9.3. Только расчёт и варианты: он не отправляет деньги в банк.
 * schedule() добавляет местный план, фактическое исполнение и сверку передаёт вызывающий код.
 */
object FinanceDispatcher {
    fun evaluate(plan: FinanceDispatchPlan): FinanceDispatchResult {
        validate(plan)
        val paymentAccounts = plan.accounts.filter { it.kind == FinanceAccountKind.PAYMENT }
        val originalPoints = allPoints(plan, plan.transfers)
        val funding = paymentAccounts.map { account ->
            FinanceAccountFunding(account.id, originalPoints[account.id] ?: emptyList())
        }
        val free = paymentAccounts.map { account ->
            val raw = rawHeadroom(account, plan, plan.transfers, plan.asOf)
            FinanceFreeFunds(account.id, Kop(maxOf(0L, raw)))
        }
        val reminders = reminders(plan, originalPoints)

        val working = plan.transfers.toMutableList()
        val originalPlannedIds = plan.transfers
            .filter { it.state == FinanceTransferState.PLANNED }
            .map { it.id }
            .toSet()
        val moves = collectMoves(plan, working, originalPlannedIds)
        val afterMovesTransfers = working.toList()
        val basePoints = allPoints(plan, working)
        val proposalMeta = LinkedHashMap<FinanceTransferId, ProposalMeta>()

        val claims = paymentAccounts.flatMap { account ->
            claimsFor(basePoints[account.id] ?: emptyList(), plan.horizon, account.id)
        }.sortedWith(compareBy({ it.date.epochDay }, { it.recipientId.value }))

        for (claim in claims) {
            var remaining = claim.amount
            while (remaining.v > 0L) {
                val candidates = donorCandidates(
                    plan = plan,
                    recipientId = claim.recipientId,
                    claim = claim,
                    remaining = remaining,
                    working = working,
                    proposed = proposalMeta.keys,
                )
                if (candidates.isEmpty()) break
                val chosen = candidates.sortedWith(
                    compareByDescending<DonorCandidate> { it.amount.v == remaining.v }
                        .thenBy { it.fee.v }
                        .thenBy { if (it.mergeId != null) 0 else 1 }
                        .thenBy { if (it.preferred) 0 else 1 }
                        .thenBy { it.date.epochDay }
                        .thenBy { it.donorId.value }
                ).first()
                val amount = chosen.amount
                if (chosen.mergeId != null) {
                    val index = working.indexOfFirst { it.id == chosen.mergeId }
                    val current = working[index]
                    working[index] = current.copy(amount = current.amount + amount)
                } else {
                    val baseId = "dispatch:${claim.recipientId.value}:${chosen.donorId.value}:${chosen.date}"
                    val newId = uniqueTransferId(working, baseId, plan.usedTransferIds)
                    val transfer = FinanceTransfer(
                        id = newId,
                        from = chosen.donorId,
                        to = claim.recipientId,
                        amount = amount,
                        sendDate = chosen.date,
                        rank = transferRank(plan, claim.recipientId, chosen.date),
                        arrivalDate = chosen.date.plusDays(plan.transitDays.toLong()),
                        fee = plan.transferFee,
                        state = FinanceTransferState.PLANNED,
                    )
                    working += transfer
                    val baseNeed = FinanceFunding.needAt(
                        basePoints[claim.recipientId] ?: emptyList(),
                        claim.date,
                    )
                    val donorAccount = plan.accounts.firstOrNull { it.id == chosen.donorId }
                    val planDate = if (donorAccount != null) {
                        preferredPlanDate(donorAccount, claim.date, plan)
                    } else {
                        claim.date
                    }
                    proposalMeta[newId] = ProposalMeta(claim.date, baseNeed, planDate)
                }
                remaining = Kop(remaining.v - amount.v)
            }
        }

        val finalPoints = allPoints(plan, working)
        val options = ArrayList<FinanceTransferOption>()

        for (record in moves) {
            val remainingNeed = FinanceFunding.needAt(
                finalPoints[record.recipientId] ?: emptyList(),
                plan.horizon,
            )
            options += FinanceTransferOption(
                recipientId = record.recipientId,
                needByDeadline = record.needByDeadline,
                amountNow = record.transfer.amount,
                remainsToFund = remainingNeed,
                donorId = record.transfer.from,
                date = record.newSendDate,
                deadline = record.deadline,
                fee = record.transfer.fee,
                status = FinanceOptionStatus.MOVE_EARLIER,
                transferId = record.transfer.id,
                budgetDecrease = Kop(0),
                reason = "Перенести тот же перевод раньше срока. Новый экземпляр не нужен.",
            )
        }

        for ((transferId, meta) in proposalMeta) {
            val transfer = working.first { it.id == transferId }
            val remainingNeed = FinanceFunding.needAt(
                finalPoints[transfer.to] ?: emptyList(),
                plan.horizon,
            )
            val reason = if (transfer.sendDate > plan.asOf) {
                "Донор получит средства раньше срока. Перевод можно назначить на эту дату."
            } else {
                "Свободные средства донора после его обязательств и защиты."
            }
            options += FinanceTransferOption(
                recipientId = transfer.to,
                needByDeadline = meta.baseNeed,
                amountNow = transfer.amount,
                remainsToFund = remainingNeed,
                donorId = transfer.from,
                date = transfer.sendDate,
                deadline = meta.deadline,
                fee = transfer.fee,
                status = FinanceOptionStatus.SCHEDULE,
                transferId = transfer.id,
                budgetDecrease = transfer.fee,
                reason = reason,
                planDate = meta.planDate,
            )
        }

        options += leaveOptions(plan, afterMovesTransfers, basePoints, finalPoints)
        options += alreadyTransferredOptions(plan, basePoints, finalPoints)

        val risks = paymentAccounts.flatMap { account ->
            val accountPoints = finalPoints[account.id] ?: emptyList()
            claimsFor(accountPoints, plan.horizon, account.id)
                .map { FinanceRisk(account.id, it.date, FinanceFunding.needAt(accountPoints, it.date)) }
        }.sortedWith(compareBy({ it.date.epochDay }, { it.recipientId.value }))

        return FinanceDispatchResult(
            funding = funding,
            free = free,
            options = options,
            risks = risks,
            reminders = reminders,
        )
    }

    /** Добавить один местный экземпляр PLANNED. Это не банковский перевод и не проведение оплаты. */
    fun schedule(plan: FinanceDispatchPlan, option: FinanceTransferOption): FinanceDispatchPlan {
        validate(plan)
        require(option.status == FinanceOptionStatus.SCHEDULE) { "запланировать можно только новый перевод" }
        val donorId = requireNotNull(option.donorId) { "у нового перевода нет донора" }
        val transferId = requireNotNull(option.transferId) { "у варианта нет ID перевода" }
        require(option.amountNow.v > 0L) { "сумма перевода должна быть положительной" }
        require(donorId != option.recipientId) { "перевод себе не создаётся" }
        require(option.date >= plan.asOf) { "дата перевода уже прошла" }
        require(plan.transfers.none { it.id == transferId }) { "перевод с таким ID уже есть" }
        require(transferId.value !in plan.usedTransferIds) { "перевод с таким ID уже есть в записях" }
        require(option.fee == plan.transferFee) { "комиссия варианта не совпадает с тарифом плана" }
        val donor = plan.accounts.firstOrNull { it.id == donorId }
            ?: throw IllegalArgumentException("счёт донора не найден")
        require(donor.kind == FinanceAccountKind.PAYMENT) { "защищённые сбережения не используются" }
        val arrival = option.date.plusDays(plan.transitDays.toLong())
        require(arrival <= option.deadline) { "перевод не успевает к сроку" }
        val transfer = FinanceTransfer(
            id = transferId,
            from = donorId,
            to = option.recipientId,
            amount = option.amountNow,
            sendDate = option.date,
            rank = transferRank(plan, option.recipientId, option.date),
            arrivalDate = arrival,
            fee = option.fee,
            state = FinanceTransferState.PLANNED,
        )
        val updated = plan.copy(transfers = plan.transfers + transfer)
        validate(updated)
        val donorNeed = points(donor, updated, updated.transfers).lastOrNull()?.need?.v ?: 0L
        require(donorNeed == 0L) { "после перевода донору не хватит денег на свои обязательства" }
        return updated
    }

    /**
     * Перенести тот же PLANNED перевод на более раннюю дату. Проверяются все будущие точки донора,
     * включая обязательства после старой даты, поэтому следующий цикл не остаётся без денег.
     * При нарушении бросает IllegalArgumentException и не меняет вход.
     */
    fun moveEarlier(
        plan: FinanceDispatchPlan,
        transferId: FinanceTransferId,
        newSendDate: Date,
        newArrivalDate: Date? = null,
    ): FinanceDispatchPlan {
        validate(plan)
        val transfer = plan.transfers.firstOrNull { it.id == transferId }
            ?: throw IllegalArgumentException("перевод не найден")
        require(transfer.state == FinanceTransferState.PLANNED) { "переносить можно только запланированный перевод" }
        val donor = plan.accounts.first { it.id == transfer.from }
        require(donor.kind == FinanceAccountKind.PAYMENT) { "защищённые сбережения не используются" }
        val lag = transfer.arrivalDate.epochDay - transfer.sendDate.epochDay
        val arrival = newArrivalDate ?: newSendDate.plusDays(lag)
        require(newSendDate >= plan.asOf) { "дата переноса уже прошла" }
        require(newSendDate < transfer.sendDate) { "новая дата должна быть раньше текущей" }
        require(arrival >= newSendDate && arrival <= transfer.arrivalDate) { "зачисление должно стать не позже" }
        val changed = transfer.copy(sendDate = newSendDate, arrivalDate = arrival)
        val updated = plan.copy(
            transfers = plan.transfers.map { if (it.id == transferId) changed else it }
        )
        validate(updated)
        val donorNeed = points(donor, updated, updated.transfers).lastOrNull()?.need?.v ?: 0L
        require(donorNeed == 0L) { "перенос оставляет донора без денег на его обязательства" }
        val beforeRecipient = points(
            plan.accounts.first { it.id == transfer.to },
            plan,
            plan.transfers,
        )
        val afterRecipient = points(
            plan.accounts.first { it.id == transfer.to },
            updated,
            updated.transfers,
        )
        require(
            FinanceFunding.needAt(afterRecipient, plan.horizon).v <=
                FinanceFunding.needAt(beforeRecipient, plan.horizon).v
        ) { "перенос ухудшает положение получателя" }
        return updated
    }

    /** Закрыть напоминание. Меняется только список закрытых ID, проводки и оплаты не появляются. */
    fun dismissReminder(plan: FinanceDispatchPlan, reminderId: String): FinanceDispatchPlan {
        require(reminderId.isNotBlank()) { "ID напоминания пуст" }
        return plan.copy(dismissedReminders = plan.dismissedReminders + reminderId)
    }

    private data class Claim(
        val recipientId: FinanceAccountId,
        val date: Date,
        val amount: Kop,
    )

    private data class ProposalMeta(
        val deadline: Date,
        val baseNeed: Kop,
        val planDate: Date,
    )

    private data class MoveRecord(
        val transfer: FinanceTransfer,
        val newSendDate: Date,
        val recipientId: FinanceAccountId,
        val deadline: Date,
        val needByDeadline: Kop,
    )

    private data class DonorCandidate(
        val donorId: FinanceAccountId,
        val date: Date,
        val amount: Kop,
        val fee: Kop,
        val mergeId: FinanceTransferId?,
        val preferred: Boolean,
    )

    private fun validate(plan: FinanceDispatchPlan) {
        require(plan.horizon >= plan.asOf) { "горизонт раньше даты среза" }
        require(plan.transitDays >= 0) { "срок зачисления не может быть отрицательным" }
        require(plan.transferFee.v >= 0L) { "комиссия не может быть отрицательной" }
        val accountIds = HashSet<FinanceAccountId>()
        val paymentIds = HashSet<FinancePaymentId>()
        for (account in plan.accounts) {
            require(account.id.value.isNotBlank()) { "пустой ID счёта" }
            require(accountIds.add(account.id)) { "счёт повторяется: ${account.id.value}" }
            require(account.opening.v >= 0L) { "отрицательный начальный остаток" }
            require(account.reserve.v >= 0L) { "отрицательная защита счёта" }
            for (payment in account.payments) {
                require(payment.id.value.isNotBlank()) { "пустой ID платежа" }
                require(paymentIds.add(payment.id)) { "платёж повторяется: ${payment.id.value}" }
                require(payment.amount.v > 0L) { "сумма платежа должна быть положительной" }
            }
            for (income in account.incomes) {
                require(income.amount.v > 0L) { "доход должен быть положительным" }
            }
        }
        val transferIds = HashSet<FinanceTransferId>()
        for (transfer in plan.transfers) {
            require(transfer.id.value.isNotBlank()) { "пустой ID перевода" }
            require(transferIds.add(transfer.id)) { "перевод повторяется: ${transfer.id.value}" }
            require(transfer.amount.v > 0L) { "сумма перевода должна быть положительной" }
            require(transfer.fee.v >= 0L) { "комиссия перевода отрицательна" }
            require(transfer.from != transfer.to) { "перевод себе не создаётся" }
            require(transfer.from in accountIds && transfer.to in accountIds) { "счёт перевода не найден" }
            require(transfer.arrivalDate >= transfer.sendDate) { "зачисление раньше отправки" }
        }
    }

    internal fun movesFor(
        account: FinanceAccount,
        plan: FinanceDispatchPlan,
        transfers: List<FinanceTransfer>,
    ): List<FinanceDatedMove> {
        val out = ArrayList<FinanceDatedMove>()
        for (income in account.incomes) {
            if (income.date >= plan.asOf) out += FinanceDatedMove(income.date, income.amount, income.rank)
        }
        for (payment in account.payments) {
            if (payment.due >= plan.asOf) out += FinanceDatedMove(payment.due, -payment.amount, payment.rank)
        }
        for (transfer in transfers) {
            if (transfer.state == FinanceTransferState.RECONCILED) continue
            if (transfer.from == account.id && transfer.sendDate >= plan.asOf) {
                out += FinanceDatedMove(transfer.sendDate, -transfer.amount, transfer.rank)
                if (transfer.fee.v > 0L) out += FinanceDatedMove(transfer.sendDate, -transfer.fee, transfer.rank)
            }
            if (transfer.to == account.id && transfer.arrivalDate >= plan.asOf) {
                out += FinanceDatedMove(transfer.arrivalDate, transfer.amount, transfer.rank)
            }
        }
        return out
    }

    private fun points(
        account: FinanceAccount,
        plan: FinanceDispatchPlan,
        transfers: List<FinanceTransfer>,
    ): List<FinanceNeedPoint> {
        val moves = movesFor(account, plan, transfers)
        val protection = if (account.reserve.v > 0L) {
            (moves.map { it.date } + plan.asOf).associateWith { account.reserve }
        } else {
            emptyMap()
        }
        return FinanceFunding.need(account.opening, moves, protection)
    }

    private fun allPoints(
        plan: FinanceDispatchPlan,
        transfers: List<FinanceTransfer>,
    ): Map<FinanceAccountId, List<FinanceNeedPoint>> =
        plan.accounts
            .filter { it.kind == FinanceAccountKind.PAYMENT }
            .associate { it.id to points(it, plan, transfers) }

    /** Наименьший остаток сверх защиты начиная с [fromDate]. Отрицательное значение - уже есть разрыв. */
    private fun rawHeadroom(
        account: FinanceAccount,
        plan: FinanceDispatchPlan,
        transfers: List<FinanceTransfer>,
        fromDate: Date,
        beforeRank: Int = Int.MAX_VALUE,
    ): Long {
        val moves = movesFor(account, plan, transfers)
            .filter { it.date >= plan.asOf }
            .sortedWith(compareBy({ it.date }, { it.rank }))
        var balance = account.opening.v
        var index = 0
        // Движения самого дня fromDate уже влияют на остаток к началу перевода:
        // доход этого дня можно отправить в тот же день, а платёж уже защищён.
        while (index < moves.size && (moves[index].date < fromDate ||
                (moves[index].date == fromDate && moves[index].rank < beforeRank))) {
            balance += moves[index].amount.v
            index += 1
        }
        var minimum = balance - account.reserve.v
        while (index < moves.size) {
            val day = moves[index].date
            val rank = moves[index].rank
            var change = 0L
            while (index < moves.size && moves[index].date == day && moves[index].rank == rank) {
                change += moves[index].amount.v
                index += 1
            }
            balance += change
            val margin = balance - account.reserve.v
            if (margin < minimum) minimum = margin
        }
        return minimum
    }

    private fun claimsFor(
        points: List<FinanceNeedPoint>,
        horizon: Date,
        recipientId: FinanceAccountId,
    ): List<Claim> {
        val out = ArrayList<Claim>()
        var previous = 0L
        for (point in points) {
            if (point.date > horizon) break
            val increase = point.need.v - previous
            if (increase > 0L) out += Claim(recipientId, point.date, Kop(increase))
            previous = point.need.v
        }
        return out
    }

    private fun safeMove(
        plan: FinanceDispatchPlan,
        working: List<FinanceTransfer>,
        transfer: FinanceTransfer,
        newSend: Date,
        newArrival: Date,
        beforeRecipient: List<FinanceNeedPoint>,
    ): Boolean {
        val donor = plan.accounts.first { it.id == transfer.from }
        if (donor.kind != FinanceAccountKind.PAYMENT) return false
        val changed = transfer.copy(sendDate = newSend, arrivalDate = newArrival)
        val candidateTransfers = working.map { if (it.id == transfer.id) changed else it }
        val donorPoints = points(donor, plan, candidateTransfers)
        if ((donorPoints.lastOrNull()?.need?.v ?: 0L) > 0L) return false
        val recipient = plan.accounts.first { it.id == transfer.to }
        val afterRecipient = points(recipient, plan, candidateTransfers)
        return FinanceFunding.needAt(afterRecipient, plan.horizon).v <=
            FinanceFunding.needAt(beforeRecipient, plan.horizon).v
    }

    private fun collectMoves(
        plan: FinanceDispatchPlan,
        working: MutableList<FinanceTransfer>,
        originalPlannedIds: Set<FinanceTransferId>,
    ): List<MoveRecord> {
        val records = ArrayList<MoveRecord>()
        val rejected = HashSet<FinanceTransferId>()
        val recipientAccounts = plan.accounts
            .filter { it.kind == FinanceAccountKind.PAYMENT }
            .sortedBy { it.id.value }
        var changed = true
        while (changed) {
            changed = false
            val currentPoints = allPoints(plan, working)
            for (account in recipientAccounts) {
                val accountPoints = currentPoints[account.id] ?: emptyList()
                val deadline = accountPoints
                    .firstOrNull { it.date <= plan.horizon && it.need.v > 0L }
                    ?.date
                    ?: continue
                val lateTransfers = working
                    .filter {
                        it.id in originalPlannedIds &&
                            it.state == FinanceTransferState.PLANNED &&
                            it.to == account.id &&
                            it.from != account.id &&
                            it.arrivalDate > deadline &&
                            it.id !in rejected
                    }
                    .sortedBy { it.id.value }
                for (transfer in lateTransfers) {
                    val lag = transfer.arrivalDate.epochDay - transfer.sendDate.epochDay
                    val newSendDay = maxOf(plan.asOf.epochDay, deadline.epochDay - lag)
                    val newSend = Date.fromEpochDay(newSendDay)
                    val newArrival = newSend.plusDays(lag)
                    if (newSend >= transfer.sendDate || newArrival > deadline) {
                        rejected += transfer.id
                        continue
                    }
                    if (!safeMove(plan, working, transfer, newSend, newArrival, accountPoints)) {
                        rejected += transfer.id
                        continue
                    }
                    val changedTransfer = transfer.copy(sendDate = newSend, arrivalDate = newArrival)
                    val index = working.indexOfFirst { it.id == transfer.id }
                    working[index] = changedTransfer
                    records += MoveRecord(
                        transfer = changedTransfer,
                        newSendDate = newSend,
                        recipientId = account.id,
                        deadline = deadline,
                        needByDeadline = FinanceFunding.needAt(accountPoints, deadline),
                    )
                    changed = true
                    break
                }
                if (changed) break
            }
        }
        return records
    }

    private fun transferRank(plan: FinanceDispatchPlan, recipient: FinanceAccountId, date: Date): Int {
        val first = plan.accounts.first { it.id == recipient }.payments
            .filter { it.due == date && it.rank > 0 }.minOfOrNull { it.rank }
        return first?.minus(1) ?: 0
    }

    private fun donorCandidates(
        plan: FinanceDispatchPlan,
        recipientId: FinanceAccountId,
        claim: Claim,
        remaining: Kop,
        working: List<FinanceTransfer>,
        proposed: Set<FinanceTransferId>,
    ): List<DonorCandidate> {
        val sendBy = claim.date.plusDays(-plan.transitDays.toLong())
        if (sendBy < plan.asOf) return emptyList()
        val out = ArrayList<DonorCandidate>()
        for (account in plan.accounts) {
            if (account.kind != FinanceAccountKind.PAYMENT || account.id == recipientId) continue
            val rawNow = rawHeadroom(account, plan, working, plan.asOf)
            if (rawNow < 0L) continue
            val proposedTransfers = working.filter { it.id in proposed }
            val mergeTarget = proposedTransfers.firstOrNull {
                it.from == account.id &&
                    it.to == recipientId &&
                    it.sendDate <= sendBy &&
                    it.arrivalDate <= claim.date
            }
            if (mergeTarget != null) {
                val rawAt = rawHeadroom(account, plan, working, mergeTarget.sendDate,
                    if (mergeTarget.rank == 0) Int.MAX_VALUE else mergeTarget.rank)
                val amount = minOf(remaining.v, maxOf(0L, rawAt))
                if (amount > 0L) {
                    out += DonorCandidate(
                        donorId = account.id,
                        date = mergeTarget.sendDate,
                        amount = Kop(amount),
                        fee = Kop(0),
                        mergeId = mergeTarget.id,
                        preferred = account.preferred,
                    )
                }
                continue
            }

            var chosenDate = plan.asOf
            var capacity = maxOf(0L, rawNow - plan.transferFee.v)
            if (minOf(remaining.v, capacity) < remaining.v) {
                val future = account.incomes
                    .filter { it.date > plan.asOf && it.date <= sendBy }
                    .map { it.date }
                    .distinct()
                    .sorted()
                    .map { date ->
                        val rank = transferRank(plan, recipientId, date)
                        val raw = rawHeadroom(account, plan, working, date, if (rank == 0) Int.MAX_VALUE else rank)
                        date to maxOf(0L, raw - plan.transferFee.v)
                    }
                val full = future
                    .filter { it.second >= remaining.v }
                    .minByOrNull { it.first }
                if (full != null) {
                    chosenDate = full.first
                    capacity = full.second
                } else {
                    for ((date, futureCapacity) in future) {
                        if (futureCapacity > capacity) {
                            capacity = futureCapacity
                            chosenDate = date
                        }
                    }
                }
            }
            val amount = minOf(remaining.v, capacity)
            if (amount > 0L) {
                out += DonorCandidate(
                    donorId = account.id,
                    date = chosenDate,
                    amount = Kop(amount),
                    fee = plan.transferFee,
                    mergeId = null,
                    preferred = account.preferred,
                )
            }
        }
        return out
    }

    /**
     * Дата, на которую по умолчанию ставить перевод: день ближайшего поступления донору
     * не позже крайнего срока отправки (получка, с которой переводят деньги), иначе сам срок.
     */
    private fun preferredPlanDate(account: FinanceAccount, deadline: Date, plan: FinanceDispatchPlan): Date {
        val sendBy = deadline.plusDays(-plan.transitDays.toLong())
        val income = account.incomes
            .filter { it.date > plan.asOf && it.date <= sendBy }
            .minOfOrNull { it.date }
        if (income != null) return income
        return if (sendBy > plan.asOf) sendBy else plan.asOf
    }

    private fun uniqueTransferId(
        working: List<FinanceTransfer>,
        base: String,
        usedIds: Set<String> = emptySet(),
    ): FinanceTransferId {
        val used = working.map { it.id.value }.toSet()
        // Запланированный перевод из профиля лежит в working как planned:<id записи>, а новая
        // запись получит тот же id без приставки. Поэтому занятым считается и planned:<id>,
        // и ID уже записанных переводов профиля (в том числе сегодняшних и прошлых).
        fun taken(id: String): Boolean = id in used || "planned:$id" in used || id in usedIds
        var candidate = FinanceTransferId(base)
        var suffix = 2
        while (taken(candidate.value)) {
            candidate = FinanceTransferId("$base~$suffix")
            suffix += 1
        }
        return candidate
    }

    private fun leaveOptions(
        plan: FinanceDispatchPlan,
        transfers: List<FinanceTransfer>,
        actualPoints: Map<FinanceAccountId, List<FinanceNeedPoint>>,
        finalPoints: Map<FinanceAccountId, List<FinanceNeedPoint>>,
    ): List<FinanceTransferOption> {
        val out = ArrayList<FinanceTransferOption>()
        for (account in plan.accounts.filter { it.kind == FinanceAccountKind.PAYMENT }) {
            if (account.incomes.none { it.date >= plan.asOf && it.date <= plan.horizon }) continue
            val withoutIncome = points(account.copy(incomes = emptyList()), plan, transfers)
            val actual = actualPoints[account.id] ?: emptyList()
            for (claim in claimsFor(withoutIncome, plan.horizon, account.id)) {
                val needWithout = FinanceFunding.needAt(withoutIncome, claim.date)
                val needActual = FinanceFunding.needAt(actual, claim.date)
                // Нельзя советовать оставить будущий доход, пока не закрыт более ранний разрыв.
                if (needActual.v > 0L) break
                if (needWithout.v == 0L) continue
                val incomeDate = account.incomes
                    .filter { it.date >= plan.asOf && it.date <= claim.date }
                    .minOfOrNull { it.date }
                    ?: continue
                val remainingNeed = FinanceFunding.needAt(
                    finalPoints[account.id] ?: emptyList(),
                    plan.horizon,
                )
                out += FinanceTransferOption(
                    recipientId = account.id,
                    needByDeadline = needWithout,
                    amountNow = Kop(0),
                    remainsToFund = remainingNeed,
                    donorId = null,
                    date = incomeDate,
                    deadline = claim.date,
                    fee = Kop(0),
                    status = FinanceOptionStatus.LEAVE,
                    transferId = null,
                    budgetDecrease = Kop(0),
                    reason = "Доход приходит прямо на платёжный счёт. Оставьте его на счёте.",
                )
                break
            }
        }
        return out
    }

    private fun alreadyTransferredOptions(
        plan: FinanceDispatchPlan,
        basePoints: Map<FinanceAccountId, List<FinanceNeedPoint>>,
        finalPoints: Map<FinanceAccountId, List<FinanceNeedPoint>>,
    ): List<FinanceTransferOption> {
        val out = ArrayList<FinanceTransferOption>()
        for (transfer in plan.transfers) {
            if (transfer.state == FinanceTransferState.PLANNED) continue
            if (transfer.arrivalDate > plan.horizon) continue
            val remainingNeed = FinanceFunding.needAt(
                finalPoints[transfer.to] ?: emptyList(),
                plan.horizon,
            )
            val reason = if (transfer.state == FinanceTransferState.RECONCILED) {
                "Перевод уже учтён сверкой. Повторно не предлагаем."
            } else {
                "Перевод уже исполнен. Повторно не предлагаем."
            }
            out += FinanceTransferOption(
                recipientId = transfer.to,
                needByDeadline = FinanceFunding.needAt(
                    basePoints[transfer.to] ?: emptyList(),
                    transfer.arrivalDate,
                ),
                amountNow = Kop(0),
                remainsToFund = remainingNeed,
                donorId = transfer.from,
                date = transfer.sendDate,
                deadline = transfer.arrivalDate,
                fee = transfer.fee,
                status = FinanceOptionStatus.ALREADY_TRANSFERRED,
                transferId = transfer.id,
                budgetDecrease = Kop(0),
                reason = reason,
            )
        }
        return out
    }

    private fun reminders(
        plan: FinanceDispatchPlan,
        originalPoints: Map<FinanceAccountId, List<FinanceNeedPoint>>,
    ): List<FinanceReminder> {
        val out = ArrayList<FinanceReminder>()
        for (account in plan.accounts.filter { it.kind == FinanceAccountKind.PAYMENT }) {
            for (payment in account.payments) {
                if (payment.due < plan.asOf || payment.due > plan.horizon) continue
                val reminderId = "reminder:${payment.id.value}"
                if (reminderId in plan.dismissedReminders) continue
                val gap = FinanceFunding.needAt(
                    originalPoints[account.id] ?: emptyList(),
                    payment.due,
                )
                // Решение владельца 01.01.2027 (`B-829`): плановый платёж с деньгами на счёте
                // подтверждения не просит. Напоминание остаётся только о нехватке и о проверке оплаты.
                val kind = when (payment.mode) {
                    FinanceExecutionMode.AUTOMATIC ->
                        if (gap.v > 0L) FinanceReminderKind.TOP_UP else FinanceReminderKind.AUTO_CALENDAR
                    FinanceExecutionMode.MANUAL -> when {
                        gap.v > 0L -> FinanceReminderKind.PAY_WITH_TOP_UP
                        payment.checkBeforePayment -> FinanceReminderKind.CHECK_PAYMENT
                        else -> null
                    }
                    FinanceExecutionMode.UNKNOWN -> FinanceReminderKind.CHECK_PAYMENT
                } ?: continue
                out += FinanceReminder(
                    id = reminderId,
                    paymentId = payment.id,
                    accountId = account.id,
                    title = payment.title,
                    amount = payment.amount,
                    dueDate = payment.due,
                    kind = kind,
                    actionLabel = kind.actionLabel,
                    fundingGap = gap,
                )
            }
        }
        return out.sortedWith(compareBy({ it.dueDate.epochDay }, { it.id }))
    }
}
