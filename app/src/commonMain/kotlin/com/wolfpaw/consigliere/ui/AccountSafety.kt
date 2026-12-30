package com.wolfpaw.consigliere.ui

import com.wolfpaw.consigliere.core.Currencies
import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.model.Account
import com.wolfpaw.consigliere.core.model.AccountId
import com.wolfpaw.consigliere.core.model.Bill
import com.wolfpaw.consigliere.core.model.Profile
import com.wolfpaw.consigliere.core.rateFor

/** История и обе стороны переводов остаются привязаны к исходному счёту. */
internal fun Profile.accountLinks(id: AccountId): List<String> = buildList {
    fun count(label: String, n: Int) { if (n > 0) add(label + " · " + n) }
    count("Места работы", jobs.count { it.account == id })
    count("Доходы с учётом прошлых условий", incomes.count { it.account == id || it.changes.any { c -> c.account == id } })
    count("Пенсии", pensions.count { it.account == id })
    count("Кредиты", loans.count { it.account == id })
    bills.filter { it.account == id }.forEach { add("Платёж «" + it.name + "»") }
    count("Цели и взносы", goals.count { it.account == id || it.ops.any { op -> op.account == id } })
    count("Операции", ops.count { it.account == id || it.to == id })
    count("Разовые операции", oneOffs.count { it.account == id || it.card == id || it.to == id })
    count("Повторы", seriesVersions.filter { it.accountId == id || it.to == id }.distinctBy { it.seriesId }.size)
    count("Сверки", observations.count { it.account == id })
    count("Инструменты", tools.count { it.account == id })
    count("Портфели", portfolios.count { id in it.accounts })
    if (deduction.account == id) add("Возврат вычета")
    if (savingsAccount == id) add("Копилка")
    if ("card:" + id.v in goalOrder) add("Цель погашения карты")
}

internal fun Account.canPayBills() = holdsFreeMoney && Currencies.code(currency) == "RUB"

internal fun Bill.canMoveFrom(id: AccountId, today: Date): Boolean {
    val start = from ?: return false
    return account == id && start.day(day.coerceIn(1, start.days)) > today
}

internal fun Profile.moveFutureBills(source: AccountId, target: AccountId, today: Date): Profile {
    require(source != target && accounts.any { it.id == source })
    require(accounts.any { it.id == target && it.canPayBills() })
    return copy(bills = bills.map { if (it.canMoveFrom(source, today)) it.copy(account = target) else it })
}

internal fun Profile.deletionProblem(account: Account): String? {
    if (account.kind == Account.Kind.CASH) return "Наличные нужны для записи расходов."
    if (accounts.none { it.id != account.id }) return "Добавьте другой счёт перед удалением последнего."
    val links = accountLinks(account.id)
    if (links.isNotEmpty()) return "Счёт используется. " + links.joinToString(", ") + "."
    if (account.debt.v != 0L) return "Сначала погасите долг по карте."
    if (account.balance.v != 0L) return "Сначала сверьте остаток и переведите деньги на другой счёт."
    return null
}

internal fun Profile.currencyLocked(account: Account): Boolean =
    account.debt.v != 0L || account.changes.isNotEmpty() || accountLinks(account.id).isNotEmpty() ||
        (account.balance.v != 0L && !rateFor(rates, account.currency, startDate).missing)

/** Проверяем также правки из сценария и журнала, которые не проходят через форму счёта. */
internal fun accountChangeProblem(old: Profile, next: Profile, today: Date): String? {
    if (old.startDate != next.startDate && next.startDate > today) return "Начало плана позже сегодняшнего дня."
    if (old.accounts == next.accounts && old.rates == next.rates) return null
    for (before in old.accounts) {
        val after = next.accounts.firstOrNull { it.id == before.id }
        if (after == null) {
            next.deletionProblem(before)?.let { return before.name + ". " + it }
            continue
        }
        if (before.kind == Account.Kind.CASH && after.kind != before.kind) return "Сохраните счёт наличных."
        if (Currencies.code(before.currency) != Currencies.code(after.currency) && old.currencyLocked(before)) {
            return before.name + ". Для другой валюты создайте отдельный счёт. Это сохранит суммы прошлых операций."
        }
        if (after.savings && !before.savings && next.bills.any { it.account == after.id }) {
            return before.name + ". Сначала смените счёт в регулярных платежах."
        }
    }
    for (account in next.accounts) {
        if (Currencies.code(account.currency) == "RUB") continue
        val before = old.accounts.firstOrNull { it.id == account.id }
        val rate = rateFor(next.rates, account.currency, today)
        if (rate.missing && (before?.currency != account.currency || !rateFor(old.rates, account.currency, today).missing)) {
            return account.name + ". Добавьте курс " + account.currency + " в разделе «Валюты и курсы»."
        }
    }
    return null
}
