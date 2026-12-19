package com.wolfpaw.consigliere.core

import com.wolfpaw.consigliere.core.model.Account
import com.wolfpaw.consigliere.core.model.Op
import com.wolfpaw.consigliere.core.model.Rate

/**
 * Валюты и пересчёт в рубли.
 *
 * Приложение работает без сети, поэтому курсы только местные: их вводит человек, они хранятся с историей
 * по датам ([Rate]). Автоматической загрузки курсов нет и не будет: иначе расчёт зависел бы от чужого сервера.
 *
 * Всё считается целыми числами. Рубли и копейки это [Kop], курс это миллионные доли рубля за единицу
 * валюты: 92,5431 рубля за доллар хранится как 92 543 100. `Double` в денежном расчёте запрещён.
 *
 * Суммы счёта в чужой валюте хранятся в её мелких единицах, как копейки у рубля. У йены и воны
 * мелких разрядов нет, поэтому 1 000 йен это 1 000, а не 100 000.
 */

/** Валюта: код, название для человека, знак и число мелких разрядов. */
data class Currency(val code: String, val name: String, val sign: String, val minorDigits: Int)

/** Справочник валют. Незнакомый код не падает: два разряда и знак, равный коду. */
object Currencies {
    /** Рубль: валюта расчёта. Курс рубля всегда один, в списке курсов его нет. */
    val rub = Currency("RUB", "Рубль", "₽", 2)

    /** Известные валюты в порядке справочника: двадцать штук, этого хватает для обычных поездок и доходов. */
    val all: List<Currency> = listOf(
        rub,
        Currency("USD", "Доллар США", "$", 2),
        Currency("EUR", "Евро", "€", 2),
        Currency("GBP", "Фунт стерлингов", "£", 2),
        Currency("CHF", "Швейцарский франк", "₣", 2),
        Currency("CNY", "Китайский юань", "¥", 2),
        // У йены и воны мелких разрядов нет: копеек в них не бывает.
        Currency("JPY", "Японская йена", "¥", 0),
        Currency("KRW", "Южнокорейская вона", "₩", 0),
        Currency("KZT", "Казахстанский тенге", "₸", 2),
        Currency("BYN", "Белорусский рубль", "Br", 2),
        Currency("UAH", "Украинская гривна", "₴", 2),
        Currency("AMD", "Армянский драм", "֏", 2),
        Currency("GEL", "Грузинский лари", "₾", 2),
        Currency("TRY", "Турецкая лира", "₺", 2),
        Currency("AED", "Дирхам ОАЭ", "د.إ", 2),
        Currency("THB", "Тайский бат", "฿", 2),
        Currency("UZS", "Узбекский сум", "сўм", 2),
        Currency("AZN", "Азербайджанский манат", "₼", 2),
        Currency("MDL", "Молдавский лей", "L", 2),
        Currency("RSD", "Сербский динар", "дин", 2),
    )

    private val byCode: Map<String, Currency> = all.associateBy { it.code }

    /** Код без регистра и пробелов: в файле и в расчёте валюта записана одинаково. */
    fun code(raw: String): String = raw.trim().uppercase()

    /** Валюта по коду. Незнакомый код не падает: два мелких разряда и знак, равный коду. */
    fun of(raw: String): Currency {
        val code = code(raw)
        return byCode[code] ?: Currency(code, code, code, 2)
    }

    /** Валюта известна справочнику: по ней можно выбрать счёт и ввести курс. */
    fun known(raw: String): Boolean = code(raw) in byCode
}

/** Рублей за единицу валюты в миллионных долях рубля: доллар по 92,5431 это 92 543 100. */
const val PPM_ONE: Long = 1_000_000L

/**
 * Дата «не задана»: когда сумму без даты всё-таки надо пересчитать. Всё, что человек вводил,
 * позже этого дня, поэтому берётся самый ранний известный курс и расчёт помечается приблизительным.
 */
val NO_RATE_DATE: Date = Date(1970, 1, 1)

/** Десять в степени [n]: в денежном расчёте больше восемнадцати не нужно. */
private fun pow10(n: Int): Long {
    var out = 1L
    repeat(n) { out *= 10L }
    return out
}

