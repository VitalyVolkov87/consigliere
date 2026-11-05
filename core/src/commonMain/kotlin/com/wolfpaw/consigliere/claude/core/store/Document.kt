package com.wolfpaw.consigliere.claude.core.store

import com.wolfpaw.consigliere.claude.core.Account
import com.wolfpaw.consigliere.claude.core.AfterStrategy
import com.wolfpaw.consigliere.claude.core.Date
import com.wolfpaw.consigliere.claude.core.Fact
import com.wolfpaw.consigliere.claude.core.FlowKind
import com.wolfpaw.consigliere.claude.core.Loan
import com.wolfpaw.consigliere.claude.core.Moment
import com.wolfpaw.consigliere.claude.core.Money
import com.wolfpaw.consigliere.claude.core.OneOff
import com.wolfpaw.consigliere.claude.core.Period
import com.wolfpaw.consigliere.claude.core.PeriodPolicy
import com.wolfpaw.consigliere.claude.core.PrepayPriority
import com.wolfpaw.consigliere.claude.core.Profile
import com.wolfpaw.consigliere.claude.core.Receipt
import com.wolfpaw.consigliere.claude.core.Recurring
import com.wolfpaw.consigliere.claude.core.ReduceMode
import com.wolfpaw.consigliere.claude.core.Snapshot
import com.wolfpaw.consigliere.claude.core.Spending
import com.wolfpaw.consigliere.claude.core.Strategy
import com.wolfpaw.consigliere.claude.core.StrategyPeriod
import com.wolfpaw.consigliere.claude.core.YearMonth
import com.wolfpaw.consigliere.claude.core.Transfer

/**
 * Бюджет одного профиля: модель (из чего строится план), начальное состояние и факты.
 * [locked] — закреплённые суммы на жизнь периодов, которые уже начались: расчёт их больше не меняет.
 */
data class Budget(
    val id: String,
    val name: String,
    val profile: Profile,
    val opening: Moment,
    val openingBalances: Map<String, Money>,
    val facts: List<Fact> = emptyList(),
    val locked: Map<Date, Money> = emptyMap(),
    /** Сколько уже потрачено на жизнь в периоде начала учёта до [opening]. */
    val openingSpent: Money = Money.zero(),
)

/** Все данные приложения. Один файл, одна версия формата. */
data class Document(val budgets: List<Budget>, val activeId: String) {
    init {
        require(budgets.map { it.id }.toSet().size == budgets.size) { "Повторяются ID профилей" }
        require(budgets.isEmpty() || budgets.any { it.id == activeId }) { "Нет активного профиля $activeId" }
    }

    val active: Budget? get() = budgets.firstOrNull { it.id == activeId }

    companion object {
        const val VERSION = 1L
        val EMPTY = Document(emptyList(), "")
    }
}

/** Запись и чтение документа в JSON. Формат версионирован; поля только добавляются. */
object Codec {
    fun encode(doc: Document): String = Json.write(
        obj("format" to "consigliere-c", "version" to Document.VERSION, "active" to doc.activeId, "budgets" to doc.budgets.map(::budget)),
        pretty = true,
    )

    fun decode(text: String): Document {
        val root = Json.parse(text) as? JsonObject ?: throw JsonException("Корень — не объект")
        if (root.stringOrNull("format") != "consigliere-c") throw JsonException("Это не файл «Консильери C»")
        val version = root.long("version")
        if (version > Document.VERSION) throw JsonException("Файл новее приложения (версия $version). Обновите приложение.")
        return Document(root.array("budgets").map { budget(it as JsonObject) }, root.string("active"))
    }

    // ── кодирование ──
    private fun budget(b: Budget) = obj(
        "id" to b.id, "name" to b.name, "opening" to moment(b.opening),
        "openingBalances" to JsonObject(b.openingBalances.mapValues { JsonNumber(it.value.minor) }),
        "profile" to profile(b.profile),
        "facts" to b.facts.map(::fact),
        "locked" to b.locked.entries.sortedBy { it.key }.map { obj("period" to it.key.toString(), "amount" to it.value.minor) },
        "openingSpent" to b.openingSpent.minor,
    )

    private fun profile(p: Profile) = obj(
        "accounts" to p.accounts.map { obj("id" to it.id, "name" to it.name, "inBudget" to it.inBudget) },
        "recurring" to p.recurring.map {
            obj("id" to it.id, "name" to it.name, "kind" to it.kind.name, "amount" to it.amount.minor, "day" to it.day,
                "account" to it.account, "months" to it.months.sorted().takeIf { m -> m.isNotEmpty() },
                "from" to it.from?.toString(), "until" to it.until?.toString())
        },
        "oneOffs" to p.oneOffs.map {
            obj("id" to it.id, "name" to it.name, "kind" to it.kind.name, "amount" to it.amount.minor, "date" to it.date.toString(), "account" to it.account)
        },
        "loans" to p.loans.map {
            obj("id" to it.id, "name" to it.name, "balance" to it.balance.minor, "rateBp" to it.annualRateBp, "payment" to it.payment.minor,
                "day" to it.paymentDay, "account" to it.account, "order" to it.strategyOrder, "reduce" to it.reduce.name,
                "from" to it.from?.toString(), "until" to it.until?.toString())
        },
        "strategy" to p.strategy?.let(::strategy),
        "strategyHistory" to p.strategyHistory.map { obj("until" to it.until.toString(), "strategy" to it.strategy?.let(::strategy)) },
        "periodStarts" to p.periodPolicy.startDays,
        "priority" to p.priority.name,
        "prepayOverrides" to JsonObject(p.prepayOverrides.entries.sortedBy { it.key }.associate { (m, v) -> m.toString() to JsonNumber(v.minor) }),
    )

