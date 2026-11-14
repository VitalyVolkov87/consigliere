package com.wolfpaw.consigliere.core

import com.wolfpaw.consigliere.core.store.ProfileJson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Задача №28: изменения задним числом. Условие работы или удержание вводят с прошлой даты: выплаты, которые уже пришли
 * (дата выплаты не позже дня ввода), остаются как были, а разница приходит строкой «Перерасчёт за <месяц>» с первой зарплатой
 * (не авансом и не отпускными) после дня ввода. Доплата входит в базу НДФЛ в день этой зарплаты (FIN-NDFL-YEAR), доудержание делит
 * предел ст. 138 ТК с остальными удержаниями этой выплаты (FIN-WITHHOLD).
 *
 * Условия во всех тестах: оклад 50 000, премия 20%, районный 20%, северная 16%, аванс за дни 1–15, выплаты 25-го и 10-го.
 * Октябрь 2026 (22 рабочих дня): начислено 81 600, аванс 23 октября 34 000 (НДФЛ 4 420, на руки 29 580), вторая часть 10 ноября
 * 47 600 (НДФЛ 6 188, на руки 41 412). Ноябрь 2026 (20 рабочих дней, до 15-го 9): аванс 25 ноября 22 500 + 8 100 = 30 600
 * (НДФЛ 2 925 + 1 053 = 3 978, на руки 26 622), начислено за месяц 81 600. «Сегодня» — 13 ноября 2026.
 */
class RecalcTest {
    private val cal = ProductionCalendar.russia()
    private val today = Date(2026, 11, 13)
    private val oct = YearMonth(2026, 10)
    private val nov = YearMonth(2026, 11)
    private val dec = YearMonth(2026, 12)
    private val bonus = listOf(Bonus("Ежемесячная", 2000))
    private val terms = JobTerms(Date(2026, 3, 1), rub(50_000), bonus, districtBp = 2000, northBp = 1600)
    private val job = Job("j", "Работа", listOf(terms))

    private fun profile(j: Job, start: YearMonth = nov) = Profile(false, start, 0, jobs = listOf(j))
    private fun engine(j: Job, start: YearMonth = nov) = Engine(profile(j, start), cal)
    private fun pay(e: Engine, j: Job, ym: YearMonth, kind: String) = e.jobPayments(j, ym).first { it.ref.startsWith("$kind:") }

    /** Индексация 5% с 1 октября, введена 13 ноября (оклад 52 500). */
    private val indexed = job.indexedFrom(Date(2026, 10, 1), 500, today)

    // ---------- Индексация с 1 октября, введённая 13 ноября ----------

    /**
     * Октябрь по новым условиям: оклад 52 500, премия 10 500, на 63 000 районный 12 600 и северная 10 080; начислено 85 680.
     * По прежним 81 600. Разница 4 080: основная база 63 000 − 60 000 = 3 000, районная 22 680 − 21 600 = 1 080.
     * Октябрьские выплаты прежние: аванс 23 октября 34 000, вторая часть 10 ноября 47 600 с НДФЛ 6 188 (на руки 41 412).
     */
    @Test fun pastPaymentsStayAsTheyWere() {
        val e = engine(indexed)
        val old = engine(job)
        val salary = pay(e, indexed, nov, "salary")
        assertEquals(Date(2026, 11, 10), salary.date)
        assertEquals(rub(47_600), salary.gross)
        assertEquals(rub(6_188), salary.ndfl)
        assertEquals(rub(41_412), salary.net)
        assertTrue(salary.recalc.isEmpty())
        assertEquals(pay(old, job, nov, "salary"), salary)
        // Листок октября такой, как он был выплачен.
        val s = e.slip(indexed, oct)
        assertEquals(rub(81_600), s.gross)
        assertEquals(rub(34_000), s.advanceGross)
        assertEquals(rub(41_412), s.salaryNet)
        // Деньги по плану на 10 ноября не изменились.
        assertEquals(old.incomes(nov).first { it.date == Date(2026, 11, 10) }.amount, e.incomes(nov).first { it.date == Date(2026, 11, 10) }.amount)
    }

