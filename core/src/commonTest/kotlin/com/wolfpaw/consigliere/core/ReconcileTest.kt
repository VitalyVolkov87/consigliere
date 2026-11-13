package com.wolfpaw.consigliere.core

import com.wolfpaw.consigliere.core.store.JsonObject
import com.wolfpaw.consigliere.core.store.ProfileJson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Сверка по решениям 9В и 10 (FIN-RECONCILE). Учебный пример, 18 ноября 2026: части месяца 1–9, 10–24, 25–30
 * с деньгами 13 500, 22 500, 9 000; в части 10–24 потрачено 10 100, осталось 12 400. Карта 31 900, Наличные 3 000.
 */
class ReconcileTest {
    private val today = Demo.today
    private val base = Demo.profile

    private var seq = 0
    private fun ids(): () -> String = { "r${seq++}" }

    private fun run(p: Profile, entered: Map<String, Kop>, a: ReconAnswers = ReconAnswers(), day: Date = today): Triple<ReconDraft, ReconResult, Profile> {
        val d = Reconcile.draft(Engine(p), day, entered)
        val r = Reconcile.resolve(d, a, ids())
        return Triple(d, r, Reconcile.apply(p, day, d.entries.map { it.name }.toSet(), r))
    }

    private fun bal(p: Profile, name: String, day: Date = today) = Engine(p).balances(day).first { it.name == name }.balance
    private fun left(p: Profile) = Engine(p).now(today).let { it.partLeft(it.partIndex) }

    private val nc = Op("nc", Date(2026, 11, 17), -rub(1_000), "Карта", OpCat.NONE, "Разное", inBalance = true)

    // ---------- 1. Недостача и лишние деньги ----------

    @Test fun shortageIsSpendWithoutCategory() {
        // Карта по расчёту 31 900, введено 30 700: недостача 1 200 = трата «Без категории» в части 10–24.
        val (_, r, p) = run(base, mapOf("Карта" to rub(30_700)))
        assertEquals(listOf(-rub(1_200)), r.ops.map { it.amount })
        assertEquals(OpCat.NONE, r.ops.single().category)
        // Осталось в части: 22 500 − (10 100 + 1 200) = 11 200.
        assertEquals(rub(11_200), left(p))
        assertEquals(rub(30_700), bal(p, "Карта"))
    }

    @Test fun surplusFirstReturnsToNoCategory() {
        // В части 10–24 уже есть «Без категории» 1 000 (осталось 22 500 − 11 100 = 11 400). Введено на 600 больше.
        val before = base.copy(ops = base.ops + nc)
        assertEquals(rub(11_400), left(before))
        val (d, r, p) = run(before, mapOf("Карта" to rub(32_500)))
        assertEquals(listOf(rub(1_000)), d.noCat)
        // 600 меньше 1 000: вся сумма возвращается в «Без категории», дохода нет.
        assertEquals(listOf(rub(600)), r.ops.map { it.amount })
        assertEquals(OpCat.NONE, r.ops.single().category)
        // Потрачено 10 100 + 1 000 − 600 = 10 500, осталось 22 500 − 10 500 = 12 000.
        assertEquals(rub(12_000), left(p))
        assertEquals(rub(32_500), bal(p, "Карта"))
    }

