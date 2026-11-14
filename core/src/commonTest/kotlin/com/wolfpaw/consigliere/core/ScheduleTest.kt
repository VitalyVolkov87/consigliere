package com.wolfpaw.consigliere.core

import com.wolfpaw.consigliere.core.store.ProfileJson
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Режимы работы (задача №15). Проверочные числа «consigliere-c» (SalaryTest) взяты с допуском 1 ₽: там НДФЛ не округлялся до
 * рубля по каждой выплате, здесь округляется (FIN-ADVANCE-NDFL). Начисления совпадают до копейки.
 */
class ScheduleTest {
    private val cal = ProductionCalendar.russia()
    private fun terms(salary: Kop = 0, hourly: Kop = 0, advDay: Int = 25, salDay: Int = 10, watch: Kop = 0) =
        JobTerms(Date(2026, 1, 1), salary, advanceDay = advDay, salaryDay = salDay, hourlyRate = hourly, watchDaily = watch)

    /** Сумма совпадает с проверочной (рубли) с допуском 1 ₽, как в consigliere-c. */
    private fun near(rubles: Long, kop: Kop, what: String) = assertTrue(abs(rubles * 100 - kop) <= 100, "$what: ожидалось $rubles ₽, получилось ${kop / 100.0}")

    // ---------- Пятидневка ----------

    /**
     * consigliere-c «plain»: оклад 90 000, аванс 20-го, зарплата 5-го.
     * Январь 2026: 15 рабочих дней, до 15-го 4 (12–15). Аванс 90 000 × 4 / 15 = 24 000, НДФЛ 3 120, на руки 20 880 (в consigliere-c 20 880).
     * Вторая выплата 90 000 − 11 700 − 20 880 = 57 420 (в consigliere-c 57 420).
     */
    @Test fun fiveDayJanuary() {
        val s = Payroll(cal, terms(rub(90_000), advDay = 20, salDay = 5)).month(YearMonth(2026, 1))
        assertEquals(15, s.normDays); assertEquals(15, s.workedDays)
        assertEquals(rub(20_880), s.advanceNet); assertEquals(Date(2026, 1, 20), s.advanceDate)
        assertEquals(rub(57_420), s.salaryNet); assertEquals(Date(2026, 2, 5), s.salaryDate)
    }

    /** Февраль 2026: 19 рабочих дней, до 15-го 10. Аванс 90 000 × 10 / 19 = 47 368,42, НДФЛ 6 158, на руки 41 210,42 (consigliere-c 41 211); вторая 37 089,58 (37 089). */
    @Test fun fiveDayFebruary() {
        val s = Payroll(cal, terms(rub(90_000), advDay = 20, salDay = 5)).month(YearMonth(2026, 2))
        assertEquals(19, s.normDays)
        near(41_211, s.advanceNet, "аванс февраль"); near(37_089, s.salaryNet, "вторая февраль")
        assertEquals(Date(2026, 3, 5), s.salaryDate)
    }

    /**
     * Март 2026 с 2 по 6 марта за свой счёт: 21 рабочий день, отработано 16, до 15-го 4 (10–13 марта, 9-е праздник).
     * Аванс 90 000 × 4 / 21 = 17 142,86, НДФЛ 2 229, на руки 14 913,86 (consigliere-c 14 914).
     * Начислено 90 000 × 16 / 21 = 68 571,43, НДФЛ 8 914, вторая 44 743,57 (consigliere-c 44 743).
     */
    @Test fun fiveDayWithUnpaidDays() {
        val s = Payroll(cal, terms(rub(90_000), advDay = 20, salDay = 5)).month(YearMonth(2026, 3), unpaid = listOf(UnpaidLeave(Date(2026, 3, 2), Date(2026, 3, 6))))
        assertEquals(21, s.normDays); assertEquals(16, s.workedDays)
        near(14_914, s.advanceNet, "аванс март"); near(44_743, s.salaryNet, "вторая март")
        assertEquals(Date(2026, 4, 3), s.salaryDate)
    }

    // ---------- Шестидневка ----------