    /**
     * Перерасчёт приходит с первой зарплатой после дня ввода, не с авансом. Аванс за ноябрь 25 ноября уже по новым условиям
     * (оклад 52 500 × 9 / 20 = 23 625, районный и северная 36% = 8 505, всего 32 130, НДФЛ 4 177, на руки 27 953), перерасчёта в нём нет.
     * Зарплата за ноябрь 10 декабря: начислено 85 680 − аванс 32 130 = 53 550 (основная база 39 375, районная 14 175).
     * Базы с начала учёта (1 ноября): основная после 10 ноября 35 000, после аванса 58 625, после зарплаты 98 000;
     * районная 12 600, 21 105, 35 280. НДФЛ зарплаты: 12 740 − 7 621 = 5 119 и 4 586 − 2 744 = 1 842 (4 586,40 → 4 586), всего 6 961.
     * Перерасчёт за октябрь входит в базу в тот же день после зарплаты: основная 98 000 → 101 000, налог 13 130 − 12 740 = 390;
     * районная 35 280 → 36 360, налог 4 727 − 4 586 = 141 (4 726,80); НДФЛ перерасчёта 531 (налог считается с накопленной базы
     * с округлением до рубля: 13% от 4 080 дали бы 530,40). Выплата: 53 550 + 4 080 = 57 630, НДФЛ 6 961 + 531 = 7 492,
     * на руки 50 138; перерасчёт на руки 3 549.
     */
    @Test fun recalcComesWithTheNextSalary() {
        val e = engine(indexed)
        val adv = pay(e, indexed, nov, "advance")
        assertEquals(Date(2026, 11, 25), adv.date)
        assertTrue(adv.recalc.isEmpty())
        assertEquals(rub(32_130), adv.gross)
        assertEquals(rub(4_177), adv.ndfl)
        assertEquals(rub(27_953), adv.net)
        val sal = pay(e, indexed, dec, "salary")
        assertEquals(Date(2026, 12, 10), sal.date)
        val r = sal.recalc.single()
        assertEquals(oct, r.ym)
        assertEquals(rub(3_000), r.main)
        assertEquals(rub(1_080), r.district)
        assertEquals(rub(4_080), r.gross)
        assertEquals(rub(531), r.ndfl)
        assertEquals(rub(3_549), r.net)
        assertEquals(rub(53_550), sal.ownGross)
        assertEquals(rub(6_961), sal.ownNdfl)
        assertEquals(rub(57_630), sal.gross)
        assertEquals(rub(7_492), sal.ndfl)
        assertEquals(rub(50_138), sal.net)
        // В плане деньги приходят одной выплатой, сумма с перерасчётом; аванс 25 ноября без него.
        assertEquals(rub(50_138), e.incomes(dec).first { it.ref == sal.ref }.amount)
        assertEquals(rub(27_953), e.incomes(nov).first { it.ref == adv.ref }.amount)
        // Больше перерасчёта нет: ни в январской зарплате, ни в других выплатах.
        assertTrue(e.jobPayments(indexed, YearMonth(2027, 1)).all { it.recalc.isEmpty() })
        assertEquals(listOf(sal), e.recalcPayments(indexed))
    }

    /** Выплаченное в октябре плюс перерасчёт равно тому, что положено за октябрь по новым условиям: 81 600 + 4 080 = 85 680. */
    @Test fun paidPlusRecalcEqualsEntitled() {
        val e = engine(indexed)
        val rewritten = engine(job.indexedFrom(Date(2026, 10, 1), 500))   // без дня ввода: условие действует и за прошлое
        assertEquals(rub(85_680), rewritten.slip(job.indexedFrom(Date(2026, 10, 1), 500), oct).gross)
        assertEquals(rub(85_680), e.slip(indexed, oct).gross + pay(e, indexed, dec, "salary").recalc.sumOf { it.gross })
    }

