package com.wolfpaw.consigliere.core.model

import com.wolfpaw.consigliere.core.Currencies
import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.model.ShortagePolicy
import com.wolfpaw.consigliere.core.divRound
import com.wolfpaw.consigliere.core.inflated
import com.wolfpaw.consigliere.core.rub

import kotlinx.serialization.Serializable

/**
 * Счёт. Долг карты - это [debt], то есть одно поле; сроки льготы задают только когда платить, а не сколько.
 * В прежней версии долг можно было ввести строками банка, а остаток счёта оставить нулём: деньги терялись.
 *
 * Вид счёта ([Kind]) говорит, где лежат деньги, и больше ничего. Свободные это деньги или накопления,
 * решает отдельная галочка [savings]: постановка владельца 24.11 требует разделить эти две вещи.
 */
@Serializable
data class Account(
    val id: AccountId,
    val name: String,
    val kind: Kind,
    /** Деньги на счёте. У кредитной карты это остаток своих денег: переплата бывает положительной. */
    val balance: Kop,
    /**
     * Ставка на остаток, процентов годовых: 10 процентов это [Bp] 1000. Ноль значит «проценты
     * не начисляются», и тогда план не меняется ни на копейку. Проценты идут доходом месяца,
     * а налог с них расходом того же месяца (решение владельца 28.11, `B-35`).
     *
     * У кредитной карты это ставка на свои деньги ([balance]), а не на долг: ставка по долгу живёт
     * в [card], и вторая ставка её не заменяет.
     */
    val rateBp: Bp = Bp(0),
    /**
     * Галочка «Накопления». Отдельная от вида и может стоять у любого счёта: такой счёт не входит
     * в свободные деньги и в сумму на жизнь, платить с него нельзя, снять можно только переводом.
     */
    val savings: Boolean = false,
    /** Долг по кредитной карте. У остальных счетов всегда ноль. */
    val debt: Kop = Kop(0),
    /** Лимит кредитной карты; ноль у остальных счетов. */
    val limit: Kop = Kop(0),
    /** Условия льготного периода кредитной карты; null значит карта без расчёта льготы. */
    val card: CardTerms? = null,
    /**
     * Валюта счёта: код из справочника (`RUB`, `USD`, `JPY`). Суммы счёта ([balance], [debt], [limit])
     * хранятся в мелких единицах этой валюты, как копейки у рубля: у йены разрядов нет вовсе.
     */
    val currency: String = "RUB",
    /**
     * Кэшбэк карты (решение владельца 28.11, `B-55`); null значит «кэшбэка нет».
     * Бывает только у карт: у наличных и вклада покупок с карты не бывает.
     */
    val cashback: Cashback? = null,

    /** Название банка строкой: «ВТБ», «Т-Банк». Пусто значит не задан (`B-333`). */
    val bank: String = "",

    /** Номер цвета метки из палитры 8; 0 значит без метки (`B-333`). */
    val colorIndex: Int = 0,

    /**
     * Дата открытия счёта (ответ владельца 17.12, `B-578` пункт 3, `B-579`). С неё у счёта
     * начинается история и идут проценты на остаток (B-577). null у файлов схемы 59 и старше:
     * при чтении подставляется прежняя точка отсчёта.
     */
    val openedOn: Date? = null,

    /**
     * История изменений параметров счёта с даты (волна 329, `B-581`): ставка, лимит, накопления,
     * валюта, кэшбэк. Новое значение действует с даты до конца расчёта или до следующей записи.
     * Имя, банк и цвет истории не имеют: они только подписывают счёт.
     */
    val changes: List<AccountChange> = emptyList(),
    /** Неснижаемый остаток для автоматических предложений переводов. */
    val reserve: Kop = Kop(0),
) {
    /**
     * Вид счёта. Наличные, расчётный счёт, вклад, дебетовая карта, кредитная карта, кошелёк, брокерский счёт.
     * Накопления видом не бывают: за них отвечает [savings].
     */
    @Serializable
    enum class Kind {
        /** Наличные. */
        CASH,

        /** Расчётный счёт в банке. */
        ACCOUNT,

        /** Вклад. */
        DEPOSIT,

        /** Дебетовая карта. */
        DEBIT_CARD,

        /** Кредитная карта: только у неё бывают долг, лимит и условия льготы. */
        CREDIT_CARD,

        /** Электронный кошелёк. */
        WALLET,

        /** Брокерский счёт. */
        BROKER,
    }

    init {
        require(currency.isNotBlank()) { "у счёта нет валюты" }
        require(colorIndex in 0..8) { "цвет метки счёта от 0 до 8, а не $colorIndex" }
        require(kind == Kind.CREDIT_CARD || debt.v == 0L) { "долг бывает только у кредитной карты" }
        require(debt.v >= 0L) { "долг не бывает отрицательным" }
        require(kind == Kind.CREDIT_CARD || limit.v == 0L) { "лимит бывает только у кредитной карты" }
        require(kind == Kind.CREDIT_CARD || card == null) { "условия льготы бывают только у кредитной карты" }
        require(cashback == null || kind == Kind.CREDIT_CARD || kind == Kind.DEBIT_CARD) {
            "кэшбэк бывает только у карты: $kind"
        }
    }

    /**
     * Свободные деньги: счёт не накопление и не кредитная карта. На вкладе и кошельке деньги свободные,
     * если галочка накоплений не стоит: вид счёта об этом ничего не говорит.
     */
    val holdsFreeMoney: Boolean get() = !savings && kind != Kind.CREDIT_CARD

    /** Сколько можно взять в долг по карте, лимит минус долг. На экране это «Доступно по картам» (`B-496`). */
    val free: Kop get() = if (kind == Kind.CREDIT_CARD) Kop((limit.v - debt.v).coerceAtLeast(0)) else Kop(0)

    /** Чистые деньги счёта: свои минус долг. */
    val net: Kop get() = balance - debt

    /** История по возрастанию даты. */
    private val accountHistory: List<AccountChange> get() = changes.sortedBy { it.from }

    /**
     * Ставка на остаток, действующая в день [d]. Пустое поле записи значит «не менялось»,
     * поэтому берётся последняя запись, где ставка заполнена (`B-722`).
     */
    fun rateOn(d: Date): Bp = accountHistory.lastOrNull { it.from <= d && it.rateBp != null }?.rateBp ?: rateBp

    /** Лимит карты, действующий в день [d]: последняя запись с заполненным лимитом. */
    fun limitOn(d: Date): Kop = accountHistory.lastOrNull { it.from <= d && it.limit != null }?.limit ?: limit

    /** Галочка накоплений, действующая в день [d]: последняя запись с заполненной галочкой. */
    fun savingsOn(d: Date): Boolean = accountHistory.lastOrNull { it.from <= d && it.savings != null }?.savings ?: savings

    /** Валюта счёта, действующая в день [d]: последняя запись с заполненной валютой. */
    fun currencyOn(d: Date): String = accountHistory.lastOrNull { it.from <= d && it.currency != null }?.currency ?: currency

    /** Кэшбэк карты, действующий в день [d]: история счёта, история условий карты или основной. */
    fun cashbackOn(d: Date): Cashback? =
        accountHistory.lastOrNull { it.from <= d && it.cashback != null }?.cashback
            ?: card?.changes?.lastOrNull { it.from <= d && it.cashback != null }?.cashback
            ?: cashback
}

/**
 * Изменение параметров счёта с даты. null значит «этот параметр не менялся» и остаётся прежним.
 * Повтор на ту же дату заменяет запись, а не плодит вторую.
 */
@Serializable
data class AccountChange(
    val from: Date,
    val rateBp: Bp? = null,
    val limit: Kop? = null,
    val savings: Boolean? = null,
    val currency: String? = null,
    val cashback: Cashback? = null,
)


/**
 * Категория с повышенным процентом кэшбэка: «Продукты» пять процентов при базовом одном.
 * Категория хранится идентификатором, поэтому переименование своей категории процент не теряет.
 */
@Serializable
data class CashbackCategory(val categoryId: String, val bp: Bp) {
    init { require(categoryId.isNotBlank()) { "у повышенного процента нет категории" } }
}

/**
 * Кэшбэк карты (решение владельца 28.11, `B-55`): процент с записанных покупок этой карты,
 * повышенный процент по выбранным категориям, лимит на календарный месяц и день выплаты.
 *
 * День выплаты это день следующего месяца: банк считает кэшбэк за прожитый месяц и платит его
 * после его конца. Поэтому кэшбэк за ноябрь приходит десятого декабря, а не десятого ноября, где
 * половина покупок ещё не сделана.
 *
 * Ноль процентов и пустой список категорий значит «кэшбэк не настроен»: тогда доходов он не даёт
 * и план не меняет ни на копейку.
 */
@Serializable
data class Cashback(
    val rateBp: Bp = Bp(0),
    val categories: List<CashbackCategory> = emptyList(),
    /** Лимит выплаты за месяц покупок; ноль значит «без лимита». */
    val limit: Kop = Kop(0),
    /** День выплаты в следующем месяце, от 1 до 31; в коротком месяце это последний день. */
    val day: Int = 10,
) {
    init {
        require(limit.v >= 0L) { "лимит кэшбэка не может быть отрицательным: $limit" }
        require(day in 1..31) { "день выплаты кэшбэка - от 1 до 31, а не $day" }
        require(categories.distinctBy { it.categoryId }.size == categories.size) { "категория кэшбэка повторяется" }
    }

    /** Включён ли кэшбэк: ноль процентов и нет повышенных категорий значит «не настроен». */
    val on: Boolean get() = rateBp.v > 0 || categories.any { it.bp.v > 0 }

    /** Процент категории: повышенный, если он задан, иначе базовый. */
    fun bpOf(categoryId: String): Bp = categories.firstOrNull { it.categoryId == categoryId }?.bp ?: rateBp
}

/**
 * Курс валюты на дату: рублей за одну единицу в миллионных долях рубля.
 * Доллар по 92,5431 рубля это 92 543 100. Курс рубля всегда один и в списке не хранится.
 *
 * История только дописывается: прошлые записи считаются по своему курсу, а не по сегодняшнему.
 */
@Serializable
data class Rate(val on: Date, val currency: String, val ppm: Long) {
    init {
        require(currency.isNotBlank()) { "у курса нет валюты" }
        require(ppm > 0L) { "курс должен быть положительным: $ppm" }
    }
}

/**
 * Строка банка: сколько и до какой даты. Только срок и обязательный минимум, не сумма долга:
 * долг живёт в [Account.debt], иначе его легко потерять или посчитать дважды.
 */
@Serializable
data class BankLine(val amount: Kop, val until: Date, val min: Boolean = false)

/**
 * Как считается льготный период карты.
 *
 * `MONTHS`: месяцы прибавляются к дате покупки, 25 декабря и 3 месяца это 25 марта.
 * `MONTH_FIRST`: месяц покупки считается первым, льгота кончается последним днём N-го месяца,
 * 25 декабря и 3 месяца это 28 февраля. Правило выбирается у каждой карты (`B-495`).
 * `STATEMENT` и `PURCHASE` считают дни от ближайшей выписки и от дня покупки.
 */
@Serializable
enum class GraceMode { MONTHS, MONTH_FIRST, STATEMENT, PURCHASE }

/** Изменение условий карты с даты: ставка после льготы, минимальный платёж, условия снятия. */
@Serializable
data class CardChange(
    val from: Date,
    val rateBp: Bp? = null,
    val minPctBp: Bp? = null,
    val minFixed: Kop? = null,
    val cashRateBp: Bp? = null,
    /** Волна 329 (`B-581`): история льготы, дней, комиссий и кэшбэка с даты. */
    val grace: Int? = null,
    val mode: GraceMode? = null,
    val statementDay: Int? = null,
    val minDay: Int? = null,
    val cashCommissionBp: Bp? = null,
    val cashCommissionMin: Kop? = null,
    val cashback: Cashback? = null,
)

/** Осталось внести по данным банка на дату проверки. Уже учтённые
 * пополнения за этот день повторно из суммы банка не вычитаются. */
@Serializable
data class CardStatement(
    val checked: Date,
    val due: Date,
    val remaining: Kop,
    val included: List<String> = emptyList(),
)

/** Условия кредитки. */
@Serializable
data class CardTerms(
    val mode: GraceMode = GraceMode.MONTHS,
    /** Длина льготы: месяцы для MONTHS и MONTH_FIRST, дни для STATEMENT и PURCHASE. */
    val grace: Int = 0,
    val statementDay: Int = 1,
    /** Ставка после льготы, процентов годовых. */
    val rateBp: Bp = Bp(0),
    val minPctBp: Bp = Bp(0),
    val minFixed: Kop = Kop(0),
    val minDay: Int = 25,
    /** На какой день верны строки банка. */
    val linesAt: Date? = null,
    val lines: List<BankLine> = emptyList(),
    /** Снятие и перевод с карты: своя ставка, комиссия и наличие льготы. */
    val cashRateBp: Bp = Bp(0),
    val cashCommissionBp: Bp = Bp(0),
    val cashCommissionMin: Kop = Kop(0),
    val cashGrace: Boolean = false,
    /** Пропуск минимального платежа: неустойка процентом или фиксированная, и что теряется. */
    val missFine: Kop = Kop(0),
    val missFineBp: Bp = Bp(0),
    val penaltyBp: Bp = Bp(0),
    /** Как теряется льгота при пропуске минимума: all - у всех открытых групп, group - только у просроченной. */
    val onMiss: String = "all",
    /** Смена условий с даты. */
    val changes: List<CardChange> = emptyList(),
    val statements: List<CardStatement> = emptyList(),
) {
    init {
        require(grace >= 0) { "льгота не может быть отрицательной" }
        require(statementDay in 1..31 && minDay in 1..31) { "дни выписки и платежа - от 1 до 31" }
    }

    /** Действующие ставка и минимум на день с учётом истории изменений. */
    fun rateOn(d: Date): Bp = changes.lastOrNull { it.from <= d && it.rateBp != null }?.rateBp ?: rateBp
    fun minPctOn(d: Date): Bp = changes.lastOrNull { it.from <= d && it.minPctBp != null }?.minPctBp ?: minPctBp
    fun minFixedOn(d: Date): Kop = changes.lastOrNull { it.from <= d && it.minFixed != null }?.minFixed ?: minFixed
    fun cashRateOn(d: Date): Bp = changes.lastOrNull { it.from <= d && it.cashRateBp != null }?.cashRateBp ?: cashRateBp
    fun graceOn(d: Date): Int = changes.lastOrNull { it.from <= d && it.grace != null }?.grace ?: grace
    fun modeOn(d: Date): GraceMode = changes.lastOrNull { it.from <= d && it.mode != null }?.mode ?: mode
    fun statementDayOn(d: Date): Int = changes.lastOrNull { it.from <= d && it.statementDay != null }?.statementDay ?: statementDay
    fun minDayOn(d: Date): Int = changes.lastOrNull { it.from <= d && it.minDay != null }?.minDay ?: minDay
    fun cashCommissionBpOn(d: Date): Bp =
        changes.lastOrNull { it.from <= d && it.cashCommissionBp != null }?.cashCommissionBp ?: cashCommissionBp
    fun cashCommissionMinOn(d: Date): Kop =
        changes.lastOrNull { it.from <= d && it.cashCommissionMin != null }?.cashCommissionMin ?: cashCommissionMin
    fun cashbackOn(d: Date): Cashback? = changes.lastOrNull { it.from <= d && it.cashback != null }?.cashback

    /** Комиссия за снятие [amount]: доля суммы, но не меньше минимума (FIN-CARD-CASH). */
    fun cashFee(amount: Kop): Kop = cashCommission(amount, cashCommissionBp, cashCommissionMin)

    /** Комиссия за снятие на дату [d] с учётом истории комиссий с даты. */
    fun cashFeeOn(amount: Kop, d: Date): Kop =
        cashCommission(amount, cashCommissionBpOn(d), cashCommissionMinOn(d))
}

/**
 * Комиссия за снятие наличных или перевод с карты: доля суммы, но не меньше минимума (FIN-CARD-CASH).
 * С нулевой суммы комиссии нет: снимать нечего. Одно правило на модель и на расчёт карты.
 */
fun cashCommission(amount: Kop, feeBp: Bp, feeMin: Kop): Kop =
    if (amount.v <= 0L) Kop(0) else maxOf(amount.of(feeBp), feeMin)

