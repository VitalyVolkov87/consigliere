package com.wolfpaw.consigliere.claude.core.store

import com.wolfpaw.consigliere.claude.core.Account
import com.wolfpaw.consigliere.claude.core.Date
import com.wolfpaw.consigliere.claude.core.Fact
import com.wolfpaw.consigliere.claude.core.Loan
import com.wolfpaw.consigliere.claude.core.Money
import com.wolfpaw.consigliere.claude.core.OneOff
import com.wolfpaw.consigliere.claude.core.PeriodPolicy
import com.wolfpaw.consigliere.claude.core.PrepayPriority
import com.wolfpaw.consigliere.claude.core.Profile
import com.wolfpaw.consigliere.claude.core.Receipt
import com.wolfpaw.consigliere.claude.core.Recurring
import com.wolfpaw.consigliere.claude.core.Snapshot
import com.wolfpaw.consigliere.claude.core.Spending
import com.wolfpaw.consigliere.claude.core.Strategy
import com.wolfpaw.consigliere.claude.core.StrategyPeriod
import com.wolfpaw.consigliere.claude.core.Transfer
import com.wolfpaw.consigliere.claude.core.YearMonth

/**
 * Команда — одно действие человека. Меняет только свои сущности в текущем документе
 * и никогда не записывает профиль целиком из старой копии (так терялись данные в «Деньгах»).
 */
sealed interface Command {
    /** Подпись для кнопки «Вернуть»: «Удалена трата 1 250 ₽». */
    val label: String
    fun apply(doc: Document): Document
}

private fun Document.editActive(edit: (Budget) -> Budget): Document {
    val active = active ?: error("Нет активного профиля")
    return copy(budgets = budgets.map { if (it.id == active.id) edit(it) else it })
}

private fun Document.editProfile(edit: (Profile) -> Profile): Document = editActive { it.copy(profile = edit(it.profile)) }

private fun <T> List<T>.upsert(item: T, id: (T) -> String): List<T> =
    if (any { id(it) == id(item) }) map { if (id(it) == id(item)) item else it } else this + item

object Commands {
    data class CreateBudget(val budget: Budget) : Command {
        override val label = "Создан профиль «${budget.name}»"
        override fun apply(doc: Document) = Document(doc.budgets.upsert(budget) { it.id }, budget.id, doc.theme)
    }

    data class SetTheme(val theme: Int) : Command {
        override val label = "Изменена тема"
        override fun apply(doc: Document) = doc.copy(theme = theme)
    }

    /** Заменить профиль бюджета целиком — только для правок из одного места (мастер, своя сумма на жизнь, настройки). */
    data class EditProfile(override val label: String, val edit: (Profile) -> Profile) : Command {
        override fun apply(doc: Document): Document {
            val active = doc.active ?: error("Нет активного профиля")
            return doc.copy(budgets = doc.budgets.map { if (it.id == active.id) it.copy(profile = edit(it.profile)) else it })
        }
    }

    /** Правка бюджета целиком: начальные остатки, потраченное до начала учёта. */
    data class EditBudget(override val label: String, val edit: (Budget) -> Budget) : Command {
        override fun apply(doc: Document): Document {
            val active = doc.active ?: error("Нет активного профиля")
            return doc.copy(budgets = doc.budgets.map { if (it.id == active.id) edit(it) else it })
        }
    }

    data class SelectBudget(val id: String) : Command {
        override val label = "Сменён профиль"
        override fun apply(doc: Document) = doc.copy(activeId = id)
    }

    data class DeleteBudget(val id: String) : Command {
        override val label = "Удалён профиль"
        override fun apply(doc: Document): Document {
            val rest = doc.budgets.filter { it.id != id }
            return Document(rest, if (doc.activeId == id) rest.firstOrNull()?.id ?: "" else doc.activeId, doc.theme)
        }
    }

    data class AddFact(val fact: Fact, override val label: String) : Command {
        override fun apply(doc: Document) = doc.editActive { b ->
            require(b.facts.none { it.id == fact.id }) { "Факт ${fact.id} уже есть" }
            b.copy(facts = b.facts + fact)
        }
    }

