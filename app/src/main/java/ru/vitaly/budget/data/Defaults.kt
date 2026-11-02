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
            liveOverride = remap(s.liveOverride, ::mq),
            prepayOverride = remap(s.prepayOverride, ::smq),
            confirmed = s.confirmed.mapNotNull { (k, v) -> if (k.startsWith("pre|")) smq(k.removePrefix("pre|"))?.let { "pre|$it" to v } else k to v }.toMap(),
        )
    }

    /** Чистый лист для нового пользователя: одна карта, без долгов и доходов. */
    fun empty(today: java.time.LocalDate): AppState = AppState(
        startMonth = java.time.YearMonth.from(today).toString(),
        accounts = listOf(Account("main", "Карта", "", AccountKind.CARD, 0)),
        categories = listOf("Продукты", "Транспорт", "Дом", "Дети", "Кафе", "Здоровье", "Подарки", "Одежда", "Другое"),
        holidays = HOLIDAYS, workSaturdays = WORK_SATURDAYS,
    )

    /** Перенос данных старых версий на текущую схему. */
    fun migrate(s: AppState): AppState {
        var x = s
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
        if (x.version < 10) {
            // дата остатка кредита сохранялась как дд.мм.гггг; у вводов остатков появился id (их можно править и удалять по одному)
            val dmy = java.time.format.DateTimeFormatter.ofPattern("dd.MM.yyyy")
            x = x.copy(version = 10,
                loans = x.loans.map { l -> l.balanceDate?.let { bd -> if (bd.contains('.')) l.copy(balanceDate = runCatching { java.time.LocalDate.parse(bd, dmy).toString() }.getOrNull()) else l } ?: l },
                snapshots = x.snapshots.map { if (it.id.isEmpty()) it.copy(id = newId()) else it })
        }
        return x
    }
}
