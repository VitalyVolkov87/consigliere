package com.wolfpaw.consigliere.ui.screens.data

import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.finance.FinanceSnapshot
import com.wolfpaw.consigliere.core.model.Account
import com.wolfpaw.consigliere.core.model.AccountId

/** Числа кредитной карты для листа «Счета» и формы счёта: долг и доступный лимит на дату снимка. */
data class AccountCardNumbers(val debt: Kop, val available: Kop)

/**
 * Числа листа «Счета» из одного [FinanceSnapshot]: карты с долгом и доступным лимитом на дату
 * расчёта. Лист не считает долг второй раз по старым данным профиля.
 *
 * null значит, что снимок заблокирован: тогда лист называет причину словами и не подставляет
 * ни число долга из профиля, ни ноль.
 */
data class AccountsSheetModel(val cards: Map<AccountId, AccountCardNumbers>) {
    fun card(id: AccountId): AccountCardNumbers? = cards[id]
}

/** Собрать числа карт из снимка. null значит, что снимок заблокирован. */
fun accountsSheetModel(snapshot: FinanceSnapshot): AccountsSheetModel? {
    if (snapshot.blocked) return null
    return AccountsSheetModel(
        cards = snapshot.cards.associate { it.id to AccountCardNumbers(it.debt, it.available) },
    )
}

/**
 * Правая строка счёта в списке «Счета»: у кредитной карты долг на дату снимка, у остальных
 * остаток из профиля. Если снимок заблокирован и долга карты нет, число не подставляется:
 * строка говорит «долг не рассчитан».
 */
internal fun accountRowMoney(acc: Account, card: AccountCardNumbers?): String {
    val own = amountInCurrency(acc.balance, acc.currency)
    if (acc.kind != Account.Kind.CREDIT_CARD) return own
    val debt = if (card == null) "не рассчитан" else amountInCurrency(card.debt, acc.currency)
    return own + " · долг " + debt
}
