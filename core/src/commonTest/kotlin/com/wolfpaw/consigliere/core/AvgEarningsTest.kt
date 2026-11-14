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
    // Выплата приходит с последней зарплатой 10 декабря 2026: 60 000 + 23 890,79 = 83 890,79.
    private val ended = Job("j", "Работа", listOf(JobTerms(Date(2025, 1, 1), rub(100_000), advanceFixed = rub(40_000))),
        listOf(Vacation(Date(2025, 6, 2), Date(2025, 6, 15))), startedAt = Date(2025, 3, 1), endedOn = Date(2026, 11, 30), vacationUsedBefore = 28)
    private val dec = YearMonth(2026, 12)
    private fun lastPay(job: Job) = engine(job).jobPayments(job, dec).single { it.ref == "salary:j:2026-11" }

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
        assertEquals(Date(2026, 12, 10), pay.date)
        assertEquals(6_000_000L + 2_389_079L, pay.gross)
        assertEquals(780_000L + 310_600L, pay.ndfl)       // НДФЛ зарплаты за ноябрь 7 800 + с компенсации 3 106
        assertEquals(6_000_000L - 780_000L + 2_389_079L - 310_600L, pay.net)
        assertEquals(pay.net, e.incomes(dec).single { it.ref == pay.ref }.amount)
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

    // Средний месячный = 341 297 × 29,3 = 100 000 021 / 10 → 10 000 002 коп (100 000,02); три средних = 30 000 006 коп (300 000,06).
    // Пособие 400 000: без НДФЛ 300 000,06, облагается 99 999,94. База до выплаты 160 000: налог с 259 999,94 = 33 799,99 → 33 800, с 160 000 = 20 800, НДФЛ 13 000.
    @Test fun severanceOverThreeAverages() {
        val job = ended.copy(vacationDaysYear = 0, severanceSum = rub(400_000))
        val e = engine(job)
        val st = e.settlement(job)!!
        assertEquals(0L, st.compensation)
        assertEquals(30_000_006L, st.severanceLimit)
        assertEquals(30_000_006L, st.severanceFree)
        assertEquals(9_999_994L, st.severanceTaxable)
        val pay = lastPay(job)
        val sev = pay.extras.single()
        assertEquals("Выходное пособие", sev.title)
        assertEquals(40_000_000L, sev.gross)
        assertEquals(1_300_000L, sev.ndfl)
        assertEquals(46_000_000L, pay.gross)
        assertEquals(780_000L + 1_300_000L, pay.ndfl)
    }

    // Пособие в пределах трёх средних не облагается: 60 дней × 3 412,97 = 204 778,20 (20 477 820 коп) — НДФЛ 0.
    // 120 дней = 40 955 640 коп: облагается 40 955 640 − 30 000 006 = 10 955 634; налог с 269 556,34 = 35 042,32 → 35 042, минус 20 800 = 14 242.
    @Test fun severanceByAverageDays() {
        val within = ended.copy(vacationDaysYear = 0, severanceDays = 60)
        assertEquals(20_477_820L, engine(within).settlement(within)!!.severance)
        assertEquals(0L, engine(within).settlement(within)!!.severanceTaxable)
        assertEquals(0L, lastPay(within).extras.single().ndfl)

        val over = ended.copy(vacationDaysYear = 0, severanceDays = 120)
        val st = engine(over).settlement(over)!!
        assertEquals(40_955_640L, st.severance)
        assertEquals(10_955_634L, st.severanceTaxable)
        assertEquals(1_424_200L, lastPay(over).extras.single().ndfl)

        // Сумма важнее дней.
        val both = ended.copy(vacationDaysYear = 0, severanceSum = rub(100_000), severanceDays = 120)
        assertEquals(rub(100_000), engine(both).settlement(both)!!.severance)
    }

    // Компенсация и пособие вместе: обе строки в последней зарплате, налог по накопленной базе подряд.
    // База 160 000 → компенсация 23 890,79 (НДФЛ 3 106) → база 183 890,79; пособие 400 000: облагается 99 999,94, база 283 890,73:
    // налог с 283 890,73 = 36 905,79 → 36 906, с 183 890,79 = 23 906 → 13 000.
    @Test fun compensationAndSeveranceTogether() {
        val job = ended.copy(severanceSum = rub(400_000))
        val pay = lastPay(job)
        assertEquals(listOf("Компенсация отпуска", "Выходное пособие"), pay.extras.map { it.title })
        assertEquals(listOf(310_600L, 1_300_000L), pay.extras.map { it.ndfl })
        assertEquals(6_000_000L + 2_389_079L + 40_000_000L, pay.gross)
    }

    // ---------- Файл данных ----------

    @Test fun newFieldsRoundTrip() {
        val job = ended.copy(earningsBefore = rub(760_000), vacationDaysYear = 35, vacationUsedBefore = 14, severanceSum = rub(400_000), severanceDays = 10)
        val p = Profile(false, nov, 0, jobs = listOf(job))
        val json = ProfileJson.write(p)
        assertEquals(p, ProfileJson.read(json))
        assertTrue(json.contains("earningsBefore") && json.contains("vacationDaysYear") && json.contains("severanceSum") && json.contains("severanceDays"))
        // Значения по умолчанию в файл не пишутся, старый файл читается.
        val plain = Profile(false, nov, 0, jobs = listOf(ended.copy(vacationUsedBefore = 0)))
        val text = ProfileJson.write(plain)
        assertFalse(text.contains("earningsBefore") || text.contains("vacationDaysYear") || text.contains("vacationUsedBefore") || text.contains("severance"))
        assertEquals(plain, ProfileJson.read(text))
        assertEquals(28, ProfileJson.read(text).jobs[0].vacationDaysYear)
    }
}
