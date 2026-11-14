package com.wolfpaw.consigliere.core

/**
 * Удержания из выплат работы (FIN-WITHHOLD, задача №4).
 * Каждая выплата (аванс, зарплата, отпускные, больничные) считается отдельно: база — сумма после НДФЛ.
 * Предел по ст. 138 ТК и очерёдность по ст. 111 закона 229-ФЗ — в [Withholds.apply].
 */

/**
 * Выплата работы до удержаний: начислено [gross] и НДФЛ [ndfl] именно с этой выплаты. Если условия менялись задним числом
 * (задача №28), в выплату входит перерасчёт [recalc] за прошлые месяцы: он уже включён в [gross] и [ndfl].
 * [period] — месяц, за который выплата (для зарплаты и аванса месяц начисления, для отпускных месяц начала отпуска).
 */
data class JobPay(
    val date: Date, val title: String, val ref: String, val gross: Kop, val ndfl: Kop,
    val recalc: List<PayRecalc> = emptyList(), val period: YearMonth? = null,
    /** Компенсация отпуска и выходное пособие при окончании работы, они входят в последнюю зарплату (задача №16). */
    val extras: List<PayExtra> = emptyList(),
) {
    val net: Kop get() = gross - ndfl
    /** Выплата без перерасчёта и окончания работы: начислено и НДФЛ только за её собственный период. */
    val ownGross: Kop get() = gross - recalc.sumOf { it.gross } - extras.sumOf { it.gross }
    val ownNdfl: Kop get() = ndfl - recalc.sumOf { it.ndfl } - extras.sumOf { it.ndfl }
}

/**
 * Перерасчёт за месяц [ym] в выплате: условия изменены задним числом, а выплаты месяца уже пришли по прежним.
 * [main] и [district] — на сколько больше начислено в основную и районную базу, [ndfl] — НДФЛ с этой добавки
 * (она входит в базу в день выплаты, на которой приходит). Каждая часть может быть меньше нуля (оклад повысили, северную
 * снизили), а всё вместе — больше нуля: отрицательная общая разница не выплачивается и в строку не попадает.
 * [vacation] — начало отпуска, если это перерасчёт отпускных (ПП № 922, п. 16): [ym] тогда месяц отпуска, вся сумма в основной базе.
 */
data class PayRecalc(val ym: YearMonth, val main: Kop, val district: Kop, val ndfl: Kop = 0L, val vacation: Date? = null) {
    val gross: Kop get() = main + district
    val net: Kop get() = gross - ndfl
    /** Ключ строки в выплате: за месяц зарплаты или за отпуск. */
    val key: String get() = vacation?.let { "v:$it" } ?: "m:$ym"
}

/** Доудержание за месяц [ym]: сколько не удержали из выплат этого месяца, потому что запись удержания ввели задним числом. */
data class RecalcPart(val ym: YearMonth, val amount: Kop)

/**
 * Одно удержание в выплате: [wanted] — сколько положено по условиям, [taken] — сколько удержано после предела.
 * [recalc] — доудержание за прошлые месяцы (запись введена задним числом): оно входит в [taken] вместе с остальным
 * и подчиняется тому же пределу.
 */
data class WithholdLine(val withhold: Withhold, val wanted: Kop, val taken: Kop, val carried: Kop = 0L, val recalc: List<RecalcPart> = emptyList()) {
    val recalcSum: Kop get() = recalc.sumOf { it.amount }
    /** Не удержано из-за предела (с учётом долга прошлых выплат [carried] и доудержания); уходит долгом на следующие выплаты. */
    val cut: Kop get() = wanted + carried + recalcSum - taken
}

/**
 * Удержания из одной выплаты. [net] — сумма после НДФЛ, с которой считали. [limitBp] — применённый общий предел
 * в долях от [net] (2000, 5000 или 7000); 0 — удержаний с пределом нет.
 */
