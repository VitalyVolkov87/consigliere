package com.wolfpaw.consigliere.core

import com.wolfpaw.consigliere.core.store.ProfileJson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Кредитка с льготным периодом (задача №1). Все числа посчитаны вручную, расчёт в комментариях.
 * Ставка 27,9% = 2790 bp, проценты = остаток × дни × 0,279 / 365 (в 2028 году — / 366), копейки округляются один раз на год.
 * Дата остатков в учебном примере — 18 ноября 2026, это и есть «сегодня» тестов.
 */
class CreditCardTest {
    private val name = "Кредитка"

    private fun terms(mode: GraceMode = GraceMode.MONTHS, grace: Int = 4, statementDay: Int = 5, minPctBp: Int = 0, minFixed: Kop = 0,
                      lines: List<BankLine> = emptyList()) =
        CardTerms("c1", mode, grace, statementDay, 2790, minPctBp, minFixed, 25, if (lines.isEmpty()) null else Demo.today, lines)

    /** Учебный пример: у кредитки [t] долг [debt], прежний кредит с этим именем убран, к записям добавлены [ops]. */
    private fun card(t: CardTerms, debt: Kop = 0, ops: List<Op> = emptyList(), over: Map<String, Kop> = emptyMap()): Profile {
        val base = Demo.profile.copy(demo = false)
        val p = base.copy(accounts = base.accounts.map { if (it.kind == Account.Kind.CARD) it.copy(balance = -debt) else it })
        val q = AccountEdits.setCardTerms(p, name, t)
        return q.copy(ops = q.ops + ops, overrides = over)
    }

    private fun buy(id: String, d: Date, rub: Long) = Op(id, d, -rub(rub), name, "Продукты", "Покупка")
    private fun repay(id: String, d: Date, rub: Long) = Op(id, d, rub(rub), name, "Перевод", "Погашение")
    private fun run(p: Profile) = Engine(p).cards.getValue(name)
    private fun g(deadline: Date?, rub: Long, lost: Boolean = false, planned: Boolean = false, interest: Kop = 0) =
        CardGroup(deadline, rub(rub), interest, lost, planned)

    // ---------- Три режима льготы ----------

    /**
     * По месяцам, 4 месяца: покупка 5 и 20 ноября — месяцы ноябрь, декабрь, январь, февраль → до 28 февраля 2027.
     * Покупка 3 декабря: декабрь, январь, февраль, март → до 31 марта.
     */
    @Test fun modeCalendarMonths() {
        val t = terms(GraceMode.MONTHS, 4)
        assertEquals(Date(2027, 2, 28), t.deadline(Date(2026, 11, 5)))
        assertEquals(Date(2027, 2, 28), t.deadline(Date(2026, 11, 20)))
        assertEquals(Date(2027, 3, 31), t.deadline(Date(2026, 12, 3)))
    }

    /**
     * От выписки, выписка 25-го, 55 дней. Покупка 10 ноября → выписка 25 ноября; 25 ноября + 5 = 30 ноября,
     * + 31 = 31 декабря (36), + 19 = 19 января (55) → 19 января 2027.
     * Покупка 25 ноября (в день выписки) идёт в эту же выписку → тот же срок 19 января.
     * Покупка 26 ноября → выписка 25 декабря; 25 декабря + 6 = 31 декабря, + 31 = 31 января (37),
     * + 18 = 18 февраля (55) → 18 февраля.
     */
    @Test fun modeFromStatement() {
        val t = terms(GraceMode.STATEMENT, 55, statementDay = 25)
        assertEquals(Date(2027, 1, 19), t.deadline(Date(2026, 11, 10)))
        assertEquals(Date(2027, 1, 19), t.deadline(Date(2026, 11, 25)))
        assertEquals(Date(2027, 2, 18), t.deadline(Date(2026, 11, 26)))
    }

    /** От покупки, 50 дней: 10 ноября + 20 = 30 ноября, + 30 = 30 декабря. Без льготы (0) срока нет. */
    @Test fun modeFromPurchase() {
        assertEquals(Date(2026, 12, 30), terms(GraceMode.PURCHASE, 50).deadline(Date(2026, 11, 10)))
        assertNull(terms(GraceMode.PURCHASE, 0).deadline(Date(2026, 11, 10)))
    }

    @Test fun templatesOnlyFillFields() {
        val t = CardTemplates.apply(terms(GraceMode.PURCHASE, 10, statementDay = 7), CardTemplates.all.first { it.name.startsWith("Сбер") })
        assertEquals(GraceMode.MONTHS, t.mode)
        assertEquals(4, t.grace)
        assertEquals(7, t.statementDay)
        assertEquals(2790, t.rateBp)
    }

    // ---------- Группы, погашение в срок ----------

    /**
     * Покупки 20 ноября (5 000) и 25 ноября (7 000) — одна группа до 28 февраля: 12 000.
     * Покупка 3 декабря (3 000) — группа до 31 марта. Минимального платежа нет (0%), процентов нет.
     * Планового погашения покупок жизни в плане нет, но деньги уходят в свои даты: 12 000 28 февраля, 3 000 31 марта.
     */
    @Test fun purchasesInDifferentDaysMakeGroups() {
        val p = card(terms(), ops = listOf(buy("a", Date(2026, 11, 20), 5_000), buy("b", Date(2026, 11, 25), 7_000), buy("c", Date(2026, 12, 3), 3_000)))
        val r = run(p)
        assertEquals(listOf(g(Date(2027, 2, 28), 12_000), g(Date(2027, 3, 31), 3_000)), r.at(Date(2026, 12, 3)).groups)
        assertEquals(listOf(Date(2027, 2, 28) to rub(12_000), Date(2027, 3, 31) to rub(3_000)), r.flows.map { it.date to it.amount })
        assertTrue(r.flows.all { it.ref.startsWith("cardcash:") })
        assertEquals(0L, r.states.last().accrued)
        assertTrue(r.at(Date(2026, 12, 3)).graceActive)
    }

