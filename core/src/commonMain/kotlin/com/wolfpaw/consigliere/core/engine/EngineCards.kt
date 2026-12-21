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
import com.wolfpaw.consigliere.core.debt.purchaseDeadline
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
 * Карты: долг, график, кэшбэк и погашения. Вынесено из [Engine] волной 314.
 * Публичные методы cardOwnOn, cardPayments, cardMoneyOn, cardInterest, cardDebtOn
 * остались в движке обёртками и зовут эти функции.
 */
    /**
     * Сумма из плана в валюте счёта: платежи, взносы и разовые операции заданы в рублях, а долг карты
     * и остаток счёта живут в валюте счёта. Курс берётся на день платежа.
     */
internal fun Engine.inAccount(account: Account, amount: Kop, on: Date): Kop {
        val fx = rateFor(profile.rates, account.currencyOn(on), on)
        // Курса нет вовсе: счёт не входит в суммы (FIN-RATE), и погашение в рублях не превращается
        // в валюту счёта один к одному.
        return if (fx.missing) Kop(0) else fx.minor(amount)
    }

    /**
     * Последнее наблюдение долга карты позже точки отсчёта: с него долг берётся из сверки.
     * Сверка не пересчитывает прошлое, а меняет долг и график с дня наблюдения.
     */
internal fun Engine.observedDebt(acc: Account): Observation? =
        profile.observationsOf(acc.id).lastOrNull { it.date > profile.startDate }

    /**
     * Снятия наличных по карте: дата, тело и комиссия. Долг растёт на выданное и комиссию,
     * оба числа лежат в записи ([Op.fee]), поэтому правка условий снятия позже прошлое не переписывает.
     * Запись с датой раньше точки отсчёта не учитывается: меняем сейчас, а не историю.
     *
     * Перевод с карты считается получением наличных (решение 25.11): получатель получает полную сумму,
     * а долг карты растёт на сумму и комиссию. Трата в магазине снятием не считается: у неё другой вид записи.
     */
internal fun Engine.cashAdvances(acc: Account): List<CashDraw> {
        val fromCard = profileTransfers.filter { it.from == acc.id }.map { it.id }.toSet()
        return profile.ops
            .filter { it.account == acc.id && it.date >= profile.startDate && it.amount.v != 0L }
            .filter { it.kind == OpKind.CARD_CASH || (it.kind == OpKind.TRANSFER && it.id in fromCard) }
            .map { CashDraw(it.date, Kop(kotlin.math.abs(it.amount.v)), it.fee) }
            .sortedBy { it.date }
    }





    /** Дни полного погашения карты: долг закрывается целиком, сумма не задана (`B-260`). */
internal fun Engine.fullPayDates(acc: Account): List<Date> = cardPays
        .filter { it.kind == OneOffKind.CARD_PAY && it.card == acc.id && it.full }
        .map { it.date }
        .distinct()

    /**
     * Сколько стоит полное погашение в день [date]: весь долг этого дня вместе с процентами.
     *
     * Сумма берётся из строки закрытия графика, а не хранится числом: новая трата до дня платежа
     * попадает в долг, и сумма вырастает сама. Второго расчёта нет.
     */
    internal fun Engine.fullPayAmount(acc: Account, date: Date): Kop =
        // Горизонт на месяц вперёд: строка закрытия встаёт в ближайший день платежа после неё.
        cardRowsFor(acc, date.plusMonths(1)).lastOrNull { it.date == date }?.payment ?: Kop(0)

    /**
     * Погашения карты с заданной суммой плюс переводы на карту и кэшбэк: без полных, у тех сумма
     * известна только в своём дне.
     */
