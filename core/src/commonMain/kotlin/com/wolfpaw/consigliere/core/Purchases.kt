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
     * Возврат по разбитому чеку вычитается из строки своей категории (не больше, чем в ней осталось), остаток — из остальных
     * строк чека пропорционально их остаткам: ни одна категория не уходит в минус из-за возврата.
     */
    fun byCategory(ops: List<Op>): Map<String, Kop> {
        val out = LinkedHashMap<String, Kop>()
        fun add(cat: String, x: Kop) { out[cat] = (out[cat] ?: 0L) + x }
        val byId = ops.associateBy { it.id }
        val left = HashMap<String, LongArray>()
        for (o in ops) {
            if (o.category == OpCat.TRANSFER || o.category == OpCat.RECON) continue
            if (o.amount < 0) o.lines().forEach { add(it.category, it.amount) }
            else if (o.refundOf.isNotEmpty()) {
                val buy = byId[o.refundOf]?.takeIf { it.amount < 0 && it.split.isNotEmpty() }
                if (buy == null) add(o.category, -o.amount)
                else refundSplit(o, buy, left.getOrPut(buy.id) { LongArray(buy.split.size) { i -> buy.split[i].amount } }, ::add)
            } else if (o.id.endsWith(TAKEOVER)) add(o.category, -o.amount)
        }
        return out
    }

    /** Возврат [r] по разбитому чеку [buy]: [left] — сколько ещё не возвращено по строкам чека (меняется). */
    private fun refundSplit(r: Op, buy: Op, left: LongArray, add: (String, Kop) -> Unit) {
        var rest = r.amount
        val own = buy.split.indexOfFirst { it.category == r.category }
        if (own >= 0) {
            val t = minOf(rest, left[own])
            left[own] -= t; rest -= t
            add(buy.split[own].category, -t)
        }
        val total = left.sum()
        if (rest > 0L && total > 0L) {
            val part = minOf(rest, total)
            val share = LongArray(left.size) { part * left[it] / total }
            // Копейки от деления — строкам с наибольшим остатком деления; в строке остаётся не меньше нуля.
            val order = left.indices.sortedByDescending { (part * left[it]) % total }
            var extra = part - share.sum()
            for (i in order) { if (extra == 0L) break; if (share[i] < left[i]) { share[i]++; extra-- } }
            for (i in left.indices) { if (share[i] > 0L) { left[i] -= share[i]; add(buy.split[i].category, -share[i]) } }
            rest -= part
        }
        if (rest > 0L) add(r.category, -rest)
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

    /** Запись «уже в остатке» трата [id] или её продолжение: первая имеет номер `id~nc`, следующие `id~2~nc`, `id~3~nc`. */
    private fun isTakeoverOf(o: Op, id: String) =
        o.id == id + TAKEOVER || (o.id.startsWith("$id~") && o.id.endsWith(TAKEOVER) && o.id.substring(id.length + 1, o.id.length - TAKEOVER.length).let { m -> m.isNotEmpty() && m.all { c -> c.isDigit() } })

    /** Номер k-й записи «уже в остатке» траты [id]. */
    private fun takeoverId(id: String, k: Int) = if (k == 0) id + TAKEOVER else "$id~${k + 1}$TAKEOVER"

    /**
     * Куски недостачи первой сверки счёта [account] с днём не раньше [from] (FIN-SPEND-NEAR-RECONCILE): день части и сколько в
     * куске ещё не забрано другими тратами «уже в остатке» (кроме траты [skip]). Сверка — недостачи с одним `reconOn ?: date`.
     * Порядок: сначала кусок в части траты (первый с днём не раньше [from]), затем остальные по порядку. Пусто, если такой
     * сверки нет. К следующей сверке не переходим, даже если куски первой исчерпаны.
     */
    private fun shortfalls(p: Profile, account: String, from: Date, skip: String): List<Pair<Date, Kop>> {
        val all = p.ops.filter { isShortfall(it, account) }
        val day = all.map { it.reconOn ?: it.date }.filter { it >= from }.minByOrNull { it.epochDay } ?: return emptyList()
        val taken = p.ops.filter { it.id.endsWith(TAKEOVER) && !isTakeoverOf(it, skip) && it.account == account }.groupBy { it.date }
        val pieces = all.filter { (it.reconOn ?: it.date) == day }.groupBy { it.date }.entries.sortedBy { it.key.epochDay }.map { (date, l) ->
            // Кусков на день части может быть несколько в разных сверках: свободно не больше, чем осталось после всех трат.
            val whole = all.filter { it.date == date }.sumOf { -it.amount }
            date to minOf(l.sumOf { -it.amount }, maxOf(0L, whole - (taken[date]?.sumOf { it.amount } ?: 0L)))
        }
        val first = pieces.firstOrNull { it.first >= from }
        return (listOfNotNull(first) + pieces.filter { it != first }).filter { it.second > 0L }
    }

    /** Записи, которые возвращают в «Без категории» до [need] из кусков [free]: по записи на кусок, общая трата части не удваивается. */
    private fun takeovers(op: Op, free: List<Pair<Date, Kop>>): List<Op> {
        var need = -op.amount
        val out = ArrayList<Op>()
        for ((day, f) in free) {
            val t = minOf(need, f)
            if (t <= 0L) continue
            out += Op(takeoverId(op.id, out.size), day, t, op.account, OpCat.NONE, TAKEOVER_NOTE, inBalance = true)
            need -= t
        }
        return out
    }

    /**
     * Записать трату [op] рядом со сверкой. [inBalance] = true («да, уже в остатке»): остаток не меняется, а запись забирает
     * на себя недостачу первой сверки этого счёта с днём не раньше даты траты: все её куски (в их частях, начиная с части
     * траты) и не больше их суммы: плюс «Без категории» с тем же признаком, так что общая трата не удваивается.
     * Остальное — обычная трата. false («ещё не списалась»): остаток уменьшается один раз.
     */
    fun addAtRecon(e: Engine, op: Op, inBalance: Boolean): Profile {
        val p = e.profile
        if (!inBalance) return p.copy(ops = p.ops + op.copy(inBalance = false))
        val back = if (op.amount < 0L) takeovers(op, shortfalls(p, op.account, op.date, op.id)) else emptyList()
        return p.copy(ops = p.ops + op.copy(inBalance = true) + back)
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

    /**
     * Правка записи: у траты «уже в остатке» забранная недостача пересчитывается, у связанных записей перевода ([Op.pair]) правятся
     * все (списание, зачисление, комиссия; [CardCash.replace]). null, если правка не проходит ([editError]).
     */
    fun replace(e: Engine, op: Op): Profile? {
        val p = e.profile
        if (editError(p, op) != null) return null
        if (p.ops.firstOrNull { it.id == op.id }?.pair?.isNotEmpty() == true) return CardCash.replace(p, op)
        val had = p.ops.any { isTakeoverOf(it, op.id) }
        val clean = p.copy(ops = p.ops.filterNot { isTakeoverOf(it, op.id) }.map { if (it.id == op.id) op else it })
        if (!had || op.amount >= 0L) return clean
        return clean.copy(ops = clean.ops + takeovers(op, shortfalls(clean, op.account, op.date, op.id)))
    }

    /** Удаление записи: вместе с её недостачей «уже в остатке», возвратами по ней и остальными записями перевода ([Op.pair]). */
    fun delete(p: Profile, id: String): Profile {
        val pair = p.ops.firstOrNull { it.id == id }?.pair.orEmpty()
        return p.copy(ops = p.ops.filterNot { it.id == id || isTakeoverOf(it, id) || it.refundOf == id || (pair.isNotEmpty() && it.pair == pair) })
    }
}
