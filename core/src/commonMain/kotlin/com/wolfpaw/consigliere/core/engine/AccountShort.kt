package com.wolfpaw.consigliere.core.engine

import com.wolfpaw.consigliere.core.Currencies
import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.model.Account
import com.wolfpaw.consigliere.core.model.AccountId

/*
 * Нехватка на счёте (`B-52`): к какому дню денег на счёте не хватит на платежи, которые с него платятся.
 *
 * Старая программа показывала это человеку рядом с деньгами на жизнь: «На «Банк · карта» не хватит
 * 90 000 ₽ к 1 декабря», под этим шаги расчёта и кнопку перевода с другого счёта. Здесь тот же вопрос,
 * но числа берутся из плана движка: платежи месяца уже знают свой счёт, оценки счетов считает
 * [accountEstimatesOn], а второй расчёт на экране не появляется.
 *
 * Что проверка НЕ делает и почему это правильно:
 * - траты на жизнь не входят: приложение не знает, с какой карты человек платит в магазине;
 * - доход входит только с указанным счётом: зарплата без счёта остаётся общей суммой
 *   (FIN-MONEY-AGGREGATE), и подставлять её на карту было бы выдумкой;
 * - накопления и кредитные карты не проверяются: с защищённого счёта платить нельзя, а у кредитки
 *   платёж уменьшает долг, а не свои деньги;
 * - счёт в чужой валюте не проверяется: платежи плана в рублях, и сравнивать их с остатком в долларах
 *   без курса нельзя.
 *
 * Проверка ничего не решает за человека: она называет день, сумму по копейку, шаги и откуда можно
 * перевести. Перевод записывает сам человек, в том же листе, где он записывает любой перевод.
 */

/** Строка шага расчёта: дата, что происходит с деньгами и на сколько меняется остаток. */
data class ShortStep(val date: Date, val title: String, val amount: Kop)

/** Движение по счёту, из которого складываются шаги: платёж, доход или перевод. */
data class ShortMove(val account: AccountId, val date: Date, val title: String, val amount: Kop)

/**
 * Нехватка на одном счёте.
 *
 * [date] это день, в который платёж уже не проходит, [missing] сколько не хватает именно в этот день.
 * [start] остаток на счёте сегодня, [steps] всё, что произошло со счётом до этого дня включительно:
 * по ним человек проверяет, где расчёт разошёлся с банком, и видит, какой платёж не влез.
 *
 * [from] счёт, с которого можно перевести, если на нём самом остаются деньги на его платежи.
 * [from] null значит, что запаса не хватает ни на одном другом счёте; сколько его всего, говорит [fromSpare].
 */
data class AccountShort(
    val account: AccountId,
    val name: String,
    val date: Date,
    val missing: Kop,
    val start: Kop,
    val steps: List<ShortStep>,
    val from: AccountId? = null,
    val fromName: String? = null,
    val fromSpare: Kop = Kop(0),
)

/**
 * Счета, у которых нехватка имеет смысл: свои деньги в рублях, без галочки накоплений и без кредитки.
 * Отбор один на всю проверку: его видят и платежи, и подсказка о переводе.
 */
internal fun checkedAccounts(accounts: List<Account>): List<Account> = accounts.filter {
    it.currency == Currencies.rub.code && !it.savings && it.kind != Account.Kind.CREDIT_CARD
}

/**
 * Нехватка на счетах с [today] до [until] включительно.
 *
 * [balances] это остаток на счёте сегодня (оценка движка). Счёт без оценки берётся по своим деньгам
 * из профиля: выдуманного нуля не подставляется.
 *
 * В один день сначала приходят деньги, потом уходят: так платёж не объявляется нехваткой из-за того,
 * что зарплата в тот же день ещё не зачислена. События одного дня идут от прихода к расходу,
 * при равных суммах порядок задаёт название счёта, поэтому расчёт воспроизводим.
 *
 * Нехватка это первый день, когда платёж не проходит: более поздние дни для этого счёта не считаются.
 * Остаток, который уже минусовый сегодня, сам нехваткой не становится: она появляется в день платежа,
 * иначе карточка ругалась бы на счёт, с которого впереди ничего не платится.
 *
 * [from] это счёт с наибольшим запасом, где запас это наименьший остаток за окно (то есть деньги
 * после его собственных платежей). Перевод предлагается, только если запаса хватает на всю нехватку.
 */
