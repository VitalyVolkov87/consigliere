package com.wolfpaw.consigliere.core.finance

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.divRound
import com.wolfpaw.consigliere.core.model.ClosedPart
import com.wolfpaw.consigliere.core.model.FixedSide
import com.wolfpaw.consigliere.core.model.GoalGrowth
import com.wolfpaw.consigliere.core.model.Profile
import com.wolfpaw.consigliere.core.model.RemainderPolicy
import com.wolfpaw.consigliere.core.model.alignTimeline

/**
 * Единая дверь чистого финансового ядра 1.0 (первый вертикальный срез).
 *
 * Путь расчёта целиком новый: Profile -> projectFinance (календарь, ручные операции и сверки
 * через FinanceOperations и FinanceLedger) -> FinanceJournal.walkMonths -> FinanceParts.allocate
 * и FinanceWorking.compute -> FinanceAvailability.computeHorizon -> FinanceSnapshot. Старый
 * Engine, его MoneyView, MonthBudget и мосты не вызываются; в пакете core.finance нет их импортов.
 *
 * Границы среза подробно перечислены у projectFinance. Коротко: рублёвые обычные счета,
 * начало плана из остатков счетов (startMoney при одном счёте, Account.balance при нескольких;
 * счета с галочкой накоплений вне свободных денег), полные срезы наблюдений на конец дня, ручные Op видов
 * SPEND / INCOME / REFUND / TRANSFER, OneOff SPEND / INCOME / CARD_PAY и любое число Bill с
 * историей суммы, периодичностью, границами месяцев и зажатием дня по месяцу. Одна работа с
 * регулярным окладом и
 * базовыми условиями своего графика: листки, аванс и зарплата, районный и северный
 * коэффициенты, НДФЛ 13 процентов; особые условия дают blocking gap. Месяц без плановых движений получает
 * явное нулевое движение на последний день: оно не трата и не меняет ни остатка, ни границы
 * ограничителя, но без него FinanceBalance.ceiling падает на require. Простые кредиты профиля
 * считает FinanceLoans через FinanceCalendarDebt: их платежи входят в календарь, книгу, сверки
 * и доступность, а остаток на дату и строки графика есть в снимке. Узкий срез кредитных карт
 * считает FinanceCreditCards: известный долг, лимит и условия карты без льготы и выписок,
 * покупки и взносы; свои деньги карты идут в счета и книгу, взносы в календарь, а сводка и
 * месячный график карт есть в снимке. Льгота, история, выписки, снятие, возврат и расхождение
 * сверки дают `CREDIT_CARD_OUT_OF_SLICE`. Всё, что вне границ,
 * возвращает FinanceGap с blocking = true и пустой снимок: молчаливого нуля и старого
 * результата нет.
 *
 * Окно задаётся [FinanceWindow]: [FinanceWindow.months] месяцев показывает снимок начиная с
 * месяца [asOf], [FinanceWindow.span] месяцев смотрит ограничитель каждого месяца. Календарь
 * строится на months + span - 1 месяцев. Капитала, диспетчера и прошлых месяцев
 * в этом срезе нет. Из целей поддержаны очереди досрочного погашения и свои цели: сумма на цели
 * с месяца `goalsFrom` делится по порядку `goalOrder`, назначения очередей идут адресной
 * досрочкой в график кредитов, а взносы своих целей приходят на их счёт в их день и входят в
 * календарь, книгу и счета. Прирост (`growth`) считается по базовому графику; раскладка
 * повторяется до совпадения назначений. Дорога видна в [FinanceSnapshot.goalRoad]. Взятое из
 * суммы на цели `goalCuts` уменьшает сумму своего месяца и следующих. Подушка, накопления и свои
 * цели идут по порядку ступеней: подушка берёт свои деньги со счетов с галочкой накоплений первой,
 * её нужда это обязательные и жизнь за `cushionMonths` месяцев, а взнос подушки и накоплений
 * остаётся строкой календаря без проводки. Подушка снимка и ступень дороги это одно число.
 *
 * Политика нехватки FIN-SHORTAGE режет регулярную досрочку профиля: `CUT_LIFE` уменьшает её на
 * нехватку месяца (отрицательный предел строки), `CUT_PREPAY` отдаёт ей только остаток стартовых
 * денег и дохода месяца после обязательного. Пробный проход с полной досрочкой даёт потолки,
 * второй проход того же projectFinance их исполняет; снимок наружу один.
 *
 * Доходы сверх работы считает FinanceIncomes: источники дохода с налогом 28-го числа следующего
 * месяца, пенсии с индексациями и разовые доходы OneOff INCOME идут в календарь, книгу, сверки,
 * счета и доступность, а их строки есть в снимке ([FinanceSnapshot.receipts]).
 * Серии повторов считает FinanceSeries: версии условий и исключения по исходной дате дают
 * вхождения траты, дохода и перевода в календарь, книгу, сверки, счета и доступность, а сами
 * вхождения есть в снимке ([FinanceSnapshot.seriesEntries]).
 *
 * Факты плановых строк [Profile.facts] применяет FinanceFacts: сумма и дата строки заменяются
 * фактом, нулевой факт убирает строку, а факт без плановой строки даёт blocking gap
 * [FinanceGapCode.FACT_OUT_OF_SLICE]. Факт меняет движение денег, а не начисление и не график.
 * Факты расчётных листков [Profile.payslipFacts] отдаются в снимке
 * ([FinanceSnapshot.payslipFacts]) как данные экрана «Листок» и чисел не меняют.
 *
 * Части месяца режутся по датам выплат: аванс и зарплата каждой работы из её последних условий
 * открывают новый период в свой день (без календарного переноса, как B-601), а свой список
 * [Profile.periodDays] заменяет даты выплат. Часть, открытая выплатой, знает её вид
 * ([FinancePartOpener]). В первый месяц начало это [Profile.startDate], а не первое число.
 * Закрытые части месяца [Profile.closedParts] - снимок прошлого: границы и лимит части
 * заморожены, жизнь месяца не ниже суммы закрытых частей, открытые промежутки делят остаток
 * по дням ([FinanceParts.allocate]), а потраченное и покупки разносятся по датам частей.
 * Закрытые части прошлого до окна на снимок не влияют.
 */
