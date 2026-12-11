package com.wolfpaw.consigliere.core.engine

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.NO_RATE_DATE
import com.wolfpaw.consigliere.core.rateFor
import com.wolfpaw.consigliere.core.model.Account
import com.wolfpaw.consigliere.core.model.AccountId
import com.wolfpaw.consigliere.core.model.Rate

/**
 * Свободные деньги, оценки по счетам и разнесение нераспределённого остатка.
 *
 * Главное правило (FIN-MONEY-AGGREGATE): правда это одна сумма свободных денег. Суммы на счетах это прогноз:
 * приложение не знает, с какого счёта человек платит и куда приходит доход. Поэтому оценки строятся так,
 * чтобы их сумма всегда равнялась свободным деньгам до копейки.
 *
 * Защищённые счета (накопления: копилка, вклад, подушка) живут отдельным котлом: они не входят
 * ни в свободные деньги, ни в жизнь, ни в резерв, и с них нельзя платить. Признак накоплений
 * это галочка самого счёта ([Account.savings]), а не его вид.
 */

/** Сколько стоит один «шаг» разнесения: десять тысяч долей. Без Double и без переполнения Long. */
private const val SCALE = 10_000L

/**
 * Свободные деньги по счетам: свои счета и наличные, без защищённых счетов (FIN-MONEY-AGGREGATE).
 *
 * Долг карты здесь не вычитается: он гасится платежами, а платежи уже стоят в обязательствах месяца.
 * Если вычесть долг ещё и здесь, одно и то же списание посчитается дважды. Долг показывается рядом
 * отдельной строкой и уменьшает свободный лимит карты, но не сумму на жизнь.
 *
 * Счёт в чужой валюте пересчитывается по курсу на дату [on]: если курса на эту дату нет, берётся самый
 * ранний известный. **Счёт без курса вовсе в сумму не входит**: один к одному это придуманное число,
 * его человек видит отдельной строкой «в валюте без курса» и задаёт курс в «Данных» (FIN-RATE).
 */
fun freeMoneyOf(
    accounts: List<Account>,
    rates: List<Rate> = emptyList(),
    on: Date = NO_RATE_DATE,
): Kop = Kop(
    accounts.sumOf { account ->
        val fx = rateFor(rates, account.currency, on)
        if (account.savings || fx.missing) 0L else fx.rub(account.balance.v).v
    },
)

/**
 * Оценка одного счёта на дату: сколько на нём по расчёту и когда его сверяли.
 *
 * Суммы без приставки живут в валюте счёта: именно их человек видит на счёте. Рублёвый эквивалент
 * для сложения и для плана лежит в [rub], [rubDebt] и [rubLimit]: складывать суммы разных валют
 * напрямую нельзя.
 */
data class AccountEstimate(
    val account: AccountId,
    val name: String,
    val kind: Account.Kind,
    /** Свои деньги на счёте по оценке, в валюте счёта. У кредитной карты может быть ноль при долге. */
    val balance: Kop,
    /** Долг кредитной карты, в валюте счёта. У остальных счетов ноль. */
    val debt: Kop,
    /** Свои деньги счёта в валюте счёта: именно они входят в свободные деньги. Долг карты показан отдельно. */
    val net: Kop,
    /** Лимит кредитной карты в валюте счёта; у остальных счетов ноль. */
    val limit: Kop = Kop(0),
    /** Когда счёт сверяли последний раз; null - ни разу. */
    val lastSeen: Date? = null,
    /**
     * Счёт ни разу не сверяли. В факте его начальный остаток всё равно входит в сумму,
     * но человек видит пометку «не сверен» и знает, что число может быть старым.
     */
    val unchecked: Boolean = false,
    /** Галочка «Накопления»: такой счёт не входит в свободные деньги. */
    val savings: Boolean = false,
    /** Валюта счёта: код из справочника. */
    val currency: String = "RUB",
    /** Рублёвый эквивалент своих денег по курсу на дату. У рублёвого счёта совпадает с [net]. */
    val rub: Kop = net,
    /** Рублёвый эквивалент долга карты. */
    val rubDebt: Kop = debt,
    /** Рублёвый эквивалент лимита карты. */
    val rubLimit: Kop = limit,
    /** Курс приблизительный: на дату его нет, взят самый ранний известный. */
    val approx: Boolean = false,
    /**
     * Курса нет вовсе: рублёвый эквивалент показать нельзя. Такой счёт не входит ни в свободные
     * деньги, ни в накопления, ни в капитал: [rub], [rubDebt] и [rubLimit] у него ноль, а на экране
     * он стоит отдельной строкой «в валюте без курса».
     */
    val rateMissing: Boolean = false,
) {
    /** Защищённый счёт: накопления. Вид счёта об этом ничего не говорит, решает галочка. */
    val protectedMoney: Boolean get() = savings

    /** Свободный лимит карты в рублях: сколько можно потратить с неё. Не доход и не капитал. */
    val freeCredit: Kop
        get() = if (kind == Account.Kind.CREDIT_CARD) Kop((rubLimit.v - rubDebt.v).coerceAtLeast(0)) else Kop(0)
}