internal fun Engine.fixedCardPayoffs(acc: Account): List<Pair<Date, Kop>> = buildList {
        cardPays
            .filter { it.kind == OneOffKind.CARD_PAY && it.card == acc.id && it.amount.v > 0L && !it.full }
            .forEach { add(it.date to inAccount(acc, it.amount, it.date)) }
        // Перевод на карту это погашение: долг уменьшается в свою дату, как при наблюдении долга сверкой.
        profileTransfers
            .filter { it.toCard && it.to == acc.id && it.creditedMinor.v > 0L && it.date >= profile.startDate }
            .forEach { add(it.date to it.creditedMinor) }
        // Кэшбэк кредитной карты гасит её долг в свой день (`B-108`).
        cashbackPayoffs[acc.id].orEmpty().forEach { add(it) }
    }.sortedBy { it.first }

    /** Все погашения карты в валюте карты: заданные суммы, полные по расчёту дня, и переводы с кэшбэком. */
internal fun Engine.cardPayoffs(acc: Account): List<Pair<Date, Kop>> = buildList {
        addAll(fixedCardPayoffs(acc))
        fullPayDates(acc).forEach { d ->
            val amount = fullPayAmount(acc, d)
            if (amount.v > 0L) add(d to amount)
        }
    }.sortedBy { it.first }





    /** Покупки одной карты; у карты без записей пусто. */
internal fun Engine.cardPurchases(acc: Account): List<CardPurchase> = cardBuys[acc.id].orEmpty()

    /**
     * График карты с учётом сверки и снятий наличных: до точки сверки всё как было, с этой точки долг
     * берётся из наблюдения. Льгота при этом не начинается заново: она отсчитана от начала расчёта.
     * Снятия едут в график одним списком: их тело идёт под ставку снятия, комиссия под обычную.
     * Записанные покупки идут туда же и растят долг в свой день.
     */
internal fun Engine.cardRowsFor(acc: Account, until: Date, extraClosing: Date? = null): List<CardRow> {
        val card = acc.card ?: return emptyList()
        val extras = fixedCardPayoffs(acc)
        // Пробный день закрытия нужен, чтобы показать сумму полного погашения до его записи (B-675).
        val closings = (fullPayDates(acc) + listOfNotNull(extraClosing)).distinct().sorted()
        val draws = cashAdvances(acc)
        val buys = cardPurchases(acc)
        val cuts = profile.observationsOf(acc.id)
            .filter { it.date > profile.startDate }
            .map { CardCut(it.date, it.debt) }
            .sortedBy { it.date }
        if (cuts.isEmpty()) {
            return cardSchedule(
                card, acc.debt, profile.startDate, until, extras,
                cash = draws, purchases = buys, closings = closings,
            )
        }

        val rows = ArrayList<CardRow>()
        var from = profile.startDate
        var debt = acc.debt
        var cashOpen = Kop(0)
        var buyOpen = Kop(0)
        cuts.forEach { cut ->
            if (cut.date > from) {
                val edge = cut.date.plusDays(-1)
                rows += cardSchedule(
                    card, debt, from, edge, extras,
                    graceFrom = profile.startDate, cash = draws, cashOpen = cashOpen,
                    purchases = buys, purchaseOpen = buyOpen, closings = closings,
                )
            }
            debt = cut.observed
            // Сверка называет долг, но не его состав: долг снятия не больше долга и не больше роста
            // от снятий, а растёт он на сумму и комиссию (B-02).
            // Снятия самого дня сверки график добавляет поверх названного долга, поэтому здесь они не в счёте.
            val bodies = draws
                .filter { it.date < cut.date && card.cashRateOn(it.date).v > 0 }
                .sumOf { it.rise.v }
            cashOpen = Kop(minOf(debt.v, bodies))
            // Покупки до сверки тоже уже в названном долге. Они гасятся после долга из выписки и до снятия,
            // и на день сверки от них осталось не больше, чем долг сверх снятия.
            val bought = buys.filter { it.date < cut.date }.sumOf { it.amount.v }
            buyOpen = Kop(minOf((debt.v - cashOpen.v).coerceAtLeast(0L), bought))
            from = cut.date
        }
        rows += cardSchedule(
            card, debt, from, until, extras,
            graceFrom = profile.startDate, cash = draws, cashOpen = cashOpen,
            purchases = buys, purchaseOpen = buyOpen, closings = closings,
        )
        return rows
    }



    /** Карта участвует в расчёте: у неё есть долг, наблюдение сверки, снятие наличных, покупка или погашение. */
