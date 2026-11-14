package com.wolfpaw.consigliere.core

import com.wolfpaw.consigliere.core.store.ProfileJson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Кредитка: снятие наличных, переводы, комиссии, условия с даты (задача №14). Числа посчитаны вручную, расчёт в комментариях.
 * Условия снятия в тестах: ставка 59,9% (5990 bp), комиссия 3,9% (390 bp), не меньше 390 ₽. Обычная ставка карты 27,9%,
 * льгота по месяцам, 4 месяца. Проценты = остаток × дни × ставка / 365 (копейки округляются один раз на год и ставку).
 * Сегодня в тестах — 18 ноября 2026 (дата остатков учебного примера).
 */
class CardCashTest {
    private val name = "Кредитка"
    private val today = Demo.today
    private val cashT = CashTerms(5990, 390, rub(390), false)

    private fun terms(cash: CashTerms? = cashT, grace: Int = 4) = CardTerms("c1", GraceMode.MONTHS, grace, 5, 2790, 0, 0, 25, cash = cash)

    /** Учебный пример с кредиткой [t] и долгом [debt] (прежний кредит с этим именем убран). */
    private fun card(t: CardTerms, debt: Kop = 0, ops: List<Op> = emptyList()): Profile {
        val base = Demo.profile.copy(demo = false)
        val p = base.copy(accounts = base.accounts.map { if (it.kind == Account.Kind.CARD) it.copy(balance = -debt) else it })
        val q = AccountEdits.setCardTerms(p, name, t)
        return q.copy(ops = q.ops + ops)
    }

    private var seq = 0
    private fun send(p: Profile, amount: Long, d: Date, to: String = "Карта", from: String = name) =
        CardCash.transfer(p, from, to, rub(amount), d, "$from → $to") { "t${seq++}" }

    private fun run(p: Profile) = Engine(p).cards.getValue(name)
    private fun balance(p: Profile, acc: String) = Engine(p).balances(today).first { it.name == acc }.balance

    // ---------- Комиссия ----------

    /**
     * Процент и минимум: 3,9% от 50 000 = 1 950 ₽ (больше минимума 390); 3,9% от 5 000 = 195 ₽ — меньше минимума, берётся 390;
     * 3,9% от 10 000 = 390 ровно. С нулевой суммы комиссии нет.
     */
    @Test fun feeIsPercentNotLessThanMinimum() {
        assertEquals(rub(1_950), cashT.fee(rub(50_000)))
        assertEquals(rub(390), cashT.fee(rub(5_000)))
        assertEquals(rub(390), cashT.fee(rub(10_000)))
        assertEquals(0L, cashT.fee(0))
        assertEquals(0L, CashTerms().fee(rub(50_000)))
    }

    /** Перевод 50 000 с карты на «Карту»: две записи «Перевод» и комиссия 1 950 ₽ с карты расходом «Комиссии банков». */
    @Test fun transferWritesPairAndFee() {
        val p = send(card(terms()), 50_000, today)
        assertEquals(listOf(-rub(50_000) to name, rub(50_000) to "Карта", -rub(1_950) to name), p.ops.takeLast(3).map { it.amount to it.account })
        assertEquals(listOf(OpCat.TRANSFER, OpCat.TRANSFER, OpCat.FEE), p.ops.takeLast(3).map { it.category })
        assertTrue(p.ops.last().note.startsWith(CardCash.FEE_NOTE))
        // Без условий снятия, и с обычного счёта: только пара.
        assertEquals(2, send(card(terms(cash = null)), 50_000, today).ops.size - Demo.profile.ops.size)
        assertEquals(2, send(card(terms()), 5_000, today, to = "Наличные", from = "Карта").ops.size - Demo.profile.ops.size)
    }

    // ---------- Ставка ----------

    /**
     * Снятие 50 000 20 ноября при условиях снятия без льготы; обычная покупка 10 000 в тот же день по льготе.
     * Комиссия 1 950 ₽ входит в долг снятия: основной долг 51 950. Проценты по ставке снятия 59,9% со дня снятия (день входит),
     * на 30 ноября 11 дней: 51 950 × 0,599 × 11 / 365 = 937,80. Покупка по льготе процентов не приносит (срок 28 февраля).
     */
    @Test fun cashHasOwnRateAndPurchaseKeepsGrace() {
        val buy = Op("b", Date(2026, 11, 20), -rub(10_000), name, "Продукты", "Покупка")
        val r = run(send(card(terms(), ops = listOf(buy)), 50_000, Date(2026, 11, 20)))
        assertEquals(listOf(CardGroup(Date(2027, 2, 28), rub(10_000), 0, false, false, false), CardGroup(null, rub(51_950), 93_780, true, false, true)),
            r.at(Date(2026, 11, 30)).groups)
        assertEquals(93_780L, r.at(Date(2026, 11, 30)).interest)
        assertEquals(rub(61_950), r.at(Date(2026, 11, 30)).principal)
    }

