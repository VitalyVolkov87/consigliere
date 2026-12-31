package com.wolfpaw.consigliere.core.finance

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.model.Account
import com.wolfpaw.consigliere.core.model.AllocSide
import com.wolfpaw.consigliere.core.model.GoalGrowth
import com.wolfpaw.consigliere.core.model.Loan
import com.wolfpaw.consigliere.core.model.LoanId
import com.wolfpaw.consigliere.core.model.LoanQueue
import com.wolfpaw.consigliere.core.model.PrepayCut
import com.wolfpaw.consigliere.core.model.Profile
import com.wolfpaw.consigliere.core.model.SavingsMode

/*
 * Очереди досрочного погашения из Profile в чистом Finance 1.0.
 *
 * Сумма на цели (`goalsBudget`) с месяца `goalsFrom` делится по порядку ступеней `goalOrder`.
 * Ступени: очередь кредитов (`queue:<id>`), своя цель (`goal:<id>`), накопления (`savings`).
 * Состав очереди важнее стратегии: деньги уходят только названным кредитам, порядок внутри очереди
 * задаёт `LoanQueue.strategy` (`rate`, `small`, `free`, иначе порядок состава). Остаток суммы,
 * если очередь закрылась, идёт следующей ступени в том же месяце. Своя цель забирает остаток до
 * своей суммы `target` минус уже отложенное `savedTotal`; взнос приходит на её счёт `account`
 * в её день `day`, поэтому становится строкой календаря, книги и доступности. Накопления знают
 * сумму (`SUM`: `savingsTarget`) или дату (`DATE`: `savingsUntil`): отложенное это свои деньги на
 * счетах с галочкой накоплений, взносы уменьшают сумму на цели месяца и не двигают счета. Подушка
 * живёт по тем же месяцам снимка: её нужда это обязательные платежи и жизнь за `cushionMonths`
 * месяцев от нужного месяца, своя сумма сильнее расчёта, а отложенное это те же свои деньги на
 * счетах с галочкой накоплений, и подушка занимает их первой. Её взнос тоже строка календаря без
 * проводки: деньги остаются на счетах, жизнь месяца меньше.
 *
 * Прирост суммы на цели (`Profile.growth`) считается по базовому графику без адресной досрочки:
 * `FREED` добавляет всё, на сколько месячный платёж стал меньше базового (включая месяцы после
 * закрытия кредита), `AFTER_CLOSE` добавляет платёж со следующего месяца после закрытия.
 * Взятая из суммы на цели в жизнь запись `Profile.goalCuts` уменьшает сумму своего месяца и
 * всех следующих (последняя запись не позже месяца, как `Profile.goalCutOn`), но не ниже нуля.
 *
 * Сами назначения месяца становятся адресной досрочкой `FinanceCalendarPrepayPlan.assigned`,
 * поэтому идут через тот же FinanceCalendarDebt, что и остальные досрочки, и видны в графике,
 * календаре, книге и доступности. Старый движок и старые типы здесь не вызываются.
 */

/** Что это за ступень: очередь кредитов, своя цель, подушка или накопления. */
enum class FinanceGoalStepKind { QUEUE, GOAL, CARD_DEBT, CUSHION, SAVINGS }

/** Статус ступени на дороге. Других слов экран не пишет. */
enum class FinanceGoalStatus { NOW, QUEUED, DONE }

/** Одна часть ступени: кредит в очереди. [need] это сколько нужно в деньгах месяца, [saved] уже отложено. */
data class FinanceGoalPartNeed(
    val key: String,
    val title: String,
    val need: Kop,
    val saved: Kop = Kop(0),
)

/** Ступень порядка: у очереди частями идут кредиты, [capacity] значит цена части это остаток долга месяца. */
data class FinanceGoalStepNeed(
    val key: String,
    val kind: FinanceGoalStepKind,
    val title: String,
    val parts: List<FinanceGoalPartNeed>,
    val open: Boolean = false,
    val until: YearMonth? = null,
    val capacity: Boolean = false,
)

/** Один платёж месяца: какая ступень, какая её часть и сколько. */
data class FinanceGoalMove(
    val step: String,
    val part: String,
    val title: String,
    val ym: YearMonth,
    val amount: Kop,
)

/**
 * Месяц дороги: сумма на цели [budget] (своя плюс прирост), сколько освободилось [freed],
 * сколько закрылось платежей [closed] и куда ушли деньги [moves].
 */
data class FinanceGoalMonth(
    val ym: YearMonth,
    val budget: Kop,
    val freed: Kop = Kop(0),
    val closed: Kop = Kop(0),
    val moves: List<FinanceGoalMove> = emptyList(),
    /** Вклад каждого кредита в рост общего бюджета до сокращений. */
    val growthByLoan: Map<String, Kop> = emptyMap(),
) {
    /** Сколько ушло на цели в этом месяце. */
    val toGoals: Kop get() = Kop(moves.sumOf { it.amount.v })

    /** Остаток суммы на цели: он остаётся на счетах и на жизнь не уходит. */
    val left: Kop get() = Kop((budget.v - toGoals.v).coerceAtLeast(0L))
}

