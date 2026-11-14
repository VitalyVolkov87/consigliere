package com.wolfpaw.consigliere.core

import com.wolfpaw.consigliere.core.store.ProfileJson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Задача №33: счёт списания кредита и три способа ввода кредита (FIN-PAYOFF).
 *
 * Проверочный кредит: 120 000 ₽ под 12% на 12 месяцев, платёж 25-го, выдан 25 января 2026. Месячная ставка 1%.
 * Аннуитет: 120 000 × 0,01 / (1 − 1,01^−12) = 10 661,8546, платёж до копейки — 10 661,86 (меньший 10 661,85 за 12 платежей не закроет).
 * Первый платёж 25 февраля: проценты 120 000 × 1% = 1 200,00; долг после него 120 000 + 1 200 − 10 661,86 = 110 538,14.
 * Дальше проценты по остатку: 1 105,38 → долг 100 981,66; 1 009,82 → 91 329,62; 913,30 → 81 580,66; 815,81 → 71 735,01
 * (после пятого платежа, 25 июня; закрытая форма: 10 661,8546 × (1 − 1,01^−7) / 0,01 = 71 735,0).
 * После девятого (25 октября) долг 31 356,32; после десятого 21 008,02.
 */
class LoanEntryTest {
    private val base = Demo.profile.copy(demo = false)
    private val feb27 = YearMonth(2027, 2)
    private fun flow(ref: String, kind: Flow.Kind = Flow.Kind.LOAN) = Flow(Date(2026, 12, 25), "x", rub(1_000), kind, ref)

    private fun issued(planStart: YearMonth) = issuedLoan("Ипотека", rub(120_000), Date(2026, 1, 25), 1200, 12, 25, planStart)

    // ---------- счёт списания ----------

    @Test fun movesTakeLoanAccount() {
        // Потребкредит (номер 1) списывается с «Наличные»; Кредитка (номер 0) без счёта — с основного «Карта».
        val p = base.copy(loans = base.loans.mapIndexed { i, l -> if (i == 1) l.copy(account = "Наличные") else l },
            prepayOnce = listOf(OncePrepay("o1", Date(2026, 12, 25), 1, rub(1_000)), OncePrepay("o2", Date(2026, 12, 25), 1, rub(1_000), "Вклад")))
        val e = Engine(p)
        assertEquals(listOf("Наличные" to -rub(1_000)), e.moves(flow("loan:1")))
        assertEquals(listOf("Наличные" to -rub(1_000)), e.moves(flow("prepay:1", Flow.Kind.PREPAY)))
        assertEquals(listOf("Наличные" to -rub(1_000)), e.moves(flow("loanclose:1")))
        // Разовая досрочка без своего счёта идёт со счёта кредита, со своим счётом — с него.
        assertEquals(listOf("Наличные" to -rub(1_000)), e.moves(flow("once:o1", Flow.Kind.PREPAY)))
        assertEquals(listOf("Вклад" to -rub(1_000)), e.moves(flow("once:o2", Flow.Kind.PREPAY)))
        // Без счёта списания — первый свой счёт, как раньше.
        assertEquals(listOf("Карта" to -rub(1_000)), e.moves(flow("loan:0")))
        assertEquals(listOf("Карта" to -rub(1_000)), e.moves(flow("prepay:0", Flow.Kind.PREPAY)))
    }

    @Test fun unknownLoanAccountFallsBackToMain() {
        val p = base.copy(loans = base.loans.mapIndexed { i, l -> if (i == 1) l.copy(account = "Нет такого") else l })
        assertEquals(listOf("Карта" to -rub(1_000)), Engine(p).moves(flow("loan:1")))
    }

    @Test fun accountRenameAndCloseUpdateLoan() {
        val p = base.copy(loans = base.loans.mapIndexed { i, l -> if (i == 1) l.copy(account = "Наличные") else l })
        val renamed = AccountEdits.rename(p, "Наличные", "Кошелёк")
        assertEquals("Кошелёк", renamed.loans[1].account)
        assertNull(renamed.loans[0].account)
        assertNull(AccountEdits.close(p, "Наличные").loans[1].account)
    }

