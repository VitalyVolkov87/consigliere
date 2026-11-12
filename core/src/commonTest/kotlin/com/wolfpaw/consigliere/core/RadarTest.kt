package com.wolfpaw.consigliere.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RadarTest {
    private val base = Demo.profile.copy(demo = false, backupAt = Demo.today)

    /** Учебный пример: денег по дням хватает, радар молчит о деньгах. */
    @Test fun demoHasNoCashRisk() {
        val r = Radar.risks(Engine(base), Demo.today, Demo.today, Demo.today)
        assertTrue(r.none { it.kind == "short" || it.kind == "move" }, r.toString())
    }

    /** Крупный разовый платёж 22-го: своих денег не хватает до следующего прихода. */
    @Test fun bigBillBeforePaydayIsShort() {
        val p = base.copy(bills = base.bills + Bill("big", "Ремонт", rub(40_000), 22, from = YearMonth(2026, 11), until = YearMonth(2026, 11)))
        val r = Radar.risks(Engine(p), Demo.today, Demo.today, Demo.today)
        val s = r.first { it.kind == "short" }
        assertEquals(Date(2026, 11, 22), s.date)
        assertTrue(s.amount > 0)
    }

    /** Платёж с наличных больше, чем там есть, а на карте денег много — нужен перевод, а не тревога. */
    @Test fun cashAccountNeedsTransfer() {
        val p = base.copy(bills = base.bills + Bill("c", "Кружок", rub(5_000), 21, from = YearMonth(2026, 11), until = YearMonth(2026, 11), account = "Наличные"))
        val r = Radar.risks(Engine(p), Demo.today, Demo.today, Demo.today)
        assertTrue(r.none { it.kind == "short" }, r.toString())
        val m = r.first { it.kind == "move" }
        assertEquals(Date(2026, 11, 21), m.date); assertEquals(rub(2_000), m.amount)
        val days = Radar.cash(Engine(p), Demo.today)
        assertEquals(rub(3_000) - rub(5_000), days.first { it.date == Date(2026, 11, 21) }.byAccount["Наличные"])
    }

    @Test fun staleAndBackup() {
        val r = Radar.risks(Engine(base), Demo.today, Date(2026, 10, 20), null)
        assertTrue(r.any { it.kind == "stale" } && r.any { it.kind == "backup" })
    }
}
