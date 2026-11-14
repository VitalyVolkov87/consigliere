package com.wolfpaw.consigliere.core

import com.wolfpaw.consigliere.core.store.ProfileJson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Задача №16: средний заработок для отпускных и окончание работы (FIN-VACATION-PAY, FIN-SICK, FIN-ARCHIVE, FIN-NDFL-YEAR).
 * Все числа посчитаны вручную, расчёт в комментариях. Средний дневной за 12 месяцев: начислено × 100 / (29,3 × 100 × месяцы),
 * то есть в копейках divRound(начислено × 100, 2930 × месяцы), для полных 12 месяцев делитель 35 160.
 */
class AvgEarningsTest {
    private val nov = YearMonth(2026, 11)
    private companion object { const val SHIFT_AVG_HOUR = 41_758L }
    private val vac = Vacation(Date(2026, 11, 23), Date(2026, 11, 29))
    private fun engine(vararg jobs: Job) = Engine(Profile(false, nov, 0, jobs = jobs.toList()))

    // ---------- Отпуск после повышения оклада ----------

    // Оклад 50 000, с 1 апреля 2026 повышен до 60 000 для всех. Отпуск 23–29 ноября 2026, расчётный период ноябрь 2025 – октябрь 2026.
    // С коэффициентом 60/50 (п. 16 ПП 922): ноябрь 2025 – март 2026 по 50 000 × 1,2 = 60 000, апрель – октябрь по 60 000 → 12 × 60 000 = 720 000.
    // Средний дневной = 72 000 000 коп × 100 / 35 160 = 204 778 коп (2 047,78); отпускные 7 дней = 1 433 446 коп (14 334,46).
    // Приходят за 3 дня: пятница 20 ноября.
    @Test fun vacationAfterCompanyRaise() {
        val job = Job("j", "Работа", listOf(JobTerms(Date(2025, 1, 1), rub(50_000)), JobTerms(Date(2026, 4, 1), rub(60_000), raiseForAll = true)), listOf(vac))
        val e = engine(job)
        assertEquals(rub(720_000), e.earnings12(job, vac))
        assertEquals(204_778L, e.avgDaily(job, vac))
        assertEquals(Engine.AvgBasis.PERIOD, e.avgBasis(job, vac))
        val pay = e.vacationPays(job).single()
        assertEquals(1_433_446L, pay.gross)
        assertEquals(Date(2026, 11, 20), pay.date)

        // Личное повышение (без признака «для всех») коэффициента не даёт: 5 × 50 000 + 7 × 60 000 = 670 000 → 6 700 000 000 / 35 160 = 190 557 коп.
        val personal = job.copy(terms = job.terms.map { it.copy(raiseForAll = false) })
        val ep = engine(personal)
        assertEquals(rub(670_000), ep.earnings12(personal, vac))
        assertEquals(190_557L, ep.avgDaily(personal, vac))
    }

    // Отпускные за 3 дня до начала; выходной или праздник — в рабочий день до него (FIN-VACATION-PAY).
    @Test fun vacationComesThreeDaysBefore() {
        val job = Job("j", "Работа", listOf(JobTerms(Date(2025, 1, 1), rub(50_000))), listOf(vac))
        val pr = Payroll(ProductionCalendar.russia(), job.terms)
        assertEquals(Date(2026, 11, 20), pr.vacationDate(vac))                                              // пн 23 ноября − 3 дня = пт 20 ноября
        assertEquals(Date(2026, 11, 20), pr.vacationDate(Vacation(Date(2026, 11, 24), Date(2026, 11, 30)))) // вт 24 ноября − 3 = суббота 21 → пятница 20
        val noShift = Payroll(ProductionCalendar.russia(), job.terms.map { it.copy(shiftPayday = false) })
        assertEquals(Date(2026, 11, 21), noShift.vacationDate(Vacation(Date(2026, 11, 24), Date(2026, 11, 30))))
        assertEquals(Date(2026, 11, 20), engine(job).vacationPays(job).single().date)
    }

    // ---------- Неполный год работы, ввод суммы ----------

