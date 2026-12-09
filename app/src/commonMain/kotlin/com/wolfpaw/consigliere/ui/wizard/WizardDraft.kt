package com.wolfpaw.consigliere.ui.wizard

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.debt.annuityPayment
import com.wolfpaw.consigliere.core.debt.issuedLoan
import com.wolfpaw.consigliere.core.model.Account
import com.wolfpaw.consigliere.core.model.AccountId
import com.wolfpaw.consigliere.core.model.Bill
import com.wolfpaw.consigliere.core.model.BillId
import com.wolfpaw.consigliere.core.model.Bonus
import com.wolfpaw.consigliere.core.model.Bp
import com.wolfpaw.consigliere.core.model.CardTerms
import com.wolfpaw.consigliere.core.model.Cycle
import com.wolfpaw.consigliere.core.model.GraceMode
import com.wolfpaw.consigliere.core.model.IncomeEstimate
import com.wolfpaw.consigliere.core.model.IncomeId
import com.wolfpaw.consigliere.core.model.IncomeKind
import com.wolfpaw.consigliere.core.model.IncomeSource
import com.wolfpaw.consigliere.core.model.Job
import com.wolfpaw.consigliere.core.model.JobId
import com.wolfpaw.consigliere.core.model.JobTerms
import com.wolfpaw.consigliere.core.model.Loan
import com.wolfpaw.consigliere.core.model.LoanId
import com.wolfpaw.consigliere.core.model.PaymentKind
import com.wolfpaw.consigliere.core.model.CalendarEdit
import com.wolfpaw.consigliere.core.model.Overtime
import com.wolfpaw.consigliere.core.model.Profile
import com.wolfpaw.consigliere.core.model.SickLeave
import com.wolfpaw.consigliere.core.model.UnpaidLeave
import com.wolfpaw.consigliere.core.model.Vacation
import com.wolfpaw.consigliere.core.model.WeekendPay
import com.wolfpaw.consigliere.core.model.WeekendWork
import com.wolfpaw.consigliere.core.model.WithholdId
import com.wolfpaw.consigliere.core.model.WithholdKind
import com.wolfpaw.consigliere.core.model.Withholding
import com.wolfpaw.consigliere.core.model.WorkMode
import com.wolfpaw.consigliere.data.draft.DraftAbsence
import com.wolfpaw.consigliere.data.draft.DraftAccount
import com.wolfpaw.consigliere.data.draft.DraftCalendarEdit
import com.wolfpaw.consigliere.data.draft.DraftDayKind
import com.wolfpaw.consigliere.data.draft.DraftBonusPeriod
import com.wolfpaw.consigliere.data.draft.DraftBill
import com.wolfpaw.consigliere.data.draft.DraftIncome
import com.wolfpaw.consigliere.data.draft.DraftJob
import com.wolfpaw.consigliere.data.draft.DraftLoad
import com.wolfpaw.consigliere.data.draft.DraftLoan
import com.wolfpaw.consigliere.data.draft.DraftLoanMode
import com.wolfpaw.consigliere.data.draft.DraftPlace
import com.wolfpaw.consigliere.data.draft.DraftSlot
import com.wolfpaw.consigliere.data.draft.DraftStore
import com.wolfpaw.consigliere.data.draft.DraftWithholding
import com.wolfpaw.consigliere.data.draft.MemoryDraftStore
import com.wolfpaw.consigliere.data.draft.WizardDraft
import com.wolfpaw.consigliere.ui.screens.data.incomePlanAmount

/** Итог черновика: профиль для «Открыть» и пояснения, откуда взялись деньги. */
data class WizardSummary(
    val profile: Profile,
    /** Деньги на начало собраны из остатков счетов, а не из общей суммы. */
    val moneyFromAccounts: Boolean,
    /** Кредиты, у которых есть остаток, но нет платежа: в план они не попадут. */
    val loansWithoutPayment: Int,
)

/**
 * Живой черновик мастера: что человек ввёл, на каком шаге остановился и куда это записано.
 *
 * Черновик живёт одно на приложение, поэтому закрытый мастер открывается на том же шаге с теми же значениями
 * (требование 47). Сам ввод лежит не только в памяти: после каждого изменения поля и каждого перехода он уходит
 * в файл через [DraftStore] (замечание владельца 1.19). Поэтому приложение можно закрыть на любом шаге, а после
 * запуска «Продолжить» вернёт тот же шаг с теми же значениями. В профиль ввод попадает только по «Открыть»:
 * до этого действующие данные не меняются (требование 61).
 */
object WizardDraftStore {
    private var store: DraftStore = MemoryDraftStore()
    private var slot: DraftSlot = DraftSlot.OWN
    private var stamp: () -> String = { "" }

    var draft: WizardDraft by mutableStateOf(WizardDraft())
        private set

