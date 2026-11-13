package com.wolfpaw.consigliere.core

import com.wolfpaw.consigliere.core.store.ProfileJson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Задача №4: удержания из выплат (FIN-WITHHOLD).
 * Работа без отпуска: оклад 50 000, премия 20%, районный 20%, северная 16%, аванс 25-го, зарплата 10-го.
 * Числа из FIN-ADVANCE-NDFL: вторая выплата за октябрь 2026 — начислено 47 600, НДФЛ 6 188, на руки 41 412 (приходит 10 ноября);
 * аванс за ноябрь — начислено 30 600, НДФЛ 3 978, на руки 26 622 (25 ноября); вторая выплата за ноябрь на руки 44 370 (10 декабря).
 * Числа посчитаны вручную; расчёт — в комментариях.
 */
class WithholdTest {
    private val cal = ProductionCalendar.russia()
    private val nov = YearMonth(2026, 11)
    private val dec = YearMonth(2026, 12)
    private val job0 = Demo.job.copy(vacations = emptyList(), earnings12 = 0)
    private fun engine(job: Job) = Engine(Profile(false, nov, 0, jobs = listOf(job)), cal)

    private val kid1 = Child("Первый", Date(2015, 5, 14))
    private val kid2 = Child("Второй", Date(2018, 9, 3))
    private fun alimony(vararg kids: Child, id: String = "a1", from: Date? = null, until: Date? = null) =
        Withhold("alimony", "Алименты", afterTax = true, id = id, from = from, until = until, children = kids.toList(), law = true)

    private fun kidFixed(vararg kids: Child) = Withhold("alimony", "Алименты", fixed = rub(5_000), afterTax = true, id = "f", children = kids.toList())

    private fun Engine.flow(ym: YearMonth, ref: String) = incomes(ym).first { it.ref == ref }
    private fun apply(ws: List<Withhold>, date: Date = Date(2026, 11, 10), gross: Kop = rub(47_600), ndfl: Kop = rub(6_188), first: Boolean = true) =
        Withholds.apply(ws, date, gross, ndfl, first)

    // ---------- Доли по закону на каждой выплате ----------

    /**
     * Один ребёнок — 1/4 от суммы после НДФЛ каждой выплаты.
     * Вторая выплата за октябрь (10 ноября): 41 412 / 4 = 10 353 (4 141 200 / 4 = 1 035 300 коп), на руки 31 059.
     * Аванс за ноябрь (25 ноября): 26 622 / 4 = 6 655,50 (665 550 коп), на руки 19 966,50.
     */
    @Test fun oneChildQuarterOfEveryPayment() {
        val e = engine(job0.copy(withholds = listOf(alimony(kid1))))
        assertEquals(3_105_900L, e.flow(nov, "salary:job:2026-10").amount)
        assertEquals(1_996_650L, e.flow(nov, "advance:job:2026-11").amount)
        val res = e.withholdOf(e.profile.jobs[0], "salary:job:2026-10", Date(2026, 11, 10))!!
        assertEquals(1_035_300L, res.total)
        assertEquals(0L, res.cut)
        assertEquals(7000, res.limitBp)
    }

    /**
     * Двое детей — 1/3. Вторая выплата: 41 412 / 3 = 13 804, на руки 27 608. Аванс: 26 622 / 3 = 8 874, на руки 17 748.
     */
    @Test fun twoChildrenThird() {
        val e = engine(job0.copy(withholds = listOf(alimony(kid1, kid2))))
        assertEquals(2_760_800L, e.flow(nov, "salary:job:2026-10").amount)
        assertEquals(1_774_800L, e.flow(nov, "advance:job:2026-11").amount)
    }

    /** Трое и больше детей — 1/2: 41 412 / 2 = 20 706. Нет несовершеннолетних — удержания нет. */
    @Test fun threeChildrenHalfAndNoMinors() {
        val three = alimony(kid1, kid2, Child("Третий", Date(2020, 1, 1)))
        assertEquals(2_070_600L, apply(listOf(three)).total)
        val grown = alimony(Child("Взрослый", Date(2000, 1, 1)))
        assertEquals(0L, apply(listOf(grown)).total)
        // Твёрдая сумма тоже заканчивается с 18-летия последнего ребёнка.
        assertEquals(0L, apply(listOf(grown.copy(law = false, fixed = rub(5_000)))).total)
        assertEquals(500_000L, apply(listOf(kidFixed(kid1))).total)
    }

