package com.wolfpaw.consigliere.core

import com.wolfpaw.consigliere.core.store.ProfileJson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Задача №19. Учебный пример, 18 ноября 2026: части 1–9, 10–24, 25–30 с деньгами 13 500, 22 500, 9 000.
 * В части 1–9 потрачено ровно 13 500 (разница 0), в части 10–24 потрачено 10 100, осталось 12 400. Карта 31 900.
 */
class PurchasesTest {
    private val today = Demo.today
    private val base = Demo.profile

    private fun bal(p: Profile, day: Date = today) = Engine(p).balances(day).first { it.name == "Карта" }.balance
    private fun now(p: Profile) = Engine(p).now(today)
    private fun left(p: Profile) = now(p).let { it.partLeft(it.partIndex) }
    private fun buy(id: String, day: Date, rub: Long, cat: String = "Одежда", inBalance: Boolean = false, split: List<SplitLine> = emptyList()) =
        Op(id, day, -rub(rub), "Карта", cat, cat, inBalance, split = split)

    // ---------- Будущая покупка ----------

    @Test fun futureSpendLowersItsPartNowAndBalanceOnItsDay() {
        val p = base.copy(ops = base.ops + buy("f", Date(2026, 11, 28), 3_000))
        // Часть 25–30: 9 000 − 3 000 = 6 000. Часть 10–24 не тронута: 12 400.
        assertEquals(rub(6_000), now(p).partLeft(2))
        assertEquals(rub(12_400), now(p).partLeft(1))
        // До конца месяца: было 12 400 + 9 000 = 21 400, стало 18 400.
        assertEquals(rub(21_400), now(base).monthLeft)
        assertEquals(rub(18_400), now(p).monthLeft)
        // Остаток карты сегодня тот же, 31 900; 28 ноября на 3 000 меньше, чем без покупки.
        assertEquals(rub(31_900), bal(p))
        assertEquals(bal(base, Date(2026, 11, 28)) - rub(3_000), bal(p, Date(2026, 11, 28)))
        assertEquals(bal(base, Date(2026, 11, 27)), bal(p, Date(2026, 11, 27)))
    }

    @Test fun purchaseInNextMonthTakesMoneyOfThatMonthOnly() {
        val p = base.copy(ops = base.ops + buy("d", Date(2026, 12, 5), 4_000))
        val dec = YearMonth(2026, 12)
        // Траты декабря выросли ровно на 4 000, ноябрь не изменился.
        assertEquals(Engine(base).now(today, dec).spentMonth + rub(4_000), Engine(p).now(today, dec).spentMonth)
        assertEquals(rub(12_400), left(p))
    }

    // ---------- Возврат ----------

    private val purchase = buy("b", Date(2026, 11, 5), 2_000)

    @Test fun refundGoesToPartOfPurchase() {
        val p0 = base.copy(ops = base.ops + purchase)
        val p = assertNotNull(Purchases.refund(p0, "b", rub(800), today, "r1"))
        // Покупка 5 ноября (часть 1–9): потрачено 13 500 + 2 000 − 800 = 14 700, а не в части дня возврата.
        assertEquals(rub(14_700), now(p).spent[0])
        // Перерасход части 1–9 = 1 200 (меньше 25% следующей части): вычитается из части 10–24: 22 500 − 1 200 = 21 300; потрачено там 10 100, осталось 11 200.
        assertEquals(rub(11_200), left(p))
        assertEquals(rub(10_400), left(p0))
        // Карта: 31 900 − 2 000 + 800 = 30 700.
        assertEquals(rub(30_700), bal(p))
        assertEquals("Одежда", p.ops.last().category)
    }

    @Test fun refundCannotExceedPurchase() {
        val p0 = base.copy(ops = base.ops + purchase)
        val p1 = assertNotNull(Purchases.refund(p0, "b", rub(800), today, "r1"))
        assertEquals(rub(1_200), Purchases.remaining(p1, "b"))
        assertNull(Purchases.refund(p1, "b", rub(1_201), today, "r2"))
        val p2 = assertNotNull(Purchases.refund(p1, "b", rub(1_200), today, "r2"))
        assertEquals(0L, Purchases.remaining(p2, "b"))
        assertNull(Purchases.refund(p2, "b", 1L, today, "r3"))
        assertNull(Purchases.refund(p0, "нет", rub(1), today, "r4"))
    }

