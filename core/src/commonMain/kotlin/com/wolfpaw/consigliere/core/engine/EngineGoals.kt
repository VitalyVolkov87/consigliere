package com.wolfpaw.consigliere.core.engine

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.model.*
import com.wolfpaw.consigliere.core.goal.GoalForecast
import com.wolfpaw.consigliere.core.goal.GoalMonthMoney
import com.wolfpaw.consigliere.core.goal.GoalMove
import com.wolfpaw.consigliere.core.goal.GoalPartNeed
import com.wolfpaw.consigliere.core.goal.GoalRoad
import com.wolfpaw.consigliere.core.goal.GoalStepKind
import com.wolfpaw.consigliere.core.goal.GoalStepNeed
import com.wolfpaw.consigliere.core.mulDiv
import com.wolfpaw.consigliere.core.goal.goalRoad
import com.wolfpaw.consigliere.core.goal.monthsWord
import com.wolfpaw.consigliere.core.invest.PortfolioMoney
import com.wolfpaw.consigliere.core.payroll.Income
import com.wolfpaw.consigliere.core.payroll.PayrollBook
import com.wolfpaw.consigliere.core.debt.CardMoney
import com.wolfpaw.consigliere.core.debt.CardPurchase
import com.wolfpaw.consigliere.core.debt.CardRow
import com.wolfpaw.consigliere.core.debt.CashDraw
import com.wolfpaw.consigliere.core.debt.LoanMonth
import com.wolfpaw.consigliere.core.debt.cardSchedule
import com.wolfpaw.consigliere.core.debt.cardGraceEnd
import com.wolfpaw.consigliere.core.debt.cashAccrualFrom
import com.wolfpaw.consigliere.core.debt.cashInterestOf
import com.wolfpaw.consigliere.core.debt.firstPayMonth
import com.wolfpaw.consigliere.core.debt.PrepayPlan
import com.wolfpaw.consigliere.core.debt.PrepayStrategy
import com.wolfpaw.consigliere.core.debt.queueOrder
import com.wolfpaw.consigliere.core.debt.PrepayCompare
import com.wolfpaw.consigliere.core.debt.comparePrepay
import com.wolfpaw.consigliere.core.debt.withoutRegular
import com.wolfpaw.consigliere.core.debt.loanSchedule
import com.wolfpaw.consigliere.core.debt.plusMonths
import com.wolfpaw.consigliere.core.plan.LevelChange
import com.wolfpaw.consigliere.core.plan.PlanMonth
import com.wolfpaw.consigliere.core.plan.ShortagePolicy
import com.wolfpaw.consigliere.core.plan.planMonths
import com.wolfpaw.consigliere.core.reconcile.ReconcileResult
import com.wolfpaw.consigliere.core.reconcile.planMoneyOn
import com.wolfpaw.consigliere.core.reconcile.reconcile
import com.wolfpaw.consigliere.core.report.PeriodSpend
import com.wolfpaw.consigliere.core.report.SpendCompare
import com.wolfpaw.consigliere.core.report.SpendReport
import com.wolfpaw.consigliere.core.series.SeriesEntry
import com.wolfpaw.consigliere.core.series.seriesEntries
import com.wolfpaw.consigliere.core.time.ProductionCalendar
import com.wolfpaw.consigliere.core.divRound
import com.wolfpaw.consigliere.core.rateFor

/**
 * Цели и стратегия: взносы, рост суммы на цели, дорога целей, перенос нехватки переводами.
 * Вынесено из [Engine] волной 315.
 */
    /**
     * Обязательства целей месяца.
     *
     * Без своей суммы на цели все активные цели получают свой взнос, как раньше. Со своей суммой
     * (`goalsBudget`, дизайн v4, `B-340`) сумма делится по порядку активных целей: первая берёт
     * нужное, следующая получает остаток, и больше суммы на цели за месяц не уходит.
     * Это `B-360`: план больше не вычитает 90 000, когда человек задал 70 000. Схема 59: суммы
     * внутри целей не задаются, поэтому взнос цели (поле `monthly`) здесь не ограничивает.
     */
internal fun Engine.goalObligations(ym: YearMonth, sched: List<LoanMonth> = schedule): List<Obligation> {
        val budget = profile.goalsBudget ?: return goalObligationsOld(ym)
        // Ноль значит «на цели ничего не распределяем», а не «включи старые взносы целей».
        if (budget.v <= 0L) return emptyList()
        val from = profile.goalsFrom ?: asOf.ym
        if (ym < from) return goalObligationsOld(ym)
        val order = profile.goalOrderOn()
        val ordered = order.mapNotNull { key -> profile.goals.firstOrNull { "goal:" + it.id.v == key && (it.from == null || ym >= it.from.ym) } }
        var left = grownBudget(ym, sched).v
        return buildList {
            ordered.forEach { g ->
                if (left <= 0L) return@forEach
                val need = (profile.goalNeed(g).v - g.savedTotal().v).coerceAtLeast(0L)
                val amount = minOf(need, left)
                if (amount <= 0L) return@forEach
                add(Obligation(ym.day(g.day), "Цель: " + g.name, Kop(amount), "goal:" + g.id, g.account))
                left -= amount
            }
        }
    }

    /** Сумма на цели с приростом: своя сумма плюс freed или closed по режиму (`B-335`). */
