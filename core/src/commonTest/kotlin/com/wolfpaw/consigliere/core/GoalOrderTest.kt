package com.wolfpaw.consigliere.core

import com.wolfpaw.consigliere.core.store.ProfileJson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * Задача №40: цели по порядку (подушка, досрочка, накопления), режимы «Держать на жизнь» и «На цели в месяц».
 * Учебный профиль: доход 100 000 каждого 5-го (чистыми), кредит «К» 200 000 под 0% с платежом 10 000 (25-го), «Карта» и «Подушка» с нулём,
 * подушка 60 000. Проценты нулевые, чтобы числа считались в уме. Старт январь 2027.
 */
class GoalOrderTest {
    private val jan = YearMonth(2027, 1)
    private fun ym(y: Int, m: Int) = YearMonth(y, m)
    private val base = Profile(
        demo = false, startMonth = jan, reserveStart = 0,
        accounts = listOf(Account("Карта", Account.Kind.OWN, 0), Account("Подушка", Account.Kind.SAVINGS, 0), Account("Вклад", Account.Kind.SAVINGS, 0)),
        balancesAt = jan.first,
        recurring = listOf(Recurring("pay", "Доход", RecKind.INCOME, rub(100_000), Date(2027, 1, 5))),
        loans = listOf(Loan("К", rub(200_000), 0, rub(10_000))),
        cushionAccount = "Подушка", cushionTarget = rub(60_000),
    )
    private val life = base.copy(goalOrder = listOf(GoalKey.CUSHION, GoalKey.PREPAY), allocMode = AllocMode.LIFE, lifeTarget = rub(50_000))
    private fun Engine.share(m: YearMonth, key: String) = allocOf(m)?.of(key) ?: 0L
    private fun Engine.lifeOf(m: YearMonth) = plan.first { it.ym == m }.life

    @Test fun lifeModeCushionThenPrepay() {
        val e = Engine(life)
        // Январь: доход 100 000 − платёж 10 000 − на жизнь 50 000 = 40 000 свободных. Все в подушку (нужно 60 000): 40 000.
        assertEquals(rub(40_000), e.allocOf(jan)!!.budget)
        assertEquals(rub(40_000), e.share(jan, GoalKey.CUSHION))
        assertEquals(0, e.share(jan, GoalKey.PREPAY))
        // Февраль: подушке нужно ещё 20 000 (набрана), остальные 20 000 идут в досрочку.
        assertEquals(rub(20_000), e.share(ym(2027, 2), GoalKey.CUSHION))
        assertEquals(rub(20_000), e.share(ym(2027, 2), GoalKey.PREPAY))
        // Март, апрель, май: все 40 000 в досрочку.
        for (m in 3..5) assertEquals(rub(40_000), e.share(ym(2027, m), GoalKey.PREPAY))
        // Долг К после платежа и досрочки: 200 − 10 = 190; 190 − 10 − 20 = 160; 160 − 10 − 40 = 110; 60; 10; июнь: платёж 10 000 закрывает.
        assertEquals(listOf(190_000L, 160_000L, 110_000L, 60_000L, 10_000L, 0L).map { rub(it) }, e.loanMonths.take(6).map { it.balances[0] })
        // Даты закрытия: подушка в феврале, досрочка (все кредиты) в июне 2027. В июне свободные 40 000 некуда идти: остаются на жизнь.
        assertEquals(ym(2027, 2), e.goalCloses(GoalKey.CUSHION))
        assertEquals(ym(2027, 6), e.goalCloses(GoalKey.PREPAY))
        assertEquals(rub(40_000), e.allocOf(ym(2027, 6))!!.left)
        // На жизнь ровно 50 000 январь – май (узкий месяц май); июнь 100 000 − 10 000 = 90 000; потом платежа нет: 100 000.
        assertEquals(List(5) { rub(50_000) } + listOf(rub(90_000)) + List(18) { rub(100_000) }, e.plan.map { it.life })
        // Резерв нигде не в минусе, деньги на цели в плане — «обязательное»: январь 10 000 + 40 000.
        assertTrue(e.plan.all { it.reserveEnd >= 0 })
        assertEquals(rub(50_000), e.plan.first().fixed)
    }

