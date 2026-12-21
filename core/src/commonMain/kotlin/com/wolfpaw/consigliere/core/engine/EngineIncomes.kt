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
 * Доходы и вычет: всё, что месяц приносит деньгами, кроме обязательств.
 *
 * Вынесено из [Engine] волной 312: движок остаётся одним, расчётные блоки живут рядом.
 * Функции внутренние: снаружи движка доступ остаётся прежним, через публичные методы Engine.
 */
internal fun Engine.computeDeductionYears(): List<DeductionYear> {
        val d = profile.deduction
        if (!d.enabled) return emptyList()
        // Вычет дают только отмеченные ипотеки: отметка на кредите, а не догадка по названию.
        val mortgages = profile.loans.filter { it.mortgage }
        if (mortgages.isEmpty()) return emptyList()
        val first = months.first()
        val last = months.last()
        var year = if (first.m == 1) first.y else first.y + 1
        if (year > last.y) return emptyList()
        val sched = loanSchedule(profile.loans, months, prepay)
        var left = Kop((DeductionRule.RETURN_CAP.v - d.used.v).coerceAtLeast(0L))
        val out = ArrayList<DeductionYear>()
        while (year <= last.y) {
            val interest = Kop(
                sched.filter { it.ym.y == year }
                    .sumOf { m -> mortgages.sumOf { m.interestOf(it.id).v } },
            )
            val ndfl = ndflOfYear(year)
            val refund = deductionRefund(interest, ndfl, left)
            // После закрытия ипотеки ни процентов, ни возврата нет: годы за ней не считаем.
            // Иначе двадцатилетний горизонт (`B-112`) дал бы двадцать строк «0 ₽».
            if (interest.v == 0L && refund.v == 0L) break
            out += DeductionYear(year, interest, ndfl, refund, deductionLimit(interest, ndfl, left))
            left = Kop((left.v - refund.v).coerceAtLeast(0L))
            year++
        }
        return out
    }

    /**
     * НДФЛ, удержанный за год: по всем работам плюс доплата при нескольких работодателях.
     * Доплата это тот же налог года, просто заплаченный самим человеком по декларации.
     */
internal fun Engine.ndflOfYear(year: Int): Kop =
        Kop(profile.jobs.sumOf { book.yearTax(it, year).withheld.v } + (book.topup(year)?.amount?.v ?: 0L))

    /**
     * Возврат вычета за прошлый год в выбранном месяце: одна строка «Вычет по ипотеке за 2026 год»
     * пятнадцатого числа. Месяц и включение решает владелец (решение 28.11).
     */
internal fun Engine.deductionIncomes(ym: YearMonth): List<Income> {
        val d = profile.deduction
        if (!d.enabled || ym.m != d.month) return emptyList()
        val year = ym.y - 1
        val row = deductionYears.firstOrNull { it.year == year } ?: return emptyList()
        if (row.refund.v <= 0L) return emptyList()
        return listOf(
            Income(ym.day(DeductionRule.DAY), "Вычет по ипотеке за $year год", row.refund, Engine.DEDUCTION_REF + year),
        )
    }

internal fun Engine.computeIncomes(ym: YearMonth): List<Income> {
        if (ym < profile.startMonth) return emptyList()
        val raw = rawIncomes(ym).map { i ->
                facts[i.ref to i.date]?.let { i.copy(amount = it.amount, date = it.movedTo ?: i.date) } ?: i
            }
        // Факт мог сдвинуть день в соседний месяц (B-708): строка приходит из своего прежнего месяца.
        val movedIn = facts.values.mapNotNull { f ->
            val to = f.movedTo ?: return@mapNotNull null
            if (to.ym != ym || f.date.ym == ym) return@mapNotNull null
            rawIncomes(f.date.ym).firstOrNull { it.ref == f.ref && it.date == f.date }
                ?.copy(amount = f.amount, date = to)
        }
        // В этом месяце строки, сдвинутой в соседний, уже нет.
        return (raw + movedIn).filter { it.date.ym == ym }.sortedBy { it.date }
    }

    /** Доходы месяца до применения фактов. */
