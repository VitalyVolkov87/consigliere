package com.wolfpaw.consigliere

import com.wolfpaw.consigliere.core.*
import com.wolfpaw.consigliere.ui.AppModel
import kotlin.test.Test
import kotlin.test.assertEquals

/** Задача №4: правки удержаний только с сегодняшнего дня и позже (сегодня в учебном примере — 18 ноября 2026). */
class WithholdModelTest {
    private fun model() = AppModel(null, { Demo.today }, Demo.profile.copy(demo = false))
    private val w = Withhold("writ", "Лист", fixed = rub(1_000), afterTax = true)

    @Test fun pastDatesAreRejected() {
        val m = model()
        val past = Date(2026, 11, 1)
        m.addWithhold("job", w.copy(from = past))
        assertEquals(0, m.profile.jobs[0].withholds.size)
        m.addWithhold("job", w.copy(from = Demo.today))
        assertEquals(1, m.profile.jobs[0].withholds.size)
        val key = m.profile.jobs[0].withholds[0].key

        m.changeWithholdFrom("job", key, past, w)
        assertEquals(1, m.profile.jobs[0].withholds.size)
        m.changeWithholdFrom("job", key, Date(2026, 12, 1), w.copy(fixed = rub(2_000)))
        assertEquals(2, m.profile.jobs[0].withholds.size)
        assertEquals(Date(2026, 11, 30), m.profile.jobs[0].withholds[0].until)

        m.endWithhold("job", key, Date(2026, 11, 10))
        assertEquals(null, m.profile.jobs[0].withholds[1].until)
        m.endWithhold("job", key, Date(2026, 12, 31))
        assertEquals(Date(2026, 12, 31), m.profile.jobs[0].withholds[1].until)
    }
}
