package com.wolfpaw.consigliere.core

import com.wolfpaw.consigliere.core.store.ProfileJson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Задача №5: изменение условий кредита с даты, плавающая ставка, рефинансирование. Все числа в копейках, посчитаны вручную.
 *
 * Кредит «Кредит»: 120 000 ₽ (12 000 000 коп.), 12% годовых, платёж 40 000 ₽ (4 000 000 коп.) 25-го числа, план с ноября 2026.
 * Проценты месяца (кроме первого платежа нового кредита не в день платежа и периода со сменой ставки, они по дням) — остаток на начало × ставка / 12, до копейки: при 12% это остаток / 100, при 6% остаток / 200, при 3% остаток × 300 / 120 000.
 *
 * Без изменений:
 *   ноябрь: проценты 120 000, 12 000 000 + 120 000 − 4 000 000 = 8 120 000
 *   декабрь: проценты 81 200, 8 201 200 − 4 000 000 = 4 201 200
 *   январь: проценты 42 012, 4 243 212 − 4 000 000 = 243 212
 *   февраль: проценты 2 432 (2 432,12), долг 245 644 гасится целиком, остаток 0. Всего процентов 245 644.
 */
class LoanTermsTest {
    private val nov = YearMonth(2026, 11)
    private val months = generateSequence(nov) { it.next() }.take(5).toList()   // ноябрь 2026 … март 2027
    private val loan = Loan("Кредит", rub(120_000), 1200, rub(40_000))
    private fun profile(vararg l: Loan) = Profile(false, nov, 0, loans = l.toList())
    private fun run(l: Loan) = payoff(listOf(l), 0, months)
    private fun List<LoanMonth>.bal() = map { it.balances[0] }
    private fun List<LoanMonth>.ints() = map { it.ints[0] }

    @Test fun withoutChangesNumbersStay() {
        val r = run(loan)
        assertEquals(listOf(8_120_000L, 4_201_200L, 243_212L, 0L, 0L), r.bal())
        assertEquals(listOf(120_000L, 81_200L, 42_012L, 2_432L, 0L), r.ints())
    }

    /**
     * Ставка 6% с 25 декабря 2026 (день платежа). Период декабрьского платежа начался 26 ноября, до смены: проценты 81 200.
     * Период январского начался 26 декабря: 6%, проценты 4 201 200 / 200 = 21 006, остаток 4 222 206 − 4 000 000 = 222 206.
     * Февраль: 222 206 / 200 = 1 111,03 → 1 111, остаток 223 317 гасится. Ноябрь и декабрь те же, что без смены.
     */
    @Test fun rateChangeMidTermKeepsPast() {
        val r = run(loan.changedFrom(Date(2026, 12, 25), rateBp = 600))
        assertEquals(listOf(8_120_000L, 4_201_200L, 222_206L, 0L, 0L), r.bal())
        assertEquals(listOf(120_000L, 81_200L, 21_006L, 1_111L, 0L), r.ints())
        assertEquals(run(loan).take(2), r.take(2))
        assertEquals(1200, loan.changedFrom(Date(2026, 12, 25), rateBp = 600).rateOn(Date(2026, 12, 24)))
        assertEquals(600, loan.changedFrom(Date(2026, 12, 25), rateBp = 600).rateOn(Date(2026, 12, 25)))
    }

    /**
     * Смена в середине периода, 10 января 2027: период платежа 25 января идёт с 25 декабря по 24 января, 31 день.
     * Ставка по дням: 25–31 декабря и 1–9 января, 16 дней по 12%; 10–24 января, 15 дней по 6%.
     * Сумма ставок 16 × 1200 + 15 × 600 = 28 200 (в сотых процента). Проценты: 4 201 200 × 28 200 / (120 000 × 31) = 31 847,8 → 31 848
     * (при месячном расчёте было бы 42 012 по старой ставке). Остаток 4 201 200 + 31 848 − 4 000 000 = 233 048.
     * Февраль: смена была до начала периода, ставка 6% на весь период: 233 048 / 200 = 1 165,24 → 1 165, остаток 234 213 гасится.
     * Смена в первый день периода или раньше действует на весь период (rateChangeMidTermKeepsPast, floatingRateList).
     */
    @Test fun rateChangeInsidePeriodSplitsByDays() {
        val r = run(loan.changedFrom(Date(2027, 1, 10), rateBp = 600))
        assertEquals(listOf(8_120_000L, 4_201_200L, 233_048L, 0L, 0L), r.bal())
        assertEquals(listOf(120_000L, 81_200L, 31_848L, 1_165L, 0L), r.ints())
    }