    @Test fun surplusAboveNoCategoryBecomesIncomeToNarrowMonth() {
        // Введено на 1 500 больше; «Без категории» в части 1 000: 1 000 возвращаются, 500 — доход.
        val before = base.copy(ops = base.ops + nc)
        val (_, r, p) = run(before, mapOf("Карта" to rub(33_400)))
        assertEquals(listOf(rub(1_000), rub(500)), r.ops.map { it.amount })
        assertEquals(listOf(OpCat.NONE, OpCat.RECON_INCOME), r.ops.map { it.category })
        // Потрачено 10 100 + 1 000 − 1 000 = 10 100: осталось 12 400, текущая часть доход не получает.
        val now = Engine(p).now(today)
        assertEquals(rub(12_400), now.partLeft(1))
        // 500 делятся по дням на 25–30 ноября (6 дней), декабрь и январь (по 31): 500·6/68 = 44,1; 500·31/68 = 227,9 (дважды).
        // Целых 44 + 227 + 227 = 498, два рубля остатка — тем, у кого дробная часть больше: 44 · 228 · 228.
        assertEquals(rub(9_044), now.parts[2].allotted)
        assertEquals(mapOf(YearMonth(2026, 12) to rub(228), YearMonth(2027, 1) to rub(228)), now.lifeAdj)
        assertEquals(listOf(rub(44), rub(228), rub(228)), now.moved.map { it.delta })
    }

    @Test fun surplusWithoutNoCategoryIsAllIncome() {
        val (_, r, _) = run(base, mapOf("Карта" to rub(32_000)))
        assertEquals(listOf(rub(100)), r.ops.map { it.amount })
        assertEquals(OpCat.RECON_INCOME, r.ops.single().category)
    }

    @Test fun savingsAndCardDifferenceDoNotTouchLife() {
        // Вклад 40 120 → 41 000 (+880), Кредитка долг 118 400 → 119 000 (баланс −119 000, разница −600): только «Сверка».
        val (d, r, p) = run(base, mapOf("Вклад" to rub(41_000), "Кредитка" to -rub(119_000)))
        assertEquals(listOf(rub(880), -rub(600)), r.ops.map { it.amount })
        assertTrue(r.ops.all { it.category == OpCat.RECON })
        assertEquals(0L, d.unexplained)
        assertEquals(rub(12_400), left(p))
        assertEquals(rub(41_000), bal(p, "Вклад"))
    }

    // ---------- 2. Перевод между своими счетами ----------

    @Test fun transferBetweenOwnAccounts() {
        // Карта −2 300, Наличные +500: перевод 500, не объяснено −1 800.
        val (d, r, p) = run(base, mapOf("Карта" to rub(29_600), "Наличные" to rub(3_500)))
        assertEquals(ReconTransfer("Карта", "Наличные", rub(500)), d.transfer)
        assertEquals(-rub(1_800), d.unexplained)
        assertEquals(listOf(-rub(500), rub(500), -rub(1_800)), r.ops.map { it.amount })
        assertEquals(rub(29_600), bal(p, "Карта"))
        assertEquals(rub(3_500), bal(p, "Наличные"))
        // 22 500 − (10 100 + 1 800) = 10 600.
        assertEquals(rub(10_600), left(p))
    }

    @Test fun transferDeclinedKeepsDifferencesSeparate() {
        // Без перевода: Карта −2 300 («Без категории»), Наличные +500 возвращаются в «Без категории» той же части.
        val (_, r, p) = run(base, mapOf("Карта" to rub(29_600), "Наличные" to rub(3_500)), ReconAnswers(transfer = false))
        assertEquals(listOf(-rub(2_300), rub(500)), r.ops.map { it.amount })
        assertEquals(rub(29_600), bal(p, "Карта"))
        assertEquals(rub(3_500), bal(p, "Наличные"))
        // Потрачено 10 100 + 2 300 − 500 = 11 900, осталось 10 600.
        assertEquals(rub(10_600), left(p))
    }

    // ---------- 3. Части месяца ----------

    /** Карту сверяли 28 октября, до начала плана (1 ноября): эти дни относятся к первой части плана. */
    private val oct28 = base.copy(reconciledOn = base.reconciledOn + ("Карта" to Date(2026, 10, 28)))

