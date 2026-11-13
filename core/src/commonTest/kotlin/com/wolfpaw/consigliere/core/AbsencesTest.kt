package com.wolfpaw.consigliere.core

import com.wolfpaw.consigliere.core.store.ProfileJson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Задача №3: больничный, отпуск без сохранения, сверхурочные.
 * Календарь: октябрь 2026 — 22 рабочих дня (176 часов), ноябрь — 20 рабочих дней (159 часов: 3 ноября короткий, 4 — праздник).
 * Условия везде: оклад 50 000, премия 20% от оклада за отработанные дни, районный 20%, северная 16% — полный месяц даёт 81 600.
 * Числа посчитаны вручную; расчёт — в комментариях к тестам.
 */
class AbsencesTest {
    private val cal = ProductionCalendar.russia()
    private val bonus20 = listOf(Bonus("Ежемесячная", 2000))
    private val terms = JobTerms(from = Date(2024, 1, 1), salary = rub(50_000), bonuses = bonus20, districtBp = 2000, northBp = 1600)
    private val payroll = Payroll(cal, terms)
    private val oct = YearMonth(2026, 10)
    private val nov = YearMonth(2026, 11)
    private fun engine(job: Job) = Engine(Profile(false, nov, 0, jobs = listOf(job)), cal)

    // ---------- Норма часов ----------

    /**
     * Норма часов = 8 × рабочие дни − 1 за каждый рабочий день перед праздником.
     * Ноябрь 2026: 20 × 8 − 1 (3 ноября) = 159. Март 2026: 21 × 8 = 168 (коротких дней нет). Апрель: 22 × 8 − 1 (30 апреля) = 175.
     * Май: 19 × 8 − 1 (8 мая, праздник 9 мая в субботу) = 151. Январь: 15 × 8 = 120.
     * Год 2026: 247 рабочих дней × 8 − 4 коротких дня (30 апреля, 8 мая, 11 июня, 3 ноября) = 1972 (производственный календарь 2026).
     */
    @Test fun normHours() {
        assertEquals(159, cal.normHours(nov))
        assertEquals(168, cal.normHours(YearMonth(2026, 3)))
        assertEquals(175, cal.normHours(YearMonth(2026, 4)))
        assertEquals(151, cal.normHours(YearMonth(2026, 5)))
        assertEquals(120, cal.normHours(YearMonth(2026, 1)))
        assertEquals(176, cal.normHours(oct))
        assertEquals(1972, (1..12).sumOf { cal.normHours(YearMonth(2026, it)) })
    }

    // ---------- Сверхурочные ----------

    /**
     * Часовая ставка октября = 50 000 / 176 = 284,0909.
     * 3 часа: 2 × 1,5 + 1 × 2 = 5 ставок → 284,0909 × 5 = 1 420,45 (142 045 коп).
     * 1,5 часа: 1,5 × 1,5 = 2,25 ставки → 639,20 (63 920 коп).
     * Ровно 2 часа: 2 × 1,5 = 3 ставки → 852,27.
     */
    @Test fun overtimeFirstTwoHoursOneAndHalfThenDouble() {
        assertEquals(142_045L, overtimePay(rub(50_000), 180, 176))
        assertEquals(63_920L, overtimePay(rub(50_000), 90, 176))
        assertEquals(85_227L, overtimePay(rub(50_000), 120, 176))
        assertEquals(0L, overtimePay(rub(50_000), 0, 176))
    }

    /**
     * Октябрь 2026, полный месяц, 3 часа сверхурочных 12 октября: 1 420,45 к окладу, премии и надбавкам.
     * Оклад 50 000, премия 10 000, сверхурочные 1 420,45 (142 045 коп).
     * Районный 20% и северная 16% с 50 000 + 1 420,45 + 10 000 = 61 420,45: 12 284,09 и 9 827,27.
     * Начислено 50 000 + 10 000 + 1 420,45 + 12 284,09 + 9 827,27 = 83 531,81 (без сверхурочных было 81 600).
     * НДФЛ основная база: (50 000 + 10 000 + 1 420,45) × 13% = 7 984,66 → 7 985; районная: (12 284,09 + 9 827,27) × 13% = 2 874,48 → 2 874.
     */
    @Test fun overtimeInPayslip() {
        val p = payroll.month(oct, overtime = listOf(Overtime(Date(2026, 10, 12), 180)))
        assertEquals(8_160_000L, payroll.month(oct).gross)
        assertEquals(142_045L, p.overtime)
        assertEquals(180, p.overtimeMinutes)
        assertEquals(1_228_409L, p.district)
        assertEquals(982_727L, p.north)
        assertEquals(8_353_181L, p.gross)
        assertEquals(798_500L, p.ndflMain)
        assertEquals(287_400L, p.ndflDistrict)
    }

