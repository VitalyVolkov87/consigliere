package com.wolfpaw.consigliere

import com.wolfpaw.consigliere.core.*
import com.wolfpaw.consigliere.ui.AppModel
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Задача №4: правки удержаний с сегодняшнего дня (сегодня в учебном примере — 18 ноября 2026). Задача №28 разрешила и прошлую дату:
 * запись принимается задним числом, день ввода запоминается, уже пришедшие выплаты не меняются. Закончить удержание по-прежнему
 * можно только со вчерашнего дня и позже.
 */
class WithholdModelTest {
    private fun model() = AppModel(null, { Demo.today }, Demo.profile.copy(demo = false))
    private val w = Withhold("writ", "Лист", fixed = rub(1_000), afterTax = true)

    @Test fun pastDatesAreRetro() {
        val m = model()
        val past = Date(2026, 11, 1)
        m.addWithhold("job", w.copy(from = past))
        assertEquals(1, m.profile.jobs[0].withholds.size)
        assertEquals(Demo.today, m.profile.jobs[0].withholds[0].enteredOn)
        val pastKey = m.profile.jobs[0].withholds[0].key
        // Запись, которая уже стоит на прошлой дате, не заменяется: это переписало бы прошлые выплаты.
        m.changeWithholdFrom("job", pastKey, past, w.copy(fixed = rub(5_000)))
        assertEquals(1, m.profile.jobs[0].withholds.size)
        assertEquals(rub(1_000), m.profile.jobs[0].withholds[0].fixed)
        // Другая прошлая дата: прежняя запись обрывается накануне, в ней помнится, как было.
        m.changeWithholdFrom("job", pastKey, Date(2026, 11, 5), w.copy(fixed = rub(2_000)))
        assertEquals(2, m.profile.jobs[0].withholds.size)
        assertEquals(Date(2026, 11, 4), m.profile.jobs[0].withholds[0].until)
        assertEquals(listOf(WithholdCut(Demo.today, null)), m.profile.jobs[0].withholds[0].cuts)
        assertEquals(Demo.today, m.profile.jobs[0].withholds[1].enteredOn)

        m.addWithhold("job", w.copy(from = Demo.today))
        assertEquals(3, m.profile.jobs[0].withholds.size)
        assertEquals(null, m.profile.jobs[0].withholds[2].enteredOn)
        val key = m.profile.jobs[0].withholds[2].key

        m.changeWithholdFrom("job", key, Date(2026, 12, 1), w.copy(fixed = rub(2_000)))
        assertEquals(4, m.profile.jobs[0].withholds.size)
        assertEquals(Date(2026, 11, 30), m.profile.jobs[0].withholds[2].until)
        assertEquals(null, m.profile.jobs[0].withholds[3].enteredOn)

        m.endWithhold("job", key, Date(2026, 11, 10))
        assertEquals(null, m.profile.jobs[0].withholds[3].until)
        m.endWithhold("job", key, Date(2026, 12, 31))
        assertEquals(Date(2026, 12, 31), m.profile.jobs[0].withholds[3].until)
    }

    /** Условия работы: запись на прошлой дате, которая уже есть, не заменяется; новая прошлая дата принимается задним числом. */
    @Test fun pastJobTermsAreRetro() {
        val m = model()
        val first = Demo.job.terms.first().from
        assertEquals(true, m.pastRecordAt("job", first))
        m.indexJob("job", first, 500)
        assertEquals(rub(50_000), m.profile.jobs[0].terms.single().salary)
        m.indexJob("job", Date(2026, 10, 1), 500)
        assertEquals(2, m.profile.jobs[0].terms.size)
        assertEquals(Demo.today, m.profile.jobs[0].terms.last().enteredOn)
        m.indexJob("job", Date(2026, 12, 1), 500)
        assertEquals(null, m.profile.jobs[0].terms.last().enteredOn)
    }
}