    @Test fun spansSinceLastReconcile() {
        val e = Engine(base)
        // 28 октября – 18 ноября: только части плана. 1–9 ноября берёт и 4 дня октября: 13 дней; 10–18 ноября — 9 дней.
        val s = Reconcile.spans(e, Date(2026, 10, 28), today)
        assertEquals(listOf(13, 9), s.map { it.days })
        assertEquals(Date(2026, 10, 28), s.first().from)
        assertEquals(Date(2026, 11, 1), s.first().start)
        assertEquals(Date(2026, 11, 24), s.last().end)
        assertEquals(today, s.last().to)
        assertEquals(listOf(13L, 9L), Reconcile.daysIn(s, Date(2026, 10, 28)))
        // Больше дней в первой части плана.
        assertEquals(0, Reconcile.defaultSpan(Reconcile.daysIn(s, Date(2026, 10, 28))))
    }

    @Test fun defaultIsPartWithMoreDays() {
        val e = Engine(base)
        // С 2 ноября: 1–9 — 8 дней, 10–18 — 9 дней → текущая.
        val s1 = Reconcile.spans(e, Date(2026, 11, 2), today)
        assertEquals(1, Reconcile.defaultSpan(Reconcile.daysIn(s1, Date(2026, 11, 2))))
        // С 2 по 12 ноября: 1–9 — 8 дней, 10–12 — 3 дня → прошлая часть.
        val s2 = Reconcile.spans(e, Date(2026, 11, 2), Date(2026, 11, 12))
        assertEquals(listOf(8, 3), s2.map { it.days })
        assertEquals(0, Reconcile.defaultSpan(Reconcile.daysIn(s2, Date(2026, 11, 2))))
        // Поровну дней — более поздняя часть.
        assertEquals(1, Reconcile.defaultSpan(listOf(5L, 5L)))
    }

    @Test fun daysDifferPerAccount() {
        // Сегодня 12 ноября. Карту сверяли 2 ноября, Наличные — 11-го. Недостача: Карта 900, Наличные 300.
        val d12 = Date(2026, 11, 12)
        val p = base.copy(reconciledOn = base.reconciledOn + mapOf("Карта" to Date(2026, 11, 2), "Наличные" to Date(2026, 11, 11)))
        val (d, r, _) = run(p, mapOf("Карта" to rub(31_000), "Наличные" to rub(2_700)), day = d12)
        assertEquals(listOf(8L, 3L), d.days["Карта"])
        assertEquals(listOf(0L, 2L), d.days["Наличные"])
        assertEquals(0, d.defaultOf("Карта"))
        assertEquals(1, d.defaultOf("Наличные"))
        // Карта — в 1–9 ноября (9-го), Наличные — в текущую часть (12-го): их дни до прошлой сверки не берутся.
        assertEquals(listOf(-rub(900), -rub(300)), r.ops.map { it.amount })
        assertEquals(listOf(Date(2026, 11, 9), d12), r.ops.map { it.date })
        // По дням: Карта 900 · 8/11 → 654, остаток 246; Наличные — только в текущую часть.
        assertEquals(listOf(-rub(654), -rub(546)), Reconcile.byDays(d, r.rest))
    }

        @Test fun noQuestionWhenNoBoundaryPassed() {
        val (d, _, _) = run(base, mapOf("Карта" to rub(30_700)))
        assertEquals(1, d.spans.size)
        assertFalse(d.ask)
    }

    @Test fun questionWhenBoundaryPassed() {
        val (d, _, _) = run(oct28, mapOf("Карта" to rub(30_550)))
        // Отдельного варианта «в октябре» нет: две части плана.
        assertEquals(2, d.spans.size)
        assertEquals(Date(2026, 10, 28), d.entries.single().since)
        assertEquals(-rub(1_350), d.unexplained)
        assertTrue(d.ask)
    }

