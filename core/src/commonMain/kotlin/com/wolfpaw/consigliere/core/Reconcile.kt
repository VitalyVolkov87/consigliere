package com.wolfpaw.consigliere.core

import kotlin.math.abs

/** Названия категорий, на которые опирается сверка. */
object OpCat {
    const val NONE = "Без категории"
    const val RECON = "Сверка"
    const val TRANSFER = "Перевод"
    /** Лишние деньги при сверке сверх «Без категории»: идут в деньги на жизнь до узкого месяца (FIN-RECONCILE). */
    const val RECON_INCOME = "Доход при сверке"
    /** Записанный доход: на счёт для жизни разносится как лишние деньги при сверке (задача №26), на накопления — рост капитала. */
    const val INCOME = "Доход"
    /** Комиссия банка (категория библиотеки «Комиссии банков»): за снятие и переводы с кредитки это расход на жизнь (задача №14). */
    const val FEE = "Комиссии банков"
}

/** Лишние деньги разнесены: [back] вернулось в «Без категории», [income] — доход; [ops] — записи. */
data class Surplus(val back: Kop, val income: Kop, val ops: List<Op>)

/**
 * Часть плана (часть месяца между выплатами), которую пересекает промежуток «с прошлой сверки по сегодня».
 * [start]–[end] — часть целиком, [from]–[to] — её дни внутри промежутка. Дни до начала плана относятся к первой части
 * плана: для неё [from] — день прошлой сверки, он может быть раньше [start]. Отдельной части «до плана» нет.
 */
data class ReconSpan(val start: Date, val end: Date, val from: Date, val to: Date) {
    val days: Int get() = (to.epochDay - from.epochDay + 1).toInt()
}

/** Счёт, по которому введён остаток: [calc] — по расчёту, [actual] — введено, [since] — когда сверяли в прошлый раз. */
data class ReconEntry(val name: String, val kind: Account.Kind, val calc: Kop, val actual: Kop, val since: Date, val grace: Boolean = false) {
    val diff: Kop get() = actual - calc
    /** Рост долга кредитки с льготой: записывается как трата «Без категории» в части, а не как «Сверка» (задача №1). */
    val cardGrowth: Boolean get() = grace && diff < 0L
}

/** Похоже на перевод между своими счетами: с [from] ушло, на [to] пришло [amount]. */
data class ReconTransfer(val from: String, val to: String, val amount: Kop)

/** Ответ на вопрос о плановой строке, которая могла ещё не пройти. */
enum class PendingAnswer {
    /** «Ещё нет» / «Возможно, ещё не прошла»: ничего не записывать, строка остаётся с отметкой «ожидается». */
    WAIT,
    /** «Да, прошла»: отметка снимается, разница (если есть) — по обычным правилам. */
    DONE,
    /** «Не будет»: отменить одно повторение (правка суммы на 0), отметку снять; всё пересчитывается. */
    WONT,
    /** «Нет, это другая разница»: строка тут ни при чём, отметки нет. */
    OTHER,
}

/**
 * Плановая строка, которая, похоже, ещё не прошла. [amount] — часть разницы на счёте [account], которую она объясняет:
 * минус — доход не пришёл, плюс — платёж не списан. [marked] — отметка «ожидается» с прошлой сверки (спрашиваем первой,
 * без окна в 3 дня); иначе строка найдена в последних 3 днях. [default] — ответ по умолчанию.
 */
data class ReconPending(val flow: Flow, val account: String, val amount: Kop, val marked: Boolean, val default: PendingAnswer) {
    val key: String get() = Reconcile.markKey(flow)
    /** Одно повторение можно отменить только у платежа и дохода, у которых есть правка «в этом месяце». */
    val canCancel: Boolean get() = marked && Reconcile.cancelKey(flow) != null
    /** Какие ответы предлагаются, в порядке показа. */
    val answers: List<PendingAnswer> get() = when {
        !marked -> listOf(PendingAnswer.WAIT, PendingAnswer.OTHER)
        canCancel -> listOf(PendingAnswer.DONE, PendingAnswer.WAIT, PendingAnswer.WONT)
        else -> listOf(PendingAnswer.DONE, PendingAnswer.WAIT)
    }
}

