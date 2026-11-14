package com.wolfpaw.consigliere.core

import com.wolfpaw.consigliere.core.store.ProfileJson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Задача №36: выбираемая точка отсчёта (в том числе в прошлом) и задача №31: резерв на начало следует за остатками.
 * Сегодня — 14 ноября 2026, точка по умолчанию — сегодня; в тестах её переносят на 1 января 2026.
 * Работа: оклад 100 000 ₽ без коэффициентов, аванс 25-го, зарплата 10-го следующего месяца, НДФЛ 13%.
 */
class StartPointTest {
    private val today = Date(2026, 11, 14)
    private fun ym(y: Int, m: Int) = YearMonth(y, m)
    private val jan1 = Date(2026, 1, 1)

    private fun job(started: Date? = null, base: Kop = 0) = Job(
        "job", "Работа", listOf(JobTerms(from = Date(2026, 11, 1), salary = rub(100_000), districtBp = 0, northBp = 0, advanceDay = 25, salaryDay = 10)),
        startedAt = started, yearBaseMain = base,
    )

    /** Кредит без даты выдачи: остаток 300 000 ₽ «сейчас» (на начало ноября), 12% годовых (1% в месяц), платёж 10 000 ₽ двадцатого. */
    private val loan = Loan("Кредит", rub(300_000), 1200, rub(10_000), day = 20)

    private fun profile(j: Job = job(), loans: List<Loan> = emptyList(), ops: List<Op> = emptyList()) = Profile(
        demo = false, startMonth = ym(2026, 11), reserveStart = rub(50_000), jobs = listOf(j), loans = loans, ops = ops,
        accounts = listOf(Account("Карта", Account.Kind.OWN, rub(50_000))), planFrom = today, balancesAt = today,
    )

    /** Месяц кредита вперёд: проценты 1% от остатка на начало (с округлением до копейки), минус платёж. */
    private fun step(b: Kop, pay: Kop = rub(10_000)) = b + divRound(b, 100) - pay

    // ---------- Месяцы и доходы от точки ----------

    @Test fun monthsStartFromJanuary() {
        val q = StartPoint.set(profile(), jan1, today)
        assertEquals(jan1, q.planFrom)
        assertEquals(ym(2026, 1), q.startMonth)
        assertEquals(jan1, q.balancesAt)
        val e = Engine(q)
        assertEquals(ym(2026, 1), e.months.first())
        // Вперёд остаётся те же 24 месяца: 10 месяцев с января по ноябрь прошло.
        assertEquals(34, e.months.size)
        assertEquals(ym(2028, 10), e.months.last())
    }

    @Test fun salaryCountedFromJanuary() {
        val e = Engine(StartPoint.set(profile(), jan1, today))
        // Январь 2026: 15 рабочих дней. Аванс 23 января (25-е — воскресенье, выплата в пятницу) = 4 из 15 рабочих дней первой половины:
        // 100 000 × 4 / 15 = 26 666,67; НДФЛ 13% = 3 466,67 -> 3 467; на руки 23 199,67.
        val jan = e.incomes(ym(2026, 1))
        assertEquals(1, jan.size)
        assertEquals(Date(2026, 1, 23), jan.single().date)
        assertEquals(2_319_967L, jan.single().amount)
        // Зарплата за январь 10 февраля: 73 333,33 минус НДФЛ (13 000 за месяц - 3 467 с аванса = 9 533) = 63 800,33. За месяц: 87 000.
        val feb = e.incomes(ym(2026, 2)).first()
        assertEquals(Date(2026, 2, 10), feb.date)
        assertEquals(6_380_033L, feb.amount)
        assertEquals(rub(87_000), jan.single().amount + feb.amount)
    }