    /** Погашение 12 000 переводом 10 января, до срока: группа февраля закрыта, процентов 0, на 28 февраля строки в плане нет. */
    @Test fun repaymentInTimeNoInterest() {
        val p = card(terms(), ops = listOf(buy("a", Date(2026, 11, 20), 5_000), buy("b", Date(2026, 11, 25), 7_000), buy("c", Date(2026, 12, 3), 3_000),
            repay("r", Date(2027, 1, 10), 12_000)))
        val r = run(p)
        assertEquals(listOf(g(Date(2027, 3, 31), 3_000)), r.at(Date(2027, 1, 10)).groups)
        assertEquals(listOf(Date(2027, 3, 31) to rub(3_000)), r.flows.map { it.date to it.amount })
        assertEquals(0L, r.states.last().accrued)
    }

    // ---------- Проценты ----------

    /**
     * Покупка 10 000 на 20 ноября 2026, срок 28 февраля 2027. Строку на 28 февраля исправили: «не внесено» (0).
     * Группа теряет льготу, проценты за каждый день с покупки на остаток в конце дня:
     * 20 ноября–9 марта = 11 + 31 + 31 + 28 + 9 = 110 дней (день погашения 10 марта не входит), остаток 10 000.
     * 2026 год: 42 дня (20 ноября–31 декабря) → 10 000 × 0,279 × 42 / 365 = 321,04.
     * 2027 год: 68 дней → 10 000 × 0,279 × 68 / 365 = 519,78. Итого 840,82 (10 000 × 0,279 × 110 / 365 = 840,82).
     * 10 марта вносят 10 000. Порядок по 353-ФЗ: сначала проценты 840,82 (84 082 коп.), потом основной долг:
     * 10 000 − 840,82 = 9 159,18, остаётся основной долг 840,82 (84 082 коп.) — на него за 10 марта ещё 840,82 × 0,279 / 365 = 0,64
     * (в копейках за 2027 год: (68 × 1 000 000 + 84 082) × 2790 / 3 650 000 = 52 042, было 51 978 → +64 коп.). Долг 840,82 + 0,64.
     */
    @Test fun repaymentAfterDeadlineChargesInterestByDays() {
        val key = "cardpay:c1:2027-02-28@2027-02"
        val p = card(terms(), ops = listOf(buy("a", Date(2026, 11, 20), 10_000), repay("r", Date(2027, 3, 10), 10_000)), over = mapOf(key to 0L))
        val r = run(p)
        assertEquals(0L, r.at(Date(2027, 2, 27)).interest)
        // На 28 февраля: 11 + 31 + 31 + 28 = 101 день, 42 в 2026 и 59 в 2027: 321,04 + 10 000 × 0,279 × 59 / 365 = 450,99 → 772,03.
        assertEquals(listOf(g(Date(2027, 2, 28), 10_000, lost = true, interest = 77_203)), r.at(Date(2027, 2, 28)).groups)
        assertFalse(r.at(Date(2027, 2, 28)).graceActive)
        assertEquals(84_082L, r.at(Date(2027, 3, 10)).principal)
        assertEquals(64L, r.at(Date(2027, 3, 10)).interest)
        // Начислено всего: 32 104 (2026) + 52 042 (2027) = 84 146 за 10 марта, дальше растёт на остаток 840,82.
        assertEquals(84_146L, r.at(Date(2027, 3, 10)).accrued)
    }

    /**
     * Частично: 10 000 от 20 ноября, 10 января погашено 4 000, остаток 6 000 к 28 февраля не внесён (0) → льгота потеряна.
     * 10 000 стояли с 20 ноября по 9 января: 11 + 31 + 9 = 51 день (42 в 2026, 9 в 2027); 6 000 — с 10 января по 28 февраля: 22 + 28 = 50 дней.
     * 2026: 10 000 × 0,279 × 42 / 365 = 321,04. 2027: 10 000 × 0,279 × 9 / 365 = 68,79 и 6 000 × 0,279 × 50 / 365 = 229,32 → 298,11.
     * На 28 февраля 619,15. Каждый следующий день 6 000 × 0,279 / 365 = 4,59. До потери льготы процентов нет, платёж 10 января идёт в основной долг.
     */
    @Test fun partialRepaymentThenLate() {
        val key = "cardpay:c1:2027-02-28@2027-02"
        val p = card(terms(), ops = listOf(buy("a", Date(2026, 11, 20), 10_000), repay("r", Date(2027, 1, 10), 4_000)), over = mapOf(key to 0L))
        val r = run(p)
        assertEquals(rub(6_000), r.at(Date(2027, 2, 28)).principal)
        assertEquals(61_915L, r.at(Date(2027, 2, 28)).interest)
        assertEquals(61_915L + 459L, r.at(Date(2027, 3, 1)).interest)
        assertTrue(r.at(Date(2027, 3, 1)).groups.single().lost)
    }

