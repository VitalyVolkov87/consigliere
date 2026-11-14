package com.wolfpaw.consigliere.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.wolfpaw.consigliere.core.*
import com.wolfpaw.consigliere.core.store.ProfileJson
import kotlinx.datetime.Clock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/** Где лежат данные: файл в папке приложения. Омерта — никуда больше. */
interface Storage {
    fun read(): String?
    fun write(text: String)
    fun keepCorrupt(text: String)
}

/**
 * Резервная копия в файл, который человек сам выбирает (Омерта: приложение никуда не отправляет данные само).
 * [save] — сохранить текст в новый файл; [open] — выбрать файл и прочитать его. null в ответе — человек передумал.
 */
interface Backup {
    fun save(fileName: String, text: String, done: (Boolean) -> Unit) = save(fileName, text, "application/json", done)
    fun save(fileName: String, text: String, mime: String, done: (Boolean) -> Unit)
    fun open(done: (String?) -> Unit)
}

/** Сегодня по часам телефона. Учебный пример живёт в своём дне — 18 ноября 2026. */
fun systemToday(): Date {
    val t = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault())
    return Date(t.year, t.monthNumber, t.dayOfMonth)
}

class AppModel(private val storage: Storage?, private val clock: () -> Date = ::systemToday, initial: Profile? = null, val backup: Backup? = null) {
    var profile by mutableStateOf(initial ?: load())
        private set

    init { if (profile.hideSums) Privacy.hidden = true }

    val today: Date get() = if (profile.demo) Demo.today else clock()
    val engine: Engine get() = Engine(profile)
    fun now(): Now = engine.now(today)

    private fun load(): Profile {
        val text = storage?.read() ?: return Demo.profile
        return try { ProfileJson.read(text) } catch (e: Exception) { storage.keepCorrupt(text); Demo.profile }
    }

    private fun save(p: Profile) {
        val old = profile
        profile = p
        storage?.write(ProfileJson.write(p))
        change = runCatching { planChange(old, p) }.getOrNull()
    }

    // ---------- Производственный календарь (задача №15) ----------

    /** Правка дня: true — рабочий, false — нерабочий, null — как в календаре. Региональный день при правке снимается. */
    fun editDay(d: Date, working: Boolean?) {
        val c = profile.calendar
        save(profile.copy(calendar = c.copy(regional = c.regional - d, edits = if (working == null) c.edits - d else c.edits + (d to working))))
    }
    /** Региональный праздник: свой слой календаря, правка дня при этом снимается. */
    fun markRegional(d: Date) { val c = profile.calendar; save(profile.copy(calendar = c.copy(regional = c.regional + d, edits = c.edits - d))) }
    fun setRegion(name: String) = save(profile.copy(calendar = profile.calendar.copy(region = name)))

    /** Что изменилось в плане после последнего действия (пункт 14 плана): месяцы, где поменялись деньги на жизнь. */
    var change by mutableStateOf<PlanChange?>(null)
    fun dismissChange() { change = null }

    private fun planChange(a: Profile, b: Profile): PlanChange? {
        if (a.demo != b.demo || a.startMonth != b.startMonth) return null
        val pa = Engine(a).plan.associateBy { it.ym }; val pb = Engine(b).plan
        val rows = pb.mapNotNull { m -> pa[m.ym]?.let { o -> if (o.life != m.life) Triple(m.ym, o.life, m.life) else null } }
        return if (rows.isEmpty()) null else PlanChange(rows)
    }

    /** Состояние экрана без пересчёта плана: пишем в файл и не сравниваем планы до и после. */
    private fun saveUi(p: Profile) { profile = p; storage?.write(ProfileJson.write(p)) }
    fun setPlanChartOpen(on: Boolean) = saveUi(profile.copy(planChartOpen = on))
    fun setPlanSetOrder(keys: List<String>) = saveUi(profile.copy(planSetOrder = keys))
    /** Скрытые столбцы набора [set] (ключ набора); пустой список — показывать все. */
    fun setPlanHidden(set: String, cols: List<String>) = saveUi(profile.copy(planHidden = if (cols.isEmpty()) profile.planHidden - set else profile.planHidden + (set to cols)))