/**
 * Снятие наличных с карты: сколько человек получит на руки и сколько составит комиссия.
 * Наличные не доход: это занятые у банка деньги, и на карте они не появляются.
 */
data class CashTake(val cash: Kop, val fee: Kop) {
    /** Долг карты вырастет на наличные и комиссию: 10 000 ₽ при комиссии 390 ₽ дают 10 390 ₽. */
    val debt: Kop get() = cash + fee
}

/** Сколько даёт снятие [amount] по условиям карты [terms]. */
fun cashWithdrawal(terms: CardTerms, amount: Kop, on: Date? = null): CashTake =
    CashTake(amount, if (on == null) terms.cashFee(amount) else terms.cashFeeOn(amount, on))

/** Премия: доля от оклада или фиксированная сумма, гарантированная или нет. */
@Serializable
data class Bonus(
    val name: String,
    val bp: Bp = Bp(0),
    val fixed: Kop = Kop(0),
    val guaranteed: Boolean = true,
    /** В какие месяцы платится (1..12); пусто - каждый месяц. */
    val months: Set<Int> = emptySet(),
    /** Считать от отработанных дней, а не от полного оклада. */
    val onWorked: Boolean = false,
    /** Начислять районный коэффициент и северную надбавку на премию. По умолчанию да (FIN-SALARY). */
    val withCoefficients: Boolean = true,
    /** Приходит отдельной выплатой в эту дату; null - вместе с зарплатой. */
    val payDate: Date? = null,
    /** Работодатель перечисляет саму премию отдельно, а надбавки с зарплатой. */
    val coefficientsWithSalary: Boolean = false,
)

/** Условия работы с даты [from]. Меняются только новой записью: прошлое не переписывается. */
@Serializable
data class JobTerms(
    val from: Date,
    val salary: Kop,
    val districtBp: Bp = Bp(0),
    val northBp: Bp = Bp(0),
    val advanceDay: Int = 25,
    val salaryDay: Int = 10,
    /** Выплата сдвигается на рабочий день, если её день - выходной или праздник. */
    val shiftPayday: Boolean = true,
    /** Аванс долей от начисления; ноль - за отработанные дни первой половины месяца. */
    val advancePctBp: Bp = Bp(0),
    val advanceFixed: Kop = Kop(0),
    /** Ставка в час для почасовой оплаты; ноль - не задана. */
    val hourlyRate: Kop = Kop(0),
    /** Надбавка за день вахты (не облагается НДФЛ, районный коэффициент на неё не начисляется). */
    val watchDaily: Kop = Kop(0),
    val bonuses: List<Bonus> = emptyList(),
    /** Повышение оклада для всех: учитывается в среднем заработке (ПП 922, п. 16). */
    val raiseForAll: Boolean = false,
    /**
     * Процент индексации, которым получен этот оклад (решение владельца 01.12, `B-110`).
     * Ноль значит «не индексация» или условие из старого файла: тогда в истории стоит слово без числа.
     */
    val raiseBp: Bp = Bp(0),
    /** День, когда условия введены задним числом; null - вовремя. */
    val enteredOn: Date? = null,
    /**
     * День декабря, когда приходит зарплата за декабрь; null - по общему правилу, в январе.
     * Решение владельца 28.11 по `B-39`: декабрьская зарплата может прийти до Нового года своим днём.
     */
    val decSalaryDay: Int? = null,
) {
    init {
        require(advanceDay in 1..31 && salaryDay in 1..31) { "дни выплат - от 1 до 31" }
        require(decSalaryDay == null || decSalaryDay in 1..31) { "день декабрьской зарплаты - от 1 до 31" }
        require(salary.v >= 0L) { "оклад не может быть отрицательным" }
    }
}

@Serializable

data class Vacation(val start: Date, val end: Date) {
    init { require(end >= start) { "отпуск кончается раньше, чем начинается" } }
}

@Serializable

data class SickLeave(val start: Date, val end: Date) {
    init { require(end >= start) { "больничный кончается раньше, чем начинается" } }
}

@Serializable

data class UnpaidLeave(val start: Date, val end: Date)

@Serializable

data class Overtime(val date: Date, val minutes: Int) {
    init { require(minutes > 0) { "часы сверхурочных должны быть положительными" } }
}

/**
 * Правка производственного календаря: конкретный день человек считает рабочим или нерабочим.
 * Официальные праздники не переписываются молча: правка это отдельная запись, её видно и можно снять.
 */
@Serializable
data class CalendarEdit(val date: Date, val working: Boolean)

/** Как оплачивается работа в выходной: двойная оплата или обычная с отгулом (ст. 153 ТК). */
@Serializable
enum class WeekendPay { DOUBLE, DAY_OFF }

/** Работа в выходной или праздник: дата, оплата и день отгула, если выбрана обычная оплата. */
@Serializable
data class WeekendWork(
    val date: Date,
    val pay: WeekendPay = WeekendPay.DOUBLE,
    val dayOff: Date? = null,
    val hours: Int = 8,
    val credited: YearMonth = date.ym,
    val advance: Boolean? = null,
    val coefficients: Boolean = true,
) {
    init { require(hours in 1..24 && credited >= date.ym) }
}

@Serializable
data class WorkTrip(
    val start: Date, val end: Date,
    /** Ноль включает расчёт по предшествующим месяцам. */
    val daily: Kop = Kop(0), val topUp: Boolean = false,
) {
    init { require(start <= end && daily.v in 0L..1000000000L) }
}

/** Начисление за прошлый период отражаем в месяце ведомости, без изменения старых выплат. */
@Serializable
data class PayrollChange(
    val source: YearMonth, val credited: YearMonth, val title: String, val delta: Kop,
    val advance: Boolean = false, val net: Boolean = false,
) {
    init {
        require(source <= credited && title.isNotBlank())
        require(delta.v in -10000000000L..10000000000L && delta.v != 0L)
    }
}

/** Режим работы. */
@Serializable
enum class WorkMode { FIVE, SIX, SHIFT, WATCH }

/** Цикл смен или вахты: сколько рабочих и сколько выходных дней подряд. */
@Serializable
data class Cycle(
    val on: Int = 0,
    val off: Int = 0,
    val shiftMinutes: Int = 480,
    val start: Date? = null,
    /** Ночные часы в смене и надбавка за них (ст. 154 ТК); минуты - часть [shiftMinutes]. */
    val nightMinutes: Int = 0,
    val nightBp: Bp = Bp(2000),
) {
    val active: Boolean get() = on > 0 && off > 0 && start != null
    val nightActive: Boolean get() = nightMinutes > 0 && nightBp.v > 0
}

/** График работы с даты [from]: режим, почасовая оплата и цикл смен. Режим действует с первого числа месяца. */
@Serializable
data class JobSchedule(
    val from: Date,
    val mode: WorkMode = WorkMode.FIVE,
    val hourly: Boolean = false,
    val cycle: Cycle = Cycle(),
)

/** Работа: история условий, отпуска, больничные, стаж, базы налога. */
@Serializable
data class Job(
    val id: JobId,
    val name: String,
    val terms: List<JobTerms>,
    val vacations: List<Vacation> = emptyList(),
    val sick: List<SickLeave> = emptyList(),
    val unpaid: List<UnpaidLeave> = emptyList(),
    val overtime: List<Overtime> = emptyList(),
    /** Работа в выходные и праздники: по ТК оплачивается вдвое или обычной оплатой с отгулом. */
    val weekendWork: List<WeekendWork> = emptyList(),
    val startedAt: Date? = null,
    /** Последний рабочий день включительно; null - работаю. */
    val endedOn: Date? = null,
    val mode: WorkMode = WorkMode.FIVE,
    val hourly: Boolean = false,
    val cycle: Cycle = Cycle(),
    /** Страховой стаж в месяцах; null - не указан. */
    val seniorityMonths: Int? = null,
    /** Заработок по годам, введённый вручную для больничного. */
    val earningsByYear: Map<Int, Kop> = emptyMap(),
    /** Заработок за 12 месяцев, введённый вручную для отпускных; ноль - считать по условиям. */
    val earnings12: Kop = Kop(0),
    /** Базы НДФЛ с 1 января до начала учёта: основная и районная. */
    val baseMain: Kop = Kop(0),
    val baseDistrict: Kop = Kop(0),
    /**
     * Счёт, на который приходит зарплата, аванс, премия, отпускные и больничный (решение владельца
     * 29.11, `B-115`). null значит «счёт не указан»: деньги идут в общую сумму, и приложение
     * не выдумывает за человека, на какую карту их перевели.
     *
     * Поле последнее в списке нарочно: у старого файла его нет, и null это его честное значение,
     * поэтому ни одна сумма книги не меняется (схема файла 33).
     */
    val account: AccountId? = null,
    /**
     * История графика работы. Пустой список значит старый файл или новая работа: действуют поля
     * [mode], [hourly] и [cycle]. Иначе каждая запись действует до следующей, а первая хранит
     * прежний график, поэтому смена режима не пересчитывает прошлое.
     */
    val scheduleHistory: List<JobSchedule> = emptyList(),
    val sheets: List<WorkSheet> = emptyList(),
    val travel: List<TravelMonth> = emptyList(),
    val trips: List<WorkTrip> = emptyList(),
    val payChanges: List<PayrollChange> = emptyList(),
) {
    init {
        require(terms.isNotEmpty()) { "у работы нет ни одного условия" }
        require(terms.zipWithNext().all { (a, b) -> a.from < b.from }) { "условия работы должны идти по возрастанию даты" }
        require(scheduleHistory.zipWithNext().all { (a, b) -> a.from < b.from }) {
            "история графика работы должна идти по возрастанию даты"
        }
    }

    /** Условия, действующие на дату: последняя запись с from не позже даты. */
    fun termsAt(d: Date): JobTerms = terms.last { it.from <= d }
}

/**
 * Оклад с первого дня приёма (ответ владельца 17.12, `B-578` пункт 1, `B-579`).
 *
 * Если первое условие записано позже начала работы, первая запись повторяется с даты приёма:
 * до неё действует тот же оклад и те же надбавки, поэтому прошлые месяцы считаются по условиям,
 * а не нулём. Уже существующие записи не переписываются.
 */
fun Job.salaryFromHire(): Job {
    val start = startedAt ?: return this
    val first = terms.firstOrNull() ?: return this
    if (first.from <= start) return this
    return copy(terms = listOf(first.copy(from = start)) + terms)
}

/** Сумма платежа с даты: коммуналка 9 000 до апреля, 10 000 с апреля. История только дописывается. */
@Serializable
data class BillTerms(val from: Date, val amount: Kop)

/**
 * Закрытая часть месяца: лимит, который был выделен, и границы. Замораживается только лимит,
 * факты не замораживаются никогда, поэтому исправленная транзакция меняет расход, но не лимит.
 */
/**
 * Факт по плановой строке: сколько на самом деле пришло или списалось в этот день.
 * Исправляет и зарплату, которая оказалась другой, и квартплату, которая меняется от месяца к месяцу.
 * Правило при этом не меняется: следующий месяц снова считается по условиям.
 *
 * [date] это плановая дата строки, по ней факт ищется в плане. [movedTo] это день, когда
 * деньги пришли или ушли на самом деле: если он пуст, факт относится к плановой дате.
 * Сдвиг даты не меняет правило: следующее вхождение снова считается по условиям.
 */
/** Статус операции на дату. Перенос сохраняет и исходную дату. */
@Serializable
data class PostingMark(val id: String, val day: Date, val posted: Boolean, val from: Date? = null)

@Serializable
data class Fact(
    val ref: String,
    val date: Date,
    val amount: Kop,
    val note: String = "",
    val recordedAt: Date,
    val movedTo: Date? = null,
    val differences: List<PayDifference> = emptyList(),
    val offsetAdvance: Boolean = false,
)

/** Одно назначение стратегии на месяц. Ноль явно отменяет взнос этого месяца. */
@Serializable
data class JournalTarget(val ym: YearMonth, val amount: Kop) {
    init { require(amount.v >= 0L) }
}

@Serializable
data class ClosedPart(
    val start: Date, val end: Date, val allotted: Kop, val closedAt: Date,
    /** Заполняется при фиксации последнего периода. Сумма старых долей может быть выше предела. */
    val monthCap: Kop? = null,
)

/** Изменение главного числа: было, стало и причина (решение владельца 17.12, `B-609`). */
@Serializable
data class MainChange(val date: Date, val was: Kop, val became: Kop, val reason: String)

/** Строка начисления в расчётном листке: как она названа в документе и сколько начислено. */
@Serializable
data class PayslipFactLine(val title: String, val amount: Kop)

/** Выплата из расчётного листка: дата, короткое название и сумма на руки. */
@Serializable
data class PayslipFactPayment(val date: Date, val title: String, val amount: Kop, val ref: String? = null)

/**
 * Факт расчётного листка за месяц (решение владельца 20.12, `B-680`).
 *
 * Нужен, когда бухгалтерия начислила не так, как считает общий расчёт: командировки, доплаты,
 * льготы, годовая премия. Такой листок показывается строками документа, а не пересчитывается.
 * Будущие месяцы и вся лента доходов по-прежнему считаются движком; выплаты закреплены `facts`.
 * Схема файла 66.
 */
@Serializable
data class PayslipFact(
    val job: JobId,
    val ym: YearMonth,
    val gross: Kop,
    val ndfl: Kop,
    val lines: List<PayslipFactLine> = emptyList(),
    val payments: List<PayslipFactPayment> = emptyList(),
)

/** Платёж или доход по расписанию. */
@Serializable
data class Bill(
    val id: BillId,
    val name: String,
    val amount: Kop,
    val day: Int,
    val category: String = "",
    val from: YearMonth? = null,
    val until: YearMonth? = null,
    /** Раз в сколько месяцев: 1 - каждый, 3 - квартал, 12 - год. */
    val every: Int = 1,
    val account: AccountId? = null,
    /** История суммы с даты: применяется та запись, что действует на день платежа. */
    val terms: List<BillTerms> = emptyList(),
    /** Заметка человека: «за квартиру», «интернет на двоих». На расчёт не влияет. */
    val note: String = "",
) {
    init {
        require(day in 1..31) { "день платежа - от 1 до 31" }
        require(every >= 1) { "периодичность не меньше месяца" }
    }

    private val anchor: Int get() = ((from ?: YearMonth(2000, 1)).y * 12 + (from ?: YearMonth(2000, 1)).m)

    /** Сумма платежа на дату с учётом истории сумм. */
    fun amountOn(d: Date): Kop = terms.filter { it.from <= d }.maxByOrNull { it.from }?.amount ?: amount

    fun active(ym: YearMonth): Boolean {
        if (from != null && ym < from) return false
        if (until != null && ym > until) return false
        return every == 1 || (ym.y * 12 + ym.m - anchor) % every == 0
    }
}

/** Изменение условий кредита с даты. */
@Serializable
data class LoanTerms(val from: Date, val rateBp: Bp, val payment: Kop)

/**
 * Вид платежа по кредиту (решение владельца 28.11, `B-37`: «добавить выбор типа платежа,
 * аннуитет и дифференцированный»).
 *
 * Аннуитет это равный платёж весь срок: так считались все кредиты до схемы 21, поэтому он
 * по умолчанию, и старый файл читается без единой правки. Дифференцированный это тело равными
 * долями и проценты на остаток: платёж от месяца к месяцу меньше, проценты дешевле.
 */
enum class PaymentKind {
    ANNUITY,
    DIFFERENTIATED,
}

/**
 * Вид кредита для слов в списке и отчёте (ответ владельца 06.12, `B-334`).
 *
 * На расчёт не влияет. Налоговый вычет это отдельная отметка [Loan.mortgage]: ипотека
 * без вычета бывает, и путать вид кредита с правом на вычет нельзя.
 */
enum class LoanView {
    /** Потребительский кредит. */
    CONSUMER,

    /** Ипотека. */
    MORTGAGE,

    /** Частный заём: деньги заняты у человека, а не в банке. */
    PRIVATE,
}

