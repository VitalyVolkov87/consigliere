package com.wolfpaw.consigliere

import com.wolfpaw.consigliere.core.*
import com.wolfpaw.consigliere.ui.AppModel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Задача №5: правка данных кредита. Без истории условий ставка и платёж исправляются, с историей меняются только остаток и число. */
class LoanTermsModelTest {
    private fun model() = AppModel(null, { Demo.today }, Demo.profile.copy(demo = false))

    @Test fun fixWithoutHistoryChangesRateAndPayment() {
        val m = model()
        val l = m.profile.loans[1]
        m.fixLoan(1, l.balance, 1450, rub(20_000), 10)
        val fixed = m.profile.loans[1]
        assertEquals(1450, fixed.rateBp); assertEquals(rub(20_000), fixed.payment); assertEquals(10, fixed.day)
        assertEquals(l.balance, fixed.balance)
        assertTrue(fixed.terms.isEmpty())
    }

    @Test fun fixWithHistoryKeepsRateAndPayment() {
        val m = model()
        val l = m.profile.loans[1]
        m.changeLoanFrom(1, Date(2027, 1, 25), 1390, rub(19_000))
        val withHistory = m.profile.loans[1]
        m.fixLoan(1, rub(1), 1450, rub(20_000), 10)
        val after = m.profile.loans[1]
        assertEquals(l.rateBp, after.rateBp); assertEquals(l.payment, after.payment)
        assertEquals(withHistory.terms, after.terms)
        assertEquals(rub(1), after.balance); assertEquals(10, after.day)
    }
}