    private var seq = 0
    private fun newId(): String = "op-${today}-${profile.ops.size}-${seq++}"

    /** Трата: сумма и счёт обязательны, остальное — по желанию. */
    fun addSpend(amount: Kop, account: String, category: String, note: String, date: Date = today) {
        if (amount <= 0) return
        save(profile.copy(ops = profile.ops + Op(newId(), date, -amount, account, category, note.ifBlank { category })))
    }

    /**
     * Покупка (задача №19): [split] — разбивка чека по категориям в одной записи; [inBalance] — ответ на вопрос рядом со сверкой
     * (null — вопроса не было). Будущая дата уменьшает деньги части сразу, остаток счёта — в её день.
     */
    fun addPurchase(amount: Kop, account: String, category: String, note: String, date: Date = today, split: List<SplitLine> = emptyList(), inBalance: Boolean? = null) {
        if (amount <= 0) return
        val op = Op(newId(), date, -amount, account, category, note.ifBlank { category }, split = split)
        save(if (inBalance == null) profile.copy(ops = profile.ops + op) else Purchases.addAtRecon(engine, op, inBalance))
    }

    /** Возврат по покупке: деньги возвращаются в её часть. Больше, чем осталось вернуть, не записывается. */
    fun addRefund(purchaseId: String, amount: Kop, date: Date = today, category: String? = null) {
        Purchases.refund(profile, purchaseId, amount, date, newId(), category)?.let { save(it) }
    }

    fun addIncome(amount: Kop, account: String, note: String, date: Date = today) {
        if (amount <= 0) return
        // Одна запись. Деньги на жизнь считает Engine.now: на свой счёт как лишние деньги при сверке, на накопления это рост капитала (задача №26).
        save(profile.copy(ops = profile.ops + Op(newId(), date, amount, account, OpCat.INCOME, note.ifBlank { "Доход" })))
    }

    /** Вернуть исполненный плановый доход как по плану (сумма и дата из расчёта). */
    fun revertPlanned(f: Flow) = save(Reconcile.revertPlanned(profile, f))

    /** «Да, это он»: плановый доход исполнен записанным: правятся его сумма и дата, второй доход не добавляется. */
    fun executePlanned(f: Flow, date: Date, amount: Kop, account: String) {
        if (amount <= 0) return
        save(Reconcile.executePlanned(profile, f, date, amount, account))
    }

    /**
     * Сверка остатков (FIN-RECONCILE, решения 9В и 10): записать итог по разбору [draft] с ответами [answers].
     * Остатки сохраняются сразу с ответами по умолчанию; если человек потом меняет ответы, [base] — данные
     * до первого сохранения этой сверки: ответы применяются к ним заново. Вся логика в ядре ([Reconcile]).
     */
    fun reconcile(draft: ReconDraft, answers: ReconAnswers = ReconAnswers(), base: Profile? = null): ReconResult {
        val result = Reconcile.resolve(draft, answers) { newId() }
        save(Reconcile.apply(base ?: profile, draft.today, draft.entries.map { it.name }.toSet(), result))
        return result
    }

    /**
     * Перевод между своими счетами: на деньги на жизнь не влияет. С кредитки это заём: долг карты и деньги на счёте растут,
     * комиссию по условиям снятия карты берёт [CardCash.transfer] отдельной записью-расходом.
     */
    fun addTransfer(amount: Kop, from: String, to: String, date: Date = today, note: String = "") {
        if (amount <= 0 || from == to) return
        save(CardCash.transfer(profile, from, to, amount, date, note.ifBlank { "$from → $to" }) { newId() })
    }