/** Кредит: остаток, ставка, платёж, история изменений. */
@Serializable
data class Loan(
    val id: LoanId,
    val name: String,
    /** Остаток на дату [balanceOn]; null в [balanceOn] - на точку отсчёта. */
    val balance: Kop,
    val rateBp: Bp,
    val payment: Kop,
    val day: Int = 25,
    val terms: List<LoanTerms> = emptyList(),
    val account: AccountId? = null,
    /** Дата выдачи, если известна: по ней восстанавливается график задним числом. */
    val issuedOn: Date? = null,
    /** Исходная сумма кредита, если известна; служит для сверки с остатком. */
    val amount: Kop = Kop(0),
    /** На какую дату введён остаток [balance]. */
    val balanceOn: Date? = null,
    /** Открыт этой датой (после рефинансирования); null - был с начала плана. */
    val startsOn: Date? = null,
    /** Закрыт этой датой рефинансированием. */
    val closedOn: Date? = null,
    /**
     * Месяцы отсрочки: в таком месяце обязательного платежа нет, а проценты уходят в долг
     * (решение владельца 28.11, `B-36`). Месяц это `YearMonth` целиком: день платежа внутри него
     * берётся из [day] как обычно. Список только растёт вперёд: прошлые месяцы не пересчитываются.
     */
    val skipMonths: List<YearMonth> = emptyList(),
    /**
     * Вид платежа (решение владельца 28.11, `B-37`). Аннуитет значит, что платёж [payment] один
     * и тот же весь срок. Дифференцированный значит, что тело делится на [termMonths] равных долей,
     * а проценты считаются на остаток: платёж каждого месяца свой и меньше прошлого.
     */
    val kind: PaymentKind = PaymentKind.ANNUITY,
    /**
     * Сколько платежей осталось с остатка [balance]. Нужно дифференцированному платежу: по нему
     * делится тело. У аннуитета срок не задаётся, он получается из платежа, поэтому ноль.
     */
    val termMonths: Int = 0,
    /**
     * Льготный период (кредитные каникулы, решение владельца 28.11, `B-38`): начало и срок.
     *
     * В месяце внутри периода обязательного платежа нет, тело кредита не гасится, а проценты
     * уходят в долг. Это то же правило, что у одиночного месяца отсрочки (решение владельца 28.11,
     * `B-36`): кредитные каникулы и пропуск месяца считаются одной веткой графика, а не двумя.
     * null и ноль значат, что периода нет: так читается любой файл до схемы 22.
     */
    val graceFrom: YearMonth? = null,
    val graceMonths: Int = 0,
    /**
     * Свой день досрочки у кредита (ответ владельца 05.12): банк принимает частичную досрочку
     * в конкретный день. Ноль значит общий день из настроек досрочки (`Profile.prepayDay`).
     * Влияет на проценты по дням и на день, с которого кредит считается закрытым досрочкой.
     */
    val prepayDay: Int = 0,
    /**
     * Наименьшая частичная досрочка, которую принимает банк (ответ владельца 05.12, `B-323`).
     * Меньшая сумма в месяц не платится и копится до минимума. Ноль значит минимума нет.
     */
    val prepayMinimum: Kop = Kop(0),
    /**
     * Схема досрочки у этого кредита (дизайн v4, `B-335`): своя сильнее общей [Profile.prepayEffect].
     *
     * null значит «общая схема профиля»: так читаются файлы без поля, и числа книги владельца
     * не меняются.
     */
    val prepayEffect: PrepayEffect? = null,

    /**
     * Ипотека: проценты по этому кредиту дают налоговый вычет (решение владельца 28.11, `B-41`).
     *
     * Отметка стоит на кредите, а не на названии: человек вправе назвать ипотеку как угодно.
     * Налоговый вычет один на профиль и считается по всем отмеченным кредитам (`MortgageDeduction`).
     * По умолчанию false: старая запись ничего не значит, и книга владельца не меняется.
     */
    val mortgage: Boolean = false,

    /** Вид кредита для списка и отчёта (`B-334`). На расчёт не влияет. */
    val view: LoanView = LoanView.CONSUMER,

    /**
     * История прочих параметров кредита с даты (волна 329, `B-581`): день платежа, вид платежа, срок,
     * льгота, отсрочки, досрочка. Ставка и платёж живут в [LoanTerms]. Новое значение действует с даты
     * до конца расчёта или до следующей записи.
     */
    val changes: List<LoanChange> = emptyList(),
    /** Только регулярные списания. У старых файлов без настройки банк определяем по названию кредита. */
    val nextWorkday: Boolean? = null,
) {
    private val loanHistory: List<LoanChange> get() = changes.sortedBy { it.from }

    fun dayOn(d: Date): Int = loanHistory.lastOrNull { it.from <= d && it.day != null }?.day ?: day
    fun kindOn(d: Date): PaymentKind = loanHistory.lastOrNull { it.from <= d && it.kind != null }?.kind ?: kind
    fun termMonthsOn(d: Date): Int = loanHistory.lastOrNull { it.from <= d && it.termMonths != null }?.termMonths ?: termMonths
    fun graceFromOn(d: Date): YearMonth? = loanHistory.lastOrNull { it.from <= d && it.graceFrom != null }?.graceFrom ?: graceFrom
    fun graceMonthsOn(d: Date): Int = loanHistory.lastOrNull { it.from <= d && it.graceMonths != null }?.graceMonths ?: graceMonths
    fun prepayDayOn(d: Date): Int = loanHistory.lastOrNull { it.from <= d && it.prepayDay != null }?.prepayDay ?: prepayDay
    fun prepayMinimumOn(d: Date): Kop = loanHistory.lastOrNull { it.from <= d && it.prepayMinimum != null }?.prepayMinimum ?: prepayMinimum
    fun mortgageOn(d: Date): Boolean = loanHistory.lastOrNull { it.from <= d && it.mortgage != null }?.mortgage ?: mortgage
    init {
        require(day in 1..31) { "день платежа - от 1 до 31" }
        require(prepayDay in 0..31) { "день досрочки - 0 или от 1 до 31" }
        require(prepayMinimum.v >= 0L) { "минимальная досрочка не может быть отрицательной" }
        require(balance.v >= 0L) { "остаток не отрицательный" }
        require(skipMonths.size == skipMonths.distinct().size) { "месяц отсрочки записан дважды" }
        require(termMonths >= 0) { "срок кредита не отрицательный: $termMonths" }
        require(graceMonths >= 0) { "срок льготного периода не отрицательный: $graceMonths" }
        require(kind == PaymentKind.ANNUITY || termMonths >= 1) {
            "дифференцированному платежу нужен срок в месяцах, а не $termMonths"
        }
    }

    /** Месяц отсрочки: платёж этого месяца не платится. История с даты сильнее основной записи. */
    fun skips(ym: YearMonth): Boolean {
        val over = loanHistory.lastOrNull { it.from.ym <= ym && it.skipMonths != null }?.skipMonths
        return ym in (over ?: skipMonths)
    }

    /** Месяц внутри льготного периода: платежа нет, проценты уходят в долг. */
    fun inGrace(ym: YearMonth): Boolean {
        val from = graceFromOn(ym.last) ?: return false
        val months = graceMonthsOn(ym.last)
        if (months < 1) return false
        val offset = (ym.y - from.y) * 12 + (ym.m - from.m)
        return offset in 0 until months
    }

    fun rateOn(d: Date): Bp = terms.lastOrNull { it.from <= d }?.rateBp ?: rateBp
    fun paymentOn(d: Date): Kop = terms.lastOrNull { it.from <= d }?.payment ?: payment
}

/** Изменение прочих параметров кредита с даты: null значит «параметр не менялся». */
@Serializable
data class LoanChange(
    val from: Date,
    val day: Int? = null,
    val kind: PaymentKind? = null,
    val termMonths: Int? = null,
    val graceFrom: YearMonth? = null,
    val graceMonths: Int? = null,
    val prepayDay: Int? = null,
    val prepayMinimum: Kop? = null,
    val prepayEffect: PrepayEffect? = null,
    val mortgage: Boolean? = null,
    val view: LoanView? = null,
    /** Новый список месяцев отсрочки с этой даты; null значит не менялся. */
    val skipMonths: List<YearMonth>? = null,
) {
    init {
        require(day == null || day in 1..31) { "день платежа - от 1 до 31" }
    }
}

/** Цель: сумма, срок и день взноса. Поле `monthly` осталось от старых файлов до схемы 59. */
@Serializable
data class Goal(
    val id: GoalId,
    val name: String,
    /** Поле старых файлов до схемы 59; в схеме 59 сумма на цели одна и взносом цели не задаётся. */
    val monthly: Kop,
    val until: YearMonth,
    val day: Int = 10,
    val account: AccountId? = null,
    /** Сколько всего нужно; ноль - не задано. */
    val target: Kop = Kop(0),
    /** Сколько уже отложено на цель на день заведения; это факт, а не расчёт. */
    val saved: Kop = Kop(0),
    /**
     * Месяц, в ценах которого вписана [target]: «сегодняшние деньги» на момент вписи (`B-59`).
     * null значит «цены точки отсчёта»: так читаются цели старых файлов и цели, заведённые
     * до того, как инфляция появилась. Схема файла 30.
     */
    val pricesOn: YearMonth? = null,
    /** Журнал взносов: пополнения и взятия после заведения цели. */
    val ops: List<GoalOp> = emptyList(),
    /** Дата начала цели (волна 329, `B-581`): раньше неё цель в ленте не начинается. null - с начала плана. */
    val from: Date? = null,
) {
    /**
     * Сколько уже отложено: сумма на день заведения плюс всё, что записано в журнале.
     * Одно место для числа, иначе список целей, правка и план показывали бы разные суммы.
     */
    fun savedTotal(): Kop = Kop(saved.v + ops.sumOf { it.amount.v })
}

/**
 * Сколько сумма, вписанная в ценах [pricesOn], стоит в ценах [until] при инфляции [bp] в год (`B-59`).
 * Целые годы в степени, остаток месяца долей года ([inflated]). Цель не позже своих цен и нулевой
 * процент дают вписанную сумму. Одно место для правила, поэтому правка и дорога целей не разойдутся.
 */
fun goalNeedAt(target: Kop, pricesOn: YearMonth, until: YearMonth, bp: Bp): Kop =
    inflated(target, (until.y - pricesOn.y) * 12 + (until.m - pricesOn.m), bp.v)

/**
 * Взнос в цель: пополнение со знаком плюс, взятие из цели со знаком минус.
 * Счёт помнит, откуда деньги пришли: по нему видно, где лежат деньги цели.
 */
@Serializable
data class GoalOp(
    val date: Date,
    /** Плюс пополнение, минус взятие. */
    val amount: Kop,
    /** Счёт, с которого пришли деньги или на который ушли. */
    val account: AccountId? = null,
    val note: String = "",
)

/** Вид записи человека. */
@Serializable
enum class OpKind { SPEND, INCOME, TRANSFER, RECONCILE, REFUND, CARD_CASH, FEE }

/** Откуда взялась запись: человек, сверка, импорт, выполнение плана. Нужно, чтобы отличать факт от расчёта. */
@Serializable
enum class OpSource { USER, RECONCILE, IMPORT, PLAN, RECURRING }

/**
 * Происхождение импортированной записи. Без него повторная выписка неотличима от ручного ввода,
 * и импорт не может ответить, что уже записано, а что новое.
 *
 * [source] это выбранный человеком источник (счёт или банк): по нему сравнивается [bankId].
 * [batch] это идентичность набора строк (имя файла или отпечаток вставки): по ней полный повтор файла
 * отличается от пересечения двух разных выписок. [key] это нормализованный ключ по дате, валюте,
 * точной сумме и описанию, [match] это номер совпадения внутри ключа с единицы.
 */
@Serializable
data class ImportOrigin(
    val source: String = "",
    val batch: String = "",
    val bankId: String = "",
    val key: String = "",
    val match: Int = 1,
)

/**
 * Запись человека: трата, доход, перевод, итог сверки.
 * Счёт - по идентификатору, поэтому переименование счёта ничего не ломает.
 * [recordedAt] - когда человек это записал: выплаты, пришедшие до ввода, не меняются задним числом.
 */
@Serializable
data class Op(
    val id: OpId,
    val date: Date,
    val amount: Kop,
    val account: AccountId,
    val kind: OpKind,
    /** Когда запись введена. Может быть позже [date], если вносят задним числом. */
    val recordedAt: Date,
    val source: OpSource = OpSource.USER,
    val category: String = "",
    /** Категория по идентификатору: переименование категории не теряет старые записи. */
    val categoryId: String = "",
    val note: String = "",
    /** Куда: получатель перевода или счёт, на который пришли наличные со снятия ([OpKind.CARD_CASH]). */
    val to: AccountId? = null,
    /** Возврат ссылается на покупку. */
    val refundOf: OpId? = null,
    /** Сверка: день, к которому отнесена разница. */
    val reconOn: Date? = null,
    /** Сумма уже была в остатке на дату сверки (ответ «уже в остатке»). */
    val inBalance: Boolean = false,
    /**
     * Снимок курса на день записи для счёта в чужой валюте: рублей за единицу в миллионных долях.
     * Ноль значит «валюта рубль или курс не нужен». Рублёвый эквивалент записи считается по снимку,
     * поэтому прошлое не пересчитывается сегодняшним курсом.
     */
    val ratePpm: Long = 0L,
    /**
     * Снятие наличных ([OpKind.CARD_CASH]): сколько человек получил на руки, написано в [amount],
     * а здесь комиссия банка. Долг карты вырастет на сумму и комиссию (FIN-CARD-CASH), а наличные
     * придут на счёт получателя из [to]. Счёт не выбран: наличные не зачисляются, долг всё равно растёт.
     *
     * Перевод с кредитной карты ([OpKind.TRANSFER], карта в [account]) считается получением наличных:
     * комиссия тоже лежит здесь, получатель получает полную сумму, а долг карты растёт на сумму и комиссию.
     * У остальных видов записи комиссии нет, и здесь ноль.
     */
    val fee: Kop = Kop(0),
    /** Происхождение импортированной записи. null значит «введена человеком или посчитана». */
    val origin: ImportOrigin? = null,
)

/** Вид разовой операции вне расписания. */
@Serializable
enum class OneOffKind {
    /** Крупная покупка: уменьшает деньги, в жизнь не входит и «Без категории» не трогает. */
    SPEND,

    /** Досрочка по кредиту: уменьшает долг, жизнь не тратит. */
    PREPAY,

    /** Погашение кредитки: перевод своих денег, второй раз жизнь не тратит. */
    CARD_PAY,

    /** Разовый доход: премия, подарок, продажа. Увеличивает деньги. */
    INCOME,
}

    /**
     * Цель «Досрочное погашение»: имя и выбранные кредиты в своём порядке (решение владельца 16.12,
     * `B-555`). В ленту можно добавить несколько таких целей, у каждой свой список кредитов.
     *
     * Кредит без цели в ленту не входит, его платёж входит в обязательные. Кредиты внутри цели
     * гасятся по своему порядку, и в одном месяце может быть два досрочных платежа по двум кредитам
     * (`B-340`). Своей суммы в месяц у цели нет: деньги приходят из порядка ленты.
     */
@Serializable
data class LoanQueue(
    val id: String,
    val name: String,
    /** Кредиты в порядке погашения. Пустая очередь не показывается и место на дороге не занимает. */
    val loans: List<LoanId> = emptyList(),
    /**
     * Поле старых файлов до схемы 59: своя сумма в месяц (решение 09.12, `B-403`).
     * Движок схемы 59 его не читает: сумма на цели одна и задаётся на экране «Цели».
     */
    val monthly: Kop? = null,
    /**
     * Своя стратегия внутри цели: `rate` сначала дорогие, `small` сначала маленькие,
     * `free` быстрее освободить платёж. null значит порядок состава: кредиты гасятся так,
     * как записаны в [loans]. За состав цели деньги не уходят ни при какой стратегии.
     */
    val strategy: String? = null,
) {
    init {
        require(id.isNotBlank()) { "у очереди нет имени ключа" }
        require(name.isNotBlank()) { "у очереди нет названия" }
        require(loans.size == loans.distinct().size) { "кредит записан в очередь дважды: $id" }
    }
}

/**
 * Что закреплено при делении суммы на цели и жизни (дизайн v4, `B-335`).
 *
 * null значит «как раньше»: прежнее поведение по [Profile.fixedSide], и числа плана не меняются.
 * Новая настройка называется отдельно, потому что у прежнего поля нет значения «цели».
 */
