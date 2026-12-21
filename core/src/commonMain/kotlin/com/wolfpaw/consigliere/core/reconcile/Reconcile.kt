package com.wolfpaw.consigliere.core.reconcile

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.engine.MonthBudget
import com.wolfpaw.consigliere.core.engine.MonthPart
import com.wolfpaw.consigliere.core.fmtRub
import com.wolfpaw.consigliere.core.rateFor
import com.wolfpaw.consigliere.core.model.Account
import com.wolfpaw.consigliere.core.model.AccountId
import com.wolfpaw.consigliere.core.model.Op
import com.wolfpaw.consigliere.core.model.OpKind
import com.wolfpaw.consigliere.core.model.Profile

/** Что человек сообщил сверкой: остаток счёта на дату. */
data class ReconcileEntry(
    val account: AccountId,
    val date: Date,
    /** Сколько на счёте было по оценке приложения на эту дату. */
    val expected: Kop,
    /** Сколько человек ввёл. */
    val observed: Kop,
    /** observed − expected: минус значит, что денег меньше, чем думали. */
    val delta: Kop,
    /** Часть месяца, к которой отнесена поправка. */
    val partStart: Date,
    val kind: Kind,
) {
    /** Вид разницы: трата с бюджетного счёта, движение накоплений или поправка на границе частей. */
    enum class Kind { SPEND, SAVINGS, INCOME }
}

/** Подсказка при сверке: у неё всегда есть ответ по умолчанию, и она никогда не блокирует сохранение. */
data class ReconcileQuestion(
    val date: Date,
    val text: String,
    /** Часть, которую приложение предлагает по умолчанию. */
    val suggestedPart: Date,
)

/**
 * Итог сверки. Правила в FIN-RECONCILE.
 *
 * [moneyDeltaByMonth]: насколько реальные деньги отличаются от прогноза, минус уменьшает деньги месяца,
 * плюс увеличивает. Из этого пересчитывается ёмкость следующих месяцев.
 *
 * [correctionByPart]: полная поправка к расходу части (ключ, первый день части): сколько
 * в части реально израсходовано сверх нормы или недобрано (FIN-UNKNOWN-SPEND). Записи человека
 * её не меняют, они уменьшают «Без категории» ([reconcileByDay]) и «не разложено по категориям».
 * Одна и та же разница не должна попадать и в деньги, и в расход дважды: [moneyDeltaByMonth] меняет план,
 * [correctionByPart] только объясняет состав уже случившегося.
 *
 * [savingsDelta]: движение накоплений, накопления не участвуют ни в жизни, ни в досрочке.
 */
data class ReconcileResult(
    val entries: List<ReconcileEntry> = emptyList(),
    val moneyDeltaByMonth: Map<YearMonth, Kop> = emptyMap(),
    val correctionByPart: Map<Date, Kop> = emptyMap(),
    val savingsDelta: Kop = Kop(0),
    val questions: List<ReconcileQuestion> = emptyList(),
    val errors: List<String> = emptyList(),
    /**
     * Строки «Без категории» сверки по дням, со знаком денег: минус это расход на дне наблюдения,
     * плюс это доход. Из них лента «Декабрь по дням» показывает строку на дне сверки, а не только
     * в объяснении части.
     */
    val reconcileByDay: Map<Date, Kop> = emptyMap(),
    /**
     * Поправка денег по дням наблюдений: сумма delta наблюдений дня (без накоплений), со знаком.
     * По ней деньги дня после сверки уже знают факт: лимит периода не выше денег на его конец
     * (`B-594`, волна 356). День пишется только когда наблюдение в том же месяце, куда отнесена
     * поправка: иначе сверка на 1-е после прошлой сверки добавляла текущему месяцу ложный плюс
     * на 1-е и минус в конце (`B-653`).
     */
    val moneyDeltaByDay: Map<Date, Kop> = emptyMap(),
) {
    /** Разница по месяцу с учётом всех наблюдений. */
    fun moneyDelta(ym: YearMonth): Kop = moneyDeltaByMonth[ym] ?: Kop(0)

    val hasObservations: Boolean get() = entries.isNotEmpty()
}

