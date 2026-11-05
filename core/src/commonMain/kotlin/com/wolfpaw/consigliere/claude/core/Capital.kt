package com.wolfpaw.consigliere.claude.core

import kotlin.math.pow
import kotlin.math.roundToLong

/**
 * Класс активов с допущением о доходности сверх инфляции и типичной просадке.
 * Это допущения для сравнения стратегий, а не обещание доходности.
 */
data class AssetClass(val id: String, val title: String, val realReturnBp: Int, val drawdownPct: Int, val note: String)

/** Стратегия накоплений: из чего состоит портфель и чем она хороша. Доли — проценты, в сумме 100. */
data class InvestStrategy(
    val id: String,
    val name: String,
    /** Риск от 1 (почти нет) до 5 (высокий). */
    val risk: Int,
    val allocation: List<Pair<AssetClass, Int>>,
    /** С какого срока имеет смысл: короче — велика вероятность продавать в просадке. */
    val minYears: Int,
    val summary: String,
    val pros: List<String>,
    val cons: List<String>,
) {
    /** Ожидаемая доходность сверх инфляции, сотые доли процента. */
    val realReturnBp: Int get() = allocation.sumOf { (a, pct) -> a.realReturnBp * pct } / 100

    /** Типичная просадка в плохой год, %. */
    val drawdownPct: Int get() = allocation.sumOf { (a, pct) -> a.drawdownPct * pct } / 100
}

object InvestCatalog {
    val SAVINGS = AssetClass("savings", "Накопительный счёт и вклады", 100, 0, "Деньги доступны, проценты почти поспевают за инфляцией. Застраховано АСВ до 1,4 млн ₽ в банке.")
    val BONDS = AssetClass("bonds", "Облигации федерального займа (ОФЗ)", 200, 8, "Государственный долг: купоны предсказуемы, цена колеблется при изменении ставки ЦБ.")
    val CORP = AssetClass("corp", "Корпоративные облигации (фонды)", 250, 12, "Купоны выше ОФЗ, но есть риск дефолта эмитента — лучше через фонд.")
    val STOCKS = AssetClass("stocks", "Акции (индексный фонд)", 500, 40, "Долгосрочно растут быстрее всего, но могут падать на 30–50% и восстанавливаться годами.")
    val GOLD = AssetClass("gold", "Золото (фонд или счёт)", 150, 20, "Защищает от кризисов и девальвации, сам по себе дохода не приносит.")

    val assets = listOf(SAVINGS, BONDS, CORP, STOCKS, GOLD)

    val CUSHION = InvestStrategy(
        "cushion", "Подушка безопасности", 1, listOf(SAVINGS to 100), 0,
        "Запас на 3–6 месяцев расходов на случай болезни или потери работы. Доступен в любой день.",
        listOf("Деньги можно снять в любой момент", "Нет риска потерь", "Застраховано государством"),
        listOf("Доходность почти равна инфляции", "Ставки по вкладам падают вместе со ставкой ЦБ"),
    )
    val CONSERVATIVE = InvestStrategy(
        "conservative", "Консервативная", 2, listOf(SAVINGS to 30, BONDS to 50, CORP to 20), 2,
        "В основном облигации и вклады. Подходит для целей на 2–5 лет и тем, кто не готов видеть минус.",
        listOf("Небольшие колебания", "Предсказуемый доход купонами"),
        listOf("Доходность ненамного выше инфляции"),
    )
    val BALANCED = InvestStrategy(
        "balanced", "Сбалансированная", 3, listOf(BONDS to 40, CORP to 10, STOCKS to 40, GOLD to 10), 5,
        "Половина — облигации, половина — акции и золото. Раз в год доли возвращаются к исходным.",
        listOf("Растёт заметно быстрее инфляции", "Облигации смягчают падения акций"),
        listOf("В плохой год возможен минус 15–20%", "Нужно раз в год ребалансировать"),
    )
    val GROWTH = InvestStrategy(
        "growth", "Ростовая", 4, listOf(BONDS to 20, STOCKS to 70, GOLD to 10), 8,
        "В основном акции через индексные фонды. Для целей дальше 8–10 лет: пенсия, капитал для детей.",
        listOf("Самый быстрый рост капитала на длинном сроке"),
        listOf("Просадки до 30–40%, восстановление — годы", "Нельзя забирать деньги в кризис"),
    )

