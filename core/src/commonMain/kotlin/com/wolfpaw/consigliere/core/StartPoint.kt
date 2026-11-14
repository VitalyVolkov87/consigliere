package com.wolfpaw.consigliere.core

import kotlin.math.abs

/**
 * Точка отсчёта учёта (задача №36): день, с которого приложение считает деньги. По умолчанию это день первого запуска, но её можно
 * выбрать в прошлом (например 1 января): месяцы, зарплата, платежи по кредитам считаются от неё, прошедшие плановые доходы и платежи
 * считаются случившимися, траты берутся из записей и сверок. Смена точки данных не теряет: записи и сверки остаются.
 */
object StartPoint {
    /** Точка отсчёта профиля: [Profile.planFrom], а у старых данных без неё — начало первого месяца. */
    fun of(p: Profile): Date = p.planFrom ?: p.startMonth.first

    /**
     * Счета, остаток которых вводится на точку: свои и накопления (в том числе с минусом) и кредитки с условиями ([Account.card]):
     * долг такой кредитки задаётся на точку и дальше идёт по плану. Кредитка из кредитов без условий следует за долгом кредита.
     */
    fun inputAccounts(p: Profile): List<Account> = p.accounts.filter { it.kind != Account.Kind.CARD || it.card != null }

    /**
     * Что приложение может подставить в форму остатков на [point]: точка вперёд — расчёт на эту дату ([Engine.balances], поправить можно);
     * та же точка — нынешние остатки; точка назад — ничего: сколько денег было в прошлом, приложение не знает.
     */
    fun suggested(p: Profile, point: Date): Map<String, Kop> {
        val old = of(p)
        if (point < old) return emptyMap()
        val now = if (point == old) p.accounts else Engine(p).balances(point)
        val names = inputAccounts(p).map { it.name }.toSet()
        return now.filter { it.name in names }.associate { it.name to it.balance }
    }

    /** Счета, остатки которых обязательны на [point]: при сдвиге назад — все из [inputAccounts], которых нет в [balances]; иначе никаких. */
    fun missing(p: Profile, point: Date, balances: Map<String, Kop>): List<String> =
        if (point < of(p)) inputAccounts(p).map { it.name }.filter { it !in balances } else emptyList()

    private fun monthsFrom(a: YearMonth, b: YearMonth): Int = (b.y - a.y) * 12 + b.m - a.m

    /**
     * Учёт ещё не прошёл ни одной части (задача №31): сегодня — день точки отсчёта или внутри первой части её месяца. Пока так, правка остатков
     * и первая сверка поправляют начальные остатки и резерв, а не пишут «Без категории» или доход: человек ещё вводит данные.
     */
    fun initial(e: Engine, today: Date): Boolean {
        val from = e.profile.planFrom ?: return false
        if (e.profile.demo || today < from) return false
        val first = splitMonth(from.ym, e.paydays(from.ym), 0L, from).first()
        return today <= first.end
    }

    /**
     * Остаток кредита на начало месяца [m], если на начало следующего он [after]: обратный ход одного платежа. Проценты и платёж — по условиям
     * месяца ([Loan.rateOn], [Loan.paymentOn]), тот же расчёт [payoff], что и вперёд: из найденного значения месяц приводит ровно к [after]
     * (если из-за округления точного нет — к ближайшему). Остаток 0 назад не считается: когда кредит закрыт, неизвестно, сколько платили.
     */
    private fun Loan.balanceBefore(m: YearMonth, after: Kop): Kop {
        if (after <= 0L) return 0L
        val one = copy(startsOn = null, closedOn = null, closedByUser = false, issuedOn = null)
        fun forward(x: Kop) = payoff(listOf(one.copy(balance = x)), 0, listOf(m)).first().balances[0]
        val rate = one.rateOn(m.prev().day(day)).toLong()
        val guess = divRound((after + one.paymentOn(m.day(day))) * 120_000, 120_000 + rate)
        var best = guess
        var bestGap = abs(forward(guess) - after)
        var step = 1L
        while (bestGap != 0L && step <= 6) {
            for (x in listOf(guess - step, guess + step)) {
                if (x <= 0L) continue
                val gap = abs(forward(x) - after)
                if (gap < bestGap) { best = x; bestGap = gap }
            }
            step++
        }
        return best
    }

    /** Остаток кредита без даты выдачи на начало месяца [to] (раньше [from]), если на начало месяца [from] он [balance]: назад по платежам. */
    fun loanBalanceBack(l: Loan, balance: Kop, from: YearMonth, to: YearMonth): Kop {
        var b = balance
        var m = from.prev()
        while (m >= to && b > 0L) { b = l.balanceBefore(m, b); m = m.prev() }
        return b
    }

