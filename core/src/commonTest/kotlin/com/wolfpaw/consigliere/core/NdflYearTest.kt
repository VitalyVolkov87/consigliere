package com.wolfpaw.consigliere.core

import com.wolfpaw.consigliere.core.store.ProfileJson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/**
 * Задача №27: НДФЛ по накопленной с 1 января базе (FIN-NDFL-YEAR, FIN-ADVANCE-NDFL).
 * Условия в большинстве тестов: оклад 500 000 (без премий), районный коэффициент 20% (100 000 в месяц, районная база),
 * аванс фиксированной суммой 450 000 (оклад целиком, без надбавок), поэтому числа не зависят от рабочих дней месяца:
 * полный месяц даёт основную базу 500 000 и районную 100 000. Аванс приходит 25-го (основная база 450 000), вторая часть
 * за прошлый месяц — 10-го (основная 50 000, районная 100 000). Отпуска и больничные ставятся на выходные и новогодние
 * дни (22–23 мая, 5–6 июня и 3–4 июля 2027 — суббота и воскресенье; 4–10 января 2027 — нерабочие), дни оклада они не уменьшают.
 * Шкала основной базы: 13% до 2,4 млн, 15% до 5 млн, 18% до 20 млн. Районной: 13% до 5 млн, 15% выше.
 * Доход входит в базу в день выплаты (ст. 223 п. 2 НК). НДФЛ выплаты = налог с накопленной базы после неё, округлённый до рубля,
 * минус налог с базы до неё (то есть минус удержанное раньше).
 */
class NdflYearTest {
    private val cal = ProductionCalendar.russia()
    private val terms = JobTerms(from = Date(2026, 1, 1), salary = rub(500_000), districtBp = 2000, advanceFixed = rub(450_000))
    private val job = Job("j", "Работа", listOf(terms))
    private fun ym(m: Int, y: Int = 2027) = YearMonth(y, m)
    private fun engine(start: YearMonth, vararg jobs: Job) = Engine(Profile(false, start, 0, jobs = jobs.toList()), cal)

    /**
     * Январь–ноябрь 2027 с начала года, без отпусков и больничных. Основная база растёт на 500 000 в месяц.
     * Январь–апрель: до 2 000 000 всё по 13%: 65 000 в месяц.
     * Май: до аванса 25 мая выплачено 2 000 000 (авансы января–апреля 4 × 450 000 и вторые части 4 × 50 000).
     *   Аванс 450 000: 400 000 до порога по 13% = 52 000 и 50 000 выше по 15% = 7 500, налог с аванса 59 500.
     *   Вторая часть 50 000 (10 июня) целиком по 15% = 7 500; за май 59 500 + 7 500 = 67 000.
     * Июнь–октябрь (база 2 500 000 … 4 500 000): всё по 15%: 75 000. База после октября 5 000 000.
     * Ноябрь: 18%: 90 000. Декабрь: аванс 450 000 по 18% = 81 000; вторая часть за декабрь выплачивается в январе 2028
     *   и входит в базу следующего года.
     * Районная база: 100 000 в месяц, вторая часть приходит в следующем месяце, за 11 месяцев 1 100 000 — всё по 13%: 13 000.
     * Выплаты 2027 года: основная база 12 × 450 000 + 11 × 50 000 = 5 950 000; по шкале 2 400 000 × 13% = 312 000,
     *   2 600 000 × 15% = 390 000, 950 000 × 18% = 171 000, всего 873 000 = 4 × 65 000 + 67 000 + 5 × 75 000 + 90 000 + 81 000.
     */
    @Test fun thresholdInTheMiddleOfTheYear() {
        val e = engine(ym(1), job)
        val main = (1..11).map { e.slip(job, ym(it)).ndflMain }
        assertEquals(listOf(65_000L, 65_000L, 65_000L, 65_000L, 67_000L, 75_000L, 75_000L, 75_000L, 75_000L, 75_000L, 90_000L).map { rub(it) }, main)
        assertEquals(List(11) { rub(13_000) }, (1..11).map { e.slip(job, ym(it)).ndflDistrict })
        assertEquals(rub(81_000), e.slip(job, ym(12)).advanceNdfl)
        val may = e.slip(job, ym(5))
        assertEquals(rub(59_500), may.advanceNdfl)
        assertEquals(rub(450_000) - rub(59_500), may.advanceNet)
        // Вторая выплата: начислено 600 000 − НДФЛ 67 000 и 13 000 − аванс на руки 390 500 = 129 500.
        assertEquals(rub(129_500), may.salaryNet)
        val paid = main.sum() + e.slip(job, ym(12)).advanceNdfl
        assertEquals(rub(873_000), paid)
        assertEquals(Ndfl.tax(0, rub(5_950_000), Ndfl.MAIN), paid)
        assertEquals(Ndfl.tax(0, rub(1_100_000), Ndfl.DISTRICT), (1..11).sumOf { e.slip(job, ym(it)).ndflDistrict })
    }