class FinanceEngine private constructor(
    private val window: FinanceWindow,
    private val priorEstimate: Kop,
    private val historicalLimits: Map<YearMonth, Kop> = emptyMap(),
) {
    constructor(window: FinanceWindow = FinanceWindow()) : this(window, Kop(0))

    internal fun history(profile: Profile, day: Date, limit: Kop?): FinanceSnapshot {
        val fixed = if (limit == null) emptyMap() else mapOf(day.ym to limit)
        return FinanceEngine(window, Kop(0), fixed).calculate(profile, day)
    }

    /**
     * Единственная дверь. Дата и профиль снаружи; время, файлы и сеть не читаются.
     *
     * При любом blocking gap снимок всё равно возвращается, но его календарь, месяцы, сверки,
     * счета и доступность пусты, а remaining и availableNow равны null.
     */
    fun calculate(profile: Profile, asOf: Date): FinanceSnapshot {
        if (window.months !in 1..240 || window.span !in 1..240 || profile.startDate > asOf) {
            return calculateWindow(profile, asOf)
        }
        val monthsToClose = mutableListOf<ClosedPart>()
        val prior = unreportedBudget(profile, asOf, monthsToClose)
        val calculated = FinanceEngine(window, prior, historicalLimits).calculateWindow(profile, asOf)
        val snapshot = if (calculated.blocked || monthsToClose.isEmpty()) calculated
            else calculated.copy(priorClosed = monthsToClose.toList())
        if (snapshot.blocked || window.months >= 13) return snapshot
        // У короткой выдачи тот же контрольный календарь, включая покупки за её краем.
        val horizon = FinanceEngine(FinanceWindow(13, window.span), prior, historicalLimits).calculateWindow(profile, asOf)
        return snapshot.copy(availability = horizon.availability)
    }

    /** Прогноз не превращается в экономию при смене месяца. Физические остатки не меняем.
     * Сверка заменяет оценку. При пропуске нескольких месяцев учитываем остаток каждого
     * назначения, уже названные траты входят в used и повторно не вычитаются.
     */
    private fun unreportedBudget(profile: Profile, asOf: Date, pending: MutableList<ClosedPart>): Kop {
        val through = asOf.ym.first.plusDays(-1L)
        if (profile.startDate > through) return Kop(0)
        val ids = profile.accounts.filterNot { it.savings }.mapTo(mutableSetOf()) { it.id }
        if (ids.isEmpty()) return Kop(0)
        val last = profile.observations.map { it.forLedger() }.filter { it.date <= asOf.ym.first && it.account in ids }
            .groupBy { it.date }.filterValues { batch -> batch.map { it.account }.distinct().size == ids.size }
            .keys.maxOrNull()
        // Полная сверка заменяет денежную оценку. Она не завершает запись истории.
        val settledThrough = last != null && last >= through
        val anchor = when {
            settledThrough -> through.ym
            last == null -> profile.startMonth
            last == last.ym.last && profile.closedParts.none { it.start.ym == last.ym } -> last.ym.next()
            else -> last.ym
        }
        if (settledThrough && completedMonthCap(profile, anchor,
                profile.closedParts.filter { it.start.ym == anchor }) != null) return Kop(0)
        val count = (asOf.y - anchor.y) * 12 + asOf.m - anchor.m
        if (count !in 1..240) return Kop(0)
        val cutoff = anchor.last
        val before = profile.copy(
            observations = profile.observations.filter { it.date <= cutoff },
            closedParts = profile.closedParts.filter { it.end < cutoff },
            ops = profile.ops.filter { it.date <= cutoff || it.recordedAt <= cutoff },
        )
        val frozen = profile.closedParts.groupBy { it.start.ym }
        val locked = frozen.mapNotNull { (ym, parts) ->
            if (ym.last > through) null else completedMonthCap(profile, ym, parts)?.let { ym to it }
        }.toMap()
        val old = FinanceEngine(FinanceWindow(count, window.span), Kop(0), locked).calculateWindow(before, cutoff)
        if (old.blocked) return Kop(0)
        var previous = 0L
        for (m in old.months) {
            val closed = frozen[m.ym].orEmpty()
            val limit = locked[m.ym]?.v ?: m.row.cap.v
            if (m.ym !in locked) {
                val plans = financePartPlans(m.ym, closed, profile).filter { it.allotted == null }
                val open = plans.map { part ->
                    FinanceOpenPart((part.end.epochDay - part.start.epochDay + 1).toInt(),
                        Kop(m.plannedSpends.filter { it.date in part.start..part.end }.sumOf { it.amount.v }))
                }
                val portions = FinanceParts.allocate(Kop(limit), closed.map { it.allotted }, open,
                    profile.minFreeOn(m.ym) ?: Kop(0), m.ym.days)
                for ((i, part) in plans.withIndex()) {
                    if (closed.none { it.start <= part.end && it.end >= part.start }) {
                        pending += ClosedPart(part.start, part.end, portions[i].allotted, asOf,
                            if (part.end == m.ym.last) Kop(limit) else null)
                    }
                }
            }
            if (last != null && last >= m.ym.last) continue
            val later = profile.ops.filter { it.date.ym == m.ym && it.date > cutoff && it.recordedAt > cutoff }
                .sumOf { if (it.kind == com.wolfpaw.consigliere.core.model.OpKind.SPEND) -it.amount.v else 0L }
            previous += (limit - m.row.used.v - later).coerceAtLeast(0L)
        }
        return Kop(previous)
    }

    private fun calculateWindow(input: Profile, asOf: Date): FinanceSnapshot {
        val source = input.rubleWindow(asOf) ?: return blockedSnapshot(asOf, listOf(FinanceGap(
            if (input.accounts.any { it.currency != "RUB" && it.kind == com.wolfpaw.consigliere.core.model.Account.Kind.CREDIT_CARD })
                FinanceGapCode.CREDIT_CARD_OUT_OF_SLICE else FinanceGapCode.ACCOUNT_OUT_OF_SLICE,
            detail = "Проверьте счёт и курс на дату расчёта. Неизвестная валюта, смена валюты или валютный кредит не поддерживаются.")))
        // Будущие назначения за границей расчёта остаются в профиле. Длинный план их увидит.
        val profile = if (window.months !in 1..240 || window.span !in 1..240) source else {
            val end = asOf.ym.shiftBy(window.calculationMonths - 1).last
            source.copy(oneOffs = source.oneOffs.filter { it.date <= end },
                ops = source.ops.filter { it.date <= end || it.date <= it.recordedAt })
        }
        val queueResult = financeQueuePlan(profile, asOf, window)
        if (queueResult.gaps.isNotEmpty()) return blockedSnapshot(asOf, queueResult.gaps)
        // Профиль, дата и окно неизменны между проходами одного прогноза.
        // В другой расчёт (в том числе исторический) результаты не переносятся.
        val shared = ProjectionInputs(profile, asOf, window)
        val plan = queueResult.plan
        if (plan == null) {
            var projection = projectFinance(profile, asOf, window, shared = shared)
            if (projection.gaps.isNotEmpty()) return blockedSnapshot(asOf, projection.gaps)
            // Политика нехватки режет только регулярную досрочку профиля: пробный проход с полной
            // досрочкой показывает, где месяцу не хватает денег, и досрочка этих месяцев получает
            // потолок. Второго расчёта в снимке нет: потолок становится входом того же projectFinance,
            // а наружу выходит один FinanceSnapshot.
            var prepayCap = emptyMap<YearMonth, Kop>()
            if (profile.prepay.v > 0L) {
                val probeRows = monthRows(profile, projection, asOf)
                if (probeRows != null) {
                    prepayCap = financeShortageCaps(profile, asOf, probeRows, projection.loanSchedule)
                    if (prepayCap.isNotEmpty()) {
                        projection = projectFinance(profile, asOf, window, shared = shared, prepayCap = prepayCap)
                        if (projection.gaps.isNotEmpty()) return blockedSnapshot(asOf, projection.gaps)
                    }
                }
            }
            val policy = profile.remainderPolicy
            val reason = if (policy == RemainderPolicy.NONE) null else financeRemainderReason(profile)
            if (policy == RemainderPolicy.PREPAY && reason == null) {
                // Остаток месяца уходит в досрочку своего дня. Сумма остатка зависит от графика
                // (досрочка уменьшает проценты), поэтому проходы идут до совпадения запрошенного
                // и исполненного; наружу выходит один снимок и один итог политики.
                var requested = emptyMap<YearMonth, Kop>()
                var passes = 1
                while (true) {
                    val rows = monthRows(profile, projection, asOf) ?: return blockedSnapshot(
                        asOf,
                        listOf(FinanceGap(FinanceGapCode.OPENING_UNKNOWN, detail = "нет остатка на начало окна")),
                    )
                    val free = financeRemainderFree(rows, projection.loanSchedule)
                    val next = financeRemainderNext(profile, asOf, free, projection.loanSchedule, requested)
                    val converged = next == requested
                    if (converged || passes >= MAX_REMAINDER_PASSES) {
                        val outcome = FinanceRemainderOutcome(policy, null, free, passes, converged)
                        return snapshotFor(profile, projection, asOf, FinanceGoalRoad(), outcome)
                    }
                    requested = next
                    val stepped = projectFinance(
                        profile, asOf, window, shared = shared, prepayCap = prepayCap, remainder = requested,
                    )
                    if (stepped.gaps.isNotEmpty()) return blockedSnapshot(asOf, stepped.gaps)
                    projection = stepped
                    passes++
                }
            }
            if (policy == RemainderPolicy.SAVINGS && reason == null) {
                // Остаток месяца уходит на копилку переводом в последний день месяца. Сумма
                // переведённого входит в остаток слагаемым ([financeRemainderFree]), поэтому
                // проходы идут до совпадения запрошенного и переведённого; наружу выходит один
                // снимок и один итог политики.
                var requested = emptyMap<YearMonth, Kop>()
                var passes = 1
                while (true) {
                    val rows = monthRows(profile, projection, asOf) ?: return blockedSnapshot(
                        asOf,
                        listOf(FinanceGap(FinanceGapCode.OPENING_UNKNOWN, detail = "нет остатка на начало окна")),
                    )
                    val free = financeRemainderFree(rows, projection.loanSchedule, requested)
                    val next = financeRemainderSavingsNext(asOf, free)
                    val converged = next == requested
                    if (converged || passes >= MAX_REMAINDER_PASSES) {
                        val outcome = FinanceRemainderOutcome(policy, null, free, passes, converged)
                        return snapshotFor(profile, projection, asOf, FinanceGoalRoad(), outcome)
                    }
                    requested = next
                    val stepped = projectFinance(
                        profile, asOf, window, shared = shared,
                        prepayCap = prepayCap, savingsTransfers = requested,
                    )
                    if (stepped.gaps.isNotEmpty()) return blockedSnapshot(asOf, stepped.gaps)
                    projection = stepped
                    passes++
                }
            }
            // Без политики или с названной причиной (нет уровня, нет долга) остаток считается
            // один раз и в досрочку не идёт: причина видна в снимке, числа не выдумываются.
            val rows = monthRows(profile, projection, asOf) ?: return blockedSnapshot(
                asOf,
                listOf(FinanceGap(FinanceGapCode.OPENING_UNKNOWN, detail = "нет остатка на начало окна")),
            )
            val outcome = FinanceRemainderOutcome(
                policy = policy,
                reason = reason,
                free = financeRemainderFree(rows, projection.loanSchedule),
            )
            return snapshotFor(profile, projection, asOf, FinanceGoalRoad(), outcome)
        }
        // Дорога очередей досрочного погашения: назначения месяца идут в график кредитов,
        // прирост суммы на цели считается по базовому графику без досрочки, и раскладка
        // повторяется, пока назначения не перестанут меняться. Это неподвижный проход того же
        // чистого расчёта, без старого движка.
        val z = asOf.ym.y * 12 + (asOf.ym.m - 1) + window.calculationMonths - 1
        val calcLast = YearMonth(z / 12, z % 12 + 1)
        val queueMonths = ArrayList<YearMonth>()
        var month = plan.from
        while (month <= calcLast) {
            queueMonths += month
            month = month.next()
        }
        var assigned = emptyMap<YearMonth, Map<String, Kop>>()
        var cardAssigned = emptyMap<YearMonth, Map<String, Kop>>()
        val cardGoalIds = plan.cardGoals.keys.mapTo(HashSet()) { it.removePrefix("card:") }
        var projection = projectFinance(
            profile, asOf, window, shared = shared,
            queueMode = FinanceLoanMode.QUEUE, queueAssigned = assigned,
            cardGoalIds = cardGoalIds, cardAssigned = cardAssigned,
        )
        if (projection.gaps.isNotEmpty()) return blockedSnapshot(asOf, projection.gaps)
        val base = if (plan.growth == GoalGrowth.NONE) {
            projection
        } else {
            val b = projectFinance(
                profile, asOf, window, shared = shared,
                queueMode = FinanceLoanMode.GROWTH_BASE, queueAssigned = emptyMap(),
            )
            if (b.gaps.isNotEmpty()) return blockedSnapshot(asOf, b.gaps)
            b
        }
        // Уже отложенное на накопления это свои деньги на счетах с галочкой накоплений на дату
        // расчёта. Активная подушка занимает их первой: её отложенное это min(свои деньги, нужда
        // на сегодня), а накоплениям остаётся разница. Числа входят в дорогу и не зависят от
        // назначений очередей: счета от досрочки не меняются.
        val onAccounts = financeSavingsSaved(profile, projection.accounts)
        val cushionSpec = plan.cushion
        var cushion: FinanceCushionRoad? = cushionSpec?.let { spec ->
            cushionRoad(profile, projection, asOf, spec, onAccounts)
        }
        val cushionSaved = cushion?.saved ?: Kop(0)
        val savingsSaved = Kop((onAccounts.v - cushionSaved.v).coerceAtLeast(0L))
        var road = financeQueueRoad(
            plan, queueMonths, projection.loanSchedule, base.loanSchedule, projection.loans, asOf.ym,
            savingsSaved, cushion, cards = projection.cards,
            cardSchedule = projection.cardSchedule, cardNeed = projection.cardGoalNeed,
        )
        var next = road.queueAssignments()
        var nextCardMoves = road.cardAssignments()
        var passes = 1
        while ((next != assigned || nextCardMoves != cardAssigned) && passes < MAX_QUEUE_PASSES) {
            assigned = next
            cardAssigned = nextCardMoves
            projection = projectFinance(
                profile, asOf, window, shared = shared,
                queueMode = FinanceLoanMode.QUEUE, queueAssigned = assigned,
                cardGoalIds = cardGoalIds, cardAssigned = cardAssigned,
            )
            if (projection.gaps.isNotEmpty()) return blockedSnapshot(asOf, projection.gaps)
            cushion = cushionSpec?.let { spec ->
                cushionRoad(profile, projection, asOf, spec, onAccounts)
            }
            road = financeQueueRoad(
                plan, queueMonths, projection.loanSchedule, base.loanSchedule, projection.loans, asOf.ym,
                savingsSaved, cushion, cards = projection.cards,
                cardSchedule = projection.cardSchedule, cardNeed = projection.cardGoalNeed,
            )
            next = road.queueAssignments()
            nextCardMoves = road.cardAssignments()
            passes++
        }
        if (next != assigned || nextCardMoves != cardAssigned) {
            return blockedSnapshot(
                asOf,
                listOf(
                    FinanceGap(
                        code = FinanceGapCode.PROFILE_FIELD_OUT_OF_SLICE,
                        blocking = true,
                        detail = "назначения целей не сошлись за $MAX_QUEUE_PASSES проходов",
                    ),
                ),
            )
        }
        // Взносы своих целей, накоплений и подушки идут в тот же снимок и тот же календарь: дорога уже
        // знает, сколько каждая ступень получает. Взнос цели это перевод на её счёт, поэтому он
        // входит в книгу, счета, доступность и предел месяца; взнос накоплений и подушки это строка
        // календаря без проводки, он уменьшает жизнь месяца. Назначения очередей от них не
        // зависят: взносы не меняют график кредитов, поэтому проход один и назначения те же.
        val goalMoves = road.goalsByMonth().filterValues { it.isNotEmpty() }
        if (goalMoves.isNotEmpty()) {
            val withGoals = projectFinance(
                profile, asOf, window, shared = shared,
                queueMode = FinanceLoanMode.QUEUE, queueAssigned = assigned, goalAssigned = goalMoves,
                cardGoalIds = cardGoalIds, cardAssigned = cardAssigned,
            )
            if (withGoals.gaps.isNotEmpty()) return blockedSnapshot(asOf, withGoals.gaps)
            projection = withGoals
            road = financeQueueRoad(
                plan, queueMonths, projection.loanSchedule, base.loanSchedule, projection.loans, asOf.ym,
                savingsSaved, cushion, cards = projection.cards,
                cardSchedule = projection.cardSchedule, cardNeed = projection.cardGoalNeed,
            )
        }
        // Дорога целей сильнее политики остатка: сумма на цели уже распределяет деньги месяца,
        // поэтому остаток в досрочку не идёт. Свободные деньги месяца всё равно видны снимку:
        // это closing минус opening, без движения самой политики (её здесь нет).
        val roadRemainder = monthRows(profile, projection, asOf)?.let { rows ->
            FinanceRemainderOutcome(
                policy = profile.remainderPolicy,
                reason = if (profile.remainderPolicy == RemainderPolicy.NONE) null
                else financeRemainderReason(profile),
                free = financeRemainderFree(rows, projection.loanSchedule),
            )
        }
        // Подушка снимка это та же подушка, по которой считалась дорога: одна нужда на сегодня,
        // одни месяцы, одно отложенное. Иначе карточка подушки и ступень ленты разошлись бы.
        val snapshotCushion = if (cushionSpec != null && cushion != null) {
            FinanceCushion(
                months = cushion.timeline.take(cushionSpec.count),
                ownLife = cushionSpec.ownLife,
                ownSum = cushionSpec.ownSum,
            )
        } else {
            null
        }
        return snapshotFor(profile, projection, asOf, road, roadRemainder, snapshotCushion)
    }

    /**
     * Собрать снимок из готовой проекции: месяцы, части, доступность и один неизменяемый
     * результат. [road] это дорога целей; без суммы на цели и очередей она пустая.
     */
    // До первой полной сверки часть разницы приходится на прошлый месяц.
    // После сверки свои деньги уже взяты с реальных счетов, оценку повторно не снимаем.
    private fun settled(profile: Profile, projection: FinanceProfileProjection, asOf: Date): Pair<Date, Long>? {
        if (priorEstimate.v <= 0L) return null
        val ids = profile.accounts.filterNot { it.savings }.mapTo(mutableSetOf()) { it.id }
        val day = profile.observations.filter { it.date.ym == asOf.ym && it.date <= asOf && it.account in ids }
            .groupBy { it.date }.filterValues { batch -> batch.map { it.account }.distinct().size == ids.size }
            .keys.minOrNull() ?: return null
        val gap = projection.checks.firstOrNull { it.date == day }?.diff?.v ?: 0L
        return day to minOf(priorEstimate.v, (-gap).coerceAtLeast(0L))
    }

    private fun snapshotFor(
        profile: Profile,
        projection: FinanceProfileProjection,
        asOf: Date,
        road: FinanceGoalRoad,
        remainder: FinanceRemainderOutcome? = null,
        cushion: FinanceCushion? = null,
    ): FinanceSnapshot {
        val onAccounts = projection.onAccounts ?: return blockedSnapshot(
            asOf,
            listOf(FinanceGap(FinanceGapCode.OPENING_UNKNOWN, detail = "нет остатка на конец дня $asOf")),
        )

        // Лимиты закрытых частей сохраняются, но рабочий остаток ограничен ресурсом месяца.
        val completed = settled(profile, projection, asOf)
        val unverified = if (completed == null) priorEstimate else Kop(0)
        val closedByMonth = projection.closedPartsByMonth
        val rows = monthRows(profile, projection, asOf) ?: return blockedSnapshot(
            asOf,
            listOf(FinanceGap(FinanceGapCode.OPENING_UNKNOWN, detail = "нет остатка на начало окна")),
        )
        val details = JournalDetailsIndex(profile, projection, asOf, road)
        val months = rows.map { row ->
            val ym = row.ym
            val closed = closedByMonth[ym].orEmpty()
            val plans = financePartPlans(ym, closed, profile)
            val openers = financePaydayOpeners(ym, profile)
            val monthSpends = projection.plannedSpends[ym].orEmpty()
            // Минимальный остаток на жизнь: нижняя граница тревоги, а не перекройка плана.
            // Она поднимает часть с покупкой до P + доли минимума по дням и видна как недостача.
            val monthlyMin = profile.minFreeOn(ym) ?: Kop(0)
            fun spentIn(p: FinancePartPlan): Long =
                projection.spentByDate.filterKeys { it >= p.start && it <= p.end }.values.sumOf { it.v } -
                    (if (completed != null && completed.first in p.start..p.end) completed.second else 0L)
            fun purchaseIn(p: FinancePartPlan): Long =
                monthSpends.filter { it.date >= p.start && it.date <= p.end }.sumOf { it.amount.v }
            val closedAllotment = plans.mapNotNull { it.allotted }
            val openPlans = plans.filter { it.allotted == null }
            val shares = FinanceParts.allocate(
                limit = row.cap,
                closed = closedAllotment,
                open = openPlans.map { p ->
                    FinanceOpenPart(
                        days = (p.end.epochDay - p.start.epochDay + 1L).toInt(),
                        purchase = Kop(purchaseIn(p)),
                    )
                },
                monthlyMin = monthlyMin,
                monthDays = ym.days,
            )
            var openIndex = 0
            val allotted = LongArray(plans.size) { i ->
                val frozen = plans[i].allotted
                if (frozen != null) frozen.v else shares[openIndex++].allotted.v
            }
            val spent = LongArray(plans.size) { i -> spentIn(plans[i]) }
            val purchase = LongArray(plans.size) { i -> purchaseIn(plans[i]) }
            val working = FinanceWorking.compute(
                parts = plans.mapIndexed { i, p ->
                    FinanceWorkingPart.ofDates(
                        allotted = Kop(allotted[i]),
                        start = p.start,
                        end = p.end,
                        today = asOf,
                        spent = Kop(spent[i]),
                        purchase = Kop(purchase[i]),
                    )
                },
                thresholdBp = profile.overspendBp.v.coerceIn(0, 10000),
                monthlyCap = row.cap,
                monthlyMin = monthlyMin,
            )
            FinanceMonth(
                ym = ym,
                row = row,
                parts = plans.mapIndexed { i, p ->
                    FinancePart(
                        start = p.start,
                        end = p.end,
                        allotted = Kop(allotted[i]),
                        spent = Kop(spent[i]),
                        purchase = Kop(purchase[i]),
                        working = working.parts[i],
                        opener = openers[p.start],
                        cashForLife = Kop(spent[i] + purchase[i] + working.parts[i].working.v +
                            (if (i == plans.lastIndex) working.onAccounts.v else 0L) -
                            projection.financedByDate.entries.sumOf { (date, amount) ->
                                if (date in p.start..p.end) amount.v else 0L
                            }),

                    )
                },
                working = working,
                plannedSpends = monthSpends,
                journal = details.details(row, Kop(spent.sum()), Kop(purchase.sum())),
            )
        }

        // Путеводитель доступности идёт по частям, которые ещё не закончились: закрытая часть
        // прошлого уже не даёт дней, а её свободный остаток FinanceWorking передал открытым.
        val protectedMonths = months.take(13)
        val guideParts = protectedMonths.flatMap { month ->
            month.parts.filter { it.end >= asOf }.map { part ->
                FinanceAvailabilityPart(
                    start = maxOf(asOf, part.start),
                    end = part.end,
                    guide = part.working.working,
                )
            }
        }
        val lastDay = protectedMonths.last().ym.last
        // Тот же набор обязательств, что в помесячном расчёте. Покупки учитываются ниже.
        val events = projection.calendar.entries.asSequence()
            .filter { it.date > asOf && it.date <= lastDay }
            .filterNot { it.ref.startsWith("oneoff:op:") || it.ref.startsWith("financebuy:") }
            .map { FinanceAvailabilityEvent(it.date, it.amount, it.isIncome) }.toList()
        val assignments = protectedMonths.flatMap { it.plannedSpends }
            // Перевод уже уменьшил платёжный остаток. Бюджет на карту занят в P,
            // повторно защищать его на дебетовом счёте не требуется.
            .filter { it.date > asOf && !it.id.startsWith("cardplan:") }
            .map { FinanceAvailabilityAssignment(it.date, it.amount) }
        val availability = FinanceAvailability.computeHorizon(
            today = asOf,
            parts = guideParts,
            events = events,
            assignments = assignments,
            onAccounts = if (onAccounts.v < 0) onAccounts else Kop((onAccounts.v - unverified.v).coerceAtLeast(0L)),
        )

        return FinanceSnapshot(
            asOf = asOf,
            window = window,
            calendar = projection.calendar,
            months = months,
            checks = projection.checks,
            bankEvents = projection.bankEvents,
            accounts = projection.accounts,
            priorEstimate = unverified,
            availability = availability,
            gaps = emptyList(),
            salaryPayments = projection.salaryPayments,
            payslips = projection.payslips,
            loans = projection.loans,
            loanSchedule = projection.loanSchedule.filter { it.lastMonth >= asOf.ym },
            cards = projection.cards,
            cardSchedule = projection.cardSchedule,
            cardGraceDue = projection.cardGraceDue,
            cardGraceDeadlines = projection.cardGraceDeadlines,
            cardPayments = projection.cardPayments,
            cardCashback = projection.cardCashback,
            receipts = projection.receipts,
            withholdings = projection.withholdingLines,
            seriesEntries = projection.seriesEntries,
            payslipFacts = projection.payslipFacts,
            deductionYears = projection.deductionYears,
            goalRoad = road,
            remainder = remainder,
            cushion = cushion ?: financeCushion(
                months = months,
                calendar = projection.calendar,
                from = asOf.ym,
                cushionLife = profile.cushionLife,
                cushionOwn = profile.cushionOwn,
                cushionMonths = profile.cushionMonths,
            ),
            capital = financeCapitalMonths(months, projection),
        )
    }

    /**
     * Подушка дороги по строкам готовой проекции: лента месяцев от даты расчёта, своя жизнь и
     * своя сумма из настроек, отложенное это свои деньги на счетах с галочкой накоплений.
     * Подушка занимает их первой, до накоплений.
     */
    private fun cushionRoad(
        profile: Profile,
        projection: FinanceProfileProjection,
        asOf: Date,
        spec: FinanceCushionSpec,
        onAccounts: Kop,
    ): FinanceCushionRoad? {
        val rows = monthRows(profile, projection, asOf) ?: return null
        val timeline = financeCushionTimeline(rows, projection.calendar, asOf.ym, spec.ownLife)
        val needToday = financeCushionNeedAt(timeline, asOf.ym, spec.count, spec.ownSum)
        return FinanceCushionRoad(
            count = spec.count,
            ownSum = spec.ownSum,
            timeline = timeline,
            today = asOf.ym,
            saved = Kop(minOf(onAccounts.v, needToday.v).coerceAtLeast(0L)),
        )
    }

    private fun blockedSnapshot(asOf: Date, gaps: List<FinanceGap>): FinanceSnapshot =
        FinanceSnapshot(
            asOf = asOf,
            window = window,
            calendar = FinanceCalendar(emptyList()),
            months = emptyList(),
            checks = emptyList(),
            accounts = emptyList(),
            availability = null,
            gaps = gaps,
        )

    /**
     * Помесячная цепочка по готовой проекции: предел, доли и закрытые части считаются одним
     * FinanceJournal.walkMonths. Этой же цепочкой пользуется пробный проход политики нехватки,
     * поэтому снимок и потолки досрочки не могут разойтись.
     */
    private fun monthRows(
        profile: Profile,
        projection: FinanceProfileProjection,
        asOf: Date,
    ): List<FinanceMonthRow>? {
        val opening = projection.opening ?: return null
        val covered = settled(profile, projection, asOf)?.second
        val spending = if (covered == null) projection.spentByMonth else projection.spentByMonth +
            (asOf.ym to Kop((projection.spentByMonth[asOf.ym]?.v ?: 0L) - covered))
        return FinanceJournal.walkMonths(
            moves = projection.calendar.moves(),
            startMonth = asOf.ym,
            opening = Kop(opening.v - (covered ?: priorEstimate.v)),
            spentByMonth = spending,
            financedByMonth = projection.financedByMonth,
            routedByMonth = projection.routedByMonth,
            cashReserves = projection.cashReserves,
            buysByMonth = projection.buysByMonth,
            span = window.span,
            months = window.months,
            frozenCaps = historicalLimits,
            alignment = profile.alignTimeline(),
            levelByMonth = financeLevels(profile, asOf.ym, window.months),
        )
    }

    private fun financeCapitalMonths(
        months: List<FinanceMonth>,
        projection: FinanceProfileProjection,
    ): List<FinanceCapitalMonth> {
        return months.map { month ->
            val debt = month.journal.loanDebt.v + month.journal.cardDebt.v
            FinanceCapitalMonth(
                ym = month.ym,
                free = month.row.closing,
                savings = projection.capitalSavings[month.ym] ?: Kop(0),
                debt = Kop(debt),
            )
        }
    }

    private companion object {
        /** Предел проходов раскладки очередей: больше него назначения считаются несходящимися. */
        const val MAX_QUEUE_PASSES = 48

        /** Предел проходов остатка месяца: рабочие сценарии укладываются в три. */
        const val MAX_REMAINDER_PASSES = 24
    }
}

