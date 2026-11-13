package com.wolfpaw.consigliere

import com.wolfpaw.consigliere.core.*
import com.wolfpaw.consigliere.ui.JobDraft
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Мастер («Все настройки работы») не должен терять историю условий (задача №2). */
class WizardTest {
    private val today = Demo.today          // 18 ноября 2026
    private val from = today.ym.first       // условия мастера действуют с начала месяца

    /** Индексация с 1 декабря, потом мастер меняет день аванса: запись с 1 декабря цела. */
    @Test fun wizardKeepsFutureRecord() {
        val job = Demo.job.indexedFrom(Date(2026, 12, 1), 500)
        val draft = JobDraft.from(job, today)
        draft.advDay = 20
        val out = draft.job(from)
        assertEquals(listOf(Date(2026, 3, 1), Date(2026, 11, 1), Date(2026, 12, 1)), out.terms.map { it.from })
        assertEquals(20, out.terms[1].advanceDay)
        assertEquals(job.terms[1], out.terms[2])
        assertTrue(out.terms[2].raiseForAll)
    }

    /** Мастер открыт и закрыт без правок: все записи остаются как были, в том числе с признаком «для всех». */
    @Test fun untouchedWizardKeepsHistory() {
        val job = Demo.job.indexedFrom(Date(2026, 12, 1), 500)
        assertEquals(job.terms, JobDraft.from(job, today).job(from).terms)
    }

    /** Дробные проценты не обрезаются: 16,5% остаются 16,5%, запись не считается изменённой. */
    @Test fun fractionalPercentsSurvive() {
        val t = Demo.job.terms.first().copy(northBp = 1650, bonuses = listOf(Bonus("Ежемесячная", 1250)))
        val job = Demo.job.copy(terms = listOf(t), startedAt = Date(2020, 5, 12))
        val draft = JobDraft.from(job, today)
        assertEquals("16,5", draft.north)
        assertEquals("12,5", draft.monthlyPct)
        val out = draft.job(from)
        assertEquals(job.terms, out.terms)
        assertEquals(Date(2020, 5, 12), out.startedAt)
    }
}