    // ---------- Без сохранения и больничные дни в зарплате ----------

    /**
     * Ноябрь 2026, без сохранения 9–13 ноября (5 рабочих дней): отработано 15 из 20.
     * Оклад 50 000 × 15 / 20 = 37 500; премия 20% = 7 500; районный 20% × 45 000 = 9 000; северная 16% = 7 200; всего 61 200.
     * Аванс (1–15): рабочие дни 2, 3, 5, 6, 9–13 = 9, без 5 дней — 4: оклад 50 000 × 4 / 20 = 10 000, районный и северная 3 600 → 13 600.
     */
    @Test fun unpaidLeaveCutsSalaryAndAdvance() {
        val p = payroll.month(nov, unpaid = listOf(UnpaidLeave(Date(2026, 11, 9), Date(2026, 11, 13))))
        assertEquals(15, p.workedDays)
        assertEquals(5, p.unpaidDays)
        assertEquals(0, p.sickDays)
        assertEquals(3_750_000L, p.base)
        assertEquals(750_000L, p.bonus)
        assertEquals(6_120_000L, p.gross)
        assertEquals(1_360_000L, p.advanceGross)
    }

    /**
     * Больничный 7–15 ноября (суббота — воскресенье следующей недели): рабочие дни в нём — 9–13, пять; остальные дни выходные.
     * Оклад, премия за отработанное, районный и северная уменьшаются как при отпуске без сохранения: 61 200.
     */
    @Test fun sickLeaveCutsSalaryByWorkdays() {
        val p = payroll.month(nov, sick = listOf(SickLeave(Date(2026, 11, 7), Date(2026, 11, 15))))
        assertEquals(15, p.workedDays)
        assertEquals(5, p.sickDays)
        assertEquals(6_120_000L, p.gross)
    }

    /** Больничный в отпуске: день не считается дважды. Отпуск 9–13 и больничный 11–20: рабочих дней 5 + 5 (16–20) = 10 вычтено, отработано 10. */
    @Test fun sickInsideVacationNotCountedTwice() {
        val p = payroll.month(nov, vacations = listOf(Vacation(Date(2026, 11, 9), Date(2026, 11, 13))), sick = listOf(SickLeave(Date(2026, 11, 11), Date(2026, 11, 20))))
        assertEquals(10, p.workedDays)
        assertEquals(5, p.sickDays) // 16–20; 11–13 в отпуске
    }

    /** Премия с базой «полный оклад» дни больничного не уменьшает (как отпуск): 20% × 50 000 = 10 000; «за отработанное» — 7 500. */
    @Test fun fullSalaryBonusNotCutBySick() {
        val sick = listOf(SickLeave(Date(2026, 11, 9), Date(2026, 11, 13)))
        val full = Payroll(cal, terms.copy(bonuses = listOf(Bonus("Полная", 2000, onWorked = false)))).month(nov, sick = sick)
        assertEquals(1_000_000L, full.bonus)
        assertEquals(750_000L, payroll.month(nov, sick = sick).bonus)
    }

    // ---------- Больничный: пособие ----------