data class WithholdResult(val net: Kop, val lines: List<WithholdLine>, val limitBp: Int, val debtAfter: Map<String, Kop> = emptyMap()) {
    val total: Kop get() = lines.sumOf { it.taken }
    /** Сколько не удержано из-за предела. */
    val cut: Kop get() = lines.sumOf { it.cut }
    /** К выплате после удержаний. */
    val left: Kop get() = net - total
    /** Предел в рублях (копейках) от [net]; 0, если предела нет. */
    val limit: Kop get() = net.coerceAtLeast(0) * limitBp / 10_000
}

object Withholds {
    /** Общий предел 20%, по исполнительным документам 50%, особые требования 70% (ст. 138 ТК). */
    const val LIMIT_GENERAL = 2000
    const val LIMIT_WRIT = 5000
    const val LIMIT_SPECIAL = 7000

    /**
     * Очередь удержания. 1 — алименты, вред здоровью, смерть кормильца, ущерб от преступления (ст. 111 229-ФЗ, первая очередь);
     * 2 — остальные исполнительные листы; 3 — заём работодателю (не по 229-ФЗ, после исполнительных документов);
     * 0 — по заявлению работника (профсоюз, своё): в предел не входит.
     */
    fun tier(w: Withhold): Int = when {
        w.kind == "alimony" || w.kind == "alimonyAdult" || (w.kind == "writ" && w.severe) -> 1
        w.kind == "writ" -> 2
        w.kind == "loan" -> 3
        else -> 0
    }

    /** Свой предел записи: алименты на детей и особые листы 70%, алименты совершеннолетним и листы 50%, заём 20%. */
    fun limitBp(w: Withhold): Int = when {
        w.kind == "alimony" || (w.kind == "writ" && w.severe) -> LIMIT_SPECIAL
        w.kind == "alimonyAdult" || w.kind == "writ" -> LIMIT_WRIT
        w.kind == "loan" -> LIMIT_GENERAL
        else -> 0
    }

    /** Сколько несовершеннолетних детей на дату [d]; без списка детей считается один ребёнок. */
    fun minors(w: Withhold, d: Date): Int = if (w.children.isEmpty()) 1 else w.children.count { it.minorOn(d) }

    /** Доля по закону от числа детей: 1 — 1/4, 2 — 1/3, 3 и больше — 1/2 (ст. 81 СК); детей нет — 0. */
    fun lawShare(n: Int): Pair<Int, Int> = when { n <= 0 -> 0 to 1; n == 1 -> 1 to 4; n == 2 -> 1 to 3; else -> 1 to 2 }

    /**
     * Сколько положено удержать из выплаты на дату [date] с начислено [gross] и НДФЛ [ndfl], до предела.
     * [first] — первая по дате выплата календарного месяца: только с неё удерживается твёрдая сумма в месяц.
     */
    fun wanted(w: Withhold, date: Date, gross: Kop, ndfl: Kop, first: Boolean): Kop {
        val base = (if (w.afterTax) gross - ndfl else gross).coerceAtLeast(0)
        // Алименты на несовершеннолетних заканчиваются с 18-летия последнего ребёнка при любом способе расчёта.
        if (w.kind == "alimony" && w.children.isNotEmpty() && minors(w, date) == 0) return 0L
        if (w.law) {
            val (a, b) = lawShare(minors(w, date))
            return if (a == 0) 0L else divRound(base * a, b.toLong())
        }
        return pct(base, w.bp) + (if (first) w.fixed else 0L)
    }

    /**
     * Удержания из выплаты. Порядок:
     * 1. Берутся записи, действующие на дату выплаты ([Withhold.activeOn]).
     * 2. Удержания с пределом идут по очередям: 1 — алименты и особые листы, 2 — остальные листы, 3 — заём. Общий предел —
     *    70%, если есть удержание первой очереди, иначе 50%, если есть лист, иначе 20%; у каждой очереди свой предел
     *    (70%, 50%, 20%), и все вместе они не больше общего. Если очередь не помещается, её удержания уменьшаются
     *    пропорционально суммам.
     * 3. Удержания по заявлению работника (профсоюз, своё) в предел не входят и берутся полностью, но не больше остатка выплаты.
     */
    fun apply(all: List<Withhold>, date: Date, gross: Kop, ndfl: Kop, first: Boolean = true): WithholdResult =
        apply(all, date, gross, ndfl, { first }, emptyMap())

