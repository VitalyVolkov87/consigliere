package com.wolfpaw.consigliere.core

import com.wolfpaw.consigliere.core.store.ProfileJson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Задача №2: история условий работы, индексация с любой даты, «Работаю с».
 * Числа посчитаны вручную; календарь — октябрь 2026: 22 рабочих дня (1–2, 5–9, 12–16, 19–23, 26–30), 3 и 4, 10 и 11,
 * 17 и 18, 24 и 25, 31 — выходные.
 */
class JobTermsTest {
    private val cal = ProductionCalendar.russia()
    private val bonus20 = listOf(Bonus("Ежемесячная", 2000))
    private fun terms(from: Date, salary: Kop, bonuses: List<Bonus> = bonus20) =
        JobTerms(from, salary, bonuses, districtBp = 2000, northBp = 1600)
    private fun engine(job: Job) = Engine(Profile(false, YearMonth(2026, 11), 0, jobs = listOf(job)), cal)

    /**
     * Повышение с 15 октября 2026: оклад 50 000 до 14-го, 60 000 с 15-го.
     * Рабочих дней: 1–14 октября — 10 (1, 2, 5–9, 12–14), 15–31 — 12 (15, 16, 19–23, 26–30); всего 22.
     * Кусок 1: оклад 50 000 × 10 / 22 = 22 727,27; премия 20% = 4 545,45; на 22 727,27 + 4 545,45 = 27 272,72
     *   районный 20% = 5 454,54, северная 16% = 4 363,64.
     * Кусок 2: оклад 60 000 × 12 / 22 = 32 727,27; премия 6 545,45; на 39 272,72 районный 7 854,54, северная 6 283,64.
     * Оклад 55 454,54; премия 11 090,90; районный 13 309,08; северная 10 647,28; начислено 90 501,80.
     * Аванс (1–15 октября): куски 10 и 1 рабочий день. Оклад 22 727,27 + 60 000 × 1 / 22 = 2 727,27 → 25 454,54;
     *   районный и северная: 4 545,45 + 3 636,36 = 8 181,81 (кусок 1) и 545,45 + 436,36 = 981,81 (кусок 2) → 9 163,62.
     *   Аванс начислен 34 618,16.
     * НДФЛ: основная база 55 454,54 + 11 090,90 = 66 545,44 × 13% = 8 650,91 → 8 651; районная 13 309,08 + 10 647,28 =
     *   23 956,36 × 13% = 3 114,33 → 3 114.
     */
    @Test fun raiseFromThe15th() {
        val history = listOf(terms(Date(2026, 3, 1), rub(50_000)), terms(Date(2026, 10, 15), rub(60_000)))
        val p = Payroll(cal, history).month(YearMonth(2026, 10))
        assertEquals(22, p.normDays)
        assertEquals(22, p.workedDays)
        assertEquals(5_545_454L, p.base)
        assertEquals(1_109_090L, p.bonus)
        assertEquals(1_330_908L, p.district)
        assertEquals(1_064_728L, p.north)
        assertEquals(9_050_180L, p.gross)
        assertEquals(3_461_816L, p.advanceGross)
        assertEquals(rub(8_651), p.ndflMain)
        assertEquals(rub(3_114), p.ndflDistrict)
    }

    /**
     * Повышение 50 000 → 60 000 с 15 ноября 2026 в месяце с отпуском (учебный пример: отпуск 23–29 ноября).
     * Рабочие дни ноября — 20: 2, 3, 5, 6, 9–13 до 14-го (9 дней), 16–20, 23–27, 30 с 15-го (11 дней, из них 5 в отпуске).
     * Отработано 9 + 6 = 15 (как в учебном примере). Оклад: 50 000 × 9 / 20 = 22 500 и 60 000 × 6 / 20 = 18 000 → 40 500.
     * Премия 20%: 4 500 + 3 600 = 8 100. Районный: 20% от 27 000 и от 21 600 = 5 400 + 4 320 = 9 720.
     * Северная 16%: 4 320 + 3 456 = 7 776. Начислено 40 500 + 8 100 + 9 720 + 7 776 = 66 096 (без повышения 61 200).
     */
    @Test fun raiseInMonthWithVacation() {
        val job = Demo.job.changedFrom(Date(2026, 11, 15)) { it.copy(salary = rub(60_000)) }
        val p = engine(job).slip(job, YearMonth(2026, 11))
        assertEquals(15, p.workedDays)
        assertEquals(rub(40_500), p.base)
        assertEquals(rub(8_100), p.bonus)
        assertEquals(rub(9_720), p.district)
        assertEquals(rub(7_776), p.north)
        assertEquals(rub(66_096), p.gross)
    }

    /** Месяц до повышения считается по старым условиям, месяц после — по новым; повышение с 1-го числа не делит месяц. */
    @Test fun monthsAroundTheRaise() {
        val job = Job("j", "Работа", listOf(terms(Date(2026, 3, 1), rub(50_000)), terms(Date(2026, 10, 15), rub(60_000))))
        val e = engine(job)
        assertEquals(rub(81_600), e.slip(job, YearMonth(2026, 9)).gross)     // 50 000 × 1,632
        assertEquals(rub(97_920), e.slip(job, YearMonth(2026, 11)).gross)    // 60 000 × 1,632
    }