    private fun fact(f: Fact): JsonObject = when (f) {
        is Spending -> obj("type" to "spending", "id" to f.id, "at" to moment(f.at), "amount" to f.amount.minor, "account" to f.account,
            "category" to f.category, "includedIn" to f.includedIn)
        is Receipt -> obj("type" to "receipt", "id" to f.id, "at" to moment(f.at), "amount" to f.amount.minor, "account" to f.account, "title" to f.title)
        is Transfer -> obj("type" to "transfer", "id" to f.id, "at" to moment(f.at), "amount" to f.amount.minor, "from" to f.from, "to" to f.to)
        is Snapshot -> obj("type" to "snapshot", "id" to f.id, "at" to moment(f.at),
            "balances" to JsonObject(f.balances.mapValues { JsonNumber(it.value.minor) }),
            "attributeFrom" to f.attributeTo?.start?.toString(), "attributeTo" to f.attributeTo?.end?.toString())
    }

    private fun moment(m: Moment) = "${m.date}T${(m.minute / 60).toString().padStart(2, '0')}:${(m.minute % 60).toString().padStart(2, '0')}"

    // ── разбор ──
    private fun budget(o: JsonObject) = Budget(
        id = o.string("id"), name = o.string("name"), opening = moment(o.string("opening")),
        openingBalances = o.obj("openingBalances").fields.mapValues { Money((it.value as JsonNumber).value) },
        profile = profile(o.obj("profile")),
        facts = o.array("facts").map { fact(it as JsonObject) },
        locked = o.array("locked").associate { val l = it as JsonObject; Date.parse(l.string("period")) to Money(l.long("amount")) },
        openingSpent = Money(o.longOrNull("openingSpent") ?: 0L),
    )

    private fun profile(o: JsonObject) = Profile(
        accounts = o.array("accounts").map { val a = it as JsonObject; Account(a.string("id"), a.string("name"), a.bool("inBudget", true)) },
        recurring = o.array("recurring").map {
            val r = it as JsonObject
            Recurring(r.string("id"), r.string("name"), FlowKind.valueOf(r.string("kind")), Money(r.long("amount")), r.int("day"), r.string("account"),
                months = r.array("months").map { m -> (m as JsonNumber).value.toInt() }.toSet(),
                from = r.stringOrNull("from")?.let(Date::parse), until = r.stringOrNull("until")?.let(Date::parse))
        },
        oneOffs = o.array("oneOffs").map {
            val r = it as JsonObject
            OneOff(r.string("id"), r.string("name"), FlowKind.valueOf(r.string("kind")), Money(r.long("amount")), Date.parse(r.string("date")), r.string("account"))
        },
        loans = o.array("loans").map {
            val l = it as JsonObject
            Loan(l.string("id"), l.string("name"), Money(l.long("balance")), l.int("rateBp"), Money(l.long("payment")), l.int("day"), l.string("account"),
                strategyOrder = l.longOrNull("order")?.toInt(), reduce = ReduceMode.valueOf(l.stringOrNull("reduce") ?: "TERM"),
                from = l.stringOrNull("from")?.let(Date::parse), until = l.stringOrNull("until")?.let(Date::parse))
        },
        strategy = o.objOrNull("strategy")?.let(::strategy),
        strategyHistory = o.array("strategyHistory").map {
            val h = it as JsonObject
            StrategyPeriod(Date.parse(h.string("until")), h.objOrNull("strategy")?.let(::strategy))
        },
        periodPolicy = PeriodPolicy(o.array("periodStarts").map { (it as JsonNumber).value.toInt() }.ifEmpty { listOf(10, 25) }),
        priority = PrepayPriority.valueOf(o.stringOrNull("priority") ?: "KEEP_PREPAY"),
        prepayOverrides = o.objOrNull("prepayOverrides")?.fields.orEmpty().map { (k, v) ->
            val (y, m) = k.split('-').map(String::toInt)
            YearMonth(y, m) to Money((v as JsonNumber).value)
        }.toMap(),
    )

    private fun strategy(s: Strategy) =
        obj("monthly" to s.monthly.minor, "day" to s.prepayDay, "account" to s.account, "afterDone" to s.afterDone.name, "savingsAccount" to s.savingsAccount)

    private fun strategy(o: JsonObject) = Strategy(Money(o.long("monthly")), o.int("day"), o.string("account"),
        AfterStrategy.valueOf(o.stringOrNull("afterDone") ?: "SAVE"), o.stringOrNull("savingsAccount"))

    private fun fact(o: JsonObject): Fact {
        val id = o.string("id")
        val at = moment(o.string("at"))
        return when (val t = o.string("type")) {
            "spending" -> Spending(id, at, Money(o.long("amount")), o.string("account"), o.stringOrNull("category"), o.stringOrNull("includedIn"))
            "receipt" -> Receipt(id, at, Money(o.long("amount")), o.string("account"), o.string("title"))
            "transfer" -> Transfer(id, at, Money(o.long("amount")), o.string("from"), o.string("to"))
            "snapshot" -> Snapshot(id, at, o.obj("balances").fields.mapValues { Money((it.value as JsonNumber).value) },
                o.stringOrNull("attributeFrom")?.let { Period(Date.parse(it), Date.parse(o.string("attributeTo"))) })
            else -> throw JsonException("Неизвестный факт: $t")
        }
    }

    private fun moment(s: String): Moment {
        val (d, t) = s.split('T').let { it[0] to (it.getOrNull(1) ?: "00:00") }
        val (h, m) = t.split(':').map { it.toInt() }
        return Moment(Date.parse(d), h * 60 + m)
    }
}
