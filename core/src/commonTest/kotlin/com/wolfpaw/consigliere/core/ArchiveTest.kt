package com.wolfpaw.consigliere.core

import com.wolfpaw.consigliere.core.store.ProfileJson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Архив «Моих данных» (задача №20): закрытие работы и кредита датой, возврат из архива, чтение и запись новых полей. */
class ArchiveTest {
    private val nov = YearMonth(2026, 11)
    private val job = Job("j", "Работа", listOf(JobTerms(Date(2026, 1, 1), rub(100_000), advanceDay = 25, salaryDay = 10)))
    private fun profile(vararg loans: Loan) = Profile(demo = false, startMonth = nov, reserveStart = rub(500_000), jobs = listOf(job), loans = loans.toList())
    private fun pays(p: Profile, ym: YearMonth) = Engine(p).jobPayments(p.jobs[0], ym)
    private fun withJob(j: Job) = profile().copy(jobs = listOf(j))
    private fun allPays(p: Profile) = Engine(p).let { e -> e.months.flatMap { e.jobPayments(p.jobs[0], it) } }
    private val feb = YearMonth(2027, 2)
    private val mar = YearMonth(2027, 3)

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

    // дата: окончательный расчёт в последний рабочий день (ст. 140 ТК, решение тим-лида, №16)
    @Test fun endedJobStopsPayments() {
        val open = profile()
        val ended = ArchiveEdits.endJob(open, "j", Date(2027, 1, 31), Date(2027, 1, 5))
        // Январь отработан целиком: зарплата за январь такая же, как без закрытия, но приходит в последний день, 31 января (окончательный расчёт, ст. 140 ТК), а не 10 февраля.
        val jan = pays(open, YearMonth(2027, 2)).single { it.title == "Зарплата за январь" }
        assertEquals(jan.copy(date = Date(2027, 1, 31)), pays(ended, YearMonth(2027, 1)).single { it.title == "Зарплата за январь" })
        assertTrue(pays(ended, YearMonth(2027, 2)).isEmpty())
        // Март: зарплата за январь уже пришла, февраль и дальше не оплачиваются.
        assertTrue(pays(ended, YearMonth(2027, 3)).isEmpty())
        assertTrue(pays(ended, YearMonth(2027, 6)).isEmpty())
        assertTrue(pays(open, YearMonth(2027, 3)).isNotEmpty())
        // Прошлое не меняется: ноябрь и декабрь 2026.
        assertEquals(pays(open, YearMonth(2026, 12)), pays(ended, YearMonth(2026, 12)))
        assertTrue(ArchiveEdits.jobArchived(ended.jobs[0], Date(2027, 2, 1)))
        assertFalse(ArchiveEdits.jobArchived(ended.jobs[0], Date(2027, 1, 31)))
    }

    // дата: окончательный расчёт в последний рабочий день (ст. 140 ТК, решение тим-лида, №16)
    @Test fun jobEndedInMiddleOfMonthPaysPart() {
        val open = profile()
        val ended = ArchiveEdits.endJob(open, "j", Date(2027, 1, 15), Date(2027, 1, 5))
        val full = pays(open, YearMonth(2027, 2)).first { it.title == "Зарплата за январь" }
        val part = pays(ended, YearMonth(2027, 1)).first { it.title == "Зарплата за январь" }
        // Последний день 15 января раньше дня аванса (25-го): аванса нет, всё заработанное приходит в последний день, 15 января.
        // Январь 2027: норма 15 дней (праздники 1 и 4–8 января), отработаны 11–15 января, 5 дней: 100 000 × 5 / 15 = 33 333,33.
        assertEquals(0L, pays(ended, YearMonth(2027, 1)).first { it.title == "Аванс за январь" }.gross)
        assertEquals(3_333_333L, part.gross)
        assertTrue(full.gross > part.gross)
    }

