package com.wolfpaw.consigliere.core

import com.wolfpaw.consigliere.core.store.ProfileJson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/**
 * Задача №27: НДФЛ по накопленной с 1 января базе (FIN-NDFL-YEAR, FIN-ADVANCE-NDFL).
 * Условия во всех тестах: оклад 500 000 (без премий), районный коэффициент 20% (100 000 в месяц, районная база),
 * аванс фиксированной суммой 450 000 (оклад целиком, без надбавок), поэтому числа не зависят от рабочих дней месяца:
 * полный месяц даёт основную базу 500 000 и районную 100 000. Отпуска и больничные ставятся на выходные и новогодние
 * дни (22–23 мая и 3–4 июля 2027 — суббота и воскресенье; 4–10 января 2027 — нерабочие), дни оклада они не уменьшают.
 * Шкала основной базы: 13% до 2,4 млн, 15% до 5 млн, 18% до 20 млн. Районной: 13% до 5 млн, 15% выше.
 * Налог каждой выплаты — с прироста накопленной базы, округление до рубля у каждой выплаты.
 */
class NdflYearTest {
    private val cal = ProductionCalendar.russia()
    private val terms = JobTerms(from = Date(2026, 1, 1), salary = rub(500_000), districtBp = 2000, advanceFixed = rub(450_000))
    private val job = Job("j", "Работа", listOf(terms))
    private fun ym(m: Int, y: Int = 2027) = YearMonth(y, m)
    private fun engine(start: YearMonth, vararg jobs: Job) = Engine(Profile(false, start, 0, jobs = jobs.toList()), cal)

    /**
     * Январь–декабрь 2027 с начала года, без отпусков и больничных. Основная база растёт на 500 000 в месяц.
     * Январь–апрель: до 2 000 000 всё по 13%: 65 000 в месяц.
     * Май (база до месяца 2 000 000): 400 000 до порога по 13% = 52 000 и 100 000 выше порога по 15% = 15 000, всего 67 000.
     *   Аванс 450 000: 400 000 по 13% = 52 000 и 50 000 по 15% = 7 500, налог с аванса 59 500; остаток месяца 500 000 − 450 000 = 50 000 по 15% = 7 500 (59 500 + 7 500 = 67 000).
     * Июнь–октябрь (база 2 500 000 … 4 500 000): всё по 15%: 75 000. База после октября ровно 5 000 000.
     * Ноябрь, декабрь: 18%: 90 000.
     * Районная база: 100 000 в месяц, за год 1 200 000 — всё по 13%: 13 000 в месяц, пока основная идёт по 15–18%.
     * За год основная: 4 × 65 000 + 67 000 + 5 × 75 000 + 2 × 90 000 = 260 000 + 67 000 + 375 000 + 180 000 = 882 000;
     *   по шкале с 6 000 000: 2 400 000 × 13% + 2 600 000 × 15% + 1 000 000 × 18% = 312 000 + 390 000 + 180 000 = 882 000. Районная 156 000.
     */
    @Test fun thresholdInTheMiddleOfTheYear() {
        val e = engine(ym(1), job)
        val main = (1..12).map { e.slip(job, ym(it)).ndflMain }
        assertEquals(listOf(65_000L, 65_000L, 65_000L, 65_000L, 67_000L, 75_000L, 75_000L, 75_000L, 75_000L, 75_000L, 90_000L, 90_000L).map { rub(it) }, main)
        assertEquals(List(12) { rub(13_000) }, (1..12).map { e.slip(job, ym(it)).ndflDistrict })
        val may = e.slip(job, ym(5))
        assertEquals(rub(59_500), may.advanceNdfl)
        assertEquals(rub(450_000) - rub(59_500), may.advanceNet)
        // Вторая выплата: начислено 600 000 − НДФЛ 67 000 и 13 000 − аванс на руки 390 500 = 129 500.
        assertEquals(rub(129_500), may.salaryNet)
        assertEquals(Ndfl.yearTax(rub(6_000_000), rub(1_200_000)), (1..12).sumOf { e.slip(job, ym(it)).ndfl })
        assertEquals(rub(1_038_000), (1..12).sumOf { e.slip(job, ym(it)).ndfl })
    }