fun accountShortsOf(
    accounts: List<Account>,
    balances: Map<AccountId, Kop>,
    moves: List<ShortMove>,
    today: Date,
    until: Date,
): List<AccountShort> {
    val checked = checkedAccounts(accounts)
    if (checked.isEmpty() || until <= today) return emptyList()
    val start = checked.associate { it.id to (balances[it.id] ?: it.balance) }

    // Движения окна: с сегодняшнего дня (неподтверждённые платежи дня) и только по проверяемым счетам.
    val events = moves
        .filter { it.date >= today && it.date <= until && start.containsKey(it.account) }
        .sortedWith(compareBy({ it.date }, { -it.amount.v }, { it.title }))

    // Наименьший остаток за окно: по нему видно, сколько на счёте свободно после его платежей.
    val lowest = HashMap<AccountId, Long>()
    start.forEach { (id, k) -> lowest[id] = k.v }
    val found = ArrayList<AccountShort>()
    checked.forEach { account ->
        val own = events.filter { it.account == account.id }
        var balance = start.getValue(account.id).v
        var low = balance
        var shortDate: Date? = null
        var missing = 0L
        val steps = ArrayList<ShortStep>()
        own.forEach { move ->
            balance += move.amount.v
            if (balance < low) low = balance
            // День нехватки уже найден: события следующих дней в шаги не входят, но остаток
            // и наименьший остаток за окно они меняют, поэтому считаются всегда.
            if (shortDate != null && move.date != shortDate) return@forEach
            steps += ShortStep(move.date, move.title, move.amount)
            if (move.amount.v < 0L && balance < 0L) {
                if (shortDate == null) shortDate = move.date
                if (-balance > missing) missing = -balance
            }
        }
        lowest[account.id] = low
        val day = shortDate ?: return@forEach
        found += AccountShort(
            account = account.id,
            name = account.name,
            date = day,
            missing = Kop(missing),
            start = start.getValue(account.id),
            steps = steps,
        )
    }

    // Откуда перевести: где больше всего свободных денег после его собственных платежей.
    // Запас называется всегда, даже когда его не хватает: человеку нужна сумма, а не молчание.
    return found.sortedWith(compareBy({ it.date }, { it.name })).map { short ->
        val best = checked
            .asSequence()
            .filter { it.id != short.account }
            .map { it to (lowest[it.id] ?: 0L) }
            .maxByOrNull { (_, spare) -> spare }
        val enough = best?.takeIf { (_, spare) -> spare >= short.missing.v }
        short.copy(
            from = enough?.first?.id,
            fromName = enough?.first?.name,
            fromSpare = Kop(maxOf(0L, best?.second ?: 0L)),
        )
    }
}

/**
 * Свободный остаток на каждом счёте после его собственных платежей и приходов до [until].
 *
 * Это тот же lowest, по которому [accountShortsOf] решает, хватает ли счёту: если впереди
 * остаток падает ниже нуля, свободных денег на счёте нет. Счёт с запасом отдаёт в свободные
 * траты только наименьший остаток за окно. Так деньги «Сбер · копилка», уже нужные на её
 * платежи 26-го и 12-го, не попадают в «Можно потратить».
 */
fun accountSpareOf(
    accounts: List<Account>,
    balances: Map<AccountId, Kop>,
    moves: List<ShortMove>,
    today: Date,
    until: Date,
    /** Какие счета считать: предупреждения только о рублёвых своих, свободные деньги шире (B-717). */
    checked: List<Account> = checkedAccounts(accounts),
): Map<AccountId, Kop> {
    if (checked.isEmpty()) return emptyMap()
    val start = checked.associate { it.id to (balances[it.id] ?: it.balance) }
    val events = moves
        .filter { it.date >= today && it.date <= until && start.containsKey(it.account) }
        .sortedWith(compareBy({ it.date }, { -it.amount.v }, { it.title }))
    return checked.associate { account ->
        var balance = start.getValue(account.id).v
        var low = balance
        events.filter { it.account == account.id }.forEach { move ->
            balance += move.amount.v
            if (balance < low) low = balance
        }
        account.id to Kop(low.coerceAtLeast(0L))
    }
}
