package com.wolfpaw.consigliere.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Проверочные числа учебного плана — те же, что в макетах и в spec (docs/spec.md). */
class CalendarTest {
    private val cal = ProductionCalendar.russia()

    @Test fun dates() {
        assertEquals(4, Date(1970, 1, 1).dayOfWeek)
        assertEquals(Date(2026, 11, 18), Date.fromEpochDay(Date(2026, 11, 18).epochDay))
        assertEquals(Date(2027, 3, 1), Date(2027, 2, 28).plusDays(1))
    }

    @Test fun holidaysAndTransfers() {
        assertFalse(cal.isWorkday(Date(2026, 11, 4)))
        assertFalse(cal.isWorkday(Date(2026, 12, 31)))
        assertTrue(cal.isWorkday(Date(2027, 2, 20)))   // рабочая суббота
        assertFalse(cal.isWorkday(Date(2027, 2, 22)))
        assertFalse(cal.isWorkday(Date(2027, 11, 5)))
        assertFalse(cal.isWorkday(Date(2028, 11, 6)))  // прогноз: 4 ноября — суббота
        assertTrue(cal.isForecast(2028))
        assertEquals(22, cal.workdays(YearMonth(2026, 10)))
        assertEquals(20, cal.workdays(YearMonth(2026, 11)))
        assertEquals(15, cal.workdays(YearMonth(2027, 1)))
    }

    @Test fun regionalAndUserEdits() {
        val tat = cal.withRegional(setOf(Date(2026, 11, 6)))
        assertFalse(tat.isWorkday(Date(2026, 11, 6)))
        assertTrue(tat.withEdit(Date(2026, 11, 6), true).isWorkday(Date(2026, 11, 6)))
    }

    @Test fun paydayShift() {
        assertEquals(Date(2026, 10, 23), cal.shiftBack(Date(2026, 10, 25)))
        assertEquals(Date(2026, 12, 30), cal.shiftBack(Date(2027, 1, 10)))
    }
}

class PayrollTest {
    @Test fun october() {
        val p = Demo.slip(YearMonth(2026, 10))
        assertEquals(rub(81_600), p.gross)
        assertEquals(rub(7_800), p.ndflMain)
        assertEquals(rub(2_808), p.ndflDistrict)
        assertEquals(rub(34_000), p.advanceGross)
        assertEquals(rub(4_420), p.advanceNdfl)
        assertEquals(rub(29_580), p.advanceNet)
        assertEquals(rub(41_412), p.salaryNet)
        assertEquals(Date(2026, 10, 23), p.advanceDate)
        assertEquals(Date(2026, 11, 10), p.salaryDate)
    }

    @Test fun novemberWithVacation() {
        val p = Demo.slip(YearMonth(2026, 11))
        assertEquals(15, p.workedDays)
        assertEquals(rub(61_200), p.gross)
        assertEquals(rub(7_956), p.ndfl)
        assertEquals(rub(26_622), p.advanceNet)
        assertEquals(rub(26_622), p.salaryNet)
        assertEquals(Date(2026, 12, 10), p.salaryDate)
    }

    @Test fun decemberSalaryBeforeHolidays() {
        val p = Demo.slip(YearMonth(2026, 12))
        assertEquals(Date(2026, 12, 30), p.salaryDate)
        assertEquals(rub(41_412), p.salaryNet)
    }

    @Test fun januaryAdvance() {
        val p = Demo.slip(YearMonth(2027, 1))
        assertEquals(1_971_967L, p.advanceNet)   // 22 666,67 − 2 947
        assertEquals(Date(2027, 1, 25), p.advanceDate)
    }

    @Test fun vacationPay() {
        val v = Demo.vacationPay
        assertEquals(7, v.days)
        assertEquals(278_498L, v.avgDaily)
        assertEquals(1_949_486L, v.gross)
        assertEquals(1_696_086L, v.net)
        assertEquals(Date(2026, 11, 20), v.date)
    }

    @Test fun progressiveScale() {
        assertEquals(rub(402_000), Ndfl.tax(0, rub(3_000_000), Ndfl.MAIN))
        assertEquals(rub(13_000), Ndfl.tax(0, rub(100_000), Ndfl.DISTRICT))
        assertEquals(rub(15_000), Ndfl.tax(rub(5_000_000), rub(100_000), Ndfl.DISTRICT))
    }

    @Test fun npd() {
        val n = NpdIncome(Date(2026, 10, 27), rub(26_042))
        assertEquals(rub(1_042), n.tax)
        assertEquals(Date(2026, 11, 30), n.taxDate(Demo.cal))   // 28 ноября — суббота
    }
}