    /** Константы: предельная база и МРОТ по годам, минимум в день, процент по стажу. */
    @Test fun sickConstants() {
        assertEquals(rub(2_225_000), SickRules.limit(2024))
        assertEquals(rub(2_759_000), SickRules.limit(2025))
        assertEquals(rub(27_093), SickRules.mrot(2026))
        // 27 093 × 24 / 730 = 890,7288 → 89 073 коп; с районным 20% — × 1,2 = 1 068,87 → 106 887 коп.
        assertEquals(89_073L, SickRules.minDaily(rub(27_093), 0))
        assertEquals(106_887L, SickRules.minDaily(rub(27_093), 2000))
        assertEquals(6000, SickRules.pctBp(48)) // 4 года
        assertEquals(6000, SickRules.pctBp(59)) // 4 года 11 месяцев
        assertEquals(8000, SickRules.pctBp(60)) // 5 лет
        assertEquals(8000, SickRules.pctBp(95))
        assertEquals(10_000, SickRules.pctBp(96)) // 8 лет
        assertEquals(6000, SickRules.pctBp(null)) // не указан: осторожно 60%
        assertEquals(rub(1_032_000), SickRules.limit(2022))
        assertEquals(rub(1_917_000), SickRules.limit(2023))
    }

    /**
     * Больничный 9–20 ноября 2026 (12 дней), стаж 10 лет, заработок за 2024 и 2025 — из расчётов приложения:
     * каждый месяц 81 600, за год 979 200, за два года 1 958 400 (оба года меньше предельной базы).
     * Средний дневной = 1 958 400 / 730 = 2 682,74 (268 274 коп) — больше минимума 1 068,87; стаж 100%.
     * Работодатель, 3 дня: 3 × 2 682,74 = 8 048,22; НДФЛ 13% = 1 046,27 → 1 046; на руки 7 002,22.
     * СФР, 9 дней: 9 × 2 682,74 = 24 144,66; НДФЛ 3 138,81 → 3 139; на руки 21 005,66.
     * Даты: ближайшая выплата после 20 ноября — аванс 25 ноября; СФР — 10 рабочих дней после 20 ноября:
     * 23, 24, 25, 26, 27 ноября и 30 ноября, 1, 2, 3, 4 декабря → 4 декабря.
     */
    @Test fun sickBenefitFromOwnPayslips() {
        val job = Job("j", "Работа", listOf(terms), seniorityMonths = 120, sick = listOf(SickLeave(Date(2026, 11, 9), Date(2026, 11, 20))))
        val e = engine(job)
        val p = e.sickPay(job, job.sick.first())
        assertEquals(listOf(2024, 2025), p.years.map { it.year })
        assertEquals(listOf(97_920_000L, 97_920_000L), p.years.map { it.earned })
        assertEquals(268_274L, p.avgDaily)
        assertFalse(p.usedMin)
        assertEquals(268_274L, p.daily)
        assertEquals(3, p.employerDays)
        assertEquals(9, p.sfrDays)
        assertEquals(804_822L, p.employerGross)
        assertEquals(104_600L, p.employerNdfl)
        assertEquals(2_414_466L, p.sfrGross)
        assertEquals(313_900L, p.sfrNdfl)
        assertEquals(Date(2026, 11, 25), p.employerDate)
        assertEquals(Date(2026, 12, 4), p.sfrDate)
        // В плане две отдельные строки: работодатель в ноябре, СФР в декабре.
        val flows = (e.incomes(nov) + e.incomes(YearMonth(2026, 12))).filter { it.title.startsWith("Больничный") }
        assertEquals(2, flows.size)
        assertEquals(listOf(Date(2026, 11, 25), Date(2026, 12, 4)), flows.map { it.date })
        assertEquals(listOf(700_222L, 2_100_566L), flows.map { it.amount })
    }

    /**
     * Предельная база: за каждый год не больше предельной. Введено вручную 3 000 000 за 2024 и за 2025:
     * учитывается 2 225 000 + 2 759 000 = 4 984 000; / 730 = 6 827,40 (682 740 коп). Стаж 6 лет — 80%: 5 461,92 в день.
     * Больничный 9–10 ноября (2 дня, всё работодатель): 2 × 5 461,92 = 10 923,84; НДФЛ 13% = 1 420,00.
     */
    @Test fun sickLimitPerYearAndSeniority() {
        val job = Job("j", "Работа", listOf(terms), seniorityMonths = 72, earningsByYear = mapOf(2024 to rub(3_000_000), 2025 to rub(3_000_000)),
            sick = listOf(SickLeave(Date(2026, 11, 9), Date(2026, 11, 10))))
        val p = engine(job).sickPay(job, job.sick.first())
        assertTrue(p.years.all { it.manual })
        assertEquals(listOf(rub(2_225_000), rub(2_759_000)), p.years.map { it.counted })
        assertEquals(682_740L, p.avgDaily)
        assertEquals(8000, p.pctBp)
        assertEquals(546_192L, p.daily)
        assertEquals(2, p.employerDays)
        assertEquals(0, p.sfrDays)
        assertEquals(1_092_384L, p.employerGross)
        assertEquals(142_000L, p.employerNdfl)
        assertEquals(0L, p.sfrGross)
        // Одна выплата: строки СФР в плане нет.
        assertEquals(1, engine(job).incomes(nov).count { it.title.startsWith("Больничный") })
    }