@Serializable
enum class AllocSide {
    /** Закреплены цели: сумма на цели держится, жизнь получает остаток. */
    GOALS,

    /** Закреплена жизнь: сумма на жизнь держится, на цели идёт остаток. */
    LIFE,
}

/**
 * Прирост суммы на цели (ответ владельца 06.12, `B-335`).
 *
 * Имена без «Водопада» и без «Снежного кома»: водопад это диаграмма, а снежный ком это
 * порядок долгов «сначала маленькие». Здесь просто слова о том, откуда берётся прибавка.
 */
@Serializable
enum class GoalGrowth {
    /** Сумма стоит на месте. */
    NONE,

    /** Любое уменьшение платежа по кредиту добавляет разницу к сумме: закрытые и уменьшенные. */
    FREED,

    /** Только закрытый кредит добавляет свой платёж к сумме. */
    AFTER_CLOSE,
}

/**
 * Режим накоплений (ответ владельца 05.12, `B-345`).
 *
 * «Знаю сумму»: человек задаёт сумму в сегодняшних деньгах, система считает дату.
 * «Знаю дату»: человек задаёт дату, система считает, сколько накопится.
 */
@Serializable
enum class SavingsMode { SUM, DATE }

/** Что делает досрочка: уменьшает срок или ежемесячный платёж. */
@Serializable
enum class PrepayEffect { TERM, PAYMENT }

/** Часть бюджета, которую решили потратить через карту до конца периода.
 * В earlierPurchases сохраняются идентификаторы покупок, снятий и исходящих переводов
 * до взноса в тот же день. Они проводятся раньше него и не расходуют новое назначение. */
@Serializable
data class CardBudgetPlan(
    val through: Date,
    val earlierPurchases: List<String> = emptyList(),
    val limit: Kop? = null,
)

/**
 * Разовая операция вне расписания: крупная покупка, досрочка, погашение карты, разовый доход.
 *
 * Отличается от [Bill] тем, что бывает один раз, и от [Op] тем, что это план, а не запись человека:
 * уменьшает деньги в своём месяце, но не расход на жизнь и не «Без категории» (FIN-ONE-OFF).
 */
@Serializable
data class OneOff(
    val id: OneOffId,
    val date: Date,
    /** Сумма; у полного погашения может быть нулём до пересчёта. */
    val amount: Kop,
    val kind: OneOffKind,
    val title: String = "",
    /** Счёт, откуда уходят деньги; null - из общей суммы. */
    val account: AccountId? = null,
    /** Кредит, на который идёт досрочка. */
    val loan: LoanId? = null,
    /** Карта, которую гасим. */
    val card: AccountId? = null,
    /** Куда пришёл разовый доход; null - в общую сумму. */
    val to: AccountId? = null,
    /** Досрочка: уменьшить срок или платёж. */
    val effect: PrepayEffect = PrepayEffect.TERM,
    /** Погасить долг целиком к этой дате: сумма пересчитывается, а не хранится числом. */
    val full: Boolean = false,
    val note: String = "",
    val cardBudget: CardBudgetPlan? = null,
) {
    init {
        require(cardBudget == null || (kind == OneOffKind.CARD_PAY && !full &&
            cardBudget.through >= date && cardBudget.through.ym == date.ym &&
            (cardBudget.limit == null || cardBudget.limit.v in 0L..amount.v))) {
            "Назначение на покупки действует до конца периода текущего месяца"
        }
        require(amount.v > 0L || full) { "сумма разовой операции должна быть положительной" }
        require(kind != OneOffKind.PREPAY || loan != null) { "досрочка должна указывать кредит" }
        require(kind != OneOffKind.CARD_PAY || card != null) { "погашение должно указывать карту" }
        require(!full || kind == OneOffKind.PREPAY || kind == OneOffKind.CARD_PAY) {
            "полное погашение бывает только у долга"
        }
    }
}

/**
 * Месяц, в котором владелец забрал часть суммы на цели в жизнь
 * (слова владельца 09.12, `B-399`: «Взять из досрочки»). Досрочка это и есть сумма на цели,
 * поэтому поправка уменьшает бюджет своего месяца. Прошлое не пересчитывается.
 */
@Serializable
data class PrepayCut(val ym: YearMonth, val amount: Kop) {
    init {
        require(amount.v > 0L) { "поправка досрочки должна быть положительной" }
    }
}

/**
 * Наблюдение остатка: «на эту дату на счёте было столько». Факт, который никогда не пересчитывается задним числом.
 * У каждого счёта своё наблюдение и своя дата: один человек сверил карту 16-го, а копилку 2-го.
 */
@Serializable
data class Observation(
    val id: ObservationId,
    val account: AccountId,
    /** Дата сверки в интерфейсе. Момент задаёт afterPayments. */
    val date: Date,
    /** Свои деньги на счёте; у карты - переплата, если положительная. */
    val balance: Kop,
    /** Долг по карте на эту дату; у остальных счетов ноль. */
    val debt: Kop = Kop(0),
    /** Когда человек это ввёл. */
    val recordedAt: Date,
    /** До схемы 71 сверка задавала начало дня. Новая сверка включает списания выбранного дня. */
    val afterPayments: Boolean = false,
    /** Остаток введён в момент сверки. Только эти движения ещё не прошли в банке. */
    val pendingMoves: Map<String, Kop> = emptyMap(),
) {
    init { require(debt.v >= 0L) { "долг не бывает отрицательным" } }
}

/**
 * Порядок наблюдений: по дате, при равной дате по времени ввода, при равном времени по номеру.
 * Одно правило на сверку, оценки счетов, свободные деньги и капитал: две сверки одного счёта
 * в один день применяются по времени ввода, а порядок строк в файле ничего не решает.
 */
val observationOrder: Comparator<Observation> = compareBy({ it.date }, { it.recordedAt }, { it.id.v })


/** Вид удержания из выплат. Пределы удержания по ст. 138 ТК зависят от вида. */
@Serializable
enum class WithholdKind { ALIMONY, WRIT, UNION, LOAN, VOLUNTARY }

/**
 * Удержание из выплат: алименты, исполнительный лист, профсоюзный взнос, заём, добровольное.
 *
 * Считается от суммы, которая уже пришла человеку (после НДФЛ), потому что доходы в модели хранятся
 * выплаченными. Доля и сумма могут сочетаться: доля от каждой выплаты плюс твёрдая сумма раз в месяц.
 * Действует с даты и до даты, прошлые месяцы не пересчитываются.
 */
@Serializable
data class Withholding(
    val id: WithholdId,
    val name: String,
    val kind: WithholdKind = WithholdKind.ALIMONY,
    val from: Date,
    /** Последний день действия включительно; null - бессрочно. */
    val until: Date? = null,
    /** Доля от выплаты: 2500 = 25 процентов. */
    val shareBp: Bp = Bp(0),
    /** Твёрдая сумма раз в месяц; ноль - только доля. */
    val amount: Kop = Kop(0),
    /** Получатель для подписи: «на двоих детей», «профсоюз», имя взыскателя. */
    val payee: String = "",
) {
    init {
        require(shareBp.v >= 0) { "доля удержания не может быть отрицательной" }
        require(amount.v >= 0L) { "сумма удержания не может быть отрицательной" }
        require(shareBp.v > 0 || amount.v > 0L) { "удержание без доли и без суммы: $id" }
    }

    /** Действует в месяце [ym]. */
    fun active(ym: YearMonth): Boolean =
        ym >= from.ym && (until == null || ym <= until.ym)

    /** В этом дне удержание действует: с даты по дату включительно. */
    fun active(d: Date): Boolean = d >= from && (until == null || d <= until)
}


/**
 * Вид дохода сверх работы: подработка, аренда, пособие, другое. Пенсия живёт отдельной сущностью
 * ([Pension]): у неё свой вид, индексации и нет налога, поэтому видом дохода она не бывает.
 *
 * Подпись одна на плитку мастера, строку списка и название по умолчанию: второе имя разошлось бы с первым.
 */
@Serializable
enum class IncomeKind(val label: String) {
    SELF_EMPLOYED("Самозанятость"),
    CONTRACT("Договор ГПХ"),
    /** Оплата за результат: сумму заранее не знает никто, табель и аванс не спрашиваются. */
    PIECEWORK("Сдельная"),
    /** Индивидуальный предприниматель: свой налоговый режим, ставку человек задаёт сам. */
    IP("ИП"),
    /** Авторские: гонорар за произведение или изобретение. */
    ROYALTY("Авторские"),
    RENT("Аренда"),
    ALLOWANCE("Пособие"),
    OTHER("Другое"),
}

/**
 * Что от диапазона «от и до» идёт в план: минимум, средняя, максимум или своё число.
 *
 * Диапазон больше не спрашивается (решение владельца 12.12, `B-483`, `B-512`): сумма одна, и её задаёт
 * человек. Тип остался ради файлов, записанных до этой правки: у такого дохода в плане по-прежнему стоит
 * выбранная оценка, и прошлое не пересчитывается. Новый доход пишется одной суммой.
 */
@Serializable
enum class IncomeEstimate(val label: String) {
    MIN("Минимум"),
    AVG("Средняя"),
    MAX("Максимум"),
    OWN("Своя"),
}

/**
 * Сумма, которая идёт в план: одна сумма или выбранная оценка старого диапазона.
 *
 * Функция одна на модель и интерфейс: лист доходов показывает ту же цифру, что попадёт в план,
 * и второго расчёта на экране нет. Середина округляется половиной от нуля: 25 000,01 и 25 000,02
 * дают 25 000,02. Своё число [own] берётся как есть; пустое даёт осторожную нижнюю границу.
 *
 * Новый доход идёт одной суммой, поэтому оценка для него не считается: диапазона у него нет.
 */
fun plannedIncome(amount: Kop, amountTo: Kop?, estimate: IncomeEstimate, own: Kop? = null): Kop {
    val to = amountTo ?: return amount
    return when (estimate) {
        IncomeEstimate.MIN -> amount
        IncomeEstimate.AVG -> Kop(divRound(amount.v + to.v, 2))
        IncomeEstimate.MAX -> to
        IncomeEstimate.OWN -> own ?: amount
    }
}

/**
 * Сколько остаётся на руки с суммы [sum] при ставке [taxBp]: налог округляется до целого рубля (FIN-MONEY).
 *
 * Одна функция на модель и мастер: карточка фриланса показывает «на руки» тем же счётом, что и план,
 * и второго расчёта на экране нет. 80 000 под 4 процента дают налог 3 200 и на руки 76 800.
 */
fun netAfterTax(sum: Kop, taxBp: Bp): Kop {
    val raw = divRound(sum.v * taxBp.v, 10_000)
    val tax = divRound(raw, 100) * 100
    return Kop(sum.v - tax)
}

/**
 * Источник дохода, который не является работой: у него нет табеля, отпускных и больничных.
 *
 * Сумма приходит в свой день месяца. Налог удерживается ставкой [taxBp] (НПД 4 процента = 400 bp),
 * потому что человек получает уже за вычетом налога. Работа остаётся [Job]: там бухгалтерский расчёт.
 *
 * Сумма одна: примерная сумма в месяц. Диапазон «от и до» ([amountTo], [estimate], [ownAmount])
 * остался только у файлов, записанных до 12.12: у такого дохода в план идёт выбранная оценка,
 * а правка на экране оставляет ту же сумму одной. Новых диапазонов не появляется.
 */
@Serializable
data class IncomeSource(
    val id: IncomeId,
    val kind: IncomeKind = IncomeKind.SELF_EMPLOYED,
    val name: String,
    val from: Date,
    /** Последний день действия включительно; null - бессрочно. */
    val until: Date? = null,
    /** Сколько приходит до налога: нижняя граница, когда задана [amountTo]. */
    val amount: Kop,
    /** Верхняя граница «до»; null значит сумма каждый месяц одна и та же. */
    val amountTo: Kop? = null,
    /** Что брать в расчёт из диапазона; без диапазона не используется. */
    val estimate: IncomeEstimate = IncomeEstimate.MIN,
    /**
     * Своё число для оценки [IncomeEstimate.OWN]; null значит «не задано, берётся нижняя граница».
     * Границами не ограничено: ожидание может быть больше прежнего максимума.
     */
    val ownAmount: Kop? = null,
    val day: Int = 5,
    /** Ставка налога: 400 = 4 процента (НПД), 1300 = НДФЛ 13 процентов. */
    val taxBp: Bp = Bp(0),
    val account: AccountId? = null,
    /**
     * История изменений дохода с даты (волна 329, `B-581`): сумма, верхняя граница, налог, день, счёт.
     * Новое значение действует с даты до следующей записи; прошлые месяцы не пересчитываются.
     */
    val changes: List<IncomeChange> = emptyList(),
) {
    /** История по возрастанию даты. */
    private val incomeHistory: List<IncomeChange> get() = changes.sortedBy { it.from }

    fun amountOn(ym: YearMonth): Kop = incomeHistory.lastOrNull { it.from.ym <= ym && it.amount != null }?.amount ?: amount
    fun amountToOn(ym: YearMonth): Kop? = incomeHistory.lastOrNull { it.from.ym <= ym && it.amountTo != null }?.amountTo ?: amountTo
    fun taxOn(ym: YearMonth): Bp = incomeHistory.lastOrNull { it.from.ym <= ym && it.taxBp != null }?.taxBp ?: taxBp
    fun dayOn(ym: YearMonth): Int = incomeHistory.lastOrNull { it.from.ym <= ym && it.day != null }?.day ?: day
    fun accountOn(ym: YearMonth): AccountId? = incomeHistory.lastOrNull { it.from.ym <= ym && it.account != null }?.account ?: account

    /** Сумма, которая идёт в план месяца [ym]: с учётом истории сумм. */
    fun plannedOn(ym: YearMonth): Kop =
        plannedIncome(amountOn(ym), amountToOn(ym), estimate, ownAmount)

    /** Сколько приходит на руки в месяце [ym]: оценка минус налог этого месяца. */
    fun netOn(ym: YearMonth): Kop = netAfterTax(plannedOn(ym), taxOn(ym))

    init {
        require(day in 1..31) { "день дохода - от 1 до 31" }
        require(amount.v >= 0L) { "доход не бывает отрицательным" }
        require(amountTo == null || amountTo.v >= amount.v) { "верхняя граница дохода меньше нижней" }
        require(ownAmount == null || ownAmount.v >= 0L) { "своя сумма дохода не бывает отрицательной" }
        require(taxBp.v in 0..10_000) { "ставка налога - от 0 до 100 процентов" }
    }

    /** Действует в месяце [ym]. */
    fun active(ym: YearMonth): Boolean = ym >= from.ym && (until == null || ym <= until.ym)

    /** Сумма, которая идёт в план: без диапазона это [amount], с диапазоном выбранная оценка. */
    fun planned(): Kop = plannedIncome(amount, amountTo, estimate, ownAmount)

    /**
     * Сколько приходит на руки с суммы, которая идёт в план: оценка минус налог. Налог считается
     * в копейках и дополнительно округляется до целого рубля (FIN-MONEY): 26 042 под 4 процента
     * дают налог 1 042 и на руки 25 000.
     */
    fun net(): Kop = netAfterTax(planned(), taxBp)
}

/** Изменение параметров дохода с даты: null значит «параметр не менялся». */
@Serializable
data class IncomeChange(
    val from: Date,
    val amount: Kop? = null,
    val amountTo: Kop? = null,
    val taxBp: Bp? = null,
    val day: Int? = null,
    val account: AccountId? = null,
) {
    init {
        require(day == null || day in 1..31) { "день дохода - от 1 до 31" }
    }
}

/**
 * Вид пенсии (макет 4.16). Подпись нужна и на чипе листа, и в строке дохода месяца.
 */
@Serializable
enum class PensionKind(val label: String) {
    /** Страховая по старости: обычная пенсия по возрасту. */
    OLD_AGE("Страховая"),

    /** По инвалидности. */
    DISABILITY("По инвалидности"),

    /** По потере кормильца. */
    SURVIVOR("По потере кормильца"),

    /** Социальная: назначается государством, без стажа. */
    SOCIAL("Социальная"),

    /** Другая: военная, ведомственная. */
    OTHER("Другая"),
}

