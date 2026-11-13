package com.wolfpaw.consigliere.core

import com.wolfpaw.consigliere.core.store.ProfileJson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Повторяющиеся операции и правка «только эта / эта и дальше» (задача №18).
 *
 * Проверочный профиль без работы: старт ноябрь 2026, горизонт 24 месяцев (ноябрь 2026 — октябрь 2028), резерв на начало
 * 120 000, доход «Аренда» 100 000 каждого 5-го, трата «Подписка» 12 000 каждого 24-го. Лесенка берёт наименьшее из
 * (резерв + накопленный итог) / число месяцев, округлённое вниз до 100 ₽. Если подписка 12 000 каждый месяц, чистыми
 * по 88 000: на все 24 месяца (120 000 + 24 · 88 000) / 24 = 93 000. Месяцев в одной ступени столько, что резерв
 * в конце ровно 0: это и есть узкий месяц.
 */
class RecurringTest {
    private val nov = YearMonth(2026, 11)
    private val dec24 = Date(2026, 12, 24)

    private fun profile(vararg r: Recurring) = Profile(
        demo = false, startMonth = nov, reserveStart = rub(120_000),
        accounts = listOf(Account("Карта", Account.Kind.OWN, rub(50_000)), Account("Вклад", Account.Kind.SAVINGS, rub(10_000))),
        balancesAt = Date(2026, 11, 1), recurring = r.toList(),
    )

    private val rent = Recurring("rent", "Аренда", RecKind.INCOME, rub(100_000), Date(2026, 11, 5))
    private val sub = Recurring("sub", "Подписка", RecKind.SPEND, rub(12_000), Date(2026, 11, 24), category = "Связь")
    private val base = profile(rent, sub)

    private fun life(p: Profile): List<Kop> = Engine(p).plan.map { it.life }
    private fun all(l: Kop) = List(24) { l }
    private fun edit(amount: Kop, date: Date) = RecEdit("Подписка", amount, date, "Связь", null, null)

    // ---------- Периоды ----------

    @Test fun monthlyKeepsDayAndClampsShortMonths() {
        val r = Recurring("m", "m", RecKind.SPEND, rub(1), Date(2026, 1, 31))
        assertEquals(listOf(Date(2026, 1, 31), Date(2026, 2, 28), Date(2026, 3, 31), Date(2026, 4, 30), Date(2026, 5, 31)),
            r.dates(Date(2026, 1, 1), Date(2026, 5, 31)))
    }

    @Test fun quarterAndYear() {
        val q = Recurring("q", "q", RecKind.SPEND, rub(1), Date(2026, 11, 30), RecPeriod.QUARTER)
        assertEquals(listOf(Date(2026, 11, 30), Date(2027, 2, 28), Date(2027, 5, 30), Date(2027, 8, 30), Date(2027, 11, 30)),
            q.dates(Date(2026, 1, 1), Date(2027, 12, 31)))
        val y = Recurring("y", "y", RecKind.SPEND, rub(1), Date(2028, 2, 29), RecPeriod.YEAR)
        assertEquals(listOf(Date(2028, 2, 29), Date(2029, 2, 28), Date(2030, 2, 28)), y.dates(Date(2028, 1, 1), Date(2030, 12, 31)))
    }

    @Test fun everyNDays() {
        val r = Recurring("d", "d", RecKind.SPEND, rub(300), Date(2026, 11, 18), RecPeriod.DAYS, days = 10)
        // 18 и 28 ноября, 8, 18 и 28 декабря, 7, 17 и 27 января: шаг идёт через границы месяцев.
        assertEquals(listOf(Date(2026, 11, 18), Date(2026, 11, 28), Date(2026, 12, 8), Date(2026, 12, 18), Date(2026, 12, 28),
            Date(2027, 1, 7), Date(2027, 1, 17), Date(2027, 1, 27)), r.dates(Date(2026, 1, 1), Date(2027, 1, 31)))
        // Окно с 1 по 31 декабря: первое повторение 18 ноября + 20 дней = 8 декабря.
        assertEquals(listOf(Date(2026, 12, 8), Date(2026, 12, 18), Date(2026, 12, 28)), r.dates(Date(2026, 12, 1), Date(2026, 12, 31)))
        // В плане: в ноябре 2 платежа, в декабре 3, в январе 3.
        val e = Engine(profile(r))
        assertEquals(listOf(Date(2026, 11, 18), Date(2026, 11, 28)), e.fixed(nov).map { it.date })
        assertEquals(rub(900), e.fixed(YearMonth(2026, 12)).sumOf { it.amount })
        assertEquals(3, e.fixed(YearMonth(2027, 1)).size)
    }