    // Работаю с 16 марта 2026, учёт начат в ноябре 2026. Месяцы до начала учёта приложение не считало: введено 760 000 за период
    // 16 марта – 31 октября (230 дней: март 16, апрель 30, май 31, июнь 30, июль 31, август 31, сентябрь 30, октябрь 31).
    // Доли по дням: март 5 286 957, апрель 9 913 043, май 10 243 478, июнь 9 913 043, июль 10 243 478, август 10 243 478, сентябрь 9 913 043,
    // октябрь 10 243 480 (остаток копеек в последнем месяце, вместе ровно 76 000 000 коп).
    // Дни периода: март 16 дней → 2930 × 16 / 31 = 1512 (сотых), семь полных месяцев 7 × 2930 = 20 510, вместе 22 022.
    // Средний дневной = 76 000 000 × 100 / 22 022 = 345 109 коп (3 451,09); отпускные 7 дней = 2 415 763 коп.
    @Test fun partialYearWithEnteredEarnings() {
        val job = Job("j", "Работа", listOf(JobTerms(Date(2026, 1, 1), rub(100_000))), listOf(vac), startedAt = Date(2026, 3, 16), earningsBefore = rub(760_000))
        val e = engine(job)
        assertEquals((3..10).map { YearMonth(2026, it) }, e.priorMonths(job))
        assertEquals(listOf(5_286_957L, 9_913_043L, 10_243_478L, 9_913_043L, 10_243_478L, 10_243_478L, 9_913_043L, 10_243_480L), e.priorMonths(job).map { e.priorShare(job, it) })
        assertEquals(rub(760_000), e.priorMonths(job).sumOf { e.priorShare(job, it) })
        assertEquals(rub(760_000), e.earnings12(job, vac))
        assertEquals(rub(760_000), e.earningsBeforeIn(job, vac))
        assertEquals(345_109L, e.avgDaily(job, vac))
        assertEquals(2_415_763L, e.vacationPays(job).single().gross)

        // Отпуск в июне 2027: период июнь 2026 – май 2027 захватывает только часть введённого периода, июнь – октябрь:
        // 9 913 043 + 10 243 478 + 10 243 478 + 9 913 043 + 10 243 480 = 50 556 522.
        assertEquals(50_556_522L, e.earningsBeforeIn(job, Vacation(Date(2027, 6, 14), Date(2027, 6, 20))))

        // Без ввода месяцы до начала учёта считает приложение по условиям: другое число, не введённая сумма.
        val plain = job.copy(earningsBefore = 0)
        assertTrue(engine(plain).earnings12(plain, vac) != rub(760_000))
        assertEquals(0L, engine(plain).earningsBeforeIn(plain, vac))
    }

    // Работа начата после начала учёта: введённая сумма не нужна и не берётся.
    @Test fun enteredEarningsIgnoredWhenWorkStartedLater() {
        val job = Job("j", "Работа", listOf(JobTerms(Date(2026, 1, 1), rub(100_000))), startedAt = Date(2026, 11, 2), earningsBefore = rub(760_000))
        assertEquals(emptyList<YearMonth>(), engine(job).priorMonths(job))
    }

    // ---------- Месяц с больничным в расчётном периоде ----------

    // Оклад 100 000, больничный 8–19 июня 2026 (12 календарных дней, рабочих 9 из 21: 12 июня праздник). За июнь начислено
    // 100 000 × 12 / 21 = 5 714 286 коп; остальные 11 месяцев по 10 000 000 коп. Начислено 115 714 286 коп.
    // Дни периода: июнь 30 − 12 = 18 → 2930 × 18 / 30 = 1758; 11 × 2930 = 32 230; вместе 33 988.
    // Средний дневной = 115 714 286 × 100 / 33 988 = 340 456 коп (3 404,56); без исключения дней было бы 329 108.
    // Отпускные 7 дней = 2 383 192 коп.
    @Test fun sickMonthInVacationPeriod() {
        val job = Job("j", "Работа", listOf(JobTerms(Date(2025, 1, 1), rub(100_000))), listOf(vac), sick = listOf(SickLeave(Date(2026, 6, 8), Date(2026, 6, 19))))
        val e = engine(job)
        assertEquals(5_714_286L, e.slip(job, YearMonth(2026, 6)).gross)
        assertEquals(115_714_286L, e.earnings12(job, vac))
        assertEquals(340_456L, e.avgDaily(job, vac))
        assertEquals(2_383_192L, e.vacationPays(job).single().gross)
        assertEquals(329_108L, divRound(e.earnings12(job, vac) * 10, 12L * 293))
    }