/** Итог одной части ступени. */
data class FinanceGoalPartResult(
    val key: String,
    val title: String,
    val need: Kop,
    val saved: Kop,
    val paid: Kop,
    val closedAt: YearMonth?,
) {
    /** Сколько ещё нужно. */
    val left: Kop get() = Kop((need.v - saved.v - paid.v).coerceAtLeast(0L))

    /** Сколько будет на счёте: отложенное плюс взносы дороги. */
    val total: Kop get() = Kop(saved.v + paid.v)
}

/** Итог ступени: нужно, отложено, сколько дадут по дороге и когда закроется. */
data class FinanceGoalStepResult(
    val key: String,
    val kind: FinanceGoalStepKind,
    val title: String,
    val need: Kop,
    val saved: Kop,
    val paid: Kop,
    val closedAt: YearMonth?,
    val status: FinanceGoalStatus,
    val parts: List<FinanceGoalPartResult>,
    val open: Boolean = false,
    /** Накопления «знаю дату»: сколько накопится к сроку по платежам дороги. null в других режимах. */
    val atDate: Kop? = null,
) {
    /** Сколько ещё нужно собрать: нужное минус уже отложенное. Это число человек видит в карточке. */
    val left: Kop get() = Kop((need.v - saved.v).coerceAtLeast(0L))

    /** Сколько останется нужно после взносов дороги: нужное минус отложенное и минус платежи плана. */
    val remaining: Kop get() = Kop((need.v - saved.v - paid.v).coerceAtLeast(0L))
}

/** Дорога целей из очередей: ступени по порядку и месяцы. */
data class FinanceGoalRoad(
    val steps: List<FinanceGoalStepResult> = emptyList(),
    val months: List<FinanceGoalMonth> = emptyList(),
) {
    fun step(key: String): FinanceGoalStepResult? = steps.firstOrNull { it.key == key }

    /** Месяц дороги по номеру месяца. */
    fun month(ym: YearMonth): FinanceGoalMonth? = months.firstOrNull { it.ym == ym }

    /** Очередь кредитов по месяцам: эти деньги становятся досрочкой в графике кредитов. */
    fun queueByMonth(): Map<YearMonth, Kop> = months.mapNotNull { m ->
        val amount = m.moves.filter { it.step.startsWith("queue:") }.sumOf { it.amount.v }
        if (amount > 0L) m.ym to Kop(amount) else null
    }.toMap()

    /** Очередь по кредитам: месяц, идентификатор кредита и сумма. */
    fun queueAssignments(): Map<YearMonth, Map<String, Kop>> = months.mapNotNull { m ->
        val byPart = LinkedHashMap<String, Long>()
        m.moves.filter { it.step.startsWith("queue:") }.forEach { move ->
            byPart[move.part] = (byPart[move.part] ?: 0L) + move.amount.v
        }
        if (byPart.isEmpty()) null else m.ym to byPart.mapValues { (_, v) -> Kop(v) }
    }.toMap()

    /** Движения своих целей и накоплений: идут взносами в календарь и книгу. */
    fun goalsByMonth(): Map<YearMonth, List<FinanceGoalMove>> = months.associate { m ->
        m.ym to m.moves.filterNot { it.step.startsWith("queue:") || it.step.startsWith("card:") }
    }

    /** Платежи цели погашения карты: месяц, идентификатор карты и сумма. */
    fun cardAssignments(): Map<YearMonth, Map<String, Kop>> = months.mapNotNull { m ->
        val byCard = LinkedHashMap<String, Long>()
        m.moves.filter { it.step.startsWith("card:") }.forEach { move ->
            val id = move.step.removePrefix("card:")
            byCard[id] = (byCard[id] ?: 0L) + move.amount.v
        }
        if (byCard.isEmpty()) null else m.ym to byCard.mapValues { (_, v) -> Kop(v) }
    }.toMap()

    /** Первая незакрытая ступень: только у неё статус «сейчас». */
    val current: FinanceGoalStepResult? get() = steps.firstOrNull { it.status == FinanceGoalStatus.NOW }
}

/**
 * Порядок кредитов внутри очереди (правило владельца 09.12, `B-403`): стратегия меняет только
 * порядок, за состав деньги не уходят. Незнакомое значение значит порядок состава, как записано.
 */
internal fun financeQueueOrder(queue: LoanQueue, loans: List<Loan>): List<LoanId> {
    val own = loans.filter { it.id in queue.loans }
    return when (queue.strategy) {
        "rate" -> own.sortedByDescending { it.rateBp.v }.map { it.id }
        "small" -> own.sortedBy { it.balance.v }.map { it.id }
        "free" -> own.sortedBy { l ->
            val p = l.payment.v
            if (p > 0L) l.balance.v * 1000L / p else Long.MAX_VALUE
        }.map { it.id }
        else -> queue.loans.filter { id -> own.any { it.id == id } }
    }
}