    data class UpdateFact(val fact: Fact, override val label: String) : Command {
        override fun apply(doc: Document) = doc.editActive { b -> b.copy(facts = b.facts.map { if (it.id == fact.id) fact else it }) }
    }

    data class RemoveFact(val id: String, override val label: String) : Command {
        override fun apply(doc: Document) = doc.editActive { b -> b.copy(facts = b.facts.filter { it.id != id }) }
    }

    /** Счёт. [openingBalance] — для нового счёта: сколько на нём было с начала учёта (до него счёт не вёлся). */
    data class UpsertAccount(val account: Account, val openingBalance: Money? = null) : Command {
        override val label = "Сохранён счёт «${account.name}»"
        override fun apply(doc: Document) = doc.editActive { b ->
            val profile = b.profile.copy(accounts = b.profile.accounts.upsert(account) { a -> a.id })
            val balances = if (openingBalance == null) b.openingBalances else b.openingBalances + (account.id to openingBalance)
            b.copy(profile = profile, openingBalances = balances)
        }
    }

    /** Убрать счёт, по которому ничего не записано и ничего не запланировано. */
    data class RemoveAccount(val id: String) : Command {
        override val label = "Удалён счёт"
        override fun apply(doc: Document) = doc.editActive { b ->
            val p = b.profile
            val used = p.recurring.any { it.account == id || it.toAccount == id } || p.oneOffs.any { it.account == id } ||
                p.loans.any { it.account == id || it.receiveTo == id } || p.salaries.any { it.account == id } || p.goals.any { it.account == id } ||
                p.extraPrepays.any { it.account == id } || p.strategy?.account == id || p.strategy?.savingsAccount == id || b.facts.any { f ->
                    when (f) {
                        is Spending -> f.account == id
                        is Receipt -> f.account == id
                        is Transfer -> f.from == id || f.to == id
                        is Snapshot -> id in f.balances
                    }
                }
            require(!used) { "По счёту есть записи или платежи — его нельзя удалить, можно переименовать" }
            require(p.accounts.count { it.inBudget && it.id != id } > 0) { "Нужен хотя бы один счёт бюджета" }
            b.copy(profile = p.copy(accounts = p.accounts.filter { it.id != id }), openingBalances = b.openingBalances - id)
        }
    }

    /** Несколько изменений одним действием: «Вернуть» отменяет их вместе. */
    data class Batch(val commands: List<Command>, override val label: String) : Command {
        override fun apply(doc: Document) = commands.fold(doc) { d, c -> c.apply(d) }
    }

    data class UpsertLoan(val loan: Loan) : Command {
        override val label = "Изменён кредит «${loan.name}»"
        override fun apply(doc: Document) = doc.editProfile { it.copy(loans = it.loans.upsert(loan) { l -> l.id }) }
    }

    data class RemoveLoan(val id: String) : Command {
        override val label = "Удалён кредит"
        override fun apply(doc: Document) = doc.editProfile { it.copy(loans = it.loans.filter { l -> l.id != id }) }
    }

    data class UpsertRecurring(val item: Recurring) : Command {
        override val label = "Изменено «${item.name}»"
        override fun apply(doc: Document) = doc.editProfile { it.copy(recurring = it.recurring.upsert(item) { r -> r.id }) }
    }

    data class RemoveRecurring(val id: String) : Command {
        override val label = "Удалена регулярная операция"
        override fun apply(doc: Document) = doc.editProfile { it.copy(recurring = it.recurring.filter { r -> r.id != id }) }
    }

    data class UpsertOneOff(val item: OneOff) : Command {
        override val label = "Изменено «${item.name}»"
        override fun apply(doc: Document) = doc.editProfile { it.copy(oneOffs = it.oneOffs.upsert(item) { r -> r.id }) }
    }

    data class RemoveOneOff(val id: String) : Command {
        override val label = "Удалена разовая операция"
        override fun apply(doc: Document) = doc.editProfile { it.copy(oneOffs = it.oneOffs.filter { r -> r.id != id }) }
    }