    // Вахтовая надбавка в средний не входит (FIN-SCHEDULE): в начислено месяца её нет, только в строке «вахта».
    @Test fun watchAllowanceIsNotInAverage() {
        val job = Job("j", "Вахта", listOf(JobTerms(Date(2026, 1, 1), 0, hourlyRate = rub(400), watchDaily = rub(1_500))), listOf(vac),
            mode = "watch", hourly = true, cycle = Cycle(15, 15, 720, 0, 2000, Date(2026, 10, 1)))
        val e = engine(job)
        assertEquals(rub(24_000), e.slip(job, YearMonth(2026, 10)).watch)
        val window = generateSequence(YearMonth(2026, 10)) { it.prev() }.take(12).toList()
        assertEquals(window.sumOf { e.slip(job, it).gross }, e.earnings12(job, vac))
    }

    // ---------- Окончание работы: компенсация отпуска ----------

    // Работа с 1 марта 2025 по 30 ноября 2026, оклад 100 000, аванс 40 000. Расчётный период ноябрь 2025 – октябрь 2026: 12 × 100 000,
    // средний дневной = 12 000 000 000 / 35 160 = 341 297 коп (3 412,97).
    // Отработано 21 месяц (с 1 марта 2025 по 30 ноября 2026 ровно, излишка нет). Положено 28 × 21 / 12 = 49 дней (4 900 сотых).
    // Использовано: отпуск 2–15 июня 2025 — 14 дней и ещё 28 дней до начала учёта = 42. Не использовано 7 дней.
    // Компенсация = 341 297 × 7 = 2 389 079 коп (23 890,79).
    // НДФЛ: база года с начала учёта до этой выплаты: зарплата за октябрь 60 000 + аванс ноября 40 000 + зарплата за ноябрь 60 000 = 160 000.
    // Налог с 183 890,79 = 23 905,80 → 23 906, с 160 000 = 20 800, разница 3 106 (310 600 коп). На руки 20 784,79.
    // Окончательный расчёт приходит в последний рабочий день, 30 ноября 2026 (ст. 140 ТК), а не 10 декабря: 60 000 + 23 890,79 = 83 890,79.
    private val ended = Job("j", "Работа", listOf(JobTerms(Date(2025, 1, 1), rub(100_000), advanceFixed = rub(40_000))),
        listOf(Vacation(Date(2025, 6, 2), Date(2025, 6, 15))), startedAt = Date(2025, 3, 1), endedOn = Date(2026, 11, 30), vacationUsedBefore = 28)
    private fun lastPay(job: Job) = engine(job).jobPayments(job, nov).single { it.ref == "salary:j:2026-11" }

    @Test fun compensationForUnusedVacation() {
        val e = engine(ended)
        val st = e.settlement(ended)!!
        assertEquals(341_297L, st.avgDaily)
        assertEquals(21, st.months)
        assertEquals(4_900L, st.earnedHundredths)
        assertEquals(42, st.usedDays)
        assertEquals(700L, st.unusedHundredths)
        assertEquals(2_389_079L, st.compensation)
        assertEquals(0L, st.severance)

        val pay = lastPay(ended)
        val comp = pay.extras.single()
        assertEquals("Компенсация отпуска", comp.title)
        assertEquals(2_389_079L, comp.gross)
        assertEquals(310_600L, comp.ndfl)
        assertEquals(Date(2026, 11, 30), pay.date)
        assertEquals(6_000_000L + 2_389_079L, pay.gross)
        assertEquals(780_000L + 310_600L, pay.ndfl)       // НДФЛ зарплаты за ноябрь 7 800 + с компенсации 3 106
        assertEquals(6_000_000L - 780_000L + 2_389_079L - 310_600L, pay.net)
        assertEquals(pay.net, e.incomes(nov).single { it.ref == pay.ref }.amount)
        assertEquals(6_000_000L, pay.ownGross)
    }

    // Излишек в половину месяца и больше считается месяцем, меньше — отбрасывается (п. 35 Правил 1930 г.: «не менее половины»).
    @Test fun workedMonthsRounding() {
        assertEquals(21, Settle.workedMonths(Date(2025, 3, 1), Date(2026, 11, 30)))
        assertEquals(7, Settle.workedMonths(Date(2026, 1, 1), Date(2026, 7, 16)))   // 6 месяцев и 16 дней из 31: больше половины
        assertEquals(6, Settle.workedMonths(Date(2026, 1, 1), Date(2026, 7, 15)))   // 15 из 31: меньше половины
        assertEquals(6, Settle.workedMonths(Date(2026, 1, 1), Date(2026, 6, 15)))   // 5 месяцев и 15 дней из 30: ровно половина → месяц
        assertEquals(5, Settle.workedMonths(Date(2026, 1, 1), Date(2026, 6, 14)))   // 14 из 30: меньше
        assertEquals(1, Settle.workedMonths(Date(2026, 1, 31), Date(2026, 2, 28)))  // с 31 января по 28 февраля — полный месяц
        assertEquals(0, Settle.workedMonths(Date(2026, 3, 1), Date(2026, 3, 10)))
        // Дни: 28 в год за 7 месяцев = 16,33 дня (1 633 сотых), использовано 10 → 6,33.
        assertEquals(633L, Settle.unusedHundredths(28, 7, 10))
        assertEquals(0L, Settle.unusedHundredths(28, 7, 30))
    }

