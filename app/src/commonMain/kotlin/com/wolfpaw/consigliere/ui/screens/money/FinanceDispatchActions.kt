package com.wolfpaw.consigliere.ui.screens.money

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.model.AccountId
import com.wolfpaw.consigliere.core.finance.FinanceAccountId
import com.wolfpaw.consigliere.core.finance.FinanceDispatchResult
import com.wolfpaw.consigliere.core.finance.FinanceOptionStatus
import com.wolfpaw.consigliere.core.finance.FinancePaymentId
import com.wolfpaw.consigliere.core.finance.FinanceReminder
import com.wolfpaw.consigliere.core.finance.FinanceReminderKind
import com.wolfpaw.consigliere.core.finance.FinanceRisk
import com.wolfpaw.consigliere.core.finance.FinanceTransferId
import com.wolfpaw.consigliere.core.finance.FinanceTransferOption

/**
 * Вид действия диспетчера 0.9. Он не совпадает с видом карточки один к одному:
 * напоминание о пополнении показывает карточку пополнения, а автоматическое списание
 * с достаточными деньгами идёт в свёрнутый список обеспеченных списаний.
 */
internal enum class FinanceDispatchActionKind {
    TOP_UP,
    TOP_UP_REMINDER,
    PAY_MANUAL,
    CHECK_PAYMENT,
    PAY_WITH_TOP_UP,
    MOVE_EARLIER,
    LEAVE,
    RISK,
    SECURED_WRITEOFF,
    ALREADY_TRANSFERRED,
}

/**
 * Карточка напоминания, которое человек вправе закрыть. Закрытие только убирает напоминание
 * из памяти экрана: оно не платит, не меняет профиль и не отменяет риск или перевод.
 */
private fun FinanceDispatchActionKind.isReminderCard(): Boolean = when (this) {
    FinanceDispatchActionKind.PAY_MANUAL,
    FinanceDispatchActionKind.CHECK_PAYMENT,
    FinanceDispatchActionKind.PAY_WITH_TOP_UP,
    FinanceDispatchActionKind.TOP_UP_REMINDER -> true
    else -> false
}

/**
 * Готовая карточка диспетчера вместе с полями для перехода.
 *
 * [card] уже содержит точные суммы, даты и ID, поэтому экран ничего не пересчитывает.
 * Остальные поля это тот же вариант [FinanceDispatchResult] в виде, удобном для открытия
 * существующего листа: перевода, подробностей плановой строки или правки записи.
 */
internal data class FinanceDispatchAction(
    val id: String,
    val kind: FinanceDispatchActionKind,
    val amount: Kop,
    val date: Date,
    val deadline: Date? = null,
    val accountId: FinanceAccountId? = null,
    val donorId: FinanceAccountId? = null,
    val paymentId: FinancePaymentId? = null,
    val reminderId: String? = null,
    val transferId: FinanceTransferId? = null,
    val fundingGap: Kop = Kop(0),
    val card: FinanceActionCard,
)

/** Готовые поля существующего листа перевода. null в [from] значит выбрать счёт по умолчанию. */
internal data class FinanceDispatchTransferDraft(
    val from: AccountId?,
    val to: AccountId,
    val amount: Kop,
    val date: Date,
)

/**
 * Устойчивый ключ выбранного варианта: он не зависит от номера строки в списке, но отличает
 * остаток той же нужды с другой суммой или датой. Им AppState помнит, что уже запланировал.
 */
internal fun financeDispatchOptionKey(option: FinanceTransferOption): String = listOf(
    option.status.name,
    option.transferId?.value.orEmpty(),
    option.recipientId.value,
    option.donorId?.value.orEmpty(),
    option.date.epochDay.toString(),
    option.deadline.epochDay.toString(),
    option.amountNow.v.toString(),
).joinToString("|")