    var step: Int by mutableStateOf(0)
        private set

    /** Раздел, в котором стоит человек; у итога раздела нет. */
    val section: WizardSection? get() = WizardStep.entries[step].section()

    /** Шаг внутри раздела, с нуля. */
    val stepInSection: Int get() = section?.steps?.indexOf(WizardStep.entries[step]) ?: 0

    /**
     * Что сказать человеку про сохранение черновика: причина, по которой он не записан или не прочитан.
     * Показывается строкой внизу мастера и ввод не прерывает.
     */
    var problem: String? by mutableStateOf(null)
        private set

    /** Черновик прочитан из файла: на первом экране есть что продолжать, и видна кнопка «Продолжить». */
    var restored: Boolean by mutableStateOf(false)
        private set

    /**
     * Подключить хранилище и прочитать черновик. Вызывается на входе в приложение, до первого экрана:
     * состояние мастера должно восстановиться раньше, чем человек нажмёт «Продолжить».
     *
     * [stamp] возвращает время последней правки. Часы читаются только на входе приложения: в общем коде
     * времени нет, поэтому без него в файл пишется пустая строка.
     */
    fun bind(store: DraftStore, slot: DraftSlot = DraftSlot.OWN, stamp: () -> String = { "" }) {
        this.store = store
        this.slot = slot
        this.stamp = stamp
        when (val loaded = store.load(slot)) {
            is DraftLoad.Ok -> {
                draft = loaded.draft
                step = stepOfPlace(loaded.place)
                restored = true
                problem = null
            }
            DraftLoad.Empty -> {
                draft = WizardDraft()
                step = 0
                restored = false
                problem = null
            }
            is DraftLoad.Failed -> {
                // Битый файл не стираем: он остаётся копией, а мастер начинается с первого шага.
                draft = WizardDraft()
                step = 0
                restored = false
                problem = "Черновик не прочитан: начнём с первого шага."
            }
        }
    }

    fun change(block: (WizardDraft) -> WizardDraft) {
        draft = block(draft)
        persist()
    }

    fun go(to: Int) {
        step = to.coerceIn(0, WizardStep.entries.size - 1)
        persist()
    }

    fun next() = go(step + 1)

    fun back() = go(step - 1)

    /** «Пропустить» закрывает раздел целиком: человек попадает на первый шаг следующего раздела. */
    fun skipSection() = go(skipTarget(WizardStep.entries[step]).ordinal)

    /** После «Открыть» черновик чистый: следующий первый запуск начинается с начала. */
    fun reset() {
        draft = WizardDraft()
        step = 0
        restored = false
        problem = store.clear(slot)
    }

    /** Запись после каждой правки и каждого шага. Причина ошибки остаётся видимой, ввод продолжается. */
    private fun persist() {
        val reason = store.save(slot, placeOf(step), draft, stamp())
        problem = if (reason == null) {
            null
        } else {
            "Не сохранено: $reason. Всё введённое осталось в мастере, «Открыть» можно нажать ещё раз."
        }
        if (reason == null) restored = true
    }
}

// ---------------------------------------------------------------------------------------------
// Правки черновика: одна строка списка меняется по номеру, остальные остаются как были
// ---------------------------------------------------------------------------------------------

/**
 * Деньги на начало по остаткам счетов: накопления не входят, с них только переводы.
 *
 * Слова владельца 09.12 (`B-397`): подтверждённый остаток нового счёта сам попадает
 * в общую сумму денег на счетах, отдельной ручной правки поля не нужно.
 */
fun accountsMoney(accounts: List<DraftAccount>): Kop =
    Kop(accounts.filter { !it.savings }.sumOf { parseKop(it.balance).v })

fun WizardDraft.withAccount(index: Int, block: (DraftAccount) -> DraftAccount): WizardDraft =
    copy(accounts = accounts.mapIndexed { i, a -> if (i == index) block(a) else a })

fun WizardDraft.withoutAccount(index: Int): WizardDraft =
    copy(accounts = accounts.filterIndexed { i, _ -> i != index })

fun WizardDraft.withJob(index: Int, block: (DraftJob) -> DraftJob): WizardDraft =
    copy(jobs = jobs.mapIndexed { i, j -> if (i == index) block(j) else j })

fun WizardDraft.withoutJob(index: Int): WizardDraft = copy(jobs = jobs.filterIndexed { i, _ -> i != index })

fun WizardDraft.withIncome(index: Int, block: (DraftIncome) -> DraftIncome): WizardDraft =
    copy(incomes = incomes.mapIndexed { i, s -> if (i == index) block(s) else s })

fun WizardDraft.withoutIncome(index: Int): WizardDraft =
    copy(incomes = incomes.filterIndexed { i, _ -> i != index })

