package com.wolfpaw.consigliere.core.reconcile

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.divRound
import com.wolfpaw.consigliere.core.rateFor
import com.wolfpaw.consigliere.core.engine.MonthBudget
import com.wolfpaw.consigliere.core.engine.MonthPart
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
    if (on >= part.end) return part.allotted.v
    val passed = on.epochDay - part.start.epochDay + 1
    return divRound(part.allotted.v * passed, part.days.toLong())
}

/**
 * Деньги месяца [month] на конец дня [on] без поправок сверки:
 * начало месяца плюс доходы и минус обязательства до дня включительно, минус жизнь по плану до дня.
 */
internal fun monthMoneyOn(month: MonthBudget, on: Date): Long {
    var sum = month.moneyStart.v
    month.income.forEach { if (it.date <= on) sum += it.amount.v }
    month.obligations.forEach { if (it.date <= on) sum -= it.amount.v }
    // Переводы между своими счетами двигают свободные деньги: в накопления ушло, обратно вернулось.
    sum += month.transferOn(on).v
    month.parts.forEach { p -> sum -= lifeSpentBy(p, on) }
    return sum
}

/**
 * Деньги плана на конец дня [on] с поправками сверки: [corrections] хранит поправку месяца в копейках.
 * Поправка меняет план своего месяца, поэтому она уже в деньгах всех дней этого месяца и следующих.
 */
internal fun planMoneyOn(months: List<MonthBudget>, on: Date, corrections: Map<YearMonth, Long>): Long {
    val month = months.lastOrNull { it.ym <= on.ym } ?: months.firstOrNull() ?: return 0L
    val extra = corrections.entries.filter { it.key <= on.ym }.sumOf { it.value }
    return monthMoneyOn(month, on) + extra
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
internal fun accountMoves(profile: Profile, months: List<MonthBudget>): Map<AccountId, List<Move>> {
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
            // Обязательство плана всегда уводит деньги со своего счёта.
            if (o.amount.v > 0L) put(o.account, o.date, -o.amount.v)
        }
    }
    profile.oneOffs.forEach { o ->
        if (o.kind == OneOffKind.CARD_PAY && o.amount.v > 0L) put(o.card, o.date, o.amount.v)
    }
    // Переводы между своими счетами: у источника минус, у получателя плюс. В свободных деньгах сумма
    // не меняется, а остатки счетов меняются, и сверка ждёт именно этого.
    transferMoves(profile).forEach { t ->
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
 */
internal fun estimatesOn(accounts: List<Account>, money: Long, base: Map<AccountId, Long>): Map<AccountId, Long> {
    // Свободные деньги делят только счета, которые их держат: без накоплений и без кредитной карты.
    // У карты свои деньги это переплата, она стоит отдельно и долю не получает.
    val free = accounts.filter { it.holdsFreeMoney }
    val freeBase = free.sumOf { base[it.id] ?: 0L }
    val cardOwn = accounts.filter { it.kind == Account.Kind.CREDIT_CARD }.sumOf { base[it.id] ?: 0L }
    val shares = spread(money - cardOwn - freeBase, free.map { base[it.id] ?: 0L })
    val out = LinkedHashMap<AccountId, Long>(accounts.size)
    var i = 0
    for (a in accounts) {
        val own = base[a.id] ?: 0L
        out[a.id] = if (a.holdsFreeMoney) own + shares[i++] else own
    }
    return out
}

/**
 * Разносит [delta] по весам так, что сумма результата равна [delta] точно.
 *
 * Плюс раздаётся пропорционально весам. Минус снимается тоже пропорционально, но не ниже нуля:
 * доля больше оценки снимает оценку до нуля, остаток разносится по остальным. Копейки от деления
 * достаются первым по величине веса, поэтому результат воспроизводим до копейки.
 */
internal fun spread(delta: Long, weights: List<Long>): List<Long> {
    if (weights.isEmpty()) return emptyList()
    val out = LongArray(weights.size)
    if (delta == 0L) return out.toList()

    val positive = weights.indices.filter { weights[it] > 0L }
    if (positive.isEmpty()) {
        // Весов нет: делим поровну, остаток от деления достаётся первым.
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

    val order = positive.sortedWith(compareByDescending<Int> { weights[it] }.thenBy { it })

    if (delta > 0L) {
        val total = positive.sumOf { weights[it] }
        var rest = delta
        for (i in positive) {
            val part = mulDiv(delta, weights[i], total)
            out[i] = part
            rest -= part
        }
        var k = 0
        while (rest > 0L) {
            out[order[k % order.size]] += 1L
            rest -= 1L
            k++
        }
        return out.toList()
    }

    var need = -delta
    var guard = 0
    while (need > 0L && guard <= positive.size) {
        guard++
        val left = positive.filter { weights[it] + out[it] > 0L }
        if (left.isEmpty()) break
        val total = left.sumOf { weights[it] + out[it] }
        val budget = minOf(need, total)
        var rest = budget
        for (i in left) {
            val cap = weights[i] + out[i]
            val cut = minOf(cap, mulDiv(budget, cap, total))
            out[i] -= cut
            rest -= cut
        }
        // Копейки от деления снимаются с самых больших весов, но не больше того, что на счёте есть.
        val byWeight = left.sortedByDescending { weights[it] }
        var k = 0
        while (rest > 0L && k < byWeight.size * 2) {
            val i = byWeight[k % byWeight.size]
            if (weights[i] + out[i] > 0L) {
                out[i] -= 1L
                rest -= 1L
            }
            k++
        }
        need -= (budget - rest)
    }
    if (need > 0L) {
        // Деньги меньше нуля: счёт честно уходит в минус, сумма оценок остаётся равной деньгам.
        out[order.first()] -= need
    }
    return out.toList()
}

/** `a × b / c` без потери точности и без переполнения: сначала целая часть, потом остаток. */
private fun mulDiv(a: Long, b: Long, c: Long): Long = (a / c) * b + ((a % c) * b) / c

/**
 * Чистая оценка каждого счёта в рублях на день наблюдения: последний известный остаток в валюте счёта,
 * пересчитанный по курсу на эту дату, плюс привязанные движения (они уже в рублях).
 *
 * Пересчёт здесь обязателен: наблюдение хранит сумму в валюте счёта, а деньги плана считаются в рублях.
 * Без курса сумма не превращается в ноль: берётся самый ранний известный курс, а если его нет, один к одному.
 */
internal fun baseOn(
    profile: Profile,
    accounts: List<Account>,
    known: Map<AccountId, Long>,
    seenOn: Map<AccountId, Date>,
    on: Date,
    moves: Map<AccountId, List<Move>>,
): Map<AccountId, Long> = accounts.associate { a ->
    val fx = rateFor(profile.rates, a.currency, on)
    // У карты свои деньги это переплата, а не чистые деньги: долг живёт отдельно и не раздувает
    // остатки соседних счетов. У остальных счетов долга нет, и balance и есть свои деньги.
    val own = known[a.id] ?: a.balance.v
    a.id to fx.rub(own).v + movedIn(moves, a.id, seenOn[a.id] ?: profile.startDate, on)
}