/**
 * Чистый слой карточек диспетчера (B-755, ТЗ 9.1-9.3 и 11.1.5).
 *
 * Все суммы, даты, ID счетов и напоминаний приходят из [FinanceDispatchResult]. Здесь нет
 * денежной арифметики: вариант SCHEDULE, напоминание, риск и автоматическое списание
 * превращаются в готовый [FinanceActionCard] без изменения чисел. [find] возвращает действие
 * только для его собственной карточки, чтобы нажатие открывало именно её источник.
 */
internal object FinanceDispatchActions {
    /** Все действия результата. Порядок показа по приоритету задаёт [financeFirstActions]. */
    fun all(result: FinanceDispatchResult, accountNames: Map<String, String>): List<FinanceDispatchAction> {
        val out = ArrayList<FinanceDispatchAction>()
        result.options.forEach { option ->
            val action = when (option.status) {
                FinanceOptionStatus.SCHEDULE -> schedule(option, accountNames)
                FinanceOptionStatus.MOVE_EARLIER -> moveEarlier(option, accountNames)
                FinanceOptionStatus.LEAVE -> leave(option, accountNames)
                FinanceOptionStatus.ALREADY_TRANSFERRED -> alreadyTransferred(option, accountNames)
            }
            if (action != null) out += action
        }
        result.reminders.forEach { reminder ->
            reminder(reminder, accountNames)?.let(out::add)
        }
        result.risks.forEach { risk ->
            risk(risk, accountNames).let(out::add)
        }
        return out
    }

    /** Готовые карточки для [FinanceActionsBlock]. */
    fun cards(result: FinanceDispatchResult, accountNames: Map<String, String>): List<FinanceActionCard> =
        all(result, accountNames).map { it.card }

    /** Найти действие, из которого построена эта карточка. Чужой ID ничего не открывает. */
    fun find(
        result: FinanceDispatchResult,
        card: FinanceActionCard,
        accountNames: Map<String, String>,
    ): FinanceDispatchAction? = all(result, accountNames).firstOrNull { it.id == card.id }

    private fun schedule(
        option: FinanceTransferOption,
        accountNames: Map<String, String>,
    ): FinanceDispatchAction? {
        val donorId = option.donorId ?: return null
        if (donorId == option.recipientId || option.amountNow.v <= 0L) return null
        val donor = name(donorId, accountNames)
        val id = financeDispatchCardId(option)
        // К сроку нужно ровно needByDeadline, а amountNow может закрывать и следующие сроки.
        // В карточке с датой стоит нужда к сроку, но не больше того, что донор может дать сейчас.
        val toTransfer = minOf(option.amountNow.v, option.needByDeadline.v)
        return action(
            id = id,
            kind = FinanceDispatchActionKind.TOP_UP,
            uiKind = FinanceActionKind.TOP_UP,
            title = name(option.recipientId, accountNames),
            amount = Kop(toTransfer),
            date = option.planDate,
            deadline = option.deadline,
            dateText = "к " + dateText(option.deadline),
            detailText = scheduleDetail(option, donor),
            tone = FinanceActionTone.ATTENTION,
            accountId = option.recipientId,
            donorId = donorId,
            transferId = option.transferId,
        )
    }

    /**
     * Пояснение карточки пополнения по ТЗ 9.1 п.4: дата перевода, можно перевести больше нужды
     * к сроку, останется обеспечить. Числа только готовые из варианта.
     */
    private fun scheduleDetail(option: FinanceTransferOption, donor: String): String {
        val out = StringBuilder()
        out.append("Перевести ").append(dateText(option.planDate)).append(" с «").append(donor).append("».")
        if (option.amountNow.v > option.needByDeadline.v) {
            out.append(" Можно перевести ").append(rubAmount(option.amountNow))
            out.append(": это закроет нужду к сроку и следующие платежи.")
        } else if (option.amountNow.v < option.needByDeadline.v) {
            out.append(" К сроку нужно ").append(rubAmount(option.needByDeadline))
            out.append(", донор может дать только ").append(rubAmount(option.amountNow)).append(".")
        }
        if (option.remainsToFund.v > 0L) {
            out.append(" Останется обеспечить ").append(rubAmount(option.remainsToFund)).append(".")
        }
        if (option.reason.isNotBlank()) out.append(' ').append(option.reason)
        return out.toString()
    }