    /** Без условий снятия перевод с карты считается покупкой, как раньше: 50 000 по льготе до 28 февраля, процентов и комиссии нет. */
    @Test fun withoutCashTermsTransferIsPlainPurchase() {
        val r = run(send(card(terms(cash = null)), 50_000, Date(2026, 11, 20)))
        assertEquals(listOf(CardGroup(Date(2027, 2, 28), rub(50_000), 0, false, false, false)), r.at(Date(2026, 11, 30)).groups)
    }

    // ---------- Льгота и без льготы ----------

    /**
     * Льгота снятия включена: срок как у покупок, 20 ноября по месяцам, 4 месяца → до 28 февраля 2027. До срока процентов нет,
     * в срок деньги уходят одной строкой 51 950 (тело и комиссия), в план она не входит: снятие деньги на жизнь не тратило.
     */
    @Test fun cashWithGraceHasNoInterestUntilDeadline() {
        val r = run(send(card(terms(cashT.copy(grace = true))), 50_000, Date(2026, 11, 20)))
        assertEquals(listOf(CardGroup(Date(2027, 2, 28), rub(51_950), 0, false, false, true)), r.at(Date(2027, 2, 27)).groups)
        assertEquals(listOf(Date(2027, 2, 28) to rub(51_950)), r.flows.map { it.date to it.amount })
        assertTrue(r.flows.all { it.ref.startsWith("cardcash:") && !CardLedger.inPlan(it) })
        assertEquals(0L, r.states.last().accrued)
    }

    /**
     * Льготы нет: проценты со дня снятия по 27 февраля 2027 включительно, остаток 51 950 весь срок.
     * 2026 год: 20 ноября–31 декабря = 42 дня → 51 950 × 0,599 × 42 / 365 = 3 580,71.
     * 2027 год: 31 + 27 = 58 дней → 51 950 × 0,599 × 58 / 365 = 4 944,79. Итого 8 525,50. Строки погашения в плане нет.
     */
    @Test fun cashWithoutGraceChargesInterestFromDay() {
        val r = run(send(card(terms()), 50_000, Date(2026, 11, 20)))
        assertEquals(listOf(CardGroup(null, rub(51_950), 852_550, true, false, true)), r.at(Date(2027, 2, 27)).groups)
        assertTrue(r.flows.isEmpty())
    }

    // ---------- Деньги на жизнь, долг, капитал ----------

    /**
     * Перевод 50 000 с кредитки на свою «Карту» сегодня, без комиссии (условия снятия: ставка 0, комиссия 0). Это заём:
     * - деньги на жизнь не меняются: остаток части и месяца те же, траты те же, доходом перевод не считается;
     * - долг карты 0 → 50 000, свои деньги 34 900 → 84 900 (Карта 31 900 + 50 000, Наличные 3 000);
     * - капитал: до 34 900 + 65 120 (Вклад 40 120 + Подушка 25 000) − 0 = 100 020; после 84 900 + 65 120 − 50 000 = 100 020.
     */
    @Test fun transferToOwnAccountIsLoanNotIncome() {
        val p0 = card(terms(CashTerms(0, 0, 0, false)))
        val p1 = send(p0, 50_000, today)
        val a = Engine(p0).now(today); val b = Engine(p1).now(today)
        assertEquals(a.partLeft(a.partIndex), b.partLeft(b.partIndex))
        assertEquals(a.monthLeft, b.monthLeft)
        assertEquals(a.spent, b.spent)
        assertEquals(a.month.life, b.month.life)
        assertEquals(rub(34_900), a.ownMoney); assertEquals(rub(84_900), b.ownMoney)
        assertEquals(0L, a.cardDebt); assertEquals(rub(50_000), b.cardDebt)
        assertEquals(rub(100_020), a.ownMoney + a.savings - a.cardDebt)
        assertEquals(rub(100_020), b.ownMoney + b.savings - b.cardDebt)
    }

