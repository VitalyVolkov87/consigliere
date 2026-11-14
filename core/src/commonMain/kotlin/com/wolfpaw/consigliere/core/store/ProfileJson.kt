package com.wolfpaw.consigliere.core.store

import com.wolfpaw.consigliere.core.*

/** Профиль ↔ JSON. Версия формата — в поле "v"; новые поля читаются со значениями по умолчанию. */
object ProfileJson {
    const val VERSION = 1L

    fun write(p: Profile): String = Json.write(encode(p), pretty = true)
    fun read(text: String): Profile = CatLibrary.migrate(decode(Json.parse(text) as? JsonObject ?: throw JsonException("ожидался объект")))

    private fun d(x: Date) = x.toString()
    private fun ym(x: YearMonth) = x.toString()
    private fun pd(s: String) = Date.parse(s)
    private fun pym(s: String) = s.split('-').let { YearMonth(it[0].toInt(), it[1].toInt()) }

    fun encode(p: Profile): JsonObject = obj(
        "v" to VERSION,
        "demo" to p.demo,
        "startMonth" to ym(p.startMonth),
        "reserveStart" to p.reserveStart,
        "jobs" to p.jobs.map { j ->
            obj("id" to j.id, "name" to j.name, "earnings12" to j.earnings12,
                "terms" to j.terms.map { t ->
                    obj("from" to d(t.from), "salary" to t.salary, "districtBp" to t.districtBp, "northBp" to t.northBp,
                        "advanceDay" to t.advanceDay, "salaryDay" to t.salaryDay, "shiftPayday" to t.shiftPayday,
                        "advancePctBp" to t.advancePctBp, "advanceFixed" to t.advanceFixed, "raiseForAll" to t.raiseForAll.takeIf { it },
                        "enteredOn" to t.enteredOn?.let { d(it) },
                        "hourlyRate" to t.hourlyRate.takeIf { it != 0L }, "watchDaily" to t.watchDaily.takeIf { it != 0L },
                        "bonuses" to t.bonuses.map { b -> obj("name" to b.name, "bp" to b.bp, "guaranteed" to b.guaranteed, "withCoefficients" to b.withCoefficients,
                            "months" to b.months, "onWorked" to b.onWorked,
                            "fixed" to b.fixed.takeIf { it != 0L }, "payDate" to b.payDate?.let { d(it) }) })
                },
                "vacations" to j.vacations.map { v -> obj("start" to d(v.start), "end" to d(v.end)) },
                "mode" to j.mode,
                "hourly" to j.hourly.takeIf { it },
                "cycle" to j.cycle.takeIf { it != Cycle() }?.let { c ->
                    obj("on" to c.on, "off" to c.off, "shiftMinutes" to c.shiftMinutes, "nightMinutes" to c.nightMinutes, "nightBp" to c.nightBp, "start" to c.start?.let { d(it) }) },
                "startedAt" to j.startedAt?.let { d(it) },
                "endedOn" to j.endedOn?.let { d(it) },
                "endedEnteredOn" to j.endedEnteredOn?.let { d(it) },
                "sick" to j.sick.map { obj("start" to d(it.start), "end" to d(it.end)) }.takeIf { it.isNotEmpty() },
                "unpaid" to j.unpaid.map { obj("start" to d(it.start), "end" to d(it.end)) }.takeIf { it.isNotEmpty() },
                "overtime" to j.overtime.map { obj("date" to d(it.date), "minutes" to it.minutes) }.takeIf { it.isNotEmpty() },
                "seniorityMonths" to j.seniorityMonths,
                "earningsByYear" to j.earningsByYear.entries.sortedBy { it.key }.map { obj("year" to it.key, "amount" to it.value) }.takeIf { it.isNotEmpty() },
                "yearBaseMain" to j.yearBaseMain.takeIf { it != 0L },
                "yearBaseDistrict" to j.yearBaseDistrict.takeIf { it != 0L },
                "beforeAt" to j.beforeAt?.let { ym(it) },
                "earningsAt" to j.earningsAt?.let { ym(it) },
                "earningsBefore" to j.earningsBefore.takeIf { it != 0L },
                "vacationDaysYear" to j.vacationDaysYear.takeIf { it != 28 },
                "vacationUsedBefore" to j.vacationUsedBefore.takeIf { it != 0 },
                "severanceSum" to j.severanceSum.takeIf { it != 0L },
                "severanceDays" to j.severanceDays.takeIf { it != 0 },
                "farNorth" to j.farNorth,
                "withholds" to j.withholds.map { w -> obj("kind" to w.kind, "name" to w.name, "bp" to w.bp, "fixed" to w.fixed, "afterTax" to w.afterTax,
                    "id" to w.id.takeIf { it.isNotEmpty() }, "from" to w.from?.let { d(it) }, "until" to w.until?.let { d(it) },
                    "payee" to w.payee.takeIf { it.isNotEmpty() }, "law" to w.law.takeIf { it }, "severe" to w.severe.takeIf { it }, "self" to w.self.takeIf { it }, "payDay" to w.payDay.takeIf { it > 0 }, "onSfr" to w.onSfr.takeIf { it },
                    "enteredOn" to w.enteredOn?.let { d(it) }, "cuts" to w.cuts.map { c -> obj("on" to d(c.on), "was" to c.was?.let { d(it) }) }.takeIf { it.isNotEmpty() },
                    "children" to w.children.map { c -> obj("name" to c.name, "birth" to d(c.birth)) }.takeIf { it.isNotEmpty() }) })
        },
        "side" to p.side.map { obj("id" to it.id, "name" to it.name, "amount" to it.amount, "day" to it.day, "rateBp" to it.rateBp,
            "from" to it.from?.let { ym(it) }, "until" to it.until?.let { ym(it) }, "amountMax" to it.amountMax) },
        "bills" to p.bills.map { obj("id" to it.id, "name" to it.name, "amount" to it.amount, "day" to it.day, "category" to it.category,
            "from" to it.from?.let { ym(it) }, "until" to it.until?.let { ym(it) }, "every" to it.every.takeIf { e -> e > 1 }, "account" to it.account) },
        "loans" to p.loans.map { l ->
            obj("name" to l.name, "balance" to l.balance, "rateBp" to l.rateBp, "payment" to l.payment, "day" to l.day,
                "terms" to l.terms.map { t -> obj("from" to d(t.from), "rateBp" to t.rateBp, "payment" to t.payment) }.takeIf { it.isNotEmpty() },
                "startsOn" to l.startsOn?.let { d(it) }, "closedOn" to l.closedOn?.let { d(it) }, "closedByUser" to l.closedByUser.takeIf { it },
                "account" to l.account, "issuedOn" to l.issuedOn?.let { d(it) }, "amount" to l.amount.takeIf { it != 0L }, "termMonths" to l.termMonths.takeIf { it != 0 },
                "purpose" to l.purpose.takeIf { it.isNotEmpty() }, "purposeCategory" to l.purposeCategory.takeIf { it.isNotEmpty() })
        },
        "strategy" to p.strategy,
        "setup" to p.setup,
        "cushionMonths" to p.cushionMonths,
        "cushionAccount" to p.cushionAccount,
        "goalOrder" to p.goalOrder.takeIf { it.isNotEmpty() },
        "allocMode" to p.allocMode.takeIf { it != AllocMode.GOALS },
        "lifeTarget" to p.lifeTarget.takeIf { it != 0L },
        "goalsBudget" to p.goalsBudget.takeIf { it != 0L },
        "cushionTarget" to p.cushionTarget.takeIf { it != 0L },
        "cushionFrom" to p.cushionFrom?.let { ym(it) },
        "cushionBy" to p.cushionBy?.let { ym(it) },
        "prepayOnce" to p.prepayOnce.map { obj("id" to it.id, "date" to d(it.date), "loan" to it.loan, "amount" to it.amount, "account" to it.account) },
        "overrides" to p.overrides.entries.sortedBy { it.key }.map { obj("key" to it.key, "amount" to it.value) },
        "prepay" to p.prepay,
        "prepayFrom" to p.prepayFrom?.let { ym(it) },
        "prepaySkip" to p.prepaySkip.sorted().map { ym(it) }.takeIf { it.isNotEmpty() },
        "goals" to p.goals.map { obj("id" to it.id, "name" to it.name, "monthly" to it.monthly, "until" to ym(it.until), "day" to it.day, "account" to it.account, "target" to it.target, "have" to it.have, "icon" to it.icon) },
        "accounts" to p.accounts.map { acc(it) },
        "balancesAt" to d(p.balancesAt),
        "ops" to p.ops.map { obj("id" to it.id, "date" to d(it.date), "amount" to it.amount, "account" to it.account, "category" to it.category, "note" to it.note, "inBalance" to it.inBalance,
            "refundOf" to it.refundOf.takeIf { r -> r.isNotEmpty() }, "split" to it.split.map { l -> obj("category" to l.category, "amount" to l.amount) }.takeIf { l -> l.isNotEmpty() },
            "reconOn" to it.reconOn?.let { r -> d(r) }, "pair" to it.pair.takeIf { r -> r.isNotEmpty() }) },
        "overspendThresholdBp" to p.overspendThresholdBp,
        "planFrom" to p.planFrom?.let { d(it) },
        "pastMonths" to p.pastMonths.takeIf { it != 0 },
        "tipsSeen" to p.tipsSeen.sorted(),
        "reconciledAt" to p.reconciledAt?.let { d(it) },
        // Ключ пишется, если счета когда-либо сверялись: по нему отличается старый файл (одна дата на все счета).
        "reconciledOn" to p.reconciledOn.entries.sortedBy { it.key }.map { obj("account" to it.key, "date" to d(it.value)) }.takeIf { it.isNotEmpty() || p.reconciledAt != null },
        "awaiting" to p.awaiting.sorted().takeIf { it.isNotEmpty() },
        "choices" to p.choices.entries.sortedBy { it.key }.map { obj("part" to d(it.key), "mode" to it.value) },
        "backupAt" to p.backupAt?.let { d(it) },
        "closedAccounts" to p.closedAccounts.map { acc(it) },
        "hideSums" to p.hideSums.takeIf { it },
        "remindReconcile" to p.remindReconcile.takeIf { !it },
        "incomeAccount" to p.incomeAccount.entries.sortedBy { it.key }.map { obj("key" to it.key, "account" to it.value) }.takeIf { it.isNotEmpty() },
        "cats" to p.cats.takeIf { it.isNotEmpty() }?.map { obj("name" to it.name, "group" to it.group, "icon" to it.icon, "color" to it.color, "hidden" to it.hidden.takeIf { h -> h }, "base" to it.base) },
        "calendar" to p.calendar.takeIf { it != CalendarSettings() }?.let { c ->
            obj("region" to c.region.takeIf { it.isNotEmpty() }, "regional" to c.regional.sorted().map { d(it) }.takeIf { it.isNotEmpty() },
                "edits" to c.edits.entries.sortedBy { it.key }.map { obj("date" to d(it.key), "work" to it.value) }.takeIf { it.isNotEmpty() })
        },
        // Значения по умолчанию не пишем: старые файлы читаются так же.
        "planChartOpen" to p.planChartOpen.takeIf { !it },
        "planSetOrder" to p.planSetOrder.takeIf { it.isNotEmpty() },
        "planHidden" to p.planHidden.entries.filter { it.value.isNotEmpty() }.sortedBy { it.key }.map { obj("set" to it.key, "cols" to it.value) }.takeIf { it.isNotEmpty() },
        "recurring" to p.recurring.takeIf { it.isNotEmpty() }?.map { r ->
            obj("id" to r.id, "name" to r.name, "kind" to r.kind.name, "amount" to r.amount, "start" to d(r.start),
                "period" to r.period.name.takeIf { r.period != RecPeriod.MONTH }, "days" to r.days.takeIf { it > 0 }, "until" to r.until?.let { d(it) },
                "account" to r.account, "to" to r.to, "category" to r.category.takeIf { it.isNotEmpty() }, "amountMax" to r.amountMax.takeIf { it > 0 })
        },
    )