    private fun moveEarlier(
        option: FinanceTransferOption,
        accountNames: Map<String, String>,
    ): FinanceDispatchAction? {
        val transferId = option.transferId ?: return null
        // Перенести можно только запись профиля (`planned:<OpId>`). Перевод, рассчитанный
        // движком без Op (серия, остаток), не во что записать: карточка его не обещает.
        if (!transferId.value.startsWith("planned:")) return null
        val donorId = option.donorId ?: return null
        if (option.amountNow.v <= 0L) return null
        val donor = name(donorId, accountNames)
        return action(
            id = "move:" + transferId.value,
            kind = FinanceDispatchActionKind.MOVE_EARLIER,
            uiKind = FinanceActionKind.MOVE_EARLIER,
            title = name(option.recipientId, accountNames),
            amount = option.amountNow,
            date = option.date,
            deadline = option.deadline,
            dateText = "на " + dateText(option.date),
            detailText = "Перевод с «" + donor + "». Срок " +
                dateText(option.deadline) + ". " + option.reason,
            tone = FinanceActionTone.ATTENTION,
            accountId = option.recipientId,
            donorId = donorId,
            transferId = transferId,
        )
    }

    private fun leave(
        option: FinanceTransferOption,
        accountNames: Map<String, String>,
    ): FinanceDispatchAction = action(
        id = "leave:" + option.recipientId.value + ":" + option.date.epochDay + ":" +
            option.deadline.epochDay,
        kind = FinanceDispatchActionKind.LEAVE,
        uiKind = FinanceActionKind.LEAVE,
        title = name(option.recipientId, accountNames),
        amount = option.needByDeadline,
        date = option.date,
        deadline = option.deadline,
        dateText = "поступление " + dateText(option.date) + ", срок " + dateText(option.deadline),
        detailText = "Оставьте " + rubAmount(option.needByDeadline) +
            " на этом счёте для предстоящих списаний. Перевод не нужен.",
        tone = FinanceActionTone.NEUTRAL,
        accountId = option.recipientId,
    )

    private fun alreadyTransferred(
        option: FinanceTransferOption,
        accountNames: Map<String, String>,
    ): FinanceDispatchAction = action(
        id = "already:" + (
            option.transferId?.value ?: (option.recipientId.value + ":" + option.date.epochDay)
            ),
        kind = FinanceDispatchActionKind.ALREADY_TRANSFERRED,
        uiKind = FinanceActionKind.ALREADY_TRANSFERRED,
        title = name(option.recipientId, accountNames),
        amount = option.needByDeadline,
        date = option.date,
        deadline = option.deadline,
        dateText = "перевод " + dateText(option.date),
        detailText = option.reason,
        tone = FinanceActionTone.NEUTRAL,
        accountId = option.recipientId,
        donorId = option.donorId,
        transferId = option.transferId,
    )

