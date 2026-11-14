package com.wolfpaw.consigliere.core

/** Ключи целей в [Profile.goalOrder] (задача №40). */
object GoalKey {
    const val CUSHION = "cushion"
    const val PREPAY = "prepay"
    /** Подушка уходит на её счёт 10-го числа, как цель с днём по умолчанию. */
    const val CUSHION_DAY = 10
    fun goal(id: String) = "goal:$id"
    fun goalId(key: String): String? = if (key.startsWith("goal:")) key.removePrefix("goal:") else null
}

/** Как считать деньги на цели ([Profile.allocMode]). */
object AllocMode {
    /** Держать на жизнь [Profile.lifeTarget] в месяц, всё сверх идёт в цели по порядку. */
    const val LIFE = "life"
    /** На цели [Profile.goalsBudget] в месяц по порядку, остальное на жизнь. */
    const val GOALS = "goals"
}

/** Сколько ушло в цель [key] в месяце. У досрочки — всё, что ушло в долги, с платежами закрытых кредитов. */
data class AllocShare(val key: String, val amount: Kop)

/**
 * Деньги на цели месяца: [budget] — сколько отдано целям, [shortage] — сколько не хватило до [Profile.lifeTarget] (режим «Держать на жизнь»:
 * на жизнь меньше, цели 0), [shares] — по целям в порядке очереди, [freed] — платежи закрытых кредитов (идут в досрочку сверх [budget] в режиме
 * «На цели в месяц»), [left] — осталось, потому что все цели набраны или закрыты: эти деньги вернутся на жизнь.
 */
data class AllocMonth(val ym: YearMonth, val budget: Kop, val shortage: Kop, val shares: List<AllocShare>, val freed: Kop, val left: Kop) {
    fun of(key: String): Kop = shares.firstOrNull { it.key == key }?.amount ?: 0L
}

/**
 * Лента целей по порядку (задача №40). [payoff] спрашивает у неё сумму досрочки месяца ([offer]), потом сообщает, сколько ушло ([spent]).
 * Деньги месяца идут в первую незакрытую цель по [Profile.goalOrder]; набранная отдаёт остаток следующей; досрочка берёт, сколько
 * может принять долг, остальное идёт дальше. Месяц, где досрочки нет ([noPrepayIn]), досрочка пропускается как закрытая.
 *
 * Режим [AllocMode.GOALS]: на цели [Profile.goalsBudget] в месяц.
 *
 * Режим [AllocMode.LIFE]: сначала лесенка с постоянным N на жизнь ([Profile.lifeTarget] вниз до 100 ₽): резерв не уходит в минус
 * по всему плану, обязательное покрыто. Целям идёт только свободное сверх того, что отложено на будущие узкие месяцы:
 *  - резерв сверх нужного лесенке (на старте и накопленный) отдаётся целям сразу;
 *  - остаток месяца делится на ровные взносы до узкого месяца (как лесенка жизни), в месяц с нехваткой взнос 0.
 * Будущие платежи по кредитам берутся без досрочки ([futurePaid]): досрочка их только уменьшит, цели никогда не берут отложенное.
 * N не держится даже без целей: цели 0, на жизнь выходит меньше (первая ступенька лесенки), нехватка — [AllocMonth.shortage].
 * Долю каждой цели на накопительном счёте ведёт лента сама: [haveStart], [drain].
 */