/**
 * Записанный человеком уровень жизни по месяцам окна.
 *
 * Действует только когда фиксирована жизнь ([Profile.fixedSideNow] = LIFE: явный выбор или
 * запись уровня без выбора стороны) и в профиле есть записи уровня. При явной фиксированной
 * досрочке запись остаётся в профиле, но на числа не действует (правило fixedSideNow).
 * Месяц берёт последнюю запись не позже его последнего дня; в первый неполный месяц сумма
 * уровня делится по дням, как в старом правиле prorateFirstMonth.
 */
private fun financeLevels(profile: Profile, startMonth: YearMonth, months: Int): Map<YearMonth, Kop> {
    if (profile.fixedSideNow != FixedSide.LIFE || profile.levelTerms.isEmpty()) return emptyMap()
    val out = LinkedHashMap<YearMonth, Kop>()
    var ym = startMonth
    repeat(months) {
        val desired = profile.levelOn(ym)
        if (desired != null) {
            val firstPartial = ym == profile.startDate.ym && profile.startDate.d > 1
            out[ym] = if (firstPartial) {
                val left = ym.days - profile.startDate.d + 1
                Kop(divRound(desired.v * left, ym.days.toLong()))
            } else {
                desired
            }
        }
        ym = ym.next()
    }
    return out
}