    /**
     * Платёж 50 000 ₽ (5 000 000 коп.) с 25 декабря: платёж в этот день уже новый. Ноябрь 8 120 000.
     * Декабрь: 8 201 200 − 5 000 000 = 3 201 200. Январь: проценты 32 012, 3 233 212 меньше платежа, гасится целиком.
     * Кредит закрывается в январе, а не в феврале; платёж в январе 3 233 212.
     */
    @Test fun paymentChangeClosesEarlier() {
        val r = run(loan.changedFrom(Date(2026, 12, 25), payment = rub(50_000)))
        assertEquals(listOf(8_120_000L, 3_201_200L, 0L), r.bal().take(3))
        assertEquals(3_233_212L, r[2].pays[0])
        assertEquals(YearMonth(2027, 1), loanEndMonth(listOf(loan), r, 0))
    }

    /**
     * Плавающая ставка: 6% с 25 декабря и 3% с 26 января. Январь: период с 26 декабря, 6%: проценты 21 006, остаток 222 206.
     * Февраль: период с 25 января (день платежа, 6%) по 24 февраля, 3% с 26 января: 222 206 × (600 + 30 × 300) / (120 000 × 31) = 573,43 → 573, остаток 222 779 гасится.
     */
    @Test fun floatingRateList() {
        val l = loan.changedFrom(Date(2026, 12, 25), rateBp = 600).changedFrom(Date(2027, 1, 26), rateBp = 300)
        val r = run(l)
        assertEquals(listOf(120_000L, 81_200L, 21_006L, 573L), r.ints().take(4))
        assertEquals(listOf(8_120_000L, 4_201_200L, 222_206L, 0L), r.bal().take(4))
        // Смена с той же даты заменяет запись, а не добавляет вторую; платёж берётся прежний.
        val again = l.changedFrom(Date(2027, 1, 26), rateBp = 400)
        assertEquals(2, again.terms.size)
        assertEquals(rub(40_000), again.paymentOn(Date(2027, 2, 1)))
        assertEquals(1, l.withoutChangeFrom(Date(2027, 1, 26)).terms.size)
    }

    /** Записи после даты не меняются: новая запись между ними оставляет и более позднюю как была. */
    @Test fun laterRecordsKeepTheirValues() {
        val l = loan.changedFrom(Date(2027, 2, 25), rateBp = 300, payment = rub(10_000)).changedFrom(Date(2026, 12, 25), rateBp = 600)
        assertEquals(LoanTerms(Date(2027, 2, 25), 300, rub(10_000)), l.terms.last())
        assertEquals(600, l.rateOn(Date(2027, 1, 31)))
        assertEquals(300, l.rateOn(Date(2027, 2, 25)))
    }

    /**
     * Долг на 10 декабря: после платежа 25 ноября остаток 8 120 000, с 25 ноября прошло 15 дней (25–30 ноября 6 дней, 1–9 декабря 9).
     * Без смены ставки: 8 120 000 × 1200 × 15 / 3 650 000 = 40 043,84 → 40 044.
     * Ставка 6% с 1 декабря, по дням: (6 × 1200 + 9 × 600) = 12 600; 8 120 000 × 12 600 / 3 650 000 = 28 030,68 → 28 031.
     */
    @Test fun debtAccruesByDays() {
        val d = Date(2026, 12, 10)
        val plain = Engine(profile(loan)).loanDebt(0, d)
        assertEquals(8_120_000L, plain.principal); assertEquals(15, plain.days); assertEquals(40_044L, plain.accrued)
        val changed = Engine(profile(loan.changedFrom(Date(2026, 12, 1), rateBp = 600))).loanDebt(0, d)
        assertEquals(28_031L, changed.accrued)
        assertEquals(8_120_000L + 28_031L, changed.total)
    }

