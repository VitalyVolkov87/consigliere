package com.wolfpaw.consigliere.core

import kotlin.test.Test
import kotlin.test.assertEquals

class VacationTest {
    private val terms = JobTerms(from = Date(2025, 1, 1), salary = rub(50_000), districtBp = 2000, northBp = 1600)

    /** Заработок за 12 месяцев не введён: приложение берёт свои начисления за ноябрь 2025 — октябрь 2026. */
    @Test fun earningsFromOwnPayslips() {
        val v = Vacation(Date(2026, 11, 23), Date(2026, 11, 29))
        val job = Job("j", "Работа", listOf(terms), listOf(v))
        val e = Engine(Profile(false, YearMonth(2026, 11), 0, jobs = listOf(job)))
        val gross = 12 * (rub(50_000) + rub(10_000) + rub(8_000))
        assertEquals(gross, e.earnings12(job, v))
        assertEquals(divRound(gross * 100, 35_160), e.avgDaily(job, v))
        assertEquals(e.avgDaily(job, v) * 7, e.vacationPays(job).first().gross)
    }

    /** Месяц с другим отпуском считается по отработанным календарным дням. */
    @Test fun monthWithOtherVacationCountsPartly() {
        val v1 = Vacation(Date(2026, 6, 1), Date(2026, 6, 14))
        val v2 = Vacation(Date(2026, 11, 23), Date(2026, 11, 29))
        val job = Job("j", "Работа", listOf(terms), listOf(v1, v2))
        val e = Engine(Profile(false, YearMonth(2026, 11), 0, jobs = listOf(job)))
        val avg = e.avgDaily(job, v2)
        val months = generateSequence(YearMonth(2026, 10)) { it.prev() }.take(12).toList()
        val earned = months.sumOf { e.slip(job, it).gross }
        val days = 11 * 2930L + divRound(2930L * 16, 30)
        assertEquals(divRound(earned * 100, days), avg)
    }

    /** Введённый вручную заработок важнее расчёта (учебный пример: 2 784,98 в день). */
    @Test fun manualEarningsWin() {
        assertEquals(278_498, Demo.engine.avgDaily(Demo.job, Demo.vacation))
    }
}
