package com.wolfpaw.consigliere.claude.core.store

import com.wolfpaw.consigliere.claude.core.Account
import com.wolfpaw.consigliere.claude.core.AccountKind
import com.wolfpaw.consigliere.claude.core.AfterStrategy
import com.wolfpaw.consigliere.claude.core.AmountChoice
import com.wolfpaw.consigliere.claude.core.AmountRange
import com.wolfpaw.consigliere.claude.core.BalancePoint
import com.wolfpaw.consigliere.claude.core.Date
import com.wolfpaw.consigliere.claude.core.ExtraPrepay
import com.wolfpaw.consigliere.claude.core.Fact
import com.wolfpaw.consigliere.claude.core.FlowKind
import com.wolfpaw.consigliere.claude.core.Goal
import com.wolfpaw.consigliere.claude.core.GoalOp
import com.wolfpaw.consigliere.claude.core.LiveSettings
import com.wolfpaw.consigliere.claude.core.Loan
import com.wolfpaw.consigliere.claude.core.LoanKind
import com.wolfpaw.consigliere.claude.core.LoanTerms
import com.wolfpaw.consigliere.claude.core.Moment
import com.wolfpaw.consigliere.claude.core.Money
import com.wolfpaw.consigliere.claude.core.OneOff
import com.wolfpaw.consigliere.claude.core.PaymentType
import com.wolfpaw.consigliere.claude.core.Period
import com.wolfpaw.consigliere.claude.core.PeriodPolicy
import com.wolfpaw.consigliere.claude.core.PrepayPriority
import com.wolfpaw.consigliere.claude.core.Profile
import com.wolfpaw.consigliere.claude.core.Receipt
import com.wolfpaw.consigliere.claude.core.Recurring
import com.wolfpaw.consigliere.claude.core.ReduceMode
import com.wolfpaw.consigliere.claude.core.SaveMode
import com.wolfpaw.consigliere.claude.core.SavingsPlan
import com.wolfpaw.consigliere.claude.core.Snapshot
import com.wolfpaw.consigliere.claude.core.Spending
import com.wolfpaw.consigliere.claude.core.Strategy
import com.wolfpaw.consigliere.claude.core.StrategyPeriod
import com.wolfpaw.consigliere.claude.core.Transfer
import com.wolfpaw.consigliere.claude.core.YearMonth
import com.wolfpaw.consigliere.claude.core.income.Absence
import com.wolfpaw.consigliere.claude.core.income.AbsenceKind
import com.wolfpaw.consigliere.claude.core.income.Bonus
import com.wolfpaw.consigliere.claude.core.income.BonusPeriod
import com.wolfpaw.consigliere.claude.core.income.OkladStep
import com.wolfpaw.consigliere.claude.core.income.SalaryProfile
import com.wolfpaw.consigliere.claude.core.income.TaxBracket
import com.wolfpaw.consigliere.claude.core.income.TaxSettings
import com.wolfpaw.consigliere.claude.core.income.WorkCalendar
import com.wolfpaw.consigliere.claude.core.income.WorkSchedule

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
data class Document(val budgets: List<Budget>, val activeId: String, val theme: Int = 0) {
    init {
        require(budgets.map { it.id }.toSet().size == budgets.size) { "Повторяются ID профилей" }
        require(budgets.isEmpty() || budgets.any { it.id == activeId }) { "Нет активного профиля $activeId" }
    }

    val active: Budget? get() = budgets.firstOrNull { it.id == activeId }

    companion object {
        const val VERSION = 2L
        val EMPTY = Document(emptyList(), "")
    }
}

/** Запись и чтение документа в JSON. Формат версионирован; поля только добавляются. */
object Codec {
    fun encode(doc: Document): String = Json.write(
        obj("format" to "consigliere-c", "version" to Document.VERSION, "active" to doc.activeId, "theme" to doc.theme, "budgets" to doc.budgets.map(::budget)),
        pretty = true,
    )

