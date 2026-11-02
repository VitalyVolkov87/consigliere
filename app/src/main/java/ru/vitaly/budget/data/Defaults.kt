package ru.vitaly.budget.data

/** Исходные данные Виталия: остатки на 31.10.2026, кредиты, план. */
object Defaults {
    fun state(): AppState = AppState(
        startMonth = "2026-11",
        accounts = listOf(
            Account("sc", "Сбер · карта", "Сбер", AccountKind.CARD, 0),
            Account("ss", "Сбер · копилка", "Сбер", AccountKind.SAVINGS, 1),
            Account("vc", "ВТБ · карта", "ВТБ", AccountKind.CARD, 2),
            Account("vs", "ВТБ · копилка", "ВТБ", AccountKind.SAVINGS, 3),
        ),
        snapshots = listOf(
            Snapshot(
                "2026-10-31",
                mapOf("sc" to 7152L, "ss" to 45786L, "vc" to 89075L, "vs" to 50885L),
                mapOf("card" to 94529L),
            )
        ),
        loans = listOf(
            Loan("s30", "Сбер", LoanKind.CREDIT, 101556, 30.4, 3260, 26, "ss", "snow", 1),
            Loan("v29", "ВТБ", LoanKind.CREDIT, 296317, 29.0, 9526, 26, "vc", "snow", 2),
            Loan("s24", "Сбер", LoanKind.CREDIT, 233686, 24.58, 8732, 12, "ss", "snow", 3),
            Loan("v26", "ВТБ", LoanKind.CREDIT, 852494, 26.4, 26821, 26, "vc", "snow", 4),
            Loan("s14", "Сбер", LoanKind.CREDIT, 687330, 14.6, 29334, 21, "ss", "snow", 5),
            Loan("v10", "ВТБ", LoanKind.CREDIT, 887807, 10.5, 31507, 10, "vc", "snow", 6),
            Loan("mort", "Ипотека ВТБ", LoanKind.MORTGAGE, 2608999, 8.3, 20991, 15, "vc", null, 0),
            Loan("card", "Кредитка Сбер", LoanKind.CARD, 94529, 25.4, 0, 25, "sc", null, 0, graceStart = "2026-09-02", graceDays = 120, limit = 100_000),
        ),
        strategies = listOf(
            Strategy("snow", "Снежный ком", "❄", 30000, "2027-02", true),
        ),
        bills = emptyList(),
        plans = listOf(
            PlannedItem("gifts", "Подарки на Новый год", "🎁", 120000, "2026-11-11", accountId = "vc", category = "Подарки"),
            PlannedItem("cardpay", "Погашение кредитки", "💳", 94529, "2026-12-25", accountId = "vc", category = "Кредитка", payoffLoanId = "card"),
        ),
        purchases = emptyList(),
        categories = listOf("Продукты", "Авто", "Дом", "Дети", "Кафе", "Аптека", "Подарки", "Одежда", "Другое"),
        incomeBase = INCOME,
        salaries = listOf(SALARY),
        events = EVENTS,
        tax = TaxSettings(ytdMonth = "2026-10", ytdBase = 1924492),
        holidays = HOLIDAYS,
        workSaturdays = WORK_SATURDAYS,
    )

    val SALARY = SalaryProfile(
        id = "main", name = "Основная работа",
        oklad = listOf(OkladStep("2026-01", 137700)),
        rkPct = 50.0, snPct = 50.0, avgDaily = 9627.1,
        ytdMonth = "2026-10", ytdBase = 1924492,
        accountId = "vc", vacationDays = 52,
    )

    val EVENTS = listOf(
        WorkEvent("e1", EventKind.VACATION, "2026-10-24", "2026-10-28", 41878, "2026-10-20"),
        WorkEvent("e2", EventKind.DAYOFF, "2026-10-29", "2026-10-30"),
        WorkEvent("e3", EventKind.VACATION, "2026-11-02", "2026-11-08", null, "2026-10-29"),
    )

    val HOLIDAYS = listOf(
        "2026-01-01","2026-01-02","2026-01-05","2026-01-06","2026-01-07","2026-01-08","2026-01-09","2026-02-23","2026-03-09","2026-05-01","2026-05-11","2026-06-12","2026-11-04","2026-12-31",
        "2027-01-01","2027-01-04","2027-01-05","2027-01-06","2027-01-07","2027-01-08","2027-02-22","2027-02-23","2027-03-08","2027-05-03","2027-05-10","2027-06-14","2027-11-04","2027-11-05","2027-12-31",
        "2028-01-03","2028-01-04","2028-01-05","2028-01-06","2028-01-07","2028-02-23","2028-03-08","2028-05-01","2028-05-09","2028-06-12","2028-11-06",
        "2029-01-01","2029-01-02","2029-01-03","2029-01-04","2029-01-05","2029-01-08","2029-02-23","2029-03-08","2029-05-01","2029-05-09","2029-06-12","2029-11-05",
    )
    val WORK_SATURDAYS = listOf("2027-02-20")