    @Test fun nothingBeforeWorkStart() {
        val e = Engine(StartPoint.set(profile(job(started = Date(2026, 3, 1))), jan1, today))
        // «Работаю с» 1 марта: январь и февраль без дохода.
        assertEquals(0, e.incomes(ym(2026, 1)).size)
        assertEquals(0, e.incomes(ym(2026, 2)).size)
        // Март: аванс 25-го за 9 рабочих дней первой половины из 21: 100 000 × 9 / 21 = 42 857,14, НДФЛ 5 571, на руки 37 286,14.
        val mar = e.incomes(ym(2026, 3))
        assertEquals(1, mar.size)
        assertEquals(Date(2026, 3, 25), mar.single().date)
        assertEquals(3_728_614L, mar.single().amount)
    }

    // ---------- НДФЛ ----------

    @Test fun ndflBaseFromZeroWhenPointIsJanuary() {
        // Введено 1 000 000 ₽ дохода с 1 января до ноября. Точка 1 января: до неё в этом году дохода нет, база с нуля.
        val q = StartPoint.set(profile(job(base = rub(1_000_000))), jan1, today)
        val e = Engine(q)
        val y = e.ndflYear(q.jobs.single(), ym(2026, 1))
        assertEquals(0, y.mainFrom)
        assertEquals(rub(100_000), y.mainTo)
        assertEquals(rub(100_000), e.ndflYear(q.jobs.single(), ym(2026, 2)).mainFrom)
        // Введённое не потеряно: точка обратно на ноябрь возвращает прежнюю базу на ноябрь.
        val back = StartPoint.set(q, today, today)
        assertEquals(rub(1_000_000), back.jobs.single().yearBaseMain)
        assertEquals(Engine(profile(job(base = rub(1_000_000)))).ndflYear(back.jobs.single(), ym(2026, 11)), Engine(back).ndflYear(back.jobs.single(), ym(2026, 11)))
        assertEquals(rub(1_050_000), Engine(back).ndflYear(back.jobs.single(), ym(2026, 11)).mainFrom)
    }

    @Test fun ndflBaseGrowsWhenPointMovesForward() {
        // Учёт с 1 января (база 0), точку переносят на 1 марта: база на неё = выплаты с 1 января по 28 февраля
        // (аванс января 26 666,67 + зарплата января 73 333,33 + аванс февраля).
        val jan = StartPoint.set(profile(), jan1, today)
        val janE = Engine(jan)
        val mar = StartPoint.set(jan, Date(2026, 3, 1), today)
        val marE = Engine(mar)
        val j = mar.jobs.single()
        // Для любой выплаты база до неё одна и та же, с какой точки ни считай.
        for (m in listOf(ym(2026, 1), ym(2026, 2), ym(2026, 3), ym(2026, 4))) assertEquals(janE.ndflYear(jan.jobs.single(), m), marE.ndflYear(j, m), "$m")
        assertEquals(ym(2026, 1), j.beforeAt)
        // Налог по выплатам марта тот же.
        assertEquals(janE.incomes(ym(2026, 3)).map { it.amount }, marE.incomes(ym(2026, 3)).map { it.amount })
    }

    @Test fun enteredEarningsStayOnTheirMonths() {
        // Заработок 1 200 000 ₽ введён за 12 месяцев до ноября 2026 (ноябрь 2025 - октябрь 2026): при сдвиге точки месяцы те же.
        val j = job().copy(earningsBefore = rub(1_200_000))
        val p = profile(j)
        val months = Engine(p).priorMonths(j)
        assertEquals(ym(2025, 11), months.first())
        assertEquals(ym(2026, 10), months.last())
        val q = StartPoint.set(p, jan1, today)
        assertEquals(ym(2026, 11), q.jobs.single().earningsAt)
        assertEquals(months, Engine(q).priorMonths(q.jobs.single()))
        assertEquals(rub(1_200_000), months.sumOf { Engine(q).priorShare(q.jobs.single(), it) })
    }

    // ---------- Кредиты ----------