/** План части месяца до раздачи денег: границы и замороженный лимит закрытой части (null у открытой). */
private data class FinancePartPlan(
    val start: Date,
    val end: Date,
    val allotted: Kop? = null,
)

/**
 * Границы частей месяца: начало месяца (в первый месяц [Profile.startDate]), даты выплат или
 * свои дни [Profile.periodDays], закрытые части из профиля. Закрытая часть держит свои границы,
 * даже если выплату передвинули: дата выплаты внутри закрытой части её не режет.
 */
private fun financePartPlans(
    ym: YearMonth,
    closed: List<ClosedPart>,
    profile: Profile,
): List<FinancePartPlan> {
    val from = if (ym == profile.startDate.ym) profile.startDate else ym.first
    val raw = (listOf(from) + periodBoundaries(ym, profile).filter { it > from }).distinct().sorted()
    val closedEdges = closed.flatMap { c -> listOf(c.start, c.end.plusDays(1L)) }
    val starts = (raw.filter { start -> closed.none { c -> start > c.start && start <= c.end } } + closedEdges)
        .filter { it >= from && it <= ym.last }
        .distinct()
        .sorted()
    if (starts.isEmpty()) return listOf(FinancePartPlan(from, ym.last))
    return starts.mapIndexed { i, start ->
        val end = if (i + 1 < starts.size) starts[i + 1].plusDays(-1L) else ym.last
        val frozen = closed.firstOrNull { it.start == start }
        if (frozen != null) FinancePartPlan(start, end, frozen.allotted) else FinancePartPlan(start, end)
    }
}

