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
 * [correctionByPart]: поправка к расходу части (ключ, первый день части), из неё видно, сколько
 * в части реально израсходовано и сколько осталось «Без категории» (FIN-UNKNOWN-SPEND).
 * Одна и та же разница не должна попадать и в деньги, и в расход дважды: [moneyDeltaByMonth] меняет план,
 * [correctionByPart] только объясняет состав уже случившегося.
 *
 * [savingsDelta]: движение накоплений, накопления не участвуют ни в жизни, ни в досрочке.
 */
data class ReconcileResult(
    val entries: List<ReconcileEntry> = emptyList(),
    val moneyDeltaByMonth: Map<YearMonth, Kop> = emptyMap(),
    val correctionByPart: Map<Date, Kop> = emptyMap(),
    /** День, по который поправка части уже учтена: записи до него второй раз не считаются. */
    val correctionThroughByPart: Map<Date, Date> = emptyMap(),
    val savingsDelta: Kop = Kop(0),
    val questions: List<ReconcileQuestion> = emptyList(),
    val errors: List<String> = emptyList(),
    /**
     * Недостачи, обнаруженные сверкой, по дням: дата наблюдения и положительная сумма траты
     * «Без категории», которая добавилась к поправке части именно в этот день. Из этого лента
     * «Декабрь по дням» показывает трату на дне сверки, а не только в объяснении части.
     */
    val spendByDay: Map<Date, Kop> = emptyMap(),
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
 *    она же меняет деньги месяца. Разница по накопительному счёту меняет только накопления.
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

    val entries = ArrayList<ReconcileEntry>()
    val errors = ArrayList<String>()
    val questions = ArrayList<ReconcileQuestion>()
    val byMonth = LinkedHashMap<YearMonth, Long>()
    val byPart = LinkedHashMap<Date, Long>()
    val byPartThrough = LinkedHashMap<Date, Date>()
    val spendByDay = LinkedHashMap<Date, Long>()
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
            // Без прошлой сверки отсчёт начинается с самого дня наблюдения: иначе первая сверка через
            // полгода получала «где прошло больше дней» и уезжала в январь, а деньги месяца оставались.
            val first = seenOn[obs.account] == null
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
                first = first,
                savings = isSavings,
                noRate = obs.account in dayBase.noRate,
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
        // Свободные счета дня. Недостача первой сверки на позднюю дату закрывает прошлые месяцы
        // тратами «Без категории» (волна 328, `B-580`, слова владельца 17.12): общий итог дня
        // раскладывается по месяцам от точки начала до дня сверки пропорционально дням, чтобы прогноз
        // дошёл до введённого остатка. Записи человека в закрытом месяце уменьшают «Без категории»
        // этого месяца, поэтому реальные траты уточняются сами.
        val free = items.filter { !it.savings && !it.noRate && !it.card }
        val freeSum = free.sumOf { it.delta }
        val firstLate = free.isNotEmpty() && free.all { it.first } && months.any { it.ym < day.ym }
        val dayPartDeltas = LinkedHashMap<Date, Long>()
        val dayParts = LinkedHashSet<Date>()
        if (firstLate && freeSum < 0L) {
            val currentPart = free.firstOrNull { it.delta <= 0L }?.part ?: free.first().part
            spreadPastShortfall(
                profile, months, currentPart, day, -freeSum,
                byMonth, byPart, byPartThrough, spendByDay,
            )
            // Свои деньги карты меняют деньги месяца как раньше: это переплата, а не трата на жизнь.
            items.filter { it.card && !it.noRate }.forEach { addByMonth(byMonth, it.part.start.ym, it.delta) }
        } else {
            items.forEach { item ->
                if (item.noRate || item.savings) return@forEach
                if (!item.card) {
                    dayPartDeltas[item.part.start] = (dayPartDeltas[item.part.start] ?: 0L) + item.delta
                    dayParts += item.part.start
                }
                addByMonth(byMonth, item.part.start.ym, item.delta)
            }
        }
        // Итог дня по каждой части: положительные разницы гасят недостачи того же дня и той же
        // части независимо от того, какой счёт обработан первым. Поправка части остаётся тратой
        // «Без категории» только в минусе: лишние деньги сверх недостачи становятся доходом месяца.
        for (partStart in dayParts) {
            val prev = byPart[partStart] ?: 0L
            val nextCorrection = minOf(0L, prev + (dayPartDeltas[partStart] ?: 0L))
            // Насколько недостача части выросла именно этим днём: положительные разницы того же дня
            // её уже погасили, а погашение прошлой недостачи тратой дня не считается.
            val added = maxOf(0L, -nextCorrection) - maxOf(0L, -prev)
            if (added > 0L) spendByDay[day] = (spendByDay[day] ?: 0L) + added
            if (nextCorrection == 0L) {
                byPart.remove(partStart)
                byPartThrough.remove(partStart)
            } else {
                byPart[partStart] = nextCorrection
                byPartThrough[partStart] = day
            }
        }
    }

    return ReconcileResult(
        entries = entries,
        moneyDeltaByMonth = byMonth.filterValues { it != 0L }.mapValues { Kop(it.value) },
        correctionByPart = byPart.filterValues { it != 0L }.mapValues { Kop(it.value) },
        correctionThroughByPart = byPartThrough,
        savingsDelta = Kop(savingsDelta),
        questions = questions,
        errors = errors,
        spendByDay = spendByDay.filterValues { it > 0L }.mapValues { Kop(it.value) },
    )
}

