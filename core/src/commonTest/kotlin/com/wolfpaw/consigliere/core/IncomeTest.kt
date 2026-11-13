package com.wolfpaw.consigliere.core

import com.wolfpaw.consigliere.core.store.ProfileJson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Записанный разовый доход (задача №26). Учебный пример, 18 ноября 2026: части 1–9, 10–24, 25–30 с деньгами 13 500,
 * 22 500, 9 000; в части 10–24 потрачено 10 100, осталось 12 400. Узкий месяц — январь 2027, деньги идут по дням
 * на 25–30 ноября (6 дней), декабрь (31) и январь (31): всего 68 дней.
 */
class IncomeTest {
    private val today = Demo.today
    private val base = Demo.profile
    private var seq = 0
    private fun ids(): () -> String = { "i${seq++}" }

    private val nc = Op("nc", Date(2026, 11, 17), -rub(1_000), "Карта", OpCat.NONE, "Разное", inBalance = true)

    private fun income(p: Profile, acc: String, amount: Kop, day: Date = today): Pair<Surplus, Profile> {
        val r = Reconcile.income(Engine(p), acc, day, amount, "Подарок", ids())
        return r to p.copy(ops = p.ops + r.ops)
    }

    /** Сколько всего денег на жизнь до узкого месяца: остаток ноября (выделено − потрачено) + декабрь + январь. */
    private fun room(p: Profile): Kop {
        val e = Engine(p)
        val nov = e.now(today)
        return nov.parts.sumOf { it.allotted } - nov.spent.sum() + e.now(today, YearMonth(2026, 12)).monthLife + e.now(today, YearMonth(2027, 1)).monthLife
    }

    private fun bal(p: Profile, name: String, day: Date = today) = Engine(p).balances(day).first { it.name == name }.balance

    // ---------- 1. Доход на свой счёт ----------

    @Test fun incomeWithoutNoCategoryIsAllLifeIncome() {
        // Доход 500 на Карту, «Без категории» в части нет: вся сумма — доход на жизнь.
        val (r, p) = income(base, "Карта", rub(500))
        assertEquals(listOf(rub(500)), r.ops.map { it.amount })
        assertEquals(OpCat.LIFE_INCOME, r.ops.single().category)
        // Текущая часть не меняется (12 400); 500 делятся по дням: 500·6/68 = 44,1; 500·31/68 = 227,9 (дважды).
        // Целых 44 + 227 + 227 = 498, два рубля остатка — тем, у кого дробная часть больше: 44 · 228 · 228.
        val now = Engine(p).now(today)
        assertEquals(rub(12_400), now.partLeft(1))
        assertEquals(listOf(rub(44), rub(228), rub(228)), now.moved.map { it.delta })
        assertEquals(rub(9_044), now.parts[2].allotted)
        assertEquals(mapOf(YearMonth(2026, 12) to rub(228), YearMonth(2027, 1) to rub(228)), now.lifeAdj)
        // Деньги на жизнь выросли ровно на 500, деньги на счёте — тоже.
        assertEquals(rub(500), room(p) - room(base))
        assertEquals(rub(32_400), bal(p, "Карта"))
    }

    @Test fun incomeFirstReturnsToNoCategory() {
        // В части 10–24 «Без категории» 1 000 (осталось 11 400). Доход 1 500: 1 000 возвращаются, 500 — доход на жизнь.
        val before = base.copy(ops = base.ops + nc)
        assertEquals(rub(11_400), Engine(before).now(today).partLeft(1))
        val (r, p) = income(before, "Карта", rub(1_500))
        assertEquals(listOf(rub(1_000), rub(500)), r.ops.map { it.amount })
        assertEquals(listOf(OpCat.NONE, OpCat.LIFE_INCOME), r.ops.map { it.category })
        assertEquals(rub(1_000), r.back)
        assertEquals(rub(500), r.income)
        // Потрачено 10 100 + 1 000 − 1 000 = 10 100: осталось 12 400; остальные 500 — по дням, как выше.
        val now = Engine(p).now(today)
        assertEquals(rub(12_400), now.partLeft(1))
        assertEquals(listOf(rub(44), rub(228), rub(228)), now.moved.map { it.delta })
        // Всего на жизнь: +1 000 в части и +500 вперёд = ровно сумма дохода.
        assertEquals(rub(1_500), room(p) - room(before))
        assertEquals(rub(1_500) + rub(31_900) - rub(1_000), bal(p, "Карта") - bal(before, "Карта") + rub(31_900) - rub(1_000))
    }