    /**
     * Без льготы (0 месяцев): проценты со дня покупки. 5 000 — покупка 1 декабря, дни 1–5 → 5 000 × 0,279 × 5 / 365 = 19,11.
     * 6 декабря вносят 5 019,11: сначала проценты 19,11, потом основной долг 5 000 → долг 0.
     */
    @Test fun noGraceAndRepaymentDayNotCounted() {
        val p = card(terms(grace = 0), ops = listOf(buy("a", Date(2026, 12, 1), 5_000), Op("r", Date(2026, 12, 6), 501_911, name, "Перевод", "Погашение")))
        val r = run(p)
        assertEquals(rub(5_000), r.at(Date(2026, 12, 1)).principal)
        assertEquals(0L, r.at(Date(2026, 12, 6)).debt)
        // 500 000 коп × 5 дней × 2790 / 365 / 10 000 = 1 910,96 коп.; день погашения не считается и дальше не растёт.
        assertEquals(1_911L, r.at(Date(2026, 12, 6)).accrued)
        assertEquals(1_911L, r.at(Date(2026, 12, 20)).accrued)
    }

    /** В 2028 году 366 дней: покупка 10 000 без льготы 10 января, на конец 19 января 10 дней → 10 000 × 0,279 × 10 / 366 = 76,23. */
    @Test fun leapYearDivisor() {
        val p = card(terms(grace = 0), ops = listOf(buy("a", Date(2028, 1, 10), 10_000)))
        assertEquals(7_623L, run(p).at(Date(2028, 1, 19)).interest)
    }

    // ---------- Минимальный платёж ----------

    /**
     * Выписка 5 декабря: долг 10 000, минимум 5% = 500, не меньше 300 → 500; вносится до 25 декабря.
     * Долг целиком из записанной покупки: 25 декабря основной долг 9 500, льгота цела. Деньги уходят со своего счёта
     * (строка cardmincash), но в план не входят: покупка уже потратила жизнь.
     */
    @Test fun minimumPaidByPlan() {
        val p = card(terms(minPctBp = 500, minFixed = rub(300)), ops = listOf(buy("a", Date(2026, 11, 20), 10_000)))
        val e = Engine(p)
        val r = e.cards.getValue(name)
        assertEquals(CardMin(Date(2026, 12, 25), rub(500), rub(500), false), r.mins.first())
        assertEquals(rub(9_500), r.at(Date(2026, 12, 25)).principal)
        assertEquals(listOf(Date(2026, 12, 25) to rub(500)), r.flows.filter { it.ref.startsWith("cardmincash:") && it.date.ym == YearMonth(2026, 12) }.map { it.date to it.amount })
        assertTrue(r.flows.none { it.ref.startsWith("cardmin:") })
        assertTrue(r.at(Date(2026, 12, 25)).graceActive)
        // План жизни такой же, как без покупки: минимум по покупке жизнь второй раз не уменьшает.
        val base = Engine(card(terms(minPctBp = 500, minFixed = rub(300))))
        assertEquals(base.plan.map { it.life }, e.plan.map { it.life })
    }

    /**
     * Минимум делится на то, что в плане, и на то, что только деньги. Долг на 18 ноября 20 000 (старый, без льготы, проценты с 19 ноября)
     * и покупка 20 ноября 10 000 (до 28 февраля). Выписка 5 декабря: проценты старого долга за 19 ноября–5 декабря = 17 дней:
     * 2 000 000 коп × 17 × 2790 / 3 650 000 = 25 989 коп. Обязательный платёж: 5% от основного долга 3 000 000 = 150 000 (не меньше 300 ₽)
     * плюс проценты 25 989 = 175 989 коп. (1 759,89).
     * 25 декабря проценты за 36 дней (19 ноября–24 декабря): 2 000 000 × 36 × 2790 / 3 650 000 = 55 036 коп.
     * Платёж 175 989: сначала проценты 55 036 (в плане), потом основной долг по срокам: покупка со сроком раньше старого долга без срока,
     * 175 989 − 55 036 = 120 953 коп. — только деньги. Покупка после платежа: 1 000 000 − 120 953 = 879 047.
     */
    @Test fun minimumSplitsPlanAndCash() {
        val p = card(terms(minPctBp = 500, minFixed = rub(300)), debt = rub(20_000), ops = listOf(buy("a", Date(2026, 11, 20), 10_000)))
        val e = Engine(p)
        val r = e.cards.getValue(name)
        assertEquals(CardMin(Date(2026, 12, 25), 175_989L, 175_989L, false), r.mins.first())
        assertEquals(listOf(Date(2026, 12, 25) to 55_036L), e.fixed(YearMonth(2026, 12)).filter { it.ref.startsWith("cardmin:") }.map { it.date to it.amount })
        assertEquals(listOf(Date(2026, 12, 25) to 120_953L), e.cardCash(YearMonth(2026, 12)).map { it.date to it.amount })
        assertEquals(CardEvent("cardmin:c1:2026-12-25", Date(2026, 12, 25), 175_989L, true), r.events.first())
        assertEquals(879_047L, r.at(Date(2026, 12, 25)).groups.first { it.deadline == Date(2027, 2, 28) }.principal)
    }