    // дата: окончательный расчёт в последний рабочий день (ст. 140 ТК, решение тим-лида, №16)
    @Test fun returnJobSkipsGap() {
        val ended = ArchiveEdits.endJob(profile(), "j", Date(2027, 1, 31), Date(2027, 1, 5))
        val back = ArchiveEdits.returnJob(ended, "j", Date(2027, 3, 1), Date(2027, 2, 15))
        assertNull(back.jobs[0].endedOn)
        assertEquals(listOf(UnpaidLeave(Date(2027, 2, 1), Date(2027, 2, 28))), back.jobs[0].unpaid)
        // Зарплата за март приходит 10 апреля, за февраль нет оплаты, январь прежний по сумме (после возврата без окончания она приходит 10 февраля).
        assertTrue(pays(back, YearMonth(2027, 4)).any { it.title == "Зарплата за март" && it.gross > 0 })
        assertEquals(pays(ended, YearMonth(2027, 1)).first { it.title == "Зарплата за январь" }.gross, pays(back, YearMonth(2027, 2)).first { it.title == "Зарплата за январь" }.gross)
    }

    // 1. Отпуска и больничные после последнего рабочего дня. Работа закончилась 31 января 2027.
    @Test fun leavesAfterEndAreDroppedOrCut() {
        val end = Date(2027, 1, 31)
        fun ended(j: Job) = ArchiveEdits.endJob(withJob(j), "j", end, Date(2027, 1, 5))
        val plain = ended(job)
        // Отпуск целиком после последнего дня и больничный после него не приходят.
        val after = ended(job.copy(vacations = listOf(Vacation(Date(2027, 2, 8), Date(2027, 2, 21))), sick = listOf(SickLeave(Date(2027, 2, 3), Date(2027, 2, 10)))))
        assertEquals(allPays(plain), allPays(after))
        assertTrue(Engine(after).vacationPays(after.jobs[0]).isEmpty() && Engine(after).sickPays(after.jobs[0]).isEmpty())
        // Отпуск 25 января - 5 февраля обрезается по 31 января: 7 дней, выплаты как у отпуска 25-31 января.
        val cut = ended(job.copy(vacations = listOf(Vacation(Date(2027, 1, 25), Date(2027, 2, 5))), sick = listOf(SickLeave(Date(2027, 1, 28), Date(2027, 2, 4)))))
        val whole = ended(job.copy(vacations = listOf(Vacation(Date(2027, 1, 25), Date(2027, 1, 31))), sick = listOf(SickLeave(Date(2027, 1, 28), Date(2027, 1, 31)))))
        assertEquals(7, Engine(cut).vacationPays(cut.jobs[0]).single().days)
        assertEquals(Date(2027, 1, 31), Engine(cut).vacationPays(cut.jobs[0]).single().vacation.end)
        assertEquals(4, Engine(cut).sickPays(cut.jobs[0]).single().leave.days)
        assertEquals(allPays(whole), allPays(cut))
        assertTrue(allPays(cut).any { it.title == "Отпускные" })
    }

    // 2. Работа закончилась раньше дня аванса: аванса нет. Последний день 3 февраля 2027, аванс 40% оклада, день аванса 25-е.
    // Февраль 2027: норма 19 дней (праздники 22 и 23 февраля, суббота 20-го рабочая), отработаны 1-3 февраля:
    // 100 000 × 3 / 19 = 15 789,47 (1 578 947 коп). Раньше: аванс 40 000 приходил из ничего, зарплата уходила в минус.
    // дата: окончательный расчёт в последний рабочий день (ст. 140 ТК, решение тим-лида, №16)
    @Test fun noAdvanceIfEndedBeforeAdvanceDay() {
        val j = job.copy(terms = listOf(JobTerms(Date(2026, 1, 1), rub(100_000), advanceDay = 25, salaryDay = 10, advancePctBp = 4000)))
        val ended = ArchiveEdits.endJob(withJob(j), "j", Date(2027, 2, 3), Date(2027, 2, 1))
        val adv = pays(ended, feb).first { it.title == "Аванс за февраль" }
        val sal = pays(ended, feb).first { it.title == "Зарплата за февраль" }   // приходит в последний день, 3 февраля
        assertEquals(0L, adv.gross)
        assertEquals(1_578_947L, sal.gross)
        // Январь прежний: аванс 40 000 уже был.
        assertEquals(rub(40_000), pays(ended, YearMonth(2027, 1)).first { it.title == "Аванс за январь" }.gross)
    }