/** Разобранный план очередей: с какого месяца, какая сумма, какой прирост и в каком порядке ступени. */
internal data class FinanceQueuePlan(
    val from: YearMonth,
    val fixedBudget: Kop,
    val monthly: Map<YearMonth, Kop> = emptyMap(),
    val growth: GoalGrowth,
    /** Взятые из суммы на цели суммы: действует последняя запись не позже месяца. */
    val cuts: List<PrepayCut> = emptyList(),
    /** Активные ступени порядка: `queue:<id>` непустых очередей, `goal:<id>`, `card:<id>`,
     * `cushion` и настроенные `savings`. */
    val order: List<String>,
    /** Кредиты очереди в порядке погашения (состав или стратегия очереди). */
    val queueLoans: Map<String, List<LoanId>>,
    val queueNames: Map<String, String>,
    val loanNames: Map<String, String>,
    val contracts: Map<String, Loan> = emptyMap(),
    /** Цели погашения долга кредитной карты: ключ `card:<id>`, карта и название ступени. */
    val cardGoals: Map<String, FinanceCardGoal> = emptyMap(),
    /** Свои цели в порядке ступеней: цель, её сумма, отложенное, день взноса и счёт. */
    val goals: Map<String, FinanceGoalStep> = emptyMap(),
    /** Накопления в дороге: режим и его сумма либо срок. null значит ступень не настроена. */
    val savings: FinanceSavingsStep? = null,
    /** Подушка в дороге: срок и её настройки. null значит ступени `cushion` в порядке нет. */
    val cushion: FinanceCushionSpec? = null,
)

internal data class FinanceCardGoal(
    val cardId: String,
    val title: String,
)

/**
 * Своя цель в дороге: [need] это её сумма `target`, [saved] уже отложенное на день заведения
 * и по журналу взносов, [from] месяц, с которого цель встаёт в порядок (null значит с начала дороги).
 */
internal data class FinanceGoalStep(
    val key: String,
    val title: String,
    val need: Kop,
    val saved: Kop,
    val day: Int,
    val account: String,
    val from: YearMonth?,
)

/**
 * Накопления в дороге: «знаю сумму» копит до `target`, «знаю дату» копит весь остаток суммы
 * на цели до `until` включительно. Отложенное на сегодня приходит в дорогу отдельным числом:
 * это свои деньги на счетах с галочкой накоплений.
 */
internal data class FinanceSavingsStep(
    val mode: SavingsMode,
    val target: Kop? = null,
    val until: YearMonth? = null,
)

internal data class FinanceQueuePlanResult(
    val plan: FinanceQueuePlan? = null,
    val gaps: List<FinanceGap> = emptyList(),
)

/** Подушка в порядке ступеней: срок месяцев, своя жизнь и своя сумма (если заданы). */
internal data class FinanceCushionSpec(
    val count: Int,
    val ownLife: Kop? = null,
    val ownSum: Kop? = null,
)

/**
 * Подушка в дороге: срок, своя сумма и лента месяцев окна от даты расчёта. Нужда на сегодня и
 * на каждый месяц дороги одна: это окно [count] месяцев от даты расчёта или своя сумма. Так
 * ступень дороги и карточка подушки говорят одно число; когда окно сдвинется, его пересчитает
 * следующий снимок. [saved] это сколько подушка уже занимает из своих денег на счетах с
 * галочкой накоплений; у подушки нет отдельного счёта, её взнос остаётся на счетах.
 */
internal data class FinanceCushionRoad(
    val count: Int,
    val ownSum: Kop?,
    val timeline: List<FinanceCushionMonth>,
    val today: YearMonth,
    val saved: Kop,
) {
    /** Нужда на сегодня: ближайшие [count] месяцев от даты расчёта или своя сумма. */
    val needToday: Kop get() = financeCushionNeedAt(timeline, today, count, ownSum)

    /** Название ступени: «Подушка на 3 месяца». */
    val title: String get() = "Подушка на $count ${financeMonthsWord(count)}"
}

/**
 * Проверить и разобрать поля целей профиля. Возвращает blocking gap на всё, что не входит в срез:
 * сумма на цели без порядка, порядок без суммы,
 * неизвестный ключ порядка или кредит очереди. `goalCuts` принимаются: последняя запись не позже
 * месяца уменьшает сумму на цели этого и следующих месяцев. Накопления без суммы в режиме `SUM`
 * или без срока в режиме `DATE` в ленту не встают, как и в старом порядке. Без суммы на цели и без
 * полей целей возвращает пустой результат: обычный расчёт без дороги.
 */
