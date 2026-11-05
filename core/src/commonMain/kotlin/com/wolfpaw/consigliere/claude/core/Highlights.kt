package com.wolfpaw.consigliere.claude.core

import com.wolfpaw.consigliere.claude.core.income.PayKind

enum class HighlightKind {
    /** Новая сумма на жизнь в месяц. */
    LEVEL,
    /** Узкое место: денег впритык. */
    BINDING,
    /** Кредит закрывается. */
    LOAN_CLOSED,
    /** Все кредиты очереди закрыты. */
    STRATEGY_DONE,
    /** Тонкий месяц: расходы больше дохода, берём из резерва. */
    THIN,
    /** Толстый месяц: откладываем в резерв. */
    THICK,
    /** Премия, отпускные, больничный, повышение. */
    INCOME,
    /** Крупная трата по плану или нерегулярный платёж. */
    BIG_SPEND,
    /** Не хватает денег. */
    DEFICIT,
    /** Досрочка уменьшена из-за нехватки. */
    PREPAY_CUT,
    /** Цель набрана. */
    GOAL,
}

/** Событие плана, которое меняет картину: с датой, коротким заголовком и пояснением с числами. */
data class Highlight(
    val date: Date,
    val kind: HighlightKind,
    val title: String,
    val text: String,
    val amount: Money? = null,
    /** Месяц, который стоит открыть в таблице. */
    val month: YearMonth = date.yearMonth,
)

/**
 * Лента событий плана: не все периоды подряд, а только то, что меняется — ступеньки суммы на жизнь, узкие места,
 * закрытия кредитов, тонкие и толстые месяцы с причиной, премии и отпускные, крупные траты, нехватки, цели.
 */
object Highlights {
    fun build(profile: Profile, plan: Plan, detailMonths: Int = 24): List<Highlight> {
        val out = mutableListOf<Highlight>()
        val names = profile.loans.associate { it.id to it.name }
        val today = plan.today
        val detailUntil = today.yearMonth.plusMonths(detailMonths)

        // Ступеньки суммы на жизнь и узкие места.
        plan.segments.forEachIndexed { k, s ->
            if (k > 0) {
                val prev = plan.segments[k - 1].monthlyLiving
                val diff = s.monthlyLiving - prev
                out += Highlight(
                    s.from.start, HighlightKind.LEVEL, "На жизнь ${s.monthlyLiving.minor / 100} ₽ в месяц",
                    (if (diff.isNegative) "Меньше на ${(-diff).minor / 100} ₽" else "Больше на ${diff.minor / 100} ₽") + " — " +
                        reasonForLevel(profile, plan, plan.segments[k - 1].to, s.from, names),
                    s.monthlyLiving,
                )
            }
            val bind = plan.periods.firstOrNull { it.period == s.to }
            if (bind != null && k < plan.segments.lastIndex && bind.period.start.yearMonth <= detailUntil) {
                out += Highlight(
                    bind.minimumDate, HighlightKind.BINDING, "Узкое место",
                    "В этот день свободных денег меньше всего — ${bind.minimum.minor / 100} ₽. Потратить больше " +
                        "${s.monthlyLiving.minor / 100} ₽ в месяц до этой даты нельзя: не хватит на платежи.",
                    bind.minimum, bind.period.month,
                )
            }
        }

        // Закрытия кредитов: что освобождается.
        val strategyIds = profile.loans.filter { it.strategyOrder != null }.map { it.id }.toSet()
        for ((id, d) in plan.loanClosings.entries.sortedBy { it.value }) {
            val loan = profile.loans.firstOrNull { it.id == id } ?: continue
            val freed = loan.basePayment ?: loan.payment
            val where = when {
                id in strategyIds && strategyIds.any { it != id && (plan.loanClosings[it] ?: Date.ofEpochDay(Int.MAX_VALUE)) > d } ->
                    "его платёж ${freed.minor / 100} ₽ добавится к досрочке следующего кредита"
                id in strategyIds -> "его платёж уходит в накопления вместе со снежным комом"
                else -> "освободится ${freed.minor / 100} ₽ в месяц — на жизнь станет больше"
            }
            out += Highlight(d, HighlightKind.LOAN_CLOSED, "Закроется «${names[id]}»", "Последний платёж; $where.", freed)
        }
        val strategyDone = strategyIds.mapNotNull { plan.loanClosings[it] }.takeIf { it.size == strategyIds.size && it.isNotEmpty() }?.maxOrNull()
        if (strategyDone != null && profile.strategy != null) {
            val s = profile.strategy
            val monthly = s.monthly + Money(profile.loans.filter { it.id in strategyIds }.sumOf { (it.basePayment ?: it.payment).minor })
            out += Highlight(
                strategyDone, HighlightKind.STRATEGY_DONE, "Кредиты очереди закрыты",
                if (s.afterDone == AfterStrategy.SAVE) "Дальше ${monthly.minor / 100} ₽ в месяц — в накопления." else "Дальше эти деньги — на жизнь.",
                monthly,
            )
        }

        // Тонкие и толстые месяцы — с причиной, на ближайшие два года.
        val months = plan.periods.groupBy { it.period.month }.filterKeys { it > today.yearMonth && it <= detailUntil }
        val avgIncome = months.values.map { rows -> rows.sumOf { it.income.minor } }.let { if (it.isEmpty()) 0L else it.sum() / it.size }
        for ((ym, rows) in months) {
            val reserve = rows.last().end.minor - rows.first().start.minor
            val living = rows.sumOf { it.living.minor }
            if (living <= 0 || kotlin.math.abs(reserve) < maxOf(living / 10, 300_000L)) continue
            val income = rows.sumOf { it.income.minor }
            val events = rows.flatMap { it.events }
            if (reserve < 0) {
                out += Highlight(ym.first, HighlightKind.THIN, "${monthName(ym)}: берём из резерва ${-reserve / 100} ₽",
                    thinReason(ym, income, avgIncome, events, profile), Money(reserve), ym)
            } else {
                out += Highlight(ym.first, HighlightKind.THICK, "${monthName(ym)}: откладываем в резерв ${reserve / 100} ₽",
                    "Доход ${income / 100} ₽ — больше обычного (${avgIncome / 100} ₽). Остаток пойдёт на тонкие месяцы впереди.", Money(reserve), ym)
            }
        }

        // Премии, отпускные, больничные, крупные траты.
        for (row in plan.periods) {
            if (row.period.start.yearMonth > detailUntil) break
            for (e in row.events) {
                when {
                    e.kind == EventKind.INCOME && e.salary in setOf(PayKind.BONUS, PayKind.VACATION, PayKind.SICK) ->
                        out += Highlight(e.date, HighlightKind.INCOME, e.title.substringBefore(" ·"), "Придёт ${e.amount.minor / 100} ₽ на руки.", e.amount)
                    e.kind == EventKind.PLANNED ->
                        out += Highlight(e.date, HighlightKind.BIG_SPEND, e.title, "Трата по плану: деньги на неё откладываются заранее из «на жизнь».", e.amount)
                    e.kind == EventKind.BILL && profile.recurring.firstOrNull { it.id == e.refId }?.months?.isNotEmpty() == true ->
                        out += Highlight(e.date, HighlightKind.BIG_SPEND, e.title, "Платёж не каждый месяц — учтён заранее.", e.amount)
                }
            }
        }
        // Повышения оклада.
        for (s in profile.salaries) for (step in s.oklad.drop(1)) if (step.from > today.yearMonth && step.from <= detailUntil) {
            out += Highlight(step.from.first, HighlightKind.INCOME, "Новый оклад: ${s.name}", "С этого месяца оклад ${step.amount.minor / 100} ₽ до налога.", step.amount)
        }

        plan.deficit?.let { d ->
            out += Highlight(d.minimumDate, HighlightKind.DEFICIT, "Не хватает ${-d.minimum.minor / 100} ₽",
                "Платежи и траты на эти даты больше денег, которые будут на счетах. Перенесите трату, уменьшите досрочку или добавьте доход.", d.minimum)
        }
        for ((ym, cut) in plan.prepayCuts) {
            out += Highlight(ym.first, HighlightKind.PREPAY_CUT, "Досрочка ${cut.first.minor / 100} → ${cut.second.minor / 100} ₽",
                "Денег не хватает даже без трат на жизнь — досрочка этого месяца уменьшена.", cut.second, ym)
        }
        return out.sortedWith(compareBy({ it.date }, { it.kind.ordinal }))
    }