internal class GoalFeed(
    private val p: Profile,
    private val months: List<YearMonth>,
    private val cushionSum: () -> Kop,
    private val income: (YearMonth) -> Kop,
    private val other: (YearMonth) -> Kop,
    /** Платежи по кредитам месяца без досрочки ленты: верхняя оценка будущих платежей. */
    private val futurePaid: (YearMonth) -> Kop,
    /** Траты и переводы с накопительных счетов в месяце (счёт, сумма): уменьшают доли целей на этом счёте. */
    private val drain: (YearMonth) -> Map<String, Kop>,
) : PrepayFeed {
    val result = ArrayList<AllocMonth>()
    /** Месяц, когда цель набрана (ключ — [GoalKey]); у досрочки его нет. */
    val closedAt = HashMap<String, YearMonth>()
    private val order = p.goalOrder.filter { k -> GoalKey.goalId(k)?.let { id -> p.goals.any { it.id == id } } ?: true }.distinct()
    private val have = HashMap<String, Kop>()
    private val start = HashMap<String, Kop>()
    private val life = p.allocMode == AllocMode.LIFE
    private val lifeN = p.lifeTarget / STEP * STEP
    private var reserve: Kop = p.reserveStart
    private val netCache = HashMap<YearMonth, Kop>()

    private class Cur(val ym: YearMonth, val budget: Kop, val shortage: Kop, val freed: Kop, var r: Kop, val shares: ArrayList<AllocShare>, val free: Kop, val lifeUsed: Kop)
    private var cur: Cur? = null

    init {
        initShares()
        // Цель, которая набрана уже на старте, закрыта с первого месяца.
        for (k in order) if (k != GoalKey.PREPAY && target(k) > 0L && (have[k] ?: 0L) >= target(k)) closedAt[k] = p.startMonth
    }

    private fun goalOf(key: String): Goal? = GoalKey.goalId(key)?.let { id -> p.goals.firstOrNull { it.id == id } }
    private fun savingsAccount(name: String?): Account? = p.accounts.firstOrNull { it.name == name && it.kind == Account.Kind.SAVINGS }
    /** Счёт цели: у подушки — только накопительный (без него подушки нет). */
    private fun accountOf(key: String): String? = if (key == GoalKey.CUSHION) p.cushionAccount?.takeIf { savingsAccount(it) != null } else goalOf(key)?.account
    private fun dayOf(key: String): Int = if (key == GoalKey.CUSHION) GoalKey.CUSHION_DAY else goalOf(key)?.day ?: 10

    /**
     * Доли целей в деньгах на счетах. Цель без счёта — своё «уже есть». Цели на одном накопительном счёте делят его остаток, а не
     * считают каждая весь: «уже есть», заданное у цели, берётся первым, остальное идёт по порядку целей до их сумм, последняя берёт остаток.
     * Цель одна на счёте — берёт весь остаток, как раньше.
     */
    private fun initShares() {
        val chains = order.filter { accountOf(it) != null }.groupBy { accountOf(it)!! }
        for (k in order) if (accountOf(k) == null) start[k] = goalOf(k)?.have ?: 0L
        for ((acc, keys) in chains) {
            var rest = p.accounts.firstOrNull { it.name == acc }?.balance ?: 0L
            if (keys.size == 1) { start[keys[0]] = rest; continue }
            for (k in keys) goalOf(k)?.takeIf { it.have > 0 }?.let { g -> val x = minOf(g.have, maxOf(0L, rest)); start[k] = x; rest -= x }
            val others = keys.filter { it !in start }
            others.forEachIndexed { i, k ->
                val cap = if (k == GoalKey.CUSHION) cushionSum() else goalOf(k)?.target ?: 0L
                val x = if (i == others.lastIndex || cap <= 0L) maxOf(0L, rest) else minOf(maxOf(0L, rest), cap)
                start[k] = x; rest -= x
            }
        }
        order.forEach { have[it] = start[it] ?: 0L }
    }

    /** Сколько у цели [key] на начало плана: её доля счёта или своё «уже есть». */
    fun haveStart(key: String): Kop = start[key] ?: 0L

    /** Сколько нужно накопить; 0 — цели нет (подушка не настроена или без накопительного счёта) или она без суммы (досрочка). */
    fun target(key: String): Kop {
        val g = goalOf(key)
        return when {
            key == GoalKey.CUSHION -> if (accountOf(key) == null) 0L else cushionSum()
            g != null && g.target > 0 -> g.target
            // Цель без суммы (старый файл): сколько набралось бы взносами по плану до её месяца.
            g != null -> haveStart(key) + g.monthly * maxOf(0, (g.until.y - p.startMonth.y) * 12 + g.until.m - p.startMonth.m + 1)
            else -> 0L
        }
    }

    private fun open(key: String, ym: YearMonth): Boolean {
        val t = target(key)
        if (t <= 0L || (have[key] ?: 0L) >= t) return false
        return key != GoalKey.CUSHION || ym >= (p.cushionFrom ?: p.startMonth)
    }

    /** Отдать цели [key] из [r]; возвращает, сколько взяла. */
    private fun place(c: Cur, key: String, r: Kop): Kop {
        if (r <= 0L || !open(key, c.ym)) return 0L
        val x = minOf(r, target(key) - (have[key] ?: 0L))
        c.shares += AllocShare(key, x)
        // Взнос до даты остатков уже лежит на счёте цели: к «уже есть» его второй раз не прибавляем.
        val counted = accountOf(key) == null || c.ym.day(dayOf(key)) > p.balancesAt
        val now = (have[key] ?: 0L) + if (counted) x else 0L
        have[key] = now
        if (now >= target(key)) closedAt.putIfAbsent(key, c.ym)
        return x
    }

    private fun net(ym: YearMonth): Kop = netCache.getOrPut(ym) { income(ym) - other(ym) }

    /** Режим «Держать на жизнь»: сколько отдать целям в месяце [ym] и сколько на жизнь выходит вместо N; см. описание класса. */
    private fun lifeAlloc(ym: YearMonth, paid: Kop): Triple<Kop, Kop, Kop> {
        val rest = months.filter { it >= ym }.ifEmpty { listOf(ym) }
        // Деньги месяца до жизни: доходы − обязательное − платежи по кредитам (в этом месяце — настоящие, дальше — без досрочки).
        val h = rest.mapIndexed { i, m -> net(m) - if (i == 0) paid else futurePaid(m) }
        val f = h.map { it - lifeN }
        val pre = LongArray(f.size); var acc = 0L
        f.forEachIndexed { i, x -> acc += x; pre[i] = acc }
        if (pre.all { reserve + it >= 0L }) {
            // Нужный лесенке резерв — чтобы пережить самый глубокий провал; всё сверх него свободно сразу.
            val need = maxOf(0L, -pre.min())
            val extra = maxOf(0L, reserve - need)
            val r2 = reserve - extra
            var g = 0L; var cnt = 0
            if (f[0] >= 0L) {
                g = Long.MAX_VALUE
                for (j in f.indices) { if (f[j] >= 0L) cnt++; if (cnt > 0) g = minOf(g, (r2 + pre[j]) / cnt) }
                g = maxOf(0L, g / STEP * STEP)
            }
            return Triple(extra + g, 0L, lifeN)
        }
        // N не держится: целям 0, на жизнь первая ступенька лесенки.
        acc = 0L; var best = Long.MAX_VALUE
        h.forEachIndexed { j, x -> acc += x; best = minOf(best, floorDiv(reserve + acc, (j + 1).toLong()).let { floorDiv(it, STEP) * STEP }) }
        return Triple(0L, maxOf(0L, lifeN - best), best)
    }

    override fun offer(ym: YearMonth, paid: Kop, freed: Kop): Kop {
        val (free, shortage, lifeUsed) = if (life) lifeAlloc(ym, paid) else Triple(p.goalsBudget, 0L, 0L)
        val c = Cur(ym, free, shortage, freed, free, ArrayList(), net(ym) - paid, lifeUsed)
        cur = c
        val idx = order.indexOf(GoalKey.PREPAY)
        for (k in if (idx < 0) order else order.take(idx)) c.r -= place(c, k, c.r)
        // Платежи закрытых кредитов идут в досрочку сверх денег на цели; в режиме «Держать на жизнь» они уже в остатке денег месяца.
        return if (idx < 0 || p.noPrepayIn(ym)) 0L else c.r + (if (life) 0L else freed)
    }

    override fun spent(ym: YearMonth, x: Kop) {
        val c = cur ?: return
        val idx = order.indexOf(GoalKey.PREPAY)
        if (idx >= 0) {
            // Сначала уходят платежи закрытых кредитов, остальное берётся из денег на цели.
            c.r -= minOf(c.r, maxOf(0L, x - if (life) 0L else c.freed))
            if (x > 0L) c.shares += AllocShare(GoalKey.PREPAY, x)
            for (k in order.drop(idx + 1)) c.r -= place(c, k, c.r)
        }
        // Доли в порядке очереди: досрочка записана там, где стоит в списке.
        val shares = order.mapNotNull { k -> c.shares.firstOrNull { it.key == k } }
        result += AllocMonth(ym, c.budget, c.shortage, shares, if (life) 0L else c.freed, c.r)
        // Резерв при N на жизнь: что пришло, минус жизнь, минус всё отданное целям. Нераспределённое остаётся в резерве и вернётся на жизнь.
        if (life) reserve += c.free - c.lifeUsed - shares.sumOf { it.amount }
        // Траты и переводы с накопительных счетов уменьшают доли целей на них: сначала последней по порядку.
        for ((acc, out) in drain(ym)) {
            var rest = out
            for (k in order.filter { accountOf(it) == acc }.reversed()) { val y = minOf(rest, have[k] ?: 0L); have[k] = (have[k] ?: 0L) - y; rest -= y }
        }
        cur = null
    }

    private companion object {
        val STEP = rub(100)
        fun floorDiv(a: Long, b: Long): Long { val q = a / b; return if (a % b != 0L && (a < 0) != (b < 0)) q - 1 else q }
    }
}

