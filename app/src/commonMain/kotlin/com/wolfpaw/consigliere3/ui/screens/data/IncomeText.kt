package com.wolfpaw.consigliere3.ui.screens.data

import com.wolfpaw.consigliere3.core.Kop
import com.wolfpaw.consigliere3.core.model.IncomeEstimate
import com.wolfpaw.consigliere3.core.model.IncomeSource
import com.wolfpaw.consigliere3.core.model.plannedIncome
import com.wolfpaw.consigliere3.ui.kit.rateText
import com.wolfpaw.consigliere3.ui.kit.rubText
import com.wolfpaw.consigliere3.ui.screens.money.parseRubText

/**
 * Слова для списка доходов сверх работы (4.15, 4.16). Денег здесь нет: сумму и налог считает ядро
 * (`IncomeSource.net`), а это только подписи к готовым числам.
 */

/**
 * Строка дохода: вид, сумма до налога, день прихода и ставка налога, если она есть.
 * Аренда поэтому узнаётся сразу: у неё свой вид, и заводить её как «другое» не нужно.
 *
 * Когда сумма бывает разной, видны обе границы и сумма, которая идёт в план: человек должен узнавать
 * на экране то число, которое увидит в плане.
 */
internal fun incomeRowText(source: IncomeSource): String {
    val tax = if (source.taxBp.v > 0) " · налог " + rateText(source.taxBp) else ""
    return source.kind.label + " · " + incomeSumText(source) + " · " + source.day + " числа" + tax
}

/** Сумма дохода словами: одна сумма или диапазон вместе с оценкой, которая идёт в план. */
internal fun incomeSumText(source: IncomeSource): String {
    val to = source.amountTo ?: return rubText(source.amount) + "\u00A0₽"
    val own = source.estimate == IncomeEstimate.OWN && source.ownAmount != null
    return "от " + rubText(source.amount) + " до " + rubText(to) + "\u00A0₽" +
        " · для плана " + rubText(source.planned()) + "\u00A0₽" + if (own) ", своя" else ""
}

/**
 * Сумма, которая попадёт в план из полей формы; null значит, что числа ещё не введены или диапазон
 * перевёрнут. Расчёт тот же, что у модели ([plannedIncome]): второго счёта на экране нет.
 *
 * [own] это поле своей суммы: пустое значит «не задано» и осторожную нижнюю границу.
 */
internal fun incomePlanAmount(
    amount: String,
    amountTo: String,
    estimate: IncomeEstimate,
    own: String = "",
): Kop? {
    val lower = parseRubText(amount) ?: return null
    if (amountTo.isBlank()) return lower
    val upper = parseRubText(amountTo) ?: return null
    if (upper < lower) return null
    val ownSum = if (own.isBlank()) null else parseRubText(own) ?: return null
    return plannedIncome(lower, upper, estimate, ownSum)
}

/** Подпись блока доходов: где налог и когда он приходит. */
internal const val INCOME_CAPTION =
    "Доход приходит в свой день, а налог уходит отдельной строкой 28-го числа следующего месяца. " +
        "Ставка ноль значит, что налог удержал плательщик, и в поле лежит сумма на руки. " +
        "Если сумма бывает разной, в план идёт выбранная оценка, а диапазон хранится отдельно. " +
        "Своя сумма не обязана попадать в границы: ждать можно и больше прежнего максимума."