/**
 * Разбор сверки до ответов человека: что введено, что похоже на перевод, какие плановые строки могли не пройти,
 * между какими частями плана можно поделить не объяснённую разницу. [days] — для каждого своего счёта дни каждой
 * части с его прошлой сверки (отдельно по счетам: у каждого своя прошлая сверка). [open] — счета, у которых при ответах
 * по умолчанию остаётся не объяснённая разница.
 */
data class ReconDraft(
    val today: Date,
    val entries: List<ReconEntry>,
    val transfer: ReconTransfer?,
    val pending: List<ReconPending>,
    val spans: List<ReconSpan>,
    val days: Map<String, List<Long>>,
    /** «Без категории» по частям: сколько уже потрачено (не меньше нуля). */
    val noCat: List<Kop>,
    /** Не объяснённая разница по своим счетам при ответах по умолчанию. */
    val unexplained: Kop,
    val open: List<String>,
    /** Отметки «ожидается», строк которых больше нет в плане: снимаются. */
    val stale: Set<String> = emptySet(),
    /** Учёт ещё не прошёл ни одной части ([StartPoint.initial]): разница правит начальные остатки и резерв, а не пишется тратой или доходом. */
    val initial: Boolean = false,
) {
    val ownDiff: Kop get() = entries.filter { it.kind == Account.Kind.OWN }.sumOf { it.diff }
    /** Часть по умолчанию для счёта: где с его прошлой сверки прошло больше дней. */
    fun defaultOf(account: String): Int = days[account]?.let { Reconcile.defaultSpan(it) } ?: spans.lastIndex.coerceAtLeast(0)
    /** Есть ли у счёта выбор: его промежуток захватывает больше одной части. */
    fun multi(account: String): Boolean = (days[account]?.count { it > 0 } ?: 0) > 1
    /** Нужно ли задавать вопросы: перевод, плановая строка или выбор части. */
    val ask: Boolean get() = if (initial) pending.isNotEmpty() else transfer != null || pending.isNotEmpty() || open.any { multi(it) }
}

/**
 * Ответы человека. [transfer] — записать перевод; [pending] — ответы на вопросы о плановых строках по номерам (нет —
 * по умолчанию); [span] — выбранная часть (null — у каждого счёта своя по умолчанию); [split] — суммы по частям, если
 * разница делится (у счёта части, где его промежуток не проходил, пропускаются).
 */
data class ReconAnswers(val transfer: Boolean = true, val pending: Map<Int, PendingAnswer> = emptyMap(), val span: Int? = null, val split: List<Long>? = null)

/** Строка итога сверки. [title] — счёт или название плановой строки; [span] — часть для трат и дохода. */
data class ReconLine(val kind: Kind, val amount: Kop, val title: String = "", val span: ReconSpan? = null) {
    enum class Kind { TRANSFER, PENDING, CANCEL, SPEND, REFUND, INCOME, CAPITAL, INITIAL }
}

/**
 * Итог по ответам: [ops] — записи; [rest] — не объяснённая разница по счетам; [addMarks]/[dropMarks] — отметки
 * «ожидается», которые ставятся и снимаются; [cancel] — плановые строки, у которых отменяется одно повторение.
 */
data class ReconResult(
    val ops: List<Op>,
    val lines: List<ReconLine>,
    val unexplained: Kop,
    val rest: Map<String, Kop> = emptyMap(),
    val addMarks: Set<String> = emptySet(),
    val dropMarks: Set<String> = emptySet(),
    val cancel: List<Flow> = emptyList(),
    /** Первая сверка до конца первой части (задача №31): на сколько поправить начальные остатки счетов (имя → разница). Записей и дохода нет. */
    val initial: Map<String, Kop> = emptyMap(),
)

/**
 * Сверка остатков (FIN-RECONCILE, решения 9В и 10). Всё считается здесь чистыми функциями; интерфейс только
 * задаёт вопросы и применяет результат. Деньги — в копейках, остаток счёта — со знаком (долг кредитки — минус).
 */
object Reconcile {
    /** Пометка записей сверки; у «Дохода» с ней (старая сверка) деньги на жизнь не меняются. */
    const val NOTE = "Разница при сверке"