/** Правки порядка целей (задача №40): одна функция — один новый [Profile]. */
object GoalEdits {
    /** Подушка настроена: есть сумма или месяцы расходов и накопительный счёт, где она лежит (без счёта подушки нет). */
    fun cushionReady(p: Profile): Boolean = (p.cushionMonths > 0 || p.cushionTarget > 0) && p.accounts.any { it.name == p.cushionAccount && it.kind == Account.Kind.SAVINGS }

    /** Порядок по умолчанию: подушка (если настроена), досрочка кредитов, потом накопления по сроку. */
    fun defaultOrder(p: Profile): List<String> = buildList {
        if (cushionReady(p)) add(GoalKey.CUSHION)
        add(GoalKey.PREPAY)
        p.goals.sortedBy { it.until }.forEach { add(GoalKey.goal(it.id)) }
    }

    /** Суммы режимов, которых ещё нет: «На цели» — прежняя досрочка и взносы целей, «Жизнь» — сколько на жизнь сейчас ([lifeNow], до 100 ₽ вниз). */
    private fun seeded(p: Profile, lifeNow: Kop): Profile = p.copy(
        goalsBudget = if (p.goalsBudget > 0) p.goalsBudget else p.prepay + p.goals.sumOf { it.monthly },
        lifeTarget = if (p.lifeTarget > 0) p.lifeTarget else lifeNow / 10_000 * 10_000,
    )