    @Test fun futureRefundChangesNothingUntilItsDay() {
        val p0 = base.copy(ops = base.ops + purchase)
        val p = assertNotNull(Purchases.refund(p0, "b", rub(800), Date(2026, 11, 25), "r1"))
        assertEquals(rub(15_500), now(p).spent[0])
        assertEquals(rub(29_900), bal(p))
        assertEquals(bal(p0, Date(2026, 11, 25)) + rub(800), bal(p, Date(2026, 11, 25)))
    }

    @Test fun deletePurchaseDeletesItsRefunds() {
        val p = assertNotNull(Purchases.refund(base.copy(ops = base.ops + purchase), "b", rub(800), today, "r1"))
        assertEquals(base.ops, Purchases.delete(p, "b").ops)
    }

    // ---------- Разбивка чека ----------

    @Test fun splitReceiptIsOneRecord() {
        val lines = listOf(SplitLine("Продукты", rub(2_000)), SplitLine("Бытовое", rub(1_000)))
        val p = base.copy(ops = base.ops + buy("s", Date(2026, 11, 14), 3_000, "Продукты", split = lines))
        // Одна запись на 3 000: осталось 12 400 − 3 000 = 9 400; карта 31 900 − 3 000.
        assertEquals(rub(9_400), left(p))
        assertEquals(rub(28_900), bal(p))
        // Продукты: 4 200 + 3 800 + 1 980 + 2 100 + 2 340 = 14 420, плюс 2 000 = 16 420. Бытовое: 600 + 1 000.
        val by = Purchases.byCategory(p.ops)
        assertEquals(rub(16_420), by["Продукты"])
        assertEquals(rub(1_600), by["Бытовое"])
        assertTrue(Purchases.splitValid(rub(3_000), lines))
        assertFalse(Purchases.splitValid(rub(3_000), lines.take(1)))
        assertFalse(Purchases.splitValid(rub(3_001), lines))
        assertFalse(Purchases.splitValid(rub(3_000), listOf(SplitLine("A", rub(3_000)), SplitLine("B", 0L))))
    }

    @Test fun refundOfSplitLineReducesThatCategory() {
        val lines = listOf(SplitLine("Продукты", rub(2_000)), SplitLine("Бытовое", rub(1_000)))
        val p0 = base.copy(ops = base.ops + buy("s", Date(2026, 11, 14), 3_000, "Продукты", split = lines))
        val p = assertNotNull(Purchases.refund(p0, "s", rub(400), today, "r1", "Бытовое"))
        assertEquals(rub(1_200), Purchases.byCategory(p.ops)["Бытовое"])
        // Деньги части: 9 400 + 400 = 9 800.
        assertEquals(rub(9_800), left(p))
    }

    @Test fun renamingCategoryRenamesSplitLines() {
        val lines = listOf(SplitLine("Кафе", rub(2_000)), SplitLine("Бытовое", rub(1_000)))
        val p = base.copy(ops = base.ops + buy("s", Date(2026, 11, 14), 3_000, "Кафе", split = lines))
        val q = CategoryEdits.edit(p, "Кафе", "Рестораны", "cafe", 0xFFF2913F)
        assertEquals(listOf("Рестораны", "Бытовое"), q.ops.first { it.id == "s" }.split.map { it.category })
    }

    // ---------- Трата рядом со сверкой (5А) ----------

    private var seq = 0
    /** Сверка карты: введено 30 700 при расчёте 31 900 — недостача 1 200 («Без категории» сегодня). */
    private fun reconciled(): Profile {
        val d = Reconcile.draft(Engine(base), today, mapOf("Карта" to rub(30_700)))
        val r = Reconcile.resolve(d, ReconAnswers()) { "r${seq++}" }
        return Reconcile.apply(base, today, d.entries.map { it.name }.toSet(), r)
    }