    /** Платёж сначала гасит проценты, потом основной долг: 1 000 коп. процентов и 5 000 основного долга, платёж 3 000 → процентов 0, основного 3 000. */
    @Test fun repaymentPaysInterestFirst() {
        // Без льготы, покупка 10 000 на 1 декабря, 11 декабря (10 дней) проценты 10 000 × 0,279 × 10 / 365 = 76,44 (7 644 коп.).
        val p = card(terms(grace = 0), ops = listOf(buy("a", Date(2026, 12, 1), 10_000), repay("r", Date(2026, 12, 11), 3_000)))
        val s = run(p).at(Date(2026, 12, 11))
        // Остаток 10 000 − (3 000 − 76,44) = 7 076,44; за 11 декабря на него 707 644 × 2790 / 3 650 000 = 540,9 → 541 коп.
        assertEquals(541L, s.interest)
        assertEquals(rub(10_000) - (rub(3_000) - 7_644L), s.principal)
    }

    /** Минимум меньше фиксированной суммы: 5% от 2 000 = 100, фиксированный 300 → 300. */
    @Test fun minimumNotLessThanFixed() {
        val p = card(terms(minPctBp = 500, minFixed = rub(300)), ops = listOf(buy("a", Date(2026, 11, 20), 2_000)))
        assertEquals(rub(300), run(p).mins.first().required)
    }

    /**
     * Пропуск минимума: платёж 25 декабря не внесён (0). Льгота пропадает у всех открытых групп со дня покупки:
     * 20 ноября–25 декабря = 11 + 25 = 36 дней по 10 000 → 10 000 × 0,279 × 36 / 365 = 275,18.
     */
    @Test fun missedMinimumLosesGraceFromPurchaseDay() {
        val p = card(terms(minPctBp = 500, minFixed = rub(300)), ops = listOf(buy("a", Date(2026, 11, 20), 10_000)),
            over = mapOf("cardmin:c1:2026-12-25@2026-12" to 0L))
        val r = run(p)
        assertEquals(CardMin(Date(2026, 12, 25), rub(500), 0L, true), r.mins.first())
        assertEquals(rub(10_000), r.at(Date(2026, 12, 25)).principal)
        assertEquals(27_518L, r.at(Date(2026, 12, 25)).interest)
        assertTrue(r.at(Date(2026, 12, 24)).graceActive)
        assertFalse(r.at(Date(2026, 12, 25)).graceActive)
    }

    // ---------- Строки банка, план, остатки ----------

    private val oldDebt = rub(118_400)
    private val lines = listOf(BankLine(false, rub(18_400), Date(2026, 11, 25)))

    /**
     * Долг 118 400, строка банка «без процентов 18 400 до 25 ноября» на 18 ноября: группа 18 400 до 25 ноября,
     * остальные 100 000 — старый долг без льготы, проценты с 19 ноября.
     * 25 ноября в плане погашение 18 400 (входит в план). Старый долг 19–26 ноября = 8 дней:
     * 100 000 × 0,279 × 8 / 365 = 611,51; долг на 26 ноября 100 611,51.
     */
    @Test fun bankLinesBecomePlannedRepayment() {
        val p = card(terms(lines = lines), debt = oldDebt)
        val e = Engine(p)
        val r = e.cards.getValue(name)
        assertEquals(listOf(g(Date(2026, 11, 25), 18_400, planned = true), g(null, 100_000, lost = true, planned = true)), r.at(Date(2026, 11, 18)).groups)
        val f = e.fixed(YearMonth(2026, 11)).first { it.ref.startsWith("cardpay:") }
        assertEquals(Date(2026, 11, 25) to rub(18_400), f.date to f.amount)
        assertTrue(e.now(Demo.today).flows.contains(f))
        assertEquals(listOf(g(null, 100_000, lost = true, planned = true, interest = 61_151)), r.at(Date(2026, 11, 26)).groups)
        assertFalse(r.at(Date(2026, 11, 26)).graceActive)
        // Остаток карты по расчёту: −118 400 + 18 400 − 611,51 = −100 611,51, как в расчёте карты.
        val bal = e.balances(Date(2026, 11, 26)).first { it.name == name }.balance
        assertEquals(-10_061_151L, bal)
        assertEquals(-bal, r.at(Date(2026, 11, 26)).debt)
        // Деньги на жизнь: погашение 18 400 вычтено из плана ноября.
        val base = Engine(card(terms(), debt = oldDebt))
        assertTrue(e.plan.first().life < base.plan.first().life)
    }