/** Делитель пересчёта: мелкие единицы умножаются на курс и делятся на 10 в степени (разряды + 4). */
private fun minorScale(digits: Int): Long = pow10(digits + 4)

/** Модуль без переполнения на Long.MIN_VALUE: денежные суммы до него не доходят, но проверка должна быть честной. */
private fun absOf(x: Long): Long = if (x < 0L) -x else x

/**
 * Произведение помещается в Long с запасом на удвоение внутри [divRound].
 * Переполнение проверяется заранее: мусор вместо суммы недопустим.
 */
private fun fits(a: Long, b: Long): Boolean {
    if (a == 0L || b == 0L) return true
    return absOf(a) <= (Long.MAX_VALUE / 4) / absOf(b)
}

/**
 * Сколько рублей в сумме мелких единиц валюты по курсу [ppm].
 * Возвращает null, если сумма не помещается в Long: ошибка видна вызывающему, а не превращается в мусор.
 */
fun toRub(minor: Long, currency: String, ppm: Long): Kop? {
    require(ppm > 0L) { "курс должен быть положительным: $ppm" }
    val scale = minorScale(Currencies.of(currency).minorDigits)
    if (!fits(minor, ppm)) return null
    return Kop(divRound(minor * ppm, scale))
}

/**
 * Сколько мелких единиц валюты в сумме рублей по курсу [ppm]: обратный пересчёт для показа
 * суммы в валюте счёта. Возвращает null, если сумма не помещается в Long.
 */
fun toMinor(rub: Kop, currency: String, ppm: Long): Long? {
    require(ppm > 0L) { "курс должен быть положительным: $ppm" }
    val scale = minorScale(Currencies.of(currency).minorDigits)
    if (!fits(rub.v, scale)) return null
    return divRound(rub.v * scale, ppm)
}

/**
 * Мелкие единицы валюты в сумме рублей с округлением вниз: списание не превышает названную сумму.
 * Нужно там, где сумма в рублях это предел, а не пожелание: перевод по серии или покрытие нехватки.
 * null значит, что сумма не помещается в Long.
 */
fun toMinorFloor(rub: Kop, currency: String, ppm: Long): Long? {
    require(ppm > 0L) { "курс должен быть положительным: $ppm" }
    val scale = minorScale(Currencies.of(currency).minorDigits)
    if (!fits(rub.v, scale)) return null
    val top = rub.v * scale
    return if (top >= 0L) top / ppm else -((-top + ppm - 1) / ppm)
}

/**
 * Действующий курс валюты на дату.
 *
 * [approx] значит, что курса на эту дату нет и взят самый ранний известный: сумма верна по порядку,
 * но не точна. [missing] значит, что курса нет вовсе: пересчёт идёт один к одному, а человек видит
 * «курс не задан». Ноль вместо суммы в таком случае не подставляется никогда.
 */
data class CurrencyRate(
    val currency: String,
    val ppm: Long = PPM_ONE,
    val approx: Boolean = false,
    val missing: Boolean = false,
) {
    /** Сумма в мелких единицах валюты, переведённая в рубли. null значит, что сумма не помещается в Long. */
    fun toRub(minor: Long): Kop? = if (isRub) Kop(minor) else toRub(minor, currency, ppm)

    /** Сумма в рублях, переведённая обратно в мелкие единицы валюты счёта. null значит, что не помещается. */
    fun toMinor(rub: Kop): Long? = if (isRub) rub.v else toMinor(rub, currency, ppm)

    /** Пересчёт в рубли для расчёта: переполнение упирается в предел Long, а не даёт ноль. */
    fun rub(minor: Long): Kop = toRub(minor) ?: Kop(if (minor < 0L) Long.MIN_VALUE else Long.MAX_VALUE)

    /** Обратный пересчёт для расчёта: переполнение так же упирается в предел Long. */
    fun minor(rub: Kop): Kop = Kop(toMinor(rub) ?: (if (rub.v < 0L) Long.MIN_VALUE else Long.MAX_VALUE))

    /**
     * Обратный пересчёт вниз: сумма в рублях это предел, списание не может быть больше.
     * Переполнение так же упирается в предел Long.
     */
    fun minorFloor(rub: Kop): Kop = Kop(
        toMinorFloor(rub, currency, ppm) ?: (if (rub.v < 0L) Long.MIN_VALUE else Long.MAX_VALUE),
    )

    /** Валюта рубль: пересчёт не нужен, суммы уже в копейках. */
    val isRub: Boolean get() = currency == Currencies.rub.code
}