    @Test fun defaultGoesToPartWithMoreDays() {
        val (_, r, p) = run(oct28, mapOf("Карта" to rub(30_550)))
        // 13 дней в 1–9 ноября против 9 в 10–24: вся разница — в первой части, 9 ноября.
        assertEquals(listOf(-rub(1_350)), r.ops.map { it.amount })
        assertEquals(Date(2026, 11, 9), r.ops.single().date)
        // Перерасход 1 350 в 1–9 меньше 25% от 22 500 и вычитается из части 10–24: 22 500 − 1 350 − 10 100 = 11 050.
        assertEquals(rub(11_050), left(p))
    }

    @Test fun differenceIsNeverLost() {
        // Влияние на жизнь равно разнице для счёта жизни при любом ответе: 12 400 − 1 350 = 11 050.
        val answers = listOf(ReconAnswers(), ReconAnswers(span = 0), ReconAnswers(span = 1),
            ReconAnswers(split = listOf(13L, 9L)), ReconAnswers(split = listOf(1L, 0L)), ReconAnswers(split = listOf(0L, 1L)))
        for (a in answers) {
            val (_, r, p) = run(oct28, mapOf("Карта" to rub(30_550)), a)
            assertEquals(-rub(1_350), r.ops.sumOf { it.amount }, a.toString())
            assertTrue(r.ops.all { it.date >= Date(2026, 11, 1) }, a.toString())
            assertEquals(rub(11_050), left(p), a.toString())
            assertEquals(rub(30_550), bal(p, "Карта"), a.toString())
        }
    }

    @Test fun splitByWeights() {
        // 1 350 по дням 13 · 9 из 22: 797,73 → 797; остаток — последней: 553.
        assertEquals(listOf(-rub(797), -rub(553)), Reconcile.splitWeighted(-rub(1_350), listOf(13L, 9L)))
        // Копейки уходят в последнюю долю: 1 350,50 → 798 · 552,50.
        assertEquals(listOf(rub(798), rub(552) + 50), Reconcile.splitWeighted(rub(1_350) + 50, listOf(13L, 9L)))
        // Доли с нулевым весом пусты; остаток — последней с весом.
        assertEquals(listOf(0L, rub(100), 0L), Reconcile.splitWeighted(rub(100), listOf(0L, 1L, 0L)))
    }

    @Test fun splitWithManualAmount() {
        val w = listOf(4L, 9L, 9L)
        // Вторая доля названа вручную — 600; остаток 750 делится 4 : 9 → 230,77 → 230 и 520.
        assertEquals(listOf(rub(230), rub(600), rub(520)), Reconcile.splitFixed(rub(1_350), w, mapOf(1 to rub(600))))
        // Названы все доли: сумма должна сойтись (900 ≠ 1 350).
        assertNull(Reconcile.splitFixed(rub(1_350), w, mapOf(0 to rub(300), 1 to rub(300), 2 to rub(300))))
        assertEquals(listOf(rub(350), rub(500), rub(500)), Reconcile.splitFixed(rub(1_350), w, mapOf(0 to rub(350), 1 to rub(500), 2 to rub(500))))
        // Названное не помещается: 1 000 + 400 > 1 350.
        assertNull(Reconcile.splitFixed(rub(1_350), w, mapOf(0 to rub(1_000), 1 to rub(400))))
    }

    @Test fun splitAcrossPartsMovesPastOverspendForward() {
        // Разница −1 350 по дням: 797 → 1–9 ноября (с днями октября), 553 → 10–24 ноября.
        val split = ReconAnswers(split = listOf(13L, 9L))
        val (d, r, p) = run(oct28, mapOf("Карта" to rub(30_550)), split)
        assertEquals(listOf(-rub(797), -rub(553)), r.ops.map { it.amount })
        assertEquals(listOf(Date(2026, 11, 9), today), r.ops.map { it.date })
        assertEquals(rub(30_550), bal(p, "Карта"))
        // «Прошлые части» в окне деления — ровно то, что переносится: 797.
        assertEquals(listOf(-rub(797), -rub(553)), Reconcile.placed(d, r.rest, split))
        // 1–9 ноября: перерасход 797 меньше 25% от 22 500 — вычитается из части 10–24: 21 703.
        // Потрачено в 10–24: 10 100 + 553 = 10 653; осталось 21 703 − 10 653 = 11 050 = 12 400 − 1 350.
        val now = Engine(p).now(today)
        assertEquals(rub(21_703), now.parts[1].allotted)
        assertEquals(rub(11_050), now.partLeft(1))
        assertEquals(2, d.spans.size)
    }