    @Test fun cushionFlowGoesToItsAccount() {
        val e = Engine(life)
        val f = e.fixed(jan).first { it.ref == GoalKey.CUSHION }
        assertEquals(rub(40_000), f.amount)
        assertEquals(Flow.Kind.GOAL, f.kind)
        assertEquals(jan.day(10), f.date)
        // Со счёта «Карта» на счёт «Подушка».
        assertEquals(listOf("Карта" to -rub(40_000), "Подушка" to rub(40_000)), e.moves(f))
        // Накопления на конец января 40 000, февраля и дальше 60 000: подушка набрана.
        val today = Date(2027, 1, 1)
        val acc = e.balances(today)
        assertEquals(rub(40_000), e.savings(acc, today, jan, jan)["Подушка"])
        assertEquals(rub(60_000), e.savings(acc, today, jan, ym(2027, 2))["Подушка"])
        assertEquals(rub(60_000), e.savings(acc, today, jan, ym(2027, 5))["Подушка"])
    }

    @Test fun lifeModeShortageCutsLifeAndGoals() {
        // На жизнь хотим 95 000, свободно после платежа 90 000: не хватает 5 000, цели 0, на жизнь 90 000 (лесенка).
        val e = Engine(life.copy(lifeTarget = rub(95_000)))
        for (a in e.allocation.take(12)) {
            assertEquals(0, a.budget)
            assertEquals(rub(5_000), a.shortage)
            assertTrue(a.shares.isEmpty())
        }
        // Кредит платится 20 месяцев (200 000 / 10 000); с 21-го платежа нет, на жизнь 95 000 как хотели.
        assertEquals(List(20) { rub(90_000) } + List(4) { rub(95_000) }, e.plan.map { it.life })
        // Досрочки нет, кредит идёт по графику: через 12 платежей 200 000 − 120 000 = 80 000.
        assertEquals(rub(80_000), e.loanMonths[11].balances[0])
        assertEquals(0, e.fixed(jan).filter { it.kind == Flow.Kind.GOAL || it.kind == Flow.Kind.PREPAY }.sumOf { it.amount })
    }

    private val big = Recurring("big", "Ремонт", RecKind.SPEND, rub(60_000), Date(2027, 3, 12), until = Date(2027, 3, 12))

    @Test fun lifeModeKeepsMoneyForNarrowMonth() {
        // Пример проверяющего: доход 100 000, платёж 10 000, на жизнь 50 000, в марте разовая трата 60 000. Подушка 60 000, потом досрочка.
        // Свободно после N: январь 40 000, февраль 40 000, март 100 − 10 − 60 − 50 = −20 000 (покрывается из отложенного).
        // Цели берут только сверх отложенного: 80 000 − 20 000 = 60 000, ровными взносами до узкого месяца: январь и февраль по 30 000.
        val e = Engine(life.copy(recurring = life.recurring + big))
        assertEquals(rub(30_000), e.allocOf(jan)!!.budget)
        assertEquals(rub(30_000), e.share(jan, GoalKey.CUSHION))
        assertEquals(rub(30_000), e.share(ym(2027, 2), GoalKey.CUSHION))
        assertEquals(ym(2027, 2), e.goalCloses(GoalKey.CUSHION))
        // Март: денег сверх N нет, целям 0; N держится за счёт отложенного, нехватки нет.
        val mar = e.allocOf(ym(2027, 3))!!
        assertEquals(0, mar.budget)
        assertEquals(0, mar.shortage)
        // На жизнь ровно 50 000 каждый месяц январь – июнь (резерв в марте ровно 0), в июле освободилось 30 000 (кредит закрыт), дальше 100 000.
        assertEquals(List(6) { rub(50_000) } + listOf(rub(80_000)) + List(17) { rub(100_000) }, e.plan.map { it.life })
        assertEquals(0L, e.plan[2].reserveEnd)
        assertTrue(e.plan.all { it.reserveEnd >= 0 })
        // С апреля все 40 000 в досрочку: долг 200 − 3×10 = 170; апрель 170 − 10 − 40 = 120; май 70; июнь 20; июль платёж 10 000 и досрочка 10 000.
        assertEquals(listOf(170_000L, 120_000L, 70_000L, 20_000L, 0L).map { rub(it) }, e.loanMonths.drop(2).take(5).map { it.balances[0] })
        assertEquals(ym(2027, 7), e.goalCloses(GoalKey.PREPAY))
    }