    @Test fun endDateIsLastRepeatInclusive() {
        val r = sub.copy(until = Date(2027, 1, 24))
        assertEquals(listOf(Date(2026, 11, 24), dec24, Date(2027, 1, 24)), r.dates(Date(2026, 11, 1), Date(2027, 3, 31)))
        assertEquals(listOf(Date(2026, 11, 24), dec24), r.copy(until = Date(2027, 1, 23)).dates(Date(2026, 11, 1), Date(2027, 3, 31)))
        // До начала правила повторений нет.
        assertTrue(r.dates(Date(2026, 1, 1), Date(2026, 11, 23)).isEmpty())
    }

    // ---------- Плановые числа ----------

    @Test fun planNumbers() {
        val e = Engine(base)
        assertEquals(listOf(Flow(Date(2026, 11, 24), "Подписка", rub(12_000), Flow.Kind.PAYMENT, "rec:sub:2026-11-24")), e.fixed(nov))
        assertEquals(listOf(Flow(Date(2026, 11, 5), "Аренда", rub(100_000), Flow.Kind.INCOME, "rec:rent:2026-11-05")), e.incomes(nov))
        assertEquals(all(rub(93_000)), life(base))
    }

    @Test fun recurringSpendEqualsMonthlyBill() {
        // Та же подписка обязательным платежом даёт ту же лесенку: повторяющаяся трата считается как платёж.
        val bill = profile(rent).copy(bills = listOf(Bill("sub", "Подписка", rub(12_000), 24)))
        assertEquals(life(bill), life(base))
        assertEquals(Engine(bill).plan.map { it.fixed }, Engine(base).plan.map { it.fixed })
    }

    // ---------- Правка одного повторения ----------

    @Test fun onlyThisChangesOneDate() {
        // Декабрь 15 000 вместо 12 000: всего на 3 000 меньше, (120 000 + 2 400 000 − 23 · 12 000 − 15 000) / 24 = 92 875, вниз до 100: 92 800.
        val p = RecurringEdits.editOne(base, sub, dec24, rub(15_000))
        assertEquals(mapOf("rec:sub:2026-12-24@2026-12" to rub(15_000)), p.overrides)
        assertEquals(rub(15_000), Engine(p).fixed(YearMonth(2026, 12)).single().amount)
        assertEquals(rub(12_000), Engine(p).fixed(nov).single().amount)
        assertEquals(rub(12_000), Engine(p).fixed(YearMonth(2027, 1)).single().amount)
        assertEquals(all(rub(92_800)), life(p))
        // Правило не тронуто.
        assertEquals(base.recurring, p.recurring)
        // Вернуть как в правиле: правка снимается, числа прежние.
        val back = RecurringEdits.restoreOne(p, sub, dec24)
        assertEquals(base, back)
        assertEquals(all(rub(93_000)), life(back))
        // Та же сумма, что в правиле, правку не оставляет.
        assertTrue(RecurringEdits.editOne(base, sub, dec24, rub(12_000)).overrides.isEmpty())
    }

    @Test fun onlyThisMovesDateWithoutMovingPlanDate() {
        val p = RecurringEdits.editOne(base, sub, dec24, rub(12_000), Date(2026, 12, 30))
        val f = Engine(p).fixed(YearMonth(2026, 12)).single()
        assertEquals(Date(2026, 12, 30), f.date)
        assertEquals(dec24, f.planDate)
        assertEquals(mapOf("move:rec:sub:2026-12-24@2026-12" to Date(2026, 12, 30).epochDay), p.overrides)
        // Деньги на жизнь те же: сумма не менялась, месяц плана тот же.
        assertEquals(all(rub(93_000)), life(p))
        // На счёте 28 декабря: по плану подписка 24-го уже ушла (Карта 50 000 + 2 · 100 000 − 2 · 12 000 = 226 000), перенесённая на 30-е ещё нет.
        val day = Date(2026, 12, 28)
        assertEquals(rub(226_000), Engine(base).balances(day).first { it.name == "Карта" }.balance)
        assertEquals(rub(238_000), Engine(p).balances(day).first { it.name == "Карта" }.balance)
    }

