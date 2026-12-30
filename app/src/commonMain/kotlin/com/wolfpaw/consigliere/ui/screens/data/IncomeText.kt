package com.wolfpaw.consigliere.ui.screens.data

import com.wolfpaw.consigliere.core.YearMonth
import com.wolfpaw.consigliere.core.model.IncomeSource
import com.wolfpaw.consigliere.ui.kit.rateText
import com.wolfpaw.consigliere.ui.kit.rubText

/**
 * Слова для списка доходов не по окладу (4.15, 4.16). Денег здесь нет: сумму и налог считает ядро
 * (`IncomeSource.net`), а это только подписи к готовым числам.
 */

/**
 * Строка дохода: вид, сумма, день прихода и ставка налога, если она есть.
 * Аренда поэтому узнаётся сразу: у неё свой вид, и заводить её как «другое» не нужно.
 *
 * Показывается одна сумма: та, которая идёт в план. Диапазон «от и до» больше не вводится
 * (решение владельца 12.12, `B-483`, `B-512`), а у старого дохода с диапазоном видно число плана.
 */
internal fun incomeRowText(source: IncomeSource, month: YearMonth = source.from.ym): String {
    val tax = if (source.taxOn(month).v > 0) " · налог " + rateText(source.taxOn(month)) else ""
    return source.kind.label + " · " + incomeSumText(source, month) + " · " + source.dayOn(month) + " числа" + tax
}

/** Сумма дохода словами: одна примерная сумма в месяц, ровно та, что попадает в план. */
internal fun incomeSumText(source: IncomeSource, month: YearMonth = source.from.ym): String = rubText(source.plannedOn(month)) + "\u00A0₽"

/**
 * Сумма для поля формы: та же, что стоит в плане. Старый доход с диапазоном 8 000 - 15 000
 * и средней показывается как 11 500, поэтому сохранение одной суммой не сдвигает план ни на копейку.
 */
internal fun incomeAmountText(source: IncomeSource): String = rubText(source.planned())

/** Подпись блока доходов: где налог и когда он приходит. */
internal const val INCOME_CAPTION =
    "Доход приходит в свой день, а налог уходит отдельной строкой 28-го числа следующего месяца. " +
        "Ставка ноль значит, что налог удержали до выплаты, и в поле лежит сумма на руки. " +
        "Фриланс и сдельная задаются одной примерной суммой в месяц: сумму заранее не знает никто, " +
        "поэтому план считает по ней."
