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

    @Test fun refundCannotBeEarlierThanPurchase() {
        val p0 = base.copy(ops = base.ops + purchase)
        // Покупка 5 ноября: возврат 4 ноября не записывается, 5 ноября и позже — да.
        assertNull(Purchases.refund(p0, "b", rub(800), Date(2026, 11, 4), "r1"))
        assertNotNull(Purchases.refund(p0, "b", rub(800), Date(2026, 11, 5), "r1"))
        assertNotNull(Purchases.refund(p0, "b", rub(800), Date(2026, 11, 20), "r1"))
    }

    @Test fun refundEditIsLimitedByRemainingPlusOwnAmount() {
        // Покупка 2 000, возвраты 800 и 500: осталось вернуть 700.
        val p0 = base.copy(ops = base.ops + purchase)
        val p1 = assertNotNull(Purchases.refund(p0, "b", rub(800), today, "r1"))
        val p = assertNotNull(Purchases.refund(p1, "b", rub(500), today, "r2"))
        assertEquals(rub(700), Purchases.remaining(p, "b"))
        val r1 = p.ops.first { it.id == "r1" }
        // Первый возврат можно увеличить до 800 + 700 = 1 500, но не больше.
        assertNotNull(Purchases.replace(Engine(p), r1.copy(amount = rub(1_500))))
        assertNull(Purchases.replace(Engine(p), r1.copy(amount = rub(1_501))))
        assertEquals("Можно вернуть не больше ${fmtRub(rub(1_500))} ₽", Purchases.editError(p, r1.copy(amount = rub(1_501))))
        // Уменьшить можно всегда; без правки сумма та же.
        assertNotNull(Purchases.replace(Engine(p), r1.copy(amount = rub(100))))
        assertNotNull(Purchases.replace(Engine(p), r1))
        // Дату возврата раньше покупки поставить нельзя.
        assertNull(Purchases.replace(Engine(p), r1.copy(date = Date(2026, 11, 4))))
    }

    @Test fun purchaseCannotBeLowerThanRefunds() {
        val p0 = base.copy(ops = base.ops + purchase)
        val p1 = assertNotNull(Purchases.refund(p0, "b", rub(800), today, "r1"))
        val p = assertNotNull(Purchases.refund(p1, "b", rub(500), today, "r2"))
        val b = p.ops.first { it.id == "b" }
        // Возвращено 1 300: покупка не меньше 1 300.
        assertNull(Purchases.replace(Engine(p), b.copy(amount = -rub(1_299))))
        assertNotNull(Purchases.replace(Engine(p), b.copy(amount = -rub(1_300))))
        assertEquals(0L, Purchases.remaining(assertNotNull(Purchases.replace(Engine(p), b.copy(amount = -rub(1_300)))), "b"))
        // Покупку нельзя сдвинуть позже возврата (возвраты сегодня, 18 ноября).
        assertNull(Purchases.replace(Engine(p), b.copy(date = Date(2026, 11, 19))))
        assertNotNull(Purchases.replace(Engine(p), b.copy(date = Date(2026, 11, 18))))
    }

    @Test fun splitEditNeedsMatchingSum() {
        val lines = listOf(SplitLine("Продукты", rub(2_000)), SplitLine("Бытовое", rub(1_000)))
        val p = base.copy(ops = base.ops + buy("s", Date(2026, 11, 14), 3_000, "Продукты", split = lines))
        val s = p.ops.first { it.id == "s" }
        // Сумму чека поменяли, строки нет: правка не проходит. Строки сошлись — проходит.
        assertNull(Purchases.replace(Engine(p), s.copy(amount = -rub(3_500))))
        val fixed = listOf(SplitLine("Продукты", rub(2_500)), SplitLine("Бытовое", rub(1_000)))
        val q = assertNotNull(Purchases.replace(Engine(p), s.copy(amount = -rub(3_500), split = fixed)))
        assertEquals(rub(8_900), left(q))
        assertEquals(rub(3_500), q.ops.first { it.id == "s" }.split.sumOf { it.amount })
    }

    // ---------- Радар ----------

    private fun cash(p: Profile, day: Date) = Radar.cash(Engine(p), today).first { it.date == day }.own

    @Test fun radarTakesFuturePurchaseOnItsDay() {
        // Покупка 3 000 28 ноября: деньги части 25–30 уменьшены (9 000 → 6 000), то есть на жизнь по дням 1 000 вместо 1 500.
        // 27 ноября (3 дня части): на 3 × 500 = 1 500 больше, чем без покупки. 28 ноября: 4 × 500 − 3 000 = −1 000.
        // 30 ноября: 6 × 500 − 3 000 = 0, то есть потоки сходятся; без вычитания покупки радар на 3 000 оптимистичнее.
        val p = base.copy(ops = base.ops + buy("f", Date(2026, 11, 28), 3_000))
        assertEquals(cash(base, Date(2026, 11, 27)) + rub(1_500), cash(p, Date(2026, 11, 27)))
        assertEquals(cash(base, Date(2026, 11, 28)) - rub(1_000), cash(p, Date(2026, 11, 28)))
        assertEquals(cash(base, Date(2026, 11, 30)), cash(p, Date(2026, 11, 30)))
        // Счёт «Карта»: только сама покупка 3 000. Было −1 000: деньги на жизнь списывались с первого счёта;
        // теперь они к счетам не привязаны (замечание Виталия 14.11.2026, тим-лид).
        val d = Radar.cash(Engine(p), today).first { it.date == Date(2026, 11, 28) }
        assertEquals(Radar.cash(Engine(base), today).first { it.date == Date(2026, 11, 28) }.byAccount.getValue("Карта") - rub(3_000), d.byAccount.getValue("Карта"))
    }

    @Test fun radarAddsFutureRefundOnItsDay() {
        // Покупка 5 ноября 2 000, возврат 800 на 25 ноября: деньги части не меняются (возврат в будущем), на счёт 800 приходят 25-го.
        val p0 = base.copy(ops = base.ops + purchase)
        val p = assertNotNull(Purchases.refund(p0, "b", rub(800), Date(2026, 11, 25), "r1"))
        assertEquals(cash(p0, Date(2026, 11, 24)), cash(p, Date(2026, 11, 24)))
        assertEquals(cash(p0, Date(2026, 11, 25)) + rub(800), cash(p, Date(2026, 11, 25)))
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

    @Test fun refundOfSplitReceiptNeverMakesCategoryNegative() {
        // Чек 3 000: Продукты 2 000, Бытовое 1 000. Возврат 2 500 с категорией чека (Продукты): из Продуктов не больше 2 000,
        // остальные 500 — из Бытового. Продукты 14 420 + 2 000 − 2 000 = 14 420, Бытовое 600 + 1 000 − 500 = 1 100.
        val lines = listOf(SplitLine("Продукты", rub(2_000)), SplitLine("Бытовое", rub(1_000)))
        val p0 = base.copy(ops = base.ops + buy("s", Date(2026, 11, 14), 3_000, "Продукты", split = lines))
        val p = assertNotNull(Purchases.refund(p0, "s", rub(2_500), today, "r1"))
        val by = Purchases.byCategory(p.ops)
        assertEquals(rub(14_420), by["Продукты"])
        assertEquals(rub(1_100), by["Бытовое"])
        // Возврат с категорией, которой нет в чеке, делится по строкам пропорционально: 900 по 2 000 : 1 000 = 600 и 300.
        // Продукты 14 420 + 2 000 − 600 = 15 820, Бытовое 600 + 1 000 − 300 = 1 300, «Кафе» не меняется (1 300 + 980 + 860 = 3 140).
        val q = assertNotNull(Purchases.refund(p0, "s", rub(900), today, "r2", "Кафе"))
        val by2 = Purchases.byCategory(q.ops)
        assertEquals(rub(15_820), by2["Продукты"])
        assertEquals(rub(1_300), by2["Бытовое"])
        assertEquals(Purchases.byCategory(p0.ops)["Кафе"], by2["Кафе"])
        assertTrue(by2.values.all { it >= 0L })
        // Возврат 1 ₽ на три равные строки: 34, 33, 33 копейки, сумма сохраняется (чек 300 − 100 = 200).
        val l3 = listOf(SplitLine("А", 100), SplitLine("Б", 100), SplitLine("В", 100))
        val r3 = Op("rr", Date(2026, 11, 14), 100, "Карта", "Г", "Возврат", refundOf = "t")
        val by3 = Purchases.byCategory(listOf(Op("t", Date(2026, 11, 14), -300, "Карта", "А", "А", split = l3), r3))
        assertEquals(listOf(66L, 67L, 67L), listOf("А", "Б", "В").map { by3.getValue(it) })
        assertEquals(200L, by3.values.sum())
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
        val e = assertNotNull(Purchases.replace(Engine(p), p.ops.first { it.id == "x" }.copy(amount = -rub(800))))
        assertEquals(rub(800), e.ops.first { it.id == "x~nc" }.amount)
        assertEquals(rub(11_200), left(e))
        assertEquals(p1.ops, Purchases.delete(p, "x").ops)
    }

    @Test fun spendBeforeReconDayTakesShortfallOfAnotherPart() {
        // Сверка 18 ноября: недостача 1 200 в части 10–24. Трата 8 ноября (часть 1–9) на 1 200 «уже в остатке» забирает эту
        // недостачу в её части: плюс 1 200 «Без категории» 18 ноября. Часть 1–9: 13 500 + 1 200 = 14 700, перерасход 1 200 уходит
        // в часть 10–24: 22 500 − 1 200 − (10 100 + 1 200 − 1 200) = 11 200, как и до траты (без двойного учёта); карта 30 700.
        val p1 = reconciled()
        val p = Purchases.addAtRecon(Engine(p1), buy("e", Date(2026, 11, 8), 1_200, "Кафе"), true)
        val t = p.ops.first { it.id == "e~nc" }
        assertEquals(Date(2026, 11, 18), t.date)
        assertEquals(rub(1_200), t.amount)
        assertEquals(rub(14_700), now(p).spent[0])
        assertEquals(rub(11_200), left(p))
        assertEquals(rub(30_700), bal(p))
        // Удаление и правка идут вместе с забранной недостачей.
        assertEquals(p1.ops, Purchases.delete(p, "e").ops)
        val e = assertNotNull(Purchases.replace(Engine(p), p.ops.first { it.id == "e" }.copy(amount = -rub(700))))
        assertEquals(rub(700), e.ops.first { it.id == "e~nc" }.amount)
        assertEquals(Date(2026, 11, 18), e.ops.first { it.id == "e~nc" }.date)
    }

    @Test fun spendAfterEarlierShortfallDoesNotTakeIt() {
        // Недостача 500 записана 10 ноября (более ранняя сверка), позже сверок не было. Трата 12 ноября «уже в остатке» её не забирает:
        // обычная трата 800. Часть 10–24: 22 500 − (10 100 + 500 + 800) = 11 100; карта 31 900 − 500 = 31 400.
        val short = Op("rc", Date(2026, 11, 10), -rub(500), "Карта", OpCat.NONE, Reconcile.NOTE)
        val p0 = base.copy(ops = base.ops + short)
        val p = Purchases.addAtRecon(Engine(p0), buy("x", Date(2026, 11, 12), 800, "Кафе"), true)
        assertTrue(p.ops.none { it.id.endsWith(Purchases.TAKEOVER) })
        assertEquals(rub(11_100), left(p))
        assertEquals(rub(31_400), bal(p))
        // А трата 9 ноября (до этой сверки) её забирает: 500 из 800.
        val q = Purchases.addAtRecon(Engine(p0), buy("y", Date(2026, 11, 9), 800, "Кафе"), true)
        assertEquals(rub(500), q.ops.first { it.id == "y~nc" }.amount)
        assertEquals(Date(2026, 11, 10), q.ops.first { it.id == "y~nc" }.date)
    }

    private fun shortPiece(id: String, day: Date, rub: Long, reconOn: Date?) = Op(id, day, -rub(rub), "Карта", OpCat.NONE, Reconcile.NOTE, reconOn = reconOn)

    @Test fun spendTakesAllPiecesOfOneRecon() {
        // Сверка 18 ноября разнесла недостачу 1 200 на куски: 500 в части 1–9 (9 ноября) и 700 в части 10–24 (18 ноября).
        // Трата 12 ноября (часть 10–24) на 1 000 «уже в остатке»: сначала кусок своей части 700 (18.11), затем остальные: 300 из 500 (9.11).
        // До траты: часть 1–9 потрачено 13 500 + 500 = 14 000, часть 10–24: 10 100 + 700 = 10 800; осталось 22 500 − 10 800 − 500 (перерасход) = 11 200.
        // После: часть 1–9 13 500 + 500 − 300 = 13 700, часть 10–24: 10 100 + 700 + 1 000 − 700 = 11 100; осталось 22 500 − 11 100 − 200 = 11 200.
        // Недостача 1 200 и трата 1 000: «Без категории» 1 200 − 1 000 = 200, Кафе +1 000, двойного учёта нет; карта 31 900 − 1 200 = 30 700.
        val recon = Date(2026, 11, 18)
        val p0 = base.copy(ops = base.ops + shortPiece("s1", Date(2026, 11, 9), 500, recon) + shortPiece("s2", recon, 700, recon))
        assertEquals(rub(11_200), left(p0))
        val p = Purchases.addAtRecon(Engine(p0), buy("e", Date(2026, 11, 12), 1_000, "Кафе"), true)
        assertEquals(listOf(rub(700), rub(300)), listOf("e~nc", "e~2~nc").map { id -> p.ops.first { it.id == id }.amount })
        assertEquals(listOf(recon, Date(2026, 11, 9)), listOf("e~nc", "e~2~nc").map { id -> p.ops.first { it.id == id }.date })
        assertEquals(rub(13_700), now(p).spent[0])
        assertEquals(rub(11_100), now(p).spent[1])
        assertEquals(rub(11_200), left(p))
        assertEquals(rub(30_700), bal(p))
        assertEquals(rub(200), Purchases.byCategory(p.ops)[OpCat.NONE])
        // Правка до 800: забирает 700 и 100; удаление возвращает всё как было.
        val e = assertNotNull(Purchases.replace(Engine(p), p.ops.first { it.id == "e" }.copy(amount = -rub(800))))
        assertEquals(listOf(rub(700), rub(100)), listOf("e~nc", "e~2~nc").map { id -> e.ops.first { it.id == id }.amount })
        assertEquals(p0.ops, Purchases.delete(p, "e").ops)
    }

    @Test fun spendDoesNotGoToLaterReconWhenFirstIsUsedUp() {
        // Сверка А 10 ноября: недостача 500 (часть 10–24). Сверка Б 18 ноября: недостача 700 (часть 10–24).
        // Трата a 9 ноября на 800 «уже в остатке» забирает 500 сверки А; трата b 9 ноября на 400 «уже в остатке»: куски А исчерпаны,
        // сверка Б не трогается, b обычная трата.
        // Часть 1–9: 13 500 + 800 + 400 = 14 700 (перерасход 1 200). Часть 10–24: 10 100 + 500 + 700 − 500 (забрано a) = 10 800.
        // Осталось 22 500 − 10 800 − 1 200 = 10 500 (если бы b забрала 400 у Б, было бы 10 900).
        val p0 = base.copy(ops = base.ops + shortPiece("sa", Date(2026, 11, 10), 500, Date(2026, 11, 10)) + shortPiece("sb", today, 700, today))
        val p1 = Purchases.addAtRecon(Engine(p0), buy("a", Date(2026, 11, 9), 800, "Кафе"), true)
        assertEquals(rub(500), p1.ops.first { it.id == "a~nc" }.amount)
        assertEquals(Date(2026, 11, 10), p1.ops.first { it.id == "a~nc" }.date)
        val p = Purchases.addAtRecon(Engine(p1), buy("b", Date(2026, 11, 9), 400, "Кафе"), true)
        assertTrue(p.ops.none { it.id.startsWith("b~") })
        assertEquals(1, p.ops.count { it.id.endsWith(Purchases.TAKEOVER) })
        assertEquals(rub(10_500), left(p))
    }

    @Test fun reconWritesItsDayIntoShortfallAndSurplus() {
        // Недостача (карта 30 700 при расчёте 31 900) и лишние деньги (31 900 + 500): у записей сверки день сверки.
        val p1 = reconciled()
        assertEquals(listOf(today), p1.ops.filter { it.note == Reconcile.NOTE }.map { it.reconOn })
        val d = Reconcile.draft(Engine(base), today, mapOf("Карта" to rub(32_400)))
        val r = Reconcile.resolve(d, ReconAnswers()) { "q${seq++}" }
        assertTrue(r.ops.isNotEmpty() && r.ops.all { it.reconOn == today })
    }

    @Test fun twoSpendsShareOneShortfall() {
        // Недостача 1 200: первая трата 1 000 забирает 1 000, вторая 500 — только оставшиеся 200.
        val p1 = spend(reconciled(), 1_000, true, "a")
        val p = spend(p1, 500, true, "b")
        assertEquals(rub(1_000), p.ops.first { it.id == "a~nc" }.amount)
        assertEquals(rub(200), p.ops.first { it.id == "b~nc" }.amount)
        // Часть 10–24: 22 500 − (10 100 + 1 200 − 1 200 + 1 000 + 500 − 0) = 10 900: после обеих трат недостача целиком объяснена.
        assertEquals(rub(10_900), left(p))
    }

    @Test fun byCategorySubtractsTakenShortfall() {
        // Недостача 1 200 «Без категории» и трата «Кафе» 1 200 «уже в остатке»: «Без категории» 1 200 − 1 200 = 0, не удваивается.
        // Кафе: 1 300 + 980 + 860 + 1 200 = 4 340.
        val by = Purchases.byCategory(spend(reconciled(), 1_200, true).ops)
        assertEquals(0L, by[OpCat.NONE])
        assertEquals(rub(4_340), by["Кафе"])
        // Без траты «уже в остатке» недостача остаётся в «Без категории».
        assertEquals(rub(1_200), Purchases.byCategory(reconciled().ops)[OpCat.NONE])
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

    @Test fun reconOnRoundTripAndDefaultNotWritten() {
        val withDay = base.copy(demo = false, ops = base.ops + shortPiece("k", Date(2026, 11, 9), 500, today))
        val text = ProfileJson.write(withDay)
        assertTrue(text.contains("reconOn"))
        assertEquals(withDay, ProfileJson.read(text))
        assertEquals(today, ProfileJson.read(text).ops.first { it.id == "k" }.reconOn)
        // Без дня сверки поле не пишется, старый файл читается с null.
        val plain = base.copy(demo = false, ops = base.ops + shortPiece("k", Date(2026, 11, 9), 500, null))
        val t2 = ProfileJson.write(plain)
        assertFalse(t2.contains("reconOn"))
        assertNull(ProfileJson.read(t2).ops.first { it.id == "k" }.reconOn)
        assertEquals(plain, ProfileJson.read(t2))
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