/**
 * Индексация пенсии с даты (макет 4.16, замечание 4.16): процент свой у каждой записи, привязки
 * к 1 января нет. Процент хранится в базисных пунктах: 800 это 8 процентов.
 */
@Serializable
data class PensionIndexation(val from: Date, val bp: Bp) {
    init { require(bp.v in 0..10_000) { "индексация от нуля до ста процентов: ${bp.v}" } }
}

/**
 * Пенсия: приходит каждый месяц в свой день, сумма растёт индексациями с их дат.
 *
 * Это отдельная сущность, а не вид дохода: пенсия не облагается НДФЛ, у неё нет выручки и ставки налога,
 * зато есть вид и история индексаций. Дважды она не считается: доходы месяца складываются из работы,
 * источников дохода, повторов, разовых доходов и пенсий, и каждая пенсия входит туда один раз.
 *
 * Сумма [amount] это то, что написано в выписке СФР на день [from]; индексации дальше прибавляются
 * к ней по порядку дат, поэтому прошлое не переписывается задним числом.
 */
@Serializable
data class Pension(
    val id: PensionId,
    val kind: PensionKind = PensionKind.OLD_AGE,
    val amount: Kop,
    val day: Int = 10,
    val from: Date,
    /** Последний день, когда пенсия приходит; null значит бессрочно. */
    val until: Date? = null,
    /** Повышения со своих дат; применяются накопительно к доставке этой даты и позже. */
    val indexations: List<PensionIndexation> = emptyList(),
    val account: AccountId? = null,
    val note: String = "",
) {
    init {
        require(day in 1..31) { "день пенсии от 1 до 31" }
        require(amount.v >= 0L) { "пенсия не бывает отрицательной" }
        require(until == null || until >= from) { "пенсия кончается раньше, чем начинается" }
    }

    /** История индексаций по возрастанию даты: в файле порядок записей может быть любой. */
    val indexHistory: List<PensionIndexation> get() = indexations.sortedBy { it.from }

    /**
     * Сумма на дату: сумма из выписки, выросшая на все индексации с датой не позже [d], по порядку дат.
     * Каждый шаг считается в копейках с округлением половины от нуля, `Double` не участвует.
     * Индексация 8 процентов с 15 марта не трогает доставку 10 марта: 10 марта ещё действует прежняя сумма.
     */
    fun amountOn(d: Date): Kop {
        var sum = amount.v
        indexHistory.forEach { i -> if (i.from <= d) sum += divRound(sum * i.bp.v, 10_000) }
        return Kop(sum)
    }

    /**
     * День доставки в месяце [ym]; null значит в этом месяце пенсии нет.
     *
     * Короткий месяц и день 31: пенсия приходит последним днём месяца. Дата окончания включительна:
     * пенсия до 10 марта приходит 10 марта, а 10 апреля уже нет.
     */
    fun paydayIn(ym: YearMonth): Date? {
        val d = ym.day(day)
        if (d < from) return null
        if (until != null && d > until) return null
        return d
    }
}

/**
 * Версия условий серии: с какой исходной даты и по какую действует сумма, день и периодичность.
 *
 * Серия это расписание траты, дохода или перевода. Правка «эта и дальше» не переписывает прошлое:
 * прежняя версия закрывается, с нужной даты открывается новая. «Только эта» версий не касается:
 * она живёт исключением [SeriesException] на своей исходной дате.
 *
 * [validFrom] и [untilExclusive] сравниваются с исходной датой вхождения, а не с перенесённой:
 * перенос одного дня не сдвигает срок действия условий. Полуинтервал: дата [validFrom] входит,
 * дата [untilExclusive] уже нет. Условия серии без окончания живут до бесконечности.
 *
 * [anchorMonth] и [everyMonths] задают сетку месяцев: месяц вхождения равен anchorMonth плюс
 * целое число шагов по everyMonths. Поэтому правка одного вхождения не сдвигает фазу квартальной
 * серии, а [day] в коротком месяце зажимается к последнему дню и в длинном возвращается прежним.
 */
@Serializable
data class SeriesVersion(
    val seriesId: SeriesId,
    /** Исходная дата, с которой действует эта версия: вхождение этой даты уже по новым условиям. */
    val validFrom: Date,
    /** Исходная дата, с которой версия больше не действует; null значит бессрочно. */
    val untilExclusive: Date? = null,
    /** Месяц, с которого начинается сетка вхождений, и фаза периодичности. */
    val anchorMonth: YearMonth,
    /** День месяца; 31 в коротком месяце значит последний день. */
    val day: Int = 1,
    /** Раз в сколько месяцев: 1 - каждый, 3 - квартал, 12 - год. */
    val everyMonths: Int = 1,
    /**
     * Свой шаг в днях (решение владельца 01.12, `B-219`): 30, 45, 90 и любой другой.
     * null значит месячную сетку по [everyMonths]. Свой шаг считается от даты первой записи серии,
     * а не от месяца: 30-е число в коротком месяце сдвигало бы сетку.
     */
    val everyDays: Int? = null,
    val kind: OpKind = OpKind.SPEND,
    /** Сумма всегда положительная: знак задаёт вид. */
    val amount: Kop,
    val categoryId: String = "",
    /** Название категории на момент задания: переименование не теряет подпись у старой версии. */
    val categoryName: String = "",
    val note: String = "",
    val accountId: AccountId,
    /**
     * Куда: счёт-получатель перевода (решение владельца 02.12, пункт 17). У траты и дохода null:
     * там деньги уходят из общей суммы или приходят в неё, а не переезжают между счетами.
     */
    val to: AccountId? = null,
    /**
     * Как считается сумма перевода: фиксированная из версии или «покрыть нехватку»
     * (ответ владельца «1Б 2В»). У траты и дохода всегда [SeriesAmountMode.FIXED].
     */
    val mode: SeriesAmountMode = SeriesAmountMode.FIXED,
    /**
     * Погашение кредитной карты по расписанию (решение владельца 02.12, пункт 17, ответ «1Б»).
     *
     * Тогда [to] это карта, которую гасим, а [accountId] счёт, с которого уходят деньги. Отдельный
     * признак, а не вид записи: погашение в приложении это разовая операция плана, а не запись
     * дневника, и в ленте оно не появляется второй раз.
     */
    val payCard: Boolean = false,
) {
    init {
        require(day in 1..31) { "день серии от 1 до 31" }
        require(everyMonths >= 1) { "периодичность не меньше месяца" }
        require(everyDays == null || everyDays in 1..366) { "свой шаг от 1 до 366 дней" }
        require(amount.v > 0L) { "сумма серии должна быть положительной" }
        require(untilExclusive == null || untilExclusive >= validFrom) { "серия кончается раньше, чем начинается" }
    }
}


/**
 * Как считается сумма серии перевода (решение владельца 02.12, пункт 17).
 *
 * [FIXED] берёт сумму из версии: одно и то же число каждый месяц.
 * [COVER_SHORTFALL] закрывает нехватку получателя по остаткам и датам: окно от дня перевода
 * до конца месяца, самый низкий остаток внутри окна, не больше свободного остатка источника
 * в день перевода. Сумму считает движок, здесь только правило.
 */
@Serializable
enum class SeriesAmountMode { FIXED, COVER_SHORTFALL }

/** Что делает исключение с вхождением: убирает его или заменяет сумму, дату и заметку. */
@Serializable
enum class SeriesAction { SKIP, REPLACE }

/**
 * Исключение по одному вхождению серии. Ключ это исходная дата вхождения, а не перенесённая:
 * перенос с 5-го на 7-е оставляет ключ на 5-м, поэтому соседние месяцы не сдвигаются.
 *
 * [SeriesAction.SKIP] значит «в этот раз не было». [SeriesAction.REPLACE] меняет только то, что
 * задано: null берёт значение версии, поэтому замена суммы не трогает дату, а перенос даты не трогает
 * сумму.
 */
@Serializable
data class SeriesException(
    val seriesId: SeriesId,
    val originalDate: Date,
    val action: SeriesAction = SeriesAction.SKIP,
    /** Куда перенесено вхождение; null значит остаётся на исходной дате. */
    val replacementDate: Date? = null,
    /** Своя сумма вхождения; null значит сумма версии. */
    val amount: Kop? = null,
    /** Своя заметка вхождения; null значит заметка версии. */
    val note: String? = null,
) {
    init {
        require(action != SeriesAction.REPLACE || replacementDate != null || amount != null || note != null) {
            "замена без новых значений ничего не меняет"
        }
        require(amount == null || amount.v > 0L) { "сумма вхождения должна быть положительной" }
    }
}

/**
 * Категория траты: название, значок и видимость. Название это и есть ссылка из записи, поэтому
 * переименование меняет подпись у старых записей сразу, а не только у новых.
 */
@Serializable
data class ProfileCategory(
    val name: String,
    /** Имя значка из набора; пусто - «Без категории» не выдумывает значок. */
    val icon: String = "",
    val hidden: Boolean = false,
    /** Своя категория: её можно удалить, встроенную только скрыть. */
    val custom: Boolean = false,
    /**
     * Идентификатор, по которому запись помнит категорию. У встроенных совпадает с названием:
     * встроенные не переименовываются. У своих это `c-1`, `c-2`, поэтому переименование не отрывает
     * старые записи от категории.
     */
    val id: String = "",
    /**
     * Лимит трат категории на календарный месяц (решение владельца 28.11, `B-43`). Ноль значит
     * «лимита нет». Дневной нормы по-прежнему нет (решение 24.11): лимит это сумма на месяц
     * целиком, а не деление её по дням.
     *
     * Лимит ничего не пересчитывает: он не входит в план, в уровень жизни и в отчёт об остатках.
     * Это только показ того, сколько человек сам себе разрешил на категорию.
     */
    val limit: Kop = Kop(0),
)

/**
 * Желаемый уровень жизни с даты: ровная сумма на месяц, которую человек назвал сам.
 * История только дописывается, прошлые месяцы не пересчитываются задним числом.
 */
@Serializable
data class LevelTerm(val from: Date, val desired: Kop) {
    init { require(desired.v >= 0L) { "уровень не бывает отрицательным: ${desired.v}" } }
}

/**
 * Минимальный остаток на жизнь с даты (решение владельца 18.12, `B-614`): ниже него свободные
 * деньги месяца не должны опускаться. Это не желаемый уровень жизни, а нижняя граница тревоги:
 * если трата пробивает минимум, месяц помечается нехваткой.
 */
@Serializable
data class MinFreeTerm(val from: Date, val amount: Kop) {
    init { require(amount.v >= 0L) { "минимум не бывает отрицательным: ${amount.v}" } }
}

/**
 * Выбор «выравнивать деньги» с месяца [from] (ревью 20.12, `B-681`).
 *
 * true включает ровную жизнь, false тратит остаток месяца, null возвращает расчёт по ёмкости.
 * Запись действует до следующей. Начало у записи фиксированное: переход даты расчёта на другой
 * месяц не передвигает границу и не переписывает уже показанные месяцы.
 */
@Serializable
data class AlignTerm(val from: YearMonth, val align: Boolean? = null)

/**
 * Месяц, с которого новый выбор выравнивания вступает в силу: с текущего, а если в нём уже была
 * сверка, со следующего (правило B-677). Этот месяц записывается в [AlignTerm.from].
 */
fun Profile.alignChoiceFrom(asOf: Date): YearMonth =
    maxOf(asOf.ym, observations.maxOfOrNull { it.date.ym }?.next() ?: asOf.ym, startMonth)

/**
 * Действующая история выравнивания. Явные записи [Profile.alignTerms] важнее одиночного
 * [Profile.alignMoney]: его граница у старых профилей закреплена за месяцем после последней
 * сверки (или за началом плана), а не за сегодняшней датой (B-681).
 */
fun Profile.alignTimeline(): List<AlignTerm> =
    if (alignTerms.isNotEmpty()) {
        alignTerms.sortedBy { it.from }
    } else {
        listOfNotNull(
            alignMoney?.let {
                val from = maxOf(startMonth, observations.maxOfOrNull { o -> o.date.ym }?.next() ?: startMonth)
                AlignTerm(from, it)
            },
        )
    }

/**
 * Записать выбор выравнивания с месяца [from]. Более ранние записи остаются, записи с того же
 * или более позднего месяца заменяются новым выбором.
 */
fun Profile.withAlignChoice(value: Boolean?, from: YearMonth): Profile =
    copy(
        alignMoney = value,
        alignTerms = alignTimeline().filter { it.from < from } + AlignTerm(from, value),
    )

/**
 * Ключевая ставка с дня: сколько процентов годовых действует с [from] и до следующей записи.
 *
 * Решение владельца 28.11 (`B-94`): закон берёт для года максимальную ставку, а не одну на всё время,
 * поэтому ставка хранится историей. Запись действует со своего дня вперёд, дни до неё считаются
 * по прежней ставке, а до первой записи работает [Profile.keyRate]. Пустая история значит, что ставка
 * одна на весь план: файл старой схемы от этого не меняется ни на копейку.
 */
@Serializable
data class KeyRateTerm(val from: Date, val rateBp: Bp) {
    init { require(rateBp.v >= 0) { "ключевая ставка не бывает отрицательной: ${rateBp.v}" } }
}

/**
 * Куда девать остаток месяца: свободные деньги после обязательств и жизни (FIN-REMAINDER).
 *
 * Владелец 25.11: «человек выбирает в настройке фиксированную сумму на жизнь, а всё остальное
 * кидать в досрочку или накопление». Поэтому политика работает только при заданной сумме на жизнь:
 * без неё уровень считается по ёмкости, и остатка по построению не бывает.
 */
@Serializable
enum class RemainderPolicy {
    /** Ничего: остаток остаётся на счетах, как было до этой настройки. */
    NONE,

    /** В досрочку: остаток каждого месяца гасит долги 20-го числа по действующему порядку долгов. */
    PREPAY,

    /** В накопления: остаток каждого месяца уходит на счёт с галочкой накоплений в последний день. */
    SAVINGS,
}

/**
 * Что фиксировано при делении денег: жизнь или досрочка (решение владельца 29.11, `B-117`).
 *
 * Оба расчёта уже были. «Жизнь» держит сумму на жизнь, а остаток месяца уходит в досрочку или
 * накопления по [RemainderPolicy]. «Досрочка» держит ежемесячную сумму досрочки ([Profile.prepay]),
 * а на жизнь идёт всё, что остаётся после платежей.
 */
enum class FixedSide {
    /** Фиксирована жизнь: сумма берётся из истории, остаток месяца идёт в досрочку. */
    LIFE,

    /** Фиксирована досрочка: месячная досрочка задана, на жизнь идёт остаток по расчёту. */
    PREPAY,
}

/**
 * Блок «Целей»: долги, подушка, накопления, свои цели (слова владельца 02.12, `B-261`).
 *
 * Порядок в списке профиля это порядок карточек на дорожке, поэтому перечисление не сортируется,
 * а читается как записано.
 */
@Serializable
enum class GoalBlock(val title: String) {
    DEBTS("Долги"),
    CUSHION("Подушка"),
    SAVINGS("Накопления"),
    GOALS("Свои цели"),
}


/**
 * Активные цели и их порядок в ленте раздела «Цели» (схема 59).
 *
 * Ключи: `queue:<id>` (цель досрочного погашения), `goal:<id>`, `card:<id>` (погашение долга
 * кредитной карты), `cushion`, `savings`.
 * В [Profile.goalOrder] лежат только активные цели. Неактивная цель в ленту не попадает и денег
 * с суммы на цели не получает. Ключ без сущности или с пустой очередью пропускается.
 */
fun Profile.goalOrderOn(): List<String> = goalOrder.distinct().filter { goalKeyExists(it) }

/** Есть ли в профиле сущность за ключом ступени: пустая очередь и несуществующая цель не считаются. */
fun Profile.goalKeyExists(key: String): Boolean = when {
    key == "cushion" || key == "savings" -> true
    key.startsWith("queue:") -> loanQueues.any { "queue:" + it.id == key && it.loans.isNotEmpty() }
    key.startsWith("goal:") -> goals.any { "goal:" + it.id.v == key }
    key.startsWith("card:") -> accounts.any {
        it.kind == Account.Kind.CREDIT_CARD && "card:" + it.id.v == key
    }
    else -> false
}

