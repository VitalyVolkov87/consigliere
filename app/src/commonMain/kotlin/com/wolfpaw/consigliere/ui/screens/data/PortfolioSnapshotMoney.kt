package com.wolfpaw.consigliere.ui.screens.data

import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.finance.FinanceSnapshot
import com.wolfpaw.consigliere.core.invest.PortfolioMoney
import com.wolfpaw.consigliere.core.model.Portfolio
import com.wolfpaw.consigliere.core.model.Profile

/**
 * Деньги портфеля по счетам чистого снимка: сумма остатков выбранных счетов на дату расчёта.
 * Портфель не второй котёл: его счета уже входят в свободные деньги и капитал один раз.
 * null значит, что снимок заблокирован или ни одного счёта портфеля в нём нет.
 */
internal fun portfolioMoneyFromSnapshot(
    profile: Profile,
    snapshot: FinanceSnapshot?,
    portfolio: Portfolio,
): PortfolioMoney? {
    if (snapshot == null || snapshot.blocked) return null
    val picked = portfolio.accounts.mapNotNull { id -> snapshot.accounts.firstOrNull { it.id == id } }
    if (picked.isEmpty()) return null
    val sum = Kop(picked.sumOf { it.own.v })
    val name = if (picked.size == 1) {
        picked.single().name
    } else {
        picked.size.toString() + " " + if (picked.size in 2..4) "счёта" else "счетов"
    }
    return PortfolioMoney(
        name = name,
        amount = sum,
        rateMissing = false,
        short = sum.v < portfolio.amount.v,
    )
}
