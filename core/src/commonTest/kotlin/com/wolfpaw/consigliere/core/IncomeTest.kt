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

    /** Доход — одна запись «Доход» (как в приложении). */
    private fun income(p: Profile, acc: String, amount: Kop, day: Date = today) =
        p.copy(ops = p.ops + Op("inc${seq++}", day, amount, acc, OpCat.INCOME, "Подарок"))

    /** Сколько всего денег на жизнь до узкого месяца: остаток ноября (выделено − потрачено) + декабрь + январь. */
    private fun room(p: Profile, day: Date = today): Kop {
        val e = Engine(p)
        val nov = e.now(day)
        return nov.parts.sumOf { it.allotted } - nov.spent.sum() + e.now(day, YearMonth(2026, 12)).monthLife + e.now(day, YearMonth(2027, 1)).monthLife
    }

    private fun bal(p: Profile, name: String, day: Date = today) = Engine(p).balances(day).first { it.name == name }.balance

    // ---------- 1. Доход на свой счёт ----------

    @Test fun incomeWithoutNoCategoryGoesForward() {
        // Доход 500 на Карту, «Без категории» в части нет: вся сумма идёт вперёд.
        val p = income(base, "Карта", rub(500))
        assertEquals(base.ops.size + 1, p.ops.size)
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
        // В части 10–24 «Без категории» 1 000 (осталось 11 400). Доход 1 500: 1 000 возвращаются в часть, 500 идут вперёд.
        val before = base.copy(ops = base.ops + nc)
        assertEquals(rub(11_400), Engine(before).now(today).partLeft(1))
        val p = income(before, "Карта", rub(1_500))
        // Потрачено 10 100 + 1 000 − 1 000 = 10 100: осталось 12 400; остальные 500 — по дням, как выше.
        val now = Engine(p).now(today)
        assertEquals(rub(12_400), now.partLeft(1))
        assertEquals(listOf(rub(44), rub(228), rub(228)), now.moved.map { it.delta })
        // Всего на жизнь: +1 000 в части и +500 вперёд = ровно сумма дохода.
        assertEquals(rub(1_500), room(p) - room(before))
        assertEquals(rub(1_500), bal(p, "Карта") - bal(before, "Карта"))
    }

    @Test fun smallIncomeOnlyReducesNoCategory() {
        // «Без категории» 1 000, доход 600: всё возвращается, вперёд ничего; осталось 11 400 + 600 = 12 000.
        val before = base.copy(ops = base.ops + nc)
        val p = income(before, "Карта", rub(600))
        assertEquals(rub(12_000), Engine(p).now(today).partLeft(1))
        assertTrue(Engine(p).now(today).moved.isEmpty())
        assertEquals(rub(600), room(p) - room(before))
    }

    @Test fun twoIncomesInOnePartShareNoCategory() {
        // «Без категории» 1 000: первый доход 700 возвращает 700, второй 600 возвращает оставшиеся 300 и 300 уходит вперёд.
        val before = base.copy(ops = base.ops + nc)
        val p = income(income(before, "Карта", rub(700), Date(2026, 11, 17)), "Карта", rub(600), Date(2026, 11, 18))
        val now = Engine(p).now(today)
        assertEquals(rub(11_400) + rub(1_000), now.partLeft(1))
        assertEquals(rub(1_300), room(p) - room(before))
    }

    @Test fun sameFunctionAsReconcile() {
        // Тот же случай при сверке (Карта 31 900 → 33 400, «Без категории» 1 000) и записью дохода 1 500 дают одно и то же.
        val before = base.copy(ops = base.ops + nc)
        val d = Reconcile.draft(Engine(before), today, mapOf("Карта" to rub(33_400)))
        val rec = Reconcile.apply(before, today, setOf("Карта"), Reconcile.resolve(d, ReconAnswers(), ids()))
        val inc = income(before, "Карта", rub(1_500))
        val a = Engine(rec).now(today); val b = Engine(inc).now(today)
        assertEquals(a.parts, b.parts)
        assertEquals(a.lifeAdj, b.lifeAdj)
        assertEquals(a.spent, b.spent)
        assertEquals(room(rec), room(inc))
    }

    @Test fun deletingTheIncomeRestoresEverything() {
        val before = base.copy(ops = base.ops + nc)
        val p = income(before, "Карта", rub(1_500))
        val back = p.copy(ops = p.ops.filterNot { it.id.startsWith("inc") })
        assertEquals(before, back)
        val a = Engine(before).now(today); val b = Engine(back).now(today)
        assertEquals(a.parts, b.parts); assertEquals(a.spent, b.spent); assertEquals(a.lifeAdj, b.lifeAdj)
        assertEquals(room(before), room(back))
    }

    @Test fun oldIncomeRecordsCountToo() {
        // Запись «Доход» на счёт для жизни считается независимо от того, когда она записана.
        val p = base.copy(ops = base.ops + Op("old", Date(2026, 11, 12), rub(500), "Карта", "Доход", "Доход"))
        assertEquals(rub(500), room(p) - room(base))
    }

    // ---------- 2. Накопительный счёт, вне плана, будущая дата ----------

    @Test fun incomeToSavingsIsCapitalGrowth() {
        val p = income(base, "Вклад", rub(5_000))
        assertEquals(rub(45_120), bal(p, "Вклад"))
        // Деньги на жизнь и свои деньги не меняются.
        assertEquals(room(base), room(p))
        assertEquals(Engine(base).now(today).partLeft(1), Engine(p).now(today).partLeft(1))
        assertEquals(Engine(base).now(today).ownMoney, Engine(p).now(today).ownMoney)
        assertEquals(Engine(base).now(today).savings + rub(5_000), Engine(p).now(today).savings)
    }

    @Test fun incomeBeforePlanDoesNotChangeLife() {
        // 20 октября: плана ещё нет, части нет.
        assertEquals(room(base), room(income(base, "Карта", rub(500), Date(2026, 10, 20))))
    }

    @Test fun futureIncomeActsOnItsDate() {
        // Доход 500 с датой 25 ноября: 18-го ничего не меняется, 25-го деньги на жизнь выросли ровно на 500.
        val p = income(base, "Карта", rub(500), Date(2026, 11, 25))
        assertEquals(room(base), room(p))
        val d25 = Date(2026, 11, 25)
        assertEquals(rub(500), room(p, d25) - room(base, d25))
    }

    // ---------- 3. Доход, похожий на плановый ----------

    // Подработка 26 042 ₽ по плану 27 ноября; факт 26 500 ₽ 28 ноября (+458). Аванс 25 ноября тоже в 3 днях, но дальше.
    private val on28 = Date(2026, 11, 28)
    private fun planned(p: Profile = base) = Engine(p).incomes(YearMonth(2026, 11)).first { it.ref == "side:side" }
    private fun advance(p: Profile = base) = Engine(p).incomes(YearMonth(2026, 11)).first { it.ref.startsWith("advance:") }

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

    @Test fun matchNeedsAmountWithin30Percent() {
        // Подарок 500 ₽ 25 ноября не похож на аванс 26 622 ₽ и подработку 26 042 ₽: вопроса нет.
        assertNull(Reconcile.matchPlan(Engine(base), "Карта", Date(2026, 11, 25), rub(500)))
        // Граница по подработке 26 042: 30% = 7 812,60. 18 230 (−7 812) ещё похож, 18 200 (−7 842) уже нет.
        assertNotNull(Reconcile.matchPlan(Engine(base), "Карта", on28, rub(18_230)))
        assertNull(Reconcile.matchPlan(Engine(base), "Карта", Date(2026, 11, 27), rub(18_200)))
        // Сверху: 26 042 · 1,3 = 33 854,60: 33 800 похож, 33 900 нет.
        assertNotNull(Reconcile.matchPlan(Engine(base), "Карта", on28, rub(33_800)))
    }

    @Test fun yesExecutesPlannedLineInsteadOfSecondIncome() {
        val m = planned()
        val p = Reconcile.executePlanned(base, m, on28, rub(26_500), "Карта")
        // Одна строка плана: сумма 26 500 и дата 28 ноября; второго дохода нет, записей не добавилось.
        val rows = Engine(p).incomes(YearMonth(2026, 11)).filter { it.ref == "side:side" }
        assertEquals(1, rows.size)
        assertEquals(rub(26_500), rows.single().amount)
        assertEquals(on28, rows.single().date)
        assertEquals(base.ops, p.ops)
        // Доход месяца вырос на разницу 26 500 − 26 042 = 458, а не на 26 500.
        assertEquals(rub(458), Engine(p).plan.first().income - Engine(base).plan.first().income)
        // Деньги на карте на 28 ноября: плановая строка пришла в новую дату на 458 больше, чем по плану.
        assertEquals(rub(458), bal(p, "Карта", on28) - bal(base, "Карта", on28))
        // Строка исполнена: второй раз к ней не привязывается.
        assertNotEquals("side:side", Reconcile.matchPlan(Engine(p), "Карта", on28, rub(26_000))?.ref)
        // Только это повторение: в декабре подработка прежняя.
        assertEquals(rub(26_042), Engine(p).incomes(YearMonth(2026, 12)).first { it.ref == "side:side" }.amount)
    }

    @Test fun yesPutsMoneyOnChosenAccount() {
        // Выбран счёт «Наличные»: плановые 26 042 уходят с Карты, на Наличные пришло 26 500.
        val p = Reconcile.executePlanned(base, planned(), on28, rub(26_500), "Наличные")
        assertEquals(-rub(26_042), bal(p, "Карта", on28) - bal(base, "Карта", on28))
        assertEquals(rub(26_500), bal(p, "Наличные", on28) - bal(base, "Наличные", on28))
    }

    @Test fun yesWithOtherDateKeepsParts() {
        // Аванс «да» 24-го вместо 25-го с той же суммой: части 13 500 / 22 500 / 9 000 не двигаются.
        val adv = advance()
        val p = Reconcile.executePlanned(base, adv, adv.date.plusDays(-1), adv.amount, "Карта")
        val before = Engine(base).now(today).parts
        assertEquals(listOf(rub(13_500), rub(22_500), rub(9_000)), before.map { it.allotted })
        assertEquals(before, Engine(p).now(today).parts)
        assertEquals(adv.date.plusDays(-1), advance(p).date)
        assertEquals(adv.date, advance(p).planDate)
    }

    @Test fun yesCanMoveDateToNextMonth() {
        // Доход 1 декабря вместо 27 ноября: в плане остаётся ноябрьским, на счёте появляется с 1 декабря.
        val p = Reconcile.executePlanned(base, planned(), Date(2026, 12, 1), rub(26_042), "Карта")
        assertEquals(Date(2026, 12, 1), planned(p).date)
        assertEquals(Engine(base).plan.first().income, Engine(p).plan.first().income)
        assertEquals(-rub(26_042), bal(p, "Карта", Date(2026, 11, 30)) - bal(base, "Карта", Date(2026, 11, 30)))
        assertEquals(0L, bal(p, "Карта", Date(2026, 12, 1)) - bal(base, "Карта", Date(2026, 12, 1)))
    }

    @Test fun yesMovedToEarlierMonthIsOnAccountOnce() {
        // Декабрьская подработка (27 декабря, 26 042) пришла 30 ноября: 30 ноября она уже на карте, 1 декабря и 30 декабря не задваивается.
        val dec = Engine(base).incomes(YearMonth(2026, 12)).first { it.ref == "side:side" }
        val p = Reconcile.executePlanned(base, dec, Date(2026, 11, 30), rub(26_042), "Карта")
        for (d in listOf(Date(2026, 11, 30), Date(2026, 12, 1))) assertEquals(rub(26_042), bal(p, "Карта", d) - bal(base, "Карта", d))
        assertEquals(0L, bal(p, "Карта", Date(2026, 12, 30)) - bal(base, "Карта", Date(2026, 12, 30)))
        // Без «да» до 27 декабря деньги ещё не пришли.
        assertEquals(0L, bal(base, "Карта", Date(2026, 11, 30)) - bal(base, "Карта", Date(2026, 11, 29)) - 0L)
    }

    @Test fun legacyReconcileIncomeKeepsOldBehaviour() {
        // Старый файл: «Доход» с пометкой «Разница при сверке» в деньги на жизнь не разносится.
        val old = base.copy(ops = base.ops + Op("old", Date(2026, 11, 12), rub(500), "Карта", "Доход", "Разница при сверке"))
        val a = Engine(base).now(today); val b = Engine(old).now(today)
        assertEquals(a.parts, b.parts); assertEquals(a.spent, b.spent); assertEquals(a.lifeAdj, b.lifeAdj)
        assertEquals(Engine(base).plan, Engine(old).plan)
        assertEquals(room(base), room(old))
    }

    @Test fun revertRestoresPlan() {
        // «Да» и возврат как по плану: данные те же, что были.
        val p = Reconcile.executePlanned(base, planned(), on28, rub(26_500), "Наличные")
        assertTrue(Engine(p).executed(planned(p)))
        val back = Reconcile.revertPlanned(p, planned(p))
        assertEquals(base, back)
        assertEquals(Engine(base).plan, Engine(back).plan)
    }

    @Test fun yesDropsAwaitingMark() {
        val m = planned()
        val p = Reconcile.executePlanned(base.copy(awaiting = setOf(Reconcile.markKey(m))), m, on28, rub(26_500), "Карта")
        assertTrue(p.awaiting.isEmpty())
    }

    @Test fun salaryAndAdvanceOverridesWork() {
        // Правка суммы и даты работает и для аванса: только это повторение, соседние месяцы не меняются.
        val e = Engine(base)
        val adv = advance()
        val p = Reconcile.executePlanned(base, adv, adv.date.plusDays(-1), adv.amount + rub(778), "Карта")
        val e2 = Engine(p)
        assertEquals(adv.amount + rub(778), advance(p).amount)
        assertEquals(e.incomes(YearMonth(2026, 12)), e2.incomes(YearMonth(2026, 12)))
        assertEquals(rub(778), e2.plan.first().income - e.plan.first().income)
    }

    @Test fun vacationRefHasStartDate() {
        val v = Engine(base).incomes(YearMonth(2026, 11)).first { it.ref.startsWith("vacation:") }
        assertEquals("vacation:job:2026-11-23", v.ref)
        // Отметка «ожидается» хранится по-старому: без даты начала.
        assertEquals("vacation:job@${v.date}", Reconcile.markKey(v))
    }

    // ---------- 4. Данные ----------

    @Test fun incomeAccountSurvivesJsonAndAccountEdits() {
        val p = Reconcile.executePlanned(base, planned(), on28, rub(26_500), "Наличные")
        val back = ProfileJson.read(ProfileJson.write(p))
        assertEquals(p, back)
        assertEquals("Наличные", back.incomeAccount.values.single())
        // Переименование счёта меняет и ссылку; закрытие убирает её (деньги по плану идут на основной счёт).
        assertEquals("Кошелёк", AccountEdits.rename(p, "Наличные", "Кошелёк").incomeAccount.values.single())
        assertTrue(AccountEdits.close(p, "Наличные").incomeAccount.isEmpty())
    }
}