    val strategies = listOf(CUSHION, CONSERVATIVE, BALANCED, GROWTH)

    fun byId(id: String?): InvestStrategy? = strategies.firstOrNull { it.id == id }
}

/** Точка прогноза капитала на конец месяца. */
data class CapitalPoint(
    val month: YearMonth,
    /** Накопления: счета вне бюджета и деньги целей. */
    val savings: Money,
    /** Сколько внесено своих денег (без дохода от вложений). */
    val contributed: Money,
    val debt: Money,
    /** Свободные деньги на счетах бюджета. */
    val budget: Money,
) {
    val net: Money get() = savings + budget - debt
}

enum class CapitalPhase(val title: String) { DEBTS("Погашение кредитов"), CUSHION("Подушка безопасности"), GROWTH("Рост капитала"), FREE("Финансовая свобода") }

/** Прогноз капитала по одной стратегии. */
data class CapitalForecast(
    val strategy: InvestStrategy?,
    /** Доходность в год, номинальная, сотые доли процента. */
    val returnBp: Int,
    val points: List<CapitalPoint>,
    val monthlyExpense: Money,
    val cushionTarget: Money,
    /** Капитал для жизни на доход от него (правило 4%: 25 годовых расходов) — в сегодняшних деньгах. */
    val freedomCapital: Money,
    val debtFreeAt: Date?,
    val cushionAt: YearMonth?,
    val millionAt: YearMonth?,
    val freedomAt: YearMonth?,
    /** Уходит в накопления в среднем в месяц за ближайший год. */
    val savingPerMonth: Money,
    val phase: CapitalPhase,
    val realMoney: Boolean,
) {
    val now: CapitalPoint get() = points.first()
    fun at(years: Int): CapitalPoint = points.getOrElse(years * 12) { points.last() }
}

/** Совет модуля накоплений: что делать дальше и почему — с числами. */
data class CapitalAdvice(val title: String, val text: String, val strategyId: String? = null)

/**
 * Капитал: что есть, куда идёт, когда наступят вехи. Взносы берутся из плана (переводы в накопления и на цели),
 * дальше конца плана — средние за последний год плана. Доходность — по стратегии или по ставкам счетов накоплений.
 */
object CapitalPlanner {
    /** Расходы в месяц: на жизнь и обязательные платежи (без кредитов) в среднем за ближайший год. */
    fun monthlyExpense(profile: Profile, plan: Plan): Money {
        profile.savings.expense?.let { return it }
        val rows = plan.periods.drop(1).filter { it.period.start < plan.today.yearMonth.plusMonths(13).first }
        val months = rows.map { it.period.month }.toSet().size.coerceAtLeast(1)
        return Money((rows.sumOf { it.living.minor + it.bills.minor }) / months)
    }

    /** Доходность счетов накоплений — средняя по остаткам. */
    fun accountsReturnBp(profile: Profile, balances: Map<String, Money>): Int {
        val acc = profile.accounts.filter { !it.inBudget }
        val w = acc.sumOf { balances[it.id]?.minor ?: 0L }
        if (acc.isEmpty()) return 0
        if (w <= 0) return acc.map { it.rateBp }.average().toInt()
        return (acc.sumOf { it.rateBp.toLong() * (balances[it.id]?.minor ?: 0L) } / w).toInt()
    }