fun WizardDraft.withWithholding(index: Int, block: (DraftWithholding) -> DraftWithholding): WizardDraft =
    copy(withholdings = withholdings.mapIndexed { i, w -> if (i == index) block(w) else w })

fun WizardDraft.withoutWithholding(index: Int): WizardDraft =
    copy(withholdings = withholdings.filterIndexed { i, _ -> i != index })

fun WizardDraft.withLoan(index: Int, block: (DraftLoan) -> DraftLoan): WizardDraft =
    copy(loans = loans.mapIndexed { i, l -> if (i == index) block(l) else l })

fun WizardDraft.withoutLoan(index: Int): WizardDraft = copy(loans = loans.filterIndexed { i, _ -> i != index })

// ---------------------------------------------------------------------------------------------
// Словарь видов: одно и то же слово на плитке, в подписи и в названии по умолчанию
// ---------------------------------------------------------------------------------------------

/** Название вида дохода словами. Подпись живёт в модели ([IncomeKind.label]), чтобы второе имя не разошлось с первым. */
fun incomeKindTitle(kind: IncomeKind): String = kind.label

/** Название вида удержания словами. */
fun withholdKindTitle(kind: WithholdKind): String = when (kind) {
    WithholdKind.ALIMONY -> "Алименты"
    WithholdKind.WRIT -> "Исполнительный лист"
    WithholdKind.UNION -> "Профсоюзные взносы"
    WithholdKind.LOAN -> "Заём или ущерб"
    WithholdKind.VOLUNTARY -> "Добровольные"
}

/** Название режима работы словами. */
fun workModeTitle(mode: WorkMode): String = when (mode) {
    WorkMode.FIVE -> "Пятидневка"
    WorkMode.SIX -> "Шестидневка"
    WorkMode.SHIFT -> "Сменный"
    WorkMode.WATCH -> "Вахта"
}

// ---------------------------------------------------------------------------------------------
// Разбор чисел: без Double, деньги в копейках
// ---------------------------------------------------------------------------------------------

/** Потолок ввода: сто миллиардов рублей. Дальше копейки уже не нужны человеку. */
private const val MAX_RUBLES = 99_999_999_999L

/**
 * «196 369,44» → копейки. Рубли и копейки разбираются по отдельности как целые, поэтому
 * копейка не теряется и не появляется лишняя. Пустое поле даёт ноль: мастер ничего не требует, кроме суммы.
 */
fun parseKop(text: String): Kop {
    val cleaned = text.filter { it.isDigit() || it == ',' || it == '.' || it == '-' }
    val negative = cleaned.startsWith('-')
    val parts = cleaned.removePrefix("-").replace(',', '.').split('.')
    val rubles = (parts.getOrNull(0)?.toLongOrNull() ?: 0L).coerceIn(0L, MAX_RUBLES)
    val kop = parts.getOrNull(1)?.take(2)?.padEnd(2, '0')?.toLongOrNull() ?: 0L
    val value = rubles * 100 + kop
    return Kop(if (negative) -value else value)
}

/** «19,9» → 1990 базисных пунктов: проценты вводятся как привычно, а хранятся в сотых долях процента. */
fun parseBp(text: String): Bp {
    val cleaned = text.filter { it.isDigit() || it == ',' || it == '.' }.replace(',', '.')
    if (cleaned.isEmpty()) return Bp(0)
    val parts = cleaned.split('.')
    val whole = (parts.getOrNull(0)?.toIntOrNull() ?: 0).coerceIn(0, 1000)
    val frac = parts.getOrNull(1)?.take(2)?.padEnd(2, '0')?.toIntOrNull() ?: 0
    return Bp(whole * 100 + frac)
}

/** День месяца: пусто или неверно значит «как обычно». Ошибкой это не считается. */
fun parseDay(text: String, fallback: Int): Int {
    val n = text.filter { it.isDigit() }.take(2).toIntOrNull() ?: return fallback
    return if (n in 1..31) n else fallback
}

/** Целое из поля: месяцы льготы, дни цикла. Значение прижимается к тому, что примет модель. */
fun parseCount(text: String, fallback: Int, range: IntRange): Int {
    val n = text.filter { it.isDigit() }.take(4).toIntOrNull() ?: return fallback
    return if (n in range) n else fallback
}

/** Дата из поля, или null, если текст не похож на дату. */
fun parseDateOrNull(text: String): Date? {
    val t = text.trim()
    if (t.isEmpty()) return null
    val dotted = t.contains('.')
    val parts = t.replace('/', '.').split(if (dotted) '.' else '-')
    if (parts.size != 3) return null
    val year = parts[if (dotted) 2 else 0].toIntOrNull() ?: return null
    val month = parts[1].toIntOrNull() ?: return null
    val day = parts[if (dotted) 0 else 2].toIntOrNull() ?: return null
    val full = if (year in 0..99) 2000 + year else year
    return runCatching { Date(full, month, day) }.getOrNull()
}

