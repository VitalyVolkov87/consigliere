package com.wolfpaw.consigliere.ui

import com.wolfpaw.consigliere.core.Currencies
import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.model.Account
import com.wolfpaw.consigliere.core.model.AccountId
import com.wolfpaw.consigliere.core.model.Bill
import com.wolfpaw.consigliere.core.model.Profile
import com.wolfpaw.consigliere.core.rateFor
import com.wolfpaw.consigliere.core.finance.FinanceSnapshot
import com.wolfpaw.consigliere.core.model.GoalId
import com.wolfpaw.consigliere.core.model.LoanId
import com.wolfpaw.consigliere.ui.screens.money.dateText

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

internal fun Account.canReceiveIncome() = kind != Account.Kind.CREDIT_CARD && Currencies.code(currency) == "RUB"

internal fun Account.canPayBills() = holdsFreeMoney && Currencies.code(currency) == "RUB"

internal fun Bill.canMoveFrom(id: AccountId, today: Date): Boolean {
    val start = from ?: return false
    return account == id && start.day(day.coerceIn(1, start.days)) > today
}

/** Ближайшее списание после начала действия условий, включая сам день изменения. */
private fun Bill.firstOnOrAfter(on: Date): Date? {
    val anchor = from ?: com.wolfpaw.consigliere.core.YearMonth(2000, 1)
    var month = maxOf(on.ym, from ?: on.ym)
    if (month.day(day.coerceAtMost(month.days)) < on) month = month.next()
    val elapsed = (month.y - anchor.y) * 12L + month.m - anchor.m
    val skip = ((-elapsed % every) + every) % every
    val n = month.m - 1 + skip
    val due = com.wolfpaw.consigliere.core.YearMonth(month.y + (n / 12).toInt(), (n % 12).toInt() + 1)
    if (until != null && due > requireNotNull(until)) return null
    return due.day(day.coerceAtMost(due.days))
}

internal fun Account.billProblem(bill: Bill, today: Date): String? {
    val first = bill.firstOnOrAfter(today) ?: return null
    if (openedOn?.let { first < it } == true) return "Первый платёж раньше открытия счёта."
    // Между двумя изменениями условия постоянны. Достаточно проверить первое списание каждого интервала.
    val dates = listOf(first) + changes.mapNotNull { if (it.from > first) bill.firstOnOrAfter(it.from) else null }
    if (dates.any { savingsOn(it) || Currencies.code(currencyOn(it)) != "RUB" } || kind == Account.Kind.CREDIT_CARD) {
        return "На дату платежа нужен обычный рублёвый счёт."
    }
    return null
}