    @Test fun compensationNeedsWorkStartAndNeverNegative() {
        // «Работаю с» не указано: месяцы работы неизвестны, компенсации нет.
        val noStart = ended.copy(startedAt = null)
        assertEquals(0L, engine(noStart).settlement(noStart)!!.compensation)
        assertTrue(lastPay(noStart).extras.isEmpty())
        // Использовано больше положенного: компенсация 0, назад ничего не берётся.
        val over = ended.copy(vacationUsedBefore = 60)
        assertEquals(0L, engine(over).settlement(over)!!.compensation)
        assertEquals(6_000_000L, lastPay(over).gross)
        // Работа не закончена: расчёта нет.
        val open = ended.copy(endedOn = null, endedEnteredOn = null)
        assertNull(engine(open).settlement(open))
        // Своё число дней в год: 35 дней (28 + 7 дополнительных) за 21 месяц = 61,25 дня, использовано 42 → 19,25 дня.
        val north = ended.copy(vacationDaysYear = 35)
        assertEquals(1_925L, engine(north).settlement(north)!!.unusedHundredths)
    }

    // ---------- Окончание работы: выходное пособие ----------

    // Работа без отпуска в календаре (14 дней июня 2025 вынесены в «уже были»: использовано по-прежнему 42), чтобы заработок 2025 года
    // был ровно 10 месяцев × 100 000 = 1 000 000 (март – декабрь 2025).
    private val plain = ended.copy(vacations = emptyList(), vacationUsedBefore = 42, vacationDaysYear = 0)

    // Предел без НДФЛ по ПП 1540: заработок за 2 года до года окончания (2024 и 2025) ÷ 730 × 30,4, не меньше МРОТ; × 3.
    // 2024: работы ещё не было, 0; 2025: 1 000 000. Средний месячный = 100 000 000 коп × 304 / (10 × 730) = 4 164 383,56 коп (41 643,84).
    // Три средних: 100 000 000 × 304 × 3 / 7 300 = 12 493 150,68 → 12 493 151 коп = 124 931,51 (одно округление на всю сумму).
    // Средний за рабочий день (п. 9 ПП 922): за 12 месяцев ноябрь 2025 – октябрь 2026 начислено 12 × 100 000 = 120 000 000 коп,
    // рабочих дней 247 (ноя 19, дек 23, янв 15, фев 19, мар 21, апр 22, май 19, июн 21, июл 23, авг 21, сен 22, окт 22).
    // 120 000 000 / 247 = 485 829,96 → 485 830 коп (4 858,30). Это не 29,3: 341 297.
    @Test fun severanceLimitByAverageOfTwoYears() {
        val job = plain.copy(severanceDays = 22)
        val st = engine(job).settlement(job)!!
        assertEquals(12_493_151L, st.severanceLimit)
        assertEquals(4_164_384L, st.limitMonthly)
        assertEquals(3, st.freeMonths)
        // Пособие 22 рабочих дня (с 1 по 30 декабря 2026 по графику: 22 дня, 31 декабря — праздник) = 22 × 485 830 = 10 688 260 (106 882,60): в пределе, НДФЛ нет.
        assertEquals(485_830L, st.severanceAvg)
        assertEquals(22, st.severanceDays)
        assertEquals(22, engine(job).severanceDefaultDays(job, Date(2026, 11, 30)))
        assertEquals(10_688_260L, st.severance)
        assertEquals(0L, st.severanceTaxable)
        assertEquals(0L, lastPay(job).extras.single().ndfl)
    }