/** «21.11.2026», «21.11.26» или «2026-11-21». Непонятный текст значит «дата по умолчанию». */
fun parseDate(text: String, fallback: Date): Date = parseDateOrNull(text) ?: fallback

/** Дата в поле ввода: «21.11.2026». */
fun dateText(d: Date): String =
    "${d.d.toString().padStart(2, '0')}.${d.m.toString().padStart(2, '0')}.${d.y}"

/** Дата словами: «21 ноября 2026». В интерфейсе не должно быть «2026-11-21». */
fun dateWords(d: Date): String = "${d.d} ${monthWord(d.m)} ${d.y}"

/** Месяц словами в родительном падеже: «21 ноября». */
fun monthWord(m: Int): String = listOf(
    "января", "февраля", "марта", "апреля", "мая", "июня",
    "июля", "августа", "сентября", "октября", "ноября", "декабря",
)[(m - 1).coerceIn(0, 11)]

// ---------------------------------------------------------------------------------------------
// Проверки словами: то, что человек читает под полем. Запрет один, остальное предупреждения
// ---------------------------------------------------------------------------------------------

/**
 * Проверка подработки. null значит «всё в порядке».
 *
 * Пустая сумма ошибкой не считается: строка без суммы в план просто не идёт. Ошибка это выбор,
 * который нельзя посчитать: нулевая сумма, день вне месяца, ставка больше ста процентов,
 * отмеченный диапазон без одной из границ, «Своя» оценка без числа, «от» больше «до».
 */
fun DraftIncome.problem(): String? {
    val dayValue = day.trim().toIntOrNull()
    val upper = if (range && amountTo.isNotBlank()) parseKop(amountTo) else null
    return when {
        amount.isNotBlank() && parseKop(amount).v <= 0L ->
            "Сумма дохода больше нуля: иначе строке нечего дать плану."
        day.isNotBlank() && (dayValue == null || dayValue !in 1..31) ->
            "День от 1 до 31."
        range && amountTo.isBlank() ->
            "Сумма бывает разной: нужны оба числа, от и до."
        range && estimate == IncomeEstimate.OWN && ownAmount.isBlank() ->
            "Своя оценка: введите сумму, которая придёт в этом месяце."
        upper != null && upper < parseKop(amount) ->
            "Сумма от больше суммы до: поменяйте числа местами."
        tax.isNotBlank() && parseBp(tax).v > 10_000 ->
            "Ставка налога от 0 до 100 процентов."
        else -> null
    }
}

/**
 * Диапазон заполнен целиком: обе границы и своя сумма, когда выбрана она. Так требует спецификация
 * шага 7: при отметке «Сумма бывает разной» нужны «от» и «до», при оценке «Своя» нужно число.
 * Выключенный диапазон доволен одной суммой.
 */
fun DraftIncome.rangeComplete(): Boolean =
    !range || (amountTo.isNotBlank() && (estimate != IncomeEstimate.OWN || ownAmount.isNotBlank()))

/**
 * Сумма, которую карточка подработки обещает плану, или null, если числа ещё нет, диапазон неполон
 * или перевёрнут. Считает тот же [incomePlanAmount], что и лист «Данных», а он зовёт `plannedIncome`:
 * второго счёта на экране нет. Неполная строка в профиль не идёт, поэтому и числа для плана у неё нет.
 */
fun DraftIncome.plannedAmount(): Kop? {
    if (!rangeComplete()) return null
    return incomePlanAmount(
        amount = amount,
        amountTo = if (range) amountTo else "",
        estimate = estimate,
        own = if (range) ownAmount else "",
    )
}

/**
 * Проверка удержания. Две ошибки, обе не пускают строку в профиль: удержание без доли и без суммы
 * посчитать нельзя, а дата «по» раньше «с» не даёт ни одного дня действия.
 */
fun DraftWithholding.problem(start: Date): String? {
    val touched = name.isNotBlank() || share.isNotBlank() || amount.isNotBlank() ||
        payee.isNotBlank() || from.isNotBlank() || until.isNotBlank()
    if (!touched) return null
    val fromDate = parseDate(from, start)
    val untilDate = parseDateOrNull(until)
    return when {
        parseBp(share).v <= 0 && parseKop(amount).v <= 0L ->
            "Удержание без доли и без суммы не сохраняется: заполните долю в процентах или твёрдую сумму."
        untilDate != null && untilDate < fromDate ->
            "Дата окончания раньше начала удержания: поставьте день после " + dateWords(fromDate) + "."
        else -> null
    }
}