    /**
     * Кредиты на новую точку. Кредит с датой выдачи считается по графику от выдачи ([Loan.settled]). Кредит без даты выдачи, у которого остаток
     * задан на начало прежнего месяца отсчёта: точка раньше — остаток на неё = нынешний + тело платежей (назад по графику, досрочки
     * прошлого не знаем); точка позже — по плану вперёд, с досрочкой, которая по плану прошла. Кредиты с датой открытия ([Loan.startsOn]),
     * закрытые и с нулевым остатком не меняются.
     */
    private fun loansAt(p: Profile, from: YearMonth, to: YearMonth): List<Loan> {
        val ahead = if (to > from) Engine(p, horizon = monthsFrom(from, to) + 1).loanMonths.firstOrNull { it.ym == to.prev() } else null
        return p.loans.mapIndexed { i, l ->
            when {
                l.issuedOn != null -> l.settled(to)
                l.startsOn != null || l.closedOn != null || l.balance == 0L || to == from -> l
                to < from -> l.copy(balance = loanBalanceBack(l, l.balance, from, to))
                else -> l.copy(balance = ahead?.balances?.getOrNull(i) ?: l.balance)
            }
        }
    }

    /**
     * Профиль с новой точкой отсчёта [point] (не позже [today]). Пересчитываются [Profile.planFrom], [Profile.startMonth], [Profile.balancesAt]
     * (все = точка), резерв на начало ([Profile.reserveStart] = свои деньги на эту дату), кредиты и база НДФЛ.
     *
     * Остатки счетов хранятся на точку: [balances] — введённые на неё (имя счёта → остаток со знаком; пустое поле не ноль, его в карту не кладут).
     * Точка назад: приложение не знает, сколько денег было в прошлом (траты записаны не все), поэтому остатки всех счетов из [inputAccounts]
     * обязательны, иначе ошибка ([missing]): нынешние числа нельзя записать как прошлые, доходы за период задвоятся. Точка вперёд: у счетов без числа
     * остаток на точку считается ([Engine.balances]). Кредитка, которая есть и в кредитах, без числа следует за долгом кредита на точке. Записи и сверки остаются: записи до точки помечаются «уже в остатке» (в части они не входят),
     * записи после неё — нет. Точка раньше: досрочка по плану начинается с прежнего первого месяца ([Profile.prepayFrom]). Введённое «до начала учёта» (база НДФЛ, заработок) не теряется, см. [Job.beforeAt].
     */
    fun set(p: Profile, point: Date, today: Date, balances: Map<String, Kop> = emptyMap()): Profile {
        require(point <= today) { "точка отсчёта $point позже сегодняшнего дня $today" }
        if (p.planFrom == point && balances.isEmpty()) return p
        val absent = missing(p, point, balances)
        require(absent.isEmpty()) { "точка отсчёта $point раньше прежней: введите остатки на эту дату: ${absent.joinToString()}" }
        val old = of(p)
        val auto = if (point > old) Engine(p).balances(point).associate { it.name to it.balance } else emptyMap()
        val oldStart = p.startMonth
        val start = point.ym
        val ops = p.ops.map { o ->
            when {
                o.date <= point && !o.inBalance -> o.copy(inBalance = true)
                o.date > point && o.inBalance && o.date <= p.balancesAt -> o.copy(inBalance = false)
                else -> o
            }
        }
        val loans = loansAt(p, oldStart, start)
        val accounts = p.accounts.map { a ->
            val card = if (a.kind == Account.Kind.CARD && a.card == null) loans.firstOrNull { it.name == a.name } else null
            a.copy(balance = balances[a.name] ?: card?.let { -it.balance } ?: auto[a.name] ?: a.balance)
        }
        return p.copy(
            startMonth = start, planFrom = point, balancesAt = point, ops = ops, loans = loans, accounts = accounts,
            // Назад кредиты считаются без досрочки (прошлых досрочек не знаем): досрочка по плану остаётся с прежнего начала, иначе график уйдёт от нынешнего остатка.
            prepayFrom = if (start < oldStart) maxOf(p.prepayFrom ?: oldStart, oldStart) else p.prepayFrom,
            reserveStart = accounts.filter { it.kind == Account.Kind.OWN }.sumOf { it.balance },
            jobs = p.jobs.map { j ->
                // Введённое «до начала учёта» привязывается к прежнему месяцу; пустая база — только если прежняя точка январь (там ноль настоящий).
                val base = j.yearBaseMain != 0L || j.yearBaseDistrict != 0L
                j.copy(beforeAt = j.beforeAt ?: oldStart.takeIf { base || it.m == 1 }, earningsAt = j.earningsAt ?: oldStart.takeIf { j.earningsBefore != 0L })
            },
            // Сверки позже новой точки и не позже прежней сбрасываются: остатки на точку введены заново, сверка по ним не проходила (записи остаются).
            // Дата сверки до точки при сдвиге вперёд уходит, как раньше.
            reconciledOn = p.reconciledOn.filterValues { it >= point && !(point < old && it > point && it <= p.balancesAt) },
            reconciledAt = p.reconciledAt?.takeIf { !(point < old && it > point && it <= p.balancesAt) },
            pastMonths = maxOf(0, monthsFrom(start, today.ym)),
        )
    }
}
