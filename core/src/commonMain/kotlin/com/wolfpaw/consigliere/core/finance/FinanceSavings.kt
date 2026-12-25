package com.wolfpaw.consigliere.core.finance

import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.model.Account
import com.wolfpaw.consigliere.core.model.Profile

/**
 * Счёт, на который уходит остаток по политике SAVINGS: явный выбор человека сильнее умолчания,
 * иначе первый по номеру счёт с галочкой накоплений в рублях.
 *
 * Кредитная карта не подходит: перевод на неё гасит долг, а не копит. Счёт в чужой валюте тоже
 * не подходит: план считается в рублях, и пересчитывать остаток по курсу, которого может не быть,
 * значит выдумывать число. Раньше это правило жило в старом `core.engine`, а лист досрочки
 * читал его оттуда; теперь оно в чистом пакете.
 */
fun financeSavingsTarget(profile: Profile): Account? {
    // Копить можно только в рублях, не на кредитку и только на счёте с галочкой накоплений.
    // Иначе перевод уходил на обычную карту, свободные деньги уменьшались, а накопления
    // не росли: 180 000 исчезали из капитала (B-451).
    fun usable(a: Account): Boolean = a.savings && a.kind != Account.Kind.CREDIT_CARD && a.currency == "RUB"
    // Явный выбор человека сильнее умолчания.
    profile.savingsAccount?.let { id -> profile.accounts.firstOrNull { it.id == id }?.takeIf(::usable) }
        ?.let { return it }
    // Порядок списка счетов не решает: из нескольких накопительных берётся первый по номеру.
    return profile.accounts.filter(::usable).minByOrNull { it.id.v }
}

/**
 * Свои деньги на счетах с галочкой накоплений на дату расчёта: уже отложенное для дороги целей.
 * Берётся из счетов того же снимка, поэтому второго расчёта денег нет. У заблокированного снимка
 * счетов нет, и это число не выдумывается.
 */
fun financeSavingsSaved(profile: Profile, accounts: List<FinanceSnapshotAccount>): Kop {
    val ids = profile.accounts.filter { it.savings }.mapTo(HashSet()) { it.id.v }
    return Kop(accounts.sumOf { if (it.id.v in ids) it.own.v else 0L })
}
