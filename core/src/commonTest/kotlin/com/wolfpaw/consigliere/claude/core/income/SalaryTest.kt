package com.wolfpaw.consigliere.claude.core.income

import com.wolfpaw.consigliere.claude.core.Date
import com.wolfpaw.consigliere.claude.core.Money
import com.wolfpaw.consigliere.claude.core.YearMonth
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Расчёт зарплаты сверен со старым приложением «Деньги» (engine/Salary.kt) на синтетических профилях.
 * Там суммы — целые рубли, здесь — копейки: допуск 1 ₽.
 */
class SalaryTest {
    private val cal = WorkCalendar.RUSSIA
    private fun rub(v: Long) = Money.rubles(v)

    private val north = SalaryProfile("p", "Работа", "card", listOf(OkladStep(YearMonth(2026, 1), rub(150_000))), rkBp = 5000, snBp = 5000,
        bonuses = listOf(Bonus("b", "Квартальная", BonusPeriod.QUARTERLY, amount = rub(60_000))))
    private val plain = SalaryProfile("q", "Офис", "card", listOf(OkladStep(YearMonth(2026, 1), rub(90_000)), OkladStep(YearMonth(2026, 7), rub(100_000))),
        advanceDay = 20, salaryDay = 5, decemberEarly = false)
    private val shift = SalaryProfile("s", "Смены", "card", listOf(OkladStep(YearMonth(2026, 1), Money.zero())), schedule = WorkSchedule.SHIFT, hourly = true,
        hourlyRate = rub(400), shiftOn = 2, shiftOff = 2, shiftMinutes = 720, nightMinutes = 240, nightBp = 2000, cycleStart = Date.of(2026, 1, 1))
    private val rich = SalaryProfile("r", "Директор", "card", listOf(OkladStep(YearMonth(2026, 1), rub(400_000))), rkBp = 7000, snBp = 8000)