    @Test fun deleteOnlyThisSkipsOneDate() {
        // Без декабрьской подписки: всего на 12 000 больше, (120 000 + 2 400 000 − 23 · 12 000) / 24 = 93 500.
        val p = RecurringEdits.deleteOne(base, sub, dec24)
        assertEquals(mapOf("rec:sub:2026-12-24@2026-12" to 0L), p.overrides)
        assertTrue(Engine(p).fixed(YearMonth(2026, 12)).isEmpty())
        assertEquals(rub(12_000), Engine(p).fixed(YearMonth(2027, 1)).single().amount)
        assertEquals(all(rub(93_500)), life(p))
        assertEquals(23, Engine(p).occurrences(sub, nov.first).size)
    }

    // ---------- «Эта и дальше» ----------

    @Test fun thisAndNextFromTheMiddle() {
        // С 24 декабря 15 000: подписок 12 000 + 23 · 15 000 = 357 000, (120 000 + 2 400 000 − 357 000) / 24 = 90 125, вниз до 100: 90 100.
        val p = RecurringEdits.editFrom(base, sub, dec24, edit(rub(15_000), dec24), "sub2")
        assertEquals(listOf("rent", "sub", "sub2"), p.recurring.map { it.id })
        assertEquals(Date(2026, 12, 23), p.recurring[1].until)
        assertEquals(dec24, p.recurring[2].start)
        assertEquals(rub(15_000), p.recurring[2].amount)
        // Прошлое осталось: ноябрь тот же, что до правки, и с тем же номером.
        assertEquals(Engine(base).fixed(nov), Engine(p).fixed(nov))
        assertEquals(listOf(Flow(dec24, "Подписка", rub(15_000), Flow.Kind.PAYMENT, "rec:sub2:2026-12-24")), Engine(p).fixed(YearMonth(2026, 12)))
        assertEquals(rub(15_000), Engine(p).fixed(YearMonth(2028, 10)).single().amount)
        assertEquals(all(rub(90_100)), life(p))
    }

    @Test fun thisAndNextKeepsPastExceptionsAndDropsFutureOnes() {
        val nov24 = Date(2026, 11, 24)
        val jan24 = Date(2027, 1, 24)
        val withExceptions = RecurringEdits.deleteOne(RecurringEdits.editOne(base, sub, nov24, rub(13_000)), sub, jan24)
        assertEquals(2, withExceptions.overrides.size)
        val p = RecurringEdits.editFrom(withExceptions, sub, dec24, edit(rub(15_000), dec24), "sub2")
        // Прошлое (ноябрь 13 000) не тронуто, будущий пропуск января отменён новой версией.
        assertEquals(mapOf("rec:sub:2026-11-24@2026-11" to rub(13_000)), p.overrides)
        assertEquals(rub(13_000), Engine(p).fixed(nov).single().amount)
        assertEquals(rub(15_000), Engine(p).fixed(YearMonth(2027, 1)).single().amount)
    }

    @Test fun thisAndNextFromFirstRepeatEditsInPlace() {
        val p = RecurringEdits.editFrom(base, sub, Date(2026, 11, 24), edit(rub(10_000), Date(2026, 11, 25)), "sub2")
        assertEquals(listOf("rent", "sub"), p.recurring.map { it.id })
        assertEquals(Date(2026, 11, 25), p.recurring[1].start)
        assertEquals(rub(10_000), p.recurring[1].amount)
        assertNull(p.recurring[1].until)
    }

    @Test fun newVersionNeverOverlapsPrevious() {
        // Дату предыдущего повторения (24 ноября) новая версия не захватывает: самое раннее начало 25 ноября.
        val p = RecurringEdits.editFrom(base, sub, dec24, edit(rub(15_000), Date(2026, 11, 10)), "sub2")
        assertEquals(Date(2026, 11, 25), p.recurring[2].start)
        assertEquals(Date(2026, 12, 23), p.recurring[1].until)
        assertEquals(Date(2026, 11, 24), Engine(p).fixed(nov).first().date)
    }

    // ---------- Окончание и последствия ----------

    @Test fun endFromStopsTheRuleAndKeepsThePast() {
        // Подписка только в ноябре: (120 000 + 2 400 000 − 12 000) / 24 = 104 500.
        val p = RecurringEdits.endFrom(base, sub, dec24)
        assertEquals(Date(2026, 12, 23), p.recurring.first { it.id == "sub" }.until)
        assertEquals(Engine(base).fixed(nov), Engine(p).fixed(nov))
        assertTrue(Engine(p).fixed(YearMonth(2026, 12)).isEmpty())
        assertEquals(all(rub(104_500)), life(p))
        // Правила не удалены: история остаётся.
        assertEquals(2, p.recurring.size)
    }

