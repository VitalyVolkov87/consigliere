package com.wolfpaw.consigliere.core.reconcile

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.divRound
import com.wolfpaw.consigliere.core.rateFor
import com.wolfpaw.consigliere.core.engine.MonthBudget
import com.wolfpaw.consigliere.core.engine.MonthPart
import com.wolfpaw.consigliere.core.engine.distribute
import com.wolfpaw.consigliere.core.engine.transferMoves
import com.wolfpaw.consigliere.core.model.Account
import com.wolfpaw.consigliere.core.model.AccountId
import com.wolfpaw.consigliere.core.model.OneOffKind
import com.wolfpaw.consigliere.core.model.Profile

/*
 * Оценка счёта на день наблюдения: последний известный остаток плюс привязанные движения
 * плюс доля нераспределённого остатка.
 *
 * Главное правило (FIN-MONEY-AGGREGATE): правда это одна сумма свободных денег, а остаток отдельного счёта
 * только прогноз. Поэтому оценки строятся так, чтобы их сумма равнялась деньгам плана на ту же дату до копейки:
 *
 *     деньги(d) = начало месяца + доходы до d − обязательства до d − жизнь по плану до d
 *
 * Отсюда и исправление главной ошибки версии от 21.11 (`Reconcile.kt:125`): доход и норма жизни уже внутри
 * оценки счёта, второй раз они не считаются.
 */

/**
 * Израсходовано жизнью в части по плану к концу дня [on], в копейках.
 * Закрытая часть израсходована целиком, будущая не израсходована вовсе,
 * текущая - на долю прошедших дней включительно (округление половина от нуля).
 */
internal fun lifeSpentBy(part: MonthPart, on: Date): Long {
    if (on < part.start) return 0L
    if (on >= part.end) return part.limit.v
    val passed = on.epochDay - part.start.epochDay + 1
    return divRound(part.limit.v * passed, part.days.toLong())
}

/**
 * Деньги месяца [month] на конец дня [on] без поправок сверки:
 * начало месяца плюс доходы и минус обязательства до дня включительно, минус жизнь по плану до дня.
 */
internal fun monthMoneyOn(
    month: MonthBudget,
    on: Date,
    pending: Set<Pair<String, Date>> = emptySet(),
): Long {
    var sum = month.moneyStart.v
    month.income.forEach { if (it.date <= on && (it.ref to it.date) !in pending) sum += it.amount.v }
    month.obligations.forEach { if (it.date <= on && (it.ref to it.date) !in pending) sum -= it.amount.v }
    // Переводы между своими счетами двигают свободные деньги: в накопления ушло, обратно вернулось.
    sum += month.transferOn(on).v
    month.parts.forEach { p -> sum -= lifeSpentBy(p, on) }
    return sum
}

/**
 * Деньги плана на конец дня [on] с поправками сверки: [corrections] хранит поправку месяца в копейках.
 * Поправка меняет план своего месяца, поэтому она уже в деньгах всех дней этого месяца и следующих.
 */
internal fun planMoneyOn(
    months: List<MonthBudget>,
    on: Date,
    corrections: Map<YearMonth, Long>,
    pending: Set<Pair<String, Date>> = emptySet(),
): Long {
    val month = months.lastOrNull { it.ym <= on.ym } ?: months.firstOrNull() ?: return 0L
    val extra = corrections.entries.filter { it.key <= on.ym }.sumOf { it.value }
    return monthMoneyOn(month, on, pending) + extra
}

/** Движение по счёту: дата и изменение чистого остатка. */
internal class Move(val date: Date, val delta: Long)

/**
 * Движения, привязанные к счетам: платежи, кредиты, взносы целей, разовые траты и погашения карт.
 *
 * Доходы не привязаны ни к одному счёту: зарплата «приходит на карту» только в прогнозе, отследить её
 * нельзя (FIN-MONEY-AGGREGATE). Погашение карты уменьшает деньги платящего счёта (это уже в обязательствах)
 * и ровно на столько же увеличивает чистый остаток карты, поэтому в свободных деньгах двойного счёта нет.
 */
internal fun accountMoves(
    profile: Profile,
    months: List<MonthBudget>,
    pending: Set<Pair<String, Date>> = emptySet(),
): Map<AccountId, List<Move>> {
    val out = LinkedHashMap<AccountId, MutableList<Move>>()
    val byId = profile.accounts.associateBy { it.id }
    fun put(acc: AccountId?, date: Date, delta: Long) {
        if (acc == null || delta == 0L) return
        // У кредитной карты свои деньги это переплата, а не кэш. Платёж по карте и перевод
        // на карту меняют долг, а не переплату: в сверке карта не получает движений.
        if (byId[acc]?.kind == Account.Kind.CREDIT_CARD) return
        out.getOrPut(acc) { ArrayList() } += Move(date, delta)
    }
    for (m in months) {
        for (o in m.obligations) {
            // Сегодняшняя строка без подтверждения ещё не прошла: сверка не должна считать её списанной.
            if ((o.ref to o.date) in pending) continue
            // Обязательство плана всегда уводит деньги со своего счёта.
            if (o.amount.v > 0L) put(o.account, o.date, -o.amount.v)
        }
    }
    profile.oneOffs.forEach { o ->
        if (o.kind == OneOffKind.CARD_PAY && o.amount.v > 0L) put(o.card, o.date, o.amount.v)
    }
    // Переводы между своими счетами: у источника минус, у получателя плюс. В свободных деньгах сумма
    // не меняется, а остатки счетов меняются, и сверка ждёт именно этого. Берутся все переводы плана
    // (месяца `transfers`): записанные человеком, расписанием (серии), покрытие нехватки, остаток
    // в накопления и снежный ком. Раньше здесь были только записи `transferMoves`, и перевод с карты
    // на карту расписанием не попадал в ожидание: у получателя +10 000 становились доходом,
    // у отправителя −10 000 тратой «Без категории» (слова владельца 17.12).
    val planned = months.flatMap { it.transfers }.distinctBy { it.id.v to it.date }
    planned.forEach { t ->
        put(t.from, t.date, t.balanceMove(t.from).v)
        put(t.to, t.date, t.balanceMove(t.to).v)
        // Получатель это кредитная карта: её остаток не растёт, а долг уменьшается на зачисленное
        // (Engine.cardPayoffs). В оценке это рост чистого остатка, как у разовой операции CARD_PAY.
        if (t.toCard && t.credited.v > 0L) put(t.to, t.date, t.credited.v)
    }
    return out
}