internal fun Engine.cardHasMoney(acc: Account): Boolean =
        acc.debt.v > 0L || observedDebt(acc) != null || cashAdvances(acc).isNotEmpty() ||
            fixedCardPayoffs(acc).isNotEmpty() || fullPayDates(acc).isNotEmpty() ||
            cardPurchases(acc).isNotEmpty()

    /**
     * Свои деньги на карте на дату [d], в валюте карты: остаток счёта плюс переплата погашений.
     *
     * Переплата это не кредит (решение 25.11): погашение больше долга не сгорает, а ложится сюда,
     * поэтому свои деньги карты могут быть больше нуля. Один расчёт: переплату даёт тот же график карты,
     * что и долг, второго расчёта нет.
     *
     * Сверка называет свои деньги карты заново: переплата до её дня уже в названном остатке и второй раз
     * не прибавляется. Иначе карта показала бы вдвое больше, чем в банке.
     */
internal fun Engine.cardOwnOnCalc(account: Account, d: Date): Kop {
        val seen = profile.observationsOf(account.id).lastOrNull { it.date <= d }
        val extra = cardRows[account.id].orEmpty()
            .filter { it.date <= d && (seen == null || it.date > seen.date) }
            .sumOf { it.overpaid.v }
        return Kop((seen?.balance ?: account.balance).v + extra)
    }

    /**
     * Строки графика карты: платёж, проценты в нём и долг после платежа, как их посчитал график (`B-66`).
     * Наружу выходит тот же расчёт, что даёт [cardDebtOn] и [cardInterest]: второго счёта карты нет.
     * Экран показывает их историей платежей в договоре карты; карта без долга, снятий и погашений
     * строк не имеет.
     */
internal fun Engine.cardPaymentsCalc(id: AccountId): List<CardRow> = cardRows[id].orEmpty()

    /**
     * Деньги карты на дату: долг, свои деньги и лимит. Доступное к трате считается в одном месте
     * ([CardMoney.available]): кредит плюс свои деньги.
     */
internal fun Engine.cardMoneyOnCalc(account: Account, d: Date): CardMoney =
        CardMoney(debt = cardDebtOn(account, d), own = cardOwnOn(account, d), limit = account.limitOn(d)).netted()

    /**
     * Сколько своих денег на картах прибавилось за месяц: переплата погашений, которая не сгорает.
     *
     * Решение владельца 28.11 (B-01): переплата это свои деньги, и в деньгах на конец месяца она есть.
     * Платёж списывается из свободных денег целиком, а его излишек остаётся на карте, поэтому без этой
     * прибавки деньги месяца теряли бы переплату. Берётся тот же график карты, что считает долг
     * и свои деньги ([cardOwnOn]): второго расчёта нет.
     */
internal fun Engine.cardOwnGain(ym: YearMonth): Kop = Kop(ownGains(ym).sumOf { it.amount.v })

    /**
     * Свои деньги сверх долга по дням месяца: одна строка графика карты даёт одну дату.
     *
     * Сумма этих строк и есть [cardOwnGain]: второго счёта тех же денег нет.
     */
internal fun Engine.ownGains(ym: YearMonth): List<OwnGain> = cardRows.entries.flatMap { (id, rows) ->
        val card = profile.accounts.firstOrNull { it.id == id } ?: return@flatMap emptyList()
        rows.asSequence()
            .filter { it.date.ym == ym && it.overpaid.v != 0L }
            .map { OwnGain(it.date, rubIn(card, it.overpaid, it.date)) }
            .toList()
    }

    /**
     * Платёж карты, который входит в план: весь платёж минус основной долг записанных покупок.
     *
     * Эти покупки уже уменьшили деньги на жизнь в свой день, поэтому второй раз план их не тратит
     * (решение владельца 28.11, `B-63`, ответ А). Проценты и долг из выписки в плане остаются.
     * Одно число на все вопросы о платеже в план: обязательства месяца, потолок досрочки и сверка.
     */