/**
 * Курс валюты на дату: последний известный не позже этой даты, а если такого нет, то самый ранний
 * известный, и тогда расчёт помечается приблизительным. Курса нет вовсе: один к одному и пометка.
 *
 * История сравнивается по коду без регистра, поэтому `usd` в файле и `USD` в справочнике это одна валюта.
 */
fun rateFor(rates: List<Rate>, currency: String, on: Date): CurrencyRate {
    val code = Currencies.code(currency)
    if (code == Currencies.rub.code) return CurrencyRate(code)
    val history = rates.filter { Currencies.code(it.currency) == code }.sortedBy { it.on }
    val exact = history.lastOrNull { it.on <= on }
    if (exact != null) return CurrencyRate(code, exact.ppm)
    val earliest = history.firstOrNull()
        ?: return CurrencyRate(code, PPM_ONE, approx = true, missing = true)
    return CurrencyRate(code, earliest.ppm, approx = true)
}

/** Количество мелких разрядов у валюты счёта: нужно и для показа, и для разбора суммы. */
fun minorDigitsOf(currency: String): Int = Currencies.of(currency).minorDigits

/** Знак валюты для подписи суммы: «$», «₽», а у незнакомого кода сам код. */
fun signOf(currency: String): String = Currencies.of(currency).sign

/**
 * Сумма в мелких единицах валюты без знака валюты: «1 000,50» у рубля и доллара, «1 000» у йены.
 * Разряды через узкий неразрывный пробел, минус типографский: так же, как рублёвые суммы.
 */
fun fmtMinor(minor: Long, currency: String): String {
    val digits = minorDigitsOf(currency)
    val abs = absOf(minor)
    val scale = pow10(digits)
    val whole = abs / scale
    val tail = abs % scale
    val fraction = if (digits == 0) "" else "," + tail.toString().padStart(digits, '0')
    val grouped = whole.toString().reversed().chunked(3).joinToString("\u202F").reversed()
    return (if (minor < 0L) "−" else "") + grouped + fraction
}

/**
 * Сумма с подписью валюты: «1 000,50 $», «1 000 ¥». У рубля подпись «₽».
 * Между суммой и знаком неразрывный пробел U+00A0: знак не уезжает на новую строку (`B-187`).
 */
fun fmtMoney(minor: Long, currency: String): String = fmtMinor(minor, currency) + "\u00A0" + signOf(currency)

/** Курс словами: «92,5431», «90,00», «0,62». Знаков после запятой не меньше двух и не больше шести. */
fun fmtPpm(ppm: Long): String {
    val whole = ppm / PPM_ONE
    val tail = (ppm % PPM_ONE).toString().padStart(6, '0').trimEnd('0').padEnd(2, '0')
    return "$whole,$tail"
}

/** Потолок курса при вводе: миллион рублей за единицу валюты. Дальше это уже не курс, а опечатка. */
private const val MAX_PPM_WHOLE = 1_000_000L

/**
 * Курс из ввода: «92,5431» это 92 543 100. Знаков после запятой не больше четырёх: мельче копейки
 * курс не различить. Пустой и кривой ввод дают null, а не случайное число.
 */
fun parsePpm(text: String): Long? {
    val trimmed = text.trim()
    // Минус у курса невозможен: отрицательный курс это ошибка ввода, а не тихое отбрасывание знака.
    if ('-' in trimmed || '\u2212' in trimmed) return null
    val cleaned = trimmed.filter { it.isDigit() || it == ',' || it == '.' }
    if (cleaned.none { it.isDigit() }) return null
    val dot = cleaned.indexOfLast { it == ',' || it == '.' }
    val whole = if (dot < 0) cleaned else cleaned.substring(0, dot)
    val tail = if (dot < 0) "" else cleaned.substring(dot + 1)
    if (tail.any { !it.isDigit() }) return null
    if (tail.length > 4) return null
    val w = if (whole.isEmpty()) 0L else whole.toLongOrNull() ?: return null
    if (w > MAX_PPM_WHOLE) return null
    val f = if (tail.isEmpty()) 0L else tail.padEnd(4, '0').toLong()
    // Четыре знака после запятой это десять тысяч долей рубля, а ppm это миллионные доли: множитель сто.
    val ppm = (w * 10_000L + f) * 100L
    return if (ppm > 0L) ppm else null
}