/**
 * Профиль с целью [key], добавленной в ленту или убранной из неё (схема 59).
 *
 * В `goalOrder` держится только то, что есть в профиле: добавление кладёт цель в конец порядка,
 * снятие убирает её оттуда. Неизвестный ключ ничего не меняет.
 */
fun Profile.withGoalInFeed(key: String, inFeed: Boolean): Profile {
    if (!goalKeyExists(key)) return this
    val active = goalOrderOn()
    val next = if (inFeed) (active + key).distinct() else active.filterNot { it == key }
    return copy(goalOrder = next)
}

/**
 * Активные цели файла схемы 58 и старше: прежний порядок, из которого оставлены только настроенные цели
 * (решение владельца 16.12, ответы 1А и 2А).
 *
 * Очереди с кредитами и свои цели настроены всегда; подушка только если задана своя сумма, свой
 * минимум жизни или срок не по умолчанию; накопления только если задана цель, дата или есть счёт
 * с галочкой накоплений. Так подушка и накопления ненастроенного профиля не остаются в ленте.
 */
fun Profile.legacyActiveGoalOrder(): List<String> {
    val all = ArrayList<String>()
    loanQueues.filter { it.loans.isNotEmpty() }.forEach { all += "queue:" + it.id }
    all += "cushion"
    goals.forEach { all += "goal:" + it.id.v }
    all += "savings"
    val chosen = goalOrder.distinct().filter { it in all }
    val full = chosen + all.filter { it !in chosen }
    return full.filter { key ->
        when {
            key == "cushion" -> cushionOwn?.v?.let { it > 0L } == true ||
                cushionLife != null || cushionMonths != CUSHION_MONTHS_DEFAULT
            key == "savings" -> savingsTarget != null || savingsUntil != null || accounts.any { it.savings }
            else -> true
        }
    }
}

/** Горизонт показа плана по умолчанию: пять лет. Слова владельца 04.12, пункт про настройку плана. */
const val PLAN_HORIZON_DEFAULT_MONTHS: Int = 60

/** Сколько месяцев жизни покрывает подушка по умолчанию (ответ владельца 05.12, `B-337`). */
const val CUSHION_MONTHS_DEFAULT: Int = 3

/** Идентификатор счёта «Наличные»: он создаётся автоматически и не удаляется. */
val CASH_ACCOUNT_ID: AccountId = AccountId("acc-cash")

/**
 * Счёт «Наличные» профиля: существующий счёт этого вида или его постоянный идентификатор.
 *
 * Слова владельца 05.12 (`B-314`): доход без привязки падает на «Наличные». У старого файла такого
 * счёта может не быть: тогда движок называет его постоянным идентификатором, а на диск счёт попадёт
 * при первой правке профиля.
 */
fun Profile.cashAccountId(): AccountId =
    accounts.firstOrNull { it.kind == Account.Kind.CASH && it.id == CASH_ACCOUNT_ID }?.id
        ?: accounts.filter { it.kind == Account.Kind.CASH }.minByOrNull { it.id.v }?.id
        ?: CASH_ACCOUNT_ID

/**
 * Профиль со счётом «Наличные». Слова владельца 04.12: «Без счёта» больше нет, вместо него
 * счёт «Наличные», который создаётся автоматически и не может быть удалён.
 *
 * Нулевой остаток денег не меняет, прошлое не пересчитывается. Старый файл без такого счёта
 * получает его в памяти, а на диск он попадёт при первой же правке профиля.
 */
/**
 * Новая точка начала по месяцу и году (решение владельца 17.12, `B-593`): расчёт начинается
 * с 1 числа выбранного месяца. Если месяц и год совпадают с текущим началом, дата не меняется:
 * у существующих профилей остаётся их день, например 24.03.2025.
 *
 * Если новая точка раньше прежней, деньги на новую дату неизвестны и равны нулю (прежнее правило:
 * первый остаток даст сверка). Если позже, остатки и деньги на начало сохраняются.
 */
/**
 * Смена месяца не удаляет снимки. В старом файле могут одновременно лежать общий
 * итог и подробные части. Детализация важнее, итог не дублирует те же дни.
 */
@Suppress("UNUSED_PARAMETER")
fun Profile.cleanClosedParts(today: Date): Profile {
    val kept = closedParts.filter { it.start >= startDate && it.end >= it.start && it.start.ym == it.end.ym }
        .groupBy { it.start.ym }.flatMap { (ym, parts) ->
            val from = maxOf(startDate, ym.first)
            val detail = parts.filterNot { it.start == from && it.end == ym.last }
            detail.ifEmpty { parts }.associateBy { it.start }.values
        }.sortedBy { it.start }
    return if (kept == closedParts) this else copy(closedParts = kept)
}

fun Profile.withStartMonth(ym: YearMonth): Profile {
    if (ym == startDate.ym) return this
    val target = ym.first
    val fixedJobs = jobs.map { it.salaryFromHire() }
    val opened = accounts.map { if (it.openedOn == null) it.copy(openedOn = startDate) else it }
    val base = copy(jobs = fixedJobs, accounts = opened)
    return if (target < startDate) {
        base.copy(
            startDate = target,
            startMoney = Kop(0),
            accounts = base.accounts.map { it.copy(balance = Kop(0), debt = Kop(0)) },
        )
    } else {
        base.copy(startDate = target)
    }
}

/** Дописать изменение параметров счёта с даты: повтор на ту же дату заменяет запись. */
fun Account.withAccountChange(change: AccountChange): Account =
    copy(changes = (changes.filterNot { it.from == change.from } + change).sortedBy { it.from })

/** Дописать изменение параметров дохода с даты: повтор на ту же дату заменяет запись. */
fun IncomeSource.withIncomeChange(change: IncomeChange): IncomeSource =
    copy(changes = (changes.filterNot { it.from == change.from } + change).sortedBy { it.from })

/** Дописать изменение прочих параметров кредита с даты: повтор на ту же дату заменяет запись. */
fun Loan.withLoanChange(change: LoanChange): Loan =
    copy(changes = (changes.filterNot { it.from == change.from } + change).sortedBy { it.from })

/** Дописать изменение условий карты с даты: повтор на ту же дату заменяет запись. */
fun CardTerms.withCardChange(change: CardChange): CardTerms =
    copy(changes = (changes.filterNot { it.from == change.from } + change).sortedBy { it.from })

fun Profile.withCashAccount(): Profile {
    if (accounts.any { it.kind == Account.Kind.CASH }) return this
    return copy(
        accounts = accounts + Account(
            id = CASH_ACCOUNT_ID,
            name = "Наличные",
            kind = Account.Kind.CASH,
            balance = Kop(0),
        ),
    )
}

/**
 * Сумма на цели, которая на самом деле была досрочкой, возвращается в досрочку.
 *
 * До 12.12 загрузка подставляла `goalsBudget` из досрочки (`prepay`). Сумма записывалась в профиль
 * при следующем сохранении, и стратегия целей уводила её в подушку с текущего месяца, хотя досрочка
 * задана с [Profile.prepayFrom]. Слова владельца 12.12: 30 000 начинают отдаваться в феврале 2027
 * и сначала кредитам. Если сумма равна досрочке и месяц её начала не задан, это след автоподстановки:
 * `goalsBudget` убирается, и деньги снова идут досрочкой. Всё остальное остаётся как есть.
 *
 * Осознанное закрепление не трогается: «Закрепить сумму» пишет [Profile.allocSide] = [AllocSide.GOALS].
 * Старая автоподстановка такого признака не ставила, поэтому именно он отличает решение человека
 * от следа прошлой сборки (`B-461`). Без него сумма на цели, совпавшая с досрочкой (или ноль при
 * досрочке ноль), пропадала бы после каждой перезагрузки профиля.
 */
fun Profile.prepayNotGoal(): Profile {
    if (allocSide == AllocSide.GOALS) return this
    if (goalsFrom != null) return this
    if (goalsBudget == null || goalsBudget != prepay) return this
    return copy(goalsBudget = null)
}

/**
 * История курсов с новыми записями: запись на ту же дату и валюту заменяет прежнюю, а не добавляет
 * вторую (это исправление, а не вторая история). Порядок тот же, что на экране валют: по дате и коду.
 *
 * Так сверка кладёт курс, введённый в строке валютного счёта, в историю на дату сверки
 * (решение владельца 12.12, `B-463`): запись одна на день и валюту, повтор затирает прежнюю.
 */
fun Profile.withRates(fresh: List<Rate>): Profile {
    if (fresh.isEmpty()) return this
    val replaced = fresh.map { Currencies.code(it.currency) to it.on }.toSet()
    val kept = rates.filterNot { Currencies.code(it.currency) to it.on in replaced }
    return copy(rates = (kept + fresh).sortedWith(compareBy({ it.on }, { it.currency })))
}

/**
 * Карты, у которых «свои деньги» совпали со свободным лимитом. Это может быть ошибка ввода
 * (человек записал доступный остаток как переплату), а может быть настоящая переплата.
 * Поэтому список только для показа: решение принимает человек, а не загрузка файла.
 */
fun Profile.cardOwnSuspects(): List<AccountId> = if (demo) {
    emptyList()
} else {
    accounts.filter { a ->
        a.kind == Account.Kind.CREDIT_CARD && a.balance.v > 0L &&
            (
                // Переплата больше лимита: человек мог записать в это поле остаток другой карты.
                (a.limit.v > 0L && a.balance.v > a.limit.v) ||
                    // Свои деньги совпали со свободным лимитом: похоже на доступный остаток.
                    (a.debt.v > 0L && a.balance.v == a.limit.v - a.debt.v)
                )
    }.map { it.id }
}

/**
 * Подтверждённое исправление: свои деньги карты [id] обнуляются, на дату [on] появляется новое
 * наблюдение с нулём. Старые наблюдения не переписываются: история сверок остаётся как была.
 * Деньги на начало уменьшаются на ту же сумму, только если они были суммой остатков счетов.
 */
/**
 * Правка счёта вместе с фактом остатка (решение владельца 11.12).
 *
 * Если человек изменил остаток или долг, на дату правки появляется наблюдение: иначе правка
 * в «Данных» не попадала бы в «Свои деньги», которые теперь считаются по последним остаткам
 * (`B-440`). Переименование и смена цвета наблюдения не создают: денег они не меняют.
 * Старые наблюдения не переписываются, новое добавляется.
 */
fun Profile.withAccountAndFact(account: Account, on: Date, newId: () -> ObservationId): Profile {
    val old = accounts.firstOrNull { it.id == account.id }
    val nextAccounts = if (old == null) {
        accounts + account
    } else {
        accounts.map { if (it.id == account.id) account else it }
    }
    val changed = if (old == null) {
        account.balance.v != 0L || account.debt.v != 0L
    } else {
        old.balance != account.balance || old.debt != account.debt
    }
    if (!changed) return copy(accounts = nextAccounts)
    val nextObservations = observations + Observation(
        id = newId(),
        account = account.id,
        date = on,
        balance = account.balance,
        debt = account.debt,
        recordedAt = on,
    )
    return copy(accounts = nextAccounts, observations = nextObservations)
}

fun Profile.withCardOwnZero(id: AccountId, on: Date, observationId: ObservationId): Profile {
    val card = accounts.firstOrNull { it.id == id && it.kind == Account.Kind.CREDIT_CARD } ?: return this
    if (card.balance.v == 0L) return this
    val sum = card.balance
    val nextAccounts = accounts.map { if (it.id == id) it.copy(balance = Kop(0)) else it }
    val nextObservations = observations + Observation(
        id = observationId,
        account = id,
        date = on,
        balance = Kop(0),
        debt = card.debt,
        recordedAt = on,
    )
    val nextStart = if (startMoney.v == accounts.sumOf { it.balance.v }) {
        Kop(startMoney.v - sum.v)
    } else {
        startMoney
    }
    return copy(accounts = nextAccounts, observations = nextObservations, startMoney = nextStart)
}

/**
 * Вид главного экрана. Вид один: карточка с двумя равными блоками (решение владельца 22.11).
 *
 * Второй вид, «Полоса», убран решением владельца 29.11 (`B-125`): переключатель в настройках
 * и сам экран удалены. В файле вид пишется только `CARD`. Вид это только показ: денег он
 * не считает и в расчёт плана не входит.
 */
@Serializable
enum class MoneyViewKind {
    /** Карточка: два равных блока «месяц» и «период» и полоса дней. Единственный вид. */
    CARD,
}

/**
 * Тема оформления (решение владельца 28.11, `B-45`): тёмная, светлая или как в системе.
 *
 * Владелец выбрал вариант Б: светлая тема появляется, а вместе с ней выбор «как в системе».
 * Так же было в первой версии продукта (`ref/old-app-src`, файл модели, строка 472:
 * «0 - как в системе, 1 - светлая, 2 - тёмная») и так человек привык.
 *
 * По умолчанию тёмная: так решил владелец 29.11 (`B-142`), чтобы вид старого файла не менялся
 * сам от настройки телефона: обновление не должно перекрашивать приложение без выбора человека.
 * Человек, у которого телефон в тёмной теме, не видит никакой перемены, а светлую или «как в системе»
 * он выбирает сам в настройках или в мастере. Тема это только вид: она не входит в расчёт
 * и не меняет ни одного числа плана (держит `DemoProfileTest.themeDoesNotChangeOwnerBook`).
 */
@Serializable
enum class ThemeKind {
    /** Как в системе: светлая при светлой настройке телефона, тёмная при тёмной. */
    SYSTEM,

    /** Светлая всегда, даже если телефон в тёмной теме. */
    LIGHT,

    /** Тёмная всегда. */
    DARK,
}

/**
 * Налоговый вычет по ипотеке (решение владельца 28.11, `B-41`).
 *
 * Владелец: «считать вычет», деньги приходят «раз в год в выбранном месяце, как возврат за прошлый
 * год». Возврат это 13 процентов от процентов, уплаченных по ипотеке за год, не больше 390 000 ₽
 * за всё время и не больше НДФЛ, удержанного за тот год: правило старое, из первой версии
 * (`ref/old-app-src/.../IncomeScreens.kt:105`).
 *
 * По умолчанию вычет не считается: старый файл читается без единой правки, и книга владельца
 * остаётся прежней до его решения. Месяц по умолчанию май: в первой версии возврат приходил 15 мая.
 */
@Serializable
data class MortgageDeduction(
    val enabled: Boolean = false,
    /** Месяц, в котором приходит возврат за прошлый год: от 1 до 12. */
    val month: Int = MAY,
    /**
     * Сколько вычета человек уже получил раньше: предел 390 000 ₽ общий за всё время, а не годовой.
     * Ноль значит «до этого приложения вычет не получали».
     */
    val used: Kop = Kop(0),
    /**
     * Счёт, на который приходит возврат налога (решение владельца 29.11, `B-103`). null значит
     * «счёт не указан»: возврат идёт в общую сумму, как и любой другой доход без счёта (`B-115`).
     */
    val account: AccountId? = null,
) {
    init {
        require(month in 1..12) { "месяц вычета - от 1 до 12, а не $month" }
        require(used.v >= 0L) { "уже полученный вычет не отрицательный: ${used.v}" }
    }

    companion object {
        /** Май: в первой версии возврат стоял 15 мая, и решение владельца оставило выбор месяца. */
        const val MAY = 5
    }
}

/**
 * Дни месяца, с которых может начинаться новый период: от 2 до 28.
 *
 * Первое число границей не бывает: месяц и так начинается с него. Двадцать восьмое есть в любом
 * месяце, поэтому граница не перескакивает на чужой день. Повторы и единица отбрасываются.
 */
fun periodDaysOf(days: List<Int>): List<Int> =
    days.filter { it in Profile.FIRST_PERIOD_DAY..Profile.LAST_PERIOD_DAY }.distinct().sorted()

// ---------------------------------------------------------------------------------------------
// Вложения: инструменты и портфели (макеты 3.24-3.27)
// ---------------------------------------------------------------------------------------------

/**
 * Вид инструмента: где лежат деньги и можно ли потерять их целиком.
 *
 * [canLoseAll] это свойство вида, а не оценка: банковский вклад застрахован, а рынок, крипта и опцион
 * могут обнулиться. Оценку конкретного инструмента человек вводит сам, она лежит в
 * [InvestmentTool.lossChanceBp].
 */