    private fun reminder(
        reminder: FinanceReminder,
        accountNames: Map<String, String>,
    ): FinanceDispatchAction? {
        val account = name(reminder.accountId, accountNames)
        val missing = if (reminder.fundingGap.v > 0L) {
            " Не хватает " + rubAmount(reminder.fundingGap) + "."
        } else {
            " Деньги на счёте есть."
        }
        val accountTail = " Счёт «" + account + "»." + missing
        return when (reminder.kind) {
            FinanceReminderKind.PAY_MANUAL -> reminderAction(
                reminder = reminder,
                kind = FinanceDispatchActionKind.PAY_MANUAL,
                uiKind = FinanceActionKind.PAY_MANUAL,
                detailText = "Ручной платёж." + accountTail,
                tone = FinanceActionTone.ATTENTION,
            )
            FinanceReminderKind.CHECK_PAYMENT -> reminderAction(
                reminder = reminder,
                kind = FinanceDispatchActionKind.CHECK_PAYMENT,
                uiKind = FinanceActionKind.CHECK_PAYMENT,
                detailText = "Проверить оплату вручную." + accountTail,
                tone = FinanceActionTone.ATTENTION,
            )
            FinanceReminderKind.PAY_WITH_TOP_UP -> reminderAction(
                reminder = reminder,
                kind = FinanceDispatchActionKind.PAY_WITH_TOP_UP,
                uiKind = FinanceActionKind.PAY_WITH_TOP_UP,
                detailText = "Оплатить вручную и пополнить счёт." + accountTail,
                tone = FinanceActionTone.ATTENTION,
            )
            FinanceReminderKind.TOP_UP -> {
                if (reminder.fundingGap.v <= 0L) return null
                action(
                    id = reminder.id,
                    kind = FinanceDispatchActionKind.TOP_UP_REMINDER,
                    uiKind = FinanceActionKind.TOP_UP,
                    title = account,
                    amount = reminder.fundingGap,
                    date = reminder.dueDate,
                    dateText = "к " + dateText(reminder.dueDate),
                    detailText = "Платёж «" + reminder.title + "»: " +
                        rubAmount(reminder.amount) + ". Автосписание со счёта.",
                    tone = FinanceActionTone.ATTENTION,
                    accountId = reminder.accountId,
                    paymentId = reminder.paymentId,
                    reminderId = reminder.id,
                    fundingGap = reminder.fundingGap,
                )
            }
            FinanceReminderKind.AUTO_CALENDAR -> action(
                id = reminder.id,
                kind = FinanceDispatchActionKind.SECURED_WRITEOFF,
                uiKind = FinanceActionKind.SECURED_WRITEOFF,
                title = reminder.title,
                amount = reminder.amount,
                date = reminder.dueDate,
                dateText = "к " + dateText(reminder.dueDate),
                detailText = "Автосписание со счёта «" + account + "». Деньги на счёте есть.",
                tone = FinanceActionTone.NEUTRAL,
                accountId = reminder.accountId,
                paymentId = reminder.paymentId,
                reminderId = reminder.id,
                fundingGap = reminder.fundingGap,
            )
        }
    }

    private fun reminderAction(
        reminder: FinanceReminder,
        kind: FinanceDispatchActionKind,
        uiKind: FinanceActionKind,
        detailText: String,
        tone: FinanceActionTone,
    ): FinanceDispatchAction = action(
        id = reminder.id,
        kind = kind,
        uiKind = uiKind,
        title = reminder.title,
        amount = reminder.amount,
        date = reminder.dueDate,
        dateText = "к " + dateText(reminder.dueDate),
        detailText = detailText,
        tone = tone,
        accountId = reminder.accountId,
        paymentId = reminder.paymentId,
        reminderId = reminder.id,
        fundingGap = reminder.fundingGap,
    )

    private fun risk(risk: FinanceRisk, accountNames: Map<String, String>): FinanceDispatchAction = action(
        id = "risk:" + risk.recipientId.value + ":" + risk.date.epochDay,
        kind = FinanceDispatchActionKind.RISK,
        uiKind = FinanceActionKind.OVERDUE_RISK,
        title = name(risk.recipientId, accountNames),
        amount = risk.amount,
        date = risk.date,
        deadline = risk.date,
        dateText = "к " + dateText(risk.date),
        detailText = "Не хватает на обязательства к этому сроку.",
        tone = FinanceActionTone.DANGER,
        accountId = risk.recipientId,
    )