/**
 * Снимок курса для новой записи: у рублёвого счёта ноль («курс не нужен»), у счёта в чужой валюте
 * действующий курс на день записи. Прошлое потом не пересчитывается, даже если курс изменится.
 */
fun rateSnapshot(rates: List<Rate>, currency: String, on: Date): Long {
    val rate = rateFor(rates, currency, on)
    return if (rate.isRub) 0L else rate.ppm
}

/**
 * Рублёвый эквивалент записи по снимку курса: прошлое не пересчитывается сегодняшним курсом.
 * У записи в рублях и у записи без снимка это сама сумма.
 */
fun Op.rubEquivalent(accounts: List<Account>): Kop {
    if (ratePpm <= 0L) return amount
    val account = accounts.firstOrNull { it.id == this.account } ?: return amount
    return toRub(amount.v, account.currency, ratePpm) ?: amount
}

/**
 * Раскладка перевода между счетами: сколько списано в валюте одного счёта, сколько зачислено
 * в валюте другого и какая разница осталась от округления курса.
 */
data class TransferBreakdown(
    val fromCurrency: String,
    /** Списано со счёта-источника, в его мелких единицах. */
    val debited: Kop,
    val toCurrency: String,
    /** Зачислено на счёт-получатель, в его мелких единицах. */
    val credited: Kop,
    /** Курс источника: рублей за единицу в миллионных долях. */
    val ppm: Long,
    /** Рублёвый эквивалент списанного. */
    val rubDebited: Kop,
    /** Рублёвый эквивалент зачисленного по курсу получателя. */
    val rubCredited: Kop,
    /** Разница курса: столько рублей не доехало из-за округления. Ноль или плюс, минуса не бывает. */
    val difference: Kop,
    /** Курс приблизительный: на дату его не было, взят самый ранний известный. */
    val approx: Boolean,
) {
    /** Валюты разные: перевод требует курса и даёт разницу округления. */
    val cross: Boolean get() = fromCurrency != toCurrency
}

/**
 * Перевод между счетами по курсу на дату перевода.
 *
 * Деньги не берутся из воздуха: зачисленная сумма округляется так, чтобы её рублёвый эквивалент
 * не превысил списанный, а разница показывается отдельной строкой «разница курса».
 * null значит, что сумма не помещается в Long или курса нет вовсе.
 */
fun transferBreakdown(from: Account, to: Account, amount: Kop, rates: List<Rate>, on: Date): TransferBreakdown? {
    val fxFrom = rateFor(rates, from.currency, on)
    val fxTo = rateFor(rates, to.currency, on)
    if (fxFrom.currency == fxTo.currency) {
        // Одна валюта: курс не нужен вовсе, зачисляется ровно столько же и разницы не бывает.
        return TransferBreakdown(
            fromCurrency = fxFrom.currency,
            debited = amount,
            toCurrency = fxTo.currency,
            credited = amount,
            ppm = fxFrom.ppm,
            rubDebited = fxFrom.rub(amount.v),
            rubCredited = fxFrom.rub(amount.v),
            difference = Kop(0),
            approx = fxFrom.approx,
        )
    }
    if (fxFrom.missing || fxTo.missing) return null
    val rubDebited = fxFrom.toRub(amount.v) ?: return null
    var credited = fxTo.toMinor(rubDebited) ?: return null
    var rubCredited = fxTo.toRub(credited) ?: return null
    // Округление вверх подарило бы рубли на ровном месте: спускаем на одну мелкую единицу.
    if (rubCredited > rubDebited) {
        credited -= 1L
        rubCredited = fxTo.toRub(credited) ?: return null
    }
    return TransferBreakdown(
        fromCurrency = fxFrom.currency,
        debited = amount,
        toCurrency = fxTo.currency,
        credited = Kop(credited),
        ppm = fxFrom.ppm,
        rubDebited = rubDebited,
        rubCredited = rubCredited,
        difference = rubDebited - rubCredited,
        approx = fxFrom.approx || fxTo.approx,
    )
}
