package ru.vitaly.budget.data

import kotlinx.serialization.Serializable

/** Все суммы — в рублях (Long). Даты — строки ISO "yyyy-MM-dd", месяцы — "yyyy-MM". */

@Serializable
data class Account(
    val id: String,
    val name: String,
    val bank: String = "",
    val kind: AccountKind = AccountKind.CARD,
    val color: Int = 0,
    val ratePct: Double = 0.0,
    /** код валюты: RUB, USD, EUR, CNY… */
    val currency: String = "RUB",
    /** true — деньги этого счёта участвуют в бюджете («на жизнь», платежи). false — накопления, вне бюджета. */
    val inBudget: Boolean = true,
)

@Serializable
enum class AccountKind { CARD, SAVINGS, DEPOSIT, CASH, INVEST }

/** Фактические остатки на дату (конец дня). cardDebt — долг по кредитным картам (id долга -> сумма). */
@Serializable
data class Snapshot(
    val date: String,
    val balances: Map<String, Long>,
    val cardDebts: Map<String, Long> = emptyMap(),
    /** когда введены (мс): траты того же дня, записанные позже, в остатки ещё не вошли */
    val created: Long = 0,
    val id: String = "",
)

/** С месяца from ставка становится ratePct; payment > 0 — новый платёж (иначе пересчитывается на оставшийся срок). */
@Serializable
data class RateChange(val from: String, val ratePct: Double, val payment: Long = 0)

@Serializable
enum class LoanKind { CREDIT, MORTGAGE, CARD, FRIEND }

@Serializable
enum class ReduceMode { PAYMENT, TERM }

@Serializable
enum class PayType { ANNUITY, DIFF }

@Serializable
data class Loan(
    val id: String,
    val name: String,
    val kind: LoanKind = LoanKind.CREDIT,
    val balance: Long,
    val ratePct: Double,
    val payment: Long,
    val day: Int,
    val accountId: String = "",
    val strategyId: String? = null,
    val priority: Int = 0,
    val reduce: ReduceMode = ReduceMode.PAYMENT,
    val note: String = "",
    /** кредитка: начало льготного периода (дата первой покупки / выписки), его длина в днях */
    val graceStart: String? = null,
    val graceDays: Int = 0,
    /** кредитка: обязательный платёж, % от долга (плюс начисленные проценты) */
    val minPct: Double = 3.0,
    /** кредитка: при нарушении льготного периода проценты начисляются за весь льготный период */
    val retroInterest: Boolean = true,
    /** кредитка: лимит */
    val limit: Long = 0,
    /** изменения ставки и/или платежа с месяца */
    val changes: List<RateChange> = emptyList(),
    /** пропущенные платежи (кредитные каникулы, отсрочка): месяцы yyyy-MM */
    val skips: List<String> = emptyList(),
    /** будущий кредит: дата получения (yyyy-MM-dd); balance — сумма кредита */
    val startDate: String? = null,
    /** будущий кредит: деньги поступят на счёт accountId */
    val receiveToAccount: Boolean = true,
    /** тип платежа: аннуитет или дифференцированный (тогда payment — погашение основного долга в месяц) */
    val payType: PayType = PayType.ANNUITY,
    /** проценты по дням (остаток × ставка × дней / дней в году), как считают банки; иначе ставка/12 */
    val dailyInterest: Boolean = true,
    /** минимальная сумма частичной досрочки; меньшие суммы копятся до этой */
    val minPrepay: Long = 0,
    /** дата, на которую введён остаток долга (yyyy-MM-dd, конец дня); null — на начало учёта */
    val balanceDate: String? = null,
    /** день месяца для досрочки; 0 — в день платежа */
    val prepayDay: Int = 0,
) {
    val isFuture: Boolean get() = startDate != null
    /** остаток, приведённый к началу месяца start (до платежа этого месяца) */
    fun balanceAt(start: java.time.YearMonth): Long {
        val d = balanceDate?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() } ?: return balance
        if (startDate != null || balance <= 0) return balance
        val dm = java.time.YearMonth.from(d)
        // первый ещё не сделанный платёж
        val first = if (d.dayOfMonth >= day.coerceAtMost(dm.lengthOfMonth())) dm.plusMonths(1) else dm
        var b = balance.toDouble()
        val r = ratePct / 1200.0
        val diffPay = payType == PayType.DIFF
        var ym = first
        while (ym.isAfter(start)) { ym = ym.minusMonths(1); b = if (diffPay) b + payment else (b + payment) / (1 + r) }
        while (ym.isBefore(start)) { b = if (diffPay) b - payment else b * (1 + r) - payment; ym = ym.plusMonths(1); if (b <= 0) return 0 }
        return Math.round(b)
    }
    /** название со ставкой: «ВТБ 29%» */
    /** ставка сейчас — с учётом изменений */
    val rateNow: Double get() {
        val now = java.time.YearMonth.now().toString()
        return changes.filter { it.from <= now }.maxByOrNull { it.from }?.ratePct ?: ratePct
    }
    val title: String get() = if (kind == LoanKind.FRIEND || rateNow == 0.0) name else "$name ${fmtRate(rateNow)}%"
}

