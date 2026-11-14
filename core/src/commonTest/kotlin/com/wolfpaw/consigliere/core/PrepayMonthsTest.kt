package com.wolfpaw.consigliere.core

import com.wolfpaw.consigliere.core.store.ProfileJson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Задача №32: досрочка с месяца [Profile.prepayFrom] и месяцы без досрочки [Profile.prepaySkip] (FIN-PAYOFF).
 * Учебный пример: досрочка 15 000, Кредитка (индекс 0) закрывается в июне 2027, её платёж 2 600 дальше идёт в досрочку (снежный ком).
 * Числа ниже — из расчёта учебного примера, перепроверены по графику кредитов.
 */
class PrepayMonthsTest {
    private val base = Demo.profile.copy(demo = false)
    private fun ym(y: Int, m: Int) = YearMonth(y, m)
    private fun Engine.prepayOf(m: YearMonth) = fixed(m).filter { it.kind == Flow.Kind.PREPAY }.sumOf { it.amount }
    private fun Engine.fixedOf(m: YearMonth) = plan.first { it.ym == m }.fixed
    private fun Engine.lifeOf(m: YearMonth) = plan.first { it.ym == m }.life

    @Test fun startFromFebruary() {
        val e0 = Engine(base)
        val e = Engine(base.copy(prepayFrom = ym(2027, 2)))
        // До февраля 2027 досрочки нет: обязательные траты ноября на 15 000 меньше (52 042 -> 37 042).
        for (m in listOf(ym(2026, 11), ym(2026, 12), ym(2027, 1))) {
            assertEquals(0, e.prepayOf(m))
            assertEquals(rub(15_000), e0.prepayOf(m))
            assertEquals(rub(52_042), e0.fixedOf(m))
            assertEquals(rub(37_042), e.fixedOf(m))
        }
        // Деньги на жизнь в первой ступеньке больше: 51 600 вместо 45 000 (освободившиеся 45 000 за три месяца делятся на весь срок до узкого месяца).
        assertEquals(rub(45_000), e0.lifeOf(ym(2026, 11)))
        assertEquals(rub(51_600), e.lifeOf(ym(2026, 11)))
        // С февраля досрочка 15 000 как обычно; Кредитка не гасилась три месяца: остаток на январь 118 869,14 вместо 72 814,78.
        assertEquals(rub(15_000), e.prepayOf(ym(2027, 2)))
        assertEquals(11_886_914L, e.loanMonths.first { it.ym == ym(2027, 1) }.balances[0])
        assertEquals(7_281_478L, e0.loanMonths.first { it.ym == ym(2027, 1) }.balances[0])
        // Резерв нигде не уходит в минус.
        assertTrue(e.plan.all { it.reserveEnd >= 0 })
    }

    @Test fun skippedJulyAlsoSkipsSnowball() {
        val e0 = Engine(base)
        val e = Engine(base.copy(prepaySkip = setOf(ym(2027, 7))))
        val jul = ym(2027, 7)
        // Без исключения в июле 2027 в досрочку идёт 15 000 и платёж закрытой Кредитки 2 600 = 17 600.
        assertEquals(rub(17_600), e0.prepayOf(jul))
        // С исключением в июле нет ни суммы, ни снежного кома: обязательные траты 45 042 - 17 600 = 27 442, на жизнь 57 100 вместо 51 300.
        assertEquals(0, e.prepayOf(jul))
        assertEquals(rub(27_442), e.fixedOf(jul))
        assertEquals(rub(51_300), e0.lifeOf(jul))
        assertEquals(rub(57_100), e.lifeOf(jul))
        // Месяцы до и после работают как обычно; в августе снежный ком снова 17 600.
        assertEquals(rub(15_000), e.prepayOf(ym(2027, 6)))
        assertEquals(rub(17_600), e.prepayOf(ym(2027, 8)))
        // Долг Потребкредита (индекс 1) в июле не уменьшился на досрочку: 111 655,21 против 94 055,21 (разница ровно 17 600).
        assertEquals(11_165_521L, e.loanMonths.first { it.ym == jul }.balances[1])
        assertEquals(9_405_521L, e0.loanMonths.first { it.ym == jul }.balances[1])
        assertTrue(e.plan.all { it.reserveEnd >= 0 })
    }

    @Test fun onceStillWorksInSkippedMonth() {
        val once = OncePrepay("o1", Date(2027, 7, 10), 1, rub(5_000), "Карта")
        val p = base.copy(prepaySkip = setOf(ym(2027, 7)), prepayOnce = listOf(once))
        // В исключённом июле идёт только разовая досрочка 5 000.
        assertEquals(rub(5_000), p.loanSchedule(generateSequence(p.startMonth) { it.next() }.take(10).toList()).first { it.ym == ym(2027, 7) }.prepay)
        assertEquals(rub(5_000), Engine(p).prepayOf(ym(2027, 7)))
    }

    @Test fun noExtraSkipsExtraAndFreed() {
        // Ставка 0. Ноябрь: А 10 000 - 5 000 - досрочка 2 000 = 3 000. Декабрь: платёж 3 000 закрывает А, досрочка 2 000 идёт в Б.
        // Январь и февраль: платёж А (5 000) освободился и идёт в досрочку вместе с 2 000 = 7 000.
        val loans = listOf(Loan("А", rub(10_000), 0, rub(5_000)), Loan("Б", rub(100_000), 0, rub(1_000)))
        val months = generateSequence(YearMonth(2026, 11)) { it.next() }.take(4).toList()
        assertEquals(listOf(rub(2_000), rub(2_000), rub(7_000), rub(7_000)), payoff(loans, rub(2_000), months).map { it.prepay })
        // Январь без досрочки: ни 2 000, ни освободившихся 5 000; февраль как обычно.
        assertEquals(listOf(rub(2_000), rub(2_000), 0, rub(7_000)), payoff(loans, rub(2_000), months, noExtra = { it == YearMonth(2027, 1) }).map { it.prepay })
    }

    @Test fun roundTrip() {
        val p = base.copy(prepayFrom = ym(2027, 2), prepaySkip = setOf(ym(2027, 7), ym(2027, 8)))
        val text = ProfileJson.write(p)
        assertEquals(p, ProfileJson.read(text))
        assertTrue(text.contains("prepayFrom") && text.contains("prepaySkip"))
        // Значения по умолчанию в файл не пишутся, старый файл читается без этих полей.
        val plain = ProfileJson.write(base)
        assertFalse(plain.contains("prepayFrom") || plain.contains("prepaySkip"))
        val back = ProfileJson.read(plain)
        assertEquals(null, back.prepayFrom)
        assertEquals(emptySet(), back.prepaySkip)
        assertEquals(base, back)
    }
}
