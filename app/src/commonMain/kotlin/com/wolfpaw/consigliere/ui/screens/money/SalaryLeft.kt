package com.wolfpaw.consigliere.ui.screens.money

import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.engine.Spendable
import com.wolfpaw.consigliere.ui.kit.rubText

/**
 * Слова вокруг одного числа «сколько можно потратить». Числа считает [Spendable] в движке:
 * экран не складывает и не вычитает деньги сам.
 */
internal fun spendableTitle(s: Spendable): String =
    when {
        s.isBorrowing -> "Можно перехватить до " + dayMonth(s.until)
        s.isShort -> "До " + dayMonth(s.until) + " не хватает"
        else -> "Можно потратить до " + dayMonth(s.until)
    }

internal fun spendableAmount(s: Spendable): String =
    rubText(if (s.isShort && !s.isBorrowing) s.shortfall else s.headline) + "\u00A0₽"

/**
 * Проверка траты до сохранения: после неё остаётся столько же, сколько показал бы главный экран.
 * Минус не печатается как «останется −N»: человек видит положительную нехватку.
 */
internal fun spendAfterLine(s: Spendable, spend: Kop): String {
    val left = s.headline.v - spend.v
    return if (left >= 0L) {
        "После траты можно " + (if (s.isBorrowing) "перехватить" else "потратить") +
            " до " + dayMonth(s.until) + ": " + rubText(Kop(left)) + "\u00A0₽"
    } else {
        val missing = if (s.isShort && !s.isBorrowing) s.shortfall.v + spend.v else -left
        "До " + dayMonth(s.until) + " не хватит " + rubText(Kop(missing)) + "\u00A0₽"
    }
}

/**
 * Предупреждение, когда трата выходит за доступные до прихода деньги. Оно говорит, что именно
 * случится: не хватит на обязательные платежи, а не «забирает из отложенного на жизнь».
 */
internal fun spendOverAvailableWarning(s: Spendable, spend: Kop): String? {
    val over = spend.v - s.headline.v
    if (over <= 0L) return null
    if (s.isBorrowing) {
        return "Перехват больше доступного на " + rubText(Kop(over)) + "\u00A0₽: " +
            "с кредитки можно взять только " + rubText(s.borrow) + "\u00A0₽ до " + dayMonth(s.until) + "."
    }
    return "Не хватает " + rubText(Kop(over)) + "\u00A0₽ до " + dayMonth(s.until) +
        ": трата забирает деньги из обязательных платежей."
}

/** Текст предупреждения о перехвате или нехватке; null значит предупреждать не о чем. */
internal fun spendableWarningText(s: Spendable): String? = when {
    s.isBorrowing -> {
        val repay = s.repayBy?.let { " Вернуть до " + dayMonth(it) + " из жирного периода." }.orEmpty()
        "После обязательных платежей на жизнь не остаётся. Перехват с кредитки: " +
            rubText(s.borrow) + "\u00A0₽ до " + dayMonth(s.until) + "." + repay +
            " Это долг, а не свободные деньги."
    }
    s.isShort -> {
        "До " + dayMonth(s.until) + " не хватает " + rubText(s.shortfall) +
            "\u00A0₽: обязательные платежи больше своих денег."
    }
    s.available.v <= 0L -> {
        "После обязательных платежей на жизнь не остаётся. Перехватить с кредитки нельзя: " +
            "нет доступного лимита или жирного периода для возврата."
    }
    else -> null
}

/** На сколько дней сдвинется цель при нехватке [over] и сумме на цели [monthly] в месяц. */
internal fun goalShiftDays(over: Long, monthly: Long): Long =
    if (monthly <= 0L || over <= 0L) 0L else ((over * 30L + monthly - 1L) / monthly).coerceAtLeast(1L)