/**
 * Предупреждение, а не запрет: по закону удержать можно не больше половины выплаты, остаток переносится.
 * Доля больше половины выплаты значит, что выплата уменьшится ровно вдвое, а долг останется.
 */
fun DraftWithholding.warning(): String? =
    if (parseBp(share).v > 5_000) {
        "Доля больше половины выплаты: удержать можно не больше половины, остаток перенесётся."
    } else {
        null
    }

// ---------------------------------------------------------------------------------------------
// Из черновика в профиль
// ---------------------------------------------------------------------------------------------

/** Точка отсчёта: пустое поле значит сегодня, и это не ошибка. */
fun WizardDraft.startOn(today: Date): Date = parseDate(startDate, today)

/**
 * Итог черновика. Профиль создаётся целиком, но применяется только по «Открыть»: до этого он существует
 * лишь в памяти мастера и рабочие данные не трогает.
 */
fun WizardDraft.summary(today: Date): WizardSummary {
    val start = startOn(today)
    val entered = accounts.mapIndexedNotNull { i, a -> a.toAccount(i) }
    // Слова владельца 04.12: «Без счёта» больше нет, вместо него счёт «Наличные»; он создаётся
    // автоматически и не удаляется. Нулевой остаток денег не меняет.
    val accs = if (entered.any { it.kind == Account.Kind.CASH }) {
        entered
    } else {
        entered + Account(
            id = AccountId("acc-cash"),
            name = "Наличные",
            kind = Account.Kind.CASH,
            balance = Kop(0),
        )
    }
    // Накопления не участвуют в жизни (решение владельца 22.11): в стартовые деньги идут только счета
    // без галочки накоплений.
    val freeAccounts = accs.filter { !it.savings }
    val byAccounts = Kop(freeAccounts.sumOf { it.balance.v })
    // Пустой остаток значит «ещё не ввёл», а не «ноль»: тогда деньги остаются общей суммой с первого шага.
    // Остаток на счёте с галочкой не делает деньги «введёнными»: накопления в жизнь не входят.
    val balancesEntered = freeAccounts.any { it.balance.v != 0L }
    val fromAccounts = accs.isNotEmpty() && balancesEntered
    val money = if (fromAccounts) byAccounts else parseKop(this.money)
    val cashId = accs.first { it.kind == Account.Kind.CASH }.id
    val profile = Profile(
        startDate = start,
        startMoney = money,
        accounts = accs,
        // Слова владельца 04.12: у дохода и кредита есть счёт. Если человек его не выбрал,
        // это «Наличные», а не пустая ссылка.
        jobs = jobs.mapIndexedNotNull { i, j ->
            j.toJob(i, start, absences.filter { it.jobAt == i })?.let { if (it.account == null) it.copy(account = cashId) else it }
        },
        incomes = incomes.mapIndexedNotNull { i, s -> s.toIncome(i, start, accounts) },
        withholdings = withholdings.mapIndexedNotNull { i, w -> w.toWithholding(i, start) },
        bills = bills.mapIndexedNotNull { i, b -> b.toBill(i) },
        // Правки производственного календаря: праздник региона или перенос действует на все работы.
        calendarEdits = calendarEdits.mapNotNull { it.toEdit() },
        loans = loans.mapIndexedNotNull { i, l -> l.toLoan(i, start)?.let { if (it.account == null) it.copy(account = cashId) else it } },
        // Тема из вопроса на итоге (`B-142`): до ответа на итоге человек видел тему по умолчанию.
        theme = theme,
        // Новый профиль начинает с пустых блоков «Целей» (слова владельца 02.12, `B-261`):
        // человек сам решает, что у него есть, и включает это чек-боксом.
        goalBlocks = emptyList(),
    )
    return WizardSummary(
        profile = profile,
        moneyFromAccounts = fromAccounts,
        loansWithoutPayment = loans.count { parseKop(it.balance).v > 0L && parseKop(it.payment).v == 0L },
    )
}

/** Профиль для «Открыть». Тот же итог, что показан на проверке. */
fun WizardDraft.toProfile(today: Date): Profile = summary(today).profile

/**
 * Месяцы листков работы: от начала заданного оклада и до полугода назад и вперёд (`B-317`).
 *
 * Слова владельца 05.12: «расчётные листы формировались на все месяца с начала заданного периода
 * оклада и вперёд хотя бы на 6 месяцев (и на до 6 месяцев назад), чтобы можно было сверить
 * с уже полученными расчётными листами». Отсюда нижняя граница это начало оклада, а верхняя
 * не меньше шести месяцев вперёд от сегодня.
 */
