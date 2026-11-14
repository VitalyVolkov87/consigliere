package com.wolfpaw.consigliere.core

import com.wolfpaw.consigliere.core.store.ProfileJson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Задача №34: премия суммой и процентом, разовая с датой выплаты, квартальная и годовая, негарантированная (FIN-BONUS, FIN-SALARY).
 * Условия в большинстве тестов, как в NdflYearTest: оклад 500 000, районный коэффициент 20% (районная база), аванс фиксированной
 * суммой 450 000 (оклад целиком, без надбавок), поэтому числа не зависят от рабочих дней месяца. Полный месяц даёт основную базу
 * 500 000 и районную 100 000. Календарь 2027: аванс 25-го (25 января, 25 февраля, 25 марта — будни), вторая часть 10-го следующего
 * месяца (10 февраля и 10 марта — среды; 10 апреля — суббота, платят в пятницу 9 апреля). 1 апреля 2027 — четверг.
 */
class BonusTest {
    private val cal = ProductionCalendar.russia()
    private val terms = JobTerms(from = Date(2026, 1, 1), salary = rub(500_000), districtBp = 2000, advanceFixed = rub(450_000))
    private fun ym(m: Int, y: Int = 2027) = YearMonth(y, m)
    private fun job(vararg b: Bonus, t: JobTerms = terms) = Job("j", "Работа", listOf(t.copy(bonuses = b.toList())))
    private fun engine(j: Job) = Engine(Profile(false, ym(1), 0, jobs = listOf(j)), cal)
    private val once = Bonus("Разовая", 0, fixed = rub(1_500_000), payDate = Date(2027, 4, 1))

    /**
     * Разовая премия 1 500 000 с районным коэффициентом, выплата 1 апреля 2027 отдельно от зарплаты.
     * Основная база до 1 апреля: авансы января–марта 3 × 450 000 и вторые части января и февраля 2 × 50 000 = 1 450 000.
     * Налог с базы после премии 2 950 000: 2 400 000 × 13% = 312 000 и 550 000 × 15% = 82 500, всего 394 500;
     * до премии 1 450 000 × 13% = 188 500. НДФЛ с премии 394 500 − 188 500 = 206 000.
     * Районная база: вторые части января и февраля 2 × 100 000 = 200 000; премия даёт 20% × 1 500 000 = 300 000.
     * Налог 13% с 300 000 = 39 000 (500 000 × 13% = 65 000 − 200 000 × 13% = 26 000). Начислено 1 800 000, НДФЛ 245 000, на руки 1 555 000.
     * Вторая часть за март (9 апреля) идёт после премии: 50 000 выше 2,4 млн по 15% = 7 500 (без премии было бы 13% = 6 500),
     * поэтому НДФЛ основной базы за март 58 500 (аванс 25 марта по 13%) + 7 500 = 66 000.
     */
    @Test fun onceFixedBonusIsPaidOnItsDateAndTaxedFromAccumulatedBase() {
        val j = job(once)
        val e = engine(j)
        val pay = e.jobPayments(j, ym(4)).single { it.title.startsWith("Премия") }
        assertEquals(Date(2027, 4, 1), pay.date)
        assertEquals("Премия «Разовая»", pay.title)
        assertTrue(pay.ref.startsWith("bonus:j:"))
        assertEquals(rub(1_800_000), pay.gross)
        assertEquals(rub(245_000), pay.ndfl)
        assertEquals(rub(1_555_000), pay.net)
        // В план приходит в свою дату, не с зарплатой за март.
        val flow = e.incomes(ym(4)).single { it.title.startsWith("Премия") }
        assertEquals(Date(2027, 4, 1), flow.date)
        assertEquals(rub(1_555_000), flow.amount)
        // Зарплата за март не включает премию: 50 000 + 100 000.
        assertEquals(rub(150_000), e.jobPayments(j, ym(4)).single { it.ref.startsWith("salary:") }.gross)
        assertEquals(rub(66_000), e.slip(j, ym(3)).ndflMain)
        assertEquals(rub(65_000), engine(job()).slip(job(), ym(3)).ndflMain)
        // В другие месяцы премии нет.
        assertTrue(e.jobPayments(j, ym(5)).none { it.title.startsWith("Премия") })
    }

    /** Разовая премия без районного и северной: приходит только сумма, НДФЛ по основной базе. 100 000 при базе 1 450 000: 13% = 13 000. */
    @Test fun onceBonusWithoutCoefficients() {
        val j = job(Bonus("Разовая", 0, fixed = rub(100_000), withCoefficients = false, payDate = Date(2027, 4, 1)))
        val pay = engine(j).jobPayments(j, ym(4)).single { it.title.startsWith("Премия") }
        assertEquals(rub(100_000), pay.gross)
        assertEquals(rub(13_000), pay.ndfl)
    }