    /**
     * Январь 2026 при шестидневке: праздники 1–8, воскресенья 11, 18, 25; 9 января рабочее (перенос с 3 января — для пятидневки;
     * официальный календарь шестидневки: каникулы 31.12.2025–8.01.2026). 31 − 8 − 3 = 20 дней; до 15-го 6 (9, 10, 12–15).
     * В consigliere-c было 19 (9 января считалось выходным) — тим-лид, №15.
     */
    @Test fun sixDayJanuary() {
        val s = Payroll(cal, terms(rub(60_000)), sch = WorkSchedule(WorkMode.SIX)).month(YearMonth(2026, 1))
        assertEquals(20, s.normDays)
        assertEquals(divRound(rub(60_000) * 6, 20), s.advanceBase)
    }

    /** Шестидневка: 9 мая 2026 (суббота, праздник) — выходной, 11 мая — рабочий; 8 марта (воскресенье) → выходной 9 марта. */
    @Test fun sixDayHolidayMoves() {
        assertFalse(cal.isWorkday(Date(2026, 5, 9), six = true)); assertTrue(cal.isWorkday(Date(2026, 5, 11), six = true))
        assertFalse(cal.isWorkday(Date(2026, 3, 9), six = true)); assertTrue(cal.isWorkday(Date(2026, 3, 10), six = true))
        assertTrue(cal.isWorkday(Date(2026, 1, 9), six = true))
    }

    /** Октябрь 2026: 31 день − 4 воскресенья = 27; до 15-го 13 (воскресенья 4 и 11). Аванс 60 000 × 13 / 27 = 28 888,89. */
    @Test fun sixDayOctober() {
        val s = Payroll(cal, terms(rub(60_000)), sch = WorkSchedule(WorkMode.SIX)).month(YearMonth(2026, 10))
        assertEquals(27, s.normDays); assertEquals(rub(60_000), s.base)
        assertEquals(2_888_889L, s.advanceBase)
    }

    @Test fun sixDaySaturdayEditAndFiveDayUnchanged() {
        val c = cal.withEdit(Date(2026, 10, 3), false)
        assertFalse(c.isWorkday(Date(2026, 10, 3), six = true))
        assertTrue(cal.isWorkday(Date(2026, 10, 3), six = true))
        assertFalse(cal.isWorkday(Date(2026, 10, 3)))
        assertEquals(22, Payroll(cal, terms(rub(60_000))).month(YearMonth(2026, 10)).normDays)
    }

    // ---------- Сменный ----------

    /**
     * consigliere-c «shift»: 400 ₽/ч, смена 12 часов, из них 4 ночных (+20%), цикл 2/2 с 1 января 2026. Смена 4 800 + ночные 4 × 400 × 0,2 = 320 = 5 120.
     * Январь: смены 1, 2, 5, 6, 9, 10, 13, 14, 17, 18, 21, 22, 25, 26, 29, 30 — 16. Праздничных 4 (1, 2, 5, 6: ст. 112 ТК, 1–8 января):
     * 9 января — перенесённый выходной, смена в него в одинарном размере. Каждая праздничная смена оплачивается ещё раз (4 800):
     * 16 × 5 120 + 4 × 4 800 = 81 920 + 19 200 = 101 120.
     * Аванс (смены 1–15: 1, 2, 5, 6, 9, 10, 13, 14 — 8, из них праздничных 4): 8 × 5 120 + 4 × 4 800 = 40 960 + 19 200 = 60 160,
     * НДФЛ 13% = 7 820,80 → 7 821, на руки 60 160 − 7 821 = 52 339.
     * НДФЛ месяца 101 120 × 13% = 13 145,60 → 13 146. Вторая: 101 120 − 13 146 − 52 339 = 35 635.
     * В consigliere-c здесь ошибка: он считал 9 января праздничной сменой (5 штук, начислено 105 920, аванс 64 960), а 9 января — перенос.
     * Вторая выплата при этом та же (35 635); аванс и начислено отличаются осознанно.
     */
    @Test fun shiftWithNightsAndHolidays() {
        val sch = WorkSchedule(WorkMode.SHIFT, hourly = true, cycle = Cycle(2, 2, 720, 240, 2000, Date(2026, 1, 1)))
        val p = Payroll(cal, terms(hourly = rub(400)), sch = sch)
        val jan = p.month(YearMonth(2026, 1))
        assertEquals(16, jan.workedDays)
        assertEquals(rub(60_160), jan.advanceGross); assertEquals(rub(7_821), jan.advanceNdfl); assertEquals(rub(52_339), jan.advanceNet)
        assertEquals(rub(101_120), jan.gross); assertEquals(rub(13_146), jan.ndfl); assertEquals(rub(35_635), jan.salaryNet)
        assertEquals(Date(2026, 1, 23), jan.advanceDate); assertEquals(Date(2026, 2, 10), jan.salaryDate)
        // Февраль: 14 смен + 23 февраля праздничная: 14 × 5 120 + 4 800 = 76 480; вторая 76 480 − 9 942 − 35 635 = 30 903 (consigliere-c 30 903).
        val feb = p.month(YearMonth(2026, 2))
        assertEquals(rub(76_480), feb.gross); assertEquals(rub(35_635), feb.advanceNet); assertEquals(rub(30_903), feb.salaryNet)
        // Март: 16 смен без праздников: 81 920; вторая 81 920 − 10 650 − 35 635 = 35 635 (consigliere-c 35 635).
        val mar = p.month(YearMonth(2026, 3))
        assertEquals(rub(81_920), mar.gross); assertEquals(rub(35_635), mar.salaryNet)
    }