    /**
     * То же, но [firstFor] говорит для каждой записи, первая ли это выплата месяца, где она действует (твёрдая сумма),
     * а [debts] — долг по записям (ключ [Withhold.key]) с прошлых выплат: он прибавляется к положенному и удерживается в пределе.
     * В пределах считаются только записи с ненулевой суммой к удержанию.
     */
    fun apply(
        all: List<Withhold>, date: Date, gross: Kop, ndfl: Kop, firstFor: (Withhold) -> Boolean, debts: Map<String, Kop>,
        recalc: Map<String, List<RecalcPart>> = emptyMap(),
    ): WithholdResult {
        val net = gross - ndfl
        // Доудержание (запись введена задним числом) идёт по ключу строки; если сама запись к этой выплате уже закончилась,
        // берётся её последняя запись: нужны её очередь и предел.
        val live = all.filter { !it.self && it.activeOn(date) }
        val extra = recalc.filterValues { p -> p.any { it.amount > 0 } }.keys.filter { k -> live.none { it.key == k } }
            .mapNotNull { k -> all.filter { !it.self && it.key == k }.maxByOrNull { it.from?.epochDay ?: Long.MIN_VALUE } }
        val act = live + extra
        val tiers = act.map { tier(it) }
        val now = act.map { if (it.activeOn(date)) wanted(it, date, gross, ndfl, firstFor(it)) else 0L }
        val carried = act.indices.map { if (tiers[it] > 0) debts[act[it].key] ?: 0L else 0L }
        val back = act.map { w -> recalc[w.key]?.filter { it.amount > 0 } ?: emptyList() }
        val wants = act.indices.map { now[it] + carried[it] + back[it].sumOf { r -> r.amount } }
        val taken = wants.toMutableList()
        val inLimit = act.indices.filter { tiers[it] > 0 && wants[it] > 0 }
        val capBp = inLimit.maxOfOrNull { limitBp(act[it]) } ?: 0
        val base = net.coerceAtLeast(0)
        var room = base * capBp / 10_000
        for (t in 1..3) {
            val idx = inLimit.filter { tiers[it] == t }
            if (idx.isEmpty()) continue
            val groupBp = idx.maxOf { limitBp(act[it]) }
            val allowed = minOf(base * groupBp / 10_000, room)
            val sum = idx.sumOf { wants[it] }
            if (sum <= allowed) room -= sum
            else {
                val parts = splitProportional(allowed, idx.map { wants[it] })
                idx.forEachIndexed { k, i -> taken[i] = parts[k] }
                room -= allowed
            }
        }
        var left = base - act.indices.filter { tiers[it] > 0 }.sumOf { taken[it] }
        for (i in act.indices.filter { tiers[it] == 0 }) {
            taken[i] = minOf(wants[i], left.coerceAtLeast(0))
            left -= taken[i]
        }
        val debtAfter = act.indices.filter { tiers[it] > 0 }.associate { act[it].key to wants[it] - taken[it] }
        return WithholdResult(net, act.indices.map { WithholdLine(act[it], now[it], taken[it], carried[it], back[it]) }, capBp, debtAfter)
    }

    /** [total] делится по весам [weights] до копейки; остаток копеек получают самые большие дробные части (при равенстве — первые). */
    fun splitProportional(total: Kop, weights: List<Kop>): List<Kop> {
        val sum = weights.sum()
        if (sum <= 0 || total <= 0) return weights.map { 0L }
        val parts = weights.map { total * it / sum }.toMutableList()
        var rest = total - parts.sum()
        val order = weights.indices.sortedWith(compareByDescending<Int> { (total * weights[it]) % sum }.thenBy { it })
        for (i in order) { if (rest <= 0) break; parts[i] += 1; rest-- }
        return parts
    }
}