    /**
     * Покупка 10 февраля 2027 на 10 000 (срок 31 мая) с минимумом 5%, не меньше 300, выписка 5-го.
     * Три случая: без покупки; покупка и погашение 15 марта; покупка и погашение в срок, 31 мая.
     * Деньги на жизнь по месяцам (plan.life) во всех трёх одинаковы: ни покупка, ни погашение, ни минимум в план не входят.
     * Потрачено по частям: покупка уменьшает жизнь только в части 10 февраля (10 000), в остальных частях нуль в любом случае.
     * Случай «31 мая»: выписки 5 марта (долг 10 000, минимум 500,00), 5 апреля (9 500 → 475,00), 5 мая (9 025 → 451,25);
     * минимумы вносятся 25-го и гасят основной долг покупок; 31 мая остаток 9 025 − 451,25 = 8 573,75.
     */
    @Test fun purchaseLivesInItsPartRepaymentMonthIndependent() {
        val t = terms(minPctBp = 500, minFixed = rub(300))
        val buyFeb = buy("a", Date(2027, 2, 10), 10_000)
        val none = Engine(card(t))
        val march = Engine(card(t, ops = listOf(buyFeb, repay("r", Date(2027, 3, 15), 10_000))))
        val may = Engine(card(t, ops = listOf(buyFeb)))
        assertEquals(none.plan.map { it.life }, march.plan.map { it.life })
        assertEquals(none.plan.map { it.life }, may.plan.map { it.life })
        assertTrue(may.fixed(YearMonth(2027, 5)).none { it.ref.startsWith("card") })
        assertEquals(listOf(
            CardMin(Date(2027, 3, 25), rub(500), rub(500), false), CardMin(Date(2027, 4, 25), rub(475), rub(475), false),
            CardMin(Date(2027, 5, 25), 45_125L, 45_125L, false)), may.cards.getValue(name).mins)
        assertEquals(listOf(Date(2027, 5, 25) to 45_125L, Date(2027, 5, 31) to 857_375L), may.cardCash(YearMonth(2027, 5)).map { it.date to it.amount })
        assertTrue(march.cardCash(YearMonth(2027, 5)).isEmpty())
        val months = listOf(YearMonth(2027, 2), YearMonth(2027, 3), YearMonth(2027, 4), YearMonth(2027, 5), YearMonth(2027, 6))
        for (ym in months) {
            val a = none.now(ym.last, ym); val b = march.now(ym.last, ym); val c = may.now(ym.last, ym)
            assertEquals(a.spent.map { 0L }, a.spent)
            val k = a.parts.indexOfFirst { it.contains(Date(2027, 2, 10)) }
            val want = a.spent.indices.map { i -> if (ym == YearMonth(2027, 2) && i == k) rub(10_000) else 0L }
            assertEquals(want, b.spent)
            assertEquals(want, c.spent)
            // Месяц погашения на части не влияет; от «без покупки» части отличаются только обычным переносом экономии самой покупки.
            assertEquals(b.parts.map { it.allotted }, c.parts.map { it.allotted })
        }
        // Деньги уходят в свои даты: 1 июня долг закрыт.
        assertEquals(0L, may.balances(Date(2027, 6, 1)).first { it.name == name }.balance)
    }

    /**
     * Строки банка распределяют только долг на дату остатков. Долг на 18 ноября 0, покупка 18 ноября 12 400 (до 28 февраля),
     * строка «без процентов 12 400 до 28 февраля» от 18 ноября: распределять нечего, плановой строки в плане нет, группа покупки остаётся своей.
     */
    @Test fun bankLinesDoNotTouchRecordedPurchases() {
        val line = BankLine(false, rub(12_400), Date(2027, 2, 28))
        val e = Engine(card(terms(lines = listOf(line)), ops = listOf(buy("a", Demo.today, 12_400))))
        val r = e.cards.getValue(name)
        assertEquals(listOf(g(Date(2027, 2, 28), 12_400)), r.at(Demo.today.plusDays(1)).groups)
        assertTrue(e.fixed(YearMonth(2027, 2)).none { it.ref.startsWith("card") })
        assertEquals(listOf(Date(2027, 2, 28) to rub(12_400)), e.cardCash(YearMonth(2027, 2)).map { it.date to it.amount })
    }

    /** Перевод «из плана» закрывает обе части платежа: отметка одна, строка остаётся в плане. */
    @Test fun doneMarksWholeEvent() {
        val p = card(terms(lines = lines), debt = oldDebt)
        val e = Engine(p)
        val f = e.fixed(YearMonth(2026, 11)).first { it.ref.startsWith("cardpay:") }
        assertFalse(e.done(f))
        val d = Engine(p.copy(overrides = p.overrides + ("done:${CardLedger.eventRef(f.ref)}@2026-11" to 1L)))
        assertTrue(d.done(f))
        assertTrue(d.fixed(YearMonth(2026, 11)).any { it.ref == f.ref })
        assertEquals("cardpay:c1:2026-11-25", CardLedger.eventRef("cardcash:c1:2026-11-25"))
        assertEquals("cardmin:c1:2026-11-25", CardLedger.eventRef("cardmincash:c1:2026-11-25"))
    }

    // ---------- Пропуск минимального платежа ----------

    /**
     * Две группы: покупка 20 ноября 10 000 (до 28 февраля) и покупка 3 декабря 6 000 (до 31 марта). Выписка 5 декабря: долг 16 000
     * (6 000 купили 3 декабря, значит все в выписке), минимум 5% = 800, не меньше 300. Платёж 25 декабря не внесён (0).
     * Невнесённые 800 ложатся на долг в порядке погашения: процентов нет, первая группа (срок 28 февраля) 10 000 ≥ 800 →
     * только она. ALL_OPEN: теряют обе, UNPAID_ONLY: только первая, KEEP_WITH_FINE: никто, штраф.
     */
    private fun missed(pol: MissPolicy, fine: Kop = 0, fineBp: Int = 0): CardRun {
        val t = terms(minPctBp = 500, minFixed = rub(300)).copy(onMiss = pol, missFine = fine, missFineBp = fineBp)
        val p = card(t, ops = listOf(buy("a", Date(2026, 11, 20), 10_000), buy("b", Date(2026, 12, 3), 6_000)),
            over = mapOf("cardmin:c1:2026-12-25@2026-12" to 0L))
        return run(p)
    }

    @Test fun missedMinimumAllOpenGroups() {
        val r = missed(MissPolicy.ALL_OPEN)
        assertEquals(CardMin(Date(2026, 12, 25), rub(800), 0L, true), r.mins.first())
        assertEquals(listOf(true, true), r.at(Date(2026, 12, 25)).groups.map { it.lost })
        // 10 000 за 36 дней (20 ноября–25 декабря): 27 518 коп. (см. тест выше); 6 000 за 23 дня (3–25 декабря): 600 000 × 23 × 2790 / 3 650 000 = 10 548 коп.
        assertEquals(27_518L + 10_548L, r.at(Date(2026, 12, 25)).interest)
    }