    // Пособие 60 рабочих дней = 60 × 485 830 = 29 149 800 (291 498,00): облагается 29 149 800 − 12 493 151 = 16 656 649 (166 566,49).
    // База до выплаты 160 000: налог с 326 566,49 = 42 453,64 → 42 454, с 160 000 = 20 800, НДФЛ 21 654 = 2 165 400 коп.
    @Test fun severanceByAverageWorkDaysOverLimit() {
        val job = plain.copy(severanceDays = 60)
        val st = engine(job).settlement(job)!!
        assertEquals(29_149_800L, st.severance)
        assertEquals(16_656_649L, st.severanceTaxable)
        assertEquals(2_165_400L, lastPay(job).extras.single().ndfl)
        // Сумма важнее дней.
        val both = plain.copy(severanceSum = rub(100_000), severanceDays = 60)
        assertEquals(rub(100_000), engine(both).settlement(both)!!.severance)
    }

    // Пособие суммой 400 000: без НДФЛ 124 931,51, облагается 275 068,49. База 160 000 → 435 068,49: налог 56 558,90 → 56 559 − 20 800 = 35 759.
    @Test fun severanceSumOverThreeAveragesOfTwoYears() {
        val job = plain.copy(severanceSum = rub(400_000))
        val st = engine(job).settlement(job)!!
        assertEquals(12_493_151L, st.severanceFree)
        assertEquals(27_506_849L, st.severanceTaxable)
        val pay = lastPay(job)
        assertEquals(40_000_000L, pay.extras.single().gross)
        assertEquals(3_575_900L, pay.extras.single().ndfl)
        assertEquals(46_000_000L, pay.gross)
    }

    // Компенсация и пособие вместе: обе строки в последней зарплате, налог по накопленной базе подряд.
    // База 160 000 → компенсация 23 890,79 (НДФЛ 3 106) → база 183 890,79; пособие 400 000: облагается 275 068,49, база 458 959,28:
    // налог 59 664,71 → 59 665, с 183 890,79 = 23 906 → 35 759.
    @Test fun compensationAndSeveranceTogether() {
        val job = plain.copy(vacationDaysYear = 28, severanceSum = rub(400_000))
        val pay = lastPay(job)
        assertEquals(listOf("Компенсация отпуска", "Выходное пособие"), pay.extras.map { it.title })
        assertEquals(listOf(310_600L, 3_575_900L), pay.extras.map { it.ndfl })
        assertEquals(6_000_000L + 2_389_079L + 40_000_000L, pay.gross)
    }

    // Предел не меньше МРОТ: работа с 1 января 2026, окончание 30 ноября 2026 — в 2024 и 2025 заработка нет, берётся МРОТ 2026 27 093 × 3 = 81 279.
    // Район Крайнего Севера или приравненный (отметка работы, а без неё — северная надбавка): × 6 = 162 558.
    @Test fun severanceLimitMinimumWageAndFarNorth() {
        val job = plain.copy(startedAt = Date(2026, 1, 1), severanceSum = rub(100_000))
        fun limit(j: Job) = engine(j).settlement(j)!!.severanceLimit
        assertEquals(rub(81_279), limit(job))
        assertEquals(rub(162_558), limit(job.copy(farNorth = true)))
        assertEquals(6, engine(job.copy(farNorth = true)).settlement(job.copy(farNorth = true))!!.freeMonths)
        // Не отмечено, но есть северная надбавка: шесть. Отмечено «нет» — три, даже с надбавкой.
        val north = job.copy(terms = listOf(job.terms[0].copy(northBp = 5000)))
        assertEquals(rub(162_558), limit(north))
        assertEquals(rub(81_279), limit(north.copy(farNorth = false)))
        // Облагается сверх предела: 100 000 − 81 279 = 18 721; с отметкой «Север» пособие 100 000 меньше 162 558 — не облагается.
        assertEquals(rub(18_721), engine(job).settlement(job)!!.severanceTaxable)
        assertEquals(0L, engine(job.copy(farNorth = true)).settlement(job.copy(farNorth = true))!!.severanceTaxable)
        assertEquals(Settle.freeMonths(true), 6)
        assertEquals(Settle.freeMonths(false), 3)
    }

