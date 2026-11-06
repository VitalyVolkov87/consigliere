package com.wolfpaw.consigliere.claude.core

/** Момент по часам телефона: день и минута от начала дня. Часовые пояса не нужны: всё в местном времени. */
data class Moment(val date: Date, val minute: Int = 0) : Comparable<Moment> {
    init {
        require(minute in 0 until 24 * 60) { "Минута дня — от 0 до 1439: $minute" }
    }

    /** Минуты от начала эпохи — для длительностей. */
    val absolute: Long get() = date.epochDay.toLong() * 1440 + minute

    override fun compareTo(other: Moment): Int = absolute.compareTo(other.absolute)
    override fun toString(): String = "$date ${minute / 60}:${(minute % 60).toString().padStart(2, '0')}"
}

/** Факт, введённый человеком. [at] — когда это произошло (если неизвестно — когда записано). */
sealed interface Fact {
    val id: String
    val at: Moment
}

/**
 * Трата на жизнь. Отрицательная сумма — возврат: уменьшает потребление своей датой.
 * [includedIn] — ID ввода остатков, в который покупка уже вошла (отметка «уже учтено в остатке», решение 5А):
 * тогда она второй раз не списывается, а уменьшает «Без категории».
 */
data class Spending(
    override val id: String,
    override val at: Moment,
    val amount: Money,
    val account: String,
    val category: String? = null,
    val includedIn: String? = null,
    /** Трата по плану (на будущую дату): деньги на неё откладываются заранее и в «на жизнь» не входят. */
    val planned: Boolean = false,
    val note: String? = null,
) : Fact

/** Доход вне расписания, записанный вручную: подарок, возврат долга. */
data class Receipt(override val id: String, override val at: Moment, val amount: Money, val account: String, val title: String) : Fact

/** Перевод между своими счетами: деньги не тратятся. */
data class Transfer(override val id: String, override val at: Moment, val amount: Money, val from: String, val to: String) : Fact

/**
 * Ввод остатков: сколько сейчас на счетах. Можно ввести часть счетов — остальные остаются по расчёту.
 * [attributeTo] — к какому периоду отнести разницу, если человек выбрал сам (ответ 10: спрашиваем, предлагаем по умолчанию).
 */
data class Snapshot(
    override val id: String,
    override val at: Moment,
    val balances: Map<String, Money>,
    val attributeTo: Period? = null,
) : Fact

/** Код причины подсказки — закрытый список. */
enum class FindingCode {
    /** Разница равна плановой операции: похоже, она ещё не прошла. */
    SCHEDULED_NOT_OBSERVED,

    /** Введены не все счета бюджета, а денег больше: возможно, был перевод с невведённого счёта. */
    PARTIAL_BUDGET_SNAPSHOT,
}

/** Подсказка сверки. [title] и [date] — плановая операция, на которую похожа разница. */
data class Finding(val code: FindingCode, val sourceIds: List<String>, val amount: Money, val title: String? = null, val date: Date? = null)

/** Итог одного ввода остатков. */
data class Reconciliation(
    val snapshotId: String,
    val at: Moment,
    /** Сколько ожидалось и сколько введено на тех счетах бюджета, что ввели. */
    val expectedBudget: Money,
    val enteredBudget: Money,
    /** Добавлено к «Без категории» (может быть отрицательным при 9В — уменьшение прошлой оценки). */
    val estimatedChange: Money,
    /** Денег больше, чем объясняет «Без категории», — неразобранный доход (9В). */
    val unexplainedIncrease: Money,
    /** Изменение накоплений вне бюджета без операций (4Б). */
    val capitalChange: Money,
    val suggestedPeriod: Period,
    val attributedTo: Period,
    /** Спросить человека: интервал с прошлого ввода захватил больше одного периода (ответ 10). */
    val askPeriod: Boolean,
    val findings: List<Finding>,
)

/** Траты на жизнь в периоде: записанные и выведенные сверкой. */
data class Consumption(val recorded: Money, val estimated: Money) {
    val total: Money get() = recorded + estimated
}