internal fun Engine.grownBudget(ym: YearMonth, sched: List<LoanMonth>): Kop {
        val base = profile.goalsBudget ?: return Kop(0)
        if (profile.growth == GoalGrowth.NONE) return base
        val (freed, closed) = freedAndClosed(ym, sched)
        val add = if (profile.growth == GoalGrowth.FREED) freed.v else closed.v
        return Kop(base.v + add)
    }

    /** Освободившиеся и закрытые платежи месяца: базовый график минус действующий. */
internal fun Engine.freedAndClosed(ym: YearMonth, sched: List<LoanMonth>): Pair<Kop, Kop> {
        val base = baseSchedule.firstOrNull { it.ym == ym } ?: return Kop(0) to Kop(0)
        val actual = sched.firstOrNull { it.ym == ym } ?: return Kop(0) to Kop(0)
        var freed = 0L
        var closed = 0L
        profile.loans.forEach { l ->
            val b = base.row(l.id)
            val a = actual.row(l.id)
            val bp = b?.pay?.v ?: 0L
            val ap = a?.pay?.v ?: 0L
            if (bp > ap) freed += bp - ap
            if (b != null && a != null && b.balance.v > 0L && a.balance.v == 0L) closed += bp
        }
        return Kop(freed) to Kop(closed)
    }

    /** Прежние взносы целей: каждая активная цель получает свой месячный взнос. */
internal fun Engine.goalObligationsOld(ym: YearMonth): List<Obligation> {
        val active = profile.goalOrderOn().toSet()
        return profile.goals
            .filter { "goal:" + it.id.v in active && it.monthly.v > 0L && ym >= profile.startMonth && ym <= it.until && (it.from == null || ym >= it.from.ym) }
            .mapNotNull { g ->
                val amount = if (g.target.v <= 0L) g.monthly else Kop(minOf(g.monthly.v, goalLeft(g, ym)))
                if (amount.v <= 0L) {
                    null
                } else {
                    Obligation(ym.day(g.day), "Цель: ${g.name}", amount, "goal:${g.id}", g.account)
                }
            }
    }

    /**
     * Сколько осталось отложить по цели на начало месяца [ym]: сумма цели минус уже отложенное и взносы прошлых
     * месяцев. Последний взнос не больше остатка: цель 7 000 при взносе 3 000 откладывается как 3 000, 3 000
     * и 1 000, дальше ноль, а не переплата 2 000. Цель без суммы взносом не ограничена.
     *
     * «Уже отложено» берётся из [Goal.savedTotal]: к сумме на день заведения прибавлены взносы журнала (B-53),
     * иначе после первого же взноса план снова требовал бы полную сумму.
     */
internal fun Engine.goalLeft(g: Goal, ym: YearMonth): Long {
        var left = (g.target.v - g.savedTotal().v).coerceAtLeast(0L)
        var m = if (g.from != null && g.from.ym > profile.startMonth) g.from.ym else profile.startMonth
        while (m < ym && left > 0L) {
            if (m <= g.until) left = (left - g.monthly.v).coerceAtLeast(0L)
            m = m.next()
        }
        return left
    }

    /**
     * Доплата НДФЛ при нескольких работодателях (FIN-NDFL-YEAR-TOPUP): отдельным обязательством 1 декабря года,
     * следующего за налоговым. Каждый работодатель считал шкалу только по своим выплатам, приложение считает
     * налог с общего годового дохода и ставит разницу. У одной работы доплаты нет: работодатель удержал всё сам.
     */
internal fun Engine.topupObligations(ym: YearMonth): List<Obligation> {
        if (profile.jobs.size < 2 || ym.m != 12) return emptyList()
        val year = ym.y - 1
        if (year < profile.startMonth.y) return emptyList()
        val topup = book.topup(year) ?: return emptyList()
        if (topup.amount.v <= 0L) return emptyList()
        return listOf(Obligation(topup.date, "Доплата НДФЛ за $year год", topup.amount, "topup:$year"))
    }

