package com.wolfpaw.consigliere.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AccountEditsTest {
    private val p = Demo.profile

    @Test fun renameKeepsHistoryAndLinks() {
        val q = AccountEdits.rename(p, "Вклад", "Вклад 14%")
        assertTrue(q.accounts.any { it.name == "Вклад 14%" } && q.accounts.none { it.name == "Вклад" })
        assertTrue(q.goals.none { it.account == "Вклад" })
        val before = Engine(p).balances(Demo.today).first { it.name == "Вклад" }.balance
        val after = Engine(q).balances(Demo.today).first { it.name == "Вклад 14%" }.balance
        assertEquals(before, after)
    }

    @Test fun renameCardRenamesLoan() {
        val q = AccountEdits.rename(p, "Кредитка", "Карта Банка")
        assertTrue(q.loans.any { it.name == "Карта Банка" })
        assertEquals(Engine(p).now(Demo.today).cardDebt, Engine(q).now(Demo.today).cardDebt)
    }

    @Test fun duplicateNameRejected() {
        assertFalse(AccountEdits.nameFree(p, " карта "))
        assertTrue(AccountEdits.nameFree(p, "Карта", except = "Карта"))
    }

    @Test fun newAccountShowsEnteredBalanceToday() {
        val q = AccountEdits.add(p, Account("Копилка", Account.Kind.SAVINGS, rub(5_000)), Demo.today)
        assertEquals(rub(5_000), Engine(q).balances(Demo.today).first { it.name == "Копилка" }.balance)
        // Первый свой счёт получает плановые доходы и платежи: введённое всё равно совпадает на сегодня.
        val bare = p.copy(accounts = p.accounts.filter { it.kind != Account.Kind.OWN }, ops = emptyList())
        val r = AccountEdits.add(bare, Account("Зарплатная", Account.Kind.OWN, rub(12_000)), Demo.today)
        assertEquals(rub(12_000), Engine(r).balances(Demo.today).first { it.name == "Зарплатная" }.balance)
    }

    @Test fun closeMovesToArchive() {
        val q = AccountEdits.close(p, "Подушка")
        assertTrue(q.accounts.none { it.name == "Подушка" } && q.closedAccounts.any { it.name == "Подушка" })
        assertEquals(null, q.cushionAccount)
        val back = com.wolfpaw.consigliere.core.store.ProfileJson.read(com.wolfpaw.consigliere.core.store.ProfileJson.write(q))
        assertEquals(q, back)
    }
}