    /**
     * Налог выплаты считается с накопленной базы, а не округляется с каждого прироста: три выплаты по 1 003,80 при 13%.
     * Налог с накопленной: 130,494 → 130; 2 007,60 × 13% = 260,988 → 261; 3 011,40 × 13% = 391,482 → 391.
     * Налог выплат: 130, 261 − 130 = 131, 391 − 261 = 130, всего 391 (округление каждой выплаты отдельно дало бы 3 × 130 = 390).
     */
    @Test fun taxIsFromTheAccumulatedBase() {
        assertEquals(rub(130), Ndfl.tax(0, 100_380, Ndfl.MAIN))
        assertEquals(rub(131), Ndfl.tax(100_380, 100_380, Ndfl.MAIN))
        assertEquals(rub(130), Ndfl.tax(200_760, 100_380, Ndfl.MAIN))
        assertEquals(rub(391), Ndfl.tax(0, 301_140, Ndfl.MAIN))
    }

    /**
     * Отпускные входят в основную базу в день выплаты. Заработок за 12 месяцев 17 580 000: средний дневной 17 580 000 / 12 / 29,3 = 50 000.
     * Отпуск 22–23 мая (2 дня): 100 000, приходят 19 мая (за 3 дня). До этого выплачено 2 000 000 (январь–апрель): отпускные по 13% = 13 000.
     * Аванс 25 мая: база 2 100 000, до порога 300 000 по 13% = 39 000 и 150 000 по 15% = 22 500, налог с аванса 61 500.
     * Вторая часть за май 50 000 (10 июня) по 15% = 7 500: май 61 500 + 7 500 = 69 000, с отпускными 82 000
     *   (без отпуска было бы 67 000 за 500 000; лишние 100 000 базы дали 15 000 сверху).
     * Отпуск 3–4 июля, отпускные приходят 30 июня: к 25 июня выплачено 2 600 000, аванс 450 000 по 15% = 67 500, потом отпускные 100 000 по 15% = 15 000.
     * Июнь: аванс 67 500 и вторая часть 7 500, всего 75 000.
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
     * Доход входит в базу в день выплаты (ст. 223 п. 2 НК): аванс 25-го не видит отпускных, выплаченных 30-го того же месяца.
     * Оклад 440 000, аванс 400 000, без районной: до аванса 25 июня выплачено 5 × 400 000 + 5 × 40 000 = 2 200 000.
     * Аванс 400 000: 200 000 до порога по 13% = 26 000 и 200 000 по 15% = 30 000, всего 56 000
     *   (если бы отпускные 30 июня уже были в базе: с 2 300 000 это 100 000 × 13% + 300 000 × 15% = 58 000).
     * Отпускные 30 июня 100 000 (отпуск 3–4 июля): база 2 600 000, по 15% = 15 000. Вторая часть за июнь 40 000 (10 июля) по 15% = 6 000.
     */
    @Test fun advanceDoesNotSeeLaterVacation() {
        val own = Job("o", "Работа", listOf(JobTerms(from = Date(2026, 1, 1), salary = rub(440_000), advanceFixed = rub(400_000))),
            vacations = listOf(Vacation(Date(2027, 7, 3), Date(2027, 7, 4))), earnings12 = rub(17_580_000))
        val e = engine(ym(1), own)
        val vac = e.vacationPays(own).single()
        assertEquals(Date(2027, 6, 30), vac.date)
        assertEquals(rub(15_000), vac.ndfl)
        val june = e.slip(own, ym(6))
        assertEquals(rub(56_000), june.advanceNdfl)
        assertEquals(rub(56_000 + 6_000), june.ndflMain)
    }