    /**
     * Платёж по сроку. 100 000 ₽ под 12% на 3 платежа: 10 000 000 → 10 100 000 − p; наименьший p в копейках, при котором остаток 0.
     * p = 3 400 221: 6 699 779 → проценты 66 998 → 6 766 777 − p = 3 366 556 → проценты 33 666 → 3 400 222 > p, остаётся 1 коп. Не хватает.
     * p = 3 400 222: 6 699 778 → 66 998 → 6 766 776 − p = 3 366 554 → 33 666 → 3 400 220 ≤ p, закрыт. Значит 3 400 222.
     */
    @Test fun annuityByTerm() {
        assertEquals(3_400_222L, annuityPayment(10_000_000, 1200, 3))
        // Без процентов платёж просто делит долг: 10 000 000 / 4 = 2 500 000; 10 000 001 / 4 с округлением вверх.
        assertEquals(2_500_000L, annuityPayment(10_000_000, 0, 4))
        assertEquals(2_500_001L, annuityPayment(10_000_001, 0, 4))
    }

    /**
     * Смена ставки до 6% с 25 декабря с тем же сроком (кредит закрывается в феврале): платежей с декабря 3 (дек, янв, фев).
     * Долг на начало декабря 8 120 000, платёж 25 декабря по ставке периода с 26 ноября (12%): 8 201 200 − p.
     * Проверка самим расчётом: при найденном платеже кредит закрывается ровно в феврале, а на копейку меньше уже нет.
     */
    @Test fun keepTermPaymentClosesInSameMonth() {
        val p = profile(loan)
        val from = Date(2026, 12, 25)
        val left = p.paymentsLeftFrom(0, from)
        assertEquals(3, left)
        val pay = p.paymentForTermFrom(0, from, 600, 3)
        val ok = payoff(listOf(loan.changedFrom(from, 600, pay)), 0, months)
        assertEquals(YearMonth(2027, 2), loanEndMonth(listOf(loan), ok, 0))
        val less = payoff(listOf(loan.changedFrom(from, 600, pay - 1)), 0, months)
        assertTrue(less[3].balances[0] > 0)
        assertTrue(pay < rub(40_000))
    }

    // ---------- Рефинансирование ----------

    /**
     * 25 ноября 2026 (день платежа; платёж этого дня уже внесён): старый долг 8 120 000, проценты за дни 0.
     * Как есть: декабрь 81 200 → 4 201 200; январь 42 012 → 243 212; февраль 2 432 → закрыт. Проценты 125 644, платёж 4 000 000, закрыт в феврале.
     * Предложение: 6%, 2 платежа, комиссия 200 ₽ (20 000). Новый долг 8 140 000.
     * Платёж: наименьший p, при котором за декабрь и январь остаток 0. Декабрь: проценты 40 700, 8 180 700 − p.
     *   p = 4 100 550: 4 080 150 → 20 400,75 → 20 401 → 4 100 551 > p. Не хватает.
     *   p = 4 100 551: 4 080 149 → 20 400,745 → 20 401 → 4 100 550 ≤ p. Хватает. Платёж 4 100 551.
     * Проценты нового 40 700 + 20 401 = 61 101, закрыт в январе. Проценты меньше на 125 644 − 61 101 = 64 543.
     * Выгода = 64 543 − 20 000 = 44 543.
     */
    @Test fun refinanceCompare() {
        val c = compareRefinance(profile(loan), 0, RefiOffer(Date(2026, 11, 25), 600, 2, fee = rub(200)))
        assertEquals(8_120_000L, c.debt.principal); assertEquals(0L, c.debt.accrued)
        assertEquals(8_140_000L, c.newDebt)
        assertEquals(4_000_000L, c.old.payment); assertEquals(125_644L, c.old.interest); assertEquals(YearMonth(2027, 2), c.old.end)
        assertEquals(4_100_551L, c.new.payment); assertEquals(61_101L, c.new.interest); assertEquals(YearMonth(2027, 1), c.new.end)
        assertEquals(64_543L, c.interestSaved)
        assertEquals(20_000L, c.cost)
        assertEquals(44_543L, c.benefit)
    }

