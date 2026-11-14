package com.wolfpaw.consigliere.core

/** Остатки своих счетов на конец дня по прогнозу. */
/**
 * [byAccount] — счета только по датированным доходам и платежам; деньги на жизнь ни к какому счёту не привязаны
 * (замечание Виталия, 14.11.2026), поэтому они в [life] — сколько потрачено на жизнь с завтрашнего дня по этот день.
 */
data class DayCash(val date: Date, val byAccount: Map<String, Kop>, val life: Kop = 0) {
    /**
     * Свои деньги по датированным доходам и платежам. Деньги на жизнь сюда не входят: когда их тратить — решает человек
     * (может закупиться в начале месяца), поэтому радар не предполагает равных трат по дням (решение Виталия, 14.11.2026).
     */
    val own: Kop get() = byAccount.values.sum()
}

/**
 * Предупреждение радара: только из правил, у каждого — дата, сумма, причина и что можно сделать.
 * [kind]: short — своих денег не хватит; move — на одном счёте не хватит, но на другом своём есть; minus — резерв месяца
 * уходит в минус; stale — давно не было сверки; backup — давно не было копии.
 */
data class Risk(val kind: String, val date: Date?, val amount: Kop, val title: String, val reason: String, val action: String)

/**
 * Деньги по дням и радар (пункты 4 и 6 из docs/roadmap.md).
 * Прогноз: остатки на сегодня + плановые доходы и платежи в свои даты + деньги на жизнь, которые тратятся
 * равномерно по дням своей части с основного счёта; записи с будущей датой (покупки заранее, возвраты) — в свой день. Это осторожная оценка: тратить можно и иначе,
 * радар лишь показывает дни, где денег на счетах может не хватить.
 */
object Radar {

    fun cash(e: Engine, today: Date, days: Int = 62): List<DayCash> {
        val p = e.profile
        val own = p.accounts.filter { it.kind == Account.Kind.OWN }.map { it.name }
        val main = own.firstOrNull() ?: return emptyList()
        val bal = HashMap<String, Kop>().apply { e.balances(today).filter { it.name in own }.forEach { put(it.name, it.balance) } }
        // Деньги на жизнь по дням: остаток текущей части — на её оставшиеся дни, дальше — выделенное части на её дни.
        val life = HashMap<Date, Kop>()
        val last = today.plusDays(days.toLong())
        var ym = today.ym
        while (ym <= last.ym && e.plan.any { it.ym == ym }) {
            val now = e.now(today, ym)
            now.parts.forEachIndexed { i, part ->
                val from = maxOf(part.start, today.plusDays(1))
                if (from > part.end) return@forEachIndexed
                val left = if (part.contains(today) || part.start > today) maxOf(0L, now.partLeft(i)) else 0L
                val n = (part.end.epochDay - from.epochDay + 1).toInt()
                val share = splitByWeights(left, List(n) { 1 })
                for (k in 0 until n) life[from.plusDays(k.toLong())] = share[k]
            }
            ym = ym.next()
        }
        val flows = generateSequence(today.ym) { it.next() }.takeWhile { it <= last.ym }
            .flatMap { e.incomes(it) + e.fixed(it) + e.cardCash(it) + e.transfers(it) }.filter { it.date > today && it.date <= last && !e.done(it) }.groupBy { it.date }
        // Записи с будущей датой (покупка заранее, возврат): деньги части уже уменьшены, поэтому со счёта они уходят в свой день,
        // а возврат приходит в свой (задача №19). Остаток сегодня их не включает.
        val ahead = p.ops.filter { !it.inBalance && it.date > today && it.date <= last && it.account in own }.groupBy { it.date }
        val out = ArrayList<DayCash>()
        var d = today.plusDays(1)
        var spent = 0L
        while (d <= last) {
            flows[d]?.forEach { f -> e.moves(f, "").forEach { (acc, k) -> if (acc in own || acc == "") bal[acc] = (bal[acc] ?: 0L) + k } }
            ahead[d]?.forEach { o -> bal[o.account] = (bal[o.account] ?: 0L) + o.amount }
            spent += life[d] ?: 0L
            out += DayCash(d, HashMap(bal), spent)
            d = d.plusDays(1)
        }
        return out
    }