internal fun Engine.incomeSum(ym: YearMonth): Kop = Kop(incomes(ym).sumOf { it.amount.v })



    /**
     * Один проход с заданными суммами политики: график, переводы, сверка, план и остаток по месяцам.
     *
     * Остаток месяца (он же свободные деньги месяца) = деньги на начало плюс доходы минус обязательства
     * минус жизнь. Своё же движение этого месяца в него не входит: иначе досрочка или перевод
     * уменьшали бы остаток, из которого они же и посчитаны.
     */
    /**
     * Переводы с режимом «покрыть нехватку» (решение владельца 02.12, пункт 17, ответ «2В»).
     *
     * Сумма считается по остаткам и датам, как в постановке `docs/audit/регулярные-транзакции_2026-12-02.md`:
     * окно от дня перевода до конца месяца, самый низкий остаток получателя внутри окна, нехватка это
     * `max(0, -самый низкий остаток)`. Платёж раньше зарплаты даёт мост, даже если за месяц доход больше.
     *
     * Больше свободного остатка источника в день перевода не переводим: иначе перевод создавал бы
     * деньги. Два поручения делят этот остаток по очереди, а не берут каждое полную сумму.
     * Переводы этой же серии в остаток не входят: сумма не может зависеть от себя. Фиксированные
     * переводы, доходы и платежи входят, потому что они уже меняют остаток на счёте.
     */
internal fun Engine.coverTransfers(obligationsByMonth: Map<YearMonth, List<Obligation>>): List<TransferMove> {
        val until = Date(profile.startDate.y + 25, 12, 31)
        val entries = profile.seriesEntries(profile.startDate, until)
            .filter {
                it.kind == OpKind.TRANSFER && it.mode == SeriesAmountMode.COVER_SHORTFALL &&
                    it.to != null && it.to != it.account
            }
            .sortedWith(compareBy({ it.date }, { it.ref }))
        if (entries.isEmpty()) return emptyList()
        val first = entries.first().date.ym
        val last = entries.last().date.ym
        val span = months.filter { it >= first && it <= last }
        val incomes = span.associateWith { computeIncomes(it) }
        val ledger = CoverLedger(profile, span, obligationsByMonth, profileTransfers, incomes) { incomeAccount(it) }
        val assigned = ArrayList<TransferMove>(entries.size)
        val out = ArrayList<TransferMove>(entries.size)
        entries.forEach { e ->
            val to = e.to ?: return@forEach
            val monthEnd = e.date.ym.last
            val low = ledger.lowest(to, e.date, monthEnd, assigned) ?: return@forEach
            val deficit = maxOf(0L, -low)
            if (deficit == 0L) return@forEach
            val free = ledger.freeOn(e.account, e.date, assigned) ?: return@forEach
            val amount = minOf(deficit, maxOf(0L, free))
            if (amount <= 0L) return@forEach
            val move = transferMoveOfRub(profile, OpId("cover:" + e.ref), e.date, e.account, to, Kop(amount))
                ?: return@forEach
            assigned += move
            out += move
        }
        return out.sortedWith(compareBy({ it.date }, { it.id.v }))
    }

    /**
     * Движения по счетам для режима «покрыть нехватку»: остатки по датам без сборки плана.
     *
     * В план ещё нельзя смотреть: сумма перевода сама входит в план. Здесь только то, что известно
     * до него: наблюдения остатков, привязанные платежи и доходы месяца, фиксированные переводы
     * и наличные со снятия. Внутри дня сначала приходят деньги, потом уходят.
     */
    internal class CoverLedger(
        private val profile: Profile,
        months: List<YearMonth>,
        obligationsByMonth: Map<YearMonth, List<Obligation>>,
        fixedTransfers: List<TransferMove>,
        incomesByMonth: Map<YearMonth, List<Income>>,
        private val incomeAccount: (String) -> AccountId?,
    ) {
        internal class Event(val date: Date, val delta: Long)

        private val accounts = profile.accounts.associateBy { it.id }
        private val flows = HashMap<AccountId, MutableList<Event>>()

        init {
            fun add(account: AccountId?, date: Date, delta: Long) {
                if (account == null || delta == 0L) return
                flows.getOrPut(account) { ArrayList() } += Event(date, delta)
            }
            months.forEach { ym ->
                obligationsByMonth[ym].orEmpty().forEach { o -> add(o.account, o.date, -o.amount.v) }
                incomesByMonth[ym].orEmpty().forEach { inc ->
                    add(incomeAccount(inc.ref), inc.date, inc.amount.v)
                }
            }
            fixedTransfers.forEach { t ->
                add(t.from, t.date, t.balanceMove(t.from).v)
                add(t.to, t.date, t.balanceMove(t.to).v)
            }
            cashCredits(profile).forEach { c -> add(c.account, c.date, c.amount.v) }
        }

        /**
         * Самый низкий остаток счёта внутри окна [from, to]. null значит «курса нет, считать нечем».
         *
         * Остаток до окна только накапливается, низким он не считается: нехватка это то, что человеку
         * нужно перевести в день перевода, а не история до него. Уже назначенные переводы ([extra])
         * входят в остаток: второе поручение видит деньги, которые забрало первое.
         */
        fun lowest(id: AccountId, from: Date, to: Date, extra: List<TransferMove>): Long? {
            val start = startOf(id, from) ?: return null
            var balance = start.money
            var low = 0L
            var inside = false
            val events = ArrayList<Event>()
            flows[id].orEmpty().forEach { e ->
                if (afterAnchor(e.date, start) && e.date <= to) events += e
            }
            extra.forEach { t ->
                val delta = t.balanceMove(id)
                if (delta.v != 0L && afterAnchor(t.date, start) && t.date <= to) events += Event(t.date, delta.v)
            }
            events.sortWith(compareBy({ it.date }, { -it.delta }))
            events.forEach { e ->
                // До дня перевода остаток только копится; низким он становится с дня перевода.
                if (!inside && e.date >= from) {
                    inside = true
                    low = balance
                }
                balance += e.delta
                if (inside && balance < low) low = balance
            }
            // Движений в окне нет: низкий остаток это остаток на начало окна.
            if (!inside) low = balance
            return low
        }

        /** Свободный остаток счёта к концу дня [day] с учётом уже назначенных переводов. */
        fun freeOn(id: AccountId, day: Date, extra: List<TransferMove>): Long? {
            val start = startOf(id, day) ?: return null
            var balance = start.money
            flows[id].orEmpty().forEach { e ->
                if (afterAnchor(e.date, start) && e.date <= day) balance += e.delta
            }
            extra.forEach { t ->
                val delta = t.balanceMove(id)
                if (delta.v != 0L && afterAnchor(t.date, start) && t.date <= day) balance += delta.v
            }
            return balance
        }

        /**
         * Движение этой даты уже в опорном остатке или ещё впереди.
         *
         * Сверка это остаток на конец дня: её движения того же дня уже посчитаны, второй раз их
         * не берём. Стартовые деньги счёта это начало дня: платёж и перевод этого дня ещё впереди,
         * поэтому первый день месяца работает как все остальные. Раньше первый день терялся.
         */
    internal fun CoverLedger.afterAnchor(date: Date, start: CoverLedger.Anchor): Boolean =
            date > start.date || (start.includesDay && date == start.date)

        /**
         * Остаток на начало дня [from]: последнее наблюдение не позже дня, а без него деньги счёта.
         * [includesDay] говорит, входит ли движение дня опоры в остаток: у сверки да, у стартовых денег нет.
         */
    internal fun CoverLedger.startOf(id: AccountId, from: Date): CoverLedger.Anchor? {
            val account = accounts[id] ?: return null
            val obs = profile.observationsOf(id).lastOrNull { it.date <= from }
            val anchor = obs?.date ?: profile.startDate
            val money = obs?.balance ?: account.balance
            val fx = rateFor(profile.rates, account.currency, anchor)
            if (fx.missing) return null
            return Anchor(fx.rub(money.v).v, anchor, includesDay = obs == null)
        }

        internal data class Anchor(val money: Long, val date: Date, val includesDay: Boolean)
    }