    /**
     * Сутки через трое (1/3, смена 24 часа) по окладу 90 000: октябрь 2026, норма 176 часов, ставка 90 000 / 176 = 511,36.
     * Смены 1, 5, 9, 13, 17, 21, 25, 29: 8 × 24 = 192 часа → 90 000 × 192 / 176 = 98 181,82. До 15-го 4 смены: 49 090,91.
     */
    @Test fun dayThroughThreeBySalary() {
        val sch = WorkSchedule(WorkMode.SHIFT, cycle = Cycle(1, 3, 1440, 0, 2000, Date(2026, 10, 1)))
        val s = Payroll(cal, terms(rub(90_000)), sch = sch).month(YearMonth(2026, 10))
        assertEquals(8, s.workedDays); assertEquals(9_818_182L, s.base); assertEquals(4_909_091L, s.advanceBase)
    }

    @Test fun shiftVacationDaysAreNotPaid() {
        val sch = WorkSchedule(WorkMode.SHIFT, hourly = true, cycle = Cycle(2, 2, 720, 0, 2000, Date(2026, 10, 1)))
        // Октябрь: смены 1, 2, 5, 6, 9, 10, 13, 14, 17, 18, 21, 22, 25, 26, 29, 30 — 16; отпуск 1–6 октября забирает 1, 2, 5, 6.
        val s = Payroll(cal, terms(hourly = rub(400)), sch = sch).month(YearMonth(2026, 10), vacations = listOf(Vacation(Date(2026, 10, 1), Date(2026, 10, 6))))
        assertEquals(12, s.workedDays); assertEquals(rub(12 * 4_800), s.base)
    }

    /**
     * Двойная оплата (ст. 153 ТК) — за праздники ст. 112 ч. 1 в любой день недели, перенесённые выходные в одинарном размере.
     * Смена 12 часов по 400 ₽/ч (ночных нет): обычная 4 800. 9 мая 2026 — суббота, праздник: 2 × 4 800 = 9 600.
     * 11 мая — понедельник, перенос выходного с 9 мая: 4 800.
     */
    @Test fun doublePayOnlyForStatutoryHolidays() {
        val sch = WorkSchedule(WorkMode.SHIFT, hourly = true, cycle = Cycle(1, 1, 720, 0, 2000, Date(2026, 5, 9)))
        val t = terms(hourly = rub(400))
        assertEquals(rub(9_600), sch.pay(cal, t, listOf(Date(2026, 5, 9)), 1))
        assertEquals(rub(4_800), sch.pay(cal, t, listOf(Date(2026, 5, 11)), 1))
        assertTrue(sch.scheduled(cal, Date(2026, 5, 9))); assertTrue(sch.scheduled(cal, Date(2026, 5, 11)))
        // Праздники ст. 112 в любой день недели: 3 января (суббота), 8 марта (воскресенье), 1 мая (пятница).
        listOf(Date(2026, 1, 3), Date(2026, 1, 8), Date(2026, 3, 8), Date(2026, 5, 1), Date(2026, 6, 12), Date(2026, 11, 4))
            .forEach { assertTrue(cal.isHoliday(it), "$it") }
        // Перенесённые выходные: 9 января, 9 марта, 11 мая, 31 декабря 2026 — одинарная оплата, но нерабочие.
        listOf(Date(2026, 1, 9), Date(2026, 3, 9), Date(2026, 5, 11), Date(2026, 12, 31)).forEach {
            assertFalse(cal.isHoliday(it), "$it"); assertFalse(cal.isWorkday(it), "$it")
        }
        // Региональный праздник профиля — двойная оплата.
        assertTrue(cal.withRegional(setOf(Date(2026, 9, 1))).isHoliday(Date(2026, 9, 1)))
    }