    fun decode(text: String): Document {
        val root = Json.parse(text) as? JsonObject ?: throw JsonException("Корень — не объект")
        if (root.stringOrNull("format") != "consigliere-c") throw JsonException("Это не файл «Консильери C»")
        val version = root.long("version")
        if (version > Document.VERSION) throw JsonException("Файл новее приложения (версия $version). Обновите приложение.")
        return Document(root.array("budgets").map { budget(it as JsonObject) }, root.string("active"), root.longOrNull("theme")?.toInt() ?: 0)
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
        "accounts" to p.accounts.map { obj("id" to it.id, "name" to it.name, "inBudget" to it.inBudget, "kind" to it.kind.name, "rateBp" to it.rateBp) },
        "recurring" to p.recurring.map {
            obj("id" to it.id, "name" to it.name, "kind" to it.kind.name, "amount" to it.amount.minor, "day" to it.day,
                "account" to it.account, "months" to it.months.sorted().takeIf { m -> m.isNotEmpty() },
                "from" to it.from?.toString(), "until" to it.until?.toString(), "to" to it.toAccount,
                "range" to it.range?.let { r -> obj("min" to r.min.minor, "max" to r.max.minor, "use" to r.use.name) })
        },
        "oneOffs" to p.oneOffs.map {
            obj("id" to it.id, "name" to it.name, "kind" to it.kind.name, "amount" to it.amount.minor, "date" to it.date.toString(), "account" to it.account)
        },
        "loans" to p.loans.map(::loan),
        "strategy" to p.strategy?.let(::strategy),
        "strategyHistory" to p.strategyHistory.map { obj("until" to it.until.toString(), "strategy" to it.strategy?.let(::strategy)) },
        "periodStarts" to p.periodPolicy.startDays,
        "priority" to p.priority.name,
        "prepayOverrides" to JsonObject(p.prepayOverrides.entries.sortedBy { it.key }.associate { (m, v) -> m.toString() to JsonNumber(v.minor) }),
        "salaries" to p.salaries.map(::salary),
        "absences" to p.absences.map {
            obj("id" to it.id, "kind" to it.kind.name, "from" to it.from.toString(), "to" to it.to.toString(),
                "factNet" to it.factNet?.minor, "factDate" to it.factDate?.toString(), "profile" to it.profileId.ifEmpty { null })
        },
        "tax" to p.tax.let { t ->
            obj("enabled" to t.enabled, "name" to t.name, "main" to t.main.map(::bracket), "allowance" to t.allowance.map(::bracket),
                "withholdAdvance" to t.withholdAdvance, "ytdMonth" to t.ytdMonth?.toString(), "ytdBase" to t.ytdBase.minor)
        },
        "holidays" to p.calendar.holidays.sorted().map { it.toString() },
        "workSaturdays" to p.calendar.workSaturdays.sorted().map { it.toString() },
        "extraPrepays" to p.extraPrepays.map {
            obj("id" to it.id, "loan" to it.loanId, "date" to it.date.toString(), "amount" to it.amount.minor, "reduce" to it.reduce.name, "account" to it.account)
        },
        "goals" to p.goals.map { g ->
            obj("id" to g.id, "name" to g.name, "target" to g.target.minor, "monthly" to g.monthly.minor, "deadline" to g.deadline?.toString(),
                "account" to g.account, "day" to g.day, "from" to g.from?.toString(), "closed" to g.closed,
                "ops" to g.ops.map { obj("date" to it.date.toString(), "amount" to it.amount.minor, "note" to it.note.ifEmpty { null }) })
        },
        "savings" to p.savings.let { s ->
            obj("mode" to s.mode.name, "fixed" to s.fixed.minor, "pctBp" to s.pctBp, "day" to s.day, "account" to s.account,
                "from" to s.from?.toString(), "cushionMonths" to s.cushionMonths, "expense" to s.expense?.minor,
                "inflationBp" to s.inflationBp, "strategyId" to s.strategyId)
        },
        "live" to obj("growthBp" to p.live.growthBp, "fixedMonthly" to p.live.fixedMonthly?.minor),
        "liveOverrides" to p.liveOverrides.entries.sortedBy { it.key }.map { obj("period" to it.key.toString(), "amount" to it.value.minor) },
        "categories" to p.categories,
        "categoryLimits" to JsonObject(p.categoryLimits.mapValues { JsonNumber(it.value.minor) }),
    )

    private fun loan(l: Loan) = obj(
        "id" to l.id, "name" to l.name, "balance" to l.balance.minor, "rateBp" to l.annualRateBp, "payment" to l.payment.minor,
        "day" to l.paymentDay, "account" to l.account, "order" to l.strategyOrder, "reduce" to l.reduce.name,
        "kind" to l.kind.name, "payType" to l.payType.name, "dailyInterest" to l.dailyInterest,
        "terms" to l.terms.map {
            obj("from" to it.from.toString(), "rateBp" to it.rateBp, "payment" to it.payment?.minor, "day" to it.day, "account" to it.account)
        },
        "corrections" to l.corrections.map { obj("date" to it.date.toString(), "balance" to it.balance.minor) },
        "skips" to l.skips.sorted().map { it.toString() },
        "issue" to l.issue?.toString(), "receiveTo" to l.receiveTo, "prepayDay" to l.prepayDay, "minPrepay" to l.minPrepay.minor,
        "closedAt" to l.closedAt?.toString(), "basePayment" to l.basePayment?.minor,
    )