/** Изменение чистого остатка счёта за дни после прошлой сверки по день [on] включительно. */
internal fun movedIn(moves: Map<AccountId, List<Move>>, acc: AccountId, since: Date, on: Date): Long {
    var sum = 0L
    moves[acc]?.forEach { if (it.date > since && it.date <= on) sum += it.delta }
    return sum
}

/**
 * Оценки всех счетов на дату, когда денег плана [money].
 *
 * [base]: чистая оценка счёта до разнесения в рублях: последний известный остаток (наблюдение или
 * начальный), пересчитанный по курсу на день сверки, плюс привязанные движения. Свободные счета получают
 * долю нераспределённого остатка `money − Σ base свободных`; счета с галочкой накоплений в разнесении
 * не участвуют, у них свой котёл. Сумма оценок свободных счетов равна [money] точно.
 *
 * Счёт в чужой валюте без курса в разнесении не участвует (`FIN-RATE`): рублёвого эквивалента у него
 * нет, а один к одному это выдуманное число. Так же считает движок (`Estimates.kt`), иначе сверка
 * рождает деньги из воздуха.
 */
internal fun estimatesOn(
    accounts: List<Account>,
    money: Long,
    base: Map<AccountId, Long>,
    /** Счета без курса: в разнесении не участвуют, их рублёвой оценки нет. */
    noRate: Set<AccountId> = emptySet(),
): Map<AccountId, Long> {
    // Свободные деньги делят только счета, которые их держат: без накоплений и без кредитной карты.
    // У карты свои деньги это переплата, она стоит отдельно и долю не получает.
    val free = accounts.filter { it.holdsFreeMoney && it.id !in noRate }
    val freeBase = free.sumOf { base[it.id] ?: 0L }
    val cardOwn = accounts
        .filter { it.kind == Account.Kind.CREDIT_CARD && it.id !in noRate }
        .sumOf { base[it.id] ?: 0L }
    val shares = distribute(money - cardOwn - freeBase, free.map { base[it.id] ?: 0L })
    val out = LinkedHashMap<AccountId, Long>(accounts.size)
    var i = 0
    for (a in accounts) {
        val own = base[a.id] ?: 0L
        out[a.id] = if (a.holdsFreeMoney && a.id !in noRate) own + shares[i++] else own
    }
    return out
}

/**
 * Чистая оценка каждого счёта в рублях на день наблюдения: последний известный остаток в валюте счёта,
 * пересчитанный по курсу на эту дату, плюс привязанные движения (они уже в рублях).
 *
 * Пересчёт здесь обязателен: наблюдение хранит сумму в валюте счёта, а деньги плана считаются в рублях.
 * Истории курса нет вовсе: счёт в [BaseOn.noRate] и даёт ноль рублей, как в движке (`FIN-RATE`).
 * Один к одному не считается: это придуманное число, из которого рождались деньги из воздуха.
 */
internal class BaseOn(
    /** Рублёвая оценка счёта без разнесения остатка. У счёта без курса ноль. */
    val rub: Map<AccountId, Long>,
    /** Счета, у которых курса нет вовсе: в разнесении они не участвуют, остаток живёт в валюте счёта. */
    val noRate: Set<AccountId>,
)

internal fun baseOn(
    profile: Profile,
    accounts: List<Account>,
    known: Map<AccountId, Long>,
    seenOn: Map<AccountId, Date>,
    on: Date,
    moves: Map<AccountId, List<Move>>,
): BaseOn {
    val fx = accounts.associate { it.id to rateFor(profile.rates, it.currency, on) }
    val noRate = accounts.filter { fx.getValue(it.id).missing }.mapTo(HashSet()) { it.id }
    val rub = accounts.associate { a ->
        // У карты свои деньги это переплата, а не чистые деньги: долг живёт отдельно и не раздувает
        // остатки соседних счетов. У остальных счетов долга нет, и balance и есть свои деньги.
        val own = known[a.id] ?: a.balance.v
        val move = movedIn(moves, a.id, seenOn[a.id] ?: profile.startDate, on)
        a.id to if (a.id in noRate) 0L else fx.getValue(a.id).rub(own).v + move
    }
    return BaseOn(rub, noRate)
}