    /**
     * Новые условия досрочки. [keepUntil] — по какой день действовали прежние: они уходят в историю,
     * чтобы учёт прошлого их не потерял. Повторная правка в тот же день историю не дублирует.
     */
    data class SetStrategy(val strategy: Strategy?, val keepUntil: Date? = null) : Command {
        override val label = if (strategy == null) "Досрочка выключена" else "Изменена досрочка"
        override fun apply(doc: Document) = doc.editProfile { p ->
            val history = if (keepUntil == null || p.strategy == strategy || p.strategyHistory.any { it.until >= keepUntil }) p.strategyHistory
            else p.strategyHistory + StrategyPeriod(keepUntil, p.strategy)
            p.copy(strategy = strategy, strategyHistory = history)
        }
    }

    /** Досрочка месяца [month] вручную; null — вернуть расчётную. */
    data class SetPrepayOverride(val month: YearMonth, val amount: Money?) : Command {
        override val label = if (amount == null) "Досрочка месяца — по расчёту" else "Досрочка месяца изменена"
        override fun apply(doc: Document) = doc.editProfile {
            it.copy(prepayOverrides = if (amount == null) it.prepayOverrides - month else it.prepayOverrides + (month to amount))
        }
    }

    data class SetPriority(val priority: PrepayPriority) : Command {
        override val label = "Изменён приоритет досрочки"
        override fun apply(doc: Document) = doc.editProfile { it.copy(priority = priority) }
    }

    data class RenameBudget(val id: String, val name: String) : Command {
        override val label = "Профиль переименован"
        override fun apply(doc: Document) = doc.copy(budgets = doc.budgets.map { if (it.id == id) it.copy(name = name) else it })
    }

    data class SetPeriodPolicy(val policy: PeriodPolicy) : Command {
        override val label = "Изменены границы периодов"
        override fun apply(doc: Document) = doc.editProfile { it.copy(periodPolicy = policy) }
    }

    /** Восстановить из резервной копии: документ заменяется целиком, «Вернуть» возвращает прежний. */
    data class Restore(val document: Document) : Command {
        override val label = "Восстановлено из копии"
        override fun apply(doc: Document) = document
    }

    /** Закрепить сумму на жизнь начавшегося периода в профиле [budgetId] (не «активном» — он мог смениться). */
    data class LockPeriod(val budgetId: String, val periodStart: Date, val amount: Money) : Command {
        override val label = "Закреплена сумма периода"
        override fun apply(doc: Document) = doc.copy(budgets = doc.budgets.map {
            if (it.id == budgetId && periodStart !in it.locked) it.copy(locked = it.locked + (periodStart to amount)) else it
        })
    }
}

/**
 * Единственный источник данных в памяти. Каждая команда сразу сохраняется целиком через [persist]
 * (атомарная запись — забота платформы). «Вернуть» откатывает последние команды этого запуска.
 */
class Repository(initial: Document, private val persist: (String) -> Unit) {
    var document: Document = initial
        private set
    private val history = ArrayDeque<Pair<Command, Document>>()

    val canUndo: Boolean get() = history.isNotEmpty()
    val lastLabel: String? get() = history.lastOrNull()?.first?.label

    /** Выполнить и сохранить. [undoable] = false — служебное действие (закрепление периода), «Вернуть» его не трогает. */
    fun execute(command: Command, undoable: Boolean = true): Document {
        val before = document
        val after = command.apply(before)
        persist(Codec.encode(after))
        document = after
        if (!undoable) {
            // Служебная правка входит во все сохранённые снимки истории, чтобы «Вернуть» её не стёрло.
            val patched = history.map { (c, d) -> c to command.apply(d) }
            history.clear(); history.addAll(patched)
            return after
        }
        history.addLast(command to before)
        while (history.size > 50) history.removeFirst()
        return after
    }

    /** Отменить последнюю команду. Профиль, сменённый после неё, не затрагивается: откат идёт по всему документу. */
    fun undo(): Command? {
        val (cmd, before) = history.removeLastOrNull() ?: return null
        persist(Codec.encode(before))
        document = before
        return cmd
    }
}