    @Test fun missedMinimumOnlyUnpaidGroup() {
        val r = missed(MissPolicy.UNPAID_ONLY)
        val gs = r.at(Date(2026, 12, 25)).groups
        assertEquals(listOf(true, false), gs.map { it.lost })
        assertEquals(27_518L, r.at(Date(2026, 12, 25)).interest)
    }

    /** Льгота цела, штраф 500 ₽ + 10% от невнесённых 800 = 80 → 580 ₽ (58 000 коп.) растёт как долг, процентов на покупки нет. */
    @Test fun missedMinimumKeepsGraceWithFine() {
        val r = missed(MissPolicy.KEEP_WITH_FINE, rub(500), 1_000)
        val s = r.at(Date(2026, 12, 25))
        assertTrue(s.graceActive)
        assertEquals(58_000L, s.interest)
        assertEquals(rub(16_000), s.principal)
    }

    /**
     * Неустойка 36% годовых на просроченный платёж с дня после даты платежа. Покупка 10 000 на 20 ноября, минимум 5% = 500 ₽,
     * 25 декабря не внесён (все открытые группы теряют льготу): проценты 20 ноября–31 декабря = 42 дня, 2026 год:
     * 1 000 000 × 42 × 2790 / 3 650 000 = 32 104 коп. Неустойка с 26 по 31 декабря = 6 дней на 50 000 коп.:
     * 50 000 × 6 × 3600 / 3 650 000 = 295,89 → 296 коп. Всего на 31 декабря 32 104 + 296 = 32 400. В 25 декабря неустойки ещё нет.
     */
    @Test fun missedMinimumChargesPenaltyFromNextDay() {
        val t = terms(minPctBp = 500, minFixed = rub(300)).copy(penaltyBp = 3_600)
        val p = card(t, ops = listOf(buy("a", Date(2026, 11, 20), 10_000)), over = mapOf("cardmin:c1:2026-12-25@2026-12" to 0L))
        val r = run(p)
        assertEquals(27_518L, r.at(Date(2026, 12, 25)).interest)
        assertEquals(32_400L, r.at(Date(2026, 12, 31)).interest)
        assertEquals(rub(10_000), r.at(Date(2026, 12, 31)).principal)
        // Без параметра неустойки её нет.
        val q = run(card(terms(minPctBp = 500, minFixed = rub(300)), ops = listOf(buy("a", Date(2026, 11, 20), 10_000)), over = mapOf("cardmin:c1:2026-12-25@2026-12" to 0L)))
        assertEquals(32_104L, q.at(Date(2026, 12, 31)).interest)
    }

    /**
     * Два пропуска подряд (25 декабря и 25 января), неустойка 36%. Покупка 10 000 на 20 ноября, минимум 5% (500 ₽, не меньше 300).
     * 25 декабря не внесено 50 000 коп. Выписка 5 января: проценты на 10 000 за 20 ноября–5 января: 32 104 (2026, 42 дня)
     * + 1 000 000 × 5 × 2790 / 3 650 000 = 3 822 (2027) = 35 926; неустойка: 26–31 декабря 50 000 × 6 × 3600 / 3 650 000 = 296,
     * 1–5 января 50 000 × 5 × 3600 / 3 650 000 = 247 → 543. Обязательный платёж: 50 000 (5% от основного долга)
     * + проценты 35 926 + неустойка 543 + весь просроченный остаток 50 000 = 136 469 коп. Он тоже не внесён: просрочка 186 469.
     * На 31 января: проценты 32 104 + 31 × 1 000 000 × 2790 / 3 650 000 (23 696) = 55 800; неустойка 2027 года:
     * (25 дней × 50 000 + 6 дней × 186 469) × 3600 / 3 650 000 = 2 368 814 × 3600 / 3 650 000 = 2 336, плюс 296 за 2026 = 2 632 → 58 432.
     */
    @Test fun twoMissedMinimumsAccumulateOverdue() {
        val t = terms(minPctBp = 500, minFixed = rub(300)).copy(penaltyBp = 3_600)
        val p = card(t, ops = listOf(buy("a", Date(2026, 11, 20), 10_000)),
            over = mapOf("cardmin:c1:2026-12-25@2026-12" to 0L, "cardmin:c1:2027-01-25@2027-01" to 0L))
        val r = run(p)
        assertEquals(listOf(CardMin(Date(2026, 12, 25), 50_000L, 0L, true), CardMin(Date(2027, 1, 25), 136_469L, 0L, true)), r.mins.take(2))
        assertEquals(58_432L, r.at(Date(2027, 1, 31)).interest)
    }

    /**
     * Обязательный платёж = процент от основного долга плюс проценты; если основного долга меньше минимума, то весь долг плюс проценты.
     * Старый долг 1 000 ₽ без льготы, минимум 5%, не меньше 3 000 ₽. Выписка 5 декабря: проценты за 17 дней (19 ноября–5 декабря):
     * 100 000 × 17 × 2790 / 3 650 000 = 1 299 коп. Основной долг 100 000 < 300 000 → весь долг: 100 000 + 1 299 = 101 299 коп.
     * 25 декабря проценты за 36 дней: 100 000 × 36 × 2790 / 3 650 000 = 2 752 коп. оплачиваются первыми, на основной долг идёт
     * 101 299 − 2 752 = 98 547, остаётся 1 453 коп. (проценты за дни после выписки).
     */
    @Test fun requiredPaymentIsWholeDebtWhenSmall() {
        val r = run(card(terms(minPctBp = 500, minFixed = rub(3_000)), debt = rub(1_000)))
        assertEquals(CardMin(Date(2026, 12, 25), 101_299L, 101_299L, false), r.mins.first())
        assertEquals(1_453L, r.at(Date(2026, 12, 25)).principal)
    }