    /** Страховка каждый месяц: в долг не входит. 50 ₽ × 2 месяца = 10 000. Долг и проценты те же, выгода 64 543 − 20 000 − 10 000 = 34 543. */
    @Test fun refinanceMonthlyInsurance() {
        val c = compareRefinance(profile(loan), 0, RefiOffer(Date(2026, 11, 25), 600, 2, fee = rub(200), insurance = rub(50), insuranceMonthly = true))
        assertEquals(8_140_000L, c.newDebt)
        assertEquals(61_101L, c.new.interest)
        assertEquals(10_000L, c.insuranceMonthlyTotal)
        assertEquals(34_543L, c.benefit)
    }

    /**
     * Разовая страховка 100 ₽ входит в долг вместе с комиссией: 8 120 000 + 20 000 + 10 000 = 8 150 000.
     * Декабрь: проценты 40 750, 8 190 750 − p. p = 4 105 587: 4 085 163 → 20 425,815 → 20 426 → 4 105 589 > p. p = 4 105 588: 4 085 162 → 20 425,81 → 20 426 → 4 105 588 ≤ p.
     * Проценты нового 40 750 + 20 426 = 61 176; меньше на 125 644 − 61 176 = 64 468; выгода 64 468 − 30 000 = 34 468.
     */
    @Test fun refinanceOneOffInsurance() {
        val c = compareRefinance(profile(loan), 0, RefiOffer(Date(2026, 11, 25), 600, 2, fee = rub(200), insurance = rub(100)))
        assertEquals(8_150_000L, c.newDebt)
        assertEquals(4_105_588L, c.new.payment); assertEquals(61_176L, c.new.interest)
        assertEquals(30_000L, c.cost)
        assertEquals(34_468L, c.benefit)
    }

    /** Невыгодное рефинансирование: комиссия 1 000 ₽ (100 000) больше экономии процентов, выгода отрицательная. */
    @Test fun refinanceCanBeLoss() {
        val c = compareRefinance(profile(loan), 0, RefiOffer(Date(2026, 11, 25), 600, 2, fee = rub(1_000)))
        assertTrue(c.benefit!! < 0)
    }

    /**
     * «Принять»: старый кредит закрыт 25 ноября, новый открыт этой датой с долгом 8 140 000 и платежом 4 100 551.
     * Ноябрь: платёж старого 4 000 000 внесён, остаток закрыт, у нового долг есть, платежа нет. Декабрь: платёж нового 4 100 551, остаток 4 080 149.
     * Январь: проценты 20 401, остаток закрыт. Платёж старого после 25 ноября не идёт и в досрочку не освобождается.
     * Досрочка ноября в новый кредит не идёт (он ещё без первого платежа), с декабря идёт; досрочка до даты гасит старый кредит (ниже).
     */
    @Test fun acceptClosesOldOpensNew() {
        val p = profile(loan)
        val q = acceptRefinance(p, 0, RefiOffer(Date(2026, 11, 25), 600, 2, fee = rub(200)), "ins")
        assertEquals(2, q.loans.size)
        assertEquals(Date(2026, 11, 25), q.loans[0].closedOn)
        assertEquals("Кредит · новый", q.loans[1].name)
        assertEquals(8_140_000L, q.loans[1].balance); assertEquals(4_100_551L, q.loans[1].payment); assertEquals(Date(2026, 11, 25), q.loans[1].startsOn)
        val e = Engine(q)
        val lm = e.loanMonths
        assertEquals(listOf(0L, 8_140_000L), lm[0].balances)
        assertEquals(4_000_000L, lm[0].pays[0]); assertEquals(0L, lm[0].pays[1])
        assertEquals(listOf(0L, 4_100_551L), lm[1].pays)
        // Ежемесячная досрочка 5 000 ₽ датирована 20-м числом и была до рефинансирования 25 ноября: она гасит старый кредит,
        // новый долг считается после неё: 8 120 000 − 500 000 + 20 000 (комиссия) = 7 640 000.
        val pre = p.copy(prepay = rub(5_000))
        val qP = acceptRefinance(pre, 0, RefiOffer(Date(2026, 11, 25), 600, 2, fee = rub(200)), "ins")
        assertEquals(7_640_000L, qP.loans[1].balance)
        val eP = Engine(qP)
        val lmP = eP.loanMonths
        assertEquals(500_000L, lmP[0].prepays[0])
        assertEquals(listOf(0L, 7_640_000L), lmP[0].balances)
        // Деньги до даты не меняются: те же платежи и досрочка 20 ноября, что и до рефинансирования.
        assertEquals(Engine(pre).fixed(YearMonth(2026, 11)), eP.fixed(YearMonth(2026, 11)))
        // Декабрь: досрочка 5 000 ₽ идёт в новый кредит; платёж старого не освобождается (иначе было бы 45 000 ₽).
        // Платёж нового 3 848 674, проценты 38 200.
        assertEquals(500_000L, lmP[1].prepays[1])
        assertEquals(7_640_000L + 38_200L - 3_848_674L - 500_000L, lmP[1].balances[1])
        assertEquals(YearMonth(2026, 11), e.loanEnd(0))
        assertEquals(YearMonth(2027, 1), e.allLoansClosed)
        assertEquals(YearMonth(2027, 1), eP.allLoansClosed)
        val dec = e.fixed(YearMonth(2026, 12)).filter { it.kind == Flow.Kind.LOAN }
        assertEquals(listOf("Платёж: Кредит · новый"), dec.map { it.title })
        assertEquals(Date(2026, 12, 25), dec.single().date)
        // Прошлое (ноябрь) у старого кредита как было.
        assertEquals(Engine(p).fixed(YearMonth(2026, 11)).filter { it.kind == Flow.Kind.LOAN }, e.fixed(YearMonth(2026, 11)).filter { it.kind == Flow.Kind.LOAN })
    }

