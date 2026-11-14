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
 * Режим [AllocMode.GOALS]: на цели [Profile.goalsBudget] в месяц. Режим [AllocMode.LIFE]: на цели всё, что осталось от дохода после
 * обязательного и [Profile.lifeTarget]; не хватает — цели 0, на жизнь меньше (это посчитает лесенка).
 */
internal class GoalFeed(
    private val p: Profile,
    private val cushionSum: () -> Kop,
    private val income: (YearMonth) -> Kop,
    private val other: (YearMonth) -> Kop,
) : PrepayFeed {
    val result = ArrayList<AllocMonth>()
    /** Месяц, когда цель набрана (ключ — [GoalKey]); у досрочки его нет. */
    val closedAt = HashMap<String, YearMonth>()
    private val order = p.goalOrder.filter { k -> GoalKey.goalId(k)?.let { id -> p.goals.any { it.id == id } } ?: true }.distinct()
    private val have = HashMap<String, Kop>()
    private val life = p.allocMode == AllocMode.LIFE

    private class Cur(val ym: YearMonth, val budget: Kop, val shortage: Kop, val freed: Kop, var r: Kop, val shares: ArrayList<AllocShare>)
    private var cur: Cur? = null

    init { order.forEach { have[it] = haveStart(it) } }

    private fun goalOf(key: String): Goal? = GoalKey.goalId(key)?.let { id -> p.goals.firstOrNull { it.id == id } }
    private fun accountOf(key: String): String? = if (key == GoalKey.CUSHION) p.cushionAccount else goalOf(key)?.account
    private fun dayOf(key: String): Int = if (key == GoalKey.CUSHION) GoalKey.CUSHION_DAY else goalOf(key)?.day ?: 10

    fun haveStart(key: String): Kop {
        val g = goalOf(key)
        return when {
            key == GoalKey.CUSHION -> p.cushionAccount?.let { a -> p.accounts.firstOrNull { it.name == a }?.balance } ?: 0L
            g != null -> if (g.account != null) p.accounts.firstOrNull { it.name == g.account }?.balance ?: 0L else g.have
            else -> 0L
        }
    }

    /** Сколько нужно накопить; 0 — цели нет (подушка не настроена) или она без суммы (досрочка). */
    fun target(key: String): Kop {
        val g = goalOf(key)
        return when {
            key == GoalKey.CUSHION -> cushionSum()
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

    override fun offer(ym: YearMonth, paid: Kop, freed: Kop): Kop {
        val raw = if (life) income(ym) - other(ym) - paid - p.lifeTarget else p.goalsBudget
        val budget = maxOf(0L, raw)
        val c = Cur(ym, budget, if (life) maxOf(0L, -raw) else 0L, freed, budget, ArrayList())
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
        cur = null
    }
}

/** Правки порядка целей (задача №40): одна функция — один новый [Profile]. */
object GoalEdits {
    /** Порядок по умолчанию: подушка (если настроена), досрочка кредитов, потом накопления по сроку. */
    fun defaultOrder(p: Profile): List<String> = buildList {
        if (p.cushionMonths > 0 || p.cushionTarget > 0) add(GoalKey.CUSHION)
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

    /** Новая цель встаёт в конец очереди, если порядок уже задан. */
    fun add(p: Profile, key: String): Profile = if (p.goalOrder.isEmpty() || key in p.goalOrder) p else p.copy(goalOrder = p.goalOrder + key)

    fun remove(p: Profile, key: String): Profile = if (key in p.goalOrder) p.copy(goalOrder = p.goalOrder - key) else p
}