    fun addBill(b: Bill) = save(profile.copy(bills = profile.bills + b))
    fun updateBill(b: Bill) = save(profile.copy(bills = profile.bills.map { if (it.id == b.id) b else it }))
    fun addSide(x: SideIncome) = save(profile.copy(side = profile.side + x))
    fun updateSide(x: SideIncome) = save(profile.copy(side = profile.side.map { if (it.id == x.id) x else it }))
    /** Разовая правка плановой строки в месяце: null — убрать правку, 0 — пропустить. */
    fun setOverride(key: String, amount: Kop?) = save(profile.copy(overrides = if (amount == null) profile.overrides - key else profile.overrides + (key to amount)))
    /** Перевод «из плана»: строка плана считается выполненной сегодня. */
    fun markDone(f: Flow) = setOverride("done:${CardLedger.eventRef(f.ref)}@${f.date.ym}", 1)
    fun addPrepayOnce(loan: Int, amount: Kop, date: Date, account: String) =
        save(profile.copy(prepayOnce = profile.prepayOnce + OncePrepay("p${date.epochDay}-${seq++}-${profile.prepayOnce.size}", date, loan, amount, account)))
    fun newKey(prefix: String) = "$prefix${today.epochDay}-${profile.ops.size}-${seq++}"

    /** Правка записи; если ядро её не пропускает (возврат больше остатка, разбивка не сошлась), данные не меняются. */
    fun updateOp(op: Op) { Purchases.replace(engine, op)?.let { save(it) } }

    /** Как разнести перерасход части, начинающейся [partStart]: next / spread / reserve; null — по правилу. */
    fun setChoice(partStart: Date, mode: String?) =
        save(profile.copy(choices = if (mode == null) profile.choices - partStart else profile.choices + (partStart to mode)))

    fun saveGoal(g: Goal) = save(GoalEdits.add(profile.copy(goals = if (profile.goals.any { it.id == g.id }) profile.goals.map { if (it.id == g.id) g else it } else profile.goals + g), GoalKey.goal(g.id)))
    fun deleteGoal(id: String) = save(GoalEdits.remove(profile.copy(goals = profile.goals.filterNot { it.id == id }), GoalKey.goal(id)))

    // ---------- Цели по порядку (задача №40) ----------
    fun setAllocMode(mode: String) = save(GoalEdits.setMode(profile, mode, engine.plan.first().life))
    fun setAllocAmount(k: Kop) = save(GoalEdits.setAmount(profile, k))
    fun moveGoal(key: String, delta: Int) = save(GoalEdits.move(profile, key, delta))
    /** Порядок целей после перетаскивания долгим нажатием. */
    fun setGoalOrder(keys: List<String>) = save(GoalEdits.reorder(profile, keys))

    fun tipSeen(id: String) = save(profile.copy(tipsSeen = profile.tipsSeen + id))

    fun setStrategy(s: String) = save(profile.copy(strategy = s))
    fun setPrepay(k: Kop) = save(profile.copy(prepay = k))
    /** Досрочка целиком (задача №32): сумма, месяц начала (null — сразу) и месяцы без досрочки. */
    fun setPrepayPlan(k: Kop, from: YearMonth?, skip: Set<YearMonth>) = save(profile.copy(prepay = k, prepayFrom = from, prepaySkip = skip))
    fun updateLoan(i: Int, l: Loan) = save(profile.copy(loans = profile.loans.mapIndexed { k, x -> if (k == i) l else x }))
    /** Исправление данных кредита [i]: ставка и платёж меняются только пока нет истории условий, иначе «Изменить с даты». */
    fun fixLoan(i: Int, balance: Kop, rateBp: Int, payment: Kop, day: Int, account: String? = profile.loans.getOrNull(i)?.account) =
        save(profile.copy(loans = profile.loans.mapIndexed { k, l -> if (k == i) l.corrected(balance, rateBp, payment, day).copy(account = account).settled(profile.startMonth) else l }))
    // Архив (задача №20): работа и кредит закрываются датой и возвращаются с даты, прошлое не меняется.
    fun endJob(id: String, last: Date, severanceSum: Kop = 0, severanceDays: Int = 0) = save(ArchiveEdits.endJob(profile, id, last, today, severanceSum, severanceDays))
    fun returnJob(id: String, from: Date) = save(ArchiveEdits.returnJob(profile, id, from, today))
    fun closeLoan(i: Int, date: Date) = save(ArchiveEdits.closeLoan(profile, i, date))
    fun returnLoan(i: Int, from: Date, balance: Kop) = save(ArchiveEdits.returnLoan(profile, i, from, balance))
    fun deleteLoan(i: Int) = save(profile.copy(loans = profile.loans.filterIndexed { k, _ -> k != i },
        prepayOnce = profile.prepayOnce.filter { it.loan != i }.map { if (it.loan > i) it.copy(loan = it.loan - 1) else it }))
    fun addLoan(l: Loan) = save(profile.copy(loans = profile.loans + l))