    private val golden = mapOf(
        "north" to listOf(
            Triple("2026-01-23", 69600L, "Аванс"),
            Triple("2026-02-10", 191400L, "Зарплата"),
            Triple("2026-02-25", 137368L, "Аванс"),
            Triple("2026-03-10", 123632L, "Зарплата"),
            Triple("2026-03-25", 111857L, "Аванс"),
            Triple("2026-04-10", 104400L, "Квартальная"),
            Triple("2026-04-10", 149143L, "Зарплата"),
            Triple("2026-04-24", 130500L, "Аванс"),
            Triple("2026-05-08", 130500L, "Зарплата"),
            Triple("2026-05-25", 123632L, "Аванс"),
            Triple("2026-06-10", 137368L, "Зарплата"),
            Triple("2026-06-25", 124286L, "Аванс"),
            Triple("2026-07-10", 104400L, "Квартальная"),
            Triple("2026-07-10", 136714L, "Зарплата"),
            Triple("2026-07-24", 124826L, "Аванс"),
            Triple("2026-08-10", 136174L, "Зарплата"),
            Triple("2026-08-25", 124286L, "Аванс"),
            Triple("2026-09-10", 136714L, "Зарплата"),
            Triple("2026-09-25", 130500L, "Аванс"),
            Triple("2026-10-09", 104400L, "Квартальная"),
            Triple("2026-10-09", 130500L, "Зарплата"),
            Triple("2026-10-23", 130500L, "Аванс"),
            Triple("2026-11-10", 130500L, "Зарплата"),
            Triple("2026-11-25", 117450L, "Аванс"),
            Triple("2026-12-10", 143550L, "Зарплата"),
            Triple("2026-12-25", 130500L, "Аванс"),
            Triple("2026-12-29", 104400L, "Квартальная"),
            Triple("2026-12-29", 130500L, "Зарплата"),
        ),
        "north+vacation" to listOf(
            Triple("2026-01-23", 69600L, "Аванс"),
            Triple("2026-02-10", 191400L, "Зарплата"),
            Triple("2026-02-25", 137368L, "Аванс"),
            Triple("2026-03-10", 123632L, "Зарплата"),
            Triple("2026-03-25", 111857L, "Аванс"),
            Triple("2026-04-10", 104400L, "Квартальная"),
            Triple("2026-04-10", 149143L, "Зарплата"),
            Triple("2026-04-24", 130500L, "Аванс"),
            Triple("2026-05-08", 130500L, "Зарплата"),
            Triple("2026-05-25", 123632L, "Аванс"),
            Triple("2026-06-10", 137368L, "Зарплата"),
            Triple("2026-06-25", 124286L, "Аванс"),
            Triple("2026-07-10", 104400L, "Квартальная"),
            Triple("2026-07-10", 136714L, "Зарплата"),
            Triple("2026-07-02", 212007L, "Отпускные"),
            Triple("2026-07-24", 34043L, "Аванс"),
            Triple("2026-08-10", 56740L, "Зарплата"),
            Triple("2026-08-25", 124286L, "Аванс"),
            Triple("2026-09-10", 136714L, "Зарплата"),
        ),
        "plain" to listOf(
            Triple("2026-01-20", 20880L, "Аванс"),
            Triple("2026-02-05", 57420L, "Зарплата"),
            Triple("2026-02-20", 41211L, "Аванс"),
            Triple("2026-03-05", 37089L, "Зарплата"),
            Triple("2026-03-20", 14914L, "Аванс"),
            Triple("2026-04-03", 44743L, "Зарплата"),
            Triple("2026-04-20", 39150L, "Аванс"),
            Triple("2026-05-05", 39150L, "Зарплата"),
            Triple("2026-05-20", 37089L, "Аванс"),
            Triple("2026-06-05", 41211L, "Зарплата"),
            Triple("2026-06-19", 37286L, "Аванс"),
            Triple("2026-07-03", 41014L, "Зарплата"),
            Triple("2026-07-20", 41609L, "Аванс"),
            Triple("2026-08-05", 45391L, "Зарплата"),
            Triple("2026-08-20", 41429L, "Аванс"),
            Triple("2026-09-04", 45571L, "Зарплата"),
            Triple("2026-09-18", 43500L, "Аванс"),
            Triple("2026-10-05", 43500L, "Зарплата"),
            Triple("2026-10-20", 43500L, "Аванс"),
            Triple("2026-11-05", 43500L, "Зарплата"),
            Triple("2026-11-20", 39150L, "Аванс"),
            Triple("2026-12-04", 47850L, "Зарплата"),
            Triple("2026-12-18", 43500L, "Аванс"),
            Triple("2026-12-30", 43500L, "Зарплата"),
            Triple("2027-01-20", 29000L, "Аванс"),
            Triple("2027-02-05", 58000L, "Зарплата"),
        ),
        "shift" to listOf(
            Triple("2026-01-23", 56515L, "Аванс"),
            Triple("2026-02-10", 35635L, "Зарплата"),
            Triple("2026-02-25", 35635L, "Аванс"),
            Triple("2026-03-10", 30903L, "Зарплата"),
            Triple("2026-03-25", 35635L, "Аванс"),
            Triple("2026-04-10", 35635L, "Зарплата"),
        ),
        "rich" to listOf(
            Triple("2026-01-23", 232000L, "Аванс"),
            Triple("2026-02-10", 638000L, "Зарплата"),
            Triple("2026-02-25", 457895L, "Аванс"),
            Triple("2026-03-10", 412105L, "Зарплата"),
            Triple("2026-03-25", 372857L, "Аванс"),
            Triple("2026-04-10", 497143L, "Зарплата"),
            Triple("2026-04-24", 435000L, "Аванс"),
            Triple("2026-05-08", 435000L, "Зарплата"),
            Triple("2026-05-25", 412105L, "Аванс"),
            Triple("2026-06-10", 457895L, "Зарплата"),
            Triple("2026-06-25", 414286L, "Аванс"),
            Triple("2026-07-10", 455714L, "Зарплата"),
            Triple("2026-07-24", 406522L, "Аванс"),
            Triple("2026-08-10", 455478L, "Зарплата"),
            Triple("2026-08-25", 404762L, "Аванс"),
            Triple("2026-09-10", 457238L, "Зарплата"),
            Triple("2026-09-25", 425000L, "Аванс"),
            Triple("2026-10-09", 429000L, "Зарплата"),
            Triple("2026-10-23", 425000L, "Аванс"),
            Triple("2026-11-10", 425000L, "Зарплата"),
            Triple("2026-11-25", 382500L, "Аванс"),
            Triple("2026-12-10", 467500L, "Зарплата"),
            Triple("2026-12-25", 425000L, "Аванс"),
            Triple("2026-12-29", 425000L, "Зарплата"),
        ),
    )