    /**
     * Разовая досрочка 1 000 ₽ 20 ноября, рефинансирование 25 ноября (в день платежа). Старый кредит: платёж 4 000 000 → 8 120 000,
     * досрочка 100 000 → 8 020 000. Это старый долг на дату (проценты за дни 0); новый долг 8 020 000 + 20 000 = 8 040 000.
     * Платёж нового: декабрь проценты 40 200, x = 8 080 200 − p. p = 4 050 175: x = 4 030 025, проценты 20 150,13 → 20 150, 4 050 175 ≤ p, хватает;
     * p = 4 050 174: x = 4 030 026 → 20 150, 4 050 176 > p. Платёж 4 050 175. Проценты нового 40 200 + 20 150 = 60 350.
     * Старый без рефинансирования с долга 8 020 000: декабрь 80 200, январь 41 002, февраль 1 412 — 122 614. Выгода 122 614 − 60 350 − 20 000 = 42 264.
     * После «Принять» досрочка остаётся в ноябре у старого кредита (раньше обнулялся до неё и досрочка терялась), деньги ноября не меняются.
     */
    @Test fun acceptKeepsOncePrepayBeforeDate() {
        val p = profile(loan).copy(prepayOnce = listOf(OncePrepay("a", Date(2026, 11, 20), 0, rub(1_000))))
        val o = RefiOffer(Date(2026, 11, 25), 600, 2, fee = rub(200))
        val c = compareRefinance(p, 0, o)
        assertEquals(8_020_000L, c.debt.principal); assertEquals(0L, c.debt.accrued)
        assertEquals(8_040_000L, c.newDebt)
        assertEquals(122_614L, c.old.interest); assertEquals(4_050_175L, c.new.payment); assertEquals(60_350L, c.new.interest)
        assertEquals(42_264L, c.benefit)
        val q = acceptRefinance(p, 0, o, "x")
        assertEquals(8_040_000L, q.loans[1].balance)
        val e = Engine(q)
        assertEquals(100_000L, e.loanMonths[0].prepays[0])
        assertEquals(listOf(0L, 8_040_000L), e.loanMonths[0].balances)
        assertEquals(Engine(p).fixed(YearMonth(2026, 11)), e.fixed(YearMonth(2026, 11)))
    }