/**
 * Сверка остатков: единственное, что говорит, сколько денег на самом деле (FIN-SELF-EXECUTING).
 *
 * Порядок работы:
 * 1. Наблюдения разбираются по возрастанию даты наборами: все счета одного дня считаются от одних
 *    и тех же денег и остатков (`B-514`). Внутри дня повторная запись одного счёта правит его число.
 * 2. Ожидание считается от общей суммы, а не от остатка отдельного счёта (FIN-MONEY-AGGREGATE).
 *    Деньги плана на день наблюдения это начало месяца плюс доходы до дня минус обязательства до дня
 *    минус жизнь, израсходованная по плану до дня (в части `allotted × прошедшие дни / дни части`,
 *    закрытая часть целиком). Из них вычитаются последние известные остатки и привязанные движения,
 *    а нераспределённый остаток разносится по свободным счетам пропорционально положительным оценкам.
 *    Поэтому доход и норма жизни входят в оценку ровно один раз.
 * 3. Разница по свободному счёту это недостача «Без категории» (минус) или возврат и доход (плюс);
 *    она же меняет деньги месяца. На каждый день набора в ленте пишется своя строка «Без категории»
 *    на дату сверки: расход минусом или доход плюсом. Записи человека, внесённые на даты между
 *    сверками, вычитаются из этой строки (трата из расхода, доход из дохода) и куча тает,
 *    а деньги месяца и поправка части от записей не меняются.
 * 4. Положительная разница сначала гасит недостачу этой части, накопленную в этом же вызове,
 *    остаток становится дополнительным доходом месяца.
 * 5. Наблюдение на будущую дату, раньше точки отсчёта или по счёту, которого нет, это ошибка ввода,
 *    а не тихая запись в прошлое.
 *
 * [baseline] это план без поправок сверки, из него берётся прогноз. Считать прогноз от уже поправленного плана
 * нельзя: получится замкнутый круг, поэтому поправки применяются вторым проходом.
 */