    /** Когда сверяли счёт в последний раз; null — ещё ни разу. Старый файл при чтении получает дату на все счета. */
    fun lastDate(p: Profile, name: String): Date? = p.reconciledOn[name]

    /** С какого дня считать разницу по счёту: прошлая сверка, а если её не было — дата введённых остатков. */
    fun since(p: Profile, name: String): Date = lastDate(p, name) ?: p.balancesAt

    /** Ключ отметки «ожидается»: строка плана и её дата. */
    fun markKey(f: Flow): String = "${f.ref.takeIf { !it.startsWith("vacation:") } ?: f.ref.split(':').take(2).joinToString(":")}@${f.date}"

    /** Ключ правки «в этом месяце» (сумма 0 — пропустить); null, если у такой строки одного повторения не отменить. */
    fun cancelKey(f: Flow): String? =
        if (f.ref.startsWith("bill:") || f.ref.startsWith("side:")) "${f.ref}@${f.date.ym}"
        else if (f.ref.startsWith(Recurring.REF)) "${f.ref}@${f.planDate.ym}" else null

    private fun parts(e: Engine, ym: YearMonth): List<Part> {
        val from = e.profile.planFrom?.takeIf { it.ym == ym } ?: ym.first
        return splitMonth(ym, e.paydays(ym), 0L, from)
    }

    /**
     * Части плана, которые пересекает промежуток от дня [since] до [today] включительно. Дни до начала плана
     * входят в первую часть плана; отдельной части для них нет.
     */
    fun spans(e: Engine, since: Date, today: Date): List<ReconSpan> {
        val s0 = if (since > today) today else since
        val out = ArrayList<ReconSpan>()
        var ym = maxOf(s0.ym, e.plan.first().ym)
        while (ym <= today.ym && e.plan.any { it.ym == ym }) {
            for (b in parts(e, ym)) {
                if (b.end < s0 || b.start > today) continue
                out += ReconSpan(b.start, b.end, if (out.isEmpty() && s0 < b.start) s0 else maxOf(b.start, s0), minOf(b.end, today))
            }
            ym = ym.next()
        }
        // Сегодня раньше плана: некуда делить, одна часть на сегодня.
        if (out.isEmpty()) out += ReconSpan(today, today, today, today)
        return out
    }

    /** Дни каждой части [spans] с дня [since] до сегодня; дни до начала плана — в первой части. */
    fun daysIn(spans: List<ReconSpan>, since: Date): List<Long> = spans.mapIndexed { i, s ->
        val lo = if (i == 0) since else maxOf(since, s.start)
        maxOf(0L, s.to.epochDay - lo.epochDay + 1)
    }

    /** Часть по умолчанию: где дней больше всего; при равенстве — более поздняя. */
    fun defaultSpan(days: List<Long>): Int = days.indices.maxWithOrNull(compareBy<Int>({ days[it] }, { it })) ?: 0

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

    /** Подходит ли [amount] (часть разницы) к остатку разницы [r] на счёте: тот же знак и не больше. */
    private fun fits(r: Kop, amount: Kop): Boolean = r != 0L && amount != 0L && (r < 0) == (amount < 0) && abs(amount) <= abs(r)

    /** Плановая строка по ключу отметки; null, если такой строки в плане больше нет. */
    private fun markedFlow(e: Engine, key: String): Flow? {
        val at = key.lastIndexOf('@')
        if (at < 0) return null
        val date = runCatching { Date.parse(key.substring(at + 1)) }.getOrNull() ?: return null
        if (date.ym < e.profile.startMonth || date.ym > e.months.last()) return null
        return (e.incomes(date.ym) + e.fixed(date.ym) + e.savingsOps(date.ym)).firstOrNull { markKey(it) == key }
    }