/** Состояние учёта на момент. */
data class LedgerState(
    val at: Moment,
    val balances: Map<String, Money>,
    val consumption: Map<Period, Consumption>,
    val reconciliations: List<Reconciliation>,
    val capitalChange: Money,
    val unexplainedIncrease: Money,
    /** Отложено на цели к моменту [at]. */
    val goalTotals: Map<String, Money> = emptyMap(),
    /** Плановые операции с начала учёта по сегодня (исполненные). */
    val scheduled: List<PlanEvent> = emptyList(),
) {
    fun consumptionIn(p: Period): Consumption = consumption[p] ?: Consumption(Money.zero(), Money.zero())

    /** Деньги на счетах бюджета. */
    fun budgetBalance(profile: Profile): Money = Money(balances.filterKeys { profile.isBudget(it) }.values.sumOf { it.minor })

    /** Отложено на цели, которые лежат на счетах бюджета. */
    fun earmarked(profile: Profile): Money =
        Money(profile.goals.filter { profile.isBudget(it.account) }.sumOf { goalTotals[it.id]?.minor ?: 0L })

    /** Свободные деньги бюджета: на счетах минус отложенное на цели. */
    fun budgetCash(profile: Profile): Money = budgetBalance(profile) - earmarked(profile)
}

/**
 * Учёт: остатки счетов и траты по периодам из начального состояния, расписания и фактов.
 * Плановые операции исполняются в свою дату в начале дня. Факты — в свой момент.
 * Покупка, записанная после ввода остатков того же дня, по умолчанию идёт после него (5А).
 */