internal fun financeQueuePlan(profile: Profile, asOf: Date, window: FinanceWindow): FinanceQueuePlanResult {
    val gaps = ArrayList<FinanceGap>()
    fun gap(detail: String) {
        gaps += FinanceGap(code = FinanceGapCode.PROFILE_FIELD_OUT_OF_SLICE, blocking = true, detail = detail)
    }

    val budget = profile.goalsBudget
    val goalFieldsUsed = profile.goalOrder.isNotEmpty() || profile.loanQueues.isNotEmpty() ||
        profile.goalsFrom != null || profile.growth != GoalGrowth.NONE ||
        profile.goalCuts.isNotEmpty()
    if (budget == null) {
        // Старый порядок целей без суммы на цели не gap: у каждой активной цели свой месячный
        // взнос, его считает FinanceLegacyGoals и projection. Очереди, прирост и взятое из
        // суммы без самой суммы по-прежнему не входят в срез.
        // Пустое поле в карточке снимает закрепление, сохраняя настройки стратегии.
        if (goalFieldsUsed && profile.allocSide != AllocSide.GOALS && !financeLegacyGoalsOnly(profile)) {
            gap("цели и очереди без суммы на цели не входят в срез")
        }
        return FinanceQueuePlanResult(gaps = gaps.toList())
    }
    // Ноль отключает взносы и оставляет остаток политике месяца. Сохранённые в старых
    // версиях месяц начала и очередь при этом допустимы.
    if (budget.v == 0L) return FinanceQueuePlanResult()
    if (budget.v < 0L) {
        gap("goalsBudget ${budget.v}: сумма на цели не может быть отрицательной")
        return FinanceQueuePlanResult(gaps = gaps.toList())
    }
    val from = maxOf(profile.startMonth, profile.goalsFrom ?: asOf.ym)
    val loanIds = profile.loans.mapTo(HashSet()) { it.id.v }
    val loanNames = LinkedHashMap<String, String>()
    for (loan in profile.loans) loanNames[loan.id.v] = loan.name
    val queueNames = LinkedHashMap<String, String>()
    val queueLoans = LinkedHashMap<String, List<LoanId>>()
    val goals = LinkedHashMap<String, FinanceGoalStep>()
    val cardGoals = LinkedHashMap<String, FinanceCardGoal>()
    var savings: FinanceSavingsStep? = null
    var cushion: FinanceCushionSpec? = null
    val seenQueues = HashSet<String>()
    for (queue in profile.loanQueues) {
        if (queue.id.isBlank()) {
            gap("очередь: пустой идентификатор")
            continue
        }
        if (!seenQueues.add(queue.id)) {
            gap("очередь ${queue.id}: повтор идентификатора")
            continue
        }
        if (queue.name.isBlank()) {
            gap("очередь ${queue.id}: пустое название")
            continue
        }
        val unknown = queue.loans.firstOrNull { it.v !in loanIds }
        if (unknown != null) {
            gap("очередь ${queue.id}: кредит ${unknown.v} не входит в профиль")
            continue
        }
        if (queue.loans.distinct().size != queue.loans.size) {
            gap("очередь ${queue.id}: кредит записан дважды")
            continue
        }
        // Пустая очередь не показывается и место на дороге не занимает.
        if (queue.loans.isEmpty()) continue
        queueNames["queue:" + queue.id] = queue.name
        queueLoans["queue:" + queue.id] = financeQueueOrder(queue, profile.loans)
    }
    val order = ArrayList<String>()
    for (key in profile.goalOrder.distinct()) {
        when {
            key == "cushion" -> {
                cushion = FinanceCushionSpec(
                    count = profile.cushionMonths.coerceAtLeast(0),
                    ownLife = profile.cushionLife?.takeIf { it.v > 0L },
                    ownSum = profile.cushionOwn,
                )
                order += key
            }
            key == "savings" -> {
                val mode = profile.savingsMode
                val target = profile.savingsTarget?.takeIf { it.v > 0L }
                val until = profile.savingsUntil
                when {
                    mode == SavingsMode.SUM && target == null -> Unit
                    mode == SavingsMode.DATE && until == null -> Unit
                    mode == SavingsMode.SUM -> {
                        savings = FinanceSavingsStep(mode = SavingsMode.SUM, target = target)
                        order += key
                    }
                    else -> {
                        savings = FinanceSavingsStep(mode = SavingsMode.DATE, until = until)
                        order += key
                    }
                }
            }
            key.startsWith("card:") -> {
                val id = key.removePrefix("card:")
                val acc = profile.accounts.firstOrNull {
                    it.id.v == id && it.kind == Account.Kind.CREDIT_CARD
                } ?: continue
                cardGoals[key] = FinanceCardGoal(acc.id.v, "Погашение долга: " + acc.name)
                order += key
            }
            key.startsWith("goal:") -> {
                // Ключ удалённой цели старый порядок просто пропускает: он неактивен.
                val goal = profile.goals.firstOrNull { "goal:" + it.id.v == key } ?: continue
                val account = goal.account
                if (account == null) {
                    gap("цель ${goal.id.v}: не задан счёт взноса")
                } else {
                    val acc = profile.accounts.firstOrNull { it.id == account }
                    if (acc == null) {
                        gap("цель ${goal.id.v}: счёт ${account.v} не входит в профиль")
                    } else if (acc.kind == Account.Kind.CREDIT_CARD) {
                        gap("цель ${goal.id.v}: взнос с кредитной карты не входит в срез")
                    }
                }
                if (goal.day !in 1..31) gap("цель ${goal.id.v}: день взноса ${goal.day}")
                if (goal.target.v < 0L) gap("цель ${goal.id.v}: сумма ${goal.target.v} отрицательная")
                if (gaps.isNotEmpty() || account == null) continue
                goals[key] = FinanceGoalStep(
                    key = key,
                    title = goal.name,
                    need = goal.target,
                    saved = goal.savedTotal(),
                    day = goal.day,
                    account = account.v,
                    from = goal.from?.let { firstGoalMonth(it, goal.day) },
                )
                order += key
            }
            key.startsWith("queue:") -> {
                if (queueLoans.containsKey(key)) order += key
            }
            else -> gap("порядок целей: неизвестный ключ $key")
        }
    }
    if (gaps.isNotEmpty()) return FinanceQueuePlanResult(gaps = gaps.toList())
    return FinanceQueuePlanResult(
        plan = FinanceQueuePlan(
            from = from,
            fixedBudget = budget,
            monthly = profile.journalTargets.associate { it.ym to it.amount },
            growth = profile.growth,
            cuts = profile.goalCuts,
            order = order,
            queueLoans = queueLoans,
            queueNames = queueNames,
            loanNames = loanNames,
            contracts = profile.loans.associateBy { it.id.v },
            goals = goals,
            cardGoals = cardGoals,
            savings = savings,
            cushion = cushion,
        ),
    )
}