    /**
     * Оклад повышен, северная надбавка снижена задним числом: с 1 октября оклад 52 500, северная 10% (введено 13 ноября).
     * Октябрь по новым условиям: основная база 52 500 + 10 500 = 63 000 (было 60 000, +3 000), районная 12 600 + 6 300 = 18 900
     * (было 21 600, −2 700). Общая разница 300 больше нуля: приходит вся, и основная часть +3 000, и районная −2 700 со своим знаком
     * (раньше районная часть обрезалась нулём отдельно и приходило бы 3 000). Аванс за ноябрь: 23 625 основной и 30% = 7 087,50
     * районной; зарплата за ноябрь: основная 63 000 − 23 625 = 39 375, районная 18 900 − 7 087,50 = 11 812,50, начислено 51 187,50, НДФЛ
     * (12 740 − 7 621) + (4 095 − 2 559) = 5 119 + 1 536 = 6 655. Базы до перерасчёта: основная 98 000, районная 31 500.
     * Перерасчёт: основная 98 000 → 101 000, налог 390; районная 31 500 → 28 800, налог 3 744 − 4 095 = −351. НДФЛ строки 39, на руки 261.
     */
    @Test fun raiseWithNorthCutKeepsPartSigns() {
        val j = job.changedFrom(Date(2026, 10, 1), today) { it.copy(salary = rub(52_500), northBp = 1000) }
        val e = engine(j)
        val sal = pay(e, j, dec, "salary")
        val r = sal.recalc.single()
        assertEquals(oct, r.ym)
        assertEquals(rub(3_000), r.main)
        assertEquals(-rub(2_700), r.district)
        assertEquals(rub(300), r.gross)
        assertEquals(rub(39), r.ndfl)
        assertEquals(rub(261), r.net)
        assertEquals(rub(51_187) + 50, sal.ownGross)
        assertEquals(rub(6_655), sal.ownNdfl)
        assertEquals(rub(51_487) + 50, sal.gross)
        assertTrue(pay(e, j, nov, "advance").recalc.isEmpty())
    }

    /**
     * Отпускные, выплаченные до ввода, пересчитываются, если повышение попало в расчётный период (ПП № 922, п. 16). Отпуск 2–8 ноября,
     * отпускные 30 октября; индексация 5% «для всех» с 1 октября введена 13 ноября. Выплачено: 12 × 81 600 = 979 200 / 12 / 29,3 =
     * 2 784,98, за 7 дней 19 494,86. Если бы повышение знали: 11 месяцев до него 81 600 × 1,05 = 85 680 и октябрь 85 680 — 12 × 85 680 =
     * 1 028 160 / 12 / 29,3 = 2 924,23, за 7 дней 20 469,61. Разница 974,75 приходит с зарплатой за ноябрь 10 декабря отдельной строкой
     * «Перерасчёт отпускных за ноябрь», рядом с перерасчётом зарплаты за октябрь 4 080 (основная 3 000, районная 1 080).
     * Ноябрь с отпуском (16 из 20 дней): основная база 42 000 + 8 400 = 50 400, районная 10 080 + 8 064 = 18 144; аванс 25 ноября за 5 дней
     * 13 125 + 4 725; зарплата: основная 37 275, районная 13 419. Основная база с 1 октября до перерасчёта: 35 000 (вторая часть за сентябрь)
     * + 25 000 (аванс) + 19 494,86 (отпускные) + 35 000 + 13 125 + 37 275 = 164 894,86; районная 12 600 + 9 000 + 12 600 + 4 725 + 13 419 = 52 344.
     * Перерасчёт зарплаты: основная 164 894,86 → 167 894,86, налог 21 826 − 21 436 = 390; районная 52 344 → 53 424, налог 6 945 − 6 805 = 140;
     * НДФЛ 530. Перерасчёт отпускных: 167 894,86 → 168 869,61, налог 21 953 − 21 826 = 127.
     */
    @Test fun vacationRecalcComesWithSalary() {
        val first = Vacation(Date(2026, 11, 2), Date(2026, 11, 8))
        val j = job.copy(vacations = listOf(first)).indexedFrom(Date(2026, 10, 1), 500, today)
        val e = engine(j, oct)
        val paid = e.vacationPays(j).single()
        assertEquals(Date(2026, 10, 30), paid.date)
        assertEquals(7 * 278_498L, paid.gross)              // 19 494,86: выплачено по прежним условиям
        val sal = pay(e, j, dec, "salary")
        assertEquals(Date(2026, 12, 10), sal.date)
        val (rs, rv) = sal.recalc
        assertEquals(oct, rs.ym)
        assertNull(rs.vacation)
        assertEquals(rub(4_080), rs.gross)
        assertEquals(rub(530), rs.ndfl)
        assertEquals(nov, rv.ym)
        assertEquals(first.start, rv.vacation)
        assertEquals(97_475L, rv.main)                      // 974,75
        assertEquals(0L, rv.district)
        assertEquals(rub(127), rv.ndfl)
        assertEquals(7 * 292_423L, paid.gross + rv.gross)   // 20 469,61: что положено с повышением
        assertEquals(listOf(sal), e.recalcPayments(j))
        // Перерасчёт отпускных приходит только с зарплатой: ни в авансе, ни в отпускных его нет.
        assertTrue(pay(e, j, nov, "advance").recalc.isEmpty())
        assertEquals(7 * 278_498L, e.jobPayments(j, oct).first { it.ref.startsWith("vacation:") }.gross)
    }