@Serializable
enum class InvestmentKind(val label: String, val canLoseAll: Boolean) {
    /** Банк: вклад или накопительный счёт. Доходность задана договором, потерять всё нельзя. */
    BANK("Банк", canLoseAll = false),

    /** Рынок: акции, фонды, облигации. Цена падает и восстанавливается годами. */
    MARKET("Рынок", canLoseAll = true),

    /** Крипта: цена ходит широко, монета может обнулиться. */
    CRYPTO("Крипта", canLoseAll = true),

    /** Опцион: к своему сроку может стоить ноль. */
    OPTION("Опцион", canLoseAll = true),
}

/**
 * Инструмент вложения: то, во что человек вкладывает деньги.
 *
 * Доходность здесь не обещание приложения, а числа человека: он их вводит сам, и приложение
 * не подставляет типичные значения вместо него.
 *
 * [normalBp] бывает null: у крипты и опциона базовую доходность человек может не задавать, и выдумывать
 * её нельзя. Тогда базовый исход портфеля не считается, а пессимистичный и оптимистичный считаются.
 */
@Serializable
data class InvestmentTool(
    val id: ToolId,
    val name: String,
    val kind: InvestmentKind = InvestmentKind.BANK,
    /** Валюта инструмента; доходность задаётся по ней, а не по рублю. */
    val currency: String = "RUB",
    /** Базовая доходность за год; null значит «человек не задал». */
    val normalBp: YieldBp? = null,
    /** Пессимистичный год: столько инструмент приносит или теряет в плохой год. */
    val worstBp: YieldBp = YieldBp(0),
    /** Оптимистичный год. */
    val bestBp: YieldBp = YieldBp(0),
    /** Оценка человека, какая доля вложенного может обнулиться. */
    val lossChanceBp: Bp = Bp(0),
    /** Заметка для себя: срок, как продать, оговорки. */
    val note: String = "",
    /**
     * Счёт, на котором лежат эти деньги (решение владельца 09.12, `B-406`). null значит «вложение
     * без счёта»: это расчёт доходности, а не деньги.
     *
     * Сумма [amount] это часть денег счёта, а не второй котёл: капитал и свободные деньги считают
     * счёт один раз. На одном счёте может лежать сколько угодно вложений, их суммы складываются.
     */
    val account: AccountId? = null,
    /**
     * Сколько денег вложено, в валюте счёта. Ноль значит «сумма не задана»: вложение тогда только
     * расчёт доходности. Больше остатка счёта быть может: остаток мог быть не сверен, и это
     * показывается словами, а не запрещается.
     *
     * Когда задана позиция ([quantityMilli] и [price]), сумма считается из неё и это поле не читается.
     */
    val amount: Kop = Kop(0),
    /**
     * Количество единиц в тысячных долях: 10 акций это 10 000, 0,015 биткоина это 15.
     * Ноль значит «позиции нет»: тогда стоимость это [amount]. Целое число, чтобы копейка
     * не терялась на дробях (FIN-MONEY).
     */
    val quantityMilli: Long = 0,
    /** Цена покупки за единицу в валюте счёта; null значит «не задана», и прибыль не считается. */
    val buyPrice: Kop? = null,
    /** Текущая цена за единицу в валюте счёта: вводит человек, сети в приложении нет. */
    val price: Kop? = null,
    /** Дата текущей цены: по ней видно, насколько число свежее. */
    val priceOn: Date? = null,
) {
    init {
        require(currency.isNotBlank()) { "у инструмента нет валюты" }
        require(lossChanceBp.v in 0..10_000) { "шанс потери от нуля до ста процентов: ${lossChanceBp.v}" }
        require(worstBp.v <= bestBp.v) { "пессимистичный год не может быть лучше оптимистичного: ${worstBp.v} > ${bestBp.v}" }
        require(amount.v >= 0L) { "сумма вложения не бывает отрицательной: ${amount.v}" }
        require(quantityMilli >= 0L) { "количество не бывает отрицательным: $quantityMilli" }
        require(price == null || price.v >= 0L) { "цена не бывает отрицательной" }
        require(buyPrice == null || buyPrice.v >= 0L) { "цена покупки не бывает отрицательной" }
    }

    /** Позиция задана: есть количество и текущая цена. Только тогда стоимость считается из них. */
    val hasPosition: Boolean get() = quantityMilli > 0L && price != null

    /**
     * Стоимость вложения в валюте счёта: количество на текущую цену, а без позиции сумма руками.
     * Это то, что лежит в деньгах счёта сейчас.
     */
    val value: Kop get() = if (hasPosition) positionValue(quantityMilli, price!!) else amount

    companion object {
        /**
         * Стоимость позиции: количество в тысячных долях на цену (`B-485`).
         *
         * Одна формула на модель и лист: раньше лист считал её своей строкой, и правка модели
         * не доходила до экрана.
         */
        fun positionValue(quantityMilli: Long, price: Kop): Kop =
            Kop(com.wolfpaw.consigliere.core.divRound(quantityMilli * price.v, 1000))
    }

    /** Вложено при покупке: количество на цену покупки, а без позиции та же сумма. */
    val cost: Kop get() = if (quantityMilli > 0L && buyPrice != null) {
        Kop(com.wolfpaw.consigliere.core.divRound(quantityMilli * buyPrice!!.v, 1000))
    } else {
        value
    }

    /**
     * Прибыль или убыток от переоценки: стоимость минус вложенное при покупке.
     * null значит «не считается»: нет количества, цены покупки или текущей цены.
     * В деньги и капитал прибыль не входит: это факт сделки, а не деньги на счёте.
     */
    val profit: Kop? get() = if (quantityMilli > 0L && buyPrice != null && price != null) {
        // Стоимость и вложенное уже округлены до копейки. Прибыль это их разность: отдельное
        // округление разности теряло копейку (0,125 BTC по 65 000,04 при покупке 65 000,01 давало 0).
        Kop(value.v - cost.v)
    } else {
        null
    }
}

/** Доля инструмента в портфеле: проценты от суммы портфеля. */
@Serializable
data class ToolShare(val tool: ToolId, val shareBp: Bp) {
    init { require(shareBp.v in 1..10_000) { "доля инструмента от 0,01 до 100 процентов: ${shareBp.v}" } }
}

/**
 * Портфель: сумма и доли инструментов. Доли в сумме дают ровно сто процентов, и это проверяется
 * при сохранении: портфель с суммой долей 90 процентов считал бы не те деньги.
 *
 * [inflationBp] это ожидание человека, а не данные приложения: на неё уменьшается базовый исход.
 */
@Serializable
data class Portfolio(
    val id: PortfolioId,
    val name: String,
    val amount: Kop,
    val shares: List<ToolShare>,
    val inflationBp: Bp = Bp(0),
    /** Дата, на которую заданы сумма и доли. */
    val from: Date,
    /**
     * Счета, на которых лежат деньги портфеля (решение владельца 01.12, `B-211`): портфель собирается
     * из нескольких накопительных и брокерских счетов, а не из одного.
     *
     * Пустой список значит «портфель это расчёт без денег». Сам портфель в капитал не входит:
     * деньги лежат на счетах, а капитал считает счета. Иначе одна и та же сумма посчиталась бы дважды.
     * Счета проверяет [portfolioAccountsProblem] при сохранении.
     */
    val accounts: List<AccountId> = emptyList(),
) {
    init {
        require(amount.v >= 0L) { "сумма портфеля не бывает отрицательной: ${amount.v}" }
        require(inflationBp.v in 0..10_000) { "инфляция от нуля до ста процентов: ${inflationBp.v}" }
        val problem = portfolioSharesProblem(shares)
        require(problem == null) { problem.orEmpty() }
    }
}

/**
 * Что не так с составом портфеля; null значит можно сохранять.
 *
 * Сумма долей ровно сто процентов: иначе часть денег не учтена или учтена дважды. Один инструмент
 * входит в состав один раз: две строки одного инструмента это ошибка ввода, а не две доли.
 */
fun portfolioSharesProblem(shares: List<ToolShare>): String? = when {
    shares.isEmpty() -> "В составе нет ни одного инструмента."
    shares.map { it.tool }.distinct().size != shares.size -> "Один и тот же инструмент указан дважды."
    shares.sumOf { it.shareBp.v } != 10_000 -> "Сумма долей должна быть ровно 100 процентов."
    else -> null
}

/**
 * Что не так со счётом портфеля; null значит можно сохранять.
 *
 * Копить можно на любом счёте, не только на брокерском: вклад, обычный счёт, копилка. Важно лишь,
 * что деньги лежат именно там, иначе портфель стал бы вторым котлом рядом с обычными деньгами.
 * Счёт не выбран это не ошибка: портфель остаётся расчётом исходов без денег.
 */
fun portfolioAccountsProblem(picked: List<AccountId>, accounts: List<Account>): String? {
    if (picked.isEmpty()) return null
    if (picked.size != picked.toSet().size) return "Один и тот же счёт выбран дважды."
    if (picked.size > 8) return "Счетов больше восьми: оставьте те, где действительно лежат эти деньги."
    picked.forEach { id ->
        if (accounts.none { it.id == id }) {
            return "Выбранного счёта нет в списке: выберите счета, где лежат эти деньги."
        }
    }
    // Копить можно где угодно: на копилке, вкладе, обычном счёте, у брокера. Вид счёта не ограничивает,
    // важно только, что счета существуют и деньги лежат на них, а не в двух местах сразу.
    return null
}