    /**
     * Плановые доходы и платежи последних 3 дней, которые могли ещё не пройти: по расчёту они уже учтены на своём счёте,
     * а разница ([resid]) того же знака и не меньше. Берутся только строки после последней сверки счёта и не отмеченные
     * «ожидается» ([skip]): те спрашиваются отдельно.
     */
    private fun expected(e: Engine, today: Date, resid: Map<String, Kop>, since: Map<String, Date>, skip: Set<String>): List<ReconPending> {
        val p = e.profile
        val lo = today.plusDays(-3)
        val flows = listOf(today.ym.prev(), today.ym).filter { it >= p.startMonth }
            .flatMap { e.incomes(it) + e.fixed(it) + e.savingsOps(it) }
            .filter { it.date >= lo && it.date <= today && it.date > p.balancesAt && !e.done(it) && !e.executed(it) && markKey(it) !in skip }
            .sortedByDescending { it.date }
        val left = resid.toMutableMap()
        val out = ArrayList<ReconPending>()
        for (f in flows) {
            for ((acc, delta) in e.moves(f)) {
                val r = left[acc] ?: continue
                val s = since[acc] ?: continue
                val c = -delta
                if (f.date <= s || !fits(r, c)) continue
                out += ReconPending(f, acc, c, false, PendingAnswer.WAIT)
                left[acc] = r - c
            }
        }
        return out
    }

    /** Сколько «Без категории» уже потрачено в части (не меньше нуля): столько можно вернуть лишними деньгами. */
    private fun noCategory(p: Profile, s: ReconSpan): Kop = noCategory(p, s.start, s.end)

    fun noCategory(p: Profile, start: Date, end: Date): Kop {
        val savings = p.accounts.filter { it.kind == Account.Kind.SAVINGS }.map { it.name }.toSet()
        val sum = p.ops.filter { it.category == OpCat.NONE && it.account !in savings && it.date >= start && it.date <= end }.sumOf { it.amount }
        return maxOf(0L, -sum)
    }

    /** Как делятся лишние деньги [x] при [noCat] потраченного «Без категории» в части: (возврат, доход). Одна функция для сверки и записанного дохода. */
    fun split(x: Kop, noCat: Kop): Pair<Kop, Kop> {
        val back = if (x <= 0L) 0L else minOf(x, maxOf(0L, noCat))
        return back to maxOf(0L, x) - back
    }

    /**
     * Лишние деньги [x] на своём счёте [account] в день [date] (одна функция для сверки и записанного дохода): сначала
     * уменьшают «Без категории» части ([noCat] — сколько там потрачено), остаток — доход категории [incomeCat],
     * который идёт по дням до узкого месяца. Сумма записей равна [x].
     */
    fun surplus(account: String, date: Date, x: Kop, noCat: Kop, note: String, incomeCat: String, newId: () -> String, reconOn: Date? = null): Surplus {
        if (x <= 0L) return Surplus(0L, 0L, emptyList())
        val back = split(x, noCat).first
        val ops = ArrayList<Op>()
        if (back > 0L) ops += Op(newId(), date, back, account, OpCat.NONE, "$note: вернули в «Без категории»", reconOn = reconOn)
        if (x - back > 0L) ops += Op(newId(), date, x - back, account, incomeCat, note, reconOn = reconOn)
        return Surplus(back, x - back, ops)
    }

    /**
     * Плановый доход, на который похож записанный: в пределах 3 дней от [date] (макет AddIncomeMatch) и сумма в пределах
     * 30% от плановой (решение тим-лида; подарок 500 ₽ не заменяет аванс), ещё не исполненный фактом. Только доход на свой
     * счёт. Из нескольких — ближайший по дате, затем по сумме. null — похожего нет.
     */
    fun matchPlan(e: Engine, account: String, date: Date, amount: Kop): Flow? {
        if (amount <= 0L || e.profile.accounts.firstOrNull { it.name == account }?.kind != Account.Kind.OWN) return null
        return listOf(date.ym.prev(), date.ym, date.ym.next()).filter { it >= e.profile.startMonth && it <= e.months.last() }
            .flatMap { e.incomes(it) }
            .filter { it.kind == Flow.Kind.INCOME && !e.isTransfer(it) && abs(it.date.epochDay - date.epochDay) <= 3 && !e.executed(it) && abs(it.amount - amount) * 100 <= it.amount * 30 }
            .minWithOrNull(compareBy<Flow>({ abs(it.date.epochDay - date.epochDay) }, { abs(it.amount - amount) }, { it.date }))
    }

