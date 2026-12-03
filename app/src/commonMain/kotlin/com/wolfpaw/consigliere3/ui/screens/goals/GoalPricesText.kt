package com.wolfpaw.consigliere3.ui.screens.goals

import com.wolfpaw.consigliere3.core.Kop
import com.wolfpaw.consigliere3.core.YearMonth
import com.wolfpaw.consigliere3.core.model.Bp
import com.wolfpaw.consigliere3.ui.kit.rubText
import com.wolfpaw.consigliere3.ui.screens.money.bpText
import com.wolfpaw.consigliere3.ui.screens.settings.percentWord

/**
 * Слова про инфляцию в целях (`B-59`, решение владельца 28.11): поле инфляции в настройках,
 * переключатель и цель в сегодняшних деньгах.
 *
 * Числа здесь не считаются: нужную сумму даёт ядро ([com.wolfpaw.consigliere3.core.model.Profile.goalNeed]),
 * экран только складывает подпись. Копейки показываются целиком: это деньги, а не оценка.
 */

/**
 * «120 000 ₽ в ценах ноября 2026: к июню 2031 при инфляции 4% в год это 143 658,63 ₽».
 *
 * Пустая строка значит, что показывать нечего: роста нет (нулевая инфляция, цель раньше своих цен
 * или сумма не задана). Тогда экран не повторяет одно число дважды.
 */
internal fun goalPricesLine(entered: Kop, need: Kop, pricesOn: YearMonth, until: YearMonth, bp: Bp): String {
    if (entered.v <= 0L || need.v <= entered.v) return ""
    return rubText(entered) + "\u00A0₽ в ценах " + monthGen(pricesOn) + ": к " + monthTo(until) +
        " при инфляции " + bpText(bp) + "% в год это " + rubText(need) + "\u00A0₽."
}

/**
 * Чьё число инфляции работает: своё или значение версии. Решение владельца 28.11 (`B-59`):
 * значение по умолчанию приходит с обновлением, а ручная правка человека сохраняется.
 */
internal fun inflationSourceLine(bp: Bp, own: Boolean): String = if (own) {
    "Ваше число: " + bpText(bp) + " " + percentWord(bp) + " в год. Оно сохраняется при обновлении."
} else {
    "Значение версии: " + bpText(bp) + " " + percentWord(bp) + " в год. Введите своё, и оно сохранится при обновлении."
}