    @Test fun lifeModeShortageInOneMonth() {
        // Без подушки: те же январь 30 000 в досрочку, в марте целям 0, на жизнь ровно 50 000 (это проверяет сумма «жизни» всех месяцев до узкого).
        val e = Engine(life.copy(goalOrder = listOf(GoalKey.PREPAY), recurring = life.recurring + big))
        assertEquals(rub(30_000), e.allocOf(jan)!!.budget)
        assertEquals(0, e.allocOf(ym(2027, 3))!!.budget)
        assertEquals(0, e.allocOf(ym(2027, 3))!!.shortage)
        assertEquals(0, e.share(ym(2027, 3), GoalKey.PREPAY))
        assertEquals(List(3) { rub(50_000) }, e.plan.take(3).map { it.life })
        assertEquals(rub(150_000), e.plan.take(3).sumOf { it.life })
        // Если в марте не 60 000, а 90 000: даже при полном отложенном не хватает. Свободно в январе и феврале 80 000, в марте −50 000, денег хватает (30 000 запаса).
        val huge = big.copy(amount = rub(90_000))
        val h = Engine(life.copy(goalOrder = listOf(GoalKey.PREPAY), recurring = life.recurring + huge))
        // Январь 40 000 + февраль 40 000 − 50 000 (март) = 30 000 запаса: по 15 000 в январе и феврале.
        assertEquals(rub(15_000), h.allocOf(jan)!!.budget)
        assertEquals(List(3) { rub(50_000) }, h.plan.take(3).map { it.life })
        // Если не хватает даже при пустых целях (160 000 в марте): на жизнь меньше N, нехватка показана, целям 0.
        val none = Engine(life.copy(goalOrder = listOf(GoalKey.PREPAY), recurring = life.recurring + big.copy(amount = rub(160_000))))
        assertEquals(0, none.allocOf(jan)!!.budget)
        assertTrue(none.allocOf(jan)!!.shortage > 0)
        assertTrue(none.plan.first().life < rub(50_000))
        assertTrue(none.plan.all { it.reserveEnd >= 0 })
    }

    @Test fun lifeModeFreeReserveAtStartGoesToGoals() {
        // Резерв на старте 20 000 сверх нужного лесенке (провалов нет): уходит в цели сразу, на жизнь остаётся ровно N, а не растёт.
        val e = Engine(life.copy(reserveStart = rub(20_000)))
        assertEquals(rub(60_000), e.allocOf(jan)!!.budget)
        assertEquals(rub(60_000), e.share(jan, GoalKey.CUSHION))
        assertEquals(ym(2027, 1), e.goalCloses(GoalKey.CUSHION))
        assertEquals(rub(40_000), e.share(ym(2027, 2), GoalKey.PREPAY))
        assertEquals(List(4) { rub(50_000) }, e.plan.take(4).map { it.life })
        assertEquals(0L, e.plan.first().reserveEnd)
        // Резерв, нужный лесенке на март (трата 60 000 при 80 000 свободных за два месяца): не нужен, поэтому резерв 50 000 тоже в цели.
        // Январь: 50 000 резерва + взнос 30 000 (ровный до узкого месяца) = 80 000: подушка 60 000 и досрочка 20 000.
        val d = Engine(life.copy(reserveStart = rub(50_000), recurring = life.recurring + big))
        assertEquals(rub(80_000), d.allocOf(jan)!!.budget)
        assertEquals(rub(60_000), d.share(jan, GoalKey.CUSHION))
        assertEquals(rub(20_000), d.share(jan, GoalKey.PREPAY))
        assertEquals(List(3) { rub(50_000) }, d.plan.take(3).map { it.life })
        assertEquals(0L, d.plan[2].reserveEnd)
        assertTrue(d.plan.all { it.reserveEnd >= 0 })
        // Резерв, нужный лесенке (январская трата 60 000 → в январе −20 000): из 30 000 резерва 20 000 остаются, цели получают 10 000.
        val jt = big.copy(start = Date(2027, 1, 12), until = Date(2027, 1, 12))
        val n = Engine(life.copy(reserveStart = rub(30_000), recurring = life.recurring + jt))
        assertEquals(rub(10_000), n.allocOf(jan)!!.budget)
        assertEquals(0L, n.plan.first().reserveEnd)
        assertEquals(rub(50_000), n.plan.first().life)
    }

    @Test fun cushionFromMonth() {
        // Подушка копится с марта: январь и февраль все 40 000 идут в досрочку.
        val e = Engine(life.copy(cushionFrom = ym(2027, 3)))
        assertEquals(0, e.share(jan, GoalKey.CUSHION))
        assertEquals(rub(40_000), e.share(jan, GoalKey.PREPAY))
        assertEquals(rub(40_000), e.share(ym(2027, 2), GoalKey.PREPAY))
        // Март: подушке 40 000 и всё. Апрель: ещё 20 000, остальные 20 000 в досрочку.
        assertEquals(rub(40_000), e.share(ym(2027, 3), GoalKey.CUSHION))
        assertEquals(0, e.share(ym(2027, 3), GoalKey.PREPAY))
        assertEquals(rub(20_000), e.share(ym(2027, 4), GoalKey.CUSHION))
        assertEquals(rub(20_000), e.share(ym(2027, 4), GoalKey.PREPAY))
        assertEquals(ym(2027, 4), e.goalCloses(GoalKey.CUSHION))
    }