    @Test fun deleteShowsConsequencesByMonth() {
        val after = RecurringEdits.endFrom(base, sub, dec24)
        val im = RecurringEdits.impact(base, after, sub, dec24)
        // С 24 декабря 2026 по 24 октября 2028 уйдёт 23 платежа по 12 000.
        assertEquals(23, im.count)
        assertEquals(rub(276_000), im.total)
        // Деньги на жизнь по всем 24 месяцам: было 93 000, стало 104 500.
        assertEquals(24, im.rows.size)
        assertTrue(im.rows.all { it.second == rub(93_000) && it.third == rub(104_500) })
        assertEquals(nov, im.rows.first().first)
        // Только одна дата: 93 000 → 93 500 во всех месяцах.
        val one = RecurringEdits.lifeChange(base, RecurringEdits.deleteOne(base, sub, dec24))
        assertEquals(24, one.size)
        assertTrue(one.all { it.second == rub(93_000) && it.third == rub(93_500) })
        // Ничего не менялось: последствий нет.
        assertTrue(RecurringEdits.lifeChange(base, base).isEmpty())
    }

    // ---------- Перевод и доход ----------

    @Test fun transferMovesBalancesNotLife() {
        val save = Recurring("save", "Откладывание", RecKind.TRANSFER, rub(5_000), Date(2026, 11, 10), to = "Вклад")
        val p = profile(rent, sub, save)
        assertEquals(life(base), life(p))
        assertEquals(listOf(Date(2026, 11, 10)), Engine(p).transfers(nov).map { it.date })
        // 12 декабря: Карта 50 000 + 2 · 100 000 − 12 000 − 2 · 5 000 = 228 000, Вклад 10 000 + 2 · 5 000 = 20 000.
        val b = Engine(p).balances(Date(2026, 12, 12))
        assertEquals(rub(228_000), b.first { it.name == "Карта" }.balance)
        assertEquals(rub(20_000), b.first { it.name == "Вклад" }.balance)
        // Без счёта «куда» или на тот же счёт перевода нет.
        assertTrue(Engine(profile(save.copy(to = null))).transfers(nov).isEmpty())
        assertTrue(Engine(profile(save.copy(to = "Карта"))).transfers(nov).isEmpty())
        // Один отдельный перевод пропускается, как и платёж.
        val skipped = RecurringEdits.deleteOne(p, save, Date(2026, 12, 10))
        assertEquals(rub(233_000), Engine(skipped).balances(Date(2026, 12, 12)).first { it.name == "Карта" }.balance)
    }

    @Test fun incomeGoesToItsAccount() {
        val own = profile(rent.copy(account = "Вклад"), sub)
        // Аренда на накопительный счёт, 12 декабря: Карта 50 000 − 12 000 (подписка 24 ноября) = 38 000, Вклад 10 000 + 2 · 100 000 = 210 000.
        val b = Engine(own).balances(Date(2026, 12, 12))
        assertEquals(rub(38_000), b.first { it.name == "Карта" }.balance)
        assertEquals(rub(210_000), b.first { it.name == "Вклад" }.balance)
    }

    @Test fun renameAndCloseKeepLinks() {
        val save = Recurring("save", "Откладывание", RecKind.TRANSFER, rub(5_000), Date(2026, 11, 10), account = "Карта", to = "Вклад")
        val p = profile(rent, sub, save)
        val renamed = AccountEdits.rename(p, "Вклад", "Вклад 14%")
        assertEquals("Вклад 14%", renamed.recurring.first { it.id == "save" }.to)
        assertEquals(1, Engine(renamed).transfers(nov).size)
        val closed = AccountEdits.close(p, "Вклад")
        assertNull(closed.recurring.first { it.id == "save" }.to)
        assertTrue(Engine(closed).transfers(nov).isEmpty())
    }