    @Test fun chosenParts() {
        // Выбрана часть 1–9 ноября: вся разница 1 350 — в ней, 9 ноября.
        val (_, r0, p0) = run(oct28, mapOf("Карта" to rub(30_550)), ReconAnswers(span = 0))
        assertEquals(listOf(-rub(1_350)), r0.ops.map { it.amount })
        assertEquals(Date(2026, 11, 9), r0.ops.single().date)
        assertEquals(rub(11_050), left(p0))
        // Выбрана текущая: 18 ноября; 22 500 − (10 100 + 1 350) = 11 050.
        val (_, r1, p1) = run(oct28, mapOf("Карта" to rub(30_550)), ReconAnswers(span = 1))
        assertEquals(today, r1.ops.single().date)
        assertEquals(rub(11_050), left(p1))
    }

    // ---------- 4. «Похоже, ещё не прошла» ----------

    /** Кешбэк 450 по плану 15 ноября (3 дня назад); остатки введены 14-го, поэтому по расчёту он уже на карте. */
    private val cashback = oct28.copy(balancesAt = Date(2026, 11, 14),
        side = base.side + SideIncome("cb", "Кешбэк", rub(450), 15, 0, from = YearMonth(2026, 11), until = YearMonth(2026, 11)))
    private val cbKey = "side:cb@2026-11-15"

    /** Платёж «Кружок» 450 16 ноября: по плану уже вычтен, в банке — ещё нет. */
    private val circle = oct28.copy(balancesAt = Date(2026, 11, 14), bills = base.bills + Bill("kr", "Кружок", rub(450), 16, "Дети", from = YearMonth(2026, 11), until = YearMonth(2026, 11)))
    private val circleKey = "bill:kr@2026-11-16"

    @Test fun missingIncomeIsNotWrittenAndGetsMark() {
        // По расчёту: 31 900 + 450 кешбэка = 32 350. Введено 30 050 (−2 300), на Наличных 3 500 (+500).
        assertEquals(rub(32_350), bal(cashback, "Карта"))
        val entered = mapOf("Карта" to rub(30_050), "Наличные" to rub(3_500))
        // Часть выбрана текущая (span = 1): тогда влияние на жизнь считается в той же части, где остаток.
        val (d, r, p) = run(cashback, entered, ReconAnswers(span = 1))
        // Перевод 500 → остаток Карты −1 800; из него кешбэк 450 → не объяснено −1 350.
        val x = d.pending.single()
        assertEquals(-rub(450), x.amount)
        assertEquals("Кешбэк", x.flow.title)
        assertFalse(x.marked)
        assertEquals(PendingAnswer.WAIT, x.default)
        assertEquals(-rub(1_350), d.unexplained)
        // На 450 ничего не записано ни «Без категории», ни «Сверкой»: только перевод и остальная разница.
        assertEquals(listOf(-rub(500), rub(500), -rub(1_350)), r.ops.map { it.amount })
        assertEquals(setOf(cbKey), r.addMarks)
        assertEquals(setOf(cbKey), p.awaiting)
        // Остаток карты ниже введённого ровно на ожидаемые 450.
        assertEquals(rub(30_500), bal(p, "Карта"))
        assertEquals(rub(3_500), bal(p, "Наличные"))
        // Жизнь теряет только 1 350.
        assertEquals(left(cashback) - rub(1_350), left(p))
    }