fun reconcile(
    profile: Profile,
    baseline: List<MonthBudget>,
    /** Сегодняшние строки без подтверждения: они ещё не прошли и денег не двигают. */
    pending: Set<Pair<String, Date>> = emptySet(),
): ReconcileResult {
    if (profile.observations.isEmpty() || baseline.isEmpty()) return ReconcileResult()

    val months = baseline.sortedBy { it.ym }
    // Горизонт: последний день последнего месяца плана. Позже него писать разницу некуда.
    val horizon = months.last().ym.last
    val accounts = profile.accounts
    val byId = accounts.associateBy { it.id }
    val moves = accountMoves(profile, months, pending)
    // Записи человека по счетам: из них видно, сколько «Без категории» он уже разобрал.
    // Заранее записанная трата уже стоит обязательством плана (B-707): в формуле она вторая, не эта.
    val plannedOpIds = profile.ops.asSequence()
        .filter { it.kind == OpKind.SPEND && it.amount.v < 0L && it.date > it.recordedAt }
        .mapTo(HashSet()) { it.id.v }
    val opsByAccount = if (profile.ops.isEmpty()) {
        emptyMap()
    } else {
        profile.ops.filter { it.id.v !in plannedOpIds }.groupBy { it.account }
    }

    val entries = ArrayList<ReconcileEntry>()
    val errors = ArrayList<String>()
    val questions = ArrayList<ReconcileQuestion>()
    val byMonth = LinkedHashMap<YearMonth, Long>()
    val byDay = LinkedHashMap<Date, Long>()
    val byPart = LinkedHashMap<Date, Long>()
    // Сальдо разниц части со знаком: плюс (доход сверки) гасит минус (недостачу) того же периода.
    val partBalance = LinkedHashMap<Date, Long>()
    val reconcileByDay = LinkedHashMap<Date, Long>()
    var savingsDelta = 0L

    // Последняя сверка по счёту: чистый остаток и день, на конец которого он известен.
    val known = LinkedHashMap<AccountId, Long>()
    val seenOn = LinkedHashMap<AccountId, Date>()

    // Две сверки одного счёта в один день хранятся отдельно, поэтому порядок задаёт ещё и день ввода.
    val ordered = profile.observations.sortedWith(com.wolfpaw.consigliere.core.model.observationOrder)
    var next = 0
    while (next < ordered.size) {
        // Один день это один набор (`B-514`): все счета, названные в этот день, оцениваются от одних
        // и тех же денег и одних и тех же остатков. Сначала считаются все разницы дня, потом они
        // применяются одним итогом, поэтому порядок счетов ничего не решает.
        val day = ordered[next].date
        val dayBase = baseOn(profile, accounts, known, seenOn, day, moves)
        val dayMoney = planMoneyOn(months, day, byMonth, pending)
        val dayEstimates = estimatesOn(accounts, dayMoney, dayBase.rub, dayBase.noRate)
        val statedToday = LinkedHashMap<AccountId, Long>()
        val items = ArrayList<DayItem>()
        while (next < ordered.size && ordered[next].date == day) {
            val obs = ordered[next]
            next += 1
            val acc = byId[obs.account]
            if (acc == null) {
                errors += "Остаток от ${obs.date} не учтён: счёта «${obs.account}» больше нет в профиле."
                continue
            }
            if (obs.date < profile.startDate) {
                errors += "Остаток от ${obs.date} не учтён: он раньше точки отсчёта ${profile.startDate}."
                continue
            }
            if (obs.date > horizon) {
                errors += "Остаток от ${obs.date} не учтён: он позже последнего дня плана $horizon."
                continue
            }
            // Ожидание берётся из оценок начала дня: соседний счёт этого дня его уже не сдвинул.
            val expected = statedToday[obs.account] ?: dayEstimates[obs.account] ?: 0L
            val observedOwn = obs.balance.v
            // Курса на дату нет вовсе: рублёвого эквивалента у остатка нет, и разницы тоже. Один к одному
            // не считается (`FIN-RATE`): иначе сверка валютного счёта рождала бы деньги из воздуха.
            val observed = if (obs.account in dayBase.noRate) 0L else rateFor(profile.rates, acc.currency, obs.date).rub(observedOwn).v
            val delta = observed - expected
            // Записи этого счёта объясняют разницу с дня прошлой сверки (включительно) по день
            // перед этой: запись в день сверки идёт после сверки и уменьшает уже следующую.
            val sinceMove = seenOn[obs.account] ?: profile.startDate
            val since = seenOn[obs.account] ?: obs.date
            val choice = partFor(months, since, obs.date)
            val card = acc.kind == Account.Kind.CREDIT_CARD
            if (!card && delta != 0L && choice.covered > 1) {
                questions += ReconcileQuestion(
                    date = obs.date,
                    suggestedPart = choice.part.start,
                    text = "Разница ${fmtRub(Kop(delta))}\u00A0₽ по счёту «${acc.name}» с $since записана в часть " +
                        "с ${choice.part.start}: в ней прошло больше дней, чем в соседних. Если это не та часть, " +
                        "отвечать не нужно, сохранение не блокируется",
                )
            }
            val isSavings = acc.savingsOn(obs.date)
            val kind = when {
                isSavings -> ReconcileEntry.Kind.SAVINGS
                delta > 0L -> ReconcileEntry.Kind.INCOME
                else -> ReconcileEntry.Kind.SPEND
            }
            items += DayItem(
                account = obs.account,
                date = obs.date,
                expected = expected,
                observed = observed,
                delta = delta,
                part = choice.part,
                kind = kind,
                card = card,
                savings = isSavings,
                noRate = obs.account in dayBase.noRate,
                sinceMove = sinceMove,
            )
            if (isSavings) savingsDelta += delta
            // В known остаток живёт в валюте счёта: следующий расчёт пересчитает его по своему курсу.
            known[obs.account] = observedOwn
            seenOn[obs.account] = obs.date
            // Остаток, уже названный этим днём: повторная запись того же дня считается от него, а не от
            // сдвинутых одним набором денег. Сумма разниц дня та же, что и у одной записи на счёт.
            statedToday[obs.account] = observed
        }
        items.forEach { item ->
            if (!item.noRate) {
                entries += ReconcileEntry(
                    account = item.account,
                    date = item.date,
                    expected = Kop(item.expected),
                    observed = Kop(item.observed),
                    delta = Kop(item.delta),
                    partStart = item.part.start,
                    kind = item.kind,
                )
            }
        }
        // Свободные счета дня. Размазывания недостачи по прошлым месяцам нет (решение владельца
        // 17.12): разница относится к части дня сверки, а «Без категории» это формула между двумя
        // соседними сверками, знак может меняться.
        val free = items.filter { !it.savings && !it.noRate && !it.card }
        val freeSum = free.sumOf { it.delta }
        val dayPartDeltas = LinkedHashMap<Date, Long>()
        val dayParts = LinkedHashSet<Date>()
        items.forEach { item ->
            if (item.noRate || item.savings) return@forEach
            if (!item.card) {
                dayPartDeltas[item.part.start] = (dayPartDeltas[item.part.start] ?: 0L) + item.delta
                dayParts += item.part.start
            }
            addByMonth(byMonth, item.part.start.ym, item.delta)
            // Деньги дня должны попадать в месяц поправки, а не в месяц наблюдения: поправка,
            // отнесённая к прошлому месяцу, уже в его деньгах и через moneyEnd приходит дальше.
            if (item.date.ym == item.part.start.ym) {
                byDay[item.date] = (byDay[item.date] ?: 0L) + item.delta
            }
        }
        // Строка «Без категории» на день сверки работает как формула в экселе: разница между двумя
        // соседними сверками (факт минус ожидание) плюс записанные траты минус записанные доходы
        // между ними. Любая правка транзакции пересчитывает строку, знак может смениться.
        // Деньги месяца и поправка части от записей не меняются: запись уточняет состав.
        val spentInDay = free.sumOf { item ->
            opsSpendBetween(opsByAccount[item.account].orEmpty(), item.sinceMove, day)
        }
        val incomeInDay = free.sumOf { item ->
            opsIncomeBetween(opsByAccount[item.account].orEmpty(), item.sinceMove, day)
        }
        val open = freeSum + spentInDay - incomeInDay
        if (open != 0L) reconcileByDay[day] = (reconcileByDay[day] ?: 0L) + open
        // Итог по каждой части: сальдо со знаком, плюс гасит минус того же периода. Поправка части
        // остаётся только в минусе: лишние деньги сверх недостачи становятся доходом месяца.
        for (partStart in dayParts) {
            val nextBalance = (partBalance[partStart] ?: 0L) + (dayPartDeltas[partStart] ?: 0L)
            partBalance[partStart] = nextBalance
            if (nextBalance < 0L) {
                byPart[partStart] = nextBalance
            } else {
                byPart.remove(partStart)
            }
        }
    }

    return ReconcileResult(
        entries = entries,
        moneyDeltaByMonth = byMonth.filterValues { it != 0L }.mapValues { Kop(it.value) },
        correctionByPart = byPart.filterValues { it != 0L }.mapValues { Kop(it.value) },
        savingsDelta = Kop(savingsDelta),
        questions = questions,
        errors = errors,
        reconcileByDay = reconcileByDay.filterValues { it != 0L }.mapValues { Kop(it.value) },
        moneyDeltaByDay = byDay.filterValues { it != 0L }.mapValues { Kop(it.value) },
    )
}

