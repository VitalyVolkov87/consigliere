package com.wolfpaw.consigliere.claude.core.store

import com.wolfpaw.consigliere.claude.core.BalancePoint
import com.wolfpaw.consigliere.claude.core.Date
import com.wolfpaw.consigliere.claude.core.Loan
import com.wolfpaw.consigliere.claude.core.LoanTerms
import com.wolfpaw.consigliere.claude.core.Recurring
import com.wolfpaw.consigliere.claude.core.Strategy

/**
 * Правки профиля, которые берегут прошлое. Учёт пересчитывает остатки от начала по расписанию,
 * поэтому новые условия (сумма, день, счёт, ставка) действуют только с сегодняшнего дня,
 * а прошлые операции остаются такими, какими были. Переименование меняет запись на месте.
 */
object Edits {
    private fun Budget.started(today: Date) = opening.date < today

    /** Сохранить регулярную операцию. Новые условия — с [today]: прежняя версия заканчивается вчера. */
    fun saveRecurring(budget: Budget, old: Recurring?, new: Recurring, today: Date, newId: String): Command {
        val started = budget.started(today)
        if (old == null) {
            val from = new.from?.let { maxOf(it, today) } ?: today
            return Commands.UpsertRecurring(if (started) new.copy(from = from) else new)
        }
        val inPlace = !started || (old.from != null && old.from >= today) || new.copy(name = old.name) == old
        if (inPlace) return Commands.UpsertRecurring(new.copy(id = old.id))
        return Commands.Batch(
            listOf(
                Commands.UpsertRecurring(old.copy(until = today.minusDays(1))),
                Commands.UpsertRecurring(new.copy(id = newId, from = today)),
            ),
            "Изменено «${new.name}» с сегодняшнего дня",
        )
    }

    /** Убрать регулярную операцию: если она уже действовала, она просто заканчивается вчера. */
    fun removeRecurring(budget: Budget, old: Recurring, today: Date): Command =
        if (!budget.started(today) || (old.from != null && old.from >= today)) Commands.Batch(listOf(Commands.RemoveRecurring(old.id)), "Удалено «${old.name}»")
        else Commands.Batch(listOf(Commands.UpsertRecurring(old.copy(until = today.minusDays(1)))), "Удалено «${old.name}»")

    /**
     * Закрепить сегодняшние долги всех кредитов: дальнейшие правки (очередь, режим досрочки, ставка)
     * не должны переписывать, куда ушли прошлые платежи и досрочки.
     */
    private fun pinned(loans: List<Loan>, current: List<Loan>, today: Date): List<Loan> = loans.map { l ->
        val now = current.firstOrNull { it.id == l.id } ?: return@map l
        if (l.issue != null && l.issue > today) return@map l
        if (l.corrections.any { it.date == today }) l
        else l.copy(corrections = l.corrections + BalancePoint(today, now.balance))
    }

    /**
     * Сохранить кредит. [new].balance — долг сейчас (после сегодняшнего платежа, если он был).
     * [stored] — запись в профиле, [current] — все кредиты на сегодня (с докрученными долгами).
     * Новые условия (ставка, платёж, день, счёт) — с завтрашнего дня; другой долг — поправка на сегодня.
     * Прошлые платежи в учёте остаются как были.
     */
    fun saveLoan(budget: Budget, stored: Loan?, current: List<Loan>, new: Loan, today: Date): Command {
        val started = budget.started(today)
        val now = stored?.let { s -> current.firstOrNull { it.id == s.id } }
        if (stored == null || now == null) {
            // Новый кредит учитывается с завтрашнего дня, если учёт уже идёт; будущий — с даты получения.
            val issue = new.issue ?: if (started) today.plusDays(1) else null
            return Commands.UpsertLoan(new.copy(issue = issue, terms = emptyList(), corrections = emptyList()))
        }
        if (new.copy(name = now.name) == now) return Commands.UpsertLoan(stored.copy(name = new.name))
        val notYetActive = stored.issue != null && stored.issue > today
        if (!started || notYetActive) {
            return Commands.UpsertLoan(new.copy(id = stored.id, issue = stored.issue, receiveTo = new.receiveTo ?: stored.receiveTo,
                terms = emptyList(), corrections = emptyList(), basePayment = null))
        }
        val tomorrow = today.plusDays(1)
        val termsChanged = new.annualRateBp != now.annualRateBp || new.payment != now.payment || new.paymentDay != now.paymentDay || new.account != now.account
        val terms = if (!termsChanged) stored.terms else stored.terms.filter { it.from < tomorrow } + LoanTerms(
            from = tomorrow,
            rateBp = new.annualRateBp.takeIf { it != now.annualRateBp },
            payment = new.payment.takeIf { it != now.payment },
            day = new.paymentDay.takeIf { it != now.paymentDay },
            account = new.account.takeIf { it != now.account },
        )
        val edited = stored.copy(
            name = new.name, strategyOrder = new.strategyOrder, reduce = new.reduce, kind = new.kind, payType = new.payType,
            dailyInterest = new.dailyInterest, skips = new.skips, prepayDay = new.prepayDay, minPrepay = new.minPrepay, terms = terms,
            basePayment = if (new.payment != now.payment) null else stored.basePayment,
        )
        val all = pinned(budget.profile.loans.map { if (it.id == stored.id) edited else it }, current, today).map { l ->
            if (l.id == stored.id && new.balance != now.balance) l.copy(corrections = l.corrections.filter { it.date != today } + BalancePoint(today, new.balance)) else l
        }
        return Commands.Batch(all.map { Commands.UpsertLoan(it) }, "Изменён кредит «${new.name}»")
    }

    /** Убрать кредит: введённый по ошибке — совсем, действовавший — закрыть с сегодняшнего дня (прошлые платежи остаются). */
    fun removeLoan(budget: Budget, stored: Loan, today: Date): Command =
        if (!budget.started(today) || (stored.issue != null && stored.issue > today)) Commands.Batch(listOf(Commands.RemoveLoan(stored.id)), "Удалён кредит «${stored.name}»")
        else Commands.Batch(listOf(Commands.UpsertLoan(stored.copy(closedAt = today))), "Закрыт кредит «${stored.name}»")

    /** Порядок досрочки: закрепить сегодняшние долги, чтобы прошлые досрочки не перераспределились. */
    fun reorderLoans(budget: Budget, current: List<Loan>, order: Map<String, Int?>, today: Date): Command {
        val loans = budget.profile.loans.map { l -> if (l.id in order) l.copy(strategyOrder = order[l.id]) else l }
        val all = if (budget.started(today)) pinned(loans, current, today) else loans
        return Commands.Batch(all.map { Commands.UpsertLoan(it) }, "Изменена очередь досрочки")
    }

    /** Новые условия досрочки действуют с завтрашнего дня; сегодняшняя досрочка уже прошла по прежним. */
    fun saveStrategy(budget: Budget, new: Strategy?, today: Date, current: List<Loan> = emptyList()): Command {
        val set = Commands.SetStrategy(new, keepUntil = if (budget.started(today)) today else null)
        if (!budget.started(today) || current.isEmpty()) return set
        return Commands.Batch(pinned(budget.profile.loans, current, today).map { Commands.UpsertLoan(it) } + set, set.label)
    }
}
