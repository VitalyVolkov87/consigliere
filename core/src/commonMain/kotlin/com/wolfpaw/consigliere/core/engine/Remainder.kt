package com.wolfpaw.consigliere.core.engine

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.model.Account
import com.wolfpaw.consigliere.core.model.AccountId
import com.wolfpaw.consigliere.core.model.Profile
import com.wolfpaw.consigliere.core.model.OpId
import com.wolfpaw.consigliere.core.model.RemainderPolicy

/**
 * Почему политика остатка не работает. Слова для человека живут в приложении, здесь только причина:
 * экран сам решает, как её назвать, и не выдумывает чисел.
 */
enum class RemainderReason {
    /** Сумма на жизнь не задана: уровень считается по ёмкости, и остатка по построению не бывает. */
    NO_LEVEL,

    /** Нет счёта с галочкой накоплений в рублях: остатку некуда переводиться. */
    NO_SAVINGS_ACCOUNT,

    /** Нет свободного счёта в рублях, с которого переводить. */
    NO_SOURCE_ACCOUNT,

    /** Долгов нет: досрочить нечего. */
    NO_DEBT,
}

/**
 * Итог политики остатка месяца (FIN-REMAINDER).
 *
 * [free] это остаток каждого месяца до политики: доходы плюс деньги на начало минус обязательства
 * минус жизнь. Одно число на все экраны, поэтому второго расчёта остатка нет.
 */
data class RemainderOutcome(
    val policy: RemainderPolicy,
    /** Причина, по которой политика не работает; null значит работает. */
    val reason: RemainderReason?,
    val free: Map<YearMonth, Kop>,
    /** Сколько проходов сделал расчёт остатка: рабочие сценарии укладываются в три. */
    val passes: Int = 1,
    /** Сошлись ли суммы; false значит упёрлись в предел и взяли последний проход. */
    val converged: Boolean = true,
) {
    /** Остаток месяца; вне горизонта остатка нет, и это ноль, а не выдуманное число. */
    fun freeOn(ym: YearMonth): Kop = free[ym] ?: Kop(0)
}

/**
 * Месяц политики: деньги двигаются в свой день, а прошлое задним числом не переписывается.
 *
 * Досрочка идёт в свой день из настроек ([prepayDay]), и она ещё не случилась, если сегодня не позже
 * этого дня; перевод в накопления последнего дня ещё не случился, если сегодня не позже последнего дня.
 * Прошедшие месяцы политика не трогает: их деньги уже прожиты и посчитаны фактами.
 */
internal fun RemainderPolicy.appliesOn(ym: YearMonth, asOf: Date, prepayDay: Int): Boolean = when (this) {
    RemainderPolicy.NONE -> false
    RemainderPolicy.PREPAY -> ym.day(prepayDay) >= asOf
    RemainderPolicy.SAVINGS -> ym.last >= asOf
}

/**
 * Счёт, на который уходит остаток по политике SAVINGS: первый в списке с галочкой накоплений.
 *
 * Кредитная карта не подходит: перевод на неё гасит долг, а не копит. Счёт в чужой валюте тоже
 * не подходит: план считается в рублях, и пересчитывать остаток по курсу, которого может не быть,
 * значит выдумывать число.
 */
fun savingsTarget(profile: Profile): Account? {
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
 * Счёт, с которого уходит остаток: самый полный свободный счёт в рублях.
 *
 * Деньги в плане общие, поэтому точный счёт для расчёта не важен; он нужен только для остатков
 * на экране «Счета». Самый полный выбран потому, что остаток с него виден как самый правдоподобный.
 */
internal fun savingsSource(accounts: List<Account>, except: AccountId? = null): Account? =
    accounts.filter { it.holdsFreeMoney && it.currency == "RUB" && it.id != except }
        .maxWithOrNull(compareBy<Account> { it.balance.v }.thenBy { it.id.v })

/**
 * Переводы остатка в накопления по месяцам: последний день месяца, ровно остаток.
 *
 * Свободные деньги уменьшаются на всю сумму, накопления растут на неё же, поэтому капитал
 * не меняется: деньги перекладываются, а не появляются.
 */
internal fun savingsTransfers(
    amounts: Map<YearMonth, Kop>,
    target: Account?,
    source: Account?,
    idPrefix: String = "remainder",
): List<TransferMove> {
    if (target == null || source == null || target.id == source.id) return emptyList()
    return amounts.mapNotNull { (ym, sum) ->
        if (sum.v <= 0L) return@mapNotNull null
        TransferMove(
            id = OpId("$idPrefix:$ym"),
            date = ym.last,
            from = source.id,
            to = target.id,
            creditedMinor = sum,
            debited = sum,
            credited = sum,
            free = Kop(-sum.v),
            difference = Kop(0),
        )
    }
}