    /**
     * Старший ребёнок становится совершеннолетним 5 декабря 2026 (родился 5 декабря 2008): в этот день доля меняется.
     * Вторая выплата за ноябрь: начислено 51 000, НДФЛ 6 630, после НДФЛ 44 370.
     * 4 декабря двое детей: 44 370 / 3 = 14 790; 5 декабря один: 44 370 / 4 = 11 092,50.
     */
    @Test fun shareChangesWhenChildGrowsUp() {
        val w = listOf(alimony(Child("Старший", Date(2008, 12, 5)), kid1))
        assertEquals(1_479_000L, apply(w, Date(2026, 12, 4), rub(51_000), rub(6_630)).total)
        assertEquals(1_109_250L, apply(w, Date(2026, 12, 5), rub(51_000), rub(6_630)).total)
        // Родился 29 февраля: в невисокосный год 18 лет наступают 1 марта.
        assertEquals(Date(2026, 3, 1), Child("Високосный", Date(2008, 2, 29)).adultOn)
        assertEquals(Date(2026, 2, 28), Child("Обычный", Date(2008, 2, 28)).adultOn)
    }

    // ---------- Предел ст. 138 ТК и очерёдность ----------

    /**
     * База 41 412 (4 141 200 коп). Один лист на 30 000: предел 50% = 20 706, удержано 20 706, не удержано 9 294.
     */
    @Test fun writLimitedToHalf() {
        val r = apply(listOf(Withhold("writ", "Исполнительный лист", fixed = rub(30_000), afterTax = true, id = "w")))
        assertEquals(2_070_600L, r.total)
        assertEquals(929_400L, r.cut)
        assertEquals(5000, r.limitBp)
        assertEquals(2_070_600L, r.limit)
    }

    /** Заём работодателю: предел 20% = 828 240 коп. Заём на 15 000 → удержано 8 282,40. */
    @Test fun loanLimitedToFifth() {
        val r = apply(listOf(Withhold("loan", "Заём", fixed = rub(15_000), afterTax = true, id = "l")))
        assertEquals(828_240L, r.total)
        assertEquals(2000, r.limitBp)
    }

    /** Алименты 80% не больше 70%: 41 412 × 0,7 = 28 988,40. */
    @Test fun alimonyLimitedToSeventy() {
        val r = apply(listOf(Withhold("alimony", "Алименты", bp = 8000, afterTax = true, id = "a")))
        assertEquals(3_312_960L, r.lines[0].wanted)
        assertEquals(2_898_840L, r.total)
    }

    /**
     * Алименты 1/3 = 13 804 и лист на 30 000. Общий предел 70% = 28 988,40; алименты (первая очередь) удержаны полностью,
     * лист получает остаток 28 988,40 − 13 804 = 15 184,40 (меньше своего предела 50% = 20 706).
     */
    @Test fun alimonyFirstThenWrit() {
        val r = apply(listOf(alimony(kid1, kid2), Withhold("writ", "Лист", fixed = rub(30_000), afterTax = true, id = "w")))
        assertEquals(1_380_400L, r.lines[0].taken)
        assertEquals(1_518_440L, r.lines[1].taken)
        assertEquals(2_898_840L, r.total)
        assertEquals(1_481_560L, r.cut)
    }

    /**
     * Внутри очереди пропорционально: два листа, 20 000 и 10 000. Предел 50% = 20 706 делится 2 : 1:
     * 20 706 × 20 000 / 30 000 = 13 804, 20 706 × 10 000 / 30 000 = 6 902.
     */
    @Test fun sameTierProportional() {
        val r = apply(listOf(Withhold("writ", "Первый лист", fixed = rub(20_000), afterTax = true, id = "w1"), Withhold("writ", "Второй лист", fixed = rub(10_000), afterTax = true, id = "w2")))
        assertEquals(listOf(1_380_400L, 690_200L), r.lines.map { it.taken })
    }