    /**
     * То же с комиссией 3,9% не меньше 390 ₽: комиссия 1 950 ₽ — расход на жизнь сегодняшней части и долг карты.
     * Остаток месяца меньше ровно на 1 950; долг 50 000 + 1 950 = 51 950; капитал 84 900 + 65 120 − 51 950 = 98 070 = 100 020 − 1 950.
     */
    @Test fun feeIsLifeSpendAndDebt() {
        val p0 = card(terms(CashTerms(0, 390, rub(390), false)))
        val p1 = send(p0, 50_000, today)
        val a = Engine(p0).now(today); val b = Engine(p1).now(today)
        assertEquals(rub(1_950), a.monthLeft - b.monthLeft)
        assertEquals(rub(1_950), a.partLeft(a.partIndex) - b.partLeft(b.partIndex))
        assertEquals(rub(51_950), b.cardDebt)
        assertEquals(rub(98_070), b.ownMoney + b.savings - b.cardDebt)
    }

    /**
     * Прогноз капитала. Перевод 50 000 + комиссия 1 950 на свой счёт, проценты 0: в конце декабря долг карты 51 950, и вся эта сумма
     * лежит на своих счетах (50 000 пришли, 1 950 комиссия потрачена из денег на жизнь), поэтому «взятые деньги» 51 950: капитал
     * по плану не меняется. Перевод 20 000 на накопления (комиссия 3,9% = 780): долг 20 780; на счёт для жизни пришла только
     * комиссия-расход 780 (взятых денег 780), накопления выросли на 20 000 — капитал тоже не меняется.
     */
    @Test fun capitalForecastIgnoresLoan() {
        val dec = YearMonth(2026, 12)
        fun cap(p: Profile): Triple<Kop, Kop, Kop> {
            val e = Engine(p)
            val money = e.plan.first { it.ym == dec }.reserveEnd + e.savings(e.balances(today), today, today.ym, dec).values.sum() + e.cardBorrowed(dec)
            return Triple(money, e.cardDebts(dec).sum(), money - e.cardDebts(dec).sum())
        }
        val p0 = card(terms(CashTerms(0, 390, rub(390), false)))
        val base = cap(p0)
        val own = cap(send(p0, 50_000, today))
        assertEquals(rub(51_950), own.second)
        assertEquals(base.third, own.third)
        val sav = cap(send(p0, 20_000, today, to = "Вклад"))
        assertEquals(rub(20_780), sav.second)
        assertEquals(base.third, sav.third)
    }

    /** Повторяющийся перевод с кредитки остаётся запрещённым: правило не добавляется, а если оно попало в старый файл, ядро его не считает. */
    @Test fun recurringTransferFromCardStaysForbidden() {
        val p = card(terms())
        val r = Recurring("fc", "С кредитки", RecKind.TRANSFER, rub(5_000), Date(2026, 12, 10), account = name, to = "Карта")
        assertEquals(p, RecurringEdits.add(p, r))
        assertNull(Engine(p.copy(recurring = listOf(r))).transferLife(r))
    }

    // ---------- Во что обходится ----------

    /**
     * 50 000 по условиям снятия без льготы 20 ноября: комиссия 1 950, ставка 59,9%, проценты за месяц 50 000 × 0,599 / 12 = 2 495,83,
     * в первый месяц 1 950 + 2 495,83 = 4 445,83. С льготой до 28 февраля проценты не считаются: только комиссия 1 950.
     */
    @Test fun quoteShowsWhatItCosts() {
        val q = CardCash.quote(terms(), rub(50_000), Date(2026, 11, 20)) ?: error("нет условий")
        assertEquals(CashQuote(rub(50_000), rub(1_950), 5990, null, 249_583), q)
        assertEquals(444_583L, q.firstMonth)
        val g = CardCash.quote(terms(cashT.copy(grace = true)), rub(50_000), Date(2026, 11, 20)) ?: error("нет условий")
        assertEquals(Date(2027, 2, 28), g.graceUntil)
        assertEquals(rub(1_950), g.firstMonth)
        assertNull(CardCash.quote(terms(cash = null), rub(50_000), today))
    }

    // ---------- Условия с даты ----------