    private fun salary(p: SalaryProfile) = obj(
        "id" to p.id, "name" to p.name, "account" to p.account,
        "oklad" to p.oklad.map { obj("from" to it.from.toString(), "amount" to it.amount.minor) },
        "rkBp" to p.rkBp, "snBp" to p.snBp, "advanceDay" to p.advanceDay, "salaryDay" to p.salaryDay,
        "decemberEarly" to p.decemberEarly, "decemberDay" to p.decemberDay, "schedule" to p.schedule.name,
        "hourly" to p.hourly, "hourlyRate" to p.hourlyRate.minor, "shiftOn" to p.shiftOn, "shiftOff" to p.shiftOff,
        "shiftMinutes" to p.shiftMinutes, "nightMinutes" to p.nightMinutes, "nightBp" to p.nightBp, "cycleStart" to p.cycleStart?.toString(),
        "rotationDaily" to p.rotationDaily.minor,
        "bonuses" to p.bonuses.map {
            obj("id" to it.id, "name" to it.name, "period" to it.period.name, "amount" to it.amount.minor, "pctBp" to it.pctBp,
                "month" to it.month, "once" to it.once?.toString(), "withAllowances" to it.withAllowances)
        },
        "vacationDays" to p.vacationDays, "avgDaily" to p.avgDaily?.minor, "avgMonths" to p.avgMonths,
        "sickMonths" to p.sickMonths, "sickPct" to p.sickPct, "sickMaxDaily" to p.sickMaxDaily.minor,
        "indexBp" to p.indexBp, "indexMonth" to p.indexMonth, "indexFrom" to p.indexFrom?.toString(),
    )

    private fun bracket(b: TaxBracket) = obj("upTo" to b.upTo?.minor, "rateBp" to b.rateBp)