    private fun acc(a: Account) = obj("name" to a.name, "kind" to a.kind.name, "balance" to a.balance, "limit" to a.limit,
        "card" to a.card?.let { c ->
            // Значения по умолчанию не пишем: файл остаётся коротким, старые читаются так же.
            obj("id" to c.id, "mode" to c.mode.name.takeIf { c.mode != GraceMode.MONTHS }, "grace" to c.grace.takeIf { it != 0 },
                "statementDay" to c.statementDay.takeIf { it != 1 }, "rateBp" to c.rateBp.takeIf { it != 0 },
                "minPctBp" to c.minPctBp.takeIf { it != 0 }, "minFixed" to c.minFixed.takeIf { it != 0L }, "minDay" to c.minDay.takeIf { it != 25 },
                "linesAt" to c.linesAt?.let { d(it) },
                "lines" to c.lines.takeIf { it.isNotEmpty() }?.map { l -> obj("min" to l.min.takeIf { it }, "amount" to l.amount, "until" to d(l.until)) },
                "onMiss" to c.onMiss.name.takeIf { c.onMiss != MissPolicy.ALL_OPEN }, "missFine" to c.missFine.takeIf { it != 0L },
                "missFineBp" to c.missFineBp.takeIf { it != 0 }, "penaltyBp" to c.penaltyBp.takeIf { it != 0 },
                "cash" to c.cash?.let { k -> obj("rateBp" to k.rateBp.takeIf { it != 0 }, "feePctBp" to k.feePctBp.takeIf { it != 0 }, "feeMin" to k.feeMin.takeIf { it != 0L },
                    "grace" to k.grace.takeIf { it }) },
                "changes" to c.changes.takeIf { it.isNotEmpty() }?.map { h -> obj("from" to d(h.from), "rateBp" to h.rateBp, "minPctBp" to h.minPctBp, "minFixed" to h.minFixed, "cashRateBp" to h.cashRateBp) },
                "repayOrder" to c.repayOrder.name.takeIf { c.repayOrder != RepayOrder.PURCHASES_FIRST })
        })
    private fun acc(o: JsonObject) = Account(o.string("name"), Account.Kind.valueOf(o.string("kind")), o.long("balance"), o.longOrNull("limit") ?: 0,
        o.objOrNull("card")?.let { c ->
            CardTerms(c.string("id"), c.stringOrNull("mode")?.let { GraceMode.valueOf(it) } ?: GraceMode.MONTHS, c.longOrNull("grace")?.toInt() ?: 0,
                c.longOrNull("statementDay")?.toInt() ?: 1, c.longOrNull("rateBp")?.toInt() ?: 0, c.longOrNull("minPctBp")?.toInt() ?: 0,
                c.longOrNull("minFixed") ?: 0L, c.longOrNull("minDay")?.toInt() ?: 25, c.stringOrNull("linesAt")?.let { pd(it) },
                c.array("lines").map { it as JsonObject }.map { l -> BankLine(l.bool("min", false), l.long("amount"), pd(l.string("until"))) },
                c.stringOrNull("onMiss")?.let { MissPolicy.valueOf(it) } ?: MissPolicy.ALL_OPEN, c.longOrNull("missFine") ?: 0L, c.longOrNull("missFineBp")?.toInt() ?: 0,
                c.longOrNull("penaltyBp")?.toInt() ?: 0,
                c.objOrNull("cash")?.let { k -> CashTerms(k.longOrNull("rateBp")?.toInt() ?: 0, k.longOrNull("feePctBp")?.toInt() ?: 0, k.longOrNull("feeMin") ?: 0L, k.bool("grace", false)) },
                c.array("changes").map { it as JsonObject }.map { h ->
                    CardChange(pd(h.string("from")), h.long("rateBp").toInt(), h.long("minPctBp").toInt(), h.long("minFixed"), h.longOrNull("cashRateBp")?.toInt())
                },
                c.stringOrNull("repayOrder")?.let { RepayOrder.valueOf(it) } ?: RepayOrder.PURCHASES_FIRST)
        })