/**
 * Дорога очередей на месяцах [months] (от `goalsFrom` до конца расчётного горизонта).
 *
 * [actual] это график с текущими назначениями, [base] базовый график без адресной досрочки:
 * по разнице их платежей и закрытий считается прирост суммы на цели. [loans] дают долг на
 * сегодня и месяц закрытия для итогов ступеней. [today] это месяц даты расчёта.
 * [savingsSaved] это свои деньги на счетах с галочкой накоплений на дату расчёта: они уже
 * отложены и вычитаются из суммы накоплений.
 * [cushion] это подушка в дороге: её нужда на сегодня, отложенное и срок. Её взнос
 * занимает ту же сумму на цели месяца, что и другие ступени, а деньги остаются на счетах.
 * [cardNeed] это долг карты перед плановым платежом цели по месяцам: он пересчитывается
 * после каждой сверки и задаёт нужду ступени `card:<id>`.
 */
internal fun financeQueueRoad(
    plan: FinanceQueuePlan,
    months: List<YearMonth>,
    actual: List<FinanceLoanScheduleRow>,
    base: List<FinanceLoanScheduleRow>,
    loans: List<FinanceLoanSummary>,
    today: YearMonth,
    savingsSaved: Kop = Kop(0),
    cushion: FinanceCushionRoad? = null,
    cards: List<FinanceCardSummary> = emptyList(),
    cardSchedule: List<FinanceCardScheduleRow> = emptyList(),
    cardNeed: Map<YearMonth, Map<String, Kop>> = emptyMap(),
): FinanceGoalRoad {
    if (months.isEmpty()) return FinanceGoalRoad()
    val actualBy = HashMap<Pair<YearMonth, String>, FinanceLoanScheduleRow>()
    for (row in actual) actualBy[row.ym to row.loanId.v] = row
    val baseBy = HashMap<Pair<YearMonth, String>, FinanceLoanScheduleRow>()
    for (row in base) baseBy[row.ym to row.loanId.v] = row

    val paid = HashMap<String, Long>()
    val closedParts = HashMap<String, YearMonth>()
    val roadMonths = ArrayList<FinanceGoalMonth>(months.size)

    // В месяц закрытия платёж уже потрачен. Со следующего месяца он остаётся
    // в плане даже после конца исходного графика. Последний взнос бывает неполным.
    val released = mutableMapOf<String, Long>()
    // Освободившиеся платежи копятся по кредитам: уменьшение платежа остаётся в сумме на цели
    // и после того, как исходный график кредита закончился.
    val freedByLoan = LinkedHashMap<String, Long>()
    // Если взносы начнутся позже, учитываем кредит, закрытый между стартом плана и первым взносом.
    if (plan.growth != GoalGrowth.NONE) {
        for (row in actual) {
            if (row.ym >= months.first() || !row.closed || row.opening.v <= 0L) continue
            val id = row.loanId.v
            val payment = plan.contracts[id]?.paymentOn(row.date)?.v ?: 0L
            if (payment > 0L) {
                released[id] = payment
                if (plan.growth == GoalGrowth.FREED) freedByLoan[id] = payment
            }
        }
    }
    var closed = released.values.sum()
    for (ym in months) {
        val growthByLoan = when (plan.growth) {
            GoalGrowth.NONE -> emptyMap<String, Long>()
            GoalGrowth.AFTER_CLOSE -> released
            GoalGrowth.FREED -> freedByLoan
        }.toMutableMap()
        var diff = 0L
        val closedNow = ArrayList<Pair<String, Long>>()
        if (plan.growth != GoalGrowth.NONE) {
            for (id in plan.loanNames.keys) {
                val b = baseBy[ym to id]
                val a = actualBy[ym to id]
                val bp = b?.payment?.v ?: 0L
                val ap = a?.payment?.v ?: 0L
                val change = if (bp > ap) bp - ap else 0L
                if (change > 0L) diff += change
                val justClosed = a != null && a.closed && a.opening.v > 0L && id !in released
                if (plan.growth == GoalGrowth.FREED) {
                    val prev = freedByLoan[id] ?: 0L
                    if (id !in released && change > prev) {
                        growthByLoan[id] = change
                        if (!justClosed) freedByLoan[id] = change
                    }
                }
                if (justClosed) {
                    val payment = plan.contracts[id]?.paymentOn(a!!.date)?.v ?: bp
                    released[id] = payment
                    closedNow += id to payment
                }
            }
        }
        val freed = if (plan.growth == GoalGrowth.FREED) growthByLoan.values.sum() else diff
        val add = when (plan.growth) {
            GoalGrowth.NONE -> 0L
            GoalGrowth.FREED -> freed
            GoalGrowth.AFTER_CLOSE -> closed
        }
        // Взятое в жизнь уменьшает сумму своего месяца и следующих: действует последняя запись
        // не позже месяца (Profile.goalCutOn). Ноль значит «на цели ничего не распределяем».
        val cut = plan.cuts.filter { it.ym <= ym }.maxByOrNull { it.ym }?.amount?.v ?: 0L
        val budget = plan.monthly[ym]?.v
            ?: if (plan.fixedBudget.v <= 0L) 0L else (plan.fixedBudget.v + add - cut).coerceAtLeast(0L)
        var left = budget
        val moves = ArrayList<FinanceGoalMove>()
        if (left > 0L) {
            for (key in plan.order) {
                if (left <= 0L) break
                if (key == "cushion") {
                    val cu = cushion ?: continue
                    val need = cu.needToday
                    val cushionLeft = (need.v - cu.saved.v - (paid[key] ?: 0L)).coerceAtLeast(0L)
                    if (cushionLeft <= 0L) continue
                    val take = minOf(left, cushionLeft)
                    paid[key] = (paid[key] ?: 0L) + take
                    left -= take
                    moves += FinanceGoalMove(key, key, cu.title, ym, Kop(take))
                    if (cu.saved.v + (paid[key] ?: 0L) >= need.v) closedParts[key] = ym
                    continue
                }
                if (key == "savings") {
                    val step = plan.savings ?: continue
                    when (step.mode) {
                        SavingsMode.SUM -> {
                            val target = step.target ?: continue
                            val savingsLeft = (target.v - savingsSaved.v - (paid[key] ?: 0L)).coerceAtLeast(0L)
                            if (savingsLeft <= 0L) continue
                            val take = minOf(left, savingsLeft)
                            paid[key] = (paid[key] ?: 0L) + take
                            left -= take
                            moves += FinanceGoalMove(key, key, "Накопления", ym, Kop(take))
                            if (savingsSaved.v + (paid[key] ?: 0L) >= target.v) closedParts[key] = ym
                        }
                        SavingsMode.DATE -> {
                            val until = step.until ?: continue
                            if (ym > until) continue
                            val take = left
                            if (take <= 0L) continue
                            paid[key] = (paid[key] ?: 0L) + take
                            left = 0L
                            moves += FinanceGoalMove(key, key, "Накопления", ym, Kop(take))
                        }
                    }
                    continue
                }
                val cardGoal = plan.cardGoals[key]
                if (cardGoal != null) {
                    val debt = cardNeed[ym]?.get(cardGoal.cardId) ?: Kop(0)
                    if (debt.v <= 0L) continue
                    val take = minOf(left, debt.v)
                    if (take <= 0L) continue
                    paid[key] = (paid[key] ?: 0L) + take
                    left -= take
                    moves += FinanceGoalMove(key, cardGoal.cardId, cardGoal.title, ym, Kop(take))
                    if (take >= debt.v) closedParts[key] = ym
                    continue
                }
                val goal = plan.goals[key]
                if (goal != null) {
                    if (goal.from != null && ym < goal.from) continue
                    val goalLeft = (goal.need.v - goal.saved.v - (paid[key] ?: 0L)).coerceAtLeast(0L)
                    if (goalLeft <= 0L) continue
                    val take = minOf(left, goalLeft)
                    paid[key] = (paid[key] ?: 0L) + take
                    left -= take
                    moves += FinanceGoalMove(key, key, goal.title, ym, Kop(take))
                    if (take >= goalLeft) closedParts[key] = ym
                    continue
                }
                val ids = plan.queueLoans[key] ?: continue
                // Цена части очереди это остаток долга до досрочки этого месяца: остаток после
                // платежа плюс уже назначенная в этом месяце досрочка (graph closing + prepay).
                val parts = ArrayList<FinanceGoalPartNeed>()
                for (id in ids) {
                    val row = actualBy[ym to id.v] ?: continue
                    val capacity = Kop((row.closing.v + row.prepaid.v).coerceAtLeast(0L))
                    if (capacity.v <= 0L) continue
                    parts += FinanceGoalPartNeed(
                        key = id.v,
                        title = plan.loanNames[id.v] ?: id.v,
                        need = capacity,
                    )
                }
                if (parts.isEmpty()) continue
                val stepLeft = parts.sumOf { it.need.v }
                var give = minOf(left, stepLeft)
                if (give <= 0L) continue
                for (part in parts) {
                    if (give <= 0L) break
                    val partLeft = part.need.v
                    if (partLeft <= 0L) continue
                    val take = minOf(give, partLeft)
                    paid[part.key] = (paid[part.key] ?: 0L) + take
                    give -= take
                    left -= take
                    val move = FinanceGoalMove(key, part.key, part.title, ym, Kop(take))
                    moves += move
                    if (take >= partLeft) closedParts[part.key] = ym
                }
            }
        }
        val availableFromNextMonth = released.values.sum()
        roadMonths += FinanceGoalMonth(
            ym = ym,
            budget = Kop(budget),
            freed = Kop(freed),
            closed = Kop(closed),
            moves = moves,
            growthByLoan = if (plan.monthly.containsKey(ym)) emptyMap() else growthByLoan.mapValues { Kop(it.value) },
        )
        if (plan.growth == GoalGrowth.FREED) {
            for ((id, payment) in closedNow) {
                freedByLoan[id] = maxOf(freedByLoan[id] ?: 0L, payment)
            }
        }
        closed = availableFromNextMonth
    }

    // Итоги ступеней: числа на сегодня, взносы дороги и месяц закрытия по графику.
    val todayYm = today
    val steps = ArrayList<FinanceGoalStepResult>()
    for (key in plan.order) {
        if (key == "cushion") {
            val cu = cushion ?: continue
            val need = cu.needToday
            val paidSum = Kop(paid[key] ?: 0L)
            val closedAt = closedParts[key]
            val factDone = need.v - cu.saved.v <= 0L
            val roadDone = closedAt != null && closedAt <= todayYm
            steps += FinanceGoalStepResult(
                key = key,
                kind = FinanceGoalStepKind.CUSHION,
                title = cu.title,
                need = need,
                saved = cu.saved,
                paid = paidSum,
                closedAt = closedAt,
                status = if (factDone || roadDone) FinanceGoalStatus.DONE else FinanceGoalStatus.QUEUED,
                parts = listOf(
                    FinanceGoalPartResult(key, cu.title, need, cu.saved, paidSum, closedAt),
                ),
            )
            continue
        }
        if (key == "savings") {
            val step = plan.savings ?: continue
            val paidSum = Kop(paid[key] ?: 0L)
            when (step.mode) {
                SavingsMode.SUM -> {
                    val need = step.target ?: continue
                    val closedAt = closedParts[key]
                    val factDone = need.v - savingsSaved.v <= 0L
                    val roadDone = closedAt != null && closedAt <= todayYm
                    val done = factDone || roadDone
                    steps += FinanceGoalStepResult(
                        key = key,
                        kind = FinanceGoalStepKind.SAVINGS,
                        title = "Накопления",
                        need = need,
                        saved = savingsSaved,
                        paid = paidSum,
                        closedAt = closedAt,
                        status = if (done) FinanceGoalStatus.DONE else FinanceGoalStatus.QUEUED,
                        parts = listOf(
                            FinanceGoalPartResult(key, "Накопления", need, savingsSaved, paidSum, closedAt),
                        ),
                    )
                }
                SavingsMode.DATE -> {
                    val until = step.until ?: continue
                    val need = Kop(savingsSaved.v + paidSum.v)
                    val closedAt = until
                    steps += FinanceGoalStepResult(
                        key = key,
                        kind = FinanceGoalStepKind.SAVINGS,
                        title = "Накопления",
                        need = need,
                        saved = savingsSaved,
                        paid = paidSum,
                        closedAt = closedAt,
                        status = if (until <= todayYm) FinanceGoalStatus.DONE else FinanceGoalStatus.QUEUED,
                        parts = listOf(
                            FinanceGoalPartResult(key, "Накопления", need, savingsSaved, paidSum, closedAt),
                        ),
                        atDate = need,
                    )
                }
            }
            continue
        }
        val cardGoal = plan.cardGoals[key]
        if (cardGoal != null) {
            val debtToday = cards.firstOrNull { it.id.v == cardGoal.cardId }?.debt ?: Kop(0)
            val closedAt = if (debtToday.v <= 0L) null else cardSchedule
                .filter { it.cardId.v == cardGoal.cardId && it.ym >= todayYm }
                .firstOrNull { it.closing.v <= 0L }?.ym
            val done = debtToday.v <= 0L
            steps += FinanceGoalStepResult(
                key = key,
                kind = FinanceGoalStepKind.CARD_DEBT,
                title = cardGoal.title,
                need = debtToday,
                saved = Kop(0),
                paid = Kop(0),
                closedAt = closedAt,
                status = if (done) FinanceGoalStatus.DONE else FinanceGoalStatus.QUEUED,
                parts = listOf(
                    FinanceGoalPartResult(cardGoal.cardId, cardGoal.title, debtToday, Kop(0), Kop(0), closedAt),
                ),
            )
            continue
        }
        val goal = plan.goals[key]
        if (goal != null) {
            // Цель ещё не встала в порядок к концу дороги: старого правила «показывать с первого
            // месяца» у неё нет, до своего месяца она в ленте не участвует.
            val last = months.lastOrNull()
            if (goal.from != null && (last == null || last < goal.from)) continue
            val paidSum = Kop(paid[key] ?: 0L)
            val closedAt = closedParts[key]
            val part = FinanceGoalPartResult(
                key = key,
                title = goal.title,
                need = goal.need,
                saved = goal.saved,
                paid = paidSum,
                closedAt = closedAt,
            )
            val factDone = goal.need.v - goal.saved.v <= 0L
            val roadDone = closedAt != null && closedAt <= todayYm
            val done = factDone || roadDone
            steps += FinanceGoalStepResult(
                key = key,
                kind = FinanceGoalStepKind.GOAL,
                title = goal.title,
                need = goal.need,
                saved = goal.saved,
                paid = paidSum,
                closedAt = closedAt,
                status = if (done) FinanceGoalStatus.DONE else FinanceGoalStatus.QUEUED,
                parts = listOf(part),
            )
            continue
        }
        val ids = plan.queueLoans[key] ?: continue
        val parts = ids.mapNotNull { id ->
            val summary = loans.firstOrNull { it.id == id } ?: return@mapNotNull null
            val debt = summary.balanceOn
            if (debt.v <= 0L) return@mapNotNull null
            FinanceGoalPartNeed(key = id.v, title = summary.name, need = debt)
        }
        val need = Kop(parts.sumOf { it.need.v })
        val paidSum = Kop(parts.sumOf { paid[it.key] ?: 0L })
        val partResults = parts.map { p ->
            FinanceGoalPartResult(
                key = p.key,
                title = p.title,
                need = p.need,
                saved = p.saved,
                paid = Kop(paid[p.key] ?: 0L),
                closedAt = closedParts[p.key],
            )
        }
        val closedAt = ids.mapNotNull { id -> loans.firstOrNull { it.id == id }?.closedOn }.maxOrNull()
            ?: partResults.mapNotNull { it.closedAt }.maxOrNull()
        val factDone = partResults.all { it.need.v - it.saved.v <= 0L }
        val roadDone = closedAt != null && closedAt <= todayYm
        val done = factDone || roadDone
        steps += FinanceGoalStepResult(
            key = key,
            kind = FinanceGoalStepKind.QUEUE,
            title = plan.queueNames[key] ?: key,
            need = need,
            saved = Kop(0),
            paid = paidSum,
            closedAt = closedAt,
            status = if (done) FinanceGoalStatus.DONE else FinanceGoalStatus.QUEUED,
            parts = partResults,
        )
    }
    val firstOpen = steps.indexOfFirst { it.status != FinanceGoalStatus.DONE }
    val statuses = steps.mapIndexed { index, step ->
        if (step.status == FinanceGoalStatus.DONE || index != firstOpen) step
        else step.copy(status = FinanceGoalStatus.NOW)
    }
    return FinanceGoalRoad(steps = statuses, months = roadMonths)
}