    // ---------- Вахта ----------

    /**
     * Вахта 15/15 с 1 октября 2026, 400 ₽/ч, 12 часов в день, надбавка 1 500 ₽ за день вахты. Дни вахты: 1–15 и 31 октября, всего 16.
     * Начислено 16 × 4 800 = 76 800, аванс (15 дней) 72 000 − НДФЛ 9 360 = 62 640, НДФЛ месяца 9 984.
     * Вторая: 76 800 − 9 984 − 62 640 = 4 176 и надбавка 16 × 1 500 = 24 000 без НДФЛ: 28 176.
     */
    @Test fun watchWithDailyAllowance() {
        val sch = WorkSchedule(WorkMode.WATCH, hourly = true, cycle = Cycle(15, 15, 720, 0, 2000, Date(2026, 10, 1)))
        val s = Payroll(cal, terms(hourly = rub(400), watch = rub(1_500)), sch = sch).month(YearMonth(2026, 10))
        assertEquals(16, s.workedDays); assertEquals(rub(76_800), s.gross)
        assertEquals(rub(62_640), s.advanceNet); assertEquals(rub(24_000), s.watch)
        assertEquals(rub(9_984), s.ndfl); assertEquals(rub(28_176), s.salaryNet)
        // Ноябрь: вахта с 31 октября по 14 ноября (дни 1–14), межвахта 15–29 ноября, новая вахта с 30 ноября: 15 дней вахты, 15 × 1 500 = 22 500.
        val nov = Payroll(cal, terms(hourly = rub(400), watch = rub(1_500)), sch = sch).month(YearMonth(2026, 11))
        assertEquals(15, nov.workedDays); assertEquals(rub(22_500), nov.watch)
    }

    // ---------- Почасовая оплата по норме часов ----------

    /** Октябрь 2026: 22 дня × 8 = 176 часов × 500 ₽ = 88 000. */
    @Test fun hourlyOctober() {
        val s = Payroll(cal, terms(hourly = rub(500)), sch = WorkSchedule(hourly = true)).month(YearMonth(2026, 10))
        assertEquals(rub(88_000), s.base)
    }

    /** Ноябрь 2026: 20 рабочих дней, 3 ноября короткий (перед 4 ноября): 19 × 8 + 7 = 159 часов × 500 = 79 500; совпадает с нормой часов месяца. */
    @Test fun hourlyNovemberShortDay() {
        assertEquals(159, cal.normHours(YearMonth(2026, 11)))
        val s = Payroll(cal, terms(hourly = rub(500)), sch = WorkSchedule(hourly = true)).month(YearMonth(2026, 11))
        assertEquals(rub(79_500), s.base)
        // Один день за свой счёт (10 ноября, 8 часов): 151 час = 75 500.
        val u = Payroll(cal, terms(hourly = rub(500)), sch = WorkSchedule(hourly = true)).month(YearMonth(2026, 11), unpaid = listOf(UnpaidLeave(Date(2026, 11, 10), Date(2026, 11, 10))))
        assertEquals(rub(75_500), u.base)
    }