    /** Сменить месяц начала учёта: ручные правки по периодам переносятся на те же календарные месяцы. */
    fun changeStart(s: AppState, newYm: java.time.YearMonth): AppState {
        val old = java.time.YearMonth.parse(s.startMonth)
        val delta = (newYm.year - old.year) * 12 + newYm.monthValue - old.monthValue
        fun mq(k: String): String? { val p = k.split("|"); val m = p[0].toIntOrNull() ?: return null; val n = m - delta; return if (n < 0) null else "$n|${p[1]}" }
        fun smq(k: String): String? { val p = k.split("|"); if (p.size < 3) return k; val m = p[1].toIntOrNull() ?: return null; val n = m - delta; return if (n < 0) null else "${p[0]}|$n|${p[2]}" }
        fun <V> remap(mp: Map<String, V>, f: (String) -> String?) = mp.mapNotNull { (k, v) -> f(k)?.let { it to v } }.toMap()
        return s.copy(
            startMonth = newYm.toString(),
            incomeOverride = remap(s.incomeOverride, ::mq),
            liveOverride = remap(s.liveOverride, ::mq),
            prepayOverride = remap(s.prepayOverride, ::smq),
            confirmed = s.confirmed.mapNotNull { (k, v) -> if (k.startsWith("pre|")) smq(k.removePrefix("pre|"))?.let { "pre|$it" to v } else k to v }.toMap(),
            incomeBase = if (delta >= 0) s.incomeBase.drop(delta) else List(-delta) { listOf(0L, 0L, 0L) } + s.incomeBase,
        )
    }

    /** Временная заготовка: данные Виталия в полях мастера, без запланированных покупок. */
    fun vitaly(): AppState {
        val st = state()
        // остатки кредитов на 1 января 2026 (пересчитаны назад от остатков на ноябрь по графику)
        val jan = mapOf("s24" to 269036L, "v26" to 924196L, "s14" to 883668L, "v10" to 1114158L, "mort" to 2637363L)
        return st.copy(
            startMonth = "2026-01", plans = emptyList(), onboarded = false,
            salaries = listOf(SALARY.copy(vacationDays = 44)),
            tax = TaxSettings(ytdMonth = "2026-01", ytdBase = 0),
            loans = st.loans.map { l ->
                when (l.id) {
                    "v29" -> l.copy(balance = 300_000, ratePct = 24.0, payment = 8631, startDate = "2026-07-19", receiveToAccount = false,
                        changes = listOf(RateChange("2026-11", 29.0, 9526)))
                    "s30" -> l.copy(balance = 100_000, startDate = "2026-08-17", receiveToAccount = false)
                    else -> jan[l.id]?.let { l.copy(balance = it) } ?: l
                }
            },
            events = listOf(
                WorkEvent("e0a", EventKind.VACATION, "2026-03-23", "2026-04-03", null, "2026-03-19"),
                WorkEvent("e0b", EventKind.VACATION, "2026-07-01", "2026-07-31", null, "2026-06-25"),
            ) + EVENTS,
        )
    }

    /** Чистый лист для нового пользователя: одна карта, без долгов и доходов. */
    fun empty(today: java.time.LocalDate): AppState = AppState(
        startMonth = java.time.YearMonth.from(today).toString(),
        accounts = listOf(Account("main", "Карта", "", AccountKind.CARD, 0)),
        categories = listOf("Продукты", "Транспорт", "Дом", "Дети", "Кафе", "Здоровье", "Подарки", "Одежда", "Другое"),
        holidays = HOLIDAYS, workSaturdays = WORK_SATURDAYS,
    )

