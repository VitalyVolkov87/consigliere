package com.wolfpaw.consigliere.ui.screens.money

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.finance.FinanceCreditUnknown
import com.wolfpaw.consigliere.core.finance.FinanceIncomeTopUp
import com.wolfpaw.consigliere.core.finance.FinanceTransferOption

/** Устойчивый ключ карточки пополнения: один счёт и один день дают одну карточку. */
internal fun financeTopUpId(short: AccountShort): String =
    "topup:" + short.account.v + ":" + short.date.epochDay

/**
 * Карточки «Что сделать» для нехватки на счёте по текущему плану.
 *
 * Деньги и дата уже посчитаны движком в [AccountShort]: экран не складывает и не округляет.
 * Если перевод возможен, [AccountShort.from] и [AccountShort.fromName] называют донора; если
 * запаса нет, карточка предупреждает и показывает, сколько свободно на других счетах.
 */
internal fun financeShortActionCards(shorts: List<AccountShort>): List<FinanceActionCard> =
    shorts.filter { it.missing.v > 0L }.map { short ->
        val donor = short.fromName
        FinanceActionCard(
            id = financeTopUpId(short),
            kind = FinanceActionKind.TOP_UP,
            title = short.name,
            amountText = rubAmount(short.missing),
            dateText = "к " + dateText(short.date),
            detailText = if (donor != null) {
                "Перевести с «" + donor + "»"
            } else {
                "Свободно на других счетах: " + rubAmount(short.fromSpare)
            },
            tone = if (donor != null) FinanceActionTone.ATTENTION else FinanceActionTone.DANGER,
        )
    }

/** Ключ карточки нового перевода диспетчера: он же ключ варианта, а не номер строки в списке. */
internal fun financeDispatchCardId(option: FinanceTransferOption): String =
    "dispatch:" + (option.transferId?.value ?: (option.recipientId.value + ":" + option.date.epochDay))

/**
 * Карточки агрегированных предложений по каждому приходу денег (решение владельца 25.12):
 * одна карточка на счёт-получатель и приход, в сумме все платежи до следующего прихода.
 * Если пополнение по приходу уже показано своей карточкой, карточка нехватки того же платежа
 * не дублирует его (решение владельца 01.01.2027, `B-829`: подтверждений платежа нет).
 */
internal fun FinanceActionCard.withAggregateTransfer(covered: Boolean): FinanceActionCard? = when {
    !covered -> this
    kind == FinanceActionKind.TOP_UP -> null
    kind == FinanceActionKind.PAY_WITH_TOP_UP -> null
    else -> this
}

private fun incomePrefix(ref: String): String = when (ref.substringBefore(':')) {
    "salary" -> "с зарплаты"
    "advance" -> "с аванса"
    "bonus" -> "с премии"
    "vacation" -> "с отпускных"
    "sick" -> "с больничного"
    "pension" -> "с пенсии"
    "income" -> "с дохода"
    else -> "с поступления"
}

/** Устойчивый ключ карточки агрегированного пополнения: приход и счёт-получатель. */
internal fun financeIncomeTopUpCardId(t: FinanceIncomeTopUp): String =
    "incometopup:" + t.incomeDate.epochDay + ":" + t.recipient.v + ":" + t.incomeRef

/** Карточки агрегированных пополнений: сумма, дата прихода и состав платежей готовыми строками. */
internal fun financeIncomeTopUpCards(topUps: List<FinanceIncomeTopUp>): List<FinanceActionCard> =
    topUps.map { t ->
        val rows = t.payments.map {
            (dateText(it.date) + " · " + it.title.removePrefix("Платёж: ")) to rubAmount(it.amount)
        }
        val covered = Kop(t.paymentsTotal.v - t.totalNeed.v)
        val due = dateText(t.shortageDate)
        val explanation = buildList {
            add(if (t.beforeIncome) "Денег не хватит " + due + " до зачисления дохода. Сначала учтены списания."
                else "Первая нехватка по прогнозу · " + due)
            if (t.unfunded) add("На других счетах нет свободной суммы для этого перевода.")
            if (t.amount != t.totalNeed) add("Всего не хватает " + rubAmount(t.totalNeed) + ".")
            if (covered.v > 0L) add("Из " + rubAmount(t.paymentsTotal) + " по плану покрыто " + rubAmount(covered) + ".")
        }
        FinanceActionCard(
            id = financeIncomeTopUpCardId(t),
            kind = if (t.unfunded) FinanceActionKind.OVERDUE_RISK else FinanceActionKind.TOP_UP,
            title = t.recipientName,
            amountText = rubAmount(t.amount),
            dateText = when {
                t.unfunded -> "К " + due
                t.immediate -> "Сегодня · " + t.sourceName
                t.incomeRef.startsWith("balance:") -> "Перевод " + dateText(t.incomeDate) + " со счёта «" + t.sourceName + "»"
                else -> incomePrefix(t.incomeRef) + " " + dateText(t.incomeDate) +
                    if (t.sourceName.isBlank()) "" else " · " + t.sourceName
            },
            statusText = if (t.unfunded) "Не хватает на платёж" else "",
            detailText = explanation.joinToString("\n"),
            paymentRows = rows,
            paymentsLabel = "Списания · " + rubAmount(t.paymentsTotal),
            tone = if (t.unfunded) FinanceActionTone.DANGER else FinanceActionTone.ATTENTION,
        )
    }

