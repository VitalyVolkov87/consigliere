package com.wolfpaw.consigliere.core

import kotlin.math.abs

/** Названия категорий, на которые опирается сверка. */
object OpCat {
    const val NONE = "Без категории"
    const val RECON = "Сверка"
    const val TRANSFER = "Перевод"
    /** Лишние деньги при сверке сверх «Без категории»: идут в деньги на жизнь до узкого месяца (FIN-RECONCILE). */
    const val RECON_INCOME = "Доход при сверке"
}

/**
 * Отрезок времени между прошлой сверкой и сегодня, к которому можно отнести разницу: часть месяца
 * или целый месяц, если он до начала плана. [start]–[end] — отрезок целиком, [from]–[to] — только его дни
 * внутри «с прошлой сверки по сегодня».
 */
data class ReconSpan(val start: Date, val end: Date, val from: Date, val to: Date, val inPlan: Boolean) {
    val days: Int get() = (to.epochDay - from.epochDay + 1).toInt()
}

/** Счёт, по которому введён остаток: [calc] — по расчёту, [actual] — введено, [since] — когда сверяли в прошлый раз. */
data class ReconEntry(val name: String, val kind: Account.Kind, val calc: Kop, val actual: Kop, val since: Date) {
    val diff: Kop get() = actual - calc
}

/** Похоже на перевод между своими счетами: с [from] ушло, на [to] пришло [amount]. */
data class ReconTransfer(val from: String, val to: String, val amount: Kop)

/**
 * Плановая сумма последних 3 дней, которая, похоже, ещё не прошла. [amount] — часть разницы на счёте [account]:
 * минус — доход не пришёл, плюс — платёж не списан.
 */
data class ReconPending(val flow: Flow, val account: String, val amount: Kop)

/**
 * Разбор сверки до ответов человека: что введено, что похоже на перевод, какие суммы «ещё не прошли»,
 * между какими частями можно поделить не объяснённую разницу и какая часть предлагается по умолчанию.
 */
data class ReconDraft(
    val today: Date,
    val entries: List<ReconEntry>,
    val transfer: ReconTransfer?,
    val pending: List<ReconPending>,
    val spans: List<ReconSpan>,
    val defaultSpan: Int,
    /** «Без категории» по отрезкам: сколько уже потрачено (не меньше нуля). */
    val noCat: List<Kop>,
    /** Не объяснённая разница по своим счетам при ответах по умолчанию. */
    val unexplained: Kop,
    /** Прошлая сверка самого давнего из счетов с разницей. */
    val oldest: Date?,
    val oldestAccount: String?,
) {
    val ownDiff: Kop get() = entries.filter { it.kind == Account.Kind.OWN }.sumOf { it.diff }
    /** Нужно ли задавать вопросы: перевод, «ещё не прошла» или выбор части. */
    val ask: Boolean get() = transfer != null || pending.isNotEmpty() || (spans.size > 1 && unexplained != 0L)
}

/**
 * Ответы человека. [transfer] — записать перевод; [notPending] — номера «ещё не прошла», на которые ответили «нет,
 * другая разница»; [span] — выбранный отрезок (null — по умолчанию); [split] — доли отрезков, если разница делится.
 */
data class ReconAnswers(val transfer: Boolean = true, val notPending: Set<Int> = emptySet(), val span: Int? = null, val split: List<Long>? = null)

/** Строка итога сверки. [title] — счёт или название плановой суммы; [span] — отрезок для трат и дохода. */
data class ReconLine(val kind: Kind, val amount: Kop, val title: String = "", val span: ReconSpan? = null) {
    enum class Kind { TRANSFER, PENDING, SPEND, REFUND, INCOME, CAPITAL }
}

data class ReconResult(val ops: List<Op>, val lines: List<ReconLine>, val unexplained: Kop)

/**
 * Сверка остатков (FIN-RECONCILE, решения 9В и 10). Всё считается здесь чистыми функциями; интерфейс только
 * задаёт вопросы и применяет результат. Деньги — в копейках, остаток счёта — со знаком (долг кредитки — минус).
 */
object Reconcile {
    private const val NOTE = "Разница при сверке"