    /**
     * «Да, это он»: плановый доход [f] исполнен фактом: правится его сумма и дата только в этом повторении, второй доход
     * не добавляется. Деньги идут на выбранный счёт. Части месяца остаются по плановой дате. Отметка «ожидается» с этой строки снимается.
     */
    fun executePlanned(p: Profile, f: Flow, date: Date, amount: Kop, account: String): Profile {
        val ym = f.planDate.ym
        return p.copy(overrides = p.overrides + ("${f.ref}@$ym" to amount) + ("${Engine.DATE_KEY}${f.ref}@$ym" to date.epochDay),
            incomeAccount = p.incomeAccount + ("${f.ref}@$ym" to account), awaiting = p.awaiting - markKey(f))
    }

    /** Вернуть плановую строку как по плану: правки суммы и даты снимаются. */
    fun revertPlanned(p: Profile, f: Flow): Profile {
        val ym = f.planDate.ym
        return p.copy(overrides = p.overrides - "${f.ref}@$ym" - "${Engine.DATE_KEY}${f.ref}@$ym", incomeAccount = p.incomeAccount - "${f.ref}@$ym")
    }

    /** Разбор сверки: [entered] — введённые остатки (имя счёта → остаток со знаком) на день [today]. */
    fun draft(e: Engine, today: Date, entered: Map<String, Kop>): ReconDraft {
        val p = e.profile
        val entries = e.balances(today).filter { it.name in entered }.map { a ->
            ReconEntry(a.name, a.kind, a.balance, entered.getValue(a.name), since(p, a.name), a.card != null)
        }
        val ownAll = entries.filter { it.kind == Account.Kind.OWN }
        val own = ownAll.filter { it.diff != 0L }
        val initial = StartPoint.initial(e, today)
        val tr = if (initial) null else transfer(own)
        val resid = own.associate { it.name to it.diff }.toMutableMap()
        if (tr != null) {
            resid[tr.from] = resid.getValue(tr.from) + tr.amount
            resid[tr.to] = resid.getValue(tr.to) - tr.amount
        }
        // Строки с отметкой «ожидается» спрашиваются первыми, без окна в 3 дня.
        val ownNames = ownAll.map { it.name }.toSet()
        val pending = ArrayList<ReconPending>()
        val stale = LinkedHashSet<String>()
        val marked = ArrayList<Pair<Flow, Pair<String, Kop>>>()
        for (key in p.awaiting.sorted()) {
            val f = markedFlow(e, key)
            if (f == null) { stale += key; continue }
            val m = e.moves(f).firstOrNull { it.first in ownNames } ?: continue
            marked += f to m
        }
        for ((f, m) in marked.sortedBy { it.first.date }) {
            val c = -m.second
            val r = resid[m.first] ?: 0L
            val ok = fits(r, c)
            if (ok) resid[m.first] = r - c
            pending += ReconPending(f, m.first, c, true, if (ok) PendingAnswer.WAIT else PendingAnswer.DONE)
        }
        pending += expected(e, today, resid.filterValues { it != 0L }, own.associate { it.name to it.since }, p.awaiting)
        for (x in pending.filter { !it.marked }) resid[x.account] = (resid[x.account] ?: 0L) - x.amount
        // Рост долга кредитки с льготой без записей: трата «Без категории» в частях, как недостача на своём счёте (задача №1).
        val growth = entries.filter { it.cardGrowth }
        growth.forEach { resid[it.name] = it.diff }
        val open = resid.filterValues { it != 0L }.keys.toList()
        // Части — от самой давней прошлой сверки среди счетов с разницей; у каждого счёта свои дни в них.
        val gap = (own + growth).ifEmpty { ownAll }.minByOrNull { it.since }
        val parts = gap?.let { spans(e, it.since, today) } ?: emptyList()
        val days = (ownAll + growth).associate { it.name to daysIn(parts, minOf(it.since, today)) }
        return ReconDraft(today, entries, tr, pending, parts, days, parts.map { noCategory(p, it) }, resid.values.sum(), open, stale, initial)
    }

