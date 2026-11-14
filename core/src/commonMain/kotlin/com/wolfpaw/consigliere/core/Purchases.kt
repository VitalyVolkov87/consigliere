package com.wolfpaw.consigliere.core

import kotlin.math.abs

/**
 * Покупки (задача №19): будущая дата, возврат, разбивка чека, трата рядом со сверкой.
 *
 * Будущая покупка: запись с датой впереди сразу уменьшает деньги своей части ([Engine.now] считает все траты части),
 * а остаток счёта уменьшается только в её день ([Engine.balances]).
 * Возврат ([Op.refundOf]) возвращает деньги в часть покупки, а не в часть дня возврата; остаток счёта растёт в день возврата.
 * Возврат с будущей датой деньги части не увеличивает, пока дата не наступила.
 */
object Purchases {
    /** Конец номера записи, которая забирает на себя недостачу сверки (трата «уже в остатке»). */
    const val TAKEOVER = "~nc"
    const val TAKEOVER_NOTE = "Уже в остатке: вернули в «Без категории»"

    /** Возвраты, которые уже наступили, как записи на дату покупки: так они уменьшают траты её части. */
    fun refundsInParts(p: Profile, today: Date, savings: Set<String>): List<Op> {
        val byId = p.ops.associateBy { it.id }
        return p.ops.filter { it.refundOf.isNotEmpty() && it.amount > 0 && it.date <= today && it.account !in savings }
            .mapNotNull { r -> byId[r.refundOf]?.takeIf { it.amount < 0 }?.let { r.copy(date = it.date) } }
    }

    /** Сколько ещё можно вернуть по покупке [id]; 0, если покупки нет. */
    fun remaining(p: Profile, id: String): Kop {
        val buy = p.ops.firstOrNull { it.id == id && it.amount < 0 } ?: return 0L
        return maxOf(0L, -buy.amount - p.ops.filter { it.refundOf == id }.sumOf { it.amount })
    }

    /**
     * Возврат [amount] по покупке [id] в день [date] на счёт покупки. Категория — [category] или категория покупки.
     * null, если покупки нет или сумма больше, чем осталось вернуть.
     */
    fun refund(p: Profile, id: String, amount: Kop, date: Date, newId: String, category: String? = null): Profile? {
        val buy = p.ops.firstOrNull { it.id == id && it.amount < 0 } ?: return null
        if (amount <= 0L || amount > remaining(p, id)) return null
        val cat = category ?: buy.category
        return p.copy(ops = p.ops + Op(newId, date, amount, buy.account, cat, "Возврат: ${buy.note.ifBlank { buy.category }}", refundOf = id))
    }

    /** Разбивка верна: не меньше двух строк, каждая больше нуля, сумма равна [total] (без знака). */
    fun splitValid(total: Kop, lines: List<SplitLine>): Boolean = lines.size >= 2 && lines.all { it.amount > 0L } && lines.sumOf { it.amount } == abs(total)

    /** Сколько потрачено по каждой категории (с разбивкой чеков), возвраты вычтены. Без переводов и сверки. */
    fun byCategory(ops: List<Op>): Map<String, Kop> {
        val out = LinkedHashMap<String, Kop>()
        for (o in ops) {
            if (o.category == OpCat.TRANSFER || o.category == OpCat.RECON) continue
            if (o.amount < 0) o.lines().forEach { out[it.category] = (out[it.category] ?: 0L) + it.amount }
            else if (o.refundOf.isNotEmpty()) out[o.category] = (out[o.category] ?: 0L) - o.amount
        }
        return out
    }

    /**
     * Нужен ли вопрос «уже в остатке или после сверки» (макет 2.12): трата на счёте с датой не позже последней сверки
     * этого счёта. Остаток счёта тогда мог уже её учесть.
     */
    fun needsReconQuestion(p: Profile, account: String, date: Date, today: Date): Boolean {
        val r = p.reconciledOn[account] ?: return false
        return date <= today && date <= r
    }

    private fun partOf(e: Engine, d: Date): Part? {
        val from = e.profile.planFrom?.takeIf { it.ym == d.ym } ?: d.ym.first
        return splitMonth(d.ym, e.paydays(d.ym), 0L, from).firstOrNull { it.contains(d) }
    }

    /** Недостача сверки счёта в части даты [d], которую ещё не забрала ни одна трата «уже в остатке». */
    private fun shortfall(e: Engine, account: String, d: Date, skip: String): Kop {
        val part = partOf(e, d) ?: return 0L
        val ops = e.profile.ops.filter { it.account == account && part.contains(it.date) && it.id != skip + TAKEOVER }
        val short = ops.filter { it.category == OpCat.NONE && it.note == Reconcile.NOTE && it.amount < 0 }.sumOf { -it.amount }
        val taken = ops.filter { it.id.endsWith(TAKEOVER) }.sumOf { it.amount }
        return maxOf(0L, short - taken)
    }

    /**
     * Записать трату [op] рядом со сверкой. [inBalance] = true («да, уже в остатке»): остаток не меняется, а запись забирает
     * на себя недостачу сверки того же счёта и части (не больше своей суммы): плюс «Без категории» с тем же признаком,
     * так что общая трата части не удваивается. false («ещё не списалась»): остаток уменьшается один раз.
     */
    fun addAtRecon(e: Engine, op: Op, inBalance: Boolean): Profile {
        val p = e.profile
        if (!inBalance) return p.copy(ops = p.ops + op.copy(inBalance = false))
        val take = minOf(-op.amount, shortfall(e, op.account, op.date, op.id))
        val ops = p.ops + op.copy(inBalance = true) +
            (if (take > 0L) listOf(Op(op.id + TAKEOVER, op.date, take, op.account, OpCat.NONE, TAKEOVER_NOTE, inBalance = true)) else emptyList())
        return p.copy(ops = ops)
    }

    /** Правка записи: у траты «уже в остатке» забранная недостача пересчитывается. */
    fun replace(e: Engine, op: Op): Profile {
        val p = e.profile
        val had = p.ops.any { it.id == op.id + TAKEOVER }
        val clean = p.copy(ops = p.ops.filterNot { it.id == op.id + TAKEOVER }.map { if (it.id == op.id) op else it })
        if (!had || op.amount >= 0L) return clean
        val take = minOf(-op.amount, shortfall(Engine(clean, e.cal, e.horizon), op.account, op.date, op.id))
        if (take <= 0L) return clean
        return clean.copy(ops = clean.ops + Op(op.id + TAKEOVER, op.date, take, op.account, OpCat.NONE, TAKEOVER_NOTE, inBalance = true))
    }

    /** Удаление записи: вместе с её недостачей «уже в остатке» и возвратами по ней. */
    fun delete(p: Profile, id: String): Profile = p.copy(ops = p.ops.filterNot { it.id == id || it.id == id + TAKEOVER || it.refundOf == id })
}