    /**
     * Рефинансирование 22 ноября, платёж старого 25-го ещё впереди; разовая досрочка 1 000 ₽ 20 ноября. Долг на 22 ноября: после платежа 25 октября
     * 12 000 000 (начало плана), 28 дней (25 октября, 21 ноября). Досрочка 100 000 уменьшает остаток с 20 ноября: 11 900 000.
     * Проценты: (26 × 12 000 000 + 2 × 11 900 000) × 1200 / 3 650 000 = 110 400. Новый долг 11 900 000 + 110 400 + 20 000 = 12 030 400.
     * Старый платежа в ноябре не делает, остаток после досрочки уходит в новый. Первый платёж нового 25 ноября: проценты за 22, 23, 24 ноября:
     * 12 030 400 × 3 × 600 / 3 650 000 = 5 932,9 → 5 933. Платёж 6 033 175 (x = 12 036 333 − p; p = 6 033 175: x = 6 003 158, проценты 30 015,79 → 30 016,
     * 6 033 174 ≤ p; p = 6 033 174: 6 003 159 → 30 016, 6 033 175 > p). Остаток после ноября 6 003 158.
     * Проценты старого после даты 241 584 (с 11 900 000: 119 000 + 80 190 + 40 992 + 1 402) − 110 400, нового 5 933 + 30 016 = 35 949; выгода 131 184 − 35 949 − 20 000 = 75 235.
     */
    @Test fun acceptBeforePayDayKeepsOncePrepay() {
        val p = profile(loan).copy(prepayOnce = listOf(OncePrepay("a", Date(2026, 11, 20), 0, rub(1_000))))
        val o = RefiOffer(Date(2026, 11, 22), 600, 2, fee = rub(200))
        val c = compareRefinance(p, 0, o)
        assertEquals(11_900_000L, c.debt.principal); assertEquals(110_400L, c.debt.accrued); assertEquals(28, c.debt.days)
        assertEquals(12_030_400L, c.newDebt)
        assertEquals(241_584L, c.old.interest); assertEquals(35_949L, c.new.interest); assertEquals(6_033_175L, c.new.payment)
        assertEquals(75_235L, c.benefit)
        val lm = Engine(acceptRefinance(p, 0, o, "x")).loanMonths
        assertEquals(100_000L, lm[0].prepays[0]); assertEquals(0L, lm[0].pays[0])
        assertEquals(listOf(0L, 6_003_158L), lm[0].balances)
        assertEquals(5_933L, lm[0].ints[1]); assertEquals(6_033_175L, lm[0].pays[1])
    }

    /**
     * То же с ежемесячной досрочкой 5 000 ₽ (датирована 20-м числом): рефинансирование 22 ноября после неё, 25-го платёж ещё впереди.
     * Доля досрочки старого кредита 500 000 уменьшает остаток с 20 ноября: 11 500 000. Проценты (26 × 12 000 000 + 2 × 11 500 000) × 1200 / 3 650 000 = 110 136,99 → 110 137.
     * Новый долг 11 500 000 + 110 137 + 20 000 = 11 630 137; досрочка в плане у старого кредита сохраняется. Рефинансирование 10 ноября, до 20-го: досрочка идёт уже в новый кредит.
     */
    @Test fun acceptBeforePayDayKeepsMonthlyPrepay() {
        val p = profile(loan).copy(prepay = rub(5_000))
        val o = RefiOffer(Date(2026, 11, 22), 600, 2, fee = rub(200))
        val c = compareRefinance(p, 0, o)
        assertEquals(11_500_000L, c.debt.principal); assertEquals(110_137L, c.debt.accrued)
        assertEquals(11_630_137L, c.newDebt)
        val e = Engine(acceptRefinance(p, 0, o, "x"))
        assertEquals(500_000L, e.loanMonths[0].prepays[0])
        assertEquals(Engine(p).fixed(YearMonth(2026, 11)).filter { it.kind == Flow.Kind.PREPAY }, e.fixed(YearMonth(2026, 11)).filter { it.kind == Flow.Kind.PREPAY })
        val early = RefiOffer(Date(2026, 11, 10), 600, 2, fee = rub(200))
        val lm = Engine(acceptRefinance(p, 0, early, "x")).loanMonths
        assertEquals(0L, lm[0].prepays[0]); assertEquals(500_000L, lm[0].prepays[1])
    }

