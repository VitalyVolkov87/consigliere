package com.wolfpaw.consigliere.claude.core

/**
 * Валюта: код ISO 4217 и число знаков минимальной единицы (у рубля 2 — копейки).
 * Не зависит от java.util.Currency и от языка телефона.
 */
data class Currency(val code: String, val minorDigits: Int) {
    init {
        require(code.length == 3 && code.all { it in 'A'..'Z' }) { "Код валюты — три латинские буквы: $code" }
        require(minorDigits in 0..4) { "Знаков после запятой у валюты — от 0 до 4: $minorDigits" }
    }

    companion object {
        val RUB = Currency("RUB", 2)
    }
}

/**
 * Точная сумма в минимальных единицах валюты (для рубля — в копейках).
 * Копейки вводить не обязательно; храним точно. Переполнение — ошибка, а не обрезание.
 * Разные валюты без явного курса не складываются.
 */
data class Money(val minor: Long, val currency: Currency = Currency.RUB) : Comparable<Money> {

    operator fun plus(other: Money): Money = Money(addExact(minor, same(other).minor), currency)

    operator fun minus(other: Money): Money = Money(subtractExact(minor, same(other).minor), currency)

    operator fun unaryMinus(): Money = Money(negateExact(minor), currency)

    override fun compareTo(other: Money): Int = minor.compareTo(same(other).minor)

    val isZero: Boolean get() = minor == 0L
    val isNegative: Boolean get() = minor < 0L

    /** Десятичная запись без разделителей разрядов: «1234.50», «-0.01», для валюты без копеек — «1234». */
    fun toPlainString(): String {
        val digits = currency.minorDigits
        if (digits == 0) return minor.toString()
        val abs = minor.toString().removePrefix("-").padStart(digits + 1, '0')
        val sign = if (minor < 0) "-" else ""
        return sign + abs.dropLast(digits) + "." + abs.takeLast(digits)
    }

    private fun same(other: Money): Money {
        require(other.currency == currency) { "Разные валюты: ${currency.code} и ${other.currency.code}" }
        return other
    }

    companion object {
        fun zero(currency: Currency = Currency.RUB) = Money(0, currency)

        /** Целые единицы валюты: rubles(1500) — 1 500 ₽. */
        fun rubles(units: Long): Money = Money(multiplyExact(units, 100), Currency.RUB)

        /**
         * Разбор суммы, как её вводит человек: «1 234,50», «1234.5», «-300», «+15».
         * Пробелы (и неразрывные) между разрядами допустимы. Больше знаков после запятой, чем у валюты, — ошибка.
         */
        fun parse(text: String, currency: Currency = Currency.RUB): Money {
            val t = text.filterNot { it == ' ' || it == ' ' || it == ' ' }.replace(',', '.')
            require(t.isNotEmpty()) { "Пустая сумма" }
            val negative = t.startsWith('-')
            val body = t.removePrefix("-").removePrefix("+")
            val parts = body.split('.')
            require(parts.size <= 2 && parts[0].isNotEmpty() && parts.all { p -> p.all { it in '0'..'9' } }) {
                "Не сумма: $text"
            }
            val fraction = parts.getOrElse(1) { "" }
            require(fraction.length <= currency.minorDigits) {
                "У ${currency.code} не больше ${currency.minorDigits} знаков после запятой: $text"
            }
            var value = 0L
            for (ch in parts[0] + fraction.padEnd(currency.minorDigits, '0')) {
                value = addExact(multiplyExact(value, 10), (ch - '0').toLong())
            }
            return Money(if (negative) negateExact(value) else value, currency)
        }
    }
}

internal fun addExact(a: Long, b: Long): Long {
    val r = a + b
    if (((a xor r) and (b xor r)) < 0) throw ArithmeticException("Переполнение суммы")
    return r
}

internal fun subtractExact(a: Long, b: Long): Long {
    val r = a - b
    if (((a xor b) and (a xor r)) < 0) throw ArithmeticException("Переполнение разности")
    return r
}

internal fun negateExact(a: Long): Long {
    if (a == Long.MIN_VALUE) throw ArithmeticException("Переполнение")
    return -a
}

internal fun multiplyExact(a: Long, b: Long): Long {
    if (a == 0L || b == 0L) return 0L
    val r = a * b
    if (r / b != a || (a == -1L && b == Long.MIN_VALUE) || (b == -1L && a == Long.MIN_VALUE)) {
        throw ArithmeticException("Переполнение произведения")
    }
    return r
}