    // Больничные и отпуска без сохранения исключаются из 730 дней. Заработок 2025 введён вручную 1 000 000, больничный 1–30 апреля 2025 (30 дней),
    // без сохранения 29 апреля – 3 мая 2025 (5 дней, из них 2 пересекаются с больничным: всего 33 дня): делитель 730 − 33 = 697.
    // Три средних: 100 000 000 × 304 × 3 / (10 × 697) = 91 200 000 000 / 6 970 = 13 084 648,49 → 13 084 648 коп (130 846,48).
    // Заработок выше предельной базы режется: 2025 — 2 759 000, при 3 000 000 за год считается 2 759 000.
    @Test fun severanceLimitExcludesSickAndUnpaidDays() {
        val job = plain.copy(earningsByYear = mapOf(2025 to rub(1_000_000)), severanceSum = rub(1),
            sick = listOf(SickLeave(Date(2025, 4, 1), Date(2025, 4, 30))), unpaid = listOf(UnpaidLeave(Date(2025, 4, 29), Date(2025, 5, 3))))
        assertEquals(13_084_648L, engine(job).settlement(job)!!.severanceLimit)
        val big = job.copy(earningsByYear = mapOf(2025 to rub(3_000_000)))
        assertEquals(36_100_545L, engine(big).settlement(big)!!.severanceLimit)   // 275 900 000 × 304 × 3 / 6 970
    }

    // Вахта (суммированный учёт, п. 13 ПП 922): средний часовой × часы смен пособия. Ставка 400 ₽/час, смена 12 часов, цикл 2 через 2 с 1 октября 2026,
    // праздничные смены оплачиваются вдвое.
    // За 12 месяцев ноябрь 2025 – октябрь 2026 смен 182, из них праздничных 8 (4 ноября, 1–8 января без выходных цикла, 23 февраля, 8 марта, 1 и 9 мая, 12 июня — те, что попали на рабочие дни цикла).
    // Начислено 400 × 12 × (182 + 8) = 912 000 ₽ = 91 200 000 коп; часов 182 × 12 = 2 184 (131 040 минут). Средний часовой = 91 200 000 / 2 184 = 41 758,24 → 41 758 коп (417,58).
    // Пособие 5 смен с 1 декабря 2026 = 60 часов: 41 758 × 60 = 2 505 480 коп (25 054,80).
    @Test fun severanceByAverageHourForShiftWork() {
        val job = Job("j", "Смены", listOf(JobTerms(Date(2025, 1, 1), 0, hourlyRate = rub(400))), mode = "shift", hourly = true,
            cycle = Cycle(2, 2, 720, 0, 2000, Date(2026, 10, 1)), startedAt = Date(2025, 1, 1), endedOn = Date(2026, 11, 30), severanceDays = 5, vacationDaysYear = 0)
        val st = engine(job).settlement(job)!!
        assertTrue(st.severanceByHours)
        assertEquals(5, st.severanceDays)
        assertEquals(5 * 720L, st.severanceMinutes)
        assertEquals(SHIFT_AVG_HOUR, st.severanceAvg)
        assertEquals(divRound(SHIFT_AVG_HOUR * 3_600, 60), st.severance)
    }

    // ---------- Окончательный расчёт в последний рабочий день ----------

