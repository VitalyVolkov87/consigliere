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

class BillTest {
    @Test fun quarterlyAndYearly() {
        val q = Bill("q", "Страховка", rub(3_000), 15, from = YearMonth(2026, 11), every = 3)
        assertTrue(q.active(YearMonth(2026, 11)) && q.active(YearMonth(2027, 2)) && q.active(YearMonth(2027, 5)))
        assertFalse(q.active(YearMonth(2026, 12)) || q.active(YearMonth(2027, 1)) || q.active(YearMonth(2026, 10)))
        val y = Bill("y", "Налог на машину", rub(4_000), 1, from = YearMonth(2026, 12), every = 12)
        assertTrue(y.active(YearMonth(2027, 12)) && !y.active(YearMonth(2027, 11)))
    }

    @Test fun billFromOtherAccount() {
        val p = Demo.profile.copy(bills = Demo.profile.bills + Bill("n", "Кружок", rub(1_000), 20, "Дети", account = "Наличные"))
        val b = Engine(p).balances(Date(2026, 11, 21))
        val base = Engine(Demo.profile).balances(Date(2026, 11, 21))
        assertEquals(base.first { it.name == "Наличные" }.balance - rub(1_000), b.first { it.name == "Наличные" }.balance)
        assertEquals(base.first { it.name == "Карта" }.balance, b.first { it.name == "Карта" }.balance)
        val back = com.wolfpaw.consigliere.core.store.ProfileJson.read(com.wolfpaw.consigliere.core.store.ProfileJson.write(p.copy(bills = p.bills + Bill("q", "Q", 1, 1, from = YearMonth(2026, 11), every = 3))))
        assertEquals(p.bills.size + 1, back.bills.size); assertEquals(3, back.bills.last().every); assertEquals("Наличные", back.bills.first { it.id == "n" }.account)
    }
}