    @Test fun smallIncomeOnlyReducesNoCategory() {
        // «Без категории» 1 000, доход 600: всё возвращается, дохода на жизнь нет; осталось 11 400 + 600 = 12 000.
        val before = base.copy(ops = base.ops + nc)
        val (r, p) = income(before, "Карта", rub(600))
        assertEquals(listOf(OpCat.NONE), r.ops.map { it.category })
        assertEquals(rub(12_000), Engine(p).now(today).partLeft(1))
        assertTrue(Engine(p).now(today).moved.isEmpty())
        assertEquals(rub(600), room(p) - room(before))
    }

    @Test fun sameFunctionAsReconcile() {
        // Тот же случай при сверке (Карта 31 900 → 33 400, «Без категории» 1 000) и записью дохода 1 500 дают одно и то же.
        val before = base.copy(ops = base.ops + nc)
        val d = Reconcile.draft(Engine(before), today, mapOf("Карта" to rub(33_400)))
        val rec = Reconcile.apply(before, today, setOf("Карта"), Reconcile.resolve(d, ReconAnswers(), ids()))
        val (_, inc) = income(before, "Карта", rub(1_500))
        val a = Engine(rec).now(today); val b = Engine(inc).now(today)
        assertEquals(a.parts, b.parts)
        assertEquals(a.lifeAdj, b.lifeAdj)
        assertEquals(a.spent, b.spent)
        assertEquals(room(rec), room(inc))
    }

    // ---------- 2. Накопительный счёт и вне плана ----------

    @Test fun incomeToSavingsIsCapitalGrowth() {
        val (r, p) = income(base, "Вклад", rub(5_000))
        assertEquals(listOf(OpCat.INCOME), r.ops.map { it.category })
        assertEquals(rub(45_120), bal(p, "Вклад"))
        // Деньги на жизнь и свои деньги не меняются.
        assertEquals(room(base), room(p))
        assertEquals(Engine(base).now(today).partLeft(1), Engine(p).now(today).partLeft(1))
        assertEquals(Engine(base).now(today).ownMoney, Engine(p).now(today).ownMoney)
        assertEquals(Engine(base).now(today).savings + rub(5_000), Engine(p).now(today).savings)
    }

    @Test fun incomeBeforePlanDoesNotChangeLife() {
        // 20 октября: плана ещё нет, части нет, обычная запись «Доход».
        val (r, p) = income(base, "Карта", rub(500), Date(2026, 10, 20))
        assertEquals(listOf(OpCat.INCOME), r.ops.map { it.category })
        assertEquals(room(base), room(p))
    }

    // ---------- 3. Доход, похожий на плановый ----------

    // Подработка 26 042 ₽ по плану 27 ноября; факт 26 500 ₽ 28 ноября (+458). Аванс 25 ноября тоже в 3 днях, но дальше.
    private val on28 = Date(2026, 11, 28)
    private fun planned(p: Profile = base) = Engine(p).incomes(YearMonth(2026, 11)).first { it.ref == "side:side" }

