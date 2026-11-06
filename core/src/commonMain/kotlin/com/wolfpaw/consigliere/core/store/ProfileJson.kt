package com.wolfpaw.consigliere.core.store

import com.wolfpaw.consigliere.core.*

/** Профиль ↔ JSON. Версия формата — в поле "v"; новые поля читаются со значениями по умолчанию. */
object ProfileJson {
    const val VERSION = 1L

    fun write(p: Profile): String = Json.write(encode(p), pretty = true)
    fun read(text: String): Profile = decode(Json.parse(text) as? JsonObject ?: throw JsonException("ожидался объект"))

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
                        "bonuses" to t.bonuses.map { b -> obj("name" to b.name, "bp" to b.bp, "guaranteed" to b.guaranteed, "withCoefficients" to b.withCoefficients) })
                },
                "vacations" to j.vacations.map { v -> obj("start" to d(v.start), "end" to d(v.end)) })
        },
        "side" to p.side.map { obj("id" to it.id, "name" to it.name, "amount" to it.amount, "day" to it.day, "rateBp" to it.rateBp) },
        "bills" to p.bills.map { obj("id" to it.id, "name" to it.name, "amount" to it.amount, "day" to it.day, "category" to it.category) },
        "loans" to p.loans.map { obj("name" to it.name, "balance" to it.balance, "rateBp" to it.rateBp, "payment" to it.payment) },
        "prepay" to p.prepay,
        "goals" to p.goals.map { obj("id" to it.id, "name" to it.name, "monthly" to it.monthly, "until" to ym(it.until), "day" to it.day, "account" to it.account) },
        "accounts" to p.accounts.map { obj("name" to it.name, "kind" to it.kind.name, "balance" to it.balance, "limit" to it.limit) },
        "balancesAt" to d(p.balancesAt),
        "ops" to p.ops.map { obj("id" to it.id, "date" to d(it.date), "amount" to it.amount, "account" to it.account, "category" to it.category, "note" to it.note, "inBalance" to it.inBalance) },
        "overspendThresholdBp" to p.overspendThresholdBp,
        "planFrom" to p.planFrom?.let { d(it) },
        "tipsSeen" to p.tipsSeen.sorted(),
    )

    private fun JsonObject.objs(key: String) = array(key).map { it as JsonObject }

    fun decode(o: JsonObject): Profile {
        val start = pym(o.string("startMonth"))
        return Profile(
            demo = o.bool("demo", false),
            startMonth = start,
            reserveStart = o.longOrNull("reserveStart") ?: 0,
            jobs = o.objs("jobs").map { j ->
                Job(j.string("id"), j.string("name"),
                    j.objs("terms").map { t ->
                        JobTerms(pd(t.string("from")), t.long("salary"),
                            t.objs("bonuses").map { b -> Bonus(b.string("name"), b.int("bp"), b.bool("guaranteed", true), b.bool("withCoefficients", true)) },
                            t.int("districtBp"), t.int("northBp"), t.int("advanceDay"), t.int("salaryDay"), t.bool("shiftPayday", true))
                    },
                    j.objs("vacations").map { Vacation(pd(it.string("start")), pd(it.string("end"))) },
                    j.longOrNull("earnings12") ?: 0)
            },
            side = o.objs("side").map { SideIncome(it.string("id"), it.string("name"), it.long("amount"), it.int("day"), it.int("rateBp")) },
            bills = o.objs("bills").map { Bill(it.string("id"), it.string("name"), it.long("amount"), it.int("day"), it.stringOrNull("category") ?: "") },
            loans = o.objs("loans").map { Loan(it.string("name"), it.long("balance"), it.int("rateBp"), it.long("payment")) },
            prepay = o.longOrNull("prepay") ?: 0,
            goals = o.objs("goals").map { Goal(it.string("id"), it.string("name"), it.long("monthly"), pym(it.string("until")), it.int("day"), it.stringOrNull("account")) },
            accounts = o.objs("accounts").map { Account(it.string("name"), Account.Kind.valueOf(it.string("kind")), it.long("balance"), it.longOrNull("limit") ?: 0) },
            balancesAt = o.stringOrNull("balancesAt")?.let { pd(it) } ?: start.first,
            ops = o.objs("ops").map { Op(it.string("id"), pd(it.string("date")), it.long("amount"), it.string("account"), it.stringOrNull("category") ?: "", it.stringOrNull("note") ?: "", it.bool("inBalance", false)) },
            overspendThresholdBp = o.longOrNull("overspendThresholdBp")?.toInt() ?: 2500,
            planFrom = o.stringOrNull("planFrom")?.let { pd(it) },
            tipsSeen = o.array("tipsSeen").mapNotNull { (it as? JsonString)?.value }.toSet(),
        )
    }
}