    /** Когда сверяли счёт в последний раз; null — ещё ни разу. Старые данные помнят одну дату на все счета. */
    fun lastDate(p: Profile, name: String): Date? = p.reconciledOn[name] ?: if (p.reconciledOn.isEmpty()) p.reconciledAt else null

    /** С какого дня считать разницу по счёту: прошлая сверка, а если её не было — дата введённых остатков. */
    fun since(p: Profile, name: String): Date = lastDate(p, name) ?: p.balancesAt

    private data class Bound(val start: Date, val end: Date, val inPlan: Boolean)

    /** Части месяца как в «Сейчас»; месяц вне плана (и дни до начала плана) — один отрезок. */
    private fun bounds(e: Engine, ym: YearMonth): List<Bound> {
        if (e.plan.none { it.ym == ym }) return listOf(Bound(ym.first, ym.last, false))
        val from = e.profile.planFrom?.takeIf { it.ym == ym } ?: ym.first
        val pre = if (from > ym.first) listOf(Bound(ym.first, from.plusDays(-1), false)) else emptyList()
        return pre + splitMonth(ym, e.paydays(ym), 0L, from).map { Bound(it.start, it.end, true) }
    }

    /** Отрезки от дня [since] до [today] включительно: части месяцев, в которых прошли эти дни. */
    fun spans(e: Engine, since: Date, today: Date): List<ReconSpan> {
        val from0 = if (since > today) today else since
        val out = ArrayList<ReconSpan>()
        var ym = from0.ym
        while (ym <= today.ym) {
            for (b in bounds(e, ym)) {
                if (b.end < from0 || b.start > today) continue
                out += ReconSpan(b.start, b.end, maxOf(b.start, from0), minOf(b.end, today), b.inPlan)
            }
            ym = ym.next()
        }
        return out
    }

    /** Часть по умолчанию: где с прошлой сверки прошло больше дней; при равенстве — более поздняя. */
    fun defaultSpan(spans: List<ReconSpan>): Int = spans.indices.maxWithOrNull(compareBy<Int>({ spans[it].days }, { it })) ?: 0

    /**
     * Разделить [total] по весам [weights]: каждая доля, кроме последней с весом больше нуля, — целые рубли вниз,
     * последняя получает остаток (с копейками). Знак [total] сохраняется. Суммы — до миллиарда копеек.
     */
    fun splitWeighted(total: Kop, weights: List<Long>): List<Kop> {
        if (weights.isEmpty()) return emptyList()
        val sum = weights.sum()
        if (sum <= 0L) return weights.map { 0L }
        val a = abs(total)
        val sign = if (total < 0) -1L else 1L
        val last = weights.indexOfLast { it > 0 }
        val out = weights.map { w -> a * w / sum / 100 * 100 }.toMutableList()
        out[last] = a - weights.indices.filter { it != last }.sumOf { out[it] }
        return out.map { it * sign }
    }

    /**
     * Деление, когда часть долей названа вручную ([fixed]: номер → сумма, не отрицательная): остальное делится
     * между неназванными по весам. null, если названное не помещается в [total] или названы все доли и сумма не сходится.
     * [total] и доли — без знака.
     */
    fun splitFixed(total: Kop, weights: List<Long>, fixed: Map<Int, Kop>): List<Kop>? {
        if (fixed.values.any { it < 0 }) return null
        val used = fixed.values.sum()
        val free = weights.indices.filter { it !in fixed }
        if (free.isEmpty()) return if (used == total) weights.indices.map { fixed.getValue(it) } else null
        if (used > total) return null
        val rest = splitWeighted(total - used, free.map { weights[it] })
        return weights.indices.map { i -> fixed[i] ?: rest[free.indexOf(i)] }
    }

    /** Похоже на перевод: на одном своём счёте меньше, чем по расчёту, на другом больше. */
    fun transfer(own: List<ReconEntry>): ReconTransfer? {
        val minus = own.filter { it.diff < 0 }.minByOrNull { it.diff }
        val plus = own.filter { it.diff > 0 }.maxByOrNull { it.diff }
        if (minus == null || plus == null) return null
        return ReconTransfer(minus.name, plus.name, minOf(-minus.diff, plus.diff))
    }

