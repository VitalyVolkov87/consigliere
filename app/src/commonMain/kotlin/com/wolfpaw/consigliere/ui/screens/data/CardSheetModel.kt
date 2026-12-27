package com.wolfpaw.consigliere.ui.screens.data

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.finance.FinanceCardGraceDue
import com.wolfpaw.consigliere.core.finance.FinanceCreditUnknown
import com.wolfpaw.consigliere.core.finance.FinanceSnapshot
import com.wolfpaw.consigliere.core.finance.cardAllowances
import com.wolfpaw.consigliere.core.model.AccountId
import com.wolfpaw.consigliere.core.model.Profile

/** Ближайший платёж по карте из снимка: дата, сколько денег уходит и полное ли погашение. */
data class CardSheetPayment(val date: Date, val amount: Kop, val full: Boolean)

/**
 * Числа листа карты из одного [FinanceSnapshot]: долг, свои деньги, доступный лимит, предел,
 * ближайший платёж календаря и срок льготы. Лист не считает второй раз и не читает старый движок.
 *
 * [minimumMissing] повторяет давнее решение владельца 14.12 (`B-539`, вариант В): если в условиях
 * нет ни процента, ни суммы минимума при долге, карточка предупреждает словами, а ноль не прячется.
 * [minimumUnknown] это причина, по которой минимум по выписке не назван числом: чистый Finance
 * не знает долг выписки и отдаёт `STATEMENT_UNKNOWN`, а не ноль. [nextPayment] это платёж
 * календаря карты (перевод или разовое погашение) не раньше даты снимка. [graceDeadline] это
 * ближайший срок льготы с остатком тела, даже если до него больше двух недель: тогда
 * предупреждения [FinanceSnapshot.cardGraceDue] ещё молчат, а строка листа уже называет срок.
 */
data class CardSheetModel(
    val id: AccountId,
    val name: String,
    val asOf: Date,
    val debt: Kop,
    val available: Kop,
    val own: Kop,
    val limit: Kop,
    val minimumMissing: Boolean,
    val minimumUnknown: FinanceCreditUnknown?,
    val nextPayment: CardSheetPayment?,
    val graceDeadline: FinanceCardGraceDue?,
    val minimumPlan: com.wolfpaw.consigliere.core.finance.CardMinimumPlan? = null,
    val budget: com.wolfpaw.consigliere.core.finance.FinanceCardBudget? = null,
)

/**
 * Собрать числа листа карты [cardId] из снимка и профиля. null значит, что снимок заблокирован
 * или карты в нём нет: лист показывает причину и не подставляет ни старые числа, ни ноль.
 *
 * Профиль нужен только для условий карты (условия и история минимума) и никогда для расчёта:
 * долг, лимит, свои деньги, платежи и сроки льготы уже в снимке.
 */
fun cardSheetModel(snapshot: FinanceSnapshot, profile: Profile, cardId: AccountId): CardSheetModel? {
    if (snapshot.blocked) return null
    val card = snapshot.cards.firstOrNull { it.id == cardId } ?: return null
    val terms = profile.accounts.firstOrNull { it.id == cardId }?.card
    val next = snapshot.cardPayments
        .filter { it.cardId == cardId && it.date >= snapshot.asOf }
        .minWithOrNull(compareBy({ it.date }, { it.ref }))
    return CardSheetModel(
        id = card.id,
        name = card.name,
        asOf = snapshot.asOf,
        debt = card.debt,
        available = card.available,
        own = card.own,
        limit = card.limit,
        minimumPlan = card.nextMinimum,
        budget = card.budget?.copy(availableToday = snapshot.cardAllowances()[card.id] ?: Kop(0)),
        minimumMissing = card.nextMinimum == null && cardMinimumMissing(terms, card.debt, snapshot.asOf),
        minimumUnknown = card.minimum.unknown,
        nextPayment = next?.let { CardSheetPayment(it.date, it.amount, it.full) },
        graceDeadline = snapshot.cardGraceDeadlines.firstOrNull { it.id == cardId },
    )
}