    private fun check(name: String, p: SalaryProfile, absences: List<Absence>, from: YearMonth, to: YearMonth) {
        val (_, pays) = Salary.calc(p, absences, cal, from, to, single = true)
        val expected = golden.getValue(name)
        val actual = pays.map { Triple(it.date.toString(), it.amount.minor, it.title.substringBefore(" ·")) }
        assertEquals(expected.size, actual.size, "$name: число выплат\n$actual")
        for ((e, a) in expected.sortedWith(compareBy({ it.first }, { it.third })).zip(actual.sortedWith(compareBy({ it.first }, { it.third })))) {
            assertEquals(e.first, a.first, "$name: дата")
            assertEquals(e.third, a.third, "$name: вид ${e.first}")
            assertTrue(abs(e.second * 100 - a.second) <= 100, "$name ${e.first} ${e.third}: ожидалось ${e.second} ₽, получилось ${a.second / 100.0}")
        }
    }

    @Test fun northWithQuarterlyBonus() = check("north", north, emptyList(), YearMonth(2026, 1), YearMonth(2026, 12))

    @Test fun vacationPaysInAdvanceAndCutsSalary() = check("north+vacation", north,
        listOf(Absence("v", AbsenceKind.VACATION, Date.of(2026, 7, 6), Date.of(2026, 7, 26))), YearMonth(2026, 1), YearMonth(2026, 8))

    @Test fun raiseAndUnpaidDays() = check("plain", plain,
        listOf(Absence("u", AbsenceKind.UNPAID, Date.of(2026, 3, 2), Date.of(2026, 3, 6))), YearMonth(2026, 1), YearMonth(2027, 1))

    @Test fun shiftsWithNights() = check("shift", shift, emptyList(), YearMonth(2026, 1), YearMonth(2026, 3))

    @Test fun progressiveTaxForHighSalary() = check("rich", rich, emptyList(), YearMonth(2026, 1), YearMonth(2026, 12))

    @Test fun taxScales() {
        assertEquals(28_000.0, Salary.taxOn(2_300_000.0, 200_000.0, TaxSettings.RF_MAIN), 0.01)
        assertEquals(28_000.0, Salary.taxOn(4_900_000.0, 200_000.0, TaxSettings.RF_NORTH), 0.01)
        assertEquals(13_000.0, Salary.taxOn(0.0, 100_000.0, TaxSettings.RF_MAIN), 0.01)
    }

    @Test fun paydayMovesBeforeWeekend() {
        // 10 мая 2026 — воскресенье, 9 мая — праздник (суббота), 8-е — пятница.
        assertEquals(Date.of(2026, 5, 8), cal.lastWorkOnOrBefore(Date.of(2026, 5, 10)))
    }

    @Test fun indexationAfterLastRaise() {
        val p = plain.copy(indexBp = 1000, indexMonth = 1)
        assertEquals(rub(100_000), Salary.okladAt(p, YearMonth(2026, 12)))
        assertEquals(rub(110_000), Salary.okladAt(p, YearMonth(2027, 1)))
        assertEquals(rub(121_000), Salary.okladAt(p, YearMonth(2028, 1)))
    }
}