/** Профиль: всё, что нужно для расчёта. */
@Serializable
data class Profile(
    val demo: Boolean = false,
    /** Точка отсчёта: с какого дня считаем. Любая дата, в том числе в прошлом. */
    val startDate: Date,
    /**
     * Деньги на начало: сумма своих счетов и наличных. Накопления не входят, долг карты не вычитается:
     * его гасят платежи, которые стоят в обязательствах (FIN-MONEY-AGGREGATE).
     */
    val startMoney: Kop = rub(0),
    val accounts: List<Account> = emptyList(),
    /** Наблюдения остатков: факты, которые никогда не пересчитываются. */
    val observations: List<Observation> = emptyList(),
    val jobs: List<Job> = emptyList(),
    val bills: List<Bill> = emptyList(),
    val loans: List<Loan> = emptyList(),
    val goals: List<Goal> = emptyList(),
    val ops: List<Op> = emptyList(),
    val postingMarks: List<PostingMark> = emptyList(),
    /** Порядок операций в один день (схема 79). Пусто значит обычный порядок расчёта. */
    val dayOrders: List<DayOrder> = emptyList(),
    /** Ежемесячная досрочка. */
    val prepay: Kop = Kop(0),
    /** Факты по плановым строкам: реальные суммы вместо расчётных. */
    val facts: List<Fact> = emptyList(),
    /** Факты расчётных листков: строки начислений, НДФЛ и выплаты месяца (`B-680`). */
    val payslipFacts: List<PayslipFact> = emptyList(),
    /** Удержания из выплат: алименты, исполнительные листы, взносы. */
    val withholdings: List<Withholding> = emptyList(),
    /** Доходы сверх работы: подработка, аренда, пособие. */
    val incomes: List<IncomeSource> = emptyList(),
    /**
     * Пенсии: отдельная сущность со своим видом и индексациями (4.16). НДФЛ с пенсии не удерживается,
     * поэтому налога у неё нет, и видом дохода она не заводится.
     */
    val pensions: List<Pension> = emptyList(),
    /** Категории трат: пусто значит «по умолчанию» (каталог в приложении). */
    val categories: List<ProfileCategory> = emptyList(),
    /** Серии повторов: версии условий трат, доходов и переводов по расписанию. */
    val seriesVersions: List<SeriesVersion> = emptyList(),
    /** Исключения по отдельным вхождениям серий: пропуск и перенос со своей суммой. */
    val seriesExceptions: List<SeriesException> = emptyList(),
    /** Правки календаря: свои рабочие и нерабочие дни. */
    val calendarEdits: List<CalendarEdit> = emptyList(),
    /** Закрытые части месяцев: их лимит заморожен, факты остаются живыми. */
    val closedParts: List<ClosedPart> = emptyList(),
    /** Журнал изменений главного числа: последние записи, новые в конце (B-609). */
    val mainChanges: List<MainChange> = emptyList(),
    /** Разовые операции: крупные траты, досрочки, погашения карт, разовые доходы. */
    val oneOffs: List<OneOff> = emptyList(),
    /** Что уменьшать при нехватке: жизнь или досрочку (FIN-SHORTAGE). */
    val shortagePolicy: ShortagePolicy = ShortagePolicy.CUT_LIFE,
    /**
     * История желаемого уровня жизни: по возрастанию даты. Пустой список значит «уровень по ёмкости»,
     * как раньше. Действующий уровень месяца это последняя запись с датой не позже последнего дня месяца;
     * движок берёт его как есть и не поднимает из-за роста ёмкости (FIN-LEVEL).
     */
    val levelTerms: List<LevelTerm> = emptyList(),
    /**
     * Выравнивать ли деньги по месяцам (решение владельца 20.12, `B-677`).
     *
     * null значит «выбор ещё не сделан»: старые файлы и учебный профиль считаются по-прежнему,
     * без пересчёта прошлых чисел. true включает ровную жизнь с учётом сверки: с текущего месяца,
     * а если в нём уже была сверка, со следующего, сумма на жизнь одна и та же, пока её выдерживает
     * запас. false отключает выравнивание:
     * свободные траты месяца равны всему, что в нём осталось после обязательных платежей.
     * Схема файла 65.
     */
    val alignMoney: Boolean? = null,
    /**
     * История выбора выравнивания с месяца (`B-681`), по возрастанию даты. Если пуста, работает
     * только [alignMoney]: его граница закрепляется за месяцем после последней сверки (или за
     * началом плана), а не за сегодняшней датой. Схема файла 67.
     */
    val alignTerms: List<AlignTerm> = emptyList(),
    /** История минимального остатка на жизнь: записи «с даты сумма». Пусто значит «не задан» (B-614). */
    val minFreeTerms: List<MinFreeTerm> = emptyList(),
    /**
     * Что фиксировано при делении денег: жизнь или досрочка (решение владельца 29.11, `B-117`).
     *
     * null значит «как раньше»: жизнь фиксирована ровно тогда, когда у файла есть хоть одна запись
     * суммы на жизнь. Поэтому файл старой схемы считает по-прежнему, и книга владельца не сдвигается.
     * Схема файла 35.
     */
    val fixedSide: FixedSide? = null,
    /**
     * Свой минимум на жизнь для подушки в копейках (решение владельца 29.11, `B-152`).
     *
     * null или ноль значит «жизнь из плана»: подушка берёт жизнь трёх ближайших месяцев. Заданное
     * число заменяет жизнь плана во всех трёх месяцах: человек сам знает свой минимум, и тогда
     * плавающая жизнь в подушке не гуляет. На доходы, план и прошлое поле не влияет.
     * Схема файла 36.
     */
    val cushionLife: Kop? = null,
    /**
     * Куда девать остаток месяца: в досрочку, в накопления или никуда (FIN-REMAINDER, решение 25.11).
     * По умолчанию ничего: прежнее поведение, и книга владельца остаётся прежней.
     */
    /**
     * Счёт, куда человек хочет складывать накопления (решение владельца 01.12, `B-211`).
     *
     * Пусто значит «по умолчанию»: зарплатная карта, а если её нет, счёт с галочкой накоплений.
     * Правило одно на экран и на расчёт, чтобы подпись в листе и числа не расходились.
     */
    val savingsAccount: AccountId? = null,

    val remainderPolicy: RemainderPolicy = RemainderPolicy.NONE,
    /**
     * Дни месяца, с которых начинается новый период: от 2 до 28, без повторов. Пустой список значит
     * «по датам выплат из работ», как раньше. Заданные дни заменяют даты выплат: иначе убрать выплату
     * из границ было бы нельзя.
     */
    val periodDays: List<Int> = emptyList(),
    /** С этого месяца досрочка идёт; null - с начала плана. */
    val prepayFrom: YearMonth? = null,
    /**
     * Месяцы, где владелец забрал часть суммы на цели в жизнь кнопкой «Взять из досрочки».
     * Схема файла 52. Сумма это разрыв между уровнем жизни и расчётом в этом месяце.
     */
    val goalCuts: List<PrepayCut> = emptyList(),
    /**
     * День месяца, в который идёт регулярная досрочка (решение владельца 28.11, `B-42`).
     * По умолчанию 20: так считалась книга владельца до появления поля, схема файла 26.
     * Свой день у кредита (`Loan.prepayDay`) сильнее этого значения.
     */
    val prepayDay: Int = 20,
    /**
     * Снежный ком: платёж закрытого кредита идёт в досрочку следующего (ответ владельца 05.12).
     * По умолчанию включён: так считалась книга владельца.
     */
    val snowball: Boolean = true,
    /**
     * Куда идёт платёж закрытого кредита при выключенном снежном коме: в накопления (true)
     * или остаётся на счёте (false). Действует только при `snowball = false`.
     */
    val freedToSavings: Boolean = true,
    /**
     * Что уменьшает регулярная досрочка: срок или платёж (решение владельца 28.11, `B-44`).
     * По умолчанию срок: платёж прежний, долг закрывается раньше. Схема файла 26.
     */
    val prepayEffect: PrepayEffect = PrepayEffect.TERM,
    /** Стратегия досрочки: rate, small, free, custom. */
    val strategy: String = "custom",
    /** Свой порядок долгов при стратегии custom: кого гасить первым. */
    val prepayOrder: List<LoanId> = emptyList(),
    /** Порог небольшого перерасхода: доля от денег следующей части. */
    val overspendBp: Bp = Bp(2500),
    /**
     * Учебные подсказки 1.08 и 1.09 прочитаны. Отметка живёт в профиле, а не в памяти экрана:
     * после «Понятно» подсказки не возвращаются.
     */
    val tipsSeen: Boolean = false,
    /** Порядок наборов «Плана» ключами; пусто значит обычный: все, на жизнь, кредиты, накопления, капитал, доходы. */
    val planOrder: List<String> = emptyList(),
    /** Скрытые столбцы таблицы плана ключами. Ключи столбцов уникальны, поэтому список общий для наборов. */
    val planHidden: List<String> = emptyList(),
    /**
     * Поля набора плана: какие столбцы и в каком порядке человек видит (решение владельца 02.12,
     * пункт 9, ответ «А»). Ключ это набор («all», «life»), значение это ключи столбцов по порядку.
     * Пустая карта значит «как задумано»: весь набор в своём порядке. Столбец «Месяц» есть всегда:
     * без него строку не узнать.
     */
    val planFields: Map<String, List<String>> = emptyMap(),
    /**
     * Блоки «Целей»: поле старых файлов до схемы 59, читается для совместимости.
     * Схема 59 хранит активные цели списком [goalOrder] и это поле не использует.
     */
    val goalBlocks: List<GoalBlock>? = null,
    /**
     * Активные цели в порядке ленты раздела «Цели» (схема 59, решение владельца 16.12).
     *
     * Ключи: `queue:<id>`, `goal:<id>`, `card:<id>`, `cushion` и `savings`. В списке только цели,
     * добавленные в ленту. Неактивная цель не тратит сумму на цели. Пусто значит «в ленте целей нет».
     */
    val goalOrder: List<String> = emptyList(),
    /**
     * Порядок отображения списков в «Данных» (схема 61, слова владельца 17.12, `B-585`).
     *
     * Ключ это название списка ([DisplayList]), значение это номера записей по порядку.
     * Пустая карта или отсутствие ключа значит «как записано в профиле». Это только вид:
     * расчёт, план, прошлое и очередь досрочки от порядка списка не зависят.
     */
    val displayOrder: Map<String, List<String>> = emptyMap(),
    /** Очереди кредитов: каждая это ступень цели со своим именем и порядком кредитов. */
    val loanQueues: List<LoanQueue> = emptyList(),
    /** С какого месяца действует стратегия целей; null значит «с начала плана». */
    val goalsFrom: YearMonth? = null,
    /**
     * Сумма на цели в месяц. null значит «свободные минус жизнь».
     *
     * Числа плана от поля не меняются: дорога целей это прогноз поверх плана. Своя сумма
     * нужна, чтобы на жизнь не уходил остаток и чтобы ступени шли одна за другой.
     */
    val goalsBudget: Kop? = null,
    val journalTargets: List<JournalTarget> = emptyList(),
    /** Что закреплено: сумма на цели или жизнь. null значит прежнюю настройку `fixedSide`. */
    val allocSide: AllocSide? = null,
    /** Прирост суммы на цели: нет, освободившиеся платежи, после закрытия кредита. */
    val growth: GoalGrowth = GoalGrowth.NONE,
    /** Сколько месяцев покрывает подушка (ответ владельца 05.12, `B-337`). По умолчанию три. */
    val cushionMonths: Int = CUSHION_MONTHS_DEFAULT,
    /**
     * Своя итоговая сумма подушки. Заменяет расчёт по сроку, включается галочкой на экране.
     * null и ноль значат «по расчёту»: так читаются файлы без поля.
     */
    val cushionOwn: Kop? = null,
    /** Режим накоплений: знаю сумму или знаю дату (ответ владельца 05.12, `B-345`). */
    val savingsMode: SavingsMode = SavingsMode.SUM,
    /** Желаемая сумма накоплений в сегодняшних деньгах. null значит «не задана». */
    val savingsTarget: Kop? = null,
    /** Месяц цели накоплений в режиме «знаю дату». null значит «не задан». */
    val savingsUntil: YearMonth? = null,
    /** График набора развёрнут; состояние одно на все наборы и запоминается. */
    val planChartOpen: Boolean = true,
    /**
     * Блок сумм на главном развёрнут: три суммы вместо одной строки. Решение владельца 03.12:
     * «сделай разворачиваемый блок с памятью (свернут/развернут)». По умолчанию свернут, чтобы
     * поля остатков были видны без прокрутки. Схема файла 46.
     */
    val metricsOpen: Boolean = false,
    /**
     * Сколько месяцев вперёд показывать в таблице и графике. По умолчанию пять лет: слова владельца
     * 04.12 про настройку плана. Ноль это значение старых файлов, экран читает его как пять лет.
     * Расчёт плана поле не сокращает: движок всё равно считает не меньше двадцати лет.
     */
    val planHorizonMonths: Int = PLAN_HORIZON_DEFAULT_MONTHS,
    /**
     * Вид главного экрана: карточка с двумя равными блоками, решение 22.11. Поле читается ради
     * старых профилей, а пишется всегда `CARD`: второй вид убран решением владельца 29.11 (`B-125`).
     */
    val moneyView: MoneyViewKind = MoneyViewKind.CARD,
    /**
     * Тема оформления: тёмная, светлая или как в системе (решение владельца 28.11, `B-45`).
     * По умолчанию тёмная (решение владельца 29.11, `B-142`): файл без поля открывается тёмным,
     * а светлую или «как в системе» человек выбирает сам. Тема это только вид, числа плана от неё
     * не зависят. Схема файла 32.
     */
    val theme: ThemeKind = ThemeKind.DARK,
    /**
     * Ключевая ставка для налога с процентов: null значит «как зашито в версию» ([KEY_RATE_BP]).
     *
     * Решение владельца 28.11 (`B-35`): значение по умолчанию приходит с обновлением, а ручная правка
     * человека сохраняется и дефолтом не перетирается. Поэтому в файле лежит только то, что человек
     * ввёл сам: обновление меняет [KEY_RATE_BP], и профиль без своего числа начинает считать по новому,
     * а профиль со своим числом остаётся при своём. Схема файла 19.
     */
    val keyRateBp: Bp? = null,
    /**
     * Инфляция в процентах в год для показа целей в сегодняшних деньгах (`B-59`, решение владельца 28.11).
     * null значит «как зашито в версию» ([INFLATION_BP]): значение по умолчанию приходит с обновлением,
     * а ручная правка человека сохраняется и дефолтом не перетирается. Схема файла 30.
     */
    val inflationBp: Bp? = null,
    /**
     * Переключатель инфляции: включён значит суммы целей показываются и в деньгах месяца цели.
     * По умолчанию выключен, поэтому ни одно число плана от обновления не меняется. Схема файла 30.
     */
    val inflationOn: Boolean = false,
    /**
     * История ключевой ставки парами «день, с которого действует» и «ставка»: решение владельца
     * 28.11 (`B-94`). Пустой список значит одну ставку на весь план ([keyRateBp] или ставка версии),
     * поэтому файл старой схемы не меняет ни одного числа. Схема файла 29.
     */
    val keyRates: List<KeyRateTerm> = emptyList(),
    /**
     * Курсы валют, введённые человеком: по возрастанию даты. Курса на дату нет: берётся самый ранний
     * известный, и расчёт помечается приблизительным. Курс рубля здесь не хранится: он всегда один.
     */
    val rates: List<Rate> = emptyList(),
    /**
     * Инструменты вложений (макет 3.24): доходность вводит человек, приложение её не выдумывает.
     * Список не влияет на план месяцев: вложения живут отдельным разделом «Данных».
     */
    val tools: List<InvestmentTool> = emptyList(),
    /** Портфели из инструментов (макеты 3.26-3.27): сумма, доли в процентах и инфляция. */
    val portfolios: List<Portfolio> = emptyList(),
    /**
     * Налоговый вычет по ипотеке: включён ли, в каком месяце приходит и сколько уже вернули раньше.
     * Решение владельца 28.11, `B-41`, схема файла 25. По умолчанию не считается.
     */
    val deduction: MortgageDeduction = MortgageDeduction(),
) {
    /** Месяц точки отсчёта: план строится помесячно, а точка - с точностью до дня. */
    val startMonth: YearMonth get() = startDate.ym

    /**
     * Единственная сумма на цели в месяц. Своя сумма стратегии; у профилей, где стратегия ещё
     * не задана, её заменяет прежняя сумма досрочки. Второго поля в интерфейсе нет.
     */
    val goalMonthly: Kop get() = goalsBudget ?: prepay

    /**
     * Сколько владелец забрал из суммы на цели в этом месяце: действует запись своего месяца
     * и последняя запись раньше него. Ноль значит «не забирал».
     */
    fun goalCutOn(ym: YearMonth): Kop =
        goalCuts.filter { it.ym <= ym }.maxByOrNull { it.ym }?.amount ?: Kop(0)

    /**
     * Забрать из суммы на цели месяца [amount] в жизнь.
     * Повторная запись заменяет прежнюю, ноль убирает месяц из списка.
     */
    fun withGoalCut(ym: YearMonth, amount: Kop): Profile = copy(
        goalCuts = (goalCuts.filterNot { it.ym == ym } +
            if (amount.v > 0L) listOf(PrepayCut(ym, amount)) else emptyList()),
    )

    /** Действующие границы периодов: только дни от 2 до 28, без повторов, по возрастанию. */
    val periodStarts: List<Int> get() = periodDaysOf(periodDays)

    /** История уровня по возрастанию даты. */
    val levelHistory: List<LevelTerm> get() = levelTerms.sortedBy { it.from }

    /**
     * Уровень, действующий в месяце: последняя запись с датой не позже последнего дня месяца.
     * null значит «не задан», и тогда уровень считается по ёмкости.
     */
    fun levelOn(ym: YearMonth): Kop? = levelHistory.lastOrNull { it.from <= ym.last }?.desired

    /** История минимального остатка на жизнь по возрастанию даты. */
    val minFreeHistory: List<MinFreeTerm> get() = minFreeTerms.sortedBy { it.from }

    /** Минимальный остаток, действующий в месяце: последняя запись не позже последнего дня месяца. */
    fun minFreeOn(ym: YearMonth): Kop? = minFreeHistory.lastOrNull { it.from <= ym.last }?.amount

    /** Новая запись минимума с даты: повтор на ту же дату заменяет сумму. */
    fun withMinFree(from: Date, amount: Kop): Profile =
        copy(minFreeTerms = (minFreeHistory.filterNot { it.from == from } + MinFreeTerm(from, amount)).sortedBy { it.from })

    /**
     * Действующий способ деления денег. Файл без выбора живёт по прежнему правилу: жизнь
     * фиксирована, если человек когда-либо записал сумму на жизнь, иначе фиксирована досрочка.
     */
    val fixedSideNow: FixedSide
        get() = fixedSide ?: if (levelTerms.isEmpty()) FixedSide.PREPAY else FixedSide.LIFE

    /** Явный выбор способа. Записанная история жизни не стирается: она снова работает при выборе жизни. */
    fun withFixedSide(side: FixedSide): Profile = copy(fixedSide = side)

    /** Новая запись уровня с даты. Повтор на ту же дату заменяет сумму, а не плодит вторую строку. */
    fun withLevel(from: Date, desired: Kop): Profile =
        copy(levelTerms = (levelHistory.filterNot { it.from == from } + LevelTerm(from, desired)).sortedBy { it.from })

    /** Наблюдения счёта по возрастанию даты. */
    fun observationsOf(a: AccountId): List<Observation> = observations.filter { it.account == a }.sortedWith(observationOrder)

    /** Ключевая ставка расчёта: своё число человека, а без него значение, зашитое в версию. */
    val keyRate: Bp get() = keyRateBp ?: KEY_RATE_BP

    /** Инфляция расчёта: своё число человека, а без него значение, зашитое в версию. */
    val inflation: Bp get() = inflationBp ?: INFLATION_BP

    /**
     * Месяц, в ценах которого вписана сумма цели: своя отметка цели или месяц точки отсчёта.
     * Отдельного правила для старых целей нет: до схемы 30 все суммы были в ценах начала учёта.
     */
    fun goalPricesOn(goal: Goal): YearMonth = goal.pricesOn ?: startMonth

    /**
     * Сколько цель стоит в деньгах своего месяца. Число считает ядро ([goalNeedAt]), экран берёт готовое.
     *
     * Это режим показа, а не правило денег: план откладывает вписанную сумму, а не выросшую.
     * Поэтому переключатель не меняет ни взносов, ни жизни, ни капитала (держит `GoalInflationTest`).
     */
    fun goalNeed(goal: Goal): Kop =
        if (inflationOn) goalNeedAt(goal.target, goalPricesOn(goal), goal.until, inflation) else goal.target

    /** История ключевой ставки по возрастанию дня: записи только дописываются вперёд. */
    val keyRateHistory: List<KeyRateTerm> get() = keyRates.sortedBy { it.from }

    /**
     * Ставка, действующая в день [date]: последняя запись не позже этого дня, а до первой записи
     * базовая [keyRate]. Новая запись вперёд не переписывает прошлое: дни до неё считаются по прежней.
     */
    fun keyRateOn(date: Date): Bp = keyRateHistory.lastOrNull { it.from <= date }?.rateBp ?: keyRate

    /**
     * Ставка, по которой считается необлагаемая сумма года (ст. 214.2 НК): максимальная из ставок,
     * действовавших на 1-е число каждого месяца года. Ставка, введённая с середины месяца, на этот
     * месяц не влияет: на его первое число её ещё не было.
     */
    fun keyRateOfYear(year: Int): Bp =
        Bp((1..12).maxOf { m -> keyRateOn(Date(year, m, 1)).v })

    /** Новая запись ключевой ставки с дня. Повтор на тот же день заменяет число, а не плодит вторую строку. */
    fun withKeyRate(from: Date, rateBp: Bp): Profile =
        copy(keyRates = (keyRateHistory.filterNot { it.from == from } + KeyRateTerm(from, rateBp)).sortedBy { it.from })

    companion object {
        /**
         * Ключевая ставка, зашитая в версию: 16 процентов. Приходит с обновлением и работает, пока
         * человек не ввёл своё число. Необлагаемые проценты за год при ней: 1 000 000 × 16 процентов,
         * то есть 160 000 ₽.
         */
        val KEY_RATE_BP: Bp = Bp(1600)

        /**
         * Инфляция, зашитая в версию: 4 процента в год, ориентир Центрального банка.
         * Приходит с обновлением и работает, пока человек не ввёл своё число.
         */
        val INFLATION_BP: Bp = Bp(400)

        /** Первый день, который бывает границей периода: первое число и так начало месяца. */
        const val FIRST_PERIOD_DAY = 2

        /** Последний день, который бывает границей периода: двадцать восьмое есть в любом месяце. */
        const val LAST_PERIOD_DAY = 28
    }
}

/** Порядок операций в одну дату или при следующих совпадениях. */
@Serializable
data class DayOrder(val from: Date, val repeat: Boolean, val refs: List<String>)
