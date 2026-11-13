package com.wolfpaw.consigliere.core

/** Что делает повторяющаяся операция: трата, доход или перевод между своими счетами (одна форма на все три). */
enum class RecKind { SPEND, INCOME, TRANSFER }

/** Как часто повторяется: раз в месяц, квартал, год или каждые [Recurring.days] дней. */
enum class RecPeriod { MONTH, QUARTER, YEAR, DAYS }

/**
 * Своя повторяющаяся операция (подписка, перевод, откладывание, аренда). Повторения считаются от [start]:
 * месяц, квартал и год держат число [start] (в коротком месяце — последний день), «каждые N дней» — шаг от [start].
 * [until] — последнее повторение включительно (null — без конца).
 * Трата и доход меняют деньги на жизнь как обязательный платёж и плановый доход; перевод двигает только остатки счетов.
 * [account] — с какого счёта (для дохода — на какой); null — основной свой. [to] — куда, только у перевода.
 * [amountMax] — наибольшая сумма у дохода «от–до»: только для показа, расчёт идёт по [amount].
 * Правки отдельных повторений лежат в [Profile.overrides] по ключу [ref]; само правило прошлое не меняет.
 */
data class Recurring(
    val id: String,
    val name: String,
    val kind: RecKind,
    val amount: Kop,
    val start: Date,
    val period: RecPeriod = RecPeriod.MONTH,
    val days: Int = 0,
    val until: Date? = null,
    val account: String? = null,
    val to: String? = null,
    val category: String = "",
    val amountMax: Kop = 0,
) {
    /** Номер повторения на дату [d]: по нему ключи правок отдельных дат и строка в плане. */
    fun ref(d: Date): String = "$REF$id:$d"

    /** Даты повторений от [from] до [to] включительно (по плану, без правок отдельных дат). */
    fun dates(from: Date, to: Date): List<Date> {
        val last = if (until != null && until < to) until else to
        val first = if (from > start) from else start
        if (first > last) return emptyList()
        val out = ArrayList<Date>()
        if (period == RecPeriod.DAYS) {
            val n = maxOf(days, 1).toLong()
            var k = if (first > start) (first.epochDay - start.epochDay + n - 1) / n else 0L
            while (true) {
                val d = start.plusDays(k * n)
                if (d > last) break
                out += d
                k++
            }
        } else {
            val step = when (period) { RecPeriod.QUARTER -> 3; RecPeriod.YEAR -> 12; else -> 1 }
            var k = 0
            while (true) {
                val d = monthsAfter(start.ym, k * step).day(start.d)
                if (d > last) break
                if (d >= first) out += d
                k++
            }
        }
        return out
    }

    companion object {
        /** Начало номера повторения в [Flow.ref] и в ключах правок. */
        const val REF = "rec:"

        /** Правило по номеру повторения «rec:id:дата»; null — это не повторяющаяся операция. */
        fun idOf(ref: String): String? = if (ref.startsWith(REF)) ref.split(':').getOrNull(1) else null

        private fun monthsAfter(ym: YearMonth, n: Int): YearMonth {
            val t = ym.y * 12 + (ym.m - 1) + n
            return YearMonth(t / 12, t % 12 + 1)
        }
    }
}

/** Что человек поменял в повторении: новые название, сумма, дата этого повторения, категория, счета. */
data class RecEdit(val name: String, val amount: Kop, val date: Date, val category: String, val account: String?, val to: String?)

/**
 * Правка и удаление повторяющихся операций. Прошлое не переписывается: отдельное повторение меняется заменой на его дату
 * (ключ в [Profile.overrides], тот же, что у плановых доходов и платежей), «эта и дальше» заканчивает старую запись
 * накануне и начинает новую (как [com.wolfpaw.consigliere.core.Job.changedFrom] и `AppModel.saveBill`).
 */
object RecurringEdits {
    fun add(p: Profile, r: Recurring): Profile = p.copy(recurring = p.recurring + r)

    private fun key(r: Recurring, d: Date) = "${r.ref(d)}@${d.ym}"
    private fun moveKey(r: Recurring, d: Date) = Engine.MOVE_KEY + key(r, d)

    /**
     * Только это повторение [date]: другая сумма [amount] и, если нужно, другая дата [newDate]. Остальные повторения
     * и части месяца не меняются. Сумма как в правиле и та же дата снимают прежнюю правку.
     */
    fun editOne(p: Profile, r: Recurring, date: Date, amount: Kop, newDate: Date = date): Profile {
        if (amount <= 0L) return p
        var o = p.overrides - key(r, date) - moveKey(r, date)
        if (amount != r.amount) o = o + (key(r, date) to amount)
        if (newDate != date) o = o + (moveKey(r, date) to newDate.epochDay)
        return p.copy(overrides = o)
    }

    /** Убрать только это повторение: сумма 0 значит «пропустить» (так же, как у обязательных платежей). */
    fun deleteOne(p: Profile, r: Recurring, date: Date): Profile =
        p.copy(overrides = p.overrides - moveKey(r, date) + (key(r, date) to 0L))

    /** Вернуть повторение как в правиле: правки суммы и даты снимаются. */
    fun restoreOne(p: Profile, r: Recurring, date: Date): Profile =
        p.copy(overrides = p.overrides - key(r, date) - moveKey(r, date))