    @Test fun cushionInMonthsOfExpenses() {
        // Подушка на 2 месяца: (на жизнь 50 000 + обязательный платёж по кредиту 10 000) × 2 = 120 000.
        val e = Engine(life.copy(cushionTarget = 0, cushionMonths = 2))
        assertEquals(rub(10_000), e.mandatory(jan))
        assertEquals(rub(120_000), e.cushionTargetSum)
        assertEquals(rub(120_000), e.goalTarget(GoalKey.CUSHION))
        // По 40 000 в январе, феврале и марте: ровно 120 000, подушка набрана в марте, досрочка с апреля.
        assertEquals(ym(2027, 3), e.goalCloses(GoalKey.CUSHION))
        assertEquals(0, e.share(ym(2027, 3), GoalKey.PREPAY))
        assertEquals(rub(40_000), e.share(ym(2027, 4), GoalKey.PREPAY))
    }

    @Test fun cushionInMonthsCountsAllMandatoryPayments() {
        // Кроме кредита 10 000 в месяц есть регулярный платёж «Аренда» 5 000: обязательное 15 000, подушка (50 000 + 15 000) × 2 = 130 000.
        val e = Engine(life.copy(cushionTarget = 0, cushionMonths = 2, bills = listOf(Bill("rent", "Аренда", rub(5_000), 15))))
        assertEquals(rub(15_000), e.mandatory(jan))
        assertEquals(rub(130_000), e.cushionTargetSum)
        // Свободно 100 − 10 − 5 − 50 = 35 000 в месяц: 35, 70, 105, 140 — набрано в апреле.
        assertEquals(rub(35_000), e.share(jan, GoalKey.CUSHION))
        assertEquals(ym(2027, 4), e.goalCloses(GoalKey.CUSHION))
        assertEquals(rub(25_000), e.share(ym(2027, 4), GoalKey.CUSHION))
    }

    @Test fun goalsModeOrder() {
        // Режим «На цели в месяц»: 30 000 в месяц по порядку: подушка (50 000), досрочка, накопление «Машина» 30 000 на «Вкладе». Кредит 100 000.
        val car = Goal("car", "Машина", 0, ym(2027, 12), account = "Вклад", target = rub(30_000))
        val p = base.copy(loans = listOf(Loan("К", rub(100_000), 0, rub(10_000))), cushionTarget = rub(50_000), goals = listOf(car),
            goalOrder = listOf(GoalKey.CUSHION, GoalKey.PREPAY, GoalKey.goal("car")), allocMode = AllocMode.GOALS, goalsBudget = rub(30_000))
        val e = Engine(p)
        val k = GoalKey.goal("car")
        // Январь: подушка 30 000 (из 50 000). Февраль: подушка 20 000, досрочка 10 000. Март: досрочка 30 000.
        assertEquals(rub(30_000), e.share(jan, GoalKey.CUSHION))
        assertEquals(rub(20_000), e.share(ym(2027, 2), GoalKey.CUSHION))
        assertEquals(rub(10_000), e.share(ym(2027, 2), GoalKey.PREPAY))
        assertEquals(rub(30_000), e.share(ym(2027, 3), GoalKey.PREPAY))
        // Долг: 100 − 10 = 90; 90 − 10 − 10 = 70; 70 − 10 − 30 = 30; апрель: 30 − 10 = 20, досрочка берёт 20 000, остальные 10 000 идут в «Машину».
        assertEquals(listOf(90_000L, 70_000L, 30_000L, 0L).map { rub(it) }, e.loanMonths.take(4).map { it.balances[0] })
        assertEquals(rub(20_000), e.share(ym(2027, 4), GoalKey.PREPAY))
        assertEquals(rub(10_000), e.share(ym(2027, 4), k))
        // Май: кредит закрыт, платёж 10 000 освободился (в досрочку нечего), 30 000: «Машине» нужно ещё 20 000, остаток 10 000 вернётся на жизнь.
        assertEquals(rub(20_000), e.share(ym(2027, 5), k))
        assertEquals(rub(10_000), e.allocOf(ym(2027, 5))!!.left)
        assertEquals(ym(2027, 2), e.goalCloses(GoalKey.CUSHION))
        assertEquals(ym(2027, 4), e.goalCloses(GoalKey.PREPAY))
        assertEquals(ym(2027, 5), e.goalCloses(k))
        // Взнос «Машины» идёт на её счёт; на «Вкладе» к концу мая 30 000.
        val today = Date(2027, 1, 1)
        assertEquals(rub(30_000), e.savings(e.balances(today), today, jan, ym(2027, 5))["Вклад"])
    }