internal fun Engine.cardPlanPayment(row: CardRow): Kop = row.payment - row.purchasePaid

    /** Проценты по всем картам за месяц в рублях: нужны графику долга рядом с суммой долга. */
internal fun Engine.cardInterestCalc(ym: YearMonth): Kop = Kop(
        cardRows.entries.sumOf { (id, rows) ->
            val card = profile.accounts.firstOrNull { it.id == id }
            if (card == null) 0L
            else rows.filter { it.date.ym == ym }.sumOf { rubIn(card, it.interest, it.date).v }
        },
    )

    /**
     * Долг карты на дату: начальный минус погашенный основной долг, плюс непогашенные проценты
     * и проценты по снятию, накопленные после последней строки графика.
     *
     * График пишет строку только в день платежа, поэтому погашения между строками вычитаются
     * отдельно: иначе внесённые 10 000 в середине месяца десять дней не видны, а потом вычитаются
     * вместе с плановым платежом. Погашением считается и разовая операция, и запись перевода на карту.
     *
     * Непокрытые проценты входят в долг, но не в тело: если банк требует меньше начисленных процентов,
     * тело не растёт, а долг всё равно больше на эту разницу (FIN-CARD-DEBT). Проценты по снятию, накопленные
     * после последней строки, тоже входят в долг: иначе он отставал бы от банка между платежами.
     */
internal fun Engine.cardDebtOnCalc(account: Account, d: Date): Kop {
        val rows = cardRows[account.id] ?: return account.debt
        val card = account.card ?: return account.debt
        val cut = observedDebt(account)
        val last = rows.lastOrNull { it.date <= d }
        val paid = cardPayoffs(account)
            .filter { it.first <= d && (last == null || it.first > last.date) }
            .sumOf { it.second.v }
        // С какого дня известен [base]: с этой даты считаются движения, которых в графике ещё нет.
        var base = account.debt.v
        var anchor = profile.startDate
        var body = 0L
        var other = account.debt.v
        when {
            // После сверки долг отсчитывается от введённого числа, даже если платёж был раньше наблюдения.
            last != null && (cut == null || last.date >= cut.date) -> {
                base = last.debtAfter.v + last.uncovered.v
                anchor = last.date
                body = last.cashBody.v
                other = (last.debtAfter.v - body).coerceAtLeast(0L)
            }
            cut != null && d >= cut.date -> {
                base = cut.debt.v
                anchor = cut.date
                val bodies = cashAdvances(account)
                    .filter { it.date < cut.date && card.cashRateOn(it.date).v > 0 }
                    .sumOf { it.rise.v }
                body = minOf(cut.debt.v, bodies)
                other = (cut.debt.v - body).coerceAtLeast(0L)
            }
            last != null -> {
                base = last.debtAfter.v + last.uncovered.v
                anchor = last.date
                body = last.cashBody.v
                other = (last.debtAfter.v - body).coerceAtLeast(0L)
            }
        }
        // Снятие наличных между строками графика: долг растёт в свою дату, а строка платежа будет позже.
        // В день начала расчёта снятие ещё не сидит в начальном долге, поэтому он входит, а в день строки уже сидит.
        val cash = cashAdvances(account)
            .filter { it.date <= d && (it.date > anchor || (anchor == profile.startDate && it.date == anchor)) }
            .sumOf { it.rise.v }
        // Записанные покупки растут так же и в тот же день: строка платежа будет позже (`B-05`).
        val bought = cardPurchases(account)
            .filter { it.date <= d && (it.date > anchor || (anchor == profile.startDate && it.date == anchor)) }
            .sumOf { it.amount.v }
        val tail = tailInterest(card, account, anchor, body, other, d)
        return Kop((base + cash + bought + tail.v - paid).coerceAtLeast(0L))
    }

    /**
     * Проценты между последней строкой графика и днём [d] (`B-446`): на обычный долг [other] по ставке
     * карты [CardTerms.rateBp] на день и на тело снятия [body] по ставке снятия [CardTerms.cashRateBp].
     *
     * Дни считаются как в графике: день движения входит, день расчёта нет. Ставка одна на отрезок,
     * округление одно на отрезок; формула и делитель те же, что в графике ([cashInterestOf]), поэтому
     * это чтение, а не второй расчёт. Долг растёт в свои дни снятиями и записанными покупками,
     * а погашения уменьшают его в свои даты: сначала обычный долг, потом тело снятия.
     *
     * Льгота: пока она идёт, процентов на обычный долг нет, счёт дней начинается с её конца.
     * Тело снятия в льготу тоже не приносит процентов: его открывает отдельное событие графика.
     */