    private fun fact(f: Fact): JsonObject = when (f) {
        is Spending -> obj("type" to "spending", "id" to f.id, "at" to moment(f.at), "amount" to f.amount.minor, "account" to f.account,
            "category" to f.category, "includedIn" to f.includedIn, "planned" to f.planned.takeIf { it }, "note" to f.note)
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

    private fun ym(s: String): YearMonth { val (y, m) = s.split('-').map(String::toInt); return YearMonth(y, m) }

    private fun profile(o: JsonObject) = Profile(
        accounts = o.array("accounts").map {
            val a = it as JsonObject
            val inBudget = a.bool("inBudget", true)
            Account(a.string("id"), a.string("name"), inBudget,
                a.stringOrNull("kind")?.let(AccountKind::valueOf) ?: if (inBudget) AccountKind.CARD else AccountKind.SAVINGS, a.longOrNull("rateBp")?.toInt() ?: 0)
        },
        recurring = o.array("recurring").map {
            val r = it as JsonObject
            Recurring(r.string("id"), r.string("name"), FlowKind.valueOf(r.string("kind")), Money(r.long("amount")), r.int("day"), r.string("account"),
                months = r.array("months").map { m -> (m as JsonNumber).value.toInt() }.toSet(),
                from = r.stringOrNull("from")?.let(Date::parse), until = r.stringOrNull("until")?.let(Date::parse),
                toAccount = r.stringOrNull("to"),
                range = r.objOrNull("range")?.let { g -> AmountRange(Money(g.long("min")), Money(g.long("max")), AmountChoice.valueOf(g.string("use"))) })
        },
        oneOffs = o.array("oneOffs").map {
            val r = it as JsonObject
            OneOff(r.string("id"), r.string("name"), FlowKind.valueOf(r.string("kind")), Money(r.long("amount")), Date.parse(r.string("date")), r.string("account"))
        },
        loans = o.array("loans").map { loan(it as JsonObject) },
        strategy = o.objOrNull("strategy")?.let(::strategy),
        strategyHistory = o.array("strategyHistory").map {
            val h = it as JsonObject
            StrategyPeriod(Date.parse(h.string("until")), h.objOrNull("strategy")?.let(::strategy))
        },
        periodPolicy = PeriodPolicy(o.array("periodStarts").map { (it as JsonNumber).value.toInt() }.ifEmpty { listOf(10, 25) }),
        priority = PrepayPriority.valueOf(o.stringOrNull("priority") ?: "KEEP_PREPAY"),
        prepayOverrides = o.objOrNull("prepayOverrides")?.fields.orEmpty().map { (k, v) -> ym(k) to Money((v as JsonNumber).value) }.toMap(),
        salaries = o.array("salaries").map { salary(it as JsonObject) },
        absences = o.array("absences").map {
            val a = it as JsonObject
            Absence(a.string("id"), AbsenceKind.valueOf(a.string("kind")), Date.parse(a.string("from")), Date.parse(a.string("to")),
                a.longOrNull("factNet")?.let(::Money), a.stringOrNull("factDate")?.let(Date::parse), a.stringOrNull("profile") ?: "")
        },
        tax = o.objOrNull("tax")?.let { t ->
            TaxSettings(t.bool("enabled", true), t.stringOrNull("name") ?: "НДФЛ",
                t.array("main").map { b -> bracket(b as JsonObject) }.ifEmpty { TaxSettings.RF_MAIN },
                t.array("allowance").map { b -> bracket(b as JsonObject) },
                t.bool("withholdAdvance", true), t.stringOrNull("ytdMonth")?.let(::ym), Money(t.longOrNull("ytdBase") ?: 0L))
        } ?: TaxSettings(),
        calendar = if (o["holidays"] == null) WorkCalendar.RUSSIA
        else WorkCalendar(o.array("holidays").map { Date.parse((it as JsonString).value) }, o.array("workSaturdays").map { Date.parse((it as JsonString).value) }),
        extraPrepays = o.array("extraPrepays").map {
            val x = it as JsonObject
            ExtraPrepay(x.string("id"), x.string("loan"), Date.parse(x.string("date")), Money(x.long("amount")), ReduceMode.valueOf(x.string("reduce")), x.string("account"))
        },
        goals = o.array("goals").map {
            val g = it as JsonObject
            Goal(g.string("id"), g.string("name"), Money(g.longOrNull("target") ?: 0L), Money(g.longOrNull("monthly") ?: 0L),
                g.stringOrNull("deadline")?.let(::ym), g.string("account"), g.longOrNull("day")?.toInt() ?: 0, g.stringOrNull("from")?.let(::ym),
                g.array("ops").map { op -> val x = op as JsonObject; GoalOp(Date.parse(x.string("date")), Money(x.long("amount")), x.stringOrNull("note") ?: "") },
                g.bool("closed", false))
        },
        savings = o.objOrNull("savings")?.let { s ->
            SavingsPlan(SaveMode.valueOf(s.stringOrNull("mode") ?: "AFTER_DEBTS"), Money(s.longOrNull("fixed") ?: 0L), s.longOrNull("pctBp")?.toInt() ?: 0,
                s.longOrNull("day")?.toInt() ?: 26, s.stringOrNull("account"), s.stringOrNull("from")?.let(::ym), s.longOrNull("cushionMonths")?.toInt() ?: 6,
                s.longOrNull("expense")?.let(::Money), s.longOrNull("inflationBp")?.toInt() ?: 600, s.stringOrNull("strategyId"))
        } ?: SavingsPlan(),
        live = o.objOrNull("live")?.let { l -> LiveSettings(l.longOrNull("growthBp")?.toInt() ?: 0, l.longOrNull("fixedMonthly")?.let(::Money)) } ?: LiveSettings(),
        liveOverrides = o.array("liveOverrides").associate { val l = it as JsonObject; Date.parse(l.string("period")) to Money(l.long("amount")) },
        categories = o.array("categories").map { (it as JsonString).value }.ifEmpty { Profile.DEFAULT_CATEGORIES },
        categoryLimits = o.objOrNull("categoryLimits")?.fields.orEmpty().mapValues { Money((it.value as JsonNumber).value) },
    )

    private fun loan(l: JsonObject) = Loan(
        l.string("id"), l.string("name"), Money(l.long("balance")), l.int("rateBp"), Money(l.long("payment")), l.int("day"), l.string("account"),
        strategyOrder = l.longOrNull("order")?.toInt(), reduce = ReduceMode.valueOf(l.stringOrNull("reduce") ?: "TERM"),
        kind = l.stringOrNull("kind")?.let(LoanKind::valueOf) ?: LoanKind.CREDIT,
        payType = l.stringOrNull("payType")?.let(PaymentType::valueOf) ?: PaymentType.ANNUITY,
        // Файлы первой версии считали проценты помесячно.
        dailyInterest = l.bool("dailyInterest", false),
        terms = l.array("terms").map {
            val t = it as JsonObject
            LoanTerms(Date.parse(t.string("from")), t.longOrNull("rateBp")?.toInt(), t.longOrNull("payment")?.let(::Money), t.longOrNull("day")?.toInt(), t.stringOrNull("account"))
        },
        corrections = l.array("corrections").map { val c = it as JsonObject; BalancePoint(Date.parse(c.string("date")), Money(c.long("balance"))) },
        skips = l.array("skips").map { ym((it as JsonString).value) }.toSet(),
        issue = l.stringOrNull("issue")?.let(Date::parse) ?: l.stringOrNull("from")?.let(Date::parse),
        receiveTo = l.stringOrNull("receiveTo"),
        prepayDay = l.longOrNull("prepayDay")?.toInt() ?: 0,
        minPrepay = Money(l.longOrNull("minPrepay") ?: 0L),
        closedAt = l.stringOrNull("closedAt")?.let(Date::parse) ?: l.stringOrNull("until")?.let(Date::parse),
        basePayment = l.longOrNull("basePayment")?.let(::Money),
    )

    private fun salary(o: JsonObject) = SalaryProfile(
        id = o.string("id"), name = o.string("name"), account = o.string("account"),
        oklad = o.array("oklad").map { val x = it as JsonObject; OkladStep(ym(x.string("from")), Money(x.long("amount"))) },
        rkBp = o.int("rkBp"), snBp = o.int("snBp"), advanceDay = o.int("advanceDay"), salaryDay = o.int("salaryDay"),
        decemberEarly = o.bool("decemberEarly", true), decemberDay = o.int("decemberDay"), schedule = WorkSchedule.valueOf(o.string("schedule")),
        hourly = o.bool("hourly", false), hourlyRate = Money(o.long("hourlyRate")), shiftOn = o.int("shiftOn"), shiftOff = o.int("shiftOff"),
        shiftMinutes = o.int("shiftMinutes"), nightMinutes = o.int("nightMinutes"), nightBp = o.int("nightBp"),
        cycleStart = o.stringOrNull("cycleStart")?.let(Date::parse), rotationDaily = Money(o.long("rotationDaily")),
        bonuses = o.array("bonuses").map {
            val b = it as JsonObject
            Bonus(b.string("id"), b.string("name"), BonusPeriod.valueOf(b.string("period")), Money(b.long("amount")), b.int("pctBp"), b.int("month"),
                b.stringOrNull("once")?.let(::ym), b.bool("withAllowances", true))
        },
        vacationDays = o.int("vacationDays"), avgDaily = o.longOrNull("avgDaily")?.let(::Money), avgMonths = o.int("avgMonths"),
        sickMonths = o.int("sickMonths"), sickPct = o.int("sickPct"), sickMaxDaily = Money(o.long("sickMaxDaily")),
        indexBp = o.int("indexBp"), indexMonth = o.int("indexMonth"), indexFrom = o.stringOrNull("indexFrom")?.let(::ym),
    )

    private fun bracket(o: JsonObject) = TaxBracket(o.longOrNull("upTo")?.let(::Money), o.int("rateBp"))

    private fun strategy(s: Strategy) =
        obj("monthly" to s.monthly.minor, "day" to s.prepayDay, "account" to s.account, "afterDone" to s.afterDone.name,
            "savingsAccount" to s.savingsAccount, "startMonth" to s.startMonth?.toString())

    private fun strategy(o: JsonObject) = Strategy(Money(o.long("monthly")), o.int("day"), o.string("account"),
        AfterStrategy.valueOf(o.stringOrNull("afterDone") ?: "SAVE"), o.stringOrNull("savingsAccount"), o.stringOrNull("startMonth")?.let(::ym))

    private fun fact(o: JsonObject): Fact {
        val id = o.string("id")
        val at = moment(o.string("at"))
        return when (val t = o.string("type")) {
            "spending" -> Spending(id, at, Money(o.long("amount")), o.string("account"), o.stringOrNull("category"), o.stringOrNull("includedIn"),
                o.bool("planned", false), o.stringOrNull("note"))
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