    // Увольнение в пятницу 5 декабря 2025, оклад 100 000, аванс 40 000 (25-го), работа с 1 марта 2025, учёт с ноября 2025.
    // Зарплата за ноябрь (обычно 10 декабря) приходит 5 декабря: 100 000 − аванс 40 000 = 60 000. Зарплата за декабрь: 1–5 декабря, 5 рабочих дней
    // из 23, 100 000 × 5 / 23 = 21 739,13, аванса нет. Компенсация: 9 месяцев (Mar–Dec 5: 9 мес. и 5 дней из 31 — меньше половины), 28 × 9 / 12 = 21 день,
    // использован 1, 20 дней × средний 3 412,97 (900 000 / (9 × 29,3) = 341 297 коп) = 6 825 940 (68 259,40). Всё в один день, 5 декабря.
    // НДФЛ по накопленной базе (зарплата за октябрь 60 000 + аванс 40 000 + зарплата за ноябрь 60 000 = 160 000):
    // за ноябрь: 20 800 − 13 000 = 7 800; за декабрь: с 181 739,13 налог 23 626,09 → 23 626 − 20 800 = 2 826; компенсация: с 249 998,53 налог 32 499,81 → 32 500 − 23 626 = 8 874.
    @Test fun finalSettlementOnLastWorkingDay() {
        val job = Job("j", "Работа", listOf(JobTerms(Date(2025, 1, 1), rub(100_000), advanceFixed = rub(40_000))), startedAt = Date(2025, 3, 1),
            endedOn = Date(2025, 12, 5), vacationUsedBefore = 1)
        val e = Engine(Profile(false, YearMonth(2025, 11), 0, jobs = listOf(job)))
        val dec5 = Date(2025, 12, 5)
        val pays = e.jobPayments(job, YearMonth(2025, 12))
        val nov = pays.single { it.ref == "salary:j:2025-11" }
        val dec = pays.single { it.ref == "salary:j:2025-12" }
        assertEquals(dec5, nov.date)
        assertEquals(6_000_000L, nov.gross)
        assertEquals(780_000L, nov.ndfl)
        assertEquals(dec5, dec.date)
        assertEquals(2_173_913L + 6_825_940L, dec.gross)
        assertEquals(282_600L + 887_400L, dec.ndfl)
        assertEquals(listOf(6_825_940L), dec.extras.map { it.gross })
        assertEquals(887_400L, dec.extras.single().ndfl)
        assertEquals(dec5, e.settlement(job)!!.lastDay)
        assertEquals(2, pays.count { it.gross > 0 })   // аванс за декабрь есть, но с нулём
        // В январе выплат нет: остальное уже пришло 5 декабря.
        assertTrue(e.jobPayments(job, YearMonth(2026, 1)).isEmpty())
        // Выплаты и их налог по дате: расчёт в плане декабря, в нём же НДФЛ с накопленной базы (их разбор в слипе).
        assertEquals(dec5, e.slip(job, YearMonth(2025, 11)).salaryDate)
        assertEquals(dec5, e.slip(job, YearMonth(2025, 12)).salaryDate)
        assertEquals(520_000L + 780_000L, e.slip(job, YearMonth(2025, 11)).ndfl)   // аванс 25 ноября 5 200 и зарплата 5 декабря 7 800
        assertEquals(282_600L, e.slip(job, YearMonth(2025, 12)).ndfl)
        // Без окончания зарплата за ноябрь приходит как обычно 10 декабря.
        val open = job.copy(endedOn = null, endedEnteredOn = null)
        assertEquals(Date(2025, 12, 10), Engine(Profile(false, YearMonth(2025, 11), 0, jobs = listOf(open))).slip(open, YearMonth(2025, 11)).salaryDate)
    }

    // ---------- Стаж для компенсации: дни без сохранения сверх 14 ----------

    // Работа с 1 марта 2025 (рабочие годы 1 марта – 28 февраля), последний день 30 ноября 2026. Без сохранения 1–30 сентября 2025 (30 дней) —
    // сверх 14 дней 16 не входят в стаж: конец стажа 30 ноября − 16 = 14 ноября. Месяцы: 20 полных (по 31 октября) и 14 дней из 30 — меньше половины: 20.
    // Положено 28 × 20 / 12 = 46,67 дня (4 667 сотых), использовано 42, не использовано 4,67 (467 сотых).
    // Компенсация = 341 297 × 467 / 100 = 1 593 856,99 → 1 593 857 коп (15 938,57). Без этой правки: 21 месяц и 7 дней.
    @Test fun seniorityWithoutUnpaidOver14Days() {
        val job = ended.copy(unpaid = listOf(UnpaidLeave(Date(2025, 9, 1), Date(2025, 9, 30))))
        val st = engine(job).settlement(job)!!
        assertEquals(16, st.unpaidExcess)
        assertEquals(20, st.months)
        assertEquals(467L, st.unusedHundredths)
        assertEquals(1_593_857L, st.compensation)
        // 14 дней и меньше — стаж целиком.
        val short = ended.copy(unpaid = listOf(UnpaidLeave(Date(2025, 9, 1), Date(2025, 9, 14))))
        assertEquals(0, engine(short).settlement(short)!!.unpaidExcess)
        assertEquals(21, engine(short).settlement(short)!!.months)
        // 14 и 10 дней в разных рабочих годах, 30 в одном: считается по каждому году отдельно.
        val start = Date(2025, 3, 1)
        assertEquals(0, Settle.unpaidExcess(start, Date(2026, 11, 30), listOf(UnpaidLeave(Date(2025, 12, 1), Date(2025, 12, 14)), UnpaidLeave(Date(2026, 3, 1), Date(2026, 3, 10)))))
        // 14 дней в декабре и 9 дней с 20 по 28 февраля — один рабочий год (по 28 февраля 2026), 23 дня, сверх 14 девять; 1–9 марта уже следующий год.
        assertEquals(9, Settle.unpaidExcess(start, Date(2026, 11, 30), listOf(UnpaidLeave(Date(2025, 12, 1), Date(2025, 12, 14)), UnpaidLeave(Date(2026, 2, 20), Date(2026, 3, 9)))))
        assertEquals(0, Settle.unpaidExcess(start, Date(2026, 11, 30), emptyList()))
        // Пересекающиеся периоды не задваиваются; дни после последнего и до начала работы не считаются.
        assertEquals(1, Settle.unpaidExcess(start, Date(2026, 11, 30), listOf(UnpaidLeave(Date(2025, 9, 1), Date(2025, 9, 10)), UnpaidLeave(Date(2025, 9, 5), Date(2025, 9, 15)))))
        assertEquals(0, Settle.unpaidExcess(start, Date(2026, 11, 30), listOf(UnpaidLeave(Date(2025, 1, 1), Date(2025, 3, 10)), UnpaidLeave(Date(2026, 12, 1), Date(2026, 12, 31)))))
    }

