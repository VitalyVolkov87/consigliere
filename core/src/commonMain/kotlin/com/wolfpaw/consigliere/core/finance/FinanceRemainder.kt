package com.wolfpaw.consigliere.core.finance

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.model.Account
import com.wolfpaw.consigliere.core.model.AccountId
import com.wolfpaw.consigliere.core.model.Profile
import com.wolfpaw.consigliere.core.model.RemainderPolicy

/**
 * Почему политика остатка месяца не работает. Слова для человека живут в приложении, здесь только
 * причина: экран сам решает, как её назвать, и не выдумывает чисел.
 */
enum class FinanceRemainderReason {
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
 * Счёт, с которого уходит остаток: самый полный свободный счёт в рублях.
 *
 * Деньги в плане общие, поэтому точный счёт для расчёта не важен; он нужен только для остатков
 * на экране «Счета». Самый полный выбран потому, что остаток с него виден как самый правдоподобный.
 */
internal fun savingsSource(accounts: List<Account>, except: AccountId? = null): Account? =
    accounts.filter { it.holdsFreeMoney && it.currency == "RUB" && it.id != except }
        .maxWithOrNull(compareBy<Account> { it.balance.v }.thenBy { it.id.v })

/**
 * Причина, по которой политика остатка месяца не работает; null значит работает или политика NONE.
 *
 * Правила те же, что у старого расчёта (FIN-REMAINDER): PREPAY требует записанной суммы на жизнь
 * и хотя бы одного кредита с долгом, SAVINGS дополнительно требует копилку и свободный рублёвый счёт
 * для перевода. Числа политики этим правилом не считаются: оно только называет причину.
 */
fun financeRemainderReason(profile: Profile): FinanceRemainderReason? = when (profile.remainderPolicy) {
    RemainderPolicy.NONE -> null
    RemainderPolicy.PREPAY -> when {
        profile.levelTerms.isEmpty() -> FinanceRemainderReason.NO_LEVEL
        profile.loans.all { it.balance.v == 0L } -> FinanceRemainderReason.NO_DEBT
        else -> null
    }

    RemainderPolicy.SAVINGS -> {
        val target = financeSavingsTarget(profile)
        when {
            profile.levelTerms.isEmpty() -> FinanceRemainderReason.NO_LEVEL
            target == null -> FinanceRemainderReason.NO_SAVINGS_ACCOUNT
            savingsSource(profile.accounts, target.id) == null -> FinanceRemainderReason.NO_SOURCE_ACCOUNT
            else -> null
        }
    }
}

/**
 * Итог политики остатка месяца (FIN-REMAINDER): свободные деньги месяцев окна до политики,
 * сколько проходов сделал расчёт и сошлись ли суммы. [freeOn] вне окна даёт null: остаток
 * за горизонтом не выдумывается.
 */
data class FinanceRemainderOutcome(
    val policy: RemainderPolicy,
    val reason: FinanceRemainderReason?,
    val free: Map<YearMonth, Kop>,
    /** Сколько проходов сделал расчёт: рабочие сценарии укладываются в три. */
    val passes: Int = 1,
    /** Сошлись ли суммы; false значит упёрлись в предел и взяли последний проход. */
    val converged: Boolean = true,
) {
    fun freeOn(ym: YearMonth): Kop? = free[ym]
}

/**
 * Месяц политики PREPAY: досрочка ещё не прошла, если сегодня не позже её дня.
 * Прошедшие месяцы политика не трогает: их деньги уже прожиты.
 */
internal fun financeRemainderApplies(ym: YearMonth, asOf: Date, prepayDay: Int): Boolean =
    ym.day(prepayDay) >= asOf

/**
 * Месяц политики SAVINGS: перевод в накопления идёт последним днём месяца и ещё не случился,
 * если сегодня не позже этого дня. Прошедшие месяцы политика не трогает, как и PREPAY.
 */
internal fun financeSavingsApplies(ym: YearMonth, asOf: Date): Boolean = ym.last >= asOf

/**
 * Свободный остаток месяца до политики: closing минус opening плюс уже ушедшее по политике
 * (досрочка в графике кредитов и переводы в накопления [moved]). Запас прошлых месяцев
 * в остаток не входит: это только свои деньги месяца.
 */
internal fun financeRemainderFree(
    rows: List<FinanceMonthRow>,
    schedule: List<FinanceLoanScheduleRow>,
    moved: Map<YearMonth, Kop> = emptyMap(),
): Map<YearMonth, Kop> {
    val taken = HashMap<YearMonth, Long>()
    for (row in schedule) {
        if (row.policy.v > 0L) taken[row.ym] = maxOf(taken[row.ym] ?: 0L, row.policy.v)
    }
    val free = LinkedHashMap<YearMonth, Kop>()
    for (row in rows) {
        free[row.ym] = Kop(
            row.closing.v - row.opening.v + (taken[row.ym] ?: 0L) + (moved[row.ym]?.v ?: 0L),
        )
    }
    return free
}

/**
 * Сколько остатка политика SAVINGS переведёт на копилку в следующем проходе: свой остаток
 * месяца, если перевод в этот месяц ещё не случился. Долга у перевода нет, поэтому потолок
 * это сам остаток; нулевой и отрицательный остаток перевода не даёт.
 *
 * Сумма прошлого прохода входит в [free] слагаемым ([financeRemainderFree]), поэтому на
 * совпавшем проходе остаток уже не зависит от того, сколько политика взяла: переводы сходятся
 * за два-три прохода, как и досрочка.
 */
internal fun financeRemainderSavingsNext(
    asOf: Date,
    free: Map<YearMonth, Kop>,
): Map<YearMonth, Kop> {
    val next = LinkedHashMap<YearMonth, Kop>()
    for ((ym, amount) in free) {
        if (amount.v <= 0L) continue
        if (!financeSavingsApplies(ym, asOf)) continue
        next[ym] = amount
    }
    return next
}

/**
 * Сколько остатка политика возьмёт в следующем проходе: свой остаток месяца, но не больше
 * остатка долга. Если в прошлом проходе долг кончился и принял меньше запрошенного, больше
 * запрошенного не берём: иначе сумма не сойдётся.
 */
internal fun financeRemainderNext(
    profile: Profile,
    asOf: Date,
    free: Map<YearMonth, Kop>,
    schedule: List<FinanceLoanScheduleRow>,
    requested: Map<YearMonth, Kop>,
): Map<YearMonth, Kop> {
    val closing = HashMap<YearMonth, Long>()
    val taken = HashMap<YearMonth, Long>()
    for (row in schedule) {
        closing[row.ym] = (closing[row.ym] ?: 0L) + row.closing.v
        if (row.policy.v > 0L) taken[row.ym] = maxOf(taken[row.ym] ?: 0L, row.policy.v)
    }
    val next = LinkedHashMap<YearMonth, Kop>()
    for ((ym, amount) in free) {
        if (amount.v <= 0L) continue
        if (!financeRemainderApplies(ym, asOf, profile.prepayDay)) continue
        val moved = taken[ym] ?: 0L
        val want = requested[ym]?.v ?: 0L
        val room = if (moved < want) moved else maxOf(closing[ym] ?: 0L, moved)
        val take = minOf(amount.v, room)
        if (take > 0L) next[ym] = Kop(take)
    }
    return next
}