internal fun Profile.moveFutureBills(source: AccountId, target: AccountId, today: Date): Profile {
    require(source != target && accounts.any { it.id == source })
    val destination = requireNotNull(accounts.firstOrNull { it.id == target && it.canPayBills() })
    require(bills.none { it.canMoveFrom(source, today) && destination.billProblem(it, today) != null })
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

private fun operationOpeningProblem(old: Profile, next: Profile): String? {
    if (next.ops.isEmpty() || (old.ops == next.ops && old.accounts == next.accounts)) return null
    val current = next.accounts.associateBy { it.id }
    val before = old.accounts.associateBy { it.id }
    val previous by lazy { old.ops.associateBy { it.id } }
    for (op in next.ops) {
        fun problem(id: AccountId): String? {
            val account = current[id] ?: return null
            val opened = account.openedOn ?: return null
            if (op.date >= opened) return null
            val original = previous[op.id]
            if (original?.date == op.date && (original.account == id || original.to == id) &&
                before[id]?.openedOn?.let { it > op.date } == true) return null
            return "Операция " + dateText(op.date) + " раньше открытия счёта «" + account.name +
                "» " + dateText(opened) + ". Проверьте обе даты."
        }
        problem(op.account)?.let { return it }
        op.to?.let { id -> problem(id)?.let { return it } }
    }
    return null
}

/** Проверяем также правки из сценария и журнала, которые не проходят через форму счёта. */
internal fun accountChangeProblem(old: Profile, next: Profile, today: Date): String? {
    operationOpeningProblem(old, next)?.let { return it }
    if (old.startDate != next.startDate && next.startDate > today) return "Начало плана позже сегодняшнего дня."
    if (old.accounts != next.accounts || old.bills != next.bills) {
        for (bill in next.bills) {
            val account = next.accounts.firstOrNull { it.id == bill.account } ?: continue
            val previous = old.bills.firstOrNull { it.id == bill.id }
            val before = old.accounts.firstOrNull { it.id == account.id }
            if (previous == bill && before == account) continue
            val issue = account.billProblem(bill, today) ?: continue
            if (previous?.account == account.id && before?.billProblem(previous, today) == issue) continue
            return "Платёж «" + bill.name + "». " + issue
        }
    }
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
        if (after.changes.any { it !in before.changes && (it.limit?.v ?: 0L) < 0L }) {
            return before.name + ". Лимит карты не может быть отрицательным."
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

internal fun Account.canPayOn(day: Date): Boolean =
    openedOn?.let { it > day } != true && kind != Account.Kind.CREDIT_CARD &&
        !savingsOn(day) && Currencies.code(currencyOn(day)) == "RUB"

private data class LoanConflict(val loan: LoanId, val account: AccountId, val day: Date)

private fun Profile.loanConflicts(plan: FinanceSnapshot, today: Date): Set<LoanConflict> {
    if (loans.isEmpty()) return emptySet()
    val sources = loans.associate { it.id to it.account }
    val byId = accounts.associateBy { it.id }
    return buildSet {
        for (row in plan.loanSchedule) {
            val source = byId[sources[row.loanId]] ?: continue
            fun checkDay(day: Date) {
                if (day < today) return
                if (!source.canPayOn(day)) {
                    add(LoanConflict(row.loanId, source.id, day))
                }
            }
            // Досрочный взнос может идти с другого счёта.
            if (row.debits.isEmpty() && row.payment.v > 0) checkDay(row.date)
            for (entry in row.debits) if (!entry.early && entry.amount.v > 0) checkDay(entry.date)
        }
    }
}

internal fun Profile.loanSourceProblem(plan: FinanceSnapshot, old: Profile, previous: FinanceSnapshot, today: Date): String? {
    val conflicts = loanConflicts(plan, today)
    if (conflicts.isEmpty()) return null
    val issue = (conflicts - old.loanConflicts(previous, today)).minByOrNull { it.day } ?: return null
    val loan = loans.first { it.id == issue.loan }
    val account = accounts.first { it.id == issue.account }
    return "Кредит «" + loan.name + "». Для платежа " + dateText(issue.day) +
        " счёт «" + account.name + "» недоступен. Выберите обычный рублёвый счёт, открытый к этой дате."
}

private data class GoalConflict(val goal: GoalId, val account: AccountId, val day: Date)

private fun Profile.goalConflicts(plan: FinanceSnapshot, today: Date): Set<GoalConflict> {
    if (goals.isEmpty() || plan.goalRoad.months.isEmpty()) return emptySet()
    val byStep = goals.associateBy { "goal:" + it.id.v }
    val byId = accounts.associateBy { it.id }
    return buildSet {
        for (month in plan.goalRoad.months) {
            if (month.ym < today.ym) continue
            for (move in month.moves) {
                if (move.amount.v <= 0L) continue
                val goal = byStep[move.step] ?: continue
                val source = byId[goal.account] ?: continue
                val day = month.ym.day(goal.day)
                if (day >= today && !source.canPayOn(day)) add(GoalConflict(goal.id, source.id, day))
            }
        }
    }
}

internal fun Profile.goalSourceProblem(plan: FinanceSnapshot, old: Profile, previous: FinanceSnapshot, today: Date): String? {
    val conflicts = goalConflicts(plan, today)
    if (conflicts.isEmpty()) return null
    val issue = (conflicts - old.goalConflicts(previous, today)).minByOrNull { it.day } ?: return null
    val goal = goals.first { it.id == issue.goal }
    val account = accounts.first { it.id == issue.account }
    return "Цель «" + goal.name + "». Для взноса " + dateText(issue.day) +
        " счёт «" + account.name + "» недоступен. Выберите обычный рублёвый счёт, открытый к этой дате."
}

/** Снимок уже учитывает пропуски и переносы отдельных вхождений. */
internal fun Profile.seriesOpeningProblem(plan: FinanceSnapshot, old: Profile, previous: FinanceSnapshot): String? {
    if (plan.seriesEntries.isEmpty()) return null
    val current = accounts.associateBy { it.id }
    val before by lazy { old.accounts.associateBy { it.id } }
    val original by lazy { previous.seriesEntries.associateBy { it.ref } }
    for (entry in plan.seriesEntries) {
        if (entry.paid.v <= 0L) continue
        fun problem(id: AccountId): String? {
            val account = current[id] ?: return null
            val opened = account.openedOn ?: return null
            if (entry.date >= opened) return null
            val prior = original[entry.ref]
            if (prior?.date == entry.date && prior.paid.v > 0L && (prior.account == id || prior.to == id) &&
                before[id]?.openedOn?.let { it > entry.date } == true) return null
            return "Повтор " + dateText(entry.date) + " раньше открытия счёта «" + account.name +
                "» " + dateText(opened) + ". Измените дату или выберите другой счёт."
        }
        problem(entry.account)?.let { return it }
        entry.to?.let { id -> problem(id)?.let { return it } }
    }
    return null
}