    @Test fun skippedPrepayPassesMoneyOn() {
        // Досрочка стоит первой, но в январе без досрочки (№32): деньги идут дальше, в «Машину» (30 000 из 50 000). С февраля — в досрочку.
        val car = Goal("car", "Машина", 0, ym(2027, 12), account = "Вклад", target = rub(50_000))
        val p = base.copy(goals = listOf(car), goalOrder = listOf(GoalKey.PREPAY, GoalKey.goal("car")), allocMode = AllocMode.GOALS,
            goalsBudget = rub(30_000), prepaySkip = setOf(jan))
        val e = Engine(p)
        assertEquals(0, e.share(jan, GoalKey.PREPAY))
        assertEquals(rub(30_000), e.share(jan, GoalKey.goal("car")))
        assertEquals(rub(30_000), e.share(ym(2027, 2), GoalKey.PREPAY))
        assertEquals(0, e.share(ym(2027, 2), GoalKey.goal("car")))
    }

    @Test fun oneGoalPrepayEqualsOldNumbers() {
        // Режим «На цели в месяц», одна цель «досрочка» на сумму прежней досрочки: те же числа, что без порядка целей (учебный пример).
        val old = Demo.profile.copy(demo = false)
        val variants = listOf(old, old.copy(prepayFrom = ym(2027, 2)), old.copy(prepaySkip = setOf(ym(2027, 7))), old.copy(strategy = "small"))
        for (v in variants) {
            val a = Engine(v)
            val b = Engine(v.copy(goalOrder = listOf(GoalKey.PREPAY), allocMode = AllocMode.GOALS, goalsBudget = v.prepay, prepay = 0))
            assertEquals(a.plan, b.plan)
            assertEquals(a.loanMonths, b.loanMonths)
            for (m in a.months) { assertEquals(a.fixed(m), b.fixed(m)); assertEquals(a.incomes(m), b.incomes(m)) }
        }
        // Проверочные числа учебного примера (FIN-STAIRCASE и FIN-PAYOFF): на жизнь 45 000, Кредитка закрыта в июне 2027, Потребкредит в октябре 2027.
        val e = Engine(old.copy(goalOrder = listOf(GoalKey.PREPAY), goalsBudget = old.prepay, prepay = 0))
        assertEquals(rub(45_000), e.lifeOf(ym(2026, 11)))
        assertEquals(ym(2027, 6), e.loanEnd(0))
        assertEquals(ym(2027, 10), e.loanEnd(1))
        assertEquals(ym(2027, 10), e.goalCloses(GoalKey.PREPAY))
        // Цели, которых нет в порядке, остаются со своими взносами: «Отпуск» 7 000 в месяц до июня 2027.
        assertEquals(rub(7_000), e.fixed(ym(2026, 11)).first { it.ref == "goal:vac" }.amount)
    }

    @Test fun noOrderNothingChanges() {
        // Порядок целей пуст: расчёт как раньше, ленты нет.
        val e = Engine(Demo.profile.copy(demo = false))
        assertTrue(e.allocation.isEmpty())
        assertEquals(null, e.allocOf(jan))
        assertEquals(null, e.goalCloses(GoalKey.CUSHION))
    }

    @Test fun staleKeysAreIgnored() {
        // Цели «zz» нет: ключ пропускается, остальное работает.
        val e = Engine(life.copy(goalOrder = listOf("goal:zz") + life.goalOrder))
        assertEquals(life.goalOrder, e.goalKeys)
        assertEquals(rub(40_000), e.share(jan, GoalKey.CUSHION))
    }