    @Test fun loanBalanceRecalculatedBackToPoint() {
        val q = StartPoint.set(profile(loans = listOf(loan)), jan1, today)
        val b = q.loans.single().balance
        // Проверка вручную: 10 платежей (январь-октябрь), 1% в месяц, платёж 10 000.
        // Остаток на ноябрь = B·1,01^10 − 10 000·(1,01^10 − 1)/0,01 = B·1,104622 − 104 622,13 -> B = (300 000 + 104 622,13) / 1,104622 ≈ 366 299.
        assertTrue(b in rub(366_295)..rub(366_303), "остаток на 1 января $b")
        // Тело прошедших платежей: 366 299 − 300 000 ≈ 66 299; платежи 100 000, проценты ≈ 33 700.
        var x = b
        repeat(10) { x = step(x) }
        assertEquals(rub(300_000), x)
        assertEquals(36_629_913L, b)
        // Кредит по плану идёт от января: на начало ноября остаток снова 300 000.
        val lm = Engine(q).loanMonths
        assertEquals(ym(2026, 1), lm.first().ym)
        assertEquals(rub(10_000), lm.first().pays.single())
        assertEquals(b + divRound(b, 100) - rub(10_000), lm.first().balances.single())
    }

    @Test fun loanBackAndForthKeepsBalance() {
        val p = profile(loans = listOf(loan))
        val jan = StartPoint.set(p, jan1, today)
        val mar = StartPoint.set(jan, Date(2026, 3, 1), today)
        // С января на март: два платежа вперёд по плану.
        assertEquals(step(step(jan.loans.single().balance)), mar.loans.single().balance)
        // Туда и обратно на ноябрь: 300 000.
        assertEquals(rub(300_000), StartPoint.set(mar, today, today).loans.single().balance)
        assertEquals(rub(300_000), StartPoint.set(jan, today, today).loans.single().balance)
    }

    @Test fun issuedLoanFollowsScheduleFromIssue() {
        // Выдан 20 октября 2025 на 600 000 ₽, 12%, 36 месяцев. Аннуитет ≈ 19 928,6; платежи с 20 ноября.
        // На 1 января прошло два платежа (ноябрь, декабрь): 600 000 × 1,0201 − 19 928,6 × 2,01 ≈ 572 003,5.
        val l = issuedLoan("Ремонт", rub(600_000), Date(2025, 10, 20), 1200, 36, 20, ym(2026, 11))
        val q = StartPoint.set(profile(loans = listOf(l)), jan1, today)
        val pay = l.payment
        assertTrue(pay in rub(19_928)..rub(19_930), "платёж $pay")
        val b = q.loans.single().balance
        assertEquals(step(step(rub(600_000), pay), pay), b)
        assertTrue(b in rub(572_000)..rub(572_010), "остаток $b")
        assertEquals(Date(2025, 10, 20), q.loans.single().issuedOn)
    }

    @Test fun prepayStartsFromOldFirstMonth() {
        // Учебный пример: досрочка 15 000 в месяц. Точка на 1 января: до ноября досрочки не было (назад считали без неё),
        // поэтому графики кредитов с ноября те же, что до переноса точки.
        val base = Demo.profile.copy(demo = false, planFrom = Demo.today)
        val q = StartPoint.set(base, jan1, Demo.today)
        assertEquals(ym(2026, 11), q.prepayFrom)
        val was = Engine(base).loanMonths.associateBy { it.ym }
        val now = Engine(q).loanMonths.associateBy { it.ym }
        // Допуск 1 копейка: при ставке 27,9% не любой остаток даёт точный остаток после платежа, назад берётся ближайший.
        for (m in listOf(ym(2026, 11), ym(2026, 12), ym(2027, 1), ym(2027, 6)))
            was.getValue(m).balances.zip(now.getValue(m).balances).forEach { (a, b) -> assertTrue(kotlin.math.abs(a - b) <= 1, "$m: $a и $b") }
        // До ноября в графике только платежи, без досрочки.
        assertEquals(0, now.getValue(ym(2026, 10)).prepay)
        // Туда и обратно: досрочка как была (с начала), остатки прежние.
        val back = StartPoint.set(q, Demo.today, Demo.today)
        base.loans.zip(back.loans).forEach { (a, b) -> assertTrue(kotlin.math.abs(a.balance - b.balance) <= 2, "${a.name}") }
    }