    /**
     * Плановые доходы и платежи последних 3 дней, которые могли ещё не пройти: по расчёту они уже учтены на своём счёте,
     * а разница ([resid]) того же знака и не меньше. Берутся только строки после последней сверки счёта.
     */
    private fun expected(e: Engine, today: Date, resid: Map<String, Kop>, since: Map<String, Date>): List<ReconPending> {
        val p = e.profile
        val lo = today.plusDays(-3)
        val flows = listOf(today.ym.prev(), today.ym).filter { it >= p.startMonth }
            .flatMap { e.incomes(it) + e.fixed(it) }
            .filter { it.date >= lo && it.date <= today && it.date > p.balancesAt && !e.done(it) }
            .sortedByDescending { it.date }
        val left = resid.toMutableMap()
        val out = ArrayList<ReconPending>()
        for (f in flows) {
            for ((acc, delta) in e.moves(f)) {
                val r = left[acc] ?: continue
                val s = since[acc] ?: continue
                val c = -delta
                if (delta == 0L || r == 0L || f.date <= s || (r < 0) != (c < 0) || abs(c) > abs(r)) continue
                out += ReconPending(f, acc, c)
                left[acc] = r - c
            }
        }
        return out
    }

    /** Сколько «Без категории» уже потрачено в отрезке (не меньше нуля): столько можно вернуть лишними деньгами. */
    private fun noCategory(p: Profile, s: ReconSpan): Kop {
        val savings = p.accounts.filter { it.kind == Account.Kind.SAVINGS }.map { it.name }.toSet()
        val sum = p.ops.filter { it.category == OpCat.NONE && it.account !in savings && it.date >= s.start && it.date <= s.end }.sumOf { it.amount }
        return maxOf(0L, -sum)
    }

    /** Разбор сверки: [entered] — введённые остатки (имя счёта → остаток со знаком) на день [today]. */
    fun draft(e: Engine, today: Date, entered: Map<String, Kop>): ReconDraft {
        val p = e.profile
        val entries = e.balances(today).filter { it.name in entered }.map { a ->
            ReconEntry(a.name, a.kind, a.balance, entered.getValue(a.name), since(p, a.name))
        }
        val own = entries.filter { it.kind == Account.Kind.OWN && it.diff != 0L }
        val tr = transfer(own)
        val resid = own.associate { it.name to it.diff }.toMutableMap()
        if (tr != null) {
            resid[tr.from] = resid.getValue(tr.from) + tr.amount
            resid[tr.to] = resid.getValue(tr.to) - tr.amount
        }
        val open = resid.filterValues { it != 0L }
        val pending = expected(e, today, open, own.associate { it.name to it.since })
        val after = open.toMutableMap()
        for (x in pending) after[x.account] = after.getValue(x.account) - x.amount
        val oldest = own.minByOrNull { it.since }
        val parts = oldest?.let { spans(e, it.since, today) } ?: emptyList()
        return ReconDraft(today, entries, tr, pending, parts, defaultSpan(parts), parts.map { noCategory(p, it) },
            after.values.sum(), oldest?.since, oldest?.name)
    }