fun fmtRate(v: Double): String {
    val t = String.format(java.util.Locale.US, "%.2f", v).trimEnd('0').trimEnd('.')
    return t.replace('.', ',')
}

/** Отложено на цель (подушка, отпуск, ремонт). Деньги лежат на бюджетном счёте, но в «на жизнь» не входят. */
@Serializable
data class Fund(
    val id: String,
    val name: String,
    val emoji: String = "🛟",
    /** цель; 0 — без цели */
    val target: Long = 0,
    /** пополнять каждый месяц (26-го), пока не наберётся цель */
    val monthly: Long = 0,
    val from: String? = null,
    /** к какому месяцу накопить (yyyy-MM); если задан — взнос считается сам */
    val deadline: String? = null,
    val accountId: String = "",
    /** ручные операции: + отложил, − взял */
    val ops: List<FundOp> = emptyList(),
)

@Serializable
data class FundOp(val date: String, val amount: Long, val note: String = "", /** счёт, где лежат эти деньги; пусто — счёт цели */ val accountId: String = "")

@Serializable
data class Strategy(
    val id: String,
    val name: String,
    val emoji: String = "❄",
    val monthly: Long,
    val startMonth: String? = null,
    val snowball: Boolean = true,
    /** день месяца для досрочки (0 — сразу после второй выплаты) */
    val prepayDay: Int = 0,
    /** «снежный ком», уже учтённый в monthly, когда сумму меняли вручную: прибавляется только то, что освободится сверх него */
    val snowBase: Long = 0,
)

/** Разовая досрочка на выбранный кредит в выбранный день (сверх стратегии). */
@Serializable
data class ExtraPrepay(
    val id: String,
    val loanId: String,
    val date: String,
    val amount: Long,
    val reduce: ReduceMode = ReduceMode.PAYMENT,
    val accountId: String = "",
)

@Serializable
data class Bill(
    val id: String,
    val name: String,
    val emoji: String = "🧾",
    val amount: Long,
    val day: Int,
    val accountId: String = "",
    /** месяцы, в которые платится (1..12). Пусто — каждый месяц. */
    val months: List<Int> = emptyList(),
    val variable: Boolean = false,
    /** действует с месяца / по месяц (yyyy-MM), null — без ограничения */
    val from: String? = null,
    val to: String? = null,
    /** регулярный перевод: куда (счёт или кредитка). null — обычный платёж */
    val toId: String? = null,
    /** регулярный перевод на кредитку: весь долг на дату */
    val full: Boolean = false,
)

@Serializable
enum class PlanStatus { PLANNED, DONE, CANCELLED }

@Serializable
data class PlannedItem(
    val id: String,
    val name: String,
    val emoji: String = "🛍",
    val amount: Long,
    val date: String,
    val status: PlanStatus = PlanStatus.PLANNED,
    val fact: Long? = null,
    val accountId: String = "",
    val category: String = "",
    val note: String = "",
    /** если это перевод на кредитку — id долга-карты */
    val payoffLoanId: String? = null,
    /** перевод на кредитку: погасить весь долг на дату (с начисленными процентами) */
    val payoffFull: Boolean = false,
)

@Serializable
data class Purchase(
    val id: String,
    val date: String,
    val name: String,
    val category: String,
    val amount: Long,
    val accountId: String,
    /** устарело: раньше — галочка «уменьшить остаток» */
    val fromBalance: Boolean? = null,
    /** когда записана (мс) */
    val created: Long = 0,
)

/* ---------------- доходы ---------------- */

@Serializable
enum class EventKind(val title: String) { VACATION("🏖 Отпуск"), DAYOFF("🕐 Отгул"), UNPAID("📅 За свой счёт"), SICK("🤒 Больничный") }