/**
 * Недостача первой сверки на позднюю дату раскладывается по прошлым месяцам (волна 328, `B-580`).
 *
 * Сумма [shortfall] делится по дням от точки начала расчёта до дня наблюдения включительно. Доля месяца
 * уменьшает деньги этого месяца и становится поправкой его последней части (у текущего месяца, частью
 * наблюдения). Реальные траты человека в месяце уже объясняют часть недостачи, поэтому «Без категории»
 * этого месяца равно доле минус записанные траты и пересчитывается само при их уточнении.
 */
private fun spreadPastShortfall(
    profile: Profile,
    months: List<MonthBudget>,
    currentPart: MonthPart,
    on: Date,
    shortfall: Long,
    byMonth: MutableMap<YearMonth, Long>,
    byPart: MutableMap<Date, Long>,
    byPartThrough: MutableMap<Date, Date>,
    spendByDay: MutableMap<Date, Long>,
) {
    val from = profile.startDate
    val span = months.filter { it.ym >= from.ym && it.ym <= on.ym }
    if (span.isEmpty()) return
    val weights = span.map { m ->
        val low = if (m.ym == from.ym) from else m.ym.first
        val high = if (m.ym == on.ym) on else m.ym.last
        if (high < low) 0 else (high.epochDay - low.epochDay + 1).toInt()
    }
    val sumW = weights.sum()
    if (sumW <= 0) return
    val shares = splitShortfall(shortfall, weights)
    span.forEachIndexed { i, m ->
        val share = shares[i]
        if (share <= 0L) return@forEachIndexed
        addByMonth(byMonth, m.ym, -share)
        val cutoff = if (m.ym == on.ym) on else m.ym.last
        val real = spendInMonth(profile.ops, m.ym, cutoff)
        val unknown = (share - real).coerceAtLeast(0L)
        if (unknown <= 0L) return@forEachIndexed
        val part = if (m.ym == on.ym) currentPart else m.parts.lastOrNull() ?: currentPart
        val prev = byPart[part.start] ?: 0L
        byPart[part.start] = prev - unknown
        byPartThrough[part.start] = minOf(part.end, cutoff)
        val day = if (m.ym == on.ym) on else m.ym.last
        spendByDay[day] = (spendByDay[day] ?: 0L) + unknown
    }
}

/** Записанные траты человека в месяце [ym] по день [cutoff] включительно: положительная сумма. */
private fun spendInMonth(ops: List<Op>, ym: YearMonth, cutoff: Date): Long {
    var sum = 0L
    ops.forEach { op ->
        if (op.date.ym != ym || op.date > cutoff) return@forEach
        when (op.kind) {
            OpKind.SPEND, OpKind.CARD_CASH, OpKind.FEE -> if (op.amount.v < 0L) sum += -op.amount.v
            else -> Unit
        }
    }
    return sum
}

/** Делит сумму по весам: остаток достаётся первым, сумма долей равна исходной. */
private fun splitShortfall(total: Long, weights: List<Int>): List<Long> {
    val sum = weights.sum().toLong()
    if (sum == 0L) return weights.map { 0L }
    val base = weights.map { total * it / sum }
    var rest = total - base.sumOf { it }
    val out = base.toMutableList()
    var i = 0
    while (rest > 0L && out.isNotEmpty()) {
        out[i % out.size] += 1L
        rest -= 1L
        i++
    }
    return out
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
    val first: Boolean,
    val savings: Boolean,
    val noRate: Boolean,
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