    /**
     * Старый долг 100 000 при 27,9%; с 1 января 2027 ставка 20% (запись «с даты»). Проценты на 10 января 2027:
     * 19 ноября–31 декабря 2026 = 43 дня по 27,9% → 100 000 × 0,279 × 43 / 365 = 3 286,85;
     * 1–10 января 2027 = 10 дней по 20% → 100 000 × 0,2 × 10 / 365 = 547,95. Итого 3 834,80 (без смены ставки было бы 4 051,23).
     */
    @Test fun rateChangeFromDateAppliesByDays() {
        val t = terms(cash = null).changedFrom(Date(2027, 1, 1), rateBp = 2000)
        assertEquals(2790, t.rateOn(Date(2026, 12, 31)))
        assertEquals(2000, t.rateOn(Date(2027, 1, 1)))
        val r = run(card(t, debt = rub(100_000)))
        assertEquals(383_480L, r.at(Date(2027, 1, 10)).interest)
        assertEquals(405_123L, run(card(terms(cash = null), debt = rub(100_000))).at(Date(2027, 1, 10)).interest)
        // Прошлое не меняется: на 31 декабря проценты те же, что без смены (328 685).
        assertEquals(328_685L, r.at(Date(2026, 12, 31)).interest)
    }

    /**
     * Ставка снятия с даты: снятие 50 000 + комиссия 1 950 = 51 950 с 20 ноября, ставка 59,9%, с 1 января 2027 — 40%.
     * На 10 января 2027: 2026 год 42 дня по 59,9% → 3 580,71; 2027 год 10 дней по 40% → 51 950 × 0,4 × 10 / 365 = 569,32. Итого 4 150,03.
     */
    @Test fun cashRateChangeFromDate() {
        val t = terms().changedFrom(Date(2027, 1, 1), cashRateBp = 4000)
        assertEquals(5990, t.cashRateOn(Date(2026, 12, 31)))
        assertEquals(4000, t.cashRateOn(Date(2027, 1, 1)))
        assertEquals(2790, t.rateOn(Date(2027, 1, 1)))
        val r = run(send(card(t), 50_000, Date(2026, 11, 20)))
        assertEquals(415_003L, r.at(Date(2027, 1, 10)).interest)
    }

    /** Запись с той же датой заменяется, будущую можно убрать; что не задано, берётся из условий на эту дату. */
    @Test fun changesReplaceAndRemove() {
        val p = card(terms(cash = null))
        val a = AccountEdits.changeCardFrom(p, name, Date(2027, 1, 1), rateBp = 2000)
        val b = AccountEdits.changeCardFrom(a, name, Date(2027, 1, 1), rateBp = 1900, minPctBp = 300)
        val t = b.accounts.first { it.name == name }.card ?: error("нет карты")
        assertEquals(listOf(CardChange(Date(2027, 1, 1), 1900, 300, 0, null)), t.changes)
        assertEquals(p, AccountEdits.removeCardChange(b, name, Date(2027, 1, 1)))
    }

    // ---------- Закрытие долга ----------

    /** Долга нет — «закрыта» с первого дня; долг, который ничем не гасится, до конца расчёта остаётся (null). */
    @Test fun closedOnFindsLastDayWithDebt() {
        assertEquals(today, run(card(terms(cash = null))).closedOn(today))
        assertNull(run(card(terms(cash = null), debt = rub(10_000))).closedOn(today))
    }

    // ---------- Данные ----------

    /** Новые поля пишутся только когда заданы; читаются обратно; старые файлы читаются без них. */
    @Test fun cashTermsAndChangesSurviveBackup() {
        val plain = card(terms(cash = null))
        val text = ProfileJson.write(plain)
        assertFalse(text.contains("\"cash\""))
        assertFalse(text.contains("\"changes\""))
        assertEquals(plain, ProfileJson.read(text))
        assertEquals(Demo.profile, ProfileJson.read(ProfileJson.write(Demo.profile)))
        val full = card(terms(cashT.copy(grace = true)).changedFrom(Date(2027, 1, 1), 2000, 300, rub(150), 4000).copy(onMiss = MissPolicy.KEEP_WITH_FINE, missFine = rub(500), missFineBp = 100))
        assertEquals(full, ProfileJson.read(ProfileJson.write(full)))
        // Условия без единого заданного значения (всё по умолчанию) тоже не теряются.
        val empty = card(terms(CashTerms()))
        assertEquals(empty, ProfileJson.read(ProfileJson.write(empty)))
        assertEquals(CashTerms(), ProfileJson.read(ProfileJson.write(empty)).accounts.first { it.name == name }.card?.cash)
    }
}