    /** Перенос старых данных (версия 1) на новую схему. */
    fun migrate(s: AppState): AppState {
        var x = s
        if (x.version < 2) {
            x = x.copy(
                version = 2,
                salaries = if (x.salaries.isEmpty()) listOf(SALARY) else x.salaries,
                events = if (x.events.isEmpty()) EVENTS else x.events,
                holidays = if (x.holidays.isEmpty()) HOLIDAYS else x.holidays,
                workSaturdays = if (x.workSaturdays.isEmpty()) WORK_SATURDAYS else x.workSaturdays,
            )
        }
        if (x.version < 3) {
            val rx = Regex("""\s*\d+([.,]\d+)?\s*%\s*$""")
            x = x.copy(version = 3, loans = x.loans.map { l ->
                val n = l.copy(name = l.name.replace(rx, "").ifBlank { l.name })
                if (n.kind == LoanKind.CARD && n.graceDays == 0 && n.id == "card") n.copy(graceStart = "2026-09-02", graceDays = 120, day = 25, note = "") else n
            })
        }
        if (x.version < 4) {
            val sp = x.salaries.firstOrNull()
            x = x.copy(version = 4,
                tax = TaxSettings(ytdMonth = sp?.ytdMonth ?: "", ytdBase = sp?.ytdBase ?: 0),
                currencies = (x.accounts.map { it.currency } + x.otherIncomes.map { it.currency }).filter { it != "RUB" }.distinct())
        }
        if (x.version < 5) x = x.copy(version = 5, onboarded = false)
        if (x.version < 6) x = x.copy(version = 6, categories = x.categories.map { if (it == "Сын") "Дети" else it }.distinct())
        if (x.version < 7) x = x.copy(version = 7, loans = x.loans.map { if (it.id == "card" && it.limit == 0L) it.copy(limit = 100_000) else it },
            salaries = x.salaries.map { if (it.id == "main" && it.vacationDays == 28) it.copy(vacationDays = 52) else it })
        if (x.version < 8) {
            // исправление: остатки, введённые в мастере 02.11, попали в ввод от 31.10 — возвращаем 31.10 и переносим новые на 02.11
            val base = x.snapshots.firstOrNull { it.date == "2026-10-31" }
            x = if (base != null && base.balances["sc"] == 2152L && x.snapshots.none { it.date == "2026-11-02" })
                x.copy(version = 8, snapshots = x.snapshots.map { if (it.date == "2026-10-31") it.copy(balances = it.balances + ("sc" to 7152L)) else it } + base.copy(date = "2026-11-02"))
            else x.copy(version = 8)
        }
        if (x.version < 9) {
            // без деления на «план» и «факт»: у операции одна сумма; отменённые — удалены
            x = x.copy(version = 9,
                plans = x.plans.filter { it.status != PlanStatus.CANCELLED }.map { p ->
                    if (p.status == PlanStatus.DONE) p.copy(amount = p.fact ?: p.amount, fact = null, status = PlanStatus.PLANNED, payoffFull = false) else p.copy(fact = null)
                },
                // «плавающий» доход: раньше в план шла осторожная сумма minAmount, amount — среднее
                otherIncomes = x.otherIncomes.map { o -> if (o.minAmount != null && o.maxAmount == null) o.copy(maxAmount = maxOf(o.minAmount, 2 * o.amount - o.minAmount), use = 0) else o },
            )
        }
        return x
    }

    /** Доход по периодам (1–9, 10–24, 25–конец) с ноября 2026, из таблицы. */
    val INCOME: List<List<Long>> = listOf(
        listOf(0L, 65345L, 59900L),
        listOf(0L, 131779L, 239598L),
        listOf(0L, 0L, 79866L),
        listOf(0L, 159732L, 138715L),
        listOf(0L, 100883L, 108908L),
        listOf(130690L, 0L, 119799L),
        listOf(119799L, 0L, 100883L),
        listOf(0L, 138715L, 114094L),
        listOf(125504L, 0L, 119799L),
        listOf(0L, 119799L, 108908L),
        listOf(0L, 130690L, 119799L),
        listOf(119799L, 0L, 125504L),
        listOf(0L, 114094L, 107819L),
        listOf(0L, 131779L, 239598L),
        listOf(0L, 0L, 74874L),
        listOf(0L, 164724L, 131779L),
        listOf(0L, 107819L, 108908L),
        listOf(0L, 130690L, 119799L),
        listOf(0L, 119799L, 102685L),
        listOf(136913L, 0L, 114094L),
        listOf(0L, 125504L, 114094L),
        listOf(0L, 125504L, 114590L),
        listOf(125008L, 0L, 125504L),
        listOf(0L, 114094L, 108908L),
        listOf(0L, 130690L, 114094L),
        listOf(125504L, 0L, 239598L),
        listOf(0L, 0L, 70470L),
        listOf(169128L, 0L, 138715L),
        listOf(100883L, 0L, 114094L),
        listOf(0L, 125504L, 114094L),
        listOf(0L, 125504L, 102685L),
        listOf(136913L, 0L, 119799L),
        listOf(0L, 119799L, 108908L),
        listOf(0L, 130690L, 114590L),
        listOf(0L, 125008L, 119799L),
        listOf(0L, 119799L, 114590L),
        listOf(125008L, 0L, 114094L),
        listOf(0L, 125504L, 239598L),
        listOf(0L, 0L, 70470L),
        listOf(169128L, 0L, 138715L),
        listOf(100883L, 0L, 119799L),
        listOf(0L, 119799L, 119799L),
        listOf(0L, 119799L, 114590L),
        listOf(0L, 125008L, 119799L),
        listOf(0L, 119799L, 114590L),
        listOf(125008L, 0L, 119799L),
        listOf(0L, 119799L, 114094L),
        listOf(0L, 125504L, 114590L),
        listOf(125008L, 0L, 125504L),
        listOf(0L, 114094L, 239598L),
        listOf(0L, 0L, 114590L),
        listOf(0L, 125008L, 119799L),
        listOf(0L, 119799L, 114094L),
        listOf(0L, 125504L, 119799L),
        listOf(119799L, 0L, 119799L),
        listOf(0L, 119799L, 114094L),
        listOf(0L, 125504L, 114590L),
        listOf(125008L, 0L, 125504L),
        listOf(0L, 114094L, 119799L),
        listOf(0L, 119799L, 114590L)

    )
}