internal fun Engine.tailInterest(
        card: CardTerms,
        account: Account,
        anchor: Date,
        body: Long,
        other: Long,
        d: Date,
    ): Kop {
        if (d <= anchor) return Kop(0)
        val rate = card.rateOn(d).v
        val cashRate = card.cashRateOn(d).v
        if (rate <= 0 && cashRate <= 0) return Kop(0)
        // open это всё тело снятия в долге, accruing из него то, на что уже идут проценты.
        var open = body
        var accruing = body
        var rest = other
        var at = anchor
        val cashNum = HashMap<Int, Long>()
        val restNum = HashMap<Int, Long>()
        // Льгота не даёт процентов на обычный долг: счёт дней открывается с её конца.
        val graceEnd = cardGraceEnd(card, profile.startDate)?.epochDay
        // Числитель копится по длине года: соседние годы одной длины идут вместе (365 или 366, `B-487`).
        fun addDays(target: HashMap<Int, Long>, from: Date, to: Date, perDay: Long, after: Long?) {
            if (perDay == 0L) return
            var day = from
            while (day < to) {
                if (after == null || day.epochDay >= after) {
                    val length = if (Date.isLeap(day.y)) 366 else 365
                    target[length] = (target[length] ?: 0L) + perDay
                }
                day = day.plusDays(1)
            }
        }
        // Снятие в льготу сначала только сидит в долге, а счёт дней открывает отдельным событием.
        // Покупка со сроком льготы не приносит процентов до срока (`B-718`): её тело ждёт в отдельной
        // корзине и переходит в процентный долг только в свой срок, если к тому дню не погашено.
        class TailMove(
            val date: Date,
            val amount: Long,
            val kind: CashMoveKind,
            val deadline: Date? = null,
            val release: Boolean = false,
        )
        class GraceBucket(var amount: Long, val deadline: Date)
        val buckets = ArrayList<GraceBucket>()
        val moves = ArrayList<TailMove>()
        val firstDay = anchor == profile.startDate
        cashAdvances(account)
            .filter {
                it.date <= d && (it.date > anchor || (firstDay && it.date == anchor)) && card.cashRateOn(it.date).v > 0
            }
            .forEach { draw ->
                val start = cashAccrualFrom(card, profile.startDate, draw.date)
                val inGrace = start > draw.date
                moves += TailMove(draw.date, draw.rise.v, if (inGrace) CashMoveKind.GRACE_DRAW else CashMoveKind.DRAW)
                if (inGrace && start <= d) moves += TailMove(start, 0L, CashMoveKind.START)
            }
        cardPurchases(account)
            .filter { it.date <= d && (it.date > anchor || (firstDay && it.date == anchor)) }
            .forEach { buy ->
                val deadline = purchaseDeadline(card, buy.date)
                moves += TailMove(buy.date, buy.amount.v, CashMoveKind.BUY, deadline)
                if (deadline != null && deadline > buy.date && deadline <= d) {
                    moves += TailMove(deadline, 0L, CashMoveKind.BUY, deadline, release = true)
                }
            }
        cardPayoffs(account).filter { it.first > anchor && it.first <= d }
            .forEach { (date, sum) -> moves += TailMove(date, sum.v, CashMoveKind.PAY) }
        moves.sortWith(compareBy({ it.date }, { it.kind == CashMoveKind.PAY }))
        moves.forEach { move ->
            addDays(restNum, at, move.date, rest * rate, graceEnd)
            addDays(cashNum, at, move.date, accruing * cashRate, null)
            at = move.date
            if (move.release) {
                val it = buckets.iterator()
                while (it.hasNext()) {
                    val bucket = it.next()
                    if (bucket.deadline <= move.date) {
                        rest += bucket.amount
                        it.remove()
                    }
                }
            } else when (move.kind) {
                CashMoveKind.DRAW -> {
                    open += move.amount
                    accruing += move.amount
                }
                CashMoveKind.GRACE_DRAW -> {
                    open += move.amount
                }
                CashMoveKind.BUY -> {
                    val deadline = move.deadline
                    if (deadline != null && deadline > move.date) {
                        buckets += GraceBucket(move.amount, deadline)
                    } else {
                        rest += move.amount
                    }
                }
                CashMoveKind.START -> accruing = open
                CashMoveKind.PAY -> {
                    var left = move.amount
                    val toOther = minOf(left, rest)
                    rest -= toOther
                    left -= toOther
                    if (left > 0L) {
                        buckets.sortBy { it.deadline }
                        val it = buckets.iterator()
                        while (it.hasNext() && left > 0L) {
                            val bucket = it.next()
                            val x = minOf(left, bucket.amount)
                            bucket.amount -= x
                            left -= x
                            if (bucket.amount <= 0L) it.remove()
                        }
                    }
                    if (left > 0L) {
                        val free = open - accruing
                        val fromFree = minOf(left, free)
                        open = (open - left).coerceAtLeast(0L)
                        accruing = (accruing - (left - fromFree)).coerceAtLeast(0L)
                    }
                }
            }
        }
        addDays(restNum, at, d, rest * rate, graceEnd)
        addDays(cashNum, at, d, accruing * cashRate, null)
        return cashInterestOf(restNum) + cashInterestOf(cashNum)
    }

    /**
     * Минимальные платежи по кредитным картам. Долг карты это обязательство, а не пожелание:
     * он уменьшает свободные деньги и входит в план (FIN-CARD-DEBT, `docs/spec/money-core.md`).
     *
     * Из платежа в план не входит только основной долг записанных покупок ([cardPlanPayment]): эти деньги
     * ушли на жизнь в день покупки (решение владельца 28.11, `B-63`, ответ А). Проценты и долг из выписки
     * банка в плане остаются: проценты это новый расход, а не повтор.
     *
     * Проценты за снятие стоят отдельной строкой `card-cash:`: человек видит, что это плата за наличные,
     * а не за покупки. Сумма двух строк равна платежу графика без основного долга покупок, поэтому
     * план не меняется.
     */