    @Test fun missingIncomeAnsweredOtherIsOrdinaryDifference() {
        val entered = mapOf("Карта" to rub(30_050), "Наличные" to rub(3_500))
        val (_, r, p) = run(cashback, entered, ReconAnswers(pending = mapOf(0 to PendingAnswer.OTHER), span = 1))
        assertEquals(listOf(-rub(500), rub(500), -rub(1_800)), r.ops.map { it.amount })
        assertTrue(p.awaiting.isEmpty())
        assertEquals(left(cashback) - rub(1_800), left(p))
    }

    @Test fun unpaidPaymentThenCleared() {
        // 18 ноября: по расчёту Кружок списан (31 450), в банке нет: введено 31 900 (+450).
        assertEquals(rub(31_450), bal(circle, "Карта"))
        val (d, r, p1) = run(circle, mapOf("Карта" to rub(31_900)))
        assertEquals(rub(450), d.pending.single().amount)
        assertEquals(0L, d.unexplained)
        assertTrue(r.ops.isEmpty())
        assertEquals(setOf(circleKey), p1.awaiting)
        assertEquals(left(circle), left(p1))
        // Плановая строка остаётся исполненной в свою дату.
        assertEquals(rub(31_450), bal(p1, "Карта"))
        // 19 ноября платёж списан: в банке столько, сколько по расчёту. Спрашиваем первой, без окна в 3 дня.
        val d19 = Date(2026, 11, 19)
        val cleared = bal(p1, "Карта", d19)
        val (d2, r2, p2) = run(p1, mapOf("Карта" to cleared), day = d19)
        val q = d2.pending.single()
        assertTrue(q.marked)
        assertEquals("Кружок", q.flow.title)
        assertEquals(PendingAnswer.DONE, q.default)
        assertEquals(listOf(PendingAnswer.DONE, PendingAnswer.WAIT, PendingAnswer.WONT), q.answers)
        // Следующая сверка даёт 0 без трат.
        assertTrue(r2.ops.isEmpty())
        assertEquals(0L, r2.unexplained)
        assertTrue(p2.awaiting.isEmpty())
        assertEquals(cleared, bal(p2, "Карта", d19))
        assertEquals(left(p1), left(p2))
    }

    @Test fun markedStaysWhileNotYetAndPaymentCanBeCancelled() {
        val (_, _, p1) = run(circle, mapOf("Карта" to rub(31_900)))
        val d19 = Date(2026, 11, 19)
        // Всё ещё не списано (в банке на 450 больше расчёта): по умолчанию «Ещё нет», отметка остаётся, записей нет.
        val still = mapOf("Карта" to bal(p1, "Карта", d19) + rub(450))
        val (d2, r2, p2) = run(p1, still, day = d19)
        assertEquals(PendingAnswer.WAIT, d2.pending.single().default)
        assertTrue(r2.ops.isEmpty())
        assertEquals(setOf(circleKey), p2.awaiting)
        // «Не будет»: платёж этого месяца отменён, расчёт пересчитан, разницы нет, отметка снята.
        val (_, r3, p3) = run(p1, still, ReconAnswers(pending = mapOf(0 to PendingAnswer.WONT)), d19)
        assertTrue(r3.ops.isEmpty())
        assertEquals(0L, r3.unexplained)
        assertEquals(0L, p3.overrides["bill:kr@2026-11"])
        assertTrue(p3.awaiting.isEmpty())
        assertEquals(still.getValue("Карта"), bal(p3, "Карта", d19))
    }