    /**
     * Три очереди. Алименты 1/4 = 10 353 (первая), лист 15 000 (вторая), заём 10 000 (третья). Общий предел 70% = 28 988,40.
     * Остаток после алиментов 18 635,40: лист помещается (15 000), остаётся 3 635,40; заём 10 000 получает 3 635,40
     * (его предел 20% = 8 282,40 больше остатка). Всего 28 988,40.
     */
    @Test fun threeTiersCascade() {
        val r = apply(listOf(alimony(kid1), Withhold("writ", "Лист", fixed = rub(15_000), afterTax = true, id = "w"), Withhold("loan", "Заём", fixed = rub(10_000), afterTax = true, id = "l")))
        assertEquals(listOf(1_035_300L, 1_500_000L, 363_540L), r.lines.map { it.taken })
        assertEquals(2_898_840L, r.total)
    }

    /** Особый лист (вред здоровью) идёт в первую очередь с пределом 70%: 30 000 → 28 988,40; обычный лист — 50%. */
    @Test fun severeWritIsFirstTier() {
        val severe = Withhold("writ", "Вред здоровью", fixed = rub(30_000), afterTax = true, id = "s", severe = true)
        assertEquals(1, Withholds.tier(severe))
        assertEquals(2_898_840L, apply(listOf(severe)).total)
    }

    /** Профсоюз 1% в предел не входит: 41 412 × 1% = 414,12; алименты 80% режутся до 70%, профсоюз удержан полностью. */
    @Test fun unionOutsideLimit() {
        val r = apply(listOf(Withhold("alimony", "Алименты", bp = 8000, afterTax = true, id = "a"), Withhold("union", "Профсоюз", bp = 100, afterTax = true, id = "u")))
        assertEquals(2_898_840L, r.lines[0].taken)
        assertEquals(41_412L, r.lines[1].taken)
        assertEquals(0L, r.lines[1].cut)
    }

    /** Старая запись «от начисленного»: профсоюз 1% от 47 600 = 476. */
    @Test fun legacyUnionFromGross() {
        assertEquals(47_600L, apply(listOf(Withhold("union", "Профсоюз", bp = 100))).total)
    }

    // ---------- Твёрдая сумма в месяц ----------

    /**
     * Лист 5 000 в месяц удерживается один раз, с первой выплаты месяца (10 ноября): 41 412 − 5 000 = 36 412.
     * Аванс 25 ноября без удержания: 26 622.
     */
    @Test fun fixedOncePerMonth() {
        val e = engine(job0.copy(withholds = listOf(Withhold("writ", "Лист", fixed = rub(5_000), afterTax = true, id = "w"))))
        assertEquals(3_641_200L, e.flow(nov, "salary:job:2026-10").amount)
        assertEquals(2_662_200L, e.flow(nov, "advance:job:2026-11").amount)
    }

    // ---------- Отпускные и больничные ----------

    /**
     * Отпускные 7 × 2 784,98 = 19 494,86, на руки 16 960,86 (1 696 086 коп). 1/4 = 424 021,5 → 424 022 коп (4 240,22);
     * на руки 12 720,64. Приходят 20 ноября.
     */
    @Test fun vacationPayWithholds() {
        val e = engine(Demo.job.copy(withholds = listOf(alimony(kid1))))
        val f = e.incomes(nov).first { it.ref.startsWith("vacation:job:") }
        assertEquals(Date(2026, 11, 20), f.date)
        assertEquals(1_272_064L, f.amount)
    }

