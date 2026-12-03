package com.wolfpaw.consigliere3.ui.screens.money

import com.wolfpaw.consigliere3.core.Date
import com.wolfpaw.consigliere3.core.Kop
import com.wolfpaw.consigliere3.core.YearMonth
import com.wolfpaw.consigliere3.core.engine.AccountShort
import com.wolfpaw.consigliere3.core.engine.ShortStep
import com.wolfpaw.consigliere3.ui.kit.rubText

/**
 * Слова карточки «Нехватка на счёте» (`B-52`).
 *
 * Числа приходят из ядра ([AccountShort]), здесь только текст: считать на экране нечего.
 * Отдельно от вида, потому что эти строки человек читает и сверяет с банком: их проверяет тест.
 *
 * Суммы берутся из [rubText]: копейка видна, когда она есть, и не тянет за собой «,00»
 * у целого рубля (решение владельца 28.11).
 */

/** День платежа словами: «1 декабря». Год не нужен: проверка смотрит не дальше двух месяцев. */
internal fun shortDay(d: Date): String = "" + d.d + " " + monthName(d.m)

/**
 * Заголовок: «На «Банк · карта» не хватит 80 000 ₽ к 1 декабря».
 *
 * Пробел перед знаком рубля неразрывный: иначе заголовок крупным шрифтом рвётся между суммой
 * и знаком, и «₽» уезжает в начало новой строки (`w85-02`).
 */
internal fun accountShortTitle(s: AccountShort): String =
    "На «" + s.name + "» не хватит " + rubText(s.missing) + "\u00A0₽ к " + shortDay(s.date)

/** Шаг расчёта: «26 ноября Платёж: Банк 29% −9 000 ₽». Приход идёт со знаком плюс. */
internal fun accountShortStep(step: ShortStep): String {
    val sign = if (step.amount.v > 0L) "+" else ""
    return shortDay(step.date) + " " + step.title + " " + sign + rubAmount(step.amount)
}

/** Итог шагов: минус, который остаётся на счёте в день платежа. */
internal fun accountShortResult(s: AccountShort): String = rubAmount(Kop(-s.missing.v))

/**
 * Откуда взять деньги.
 *
 * Перевод называется только тогда, когда на другом счёте деньги остаются после его собственных
 * платежей. Иначе говорится, сколько свободного есть всего: человек сам решит, двигать ли сроки.
 */
internal fun accountShortSource(s: AccountShort): String = when {
    s.from != null -> "Можно перевести " + rubAmount(s.missing) + " с «" + s.fromName + "»."
    s.fromSpare.v == 0L -> "На других счетах после их платежей денег не остаётся."
    else -> "На других счетах свободно " + rubAmount(s.fromSpare) + ": этого мало."
}

/**
 * Что в проверке участвует: деньги одного счёта, его платежи и поступления с этим счётом.
 * Траты на жизнь не участвуют, потому что приложение не знает, с какой карты они идут.
 */
internal const val ACCOUNT_SHORT_WHY: String =
    "Считаются деньги этого счёта, его платежи и поступления, у которых выбран он. " +
        "Траты на жизнь в проверке не участвуют: приложение не знает, с какой карты они идут."

/** Откуда берётся остаток на счёте и что делать, если он разошёлся с банком. */
internal const val ACCOUNT_SHORT_NOTE: String =
    "Остаток это последний ввод остатков и записи после него. Если в банке другая сумма, " +
        "поправьте остаток на счёте."

/** Строка входа на «Деньгах»: «Не хватит на «Банк · карта»». */
internal fun accountShortLineLabel(s: AccountShort): String = "Не хватит на «" + s.name + "»"

/** Значение строки входа: сумма нехватки и знак того, что строка открывает лист. */
internal fun accountShortLineValue(s: AccountShort): String = rubAmount(s.missing) + " \u203A"

/**
 * Когда записывать перевод: за день до платежа, но не раньше сегодняшнего дня.
 * Деньги должны дойти до списания, а прошлым числом перевод не записывается.
 */
internal fun transferDay(s: AccountShort, today: Date): Date =
    if (s.date.plusDays(-1) < today) today else s.date.plusDays(-1)

/**
 * Нехватка, которую показывает экран.
 *
 * В текущем месяце показывается всё, что впереди: платёж первого декабря не должен стать
 * невидимым двадцать девятого ноября только потому, что экран открыт на ноябре.
 * В будущем месяце показывается только он сам. Прошедший не показывает ничего: советы опоздали.
 *
 * Часть месяца здесь ни при чём: строка стоит среди месячных строк экрана («Доход, нужно, отложено»)
 * и остаётся на месте, когда человек выбирает часть.
 */
internal fun shortsOnView(
    shorts: List<AccountShort>,
    ym: YearMonth,
    current: YearMonth,
): List<AccountShort> = when {
    ym < current -> emptyList()
    ym == current -> shorts
    else -> shorts.filter { it.date.ym == ym }
}
