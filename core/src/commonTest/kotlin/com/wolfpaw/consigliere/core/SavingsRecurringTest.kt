package com.wolfpaw.consigliere.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Остаток №18 в задаче №20: повторяющийся доход на накопительный счёт и трата с него в прогнозе накоплений;
 * перевод с накоплений больше остатка даёт предупреждение. Профиль: старт ноябрь 2026, «Карта» 50 000, «Вклад» 10 000
 * на 1 ноября, «Аренда» 100 000 каждого 5-го, «Подписка» 12 000 каждого 24-го.
 */
class SavingsRecurringTest {
    private val nov = YearMonth(2026, 11)
    private val today = Date(2026, 11, 12)
    private val rent = Recurring("rent", "Аренда", RecKind.INCOME, rub(100_000), Date(2026, 11, 5))
    private val sub = Recurring("sub", "Подписка", RecKind.SPEND, rub(12_000), Date(2026, 11, 24))
    private fun profile(vararg r: Recurring) = Profile(
        demo = false, startMonth = nov, reserveStart = rub(120_000),
        accounts = listOf(Account("Карта", Account.Kind.OWN, rub(50_000)), Account("Вклад", Account.Kind.SAVINGS, rub(10_000))),
        balancesAt = Date(2026, 11, 1), recurring = listOf(rent, sub) + r.toList(),
    )

    @Test fun incomeAndSpendOnSavingsAreInForecast() {
        // Проценты 3 000 каждого 15-го и плата 500 каждого 20-го на «Вкладе». Сегодня 12 ноября: оба ещё впереди.
        // Конец ноября: 10 000 + 3 000 − 500 = 12 500; конец декабря: 12 500 + 2 500 = 15 000; конец января 17 500.
        val div = Recurring("div", "Проценты", RecKind.INCOME, rub(3_000), Date(2026, 11, 15), account = "Вклад")
        val fee = Recurring("fee", "Ведение счёта", RecKind.SPEND, rub(500), Date(2026, 11, 20), account = "Вклад")
        val e = Engine(profile(div, fee))
        // Деньги на жизнь они не меняют (решение тим-лида, №20): как без них, чистыми 100 000 − 12 000 = 88 000,
        // (120 000 + 24 · 88 000) / 24 = 93 000 на все 24 месяца. Ни в доходах, ни в платежах плана их нет.
        assertEquals(List(24) { rub(93_000) }, e.plan.map { it.life })
        assertEquals(List(24) { rub(93_000) }, Engine(profile()).plan.map { it.life })
        assertTrue(e.incomes(nov).none { it.ref.startsWith("rec:div") } && e.fixed(nov).none { it.ref.startsWith("rec:fee") })
        assertEquals(listOf("rec:div:2026-11-15", "rec:fee:2026-11-20"), e.savingsOps(nov).map { it.ref })
        // Остатки идут как раньше. 12 декабря «Карта»: 50 000 + 2 · 100 000 − 12 000 = 238 000. 21 декабря «Вклад»: 10 000 + 2 · (3 000 − 500) = 15 000.
        assertEquals(rub(238_000), e.balances(Date(2026, 12, 12)).first { it.name == "Карта" }.balance)
        assertEquals(rub(15_000), e.balances(Date(2026, 12, 21)).first { it.name == "Вклад" }.balance)
        val acc = e.balances(today)
        assertEquals(rub(10_000), acc.first { it.name == "Вклад" }.balance)
        assertEquals(listOf(rub(12_500), rub(15_000), rub(17_500)),
            listOf(nov, YearMonth(2026, 12), YearMonth(2027, 1)).map { e.savings(acc, today, nov, it)["Вклад"] })
        // Сегодня 16 ноября: проценты 15-го уже в остатке (10 000 + 3 000), второй раз не считаются. Конец ноября 13 000 − 500 = 12 500.
        val t2 = Date(2026, 11, 16)
        val acc2 = e.balances(t2)
        assertEquals(rub(13_000), acc2.first { it.name == "Вклад" }.balance)
        assertEquals(rub(12_500), e.savings(acc2, t2, nov, nov)["Вклад"])
    }

    @Test fun transferFromSavingsOverBalanceWarns() {
        // С «Вклада» на «Карту» по 5 000 каждого 10-го: 10 ноября 10 000 → 5 000, 10 декабря → 0, 10 января взять нечего.
        val back = Recurring("back", "Из накоплений", RecKind.TRANSFER, rub(5_000), Date(2026, 11, 10), account = "Вклад", to = "Карта")
        val e = Engine(profile(back))
        val first = e.savingsShortfalls.first()
        assertEquals(Engine.SavingsShort("rec:back:2027-01-10", "Из накоплений", "Вклад", Date(2027, 1, 10), rub(5_000), 0L, 0L), first)
        // Деньги на жизнь получают только взятое: 5 000 в ноябре и в декабре, дальше ничего (решение тим-лида, №20).
        // (120 000 + 24 · 88 000 + 2 · 5 000) / 24 = 2 242 000 / 24 = 93 416,67, вниз до 100: 93 400.
        assertEquals(List(24) { rub(93_400) }, e.plan.map { it.life })
        assertEquals(listOf(rub(5_000), rub(5_000), 0L), listOf(nov, YearMonth(2026, 12), YearMonth(2027, 1)).map { m -> e.incomes(m).filter { it.ref.startsWith("rec:back") }.sumOf { it.amount } })
        val risk = Radar.risks(e, today, today, today).first { it.kind == "savings" }
        assertEquals(Date(2027, 1, 10), risk.date)
        assertEquals(rub(5_000), risk.amount)
        // Доход 2 000 на «Вклад» каждого 5-го с января: 5 января остаток 2 000, 10 января берётся 2 000 из 5 000.
        val dep = Recurring("dep", "Пополнение", RecKind.INCOME, rub(2_000), Date(2027, 1, 5), account = "Вклад")
        val e2 = Engine(profile(back, dep))
        assertEquals(Engine.SavingsShort("rec:back:2027-01-10", "Из накоплений", "Вклад", Date(2027, 1, 10), rub(5_000), rub(2_000), rub(2_000)), e2.savingsShortfalls.first())
        // С января каждого месяца приходит 2 000 и берутся те же 2 000 (на 22 месяца), в ноябре и декабре по 5 000. Само пополнение жизнь не меняет:
        // (120 000 + 24 · 88 000 + 10 000 + 22 · 2 000) / 24 = 2 286 000 / 24 = 95 250, вниз до 100: 95 200.
        assertEquals(List(24) { rub(95_200) }, e2.plan.map { it.life })
        // На «Вкладе» в конце каждого месяца с января 0: пополнение 2 000 ушло переводом.
        val acc2 = e2.balances(today)
        assertEquals(listOf(rub(5_000), 0L, 0L, 0L), listOf(nov, YearMonth(2026, 12), YearMonth(2027, 1), YearMonth(2027, 2)).map { e2.savings(acc2, today, nov, it)["Вклад"] })
    }

    @Test fun enoughSavingsNoWarning() {
        // 5 000 в месяц с 10 000 и пополнением 5 000 каждого 5-го: остатка всегда хватает.
        val back = Recurring("back", "Из накоплений", RecKind.TRANSFER, rub(5_000), Date(2026, 11, 10), account = "Вклад", to = "Карта")
        val dep = Recurring("dep", "Пополнение", RecKind.INCOME, rub(5_000), Date(2026, 11, 5), account = "Вклад")
        val e = Engine(profile(back, dep))
        assertTrue(e.savingsShortfalls.isEmpty())
        assertTrue(Radar.risks(e, today, today, today).none { it.kind == "savings" })
    }
}