    /**
     * Почасовая на шестидневке — 40-часовая неделя (ст. 91, ст. 95 ч. 3 ТК): 7 часов в будни, 5 в субботу, перед праздником на час меньше.
     * Октябрь 2026: суббот 5 (3, 10, 17, 24, 31), будней 22 (31 − 5 суббот − 4 воскресенья): 22 × 7 + 5 × 5 = 154 + 25 = 179 часов.
     * Проверка: 4 полные недели 1–28 октября по 40 = 160 и 29–31 октября (чт, пт, сб) 7 + 7 + 5 = 19: 179.
     * 179 × 500 = 89 500. Аванс по дням 1–15: 1, 2 (7 + 7), 3 (5), 5–9 (35), 10 (5), 12–15 (28) = 87 часов × 500 = 43 500.
     * Ноябрь: 2–7 (7 + 6 + 0 + 7 + 7 + 5 = 32), три полные недели 9–28 по 40, 30 ноября 7: 159; 3 ноября перед праздником 6 часов.
     */
    @Test fun sixDayHourlyFortyHourWeek() {
        assertEquals(7, cal.dayHours(Date(2026, 10, 2), true)); assertEquals(5, cal.dayHours(Date(2026, 10, 3), true))
        assertEquals(0, cal.dayHours(Date(2026, 10, 4), true)); assertEquals(6, cal.dayHours(Date(2026, 11, 3), true))
        assertEquals(179, cal.normHours(YearMonth(2026, 10), six = true)); assertEquals(159, cal.normHours(YearMonth(2026, 11), six = true))
        assertEquals(176, cal.normHours(YearMonth(2026, 10)))
        val s = Payroll(cal, terms(hourly = rub(500)), sch = WorkSchedule(WorkMode.SIX, hourly = true)).month(YearMonth(2026, 10))
        assertEquals(27, s.normDays); assertEquals(rub(89_500), s.base); assertEquals(rub(43_500), s.advanceBase)
    }

    /**
     * Почасовая 500 ₽/ч, октябрь 2026 по пятидневке: 22 дня × 8 = 176 часов, начисление по графику 88 000.
     * Аванс долей 40% — от начисления по графику, не от нулевого оклада: 35 200.
     * Премия 10% с базой «полный оклад»: 8 800 при любых прогулах. 12 октября за свой счёт (8 часов): начислено 84 000.
     * Аванс по дням (без доли): 1–15 октября 11 дней × 8 = 88 часов × 500 = 44 000.
     */
    @Test fun hourlyAdvanceShareAndFullBonusFromSchedule() {
        val oct = YearMonth(2026, 10); val sch = WorkSchedule(hourly = true)
        val t = terms(hourly = rub(500)).copy(advancePctBp = 4000, bonuses = listOf(Bonus("Премия", 1000, onWorked = false)))
        val s = Payroll(cal, t, sch = sch).month(oct, unpaid = listOf(UnpaidLeave(Date(2026, 10, 12), Date(2026, 10, 12))))
        assertEquals(rub(84_000), s.base); assertEquals(rub(8_800), s.bonus); assertEquals(rub(35_200), s.advanceBase)
        assertEquals(rub(44_000), Payroll(cal, terms(hourly = rub(500)), sch = sch).month(oct).advanceBase)
    }

    /**
     * Сменная почасовая (400 ₽/ч, 12 часов, 4 ночных), январь 2026: начисление по графику 101 120 (см. shiftWithNightsAndHolidays).
     * Аванс долей 40%: 101 120 × 0,4 = 40 448. Премия 10% с базой «полный оклад»: 10 112.
     */
    @Test fun shiftAdvanceShareAndFullBonusFromSchedule() {
        val sch = WorkSchedule(WorkMode.SHIFT, hourly = true, cycle = Cycle(2, 2, 720, 240, 2000, Date(2026, 1, 1)))
        val t = terms(hourly = rub(400)).copy(advancePctBp = 4000, bonuses = listOf(Bonus("Премия", 1000, onWorked = false)))
        val jan = Payroll(cal, t, sch = sch).month(YearMonth(2026, 1))
        assertEquals(rub(101_120), jan.base); assertEquals(rub(40_448), jan.advanceGross); assertEquals(rub(10_112), jan.bonus)
    }