    @Test fun roundTrip() {
        val p = life.copy(cushionFrom = ym(2027, 3), cushionBy = ym(2027, 9), goalsBudget = rub(30_000), prepay = rub(5_000))
        val text = ProfileJson.write(p)
        assertEquals(p, ProfileJson.read(text))
        for (k in listOf("goalOrder", "allocMode", "lifeTarget", "goalsBudget", "cushionTarget", "cushionFrom", "cushionBy")) assertTrue(text.contains("\"$k\""), k)
        // Значения по умолчанию в файл не пишутся; старый файл читается без этих полей.
        val plain = ProfileJson.write(base.copy(cushionTarget = 0))
        for (k in listOf("goalOrder", "allocMode", "lifeTarget", "goalsBudget", "cushionTarget", "cushionFrom", "cushionBy")) assertFalse(plain.contains("\"$k\""), k)
        val back = ProfileJson.read(plain)
        assertEquals(emptyList(), back.goalOrder)
        assertEquals(AllocMode.GOALS, back.allocMode)
        assertEquals(0, back.lifeTarget + back.goalsBudget + back.cushionTarget)
        assertEquals(null, back.cushionFrom)
        assertEquals(null, back.cushionBy)
        // Режим «goals» тоже переживает запись, а «life» отличается от него.
        assertNotEquals(ProfileJson.read(ProfileJson.write(life)).allocMode, ProfileJson.read(ProfileJson.write(life.copy(allocMode = AllocMode.GOALS))).allocMode)
    }

    @Test fun editsBuildAndMoveTheOrder() {
        val demo = Demo.profile.copy(demo = false)
        // Старый профиль: досрочка 15 000, цель «Отпуск» 7 000 в месяц, подушка на 3 месяца. Порядок по умолчанию: подушка, досрочка, отпуск.
        val goals = GoalEdits.setMode(demo, AllocMode.GOALS, rub(45_050))
        assertEquals(listOf(GoalKey.CUSHION, GoalKey.PREPAY, "goal:vac"), goals.goalOrder)
        // Суммы: на цели 15 000 + 7 000 = 22 000; на жизнь 45 050 до 100 ₽ вниз = 45 000.
        assertEquals(rub(22_000), goals.goalsBudget)
        assertEquals(rub(45_000), goals.lifeTarget)
        assertEquals(AllocMode.GOALS, goals.allocMode)
        // Смена режима порядок и суммы не трогает.
        val life = GoalEdits.setMode(goals, AllocMode.LIFE, rub(1))
        assertEquals(goals.goalOrder, life.goalOrder)
        assertEquals(rub(45_000), life.lifeTarget)
        assertEquals(AllocMode.LIFE, life.allocMode)
        // Сумма режима: в «жизнь» идёт lifeTarget, в «цели» goalsBudget.
        assertEquals(rub(40_000), GoalEdits.setAmount(life, rub(40_000)).lifeTarget)
        assertEquals(rub(10_000), GoalEdits.setAmount(goals, rub(10_000)).goalsBudget)
        // Перемещение: «Досрочка» выше «Подушки»; на краях ничего не меняется.
        val moved = GoalEdits.move(goals, GoalKey.PREPAY, -1)
        assertEquals(listOf(GoalKey.PREPAY, GoalKey.CUSHION, "goal:vac"), moved.goalOrder)
        assertEquals(moved, GoalEdits.move(moved, GoalKey.PREPAY, -1))
        assertEquals(moved, GoalEdits.move(moved, "goal:vac", 1))
        assertEquals(listOf(GoalKey.PREPAY, "goal:vac", GoalKey.CUSHION), GoalEdits.move(moved, GoalKey.CUSHION, 1).goalOrder)
        // Новая цель встаёт в конец; без порядка ничего не добавляется; удаление убирает ключ.
        assertEquals(goals.goalOrder + "goal:car", GoalEdits.add(goals, "goal:car").goalOrder)
        assertEquals(demo, GoalEdits.add(demo, "goal:car"))
        assertEquals(listOf(GoalKey.CUSHION, "goal:vac"), GoalEdits.remove(goals, GoalKey.PREPAY).goalOrder)
    }

    @Test fun orderChangesWhoGetsMoneyFirst() {
        // Деньги на цели 30 000 в месяц, подушка 50 000, кредит 100 000. Подушка первой: январь 30 000 в подушку, досрочки нет.
        val p = base.copy(loans = listOf(Loan("К", rub(100_000), 0, rub(10_000))), cushionTarget = rub(50_000),
            goalOrder = listOf(GoalKey.CUSHION, GoalKey.PREPAY), allocMode = AllocMode.GOALS, goalsBudget = rub(30_000))
        val a = Engine(p)
        assertEquals(rub(30_000), a.share(jan, GoalKey.CUSHION))
        assertEquals(0, a.share(jan, GoalKey.PREPAY))
        assertEquals(ym(2027, 2), a.goalCloses(GoalKey.CUSHION))
        // Досрочка первой: январь все 30 000 в досрочку; долг 100 − 10 − 30 = 60; закроется раньше, подушка набирается позже.
        val b = Engine(GoalEdits.move(p, GoalKey.PREPAY, -1))
        assertEquals(rub(30_000), b.share(jan, GoalKey.PREPAY))
        assertEquals(0, b.share(jan, GoalKey.CUSHION))
        assertEquals(rub(60_000), b.loanMonths.first().balances[0])
        // Февраль: 60 − 10 − 30 = 20. Март: 20 − 10 = 10, досрочка 10 000, остальные 20 000 в подушку. Апрель: подушка ещё 30 000: набрана (50 000).
        assertEquals(rub(10_000), b.share(ym(2027, 3), GoalKey.PREPAY))
        assertEquals(rub(20_000), b.share(ym(2027, 3), GoalKey.CUSHION))
        assertEquals(ym(2027, 3), b.goalCloses(GoalKey.PREPAY))
        assertEquals(ym(2027, 4), b.goalCloses(GoalKey.CUSHION))
        assertEquals(rub(30_000), b.share(ym(2027, 4), GoalKey.CUSHION))
    }