    /** Без дня ввода запись действует и за прошлое, как раньше: исправление, перерасчёта нет. */
    @Test fun withoutEnteredDayThePastIsRewritten() {
        val j = job.indexedFrom(Date(2026, 10, 1), 500)
        assertNull(j.terms.last().enteredOn)
        val e = engine(j)
        assertEquals(rub(85_680), e.slip(j, oct).gross)
        assertTrue(e.jobPayments(j, nov).all { it.recalc.isEmpty() })
    }

    /** Дата не раньше сегодня — не задним числом: дня ввода нет, выплаты считаются целиком по новой записи. */
    @Test fun futureDateIsNotRetro() {
        assertNull(job.indexedFrom(Date(2026, 11, 13), 500, today).terms.last().enteredOn)
        assertNull(job.indexedFrom(Date(2026, 12, 1), 500, today).terms.last().enteredOn)
        assertEquals(today, job.indexedFrom(Date(2026, 11, 12), 500, today).terms.last().enteredOn)
    }

    /** Запись на ту же дату — исправление: день ввода прежней записи остаётся (прежняя запись не задним числом — и новая тоже). */
    @Test fun sameDateKeepsEnteredDay() {
        val again = indexed.changedFrom(Date(2026, 10, 1), Date(2026, 11, 20)) { it.copy(salary = rub(54_000)) }
        assertEquals(today, again.terms.last().enteredOn)
        val fix = job.changedFrom(Date(2026, 3, 1), Date(2026, 11, 20)) { it.copy(salary = rub(51_000)) }
        assertNull(fix.terms.single().enteredOn)
    }

    /** Понижение оклада задним числом ничего не забирает назад: прошлые выплаты прежние, перерасчёта нет. */
    @Test fun retroCutGivesNoRecalc() {
        val cut = job.changedFrom(Date(2026, 10, 1), today) { it.copy(salary = rub(45_000)) }
        val e = engine(cut)
        assertTrue(e.recalcPayments(cut).isEmpty())
        assertEquals(rub(41_412), pay(e, cut, nov, "salary").net)
        // Ноябрь уже по новому окладу: 45 000 × 9 / 20 = 20 250 + 36% = 7 290 → аванс 27 540.
        assertEquals(rub(27_540), pay(e, cut, nov, "advance").gross)
    }

