package com.wolfpaw.consigliere.claude.app

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.wolfpaw.consigliere.claude.app.ui.Icons
import com.wolfpaw.consigliere.claude.core.AccountKind
import com.wolfpaw.consigliere.claude.core.EventKind
import com.wolfpaw.consigliere.claude.core.Fact
import com.wolfpaw.consigliere.claude.core.PlanEvent
import com.wolfpaw.consigliere.claude.core.Profile
import com.wolfpaw.consigliere.claude.core.Receipt
import com.wolfpaw.consigliere.claude.core.Snapshot
import com.wolfpaw.consigliere.claude.core.Spending
import com.wolfpaw.consigliere.claude.core.Transfer

/** Название счёта в кавычках: «Карта». Удалённый счёт показывается по ID. */
fun Profile.quoted(accountId: String?): String =
    "«" + (accounts.firstOrNull { it.id == accountId }?.name ?: loans.firstOrNull { it.id == accountId }?.name ?: accountId ?: "?") + "»"

fun Profile.nameOf(accountId: String?): String = accounts.firstOrNull { it.id == accountId }?.name ?: accountId ?: ""

fun PlanEvent.title(): String = when (kind) {
    EventKind.PREPAY -> "Досрочно → $title"
    EventKind.LOAN_PAYMENT -> "Платёж: $title"
    else -> title
}

fun PlanEvent.subtitle(p: Profile): String = when (kind) {
    EventKind.INCOME -> "Поступление на ${p.quoted(account)}"
    EventKind.LOAN_RECEIVED -> "Деньги кредита на ${p.quoted(account)}"
    EventKind.BILL -> "Обязательный платёж · ${p.quoted(account)}"
    EventKind.LOAN_PAYMENT -> "Кредит · ${p.quoted(account)}"
    EventKind.PREPAY -> "Досрочка · ${p.quoted(account)}"
    EventKind.PLANNED -> "Трата по плану · ${p.quoted(account)}"
    EventKind.GOAL -> if (toAccount == null) "Отложить на ${p.quoted(account)}" else "${p.quoted(account)} → ${p.quoted(toAccount)}"
    EventKind.SAVING -> "В накопления · ${p.quoted(account)}" + (toAccount?.let { " → ${p.quoted(it)}" } ?: "")
    EventKind.TRANSFER -> "${p.quoted(account)} → ${p.quoted(toAccount)}"
}

val PlanEvent.isIncoming: Boolean get() = kind == EventKind.INCOME || kind == EventKind.LOAN_RECEIVED

fun PlanEvent.signed(): String = if (isIncoming) amount.signedRub() else (-amount).signedRub()

fun EventKind.color(p: Palette): Color = when (this) {
    EventKind.INCOME, EventKind.LOAN_RECEIVED -> p.live
    EventKind.LOAN_PAYMENT -> p.loan
    EventKind.BILL -> p.bill
    EventKind.PREPAY -> p.prepay
    EventKind.PLANNED -> p.planned
    EventKind.GOAL, EventKind.SAVING -> p.savings
    EventKind.TRANSFER -> p.reserve
}

/** Подпись записи для списков. */
fun Fact.describe(p: Profile): Pair<String, String> = when (this) {
    is Spending -> (note?.takeIf { it.isNotBlank() } ?: category ?: if (planned) "Трата по плану" else "Трата") to
        (listOfNotNull(category.takeIf { note != null }, p.quoted(account)).joinToString(" · ") + if (includedIn != null) " · учтено в остатке" else "")
    is Receipt -> title to "Доход · ${p.quoted(account)}"
    is Transfer -> "Перевод" to "${p.quoted(from)} → ${p.quoted(to)}"
    is Snapshot -> "Ввод остатков" to balances.keys.joinToString { p.quoted(it) }
}

fun Fact.signed(): String = when (this) {
    is Spending -> (-amount).signedRub()
    is Receipt -> amount.signedRub()
    is Transfer -> amount.rub()
    is Snapshot -> ""
}

fun Fact.removedLabel(): String = when (this) {
    is Spending -> "Удалена трата ${amount.rub()}"
    is Receipt -> "Удалён доход ${amount.rub()}"
    is Transfer -> "Удалён перевод ${amount.rub()}"
    is Snapshot -> "Удалён ввод остатков"
}

fun AccountKind.icon(): ImageVector = when (this) {
    AccountKind.CARD -> Icons.Card
    AccountKind.CASH -> Icons.Wallet
    AccountKind.SAVINGS -> Icons.Piggy
    AccountKind.DEPOSIT -> Icons.Bank
    AccountKind.BROKER, AccountKind.IIS -> Icons.Chart
}
