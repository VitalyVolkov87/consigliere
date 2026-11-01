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
            Loan("s30", "Сбер 30,4%", LoanKind.CREDIT, 101556, 30.4, 3260, 26, "ss", "snow", 1),
            Loan("v29", "ВТБ 29%", LoanKind.CREDIT, 296317, 29.0, 9526, 26, "vc", "snow", 2),
            Loan("s24", "Сбер 24,58%", LoanKind.CREDIT, 233686, 24.58, 8732, 12, "ss", "snow", 3),
            Loan("v26", "ВТБ 26,4%", LoanKind.CREDIT, 852494, 26.4, 26821, 26, "vc", "snow", 4),
            Loan("s14", "Сбер 14,6%", LoanKind.CREDIT, 687330, 14.6, 29334, 21, "ss", "snow", 5),
            Loan("v10", "ВТБ 10,5%", LoanKind.CREDIT, 887807, 10.5, 31507, 10, "vc", "snow", 6),
            Loan("mort", "Ипотека ВТБ 8,3%", LoanKind.MORTGAGE, 2608999, 8.3, 20991, 15, "vc", null, 0),
            Loan("card", "Кредитка Сбер", LoanKind.CARD, 94529, 25.4, 0, 31, "sc", null, 0, note = "льготный период до 31.12"),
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
        categories = listOf("Продукты", "Авто", "Дом", "Сын", "Кафе", "Аптека", "Подарки", "Одежда", "Другое"),
        incomeBase = INCOME,
    )

    /** Доход по периодам (1–9, 10–24, 25–конец) с ноября 2026, из таблицы. */
    val INCOME: List<List<Long>> = listOf(
60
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