    /**
     * Записи по ответам. Недостача на своём счёте — трата «Без категории» в выбранной части; лишнее сначала возвращается
     * в «Без категории» этой части (не больше потраченного), остаток — «Доход при сверке». Накопления и кредитки —
     * «Сверка» без влияния на жизнь. У каждого счёта сумма записей равна разнице: остаток счёта сходится с введённым.
     */
    fun resolve(d: ReconDraft, a: ReconAnswers, newId: () -> String): ReconResult {
        val ops = ArrayList<Op>()
        val lines = ArrayList<ReconLine>()
        val resid = LinkedHashMap<String, Kop>()
        for (en in d.entries) {
            if (en.diff == 0L) continue
            if (en.kind == Account.Kind.OWN) resid[en.name] = en.diff
            else {
                ops += Op(newId(), d.today, en.diff, en.name, OpCat.RECON, NOTE)
                lines += ReconLine(ReconLine.Kind.CAPITAL, en.diff, en.name)
            }
        }
        val t = d.transfer
        if (t != null && a.transfer) {
            val note = "Сверка: ${t.from} → ${t.to}"
            ops += Op(newId(), d.today, -t.amount, t.from, OpCat.TRANSFER, note)
            ops += Op(newId(), d.today, t.amount, t.to, OpCat.TRANSFER, note)
            resid[t.from] = resid.getValue(t.from) + t.amount
            resid[t.to] = resid.getValue(t.to) - t.amount
            lines += ReconLine(ReconLine.Kind.TRANSFER, 0L, "${t.from} → ${t.to}")
        }
        val noCat = d.noCat.toMutableList()
        val cur = d.spans.lastIndex
        d.pending.forEachIndexed { i, x ->
            if (i in a.notPending) return@forEachIndexed
            val r = resid[x.account] ?: return@forEachIndexed
            resid[x.account] = r - x.amount
            if (x.amount < 0) {
                // Доход не пришёл: денег нет, это трата «Без категории» сегодня; придёт — вернётся лишними деньгами.
                ops += Op(newId(), d.today, x.amount, x.account, OpCat.NONE, "Ещё не пришло: ${x.flow.title}")
                if (cur >= 0) noCat[cur] = noCat[cur] - x.amount
            } else {
                // Платёж не списан: на жизнь не влияет, остаток счёта сходится.
                ops += Op(newId(), d.today, x.amount, x.account, OpCat.RECON, "Ещё не списано: ${x.flow.title}")
            }
            lines += ReconLine(ReconLine.Kind.PENDING, x.amount, x.flow.title)
        }
        val rest = resid.filterValues { it != 0L }
        val unexplained = rest.values.sum()
        if (rest.isNotEmpty() && d.spans.isNotEmpty()) {
            val n = d.spans.size
            val sp = a.split
            val weights: List<Long> = if (sp != null && sp.size == n && sp.sum() > 0L) sp
            else {
                val k = (a.span ?: d.defaultSpan).coerceIn(0, n - 1)
                d.spans.indices.map { if (it == k) 1L else 0L }
            }
            val pieces = rest.mapValues { (_, r) -> splitWeighted(r, weights) }
            val spent = LongArray(n)
            val refund = LongArray(n)
            val income = LongArray(n)
            // Недостача первой: так лишнее на другом счёте в той же части сначала уменьшает эти траты.
            for ((name, r) in rest) {
                if (r >= 0L) continue
                for (s in 0 until n) {
                    val x = pieces.getValue(name)[s]
                    if (x == 0L) continue
                    ops += Op(newId(), d.spans[s].to, x, name, OpCat.NONE, NOTE)
                    noCat[s] = noCat[s] - x
                    spent[s] += -x
                }
            }
            for ((name, r) in rest) {
                if (r <= 0L) continue
                for (s in 0 until n) {
                    val x = pieces.getValue(name)[s]
                    if (x <= 0L) continue
                    val back = minOf(x, noCat[s])
                    if (back > 0L) {
                        ops += Op(newId(), d.spans[s].to, back, name, OpCat.NONE, "$NOTE: вернули в «Без категории»")
                        noCat[s] = noCat[s] - back
                        refund[s] += back
                    }
                    val inc = x - back
                    if (inc > 0L) {
                        ops += Op(newId(), d.spans[s].to, inc, name, OpCat.RECON_INCOME, NOTE)
                        income[s] += inc
                    }
                }
            }
            for (s in 0 until n) {
                if (spent[s] != 0L) lines += ReconLine(ReconLine.Kind.SPEND, -spent[s], "", d.spans[s])
                if (refund[s] != 0L) lines += ReconLine(ReconLine.Kind.REFUND, refund[s], "", d.spans[s])
                if (income[s] != 0L) lines += ReconLine(ReconLine.Kind.INCOME, income[s], "", d.spans[s])
            }
        }
        return ReconResult(ops, lines, unexplained)
    }

    /**
     * Данные после сверки: записи [ops] добавлены, дата сверки ставится только счетам из [entered], то есть тем,
     * по которым введено число. Если ничего не введено, данные не меняются. Две сверки за день — отдельные записи.
     */
    fun apply(p: Profile, today: Date, entered: Set<String>, ops: List<Op>): Profile {
        if (entered.isEmpty()) return p
        val last = p.reconciledAt
        // Старые данные помнят одну дату сверки на все счета: сначала разносим её по счетам.
        val base: Map<String, Date> = if (p.reconciledOn.isEmpty() && last != null) p.accounts.associate { it.name to last } else p.reconciledOn
        return p.copy(ops = p.ops + ops, reconciledAt = today, reconciledOn = base + entered.associateWith { today })
    }
}
