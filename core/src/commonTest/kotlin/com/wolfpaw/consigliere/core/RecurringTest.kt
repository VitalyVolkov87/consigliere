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

    @Test fun thisAndNextKeepsExecutedIncome() {
        // Доход за декабрь исполнен фактом: пришло 99 000 шестого числа вместо 100 000 пятого.
        val dec5 = Date(2026, 12, 5)
        val done = Reconcile.executePlanned(base, Engine(base).incomes(YearMonth(2026, 12)).single(), Date(2026, 12, 6), rub(99_000), "Карта")
        // Плюс правка отдельной будущей даты (февраль 90 000): она пропадёт, факт останется.
        val feb5 = Date(2027, 2, 5)
        val withFeb = RecurringEdits.editOne(done, rent, feb5, rub(90_000))
        val e = RecEdit("Аренда", rub(110_000), dec5, "", null, null)
        val p = RecurringEdits.editFrom(withFeb, rent, dec5, e, "rent2")
        val dec = Engine(p).incomes(YearMonth(2026, 12)).single()
        assertEquals(Flow(Date(2026, 12, 6), "Аренда", rub(99_000), Flow.Kind.INCOME, "rec:rent:2026-12-05", dec5), dec)
        assertTrue(Engine(p).executed(dec))
        assertEquals(done.overrides, p.overrides)
        assertEquals(done.incomeAccount, p.incomeAccount)
        // Старая запись заканчивается на исполненном повторении, новая начинается со следующего и считает по 110 000.
        assertEquals(dec5, p.recurring.first { it.id == "rent" }.until)
        assertEquals(Date(2027, 1, 5), p.recurring.first { it.id == "rent2" }.start)
        assertEquals(rub(110_000), Engine(p).incomes(YearMonth(2027, 2)).single().amount)
        assertEquals(rub(100_000), Engine(p).incomes(nov).single().amount)
        // Правка и удаление «эта и дальше» с исполненной даты тоже не трогают факт.
        val ended = RecurringEdits.endFrom(withFeb, rent, dec5)
        assertEquals(done.overrides, ended.overrides)
        assertEquals(rub(99_000), Engine(ended).incomes(YearMonth(2026, 12)).single().amount)
        assertTrue(Engine(ended).incomes(YearMonth(2027, 1)).isEmpty())
        // В последствиях исполненное повторение не считается: уйдёт 22 дохода (с января 2027 по октябрь 2028), а не 23.
        assertEquals(22, RecurringEdits.impact(withFeb, ended, rent, dec5).count)
    }

    @Test fun thisAndNextKeepsTransferMarkedDone() {
        // Перевод 5 000 в месяц на «Вклад» с 10 ноября. Перевод за 10 декабря отмечен «из плана» (ключ done:), как в форме перевода.
        val save = Recurring("save", "Откладывание", RecKind.TRANSFER, rub(5_000), Date(2026, 11, 10), to = "Вклад")
        val dec10 = Date(2026, 12, 10)
        val mark = "done:rec:save:2026-12-10@2026-12"
        val marked = profile(rent, sub, save).let { it.copy(overrides = it.overrides + (mark to 1L)) }
        // Плюс правка отдельной будущей даты (февраль 9 000): она пропадёт, отметка останется.
        val withFeb = RecurringEdits.editOne(marked, save, Date(2027, 2, 10), rub(9_000))
        assertTrue(Engine(withFeb).done(Engine(withFeb).fixed(YearMonth(2026, 12)).first { it.ref.startsWith("rec:save") }))
        // С отметкой исполненное повторение не считается: граница с 10 декабря сдвигается на 11-е, правок к потере одна (февраль).
        assertEquals(Date(2026, 12, 11), RecurringEdits.boundary(withFeb, save, dec10))
        assertEquals(1, RecurringEdits.lostEdits(withFeb, save, dec10))
        // «Эта и дальше» с отмеченной даты: отметка и остатки не меняются, старая запись заканчивается на отмеченном повторении,
        // новая начинается со следующего (10 января) уже по 7 000.
        val e = RecEdit("Откладывание", rub(7_000), dec10, "", null, "Вклад")
        val p = RecurringEdits.editFrom(withFeb, save, dec10, e, "save2")
        assertEquals(marked.overrides, p.overrides)
        assertEquals(dec10, p.recurring.first { it.id == "save" }.until)
        assertEquals(Date(2027, 1, 10), p.recurring.first { it.id == "save2" }.start)
        assertEquals(rub(5_000), Engine(p).fixed(YearMonth(2026, 12)).first { it.ref.startsWith("rec:save") }.amount)
        assertEquals(rub(7_000), Engine(p).fixed(YearMonth(2027, 1)).first { it.ref.startsWith("rec:save") }.amount)
        // 3 декабря отмеченный перевод уже в остатках: Вклад 10 000 + 5 000 (10 ноября) + 5 000 (отмечен) = 20 000.
        assertEquals(rub(20_000), Engine(p).balances(Date(2026, 12, 3)).first { it.name == "Вклад" }.balance)
        assertEquals(Engine(marked).balances(Date(2026, 12, 3)), Engine(p).balances(Date(2026, 12, 3)))
        // «Удалить эту и дальше» с отмеченной даты: запись заканчивается на ней, отметка и остатки те же, пропадает правка февраля.
        val ended = RecurringEdits.endFrom(withFeb, save, dec10)
        assertEquals(marked.overrides, ended.overrides)
        assertEquals(dec10, ended.recurring.first { it.id == "save" }.until)
        assertEquals(Engine(marked).balances(Date(2026, 12, 3)), Engine(ended).balances(Date(2026, 12, 3)))
        // В последствиях отмеченное повторение не считается: уйдёт 22 перевода (с января 2027 по октябрь 2028), а не 23.
        assertEquals(22, RecurringEdits.impact(withFeb, ended, save, dec10).count)
    }

    @Test fun countsFutureEditsThatThisAndNextWouldDrop() {
        val nov24 = Date(2026, 11, 24)
        var p = RecurringEdits.editOne(base, sub, nov24, rub(13_000))                               // прошлое: не считается
        p = RecurringEdits.deleteOne(p, sub, Date(2027, 1, 24))                                      // пропуск
        p = RecurringEdits.editOne(p, sub, Date(2027, 2, 24), rub(14_000), Date(2027, 2, 26))        // сумма и дата: одна правка
        p = RecurringEdits.editOne(p, sub, Date(2027, 3, 24), rub(12_000), Date(2027, 3, 26))        // только дата
        assertEquals(3, RecurringEdits.lostEdits(p, sub, dec24))
        assertEquals(2, RecurringEdits.lostEdits(p, sub, Date(2027, 2, 24)))
        assertEquals(0, RecurringEdits.lostEdits(p, sub, Date(2027, 4, 24)))
        assertEquals(0, RecurringEdits.lostEdits(base, sub, dec24))
        // Столько же правок и уходит при применении.
        assertEquals(1, RecurringEdits.editFrom(p, sub, dec24, edit(rub(15_000), dec24), "sub2").overrides.size)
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

    @Test fun transferToSavingsReducesLife() {
        // Перевод 5 000 в месяц со своей карты на накопительный «Вклад» уменьшает деньги на жизнь, как взнос в цель (GOAL):
        // в свою дату это плановый расход. Чистыми в месяц 100 000 − 12 000 − 5 000 = 83 000, на все 24 месяца
        // (120 000 + 24 · 83 000) / 24 = 2 112 000 / 24 = 88 000 (круглые 100 ₽, вниз не надо).
        val save = Recurring("save", "Откладывание", RecKind.TRANSFER, rub(5_000), Date(2026, 11, 10), to = "Вклад")
        val p = profile(rent, sub, save)
        assertEquals(all(rub(88_000)), life(p))
        // Строка плана: взнос (GOAL) в свою дату, в списке переводов «только остатки» её нет, чтобы не посчитать дважды.
        assertEquals(listOf(Flow(Date(2026, 11, 10), "Откладывание", rub(5_000), Flow.Kind.GOAL, "rec:save:2026-11-10")),
            Engine(p).fixed(nov).filter { it.ref.startsWith("rec:save") })
        assertTrue(Engine(p).transfers(nov).isEmpty())
        assertEquals(rub(17_000), Engine(p).plan.first().fixed)
        // 12 декабря: Карта 50 000 + 2 · 100 000 − 12 000 − 2 · 5 000 = 228 000, Вклад 10 000 + 2 · 5 000 = 20 000. Остатки не двоятся.
        val b = Engine(p).balances(Date(2026, 12, 12))
        assertEquals(rub(228_000), b.first { it.name == "Карта" }.balance)
        assertEquals(rub(20_000), b.first { it.name == "Вклад" }.balance)
        // Без счёта «куда» или на тот же счёт перевода нет, деньги на жизнь прежние.
        assertTrue(Engine(profile(save.copy(to = null))).fixed(nov).none { it.ref.startsWith("rec:save") })
        assertEquals(life(base), life(profile(rent, sub, save.copy(to = "Карта"))))
        // Один отдельный перевод пропускается, как и платёж: всего на 5 000 меньше расхода, (120 000 + 24 · 83 000 + 5 000) / 24 = 88 208,
        // вниз до 100: 88 200.
        val skipped = RecurringEdits.deleteOne(p, save, Date(2026, 12, 10))
        assertEquals(rub(233_000), Engine(skipped).balances(Date(2026, 12, 12)).first { it.name == "Карта" }.balance)
        assertEquals(all(rub(88_200)), life(skipped))
    }

    @Test fun transferFromSavingsRaisesLife() {
        // Перевод 5 000 в месяц с накопительного «Вклад» (10 000 на 1 ноября) на карту — плановый доход, но не больше остатка «Вклада»:
        // 10 ноября берётся 5 000 (остаток 10 000 → 5 000), 10 декабря 5 000 (→ 0), дальше остаток 0 и деньги на жизнь не растут.
        // Всего приходит 2 · 5 000 = 10 000 сверх чистых 100 000 − 12 000 = 88 000 в месяц:
        // (120 000 + 24 · 88 000 + 10 000) / 24 = 2 242 000 / 24 = 93 416,67, вниз до 100: 93 400.
        // было 98 000: перевод сверх остатка накоплений (решение тим-лида, №20)
        val back = Recurring("back", "Из накоплений", RecKind.TRANSFER, rub(5_000), Date(2026, 11, 10), account = "Вклад", to = "Карта")
        val p = profile(rent, sub, back)
        assertEquals(all(rub(93_400)), life(p))
        assertEquals(listOf(Flow(Date(2026, 11, 10), "Из накоплений", rub(5_000), Flow.Kind.INCOME, "rec:back:2026-11-10")),
            Engine(p).incomes(nov).filter { it.ref.startsWith("rec:back") })
        assertTrue(Engine(p).transfers(nov).isEmpty())
        // 12 декабря: Карта 50 000 + 2 · 100 000 − 12 000 + 2 · 5 000 = 248 000, Вклад 10 000 − 2 · 5 000 = 0.
        val b = Engine(p).balances(Date(2026, 12, 12))
        assertEquals(rub(248_000), b.first { it.name == "Карта" }.balance)
        assertEquals(0L, b.first { it.name == "Вклад" }.balance)
        // Это не заработок: сверка не принимает его за плановый доход, который «пришёл иначе».
        assertNull(Reconcile.matchPlan(Engine(p), "Карта", Date(2026, 11, 10), rub(5_000)))
    }

    @Test fun savingsForecastSeesTransfers() {
        // Сегодня 12 ноября. Перевод 5 000 в месяц 10-го числа на «Вклад» (на нём 10 000). Перевод за 10 ноября уже прошёл
        // и в остатках: Вклад на 12 ноября 15 000. Дальше по 5 000 в месяц: конец декабря 20 000, конец октября 2028
        // (последний, 24-й месяц) 15 000 + 23 · 5 000 = 130 000. Цели не заданы, растут только переводы.
        val save = Recurring("save", "Откладывание", RecKind.TRANSFER, rub(5_000), Date(2026, 11, 10), to = "Вклад")
        val p = profile(rent, sub, save)
        val e = Engine(p)
        val today = Date(2026, 11, 12)
        val acc = e.balances(today)
        fun sav(ym: YearMonth) = e.savings(acc, today, nov, ym)["Вклад"]
        assertEquals(rub(15_000), sav(nov))
        assertEquals(rub(20_000), sav(YearMonth(2026, 12)))
        assertEquals(rub(130_000), sav(YearMonth(2028, 10)))
        // Капитал (резерв на конец месяца + накопления): жизнь 88 000, резерв каждый месяц −5 000 (120 000 → 0), накопления
        // каждый месяц +5 000, то есть перевод капитал не меняет. Ноябрь: 115 000 + 15 000 = 130 000, декабрь: 110 000 + 20 000,
        // октябрь 2028: 0 + 130 000. Без перевода капитал падает: ноябрь 115 000 + 10 000 = 125 000, декабрь 110 000 + 10 000.
        fun capital(eng: Engine, a: List<Account>, pm: PlanMonth) = pm.reserveEnd + eng.savings(a, today, nov, pm.ym).values.sum()
        assertEquals(List(24) { rub(130_000) }, e.plan.map { capital(e, acc, it) })
        val b = Engine(base)
        val bAcc = b.balances(today)
        assertEquals(listOf(rub(125_000), rub(120_000)), b.plan.take(2).map { capital(b, bAcc, it) })
        // Отдельный перевод пропущен: декабрь не растёт. Перевод, отмеченный выполненным раньше срока, не считается дважды:
        // 3 декабря отмеченный перевод 10 декабря уже в остатках (Вклад 20 000), конец декабря всё те же 20 000, конец января 25 000.
        val skipped = RecurringEdits.deleteOne(p, save, Date(2026, 12, 10))
        val es = Engine(skipped)
        assertEquals(rub(15_000), es.savings(es.balances(today), today, nov, YearMonth(2026, 12))["Вклад"])
        val marked = p.copy(overrides = p.overrides + ("done:rec:save:2026-12-10@2026-12" to 1L))
        val em = Engine(marked)
        val dec3 = Date(2026, 12, 3)
        val accDec = em.balances(dec3)
        assertEquals(rub(20_000), accDec.first { it.name == "Вклад" }.balance)
        assertEquals(rub(20_000), em.savings(accDec, dec3, YearMonth(2026, 12), YearMonth(2026, 12))["Вклад"])
        assertEquals(rub(25_000), em.savings(accDec, dec3, YearMonth(2026, 12), YearMonth(2027, 1))["Вклад"])
        // Перевод между своими счетами накопления не трогает.
        val cash = Account("Наличные", Account.Kind.OWN, rub(3_000))
        val move = Recurring("move", "На наличные", RecKind.TRANSFER, rub(5_000), Date(2026, 11, 20), account = "Карта", to = "Наличные")
        val pm = profile(rent, sub, move).copy(accounts = profile().accounts + cash)
        assertEquals(rub(10_000), Engine(pm).savings(Engine(pm).balances(today), today, nov, YearMonth(2027, 3))["Вклад"])
    }

    @Test fun savingsForecastSeesTransfersFromSavings() {
        // Перевод 5 000 в месяц с «Вклада» на карту, сегодня 12 ноября: 10 ноября уже снято, на Вкладе 5 000.
        // Конец ноября 5 000, конец декабря 5 000 − 5 000 = 0, конец января 0: 10 января брать нечего, перевод не идёт.
        // было −5 000: перевод сверх остатка накоплений (решение тим-лида, №20)
        val back = Recurring("back", "Из накоплений", RecKind.TRANSFER, rub(5_000), Date(2026, 11, 10), account = "Вклад", to = "Карта")
        val p = profile(rent, sub, back)
        val e = Engine(p)
        val today = Date(2026, 11, 12)
        val acc = e.balances(today)
        assertEquals(listOf(rub(5_000), 0L, 0L), listOf(nov, YearMonth(2026, 12), YearMonth(2027, 1)).map { e.savings(acc, today, nov, it)["Вклад"] })
        // Накопления уменьшаются, а деньги на жизнь растут на взятое: жизнь 93 400 (см. transferFromSavingsRaisesLife),
        // резерв на конец ноября 120 000 + 93 000 − 93 400 = 119 600, декабря 119 600 + 93 000 − 93 400 = 119 200.
        // Капитал в ноябре 119 600 + 5 000 = 124 600, в декабре 119 200 + 0 = 119 200.
        // было 120 000 и 110 000: жизнь 98 000, перевод сверх остатка накоплений (решение тим-лида, №20)
        assertEquals(listOf(rub(124_600), rub(119_200)), e.plan.take(2).map { it.reserveEnd + e.savings(acc, today, nov, it.ym).values.sum() })
        // Между двумя накопительными счетами: с «Вклада» на «Запас» итог не меняется, деньги переходят со счёта на счёт.
        val reserve = Account("Запас", Account.Kind.SAVINGS, rub(1_000))
        val shift = Recurring("shift", "На запас", RecKind.TRANSFER, rub(2_000), Date(2026, 11, 20), account = "Вклад", to = "Запас")
        val ps = profile(rent, sub, shift).copy(accounts = profile().accounts + reserve)
        val es = Engine(ps)
        // Конец ноября (перевод 20-го ещё впереди): Вклад 10 000 − 2 000 = 8 000, Запас 1 000 + 2 000 = 3 000.
        assertEquals(mapOf("Вклад" to rub(8_000), "Запас" to rub(3_000)), es.savings(es.balances(today), today, nov, nov))
        // Конец декабря, ещё перевод 20-го: Вклад 6 000, Запас 5 000.
        assertEquals(mapOf("Вклад" to rub(6_000), "Запас" to rub(5_000)), es.savings(es.balances(today), today, nov, YearMonth(2026, 12)))
    }

    @Test fun transferBetweenOwnAccountsKeepsLife() {
        // Между двумя своими счетами для жизни деньги на жизнь не меняются, двигаются только остатки.
        val cash = Account("Наличные", Account.Kind.OWN, rub(3_000))
        val move = Recurring("move", "На наличные", RecKind.TRANSFER, rub(5_000), Date(2026, 11, 10), account = "Карта", to = "Наличные")
        val p = profile(rent, sub, move).copy(accounts = profile().accounts + cash)
        assertEquals(life(base), life(p))
        assertEquals(Engine(base).plan.map { it.fixed }, Engine(p).plan.map { it.fixed })
        assertEquals(listOf(Date(2026, 11, 10)), Engine(p).transfers(nov).map { it.date })
        assertEquals(Flow.Kind.TRANSFER, Engine(p).transfers(nov).single().kind)
        // 12 декабря: Карта 50 000 + 2 · 100 000 − 12 000 − 2 · 5 000 = 228 000, Наличные 3 000 + 2 · 5 000 = 13 000.
        val b = Engine(p).balances(Date(2026, 12, 12))
        assertEquals(rub(228_000), b.first { it.name == "Карта" }.balance)
        assertEquals(rub(13_000), b.first { it.name == "Наличные" }.balance)
        // Один отдельный перевод пропускается.
        val skipped = RecurringEdits.deleteOne(p, move, Date(2026, 12, 10))
        assertEquals(rub(233_000), Engine(skipped).balances(Date(2026, 12, 12)).first { it.name == "Карта" }.balance)
    }

    @Test fun transferToCardOrLoanIsNeverCreated() {
        val card = Account("Кредитка", Account.Kind.CARD, -rub(10_000), limit = rub(100_000))
        val pc = profile(rent, sub).copy(accounts = profile().accounts + card, loans = listOf(Loan("Ипотека", rub(1_000_000), 1000, rub(20_000))))
        val toCard = Recurring("c", "На кредитку", RecKind.TRANSFER, rub(5_000), Date(2026, 11, 10), to = "Кредитка")
        val toLoan = toCard.copy(id = "l", to = "Ипотека")
        val ok = toCard.copy(id = "ok", to = "Вклад")
        // Новая запись: с картой или кредитом в «Куда» не создаётся, правильная создаётся.
        assertEquals(pc, RecurringEdits.add(pc, toCard))
        assertEquals(pc, RecurringEdits.add(pc, toLoan))
        assertEquals(listOf("rent", "sub", "ok"), RecurringEdits.add(pc, ok).recurring.map { it.id })
        // «Эта и дальше» тоже не переводит правило на карту или кредит.
        val withOk = RecurringEdits.add(pc, ok)
        val e = RecEdit("На кредитку", rub(5_000), Date(2026, 12, 10), "", null, "Кредитка")
        assertEquals(withOk, RecurringEdits.editFrom(withOk, ok, Date(2026, 12, 10), e, "new"))
        assertEquals(withOk, RecurringEdits.editFrom(withOk, ok, Date(2026, 12, 10), e.copy(to = "Ипотека"), "new"))
        // Даже если такое правило оказалось в данных (старый файл), ядро его не считает: ни плана, ни остатков.
        val bad = pc.copy(recurring = pc.recurring + toCard)
        assertEquals(life(pc), life(bad))
        assertEquals(Engine(pc).balances(Date(2026, 12, 12)), Engine(bad).balances(Date(2026, 12, 12)))
        assertTrue(Engine(bad).transfers(nov).isEmpty())
    }

    @Test fun transferFromCardOrLoanIsNeverCreated() {
        // Снятие и переводы с кредитки и кредита — задача №14: повторяющийся перевод с них не создаётся и не считается.
        val card = Account("Кредитка", Account.Kind.CARD, -rub(10_000), limit = rub(100_000))
        val loanAcc = Account("Рассрочка", Account.Kind.OWN, 0L)
        val pc = profile(rent, sub).copy(accounts = profile().accounts + card + loanAcc, loans = listOf(Loan("Рассрочка", rub(100_000), 1000, rub(10_000))))
        val fromCard = Recurring("fc", "С кредитки", RecKind.TRANSFER, rub(5_000), Date(2026, 11, 10), account = "Кредитка", to = "Вклад")
        val fromLoan = fromCard.copy(id = "fl", account = "Рассрочка")
        val ok = fromCard.copy(id = "ok", account = "Карта")
        assertEquals(pc, RecurringEdits.add(pc, fromCard))
        assertEquals(pc, RecurringEdits.add(pc, fromLoan))
        assertEquals(listOf("rent", "sub", "ok"), RecurringEdits.add(pc, ok).recurring.map { it.id })
        // «Эта и дальше» тоже не переводит правило на «Откуда» с кредиткой или кредитом.
        val withOk = RecurringEdits.add(pc, ok)
        val e = RecEdit("С карты", rub(5_000), Date(2026, 12, 10), "", "Кредитка", "Вклад")
        assertEquals(withOk, RecurringEdits.editFrom(withOk, ok, Date(2026, 12, 10), e, "new"))
        assertEquals(withOk, RecurringEdits.editFrom(withOk, ok, Date(2026, 12, 10), e.copy(account = "Рассрочка"), "new"))
        // Даже если такое правило оказалось в данных (старый файл), ядро его не считает: ни плана, ни остатков, ни накоплений.
        for (bad in listOf(fromCard, fromLoan)) {
            val pb = pc.copy(recurring = pc.recurring + bad)
            assertNull(Engine(pb).transferLife(bad))
            assertEquals(life(pc), life(pb))
            assertEquals(Engine(pc).balances(Date(2026, 12, 12)), Engine(pb).balances(Date(2026, 12, 12)))
            assertTrue(Engine(pb).transfers(nov).isEmpty())
            assertTrue(Engine(pb).fixed(nov).none { it.ref.startsWith("rec:${bad.id}") })
            assertTrue(Engine(pb).incomes(nov).none { it.ref.startsWith("rec:${bad.id}") })
            val today = Date(2026, 11, 12)
            assertEquals(Engine(pc).savings(Engine(pc).balances(today), today, nov, YearMonth(2027, 3)),
                Engine(pb).savings(Engine(pb).balances(today), today, nov, YearMonth(2027, 3)))
        }
    }

    @Test fun savingsTransferShowsInRadar() {
        // Сегодня 12 ноября. На «Наличных» 3 000, на карте больше. Перевод 20 ноября с «Наличных» на карту 5 000:
        // в этот день на «Наличных» будет 3 000 − 5 000 = −2 000, а своих денег всего хватает: радар просит перевести 2 000.
        val cash = Account("Наличные", Account.Kind.OWN, rub(3_000))
        val today = Date(2026, 11, 12)
        val move = Recurring("move", "С наличных", RecKind.TRANSFER, rub(5_000), Date(2026, 11, 20), account = "Наличные", to = "Карта")
        val without = profile(rent, sub).copy(accounts = profile().accounts + cash)
        assertTrue(Radar.risks(Engine(without), today, today, today).none { it.kind == "move" || it.kind == "short" })
        val p = without.copy(recurring = without.recurring + move)
        val days = Radar.cash(Engine(p), today)
        assertEquals(rub(3_000) - rub(5_000), days.first { it.date == Date(2026, 11, 20) }.byAccount["Наличные"])
        assertEquals(rub(3_000), days.first { it.date == Date(2026, 11, 19) }.byAccount["Наличные"])
        val r = Radar.risks(Engine(p), today, today, today).first { it.kind == "move" }
        assertEquals(Date(2026, 11, 20), r.date)
        assertEquals(rub(2_000), r.amount)
        // Перевод со своей карты на накопления, из-за которого своих денег не хватает, даёт «short» в его день.
        val big = Recurring("big", "Большой вклад", RecKind.TRANSFER, rub(200_000), Date(2026, 11, 25), to = "Вклад")
        val s = Radar.risks(Engine(without.copy(recurring = without.recurring + big)), today, today, today).first { it.kind == "short" }
        assertEquals(Date(2026, 11, 25), s.date)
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
        // Перевод на накопительный счёт идёт в план как взнос: после переименования он остаётся на месте.
        assertEquals(1, Engine(renamed).fixed(nov).count { it.ref.startsWith("rec:save") })
        val closed = AccountEdits.close(p, "Вклад")
        assertNull(closed.recurring.first { it.id == "save" }.to)
        assertTrue(Engine(closed).fixed(nov).none { it.ref.startsWith("rec:save") })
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