    /**
     * Индексация с 1 октября 2026 на 5%: оклад 50 000 × 1,05 = 52 500. Октябрь (весь месяц по новым условиям):
     * премия 10 500, на 63 000 районный 12 600 и северная 10 080; начислено 85 680 (было 81 600). Сентябрь не меняется.
     */
    @Test fun indexationFromOctober() {
        val indexed = Demo.job.indexedFrom(Date(2026, 10, 1), 500)
        assertEquals(2, indexed.terms.size)
        assertEquals(Date(2026, 10, 1), indexed.terms.last().from)
        assertEquals(rub(52_500), indexed.terms.last().salary)
        assertEquals(Demo.job.terms.first(), indexed.terms.first())              // прошлая запись не тронута
        assertEquals(Demo.job.terms.first().bonuses, indexed.terms.last().bonuses)
        assertEquals(2000, indexed.terms.last().districtBp)
        val e = engine(indexed)
        assertEquals(rub(85_680), e.slip(indexed, YearMonth(2026, 10)).gross)
        assertEquals(rub(81_600), e.slip(indexed, YearMonth(2026, 9)).gross)
    }

    /** Копейки: 47 333,33 × 1,07 = 50 646,6631 → 50 646,66. */
    @Test fun indexationKeepsKopecks() {
        val job = Job("j", "Работа", listOf(terms(Date(2026, 1, 1), 4_733_333, emptyList())))
        assertEquals(5_064_666L, job.indexedFrom(Date(2026, 6, 1), 700).terms.last().salary)
    }

    /** Изменение с даты, на которую запись уже есть, заменяет её, а не дублирует; записи после даты остаются. */
    @Test fun changeOnExistingDateReplaces() {
        val job = Job("j", "Работа", listOf(terms(Date(2026, 3, 1), rub(50_000)), terms(Date(2027, 3, 1), rub(70_000))))
        val changed = job.changedFrom(Date(2026, 3, 1)) { it.copy(salary = rub(55_000)) }
        assertEquals(listOf(rub(55_000), rub(70_000)), changed.terms.map { it.salary })
        val added = job.changedFrom(Date(2026, 10, 1)) { it.copy(northBp = 2000) }
        assertEquals(listOf(Date(2026, 3, 1), Date(2026, 10, 1), Date(2027, 3, 1)), added.terms.map { it.from })
        assertEquals(rub(50_000), added.terms[1].salary)    // основа — условия, действовавшие на эту дату
        assertEquals(listOf(Date(2027, 3, 1)), added.laterThan(Date(2026, 10, 1)).map { it.from })
    }

    /**
     * Отпускные после повышения: оклад 50 000 до 30 июня 2026, 60 000 с 1 июля (без премий, районный 20%, северная 16%:
     * 68 000 и 81 600 в месяц). Отпуск 23–29 ноября 2026 (7 дней), расчётный период ноябрь 2025 – октябрь 2026:
     * 8 месяцев × 68 000 + 4 месяца × 81 600 = 870 400. Средний дневной 870 400 / (12 × 29,3) = 2 475,54
     * (8 704 000 000 / 35 160 = 247 554,04 коп.). Отпускные 7 × 2 475,54 = 17 328,78; НДФЛ 13% = 2 252,74 → 2 253;
     * на руки 15 075,78. Без повышения средний был бы 816 000 / 351,6 = 2 320,82.
     */
    @Test fun vacationAfterRaise() {
        val v = Vacation(Date(2026, 11, 23), Date(2026, 11, 29))
        val job = Job("j", "Работа", listOf(terms(Date(2025, 1, 1), rub(50_000), emptyList()), terms(Date(2026, 7, 1), rub(60_000), emptyList())), listOf(v))
        val e = engine(job)
        assertEquals(rub(870_400), e.earnings12(job, v))
        assertEquals(247_554L, e.avgDaily(job, v))
        val pay = e.vacationPays(job).first()
        assertEquals(1_732_878L, pay.gross)
        assertEquals(rub(2_253), pay.ndfl)
        assertEquals(1_507_578L, pay.net)
        assertEquals(Date(2026, 11, 20), pay.date)
        val flat = Job("j", "Работа", listOf(terms(Date(2025, 1, 1), rub(50_000), emptyList())), listOf(v))
        assertEquals(232_082L, engine(flat).avgDaily(flat, v))
    }

