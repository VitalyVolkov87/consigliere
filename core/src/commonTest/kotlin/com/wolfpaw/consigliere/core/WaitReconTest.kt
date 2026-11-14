package com.wolfpaw.consigliere.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Экономия закрытой части без сверки после её конца не переносится (решение Виталия, 14.11.2026). */
class WaitReconTest {
    private val start = Date(2026, 11, 6)
    private val today = Date(2026, 11, 14)
    private fun profile(recon: Map<String, Date>) = Demo.profile.copy(demo = false, planFrom = start, ops = emptyList(), reconciledOn = recon)

    @Test fun economyWaitsForReconciliation() {
        val n = Engine(profile(emptyMap())).now(today)
        val closed = n.parts.indices.filter { n.closed(it) }
        assertTrue(closed.isNotEmpty())
        // Ничего не перенесено, весь остаток закрытых частей ждёт сверки и входит в «осталось в месяце».
        assertTrue(n.moved.none { it.delta > 0 })
        assertEquals(closed.sumOf { n.partLeft(it) }, n.waiting)
        assertEquals(n.monthLife - n.spentMonth, n.monthLeft)
    }

    @Test fun afterReconciliationEconomyMoves() {
        val n = Engine(profile(mapOf("Карта" to today))).now(today)
        assertEquals(0L, n.waiting)
    }
}
