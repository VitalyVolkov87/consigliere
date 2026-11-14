package com.wolfpaw.consigliere.core

import com.wolfpaw.consigliere.core.store.ProfileJson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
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

    private fun terms(cash: CashTerms? = cashT, grace: Int = 4, minPct: Int = 0, order: RepayOrder = RepayOrder.PURCHASES_FIRST) =
        CardTerms("c1", GraceMode.MONTHS, grace, 5, 2790, minPct, 0, 25, cash = cash, repayOrder = order)

    /**
     * Учебный пример с кредиткой [t] и долгом [debt] (прежний кредит с этим именем убран). Ежемесячная досрочка [prepay] по умолчанию 0:
     * иначе очередь досрочки (снятие без льготы стоит в ней по стратегии) гасила бы снятие, и числа тестов ниже зависели бы от учебного примера.
     */
    private fun card(t: CardTerms, debt: Kop = 0, ops: List<Op> = emptyList(), prepay: Kop = 0): Profile {
        val base = Demo.profile.copy(demo = false, prepay = prepay)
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
        // Кредитов в примере нет и досрочки нет: иначе платежи закрытого потребкредита шли бы в снятие (очередь досрочки), строки погашения были бы.
        val r = run(send(card(terms()), 50_000, Date(2026, 11, 20)).copy(loans = emptyList()))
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
        val a = AccountEdits.changeCardFrom(p, name, Date(2027, 1, 1), today, rateBp = 2000)
        val b = AccountEdits.changeCardFrom(a, name, Date(2027, 1, 1), today, rateBp = 1900, minPctBp = 300)
        val t = b.accounts.first { it.name == name }.card ?: error("нет карты")
        assertEquals(listOf(CardChange(Date(2027, 1, 1), 1900, 300, 0, null)), t.changes)
        assertEquals(p, AccountEdits.removeCardChange(b, name, Date(2027, 1, 1), today))
    }

    /**
     * Прошлое не меняется и в ядре, как в форме: условия «с даты» не раньше сегодняшнего дня (сегодня 18 ноября 2026 можно, 17-го нельзя),
     * убрать можно только запись позже сегодняшнего дня.
     */
    @Test fun changeFromDateRefusesThePast() {
        val p = card(terms(cash = null))
        assertFailsWith<IllegalArgumentException> { AccountEdits.changeCardFrom(p, name, Date(2026, 11, 17), today, rateBp = 2000) }
        val now = AccountEdits.changeCardFrom(p, name, today, today, rateBp = 2000)
        assertEquals(listOf(CardChange(today, 2000, 0, 0, null)), now.accounts.first { it.name == name }.card?.changes)
        assertFailsWith<IllegalArgumentException> { AccountEdits.removeCardChange(now, name, today, today) }
        assertEquals(p, AccountEdits.removeCardChange(now, name, today, today.plusDays(-1)))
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

    // ---------- Порядок погашения частей долга ----------

    private val sale = Date(2026, 11, 20)
    private val purchase50 = Op("b", sale, -rub(50_000), name, "Продукты", "Покупка")

    /**
     * Покупка 50 000 и снятие 50 000 с комиссией 1 950 (долг снятия 51 950) 20 ноября; минимум 3% от долга, выписка 5-го, платёж до 25-го,
     * срок льготы покупки 28 февраля 2027. Порядок «сначала покупки» (по умолчанию, худший для плана случай): платежи до срока идут в покупки,
     * снятие гасится последним. Минимум каждый месяц = 3% от основного долга + проценты на день выписки, платёж 25-го гасит сначала
     * проценты (по день платежа), остаток идёт в покупки:
     *  25 дек: минимум 3 058,50 + 1 364,08 = 4 422,58; проценты снятия на 25-е 35 дней = 2 983,92 (31 118,05 × 35 / 365), в покупки 1 438,66;
     *  25 янв: проценты 2 642,91, в покупки 1 395,49; 25 фев: проценты 2 642,90, в покупки 1 353,64.
     * К сроку 28 февраля план вносит остаток покупок: 50 000 − 1 438,66 − 1 395,49 − 1 353,64 = 45 812,21. Итого покупок погашено 50 000,
     * льгота не потеряна (проценты по покупкам 0). Снятие не уменьшалось ни рублём: 51 950, проценты по нему 59,9% с 20 ноября:
     * на 27 февраля 8 525,50 (как в cashWithoutGraceChargesInterestFromDay), на 28 февраля 8 610,75, из них 8 269,73 уплачено минимумами,
     * не уплачено 341,02 (3 дня после платежа 25-го).
     */
    @Test fun purchasesFirstKeepsGraceAndCashGoesLast() {
        val p = send(card(terms(minPct = 300), ops = listOf(purchase50)), 50_000, sale)
        val r = run(p)
        val toPurchases = r.flows.filter { it.ref.startsWith("cardmincash:") || it.ref.startsWith("cardcash:") }
        assertEquals(listOf(Date(2026, 12, 25) to 143_866L, Date(2027, 1, 25) to 139_549L, Date(2027, 2, 25) to 135_364L, Date(2027, 2, 28) to 4_581_221L),
            toPurchases.map { it.date to it.amount })
        assertEquals(rub(50_000), toPurchases.sumOf { it.amount })
        // Накануне срока покупки ещё в льготе и без процентов; в срок погашены, группы покупок нет, снятие не тронуто.
        assertEquals(CardGroup(Date(2027, 2, 28), 4_581_221L, 0, false, false, false), r.at(Date(2027, 2, 27)).groups.first())
        assertEquals(listOf(CardGroup(null, rub(51_950), 34_102, true, false, true)), r.at(Date(2027, 2, 28)).groups)
        assertEquals(852_550L, r.at(Date(2027, 2, 27)).accrued)
        assertEquals(861_075L, r.at(Date(2027, 2, 28)).accrued)
    }

    /**
     * То же при порядке «сначала снятие»: минимальные платежи идут в снятие, а покупки к сроку погашает план.
     * 25 дек: 4 422,58 целиком в плане (проценты 2 983,92 и основной долг снятия 1 438,66), покупкам ничего; 25 янв: 4 010,07 (в снятие 1 440,36);
     * 25 фев: 3 938,50 (в снятие 1 442,06). К 28 февраля снятие 51 950 − 1 438,66 − 1 440,36 − 1 442,06 = 47 628,92, проценты по нему
     * 8 362,73 за всё время (при порядке «сначала покупки» 8 610,75: разница 248,02 — как раз проценты на погашенное раньше), к сроку покупки
     * вносятся целиком 50 000 одной строкой.
     */
    @Test fun cashFirstPaysCashFromMinimums() {
        val p = send(card(terms(minPct = 300, order = RepayOrder.CASH_FIRST), ops = listOf(purchase50)), 50_000, sale)
        val r = run(p)
        assertTrue(r.flows.none { it.ref.startsWith("cardmincash:") })
        assertEquals(listOf(Date(2027, 2, 28) to rub(50_000)), r.flows.filter { it.ref.startsWith("cardcash:") }.map { it.date to it.amount })
        // Минимум — одна строка плана, в ней и основной долг снятия без льготы (гасится как кредит).
        val mins = r.flows.filter { it.ref.startsWith("cardmin:") }.take(3)
        assertEquals(listOf(Date(2026, 12, 25) to 442_258L, Date(2027, 1, 25) to 401_007L, Date(2027, 2, 25) to 393_850L), mins.map { it.date to it.amount })
        assertTrue(mins.all { CardLedger.inPlan(it) })
        assertEquals(listOf(CardGroup(null, 4_762_892L, 31_266L, true, false, true)), r.at(Date(2027, 2, 28)).groups)
        assertEquals(836_273L, r.at(Date(2027, 2, 28)).accrued)
        assertEquals(24_802L, run(send(card(terms(minPct = 300), ops = listOf(purchase50)), 50_000, sale)).at(Date(2027, 2, 28)).accrued - r.at(Date(2027, 2, 28)).accrued)
    }

    /** Порядок погашения хранится в файле, когда он не по умолчанию; по умолчанию поле не пишется, старые файлы читаются как «сначала покупки». */
    @Test fun repayOrderSurvivesBackup() {
        val first = card(terms())
        assertFalse(ProfileJson.write(first).contains("repayOrder"))
        assertEquals(RepayOrder.PURCHASES_FIRST, ProfileJson.read(ProfileJson.write(first)).accounts.first { it.name == name }.card?.repayOrder)
        val cashFirst = card(terms(order = RepayOrder.CASH_FIRST))
        assertTrue(ProfileJson.write(cashFirst).contains("\"repayOrder\""))
        assertEquals(cashFirst, ProfileJson.read(ProfileJson.write(cashFirst)))
    }

    // ---------- Очередь досрочки ----------

    /** Снятие 50 000 + комиссия 1 950 20 ноября, без льготы, минимум 3%, без кредитов: вся досрочка плана [prepay] идёт в снятие. */
    private fun queued(prepay: Long, strategy: String = "rate", withLoan: Boolean = false): Profile {
        val base = send(card(terms(minPct = 300), prepay = rub(prepay)), 50_000, sale)
        return base.copy(strategy = strategy, loans = if (withLoan) base.loans else emptyList())
    }

    /**
     * Досрочка идёт сверх минимального платежа и сначала гасит проценты снятия, остаток основной долг (353-ФЗ, ст. 5, п. 20); минимум платится всегда.
     * Снятие 51 950 (50 000 и комиссия 1 950) 20 ноября, 59,9% в год (31 118,05 в год), минимум 3% от основного долга плюс проценты на день выписки (5-е).
     * Досрочка 15 000, 20-е число с декабря (20 ноября снятия на день досрочки ещё нет):
     *  20 дек: проценты 30 дней 51 950 × 0,599 × 30 / 365 = 2 557,65, в основной долг 12 442,35, долг 39 507,65.
     *  25 дек: минимум 3% × 51 950 = 1 558,50 + проценты на 5 дек (16 дней) 1 364,08 = 2 922,58; проценты 20–24 дек (5 дней) 324,18, в основной долг 2 598,40, долг 36 909,25.
     *  20 янв: проценты 1 574,86, в основной долг 13 425,14, долг 23 484,11. 25 янв: минимум 1 834,14 = проценты 192,70 + основной долг 1 641,44, долг 21 842,67.
     *  20 фев: проценты 931,99, в основной долг 14 068,01, долг 7 774,66. 25 фев: минимум 1 085,43 = проценты 63,80 + основной долг 1 021,63, долг 6 753,03.
     *  20 мар: проценты 254,89 + весь основной долг 6 753,03 = 7 007,92 (меньше 15 000: внесено только то, что должен): долга больше нет, 25 марта минимума нет.
     * Досрочка 20 000: 20 дек 20 000 и 25 дек минимум 2 922,58 (проценты 283,15, основной долг 2 639,43); 20 янв 20 000 (проценты 1 359,77, долг после 13 227,99);
     * 25 янв минимум 1 583,63 (проценты 108,54, основной долг 1 475,09, долг 11 752,90); 20 фев проценты 501,48 + долг 11 752,90 = 12 254,38, долг закрыт.
     * Без досрочки минимум платится один (проценты за месяц на счёте 59,9% больше его процентной части): основной долг 51 950 остаётся до конца плана, закрытия нет.
     */
    @Test fun cashWithoutGraceClosesByPrepay() {
        val a = run(queued(15_000))
        assertEquals(listOf(Date(2026, 12, 20) to rub(15_000), Date(2027, 1, 20) to rub(15_000), Date(2027, 2, 20) to rub(15_000), Date(2027, 3, 20) to 700_792L),
            a.flows.filter { it.ref.startsWith("cardpre:") }.map { it.date to it.amount })
        assertTrue(a.flows.filter { it.ref.startsWith("cardpre:") }.all { CardLedger.inPlan(it) && it.kind == Flow.Kind.PREPAY })
        assertEquals(listOf(Date(2026, 12, 25) to 292_258L, Date(2027, 1, 25) to 183_414L, Date(2027, 2, 25) to 108_543L),
            a.flows.filter { it.ref.startsWith("cardmin:") }.map { it.date to it.amount })
        assertEquals(2_184_267L, a.at(Date(2027, 1, 31)).principal)
        assertEquals(Date(2027, 3, 20), a.closedOn(today))
        val b = run(queued(20_000))
        assertEquals(listOf(Date(2026, 12, 20) to rub(20_000), Date(2027, 1, 20) to rub(20_000), Date(2027, 2, 20) to 1_225_438L),
            b.flows.filter { it.ref.startsWith("cardpre:") }.map { it.date to it.amount })
        assertEquals(listOf(Date(2026, 12, 25) to 292_258L, Date(2027, 1, 25) to 158_363L), b.flows.filter { it.ref.startsWith("cardmin:") }.map { it.date to it.amount })
        assertEquals(Date(2027, 2, 20), b.closedOn(today))
        val none = run(queued(0))
        assertTrue(none.flows.none { it.ref.startsWith("cardpre:") })
        assertNull(none.closedOn(today))
        assertEquals(rub(51_950), none.at(Date(2028, 10, 31)).principal)
    }

    /**
     * Очередь идёт по стратегии: «сначала дорогие» — снятие под 59,9% впереди потребкредита под 14,9%, и 20 декабря всю досрочку 15 000 получает карта
     * (потребкредит ничего; закрыта 20 марта 2027, как без кредитов); «как в списке» — карта в конце списка, 15 000 уходят в потребкредит, карта получает деньги, только когда он закрыт.
     */
    @Test fun prepayQueueFollowsStrategy() {
        val dec = YearMonth(2026, 12)
        fun amounts(p: Profile, prefix: String) = Engine(p).fixed(dec).filter { it.ref.startsWith(prefix) }.map { it.amount }
        val rate = queued(15_000, "rate", withLoan = true)
        assertEquals(listOf(rub(15_000)), amounts(rate, "cardpre:"))
        assertEquals(emptyList(), amounts(rate, "prepay:"))
        assertEquals(Date(2027, 3, 20), run(rate).closedOn(today))
        val list = queued(15_000, "custom", withLoan = true)
        assertEquals(emptyList(), amounts(list, "cardpre:"))
        assertEquals(listOf(rub(15_000)), amounts(list, "prepay:"))
        val late = run(list).closedOn(today)
        assertTrue(late == null || late > Date(2027, 3, 20))
    }

    private class Partial(val take: Kop) : ExtDebt {
        override val rateBp = 5990
        override val size = rub(20_000)
        override fun room(ym: YearMonth) = rub(10_000)
        override fun repay(ym: YearMonth, x: Kop) = minOf(x, take)
    }

    /**
     * Долг очереди принял меньше, чем ему дали: остаток бюджета идёт следующему долгу. Досрочка 10 000, снятие первое в очереди и берёт только 3 000,
     * кредит без процентов (50 000, платёж 5 000): после платежа 45 000, досрочка в него 10 000 − 3 000 = 7 000, остаток 38 000.
     */
    @Test fun unusedPrepayGoesToNextDebt() {
        val loans = listOf(Loan("Л", rub(50_000), 0, rub(5_000)))
        val ext = listOf(Partial(rub(3_000)))
        val m = payoff(loans, rub(10_000), listOf(YearMonth(2026, 12)), order = listOf(1, 0), ext = ext).single()
        assertEquals(rub(7_000), m.prepay)
        assertEquals(listOf(rub(38_000)), m.balances)
    }

    /** Снятие с льготой и карты без снятия в очередь не встают: досрочки карте нет, график кредитов учебного примера прежний. */
    @Test fun cashWithGraceStaysOutOfTheQueue() {
        val withGrace = send(card(terms(cashT.copy(grace = true), minPct = 300), prepay = rub(15_000)), 50_000, sale)
        assertTrue(Engine(withGrace).fixed(YearMonth(2026, 12)).none { it.ref.startsWith("cardpre:") })
        assertEquals(Demo.loanMonths.map { it.balances }, Engine(Demo.profile).loanMonths.map { it.balances })
    }

    // ---------- Взятые деньги: у кого они лежат ----------

    private fun capitalAt(p: Profile, ym: YearMonth): Kop {
        val e = Engine(p)
        return e.plan.first { it.ym == ym }.reserveEnd + e.savings(e.balances(today), today, today.ym, ym).values.sum() + e.cardBorrowed(ym) - e.cardDebts(ym).sum()
    }

    /**
     * Карта без условий снятия, перевод 20 000 на накопительный «Вклад»: в долге покупок 20 000, накопления тоже выросли на 20 000 —
     * капитал на конец декабря не меняется (взятые деньги 0, они не лежат на счёте для жизни). Перевод на свой счёт «Карта» тоже
     * капитал не меняет: 20 000 лежат на свободном счёте и входят во взятые деньги.
     */
    @Test fun transferWithoutCashTermsToSavingsDoesNotGrowCapital() {
        val dec = YearMonth(2026, 12)
        val p0 = card(terms(cash = null))
        val base = capitalAt(p0, dec)
        val toSavings = send(p0, 20_000, today, to = "Вклад")
        assertEquals(rub(20_000), Engine(toSavings).cardDebts(dec).sum())
        assertEquals(0L, Engine(toSavings).cardBorrowed(dec))
        assertEquals(base, capitalAt(toSavings, dec))
        val toOwn = send(p0, 20_000, today)
        assertEquals(rub(20_000), Engine(toOwn).cardBorrowed(dec))
        assertEquals(base, capitalAt(toOwn, dec))
    }

    /**
     * Снятие без льготы гасится из плана (досрочкой, она уменьшает резерв): взятые деньги при этом остаются на счёте, а долг убывает,
     * поэтому «взятые деньги» не убывают вместе с долгом. Перевод 50 000 с комиссией 1 950 на свой счёт, досрочка 15 000 20 декабря и 20 января:
     * на конец января основной долг 21 842,67 (досрочки 15 000 + 15 000 гасят проценты 2 557,65 и 1 574,86 и основной долг 12 442,35 и 13 425,14, минимумы 25-го ещё 2 598,40 и 1 641,44: 51 950 − 12 442,35 − 2 598,40 − 13 425,14 − 1 641,44), взятые деньги по-прежнему 51 950.
     */
    @Test fun creditCashBorrowedStaysWhileRepaidFromPlan() {
        val jan = YearMonth(2027, 1)
        val e = Engine(queued(15_000))
        assertEquals(2_184_267L, e.cards.getValue(name).at(jan.last).principal)
        assertEquals(rub(51_950), e.cardBorrowed(jan))
    }

    // ---------- Связь записей перевода ----------

    /** Три записи перевода (списание, зачисление, комиссия) связаны одной ссылкой; запись без связи (старая, обычная трата) остаётся одна. */
    @Test fun transferOpsAreLinked() {
        val p = send(card(terms()), 50_000, sale)
        val three = p.ops.takeLast(3)
        assertEquals(listOf("t0"), three.map { it.pair }.distinct())
        assertEquals(listOf("t0", "t1", "t2"), three.map { it.id })
        // Без комиссии (нет условий снятия) связаны две.
        assertEquals(listOf("t3"), send(card(terms(cash = null)), 50_000, sale).ops.takeLast(2).map { it.pair }.distinct())
        assertEquals("", Demo.profile.ops.first().pair)
        // Запись-комиссия узнаётся по связи и категории, а не по названию: правка названия её не прячет; своя трата «Комиссии банков» не снятие.
        val fee = three.last().copy(note = "Моя комиссия")
        assertTrue(CardCash.isFee(fee) && CardCash.isCash(fee))
        assertFalse(CardCash.isFee(fee.copy(pair = "")))
        assertTrue(CardCash.isFee(fee.copy(pair = "", note = "${CardCash.FEE_NOTE}: старый перевод")))
        val renamed = p.copy(ops = p.ops.map { if (it.id == "t2") fee else it })
        assertEquals(run(p).at(sale).groups, run(renamed).at(sale).groups)
        assertEquals(rub(51_950), run(renamed).at(sale).principal)
    }

    /** Связь хранится в файле: запись → чтение; у обычных записей поле не пишется. */
    @Test fun pairSurvivesBackup() {
        val p = send(card(terms()), 50_000, sale)
        assertEquals(p, ProfileJson.read(ProfileJson.write(p)))
        assertEquals(3, Regex("\"pair\"").findAll(ProfileJson.write(p)).count())
        assertFalse(ProfileJson.write(Demo.profile).contains("\"pair\""))
    }

    /** Удаление любой из трёх записей удаляет все три; запись без связи удаляется одна. */
    @Test fun deletingOneTransferOpDeletesAllThree() {
        val p = send(card(terms()), 50_000, sale)
        val before = card(terms()).ops
        assertEquals(before, Purchases.delete(p, "t0").ops)
        assertEquals(before, Purchases.delete(p, "t1").ops)
        assertEquals(before, Purchases.delete(p, "t2").ops)
        // Старые записи без связи: как раньше, только выбранная.
        val old = p.copy(ops = p.ops.map { if (it.pair.isNotEmpty()) it.copy(pair = "") else it })
        assertEquals(old.ops.size - 1, Purchases.delete(old, "t1").ops.size)
    }

    /**
     * Правка любой из трёх записей правит все: сумма 50 000 → 30 000, день 22 ноября, название. Комиссия пересчитывается по условиям карты:
     * 3,9% от 30 000 = 1 170 (больше минимума 390). Правка комиссии меняет только её (сумму и название), день общий у всех трёх.
     */
    @Test fun editingOneTransferOpEditsAllThree() {
        val p = send(card(terms()), 50_000, sale)
        val day = Date(2026, 11, 22)
        val edited = Purchases.replace(Engine(p), p.ops.first { it.id == "t1" }.copy(amount = rub(30_000), date = day, note = "На подарок")) ?: error("правка не прошла")
        val three = edited.ops.takeLast(3)
        assertEquals(listOf(-rub(30_000), rub(30_000), -rub(1_170)), three.map { it.amount })
        assertEquals(listOf(day), three.map { it.date }.distinct())
        assertEquals(listOf("На подарок", "На подарок", "${CardCash.FEE_NOTE}: На подарок"), three.map { it.note })
        assertEquals(listOf(name, "Карта", name), three.map { it.account })
        assertEquals(p.ops.size, edited.ops.size)
        val fee = Purchases.replace(Engine(p), p.ops.first { it.id == "t2" }.copy(amount = -rub(2_000), date = day)) ?: error("правка не прошла")
        assertEquals(listOf(-rub(50_000), rub(50_000), -rub(2_000)), fee.ops.takeLast(3).map { it.amount })
        assertEquals(listOf(day), fee.ops.takeLast(3).map { it.date }.distinct())
        // Без комиссии (нет условий снятия) правятся две записи.
        val plain = send(card(terms(cash = null)), 50_000, sale)
        val e2 = Purchases.replace(Engine(plain), plain.ops.first { it.id == "t3" }.copy(amount = -rub(10_000))) ?: error("правка не прошла")
        assertEquals(listOf(-rub(10_000), rub(10_000)), e2.ops.takeLast(2).map { it.amount })
    }
}