/**
 * Разносит [delta] по весам без Double и без переполнения. Сумма результата равна [delta] точно.
 *
 * Положительная дельта раздаётся пропорционально весам. Отрицательная снимается пропорционально,
 * но не ниже нуля: если сумма весов меньше, чем надо снять, остаток уходит на самый большой вес,
 * то есть счёт честно уходит в минус.
 */
internal fun distribute(delta: Long, weights: List<Long>): List<Long> {
    if (weights.isEmpty()) return emptyList()
    val out = LongArray(weights.size)
    if (delta == 0L) return out.toList()

    val positive = weights.indices.filter { weights[it] > 0L }
    if (positive.isEmpty()) {
        val each = delta / weights.size
        var rest = delta - each * weights.size
        for (i in weights.indices) {
            out[i] = each
            if (rest != 0L) {
                out[i] += if (rest > 0) 1 else -1
                rest += if (rest > 0) -1 else 1
            }
        }
        return out.toList()
    }

    if (delta > 0L) {
        val total = positive.sumOf { weights[it] }
        var assigned = 0L
        for (i in positive) {
            val share = weights[i] * SCALE / total
            val part = delta * share / SCALE
            out[i] = part
            assigned += part
        }
        var rest = delta - assigned
        val order = positive.sortedByDescending { weights[it] }
        var k = 0
        while (rest != 0L) {
            val i = order[k % order.size]
            out[i] += 1
            rest -= 1
            k++
        }
        return out.toList()
    }

    var need = -delta
    var guard = 0
    while (need > 0L && guard < 64) {
        guard++
        val pos = positive.filter { weights[it] + out[it] > 0L }
        if (pos.isEmpty()) break
        val total = pos.sumOf { weights[it] + out[it] }
        val order = pos.sortedByDescending { weights[it] + out[it] }
        var leftover = need
        for (i in order) {
            if (leftover == 0L) break
            val cap = weights[i] + out[i]
            val share = cap * SCALE / total
            val want = need * share / SCALE
            val cut = minOf(cap, want, leftover)
            out[i] -= cut
            leftover -= cut
        }
        if (leftover == need) {
            // Доли оказались меньше копейки: снимаем по копейке с самого большого.
            val i = order.first()
            out[i] -= 1
            leftover -= 1
        }
        need = leftover
    }
    if (need > 0L) {
        val i = positive.maxByOrNull { weights[it] } ?: 0
        out[i] -= need
    }
    return out.toList()
}

/**
 * Оценки по счетам.
 *
 * [free] не null: сумма оценок свободных счетов равна этой величине (прогноз плана).
 * [free] null: оценки считаются только по наблюдениям и привязкам, без подгонки (что лежит на счетах).
 *
 * [known]: последний известный остаток по счёту (наблюдение или начальный остаток) в валюте счёта,
 * [bound]: привязанные движения с этой даты (платежи, кредиты, взносы, разовые операции) в рублях,
 * [lastSeen]: когда счёт сверяли.
 *
 * Разнесение идёт в рублях: только так сумма оценок разных валют равна свободным деньгам до копейки.
 * Сумма счёта в его валюте получается обратным пересчётом, поэтому округление видно в копейках
 * рублёвого эквивалента, а не в общей сумме.
 *
 * Счета с галочкой накоплений не участвуют в разнесении: у них свой котёл. Кредитная карта участвует
 * чистым остатком.
 */
