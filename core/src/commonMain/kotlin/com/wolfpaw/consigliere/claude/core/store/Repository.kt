package com.wolfpaw.consigliere.claude.core.store

import com.wolfpaw.consigliere.claude.core.Account
import com.wolfpaw.consigliere.claude.core.Date
import com.wolfpaw.consigliere.claude.core.Fact
import com.wolfpaw.consigliere.claude.core.Loan
import com.wolfpaw.consigliere.claude.core.Money
import com.wolfpaw.consigliere.claude.core.OneOff
import com.wolfpaw.consigliere.claude.core.PrepayPriority
import com.wolfpaw.consigliere.claude.core.Profile
import com.wolfpaw.consigliere.claude.core.Recurring
import com.wolfpaw.consigliere.claude.core.Strategy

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
        override fun apply(doc: Document) = Document(doc.budgets.upsert(budget) { it.id }, budget.id)
    }

    data class SelectBudget(val id: String) : Command {
        override val label = "Сменён профиль"
        override fun apply(doc: Document) = doc.copy(activeId = id)
    }

    data class DeleteBudget(val id: String) : Command {
        override val label = "Удалён профиль"
        override fun apply(doc: Document): Document {
            val rest = doc.budgets.filter { it.id != id }
            return Document(rest, if (doc.activeId == id) rest.firstOrNull()?.id ?: "" else doc.activeId)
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

    data class UpsertAccount(val account: Account) : Command {
        override val label = "Изменён счёт «${account.name}»"
        override fun apply(doc: Document) = doc.editProfile { it.copy(accounts = it.accounts.upsert(account) { a -> a.id }) }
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

    data class SetStrategy(val strategy: Strategy?) : Command {
        override val label = "Изменена досрочка"
        override fun apply(doc: Document) = doc.editProfile { it.copy(strategy = strategy) }
    }

    data class SetPriority(val priority: PrepayPriority) : Command {
        override val label = "Изменён приоритет досрочки"
        override fun apply(doc: Document) = doc.editProfile { it.copy(priority = priority) }
    }

    /** Закрепить сумму на жизнь начавшегося периода. */
    data class LockPeriod(val periodStart: Date, val amount: Money) : Command {
        override val label = "Закреплена сумма периода"
        override fun apply(doc: Document) = doc.editActive { it.copy(locked = it.locked + (periodStart to amount)) }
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

    fun execute(command: Command): Document {
        val before = document
        val after = command.apply(before)
        persist(Codec.encode(after))
        document = after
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