    /**
     * Больничный 9–20 ноября, стаж 10 лет, заработок 979 200 за 2024 и 2025 (FIN-SICK): работодатель 3 дня 8 048,22, НДФЛ 1 046,
     * на руки 7 002,22; СФР 9 дней 24 144,66, НДФЛ 3 139, на руки 21 005,66.
     * Алименты 1/4: с работодателя 700 222 / 4 = 175 055,5 → 175 056 коп, на руки 5 251,66.
     */
    @Test fun sickPayWithholds() {
        val job = job0.copy(sick = listOf(SickLeave(Date(2026, 11, 9), Date(2026, 11, 20))), seniorityMonths = 120,
            earningsByYear = mapOf(2024 to rub(979_200), 2025 to rub(979_200)), withholds = listOf(alimony(kid1)))
        val e = engine(job)
        val emp = e.flow(nov, "sick:job:2026-11-09")
        assertEquals(Date(2026, 11, 25), emp.date)
        assertEquals(525_166L, emp.amount)
        val sfr = e.flow(dec, "sick:job:2026-11-09:sfr")
        assertEquals(Date(2026, 12, 4), sfr.date)
        // По умолчанию часть СФР не удерживается: её платит фонд. 24 144,66 − 3 139 = 21 005,66.
        assertEquals(2_100_566L, sfr.amount)
        // С отметкой «удерживать и с СФР» — 1/4 = 525 142 коп, на руки 15 754,24.
        val withSfr = engine(job.copy(withholds = listOf(alimony(kid1).copy(onSfr = true))))
        assertEquals(1_575_424L, withSfr.flow(dec, "sick:job:2026-11-09:sfr").amount)
    }

    // ---------- «До даты» и «с даты» ----------

    /**
     * Алименты до 30 ноября включительно: аванс 25 ноября удержан (26 622 − 6 655,50 = 19 966,50),
     * вторая выплата 10 декабря без удержания: 44 370.
     */
    @Test fun untilDateStopsWithholding() {
        val e = engine(job0.copy(withholds = listOf(alimony(kid1, until = Date(2026, 11, 30)))))
        assertEquals(1_996_650L, e.flow(nov, "advance:job:2026-11").amount)
        assertEquals(4_437_000L, e.flow(dec, "salary:job:2026-11").amount)
    }

    /** Удержание начинается с даты: «с 1 декабря» не трогает ноябрьские выплаты. */
    @Test fun fromDateStartsWithholding() {
        val e = engine(job0.copy(withholds = listOf(alimony(kid1, from = Date(2026, 12, 1)))))
        assertEquals(4_141_200L, e.flow(nov, "salary:job:2026-10").amount)
        assertEquals(2_662_200L, e.flow(nov, "advance:job:2026-11").amount)
        assertEquals(4_437_000L - 1_109_250L, e.flow(dec, "salary:job:2026-11").amount)
    }

    /**
     * Правка «с даты»: 1 ребёнок → двое детей с 1 декабря. Запись до 30 ноября цела, ноябрьские выплаты прежние
     * (41 412 − 10 353 = 31 059), декабрьская считается по 1/3: 44 370 − 14 790 = 29 580.
     */
    @Test fun editFromDateKeepsPast() {
        val before = job0.copy(withholds = listOf(alimony(kid1)))
        val after = before.withholdChangedFrom("a1", Date(2026, 12, 1), alimony(kid1, kid2))
        assertEquals(2, after.withholds.size)
        assertEquals(Date(2026, 11, 30), after.withholds[0].until)
        assertNull(after.withholds[0].from)
        assertEquals(Date(2026, 12, 1), after.withholds[1].from)
        assertEquals("a1", after.withholds[1].key)
        val e0 = engine(before); val e1 = engine(after)
        assertEquals(e0.flow(nov, "salary:job:2026-10").amount, e1.flow(nov, "salary:job:2026-10").amount)
        assertEquals(e0.flow(nov, "advance:job:2026-11").amount, e1.flow(nov, "advance:job:2026-11").amount)
        assertEquals(3_105_900L, e1.flow(nov, "salary:job:2026-10").amount)
        assertEquals(2_958_000L, e1.flow(dec, "salary:job:2026-11").amount)
    }