    private fun action(
        id: String,
        kind: FinanceDispatchActionKind,
        uiKind: FinanceActionKind,
        title: String,
        amount: Kop,
        date: Date,
        dateText: String,
        detailText: String,
        tone: FinanceActionTone,
        deadline: Date? = null,
        accountId: FinanceAccountId? = null,
        donorId: FinanceAccountId? = null,
        paymentId: FinancePaymentId? = null,
        reminderId: String? = null,
        transferId: FinanceTransferId? = null,
        fundingGap: Kop = Kop(0),
    ): FinanceDispatchAction = FinanceDispatchAction(
        id = id,
        kind = kind,
        amount = amount,
        date = date,
        deadline = deadline,
        accountId = accountId,
        donorId = donorId,
        paymentId = paymentId,
        reminderId = reminderId,
        transferId = transferId,
        fundingGap = fundingGap,
        card = FinanceActionCard(
            id = id,
            kind = uiKind,
            title = title,
            amountText = rubAmount(amount),
            dateText = dateText,
            detailText = detailText,
            tone = tone,
            dismissible = kind.isReminderCard(),
        ),
    )

    private fun name(id: FinanceAccountId, accountNames: Map<String, String>): String =
        accountNames[id.value] ?: id.value
}

/**
 * Поля существующего листа перевода для карточки пополнения.
 *
 * Для SCHEDULE донор уже выбран диспетчером. Для напоминания о пополнении модель не
 * называет донора: лист сам подставит счёт по умолчанию, а сумма и день останутся точными.
 * Для PAY_WITH_TOP_UP это сумма нехватки, а не сумма платежа.
 */
internal fun FinanceDispatchAction.topUpDraft(): FinanceDispatchTransferDraft? {
    val recipient = accountId ?: return null
    val amountToTopUp = when (kind) {
        FinanceDispatchActionKind.TOP_UP -> amount
        FinanceDispatchActionKind.TOP_UP_REMINDER -> fundingGap
        FinanceDispatchActionKind.PAY_WITH_TOP_UP -> fundingGap
        else -> return null
    }
    if (amountToTopUp.v <= 0L) return null
    return FinanceDispatchTransferDraft(
        from = donorId?.let { AccountId(it.value) },
        to = AccountId(recipient.value),
        amount = amountToTopUp,
        date = date,
    )
}

/** ID существующей записи перевода из моста: `planned:<OpId>`. */
internal fun FinanceDispatchAction.plannedOpId(): String? {
    if (kind != FinanceDispatchActionKind.MOVE_EARLIER) return null
    val raw = transferId?.value ?: return null
    if (!raw.startsWith("planned:")) return null
    return raw.removePrefix("planned:").takeIf { it.isNotBlank() }
}

/**
 * Ссылка на плановую строку из ID напоминания моста: `pay:<счёт>:<ref>@<дата>`.
 * Другой формат ID не угадывается: открыть подробности платежа тогда нельзя.
 */
internal fun FinanceDispatchAction.paymentFlow(): Flow? {
    if (kind != FinanceDispatchActionKind.PAY_MANUAL &&
        kind != FinanceDispatchActionKind.CHECK_PAYMENT &&
        kind != FinanceDispatchActionKind.PAY_WITH_TOP_UP
    ) {
        return null
    }
    val account = accountId?.value ?: return null
    val raw = paymentId?.value ?: return null
    val prefix = "pay:" + account + ":"
    val suffix = "@" + date
    if (!raw.startsWith(prefix) || !raw.endsWith(suffix)) return null
    val ref = raw.removePrefix(prefix).removeSuffix(suffix)
    if (ref.isBlank()) return null
    return Flow(
        date = date,
        kind = FlowKind.PAYMENT,
        title = card.title,
        amount = amount,
        ref = ref,
        account = account,
    )
}

/**
 * ID напоминания, которое закрывает эта карточка, или null для чужой карточки.
 *
 * Закрыть можно только ручное напоминание или напоминание о пополнении. У риска, перевода,
 * переноса и обеспеченного списания такого ID нет: закрытие не должно менять деньги.
 */
internal fun FinanceDispatchAction.dismissReminderId(): String? =
    reminderId?.takeIf { kind.isReminderCard() }