    /**
     * Второй ввод задним числом: с 1 ноября северная 20% (вместо 16%), введён 1 декабря. Зарплата за ноябрь придёт 10 декабря,
     * то есть ещё не пришла: отдельной строки за ноябрь нет, зарплата просто считается по новым условиям. Начислено за ноябрь
     * 52 500 + 10 500 + 12 600 + 12 600 = 88 200; аванс 25 ноября уже пришёл по прежним (32 130), вторая часть 88 200 − 32 130 = 56 070.
     * Перерасчёт за октябрь первого ввода остаётся как был и приходит с той же зарплатой 10 декабря: 56 070 + 4 080 = 60 150.
     */
    @Test fun secondRetroEntryBeforeSalaryIsPaid() {
        val twice = indexed.changedFrom(Date(2026, 11, 1), Date(2026, 12, 1)) { it.copy(northBp = 2000) }
        assertEquals(listOf(today, Date(2026, 12, 1)), twice.terms.mapNotNull { it.enteredOn })
        val e = engine(twice)
        val adv = pay(e, twice, nov, "advance")
        assertEquals(rub(32_130), adv.ownGross)                  // аванс пришёл до второго ввода
        assertTrue(adv.recalc.isEmpty())
        val sal = pay(e, twice, dec, "salary")
        assertEquals(rub(56_070), sal.ownGross)
        assertEquals(rub(4_080), sal.recalc.sumOf { it.gross })  // перерасчёт первого ввода тот же
        assertEquals(rub(60_150), sal.gross)
        assertEquals(rub(88_200), e.slip(twice, nov).gross)
    }

    /**
     * Отпускные, посчитанные до ввода, остаются такими, как выплачены; разницу приносит перерасчёт ([vacationRecalcComesWithSalary]).
     * Отпуск 2–8 ноября, отпускные
     * приходят 30 октября (за 3 дня; 30 октября — пятница). Расчётный период ноябрь 2025 – октябрь 2026, каждый месяц 81 600:
     * 979 200 / 12 / 29,3 = 2 784,98, за 7 дней 19 494,86. Индексация 5% «для всех» с 1 октября, введённая 13 ноября, на них не влияет;
     * отпуск, который начинается после ввода (7–13 декабря), считается с коэффициентом 1,05. Расчётный период декабрь 2025 – ноябрь 2026:
     * десять месяцев до повышения 81 600 × 1,05 = 85 680 и октябрь 85 680 (уже по новому окладу, без коэффициента) — 11 × 85 680 = 942 480;
     * ноябрь с отпуском 2–8 ноября: рабочих дней 16 из 20, оклад 52 500 × 16 / 20 = 42 000, премия 8 400, районный 10 080, северная
     * 8 064 — 68 544, и 7 дней отпуска не берутся в делитель: 29,3 / 30 × 23 = 22,46. Заработок 1 011 024, делитель 11 × 29,3 + 22,46 = 344,76;
     * средний дневной 10 110 240 000 / 34 476 = 293 254 коп. = 2 932,54, за 7 дней 20 527,78.
     */
    @Test fun vacationPaidBeforeStaysAsPaid() {
        val first = Vacation(Date(2026, 11, 2), Date(2026, 11, 8))
        val later = Vacation(Date(2026, 12, 7), Date(2026, 12, 13))
        val j = job.copy(vacations = listOf(first, later)).indexedFrom(Date(2026, 10, 1), 500, today)
        val e = engine(j, oct)
        val v = e.vacationPays(j)
        assertEquals(Date(2026, 10, 30), v[0].date)
        assertEquals(7 * 278_498L, v[0].gross)
        assertEquals(rub(2_784) + 98, e.avgDaily(j, first))
        // Расчёт без записи задним числом той же отпускной выплаты: по новым условиям было бы больше.
        val rewritten = job.copy(vacations = listOf(first)).indexedFrom(Date(2026, 10, 1), 500)
        assertTrue(engine(rewritten, oct).vacationPays(rewritten)[0].gross > v[0].gross)
        assertEquals(7 * 293_254L, v[1].gross)
    }

    // ---------- Удержания задним числом ----------