fun payslipMonths(job: Job, asOf: Date): List<YearMonth> {
    val termStart = job.terms.minOfOrNull { it.from } ?: asOf
    var back = asOf.ym
    repeat(6) { back = back.prev() }
    var forward = asOf.ym
    repeat(6) { forward = forward.next() }
    val first = minOf(termStart.ym, back)
    val last = maxOf(termStart.ym, forward)
    val out = ArrayList<YearMonth>()
    var ym = first
    while (ym <= last) {
        out += ym
        ym = ym.next()
    }
    return out
}

/** Подпись месяца в ряду листков: «дек 2026». Год нужен: оклад бывает на годы назад. */
fun payslipMonthLabel(ym: YearMonth): String =
    com.wolfpaw.consigliere.ui.screens.money.monthTitle(ym.m).take(3) + " " + ym.y

private fun DraftAccount.toAccount(index: Int): Account? {
    val card = kind == Account.Kind.CREDIT_CARD
    val bal = parseKop(balance)
    val lim = if (card) parseKop(limit) else Kop(0)
    val debtKop = if (card) Kop(parseKop(debt).v.coerceAtLeast(0L)) else Kop(0)
    if (name.isBlank() && bal.v == 0L && lim.v == 0L && debtKop.v == 0L) return null
    val title = name.trim().ifBlank { if (card) "Карта ${index + 1}" else "Счёт ${index + 1}" }
    return Account(
        id = AccountId("acc-${index + 1}"),
        name = title,
        kind = kind,
        balance = bal,
        savings = savings,
        debt = debtKop,
        limit = lim,
        // Проценты на остаток: то, что человек ввёл в мастере (решение владельца 01.12, `B-92`).
        rateBp = parseBp(interest),
        card = if (card) cardTerms() else null,
    )
}

/**
 * Условия карты. Карта без единого условия и без долга остаётся простым счётом: льготу считать не из чего.
 * Дни выписки и платежа всегда попадают в месяц, иначе модель не примет условия.
 */
private fun DraftAccount.cardTerms(): CardTerms? {
    val entered = rate.isNotBlank() || grace.isNotBlank() || minPct.isNotBlank() ||
        minFixed.isNotBlank() || statementDay.isNotBlank() || minDay.isNotBlank()
    if (!entered && parseKop(debt).v <= 0L) return null
    return CardTerms(
        mode = GraceMode.MONTHS,
        grace = parseCount(grace, 0, 0..600),
        statementDay = parseDay(statementDay, 1),
        rateBp = parseBp(rate),
        minPctBp = parseBp(minPct),
        minFixed = parseKop(minFixed),
        minDay = parseDay(minDay, 25),
    )
}

/** Дни отсутствия из отметки: пустой конец значит один день, конец раньше начала это ошибка разбора. */
internal fun DraftAbsence.daysOf(): Pair<Date, Date>? {
    val a = parseDateOrNull(from) ?: return null
    val b = parseDateOrNull(to) ?: a
    return if (b < a) null else a to b
}

/**
 * Сверхурочные часы из отметки (ответ владельца 05.12, `B-320`): день и часы.
 *
 * Часы это длительность, а не деньги, поэтому разбор через `Double` здесь допустим: в расчёт
 * они идут целыми минутами, а деньги считает `overtimePay` в копейках. Больше 24 часов в день
 * не бывает, мусор в поле в листок не идёт.
 */
internal fun DraftAbsence.overtimeOf(): Overtime? {
    val d = parseDateOrNull(from) ?: return null
    val minutes = parseHoursMinutes(hours) ?: return null
    if (minutes <= 0 || minutes > 24 * 60) return null
    return Overtime(d, minutes)
}

/** «2», «2,5», «1.5» в минуты; мусор и минус дают null. */
internal fun parseHoursMinutes(text: String): Int? {
    val t = text.trim().replace(',', '.').replace(" ", "")
    if (t.isEmpty() || t.startsWith("-")) return null
    val value = t.toDoubleOrNull() ?: return null
    if (value <= 0.0 || value > 24.0) return null
    return kotlin.math.round(value * 60).toInt()
}

/** Правка производственного календаря из черновика; дату не разобрать значит правки нет. */
internal fun DraftCalendarEdit.toEdit(): CalendarEdit? {
    val d = parseDateOrNull(date) ?: return null
    return CalendarEdit(d, working)
}

/**
 * Работа в выходной из отметки (ст. 153 ТК): двойная оплата или одинарная с днём отгула.
 * У варианта с отгулом день отгула обязателен: без него это не отгул, а потерянная дата.
 */
internal fun DraftAbsence.weekendOf(): WeekendWork? {
    val d = parseDateOrNull(from) ?: return null
    return when (kind) {
        DraftDayKind.WEEKEND_DOUBLE -> WeekendWork(d, WeekendPay.DOUBLE)
        DraftDayKind.WEEKEND_DAYOFF -> {
            val off = parseDateOrNull(dayOff) ?: return null
            WeekendWork(d, WeekendPay.DAY_OFF, off)
        }
        else -> null
    }
}