    private fun spend(p: Profile, rub: Long, inBalance: Boolean, id: String = "x") =
        Purchases.addAtRecon(Engine(p), buy(id, today, rub, "Кафе"), inBalance)

    @Test fun alreadyInBalanceTakesOverShortfall() {
        val p1 = reconciled()
        assertEquals(rub(11_200), left(p1))
        // Недостача 1 200 и трата 1 200 «уже в остатке»: траты части те же, 22 500 − (10 100 + 1 200) = 11 200 (а не 10 000); карта 30 700.
        val p = spend(p1, 1_200, true)
        assertEquals(rub(11_200), left(p))
        assertEquals(rub(30_700), bal(p))
    }

    @Test fun afterReconDecreasesBalanceOnce() {
        // Трата 1 200 «после сверки»: недостача остаётся, трата добавляется: 12 400 − 1 200 − 1 200 = 10 000; карта 30 700 − 1 200 = 29 500.
        val p = spend(reconciled(), 1_200, false)
        assertEquals(rub(10_000), left(p))
        assertEquals(rub(29_500), bal(p))
    }

    @Test fun inBalanceAboveShortfallCountsTheRest() {
        // Трата 2 000, недостача 1 200: забирает 1 200, остальные 800 — новая трата: 12 400 − 1 200 − 2 000 + 1 200 = 10 400.
        val p = spend(reconciled(), 2_000, true)
        assertEquals(rub(10_400), left(p))
        assertEquals(rub(30_700), bal(p))
    }

    @Test fun inBalanceWithoutShortfallJustExplains() {
        // Сверка сошлась (недостачи нет): трата 500 считается в части, остаток не меняется: 12 400 − 500 = 11 900; карта 31 900.
        val p = spend(base, 500, true)
        assertEquals(rub(11_900), left(p))
        assertEquals(rub(31_900), bal(p))
        assertEquals(1, p.ops.size - base.ops.size)
    }

    @Test fun editAndDeleteKeepTakeoverInStep() {
        val p1 = reconciled()
        val p = spend(p1, 1_200, true)
        // Правка до 800: забирает 800; 12 400 − 1 200 − 800 + 800 = 11 200.
        val e = Purchases.replace(Engine(p), p.ops.first { it.id == "x" }.copy(amount = -rub(800)))
        assertEquals(rub(800), e.ops.first { it.id == "x~nc" }.amount)
        assertEquals(rub(11_200), left(e))
        assertEquals(p1.ops, Purchases.delete(p, "x").ops)
    }

    @Test fun questionOnlyWhenNotAfterReconDay() {
        assertTrue(Purchases.needsReconQuestion(base, "Карта", today, today))
        assertTrue(Purchases.needsReconQuestion(base, "Карта", today.plusDays(-1), today))
        assertFalse(Purchases.needsReconQuestion(base, "Карта", today.plusDays(1), today))
        assertFalse(Purchases.needsReconQuestion(base.copy(reconciledOn = emptyMap()), "Карта", today, today))
    }

    // ---------- Файл ----------

    @Test fun newFieldsRoundTrip() {
        val lines = listOf(SplitLine("Продукты", rub(2_000)), SplitLine("Бытовое", rub(1_000)))
        val p0 = base.copy(demo = false, ops = base.ops + buy("s", Date(2026, 11, 28), 3_000, "Продукты", split = lines) + purchase)
        val p1 = assertNotNull(Purchases.refund(p0, "b", rub(800), today, "r1"))
        val p = spend(p1, 500, true, "z")
        assertEquals(p, ProfileJson.read(ProfileJson.write(p)))
    }

    @Test fun oldFileReadsWithDefaults() {
        val old = base.copy(demo = false)
        val text = ProfileJson.write(old)
        assertFalse(text.contains("refundOf"))
        assertFalse(text.contains("\"split\""))
        val back = ProfileJson.read(text)
        assertTrue(back.ops.all { it.refundOf.isEmpty() && it.split.isEmpty() })
        assertEquals(old, back)
    }
}