    @Test fun cashbackNeverCameThenWontBeRecalculatesPlan() {
        // 18 ноября: кешбэк по расчёту на карте, в банке нет (−450): отметка, записей нет.
        val (d1, r1, p1) = run(cashback, mapOf("Карта" to rub(31_900)))
        assertEquals(-rub(450), d1.pending.single().amount)
        assertTrue(r1.ops.isEmpty())
        assertEquals(setOf(cbKey), p1.awaiting)
        // 19 ноября кешбэка всё ещё нет; ответ «Не будет».
        val d19 = Date(2026, 11, 19)
        val entered = mapOf("Карта" to bal(p1, "Карта", d19) - rub(450))
        val (d2, r2, p2) = run(p1, entered, ReconAnswers(pending = mapOf(0 to PendingAnswer.WONT)), d19)
        assertTrue(d2.pending.single().marked)
        assertEquals(PendingAnswer.WAIT, d2.pending.single().default)
        assertTrue(r2.ops.isEmpty())
        assertEquals(0L, r2.unexplained)
        assertEquals(0L, p2.overrides["side:cb@2026-11"])
        assertTrue(p2.awaiting.isEmpty())
        // Всё пересчитано: доход ноября на 450 меньше, остаток карты равен введённому.
        assertEquals(Engine(p1).plan.first().income - rub(450), Engine(p2).plan.first().income)
        assertEquals(entered.getValue("Карта"), bal(p2, "Карта", d19))
    }

    @Test fun staleMarkIsDropped() {
        // Строки с отметкой в плане больше нет (платёж удалён): отметка снимается при следующей сверке.
        val p = base.copy(awaiting = setOf("bill:gone@2026-11-16"))
        val (d, r, q) = run(p, mapOf("Карта" to rub(31_900)))
        assertTrue(d.pending.isEmpty())
        assertEquals(setOf("bill:gone@2026-11-16"), r.dropMarks)
        assertTrue(q.awaiting.isEmpty())
    }

    @Test fun noQuestionWhenDifferenceSmallerOrSignDiffers() {
        // Разница −300 меньше ожидаемых 450 — вопроса нет; разница +300 другого знака — тоже.
        assertTrue(run(cashback, mapOf("Карта" to rub(32_050))).first.pending.isEmpty())
        assertTrue(run(cashback, mapOf("Карта" to rub(32_650))).first.pending.isEmpty())
    }

    @Test fun noQuestionForAlreadyReconciledOrOldAmounts() {
        // Карту сверяли 16 ноября: кешбэк 15-го уже вошёл в ту сверку.
        val seen = cashback.copy(reconciledOn = cashback.reconciledOn + ("Карта" to Date(2026, 11, 16)))
        assertTrue(run(seen, mapOf("Карта" to rub(30_050))).first.pending.isEmpty())
        // Кешбэк на 4 дня раньше: за пределами последних 3 дней.
        val old = cashback.copy(side = base.side + SideIncome("cb", "Кешбэк", rub(450), 14, 0, from = YearMonth(2026, 11), until = YearMonth(2026, 11)),
            balancesAt = Date(2026, 11, 13))
        assertTrue(run(old, mapOf("Карта" to rub(30_050))).first.pending.isEmpty())
    }

    // ---------- 5. «Сохранить» и даты сверки ----------

    @Test fun nothingEnteredChangesNothing() {
        assertEquals(base, Reconcile.apply(base, today, emptySet(), ReconResult(emptyList(), emptyList(), 0L)))
    }

    @Test fun dateOnlyForEnteredAccounts() {
        val p = base.copy(reconciledAt = Date(2026, 11, 15), reconciledOn = mapOf("Карта" to Date(2026, 10, 28), "Вклад" to Date(2026, 11, 15)))
        val q = Reconcile.apply(p, today, setOf("Карта"), ReconResult(emptyList(), emptyList(), 0L))
        assertEquals(today, Reconcile.lastDate(q, "Карта"))
        assertEquals(Date(2026, 11, 15), Reconcile.lastDate(q, "Вклад"))
        assertNull(Reconcile.lastDate(q, "Наличные"))
        // Счёт без сверки считается с даты введённых остатков.
        assertEquals(p.balancesAt, Reconcile.since(p, "Наличные"))
    }

