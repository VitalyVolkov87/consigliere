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

/**
 * Свободные деньги по счетам: свои счета и наличные, без защищённых счетов (FIN-MONEY-AGGREGATE).
 *
 * Долг карты здесь не вычитается: он гасится платежами, а платежи уже стоят в обязательствах месяца.
 * Если вычесть долг ещё и здесь, одно и то же списание посчитается дважды. Долг показывается рядом
 * отдельной строкой и уменьшает доступное по картам, но не сумму на жизнь.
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
        val fx = rateFor(rates, account.currencyOn(on), on)
        if (account.savingsOn(on) || fx.missing) 0L else fx.rub(account.balance.v).v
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

    /** Доступно по картам в рублях: сколько банк даёт в долг. Не доход и не капитал. */
    val freeCredit: Kop
        get() = if (kind == Account.Kind.CREDIT_CARD) Kop((rubLimit.v - rubDebt.v).coerceAtLeast(0)) else Kop(0)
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
    val fx = accounts.associate { it.id to rateFor(rates, it.currencyOn(on), on) }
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
        val limit = if (a.kind == Account.Kind.CREDIT_CARD) a.limitOn(on) else Kop(0)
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