internal fun Engine.cardObligations(ym: YearMonth): List<Obligation> {
        if (cardRows.isEmpty()) return emptyList()
        return buildList {
            cardRows.forEach { (id, rows) ->
                val account = profile.accounts.firstOrNull { it.id == id } ?: return@forEach
                // День полного погашения несёт разовая операция: она и есть движение денег со счёта-источника.
                // Строка графика в этот день это тот же платёж, и вторым обязательством он не становится.
                val closeDays = fullPayDates(account).toSet()
                rows.filter { it.date.ym == ym && it.date !in closeDays && cardPlanPayment(it).v > 0L }.forEach { row ->
                    val amount = rubIn(account, cardPlanPayment(row), row.date)
                    val cash = Kop(minOf(amount.v, rubIn(account, row.cashInterest, row.date).v))
                    val rest = amount - cash
                    if (rest.v > 0L) add(Obligation(row.date, "Кредитка: ${account.name}", rest, "card:${id.v}", id))
                    if (cash.v > 0L) {
                        add(Obligation(row.date, "Проценты за наличные: ${account.name}", cash, "card-cash:${id.v}", id))
                    }
                }
            }
        }
    }

    /** Пробный график карт на длинном горизонте: по нему видно, когда долг закроется. */
internal fun Engine.probeCards(horizon: Date): List<CardRow> = profile.accounts
        .filter { it.kind == Account.Kind.CREDIT_CARD && it.card != null && cardHasMoney(it) }
        .flatMap { acc -> cardRowsFor(acc, horizon) }

    /**
     * Разовые операции месяца как обязательства: крупная трата, досрочка, погашение карты.
     * Это план, а не запись человека: деньги уменьшаются, но расход на жизнь не растёт (FIN-ONE-OFF).
     */