/**
 * Границы периодов месяца. Свои дни человека заменяют даты выплат, а не дополняют их. Пустой
 * список значит «по датам выплат»: аванс и зарплата каждой работы из её последних условий
 * открывают новый период в свой день, без календарного переноса (решение владельца 17.12, B-601).
 */
private fun periodBoundaries(ym: YearMonth, profile: Profile): List<Date> {
    val fixed = profile.periodStarts
    if (fixed.isNotEmpty()) return fixed.map { ym.day(it) }
    return profile.jobs
        .mapNotNull { job -> job.terms.lastOrNull() }
        .flatMap { terms -> listOf(terms.advanceDay, terms.salaryDay) }
        .distinct()
        .sorted()
        .map { ym.day(it) }
}

/** Чем открывается день выплаты: зарплатой или авансом; даты выплат из последних условий работ. */
private fun financePaydayOpeners(ym: YearMonth, profile: Profile): Map<Date, FinancePartOpener> {
    val out = HashMap<Date, FinancePartOpener>()
    for (job in profile.jobs) {
        val terms = job.terms.lastOrNull() ?: continue
        out[ym.day(terms.advanceDay)] = FinancePartOpener.ADVANCE
        out[ym.day(terms.salaryDay)] = FinancePartOpener.SALARY
    }
    return out
}