class PlanTest {
    @Test fun loans() {
        val l = Demo.loanMonths
        assertEquals(rub(21_200), l[0].payments)
        assertEquals(rub(15_000), l[0].prepay)
        assertEquals(0L, l[7].balances[0])             // Кредитка закрыта в июне 2027
        assertTrue(l[6].balances[0] > 0)
        assertEquals(0L, l[11].balances[1])            // Потребкредит — в октябре 2027
        assertTrue(l[10].balances[1] > 0)
    }

    @Test fun november() {
        val m = Demo.plan[0]
        assertEquals(11_103_686L, m.income)
        assertEquals(rub(52_042), m.fixed)
        assertEquals(rub(45_000), m.life)
        assertEquals(rub(10_700), m.reserveStart)
        assertEquals(2_469_486L, m.reserveEnd)
    }

    @Test fun staircase() {
        val expected = listOf(45000, 45000, 45000, 46200, 46200, 46200, 46200, 48600, 51300, 51300, 54800, 65700,
            83900, 84100, 84100, 89100, 89100, 89100, 89100, 89100, 89100, 89100, 89100, 89100)
        assertEquals(expected.map { rub(it.toLong()) }, Demo.plan.map { it.life })
        assertTrue(Demo.plan.all { it.reserveEnd >= 0 })
        assertEquals(YearMonth(2027, 1), narrowMonth(Demo.plan, YearMonth(2026, 11)))
    }
}

class PeriodsTest {
    private val now = Demo.now()

    @Test fun parts() {
        assertEquals(listOf(rub(13_500), rub(22_500), rub(9_000)), now.parts.map { it.allotted })
        assertEquals(Date(2026, 11, 10), now.parts[1].start)
        assertEquals(Date(2026, 11, 25), now.parts[2].start)
        assertEquals(1, now.partIndex)
        assertEquals(rub(12_400), now.partLeft(1))
        assertEquals(rub(21_400), now.monthLeft)
        assertEquals(rub(66_500), now.canPayNow)
    }

    @Test fun smallOverspend() {
        val s = overspend(now.parts, 1, rub(1_300), emptyList(), YearMonth(2027, 1))
        assertEquals(1, s.size)
        assertEquals(-rub(1_300), s[0].delta)
        assertEquals(Date(2026, 11, 25), s[0].start)
    }

    @Test fun bigOverspend() {
        val future = listOf(YearMonth(2026, 12) to rub(45_000), YearMonth(2027, 1) to rub(45_000), YearMonth(2027, 2) to rub(46_200))
        val s = overspend(now.parts, 1, rub(4_000), future, YearMonth(2027, 1))
        assertEquals(listOf(-rub(353), -rub(1_824), -rub(1_823)), s.map { it.delta })
    }

    @Test fun savingsGoForward() {
        val future = listOf(YearMonth(2026, 12) to rub(45_000), YearMonth(2027, 1) to rub(45_000))
        val s = overspend(now.parts, 1, -rub(680), future, YearMonth(2027, 1))
        assertEquals(rub(680), s.sumOf { it.delta })
    }

    @Test fun money() {
        assertEquals("12 345 678", fmtRub(1_234_567_800))
        assertEquals("−1 300", fmtRub(-rub(1_300)))
    }
}

class StoreTest {
    @Test fun roundTrip() {
        val p = Demo.profile
        val back = com.wolfpaw.consigliere.core.store.ProfileJson.read(com.wolfpaw.consigliere.core.store.ProfileJson.write(p))
        assertEquals(p, back)
    }

    /** Резервная копия: всё, что меняет пользователь, переживает запись в файл и чтение обратно. */
    @Test fun backupKeepsEverything() {
        val p = Demo.profile.copy(demo = false, backupAt = Date(2026, 11, 13), reconciledAt = Date(2026, 11, 12),
            choices = mapOf(Date(2026, 11, 1) to "next"), tipsSeen = setOf("a", "b"), overrides = mapOf("bill:x@2026-12" to 0L),
            planFrom = Date(2026, 11, 3), setup = 4, strategy = "rate", cushionMonths = 3, cushionAccount = "Подушка")
        val back = com.wolfpaw.consigliere.core.store.ProfileJson.read(com.wolfpaw.consigliere.core.store.ProfileJson.write(p))
        assertEquals(p, back)
    }

    /** Старый JSON без полей льготы читается с нулевой льготой. */
    @Test fun oldCardFileKeepsDefaults() {
        val json = com.wolfpaw.consigliere.core.store.ProfileJson.write(Demo.profile)
        val back = com.wolfpaw.consigliere.core.store.ProfileJson.read(json)
        val card = back.accounts.first { it.kind == Account.Kind.CARD }
        assertEquals(0, card.graceDays)
        assertEquals(1, card.statementDay)
        assertEquals(0, card.minPaymentBp)
        assertEquals(0, card.postGraceRateBp)
    }