    // 2б. Аванс уже пришёл (5 февраля, 40% = 40 000), последний день 8 февраля: заработано 6 дней, 100 000 × 6 / 19 = 31 578,95
    // (3 157 895 коп) меньше аванса. Зарплата за месяц 0, не ниже; переплата 8 421,05 не взыскивается (ст. 137 ТК), НДФЛ не меньше нуля.
    // дата: окончательный расчёт в последний рабочий день (ст. 140 ТК, решение тим-лида, №16)
    @Test fun salaryNeverBelowZero() {
        val j = job.copy(terms = listOf(JobTerms(Date(2026, 1, 1), rub(100_000), advanceDay = 5, salaryDay = 10, advancePctBp = 4000)))
        val ended = ArchiveEdits.endJob(withJob(j), "j", Date(2027, 2, 8), Date(2027, 2, 6))
        assertEquals(rub(40_000), pays(ended, feb).first { it.title == "Аванс за февраль" }.gross)
        val sal = pays(ended, feb).first { it.title == "Зарплата за февраль" }
        assertEquals(0L, sal.gross)
        assertEquals(0L, sal.ndfl)
    }

    // 4. Закрытие датой до 15-го, когда аванс уже выплачен. День аванса 5-е, оплата дней 1-15: февраль 2027, рабочих 1-15 февраля 11,
    // 100 000 × 11 / 19 = 57 894,74 (5 789 474 коп). Сегодня 8 февраля, последний день 10-е (заработано 8 дней = 42 105,26).
    // Аванс 5 февраля уже пришёл и не пересчитывается; зарплата за месяц 0 (переплата 15 789,48 не взыскивается).
    // дата: окончательный расчёт в последний рабочий день (ст. 140 ТК, решение тим-лида, №16)
    @Test fun paidAdvanceStaysWhenClosedBefore15th() {
        val j = job.copy(terms = listOf(JobTerms(Date(2026, 1, 1), rub(100_000), advanceDay = 5, salaryDay = 10)))
        val paid = ArchiveEdits.endJob(withJob(j), "j", Date(2027, 2, 10), Date(2027, 2, 8))
        assertEquals(5_789_474L, pays(paid, feb).first { it.title == "Аванс за февраль" }.gross)
        assertEquals(0L, pays(paid, feb).first { it.title == "Зарплата за февраль" }.gross)
        // Закрыли 3 февраля, до дня аванса: аванс ещё впереди и считается по дням до окончания: 8 дней = 42 105,26 (4 210 526 коп).
        val early = ArchiveEdits.endJob(withJob(j), "j", Date(2027, 2, 10), Date(2027, 2, 3))
        assertEquals(4_210_526L, pays(early, feb).first { it.title == "Аванс за февраль" }.gross)
        assertEquals(0L, pays(early, feb).first { it.title == "Зарплата за февраль" }.gross)
    }

    // 3. Возврат работы не раньше сегодняшнего дня: прошлое не переписывается.
    @Test fun returnJobNotInThePast() {
        val ended = ArchiveEdits.endJob(profile(), "j", Date(2027, 1, 31), Date(2027, 1, 5))
        assertFailsWith<IllegalArgumentException> { ArchiveEdits.returnJob(ended, "j", Date(2027, 2, 10), Date(2027, 3, 1)) }
        assertFailsWith<IllegalArgumentException> { ArchiveEdits.returnJob(ended, "j", Date(2027, 1, 31), Date(2027, 1, 20)) }
        // С сегодняшнего дня можно.
        assertNull(ArchiveEdits.returnJob(ended, "j", Date(2027, 3, 1), Date(2027, 3, 1)).jobs[0].endedOn)
    }

