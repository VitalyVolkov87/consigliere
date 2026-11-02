package ru.vitaly.budget.data

/** Значения по умолчанию, чистый лист и перенос старых данных. */
object Defaults {
    /** Новое приложение — чистый лист. */
    fun state(): AppState = empty(java.time.LocalDate.now())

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
}