/** Отпуск / отгул / за свой счёт. factNet/factDate — если отпускные уже пришли. */
@Serializable
data class WorkEvent(
    val id: String,
    val kind: EventKind,
    val from: String,
    val to: String,
    val factNet: Long? = null,
    val factDate: String? = null,
    val profileId: String = "",
)

@Serializable
data class OkladStep(val from: String, val amount: Long)

/** Зарплата по окладу с северными: аванс за 1–15 число, остаток в следующем месяце. */
@Serializable
data class SalaryProfile(
    val id: String,
    val name: String,
    val oklad: List<OkladStep>,
    val rkPct: Double = 0.0,
    val snPct: Double = 0.0,
    /** средний дневной заработок для отпускных, брутто */
    val avgDaily: Double = 0.0,
    /** налоговая база (оклад + отпускные) с начала года на начало месяца ytdMonth */
    val ytdMonth: String = "",
    val ytdBase: Long = 0,
    val advanceDay: Int = 25,
    val salaryDay: Int = 10,
    val decemberDay: Int = 29,
    val accountId: String = "",
    /** валюта оклада и выплат */
    val currency: String = "RUB",
    /** зарплату за декабрь платят в декабре (до Нового года), а не 10 января */
    val decemberEarly: Boolean = true,
    /** режим работы */
    val schedule: ScheduleKind = ScheduleKind.FIVE_DAY,
    /** оплата: оклад в месяц или ставка в час */
    val hourly: Boolean = false,
    val hourlyRate: Double = 0.0,
    /** сменный график и вахта: рабочих дней подряд / выходных подряд, часов в смене, первый день цикла */
    val shiftOn: Int = 2,
    val shiftOff: Int = 2,
    val shiftHours: Double = 12.0,
    val nightHours: Double = 0.0,
    val nightPct: Double = 20.0,
    val cycleStart: String? = null,
    /** вахта: надбавка за вахтовый метод за каждый день на вахте (без налога) */
    val rotationDaily: Long = 0,
    val bonuses: List<Bonus> = emptyList(),
    /** дней ежегодного оплачиваемого отпуска */
    val vacationDays: Int = 28,
    /** за сколько месяцев считается средний заработок для отпускных (по ТК — 12) */
    val avgMonths: Int = 12,
    /** больничный: за сколько месяцев средний (по закону — 2 года = 24), процент оплаты по стажу, максимум в день */
    val sickMonths: Int = 24,
    val sickPct: Int = 100,
    val sickMaxDaily: Long = 6827,
    /** ежегодная индексация оклада/ставки, % (с месяца indexMonth, после последнего изменения оклада) */
    val indexPct: Double = 0.0,
    val indexMonth: Int = 1,
)

@Serializable
enum class BonusPeriod(val title: String) { MONTHLY("каждый месяц"), QUARTERLY("раз в квартал"), YEARLY("раз в год"), ONCE("разово") }

/** Премия: начисляется за месяц и приходит вместе с зарплатой за этот месяц. */
@Serializable
data class Bonus(
    val id: String,
    val name: String = "Премия",
    val period: BonusPeriod = BonusPeriod.QUARTERLY,
    /** сумма до налога; если задан процент — считается от оклада */
    val amount: Long = 0,
    val pctOfOklad: Double = 0.0,
    /** для годовой — месяц начисления (1..12) */
    val month: Int = 12,
    /** для разовой — месяц yyyy-MM */
    val once: String? = null,
    /** начислять районный и северные на премию */
    val withAllowances: Boolean = true,
)

/** Режимы работы. */
@Serializable
enum class ScheduleKind(val title: String, val hint: String) {
    FIVE_DAY("Пятидневка 5/2", "Пн–Пт, оклад делится на рабочие дни месяца по производственному календарю"),
    SIX_DAY("Шестидневка 6/1", "Пн–Сб, оклад делится на рабочие дни шестидневки"),
    SHIFT("Сменный график", "2/2, 1/3 (сутки через трое), 3/3… Суммированный учёт: оплата за отработанные часы, ночные и праздничные — дороже"),
    ROTATION("Вахта", "15/15, 30/30… Оплата за часы на вахте + надбавка за каждый день вахты"),
}

/** Ступень шкалы налога: ставка действует до суммы upTo с начала года (0 — без ограничения). */
@Serializable
data class TaxBracket(val upTo: Long, val ratePct: Double)