    // ---------- Доли целей на одном накопительном счёте ----------

    private val car = Goal("car", "Машина", 0, ym(2027, 12), account = "Подушка", target = rub(50_000))
    private val kCar = GoalKey.goal("car")
    /** На счёте «Подушка» 80 000; на нём же подушка 60 000 (первая по порядку) и «Машина» 50 000. */
    private val shared = life.copy(accounts = life.accounts.map { if (it.name == "Подушка") it.copy(balance = rub(80_000)) else it },
        goals = listOf(car), goalOrder = listOf(GoalKey.CUSHION, kCar))
    private fun spendFromSavings(sum: Long, on: Date) = Recurring("tx", "Расход с накоплений", RecKind.SPEND, rub(sum), on, until = on, account = "Подушка")

    @Test fun goalsOnOneSavingsAccountDoNotCountBalanceTwice() {
        val e = Engine(shared)
        // 80 000 делятся по порядку: подушка берёт свои 60 000, «Машине» остаётся 20 000 (раньше у обеих было по 80 000, и обе считались набранными).
        assertEquals(rub(60_000), e.goalHaveStart(GoalKey.CUSHION))
        assertEquals(rub(20_000), e.goalHaveStart(kCar))
        assertEquals(rub(80_000), e.goalHaveStart(GoalKey.CUSHION) + e.goalHaveStart(kCar))
        // Подушка уже набрана; «Машине» нужно ещё 30 000: в январе берёт 30 000 из свободных 40 000, дальше ей ничего.
        assertEquals(0, e.share(jan, GoalKey.CUSHION))
        assertEquals(rub(30_000), e.share(jan, kCar))
        assertEquals(0, e.share(ym(2027, 2), kCar))
        assertEquals(ym(2027, 1), e.goalCloses(kCar))
        assertEquals(ym(2027, 1), e.goalCloses(GoalKey.CUSHION))
    }

    @Test fun goalHaveSetOnTheGoalIsTakenFirst() {
        // «Уже есть» задано у «Машины»: 50 000 из 80 000 — её, подушке остаётся 30 000 и нужно ещё 30 000.
        val e = Engine(shared.copy(goals = listOf(car.copy(have = rub(50_000)))))
        assertEquals(rub(30_000), e.goalHaveStart(GoalKey.CUSHION))
        assertEquals(rub(50_000), e.goalHaveStart(kCar))
        assertEquals(rub(30_000), e.share(jan, GoalKey.CUSHION))
        assertEquals(0, e.share(jan, kCar))
        // Одна цель на счёте берёт весь остаток, как раньше, а её собственное «уже есть» там не нужно.
        val one = Engine(shared.copy(goalOrder = listOf(kCar), goals = listOf(car.copy(have = rub(1_000)))))
        assertEquals(rub(80_000), one.goalHaveStart(kCar))
    }

    @Test fun spendFromSavingsReducesLastGoalFirst() {
        // Трата 25 000 с накопительного счёта в феврале: «Машина» (последняя по порядку) теряет 25 000, подушка цела; в марте «Машина» добирает 25 000.
        val e = Engine(shared.copy(recurring = shared.recurring + spendFromSavings(25_000, Date(2027, 2, 15))))
        assertEquals(0, e.share(ym(2027, 2), kCar))
        assertEquals(rub(25_000), e.share(ym(2027, 3), kCar))
        assertEquals(0, e.share(ym(2027, 3), GoalKey.CUSHION))
        assertEquals(0, e.share(ym(2027, 4), kCar))
        // Трата 70 000: «Машина» теряет все 50 000, подушка ещё 20 000. В марте подушка добирает 20 000 и «Машина» 50 000.
        val b = Engine(shared.copy(recurring = shared.recurring + spendFromSavings(70_000, Date(2027, 2, 15))))
        assertEquals(rub(20_000), b.share(ym(2027, 3), GoalKey.CUSHION))
        assertEquals(rub(50_000), b.share(ym(2027, 3), kCar))
    }

