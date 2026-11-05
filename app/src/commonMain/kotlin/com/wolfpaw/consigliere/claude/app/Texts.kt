package com.wolfpaw.consigliere.claude.app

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
    "«" + (accounts.firstOrNull { it.id == accountId }?.name ?: accountId ?: "?") + "»"

fun PlanEvent.title(): String = when (kind) {
    EventKind.PREPAY -> "Досрочка: $title"
    else -> title
}

fun PlanEvent.subtitle(p: Profile): String = when (kind) {
    EventKind.INCOME -> "Поступление · ${p.quoted(account)}"
    EventKind.BILL -> "Обязательный платёж · ${p.quoted(account)}"
    EventKind.LOAN_PAYMENT -> "Платёж по кредиту · ${p.quoted(account)}"
    EventKind.PREPAY -> "Снежный ком · ${p.quoted(account)}"
    EventKind.SAVING -> "В накопления · ${p.quoted(account)}" + (toAccount?.let { " → ${p.quoted(it)}" } ?: "")
}

fun PlanEvent.signed(): String = if (kind == EventKind.INCOME) amount.signedRub() else (-amount).signedRub()

/** Подпись записи для списков и для кнопки «Вернуть». */
fun Fact.describe(p: Profile): Pair<String, String> = when (this) {
    is Spending -> (category ?: "Трата") to (p.quoted(account) + if (includedIn != null) " · учтено в остатке" else "")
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