    // ---------- Кредит: условия с даты, рефинансирование (задача №5) ----------

    /** Новые ставка и платёж кредита [i] с даты [from] (не раньше сегодня); прошлые месяцы не меняются. */
    fun changeLoanFrom(i: Int, from: Date, rateBp: Int?, payment: Kop?) {
        if (from < today && !pastChangeOk(i, from)) return
        save(profile.copy(loans = profile.loans.mapIndexed { k, l -> if (k == i) l.changedFrom(from, rateBp, payment).settled(profile.startMonth) else l }))
    }
    /**
     * Кредит с датой выдачи (задача №33): условия можно менять с прошлой даты, но только до начала плана, где платежи не записаны,
     * а посчитаны по графику; остаток на начало плана пересчитывается. Месяцы самого плана задним числом не меняются.
     */
    fun pastChangeOk(i: Int, from: Date): Boolean = profile.loans.getOrNull(i)?.let { l -> l.issuedOn?.let { from >= it } == true && from < profile.startMonth.first } == true
    /** Убрать будущую запись ставки кредита [i]; прошлые записи не удаляются. */
    fun removeLoanChange(i: Int, from: Date) {
        if (from <= today) return
        save(profile.copy(loans = profile.loans.mapIndexed { k, l -> if (k == i) l.withoutChangeFrom(from) else l }))
    }
    /** «Принять» рефинансирование: старый кредит закрыт датой предложения, открыт новый. */
    fun refinanceLoan(i: Int, o: RefiOffer) {
        if (o.date < today) return
        save(acceptRefinance(profile, i, o, newKey("b")))
    }
    fun setCushion(months: Int, account: String?) = save(profile.copy(cushionMonths = months, cushionAccount = account))
    /** Подушка целиком (задача №40): месяцы расходов или сумма, счёт, «копить с», «накопить к». */
    fun setCushionPlan(months: Int, target: Kop, account: String?, from: YearMonth?, by: YearMonth?) =
        save(GoalEdits.setCushion(profile, months, target, account, from, by))

    fun deleteOp(id: String) = save(Purchases.delete(profile, id))

    fun resetToDemo() = save(Demo.profile)

    /** Свои данные из первого запуска: учебный пример заменяется. */
    fun startOwn(p: Profile) = save(p)

    val realToday: Date get() = clock()

    // ---------- «Мои данные» ----------

    /**
     * Точка отсчёта (задача №36): день, с которого считаются месяцы, зарплата и платежи; не позже сегодняшнего. [balances] — остатки на этот день
     * (имя счёта → сумма); остальное пересчитывает ядро ([StartPoint.set]). Записи и сверки остаются.
     */
    fun setStartPoint(point: Date, balances: Map<String, Kop> = emptyMap()) {
        if (profile.demo || point > today) return
        // Назад без остатков на новую точку нельзя: нынешние числа записались бы как прошлые.
        if (StartPoint.missing(profile, point, balances).isNotEmpty()) return
        save(StartPoint.set(profile, point, today, balances))
    }

    fun setThreshold(bp: Int) = save(profile.copy(overspendThresholdBp = bp))
    fun setHideSums(on: Boolean) = save(profile.copy(hideSums = on))
    fun setRemind(on: Boolean) = save(profile.copy(remindReconcile = on))

    /**
     * Записи в таблицу для своей проверки (CSV, разделитель «;», открывается в Excel): дата, сумма, счёт, категория, название.
     * Файл сохраняет сам человек, как и копию.
     */
    fun exportCsv(done: (Boolean) -> Unit = {}) {
        val b = backup ?: return done(false)
        fun q(s: String) = "\"" + s.replace("\"", "\"\"") + "\""
        val rows = profile.ops.sortedBy { it.date }.map { o ->
            val a = kotlin.math.abs(o.amount)
            listOf(o.date.toString(), (if (o.amount < 0) "-" else "") + "${a / 100},${(a % 100).toString().padStart(2, '0')}", q(o.account), q(o.category), q(o.note)).joinToString(";")
        }
        b.save("Консильери-операции-$realToday.csv", "\uFEFF" + (listOf("Дата;Сумма;Счёт;Категория;Название") + rows).joinToString("\r\n"), "text/csv", done)
    }