fun accountEstimates(
    accounts: List<Account>,
    free: Kop?,
    known: Map<AccountId, Kop> = emptyMap(),
    bound: Map<AccountId, Kop> = emptyMap(),
    lastSeen: Map<AccountId, Date> = emptyMap(),
    rates: List<Rate> = emptyList(),
    on: Date = NO_RATE_DATE,
): List<AccountEstimate> {
    if (accounts.isEmpty()) return emptyList()
    val fx = accounts.associate { it.id to rateFor(rates, it.currency, on) }
    // Счёт без курса не входит ни в какую сумму: рублёвого эквивалента у него нет, а один к одному
    // это выдуманное число. Свой остаток он сохраняет: его видно в валюте счёта (FIN-RATE).
    val noRate = accounts.indices.map { fx.getValue(accounts[it].id).missing }

    // Оценка до разнесения в рублях: свои деньги по курсу плюс привязанные движения. Долг карты сюда не входит.
    val baseRub = accounts.mapIndexed { i, a ->
        if (noRate[i]) {
            0L
        } else {
            fx.getValue(a.id).rub(known[a.id]?.v ?: a.balance.v).v + (bound[a.id]?.v ?: 0L)
        }
    }

    // Делим только счета, которые держат свободные деньги: без галочки накоплений и без кредитной
    // карты. У карты свои деньги это только переплата, она не получает долю чужих денег: иначе
    // долг карты раздувал бы остатки соседних счетов. Защищённые и счета без курса остаются как есть.
    // free = null значит «показать как есть»: без подгонки под план, только наблюдения и привязки.
    val freeIdx = accounts.indices.filter { accounts[it].holdsFreeMoney && !noRate[it] }
    val freeBase = freeIdx.sumOf { baseRub[it] }
    // Переплата карт это свои деньги, они входят в сумму, но не в делёж свободных остатков.
    val cardOwn = accounts.indices
        .filter { accounts[it].kind == Account.Kind.CREDIT_CARD && !noRate[it] }
        .sumOf { baseRub[it] }
    val weights = freeIdx.map { maxOf(0L, baseRub[it]) }
    val shares = if (free == null) List(freeIdx.size) { 0L } else distribute(free.v - cardOwn - freeBase, weights)

    var k = 0
    val rubByIndex = LongArray(accounts.size) { i ->
        when {
            noRate[i] -> 0L
            accounts[i].savings -> baseRub[i]
            accounts[i].holdsFreeMoney -> baseRub[i] + shares[k++]
            // Кредитная карта: только переплата, доли свободных денег у неё нет.
            else -> baseRub[i]
        }
    }

    return accounts.mapIndexed { i, a ->
        val rate = fx.getValue(a.id)
        val rub = Kop(rubByIndex[i])
        // Без курса сумма остаётся в валюте счёта: в рубли её не перевести, а ноль вместо неё не подставляется.
        val own = if (noRate[i]) known[a.id] ?: a.balance else rate.minor(rub)
        val debt = if (a.kind == Account.Kind.CREDIT_CARD) a.debt else Kop(0)
        val limit = if (a.kind == Account.Kind.CREDIT_CARD) a.limit else Kop(0)
        AccountEstimate(
            account = a.id,
            name = a.name,
            kind = a.kind,
            balance = own,
            debt = debt,
            net = own,
            limit = limit,
            lastSeen = lastSeen[a.id],
            unchecked = lastSeen[a.id] == null,
            savings = a.savings,
            currency = rate.currency,
            rub = rub,
            rubDebt = if (noRate[i]) Kop(0) else rate.rub(debt.v),
            rubLimit = if (noRate[i]) Kop(0) else rate.rub(limit.v),
            approx = rate.approx,
            rateMissing = rate.missing,
        )
    }
}

/**
 * Вложения на одном счёте (решение владельца 09.12, `B-406`).
 *
 * [invested] это сумма вложений, [free] это остаток счёта минус вложенное, в валюте счёта.
 * [short] значит «вложено больше, чем лежит на счёте»: это подсказка, а не запрет.
 */
data class InvestedOnAccount(val invested: Kop, val free: Kop, val short: Boolean)
