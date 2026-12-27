package com.wolfpaw.consigliere.core.finance

import com.wolfpaw.consigliere.core.*
import com.wolfpaw.consigliere.core.model.*

/** R–W. Пропущенный счёт не превращается в нулевой остаток. */
data class JournalAccount(val id: AccountId, val name: String, val own: Kop?, val debt: Kop?)
data class JournalCheck(val day: Date, val accounts: List<JournalAccount>) {
    val complete = accounts.isNotEmpty() && accounts.all { it.own != null && it.debt != null }
    val net = if (complete) journalNet(accounts.map { it.own }, Kop(accounts.sumOf { it.debt?.v ?: 0L })) else null
}

/** AB–AD. Кредиты не смешиваются с долгом по картам. */
data class JournalLoan(val id: LoanId, val name: String, val payment: Kop, val interest: Kop,
                       val early: Kop, val closing: Kop, val closed: Boolean)

/** K, R–AD. Неполная сверка не создаёт «факт за месяц». */
data class JournalDetails(
    val strategy: Kop? = null,
    val check: JournalCheck? = null,
    val cardDebt: Kop = Kop(0),
    val loans: List<JournalLoan> = emptyList(),
    val spent: Kop = Kop(0),
    val planned: Kop = Kop(0),
    val actual: Kop? = null,
    val variance: Kop? = null,
) {
    val loanDebt = Kop(loans.sumOf { it.closing.v })
    val interest = Kop(loans.sumOf { it.interest.v })
    val paidEarly = loans.filter { it.early.v > 0L }
    val closed = loans.filter { it.closed }
}

internal class JournalDetailsIndex(profile: Profile, projection: FinanceProfileProjection, asOf: Date, road: FinanceGoalRoad) {
    private val targets = road.months.associateBy { it.ym }
    private val names = profile.loans.associate { it.id to it.name }
    private val loans = projection.loanSchedule.groupBy { it.ym }
    private val cards = projection.cardSchedule.groupBy { it.ym }
    private val accounts = profile.accounts.filter { !it.savings && it.currency == "RUB" }
    private val ids = accounts.mapTo(mutableSetOf()) { it.id }
    private val checks = profile.observations.filter { it.date <= asOf && it.account in ids }
        .sortedWith(observationOrder).groupBy { it.date.ym }

    fun details(row: FinanceMonthRow, spent: Kop, planned: Kop): JournalDetails {
        val ym = row.ym
        val check = checks[ym]?.let { observations ->
            val day = observations.last().date
            val byAccount = observations.filter { it.date == day }.associateBy { it.account }
            JournalCheck(day, accounts.map {
                val entry = byAccount[it.id]
                JournalAccount(it.id, it.name, entry?.balance, entry?.debt)
            })
        }
        val actual = if (check?.net != null && check.day == ym.last) spent + row.flows.reserved else null
        return JournalDetails(
            strategy = targets[ym]?.budget,
            check = check,
            cardDebt = Kop(cards[ym].orEmpty().sumOf { it.closing.v }),
            loans = loans[ym].orEmpty().map {
                JournalLoan(it.loanId, names[it.loanId] ?: "Кредит", it.payment, it.interest,
                    it.prepaid, it.debtAtMonthEnd, it.closed && it.opening.v > 0L && it.date.ym <= ym)
            },
            spent = spent, planned = planned, actual = actual,
            variance = actual?.let { row.cap + row.flows.reserved - it },
        )
    }
}