/** Записанная трата в копейках положительной суммой: трата, комиссия, снятие с минусом. */
private fun opSpend(op: Op): Long = when (op.kind) {
    OpKind.SPEND, OpKind.FEE, OpKind.CARD_CASH -> if (op.amount.v < 0L) -op.amount.v else 0L
    else -> 0L
}

/** Записанный доход в копейках положительной суммой. Возврат и переводы доходом не считаются. */
private fun opIncome(op: Op): Long = if (op.kind == OpKind.INCOME && op.amount.v > 0L) op.amount.v else 0L

/** Записанные траты по счёту за дни с [from] включительно по [to] не включая. */
private fun opsSpendBetween(ops: List<Op>, from: Date, to: Date): Long {
    var sum = 0L
    ops.forEach { op -> if (op.date >= from && op.date < to) sum += opSpend(op) }
    return sum
}

/** Записанные доходы по счёту за дни с [from] включительно по [to] не включая. */
private fun opsIncomeBetween(ops: List<Op>, from: Date, to: Date): Long {
    var sum = 0L
    ops.forEach { op -> if (op.date >= from && op.date < to) sum += opIncome(op) }
    return sum
}

/** Разница одного счёта за день сверки: считается до применения итога дня. */
private class DayItem(
    val account: AccountId,
    val date: Date,
    val expected: Long,
    val observed: Long,
    val delta: Long,
    val part: MonthPart,
    val kind: ReconcileEntry.Kind,
    val card: Boolean,
    val savings: Boolean,
    val noRate: Boolean,
    /** С какого дня записи этого счёта объясняют разницу: прошлая сверка или начало расчёта. */
    val sinceMove: Date,
)