    /**
     * Минимум: заработок мал — 100 000 за каждый год, средний 200 000 / 730 = 273,97 (27 397 коп) меньше минимума.
     * Минимум = 27 093 × 24 / 730 × 1,2 (районный коэффициент) = 1 068,87 (106 887 коп). Стаж 3 года — 60%: 64 132 коп в день.
     * Больничный 9–13 ноября (5 дней): работодатель 3 × 641,32 = 1 923,96, СФР 2 × 641,32 = 1 282,64. Даты: 25 ноября и 27 ноября (10 рабочих дней после 13 ноября: 16–20 и 23–27).
     */
    @Test fun sickMinimumWithDistrictCoefficient() {
        val job = Job("j", "Работа", listOf(terms), seniorityMonths = 36, earningsByYear = mapOf(2024 to rub(100_000), 2025 to rub(100_000)),
            sick = listOf(SickLeave(Date(2026, 11, 9), Date(2026, 11, 13))))
        val p = engine(job).sickPay(job, job.sick.first())
        assertEquals(27_397L, p.avgDaily)
        assertEquals(106_887L, p.minDaily)
        assertTrue(p.usedMin)
        assertEquals(106_887L, p.baseDaily)
        assertEquals(64_132L, p.daily)
        assertEquals(192_396L, p.employerGross)
        assertEquals(128_264L, p.sfrGross)
        assertEquals(25_000L, p.employerNdfl)
        assertEquals(16_700L, p.sfrNdfl)
        assertEquals(Date(2026, 11, 25), p.employerDate)
        assertEquals(Date(2026, 11, 27), p.sfrDate)
    }

    /**
     * Стаж не указан: 60%. Средний дневной 2 682,74 × 60% = 1 609,64 (160 964 коп).
     * Больничный 9–13 ноября: работодатель 3 × 1 609,64 = 4 828,92; СФР 2 × 1 609,64 = 3 219,28.
     */
    @Test fun unknownSeniorityIsSixtyPercent() {
        val job = Job("j", "Работа", listOf(terms), sick = listOf(SickLeave(Date(2026, 11, 9), Date(2026, 11, 13))))
        val p = engine(job).sickPay(job, job.sick.first())
        assertEquals(6000, p.pctBp)
        assertEquals(160_964L, p.daily)
        assertEquals(482_892L, p.employerGross)
        assertEquals(321_928L, p.sfrGross)
    }

    /**
     * Стаж 4 месяца (меньше 6): за день не больше МРОТ за полный месяц с районным коэффициентом, делённого на дни месяца.
     * МРОТ 27 093 × 1,2 = 32 511,60; в ноябре 30 дней → 1 083,72 в день (108 372 коп); по заработку было бы 1 609,64.
     * Больничный 9–13 ноября: работодатель 3 × 1 083,72 = 3 251,16 (НДФЛ 423), СФР 2 × 1 083,72 = 2 167,44 (НДФЛ 282).
     * При стаже ровно 6 месяцев предела нет.
     */
    @Test fun shortSeniorityCappedByMrot() {
        val leave = SickLeave(Date(2026, 11, 9), Date(2026, 11, 13))
        val job = Job("j", "Работа", listOf(terms), seniorityMonths = 4, sick = listOf(leave))
        val p = engine(job).sickPay(job, leave)
        assertTrue(p.capped)
        assertEquals(160_964L, p.daily)
        assertEquals(325_116L, p.employerGross)
        assertEquals(42_300L, p.employerNdfl)
        assertEquals(216_744L, p.sfrGross)
        assertEquals(28_200L, p.sfrNdfl)
        val six = engine(job).sickPay(job.copy(seniorityMonths = 6), leave)
        assertFalse(six.capped)
        assertEquals(482_892L, six.employerGross)
    }