    private val REC_KEY = Regex("^(?:[a-z]+:)?rec:(.+):(\\d{4}-\\d{2}-\\d{2})@\\d{4}-\\d{2}$")

    /** Правки отдельных повторений правила [id] с даты [from] и позже: при новой версии они не нужны. */
    private fun dropFrom(p: Profile, id: String, from: Date): Profile {
        fun gone(k: String): Boolean {
            val m = REC_KEY.find(k) ?: return false
            return m.groupValues[1] == id && Date.parse(m.groupValues[2]) >= from
        }
        return p.copy(overrides = p.overrides.filterKeys { !gone(it) }, incomeAccount = p.incomeAccount.filterKeys { !gone(it) })
    }

    /**
     * Это повторение [date] и все следующие: новые условия [e]. Прошлые повторения остаются по старой записи: она
     * заканчивается накануне, начинается новая запись с id [newId] и датой [RecEdit.date]. Если [date] — первое
     * повторение правила, прошлого нет и запись правится на месте. Правки отдельных будущих дат отменяются.
     */
    fun editFrom(p: Profile, r: Recurring, date: Date, e: RecEdit, newId: String): Profile {
        if (e.amount <= 0L) return p
        val cleared = dropFrom(p, r.id, date)
        val changed = r.copy(name = e.name, amount = e.amount, category = e.category, account = e.account, to = e.to)
        if (date <= r.start) return cleared.copy(recurring = cleared.recurring.map { if (it.id == r.id) changed.copy(start = e.date) else it })
        // Новая дата не раньше дня после предыдущего повторения: два повторения не накладываются.
        val prev = r.dates(r.start, date.plusDays(-1)).lastOrNull()
        val from = prev?.plusDays(1)?.takeIf { it > e.date } ?: e.date
        val ended = r.copy(until = date.plusDays(-1))
        return cleared.copy(recurring = cleared.recurring.map { if (it.id == r.id) ended else it } + changed.copy(id = newId, start = from))
    }

    /** Это повторение [date] и все следующие убрать: запись заканчивается накануне, прошлые повторения остаются. */
    fun endFrom(p: Profile, r: Recurring, date: Date): Profile {
        val last = date.plusDays(-1)
        val cleared = dropFrom(p, r.id, date)
        return cleared.copy(recurring = cleared.recurring.map { if (it.id == r.id) it.copy(until = r.until?.takeIf { u -> u < last } ?: last) else it })
    }

    /** Деньги на жизнь по месяцам плана: (месяц, было, стало). Месяцы, где ничего не изменилось, не входят. */
    fun lifeChange(before: Profile, after: Profile): List<Triple<YearMonth, Kop, Kop>> {
        val was = Engine(before).plan.associateBy { it.ym }
        return Engine(after).plan.mapNotNull { m -> was[m.ym]?.let { o -> if (o.life != m.life) Triple(m.ym, o.life, m.life) else null } }
    }

    /** Последствия: сколько повторений [from] и позже уйдёт, их сумма и как поменяются деньги на жизнь. */
    data class Impact(val count: Int, val total: Kop, val rows: List<Triple<YearMonth, Kop, Kop>>)

    fun impact(p: Profile, after: Profile, r: Recurring, from: Date): Impact {
        val gone = Engine(p).occurrences(r, from)
        return Impact(gone.size, gone.sumOf { it.amount }, lifeChange(p, after))
    }
}

/** Что надо знать, когда дату одной выплаты двигают вручную. */
enum class MoveWarning {
    /** Дата только этой выплаты: остальные идут по правилу работы, части месяца остаются по плановой дате. */
    MANUAL,
    /** В этот день выходной или праздник по календарю: банк в него обычно не платит. */
    NOT_WORKDAY,
    /** Выплата придёт в другом месяце, чем по плану: в расчёте она остаётся в плановом месяце. */
    OTHER_MONTH,
    /** Дата уже прошла: выплата считается пришедшей в этот день. */
    PAST,
}

/**
 * Перенос даты одной плановой выплаты (зарплата, аванс, отпускные, повторяющийся доход) без записи факта. Сумма и
 * остальные выплаты не меняются; части месяца считаются по плановой дате ([Flow.planDate]). Правка лежит в
 * [Profile.overrides] по ключу «move:ref@гггг-мм» и не считается исполнением («да, это он»).
 */
object PayMove {
    private fun key(f: Flow) = "${Engine.MOVE_KEY}${f.ref}@${f.planDate.ym}"

    fun move(p: Profile, f: Flow, to: Date): Profile =
        p.copy(overrides = if (to == f.planDate) p.overrides - key(f) else p.overrides + (key(f) to to.epochDay))

    fun clear(p: Profile, f: Flow): Profile = p.copy(overrides = p.overrides - key(f))

    /** Дата выплаты передвинута вручную. */
    fun isMoved(f: Flow): Boolean = f.date != f.planDate

    fun warnings(cal: ProductionCalendar, f: Flow, to: Date, today: Date): List<MoveWarning> = buildList {
        if (to == f.planDate) return@buildList
        add(MoveWarning.MANUAL)
        if (!cal.isWorkday(to)) add(MoveWarning.NOT_WORKDAY)
        if (to.ym != f.planDate.ym) add(MoveWarning.OTHER_MONTH)
        if (to < today) add(MoveWarning.PAST)
    }
}