private fun DraftJob.toJob(index: Int, from: Date, absences: List<DraftAbsence>): Job? {
    val salaryKop = parseKop(salary)
    val districtBp = parseBp(district)
    val northBp = parseBp(north)
    val cycleOnDays = parseCount(cycleOn, 0, 0..30)
    val cycleOffDays = parseCount(cycleOff, 0, 0..30)
    val byCycle = mode == WorkMode.SHIFT || mode == WorkMode.WATCH
    if (name.isBlank() && salaryKop.v == 0L && districtBp.v == 0 && northBp.v == 0) return null
    // Дата начала оклада: пустое поле значит точки отсчёта, как было до этого поля.
    val jobStart = parseDate(startFrom, from)
    return Job(
        id = JobId("job-${index + 1}"),
        name = name.trim().ifBlank { "Работа ${index + 1}" },
        terms = listOf(
            JobTerms(
                from = jobStart,
                salary = salaryKop,
                districtBp = districtBp,
                northBp = northBp,
                advanceDay = parseDay(advanceDay, 25),
                salaryDay = parseDay(salaryDay, 10),
                bonuses = bonusTerms(),
            ),
        ),
        startedAt = jobStart,
        mode = mode,
        cycle = if (byCycle && cycleOnDays > 0 && cycleOffDays > 0) {
            Cycle(on = cycleOnDays, off = cycleOffDays, start = jobStart)
        } else {
            Cycle()
        },
        // Личный календарь работы из мастера (слова владельца 05.12, `B-318`). Неразобранные
        // и перевёрнутые даты в профиль не идут: строка остаётся в черновике с причиной.
        vacations = absences.filter { it.kind == DraftDayKind.VACATION }.mapNotNull { it.daysOf() }
            .map { (a, b) -> Vacation(a, b) },
        sick = absences.filter { it.kind == DraftDayKind.SICK }.mapNotNull { it.daysOf() }
            .map { (a, b) -> SickLeave(a, b) },
        unpaid = absences.filter { it.kind == DraftDayKind.UNPAID }.mapNotNull { it.daysOf() }
            .map { (a, b) -> UnpaidLeave(a, b) },
        weekendWork = absences.filter { it.kind == DraftDayKind.WEEKEND_DOUBLE || it.kind == DraftDayKind.WEEKEND_DAYOFF }
            .mapNotNull { it.weekendOf() },
        overtime = absences.filter { it.kind == DraftDayKind.OVERTIME }.mapNotNull { it.overtimeOf() },
    )
}

/**
 * Премия работы: ставка в процентах от оклада и её периодичность.
 *
 * Ноль значит «премий нет», и список пустой. Квартальная платится в марте, июне, сентябре и декабре,
 * годовая в выбранном месяце (по умолчанию декабрь). Слова владельца 04.12: премия бывает не только месячной.
 */
private fun DraftJob.bonusTerms(): List<Bonus> {
    val bp = parseBp(bonus)
    if (bp.v <= 0) return emptyList()
    val months = when (bonusPeriod) {
        DraftBonusPeriod.MONTHLY -> emptySet()
        DraftBonusPeriod.QUARTERLY -> setOf(3, 6, 9, 12)
        DraftBonusPeriod.YEARLY -> setOf((bonusMonth.trim().toIntOrNull() ?: 12).coerceIn(1, 12))
    }
    return listOf(Bonus(name = "Премия", bp = bp, guaranteed = bonusGuaranteed, months = months))
}

private fun DraftIncome.toIncome(index: Int, from: Date, accounts: List<DraftAccount>): IncomeSource? {
    val amountKop = parseKop(amount)
    // Строка без суммы дохода не даёт: держать её в профиле незачем, а в плане она станет нулём.
    if (amountKop.v <= 0L) return null
    val dayNumber = day.trim().toIntOrNull()
    if (dayNumber != null && dayNumber !in 1..31) return null
    // Неполный диапазон в профиль не идёт: спецификация шага 7 требует обе границы, а при оценке
    // «Своя» ещё и число. Строка остаётся в черновике с красной причиной, но план не меняет.
    if (!rangeComplete()) return null
    val upperKop = if (range) parseKop(amountTo) else null
    // Перевёрнутый диапазон посчитать нельзя: строка остаётся в черновике, но в профиль не идёт.
    if (upperKop != null && upperKop < amountKop) return null
    val ownKop = if (upperKop != null && ownAmount.isNotBlank()) parseKop(ownAmount) else null
    val dayValue = parseDay(day, 27)
    val account = accounts.getOrNull(accountAt)?.let { draft ->
        if (draft.toAccount(accountAt) != null) AccountId("acc-${accountAt + 1}") else null
    } ?: accounts.indexOfFirst { it.kind == Account.Kind.CASH }.let { cashAt ->
        // Счёта не выбрали: доход идёт на «Наличные», а не в пустоту. Если такого счёта в черновике
        // нет, итог добавит его сам с номером acc-cash.
        if (cashAt >= 0) AccountId("acc-${cashAt + 1}") else AccountId("acc-cash")
    }
    return IncomeSource(
        id = IncomeId("income-${index + 1}"),
        kind = kind,
        name = name.trim().ifBlank { incomeKindTitle(kind) },
        from = from,
        amount = amountKop,
        amountTo = upperKop,
        estimate = estimate,
        ownAmount = ownKop,
        day = dayValue,
        taxBp = Bp(parseBp(tax).v.coerceIn(0, 10_000)),
        account = account,
    )
}