    /**
     * Отпускные, когда повышение пришлось на середину месяца: 11 месяцев (ноябрь 2025 – сентябрь 2026) по 81 600
     * и октябрь 2026 с повышением 50 000 → 60 000 с 15-го (90 501,80, см. raiseFromThe15th).
     * Заработок 11 × 81 600 + 90 501,80 = 988 101,80; средний дневной 988 101,80 / 351,6 = 2 810,30
     * (9 881 018 000 / 35 160 = 281 030,09 коп.); отпускные за 7 дней 19 672,10.
     */
    @Test fun vacationAfterMidMonthRaise() {
        val v = Vacation(Date(2026, 11, 23), Date(2026, 11, 29))
        val job = Job("j", "Работа", listOf(terms(Date(2025, 1, 1), rub(50_000)), terms(Date(2026, 10, 15), rub(60_000))), listOf(v))
        val e = engine(job)
        assertEquals(98_810_180L, e.earnings12(job, v))
        assertEquals(281_030L, e.avgDaily(job, v))
        assertEquals(1_967_210L, e.vacationPays(job).first().gross)
    }

    /**
     * «Работаю с» 10 июня 2026 (среда). Июнь 2026: 21 рабочий день (12 июня — праздник), с 10-го отработано 14
     * (10, 11, 15–19, 22–26, 29, 30). Оклад 50 000 × 14 / 21 = 33 333,33; районный 20% = 6 666,67; северная 16% = 5 333,33;
     * начислено за июнь 45 333,33. Аванс (10, 11, 15 июня — 3 дня): оклад 7 142,86, районный 1 428,57, северная 1 142,86 → 9 714,29.
     * Расчётный период для отпуска 23–29 ноября: май и раньше не берутся; июнь — 21 календарный день из 30
     * (29,3 × 21 / 30 = 20,51), июль – октябрь по 29,3: 20,51 + 4 × 29,3 = 137,71 дня.
     * Заработок 45 333,33 + 4 × 68 000 = 317 333,33; средний дневной 317 333,33 / 137,71 = 2 304,36
     * (3 173 333 300 / 13 771 = 230 435,94 коп.); отпускные 7 × 2 304,36 = 16 130,52.
     * Без даты начала те же 12 месяцев дали бы 816 000 / 351,6 = 2 320,82.
     */
    @Test fun workingSinceLimitsAverageEarnings() {
        val v = Vacation(Date(2026, 11, 23), Date(2026, 11, 29))
        val t = terms(Date(2026, 6, 10), rub(50_000), emptyList())
        val job = Job("j", "Работа", listOf(t), listOf(v), startedAt = Date(2026, 6, 10))
        val e = engine(job)
        val jun = e.slip(job, YearMonth(2026, 6))
        assertEquals(21, jun.normDays)
        assertEquals(14, jun.workedDays)
        assertEquals(4_533_333L, jun.gross)
        assertEquals(971_429L, jun.advanceGross)
        assertEquals(0L, e.slip(job, YearMonth(2026, 5)).gross)
        assertEquals(31_733_333L, e.earnings12(job, v))
        assertEquals(230_436L, e.avgDaily(job, v))
        assertEquals(1_613_052L, e.vacationPays(job).first().gross)
        val noStart = job.copy(startedAt = null)
        assertEquals(232_082L, engine(noStart).avgDaily(noStart, v))
    }

    /** До начала работы выплат в плане нет; без даты начала всё считается как раньше (учебный пример не меняется). */
    @Test fun noIncomeBeforeStart() {
        val job = Demo.job.copy(startedAt = Date(2027, 1, 12), earnings12 = 0)
        val e = Engine(Demo.profile.copy(jobs = listOf(job)))
        assertTrue(e.incomes(YearMonth(2026, 12)).none { it.ref.startsWith("salary") || it.ref.startsWith("advance") })
        assertEquals(Demo.profile.jobs.first().startedAt, null)
    }

    @Test fun diffAndSummary() {
        val t0 = terms(Date(2026, 3, 1), rub(50_000))
        val t1 = t0.copy(from = Date(2026, 10, 1), salary = 5_250_050, northBp = 2000, bonuses = listOf(Bonus("Ежемесячная", 2500)), advanceDay = 20)
        assertEquals(
            listOf(TermChange("Оклад", "50\u00A0000", "52\u00A0500,50"), TermChange("Северная надбавка", "16%", "20%"),
                TermChange("Премия «Ежемесячная»", "20%", "25%"), TermChange("День аванса", "25-го", "20-го")),
            termsDiff(t0, t1),
        )
        assertEquals("оклад 50\u00A0000 · премия 20% · районный 1,2 · северная 16%", termsSummary(t0))
        assertEquals("5,5%", fmtBp(550))
        assertEquals("1,15", fmtCoef(1500))
    }

    /** Новое поле «Работаю с» и история условий переживают запись в файл и чтение обратно. */
    @Test fun historyAndStartSurviveBackup() {
        val job = Demo.job.indexedFrom(Date(2026, 10, 1), 500).copy(startedAt = Date(2019, 8, 15))
        val p = Demo.profile.copy(demo = false, jobs = listOf(job))
        val back = ProfileJson.read(ProfileJson.write(p))
        assertEquals(p, back)
        assertEquals(Date(2019, 8, 15), back.jobs.first().startedAt)
        assertEquals(2, back.jobs.first().terms.size)
        // Старый файл без поля читается: даты начала нет.
        assertEquals(null, ProfileJson.read(ProfileJson.write(Demo.profile)).jobs.first().startedAt)
    }
}
