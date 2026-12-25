package com.wolfpaw.consigliere.ui.screens.goals

/**
 * Слово «месяц» после числа: «Подушка на 6 месяцев».
 *
 * Слова экрана целей живут в приложении, а не в старом расчётном пакете: после сноса `core.goal`
 * эта подпись не должна тянуть его с собой.
 */
internal fun goalMonthsWord(n: Int): String {
    val ten = n % 100
    val one = n % 10
    return when {
        ten in 11..14 -> "месяцев"
        one == 1 -> "месяц"
        one in 2..4 -> "месяца"
        else -> "месяцев"
    }
}