private fun DraftWithholding.toWithholding(index: Int, from: Date): Withholding? {
    val shareBp = parseBp(share)
    val amountKop = parseKop(amount)
    // Удержание без доли и без суммы модель не принимает: из чего удерживать, непонятно.
    if (shareBp.v <= 0 && amountKop.v <= 0L) return null
    val start = parseDate(this.from, from)
    val end = parseDateOrNull(until)
    if (end != null && end < start) return null
    return Withholding(
        id = WithholdId("withhold-${index + 1}"),
        name = name.trim().ifBlank { withholdKindTitle(kind) },
        kind = kind,
        from = start,
        until = end,
        shareBp = shareBp,
        amount = amountKop,
        payee = payee.trim(),
    )
}

private fun DraftBill.toBill(index: Int): Bill? {
    val amountKop = parseKop(amount)
    if (name.isBlank() && amountKop.v == 0L) return null
    return Bill(
        id = BillId("bill-${index + 1}"),
        name = name.trim().ifBlank { "Платёж ${index + 1}" },
        amount = amountKop,
        day = parseDay(day, 10),
    )
}

private fun DraftLoan.toLoan(index: Int, start: Date): Loan? {
    val id = LoanId("loan-${index + 1}")
    val title = name.trim().ifBlank { "Кредит ${index + 1}" }
    val dayOfMonth = parseDay(day, 25)
    val rateBp = parseBp(rate)
    return when (mode) {
        DraftLoanMode.PAYMENT -> {
            val balanceKop = parseKop(balance)
            val paymentKop = if (kind == PaymentKind.DIFFERENTIATED) Kop(0) else parseKop(payment)
            val term = if (kind == PaymentKind.DIFFERENTIATED) {
                termMonths.trim().toIntOrNull()?.coerceIn(1, 600) ?: 0
            } else {
                0
            }
            if (name.isBlank() && balanceKop.v == 0L && paymentKop.v == 0L) return null
            // Без остатка платить нечего, без платежа или срока график не построить.
            if (balanceKop.v <= 0L) return null
            if (kind == PaymentKind.ANNUITY && paymentKop.v <= 0L) return null
            if (kind == PaymentKind.DIFFERENTIATED && term < 1) return null
            Loan(
                id = id,
                name = title,
                balance = balanceKop,
                rateBp = rateBp,
                payment = paymentKop,
                day = dayOfMonth,
                kind = kind,
                termMonths = term,
                amount = parseKop(amount).takeIf { it.v > 0L } ?: Kop(0),
                issuedOn = parseDateOrNull(issuedOn),
            )
        }
        DraftLoanMode.TERM -> {
            val amountKop = parseKop(amount)
            val term = termMonths.trim().toIntOrNull()?.coerceIn(1, 600) ?: 0
            if (amountKop.v <= 0L || term < 1) return null
            val issued = parseDate(issuedOn, start)
            val paymentKop = if (kind == PaymentKind.ANNUITY) {
                annuityPayment(amountKop, rateBp, term)
            } else {
                Kop(0)
            }
            val base = issuedLoan(
                id = id,
                name = title,
                amount = amountKop,
                issuedOn = issued,
                rateBp = rateBp,
                day = dayOfMonth,
                payment = paymentKop,
                planStart = start.ym,
            )
            // Если кредит выдан раньше начала плана, срок к началу плана уже короче.
            // Остаток пересчитан графиком от выдачи, поэтому дифференцированному нужен остаток срока.
            val elapsed = (start.y * 12 + start.m) - (issued.y * 12 + issued.m)
            val left = (term - elapsed.coerceAtLeast(0)).coerceAtLeast(1)
            val settled = base.copy(
                kind = kind,
                termMonths = if (kind == PaymentKind.DIFFERENTIATED) left else 0,
                payment = paymentKop,
                issuedOn = issued,
                amount = amountKop,
            )
            if (settled.balance.v <= 0L) null else settled
        }
    }
}