    /** Выбрать режим [mode]. Порядок целей пуст — он создаётся: подушка, досрочка, накопления. */
    fun setMode(p: Profile, mode: String, lifeNow: Kop): Profile {
        val s = seeded(p, lifeNow).copy(allocMode = mode)
        return if (s.goalOrder.isEmpty()) s.copy(goalOrder = defaultOrder(s)) else s
    }

    /** Сумма режима: [Profile.lifeTarget] или [Profile.goalsBudget] по текущему режиму. */
    fun setAmount(p: Profile, k: Kop): Profile = if (p.allocMode == AllocMode.LIFE) p.copy(lifeTarget = k) else p.copy(goalsBudget = k)

    /** Сдвинуть цель [key] на [delta] мест (−1 выше, +1 ниже); на краю ничего не меняется. */
    fun move(p: Profile, key: String, delta: Int): Profile {
        val i = p.goalOrder.indexOf(key)
        val j = i + delta
        if (i < 0 || j !in p.goalOrder.indices) return p
        val l = p.goalOrder.toMutableList(); l.removeAt(i); l.add(j, key)
        return p.copy(goalOrder = l)
    }

    /** Подушка (задача №40): месяцы расходов или сумма, счёт, «копить с», «накопить к». Без накопительного счёта или без суммы подушку не создаём: данные не меняются. */
    fun setCushion(p: Profile, months: Int, target: Kop, account: String?, from: YearMonth?, by: YearMonth?): Profile {
        val s = p.copy(cushionMonths = months, cushionTarget = target, cushionAccount = account, cushionFrom = from, cushionBy = by)
        return if (cushionReady(s)) add(s, GoalKey.CUSHION) else p
    }

    /** Новый порядок [keys] после перетаскивания: принимается, только если это те же цели, что и были. */
    fun reorder(p: Profile, keys: List<String>): Profile = if (keys.size == p.goalOrder.size && keys.toSet() == p.goalOrder.toSet()) p.copy(goalOrder = keys) else p

    /** Новая цель встаёт в конец очереди, если порядок уже задан. */
    fun add(p: Profile, key: String): Profile = if (p.goalOrder.isEmpty() || key in p.goalOrder) p else p.copy(goalOrder = p.goalOrder + key)

    fun remove(p: Profile, key: String): Profile = if (key in p.goalOrder) p.copy(goalOrder = p.goalOrder - key) else p
}