    /** Меньше трёх дней — только работодатель; три дня ровно — тоже. */
    @Test fun threeDaysAreEmployerOnly() {
        val years = listOf(SickYear(2024, 0, 1, false, 12), SickYear(2025, 0, 1, false, 12))
        val three = Sick.pay(SickLeave(Date(2026, 11, 9), Date(2026, 11, 11)), years, 0, 120, Date(2026, 11, 25), Date(2026, 11, 21))
        assertEquals(3, three.employerDays)
        assertEquals(0, three.sfrDays)
        assertTrue(three.daily > 0)
    }

    /** Месяцев мало: «Работаю с» 1 июля 2025 — в 2024 нет месяцев, в 2025 шесть (июль–декабрь, 6 × 81 600 = 489 600). */
    @Test fun sickYearsKnowHowManyMonthsAreCounted() {
        val job = Job("j", "Работа", listOf(terms), startedAt = Date(2025, 7, 1))
        val ys = engine(job).sickYears(job, SickLeave(Date(2026, 11, 9), Date(2026, 11, 10)))
        assertEquals(listOf(0, 6), ys.map { it.months })
        assertEquals(listOf(0L, 48_960_000L), ys.map { it.earned })
        assertTrue(ys.none { it.manual })
    }

    /** Отпускные, выплаченные в году расчётного периода, входят в заработок года (облагаются взносами). */
    @Test fun vacationPayCountsInYearEarnings() {
        val v = Vacation(Date(2025, 9, 8), Date(2025, 9, 14))
        val job = Job("j", "Работа", listOf(terms), vacations = listOf(v))
        val e = engine(job)
        val vacPay = e.vacationPays(job).first()
        assertTrue(vacPay.gross > 0)
        val y2025 = e.sickYears(job, SickLeave(Date(2026, 11, 9), Date(2026, 11, 10))).first { it.year == 2025 }
        assertEquals((1..12).sumOf { e.slip(job, YearMonth(2025, it)).gross } + vacPay.gross, y2025.earned)
    }

    /**
     * Дата выплаты работодателя — ближайшая после закрытия больничного, с переносом (FIN-PAYDAY-SHIFT).
     * Закрыт 28 декабря 2026: аванс за декабрь уже был 25-го; зарплата за декабрь 10 января 2027 приходит 30 декабря.
     * Закрыт 13 ноября: аванс за ноябрь 25 ноября. Закрыт 25 ноября: аванс уже в этот день, значит зарплата 10 декабря.
     * СФР: закрыт 23 декабря, 10 рабочих дней: 24, 25, 28, 29, 30 декабря и 11–15 января 2027 (до 10 января праздники) → 15 января.
     */
    @Test fun paydays() {
        val job = Job("j", "Работа", listOf(terms))
        val e = engine(job)
        assertEquals(Date(2026, 12, 30), e.employerPayday(job, Date(2026, 12, 28)))
        assertEquals(Date(2026, 11, 25), e.employerPayday(job, Date(2026, 11, 13)))
        assertEquals(Date(2026, 12, 10), e.employerPayday(job, Date(2026, 11, 25)))
        val late = job.copy(sick = listOf(SickLeave(Date(2026, 12, 21), Date(2026, 12, 23))))
        assertEquals(Date(2027, 1, 15), engine(late).sickPay(late, late.sick.first()).sfrDate)
    }

    // ---------- Отпускные и больничный в расчётном периоде ----------