    fun risks(e: Engine, today: Date, reconciledAt: Date?, backupAt: Date?): List<Risk> {
        val out = ArrayList<Risk>()
        val days = cash(e, today)
        val incomeDays = generateSequence(today.ym) { it.next() }.take(3).flatMap { e.incomes(it) }.filter { !e.isTransfer(it) }.map { it.date }.filter { it > today }.sorted()
        fun nextIncome(after: Date) = incomeDays.firstOrNull { it > after }
        // 1. Своих денег не хватит: первый день, когда сумма всех своих счетов меньше нуля.
        val short = days.firstOrNull { it.own < 0 }
        if (short != null) {
            val till = nextIncome(short.date)
            val dip = days.filter { it.date >= short.date && (till == null || it.date < till) }.minOf { it.own }
            out += Risk("short", short.date, -dip, "Не хватит своих денег",
                "По плану ${fmtDay(short.date)} на своих счетах будет ${fmtRub(short.own)} ₽" + (till?.let { ", до прихода ${fmtDay(it)} не хватит до ${fmtRub(-dip)} ₽" } ?: ""),
                "Отложите покупки до ${till?.let { fmtDay(it) } ?: "следующего дохода"}, переведите из накоплений или перенесите платёж")
        }
        // 2. На одном своём счёте минус, хотя на другом своём есть деньги — нужен перевод, а не тревога.
        // Нехватка на конкретном счёте: только счета с явно заданными платежами; «общий» счёт ("") — это лишь вклад в общую сумму.
        // Свободные деньги на счёте = его остаток плюс его доля «общего» минуса не считаем: это гипотеза, а не план.
        val move = days.firstOrNull { day -> day.own >= 0 && day.byAccount.any { it.key != "" && it.value < 0 } && (short == null || day.date < short.date) }
        if (move != null) {
            val (acc, v) = move.byAccount.entries.first { it.key != "" && it.value < 0 }.let { it.key to it.value }
            val donor = move.byAccount.filter { it.key != acc && it.key != "" }.maxByOrNull { it.value }
            out += Risk("move", move.date, -v, "На «$acc» не хватит",
                "${fmtDay(move.date)} на «$acc» будет ${fmtRub(v)} ₽, а на «${donor?.key}» есть ${fmtRub(donor?.value ?: 0)} ₽",
                "Переведите ${fmtRub(-v)} ₽ на «$acc» до ${fmtDay(move.date)}")
        }
        // 3. Резерв месяца по плану уходит в минус.
        e.plan.firstOrNull { it.reserveEnd < 0 }?.let { pm ->
            out += Risk("minus", pm.ym.last, -pm.reserveEnd, "В ${Engine.monthName(pm.ym)} не хватает плана",
                "Доходов и резерва меньше, чем платежей и денег на жизнь, на ${fmtRub(-pm.reserveEnd)} ₽",
                "Уменьшите досрочку или взносы в цели в этом месяце")
        }
        // 3а. Перевод с накоплений больше их прогнозного остатка: предупреждение (задача №20).
        e.savingsShortfalls.firstOrNull { it.date > today }?.let { s ->
            out += Risk("savings", s.date, s.wanted - s.got, "С накоплений не хватит",
                "${fmtDay(s.date)} «${s.name}» берёт ${fmtRub(s.wanted)} ₽ с «${s.account}», а там будет ${fmtRub(s.balance)} ₽: взять можно ${fmtRub(s.got)} ₽, остальное не доход",
                "Уменьшите перевод или пополните «${s.account}»")
        }
        // 3б. Кредитки с льготой: ближайшее погашение, после которого начнутся проценты.
        for ((name, run) in e.cards) {
            val soon = run.flows.filter { it.date > today && it.date <= today.plusDays(10) && !it.ref.startsWith("cardmin") && !e.done(it) }
            val date = soon.minOfOrNull { it.date } ?: continue
            val sum = soon.filter { it.date == date }.sumOf { it.amount }
            out += Risk("grace", date, sum, "Внести до ${fmtDay(date)}: ${fmtRub(sum)} ₽",
                "Иначе на карте «$name» начнутся проценты", "Переведите ${fmtRub(sum)} ₽ на карту «$name» до ${fmtDay(date)}")
        }
        // 4–5. Давно не сверялись остатки, давно не было копии.
        val sinceRec = reconciledAt?.let { today.epochDay - it.epochDay } ?: Long.MAX_VALUE
        if (sinceRec > 14) out += Risk("stale", null, 0, "Давно не сверяли остатки",
            if (reconciledAt == null) "Остатки ещё ни разу не сверялись" else "Последняя сверка ${fmtDay(reconciledAt)}",
            "Введите, сколько сейчас на счетах: план узнает, сколько на самом деле потрачено")
        val sinceBak = backupAt?.let { today.epochDay - it.epochDay } ?: Long.MAX_VALUE
        if (sinceBak > 30) out += Risk("backup", null, 0, "Нет свежей копии",
            if (backupAt == null) "Копия данных ещё не сохранялась" else "Последняя копия ${fmtDay(backupAt)}",
            "Сохраните копию в «Моих данных»: без неё при потере телефона данные не вернуть")
        return out
    }

    private val GEN = listOf("января", "февраля", "марта", "апреля", "мая", "июня", "июля", "августа", "сентября", "октября", "ноября", "декабря")
    fun fmtDay(d: Date) = "${d.d} ${GEN[d.m - 1]}"
}