    @Test fun defaultScheduleKeepsFiveDayNumbers() {
        val t = terms(rub(50_000))
        assertEquals(Payroll(cal, t).month(YearMonth(2026, 10)), Payroll(cal, t, sch = WorkSchedule()).month(YearMonth(2026, 10)))
        assertEquals(22, Payroll(cal, t).month(YearMonth(2026, 10)).normDays)
    }

    @Test fun engineUsesJobSchedule() {
        val p = Demo.profile
        val job = p.jobs.first().copy(mode = "6")
        val e = Engine(p.copy(jobs = listOf(job)))
        // Ноябрь 2026: 30 дней − 5 воскресений − 4 ноября = 24.
        assertEquals(24, e.slip(job, YearMonth(2026, 11)).normDays)
    }

    // ---------- Календарь ----------

    @Test fun holidaysAndRegionalLayer() {
        assertTrue(cal.isHoliday(Date(2026, 2, 23))); assertFalse(cal.isHoliday(Date(2026, 2, 24)))
        val r = cal.withRegional(setOf(Date(2026, 11, 6)))
        assertTrue(r.isHoliday(Date(2026, 11, 6))); assertFalse(r.isWorkday(Date(2026, 11, 6)))
        // Региональный день не сокращает предыдущий и меняет рабочие дни: в ноябре 2026 их 19, норма часов 151.
        assertEquals(19, r.workdays(YearMonth(2026, 11))); assertEquals(151, r.normHours(YearMonth(2026, 11)))
        // Выплата 6 ноября (пятница) переносится на 5-е.
        assertEquals(Date(2026, 11, 5), r.shiftBack(Date(2026, 11, 6)))
    }

    @Test fun userEditsSurviveRegionalAndUpdate() {
        val c = cal.withEdit(Date(2026, 11, 10), false).withEdit(Date(2026, 11, 7), true).withRegional(setOf(Date(2026, 11, 6)))
        assertEquals(mapOf(Date(2026, 11, 10) to false, Date(2026, 11, 7) to true), c.userEdits)
        assertFalse(c.isWorkday(Date(2026, 11, 10))); assertTrue(c.isWorkday(Date(2026, 11, 7)))
        assertTrue(c.isHoliday(Date(2026, 11, 10))); assertFalse(c.isHoliday(Date(2026, 11, 7)))
        assertFalse(c.withoutEdit(Date(2026, 11, 10)).userEdits.containsKey(Date(2026, 11, 10)))
        // Обновление календаря: 2028 стал официальным; 3 мая 2028 теперь праздник, 12 июня остался праздником.
        val old = cal.withEdit(Date(2028, 5, 3), true).withEdit(Date(2028, 6, 12), false)
        val new = ProductionCalendar(setOf(Date(2028, 5, 3), Date(2028, 6, 12)), emptySet(), setOf(2026, 2027, 2028), userEdits = old.userEdits)
        assertEquals(listOf(Date(2028, 5, 3)), ProductionCalendar.affectedEdits(old, new))
    }

    // ---------- Файл данных ----------

    @Test fun scheduleAndCalendarSurviveRoundTrip() {
        val job = Demo.profile.jobs.first().let { j ->
            j.copy(mode = "watch", hourly = true, cycle = Cycle(15, 15, 720, 120, 2500, Date(2026, 10, 1)),
                terms = j.terms.map { it.copy(hourlyRate = rub(400), watchDaily = rub(1_500)) })
        }
        val p = Demo.profile.copy(demo = false, jobs = listOf(job),
            calendar = CalendarSettings("Республика Татарстан", setOf(Date(2026, 11, 6)), mapOf(Date(2026, 11, 10) to false, Date(2026, 11, 7) to true)))
        assertEquals(p, ProfileJson.read(ProfileJson.write(p)))
    }

    @Test fun defaultsAreNotWritten() {
        val text = ProfileJson.write(Demo.profile)
        assertFalse(text.contains("\"calendar\"")); assertFalse(text.contains("\"cycle\"")); assertFalse(text.contains("\"hourly"))
        assertEquals(CalendarSettings(), ProfileJson.read(text).calendar)
    }
}