    /** Шаблон Сбера: 3% от основного долга, не меньше 150 ₽, неустойка 36%, срок 4 месяца. */
    @Test fun sberTemplateFillsMinimumAndPenalty() {
        val t = CardTemplates.apply(CardTerms("c1"), CardTemplates.all.first { it.name.startsWith("Сбер") })
        assertEquals(listOf(4, 300, 3_600), listOf(t.grace, t.minPctBp, t.penaltyBp))
        assertEquals(rub(150), t.minFixed)
    }

    // ---------- Файл и правки ----------

    /** Значения по умолчанию в файл не пишутся; всё прочитывается обратно. */
    @Test fun cardJsonSkipsDefaults() {
        val p = card(CardTerms("c9"), debt = 0)
        val text = ProfileJson.write(p)
        assertFalse(text.contains("statementDay"))
        assertFalse(text.contains("onMiss"))
        assertFalse(text.contains("penaltyBp"))
        assertFalse(text.contains("missFine"))
        assertFalse(text.contains("\"lines\""))
        assertEquals(p, ProfileJson.read(text))
        val q = card(terms().copy(onMiss = MissPolicy.KEEP_WITH_FINE, missFine = rub(500), missFineBp = 1_000, penaltyBp = 3_600), debt = oldDebt)
        assertEquals(q, ProfileJson.read(ProfileJson.write(q)))
    }

    /** Условия льготы убирают кредит «Кредитка» (номер 0): отметки «выполнено» следующего кредита сдвигаются, отметки удалённого убираются. */
    @Test fun setCardTermsShiftsDoneKeys() {
        val base = Demo.profile.copy(overrides = mapOf("done:loan:0@2026-11" to 1L, "done:loan:1@2026-11" to 1L, "done:prepay:1@2026-11" to 1L, "bill:x@2026-11" to 5L))
        val p = AccountEdits.setCardTerms(base, name, terms())
        assertEquals(mapOf("done:loan:0@2026-11" to 1L, "done:prepay:0@2026-11" to 1L, "bill:x@2026-11" to 5L), p.overrides)
    }

    /**
     * Строка банка «минимум 2 600 до 25 ноября» — плановая строка. Одна, без погашения группы: 2 600 25 ноября.
     * Вместе с погашением 18 400 в тот же срок минимум уже внесён (18 400 ≥ 2 600), отдельной строки нет.
     */
    @Test fun bankMinimumLine() {
        val min = BankLine(true, rub(2_600), Date(2026, 11, 25))
        val only = run(card(terms(lines = listOf(min)), debt = oldDebt))
        assertEquals(listOf(Date(2026, 11, 25) to rub(2_600)), only.flows.filter { it.ref.startsWith("cardmin:") }.map { it.date to it.amount })
        val both = run(card(terms(lines = lines + min), debt = oldDebt))
        assertTrue(both.flows.none { it.ref.startsWith("cardmin:") })
        assertEquals(CardMin(Date(2026, 11, 25), rub(2_600), rub(18_400), false), both.mins.first())
    }

    /** Радар: «внести до 25 ноября: 18 400 ₽, иначе начнутся проценты» — за неделю до срока. */
    @Test fun radarAsksToPayBeforeDeadline() {
        val e = Engine(card(terms(lines = lines), debt = oldDebt).copy(backupAt = Demo.today))
        val risk = Radar.risks(e, Demo.today, Demo.today, Demo.today).first { it.kind == "grace" }
        assertEquals(Date(2026, 11, 25), risk.date)
        assertEquals(rub(18_400), risk.amount)
        assertEquals("Внести до 25 ноября: ${fmtRub(rub(18_400))} ₽", risk.title)
        assertTrue(risk.reason.contains("начнутся проценты"))
        assertTrue(Radar.risks(e, Date(2026, 11, 1), Demo.today, Demo.today).none { it.kind == "grace" })
    }

    // ---------- Рост долга без записей ----------

    private fun growth(d: Date, rub: Long) = Op("g", d, -rub(rub), name, CardLedger.UNRECORDED, CardLedger.RECONCILE_NOTE)

    /**
     * Рост долга при сверке 10 декабря на 5 000. По месяцам (4): срок от месяца этой части — декабрь, до 31 марта.
     * От выписки и от покупки: срока нет, пока нет строки банка, и процентов нет.
     */
    @Test fun unrecordedGrowthDeadline() {
        val months = run(card(terms(GraceMode.MONTHS, 4), ops = listOf(growth(Date(2026, 12, 10), 5_000))))
        assertEquals(listOf(g(Date(2027, 3, 31), 5_000)), months.at(Date(2026, 12, 10)).groups)
        val stmt = run(card(terms(GraceMode.STATEMENT, 55), ops = listOf(growth(Date(2026, 12, 10), 5_000))))
        assertEquals(listOf(g(null, 5_000)), stmt.at(Date(2027, 6, 1)).groups)
        assertEquals(0L, stmt.states.last().accrued)
        assertTrue(stmt.flows.isEmpty())
    }

    // ---------- Сверка: «платёж прошёл?» ----------