    private fun reasonForLevel(profile: Profile, plan: Plan, prevEnd: Period, start: Period, names: Map<String, String>): String {
        val closed = plan.loanClosings.filter { (_, d) -> d <= start.start && d >= prevEnd.start.yearMonth.plusMonths(-1).first }.keys
        return when {
            closed.isNotEmpty() -> "закрылся «${closed.joinToString("», «") { names[it] ?: it }}», освободились платежи"
            else -> "после узкого места ${prevEnd.end.day}.${prevEnd.end.month.toString().padStart(2, '0')} денег больше"
        }
    }

    private fun thinReason(ym: YearMonth, income: Long, avg: Long, events: List<PlanEvent>, profile: Profile): String {
        val parts = mutableListOf<String>()
        if (income < avg * 95 / 100) {
            val why = when (ym.month) {
                1 -> " — январские праздники, меньше рабочих дней"
                5 -> " — майские праздники"
                else -> if (events.any { it.salary == PayKind.VACATION }) " — отпускные пришли раньше" else ""
            }
            parts += "доход ${income / 100} ₽ вместо обычных ${avg / 100} ₽$why"
        }
        val big = events.filter { (it.kind == EventKind.BILL && profile.recurring.firstOrNull { r -> r.id == it.refId }?.months?.isNotEmpty() == true) || it.kind == EventKind.PLANNED }
        if (big.isNotEmpty()) parts += big.joinToString { "${it.title} ${it.amount.minor / 100} ₽" }
        if (parts.isEmpty()) parts += "платежи месяца больше дохода"
        return parts.joinToString("; ").replaceFirstChar { it.uppercase() } + ". Разницу покрывает резерв — деньги, отложенные в толстые месяцы."
    }

    private val monthNames = listOf("Январь", "Февраль", "Март", "Апрель", "Май", "Июнь", "Июль", "Август", "Сентябрь", "Октябрь", "Ноябрь", "Декабрь")
    private fun monthName(ym: YearMonth) = monthNames[ym.month - 1] + " " + ym.year
}