    // ---------- действующий, с даты выдачи ----------

    @Test fun annuityMatchesHandNumbers() {
        assertEquals(1_066_186L, annuityFor(rub(120_000), 1200, 12, Date(2026, 1, 25), 25))
    }

    @Test fun issuedLoanBalanceAtPlanStartFollowsSchedule() {
        // План с июля 2026: платежи с февраля по июнь (пять), долг на начало плана 71 735,01.
        val l = issued(YearMonth(2026, 7))
        assertEquals(LoanMode.ISSUED, l.mode)
        assertEquals(1_066_186L, l.payment)
        assertEquals(7_173_501L, l.balance)
        assertNull(l.startsOn)
        val h = l.history(YearMonth(2026, 7))
        // Январь (месяц выдачи) без платежа, дальше февраль-июнь.
        assertEquals(6, h.size)
        assertEquals(0L, h.first().pays[0])
        val feb = h.first { it.ym == YearMonth(2026, 2) }
        assertEquals(120_000L, feb.ints[0])
        assertEquals(1_066_186L, feb.pays[0])
        assertEquals(11_053_814L, feb.balances[0])
        assertEquals(7_173_501L, h.last().balances[0])
        // План с ноября 2026: девять платежей, долг 31 356,32; платёж ноября оставляет 21 008,02.
        val n = issued(YearMonth(2026, 11))
        assertEquals(3_135_632L, n.balance)
        val e = Engine(base.copy(loans = listOf(n), prepay = 0))
        assertEquals(2_100_802L, e.loanMonths.first().balances[0])
        assertEquals(1_066_186L, e.loanMonths.first().pays[0])
    }

    @Test fun issuedLoanChangedFromPastDateRecalcsBalance() {
        // С 25 мая платёж 12 000: после февраля, марта, апреля долг 91 329,62; май: +913,30 −12 000 = 80 242,92; июнь: +802,43 −12 000 = 69 045,35.
        val l = issued(YearMonth(2026, 7)).changedFrom(Date(2026, 5, 25), payment = rub(12_000)).settled(YearMonth(2026, 7))
        assertEquals(6_904_535L, l.balance)
        assertEquals(1_200_000L, l.history(YearMonth(2026, 7)).last().pays[0])
    }

    @Test fun issuedInPlanFirstMonthOpensByIssueDate() {
        // Выдан в месяце начала плана: платежей до плана нет, долг — вся сумма, платёж строго после выдачи.
        val l = issuedLoan("Новый", rub(120_000), Date(2026, 11, 5), 1200, 12, 25, YearMonth(2026, 11))
        assertEquals(rub(120_000), l.balance)
        assertEquals(Date(2026, 11, 5), l.startsOn)
        assertTrue(l.history(YearMonth(2026, 11)).isEmpty())
    }

    // ---------- новый кредит ----------

    private fun planned(purpose: String, acc: String? = "Наличные") =
        plannedLoan("Ремонт", rub(120_000), Date(2027, 2, 25), 1200, 12, 25, purpose, "Дом", account = acc)

    @Test fun plannedLoanHasNoDebtBeforeDate() {
        val p = base.copy(loans = base.loans + planned(LoanEntry.BUY))
        val e = Engine(p)
        val i = 2
        assertEquals(LoanMode.PLANNED, p.loans[i].mode)
        assertEquals(0L, e.loanMonths.first { it.ym == YearMonth(2027, 1) }.balances[i])
        assertEquals(0L, e.loanDebt(i, Date(2027, 2, 24)).total)
        // В день получения долг — вся сумма, платежа в феврале нет.
        assertEquals(rub(120_000), e.loanDebt(i, Date(2027, 2, 25)).total)
        assertEquals(0L, e.loanMonths.first { it.ym == feb27 }.pays[i])
    }