internal fun Engine.rawIncomes(ym: YearMonth): List<Income> =
        (book.incomes(ym) + sourceIncomes(ym) + pensionIncomes(ym) + seriesIncomes(ym) +
            oneOffIncomes(ym) + interestIncomes(ym) + deductionIncomes(ym) + cashbackIncomes(ym))
            .filter { it.date >= profile.startDate }

    /**
     * Доходы сверх работы: подработка, аренда, пособие. Приходят в свой день месяца уже без налога:
     * ставка налога хранится у источника (НПД 4 процента, НДФЛ 13 процентов). Имя по умолчанию берётся
     * из вида: аренду, заведённую без названия, видно как «Аренда», а не как «Доход».
     *
     * Сумма одна: примерная сумма в месяц, одна выплата в свой день. У файла, записанного до 12.12,
     * сумма бывала разной, и в план идёт выбранная оценка диапазона ([IncomeSource.planned]):
     * 8 000 - 15 000 со средней дают 11 500. Прошлое не пересчитывается.
     */
internal fun Engine.sourceIncomes(ym: YearMonth): List<Income> = profile.incomes
        .filter { it.active(ym) && it.plannedOn(ym).v > 0L }
        .map { Income(ym.day(it.dayOn(ym)), it.name.ifBlank { it.kind.label }, it.plannedOn(ym), "income:${it.id.v}") }

    /**
     * Пенсии месяца (4.16): каждая приходит в свой день, сумма растёт индексациями с их дат.
     *
     * Пенсия отдельная сущность, а не вид дохода: НДФЛ с неё не удерживается, поэтому отдельного
     * обязательства «налог с пенсии» не появляется. В доходы месяца она входит ровно один раз.
     */
internal fun Engine.pensionIncomes(ym: YearMonth): List<Income> = profile.pensions.mapNotNull { p ->
        val date = p.paydayIn(ym) ?: return@mapNotNull null
        val amount = p.amountOn(date)
        if (amount.v <= 0L) null else Income(date, "Пенсия · ${p.kind.label}", amount, "pension:${p.id.v}")
    }

        /**
     * Счёт, на который приходит доход: свой у работы, источника дохода, пенсии и у возврата вычета
     * (`B-115`, `B-103`). Доход без привязки падает на «Наличные» (`B-314`): в общую сумму он больше
     * не уходит, иначе в сверке один и тот же доход был бы и нигде, и везде.
     */
internal fun Engine.incomeAccount(ref: String, on: Date? = null): AccountId? = when {
        // Проценты на остаток приходят на свой счёт: оценка остатка его видит (`B-35`).
        ref.startsWith(Engine.INTEREST_REF) ->
            AccountId(ref.removePrefix(Engine.INTEREST_REF).substringBeforeLast(':'))

        // Кэшбэк тоже приходит на карту, по которой он начислен (`B-55`).
        ref.startsWith(Engine.CASHBACK_REF) ->
            AccountId(ref.removePrefix(Engine.CASHBACK_REF).substringBeforeLast(':'))

        // Возврат вычета идёт на свой счёт вычета (решение владельца 29.11, `B-103`).
        ref.startsWith(Engine.DEDUCTION_REF) -> profile.deduction.account ?: cashAccount

        // Разовый доход приходит на указанный счёт, а без него на «Наличные» (ревью 20.12, B-686).
        ref.startsWith("oneoff:") ->
            profile.oneOffs.firstOrNull { "oneoff:${it.id}" == ref && it.kind == OneOffKind.INCOME }?.to
                ?: cashAccount

        // Доход серии приходит на её счёт (B-725): ссылка помнит серию и исходную дату вхождения.
        ref.startsWith("series:") -> series.firstOrNull { it.ref == ref }?.account

        // Зарплата, аванс, премия, отпускные и больничный приходят на счёт работы (`B-115`).
        else -> jobAccountOf(ref)
            ?: profile.incomes.firstOrNull { "income:${it.id.v}" == ref }?.let { s ->
                if (on != null) s.accountOn(on.ym) else s.account
            }
            ?: profile.pensions.firstOrNull { "pension:${it.id.v}" == ref }?.account
            ?: cashAccount
    }

    /** Счёт работы по ссылке её выплаты: `salary:`, `advance:`, `bonus:`, `vacation:` или `sick:`. */
internal fun Engine.jobAccountOf(ref: String): AccountId? {
        val prefix = Engine.JOB_REFS.firstOrNull { ref.startsWith(it) } ?: return null
        val id = ref.removePrefix(prefix).substringBefore(':')
        return profile.jobs.firstOrNull { it.id.v == id }?.account
    }

    /**
     * Налог с доходов сверх работы: приходит отдельной строкой 28-го числа следующего месяца,
     * как НПД. Доход показывается полной суммой, налог уходит из денег отдельно (4.15).
     *
     * Налог считается с той же суммы, что идёт в план: у старого дохода с диапазоном 8 000 - 15 000
     * и средней это 460 с 11 500, а не 320 с нижней границы.
     */