    // ---------- Работа: история условий (задача №2) ----------

    private fun editJob(id: String, edit: (Job) -> Job) = save(profile.copy(jobs = profile.jobs.map { if (it.id == id) edit(it) else it }))

    /**
     * Новая запись условий с даты [from]; прошлые записи не меняются. Дата раньше сегодняшней — задним числом (задача №28):
     * выплаты, которые уже пришли, остаются как были, разница приходит строкой «Перерасчёт» с первой зарплатой после дня ввода.
     * Запись, уже стоящая на прошлой дате, не заменяется: это было бы исправлением прошлого.
     */
    fun changeJobFrom(id: String, from: Date, edit: (JobTerms) -> JobTerms) {
        if (pastRecordAt(id, from)) return
        editJob(id) { it.changedFrom(from, today, edit) }
    }

    /** Индексация: оклад × (1 + [bp] / 10 000) с даты [from], в том числе задним числом. */
    fun indexJob(id: String, from: Date, bp: Int) {
        if (pastRecordAt(id, from)) return
        editJob(id) { it.indexedFrom(from, bp, today) }
    }

    /** На прошлой дате [date] у работы уже есть запись условий: заменить её значит переписать прошлые выплаты. */
    fun pastRecordAt(id: String, date: Date): Boolean = date < today && profile.jobs.firstOrNull { it.id == id }?.terms?.any { it.from == date } == true

    /** Доход работы с 1 января до начала учёта: основная и районная база для НДФЛ по накопленной базе (задача №27). */
    fun setYearBase(id: String, main: Kop, district: Kop) = editJob(id) { it.copy(yearBaseMain = main, yearBaseDistrict = district, beforeAt = null) }

    /** Заработок за месяцы до начала учёта для среднего заработка отпускных (задача №16); 0 — не введён. */
    fun setEarningsBefore(id: String, amount: Kop) = editJob(id) { it.copy(earningsBefore = amount, earningsAt = null) }

    /** Дней отпуска в год и сколько уже использовано до начала учёта: от них зависит компенсация при окончании работы (ст. 127 ТК). */
    fun setVacationDays(id: String, perYear: Int, usedBefore: Int) = editJob(id) { it.copy(vacationDaysYear = perYear, vacationUsedBefore = usedBefore) }

    /** «Работаю с»: null — дата не указана. */
    fun setWorkStart(id: String, date: Date?) = editJob(id) { it.copy(startedAt = date) }

    // ---------- Работа: календарь, больничный, сверхурочные (задача №3) ----------

    /** Отметить дни [start]–[end] как больничный или без сохранения; прежние отметки на них заменяются. */
    fun markDays(id: String, mark: DayMark, start: Date, end: Date) = editJob(id) { it.marked(mark, start, end) }

    /** Снять отметки с дней [start]–[end]. */
    fun clearDays(id: String, start: Date, end: Date) = editJob(id) { it.cleared(start, end) }

    /** Сверхурочные на день: [minutes] минут; 0 — убрать. */
    fun setOvertime(id: String, date: Date, minutes: Int) = editJob(id) { it.withOvertime(date, minutes) }

    /** Страховой стаж в месяцах для больничного; null — не указан. */
    fun setSeniority(id: String, months: Int?) = editJob(id) { it.copy(seniorityMonths = months) }

    /** Заработок за календарный год для больничного вручную; null — вернуть расчёт приложения. */
    fun setYearEarnings(id: String, year: Int, amount: Kop?) =
        editJob(id) { it.copy(earningsByYear = if (amount == null) it.earningsByYear - year else it.earningsByYear + (year to amount)) }

    // ---------- Работа: удержания (задача №4) ----------