    @Test fun executedIncomeKeepsItsMoveSeparate() {
        val f = Engine(base).incomes(nov).single()
        val moved = PayMove.move(base, f, Date(2026, 11, 6))
        assertFalse(Engine(moved).executed(Engine(moved).incomes(nov).single()))
        val done = Reconcile.executePlanned(base, f, Date(2026, 11, 6), rub(99_000), "Карта")
        val g = Engine(done).incomes(nov).single()
        assertTrue(Engine(done).executed(g))
        assertEquals(rub(99_000), g.amount)
        assertEquals("rec:rent:2026-11-05@2026-11", Reconcile.cancelKey(f))
    }

    // ---------- Перенос даты выплаты зарплаты ----------

    @Test fun movePaydayWarnsAndKeepsPlan() {
        val e = Demo.engine
        val adv = e.incomes(nov).first { it.ref.startsWith("advance:") }
        val sat = Date(2026, 11, 28)
        val p = PayMove.move(Demo.profile, adv, sat)
        val m = Engine(p).incomes(nov).first { it.ref == adv.ref }
        assertEquals(sat, m.date)
        assertEquals(adv.date, m.planDate)
        assertEquals(adv.amount, m.amount)
        // Это не исполнение: вопроса «пришло» нет, части месяца идут по плановой дате, деньги на жизнь те же.
        assertFalse(Engine(p).executed(m))
        assertEquals(e.paydays(nov), Engine(p).paydays(nov))
        assertEquals(e.plan.map { it.life }, Engine(p).plan.map { it.life })
        assertTrue(PayMove.isMoved(m))
        // Суббота: ручной сдвиг и выходной. 1 декабря (вторник): другой месяц. 16 ноября уже прошло.
        assertEquals(listOf(MoveWarning.MANUAL, MoveWarning.NOT_WORKDAY), PayMove.warnings(Demo.cal, adv, sat, Demo.today))
        assertEquals(listOf(MoveWarning.MANUAL, MoveWarning.OTHER_MONTH), PayMove.warnings(Demo.cal, adv, Date(2026, 12, 1), Demo.today))
        assertEquals(listOf(MoveWarning.MANUAL, MoveWarning.PAST), PayMove.warnings(Demo.cal, adv, Date(2026, 11, 16), Demo.today))
        assertTrue(PayMove.warnings(Demo.cal, adv, adv.planDate, Demo.today).isEmpty())
        // Вернуть: данные как были.
        assertEquals(Demo.profile, PayMove.clear(p, adv))
        assertEquals(Demo.profile, PayMove.move(p, adv, adv.planDate))
    }

    // ---------- Данные ----------

    @Test fun recurringSurvivesBackup() {
        val rules = listOf(
            rent.copy(account = "Вклад", amountMax = rub(120_000)),
            sub.copy(until = Date(2027, 6, 24), account = "Карта", category = "Связь"),
            Recurring("d", "Каждые 10 дней", RecKind.SPEND, rub(300), Date(2026, 11, 18), RecPeriod.DAYS, days = 10),
            Recurring("q", "Налог", RecKind.SPEND, rub(9_000), Date(2026, 12, 15), RecPeriod.QUARTER),
            Recurring("y", "Страховка", RecKind.SPEND, rub(30_000), Date(2027, 3, 1), RecPeriod.YEAR),
            Recurring("save", "Откладывание", RecKind.TRANSFER, rub(5_000), Date(2026, 11, 10), account = "Карта", to = "Вклад"),
        )
        val p0 = profile(*rules.toTypedArray())
        val p = RecurringEdits.deleteOne(RecurringEdits.editOne(p0, sub, dec24, rub(15_000), Date(2026, 12, 30)), sub, Date(2027, 1, 24))
        val back = ProfileJson.read(ProfileJson.write(p))
        assertEquals(p, back)
        assertEquals(rules, back.recurring)
        assertEquals(p.overrides, back.overrides)
    }

    @Test fun oldFilesReadWithoutRecurring() {
        // Файл без новых полей читается: повторяющихся операций нет, в записанный текст пустой список не попадает.
        assertFalse(ProfileJson.write(Demo.profile).contains("recurring"))
        assertTrue(ProfileJson.read("""{"v":1,"demo":false,"startMonth":"2026-11","reserveStart":0}""").recurring.isEmpty())
        assertEquals(Demo.profile, ProfileJson.read(ProfileJson.write(Demo.profile)))
        // Простые значения не пишутся: месяц, пустая категория, нет конца.
        val text = ProfileJson.write(profile(rent))
        assertFalse(text.contains("\"period\"") || text.contains("\"days\"") || text.contains("\"until\"") || text.contains("\"category\""))
    }
}
