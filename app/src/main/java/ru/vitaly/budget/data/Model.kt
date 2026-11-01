package ru.vitaly.budget.data

import kotlinx.serialization.Serializable

/** Все суммы — в рублях (Long). Даты — строки ISO "yyyy-MM-dd", месяцы — "yyyy-MM". */

@Serializable
data class Account(
    val id: String,
    val name: String,
    val bank: String = "",
    val kind: AccountKind = AccountKind.CARD,
    val color: Int = 0,
    val ratePct: Double = 0.0,
)

@Serializable
enum class AccountKind { CARD, SAVINGS, DEPOSIT, CASH }

/** Фактические остатки на дату (конец дня). cardDebt — долг по кредитным картам (id долга -> сумма). */
@Serializable
data class Snapshot(
    val date: String,
    val balances: Map<String, Long>,
    val cardDebts: Map<String, Long> = emptyMap(),
)

@Serializable
enum class LoanKind { CREDIT, MORTGAGE, CARD, FRIEND }

@Serializable
enum class ReduceMode { PAYMENT, TERM }

@Serializable
data class Loan(
    val id: String,
    val name: String,
    val kind: LoanKind = LoanKind.CREDIT,
    val balance: Long,
    val ratePct: Double,
    val payment: Long,
    val day: Int,
    val accountId: String = "",
    val strategyId: String? = null,
    val priority: Int = 0,
    val reduce: ReduceMode = ReduceMode.PAYMENT,
    val note: String = "",
)

@Serializable
data class Strategy(
    val id: String,
    val name: String,
    val emoji: String = "❄",
    val monthly: Long,
    val startMonth: String? = null,
    val snowball: Boolean = true,
)

@Serializable
data class Bill(
    val id: String,
    val name: String,
    val emoji: String = "🧾",
    val amount: Long,
    val day: Int,
    val accountId: String = "",
    /** месяцы, в которые платится (1..12). Пусто — каждый месяц. */
    val months: List<Int> = emptyList(),
    val variable: Boolean = false,
)

@Serializable
enum class PlanStatus { PLANNED, DONE, CANCELLED }

@Serializable
data class PlannedItem(
    val id: String,
    val name: String,
    val emoji: String = "🛍",
    val amount: Long,
    val date: String,
    val status: PlanStatus = PlanStatus.PLANNED,
    val fact: Long? = null,
    val accountId: String = "",
    val category: String = "",
    val note: String = "",
    /** если это погашение кредитки — id долга-карты */
    val payoffLoanId: String? = null,
)

@Serializable
data class Purchase(
    val id: String,
    val date: String,
    val name: String,
    val category: String,
    val amount: Long,
    val accountId: String,
)

@Serializable
data class AppState(
    val version: Int = 1,
    val startMonth: String = "2026-11",
    val accounts: List<Account> = emptyList(),
    val snapshots: List<Snapshot> = emptyList(),
    val loans: List<Loan> = emptyList(),
    val strategies: List<Strategy> = emptyList(),
    val bills: List<Bill> = emptyList(),
    /** "billId|yyyy-MM" -> фактически заплачено */
    val billPaid: Map<String, Long> = emptyMap(),
    val plans: List<PlannedItem> = emptyList(),
    val purchases: List<Purchase> = emptyList(),
    val categories: List<String> = emptyList(),
    /** доход по периодам: [месяц][0..2], от startMonth */
    val incomeBase: List<List<Long>> = emptyList(),
    /** "m|q" -> фактический доход периода */
    val incomeOverride: Map<String, Long> = emptyMap(),
    /** "strategyId|m|q" -> досрочка в периоде */
    val prepayOverride: Map<String, Long> = emptyMap(),
    /** "m|q" -> сумма на жизнь в периоде (ручная) */
    val liveOverride: Map<String, Long> = emptyMap(),
    /** для проверки: подменить «сегодня» */
    val fakeToday: String? = null,
)