internal fun Engine.sourceTaxes(ym: YearMonth): List<Obligation> {
        val previous = ym.prev()
        return profile.incomes
            .filter { it.active(previous) && it.plannedOn(previous).v > 0L && it.taxOn(previous).v > 0 }
            .map { s ->
                val tax = Kop(s.plannedOn(previous).v - s.netOn(previous).v)
                Obligation(ym.day(28), "Налог: ${s.name.ifBlank { "доход" }}", tax, "tax:${s.id.v}:$previous")
            }
            .filter { it.amount.v > 0L }
    }

        /** Вхождения серии в месяце: сетка считается версиями, а перенос показывается видимой датой. */
internal fun Engine.seriesIn(ym: YearMonth): List<SeriesEntry> =
        series.filter { it.date.ym == ym }

    /**
     * Доходы серий: подработка по расписанию, аренда, регулярный возврат.
     * Это настоящий доход месяца, поэтому он двигает деньги. Вхождение траты деньги не двигает.
     */
internal fun Engine.seriesIncomes(ym: YearMonth): List<Income> = seriesIn(ym)
        .filter { it.kind == OpKind.INCOME && it.amount.v > 0L }
        .map { Income(it.date, it.note.ifBlank { "Повторяющийся доход" }, it.amount, it.ref) }

    /** Разовые доходы месяца: подарок, продажа, премия не по расписанию. */
internal fun Engine.oneOffIncomes(ym: YearMonth): List<Income> = profile.oneOffs
        .filter { it.kind == OneOffKind.INCOME && it.date.ym == ym }
        .map { Income(it.date, it.title.ifBlank { "Разовый доход" }, it.amount, "oneoff:${it.id}") }

    /**
     * Проценты месяца по каждому счёту со ставкой (решение владельца 28.11, `B-35`).
     *
     * Остаток берётся по записям: последняя сверка до первого числа месяца, а если сверок не было,
     * остаток счёта из профиля. Движения плана остаток не меняют: приложение не знает, с какого счёта
     * человек заплатит, и выдумывать базу процентов нельзя. Начисленное приходит на свой счёт
     * последним днём месяца, поэтому оценка остатка счёта его видит.
     */
internal fun Engine.interestIncomes(ym: YearMonth): List<Income> = interestLines.getOrPut(ym) {
        profile.accounts.mapNotNull { a ->
            val amount = interestOf(a, ym)
            if (amount.v <= 0L) {
                null
            } else {
                Income(ym.last, "Проценты: ${a.name}", amount, Engine.INTEREST_REF + a.id.v + ":" + ym)
            }
        }
    }

    /**
     * Кэшбэк месяца: за покупки прошлого месяца, в свой день выплаты (решение владельца 28.11, `B-55`).
     *
     * Банк считает кэшбэк за прожитый месяц и платит его после его конца, поэтому строка месяца [ym]
     * считается по записям месяца [ym] минус один. Сумму считает одно место в ядре ([cashbackMonth]),
     * экран только печатает. Без настроенного кэшбэка метод сразу выходит: проход по записям
     * большого профиля не оплачивается теми, у кого кэшбэка нет.
     *
     * У кредитной карты с графиком кэшбэк не доход, а погашение её долга (`B-108`): строки дохода
     * не появляется, а долг уменьшается в тот же день (`cashbackPayoffs`). Иначе один и тот же
     * кэшбэк вернулся бы в капитал дважды: деньгами месяца и уменьшением долга.
     */
