package com.wolfpaw.consigliere.core.engine

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.model.Account
import com.wolfpaw.consigliere.core.model.AccountId
import com.wolfpaw.consigliere.core.model.Observation
import com.wolfpaw.consigliere.core.model.Rate
import com.wolfpaw.consigliere.core.rateFor

/**
 * Строка капитала месяца по п. 11.3 `docs/spec/plan-goals.md`.
 *
 * Деньги это свободные деньги месяца плюс остатки счетов с галочкой накоплений: накопления не входят
 * в свободные деньги и живут своим котлом (решение владельца 24.11). Долг это непогашенное тело:
 * остатки кредитов плюс долг кредитных карт. Долг карты вычитается ровно один раз: в [free] его нет,
 * потому что платежи по карте уже стоят обязательствами месяца.
 */
data class CapitalMonth(
    val ym: YearMonth,
    /** Свободные деньги на конец месяца: деньги плана без накоплений. */
    val free: Kop,
    /** Деньги на счетах с галочкой накоплений на конец месяца. */
    val savings: Kop,
    /** Непогашенное тело долгов на конец месяца: кредиты и карты вместе. */
    val debt: Kop,
    /**
     * Деньги на брокерских счетах на конец месяца: часть свободных денег, а не второй котёл.
     * Строка «вложения» в капитале показывает её отдельно и не прибавляет второй раз.
     */
    val investments: Kop = Kop(0),
) {
    /** Деньги месяца: свободные плюс накопления. */
    val money: Kop get() = Kop(free.v + savings.v)

    /** Капитал: деньги минус долг. */
    val capital: Kop get() = Kop(free.v + savings.v - debt.v)
}

/**
 * Движение денег по счёту: дата и изменение остатка в рублях.
 *
 * Рублями, а не в валюте счёта, потому что так же считает [accountEstimates]: привязанные платежи,
 * переводы и доходы на счёт приходят в рублях плана, а остаток счёта пересчитывается по курсу на дату.
 */
internal data class AccountMove(val account: AccountId, val date: Date, val amount: Kop)

/**
 * Остатки выбранных счетов на конец каждого месяца [months].
 *
 * [accounts] это уже отобранные счета: накопления или, например, брокерские. Отбор делает вызывающий,
 * и это единственное, что отличает два вопроса: строку «накопления» и строку «вложения» считает одна функция.
 *
 * Начальный остаток это последнее наблюдение не позже точки отсчёта, а если его нет, остаток самого счёта.
 * Дальше остаток меняют движения по счёту ([moves]), а новое наблюдение задаёт его заново: сверка
 * накоплений меняет накопления, но не свободные деньги (FIN-RECONCILE).
 *
 * Счёт в чужой валюте пересчитывается по курсу на конец месяца; счёт без курса в сумму не входит,
 * как и в свободных деньгах (FIN-RATE). Нет ни одного счёта: в каждом месяце честный ноль.
 */
internal fun balancesOnMonths(
    accounts: List<Account>,
    observations: List<Observation>,
    rates: List<Rate>,
    months: List<YearMonth>,
    startDate: Date,
    moves: List<AccountMove>,
): List<Kop> {
    if (accounts.isEmpty()) return months.map { Kop(0) }
    val flows = moves.groupBy { it.account }
    val states = accounts.map { account ->
        val own = observations.filter { it.account == account.id }.sortedWith(com.wolfpaw.consigliere.core.model.observationOrder)
        val first = own.lastOrNull { it.date <= startDate }
        BalanceState(
            account = account,
            balance = first?.balance?.v ?: account.balance.v,
            seen = own,
            nextSeen = own.indexOfFirst { it.date > startDate }.let { if (it < 0) own.size else it },
            flows = flows[account.id].orEmpty().sortedBy { it.date },
            anchor = first?.date ?: startDate,
        )
    }
    return months.map { ym ->
        val on = ym.last
        var sum = 0L
        states.forEach { sum += it.rubOn(on, rates) }
        Kop(sum)
    }
}

/** Остаток одного счёта: известное число, наблюдения и движения по счёту по возрастанию даты. */
private class BalanceState(
    private val account: Account,
    private var balance: Long,
    private val seen: List<Observation>,
    private var nextSeen: Int,
    private val flows: List<AccountMove>,
    anchor: Date,
) {
    private var nextFlow: Int = flows.indexOfFirst { it.date > anchor }.let { if (it < 0) flows.size else it }
    private var moved: Long = 0L

    /** Остаток в рублях на конец дня [on]: наблюдения и движения идут в порядке дат, один раз на всю серию. */
    fun rubOn(on: Date, rates: List<Rate>): Long {
        while (nextSeen < seen.size && seen[nextSeen].date <= on) {
            val obs = seen[nextSeen]
            balance = obs.balance.v
            moved = 0L
            // Наблюдение это факт: движения до него уже внутри остатка, второй раз их не считаем.
            while (nextFlow < flows.size && flows[nextFlow].date <= obs.date) nextFlow++
            nextSeen++
        }
        while (nextFlow < flows.size && flows[nextFlow].date <= on) {
            moved += flows[nextFlow].amount.v
            nextFlow++
        }
        val fx = rateFor(rates, account.currency, on)
        return if (fx.missing) 0L else fx.rub(balance).v + moved
    }
}
