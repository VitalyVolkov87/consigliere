package com.wolfpaw.consigliere3.ui.screens.money

import com.wolfpaw.consigliere3.core.model.OpKind
import com.wolfpaw.consigliere3.core.model.SeriesVersion
import com.wolfpaw.consigliere3.ui.kit.rubText

/**
 * Подписи серии: периодичность, вид и строка списка. Никакой арифметики здесь нет, только слова.
 */

/** Периодичность словами: «каждый месяц», «раз в 3 месяца», «раз в 12 месяцев». */
fun everyMonthsText(everyMonths: Int): String {
    if (everyMonths <= 1) return "каждый месяц"
    val tail = everyMonths % 100
    val word = if (tail in 11..14) {
        "месяцев"
    } else {
        when (everyMonths % 10) {
            1 -> "месяц"
            2, 3, 4 -> "месяца"
            else -> "месяцев"
        }
    }
    return "раз в $everyMonths $word"
}

/** Вид серии словами: доход приносит деньги, трата и перевод объясняют день. */
fun seriesKindText(kind: OpKind): String = when (kind) {
    OpKind.INCOME -> "Доход"
    OpKind.TRANSFER -> "Перевод"
    else -> "Трата"
}

/** Строка серии в «Данных»: сумма, день и периодичность. */
/**
 * Периодичность версии словами: месячная сетка или свой шаг в днях (решение 01.12, `B-219`).
 * Отдельного «30 суток» нет: тридцать дней это свой шаг числом.
 */
fun repeatText(version: SeriesVersion): String =
    version.everyDays?.let { daysText(it) } ?: everyMonthsText(version.everyMonths)

/** Свой шаг словами: «каждые 30 дней», «каждые 45 дней», «каждые 90 дней». */
fun daysText(days: Int): String {
    val tail = days % 100
    val word = if (tail in 11..14) {
        "дней"
    } else {
        when (days % 10) {
            1 -> "день"
            2, 3, 4 -> "дня"
            else -> "дней"
        }
    }
    return "каждые $days $word"
}

fun seriesRowText(version: SeriesVersion): String = when {
    // Погашение карты по расписанию: сумма та же каждый месяц, подпись говорит, что это карта.
    version.payCard -> rubText(version.amount) + " ₽ · " + version.day + " числа · " + repeatText(version)
    else -> when (version.mode) {
    // У режима «покрыть нехватку» одной суммы нет: она считается каждый месяц по разрыву получателя.
    com.wolfpaw.consigliere3.core.model.SeriesAmountMode.COVER_SHORTFALL ->
        "покрыть нехватку · " + version.day + " числа · " + repeatText(version)

        else -> rubText(version.amount) + " ₽ · " + version.day + " числа · " + repeatText(version)
    }
}

/**
 * Направление перевода словами: «на «Банк · карта»». У траты и дохода null.
 *
 * [names] это имена счетов профиля: в версии лежит только идентификатор получателя.
 */
fun seriesDirection(version: SeriesVersion, names: Map<String, String>): String? =
    version.to?.let { to -> "на «" + (names[to.v] ?: to.v) + "»" }