/**
 * Прогноз цели, которую добавляют в конец ленты: когда наберётся и сколько будет к сроку.
 *
 * Числа берутся из дороги снимка ([FinanceGoalRoad.months]): верхние ступени забирают своё, новая
 * цель получает остаток месяца `left`. Второго расчёта денег нет. Когда сумма на цели не задана,
 * дороги в снимке нет, и месяц даёт свободные деньги после обязательных и жизни:
 * `FinanceMonthMoney.free - FinanceMonthMoney.level` (не ниже нуля), как прежнее правило
 * `GoalMonthMoney.budget(null)`. У заблокированного снимка прогноза нет: null.
 *
 * [left] это остаток суммы цели после [saved]; ноль значит уже набрано (месяц набора [from]).
 * [until] задаёт срок: [FinanceGoalForecast.atUntil] это отложенное плюс взносы дороги по срок
 * включительно; если дорога кончилась раньше срока, берётся накопленное за дорогу.
 */
data class FinanceGoalForecast(
    /** Сколько месяцев идёт набор до месяца [finish] включительно; ноль значит уже набрано. */
    val months: Int,
    /** Месяц набора суммы; null значит по текущему порядку ленты сумма не набирается. */
    val finish: YearMonth?,
    /** Сколько будет отложено к месяцу [until] включительно, если срок задан. */
    val atUntil: Kop?,
)