    /**
     * Зарплата за декабрь, выплаченная 10 января (без переноса выплат), входит в базу нового года.
     * Вторая часть за декабрь 2026: основная 50 000 и районная 100 000. Это первая выплата 2027 года: 13% = 6 500 и 13 000, всего 19 500
     * (в базе 2026 года, где выплачено больше 5 млн, налог был бы выше).
     * Аванс за январь 25 января: база года 50 000 основной и 100 000 районной, ставки 13%: 450 000 × 13% = 58 500.
     */
    @Test fun decemberSalaryPaidInJanuaryIsInTheNewYear() {
        val noShift = job.copy(terms = listOf(terms.copy(shiftPayday = false)))
        val e = engine(ym(1), noShift)
        val pay = e.jobPayments(noShift, ym(1)).single { it.date == Date(2027, 1, 10) }
        assertEquals(rub(50_000 + 100_000), pay.gross)
        assertEquals(rub(19_500), pay.ndfl)
        assertEquals(rub(58_500), e.slip(noShift, ym(1)).advanceNdfl)
    }

    /**
     * Больничный 4–10 января 2027 (7 дней, нерабочие дни). Заработок введён за 2025 и 2026 по 1 460 000:
     * средний дневной (1 460 000 + 1 460 000) / 730 = 4 000; стаж 10 лет — 100%, минимум (МРОТ 27 093 × 24 / 730 × 1,2 = 1 068,87) меньше.
     * Работодатель, 3 дня: 12 000, приходит 25 января (аванс). СФР, 4 дня: 16 000, приходит 22 января (10 рабочих дней: 11–15 и 18–22).
     * Часть работодателя входит в базу работы: 12 000 × 13% = 1 560. Часть СФР в базу не входит: СФР удерживает 13% с выплаты, 16 000 × 13% = 2 080.
     * База до аванса мая: авансы января–апреля 1 800 000 + вторые части 200 000 + 12 000 больничного = 2 012 000.
     * Май: аванс 450 000: 388 000 до порога по 13% = 50 440 и 62 000 по 15% = 9 300, налог с аванса 59 740.
     *   Вторая часть 50 000 по 15% = 7 500; за май 59 740 + 7 500 = 67 240 (с 16 000 СФР в базе было бы 67 560).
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
        assertEquals(rub(67_240), may.ndflMain)
        assertEquals(rub(59_740), may.advanceNdfl)
        assertEquals(rub(7_500), may.ndflMain - may.advanceNdfl)
    }

    /**
     * Учёт начат в июле 2027, до него выплачено: основная база 3 000 000, районная 4 950 000.
     * Выплаты до июля: авансы января–июня 6 × 450 000 и вторые части за январь–май 5 × (50 000 основной и 100 000 районной):
     * основной 2 950 000, районной 500 000, введённое их покрывает. База до выплаты = введённая минус выплаты с неё и до начала учёта.
     * Июнь: аванс 25 июня при базе 3 000 000 − 450 000 = 2 550 000, всё по 15% = 67 500; вторая часть за июнь 10 июля (после начала учёта):
     *   основная 50 000 при 3 000 000 по 15% = 7 500, всего 75 000; районная 100 000 при 4 950 000: 50 000 по 13% = 6 500 и 50 000 по 15% = 7 500, 14 000.
     * Июль: аванс 25 июля при 3 050 000 по 15% = 67 500, вторая часть 7 500, всего 75 000; районная 100 000 при 5 050 000 по 15% = 15 000.
     * Без введённой базы те же выплаты считаются с нуля: аванс июля при 50 000 от июньской части 450 000 по 13% = 58 500, вторая часть 6 500, всего 65 000; районная 13 000.
     */
    @Test fun manualBaseBeforeTheStartOfTracking() {
        val manual = job.copy(yearBaseMain = rub(3_000_000), yearBaseDistrict = rub(4_950_000))
        val e = engine(ym(7), manual)
        val jun = e.slip(manual, ym(6))
        assertEquals(rub(75_000), jun.ndflMain)
        assertEquals(rub(67_500), jun.advanceNdfl)
        assertEquals(rub(14_000), jun.ndflDistrict)
        val jul = e.slip(manual, ym(7))
        assertEquals(rub(75_000), jul.ndflMain)
        assertEquals(rub(67_500), jul.advanceNdfl)
        assertEquals(rub(15_000), jul.ndflDistrict)
        // Без введённой базы те же месяцы считаются с нуля.
        val plain = engine(ym(7), job).slip(job, ym(7))
        assertEquals(rub(65_000), plain.ndflMain)
        assertEquals(rub(58_500), plain.advanceNdfl)
        assertEquals(rub(13_000), plain.ndflDistrict)
    }