    fun forecast(
        profile: Profile,
        plan: Plan,
        balances: Map<String, Money>,
        goalTotals: Map<String, Money>,
        budgetCash: Money,
        strategy: InvestStrategy? = InvestCatalog.byId(profile.savings.strategyId),
        years: Int = 30,
        realMoney: Boolean = false,
    ): CapitalForecast {
        val inflation = profile.savings.inflationBp
        val returnBp = strategy?.let { inflation + it.realReturnBp } ?: accountsReturnBp(profile, balances).takeIf { it > 0 } ?: inflation
        val monthly = (1 + returnBp / 10_000.0).pow(1.0 / 12) - 1
        val monthlyInflation = (1 + inflation / 10_000.0).pow(1.0 / 12) - 1
        val budget = profile.budgetIds

        val start = profile.accounts.filter { !it.inBudget }.sumOf { balances[it.id]?.minor ?: 0L } +
            profile.goals.filter { profile.isBudget(it.account) }.sumOf { goalTotals[it.id]?.minor ?: 0L }
        // Взносы по месяцам из плана: переводы из бюджета в накопления и на цели.
        val contributions = mutableMapOf<YearMonth, Long>()
        for (row in plan.periods) for (e in row.events) {
            val toSavings = when (e.kind) {
                EventKind.SAVING, EventKind.TRANSFER -> e.account in budget && (e.toAccount == null || e.toAccount !in budget)
                EventKind.GOAL -> true
                else -> false
            }
            val fromSavings = (e.kind == EventKind.TRANSFER || e.kind == EventKind.SAVING) && e.account !in budget && e.toAccount in budget
            if (toSavings) contributions[e.date.yearMonth] = (contributions[e.date.yearMonth] ?: 0L) + e.amount.minor
            if (fromSavings) contributions[e.date.yearMonth] = (contributions[e.date.yearMonth] ?: 0L) - e.amount.minor
        }
        val planMonths = plan.periods.map { it.period.month }.distinct()
        val lastYear = planMonths.takeLast(12)
        val tail = if (lastYear.isEmpty()) 0L else lastYear.sumOf { contributions[it] ?: 0L } / lastYear.size
        val debtByMonth = plan.periods.groupBy { it.period.month }.mapValues { it.value.last().debtEnd.minor }
        val budgetByMonth = plan.periods.groupBy { it.period.month }.mapValues { it.value.last().end.minor }

        val first = plan.today.yearMonth
        val points = ArrayList<CapitalPoint>(years * 12 + 1)
        var cap = start.toDouble()
        var contributed = start.toDouble()
        for (m in 0..years * 12) {
            val ym = first.plusMonths(m)
            val k = if (realMoney) (1 + monthlyInflation).pow(m) else 1.0
            val debt = debtByMonth[ym] ?: if (ym > planMonths.last()) 0L else plan.periods.first().debtEnd.minor
            val bud = budgetByMonth[ym] ?: (budgetByMonth[planMonths.last()] ?: budgetCash.minor)
            points += CapitalPoint(ym, Money((cap / k).roundToLong()), Money((contributed / k).roundToLong()), Money((debt / k).roundToLong()), Money((bud / k).roundToLong()))
            val add = (if (ym <= planMonths.last()) contributions[ym] ?: 0L else tail).toDouble()
            cap += cap * monthly + add
            contributed += add
        }

        val expense = monthlyExpense(profile, plan)
        val cushion = Money(expense.minor * profile.savings.cushionMonths)
        val freedom = Money(expense.minor * 12 * 25)
        fun realOf(p: CapitalPoint, m: Int) = if (realMoney) p.savings.minor.toDouble() else p.savings.minor / (1 + monthlyInflation).pow(m)
        val cushionAt = points.withIndex().firstOrNull { (m, p) -> realOf(p, m) >= cushion.minor && cushion.minor > 0 }?.value?.month
        val millionAt = points.withIndex().firstOrNull { (m, p) -> (p.savings - p.debt).minor >= 100_000_000L }?.value?.month
        val freedomAt = points.withIndex().firstOrNull { (m, p) -> expense.minor > 0 && realOf(p, m) >= freedom.minor }?.value?.month
        val debtFree = plan.periods.firstOrNull { it.debtEnd.isZero }?.period?.end?.takeIf { plan.periods.first().debtEnd.minor > 0 }
        val strategyDebt = profile.loans.any { it.strategyOrder != null && !it.balance.isZero }
        val today = plan.today.yearMonth
        val phase = when {
            freedomAt != null && freedomAt <= today -> CapitalPhase.FREE
            strategyDebt -> CapitalPhase.DEBTS
            cushionAt == null || cushionAt > today -> CapitalPhase.CUSHION
            else -> CapitalPhase.GROWTH
        }
        val nextYear = (0 until 12).map { first.plusMonths(it) }
        return CapitalForecast(
            strategy, returnBp, points, expense, cushion, freedom, debtFree, cushionAt, millionAt, freedomAt,
            Money(nextYear.sumOf { contributions[it] ?: 0L } / 12), phase, realMoney,
        )
    }