    /**
     * Алименты 1/4 («по закону», один ребёнок) с 1 октября, введены 13 ноября; учёт с октября. Удержание действует по дате выплаты,
     * поэтому выплаты с 1 октября по 13 ноября уже пришли без алиментов: вторая часть за сентябрь 10 октября (на руки 41 412),
     * аванс 23 октября (29 580) и вторая часть за октябрь 10 ноября (41 412). С них положено 1/4: 10 353, 7 395 и 10 353.
     * Доудержание за сентябрь 10 353, за октябрь 7 395 + 10 353 = 17 748; всего 28 101. Аванс 25 ноября (на руки 26 622) идёт
     * без доудержания: только 1/4 = 6 655,50. Доудержание приходит с зарплатой за ноябрь 10 декабря: на руки 44 370, 1/4 = 11 092,50,
     * вместе 11 092,50 + 28 101 = 39 193,50, а предел для алиментов на детей 70% от 44 370 = 31 059. Удержано 31 059, 8 134,50 уходит
     * долгом: аванс 25 декабря удерживает 1/4 и долг 8 134,50 (в пределе).
     */
    @Test fun alimonyFromThePastIsWithheldLaterWithinTheLimit() {
        val kid = Child("Ребёнок", Date(2015, 5, 5))
        val alimony = Withhold("alimony", "Алименты", afterTax = true, law = true, children = listOf(kid), from = Date(2026, 10, 1), id = "al")
        val j = job.withholdAdded(alimony, today)
        val w = j.withholds.single()
        assertEquals(today, w.enteredOn)
        val e = engine(j, oct)
        // Прошлые выплаты: без алиментов.
        val octAdv = pay(e, j, oct, "advance")
        val octSal = pay(e, j, nov, "salary")
        assertEquals(rub(29_580), octAdv.net)
        assertEquals(0L, e.withhold(j, octAdv).total)
        assertEquals(0L, e.withhold(j, octSal).total)
        assertEquals(rub(41_412), e.incomes(nov).first { it.ref == octSal.ref }.amount)
        // 25 ноября: аванс, только обычная доля.
        val adv = pay(e, j, nov, "advance")
        assertEquals(rub(26_622), adv.net)
        val advLine = e.withhold(j, adv).lines.single()
        assertEquals(665_550L, advLine.wanted)                              // 6 655,50
        assertTrue(advLine.recalc.isEmpty())
        assertEquals(665_550L, advLine.taken)
        // 10 декабря: зарплата за ноябрь, доудержание в пределе.
        val sal = pay(e, j, dec, "salary")
        assertEquals(rub(44_370), sal.net)
        val held = e.withhold(j, sal)
        val line = held.lines.single()
        assertEquals(1_109_250L, line.wanted)                               // 11 092,50
        assertEquals(listOf(RecalcPart(YearMonth(2026, 9), rub(10_353)), RecalcPart(oct, rub(17_748))), line.recalc)
        assertEquals(7000, held.limitBp)
        assertEquals(3_105_900L, line.taken)                                // 31 059
        assertEquals(813_450L, line.cut)                                    // 8 134,50 долгом
        assertEquals(sal.net - 3_105_900L, e.incomes(dec).first { it.ref == sal.ref }.amount)
        // 25 декабря: долг к обычной доле.
        val next = e.withhold(j, pay(e, j, dec, "advance")).lines.single()
        assertEquals(813_450L, next.carried)
        assertEquals(next.wanted + 813_450L, next.taken)
        assertEquals(0L, next.cut)
        assertTrue(next.recalc.isEmpty())
    }

