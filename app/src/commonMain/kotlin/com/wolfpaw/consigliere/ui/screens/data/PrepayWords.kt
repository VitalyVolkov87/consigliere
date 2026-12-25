package com.wolfpaw.consigliere.ui.screens.data

import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.finance.financeSavingsTarget
import com.wolfpaw.consigliere.core.model.PrepayEffect
import com.wolfpaw.consigliere.core.model.Profile
import com.wolfpaw.consigliere.ui.kit.rubText

/**
 * Слова регулярной досрочки (решения владельца 28.11, `B-42` и `B-44`): день месяца, минимальная
 * сумма и то, что досрочка уменьшает. Чисел здесь нет, кроме введённых человеком: расчёт живёт в ядре.
 */

/** День месяца словами: «20-го числа». */
internal fun prepayDayText(day: Int): String = day.toString() + "-го числа"

/** Подпись выбора, что уменьшает досрочка. Короткая, как требует решение 28.11 (`B-85`). */
internal fun prepayEffectLabel(effect: PrepayEffect): String = when (effect) {
    PrepayEffect.TERM -> "Срок"
    PrepayEffect.PAYMENT -> "Платёж"
}

/** Что произойдёт словами: одна строка под выбором, чтобы человек не угадывал. */
internal fun prepayEffectHint(effect: PrepayEffect): String = when (effect) {
    PrepayEffect.TERM -> "Платёж прежний, кредит закроется раньше."
    PrepayEffect.PAYMENT -> "Срок прежний, платёж станет меньше."
}

/**
 * Подсказка минимума: null значит минимум не задан, и говорить нечего.
 * Слова называют и правило, и исключение: полное закрытие банк принимает всегда.
 */
internal fun prepayMinimumHint(minimum: Kop): String? = if (minimum.v <= 0L) {
    null
} else {
    "Меньше " + rubText(minimum) + "\u00A0₽ банк не примет: в таком месяце досрочки не будет. " +
        "Полное закрытие долга проходит всегда."
}

/** Строка настроек: «30 000 ₽ в месяц, 5-го числа, срок». */
internal fun prepayRegularText(monthly: Kop, day: Int, effect: PrepayEffect): String =
    rubText(monthly) + "\u00A0₽ в месяц, " + prepayDayText(day) + ", " + prepayEffectLabel(effect).lowercase()

/**
 * Куда пойдут освободившиеся платежи: слова о счёте накоплений (ответ владельца 05.12).
 * Если счёта нет, деньги останутся свободными, и молчать об этом нельзя.
 */
internal fun prepaySavingsNote(profile: Profile): String =
    if (financeSavingsTarget(profile) == null) {
        "Счёта накоплений нет: освободившиеся платежи останутся свободными на счёте."
    } else {
        "Перевод идёт на счёт накоплений в последний день месяца."
    }