    @Test fun loanOpenedLaterIsNotTouched() {
        val planned = plannedLoan("Новый", rub(200_000), Date(2026, 12, 5), 1200, 12, 20, LoanEntry.CASH)
        val q = StartPoint.set(profile(loans = listOf(planned)), jan1, today)
        assertEquals(planned, q.loans.single())
    }

    // ---------- Данные не теряются ----------

    @Test fun movingKeepsRecords() {
        val ops = listOf(
            Op("o1", Date(2026, 2, 5), -rub(1_000), "Карта", "Продукты", "Продукты"),
            Op("o2", Date(2026, 11, 12), -rub(500), "Карта", "Кафе", "Кафе", inBalance = true),
            Op("o3", Date(2026, 11, 14), -rub(300), "Карта", "Такси", "Такси"),
        )
        val p = profile(ops = ops).copy(reconciledOn = mapOf("Карта" to today), reconciledAt = today)
        val jan = StartPoint.set(p, jan1, today)
        val mar = StartPoint.set(jan, Date(2026, 3, 1), today)
        for (q in listOf(jan, mar, StartPoint.set(mar, today, today))) {
            assertEquals(ops.map { it.id to it.amount }, q.ops.map { it.id to it.amount })
            assertEquals(mapOf("Карта" to today), q.reconciledOn)
            assertEquals(today, q.reconciledAt)
        }
        // Запись до точки — «уже в остатке» и в части не входит; запись после неё в остаток не входит.
        assertTrue(mar.ops.first { it.id == "o1" }.inBalance)
        assertFalse(jan.ops.first { it.id == "o1" }.inBalance)
        assertFalse(jan.ops.first { it.id == "o2" }.inBalance)
        // Часть ноября считает только траты после точки: при точке 1 марта ноябрьские траты все в частях.
        assertEquals(rub(800), Engine(mar).now(today).spentMonth)
        // Сверка не пропала: дата сверки не раньше точки остаётся.
        assertEquals(today, jan.reconciledOn["Карта"])
    }

    @Test fun sameDateIsNoop() {
        val p = profile()
        assertEquals(p, StartPoint.set(p, today, today))
    }

    @Test fun balancesEnteredAtPointBecomeReserve() {
        val p = profile().copy(accounts = listOf(Account("Карта", Account.Kind.OWN, rub(50_000)), Account("Вклад", Account.Kind.SAVINGS, rub(20_000))))
        val q = StartPoint.set(p, jan1, today, mapOf("Карта" to rub(12_000), "Вклад" to rub(15_000)))
        assertEquals(rub(12_000), q.accounts.first { it.name == "Карта" }.balance)
        assertEquals(rub(15_000), q.accounts.first { it.name == "Вклад" }.balance)
        // Резерв на начало — только свои деньги на эту дату.
        assertEquals(rub(12_000), q.reserveStart)
    }

    @Test fun roundTrip() {
        val q = StartPoint.set(profile(job(base = rub(1_000_000)).copy(earningsBefore = rub(500_000)), loans = listOf(loan)), jan1, today)
        assertEquals(10, q.pastMonths)
        assertEquals(ym(2026, 11), q.jobs.single().earningsAt)
        assertEquals(ym(2026, 11), q.jobs.single().beforeAt)
        assertEquals(q, ProfileJson.read(ProfileJson.write(q)))
        // Старый файл без новых полей читается как раньше.
        val old = profile()
        assertEquals(0, ProfileJson.read(ProfileJson.write(old)).pastMonths)
        assertEquals(null, ProfileJson.read(ProfileJson.write(old)).jobs.single().beforeAt)
    }

    // ---------- №31: резерв следует за остатками в первой части ----------

    private fun zero(): Profile = profile().copy(reserveStart = 0, accounts = listOf(Account("Карта", Account.Kind.OWN, 0)))
    private fun entered(): Profile = profile()   // остатки 50 000 введены в мастере: резерв 50 000

    private fun reconcile(p: Profile, on: Date, sum: Kop): Pair<Profile, ReconResult> {
        val d = Reconcile.draft(Engine(p), on, mapOf("Карта" to sum))
        val r = Reconcile.resolve(d, ReconAnswers()) { "r${on.epochDay}" }
        return Reconcile.apply(p, on, setOf("Карта"), r) to r
    }

