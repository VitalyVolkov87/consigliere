package ru.vitaly.budget

import ru.vitaly.budget.data.*
import ru.vitaly.budget.data.Defaults.HOLIDAYS
import ru.vitaly.budget.data.Defaults.WORK_SATURDAYS

/** Данные Виталия — только для тестов и выгрузки профиля; в приложении их нет. */
object VitalyData {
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