    /**
     * Больничный 5–9 октября 2026 в расчётном периоде отпуска 23–29 ноября: дни больничного исключаются (ПП № 922, п. 5).
     * Октябрь: отработано 17 из 22: оклад 38 636,36, премия 7 727,27, районный 9 272,73, северная 7 418,18 → 63 054,54.
     * Остальные 11 месяцев по 81 600 = 897 600; всего 960 654,54.
     * Дней: 11 × 29,3 = 322,3 и октябрь 29,3 × 26 / 31 = 24,57 → 346,87.
     * Средний = 960 654,54 / 346,87 = 2 769,49 (при ручном вводе 12 месяцев было бы 2 784,98).
     */
    @Test fun sickDaysAreExcludedFromVacationAverage() {
        val v = Vacation(Date(2026, 11, 23), Date(2026, 11, 29))
        val job = Job("j", "Работа", listOf(terms), vacations = listOf(v), sick = listOf(SickLeave(Date(2026, 10, 5), Date(2026, 10, 9))))
        val e = engine(job)
        assertEquals(6_305_454L, e.slip(job, oct).gross)
        assertEquals(276_949L, e.avgDaily(job, v))
    }

    // ---------- Календарь: отметки дней ----------

    private val blank = Job("j", "Работа", listOf(terms))

    /** Соседние больничные склеиваются: продление — тот же больничный (первые 3 дня считаются один раз). */
    @Test fun adjacentSickPeriodsMerge() {
        val j = blank.marked(DayMark.SICK, Date(2026, 11, 9), Date(2026, 11, 10)).marked(DayMark.SICK, Date(2026, 11, 11), Date(2026, 11, 12))
        assertEquals(listOf(SickLeave(Date(2026, 11, 9), Date(2026, 11, 12))), j.sick)
    }

    /** Отметка поверх: «без сохранения» 11 ноября режет больничный 9–13 на 9–10 и 12–13. */
    @Test fun markingCutsOtherPeriods() {
        val j = blank.marked(DayMark.SICK, Date(2026, 11, 9), Date(2026, 11, 13)).marked(DayMark.UNPAID, Date(2026, 11, 11), Date(2026, 11, 11))
        assertEquals(listOf(SickLeave(Date(2026, 11, 9), Date(2026, 11, 10)), SickLeave(Date(2026, 11, 12), Date(2026, 11, 13))), j.sick)
        assertEquals(listOf(UnpaidLeave(Date(2026, 11, 11), Date(2026, 11, 11))), j.unpaid)
    }

    /** Сверхурочные и больничный на одном дне не уживаются: последняя отметка заменяет прежнюю; 0 минут — убрать. */
    @Test fun overtimeAndSickExcludeEachOther() {
        val d = Date(2026, 11, 10)
        val a = blank.marked(DayMark.SICK, Date(2026, 11, 9), Date(2026, 11, 11)).withOvertime(d, 90)
        assertEquals(listOf(Overtime(d, 90)), a.overtime)
        assertEquals(listOf(SickLeave(Date(2026, 11, 9), Date(2026, 11, 9)), SickLeave(Date(2026, 11, 11), Date(2026, 11, 11))), a.sick)
        assertEquals(emptyList<Overtime>(), a.marked(DayMark.UNPAID, d, d).overtime)
        assertEquals(emptyList<Overtime>(), a.withOvertime(d, 0).overtime)
        assertEquals(emptyList<SickLeave>(), blank.marked(DayMark.SICK, d, d).cleared(d, d).sick)
    }

    // ---------- Данные ----------

    /** Запись → чтение: все новые поля работы сохраняются; значения по умолчанию в файл не пишутся, старые файлы читаются. */
    @Test fun newFieldsSurviveBackup() {
        val job = blank.copy(
            sick = listOf(SickLeave(Date(2026, 11, 9), Date(2026, 11, 13))), unpaid = listOf(UnpaidLeave(Date(2026, 12, 1), Date(2026, 12, 2))),
            overtime = listOf(Overtime(Date(2026, 11, 17), 150)), seniorityMonths = 72, earningsByYear = mapOf(2024 to rub(900_000), 2025 to rub(1_000_000)),
        )
        val p = Demo.profile.copy(demo = false, jobs = listOf(job))
        assertEquals(p, ProfileJson.read(ProfileJson.write(p)))
        val plain = ProfileJson.write(Demo.profile)
        assertFalse(plain.contains("sick") || plain.contains("unpaid") || plain.contains("overtime") || plain.contains("seniorityMonths") || plain.contains("earningsByYear"))
        assertEquals(Demo.profile, ProfileJson.read(plain))
    }
}
