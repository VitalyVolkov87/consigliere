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
 * (дата выплаты не позже дня ввода), остаются как были, а разница приходит строкой «Перерасчёт за <месяц>» с первой выплатой
 * после дня ввода. Доплата входит в базу НДФЛ в день этой выплаты (FIN-NDFL-YEAR), доудержание делит предел ст. 138 ТК
 * с остальными удержаниями этой выплаты (FIN-WITHHOLD).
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
     * Следующая выплата после 13 ноября — аванс за ноябрь 25 ноября. Он по новым условиям: оклад 52 500 × 9 / 20 = 23 625,
     * районный и северная 36% = 8 505, всего 32 130; НДФЛ с накопленной базы (с начала учёта 1 ноября):
     * основная база после 10 ноября 35 000 (47 600 − 8 100... оклад и премия второй части 60 000 − 25 000 аванса), после аванса 58 625 →
     * 7 621,25 → 7 621, налог аванса 7 621 − 4 550 = 3 071; районная 12 600 → 21 105 → 2 744 (2 743,65), налог 2 744 − 1 638 = 1 106;
     * НДФЛ аванса 4 177.
     * Перерасчёт за октябрь входит в базу в тот же день после аванса: основная 58 625 → 61 625 → 8 011 (8 011,25), налог 8 011 − 7 621 = 390;
     * районная 21 105 → 22 185 → 2 884 (2 884,05), налог 2 884 − 2 744 = 140; НДФЛ перерасчёта 530 (13% от 4 080 = 530,4).
     * Выплата: 32 130 + 4 080 = 36 210, НДФЛ 4 177 + 530 = 4 707, на руки 31 503; перерасчёт на руки 3 550.
     */
    @Test fun recalcComesWithTheNextPayment() {
        val e = engine(indexed)
        val adv = pay(e, indexed, nov, "advance")
        assertEquals(Date(2026, 11, 25), adv.date)
        val r = adv.recalc.single()
        assertEquals(oct, r.ym)
        assertEquals(rub(3_000), r.main)
        assertEquals(rub(1_080), r.district)
        assertEquals(rub(4_080), r.gross)
        assertEquals(rub(530), r.ndfl)
        assertEquals(rub(3_550), r.net)
        assertEquals(rub(32_130), adv.ownGross)
        assertEquals(rub(4_177), adv.ownNdfl)
        assertEquals(rub(36_210), adv.gross)
        assertEquals(rub(4_707), adv.ndfl)
        assertEquals(rub(31_503), adv.net)
        // В плане деньги приходят одной выплатой, сумма с перерасчётом.
        assertEquals(rub(31_503), e.incomes(nov).first { it.ref == adv.ref }.amount)
        // Больше перерасчёта нет: ни в ноябрьской, ни в декабрьской зарплате.
        assertTrue(e.jobPayments(indexed, dec).all { it.recalc.isEmpty() })
        assertEquals(listOf(adv), e.recalcPayments(indexed))
    }

    /** Выплаченное в октябре плюс перерасчёт равно тому, что положено за октябрь по новым условиям: 81 600 + 4 080 = 85 680. */
    @Test fun paidPlusRecalcEqualsEntitled() {
        val e = engine(indexed)
        val rewritten = engine(job.indexedFrom(Date(2026, 10, 1), 500))   // без дня ввода: условие действует и за прошлое
        assertEquals(rub(85_680), rewritten.slip(job.indexedFrom(Date(2026, 10, 1), 500), oct).gross)
        assertEquals(rub(85_680), e.slip(indexed, oct).gross + pay(e, indexed, nov, "advance").recalc.sumOf { it.gross })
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
     * то есть ещё не пришла: отдельной строки нет, зарплата просто считается по новым условиям. Начислено за ноябрь
     * 52 500 + 10 500 + 12 600 + 12 600 = 88 200; аванс 25 ноября уже пришёл по прежним (32 130), вторая часть 88 200 − 32 130 = 56 070.
     * Перерасчёт за октябрь первого ввода остаётся как был.
     */
    @Test fun secondRetroEntryBeforeSalaryIsPaid() {
        val twice = indexed.changedFrom(Date(2026, 11, 1), Date(2026, 12, 1)) { it.copy(northBp = 2000) }
        assertEquals(listOf(today, Date(2026, 12, 1)), twice.terms.mapNotNull { it.enteredOn })
        val e = engine(twice)
        val adv = pay(e, twice, nov, "advance")
        assertEquals(rub(32_130), adv.ownGross)                  // аванс пришёл до второго ввода
        assertEquals(rub(4_080), adv.recalc.sumOf { it.gross })  // перерасчёт первого ввода тот же
        val sal = pay(e, twice, dec, "salary")
        assertEquals(rub(56_070), sal.gross)
        assertTrue(sal.recalc.isEmpty())
        assertEquals(rub(88_200), e.slip(twice, nov).gross)
    }

    /**
     * Отпускные, посчитанные до ввода, остаются как были (вопрос тим-лиду: пересчитывать ли их). Отпуск 2–8 ноября, отпускные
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
     * Доудержание за сентябрь 10 353, за октябрь 7 395 + 10 353 = 17 748; всего 28 101. Приходит с авансом за ноябрь 25 ноября:
     * на руки 26 622, по закону 1/4 = 6 655,50. Вместе 6 655,50 + 28 101 = 34 756,50, а предел для алиментов на детей 70% от 26 622 =
     * 18 635,40. Удержано 18 635,40, 16 121,10 уходит долгом: 10 декабря (вторая часть за ноябрь 44 370, 1/4 = 11 092,50)
     * удерживается 11 092,50 + 16 121,10 = 27 213,60 (предел 31 059).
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
        // 25 ноября: доудержание за октябрь в пределе.
        val adv = pay(e, j, nov, "advance")
        assertEquals(rub(26_622), adv.net)
        val held = e.withhold(j, adv)
        val line = held.lines.single()
        assertEquals(665_550L, line.wanted)                                 // 6 655,50
        assertEquals(listOf(RecalcPart(YearMonth(2026, 9), rub(10_353)), RecalcPart(oct, rub(17_748))), line.recalc)
        assertEquals(7000, held.limitBp)
        assertEquals(1_863_540L, line.taken)                                // 18 635,40
        assertEquals(1_612_110L, line.cut)                                  // 16 121,10 долгом
        assertEquals(adv.net - 1_863_540L, e.incomes(nov).first { it.ref == adv.ref }.amount)
        // 10 декабря: долг к обычной доле.
        val sal = pay(e, j, dec, "salary")
        assertEquals(rub(44_370), sal.net)
        val next = e.withhold(j, sal).lines.single()
        assertEquals(1_109_250L, next.wanted)                               // 11 092,50
        assertEquals(1_612_110L, next.carried)
        assertEquals(1_109_250L + 1_612_110L, next.taken)                   // 27 213,60
        assertEquals(0L, next.cut)
        assertTrue(next.recalc.isEmpty())
    }

    /**
     * Алименты 25% от суммы после НДФЛ изменены задним числом на 33% с 1 октября (введено 13 ноября). Выплаты с 1 октября по 13 ноября
     * прежние: 10 октября (за сентябрь, на руки 41 412) 10 353, 23 октября (29 580) 7 395, 10 ноября (41 412) 10 353. По новой доле
     * положено на 8% больше: 3 312,96 за сентябрь и 2 366,40 + 3 312,96 = 5 679,36 за октябрь.
     * 25 ноября: на руки 26 622, 33% = 8 785,26; вместе с доудержанием 8 785,26 + 3 312,96 + 5 679,36 = 17 777,58 — меньше предела
     * 70% (18 635,40), удержано всё. К выплате 26 622 − 17 777,58 = 8 844,42.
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
        // 25 ноября: 33% плюс доудержание.
        val adv = pay(e, j, nov, "advance")
        val line = e.withhold(j, adv).lines.single()
        assertEquals(878_526L, line.wanted)
        assertEquals(listOf(RecalcPart(YearMonth(2026, 9), 331_296L), RecalcPart(oct, 567_936L)), line.recalc)
        assertEquals(878_526L + 331_296L + 567_936L, line.taken)            // 17 777,58
        assertEquals(0L, line.cut)
        assertEquals(rub(26_622) - 1_777_758L, e.incomes(nov).first { it.ref == adv.ref }.amount)   // 8 844,42
        // Следующие выплаты — просто 33%.
        val sal = pay(e, j, dec, "salary")
        assertEquals(pct(sal.net, 3300), e.withhold(j, sal).total)
        assertTrue(e.withhold(j, sal).lines.single().recalc.isEmpty())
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
     * даёт перерасчёт за октябрь 4 080 с НДФЛ 530. Аванс 25 ноября на руки 36 210 − 4 707 = 31 503 (см. [recalcComesWithTheNextPayment]),
     * алименты 25% = 7 875,75 вместе с долей доплаты (3 550 × 25% = 887,50 из них).
     */
    @Test fun raiseIsWithheldLikeAnyPayment() {
        val j = indexed.withholdAdded(Withhold("alimony", "Алименты", bp = 2500, afterTax = true, id = "al", from = Date(2026, 1, 1)))
        val e = engine(j)
        val adv = pay(e, j, nov, "advance")
        assertEquals(rub(31_503), adv.net)
        val line = e.withhold(j, adv).lines.single()
        assertEquals(787_575L, line.taken)
        assertTrue(line.recalc.isEmpty())
        assertEquals(rub(31_503) - 787_575L, e.incomes(nov).first { it.ref == adv.ref }.amount)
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