    /**
     * Долг 118 400, группа 18 400 до 25 ноября. 27 ноября по расчёту долг 100 000 + проценты 19–27 ноября (9 дней) = 100 687,95.
     * Человек вводит 119 300: рост 18 612,05 записан сверкой. Вопрос про платёж 18 400 от 25 ноября.
     * «Нет»: платёж 0, группа 18 400 не погашена в срок и проценты на неё идут с 19 ноября: 18 400 × 0,279 × 9 / 365 = 126,58;
     * по расчёту долг 118 400 + 687,95 + 126,58 = 119 214,53, рост при сверке остаётся 85,47 (8 547 коп.), долг равен введённому 119 300.
     * «Частично» 10 000 и «да» (18 400) тоже оставляют введённый долг.
     */
    @Test fun reconcileQuestionAnswers() {
        val today = Date(2026, 11, 27)
        val base = card(terms(lines = lines), debt = oldDebt)
        val calc = -Engine(base).balances(today).first { it.name == name }.balance
        assertEquals(10_068_795L, calc)
        val entered = rub(119_300)
        val p = base.copy(ops = base.ops + Op("rec", today, -(entered - calc), name, CardLedger.UNRECORDED, CardLedger.RECONCILE_NOTE))
        val q = CardQuestions.pending(Engine(p), today)!!
        assertEquals(Date(2026, 11, 25), q.date)
        assertEquals(rub(18_400), q.planned)
        assertEquals(entered - calc, q.shortfall)
        for (paid in listOf(0L, rub(10_000), rub(18_400))) {
            val a = CardQuestions.answer(p, q, paid)
            assertEquals(paid, a.overrides["${q.ref}@2026-11"])
            val e = Engine(a)
            assertEquals(entered, -e.balances(today).first { it.name == name }.balance)
            assertNull(CardQuestions.pending(e, today))
        }
        assertEquals(-8_547L, CardQuestions.answer(p, q, 0L).ops.first { it.id == "rec" }.amount)
        val no = Engine(CardQuestions.answer(p, q, 0L)).cards.getValue(name).at(today)
        assertEquals(rub(18_400), no.groups.first { it.deadline == Date(2026, 11, 25) }.principal)
        assertTrue(no.groups.first { it.deadline == Date(2026, 11, 25) }.lost)
        assertTrue(no.groups.first { it.deadline == Date(2026, 11, 25) }.interest > 0)
    }

    /** Новая сверка: рост долга кредитки с льготой записывается тратой «Без категории» с пометкой, по которой карта считает срок от месяца части. */
    @Test fun reconcileWritesCardGrowthAsUncategorizedSpend() {
        val today = Date(2026, 11, 27)
        val base = card(terms(lines = lines), debt = oldDebt)
        val e = Engine(base)
        val calc = -e.balances(today).first { it.name == name }.balance
        val entered = mapOf(name to -(calc + rub(500)))
        val d = Reconcile.draft(e, today, entered)
        var n = 0
        val ops = Reconcile.resolve(d, ReconAnswers()) { "r${n++}" }.ops.filter { it.account == name }
        assertEquals(listOf(-rub(500)), ops.map { it.amount })
        assertTrue(ops.all { it.category == CardLedger.UNRECORDED && it.note == CardLedger.RECONCILE_NOTE })
    }

    @Test fun noQuestionWithoutShortfall() {
        val p = card(terms(lines = lines), debt = oldDebt)
        assertNull(CardQuestions.pending(Engine(p), Date(2026, 11, 27)))
    }

    // ---------- Данные ----------

    @Test fun cardTermsSurviveBackup() {
        val p = card(terms(GraceMode.STATEMENT, 55, minPctBp = 500, minFixed = rub(300), lines = lines + BankLine(true, rub(2_600), Date(2026, 11, 25))), debt = oldDebt)
        val back = ProfileJson.read(ProfileJson.write(p))
        assertEquals(p, back)
        assertEquals(2, back.accounts.first { it.name == name }.card?.lines?.size)
    }

    @Test fun oldFilesReadWithoutCardTerms() {
        val back = ProfileJson.read(ProfileJson.write(Demo.profile))
        assertTrue(back.accounts.all { it.card == null })
        assertEquals(Demo.profile, back)
    }

    /** Условия льготы убирают прежний кредит с тем же именем и сдвигают номера разовых досрочек; переименование карты условия сохраняет. */
    @Test fun enablingGraceDropsSameNameLoanAndRenameKeepsTerms() {
        val base = Demo.profile.copy(prepayOnce = listOf(OncePrepay("o1", Date(2026, 12, 1), 0, rub(1_000)), OncePrepay("o2", Date(2026, 12, 2), 1, rub(2_000))))
        val p = AccountEdits.setCardTerms(base, name, terms())
        assertEquals(listOf("Потребкредит"), p.loans.map { it.name })
        assertEquals(listOf("o2" to 0), p.prepayOnce.map { it.id to it.loan })
        val r = AccountEdits.rename(p, name, "Тинькофф")
        assertEquals("c1", r.accounts.first { it.name == "Тинькофф" }.card?.id)
        val off = AccountEdits.setCardTerms(r, "Тинькофф", null)
        assertNull(off.accounts.first { it.name == "Тинькофф" }.card)
    }

    /** Обычная кредитка без условий считается как раньше: график кредита и тот же долг. */
    @Test fun legacyCardUnchanged() {
        val e = Engine(Demo.profile)
        assertTrue(e.cards.isEmpty())
        assertTrue(e.fixed(YearMonth(2026, 11)).none { it.ref.startsWith("card") })
    }
}