    /**
     * Отпускные входят в основную базу. Заработок за 12 месяцев 17 580 000: средний дневной 17 580 000 / 12 / 29,3 = 50 000.
     * Отпуск 22–23 мая (2 дня): 100 000, приходят 19 мая (за 3 дня).
     * Отпускные 19 мая: база до них 2 000 000 (январь–апрель), 100 000 по 13% = 13 000.
     * Май (база до зарплаты 2 100 000): остаток до порога 300 000 по 13% = 39 000, 200 000 по 15% = 30 000, всего 69 000;
     *   вместе с отпускными в мае 82 000 (без отпуска было бы 67 000 за 500 000; лишние 100 000 базы дали 15 000 сверху).
     *   Аванс 450 000: 300 000 по 13% = 39 000 и 150 000 по 15% = 22 500, налог с аванса 61 500; остаток 7 500.
     * Отпуск 3–4 июля, отпускные приходят 30 июня, в месяце после порога: 100 000 по 15% = 15 000.
     * База до июня: 2 000 000 + 100 000 (отпускные мая) + 500 000 (май) = 2 600 000; июнь: отпускные 15 000, потом зарплата 500 000 по 15% = 75 000.
     */
    @Test fun vacationInTheMonthOfCrossing() {
        val vacation = job.copy(vacations = listOf(Vacation(Date(2027, 5, 22), Date(2027, 5, 23)), Vacation(Date(2027, 7, 3), Date(2027, 7, 4))), earnings12 = rub(17_580_000))
        val e = engine(ym(1), vacation)
        val pays = e.vacationPays(vacation)
        assertEquals(listOf(rub(100_000), rub(100_000)), pays.map { it.gross })
        assertEquals(listOf(Date(2027, 5, 19), Date(2027, 6, 30)), pays.map { it.date })
        assertEquals(listOf(rub(13_000), rub(15_000)), pays.map { it.ndfl })
        val may = e.slip(vacation, ym(5))
        assertEquals(rub(69_000), may.ndflMain)
        assertEquals(rub(61_500), may.advanceNdfl)
        assertEquals(rub(82_000), pays[0].ndfl + may.ndflMain)
        assertEquals(rub(75_000), e.slip(vacation, ym(6)).ndflMain)
        // В листке выплат мая отпускные идут с тем же налогом.
        assertEquals(listOf(rub(13_000)), e.jobPayments(vacation, ym(5)).filter { it.title == "Отпускные" }.map { it.ndfl })
    }

    /**
     * Больничный 4–10 января 2027 (7 дней, нерабочие дни) входит в основную базу. Заработок введён за 2025 и 2026 по 1 460 000:
     * средний дневной (1 460 000 + 1 460 000) / 730 = 4 000; стаж 10 лет — 100%, минимум (МРОТ 27 093 × 24 / 730 × 1,2 = 1 068,87) меньше.
     * Работодатель, 3 дня: 12 000, приходит 25 января (аванс). СФР, 4 дня: 16 000, приходит 22 января (10 рабочих дней: 11–15 и 18–22).
     * НДФЛ по дате выплаты: СФР 22 января 16 000 × 13% = 2 080; работодатель 25 января 12 000 × 13% = 1 560.
     * База до мая: 28 000 + 4 × 500 000 = 2 028 000. Май: до порога 372 000 по 13% = 48 360, 128 000 по 15% = 19 200, всего 67 560 (без больничного 67 000).
     * Аванс 450 000: 372 000 по 13% = 48 360 и 78 000 по 15% = 11 700, налог с аванса 60 060; остаток месяца 7 500.
     */
    @Test fun sickBenefitIsInTheBase() {
        val sick = job.copy(seniorityMonths = 120, earningsByYear = mapOf(2025 to rub(1_460_000), 2026 to rub(1_460_000)),
            sick = listOf(SickLeave(Date(2027, 1, 4), Date(2027, 1, 10))))
        val e = engine(ym(1), sick)
        val p = e.sickPay(sick, sick.sick.first())
        assertEquals(rub(12_000), p.employerGross)
        assertEquals(rub(16_000), p.sfrGross)
        assertEquals(Date(2027, 1, 25), p.employerDate)
        assertEquals(Date(2027, 1, 22), p.sfrDate)
        assertEquals(rub(1_560), p.employerNdfl)
        assertEquals(rub(2_080), p.sfrNdfl)
        assertEquals(rub(65_000), e.slip(sick, ym(1)).ndflMain)
        val may = e.slip(sick, ym(5))
        assertEquals(rub(67_560), may.ndflMain)
        assertEquals(rub(60_060), may.advanceNdfl)
        assertEquals(rub(7_500), may.ndflMain - may.advanceNdfl)
    }

    /**
     * Учёт начат в июле 2027, до него введено: основная база 2 000 000, районная 4 950 000.
     * Июль: основная база до месяца 2 000 000: 400 000 по 13% = 52 000 и 100 000 по 15% = 15 000, всего 67 000; аванс 450 000: 52 000 + 50 000 × 15% = 7 500 = 59 500.
     *   Районная: до порога 5 000 000 осталось 50 000 по 13% = 6 500, остальные 50 000 по 15% = 7 500, всего 14 000.
     * Август: основная база 2 500 000 — всё по 15%: 75 000; районная 5 050 000 — всё по 15%: 15 000.
     * Июнь (зарплата приходит в июле) введённая база уже включает: основная до июня 2 000 000 − 500 000 = 1 500 000, 500 000 по 13% = 65 000;
     *   районная до июня 4 950 000 − 100 000 = 4 850 000, 100 000 по 13% = 13 000 (4 950 000 ещё ниже порога).
     */
    @Test fun manualBaseBeforeTheStartOfTracking() {
        val manual = job.copy(yearBaseMain = rub(2_000_000), yearBaseDistrict = rub(4_950_000))
        val e = engine(ym(7), manual)
        val jul = e.slip(manual, ym(7))
        assertEquals(rub(67_000), jul.ndflMain)
        assertEquals(rub(59_500), jul.advanceNdfl)
        assertEquals(rub(14_000), jul.ndflDistrict)
        val aug = e.slip(manual, ym(8))
        assertEquals(rub(75_000), aug.ndflMain)
        assertEquals(rub(15_000), aug.ndflDistrict)
        val jun = e.slip(manual, ym(6))
        assertEquals(rub(65_000), jun.ndflMain)
        assertEquals(rub(13_000), jun.ndflDistrict)
        // Без введённой базы те же месяцы считаются с нуля.
        val plain = engine(ym(7), job)
        assertEquals(rub(65_000), plain.slip(job, ym(7)).ndflMain)
        assertEquals(rub(13_000), plain.slip(job, ym(7)).ndflDistrict)
    }