/**
 * Правка «с даты» (как условия работы, [changedFrom]): запись строки [key], действовавшая на [from], заканчивается накануне,
 * новая запись [new] начинается с [from]. Прошлое не меняется. Если дальше уже есть запись этой строки, новая заканчивается
 * перед ней: записи одной строки не пересекаются.
 * [today] — день ввода: если [from] раньше него, правка задним числом (задача №28): выплаты, которые уже пришли, остаются как были,
 * в записях помнится день ввода ([Withhold.enteredOn]) и прежний конец оборванной записи ([Withhold.cuts]).
 */
fun Job.withholdChangedFrom(key: String, from: Date, new: Withhold, today: Date? = null): Job {
    val line = withholds.filter { it.key == key }
    val others = withholds.filter { it.key != key }
    val laterStart: Date? = line.mapNotNull { it.from }.filter { it > from }.minOrNull()
    val retro = today != null && from < today
    val replaced = line.firstOrNull { it.from == from }
    val old = line.mapNotNull { r ->
        val rFrom = r.from
        val rUntil = r.until
        when {
            rFrom == from -> null
            rFrom != null && rFrom > from -> r
            rUntil != null && rUntil < from -> r
            else -> r.copy(until = from.plusDays(-1), cuts = if (retro && today != null) r.cuts + WithholdCut(today, rUntil) else r.cuts)
        }
    }
    val wanted = new.until
    val until: Date? = when {
        laterStart == null -> wanted
        wanted == null || wanted >= laterStart -> laterStart.plusDays(-1)
        else -> wanted
    }
    // Замена записи на ту же дату — исправление: дата ввода прежней записи остаётся.
    val entered = if (replaced != null) replaced.enteredOn else if (retro) today else null
    val added = new.copy(id = key, from = from, until = until, enteredOn = entered, cuts = emptyList())
    return copy(withholds = others + (old + added).sortedBy { it.from?.epochDay ?: Long.MIN_VALUE })
}

/**
 * Закончить строку [key]: последний день удержания — [last]. Прошлое не меняется; записи, которые ещё не начались, убираются.
 */
fun Job.withholdEndedOn(key: String, last: Date): Job {
    val line = withholds.filter { it.key == key }.mapNotNull { r ->
        val rFrom = r.from
        val rUntil = r.until
        when {
            rFrom != null && rFrom > last -> null
            rUntil != null && rUntil <= last -> r
            else -> r.copy(until = last)
        }
    }
    return copy(withholds = withholds.filter { it.key != key } + line)
}

/**
 * Новая строка удержаний. [today] — день ввода: если запись начинается раньше него, она введена задним числом
 * (задача №28): выплаты, которые уже пришли, остаются как были, недостающее удерживается с первой зарплаты после дня ввода.
 */
fun Job.withholdAdded(w: Withhold, today: Date? = null): Job {
    val from = w.from
    val retro = today != null && from != null && from < today
    return copy(withholds = withholds + w.copy(enteredOn = if (retro) today else null, cuts = emptyList()))
}

/** Записи удержаний такими, какими они были известны в конце дня [t]: введённые позже не входят, оборванные позже не оборваны. */
fun Job.withholdsKnownAt(t: Date): List<Withhold> = withholds.mapNotNull { it.knownAt(t) }

/** Дни, когда удержания менялись задним числом (по возрастанию): ввод записи и обрыв записи. */
fun Job.withholdCutDates(): List<Date> =
    (withholds.mapNotNull { it.enteredOn } + withholds.flatMap { w -> w.cuts.map { it.on } }).distinct().sorted()

/** Строки удержаний работы: по одной записи на строку — действующая на [d], иначе последняя. Для списка в «Моих данных». */
fun Job.withholdLines(d: Date): List<Withhold> =
    withholds.groupBy { it.key }.values.map { rs ->
        val start = { r: Withhold -> r.from?.epochDay ?: Long.MIN_VALUE }
        rs.filter { it.activeOn(d) }.maxByOrNull(start)
            ?: rs.filter { start(it) > d.epochDay }.minByOrNull(start)
            ?: rs.maxByOrNull { it.until?.epochDay ?: Long.MAX_VALUE } ?: rs.first()
    }