    @Test fun matchFindsNearestPlannedIncome() {
        val m = Reconcile.matchPlan(Engine(base), "Карта", on28, rub(26_500))
        assertNotNull(m)
        assertEquals("side:side", m.ref)
        assertEquals(rub(26_042), m.amount)
        assertEquals(Date(2026, 11, 27), m.date)
        // Дальше 3 дней — не похож; накопления — не похож.
        assertNull(Reconcile.matchPlan(Engine(base), "Карта", Date(2026, 12, 20), rub(26_500)))
        assertNull(Reconcile.matchPlan(Engine(base), "Вклад", on28, rub(26_500)))
    }

    @Test fun yesExecutesPlannedLineInsteadOfSecondIncome() {
        val m = planned()
        val p = Reconcile.executePlanned(base, m, on28, rub(26_500))
        // Одна строка плана: сумма 26 500 и дата 28 ноября; второго дохода нет, записей не добавилось.
        val rows = Engine(p).incomes(YearMonth(2026, 11)).filter { it.ref == "side:side" }
        assertEquals(1, rows.size)
        assertEquals(rub(26_500), rows.single().amount)
        assertEquals(on28, rows.single().date)
        assertEquals(base.ops, p.ops)
        // Доход месяца вырос на разницу 26 500 − 26 042 = 458, а не на 26 500.
        assertEquals(rub(458), Engine(p).plan.first().income - Engine(base).plan.first().income)
        // Деньги на карте на 28 ноября: плановая строка пришла в свою (новую) дату на 458 больше, чем по плану.
        assertEquals(rub(458), bal(p, "Карта", on28) - bal(base, "Карта", on28))
        // Строка исполнена: второй раз к ней не привязывается.
        assertNotEquals("side:side", Reconcile.matchPlan(Engine(p), "Карта", on28, rub(100))?.ref)
        // Только это повторение: в декабре подработка прежняя.
        assertEquals(rub(26_042), Engine(p).incomes(YearMonth(2026, 12)).first { it.ref == "side:side" }.amount)
    }

    @Test fun noAddsSeparateIncomeAndKeepsPlan() {
        // «Нет, это отдельный доход»: плановая строка остаётся, доход 26 500 идёт на жизнь, как обычный.
        val (r, p) = income(base, "Карта", rub(26_500), on28)
        assertEquals(planned(base), planned(p))
        assertEquals(listOf(OpCat.LIFE_INCOME), r.ops.map { it.category })
        assertEquals(rub(26_500), bal(p, "Карта", on28) - bal(base, "Карта", on28))
    }

    @Test fun plannedLineDateStaysInItsMonth() {
        // Дата факта в другом месяце прижимается к границе месяца плановой выплаты (27 ноября).
        val p = Reconcile.executePlanned(base, planned(), Date(2026, 12, 1), rub(26_042))
        assertEquals(Date(2026, 11, 30), planned(p).date)
    }

    @Test fun salaryAndAdvanceOverridesWork() {
        // Правка суммы и даты работает и для аванса: только это повторение, соседние месяцы не меняются.
        val e = Engine(base)
        val adv = e.incomes(YearMonth(2026, 11)).first { it.ref.startsWith("advance:") }
        val p = Reconcile.executePlanned(base, adv, adv.date.plusDays(-1), adv.amount + rub(778))
        val e2 = Engine(p)
        val got = e2.incomes(YearMonth(2026, 11)).first { it.ref == adv.ref }
        assertEquals(adv.amount + rub(778), got.amount)
        assertEquals(adv.date.plusDays(-1), got.date)
        assertEquals(e.incomes(YearMonth(2026, 12)), e2.incomes(YearMonth(2026, 12)))
        assertEquals(rub(778), e2.plan.first().income - e.plan.first().income)
    }

    // ---------- 4. Данные ----------

    @Test fun overridesAndOpsSurviveJson() {
        val p = Reconcile.executePlanned(base, planned(), on28, rub(26_500))
        val (_, q) = income(p, "Карта", rub(1_500))
        val back = ProfileJson.read(ProfileJson.write(q))
        assertEquals(q.overrides, back.overrides)
        assertEquals(q.ops, back.ops)
    }
}