    // 5. Закрытие кредита датой гасит остаток. Кредит 100 000 под 0%, платёж 10 000 каждого 25-го с ноября 2026: после 25 декабря долг
    // 80 000. Закрыт 10 января 2027: в этот день строка «Погашение «Кредит»» на 80 000, платёж 25 января не идёт.
    // Расходы января больше, чем без закрытия: 80 000 вместо платежа 10 000, разница 70 000.
    @Test fun closedLoanRepaysDebt() {
        val open = profile(loan)
        val shut = ArchiveEdits.closeLoan(open, 0, Date(2027, 1, 10))
        val jan = YearMonth(2027, 1)
        val f = Engine(shut).fixed(jan).single { it.ref == "loanclose:0" }
        assertEquals("Погашение «Кредит»", f.title)
        assertEquals(Date(2027, 1, 10), f.date)
        assertEquals(rub(80_000), f.amount)
        assertEquals(rub(80_000), ArchiveEdits.closingDebt(open, 0, Date(2027, 1, 10)))
        assertEquals(rub(70_000), Engine(shut).plan.first { it.ym == jan }.fixed - Engine(open).plan.first { it.ym == jan }.fixed)
        // Декабрь прежний, в феврале платежей и погашения нет.
        assertEquals(Engine(open).fixed(YearMonth(2026, 12)), Engine(shut).fixed(YearMonth(2026, 12)))
        assertTrue(Engine(shut).fixed(YearMonth(2027, 2)).none { it.ref.startsWith("loan") })
        // Кредитка не закрывается: суммы нет.
        assertNull(ArchiveEdits.closingDebt(open.copy(accounts = listOf(Account("Кредит", Account.Kind.CARD, 0))), 0, Date(2027, 1, 10)))
    }

    // 5б. Со ставкой 12%: ноябрь +1 000 (100 000 × 1%) − 10 000 = 91 000; декабрь +910 − 10 000 = 81 910. Закрыт 10 января:
    // проценты со 25 декабря по 10 января, 16 дней: 81 910 × 12% × 16 / 365 = 430,87 (43 087 коп). Погашение 82 340,87.
    @Test fun closedLoanRepaymentHasAccruedInterest() {
        val l = Loan("Кредит", rub(100_000), 1200, rub(10_000), 25)
        assertEquals(8_234_087L, ArchiveEdits.closingDebt(profile(l), 0, Date(2027, 1, 10)))
    }

    // 5в. Ежемесячная досрочка 5 000 при закрытии кредита A 22 января (20-го и позже): в A она не идёт, её получает B.
    // A: 100 000, платёж 10 000, ноябрь и декабрь: −10 000 −5 000 (досрочка идёт в A, он первый) = 70 000 после декабря; январь: платёж 25-го
    // уже после закрытия, A гасится целиком 70 000. B: 200 000 − 10 000 × 3 − 5 000 в январе = 165 000.
    @Test fun monthlyPrepayGoesToOtherLoanWhenClosedAfter20th() {
        val a = Loan("A", rub(100_000), 0, rub(10_000), 25)
        val b = Loan("B", rub(200_000), 0, rub(10_000), 25)
        val shut = ArchiveEdits.closeLoan(profile(a, b).copy(prepay = rub(5_000)), 0, Date(2027, 1, 22))
        val e = Engine(shut)
        val jan = e.loanMonths.first { it.ym == YearMonth(2027, 1) }
        assertEquals(0L, jan.prepays[0])
        assertEquals(rub(5_000), jan.prepays[1])
        assertEquals(listOf(0L, rub(165_000)), jan.balances)
        assertEquals(rub(70_000), e.fixed(YearMonth(2027, 1)).single { it.ref == "loanclose:0" }.amount)
        assertEquals(rub(5_000), e.fixed(YearMonth(2027, 1)).single { it.ref == "prepay:1" }.amount)
        assertTrue(e.fixed(YearMonth(2027, 1)).none { it.ref == "prepay:0" })
    }

    // ---------- Запись и чтение ----------

    @Test fun newFieldsRoundTrip() {
        val p = ArchiveEdits.closeLoan(ArchiveEdits.endJob(profile(loan), "j", Date(2027, 1, 31), Date(2027, 1, 5)), 0, Date(2027, 1, 10))
        val json = ProfileJson.write(p)
        assertEquals(p, ProfileJson.read(json))
        assertEquals(Date(2027, 1, 5), ProfileJson.read(json).jobs[0].endedEnteredOn)
        assertTrue(json.contains("endedOn") && json.contains("endedEnteredOn") && json.contains("closedByUser"))
        // Значение по умолчанию в файл не пишется, старый файл читается.
        val plain = ProfileJson.write(profile(loan))
        assertFalse(plain.contains("endedOn") || plain.contains("endedEnteredOn") || plain.contains("closedByUser"))
        assertEquals(profile(loan), ProfileJson.read(plain))
    }
}