    /**
     * Квартальная премия 10% от оклада за отработанные дни, март 2027 (в марте, июне, сентябре, декабре), весь месяц отработан:
     * 500 000 × 10% = 50 000; районный 20% × (500 000 + 50 000) = 110 000; начислено за март 660 000, за февраль без премии 600 000.
     * Приходит с зарплатой за март 9 апреля: (550 000 − 450 000) + 110 000 = 210 000.
     * НДФЛ: основная база до выплаты 1 450 000 (3 аванса и 2 вторые части), 13% с 1 550 000 = 201 500 − 188 500 = 13 000;
     * районная: 200 000 → 310 000, 13% = 40 300 − 26 000 = 14 300. Всего 27 300, на руки 182 700.
     */
    @Test fun quarterlyPercentBonusComesWithTheSalary() {
        val j = job(Bonus("Квартальная", 1000, months = listOf(3, 6, 9, 12)))
        val e = engine(j)
        val mar = e.slip(j, ym(3))
        assertEquals(rub(50_000), mar.bonus)
        assertEquals(listOf(Bonus("Квартальная", 1000, months = listOf(3, 6, 9, 12)) to rub(50_000)), mar.bonusLines.map { it.bonus to it.amount })
        assertEquals(rub(110_000), mar.district)
        assertEquals(rub(660_000), mar.gross)
        assertEquals(rub(600_000), e.slip(j, ym(2)).gross)
        assertEquals(rub(600_000), e.slip(j, ym(4)).gross)
        val sal = e.jobPayments(j, ym(4)).single { it.ref.startsWith("salary:") }
        assertEquals(Date(2027, 4, 9), sal.date)
        assertEquals(rub(210_000), sal.gross)
        assertEquals(rub(27_300), sal.ndfl)
        assertEquals(rub(182_700), sal.net)
    }

    /**
     * Годовая премия 50% полного оклада в декабре. Оклад 50 000, районный 20%, северная 16%, декабрь 2026 отработан полностью:
     * премия 25 000; районный 20% × 75 000 = 15 000 и северная 16% × 75 000 = 12 000; начислено 50 000 + 25 000 + 15 000 + 12 000 = 102 000.
     * В январе премии нет: 50 000 × 1,36 = 68 000.
     * Через движок (оклад 500 000, аванс 450 000): декабрь 2027 — премия 250 000, основная база 750 000, районный 150 000;
     * зарплата за декабрь приходит в январе 2028: (750 000 − 450 000) + 150 000 = 450 000.
     */
    @Test fun annualBonusInItsMonthOnly() {
        val t = JobTerms(Date(2024, 1, 1), rub(50_000), listOf(Bonus("Годовая", 5000, onWorked = false, months = listOf(12))), districtBp = 2000, northBp = 1600)
        val dec = Payroll(cal, t).month(YearMonth(2026, 12))
        assertEquals(rub(25_000), dec.bonus)
        assertEquals(rub(15_000), dec.district)
        assertEquals(rub(12_000), dec.north)
        assertEquals(rub(102_000), dec.gross)
        assertEquals(rub(68_000), Payroll(cal, t).month(YearMonth(2027, 1)).gross)
        val j = job(Bonus("Годовая", 5000, onWorked = false, months = listOf(12)))
        val e = engine(j)
        val s = e.slip(j, ym(12))
        assertEquals(rub(250_000), s.bonus)
        val pay = e.jobPayments(j, s.salaryDate.ym).single { it.ref == "salary:j:2027-12" }
        assertEquals(rub(450_000), pay.gross)
    }

    /**
     * Сумма вместо процента: 10 000 в месяц, ноябрь 2026 (20 рабочих дней), больничный 9–13 ноября (5 рабочих дней).
     * Оклад 50 000 × 15 / 20 = 37 500; сумма не уменьшается больничным: 10 000; районный 20% × 47 500 = 9 500; северная 16% × 47 500 = 7 600.
     * Начислено 37 500 + 10 000 + 9 500 + 7 600 = 64 600. Без надбавок на премию: районный 20% × 37 500 = 7 500, северная 16% × 37 500 = 6 000,
     * начислено 37 500 + 10 000 + 7 500 + 6 000 = 61 000.
     */
    @Test fun fixedAmountIsNotCutBySickLeave() {
        val t = JobTerms(Date(2024, 1, 1), rub(50_000), listOf(Bonus("Сумма", 0, fixed = rub(10_000))), districtBp = 2000, northBp = 1600)
        val sick = listOf(SickLeave(Date(2026, 11, 9), Date(2026, 11, 13)))
        val p = Payroll(cal, t).month(YearMonth(2026, 11), sick = sick)
        assertEquals(rub(37_500), p.base)
        assertEquals(rub(10_000), p.bonus)
        assertEquals(rub(9_500), p.district)
        assertEquals(rub(7_600), p.north)
        assertEquals(rub(64_600), p.gross)
        val plain = Payroll(cal, t.copy(bonuses = listOf(Bonus("Сумма", 0, fixed = rub(10_000), withCoefficients = false)))).month(YearMonth(2026, 11), sick = sick)
        assertEquals(rub(10_000), plain.bonus)
        assertEquals(rub(7_500), plain.district)
        assertEquals(rub(6_000), plain.north)
        assertEquals(rub(61_000), plain.gross)
    }