    /** Правка перед уже заведённой записью: новая заканчивается накануне её начала, записи одной строки не пересекаются. */
    @Test fun editBeforeLaterRecord() {
        val j = job0.copy(withholds = listOf(alimony(kid1, until = Date(2026, 11, 30)), alimony(kid1, kid2, from = Date(2026, 12, 1))))
        val out = j.withholdChangedFrom("a1", Date(2026, 11, 10), alimony(kid1, kid2))
        assertEquals(listOf(null, Date(2026, 11, 10), Date(2026, 12, 1)), out.withholds.map { it.from })
        assertEquals(Date(2026, 11, 9), out.withholds[0].until)
        assertEquals(Date(2026, 11, 30), out.withholds[1].until)
        assertNull(out.withholds[2].until)
        // Одна запись на любую дату.
        for (d in listOf(Date(2026, 1, 1), Date(2026, 11, 9), Date(2026, 11, 10), Date(2026, 11, 30), Date(2026, 12, 1), Date(2030, 1, 1))) {
            assertEquals(1, out.withholds.count { it.activeOn(d) })
        }
    }

    /** «Закончить»: последний день 30 ноября; записи, которые ещё не начались, убираются, прошлое цело. */
    @Test fun endLine() {
        val j = job0.copy(withholds = listOf(alimony(kid1, until = Date(2026, 6, 30)), alimony(kid1, kid2, from = Date(2026, 7, 1))))
        val out = j.withholdEndedOn("a1", Date(2026, 9, 30))
        assertEquals(listOf(Date(2026, 6, 30), Date(2026, 9, 30)), out.withholds.map { it.until })
        val gone = j.withholdEndedOn("a1", Date(2026, 5, 31))
        assertEquals(listOf(Date(2026, 5, 31)), gone.withholds.map { it.until })
        // Список строк: одна запись на строку.
        assertEquals(1, out.withholdLines(Date(2026, 11, 18)).size)
        assertEquals(Date(2026, 9, 30), out.withholdLines(Date(2026, 11, 18))[0].until)
    }

    // ---------- Деньги на жизнь ----------

    /**
     * Удержание уменьшает приход месяца ровно на удержанное, отдельной траты не создаёт.
     * Ноябрь, 1/4: 10 353 (10 ноября) + 6 655,50 (25 ноября) = 17 008,50 → 1 700 850 коп. Деньги на жизнь в плане меньше.
     */
    @Test fun withholdLowersIncomeAndLife() {
        val plain = engine(job0)
        val held = engine(job0.copy(withholds = listOf(alimony(kid1))))
        assertEquals(1_700_850L, plain.incomes(nov).sumOf { it.amount } - held.incomes(nov).sumOf { it.amount })
        val p = Demo.profile.copy(jobs = listOf(Demo.job.copy(withholds = listOf(alimony(kid1)))))
        assertTrue(Engine(p).plan.first { it.ym == nov }.life < Demo.plan.first { it.ym == nov }.life)
    }

    // ---------- Данные ----------

    /** Запись → чтение: все новые поля удержаний. */
    @Test fun withholdsSurviveBackup() {
        val ws = listOf(
            alimony(kid1, kid2, from = Date(2026, 12, 1), until = Date(2033, 9, 2)).copy(payee = "Анна"),
            Withhold("writ", "Лист", fixed = rub(5_000), afterTax = true, id = "w", severe = true),
            Withhold("union", "Профсоюз", bp = 100),
            Withhold("alimonyAdult", "Алименты супруге", bp = 1000, afterTax = true, id = "s", self = true, payDay = 27, onSfr = true),
        )
        val p = Demo.profile.copy(demo = false, jobs = listOf(Demo.job.copy(withholds = ws)))
        assertEquals(p, ProfileJson.read(ProfileJson.write(p)))
    }

    /** Старая запись без новых полей читается со значениями по умолчанию, а значения по умолчанию в файл не пишутся. */
    @Test fun oldWithholdFormatReads() {
        val old = Withhold("union", "Профсоюзные взносы", bp = 100)
        val p = Demo.profile.copy(demo = false, jobs = listOf(Demo.job.copy(withholds = listOf(old))))
        val text = ProfileJson.write(p)
        assertFalse(text.contains("\"law\""))
        assertFalse(text.contains("\"children\""))
        assertFalse(text.contains("\"severe\""))
        assertEquals(old, ProfileJson.read(text).jobs[0].withholds[0])
        assertEquals("union:Профсоюзные взносы", old.key)
    }