internal fun Engine.cashbackIncomes(ym: YearMonth): List<Income> = cashbackLines.getOrPut(ym) {
        if (profile.accounts.none { it.cashback?.on == true || it.changes.any { ch -> ch.cashback?.on == true } }) {
            return@getOrPut emptyList()
        }
        val bought = ym.prev()
        profile.accounts.mapNotNull { a ->
            val cb = a.cashbackOn(bought.last) ?: return@mapNotNull null
            if (!cb.on) return@mapNotNull null
            // У кредитной карты с графиком кэшбэк сначала гасит долг (`B-108`), поэтому доходом
            // месяца он не становится: в капитал он возвращается уменьшением долга, а не деньгами.
            if (a.kind == Account.Kind.CREDIT_CARD && a.card != null) return@mapNotNull null
            val month = com.wolfpaw.consigliere.core.cashback.cashbackMonth(profile, a, bought)
            if (month.total.v <= 0L) {
                null
            } else {
                Income(ym.day(cb.day), "Кэшбэк: ${a.name}", month.total, Engine.CASHBACK_REF + a.id.v + ":" + ym)
            }
        }
    }

    /**
     * Проценты по счёту за месяц: остаток на первое число × ставка × дни месяца / дни года.
     *
     * Валюта: проценты считаются в валюте счёта и переводятся в рубли по курсу последнего дня месяца,
     * потому что план ведётся в рублях. Курса нет: пересчёт один к одному, как у остальных сумм.
     */
internal fun Engine.interestOf(account: Account, ym: YearMonth): Kop {
        val rate = account.rateOn(ym.first)
        if (rate.v <= 0 || ym < profile.startMonth) return Kop(0)
        // Точка начала счёта (B-577): до даты открытия процентов нет, как и счёта.
        val from = maxOf(ym.first, profile.startDate, account.openedOn ?: profile.startDate)
        // Счёт открыт позже этого месяца: процентов за месяц нет.
        if (from.ym != ym) return Kop(0)
        val days = ym.last.d - from.d + 1
        if (days <= 0) return Kop(0)
        val base = interestBase(account, ym)
        if (base.v <= 0L) return Kop(0)
        return rubIn(account, interestFor(base, rate, days, ym.y), ym.last)
    }

    /** Остаток, на который начисляются проценты: по записям, а не по прогнозу. */
internal fun Engine.interestBase(account: Account, ym: YearMonth): Kop =
        if (ym == profile.startMonth) {
            // В первый месяц база это остаток счёта из профиля: он и есть деньги на начало.
            account.balance
        } else {
            profile.observationsOf(account.id)
                .lastOrNull { it.date >= profile.startDate && it.date < ym.first }
                ?.balance
                ?: account.balance
        }

    /**
     * Проценты месяца по всем счетам: общая сумма налога считается от неё.
     *
     * Берётся из доходов месяца, а не из черновика строк: если человек записал факт процентов,
     * налог считается от фактической суммы, а не от расчётной.
     */
internal fun Engine.interest(ym: YearMonth): Kop =
        Kop(incomes(ym).filter { it.ref.startsWith(Engine.INTEREST_REF) }.sumOf { it.amount.v })

    /** Проценты года по этот месяц включительно: с января, потому что необлагаемая сумма годовая. */
internal fun Engine.interestThrough(ym: YearMonth): Kop = interestThroughYear.getOrPut(ym) {
        if (ym.m == 1) interest(ym) else interestThrough(ym.prev()) + interest(ym)
    }

    /**
     * Налог с процентов месяца: 13 процентов с превышения накопленных процентов года над необлагаемой
     * суммой (1 000 000 ₽ × ключевая ставка года).
     *
     * Необлагаемая сумма берётся по максимальной ставке, действовавшей на 1-е число месяцев года
     * (ст. 214.2 НК, решение владельца `B-94`). Поэтому она одна на весь год, даже если ставка
     * внутри года менялась: налог месяца остаётся приростом налога года, и сумма месяцев равна
     * налогу года копейка в копейку. Налог месяца это прирост налога года, а в январе счёт года
     * начинается заново. Решение владельца 28.11: налог это расход месяца,
     * в котором проценты получены, а не платежа следующего года.
     */
internal fun Engine.interestTaxOf(ym: YearMonth): Kop = interestTaxes.getOrPut(ym) {
        if (ym < profile.startMonth) return@getOrPut Kop(0)
        val allowance = interestAllowance(profile.keyRateOfYear(ym.y))
        val now = interestTax(interestThrough(ym), allowance)
        val before = if (ym.m == 1) Kop(0) else interestTax(interestThrough(ym.prev()), allowance)
        Kop((now.v - before.v).coerceAtLeast(0L))
    }

    /** Налог с процентов отдельной строкой в том же месяце, в котором пришли проценты. */
internal fun Engine.interestTaxObligations(ym: YearMonth): List<Obligation> {
        val tax = interestTaxOf(ym)
        if (tax.v <= 0L) return emptyList()
        return listOf(Obligation(ym.last, "Налог с процентов", tax, "tax-interest:$ym"))
    }