internal fun Engine.oneOffObligations(ym: YearMonth): List<Obligation> = cardPays
        // Досрочки сюда не входят: их считает график кредитов (`prepay:` строки), иначе деньги
        // ушли бы дважды. Здесь остаются крупные траты и погашения карт.
        .filter { it.date.ym == ym && (it.kind == OneOffKind.SPEND || it.kind == OneOffKind.CARD_PAY) }
        // Два поручения закрыть одну карту в один день это одно движение денег: сумму закрытия
        // второй раз не списываем, иначе план показывал бы двойной расход (ревью 02.12, пункт про B-260).
        .distinctBy { o ->
            if (o.full && o.kind == OneOffKind.CARD_PAY) "full:" + o.card?.v + ":" + o.date.epochDay
            else "one:" + o.id.v
        }
        .mapNotNull { o ->
            val account = o.account
                ?: o.loan?.let { id -> profile.loans.firstOrNull { it.id == id }?.account }
            // Полное погашение карты стоит столько, сколько долг в свой день (`B-260`).
            val amount = if (o.full && o.kind == OneOffKind.CARD_PAY) {
                val card = profile.accounts.firstOrNull { it.id == o.card }
                if (card == null) Kop(0) else fullPayAmount(card, o.date)
            } else {
                o.amount
            }
            if (amount.v <= 0L) null else Obligation(o.date, o.obligationTitle(), amount, "oneoff:${o.id}", account)
        }


/** Кредитка, у которой льготный период кончается скоро: сколько внести и к какой дате (B-610). */
data class CardGraceDue(
    val account: AccountId,
    val name: String,
    val date: Date,
    val amount: Kop,
    val daysLeft: Long,
)

/**
 * Предупреждение о конце льготного периода кредитки (решение владельца 18.12, `B-610`):
 * за 14 дней до даты окончания льготы показывается, сколько внести, чтобы не начислили проценты.
 *
 * Срок считается от покупок, а не от начала расчёта: у каждой покупки свой срок льготы, и сумма
 * к нему это тела покупок, чья льгота кончается в этот срок. Долг из выписки без записанных покупок
 * держит льготу от начала расчёта, как раньше.
 */
fun Engine.cardGraceDue(): List<CardGraceDue> =
    profile.accounts.mapNotNull { acc ->
        if (acc.kind != Account.Kind.CREDIT_CARD) return@mapNotNull null
        val card = acc.card ?: return@mapNotNull null
        val buys = cardPurchases(acc)
        val end: Date
        val amount: Kop
        if (buys.isNotEmpty()) {
            // Ближайший срок льготы среди покупок; всё кончилось - предупреждать не о чем.
            val deadline = buys.mapNotNull { purchaseDeadline(card, it.date) }
                .filter { it >= asOf }
                .minOrNull()
                ?: return@mapNotNull null
            end = deadline
            // Просим остаток покупок этого срока, а не исходную сумму (`B-720`): погашения уже
            // уменьшили долг, и после полного погашения предупреждать не о чем.
            val purchaseDue = buys.filter { purchaseDeadline(card, it.date) == deadline }.sumOf { it.amount.v }
            amount = Kop(minOf(purchaseDue, cardDebtOn(acc, asOf).v))
        } else {
            end = cardGraceEnd(card, profile.startDate) ?: return@mapNotNull null
            amount = cardDebtOn(acc, end)
        }
        val days = end.epochDay - asOf.epochDay
        if (days !in 0..14) return@mapNotNull null
        if (amount.v <= 0L) return@mapNotNull null
        CardGraceDue(acc.id, acc.name, end, amount, days)
    }.sortedBy { it.date }