    @Test fun reconcileSameDayEqualsWizardInput() {
        val (p, r) = reconcile(zero(), today, rub(50_000))
        // Ни трат, ни дохода при сверке: остаток и резерв — как если бы 50 000 ввели в мастере.
        assertTrue(p.ops.isEmpty())
        assertEquals(rub(50_000), p.reserveStart)
        assertEquals(rub(50_000), p.accounts.single().balance)
        assertEquals(mapOf("Карта" to rub(50_000)), r.initial)
        assertEquals(Engine(entered()).plan.map { it.life }, Engine(p).plan.map { it.life })
        assertEquals(Engine(entered()).now(today).ownMoney, Engine(p).now(today).ownMoney)
        assertEquals(Engine(entered()).now(today).monthLeft, Engine(p).now(today).monthLeft)
        // Без правки резерв 0, и деньги на жизнь не больше нуля: ради этого и сделано.
        assertTrue(Engine(zero()).plan.first().life < Engine(p).plan.first().life)
    }

    @Test fun reconcileInFirstPartEqualsWizardInput() {
        // 20 ноября: первая часть (14–24 ноября) ещё идёт, зарплата не пришла; остаток тот же 50 000.
        val later = Date(2026, 11, 20)
        val (p, _) = reconcile(zero(), later, rub(50_000))
        assertTrue(p.ops.isEmpty())
        assertEquals(rub(50_000), p.reserveStart)
        assertEquals(Engine(entered()).plan.map { it.life }, Engine(p).plan.map { it.life })
        assertEquals(Engine(entered()).now(later).ownMoney, Engine(p).now(later).ownMoney)
    }

    @Test fun reconcileAfterFirstPartWritesRecords() {
        // 26 ноября первая часть закрыта: сверка пишет доход при сверке и резерв не трогает, как раньше.
        val late = Date(2026, 11, 26)
        assertFalse(StartPoint.initial(Engine(zero()), late))
        val d = Reconcile.draft(Engine(zero()), late, mapOf("Карта" to rub(50_000)))
        assertFalse(d.initial)
        val r = Reconcile.resolve(d, ReconAnswers()) { "r" }
        assertTrue(r.initial.isEmpty())
        assertTrue(r.ops.isNotEmpty())
        val p = Reconcile.apply(zero(), late, setOf("Карта"), r)
        assertEquals(0, p.reserveStart)
    }

    @Test fun addedAccountInFirstPartGoesToReserve() {
        val p = AccountEdits.add(zero(), Account("Наличные", Account.Kind.OWN, rub(3_000)), today)
        assertEquals(rub(3_000), p.reserveStart)
        val w = zero().copy(reserveStart = rub(3_000), accounts = zero().accounts + Account("Наличные", Account.Kind.OWN, rub(3_000)))
        assertEquals(Engine(w).plan.map { it.life }, Engine(p).plan.map { it.life })
        // Накопления в резерв не входят.
        assertEquals(0, AccountEdits.add(zero(), Account("Вклад", Account.Kind.SAVINGS, rub(9_000)), today).reserveStart)
        // После первой части — как раньше: резерв не меняется.
        assertEquals(0, AccountEdits.add(zero(), Account("Наличные", Account.Kind.OWN, rub(3_000)), Date(2026, 11, 26)).reserveStart)
    }

    @Test fun profileWithoutPointKeepsOldNumbers() {
        // Учебный пример без точки отсчёта считается как раньше: 24 месяца с ноября, нет дополнительных месяцев.
        val e = Engine(Demo.profile)
        assertEquals(24, e.months.size)
        assertEquals(ym(2026, 11), e.months.first())
        assertEquals(0, Demo.profile.pastMonths)
        // Перенос точки на ту же дату ничего не меняет.
        val p = Demo.profile.copy(planFrom = Demo.today)
        assertEquals(p, StartPoint.set(p, Demo.today, Demo.today))
    }
}