    /**
     * Сумма делится по рабочим дням куска, как оклад с базой «полный оклад»: октябрь 2026 — 22 рабочих дня, оклад 50 000 до 14 октября
     * (10 дней) и 60 000 с 15-го (12 дней). Премия 12 000: 12 000 × 10 / 22 = 5 454,55 и 12 000 × 12 / 22 = 6 545,45; всего 12 000,00.
     */
    @Test fun fixedAmountSplitByWorkdays() {
        val fx = listOf(Bonus("Сумма", 0, fixed = rub(12_000)))
        val history = listOf(JobTerms(Date(2026, 3, 1), rub(50_000), fx), JobTerms(Date(2026, 10, 15), rub(60_000), fx))
        assertEquals(rub(12_000), Payroll(cal, history).month(YearMonth(2026, 10)).bonus)
        assertEquals(rub(12_000), Payroll(cal, listOf(history[0])).month(YearMonth(2026, 10)).bonus)
    }

    /**
     * Негарантированная премия в план не входит, ни периодическая, ни разовая: начислено за март 600 000, вторая часть 50 000 + 100 000,
     * в апреле нет строки «Премия». Те же премии с гарантией входят (см. тесты выше).
     */
    @Test fun nonGuaranteedBonusIsNotInThePlan() {
        val j = job(Bonus("Квартальная", 1000, guaranteed = false, months = listOf(3, 6, 9, 12)), Bonus("Разовая", 0, guaranteed = false, fixed = rub(1_500_000), payDate = Date(2027, 4, 1)))
        val e = engine(j)
        assertEquals(0L, e.slip(j, ym(3)).bonus)
        assertEquals(rub(600_000), e.slip(j, ym(3)).gross)
        val apr = e.jobPayments(j, ym(4))
        assertTrue(apr.none { it.title.startsWith("Премия") })
        assertEquals(rub(150_000), apr.single { it.ref.startsWith("salary:") }.gross)
        assertTrue(e.incomes(ym(4)).none { it.title.startsWith("Премия") })
        assertEquals(engine(job()).incomes(ym(4)).map { it.amount }, e.incomes(ym(4)).map { it.amount })
    }

    /** Разовая премия приходит один раз, даже если записана в нескольких записях условий; если в условиях на дату выплаты её нет, не приходит. */
    @Test fun onceBonusIsPaidOnceAndOnlyIfInTheTermsOnThatDate() {
        val t1 = terms.copy(bonuses = listOf(once))
        val t2 = t1.copy(from = Date(2026, 6, 1), salary = rub(600_000))
        val both = Job("j", "Работа", listOf(t1, t2))
        assertEquals(1, engine(both).jobPayments(both, ym(4)).count { it.title.startsWith("Премия") })
        val removed = Job("j", "Работа", listOf(t1, t2.copy(bonuses = emptyList())))
        assertEquals(0, engine(removed).jobPayments(removed, ym(4)).count { it.title.startsWith("Премия") })
        // Работа закончилась до даты выплаты: премия не приходит.
        val ended = job(once).copy(endedOn = Date(2027, 3, 31))
        assertEquals(0, engine(ended).jobPayments(ended, ym(4)).count { it.title.startsWith("Премия") })
    }

    /** Новые поля записываются и читаются; по умолчанию в файл не пишутся, старые файлы читаются как были. */
    @Test fun bonusFieldsRoundTrip() {
        val all = listOf(
            Bonus("Разовая", 0, fixed = rub(15_000), withCoefficients = false, payDate = Date(2027, 4, 1)),
            Bonus("Квартальная", 1250, guaranteed = false, months = listOf(2, 5, 8, 11), onWorked = false),
            Bonus("Сумма", 0, fixed = 1_234_567),
        )
        val p = Demo.profile.copy(demo = false, jobs = Demo.profile.jobs.map { j -> j.copy(terms = j.terms.map { it.copy(bonuses = all) }) })
        assertEquals(p, ProfileJson.read(ProfileJson.write(p)))
        val old = ProfileJson.write(Demo.profile)
        assertFalse(old.contains("payDate"))
        assertFalse(old.contains("\"fixed\""))
        assertEquals(Demo.profile, ProfileJson.read(old))
    }

    /** Подписи условий: процент и сумма. */
    @Test fun termsTextShowsAmountOrPercent() {
        val t = JobTerms(Date(2026, 3, 1), rub(50_000), listOf(Bonus("Сумма", 0, fixed = rub(15_000)), Bonus("Процент", 2000)))
        assertEquals("оклад 50 000 · премия 15 000 ₽ · премия 20%", termsSummary(t))
        assertEquals(listOf(TermChange("Премия «Сумма»", "15 000 ₽", "20 000 ₽")),
            termsDiff(t, t.copy(bonuses = listOf(Bonus("Сумма", 0, fixed = rub(20_000)), Bonus("Процент", 2000)))))
    }
}
