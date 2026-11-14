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
     * null, если покупки нет, сумма больше, чем осталось вернуть, или дата возврата раньше даты покупки.
     */
    fun refund(p: Profile, id: String, amount: Kop, date: Date, newId: String, category: String? = null): Profile? {
        val buy = p.ops.firstOrNull { it.id == id && it.amount < 0 } ?: return null
        if (amount <= 0L || amount > remaining(p, id) || date < buy.date) return null
        val cat = category ?: buy.category
        return p.copy(ops = p.ops + Op(newId, date, amount, buy.account, cat, "Возврат: ${buy.note.ifBlank { buy.category }}", refundOf = id))
    }

    /** Разбивка верна: не меньше двух строк, каждая больше нуля, сумма равна [total] (без знака). */
    fun splitValid(total: Kop, lines: List<SplitLine>): Boolean = lines.size >= 2 && lines.all { it.amount > 0L } && lines.sumOf { it.amount } == abs(total)

    /**
     * Сколько потрачено по каждой категории (с разбивкой чеков), возвраты вычтены. Без переводов и сверки.
     * Запись «уже в остатке» (плюс «Без категории») вычитается: трата уже названа своей категорией, а недостача сверки
     * в «Без категории» не должна считаться второй раз.
     */
    fun byCategory(ops: List<Op>): Map<String, Kop> {
        val out = LinkedHashMap<String, Kop>()
        for (o in ops) {
            if (o.category == OpCat.TRANSFER || o.category == OpCat.RECON) continue
            if (o.amount < 0) o.lines().forEach { out[it.category] = (out[it.category] ?: 0L) + it.amount }
            else if (o.refundOf.isNotEmpty() || o.id.endsWith(TAKEOVER)) out[o.category] = (out[o.category] ?: 0L) - o.amount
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

    /** Запись сверки: недостача на счёте, «Без категории» с пометкой сверки. */
    private fun isShortfall(o: Op, account: String) = o.account == account && o.category == OpCat.NONE && o.note == Reconcile.NOTE && o.amount < 0L

    /**
     * Недостача первой сверки счёта [account] с датой не раньше [from] (FIN-SPEND-NEAR-RECONCILE): день и сколько из неё ещё
     * не забрано другими тратами «уже в остатке» (кроме записи [skip]). Дата сверки известна по её записи недостачи.
     * null, если такой недостачи нет.
     */
    private fun shortfall(p: Profile, account: String, from: Date, skip: String): Pair<Date, Kop>? {
        val taken = p.ops.filter { it.id.endsWith(TAKEOVER) && it.id != skip + TAKEOVER && it.account == account }.groupBy { it.date }
        return p.ops.filter { isShortfall(it, account) && it.date >= from }.groupBy { it.date }.entries.sortedBy { it.key.epochDay }
            .firstNotNullOfOrNull { (day, list) ->
                (list.sumOf { -it.amount } - (taken[day]?.sumOf { it.amount } ?: 0L)).takeIf { it > 0L }?.let { day to it }
            }
    }

    /** Запись, которая возвращает [take] в «Без категории» в день недостачи [day]: общая трата части не удваивается. */
    private fun takeover(op: Op, day: Date, take: Kop) = Op(op.id + TAKEOVER, day, take, op.account, OpCat.NONE, TAKEOVER_NOTE, inBalance = true)

    /**
     * Записать трату [op] рядом со сверкой. [inBalance] = true («да, уже в остатке»): остаток не меняется, а запись забирает
     * на себя недостачу первой сверки этого счёта с датой не раньше даты траты, в части этой недостачи и не больше её суммы:
     * плюс «Без категории» с тем же признаком, так что общая трата не удваивается. Остальное — обычная трата.
     * false («ещё не списалась»): остаток уменьшается один раз.
     */
    fun addAtRecon(e: Engine, op: Op, inBalance: Boolean): Profile {
        val p = e.profile
        if (!inBalance) return p.copy(ops = p.ops + op.copy(inBalance = false))
        val sf = if (op.amount < 0L) shortfall(p, op.account, op.date, op.id) else null
        val ops = p.ops + op.copy(inBalance = true) + (sf?.let { (day, free) -> listOf(takeover(op, day, minOf(-op.amount, free))) } ?: emptyList())
        return p.copy(ops = ops)
    }

    /**
     * Почему правку записи [op] нельзя сохранить; null, если можно. Возврат не больше «осталось вернуть + своя сумма» и не раньше
     * покупки; покупку нельзя уменьшить ниже суммы возвратов и сдвинуть позже возврата; сумма строк разбивки равна сумме записи.
     */
    fun editError(p: Profile, op: Op): String? {
        if (p.ops.none { it.id == op.id }) return "Записи нет"
        if (op.split.isNotEmpty() && !splitValid(op.amount, op.split)) return "Сумма строк чека должна равняться сумме записи"
        if (op.refundOf.isNotEmpty()) {
            val buy = p.ops.firstOrNull { it.id == op.refundOf && it.amount < 0L } ?: return null
            val limit = -buy.amount - p.ops.filter { it.refundOf == buy.id && it.id != op.id }.sumOf { it.amount }
            if (op.amount > limit) return "Можно вернуть не больше ${fmtRub(limit)} ₽"
            if (op.date < buy.date) return "Возврат не может быть раньше покупки"
        } else if (op.amount < 0L) {
            val back = p.ops.filter { it.refundOf == op.id }
            if (-op.amount < back.sumOf { it.amount }) return "Уже возвращено ${fmtRub(back.sumOf { it.amount })} ₽, покупка не может быть меньше"
            if (back.any { it.date < op.date }) return "Покупка не может быть позже возврата"
        }
        return null
    }

    /** Правка записи: у траты «уже в остатке» забранная недостача пересчитывается. null, если правка не проходит ([editError]). */
    fun replace(e: Engine, op: Op): Profile? {
        val p = e.profile
        if (editError(p, op) != null) return null
        val had = p.ops.any { it.id == op.id + TAKEOVER }
        val clean = p.copy(ops = p.ops.filterNot { it.id == op.id + TAKEOVER }.map { if (it.id == op.id) op else it })
        if (!had || op.amount >= 0L) return clean
        val (day, free) = shortfall(clean, op.account, op.date, op.id) ?: return clean
        return clean.copy(ops = clean.ops + takeover(op, day, minOf(-op.amount, free)))
    }

    /** Удаление записи: вместе с её недостачей «уже в остатке» и возвратами по ней. */
    fun delete(p: Profile, id: String): Profile = p.copy(ops = p.ops.filterNot { it.id == id || it.id == id + TAKEOVER || it.refundOf == id })
}