    /**
     * Новая строка удержаний с даты [Withhold.from] ([w]); у строки появляется свой номер. Дата раньше сегодняшнего дня — задним числом
     * (задача №28): выплаты, которые уже пришли, остаются как были, недоудержанное приходит строкой «Перерасчёт» с первой зарплатой после дня ввода.
     */
    fun addWithhold(jobId: String, w: Withhold) {
        val from = w.from ?: today
        editJob(jobId) { it.withholdAdded(w.copy(id = newKey("w"), from = from), today) }
    }

    /**
     * Правка строки [key] с даты [from], в том числе прошлой: прошлые выплаты считаются по прежней записи, разница приходит
     * с первой зарплатой после дня ввода. Запись, уже стоящая на прошлой дате, не заменяется: это было бы исправлением прошлого.
     */
    fun changeWithholdFrom(jobId: String, key: String, from: Date, w: Withhold) {
        if (pastWithholdAt(jobId, key, from)) return
        editJob(jobId) { it.withholdChangedFrom(key, from, w, today) }
    }

    /** У строки [key] уже есть запись, которая начинается на прошлой дате [date]. */
    fun pastWithholdAt(jobId: String, key: String, date: Date): Boolean =
        date < today && profile.jobs.firstOrNull { it.id == jobId }?.withholds?.any { it.key == key && it.from == date } == true

    /** Закончить строку [key]: последняя выплата с удержанием — по дату [last] включительно, не раньше вчерашнего дня. */
    fun endWithhold(jobId: String, key: String, last: Date) {
        if (last < today.plusDays(-1)) return
        editJob(jobId) { it.withholdEndedOn(key, last) }
    }

    fun addAccount(a: Account) = save(AccountEdits.add(profile, a, today))
    fun renameAccount(old: String, new: String) = save(AccountEdits.rename(profile, old, new))
    fun setCardLimit(name: String, limit: Kop) = save(AccountEdits.setLimit(profile, name, limit))
    fun closeAccount(name: String) = save(AccountEdits.close(profile, name))

    /** Условия льготы кредитки; null — не считать льготу. Прежний кредит с тем же именем при включении убирается. */
    fun setCardTerms(name: String, terms: CardTerms?) = save(AccountEdits.setCardTerms(profile, name, terms))
    /** Условия карты с даты (задача №14): ставка, минимум, ставка снятия. Прошлое не меняется. */
    fun changeCardFrom(name: String, from: Date, rateBp: Int?, minPctBp: Int?, minFixed: Kop?, cashRateBp: Int?) {
        if (from < today) return
        save(AccountEdits.changeCardFrom(profile, name, from, today, rateBp, minPctBp, minFixed, cashRateBp))
    }
    fun removeCardChange(name: String, from: Date) {
        if (from <= today) return
        save(AccountEdits.removeCardChange(profile, name, from, today))
    }
    /** Вопрос после сверки: плановое погашение кредитки «прошло?». */
    fun cardQuestion(): CardQuestion? = CardQuestions.pending(engine, today)
    fun answerCard(q: CardQuestion, paid: Kop) = save(CardQuestions.answer(profile, q, paid))
    fun reopenAccount(name: String) = save(AccountEdits.reopen(profile, name, today))

    // Категории (задача №8): свои, правка библиотеки, скрытие. Переименование меняет и записи с платежами.
    fun addCategory(name: String, group: String, icon: String, color: Long) = save(CategoryEdits.add(profile, name, group, icon, color))
    fun editCategory(old: String, name: String, icon: String, color: Long) = save(CategoryEdits.edit(profile, old, name, icon, color))
    fun setCategoryHidden(name: String, hidden: Boolean) = save(CategoryEdits.setHidden(profile, name, hidden))