    private fun JsonObject.objs(key: String) = array(key).map { it as JsonObject }

    fun decode(o: JsonObject): Profile {
        val start = pym(o.string("startMonth"))
        val accounts = o.objs("accounts").map { acc(it) }
        val reconciledAt = o.stringOrNull("reconciledAt")?.let { pd(it) }
        // Старый файл помнит одну дату сверки: переносим её на все счета, дальше работают только даты по счетам.
        val reconciledOn = if (o["reconciledOn"] != null) o.objs("reconciledOn").associate { it.string("account") to pd(it.string("date")) }
        else if (reconciledAt != null) accounts.associate { it.name to reconciledAt } else emptyMap()
        return Profile(
            demo = o.bool("demo", false),
            startMonth = start,
            reserveStart = o.longOrNull("reserveStart") ?: 0,
            jobs = o.objs("jobs").map { j ->
                Job(j.string("id"), j.string("name"),
                    j.objs("terms").map { t ->
                        JobTerms(pd(t.string("from")), t.long("salary"),
                            t.objs("bonuses").map { b -> Bonus(b.string("name"), b.int("bp"), b.bool("guaranteed", true), b.bool("withCoefficients", true),
                                b.array("months").mapNotNull { (it as? JsonNumber)?.value?.toInt() }, b.bool("onWorked", true),
                                b.longOrNull("fixed") ?: 0, b.stringOrNull("payDate")?.let { pd(it) }) },
                            t.int("districtBp"), t.int("northBp"), t.int("advanceDay"), t.int("salaryDay"), t.bool("shiftPayday", true),
                            t.longOrNull("advancePctBp")?.toInt() ?: 0, t.longOrNull("advanceFixed") ?: 0, t.bool("raiseForAll", false),
                            enteredOn = t.stringOrNull("enteredOn")?.let { pd(it) },
                            hourlyRate = t.longOrNull("hourlyRate") ?: 0, watchDaily = t.longOrNull("watchDaily") ?: 0)
                    },
                    j.objs("vacations").map { Vacation(pd(it.string("start")), pd(it.string("end"))) },
                    j.longOrNull("earnings12") ?: 0, j.stringOrNull("mode") ?: "5",
                    j.objs("withholds").map { w -> Withhold(w.string("kind"), w.string("name"), w.longOrNull("bp")?.toInt() ?: 0, w.longOrNull("fixed") ?: 0, w.bool("afterTax", false),
                        id = w.stringOrNull("id") ?: "", from = w.stringOrNull("from")?.let { pd(it) }, until = w.stringOrNull("until")?.let { pd(it) },
                        payee = w.stringOrNull("payee") ?: "", children = w.objs("children").map { c -> Child(c.string("name"), pd(c.string("birth"))) },
                        law = w.bool("law", false), severe = w.bool("severe", false), self = w.bool("self", false),
                        payDay = w.longOrNull("payDay")?.toInt() ?: 0, onSfr = w.bool("onSfr", false),
                        enteredOn = w.stringOrNull("enteredOn")?.let { pd(it) }, cuts = w.objs("cuts").map { c -> WithholdCut(pd(c.string("on")), c.stringOrNull("was")?.let { pd(it) }) }) },
                    j.stringOrNull("startedAt")?.let { pd(it) },
                    sick = j.objs("sick").map { SickLeave(pd(it.string("start")), pd(it.string("end"))) },
                    unpaid = j.objs("unpaid").map { UnpaidLeave(pd(it.string("start")), pd(it.string("end"))) },
                    overtime = j.objs("overtime").map { Overtime(pd(it.string("date")), it.int("minutes")) },
                    seniorityMonths = j.longOrNull("seniorityMonths")?.toInt(),
                    earningsByYear = j.objs("earningsByYear").associate { it.int("year") to it.long("amount") },
                    yearBaseMain = j.longOrNull("yearBaseMain") ?: 0, yearBaseDistrict = j.longOrNull("yearBaseDistrict") ?: 0,
                    endedOn = j.stringOrNull("endedOn")?.let { pd(it) },
                    endedEnteredOn = j.stringOrNull("endedEnteredOn")?.let { pd(it) },
                    beforeAt = j.stringOrNull("beforeAt")?.let { pym(it) },
                    earningsAt = j.stringOrNull("earningsAt")?.let { pym(it) },
                    earningsBefore = j.longOrNull("earningsBefore") ?: 0,
                    vacationDaysYear = j.longOrNull("vacationDaysYear")?.toInt() ?: 28,
                    vacationUsedBefore = j.longOrNull("vacationUsedBefore")?.toInt() ?: 0,
                    severanceSum = j.longOrNull("severanceSum") ?: 0,
                    severanceDays = j.longOrNull("severanceDays")?.toInt() ?: 0,
                    farNorth = j.boolOrNull("farNorth"),
                    hourly = j.bool("hourly", false),
                    cycle = j.objOrNull("cycle")?.let { c -> Cycle(c.int("on"), c.int("off"), c.int("shiftMinutes"), c.int("nightMinutes"), c.int("nightBp"), c.stringOrNull("start")?.let { pd(it) }) } ?: Cycle())
            },
            side = o.objs("side").map { SideIncome(it.string("id"), it.string("name"), it.long("amount"), it.int("day"), it.int("rateBp"),
                it.stringOrNull("from")?.let { s -> pym(s) }, it.stringOrNull("until")?.let { s -> pym(s) }, it.longOrNull("amountMax") ?: 0) },
            bills = o.objs("bills").map { Bill(it.string("id"), it.string("name"), it.long("amount"), it.int("day"), it.stringOrNull("category") ?: "Дом",
                it.stringOrNull("from")?.let { s -> pym(s) }, it.stringOrNull("until")?.let { s -> pym(s) },
                it.longOrNull("every")?.toInt() ?: 1, it.stringOrNull("account")) },
            loans = o.objs("loans").map { l ->
                Loan(l.string("name"), l.long("balance"), l.int("rateBp"), l.long("payment"), l.longOrNull("day")?.toInt() ?: 25,
                    l.objs("terms").map { t -> LoanTerms(pd(t.string("from")), t.int("rateBp"), t.long("payment")) },
                    l.stringOrNull("startsOn")?.let { pd(it) }, l.stringOrNull("closedOn")?.let { pd(it) }, l.bool("closedByUser", false),
                    l.stringOrNull("account"), l.stringOrNull("issuedOn")?.let { pd(it) }, l.longOrNull("amount") ?: 0, l.longOrNull("termMonths")?.toInt() ?: 0,
                    l.stringOrNull("purpose") ?: "", l.stringOrNull("purposeCategory") ?: "")
            },
            strategy = o.stringOrNull("strategy") ?: "custom",
            setup = o.longOrNull("setup")?.toInt() ?: -1,
            cushionMonths = o.longOrNull("cushionMonths")?.toInt() ?: 0,
            cushionAccount = o.stringOrNull("cushionAccount"),
            goalOrder = o.array("goalOrder").mapNotNull { (it as? JsonString)?.value },
            allocMode = o.stringOrNull("allocMode") ?: AllocMode.GOALS,
            lifeTarget = o.longOrNull("lifeTarget") ?: 0,
            goalsBudget = o.longOrNull("goalsBudget") ?: 0,
            cushionTarget = o.longOrNull("cushionTarget") ?: 0,
            cushionFrom = o.stringOrNull("cushionFrom")?.let { pym(it) },
            cushionBy = o.stringOrNull("cushionBy")?.let { pym(it) },
            prepayOnce = o.objs("prepayOnce").map { OncePrepay(it.string("id"), pd(it.string("date")), it.int("loan"), it.long("amount"), it.stringOrNull("account")) },
            overrides = o.objs("overrides").associate { it.string("key") to it.long("amount") },
            prepay = o.longOrNull("prepay") ?: 0,
            prepayFrom = o.stringOrNull("prepayFrom")?.let { pym(it) },
            prepaySkip = o.array("prepaySkip").mapNotNull { (it as? JsonString)?.value?.let { s -> pym(s) } }.toSet(),
            goals = o.objs("goals").map { Goal(it.string("id"), it.string("name"), it.long("monthly"), pym(it.string("until")), it.int("day"), it.stringOrNull("account"), it.longOrNull("target") ?: 0, it.longOrNull("have") ?: 0, it.stringOrNull("icon") ?: "flag") },
            accounts = accounts,
            balancesAt = o.stringOrNull("balancesAt")?.let { pd(it) } ?: start.first,
            ops = o.objs("ops").map { Op(it.string("id"), pd(it.string("date")), it.long("amount"), it.string("account"), it.stringOrNull("category") ?: "", it.stringOrNull("note") ?: "", it.bool("inBalance", false),
                it.stringOrNull("refundOf") ?: "", it.objs("split").map { l -> SplitLine(l.string("category"), l.long("amount")) }, it.stringOrNull("reconOn")?.let { r -> pd(r) }, it.stringOrNull("pair") ?: "") },
            overspendThresholdBp = o.longOrNull("overspendThresholdBp")?.toInt() ?: 2500,
            planFrom = o.stringOrNull("planFrom")?.let { pd(it) },
            pastMonths = o.longOrNull("pastMonths")?.toInt() ?: 0,
            reconciledAt = reconciledAt,
            reconciledOn = reconciledOn,
            awaiting = o.array("awaiting").mapNotNull { (it as? JsonString)?.value }.toSet(),
            choices = o.objs("choices").associate { pd(it.string("part")) to it.string("mode") },
            tipsSeen = o.array("tipsSeen").mapNotNull { (it as? JsonString)?.value }.toSet(),
            backupAt = o.stringOrNull("backupAt")?.let { pd(it) },
            closedAccounts = o.objs("closedAccounts").map { acc(it) },
            hideSums = o.bool("hideSums", false),
            remindReconcile = o.bool("remindReconcile", true),
            incomeAccount = o.objs("incomeAccount").associate { it.string("key") to it.string("account") },
            cats = o.objs("cats").map { CatDef(it.string("name"), it.string("group"), it.stringOrNull("icon") ?: "more", it.longOrNull("color") ?: 0xFF9AA3B2, it.bool("hidden", false), it.stringOrNull("base")) },
            recurring = o.objs("recurring").map { r ->
                Recurring(r.string("id"), r.string("name"), RecKind.valueOf(r.string("kind")), r.long("amount"), pd(r.string("start")),
                    r.stringOrNull("period")?.let { RecPeriod.valueOf(it) } ?: RecPeriod.MONTH, r.longOrNull("days")?.toInt() ?: 0,
                    r.stringOrNull("until")?.let { pd(it) }, r.stringOrNull("account"), r.stringOrNull("to"), r.stringOrNull("category") ?: "", r.longOrNull("amountMax") ?: 0)
            },
            planChartOpen = o.bool("planChartOpen", true),
            planSetOrder = o.array("planSetOrder").mapNotNull { (it as? JsonString)?.value },
            planHidden = o.objs("planHidden").associate { h -> h.string("set") to h.array("cols").mapNotNull { (it as? JsonString)?.value } },
            calendar = o.objOrNull("calendar")?.let { c ->
                CalendarSettings(c.stringOrNull("region") ?: "", c.array("regional").mapNotNull { (it as? JsonString)?.value?.let { s -> pd(s) } }.toSet(),
                    c.objs("edits").associate { pd(it.string("date")) to it.bool("work", true) })
            } ?: CalendarSettings(),
        )
    }
}