    /**
     * Алименты 25% от суммы после НДФЛ изменены задним числом на 33% с 1 октября (введено 13 ноября). Выплаты с 1 октября по 13 ноября
     * прежние: 10 октября (за сентябрь, на руки 41 412) 10 353, 23 октября (29 580) 7 395, 10 ноября (41 412) 10 353. По новой доле
     * положено на 8% больше: 3 312,96 за сентябрь и 2 366,40 + 3 312,96 = 5 679,36 за октябрь.
     * 25 ноября (аванс, на руки 26 622): только 33% = 8 785,26. 10 декабря (зарплата, на руки 44 370): 33% = 14 642,10 и доудержание
     * 3 312,96 + 5 679,36 = 8 992,32, вместе 23 634,42 — меньше предела 70% (31 059), удержано всё. К выплате 44 370 − 23 634,42 = 20 735,58.
     */
    @Test fun alimonyRaisedFromThePast() {
        val base = job.withholdAdded(Withhold("alimony", "Алименты", bp = 2500, afterTax = true, id = "al", from = Date(2026, 1, 1)))
        val j = base.withholdChangedFrom("al", Date(2026, 10, 1), Withhold("alimony", "Алименты", bp = 3300, afterTax = true), today)
        val e = engine(j, oct)
        assertEquals(listOf(Date(2026, 1, 1), Date(2026, 10, 1)), j.withholds.map { it.from })
        assertEquals(Date(2026, 9, 30), j.withholds.first().until)
        assertEquals(listOf(WithholdCut(today, null)), j.withholds.first().cuts)
        assertEquals(today, j.withholds.last().enteredOn)
        // Прошлое: 25% с аванса и с зарплаты.
        assertEquals(739_500L, e.withhold(j, pay(e, j, oct, "advance")).total)
        assertEquals(1_035_300L, e.withhold(j, pay(e, j, nov, "salary")).total)
        assertEquals(1_035_300L, e.withhold(j, pay(e, j, oct, "salary")).total)
        // 25 ноября: аванс, только 33%.
        val adv = pay(e, j, nov, "advance")
        val advLine = e.withhold(j, adv).lines.single()
        assertEquals(878_526L, advLine.wanted)
        assertTrue(advLine.recalc.isEmpty())
        assertEquals(878_526L, advLine.taken)
        assertEquals(rub(26_622) - 878_526L, e.incomes(nov).first { it.ref == adv.ref }.amount)   // 17 836,74
        // 10 декабря: 33% плюс доудержание.
        val sal = pay(e, j, dec, "salary")
        val line = e.withhold(j, sal).lines.single()
        assertEquals(1_464_210L, line.wanted)
        assertEquals(listOf(RecalcPart(YearMonth(2026, 9), 331_296L), RecalcPart(oct, 567_936L)), line.recalc)
        assertEquals(1_464_210L + 331_296L + 567_936L, line.taken)          // 23 634,42
        assertEquals(0L, line.cut)
        assertEquals(rub(44_370) - 2_363_442L, e.incomes(dec).first { it.ref == sal.ref }.amount)   // 20 735,58
        // Следующие выплаты — просто 33%.
        val next = pay(e, j, dec, "advance")
        assertEquals(pct(next.net, 3300), e.withhold(j, next).total)
        assertTrue(e.withhold(j, next).lines.single().recalc.isEmpty())
    }

    /** Прошлая дата обрывает прежнюю запись только в расчёте: до дня ввода она действовала по-старому. */
    @Test fun cutRecordIsKnownAsItWas() {
        val base = job.withholdAdded(Withhold("loan", "Заём", bp = 1000, afterTax = true, id = "ln", from = Date(2026, 1, 1), until = Date(2026, 12, 31)))
        val j = base.withholdChangedFrom("ln", Date(2026, 10, 1), Withhold("loan", "Заём", bp = 500, afterTax = true), today)
        val old = j.withholds.first()
        assertEquals(Date(2026, 9, 30), old.until)
        assertEquals(Date(2026, 12, 31), old.knownAt(Date(2026, 11, 12))?.until)   // до 13 ноября
        assertEquals(Date(2026, 9, 30), old.knownAt(today)?.until)
        assertNull(j.withholds.last().knownAt(Date(2026, 11, 12)))                  // новой записи ещё не было
        assertNotNull(j.withholds.last().knownAt(today))
        assertEquals(listOf(today), j.withholdCutDates())
    }

    /**
     * Доплата облагается алиментами, как любая выплата: алименты 25% от суммы после НДФЛ (запись давнишняя), индексация задним числом
     * даёт перерасчёт за октябрь 4 080 с НДФЛ 531. Зарплата 10 декабря на руки 57 630 − 7 492 = 50 138 (см. [recalcComesWithTheNextSalary]),
     * алименты 25% = 12 534,50, из них с доплаты 3 549 × 25% = 887,25. К выплате 50 138 − 12 534,50 = 37 603,50.
     */
    @Test fun raiseIsWithheldLikeAnyPayment() {
        val j = indexed.withholdAdded(Withhold("alimony", "Алименты", bp = 2500, afterTax = true, id = "al", from = Date(2026, 1, 1)))
        val e = engine(j)
        val sal = pay(e, j, dec, "salary")
        assertEquals(rub(50_138), sal.net)
        val line = e.withhold(j, sal).lines.single()
        assertEquals(1_253_450L, line.taken)
        assertTrue(line.recalc.isEmpty())
        assertEquals(rub(50_138) - 1_253_450L, e.incomes(dec).first { it.ref == sal.ref }.amount)
    }