/** Часть, в которую попадает разница, и сколько частей она задевает: больше одной значит выбор неочевиден. */
private class PartChoice(val part: MonthPart, val covered: Int)

/**
 * Часть для разницы счёта: дни считаются с дня после прошлой сверки по день наблюдения.
 * Побеждает часть, где дней больше; при равенстве побеждает часть даты наблюдения, то есть более поздняя.
 */
private fun partFor(months: List<MonthBudget>, since: Date, on: Date): PartChoice {
    // Разница принадлежит части, в которой человек сверялся: иначе перерасход уезжает в середину месяца
    // и закрытый период теряет свой итог. Выбор «где прошло больше дней» остаётся только для точной
    // границы, когда день наблюдения совпадает с первым днём части.
    val onBoundary = months.any { m -> m.parts.any { it.start == on } }
    if (!onBoundary) return PartChoice(partOn(months, on), 1)
    val low = since.plusDays(1)
    val found = ArrayList<Pair<MonthPart, Int>>()
    if (low <= on) {
        for (m in months) {
            if (m.ym < low.ym || m.ym > on.ym) continue
            for (p in m.parts) {
                val from = if (p.start > low) p.start else low
                val to = if (p.end < on) p.end else on
                if (to < from) continue
                found += p to (to.epochDay - from.epochDay + 1).toInt()
            }
        }
    }
    val best = found.maxWithOrNull(compareBy({ it.second }, { it.first.start }))
    val part = best?.first ?: partOn(months, on)
    return PartChoice(part, found.size)
}

/** Часть, в которую попадает сам день наблюдения: нужна, когда дней между сверками нет. */
private fun partOn(months: List<MonthBudget>, on: Date): MonthPart =
    months.firstOrNull { it.ym == on.ym }?.parts?.firstOrNull { it.contains(on) }
        ?: MonthPart(on, on, Kop(0))

private fun addByMonth(map: MutableMap<YearMonth, Long>, key: YearMonth, delta: Long) {
    if (delta == 0L) return
    map[key] = (map[key] ?: 0L) + delta
}