    /**
     * Рефинансирование 10 декабря, 6%, 2 платежа, комиссия 200 ₽. Старый долг: остаток 8 120 000 после платежа 25 ноября и 15 дней
     * (25 ноября, 9 декабря) по 12%: 8 120 000 × 1200 × 15 / 3 650 000 = 40 043,84 → 40 044. Новый долг 8 120 000 + 40 044 + 20 000 = 8 180 044.
     * Первый платёж 25 декабря: проценты по дням от открытия, 15 дней (10–24 декабря): 8 180 044 × 15 × 600 / 3 650 000 = 20 170,3 → 20 170
     * (месячный расчёт дал бы 8 180 044 / 200 = 40 900,2 → 40 900). Платёж: x = 8 200 214 − p; p = 4 110 332: x = 4 089 882, проценты 20 449,41 → 20 449,
     * 4 110 331 ≤ p, хватает; p = 4 110 331: x = 4 089 883 → 20 449, 4 110 332 > p. Платёж 4 110 332, проценты нового 20 170 + 20 449 = 40 619.
     * Проценты старого 125 644 (декабрь 81 200, январь 42 012, февраль 2 432), из них до даты 40 044 уходят в тело нового: после даты 85 600.
     * Выгода = 125 644 − 40 044 − 40 619 − 20 000 = 24 981 (без вычета процентов до даты было бы 65 025, на 400,44 ₽ больше).
     */
    @Test fun refinanceMidPeriodCountsInterestByDaysOnce() {
        val o = RefiOffer(Date(2026, 12, 10), 600, 2, fee = rub(200))
        val c = compareRefinance(profile(loan), 0, o)
        assertEquals(8_120_000L, c.debt.principal); assertEquals(40_044L, c.debt.accrued); assertEquals(15, c.debt.days)
        assertEquals(8_180_044L, c.newDebt)
        assertEquals(4_110_332L, c.new.payment); assertEquals(40_619L, c.new.interest)
        assertEquals(125_644L, c.old.interest); assertEquals(85_600L, c.oldInterest)
        assertEquals(44_981L, c.interestSaved)
        assertEquals(24_981L, c.benefit)
        assertEquals(c.old.interest - c.new.interest - c.cost - 40_044L, c.benefit)
        val lm = Engine(acceptRefinance(profile(loan), 0, o, "x")).loanMonths
        assertEquals(20_170L, lm[1].ints[1]); assertEquals(4_110_332L, lm[1].pays[1])
        assertEquals(8_180_044L + 20_170L - 4_110_332L, lm[1].balances[1])
        assertEquals(0L, lm[1].pays[0])
    }

    /**
     * Долг нового кредита (открыт 10 декабря с долгом 8 180 044) на 12 декабря: проценты со дня открытия, 2 дня (10 и 11 декабря) по 6%:
     * 8 180 044 × 1200 / 3 650 000 = 2 689,3 → 2 689. В день открытия проценты 0.
     */
    @Test fun newLoanDebtAccruesFromOpening() {
        val e = Engine(acceptRefinance(profile(loan), 0, RefiOffer(Date(2026, 12, 10), 600, 2, fee = rub(200)), "x"))
        val d = e.loanDebt(1, Date(2026, 12, 12))
        assertEquals(8_180_044L, d.principal); assertEquals(2, d.days); assertEquals(2_689L, d.accrued)
        assertEquals(0L, e.loanDebt(1, Date(2026, 12, 10)).accrued)
    }

    /** Исправление данных: без истории условий ставка и платёж меняются; с историей остаются, меняются только остаток и число. */
    @Test fun correctionOnlyWithoutHistory() {
        assertEquals(Loan("Кредит", rub(100_000), 1100, rub(30_000), 10), loan.corrected(rub(100_000), 1100, rub(30_000), 10))
        val withHistory = loan.changedFrom(Date(2026, 12, 25), rateBp = 600)
        val c = withHistory.corrected(rub(100_000), 1100, rub(30_000), 10)
        assertEquals(withHistory.copy(balance = rub(100_000), day = 10), c)
        assertEquals(1200, c.rateBp); assertEquals(rub(40_000), c.payment); assertEquals(withHistory.terms, c.terms)
    }

