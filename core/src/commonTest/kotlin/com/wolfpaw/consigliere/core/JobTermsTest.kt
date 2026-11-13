package com.wolfpaw.consigliere.core

import com.wolfpaw.consigliere.core.store.ProfileJson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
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
        assertTrue(indexed.terms.last().raiseForAll)                              // индексация — повышение для всех
        assertFalse(indexed.terms.first().raiseForAll)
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
     * 68 000 и 81 600 в месяц). Отпуск 23–29 ноября 2026 (7 дней), расчётный период ноябрь 2025 – октябрь 2026.
     * Без признака «для всех» коэффициента нет: 8 × 68 000 + 4 × 81 600 = 870 400; средний дневной 870 400 / (12 × 29,3)
     *   = 2 475,54 (8 704 000 000 / 35 160 = 247 554,04 коп.); отпускные 7 × 2 475,54 = 17 328,78; НДФЛ 2 253; на руки 15 075,78.
     * Повышение для всех (ПП 922, п. 16): коэффициент 60 000 / 50 000 = 1,2. Восемь месяцев до повышения: 8 × 68 000 × 1,2
     *   = 8 × 81 600 = 652 800; четыре после — 326 400; всего 979 200. Средний дневной 979 200 / 351,6 = 2 784,98
     *   (9 792 000 000 / 35 160 = 278 498,29 коп.); отпускные 7 × 2 784,98 = 19 494,86; НДФЛ 13% = 2 534,33 → 2 534;
     *   на руки 16 960,86 (как в учебном примере spec).
     */
    @Test fun vacationAfterRaise() {
        val v = Vacation(Date(2026, 11, 23), Date(2026, 11, 29))
        val old = terms(Date(2025, 1, 1), rub(50_000), emptyList())
        val raise = terms(Date(2026, 7, 1), rub(60_000), emptyList())

        val personal = Job("j", "Работа", listOf(old, raise), listOf(v))
        val e = engine(personal)
        assertEquals(rub(870_400), e.earnings12(personal, v))
        assertEquals(247_554L, e.avgDaily(personal, v))
        val own = e.vacationPays(personal).first()
        assertEquals(1_732_878L, own.gross)
        assertEquals(rub(2_253), own.ndfl)
        assertEquals(1_507_578L, own.net)
        assertEquals(Date(2026, 11, 20), own.date)

        val forAll = Job("j", "Работа", listOf(old, raise.copy(raiseForAll = true)), listOf(v))
        val e2 = engine(forAll)
        assertEquals(rub(979_200), e2.earnings12(forAll, v))
        assertEquals(278_498L, e2.avgDaily(forAll, v))
        val pay = e2.vacationPays(forAll).first()
        assertEquals(1_949_486L, pay.gross)
        assertEquals(rub(2_534), pay.ndfl)
        assertEquals(1_696_086L, pay.net)

        val flat = Job("j", "Работа", listOf(old), listOf(v))
        assertEquals(232_082L, engine(flat).avgDaily(flat, v))     // без повышения: 816 000 / 351,6
    }

    /**
     * Повышение «для всех» с 10 ноября 2026: после расчётного периода (ноябрь 2025 – октябрь 2026), но до начала отпуска
     * 23 ноября. Повышается весь средний: 12 × 68 000 × 1,2 = 12 × 81 600 = 979 200; средний дневной 2 784,98.
     * Повышение уже после начала отпуска (с 1 декабря) среднего не меняет: 816 000 / 351,6 = 2 320,82.
     */
    @Test fun raiseAfterPeriodBeforeVacation() {
        val v = Vacation(Date(2026, 11, 23), Date(2026, 11, 29))
        val old = terms(Date(2025, 1, 1), rub(50_000), emptyList())
        val job = Job("j", "Работа", listOf(old, terms(Date(2026, 11, 10), rub(60_000), emptyList()).copy(raiseForAll = true)), listOf(v))
        val e = engine(job)
        assertEquals(rub(979_200), e.earnings12(job, v))
        assertEquals(278_498L, e.avgDaily(job, v))
        val later = job.copy(terms = listOf(old, job.terms[1].copy(from = Date(2026, 12, 1))))
        assertEquals(232_082L, engine(later).avgDaily(later, v))
    }

    /**
     * Отпускные, когда повышение пришлось на середину месяца: 11 месяцев (ноябрь 2025 – сентябрь 2026) по 81 600
     * и октябрь 2026 с повышением 50 000 → 60 000 с 15-го (90 501,80, см. raiseFromThe15th: до 15-го 37 090,90, с 15-го 53 410,90).
     * Без признака «для всех»: 11 × 81 600 + 90 501,80 = 988 101,80; средний дневной 988 101,80 / 351,6 = 2 810,30
     *   (9 881 018 000 / 35 160 = 281 030,09 коп.); отпускные за 7 дней 19 672,10.
     * Повышение для всех (п. 16): коэффициент 1,2 — на 11 месяцев и на кусок октября до 15-го:
     *   11 × 81 600 × 1,2 = 11 × 97 920 = 1 077 120; 37 090,90 × 1,2 = 44 509,08; кусок с 15-го 53 410,90 без коэффициента.
     *   Заработок 1 077 120 + 44 509,08 + 53 410,90 = 1 175 039,98; средний дневной 1 175 039,98 / 351,6 = 3 341,98
     *   (11 750 399 800 / 35 160 = 334 197,95 коп.); отпускные за 7 дней 23 393,86.
     */
    @Test fun vacationAfterMidMonthRaise() {
        val v = Vacation(Date(2026, 11, 23), Date(2026, 11, 29))
        val old = terms(Date(2025, 1, 1), rub(50_000))
        val raise = terms(Date(2026, 10, 15), rub(60_000))
        val personal = Job("j", "Работа", listOf(old, raise), listOf(v))
        val e = engine(personal)
        assertEquals(98_810_180L, e.earnings12(personal, v))
        assertEquals(281_030L, e.avgDaily(personal, v))
        assertEquals(1_967_210L, e.vacationPays(personal).first().gross)

        val forAll = Job("j", "Работа", listOf(old, raise.copy(raiseForAll = true)), listOf(v))
        val e2 = engine(forAll)
        assertEquals(117_503_998L, e2.earnings12(forAll, v))
        assertEquals(334_198L, e2.avgDaily(forAll, v))
        assertEquals(2_339_386L, e2.vacationPays(forAll).first().gross)
    }

    /**
     * Средний заработок не бывает 0 (ПП 922, п. 8 и 9).
     * П. 8: принят 6 ноября 2026, отпуск 23–29 ноября, расчётного периода нет. Дни до отпуска: 6–22 ноября — 17 календарных,
     *   рабочих 11 (6, 9–13, 16–20) из 20. Оклад 50 000 × 11 / 20 = 27 500; районный 5 500; северная 4 400; заработок 37 400.
     *   Календарные дни: 29,3 × 17 / 30 = 16,6033 → 16,60. Средний дневной 37 400 / 16,60 = 2 253,01 (374 000 000 / 1 660 = 225 301,2 коп.).
     * П. 9: принят 1 ноября (воскресенье), отпуск со 2 по 8 ноября: до отпуска ни одного рабочего дня, заработка нет.
     *   Оклад 60 000 + районный 12 000 + северная 9 600 = 81 600; 81 600 / 29,3 = 2 784,98 (81 600 000 / 293 = 278 498,29 коп.).
     */
    @Test fun averageIsNeverZero() {
        val a = Vacation(Date(2026, 11, 23), Date(2026, 11, 29))
        val jobA = Job("j", "Работа", listOf(terms(Date(2026, 11, 6), rub(50_000), emptyList())), listOf(a), startedAt = Date(2026, 11, 6))
        val eA = engine(jobA)
        assertEquals(225_301L, eA.avgDaily(jobA, a))
        assertEquals(Engine.AvgBasis.MONTH, eA.avgBasis(jobA, a))
        assertEquals(1_577_107L, eA.vacationPays(jobA).first().gross)   // 7 × 2 253,01

        val b = Vacation(Date(2026, 11, 2), Date(2026, 11, 8))
        val jobB = Job("j", "Работа", listOf(terms(Date(2026, 11, 1), rub(60_000), emptyList())), listOf(b), startedAt = Date(2026, 11, 1))
        val eB = engine(jobB)
        assertEquals(278_498L, eB.avgDaily(jobB, b))
        assertEquals(Engine.AvgBasis.SALARY, eB.avgBasis(jobB, b))

        // Обычный случай остаётся по расчётному периоду.
        val usual = Job("j", "Работа", listOf(terms(Date(2025, 1, 1), rub(50_000), emptyList())), listOf(a))
        assertEquals(Engine.AvgBasis.PERIOD, engine(usual).avgBasis(usual, a))
    }

    /**
     * Премия 10% с базой «полный оклад» (не за отработанные дни), оклад 50 000 до 14 октября и 60 000 с 15-го, без надбавок.
     * Октябрь 2026: рабочих дней 22, до 15-го 10, с 15-го 12. Премия делится по рабочим дням куска, как оклад:
     * 50 000 × 10% × 10 / 22 = 2 272,73 и 60 000 × 10% × 12 / 22 = 3 272,73; всего 5 545,46.
     * Оклад 22 727,27 + 32 727,27 = 55 454,54; начислено 61 000,00. Весь месяц без повышения: полная премия 5 000.
     */
    @Test fun fixedBaseBonusSplitByWorkdays() {
        val fixed = listOf(Bonus("Фикс", 1000, onWorked = false))
        val history = listOf(JobTerms(Date(2026, 3, 1), rub(50_000), fixed), JobTerms(Date(2026, 10, 15), rub(60_000), fixed))
        val p = Payroll(cal, history).month(YearMonth(2026, 10))
        assertEquals(5_545_454L, p.base)
        assertEquals(554_546L, p.bonus)
        assertEquals(6_100_000L, p.gross)
        assertEquals(rub(5_000), Payroll(cal, listOf(history[0])).month(YearMonth(2026, 10)).bonus)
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