    /** Запись «плачу сам» задним числом: к выплатам, которые уже пришли, не относится; недоплата прошлых месяцев в план не ставится. */
    @Test fun selfPaidFromThePastStartsFromNextPayment() {
        val self = Withhold("alimony", "Алименты", bp = 2500, afterTax = true, id = "al", from = Date(2026, 10, 1), self = true, payDay = 27)
        val j = job.withholdAdded(self, today)
        val e = engine(j, oct)
        assertTrue(e.fixed(oct).none { it.ref.startsWith("wh:") })
        // Ноябрь: аванс 25 ноября на руки 26 622 (после 13 ноября) — 25% = 6 655,50; зарплата 10 ноября не входит.
        assertEquals(665_550L, e.fixed(nov).single { it.ref.startsWith("wh:") }.amount)
    }

    // ---------- Сверка ----------

    /**
     * Деньги на счёте на 13 ноября такие же, как до ввода: выплаты октября и 10 ноября не изменились, поэтому сверка за прошлый
     * период не находит разницы. Если бы условие переписало прошлое, расчётный остаток вырос бы на 3 550 + 29 580·… (доплата с НДФЛ).
     */
    @Test fun reconcileFindsNoFalseDifference() {
        val acc = listOf(Account("Карта", Account.Kind.OWN, rub(100_000)))
        fun prof(j: Job) = Profile(false, oct, 0, jobs = listOf(j), accounts = acc, balancesAt = Date(2026, 10, 1))
        val before = Engine(prof(job), cal).balances(today).first { it.name == "Карта" }.balance
        val after = Engine(prof(indexed), cal).balances(today).first { it.name == "Карта" }.balance
        assertEquals(before, after)
        val rewritten = Engine(prof(job.indexedFrom(Date(2026, 10, 1), 500)), cal).balances(today).first { it.name == "Карта" }.balance
        assertTrue(rewritten > before)
        val d = Reconcile.draft(Engine(prof(indexed), cal), today, mapOf("Карта" to before))
        assertEquals(0L, d.entries.single().diff)
    }

    // ---------- Данные ----------

    /** Дни ввода и обрывы переживают запись в файл и чтение обратно; в старом файле их нет — читается как раньше. */
    @Test fun roundTripAndOldFiles() {
        val j = job.indexedFrom(Date(2026, 10, 1), 500, today)
            .withholdAdded(Withhold("loan", "Заём", bp = 1000, afterTax = true, id = "ln", from = Date(2026, 1, 1), until = Date(2026, 12, 31)))
            .withholdChangedFrom("ln", Date(2026, 10, 1), Withhold("loan", "Заём", bp = 500, afterTax = true), today)
            .withholdAdded(Withhold("alimony", "Алименты", bp = 2500, afterTax = true, id = "al", from = Date(2026, 9, 1)), Date(2026, 11, 20))
        val p = profile(j)
        val back = ProfileJson.read(ProfileJson.write(p))
        assertEquals(p, back)
        assertEquals(today, back.jobs.single().terms.last().enteredOn)
        assertEquals(listOf(WithholdCut(today, Date(2026, 12, 31))), back.jobs.single().withholds.first().cuts)
        assertEquals(Date(2026, 11, 20), back.jobs.single().withholds.last().enteredOn)
        // Профиль без записей задним числом ничего об этом не пишет.
        val plain = ProfileJson.write(profile(job.withholdAdded(Withhold("loan", "Заём", bp = 1000, id = "ln"))))
        assertFalse(plain.contains("enteredOn"))
        assertFalse(plain.contains("cuts"))
        assertNull(ProfileJson.read(plain).jobs.single().terms.single().enteredOn)
        assertNull(ProfileJson.read(plain).jobs.single().withholds.single().enteredOn)
    }
}