    /** Страховка каждый месяц становится обязательным платежом на срок нового кредита: декабрь и январь, 25-го, 5 000. */
    @Test fun acceptMonthlyInsuranceBecomesBill() {
        val q = acceptRefinance(profile(loan), 0, RefiOffer(Date(2026, 11, 25), 600, 2, fee = rub(200), insurance = rub(50), insuranceMonthly = true), "ins")
        val b = q.bills.single()
        assertEquals("Страховка: Кредит · новый", b.name); assertEquals(5_000L, b.amount); assertEquals(25, b.day)
        assertEquals(YearMonth(2026, 12), b.from); assertEquals(YearMonth(2027, 1), b.until)
        val e = Engine(q)
        fun ins(ym: YearMonth) = e.fixed(ym).filter { it.kind == Flow.Kind.PAYMENT }.sumOf { it.amount }
        assertEquals(listOf(0L, 5_000L, 5_000L, 0L), listOf(ins(YearMonth(2026, 11)), ins(YearMonth(2026, 12)), ins(YearMonth(2027, 1)), ins(YearMonth(2027, 2))))
    }

    /** Разовая досрочка старого кредита после даты рефинансирования отменяется, до даты остаётся. */
    @Test fun acceptDropsLaterPrepayOfOld() {
        val p = profile(loan).copy(prepayOnce = listOf(OncePrepay("a", Date(2026, 11, 10), 0, rub(1_000)), OncePrepay("b", Date(2026, 12, 10), 0, rub(1_000))))
        val q = acceptRefinance(p, 0, RefiOffer(Date(2026, 11, 25), 600, 2), "x")
        assertEquals(listOf("a"), q.prepayOnce.map { it.id })
    }

    /** Кредитка в списке кредитов не рефинансируется; обычный кредит можно, закрытый уже нельзя. Имена счетов на кредит не влияют. */
    @Test fun refinanceRules() {
        assertFalse(canRefinance(Demo.profile, 0))
        assertTrue(canRefinance(Demo.profile, 1))
        val q = acceptRefinance(profile(loan), 0, RefiOffer(Date(2026, 11, 25), 600, 2), "x")
        assertFalse(canRefinance(q, 0)); assertTrue(canRefinance(q, 1))
        assertEquals("Кредит · новый 2", refinancedName(q, "Кредит"))
        val renamed = AccountEdits.rename(Demo.profile.copy(loans = Demo.profile.loans + Loan("Потребкредит · новый", rub(1), 0, 0, startsOn = Date(2026, 11, 25))), "Вклад", "Вклад 14%")
        assertEquals(Demo.profile.loans.map { it.name } + "Потребкредит · новый", renamed.loans.map { it.name })
    }

    // ---------- Файл данных ----------

    /** Запись → чтение: история условий, дата открытия и закрытия. Кредит без новых полей пишется как раньше и читается так же. */
    @Test fun loanTermsRoundTrip() {
        val l = loan.changedFrom(Date(2026, 12, 25), rateBp = 600).changedFrom(Date(2027, 1, 26), rateBp = 300, payment = rub(10_000))
        val fresh = Loan("Новый", 8_140_000, 600, 4_100_551, 25, startsOn = Date(2026, 11, 25))
        val p = Demo.profile.copy(demo = false, loans = listOf(l.copy(closedOn = Date(2027, 2, 1)), fresh, Loan("Простой", rub(5_000), 1000, rub(500), 7)))
        assertEquals(p, ProfileJson.read(ProfileJson.write(p)))
        val plain = ProfileJson.write(Demo.profile.copy(demo = false))
        assertFalse(plain.contains("startsOn") || plain.contains("closedOn"))
        assertEquals(Demo.profile.copy(demo = false), ProfileJson.read(plain))
        // Старый файл: у кредита только прежние поля.
        val old = """{"v":1,"startMonth":"2026-11","loans":[{"name":"К","balance":100,"rateBp":1200,"payment":50}]}"""
        assertEquals(Loan("К", 100, 1200, 50), ProfileJson.read(old).loans.single())
        assertNull(ProfileJson.read(old).loans.single().startsOn)
    }
}