/**
 * Предложения пополнений для показанного месяца: либо сам приход в этом месяце, либо один из
 * платежей его периода в этом месяце. Так подсказка «с зарплаты 30.12» видна и в декабре,
 * и в январе, где стоят платежи 12.01 и 21.01, а не пропадает при перелистывании месяца.
 */
internal fun incomeTopUpsForMonth(topUps: List<FinanceIncomeTopUp>, ym: YearMonth): List<FinanceIncomeTopUp> =
    topUps.filter { t -> t.incomeDate.ym == ym || t.payments.any { it.date.ym == ym } }

/** Черновик листа «Пополнить»: счёт прихода, получатель, сумма и дата прихода. */
internal fun financeIncomeTopUpDraft(t: FinanceIncomeTopUp, asOf: Date): FinanceDispatchTransferDraft =
    FinanceDispatchTransferDraft(
        from = t.incomeAccount,
        to = t.recipient,
        amount = t.amount,
        date = maxOf(t.incomeDate, asOf),
    )

/**
 * Строка календарной доступности 0.9 для карточки «Свободные деньги» (ТЗ 2.0, 7.4 п.5).
 *
 * Числа, дата и признак «после поступления» уже посчитаны движком в [MoneyView]. Текст только
 * печатает их: ничего не складывает, не вычитает и не округляет. null значит, что доступность
 * для этого месяца не считается (прошлый или будущий месяц, старый расчёт, нет данных):
 * строку на экране тогда не показываем, чтобы не выдавать ноль за ответ.
 */
internal fun financeAvailabilityText(view: MoneyView): String? {
    if (!view.financeAvailabilityKnown) return null
    return financeAvailabilityText(
        now = view.financeAvailableNow,
        later = view.financeAvailableLater,
        firstDate = view.financeFirstAvailableDate,
        afterIncome = view.financeFirstAvailableAfterIncome,
        shortfall = view.financeGuideShortfall,
    )
}

/** Та же строка из готовых полей MoneyView: одна формулировка для всех состояний доступности. */
internal fun financeAvailabilityText(
    now: Kop,
    later: Kop,
    firstDate: Date?,
    afterIncome: Boolean,
    shortfall: Kop,
): String {
    val head = "Запас после плановых трат: " + rubAmount(now)
    val tail = if (later.v > 0L && firstDate != null) {
        if (afterIncome) {
            ". После поступления " + dateText(firstDate) + " запас вырастет на " + rubAmount(later)
        } else {
            ". " + dateText(firstDate) + " запас вырастет на " + rubAmount(later)
        }
    } else {
        ""
    }
    val lack = if (shortfall.v > 0L) ". До плановой суммы не хватает " + rubAmount(shortfall) else ""
    return head + tail + lack
}

/**
 * Строка книги 0.9 про доступное по картам для блока сумм «Денег» (волна 397).
 *
 * Печатает только готовые поля MoneyView: сама ничего не складывает и не пересчитывает.
 * null значит, что снимка FinanceCredit в этом месяце нет (старый расчёт, прошлый или будущий месяц,
 * нет кредитных карт): строку тогда не показываем. Известная сумма называется суммой. Unknown
 * остаётся предупреждением: ноль не показывается вместо неизвестного и льгота не обещается.
 */
internal fun financeCreditText(view: MoneyView): String? {
    if (!view.financeCreditChecked) return null
    if (view.financeCreditCards.isEmpty()) return null
    val available = view.financeCreditAvailable ?: return null
    val amount = available.amount
    if (amount != null) return CARD_AVAILABLE_LABEL + " с учётом состава долга: " + rubAmount(amount)
    return CARD_AVAILABLE_LABEL + " не рассчитано: " + financeCreditUnknownText(available.unknown) +
        ". Сумма выше: прежняя оценка по лимиту и долгу."
}

/** Причина unknown словами человека: одна для всех экранов, без обещаний сроков и сумм. */
internal fun financeCreditUnknownText(unknown: FinanceCreditUnknown?): String = when (unknown) {
    FinanceCreditUnknown.NO_TERMS -> "не заполнены условия карты"
    FinanceCreditUnknown.GROUPS_UNKNOWN -> "неизвестен состав долга карты"
    FinanceCreditUnknown.GRACE_DUE_UNKNOWN -> "неизвестен срок льготы"
    FinanceCreditUnknown.GRACE_RULE_UNKNOWN -> "неизвестно правило процентов после срока льготы"
    FinanceCreditUnknown.GRACE_LOST -> "срок льготы уже прошёл"
    FinanceCreditUnknown.STATEMENT_UNKNOWN -> "нужна выписка по карте"
    null -> "причина не названа"
}