    @Test fun oldFileGetsDateOnAllAccounts() {
        // Старый файл: одна дата сверки, поля reconciledOn нет. При чтении она ставится на все счета.
        val p = base.copy(demo = false, reconciledAt = Date(2026, 11, 10), reconciledOn = emptyMap())
        val old = JsonObject(ProfileJson.encode(p).fields - "reconciledOn")
        val q = ProfileJson.decode(old)
        assertEquals(p.accounts.map { it.name }.toSet(), q.reconciledOn.keys)
        assertTrue(q.reconciledOn.values.all { it == Date(2026, 11, 10) })
        assertEquals(Date(2026, 11, 10), Reconcile.lastDate(q, "Вклад"))
        // Старый файл без дат сверки вовсе: дат нет.
        val never = JsonObject(ProfileJson.encode(base.copy(demo = false, reconciledAt = null, reconciledOn = emptyMap())).fields - "reconciledOn")
        assertTrue(ProfileJson.decode(never).reconciledOn.isEmpty())
    }

    @Test fun closingOnlyReconciledAccountDoesNotInventDates() {
        val p = base.copy(demo = false, reconciledAt = Date(2026, 11, 15), reconciledOn = mapOf("Вклад" to Date(2026, 11, 15)))
        val q = ProfileJson.read(ProfileJson.write(AccountEdits.close(p, "Вклад")))
        assertTrue(q.reconciledOn.isEmpty())
        assertNull(Reconcile.lastDate(q, "Карта"))
        assertEquals(q.balancesAt, Reconcile.since(q, "Карта"))
    }

    @Test fun accountRenameAndCloseKeepDates() {
        val p = base.copy(reconciledOn = mapOf("Вклад" to Date(2026, 11, 15)))
        assertEquals(Date(2026, 11, 15), AccountEdits.rename(p, "Вклад", "Вклад 14%").reconciledOn["Вклад 14%"])
        assertTrue(AccountEdits.rename(p, "Вклад", "Вклад 14%").reconciledOn.containsKey("Вклад").not())
        assertTrue(AccountEdits.close(p, "Вклад").reconciledOn.isEmpty())
    }

    @Test fun datesAndMarksSurviveBackup() {
        val p = base.copy(demo = false, reconciledOn = mapOf("Карта" to Date(2026, 10, 28), "Вклад" to Date(2026, 11, 15)), awaiting = setOf(cbKey, circleKey))
        assertEquals(p, ProfileJson.read(ProfileJson.write(p)))
    }

    // ---------- 6. Две сверки за день и покупка между ними ----------

    @Test fun twoReconciliationsSameDayAreSeparate() {
        // Первая: Карта 30 700 (−1 200). Потом покупка 300 в тот же день — считается после сверки (30 400).
        val (_, r1, p1) = run(base, mapOf("Карта" to rub(30_700)))
        val p2 = p1.copy(ops = p1.ops + Op("buy", today, -rub(300), "Карта", "Кафе", "Обед"))
        assertEquals(rub(30_400), bal(p2, "Карта"))
        // Вторая: введено 30 100 — разница −300 относительно 30 400, а не 30 700.
        val (d2, r2, p3) = run(p2, mapOf("Карта" to rub(30_100)))
        assertEquals(today, d2.entries.single().since)
        assertFalse(d2.ask)
        assertEquals(listOf(-rub(300)), r2.ops.map { it.amount })
        // Записи первой сверки на месте, у записей разные номера.
        assertEquals(listOf(-rub(1_200), -rub(300), -rub(300)), p3.ops.drop(base.ops.size).map { it.amount })
        assertEquals(2, (r1.ops + r2.ops).map { it.id }.toSet().size)
        assertEquals(rub(30_100), bal(p3, "Карта"))
        // Потрачено 10 100 + 1 200 + 300 + 300 = 11 900: осталось 10 600.
        assertEquals(rub(10_600), left(p3))
    }
}
