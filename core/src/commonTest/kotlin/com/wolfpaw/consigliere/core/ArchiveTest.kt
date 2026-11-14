package com.wolfpaw.consigliere.core

import com.wolfpaw.consigliere.core.store.ProfileJson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Архив «Моих данных» (задача №20): закрытие работы и кредита датой, возврат из архива, чтение и запись новых полей. */
class ArchiveTest {
    private val nov = YearMonth(2026, 11)
    private val job = Job("j", "Работа", listOf(JobTerms(Date(2026, 1, 1), rub(100_000), advanceDay = 25, salaryDay = 10)))
    private fun profile(vararg loans: Loan) = Profile(demo = false, startMonth = nov, reserveStart = rub(500_000), jobs = listOf(job), loans = loans.toList())
    private fun pays(p: Profile, ym: YearMonth) = Engine(p).jobPayments(p.jobs[0], ym)

    // ---------- Кредит ----------

    // Кредит 100 000 под 0%, платёж 10 000 каждого 25-го. Закрыт 10 января 2027: платежи 25 ноября и 25 декабря идут,
    // 25 января уже нет. Остаток 80 000 после декабря никто не платит.
    private val loan = Loan("Кредит", rub(100_000), 0, rub(10_000), 25)

    @Test fun closedLoanKeepsPastPayments() {
        val open = profile(loan)
        val shut = ArchiveEdits.closeLoan(open, 0, Date(2027, 1, 10))
        assertTrue(shut.loans[0].closedByUser)
        val a = Engine(open).loanMonths.take(4).map { it.pays[0] }
        val b = Engine(shut).loanMonths.take(4).map { it.pays[0] }
        assertEquals(listOf(rub(10_000), rub(10_000), rub(10_000), rub(10_000)), a)
        assertEquals(listOf(rub(10_000), rub(10_000), 0L, 0L), b)
        assertTrue(Engine(shut).fixed(YearMonth(2027, 1)).none { it.ref == "loan:0" })
        assertTrue(Engine(shut).fixed(YearMonth(2026, 12)).any { it.ref == "loan:0" })
    }

    @Test fun cardAndClosedLoanCannotBeClosed() {
        val shut = ArchiveEdits.closeLoan(profile(loan), 0, Date(2027, 1, 10))
        assertEquals(shut, ArchiveEdits.closeLoan(shut, 0, Date(2027, 3, 1)))
        val card = profile(loan).copy(accounts = listOf(Account("Кредит", Account.Kind.CARD, 0)))
        assertEquals(card, ArchiveEdits.closeLoan(card, 0, Date(2027, 1, 10)))
    }

    @Test fun returnLoanOpensNewFromDate() {
        val shut = ArchiveEdits.closeLoan(profile(loan), 0, Date(2027, 1, 10))
        assertTrue(ArchiveEdits.loanReturnable(shut, 0))
        // Вернули 10 марта с долгом 50 000: платёж 25 марта 10 000, остаток 40 000. Январь и февраль без платежей, прошлое прежнее.
        val back = ArchiveEdits.returnLoan(shut, 0, Date(2027, 3, 10), rub(50_000))
        assertEquals("Кредит · снова", back.loans[1].name)
        val e = Engine(back)
        assertEquals(listOf(0L, 0L, rub(10_000)), e.loanMonths.drop(2).take(3).map { it.pays[0] + it.pays[1] }.let { listOf(it[0], it[1], it[2]) })
        assertEquals(rub(40_000), e.loanMonths.first { it.ym == YearMonth(2027, 3) }.balances[1])
        assertEquals(Engine(shut).loanMonths.take(2).map { it.pays[0] }, e.loanMonths.take(2).map { it.pays[0] })
        // Рефинансированный кредит вернуть нельзя: его закрыл не человек.
        assertFalse(ArchiveEdits.loanReturnable(profile(loan.copy(closedOn = Date(2027, 1, 10))), 0))
    }

    // ---------- Работа ----------

    @Test fun endedJobStopsPayments() {
        val open = profile()
        val ended = ArchiveEdits.endJob(open, "j", Date(2027, 1, 31))
        // Январь отработан целиком: зарплата за январь (10 февраля) такая же, как без закрытия.
        assertEquals(pays(open, YearMonth(2027, 2)).filter { it.title == "Зарплата за январь" }, pays(ended, YearMonth(2027, 2)))
        // Март: зарплаты за январь уже пришла, февраль и дальше не оплачиваются.
        assertTrue(pays(ended, YearMonth(2027, 3)).isEmpty())
        assertTrue(pays(ended, YearMonth(2027, 6)).isEmpty())
        assertTrue(pays(open, YearMonth(2027, 3)).isNotEmpty())
        // Прошлое не меняется: ноябрь и декабрь 2026.
        assertEquals(pays(open, YearMonth(2026, 12)), pays(ended, YearMonth(2026, 12)))
        assertTrue(ArchiveEdits.jobArchived(ended.jobs[0], Date(2027, 2, 1)))
        assertFalse(ArchiveEdits.jobArchived(ended.jobs[0], Date(2027, 1, 31)))
    }

    @Test fun jobEndedInMiddleOfMonthPaysPart() {
        val open = profile()
        val ended = ArchiveEdits.endJob(open, "j", Date(2027, 1, 15))
        val full = pays(open, YearMonth(2027, 2)).first { it.title == "Зарплата за январь" }
        val part = pays(ended, YearMonth(2027, 2)).first { it.title == "Зарплата за январь" }
        // Работа до 15 января: аванс (дни 1–15) выплачен полностью, остаток зарплаты меньше полного (в этом случае 0).
        assertTrue(full.gross > 0 && part.gross < full.gross)
        assertEquals(pays(open, YearMonth(2027, 1)).filter { it.title == "Аванс за январь" }, pays(ended, YearMonth(2027, 1)).filter { it.title == "Аванс за январь" })
    }

    @Test fun returnJobSkipsGap() {
        val ended = ArchiveEdits.endJob(profile(), "j", Date(2027, 1, 31))
        val back = ArchiveEdits.returnJob(ended, "j", Date(2027, 3, 1))
        assertNull(back.jobs[0].endedOn)
        assertEquals(listOf(UnpaidLeave(Date(2027, 2, 1), Date(2027, 2, 28))), back.jobs[0].unpaid)
        // Зарплата за март приходит 10 апреля, за февраль нет оплаты, январь прежний.
        assertTrue(pays(back, YearMonth(2027, 4)).any { it.title == "Зарплата за март" && it.gross > 0 })
        assertEquals(pays(ended, YearMonth(2027, 2)).filter { it.gross > 0 }, pays(back, YearMonth(2027, 2)).filter { it.gross > 0 })
    }

    // ---------- Запись и чтение ----------

    @Test fun newFieldsRoundTrip() {
        val p = ArchiveEdits.closeLoan(ArchiveEdits.endJob(profile(loan), "j", Date(2027, 1, 31)), 0, Date(2027, 1, 10))
        val json = ProfileJson.write(p)
        assertEquals(p, ProfileJson.read(json))
        assertTrue(json.contains("endedOn") && json.contains("closedByUser"))
        // Значение по умолчанию в файл не пишется, старый файл читается.
        val plain = ProfileJson.write(profile(loan))
        assertFalse(plain.contains("endedOn") || plain.contains("closedByUser"))
        assertEquals(profile(loan), ProfileJson.read(plain))
    }
}