/** Налог с зарплаты. По умолчанию — НДФЛ РФ с 2025 года. */
@Serializable
data class TaxSettings(
    val enabled: Boolean = true,
    val name: String = "НДФЛ",
    /** основная шкала: оклад, отпускные, премии */
    val main: List<TaxBracket> = RF_MAIN,
    /** отдельная шкала для районного коэффициента и северных надбавок; пусто — облагаются по основной */
    val allowance: List<TaxBracket> = RF_NORTH,
    /** удерживать налог с аванса (иначе весь налог — из второй выплаты) */
    val withholdAdvance: Boolean = true,
    /** облагаемый доход с начала года (основная шкала) на начало месяца ytdMonth */
    val ytdMonth: String = "",
    val ytdBase: Long = 0,
) {
    companion object {
        val RF_MAIN = listOf(TaxBracket(2_400_000, 13.0), TaxBracket(5_000_000, 15.0), TaxBracket(20_000_000, 18.0), TaxBracket(50_000_000, 20.0), TaxBracket(0, 22.0))
        val RF_NORTH = listOf(TaxBracket(5_000_000, 13.0), TaxBracket(0, 15.0))
    }
}

/** Другой доход: каждый месяц (day) или разовый (date). Сумма — в валюте currency, на руки. */
@Serializable
data class OtherIncome(
    val id: String,
    val name: String,
    val emoji: String = "💵",
    val amount: Long,
    val currency: String = "RUB",
    val day: Int? = null,
    val date: String? = null,
    val from: String? = null,
    val to: String? = null,
    val accountId: String = "",
    /** сумма плавает: от minAmount до maxAmount; в расчёт идёт по use (0 — минимум, 1 — среднее, 2 — максимум, 3 — своя = amount) */
    val minAmount: Long? = null,
    val maxAmount: Long? = null,
    val use: Int = 1,
    /** месяцы поступления (1..12), пусто — каждый месяц */
    val months: List<Int> = emptyList(),
) {
    val floating: Boolean get() = minAmount != null && maxAmount != null
    /** сумма, которая идёт в расчёт */
    val effective: Long get() = if (!floating) amount else when (use) {
        0 -> minAmount!!
        1 -> (minAmount!! + maxAmount!!) / 2
        2 -> maxAmount!!
        else -> amount
    }
}

/* ---------------- накопления ---------------- */

@Serializable
data class CapitalPlan(
    /** откладывать каждый месяц, ₽ */
    val monthly: Long = 0,
    val from: String? = null,
    /** после закрытия долгов стратегии направлять её деньги в накопления */
    val afterDebts: Boolean = true,
    /** способ откладывать: 0 — не откладывать, 1 — фиксированная сумма, 2 — % от дохода, 3 — % от свободных денег,
     *  4 — деньги кредитов после их закрытия (досрочка + бывшие платежи); −1 — по заполненным полям (старые данные) */
    val saveMode: Int = -1,
    /** откладывать % от дохода месяца */
    val pctIncome: Double = 0.0,
    /** откладывать % от свободных денег месяца (доход − платежи, досрочка, покупки, цели) */
    val pctFree: Double = 0.0,
    /** ожидаемая доходность накоплений, % годовых (для прогноза) */
    val returnPct: Double = 10.0,
    /** подушка — сколько месяцев расходов */
    val cushionMonths: Int = 6,
    /** расходы в месяц для подушки и «жить на проценты»; 0 — считать автоматически */
    val expense: Long = 0,
    /** инфляция, % в год: растут постоянные платежи и расходы в прогнозе капитала */
    val inflationPct: Double = 0.0,
    /** показывать прогноз капитала в сегодняшних деньгах */
    val realMoney: Boolean = false,
    /** проценты по вкладам без налога за год (1 млн × макс. ключевая ставка года); сверх — 13% */
    val taxFreeInterest: Long = 210_000,
)

/** Как считать «на жизнь». */
@Serializable
data class LiveSettings(
    /** на сколько месяцев вперёд смотреть, выравнивая сумму; 0 — до конца плана */
    val horizonMonths: Int = 0,
    /** рост суммы на жизнь, % в год (с января каждого года) */
    val growthPct: Double = 0.0,
    /** своя сумма на жизнь в месяц; 0 — считать автоматически */
    val fixedMonthly: Long = 0,
)

/** Напоминания. */
@Serializable
data class NotifySettings(
    val payments: Boolean = true,
    val income: Boolean = true,
    /** в конце каждого периода — внести остатки */
    val balances: Boolean = true,
    /** час утренних напоминаний и вечернего про остатки */
    val morningHour: Int = 9,
    val eveningHour: Int = 20,
)