    // ---------- Решения тим-лида: долг, первая выплата записи, очереди, «плачу сам» ----------

    /**
     * Лист 30 000 в месяц, предел 50%. 10 ноября (41 412): удержано 20 706, не удержано 9 294 — это долг по записи.
     * 25 ноября (аванс 26 622): предел 13 311, положено 0 + долг 9 294 → удержано 9 294, на руки 17 328.
     * 10 декабря (44 370): предел 22 185, положено 30 000 → удержано 22 185, долг 7 815.
     */
    @Test fun cutAmountBecomesDebt() {
        val e = engine(job0.copy(withholds = listOf(Withhold("writ", "Лист", fixed = rub(30_000), afterTax = true, id = "w"))))
        assertEquals(2_070_600L, e.flow(nov, "salary:job:2026-10").amount)
        assertEquals(1_732_800L, e.flow(nov, "advance:job:2026-11").amount)
        assertEquals(2_218_500L, e.flow(dec, "salary:job:2026-11").amount)
    }

    /** Твёрдая сумма выбирает первую выплату среди тех, где запись действует: лист 5 000 с 15 ноября — удержан 25 ноября, 10 ноября без удержания. */
    @Test fun fixedTakenFromFirstActivePayment() {
        val e = engine(job0.copy(withholds = listOf(Withhold("writ", "Лист", fixed = rub(5_000), afterTax = true, id = "w", from = Date(2026, 11, 15)))))
        assertEquals(4_141_200L, e.flow(nov, "salary:job:2026-10").amount)
        assertEquals(2_162_200L, e.flow(nov, "advance:job:2026-11").amount)
    }

    /**
     * Алименты закончились (ребёнку 18), лист 30 000 и заём 10 000, база 41 412. Очереди считают только записи с суммой:
     * общий предел 50% = 20 706, лист получает 20 706, заём 0.
     */
    @Test fun endedAlimonyDoesNotRaiseLimit() {
        val r = apply(listOf(alimony(Child("Взрослый", Date(2000, 1, 1))), Withhold("writ", "Лист", fixed = rub(30_000), afterTax = true, id = "w"),
            Withhold("loan", "Заём", fixed = rub(10_000), afterTax = true, id = "l")))
        assertEquals(listOf(0L, 2_070_600L, 0L), r.lines.map { it.taken })
        assertEquals(5000, r.limitBp)
    }

    /** Алименты совершеннолетним: первая очередь, предел 50%: 30 000 → 20 706. */
    @Test fun adultAlimonyHalfLimit() {
        val r = apply(listOf(Withhold("alimonyAdult", "Алименты супруге", fixed = rub(30_000), afterTax = true, id = "a")))
        assertEquals(2_070_600L, r.total)
        assertEquals(1, Withholds.tier(r.lines[0].withhold))
        assertEquals(5000, r.limitBp)
    }

    /**
     * «Плачу сам»: выплаты не уменьшаются (41 412 и 26 622), в плане обязательный платёж 27 ноября: 25% от 41 412 = 10 353
     * плюс 25% от 26 622 = 6 655,50 → 17 008,50.
     */
    @Test fun selfPayIsPaymentNotWithholding() {
        val w = Withhold("alimony", "Алименты", bp = 2500, afterTax = true, id = "s1", self = true, payDay = 27)
        val e = engine(job0.copy(withholds = listOf(w)))
        assertEquals(4_141_200L, e.flow(nov, "salary:job:2026-10").amount)
        assertEquals(2_662_200L, e.flow(nov, "advance:job:2026-11").amount)
        val pay = e.fixed(nov).first { it.ref == "wh:job:s1" }
        assertEquals(Date(2026, 11, 27), pay.date)
        assertEquals(1_700_850L, pay.amount)
        assertEquals(Flow.Kind.PAYMENT, pay.kind)
    }
}