    // ---------- Повышение для всех и введённый заработок до начала учёта ----------

    // Оклад 50 000, с 1 апреля 2026 — 60 000 для всех. Работаю с июня 2025, учёт с ноября 2026, введено 365 000 за ноябрь 2025 – октябрь 2026:
    // по 1 000 ₽ за календарный день (365 дней): ноябрь 30 000, декабрь 31 000, январь 31 000, февраль 28 000, март 31 000 = 151 000 до повышения,
    // дальше 214 000. С коэффициентом 60/50 (п. 16 ПП 922) первые пять месяцев × 1,2: 151 000 × 1,2 = 181 200, вместе 181 200 + 214 000 = 395 200.
    // Средний дневной = 39 520 000 коп × 100 / 35 160 = 112 400,45 → 112 400 коп (1 124,00); отпускные 7 дней = 786 800 коп (7 868,00).
    // Без повышения «для всех» — 365 000 и 36 500 000 × 100 / 35 160 = 103 811,15 → 103 811.
    @Test fun raiseCoefficientAppliesToEnteredEarnings() {
        val terms = listOf(JobTerms(Date(2025, 1, 1), rub(50_000)), JobTerms(Date(2026, 4, 1), rub(60_000), raiseForAll = true))
        val job = Job("j", "Работа", terms, listOf(vac), startedAt = Date(2025, 6, 1), earningsBefore = rub(365_000))
        val e = engine(job)
        assertEquals(rub(365_000), e.priorMonths(job).sumOf { e.priorShare(job, it) })
        assertEquals(rub(395_200), e.earnings12(job, vac))
        assertEquals(112_400L, e.avgDaily(job, vac))
        assertEquals(Engine.AvgBasis.PERIOD, e.avgBasis(job, vac))
        assertEquals(786_800L, e.vacationPays(job).single().gross)
        // Введённая сумма в расчётном периоде остаётся той, что ввели.
        assertEquals(rub(365_000), e.earningsBeforeIn(job, vac))
        val personal = job.copy(terms = terms.map { it.copy(raiseForAll = false) })
        assertEquals(rub(365_000), engine(personal).earnings12(personal, vac))
        assertEquals(103_811L, engine(personal).avgDaily(personal, vac))
    }

    // ---------- Файл данных ----------

    @Test fun newFieldsRoundTrip() {
        val job = ended.copy(earningsBefore = rub(760_000), vacationDaysYear = 35, vacationUsedBefore = 14, severanceSum = rub(400_000), severanceDays = 10, farNorth = true)
        val p = Profile(false, nov, 0, jobs = listOf(job))
        val json = ProfileJson.write(p)
        assertEquals(p, ProfileJson.read(json))
        assertTrue(json.contains("earningsBefore") && json.contains("vacationDaysYear") && json.contains("severanceSum") && json.contains("severanceDays") && json.contains("farNorth"))
        assertEquals(false, ProfileJson.read(ProfileJson.write(p.copy(jobs = listOf(job.copy(farNorth = false))))).jobs[0].farNorth)
        // Значения по умолчанию в файл не пишутся, старый файл читается.
        val plain = Profile(false, nov, 0, jobs = listOf(ended.copy(vacationUsedBefore = 0)))
        val text = ProfileJson.write(plain)
        assertFalse(text.contains("earningsBefore") || text.contains("vacationDaysYear") || text.contains("vacationUsedBefore") || text.contains("severance") || text.contains("farNorth"))
        assertNull(ProfileJson.read(text).jobs[0].farNorth)
        assertEquals(plain, ProfileJson.read(text))
        assertEquals(28, ProfileJson.read(text).jobs[0].vacationDaysYear)
    }
}