    @Test fun transferFromSavingsReducesGoalShare() {
        // Перевод 25 000 с накопительного счёта на «Карту» в феврале: так же уменьшает долю «Машины»; сами деньги приходят на жизнь.
        val tr = Recurring("tr", "Перевод на карту", RecKind.TRANSFER, rub(25_000), Date(2027, 2, 15), until = Date(2027, 2, 15), account = "Подушка", to = "Карта")
        val e = Engine(shared.copy(recurring = shared.recurring + tr))
        assertEquals(rub(25_000), e.share(ym(2027, 3), kCar))
        assertEquals(0, e.share(ym(2027, 3), GoalKey.CUSHION))
    }

    @Test fun cushionNeedsSavingsAccount() {
        // Без накопительного счёта подушки нет: цели у неё нет, деньги идут дальше (40 000 в досрочку).
        val noAcc = Engine(life.copy(cushionAccount = null))
        assertEquals(0, noAcc.goalTarget(GoalKey.CUSHION))
        assertEquals(0, noAcc.share(jan, GoalKey.CUSHION))
        assertEquals(rub(40_000), noAcc.share(jan, GoalKey.PREPAY))
        // Счёт для жизни тоже не годится.
        assertEquals(0, Engine(life.copy(cushionAccount = "Карта")).goalTarget(GoalKey.CUSHION))
        // Порядок по умолчанию без счёта подушки не включает; с накопительным счётом включает.
        assertEquals(listOf(GoalKey.PREPAY), GoalEdits.defaultOrder(base.copy(cushionAccount = null)))
        assertEquals(listOf(GoalKey.CUSHION, GoalKey.PREPAY), GoalEdits.defaultOrder(base))
        // Форма: без накопительного счёта данные не меняются.
        assertEquals(base, GoalEdits.setCushion(base, 3, 0, null, null, null))
        assertEquals(base, GoalEdits.setCushion(base, 3, 0, "Карта", null, null))
        assertEquals(base, GoalEdits.setCushion(base, 0, 0, "Вклад", null, null))
        val s = GoalEdits.setCushion(life, 6, 0, "Вклад", ym(2027, 3), null)
        assertEquals("Вклад", s.cushionAccount)
        assertEquals(6, s.cushionMonths)
        assertEquals(life.goalOrder, s.goalOrder)
    }

    @Test fun reorderAcceptsOnlyTheSameGoals() {
        val p = life.copy(goalOrder = listOf(GoalKey.CUSHION, GoalKey.PREPAY, "goal:car"))
        assertEquals(listOf("goal:car", GoalKey.CUSHION, GoalKey.PREPAY), GoalEdits.reorder(p, listOf("goal:car", GoalKey.CUSHION, GoalKey.PREPAY)).goalOrder)
        assertEquals(p, GoalEdits.reorder(p, listOf(GoalKey.CUSHION, GoalKey.PREPAY)))
        assertEquals(p, GoalEdits.reorder(p, listOf(GoalKey.CUSHION, GoalKey.PREPAY, "goal:zz")))
    }

    @Test fun lifeModeNeverTakesLifeBelowN() {
        // Любые провалы по месяцам и любой стартовый резерв: пока N держится, на жизнь не меньше N, резерв не в минусе, нехватки нет.
        for (res in listOf(0L, 20_000L, 70_000L)) for (m in 1..9) for (sum in listOf(30_000L, 60_000L)) {
            // Январская трата 60 000 без резерва: за один месяц собирается только 40 000 свободных, N не держится (это другой тест).
            if (res == 0L && m == 1 && sum == 60_000L) continue
            val spend = Recurring("s", "Трата", RecKind.SPEND, rub(sum), Date(2027, m, 12), until = Date(2027, m, 12))
            val e = Engine(life.copy(reserveStart = rub(res), recurring = life.recurring + spend))
            val tag = "резерв $res, месяц $m, трата $sum"
            assertTrue(e.allocation.all { it.shortage == 0L }, tag)
            assertTrue(e.plan.all { it.life >= rub(50_000) }, tag)
            assertTrue(e.plan.all { it.reserveEnd >= 0 }, tag)
            // Деньги отданы целям не раньше, чем набраны остатки на будущую трату: подушка набрана (60 000) к концу плана.
            assertTrue(e.goalCloses(GoalKey.CUSHION) != null, tag)
        }
    }
}