    /**
     * Из введённой базы до начала учёта вычитаются все выплаты после даты выплаты: и отпускные, и больничный работодателя, и авансы,
     * и вторые части, а не только начисления по листкам. Оклад 100 000, аванс 90 000, учёт с июля 2027, введено 2 550 000.
     * Выплаты июня: отпускные 2 июня 100 000 (отпуск 5–6 июня, средний дневной 50 000), вторая часть за май 10 июня 10 000, аванс 25 июня 90 000.
     * База после отпускных 2 550 000 − 90 000 − 10 000 = 2 450 000, до них 2 350 000: 50 000 по 13% = 6 500 и 50 000 по 15% = 7 500, отпускные 14 000.
     * Аванс 25 июня при 2 460 000 по 15% = 13 500; вторая часть за июнь 10 июля при 2 550 000: 10 000 × 15% = 1 500; июнь 15 000.
     * Больничный 4–10 января: работодатель 12 000 приходит 25 января, после аванса. После него до июля выплачено 5 × 10 000 (вторые части),
     *   100 000 (отпускные) и 5 × 90 000 (авансы февраля–июня), всего 600 000: база до него 2 550 000 − 12 000 − 600 000 = 1 938 000, по 13% = 1 560.
     */
    @Test fun manualBaseMinusVacationAndSickBeforeStart() {
        val own = Job("o", "Работа", listOf(JobTerms(from = Date(2026, 1, 1), salary = rub(100_000), advanceFixed = rub(90_000))),
            vacations = listOf(Vacation(Date(2027, 6, 5), Date(2027, 6, 6))), earnings12 = rub(17_580_000), seniorityMonths = 120,
            earningsByYear = mapOf(2025 to rub(1_460_000), 2026 to rub(1_460_000)), sick = listOf(SickLeave(Date(2027, 1, 4), Date(2027, 1, 10))),
            yearBaseMain = rub(2_550_000))
        val e = engine(ym(7), own)
        val vac = e.vacationPays(own).single()
        assertEquals(Date(2027, 6, 2), vac.date)
        assertEquals(rub(100_000), vac.gross)
        assertEquals(rub(14_000), vac.ndfl)
        val jun = e.slip(own, ym(6))
        assertEquals(rub(13_500), jun.advanceNdfl)
        assertEquals(rub(15_000), jun.ndflMain)
        assertEquals(rub(1_560), e.sickPay(own, own.sick.first()).employerNdfl)
    }

    /**
     * Пояснение к НДФЛ: база с начала года до первой и после последней выплаты месяца и ставки по ней.
     * Май: до аванса 25 мая выплачено 2 000 000, после второй части (10 июня) 2 000 000 + 450 000 + 50 000 = 2 500 000: порог 2 400 000 пройден, ставки 13% и 15%.
     * Районная: вторые части января–апреля 4 × 100 000 = 400 000 до аванса и 500 000 после второй части за май, одна ставка 13%.
     * Ровно на пороге (2 400 000 → 2 500 000) ставка одна, 15%.
     */
    @Test fun baseAndRatesForTheExplanation() {
        val e = engine(ym(1), job)
        val may = e.ndflYear(job, ym(5))
        assertEquals(rub(2_000_000), may.mainFrom)
        assertEquals(rub(2_500_000), may.mainTo)
        assertEquals(listOf(1300, 1500), Ndfl.rates(may.mainFrom, may.mainTo, Ndfl.MAIN))
        assertEquals(listOf(rub(2_400_000)), Ndfl.crossed(may.mainFrom, may.mainTo, Ndfl.MAIN))
        assertEquals(rub(400_000), may.districtFrom)
        assertEquals(rub(500_000), may.districtTo)
        assertEquals(listOf(1300), Ndfl.rates(may.districtFrom, may.districtTo, Ndfl.DISTRICT))
        assertEquals(listOf(1500), Ndfl.rates(rub(2_400_000), rub(2_500_000), Ndfl.MAIN))
        assertEquals(emptyList(), Ndfl.crossed(rub(2_400_000), rub(2_500_000), Ndfl.MAIN))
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