/**
 * Прогноз цели, которую добавляют в конец ленты: когда наберётся и сколько будет к сроку.
 *
 * Считает по остатку суммы на цели месяца ([GoalRoadMonth.left]): верхние ступени забирают своё,
 * цель в конце получает остаток. Второго расчёта денег нет, числа те же, что у дороги.
 */
fun Engine.goalEndForecast(
    need: Kop,
    saved: Kop,
    until: YearMonth? = null,
    from: YearMonth = asOf.ym,
): GoalForecast {
    val left = (need.v - saved.v).coerceAtLeast(0L)
    if (left <= 0L) {
        return GoalForecast(0, from, until?.let { Kop(minOf(saved.v, need.v)) })
    }
    val months = goalRoad.months.filter { it.ym >= from }
    var acc = 0L
    var finish: YearMonth? = null
    var atUntil: Kop? = null
    var monthCount = 0
    for (m in months) {
        if (finish == null) {
            val room = (left - acc).coerceAtLeast(0L)
            acc += minOf(m.left.v, room)
            monthCount++
            if (acc >= left) finish = m.ym
        }
        if (until != null && m.ym == until) atUntil = Kop(saved.v + acc)
    }
    if (until != null && atUntil == null) atUntil = Kop(saved.v + acc)
    return GoalForecast(monthCount, finish, atUntil)
}