/** Первое плановое списание не может предшествовать дате начала цели. */
fun firstGoalMonth(start: Date, day: Int): YearMonth =
    if (start.ym.day(day.coerceIn(1, 31)) < start) start.ym.next() else start.ym

fun financeGoalForecast(
    snapshot: FinanceSnapshot,
    need: Kop,
    saved: Kop,
    until: YearMonth? = null,
    from: YearMonth = snapshot.asOf.ym,
    step: String? = null,
): FinanceGoalForecast? {
    if (snapshot.blocked) return null
    val left = (need.v - saved.v).coerceAtLeast(0L)
    if (left <= 0L) return FinanceGoalForecast(0, from, until?.let { Kop(minOf(saved.v, need.v)) })
    val road = snapshot.goalRoad.months
    val items: List<Pair<YearMonth, Kop>> = if (road.isNotEmpty()) {
        // При правке доступны деньги самой цели и всех ступеней ниже неё.
        val steps = snapshot.goalRoad.steps
        val index = if (step == null) -1 else steps.indexOfFirst { it.key == step }
        val earlier = if (index < 0) null else steps.take(index).map { it.key }.toSet()
        road.filter { it.ym >= from }.map { month ->
            val room = if (earlier == null) month.left else {
                val taken = month.moves.sumOf { if (it.step in earlier) it.amount.v else 0L }
                Kop((month.budget.v - taken).coerceAtLeast(0L))
            }
            month.ym to room
        }
    } else {
        snapshot.months.filter { it.ym >= from }.map { m ->
            val money = financeMonthMoney(snapshot, m.ym)
            m.ym to Kop(((money?.free?.v ?: 0L) - (money?.level?.v ?: 0L)).coerceAtLeast(0L))
        }
    }
    var acc = 0L
    var finish: YearMonth? = null
    var atUntil: Kop? = until?.let { saved }
    var monthCount = 0
    for ((ym, room) in items) {
        if (finish == null) {
            acc += minOf(room.v, (left - acc).coerceAtLeast(0L))
            monthCount++
            if (acc >= left) finish = ym
        }
        if (until != null && ym <= until) atUntil = Kop(saved.v + acc)
    }
    return FinanceGoalForecast(monthCount, finish, atUntil)
}