    /**
     * Новый платёж или правка. Название и категория меняются у всего платежа; сумма и день — с текущего месяца,
     * прошлые месяцы остаются прежними (платёж делится на две записи).
     */
    fun saveBill(old: Bill?, name: String, amount: Kop, day: Int, category: String, every: Int = 1, account: String? = null) {
        val ym = today.ym
        // Первый платёж редкого платежа — ближайший по дню: в этом месяце, если день ещё не прошёл, иначе в следующем.
        val first = if (day >= today.d) ym else ym.next()
        if (old == null) {
            save(profile.copy(bills = profile.bills + Bill(newKey("b"), name, amount, day, category, from = if (every > 1) first else null, every = every, account = account)))
            return
        }
        val renamed = old.copy(name = name, category = category, account = account)
        val started = old.from?.let { it >= ym } == true
        val same = amount == old.amount && day == old.day && every == old.every
        val bills = if (same || started) profile.bills.map { if (it.id == old.id) renamed.copy(amount = amount, day = day, every = every, from = if (every > 1) (old.from ?: first) else old.from) else it }
        else profile.bills.map { if (it.id == old.id) renamed.copy(until = ym.prev()) else it } +
            renamed.copy(id = newKey("b"), amount = amount, day = day, every = every, from = if (every > 1) first else ym)
        save(profile.copy(bills = bills))
    }

    // ---------- Повторяющиеся операции (задача №18) ----------

    /** Новая повторяющаяся операция; номер ей выдаёт приложение. */
    fun addRecurring(r: Recurring) { if (r.amount > 0) save(RecurringEdits.add(profile, r.copy(id = newKey("r")))) }
    /** Только это повторение [date] (плановая дата): другая сумма и дата. */
    fun editRecurringOne(r: Recurring, date: Date, amount: Kop, newDate: Date = date) = save(RecurringEdits.editOne(profile, r, date, amount, newDate))
    /** Это повторение и все следующие: старая запись заканчивается накануне, начинается новая. */
    fun editRecurringFrom(r: Recurring, date: Date, e: RecEdit) = save(RecurringEdits.editFrom(profile, r, date, e, newKey("r")))
    fun deleteRecurringOne(r: Recurring, date: Date) = save(RecurringEdits.deleteOne(profile, r, date))
    fun endRecurringFrom(r: Recurring, date: Date) = save(RecurringEdits.endFrom(profile, r, date))
    fun restoreRecurringOne(r: Recurring, date: Date) = save(RecurringEdits.restoreOne(profile, r, date))
    /** Перенести дату одной выплаты (зарплата, аванс, отпускные); [PayMove.warnings] показывает предупреждения. */
    fun moveFlow(f: Flow, to: Date) = save(PayMove.move(profile, f, to))
    fun clearMove(f: Flow) = save(PayMove.clear(profile, f))

    /** Последний месяц платежа, если закончить сейчас: этот, если в этом месяце он уже прошёл, иначе прошлый. */
    fun lastBillMonth(b: Bill): YearMonth = if (b.day <= today.d) today.ym else today.ym.prev()
    fun endBill(b: Bill, last: YearMonth) = updateBill(b.copy(until = last))
    fun restoreBill(b: Bill) = updateBill(b.copy(until = null))

    /** Сохранить копию всех данных в файл. Дата копии запоминается, только если файл действительно записан. */
    fun exportBackup(done: (Boolean) -> Unit = {}) {
        val b = backup ?: return done(false)
        val day = realToday
        val text = ProfileJson.write(profile.copy(backupAt = day))
        b.save("Консильери-$day.json", text) { ok -> if (ok) save(profile.copy(backupAt = day)); done(ok) }
    }

    /** Прочитать копию из файла. Данные не меняются, пока человек не подтвердит [restore]. */
    fun readBackup(done: (BackupRead) -> Unit) {
        val b = backup ?: return done(BackupRead.Fail("На этом телефоне выбор файла пока недоступен"))
        b.open { text ->
            if (text == null) done(BackupRead.Cancel)
            else done(try { BackupRead.Ok(ProfileJson.read(text)) } catch (e: Exception) { BackupRead.Fail("Это не копия Консильери или файл повреждён") })
        }
    }

    /** Заменить данные копией. Прежние данные остаются в запасном файле хранилища до следующей записи. */
    fun restore(p: Profile) = save(p)
}

/** Деньги на жизнь по месяцам: было → стало. */
data class PlanChange(val rows: List<Triple<YearMonth, Kop, Kop>>)

sealed class BackupRead {
    data class Ok(val profile: Profile) : BackupRead()
    data class Fail(val reason: String) : BackupRead()
    data object Cancel : BackupRead()
}