class Ledger(
    private val profile: Profile,
    private val opening: Moment,
    private val openingBalances: Map<String, Money>,
    private val facts: List<Fact>,
) {
    fun stateAt(now: Moment): LedgerState {
        val policy = profile.periodPolicy
        val balances = profile.accounts.associate { it.id to (openingBalances[it.id]?.minor ?: 0L) }.toMutableMap()
        val recorded = mutableMapOf<Period, Long>()
        val estimated = mutableMapOf<Period, Long>()
        val recs = mutableListOf<Reconciliation>()
        var capital = 0L
        var unexplained = 0L
        val budget = profile.accounts.filter { it.inBudget }.map { it.id }.toSet()

        val goalStart = profile.goals.associate { g -> g.id to g.ops.filter { it.date <= opening.date }.sumOf { it.amount.minor } }
        val sim = if (now.date > opening.date) Schedule(profile).run(opening.date.plusDays(1), now.date, goalStart = goalStart) else null
        val scheduled = sim?.events ?: emptyList()
        val goalTotals = sim?.goalTotals ?: goalStart
        val snapshotsById = facts.filterIsInstance<Snapshot>().associateBy { it.id }

        // Порядок обработки: момент; плановое — в начале дня; «уже учтённая» покупка — перед своим вводом остатков.
        data class Item(val key: Long, val order: Int, val scheduled: PlanEvent?, val fact: Fact?)
        val items = mutableListOf<Item>()
        for (e in scheduled) items += Item(Moment(e.date, 0).absolute, 0, e, null)
        for (f in facts) {
            if (f.at > now) continue
            val included = (f as? Spending)?.includedIn?.let { snapshotsById[it] }
            items += if (included != null) Item(included.at.absolute, 1, null, f) else Item(f.at.absolute, 2, null, f)
        }
        items.sortWith(compareBy({ it.key }, { it.order }))

        var lastBudgetSnapshot: Moment = opening
        for (item in items) {
            item.scheduled?.let { e ->
                for ((acc, v) in e.moves()) if (acc in balances) balances[acc] = balances.getValue(acc) + v
            }
            when (val f = item.fact) {
                null -> {}
                is Spending -> {
                    val p = Periods.containing(f.at.date, policy)
                    if (!f.planned) recorded[p] = (recorded[p] ?: 0L) + f.amount.minor
                    // «Уже учтённая» покупка обрабатывается перед своим вводом остатков: ожидаемый остаток меньше,
                    // поэтому второй раз деньги не списываются, а «Без категории» становится меньше.
                    balances[f.account] = balances.getValue(f.account) - f.amount.minor
                }
                is Receipt -> balances[f.account] = balances.getValue(f.account) + f.amount.minor
                is Transfer -> {
                    balances[f.from] = balances.getValue(f.from) - f.amount.minor
                    balances[f.to] = balances.getValue(f.to) + f.amount.minor
                }
                is Snapshot -> {
                    val entered = f.balances.mapValues { it.value.minor }
                    var expectedB = 0L; var enteredB = 0L; var cap = 0L
                    for ((acc, v) in entered) {
                        val exp = balances.getValue(acc)
                        if (acc in budget) { expectedB += exp; enteredB += v } else cap += v - exp
                        balances[acc] = v
                    }
                    capital += cap
                    val diff = enteredB - expectedB
                    val touchesBudget = entered.keys.any { it in budget }
                    val suggested = suggestPeriod(lastBudgetSnapshot, f.at, policy)
                    val attributed = f.attributeTo ?: suggested
                    var estChange = 0L
                    var increase = 0L
                    if (diff < 0) {
                        estChange = -diff
                    } else if (diff > 0) {
                        val reducible = minOf(diff, estimated[attributed] ?: 0L)
                        estChange = -reducible
                        increase = diff - reducible
                    }
                    estimated[attributed] = (estimated[attributed] ?: 0L) + estChange
                    unexplained += increase
                    val findings = mutableListOf<Finding>()
                    if (diff != 0L) {
                        scheduled.filter { it.date > lastBudgetSnapshot.date && it.date <= f.at.date && it.account in entered }
                            .filter { (it.kind == EventKind.INCOME && it.amount.minor == -diff) || (it.kind != EventKind.INCOME && it.amount.minor == diff) }
                            .forEach { findings += Finding(FindingCode.SCHEDULED_NOT_OBSERVED, listOf(f.id), it.amount, it.title, it.date) }
                    }
                    if (diff > 0 && budget.any { it !in entered }) findings += Finding(FindingCode.PARTIAL_BUDGET_SNAPSHOT, listOf(f.id), Money(diff))
                    recs += Reconciliation(
                        snapshotId = f.id, at = f.at,
                        expectedBudget = Money(expectedB), enteredBudget = Money(enteredB),
                        estimatedChange = Money(estChange), unexplainedIncrease = Money(increase), capitalChange = Money(cap),
                        suggestedPeriod = suggested, attributedTo = attributed,
                        askPeriod = touchesBudget && diff != 0L &&
                            Periods.containing(lastBudgetSnapshot.date, policy) != Periods.containing(f.at.date, policy),
                        findings = findings,
                    )
                    if (touchesBudget) lastBudgetSnapshot = f.at
                }
            }
        }
        val periods = (recorded.keys + estimated.keys).toSet()
        return LedgerState(
            at = now,
            balances = balances.mapValues { Money(it.value) },
            consumption = periods.associateWith { Consumption(Money(recorded[it] ?: 0L), Money(estimated[it] ?: 0L)) },
            reconciliations = recs,
            capitalChange = Money(capital),
            unexplainedIncrease = Money(unexplained),
            goalTotals = goalTotals.mapValues { Money(it.value) },
            scheduled = scheduled,
        )
    }

    companion object {
        /**
         * Период, на который приходится большая часть времени с прошлого ввода остатков (ответ 10, вариант В).
         * При равенстве — текущий.
         */
        fun suggestPeriod(previous: Moment, now: Moment, policy: PeriodPolicy): Period {
            val current = Periods.containing(now.date, policy)
            var best = current
            var bestMinutes = -1L
            var p = Periods.containing(previous.date, policy)
            while (p <= current) {
                val from = maxOf(previous.absolute, Moment(p.start, 0).absolute)
                val to = minOf(now.absolute, Moment(p.end, 0).absolute + 1440)
                val minutes = to - from
                if (minutes > bestMinutes || (minutes == bestMinutes && p == current)) { best = p; bestMinutes = minutes }
                p = Periods.containing(p.end.plusDays(1), policy)
            }
            return best
        }
    }
}