    /** Условия кредитки переживают копию без потери копеек и процентов. */
    @Test fun cardTermsSurviveBackup() {
        val old = Demo.profile.accounts.first { it.kind == Account.Kind.CARD }
        val p = Demo.profile.copy(accounts = Demo.profile.accounts.map {
            if (it == old) it.copy(graceDays = 55, statementDay = 25,
                minPaymentBp = 500, postGraceRateBp = 3490) else it
        })
        val back = com.wolfpaw.consigliere.core.store.ProfileJson.read(
            com.wolfpaw.consigliere.core.store.ProfileJson.write(p))
        assertEquals(p, back)
        assertEquals(55, back.accounts.first { it.name == old.name }.graceDays)
        assertEquals(500, back.accounts.first { it.name == old.name }.minPaymentBp)
    }

    @Test fun newSpendLowersBalanceAndPart() {
        val p = Demo.profile.copy(ops = Demo.profile.ops + Op("n1", Demo.today, -rub(500), "Карта", "Кафе"))
        val now = Engine(p).now(Demo.today)
        assertEquals(rub(31_400), now.accounts.first { it.name == "Карта" }.balance)
        assertEquals(rub(11_900), now.partLeft(1))
    }
}

class MidMonthStartTest {
    @Test fun planFromToday() {
        val p = Demo.profile.copy(demo = false, reserveStart = rub(34_900), planFrom = Demo.today, ops = emptyList())
        val e = Engine(p)
        val now = e.now(Demo.today)
        assertEquals(Demo.today, now.parts.first().start)
        assertTrue(e.incomes(YearMonth(2026, 11)).all { it.date > Demo.today })
        assertTrue(e.plan.all { it.reserveEnd >= 0 })
        assertEquals(now.month.life, now.parts.sumOf { it.allotted })
    }
}

class RolloverTest {
    private fun withSpend(amount: Long) = Demo.profile.copy(ops = Demo.profile.ops + Op("x", Date(2026, 11, 5), -rub(amount), "Карта", "Кафе"))

    @Test fun smallOverspendOfClosedPartTakenFromNext() {
        val now = Engine(withSpend(4_000)).now(Demo.today)
        assertEquals(rub(18_500), now.parts[1].allotted)
        assertEquals(rub(8_400), now.partLeft(1))
        assertTrue(now.lifeAdj.isEmpty())
    }

    @Test fun bigOverspendSpreadToNarrowMonth() {
        val now = Engine(withSpend(8_000)).now(Demo.today)
        assertEquals(listOf(-rub(1_446), -rub(578), -rub(2_988), -rub(2_988)), now.moved.map { it.delta })
        assertEquals(rub(10_954), now.partLeft(1))
        assertEquals(mapOf(YearMonth(2026, 12) to -rub(2_988), YearMonth(2027, 1) to -rub(2_988)), now.lifeAdj)
    }

    @Test fun nextMonthGetsSavings() {
        val now = Engine(Demo.profile).now(Date(2026, 12, 5))
        assertEquals(YearMonth(2026, 12), now.month.ym)
        // В ноябре не потрачено 12 400 во второй части и 9 000 в третьей — всё переходит вперёд.
        assertEquals(rub(21_400), now.incoming + now.lifeAdj.values.sum())
        assertEquals(now.monthLife, now.parts.sumOf { it.allotted })
    }
}

class BalancesTest {
    @Test fun plannedFlowsMoveBalances() {
        val e = Engine(Demo.profile)
        val before = e.balances(Demo.today)
        val later = Date(2026, 11, 26)
        val after = e.balances(later)
        val flows = (e.incomes(YearMonth(2026, 11)) + e.fixed(YearMonth(2026, 11))).filter { it.date > Demo.today && it.date <= later }
        val net = flows.sumOf { if (it.kind == Flow.Kind.INCOME) it.amount else -it.amount }
        assertEquals(before.first { it.name == "Карта" }.balance + net, after.first { it.name == "Карта" }.balance)
        val goalIn = flows.filter { it.kind == Flow.Kind.GOAL }.sumOf { it.amount }
        assertEquals(before.first { it.name == "Вклад" }.balance + goalIn, after.first { it.name == "Вклад" }.balance)
    }
}

class CardLoanTest {
    @Test fun cardDebtFollowsLoanSchedule() {
        val e = Engine(Demo.profile)
        val dec = e.balances(Date(2026, 12, 26)).first { it.name == "Кредитка" }.balance
        val nov = e.balances(Demo.today).first { it.name == "Кредитка" }.balance
        // 25 ноября и 25 декабря — два платежа по графику (плюс досрочка): долг меньше.
        assertEquals(-e.loanMonths.first { it.ym == YearMonth(2026, 12) }.balances[0], dec)
        assertTrue(dec > nov)
    }
}