    /** Работа начата с 1 июля 2027 — с начала учёта: дохода до неё не было, введённая база не берётся: 500 000 по 13% = 65 000, аванс 450 000 по 13% = 58 500. */
    @Test fun manualBaseIgnoredWhenWorkStartsWithTracking() {
        val started = job.copy(startedAt = Date(2027, 7, 1), yearBaseMain = rub(2_000_000), yearBaseDistrict = rub(4_950_000))
        val jul = engine(ym(7), started).slip(started, ym(7))
        assertEquals(rub(65_000), jul.ndflMain)
        assertEquals(rub(58_500), jul.advanceNdfl)
        assertEquals(rub(13_000), jul.ndflDistrict)
    }

    /**
     * «Работаю с» 1 марта 2027: январь и февраль без начислений и налога, база идёт с марта.
     * База после июня 4 × 500 000 = 2 000 000 (март–июнь): май и июнь по 13% = 65 000 (без «Работаю с» порог был бы в мае).
     * Июль: 400 000 по 13% = 52 000 и 100 000 по 15% = 15 000, всего 67 000.
     */
    @Test fun baseCountsFromWorkStart() {
        val started = job.copy(startedAt = Date(2027, 3, 1))
        val e = engine(ym(1), started)
        assertEquals(0L, e.slip(started, ym(1)).ndfl)
        assertEquals(0L, e.slip(started, ym(2)).ndfl)
        assertEquals(rub(65_000), e.slip(started, ym(5)).ndflMain)
        assertEquals(rub(65_000), e.slip(started, ym(6)).ndflMain)
        assertEquals(rub(67_000), e.slip(started, ym(7)).ndflMain)
    }

    /** У каждой работы своя база: вторая работа (оклад 100 000, без надбавок) в мае с базой 400 000 платит 13% = 13 000, пока у первой 67 000. */
    @Test fun eachJobHasItsOwnBase() {
        val second = Job("k", "Вторая", listOf(JobTerms(from = Date(2026, 1, 1), salary = rub(100_000))))
        val e = engine(ym(1), job, second)
        assertEquals(rub(67_000), e.slip(job, ym(5)).ndflMain)
        assertEquals(rub(13_000), e.slip(second, ym(5)).ndflMain)
        assertEquals(0L, e.slip(second, ym(5)).ndflDistrict)
    }

    /** Учебный пример ниже порога: числа не меняются. Октябрь 2026 — 7 800 + 2 808 (FIN-ADVANCE-NDFL); декабрь — полный месяц с базой ноября: 7 800 + 2 808. */
    @Test fun demoBelowThresholdKeepsNumbers() {
        assertEquals(rub(7_800), Demo.slip(YearMonth(2026, 10)).ndflMain)
        assertEquals(rub(2_808), Demo.slip(YearMonth(2026, 10)).ndflDistrict)
        assertEquals(rub(4_420), Demo.slip(YearMonth(2026, 10)).advanceNdfl)
        assertEquals(rub(7_800), Demo.slip(YearMonth(2026, 12)).ndflMain)
        assertEquals(rub(2_808), Demo.slip(YearMonth(2026, 12)).ndflDistrict)
        assertEquals(rub(2_947), Demo.slip(YearMonth(2027, 1)).advanceNdfl)
    }

    /** Новые поля: запись → чтение → то же самое; нулевые значения в файл не пишутся, старый файл читается с нулями. */
    @Test fun yearBaseRoundTrip() {
        val p = Demo.profile.copy(demo = false, jobs = listOf(Demo.job.copy(yearBaseMain = rub(1_500_000), yearBaseDistrict = rub(900_000))))
        val text = ProfileJson.write(p)
        assertEquals(p, ProfileJson.read(text))
        assertEquals(rub(1_500_000), ProfileJson.read(text).jobs.first().yearBaseMain)
        assertEquals(rub(900_000), ProfileJson.read(text).jobs.first().yearBaseDistrict)
        val plain = ProfileJson.write(Demo.profile)
        assertFalse(plain.contains("yearBase"))
        assertEquals(0L, ProfileJson.read(plain).jobs.first().yearBaseMain)
    }
}