/** Перевод между своими счетами. */
@Serializable
data class Transfer(val id: String, val date: String, val from: String, val to: String, val amount: Long, val note: String = "")

@Serializable
data class AppState(
    val version: Int = 10,
    val startMonth: String = "2026-11",
    val accounts: List<Account> = emptyList(),
    val snapshots: List<Snapshot> = emptyList(),
    val loans: List<Loan> = emptyList(),
    val strategies: List<Strategy> = emptyList(),
    val bills: List<Bill> = emptyList(),
    /** "billId|yyyy-MM" -> фактически заплачено */
    val billPaid: Map<String, Long> = emptyMap(),
    val plans: List<PlannedItem> = emptyList(),
    val purchases: List<Purchase> = emptyList(),
    val categories: List<String> = emptyList(),
    /** "strategyId|m|q" -> досрочка в периоде */
    val prepayOverride: Map<String, Long> = emptyMap(),
    /** "strategyId|m" -> id кредита, куда в этом месяце идёт досрочка первой (иначе — по очереди стратегии) */
    val prepayTarget: Map<String, String> = emptyMap(),
    /** "strategyId|m" -> что уменьшает досрочка стратегии в этом месяце (иначе — как в кредите) */
    val prepayMode: Map<String, ReduceMode> = emptyMap(),
    /** разовые досрочки на выбранный кредит */
    val extraPrepays: List<ExtraPrepay> = emptyList(),
    /** "m|q" -> сумма на жизнь в периоде (ручная) */
    val liveOverride: Map<String, Long> = emptyMap(),
    /** для проверки: подменить «сегодня» */
    val fakeToday: String? = null,
    val horizonMonths: Int = 60,
    val salaries: List<SalaryProfile> = emptyList(),
    val events: List<WorkEvent> = emptyList(),
    val otherIncomes: List<OtherIncome> = emptyList(),
    /** нерабочие праздничные дни и рабочие субботы (yyyy-MM-dd); для лет без списка — стандартные праздники */
    val holidays: List<String> = emptyList(),
    val workSaturdays: List<String> = emptyList(),
    /** курс: рублей за 1 единицу валюты */
    val rates: Map<String, Double> = mapOf("RUB" to 1.0),
    val ratesDate: String? = null,
    /** обновлять курсы автоматически (по ЦБ) */
    val ratesAuto: Boolean = true,
    val capital: CapitalPlan = CapitalPlan(),
    val funds: List<Fund> = emptyList(),
    /** 0 — как в системе, 1 — светлая, 2 — тёмная */
    val theme: Int = 0,
    val tax: TaxSettings = TaxSettings(),
    /** валюты, которыми пользуется человек (кроме рубля) */
    val currencies: List<String> = emptyList(),
    /** курсы, заданные вручную (не обновлять по ЦБ) */
    val manualRates: List<String> = emptyList(),
    /** подтверждённые операции: ключ операции -> фактическая сумма */
    val confirmed: Map<String, Long> = emptyMap(),
    /** границы периодов месяца (два дня); пусто — по дням выплат зарплаты */
    val periodDays: List<Int> = emptyList(),
    val transfers: List<Transfer> = emptyList(),
    val notify: NotifySettings = NotifySettings(),
    val live: LiveSettings = LiveSettings(),
    /** уведомления банков: приложение -> счёт, куда записывать траты */
    val bankAccounts: Map<String, String> = emptyMap(),
    /** лимиты трат по категориям в месяц */
    val catLimits: Map<String, Long> = emptyMap(),
    /** мастер первоначальной настройки пройден */
    val onboarded: Boolean = false,
    /** на каком шаге мастера остановились (продолжить с него) */
    val wizardStep: Int = 0,
) {
    /** действующий способ накоплений (с учётом старых данных без явного выбора) */
    val saveModeNow: Int get() = capital.let { cp -> if (cp.saveMode >= 0) cp.saveMode else if (cp.monthly > 0) 1 else if (cp.pctIncome > 0) 2 else if (cp.pctFree > 0) 3 else if (cp.afterDebts) 4 else 0 }
    fun rate(cur: String): Double = if (cur == "RUB") 1.0 else rates[cur] ?: 0.0
    fun acc(id: String): Account? = accounts.firstOrNull { it.id == id }
    /** сумма остатков в рублях по счетам (filter) */
    fun rub(balances: Map<String, Long>, filter: (Account) -> Boolean): Long =
        balances.entries.sumOf { (id, v) -> val a = acc(id); if (a == null || !filter(a)) 0L else Math.round(v * rate(a.currency)) }
}
