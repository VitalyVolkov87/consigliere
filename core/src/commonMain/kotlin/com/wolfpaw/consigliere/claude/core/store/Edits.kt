package com.wolfpaw.consigliere.claude.core.store

import com.wolfpaw.consigliere.claude.core.Date
import com.wolfpaw.consigliere.claude.core.Loan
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
     * Сохранить кредит. [new].balance — долг сейчас, после сегодняшнего платежа, если он был.
     * [stored] — запись в профиле, [current] — она же на сегодня (с докрученным долгом).
     * Новые условия — новая версия с завтрашнего дня; прежняя платит по-старому до сегодня включительно.
     */
    fun saveLoan(budget: Budget, stored: Loan?, current: Loan?, new: Loan, today: Date, newId: String): Command {
        val started = budget.started(today)
        if (stored == null || current == null) {
            return Commands.UpsertLoan(if (started) new.copy(from = today.plusDays(1), until = null) else new.copy(from = null, until = null))
        }
        if (new.copy(name = current.name) == current) return Commands.UpsertLoan(stored.copy(name = new.name))
        val notYetActive = stored.from != null && stored.from > today
        if (!started || notYetActive) return Commands.UpsertLoan(new.copy(id = stored.id, from = stored.from, until = null))
        return Commands.Batch(
            listOf(
                Commands.UpsertLoan(stored.copy(until = today)),
                Commands.UpsertLoan(new.copy(id = newId, from = today.plusDays(1), until = null)),
            ),
            "Изменён кредит «${new.name}»",
        )
    }

    /** Убрать кредит (закрыт или введён по ошибке). Прошлые платежи в учёте сохраняются. */
    fun removeLoan(budget: Budget, stored: Loan, today: Date): Command =
        if (!budget.started(today) || (stored.from != null && stored.from > today)) Commands.Batch(listOf(Commands.RemoveLoan(stored.id)), "Удалён кредит «${stored.name}»")
        else Commands.Batch(listOf(Commands.UpsertLoan(stored.copy(until = today))), "Удалён кредит «${stored.name}»")

    /** Новые условия досрочки действуют с завтрашнего дня; сегодняшняя досрочка уже прошла по прежним. */
    fun saveStrategy(budget: Budget, new: Strategy?, today: Date): Command =
        Commands.SetStrategy(new, keepUntil = if (budget.started(today)) today else null)
}