    /** Все стратегии рядом: капитал через 10 и 20 лет и дата свободы. */
    fun compare(profile: Profile, plan: Plan, balances: Map<String, Money>, goalTotals: Map<String, Money>, budgetCash: Money): List<CapitalForecast> =
        InvestCatalog.strategies.map { forecast(profile, plan, balances, goalTotals, budgetCash, it) }

    /**
     * Что делать дальше: дорогие долги — сначала досрочка; нет подушки — сначала подушка;
     * дальше — стратегия по сроку. Числа берутся из плана и прогноза.
     */
    fun advice(profile: Profile, plan: Plan, forecast: CapitalForecast, debts: DebtOutlook): List<CapitalAdvice> {
        val out = mutableListOf<CapitalAdvice>()
        val inflation = profile.savings.inflationBp
        val best = InvestCatalog.GROWTH.realReturnBp + inflation
        val expensive = profile.loans.filter { !it.balance.isZero && it.annualRateBp > best }.sortedByDescending { it.annualRateBp }
        if (expensive.isNotEmpty()) {
            val l = expensive.first()
            out += CapitalAdvice(
                "Сначала — дорогие кредиты",
                "Ставка «${l.name}» — ${pct(l.annualRateBp)}% годовых. Вложения в среднем приносят около ${pct(best)}% и без гарантии, " +
                    "а досрочка гарантированно экономит ${pct(l.annualRateBp)}%. Выгоднее направить свободные деньги в досрочку" +
                    (debts.strategyDone?.let { ", а после ${it.yearMonth.let { m -> "${m.month.toString().padStart(2, '0')}.${m.year}" }} — в накопления." } ?: "."),
            )
        }
        if (forecast.cushionAt == null || forecast.cushionAt > plan.today.yearMonth) {
            out += CapitalAdvice(
                "Подушка безопасности",
                "Цель — ${forecast.cushionTarget.minor / 100} ₽: ${profile.savings.cushionMonths} мес. расходов по ${forecast.monthlyExpense.minor / 100} ₽. " +
                    "Держите её на накопительном счёте или вкладе с досрочным снятием: доступна в любой день." +
                    (forecast.cushionAt?.let { " По плану наберётся к ${it.month.toString().padStart(2, '0')}.${it.year}." } ?: " С нынешними взносами не наберётся — задайте, сколько откладывать."),
                InvestCatalog.CUSHION.id,
            )
        }
        val horizonYears = forecast.freedomAt?.let { (it.year - plan.today.year) } ?: 20
        val pick = when {
            horizonYears >= 10 -> InvestCatalog.GROWTH
            horizonYears >= 5 -> InvestCatalog.BALANCED
            else -> InvestCatalog.CONSERVATIVE
        }
        out += CapitalAdvice(
            "Дальше — «${pick.name}»",
            "До финансовой свободы ${if (forecast.freedomAt != null) "около $horizonYears лет" else "больше 30 лет"}: на таком сроке подходит «${pick.name}» — " +
                "в среднем ${pct(pick.realReturnBp)}% сверх инфляции, в плохой год возможен минус до ${pick.drawdownPct}%. " +
                "Брокерский счёт или ИИС: с ИИС при зарплате с НДФЛ можно вернуть до 52 000 ₽ в год.",
            pick.id,
        )
        return out
    }

    private fun pct(bp: Int): String {
        val whole = bp / 100
        val frac = (bp % 100).toString().padStart(2, '0').trimEnd('0')
        return if (frac.isEmpty()) "$whole" else "$whole,$frac"
    }
}