    /** С какими весами делить разницу счёта [name]: по ответам; части, где его промежуток не проходил, не берутся. */
    private fun weights(d: ReconDraft, name: String, a: ReconAnswers): List<Long> {
        val n = d.spans.size
        val own = d.days[name] ?: List(n) { if (it == n - 1) 1L else 0L }
        val sp = a.split
        if (sp != null && sp.size == n) {
            val w = sp.mapIndexed { i, x -> if (own[i] > 0L) x else 0L }
            if (w.sum() > 0L) return w
        }
        val first = own.indexOfFirst { it > 0L }.coerceAtLeast(0)
        val k = a.span?.coerceIn(first, n - 1) ?: defaultSpan(own)
        return List(n) { if (it == k) 1L else 0L }
    }

    private fun pieces(d: ReconDraft, rest: Map<String, Kop>, a: ReconAnswers): Map<String, List<Kop>> =
        rest.mapValues { (name, r) -> splitWeighted(r, weights(d, name, a)) }

    /** Сколько попадёт в каждую часть при ответах [a] (с учётом знака, по всем счетам вместе). */
    fun placed(d: ReconDraft, rest: Map<String, Kop>, a: ReconAnswers): List<Kop> {
        val pc = pieces(d, rest, a)
        return d.spans.indices.map { s -> pc.values.sumOf { it[s] } }
    }

    /** Сколько попадёт в каждую часть, если каждый счёт делится по своим дням. */
    fun byDays(d: ReconDraft, rest: Map<String, Kop>): List<Kop> {
        val n = d.spans.size
        val pc = rest.mapValues { (name, r) -> splitWeighted(r, d.days[name]?.takeIf { it.sum() > 0L } ?: List(n) { if (it == n - 1) 1L else 0L }) }
        return d.spans.indices.map { s -> pc.values.sumOf { it[s] } }
    }