    @Test fun plannedLoanFirstPaymentInAMonth() {
        // Получен 25 февраля, платёж 25-го: первый платёж 25 марта, проценты 1 200,00, долг 110 538,14.
        val e = Engine(base.copy(loans = base.loans + planned(LoanEntry.BUY)))
        val mar = e.loanMonths.first { it.ym == YearMonth(2027, 3) }
        assertEquals(1_066_186L, mar.pays[2])
        assertEquals(120_000L, mar.ints[2])
        assertEquals(11_053_814L, mar.balances[2])
        assertTrue(e.fixed(YearMonth(2027, 3)).any { it.ref == "loan:2" && it.date == Date(2027, 3, 25) })
    }

    @Test fun plannedBuyAddsIncomeAndSameSpendOnDate() {
        val e0 = Engine(base)
        val e = Engine(base.copy(loans = base.loans + planned(LoanEntry.BUY)))
        val inc = e.incomes(feb27).single { it.ref == "loanin:2" }
        val buy = e.fixed(feb27).single { it.ref == "loanbuy:2" }
        assertEquals(Date(2027, 2, 25), inc.date); assertEquals(rub(120_000), inc.amount)
        assertEquals(Date(2027, 2, 25), buy.date); assertEquals(rub(120_000), buy.amount)
        assertEquals("Покупка: Дом", buy.title)
        // Деньги на жизнь в феврале не меняются: приход и трата равны (остальное в феврале то же, платежа по новому кредиту нет).
        assertEquals(e0.incomes(feb27).sumOf { it.amount } + rub(120_000), e.incomes(feb27).sumOf { it.amount })
        assertEquals(e0.fixed(feb27).sumOf { it.amount } + rub(120_000), e.fixed(feb27).sumOf { it.amount })
        // По счетам: деньги пришли на «Наличные» и ушли с них же.
        assertEquals(listOf("Наличные" to rub(120_000)), e.moves(inc))
        assertEquals(listOf("Наличные" to -rub(120_000)), e.moves(buy))
    }

    @Test fun plannedCashAddsOnlyIncome() {
        val e0 = Engine(base)
        val e = Engine(base.copy(loans = base.loans + planned(LoanEntry.CASH, acc = null)))
        assertTrue(e.fixed(feb27).none { it.ref == "loanbuy:2" })
        assertEquals(e0.incomes(feb27).sumOf { it.amount } + rub(120_000), e.incomes(feb27).sumOf { it.amount })
        assertEquals(e0.fixed(feb27).sumOf { it.amount }, e.fixed(feb27).sumOf { it.amount })
        // Без счёта деньги идут на основной свой счёт.
        assertEquals(listOf("Карта" to rub(120_000)), e.moves(e.incomes(feb27).single { it.ref == "loanin:2" }))
    }

    @Test fun existingLoansUnchangedByEntryFields() {
        // Кредиты без новых полей (учебный пример, рефинансирование) приходов и трат не создают.
        val e = Engine(base)
        assertTrue(base.loans.none { it.paysOut })
        for (m in e.months) {
            assertTrue(e.incomes(m).none { it.ref.startsWith("loanin:") })
            assertTrue(e.fixed(m).none { it.ref.startsWith("loanbuy:") })
        }
    }

    // ---------- сохранение ----------

    @Test fun roundTrip() {
        val loans = listOf(
            base.loans[0].copy(account = "Наличные"),
            issued(YearMonth(2026, 11)),
            planned(LoanEntry.BUY),
            plannedLoan("Деньги", rub(50_000), Date(2027, 3, 10), 1500, 6, 10, LoanEntry.CASH),
        )
        val p = base.copy(loans = loans)
        val back = ProfileJson.read(ProfileJson.write(p))
        assertEquals(p, back)
        assertEquals("Дом", back.loans[2].purposeCategory)
        assertEquals(Date(2026, 1, 25), back.loans[1].issuedOn)
        assertEquals(12, back.loans[1].termMonths)
    }

    @Test fun defaultsAreNotWritten() {
        val json = ProfileJson.write(base)
        for (k in listOf("issuedOn", "termMonths", "purpose", "purposeCategory")) assertFalse(json.contains("\"$k\""), k)
    }
}
