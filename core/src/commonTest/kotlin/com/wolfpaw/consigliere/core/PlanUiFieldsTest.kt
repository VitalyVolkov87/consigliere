package com.wolfpaw.consigliere.core

import com.wolfpaw.consigliere.core.store.ProfileJson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Задача №39: состояние экрана «План» хранится в профиле; запись и чтение возвращают то же самое. */
class PlanUiFieldsTest {
    @Test fun roundTrip() {
        val p = Demo.profile.copy(demo = false, planChartOpen = false, planSetOrder = listOf("savings", "all"),
            planHidden = mapOf("all" to listOf("sav", "cap"), "loans" to listOf("prepay")))
        assertEquals(p, ProfileJson.read(ProfileJson.write(p)))
    }

    @Test fun defaultsNotWritten() {
        val text = ProfileJson.write(Demo.profile.copy(demo = false))
        assertTrue("planChartOpen" !in text && "planSetOrder" !in text && "planHidden" !in text)
        val back = ProfileJson.read(text)
        assertTrue(back.planChartOpen); assertEquals(emptyList(), back.planSetOrder); assertEquals(emptyMap(), back.planHidden)
    }
}