    /**
     * Записи по ответам. Недостача на своём счёте — трата «Без категории» в выбранной части; лишнее сначала возвращается
     * в «Без категории» этой части (не больше потраченного), остаток — «Доход при сверке». Накопления и кредитки —
     * «Сверка» без влияния на жизнь. «Ещё не прошла» ничего не записывает: строка плана остаётся исполненной, ей ставится
     * отметка «ожидается». У каждого счёта сумма записей плюс объяснённое строками плана равна разнице.
     */
    fun resolve(d: ReconDraft, a: ReconAnswers, newId: () -> String): ReconResult {
        val ops = ArrayList<Op>()
        val lines = ArrayList<ReconLine>()
        val resid = LinkedHashMap<String, Kop>()
        val fix = LinkedHashMap<String, Kop>()
        for (en in d.entries) {
            if (en.diff == 0L) continue
            if (en.kind == Account.Kind.OWN || en.cardGrowth) resid[en.name] = en.diff
            else if (d.initial) fix[en.name] = en.diff
            else {
                ops += Op(newId(), d.today, en.diff, en.name, OpCat.RECON, NOTE)
                lines += ReconLine(ReconLine.Kind.CAPITAL, en.diff, en.name)
            }
        }
        val t = d.transfer
        if (t != null && a.transfer && !d.initial) {
            val note = "Сверка: ${t.from} → ${t.to}"
            ops += Op(newId(), d.today, -t.amount, t.from, OpCat.TRANSFER, note)
            ops += Op(newId(), d.today, t.amount, t.to, OpCat.TRANSFER, note)
            resid[t.from] = resid.getValue(t.from) + t.amount
            resid[t.to] = resid.getValue(t.to) - t.amount
            lines += ReconLine(ReconLine.Kind.TRANSFER, 0L, "${t.from} → ${t.to}")
        }
        val add = LinkedHashSet<String>()
        val drop = LinkedHashSet<String>(d.stale)
        val cancel = ArrayList<Flow>()
        d.pending.forEachIndexed { i, x ->
            val ans = a.pending[i]?.takeIf { it in x.answers } ?: x.default
            val r = resid[x.account] ?: 0L
            when (ans) {
                PendingAnswer.WAIT -> if (fits(r, x.amount)) {
                    // Ничего не записываем: плановая строка остаётся исполненной в свою дату.
                    resid[x.account] = r - x.amount
                    if (!x.marked) add += x.key
                    lines += ReconLine(ReconLine.Kind.PENDING, x.amount, x.flow.title)
                }
                PendingAnswer.DONE -> drop += x.key
                PendingAnswer.WONT -> {
                    // Одно повторение отменено: расчёт уменьшится на эту строку, разница пересчитается.
                    cancel += x.flow
                    drop += x.key
                    resid[x.account] = r - x.amount
                    lines += ReconLine(ReconLine.Kind.CANCEL, x.amount, x.flow.title)
                }
                PendingAnswer.OTHER -> {}
            }
        }
        val rest = resid.filterValues { it != 0L }
        if (d.initial) {
            // Первая часть ещё не прошла: разница — поправка введённых остатков, как если бы их ввели верно с самого начала (задача №31).
            rest.forEach { (name, x) -> fix[name] = (fix[name] ?: 0L) + x }
            val own = d.entries.filter { it.kind == Account.Kind.OWN }.sumOf { fix[it.name] ?: 0L }
            if (fix.values.any { it != 0L }) lines += ReconLine(ReconLine.Kind.INITIAL, own)
            return ReconResult(emptyList(), lines, 0L, emptyMap(), add, drop, cancel, fix.filterValues { it != 0L })
        }
        if (rest.isNotEmpty() && d.spans.isNotEmpty()) {
            val n = d.spans.size
            val pieces = pieces(d, rest, a)
            val noCat = d.noCat.toMutableList()
            val spent = LongArray(n)
            val refund = LongArray(n)
            val income = LongArray(n)
            // Недостача первой: так лишнее на другом счёте в той же части сначала уменьшает эти траты.
            for ((name, r) in rest) {
                if (r >= 0L) continue
                for (s in 0 until n) {
                    val x = pieces.getValue(name)[s]
                    if (x == 0L) continue
                    ops += Op(newId(), d.spans[s].to, x, name, OpCat.NONE, NOTE, reconOn = d.today)
                    noCat[s] = noCat[s] - x
                    spent[s] += -x
                }
            }
            for ((name, r) in rest) {
                if (r <= 0L) continue
                for (s in 0 until n) {
                    val x = pieces.getValue(name)[s]
                    if (x <= 0L) continue
                    val sp = surplus(name, d.spans[s].to, x, noCat[s], NOTE, OpCat.RECON_INCOME, newId, d.today)
                    ops += sp.ops
                    noCat[s] = noCat[s] - sp.back
                    refund[s] += sp.back
                    income[s] += sp.income
                }
            }
            for (s in 0 until n) {
                if (spent[s] != 0L) lines += ReconLine(ReconLine.Kind.SPEND, -spent[s], "", d.spans[s])
                if (refund[s] != 0L) lines += ReconLine(ReconLine.Kind.REFUND, refund[s], "", d.spans[s])
                if (income[s] != 0L) lines += ReconLine(ReconLine.Kind.INCOME, income[s], "", d.spans[s])
            }
        }
        return ReconResult(ops, lines, rest.values.sum(), rest, add, drop, cancel)
    }

    /**
     * Данные после сверки: записи и отметки из [r] применены, дата сверки ставится только счетам из [entered], то есть
     * тем, по которым введено число. Если ничего не введено, данные не меняются. Две сверки за день — отдельные записи.
     * Общая дата [Profile.reconciledAt] нужна только напоминаниям и «Радару».
     */
    fun apply(p: Profile, today: Date, entered: Set<String>, r: ReconResult): Profile {
        if (entered.isEmpty()) return p
        val overrides = r.cancel.fold(p.overrides) { m, f -> cancelKey(f)?.let { k -> m + (k to 0L) } ?: m }
        // Начальные остатки поправлены: резерв на начало растёт на разницу своих денег (задача №31).
        val own = p.accounts.filter { it.kind == Account.Kind.OWN }.sumOf { r.initial[it.name] ?: 0L }
        return p.copy(
            accounts = if (r.initial.isEmpty()) p.accounts else p.accounts.map { a -> a.copy(balance = a.balance + (r.initial[a.name] ?: 0L)) },
            reserveStart = p.reserveStart + own,
            ops = p.ops + r.ops,
            overrides = overrides,
            awaiting = p.awaiting + r.addMarks - r.dropMarks,
            reconciledAt = today,
            reconciledOn = p.reconciledOn + entered.associateWith { today },
        )
    }
}
